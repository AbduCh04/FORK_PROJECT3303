package com.fireFightingDroneSwarm.frontend.gui.render;

import com.fireFightingDroneSwarm.frontend.gui.viewmodel.MainViewModel;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.drone.DroneFaultType;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.enums.FireIncidentStatus;
import com.fireFightingDroneSwarm.inf.enums.FireSeverity;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import com.fireFightingDroneSwarm.inf.zone.Zone;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import java.util.*;
import java.awt.geom.Point2D;
import javafx.scene.image.Image;
import java.util.Objects;

public class MapRenderer {

    // padding around map
    private static final double PAD = 20;

    // visual sizes
    private static final double LOW_FIRE_SIZE = 44;
    private static final double MED_FIRE_SIZE = 58;
    private static final double HIGH_FIRE_SIZE = 72;
    private static final double SMOKE_SIZE = MED_FIRE_SIZE;
    private static final double DRONE_SIZE = 42;

    private static final int WATER_SHEET_COLUMNS = 4;
    private static final int WATER_SHEET_ROWS = 3;
    private static final int WATER_FRAME_COUNT = 12;
    private static final double WATER_DROP_SIZE = 54;

    private static final long SMOKE_LINGER_MS = 2000;
    private Font mapFont;

    private final List<Image> lowFireFrames;
    private final List<Image> medFireFrames;
    private final List<Image> highFireFrames;
    private final Image mapBackground;
    private final Image droneIcon;
    private final Image faultWarningIcon;
    private final Image waterDropSheet;
    private final Image smokeGif;
    private final Map<Integer, Long> extinguishedSmokeStartTimes = new HashMap<>();
    private final Map<Integer, String> fireLabelCache = new HashMap<>();
    private final Map<Integer, String> droneLabelCache = new HashMap<>();

    private WorldBounds cachedWorldBounds;
    private List<CachedZoneRenderData> cachedZoneRenderData = List.of();
    private int cachedZoneSignature = 0;
    private double cachedCanvasWidth = -1;
    private double cachedCanvasHeight = -1;

    private final Map<Integer, Point2D.Float> scratchDronePositions = new HashMap<>();
    private final List<CachedMissionLine> cachedMissionLines = new ArrayList<>();
    private int cachedMissionSignature = 0;

    public MapRenderer() {
        this.lowFireFrames = loadFireFrames("/icons/fireAnim/low/", "fire", 30);
        this.medFireFrames = loadFireFrames("/icons/fireAnim/med/", "fire", 30);
        this.highFireFrames = loadFireFrames("/icons/fireAnim/high/", "fire", 30);
        this.droneIcon = new Image(Objects.requireNonNull(getClass().getResourceAsStream("/icons/drone.png")));
        java.io.InputStream faultWarningStream = getClass().getResourceAsStream("/icons/faultWarning.png");
        this.faultWarningIcon = faultWarningStream == null ? null : new Image(faultWarningStream);
        this.waterDropSheet = new Image(Objects.requireNonNull(getClass().getResourceAsStream("/icons/waterAnim/waterDropsheet.png")));
        this.smokeGif = new Image(Objects.requireNonNull(getClass().getResourceAsStream("/icons/smoke.gif")));
        this.mapBackground = new Image(Objects.requireNonNull(getClass().getResourceAsStream("/backgrounds/mapBackground.png")));
    }

    private List<Image> loadFireFrames(String folder, String prefix, int frameCount) {
        List<Image> frames = new ArrayList<>();

        for (int i = 1; i <= frameCount; i++) {
            String path = folder + prefix + i + ".png";
            frames.add(new Image(Objects.requireNonNull(getClass().getResourceAsStream(path))));
        }

        return frames;
    }

    private Image animatedFireFrame(List<Image> frames, long now) {
        if (frames == null || frames.isEmpty()) {
            return null;
        }

        int frameIndex = (int) ((now / 80) % frames.size());
        return frames.get(frameIndex);
    }

