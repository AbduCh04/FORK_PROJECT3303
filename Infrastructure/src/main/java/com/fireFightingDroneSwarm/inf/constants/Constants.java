package com.fireFightingDroneSwarm.inf.constants;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Properties;

public final class Constants {
    private Constants() {}

    private static final int DEFAULT_NUM_DRONES = 10;
    private static final float DEFAULT_SIM_SPEED_MULTIPLIER = 1.0f;
    private static final String DEFAULT_ZONE_FILE_NAME = "sample_zone_file.csv";
    private static final String DEFAULT_FIRE_INCIDENT_FILE_NAME = "Sample_event_file.csv";

    private static final String DEFAULT_CONFIG_FILE_PATH = "config/sim.properties";

    // System-wide runtime values loaded from config/sim.properties.
    public static int NUM_DRONES = DEFAULT_NUM_DRONES;
    public static float SIM_SPEED_MULTIPLIER = DEFAULT_SIM_SPEED_MULTIPLIER;
    public static String FIRE_INCIDENT_FILE_NAME = DEFAULT_FIRE_INCIDENT_FILE_NAME;
    public static String ZONE_FILE_NAME = DEFAULT_ZONE_FILE_NAME;

    private static volatile boolean isConfigSet = false;
    private static final Set<String> emittedResourceWarnings = new HashSet<>();

    // Shared local host used for subsystem command traffic.
    public static final String LOOPBACK_HOST = "127.0.0.1";

    // Networking: DroneManagement model 0 => multicast 230.0.0.10
    public static final int DRONE_MGMT_MODEL_INDEX = 0;

    public static final int DRONE_MGMT_COMMAND_PORT = 9000;
    public static final int DRONE_MGMT_MULTICAST_PORT = 9100;

    public static final long DRONE_MGMT_BROADCAST_PERIOD_MS = 33; // ~30 FPS

    // Netwoking: Fire incidents model 1 => multicast 230.0.0.11
    public static final int FIRE_INCIDENT_MODEL_INDEX = 1;
    public static final int FIRE_INCIDENT_COMMAND_PORT = 9001;
    public static final int FIRE_INCIDENT_MULTICAST_PORT = 9101;
    public static final long FIRE_INCIDENT_BROADCAST_PERIOD_MS = 1000;


    // Scheduler the glue (System Management) model 2  => 230.0.0.12
    public static final int SCHEDULER_MODEL_INDEX = 2;
    public static final int SCHEDULER_COMMAND_PORT = 9002;         // reserved (optional)
    public static final int SCHEDULER_MULTICAST_PORT = 9102;
    public static final long SCHEDULER_BROADCAST_PERIOD_MS = 1000;

    // Hostnames for command traffic
    public static final String SCHEDULER_HOST = "127.0.0.1";
    public static final String DRONE_MGMT_HOST = "127.0.0.1";
    public static final String FIRE_INCIDENT_HOST = "127.0.0.1";


    //=======================================================
    // Runtime configuration bootstrapping
    //=======================================================

    public static synchronized void SetFromRuntimeConfig() {
        if (isConfigSet) {
            return;
        }

        Path projectRoot = findProjectRoot().toPath();

        Path configPath = projectRoot.resolve(DEFAULT_CONFIG_FILE_PATH);
        List<String> warnings = new ArrayList<>();
        Properties props = new Properties();

        if (Files.exists(configPath)) {
            try (InputStream is = Files.newInputStream(configPath)) {
                props.load(is);
            } catch (IOException e) {
                warnings.add("Could not read '" + configPath + "' (" + e.getMessage() + "). Using defaults.");
            }
        } else {
            warnings.add("Config file not found at '" + configPath + "'. Using defaults.");
        }

        NUM_DRONES = parsePositiveInt(props, "numDrones", DEFAULT_NUM_DRONES, warnings);
        SIM_SPEED_MULTIPLIER = parsePositiveFloat(props, "simSpeedMultiplier", DEFAULT_SIM_SPEED_MULTIPLIER, warnings);
        ZONE_FILE_NAME = parseScenarioSubpath(props, "zoneFileName", DEFAULT_ZONE_FILE_NAME, warnings);
        FIRE_INCIDENT_FILE_NAME = parseScenarioSubpath(props, "fireIncidentFileName", DEFAULT_FIRE_INCIDENT_FILE_NAME, warnings);

        if (!warnings.isEmpty()) {
            printWarningSummary(warnings);
        }

        isConfigSet = true;
    }

