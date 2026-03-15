package com.fireFightingDroneSwarm.frontend.gui.view;

import com.fireFightingDroneSwarm.frontend.gui.render.MapRenderer;
import com.fireFightingDroneSwarm.frontend.gui.viewmodel.MainViewModel;
import javafx.geometry.Insets;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Label;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;

public class MainView extends BorderPane {

    private final Canvas canvas = new Canvas(950, 650);
    private final MainViewModel vm = new MainViewModel();

    private final MapRenderer renderer = new MapRenderer();

    public MainView() {
        setPadding(new Insets(10));

        // center map
        setCenter(new StackPane(canvas));

        // right legend
        setRight(buildLegend());

        // simple title
        Label top = new Label("Zones / Fires / Drones");
        top.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");
        setTop(top);

        BorderPane.setMargin(top, new Insets(0,0,10,0));
    }

    public void start() {
        vm.start(); // starts services + refresh loop

        // repaint whenever View-Model says "new data"
        vm.onInvalidate(() -> renderer.render(canvas.getGraphicsContext2D(), canvas.getWidth(), canvas.getHeight(), vm));
    }

    private VBox buildLegend() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(10));
        box.setPrefWidth(220);
        box.setStyle("-fx-background-color: #f6f6f6; -fx-border-color: #ddd;");

        box.getChildren().addAll(
                legendRow(Color.RED, "Active Fire"),
                legendRow(Color.GREEN, "Extinguished Fire"),
                legendRow(Color.LIGHTBLUE, "Drone Idle"),
                legendRow(Color.ORANGE, "Drone En Route / Flight"),
                legendRow(Color.GOLD, "Drone Approach"),
                legendRow(Color.DARKGREEN, "Dropping Agent"),
                legendRow(Color.PURPLE, "Returning to Base"),
                legendRow(Color.CRIMSON, "Drone Fault"),
                legendRow(Color.MEDIUMPURPLE, "Drone Refuel")
        );

        return box;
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