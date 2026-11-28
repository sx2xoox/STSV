package dev.stsv.core.minigame.parkour;

import dev.stsv.core.data.Db;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 점프맵 records: every player's best time on every course (with its falls and checkpoint splits), how many runs they
 * started, how many they finished, how often they fell, when they first finished. 오늘의 코스 keeps a course of its
 * own each day (daily-yyyymmdd), so its records are per day. Kept in memory too, read once at start; every write goes
 * to the database thread. No Bukkit types (unit-tested on SQLite).
 */
public final class ParkourStore {

    private static final List<List<String>> SCHEMA = List.of(List.of(
            "CREATE TABLE IF NOT EXISTS stsv_parkour_records (course VARCHAR(40) NOT NULL, player CHAR(36) NOT NULL, name VARCHAR(32) NOT NULL, "
                    + "best_ms BIGINT NOT NULL, best_deaths INT NOT NULL, splits VARCHAR(1024) NOT NULL, runs INT NOT NULL, clears INT NOT NULL, "
                    + "deaths INT NOT NULL, first_clear BIGINT NOT NULL, updated BIGINT NOT NULL, PRIMARY KEY (course, player))"));

    /** One player's record on one course (best 0 = never finished). */
    public record Row(String course, UUID player, String name, long bestMs, int bestDeaths, long[] splits, int runs, int clears, int deaths,
                      long firstClear, long updated) {}

    /** What a finished run did: the new row, whether it beat their own best, the course's, and who had finished before. */
    public record Result(Row row, boolean pb, boolean record, long oldRecord, boolean firstClearEver, boolean firstClearMine) {}

    private final Db db;
    private final Map<String, Map<UUID, Row>> rows = new HashMap<>();

    public ParkourStore(Db db) {
        this.db = db;
    }

    /** Creates the table and reads every record (blocking: only while the plugin starts). */
    public void init() {
        db.migrate("parkour", SCHEMA);
        List<Row> all = db.sync(c -> Db.query(c, "SELECT course, player, name, best_ms, best_deaths, splits, runs, clears, deaths, first_clear, updated "
                + "FROM stsv_parkour_records", rs -> new Row(rs.getString(1), UUID.fromString(rs.getString(2)), rs.getString(3), rs.getLong(4),
                rs.getInt(5), splits(rs.getString(6)), rs.getInt(7), rs.getInt(8), rs.getInt(9), rs.getLong(10), rs.getLong(11))));
        synchronized (this) {
            rows.clear();
            for (Row r : all) rows.computeIfAbsent(r.course(), k -> new HashMap<>()).put(r.player(), r);
        }
    }

    static long[] splits(String s) {
        if (s == null || s.isBlank()) return new long[0];
        String[] p = s.split(",");
        long[] out = new long[p.length];
        for (int i = 0; i < p.length; i++) {
            try {
                out[i] = Long.parseLong(p[i].trim());
            } catch (NumberFormatException e) {
                out[i] = -1;
            }
        }
        return out;
    }

