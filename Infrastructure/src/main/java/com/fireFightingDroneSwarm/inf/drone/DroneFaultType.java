package com.fireFightingDroneSwarm.inf.drone;

public enum DroneFaultType {
    STUCK_MID_FLIGHT(1),
    ARRIVAL_SENSOR_FAILURE(2),
    NOZZLE_OR_BAY_DOOR_JAMMED(3),
    FUEL_DEPLETED(4),
    UNKNOWN(255);

    private final int code;

    DroneFaultType(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    public boolean isDirectSchedulerReportable() {
        return this == NOZZLE_OR_BAY_DOOR_JAMMED || this == FUEL_DEPLETED;
    }

    public static DroneFaultType fromCode(int code) {
        for (DroneFaultType type : values()) {
            if (type.code == code) return type;
        }
        return UNKNOWN;
    }
}
