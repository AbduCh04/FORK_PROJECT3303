package com.fireFightingDroneSwarm.inf.drone;

import java.awt.geom.Point2D;

public final class MissionReceivedEvent extends DroneEvent {
    private final int stageId;
    private final int fireIncidentId;
    private final float plannedDropAmount;
    private final Point2D.Float targetLocation;

    public MissionReceivedEvent(int stageId,
                                int fireIncidentId,
                                float plannedDropAmount,
                                Point2D.Float targetLocation) {
        super(DroneEventType.MISSION_RECEIVED);
        this.stageId = stageId;
        this.fireIncidentId = fireIncidentId;
        this.plannedDropAmount = plannedDropAmount;
        this.targetLocation = new Point2D.Float(targetLocation.x, targetLocation.y);
    }

    public int stageId() {
        return stageId;
    }

    public int fireIncidentId() {
        return fireIncidentId;
    }

    public float plannedDropAmount() {
        return plannedDropAmount;
    }

    public Point2D.Float targetLocation() {
        return new Point2D.Float(targetLocation.x, targetLocation.y);
    }
}

