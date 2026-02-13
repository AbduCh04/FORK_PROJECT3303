package com.fireFightingDroneSwarm.inf.constants;

public final class Constants {
    private Constants() {}

    // System-wide
    public static final int NUM_DRONES = 10;

    // Networking: DroneManagement model 0 => multicast 230.0.0.10
    public static final int DRONE_MGMT_MODEL_INDEX = 0;

    public static final int DRONE_MGMT_COMMAND_PORT = 9000;
    public static final int DRONE_MGMT_MULTICAST_PORT = 9100;

    public static final long DRONE_MGMT_BROADCAST_PERIOD_MS = 1000; // in Milliseconds
}