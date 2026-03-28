package com.fireFightingDroneSwarm.inf.msg;

import com.fireFightingDroneSwarm.inf.constants.Constants;

import java.net.SocketAddress;
import java.util.concurrent.ThreadLocalRandom;

import java.net.*;
import java.util.*;

public final class NetUtil {
    private NetUtil() {
    }

    private static final String PACKET_LOSS_ENABLED_PROPERTY = "ffds.packetLoss.enabled";
    private static final String PACKET_LOSS_PROBABILITY_PROPERTY = "ffds.packetLoss.probability";
    private static final String PACKET_LOSS_ENABLED_ENV = "FFDS_PACKET_LOSS_ENABLED";
    private static final String PACKET_LOSS_PROBABILITY_ENV = "FFDS_PACKET_LOSS_PROBABILITY";

    private static volatile Boolean runtimePacketLossEnabled = null;
    private static volatile Double runtimePacketLossProbability = null;

    /**
     * Resolves the project's shared loopback host.
     *
     * @return the InetAddress for the configured local host
     */
    public static InetAddress loopbackAddress() {
        try {
            return InetAddress.getByName(Constants.LOOPBACK_HOST);
        } catch (UnknownHostException e) {
            throw new IllegalStateException("Invalid loopback host: " + Constants.LOOPBACK_HOST, e);
        }
    }

    public static NetworkInterface pickMulticastInterface() throws SocketException {
        List<NetworkInterface> candidates = new ArrayList<>();

        Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
        while (all.hasMoreElements()) {
            NetworkInterface ni = all.nextElement();
            String name = ni.getName();

            try {
                if (!ni.isUp()) continue;
                if (ni.isLoopback()) continue;
                if (!ni.supportsMulticast()) continue;

                if (name.startsWith("utun")) continue;
                if (name.startsWith("llw")) continue;
                if (name.startsWith("awdl")) continue;
                if (name.startsWith("lo")) continue;
                if (name.startsWith("bridge")) continue;

                // must have an ipv4 address
                boolean hasIpv4 = ni.inetAddresses()
                        .anyMatch(a -> a instanceof Inet4Address && !a.isLoopbackAddress());
                if (!hasIpv4) continue;

                candidates.add(ni);
            } catch (Exception ignored) {
            }
        }

        if (!candidates.isEmpty()) {
            // prefer en0 if present (most common wifi)
            for (NetworkInterface ni : candidates) {
                if ("en0".equals(ni.getName())) return ni;
            }
            return candidates.get(0);
        }

        throw new IllegalStateException("no multicast-capable network interface found (ipv4)");
    }

    public static void setPacketLossEnabled(boolean enabled) {
        runtimePacketLossEnabled = enabled;
    }

    public static void setPacketLossProbability(double probability) {
        if (probability < 0.0) probability = 0.0;
        if (probability > 1.0) probability = 1.0;
        runtimePacketLossProbability = probability;
    }

    public static boolean isPacketLossEnabled() {
        if (runtimePacketLossEnabled != null) {
            return runtimePacketLossEnabled;
        }

        String propertyValue = System.getProperty(PACKET_LOSS_ENABLED_PROPERTY);
        if (propertyValue != null) {
            return Boolean.parseBoolean(propertyValue);
        }

        String envValue = System.getenv(PACKET_LOSS_ENABLED_ENV);
        if (envValue != null) {
            return Boolean.parseBoolean(envValue);
        }

        return false;
    }

    public static double packetLossProbability() {
        if (runtimePacketLossProbability != null) {
            return runtimePacketLossProbability;
        }

        String configured = System.getProperty(PACKET_LOSS_PROBABILITY_PROPERTY);
        if (configured == null) {
            configured = System.getenv(PACKET_LOSS_PROBABILITY_ENV);
        }

        if (configured == null || configured.isBlank()) {
            return 0.0;
        }

        try {
            double probability = Double.parseDouble(configured.trim());
            if (probability < 0.0) return 0.0;
            if (probability > 1.0) return 1.0;
            return probability;
        } catch (NumberFormatException e) {
            System.err.println("[NetUtil] Invalid packet loss probability '" + configured + "'. Using 0.0");
            return 0.0;
        }
    }

    public static boolean shouldSimulatePacketLoss() {
        if (!isPacketLossEnabled()) {
            return false;
        }

        double probability = packetLossProbability();
        if (probability <= 0.0) {
            return false;
        }

        return ThreadLocalRandom.current().nextDouble() < probability;
    }

    public static void logSimulatedDrop(String context, SocketAddress destination) {
        System.out.printf(
                "[NetUtil] Simulated packet loss in %s -> dropped packet to %s (probability=%.2f)%n",
                context,
                destination,
                packetLossProbability()
        );
    }
}