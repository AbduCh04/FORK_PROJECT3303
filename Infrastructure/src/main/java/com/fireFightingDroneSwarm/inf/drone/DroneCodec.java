package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;

public class DroneCodec {
    public static void write(PacketWriter out, DroneSnapshot o) {
        out.putInt(o.id());
        out.putFloat(o.agentTankLevel());
        out.putFloat(o.speed());
        out.putFloat(o.fuelLevel());
        out.putEnum(o.nozzleState());
        out.putEnum(o.status());
        out.putBool(o.isArrived());
        out.putPoint2D(o.location());
        out.putBool(o.isExtinguishing());
        out.putBool(o.motionBlocked());
        out.putInt(o.detectedFaultType().code());
    }

    public static DroneSnapshot read(PacketReader in) {
        return new DroneSnapshot(
                in.getInt(),
                in.getFloat(),
                in.getFloat(),
                in.getFloat(),
                in.getEnum(DroneEnums.NozzleState.class, DroneEnums.NozzleState.CLOSED),
                in.getEnum(DroneEnums.DroneStatus.class, DroneEnums.DroneStatus.IDLE),
                in.getBool(),
                in.getPoint2D(),
                in.getBool(),
                in.getBool(),
                DroneFaultType.fromCode(in.getInt())
        );
    }
}
