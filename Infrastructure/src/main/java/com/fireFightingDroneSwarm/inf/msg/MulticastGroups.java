package com.fireFightingDroneSwarm.inf.msg;

import java.net.InetAddress;
import java.net.UnknownHostException;

public final class MulticastGroups {
    private MulticastGroups() {}

    /**
     * DroneManagementModel modelIndex 0 -> 230.0.0.10
     * FireIncidentModel modelIndex 1 -> 230.0.0.11
     * SysSchedulerModel modelIndex 2 -> 230.0.0.12
     * ...
     */
    public static InetAddress groupForModel(int modelIndex) {
        int last = 10 + modelIndex;
        if (last < 0 || last > 20) throw new IllegalArgumentException("modelIndex too large: " + modelIndex);
        String ip = "230.0.0." + last;
        try { return InetAddress.getByName(ip); }
        catch (UnknownHostException e) { throw new RuntimeException(e); }
    }
}