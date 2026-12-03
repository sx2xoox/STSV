package dev.stsv.economy.assets;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * A minimal NBT reader and writer (관리자 자산: a saved player file, world/players/data/&lt;uuid&gt;.dat, read without the
 * server). Compounds are {@link LinkedHashMap}s, lists {@link Tags}, numbers their boxed types (Byte, Short, Integer, Long,
 * Float, Double), byte/int/long arrays their primitive arrays, strings String. Reading never writes anything back; the writer
 * only re-encodes an item (with the file's DataVersion) for {@code ItemStack.deserializeBytes}. Pure (unit-tested).
 *
 * <p>Strings are Java's modified UTF-8 (what Minecraft writes). Limits guard against a broken file: depth 512, 64 MiB of
 * input, list/array lengths checked against what is left.
 */
public final class Nbt {

    private Nbt() {}

    public static final byte END = 0, BYTE = 1, SHORT = 2, INT = 3, LONG = 4, FLOAT = 5, DOUBLE = 6, BYTE_ARRAY = 7, STRING = 8,
            LIST = 9, COMPOUND = 10, INT_ARRAY = 11, LONG_ARRAY = 12;

    static final int MAX_DEPTH = 512;
    static final long MAX_BYTES = 64L << 20;

    /** A list tag: its element type kept (an empty list still has one). */
    public static final class Tags extends ArrayList<Object> {
        public final byte type;

        public Tags(byte type) {
            this.type = type;
        }
    }

    // ------------------------------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------------------------------

    /** A gzip file's root compound (its name dropped). */
    public static Map<String, Object> readGzip(InputStream in) throws IOException {
        return read(new GZIPInputStream(in, 8192));
    }

    public static Map<String, Object> readGzip(byte[] b) throws IOException {
        return readGzip(new ByteArrayInputStream(b));
    }

    /** An uncompressed root compound. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> read(InputStream raw) throws IOException {
        Counting counting = new Counting(raw);
        DataInputStream in = new DataInputStream(counting);
        byte type = in.readByte();
        if (type != COMPOUND) throw new IOException("root is not a compound: " + type);
        in.readUTF();
        return (Map<String, Object>) value(in, COMPOUND, 0, counting);
    }

    private static Object value(DataInputStream in, byte type, int depth, Counting c) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("too deep");
        return switch (type) {
            case BYTE -> in.readByte();
            case SHORT -> in.readShort();
            case INT -> in.readInt();
            case LONG -> in.readLong();
            case FLOAT -> in.readFloat();
            case DOUBLE -> in.readDouble();
            case BYTE_ARRAY -> {
                int n = length(in.readInt(), 1, c);
                byte[] b = new byte[n];
                in.readFully(b);
                yield b;
            }
            case STRING -> in.readUTF();
            case LIST -> {
                byte et = in.readByte();
                int n = in.readInt();
                if (n < 0) throw new IOException("negative list length");
                Tags list = new Tags(n == 0 && et == END ? END : et);
                if (n > 0 && et == END) throw new IOException("list of END with elements");
                length(n, 1, c);
                for (int i = 0; i < n; i++) list.add(value(in, et, depth + 1, c));
                yield list;
            }
            case COMPOUND -> {
                Map<String, Object> m = new LinkedHashMap<>();
                while (true) {
                    byte t = in.readByte();
                    if (t == END) break;
                    String k = in.readUTF();
                    m.put(k, value(in, t, depth + 1, c));
                }
                yield m;
            }
            case INT_ARRAY -> {
                int n = length(in.readInt(), 4, c);
                int[] a = new int[n];
                for (int i = 0; i < n; i++) a[i] = in.readInt();
                yield a;
            }
            case LONG_ARRAY -> {
                int n = length(in.readInt(), 8, c);
                long[] a = new long[n];
                for (int i = 0; i < n; i++) a[i] = in.readLong();
                yield a;
            }
            default -> throw new IOException("unknown tag type " + type);
        };
    }

    private static int length(int n, int unit, Counting c) throws IOException {
        if (n < 0) throw new IOException("negative length");
        if ((long) n * unit > MAX_BYTES - c.read) throw new IOException("length past the limit");
        return n;
    }

    /** Counts what was read, refusing more than {@link #MAX_BYTES} (a gzip bomb). */
    private static final class Counting extends InputStream {
        private final InputStream in;
        long read;

        Counting(InputStream in) {
            this.in = in;
        }

        @Override
        public int read() throws IOException {
            int b = in.read();
            if (b >= 0 && ++read > MAX_BYTES) throw new IOException("file too large");
            if (b < 0) throw new EOFException();
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = in.read(b, off, len);
            if (n > 0 && (read += n) > MAX_BYTES) throw new IOException("file too large");
            return n;
        }
    }

    // ------------------------------------------------------------------------------------------
    // Writing
    // ------------------------------------------------------------------------------------------

    /** A root compound (empty name), gzipped: the shape {@code ItemStack.deserializeBytes} reads. */
    public static byte[] writeGzip(Map<String, Object> root) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(256);
            try (GZIPOutputStream gz = new GZIPOutputStream(bytes)) {
                write(gz, root);
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);   // in memory: cannot happen
        }
    }

    public static void write(OutputStream raw, Map<String, Object> root) throws IOException {
        DataOutputStream out = new DataOutputStream(raw);
        out.writeByte(COMPOUND);
        out.writeUTF("");
        writeValue(out, root);
        out.flush();
    }

    public static byte typeOf(Object v) {
        if (v instanceof Byte) return BYTE;
        if (v instanceof Short) return SHORT;
        if (v instanceof Integer) return INT;
        if (v instanceof Long) return LONG;
        if (v instanceof Float) return FLOAT;
        if (v instanceof Double) return DOUBLE;
        if (v instanceof byte[]) return BYTE_ARRAY;
        if (v instanceof String) return STRING;
        if (v instanceof Tags) return LIST;
        if (v instanceof Map<?, ?>) return COMPOUND;
        if (v instanceof int[]) return INT_ARRAY;
        if (v instanceof long[]) return LONG_ARRAY;
        throw new IllegalArgumentException("not an NBT value: " + (v == null ? "null" : v.getClass()));
    }

    @SuppressWarnings("unchecked")
    private static void writeValue(DataOutputStream out, Object v) throws IOException {
        switch (typeOf(v)) {
            case BYTE -> out.writeByte((Byte) v);
            case SHORT -> out.writeShort((Short) v);
            case INT -> out.writeInt((Integer) v);
            case LONG -> out.writeLong((Long) v);
            case FLOAT -> out.writeFloat((Float) v);
            case DOUBLE -> out.writeDouble((Double) v);
            case BYTE_ARRAY -> {
                byte[] b = (byte[]) v;
                out.writeInt(b.length);
                out.write(b);
            }
            case STRING -> out.writeUTF((String) v);
            case LIST -> {
                Tags l = (Tags) v;
                out.writeByte(l.isEmpty() ? END : l.type);
                out.writeInt(l.size());
                for (Object o : l) writeValue(out, o);
            }
            case COMPOUND -> {
                for (Map.Entry<String, Object> e : ((Map<String, Object>) v).entrySet()) {
                    out.writeByte(typeOf(e.getValue()));
                    out.writeUTF(e.getKey());
                    writeValue(out, e.getValue());
                }
                out.writeByte(END);
            }
            case INT_ARRAY -> {
                int[] a = (int[]) v;
                out.writeInt(a.length);
                for (int x : a) out.writeInt(x);
            }
            case LONG_ARRAY -> {
                long[] a = (long[]) v;
                out.writeInt(a.length);
                for (long x : a) out.writeLong(x);
            }
            default -> throw new IllegalStateException();
        }
    }

    /** For messages: a short text of a string tag's bytes. */
    static String utf8(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }
}
