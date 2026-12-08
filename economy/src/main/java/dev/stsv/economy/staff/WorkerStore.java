package dev.stsv.economy.staff;

import dev.stsv.core.data.Db;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The workers (stsv_eco_driver, the old 기사 table: driving is 속도 now) and each owner's dorm size (stsv_eco_driver_dorm).
 * Rows from before 3.173.0 (a grade other than "-") are {@link Old}: the module folds their 교육 and level into the stats
 * once. The old runs table is only read to bring home what was still out. No Bukkit types: unit-tested on SQLite.
 */
public final class WorkerStore {

    /** The grade column of a worker (there are no grades any more). */
    public static final String NO_GRADE = "-";

    private final Db db;

    public WorkerStore(Db db) {
        this.db = db;
    }

    public void init() {
        String id = db.dialect() == Db.Dialect.MYSQL ? "id BIGINT PRIMARY KEY AUTO_INCREMENT" : "id INTEGER PRIMARY KEY AUTOINCREMENT";
        // (the same migration as the 기사 had: on a server that ran them it is done already)
        db.migrate("eco-drivers", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS stsv_eco_driver (" + id + ", owner CHAR(36) NOT NULL, name VARCHAR(32) NOT NULL, "
                        + "type VARCHAR(32) NOT NULL, skin VARCHAR(128), grade VARCHAR(8) NOT NULL, driving DOUBLE NOT NULL, care DOUBLE NOT NULL, "
                        + "luck DOUBLE NOT NULL, traits VARCHAR(128) NOT NULL, xp DOUBLE NOT NULL, edu INT NOT NULL, refines INT NOT NULL, "
                        + "retrains INT NOT NULL, books INT NOT NULL, created BIGINT NOT NULL, run BIGINT NOT NULL)",
                "CREATE INDEX stsv_eco_driver_owner ON stsv_eco_driver (owner)",
                "CREATE TABLE IF NOT EXISTS stsv_eco_driver_dorm (owner CHAR(36) PRIMARY KEY, slots INT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS stsv_eco_driver_run (" + id + ", owner CHAR(36) NOT NULL, driver BIGINT NOT NULL, "
                        + "vehicle BIGINT NOT NULL, item VARCHAR(128) NOT NULL, generation INT NOT NULL, kind VARCHAR(16) NOT NULL, "
                        + "terminal VARCHAR(32), dock VARCHAR(32), trip BIGINT NOT NULL, straight DOUBLE NOT NULL, started BIGINT NOT NULL, "
                        + "sell BIGINT NOT NULL, eta BIGINT NOT NULL, ratio DOUBLE NOT NULL, time_mult DOUBLE NOT NULL, status VARCHAR(12) NOT NULL, "
                        + "paid BIGINT NOT NULL, books INT NOT NULL)",
                "CREATE INDEX stsv_eco_driver_run_status ON stsv_eco_driver_run (status)",
                "CREATE INDEX stsv_eco_driver_run_owner ON stsv_eco_driver_run (owner)")));
    }

    /** A row as stored: the worker, and what an old (graded) one had learned. */
    public record Row(Worker worker, String grade, double xp, int edu) {
        public boolean old() {
            return !NO_GRADE.equals(grade);
        }
    }

    private static final String COLS = "id, owner, name, type, skin, grade, driving, care, luck, xp, edu, created";

    private static Row row(ResultSet rs) throws SQLException {
        Worker w = new Worker(rs.getLong(1), UUID.fromString(rs.getString(2)), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getDouble(7), rs.getDouble(8), rs.getDouble(9), rs.getLong(12));
        return new Row(w, rs.getString(6), rs.getDouble(10), rs.getInt(11));
    }

    /** A new worker: stored, its id set on it. */
    public CompletableFuture<Worker> add(Worker w) {
        return db.async(c -> {
            w.id = Db.insert(c, "INSERT INTO stsv_eco_driver (owner, name, type, skin, grade, driving, care, luck, traits, xp, edu, refines, "
                            + "retrains, books, created, run) VALUES (?, ?, ?, ?, ?, ?, ?, ?, '', 0, 0, 0, 0, 0, ?, 0)", w.owner.toString(), cut(w.name, 32),
                    w.type, w.skin, NO_GRADE, w.speed, w.care, w.luck, w.created);
            return w;
        });
    }

    /** A worker as it is now (its name and stats), stored as one of today's (no grade, nothing learned, on no run). */
    public CompletableFuture<Void> save(Worker w) {
        return db.execute("UPDATE stsv_eco_driver SET name = ?, grade = ?, driving = ?, care = ?, luck = ?, traits = '', xp = 0, edu = 0, "
                + "refines = 0, retrains = 0, books = 0, run = 0 WHERE id = ?", cut(w.name, 32), NO_GRADE, w.speed, w.care, w.luck, w.id);
    }

    public CompletableFuture<Boolean> delete(long id) {
        return db.async(c -> Db.update(c, "DELETE FROM stsv_eco_driver WHERE id = ?", id) == 1);
    }

    /** Every worker, oldest first. */
    public List<Row> all() {
        return db.sync(c -> Db.query(c, "SELECT " + COLS + " FROM stsv_eco_driver ORDER BY id", WorkerStore::row));
    }

    /** Every owner's dorm size that was ever bought up (others have the base). */
    public Map<UUID, Integer> dorms() {
        Map<UUID, Integer> out = new HashMap<>();
        db.sync(c -> Db.query(c, "SELECT owner, slots FROM stsv_eco_driver_dorm", rs -> out.put(UUID.fromString(rs.getString(1)), rs.getInt(2))));
        return out;
    }

    public CompletableFuture<Void> dorm(UUID owner, int slots) {
        return db.execute(db.upsert("stsv_eco_driver_dorm", List.of("owner"), List.of("slots")), owner.toString(), slots);
    }

    /** An old 기사 run still out when the runs were taken away: its id and vehicle. */
    public record OldRun(long id, long vehicle) {}

    public List<OldRun> oldRuns() {
        return db.sync(c -> Db.query(c, "SELECT id, vehicle FROM stsv_eco_driver_run WHERE status IN ('RUNNING', 'ARRIVED') ORDER BY id",
                rs -> new OldRun(rs.getLong(1), rs.getLong(2))));
    }

    /** An old run whose vehicle is home again: over. */
    public CompletableFuture<Void> endOldRun(long id) {
        return db.execute("UPDATE stsv_eco_driver_run SET status = 'RETURNED' WHERE id = ?", id);
    }

    /** Testing: /관리자 초기화 경제서버. */
    public void reset() {
        db.execute("DELETE FROM stsv_eco_driver");
        db.execute("DELETE FROM stsv_eco_driver_dorm");
        db.execute("DELETE FROM stsv_eco_driver_run");
    }

    private static String cut(String s, int n) {
        if (s == null) return "?";
        return s.length() <= n ? s : s.substring(0, n);
    }
}
