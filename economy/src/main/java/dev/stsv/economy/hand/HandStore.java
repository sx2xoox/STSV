package dev.stsv.economy.hand;

import dev.stsv.core.data.Db;
import dev.stsv.economy.mail.MailStore;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 일꾼 (3.200.0): workers, their 숙소 (by the furniture display's id), the 창고 (곳간 · 어창 · 광차) and the 갱도 입구 (kept in the
 * table of the old 일터, job "mine"). All in memory, written through on change (a worker's running numbers at most once a
 * minute: {@link HandModule}). The workers and dorms of before 3.200.0 (eco_hands) are not read: they never went live.
 */
public final class HandStore {

    /** A farm worker's 범위: a box of blocks (corners in order), and how many plants of each kind it had when last looked at. */
    public static final class Zone {
        public final String world;
        public final int x1, y1, z1, x2, y2, z2;
        public final Map<String, Integer> census = new TreeMap<>();

        public Zone(String world, int ax, int ay, int az, int bx, int by, int bz) {
            this.world = world;
            this.x1 = Math.min(ax, bx);
            this.y1 = Math.min(ay, by);
            this.z1 = Math.min(az, bz);
            this.x2 = Math.max(ax, bx);
            this.y2 = Math.max(ay, by);
            this.z2 = Math.max(az, bz);
        }

        public boolean has(String w, int x, int y, int z) {
            return world.equals(w) && x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
        }

        public long size() {
            return (long) (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1);
        }

        public double cx() {
            return (x1 + x2 + 1) / 2.0;
        }

        public double cz() {
            return (z1 + z2 + 1) / 2.0;
        }

        String text() {
            StringBuilder sb = new StringBuilder(world + ";" + x1 + ";" + y1 + ";" + z1 + ";" + x2 + ";" + y2 + ";" + z2 + ";");
            census.forEach((k, v) -> sb.append(k).append('=').append(v).append(','));
            return sb.toString();
        }

        static Zone of(String s) {
            String[] p = s.split(";", -1);
            if (p.length < 7) return null;
            try {
                Zone z = new Zone(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]),
                        Integer.parseInt(p[5]), Integer.parseInt(p[6]));
                if (p.length > 7) {
                    for (String kv : p[7].split(",")) {
                        int i = kv.lastIndexOf('=');
                        if (i > 0) z.census.put(kv.substring(0, i), Integer.parseInt(kv.substring(i + 1)));
                    }
                }
                return z;
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    /** Where a fishing worker fishes: the water block, its water's kind (fish.yml habitat), the spot on the bank it sits at. */
    public record Water(String world, int x, int y, int z, String habitat, double sx, double sy, double sz, float yaw) {

        String text() {
            return world + ";" + x + ";" + y + ";" + z + ";" + habitat + ";" + sx + ";" + sy + ";" + sz + ";" + yaw;
        }

