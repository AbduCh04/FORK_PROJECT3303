package com.fireFightingDroneSwarm.dronemanagement;

import com.fireFightingDroneSwarm.inf.drone.Drone;
import com.fireFightingDroneSwarm.inf.drone.DroneCodec;
import com.fireFightingDroneSwarm.inf.drone.DroneFaultType;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.DroneStatus;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.NozzleState;
import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.enums.MissionState;
import com.fireFightingDroneSwarm.inf.fire.MissionCodec;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;
import org.junit.jupiter.api.AfterEach;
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
        Drone drone = new Drone(1, 100f, 100f, 10f, new Point2D.Float(0f, 0f));
        drones().put(1, drone);

        DroneSnapshot update = new DroneSnapshot(
                1,
                75f,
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

        assertEquals(75f, drone.getAgentTankLevel(), 0.0001f);
        assertEquals(88f, drone.getFuelLevel(), 0.0001f);
        assertEquals(12f, drone.getSpeed(), 0.0001f);
        assertEquals(DroneStatus.EN_ROUTE, drone.getStatus());
        assertEquals(NozzleState.OPENED, drone.getNozzleState());
        assertTrue(drone.isArrived());
        assertTrue(drone.isExtinguishing());
    }

    @Test
    void missionList_dispatchesIdleDroneAndTracksActiveMission() {
        Drone drone = new Drone(2, 100f, 100f, 10f, new Point2D.Float(0f, 0f));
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

        model.dispatch(MessageType.DRONE_MISSION_LIST, new PacketReader(writer.toByteArray()));

        assertEquals(DroneStatus.EN_ROUTE, drone.getStatus());
        assertEquals(mission, activeMissionByDroneId().get(2));
        assertEquals(0f, missionDroppedByDroneId().get(2), 0.0001f);
    }

    @Test
    void faultCommand_injectOnly_doesNotTransitionToFaultDetected() {
        Drone drone = new Drone(5, 100f, 100f, 10f, new Point2D.Float(0f, 0f));
        drones().put(5, drone);

        assertTrue(model.handleConsoleCommand("inject 5 soft injected-soft"));
        assertNotEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertEquals(DroneFaultType.STUCK_MID_FLIGHT, drone.classifyCurrentFault());
    }

    @Test
    void detectCommand_transitionsToFaultDetected() {
        Drone drone = new Drone(6, 100f, 100f, 10f, new Point2D.Float(0f, 0f));
        drones().put(6, drone);

        assertTrue(model.handleConsoleCommand("detect 6 soft detected-soft"));
        assertEquals(DroneStatus.FAULT_DETECTED, drone.getStatus());
        assertFalse(drone.isCurrentFaultSchedulerDeclared());
    }

    @Test
    void declareDroneFaulted_mapsToDetectionAndMarksSchedulerOrigin() {
        Drone drone = new Drone(7, 100f, 100f, 10f, new Point2D.Float(0f, 0f));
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
        Drone drone = new Drone(8, 100f, 100f, 10f, new Point2D.Float(0f, 0f));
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
        Drone drone = new Drone(9, 100f, 100f, 10f, new Point2D.Float(0f, 0f));
        drones().put(9, drone);

        assertTrue(model.handleConsoleCommand("fault 9 soft legacy"));
        assertTrue(model.handleConsoleCommand("flags 9 true true"));
        assertTrue(model.handleConsoleCommand("reset 9"));

        assertEquals(DroneStatus.IDLE, drone.getStatus());
        assertEquals(DroneFaultType.UNKNOWN, drone.classifyCurrentFault());
    }

    @Test
    void writeState_serializesAllTrackedDrones() {
        drones().put(1, new Drone(1, 100f, 100f, 10f, new Point2D.Float(0f, 0f)));
        drones().put(2, new Drone(2, 90f, 95f, 11f, new Point2D.Float(1f, 1f)));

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
}
