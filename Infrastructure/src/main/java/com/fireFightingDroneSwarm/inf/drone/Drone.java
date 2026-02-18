package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.enums.DroneEnums.DroneStatus;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.NozzleState;

import java.awt.geom.Point2D;

/**
 * Use DroneSnapshot and DroneCodec for UDP serialization.
 */
public class Drone {

    private int id;
    private float agentTankLevel;
    private float speed;
    private float fuelLevel;
    private NozzleState nozzleState;
    private DroneStatus status;
    private boolean arrived;
    private Point2D.Float location;

    public Drone(int id, float initialAgent, float initialFuel, float initialSpeed, Point2D.Float location) {
        this.id = id;
        this.agentTankLevel = initialAgent;
        this.fuelLevel = initialFuel;
        this.speed = initialSpeed;
        this.nozzleState = NozzleState.CLOSED;
        this.status = DroneStatus.IDLE;
        this.arrived = false;
        this.location = location;
    }

    public Drone() {}

    // ----- getters -----
    public int getId() { return id; }
    public float getAgentTankLevel() { return agentTankLevel; }
    public float getSpeed() { return speed; }
    public float getFuelLevel() { return fuelLevel; }
    public NozzleState getNozzleState() { return nozzleState; }
    public DroneStatus getStatus() { return status; }
    public boolean isArrived() { return arrived; }
    public Point2D.Float getLocation() { return location; }

    // ----- setters -----
    public void setId(int id) { this.id = id; }
    public void setAgentTankLevel(float agentTankLevel) { this.agentTankLevel = agentTankLevel; }
    public void setSpeed(float speed) { this.speed = speed; }
    public void setFuelLevel(float fuelLevel) { this.fuelLevel = fuelLevel; }
    public void setNozzleState(NozzleState nozzleState) { this.nozzleState = nozzleState; }
    public void setStatus(DroneStatus status) { this.status = status; }
    public void setArrived(boolean arrived) { this.arrived = arrived; }
    public void setLocation(Point2D.Float location) { this.location = location; }

    /**
     * ----- Region logic -----
     */
    public void tick() {
        if (status != DroneStatus.FAULT_DETECTED) {
            if (fuelLevel < 10.0f) status = DroneStatus.REFUEL;
            if (agentTankLevel < 5.0f) status = DroneStatus.REFILL_AGENT;
        }
    }

    // onFly()
    // calculateFuelConsumption()
    // calculateAgentConsumption()
    // isArrived()


    // ----- status conversion (from , to)(for UDP) -----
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