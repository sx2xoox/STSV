package dev.stsv.economy.contract;

import dev.stsv.core.data.Db;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The contracts (stsv_eco_contract: the board's, taken ones and the log of how they went). The open ones are read at start.
 * No Bukkit types: unit-tested on SQLite.
 */
public final class ContractStore {

    private final Db db;

    public ContractStore(Db db) {
        this.db = db;
    }

    public void init() {
        String id = db.dialect() == Db.Dialect.MYSQL ? "id BIGINT PRIMARY KEY AUTO_INCREMENT" : "id INTEGER PRIMARY KEY AUTOINCREMENT";
        db.migrate("eco-contracts", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS stsv_eco_contract (" + id + ", day INT NOT NULL, kind VARCHAR(8) NOT NULL, target BIGINT NOT NULL, "
                        + "dock VARCHAR(32) NOT NULL, minutes INT NOT NULL, wanted VARCHAR(256) NOT NULL, status VARCHAR(12) NOT NULL, "
                        + "taker CHAR(36), taker_name VARCHAR(32), taken BIGINT NOT NULL, deadline BIGINT NOT NULL, trip BIGINT NOT NULL, "
                        + "vehicle BIGINT NOT NULL, cond DOUBLE NOT NULL, night INT NOT NULL, driver INT NOT NULL, metal DOUBLE NOT NULL, "
                        + "checkpoints VARCHAR(512) NOT NULL, escorts INT NOT NULL, delta BIGINT NOT NULL, ended BIGINT NOT NULL)",
                "CREATE INDEX stsv_eco_contract_status ON stsv_eco_contract (status)",
                "CREATE INDEX stsv_eco_contract_taker ON stsv_eco_contract (taker, day)")));
    }

    private static final String COLS = "id, day, kind, target, dock, minutes, wanted, status, taker, taker_name, taken, deadline, trip, vehicle, cond, "
            + "night, driver, metal, checkpoints, escorts, delta, ended";

    private static Contract row(ResultSet rs) throws SQLException {
        Contract c = new Contract(rs.getLong(1), rs.getInt(2), rs.getString(3), rs.getLong(4), rs.getString(5), rs.getInt(6),
                Contract.wanted(rs.getString(7)), Contract.Status.valueOf(rs.getString(8)));
        String t = rs.getString(9);
        c.taker = t == null ? null : UUID.fromString(t);
        c.takerName = rs.getString(10);
        c.takenAt = rs.getLong(11);
        c.deadline = rs.getLong(12);
        c.trip = rs.getLong(13);
        c.vehicle = rs.getLong(14);
        c.condition = rs.getDouble(15);
        c.night = rs.getInt(16) != 0;
        c.driver = rs.getInt(17) != 0;
        c.metal = rs.getDouble(18);
        c.checkpoints = rs.getString(19);
        c.escorts = rs.getInt(20);
        c.delta = rs.getLong(21);
        c.ended = rs.getLong(22);
        return c;
    }

    /** A new contract on the board: stored, its id set. */
    public CompletableFuture<Contract> add(Contract c) {
        return db.async(con -> {
            c.id = Db.insert(con, "INSERT INTO stsv_eco_contract (day, kind, target, dock, minutes, wanted, status, taker, taker_name, taken, "
                            + "deadline, trip, vehicle, cond, night, driver, metal, checkpoints, escorts, delta, ended) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", c.day, c.kind, c.target, c.dock, c.minutes,
                    c.wantedCodes(), c.status.name(), c.taker == null ? null : c.taker.toString(), c.takerName, c.takenAt, c.deadline, c.trip, c.vehicle,
                    c.condition, c.night ? 1 : 0, c.driver ? 1 : 0, c.metal, c.checkpoints == null ? "" : c.checkpoints, c.escorts, c.delta, c.ended);
            return c;
        });
    }

    /** Everything about a contract that changes. */
    public CompletableFuture<Void> save(Contract c) {
        return db.execute("UPDATE stsv_eco_contract SET status = ?, taker = ?, taker_name = ?, taken = ?, deadline = ?, trip = ?, vehicle = ?, "
                        + "cond = ?, night = ?, driver = ?, metal = ?, checkpoints = ?, escorts = ?, delta = ?, ended = ? WHERE id = ?", c.status.name(),
                c.taker == null ? null : c.taker.toString(), c.takerName, c.takenAt, c.deadline, c.trip, c.vehicle, c.condition, c.night ? 1 : 0,
                c.driver ? 1 : 0, c.metal, c.checkpoints == null ? "" : c.checkpoints, c.escorts, c.delta, c.ended, c.id);
    }

    /** The contracts not over (OPEN, TAKEN, RUNNING), oldest first: read at start. */
    public List<Contract> open() {
        return db.sync(c -> Db.query(c, "SELECT " + COLS + " FROM stsv_eco_contract WHERE status IN ('OPEN', 'TAKEN', 'RUNNING') ORDER BY id",
                ContractStore::row));
    }

    /** How many contracts a player took on a day (whatever became of them). */
    public int taken(UUID taker, int day) {
        return db.sync(c -> Db.query(c, "SELECT COUNT(*) FROM stsv_eco_contract WHERE taker = ? AND day = ? AND taken > 0", rs -> rs.getInt(1),
                taker.toString(), day)).getFirst();
    }

    /** Whether the board of a day was drawn already. */
    public boolean drawn(int day) {
        return db.sync(c -> Db.query(c, "SELECT COUNT(*) FROM stsv_eco_contract WHERE day = ?", rs -> rs.getInt(1), day)).getFirst() > 0;
    }

    /** One player's latest contracts (newest first). */
    public CompletableFuture<List<Contract>> latest(UUID taker, int limit) {
        return db.async(c -> Db.query(c, "SELECT " + COLS + " FROM stsv_eco_contract WHERE taker = ? ORDER BY id DESC LIMIT " + Math.max(1, limit),
                ContractStore::row, taker.toString()));
    }

    /** Testing: /관리자 초기화 경제서버. */
    public void reset() {
        db.execute("DELETE FROM stsv_eco_contract");
    }
}
