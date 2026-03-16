package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.enums.DroneEnums.DroneStatus;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.NozzleState;
import java.awt.geom.Point2D;

public class Drone {

    private int id;
    private float agentTankLevel;
    private float speed;
    private float fuelLevel;
    private NozzleState nozzleState;
    private DroneStatus status;
    private boolean arrived;
    private Point2D.Float location;

    // Internal state
    private Point2D.Float targetLocation;
    private boolean isExtinguishing;

    // Simulation Constants
    private static final float FUEL_CONSUMPTION_FLIGHT = 0.5f;
    private static final float FUEL_CONSUMPTION_HOVER = 0.1f;
    private static final float AGENT_DROP_RATE = 5.0f;
    private static final float REFUEL_RATE = 25.0f;
    private static final float REFILL_RATE = 40.0f;
    private static final float MAX_LEVEL = 100.0f;

    public Drone(int id, float initialAgent, float initialFuel, float initialSpeed, Point2D.Float location) {
        this.id = id;
        this.agentTankLevel = initialAgent;
        this.fuelLevel = initialFuel;
        this.speed = initialSpeed > 0 ? initialSpeed : 10.0f;
        this.nozzleState = NozzleState.CLOSED;
        this.status = DroneStatus.IDLE;
        this.arrived = false;
        this.location = location;
        this.targetLocation = new Point2D.Float(location.x, location.y);
        this.isExtinguishing = false;
    }

    public void tick(float dt) {
        this.isExtinguishing = false;

        if (status == DroneStatus.FAULT_DETECTED) return;
        if (fuelLevel <= 0) {
            handleEvent(DroneEvent.FAULT_OCCURRED);
            return;
        }

        switch (status) {
            case EN_ROUTE: //both consume fuel and move towards target
            case BACK_TO_BASE:
                fuelLevel -= FUEL_CONSUMPTION_FLIGHT * dt;
                moveTowardsTarget(dt);
                if (location.distance(targetLocation) < 2.0 && status == DroneStatus.BACK_TO_BASE) {
                    handleEvent(DroneEvent.LOCATION_REACHED_BASE);
                }
                break;

            case DROPPING_AGENT:
                if (agentTankLevel > 0) {
                    agentTankLevel -= AGENT_DROP_RATE * dt;
                    if (agentTankLevel < 0f) agentTankLevel = 0f;
                    this.isExtinguishing = true;
                }
                fuelLevel -= FUEL_CONSUMPTION_HOVER * dt;
                if (agentTankLevel <= 0) handleEvent(DroneEvent.AGENT_EMPTY);
                break;

            case RESUPPLY:
                fuelLevel = Math.min(MAX_LEVEL, fuelLevel + REFUEL_RATE * dt);
                agentTankLevel = Math.min(MAX_LEVEL, agentTankLevel + REFILL_RATE * dt);
                if (fuelLevel >= MAX_LEVEL && agentTankLevel >= MAX_LEVEL) transitionTo(DroneStatus.IDLE);
                break;

            case IDLE:
                fuelLevel -= FUEL_CONSUMPTION_HOVER * dt;
                break;

            default:
                break;
        }

        if (fuelLevel < 0f) fuelLevel = 0f;
    }

    public void handleEvent(DroneEvent event) {
        if (event == DroneEvent.FAULT_OCCURRED) {
            transitionTo(DroneStatus.FAULT_DETECTED);
            return;
        }

        if (event == DroneEvent.MISSION_RECEIVED) {
            if (status == DroneStatus.IDLE) {
                // Clean start — no prior mission state to clean up.
                resetMissionState();
                transitionTo(DroneStatus.EN_ROUTE);
                return;
            }
            if (status == DroneStatus.EN_ROUTE) {
                // Reroute: already flying, just redirect.
                // Target has already been updated by DroneManagement before this event.
                // Clear arrival flag so the new zone triggers arrival correctly.
                resetMissionState();
                // Stay in EN_ROUTE — transitionTo is still needed to re-fire nozzle/state guards.
                transitionTo(DroneStatus.EN_ROUTE);
                return;
            }
            // All other states (DROPPING_AGENT, RESUPPLY, BACK_TO_BASE, FAULT_DETECTED) reject the mission.
            // DroneManagement's canAcceptMission guard should prevent reaching here for blocked states.
            return;
        }

        switch (status) {
            case EN_ROUTE:
                if (event == DroneEvent.ARRIVAL_SENSOR_TRIGGERED) {
                    transitionTo(DroneStatus.ARRIVED);
                }
                break;

            case DROPPING_AGENT:
                if (event == DroneEvent.AGENT_EMPTY) {
                    setTargetLocation(new Point2D.Float(0, 0));
                    transitionTo(DroneStatus.BACK_TO_BASE);
                } else if (event == DroneEvent.MISSION_ACCOMPLISHED) {
                    if (fuelLevel < 15.0f) {//if fuel is low after mission, return to base for resupply. Otherwise, wait for next mission assignment.
                        setTargetLocation(new Point2D.Float(0, 0));
                        transitionTo(DroneStatus.BACK_TO_BASE);
                    } else {
                        transitionTo(DroneStatus.IDLE); //stay idle at the fire zone after mission accomplished, waiting for next mission assignment.
                    }
                }
                break;

            case BACK_TO_BASE:
                if (event == DroneEvent.LOCATION_REACHED_BASE) {
                    transitionTo(DroneStatus.RESUPPLY);
                }
                break;

            case FAULT_DETECTED:
                if (event == DroneEvent.FAULT_RESOLVED) transitionTo(DroneStatus.IDLE);
                break;

            case ARRIVED:
                if (event == DroneEvent.DROP_COMMAND_RECEIVED) {
                    transitionTo(DroneStatus.DROPPING_AGENT);
                }
                break;
            default:
                break;
        }
    }

