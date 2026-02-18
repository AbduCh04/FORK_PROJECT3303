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
        // Ensure zones are loaded
        ZoneRepository.getZones();
        loadIncidentsFromResource(Constants.FIRE_INCIDENT_FILE_NAME);
        System.out.println("[FireIncidentModel] loaded incidents=" + incidents.size());
    }

    @Override
    protected void onCommand(MessageType type, PacketReader payload, SocketAddress from) {
        switch (type) {
            case FIRE_INCIDENT_STATUS_UPDATE -> {
                int incidentId = payload.getInt();
                FireIncidentStatus newStatus =
                        payload.getEnum(FireIncidentStatus.class, FireIncidentStatus.FAULT);

                FireIncident fi = incidents.get(incidentId);
                if (fi != null) {
                    fi.setStatus(newStatus);
                }
            }
            default -> {}
        }
    }

    @Override
    protected void writeState(PacketWriter out) {
        List<FireIncident> list = new ArrayList<>(incidents.values());
        list.sort(Comparator.comparingInt(FireIncident::getIncidentId));

        out.putInt(list.size());
        for (FireIncident fi : list) {
            FireIncidentCodec.write(out, fi.toSnapshot());
        }
    }

    // ------------------------------------------------------------
    // CSV parsing
    // ------------------------------------------------------------

    private void loadIncidentsFromResource(String resourceName) {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(resourceName)) {
            if (is == null) {
                System.err.println("[FireIncidentModel] resource not found: " + resourceName);
                return;
            }

            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                boolean firstNonEmpty = true;

                while ((line = br.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty()) continue;

                    if (firstNonEmpty) {
                        firstNonEmpty = false;
                        if (line.toLowerCase().startsWith("time")) continue;
                    }

                    FireIncident fi = parseCsvLine(line);
                    if (fi != null) {
                        incidents.put(fi.getIncidentId(), fi);
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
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

            FireEventType type =
                    FireEventType.valueOf(c[4].trim().toUpperCase());

            FireSeverity severity =
                    FireSeverity.valueOf(c[5].trim().toUpperCase());

            // ---- ZONE VALIDATION / INFERENCE ----
            Zone declaredZone = ZoneRepository.getZoneById(zoneId);

            if (declaredZone != null) {
                if (!declaredZone.contains((int)x, (int)y)) {
                    // infer correct zone instead
                    declaredZone = inferZoneByLocation(x, y);
                }
            } else {
                declaredZone = inferZoneByLocation(x, y);
            }

            if (declaredZone == null) {
                System.out.println("Incident ignored (outside all zones): " + line);
                return null;
            }

            int id = nextIncidentId.getAndIncrement();

            FireIncident fi = new FireIncident(
                    id,
                    timeSeconds,
                    declaredZone.getId(),
                    location,
                    type,
                    severity,
                    FireIncidentStatus.REPORTED
            );

            return fi;

        } catch (Exception e) {
            System.err.println("Parse error: " + line);
            return null;
        }
    }

    private Zone inferZoneByLocation(float x, float y) {
        for (Zone z : ZoneRepository.getZones()) {
            if (z.contains((int)x, (int)y)) return z;
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        try (FireIncidentModel model = new FireIncidentModel()) {
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }
    }
}