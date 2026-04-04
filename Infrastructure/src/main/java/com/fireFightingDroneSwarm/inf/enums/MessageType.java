package com.fireFightingDroneSwarm.inf.enums;

public enum MessageType {
    // Commands to the DroneManagementModel
    DRONE_STATUS_UPDATE(1),
    REQUEST_DRONE_SNAPSHOT(2),
    DROP_AGENT(3),
    DRONE_MISSION_LIST(20),
    DRONE_MISSION_ADD(26),
    DRONE_MISSION_REMOVE(27),

    // DroneManagement <-> Scheduler
    DRONE_SERVICE_REPORT(21),
    DRONE_FAULT_REPORT(22),
    DECLARE_DRONE_FAULTED(23),
    DRONE_FAULT_RESOLVED(24),
    DRONE_FAULT_INJECT(25),

    // the DroneManagementModel State broadcast
    DRONE_MGMT_MODEL_STATE(100),

    // Fire Incidents
    FIRE_INCIDENT_STATUS_UPDATE(10),
    FIRE_INCIDENT_SERVICE_UPDATE(11),
    FIRE_INCIDENT_MODEL_STATE(110),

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
                || this == DRONE_MISSION_ADD
                || this == DRONE_MISSION_REMOVE
                || this == DRONE_SERVICE_REPORT
                || this == DRONE_FAULT_REPORT
                || this == DECLARE_DRONE_FAULTED
                || this == DRONE_FAULT_RESOLVED
                || this == DRONE_FAULT_INJECT
                || this == FIRE_INCIDENT_SERVICE_UPDATE
                || this == DROP_AGENT;
    }
}