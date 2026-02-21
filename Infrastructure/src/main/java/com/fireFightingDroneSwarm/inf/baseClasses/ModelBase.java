package com.fireFightingDroneSwarm.inf.baseClasses;

import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;
import com.fireFightingDroneSwarm.inf.msg.UdpFrame;
import com.fireFightingDroneSwarm.inf.msg.NetUtil;
import java.util.concurrent.*;

import java.net.*;
import java.util.concurrent.*;

public abstract class ModelBase implements AutoCloseable {

    private final int commandPort;
    private final InetAddress multicastGroup;
    private final int multicastPort;
    private final long broadcastPeriodMs;

    private DatagramSocket commandSocket;
    private MulticastSocket multicastSendSocket;

    private Thread commandThread;
    private ScheduledExecutorService broadcaster;

    private volatile boolean running = false;

    static {
        System.setProperty("java.net.preferIPv4Stack", "true");
        System.setProperty("java.net.preferIPv4Addresses", "true");
    }

    protected ModelBase(int commandPort,
                        InetAddress multicastGroup,
                        int multicastPort,
                        long broadcastPeriodMs) {
        this.commandPort = commandPort;
        this.multicastGroup = multicastGroup;
        this.multicastPort = multicastPort;
        this.broadcastPeriodMs = broadcastPeriodMs;
    }

    public final void start() throws Exception {
        if (running) return;
        running = true;

        commandSocket = new DatagramSocket(commandPort);

        commandThread = new Thread(this::commandLoop, modelName() + "-cmd-loop");
        commandThread.start();

        multicastSendSocket = new MulticastSocket();
        multicastSendSocket.setTimeToLive(1);
        NetworkInterface nif = NetUtil.pickMulticastInterface();
        multicastSendSocket.setNetworkInterface(nif);

        broadcaster = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, modelName() + "-state-bcast"));
        broadcaster.scheduleAtFixedRate(this::broadcastOnceSafe, 0, broadcastPeriodMs, TimeUnit.MILLISECONDS);

        onStarted();
    }

    private void commandLoop() {
        byte[] buf = new byte[65507];
        while (running) {
            try {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                commandSocket.receive(pkt);

                UdpFrame.Parsed parsed = UdpFrame.unpack(pkt.getData(), pkt.getLength());
                if (parsed == null) continue;

                onCommand(parsed.type(), new PacketReader(parsed.payload()), pkt.getSocketAddress());

            } catch (SocketException se) {
                break;
            } catch (Exception e) {
                onError("commandLoop", e);
            }
        }
    }

    private void broadcastOnceSafe() {
        try {
            PacketWriter payload = new PacketWriter();
            writeState(payload);

            byte[] datagram = UdpFrame.pack(stateMessageType(), payload);
            DatagramPacket dp = new DatagramPacket(datagram, datagram.length, multicastGroup, multicastPort);
            multicastSendSocket.send(dp);

        } catch (Exception e) {
            onError("broadcast", e);
        }
    }

    protected MessageType stateMessageType() {
        return MessageType.DRONE_MGMT_MODEL_STATE;
    }

    protected abstract void onCommand(MessageType type, PacketReader payload, SocketAddress from);
    protected abstract void writeState(PacketWriter payload);

    protected void onStarted() {}
    protected void onStopped() {}

    protected void onError(String where, Exception e) {
        System.err.println("[" + modelName() + "] error in " + where + ": " + e.getMessage());
    }

    protected String modelName() { return getClass().getSimpleName(); }

    @Override
    public final void close() {
        running = false;
        try { if (broadcaster != null) broadcaster.shutdownNow(); } catch (Exception ignored) {}
        try { if (commandSocket != null) commandSocket.close(); } catch (Exception ignored) {}
        try { if (multicastSendSocket != null) multicastSendSocket.close(); } catch (Exception ignored) {}
        try { if (commandThread != null) commandThread.join(200); } catch (Exception ignored) {}
        onStopped();
    }

    protected void onShutdown() { }
}