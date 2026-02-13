package com.fireFightingDroneSwarm.inf.msg;

import com.fireFightingDroneSwarm.inf.enums.MessageType;

import java.io.*;

public final class UdpFrame {
    private UdpFrame() {}

    // header: type(ushort) + payloadLen(ushort)
    public static final int HEADER_BYTES = 2 + 2;

    public record Parsed(MessageType type, byte[] payload) {}

    public static byte[] pack(MessageType type, PacketWriter payload) {
        byte[] p = payload.toByteArray();
        if (p.length > 0xFFFF) throw new IllegalArgumentException("Payload too large: " + p.length);

        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream(HEADER_BYTES + p.length);
            DataOutputStream out = new DataOutputStream(baos);

            out.writeShort((short) type.code());
            out.writeShort((short) p.length);
            out.write(p);
            out.flush();

            return baos.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Parsed unpack(byte[] datagram, int length) {
        if (length < HEADER_BYTES) return null;

        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(datagram, 0, length));
            int typeCode = Short.toUnsignedInt(in.readShort());
            int payloadLen = Short.toUnsignedInt(in.readShort());

            int remaining = length - HEADER_BYTES;
            if (payloadLen != remaining) return null;

            byte[] payload = new byte[payloadLen];
            in.readFully(payload);

            return new Parsed(MessageType.fromCode(typeCode), payload);
        } catch (Exception e) {
            return null;
        }
    }
}