package com.fireFightingDroneSwarm.systemmanagement;

import com.fireFightingDroneSwarm.inf.baseClasses.ModelBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.drone.DroneCodec;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.*;
import com.fireFightingDroneSwarm.inf.fire.*;
import com.fireFightingDroneSwarm.inf.msg.*;

import java.net.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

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
    private final Map<Integer, MissionStageSnapshot> activeMissionsByIncident = new ConcurrentHashMap<>();
    private final Map<Integer, Mission> superMissionsByIncident = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> incidentIdByDroneId = new ConcurrentHashMap<>();
    private final Map<Integer, Deque<Integer>> stageHistoryByIncident = new ConcurrentHashMap<>();

    // workload balancing: completed missions per drone
    private final Map<Integer, Integer> completedMissionCountByDroneId = new ConcurrentHashMap<>();

    // extinguished incidents archive (with drone ids that serviced them)
    private final List<ExtinguishedFireRecord> extinguishedFires =
            Collections.synchronizedList(new ArrayList<>());
    private final Set<Integer> archivedExtinguishedIncidentIds = ConcurrentHashMap.newKeySet();

    private final AtomicInteger nextMissionId = new AtomicInteger(1);
    private final Object missionStateLock = new Object();

    // ---------------------------------------------------------------------
    // Networking sockets/threads
    // ---------------------------------------------------------------------
    private MulticastSocket fireSubSocket;
    private MulticastSocket droneSubSocket;
    private Thread fireSubThread;
    private Thread droneSubThread;

    private DatagramSocket missionSendSocket;
    private DatagramSocket fireStatusSendSocket;

    // ---------------------------------------------------------------------
    // Scheduling tuning parameters (rough calculations 'estimates' and can be adjusted)
    // ---------------------------------------------------------------------
    private static final double INTERCEPT_PATH_THRESHOLD_METERS = 100.0;
    private static final double DISTANCE_TIE_THRESHOLD_METERS = 50.0;
    private static final float MIN_FUEL_TO_DISPATCH = 10.0f;
    private static final float MIN_AGENT_TO_DISPATCH = 1.0f;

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
        try {
            missionSendSocket = new DatagramSocket();
            fireStatusSendSocket = new DatagramSocket();

            startFireSubscription();
            startDroneSubscription();

            System.out.println("[SysSchedulerModel] Started");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Receives reports from DroneManagement / Drone service.
     * Current payload:
     *   incidentId, droneId, missionId(stageId), subtypeCode, droppedAmount, finished
     */
    @Override
    protected void onCommand(MessageType type, PacketReader payload, SocketAddress from) {
        if (type == MessageType.DRONE_SERVICE_REPORT) {
            int incidentId = payload.getInt();
            int droneId = payload.getInt();
            int missionId = payload.getInt();
            ServiceUpdateSubtype subtype = ServiceUpdateSubtype.fromCode(payload.getInt());
            float droppedAmount = payload.getFloat();
            boolean finished = payload.getBool();

            sendFireIncidentServiceUpdate(incidentId, droneId, missionId, subtype, droppedAmount, finished);

            synchronized (missionStateLock) {
                if (finished && removeMissionAssignmentMatchingStage(incidentId, droneId, missionId)) {
                    Mission superMission = superMissionsByIncident.get(incidentId);
                    if (superMission != null) {
                        superMission.incrementCompletedStageCount();
                        superMission.setMissionState(MissionState.ONGOING);
                    }
                    completedMissionCountByDroneId.merge(droneId, 1, Integer::sum);

                    System.out.println(formatCompletionLog(droneId, incidentId));
                    System.out.println(formatServiceCountsLog(buildActiveAssignmentCountsSnapshot()));
                }
            }
        }
    }

    @Override
    protected void writeState(PacketWriter out) {
        reconcileMissionsWithLatestState();
        assignNewMissions(latestFires, latestDrones);

        List<MissionStageSnapshot> missions;
        synchronized (missionStateLock) {
            missions = new ArrayList<>(activeMissionsByIncident.values());
        }

        out.putInt(missions.size());
        for (MissionStageSnapshot m : missions) {
            MissionCodec.write(out, m);
        }

        try {
            sendMissionListToDroneManagement(missions);
        } catch (Exception e) {
            System.err.println("[SysSchedulerModel] Failed to send mission list: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------------
    // Reconciliation / mission maintenance
    // ---------------------------------------------------------------------

    void reconcileMissionsWithLatestState() {
        synchronized (missionStateLock) {
            List<MissionStageSnapshot> missions = new ArrayList<>(activeMissionsByIncident.values());

            for (MissionStageSnapshot mission : missions) {
                FireIncidentSnapshot fire = latestFiresById.get(mission.fireIncidentId());
                DroneSnapshot drone = latestDronesById.get(mission.droneId());

                if (fire != null && fire.status() == FireIncidentStatus.EXTINGUISHED) {
                    Mission superMission = superMissionsByIncident.get(mission.fireIncidentId());
                    if (superMission != null) {
                        superMission.setMissionState(MissionState.EXTINGUISHED);
                        superMission.setActiveStageId(null);
                        superMission.setActiveDroneId(null);
                    }
                    archiveExtinguishedIncident(mission.fireIncidentId(), mission.droneId());
                    removeMissionAssignment(mission.fireIncidentId(), mission.droneId());
                    continue;
                }

                if (drone == null || drone.status() == DroneEnums.DroneStatus.FAULT_DETECTED) {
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

            List<FireIncidentSnapshot> candidateFires = new ArrayList<>();
            for (FireIncidentSnapshot fire : fires) {
                if (!isActiveFire(fire)) continue;
                if (activeMissionsByIncident.containsKey(fire.incidentId())) continue;
                if (archivedExtinguishedIncidentIds.contains(fire.incidentId())) continue;
                candidateFires.add(fire);
            }

            // Highest severity first, then older fires first
            candidateFires.sort(this::compareFirePriority);

            for (FireIncidentSnapshot fire : candidateFires) {

                // May have become assigned earlier in this same scheduling tick
                if (activeMissionsByIncident.containsKey(fire.incidentId())) continue;

                ensureSuperMission(fire.incidentId());

                MissionStageSnapshot interceptMission = tryInterceptAssignment(fire);
                if (interceptMission != null) {
                    registerMission(interceptMission);
                    DroneSnapshot assignedDrone = latestDronesById.get(interceptMission.droneId());

                    if (assignedDrone != null) {
                        System.out.println(formatAssignmentLog(assignedDrone, fire));
                        System.out.println(formatServiceCountsLog(buildActiveAssignmentCountsSnapshot()));
                    }
                    continue;
                }

                // ---------------------------------------------------------
                // Phase 2: normal assignment to an available drone
                // ---------------------------------------------------------
                DroneSnapshot bestDrone = chooseBestAvailableDrone(fire, drones);
                if (bestDrone == null) continue;

                float plannedDrop = Math.min(bestDrone.agentTankLevel(), fire.severity().agentNeeded());

                MissionStageSnapshot mission = new MissionStageSnapshot(
                        nextMissionId.getAndIncrement(),
                        fire.incidentId(),
                        bestDrone.id(),
                        MissionState.DRONE_ASSIGNED,
                        fire.location(),
                        plannedDrop
                );

                registerMission(mission);

                System.out.println(formatAssignmentLog(bestDrone, fire));
                System.out.println(formatServiceCountsLog(buildActiveAssignmentCountsSnapshot()));
            }
        }
    }

    /*** task #2: choose drone based on:
     * Primary criterion: efficiency (distance / ETA proxy)
     * load balancing:
     *      - Distance factor
     *      - number of missions accomplished
     **/
     DroneSnapshot chooseBestAvailableDrone(FireIncidentSnapshot fire, List<DroneSnapshot> drones) {
        DroneSnapshot best = null;
        double bestDistance = Double.MAX_VALUE;
        int bestCompletedCount = Integer.MAX_VALUE;

        for (DroneSnapshot d : drones) {
            if (!isDroneAvailableForNewMission(d)) continue;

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

        for (MissionStageSnapshot currentMission : activeMissionsByIncident.values()) {
            Mission superMission = superMissionsByIncident.get(currentMission.fireIncidentId());
            if (superMission.getMissionState() != MissionState.DRONE_ASSIGNED) continue;

            DroneSnapshot drone = latestDronesById.get(currentMission.droneId());
            FireIncidentSnapshot currentTargetFire = latestFiresById.get(currentMission.fireIncidentId());

            if (drone == null || currentTargetFire == null) continue;
            if (!isDroneStateInterceptable(drone.status())) continue;

            // rule: severity must match
            if (newFire.severity() != currentTargetFire.severity()) continue;

            // rule: new fire must be on path to current target
            if (!isOnPath(drone.location(), currentTargetFire.location(), newFire.location(), INTERCEPT_PATH_THRESHOLD_METERS)) {
                continue;
            }

            double detourCost = detourCost(drone.location(), newFire.location(), currentTargetFire.location());
            if (detourCost < bestDetourCost) {
                bestDetourCost = detourCost;
                oldMissionToSuspend = currentMission;

                float plannedDrop = Math.min(drone.agentTankLevel(), newFire.severity().agentNeeded());
                bestReplacement = new MissionStageSnapshot(
                        nextMissionId.getAndIncrement(),
                        newFire.incidentId(),
                        drone.id(),
                        MissionState.DRONE_ASSIGNED,
                        newFire.location(),
                        plannedDrop
                );
            }
        }

        if (bestReplacement != null && oldMissionToSuspend != null) {
            FireIncidentSnapshot oldFire = latestFiresById.get(oldMissionToSuspend.fireIncidentId());
            FireIncidentSnapshot newFireArrived = latestFiresById.get(bestReplacement.fireIncidentId());

            suspendMissionAssignment(oldMissionToSuspend.fireIncidentId(), oldMissionToSuspend.droneId());

            if (oldFire != null && newFireArrived != null) {
                System.out.println(formatInterceptLog(bestReplacement.droneId(), oldFire.zoneId(), newFireArrived.zoneId()));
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

    private boolean isDroneAvailableForNewMission(DroneSnapshot d) {
        if (d == null) return false;
        if (d.status() != DroneEnums.DroneStatus.IDLE) return false;
        if (incidentIdByDroneId.containsKey(d.id())) return false;
        if (d.fuelLevel() < MIN_FUEL_TO_DISPATCH) return false;
        return d.agentTankLevel() >= MIN_AGENT_TO_DISPATCH;
    }

    private boolean isDroneStateInterceptable(DroneEnums.DroneStatus status) {
        return status == DroneEnums.DroneStatus.EN_ROUTE ;
    }

    private void registerMission(MissionStageSnapshot mission) {
        activeMissionsByIncident.put(mission.fireIncidentId(), mission);
        incidentIdByDroneId.put(mission.droneId(), mission.fireIncidentId());

        Mission superMission = ensureSuperMission(mission.fireIncidentId());
        superMission.incrementAssignmentAttempts();
        superMission.incrementStageCount();
        superMission.addServicedDroneId(mission.droneId());
        superMission.setActiveStageId(mission.missionId());
        superMission.setActiveDroneId(mission.droneId());
        superMission.setMissionState(MissionState.DRONE_ASSIGNED);

        stageHistoryByIncident
                .computeIfAbsent(mission.fireIncidentId(), ignored -> new ArrayDeque<>())
                .addLast(mission.missionId());

        // NEW: Notify the Fire Incident Model that a drone is en route
        sendFireIncidentServiceUpdate(
                mission.fireIncidentId(),
                mission.droneId(),
                mission.missionId(),
                ServiceUpdateSubtype.DISPATCHED,
                0f,
                false
        );
    }

    private void removeMissionAssignment(int incidentId, int droneId) {
        activeMissionsByIncident.remove(incidentId);
        incidentIdByDroneId.remove(droneId);

        Mission superMission = superMissionsByIncident.get(incidentId);
        if (superMission != null) {
            superMission.setActiveStageId(null);
            superMission.setActiveDroneId(null);
            if (superMission.getMissionState() != MissionState.EXTINGUISHED) {
                superMission.setMissionState(MissionState.ONGOING);
            }
        }
    }

    private void suspendMissionAssignment(int incidentId, int droneId) {
        MissionStageSnapshot current =activeMissionsByIncident.remove(incidentId);
        incidentIdByDroneId.remove(droneId);

        Mission superMission = superMissionsByIncident.get(incidentId);
        if (superMission != null) {
            superMission.setMissionState(MissionState.SUSPENDED);
            superMission.setActiveStageId(null);
            superMission.setActiveDroneId(null);
        }

        // NEW: Notify Fire Incident Model of the abort/reroute so it isn't left hanging
        if (current != null) {
            sendFireIncidentServiceUpdate(
                    incidentId,
                    droneId,
                    current.missionId(),
                    ServiceUpdateSubtype.SUSPENDED,
                    0f,
                    false
            );
        }
    }

    private boolean removeMissionAssignmentMatchingStage(int incidentId, int droneId, int missionId) {
        MissionStageSnapshot current = activeMissionsByIncident.get(incidentId);
        if (current == null) return false;
        if (current.droneId() != droneId || current.missionId() != missionId) return false;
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
                        System.currentTimeMillis()
                )
        );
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

    // ---------------------------------------------------------------------
    // Fire/drone update forwarding
    // ---------------------------------------------------------------------

    private void sendFireIncidentServiceUpdate(int incidentId,
                                               int droneId,
                                               int missionId,
                                               ServiceUpdateSubtype subtype,
                                               float droppedAmount,
                                               boolean finished) {
        try {
            PacketWriter payload = new PacketWriter();
            payload.putInt(incidentId);
            payload.putInt(droneId);
            payload.putInt(missionId);
            payload.putInt(subtype.code());
            payload.putFloat(droppedAmount);
            payload.putBool(finished);

            byte[] data = UdpFrame.pack(MessageType.FIRE_INCIDENT_SERVICE_UPDATE, payload);
            DatagramPacket pkt = new DatagramPacket(
                    data,
                    data.length,
                    InetAddress.getByName(Constants.FIRE_INCIDENT_HOST),
                    Constants.FIRE_INCIDENT_COMMAND_PORT
            );

            fireStatusSendSocket.send(pkt);
        } catch (Exception e) {
            System.err.println("[SysSchedulerModel] Failed to forward fire service update: " + e.getMessage());
        }
    }

    private void sendMissionListToDroneManagement(List<MissionStageSnapshot> missions) throws Exception {
        PacketWriter payload = new PacketWriter();
        payload.putInt(missions.size());
        for (MissionStageSnapshot m : missions) {
            MissionCodec.write(payload, m);
        }

        byte[] data = UdpFrame.pack(MessageType.DRONE_MISSION_LIST, payload);
        DatagramPacket pkt = new DatagramPacket(
                data,
                data.length,
                InetAddress.getByName(Constants.DRONE_MGMT_HOST),
                Constants.DRONE_MGMT_COMMAND_PORT
        );

        missionSendSocket.send(pkt);
    }

    // ---------------------------------------------------------------------
    // Logging helpers
    // ---------------------------------------------------------------------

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

                } else if (!fire && parsed.type() == MessageType.DRONE_MGMT_MODEL_STATE) {
                    List<DroneSnapshot> list = parseDroneState(parsed.payload());
                    latestDrones = list;

                    Map<Integer, DroneSnapshot> map = new HashMap<>();
                    for (DroneSnapshot d : list) {
                        map.put(d.id(), d);
                    }
                    latestDronesById = Map.copyOf(map);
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
        if (fireSubSocket != null) fireSubSocket.close();
        if (droneSubSocket != null) droneSubSocket.close();
        if (missionSendSocket != null) missionSendSocket.close();
        if (fireStatusSendSocket != null) fireStatusSendSocket.close();
    }

    public static void main(String[] args) throws Exception {
        try (SysSchedulerModel model = new SysSchedulerModel()) {
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }
    }

    // ---------------------------------------------------------------------
    // getters for testing
    // ---------------------------------------------------------------------

    Map<Integer, MissionStageSnapshot> getActiveMissionsByIncident() {
        return activeMissionsByIncident;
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
