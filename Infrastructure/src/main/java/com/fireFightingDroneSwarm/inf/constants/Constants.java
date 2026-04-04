package com.fireFightingDroneSwarm.inf.constants;

public final class Constants {
    private Constants() {}

    // System-wide
    public static final int NUM_DRONES = 10;
    public static final float SIM_SPEED_MULTIPLIER = 5.0f;

    // Shared local host used for subsystem command traffic.
    public static final String LOOPBACK_HOST = "127.0.0.1";

    // Networking: DroneManagement model 0 => multicast 230.0.0.10
    public static final int DRONE_MGMT_MODEL_INDEX = 0;

    public static final int DRONE_MGMT_COMMAND_PORT = 9000;
    public static final int DRONE_MGMT_MULTICAST_PORT = 9100;

    public static final long DRONE_MGMT_BROADCAST_PERIOD_MS = 33; // ~30 FPS

    // Netwoking: Fire incidents model 1 => multicast 230.0.0.11
    public static final int FIRE_INCIDENT_MODEL_INDEX = 1;
    public static final int FIRE_INCIDENT_COMMAND_PORT = 9001;
    public static final int FIRE_INCIDENT_MULTICAST_PORT = 9101;
    public static final long FIRE_INCIDENT_BROADCAST_PERIOD_MS = 1000;

    // Space-separated “csv” file placed under FireIncident/src/main/resources/
    public static final String FIRE_INCIDENT_FILE_NAME = "Sample_event_file.csv";

    // Scheduler the glue (System Management) model 2  => 230.0.0.12
    public static final int SCHEDULER_MODEL_INDEX = 2;
    public static final int SCHEDULER_COMMAND_PORT = 9002;         // reserved (optional)
    public static final int SCHEDULER_MULTICAST_PORT = 9102;
    public static final long SCHEDULER_BROADCAST_PERIOD_MS = 1000;

    // Hostnames for command traffic
    public static final String SCHEDULER_HOST = "127.0.0.1";
    public static final String DRONE_MGMT_HOST = "127.0.0.1";
    public static final String FIRE_INCIDENT_HOST = "127.0.0.1";

}
