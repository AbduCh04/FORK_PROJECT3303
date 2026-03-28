package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.enums.DroneEnums.*;
import java.awt.geom.Point2D;

/**
 *   Used with UDP packet
 */
public record DroneSnapshot(
        int id,
        float agentTankLevel,
        float speed,
        float fuelLevel,
        NozzleState nozzleState,
        DroneStatus status,
        boolean isArrived,
        Point2D.Float location,
        boolean isExtinguishing,
        boolean motionBlocked,
        DroneFaultType detectedFaultType
) {
    public DroneSnapshot {
        if (detectedFaultType == null) {
            detectedFaultType = DroneFaultType.UNKNOWN;
        }
    }

    public DroneSnapshot(
            int id,
            float agentTankLevel,
            float speed,
            float fuelLevel,
            NozzleState nozzleState,
            DroneStatus status,
            boolean isArrived,
            Point2D.Float location,
            boolean isExtinguishing
    ) {
        this(id, agentTankLevel, speed, fuelLevel, nozzleState, status, isArrived, location, isExtinguishing, false, DroneFaultType.UNKNOWN);
    }

    public DroneSnapshot(
            int id,
            float agentTankLevel,
            float speed,
            float fuelLevel,
            NozzleState nozzleState,
            DroneStatus status,
            boolean isArrived,
            Point2D.Float location,
            boolean isExtinguishing,
            DroneFaultType detectedFaultType
    ) {
        this(id, agentTankLevel, speed, fuelLevel, nozzleState, status, isArrived, location, isExtinguishing, false, detectedFaultType);
    }
}
