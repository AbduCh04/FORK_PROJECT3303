package com.fireFightingDroneSwarm.inf.fire;

import com.fireFightingDroneSwarm.inf.enums.MissionState;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;

public class MissionCodec {
    public static void write(PacketWriter out, MissionSnapshot o) {
        out.putInt(o.missionId());
        out.putInt(o.fireIncidentId());
        out.putInt(o.droneId());
        out.putEnum(o.missionState());
        out.putPoint2D(o.targetLocation());
        out.putFloat(o.plannedDropAmount()); // <--- Write new field
    }

    public static MissionSnapshot read(PacketReader in) {
        return new MissionSnapshot(
                in.getInt(),
                in.getInt(),
                in.getInt(),
                in.getEnum(MissionState.class, MissionState.UNKNOWN),
                in.getPoint2D(),
                in.getFloat() // <--- Read new field
        );
    }
}