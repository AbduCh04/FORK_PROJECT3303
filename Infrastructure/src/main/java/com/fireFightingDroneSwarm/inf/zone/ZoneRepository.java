package com.fireFightingDroneSwarm.inf.zone;

import java.awt.geom.Point2D;
import com.fireFightingDroneSwarm.inf.constants.Constants;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

public final class ZoneRepository {

    private ZoneRepository() {}

    // thread-safe read-only cache
    private static final AtomicReference<List<Zone>> CACHED = new AtomicReference<>(null);
    private static final AtomicReference<String> CACHED_RESOURCE_NAME = new AtomicReference<>(null);

    public static synchronized List<Zone> getZones() {
        String configuredResourceName = Constants.ZONE_FILE_NAME;
        List<Zone> z = CACHED.get();
        if (z != null && Objects.equals(CACHED_RESOURCE_NAME.get(), configuredResourceName)) return z;

        List<Zone> loaded = loadFromResource(configuredResourceName);
        CACHED.set(Collections.unmodifiableList(loaded));

        CACHED_RESOURCE_NAME.set(configuredResourceName);
        return CACHED.get();
    }

    public static Zone getZoneById(int id) {
        for (Zone z : getZones()) {
            if (z.getId() == id) return z;
        }
        return null;
    }

    public static double getLongestZoneDistanceFromBase() {
        Zone farthest = null;
        double maxDist = -1;

        for (Zone z : getZones()) {
            double dist = Point2D.distance(z.getZoneCenter().x, z.getZoneCenter().y, 0, 0);
            if (dist > maxDist) {
                maxDist = dist;
                farthest = z;
            }
        }
        return maxDist;
    }

    private static List<Zone> loadFromResource(String resourceName) {
        List<Zone> zones = new ArrayList<>();

        try (InputStream is = ZoneRepository.class.getClassLoader().getResourceAsStream(resourceName)) {
            if (is == null) {
                System.err.println("[ZoneRepository] resource not found: " + resourceName);
                return zones;
            }

            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                boolean firstNonEmpty = true;

                while ((line = br.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty()) continue;
                    if (line.startsWith("#")) continue;

                    if (firstNonEmpty) {
                        firstNonEmpty = false;
                        if (looksLikeHeader(line)) continue;
                    }

                    Zone z = parseZoneLine(line);
                    if (z != null) zones.add(z);
                }
            }
        } catch (Exception e) {
            System.err.println("[ZoneRepository] load error: " + e.getMessage());
            e.printStackTrace();
        }

        // optional: sort by ID
        zones.sort(Comparator.comparingInt(Zone::getId));
        return zones;
    }

    private static boolean looksLikeHeader(String line) {
        // header usually starts with "Zone"
        return line.toLowerCase().startsWith("zone");
    }

    /**
     * Parses: Zone ID,Zone Start,Zone End
     */
    private static Zone parseZoneLine(String line) {
        String[] c = splitCsv(line);
        if (c.length < 3) {
            System.err.println("[ZoneRepository] bad line (need 3 cols): " + line);
            return null;
        }

        try {
            int id = Integer.parseInt(c[0].trim());

            int[] start = parsePointSemicolon(c[1]);
            int[] end = parsePointSemicolon(c[2]);

            return new Zone(id, start[0], start[1], end[0], end[1]);

        } catch (Exception e) {
            System.err.println("[ZoneRepository] parse error: " + line + " | " + e.getMessage());
            return null;
        }
    }

    private static int[] parsePointSemicolon(String token) {
        // token like "(700;600)"
        String s = token.trim();
        s = s.replace("(", "").replace(")", "").trim();
        String[] parts = s.split(";");
        if (parts.length != 2) throw new IllegalArgumentException("Bad point token: " + token);

        int x = Integer.parseInt(parts[0].trim());
        int y = Integer.parseInt(parts[1].trim());
        return new int[]{x, y};
    }

    /**
     * CSV splitter supporting quoted fields.
     */
    private static String[] splitCsv(String line) {
        ArrayList<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);

            if (ch == '"') { inQuotes = !inQuotes; continue; }

            if (ch == ',' && !inQuotes) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        out.add(cur.toString().trim());
        return out.toArray(new String[0]);
    }
}