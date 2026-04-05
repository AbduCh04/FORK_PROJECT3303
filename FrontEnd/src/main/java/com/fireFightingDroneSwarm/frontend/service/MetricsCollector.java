package com.fireFightingDroneSwarm.frontend.service;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * In-memory metrics store for FrontEnd.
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
        systemMetrics.put("totalReturnTrips", 0);
        systemMetrics.put("totalSimulationTimeMs", 0L);
        systemMetrics.put("totalCompletedMissions", 0);
        systemMetrics.put("completedIncidentCount", 0);
        systemMetrics.put("averageIncidentDurationMs", 0L);
        systemMetrics.put("averageIncidentExtinguishTimeMs", 0L);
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

    public synchronized int addSystemMetric(String name, int delta) {
        int updatedValue = toInt(systemMetrics.get(name)) + delta;
        systemMetrics.put(name, updatedValue);
        return updatedValue;
    }

    public synchronized int incrementSystemMetric(String name) {
        return addSystemMetric(name, 1);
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

    public synchronized int addDroneMetric(int droneId, String name, int delta) {
        Map<String, Number> metrics = droneMetrics.computeIfAbsent(droneId, ignored -> new HashMap<>());
        int updatedValue = toInt(metrics.get(name)) + delta;
        metrics.put(name, updatedValue);
        return updatedValue;
    }

    public synchronized int incrementDroneMetric(int droneId, String name) {
        return addDroneMetric(droneId, name, 1);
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

    public synchronized void visitIncidentMetrics(BiConsumer<Integer, Map<String, Number>> visitor) {
        incidentMetrics.forEach(visitor);
    }

    public synchronized int addIncidentMetric(int incidentId, String name, int delta) {
        Map<String, Number> metrics = incidentMetrics.computeIfAbsent(incidentId, ignored -> new HashMap<>());
        int updatedValue = toInt(metrics.get(name)) + delta;
        metrics.put(name, updatedValue);
        return updatedValue;
    }

    public synchronized int incrementIncidentMetric(int incidentId, String name) {
        return addIncidentMetric(incidentId, name, 1);
    }

    public void exportMetrics() {
        // Stub for later use.
    }

    private int toInt(Number value) {
        return value == null ? 0 : value.intValue();
    }

    public synchronized void reset() {
        systemMetrics.clear();
        systemMetrics.put("totalDispatches", 0);
        systemMetrics.put("totalFaults", 0);
        systemMetrics.put("totalDrops", 0);
        systemMetrics.put("totalReturnTrips", 0);
        systemMetrics.put("totalSimulationTimeMs", 0L);
        systemMetrics.put("totalCompletedMissions", 0);
        systemMetrics.put("completedIncidentCount", 0);
        systemMetrics.put("averageIncidentDurationMs", 0L);
        systemMetrics.put("averageIncidentExtinguishTimeMs", 0L);

        droneMetrics.clear();
        incidentMetrics.clear();
    }
}