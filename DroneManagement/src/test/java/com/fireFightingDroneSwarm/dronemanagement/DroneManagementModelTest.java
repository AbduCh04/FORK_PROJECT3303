package com.fireFightingDroneSwarm.dronemanagement;

import com.fireFightingDroneSwarm.inf.drone.*;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.DroneStatus;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.NozzleState;
import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.enums.MissionState;
import com.fireFightingDroneSwarm.inf.fire.MissionCodec;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.geom.Point2D;
import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DroneManagementModelTest {

    private final TestableDroneManagementModel model = new TestableDroneManagementModel();

    @AfterEach
    void tearDown() {
        model.close();
    }

    @Test
    void droneStatusUpdate_appliesSnapshotToKnownDrone() {
        Drone drone = new Drone(1, 10f, new Point2D.Float(0f, 0f));
        drones().put(1, drone);

        DroneSnapshot update = new DroneSnapshot(
                1,
                12f,
                12f,
                88f,
                NozzleState.OPENED,
                DroneStatus.EN_ROUTE,
                true,
                new Point2D.Float(10f, 20f),
                true
        );

        PacketWriter writer = new PacketWriter();
        DroneCodec.write(writer, update);
        model.dispatch(MessageType.DRONE_STATUS_UPDATE, new PacketReader(writer.toByteArray()));

        assertEquals(12f, drone.getAgentTankLevel(), 0.0001f);
        assertEquals(88f, drone.getFuelLevel(), 0.0001f);
        assertEquals(12f, drone.getSpeed(), 0.0001f);
        assertEquals(DroneStatus.EN_ROUTE, drone.getStatus());
        assertEquals(NozzleState.OPENED, drone.getNozzleState());
        assertTrue(drone.isArrived());
        assertTrue(drone.isExtinguishing());
    }

    @Test
    void missionList_dispatchesIdleDroneAndTracksActiveMission() {
        Drone drone = new Drone(2, 10f, new Point2D.Float(0f, 0f));
        drones().put(2, drone);

        MissionStageSnapshot mission = new MissionStageSnapshot(
                11,
                99,
                2,
                MissionState.DRONE_ASSIGNED,
                new Point2D.Float(30f, 40f),
                25f,
                0L
        );

        PacketWriter writer = new PacketWriter();
        writer.putInt(1);
        MissionCodec.write(writer, mission);
        writer.putLong(0L);

        model.dispatch(MessageType.DRONE_MISSION_LIST, new PacketReader(writer.toByteArray()));

        assertEquals(DroneStatus.EN_ROUTE, drone.getStatus());
        assertEquals(mission, activeMissionByDroneId().get(2));
        assertEquals(0f, missionDroppedByDroneId().get(2), 0.0001f);
    }

    @Test
    void missionAdd_dispatchesIdleDroneAndTracksActiveMission() {
        Drone drone = new Drone(3, 10f, new Point2D.Float(0f, 0f));
        drones().put(3, drone);

        MissionStageSnapshot mission = new MissionStageSnapshot(
                12,
                100,
                3,
                MissionState.DRONE_ASSIGNED,
                new Point2D.Float(50f, 60f),
                30f,
                0L
        );

        PacketWriter writer = new PacketWriter();
        writer.putInt(1);
        MissionCodec.write(writer, mission);
        writer.putLong(0L);

        model.dispatch(MessageType.DRONE_MISSION_ADD, new PacketReader(writer.toByteArray()));

        assertEquals(DroneStatus.EN_ROUTE, drone.getStatus());
        assertEquals(mission, activeMissionByDroneId().get(3));
        assertEquals(0f, missionDroppedByDroneId().get(3), 0.0001f);
    }

    @Test
    void missionRemove_cancelsActiveMissionAndReturnsToBase() {
        Drone drone = new Drone(4, 10f, new Point2D.Float(0f, 0f));
        drones().put(4, drone);

        MissionStageSnapshot mission = new MissionStageSnapshot(
                13,
                101,
                4,
                MissionState.DRONE_ASSIGNED,
                new Point2D.Float(70f, 80f),
                35f,
                0L
        );

        // First add the mission
        PacketWriter addWriter = new PacketWriter();
        addWriter.putInt(1);
        MissionCodec.write(addWriter, mission);
        addWriter.putLong(0L);
        model.dispatch(MessageType.DRONE_MISSION_ADD, new PacketReader(addWriter.toByteArray()));

        assertEquals(DroneStatus.EN_ROUTE, drone.getStatus());
        assertTrue(activeMissionByDroneId().containsKey(4));

        // Now remove the mission
        PacketWriter removeWriter = new PacketWriter();
        removeWriter.putInt(1);
        MissionCodec.write(removeWriter, mission);
        removeWriter.putLong(1000L);
        model.dispatch(MessageType.DRONE_MISSION_REMOVE, new PacketReader(removeWriter.toByteArray()));

        assertFalse(activeMissionByDroneId().containsKey(4));
        assertEquals(DroneStatus.BACK_TO_BASE, drone.getStatus());
    }

    @Test
    void multipleMissionAddRemove_correctlyMaintainsState() {
        Drone drone1 = new Drone(10, 10f, new Point2D.Float(0f, 0f));
        Drone drone2 = new Drone(11, 10f, new Point2D.Float(0f, 0f));
        drones().put(10, drone1);
        drones().put(11, drone2);

        MissionStageSnapshot mission1 = new MissionStageSnapshot(
                20, 200, 10, MissionState.DRONE_ASSIGNED,
                new Point2D.Float(10f, 10f), 20f, 0L
        );
        MissionStageSnapshot mission2 = new MissionStageSnapshot(
                21, 201, 11, MissionState.DRONE_ASSIGNED,
                new Point2D.Float(20f, 20f), 25f, 0L
        );

        // Add both missions
        PacketWriter addWriter = new PacketWriter();
        addWriter.putInt(2);
        MissionCodec.write(addWriter, mission1);
        MissionCodec.write(addWriter, mission2);
        addWriter.putLong(0L);
        model.dispatch(MessageType.DRONE_MISSION_ADD, new PacketReader(addWriter.toByteArray()));

        assertEquals(2, activeMissionByDroneId().size());
        assertEquals(mission1, activeMissionByDroneId().get(10));
        assertEquals(mission2, activeMissionByDroneId().get(11));

        // Remove first mission only
        PacketWriter removeWriter = new PacketWriter();
        removeWriter.putInt(1);
        MissionCodec.write(removeWriter, mission1);
        removeWriter.putLong(1000L);
        model.dispatch(MessageType.DRONE_MISSION_REMOVE, new PacketReader(removeWriter.toByteArray()));

        assertEquals(1, activeMissionByDroneId().size());
        assertFalse(activeMissionByDroneId().containsKey(10));
        assertTrue(activeMissionByDroneId().containsKey(11));
        assertEquals(mission2, activeMissionByDroneId().get(11));
    }

    @Test
    void faultCommand_injectOnly_doesNotTransitionToFaultDetected() {
        Drone drone = new Drone(5, 10f, new Point2D.Float(0f, 0f));
        drones().put(5, drone);

        assertTrue(model.handleConsoleCommand("inject 5 soft injected-soft"));
        assertNotEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertEquals(DroneFaultType.STUCK_MID_FLIGHT, drone.classifyCurrentFault());
    }

    @Test
    void detectCommand_transitionsToFaultDetected() {
        Drone drone = new Drone(6, 10f, new Point2D.Float(0f, 0f));
        drones().put(6, drone);

        assertTrue(model.handleConsoleCommand("detect 6 soft detected-soft"));
        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertFalse(drone.isCurrentFaultSchedulerDeclared());
    }

    @Test
    void declareDroneFaulted_mapsToDetectionAndMarksSchedulerOrigin() {
        Drone drone = new Drone(7, 10f, new Point2D.Float(0f, 0f));
        drones().put(7, drone);

        PacketWriter writer = new PacketWriter();
        writer.putInt(7);
        writer.putBool(false);
        writer.putString("timeout");

        model.dispatch(MessageType.DECLARE_DRONE_FAULTED, new PacketReader(writer.toByteArray()));

        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertTrue(drone.isCurrentFaultSchedulerDeclared());
    }

    @Test
    void networkFaultInject_mapsToInjectionOnly() {
        Drone drone = new Drone(8, 10f, new Point2D.Float(0f, 0f));
        drones().put(8, drone);

        PacketWriter writer = new PacketWriter();
        writer.putInt(8);
        writer.putInt(DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED.code());
        writer.putString("network inject");

        model.dispatch(MessageType.DRONE_FAULT_INJECT, new PacketReader(writer.toByteArray()));

        assertNotEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertEquals(DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED, drone.classifyCurrentFault());
    }

    @Test
    void legacyFaultCommands_areRejectedWithoutStateMutation() {
        Drone drone = new Drone(9, 10f, new Point2D.Float(0f, 0f));
        drones().put(9, drone);

        assertTrue(model.handleConsoleCommand("fault 9 soft legacy"));
        assertTrue(model.handleConsoleCommand("flags 9 true true"));
        assertTrue(model.handleConsoleCommand("reset 9"));

        assertEquals(DroneStatus.IDLE, drone.getStatus());
        assertEquals(DroneFaultType.UNKNOWN, drone.classifyCurrentFault());
    }

    @Test
    void writeState_serializesAllTrackedDrones() {
        drones().put(1, new Drone(1, 10f, new Point2D.Float(0f, 0f)));
        drones().put(2, new Drone(2, 11f, new Point2D.Float(1f, 1f)));

        PacketReader state = new PacketReader(model.captureStatePayload());
        int count = state.getInt();

        assertEquals(2, count);

        Set<Integer> ids = new HashSet<>();
        for (int i = 0; i < count; i++) {
            ids.add(DroneCodec.read(state).id());
        }

        assertEquals(Set.of(1, 2), ids);
    }

    @Test
    void consoleQuit_stopsInterfaceLoopSignal() {
        assertFalse(model.handleConsoleCommand("quit"));
    }

    @SuppressWarnings("unchecked")
    private Map<Integer, Drone> drones() {
        return (Map<Integer, Drone>) field("drones");
    }

    @SuppressWarnings("unchecked")
    private Map<Integer, MissionStageSnapshot> activeMissionByDroneId() {
        return (Map<Integer, MissionStageSnapshot>) field("activeMissionByDroneId");
    }

    @SuppressWarnings("unchecked")
    private Map<Integer, Float> missionDroppedByDroneId() {
        return (Map<Integer, Float>) field("missionDroppedByDroneId");
    }

    private Object field(String name) {
        try {
            Field f = DroneManagementModel.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(model);
        } catch (Exception e) {
            throw new AssertionError("Unable to access field: " + name, e);
        }
    }

    static class TestableDroneManagementModel extends DroneManagementModel {
        void dispatch(MessageType type, PacketReader payload) {
            onCommand(type, payload, null);
        }

        byte[] captureStatePayload() {
            PacketWriter out = new PacketWriter();
            writeState(out);
            return out.toByteArray();
        }
    }

    /**
     * Unit test for Continue VS return decision after servicing a zone.
     *
    **/
    private static MissionStageSnapshot sampleStage(int stageId) {
        return new MissionStageSnapshot(
                stageId,
                501,
                1,
                MissionState.DRONE_ASSIGNED,
                new Point2D.Float(100, 100),
                20f,
                0L
        );
    }

    // Drone is in Dropping State, while servicing a zone
    private static void putDroneIntoDroppingState(Drone drone, MissionStageSnapshot stage) {
        boolean accepted = drone.handleEvent(new MissionReceivedEvent(
                stage.stageId(),
                stage.fireIncidentId(),
                stage.plannedDropAmount(),
                stage.targetLocation()
        ));
        assertTrue(accepted);

        assertTrue(drone.handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED));
        assertTrue(drone.handleEvent(BasicDroneEvent.DROP_COMMAND_RECEIVED));
        assertEquals(DroneEnums.DroneStatus.DROPPING_AGENT, drone.getStatus());
    }

        void estimateFollowOnTravelCapacityMeters_returnsExpectedValue() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 100f, 35f, 10f, new Point2D.Float(0, 0));

        float meters = model.estimateFollowOnTravelCapacityMeters(drone);

        // usable fuel = 35 - 15 reserve = 20
        // flight seconds = 20 / 0.5 = 40
        // meters = 40 * 10 = 400
        assertEquals(400f, meters, 0.001f);
    }

    @Test
    void canContinueAfterService_returnsTrue_whenAgentFuelAndTravelCapacityAreEnough() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 30f, 40f, 10f, new Point2D.Float(0, 0));

        assertTrue(model.canContinueAfterService(drone));
    }

    @Test
    void canContinueAfterService_returnsFalse_whenAgentIsTooLow() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 5f, 40f, 10f, new Point2D.Float(0, 0));

        assertFalse(model.canContinueAfterService(drone));
    }

    @Test
    void canContinueAfterService_returnsFalse_whenFuelIsTooLow() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 30f, 20f, 10f, new Point2D.Float(0, 0));

        assertFalse(model.canContinueAfterService(drone));
    }

    @Test
    void canContinueAfterService_returnsFalse_whenTravelCapacityIsNotUseful() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 30f, 24f, 5f, new Point2D.Float(0, 0));

        assertFalse(model.canContinueAfterService(drone));
    }

    @Test
    void decideContinueOrReturnAfterService_keepsDroneIdle_whenStillCapable() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 30f, 40f, 10f, new Point2D.Float(0, 0));

        assertEquals(DroneEnums.DroneStatus.IDLE, drone.getStatus());

        model.decideContinueOrReturnAfterService(drone, sampleStage(1));

        assertEquals(DroneEnums.DroneStatus.IDLE, drone.getStatus());
    }

    @Test
    void decideContinueOrReturnAfterService_sendsDroneBackToBase_whenAgentTooLow() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 5f, 40f, 10f, new Point2D.Float(0, 0));

        assertEquals(DroneEnums.DroneStatus.IDLE, drone.getStatus());

        model.decideContinueOrReturnAfterService(drone, sampleStage(2));

        assertEquals(DroneEnums.DroneStatus.BACK_TO_BASE, drone.getStatus());
    }

    @Test
    void decideContinueOrReturnAfterService_sendsDroneBackToBase_whenFuelTooLowForFollowOn() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 30f, 20f, 10f, new Point2D.Float(0, 0));

        assertEquals(DroneEnums.DroneStatus.IDLE, drone.getStatus());

        model.decideContinueOrReturnAfterService(drone, sampleStage(3));

        assertEquals(DroneEnums.DroneStatus.BACK_TO_BASE, drone.getStatus());
    }

    @Test
    void decideContinueOrReturnAfterService_doesNothing_whenDroneAlreadyReturning() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 30f, 40f, 10f, new Point2D.Float(0, 0));

        drone.abortMission();
        assertEquals(DroneEnums.DroneStatus.BACK_TO_BASE, drone.getStatus());

        model.decideContinueOrReturnAfterService(drone, sampleStage(4));

        assertEquals(DroneEnums.DroneStatus.BACK_TO_BASE, drone.getStatus());
    }

    @Test
    void decideContinueOrReturnAfterService_afterMissionAccomplished_keepsDroneIdle_whenStillCapable() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 30f, 40f, 10f, new Point2D.Float(0, 0));
        MissionStageSnapshot stage = sampleStage(5);

        putDroneIntoDroppingState(drone, stage);

        assertTrue(drone.handleEvent(BasicDroneEvent.MISSION_ACCOMPLISHED));
        assertEquals(DroneEnums.DroneStatus.IDLE, drone.getStatus());

        model.decideContinueOrReturnAfterService(drone, stage);

        assertEquals(DroneEnums.DroneStatus.IDLE, drone.getStatus());
    }

    @Test
    void decideContinueOrReturnAfterService_afterMissionAccomplished_forcesReturn_whenAgentLeftIsTooLow() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 6f, 40f, 10f, new Point2D.Float(0, 0));
        MissionStageSnapshot stage = sampleStage(6);

        putDroneIntoDroppingState(drone, stage);

        assertTrue(drone.handleEvent(BasicDroneEvent.MISSION_ACCOMPLISHED));
        assertEquals(DroneEnums.DroneStatus.IDLE, drone.getStatus());

        model.decideContinueOrReturnAfterService(drone, stage);

        assertEquals(DroneEnums.DroneStatus.BACK_TO_BASE, drone.getStatus());
    }

    @Test
    void decideContinueOrReturnAfterService_afterMissionAccomplished_forcesReturn_whenFuelTooLowForFollowOn() {
        DroneManagementModel model = new DroneManagementModel();
        Drone drone = new Drone(1, 30f, 20f, 10f, new Point2D.Float(0, 0));
        MissionStageSnapshot stage = sampleStage(7);

        putDroneIntoDroppingState(drone, stage);

        assertTrue(drone.handleEvent(BasicDroneEvent.MISSION_ACCOMPLISHED));
        assertEquals(DroneEnums.DroneStatus.IDLE, drone.getStatus());

        model.decideContinueOrReturnAfterService(drone, stage);

        assertEquals(DroneEnums.DroneStatus.BACK_TO_BASE, drone.getStatus());
    }

}