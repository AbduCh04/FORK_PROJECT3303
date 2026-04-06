package com.fireFightingDroneSwarm.frontend.gui.viewmodel;

import com.fireFightingDroneSwarm.frontend.service.MetricsCollector;
import com.fireFightingDroneSwarm.inf.drone.DroneFaultType;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.enums.FireEventType;
import com.fireFightingDroneSwarm.inf.enums.FireIncidentStatus;
import com.fireFightingDroneSwarm.inf.enums.FireSeverity;
import com.fireFightingDroneSwarm.inf.enums.MissionState;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import org.junit.jupiter.api.Test;

import java.awt.geom.Point2D;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class MainViewModelMetricsTest {

    @Test
    void normalScenario_tracksDispatchDropCompletionReturnAndIncidentLifecycle() throws Exception {
        MainViewModel vm = new MainViewModel();
        MetricsCollector metrics = vm.getMetricsCollector();

        int droneId = 1;
        int incidentId = 101;
        int stageId = 9001;

        setField(vm, "lastMetricsUpdateTimeMs", 0L);

        DroneSnapshot idleDrone = drone(
                droneId,
                DroneEnums.DroneStatus.IDLE,
                false,
                false,
                DroneFaultType.UNKNOWN
        );

        FireIncidentSnapshot reportedFire = fire(
                incidentId,
                FireIncidentStatus.REPORTED
        );

        invokeMetricsUpdateAtSimTime(
                vm,
                List.of(idleDrone),
                List.of(reportedFire),
                List.of(),
                1000L
        );

        assertEquals(1, metrics.getSystemMetric("activeDroneCount").intValue());
        assertEquals(1, metrics.getSystemMetric("activeFireCount").intValue());
        assertEquals(0, metrics.getSystemMetric("activeMissionCount").intValue());
        assertEquals(1, metrics.getIncidentMetric(incidentId, "detectionCount").intValue());

        setPreviousState(vm, List.of(idleDrone), List.of(reportedFire), List.of());

        DroneSnapshot enRouteDrone = drone(
                droneId,
                DroneEnums.DroneStatus.EN_ROUTE,
                false,
                false,
                DroneFaultType.UNKNOWN
        );

        MissionStageSnapshot assignedMission = mission(
                stageId,
                incidentId,
                droneId,
                MissionState.DRONE_ASSIGNED
        );

        invokeMetricsUpdateAtSimTime(
                vm,
                List.of(enRouteDrone),
                List.of(reportedFire),
                List.of(assignedMission),
                1050L
        );

        assertEquals(1, metrics.getSystemMetric("totalDispatches").intValue());
        assertEquals(1, metrics.getDroneMetric(droneId, "dispatches").intValue());
        assertEquals(1, metrics.getIncidentMetric(incidentId, "dispatches").intValue());

        setPreviousState(vm, List.of(enRouteDrone), List.of(reportedFire), List.of(assignedMission));

        DroneSnapshot droppingDrone = drone(
                droneId,
                DroneEnums.DroneStatus.DROPPING_AGENT,
                true,
                true,
                DroneFaultType.UNKNOWN
        );

        FireIncidentSnapshot extinguishingFire = fire(
                incidentId,
                FireIncidentStatus.EXTINGUISHING
        );

        MissionStageSnapshot ongoingMission = mission(
                stageId,
                incidentId,
                droneId,
                MissionState.ONGOING
        );

        invokeMetricsUpdateAtSimTime(
                vm,
                List.of(droppingDrone),
                List.of(extinguishingFire),
                List.of(ongoingMission),
                1100L
        );

        assertEquals(1, metrics.getSystemMetric("totalDrops").intValue());
        assertEquals(1, metrics.getDroneMetric(droneId, "dropStarts").intValue());
        assertEquals(1, metrics.getDroneMetric(droneId, "arrivals").intValue());
        assertEquals(1, metrics.getIncidentMetric(incidentId, "dropStarts").intValue());

        setPreviousState(vm, List.of(droppingDrone), List.of(extinguishingFire), List.of(ongoingMission));

        DroneSnapshot returningDrone = drone(
                droneId,
                DroneEnums.DroneStatus.BACK_TO_BASE,
                false,
                false,
                DroneFaultType.UNKNOWN
        );

        FireIncidentSnapshot extinguishedFire = fire(
                incidentId,
                FireIncidentStatus.EXTINGUISHED
        );

        invokeMetricsUpdateAtSimTime(
                vm,
                List.of(returningDrone),
                List.of(extinguishedFire),
                List.of(),
                1200L
        );

        assertEquals(1, metrics.getSystemMetric("totalCompletedMissions").intValue());
        assertEquals(1, metrics.getDroneMetric(droneId, "completedMissionCount").intValue());
        assertEquals(1, metrics.getSystemMetric("totalReturnTrips").intValue());
        assertEquals(1, metrics.getDroneMetric(droneId, "returnTripsStarted").intValue());
        assertEquals(1, metrics.getIncidentMetric(incidentId, "extinguishCount").intValue());

        setPreviousState(vm, List.of(returningDrone), List.of(extinguishedFire), List.of());

        DroneSnapshot backIdleDrone = drone(
                droneId,
                DroneEnums.DroneStatus.IDLE,
                false,
                false,
                DroneFaultType.UNKNOWN
        );

        invokeMetricsUpdateAtSimTime(
                vm,
                List.of(backIdleDrone),
                List.of(extinguishedFire),
                List.of(),
                1250L
        );

        assertEquals(1, metrics.getDroneMetric(droneId, "returnsToAvailable").intValue());
        assertEquals(0, metrics.getSystemMetric("activeFireCount").intValue());
    }


    @Test
    void durationMs_isComputedFromSimTimeOnExtinguish() throws Exception {
        MainViewModel vm = new MainViewModel();
        MetricsCollector metrics = vm.getMetricsCollector();

        int incidentId = 200;
        FireIncidentSnapshot reportedFire = fire(incidentId, FireIncidentStatus.REPORTED);

        // Detection at sim time 1000ms
        invokeMetricsUpdateAtSimTime(vm, List.of(), List.of(reportedFire), List.of(), 1000L);

        setPreviousState(vm, List.of(), List.of(reportedFire), List.of());

        // Fire extinguished at sim time 6000ms — duration should be 5000ms
        FireIncidentSnapshot extinguishedFire = fire(incidentId, FireIncidentStatus.EXTINGUISHED);
        invokeMetricsUpdateAtSimTime(vm, List.of(), List.of(extinguishedFire), List.of(), 6000L);

        Number durationMs = metrics.getIncidentMetric(incidentId, "durationMs");
        assertNotNull(durationMs, "durationMs should be set after fire is extinguished");
        assertEquals(5000L, durationMs.longValue(), "durationMs = extinguishSimMs - detectionSimMs");

        Number avgDuration = metrics.getSystemMetric("averageIncidentDurationMs");
        assertNotNull(avgDuration, "averageIncidentDurationMs should be non-zero");
        assertEquals(5000L, avgDuration.longValue(), "averageIncidentDurationMs should equal durationMs when one incident");
    }

    @Test
    void flightTimeMs_and_idleTimeMs_accumulateFromSimTimeDeltas() throws Exception {
        MainViewModel vm = new MainViewModel();
        MetricsCollector metrics = vm.getMetricsCollector();

        int droneId = 5;

        // Drone starts IDLE at sim time 0
        DroneSnapshot idleDrone = drone(droneId, DroneEnums.DroneStatus.IDLE, false, false, DroneFaultType.UNKNOWN);
        invokeMetricsUpdateAtSimTime(vm, List.of(idleDrone), List.of(), List.of(), 0L);
        setPreviousState(vm, List.of(idleDrone), List.of(), List.of());

        // Drone is still IDLE at sim time 500ms — should accumulate 500ms of idle time
        invokeMetricsUpdateAtSimTime(vm, List.of(idleDrone), List.of(), List.of(), 500L);
        setPreviousState(vm, List.of(idleDrone), List.of(), List.of());

        // Drone transitions to EN_ROUTE at sim time 1000ms — 500ms more idle, then flight starts
        DroneSnapshot enRouteDrone = drone(droneId, DroneEnums.DroneStatus.EN_ROUTE, false, false, DroneFaultType.UNKNOWN);
        invokeMetricsUpdateAtSimTime(vm, List.of(enRouteDrone), List.of(), List.of(), 1000L);
        setPreviousState(vm, List.of(enRouteDrone), List.of(), List.of());

        // Drone still EN_ROUTE at sim time 2000ms — 1000ms flight
        invokeMetricsUpdateAtSimTime(vm, List.of(enRouteDrone), List.of(), List.of(), 2000L);

        Number idleMs = metrics.getDroneMetric(droneId, "idleTimeMs");
        Number flightMs = metrics.getDroneMetric(droneId, "flightTimeMs");

        assertNotNull(idleMs, "idleTimeMs should be set");
        assertNotNull(flightMs, "flightTimeMs should be set");
        assertEquals(1000L, idleMs.longValue(), "idleTimeMs = 500 + 500 ms of IDLE state");
        assertEquals(1000L, flightMs.longValue(), "flightTimeMs = 1000 ms of EN_ROUTE state");
    }

    @Test
    void faultScenario_tracksSystemAndPerDroneFaultCounts() throws Exception {
        MainViewModel vm = new MainViewModel();
        MetricsCollector metrics = vm.getMetricsCollector();

        int droneId = 2;

        DroneSnapshot healthyDrone = drone(
                droneId,
                DroneEnums.DroneStatus.EN_ROUTE,
                false,
                false,
                DroneFaultType.UNKNOWN
        );

        invokeMetricsUpdateAtSimTime(vm, List.of(healthyDrone), List.of(), List.of(), 200L);

        setPreviousState(vm, List.of(healthyDrone), List.of(), List.of());

        DroneSnapshot faultedDrone = drone(
                droneId,
                DroneEnums.DroneStatus.FAULT_DETECTED,
                false,
                false,
                DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED
        );

        invokeMetricsUpdateAtSimTime(vm, List.of(faultedDrone), List.of(), List.of(), 350L);

        assertEquals(1, metrics.getSystemMetric("totalFaults").intValue());
        assertEquals(1, metrics.getSystemMetric("currentFaultedDroneCount").intValue());
        assertEquals(1, metrics.getDroneMetric(droneId, "faults").intValue());
        assertEquals(
                DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED.code(),
                metrics.getDroneMetric(droneId, "faultTypeCode").intValue()
        );
    }

    private static DroneSnapshot drone(
            int id,
            DroneEnums.DroneStatus status,
            boolean arrived,
            boolean extinguishing,
            DroneFaultType faultType
    ) {
        return new DroneSnapshot(
                id,
                15.0f,
                10.0f,
                90.0f,
                DroneEnums.NozzleState.CLOSED,
                status,
                arrived,
                new Point2D.Float(100.0f, 100.0f),
                extinguishing,
                false,
                faultType
        );
    }

    private static FireIncidentSnapshot fire(int incidentId, FireIncidentStatus status) {
        return new FireIncidentSnapshot(
                incidentId,
                0L,
                3,
                new Point2D.Float(250.0f, 300.0f),
                FireEventType.FIRE_DETECTED,
                FireSeverity.HIGH,
                status
        );
    }

    private static MissionStageSnapshot mission(
            int stageId,
            int incidentId,
            int droneId,
            MissionState state
    ) {
        return new MissionStageSnapshot(
                stageId,
                incidentId,
                droneId,
                state,
                new Point2D.Float(250.0f, 300.0f),
                30.0f,
                0L
        );
    }

    private static void invokeMetricsUpdate(
            MainViewModel vm,
            List<DroneSnapshot> drones,
            List<FireIncidentSnapshot> fires,
            List<MissionStageSnapshot> missions
    ) throws Exception {
        Method method = MainViewModel.class.getDeclaredMethod(
                "updateMetricsFromSnapshots",
                Map.class,
                Map.class,
                Map.class
        );
        method.setAccessible(true);
        method.invoke(
                vm,
                indexDrones(drones),
                indexFires(fires),
                indexMissions(missions)
        );
    }

    private static void invokeMetricsUpdateAtSimTime(
            MainViewModel vm,
            List<DroneSnapshot> drones,
            List<FireIncidentSnapshot> fires,
            List<MissionStageSnapshot> missions,
            long simElapsedMs
    ) throws Exception {
        setSimElapsedMs(vm, simElapsedMs);
        invokeMetricsUpdate(vm, drones, fires, missions);
    }

    private static void setPreviousState(
            MainViewModel vm,
            List<DroneSnapshot> drones,
            List<FireIncidentSnapshot> fires,
            List<MissionStageSnapshot> missions
    ) throws Exception {
        setField(vm, "previousDronesById", indexDrones(drones));
        setField(vm, "previousFiresById", indexFires(fires));
        setField(vm, "previousMissionsById", indexMissions(missions));
    }

    private static Map<Integer, DroneSnapshot> indexDrones(List<DroneSnapshot> drones) {
        Map<Integer, DroneSnapshot> byId = new HashMap<>();
        for (DroneSnapshot drone : drones) {
            byId.put(drone.id(), drone);
        }
        return Map.copyOf(byId);
    }

    private static Map<Integer, FireIncidentSnapshot> indexFires(List<FireIncidentSnapshot> fires) {
        Map<Integer, FireIncidentSnapshot> byId = new HashMap<>();
        for (FireIncidentSnapshot fire : fires) {
            byId.put(fire.incidentId(), fire);
        }
        return Map.copyOf(byId);
    }

    private static Map<Integer, MissionStageSnapshot> indexMissions(List<MissionStageSnapshot> missions) {
        Map<Integer, MissionStageSnapshot> byId = new HashMap<>();
        for (MissionStageSnapshot mission : missions) {
            byId.put(mission.stageId(), mission);
        }
        return Map.copyOf(byId);
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = MainViewModel.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void setSimElapsedMs(MainViewModel vm, long simElapsedMs) throws Exception {
        Field field = MainViewModel.class.getDeclaredField("accumulatedSimMs");
        field.setAccessible(true);
        AtomicLong accumulated = (AtomicLong) field.get(vm);
        accumulated.set(simElapsedMs);
    }
}