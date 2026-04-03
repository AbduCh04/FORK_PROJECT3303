package com.fireFightingDroneSwarm.inf.drone;

public final class FaultDetectedEvent extends DroneEvent {
    private final DroneFaultType faultType;
    private final String details;
    private final boolean schedulerDeclared;

    public FaultDetectedEvent(DroneFaultType faultType, String details, boolean schedulerDeclared) {
        super(DroneEventType.FAULT_DETECTED);
        this.faultType = faultType == null ? DroneFaultType.UNKNOWN : faultType;
        this.details = details == null ? "" : details;
        this.schedulerDeclared = schedulerDeclared;
    }

    public DroneFaultType faultType() {
        return faultType;
    }

    public String details() {
        return details;
    }

    public boolean schedulerDeclared() {
        return schedulerDeclared;
    }

    public boolean isHardFault() {
        return faultType == DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED|| faultType == DroneFaultType.FUEL_DEPLETED;
    }
}

