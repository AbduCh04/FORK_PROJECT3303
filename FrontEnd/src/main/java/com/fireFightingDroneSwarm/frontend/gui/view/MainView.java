package com.fireFightingDroneSwarm.frontend.gui.view;

import com.fireFightingDroneSwarm.frontend.gui.render.MapRenderer;
import com.fireFightingDroneSwarm.frontend.gui.viewmodel.MainViewModel;
import javafx.geometry.Insets;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Label;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.enums.FireIncidentStatus;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import java.util.*;
import javafx.application.Platform;
import javafx.scene.control.TextArea;

public class MainView extends BorderPane {

    private final Canvas canvas = new Canvas(950, 650);
    private final MainViewModel vm = new MainViewModel();

    private final MapRenderer renderer = new MapRenderer();

    private final Label statusLabel = new Label("Simulation not started");
    private final javafx.scene.control.Button startButton = new javafx.scene.control.Button("Run Simulation");
    private final javafx.scene.control.Button stopButton = new javafx.scene.control.Button("Stop Simulation");

    private final Label fireStatusTitle = new Label("Fire Status");
    private final Label fireStatusBody = new Label("No data");

    private final Label droneStatusTitle = new Label("Drone Status");
    private final Label droneStatusBody = new Label("No data");

    private final Label missionStatusTitle = new Label("Mission Allocation");
    private final Label missionStatusBody = new Label("No data");

    private final javafx.scene.control.Button runTestsButton = new javafx.scene.control.Button("Run All Tests");
    private final Label testOutputTitle = new Label("Test Output");
    private final TextArea testOutputArea = new TextArea();

    public MainView() {
        setPadding(new Insets(10));

        // center map
        setCenter(new StackPane(canvas));

        // right dashboard
        VBox rightPanel = new VBox(10,
                buildLegend(),
                buildFireStatusPanel(),
                buildDroneStatusPanel(),
                buildMissionStatusPanel(),
                buildTestOutputPanel()
        );
        rightPanel.setPadding(new Insets(0, 0, 0, 10));

        setRight(rightPanel);

        // simple title
        Label top = new Label("Zones / Fires / Drones");
        top.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");
        setTop(top);

        BorderPane.setMargin(top, new Insets(0,0,10,0));
        HBox controls = new HBox(12, statusLabel, startButton, stopButton, runTestsButton);
        controls.setPadding(new Insets(10, 0, 0, 0));

        stopButton.setDisable(true);

        setBottom(controls);
    }

    public void start() {
        vm.onInvalidate(() -> {
            renderer.render(canvas.getGraphicsContext2D(), canvas.getWidth(), canvas.getHeight(), vm);
            updateFireStatus();
            updateDroneStatus();
            updateMissionStatus();
        });

        startButton.setOnAction(e -> {
            statusLabel.setText("Starting simulation...");
            vm.startSimulation();
            statusLabel.setText("Simulation running");
            updateFireStatus();
            updateDroneStatus();
            updateMissionStatus();
            startButton.setDisable(true);
            stopButton.setDisable(false);
        });

        stopButton.setOnAction(e -> {
            vm.stopSimulation();
            statusLabel.setText("Simulation stopped");
            updateFireStatus();
            updateDroneStatus();
            updateMissionStatus();
            startButton.setDisable(false);
            stopButton.setDisable(true);
        });

        runTestsButton.setOnAction(e -> {
            runTestsButton.setDisable(true);
            testOutputArea.clear();
            testOutputArea.appendText("Running tests...\n");

            vm.runAllTests(
                    line -> Platform.runLater(() -> testOutputArea.appendText(line + "\n")),
                    success -> Platform.runLater(() -> {
                        testOutputArea.appendText(success
                                ? "\nTests finished successfully.\n"
                                : "\nTests finished with failures.\n");
                        runTestsButton.setDisable(false);
                    })
            );
        });
    }

