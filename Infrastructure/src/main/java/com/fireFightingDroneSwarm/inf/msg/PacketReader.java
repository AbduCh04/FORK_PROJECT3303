package com.fireFightingDroneSwarm.inf.msg;

import java.awt.geom.Point2D;
import java.io.*;
import java.nio.charset.StandardCharsets;

public final class PacketReader {
    private final DataInputStream in;

    public PacketReader(byte[] data) {
        this.in = new DataInputStream(new ByteArrayInputStream(data));
    }

    public PacketReader(DataInputStream in) { // internal use
        this.in = in;
    }

    public int getInt() {
        try { return in.readInt(); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public float getFloat() {
        try { return in.readFloat(); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public long getLong() {
        try { return in.readLong(); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public int getShortUnsigned() {
        try { return Short.toUnsignedInt(in.readShort()); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public int getByteUnsigned() {
        try { return Byte.toUnsignedInt(in.readByte()); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public boolean getBool() {
        return getByteUnsigned() != 0;
    }

    /**
     * get Objects Methods
     */
    public Point2D.Float getPoint2D() {
        return new Point2D.Float(getFloat(), getFloat());
    }

    public <E extends Enum<E>> E getEnum(Class<E> enumType, E fallback) {
        int ord = getInt();
        E[] vals = enumType.getEnumConstants();
        if (ord < 0 || ord >= vals.length) return fallback;
        return vals[ord];
    }

    public String getString() {
        int len = getInt();
        if (len < 0) throw new IllegalArgumentException("Negative string length: " + len);
        byte[] b = new byte[len];
        try { in.readFully(b); } catch (IOException e) { throw new UncheckedIOException(e); }
        return new String(b, StandardCharsets.UTF_8);
    }

    public boolean hasRemaining() {
        try { return in.available() > 0; } catch (IOException e) { return false; }
    }

}