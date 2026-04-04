package com.fireFightingDroneSwarm.dronemanagement;

import com.fireFightingDroneSwarm.inf.baseClasses.ModelBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.drone.BasicDroneEvent;
import com.fireFightingDroneSwarm.inf.drone.Drone;
import com.fireFightingDroneSwarm.inf.drone.DroneCodec;
import com.fireFightingDroneSwarm.inf.drone.DroneFaultType;
import com.fireFightingDroneSwarm.inf.drone.FaultDetectedEvent;
import com.fireFightingDroneSwarm.inf.drone.FaultInjectedEvent;
import com.fireFightingDroneSwarm.inf.drone.MissionReceivedEvent;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.enums.ServiceUpdateSubtype;
import com.fireFightingDroneSwarm.inf.fire.MissionCodec;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import com.fireFightingDroneSwarm.inf.msg.MulticastGroups;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;
import com.fireFightingDroneSwarm.inf.zone.ZoneRepository;
import com.fireFightingDroneSwarm.inf.msg.NetUtil;
import com.fireFightingDroneSwarm.inf.util.SimLog;

import java.awt.geom.Point2D;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class DroneManagementModel extends ModelBase {

    private final Map<Integer, Drone> drones = new ConcurrentHashMap<>();
    private final Map<Integer, MissionStageSnapshot> activeMissionByDroneId = new ConcurrentHashMap<>();
    private final Map<Integer, Float> missionDroppedByDroneId = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> noDropStreakByDroneId = new ConcurrentHashMap<>();
    private final Queue<Runnable> pendingModelOps = new ConcurrentLinkedQueue<>();
    private final Set<Integer> schedulerAwareFaultedDroneIds = ConcurrentHashMap.newKeySet();

    private static final int NO_DROP_DETECTION_TICKS = 20;

    //* needed for continue vs return decision
    private static final float MIN_AGENT_FOR_FOLLOW_ON = 10.0f;
    private static final float MIN_FUEL_FOR_FOLLOW_ON = 25.0f;
    private static final float RETURN_FUEL_RESERVE = 15.0f;
    private static final float ESTIMATED_FLIGHT_FUEL_CONSUMPTION_PER_SEC = 0.5f; // matches Drone.java
    private static final float MIN_USEFUL_FOLLOW_ON_TRAVEL_METERS = 150.0f;
    //**

    private ScheduledExecutorService simulationLoop;
    private long lastTickTime;
    private long simElapsedMs = 0;
    private long simEpochSeconds = -1;

    private Thread commandInterfaceThread;
    private volatile boolean commandInterfaceRunning;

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
        simEpochSeconds = loadEpochSecondsFromCsv();
        for (int i = 1; i <= Constants.NUM_DRONES; i++) {
            drones.put(i, new Drone(i, 0f, new Point2D.Float(0, 0)));
        }

        lastTickTime = System.currentTimeMillis();
        simulationLoop = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "Drone-Simulation-Loop"));
        simulationLoop.scheduleAtFixedRate(this::simulationTick, 0, 16, TimeUnit.MILLISECONDS);

        startCommandInterfaceLoop();
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] drones initialized");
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

    private void simulationTick() {
        drainPendingModelOps();

        long now = System.currentTimeMillis();
        float dt = (now - lastTickTime) / 1000f;
        lastTickTime = now;

        if (dt > 0.1f) dt = 0.1f;
        dt *= Constants.SIM_SPEED_MULTIPLIER;
        simElapsedMs += (long) (dt * 1000f);

        List<Drone> list = new ArrayList<>(drones.values());
        for (Drone d : list) {
            DroneEnums.DroneStatus beforeStatus = d.getStatus();
            float beforeAgent = d.getAgentTankLevel();

            d.tick(dt);
            reportDetectedFaultTransitionIfNeeded(d, beforeStatus, "Detected in DroneManagement simulation tick");

            if (d.consumeFaultResolvedSignal()) {
                if (schedulerAwareFaultedDroneIds.remove(d.getId())) {
                    sendFaultResolved(d.getId(), d.isFaultHard(), d.getFaultDetails());
                }
            }

            if (beforeStatus == DroneEnums.DroneStatus.EN_ROUTE
                    && d.getStatus() == DroneEnums.DroneStatus.ARRIVED) {
                MissionStageSnapshot mission = activeMissionByDroneId.get(d.getId());
                reportServiceUpdate(mission, d.getId(), 0f, false, ServiceUpdateSubtype.ARRIVED);
                System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + d.getId() + " reached mission target.");
            }

            float afterAgent = d.getAgentTankLevel();
            float dropped = Math.max(0f, beforeAgent - afterAgent);

            if (d.getStatus() == DroneEnums.DroneStatus.DROPPING_AGENT && activeMissionByDroneId.containsKey(d.getId())) {
                if (dropped <= 0f && d.classifyCurrentFault() == DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED) {
                    int streak = noDropStreakByDroneId.getOrDefault(d.getId(), 0) + 1;
                    noDropStreakByDroneId.put(d.getId(), streak);
                    if (streak >= NO_DROP_DETECTION_TICKS) {
                        d.handleEvent(new FaultDetectedEvent(
                                DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED,
                                "No agent drop detected while nozzle-jam fault is injected",
                                false
                        ));
                        reportDetectedFaultTransitionIfNeeded(d, beforeStatus, d.getFaultDetails());
                        noDropStreakByDroneId.remove(d.getId());
                        continue;
                    }
                } else {
                    noDropStreakByDroneId.remove(d.getId());
                }
            } else {
                noDropStreakByDroneId.remove(d.getId());
            }

            if (dropped <= 0f) continue;

            float totalDropped = missionDroppedByDroneId.getOrDefault(d.getId(), 0f) + dropped;
            missionDroppedByDroneId.put(d.getId(), totalDropped);

            MissionStageSnapshot mission = activeMissionByDroneId.get(d.getId());
            if (mission == null) continue;

            reportServiceUpdate(mission, d.getId(), dropped, false, ServiceUpdateSubtype.SERVICE_APPLIED);

            //checks if mission is complete based on drops or if drone ran out of agent.
            // The case when drone runs out is a safety net as ideally the scheduler should only send drop commands that match the remaining agent,
            // but this ensures we don't get stuck in a state where the drone has no agent but is still expected to drop more.
            if (totalDropped >= mission.plannedDropAmount() || d.getAgentTankLevel() <= 0f) {
                d.handleEvent(BasicDroneEvent.MISSION_ACCOMPLISHED);
                reportServiceUpdate(mission, d.getId(), 0f, true, ServiceUpdateSubtype.SERVICE_APPLIED);
               //** injection of continue vs return decision
               decideContinueOrReturnAfterService(d, mission);
            }
        }
    }

    //* implementation of Continue vs return to base decision with its helper methods.
    void decideContinueOrReturnAfterService(Drone drone, MissionStageSnapshot completedStage) {
    if (drone == null || completedStage == null) return;

    DroneEnums.DroneStatus status = drone.getStatus();

    // If the drone has already decided to return / resupply / fault / shutdown, keep that decision.
    if (status == DroneEnums.DroneStatus.BACK_TO_BASE
            || status == DroneEnums.DroneStatus.RESUPPLY
            || status == DroneEnums.DroneStatus.FAULT_DETECTED
            || status == DroneEnums.DroneStatus.SHUTDOWN) {
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + drone.getId()
                + " will return/resupply after stage " + completedStage.stageId()
                + " (status=" + status + ").");
        return;
    }

    // using one-incident-one-drone policy:
    // "continue" means remain IDLE and eligible for the scheduler to assign another zone.
    // "return" means force BACK_TO_BASE now.
    if (canContinueAfterService(drone)) {
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + drone.getId()
                + " remains available for follow-on assignment after stage "
                + completedStage.stageId()
                + " (agent=" + drone.getAgentTankLevel()
                + ", fuel=" + drone.getFuelLevel()
                + ", estTravelCapacity=" + estimateFollowOnTravelCapacityMeters(drone) + "m).");
        return;
    }

    // Not enough remaining useful capacity -> return to base now.
    if (status == DroneEnums.DroneStatus.IDLE) {
        drone.abortMission();
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + drone.getId()
                + " returning to base after stage " + completedStage.stageId()
                + " (agent=" + drone.getAgentTankLevel()
                + ", fuel=" + drone.getFuelLevel()
                + ", estTravelCapacity=" + estimateFollowOnTravelCapacityMeters(drone) + "m).");
    }
}