        static Water of(String s) {
            if (s == null || s.isBlank()) return null;
            String[] p = s.split(";");
            if (p.length < 9) return null;
            try {
                return new Water(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), p[4], Double.parseDouble(p[5]),
                        Double.parseDouble(p[6]), Double.parseDouble(p[7]), Float.parseFloat(p[8]));
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    /**
     * A worker. level: Lv1 ..; xp: hours worked toward the next level; worked: hours worked in all. speed / luck / energy: its
     * stat points (손놀림 · 수완 · 에너지). dorm: the 숙소 it lives in (null: none, it waits). resting: in a 휴게시간 until restUntil;
     * else workLeft ms of work before the next. last: the time it was worked out up to; carry: a piece of work under one.
     * off: the kinds its filter turned off (crops, ores). water: a fisher's place; zones: a farmer's 범위.
     */
    public static final class Worker {
        public final long id;
        public final UUID owner;
        public final String job;
        public final String name;
        public int look;
        public final long created;
        public int level = 1;
        public double xp, worked;
        public int speed, luck, energy;
        public UUID dorm;
        public boolean resting;
        public long restUntil;
        public double workLeft;
        public long last;
        public double carry;
        public long made;
        public final TreeSet<String> off = new TreeSet<>();
        public Water water;
        public final List<Zone> zones = new ArrayList<>();

        public Worker(long id, UUID owner, String job, String name, int look, long created) {
            this.id = id;
            this.owner = owner;
            this.job = job;
            this.name = name;
            this.look = look;
            this.created = created;
        }

        public int spent() {
            return speed + luck + energy;
        }
    }

    /** A 일꾼 숙소. yaw: the way its front faces. */
    public record Dorm(UUID id, UUID owner, String world, UUID worldId, int x, int y, int z, float yaw) {
    }

    /** A 갱도 입구. */
    public record Entrance(UUID id, UUID owner, String world, UUID worldId, int x, int y, int z) {
    }

    /** A 창고: what it holds by item id and count, a 곳간's seeds apart, an 어창's 놓아주기 switch. */
    public static final class Bin {
        public final UUID id;
        public final String job;
        public final UUID owner;
        public final String world;
        public final UUID worldId;
        public final int x, y, z;
        public int tier;
        public boolean release;
        public final Map<String, Long> stock = new LinkedHashMap<>();
        public final List<ItemStack> seeds = new ArrayList<>();

        public Bin(UUID id, String job, UUID owner, String world, UUID worldId, int x, int y, int z, int tier) {
            this.id = id;
            this.job = job;
            this.owner = owner;
            this.world = world;
            this.worldId = worldId;
            this.x = x;
            this.y = y;
            this.z = z;
            this.tier = tier;
        }

        public long count() {
            long n = 0;
            for (long v : stock.values()) n += v;
            return n;
        }

        public boolean empty() {
            return stock.isEmpty() && seeds.isEmpty();
        }
    }

    private final Db db;
    private final Map<Long, Worker> workers = new LinkedHashMap<>();
    private final Map<UUID, Dorm> dorms = new ConcurrentHashMap<>();
    private final Map<UUID, Entrance> entrances = new ConcurrentHashMap<>();
    private final Map<UUID, Bin> bins = new ConcurrentHashMap<>();
    private long nextId = 1;

    public HandStore(Db db) {
        this.db = db;
    }

    public void init() {
        String blob = MailStore.blob(db);
        String text = db.dialect() == Db.Dialect.MYSQL ? "MEDIUMTEXT" : "TEXT";
        // the 창고 and the 일터 of before (3.197.0 / 3.198.0): the 창고 are kept, the 일터 table holds the 갱도 입구 now
        db.migrate("eco_hands", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS eco_hands (id BIGINT NOT NULL PRIMARY KEY, owner CHAR(36) NOT NULL, name VARCHAR(64) NOT NULL, "
                        + "look INT NOT NULL, created BIGINT NOT NULL, hours VARCHAR(255) NOT NULL, post CHAR(36))",
                "CREATE TABLE IF NOT EXISTS eco_hand_posts (id CHAR(36) NOT NULL PRIMARY KEY, job VARCHAR(16) NOT NULL, owner CHAR(36) NOT NULL, "
                        + "world VARCHAR(64) NOT NULL, world_id CHAR(36) NOT NULL, x INT NOT NULL, y INT NOT NULL, z INT NOT NULL, "
                        + "habitat VARCHAR(16), wx INT NOT NULL, wy INT NOT NULL, wz INT NOT NULL, last_at BIGINT NOT NULL, carry DOUBLE NOT NULL, "
                        + "scarecrow INT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS eco_hand_bins (id CHAR(36) NOT NULL PRIMARY KEY, job VARCHAR(16) NOT NULL, owner CHAR(36) NOT NULL, "
                        + "world VARCHAR(64) NOT NULL, world_id CHAR(36) NOT NULL, x INT NOT NULL, y INT NOT NULL, z INT NOT NULL, "
                        + "tier INT NOT NULL, release_common INT NOT NULL, items " + blob + ", seeds " + blob + ")",
                "CREATE TABLE IF NOT EXISTS eco_hand_dorms (owner CHAR(36) NOT NULL PRIMARY KEY, slots INT NOT NULL)"),
                List.of("ALTER TABLE eco_hands ADD COLUMN job VARCHAR(16)",
                        "ALTER TABLE eco_hands ADD COLUMN level INT NOT NULL DEFAULT 1",
                        "ALTER TABLE eco_hands ADD COLUMN xp DOUBLE NOT NULL DEFAULT 0",
                        "ALTER TABLE eco_hand_posts ADD COLUMN depth VARCHAR(16)",
                        "ALTER TABLE eco_hand_bins ADD COLUMN stock " + text),
                // 3 (economy 3.200.0): only the 갱도 입구 stay of the 일터 (the 관리소 and 낚시 자리 are gone)
                List.of("DELETE FROM eco_hand_posts WHERE job <> 'mine'")));
        db.migrate("eco_workers", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS eco_workers (id BIGINT NOT NULL PRIMARY KEY, owner CHAR(36) NOT NULL, job VARCHAR(16) NOT NULL, "
                        + "name VARCHAR(64) NOT NULL, look INT NOT NULL, created BIGINT NOT NULL, level INT NOT NULL, xp DOUBLE NOT NULL, "
                        + "worked DOUBLE NOT NULL, sp_speed INT NOT NULL, sp_luck INT NOT NULL, sp_energy INT NOT NULL, dorm CHAR(36), "
                        + "resting INT NOT NULL, rest_until BIGINT NOT NULL, work_left DOUBLE NOT NULL, last_at BIGINT NOT NULL, "
                        + "carry DOUBLE NOT NULL, made BIGINT NOT NULL, filter_off " + text + ", water VARCHAR(255), zones " + text + ")",
                "CREATE TABLE IF NOT EXISTS eco_worker_dorms (id CHAR(36) NOT NULL PRIMARY KEY, owner CHAR(36) NOT NULL, "
                        + "world VARCHAR(64) NOT NULL, world_id CHAR(36) NOT NULL, x INT NOT NULL, y INT NOT NULL, z INT NOT NULL, yaw DOUBLE NOT NULL)")));
        workers.clear();
        dorms.clear();
        entrances.clear();
        bins.clear();
        for (Object[] r : db.sync(c -> Db.query(c, "SELECT id, owner, job, name, look, created, level, xp, worked, sp_speed, sp_luck, sp_energy, "
                + "dorm, resting, rest_until, work_left, last_at, carry, made, filter_off, water, zones FROM eco_workers ORDER BY id",
                rs -> new Object[]{rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getLong(6), rs.getInt(7),
                        rs.getDouble(8), rs.getDouble(9), rs.getInt(10), rs.getInt(11), rs.getInt(12), rs.getString(13), rs.getInt(14),
                        rs.getLong(15), rs.getDouble(16), rs.getLong(17), rs.getDouble(18), rs.getLong(19), rs.getString(20), rs.getString(21),
                        rs.getString(22)}))) {
            Worker w = new Worker((Long) r[0], UUID.fromString((String) r[1]), (String) r[2], (String) r[3], (Integer) r[4], (Long) r[5]);
            w.level = Math.max(1, (Integer) r[6]);
            w.xp = Math.max(0, (Double) r[7]);
            w.worked = Math.max(0, (Double) r[8]);
            w.speed = Math.max(0, (Integer) r[9]);
            w.luck = Math.max(0, (Integer) r[10]);
            w.energy = Math.max(0, (Integer) r[11]);
            w.dorm = r[12] == null ? null : UUID.fromString((String) r[12]);
            w.resting = (Integer) r[13] != 0;
            w.restUntil = (Long) r[14];
            w.workLeft = (Double) r[15];
            w.last = (Long) r[16];
            w.carry = (Double) r[17];
            w.made = (Long) r[18];
            String off = (String) r[19];
            if (off != null && !off.isBlank()) for (String k : off.split(",")) if (!k.isBlank()) w.off.add(k.trim());
            w.water = Water.of((String) r[20]);
            String zs = (String) r[21];
            if (zs != null && !zs.isBlank()) {
                for (String part : zs.split("\\|")) {
                    Zone z = Zone.of(part);
                    if (z != null) w.zones.add(z);
                }
            }
            workers.put(w.id, w);
            nextId = Math.max(nextId, w.id + 1);
        }
        for (Object[] r : db.sync(c -> Db.query(c, "SELECT id, owner, world, world_id, x, y, z, yaw FROM eco_worker_dorms",
                rs -> new Object[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getInt(6), rs.getInt(7),
                        rs.getDouble(8)}))) {
            Dorm d = new Dorm(UUID.fromString((String) r[0]), UUID.fromString((String) r[1]), (String) r[2], UUID.fromString((String) r[3]),
                    (Integer) r[4], (Integer) r[5], (Integer) r[6], ((Double) r[7]).floatValue());
            dorms.put(d.id(), d);
        }
        for (Object[] r : db.sync(c -> Db.query(c, "SELECT id, owner, world, world_id, x, y, z FROM eco_hand_posts WHERE job = 'mine'",
                rs -> new Object[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getInt(6), rs.getInt(7)}))) {
            Entrance e = new Entrance(UUID.fromString((String) r[0]), UUID.fromString((String) r[1]), (String) r[2], UUID.fromString((String) r[3]),
                    (Integer) r[4], (Integer) r[5], (Integer) r[6]);
            entrances.put(e.id(), e);
        }
        for (Object[] r : db.sync(c -> Db.query(c, "SELECT id, job, owner, world, world_id, x, y, z, tier, release_common, seeds, stock "
                + "FROM eco_hand_bins", rs -> new Object[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getInt(6), rs.getInt(7), rs.getInt(8), rs.getInt(9), rs.getInt(10), rs.getBytes(11), rs.getString(12)}))) {
            Bin b = new Bin(UUID.fromString((String) r[0]), (String) r[1], UUID.fromString((String) r[2]), (String) r[3],
                    UUID.fromString((String) r[4]), (Integer) r[5], (Integer) r[6], (Integer) r[7], (Integer) r[8]);
            b.release = (Integer) r[9] != 0;
            read((byte[]) r[10], b.seeds);
            b.stock.putAll(stock((String) r[11]));
            bins.put(b.id, b);
        }
    }

