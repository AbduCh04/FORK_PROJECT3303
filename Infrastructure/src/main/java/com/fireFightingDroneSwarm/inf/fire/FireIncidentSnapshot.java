package com.fireFightingDroneSwarm.inf.fire;

import com.fireFightingDroneSwarm.inf.enums.*;

import java.awt.geom.Point2D;

public record FireIncidentSnapshot(
        int incidentId,
        long time,
        int zoneId,
        Point2D.Float location,
        FireEventType eventType,
        FireSeverity severity,
        FireIncidentStatus status
) {}