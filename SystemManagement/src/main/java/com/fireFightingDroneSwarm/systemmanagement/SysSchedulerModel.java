package com.fireFightingDroneSwarm.systemmanagement;

import com.fireFightingDroneSwarm.inf.baseClasses.ModelBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.drone.DroneCodec;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.*;
import com.fireFightingDroneSwarm.inf.fire.*;
import com.fireFightingDroneSwarm.inf.msg.*;

import java.awt.geom.Point2D;
import java.net.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class SysSchedulerModel extends ModelBase {

    private volatile List<FireIncidentSnapshot> latestFires = List.of();
    private volatile List<DroneSnapshot> latestDrones = List.of();
    private volatile Map<Integer, DroneSnapshot> latestDronesById = Map.of();

    // Persistent Mission State
    private final Map<Integer, MissionSnapshot> activeMissionsByIncident = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> incidentIdByDroneId = new ConcurrentHashMap<>();
    private final AtomicInteger nextMissionId = new AtomicInteger(1);
    private final Object missionStateLock = new Object();

    private MulticastSocket fireSubSocket;
    private MulticastSocket droneSubSocket;
    private Thread fireSubThread;
    private Thread droneSubThread;

    private DatagramSocket missionSendSocket;
    private DatagramSocket fireStatusSendSocket;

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

    @Override
    protected void onCommand(MessageType type, PacketReader payload, SocketAddress from) {
        if (type == MessageType.DRONE_SERVICE_REPORT) {
            int incidentId = payload.getInt();
            int droneId = payload.getInt();
            float droppedAmount = payload.getFloat();
            boolean finished = payload.getBool();

            // Forward to Fire Model
            sendFireIncidentServiceUpdate(incidentId, droneId, droppedAmount, finished);

            // Update local mission state
            synchronized (missionStateLock) {
                if (finished) {
                    activeMissionsByIncident.remove(incidentId);
                    incidentIdByDroneId.remove(droneId);

                    System.out.println(formatCompletionLog(droneId, incidentId));

                    System.out.println(formatServiceCountsLog(buildServiceCountsSnapshot()));
                }
            }
        }
    }

    @Override
    protected void writeState(PacketWriter out) {
        reconcileMissionsWithDroneState();
        assignNewMissions(latestFires, latestDrones);

        List<MissionSnapshot> missions;
        synchronized (missionStateLock) {
            missions = new ArrayList<>(activeMissionsByIncident.values());
        }

        out.putInt(missions.size());
        for (MissionSnapshot m : missions) {
            MissionCodec.write(out, m);
        }

        try {
            sendMissionListToDroneManagement(missions);
        } catch (Exception ignored) {}
    }

    private void reconcileMissionsWithDroneState() {
        synchronized (missionStateLock) {
            List<Integer> suspendedIncidents = new ArrayList<>();
            for (MissionSnapshot mission : activeMissionsByIncident.values()) {
                DroneSnapshot d = latestDronesById.get(mission.droneId());
                if (d == null) continue;

                if (d.status() == DroneEnums.DroneStatus.FAULT_DETECTED) {
                    suspendedIncidents.add(mission.fireIncidentId());
                }
            }
            // Remove suspended missions so they can be reassigned
            for (Integer incidentId : suspendedIncidents) {
                MissionSnapshot old = activeMissionsByIncident.remove(incidentId);
                if (old != null) incidentIdByDroneId.remove(old.droneId());
            }
        }
    }

    private void assignNewMissions(List<FireIncidentSnapshot> fires, List<DroneSnapshot> drones) {
        synchronized (missionStateLock) {
            for (FireIncidentSnapshot fire : fires) {
                if (fire.status() != FireIncidentStatus.REPORTED) continue;
                if (activeMissionsByIncident.containsKey(fire.incidentId())) continue;

                DroneSnapshot bestDrone = null;
                double bestDistance = Double.MAX_VALUE;

                for (DroneSnapshot d : drones) {
                    if (d.status() != DroneEnums.DroneStatus.IDLE) continue;
                    if (incidentIdByDroneId.containsKey(d.id())) continue;

                    double dist = fire.location().distance(d.location());
                    if (dist < bestDistance) {
                        bestDistance = dist;
                        bestDrone = d;
                    }
                }

                if (bestDrone != null) {
                    float plannedDrop = Math.min(bestDrone.agentTankLevel(), fire.severity().agentNeeded());
                    MissionSnapshot mission = new MissionSnapshot(
                            nextMissionId.getAndIncrement(),
                            fire.incidentId(),
                            bestDrone.id(),
                            MissionState.DRONE_ASSIGNED,
                            fire.location(),
                            plannedDrop
                    );
                    activeMissionsByIncident.put(mission.fireIncidentId(), mission);
                    incidentIdByDroneId.put(mission.droneId(), mission.fireIncidentId());

                    // log now includes incident, zone, and severity
                    System.out.println(formatAssignmentLog(bestDrone, fire));

                    // print service counts immediately after each assignment
                    System.out.println(formatServiceCountsLog(buildServiceCountsSnapshot()));
                }
            }
        }
    }

    private void sendFireIncidentServiceUpdate(int incidentId, int droneId, float droppedAmount, boolean finished) {
        try {
            PacketWriter payload = new PacketWriter();
            payload.putInt(incidentId);
            payload.putInt(droneId);
            payload.putFloat(droppedAmount);
            payload.putBool(finished);
            byte[] data = UdpFrame.pack(MessageType.FIRE_INCIDENT_SERVICE_UPDATE, payload);
            DatagramPacket pkt = new DatagramPacket(data, data.length, InetAddress.getByName(Constants.FIRE_INCIDENT_HOST), Constants.FIRE_INCIDENT_COMMAND_PORT);
            fireStatusSendSocket.send(pkt);
        } catch (Exception ignored) {}
    }

    private void sendMissionListToDroneManagement(List<MissionSnapshot> missions) throws Exception {
        PacketWriter payload = new PacketWriter();
        payload.putInt(missions.size());
        for (MissionSnapshot m : missions) MissionCodec.write(payload, m);
        byte[] data = UdpFrame.pack(MessageType.DRONE_MISSION_LIST, payload);
        DatagramPacket pkt = new DatagramPacket(data, data.length, InetAddress.getByName(Constants.DRONE_MGMT_HOST), Constants.DRONE_MGMT_COMMAND_PORT);
        missionSendSocket.send(pkt);
    }

    // Logging helper functions

    /**
     * Formats a scheduler assignment log entry in the required Iteration 3 format.
     *
     * @param drone the drone being assigned to the incident
     * @param fire the fire incident being assigned
     * @return a formatted log string containing the drone id, incident id, zone id, and severity
     */
    static String formatAssignmentLog(DroneSnapshot drone, FireIncidentSnapshot fire) {
        return String.format("[SysSchedulerModel] Assigned Drone %d -> Incident %d (Zone %d, Severity %s)",
                drone.id(),
                fire.incidentId(),
                fire.zoneId(),
                fire.severity()
        );
    }

    /**
     * Formats a scheduler completion log entry when a drone finishes servicing an incident.
     *
     * @param droneId the id of the drone that completed the incident
     * @param incidentId the id of the completed incident
     * @return a formatted completion log string
     */
    static String formatCompletionLog(int droneId, int incidentId) {
        return String.format("[SysSchedulerModel] Drone %d completed Incident %d",
                droneId,
                incidentId
        );
    }

    /**
     * Formats an intercept/rerouting log entry.
     *
     * This method only formats the message. It does not perform any intercept logic.
     *
     * @param droneId the id of the drone being rerouted
     * @param fromZoneId the original zone the drone was servicing
     * @param toZoneId the new zone the drone is being redirected to
     * @return a formatted intercept log string
     */
    static String formatInterceptLog(int droneId, int fromZoneId, int toZoneId) {
        return String.format("[SysSchedulerModel] Intercept triggered: rerouting Drone %d from Zone %d to Zone %d",
                droneId,
                fromZoneId,
                toZoneId
        );
    }

    /**
     * Formats a summary of how many active services are currently assigned per drone.
     *
     * The output is sorted by drone id so that logs are stable and predictable.
     *
     * @param countsByDroneId a map where the key is a drone id and the value is the number of
     *                        active assignments currently associated with that drone
     * @return a formatted service-count log string
     */
    static String formatServiceCountsLog(Map<Integer, Integer> countsByDroneId) {
        if (countsByDroneId.isEmpty()) {
            return "[SysSchedulerModel] Service counts: none";
        }

        // TreeMap is used so the log output is always ordered by drone id.
        TreeMap<Integer, Integer> sorted = new TreeMap<>(countsByDroneId);
        StringJoiner joiner = new StringJoiner(", ");

        for (Map.Entry<Integer, Integer> entry : sorted.entrySet()) {
            joiner.add("Drone" + entry.getKey() + "=" + entry.getValue());
        }

        return "[SysSchedulerModel] Service counts: " + joiner;
    }

    /**
     * Builds a snapshot of the current per-drone assignment counts based on the scheduler's
     * active incident-to-drone mappings.
     *
     * In the current implementation, each drone is typically assigned to at most one incident,
     * but this method returns counts in a generic form so the logging remains future-safe if
     * scheduling rules change later.
     *
     * @return a map where each key is a drone id and each value is the number of active
     *         assignments currently tracked for that drone
     */
    private Map<Integer, Integer> buildServiceCountsSnapshot() {
        Map<Integer, Integer> counts = new HashMap<>();

        for (Integer droneId : incidentIdByDroneId.keySet()) {
            // merge increments the count if the drone is already present,
            // or inserts 1 if this is the first assignment seen for that drone.
            counts.merge(droneId, 1, Integer::sum);
        }
        return counts;
    }

    // Subscription logic
    private void startFireSubscription() throws Exception {
        InetAddress group = MulticastGroups.groupForModel(Constants.FIRE_INCIDENT_MODEL_INDEX);
        fireSubSocket = new MulticastSocket(Constants.FIRE_INCIDENT_MULTICAST_PORT);
        fireSubSocket.setReuseAddress(true);
        fireSubSocket.joinGroup(group);
        fireSubThread = new Thread(() -> subscriptionLoop(fireSubSocket, true));
        fireSubThread.start();
    }

    private void startDroneSubscription() throws Exception {
        InetAddress group = MulticastGroups.groupForModel(Constants.DRONE_MGMT_MODEL_INDEX);
        droneSubSocket = new MulticastSocket(Constants.DRONE_MGMT_MULTICAST_PORT);
        droneSubSocket.setReuseAddress(true);
        droneSubSocket.joinGroup(group);
        droneSubThread = new Thread(() -> subscriptionLoop(droneSubSocket, false));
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
                    latestFires = parseFireState(parsed.payload());
                } else if (!fire && parsed.type() == MessageType.DRONE_MGMT_MODEL_STATE) {
                    List<DroneSnapshot> drones = parseDroneState(parsed.payload());
                    latestDrones = drones;
                    Map<Integer, DroneSnapshot> map = new HashMap<>();
                    for(DroneSnapshot d : drones) map.put(d.id(), d);
                    latestDronesById = Map.copyOf(map);
                }
            } catch (Exception e) { return; }
        }
    }

    private List<FireIncidentSnapshot> parseFireState(byte[] payload) {
        PacketReader r = new PacketReader(payload);
        int count = r.getInt();
        ArrayList<FireIncidentSnapshot> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) list.add(FireIncidentCodec.read(r));
        return List.copyOf(list);
    }

    private List<DroneSnapshot> parseDroneState(byte[] payload) {
        PacketReader r = new PacketReader(payload);
        int count = r.getInt();
        ArrayList<DroneSnapshot> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) list.add(DroneCodec.read(r));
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
}