    private static void read(byte[] data, List<ItemStack> into) {
        if (data == null) return;
        for (ItemStack it : ItemStack.deserializeItemsFromBytes(data)) if (it != null && !it.isEmpty()) into.add(it);
    }

    private static byte[] bytes(List<ItemStack> items) {
        return items.isEmpty() ? null : ItemStack.serializeItemsAsBytes(items.toArray(new ItemStack[0]));
    }

    /** "minecraft:wheat=120;economy:grapes=64" -> map (in order). */
    static Map<String, Long> stock(String s) {
        Map<String, Long> out = new LinkedHashMap<>();
        if (s == null || s.isBlank()) return out;
        for (String part : s.split(";")) {
            int i = part.lastIndexOf('=');
            if (i <= 0) continue;
            try {
                long n = Long.parseLong(part.substring(i + 1).trim());
                if (n > 0) out.merge(part.substring(0, i).trim(), n, Long::sum);
            } catch (NumberFormatException ignored) {
                // a bad part: left out
            }
        }
        return out;
    }

    static String stock(Map<String, Long> m) {
        StringBuilder sb = new StringBuilder();
        m.forEach((k, v) -> {
            if (v <= 0) return;
            if (!sb.isEmpty()) sb.append(';');
            sb.append(k).append('=').append(v);
        });
        return sb.toString();
    }

