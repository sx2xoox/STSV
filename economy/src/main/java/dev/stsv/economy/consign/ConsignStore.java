package dev.stsv.economy.consign;

import dev.stsv.core.data.Db;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 위탁 운송 and 서버 화물 (README): the consignments with their goods held in escrow (stsv_eco_consign), the server's freight
 * jobs (stsv_eco_freight), who took a freight job on which day (stsv_eco_freight_take: one a day) and which sealed trip
 * carries which consignment or freight job (stsv_eco_consign_link: the sale splits the money by it). No Bukkit types:
 * unit-tested on SQLite.
 */
public final class ConsignStore {

    /** The link kinds. */
    public static final String CONSIGN = "consign", FREIGHT = "freight";

    private final Db db;

    public ConsignStore(Db db) {
        this.db = db;
    }

    public void init() {
        String id = db.dialect() == Db.Dialect.MYSQL ? "id BIGINT PRIMARY KEY AUTO_INCREMENT" : "id INTEGER PRIMARY KEY AUTOINCREMENT";
        String blob = db.dialect() == Db.Dialect.MYSQL ? "MEDIUMBLOB" : "BLOB";
        db.migrate("eco-consign", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS stsv_eco_consign (" + id + ", owner CHAR(36) NOT NULL, owner_name VARCHAR(32), items " + blob + " NOT NULL, "
                        + "summary VARCHAR(96), base BIGINT NOT NULL, mode VARCHAR(8) NOT NULL, min_ratio INT NOT NULL, fee INT NOT NULL, dock VARCHAR(32), "
                        + "terminal VARCHAR(32), created BIGINT NOT NULL, ip VARCHAR(64), status VARCHAR(10) NOT NULL, carrier CHAR(36), "
                        + "taken_at BIGINT NOT NULL, trip BIGINT NOT NULL, vehicle BIGINT NOT NULL, paid BIGINT NOT NULL)",
                "CREATE INDEX stsv_eco_consign_status ON stsv_eco_consign (status)",
                "CREATE TABLE IF NOT EXISTS stsv_eco_freight (" + id + ", day INT NOT NULL, cargo VARCHAR(32) NOT NULL, terminal VARCHAR(32) NOT NULL, "
                        + "dock VARCHAR(32) NOT NULL, fare BIGINT NOT NULL, straight DOUBLE NOT NULL, status VARCHAR(10) NOT NULL, carrier CHAR(36), "
                        + "taken_at BIGINT NOT NULL, trip BIGINT NOT NULL, vehicle BIGINT NOT NULL, paid BIGINT NOT NULL)",
                "CREATE INDEX stsv_eco_freight_status ON stsv_eco_freight (status)",
                "CREATE TABLE IF NOT EXISTS stsv_eco_freight_take (player CHAR(36) NOT NULL, day INT NOT NULL, PRIMARY KEY (player, day))",
                "CREATE TABLE IF NOT EXISTS stsv_eco_consign_link (kind VARCHAR(8) NOT NULL, ref BIGINT NOT NULL, trip BIGINT NOT NULL, "
                        + "PRIMARY KEY (kind, ref))",
                "CREATE INDEX stsv_eco_consign_link_trip ON stsv_eco_consign_link (trip)")));
    }

    // ---- consignments

    private static final String C = "id, owner, owner_name, items, summary, base, mode, min_ratio, fee, dock, terminal, created, ip, status, carrier, "
            + "taken_at, trip, vehicle, paid";

    private static Consignment consign(ResultSet rs) throws SQLException {
        String carrier = rs.getString(15);
        return new Consignment(rs.getLong(1), UUID.fromString(rs.getString(2)), rs.getString(3), rs.getBytes(4), rs.getString(5), rs.getLong(6),
                Consignment.Mode.valueOf(rs.getString(7)), rs.getInt(8), rs.getInt(9), rs.getString(10), rs.getString(11), rs.getLong(12),
                rs.getString(13), Consignment.Status.valueOf(rs.getString(14)), carrier == null ? null : UUID.fromString(carrier), rs.getLong(16),
                rs.getLong(17), rs.getLong(18), rs.getLong(19));
    }

    /** A new consignment (OPEN): stored, its id set on it. */
    public CompletableFuture<Consignment> add(Consignment c) {
        return db.async(x -> {
            c.id = Db.insert(x, "INSERT INTO stsv_eco_consign (owner, owner_name, items, summary, base, mode, min_ratio, fee, dock, terminal, created, "
                            + "ip, status, carrier, taken_at, trip, vehicle, paid) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    c.owner.toString(), cut(c.ownerName, 32), c.items, cut(c.summary, 96), c.base, c.mode.name(), c.minRatio, c.fee, c.dock, c.terminal,
                    c.created, c.ip, c.status.name(), c.carrier == null ? null : c.carrier.toString(), c.takenAt, c.trip, c.vehicle, c.paid);
            return c;
        });
    }

    /**
     * Takes an OPEN consignment for a carrier: true only when it was still OPEN (nobody else took or cancelled it
     * meanwhile, on any server sharing the database).
     */
    public CompletableFuture<Boolean> take(long id, UUID carrier, long at, long vehicle) {
        return db.async(x -> Db.update(x, "UPDATE stsv_eco_consign SET status = 'TAKEN', carrier = ?, taken_at = ?, vehicle = ?, trip = 0 "
                + "WHERE id = ? AND status = 'OPEN'", carrier.toString(), at, vehicle, id) == 1);
    }

    /** Ends an OPEN consignment (its owner cancelled it, nobody took it in time): true only when it was still OPEN. */
    public CompletableFuture<Boolean> close(long id, Consignment.Status to) {
        return db.async(x -> Db.update(x, "UPDATE stsv_eco_consign SET status = ? WHERE id = ? AND status = 'OPEN'", to.name(), id) == 1);
    }

    /** Everything about a consignment that changes (its status, carrier, trip, what it paid). */
    public CompletableFuture<Void> save(Consignment c) {
        return db.execute("UPDATE stsv_eco_consign SET status = ?, carrier = ?, taken_at = ?, trip = ?, vehicle = ?, paid = ? WHERE id = ?",
                c.status.name(), c.carrier == null ? null : c.carrier.toString(), c.takenAt, c.trip, c.vehicle, c.paid, c.id);
    }

    /** The consignments still going (OPEN, TAKEN), oldest first: read at start. */
    public List<Consignment> open() {
        return db.sync(x -> Db.query(x, "SELECT " + C + " FROM stsv_eco_consign WHERE status IN ('OPEN', 'TAKEN') ORDER BY id", ConsignStore::consign));
    }

    public CompletableFuture<Consignment> get(long id) {
        return db.async(x -> {
            List<Consignment> l = Db.query(x, "SELECT " + C + " FROM stsv_eco_consign WHERE id = ?", ConsignStore::consign, id);
            return l.isEmpty() ? null : l.getFirst();
        });
    }

    // ---- server freight

    private static final String F = "id, day, cargo, terminal, dock, fare, straight, status, carrier, taken_at, trip, vehicle, paid";

    private static FreightJob freight(ResultSet rs) throws SQLException {
        String carrier = rs.getString(9);
        return new FreightJob(rs.getLong(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getLong(6), rs.getDouble(7),
                FreightJob.Status.valueOf(rs.getString(8)), carrier == null ? null : UUID.fromString(carrier), rs.getLong(10), rs.getLong(11),
                rs.getLong(12), rs.getLong(13));
    }

    public CompletableFuture<FreightJob> add(FreightJob f) {
        return db.async(x -> {
            f.id = Db.insert(x, "INSERT INTO stsv_eco_freight (day, cargo, terminal, dock, fare, straight, status, carrier, taken_at, trip, vehicle, paid) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", f.day, cut(f.cargo, 32), f.terminal, f.dock, f.fare, f.straight, f.status.name(),
                    f.carrier == null ? null : f.carrier.toString(), f.takenAt, f.trip, f.vehicle, f.paid);
            return f;
        });
    }

    /** Takes an OPEN freight job: true only when it was still OPEN and this player had not taken one on this day yet. */
    public CompletableFuture<Boolean> take(long id, UUID carrier, int day, long at, long vehicle) {
        return db.async(x -> {
            if (!Db.query(x, "SELECT day FROM stsv_eco_freight_take WHERE player = ? AND day = ?", rs -> 1, carrier.toString(), day).isEmpty()) return false;
            if (Db.update(x, "UPDATE stsv_eco_freight SET status = 'TAKEN', carrier = ?, taken_at = ?, vehicle = ?, trip = 0 WHERE id = ? AND status = 'OPEN'",
                    carrier.toString(), at, vehicle, id) != 1) return false;
            Db.update(x, "INSERT INTO stsv_eco_freight_take (player, day) VALUES (?, ?)", carrier.toString(), day);
            return true;
        });
    }

    /** Gives back a day's take (the job could not be loaded after all: nothing was carried). */
    public CompletableFuture<Void> untake(UUID carrier, int day) {
        return db.execute("DELETE FROM stsv_eco_freight_take WHERE player = ? AND day = ?", carrier.toString(), day);
    }

    /** The players who took a freight job on this day. */
    public List<UUID> takers(int day) {
        return db.sync(x -> Db.query(x, "SELECT player FROM stsv_eco_freight_take WHERE day = ?", rs -> UUID.fromString(rs.getString(1)), day));
    }

    public CompletableFuture<Void> save(FreightJob f) {
        return db.execute("UPDATE stsv_eco_freight SET status = ?, carrier = ?, taken_at = ?, trip = ?, vehicle = ?, paid = ? WHERE id = ?",
                f.status.name(), f.carrier == null ? null : f.carrier.toString(), f.takenAt, f.trip, f.vehicle, f.paid, f.id);
    }

    /** The jobs still going (OPEN, TAKEN): read at start. */
    public List<FreightJob> openFreight() {
        return db.sync(x -> Db.query(x, "SELECT " + F + " FROM stsv_eco_freight WHERE status IN ('OPEN', 'TAKEN') ORDER BY id", ConsignStore::freight));
    }

    /** Every job of a day (any status). */
    public List<FreightJob> day(int day) {
        return db.sync(x -> Db.query(x, "SELECT " + F + " FROM stsv_eco_freight WHERE day = ? ORDER BY id", ConsignStore::freight, day));
    }

    // ---- which trip carries what

    public record Link(String kind, long ref, long trip) {}

    /** A consignment or freight job carried by a sealed trip (again: moved to this trip). */
    public CompletableFuture<Void> link(String kind, long ref, long trip) {
        return db.async(x -> {
            if (Db.update(x, "UPDATE stsv_eco_consign_link SET trip = ? WHERE kind = ? AND ref = ?", trip, kind, ref) == 0) {
                Db.update(x, "INSERT INTO stsv_eco_consign_link (kind, ref, trip) VALUES (?, ?, ?)", kind, ref, trip);
            }
            return null;
        });
    }

    /** Everything an old trip carried moves to a new one (a load sealed again with more on it). */
    public CompletableFuture<Void> relink(long from, long to) {
        return db.execute("UPDATE stsv_eco_consign_link SET trip = ? WHERE trip = ?", to, from);
    }

    public CompletableFuture<Void> unlink(String kind, long ref) {
        return db.execute("DELETE FROM stsv_eco_consign_link WHERE kind = ? AND ref = ?", kind, ref);
    }

    /** What a trip carries. */
    public List<Link> links(long trip) {
        return db.sync(x -> Db.query(x, "SELECT kind, ref, trip FROM stsv_eco_consign_link WHERE trip = ?",
                rs -> new Link(rs.getString(1), rs.getLong(2), rs.getLong(3)), trip));
    }

    /** Testing: /관리자 초기화 경제서버. */
    public void reset() {
        db.execute("DELETE FROM stsv_eco_consign");
        db.execute("DELETE FROM stsv_eco_freight");
        db.execute("DELETE FROM stsv_eco_freight_take");
        db.execute("DELETE FROM stsv_eco_consign_link");
    }

    private static String cut(String s, int n) {
        if (s == null) return null;
        return s.length() <= n ? s : s.substring(0, n);
    }
}
