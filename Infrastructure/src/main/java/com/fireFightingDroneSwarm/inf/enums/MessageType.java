package com.fireFightingDroneSwarm.inf.enums;

public enum MessageType {
    // Commands to the DroneManagementModel
    DRONE_STATUS_UPDATE(1),        // Drone -> Service -> Model
    REQUEST_DRONE_SNAPSHOT(2),     // Service -> Model (in case of package lost)

    // the DroneManagementModel State broadcast
    DRONE_MGMT_MODEL_STATE(100);

    private final int code;
    MessageType(int code) { this.code = code; }
    public int code() { return code; }

    public static MessageType fromCode(int code) {
        for (MessageType t : values()) if (t.code == code) return t;
        throw new IllegalArgumentException("Unknown MessageType code: " + code);
    }
}