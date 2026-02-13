package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.drone.DroneEnums.*;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;

public final class DroneCodec {
    private DroneCodec() {}

    // Wire order must match read()
    public static void write(PacketWriter w, DroneSnapshot d) {
        w.putInt(d.id());
        w.putFloat(d.agentTankLevel());
        w.putFloat(d.speed());
        w.putFloat(d.fuelLevel());
        w.putInt(d.nozzleState().ordinal());
        w.putInt(d.status().ordinal());
        w.putBool(d.isArrived());
    }

    public static DroneSnapshot read(PacketReader r) {
        int id = r.getInt();
        float agent = r.getFloat();
        float speed = r.getFloat();
        float fuel = r.getFloat();

        NozzleState nozzle = r.getEnum(NozzleState.class, NozzleState.CLOSED);
        DroneStatus status = r.getEnum(DroneStatus.class, DroneStatus.IDLE);

        boolean arrived = r.getBool();
        return new DroneSnapshot(id, agent, speed, fuel, nozzle, status, arrived);
    }
}