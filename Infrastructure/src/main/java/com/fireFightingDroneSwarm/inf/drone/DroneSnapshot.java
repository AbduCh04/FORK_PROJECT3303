package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.drone.DroneEnums.*;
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
        boolean isArrived
) {}