    public void render(GraphicsContext g, double w, double h, MainViewModel vm) {
        long now = System.currentTimeMillis();
        g.clearRect(0, 0, w, h);

        g.drawImage(mapBackground, 0, 0, w, h);

        // background grid
        drawGrid(g, w, h);

        List<Zone> zones = vm.getZones();
        if (zones.isEmpty()) {
            g.setFill(Color.BLACK);
            g.fillText("No zones loaded (sample_zone_file.csv not found?)", 20, 20);
            return;
        }

        ensureStaticRenderCache(zones, w, h);
        WorldBounds wb = cachedWorldBounds;

        // draw zones
        drawZones(g);

        // draw fires
        drawFires(g, vm.getFires(), wb, now);

        // draw mission lines under the drones
        ensureMissionLineCache(vm.getMissions(), vm.getDrones(), wb);
        drawMissionLines(g);

        // draw drones
        drawDrones(g, vm.getDrones(), wb);

        drawWaterDrops(g, vm.getDrones(), wb);
    }

    private void drawGrid(GraphicsContext g, double w, double h) {
        g.setStroke(Color.rgb(255, 255, 255, 0.22));
        g.setLineWidth(1);

        double step = 25;
        for (double x = 0; x <= w; x += step) g.strokeLine(x, 0, x, h);
        for (double y = 0; y <= h; y += step) g.strokeLine(0, y, w, y);
    }

    private void drawZones(GraphicsContext g) {
        g.setLineWidth(2);
        g.setFont(mapFont());

        for (CachedZoneRenderData zone : cachedZoneRenderData) {
            g.setStroke(Color.rgb(170, 120, 200));
            g.strokeRect(zone.rectX, zone.rectY, zone.rectW, zone.rectH);

            g.setFill(Color.rgb(0, 0, 0, 0.85));
            g.fillText(zone.label, zone.labelX + 1, zone.labelY + 1);

            g.setFill(Color.WHITE);
            g.fillText(zone.label, zone.labelX, zone.labelY);
        }
    }

    private void ensureStaticRenderCache(List<Zone> zones, double canvasW, double canvasH) {
        int zoneSignature = computeZoneSignature(zones);

        boolean cacheInvalid =
                cachedWorldBounds == null ||
                        zoneSignature != cachedZoneSignature ||
                        Double.compare(canvasW, cachedCanvasWidth) != 0 ||
                        Double.compare(canvasH, cachedCanvasHeight) != 0;

        if (!cacheInvalid) {
            return;
        }

        cachedWorldBounds = WorldBounds.fromZones(zones, canvasW, canvasH);
        cachedZoneRenderData = buildZoneRenderData(zones, cachedWorldBounds);
        cachedZoneSignature = zoneSignature;
        cachedCanvasWidth = canvasW;
        cachedCanvasHeight = canvasH;
    }

    private int computeZoneSignature(List<Zone> zones) {
        int signature = 1;
        for (Zone z : zones) {
            signature = 31 * signature + z.getId();
            signature = 31 * signature + z.getX1();
            signature = 31 * signature + z.getY1();
            signature = 31 * signature + z.getX2();
            signature = 31 * signature + z.getY2();
        }
        return signature;
    }

    private List<CachedZoneRenderData> buildZoneRenderData(List<Zone> zones, WorldBounds wb) {
        List<CachedZoneRenderData> result = new ArrayList<>(zones.size());

        for (Zone z : zones) {
            double x = wb.mapX(z.getX1());
            double y = wb.mapY(z.getY1());
            double x2 = wb.mapX(z.getX2());
            double y2 = wb.mapY(z.getY2());

            double rectX = Math.min(x, x2);
            double rectY = Math.min(y, y2);
            double rectW = Math.abs(x2 - x);
            double rectH = Math.abs(y2 - y);

            result.add(new CachedZoneRenderData(
                    rectX,
                    rectY,
                    rectW,
                    rectH,
                    rectX + 6,
                    rectY + 18,
                    "Z(" + z.getId() + ")"
            ));
        }

        return result;
    }

