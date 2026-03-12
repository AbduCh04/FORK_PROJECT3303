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
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketAddress;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class DroneManagementModel extends ModelBase {

    private final Map<Integer, Drone> drones = new ConcurrentHashMap<>();
    private volatile List<MissionSnapshot> currentMissions = List.of();

    // Track active missions by drone ID for quick lookup during tick
    private final Map<Integer, MissionSnapshot> activeMissionByDroneId = new ConcurrentHashMap<>();
    // Track how much agent each drone has dropped for its current mission
    private final Map<Integer, Float> missionDroppedByDroneId = new ConcurrentHashMap<>();

    private DatagramSocket schedulerReportSocket;
    private ScheduledExecutorService simulationLoop;
    private long lastTickTime;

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
        try {
            schedulerReportSocket = new DatagramSocket();
        } catch (Exception ignored) {}
        
        lastTickTime = System.currentTimeMillis();
        simulationLoop = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "Drone-Simulation-Loop"));
        // Run simulation at ~60Hz or similar, independent of broadcast
        simulationLoop.scheduleAtFixedRate(this::simulationTick, 0, 16, TimeUnit.MILLISECONDS);
        
        System.out.println("[DroneManagementModel] drones initialized");
    }

    private void simulationTick() {
        long now = System.currentTimeMillis();
        float dt = (now - lastTickTime) / 1000f; // delta time in seconds
        lastTickTime = now;

        if (dt > 0.1f) dt = 0.1f; // Cap dt to prevent huge jumps if thread hangs

        List<Drone> list = new ArrayList<>(drones.values());
        for (Drone d : list) {
            float beforeAgent = d.getAgentTankLevel();
            d.tick(dt);
            checkArrival(d);
            float afterAgent = d.getAgentTankLevel();

            // Calculate dropped amount
            float dropped = Math.max(0f, beforeAgent - afterAgent);

            if (dropped > 0f) {
                float totalDropped = missionDroppedByDroneId.getOrDefault(d.getId(), 0f) + dropped;
                missionDroppedByDroneId.put(d.getId(), totalDropped);

                MissionSnapshot m = activeMissionByDroneId.get(d.getId());

                // Check if mission is complete (dropped enough agent)
                if (m != null && totalDropped >= m.plannedDropAmount()) {
                    d.handleEvent(DroneEvent.FIRE_EXTINGUISHED);
                    reportServiceUpdate(d.getId(), dropped, true); // Finished
                } else {
                    reportServiceUpdate(d.getId(), dropped, false); // Ongoing
                }
            }
        }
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

                // Update lookup map
                activeMissionByDroneId.clear();
                for (MissionSnapshot m : currentMissions) {
                    activeMissionByDroneId.put(m.droneId(), m);

                    Drone d = drones.get(m.droneId());
                    if (d != null && d.getStatus() == DroneEnums.DroneStatus.IDLE) {
                        d.setTargetLocation(m.targetLocation());
                        missionDroppedByDroneId.put(d.getId(), 0f); // Reset drop counter
                        d.handleEvent(DroneEvent.MISSION_RECEIVED);
                        System.out.println("[DroneManagementModel] Drone " + d.getId() + " dispatched.");
                    }
                }
            }
            case DRONE_STATUS_UPDATE -> {
                var snap = DroneCodec.read(payload);
                Drone d = drones.get(snap.id());
                if (d != null) d.applySnapshot(snap);
            }
            default -> {}
        }
    }

    @Override
    protected void writeState(PacketWriter out) {
        // Just serialize the current state of drones
        List<Drone> list = new ArrayList<>(drones.values());
        out.putInt(list.size());
        for (Drone d : list) {
            DroneCodec.write(out, d.toSnapshot());
        }
    }

    private void reportServiceUpdate(int droneId, float droppedAmount, boolean finished) {
        MissionSnapshot mission = activeMissionByDroneId.get(droneId);
        if (mission == null || schedulerReportSocket == null) return;

        try {
            PacketWriter payload = new PacketWriter();
            payload.putInt(mission.fireIncidentId());
            payload.putInt(droneId);
            payload.putFloat(droppedAmount);
            payload.putBool(finished);

            byte[] datagram = UdpFrame.pack(MessageType.DRONE_SERVICE_REPORT, payload);
            DatagramPacket pkt = new DatagramPacket(
                    datagram, datagram.length,
                    InetAddress.getByName(Constants.SCHEDULER_HOST),
                    Constants.SCHEDULER_COMMAND_PORT
            );
            schedulerReportSocket.send(pkt);

            if (finished) {
                activeMissionByDroneId.remove(droneId);
                missionDroppedByDroneId.remove(droneId);
            }
        } catch (Exception ignored) {}
    }

    private void checkArrival(Drone d) {
        if (d.getStatus() != DroneEnums.DroneStatus.EN_ROUTE &&
                d.getStatus() != DroneEnums.DroneStatus.FLIGHT &&
                d.getStatus() != DroneEnums.DroneStatus.APPROACH) return;

        int x = (int) d.getLocation().x;
        int y = (int) d.getLocation().y;

        for (Zone z : ZoneRepository.getZones()) {
            if (z.contains(x, y)) {
                if (!d.isArrived()) {
                    d.setArrived(true);
                    z.getArrivalSensor().setDroneArrived(true);
                    d.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);
                    System.out.println("Drone " + d.getId() + " arrived in Zone " + z.getId());
                }
                return;
            }
        }
    }

    @Override
    protected void onStopped() {
        if (schedulerReportSocket != null) schedulerReportSocket.close();
        if (simulationLoop != null) simulationLoop.shutdownNow();
    }

    public static void main(String[] args) throws Exception {
        try (DroneManagementModel model = new DroneManagementModel()) {
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }
    }
}