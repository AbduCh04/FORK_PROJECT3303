package com.fireFightingDroneSwarm.frontend.gui;

import com.fireFightingDroneSwarm.frontend.gui.view.MainView;
import com.fireFightingDroneSwarm.inf.constants.Constants;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class MainApp extends Application {

    @Override
    public void start(Stage stage) {
        MainView root = new MainView();
        Scene scene = new Scene(root, 1200, 750);

        stage.setTitle("FireFighting Drone Swarm - GUI");
        stage.setScene(scene);
        stage.show();

        root.start(); // starts ViewModel + services
    }

    public static void main(String[] args) {
        Constants.SetFromRuntimeConfig();

        launch(args);
    }
}