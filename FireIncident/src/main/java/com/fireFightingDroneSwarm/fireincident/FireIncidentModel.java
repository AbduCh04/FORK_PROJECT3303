package com.fireFightingDroneSwarm.fireincident;

import com.fireFightingDroneSwarm.inf.baseClasses.ModelBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.enums.*;
import com.fireFightingDroneSwarm.inf.fire.*;
import com.fireFightingDroneSwarm.inf.msg.*;
import com.fireFightingDroneSwarm.inf.util.SimLog;
import com.fireFightingDroneSwarm.inf.zone.Zone;
import com.fireFightingDroneSwarm.inf.zone.ZoneRepository;

import java.awt.geom.Point2D;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class FireIncidentModel extends ModelBase {

    private final Map<Integer, FireIncident> incidents = new ConcurrentHashMap<>();
    private final Map<Integer, Float> remainingAgentByIncident = new ConcurrentHashMap<>();
    private final Map<Integer, Set<Integer>> arrivedStagesByIncident = new ConcurrentHashMap<>();
    private final Map<Integer, Set<Integer>> finishedStagesByIncident = new ConcurrentHashMap<>();
    private final AtomicInteger nextIncidentId = new AtomicInteger(1);
    private final AtomicLong accumulatedSimMs = new AtomicLong(0L);
    private final AtomicLong lastRealClockMs = new AtomicLong(0L);
    private long firstIncidentTimeSeconds = -1;
    private long simEpochSeconds = -1;

    public FireIncidentModel() {
        super(
                Constants.FIRE_INCIDENT_COMMAND_PORT,
                MulticastGroups.groupForModel(Constants.FIRE_INCIDENT_MODEL_INDEX),
                Constants.FIRE_INCIDENT_MULTICAST_PORT,
                Constants.FIRE_INCIDENT_BROADCAST_PERIOD_MS
        );
    }

    @Override
    protected MessageType stateMessageType() {
        return MessageType.FIRE_INCIDENT_MODEL_STATE;
    }

    @Override
    protected void onStarted() {
        ZoneRepository.getZones();
        simEpochSeconds = loadEpochSecondsFromCsv();
        loadIncidentsFromResource(Constants.FIRE_INCIDENT_FILE_NAME);
        System.out.println(SimLog.sim(simEpochSeconds, getSimElapsedMs()) + "[FireIncidentModel] loaded incidents=" + incidents.size());
    }

    private long loadEpochSecondsFromCsv() {
        long min = -1;

        try (java.io.InputStream is = getClass().getClassLoader()
                .getResourceAsStream(Constants.FIRE_INCIDENT_FILE_NAME)) {
            if (is == null) return -1;

            try (java.io.BufferedReader br = new java.io.BufferedReader(
                    new java.io.InputStreamReader(is, java.nio.charset.StandardCharsets.UTF_8))) {

                String line;
                boolean firstNonEmpty = true;

                while ((line = br.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty()) continue;

                    if (firstNonEmpty) {
                        firstNonEmpty = false;
                        if (line.toLowerCase().startsWith("time")) continue;
                    }

                    String[] c = line.split(",");
                    if (c.length < 1) continue;

                    long t = java.time.LocalTime.parse(c[0].trim()).toSecondOfDay();
                    if (min < 0 || t < min) min = t;
                }
            }
        } catch (Exception ignored) {
        }

        return min;
    }

    @Override
    protected void onCommand(MessageType type, PacketReader payload, SocketAddress from) {
        switch (type) {
            case FIRE_INCIDENT_STATUS_UPDATE -> {
                int incidentId = payload.getInt();
                FireIncidentStatus newStatus = payload.getEnum(FireIncidentStatus.class, FireIncidentStatus.FAULT);
                FireIncident fi = incidents.get(incidentId);
                if (fi != null) {
                    fi.setStatus(newStatus);
                }
            }
            case FIRE_INCIDENT_SERVICE_UPDATE -> {
                int incidentId = payload.getInt();
                int droneId = payload.getInt();
                int stageId = payload.getInt();
                ServiceUpdateSubtype subtype = ServiceUpdateSubtype.fromCode(payload.getInt());
                float droppedAgent = payload.getFloat();
                boolean finished = payload.getBool();
                applyServiceUpdate(incidentId, droneId, stageId, subtype, droppedAgent, finished);
            }
            default -> {}
        }
    }

    private void applyServiceUpdate(int incidentId,
                                    int droneId,
                                    int stageId,
                                    ServiceUpdateSubtype subtype,
                                    float droppedAgent,
                                    boolean finished) {
        long nowSimElapsedMs = getSimElapsedMs();
        FireIncident fi = incidents.get(incidentId);
        if (fi == null) return;
        if (fi.getStatus() == FireIncidentStatus.NEW) return;

        if (subtype == ServiceUpdateSubtype.DISPATCHED) {
            if (fi.getStatus() == FireIncidentStatus.REPORTED) {
                fi.setStatus(FireIncidentStatus.DRONE_REQUESTED);
                System.out.println(SimLog.sim(firstIncidentTimeSeconds, nowSimElapsedMs) + "[FireIncidentModel] Incident " + incidentId + " acknowledged Drone " + droneId + " stage dispatch.");
            }
            return;
        }

        if (subtype == ServiceUpdateSubtype.SUSPENDED) {
            if (fi.getStatus() == FireIncidentStatus.DRONE_REQUESTED || fi.getStatus() == FireIncidentStatus.EXTINGUISHING) {
                fi.setStatus(FireIncidentStatus.REPORTED);
                System.out.println(SimLog.sim(firstIncidentTimeSeconds, nowSimElapsedMs) + "[FireIncidentModel] Incident " + incidentId + " Drone " + droneId + " stage suspended. Reverting to REPORTED.");
            }
            return;
        }

        if (subtype == ServiceUpdateSubtype.ARRIVED) {
            if (markArrivedOnce(incidentId, stageId)
                    && (fi.getStatus() == FireIncidentStatus.REPORTED || fi.getStatus() == FireIncidentStatus.DRONE_REQUESTED)) {
                fi.setStatus(FireIncidentStatus.EXTINGUISHING);
                System.out.println(SimLog.sim(firstIncidentTimeSeconds, nowSimElapsedMs) + "[FireIncidentModel] Incident " + incidentId + " now EXTINGUISHING (Drone " + droneId + " arrived).");
            }
            return;
        }

        if (finished && !markFinishedOnce(incidentId, stageId)) {
            return;
        }

        float remaining = remainingAgentByIncident.computeIfAbsent(incidentId, ignored -> fi.agentNeeded());

        if (droppedAgent > 0f) {
            remaining -= droppedAgent;
            if (remaining < 0f) remaining = 0f;
            remainingAgentByIncident.put(incidentId, remaining);
            fi.setSeverity(severityForRemaining(remaining));
        }

        if (remaining <= 0f && fi.getStatus() != FireIncidentStatus.EXTINGUISHED) {
            fi.setStatus(FireIncidentStatus.EXTINGUISHED);
            fi.setSeverity(FireSeverity.LOW);
            remainingAgentByIncident.put(incidentId, 0f);
            clearIncidentDedupeState(incidentId);
            System.out.println(SimLog.sim(firstIncidentTimeSeconds, nowSimElapsedMs)
                    + "[FireIncidentModel] Incident " + incidentId + " EXTINGUISHED by Drone " + droneId);
        } else if (finished && fi.getStatus() != FireIncidentStatus.EXTINGUISHED) {
            fi.setStatus(FireIncidentStatus.REPORTED);
            System.out.println(SimLog.sim(firstIncidentTimeSeconds, nowSimElapsedMs)
                    + "[FireIncidentModel] Incident " + incidentId + " still active. Remaining: " + remaining);
        }
    }

    private FireSeverity severityForRemaining(float remaining) {
        if (remaining <= 10f) return FireSeverity.LOW;
        if (remaining <= 20f) return FireSeverity.MODERATE;
        return FireSeverity.HIGH;
    }

    private boolean markArrivedOnce(int incidentId, int stageId) {
        return arrivedStagesByIncident
                .computeIfAbsent(incidentId, ignored -> ConcurrentHashMap.newKeySet())
                .add(stageId);
    }

    private boolean markFinishedOnce(int incidentId, int stageId) {
        return finishedStagesByIncident
                .computeIfAbsent(incidentId, ignored -> ConcurrentHashMap.newKeySet())
                .add(stageId);
    }

    private void clearIncidentDedupeState(int incidentId) {
        arrivedStagesByIncident.remove(incidentId);
        finishedStagesByIncident.remove(incidentId);
    }

    @Override
    protected void writeState(PacketWriter out) {
        long nowSimElapsedMs = getSimElapsedMs();

        for (FireIncident fi : incidents.values()) {
            if (fi.getStatus() == FireIncidentStatus.NEW) {
                long fireTimeMs = (fi.getTime() - firstIncidentTimeSeconds) * 1000L;

                if (fireTimeMs <= nowSimElapsedMs) {
                    fi.setStatus(FireIncidentStatus.REPORTED);
                    remainingAgentByIncident.put(fi.getIncidentId(), fi.agentNeeded());

                    System.out.println(
                            SimLog.sim(firstIncidentTimeSeconds, nowSimElapsedMs)
                                    + "[FireIncidentModel] Incident " + fi.getIncidentId()
                                    + " released (Zone " + fi.getZoneId() + ", " + fi.getSeverity() + ")"
                    );
                }
            }
        }

        List<FireIncident> list = new ArrayList<>();
        for (FireIncident fi : incidents.values()) {
            if (fi.getStatus() != FireIncidentStatus.NEW) {
                list.add(fi);
            }
        }
        list.sort(Comparator.comparingInt(FireIncident::getIncidentId));
        out.putInt(list.size());
        for (FireIncident fi : list) {
            float remaining = remainingAgentByIncident.getOrDefault(fi.getIncidentId(), fi.agentNeeded());
            FireIncidentCodec.write(
                    out,
                    new FireIncidentSnapshot(
                            fi.getIncidentId(),
                            fi.getTime(),
                            fi.getZoneId(),
                            fi.getLocation(),
                            fi.getEventType(),
                            fi.getSeverity(),
                            fi.getStatus(),
                            remaining
                    )
            );
        }
    }

    private void loadIncidentsFromResource(String resourceName) {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(resourceName)) {
            if (is == null) return;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                boolean firstNonEmpty = true;
                while ((line = br.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty()) continue;
                    if (firstNonEmpty) { firstNonEmpty = false; if (line.toLowerCase().startsWith("time")) continue; }
                    FireIncident fi = parseCsvLine(line);
                    if (fi != null) {
                        incidents.put(fi.getIncidentId(), fi);

                        if (firstIncidentTimeSeconds == -1 || fi.getTime() < firstIncidentTimeSeconds) {
                            firstIncidentTimeSeconds = fi.getTime();
                        }

                        // remainingAgentByIncident.put(fi.getIncidentId(), fi.agentNeeded());
                    }
                }
            }
        } catch (Exception e) {
            System.err.println(SimLog.sim(simEpochSeconds, getSimElapsedMs()) + "[FireIncidentModel] Failed to load incidents from resource '" + resourceName + "': " + e);
        }
    }

    private FireIncident parseCsvLine(String line) {
        float x = 0, y = 0;
        Point2D.Float location;
        try {
            String[] c = line.split(",");
            if (c.length < 4) return null;
            long timeSeconds = LocalTime.parse(c[0].trim()).toSecondOfDay();
            int zoneId = Integer.parseInt(c[1].trim());
            // get zone dimensions, calculate fire location based on fire will
            // be at the middle of the zone.
            Zone declaredZone = ZoneRepository.getZoneById(zoneId);
            try{
                x = (declaredZone.getX1() + declaredZone.getX2()) / 2.0f;
                y = (declaredZone.getY1() + declaredZone.getY2()) / 2.0f;
            } catch (NullPointerException e) {
                System.err.println(SimLog.sim(simEpochSeconds, getSimElapsedMs()) + "[FireIncidentModel] Error parsing zone (id not found) in csv line: " + line);
                System.exit(1);
            }
            location = new Point2D.Float(x, y);
            FireEventType type = FireEventType.valueOf(c[2].trim().toUpperCase());
            FireSeverity severity = FireSeverity.valueOf(c[3].trim().toUpperCase());

            if (declaredZone == null || !declaredZone.contains((int)x, (int)y)) {
                declaredZone = inferZoneByLocation(x, y);
            }
            if (declaredZone == null) return null;

            int id = nextIncidentId.getAndIncrement();
            return new FireIncident(id, timeSeconds, declaredZone.getId(), location, type, severity, FireIncidentStatus.NEW);
        } catch (Exception e) {
            System.err.println(SimLog.sim(simEpochSeconds, getSimElapsedMs()) + "[FireIncidentModel] Failed to parse csv line: " + line + " (" + e + ")");
            return null;
        }
    }

    private long getSimElapsedMs() {
        long currentRealClock = System.currentTimeMillis();
        long previousRealClock = lastRealClockMs.getAndSet(currentRealClock);

        if (previousRealClock == 0L) {
            return accumulatedSimMs.get();
        }

        long deltaRealClock = Math.max(0L, currentRealClock - previousRealClock);
        if (deltaRealClock == 0L) {
            return accumulatedSimMs.get();
        }

        long advanceSimMs = (long) (deltaRealClock * Constants.SIM_SPEED_MULTIPLIER);
        if (advanceSimMs <= 0L) {
            return accumulatedSimMs.get();
        }

        return accumulatedSimMs.addAndGet(advanceSimMs);
    }

    private Zone inferZoneByLocation(float x, float y) {
        for (Zone z : ZoneRepository.getZones()) if (z.contains((int)x, (int)y)) return z;
        return null;
    }

    public static void main(String[] args) throws Exception {
        Constants.SetFromRuntimeConfig();

        try (FireIncidentModel model = new FireIncidentModel()) {
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }
    }
}