    // ------------------------------------------------------------------------------------------ workers

    public Collection<Worker> workers() {
        return List.copyOf(workers.values());
    }

    public Worker worker(long id) {
        return workers.get(id);
    }

    public List<Worker> of(UUID owner) {
        List<Worker> out = new ArrayList<>();
        for (Worker w : workers.values()) if (w.owner.equals(owner)) out.add(w);
        return out;
    }

    /** The owner's worker of a kind of work, or null. */
    public Worker of(UUID owner, String job) {
        for (Worker w : workers.values()) if (w.owner.equals(owner) && w.job.equals(job)) return w;
        return null;
    }

    /** The workers living in a 숙소. */
    public List<Worker> in(UUID dorm) {
        List<Worker> out = new ArrayList<>();
        for (Worker w : workers.values()) if (dorm.equals(w.dorm)) out.add(w);
        return out;
    }

    public Worker add(UUID owner, String job, String name, int look, long created) {
        Worker w = new Worker(nextId++, owner, job, name, look, created);
        workers.put(w.id, w);
        save(w);
        return w;
    }

    public void save(Worker w) {
        StringBuilder zs = new StringBuilder();
        for (Zone z : w.zones) {
            if (!zs.isEmpty()) zs.append('|');
            zs.append(z.text());
        }
        db.execute(db.upsert("eco_workers", List.of("id"), List.of("owner", "job", "name", "look", "created", "level", "xp", "worked", "sp_speed",
                        "sp_luck", "sp_energy", "dorm", "resting", "rest_until", "work_left", "last_at", "carry", "made", "filter_off", "water", "zones")),
                w.id, w.owner.toString(), w.job, w.name, w.look, w.created, w.level, w.xp, w.worked, w.speed, w.luck, w.energy,
                w.dorm == null ? null : w.dorm.toString(), w.resting ? 1 : 0, w.restUntil, w.workLeft, w.last, w.carry, w.made,
                String.join(",", w.off), w.water == null ? null : w.water.text(), zs.toString());
    }

