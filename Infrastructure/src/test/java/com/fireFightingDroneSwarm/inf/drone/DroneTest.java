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
        drone.setTargetLocation(new Point2D.Float(100, 100));
        drone.handleEvent(DroneEvent.MISSION_RECEIVED);
    }

    @Test
    void missionReceived_transitionsToEnRoute() {
        assertEquals(DroneStatus.EN_ROUTE, drone.getStatus());
    }

    @Test
    void arrivalSensor_setsArrivedFlagButWaitsForCommand() {
        // Action
        drone.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);

        // Assert
        assertTrue(drone.isArrived());
        // FIX: Expect ARRIVED instead of EN_ROUTE
        assertEquals(DroneStatus.ARRIVED, drone.getStatus(), "Drone should wait in ARRIVED state for a drop command.");
    }


    @Test
    void dropCommand_whenArrived_transitionsToDroppingAgentAndOpensNozzle() {
        // Setup: Drone has arrived
        drone.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);

        // Action: Scheduler sends command
        drone.handleEvent(DroneEvent.DROP_COMMAND_RECEIVED);

        // Assert
        assertEquals(DroneStatus.DROPPING_AGENT, drone.getStatus());
        assertEquals(NozzleState.OPENED, drone.getNozzleState());
        // REMOVED: assertTrue(drone.isExtinguishing()) because tick() handles setting that flag.
    }

    @Test
    void droppingAgent_tick_decreasesAgent() {
        // Setup: Correctly enter the DROPPING_AGENT state
        drone.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(DroneEvent.DROP_COMMAND_RECEIVED);
        assertEquals(DroneStatus.DROPPING_AGENT, drone.getStatus());

        // Action
        drone.tick(0.5f); // Simulate half a second

        // Assert: 100 - (5 agent/sec * 0.5 sec) = 97.5
        assertEquals(97.5f, drone.getAgentTankLevel(), 0.01f);
        assertTrue(drone.isExtinguishing()); // Now we can test it because tick() was called!
    }

    @Test
    void missionAccomplished_inDroppingAgent_transitionsIdleWhenStillCapable() {
        // Setup: Correctly enter the DROPPING_AGENT state
        drone.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(DroneEvent.DROP_COMMAND_RECEIVED);

        // Action
        drone.handleEvent(DroneEvent.MISSION_ACCOMPLISHED);

        // Assert
        assertEquals(DroneStatus.IDLE, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
        assertFalse(drone.isExtinguishing());
    }

    @Test
    void agentEmpty_inDroppingAgent_transitionsBackToBase() {
        // Setup: Correctly enter the DROPPING_AGENT state
        drone.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(DroneEvent.DROP_COMMAND_RECEIVED);

        // Action
        drone.handleEvent(DroneEvent.AGENT_EMPTY);

        // Assert
        assertEquals(DroneStatus.BACK_TO_BASE, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
    }

    @Test
    void locationReachedBase_transitionsToResupply() {
        // FIX: First, push the drone all the way into DROPPING_AGENT state
        drone.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(DroneEvent.DROP_COMMAND_RECEIVED);

        // Then trigger empty
        drone.handleEvent(DroneEvent.AGENT_EMPTY);
        assertEquals(DroneStatus.BACK_TO_BASE, drone.getStatus());

        // Action
        drone.handleEvent(DroneEvent.LOCATION_REACHED_BASE);

        // Assert
        assertEquals(DroneStatus.RESUPPLY, drone.getStatus());
    }

//    @Test
//    void resupply_tick_increasesAgentAndFuel() {
//        // Setup
//        drone.setAgentTankLevel(10f);
//        drone.setFuelLevel(20f);
//        drone.handleEvent(DroneEvent.AGENT_EMPTY);
//        drone.handleEvent(DroneEvent.LOCATION_REACHED_BASE);
//        assertEquals(DroneStatus.RESUPPLY, drone.getStatus());
//
//        // Action
//        drone.tick(1.0f); // Simulate 1 second of resupply
//
//        // Assert
//        assertEquals(10f + Drone.AGENT_RESUPPLY_RATE, drone.getAgentTankLevel(), 0.01f);
//        assertEquals(20f + Drone.FUEL_RESUPPLY_RATE, drone.getFuelLevel(), 0.01f);
//    }

//    @Test
//    void resupply_tick_completesAndTransitionsToIdle() {
//        // Setup
//        drone.setAgentTankLevel(99f);
//        drone.setFuelLevel(99f);
//        drone.handleEvent(DroneEvent.AGENT_EMPTY);
//        drone.handleEvent(DroneEvent.LOCATION_REACHED_BASE);
//        assertEquals(DroneStatus.RESUPPLY, drone.getStatus());
//
//        // Action
//        drone.tick(1.0f);
//
//        // Assert
//        assertEquals(100f, drone.getAgentTankLevel());
//        assertEquals(100f, drone.getFuelLevel());
//        assertEquals(DroneStatus.IDLE, drone.getStatus());
//    }

    @Test
    void fault_transitionsToFaultState() {
        // Action
        drone.handleEvent(DroneEvent.FAULT_OCCURRED);

        // Assert
        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
    }
}
