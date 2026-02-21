package com.fireFightingDroneSwarm.inf.baseClasses;

import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;
import com.fireFightingDroneSwarm.inf.msg.UdpFrame;
import com.fireFightingDroneSwarm.inf.msg.NetUtil;

import java.net.*;

public abstract class ServiceBase implements AutoCloseable {

    private final InetAddress modelHost;
    private final int modelCommandPort;

    private final InetAddress multicastGroup;
    private final int multicastPort;

    private DatagramSocket commandSocket;
    private MulticastSocket multicastRecvSocket;

    private Thread stateThread;
    private volatile boolean running = false;

    static {
        System.setProperty("java.net.preferIPv4Stack", "true");
        System.setProperty("java.net.preferIPv4Addresses", "true");
    }

    protected ServiceBase(InetAddress modelHost,
                          int modelCommandPort,
                          InetAddress multicastGroup,
                          int multicastPort) {
        this.modelHost = modelHost;
        this.modelCommandPort = modelCommandPort;
        this.multicastGroup = multicastGroup;
        this.multicastPort = multicastPort;
    }

    public final void start() throws Exception {
        if (running) return;
        running = true;

        commandSocket = new DatagramSocket();

        multicastRecvSocket = new MulticastSocket(multicastPort);
        multicastRecvSocket.setReuseAddress(true);

        NetworkInterface nif = NetUtil.pickMulticastInterface();
        multicastRecvSocket.setNetworkInterface(nif);
        multicastRecvSocket.joinGroup(new InetSocketAddress(multicastGroup, multicastPort), nif);

        stateThread = new Thread(this::stateLoop, serviceName() + "-state-loop");
        stateThread.start();

        onStarted();
    }

    private void stateLoop() {
        byte[] buf = new byte[65507];
        while (running) {
            try {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                multicastRecvSocket.receive(pkt);

                UdpFrame.Parsed parsed = UdpFrame.unpack(pkt.getData(), pkt.getLength());
                if (parsed == null) continue;

                onState(parsed.type(), new PacketReader(parsed.payload()), pkt.getAddress());

            } catch (SocketException se) {
                break;
            } catch (Exception e) {
                onError("stateLoop", e);
            }
        }
    }

    protected final void sendCommand(MessageType type, PacketWriter payload) throws Exception {
        byte[] datagram = UdpFrame.pack(type, payload);
        DatagramPacket pkt = new DatagramPacket(datagram, datagram.length, modelHost, modelCommandPort);
        commandSocket.send(pkt);
    }

    protected abstract void onState(MessageType type, PacketReader payload, InetAddress from);

    protected void onStarted() {}
    protected void onStopped() {}

    protected void onError(String where, Exception e) {
        System.err.println("[" + serviceName() + "] error in " + where + ": " + e.getMessage());
    }

    protected String serviceName() { return getClass().getSimpleName(); }

    /*
    protected NetworkInterface pickNetworkInterface() throws Exception {
        NetworkInterface nif = NetworkInterface.getByInetAddress(InetAddress.getLocalHost());
        if (nif != null && nif.isUp() && nif.supportsMulticast()) return nif;

        return NetworkInterface.networkInterfaces()
                .filter(ni -> {
                    try { return ni.isUp() && ni.supportsMulticast(); }
                    catch (Exception e) { return false; }
                })
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No multicast-capable network interface found"));
    }


     */

    @Override
    public final void close() {
        running = false;
        try { if (multicastRecvSocket != null) multicastRecvSocket.close(); } catch (Exception ignored) {}
        try { if (commandSocket != null) commandSocket.close(); } catch (Exception ignored) {}
        try { if (stateThread != null) stateThread.join(200); } catch (Exception ignored) {}
        onStopped();
    }
}