    private void drawFires(GraphicsContext g, List<FireIncidentSnapshot> fires, WorldBounds wb, long now) {
        g.setFont(mapFont());

        for (FireIncidentSnapshot f : fires) {
            Point2D.Float p = f.location();
            double cx = wb.mapX(p.x);
            double cy = wb.mapY(p.y);

            String fireLabel = fireLabelCache.computeIfAbsent(f.incidentId(), id -> "F" + id);

            if (f.status() == FireIncidentStatus.EXTINGUISHED) {
                long smokeStart = extinguishedSmokeStartTimes.computeIfAbsent(
                        f.incidentId(),
                        ignored -> now
                );

                if (now - smokeStart <= SMOKE_LINGER_MS) {
                    double smokeSize = SMOKE_SIZE;
                    double progress = (double) (now - smokeStart) / SMOKE_LINGER_MS;
                    double smokeAlpha = Math.max(0.0, 1.0 - progress);

                    double labelX = cx - 8;
                    double labelY = cy - smokeSize / 2 - 4;

                    g.setFill(Color.rgb(0, 0, 0, 0.85));
                    g.fillText(fireLabel, labelX + 1, labelY + 1);

                    g.setFill(Color.WHITE);
                    g.fillText(fireLabel, labelX, labelY);

                    if (smokeGif != null) {
                        double oldAlpha = g.getGlobalAlpha();
                        g.setGlobalAlpha(smokeAlpha);
                        g.drawImage(smokeGif, cx - smokeSize / 2, cy - smokeSize / 2, smokeSize, smokeSize);
                        g.setGlobalAlpha(oldAlpha);
                    }
                }

                continue;
            }

            extinguishedSmokeStartTimes.remove(f.incidentId());
            double fireSize = fireSize(f);

            double labelX = cx - 8;
            double labelY = cy - fireSize / 2 - 4;

            g.setFill(Color.rgb(0, 0, 0, 0.85));
            g.fillText(fireLabel, labelX + 1, labelY + 1);

            g.setFill(Color.WHITE);
            g.fillText(fireLabel, labelX, labelY);

            Image icon = fireFrame(f.severity(), now);
            if (icon != null) {
                g.drawImage(icon, cx - fireSize / 2, cy - fireSize / 2, fireSize, fireSize);
            }
        }
    }

    private Image fireFrame(FireSeverity severity, long now) {
        return switch (severity) {
            case LOW -> animatedFireFrame(lowFireFrames, now);
            case MODERATE -> animatedFireFrame(medFireFrames, now);
            case HIGH -> animatedFireFrame(highFireFrames, now);
        };
    }

    private double fireSize(FireIncidentSnapshot fire) {
        if (fire == null) return MED_FIRE_SIZE;
        if (fire.status() == FireIncidentStatus.EXTINGUISHED) {
            return SMOKE_SIZE;
        }

        return switch (fire.severity()) {
            case LOW -> LOW_FIRE_SIZE;
            case MODERATE -> MED_FIRE_SIZE;
            case HIGH -> HIGH_FIRE_SIZE;
        };
    }

    private void drawDrones(GraphicsContext g, List<DroneSnapshot> drones, WorldBounds wb) {
        g.setFont(mapFont());

        for (DroneSnapshot d : drones) {
            Point2D.Float p = d.location();
            double cx = wb.mapX(p.x);
            double cy = wb.mapY(p.y);

            Color fill = droneColor(d);

            g.drawImage(droneIcon, cx - DRONE_SIZE / 2, cy - DRONE_SIZE / 2, DRONE_SIZE, DRONE_SIZE);

            g.setStroke(fill);
            g.setLineWidth(2);
            g.strokeRect(cx - DRONE_SIZE / 2, cy - DRONE_SIZE / 2, DRONE_SIZE, DRONE_SIZE);

            if (d.status() == DroneEnums.DroneStatus.FAULT_DETECTED) {
                double pulseAlpha = faultPulseAlpha();
                double warningSize = 20;
                double warningX = cx + DRONE_SIZE / 2 - 10;
                double warningY = cy - DRONE_SIZE / 2 - 6;

                if (faultWarningIcon != null) {
                    double oldAlpha = g.getGlobalAlpha();
                    g.setGlobalAlpha(pulseAlpha);
                    g.drawImage(faultWarningIcon, warningX, warningY, warningSize, warningSize);
                    g.setGlobalAlpha(oldAlpha);
                } else {
                    g.setFill(Color.rgb(0, 0, 0, 0.55 * pulseAlpha));
                    g.fillOval(warningX + 1, warningY + 1, warningSize, warningSize);

                    g.setFill(Color.rgb(255, 230, 80, pulseAlpha));
                    g.fillOval(warningX, warningY, warningSize, warningSize);
                }
            }

            String droneLabel = droneLabelCache.computeIfAbsent(d.id(), id -> "D" + id);

            double labelX = cx - 8;
            double labelY = cy - DRONE_SIZE / 2 - 4;

            g.setFill(Color.rgb(0, 0, 0, 0.85));
            g.fillText(droneLabel, labelX + 1, labelY + 1);

            g.setFill(Color.WHITE);
            g.fillText(droneLabel, labelX, labelY);
        }
    }