    static String splits(long[] s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length; i++) {
            if (i > 0) b.append(',');
            b.append(s[i]);
        }
        String out = b.toString();
        return out.length() > 1000 ? out.substring(0, 1000) : out;
    }

    private void write(Row w) {
        db.async(c -> Db.update(c, db.upsert("stsv_parkour_records", List.of("course", "player"),
                        List.of("name", "best_ms", "best_deaths", "splits", "runs", "clears", "deaths", "first_clear", "updated")),
                w.course(), w.player().toString(), w.name(), w.bestMs(), w.bestDeaths(), splits(w.splits()), w.runs(), w.clears(), w.deaths(),
                w.firstClear(), w.updated()));
    }

    private Row empty(String course, UUID player, String name) {
        return new Row(course, player, name, 0, 0, new long[0], 0, 0, 0, 0, 0);
    }

    /** A run started (the clock ran). */
    public synchronized Row started(String course, UUID player, String name, long now) {
        Map<UUID, Row> t = rows.computeIfAbsent(course, k -> new HashMap<>());
        Row o = t.getOrDefault(player, empty(course, player, name));
        Row n = new Row(course, player, name, o.bestMs(), o.bestDeaths(), o.splits(), o.runs() + 1, o.clears(), o.deaths(), o.firstClear(), now);
        t.put(player, n);
        write(n);
        return n;
    }

    /** A run ended without finishing: its falls still count. */
    public synchronized Row gaveUp(String course, UUID player, String name, int deaths, long now) {
        if (deaths <= 0) return get(course, player);
        Map<UUID, Row> t = rows.computeIfAbsent(course, k -> new HashMap<>());
        Row o = t.getOrDefault(player, empty(course, player, name));
        Row n = new Row(course, player, name, o.bestMs(), o.bestDeaths(), o.splits(), o.runs(), o.clears(), o.deaths() + deaths, o.firstClear(), now);
        t.put(player, n);
        write(n);
        return n;
    }

    /** A run finished in ms with these falls and splits (ms since the start, per checkpoint). */
    public synchronized Result finished(String course, UUID player, String name, long ms, int deaths, long[] splits, long now) {
        Map<UUID, Row> t = rows.computeIfAbsent(course, k -> new HashMap<>());
        long oldRecord = best(course);
        boolean anyBefore = false;
        for (Row r : t.values()) if (r.clears() > 0) anyBefore = true;
        Row o = t.getOrDefault(player, empty(course, player, name));
        boolean pb = o.bestMs() == 0 || ms < o.bestMs();
        Row n = new Row(course, player, name, pb ? ms : o.bestMs(), pb ? deaths : o.bestDeaths(), pb ? splits.clone() : o.splits(), o.runs(),
                o.clears() + 1, o.deaths() + deaths, o.firstClear() == 0 ? now : o.firstClear(), now);
        t.put(player, n);
        write(n);
        boolean record = pb && (oldRecord == 0 || ms < oldRecord);
        return new Result(n, pb, record, oldRecord, !anyBefore, o.clears() == 0);
    }

    /** The course's best time, ms (0 = nobody has finished). */
    public synchronized long best(String course) {
        long best = 0;
        for (Row r : rows.getOrDefault(course, Map.of()).values()) if (r.bestMs() > 0 && (best == 0 || r.bestMs() < best)) best = r.bestMs();
        return best;
    }

    /** The top n by best time (players who never finished left out), ties by who set it first. */
    public synchronized List<Row> top(String course, int n) {
        List<Row> out = new ArrayList<>();
        for (Row r : rows.getOrDefault(course, Map.of()).values()) if (r.bestMs() > 0) out.add(r);
        out.sort(Comparator.comparingLong(Row::bestMs).thenComparingLong(Row::updated));
        return out.size() > n ? List.copyOf(out.subList(0, n)) : List.copyOf(out);
    }

    /** A player's rank (1 = best), 0 when they never finished. */
    public synchronized int rank(String course, UUID player) {
        Row mine = get(course, player);
        if (mine == null || mine.bestMs() <= 0) return 0;
        int rank = 1;
        for (Row r : rows.getOrDefault(course, Map.of()).values())
            if (r.bestMs() > 0 && (r.bestMs() < mine.bestMs() || r.bestMs() == mine.bestMs() && r.updated() < mine.updated())) rank++;
        return rank;
    }

    /** How many players have finished the course. */
    public synchronized int finishers(String course) {
        int n = 0;
        for (Row r : rows.getOrDefault(course, Map.of()).values()) if (r.clears() > 0) n++;
        return n;
    }

    public synchronized Row get(String course, UUID player) {
        return rows.getOrDefault(course, Map.of()).get(player);
    }

    /** The courses with records (the day courses among them). */
    public synchronized List<String> courses() {
        return List.copyOf(rows.keySet());
    }

    /** Wipes records: of a course (null = all), of a player (null = everyone). Completes with how many went. */
    public synchronized CompletableFuture<Integer> reset(String course, UUID player) {
        int n = 0;
        for (Map.Entry<String, Map<UUID, Row>> e : rows.entrySet()) {
            if (course != null && !e.getKey().equals(course)) continue;
            if (player == null) {
                n += e.getValue().size();
                e.getValue().clear();
            } else if (e.getValue().remove(player) != null) n++;
        }
        StringBuilder sql = new StringBuilder("DELETE FROM stsv_parkour_records WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (course != null) {
            sql.append(" AND course = ?");
            args.add(course);
        }
        if (player != null) {
            sql.append(" AND player = ?");
            args.add(player.toString());
        }
        int count = n;
        return db.async(c -> Db.update(c, sql.toString(), args.toArray())).thenApply(x -> count);
    }
}
