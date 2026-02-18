package com.fireFightingDroneSwarm.inf.enums;

public enum MissionState {
    UNKNOWN (0),
    DRONE_ASSIGNED (1),
    ONGOING (2),
    SUSPENDED (3),
    EXTENGUISHED (4);
    private int code;
    MissionState(int code) {
        this.code = code;
    }
    public int code() { return code; }

    public static MissionState fromCode(int code) {
        for (MissionState state : values()) {
            if (state.code == code) { return state; }
        }
        throw new IllegalArgumentException("Unknown MissionState code: " + code);
    }
}