    private double faultPulseAlpha() {
        double seconds = System.currentTimeMillis() / 1000.0;
        return 0.45 + 0.55 * Math.abs(Math.sin(seconds * 3.0));
    }

    private int currentWaterFrameIndex() {
        long now = System.currentTimeMillis();
        return (int) ((now / 70) % WATER_FRAME_COUNT);
    }

    private void drawWaterDrops(GraphicsContext g, List<DroneSnapshot> drones, WorldBounds wb) {
        if (waterDropSheet == null || drones == null || drones.isEmpty()) {
            return;
        }

        double frameWidth = waterDropSheet.getWidth() / WATER_SHEET_COLUMNS;
        double frameHeight = waterDropSheet.getHeight() / WATER_SHEET_ROWS;

        int frameIndex = currentWaterFrameIndex();
        int col = frameIndex % WATER_SHEET_COLUMNS;
        int row = frameIndex / WATER_SHEET_COLUMNS;

        double sx = col * frameWidth;
        double sy = row * frameHeight;

        for (DroneSnapshot d : drones) {
            if (d.status() != DroneEnums.DroneStatus.DROPPING_AGENT) {
                continue;
            }

            Point2D.Float p = d.location();
            double cx = wb.mapX(p.x);
            double cy = wb.mapY(p.y);

            double drawX = cx - WATER_DROP_SIZE / 2;
            double drawY = cy - WATER_DROP_SIZE / 2 + 10;

            g.drawImage(
                    waterDropSheet,
                    sx, sy, frameWidth, frameHeight,
                    drawX, drawY, WATER_DROP_SIZE, WATER_DROP_SIZE
            );
        }
    }

    private void drawMissionLines(GraphicsContext g) {
        if (cachedMissionLines.isEmpty()) {
            return;
        }

        g.setStroke(Color.STEELBLUE);
        g.setLineWidth(1.5);
        g.setLineDashes(6, 4);

        for (CachedMissionLine line : cachedMissionLines) {
            g.strokeLine(line.x1, line.y1, line.x2, line.y2);
        }

        g.setLineDashes(null);
    }

    private void ensureMissionLineCache(List<MissionStageSnapshot> missions, List<DroneSnapshot> drones, WorldBounds wb) {
        if (missions == null || drones == null || wb == null) {
            scratchDronePositions.clear();
            cachedMissionLines.clear();
            cachedMissionSignature = 0;
            return;
        }

        int missionSignature = computeMissionSignature(missions, drones, wb);

        if (missionSignature == cachedMissionSignature) {
            return;
        }

        scratchDronePositions.clear();
        for (DroneSnapshot d : drones) {
            scratchDronePositions.put(d.id(), d.location());
        }

        int lineCount = 0;
        for (MissionStageSnapshot m : missions) {
            Point2D.Float dronePos = scratchDronePositions.get(m.droneId());
            Point2D.Float target = m.targetLocation();
            if (dronePos == null || target == null) {
                continue;
            }

            double x1 = wb.mapX(dronePos.x);
            double y1 = wb.mapY(dronePos.y);
            double x2 = wb.mapX(target.x);
            double y2 = wb.mapY(target.y);

            if (lineCount < cachedMissionLines.size()) {
                cachedMissionLines.get(lineCount).set(x1, y1, x2, y2);
            } else {
                cachedMissionLines.add(new CachedMissionLine(x1, y1, x2, y2));
            }

            lineCount++;
        }

        while (cachedMissionLines.size() > lineCount) {
            cachedMissionLines.remove(cachedMissionLines.size() - 1);
        }

        cachedMissionSignature = missionSignature;
    }

