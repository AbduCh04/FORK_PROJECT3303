package com.fireFightingDroneSwarm.systemmanagement;

import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.enums.FireEventType;
import com.fireFightingDroneSwarm.inf.enums.FireIncidentStatus;
import com.fireFightingDroneSwarm.inf.enums.FireSeverity;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import org.junit.jupiter.api.Test;

import java.awt.geom.Point2D;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}