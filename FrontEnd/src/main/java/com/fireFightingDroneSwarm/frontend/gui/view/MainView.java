package com.fireFightingDroneSwarm.frontend.gui.view;

import com.fireFightingDroneSwarm.frontend.gui.render.MapRenderer;
import com.fireFightingDroneSwarm.frontend.gui.viewmodel.MainViewModel;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Label;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Button;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.drone.DroneFaultType;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums;
import com.fireFightingDroneSwarm.inf.enums.FireIncidentStatus;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import java.util.*;
import javafx.application.Platform;
import javafx.scene.control.TextArea;
import javafx.scene.text.Font;
import java.io.InputStream;
import javafx.util.StringConverter;

public class MainView extends BorderPane {

    private final Canvas canvas = new Canvas(950, 650);
    private final MainViewModel vm = new MainViewModel();

    private final MapRenderer renderer = new MapRenderer();

    private final Label statusLabel = new Label("Simulation not started");
    private final Button startButton = new Button("Run Simulation");
    private final Button stopButton = new Button("Stop Simulation");

    private final ComboBox<Integer> faultDroneDropdown = new ComboBox<>();
    private final ComboBox<DroneFaultType> faultTypeDropdown = new ComboBox<>();
    private final Button injectFaultButton = new Button("Inject Fault");

    private final Label fireStatusTitle = new Label("Fire Status");
    private final Label fireStatusBody = new Label("No data");

    private final Label droneStatusTitle = new Label("Drone Status");
    private final Label droneStatusBody = new Label("No data");

    private final Label missionStatusTitle = new Label("Mission Allocation");
    private final Label missionStatusBody = new Label("No data");

    private final Button runTestsButton = new Button("Run All Tests");
    private final Label testOutputTitle = new Label("Test Output");
    private final TextArea testOutputArea = new TextArea();

    private static final String ROOT_STYLE = "-fx-background-color: linear-gradient(to bottom, #18261a, #0f1711);";
    private static final String RETRO_FONT_FAMILY = "'VT323'";
    private static final String PANEL_STYLE = "-fx-background-color: rgba(20, 28, 22, 0.88);"
            + "-fx-border-color: #4f6b50;"
            + "-fx-border-width: 1;"
            + "-fx-background-radius: 8;"
            + "-fx-border-radius: 8;";
    private static final String PANEL_TITLE_STYLE = "-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #f7d774;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";";
    private static final String PANEL_BODY_STYLE = "-fx-font-size: 12px; -fx-text-fill: #e8efe8;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";";
    private static final String CONTROL_BUTTON_STYLE = "-fx-background-color: #2f4f33;"
            + "-fx-text-fill: #f4f7f4;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-background-radius: 6;"
            + "-fx-border-color: #88a67f;"
            + "-fx-border-radius: 6;"
            + "-fx-padding: 8 14 8 14;";
    private final Font titleFont;
    private final Font uiFont;
    private final Font bodyFont;

