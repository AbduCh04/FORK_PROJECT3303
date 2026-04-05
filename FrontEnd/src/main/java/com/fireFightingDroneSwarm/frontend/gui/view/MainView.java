package com.fireFightingDroneSwarm.frontend.gui.view;

import com.fireFightingDroneSwarm.frontend.gui.render.MapRenderer;
import com.fireFightingDroneSwarm.frontend.gui.viewmodel.MainViewModel;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.stage.FileChooser;
import javafx.scene.control.*;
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
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import java.io.InputStream;
import java.io.File;
import java.io.IOException;
import javafx.util.StringConverter;

public class MainView extends BorderPane {

    private static final double FRAME_WIDTH = 950;
    private static final double FRAME_HEIGHT = 650;

    private static final double MAP_INSET_TOP = 40;
    private static final double MAP_INSET_RIGHT = 36;
    private static final double MAP_INSET_BOTTOM = 32;
    private static final double MAP_INSET_LEFT = 36;

    private final Canvas canvas = new Canvas(
            FRAME_WIDTH - MAP_INSET_LEFT - MAP_INSET_RIGHT,
            FRAME_HEIGHT - MAP_INSET_TOP - MAP_INSET_BOTTOM
    );
    private final MainViewModel vm = new MainViewModel();

    private final MapRenderer renderer = new MapRenderer();

    private final Label statusLabel = new Label("simulation not started");
    private final Button startButton = new Button("run simulation");
    private final Button stopButton = new Button("stop simulation");

    private final ComboBox<Integer> faultDroneDropdown = new ComboBox<>();
    private final ComboBox<DroneFaultType> faultTypeDropdown = new ComboBox<>();
    private final Button injectFaultButton = new Button("inject fault");

    private final Label fireStatusTitle = new Label("fire status");
    private final Label fireStatusBody = new Label("no data");

    private final Label droneStatusTitle = new Label("drone status");
    private final Label droneStatusBody = new Label("no data");

    private final Label missionStatusTitle = new Label("mission allocation");
    private final Label missionStatusBody = new Label("no data");

    private final Button runTestsButton = new Button("run all tests");
    private final Label testOutputTitle = new Label("test output");
    private final TextArea testOutputArea = new TextArea();
    private final TextArea testOutputFocusArea = new TextArea();

    private final ComboBox<FocusMode> focusModeDropdown = new ComboBox<>();
    private final StackPane contentArea = new StackPane();
    private VBox overviewPane;
    private VBox droneDetailPane;
    private VBox fireDetailPane;
    private VBox testOutputFocusPane;
    private VBox metricsPane;
    private final Button exportMetricsButton = new Button("export metrics"); // CHANGED: added metrics export trigger directly inside the metrics panel
    private final Label exportMetricsStatusLabel = new Label("no export yet"); // CHANGED: added small status label to show export success or failure
    private final Label metricsSummaryLabel = new Label("no metrics yet"); // CHANGED: added summary label for live metrics panel values
    private final VBox metricsFleetResourcesBox = new VBox(8); // CHANGED: added container for fleet fuel/agent rows in metrics panel
    private final Map<Integer, ProgressBar> metricsFuelBarsByDroneId = new LinkedHashMap<>(); // CHANGED: cache fuel bars by drone id for efficient refreshes
    private final Map<Integer, ProgressBar> metricsAgentBarsByDroneId = new LinkedHashMap<>(); // CHANGED: cache agent bars by drone id for efficient refreshes
    private final Map<Integer, Label> metricsFuelValueLabelsByDroneId = new LinkedHashMap<>(); // CHANGED: cache fleet fuel labels by drone id
    private final Map<Integer, Label> metricsAgentValueLabelsByDroneId = new LinkedHashMap<>(); // CHANGED: cache fleet agent labels by drone id
    private BarChart<String, Number> metricsTimeChart; // CHANGED: added per-drone time chart for flight and idle metrics
    private BarChart<String, Number> metricsCountChart; // CHANGED: added per-drone count chart for missions and faults
    private final XYChart.Series<String, Number> metricsFlightSeries = new XYChart.Series<>(); // CHANGED: caches flight-time chart data series
    private final XYChart.Series<String, Number> metricsIdleSeries = new XYChart.Series<>(); // CHANGED: caches idle-time chart data series
    private final XYChart.Series<String, Number> metricsMissionSeries = new XYChart.Series<>(); // CHANGED: caches mission-count chart data series
    private final XYChart.Series<String, Number> metricsFaultSeries = new XYChart.Series<>(); // CHANGED: caches fault-count chart data series

    private final ComboBox<Integer> droneDetailDropdown = new ComboBox<>();
    private final Region droneDetailStatusSwatch = new Region();
    private final Label droneDetailStatusLabel = new Label("no drone selected");
    private final Label droneDetailBody = new Label("no drone selected");

    private final Label droneFuelLabel = new Label("fuel");
    private final ProgressBar droneFuelBar = new ProgressBar(0);
    private final Label droneFuelValueLabel = new Label();

    private final Label droneAgentLabel = new Label("agent");
    private final ProgressBar droneAgentBar = new ProgressBar(0);
    private final Label droneAgentValueLabel = new Label();

    private final ComboBox<Integer> fireDetailDropdown = new ComboBox<>();
    private final Region fireDetailStatusSwatch = new Region();
    private final Label fireDetailStatusLabel = new Label("no fire selected");
    private final Label fireDetailBody = new Label("no fire selected");
    private final ImageView fireDetailIconView = new ImageView();
    private final ImageView mapFrameView = new ImageView();

    private String lastFireStatusText = "no data";
    private String lastDroneStatusText = "no data";
    private String lastMissionStatusText = "no data";

    private Image cachedLowFireIcon;
    private Image cachedMedFireIcon;
    private Image cachedHighFireIcon;
    private Image cachedSmokeFireIcon;

    private String lastFireDetailStatusText = "no fire selected";
    private String lastFireDetailBodyText = "no fire selected";
    private String lastFireDetailIconPath = "";
    private String lastMetricsSummaryText = "no metrics yet";
    private FocusMode currentFocusMode = FocusMode.OVERVIEW;

    private String lastDroneDetailStatusText = "no drone selected";
    private String lastDroneDetailBodyText = "no drone selected";
    private String lastDroneFuelValueText = "";
    private String lastDroneAgentValueText = "";
    private double lastDroneFuelProgress = -1;
    private double lastDroneAgentProgress = -1;
    private Color lastDroneDetailSwatchColor = null;

