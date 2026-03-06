package com.fireFightingDroneSwarm.inf.msg;

import com.fireFightingDroneSwarm.inf.constants.Constants;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NetworkConfigTest {

    @Test
    void commandPorts_matchStandardizedValues() {
        assertEquals(9000, Constants.DRONE_MGMT_COMMAND_PORT);
        assertEquals(9001, Constants.FIRE_INCIDENT_COMMAND_PORT);
        assertEquals(9002, Constants.SCHEDULER_COMMAND_PORT);
    }

    @Test
    void multicastPorts_matchStandardizedValues() {
        assertEquals(9100, Constants.DRONE_MGMT_MULTICAST_PORT);
        assertEquals(9101, Constants.FIRE_INCIDENT_MULTICAST_PORT);
        assertEquals(9102, Constants.SCHEDULER_MULTICAST_PORT);
    }

    @Test
    void multicastGroups_matchModelIndexConvention() {
        assertEquals("230.0.0.10", MulticastGroups.groupForModel(Constants.DRONE_MGMT_MODEL_INDEX).getHostAddress());
        assertEquals("230.0.0.11", MulticastGroups.groupForModel(Constants.FIRE_INCIDENT_MODEL_INDEX).getHostAddress());
        assertEquals("230.0.0.12", MulticastGroups.groupForModel(Constants.SCHEDULER_MODEL_INDEX).getHostAddress());
    }

    @Test
    void subsystemHosts_useSharedLoopbackHost() {
        assertEquals(Constants.LOOPBACK_HOST, Constants.DRONE_MGMT_HOST);
        assertEquals(Constants.LOOPBACK_HOST, Constants.FIRE_INCIDENT_HOST);
        assertEquals(Constants.LOOPBACK_HOST, Constants.SCHEDULER_HOST);
    }

    @Test
    void loopbackHelper_resolvesConfiguredHost() {
        assertEquals(Constants.LOOPBACK_HOST, NetUtil.loopbackAddress().getHostAddress());
    }
}