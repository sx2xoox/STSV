package dev.stsv.core.minigame.parkour;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Puts a course's blocks into the minigame world (like the circuit's TrackBuilder), a few thousand a tick
 * (minigames.build-blocks-per-tick): its chunks are loaded first (held by plugin chunk tickets while it works); the
 * first time, whatever stood in its area is written to an undo file (data/parkour/&lt;id&gt;.undo, gzip "x y z data"
 * lines: in the empty minigame world usually next to nothing); what the last build left (its area from the built
 * file) is cleared; then the blocks go in bottom up, without block updates. Demolishing clears the area and puts the
 * undo file's blocks back.
 */
final class Construction {

    /** An area: x and z (world), y range. */
    record Area(int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
        long volume() {
            return (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        }
    }

    private final Plugin plugin;
    private final World world;
    private final String id;
    private final Blocks blocks;   // null when demolishing
    private final int ox, oz;
    private final Area area, old;
    private final File undo;
    private final int perTick;
    private final IntConsumer progress;
    private final Runnable done;
    private final Set<Chunk> held = new HashSet<>();
    private final Map<String, BlockData> parsed = new HashMap<>();
    private final Set<String> bad = new HashSet<>();
    private BukkitTask task;
    private int pending;
    private long cursor, total, ops;
    private List<long[]> order;
    private List<String> datas;
    private final List<String> saved = new ArrayList<>();
    private List<String[]> restore;
    private int ticks;

    /**
     * @param blocks the course's blocks (course coordinates), or null to demolish (clear the area, put the undo back)
     * @param area   where they go (world coordinates)
     * @param old    the last build's area (world), or null
     */
    Construction(Plugin plugin, World world, String id, Blocks blocks, int ox, int oz, Area area, Area old, File undo, int perTick,
                 IntConsumer progress, Runnable done) {
        this.plugin = plugin;
        this.world = world;
        this.id = id;
        this.blocks = blocks;
        this.ox = ox;
        this.oz = oz;
        this.area = area;
        this.old = old;
        this.undo = undo;
        this.perTick = Math.max(500, perTick);
        this.progress = progress;
        this.done = done;
    }

    /** The world area a course's blocks take, with a margin of two (and the gadgets' cells: they are in the blocks). */
    static Area areaOf(Blocks b, int ox, int oz) {
        return new Area(b.minX() + ox - 2, b.maxX() + ox + 2, b.minY() - 2, b.maxY() + 2, b.minZ() + oz - 2, b.maxZ() + oz + 2);
    }

    private static final int CLEAR = 0, RESTORE = 1, SCAN = 2, PLACE = 3;
    /** the steps still to do, each with its area (null for RESTORE / PLACE) */
    private final List<int[]> steps = new ArrayList<>();
    private final List<Area> stepAreas = new ArrayList<>();
    private boolean loading = true;

    private void step(int kind, Area a) {
        steps.add(new int[]{kind});
        stepAreas.add(a);
    }

    void start() {
        datas = new ArrayList<>();
        order = new ArrayList<>();
        if (blocks != null) {
            Map<String, Integer> index = new HashMap<>();
            blocks.forEach((x, y, z, data) -> order.add(new long[]{x, y, z, index.computeIfAbsent(data, d -> {
                datas.add(d);
                return datas.size() - 1;
            })}));
            order.sort((a, b) -> Long.compare(a[1], b[1]));
            // a rebuild: the old build away and what stood there before it back, then a fresh look at the new area
            if (old != null) step(CLEAR, old);
            if (old != null && undo.isFile()) {
                restore = readUndo(undo);
                step(RESTORE, null);
                step(SCAN, area);
            } else if (!undo.isFile()) step(SCAN, area);
            step(PLACE, null);
        } else {
            step(CLEAR, area);
            if (undo.isFile()) {
                restore = readUndo(undo);
                step(RESTORE, null);
            }
        }
        Set<Long> chunks = new HashSet<>();
        for (Area a : new Area[]{area, old}) {
            if (a == null) continue;
            for (int cx = Math.floorDiv(a.minX(), 16); cx <= Math.floorDiv(a.maxX(), 16); cx++)
                for (int cz = Math.floorDiv(a.minZ(), 16); cz <= Math.floorDiv(a.maxZ(), 16); cz++) chunks.add((long) cx << 32 | (cz & 0xFFFFFFFFL));
        }
        if (restore != null) for (String[] r : restore) {
            int cx = Math.floorDiv(Integer.parseInt(r[0]), 16), cz = Math.floorDiv(Integer.parseInt(r[2]), 16);
            chunks.add((long) cx << 32 | (cz & 0xFFFFFFFFL));
        }
        for (int k = 0; k < steps.size(); k++) {
            Area a = stepAreas.get(k);
            total += switch (steps.get(k)[0]) {
                case CLEAR, SCAN -> a.volume() / 16;
                case RESTORE -> restore.size();
                default -> order.size();
            };
        }
        pending = chunks.size();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        for (long k : chunks) {
            int cx = (int) (k >> 32), cz = (int) k;
            world.getChunkAtAsync(cx, cz, true).whenComplete((c, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (c != null && task != null) {
                    c.addPluginChunkTicket(plugin);
                    held.add(c);
                }
                pending--;
            }));
        }
    }

