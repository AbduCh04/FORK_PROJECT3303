package com.fireFightingDroneSwarm.frontend.service;

import com.fireFightingDroneSwarm.inf.baseClasses.ServiceBase;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.enums.FireIncidentStatus;
import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentCodec;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import com.fireFightingDroneSwarm.inf.msg.MulticastGroups;
import com.fireFightingDroneSwarm.inf.msg.NetUtil;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

public class FireIncidentService extends ServiceBase {

    private volatile List<FireIncidentSnapshot> latest = List.of();

    public FireIncidentService(InetAddress modelHost) {
        super(
                modelHost,
                Constants.FIRE_INCIDENT_COMMAND_PORT,
                MulticastGroups.groupForModel(Constants.FIRE_INCIDENT_MODEL_INDEX),
                Constants.FIRE_INCIDENT_MULTICAST_PORT
        );
    }

    /**
     * Notify model that an incident status changed.
     * Payload: incidentId(int) + statusOrdinal(int)
     */
    public void updateIncidentStatus(int incidentId, FireIncidentStatus status) throws Exception {
        PacketWriter w = new PacketWriter()
                .putInt(incidentId)
                .putInt(status.ordinal());

        sendCommand(MessageType.FIRE_INCIDENT_STATUS_UPDATE, w);
    }

    /**
     * Receive model state broadcast:
     * int count
     * repeated FireIncidentSnapshot
     */
    @Override
    protected void onState(MessageType type, PacketReader payload, InetAddress from) {
        if (type != MessageType.FIRE_INCIDENT_MODEL_STATE) return;

        int count = payload.getInt();
        ArrayList<FireIncidentSnapshot> list = new ArrayList<>(Math.max(0, count));

        for (int i = 0; i < count; i++) {
            list.add(FireIncidentCodec.read(payload));
        }

        latest = List.copyOf(list);
        // System.out.println("[FireIncidentService] state update incidents=" + latest.size());
    }

    public List<FireIncidentSnapshot> getLatest() {
        return latest;
    }

    public static void main(String[] args) throws Exception {
        //Use centralized loopback resolution to keep networking configuration consistent across services
        InetAddress host = NetUtil.loopbackAddress();

        Constants.SetFromRuntimeConfig();
        try (FireIncidentService svc = new FireIncidentService(host)) {
            svc.start();

            Thread.sleep(2000);

            // Demo: if incident 1 exists, mark extinguished
            svc.updateIncidentStatus(1, FireIncidentStatus.EXTINGUISHED);

            Thread.sleep(2000);
            System.out.println("Latest incidents: " + svc.getLatest().size());
        }
    }
}