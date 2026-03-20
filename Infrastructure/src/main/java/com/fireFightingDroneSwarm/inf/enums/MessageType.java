package com.fireFightingDroneSwarm.inf.enums;

public enum MessageType {
    // Commands to the DroneManagementModel
    DRONE_STATUS_UPDATE(1),        // Drone -> Service -> Model
    REQUEST_DRONE_SNAPSHOT(2),     // Service -> Model (in case of package lost)
    DROP_AGENT(3),                // Scheduler -> Service -> Drone
    // NEW: Scheduler -> DroneManagement
    DRONE_MISSION_LIST(20),

    // NEW: DroneManagement -> Scheduler (Reporting progress)
    DRONE_SERVICE_REPORT(21),

    // the DroneManagementModel State broadcast
    DRONE_MGMT_MODEL_STATE(100),

    // Fire Incidents
    FIRE_INCIDENT_STATUS_UPDATE(10),   // Service -> Model

    // NEW: Scheduler -> FireIncidentModel (Applying damage to fire)
    FIRE_INCIDENT_SERVICE_UPDATE(11),

    FIRE_INCIDENT_MODEL_STATE(110),    // Model -> multicast

    // Scheduler (System Management)
    SCHEDULER_MODEL_STATE(120),

    // Reliability control frame
    ACK(255);

    private final int code;
    MessageType(int code) { this.code = code; }
    public int code() { return code; }

    public static MessageType fromCode(int code) {
        for (MessageType t : values()) if (t.code == code) return t;
        throw new IllegalArgumentException("Unknown MessageType code: " + code);
    }

    public boolean usesReliableTransport() {
        return this == DRONE_MISSION_LIST
                || this == DRONE_SERVICE_REPORT
                || this == FIRE_INCIDENT_SERVICE_UPDATE
                || this == DROP_AGENT;
    }
}