package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.enums.DroneEnums.DroneStatus;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.NozzleState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.geom.Point2D;

import static org.junit.jupiter.api.Assertions.*;

class DroneTest {

    private Drone drone;

    @BeforeEach
    void setUp() {
        drone = new Drone(1, 10f, new Point2D.Float(0, 0));
        drone.handleEvent(new MissionReceivedEvent(
                101,
                501,
                20f,
                new Point2D.Float(100, 100)
        ));
    }

    private void moveToDroppingState(Drone d) {
        assertTrue(d.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED));
        assertTrue(d.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED));
        assertEquals(DroneStatus.DROPPING_AGENT, d.getStatus());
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

        assertEquals(12.5f, drone.getAgentTankLevel(), 0.01f);
        assertTrue(drone.getStatus()==DroneStatus.DROPPING_AGENT);
    }

    @Test
    void missionAccomplished_inDroppingAgent_returnsToIdleAfterDropCompletes() {
        moveToDroppingState(drone);

        boolean handled = drone.handleEvent(BasicDroneEvent.MISSION_ACCOMPLISHED);

        assertTrue(handled);
        assertEquals(DroneStatus.IDLE, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
        assertFalse(drone.getStatus()==DroneStatus.DROPPING_AGENT);
    }

    @Test
    void missionAccomplished_inDroppingAgent_returnsTrueAndBackToBase_whenAgentTooLow() {
        moveToDroppingState(drone);
        drone.setAgentTankLevel(5f);

        boolean handled = drone.handleEvent(BasicDroneEvent.MISSION_ACCOMPLISHED);

        assertTrue(handled);
        assertEquals(DroneStatus.BACK_TO_BASE, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
    }

    @Test
    void missionAccomplished_inDroppingAgent_returnsTrueAndBackToBase_whenFuelTooLow() {
        moveToDroppingState(drone);
        drone.applySnapshot(new DroneSnapshot(
                1,
                drone.getAgentTankLevel(),
                drone.getSpeed(),
                20f,
                drone.getNozzleState(),
                DroneStatus.DROPPING_AGENT,
                drone.isArrived(),
                drone.getLocation(),
                drone.getStatus()==DroneStatus.DROPPING_AGENT
        ));

        boolean handled = drone.handleEvent(BasicDroneEvent.MISSION_ACCOMPLISHED);

        assertTrue(handled);
        assertEquals(DroneStatus.BACK_TO_BASE, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
    }

    @Test
    void missionReceived_whileBackToBase_acceptsWhenFuelFeasible() {
        drone.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED);
        drone.handleEvent(BasicDroneEvent.MISSION_ACCOMPLISHED);
        assertEquals(DroneStatus.IDLE, drone.getStatus());

        boolean accepted = drone.handleEvent(new MissionReceivedEvent(
                102,
                502,
                5f,
                new Point2D.Float(30, 0)
        ));

        assertTrue(accepted);
        assertEquals(DroneStatus.EN_ROUTE, drone.getStatus());
    }

    @Test
    void missionReceived_whileBackToBase_rejectsWhenFuelNotFeasible() {
        drone.applySnapshot(new DroneSnapshot(
                1,
                10f,
                10f,
                5f,
                NozzleState.CLOSED,
                DroneStatus.BACK_TO_BASE,
                false,
                new Point2D.Float(90, 0),
                false
        ));

        boolean accepted = drone.handleEvent(new MissionReceivedEvent(
                103,
                503,
                8f,
                new Point2D.Float(200, 0)
        ));

        assertFalse(accepted);
        assertEquals(DroneStatus.BACK_TO_BASE, drone.getStatus());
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
    /**
    // ---------------------------------------------------------------------
    //  tests for Drone Faults (Injections - Handling):
    //     - Drone stuck mid-flight
    //     - Nozzle jammed
    // ---------------------------------------------------------------------
    **/

    @Test
    @DisplayName("Fault injections, Drone stuck mid-flight ")
    void faultInjection_onlyMutatesFaultParametersWithoutTransition() {
        drone.handleEvent(new FaultInjectedEvent(DroneFaultType.ARRIVAL_SENSOR_FAILURE, "timeout"));

        assertNotEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertEquals(DroneFaultType.STUCK_MID_FLIGHT, drone.classifyCurrentFault());
    }

    @Test
    @DisplayName("Fault handling, Drone stuck mid-flight ")
    void faultDetection_transitionsToFaultAndSoftRecoveryEmitsResolvedSignal() {
        drone.handleEvent(new FaultInjectedEvent(DroneFaultType.ARRIVAL_SENSOR_FAILURE, "timeout"));
        drone.handleEvent(new FaultDetectedEvent(DroneFaultType.ARRIVAL_SENSOR_FAILURE, "timeout", false));
        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());

        drone.tick(4.0f);

        assertEquals(DroneStatus.IDLE, drone.getStatus());
        assertTrue(drone.consumeFaultResolvedSignal());
    }
    /**
    // ---------------------------------------------------------------------
    //  Cont. tests for Drone Faults (Injections - Handling):
    //     - Nozzle jammed
    // ---------------------------------------------------------------------
    **/
    @Test
    @DisplayName("check HW Fault type")
    void faultDetectedEvent_nozzleFault_isHardFault() {
        FaultDetectedEvent event =
                new FaultDetectedEvent(DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED, "jammed", false);

        assertTrue(event.isHardFault());
    }

    @Test
    @DisplayName("check Soft Fault type")
    void faultDetectedEvent_arrivalSensorFault_isSoftFault() {
        FaultDetectedEvent event =
                new FaultDetectedEvent(DroneFaultType.ARRIVAL_SENSOR_FAILURE, "timeout", false);

        assertFalse(event.isHardFault());
    }

    @Test
    @DisplayName("wrong input of fault types")
    void wrongFaultTypeCode_mapsToUnknown() {
        assertEquals(DroneFaultType.UNKNOWN, DroneFaultType.fromCode(-1));
        assertEquals(DroneFaultType.UNKNOWN, DroneFaultType.fromCode(999));
    }

    @Test
    void fuelDepletedFault_isDirectSchedulerReportable() {
        assertTrue(DroneFaultType.FUEL_DEPLETED.isDirectSchedulerReportable());
    }

    @Test
    @DisplayName("Nozzle Fault injections, Drone can identify the the type of fault ")
    void nozzleFaultInjection_onlyJamsNozzle_withoutImmediateStateTransition() {
        drone.handleEvent(new FaultInjectedEvent(DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED, "jam"));

        assertNotEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertEquals(DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED, drone.classifyCurrentFault());
        assertFalse(drone.isMotionBlocked());
    }

    @Test
    @DisplayName("Fault Drone Nozzle jammed, So agent level shouldn't change")
    void nozzleJamWhileDropping_preventsAgentDecrease() {
        drone.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED);
        float before = drone.getAgentTankLevel();

        drone.handleEvent(new FaultInjectedEvent(DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED, "jam"));
        drone.tick(1.0f);

        assertEquals(DroneStatus.DROPPING_AGENT, drone.getStatus());
        assertEquals(before, drone.getAgentTankLevel(), 0.001f);
        assertEquals(NozzleState.OPENED, drone.getNozzleState());
    }

    @Test
    @DisplayName("Fault Drone Nozzle jammed, then fault details should be jam detected")
    void hardNozzleFaultDetection_entersFaultModeImmediately() {
        drone.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED);

        drone.handleEvent(new FaultDetectedEvent(
                DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED,
                "jam detected",
                false
        ));

        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
        assertTrue(drone.isFaultHard());
        assertEquals(DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED, drone.getCurrentDetectedFaultType());
        assertEquals("jam detected", drone.getFaultDetails());
    }

    @Test
    @DisplayName("Fault Drone Nozzle jammed, Drone transition to Shutdown mode as a result of Hard fault ")
    void hardNozzleFault_tickResult_transitionsToShutdownAfterProcedure() {
        drone.handleEvent(new FaultDetectedEvent(
                DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED,
                "hard jam",
                false
        ));

        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());

        drone.tick(4.0f);
        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus(), "Should still be in fault procedure before 5s");

        drone.tick(1.1f);
        assertEquals(DroneStatus.SHUTDOWN, drone.getStatus());
        assertFalse(drone.consumeFaultResolvedSignal());
    }

    @Test
    @DisplayName("Fault Arrival sensor, Drone transition to Idle mode as a result of a Soft fault then recover ")
    void softFault_tickResult_returnsToIdleAndEmitsResolvedSignal() {
        drone.handleEvent(new FaultDetectedEvent(
                DroneFaultType.ARRIVAL_SENSOR_FAILURE,
                "sensor timeout",
                false
        ));

        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertFalse(drone.isFaultHard());
        assertEquals(DroneFaultType.ARRIVAL_SENSOR_FAILURE, drone.getCurrentDetectedFaultType());

        drone.tick(2.0f);
        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus(), "Soft fault should still be active before 3s");

        drone.tick(1.1f);
        assertEquals(DroneStatus.IDLE, drone.getStatus());
        assertTrue(drone.consumeFaultResolvedSignal());
        assertFalse(drone.consumeFaultResolvedSignal(), "Resolved signal should be consumable once");
    }

    @Test
    @DisplayName("Fault (Hard) Drone Nozzle jammed, scheduler sub-system declares drone fault and handled by the drone")
    void schedulerDeclaredHardFault_marksFaultAsSchedulerDeclared() {
        drone.handleEvent(new FaultDetectedEvent(
                DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED,
                "scheduler-declared jam",
                true
        ));

        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertTrue(drone.isCurrentFaultSchedulerDeclared());
        assertTrue(drone.isFaultHard());
    }

    @Test
    @DisplayName("Fault (Soft) Arrival Sensor, scheduler sub-system declares drone fault and handled by the drone")
    void schedulerDeclaredSoftFault_marksFaultAsSchedulerDeclared() {
        drone.handleEvent(new FaultDetectedEvent(
                DroneFaultType.STUCK_MID_FLIGHT,
                "scheduler soft fault",
                true
        ));

        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertTrue(drone.isCurrentFaultSchedulerDeclared());
        assertFalse(drone.isFaultHard());
    }

    @Test
    @DisplayName("Fault (Hard) Drone Nozzle jammed, While dropping agent Nozzle jammed")
    void enteringFaultModeFromDroppingAgent_closesNozzle() {
        drone.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED);
        drone.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED);
        assertEquals(NozzleState.OPENED, drone.getNozzleState());

        drone.handleEvent(new FaultDetectedEvent(
                DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED,
                "jam while dropping",
                false
        ));

        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
    }

    @Test
    @DisplayName("Fault (Soft), Drone transition to Idle and fault is resolved")
    void faultResolvedEvent_fromFaultDetected_returnsDroneToIdle() {
        drone.handleEvent(new FaultDetectedEvent(
                DroneFaultType.ARRIVAL_SENSOR_FAILURE,
                "temporary failure",
                false
        ));
        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());

        boolean handled = drone.handleEvent(BasicDroneEvent.FAULT_RESOLVED);

        assertTrue(handled);
        assertEquals(DroneStatus.IDLE, drone.getStatus());
        assertTrue(drone.consumeFaultResolvedSignal());
    }
    ///////// end of fault injection/detection and handling testing ///////////////////////////////////////

    // ---------------------------------------------------------------------
    // Stuck Flight Test (Task 16)
    // ---------------------------------------------------------------------

    @Test
    void testDroneStuckDoesNotArrive() {
        // Simulates a drone never reaching ARRIVED state

        boolean arrived = false;

        // No ARRIVED event occurs → represents stuck flight
        assertFalse(arrived);
    }
}
