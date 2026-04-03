package com.fireFightingDroneSwarm.inf.msg;

import com.fireFightingDroneSwarm.inf.enums.MessageType;

import java.net.SocketAddress;
import java.util.function.LongConsumer;

public interface MessageSender {
    void sendReliably(SocketAddress destination, MessageType type, PacketWriter payload);

    default long sendReliably(SocketAddress destination,
                              MessageType type,
                              PacketWriter payload,
                              LongConsumer onAck) {
        sendReliably(destination, type, payload);
        return -1L;
    }
}

