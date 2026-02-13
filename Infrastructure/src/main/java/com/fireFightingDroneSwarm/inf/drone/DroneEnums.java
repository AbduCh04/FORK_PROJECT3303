package com.fireFightingDroneSwarm.inf.drone;

/**
 * All Drone-related enums
 */
public final class DroneEnums {
    private DroneEnums() {}

    public enum NozzleState {
        OPENED, CLOSED
    }

    public enum DroneStatus {
        IDLE,
        REFUEL,
        REFILL_AGENT,
        FLIGHT,
        APPROACH,
        DROPPING_AGENT,
        BACK_TO_BASE,
        FAULT_DETECTED
    }
}