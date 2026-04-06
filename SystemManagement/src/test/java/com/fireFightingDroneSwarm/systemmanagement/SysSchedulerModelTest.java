package com.fireFightingDroneSwarm.systemmanagement;

import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.*;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import com.fireFightingDroneSwarm.inf.fire.Mission;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;

import java.awt.geom.Point2D;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SysSchedulerModelTest {

    @Test
    void formatAssignmentLog_includesDroneIncidentZoneAndSeverity() {
        DroneSnapshot drone = new DroneSnapshot(
                3,
                40.0f,
                10.0f,
                90.0f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(10.0f, 12.0f),
                false
        );

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                17,
                0L,
                4,
                new Point2D.Float(20.0f, 25.0f),
                FireEventType.FIRE_DETECTED,
                FireSeverity.HIGH,
                FireIncidentStatus.REPORTED
        );

        String log = SysSchedulerModel.formatAssignmentLog(drone, fire);

        assertEquals(
                "[SysSchedulerModel] Assigned Drone 3 -> Incident 17 (Zone 4, Severity HIGH)",
                log
        );
    }

    @Test
    void formatCompletionLog_isConciseAndConsistent() {
        String log = SysSchedulerModel.formatCompletionLog(2, 11);

        assertEquals(
                "[SysSchedulerModel] Drone 2 completed Incident 11",
                log
        );
    }

    @Test
    void formatServiceCountsLog_sortsDroneIdsForStableOutput() {
        Map<Integer, Integer> counts = new LinkedHashMap<>();
        counts.put(7, 1);
        counts.put(2, 3);
        counts.put(5, 2);

        String log = SysSchedulerModel.formatServiceCountsLog(counts);

        assertEquals(
                "[SysSchedulerModel] Service counts: Drone2=3, Drone5=2, Drone7=1",
                log
        );
    }

    @Test
    void formatServiceCountsLog_handlesEmptyCounts() {
        String log = SysSchedulerModel.formatServiceCountsLog(Map.of());

        assertEquals(
                "[SysSchedulerModel] Service counts: none",
                log
        );
    }

    @Test
    void formatInterceptLog_matchesRequiredIteration3Wording() {
        String log = SysSchedulerModel.formatInterceptLog(6, 2, 4);

        assertEquals(
                "[SysSchedulerModel] Intercept triggered: rerouting Drone 6 from Zone 2 to Zone 4",
                log
        );
    }

    /**
     * // ---------------------------------------------------------------------
     * //  tests for updated scheduler algorithm
     * //  algorithm tests added
     * //load balancing: chooses the drone with fewer completed missions when distances are near-equal
     * //intercept rule: reroutes a drone already en route when a same-severity fire appears on the path
     * //no intercept on severity mismatch
     * //no duplicate assignment: already-assigned incident is not reassigned every broadcast tick
     * // ---------------------------------------------------------------------
     **/
    @Test
    void schedulerAssignsMission_whenFireAndDroneAvailable() {

        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                1,
                0L,
                1,
                new Point2D.Float(100, 100),
                FireEventType.FIRE_DETECTED,
                FireSeverity.MODERATE,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot drone = new DroneSnapshot(
                10,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(0, 0),
                false
        );

        model.assignNewMissions(
                List.of(fire),
                List.of(drone)
        );
        model.activateReadyPlannedStages();

        assertEquals(1, model.getActiveMissionsByDroneId().size());
        assertTrue(model.getActiveMissionsByDroneId().containsKey(drone.id()));

        // droneId -> incidentId
        assertEquals(
                fire.incidentId(),
                model.getIncidentIdByDroneId().get(drone.id())
        );
    }

    @Test
    void schedulerAssignsMission_whenDroneIsReturningAndFuelFeasible() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                50,
                0L,
                1,
                new Point2D.Float(100, 0),
                FireEventType.FIRE_DETECTED,
                FireSeverity.LOW,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot returningDrone = new DroneSnapshot(
                10,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.BACK_TO_BASE,
                false,
                new Point2D.Float(20, 0),
                false
        );

        model.assignNewMissions(List.of(fire), List.of(returningDrone));
        model.activateReadyPlannedStages();

        assertTrue(model.getActiveMissionsByDroneId().containsKey(returningDrone.id()));
    }

    @Test
    void schedulerRejectsMission_whenDroneFuelBelowRequiredFormula() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                51,
                0L,
                1,
                new Point2D.Float(100, 0),
                FireEventType.FIRE_DETECTED,
                FireSeverity.LOW,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot lowFuelDrone = new DroneSnapshot(
                11,
                50f,
                10f,
                15f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(0, 0),
                false
        );

        model.assignNewMissions(List.of(fire), List.of(lowFuelDrone));
        model.activateReadyPlannedStages();

        assertFalse(model.getActiveMissionsByDroneId().containsKey(lowFuelDrone.id()));
    }

    @Test
    void schedulerDoesNotDuplicateAssignment_forSameIncident() {

        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                2,
                0L,
                1,
                new Point2D.Float(50, 50),
                FireEventType.FIRE_DETECTED,
                FireSeverity.LOW,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot drone = new DroneSnapshot(
                1,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(0, 0),
                false
        );

        model.assignNewMissions(List.of(fire), List.of(drone));
        model.assignNewMissions(List.of(fire), List.of(drone));
        model.activateReadyPlannedStages();

        assertEquals(
                1,
                model.getActiveMissionsByDroneId().size(),
                "Scheduler should not reassign same incident every tick"
        );
    }
