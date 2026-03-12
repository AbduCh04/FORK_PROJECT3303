package com.fireFightingDroneSwarm.inf.msg;

import com.fireFightingDroneSwarm.inf.constants.Constants;

import java.net.*;
import java.util.*;

public final class NetUtil {
    private NetUtil() {}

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
}