    void cancel() {
        if (task != null) task.cancel();
        task = null;
        for (Chunk c : held) c.removePluginChunkTicket(plugin);
        held.clear();
    }

    boolean running() {
        return task != null;
    }

    private void next() {
        int kind = steps.removeFirst()[0];
        stepAreas.removeFirst();
        if (kind == SCAN) writeUndo();
        cursor = 0;
    }

    private void tick() {
        if (loading) {
            if (pending > 0) return;
            loading = false;
            cursor = 0;
        }
        int budget = perTick;
        while (budget > 0) {
            if (steps.isEmpty()) {
                finish();
                return;
            }
            int kind = steps.getFirst()[0];
            Area a = stepAreas.getFirst();
            if (kind == CLEAR || kind == SCAN) {
                int w = a.maxX() - a.minX() + 1, d = a.maxZ() - a.minZ() + 1;
                if (cursor >= (long) w * d) {
                    next();
                    continue;
                }
                int x = a.minX() + (int) (cursor / d), z = a.minZ() + (int) (cursor % d);
                for (int y = a.minY(); y <= a.maxY(); y++) {
                    Block b = world.getBlockAt(x, y, z);
                    if (b.getType().isAir()) continue;
                    if (kind == SCAN) saved.add(x + " " + y + " " + z + " " + b.getBlockData().getAsString());
                    else b.setType(Material.AIR, false);
                }
                cursor++;
                int cost = Math.max(1, (a.maxY() - a.minY()) / 16);
                budget -= cost;
                ops += cost;
            } else if (kind == RESTORE) {
                if (cursor >= restore.size()) {
                    next();
                    continue;
                }
                String[] r = restore.get((int) cursor++);
                set(Integer.parseInt(r[0]), Integer.parseInt(r[1]), Integer.parseInt(r[2]), r[3]);
                budget--;
                ops++;
            } else {
                if (cursor >= order.size()) {
                    next();
                    continue;
                }
                long[] b = order.get((int) cursor++);
                set((int) b[0] + ox, (int) b[1], (int) b[2] + oz, datas.get((int) b[3]));
                budget--;
                ops++;
            }
        }
        if (++ticks % 10 == 0) progress.accept((int) Math.min(99, ops * 100 / Math.max(1, total)));
    }

    private void set(int x, int y, int z, String data) {
        BlockData d = parsed.computeIfAbsent(data, s -> {
            try {
                return Bukkit.createBlockData(s);
            } catch (IllegalArgumentException e) {
                if (bad.add(s)) plugin.getLogger().warning("[점프맵] " + id + ": 알 수 없는 블록 " + s + " (건너뜀)");
                return null;
            }
        });
        if (d == null || y < world.getMinHeight() || y >= world.getMaxHeight()) return;
        world.getBlockAt(x, y, z).setBlockData(d, false);
    }

    private void writeUndo() {
        try {
            Files.createDirectories(undo.getParentFile().toPath());
            try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(undo.toPath())), StandardCharsets.UTF_8))) {
                w.write("# " + id + " " + area + "\n");
                for (String s : saved) w.write(s + "\n");
            }
        } catch (IOException e) {
            plugin.getLogger().warning("[점프맵] " + id + ": 되돌리기 파일을 쓰지 못함: " + e.getMessage());
        }
        saved.clear();
    }

    static List<String[]> readUndo(File f) {
        List<String[]> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(f.toPath())), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("#") || line.isBlank()) continue;
                String[] p = line.split(" ", 4);
                if (p.length == 4) out.add(p);
            }
        } catch (IOException e) {
            return out;
        }
        return out;
    }

    private void finish() {
        cancel();
        progress.accept(100);
        done.run();
    }
}
