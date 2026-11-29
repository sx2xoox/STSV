package dev.stsv.core.minigame;

import dev.stsv.core.data.Db;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * 점프맵 was removed. What it left behind goes on the first start after the update:
 * <ul>
 *   <li>its tables (stsv_parkour_records, stsv_parkour_ghosts) and their schema rows are dropped;</li>
 *   <li>every course it built in the minigame world is taken down the way its 철거 did: the course's area (from
 *       data/parkour_built.yml, and the area in its undo file's header) is cleared, then the blocks the undo file
 *       (data/parkour/&lt;slot&gt;.undo: gzip, a "# id Area[...]" header, then "x y z blockdata" lines) saved from before
 *       the build are put back, a few thousand a tick with the chunks held while it works. Each course's undo file goes
 *       when it is done, the built file and the folder when all are; a stop half way simply starts over next time.</li>
 * </ul>
 * Courses admins built by hand were never in those files: their blocks stay.
 */
final class ParkourCleanup {

    static final String BUILT = "data/parkour_built.yml";
    static final String UNDO_DIR = "data/parkour";
    private static final List<String> TABLES = List.of("stsv_parkour_records", "stsv_parkour_ghosts");
    private static final List<String> MIGRATIONS = List.of("parkour", "parkour_ghosts");

    /** A world area (inclusive), as the parkour Construction kept it. */
    record Area(int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {}

    /** A saved block: where, and its block data string. */
    record Saved(int x, int y, int z, String data) {}

    /** An undo file: the area its header names (null if none) and its blocks. */
    record Undo(Area area, List<Saved> blocks) {}

    /** One built course to take down: the areas to clear, the blocks to put back, its undo file (may not exist). */
    record Job(String slot, List<Area> clear, List<Saved> restore, File undo) {}

    private static final Pattern AREA = Pattern.compile(
            "Area\\[minX=(-?\\d+), maxX=(-?\\d+), minY=(-?\\d+), maxY=(-?\\d+), minZ=(-?\\d+), maxZ=(-?\\d+)]");

    private static Worker current;

    private ParkourCleanup() {}

    // ------------------------------------------------------------------------------------------
    // Reading (no world: unit-tested)
    // ------------------------------------------------------------------------------------------

    /** The area an undo header ("# hanok Area[minX=.., maxX=.., ...]") names, or null. */
    static Area headerArea(String line) {
        if (line == null || !line.startsWith("#")) return null;
        Matcher m = AREA.matcher(line);
        if (!m.find()) return null;
        int[] v = new int[6];
        for (int i = 0; i < 6; i++) v[i] = Integer.parseInt(m.group(i + 1));
        return new Area(v[0], v[1], v[2], v[3], v[4], v[5]);
    }

    /** An undo file's text: the header's area, then every well-formed "x y z data" line (others skipped). */
    static Undo readUndo(BufferedReader r) throws IOException {
        Area area = null;
        List<Saved> out = new ArrayList<>();
        String line;
        while ((line = r.readLine()) != null) {
            if (line.isBlank()) continue;
            if (line.startsWith("#")) {
                if (area == null) area = headerArea(line);
                continue;
            }
            String[] p = line.split(" ", 4);
            if (p.length != 4 || p[3].isBlank()) continue;
            try {
                out.add(new Saved(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), p[3].trim()));
            } catch (NumberFormatException ignored) {
                // a broken line: skipped
            }
        }
        return new Undo(area, out);
    }

