package com.fireFightingDroneSwarm.inf.util;

import java.time.LocalTime;

public final class SimLog {

    private SimLog() {}

    public static String sim(long epochSeconds, long elapsedMs) {
        if (epochSeconds < 0) {
            return "[SIM --:--:--] ";
        }
        long absSeconds = epochSeconds + (elapsedMs / 1000);
        return "[SIM " + LocalTime.ofSecondOfDay(absSeconds % 86400) + "] ";
    }

    public static String simRel(long elapsedMs) {
        return "[SIM +" + (elapsedMs / 1000) + "s] ";
    }

    public static String wall() {
        return "[" + LocalTime.now().withNano(0) + "] ";
    }
}
