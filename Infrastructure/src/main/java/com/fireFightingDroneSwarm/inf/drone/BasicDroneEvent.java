package com.fireFightingDroneSwarm.inf.drone;

public final class BasicDroneEvent extends DroneEvent {

    public static final BasicDroneEvent ARRIVAL_SENSOR_TRIGGERED = new BasicDroneEvent(DroneEventType.ARRIVAL_SENSOR_TRIGGERED);
    public static final BasicDroneEvent DROP_COMMAND_RECEIVED = new BasicDroneEvent(DroneEventType.DROP_COMMAND_RECEIVED);
    public static final BasicDroneEvent MISSION_ACCOMPLISHED = new BasicDroneEvent(DroneEventType.MISSION_ACCOMPLISHED);
    public static final BasicDroneEvent AGENT_EMPTY = new BasicDroneEvent(DroneEventType.AGENT_EMPTY);
    public static final BasicDroneEvent LOCATION_REACHED_BASE = new BasicDroneEvent(DroneEventType.LOCATION_REACHED_BASE);
    public static final BasicDroneEvent FAULT_RESOLVED = new BasicDroneEvent(DroneEventType.FAULT_RESOLVED);

    public BasicDroneEvent(DroneEventType type) {
        super(type);
        if (type == DroneEventType.MISSION_RECEIVED) {
            throw new IllegalArgumentException("Use MissionReceivedEvent for MISSION_RECEIVED events");
        }
    }
}
