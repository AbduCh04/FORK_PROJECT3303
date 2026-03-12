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
    private boolean isExtinguishing; // <--- NEW

    // Simulation Constants
    private static final float FUEL_CONSUMPTION_FLIGHT = 0.5f;
    private static final float FUEL_CONSUMPTION_HOVER = 0.1f;
    private static final float AGENT_DROP_RATE = 5.0f;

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
        this.isExtinguishing = false; // Reset flag every tick

        if (status == DroneStatus.FAULT_DETECTED) return;
        if (fuelLevel <= 0) {
            handleEvent(DroneEvent.FAULT_OCCURRED);
            return;
        }

        switch (status) {
            case EN_ROUTE:
            case FLIGHT:
            case BACK_TO_BASE:
                fuelLevel -= FUEL_CONSUMPTION_FLIGHT * dt;
                moveTowardsTarget(dt);
                if (location.distance(targetLocation) < 2.0) {
                    if (status == DroneStatus.BACK_TO_BASE) handleEvent(DroneEvent.LOCATION_REACHED_BASE);
                    else handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);
                }
                break;

            case DROPPING_AGENT:
                if (agentTankLevel > 0) {
                    agentTankLevel -= AGENT_DROP_RATE * dt;
                    this.isExtinguishing = true; // <--- Set flag
                }
                fuelLevel -= FUEL_CONSUMPTION_HOVER * dt;

                if (agentTankLevel <= 0) {
                    handleEvent(DroneEvent.AGENT_EMPTY);
                }
                break;

            case IDLE:
            case ARRIVED:
                fuelLevel -= FUEL_CONSUMPTION_HOVER * dt;
                break;
            case APPROACH:
                fuelLevel -= FUEL_CONSUMPTION_HOVER;
                handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);
                break;
        }
    }

    public void handleEvent(DroneEvent event) {
        if (event == DroneEvent.FAULT_OCCURRED) {
            transitionTo(DroneStatus.FAULT_DETECTED);
            return;
        }

        switch (status) {
            case IDLE:
                if (event == DroneEvent.MISSION_RECEIVED) {
                    this.arrived = false;
                    transitionTo(DroneStatus.EN_ROUTE);
                }
                break;
            case EN_ROUTE:
            case FLIGHT:
                if (event == DroneEvent.ARRIVAL_SENSOR_TRIGGERED) transitionTo(DroneStatus.APPROACH);
                break;
            case APPROACH:
            case ARRIVED:
                transitionTo(DroneStatus.DROPPING_AGENT);
                break;
            case DROPPING_AGENT:
                if (event == DroneEvent.AGENT_EMPTY || event == DroneEvent.FIRE_EXTINGUISHED) {
                    if (fuelLevel < 15.0f || agentTankLevel <= 0) {
                        setTargetLocation(new Point2D.Float(0, 0));
                        transitionTo(DroneStatus.BACK_TO_BASE);
                    } else {
                        transitionTo(DroneStatus.IDLE);
                    }
                }
                break;
            case BACK_TO_BASE:
                if (event == DroneEvent.LOCATION_REACHED_BASE) transitionTo(DroneStatus.REFUEL);
                break;
            case FAULT_DETECTED:
                if (event == DroneEvent.FAULT_RESOLVED) transitionTo(DroneStatus.IDLE);
                break;
        }
    }

    private void transitionTo(DroneStatus newStatus) {
        if (this.status == DroneStatus.DROPPING_AGENT) setNozzleState(NozzleState.CLOSED);
        this.status = newStatus;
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