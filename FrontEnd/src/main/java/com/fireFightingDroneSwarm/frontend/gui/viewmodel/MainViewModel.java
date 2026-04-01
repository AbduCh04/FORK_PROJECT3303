package com.fireFightingDroneSwarm.frontend.gui.viewmodel;

import com.fireFightingDroneSwarm.frontend.service.DroneManagementService;
import com.fireFightingDroneSwarm.frontend.service.FireIncidentService;
import com.fireFightingDroneSwarm.frontend.service.SysSchedulerService;
import com.fireFightingDroneSwarm.inf.drone.DroneFaultType;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import com.fireFightingDroneSwarm.inf.msg.NetUtil;
import com.fireFightingDroneSwarm.inf.zone.Zone;
import com.fireFightingDroneSwarm.inf.zone.ZoneRepository;
import com.fireFightingDroneSwarm.frontend.service.MetricsCollector;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;

import java.net.InetAddress;
import java.util.*;
import java.util.function.Consumer;
import java.io.*;

public class MainViewModel {
    private static final int GUI_REFRESH_PERIOD_MS = 33; // ~30 FPS

    // shared static config
    private final List<Zone> zones = ZoneRepository.getZones();
    private final MetricsCollector metricsCollector = new MetricsCollector();

    // latest state caches (immutable snapshot lists)
    private volatile List<FireIncidentSnapshot> fires = List.of();
    private volatile List<DroneSnapshot> drones = List.of();
    private volatile List<MissionStageSnapshot> missions = List.of();

    // previous snapshot maps for diffing on the next refresh cycle
    private volatile Map<Integer, DroneSnapshot> previousDronesById = Map.of();
    private volatile Map<Integer, FireIncidentSnapshot> previousFiresById = Map.of();
    private volatile Map<Integer, MissionStageSnapshot> previousMissionsById = Map.of();

    // services
    private DroneManagementService droneSvc;
    private FireIncidentService fireSvc;
    private SysSchedulerService schedulerSvc;

    // processes
    private Process fireProcess;
    private Process schedulerProcess;
    private Process droneProcess;

    private volatile boolean simulationRunning = false;

    // repaint callback
    private Runnable invalidate = () -> {};

    // refresh loop (pull latest snapshots from services)
    private Timeline refreshLoop;

    private boolean isWindows = System.getProperty("os.name").toLowerCase().contains("win");
    private String mvnCommand = isWindows ? "mvn.cmd" : "mvn";

    /*
    public void start() {
        try {
            //Use centralized loopback resolution to keep networking configuration consistent across services
            InetAddress host = NetUtil.loopbackAddress();

            droneSvc = new DroneManagementService(host);
            fireSvc = new FireIncidentService(host);
            schedulerSvc = new SysSchedulerService(host);

            droneSvc.start();
            fireSvc.start();
            schedulerSvc.start();

            refreshLoop = new Timeline(new KeyFrame(Duration.millis(GUI_REFRESH_PERIOD_MS), e -> refreshFromServices()));
            refreshLoop.setCycleCount(Timeline.INDEFINITE);
            refreshLoop.play();

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

     */

