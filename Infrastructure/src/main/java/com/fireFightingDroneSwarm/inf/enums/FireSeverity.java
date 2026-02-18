package com.fireFightingDroneSwarm.inf.enums;

public enum FireSeverity {
    LOW(10),
    MODERATE(20),
    HIGH(30);

    private final int agentNeeded;

    FireSeverity(int agentNeeded) {
        this.agentNeeded = agentNeeded;
    }

    public int agentNeeded() {
        return agentNeeded;
    }
}