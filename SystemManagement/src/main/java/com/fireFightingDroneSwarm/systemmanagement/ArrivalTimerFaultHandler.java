package com.fireFightingDroneSwarm.systemmanagement;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;


/**
 * Handles travel-arrival timeout bookkeeping for active stages.
 * All deadlines are stored and compared using simulation elapsed time (simElapsedMs).
 */
final class ArrivalTimerFaultHandler {

    private final long arrivalTimeoutGraceMs;
    private final long minArrivalTimeoutMs;
    private final double arrivalTimeoutFactor;

    private final Map<Integer, Long> arrivalDeadlineByStageId = new ConcurrentHashMap<>();

    ArrivalTimerFaultHandler() {
        this(4_000L, 8_000L, 1.125);
    }

    ArrivalTimerFaultHandler(long arrivalTimeoutGraceMs,
                             long minArrivalTimeoutMs,
                             double arrivalTimeoutFactor) {
        this.arrivalTimeoutGraceMs = arrivalTimeoutGraceMs;
        this.minArrivalTimeoutMs = minArrivalTimeoutMs;
        this.arrivalTimeoutFactor = arrivalTimeoutFactor;
    }

    void registerTravelDeadline(int stageId, long absoluteSimElapsedMs) {
        // Stage-level key avoids collisions when several drones service one incident.
        // absoluteSimElapsedMs is the deadline in simulation-scaled elapsed time.
        arrivalDeadlineByStageId.put(stageId, absoluteSimElapsedMs);
    }

    void registerTravelDeadlineFromEstimate(int stageId, double distanceMeters, double speedMetersPerSecond, long launchSimElapsedMs) {
        double safeSpeed = Math.max(1.0, speedMetersPerSecond);
        long expectedMs = (long) Math.ceil((distanceMeters / safeSpeed) * 1000.0);
        // Deadlines are stored in simulation elapsed time; no wall-clock scaling here.
        long timeoutMs = Math.max(
                minArrivalTimeoutMs,
                (long) (expectedMs * arrivalTimeoutFactor) + arrivalTimeoutGraceMs
        );
        long deadlineSimElapsedMs = launchSimElapsedMs + timeoutMs;
        registerTravelDeadline(stageId, deadlineSimElapsedMs);
    }

    void clearTravelDeadline(int stageId) {
        arrivalDeadlineByStageId.remove(stageId);
    }

    Long getTravelDeadline(int stageId) {
        return arrivalDeadlineByStageId.get(stageId);
    }

    List<Integer> findExpiredTravelStages(long currentSimElapsedMs) {
        List<Integer> expired = new ArrayList<>();
        // Collect all overdue stages; caller handles fault declaration/reroute decisions.
        // currentSimElapsedMs is the current simulation elapsed time to compare against stored deadlines.
        arrivalDeadlineByStageId.forEach((stageId, deadline) -> {
            if (currentSimElapsedMs > deadline) expired.add(stageId);
        });
        return expired;
    }
}