    private int computeMissionSignature(List<MissionStageSnapshot> missions,
                                        List<DroneSnapshot> drones,
                                        WorldBounds wb) {
        int signature = 1;

        signature = 31 * signature + Double.hashCode(wb.minX);
        signature = 31 * signature + Double.hashCode(wb.minY);
        signature = 31 * signature + Double.hashCode(wb.maxX);
        signature = 31 * signature + Double.hashCode(wb.maxY);
        signature = 31 * signature + Double.hashCode(wb.canvasW);
        signature = 31 * signature + Double.hashCode(wb.canvasH);

        for (DroneSnapshot d : drones) {
            signature = 31 * signature + d.id();
            Point2D.Float p = d.location();
            if (p != null) {
                signature = 31 * signature + Float.hashCode(p.x);
                signature = 31 * signature + Float.hashCode(p.y);
            }
        }

        for (MissionStageSnapshot m : missions) {
            signature = 31 * signature + m.droneId();
            Point2D.Float target = m.targetLocation();
            if (target != null) {
                signature = 31 * signature + Float.hashCode(target.x);
                signature = 31 * signature + Float.hashCode(target.y);
            }
        }

        return signature;
    }

    /**
     * Mapping to legend:
     * - idle: LIGHTBLUE
     * - en route: ORANGE
     * - arrived: GOLD
     * - dropping agent: DARKGREEN
     * - back to base: PURPLE
     * - resupply: MEDIUMPURPLE
     * - stuck / arrival sensor failure: DARKORANGE
     * - nozzle / bay door jammed: RED
     * - fuel depleted: DARKRED
     * - unknown / hard / unclassified fault: BLACK
     */
    private Color droneColor(DroneSnapshot d) {
        if (d == null || d.status() == null) return Color.LIGHTBLUE;

        if (d.status() == DroneEnums.DroneStatus.FAULT_DETECTED) {
            DroneFaultType detectedFaultType = d.detectedFaultType();

            if (detectedFaultType == null) {
                return Color.BLACK;
            }

            return switch (detectedFaultType) {
                case NOZZLE_OR_BAY_DOOR_JAMMED -> Color.RED;
                case STUCK_MID_FLIGHT, ARRIVAL_SENSOR_FAILURE -> Color.DARKORANGE;
                case FUEL_DEPLETED -> Color.DARKRED;
                case UNKNOWN -> Color.BLACK;
            };
        }

        return switch (d.status()) {
            case IDLE -> Color.LIGHTBLUE;
            case EN_ROUTE -> Color.ORANGE;
            case ARRIVED -> Color.GOLD;
            case DROPPING_AGENT -> Color.DARKGREEN;
            case BACK_TO_BASE -> Color.PURPLE;
            case RESUPPLY -> Color.MEDIUMPURPLE;
            default -> Color.GRAY;
        };
    }

    private static class CachedZoneRenderData {
        final double rectX;
        final double rectY;
        final double rectW;
        final double rectH;
        final double labelX;
        final double labelY;
        final String label;

        private CachedZoneRenderData(double rectX, double rectY, double rectW, double rectH,
                                     double labelX, double labelY, String label) {
            this.rectX = rectX;
            this.rectY = rectY;
            this.rectW = rectW;
            this.rectH = rectH;
            this.labelX = labelX;
            this.labelY = labelY;
            this.label = label;
        }
    }

    private static class CachedMissionLine {
        double x1;
        double y1;
        double x2;
        double y2;

        private CachedMissionLine(double x1, double y1, double x2, double y2) {
            set(x1, y1, x2, y2);
        }

        private void set(double x1, double y1, double x2, double y2) {
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
        }
    }

    private Font mapFont() {
        if (mapFont == null) {
            mapFont = Font.font("VT323", 16);
        }
        return mapFont;
    }

    // map meters -> pixels
    private static class WorldBounds {
        final double minX, minY, maxX, maxY;
        final double canvasW, canvasH;

        private WorldBounds(double minX, double minY, double maxX, double maxY, double canvasW, double canvasH) {
            this.minX = minX; this.minY = minY; this.maxX = maxX; this.maxY = maxY;
            this.canvasW = canvasW; this.canvasH = canvasH;
        }

        static WorldBounds fromZones(List<Zone> zones, double canvasW, double canvasH) {
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;

            for (Zone z : zones) {
                minX = Math.min(minX, Math.min(z.getX1(), z.getX2()));
                minY = Math.min(minY, Math.min(z.getY1(), z.getY2()));
                maxX = Math.max(maxX, Math.max(z.getX1(), z.getX2()));
                maxY = Math.max(maxY, Math.max(z.getY1(), z.getY2()));
            }
            return new WorldBounds(minX, minY, maxX, maxY, canvasW, canvasH);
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