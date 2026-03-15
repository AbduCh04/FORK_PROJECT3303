package com.fireFightingDroneSwarm.inf.msg;

import java.awt.geom.Point2D;
import java.io.*;
import java.nio.charset.StandardCharsets;

public final class PacketWriter {
    private final ByteArrayOutputStream baos = new ByteArrayOutputStream();
    private final DataOutputStream out = new DataOutputStream(baos); // big-endian

    public PacketWriter putInt(int v) {
        try { out.writeInt(v); } catch (IOException e) { throw new UncheckedIOException(e); }
        return this;
    }

    public PacketWriter putFloat(float v) {
        try { out.writeFloat(v); } catch (IOException e) { throw new UncheckedIOException(e); }
        return this;
    }

    public PacketWriter putLong(long v) {
        try { out.writeLong(v); } catch (IOException e) { throw new UncheckedIOException(e); }
        return this;
    }

    public PacketWriter putShort(int v) {
        try { out.writeShort((short) v); } catch (IOException e) { throw new UncheckedIOException(e); }
        return this;
    }

    public PacketWriter putByte(int v) {
        try { out.writeByte(v); } catch (IOException e) { throw new UncheckedIOException(e); }
        return this;
    }

    public PacketWriter putBool(boolean v) {
        return putByte(v ? 1 : 0);
    }

    public PacketWriter putBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return this;
        try { out.write(bytes); } catch (IOException e) { throw new UncheckedIOException(e); }
        return this;
    }

    /** Enum stored as int ordinal by default. Prefer stable codes if you have them. */
    public PacketWriter putEnum(Enum<?> e) {
        return putInt(e.ordinal());
    }

    /** If you use stable codes (recommended), store the stable code instead of ordinal. */
    public PacketWriter putEnumCode(int code) {
        return putInt(code);
    }

    /**
     * Methods for writing Objects.
     */
    public void putPoint2D(Point2D.Float point) {
        putFloat((float) point.getX());
        putFloat((float) point.getY());
    }

    /** Optional helper for strings */
    public PacketWriter putString(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        putInt(b.length);
        try { out.write(b); } catch (IOException e) { throw new UncheckedIOException(e); }
        return this;
    }

    public byte[] toByteArray() {
        try { out.flush(); } catch (IOException e) { throw new UncheckedIOException(e); }
        return baos.toByteArray();
    }

    public int size() {
        return baos.size();
    }
}