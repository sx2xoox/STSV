package dev.stsv.core.minigame.parkour;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A sparse grid of blocks (world coordinates of the course, before its x/z origin is added), block data as /setblock
 * writes it ("minecraft:" may be left out). What a course is built of, read by the builder, the jump checker and the
 * preview. Pure.
 */
public final class Blocks {

    /** Called for every block. */
    public interface Visitor {
        void block(int x, int y, int z, String data);
    }

    private final Map<Long, String> map = new LinkedHashMap<>();
    private final Map<String, String> interned = new HashMap<>();
    private int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
    private int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

    static long key(int x, int y, int z) {
        return ((long) (x + (1 << 20)) << 42) | ((long) (z + (1 << 20)) << 21) | (long) (y + 1024);
    }

    static int kx(long k) {
        return (int) (k >>> 42) - (1 << 20);
    }

    static int kz(long k) {
        return (int) ((k >>> 21) & 0x1FFFFF) - (1 << 20);
    }

    static int ky(long k) {
        return (int) (k & 0x1FFFFF) - 1024;
    }

    /** "oak_planks" -> "minecraft:oak_planks" (kept as one string per distinct block). */
    public String norm(String data) {
        int br = data.indexOf('[');
        String head = br < 0 ? data : data.substring(0, br);
        String d = head.contains(":") ? data : "minecraft:" + data;
        return interned.computeIfAbsent(d, s -> s);
    }

    public void set(int x, int y, int z, String data) {
        if (data == null) {
            map.remove(key(x, y, z));
            return;
        }
        map.put(key(x, y, z), norm(data));
        minX = Math.min(minX, x);
        minY = Math.min(minY, y);
        minZ = Math.min(minZ, z);
        maxX = Math.max(maxX, x);
        maxY = Math.max(maxY, y);
        maxZ = Math.max(maxZ, z);
    }

    /** Only where nothing is yet. */
    public void add(int x, int y, int z, String data) {
        if (!map.containsKey(key(x, y, z))) set(x, y, z, data);
    }

    public void fill(int x1, int y1, int z1, int x2, int y2, int z2, String data) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(x, y, z, data);
    }

    public void remove(int x, int y, int z) {
        map.remove(key(x, y, z));
    }

    /** The block there, or null for air. */
    public String get(int x, int y, int z) {
        return map.get(key(x, y, z));
    }

    public boolean has(int x, int y, int z) {
        return map.containsKey(key(x, y, z));
    }

    public int size() {
        return map.size();
    }

    public void forEach(Visitor v) {
        for (Map.Entry<Long, String> e : map.entrySet()) {
            long k = e.getKey();
            v.block(kx(k), ky(k), kz(k), e.getValue());
        }
    }

    public int minX() {
        return minX;
    }

    public int minY() {
        return minY;
    }

    public int minZ() {
        return minZ;
    }

    public int maxX() {
        return maxX;
    }

    public int maxY() {
        return maxY;
    }

    public int maxZ() {
        return maxZ;
    }

    /** A short fingerprint of everything in it (the daily course's determinism, a build's change check). */
    public String hash() {
        long h = 1125899906842597L;
        for (Map.Entry<Long, String> e : new java.util.TreeMap<>(map).entrySet()) {
            h = 31 * h + e.getKey();
            h = 31 * h + e.getValue().hashCode();
        }
        return Long.toHexString(h);
    }
}
