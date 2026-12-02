package dev.stsv.economy.contract;

import dev.stsv.core.data.Db;
import dev.stsv.economy.util.Kv;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The contracts (stsv_eco_contract: the board's, taken ones and the log of how they went). The ones not over are read at
 * start. No Bukkit types: unit-tested on SQLite.
 */
public final class ContractStore {

    /** kv: set once the contracts of before the rework (2026-12: one amount, no cargo numbers) were cleared away. */
    public static final String REWORK = "contract.rework-2026-12";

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
                "CREATE INDEX stsv_eco_contract_taker ON stsv_eco_contract (taker, day)"),
                // 2: the rework (one amount: a rate of the shop base price, or a server run's fare). The columns of the old
                //    design (target, cond, night, driver, checkpoints, escorts) stay for its rows and are written as nothing;
                //    delta now holds what the delivery paid
                List.of("ALTER TABLE stsv_eco_contract ADD COLUMN type VARCHAR(8) NOT NULL DEFAULT 'GOODS'",
                        "ALTER TABLE stsv_eco_contract ADD COLUMN rate DOUBLE NOT NULL DEFAULT 0",
                        "ALTER TABLE stsv_eco_contract ADD COLUMN fare BIGINT NOT NULL DEFAULT 0",
                        "ALTER TABLE stsv_eco_contract ADD COLUMN amount BIGINT NOT NULL DEFAULT 0",
                        "ALTER TABLE stsv_eco_contract ADD COLUMN bonus DOUBLE NOT NULL DEFAULT 0",
                        "ALTER TABLE stsv_eco_contract ADD COLUMN loaded INT NOT NULL DEFAULT 0",
                        "ALTER TABLE stsv_eco_contract ADD COLUMN truck VARCHAR(64) NOT NULL DEFAULT ''")));
    }

    private static final String COLS = "id, day, kind, type, dock, minutes, rate, fare, wanted, metal, status, taker, taker_name, taken, deadline, "
            + "trip, vehicle, truck, amount, bonus, loaded, delta, ended";

    private static Contract row(ResultSet rs) throws SQLException {
        Contract c = new Contract(rs.getLong(1), rs.getInt(2), rs.getString(3), Contract.Type.valueOf(rs.getString(4)), rs.getString(5),
                rs.getInt(6), rs.getDouble(7), rs.getLong(8), Contract.wanted(rs.getString(9)), rs.getDouble(10),
                Contract.Status.valueOf(rs.getString(11)));
        String t = rs.getString(12);
        c.taker = t == null ? null : UUID.fromString(t);
        c.takerName = rs.getString(13);
        c.takenAt = rs.getLong(14);
        c.deadline = rs.getLong(15);
        c.trip = rs.getLong(16);
        c.vehicle = rs.getLong(17);
        c.truck = rs.getString(18) == null ? "" : rs.getString(18);
        c.amount = rs.getLong(19);
        c.bonus = rs.getDouble(20);
        c.loaded = rs.getInt(21) != 0;
        c.paid = rs.getLong(22);
        c.ended = rs.getLong(23);
        return c;
    }

    /** A new contract on the board: stored, its id set. */
    public CompletableFuture<Contract> add(Contract c) {
        return db.async(con -> {
            c.id = Db.insert(con, "INSERT INTO stsv_eco_contract (day, kind, type, dock, minutes, rate, fare, wanted, metal, status, taker, taker_name, "
                            + "taken, deadline, trip, vehicle, truck, amount, bonus, loaded, delta, ended, target, cond, night, driver, checkpoints, escorts) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 1, 0, 0, '', 0)", c.day, c.kind, c.type.name(), c.dock,
                    c.minutes, c.rate, c.fare, c.wantedCodes(), c.metal, c.status.name(), c.taker == null ? null : c.taker.toString(), c.takerName,
                    c.takenAt, c.deadline, c.trip, c.vehicle, c.truck == null ? "" : c.truck, c.amount, c.bonus, c.loaded ? 1 : 0, c.paid, c.ended);
            return c;
        });
    }

    /** Everything about a contract that changes. */
    public CompletableFuture<Void> save(Contract c) {
        return db.execute("UPDATE stsv_eco_contract SET status = ?, taker = ?, taker_name = ?, taken = ?, deadline = ?, trip = ?, vehicle = ?, "
                        + "truck = ?, amount = ?, bonus = ?, loaded = ?, delta = ?, ended = ? WHERE id = ?", c.status.name(),
                c.taker == null ? null : c.taker.toString(), c.takerName, c.takenAt, c.deadline, c.trip, c.vehicle, c.truck == null ? "" : c.truck,
                c.amount, c.bonus, c.loaded ? 1 : 0, c.paid, c.ended, c.id);
    }

    /** The contracts not over (OPEN, TAKEN, RUNNING), oldest first: read at start. */
    public List<Contract> open() {
        return db.sync(c -> Db.query(c, "SELECT " + COLS + " FROM stsv_eco_contract WHERE status IN ('OPEN', 'TAKEN', 'RUNNING') ORDER BY id",
                ContractStore::row));
    }

    /**
     * The rework's clean-up, once (the kv flag {@link #REWORK}): the contracts of the old design that are not over go. Open
     * ones are deleted; taken ones are cancelled; ones on their way are cancelled too, which lets go of their trip (it sells
     * as a plain 하역 trip). Returns the taken ones' and the running ones' takers to tell ({taker, "TAKEN" | "RUNNING"}), empty
     * when it was done before.
     */
    public List<Object[]> retireOld(Kv kv, long at) {
        if (kv.has(REWORK)) return List.of();
        List<Object[]> told = new ArrayList<>();
        db.sync(c -> {
            for (Object[] r : Db.query(c, "SELECT taker, status FROM stsv_eco_contract WHERE status IN ('TAKEN', 'RUNNING')",
                    rs -> new Object[]{rs.getString(1), rs.getString(2)})) {
                if (r[0] != null) told.add(new Object[]{UUID.fromString((String) r[0]), r[1]});
            }
            Db.update(c, "DELETE FROM stsv_eco_contract WHERE status = 'OPEN'");
            Db.update(c, "UPDATE stsv_eco_contract SET status = 'CANCELLED', ended = ? WHERE status IN ('TAKEN', 'RUNNING')", at);
            return null;
        });
        kv.set(REWORK, at);
        return told;
    }

    /** Testing: /관리자 초기화 경제서버. */
    public void reset() {
        db.execute("DELETE FROM stsv_eco_contract");
    }
}
