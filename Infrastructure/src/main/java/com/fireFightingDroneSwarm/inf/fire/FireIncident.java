package com.fireFightingDroneSwarm.inf.fire;

import com.fireFightingDroneSwarm.inf.enums.*;

import java.awt.geom.Point2D;

public class FireIncident {

    private int incidentId;
    private long time;
    private int zoneId;

    private Point2D.Float location;

    private FireEventType eventType;
    private FireSeverity severity;
    private FireIncidentStatus status;

    public FireIncident() {}

    public FireIncident(int incidentId,
                        long time,
                        int zoneId,
                        Point2D.Float location,
                        FireEventType eventType,
                        FireSeverity severity,
                        FireIncidentStatus status) {

        this.incidentId = incidentId;
        this.time = time;
        this.zoneId = zoneId;
        this.location = location;
        this.eventType = eventType;
        this.severity = severity;
        this.status = status;
    }

    // -------- getters --------
    public int getIncidentId() { return incidentId; }
    public long getTime() { return time; }
    public int getZoneId() { return zoneId; }
    public Point2D.Float getLocation() { return location; }
    public FireEventType getEventType() { return eventType; }
    public FireSeverity getSeverity() { return severity; }
    public FireIncidentStatus getStatus() { return status; }

    // -------- setters --------
    public void setIncidentId(int incidentId) { this.incidentId = incidentId; }
    public void setTime(long time) { this.time = time; }
    public void setZoneId(int zoneId) { this.zoneId = zoneId; }
    public void setLocation(Point2D.Float location) { this.location = location; }
    public void setEventType(FireEventType eventType) { this.eventType = eventType; }
    public void setSeverity(FireSeverity severity) { this.severity = severity; }
    public void setStatus(FireIncidentStatus status) { this.status = status; }

    public float agentNeeded() {
        return severity.agentNeeded();
    }

    public FireIncidentSnapshot toSnapshot() {
        return new FireIncidentSnapshot(
                incidentId,
                time,
                zoneId,
                location,
                eventType,
                severity,
                status,
                agentNeeded()
        );
    }

    public void applySnapshot(FireIncidentSnapshot s) {
        this.incidentId = s.incidentId();
        this.time = s.time();
        this.zoneId = s.zoneId();
        this.location = s.location();
        this.eventType = s.eventType();
        this.severity = s.severity();
        this.status = s.status();
    }
}