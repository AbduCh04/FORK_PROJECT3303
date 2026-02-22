package com.fireFightingDroneSwarm.systemmanagement;

import com.fireFightingDroneSwarm.inf.baseClasses.ModelBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.drone.DroneCodec;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.enums.FireIncidentStatus;
import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.enums.MissionState;
import com.fireFightingDroneSwarm.inf.fire.*;
import com.fireFightingDroneSwarm.inf.msg.*;

import java.awt.geom.Point2D;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class SysSchedulerModel extends ModelBase {

    // Latest states from other models
    private volatile List<FireIncidentSnapshot> latestFires = List.of();
    private volatile List<DroneSnapshot> latestDrones = List.of();

    // Mission list created by scheduler
    private volatile List<MissionSnapshot> latestMissions = List.of();
    private final AtomicInteger nextMissionId = new AtomicInteger(1);

    private final Set<Integer> assignedIncidentIds = Collections.synchronizedSet(new HashSet<>());

    // Multicast subscriptions
    private MulticastSocket fireSubSocket;
    private MulticastSocket droneSubSocket;
    private Thread fireSubThread;
    private Thread droneSubThread;

    // Command socket to send mission list to DroneManagement
    private DatagramSocket missionSendSocket;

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

            startFireSubscription();
            startDroneSubscription();

            System.out.println("[SysSchedulerModel] Started");

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    protected void onCommand(MessageType type, PacketReader payload, SocketAddress from) {
        // For now, scheduler does not accept direct commands.
    }

    @Override
    protected void writeState(PacketWriter out) {

        List<MissionSnapshot> missions = prepareMissions(latestFires, latestDrones);
        latestMissions = missions;

        // Broadcast scheduler state
        out.putInt(missions.size());
        for (MissionSnapshot m : missions) {
            MissionCodec.write(out, m);
        }

        // Send missions to DroneManagement
        try {
            sendMissionListToDroneManagement(missions);
        } catch (Exception ignored) {}
    }

    // ---------------------------------------------------------------------
    // TODO: scheduling logic
    // ---------------------------------------------------------------------

    private List<MissionSnapshot> prepareMissions(List<FireIncidentSnapshot> fires, List<DroneSnapshot> drones) {
        FireIncidentSnapshot targetFire = null;
        for  (FireIncidentSnapshot fire : fires) {
            if (fire.status() == FireIncidentStatus.REPORTED && !assignedIncidentIds.contains(fire.incidentId())) {
                targetFire = fire;
                break;
            }
        }

        if (targetFire == null)  return List.of();

        DroneSnapshot bestDrone = null;
        double bestDistance = Double.MAX_VALUE;

        Point2D.Float fireLocation = targetFire.location();
        for  (DroneSnapshot droneSnapshot : drones) {
            if (droneSnapshot.status() != DroneEnums.DroneStatus.IDLE) continue;

            Point2D.Float droneLocation = droneSnapshot.location();
            double distance = fireLocation.distance(droneLocation);

            if (distance < bestDistance) {
                bestDistance = distance;
                bestDrone = droneSnapshot;
            }
        }

        if  (bestDrone == null) return List.of();

        assignedIncidentIds.add(targetFire.incidentId());

        MissionSnapshot mission = new  MissionSnapshot(nextMissionId.getAndIncrement(), targetFire.incidentId(), bestDrone.id(), MissionState.DRONE_ASSIGNED, targetFire.location());

        System.out.println("[SysSchedulerModel] creating mission: " + mission.missionId() + " incidentId= " + mission.fireIncidentId() + " droneId= " + mission.droneId());
        /*
         TODO:
           1. Identify active fire incidents.
           2. Skip already assigned incidents.
           3. Choose best drone:
                - not faulted
                - enough agent
                - closest distance
           4. Create MissionSnapshot:
                missionId = nextMissionId.getAndIncrement()
                fireIncidentId
                droneId
                MissionState.DRONE_ASSIGNED
           5. Manage mission queue to prevent zone starvation.
           6. Handle communication faults and drone hardware faults.
         */

        return List.of(mission);
    }

    // ---------------------------------------------------------------------
    // Subscriptions
    // ---------------------------------------------------------------------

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
                }

                if (!fire && parsed.type() == MessageType.DRONE_MGMT_MODEL_STATE) {
                    latestDrones = parseDroneState(parsed.payload());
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

    private void sendMissionListToDroneManagement(List<MissionSnapshot> missions) throws Exception {

        PacketWriter payload = new PacketWriter();
        payload.putInt(missions.size());

        for (MissionSnapshot m : missions) {
            MissionCodec.write(payload, m);
        }

        byte[] datagram = UdpFrame.pack(MessageType.DRONE_MISSION_LIST, payload);

        DatagramPacket pkt = new DatagramPacket(
                datagram,
                datagram.length,
                InetAddress.getByName(Constants.DRONE_MGMT_HOST),
                Constants.DRONE_MGMT_COMMAND_PORT
        );

        missionSendSocket.send(pkt);
        System.out.println("[SysSchedulerModel] sending mission list with " + missions.size() + " missions to drone management");
    }

    @Override
    protected void onShutdown() {

        if (fireSubSocket != null) fireSubSocket.close();
        if (droneSubSocket != null) droneSubSocket.close();
        if (missionSendSocket != null) missionSendSocket.close();

        try { if (fireSubThread != null) fireSubThread.join(200); } catch (Exception ignored) {}
        try { if (droneSubThread != null) droneSubThread.join(200); } catch (Exception ignored) {}

        System.out.println("[SysSchedulerModel] Shutdown complete.");
    }

    public static void main(String[] args) throws Exception {
        try (SysSchedulerModel model = new SysSchedulerModel()) {
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }

    }
}
