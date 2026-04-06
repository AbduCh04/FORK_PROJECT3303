package com.fireFightingDroneSwarm.frontend.service;

import com.fireFightingDroneSwarm.inf.baseClasses.ServiceBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.drone.DroneCodec;
import com.fireFightingDroneSwarm.inf.drone.DroneFaultType;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.*;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.msg.*;

import java.awt.geom.Point2D;
import java.net.*;
import java.util.*;

public class DroneManagementService extends ServiceBase {

    private volatile List<DroneSnapshot> latest = List.of();
    private volatile long latestSimTimeMs = 0L;
    private DatagramSocket faultSocket;
    private ReliableUdpSender faultSender;
    private final InetSocketAddress faultCommandAddress;

    public DroneManagementService(InetAddress modelHost) {
        super(
                modelHost,
                Constants.DRONE_MGMT_COMMAND_PORT,
                MulticastGroups.groupForModel(Constants.DRONE_MGMT_MODEL_INDEX),
                Constants.DRONE_MGMT_MULTICAST_PORT
        );

        this.faultCommandAddress = new InetSocketAddress(
                modelHost,
                Constants.DRONE_MGMT_COMMAND_PORT
        );
    }

    // Drone -> Service -> Model
    public void sendDroneStatus(DroneSnapshot snapshot) throws Exception {
        PacketWriter p = new PacketWriter();
        DroneCodec.write(p, snapshot);
        sendCommand(MessageType.DRONE_STATUS_UPDATE, p);
    }

    private synchronized void ensureFaultSender() throws Exception {
        if (faultSocket != null && faultSender != null) {
            return;
        }

        faultSocket = new DatagramSocket();
        faultSender = new ReliableUdpSender(faultSocket);
    }

    public void sendFaultInjection(int droneId, DroneFaultType faultType) throws Exception {
        ensureFaultSender();

        PacketWriter writer = new PacketWriter();
        writer.putInt(droneId);
        writer.putInt(faultType.code());
        writer.putString("GUI fault injection");

        faultSender.sendReliably(
                faultCommandAddress,
                MessageType.DRONE_FAULT_INJECT,
                writer
        );
    }

    @Override
    protected void onState(MessageType type, PacketReader payload, InetAddress from) {
        if (type != MessageType.DRONE_MGMT_MODEL_STATE) return;

        int count = payload.getInt();
        ArrayList<DroneSnapshot> list = new ArrayList<>(Math.max(0, count));

        for (int i = 0; i < count; i++) {
            list.add(DroneCodec.read(payload));
        }

        latest = List.copyOf(list);
        if (payload.hasRemaining()) {
            latestSimTimeMs = payload.getLong();
        }
    }

    public List<DroneSnapshot> getLatest() {
        return latest;
    }

    public long getLatestSimTimeMs() {
        return latestSimTimeMs;
    }

    @Override
    protected void onStopped() {
        try {
            if (faultSender != null) {
                faultSender.close();
            }
        } catch (Exception ignored) {}

        try {
            if (faultSocket != null) {
                faultSocket.close();
            }
        } catch (Exception ignored) {}

        faultSender = null;
        faultSocket = null;
    }

    public static void main(String[] args) throws Exception {
        //Use centralized loopback resolution to keep networking configuration consistent across services
        InetAddress modelHost = NetUtil.loopbackAddress();

        Constants.SetFromRuntimeConfig();

        try (DroneManagementService svc = new DroneManagementService(modelHost)) {
            svc.start();

            // Demo: drone #1 sending a status update through service
            svc.sendDroneStatus(new DroneSnapshot(
                    1,
                    95.5f,
                    12.0f,
                    88.0f,
                    NozzleState.CLOSED,
                    DroneStatus.EN_ROUTE,
                    false,
                    new Point2D.Float(0, 0),
                    false
            ));

            Thread.sleep(2500);
            System.out.println("Latest received drones: " + svc.getLatest().size());
        }
    }
}