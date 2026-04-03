package com.fireFightingDroneSwarm.inf.msg;

import com.fireFightingDroneSwarm.inf.enums.MessageType;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongConsumer;

public class ReliableUdpSender implements MessageSender, AutoCloseable {

    private static final long RESEND_TIMEOUT_MS = 500;
    private static final int MAX_RETRIES = 3;

    private final DatagramSocket sharedSocket;
    private final ConcurrentHashMap<Long, OutboundPacket> outstandingPackets = new ConcurrentHashMap<>();
    private final AtomicLong nextMessageId = new AtomicLong(System.currentTimeMillis());
    private final Thread resendThread;
    private volatile boolean running = true;

    private record OutboundPacket(long messageId,
                                  SocketAddress destination,
                                  byte[] data,
                                  long lastSentTimestamp,
                                  int retryCount,
                                  LongConsumer onAck) {

        OutboundPacket withNewSend(long newTimestamp, int newRetryCount) {
            return new OutboundPacket(messageId, destination, data, newTimestamp, newRetryCount, onAck);
        }
    }

    public ReliableUdpSender(DatagramSocket sharedSocket) {
        this.sharedSocket = sharedSocket;
        this.resendThread = new Thread(this::resendLoop, "Reliable-Sender-Thread");
        this.resendThread.setDaemon(true);
        this.resendThread.start();
    }

    @Override
    public void sendReliably(SocketAddress destination, MessageType type, PacketWriter payload) {
        sendReliably(destination, type, payload, null);
    }

    @Override
    public long sendReliably(SocketAddress destination,
                            MessageType type,
                            PacketWriter payload,
                            LongConsumer onAck) {
        long messageId = nextMessageId.getAndIncrement();

        byte[] originalPayload = payload == null ? new byte[0] : payload.toByteArray();
        PacketWriter fullPayload = new PacketWriter()
                .putLong(messageId)
                .putBytes(originalPayload);

        byte[] dataToSend = UdpFrame.pack(type, fullPayload);
        long now = System.currentTimeMillis();
        OutboundPacket packet = new OutboundPacket(messageId, destination, dataToSend, now, 0, onAck);
        outstandingPackets.put(messageId, packet);

        try {
            if (NetUtil.shouldSimulatePacketLoss()) {
                NetUtil.logSimulatedDrop("initial-reliable-send", destination);
                return messageId;
            }

            sharedSocket.send(new DatagramPacket(dataToSend, dataToSend.length, destination));
        } catch (Exception e) {
            System.err.println("Error sending packet reliably: " + e.getMessage());
        }

        return messageId;
    }

    public void processAck(long ackedMessageId) {
        OutboundPacket packet = outstandingPackets.remove(ackedMessageId);
        if (packet == null || packet.onAck() == null) return;

        try {
            packet.onAck().accept(ackedMessageId);
        } catch (Exception e) {
            System.err.println("[ReliableUdpSender] ERROR running ACK callback: " + e.getMessage());
        }
    }

    private void resendLoop() {
        while (running) {
            try {
                Thread.sleep(RESEND_TIMEOUT_MS / 2);
                long now = System.currentTimeMillis();

                for (Map.Entry<Long, OutboundPacket> entry : outstandingPackets.entrySet()) {
                    OutboundPacket packet = entry.getValue();

                    if (now - packet.lastSentTimestamp() < RESEND_TIMEOUT_MS) {
                        continue;
                    }

                    if (packet.retryCount() >= MAX_RETRIES) {
                        System.err.println("[ReliableUdpSender] ERROR: Max retries reached. Packet delivery FAILED.");
                        System.err.println("[ReliableUdpSender] messageId=" + packet.messageId()
                                + ", destination=" + packet.destination());

                        outstandingPackets.remove(entry.getKey(), packet);
                        continue;
                    }

                    if (NetUtil.shouldSimulatePacketLoss()) {
                        NetUtil.logSimulatedDrop("reliable-resend", packet.destination());
                    } else {
                        sharedSocket.send(new DatagramPacket(packet.data(), packet.data().length, packet.destination()));
                    }

                    outstandingPackets.replace(
                            entry.getKey(),
                            packet,
                            packet.withNewSend(now, packet.retryCount() + 1)
                    );
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                if (running) {
                    System.err.println("Error in resend loop: " + e.getMessage());
                }
            }
        }
    }

    @Override
    public void close() {
        running = false;
        resendThread.interrupt();
        outstandingPackets.clear();
    }
}
