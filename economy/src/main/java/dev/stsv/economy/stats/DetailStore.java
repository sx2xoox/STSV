package dev.stsv.economy.stats;

import dev.stsv.core.data.Db;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 관리자 성적, per player per day: active and AFK seconds, active seconds per kind of work, ores / crops / fish, and the
 * sale income per producing job. Today is counted in memory and written once a minute (and on quit / a new day).
 */
public final class DetailStore {

    /** Indexes of a day row. */
    public static final int ACTIVE = 0, AFK = 1, WORK = 2, ORES = 2 + 7, CROPS = 10, FISH = 11, SIZE = 12;

    private static final List<String> COLUMNS = List.of("active_s", "afk_s", "mining_s", "farming_s", "fishing_s", "machines_s",
            "hauling_s", "building_s", "other_s", "ores", "crops", "fish");

    public record Row(int day, UUID player, long[] v) {}

    public record JobRow(int day, UUID player, String job, long income) {}

    /**
     * 생산액 of one player in one job on one day ({@link Production}): gathered = G of what they gathered, added = G their
     * machines and furnaces added, events = how many events, clamped = how many of them were cut to their cap.
     */
    public record ProdRow(int day, UUID player, String job, long gathered, long added, long events, long clamped) {
        public long total() {
            return Production.add(gathered, added);
        }
    }

    /** Indexes of an in-memory production counter. */
    static final int P_GATHERED = 0, P_ADDED = 1, P_EVENTS = 2, P_CLAMPED = 3;

    private final Db db;
    private int today = -1;
    private final Map<UUID, long[]> rows = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Long>> income = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, long[]>> prod = new ConcurrentHashMap<>();
    private final Set<UUID> dirty = ConcurrentHashMap.newKeySet();

    public DetailStore(Db db) {
        this.db = db;
    }

