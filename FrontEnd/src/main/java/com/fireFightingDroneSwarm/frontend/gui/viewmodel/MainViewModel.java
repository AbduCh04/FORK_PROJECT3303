package com.fireFightingDroneSwarm.frontend.gui.viewmodel;

import com.fireFightingDroneSwarm.frontend.service.DroneManagementService;
import com.fireFightingDroneSwarm.frontend.service.FireIncidentService;
import com.fireFightingDroneSwarm.frontend.service.SysSchedulerService;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import com.fireFightingDroneSwarm.inf.drone.DroneFaultType;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import com.fireFightingDroneSwarm.inf.msg.NetUtil;
import com.fireFightingDroneSwarm.inf.zone.Zone;
import com.fireFightingDroneSwarm.inf.zone.ZoneRepository;
import com.fireFightingDroneSwarm.frontend.service.MetricsCollector;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.enums.FireIncidentStatus;
import com.fireFightingDroneSwarm.inf.enums.MissionState;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;

import java.net.InetAddress;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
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

    private volatile Map<Integer, DroneSnapshot> currentDronesById = Map.of();
    private volatile Map<Integer, FireIncidentSnapshot> currentFiresById = Map.of();
    private volatile Map<Integer, MissionStageSnapshot> currentMissionsById = Map.of();

    private long lastMetricsUpdateTimeMs = 0L;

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

    private long simulationStartTimeMs = 0L; //kept for tests

    private boolean isWindows = System.getProperty("os.name").toLowerCase().contains("win");
    private String mvnCommand = isWindows ? "mvn.cmd" : "mvn";

    // Simulation timer state
    private AtomicLong lastRealClockMs = new AtomicLong(0L);
    private AtomicLong accumulatedSimMs = new AtomicLong(0L);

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

        metricsCollector.reset();
        lastMetricsUpdateTimeMs = 0L;

        try {
            fireProcess = launchModule("FireIncident");
            Thread.sleep(700);

            schedulerProcess = launchModule("SystemManagement");
            Thread.sleep(700);

            droneProcess = launchModule("DroneManagement");
            Thread.sleep(700);

            resetSimulationClock();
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
//        pb.redirectErrorStream(true);
//        pb.inheritIO();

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


        long finalSimTimeMs = (droneSvc != null) ? droneSvc.getLatestSimTimeMs() : 0L;

        try { if (droneSvc != null) droneSvc.close(); } catch (Exception ignored) {}
        try { if (fireSvc != null) fireSvc.close(); } catch (Exception ignored) {}
        try { if (schedulerSvc != null) schedulerSvc.close(); } catch (Exception ignored) {}

        droneSvc = null;
        fireSvc = null;
        schedulerSvc = null;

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

        currentFiresById = Map.of();
        currentDronesById = Map.of();
        currentMissionsById = Map.of();

        metricsCollector.setSystemMetric("totalSimulationTimeMs", Math.max(0L, finalSimTimeMs));

        lastMetricsUpdateTimeMs = 0L;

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
        previousFiresById = currentFiresById;
        previousDronesById = currentDronesById;
        previousMissionsById = currentMissionsById;

        List<FireIncidentSnapshot> latestFires = fireSvc != null ? fireSvc.getLatest() : List.of();
        List<DroneSnapshot> latestDrones = droneSvc != null ? droneSvc.getLatest() : List.of();
        List<MissionStageSnapshot> latestMissions = schedulerSvc != null ? schedulerSvc.getLatestMissions() : List.of();

        fires = latestFires != null ? latestFires : List.of();
        drones = latestDrones != null ? latestDrones : List.of();
        missions = latestMissions != null ? latestMissions : List.of();

        currentFiresById = indexFiresById(fires);
        currentDronesById = indexDronesById(drones);
        currentMissionsById = indexMissionsById(missions);

        updateMetricsFromSnapshots(currentDronesById, currentFiresById, currentMissionsById);

        invalidate.run();
    }

    private void updateMetricsFromSnapshots(
            Map<Integer, DroneSnapshot> currentDronesById,
            Map<Integer, FireIncidentSnapshot> currentFiresById,
            Map<Integer, MissionStageSnapshot> currentMissionsById
    ) {

        long currentSimMs = getCurrentSimMs();
        updateCurrentSystemMetrics(currentDronesById, currentFiresById, currentMissionsById);
        updateCurrentDroneMetrics(currentDronesById);
        updateCurrentIncidentMetrics(currentFiresById);
        updatePerformanceMetrics(currentDronesById, currentSimMs);
        updateMissionTransitionMetrics(currentMissionsById);
        updateFireTransitionMetrics(currentFiresById, currentSimMs);
        updateDroneTransitionMetrics(currentDronesById, currentSimMs);
    }

    private long getCurrentSimMs() {
        if (droneSvc != null) {
            long droneSimMs = droneSvc.getLatestSimTimeMs();
            if (droneSimMs > 0L) return droneSimMs;
        }
        return accumulatedSimMs.get();
    }

    private void updateCurrentSystemMetrics(
            Map<Integer, DroneSnapshot> currentDronesById,
            Map<Integer, FireIncidentSnapshot> currentFiresById,
            Map<Integer, MissionStageSnapshot> currentMissionsById
    ) {
        int activeFireCount = 0;
        int faultedDroneCount = 0;
        int extinguishingFireCount = 0;

        for (FireIncidentSnapshot fire : currentFiresById.values()) {
            if (fire.status() != FireIncidentStatus.EXTINGUISHED) {
                activeFireCount++;
            }
            if (fire.status() == FireIncidentStatus.EXTINGUISHING) {
                extinguishingFireCount++;
            }
        }

        for (DroneSnapshot drone : currentDronesById.values()) {
            if (drone.status() == DroneEnums.DroneStatus.FAULT_DETECTED) {
                faultedDroneCount++;
            }
        }

        metricsCollector.setSystemMetric("activeDroneCount", currentDronesById.size());
        metricsCollector.setSystemMetric("activeFireCount", activeFireCount);
        metricsCollector.setSystemMetric("activeMissionCount", currentMissionsById.size());
        metricsCollector.setSystemMetric("currentFaultedDroneCount", faultedDroneCount);
        metricsCollector.setSystemMetric("currentExtinguishingFireCount", extinguishingFireCount);
    }

    private void updateCurrentDroneMetrics(Map<Integer, DroneSnapshot> currentDronesById) {
        for (DroneSnapshot drone : currentDronesById.values()) {
            metricsCollector.setDroneMetric(drone.id(), "currentFuelLevel", drone.fuelLevel());
            metricsCollector.setDroneMetric(drone.id(), "currentAgentTankLevel", drone.agentTankLevel());
            metricsCollector.setDroneMetric(drone.id(), "currentSpeed", drone.speed());
            metricsCollector.setDroneMetric(drone.id(), "currentStatusCode", drone.status().ordinal());
            metricsCollector.setDroneMetric(drone.id(), "isArrived", drone.isArrived() ? 1 : 0);
            metricsCollector.setDroneMetric(drone.id(), "isExtinguishing", (drone.status() == DroneEnums.DroneStatus.DROPPING_AGENT) ? 1 : 0);
            metricsCollector.setDroneMetric(drone.id(), "motionBlocked", drone.motionBlocked() ? 1 : 0);
            metricsCollector.setDroneMetric(drone.id(), "faultTypeCode", drone.detectedFaultType().code());
        }
    }

    private void updateCurrentIncidentMetrics(Map<Integer, FireIncidentSnapshot> currentFiresById) {
        for (FireIncidentSnapshot fire : currentFiresById.values()) {
            metricsCollector.setIncidentMetric(fire.incidentId(), "currentStatusCode", fire.status().ordinal());
        }
    }

    private void updatePerformanceMetrics(Map<Integer, DroneSnapshot> currentDronesById, long currentSimMs) {
        if (currentSimMs > 0L) {
            metricsCollector.setSystemMetric("totalSimulationTimeMs", currentSimMs);
        }

        for (DroneSnapshot currentDrone : currentDronesById.values()) {
            int droneId = currentDrone.id();

            // keep commonly requested performance metrics directly queryable
            metricsCollector.setDroneMetric(
                    droneId,
                    "completedMissionCount",
                    getDroneMetricLong(droneId, "completedMissionCount")
            );
            metricsCollector.setDroneMetric(
                    droneId,
                    "faultCount",
                    getDroneMetricLong(droneId, "faults")
            );
        }
    }

    private boolean isFlightStatus(DroneEnums.DroneStatus status) {
        return status == DroneEnums.DroneStatus.EN_ROUTE
                || status == DroneEnums.DroneStatus.DROPPING_AGENT
                || status == DroneEnums.DroneStatus.BACK_TO_BASE;
    }

    private long getDroneMetricLong(int droneId, String metricName) {
        Number value = metricsCollector.getDroneMetric(droneId, metricName);
        return value == null ? 0L : value.longValue();
    }

    private void updateMissionTransitionMetrics(Map<Integer, MissionStageSnapshot> currentMissionsById) {
        for (MissionStageSnapshot currentMission : currentMissionsById.values()) {
            MissionStageSnapshot previousMission = previousMissionsById.get(currentMission.stageId());

            metricsCollector.setIncidentMetric(
                    currentMission.fireIncidentId(),
                    "currentMissionStateCode",
                    currentMission.missionState().code()
            );
            metricsCollector.setIncidentMetric(
                    currentMission.fireIncidentId(),
                    "plannedDropAmount",
                    currentMission.plannedDropAmount()
            );
            metricsCollector.setDroneMetric(
                    currentMission.droneId(),
                    "currentMissionStageId",
                    currentMission.stageId()
            );

            if (isDispatchTransition(previousMission, currentMission)) {
                metricsCollector.incrementIncidentMetric(currentMission.fireIncidentId(), "dispatches");
            }
        }
    }

    private boolean isDispatchTransition(MissionStageSnapshot previousMission, MissionStageSnapshot currentMission) {
        if (currentMission == null) {
            return false;
        }

        MissionState currentState = currentMission.missionState();
        if (previousMission == null) {
            return currentState == MissionState.DRONE_ASSIGNED || currentState == MissionState.ONGOING;
        }

        MissionState previousState = previousMission.missionState();
        return previousState != MissionState.DRONE_ASSIGNED && currentState == MissionState.DRONE_ASSIGNED;
    }

    private void updateFireTransitionMetrics(Map<Integer, FireIncidentSnapshot> currentFiresById, long currentSimMs) {

        for (FireIncidentSnapshot currentFire : currentFiresById.values()) {
            FireIncidentSnapshot previousFire = previousFiresById.get(currentFire.incidentId());
            int incidentId = currentFire.incidentId();

            // Keep incident fields current here (single ownership, no duplication)
            metricsCollector.setIncidentMetric(incidentId, "zoneId", currentFire.zoneId());
            metricsCollector.setIncidentMetric(incidentId, "statusCode", currentFire.status().ordinal());
            metricsCollector.setIncidentMetric(incidentId, "severityAgentNeeded", currentFire.severity().agentNeeded());
            metricsCollector.setIncidentMetric(incidentId, "eventTypeCode", currentFire.eventType().ordinal());
            metricsCollector.setIncidentMetric(incidentId, "eventTimeMs", currentFire.time());

            if (isNewIncident(previousFire, currentFire)) {
                metricsCollector.setIncidentMetric(incidentId, "snapshotDetectionTimeMs", currentFire.time());
                metricsCollector.setIncidentMetric(incidentId, "detectionSimMs", currentSimMs);
                metricsCollector.incrementIncidentMetric(incidentId, "detectionCount");
            }

            // Incident enters extinguishing
            if (enteredFireStatus(previousFire, currentFire, FireIncidentStatus.EXTINGUISHING)) {
                metricsCollector.incrementIncidentMetric(incidentId, "dropStarts");
            }

            if (enteredFireStatus(previousFire, currentFire, FireIncidentStatus.EXTINGUISHED)) {
                metricsCollector.incrementIncidentMetric(incidentId, "extinguishCount");
                Number detectionSimMs = metricsCollector.getIncidentMetric(incidentId, "detectionSimMs");
                if (detectionSimMs != null) {
                    long duration = Math.max(0L, currentSimMs - detectionSimMs.longValue());
                    metricsCollector.setIncidentMetric(incidentId, "durationMs", duration);
                }
            }
        }

        updateAverageIncidentDuration();
    }

    private boolean isNewIncident(
            FireIncidentSnapshot previousFire,
            FireIncidentSnapshot currentFire
    ) {
        return previousFire == null && currentFire != null;
    }

    private void updateAverageIncidentDuration() {
        final long[] totalDurationMs = {0L};
        final int[] completedIncidentCount = {0};

        metricsCollector.visitIncidentMetrics((incidentId, incidentMetrics) -> {
            Number duration = incidentMetrics.get("durationMs");
            if (duration != null) {
                totalDurationMs[0] += duration.longValue();
                completedIncidentCount[0]++;
            }
        });

        long averageDurationMs = completedIncidentCount[0] == 0 ? 0L : totalDurationMs[0] / completedIncidentCount[0];

        metricsCollector.setSystemMetric("completedIncidentCount", completedIncidentCount[0]);
        metricsCollector.setSystemMetric("averageIncidentDurationMs", averageDurationMs);
        metricsCollector.setSystemMetric("averageIncidentExtinguishTimeMs", averageDurationMs);
    }

    private boolean enteredFireStatus(
            FireIncidentSnapshot previousFire,
            FireIncidentSnapshot currentFire,
            FireIncidentStatus targetStatus
    ) {
        if (currentFire == null || currentFire.status() != targetStatus) {
            return false;
        }
        return previousFire == null || previousFire.status() != targetStatus;
    }

    private void updateDroneTransitionMetrics(Map<Integer, DroneSnapshot> currentDronesById, long currentSimMs) {
        for (DroneSnapshot currentDrone : currentDronesById.values()) {
            DroneSnapshot previousDrone = previousDronesById.get(currentDrone.id());

            DroneEnums.DroneStatus previousStatus = previousDrone != null ? previousDrone.status() : null;
            DroneEnums.DroneStatus currentStatus = currentDrone.status();

            int droneId = currentDrone.id();
            Number lastSimMsVal = metricsCollector.getDroneMetric(droneId, "lastStateSimMs");
            if (lastSimMsVal != null && previousStatus != null) {
                long lastSimMs = lastSimMsVal.longValue();
                long deltaMs = Math.max(0L, currentSimMs - lastSimMs);
                if (deltaMs > 0L) {
                    if (isFlightStatus(previousStatus)) {
                        long prev = getDroneMetricLong(droneId, "flightTimeMs");
                        metricsCollector.setDroneMetric(droneId, "flightTimeMs", prev + deltaMs);
                    } else if (previousStatus == DroneEnums.DroneStatus.IDLE
                            || previousStatus == DroneEnums.DroneStatus.DOCKED) {
                        long prev = getDroneMetricLong(droneId, "idleTimeMs");
                        metricsCollector.setDroneMetric(droneId, "idleTimeMs", prev + deltaMs);
                    }
                }
            }
            metricsCollector.setDroneMetric(droneId, "lastStateSimMs", currentSimMs);

            // ANY -> EN_ROUTE = dispatch, a mission can be assigned
            if (enteredStatusFromOther(previousStatus, currentStatus, DroneEnums.DroneStatus.EN_ROUTE)) {
                metricsCollector.incrementSystemMetric("totalDispatches");
                metricsCollector.incrementDroneMetric(currentDrone.id(), "dispatches");
                metricsCollector.setDroneMetric(currentDrone.id(), "lastDispatchTransition", 1);
            }

            // EN_ROUTE -> DROPPING_AGENT = arrival / drop start
            if (transitioned(previousStatus, currentStatus,
                    DroneEnums.DroneStatus.EN_ROUTE,
                    DroneEnums.DroneStatus.DROPPING_AGENT)) {
                metricsCollector.incrementSystemMetric("totalDrops");
                metricsCollector.incrementDroneMetric(currentDrone.id(), "dropStarts");
                metricsCollector.incrementDroneMetric(currentDrone.id(), "arrivals");
                metricsCollector.setDroneMetric(currentDrone.id(), "lastArrivalTransition", 1);
            }

            // DROPPING_AGENT -> anything else = drop end / completed service
            if (exitedStatus(previousStatus, currentStatus, DroneEnums.DroneStatus.DROPPING_AGENT)) {
                metricsCollector.incrementDroneMetric(currentDrone.id(), "dropEnds");
                metricsCollector.incrementDroneMetric(currentDrone.id(), "completedMissionCount");
                metricsCollector.incrementSystemMetric("totalCompletedMissions");
                metricsCollector.setDroneMetric(currentDrone.id(), "lastDropEndTransition", 1);
            }

            // anything -> BACK_TO_BASE = return trip started
            if (enteredStatusFromOther(previousStatus, currentStatus, DroneEnums.DroneStatus.BACK_TO_BASE)) {
                metricsCollector.incrementSystemMetric("totalReturnTrips");
                metricsCollector.incrementDroneMetric(currentDrone.id(), "returnTripsStarted");
                metricsCollector.setDroneMetric(currentDrone.id(), "lastReturnStartTransition", 1);
            }

            // anything -> IDLE = available again
            if (enteredStatusFromOther(previousStatus, currentStatus, DroneEnums.DroneStatus.IDLE) || enteredStatusFromOther(previousStatus, currentStatus, DroneEnums.DroneStatus.DOCKED)) {
                metricsCollector.incrementDroneMetric(currentDrone.id(), "returnsToAvailable");
                metricsCollector.setDroneMetric(currentDrone.id(), "lastAvailableTransition", 1);
            }

            // anything -> FAULT_DETECTED = fault occurrence
            if (enteredStatusFromOther(previousStatus, currentStatus, DroneEnums.DroneStatus.FAULT_DETECTED)) {
                metricsCollector.incrementSystemMetric("totalFaults");
                metricsCollector.incrementDroneMetric(currentDrone.id(), "faults");
                metricsCollector.setDroneMetric(currentDrone.id(), "lastFaultTransition", 1);
            }


            metricsCollector.setDroneMetric(currentDrone.id(), "currentStatusCode", currentStatus.ordinal());


            if (previousStatus != null) {
                metricsCollector.setDroneMetric(currentDrone.id(), "previousStatusCode", previousStatus.ordinal());
            }
        }
    }

    private boolean transitioned(
            DroneEnums.DroneStatus previousStatus,
            DroneEnums.DroneStatus currentStatus,
            DroneEnums.DroneStatus expectedPrevious,
            DroneEnums.DroneStatus expectedCurrent
    ) {
        return previousStatus == expectedPrevious && currentStatus == expectedCurrent;
    }

    private boolean exitedStatus(
            DroneEnums.DroneStatus previousStatus,
            DroneEnums.DroneStatus currentStatus,
            DroneEnums.DroneStatus exitedStatus
    ) {
        return previousStatus == exitedStatus && currentStatus != exitedStatus;
    }

    private boolean enteredStatusFromOther(
            DroneEnums.DroneStatus previousStatus,
            DroneEnums.DroneStatus currentStatus,
            DroneEnums.DroneStatus enteredStatus
    ) {
        return previousStatus != null
                && previousStatus != enteredStatus
                && currentStatus == enteredStatus;
    }

    public void onInvalidate(Runnable r) {
        this.invalidate = r != null ? r : () -> {};
        this.invalidate.run(); // paint once immediately
    }

    //===========================================================================
    //Simulation TImer
    //===========================================================================

    public long getSimElapsedMs() {
        return accumulatedSimMs.get();
    }

    private void resetSimulationClock() {
        lastRealClockMs.set(System.currentTimeMillis());
        accumulatedSimMs.set(0L);
    }

    private long advanceSimElapsedMs() {
        long currentRealClock = System.currentTimeMillis();
        long previousRealClock = lastRealClockMs.getAndSet(currentRealClock);

        if (previousRealClock == 0L) {
            return accumulatedSimMs.get();
        }

        long deltaRealClock = Math.max(0L, currentRealClock - previousRealClock);
        if (deltaRealClock == 0L) {
            return accumulatedSimMs.get();
        }

        long advanceSimMs = (long) (deltaRealClock * Constants.SIM_SPEED_MULTIPLIER);
        if (advanceSimMs <= 0L) {
            return accumulatedSimMs.get();
        }

        return accumulatedSimMs.addAndGet(advanceSimMs);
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
