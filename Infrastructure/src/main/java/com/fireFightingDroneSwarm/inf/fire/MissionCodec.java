package com.fireFightingDroneSwarm.inf.fire;

import com.fireFightingDroneSwarm.inf.enums.MissionState;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;

public class MissionCodec {
    public static void write(PacketWriter out, MissionStageSnapshot o) {
        out.putInt(o.stageId());
        out.putInt(o.fireIncidentId());
        out.putInt(o.droneId());
        out.putEnum(o.missionState());
        out.putPoint2D(o.targetLocation());
        out.putFloat(o.plannedDropAmount());
        out.putLong(o.dispatchNotBeforeMs());
    }

    public static MissionStageSnapshot read(PacketReader in) {
        return new MissionStageSnapshot(
                in.getInt(),
                in.getInt(),
                in.getInt(),
                in.getEnum(MissionState.class, MissionState.UNKNOWN),
                in.getPoint2D(),
                in.getFloat(),
                in.getLong()
        );
    }
}
