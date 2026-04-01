package com.fireFightingDroneSwarm.inf.fire;

import com.fireFightingDroneSwarm.inf.enums.MissionState;

import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class Mission {
    // Persistent mission identity (incident lifetime, not stage lifetime)
    private int missionId;
    private int fireIncidentId;
    private MissionState missionState;

    // Policy-rich in-memory state
    private Integer activeStageId;
    private Integer activeDroneId;
    private final Set<Integer> activeStageIds = new LinkedHashSet<>();
    private final Set<Integer> activeDroneIds = new LinkedHashSet<>();
    private int stageCount;
    private int completedStageCount;
    private int assignmentAttempts;
    private final Set<Integer> servicedDroneIds = new HashSet<>();
    private final Deque<MissionStageSnapshot> plannedStages = new LinkedList<>();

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
        activeStageIds.clear();
        if (activeStageId != null) activeStageIds.add(activeStageId);
    }

    public Integer getActiveDroneId() {
        return activeDroneId;
    }

    public void setActiveDroneId(Integer activeDroneId) {
        this.activeDroneId = activeDroneId;
        activeDroneIds.clear();
        if (activeDroneId != null) activeDroneIds.add(activeDroneId);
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

    public int getPlannedStageCount() {
        return plannedStages.size();
    }

    public void addActiveAssignment(int stageId, int droneId) {
        activeStageIds.add(stageId);
        activeDroneIds.add(droneId);
        activeStageId = stageId;
        activeDroneId = droneId;
    }

    public void removeActiveAssignment(int stageId, int droneId) {
        activeStageIds.remove(stageId);
        activeDroneIds.remove(droneId);
        activeStageId = activeStageIds.isEmpty() ? null : activeStageIds.iterator().next();
        activeDroneId = activeDroneIds.isEmpty() ? null : activeDroneIds.iterator().next();
    }

    public Set<Integer> getActiveStageIds() {
        return Collections.unmodifiableSet(activeStageIds);
    }

    public Set<Integer> getActiveDroneIds() {
        return Collections.unmodifiableSet(activeDroneIds);
    }

    public void enqueueStage(MissionStageSnapshot stage) {
        plannedStages.addLast(stage);
    }

    public MissionStageSnapshot peekPlannedStage() {
        return plannedStages.peekFirst();
    }

    public List<MissionStageSnapshot> getPlannedStages() {
        return List.copyOf(plannedStages);
    }

    public float getPlannedAgentTotal() {
        float total = 0.0f;
        for (MissionStageSnapshot stage : plannedStages) {
            total += stage.plannedDropAmount();
        }
        return total;
    }

    public MissionStageSnapshot pollPlannedStageIfReady(long nowMs) {
        MissionStageSnapshot next = plannedStages.peekFirst();
        if (next == null) return null;
        if (next.dispatchNotBeforeMs() > nowMs) return null;
        return plannedStages.pollFirst();
    }

    public boolean hasPlannedStages() {
        return !plannedStages.isEmpty();
    }

    public void clearPlannedStages() {
        plannedStages.clear();
    }

    public List<MissionStageSnapshot> drainPlannedStages() {
        List<MissionStageSnapshot> drained = new LinkedList<>();
        MissionStageSnapshot next;
        while ((next = plannedStages.pollFirst()) != null) {
            drained.add(next);
        }
        return drained;
    }
}
