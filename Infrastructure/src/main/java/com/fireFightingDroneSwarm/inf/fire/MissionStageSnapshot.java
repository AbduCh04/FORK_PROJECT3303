package com.fireFightingDroneSwarm.inf.fire;

import com.fireFightingDroneSwarm.inf.enums.MissionState;
import java.awt.geom.Point2D;

public record MissionStageSnapshot(
        int stageId,
        int fireIncidentId,
        int droneId,
        MissionState missionState,
        Point2D.Float targetLocation,
        float plannedDropAmount,
        long dispatchNotBeforeMs
) {}
