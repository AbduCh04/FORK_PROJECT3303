package com.fireFightingDroneSwarm.inf.drone;

public abstract class DroneEvent {
    private final DroneEventType type;

    protected DroneEvent(DroneEventType type) {
        this.type = type;
    }

    public DroneEventType type() {
        return type;
    }
}
