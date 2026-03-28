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
import com.fireFightingDroneSwarm.inf.enums.FireSeverity;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import java.util.*;
import javafx.application.Platform;
import javafx.scene.control.TextArea;
import javafx.scene.control.ListCell;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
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
    private final TextArea testOutputFocusArea = new TextArea();

    private final ComboBox<FocusMode> focusModeDropdown = new ComboBox<>();
    private final StackPane contentArea = new StackPane();
    private VBox overviewPane;
    private VBox droneDetailPane;
    private VBox fireDetailPane;
    private VBox testOutputFocusPane;

    private final ComboBox<Integer> droneDetailDropdown = new ComboBox<>();
    private final Region droneDetailStatusSwatch = new Region();
    private final Label droneDetailStatusLabel = new Label("No drone selected");
    private final Label droneDetailBody = new Label("No drone selected");

    private final ComboBox<Integer> fireDetailDropdown = new ComboBox<>();
    private final Region fireDetailStatusSwatch = new Region();
    private final Label fireDetailStatusLabel = new Label("No fire selected");
    private final Label fireDetailBody = new Label("No fire selected");
    private final ImageView fireDetailIconView = new ImageView();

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
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 8 14 8 14;"
            + "-fx-cursor: hand;";
    private static final String CONTROL_BUTTON_HOVER_STYLE = "-fx-background-color: #3d6842;"
            + "-fx-text-fill: #f4f7f4;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 8 14 8 14;"
            + "-fx-cursor: hand;";
    private static final String CONTROL_BUTTON_PRESSED_STYLE = "-fx-background-color: #4b7a51;"
            + "-fx-text-fill: #f4f7f4;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 8 14 8 14;"
            + "-fx-cursor: hand;";
    private static final String CONTROL_BUTTON_DISABLED_STYLE = "-fx-background-color: #233125;"
            + "-fx-text-fill: #aab5aa;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 8 14 8 14;";
    private static final String CONTROL_COMBO_STYLE = "-fx-background-color: #2f4f33;"
            + "-fx-text-fill: #f4f7f4;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 0 10 0 10;"
            + "-fx-cursor: hand;";
    private static final String CONTROL_COMBO_HOVER_STYLE = "-fx-background-color: #3d6842;"
            + "-fx-text-fill: #f4f7f4;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 0 10 0 10;"
            + "-fx-cursor: hand;";
    private static final String CONTROL_COMBO_PRESSED_STYLE = "-fx-background-color: #4b7a51;"
            + "-fx-text-fill: #f4f7f4;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 0 10 0 10;"
            + "-fx-cursor: hand;";
    private static final String CONTROL_COMBO_DISABLED_STYLE = "-fx-background-color: #233125;"
            + "-fx-text-fill: #aab5aa;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 0 10 0 10;";
    private final Font titleFont;
    private final Font uiFont;
    private final Font bodyFont;

    private enum FocusMode {
        OVERVIEW,
        DRONE_DETAIL,
        FIRE_DETAIL,
        TEST_OUTPUT
    }

    public MainView() {
        setPadding(new Insets(10));
        setStyle(ROOT_STYLE);
        titleFont = loadRetroFont(28);
        uiFont = loadRetroFont(18);
        bodyFont = loadRetroFont(16);

        // center map
        setCenter(new StackPane(canvas));

        overviewPane = buildOverviewPane();
        droneDetailPane = buildDroneDetailPane();
        fireDetailPane = buildFireDetailPane();
        testOutputFocusPane = buildTestOutputFocusPane();

        contentArea.getChildren().add(overviewPane);

        VBox rightPanel = new VBox(
                8,
                buildFocusModeBar(),
                contentArea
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

        statusLabel.setStyle("-fx-text-fill: #f4f7f4; -fx-font-size: 16px; -fx-font-weight: bold; -fx-font-family: " + RETRO_FONT_FAMILY + ";");
        statusLabel.setFont(bodyFont);
        styleButton(startButton);
        styleButton(stopButton);
        styleButton(runTestsButton);
        // startButton.setFont(uiFont);
        // stopButton.setFont(uiFont);
        // runTestsButton.setFont(uiFont);

        for (int i = 1; i <= Constants.NUM_DRONES; i++) {
            faultDroneDropdown.getItems().add(i);
        }
        faultDroneDropdown.setPromptText("Drone ID");
        faultDroneDropdown.setPrefWidth(110);
        faultDroneDropdown.setMinWidth(110);
        faultDroneDropdown.setMaxWidth(110);

        faultTypeDropdown.getItems().addAll(
                DroneFaultType.STUCK_MID_FLIGHT,
                DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED
        );
        faultTypeDropdown.setPromptText("Fault Type");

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

        faultTypeDropdown.valueProperty().addListener((obs, oldValue, newValue) -> updateFaultTypeDropdownWidth());
        updateFaultTypeDropdownWidth();

        focusModeDropdown.getItems().addAll(FocusMode.values());
        focusModeDropdown.setPromptText("Focus Mode");
        focusModeDropdown.setValue(FocusMode.OVERVIEW);
        focusModeDropdown.setPrefWidth(170);
        focusModeDropdown.setMinWidth(170);
        focusModeDropdown.setMaxWidth(170);
        focusModeDropdown.setConverter(new StringConverter<>() {
            @Override
            public String toString(FocusMode mode) {
                if (mode == null) return "";
                return switch (mode) {
                    case OVERVIEW -> "Overview";
                    case DRONE_DETAIL -> "Drone Details";
                    case FIRE_DETAIL -> "Fire Details";
                    case TEST_OUTPUT -> "Test Output";
                };
            }

            @Override
            public FocusMode fromString(String string) {
                return null;
            }
        });
        focusModeDropdown.valueProperty().addListener((obs, oldValue, newValue) -> {
            if (newValue != null) {
                switchMode(newValue);
            }
        });

        for (int i = 1; i <= Constants.NUM_DRONES; i++) {
            droneDetailDropdown.getItems().add(i);
        }
        droneDetailDropdown.setPromptText("Drone ID");
        droneDetailDropdown.setPrefWidth(110);
        droneDetailDropdown.setMinWidth(110);
        droneDetailDropdown.setMaxWidth(110);
        if (!droneDetailDropdown.getItems().isEmpty()) {
            droneDetailDropdown.setValue(droneDetailDropdown.getItems().get(0));
        }
        droneDetailDropdown.valueProperty().addListener((obs, oldValue, newValue) -> updateDroneDetailPanel());

        fireDetailDropdown.setPromptText("Incident ID");
        fireDetailDropdown.setPrefWidth(120);
        fireDetailDropdown.setMinWidth(120);
        fireDetailDropdown.setMaxWidth(120);
        fireDetailDropdown.valueProperty().addListener((obs, oldValue, newValue) -> updateFireDetailPanel());

        styleComboBox(faultDroneDropdown);
        styleComboBox(faultTypeDropdown);
        styleButton(injectFaultButton);
        styleComboBox(focusModeDropdown);
        styleComboBox(droneDetailDropdown);
        styleComboBox(fireDetailDropdown);

        // injectFaultButton.setFont(uiFont);
        injectFaultButton.setDisable(true);
        injectFaultButton.setMinWidth(130);
        injectFaultButton.setPrefWidth(130);
        injectFaultButton.setMaxWidth(130);

        stopButton.setDisable(true);
        faultDroneDropdown.setDisable(true);
        faultTypeDropdown.setDisable(true);
        injectFaultButton.setDisable(true);

        syncControlHoverStates();
        setBottom(controls);
    }

    public void start() {
        vm.onInvalidate(() -> {
            renderer.render(canvas.getGraphicsContext2D(), canvas.getWidth(), canvas.getHeight(), vm);
            updateFireStatus();
            updateDroneStatus();
            updateDroneDetailPanel();
            updateFireDetailPanel();
            updateMissionStatus();
        });

        startButton.setOnAction(e -> {
            statusLabel.setText("Starting simulation...");
            vm.startSimulation();
            statusLabel.setText("Simulation running");
            updateFireStatus();
            updateDroneStatus();
            updateDroneDetailPanel();
            updateFireDetailPanel();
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
            updateDroneDetailPanel();
            updateFireDetailPanel();
            updateMissionStatus();
            startButton.setDisable(false);
            stopButton.setDisable(true);
            injectFaultButton.setDisable(true);
            faultDroneDropdown.setDisable(true);
            faultTypeDropdown.setDisable(true);
        });

        runTestsButton.setOnAction(e -> {
            runTestsButton.setDisable(true);
            clearTestOutput();
            appendTestOutput("Running tests...\n");

            vm.runAllTests(
                    line -> Platform.runLater(() -> appendTestOutput(line + "\n")),
                    success -> Platform.runLater(() -> {
                        appendTestOutput(success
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

    private HBox buildFocusModeBar() {
        Label modeLabel = new Label("Focus");
        modeLabel.setStyle(PANEL_TITLE_STYLE);
        modeLabel.setFont(uiFont);

        HBox row = new HBox(8, modeLabel, focusModeDropdown);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(10));
        row.setStyle(PANEL_STYLE);
        return row;
    }

    private VBox buildOverviewPane() {
        return new VBox(
                10,
                buildLegend(),
                buildFireStatusPanel(),
                buildDroneStatusPanel(),
                buildMissionStatusPanel(),
                buildTestOutputPanel()
        );
    }

    private VBox buildDroneDetailPane() {
        Label title = new Label("Drone Details");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);

        Label selectorLabel = new Label("Drone");
        selectorLabel.setStyle(PANEL_BODY_STYLE);
        selectorLabel.setFont(bodyFont);

        HBox selectorRow = new HBox(8, selectorLabel, droneDetailDropdown);
        selectorRow.setAlignment(Pos.CENTER_LEFT);

        droneDetailStatusSwatch.setMinSize(18, 18);
        droneDetailStatusSwatch.setPrefSize(18, 18);
        droneDetailStatusSwatch.setMaxSize(18, 18);
        droneDetailStatusSwatch.setBorder(new Border(new BorderStroke(
                Color.web("#d6e0d0"),
                BorderStrokeStyle.SOLID,
                CornerRadii.EMPTY,
                BorderWidths.DEFAULT
        )));

        droneDetailStatusLabel.setStyle(PANEL_BODY_STYLE);
        droneDetailStatusLabel.setFont(bodyFont);

        HBox statusRow = new HBox(10, droneDetailStatusSwatch, droneDetailStatusLabel);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        droneDetailBody.setStyle(PANEL_BODY_STYLE);
        droneDetailBody.setFont(bodyFont);
        droneDetailBody.setWrapText(true);

        VBox box = new VBox(
                10,
                title,
                selectorRow,
                statusRow,
                droneDetailBody,
                buildDroneDetailLegendPanel()
        );
        box.setPadding(new Insets(10));
        box.setStyle(PANEL_STYLE);
        return box;
    }

    private VBox buildDroneDetailLegendPanel() {
        Label title = new Label("Status Color Key");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);

        VBox legendBox = new VBox(
                6,
                title,
                legendRow(Color.LIGHTBLUE, "Idle"),
                legendRow(Color.ORANGE, "En Route"),
                legendRow(Color.GOLD, "Arrived"),
                legendRow(Color.DARKGREEN, "Dropping Agent"),
                legendRow(Color.PURPLE, "Back to Base"),
                legendRow(Color.MEDIUMPURPLE, "Resupply"),
                legendRow(Color.DARKORANGE, "Stuck / Sensor Fault"),
                legendRow(Color.RED, "Nozzle / Bay Door Jammed"),
                legendRow(Color.BLACK, "Unknown / Hard Fault"),
                legendRow(Color.DIMGRAY, "Shutdown")
        );

        legendBox.setPadding(new Insets(10));
        legendBox.setStyle(PANEL_STYLE);

        return legendBox;
    }

    private VBox buildFireDetailPane() {
        Label title = new Label("Fire Details");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);

        Label selectorLabel = new Label("Incident");
        selectorLabel.setStyle(PANEL_BODY_STYLE);
        selectorLabel.setFont(bodyFont);

        HBox selectorRow = new HBox(8, selectorLabel, fireDetailDropdown);
        selectorRow.setAlignment(Pos.CENTER_LEFT);

        /*
        fireDetailStatusSwatch.setMinSize(18, 18);
        fireDetailStatusSwatch.setPrefSize(18, 18);
        fireDetailStatusSwatch.setMaxSize(18, 18);
        fireDetailStatusSwatch.setBorder(new Border(new BorderStroke(
                Color.web("#d6e0d0"),
                BorderStrokeStyle.SOLID,
                CornerRadii.EMPTY,
                BorderWidths.DEFAULT
        )));
         */

        fireDetailStatusLabel.setStyle(PANEL_BODY_STYLE);
        fireDetailStatusLabel.setFont(bodyFont);

        fireDetailIconView.setFitWidth(24);
        fireDetailIconView.setFitHeight(24);
        fireDetailIconView.setPreserveRatio(true);

        HBox statusRow = new HBox(10, fireDetailIconView, fireDetailStatusLabel);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        fireDetailBody.setStyle(PANEL_BODY_STYLE);
        fireDetailBody.setFont(bodyFont);
        fireDetailBody.setWrapText(true);

        VBox box = new VBox(10, title, selectorRow, statusRow, fireDetailBody, buildFireDetailLegendPanel());
        box.setPadding(new Insets(10));
        box.setStyle(PANEL_STYLE);
        return box;
    }

    private VBox buildFireDetailLegendPanel() {
        Label title = new Label("Fire State Key");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);

        VBox legendBox = new VBox(
                6,
                title,
                iconLegendRow("/icons/lowSevFire.png", "Low Severity"),
                iconLegendRow("/icons/medSevFire.png", "Moderate Severity"),
                iconLegendRow("/icons/highSevFire.png", "High Severity"),
                iconLegendRow("/icons/smoke.png", "Extinguished")
        );

        legendBox.setPadding(new Insets(10));
        legendBox.setStyle(PANEL_STYLE);

        return legendBox;
    }

    private Color fireDetailColor(FireIncidentSnapshot fire) {
        if (fire == null) return Color.GRAY;
        if (fire.status() == FireIncidentStatus.EXTINGUISHED) {
            return Color.DIMGRAY;
        }

        return switch (fire.severity()) {
            case LOW -> Color.GOLD;
            case MODERATE -> Color.ORANGERED;
            case HIGH -> Color.CRIMSON;
        };
    }

    private String formatFireStatus(FireIncidentStatus status) {
        if (status == null) return "Unknown";

        return switch (status) {
            case NEW -> "New";
            case REPORTED -> "Reported";
            case DRONE_REQUESTED -> "Drone Requested";
            case DRONE_ARRIVED -> "Drone Arrived";
            case EXTINGUISHING -> "Extinguishing";
            case EXTINGUISHED -> "Extinguished";
            case FAULT -> "Fault";
        };
    }

    private String formatFireSeverity(FireSeverity severity) {
        if (severity == null) return "Unknown";

        return switch (severity) {
            case LOW -> "Low";
            case MODERATE -> "Moderate";
            case HIGH -> "High";
        };
    }

    private void syncFireDetailDropdownItems() {
        List<Integer> incidentIds = vm.getFires().stream()
                .map(FireIncidentSnapshot::incidentId)
                .sorted()
                .toList();

        Integer currentSelection = fireDetailDropdown.getValue();
        if (!fireDetailDropdown.getItems().equals(incidentIds)) {
            fireDetailDropdown.getItems().setAll(incidentIds);
        }

        if (incidentIds.isEmpty()) {
            fireDetailDropdown.setValue(null);
            return;
        }

        if (currentSelection == null || !incidentIds.contains(currentSelection)) {
            fireDetailDropdown.setValue(incidentIds.get(0));
        }
    }

    private void updateFireDetailPanel() {
        syncFireDetailDropdownItems();

        Integer selectedIncidentId = fireDetailDropdown.getValue();
        if (selectedIncidentId == null) {
            fireDetailStatusLabel.setText("No fire selected");
            fireDetailBody.setText("No live fire snapshot is currently available.");
            fireDetailIconView.setImage(null);
            return;
        }

        Optional<FireIncidentSnapshot> selectedFire = vm.getFires().stream()
                .filter(f -> f.incidentId() == selectedIncidentId)
                .findFirst();

        if (selectedFire.isEmpty()) {
            fireDetailStatusLabel.setText("Incident " + selectedIncidentId + " unavailable");
            fireDetailBody.setText("No live snapshot is currently available for this incident.");
            fireDetailIconView.setImage(null);
            return;
        }

        FireIncidentSnapshot fire = selectedFire.get();
        // Color stateColor = fireDetailColor(fire);
        fireDetailStatusLabel.setText("Incident " + fire.incidentId() + " — " + formatFireStatus(fire.status()));

        String iconPath = fire.status() == FireIncidentStatus.EXTINGUISHED
                ? "/icons/smoke.png"
                : switch (fire.severity()) {
            case LOW -> "/icons/lowSevFire.png";
            case MODERATE -> "/icons/medSevFire.png";
            case HIGH -> "/icons/highSevFire.png";
        };

        InputStream fireIconStream = getClass().getResourceAsStream(iconPath);
        if (fireIconStream == null) {
            throw new IllegalStateException("Missing fire detail icon resource: " + iconPath);
        }
        fireDetailIconView.setImage(new Image(fireIconStream));

        StringBuilder sb = new StringBuilder();
        sb.append("Status: ").append(formatFireStatus(fire.status())).append("\n");
        sb.append("Severity: ").append(formatFireSeverity(fire.severity())).append("\n");
        sb.append("Icon: ").append(iconPath).append("\n");
        sb.append("Incident ID: ").append(fire.incidentId());

        fireDetailBody.setText(sb.toString());
    }

    private Color droneDetailColor(DroneSnapshot drone) {
        if (drone == null || drone.status() == null) return Color.LIGHTBLUE;

        if (drone.status() == DroneEnums.DroneStatus.FAULT_DETECTED) {
            DroneFaultType detectedFaultType = drone.detectedFaultType();
            if (detectedFaultType == null) {
                return Color.BLACK;
            }

            return switch (detectedFaultType) {
                case NOZZLE_OR_BAY_DOOR_JAMMED -> Color.RED;
                case STUCK_MID_FLIGHT, ARRIVAL_SENSOR_FAILURE -> Color.DARKORANGE;
                case UNKNOWN -> Color.BLACK;
            };
        }

        return switch (drone.status()) {
            case IDLE -> Color.LIGHTBLUE;
            case EN_ROUTE -> Color.ORANGE;
            case ARRIVED -> Color.GOLD;
            case DROPPING_AGENT -> Color.DARKGREEN;
            case BACK_TO_BASE -> Color.PURPLE;
            case RESUPPLY -> Color.MEDIUMPURPLE;
            case SHUTDOWN -> Color.DIMGRAY;
            default -> Color.GRAY;
        };
    }

    private String formatDroneStatus(DroneEnums.DroneStatus status) {
        if (status == null) return "Unknown";

        return switch (status) {
            case IDLE -> "Idle";
            case EN_ROUTE -> "En Route";
            case ARRIVED -> "Arrived";
            case DROPPING_AGENT -> "Dropping Agent";
            case BACK_TO_BASE -> "Back to Base";
            case RESUPPLY -> "Resupply";
            case FAULT_DETECTED -> "Fault Detected";
            case SHUTDOWN -> "Shutdown";
        };
    }

    private void updateDroneDetailPanel() {
        Integer selectedDroneId = droneDetailDropdown.getValue();
        if (selectedDroneId == null) {
            droneDetailStatusLabel.setText("No drone selected");
            droneDetailBody.setText("Select a drone to inspect its live details.");
            droneDetailStatusSwatch.setBackground(new Background(new BackgroundFill(Color.TRANSPARENT, CornerRadii.EMPTY, Insets.EMPTY)));
            return;
        }

        Optional<DroneSnapshot> selectedDrone = vm.getDrones().stream()
                .filter(d -> d.id() == selectedDroneId)
                .findFirst();

        if (selectedDrone.isEmpty()) {
            droneDetailStatusLabel.setText("Drone " + selectedDroneId + " unavailable");
            droneDetailBody.setText("No live snapshot is currently available for this drone.");
            droneDetailStatusSwatch.setBackground(new Background(new BackgroundFill(Color.GRAY, CornerRadii.EMPTY, Insets.EMPTY)));
            return;
        }

        DroneSnapshot drone = selectedDrone.get();
        Color stateColor = droneDetailColor(drone);
        droneDetailStatusSwatch.setBackground(new Background(new BackgroundFill(stateColor, CornerRadii.EMPTY, Insets.EMPTY)));
        droneDetailStatusLabel.setText("Drone " + drone.id() + " — " + formatDroneStatus(drone.status()));

        String locationText = drone.location() == null
                ? "Unknown"
                : "(" + (int) drone.location().x + ", " + (int) drone.location().y + ")";
        String faultText = drone.status() == DroneEnums.DroneStatus.FAULT_DETECTED
                ? formatFaultType(drone.detectedFaultType())
                : "None";

        StringBuilder sb = new StringBuilder();
        sb.append("Status: ").append(formatDroneStatus(drone.status())).append("\n");
        sb.append("Fault: ").append(faultText).append("\n");
        sb.append("Location: ").append(locationText).append("\n");
        sb.append("Nozzle: ").append(drone.nozzleState()).append("\n");
        sb.append("Fuel: ").append(String.format(Locale.US, "%.1f", drone.fuelLevel())).append("\n");
        sb.append("Agent Tank: ").append(String.format(Locale.US, "%.1f", drone.agentTankLevel())).append("\n");
        sb.append("Speed: ").append(String.format(Locale.US, "%.1f", drone.speed())).append("\n");
        sb.append("Arrived: ").append(drone.isArrived()).append("\n");
        sb.append("Extinguishing: ").append(drone.isExtinguishing());

        droneDetailBody.setText(sb.toString());
    }

    private VBox buildPlaceholderPanel(String titleText, String bodyText) {
        Label title = new Label(titleText);
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);

        Label body = new Label(bodyText);
        body.setStyle(PANEL_BODY_STYLE);
        body.setFont(bodyFont);
        body.setWrapText(true);

        VBox box = new VBox(10, title, body);
        box.setPadding(new Insets(10));
        box.setStyle(PANEL_STYLE);
        return box;
    }

    private void switchMode(FocusMode mode) {
        if (mode == null) {
            contentArea.getChildren().setAll(overviewPane);
            return;
        }

        switch (mode) {
            case OVERVIEW -> contentArea.getChildren().setAll(overviewPane);
            case DRONE_DETAIL -> {
                updateDroneDetailPanel();
                contentArea.getChildren().setAll(droneDetailPane);
            }
            case FIRE_DETAIL -> {
                updateFireDetailPanel();
                contentArea.getChildren().setAll(fireDetailPane);
            }
            case TEST_OUTPUT -> contentArea.getChildren().setAll(testOutputFocusPane);
        }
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
                legendRow(Color.DARKORANGE, "Stuck / Sensor Fault"),
                legendRow(Color.RED, "Nozzle / Bay Door Jammed"),
                legendRow(Color.BLACK, "Unknown / Hard Fault")
        );

        return box;
    }

    private void updateFaultTypeDropdownWidth() {
        String displayText;
        if (faultTypeDropdown.getValue() != null && faultTypeDropdown.getConverter() != null) {
            displayText = faultTypeDropdown.getConverter().toString(faultTypeDropdown.getValue());
        } else {
            displayText = faultTypeDropdown.getPromptText();
        }

        Text text = new Text(displayText == null ? "" : displayText);
        text.setFont(uiFont);

        double computedWidth = text.getLayoutBounds().getWidth() + 120;
        double clampedWidth = Math.max(220, computedWidth);

        faultTypeDropdown.setMinWidth(clampedWidth);
        faultTypeDropdown.setPrefWidth(clampedWidth);
        faultTypeDropdown.setMaxWidth(clampedWidth);
    }

    private void styleButton(Button button) {
        button.setMinHeight(42);
        button.setPrefHeight(42);
        button.setMaxHeight(42);
        button.setStyle(button.isDisabled() ? CONTROL_BUTTON_DISABLED_STYLE : CONTROL_BUTTON_STYLE);

        button.disabledProperty().addListener((obs, wasDisabled, isDisabled) -> {
            button.setStyle(isDisabled ? CONTROL_BUTTON_DISABLED_STYLE : CONTROL_BUTTON_STYLE);
        });

        button.setOnMouseEntered(e -> {
            if (!button.isDisabled()) {
                button.setStyle(CONTROL_BUTTON_HOVER_STYLE);
            }
        });
        button.setOnMouseExited(e -> {
            if (!button.isDisabled()) {
                button.setStyle(CONTROL_BUTTON_STYLE);
            }
        });
        button.setOnMousePressed(e -> {
            if (!button.isDisabled()) {
                button.setStyle(CONTROL_BUTTON_PRESSED_STYLE);
            }
        });
        button.setOnMouseReleased(e -> {
            if (!button.isDisabled()) {
                button.setStyle(button.isHover() ? CONTROL_BUTTON_HOVER_STYLE : CONTROL_BUTTON_STYLE);
            }
        });
    }

    private <T> void styleComboBox(ComboBox<T> comboBox) {
        comboBox.setMinHeight(42);
        comboBox.setPrefHeight(42);
        comboBox.setMaxHeight(42);
        comboBox.setStyle(comboBox.isDisabled() ? CONTROL_COMBO_DISABLED_STYLE : CONTROL_COMBO_STYLE);

        comboBox.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) {
                    setText(null);
                } else if (item == null) {
                    setText(comboBox.getPromptText());
                } else if (comboBox.getConverter() != null) {
                    setText(comboBox.getConverter().toString(item));
                } else {
                    setText(String.valueOf(item));
                }
                setFont(uiFont);
                setStyle("-fx-text-fill: #f4f7f4; -fx-font-family: " + RETRO_FONT_FAMILY + "; -fx-font-size: 18px;");
            }
        });

        comboBox.setCellFactory(cb -> new ListCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else if (comboBox.getConverter() != null) {
                    setText(comboBox.getConverter().toString(item));
                } else {
                    setText(String.valueOf(item));
                }
                setFont(uiFont);
                setStyle("-fx-background-color: #1a261b; -fx-text-fill: #f4f7f4; -fx-font-family: " + RETRO_FONT_FAMILY + "; -fx-font-size: 18px;");
            }
        });

        comboBox.disabledProperty().addListener((obs, wasDisabled, isDisabled) -> {
            comboBox.setStyle(isDisabled ? CONTROL_COMBO_DISABLED_STYLE : CONTROL_COMBO_STYLE);
        });

        comboBox.setOnMouseEntered(e -> {
            if (!comboBox.isDisabled()) {
                comboBox.setStyle(CONTROL_COMBO_HOVER_STYLE);
            }
        });
        comboBox.setOnMouseExited(e -> {
            if (!comboBox.isDisabled()) {
                comboBox.setStyle(CONTROL_COMBO_STYLE);
            }
        });
        comboBox.setOnMousePressed(e -> {
            if (!comboBox.isDisabled()) {
                comboBox.setStyle(CONTROL_COMBO_PRESSED_STYLE);
            }
        });
        comboBox.setOnMouseReleased(e -> {
            if (!comboBox.isDisabled()) {
                comboBox.setStyle(comboBox.isHover() ? CONTROL_COMBO_HOVER_STYLE : CONTROL_COMBO_STYLE);
            }
        });
    }

    private void syncControlHoverStates() {
        styleButton(startButton);
        styleButton(stopButton);
        styleButton(runTestsButton);
        styleButton(injectFaultButton);
        styleComboBox(faultDroneDropdown);
        styleComboBox(faultTypeDropdown);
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

    private VBox buildTestOutputFocusPane() {
        // CHANGED: Phase 4 dedicated full-height test-output focus pane.
        Label title = new Label("Test Output Focus");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);

        testOutputFocusArea.setEditable(false);
        testOutputFocusArea.setWrapText(true);
        testOutputFocusArea.setPrefRowCount(24);
        testOutputFocusArea.setStyle("-fx-control-inner-background: #101610; -fx-text-fill: #d8e4d8; -fx-highlight-fill: #4f6b50; -fx-font-family: " + RETRO_FONT_FAMILY + ";");
        testOutputFocusArea.setFont(bodyFont);
        VBox.setVgrow(testOutputFocusArea, Priority.ALWAYS);

        VBox box = new VBox(8, title, testOutputFocusArea);
        box.setPadding(new Insets(10));
        box.setStyle(PANEL_STYLE);
        VBox.setVgrow(box, Priority.ALWAYS);
        return box;
    }

    private void clearTestOutput() {
        // CHANGED: keep overview and focus-mode test output panes in sync.
        testOutputArea.clear();
        testOutputFocusArea.clear();
    }

    private void appendTestOutput(String text) {
        // CHANGED: keep overview and focus-mode test output panes in sync.
        testOutputArea.appendText(text);
        testOutputFocusArea.appendText(text);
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

    private String formatFaultType(DroneFaultType faultType) {
        if (faultType == null) return "Unknown";

        return switch (faultType) {
            case STUCK_MID_FLIGHT -> "Stuck Mid-Flight";
            case ARRIVAL_SENSOR_FAILURE -> "Arrival Sensor Failure";
            case NOZZLE_OR_BAY_DOOR_JAMMED -> "Nozzle / Bay Door Jammed";
            case UNKNOWN -> "Unknown";
        };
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
        drones.stream()
                .filter(d -> d.status() == DroneEnums.DroneStatus.FAULT_DETECTED)
                .sorted(Comparator.comparingInt(DroneSnapshot::id))
                .forEach(d -> sb.append("\n  Drone ")
                        .append(d.id())
                        .append(": ")
                        .append(formatFaultType(d.detectedFaultType())));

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

    private HBox iconLegendRow(String iconPath, String labelText) {
        InputStream stream = getClass().getResourceAsStream(iconPath);
        if (stream == null) {
            throw new IllegalStateException("Missing icon resource: " + iconPath);
        }

        ImageView icon = new ImageView(new Image(stream));
        icon.setFitWidth(18);
        icon.setFitHeight(18);

        Label label = new Label(labelText);
        label.setStyle(PANEL_BODY_STYLE);
        label.setFont(bodyFont);

        HBox row = new HBox(8, icon, label);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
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