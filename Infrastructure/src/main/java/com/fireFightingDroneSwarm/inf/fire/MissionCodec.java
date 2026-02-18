package com.fireFightingDroneSwarm.inf.fire;

import com.fireFightingDroneSwarm.inf.enums.MissionState;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;

public final class MissionCodec {

    private MissionCodec() {}

    public static void write(PacketWriter w, MissionSnapshot m) {
        w.putInt(m.missionId());
        w.putInt(m.fireIncidentId());
        w.putInt(m.droneId());
        w.putInt(m.missionState().code());
    }

    public static MissionSnapshot read(PacketReader r) {
        int missionId = r.getInt();
        int fireIncidentId = r.getInt();
        int droneId = r.getInt();
        int stateCode = r.getInt();

        MissionState state = MissionState.fromCode(stateCode);

        return new MissionSnapshot(
                missionId,
                fireIncidentId,
                droneId,
                state
        );
    }
}