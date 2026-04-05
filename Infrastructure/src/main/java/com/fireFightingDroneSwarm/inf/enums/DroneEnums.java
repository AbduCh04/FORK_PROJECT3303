package com.fireFightingDroneSwarm.inf.enums;

/**
 * All Drone-related enums
 */
public final class DroneEnums {
    private DroneEnums() {}

    public enum NozzleState {
        OPENED, CLOSED
    }

    public enum DroneStatus {
        DOCKED,
        IDLE,
        RESUPPLY,
        DROPPING_AGENT,
        EN_ROUTE,
        BACK_TO_BASE,
        FAULT_DETECTED,
        ARRIVED,
        SHUTDOWN
    }
}