    public void delete(Worker w) {
        workers.remove(w.id);
        db.execute("DELETE FROM eco_workers WHERE id = ?", w.id);
    }

    // ------------------------------------------------------------------------------------------ dorms

    public Collection<Dorm> dorms() {
        return List.copyOf(dorms.values());
    }

    public Dorm dorm(UUID id) {
        return id == null ? null : dorms.get(id);
    }

    public void save(Dorm d) {
        dorms.put(d.id(), d);
        db.execute(db.upsert("eco_worker_dorms", List.of("id"), List.of("owner", "world", "world_id", "x", "y", "z", "yaw")),
                d.id().toString(), d.owner().toString(), d.world(), d.worldId().toString(), d.x(), d.y(), d.z(), (double) d.yaw());
    }

    public Dorm removeDorm(UUID id) {
        Dorm d = dorms.remove(id);
        if (d != null) db.execute("DELETE FROM eco_worker_dorms WHERE id = ?", id.toString());
        return d;
    }

    // ------------------------------------------------------------------------------------------ 갱도 입구

    public Collection<Entrance> entrances() {
        return List.copyOf(entrances.values());
    }

    public Entrance entrance(UUID id) {
        return id == null ? null : entrances.get(id);
    }

    public void save(Entrance e) {
        entrances.put(e.id(), e);
        db.execute(db.upsert("eco_hand_posts", List.of("id"), List.of("job", "owner", "world", "world_id", "x", "y", "z", "habitat", "wx", "wy",
                        "wz", "last_at", "carry", "scarecrow")),
                e.id().toString(), "mine", e.owner().toString(), e.world(), e.worldId().toString(), e.x(), e.y(), e.z(), null, e.x(), e.y(), e.z(),
                0L, 0.0, 0);
    }

    public Entrance removeEntrance(UUID id) {
        Entrance e = entrances.remove(id);
        if (e != null) db.execute("DELETE FROM eco_hand_posts WHERE id = ?", id.toString());
        return e;
    }

    // ------------------------------------------------------------------------------------------ bins

    public Collection<Bin> bins() {
        return List.copyOf(bins.values());
    }

    public Bin bin(UUID id) {
        return id == null ? null : bins.get(id);
    }

    public void save(Bin b) {
        bins.put(b.id, b);
        db.execute(db.upsert("eco_hand_bins", List.of("id"), List.of("job", "owner", "world", "world_id", "x", "y", "z", "tier",
                        "release_common", "items", "seeds", "stock")),
                b.id.toString(), b.job, b.owner.toString(), b.world, b.worldId.toString(), b.x, b.y, b.z, b.tier, b.release ? 1 : 0,
                null, bytes(b.seeds), stock(b.stock));
    }

    public Bin removeBin(UUID id) {
        Bin b = bins.remove(id);
        if (b != null) db.execute("DELETE FROM eco_hand_bins WHERE id = ?", id.toString());
        return b;
    }

    public void reset() {
        workers.clear();
        dorms.clear();
        entrances.clear();
        bins.clear();
        db.execute("DELETE FROM eco_workers");
        db.execute("DELETE FROM eco_worker_dorms");
        db.execute("DELETE FROM eco_hand_posts");
        db.execute("DELETE FROM eco_hand_bins");
    }
}
