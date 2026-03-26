package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.enums.DroneEnums.DroneStatus;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.NozzleState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.geom.Point2D;

import static org.junit.jupiter.api.Assertions.*;

class DroneTest {

    private Drone drone;

    @BeforeEach
    void setUp() {
        drone = new Drone(1, 100f, 100f, 10f, new Point2D.Float(0, 0));
        drone.handleEvent(new MissionReceivedEvent(
                101,
                501,
                20f,
                new Point2D.Float(100, 100)
        ));
    }

    @Test
    void missionReceived_transitionsToEnRoute() {
        assertEquals(DroneStatus.EN_ROUTE, drone.getStatus());
    }

    @Test
    void arrivalSensor_setsArrivedFlagButWaitsForCommand() {
        drone.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        assertTrue(drone.isArrived());
        assertEquals(DroneStatus.ARRIVED, drone.getStatus());
    }

    @Test
    void dropCommand_whenArrived_transitionsToDroppingAgentAndOpensNozzle() {
        drone.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED);

        assertEquals(DroneStatus.DROPPING_AGENT, drone.getStatus());
        assertEquals(NozzleState.OPENED, drone.getNozzleState());
    }

    @Test
    void droppingAgent_tick_decreasesAgent() {
        drone.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED);

        drone.tick(0.5f);

        assertEquals(97.5f, drone.getAgentTankLevel(), 0.01f);
        assertTrue(drone.isExtinguishing());
    }

    @Test
    void missionAccomplished_inDroppingAgent_transitionsIdleWhenStillCapable() {
        drone.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED);

        drone.handleEvent(BasicDroneEvent.MISSION_ACCOMPLISHED);

        assertEquals(DroneStatus.IDLE, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
        assertFalse(drone.isExtinguishing());
    }

    @Test
    void agentEmpty_inDroppingAgent_transitionsBackToBase() {
        drone.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED);

        drone.handleEvent(BasicDroneEvent.AGENT_EMPTY);

        assertEquals(DroneStatus.BACK_TO_BASE, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
    }

    @Test
    void locationReachedBase_transitionsToResupply() {
        drone.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED);
        drone.handleEvent(BasicDroneEvent.AGENT_EMPTY);
        assertEquals(DroneStatus.BACK_TO_BASE, drone.getStatus());

        drone.handleEvent(BasicDroneEvent.LOCATION_REACHED_BASE);

        assertEquals(DroneStatus.RESUPPLY, drone.getStatus());
    }

    @Test
    void faultInjection_onlyMutatesFaultParametersWithoutTransition() {
        drone.handleEvent(new FaultInjectedEvent(DroneFaultType.ARRIVAL_SENSOR_FAILURE, "timeout"));

        assertNotEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertEquals(DroneFaultType.STUCK_MID_FLIGHT, drone.classifyCurrentFault());
    }

    @Test
    void faultDetection_transitionsToFaultAndSoftRecoveryEmitsResolvedSignal() {
        drone.handleEvent(new FaultInjectedEvent(DroneFaultType.ARRIVAL_SENSOR_FAILURE, "timeout"));
        drone.handleEvent(new FaultDetectedEvent(DroneFaultType.ARRIVAL_SENSOR_FAILURE, "timeout", false));
        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());

        drone.tick(4.0f);

        assertEquals(DroneStatus.IDLE, drone.getStatus());
        assertTrue(drone.consumeFaultResolvedSignal());
    }
}
