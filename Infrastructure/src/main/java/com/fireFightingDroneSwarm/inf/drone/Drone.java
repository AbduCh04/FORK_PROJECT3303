package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.enums.DroneEnums.DroneStatus;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.NozzleState;
import com.fireFightingDroneSwarm.inf.enums.DroneEvent;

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
    
    // Internal state for movement tracking (Not broadcasted in snapshot)
    private Point2D.Float targetLocation;

    // Simulation Constants
    private static final float MAX_FUEL = 100.0f;
    private static final float MAX_AGENT = 100.0f;
    private static final float FUEL_CONSUMPTION_FLIGHT = 0.5f;
    private static final float FUEL_CONSUMPTION_HOVER = 0.1f;
    private static final float AGENT_DROP_RATE = 5.0f;
    private static final float REFUEL_RATE = 10.0f;
    private static final float REFILL_RATE = 20.0f;

    public Drone() {
        this.targetLocation = new Point2D.Float(0, 0);
    }

    public Drone(int id, float initialAgent, float initialFuel, float initialSpeed, Point2D.Float location) {
        this.id = id;
        this.agentTankLevel = initialAgent;
        this.fuelLevel = initialFuel;
        this.speed = initialSpeed > 0 ? initialSpeed : 10.0f; // Default speed if 0
        this.nozzleState = NozzleState.CLOSED;
        this.status = DroneStatus.IDLE;
        this.arrived = false;
        this.location = location;
        this.targetLocation = new Point2D.Float(location.x, location.y);
    }

    // ---------------------------------------------------------
    // 1. Simulates 1 second (Activities  Evaluation)
    // ---------------------------------------------------------
    public void tick() {
        // Superstate Guard: If we are already faulted, do nothing but wait.
        if (status == DroneStatus.FAULT_DETECTED) {
            return; 
        }

        // Superstate Guard: Check for critical global failures
        if (fuelLevel <= 0) {
            handleEvent(DroneEvent.FAULT_OCCURRED);
            return;
        }

        // Substate 'do' activities
        switch (status) {
            case EN_ROUTE:
            case FLIGHT:
            case BACK_TO_BASE:
                fuelLevel -= FUEL_CONSUMPTION_FLIGHT;
                moveTowardsTarget();

                // Guard: Check if we reached the target coordinate
                if (location.distance(targetLocation) < 2.0) { // 2.0 tolerance
                    if (status == DroneStatus.BACK_TO_BASE) {
                        handleEvent(DroneEvent.LOCATION_REACHED_BASE);
                    } else {
                        handleEvent(DroneEvent.ARRIVAL_SENSOR_TRIGGERED);
                    }
                }
                break;

            case DROPPING_AGENT:
                agentTankLevel -= AGENT_DROP_RATE;
                fuelLevel -= FUEL_CONSUMPTION_HOVER;

                if (agentTankLevel <= 0) {
                    handleEvent(DroneEvent.AGENT_EMPTY);
                } 
                break;

            //case REFUEL:
            // case REFILL_AGENT:
            //     fuelLevel += REFUEL_RATE;
            //     agentTankLevel += REFILL_RATE;

            //     if (fuelLevel >= MAX_FUEL && agentTankLevel >= MAX_AGENT) {
            //         fuelLevel = MAX_FUEL;
            //         agentTankLevel = MAX_AGENT;
            //         transitionTo(DroneStatus.IDLE);
            //     }
            //     break;
                
            case IDLE:
            case APPROACH:
            case ARRIVED:
                fuelLevel -= FUEL_CONSUMPTION_HOVER;
                break;
        }
    }

    // ---------------------------------------------------------
    // 2. The Event Handler (Transitions)
    // ---------------------------------------------------------
    public void handleEvent(DroneEvent event) {
        // Superstate transition: Faults override everything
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
                if (event == DroneEvent.ARRIVAL_SENSOR_TRIGGERED) {
                    transitionTo(DroneStatus.APPROACH);
                }
                break;

            case APPROACH:
            case ARRIVED:
                transitionTo(DroneStatus.DROPPING_AGENT);
                break;

            case DROPPING_AGENT:
                if (event == DroneEvent.AGENT_EMPTY || event == DroneEvent.FIRE_EXTINGUISHED) {
                    if (fuelLevel < 15.0f || agentTankLevel <= 0) {
                        setTargetLocation(new Point2D.Float(0, 0)); // Route back to base
                        transitionTo(DroneStatus.BACK_TO_BASE);
                    } else {
                        transitionTo(DroneStatus.IDLE);
                    }
                }
                break;

            case BACK_TO_BASE:
                if (event == DroneEvent.LOCATION_REACHED_BASE) {
                    transitionTo(DroneStatus.REFUEL);
                }
                break;

            case FAULT_DETECTED:
                if (event == DroneEvent.FAULT_RESOLVED) {
                    transitionTo(DroneStatus.IDLE);
                }
                break;
        }
    }

    // ---------------------------------------------------------
    // 3. State Transition Logic (Entry and Exit Actions)
    // ---------------------------------------------------------
    private void transitionTo(DroneStatus newStatus) {
        // Exit Actions
        if (this.status == DroneStatus.DROPPING_AGENT) {
            setNozzleState(NozzleState.CLOSED);
        }

        this.status = newStatus;

        // Entry Actions
        if (newStatus == DroneStatus.DROPPING_AGENT) {
            setNozzleState(NozzleState.OPENED);
        } else if (newStatus == DroneStatus.FAULT_DETECTED) {
            setNozzleState(NozzleState.CLOSED);
        }
    }

    // ---------------------------------------------------------
    // 4. Movement Logic
    // ---------------------------------------------------------
    private void moveTowardsTarget() {
        if (location.distance(targetLocation) <= speed) {
            location.setLocation(targetLocation);
            return;
        }
        
        // Calculate angle to target and move by 'speed'
        double dx = targetLocation.x - location.x;
        double dy = targetLocation.y - location.y;
        double angle = Math.atan2(dy, dx);
        
        float newX = (float) (location.x + speed * Math.cos(angle));
        float newY = (float) (location.y + speed * Math.sin(angle));
        location.setLocation(newX, newY);
    }
    
    // ---------------------------------------------------------
    // 5. Getters / Setters
    // ---------------------------------------------------------
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    
    public float getAgentTankLevel() { return agentTankLevel; }
    public void setAgentTankLevel(float agentTankLevel) { this.agentTankLevel = agentTankLevel; }
    
    public float getSpeed() { return speed; }
    public void setSpeed(float speed) { this.speed = speed; }
    
    public float getFuelLevel() { return fuelLevel; }
    public void setFuelLevel(float fuelLevel) { this.fuelLevel = fuelLevel; }
    
    public NozzleState getNozzleState() { return nozzleState; }
    public void setNozzleState(NozzleState nozzleState) { this.nozzleState = nozzleState; }
    
    public DroneStatus getStatus() { return status; }
    public void setStatus(DroneStatus status) { this.status = status; }
    
    public boolean isArrived() { return arrived; }
    public void setArrived(boolean arrived) { this.arrived = arrived; }
    
    public Point2D.Float getLocation() { return location; }
    public void setLocation(Point2D.Float location) { this.location = location; }

    public Point2D.Float getTargetLocation() { return targetLocation; }
    public void setTargetLocation(Point2D.Float targetLocation) { this.targetLocation = targetLocation; }

    // ---------------------------------------------------------
    // 6. Snapshot Encoding/Decoding
    // ---------------------------------------------------------
    public DroneSnapshot toSnapshot() {
        return new DroneSnapshot(
                id,
                agentTankLevel,
                speed,
                fuelLevel,
                nozzleState,
                status,
                arrived,
                location
        );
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
    }
}
