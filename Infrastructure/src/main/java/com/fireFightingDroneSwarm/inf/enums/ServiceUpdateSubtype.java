package com.fireFightingDroneSwarm.inf.enums;

/**
 * Differentiates service report intent while keeping finished=true completion semantics.
 */
public enum ServiceUpdateSubtype {
    SERVICE_APPLIED(0),
    ARRIVED(1),
    DISPATCHED(2), // NEW: Used when a drone is first assigned
    SUSPENDED(3);  // NEW: Used when a drone mission is aborted or rerouted


    private final int code;

    ServiceUpdateSubtype(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    public static ServiceUpdateSubtype fromCode(int code) {
        for (ServiceUpdateSubtype t : values()) {
            if (t.code == code) {
                return t;
            }
        }
        return SERVICE_APPLIED;
    }
}