    private VBox buildLegend() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(10));
        box.setPrefWidth(220);
        box.setStyle("-fx-background-color: #f6f6f6; -fx-border-color: #ddd;");

        box.getChildren().addAll(
                legendRow(Color.ORANGE, "Drone En Route"),
                legendRow(Color.DARKGREEN, "Dropping Agent"),
                legendRow(Color.PURPLE, "Returning to Base"),
                legendRow(Color.MEDIUMPURPLE, "Drone Resupply"),
                legendRow(Color.CRIMSON, "Drone Fault")
        );

        return box;
    }

    private VBox buildFireStatusPanel() {
        fireStatusTitle.setStyle("-fx-font-size: 14px; -fx-font-weight: bold;");
        fireStatusBody.setStyle("-fx-font-size: 12px;");
        fireStatusBody.setWrapText(true);

        VBox box = new VBox(6, fireStatusTitle, fireStatusBody);
        box.setPadding(new Insets(10));
        box.setStyle("-fx-background-color: #f6f6f6; -fx-border-color: #ddd;");
        return box;
    }

    private VBox buildDroneStatusPanel() {
        droneStatusTitle.setStyle("-fx-font-size: 14px; -fx-font-weight: bold;");
        droneStatusBody.setStyle("-fx-font-size: 12px;");
        droneStatusBody.setWrapText(true);

        VBox box = new VBox(6, droneStatusTitle, droneStatusBody);
        box.setPadding(new Insets(10));
        box.setStyle("-fx-background-color: #f6f6f6; -fx-border-color: #ddd;");
        return box;
    }

    private VBox buildMissionStatusPanel() {
        missionStatusTitle.setStyle("-fx-font-size: 14px; -fx-font-weight: bold;");
        missionStatusBody.setStyle("-fx-font-size: 12px;");
        missionStatusBody.setWrapText(true);

        VBox box = new VBox(6, missionStatusTitle, missionStatusBody);
        box.setPadding(new Insets(10));
        box.setStyle("-fx-background-color: #f6f6f6; -fx-border-color: #ddd;");
        return box;
    }

    private VBox buildTestOutputPanel() {
        testOutputTitle.setStyle("-fx-font-size: 14px; -fx-font-weight: bold;");
        testOutputArea.setEditable(false);
        testOutputArea.setWrapText(true);
        testOutputArea.setPrefRowCount(10);

        VBox box = new VBox(6, testOutputTitle, testOutputArea);
        box.setPadding(new Insets(10));
        box.setStyle("-fx-background-color: #f6f6f6; -fx-border-color: #ddd;");
        return box;
    }

    private void updateFireStatus() {
        List<FireIncidentSnapshot> fires = vm.getFires();

        long total = fires.size();
        long extinguished = fires.stream()
                .filter(f -> f.status() == FireIncidentStatus.EXTINGUISHED)
                .count();
        long active = total - extinguished;

        StringBuilder sb = new StringBuilder();
        sb.append("Total: ").append(total).append("\n");
        sb.append("Active: ").append(active).append("\n");
        sb.append("Extinguished: ").append(extinguished);

        for (FireIncidentSnapshot f : fires) {
            sb.append("\nF").append(f.incidentId())
                    .append(" - ").append(f.status())
                    .append(" (").append(f.severity()).append(")");
        }

        fireStatusBody.setText(sb.toString());
    }

    private void updateDroneStatus() {
        List<DroneSnapshot> drones = vm.getDrones();

        long total = drones.size();
        long idle = drones.stream().filter(d -> d.status() == DroneEnums.DroneStatus.IDLE).count();
        long enRoute = drones.stream().filter(d -> d.status() == DroneEnums.DroneStatus.EN_ROUTE).count();
        long dropping = drones.stream().filter(d -> d.status() == DroneEnums.DroneStatus.DROPPING_AGENT).count();
        long backToBase = drones.stream().filter(d -> d.status() == DroneEnums.DroneStatus.BACK_TO_BASE).count();
        long resupply = drones.stream().filter(d -> d.status() == DroneEnums.DroneStatus.RESUPPLY).count();
        long fault = drones.stream().filter(d -> d.status() == DroneEnums.DroneStatus.FAULT_DETECTED).count();

        StringBuilder sb = new StringBuilder();
        sb.append("Total: ").append(total).append("\n");
        sb.append("Idle: ").append(idle).append("\n");
        sb.append("En Route: ").append(enRoute).append("\n");
        sb.append("Dropping Agent: ").append(dropping).append("\n");
        sb.append("Back to Base: ").append(backToBase).append("\n");
        sb.append("Resupply: ").append(resupply).append("\n");
        sb.append("Fault: ").append(fault);

        droneStatusBody.setText(sb.toString());
    }

    private void updateMissionStatus() {
        List<MissionStageSnapshot> missions = vm.getMissions();

        StringBuilder sb = new StringBuilder();
        sb.append("Active Missions: ").append(missions.size());

        for (MissionStageSnapshot m : missions) {
            sb.append("\nD").append(m.droneId());

            if (m.targetLocation() != null) {
                sb.append(" -> (")
                        .append((int) m.targetLocation().x)
                        .append(", ")
                        .append((int) m.targetLocation().y)
                        .append(")");
            }
        }

        missionStatusBody.setText(sb.toString());
    }

    private HBox legendRow(Color c, String text) {
        Region swatch = new Region();
        swatch.setPrefSize(18, 18);
        swatch.setBackground(new Background(new BackgroundFill(c, CornerRadii.EMPTY, Insets.EMPTY)));
        swatch.setBorder(new Border(new BorderStroke(Color.BLACK, BorderStrokeStyle.SOLID, CornerRadii.EMPTY, BorderWidths.DEFAULT)));

        Label label = new Label(text);
        label.setStyle("-fx-font-size: 13px;");

        HBox row = new HBox(10, swatch, label);
        return row;
    }
}