    private static final String ROOT_STYLE =
            "-fx-background-color: #102015;" +
                    "-fx-background-image: url('/backgrounds/windowWallpaper.png');" +
                    "-fx-background-repeat: repeat;";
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
    private static final String CONTROL_DANGER_BUTTON_STYLE = "-fx-background-color: #8f2b2b;"
            + "-fx-text-fill: #fff4f4;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 0 10 0 10;"
            + "-fx-cursor: hand;";
    private static final String CONTROL_DANGER_BUTTON_HOVER_STYLE = "-fx-background-color: #a63434;"
            + "-fx-text-fill: #fff4f4;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 0 10 0 10;"
            + "-fx-cursor: hand;";
    private static final String CONTROL_DANGER_BUTTON_PRESSED_STYLE = "-fx-background-color: #772222;"
            + "-fx-text-fill: #fff4f4;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 0 10 0 10;"
            + "-fx-cursor: hand;";
    private static final String CONTROL_DANGER_BUTTON_DISABLED_STYLE = "-fx-background-color: #4d2424;"
            + "-fx-text-fill: #d7b4b4;"
            + "-fx-font-weight: bold;"
            + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
            + "-fx-font-size: 18px;"
            + "-fx-background-radius: 6;"
            + "-fx-background-insets: 0;"
            + "-fx-border-width: 0;"
            + "-fx-padding: 0 10 0 10;";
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
        TEST_OUTPUT,
        METRICS
    }

    public MainView() {
        setPadding(new Insets(10));
        setStyle(ROOT_STYLE);
        titleFont = loadRetroFont(36);
        uiFont = loadRetroFont(24);
        bodyFont = loadRetroFont(20);

        // center map
        InputStream mapFrameStream = getClass().getResourceAsStream("/backgrounds/mapFrame.png");
        if (mapFrameStream == null) {
            throw new IllegalStateException("missing map frame resource: /backgrounds/mapFrame.png");
        }

        mapFrameView.setImage(new Image(mapFrameStream));
        mapFrameView.setFitWidth(FRAME_WIDTH);
        mapFrameView.setFitHeight(FRAME_HEIGHT);
        mapFrameView.setPreserveRatio(false);
        mapFrameView.setSmooth(false);
        mapFrameView.setMouseTransparent(true);

        StackPane mapContainer = new StackPane(canvas, mapFrameView);
        mapContainer.setPrefSize(FRAME_WIDTH, FRAME_HEIGHT);
        mapContainer.setMinSize(FRAME_WIDTH, FRAME_HEIGHT);
        mapContainer.setMaxSize(FRAME_WIDTH, FRAME_HEIGHT);
        StackPane.setMargin(canvas, new Insets(
                MAP_INSET_TOP,
                MAP_INSET_RIGHT,
                MAP_INSET_BOTTOM,
                MAP_INSET_LEFT
        ));
        setCenter(mapContainer);

        overviewPane = buildOverviewPane();
        droneDetailPane = buildDroneDetailPane();
        fireDetailPane = buildFireDetailPane();
        testOutputFocusPane = buildTestOutputFocusPane();
        metricsPane = buildMetricsPane();

        contentArea.getChildren().add(overviewPane);

        VBox rightPanel = new VBox(
                8,
                buildFocusModeBar(),
                contentArea
        );
        rightPanel.setPadding(new Insets(0, 0, 0, 10));
        rightPanel.setPrefWidth(260);

        setRight(rightPanel);
        BorderPane.setMargin(rightPanel, new Insets(0, 0, 12, 0));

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
        faultDroneDropdown.setPromptText("drone id");
        faultDroneDropdown.setPrefWidth(110);
        faultDroneDropdown.setMinWidth(110);
        faultDroneDropdown.setMaxWidth(110);

        faultTypeDropdown.getItems().addAll(
                DroneFaultType.STUCK_MID_FLIGHT,
                DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED,
                DroneFaultType.FUEL_DEPLETED
        );
        faultTypeDropdown.setPromptText("fault type");

        faultTypeDropdown.setConverter(new StringConverter<>() {
            @Override
            public String toString(DroneFaultType faultType) {
                if (faultType == null) return "";
                return switch (faultType) {
                    case STUCK_MID_FLIGHT -> "stuck mid-flight";
                    case NOZZLE_OR_BAY_DOOR_JAMMED -> "nozzle/bay door jammed";
                    case FUEL_DEPLETED -> "fuel depleted";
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
        focusModeDropdown.setPromptText("focus mode");
        focusModeDropdown.setValue(FocusMode.OVERVIEW);
        focusModeDropdown.setPrefWidth(170);
        focusModeDropdown.setMinWidth(170);
        focusModeDropdown.setMaxWidth(170);
        focusModeDropdown.setConverter(new StringConverter<>() {
            @Override
            public String toString(FocusMode mode) {
                if (mode == null) return "";
                return switch (mode) {
                    case OVERVIEW -> "overview";
                    case DRONE_DETAIL -> "drone details";
                    case FIRE_DETAIL -> "fire details";
                    case TEST_OUTPUT -> "test output";
                    case METRICS -> "metrics";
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
        droneDetailDropdown.setPromptText("drone id");
        droneDetailDropdown.setPrefWidth(110);
        droneDetailDropdown.setMinWidth(110);
        droneDetailDropdown.setMaxWidth(110);
        if (!droneDetailDropdown.getItems().isEmpty()) {
            droneDetailDropdown.setValue(droneDetailDropdown.getItems().get(0));
        }
        droneDetailDropdown.valueProperty().addListener((obs, oldValue, newValue) -> updateDroneDetailPanel());

        fireDetailDropdown.setPromptText("incident id");
        fireDetailDropdown.setPrefWidth(120);
        fireDetailDropdown.setMinWidth(120);
        fireDetailDropdown.setMaxWidth(120);
        fireDetailDropdown.valueProperty().addListener((obs, oldValue, newValue) -> updateFireDetailPanel());

        styleComboBox(faultDroneDropdown);
        styleComboBox(faultTypeDropdown);
        styleDangerButton(injectFaultButton);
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
        BorderPane.setMargin(controls, new Insets(12, 0, 0, 0));
    }

    public void start() {
        vm.onInvalidate(() -> {
            renderer.render(canvas.getGraphicsContext2D(), canvas.getWidth(), canvas.getHeight(), vm);
            updateFireStatus();
            updateDroneStatus();
            updateDroneDetailPanel();
            updateFireDetailPanel();
            updateMissionStatus();
            updateMetricsPanel();
        });

        startButton.setOnAction(e -> {
            statusLabel.setText("starting simulation...");
            vm.startSimulation();
            statusLabel.setText("simulation running");
            updateFireStatus();
            updateDroneStatus();
            updateDroneDetailPanel();
            updateFireDetailPanel();
            updateMissionStatus();
            updateMetricsPanel();
            startButton.setDisable(true);
            stopButton.setDisable(false);
            injectFaultButton.setDisable(false);
            faultDroneDropdown.setDisable(false);
            faultTypeDropdown.setDisable(false);
        });

        stopButton.setOnAction(e -> {
            vm.stopSimulation();
            statusLabel.setText("simulation stopped");
            updateFireStatus();
            updateDroneStatus();
            updateDroneDetailPanel();
            updateFireDetailPanel();
            updateMissionStatus();
            updateMetricsPanel();
            updateMetricsCharts(); // CHANGED: render one final chart snapshot when the simulation stops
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
                                ? "\ntests finished successfully.\n"
                                : "\ntests finished with failures.\n");
                        runTestsButton.setDisable(false);
                    })
            );
        });

        injectFaultButton.setOnAction(e -> {
            Integer selectedDroneId = faultDroneDropdown.getValue();
            DroneFaultType selectedFaultType = faultTypeDropdown.getValue();

            if (selectedDroneId == null || selectedFaultType == null) {
                statusLabel.setText("select a drone and fault type first");
                return;
            }

            vm.injectFault(selectedDroneId, selectedFaultType);
            statusLabel.setText("Injected " + faultTypeDropdown.getConverter().toString(selectedFaultType)
                    + " into Drone " + selectedDroneId);
        });
    }

    private HBox buildFocusModeBar() {
        Label modeLabel = new Label("focus");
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
        Label title = new Label("drone details");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);

        Label selectorLabel = new Label("drone");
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

        VBox fuelBox = buildResourceBarBox(droneFuelLabel, droneFuelBar, droneFuelValueLabel);
        VBox agentBox = buildResourceBarBox(droneAgentLabel, droneAgentBar, droneAgentValueLabel);

        VBox box = new VBox(
                10,
                title,
                selectorRow,
                statusRow,
                fuelBox,
                agentBox,
                droneDetailBody,
                buildDroneDetailLegendPanel()
        );
        box.setPadding(new Insets(10));
        box.setStyle(PANEL_STYLE);
        return box;
    }

    private VBox buildDroneDetailLegendPanel() {
        Label title = new Label("status color key");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);

        VBox legendBox = new VBox(
                6,
                title,
                legendRow(Color.LIGHTBLUE, "idle"),
                legendRow(Color.ORANGE, "en route"),
                legendRow(Color.GOLD, "arrived"),
                legendRow(Color.DARKGREEN, "dropping agent"),
                legendRow(Color.PURPLE, "back to base"),
                legendRow(Color.MEDIUMPURPLE, "resupply"),
                legendRow(Color.DARKORANGE, "stuck / sensor fault"),
                legendRow(Color.RED, "nozzle / bay door jammed"),
                legendRow(Color.BLACK, "unknown / hard fault"),
                legendRow(Color.DIMGRAY, "shutdown")
        );

        legendBox.setPadding(new Insets(10));
        legendBox.setStyle(PANEL_STYLE);

        return legendBox;
    }

    private VBox buildResourceBarBox(Label titleLabel, ProgressBar bar, Label valueLabel) {
        titleLabel.setStyle(PANEL_BODY_STYLE);
        titleLabel.setFont(bodyFont);

        valueLabel.setStyle(PANEL_BODY_STYLE);
        valueLabel.setFont(bodyFont);

        bar.setPrefWidth(180);
        bar.setMinWidth(180);
        bar.setMaxWidth(Double.MAX_VALUE);
        bar.setPrefHeight(16);
        bar.setStyle(
                "-fx-accent: #6dbf73;"
                        + "-fx-control-inner-background: #1a261b;"
                        + "-fx-background-insets: 0;"
                        + "-fx-background-radius: 0;"
        );

        VBox box = new VBox(6, titleLabel, bar, valueLabel);
        box.setPadding(new Insets(8));
        box.setStyle(PANEL_STYLE);
        return box;
    }

    private VBox buildFireDetailPane() {
        Label title = new Label("fire details");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);

        Label selectorLabel = new Label("incident");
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
        Label title = new Label("fire state key");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);

        VBox legendBox = new VBox(
                6,
                title,
                iconLegendRow("/icons/lowSevFire.png", "low Severity"),
                iconLegendRow("/icons/medSevFire.png", "moderate Severity"),
                iconLegendRow("/icons/highSevFire.png", "high Severity"),
                iconLegendRow("/icons/smoke.png", "extinguished")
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
        if (status == null) return "unknown";

        return switch (status) {
            case NEW -> "new";
            case REPORTED -> "reported";
            case DRONE_REQUESTED -> "drone requested";
            case DRONE_ARRIVED -> "drone arrived";
            case EXTINGUISHING -> "extinguishing";
            case EXTINGUISHED -> "extinguished";
            case FAULT -> "fault";
        };
    }

    private String formatFireSeverity(FireSeverity severity) {
        if (severity == null) return "unknown";

        return switch (severity) {
            case LOW -> "low";
            case MODERATE -> "moderate";
            case HIGH -> "high";
        };
    }

    private void syncFireDetailDropdownItems() {
        List<Integer> incidentIds = new ArrayList<>();
        for (FireIncidentSnapshot fire : vm.getFires()) {
            incidentIds.add(fire.incidentId());
        }
        incidentIds.sort(Integer::compareTo);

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

    private Image getFireDetailIcon(String iconPath) {
        return switch (iconPath) {
            case "/icons/lowSevFire.png" -> {
                if (cachedLowFireIcon == null) {
                    try (InputStream in = getClass().getResourceAsStream(iconPath)) {
                        if (in == null) {
                            throw new IllegalStateException("missing fire detail icon resource: " + iconPath);
                        }
                        cachedLowFireIcon = new Image(in);
                    } catch (Exception e) {
                        throw new IllegalStateException("failed to load fire detail icon resource: " + iconPath, e);
                    }
                }
                yield cachedLowFireIcon;
            }
            case "/icons/medSevFire.png" -> {
                if (cachedMedFireIcon == null) {
                    try (InputStream in = getClass().getResourceAsStream(iconPath)) {
                        if (in == null) {
                            throw new IllegalStateException("missing fire detail icon resource: " + iconPath);
                        }
                        cachedMedFireIcon = new Image(in);
                    } catch (Exception e) {
                        throw new IllegalStateException("failed to load fire detail icon resource: " + iconPath, e);
                    }
                }
                yield cachedMedFireIcon;
            }
            case "/icons/highSevFire.png" -> {
                if (cachedHighFireIcon == null) {
                    try (InputStream in = getClass().getResourceAsStream(iconPath)) {
                        if (in == null) {
                            throw new IllegalStateException("missing fire detail icon resource: " + iconPath);
                        }
                        cachedHighFireIcon = new Image(in);
                    } catch (Exception e) {
                        throw new IllegalStateException("failed to load fire detail icon resource: " + iconPath, e);
                    }
                }
                yield cachedHighFireIcon;
            }
            case "/icons/smoke.png" -> {
                if (cachedSmokeFireIcon == null) {
                    try (InputStream in = getClass().getResourceAsStream(iconPath)) {
                        if (in == null) {
                            throw new IllegalStateException("missing fire detail icon resource: " + iconPath);
                        }
                        cachedSmokeFireIcon = new Image(in);
                    } catch (Exception e) {
                        throw new IllegalStateException("failed to load fire detail icon resource: " + iconPath, e);
                    }
                }
                yield cachedSmokeFireIcon;
            }
            default -> throw new IllegalArgumentException("unsupported fire detail icon path: " + iconPath);
        };
    }

    private FireIncidentSnapshot findFireById(int incidentId) {
        for (FireIncidentSnapshot fire : vm.getFires()) {
            if (fire.incidentId() == incidentId) {
                return fire;
            }
        }
        return null;
    }

    private DroneSnapshot findDroneById(int droneId) {
        for (DroneSnapshot drone : vm.getDrones()) {
            if (drone.id() == droneId) {
                return drone;
            }
        }
        return null;
    }

    private void updateFireDetailPanel() {
        syncFireDetailDropdownItems();

        Integer selectedIncidentId = fireDetailDropdown.getValue();
        if (selectedIncidentId == null) {
            String newStatusText = "no fire selected";
            String newBodyText = "no live fire snapshot is currently available.";

            if (!newStatusText.equals(lastFireDetailStatusText)) {
                lastFireDetailStatusText = newStatusText;
                fireDetailStatusLabel.setText(newStatusText);
            }
            if (!newBodyText.equals(lastFireDetailBodyText)) {
                lastFireDetailBodyText = newBodyText;
                fireDetailBody.setText(newBodyText);
            }
            if (!lastFireDetailIconPath.isEmpty()) {
                lastFireDetailIconPath = "";
                fireDetailIconView.setImage(null);
            }
            return;
        }

        FireIncidentSnapshot fire = findFireById(selectedIncidentId);

        if (fire == null) {
            String newStatusText = "incident " + selectedIncidentId + " unavailable";
            String newBodyText = "no live snapshot is currently available for this incident.";

            if (!newStatusText.equals(lastFireDetailStatusText)) {
                lastFireDetailStatusText = newStatusText;
                fireDetailStatusLabel.setText(newStatusText);
            }
            if (!newBodyText.equals(lastFireDetailBodyText)) {
                lastFireDetailBodyText = newBodyText;
                fireDetailBody.setText(newBodyText);
            }
            if (!lastFireDetailIconPath.isEmpty()) {
                lastFireDetailIconPath = "";
                fireDetailIconView.setImage(null);
            }
            return;
        }

        String newStatusText = "Incident " + fire.incidentId() + " — " + formatFireStatus(fire.status());

        String iconPath = fire.status() == FireIncidentStatus.EXTINGUISHED
                ? "/icons/smoke.png"
                : switch (fire.severity()) {
            case LOW -> "/icons/lowSevFire.png";
            case MODERATE -> "/icons/medSevFire.png";
            case HIGH -> "/icons/highSevFire.png";
        };

        StringBuilder sb = new StringBuilder();
        sb.append("status: ").append(formatFireStatus(fire.status())).append("\n");
        sb.append("severity: ").append(formatFireSeverity(fire.severity())).append("\n");
        sb.append("incident id: ").append(fire.incidentId());

        String newBodyText = sb.toString();

        if (!newStatusText.equals(lastFireDetailStatusText)) {
            lastFireDetailStatusText = newStatusText;
            fireDetailStatusLabel.setText(newStatusText);
        }
        if (!newBodyText.equals(lastFireDetailBodyText)) {
            lastFireDetailBodyText = newBodyText;
            fireDetailBody.setText(newBodyText);
        }
        if (!iconPath.equals(lastFireDetailIconPath)) {
            lastFireDetailIconPath = iconPath;
            fireDetailIconView.setImage(getFireDetailIcon(iconPath));
        }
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
                case FUEL_DEPLETED -> Color.DARKRED;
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
        if (status == null) return "unknown";

        return switch (status) {
            case IDLE -> "idle";
            case EN_ROUTE -> "en route";
            case ARRIVED -> "arrived";
            case DROPPING_AGENT -> "dropping agent";
            case BACK_TO_BASE -> "back to base";
            case RESUPPLY -> "resupply";
            case FAULT_DETECTED -> "fault detected";
            case SHUTDOWN -> "shutdown";
        };
    }

    private void updateDroneDetailPanel() {
        Integer selectedDroneId = droneDetailDropdown.getValue();
        if (selectedDroneId == null) {
            String newStatusText = "no drone selected";
            String newBodyText = "select a drone to inspect its live details.";
            Color newSwatchColor = Color.TRANSPARENT;
            double newFuelProgress = 0;
            double newAgentProgress = 0;
            String newFuelValueText = "0.0";
            String newAgentValueText = "0.0";

            if (!newStatusText.equals(lastDroneDetailStatusText)) {
                lastDroneDetailStatusText = newStatusText;
                droneDetailStatusLabel.setText(newStatusText);
            }
            if (!newBodyText.equals(lastDroneDetailBodyText)) {
                lastDroneDetailBodyText = newBodyText;
                droneDetailBody.setText(newBodyText);
            }
            if (lastDroneDetailSwatchColor == null || !lastDroneDetailSwatchColor.equals(newSwatchColor)) {
                lastDroneDetailSwatchColor = newSwatchColor;
                droneDetailStatusSwatch.setBackground(new Background(new BackgroundFill(newSwatchColor, CornerRadii.EMPTY, Insets.EMPTY)));
            }
            if (Double.compare(lastDroneFuelProgress, newFuelProgress) != 0) {
                lastDroneFuelProgress = newFuelProgress;
                droneFuelBar.setProgress(newFuelProgress);
            }
            if (Double.compare(lastDroneAgentProgress, newAgentProgress) != 0) {
                lastDroneAgentProgress = newAgentProgress;
                droneAgentBar.setProgress(newAgentProgress);
            }
            if (!newFuelValueText.equals(lastDroneFuelValueText)) {
                lastDroneFuelValueText = newFuelValueText;
                droneFuelValueLabel.setText(newFuelValueText);
            }
            if (!newAgentValueText.equals(lastDroneAgentValueText)) {
                lastDroneAgentValueText = newAgentValueText;
                droneAgentValueLabel.setText(newAgentValueText);
            }
            return;
        }

        DroneSnapshot drone = findDroneById(selectedDroneId);

        if (drone == null) {
            String newStatusText = "drone " + selectedDroneId + " unavailable";
            String newBodyText = "no live snapshot is currently available for this drone.";
            Color newSwatchColor = Color.GRAY;
            double newFuelProgress = 0;
            double newAgentProgress = 0;
            String newFuelValueText = "0.0";
            String newAgentValueText = "0.0";

            if (!newStatusText.equals(lastDroneDetailStatusText)) {
                lastDroneDetailStatusText = newStatusText;
                droneDetailStatusLabel.setText(newStatusText);
            }
            if (!newBodyText.equals(lastDroneDetailBodyText)) {
                lastDroneDetailBodyText = newBodyText;
                droneDetailBody.setText(newBodyText);
            }
            if (lastDroneDetailSwatchColor == null || !lastDroneDetailSwatchColor.equals(newSwatchColor)) {
                lastDroneDetailSwatchColor = newSwatchColor;
                droneDetailStatusSwatch.setBackground(new Background(new BackgroundFill(newSwatchColor, CornerRadii.EMPTY, Insets.EMPTY)));
            }
            if (Double.compare(lastDroneFuelProgress, newFuelProgress) != 0) {
                lastDroneFuelProgress = newFuelProgress;
                droneFuelBar.setProgress(newFuelProgress);
            }
            if (Double.compare(lastDroneAgentProgress, newAgentProgress) != 0) {
                lastDroneAgentProgress = newAgentProgress;
                droneAgentBar.setProgress(newAgentProgress);
            }
            if (!newFuelValueText.equals(lastDroneFuelValueText)) {
                lastDroneFuelValueText = newFuelValueText;
                droneFuelValueLabel.setText(newFuelValueText);
            }
            if (!newAgentValueText.equals(lastDroneAgentValueText)) {
                lastDroneAgentValueText = newAgentValueText;
                droneAgentValueLabel.setText(newAgentValueText);
            }
            return;
        }

        Color stateColor = droneDetailColor(drone);
        String newStatusText = "drone " + drone.id() + " — " + formatDroneStatus(drone.status());

        String locationText = drone.location() == null
                ? "unknown"
                : "(" + (int) drone.location().x + ", " + (int) drone.location().y + ")";
        String faultText = drone.status() == DroneEnums.DroneStatus.FAULT_DETECTED
                ? formatFaultType(drone.detectedFaultType())
                : "none";

        double fuelLevel = drone.fuelLevel();
        double agentLevel = drone.agentTankLevel();

        double newFuelProgress = Math.max(0, Math.min(1, fuelLevel / 100.0));
        double newAgentProgress = Math.max(0, Math.min(1, agentLevel / 15.0));
        String newFuelValueText = String.format(Locale.US, "%.1f / 100.0", fuelLevel);
        String newAgentValueText = String.format(Locale.US, "%.1f / 15.0", agentLevel);

        StringBuilder sb = new StringBuilder();
        sb.append("status: ").append(formatDroneStatus(drone.status())).append("\n");
        sb.append("fault: ").append(faultText).append("\n");
        sb.append("location: ").append(locationText).append("\n");
        sb.append("nozzle: ").append(drone.nozzleState()).append("\n");
        sb.append("speed: ").append(String.format(Locale.US, "%.1f", drone.speed())).append("\n");
        sb.append("arrived: ").append(drone.isArrived()).append("\n");
        sb.append("extinguishing: ").append(drone.isExtinguishing());

        String newBodyText = sb.toString();

        if (lastDroneDetailSwatchColor == null || !lastDroneDetailSwatchColor.equals(stateColor)) {
            lastDroneDetailSwatchColor = stateColor;
            droneDetailStatusSwatch.setBackground(new Background(new BackgroundFill(stateColor, CornerRadii.EMPTY, Insets.EMPTY)));
        }
        if (!newStatusText.equals(lastDroneDetailStatusText)) {
            lastDroneDetailStatusText = newStatusText;
            droneDetailStatusLabel.setText(newStatusText);
        }
        if (!newBodyText.equals(lastDroneDetailBodyText)) {
            lastDroneDetailBodyText = newBodyText;
            droneDetailBody.setText(newBodyText);
        }
        if (Double.compare(lastDroneFuelProgress, newFuelProgress) != 0) {
            lastDroneFuelProgress = newFuelProgress;
            droneFuelBar.setProgress(newFuelProgress);
        }
        if (Double.compare(lastDroneAgentProgress, newAgentProgress) != 0) {
            lastDroneAgentProgress = newAgentProgress;
            droneAgentBar.setProgress(newAgentProgress);
        }
        if (!newFuelValueText.equals(lastDroneFuelValueText)) {
            lastDroneFuelValueText = newFuelValueText;
            droneFuelValueLabel.setText(newFuelValueText);
        }
        if (!newAgentValueText.equals(lastDroneAgentValueText)) {
            lastDroneAgentValueText = newAgentValueText;
            droneAgentValueLabel.setText(newAgentValueText);
        }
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

    private VBox buildMetricsPane() {
        Label title = new Label("metrics");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);

        Label summaryTitle = new Label("summary");
        summaryTitle.setStyle(PANEL_TITLE_STYLE);
        summaryTitle.setFont(uiFont);

        metricsSummaryLabel.setStyle(PANEL_BODY_STYLE);
        metricsSummaryLabel.setFont(bodyFont);
        metricsSummaryLabel.setWrapText(true);
        metricsSummaryLabel.setText(lastMetricsSummaryText);

        VBox summaryBox = new VBox(8, summaryTitle, metricsSummaryLabel);
        summaryBox.setPadding(new Insets(10));
        summaryBox.setStyle(PANEL_STYLE);

        Label chartTitle = new Label("per-drone charts");
        chartTitle.setStyle(PANEL_TITLE_STYLE);
        chartTitle.setFont(uiFont);

        metricsTimeChart = buildMetricsBarChart("flight vs idle time (min)");
        metricsCountChart = buildMetricsBarChart("missions vs faults");

        metricsFlightSeries.setName("flight");
        metricsIdleSeries.setName("idle");
        metricsMissionSeries.setName("missions");
        metricsFaultSeries.setName("faults");

        metricsTimeChart.getData().setAll(metricsFlightSeries, metricsIdleSeries);
        metricsCountChart.getData().setAll(metricsMissionSeries, metricsFaultSeries);

        VBox chartBox = new VBox(10, chartTitle, metricsTimeChart, metricsCountChart);
        chartBox.setPadding(new Insets(10));
        chartBox.setStyle(PANEL_STYLE);

        Label fleetTitle = new Label("fleet fuel and agent");
        fleetTitle.setStyle(PANEL_TITLE_STYLE);
        fleetTitle.setFont(uiFont);

        metricsFleetResourcesBox.getChildren().clear();
        metricsFleetResourcesBox.setPadding(new Insets(10));
        metricsFleetResourcesBox.setStyle(PANEL_STYLE);

        for (int droneId = 1; droneId <= Constants.NUM_DRONES; droneId++) {
            Label droneLabel = new Label("drone " + droneId);
            droneLabel.setStyle(PANEL_BODY_STYLE);
            droneLabel.setFont(bodyFont);

            Label fuelLabel = new Label("fuel");
            fuelLabel.setStyle(PANEL_BODY_STYLE);
            fuelLabel.setFont(bodyFont);

            ProgressBar fuelBar = new ProgressBar(0);
            fuelBar.setPrefWidth(180);
            fuelBar.setMaxWidth(Double.MAX_VALUE);
            fuelBar.setPrefHeight(14);
            fuelBar.setStyle(
                    "-fx-accent: #6dbf73;"
                            + "-fx-control-inner-background: #1a261b;"
                            + "-fx-background-insets: 0;"
                            + "-fx-background-radius: 0;"
            );

            Label fuelValueLabel = new Label("0.0 / 100.0");
            fuelValueLabel.setStyle(PANEL_BODY_STYLE);
            fuelValueLabel.setFont(bodyFont);

            Label agentLabel = new Label("agent");
            agentLabel.setStyle(PANEL_BODY_STYLE);
            agentLabel.setFont(bodyFont);

            ProgressBar agentBar = new ProgressBar(0);
            agentBar.setPrefWidth(180);
            agentBar.setMaxWidth(Double.MAX_VALUE);
            agentBar.setPrefHeight(14);
            agentBar.setStyle(
                    "-fx-accent: #d98f39;"
                            + "-fx-control-inner-background: #1a261b;"
                            + "-fx-background-insets: 0;"
                            + "-fx-background-radius: 0;"
            );

            Label agentValueLabel = new Label("0.0 / 15.0");
            agentValueLabel.setStyle(PANEL_BODY_STYLE);
            agentValueLabel.setFont(bodyFont);

            metricsFuelBarsByDroneId.put(droneId, fuelBar);
            metricsAgentBarsByDroneId.put(droneId, agentBar);
            metricsFuelValueLabelsByDroneId.put(droneId, fuelValueLabel);
            metricsAgentValueLabelsByDroneId.put(droneId, agentValueLabel);

            VBox resourceRow = new VBox(
                    6,
                    droneLabel,
                    fuelLabel,
                    fuelBar,
                    fuelValueLabel,
                    agentLabel,
                    agentBar,
                    agentValueLabel
            );
            resourceRow.setPadding(new Insets(8));
            resourceRow.setStyle(PANEL_STYLE);

            metricsFleetResourcesBox.getChildren().add(resourceRow);
        }

        exportMetricsButton.setFont(uiFont);
        styleButton(exportMetricsButton);
        exportMetricsStatusLabel.setStyle(PANEL_BODY_STYLE);
        exportMetricsStatusLabel.setFont(bodyFont);
        exportMetricsStatusLabel.setWrapText(true);
        exportMetricsButton.setOnAction(e -> exportMetricsToFile());

        VBox exportBox = new VBox(8, exportMetricsButton, exportMetricsStatusLabel);
        exportBox.setPadding(new Insets(10));
        exportBox.setStyle(PANEL_STYLE);

        VBox content = new VBox(10, title, summaryBox, chartBox, fleetTitle, metricsFleetResourcesBox, exportBox);
        content.setPadding(new Insets(10));
        content.setStyle(PANEL_STYLE);

        ScrollPane scrollPane = new ScrollPane(content);
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setStyle("-fx-background: transparent; -fx-background-color: transparent;");

        VBox wrapper = new VBox(scrollPane);
        wrapper.setStyle(PANEL_STYLE);
        VBox.setVgrow(scrollPane, Priority.ALWAYS);
        return wrapper; // CHANGED: added chart section to the metrics panel alongside summary and fleet resources
    }

    private void updateMetricsPanel() {
        Number totalSimulationTimeMs = vm.getMetricsCollector().getSystemMetric("totalSimulationTimeMs");
        Number totalCompletedMissions = vm.getMetricsCollector().getSystemMetric("totalCompletedMissions");
        Number totalFaults = vm.getMetricsCollector().getSystemMetric("totalFaults");
        Number averageIncidentDurationMs = vm.getMetricsCollector().getSystemMetric("averageIncidentDurationMs");

        int totalIncidents = vm.getFires().size();
        int extinguishCount = 0;
        for (FireIncidentSnapshot fire : vm.getFires()) {
            if (fire.status() == FireIncidentStatus.EXTINGUISHED) {
                extinguishCount++;
            }
        }

        double simulationMinutes = totalSimulationTimeMs == null ? 0.0 : totalSimulationTimeMs.doubleValue() / 60000.0;
        double averageIncidentMinutes = averageIncidentDurationMs == null ? 0.0 : averageIncidentDurationMs.doubleValue() / 60000.0;
        int completedMissionCount = totalCompletedMissions == null ? 0 : totalCompletedMissions.intValue();
        int faultCount = totalFaults == null ? 0 : totalFaults.intValue();

        String newSummaryText = String.format(
                Locale.US,
                "simulation time: %.2f min\n"
                        + "total incidents: %d\n"
                        + "extinguished incidents: %d\n"
                        + "completed missions: %d\n"
                        + "faults detected: %d\n"
                        + "avg incident duration: %.2f min",
                simulationMinutes,
                totalIncidents,
                extinguishCount,
                completedMissionCount,
                faultCount,
                averageIncidentMinutes
        );

        if (!newSummaryText.equals(lastMetricsSummaryText)) {
            lastMetricsSummaryText = newSummaryText;
            metricsSummaryLabel.setText(newSummaryText);
        }

        for (int droneId = 1; droneId <= Constants.NUM_DRONES; droneId++) {
            Number currentFuelLevel = vm.getMetricsCollector().getDroneMetric(droneId, "currentFuelLevel");
            Number currentAgentTankLevel = vm.getMetricsCollector().getDroneMetric(droneId, "currentAgentTankLevel");

            double fuelLevel = currentFuelLevel == null ? 0.0 : currentFuelLevel.doubleValue();
            double agentLevel = currentAgentTankLevel == null ? 0.0 : currentAgentTankLevel.doubleValue();

            ProgressBar fuelBar = metricsFuelBarsByDroneId.get(droneId);
            ProgressBar agentBar = metricsAgentBarsByDroneId.get(droneId);
            Label fuelValueLabel = metricsFuelValueLabelsByDroneId.get(droneId);
            Label agentValueLabel = metricsAgentValueLabelsByDroneId.get(droneId);

            if (fuelBar != null) {
                fuelBar.setProgress(Math.max(0, Math.min(1, fuelLevel / 100.0)));
            }
            if (agentBar != null) {
                agentBar.setProgress(Math.max(0, Math.min(1, agentLevel / 15.0)));
            }
            if (fuelValueLabel != null) {
                fuelValueLabel.setText(String.format(Locale.US, "%.1f / 100.0", fuelLevel));
            }
            if (agentValueLabel != null) {
                agentValueLabel.setText(String.format(Locale.US, "%.1f / 15.0", agentLevel));
            }
        }
    }

    private void exportMetricsToFile() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("export metrics");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
        fileChooser.setInitialFileName("iteration5-metrics.csv");

        File selectedFile = fileChooser.showSaveDialog(getScene() == null ? null : getScene().getWindow());
        if (selectedFile == null) {
            exportMetricsStatusLabel.setText("export cancelled"); // CHANGED: show user that no file was written when the chooser is dismissed
            return;
        }

        try {
            vm.getMetricsCollector().exportMetrics(selectedFile.toPath());
            exportMetricsStatusLabel.setText("exported: " + selectedFile.getName()); // CHANGED: confirm successful CSV export to the user
        } catch (IOException ex) {
            exportMetricsStatusLabel.setText("export failed: " + ex.getMessage()); // CHANGED: surface export errors directly in the metrics panel
        }
    }

    private BarChart<String, Number> buildMetricsBarChart(String titleText) {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);

        chart.setTitle(titleText);
        chart.setLegendVisible(true);
        chart.setAnimated(false);
        chart.setCategoryGap(8);
        chart.setBarGap(4);
        chart.setPrefHeight(240);
        chart.setMinHeight(240);
        chart.setMaxWidth(Double.MAX_VALUE);
        chart.setStyle(
                "-fx-background-color: rgba(20, 28, 22, 0.88);"
                        + "-fx-font-family: " + RETRO_FONT_FAMILY + ";"
        );
        chart.setHorizontalGridLinesVisible(true);
        chart.setVerticalGridLinesVisible(false);

        xAxis.setLabel("drone");
        yAxis.setLabel("value");
        xAxis.setTickLabelFill(Color.web("#e8efe8"));
        yAxis.setTickLabelFill(Color.web("#e8efe8"));
        xAxis.setStyle("-fx-font-family: " + RETRO_FONT_FAMILY + ";");
        yAxis.setStyle("-fx-font-family: " + RETRO_FONT_FAMILY + ";");

        return chart; // CHANGED: centralized chart creation so both metrics charts share the same styling and sizing
    }

    private void updateMetricsCharts() {
        Map<Integer, Map<String, Number>> allDroneMetrics = vm.getMetricsCollector().getAllDroneMetrics();

        metricsFlightSeries.getData().clear();
        metricsIdleSeries.getData().clear();
        metricsMissionSeries.getData().clear();
        metricsFaultSeries.getData().clear();

        for (int droneId = 1; droneId <= Constants.NUM_DRONES; droneId++) {
            Map<String, Number> droneMetrics = allDroneMetrics.getOrDefault(droneId, Map.of());

            double flightMinutes = droneMetrics.getOrDefault("flightTimeMs", 0).doubleValue() / 60000.0;
            double idleMinutes = droneMetrics.getOrDefault("idleTimeMs", 0).doubleValue() / 60000.0;
            int missionCount = droneMetrics.getOrDefault("completedMissionCount", 0).intValue();
            int faultCount = droneMetrics.getOrDefault("faultCount", 0).intValue();

            String droneCategory = "D" + droneId;
            metricsFlightSeries.getData().add(new XYChart.Data<>(droneCategory, flightMinutes));
            metricsIdleSeries.getData().add(new XYChart.Data<>(droneCategory, idleMinutes));
            metricsMissionSeries.getData().add(new XYChart.Data<>(droneCategory, missionCount));
            metricsFaultSeries.getData().add(new XYChart.Data<>(droneCategory, faultCount));
        }
    }

    private void switchMode(FocusMode mode) {
        if (mode == null) {
            currentFocusMode = FocusMode.OVERVIEW; // CHANGED: keep focus tracking aligned with the default pane fallback
            contentArea.getChildren().setAll(overviewPane);
            return;
        }

        currentFocusMode = mode; // CHANGED: remember the currently visible focus mode for chart refresh gating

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
            case METRICS -> {
                updateMetricsPanel();
                updateMetricsCharts(); // CHANGED: rebuild chart data only when the metrics view is opened
                contentArea.getChildren().setAll(metricsPane);
            }
        }
    }

    private VBox buildLegend() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(10));
        box.setPrefWidth(240);
        box.setStyle(PANEL_STYLE);

        Label title = new Label("legend");
        title.setStyle(PANEL_TITLE_STYLE);
        title.setFont(uiFont);
        box.getChildren().add(title);

        box.getChildren().addAll(
                legendRow(Color.ORANGE, "drone en route"),
                legendRow(Color.DARKGREEN, "dropping agent"),
                legendRow(Color.PURPLE, "returning to base"),
                legendRow(Color.MEDIUMPURPLE, "drone resupply"),
                legendRow(Color.DARKORANGE, "stuck / sensor fault"),
                legendRow(Color.RED, "nozzle / bay door jammed"),
                legendRow(Color.BLACK, "unknown / hard fault")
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

    private void styleDangerButton(Button button) {
        button.setMinHeight(42);
        button.setPrefHeight(42);
        button.setMaxHeight(42);
        button.setStyle(button.isDisabled() ? CONTROL_DANGER_BUTTON_DISABLED_STYLE : CONTROL_DANGER_BUTTON_STYLE);

        button.disabledProperty().addListener((obs, wasDisabled, isDisabled) -> {
            button.setStyle(isDisabled ? CONTROL_DANGER_BUTTON_DISABLED_STYLE : CONTROL_DANGER_BUTTON_STYLE);
        });

        button.setOnMouseEntered(e -> {
            if (!button.isDisabled()) {
                button.setStyle(CONTROL_DANGER_BUTTON_HOVER_STYLE);
            }
        });
        button.setOnMouseExited(e -> {
            if (!button.isDisabled()) {
                button.setStyle(CONTROL_DANGER_BUTTON_STYLE);
            }
        });
        button.setOnMousePressed(e -> {
            if (!button.isDisabled()) {
                button.setStyle(CONTROL_DANGER_BUTTON_PRESSED_STYLE);
            }
        });
        button.setOnMouseReleased(e -> {
            if (!button.isDisabled()) {
                button.setStyle(button.isHover() ? CONTROL_DANGER_BUTTON_HOVER_STYLE : CONTROL_DANGER_BUTTON_STYLE);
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
        styleDangerButton(injectFaultButton);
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
        Label title = new Label("test output focus");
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
        testOutputArea.clear();
        testOutputFocusArea.clear();
    }

    private void appendTestOutput(String text) {
        testOutputArea.appendText(text);
        testOutputFocusArea.appendText(text);
    }

    private void updateFireStatus() {
        List<FireIncidentSnapshot> fires = vm.getFires();

        long total = fires.size();
        long extinguished = 0;
        for (FireIncidentSnapshot fire : fires) {
            if (fire.status() == FireIncidentStatus.EXTINGUISHED) {
                extinguished++;
            }
        }
        long active = total - extinguished;

        StringBuilder sb = new StringBuilder();
        sb.append("total: ").append(total).append("\n");
        sb.append("active: ").append(active).append("\n");
        sb.append("extinguished: ").append(extinguished);

        for (FireIncidentSnapshot f : fires) {
            sb.append("\nF").append(f.incidentId())
                    .append(" - ").append(f.status())
                    .append(" (").append(f.severity()).append(")");
        }

        String newText = sb.toString();
        if (!newText.equals(lastFireStatusText)) {
            lastFireStatusText = newText;
            fireStatusBody.setText(newText);
        }
    }

    private String formatFaultType(DroneFaultType faultType) {
        if (faultType == null) return "unknown";

        return switch (faultType) {
            case STUCK_MID_FLIGHT -> "stuck mid-flight";
            case ARRIVAL_SENSOR_FAILURE -> "arrival sensor failure";
            case NOZZLE_OR_BAY_DOOR_JAMMED -> "nozzle / bay door jammed";
            case FUEL_DEPLETED -> "fuel depleted";
            case UNKNOWN -> "unknown";
        };
    }

    private void updateDroneStatus() {
        List<DroneSnapshot> drones = vm.getDrones();

        long total = drones.size();
        long idle = 0;
        long enRoute = 0;
        long dropping = 0;
        long backToBase = 0;
        long resupply = 0;
        long fault = 0;
        List<DroneSnapshot> faultedDrones = new ArrayList<>();

        for (DroneSnapshot drone : drones) {
            DroneEnums.DroneStatus status = drone.status();
            if (status == null) {
                continue;
            }

            switch (status) {
                case IDLE -> idle++;
                case EN_ROUTE -> enRoute++;
                case DROPPING_AGENT -> dropping++;
                case BACK_TO_BASE -> backToBase++;
                case RESUPPLY -> resupply++;
                case FAULT_DETECTED -> {
                    fault++;
                    faultedDrones.add(drone);
                }
                default -> {
                }
            }
        }

        faultedDrones.sort(Comparator.comparingInt(DroneSnapshot::id));

        StringBuilder sb = new StringBuilder();
        sb.append("total: ").append(total).append("\n");
        sb.append("idle: ").append(idle).append("\n");
        sb.append("en route: ").append(enRoute).append("\n");
        sb.append("dropping agent: ").append(dropping).append("\n");
        sb.append("back to base: ").append(backToBase).append("\n");
        sb.append("resupply: ").append(resupply).append("\n");
        sb.append("fault: ").append(fault);

        for (DroneSnapshot d : faultedDrones) {
            sb.append("\n  Drone ")
                    .append(d.id())
                    .append(": ")
                    .append(formatFaultType(d.detectedFaultType()));
        }

        String newText = sb.toString();
        if (!newText.equals(lastDroneStatusText)) {
            lastDroneStatusText = newText;
            droneStatusBody.setText(newText);
        }
    }

    private void updateMissionStatus() {
        List<MissionStageSnapshot> missions = vm.getMissions();

        StringBuilder sb = new StringBuilder();
        sb.append("active missions: ").append(missions.size());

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

        String newText = sb.toString();
        if (!newText.equals(lastMissionStatusText)) {
            lastMissionStatusText = newText;
            missionStatusBody.setText(newText);
        }
    }

    private Font loadRetroFont(double size) {
        try (InputStream in = getClass().getResourceAsStream("/fonts/VT323-Regular.ttf")) {
            Font loaded = Font.loadFont(in, size);
            return loaded != null ? loaded : Font.font("system", size);
        } catch (Exception e) {
            return Font.font("system", size);
        }
    }

    private HBox iconLegendRow(String iconPath, String labelText) {
        InputStream stream = getClass().getResourceAsStream(iconPath);
        if (stream == null) {
            throw new IllegalStateException("missing icon resource: " + iconPath);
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