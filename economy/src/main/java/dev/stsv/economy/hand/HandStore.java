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
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 일꾼 (workers), 일터 (posts: 농장 관리소, 낚시 자리, 갱도 입구; by their furniture display's id) and 창고 (bins: 곳간, 어창,
 * 광차; the same).
 * All in memory, written through on change (posts' running numbers at most once a minute: {@link HandModule}).
 */
public final class HandStore {

    /**
     * A worker of one kind of work (hands.yml jobs id). level: Lv1 ..; xp: hours worked toward the next level (they run on past
     * it until the owner pays the 교육). post: the 일터 it works at, null when it rests. hours: the hours of before the levels
     * (economy 3.197.0, one worker at any work), read once to fold them in, then empty.
     */
    public static final class Hand {
        public final long id;
        public final UUID owner;
        public final String name;
        public final int look;
        public final long created;
        public String job;
        public int level = 1;
        public double xp;
        public final Map<String, Double> hours = new TreeMap<>();
        public UUID post;

        public Hand(long id, UUID owner, String name, int look, long created, String job) {
            this.id = id;
            this.owner = owner;
            this.name = name;
            this.look = look;
            this.created = created;
            this.job = job;
        }

        public double hours(String job) {
            return hours.getOrDefault(job, 0.0);
        }
    }

    /** An 일터. last = the time its work was settled up to; carry = work under one harvest or catch, carried on. */
    public static final class Post {
        public final UUID id;
        public final String job;
        public final UUID owner;
        public final String world;
        public final UUID worldId;
        public final int x, y, z;
        /** the water a 낚시 자리 fishes (fish.yml habitat) and its block; farm: null */
        public final String habitat;
        public final int wx, wy, wz;
        public long last;
        public double carry;
        /** the scarecrow of its chunk is this post's own (core Scarecrows.add) */
        public boolean scarecrow;
        /** a 갱도 입구's chosen depth (hands.yml depths id); null = the deepest open one */
        public String depth;

        public Post(UUID id, String job, UUID owner, String world, UUID worldId, int x, int y, int z, String habitat, int wx, int wy, int wz,
                    long last) {
            this.id = id;
            this.job = job;
            this.owner = owner;
            this.world = world;
            this.worldId = worldId;
            this.x = x;
            this.y = y;
            this.z = z;
            this.habitat = habitat;
            this.wx = wx;
            this.wy = wy;
            this.wz = wz;
            this.last = last;
        }

        public int cx() {
            return x >> 4;
        }

        public int cz() {
            return z >> 4;
        }
    }

    /**
     * A 창고. stock: what it holds, by item id (custom or vanilla) and count (no stacks: it holds tens of thousands); seeds: a
     * 곳간's seeds, apart (one stack of each kind); release: an 어창 lets common fish go. old: the stacks of before the counts
     * (economy 3.197.0), folded into stock once on load.
     */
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
        public final List<ItemStack> old = new ArrayList<>();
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

        public int cx() {
            return x >> 4;
        }

        public int cz() {
            return z >> 4;
        }

        public long count() {
            long n = 0;
            for (long v : stock.values()) n += v;
            return n;
        }

        public boolean empty() {
            return stock.isEmpty() && seeds.isEmpty() && old.isEmpty();
        }
    }

    private final Db db;
    private final Map<Long, Hand> hands = new LinkedHashMap<>();
    private final Map<UUID, Post> posts = new ConcurrentHashMap<>();
    private final Map<UUID, Bin> bins = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> dorms = new ConcurrentHashMap<>();
    private long nextId = 1;

    public HandStore(Db db) {
        this.db = db;
    }

    public void init() {
        String blob = MailStore.blob(db);
        String text = db.dialect() == Db.Dialect.MYSQL ? "MEDIUMTEXT" : "TEXT";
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
                // 2 (economy 3.198.0): one worker of each work with levels and 교육; a 갱도 입구's depth; 창고 by counts
                List.of("ALTER TABLE eco_hands ADD COLUMN job VARCHAR(16)",
                        "ALTER TABLE eco_hands ADD COLUMN level INT NOT NULL DEFAULT 1",
                        "ALTER TABLE eco_hands ADD COLUMN xp DOUBLE NOT NULL DEFAULT 0",
                        "ALTER TABLE eco_hand_posts ADD COLUMN depth VARCHAR(16)",
                        "ALTER TABLE eco_hand_bins ADD COLUMN stock " + text)));
        hands.clear();
        posts.clear();
        bins.clear();
        dorms.clear();
        for (Object[] r : db.sync(c -> Db.query(c, "SELECT id, owner, name, look, created, hours, post, job, level, xp FROM eco_hands ORDER BY id",
                rs -> new Object[]{rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getLong(5), rs.getString(6), rs.getString(7),
                        rs.getString(8), rs.getInt(9), rs.getDouble(10)}))) {
            Hand h = new Hand((Long) r[0], UUID.fromString((String) r[1]), (String) r[2], (Integer) r[3], (Long) r[4], (String) r[7]);
            h.hours.putAll(hours((String) r[5]));
            h.post = r[6] == null ? null : UUID.fromString((String) r[6]);
            h.level = Math.max(1, (Integer) r[8]);
            h.xp = Math.max(0, (Double) r[9]);
            hands.put(h.id, h);
            nextId = Math.max(nextId, h.id + 1);
        }
        for (Object[] r : db.sync(c -> Db.query(c, "SELECT id, job, owner, world, world_id, x, y, z, habitat, wx, wy, wz, last_at, carry, scarecrow, "
                + "depth FROM eco_hand_posts", rs -> new Object[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getInt(6), rs.getInt(7), rs.getInt(8), rs.getString(9), rs.getInt(10), rs.getInt(11), rs.getInt(12), rs.getLong(13),
                rs.getDouble(14), rs.getInt(15), rs.getString(16)}))) {
            Post p = new Post(UUID.fromString((String) r[0]), (String) r[1], UUID.fromString((String) r[2]), (String) r[3],
                    UUID.fromString((String) r[4]), (Integer) r[5], (Integer) r[6], (Integer) r[7], (String) r[8], (Integer) r[9],
                    (Integer) r[10], (Integer) r[11], (Long) r[12]);
            p.carry = (Double) r[13];
            p.scarecrow = (Integer) r[14] != 0;
            p.depth = (String) r[15];
            posts.put(p.id, p);
        }
        for (Object[] r : db.sync(c -> Db.query(c, "SELECT id, job, owner, world, world_id, x, y, z, tier, release_common, items, seeds, stock "
                + "FROM eco_hand_bins", rs -> new Object[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getInt(6), rs.getInt(7), rs.getInt(8), rs.getInt(9), rs.getInt(10), rs.getBytes(11), rs.getBytes(12), rs.getString(13)}))) {
            Bin b = new Bin(UUID.fromString((String) r[0]), (String) r[1], UUID.fromString((String) r[2]), (String) r[3],
                    UUID.fromString((String) r[4]), (Integer) r[5], (Integer) r[6], (Integer) r[7], (Integer) r[8]);
            b.release = (Integer) r[9] != 0;
            read((byte[]) r[10], b.old);
            read((byte[]) r[11], b.seeds);
            b.stock.putAll(stock((String) r[12]));
            bins.put(b.id, b);
        }
        for (Object[] r : db.sync(c -> Db.query(c, "SELECT owner, slots FROM eco_hand_dorms",
                rs -> new Object[]{rs.getString(1), rs.getInt(2)}))) {
            dorms.put(UUID.fromString((String) r[0]), (Integer) r[1]);
        }
    }

    private static void read(byte[] data, List<ItemStack> into) {
        if (data == null) return;
        for (ItemStack it : ItemStack.deserializeItemsFromBytes(data)) if (it != null && !it.isEmpty()) into.add(it);
    }

    private static byte[] bytes(List<ItemStack> items) {
        return items.isEmpty() ? null : ItemStack.serializeItemsAsBytes(items.toArray(new ItemStack[0]));
    }

    /** "farm=12.5;fish=3" -> map. */
    static Map<String, Double> hours(String s) {
        Map<String, Double> out = new TreeMap<>();
        if (s == null || s.isBlank()) return out;
        for (String part : s.split(";")) {
            int i = part.indexOf('=');
            if (i <= 0) continue;
            try {
                out.put(part.substring(0, i).trim(), Double.parseDouble(part.substring(i + 1).trim()));
            } catch (NumberFormatException ignored) {
                // a bad part: left out
            }
        }
        return out;
    }

    static String hours(Map<String, Double> m) {
        StringBuilder sb = new StringBuilder();
        m.forEach((k, v) -> {
            if (!sb.isEmpty()) sb.append(';');
            sb.append(k).append('=').append(String.format(java.util.Locale.ROOT, "%.4f", v));
        });
        return sb.toString();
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

    // ------------------------------------------------------------------------------------------ hands

    public Collection<Hand> hands() {
        return List.copyOf(hands.values());
    }

    public Hand hand(long id) {
        return hands.get(id);
    }

    public List<Hand> of(UUID owner) {
        List<Hand> out = new ArrayList<>();
        for (Hand h : hands.values()) if (h.owner.equals(owner)) out.add(h);
        return out;
    }

    public Hand at(UUID post) {
        if (post == null) return null;
        for (Hand h : hands.values()) if (post.equals(h.post)) return h;
        return null;
    }

    /** The owner's worker of a kind of work, or null. */
    public Hand of(UUID owner, String job) {
        for (Hand h : hands.values()) if (h.owner.equals(owner) && job.equals(h.job)) return h;
        return null;
    }

    public Hand add(UUID owner, String name, int look, long created, String job) {
        Hand h = new Hand(nextId++, owner, name, look, created, job);
        hands.put(h.id, h);
        save(h);
        return h;
    }

    public void save(Hand h) {
        db.execute(db.upsert("eco_hands", List.of("id"), List.of("owner", "name", "look", "created", "hours", "post", "job", "level", "xp")),
                h.id, h.owner.toString(), h.name, h.look, h.created, hours(h.hours), h.post == null ? null : h.post.toString(), h.job,
                h.level, h.xp);
    }

    public void delete(Hand h) {
        hands.remove(h.id);
        db.execute("DELETE FROM eco_hands WHERE id = ?", h.id);
    }

    /** The dorm rooms bought before 3.198.0 (no dorms since: one worker of each work), owner -> rooms. */
    public Map<UUID, Integer> dorms() {
        return Map.copyOf(dorms);
    }

    public void dropDorm(UUID owner) {
        dorms.remove(owner);
        db.execute("DELETE FROM eco_hand_dorms WHERE owner = ?", owner.toString());
    }

    // ------------------------------------------------------------------------------------------ posts

    public Collection<Post> posts() {
        return List.copyOf(posts.values());
    }

    public Post post(UUID id) {
        return id == null ? null : posts.get(id);
    }

    /** The 일터 of a chunk (one a chunk), or null. */
    public Post postIn(String world, int cx, int cz) {
        for (Post p : posts.values()) if (p.cx() == cx && p.cz() == cz && p.world.equals(world)) return p;
        return null;
    }

    public void save(Post p) {
        posts.put(p.id, p);
        db.execute(db.upsert("eco_hand_posts", List.of("id"), List.of("job", "owner", "world", "world_id", "x", "y", "z", "habitat", "wx", "wy",
                        "wz", "last_at", "carry", "scarecrow", "depth")),
                p.id.toString(), p.job, p.owner.toString(), p.world, p.worldId.toString(), p.x, p.y, p.z, p.habitat, p.wx, p.wy, p.wz, p.last,
                p.carry, p.scarecrow ? 1 : 0, p.depth);
    }

    public Post removePost(UUID id) {
        Post p = posts.remove(id);
        if (p != null) db.execute("DELETE FROM eco_hand_posts WHERE id = ?", id.toString());
        return p;
    }

    // ------------------------------------------------------------------------------------------ bins

    public Collection<Bin> bins() {
        return List.copyOf(bins.values());
    }

    public Bin bin(UUID id) {
        return id == null ? null : bins.get(id);
    }

    /** The 창고 of a chunk (one a chunk), or null. */
    public Bin binIn(String world, int cx, int cz) {
        for (Bin b : bins.values()) if (b.cx() == cx && b.cz() == cz && b.world.equals(world)) return b;
        return null;
    }

    public void save(Bin b) {
        bins.put(b.id, b);
        db.execute(db.upsert("eco_hand_bins", List.of("id"), List.of("job", "owner", "world", "world_id", "x", "y", "z", "tier",
                        "release_common", "items", "seeds", "stock")),
                b.id.toString(), b.job, b.owner.toString(), b.world, b.worldId.toString(), b.x, b.y, b.z, b.tier, b.release ? 1 : 0,
                bytes(b.old), bytes(b.seeds), stock(b.stock));
    }

    public Bin removeBin(UUID id) {
        Bin b = bins.remove(id);
        if (b != null) db.execute("DELETE FROM eco_hand_bins WHERE id = ?", id.toString());
        return b;
    }

    public void reset() {
        hands.clear();
        posts.clear();
        bins.clear();
        dorms.clear();
        db.execute("DELETE FROM eco_hands");
        db.execute("DELETE FROM eco_hand_posts");
        db.execute("DELETE FROM eco_hand_bins");
        db.execute("DELETE FROM eco_hand_dorms");
    }
}
