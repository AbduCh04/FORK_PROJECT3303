package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.enums.DroneEnums.*;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;

import java.awt.geom.Point2D;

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
        w.putPoint2D(d.location());
    }

    public static DroneSnapshot read(PacketReader r) {
        int id = r.getInt();
        float agent = r.getFloat();
        float speed = r.getFloat();
        float fuel = r.getFloat();

        NozzleState nozzle = r.getEnum(NozzleState.class, NozzleState.CLOSED);
        DroneStatus status = r.getEnum(DroneStatus.class, DroneStatus.IDLE);

        boolean arrived = r.getBool();
        Point2D.Float location = r.getPoint2D();
        return new DroneSnapshot(id, agent, speed, fuel, nozzle, status, arrived, location);
    }
}