package com.fireFightingDroneSwarm.inf.fire;

import com.fireFightingDroneSwarm.inf.enums.MissionState;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class Mission {
    // Persistent mission identity (incident lifetime, not stage lifetime)
    private int missionId;
    private int fireIncidentId;
    private MissionState missionState;

    // Policy-rich in-memory state
    private Integer activeStageId;
    private Integer activeDroneId;
    private int stageCount;
    private int completedStageCount;
    private int assignmentAttempts;
    private final Set<Integer> servicedDroneIds = new HashSet<>();

    public Mission(int missionId, int fireIncidentId, MissionState missionState) {
        this.missionId = missionId;
        this.fireIncidentId = fireIncidentId;
        this.missionState = missionState;
    }

    // Compatibility ctor for old call sites; droneId becomes current active drone if present.
    public Mission(int missionId, int fireIncidentId, int droneId, MissionState missionState) {
        this(missionId, fireIncidentId, missionState);
        this.activeDroneId = droneId;
        this.servicedDroneIds.add(droneId);
    }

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

    public MissionState getMissionState() {
        return missionState;
    }

    public void setMissionState(MissionState missionState) {
        this.missionState = missionState;
    }

    public Integer getActiveStageId() {
        return activeStageId;
    }

    public void setActiveStageId(Integer activeStageId) {
        this.activeStageId = activeStageId;
    }

    public Integer getActiveDroneId() {
        return activeDroneId;
    }

    public void setActiveDroneId(Integer activeDroneId) {
        this.activeDroneId = activeDroneId;
    }

    public int getStageCount() {
        return stageCount;
    }

    public void incrementStageCount() {
        this.stageCount++;
    }

    public int getCompletedStageCount() {
        return completedStageCount;
    }

    public void incrementCompletedStageCount() {
        this.completedStageCount++;
    }

    public int getAssignmentAttempts() {
        return assignmentAttempts;
    }

    public void incrementAssignmentAttempts() {
        this.assignmentAttempts++;
    }

    public Set<Integer> getServicedDroneIds() {
        return Collections.unmodifiableSet(servicedDroneIds);
    }

    public void addServicedDroneId(int droneId) {
        servicedDroneIds.add(droneId);
    }
}