    public void init(int day) {
        StringBuilder cols = new StringBuilder();
        for (String c : COLUMNS) cols.append(c).append(" BIGINT NOT NULL DEFAULT 0, ");
        db.migrate("eco_activity_detail", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS eco_activity_detail (day INT NOT NULL, player CHAR(36) NOT NULL, " + cols
                        + "PRIMARY KEY (day, player))",
                "CREATE TABLE IF NOT EXISTS eco_activity_job (day INT NOT NULL, player CHAR(36) NOT NULL, job VARCHAR(32) NOT NULL, "
                        + "income BIGINT NOT NULL, PRIMARY KEY (day, player, job))"),
                // 2: 생산액 (production value), per job
                List.of("CREATE TABLE IF NOT EXISTS eco_activity_prod (day INT NOT NULL, player CHAR(36) NOT NULL, job VARCHAR(32) NOT NULL, "
                        + "gathered BIGINT NOT NULL DEFAULT 0, value_added BIGINT NOT NULL DEFAULT 0, events BIGINT NOT NULL DEFAULT 0, "
                        + "clamped BIGINT NOT NULL DEFAULT 0, PRIMARY KEY (day, player, job))"),
                // 3: the real calendar date of each economy day (the calendar can run ahead: calendar.offset), first write wins
                List.of("CREATE TABLE IF NOT EXISTS eco_day_real (day INT NOT NULL PRIMARY KEY, real_date CHAR(10) NOT NULL)")));
        load(day);
    }

    private void load(int day) {
        today = day;
        rows.clear();
        income.clear();
        prod.clear();
        dirty.clear();
        for (Row r : db.sync(c -> Db.query(c, select() + " WHERE day = ?", DetailStore::row, day))) rows.put(r.player(), r.v());
        for (JobRow r : db.sync(c -> Db.query(c, "SELECT day, player, job, income FROM eco_activity_job WHERE day = ?", DetailStore::jobRow, day))) {
            income.computeIfAbsent(r.player(), k -> new ConcurrentHashMap<>()).put(r.job(), r.income());
        }
        for (ProdRow r : db.sync(c -> Db.query(c, PROD_SELECT + " WHERE day = ?", DetailStore::prodRow, day))) {
            prod.computeIfAbsent(r.player(), k -> new ConcurrentHashMap<>()).put(r.job(), new long[]{r.gathered(), r.added(), r.events(), r.clamped()});
        }
    }

    static final String PROD_SELECT = "SELECT day, player, job, gathered, value_added, events, clamped FROM eco_activity_prod";

    static ProdRow prodRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ProdRow(rs.getInt(1), UUID.fromString(rs.getString(2)), rs.getString(3), rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7));
    }

    private static String select() {
        return "SELECT day, player, " + String.join(", ", COLUMNS) + " FROM eco_activity_detail";
    }

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        long[] v = new long[SIZE];
        for (int i = 0; i < SIZE; i++) v[i] = rs.getLong(3 + i);
        return new Row(rs.getInt(1), UUID.fromString(rs.getString(2)), v);
    }

    private static JobRow jobRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new JobRow(rs.getInt(1), UUID.fromString(rs.getString(2)), rs.getString(3), rs.getLong(4));
    }

    public int today() {
        return today;
    }

    private long[] row(UUID player) {
        return rows.computeIfAbsent(player, k -> new long[SIZE]);
    }

    /** A resolved minute. */
    public void add(UUID player, ActivityTrack.Minute m) {
        long[] r = row(player);
        if (m.active()) {
            r[ACTIVE] += m.seconds();
            r[WORK + (m.work() == null ? Work.OTHER : m.work()).ordinal()] += m.seconds();
        } else {
            r[AFK] += m.seconds();
        }
        dirty.add(player);
    }

    /** ores / crops / fish (ORES, CROPS, FISH). */
    public void count(UUID player, int index, long n) {
        if (n <= 0) return;
        row(player)[index] += n;
        dirty.add(player);
    }

    public void addIncome(UUID player, String job, long amount) {
        if (amount <= 0) return;
        income.computeIfAbsent(player, k -> new ConcurrentHashMap<>()).merge(job, amount, Long::sum);
        dirty.add(player);
    }

    /** A production event's G for one job (gathered or value added), counted once; clamped = it was cut to its cap. */
    public void addProduction(UUID player, String job, long gathered, long added, boolean clamped) {
        if (gathered <= 0 && added <= 0 && !clamped) return;
        long[] c = prod.computeIfAbsent(player, k -> new ConcurrentHashMap<>()).computeIfAbsent(job, k -> new long[4]);
        synchronized (c) {
            c[P_GATHERED] = Production.add(c[P_GATHERED], gathered);
            c[P_ADDED] = Production.add(c[P_ADDED], added);
            c[P_EVENTS] = Production.add(c[P_EVENTS], 1);
            if (clamped) c[P_CLAMPED] = Production.add(c[P_CLAMPED], 1);
        }
        dirty.add(player);
    }

    /** Today's 생산액 of a player in a job so far (gathered + added). */
    public long production(UUID player, String job) {
        Map<String, long[]> m = prod.get(player);
        long[] c = m == null ? null : m.get(job);
        if (c == null) return 0;
        synchronized (c) {
            return Production.add(c[P_GATHERED], c[P_ADDED]);
        }
    }

    public void flush() {
        for (UUID u : List.copyOf(dirty)) save(u);
    }

    public void save(UUID player) {
        dirty.remove(player);
        long[] r = rows.get(player);
        if (r != null) {
            Object[] args = new Object[2 + SIZE];
            args[0] = today;
            args[1] = player.toString();
            for (int i = 0; i < SIZE; i++) args[2 + i] = r[i];
            db.execute(db.upsert("eco_activity_detail", List.of("day", "player"), COLUMNS), args);
        }
        Map<String, Long> inc = income.get(player);
        if (inc != null) {
            for (Map.Entry<String, Long> e : inc.entrySet()) {
                db.execute(db.upsert("eco_activity_job", List.of("day", "player", "job"), List.of("income")), today, player.toString(), e.getKey(), e.getValue());
            }
        }
        Map<String, long[]> pr = prod.get(player);
        if (pr != null) {
            for (Map.Entry<String, long[]> e : pr.entrySet()) {
                long[] c;
                synchronized (e.getValue()) {
                    c = e.getValue().clone();
                }
                db.execute(db.upsert("eco_activity_prod", List.of("day", "player", "job"), List.of("gathered", "value_added", "events", "clamped")),
                        today, player.toString(), e.getKey(), c[P_GATHERED], c[P_ADDED], c[P_EVENTS], c[P_CLAMPED]);
            }
        }
    }

    /** A new day: today's rows are written and forgotten. */
    public void newDay(int day) {
        flush();
        load(day);
    }

    /** Today's rows as they are in memory (copies). */
    public List<Row> todayRows() {
        List<Row> out = new ArrayList<>();
        rows.forEach((k, v) -> out.add(new Row(today, k, v.clone())));
        return out;
    }

    public List<JobRow> todayIncome() {
        List<JobRow> out = new ArrayList<>();
        income.forEach((k, m) -> m.forEach((job, n) -> out.add(new JobRow(today, k, job, n))));
        return out;
    }

    public List<ProdRow> todayProduction() {
        List<ProdRow> out = new ArrayList<>();
        prod.forEach((k, m) -> m.forEach((job, c) -> {
            synchronized (c) {
                out.add(new ProdRow(today, k, job, c[P_GATHERED], c[P_ADDED], c[P_EVENTS], c[P_CLAMPED]));
            }
        }));
        return out;
    }

    public CompletableFuture<List<Row>> rows(int from, int to) {
        return db.async(c -> Db.query(c, select() + " WHERE day >= ? AND day <= ?", DetailStore::row, from, to));
    }

    public CompletableFuture<List<JobRow>> income(int from, int to) {
        return db.async(c -> Db.query(c, "SELECT day, player, job, income FROM eco_activity_job WHERE day >= ? AND day <= ?",
                DetailStore::jobRow, from, to));
    }

    /** The real date of an economy day, as it is now (only the first write for a day counts). */
    public void realDate(int day, java.time.LocalDate real) {
        db.execute(db.upsert("eco_day_real", List.of("day", "real_date"), List.of()), day, real.toString());
    }

    public void reset() {
        rows.clear();
        income.clear();
        prod.clear();
        dirty.clear();
        db.execute("DELETE FROM eco_activity_detail");
        db.execute("DELETE FROM eco_activity_job");
        db.execute("DELETE FROM eco_activity_prod");
        db.execute("DELETE FROM eco_day_real");
    }
}
