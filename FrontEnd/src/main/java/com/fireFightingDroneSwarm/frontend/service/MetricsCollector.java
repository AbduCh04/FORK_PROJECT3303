package com.fireFightingDroneSwarm.frontend.service;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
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

    public synchronized void exportMetrics(Path outputPath) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(outputPath)) {
            writer.write("section,key,value");
            writer.newLine();

            List<String> systemKeys = new ArrayList<>(systemMetrics.keySet());
            Collections.sort(systemKeys);
            for (String key : systemKeys) {
                writer.write(String.format(Locale.US, "system,%s,%s", key, sanitizeCsv(systemMetrics.get(key))));
                writer.newLine();
            }

            writer.newLine();
            writer.write("section,drone_id,key,value");
            writer.newLine();

            List<Integer> droneIds = new ArrayList<>(droneMetrics.keySet());
            Collections.sort(droneIds);
            for (Integer droneId : droneIds) {
                Map<String, Number> perDroneMetrics = droneMetrics.get(droneId);
                if (perDroneMetrics == null) {
                    continue;
                }

                List<String> droneKeys = new ArrayList<>(perDroneMetrics.keySet());
                Collections.sort(droneKeys);
                for (String key : droneKeys) {
                    writer.write(String.format(Locale.US, "drone,%d,%s,%s", droneId, key, sanitizeCsv(perDroneMetrics.get(key))));
                    writer.newLine();
                }
            }

            writer.newLine();
            writer.write("section,incident_id,key,value");
            writer.newLine();

            List<Integer> incidentIds = new ArrayList<>(incidentMetrics.keySet());
            Collections.sort(incidentIds);
            for (Integer incidentId : incidentIds) {
                Map<String, Number> perIncidentMetrics = incidentMetrics.get(incidentId);
                if (perIncidentMetrics == null) {
                    continue;
                }

                List<String> incidentKeys = new ArrayList<>(perIncidentMetrics.keySet());
                Collections.sort(incidentKeys);
                for (String key : incidentKeys) {
                    writer.write(String.format(Locale.US, "incident,%d,%s,%s", incidentId, key, sanitizeCsv(perIncidentMetrics.get(key))));
                    writer.newLine();
                }
            }
        }
    }

    private String sanitizeCsv(Object value) {
        return value == null ? "" : String.valueOf(value).replace(",", ";"); // CHANGED: keep CSV rows valid even if a metric value ever contains a comma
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