/*
    @Test
    void activateReadyPlannedStages_usesSimulationElapsedTime() {
        SysSchedulerModel model = new SysSchedulerModel();

        int incidentId = 200;
        int droneId = 77;
        int stageId = 900;

        Mission mission = new Mission(incidentId, incidentId, MissionState.ONGOING);
        mission.enqueueStage(new MissionStageSnapshot(
                stageId,
                incidentId,
                droneId,
                MissionState.DRONE_ASSIGNED,
                new Point2D.Float(0, 0),
                5f,
                1L
        ));

        model.getSuperMissionsByIncident().put(incidentId, mission);

        model.activateReadyPlannedStages();
        assertFalse(model.getActiveMissionsByDroneId().containsKey(droneId));

        long deadline = System.currentTimeMillis() + 500;
        while (!model.getActiveMissionsByDroneId().containsKey(droneId)
                && System.currentTimeMillis() < deadline) {
            model.writeState(new PacketWriter());
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail("Interrupted while waiting for simulated dispatch window");
            }
        }

        assertTrue(
                model.getActiveMissionsByDroneId().containsKey(droneId),
                "Planned stages should activate once simulation elapsed time reaches the dispatch threshold"
        );
    }
*/
    @Test
    void schedulerFillsStaffingDeficit_whenIncidentIsPartiallyStaffed() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                22,
                0L,
                1,
                new Point2D.Float(100, 100),
                FireEventType.FIRE_DETECTED,
                FireSeverity.HIGH,
                FireIncidentStatus.REPORTED
        );

        MissionStageSnapshot stage1 = new MissionStageSnapshot(
                1001, fire.incidentId(), 1, MissionState.DRONE_ASSIGNED, fire.location(), 20f, 0L
        );
        MissionStageSnapshot stage2 = new MissionStageSnapshot(
                1002, fire.incidentId(), 2, MissionState.DRONE_ASSIGNED, fire.location(), 20f, 0L
        );
        model.getActiveMissionsByDroneId().put(1, stage1);
        model.getActiveMissionsByDroneId().put(2, stage2);
        model.getIncidentIdByDroneId().put(1, fire.incidentId());
        model.getIncidentIdByDroneId().put(2, fire.incidentId());

        DroneSnapshot drone1 = new DroneSnapshot(
                1, 50f, 10f, 90f, DroneEnums.NozzleState.CLOSED, DroneEnums.DroneStatus.EN_ROUTE,
                false, new Point2D.Float(10, 0), false
        );
        DroneSnapshot drone2 = new DroneSnapshot(
                2, 50f, 10f, 90f, DroneEnums.NozzleState.CLOSED, DroneEnums.DroneStatus.EN_ROUTE,
                false, new Point2D.Float(12, 0), false
        );
        DroneSnapshot backup = new DroneSnapshot(
                3, 50f, 10f, 90f, DroneEnums.NozzleState.CLOSED, DroneEnums.DroneStatus.IDLE,
                false, new Point2D.Float(0, 0), false
        );

        model.assignNewMissions(List.of(fire), List.of(drone1, drone2, backup));

        assertEquals(fire.incidentId(), model.getIncidentIdByDroneId().get(3));
    }

    @Test
    void schedulerSplitsPlannedDropAcrossRequiredDrones_bySeverity() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot highFire = new FireIncidentSnapshot(
                23,
                0L,
                1,
                new Point2D.Float(100, 100),
                FireEventType.FIRE_DETECTED,
                FireSeverity.HIGH,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot d1 = new DroneSnapshot(
                1, 50f, 10f, 90f, DroneEnums.NozzleState.CLOSED, DroneEnums.DroneStatus.IDLE,
                false, new Point2D.Float(0, 0), false
        );
        DroneSnapshot d2 = new DroneSnapshot(
                2, 50f, 10f, 90f, DroneEnums.NozzleState.CLOSED, DroneEnums.DroneStatus.IDLE,
                false, new Point2D.Float(10, 0), false
        );
        DroneSnapshot d3 = new DroneSnapshot(
                3, 50f, 10f, 90f, DroneEnums.NozzleState.CLOSED, DroneEnums.DroneStatus.IDLE,
                false, new Point2D.Float(20, 0), false
        );

        model.assignNewMissions(List.of(highFire), List.of(d1, d2, d3));
        model.activateReadyPlannedStages();

        MissionStageSnapshot firstDispatched = model.getActiveMissionsByDroneId().values().iterator().next();
        assertEquals(10f, firstDispatched.plannedDropAmount(), 0.0001f);
    }

    @Test
    void schedulerPrefersDroneWithLowerCompletedCount_whenDistanceSimilar() {

        SysSchedulerModel model = new SysSchedulerModel();

        model.getCompletedMissionCountByDroneId().put(1, 5);
        model.getCompletedMissionCountByDroneId().put(2, 1);

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                3,
                0L,
                2,
                new Point2D.Float(100, 100),
                FireEventType.FIRE_DETECTED,
                FireSeverity.MODERATE,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot drone1 = new DroneSnapshot(
                1,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(0, 0),
                false
        );

        DroneSnapshot drone2 = new DroneSnapshot(
                2,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(10, 10),
                false
        );

        DroneSnapshot chosen =
                model.chooseBestAvailableDrone(fire, List.of(drone1, drone2));

        assertEquals(
                2,
                chosen.id(),
                "Drone with lower completed mission count should be preferred"
        );
    }

    @Test
    void schedulerDoesNotAssignMission_whenNoAvailableDrone() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                10,
                0L,
                2,
                new Point2D.Float(100, 100),
                FireEventType.FIRE_DETECTED,
                FireSeverity.HIGH,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot busyDrone = new DroneSnapshot(
                1,
                60f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.EN_ROUTE,
                false,
                new Point2D.Float(0, 0),
                false
        );

        model.assignNewMissions(List.of(fire), List.of(busyDrone));

        assertTrue(model.getActiveMissionsByDroneId().isEmpty());
        assertTrue(model.getIncidentIdByDroneId().isEmpty());
    }

    @Test
    void schedulerDoesNotAssignMission_toFaultedDrone() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                11,
                0L,
                2,
                new Point2D.Float(100, 100),
                FireEventType.FIRE_DETECTED,
                FireSeverity.HIGH,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot faultedDrone = new DroneSnapshot(
                2,
                60f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.FAULT_DETECTED,
                false,
                new Point2D.Float(0, 0),
                false
        );

        model.assignNewMissions(List.of(fire), List.of(faultedDrone));

        assertTrue(model.getActiveMissionsByDroneId().isEmpty());
    }

    @Test
    void schedulerDoesNotAssignMission_whenFireIsNotActive() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot extinguishedFire = new FireIncidentSnapshot(
                12,
                0L,
                3,
                new Point2D.Float(200, 200),
                FireEventType.FIRE_DETECTED,
                FireSeverity.MODERATE,
                FireIncidentStatus.EXTINGUISHED
        );

        DroneSnapshot drone = new DroneSnapshot(
                3,
                60f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(0, 0),
                false
        );

        model.assignNewMissions(List.of(extinguishedFire), List.of(drone));

        assertTrue(model.getActiveMissionsByDroneId().isEmpty());
    }

    @Test
    void chooseBestAvailableDrone_prefersCloserDrone_whenWorkloadEqual() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                13,
                0L,
                1,
                new Point2D.Float(100, 100),
                FireEventType.FIRE_DETECTED,
                FireSeverity.LOW,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot farDrone = new DroneSnapshot(
                1,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(0, 0),
                false
        );

        DroneSnapshot closeDrone = new DroneSnapshot(
                2,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(90, 90),
                false
        );

        DroneSnapshot chosen = model.chooseBestAvailableDrone(fire, List.of(farDrone, closeDrone));

        assertEquals(2, chosen.id());
    }

    @Test
    void chooseBestAvailableDrone_skipsDroneWithTooLittleFuel() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                14,
                0L,
                1,
                new Point2D.Float(100, 100),
                FireEventType.FIRE_DETECTED,
                FireSeverity.MODERATE,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot lowFuelDrone = new DroneSnapshot(
                1,
                50f,
                10f,
                5f,   // below scheduler threshold
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(10, 10),
                false
        );

        DroneSnapshot goodDrone = new DroneSnapshot(
                2,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(20, 20),
                false
        );

        DroneSnapshot chosen = model.chooseBestAvailableDrone(fire, List.of(lowFuelDrone, goodDrone));

        assertEquals(2, chosen.id());
    }

    @Test
    void chooseBestAvailableDrone_skipsDroneWithTooLittleAgent() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                15,
                0L,
                1,
                new Point2D.Float(100, 100),
                FireEventType.FIRE_DETECTED,
                FireSeverity.MODERATE,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot emptyDrone = new DroneSnapshot(
                1,
                0.5f, // below threshold
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(10, 10),
                false
        );

        DroneSnapshot goodDrone = new DroneSnapshot(
                2,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(20, 20),
                false
        );

        DroneSnapshot chosen = model.chooseBestAvailableDrone(fire, List.of(emptyDrone, goodDrone));

        assertEquals(2, chosen.id());
    }

    @Test
    void isOnPath_returnsTrue_whenPointIsNearSegment() {
        boolean result = SysSchedulerModel.isOnPath(
                new Point2D.Float(0, 0),
                new Point2D.Float(100, 0),
                new Point2D.Float(50, 5),
                10.0
        );

        assertTrue(result);
    }

    @Test
    void isOnPath_returnsFalse_whenPointIsFarFromSegment() {
        boolean result = SysSchedulerModel.isOnPath(
                new Point2D.Float(0, 0),
                new Point2D.Float(100, 0),
                new Point2D.Float(50, 50),
                10.0
        );

        assertFalse(result);
    }

    @Test
    void reconcileRemovesMission_whenAssignedDroneFaults() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                16,
                0L,
                1,
                new Point2D.Float(100, 0),
                FireEventType.FIRE_DETECTED,
                FireSeverity.HIGH,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot faultedDrone = new DroneSnapshot(
                4,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.FAULT_DETECTED,
                false,
                new Point2D.Float(10, 0),
                false
        );

        MissionStageSnapshot mission = new MissionStageSnapshot(
                1,
                fire.incidentId(),
                faultedDrone.id(),
                MissionState.DRONE_ASSIGNED,
                fire.location(),
                20f,
                0L
        );

        model.getActiveMissionsByDroneId().put(faultedDrone.id(), mission);
        model.getIncidentIdByDroneId().put(faultedDrone.id(), fire.incidentId());

        model.latestFires = List.of(fire);
        model.latestFiresById = Map.of(fire.incidentId(), fire);

        model.latestDrones = List.of(faultedDrone);
        model.latestDronesById = Map.of(faultedDrone.id(), faultedDrone);

        model.reconcileMissionsWithLatestState();

        assertTrue(model.getActiveMissionsByDroneId().isEmpty());
        assertTrue(model.getIncidentIdByDroneId().isEmpty());
    }

    @Test
    void reconcileArchivesExtinguishedIncident() {
        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot extinguishedFire = new FireIncidentSnapshot(
                17,
                0L,
                5,
                new Point2D.Float(100, 0),
                FireEventType.FIRE_DETECTED,
                FireSeverity.HIGH,
                FireIncidentStatus.EXTINGUISHED
        );

        DroneSnapshot drone = new DroneSnapshot(
                6,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(10, 0),
                false
        );

        MissionStageSnapshot mission = new MissionStageSnapshot(
                1,
                extinguishedFire.incidentId(),
                drone.id(),
                MissionState.ONGOING,
                extinguishedFire.location(),
                20f,
                0L
        );

        model.getActiveMissionsByDroneId().put(drone.id(), mission);
        model.getIncidentIdByDroneId().put(drone.id(), extinguishedFire.incidentId());

        model.latestFires = List.of(extinguishedFire);
        model.latestFiresById = Map.of(extinguishedFire.incidentId(), extinguishedFire);

        model.latestDrones = List.of(drone);
        model.latestDronesById = Map.of(drone.id(), drone);

        model.reconcileMissionsWithLatestState();

        assertTrue(model.getActiveMissionsByDroneId().isEmpty());
        assertEquals(1, model.getExtinguishedFires().size());
    }

