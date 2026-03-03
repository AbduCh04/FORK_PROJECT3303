package com.fireFightingDroneSwarm.dronemanagement;

import com.fireFightingDroneSwarm.inf.baseClasses.ModelBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.drone.Drone;
import com.fireFightingDroneSwarm.inf.drone.DroneCodec;
import com.fireFightingDroneSwarm.inf.enums.*;
import com.fireFightingDroneSwarm.inf.drone.DroneEvent;
import com.fireFightingDroneSwarm.inf.msg.*;
import com.fireFightingDroneSwarm.inf.zone.Zone;
import com.fireFightingDroneSwarm.inf.zone.ZoneRepository;
import com.fireFightingDroneSwarm.inf.fire.MissionCodec;
import com.fireFightingDroneSwarm.inf.fire.MissionSnapshot;

import java.awt.geom.Point2D;
import java.net.SocketAddress;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class DroneManagementModel extends ModelBase {

    private final Map<Integer, Drone> drones = new ConcurrentHashMap<>();
    private volatile List<MissionSnapshot> currentMissions = List.of();

    public DroneManagementModel() {
        super(
                Constants.DRONE_MGMT_COMMAND_PORT,
                MulticastGroups.groupForModel(Constants.DRONE_MGMT_MODEL_INDEX),
                Constants.DRONE_MGMT_MULTICAST_PORT,
                Constants.DRONE_MGMT_BROADCAST_PERIOD_MS
        );
    }

    @Override
    protected MessageType stateMessageType() {
        return MessageType.DRONE_MGMT_MODEL_STATE;
    }

    @Override
    protected void onStarted() {
        ZoneRepository.getZones();

        for (int i = 1; i <= Constants.NUM_DRONES; i++) {
            drones.put(i, new Drone(i, 100f, 100f, 0f, new Point2D.Float(0, 0)));
        }

        System.out.println("[DroneManagementModel] drones initialized");
    }

    @Override
    protected void onCommand(MessageType type, PacketReader payload, SocketAddress from) {
        switch (type) {
            case DRONE_MISSION_LIST -> {
                int count = payload.getInt();

                ArrayList<MissionSnapshot> list = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    list.add(MissionCodec.read(payload));
                }

                currentMissions = List.copyOf(list);
                System.out.println("[DroneManagementModel] received mission list, we currently have " + currentMissions.size() + " missions");

                for (MissionSnapshot m : currentMissions) {
                    Drone d = drones.get(m.droneId());
                    if (d == null) continue;

                    if (d.getStatus() == DroneEnums.DroneStatus.IDLE) {
                        d.setTargetLocation(m.targetLocation());
                        // Trigger the Mission event so the drone changes state
                        d.handleEvent(DroneEvent.MISSION_RECEIVED);
            
                        System.out.println("[DroneManagementModel] Drone " + d.getId() + 
                                " dispatched to " + m.targetLocation().x + ", " + m.targetLocation().y);
                    }
                }
            }
            case DRONE_STATUS_UPDATE -> {
                var snap = DroneCodec.read(payload);
                Drone d = drones.get(snap.id());
                if (d != null) {
                    d.applySnapshot(snap);
                }
            }
            default -> {}
        }
    }

    @Override
    protected void writeState(PacketWriter out) {

        List<Drone> list = new ArrayList<>(drones.values());

        for (Drone d : list) {
            d.tick();
            // ---- ARRIVAL DETECTION ----
            checkArrival(d);
        }

        out.putInt(list.size());
        for (Drone d : list) {
            DroneCodec.write(out, d.toSnapshot());
        }
    }

    private void checkArrival(Drone d) {
        if (d.getStatus() != DroneEnums.DroneStatus.EN_ROUTE
                && d.getStatus() != DroneEnums.DroneStatus.FLIGHT
                && d.getStatus() != DroneEnums.DroneStatus.APPROACH) {
            return;
        }

        int x = (int) d.getLocation().x;
        int y = (int) d.getLocation().y;

        for (Zone z : ZoneRepository.getZones()) {

            if (z.contains(x, y)) {
                if (!d.isArrived()) {
                    d.setArrived(true);
                    z.getArrivalSensor().setDroneArrived(true);
                
                    // Trigger the state machine event
                    d.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);
                
                    System.out.println("Drone " + d.getId() + " arrived in Zone " + z.getId());
                }
                return;
            }
        }

        // if not inside any zone
        //d.setArrived(false);
    }

    public static void main(String[] args) throws Exception {
        try (DroneManagementModel model = new DroneManagementModel()) {
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }
    }
}
