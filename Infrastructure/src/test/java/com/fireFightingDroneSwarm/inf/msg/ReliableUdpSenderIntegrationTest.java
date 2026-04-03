package com.fireFightingDroneSwarm.inf.msg;

import com.fireFightingDroneSwarm.inf.enums.MessageType;
import org.junit.jupiter.api.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ReliableUdpSenderIntegrationTest {

    @Test
    void reliableSender_invokesAckCallback_onceWhenAckReceived() throws Exception {
        try (DatagramSocket senderSocket = new DatagramSocket(0);
             DatagramSocket receiverSocket = new DatagramSocket(0);
             ReliableUdpSender sender = new ReliableUdpSender(senderSocket)) {

            CountDownLatch ackObserved = new CountDownLatch(1);
            CountDownLatch messageObserved = new CountDownLatch(1);
            AtomicLong callbackAckMessageId = new AtomicLong(-1L);
            AtomicLong observedMessageId = new AtomicLong(-1L);

            Thread receiverThread = new Thread(() -> {
                try {
                    byte[] buf = new byte[65507];
                    DatagramPacket packet = new DatagramPacket(buf, buf.length);
                    receiverSocket.receive(packet);

                    UdpFrame.Parsed parsed = UdpFrame.unpack(packet.getData(), packet.getLength());
                    assertNotNull(parsed);
                    assertEquals(MessageType.DROP_AGENT, parsed.type());

                    PacketReader reader = new PacketReader(parsed.payload());
                    long messageId = reader.getLong();
                    observedMessageId.set(messageId);
                    messageObserved.countDown();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            receiverThread.start();

            PacketWriter payload = new PacketWriter().putInt(7);
            java.net.InetSocketAddress destination =
                    new java.net.InetSocketAddress("127.0.0.1", receiverSocket.getLocalPort());

            long sentMessageId = sender.sendReliably(destination, MessageType.DROP_AGENT, payload, ackedId -> {
                callbackAckMessageId.set(ackedId);
                ackObserved.countDown();
            });

            assertTrue(messageObserved.await(2, TimeUnit.SECONDS), "Receiver should observe the reliable payload");
            sender.processAck(observedMessageId.get());

            assertTrue(ackObserved.await(2, TimeUnit.SECONDS), "ACK callback should run when ACK is received");
            assertEquals(sentMessageId, callbackAckMessageId.get());

            receiverThread.join(1000);
        }
    }

    @Test
    void reliableSender_resendsAndSucceeds_whenFirstDeliveryIsNotAcked() throws Exception {
        try (DatagramSocket senderSocket = new DatagramSocket(0);
             DatagramSocket receiverSocket = new DatagramSocket(0);
             ReliableUdpSender sender = new ReliableUdpSender(senderSocket)) {

            CountDownLatch deliveredAfterRetry = new CountDownLatch(1);
            AtomicInteger receiveCount = new AtomicInteger(0);
            AtomicLong firstMessageId = new AtomicLong(-1L);
            AtomicLong secondMessageId = new AtomicLong(-1L);
            AtomicReference<byte[]> deliveredPayload = new AtomicReference<>();

            Thread receiverThread = new Thread(() -> {
                try {
                    byte[] buf = new byte[65507];

                    while (receiveCount.get() < 2) {
                        DatagramPacket packet = new DatagramPacket(buf, buf.length);
                        receiverSocket.receive(packet);

                        UdpFrame.Parsed parsed = UdpFrame.unpack(packet.getData(), packet.getLength());
                        assertNotNull(parsed);
                        assertEquals(MessageType.DROP_AGENT, parsed.type());

                        PacketReader reader = new PacketReader(parsed.payload());
                        long messageId = reader.getLong();
                        int droneId = reader.getInt();

                        int attempt = receiveCount.incrementAndGet();
                        if (attempt == 1) {
                            firstMessageId.set(messageId);
                            deliveredPayload.set(parsed.payload());
                            // simulate dropped packet / lost ACK by doing nothing
                        } else {
                            secondMessageId.set(messageId);
                            deliveredPayload.set(parsed.payload());

                            PacketWriter ackPayload = new PacketWriter().putLong(messageId);
                            byte[] ackBytes = UdpFrame.pack(MessageType.ACK, ackPayload);
                            receiverSocket.send(new DatagramPacket(
                                    ackBytes,
                                    ackBytes.length,
                                    packet.getSocketAddress()
                            ));

                            assertEquals(99, droneId);
                            deliveredAfterRetry.countDown();
                            break;
                        }
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });

            receiverThread.start();

            PacketWriter payload = new PacketWriter().putInt(99);
            java.net.InetSocketAddress destination =
                    new java.net.InetSocketAddress("127.0.0.1", receiverSocket.getLocalPort());

            sender.sendReliably(destination, MessageType.DROP_AGENT, payload);

            assertTrue(
                    deliveredAfterRetry.await(3, TimeUnit.SECONDS),
                    "Reliable sender should deliver after retry when first delivery is not ACKed"
            );

            assertEquals(2, receiveCount.get(), "Receiver should see original send plus retry");
            assertEquals(firstMessageId.get(), secondMessageId.get(), "Retry must preserve message id");

            PacketReader finalReader = new PacketReader(deliveredPayload.get());
            assertEquals(secondMessageId.get(), finalReader.getLong());
            assertEquals(99, finalReader.getInt());

            receiverThread.join(1000);
        }
    }
}