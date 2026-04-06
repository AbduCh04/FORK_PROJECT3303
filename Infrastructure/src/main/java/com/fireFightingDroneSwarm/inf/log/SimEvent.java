package com.fireFightingDroneSwarm.inf.log;

public record SimEvent(
        long   simTimeMs,
        String eventType,
        int    droneId,
        int    zoneId,
        String metadata
) {}
