package dev.stsv.economy.factory;

import dev.stsv.core.data.Db;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** The companies (stsv_company): one row each, written whole whenever it changes. */
public final class CompanyStore {

    private final Db db;

    public CompanyStore(Db db) {
        this.db = db;
    }

    public void init() {
        db.migrate("company", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS stsv_company (owner CHAR(36) PRIMARY KEY, name VARCHAR(32) NOT NULL, job VARCHAR(16) NOT NULL, "
                        + "color VARCHAR(16) NOT NULL, stage INT NOT NULL, site VARCHAR(128), created BIGINT NOT NULL, built BIGINT NOT NULL, "
                        + "vault BIGINT NOT NULL, paused INT NOT NULL, work TEXT NOT NULL)")));
    }

    /** Every company (startup: blocking). */
    public List<Company> loadAll() {
        return db.sync(c -> Db.query(c, "SELECT owner, name, job, color, stage, site, created, built, vault, paused, work FROM stsv_company", rs -> {
            Company co = new Company(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(7));
            co.stage = rs.getInt(5);
            co.site = Company.parseSite(rs.getString(6));
            co.built = rs.getLong(8);
            co.vault = rs.getLong(9);
            co.paused = rs.getInt(10) != 0;
            co.work = FactoryWork.decode(rs.getString(11));
            return co;
        }));
    }

    /** One row as it is now (main thread: the values are read here, written off it). */
    public CompletableFuture<Void> save(Company co) {
        Object[] args = {co.owner.toString(), co.name, co.job, co.color, co.stage, Company.siteText(co.site), co.created, co.built, co.vault,
                co.paused ? 1 : 0, co.work.encode()};
        String sql = db.upsert("stsv_company", List.of("owner"), List.of("name", "job", "color", "stage", "site", "created", "built", "vault", "paused", "work"));
        return db.execute(sql, args);
    }

    public CompletableFuture<Void> delete(UUID owner) {
        return db.execute("DELETE FROM stsv_company WHERE owner = ?", owner.toString());
    }

    static List<String> columns() {
        return new ArrayList<>(List.of("owner", "name", "job", "color", "stage", "site", "created", "built", "vault", "paused", "work"));
    }
}
