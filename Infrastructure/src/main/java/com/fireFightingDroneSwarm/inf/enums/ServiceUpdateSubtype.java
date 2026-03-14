package com.fireFightingDroneSwarm.inf.enums;

/**
 * Differentiates service report intent while keeping finished=true completion semantics.
 */
public enum ServiceUpdateSubtype {
    SERVICE_APPLIED(0),
    ARRIVED(1);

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

