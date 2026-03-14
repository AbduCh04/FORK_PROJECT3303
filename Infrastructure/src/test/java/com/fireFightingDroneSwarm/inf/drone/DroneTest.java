package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.enums.DroneEnums.DroneStatus;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.NozzleState;
import org.junit.jupiter.api.Test;

import java.awt.geom.Point2D;

import static org.junit.jupiter.api.Assertions.*;

class DroneTest {

    @Test
    void constructor_initializesDefaultStateAndSpeedFallback() {
        Drone drone = new Drone(7, 100f, 80f, 0f, new Point2D.Float(5f, 6f));

        assertEquals(7, drone.getId());
        assertEquals(100f, drone.getAgentTankLevel(), 0.0001f);
        assertEquals(80f, drone.getFuelLevel(), 0.0001f);
        assertEquals(10f, drone.getSpeed(), 0.0001f);
        assertEquals(DroneStatus.IDLE, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
        assertFalse(drone.isArrived());
    }

    @Test
    void missionReceived_transitionsIdleToEnRoute() {
        Drone drone = new Drone(1, 100f, 100f, 10f, new Point2D.Float(0f, 0f));
        drone.setArrived(true);

        drone.handleEvent(DroneEvent.MISSION_RECEIVED);

        assertEquals(DroneStatus.EN_ROUTE, drone.getStatus());
        assertFalse(drone.isArrived());
    }

    @Test
    void tick_whenEnRoute_movesTowardTargetAndConsumesFuel() {
        Drone drone = new Drone(1, 100f, 100f, 10f, new Point2D.Float(0f, 0f));
        drone.setTargetLocation(new Point2D.Float(100f, 0f));
        drone.handleEvent(DroneEvent.MISSION_RECEIVED);

        drone.tick(2.0f);

        assertTrue(drone.getLocation().x > 0f);
        assertEquals(99f, drone.getFuelLevel(), 0.0001f);
    }

    @Test
    void arrivalLeadsToDroppingAgent_andNozzleOpens() {
        Drone drone = new Drone(2, 100f, 100f, 10f, new Point2D.Float(0f, 0f));
        drone.handleEvent(DroneEvent.MISSION_RECEIVED);

        drone.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);

        assertEquals(DroneStatus.DROPPING_AGENT, drone.getStatus());
        assertEquals(NozzleState.OPENED, drone.getNozzleState());
    }

    @Test
    void droppingAgent_tick_decreasesAgentAndMarksExtinguishing() {
        Drone drone = new Drone(3, 100f, 100f, 10f, new Point2D.Float(0f, 0f));
        drone.handleEvent(DroneEvent.MISSION_RECEIVED);
        drone.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);

        drone.tick(1.5f);

        assertEquals(92.5f, drone.getAgentTankLevel(), 0.0001f);
        assertTrue(drone.isExtinguishing());
        assertEquals(99.85f, drone.getFuelLevel(), 0.0001f);
    }

    @Test
    void missionAccomplished_inDroppingAgent_transitionsIdleWhenStillCapable() {
        Drone drone = new Drone(9, 50f, 50f, 10f, new Point2D.Float(10f, 10f));
        drone.handleEvent(DroneEvent.MISSION_RECEIVED);
        drone.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);

        drone.handleEvent(DroneEvent.MISSION_ACCOMPLISHED);

        assertEquals(DroneStatus.IDLE, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
    }

    @Test
    void agentEmpty_inDroppingAgent_transitionsBackToBase() {
        Drone drone = new Drone(4, 2f, 100f, 10f, new Point2D.Float(10f, 10f));
        drone.handleEvent(DroneEvent.MISSION_RECEIVED);
        drone.handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);

        drone.tick(1.0f);

        assertEquals(DroneStatus.BACK_TO_BASE, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
    }

    @Test
    void zeroFuel_tick_transitionsToFaultDetected() {
        Drone drone = new Drone(5, 100f, 0f, 10f, new Point2D.Float(0f, 0f));

        drone.tick(1.0f);

        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertEquals(NozzleState.CLOSED, drone.getNozzleState());
    }

    @Test
    void snapshotRoundTrip_applySnapshotCopiesFields() {
        Drone source = new Drone(10, 50f, 40f, 20f, new Point2D.Float(3f, 4f));
        source.handleEvent(DroneEvent.MISSION_RECEIVED);
        DroneSnapshot snapshot = source.toSnapshot();

        Drone target = new Drone(1, 1f, 1f, 1f, new Point2D.Float(0f, 0f));
        target.applySnapshot(snapshot);

        assertEquals(snapshot.id(), target.getId());
        assertEquals(snapshot.agentTankLevel(), target.getAgentTankLevel(), 0.0001f);
        assertEquals(snapshot.fuelLevel(), target.getFuelLevel(), 0.0001f);
        assertEquals(snapshot.speed(), target.getSpeed(), 0.0001f);
        assertEquals(snapshot.status(), target.getStatus());
        assertEquals(snapshot.nozzleState(), target.getNozzleState());
        assertEquals(snapshot.isArrived(), target.isArrived());
        assertEquals(snapshot.location().x, target.getLocation().x, 0.0001f);
        assertEquals(snapshot.location().y, target.getLocation().y, 0.0001f);
        assertEquals(snapshot.isExtinguishing(), target.isExtinguishing());
    }

    @Test
    void missionReceived_isIgnoredDuringResupply() {
        Drone drone = new Drone(8, 50f, 50f, 10f, new Point2D.Float(0f, 0f));
        drone.applySnapshot(new DroneSnapshot(
                8,
                50f,
                10f,
                50f,
                NozzleState.CLOSED,
                DroneStatus.RESUPPLY,
                false,
                new Point2D.Float(0f, 0f),
                false
        ));

        drone.handleEvent(DroneEvent.MISSION_RECEIVED);

        assertEquals(DroneStatus.RESUPPLY, drone.getStatus());
    }
}
