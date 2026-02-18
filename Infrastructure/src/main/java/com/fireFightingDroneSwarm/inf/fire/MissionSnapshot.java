package com.fireFightingDroneSwarm.inf.fire;

import com.fireFightingDroneSwarm.inf.enums.MissionState;

public record MissionSnapshot(
        int missionId,
        int fireIncidentId,
        int droneId,
        MissionState missionState
) {}