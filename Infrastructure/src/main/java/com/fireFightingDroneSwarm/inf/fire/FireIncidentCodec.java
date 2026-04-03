package com.fireFightingDroneSwarm.inf.fire;

import com.fireFightingDroneSwarm.inf.enums.*;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;

import java.awt.geom.Point2D;

public final class FireIncidentCodec {
    private FireIncidentCodec() {}

    public static void write(PacketWriter w, FireIncidentSnapshot s) {
        w.putInt(s.incidentId());
        w.putLong(s.time());
        w.putInt(s.zoneId());
        w.putFloat(s.location().x);
        w.putFloat(s.location().y);

        w.putInt(s.eventType().ordinal());
        w.putInt(s.severity().ordinal());
        w.putInt(s.status().ordinal());
        w.putFloat(s.remainingAgentNeeded());
    }

    public static FireIncidentSnapshot read(PacketReader r) {
        int id = r.getInt();
        long time = r.getLong();
        int zoneId = r.getInt();
        float x = r.getFloat();
        float y = r.getFloat();

        FireEventType type = r.getEnum(FireEventType.class, FireEventType.FIRE_DETECTED);
        FireSeverity sev = r.getEnum(FireSeverity.class, FireSeverity.LOW);
        FireIncidentStatus st = r.getEnum(FireIncidentStatus.class, FireIncidentStatus.NEW);
        float remaining = r.getFloat();

        return new FireIncidentSnapshot(id, time, zoneId, new Point2D.Float(x, y), type, sev, st, remaining);
    }
}