boolean canContinueAfterService(Drone drone) {
    float remainingAgent = drone.getAgentTankLevel();
    float remainingFuel = drone.getFuelLevel();

    if (remainingAgent < MIN_AGENT_FOR_FOLLOW_ON) return false;
    if (remainingFuel < MIN_FUEL_FOR_FOLLOW_ON) return false;

    float travelCapacityMeters = estimateFollowOnTravelCapacityMeters(drone);
    return travelCapacityMeters >= MIN_USEFUL_FOLLOW_ON_TRAVEL_METERS;
}

float estimateFollowOnTravelCapacityMeters(Drone drone) {
    float usableFuel = Math.max(0f, drone.getFuelLevel() - RETURN_FUEL_RESERVE);
    if (usableFuel <= 0f) return 0f;

    // fuel per second = 0.5f, so available flight seconds = usableFuel / 0.5
    float availableFlightSeconds = usableFuel / ESTIMATED_FLIGHT_FUEL_CONSUMPTION_PER_SEC;
    return availableFlightSeconds * drone.getSpeed();
}
/////////////////////////////////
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
                simElapsedMs = payload.getLong();
                enqueueModelOp(() -> applyMissionList(incoming));
            }
            case DRONE_MISSION_ADD -> {
                int count = payload.getInt();
                List<MissionStageSnapshot> toAdd = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    toAdd.add(MissionCodec.read(payload));
                }
                simElapsedMs = payload.getLong();
                enqueueModelOp(() -> applyMissionAdditions(toAdd));
            }
            case DRONE_MISSION_REMOVE -> {
                int count = payload.getInt();
                List<MissionStageSnapshot> toRemove = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    toRemove.add(MissionCodec.read(payload));
                }
                simElapsedMs = payload.getLong();
                enqueueModelOp(() -> applyMissionRemovals(toRemove));
            }
            case DRONE_STATUS_UPDATE -> {
                var snap = DroneCodec.read(payload);
                enqueueModelOp(() -> {
                    Drone d = drones.get(snap.id());
                    if (d != null) d.applySnapshot(snap);
                });
            }
            case DROP_AGENT -> {
                int droneId = payload.getInt();
                enqueueModelOp(() -> {
                    Drone d = drones.get(droneId);
                    if (d != null) {
                        d.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED);
                        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + droneId + " executing drop command.");
                    }
                });
            }
            case DECLARE_DRONE_FAULTED -> {
                int droneId = payload.getInt();
                boolean hard = payload.getBool();
                String details = payload.getString();
                DroneFaultType faultType = hard
                        ? DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED
                        : DroneFaultType.STUCK_MID_FLIGHT;
                schedulerAwareFaultedDroneIds.add(droneId);
                enqueueModelOp(() -> detectFaultForDrone(
                        droneId,
                        faultType,
                        details,
                        true,
                        "[DroneManagementModel] Scheduler declared Drone "
                ));
            }
            case DRONE_FAULT_INJECT -> {
                int droneId = payload.getInt();
                DroneFaultType faultType = DroneFaultType.fromCode(payload.getInt());
                String details = payload.getString();
                enqueueModelOp(() -> injectFaultForDrone(
                        droneId,
                        faultType,
                        details,
                        "[DroneManagementModel] Received network fault injection for Drone "
                ));
            }
            default -> {
            }
        }
    }

    private void applyMissionAdditions(List<MissionStageSnapshot> newMissions) {
        for (MissionStageSnapshot m : newMissions) {
            Drone d = drones.get(m.droneId());
            if (d == null) continue;

            MissionReceivedEvent stageEvent = new MissionReceivedEvent(
                    m.stageId(),
                    m.fireIncidentId(),
                    m.plannedDropAmount(),
                    m.targetLocation()
            );

            if (!d.handleEvent(stageEvent)) {
                System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + d.getId() + " rejected stage " + m.stageId()
                        + " due to current state " + d.getStatus() + ".");
                continue;
            }

            activeMissionByDroneId.put(m.droneId(), m);
            missionDroppedByDroneId.put(d.getId(), 0f);
            noDropStreakByDroneId.remove(d.getId());
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + d.getId() + " dispatched for stage " + m.stageId() + ".");
        }
    }

    private void applyMissionRemovals(List<MissionStageSnapshot> removedMissions) {
        for (MissionStageSnapshot m : removedMissions) {
            int droneId = m.droneId();
            activeMissionByDroneId.remove(droneId);
            missionDroppedByDroneId.remove(droneId);
            noDropStreakByDroneId.remove(droneId);
            Drone d = drones.get(droneId);
            if (d != null) {
                d.abortMission();
                System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + droneId + " stage cancelled by scheduler - returning to base.");
            }
        }
    }

    private void applyMissionList(Map<Integer, MissionStageSnapshot> incoming) {
        for (Integer droneId : new ArrayList<>(activeMissionByDroneId.keySet())) {
            if (!incoming.containsKey(droneId)) {
                activeMissionByDroneId.remove(droneId);
                missionDroppedByDroneId.remove(droneId);
                noDropStreakByDroneId.remove(droneId);
                Drone d = drones.get(droneId);
                if (d != null) {
                    d.abortMission();
                    System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + droneId + " stage cancelled by scheduler - returning to base.");
                }
            }
        }

        for (MissionStageSnapshot m : incoming.values()) {
            MissionStageSnapshot existing = activeMissionByDroneId.get(m.droneId());
            boolean isNew = existing == null || existing.stageId() != m.stageId();
            if (!isNew) continue;

            Drone d = drones.get(m.droneId());
            if (d == null) continue;

            MissionReceivedEvent stageEvent = new MissionReceivedEvent(
                    m.stageId(),
                    m.fireIncidentId(),
                    m.plannedDropAmount(),
                    m.targetLocation()
            );

            if (!d.handleEvent(stageEvent)) {
                System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + d.getId() + " rejected stage " + m.stageId()
                        + " due to current state " + d.getStatus() + ".");
                continue;
            }

            activeMissionByDroneId.put(m.droneId(), m);
            missionDroppedByDroneId.put(d.getId(), 0f);
            noDropStreakByDroneId.remove(d.getId());
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + d.getId() + " dispatched for stage " + m.stageId() + ".");
        }
    }

    private void injectFaultForDrone(int droneId, DroneFaultType faultType, String details, String logPrefix) {
        Drone d = drones.get(droneId);
        if (d == null) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + droneId + " not found.");
            return;
        }
        d.handleEvent(new FaultInjectedEvent(faultType, details));
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + logPrefix + droneId + " type=" + faultType + ".");
    }

    private void detectFaultForDrone(int droneId,
                                     DroneFaultType faultType,
                                     String details,
                                     boolean schedulerDeclared,
                                     String logPrefix) {
        Drone d = drones.get(droneId);
        if (d == null) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + droneId + " not found.");
            return;
        }
        d.handleEvent(new FaultDetectedEvent(faultType, details, schedulerDeclared));
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + logPrefix + droneId + " faulted. faultType=" + faultType
                + ", details='" + (details == null ? "" : details) + "'.");
    }

    private void enqueueModelOp(Runnable operation) {
        pendingModelOps.offer(operation);
        if (simulationLoop == null) {
            drainPendingModelOps();
        }
    }

    private void drainPendingModelOps() {
        Runnable op;
        int processed = 0;
        while ((op = pendingModelOps.poll()) != null) {
            op.run();
            processed++;
            if (processed >= 10_000) {
                System.err.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] pending operation drain limit reached in one tick.");
                break;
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

    private void sendFaultReport(int droneId, DroneFaultType faultType, String details) {
        if (faultType == null || !faultType.isDirectSchedulerReportable()) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Fault for Drone " + droneId
                    + " is inferred (" + faultType + "); not directly reported to scheduler.");
            return;
        }

        if (getMessageSender() == null) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Fault report skipped (model transport not started).");
            return;
        }

        PacketWriter payload = new PacketWriter();
        payload.putInt(droneId);
        payload.putInt(faultType.code());
        payload.putString(details == null ? "" : details);

        getMessageSender().sendReliably(
                new InetSocketAddress(Constants.SCHEDULER_HOST, Constants.SCHEDULER_COMMAND_PORT),
                MessageType.DRONE_FAULT_REPORT,
                payload
        );

        schedulerAwareFaultedDroneIds.add(droneId);
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Reported fault for Drone " + droneId + " type=" + faultType + ".");
    }

    private void sendFaultResolved(int droneId, boolean hard, String details) {
        if (getMessageSender() == null) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Fault resolved report skipped (model transport not started).");
            return;
        }

        PacketWriter payload = new PacketWriter();
        payload.putInt(droneId);
        payload.putBool(hard);
        payload.putString(details == null ? "" : details);

        getMessageSender().sendReliably(
                new InetSocketAddress(Constants.SCHEDULER_HOST, Constants.SCHEDULER_COMMAND_PORT),
                MessageType.DRONE_FAULT_RESOLVED,
                payload
        );

        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Reported fault resolved for Drone " + droneId + ".");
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
        payload.putInt(mission.stageId());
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
            noDropStreakByDroneId.remove(droneId);
        }
    }

    private void reportDetectedFaultTransitionIfNeeded(Drone d,
                                                       DroneEnums.DroneStatus beforeStatus,
                                                       String details) {
        if (beforeStatus == DroneEnums.DroneStatus.FAULT_DETECTED
                || d.getStatus() != DroneEnums.DroneStatus.FAULT_DETECTED
                || d.isCurrentFaultSchedulerDeclared()) {
            return;
        }

        DroneFaultType faultType = d.classifyCurrentFault();
        if (!faultType.isDirectSchedulerReportable()) {
            return;
        }

        String reportDetails = (details == null || details.isBlank())
                ? d.getFaultDetails()
                : details;
        sendFaultReport(d.getId(), faultType, reportDetails);
    }

    private void startCommandInterfaceLoop() {
        commandInterfaceRunning = true;
        commandInterfaceThread = new Thread(this::commandInterfaceLoop, "Drone-Command-Interface");
        commandInterfaceThread.setDaemon(true);
        commandInterfaceThread.start();
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] CLI ready. Type 'help' for fault commands.");
    }

    private void commandInterfaceLoop() {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        while (commandInterfaceRunning) {
            try {
                String line = reader.readLine();
                if (line == null) break;
                if (!handleConsoleCommand(line)) break;
            } catch (Exception e) {
                if (commandInterfaceRunning) {
                    System.err.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] CLI error: " + e.getMessage());
                }
                break;
            }
        }
    }

    boolean handleConsoleCommand(String raw) {
        if (raw == null) return true;
        String line = raw.trim();
        if (line.isEmpty()) return true;

        String[] parts = line.split("\\s+");
        String cmd = parts[0].toLowerCase(Locale.ROOT);

        switch (cmd) {
            case "help" -> {
                printCliHelp();
                return true;
            }
            case "quit", "exit" -> {
                System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] CLI loop stopping.");
                commandInterfaceRunning = false;
                return false;
            }
            case "status" -> {
                handleStatusCommand(parts);
                return true;
            }
            case "inject" -> {
                handleInjectCommand(line, parts);
                return true;
            }
            case "detect" -> {
                handleDetectCommand(line, parts);
                return true;
            }
            case "packetloss" -> {
                handlePacketLossCommand(parts);
                return true;
            }
            default -> {
                System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Unknown command '" + cmd + "'. Type 'help'.");
                return true;
            }
        }
    }

    private void printCliHelp() {
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Commands:");
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "  help");
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "  status [droneId]");
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "  inject <droneId> <soft|hard> [details...]   (parameter injection only)");
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "  detect <droneId> <soft|hard> [details...]   (transition to FAULT_DETECTED)");
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "  packetloss <on|off> <probability>           (runtime packet-loss simulation)");
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "  quit | exit");
    }

    private void handleStatusCommand(String[] parts) {
        if (parts.length == 1) {
            List<Integer> ids = new ArrayList<>(drones.keySet());
            ids.sort(Integer::compareTo);
            for (int id : ids) printDroneStatus(id);
            return;
        }
        Integer droneId = parseInt(parts[1], "droneId");
        if (droneId == null) return;
        printDroneStatus(droneId);
    }

    private void printDroneStatus(int droneId) {
        Drone d = drones.get(droneId);
        if (d == null) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + droneId + " not found.");
            return;
        }
        MissionStageSnapshot stage = activeMissionByDroneId.get(droneId);
        String stageInfo = stage == null ? "none" : Integer.toString(stage.stageId());
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Drone " + droneId
                + " status=" + d.getStatus()
                + ", faultHard=" + d.isFaultHard()
                + ", stageId=" + stageInfo
                + ", fuel=" + d.getFuelLevel()
                + ", agent=" + d.getAgentTankLevel());
    }

    private void handleInjectCommand(String line, String[] parts) {
        if (parts.length < 3) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Usage: inject <droneId> <soft|hard> [details...]");
            return;
        }
        Integer droneId = parseInt(parts[1], "droneId");
        if (droneId == null) return;

        String severity = parts[2].toLowerCase(Locale.ROOT);
        DroneFaultType faultType = parseFaultTypeFromSeverity(severity);
        if (faultType == null) return;

        String parsedDetails = extractTailAfterTokens(line, 3);
        final String faultDetails = parsedDetails.isBlank() ? ("CLI injected " + severity + " fault") : parsedDetails;

        // Simulate a network packet for DRONE_FAULT_INJECT
        try {
            PacketWriter writer = new PacketWriter();
            writer.putInt(droneId);
            writer.putInt(faultType.code());
            writer.putString(faultDetails);

            boolean sent = sendCliCommandReliably(MessageType.DRONE_FAULT_INJECT, writer, "inject");

            if (!sent) {
                enqueueModelOp(() -> injectFaultForDrone(
                        droneId,
                        faultType,
                        faultDetails,
                        "[DroneManagementModel] CLI local fault injection for Drone "
                ));
            }
        } catch (Exception e) {
            System.err.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] CLI inject simulation failed: " + e.getMessage());
        }
    }

    private void handleDetectCommand(String line, String[] parts) {
        if (parts.length < 3) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Usage: detect <droneId> <soft|hard> [details...]");
            return;
        }
        Integer droneId = parseInt(parts[1], "droneId");
        if (droneId == null) return;

        String severity = parts[2].toLowerCase(Locale.ROOT);
        boolean hard = "hard".equals(severity);
        if (!hard && !"soft".equals(severity)) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] fault severity must be 'soft' or 'hard'.");
            return;
        }

        DroneFaultType faultType = hard
                ? DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED
                : DroneFaultType.STUCK_MID_FLIGHT;

        String parsedDetails = extractTailAfterTokens(line, 3);
        final String faultDetails = parsedDetails.isBlank() ? ("CLI detected " + severity + " fault") : parsedDetails;

        // Simulate a network packet for DECLARE_DRONE_FAULTED
        try {
            PacketWriter writer = new PacketWriter();
            writer.putInt(droneId);
            writer.putBool(hard);
            writer.putString(faultDetails);

            boolean sent = sendCliCommandReliably(MessageType.DECLARE_DRONE_FAULTED, writer, "detect");

            if (!sent) {
                enqueueModelOp(() -> detectFaultForDrone(
                        droneId,
                        faultType,
                        faultDetails,
                        false,
                        "[DroneManagementModel] CLI local fault detection for Drone "
                ));
            }
        } catch (Exception e) {
            System.err.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] CLI detect simulation failed: " + e.getMessage());
        }
    }

    private boolean sendCliCommandReliably(MessageType type, PacketWriter payload, String commandName) {
        if (getMessageSender() == null) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] CLI " + commandName + " local fallback (model transport not started).");
            return false;
        }
        getMessageSender().sendReliably(
                new InetSocketAddress(Constants.DRONE_MGMT_HOST, Constants.DRONE_MGMT_COMMAND_PORT),
                type,
                payload
        );
        return true;
    }

    private void handlePacketLossCommand(String[] parts) {
        if (parts.length < 3) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Usage: packetloss <on|off> <probability>");
            return;
        }

        boolean enabled;
        if ("on".equalsIgnoreCase(parts[1])) {
            enabled = true;
        } else if ("off".equalsIgnoreCase(parts[1])) {
            enabled = false;
        } else {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] packetloss mode must be 'on' or 'off'.");
            return;
        }

        double probability;
        try {
            probability = Double.parseDouble(parts[2]);
        } catch (NumberFormatException ex) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Invalid packet-loss probability '" + parts[2] + "'.");
            return;
        }

        NetUtil.setPacketLossEnabled(enabled);
        NetUtil.setPacketLossProbability(probability);

        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Packet loss updated: enabled=" + enabled + ", probability=" + NetUtil.packetLossProbability() + ".");
    }

    private DroneFaultType parseFaultTypeFromSeverity(String severity) {
        if ("hard".equals(severity)) return DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED;
        if ("soft".equals(severity)) return DroneFaultType.STUCK_MID_FLIGHT;
        System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] fault severity must be 'soft' or 'hard'.");
        return null;
    }

    private Integer parseInt(String token, String fieldName) {
        try {
            return Integer.parseInt(token);
        } catch (NumberFormatException ex) {
            System.out.println(SimLog.sim(simEpochSeconds, simElapsedMs) + "[DroneManagementModel] Invalid " + fieldName + " '" + token + "'.");
            return null;
        }
    }


    private String extractTailAfterTokens(String line, int tokenCount) {
        int idx = 0;
        int seen = 0;
        while (idx < line.length() && seen < tokenCount) {
            while (idx < line.length() && Character.isWhitespace(line.charAt(idx))) idx++;
            while (idx < line.length() && !Character.isWhitespace(line.charAt(idx))) idx++;
            seen++;
        }
        return idx >= line.length() ? "" : line.substring(idx).trim();
    }

    @Override
    protected void onStopped() {
        if (simulationLoop != null) simulationLoop.shutdownNow();
        commandInterfaceRunning = false;
        if (commandInterfaceThread != null) commandInterfaceThread.interrupt();
    }

    public static void main(String[] args) throws Exception {
        try (DroneManagementModel model = new DroneManagementModel()) {
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }
    }
}