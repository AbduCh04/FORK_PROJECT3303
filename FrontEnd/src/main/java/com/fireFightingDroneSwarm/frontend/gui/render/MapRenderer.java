package com.fireFightingDroneSwarm.frontend.gui.render;

import com.fireFightingDroneSwarm.frontend.gui.viewmodel.MainViewModel;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.enums.FireIncidentStatus;
import com.fireFightingDroneSwarm.inf.enums.FireSeverity;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import com.fireFightingDroneSwarm.inf.zone.Zone;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;

import java.awt.geom.Point2D;
import java.util.List;

public class MapRenderer {

    // padding around map
    private static final double PAD = 20;

    // visual sizes
    private static final double FIRE_SIZE = 22;
    private static final double DRONE_SIZE = 22;

    public void render(GraphicsContext g, double w, double h, MainViewModel vm) {
        g.clearRect(0, 0, w, h);

        // background grid
        drawGrid(g, w, h);

        List<Zone> zones = vm.getZones();
        if (zones.isEmpty()) {
            g.setFill(Color.BLACK);
            g.fillText("No zones loaded (sample_zone_file.csv not found?)", 20, 20);
            return;
        }

        // compute world bounds (meters)
        WorldBounds wb = WorldBounds.fromZones(zones);

        // draw zones
        drawZones(g, zones, wb);

        // draw fires
        drawFires(g, vm.getFires(), wb);

        // draw drones
        drawDrones(g, vm.getDrones(), wb);
    }

    private void drawGrid(GraphicsContext g, double w, double h) {
        g.setStroke(Color.rgb(235, 235, 235));
        g.setLineWidth(1);

        double step = 25;
        for (double x = 0; x <= w; x += step) g.strokeLine(x, 0, x, h);
        for (double y = 0; y <= h; y += step) g.strokeLine(0, y, w, y);
    }

    private void drawZones(GraphicsContext g, List<Zone> zones, WorldBounds wb) {
        g.setLineWidth(2);
        g.setFont(Font.font(14));

        for (Zone z : zones) {
            double x = wb.mapX(z.getX1());
            double y = wb.mapY(z.getY1());
            double x2 = wb.mapX(z.getX2());
            double y2 = wb.mapY(z.getY2());

            double rw = Math.abs(x2 - x);
            double rh = Math.abs(y2 - y);

            g.setStroke(Color.rgb(170, 120, 200)); // purple-ish border like your image
            g.strokeRect(Math.min(x, x2), Math.min(y, y2), rw, rh);

            g.setFill(Color.BLACK);
            g.fillText("Z(" + z.getId() + ")", Math.min(x, x2) + 6, Math.min(y, y2) + 18);
        }
    }

    private void drawFires(GraphicsContext g, List<FireIncidentSnapshot> fires, WorldBounds wb) {
        g.setFont(Font.font(12));

        for (FireIncidentSnapshot f : fires) {
            Point2D.Float p = f.location();
            double cx = wb.mapX(p.x);
            double cy = wb.mapY(p.y);

            boolean extinguished = (f.status() == FireIncidentStatus.EXTINGUISHED);

            Color fill = extinguished ? Color.GREEN : Color.RED;

            g.setFill(fill);
            g.fillRect(cx - FIRE_SIZE / 2, cy - FIRE_SIZE / 2, FIRE_SIZE, FIRE_SIZE);

            g.setStroke(Color.BLACK);
            g.strokeRect(cx - FIRE_SIZE / 2, cy - FIRE_SIZE / 2, FIRE_SIZE, FIRE_SIZE);

            // label severity as H/M/L (matches image)
            String sev = severityLabel(f.severity());
            g.setFill(Color.BLACK);
            g.fillText(sev, cx - 5, cy + 4);
        }
    }

    private String severityLabel(FireSeverity s) {
        return switch (s) {
            case HIGH -> "H";
            case MODERATE -> "M";
            case LOW -> "L";
        };
    }

    private void drawDrones(GraphicsContext g, List<DroneSnapshot> drones, WorldBounds wb) {
        g.setFont(Font.font(12));

        for (DroneSnapshot d : drones) {
            Point2D.Float p = d.location();
            double cx = wb.mapX(p.x);
            double cy = wb.mapY(p.y);

            Color fill = droneColor(d.status());

            g.setFill(fill);
            g.fillRect(cx - DRONE_SIZE / 2, cy - DRONE_SIZE / 2, DRONE_SIZE, DRONE_SIZE);

            g.setStroke(Color.BLACK);
            g.strokeRect(cx - DRONE_SIZE / 2, cy - DRONE_SIZE / 2, DRONE_SIZE, DRONE_SIZE);

            g.setFill(Color.BLACK);
            g.fillText("D(" + d.id() + ")", cx - 12, cy + 4);
        }
    }

    /**
     * Mapping to legend:
     * - outbound: ORANGE
     * - extinguishing: DARKGREEN
     * - returning: PURPLE
     *
     */
    private Color droneColor(DroneEnums.DroneStatus st) {
        if (st == null) return Color.ORANGE;

        return switch (st) {
            case EN_ROUTE -> Color.ORANGE;                             // in flight to target
            case DROPPING_AGENT -> Color.DARKGREEN;                    // arrived & extinguishing
            case BACK_TO_BASE -> Color.PURPLE;                         // returning
            default -> Color.ORANGE;
        };
    }

    // map meters -> pixels
    private static class WorldBounds {
        final double minX, minY, maxX, maxY;
        final double canvasW, canvasH;

        private WorldBounds(double minX, double minY, double maxX, double maxY, double canvasW, double canvasH) {
            this.minX = minX; this.minY = minY; this.maxX = maxX; this.maxY = maxY;
            this.canvasW = canvasW; this.canvasH = canvasH;
        }

        static WorldBounds fromZones(List<Zone> zones) {
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;

            for (Zone z : zones) {
                minX = Math.min(minX, Math.min(z.getX1(), z.getX2()));
                minY = Math.min(minY, Math.min(z.getY1(), z.getY2()));
                maxX = Math.max(maxX, Math.max(z.getX1(), z.getX2()));
                maxY = Math.max(maxY, Math.max(z.getY1(), z.getY2()));
            }
            // canvas size plugged later via setters (we’ll use 1000x700-ish default)
            return new WorldBounds(minX, minY, maxX, maxY, 950, 650);
        }

        double mapX(double worldX) {
            double usableW = canvasW - 2 * PAD;
            double spanX = Math.max(1, maxX - minX);
            return PAD + (worldX - minX) / spanX * usableW;
        }

        double mapY(double worldY) {
            double usableH = canvasH - 2 * PAD;
            double spanY = Math.max(1, maxY - minY);
            // flip Y so bigger Y is down like screen coords
            return PAD + (worldY - minY) / spanY * usableH;
        }
    }
}