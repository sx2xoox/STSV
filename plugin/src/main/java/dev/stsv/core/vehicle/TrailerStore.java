package dev.stsv.core.vehicle;

import dev.stsv.core.data.Db;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Which trailer a 5th-generation semi truck has on ({@link SemiSpec}): one row per vehicle in its own table
 * ({@code stsv_vehicle_trailer}, beside {@link VehicleStore}'s row), the trailer kind's id. A vehicle without a row has
 * its item's default kind. Kept when it is picked up into an item (the item keeps its number) and placed again. No Bukkit
 * types: unit-tested on SQLite.
 */
public final class TrailerStore {

    private final Db db;

    public TrailerStore(Db db) {
        this.db = db;
    }

    public void init() {
        db.migrate("vehicle_trailers", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS stsv_vehicle_trailer (id BIGINT PRIMARY KEY, kind VARCHAR(32) NOT NULL, updated BIGINT NOT NULL)")));
    }

    /** Every vehicle's trailer kind (loaded at start). */
    public Map<Long, String> all() {
        return db.sync(c -> {
            Map<Long, String> out = new HashMap<>();
            for (Object[] r : Db.query(c, "SELECT id, kind FROM stsv_vehicle_trailer", rs -> new Object[]{rs.getLong(1), rs.getString(2)}))
                out.put((Long) r[0], (String) r[1]);
            return out;
        });
    }

    public CompletableFuture<Void> save(long id, String kind, long now) {
        return db.execute(db.upsert("stsv_vehicle_trailer", List.of("id"), List.of("kind", "updated")), id, kind, now);
    }

    public CompletableFuture<Void> delete(long id) {
        return db.execute("DELETE FROM stsv_vehicle_trailer WHERE id = ?", id);
    }
}
