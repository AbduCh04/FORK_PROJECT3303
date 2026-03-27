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

    private final Map<Integer, Long> arrivalDeadlineByIncidentId = new ConcurrentHashMap<>();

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

    void registerTravelDeadline(int incidentId, long absoluteDeadlineMs) {
        arrivalDeadlineByIncidentId.put(incidentId, absoluteDeadlineMs);
    }

    void registerTravelDeadlineFromEstimate(int incidentId, double distanceMeters, double speedMetersPerSecond, long nowMs) {
        double safeSpeed = Math.max(1.0, speedMetersPerSecond);
        long expectedMs = (long) ((distanceMeters / safeSpeed) * 1000.0);
        long timeoutMs = Math.max(
                minArrivalTimeoutMs,
                (long) (expectedMs * arrivalTimeoutFactor) + arrivalTimeoutGraceMs
        );
        registerTravelDeadline(incidentId, nowMs + timeoutMs);
    }

    void clearTravelDeadline(int incidentId) {
        arrivalDeadlineByIncidentId.remove(incidentId);
    }

    Long getTravelDeadline(int incidentId) {
        return arrivalDeadlineByIncidentId.get(incidentId);
    }

    List<Integer> findExpiredTravelIncidents(long nowMs) {
        List<Integer> expired = new ArrayList<>();
        arrivalDeadlineByIncidentId.forEach((incidentId, deadline) -> {
            if (nowMs > deadline) expired.add(incidentId);
        });
        return expired;
    }
}