// ---------------------------------------------------------------------
// Watchdog / Timeout Tests (Task 16)
// ---------------------------------------------------------------------

    @Test
    void testArrivalTimeoutTriggersFault() {
        SysSchedulerModel model = new SysSchedulerModel();

        int incidentId = 1;
        int droneId = 1;
        int stageId = 100;

        MissionStageSnapshot mission = new MissionStageSnapshot(
                stageId, incidentId, droneId, MissionState.DRONE_ASSIGNED,
                new java.awt.geom.Point2D.Float(0, 0), 10f, 0L
        );

        model.getActiveMissionsByDroneId().put(droneId, mission);
        model.getIncidentIdByDroneId().put(droneId, incidentId);

        // FIX: Use a negative simulated elapsed time to push the launch 10 seconds into the simulated past
        long simulatedLaunchTime = -10000L;

        model.arrivalTimerFaultHandler.registerTravelDeadlineFromEstimate(
                stageId, 0, 1, simulatedLaunchTime
        );

        // model.simElapsedMs is 0.
        // Deadline = -10000L + 8000L = -2000L.
        // 0 > -2000L evaluates to TRUE.
        model.detectArrivalTimeoutFaults();

        assertFalse(model.getActiveMissionsByDroneId().containsKey(droneId));
        assertTrue(model.schedulerOfflineDroneIds.contains(droneId));
    }

    @Test
    void testNoTimeoutWhenWithinDeadline() {
        SysSchedulerModel model = new SysSchedulerModel();

        int incidentId = 1;
        int droneId = 1;
        int stageId = 100;

        MissionStageSnapshot mission = new MissionStageSnapshot(
                stageId, incidentId, droneId, MissionState.DRONE_ASSIGNED,
                new java.awt.geom.Point2D.Float(0, 0), 10f, 0L
        );

        model.getActiveMissionsByDroneId().put(droneId, mission);
        model.getIncidentIdByDroneId().put(droneId, incidentId);

        // FIX: Use 0L to represent the current simulation elapsed time
        model.arrivalTimerFaultHandler.registerTravelDeadlineFromEstimate(
                stageId, 1000, 100, 0L
        );

        model.detectArrivalTimeoutFaults();

        assertTrue(model.getActiveMissionsByDroneId().containsKey(droneId));
    }
    /**
    // ---------------------------------------------------------------------
    //  tests for Drone Faults (Handling):
    // ---------------------------------------------------------------------
    **/
    @Test
    @DisplayName("Mission Reassignment after a Drone fault")
    void schedulerReassignsMission_whenDroneFaults_andAnotherDroneAvailable() {

        SysSchedulerModel model = new SysSchedulerModel();

        // Fire
        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                50,
                0L,
                1,
                new Point2D.Float(100, 0),
                FireEventType.FIRE_DETECTED,
                FireSeverity.HIGH,
                FireIncidentStatus.REPORTED
        );

        // Faulted drone (was assigned)
        DroneSnapshot faultedDrone = new DroneSnapshot(
                1,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.FAULT_DETECTED,
                false,
                new Point2D.Float(10, 0),
                false
        );

        // Healthy drone (should take over)
        DroneSnapshot backupDrone = new DroneSnapshot(
                2,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.IDLE,
                false,
                new Point2D.Float(20, 0),
                false
        );

        // Initial mission assigned to drone 1
        MissionStageSnapshot mission = new MissionStageSnapshot(
                1,
                fire.incidentId(),
                faultedDrone.id(),
                MissionState.DRONE_ASSIGNED,
                fire.location(),
                20f,
                0L
        );

        model.getActiveMissionsByDroneId().put(faultedDrone.id(), mission);
        model.getIncidentIdByDroneId().put(faultedDrone.id(), fire.incidentId());

        model.latestFires = List.of(fire);
        model.latestFiresById = Map.of(fire.incidentId(), fire);

        model.latestDrones = List.of(faultedDrone, backupDrone);
        model.latestDronesById = Map.of(
                faultedDrone.id(), faultedDrone,
                backupDrone.id(), backupDrone
        );

        // Step 1: remove faulty mission
        model.reconcileMissionsWithLatestState();

        // Step 2: assign again
        model.assignNewMissions(model.latestFires, model.latestDrones);

        // ✅ Expect reassignment to backup drone
        assertEquals(
                backupDrone.id(),
                model.getIncidentIdByDroneId().entrySet().iterator().next().getKey()
        );
    }

    @Test
    @DisplayName("No mission reassignment if no available drone, all drones are faulty")
    void schedulerDoesNotReassign_whenAllDronesFaulted() {

        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                51,
                0L,
                1,
                new Point2D.Float(100, 0),
                FireEventType.FIRE_DETECTED,
                FireSeverity.HIGH,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot faultedDrone = new DroneSnapshot(
                1,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.FAULT_DETECTED,
                false,
                new Point2D.Float(10, 0),
                false
        );

        model.latestFires = List.of(fire);
        model.latestFiresById = Map.of(fire.incidentId(), fire);

        model.latestDrones = List.of(faultedDrone);
        model.latestDronesById = Map.of(faultedDrone.id(), faultedDrone);

        model.assignNewMissions(model.latestFires, model.latestDrones);

        assertTrue(model.getActiveMissionsByDroneId().isEmpty());
    }

    @Test
    @DisplayName("Fire incident becomes available again, after drone removal")
    void incidentBecomesUnassigned_afterFaultedDroneRemoved() {

        SysSchedulerModel model = new SysSchedulerModel();

        FireIncidentSnapshot fire = new FireIncidentSnapshot(
                52,
                0L,
                2,
                new Point2D.Float(100, 0),
                FireEventType.FIRE_DETECTED,
                FireSeverity.MODERATE,
                FireIncidentStatus.REPORTED
        );

        DroneSnapshot faultedDrone = new DroneSnapshot(
                3,
                50f,
                10f,
                90f,
                DroneEnums.NozzleState.CLOSED,
                DroneEnums.DroneStatus.FAULT_DETECTED,
                false,
                new Point2D.Float(10, 0),
                false
        );

        MissionStageSnapshot mission = new MissionStageSnapshot(
                1,
                fire.incidentId(),
                faultedDrone.id(),
                MissionState.DRONE_ASSIGNED,
                fire.location(),
                20f,
                0L
        );

        model.getActiveMissionsByDroneId().put(faultedDrone.id(), mission);
        model.getIncidentIdByDroneId().put(faultedDrone.id(), fire.incidentId());

        model.latestFires = List.of(fire);
        model.latestFiresById = Map.of(fire.incidentId(), fire);

        model.latestDrones = List.of(faultedDrone);
        model.latestDronesById = Map.of(faultedDrone.id(), faultedDrone);

        model.reconcileMissionsWithLatestState();

        // Fire should now be free again
        assertFalse(model.getActiveMissionsByDroneId().containsKey(faultedDrone.id()));
        assertTrue(model.getActiveMissionsByDroneId().isEmpty());
    }

    @Test
    void droneServiceReport_doesNotApplyDropOptimistically_withoutAck() {
        SysSchedulerModel model = new SysSchedulerModel();

        PacketWriter payload = new PacketWriter()
                .putInt(101) // incidentId
                .putInt(4)   // droneId
                .putInt(700) // stageId
                .putInt(ServiceUpdateSubtype.SERVICE_APPLIED.code())
                .putFloat(5f)
                .putBool(false);

        model.onCommand(
                MessageType.DRONE_SERVICE_REPORT,
                new PacketReader(payload.toByteArray()),
                null
        );

        assertTrue(
                model.getConfirmedDroppedByIncidentId().isEmpty(),
                "Scheduler should only apply drops after ACK confirmation"
        );
    }

    @Test
    void resetSnapshotDerivedDropState_clearsConfirmedIncidentDrops() {
        SysSchedulerModel model = new SysSchedulerModel();

        model.latestFiresById = Map.of(
                200,
                new FireIncidentSnapshot(
                        200,
                        0L,
                        9,
                        new Point2D.Float(0, 0),
                        FireEventType.FIRE_DETECTED,
                        FireSeverity.HIGH,
                        FireIncidentStatus.REPORTED,
                        30f
                )
        );

        model.recordConfirmedDrop(200, 4f);
        assertEquals(4f, model.getConfirmedDroppedByIncidentId().get(200), 0.0001f);

        model.resetSnapshotDerivedDropState();

        assertTrue(model.getConfirmedDroppedByIncidentId().isEmpty());
        assertEquals(0, model.getPendingDropAckCount());
    }

}
