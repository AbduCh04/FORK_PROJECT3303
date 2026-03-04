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
    private final AtomicInteger nextIncidentId = new AtomicInteger(1);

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
                if (fi != null) fi.setStatus(newStatus);
            }
            case FIRE_INCIDENT_SERVICE_UPDATE -> {
                int incidentId = payload.getInt();
                int droneId = payload.getInt();
                float droppedAgent = payload.getFloat();
                boolean finished = payload.getBool();
                applyServiceUpdate(incidentId, droneId, droppedAgent, finished);
            }
            default -> {}
        }
    }

    private void applyServiceUpdate(int incidentId, int droneId, float droppedAgent, boolean finished) {
        FireIncident fi = incidents.get(incidentId);
        if (fi == null) return;

        float remaining = remainingAgentByIncident.getOrDefault(incidentId, fi.agentNeeded());

        if (droppedAgent > 0f) {
            remaining -= droppedAgent;
            if (remaining < 0f) remaining = 0f;
            remainingAgentByIncident.put(incidentId, remaining);

            fi.setStatus(FireIncidentStatus.EXTINGUISHING);
            // Simple logic: reduce severity as agent is applied
            if (remaining <= 10f) fi.setSeverity(FireSeverity.LOW);
            else if (remaining <= 20f) fi.setSeverity(FireSeverity.MODERATE);
        }

        if (remaining <= 0f) {
            fi.setStatus(FireIncidentStatus.EXTINGUISHED);
            fi.setSeverity(FireSeverity.LOW);
            System.out.println("[FireIncidentModel] Incident " + incidentId + " EXTINGUISHED by Drone " + droneId);
        } else if (finished) {
            // Drone finished but fire remains; set back to REPORTED so scheduler assigns another drone
            fi.setStatus(FireIncidentStatus.REPORTED);
            System.out.println("[FireIncidentModel] Incident " + incidentId + " still active. Remaining: " + remaining);
        }
    }

    @Override
    protected void writeState(PacketWriter out) {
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
                        remainingAgentByIncident.put(fi.getIncidentId(), fi.agentNeeded());
                    }
                }
            }
        } catch (Exception e) { e.printStackTrace(); }
    }

    private FireIncident parseCsvLine(String line) {
        try {
            String[] c = line.split(",");
            if (c.length < 6) return null;
            long timeSeconds = LocalTime.parse(c[0].trim()).toSecondOfDay();
            int zoneId = Integer.parseInt(c[1].trim());
            float x = Float.parseFloat(c[2].trim());
            float y = Float.parseFloat(c[3].trim());
            Point2D.Float location = new Point2D.Float(x, y);
            FireEventType type = FireEventType.valueOf(c[4].trim().toUpperCase());
            FireSeverity severity = FireSeverity.valueOf(c[5].trim().toUpperCase());

            Zone declaredZone = ZoneRepository.getZoneById(zoneId);
            if (declaredZone == null || !declaredZone.contains((int)x, (int)y)) {
                declaredZone = inferZoneByLocation(x, y);
            }
            if (declaredZone == null) return null;

            int id = nextIncidentId.getAndIncrement();
            return new FireIncident(id, timeSeconds, declaredZone.getId(), location, type, severity, FireIncidentStatus.REPORTED);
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