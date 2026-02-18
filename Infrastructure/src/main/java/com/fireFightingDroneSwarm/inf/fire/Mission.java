package com.fireFightingDroneSwarm.inf.fire;

import com.fireFightingDroneSwarm.inf.enums.MissionState;

public class Mission {
    private int  missionId;
    private int fireIncidentId;
    private int droneId;
    private MissionState missionState;

    public Mission(int missionId, int fireIncidentId, int droneId, MissionState missionState) {
        this.missionId = missionId;
        this.fireIncidentId = fireIncidentId;
        this.droneId = droneId;
        this.missionState = missionState;
    }

    /**
     * region getters and setters
     */
    public int getMissionId() {
        return missionId;
    }

    public void setMissionId(int missionId) {
        this.missionId = missionId;
    }

    public int getFireIncidentId() {
        return fireIncidentId;
    }

    public void setFireIncidentId(int fireIncidentId) {
        this.fireIncidentId = fireIncidentId;
    }

    public int getDroneId() {
        return droneId;
    }

    public void setDroneId(int droneId) {
        this.droneId = droneId;
    }

    public MissionState getMissionState() {
        return missionState;
    }

    public void setMissionState(MissionState missionState) {
        this.missionState = missionState;
    }
}