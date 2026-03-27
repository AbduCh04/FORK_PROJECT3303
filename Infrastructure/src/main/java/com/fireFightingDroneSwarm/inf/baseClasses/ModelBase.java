package com.fireFightingDroneSwarm.inf.baseClasses;

import com.fireFightingDroneSwarm.inf.enums.MessageType;
import com.fireFightingDroneSwarm.inf.msg.MessageSender;
import com.fireFightingDroneSwarm.inf.msg.NetUtil;
import com.fireFightingDroneSwarm.inf.msg.PacketReader;
import com.fireFightingDroneSwarm.inf.msg.PacketWriter;
import com.fireFightingDroneSwarm.inf.msg.ReliableUdpSender;
import com.fireFightingDroneSwarm.inf.msg.UdpFrame;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketAddress;
import java.net.SocketException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public abstract class ModelBase implements AutoCloseable {

    private static final int INBOUND_QUEUE_CAPACITY = 1024;
    private static final int PROCESSED_MESSAGE_HISTORY_CAPACITY = 10000;

    private final int commandPort;
    private final InetAddress multicastGroup;
    private final int multicastPort;
    private final long broadcastPeriodMs;

    private DatagramSocket commandSocket;
    private MulticastSocket multicastSendSocket;

    private Thread commandReceiveThread;
    private Thread commandProcessThread;
    private ScheduledExecutorService broadcaster;

    private final BlockingQueue<DatagramPacket> inboundPacketBuffer =
            new LinkedBlockingQueue<>(INBOUND_QUEUE_CAPACITY);
    private final Deque<ReceivedMessageKey> processedOrder = new ArrayDeque<>();
    private final Set<ReceivedMessageKey> processedSet = new HashSet<>();

    private ReliableUdpSender reliableSender;
    private volatile boolean running = false;

    private record ReceivedMessageKey(SocketAddress from, long messageId) {}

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
        reliableSender = new ReliableUdpSender(commandSocket);

        commandReceiveThread = new Thread(this::commandReceiveLoop, modelName() + "-cmd-recv");
        commandReceiveThread.start();

        commandProcessThread = new Thread(this::commandProcessLoop, modelName() + "-cmd-proc");
        commandProcessThread.start();

        multicastSendSocket = new MulticastSocket();
        multicastSendSocket.setTimeToLive(1);
        NetworkInterface nif = NetUtil.pickMulticastInterface();
        multicastSendSocket.setNetworkInterface(nif);

        broadcaster = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, modelName() + "-state-bcast"));
        broadcaster.scheduleAtFixedRate(this::broadcastOnceSafe, 0, broadcastPeriodMs, TimeUnit.MILLISECONDS);

        onStarted();
    }

    private void commandReceiveLoop() {
        byte[] buf = new byte[65507];
        while (running) {
            try {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                commandSocket.receive(pkt);

                byte[] dataCopy = Arrays.copyOf(pkt.getData(), pkt.getLength());
                DatagramPacket queuedPkt = new DatagramPacket(dataCopy, dataCopy.length, pkt.getSocketAddress());

                enqueueInboundPacket(queuedPkt);
            } catch (SocketException se) {
                break;
            } catch (Exception e) {
                if (running) onError("commandReceiveLoop", e);
            }
        }
    }

    private void commandProcessLoop() {
        while (running) {
            try {
                DatagramPacket packet = inboundPacketBuffer.poll(100, TimeUnit.MILLISECONDS);
                if (packet == null) continue;

                UdpFrame.Parsed parsed = UdpFrame.unpack(packet.getData(), packet.getLength());
                if (parsed == null) continue;

                PacketReader reader = new PacketReader(parsed.payload());

                if (parsed.type() == MessageType.ACK) {
                    if (parsed.payload().length >= Long.BYTES) {
                        reliableSender.processAck(reader.getLong());
                    }
                    continue;
                }

                if (parsed.type().usesReliableTransport()) {
                    if (parsed.payload().length < Long.BYTES) continue;

                    long messageId = reader.getLong();
                    ReceivedMessageKey key = new ReceivedMessageKey(packet.getSocketAddress(), messageId);
                    boolean isNewMessage = rememberProcessedIfNew(key);

                    sendAck(messageId, packet.getSocketAddress());
                    if (!isNewMessage) continue;

                    onCommand(parsed.type(), reader, packet.getSocketAddress());
                    continue;
                }

                onCommand(parsed.type(), reader, packet.getSocketAddress());

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                if (running) onError("commandProcessLoop", e);
            }
        }
    }

    protected synchronized void enqueueInboundPacket(DatagramPacket packet) {
        if (packet == null) return;
        if (!inboundPacketBuffer.offer(packet)) {
            inboundPacketBuffer.poll();
            inboundPacketBuffer.offer(packet);
        }
    }


    private boolean rememberProcessedIfNew(ReceivedMessageKey key) {
        if (processedSet.contains(key)) return false;

        processedSet.add(key);
        processedOrder.addLast(key);

        while (processedOrder.size() > PROCESSED_MESSAGE_HISTORY_CAPACITY) {
            ReceivedMessageKey evicted = processedOrder.removeFirst();
            processedSet.remove(evicted);
        }
        return true;
    }

    private void sendAck(long messageIdToAck, SocketAddress destination) {
        PacketWriter ackPayload = new PacketWriter().putLong(messageIdToAck);
        byte[] data = UdpFrame.pack(MessageType.ACK, ackPayload);
        try {
            commandSocket.send(new DatagramPacket(data, data.length, destination));
        } catch (Exception ignored) {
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
            if (running) onError("broadcast", e);
        }
    }

    protected MessageSender getMessageSender() {
        return reliableSender;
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
        try { if (reliableSender != null) reliableSender.close(); } catch (Exception ignored) {}
        try { if (commandSocket != null) commandSocket.close(); } catch (Exception ignored) {}
        try { if (multicastSendSocket != null) multicastSendSocket.close(); } catch (Exception ignored) {}
        try { if (commandReceiveThread != null) commandReceiveThread.interrupt(); } catch (Exception ignored) {}
        try { if (commandProcessThread != null) commandProcessThread.interrupt(); } catch (Exception ignored) {}
        try { if (commandReceiveThread != null) commandReceiveThread.join(200); } catch (Exception ignored) {}
        try { if (commandProcessThread != null) commandProcessThread.join(200); } catch (Exception ignored) {}
        onStopped();
    }

    protected void onShutdown() { }
}