    private static int parsePositiveInt(Properties props, String key, int defaultValue, List<String> warnings) {
        String raw = props.getProperty(key);
        if (raw == null) return defaultValue;

        try {
            int parsed = Integer.parseInt(raw.trim());
            if (parsed <= 0) {
                warnings.add("Key '" + key + "' must be > 0. Using default " + defaultValue + ".");
                return defaultValue;
            }
            return parsed;
        } catch (NumberFormatException ex) {
            warnings.add("Key '" + key + "' value '" + raw + "' is invalid. Using default " + defaultValue + ".");
            return defaultValue;
        }
    }

    private static float parsePositiveFloat(Properties props, String key, float defaultValue, List<String> warnings) {
        String raw = props.getProperty(key);
        if (raw == null) return defaultValue;

        try {
            float parsed = Float.parseFloat(raw.trim());
            if (parsed <= 0f) {
                warnings.add("Key '" + key + "' must be > 0. Using default " + defaultValue + ".");
                return defaultValue;
            }
            return parsed;
        } catch (NumberFormatException ex) {
            warnings.add("Key '" + key + "' value '" + raw + "' is invalid. Using default " + defaultValue + ".");
            return defaultValue;
        }
    }

    private static String parseScenarioSubpath(Properties props, String key, String defaultValue, List<String> warnings) {
        String raw = props.getProperty(key);
        if (raw == null) return defaultValue;

        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            warnings.add("Key '" + key + "' cannot be blank. Using default '" + defaultValue + "'.");
            return defaultValue;
        }

        String normalized = trimmed.replace('\\', '/');

        // Configured scenario resources must include a scenario folder prefix.
        if (!normalized.contains("/")) {
            if(!normalized.toLowerCase().equals("default")) {
                warnings.add("Key '" + key + "' value '" + raw + "' should include a folder prefix (e.g. 'scenarios/'). Using default '" + defaultValue + "'.");
            }
            return defaultValue;
        }

        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }

        if (normalized.isEmpty()) {
            warnings.add("Key '" + key + "' resolved to an empty resource name. Using default '" + defaultValue + "'.");
            return defaultValue;
        }

        return normalized;
    }

    public static InputStream openFireIncidentCsvStream() {
        return openConfiguredCsvStream(FIRE_INCIDENT_FILE_NAME, DEFAULT_FIRE_INCIDENT_FILE_NAME, "fireIncidentFileName");
    }

    public static InputStream openZoneCsvStream() {
        return openConfiguredCsvStream(ZONE_FILE_NAME, DEFAULT_ZONE_FILE_NAME, "zoneFileName");
    }

    private static InputStream openConfiguredCsvStream(String configuredName, String defaultName, String configKey) {
        String configured = normalizeResourceName(configuredName);
        String fallback = normalizeResourceName(defaultName);

        InputStream configuredStream = Constants.class.getClassLoader().getResourceAsStream(configured);
        if (configuredStream != null) return configuredStream;

        if (!configured.equals(fallback)) {
            warnOnce("Resource '" + configured + "' from key '" + configKey + "' was not found on classpath. Using default '" + fallback + "'.");
        }

        InputStream fallbackStream = Constants.class.getClassLoader().getResourceAsStream(fallback);
        if (fallbackStream == null) {
            warnOnce("Default resource '" + fallback + "' is missing from classpath.");
        }

        return fallbackStream;
    }

    private static String normalizeResourceName(String name) {
        if (name == null) return "";
        String normalized = name.trim().replace('\\', '/');
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        return normalized;
    }

    private static synchronized void warnOnce(String warning) {
        if (emittedResourceWarnings.add(warning)) {
            System.err.println("[Constants] " + warning);
        }
    }

    private static void printWarningSummary(List<String> warnings) {
        StringBuilder sb = new StringBuilder();
        sb.append("[Constants] Config warnings (fallback defaults applied):");
        for (String warning : warnings) {
            sb.append(System.lineSeparator()).append(" - ").append(warning);
        }
        System.err.println(sb);
    }

    private static File findProjectRoot() {
        File dir = new File(System.getProperty("user.dir"));

        while (dir != null) {
            boolean looksLikeRoot = new File(dir, "pom.xml").exists() &&
                    new File(dir, "FrontEnd").exists() &&
                    new File(dir, "FireIncident").exists() &&
                    new File(dir, "SystemManagement").exists() &&
                    new File(dir, "DroneManagement").exists();

            if (looksLikeRoot) return dir;

            dir = dir.getParentFile();
        }

        throw new IllegalStateException("Could not locate project root directory");
    }
}


