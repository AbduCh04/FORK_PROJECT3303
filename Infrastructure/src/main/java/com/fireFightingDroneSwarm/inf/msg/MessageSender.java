package com.fireFightingDroneSwarm.inf.msg;

import com.fireFightingDroneSwarm.inf.enums.MessageType;

import java.net.SocketAddress;

public interface MessageSender {
    void sendReliably(SocketAddress destination, MessageType type, PacketWriter payload);
}

