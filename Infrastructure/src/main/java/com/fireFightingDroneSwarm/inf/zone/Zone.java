package com.fireFightingDroneSwarm.inf.zone;

import java.awt.geom.Point2D;

public class Zone {

    private int id;

    // rectangular bounds in meters (inclusive/exclusive is up to you)
    private int x1, y1;   // start corner
    private int x2, y2;   // end corner

    private FireSensor fireSensor;
    private ArrivalSensor arrivalSensor;

    public Zone(int id, int x1, int y1, int x2, int y2) {
        this.id = id;

        // normalize so x1<=x2 and y1<=y2
        this.x1 = Math.min(x1, x2);
        this.y1 = Math.min(y1, y2);
        this.x2 = Math.max(x1, x2);
        this.y2 = Math.max(y1, y2);

        // default sensors (can be replaced)
        this.fireSensor = new FireSensor();
        this.arrivalSensor = new ArrivalSensor();
    }

    // ---- getters/setters ----
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getX1() { return x1; }
    public void setX1(int x1) { this.x1 = x1; }

    public int getY1() { return y1; }
    public void setY1(int y1) { this.y1 = y1; }

    public int getX2() { return x2; }
    public void setX2(int x2) { this.x2 = x2; }

    public int getY2() { return y2; }
    public void setY2(int y2) { this.y2 = y2; }

    public FireSensor getFireSensor() { return fireSensor; }
    public void setFireSensor(FireSensor fireSensor) { this.fireSensor = fireSensor; }

    public ArrivalSensor getArrivalSensor() { return arrivalSensor; }
    public void setArrivalSensor(ArrivalSensor arrivalSensor) { this.arrivalSensor = arrivalSensor; }

    // ---- convenience methods ----

    public int width() { return Math.abs(x2 - x1); }
    public int height() { return Math.abs(y2 - y1); }

    /** point-in-rect test (meters) */
    public boolean contains(int x, int y) {
        return x >= x1 && x <= x2 && y >= y1 && y <= y2;
    }

    public Point2D.Float getZoneCenter() {
        return new Point2D.Float((x1 + x2) / 2f, (y1 + y2) / 2f);
    }

    @Override
    public String toString() {
        return "Zone{id=" + id + ", (" + x1 + "," + y1 + ") -> (" + x2 + "," + y2 + ")}";
    }

    // ---------------------------------------------------------
    // Sensors can be updated Later according to future iterations
    // ---------------------------------------------------------

    public static class FireSensor {
        private boolean fireDetected;

        public boolean isFireDetected() { return fireDetected; }
        public void setFireDetected(boolean fireDetected) { this.fireDetected = fireDetected; }
    }

    public static class ArrivalSensor {
        private boolean droneArrived;

        public boolean isDroneArrived() { return droneArrived; }
        public void setDroneArrived(boolean droneArrived) { this.droneArrived = droneArrived; }
    }
}