    public MainView() {
        setPadding(new Insets(10));
        setStyle(ROOT_STYLE);
        titleFont = loadRetroFont(28);
        uiFont = loadRetroFont(18);
        bodyFont = loadRetroFont(16);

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
        rightPanel.setPrefWidth(260);

        setRight(rightPanel);

        // simple title
        Label top = new Label("firefighting drone swarm command");
        top.setFont(titleFont);
        top.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #f7d774; -fx-font-family: " + RETRO_FONT_FAMILY + ";");
        BorderPane.setAlignment(top, Pos.CENTER);
        setTop(top);

        BorderPane.setMargin(top, new Insets(0, 0, 12, 0));
        HBox controls = new HBox(
                12,
                statusLabel,
                startButton,
                stopButton,
                runTestsButton,
                faultDroneDropdown,
                faultTypeDropdown,
                injectFaultButton
        );
        controls.setAlignment(Pos.CENTER_LEFT);
        controls.setPadding(new Insets(12, 14, 12, 14));
        controls.setStyle(PANEL_STYLE);

        statusLabel.setStyle("-fx-text-fill: #f4f7f4; -fx-font-size: 13px; -fx-font-weight: bold; -fx-font-family: " + RETRO_FONT_FAMILY + ";");
        startButton.setStyle(CONTROL_BUTTON_STYLE);
        stopButton.setStyle(CONTROL_BUTTON_STYLE);
        runTestsButton.setStyle(CONTROL_BUTTON_STYLE);
        statusLabel.setFont(bodyFont);
        startButton.setFont(uiFont);
        stopButton.setFont(uiFont);
        runTestsButton.setFont(uiFont);

        for (int i = 1; i <= Constants.NUM_DRONES; i++) {
            faultDroneDropdown.getItems().add(i);
        }
        faultDroneDropdown.setPromptText("Drone ID");
        faultDroneDropdown.setPrefWidth(110);

        faultTypeDropdown.getItems().addAll(
                DroneFaultType.STUCK_MID_FLIGHT,
                DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED
        );
        faultTypeDropdown.setPromptText("Fault Type");
        faultTypeDropdown.setPrefWidth(180);

        faultTypeDropdown.setConverter(new StringConverter<>() {
            @Override
            public String toString(DroneFaultType faultType) {
                if (faultType == null) return "";
                return switch (faultType) {
                    case STUCK_MID_FLIGHT -> "Stuck Mid-Flight";
                    case NOZZLE_OR_BAY_DOOR_JAMMED -> "Nozzle/Bay Door Jammed";
                    default -> faultType.name();
                };
            }

            @Override
            public DroneFaultType fromString(String string) {
                return null;
            }
        });

        faultDroneDropdown.setStyle(CONTROL_BUTTON_STYLE);
        faultTypeDropdown.setStyle(CONTROL_BUTTON_STYLE);
        injectFaultButton.setStyle(CONTROL_BUTTON_STYLE);

        injectFaultButton.setFont(uiFont);
        injectFaultButton.setDisable(true);

        stopButton.setDisable(true);
        faultDroneDropdown.setDisable(true);
        faultTypeDropdown.setDisable(true);
        injectFaultButton.setDisable(true);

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
            injectFaultButton.setDisable(false);
            faultDroneDropdown.setDisable(false);
            faultTypeDropdown.setDisable(false);
        });

        stopButton.setOnAction(e -> {
            vm.stopSimulation();
            statusLabel.setText("Simulation stopped");
            updateFireStatus();
            updateDroneStatus();
            updateMissionStatus();
            startButton.setDisable(false);
            stopButton.setDisable(true);
            injectFaultButton.setDisable(true);
            faultDroneDropdown.setDisable(true);
            faultTypeDropdown.setDisable(true);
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

        injectFaultButton.setOnAction(e -> {
            Integer selectedDroneId = faultDroneDropdown.getValue();
            DroneFaultType selectedFaultType = faultTypeDropdown.getValue();

            if (selectedDroneId == null || selectedFaultType == null) {
                statusLabel.setText("Select a drone and fault type first");
                return;
            }

            vm.injectFault(selectedDroneId, selectedFaultType);
            statusLabel.setText("Injected " + faultTypeDropdown.getConverter().toString(selectedFaultType)
                    + " into Drone " + selectedDroneId);
        });
    }

    private VBox buildLegend() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(10));
        box.setPrefWidth(240);
        box.setStyle(PANEL_STYLE);

        Label title = new Label("Legend");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);
        box.getChildren().add(title);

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
        fireStatusTitle.setStyle(PANEL_TITLE_STYLE);
        fireStatusBody.setStyle(PANEL_BODY_STYLE);
        fireStatusBody.setWrapText(true);

        VBox box = new VBox(6, fireStatusTitle, fireStatusBody);
        box.setPadding(new Insets(10));
        box.setStyle(PANEL_STYLE);
        fireStatusTitle.setFont(uiFont);
        fireStatusBody.setFont(bodyFont);
        return box;
    }

    private VBox buildDroneStatusPanel() {
        droneStatusTitle.setStyle(PANEL_TITLE_STYLE);
        droneStatusBody.setStyle(PANEL_BODY_STYLE);
        droneStatusBody.setWrapText(true);

        VBox box = new VBox(6, droneStatusTitle, droneStatusBody);
        box.setPadding(new Insets(10));
        box.setStyle(PANEL_STYLE);
        droneStatusTitle.setFont(uiFont);
        droneStatusBody.setFont(bodyFont);
        return box;
    }

    private VBox buildMissionStatusPanel() {
        missionStatusTitle.setStyle(PANEL_TITLE_STYLE);
        missionStatusBody.setStyle(PANEL_BODY_STYLE);
        missionStatusBody.setWrapText(true);

        VBox box = new VBox(6, missionStatusTitle, missionStatusBody);
        box.setPadding(new Insets(10));
        box.setStyle(PANEL_STYLE);
        missionStatusTitle.setFont(uiFont);
        missionStatusBody.setFont(bodyFont);
        return box;
    }

    private VBox buildTestOutputPanel() {
        testOutputTitle.setStyle(PANEL_TITLE_STYLE);
        testOutputArea.setEditable(false);
        testOutputArea.setWrapText(true);
        testOutputArea.setPrefRowCount(10);
        testOutputArea.setStyle("-fx-control-inner-background: #101610; -fx-text-fill: #d8e4d8; -fx-highlight-fill: #4f6b50; -fx-font-family: " + RETRO_FONT_FAMILY + ";");
        testOutputArea.setFont(bodyFont);

        VBox box = new VBox(6, testOutputTitle, testOutputArea);
        box.setPadding(new Insets(10));
        box.setStyle(PANEL_STYLE);
        testOutputTitle.setFont(uiFont);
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

    private Font loadRetroFont(double size) {
        try (InputStream in = getClass().getResourceAsStream("/fonts/VT323-Regular.ttf")) {
            Font loaded = Font.loadFont(in, size);
            return loaded != null ? loaded : Font.font("System", size);
        } catch (Exception e) {
            return Font.font("System", size);
        }
    }

    private HBox legendRow(Color c, String text) {
        Region swatch = new Region();
        swatch.setPrefSize(18, 18);
        swatch.setBackground(new Background(new BackgroundFill(c, CornerRadii.EMPTY, Insets.EMPTY)));
        swatch.setBorder(new Border(new BorderStroke(Color.web("#d6e0d0"), BorderStrokeStyle.SOLID, CornerRadii.EMPTY, BorderWidths.DEFAULT)));

        Label label = new Label(text);
        label.setStyle("-fx-font-size: 13px; -fx-text-fill: #eef4ee; -fx-font-family: " + RETRO_FONT_FAMILY + ";");
        label.setFont(bodyFont);

        HBox row = new HBox(10, swatch, label);
        return row;
    }
}