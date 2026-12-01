package dev.stsv.economy.driver;

import dev.stsv.core.data.Db;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The drivers (stsv_eco_driver), each owner's dorm size (stsv_eco_driver_dorm) and the runs (stsv_eco_driver_run, kept after
 * they end: the log). Everything is read at start (an owner has at most a dorm's worth of drivers). No Bukkit types:
 * unit-tested on SQLite.
 */
public final class DriverStore {

    private final Db db;

    public DriverStore(Db db) {
        this.db = db;
    }

    public void init() {
        String id = db.dialect() == Db.Dialect.MYSQL ? "id BIGINT PRIMARY KEY AUTO_INCREMENT" : "id INTEGER PRIMARY KEY AUTOINCREMENT";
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

    // ---- drivers

    private static final String COLS = "id, owner, name, type, skin, grade, driving, care, luck, traits, xp, edu, refines, retrains, books, created, run";

    private static Driver driver(ResultSet rs) throws SQLException {
        return new Driver(rs.getLong(1), UUID.fromString(rs.getString(2)), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getDouble(7), rs.getDouble(8), rs.getDouble(9), Driver.traits(rs.getString(10)), rs.getDouble(11), rs.getInt(12), rs.getInt(13),
                rs.getInt(14), rs.getInt(15), rs.getLong(16), rs.getLong(17));
    }

    /** A new driver: stored, its id set on it. */
    public CompletableFuture<Driver> add(Driver d) {
        return db.async(c -> {
            d.id = Db.insert(c, "INSERT INTO stsv_eco_driver (owner, name, type, skin, grade, driving, care, luck, traits, xp, edu, refines, "
                            + "retrains, books, created, run) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", d.owner.toString(), cut(d.name, 32),
                    d.type, d.skin, d.grade, d.driving, d.care, d.luck, d.traitCodes(), d.xp, d.edu, d.refines, d.retrains, d.books, d.created, d.run);
            return d;
        });
    }

    /** Everything about a driver that changes (stats, traits, experience, education, counts, its run). */
    public CompletableFuture<Void> save(Driver d) {
        return db.execute("UPDATE stsv_eco_driver SET name = ?, driving = ?, care = ?, luck = ?, traits = ?, xp = ?, edu = ?, refines = ?, "
                        + "retrains = ?, books = ?, run = ? WHERE id = ?", cut(d.name, 32), d.driving, d.care, d.luck, d.traitCodes(), d.xp, d.edu,
                d.refines, d.retrains, d.books, d.run, d.id);
    }

    public CompletableFuture<Boolean> delete(long id) {
        return db.async(c -> Db.update(c, "DELETE FROM stsv_eco_driver WHERE id = ?", id) == 1);
    }

    /** Every driver, oldest first. */
    public List<Driver> all() {
        return db.sync(c -> Db.query(c, "SELECT " + COLS + " FROM stsv_eco_driver ORDER BY id", DriverStore::driver));
    }

    // ---- dorm

    /** Every owner's dorm size that was ever bought up (others have the base). */
    public Map<UUID, Integer> dorms() {
        Map<UUID, Integer> out = new HashMap<>();
        db.sync(c -> Db.query(c, "SELECT owner, slots FROM stsv_eco_driver_dorm", rs -> out.put(UUID.fromString(rs.getString(1)), rs.getInt(2))));
        return out;
    }

    public CompletableFuture<Void> dorm(UUID owner, int slots) {
        return db.execute(db.upsert("stsv_eco_driver_dorm", List.of("owner"), List.of("slots")), owner.toString(), slots);
    }

    // ---- runs

    private static final String RUN = "id, owner, driver, vehicle, item, generation, kind, terminal, dock, trip, straight, started, sell, eta, ratio, "
            + "time_mult, status, paid, books";

    private static DriverRun run(ResultSet rs) throws SQLException {
        return new DriverRun(rs.getLong(1), UUID.fromString(rs.getString(2)), rs.getLong(3), rs.getLong(4), rs.getString(5), rs.getInt(6),
                rs.getString(7), rs.getString(8), rs.getString(9), rs.getLong(10), rs.getDouble(11), rs.getLong(12), rs.getLong(13), rs.getLong(14),
                rs.getDouble(15), rs.getDouble(16), DriverRun.Status.valueOf(rs.getString(17)), rs.getLong(18), rs.getInt(19));
    }

    /** A new run: stored, with its id. */
    public CompletableFuture<DriverRun> start(DriverRun r) {
        return db.async(c -> r.withId(Db.insert(c, "INSERT INTO stsv_eco_driver_run (owner, driver, vehicle, item, generation, kind, terminal, dock, "
                        + "trip, straight, started, sell, eta, ratio, time_mult, status, paid, books) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                r.owner().toString(), r.driver(), r.vehicle(), r.item(), r.generation(), r.kind(), r.terminal(), r.dock(), r.trip(), r.straight(),
                r.started(), r.sell(), r.eta(), r.ratio(), r.time(), r.status().name(), r.paid(), r.books())));
    }

    /** A run as it is now (its status, times, what it paid and brought back). */
    public CompletableFuture<Void> update(DriverRun r) {
        return db.execute("UPDATE stsv_eco_driver_run SET sell = ?, eta = ?, status = ?, paid = ?, books = ? WHERE id = ?", r.sell(), r.eta(),
                r.status().name(), r.paid(), r.books(), r.id());
    }

    /** The runs still out (RUNNING, ARRIVED): read at start, they go on by the clock. */
    public List<DriverRun> open() {
        return db.sync(c -> Db.query(c, "SELECT " + RUN + " FROM stsv_eco_driver_run WHERE status IN ('RUNNING', 'ARRIVED') ORDER BY id", DriverStore::run));
    }

    /** One owner's latest runs (newest first), at most limit. */
    public CompletableFuture<List<DriverRun>> latest(UUID owner, int limit) {
        return db.async(c -> Db.query(c, "SELECT " + RUN + " FROM stsv_eco_driver_run WHERE owner = ? ORDER BY id DESC LIMIT " + Math.max(1, limit),
                DriverStore::run, owner.toString()));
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
