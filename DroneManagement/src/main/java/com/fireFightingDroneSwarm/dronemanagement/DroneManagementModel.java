package com.fireFightingDroneSwarm.dronemanagement;

import com.fireFightingDroneSwarm.inf.baseClasses.ModelBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.drone.Drone;
import com.fireFightingDroneSwarm.inf.drone.DroneCodec;
import com.fireFightingDroneSwarm.inf.drone.DroneEvent;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.enums.ServiceUpdateSubtype;
import com.fireFightingDroneSwarm.inf.fire.MissionCodec;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import com.fireFightingDroneSwarm.inf.msg.*;
import com.fireFightingDroneSwarm.inf.zone.Zone;
import com.fireFightingDroneSwarm.inf.zone.ZoneRepository;

import java.awt.geom.Point2D;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class DroneManagementModel extends ModelBase {

    private final Map<Integer, Drone> drones = new ConcurrentHashMap<>();
    private final Map<Integer, MissionStageSnapshot> activeMissionByDroneId = new ConcurrentHashMap<>();
    private final Map<Integer, Float> missionDroppedByDroneId = new ConcurrentHashMap<>();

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

        lastTickTime = System.currentTimeMillis();
        simulationLoop = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "Drone-Simulation-Loop"));
        simulationLoop.scheduleAtFixedRate(this::simulationTick, 0, 16, TimeUnit.MILLISECONDS);

        System.out.println("[DroneManagementModel] drones initialized");
    }

    private void simulationTick() {
        long now = System.currentTimeMillis();
        float dt = (now - lastTickTime) / 1000f;
        lastTickTime = now;

        if (dt > 0.1f) dt = 0.1f;

        List<Drone> list = new ArrayList<>(drones.values());
        for (Drone d : list) {
            float beforeAgent = d.getAgentTankLevel();
            d.tick(dt);
            checkArrival(d);
            float afterAgent = d.getAgentTankLevel();

            float dropped = Math.max(0f, beforeAgent - afterAgent);
            if (dropped <= 0f) continue;

            float totalDropped = missionDroppedByDroneId.getOrDefault(d.getId(), 0f) + dropped;
            missionDroppedByDroneId.put(d.getId(), totalDropped);

            MissionStageSnapshot mission = activeMissionByDroneId.get(d.getId());
            if (mission == null) continue;

            // Send incremental update while agent is being dropped
            reportServiceUpdate(mission, d.getId(), dropped, false, ServiceUpdateSubtype.SERVICE_APPLIED);

            if (totalDropped >= mission.plannedDropAmount()) {
                d.handleEvent(DroneEvent.MISSION_ACCOMPLISHED);
                reportServiceUpdate(mission, d.getId(), totalDropped, true, ServiceUpdateSubtype.SERVICE_APPLIED);
            }

            /*
            MissionStageSnapshot mission = activeMissionByDroneId.get(d.getId());
            if (mission != null && totalDropped >= mission.plannedDropAmount()) {
                d.handleEvent(DroneEvent.MISSION_ACCOMPLISHED);
                reportServiceUpdate(mission, d.getId(), totalDropped, true, ServiceUpdateSubtype.SERVICE_APPLIED);
            }

             */

        }
    }

    @Override
    protected void onCommand(MessageType type, PacketReader payload, SocketAddress from) {
        switch (type) {
            case DRONE_MISSION_LIST -> {
                int count = payload.getInt();

                Map<Integer, MissionStageSnapshot> incoming = new HashMap<>(count);
                for (int i = 0; i < count; i++) {
                    MissionStageSnapshot m = MissionCodec.read(payload);
                    incoming.put(m.droneId(), m);
                }

                for (Integer droneId : new ArrayList<>(activeMissionByDroneId.keySet())) {
                    if (!incoming.containsKey(droneId)) {
                        activeMissionByDroneId.remove(droneId);
                        missionDroppedByDroneId.remove(droneId);
                        Drone d = drones.get(droneId);
                        if (d != null) {
                            d.abortMission();
                            System.out.println("[DroneManagementModel] Drone " + droneId + " mission cancelled by scheduler - returning to base.");
                        }
                    }
                }

                for (MissionStageSnapshot m : incoming.values()) {
                    MissionStageSnapshot existing = activeMissionByDroneId.get(m.droneId());
                    boolean isNew = existing == null || existing.missionId() != m.missionId();
                    if (!isNew) continue;

                    Drone d = drones.get(m.droneId());
                    if (d == null) continue;

                    DroneEnums.DroneStatus status = d.getStatus();
                    boolean blocked = status == DroneEnums.DroneStatus.RESUPPLY || status == DroneEnums.DroneStatus.FAULT_DETECTED;

                    activeMissionByDroneId.put(m.droneId(), m);

                    if (blocked) {
                        System.out.println("[DroneManagementModel] Drone " + d.getId() + " cannot accept mission " + m.missionId() + " while blocked (" + status + ").");
                        continue;
                    }

                    missionDroppedByDroneId.put(d.getId(), 0f);

                    if (status != DroneEnums.DroneStatus.IDLE && status != DroneEnums.DroneStatus.EN_ROUTE) {
                        d.applySnapshot(new DroneSnapshot(
                                d.getId(),
                                d.getAgentTankLevel(),
                                d.getSpeed(),
                                d.getFuelLevel(),
                                d.getNozzleState(),
                                DroneEnums.DroneStatus.IDLE,
                                false,
                                d.getLocation(),
                                false
                        ));
                    }

                    d.setTargetLocation(m.targetLocation());
                    d.handleEvent(DroneEvent.MISSION_RECEIVED);
                    System.out.println("[DroneManagementModel] Drone " + d.getId() + " dispatched for mission " + m.missionId() + ".");
                }
            }
            case DRONE_STATUS_UPDATE -> {
                var snap = DroneCodec.read(payload);
                Drone d = drones.get(snap.id());
                if (d != null) d.applySnapshot(snap);
            }
            default -> {
            }
        }
    }

    @Override
    protected void writeState(PacketWriter out) {
        List<Drone> list = new ArrayList<>(drones.values());
        out.putInt(list.size());
        for (Drone d : list) {
            DroneCodec.write(out, d.toSnapshot());
        }
    }

    private void reportServiceUpdate(MissionStageSnapshot mission,
                                     int droneId,
                                     float droppedAmount,
                                     boolean finished,
                                     ServiceUpdateSubtype subtype) {
        if (mission == null) return;

        PacketWriter payload = new PacketWriter();
        payload.putInt(mission.fireIncidentId());
        payload.putInt(droneId);
        payload.putInt(mission.missionId());
        payload.putInt(subtype.code());
        payload.putFloat(droppedAmount);
        payload.putBool(finished);

        getMessageSender().sendReliably(
                new InetSocketAddress(Constants.SCHEDULER_HOST, Constants.SCHEDULER_COMMAND_PORT),
                MessageType.DRONE_SERVICE_REPORT,
                payload
        );

        if (finished) {
            activeMissionByDroneId.remove(droneId);
            missionDroppedByDroneId.remove(droneId);
        }
    }

    private void checkArrival(Drone d) {
        if (d.getStatus() != DroneEnums.DroneStatus.EN_ROUTE) return;

        int x = (int) d.getLocation().x;
        int y = (int) d.getLocation().y;

        for (Zone z : ZoneRepository.getZones()) {
            if (z.contains(x, y)) {
                if (!d.isArrived()) {
                    z.getArrivalSensor().setDroneArrived(true);
                    d.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);
                    MissionStageSnapshot mission = activeMissionByDroneId.get(d.getId());
                    reportServiceUpdate(mission, d.getId(), 0f, false, ServiceUpdateSubtype.ARRIVED);
                    System.out.println("Drone " + d.getId() + " arrived in Zone " + z.getId());
                }
                return;
            }
        }
    }

    @Override
    protected void onStopped() {
        if (simulationLoop != null) simulationLoop.shutdownNow();
    }

    public static void main(String[] args) throws Exception {
        try (DroneManagementModel model = new DroneManagementModel()) {
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }
    }
}
