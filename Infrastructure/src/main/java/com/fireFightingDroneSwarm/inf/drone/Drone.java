package com.fireFightingDroneSwarm.inf.drone;

import com.fireFightingDroneSwarm.inf.enums.DroneEnums.DroneStatus;
import com.fireFightingDroneSwarm.inf.enums.DroneEnums.NozzleState;
import com.fireFightingDroneSwarm.inf.zone.ZoneRepository;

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
    private boolean hardFaultLatched;
    private boolean motionBlocked;
    private boolean nozzleJammed;
    private boolean faultActive;
    private boolean faultHard;
    private long faultProcedureRemainingMs;
    private String faultDetails;
    private boolean faultResolvedSignalPending;
    private boolean currentFaultDeclaredByScheduler;
    private DroneFaultType currentDetectedFaultType;

    private final Object stateLock = new Object();

    private static final float FUEL_CONSUMPTION_FLIGHT = 0.25f;
    private static final float FUEL_CONSUMPTION_HOVER = 0.1f;
    private static final float AGENT_DROP_RATE = 5.0f;
    private static final float REFUEL_RATE = 25.0f;
    private static final float REFILL_RATE = 40.0f;
    private static final float MAX_FUEL_LEVEL = 100.0f;
    private static final float MAX_AGENT_LITERS = 15.0f;
    private static final float MIN_AGENT_FOR_FOLLOW_ON = 10.0f;
    private static final float MIN_FUEL_RESERVE_BUFFER = 10.0f;
    private static final long SOFT_FAULT_RECOVERY_MS = 3_000L;
    private static final long HARD_FAULT_SHUTDOWN_MS = 5_000L;
    private static final Point2D.Float BASE_LOCATION = new Point2D.Float(0, 0);
    private static final double MAX_RETURN_DISTANCE = ZoneRepository.getLongestZoneDistanceFromBase();
    private static final double RETURN_TO_BASE_FUEL_RESERVE = MIN_FUEL_RESERVE_BUFFER;

    public Drone(int id, float initialSpeed, Point2D.Float location) {
        this.id = id;
        this.agentTankLevel = MAX_AGENT_LITERS;
        this.fuelLevel = MAX_FUEL_LEVEL;
        this.speed = initialSpeed > 0 ? initialSpeed : 10.0f;
        this.nozzleState = NozzleState.CLOSED;
        this.status = DroneStatus.IDLE;
        this.arrived = false;
        this.location = location;
        this.targetLocation = new Point2D.Float(0,0);
        this.isExtinguishing = false;
        this.hardFaultLatched = false;
        this.motionBlocked = false;
        this.nozzleJammed = false;
        this.faultActive = false;
        this.faultHard = false;
        this.faultProcedureRemainingMs = 0L;
        this.faultDetails = "";
        this.faultResolvedSignalPending = false;
        this.currentFaultDeclaredByScheduler = false;
        this.currentDetectedFaultType = DroneFaultType.UNKNOWN;
    }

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
        this.hardFaultLatched = false;
        this.motionBlocked = false;
        this.nozzleJammed = false;
        this.faultActive = false;
        this.faultHard = false;
        this.faultProcedureRemainingMs = 0L;
        this.faultDetails = "";
        this.faultResolvedSignalPending = false;
        this.currentFaultDeclaredByScheduler = false;
        this.currentDetectedFaultType = DroneFaultType.UNKNOWN;
    }

    public void tick(float dt) {
        synchronized (stateLock) {
            this.isExtinguishing = false;

            if (status == DroneStatus.FAULT_DETECTED) {
                runFaultProcedureTick(dt);
                return;
            }
            if (status == DroneStatus.SHUTDOWN) {
                return;
            }
            if (fuelLevel <= 0) {
                handleEvent(new FaultDetectedEvent(DroneFaultType.FUEL_DEPLETED, "Fuel depleted", false));
                return;
            }

            switch (status) {
                case EN_ROUTE:
                case BACK_TO_BASE:
                    fuelLevel -= FUEL_CONSUMPTION_FLIGHT * dt;
                    if (!motionBlocked) moveTowardsTarget(dt);
                    if (location.distance(targetLocation) < 2.0) {
                        if (status == DroneStatus.BACK_TO_BASE) handleEvent(BasicDroneEvent.LOCATION_REACHED_BASE);
                        else handleEvent(BasicDroneEvent.ARRIVAL_SENSOR_TRIGGERED);
                    }
                    break;

                case DROPPING_AGENT:
                    if (!nozzleJammed && agentTankLevel > 0) {
                        agentTankLevel -= AGENT_DROP_RATE * dt;
                        if (agentTankLevel < 0f) agentTankLevel = 0f;
                        this.isExtinguishing = true;
                    }
                    fuelLevel -= FUEL_CONSUMPTION_HOVER * dt;
                    if (agentTankLevel <= 0) handleEvent(BasicDroneEvent.AGENT_EMPTY);
                    break;

                case RESUPPLY:
                    fuelLevel = Math.min(MAX_FUEL_LEVEL, fuelLevel + REFUEL_RATE * dt);
                    agentTankLevel = Math.min(MAX_AGENT_LITERS, agentTankLevel + REFILL_RATE * dt);
                    if (fuelLevel >= MAX_FUEL_LEVEL && agentTankLevel >= MAX_AGENT_LITERS) transitionTo(DroneStatus.IDLE);
                    break;

                case IDLE:
                case ARRIVED:
                    fuelLevel -= FUEL_CONSUMPTION_HOVER * dt;
                    break;

                default:
                    break;
            }

            if (fuelLevel < 0f) fuelLevel = 0f;
        }
    }

    /**
     * Handles drone events and returns whether the event was accepted.
     */
    public boolean handleEvent(DroneEvent event) {
        synchronized (stateLock) {
            if (event.type() == DroneEventType.FAULT_INJECTED) {
                if (event instanceof FaultInjectedEvent injectedEvent) {
                    applyFaultInjection(injectedEvent);
                    return true;
                }
                return false;
            }

            if (event.type() == DroneEventType.FAULT_DETECTED) {
                if (event instanceof FaultDetectedEvent detectedEvent) {
                    enterFaultMode(
                            detectedEvent.faultType(),
                            detectedEvent.isHardFault(),
                            detectedEvent.details(),
                            detectedEvent.schedulerDeclared()
                    );
                    return true;
                }
                return false;
            }

            if (event.type() == DroneEventType.MISSION_RECEIVED) {
                MissionReceivedEvent missionEvent = (MissionReceivedEvent) event;
                return applyMissionReceived(missionEvent);
            }

            switch (status) {
                case EN_ROUTE:
                    if (event.type() == DroneEventType.ARRIVAL_SENSOR_TRIGGERED) {
                        transitionTo(DroneStatus.ARRIVED);
                        return true;
                    }
                    return false;

                case DROPPING_AGENT:
                    if (event.type() == DroneEventType.AGENT_EMPTY) {
                        setTargetLocation(new Point2D.Float(0, 0));
                        transitionTo(DroneStatus.BACK_TO_BASE);
                        return true;
                    }
                    if (event.type() == DroneEventType.MISSION_ACCOMPLISHED) {
                        setTargetLocation(new Point2D.Float(0, 0));
                        transitionTo(DroneStatus.IDLE);
                        handleMissionAccomplished();
                        return true;
                    }
                    return false;

                case BACK_TO_BASE:
                    if (event.type() == DroneEventType.LOCATION_REACHED_BASE) {
                        if (hardFaultLatched) transitionTo(DroneStatus.FAULT_DETECTED);
                        else transitionTo(DroneStatus.RESUPPLY);
                        return true;
                    }
                    return false;

                case FAULT_DETECTED:
                    if (event.type() == DroneEventType.FAULT_RESOLVED) {
                        hardFaultLatched = false;
                        faultHard = false;
                        faultActive = false;
                        currentFaultDeclaredByScheduler = false;
                        currentDetectedFaultType = DroneFaultType.UNKNOWN;
                        faultResolvedSignalPending = true;
                        transitionTo(DroneStatus.IDLE);
                        return true;
                    }
                    return false;

                case ARRIVED:
                    if (event.type() == DroneEventType.DROP_COMMAND_RECEIVED) {
                        transitionTo(DroneStatus.DROPPING_AGENT);
                        return true;
                    }
                    return false;

                default:
                    return false;
            }
        }
    }

    private void handleMissionAccomplished() {
        if (canContinueAfterService()) {
            transitionTo(DroneStatus.IDLE);
            return;
        }
        setTargetLocation(new Point2D.Float(0, 0));
        transitionTo(DroneStatus.BACK_TO_BASE);
    }

    private boolean canContinueAfterService() {
        return agentTankLevel >= MIN_AGENT_FOR_FOLLOW_ON
                && fuelLevel >= estimateFuelRequiredForFollowOn();
    }

    private float estimateFuelRequiredForFollowOn() {
        float safeSpeed = Math.max(1.0f, speed);
        float fuelToReturnToBase = (float) (MAX_RETURN_DISTANCE / safeSpeed) * FUEL_CONSUMPTION_FLIGHT;
        return fuelToReturnToBase + (float) RETURN_TO_BASE_FUEL_RESERVE;
    }

    private void applyFaultInjection(FaultInjectedEvent injectedEvent) {
        faultDetails = injectedEvent.details();
        switch (injectedEvent.faultType()) {
            case NOZZLE_OR_BAY_DOOR_JAMMED -> nozzleJammed = true;
            case STUCK_MID_FLIGHT, ARRIVAL_SENSOR_FAILURE -> motionBlocked = true;
            case FUEL_DEPLETED -> {
                // Fuel depletion is detected from runtime state, not injected parameters.
            }
            case UNKNOWN -> {
                // Unknown injection does not mutate movement/nozzle parameters.
            }
        }
    }

    private boolean applyMissionReceived(MissionReceivedEvent missionEvent) {
        if (status == DroneStatus.FAULT_DETECTED || status == DroneStatus.SHUTDOWN) return false;
        if (status == DroneStatus.IDLE
                || status == DroneStatus.EN_ROUTE
                || status == DroneStatus.ARRIVED
                || status == DroneStatus.BACK_TO_BASE) {
            float requiredFuel = requiredFuelForMissionFromCurrentLocation(
                    missionEvent.targetLocation(),
                    missionEvent.plannedDropAmount()
            );
            if (fuelLevel < requiredFuel) {
                return false;
            }
            setTargetLocation(missionEvent.targetLocation());
            resetMissionState();
            transitionTo(DroneStatus.EN_ROUTE);
            return true;
        }
        return false;
    }

    private float requiredFuelForMissionFromCurrentLocation(Point2D.Float fireLocation, float plannedDropAmount) {
        if (fireLocation == null) return Float.MAX_VALUE;
        float safeSpeed = Math.max(1.0f, speed);
        float clampedDrop = Math.max(0f, plannedDropAmount);

        float fuelToFire = (float) (location.distance(fireLocation) / safeSpeed) * FUEL_CONSUMPTION_FLIGHT;
        float fuelWhileDropping = (clampedDrop / AGENT_DROP_RATE) * FUEL_CONSUMPTION_HOVER;
        float fuelToBase = (float) (fireLocation.distance(BASE_LOCATION) / safeSpeed) * FUEL_CONSUMPTION_FLIGHT;
        return fuelToFire + fuelWhileDropping + fuelToBase + MIN_FUEL_RESERVE_BUFFER;
    }

    private void enterFaultMode(DroneFaultType faultType, boolean hard, String details, boolean schedulerDeclared) {
        faultActive = true;
        faultHard = hard;
        hardFaultLatched = hardFaultLatched || hard;
        currentDetectedFaultType = faultType == null ? DroneFaultType.UNKNOWN : faultType;
        faultDetails = details == null ? "" : details;
        faultProcedureRemainingMs = hard ? HARD_FAULT_SHUTDOWN_MS : SOFT_FAULT_RECOVERY_MS;
        currentFaultDeclaredByScheduler = schedulerDeclared;
        transitionTo(DroneStatus.FAULT_DETECTED);
    }

    private void runFaultProcedureTick(float dt) {
        if (!faultActive) return;
        faultProcedureRemainingMs = Math.max(0L, faultProcedureRemainingMs - (long) (dt * 1000f));
        if (faultProcedureRemainingMs > 0L) return;

        if (faultHard) {
            faultProcedureRemainingMs = 0L;
            faultActive = false;
            transitionTo(DroneStatus.SHUTDOWN);
        } else {
            faultActive = false;
            motionBlocked = false;
            currentFaultDeclaredByScheduler = false;
            currentDetectedFaultType = DroneFaultType.UNKNOWN;
            faultResolvedSignalPending = true;
            transitionTo(DroneStatus.IDLE);
        }
    }

    private void resetMissionState() {
        this.arrived = false;
        this.isExtinguishing = false;
        setNozzleState(NozzleState.CLOSED);
    }

    public void abortMission() {
        synchronized (stateLock) {
            if (status == DroneStatus.FAULT_DETECTED
                    || status == DroneStatus.RESUPPLY
                    || status == DroneStatus.BACK_TO_BASE
                    || status == DroneStatus.SHUTDOWN) {
                return;
            }
            setTargetLocation(new Point2D.Float(0, 0));
            transitionTo(DroneStatus.BACK_TO_BASE);
        }
    }


    private void transitionTo(DroneStatus newStatus) {
        if (this.status == DroneStatus.DROPPING_AGENT) setNozzleState(NozzleState.CLOSED);
        this.status = newStatus;
        this.arrived = (newStatus == DroneStatus.DROPPING_AGENT || newStatus == DroneStatus.ARRIVED);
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
        location.setLocation(
                (float) (location.x + distanceToMove * Math.cos(angle)),
                (float) (location.y + distanceToMove * Math.sin(angle))
        );
    }

    public int getId() {
        return id;
    }

    public synchronized float getAgentTankLevel() {
        return agentTankLevel;
    }

    public synchronized void setAgentTankLevel(float agentTankLevel) {
        this.agentTankLevel = agentTankLevel;
    }

    public synchronized float getSpeed() {
        return speed;
    }

    public synchronized float getFuelLevel() {
        return fuelLevel;
    }

    public synchronized NozzleState getNozzleState() {
        return nozzleState;
    }

    public synchronized void setNozzleState(NozzleState nozzleState) {
        this.nozzleState = nozzleState;
    }

    public synchronized DroneStatus getStatus() {
        return status;
    }

    public synchronized DroneFaultType classifyCurrentFault() {
        if (currentDetectedFaultType != null && currentDetectedFaultType != DroneFaultType.UNKNOWN) {
            return currentDetectedFaultType;
        }
        if (hardFaultLatched || nozzleJammed) return DroneFaultType.NOZZLE_OR_BAY_DOOR_JAMMED;
        if (motionBlocked) return DroneFaultType.STUCK_MID_FLIGHT;
        return DroneFaultType.UNKNOWN;
    }

    public synchronized boolean consumeFaultResolvedSignal() {
        if (!faultResolvedSignalPending) return false;
        faultResolvedSignalPending = false;
        return true;
    }

    public synchronized boolean isFaultHard() {
        return faultHard || hardFaultLatched;
    }

    public synchronized String getFaultDetails() {
        return faultDetails == null ? "" : faultDetails;
    }

    public synchronized boolean isCurrentFaultSchedulerDeclared() {
        return currentFaultDeclaredByScheduler;
    }

    public synchronized DroneFaultType getCurrentDetectedFaultType() {
        return currentDetectedFaultType;
    }

    public synchronized boolean isMotionBlocked() {
        return motionBlocked;
    }

    public synchronized boolean isArrived() {
        return arrived;
    }


    public synchronized Point2D.Float getLocation() {
        return new Point2D.Float(location.x, location.y);
    }

    public synchronized void setTargetLocation(Point2D.Float targetLocation) {
        this.targetLocation = new Point2D.Float(targetLocation.x, targetLocation.y);
    }

    public synchronized boolean isExtinguishing() {
        return isExtinguishing;
    }

    public synchronized DroneSnapshot toSnapshot() {
        return new DroneSnapshot(id, agentTankLevel, speed, fuelLevel, nozzleState, status, arrived,
                new Point2D.Float(location.x, location.y), isExtinguishing, motionBlocked, currentDetectedFaultType);
    }

    public synchronized void applySnapshot(DroneSnapshot s) {
        this.id = s.id();
        this.agentTankLevel = s.agentTankLevel();
        this.speed = s.speed();
        this.fuelLevel = s.fuelLevel();
        this.nozzleState = s.nozzleState();
        this.status = s.status();
        this.arrived = s.isArrived();
        this.location = new Point2D.Float(s.location().x, s.location().y);
        this.isExtinguishing = s.isExtinguishing();
        this.motionBlocked = s.motionBlocked();
        this.currentDetectedFaultType = s.detectedFaultType();
    }
}
