package com.fireFightingDroneSwarm.inf.log;


import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Thread-safe, append-only in-memory log of simulation events.
 *
 * Rules:
 *  - append() has NO side effects on simulation logic.
 *  - All metric computation happens AFTER the run via computeMetrics().
 *  - dumpCsv() writes the full event list to a file for offline analysis.
 */
public final class SimEventLog {

    private final ConcurrentLinkedQueue<SimEvent> events = new ConcurrentLinkedQueue<>();

    /** Append an event record — passive, never blocks simulation logic. */
    public void append(SimEvent event) {
        events.add(event);
    }

    /** Dump all events to a CSV file at {@code path}. */
    public void dumpCsv(Path path) {
        try (PrintWriter w = new PrintWriter(new FileWriter(path.toFile()))) {
            w.println("simTimeMs,simTimeFormatted,eventType,droneId,zoneId,metadata");
            for (SimEvent e : events) {
                w.printf("%d,%s,%s,%d,%d,%s%n",
                        e.simTimeMs(),
                        formatSimTime(e.simTimeMs()),
                        e.eventType(),
                        e.droneId(),
                        e.zoneId(),
                        escapeCsv(e.metadata()));
            }
        } catch (IOException ex) {
            System.err.println("[SimEventLog] Failed to write CSV to " + path + ": " + ex.getMessage());
        }
    }
    
    private static String formatSimTime(long simTimeMs) {
        long ms   = simTimeMs % 1000;
        long secs = (simTimeMs / 1000) % 60;
        long mins = (simTimeMs / 60_000) % 60;
        long hrs  = simTimeMs / 3_600_000;
        return String.format("%02d:%02d:%02d.%03d", hrs, mins, secs, ms);
    }

    /**
     * Compute post-run performance metrics from logged events.
     * Called AFTER the simulation ends — NOT during runtime.
     *
     * Metrics per incident:
     *   response time   = DRONE_DISPATCHED.simTimeMs - FIRE_DETECTED.simTimeMs
     *   travel time     = DRONE_ARRIVED.simTimeMs    - DRONE_DISPATCHED.simTimeMs
     *   extinguish time = FIRE_EXTINGUISHED.simTimeMs - FIRE_DETECTED.simTimeMs
     *
     * System metric:
     *   total sim time  = last event simTimeMs - first event simTimeMs
     *
     * @return human-readable summary string (also suitable for printing)
     */
    public String computeMetrics() {
        if (events.isEmpty()) {
            return "[SimEventLog] No events recorded — metrics unavailable.";
        }

        Map<Integer, Long> detectedAt    = new LinkedHashMap<>();
        Map<Integer, Long> dispatchedAt  = new LinkedHashMap<>();
        Map<Integer, Long> arrivedAt     = new LinkedHashMap<>();
        Map<Integer, Long> extinguishedAt = new LinkedHashMap<>();

        long firstEventMs = Long.MAX_VALUE;
        long lastEventMs  = Long.MIN_VALUE;

        for (SimEvent e : events) {
            if (e.simTimeMs() < firstEventMs) firstEventMs = e.simTimeMs();
            if (e.simTimeMs() > lastEventMs)  lastEventMs  = e.simTimeMs();

            int incidentId = parseIncidentId(e.metadata());
            if (incidentId < 0) continue;

            // putIfAbsent: only the first occurrence of each event type per incident counts
            switch (e.eventType()) {
                case "FIRE_DETECTED"     -> detectedAt.putIfAbsent(incidentId, e.simTimeMs());
                case "DRONE_DISPATCHED"  -> dispatchedAt.putIfAbsent(incidentId, e.simTimeMs());
                case "DRONE_ARRIVED"     -> arrivedAt.putIfAbsent(incidentId, e.simTimeMs());
                case "FIRE_EXTINGUISHED" -> extinguishedAt.putIfAbsent(incidentId, e.simTimeMs());
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("=== Post-Run Simulation Metrics ===\n");
        sb.append(String.format("Total sim time : %.2f s%n",
                (lastEventMs - firstEventMs) / 1000.0));
        sb.append(String.format("Events logged  : %d%n", events.size()));
        sb.append(String.format("%-12s  %-16s  %-14s  %-16s%n",
                "IncidentId", "ResponseTime(s)", "TravelTime(s)", "ExtinguishTime(s)"));
        sb.append("-".repeat(65) + "\n");

        Set<Integer> allIncidents = new LinkedHashSet<>();
        allIncidents.addAll(detectedAt.keySet());
        allIncidents.addAll(extinguishedAt.keySet());

        for (int incidentId : allIncidents) {
            Long detected    = detectedAt.get(incidentId);
            Long dispatched  = dispatchedAt.get(incidentId);
            Long arrived     = arrivedAt.get(incidentId);
            Long extinguished = extinguishedAt.get(incidentId);

            String responseTime   = (detected != null && dispatched != null)
                    ? String.format("%.2f", (dispatched - detected) / 1000.0) : "N/A";
            String travelTime     = (dispatched != null && arrived != null)
                    ? String.format("%.2f", (arrived - dispatched) / 1000.0) : "N/A";
            String extinguishTime = (detected != null && extinguished != null)
                    ? String.format("%.2f", (extinguished - detected) / 1000.0) : "N/A";

            sb.append(String.format("%-12d  %-16s  %-14s  %-16s%n",
                    incidentId, responseTime, travelTime, extinguishTime));
        }

        return sb.toString();
    }

    private static int parseIncidentId(String metadata) {
        if (metadata == null || metadata.isEmpty()) return -1;
        for (String part : metadata.split(",")) {
            if (part.startsWith("incident=")) {
                try { return Integer.parseInt(part.substring(9).trim()); } catch (NumberFormatException ignored) {}
            }
        }
        return -1;
    }

    private static String escapeCsv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
