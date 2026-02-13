package com.fireFightingDroneSwarm.dronemanagement;

import com.fireFightingDroneSwarm.inf.baseClasses.ModelBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.drone.Drone;
import com.fireFightingDroneSwarm.inf.drone.DroneCodec;
import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.msg.*;

import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class DroneManagementModel extends ModelBase {

    private final Map<Integer, Drone> drones = new ConcurrentHashMap<>();

    public DroneManagementModel() {
        super(
                Constants.DRONE_MGMT_COMMAND_PORT,
                MulticastGroups.groupForModel(Constants.DRONE_MGMT_MODEL_INDEX),
                Constants.DRONE_MGMT_MULTICAST_PORT,
                Constants.DRONE_MGMT_BROADCAST_PERIOD_MS
        );
    }

    @Override
    protected void onStarted() {
        int n = Constants.NUM_DRONES;
        for (int i = 1; i <= n; i++) {
            drones.put(i, new Drone(i, 100.0f, 100.0f, 0.0f));
        }
        System.out.println("[DroneManagementModel] initialized drones=" + drones.size());
    }

    @Override
    protected void onCommand(MessageType type, PacketReader payload, SocketAddress from) {
        switch (type) {
            case DRONE_STATUS_UPDATE -> {
                var snap = DroneCodec.read(payload);
                Drone d = drones.get(snap.id());
                if (d != null) {
                    d.applySnapshot(snap);
                    // TODO: notify Scheduler upon arrival, request tasks, etc.
                }
            }
            case REQUEST_DRONE_SNAPSHOT -> {
                // Will be used when packet loss
            }
            default -> {

            }
        }
    }

    @Override
    protected void writeState(PacketWriter out) {
        var list = new ArrayList<>(drones.values());

        for (Drone d : list) d.tick();

        out.putInt(list.size());
        for (Drone d : list) {
            DroneCodec.write(out, d.toSnapshot());
        }
    }

    public static void main(String[] args) throws Exception {
        try (DroneManagementModel model = new DroneManagementModel()) {
            model.start();
            new java.util.concurrent.CountDownLatch(1).await();
        }
    }
}