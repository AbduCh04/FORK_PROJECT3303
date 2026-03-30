package com.fireFightingDroneSwarm.systemmanagement;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles travel-arrival timeout bookkeeping for active stages.
 */
final class ArrivalTimerFaultHandler {

    private final long arrivalTimeoutGraceMs;
    private final long minArrivalTimeoutMs;
    private final double arrivalTimeoutFactor;

    private final Map<Integer, Long> arrivalDeadlineByStageId = new ConcurrentHashMap<>();

    ArrivalTimerFaultHandler() {
        this(4_000L, 8_000L, 1.75);
    }

    ArrivalTimerFaultHandler(long arrivalTimeoutGraceMs,
                             long minArrivalTimeoutMs,
                             double arrivalTimeoutFactor) {
        this.arrivalTimeoutGraceMs = arrivalTimeoutGraceMs;
        this.minArrivalTimeoutMs = minArrivalTimeoutMs;
        this.arrivalTimeoutFactor = arrivalTimeoutFactor;
    }

    void registerTravelDeadline(int stageId, long absoluteDeadlineMs) {
        // Stage-level key avoids collisions when several drones service one incident.
        arrivalDeadlineByStageId.put(stageId, absoluteDeadlineMs);
    }

    void registerTravelDeadlineFromEstimate(int stageId, double distanceMeters, double speedMetersPerSecond, long nowMs) {
        double safeSpeed = Math.max(1.0, speedMetersPerSecond);
        long expectedMs = (long) ((distanceMeters / safeSpeed) * 1000.0);
        long timeoutMs = Math.max(
                minArrivalTimeoutMs,
                (long) (expectedMs * arrivalTimeoutFactor) + arrivalTimeoutGraceMs
        );
        registerTravelDeadline(stageId, nowMs + timeoutMs);
    }

    void clearTravelDeadline(int stageId) {
        arrivalDeadlineByStageId.remove(stageId);
    }

    Long getTravelDeadline(int stageId) {
        return arrivalDeadlineByStageId.get(stageId);
    }

    List<Integer> findExpiredTravelStages(long nowMs) {
        List<Integer> expired = new ArrayList<>();
        // Collect all overdue stages; caller handles fault declaration/reroute decisions.
        arrivalDeadlineByStageId.forEach((stageId, deadline) -> {
            if (nowMs > deadline) expired.add(stageId);
        });
        return expired;
    }
}
