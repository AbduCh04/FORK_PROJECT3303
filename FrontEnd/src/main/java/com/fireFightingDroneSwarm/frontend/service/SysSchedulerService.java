package com.fireFightingDroneSwarm.frontend.service;

import com.fireFightingDroneSwarm.inf.baseClasses.ServiceBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.fire.MissionCodec;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import com.fireFightingDroneSwarm.inf.msg.*;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

public class SysSchedulerService extends ServiceBase {

    private volatile List<MissionStageSnapshot> latestMissions = List.of();

    public SysSchedulerService(InetAddress modelHost) {
        super(
                modelHost,
                Constants.SCHEDULER_COMMAND_PORT,
                MulticastGroups.groupForModel(Constants.SCHEDULER_MODEL_INDEX),
                Constants.SCHEDULER_MULTICAST_PORT
        );
    }

    @Override
    protected void onState(MessageType type, PacketReader payload, InetAddress from) {

        if (type != MessageType.SCHEDULER_MODEL_STATE) return;

        int count = payload.getInt();

        ArrayList<MissionStageSnapshot> list = new ArrayList<>(Math.max(0,count));
        for (int i = 0; i < count; i++) {
            list.add(MissionCodec.read(payload));
        }

        latestMissions = List.copyOf(list);

        // System.out.println("[SysSchedulerService] Missions received = " + latestMissions.size());
    }

    public List<MissionStageSnapshot> getLatestMissions() {
        return latestMissions;
    }

    public static void main(String[] args) throws Exception {
        //Use centralized loopback resolution to keep networking configuration consistent across services
        InetAddress host = NetUtil.loopbackAddress();

        Constants.SetFromRuntimeConfig();

        try (SysSchedulerService svc = new SysSchedulerService(host)) {
            svc.start();

            new java.util.concurrent.CountDownLatch(1).await();
        }
    }
}