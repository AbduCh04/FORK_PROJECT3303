package com.fireFightingDroneSwarm.fireincident;

import com.fireFightingDroneSwarm.inf.baseClasses.ModelBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.enums.*;
import com.fireFightingDroneSwarm.inf.fire.*;
import com.fireFightingDroneSwarm.inf.msg.*;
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

public class FireIncidentModel extends ModelBase {

    private final Map<Integer, FireIncident> incidents = new ConcurrentHashMap<>();
    private final Map<Integer, Float> remainingAgentByIncident = new ConcurrentHashMap<>();
    private final Map<Integer, Set<Integer>> arrivedStagesByIncident = new ConcurrentHashMap<>();
    private final Map<Integer, Set<Integer>> finishedStagesByIncident = new ConcurrentHashMap<>();
    private final AtomicInteger nextIncidentId = new AtomicInteger(1);
    private long simElapsedTime = 0;
    private long firstIncidentTimeSeconds = -1;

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
        loadIncidentsFromResource(Constants.FIRE_INCIDENT_FILE_NAME);
        System.out.println("[FireIncidentModel] loaded incidents=" + incidents.size());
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
        FireIncident fi = incidents.get(incidentId);
        if (fi == null) return;
        if (fi.getStatus() == FireIncidentStatus.NEW) return;

        if (subtype == ServiceUpdateSubtype.DISPATCHED) {
            if (fi.getStatus() == FireIncidentStatus.REPORTED) {
                fi.setStatus(FireIncidentStatus.DRONE_REQUESTED);
                System.out.println("[FireIncidentModel] Incident " + incidentId + " acknowledged Drone " + droneId + " stage dispatch.");
            }
            return;
        }

        if (subtype == ServiceUpdateSubtype.SUSPENDED) {
            if (fi.getStatus() == FireIncidentStatus.DRONE_REQUESTED || fi.getStatus() == FireIncidentStatus.EXTINGUISHING) {
                fi.setStatus(FireIncidentStatus.REPORTED);
                System.out.println("[FireIncidentModel] Incident " + incidentId + " Drone " + droneId + " stage suspended. Reverting to REPORTED.");
            }
            return;
        }

        if (subtype == ServiceUpdateSubtype.ARRIVED) {
            if (markArrivedOnce(incidentId, stageId)
                    && (fi.getStatus() == FireIncidentStatus.REPORTED || fi.getStatus() == FireIncidentStatus.DRONE_REQUESTED)) {
                fi.setStatus(FireIncidentStatus.EXTINGUISHING);
                System.out.println("[FireIncidentModel] Incident " + incidentId + " now EXTINGUISHING (Drone " + droneId + " arrived). ");
            }
            return;
        }

        if (finished && !markFinishedOnce(incidentId, stageId)) {
            return;
        }

        float remaining = remainingAgentByIncident.getOrDefault(incidentId, fi.agentNeeded());

        if (droppedAgent > 0f) {
            remaining -= droppedAgent;
            if (remaining < 0f) remaining = 0f;
            remainingAgentByIncident.put(incidentId, remaining);

            if (remaining <= 10f) fi.setSeverity(FireSeverity.LOW);
            else if (remaining <= 20f) fi.setSeverity(FireSeverity.MODERATE);
        }

        if (remaining <= 0f) {
            fi.setStatus(FireIncidentStatus.EXTINGUISHED);
            fi.setSeverity(FireSeverity.LOW);
            clearIncidentDedupeState(incidentId);
            System.out.println("[FireIncidentModel] Incident " + incidentId + " EXTINGUISHED by Drone " + droneId);
        } else if (finished) {
            fi.setStatus(FireIncidentStatus.REPORTED);
            System.out.println("[FireIncidentModel] Incident " + incidentId + " still active. Remaining: " + remaining);
        }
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
        simElapsedTime += (long) (Constants.FIRE_INCIDENT_BROADCAST_PERIOD_MS
                * Constants.SIM_SPEED_MULTIPLIER);

        for (FireIncident fi : incidents.values()) {
            if (fi.getStatus() == FireIncidentStatus.NEW) {
                long fireTimeMs = (fi.getTime() - firstIncidentTimeSeconds) * 1000L;

                if (fireTimeMs <= simElapsedTime) {
                    fi.setStatus(FireIncidentStatus.REPORTED);
                    remainingAgentByIncident.put(fi.getIncidentId(), fi.agentNeeded());

                    System.out.println(
                            "[FireIncidentModel] Incident " + fi.getIncidentId()
                                    + " released at sim time " + (simElapsedTime / 1000) + "s"
                    );
                }
            }
        }

        List<FireIncident> list = new ArrayList<>(incidents.values());
        list.sort(Comparator.comparingInt(FireIncident::getIncidentId));
        out.putInt(list.size());
        for (FireIncident fi : list) FireIncidentCodec.write(out, fi.toSnapshot());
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
        } catch (Exception e) { e.printStackTrace(); }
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
                System.out.println("Error parsing Zone (id not found) csv line: " + line);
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
        } catch (Exception e) { return null; }
    }

    private Zone inferZoneByLocation(float x, float y) {
        for (Zone z : ZoneRepository.getZones()) if (z.contains((int)x, (int)y)) return z;
        return null;
    }

    public static void main(String[] args) throws Exception {
        try (FireIncidentModel model = new FireIncidentModel()) {
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }
    }
}

