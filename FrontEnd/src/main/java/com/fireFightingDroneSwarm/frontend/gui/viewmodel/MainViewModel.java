package com.fireFightingDroneSwarm.frontend.gui.viewmodel;

import com.fireFightingDroneSwarm.frontend.service.DroneManagementService;
import com.fireFightingDroneSwarm.frontend.service.FireIncidentService;
import com.fireFightingDroneSwarm.frontend.service.SysSchedulerService;
import com.fireFightingDroneSwarm.inf.drone.DroneSnapshot;
import com.fireFightingDroneSwarm.inf.fire.FireIncidentSnapshot;
import com.fireFightingDroneSwarm.inf.fire.MissionStageSnapshot;
import com.fireFightingDroneSwarm.inf.msg.NetUtil;
import com.fireFightingDroneSwarm.inf.zone.Zone;
import com.fireFightingDroneSwarm.inf.zone.ZoneRepository;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;

import java.net.InetAddress;
import java.util.List;

public class MainViewModel {

    // shared static config
    private final List<Zone> zones = ZoneRepository.getZones();

    // latest state caches (immutable snapshot lists)
    private volatile List<FireIncidentSnapshot> fires = List.of();
    private volatile List<DroneSnapshot> drones = List.of();
    private volatile List<MissionStageSnapshot> missions = List.of();

    // services
    private DroneManagementService droneSvc;
    private FireIncidentService fireSvc;
    private SysSchedulerService schedulerSvc;

    // repaint callback
    private Runnable invalidate = () -> {};

    // refresh loop (pull latest snapshots from services)
    private Timeline refreshLoop;

    public void start() {
        try {
            //Use centralized loopback resolution to keep networking configuration consistent across services
            InetAddress host = NetUtil.loopbackAddress();

            droneSvc = new DroneManagementService(host);
            fireSvc = new FireIncidentService(host);
            schedulerSvc = new SysSchedulerService(host);

            droneSvc.start();
            fireSvc.start();
            schedulerSvc.start();

            refreshLoop = new Timeline(new KeyFrame(Duration.millis(1000), e -> refreshFromServices()));
            refreshLoop.setCycleCount(Timeline.INDEFINITE);
            refreshLoop.play();

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void refreshFromServices() {
        fires = fireSvc.getLatest();
        drones = droneSvc.getLatest();
        missions = schedulerSvc.getLatestMissions();

        invalidate.run();
    }

    public void onInvalidate(Runnable r) {
        this.invalidate = r != null ? r : () -> {};
        this.invalidate.run(); // paint once immediately
    }

    //  View-Model --> getters for renderer
    public List<Zone> getZones() { return zones; }
    public List<FireIncidentSnapshot> getFires() { return fires; }
    public List<DroneSnapshot> getDrones() { return drones; }
    public List<MissionStageSnapshot> getMissions() { return missions; }
}