    /** A gzip undo file; an unreadable one counts as empty (its area is still cleared from the built file). */
    static Undo readUndo(File f, Logger log) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(f.toPath())), StandardCharsets.UTF_8))) {
            return readUndo(r);
        } catch (IOException e) {
            log.warning("[점프맵 정리] " + f.getName() + " 을 읽지 못함: " + e.getMessage());
            return new Undo(null, List.of());
        }
    }

    /** Is there anything left in the world to take down? */
    static boolean pending(File dataFolder) {
        String[] undo = new File(dataFolder, UNDO_DIR).list((d, n) -> n.endsWith(".undo"));
        return new File(dataFolder, BUILT).isFile() || undo != null && undo.length > 0;
    }

    /** What to take down: every slot in the built file and every undo file, each once. */
    static List<Job> plan(File dataFolder, Logger log) {
        File built = new File(dataFolder, BUILT);
        YamlConfiguration y = built.isFile() ? YamlConfiguration.loadConfiguration(built) : new YamlConfiguration();
        File dir = new File(dataFolder, UNDO_DIR);
        Set<String> slots = new TreeSet<>(y.getKeys(false));
        File[] files = dir.listFiles((d, n) -> n.endsWith(".undo"));
        if (files != null) for (File f : files) slots.add(f.getName().substring(0, f.getName().length() - ".undo".length()));
        List<Job> jobs = new ArrayList<>();
        for (String slot : slots) {
            List<Area> clear = new ArrayList<>();
            String p = slot + ".area";
            if (y.contains(p + ".min-x"))
                clear.add(new Area(y.getInt(p + ".min-x"), y.getInt(p + ".max-x"), y.getInt(p + ".min-y"), y.getInt(p + ".max-y"),
                        y.getInt(p + ".min-z"), y.getInt(p + ".max-z")));
            File undo = new File(dir, slot + ".undo");
            List<Saved> restore = List.of();
            if (undo.isFile()) {
                Undo u = readUndo(undo, log);
                if (u.area() != null && !clear.contains(u.area())) clear.add(u.area());
                restore = u.blocks();
            }
            jobs.add(new Job(slot, clear, restore, undo));
        }
        return jobs;
    }

    // ------------------------------------------------------------------------------------------
    // The tables
    // ------------------------------------------------------------------------------------------

    /** Drops the tables (on the database thread, so the start does not wait); logs only when there were any. */
    static void dropTables(Db db, Logger log) {
        db.async(c -> {
            List<String> dropped = new ArrayList<>();
            for (String t : TABLES) {
                if (!hasTable(c, t)) continue;
                Db.update(c, "DROP TABLE IF EXISTS " + t);
                dropped.add(t);
            }
            if (hasTable(c, "stsv_schema")) for (String m : MIGRATIONS) Db.update(c, "DELETE FROM stsv_schema WHERE module = ?", m);
            if (!dropped.isEmpty()) log.info("[점프맵 정리] 점프맵 기록 표를 지웠습니다: " + String.join(", ", dropped));
            return null;
        }).exceptionally(e -> {
            log.warning("[점프맵 정리] 점프맵 표를 지우지 못했습니다: " + e.getMessage());
            return null;
        });
    }

    /** SQLite and MySQL both answer this through JDBC metadata ('_' matched exactly, not as a wildcard). */
    static boolean hasTable(Connection c, String table) throws SQLException {
        try (ResultSet rs = c.getMetaData().getTables(c.getCatalog(), null, table, null)) {
            while (rs.next()) if (rs.getString("TABLE_NAME").equalsIgnoreCase(table)) return true;
            return false;
        }
    }

    // ------------------------------------------------------------------------------------------
    // The world
    // ------------------------------------------------------------------------------------------

    /** Takes the built courses down, one after another in the background (nothing to do: returns at once). */
    static void run(Plugin plugin, World world, int perTick) {
        File data = plugin.getDataFolder();
        if (!pending(data) || (current != null && current.task != null)) return;
        List<Job> jobs = plan(data, plugin.getLogger());
        plugin.getLogger().info("[점프맵 정리] 점프맵이 지은 코스 " + jobs.size() + "개를 걷어 내고 원래 블록을 되돌립니다");
        current = new Worker(plugin, world, jobs, Math.clamp(perTick, 500, 50_000));
        current.next();
    }

    /** Stops (the plugin stops): the files stay, so the next start does it again. */
    static void cancel() {
        if (current != null) current.stop();
        current = null;
    }

    private static final class Worker {
        private final Plugin plugin;
        private final World world;
        private final List<Job> jobs;
        private final int perTick;
        private final Set<Chunk> held = new HashSet<>();
        private final Map<String, BlockData> parsed = new HashMap<>();
        private final Set<String> bad = new HashSet<>();
        private BukkitTask task;
        private Job job;
        private int pending, areaIndex;
        private long cursor, cleared, restored;

        Worker(Plugin plugin, World world, List<Job> jobs, int perTick) {
            this.plugin = plugin;
            this.world = world;
            this.jobs = new ArrayList<>(jobs);
            this.perTick = perTick;
        }

        void next() {
            release();
            if (jobs.isEmpty()) {
                finish();
                return;
            }
            job = jobs.removeFirst();
            areaIndex = 0;
            cursor = 0;
            Set<Long> chunks = new HashSet<>();
            for (Area a : job.clear())
                for (int cx = Math.floorDiv(a.minX(), 16); cx <= Math.floorDiv(a.maxX(), 16); cx++)
                    for (int cz = Math.floorDiv(a.minZ(), 16); cz <= Math.floorDiv(a.maxZ(), 16); cz++) chunks.add(key(cx, cz));
            for (Saved s : job.restore()) chunks.add(key(Math.floorDiv(s.x(), 16), Math.floorDiv(s.z(), 16)));
            pending = chunks.size();
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
            for (long k : chunks) {
                world.getChunkAtAsync((int) (k >> 32), (int) k, true).whenComplete((c, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (c != null && task != null) {
                        c.addPluginChunkTicket(plugin);
                        held.add(c);
                    }
                    pending--;
                }));
            }
        }

        private static long key(int cx, int cz) {
            return (long) cx << 32 | (cz & 0xFFFFFFFFL);
        }

        private void tick() {
            if (pending > 0) return;
            int budget = perTick;
            while (budget > 0) {
                if (areaIndex < job.clear().size()) {
                    Area a = job.clear().get(areaIndex);
                    int d = a.maxZ() - a.minZ() + 1;
                    if (cursor >= (long) (a.maxX() - a.minX() + 1) * d) {
                        areaIndex++;
                        cursor = 0;
                        continue;
                    }
                    int x = a.minX() + (int) (cursor / d), z = a.minZ() + (int) (cursor % d);
                    int y0 = Math.max(a.minY(), world.getMinHeight()), y1 = Math.min(a.maxY(), world.getMaxHeight() - 1);
                    for (int y = y0; y <= y1; y++) {
                        Block b = world.getBlockAt(x, y, z);
                        if (b.getType().isAir()) continue;
                        b.setType(Material.AIR, false);
                        cleared++;
                    }
                    cursor++;
                    budget -= Math.max(1, (a.maxY() - a.minY()) / 16);
                } else if (cursor < job.restore().size()) {
                    Saved s = job.restore().get((int) cursor++);
                    set(s);
                    budget--;
                } else {
                    done();
                    return;
                }
            }
        }

        private void set(Saved s) {
            BlockData d = parsed.computeIfAbsent(s.data(), str -> {
                try {
                    return Bukkit.createBlockData(str);
                } catch (IllegalArgumentException e) {
                    if (bad.add(str)) plugin.getLogger().warning("[점프맵 정리] 알 수 없는 블록 " + str + " (건너뜀)");
                    return null;
                }
            });
            if (d == null || s.y() < world.getMinHeight() || s.y() >= world.getMaxHeight()) return;
            world.getBlockAt(s.x(), s.y(), s.z()).setBlockData(d, false);
            restored++;
        }

        /** One course down: its undo file and its line in the built file go. */
        private void done() {
            if (job.undo().isFile() && !job.undo().delete()) plugin.getLogger().warning("[점프맵 정리] " + job.undo() + " 을 지우지 못함");
            File built = new File(plugin.getDataFolder(), BUILT);
            if (built.isFile()) {
                YamlConfiguration y = YamlConfiguration.loadConfiguration(built);
                if (y.contains(job.slot())) {
                    y.set(job.slot(), null);
                    try {
                        y.save(built);
                    } catch (IOException e) {
                        plugin.getLogger().warning("[점프맵 정리] " + BUILT + " 저장 실패: " + e.getMessage());
                    }
                }
            }
            plugin.getLogger().info("[점프맵 정리] '" + job.slot() + "' 코스를 걷어 냈습니다");
            next();
        }

        private void finish() {
            File data = plugin.getDataFolder();
            File built = new File(data, BUILT), dir = new File(data, UNDO_DIR);
            if (built.isFile() && !built.delete()) plugin.getLogger().warning("[점프맵 정리] " + built + " 을 지우지 못함");
            String[] left = dir.list();
            if (dir.isDirectory() && (left == null || left.length == 0) && !dir.delete())
                plugin.getLogger().warning("[점프맵 정리] " + dir + " 을 지우지 못함");
            plugin.getLogger().info("[점프맵 정리] 끝: 블록 " + cleared + "개를 걷어 내고 " + restored + "개를 되돌렸습니다");
            current = null;
        }

        private void release() {
            if (task != null) task.cancel();
            task = null;
            for (Chunk c : held) c.removePluginChunkTicket(plugin);
            held.clear();
        }

        void stop() {
            release();
        }
    }
}
