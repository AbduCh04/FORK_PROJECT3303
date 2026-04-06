package com.fireFightingDroneSwarm.systemmanagement;

import com.fireFightingDroneSwarm.inf.baseClasses.ModelBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.drone.DroneCodec;
import com.fireFightingDroneSwarm.inf.drone.DroneFaultType;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.*;
import com.fireFightingDroneSwarm.inf.fire.*;
import com.fireFightingDroneSwarm.inf.msg.*;
import com.fireFightingDroneSwarm.inf.log.SimEvent;
import com.fireFightingDroneSwarm.inf.util.SimLog;

import java.awt.geom.Point2D;
import java.net.*;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class SysSchedulerModel extends ModelBase {

    // ---------------------------------------------------------------------
    // Latest state snapshots received from other models
    // ---------------------------------------------------------------------
    volatile List<FireIncidentSnapshot> latestFires = List.of();
    volatile Map<Integer, FireIncidentSnapshot> latestFiresById = Map.of();

    volatile List<DroneSnapshot> latestDrones = List.of();
    volatile Map<Integer, DroneSnapshot> latestDronesById = Map.of();

    // ---------------------------------------------------------------------
    // Persistent scheduler state
    // ---------------------------------------------------------------------
    private final Map<Integer, MissionStageSnapshot> activeMissionsByDroneId = new ConcurrentHashMap<>();
    private final Map<Integer, Mission> superMissionsByIncident = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> incidentIdByDroneId = new ConcurrentHashMap<>();
    private final Map<Integer, Deque<Integer>> stageHistoryByIncident = new ConcurrentHashMap<>();
    private final Map<Integer, Float> confirmedDroppedByIncidentId = new ConcurrentHashMap<>();
    private final Map<Integer, Float> agentNeedByIncident = new ConcurrentHashMap<>();
    private final Map<Long, PendingDropAck> pendingDropAcks = new ConcurrentHashMap<>();
    final Set<Integer> schedulerOfflineDroneIds = ConcurrentHashMap.newKeySet();
    final ArrivalTimerFaultHandler arrivalTimerFaultHandler = new ArrivalTimerFaultHandler();

    // workload balancing: completed missions per drone
    private final Map<Integer, Integer> completedMissionCountByDroneId = new ConcurrentHashMap<>();

    // extinguished incidents archive (with drone ids that serviced them)
    private final List<ExtinguishedFireRecord> extinguishedFires =
            Collections.synchronizedList(new ArrayList<>());
    private final Set<Integer> archivedExtinguishedIncidentIds = ConcurrentHashMap.newKeySet();
    private final Map<Integer, Integer> lastFinishingDroneByIncident = new ConcurrentHashMap<>();

    private final AtomicInteger nextMissionId = new AtomicInteger(1);
    private final Object missionStateLock = new Object();
    private final List<MissionStageSnapshot> newMissionsThisCycle = new ArrayList<>();
    private final List<MissionStageSnapshot> removedMissionsThisCycle = new ArrayList<>();
    private long simElapsedMs = 0;
    private final AtomicLong accumulatedSimMs = new AtomicLong(0L);
    private final AtomicLong lastRealClockMs = new AtomicLong(0L);
    private long simEpochSeconds = -1;

    private final com.fireFightingDroneSwarm.inf.log.SimEventLog eventLog = new com.fireFightingDroneSwarm.inf.log.SimEventLog();
    private final Set<Integer> loggedDetectedFireIds = ConcurrentHashMap.newKeySet();

    // ---------------------------------------------------------------------
    // Networking sockets/threads
    // ---------------------------------------------------------------------
    private MulticastSocket fireSubSocket;
    private MulticastSocket droneSubSocket;
    private Thread fireSubThread;
    private Thread droneSubThread;
    private ScheduledExecutorService timeoutMonitor;
    private ScheduledExecutorService dispatchActivator;
    private ScheduledExecutorService droneStateSampler;
    private volatile byte[] latestDroneStatePayload;

    // ---------------------------------------------------------------------
    // Scheduling tuning parameters (rough calculations 'estimates' and can be adjusted)
    // ---------------------------------------------------------------------
    private static final double INTERCEPT_PATH_THRESHOLD_METERS = 100.0;
    private static final double DISTANCE_TIE_THRESHOLD_METERS = 50.0;
    private static final float FUEL_CONSUMPTION_FLIGHT = 0.25f;
    private static final float FUEL_CONSUMPTION_HOVER = 0.1f;
    private static final float AGENT_DROP_RATE = 5.0f;
    private static final float MIN_FUEL_RESERVE_BUFFER = 10.0f;
    private static final float MIN_AGENT_TO_DISPATCH = 10.0f;
    private static long STAGGERED_DISPATCH_DELAY_MS = 3_000L;
    private static final long DRONE_SUBSCRIPTION_SAMPLE_PERIOD_MS = 1000;
    private static final Point2D.Float BASE_LOCATION = new Point2D.Float(0, 0);
    private static final long DISPATCH_ACTIVATOR_PERIOD_MS = 100;

    private record PendingDropAck(int incidentId, float droppedAmount) {}

    public SysSchedulerModel() {
        super(
                Constants.SCHEDULER_COMMAND_PORT,
                MulticastGroups.groupForModel(Constants.SCHEDULER_MODEL_INDEX),
                Constants.SCHEDULER_MULTICAST_PORT,
                Constants.SCHEDULER_BROADCAST_PERIOD_MS
        );
    }

    @Override
    protected MessageType stateMessageType() {
        return MessageType.SCHEDULER_MODEL_STATE;
    }

    @Override
    protected void onStarted() {
        simEpochSeconds = loadEpochSecondsFromCsv();
        try {
            startFireSubscription();
            startDroneSubscription();
            timeoutMonitor = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "scheduler-timeout-monitor"));
            timeoutMonitor.scheduleAtFixedRate(this::processTimeoutChecks, 0, 100, TimeUnit.MILLISECONDS);
            droneStateSampler = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "scheduler-drone-state-sampler"));
            dispatchActivator = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "scheduler-dispatch-activator"));
            dispatchActivator.scheduleAtFixedRate(this::processDispatchActivation, 0, DISPATCH_ACTIVATOR_PERIOD_MS, TimeUnit.MILLISECONDS);
            droneStateSampler.scheduleAtFixedRate(this::applyLatestSampledDroneState, 0, DRONE_SUBSCRIPTION_SAMPLE_PERIOD_MS, TimeUnit.MILLISECONDS);

            System.out.println(SimLog.sim(simEpochSeconds, getSimElapsedMs()) + "[SysSchedulerModel] Started");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private long loadEpochSecondsFromCsv() {
        long min = -1;

        try (java.io.InputStream is = Constants.openFireIncidentCsvStream()) {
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

    /**
     * Receives reports from DroneManagement / Drone service.
     * Current payload:
     *   incidentId, droneId, stageId, subtypeCode, droppedAmount, finished
     */
    @Override
    protected void onCommand(MessageType type, PacketReader payload, SocketAddress from) {
        if (type == MessageType.DRONE_SERVICE_REPORT) {
            int incidentId = payload.getInt();
            int droneId = payload.getInt();
            int stageId = payload.getInt();
            ServiceUpdateSubtype subtype = ServiceUpdateSubtype.fromCode(payload.getInt());
            float droppedAmount = payload.getFloat();
            boolean finished = payload.getBool();

            if (droppedAmount > 0f) {
                sendFireIncidentServiceUpdate(
                        incidentId,
                        droneId,
                        stageId,
                        subtype,
                        droppedAmount,
                        finished,
                        this::handleDropAck
                );
            } else {
                sendFireIncidentServiceUpdate(incidentId, droneId, stageId, subtype, droppedAmount, finished);
            }

            if (subtype == ServiceUpdateSubtype.ARRIVED) {
                System.out.println(timestampPrefix()
                        + "[SysSchedulerModel] Drone " + droneId
                        + " arrived for Incident " + incidentId
                        + " (stage " + stageId + ")");
                clearArrivalDeadlineForStage(droneId, stageId);
                sendDropAgentCommand(droneId);
                FireIncidentSnapshot arrivedFire = latestFiresById.get(incidentId);
                int arrivedZone = (arrivedFire != null) ? arrivedFire.zoneId() : -1;
                eventLog.append(new SimEvent(
                        getSimElapsedMs(), "DRONE_ARRIVED", droneId, arrivedZone,
                        "incident=" + incidentId + ",stage=" + stageId));
            }

            synchronized (missionStateLock) {
                if (finished && removeMissionAssignmentMatchingStage(incidentId, droneId, stageId)) {
                    Mission superMission = superMissionsByIncident.get(incidentId);
                    if (superMission != null) {
                        superMission.incrementCompletedStageCount();
                        superMission.setMissionState(MissionState.ONGOING);
                    }
                    completedMissionCountByDroneId.merge(droneId, 1, Integer::sum);
                    System.out.println(timestampPrefix() + formatCompletionLog(droneId, incidentId));
                    FireIncidentSnapshot retFire = latestFiresById.get(incidentId);
                    int retZone = (retFire != null) ? retFire.zoneId() : -1;
                    eventLog.append(new SimEvent(
                            getSimElapsedMs(), "DRONE_RETURNED", droneId, retZone,
                            "incident=" + incidentId + ",stage=" + stageId));
                    lastFinishingDroneByIncident.put(incidentId, droneId);
                }
            }
            return;
        }

        if (type == MessageType.DRONE_FAULT_REPORT) {
            int droneId = payload.getInt();
            DroneFaultType faultType = DroneFaultType.fromCode(payload.getInt());
            String details = payload.getString();

            if (!faultType.isDirectSchedulerReportable()) {
                System.out.println(timestampPrefix() + "[SysSchedulerModel] Ignored inferred fault report: drone=" + droneId
                        + ", type=" + faultType + ", details='" + details
                        + "'. Scheduler infers this class via drone state/timeout.");
                return;
            }

            synchronized (missionStateLock) {
                schedulerOfflineDroneIds.add(droneId);
                Integer incidentId = incidentIdByDroneId.get(droneId);
                if (incidentId != null) {
                    suspendMissionAssignment(incidentId, droneId);
                }
            }

            System.out.println(timestampPrefix()
                    + "[SysSchedulerModel] Received drone fault report: drone=" + droneId
                    + ", type=" + faultType + ", details='" + details + "'.");
            Integer faultIncidentId = incidentIdByDroneId.get(droneId);
            FireIncidentSnapshot faultFire = (faultIncidentId != null)
                    ? latestFiresById.get(faultIncidentId) : null;
            int faultZone = (faultFire != null) ? faultFire.zoneId() : -1;
            eventLog.append(new SimEvent(
                    getSimElapsedMs(), "FAULT_DETECTED", droneId, faultZone,
                    "incident=" + (faultIncidentId != null ? faultIncidentId : -1)
                            + ",type=" + faultType + ",details=" + details));
            return;
        }

        if (type == MessageType.DRONE_FAULT_RESOLVED) {
            int droneId = payload.getInt();
            boolean hard = payload.getBool();
            String details = payload.getString();
            schedulerOfflineDroneIds.remove(droneId);
            System.out.println(timestampPrefix()
                    + "[SysSchedulerModel] Drone " + droneId
                    + " fault resolved. hard=" + hard + ", details='" + details + "'.");
        }
    }

    @Override
    protected void writeState(PacketWriter out) {
        long nowSimElapsedMs = getSimElapsedMs();

        if (simEpochSeconds < 0 && !latestFires.isEmpty()) {
            simEpochSeconds = latestFires.stream()
                    .mapToLong(FireIncidentSnapshot::time)
                    .min()
                    .orElse(0L);
        }

        // 1) Reconcile current assignments with latest world state (extinguished/faulted cleanup).
        reconcileMissionsWithLatestState();
        // 2) Plan new work: discover unassigned active fires and reserve candidate drones.
        assignNewMissions(latestFires, latestDrones);
        // 3) Broadcast currently active stages to downstream systems.
        List<MissionStageSnapshot> addedMissions;
        List<MissionStageSnapshot> removedMissions;
        synchronized (missionStateLock) {
            addedMissions = new ArrayList<>(newMissionsThisCycle);
            removedMissions = new ArrayList<>(removedMissionsThisCycle);
            newMissionsThisCycle.clear();
            removedMissionsThisCycle.clear();
        }


        out.putInt(addedMissions.size());
        for (MissionStageSnapshot m : addedMissions) {
            MissionCodec.write(out, m);
        }

        sendMissionDeltaToDroneManagement(addedMissions, removedMissions, nowSimElapsedMs);
    }

    // ---------------------------------------------------------------------
    // Reconciliation / mission maintenance
    // ---------------------------------------------------------------------

    void reconcileMissionsWithLatestState() {
        synchronized (missionStateLock) {
            List<MissionStageSnapshot> missions = new ArrayList<>(activeMissionsByDroneId.values());

            for (MissionStageSnapshot mission : missions) {
                FireIncidentSnapshot fire = latestFiresById.get(mission.fireIncidentId());
                DroneSnapshot drone = latestDronesById.get(mission.droneId());

                if (fire != null && fire.status() == FireIncidentStatus.EXTINGUISHED) {
                    Mission superMission = superMissionsByIncident.get(mission.fireIncidentId());
                    if (superMission != null) {
                        superMission.setMissionState(MissionState.EXTINGUISHED);
                        superMission.setActiveStageId(null);
                        superMission.setActiveDroneId(null);
                        for (MissionStageSnapshot staged : superMission.drainPlannedStages()) {
                            incidentIdByDroneId.remove(staged.droneId());
                        }
                    }
                    archiveExtinguishedIncident(mission.fireIncidentId(), mission.droneId());
                    removeMissionAssignment(mission.fireIncidentId(), mission.droneId());
                    continue;
                }

                if (drone == null
                        || drone.status() == DroneEnums.DroneStatus.FAULT_DETECTED
                        || drone.status() == DroneEnums.DroneStatus.SHUTDOWN) {
                    suspendMissionAssignment(mission.fireIncidentId(), mission.droneId());
                }
            }
        }
    }

    /**
    // ---------------------------------------------------------------------
    // task #2: Main scheduling algorithm
    //
    // Implements:
    //  1) No duplicate assignments
    //  2) Only available drones get new missions
    //  3) En-route intercept if:
    //       - new fire is active
    //       - it is on path to current target
    //       - severity matches current target severity
    //  4) Load balancing:
    //       - still consider distance/ETA
    //       - when candidates are near-equal, prefer lower completed-count drone
    // ---------------------------------------------------------------------
     **/

    void assignNewMissions(List<FireIncidentSnapshot> fires, List<DroneSnapshot> drones) {
        synchronized (missionStateLock) {

            // Build candidate list of fires that still require work and are not fully staffed.
            List<FireIncidentSnapshot> candidateFires = new ArrayList<>();
            for (FireIncidentSnapshot fire : fires) {
                if (!isActiveFire(fire)) continue;
                if (archivedExtinguishedIncidentIds.contains(fire.incidentId())) continue;
                int required = requiredDroneCountForSeverity(fire.severity());
                if (countAssignedDronesForIncident(fire.incidentId()) >= required) continue;
                candidateFires.add(fire);
            }

            // Highest severity first, then older fires first
            candidateFires.sort(this::compareFirePriority);

            for (FireIncidentSnapshot fire : candidateFires) {

                int requiredDroneCount = requiredDroneCountForSeverity(fire.severity());
                int currentlyAssigned = countAssignedDronesForIncident(fire.incidentId());

                Mission superMission = ensureSuperMission(fire.incidentId());

                if (loggedDetectedFireIds.add(fire.incidentId())) {
                    eventLog.append(new SimEvent(
                            getSimElapsedMs(), "FIRE_DETECTED", -1, fire.zoneId(),
                            "incident=" + fire.incidentId() + ",severity=" + fire.severity()));
                }

                MissionStageSnapshot interceptMission = tryInterceptAssignment(fire);
                if (interceptMission != null) {
                    registerMission(interceptMission);
                    DroneSnapshot assignedDrone = latestDronesById.get(interceptMission.droneId());

                    if (assignedDrone != null) {
                        System.out.println(timestampPrefix() + formatAssignmentLog(assignedDrone, fire));
                        System.out.println(timestampPrefix() + formatServiceCountsLog(buildActiveAssignmentCountsSnapshot()));
                    }
                    continue;
                }

                // ---------------------------------------------------------
                // Phase 2: normal assignment to an available drone
                // ---------------------------------------------------------
                int dronesNeeded = requiredDroneCount - currentlyAssigned;
                List<DroneSnapshot> pool = new ArrayList<>(drones);
                long now = getSimElapsedMs();
                boolean incidentAlreadyServiced = currentlyAssigned >= requiredDroneCount;

                // Create staged assignments for this incident.
                // Slot 0 dispatches immediately; later slots are delayed by STAGGERED_DISPATCH_DELAY_MS.
                int plannedCount = 0;
                for (int slot = 0; slot < dronesNeeded; slot++) {
                    float trueDeficit = computeTrueDeficit(fire, superMission);
                    if (trueDeficit <= 0f) break;

                    int remainingSlots = Math.max(1, dronesNeeded - slot);
                    DroneSnapshot selectedDrone = chooseBestAvailableDrone(fire, pool, trueDeficit, remainingSlots);
                    if (selectedDrone == null) break;

                    float plannedDrop = plannedDropAmountForStage(selectedDrone, trueDeficit, remainingSlots);
                    if (plannedDrop <= 0f) {
                        pool.removeIf(d -> d.id() == selectedDrone.id());
                        continue;
                    }
                    // Replacement stages for partially staffed incidents launch immediately.
                    long dispatchNotBeforeMs = incidentAlreadyServiced
                            ? now
                            : now + (slot * STAGGERED_DISPATCH_DELAY_MS);

                    MissionStageSnapshot mission = new MissionStageSnapshot(
                            nextMissionId.getAndIncrement(),
                            fire.incidentId(),
                            selectedDrone.id(),
                            MissionState.DRONE_ASSIGNED,
                            fire.location(),
                            plannedDrop,
                            dispatchNotBeforeMs
                    );

                    superMission.enqueueStage(mission);
                    // Reserve drone early so other incidents cannot claim it while waiting in queue.
                    incidentIdByDroneId.put(selectedDrone.id(), fire.incidentId());
                    plannedCount++;

                    pool.removeIf(d -> d.id() == selectedDrone.id());
                    System.out.println(timestampPrefix() + formatAssignmentLog(selectedDrone, fire));
                    // System.out.println(timestampPrefix() + formatServiceCountsLog(buildActiveAssignmentCountsSnapshot()));
                }

                if (plannedCount > 0) {
                    superMission.setMissionState(MissionState.DRONE_ASSIGNED);
                }

            }
        }
    }

    /*** task #2: choose drone based on:
     * Primary criterion: efficiency (distance / ETA proxy)
     * load balancing:
     *      - Distance factor
     *      - number of missions accomplished
     **/
     DroneSnapshot chooseBestAvailableDrone(FireIncidentSnapshot fire,
                                            List<DroneSnapshot> drones,
                                            float trueDeficit,
                                            int remainingSlots) {
        DroneSnapshot best = null;
        double bestDistance = Double.MAX_VALUE;
        int bestCompletedCount = Integer.MAX_VALUE;

        for (DroneSnapshot d : drones) {
            float plannedDrop = plannedDropAmountForStage(d, trueDeficit, remainingSlots);
            if (!isDroneAvailableForNewMission(d, fire.location(), plannedDrop)) continue;

            double distance = d.location().distance(fire.location());
            int completedCount = completedMissionCountByDroneId.getOrDefault(d.id(), 0);

            if (best == null) {
                best = d;
                bestDistance = distance;
                bestCompletedCount = completedCount;
                continue;
            }

            // Primary criterion: efficiency (distance / ETA proxy)
            if (distance + 1e-9 < bestDistance - DISTANCE_TIE_THRESHOLD_METERS) {
                best = d;
                bestDistance = distance;
                bestCompletedCount = completedCount;
                continue;
            }

            // Tie / near-tie criterion: load balancing
            if (Math.abs(distance - bestDistance) <= DISTANCE_TIE_THRESHOLD_METERS) {
                if (completedCount < bestCompletedCount) {
                    best = d;
                    bestDistance = distance;
                    bestCompletedCount = completedCount;
                    continue;
                }

                // Stable final tie-breaker
                if (completedCount == bestCompletedCount && d.id() < best.id()) {
                    best = d;
                    bestDistance = distance;
                    bestCompletedCount = completedCount;
                }
            }
        }

        return best;
    }

    DroneSnapshot chooseBestAvailableDrone(FireIncidentSnapshot fire, List<DroneSnapshot> drones) {
        float defaultDeficit = fire == null ? 0f : Math.max(0f, fire.remainingAgentNeeded());
        return chooseBestAvailableDrone(fire, drones, defaultDeficit, 1);
    }

    /**
     * Intercept rule: task #5
     * If a drone is already en route to Fire B and Fire A becomes active,
     * and A is on the path from drone -> B, and severities match,
     * then reroute the drone to A first.
     *
     * Busy drones should NOT receive new missions unless this reroute rule is satisfied.
     */
     MissionStageSnapshot tryInterceptAssignment(FireIncidentSnapshot newFire) {
        MissionStageSnapshot bestReplacement = null;
        MissionStageSnapshot oldMissionToSuspend = null;
        double bestDetourCost = Double.MAX_VALUE;

        for (MissionStageSnapshot currentMission : activeMissionsByDroneId.values()) {
            Mission superMission = superMissionsByIncident.get(currentMission.fireIncidentId());
            if (superMission.getMissionState() != MissionState.DRONE_ASSIGNED) continue;

            DroneSnapshot drone = latestDronesById.get(currentMission.droneId());
            FireIncidentSnapshot currentTargetFire = latestFiresById.get(currentMission.fireIncidentId());

            if (drone == null || currentTargetFire == null) continue;
            if (schedulerOfflineDroneIds.contains(drone.id())) continue;
            if (!isDroneStateInterceptable(drone.status())) continue;

            // rule: severity must match
            if (newFire.severity() != currentTargetFire.severity()) continue;
            if (newFire.incidentId() == currentTargetFire.incidentId()) continue;

            // rule: new fire must be on path to current target
            if (!isOnPath(drone.location(), currentTargetFire.location(), newFire.location(), INTERCEPT_PATH_THRESHOLD_METERS)) {
                continue;
            }

            double detourCost = detourCost(drone.location(), newFire.location(), currentTargetFire.location());
            if (detourCost < bestDetourCost) {
                bestDetourCost = detourCost;
                oldMissionToSuspend = currentMission;

                Mission newFireMission = ensureSuperMission(newFire.incidentId());
                float trueDeficit = computeTrueDeficit(newFire, newFireMission);
                if (trueDeficit <= 0f) continue;
                float plannedDrop = plannedDropAmountForStage(drone, trueDeficit, 1);
                if (drone.fuelLevel() < requiredFuelForStage(drone, newFire.location(), plannedDrop)) continue;
                bestReplacement = new MissionStageSnapshot(
                        nextMissionId.getAndIncrement(),
                        newFire.incidentId(),
                        drone.id(),
                        MissionState.DRONE_ASSIGNED,
                        newFire.location(),
                        plannedDrop,
                        getSimElapsedMs()
                );
            }
        }

        if (bestReplacement != null && oldMissionToSuspend != null) {
            FireIncidentSnapshot oldFire = latestFiresById.get(oldMissionToSuspend.fireIncidentId());
            FireIncidentSnapshot newFireArrived = latestFiresById.get(bestReplacement.fireIncidentId());

            suspendMissionAssignment(oldMissionToSuspend.fireIncidentId(), oldMissionToSuspend.droneId());

            if (oldFire != null && newFireArrived != null) {
                System.out.println(timestampPrefix()
                        + formatInterceptLog(bestReplacement.droneId(), oldFire.zoneId(), newFireArrived.zoneId()));
            }
        }

        return bestReplacement;
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private boolean isActiveFire(FireIncidentSnapshot fire) {
        return fire.status() == FireIncidentStatus.REPORTED
                || fire.status() == FireIncidentStatus.DRONE_REQUESTED;
    }

    private int compareFirePriority(FireIncidentSnapshot a, FireIncidentSnapshot b) {
        int sev = Integer.compare(severityRank(b.severity()), severityRank(a.severity()));
        if (sev != 0) return sev;

        // Older fire first
        int timeCmp = Long.compare(a.time(), b.time());
        if (timeCmp != 0) return timeCmp;

        return Integer.compare(a.incidentId(), b.incidentId());
    }

    private int severityRank(FireSeverity severity) {
        return switch (severity) {
            case HIGH -> 3;
            case MODERATE -> 2;
            case LOW -> 1;
        };
    }

    private int requiredDroneCountForSeverity(FireSeverity severity) {
        return switch (severity) {
            case HIGH -> 3;
            case MODERATE -> 2;
            case LOW -> 1;
        };
    }

    private float plannedDropAmountForStage(DroneSnapshot drone, float deficit, int remainingSlots) {
        float perDroneTarget = deficit / (float) Math.max(1, remainingSlots);
        return Math.min(drone.agentTankLevel(), perDroneTarget);
    }

    private float computeTrueDeficit(FireIncidentSnapshot fire, Mission superMission) {
        float reportedNeed = getEffectiveRemainingNeed(fire);
        float queuedAgent = superMission.getPlannedAgentTotal();
        float enRouteAgent = getOutstandingEnRouteAgent(superMission);
        return reportedNeed - queuedAgent - enRouteAgent;
    }

    private float getEffectiveRemainingNeed(FireIncidentSnapshot fire) {
        return agentNeedByIncident.getOrDefault(fire.incidentId(), fire.remainingAgentNeeded());
    }

    private float getOutstandingEnRouteAgent(Mission superMission) {
        float enRouteTotal = 0.0f;
        for (Integer droneId : superMission.getActiveDroneIds()) {
            MissionStageSnapshot activeStage = activeMissionsByDroneId.get(droneId);
            if (activeStage == null) continue;
            enRouteTotal += activeStage.plannedDropAmount();
        }

        float confirmedDropped = confirmedDroppedByIncidentId.getOrDefault(superMission.getFireIncidentId(), 0f);
        return Math.max(0f, enRouteTotal - confirmedDropped);
    }

    private int countAssignedDronesForIncident(int incidentId) {
        int activeCount = (int) activeMissionsByDroneId.values().stream()
                .filter(m -> m.fireIncidentId() == incidentId)
                .count();
        Mission superMission = superMissionsByIncident.get(incidentId);
        int plannedCount = (superMission != null) ? superMission.getPlannedStageCount() : 0;
        return activeCount + plannedCount;
    }

    private boolean hasActiveAssignmentsForIncident(int incidentId) {
        return activeMissionsByDroneId.values().stream()
                .anyMatch(m -> m.fireIncidentId() == incidentId);
    }

    void activateReadyPlannedStages() {
        synchronized (missionStateLock) {
            long now = getSimElapsedMs();
            for (Mission mission : superMissionsByIncident.values()) {
                if (mission.getMissionState() == MissionState.EXTINGUISHED) continue;
                // Drain all stages that are ready "now" so multiple drones can launch in one scheduler tick.
                MissionStageSnapshot stage;
                while ((stage = mission.pollPlannedStageIfReady(now)) != null) {
                    registerMission(stage);
                }
            }
        }
    }

    private boolean isDroneAvailableForNewMission(DroneSnapshot d,
                                                  Point2D.Float fireLocation,
                                                  float plannedDropAmount) {
        if (d == null) return false;
        if (d.status() != DroneEnums.DroneStatus.IDLE  &&
                d.status() != DroneEnums.DroneStatus.BACK_TO_BASE &&
                d.status() != DroneEnums.DroneStatus.DOCKED) return false;
        if (schedulerOfflineDroneIds.contains(d.id())) return false;
        if (incidentIdByDroneId.containsKey(d.id())) return false;
        if (d.agentTankLevel() < MIN_AGENT_TO_DISPATCH) return false;
        return d.fuelLevel() >= requiredFuelForStage(d, fireLocation, plannedDropAmount);
    }

    private float requiredFuelForStage(DroneSnapshot drone, Point2D.Float fireLocation, float plannedDropAmount) {
        if (drone == null || fireLocation == null) return Float.MAX_VALUE;

        float safeSpeed = Math.max(1.0f, drone.speed());
        float clampedDrop = Math.max(0f, plannedDropAmount);

        float fuelToFire = (float) (drone.location().distance(fireLocation) / safeSpeed) * FUEL_CONSUMPTION_FLIGHT;
        float fuelWhileDropping = (clampedDrop / AGENT_DROP_RATE) * FUEL_CONSUMPTION_HOVER;
        float fuelToBase = (float) (fireLocation.distance(BASE_LOCATION) / safeSpeed) * FUEL_CONSUMPTION_FLIGHT;
        return fuelToFire + fuelWhileDropping + fuelToBase + MIN_FUEL_RESERVE_BUFFER;
    }

    private boolean isDroneStateInterceptable(DroneEnums.DroneStatus status) {
        return status == DroneEnums.DroneStatus.EN_ROUTE ;
    }

    private void registerMission(MissionStageSnapshot mission) {
        // ...existing code...
        synchronized (missionStateLock) {
            // Active map is keyed by drone, enabling multiple active stages for the same incident.
            activeMissionsByDroneId.put(mission.droneId(), mission);
            newMissionsThisCycle.add(mission);

            incidentIdByDroneId.put(mission.droneId(), mission.fireIncidentId());

            Mission superMission = ensureSuperMission(mission.fireIncidentId());
            superMission.incrementAssignmentAttempts();
            superMission.incrementStageCount();
            superMission.addServicedDroneId(mission.droneId());
            superMission.addActiveAssignment(mission.stageId(), mission.droneId());
            superMission.setMissionState(MissionState.DRONE_ASSIGNED);

            stageHistoryByIncident
                    .computeIfAbsent(mission.fireIncidentId(), ignored -> new ArrayDeque<>())
                    .addLast(mission.stageId());

            DroneSnapshot droneSnapshot = latestDronesById.get(mission.droneId());
            if (droneSnapshot != null) {
                // Use simElapsedMs as launch time for consistent simulation-time-based deadline calculation
                long launchSimElapsedMs = Math.max(getSimElapsedMs(), mission.dispatchNotBeforeMs());
                double distance = droneSnapshot.location().distance(mission.targetLocation());
                arrivalTimerFaultHandler.registerTravelDeadlineFromEstimate(
                        mission.stageId(),
                        distance,
                        droneSnapshot.speed(),
                        launchSimElapsedMs
                );
            }
        }
        sendFireIncidentServiceUpdate(
                mission.fireIncidentId(),
                mission.droneId(),
                mission.stageId(),
                ServiceUpdateSubtype.DISPATCHED,
                0f,
                false
        );
        FireIncidentSnapshot dispatchFire = latestFiresById.get(mission.fireIncidentId());
        int dispatchZone = (dispatchFire != null) ? dispatchFire.zoneId() : -1;
        eventLog.append(new SimEvent(
                getSimElapsedMs(), "DRONE_DISPATCHED", mission.droneId(), dispatchZone,
                "incident=" + mission.fireIncidentId() + ",stage=" + mission.stageId()));
    }

    private void removeMissionAssignment(int incidentId, int droneId) {
        MissionStageSnapshot removed;
        synchronized (missionStateLock) {
            removed = activeMissionsByDroneId.remove(droneId);
            if (removed != null) {
                removedMissionsThisCycle.add(removed);
            }
        }
        incidentIdByDroneId.remove(droneId);
        if (removed != null) {
            arrivalTimerFaultHandler.clearTravelDeadline(removed.stageId());
        }

        Mission superMission = superMissionsByIncident.get(incidentId);
        if (superMission != null) {
            if (removed != null) {
                superMission.removeActiveAssignment(removed.stageId(), removed.droneId());
            }
            if (superMission.getMissionState() != MissionState.EXTINGUISHED) {
                superMission.setMissionState(
                        hasActiveAssignmentsForIncident(incidentId)
                                ? MissionState.DRONE_ASSIGNED
                                : MissionState.ONGOING
                );
            }
        }
    }

    private void suspendMissionAssignment(int incidentId, int droneId) {
        MissionStageSnapshot current;
        synchronized (missionStateLock) {
            current = activeMissionsByDroneId.remove(droneId);
            if (current != null) {
                removedMissionsThisCycle.add(current);
            }
        }
        incidentIdByDroneId.remove(droneId);
        if (current != null) {
            arrivalTimerFaultHandler.clearTravelDeadline(current.stageId());
        }

        Mission superMission = superMissionsByIncident.get(incidentId);
        if (superMission != null) {
            if (current != null) {
                superMission.removeActiveAssignment(current.stageId(), current.droneId());
            }
            superMission.setMissionState(
                    hasActiveAssignmentsForIncident(incidentId)
                            ? MissionState.DRONE_ASSIGNED
                            : MissionState.SUSPENDED
            );
        }

        if (current != null) {
            sendFireIncidentServiceUpdate(
                    incidentId,
                    droneId,
                    current.stageId(),
                    ServiceUpdateSubtype.SUSPENDED,
                    0f,
                    false
            );
        }
    }

    private boolean removeMissionAssignmentMatchingStage(int incidentId, int droneId, int stageId) {
        MissionStageSnapshot current = activeMissionsByDroneId.get(droneId);
        if (current == null) return false;
        if (current.droneId() != droneId || current.stageId() != stageId) return false;
        removeMissionAssignment(incidentId, droneId);
        return true;
    }

    private Mission ensureSuperMission(int incidentId) {
        return superMissionsByIncident.computeIfAbsent(
                incidentId,
                id -> new Mission(id, id, MissionState.ONGOING)
        );
    }

    private void archiveExtinguishedIncident(int incidentId, int droneId) {
        if (!archivedExtinguishedIncidentIds.add(incidentId)) return;

        Mission superMission = superMissionsByIncident.get(incidentId);
        if (superMission != null) {
            superMission.setMissionState(MissionState.EXTINGUISHED);
            superMission.setActiveStageId(null);
            superMission.setActiveDroneId(null);
        }

        FireIncidentSnapshot fire = latestFiresById.get(incidentId);
        int zoneId = (fire != null) ? fire.zoneId() : -1;
        FireSeverity severity = (fire != null) ? fire.severity() : FireSeverity.LOW;

        extinguishedFires.add(
                new ExtinguishedFireRecord(
                        incidentId,
                        zoneId,
                        severity,
                        droneId,
                        getSimElapsedMs()
                )
        );

        eventLog.append(new SimEvent(
                getSimElapsedMs(), "FIRE_EXTINGUISHED", droneId, zoneId,
                "incident=" + incidentId + ",severity=" + severity));
    }

    private static double detourCost(java.awt.geom.Point2D.Float dronePos,
                                     java.awt.geom.Point2D.Float newTarget,
                                     java.awt.geom.Point2D.Float oldTarget) {
        double direct = dronePos.distance(oldTarget);
        double viaNew = dronePos.distance(newTarget) + newTarget.distance(oldTarget);
        return viaNew - direct;
    }

    /**
     * Returns true if candidate point is on/near the line segment start->end.
     */
    static boolean isOnPath(java.awt.geom.Point2D.Float start,
                                    java.awt.geom.Point2D.Float end,
                                    java.awt.geom.Point2D.Float candidate,
                                    double threshold) {

        double segLenSq = squaredDistance(start.x, start.y, end.x, end.y);
        if (segLenSq == 0.0) return false;

        double t = ((candidate.x - start.x) * (end.x - start.x)
                + (candidate.y - start.y) * (end.y - start.y)) / segLenSq;

        if (t < 0.0 || t > 1.0) return false;

        double projX = start.x + t * (end.x - start.x);
        double projY = start.y + t * (end.y - start.y);

        double perpendicular = Math.hypot(candidate.x - projX, candidate.y - projY);
        return perpendicular <= threshold;
    }

    private static double squaredDistance(double x1, double y1, double x2, double y2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        return dx * dx + dy * dy;
    }

    private void clearArrivalDeadlineForStage(int droneId, int stageId) {
        arrivalTimerFaultHandler.clearTravelDeadline(stageId);
    }

    void detectArrivalTimeoutFaults() {
        synchronized (missionStateLock) {
            long nowSimElapsedMs = getSimElapsedMs();
            // Use simElapsedMs for timeout comparison to match simulation-time-based deadline calculation
            List<Integer> expiredStages = arrivalTimerFaultHandler.findExpiredTravelStages(nowSimElapsedMs);
            for (Integer stageId : expiredStages) {
                // Resolve by stage id because one incident may have multiple active drones concurrently.
                MissionStageSnapshot mission = activeMissionsByDroneId.values().stream()
                        .filter(m -> m.stageId() == stageId)
                        .findFirst()
                        .orElse(null);
                if (mission == null) {
                    arrivalTimerFaultHandler.clearTravelDeadline(stageId);
                    continue;
                }
                Long deadline = arrivalTimerFaultHandler.getTravelDeadline(stageId);
                schedulerOfflineDroneIds.add(mission.droneId());
                sendDeclareDroneFaulted(mission.droneId(), false, "Stage arrival timeout");
                suspendMissionAssignment(mission.fireIncidentId(), mission.droneId());
                arrivalTimerFaultHandler.clearTravelDeadline(stageId);
                long overdueMs = (deadline == null) ? 0L : (nowSimElapsedMs - deadline);
                System.out.println(timestampPrefix()
                        + "[SysSchedulerModel] Fault detected by stage arrival timeout: Drone "
                        + mission.droneId() + " likely stuck for incident "
                        + mission.fireIncidentId() + " (overdue=" + overdueMs + "ms). Drone marked offline and stage rerouted.");
            }
        }
    }

    private void processTimeoutChecks() {
        try {
            detectArrivalTimeoutFaults();
        } catch (RuntimeException e) {
            System.err.println(SimLog.sim(simEpochSeconds, getSimElapsedMs()) + "[SysSchedulerModel] Timeout monitor recovered from runtime error: " + e);
        }
    }

    private void processDispatchActivation() {
        try {
            // Activation remains simulation-time gated by dispatchNotBeforeMs <= simElapsedMs.
            activateReadyPlannedStages();
        } catch (RuntimeException e) {
            System.err.println(SimLog.sim(simEpochSeconds, getSimElapsedMs()) + "[SysSchedulerModel] Dispatch activator recovered from runtime error: " + e);
        }
    }

    void recordConfirmedDrop(int incidentId, float droppedAmount) {
        if (droppedAmount <= 0f) return;

        synchronized (missionStateLock) {
            confirmedDroppedByIncidentId.merge(incidentId, droppedAmount, Float::sum);
            FireIncidentSnapshot authoritativeFire = latestFiresById.get(incidentId);
            if (authoritativeFire != null) {
                float optimisticNeed = agentNeedByIncident.getOrDefault(
                        incidentId,
                        authoritativeFire.remainingAgentNeeded()
                );
                agentNeedByIncident.put(incidentId, Math.max(0f, optimisticNeed - droppedAmount));
            }
        }
    }

    void resetSnapshotDerivedDropState() {
        synchronized (missionStateLock) {
            pendingDropAcks.clear();
            confirmedDroppedByIncidentId.clear();
            agentNeedByIncident.clear();
        }
    }

    private void handleDropAck(long messageId) {
        PendingDropAck pending;
        synchronized (missionStateLock) {
            pending = pendingDropAcks.remove(messageId);
        }

        if (pending == null) return; // No matching pending drop, returns to avoid double-recording from ACK that is received after the snapshot-derived state is reset.
        recordConfirmedDrop(pending.incidentId(), pending.droppedAmount());
    }

    // ---------------------------------------------------------------------
    // Fire/drone update forwarding
    // ---------------------------------------------------------------------

    private void sendFireIncidentServiceUpdate(int incidentId, int droneId, int stageId, ServiceUpdateSubtype subtype, float droppedAmount, boolean finished) {
        sendFireIncidentServiceUpdate(incidentId, droneId, stageId, subtype, droppedAmount, finished, null);
    }

    private void sendFireIncidentServiceUpdate(int incidentId,
                                               int droneId,
                                               int stageId,
                                               ServiceUpdateSubtype subtype,
                                               float droppedAmount,
                                               boolean finished,
                                               java.util.function.LongConsumer onAck) {
        if (getMessageSender() == null) return;

        PacketWriter payload = new PacketWriter();
        payload.putInt(incidentId);
        payload.putInt(droneId);
        payload.putInt(stageId);
        payload.putInt(subtype.code());
        payload.putFloat(droppedAmount);
        payload.putBool(finished);

        long messageId = getMessageSender().sendReliably(
                new InetSocketAddress(Constants.FIRE_INCIDENT_HOST, Constants.FIRE_INCIDENT_COMMAND_PORT),
                MessageType.FIRE_INCIDENT_SERVICE_UPDATE,
                payload,
                onAck
        );

        if (onAck != null && droppedAmount > 0f && messageId >= 0L) {
            pendingDropAcks.put(messageId, new PendingDropAck(incidentId, droppedAmount));
        }
    }

    private void sendMissionDeltaToDroneManagement(List<MissionStageSnapshot> addedMissions, List<MissionStageSnapshot> removedMissions, long simElapsedMs) {
        if (getMessageSender() == null) return;

        // Send added missions
        if (!addedMissions.isEmpty()) {
            PacketWriter addPayload = new PacketWriter();
            addPayload.putInt(addedMissions.size());
            for (MissionStageSnapshot m : addedMissions) {
                MissionCodec.write(addPayload, m);
            }
            addPayload.putLong(simElapsedMs);

            getMessageSender().sendReliably(
                    new InetSocketAddress(Constants.DRONE_MGMT_HOST, Constants.DRONE_MGMT_COMMAND_PORT),
                    MessageType.DRONE_MISSION_ADD,
                    addPayload
            );
        }

        // Send removed missions
        if (!removedMissions.isEmpty()) {
            PacketWriter removePayload = new PacketWriter();
            removePayload.putInt(removedMissions.size());
            for (MissionStageSnapshot m : removedMissions) {
                MissionCodec.write(removePayload, m);
            }
            removePayload.putLong(simElapsedMs);

            getMessageSender().sendReliably(
                    new InetSocketAddress(Constants.DRONE_MGMT_HOST, Constants.DRONE_MGMT_COMMAND_PORT),
                    MessageType.DRONE_MISSION_REMOVE,
                    removePayload
            );
        }
    }


    private void sendDropAgentCommand(int droneId) {
        if (getMessageSender() == null) return;

        PacketWriter payload = new PacketWriter();
        payload.putInt(droneId);

        getMessageSender().sendReliably(
                new InetSocketAddress(Constants.DRONE_MGMT_HOST, Constants.DRONE_MGMT_COMMAND_PORT),
                MessageType.DROP_AGENT,
                payload
        );
        System.out.println(timestampPrefix()
                + "[SysSchedulerModel] Authorized Drone " + droneId + " to drop agent.");
    }

    private void sendDeclareDroneFaulted(int droneId, boolean hard, String details) {
        if (getMessageSender() == null) return;

        PacketWriter payload = new PacketWriter();
        payload.putInt(droneId);
        payload.putBool(hard);
        payload.putString(details == null ? "" : details);

        getMessageSender().sendReliably(
                new InetSocketAddress(Constants.DRONE_MGMT_HOST, Constants.DRONE_MGMT_COMMAND_PORT),
                MessageType.DECLARE_DRONE_FAULTED,
                payload
        );
        System.out.println(timestampPrefix()
                + "[SysSchedulerModel] Declared Drone " + droneId + " faulted. hard=" + hard + ".");
    }

    // ---------------------------------------------------------------------
    // Logging helpers
    // ---------------------------------------------------------------------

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

    private String timestampPrefix() { // CHANGED: delegate simulation timestamp formatting to shared helper
        return SimLog.sim(simEpochSeconds, getSimElapsedMs());
    }

    static String formatAssignmentLog(DroneSnapshot drone, FireIncidentSnapshot fire) {
        return String.format(
                "[SysSchedulerModel] Assigned Drone %d -> Incident %d (Zone %d, Severity %s)",
                drone.id(),
                fire.incidentId(),
                fire.zoneId(),
                fire.severity()
        );
    }

    static String formatCompletionLog(int droneId, int incidentId) {
        return String.format(
                "[SysSchedulerModel] Drone %d completed Incident %d",
                droneId,
                incidentId
        );
    }

    static String formatInterceptLog(int droneId, int fromZoneId, int toZoneId) {
        return String.format(
                "[SysSchedulerModel] Intercept triggered: rerouting Drone %d from Zone %d to Zone %d",
                droneId,
                fromZoneId,
                toZoneId
        );
    }

    static String formatServiceCountsLog(Map<Integer, Integer> countsByDroneId) {
        if (countsByDroneId.isEmpty()) {
            return "[SysSchedulerModel] Service counts: none";
        }

        TreeMap<Integer, Integer> sorted = new TreeMap<>(countsByDroneId);
        StringJoiner joiner = new StringJoiner(", ");

        for (Map.Entry<Integer, Integer> entry : sorted.entrySet()) {
            joiner.add("Drone" + entry.getKey() + "=" + entry.getValue());
        }

        return "[SysSchedulerModel] Service counts: " + joiner;
    }

    private Map<Integer, Integer> buildActiveAssignmentCountsSnapshot() {
        Map<Integer, Integer> counts = new HashMap<>();
        for (Integer droneId : incidentIdByDroneId.keySet()) {
            counts.merge(droneId, 1, Integer::sum);
        }
        return counts;
    }

    // ---------------------------------------------------------------------
    // Subscriptions
    // ---------------------------------------------------------------------

    private void startFireSubscription() throws Exception {
        InetAddress group = MulticastGroups.groupForModel(Constants.FIRE_INCIDENT_MODEL_INDEX);

        fireSubSocket = new MulticastSocket(Constants.FIRE_INCIDENT_MULTICAST_PORT);
        fireSubSocket.setReuseAddress(true);
        fireSubSocket.joinGroup(group);

        fireSubThread = new Thread(() -> subscriptionLoop(fireSubSocket, true), "scheduler-fire-sub");
        fireSubThread.start();
    }

    private void startDroneSubscription() throws Exception {
        InetAddress group = MulticastGroups.groupForModel(Constants.DRONE_MGMT_MODEL_INDEX);

        droneSubSocket = new MulticastSocket(Constants.DRONE_MGMT_MULTICAST_PORT);
        droneSubSocket.setReuseAddress(true);
        droneSubSocket.joinGroup(group);

        droneSubThread = new Thread(() -> subscriptionLoop(droneSubSocket, false), "scheduler-drone-sub");
        droneSubThread.start();
    }

    private void applyLatestSampledDroneState() {
        try {
            byte[] payload = latestDroneStatePayload;
            if (payload == null) return;

            latestDroneStatePayload = null;
            List<DroneSnapshot> list = parseDroneState(payload);
            latestDrones = list;

            Map<Integer, DroneSnapshot> map = new HashMap<>();
            for (DroneSnapshot d : list) {
                map.put(d.id(), d);
            }
            latestDronesById = Map.copyOf(map);
        } catch (RuntimeException e) {
            System.err.println(SimLog.sim(simEpochSeconds, getSimElapsedMs()) + "[SysSchedulerModel] Failed to apply sampled drone state: " + e);
        }
    }

    private void subscriptionLoop(MulticastSocket socket, boolean fire) {
        byte[] buf = new byte[65507];

        while (true) {
            try {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                socket.receive(pkt);

                UdpFrame.Parsed parsed = UdpFrame.unpack(pkt.getData(), pkt.getLength());
                if (parsed == null) continue;

                if (fire && parsed.type() == MessageType.FIRE_INCIDENT_MODEL_STATE) {
                    List<FireIncidentSnapshot> list = parseFireState(parsed.payload());
                    latestFires = list;

                    Map<Integer, FireIncidentSnapshot> map = new HashMap<>();
                    for (FireIncidentSnapshot f : list) {
                        map.put(f.incidentId(), f);
                    }
                    latestFiresById = Map.copyOf(map);
                    resetSnapshotDerivedDropState();

                    for (FireIncidentSnapshot f : list) {
                        if (f.status() == FireIncidentStatus.EXTINGUISHED) {
                            int lastDrone = lastFinishingDroneByIncident.getOrDefault(f.incidentId(), -1);
                            archiveExtinguishedIncident(f.incidentId(), lastDrone);
                        }
                    }

                } else if (!fire && parsed.type() == MessageType.DRONE_MGMT_MODEL_STATE) {
                    latestDroneStatePayload = Arrays.copyOf(parsed.payload(), parsed.payload().length);
                }

            } catch (Exception e) {
                return;
            }
        }
    }

    private List<FireIncidentSnapshot> parseFireState(byte[] payload) {
        PacketReader r = new PacketReader(payload);
        int count = r.getInt();

        ArrayList<FireIncidentSnapshot> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(FireIncidentCodec.read(r));
        }
        return List.copyOf(list);
    }

    private List<DroneSnapshot> parseDroneState(byte[] payload) {
        PacketReader r = new PacketReader(payload);
        int count = r.getInt();

        ArrayList<DroneSnapshot> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(DroneCodec.read(r));
        }
        return List.copyOf(list);
    }

    @Override
    protected void onStopped() {
        if (droneStateSampler != null) droneStateSampler.shutdownNow();
        if (dispatchActivator != null) dispatchActivator.shutdownNow();
        if (timeoutMonitor != null) timeoutMonitor.shutdownNow();
        if (fireSubSocket != null) fireSubSocket.close();
        if (droneSubSocket != null) droneSubSocket.close();
    }

    public static void main(String[] args) throws Exception {
        Constants.SetFromRuntimeConfig();

        try (SysSchedulerModel model = new SysSchedulerModel()) {
            Runtime.getRuntime().addShutdownHook(new Thread(model::close));
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }
    }

    // ---------------------------------------------------------------------
    // getters for testing
    // ---------------------------------------------------------------------

    Map<Integer, MissionStageSnapshot> getActiveMissionsByDroneId() {
        return activeMissionsByDroneId;
    }


    Map<Integer, Integer> getIncidentIdByDroneId() {
        return incidentIdByDroneId;
    }

    List<?> getExtinguishedFires() {
        return extinguishedFires;
    }

    Map<Integer, Integer> getCompletedMissionCountByDroneId() {
        return completedMissionCountByDroneId;
    }

    Map<Integer, Mission> getSuperMissionsByIncident() {
        return superMissionsByIncident;
    }

    Map<Integer, Float> getConfirmedDroppedByIncidentId() {
        return confirmedDroppedByIncidentId;
    }

    int getPendingDropAckCount() {
        return pendingDropAcks.size();
    }

    // ---------------------------------------------------------------------
    // Internal archive record for extinguished incidents
    // ---------------------------------------------------------------------
    private record ExtinguishedFireRecord(
            int incidentId,
            int zoneId,
            FireSeverity severity,
            int droneId,
            long completedAtMillis
    ) {}
}
