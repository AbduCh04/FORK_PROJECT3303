package com.fireFightingDroneSwarm.frontend.service;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * In-memory metrics store for FrontEnd.
 * Task 1 only provides storage and getters.
 * Metric population and snapshot diffing are handled in later tasks.
 */
public class MetricsCollector {

    // System-level metrics
    private final Map<String, Number> systemMetrics = new HashMap<>();

    // Per-drone metrics: droneId -> metric name -> value
    private final Map<Integer, Map<String, Number>> droneMetrics = new HashMap<>();

    // Per-incident metrics: incidentId -> metric name -> value
    private final Map<Integer, Map<String, Number>> incidentMetrics = new HashMap<>();

    public MetricsCollector() {
        systemMetrics.put("totalDispatches", 0);
        systemMetrics.put("totalFaults", 0);
        systemMetrics.put("totalDrops", 0);
    }

    // System-level metrics

    public synchronized void setSystemMetric(String name, Number value) {
        systemMetrics.put(name, value);
    }

    public synchronized Number getSystemMetric(String name) {
        return systemMetrics.get(name);
    }

    public synchronized Map<String, Number> getSystemMetrics() {
        return Collections.unmodifiableMap(new HashMap<>(systemMetrics));
    }

    // Drone metrics

    public synchronized void setDroneMetric(int droneId, String name, Number value) {
        droneMetrics
                .computeIfAbsent(droneId, ignored -> new HashMap<>())
                .put(name, value);
    }

    public synchronized Number getDroneMetric(int droneId, String name) {
        Map<String, Number> metrics = droneMetrics.get(droneId);
        return metrics == null ? null : metrics.get(name);
    }

    public synchronized Map<String, Number> getDroneMetrics(int droneId) {
        Map<String, Number> metrics = droneMetrics.get(droneId);
        return metrics == null
                ? Map.of()
                : Collections.unmodifiableMap(new HashMap<>(metrics));
    }

    public synchronized Map<Integer, Map<String, Number>> getAllDroneMetrics() {
        Map<Integer, Map<String, Number>> copy = new HashMap<>();
        for (Map.Entry<Integer, Map<String, Number>> entry : droneMetrics.entrySet()) {
            copy.put(entry.getKey(), Collections.unmodifiableMap(new HashMap<>(entry.getValue())));
        }
        return Collections.unmodifiableMap(copy);
    }

    // Incident metrics

    public synchronized void setIncidentMetric(int incidentId, String name, Number value) {
        incidentMetrics
                .computeIfAbsent(incidentId, ignored -> new HashMap<>())
                .put(name, value);
    }

    public synchronized Number getIncidentMetric(int incidentId, String name) {
        Map<String, Number> metrics = incidentMetrics.get(incidentId);
        return metrics == null ? null : metrics.get(name);
    }

    public synchronized Map<String, Number> getIncidentMetrics(int incidentId) {
        Map<String, Number> metrics = incidentMetrics.get(incidentId);
        return metrics == null
                ? Map.of()
                : Collections.unmodifiableMap(new HashMap<>(metrics));
    }

    public synchronized Map<Integer, Map<String, Number>> getAllIncidentMetrics() {
        Map<Integer, Map<String, Number>> copy = new HashMap<>();
        for (Map.Entry<Integer, Map<String, Number>> entry : incidentMetrics.entrySet()) {
            copy.put(entry.getKey(), Collections.unmodifiableMap(new HashMap<>(entry.getValue())));
        }
        return Collections.unmodifiableMap(copy);
    }

    public void exportMetrics() {
        // Stub for later use.
    }

    public synchronized void reset() {
        systemMetrics.clear();
        systemMetrics.put("totalDispatches", 0);
        systemMetrics.put("totalFaults", 0);
        systemMetrics.put("totalDrops", 0);

        droneMetrics.clear();
        incidentMetrics.clear();
    }
}