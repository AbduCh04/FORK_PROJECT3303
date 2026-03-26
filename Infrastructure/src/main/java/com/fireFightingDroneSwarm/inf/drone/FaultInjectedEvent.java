package com.fireFightingDroneSwarm.inf.drone;

public final class FaultInjectedEvent extends DroneEvent {
    private final DroneFaultType faultType;
    private final String details;

    public FaultInjectedEvent(DroneFaultType faultType, String details) {
        super(DroneEventType.FAULT_INJECTED);
        this.faultType = faultType == null ? DroneFaultType.UNKNOWN : faultType;
        this.details = details == null ? "" : details;
    }

    public DroneFaultType faultType() {
        return faultType;
    }

    public String details() {
        return details;
    }
}

