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

    // Persistent: keyed by droneId.
    // Grows only via new scheduler assignments (delta add).
    // Shrinks via: mission completion (reportServiceUpdate finished=true),
    //              or scheduler-driven cancellation (delta remove → abortMission).
    private final Map<Integer, MissionSnapshot> activeMissionByDroneId = new ConcurrentHashMap<>();

    // Tracks cumulative agent dropped per drone for the current mission.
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
        simulationLoop.scheduleAtFixedRate(this::simulationTick, 0, 16, TimeUnit.MILLISECONDS);

        System.out.println("[DroneManagementModel] drones initialized");
    }

    private void simulationTick() {
        long now = System.currentTimeMillis();
        float dt = (now - lastTickTime) / 1000f;
        lastTickTime = now;

        if (dt > 0.1f) dt = 0.1f; // cap to prevent jumps if thread stalls

        List<Drone> list = new ArrayList<>(drones.values());
        for (Drone d : list) {
            float beforeAgent = d.getAgentTankLevel();
            d.tick(dt);
            checkArrival(d);
            float afterAgent = d.getAgentTankLevel();

            float dropped = Math.max(0f, beforeAgent - afterAgent);

            if (dropped > 0f) {
                float totalDropped = missionDroppedByDroneId.getOrDefault(d.getId(), 0f) + dropped;
                missionDroppedByDroneId.put(d.getId(), totalDropped);

                MissionSnapshot m = activeMissionByDroneId.get(d.getId());

                if (m != null && totalDropped >= m.plannedDropAmount()) {
                    d.handleEvent(DroneEvent.MISSION_ACCOMPLISHED);
                    // Send one completion report with the full cumulative drop total.
                    // Intermediate per-tick reports are omitted — the fire system and
                    // scheduler only need to act on mission completion, not partial drops.
                    reportServiceUpdate(d.getId(), totalDropped, true);
                }
            }
        }
    }

    @Override
    protected void onCommand(MessageType type, PacketReader payload, SocketAddress from) {
        switch (type) {
            case DRONE_MISSION_LIST -> {
                int count = payload.getInt();

                // Build incoming map: droneId -> mission
                Map<Integer, MissionSnapshot> incoming = new HashMap<>(count);
                for (int i = 0; i < count; i++) {
                    MissionSnapshot m = MissionCodec.read(payload);
                    incoming.put(m.droneId(), m);
                }

                // --- Cancellations: present locally but absent from the scheduler broadcast ---
                // The scheduler removed this mission (e.g. due to fault reassignment).
                // Entries that were already finished by the drone are not in activeMissionByDroneId
                // anymore (reportServiceUpdate removes them), so this only catches true cancellations.
                for (Integer droneId : new ArrayList<>(activeMissionByDroneId.keySet())) {
                    if (!incoming.containsKey(droneId)) {
                        activeMissionByDroneId.remove(droneId);
                        missionDroppedByDroneId.remove(droneId);
                        Drone d = drones.get(droneId);
                        if (d != null) {
                            d.abortMission();
                            System.out.println("[DroneManagementModel] Drone " + droneId + " mission cancelled by scheduler — returning to base.");
                        }
                    }
                }

                // --- Additions / reassignments: new missionId for this droneId ---
                // A drone that is EN_ROUTE and receives a different missionId is being rerouted.
                // DroneManagement sets the new target first, then fires MISSION_RECEIVED.
                // The drone state machine accepts MISSION_RECEIVED from EN_ROUTE and DROPPING_AGENT.
                for (MissionSnapshot m : incoming.values()) {
                    MissionSnapshot existing = activeMissionByDroneId.get(m.droneId());
                    boolean isNew = existing == null || existing.missionId() != m.missionId();
                    if (!isNew) continue; // already tracking this exact mission — nothing to do

                    Drone d = drones.get(m.droneId());
                    if (d == null) continue;

                    DroneEnums.DroneStatus status = d.getStatus();
                    // Explicit allowlist: only IDLE (new dispatch) and EN_ROUTE (reroute).
                    // DROPPING_AGENT is intentionally excluded — reassigning mid-drop would
                    // cause in-flight drops to be misattributed to the new mission's accounting.
                    // RESUPPLY, BACK_TO_BASE, and FAULT_DETECTED are hard-blocked by design.
                    boolean canAcceptMission = status == DroneEnums.DroneStatus.IDLE
                            || status == DroneEnums.DroneStatus.EN_ROUTE;

                    if (!canAcceptMission) {
                        System.out.println("[DroneManagementModel] Drone " + d.getId() + " cannot accept mission " + m.missionId() + " while blocked (" + status + ").");
                        continue;
                    }

                    activeMissionByDroneId.put(m.droneId(), m);
                    missionDroppedByDroneId.put(d.getId(), 0f); // reset drop counter for new mission
                    d.setTargetLocation(m.targetLocation());    // set destination before event
                    d.handleEvent(DroneEvent.MISSION_RECEIVED);
                    System.out.println("[DroneManagementModel] Drone " + d.getId() + " dispatched for mission " + m.missionId() + ".");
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
            PacketWriter p = new PacketWriter();
            p.putInt(mission.fireIncidentId());
            p.putInt(droneId);
            p.putFloat(droppedAmount);
            p.putBool(finished);

            byte[] datagram = UdpFrame.pack(MessageType.DRONE_SERVICE_REPORT, p);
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
        // Only check drones that are actively flying to a target.
        if (d.getStatus() != DroneEnums.DroneStatus.EN_ROUTE) return;

        int x = (int) d.getLocation().x;
        int y = (int) d.getLocation().y;

        for (Zone z : ZoneRepository.getZones()) {
            if (z.contains(x, y)) {
                if (!d.isArrived()) {
                    z.getArrivalSensor().setDroneArrived(true);
                    // Transition to DROPPING_AGENT first — drone is confirmed at the zone.
                    d.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);
                    // Send a one-time arrival signal so the fire system immediately transitions
                    // to EXTINGUISHING. droppedAmount=0 + finished=false means "begun suppression",
                    // not a completion. Sent after the state transition so the drone is genuinely
                    // in DROPPING_AGENT before any signal goes out.
                    reportServiceUpdate(d.getId(), 0f, false);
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