    public void startSimulation() {
        if (simulationRunning) return;

        try {
            fireProcess = launchModule("FireIncident");
            Thread.sleep(700);

            schedulerProcess = launchModule("SystemManagement");
            Thread.sleep(700);

            droneProcess = launchModule("DroneManagement");
            Thread.sleep(700);

            startFrontendServices();
            simulationRunning = true;
            invalidate.run();

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void startFrontendServices() throws Exception {
        InetAddress host = NetUtil.loopbackAddress();

        droneSvc = new DroneManagementService(host);
        fireSvc = new FireIncidentService(host);
        schedulerSvc = new SysSchedulerService(host);

        droneSvc.start();
        fireSvc.start();
        schedulerSvc.start();

        refreshLoop = new Timeline(new KeyFrame(Duration.millis(GUI_REFRESH_PERIOD_MS), e -> refreshFromServices()));
        refreshLoop.setCycleCount(Timeline.INDEFINITE);
        refreshLoop.play();
    }

    private Process launchModule(String moduleName) throws Exception {
        File root = findProjectRoot();
        ProcessBuilder pb = buildMvnProcess(List.of("-pl", moduleName, "exec:java", "-q"));


        pb.directory(root);
        pb.redirectErrorStream(true);
        pb.inheritIO();

        return pb.start();
    }

    private ProcessBuilder buildMvnProcess(List<String> args) {
        File wrapper = findMvnWrapper();
        List<String> command = new ArrayList<>();

        if (isWindows) {
            command.add("cmd");
            command.add("/c");
            command.add(wrapper.getAbsolutePath());
        } else {
            command.add(wrapper.getAbsolutePath());
        }

        command.addAll(args);
        ProcessBuilder pb = new ProcessBuilder(command);

        // Fix JAVA_HOME spaces issue (when PATH var has quotes in it) on Windows
        // by using the running JVM's home
        String javaHome = System.getProperty("java.home");
        if (javaHome != null) {
            pb.environment().put("JAVA_HOME", javaHome);
        }

        return pb;
    }


    private File findMvnWrapper() {
        File root = findProjectRoot();
        String wrapperName = isWindows ? "mvnw.cmd" : "mvnw";
        return new File(root, wrapperName);
    }


    private File findProjectRoot() {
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

    // Helper method to completely kill a process tree
    private void destroyProcessTree(Process process) {
        if (process != null) {
            // Kill all child processes (the actual Maven/Java modules)
            process.descendants().forEach(ProcessHandle::destroy);
            // Kill the parent process (the cmd shell)
            process.destroy();
        }
    }

    public void stopSimulation() {
        simulationRunning = false;

        if (refreshLoop != null) {
            refreshLoop.stop();
            refreshLoop = null;
        }

        try { if (droneSvc != null) droneSvc.close(); } catch (Exception ignored) {}
        try { if (fireSvc != null) fireSvc.close(); } catch (Exception ignored) {}
        try { if (schedulerSvc != null) schedulerSvc.close(); } catch (Exception ignored) {}

        droneSvc = null;
        fireSvc = null;
        schedulerSvc = null;

        // Use the new helper method here
        destroyProcessTree(fireProcess);
        fireProcess = null;

        destroyProcessTree(schedulerProcess);
        schedulerProcess = null;

        destroyProcessTree(droneProcess);
        droneProcess = null;

        fires = List.of();
        drones = List.of();
        missions = List.of();

        previousFiresById = Map.of();
        previousDronesById = Map.of();
        previousMissionsById = Map.of();

        invalidate.run();
    }

    public boolean isSimulationRunning() {
        return simulationRunning;
    }

    public void injectFault(int droneId, DroneFaultType faultType) {
        if (!simulationRunning || droneSvc == null || faultType == null) {
            return;
        }

        new Thread(() -> {
            try {
                droneSvc.sendFaultInjection(droneId, faultType);
            } catch (Exception e) {
                System.err.println("[MainViewModel] Failed to inject fault: " + e.getMessage());
            }
        }, "inject-fault-thread").start();
    }

    public void runAllTests(Consumer<String> onOutput, Consumer<Boolean> onFinished) {
        new Thread(() -> {
            boolean success = false;

            try {
                File root = findProjectRoot();
                File wrapper = findMvnWrapper();
                ProcessBuilder pb = buildMvnProcess(List.of("test"));

                pb.directory(root);
                pb.redirectErrorStream(true);

                Process process = pb.start();

                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (onOutput != null) {
                            onOutput.accept(line);
                        }
                    }
                }

                int exitCode = process.waitFor();
                success = (exitCode == 0);

            } catch (Exception e) {
                if (onOutput != null) {
                    onOutput.accept("Error while running tests: " + e.getMessage());
                }
            }

            if (onFinished != null) {
                onFinished.accept(success);
            }
        }, "run-all-tests-thread").start();
    }

    private Map<Integer, DroneSnapshot> indexDronesById(List<DroneSnapshot> droneSnapshots) {
        Map<Integer, DroneSnapshot> byId = new HashMap<>();
        for (DroneSnapshot drone : droneSnapshots) {
            byId.put(drone.id(), drone);
        }
        return Collections.unmodifiableMap(byId);
    }

    private Map<Integer, FireIncidentSnapshot> indexFiresById(List<FireIncidentSnapshot> fireSnapshots) {
        Map<Integer, FireIncidentSnapshot> byId = new HashMap<>();
        for (FireIncidentSnapshot fire : fireSnapshots) {
            byId.put(fire.incidentId(), fire);
        }
        return Collections.unmodifiableMap(byId);
    }

    private Map<Integer, MissionStageSnapshot> indexMissionsById(List<MissionStageSnapshot> missionSnapshots) {
        Map<Integer, MissionStageSnapshot> byId = new HashMap<>();
        for (MissionStageSnapshot mission : missionSnapshots) {
            byId.put(mission.stageId(), mission);
        }
        return Collections.unmodifiableMap(byId);
    }

    private void refreshFromServices() {
        previousFiresById = indexFiresById(fires);
        previousDronesById = indexDronesById(drones);
        previousMissionsById = indexMissionsById(missions);

        fires = fireSvc.getLatest();
        drones = droneSvc.getLatest();
        missions = schedulerSvc.getLatestMissions();

        invalidate.run();
    }

    public void onInvalidate(Runnable r) {
        this.invalidate = r != null ? r : () -> {};
        this.invalidate.run(); // paint once immediately
    }

    //  View-Model --> getters for renderer
    public List<Zone> getZones() { return zones; }
    public List<FireIncidentSnapshot> getFires() { return fires; }
    public List<DroneSnapshot> getDrones() { return drones; }
    public List<MissionStageSnapshot> getMissions() { return missions; }
    public MetricsCollector getMetricsCollector() { return metricsCollector; }

    public Map<Integer, FireIncidentSnapshot> getPreviousFiresById() { return previousFiresById; }
    public Map<Integer, DroneSnapshot> getPreviousDronesById() { return previousDronesById; }
    public Map<Integer, MissionStageSnapshot> getPreviousMissionsById() { return previousMissionsById; }
}
