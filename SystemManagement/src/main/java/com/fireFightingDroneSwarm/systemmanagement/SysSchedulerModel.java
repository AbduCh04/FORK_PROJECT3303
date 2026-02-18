package com.fireFightingDroneSwarm.systemmanagement;

import com.fireFightingDroneSwarm.inf.baseClasses.ModelBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.drone.DroneCodec;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.fire.*;
import com.fireFightingDroneSwarm.inf.msg.*;

import java.net.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class SysSchedulerModel extends ModelBase {

    // Latest states from other models
    private volatile List<FireIncidentSnapshot> latestFires = List.of();
    private volatile List<DroneSnapshot> latestDrones = List.of();

    // Mission list created by scheduler
    private volatile List<MissionSnapshot> latestMissions = List.of();
    private final AtomicInteger nextMissionId = new AtomicInteger(1);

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

    private List<MissionSnapshot> prepareMissions(List<FireIncidentSnapshot> fires,
                                                  List<DroneSnapshot> drones) {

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

        return List.of();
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

    static void main(String[] args) throws Exception {
        try (SysSchedulerModel model = new SysSchedulerModel()) {
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }

    }
}