    /**
     * Resets all mission-scoped state flags.
     * Called at every mission boundary (new dispatch or reroute) so stale state
     * from a previous mission never leaks into the next one.
     * Does NOT touch fuel, agent tank, speed, or location — those are drone-scoped.
     */
    private void resetMissionState() {
        this.arrived = false;
        this.isExtinguishing = false;
        setNozzleState(NozzleState.CLOSED);
    }

    /**
     * Called by DroneManagement when the scheduler removes a mission with no replacement.
     * Bypasses the event system — no new event needed; the management layer owns this decision.
     * Blocked states (RESUPPLY, BACK_TO_BASE, FAULT_DETECTED) are left untouched.
     */
    public void abortMission() {
        if (status == DroneStatus.FAULT_DETECTED
                || status == DroneStatus.RESUPPLY
                || status == DroneStatus.BACK_TO_BASE) {
            return;
        }
        setTargetLocation(new Point2D.Float(0, 0));
        transitionTo(DroneStatus.BACK_TO_BASE);
    }

    private void transitionTo(DroneStatus newStatus) {
        if (this.status == DroneStatus.DROPPING_AGENT) setNozzleState(NozzleState.CLOSED);
        this.status = newStatus;
        // arrived=true while the drone is actively suppressing at the zone
        this.arrived = (newStatus == DroneStatus.DROPPING_AGENT||newStatus == DroneStatus.ARRIVED);
        if (newStatus == DroneStatus.DROPPING_AGENT) setNozzleState(NozzleState.OPENED);
        else if (newStatus == DroneStatus.FAULT_DETECTED) setNozzleState(NozzleState.CLOSED);
    }

    private void moveTowardsTarget(float dt) {
        float distanceToMove = speed * dt;
        if (location.distance(targetLocation) <= distanceToMove) {
            location.setLocation(targetLocation);
            return;
        }
        double dx = targetLocation.x - location.x;
        double dy = targetLocation.y - location.y;
        double angle = Math.atan2(dy, dx);
        location.setLocation((float) (location.x + distanceToMove * Math.cos(angle)), (float) (location.y + distanceToMove * Math.sin(angle)));
    }

    // Getters/Setters
    public int getId() { return id; }
    public float getAgentTankLevel() { return agentTankLevel; }
    public void setAgentTankLevel(float agentTankLevel) { this.agentTankLevel = agentTankLevel; }
    public float getSpeed() { return speed; }
    public float getFuelLevel() { return fuelLevel; }
    public NozzleState getNozzleState() { return nozzleState; }
    public void setNozzleState(NozzleState nozzleState) { this.nozzleState = nozzleState; }
    public DroneStatus getStatus() { return status; }
    public boolean isArrived() { return arrived; }
    public void setArrived(boolean arrived) { this.arrived = arrived; }
    public Point2D.Float getLocation() { return location; }
    public void setTargetLocation(Point2D.Float targetLocation) { this.targetLocation = targetLocation; }
    public boolean isExtinguishing() { return isExtinguishing; }

    public DroneSnapshot toSnapshot() {
        return new DroneSnapshot(id, agentTankLevel, speed, fuelLevel, nozzleState, status, arrived, location, isExtinguishing);
    }

    public void applySnapshot(DroneSnapshot s) {
        this.id = s.id();
        this.agentTankLevel = s.agentTankLevel();
        this.speed = s.speed();
        this.fuelLevel = s.fuelLevel();
        this.nozzleState = s.nozzleState();
        this.status = s.status();
        this.arrived = s.isArrived();
        this.location = s.location();
        this.isExtinguishing = s.isExtinguishing();
    }
}

