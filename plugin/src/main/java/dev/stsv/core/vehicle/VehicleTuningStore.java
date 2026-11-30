package dev.stsv.core.vehicle;

import dev.stsv.core.data.Db;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * What each vehicle was given in the tuning shop ({@link VehicleTuning.Custom}), by the vehicle's number: one row a
 * tuned vehicle, the look as one line ({@link VehicleTuning.Custom#encode}). A table of its own beside
 * stsv_vehicle: a vehicle that is deleted leaves a row nobody reads.
 */
public final class VehicleTuningStore {

    private final Db db;

    public VehicleTuningStore(Db db) {
        this.db = db;
    }

    public void init() {
        db.migrate("vehicle_tuning", java.util.List.of(java.util.List.of(
                "CREATE TABLE IF NOT EXISTS stsv_vehicle_tuning (vehicle BIGINT PRIMARY KEY, custom VARCHAR(512) NOT NULL, updated BIGINT NOT NULL)"),
                // every option paid for, not only the one worn (VehicleTuning.Owned): rows from before get theirs when read
                java.util.List.of("ALTER TABLE stsv_vehicle_tuning ADD COLUMN bought VARCHAR(2048) NOT NULL DEFAULT ''")));
    }

    /** A tuned vehicle: the look it wears, and every option it was paid for (the worn ones included). */
    public record Row(VehicleTuning.Custom look, VehicleTuning.Owned owned) {}

    /** Every tuned vehicle (when the server starts: few rows, short lines). */
    public Map<Long, Row> load() {
        return db.sync(c -> {
            Map<Long, Row> out = new HashMap<>();
            for (Object[] row : Db.query(c, "SELECT vehicle, custom, bought FROM stsv_vehicle_tuning",
                    rs -> new Object[]{rs.getLong(1), rs.getString(2), rs.getString(3)})) {
                VehicleTuning.Custom custom = VehicleTuning.Custom.decode((String) row[1]);
                // a row from before the sets: its one paid option a kind is what it owns
                VehicleTuning.Owned owned = VehicleTuning.Owned.of(custom, (String) row[2]);
                if (!custom.chosen().isEmpty() || !owned.empty()) out.put((Long) row[0], new Row(custom, owned));
            }
            return out;
        });
    }

    /** Writes a vehicle's look and what it owns (neither: its row goes). */
    public CompletableFuture<Void> save(long vehicle, VehicleTuning.Custom custom, VehicleTuning.Owned owned, long now) {
        String line = custom.encode(), bought = owned.encode();
        return db.async(c -> {
            if (line.isEmpty() && bought.isEmpty()) {
                Db.update(c, "DELETE FROM stsv_vehicle_tuning WHERE vehicle = ?", vehicle);
            } else if (Db.update(c, "UPDATE stsv_vehicle_tuning SET custom = ?, bought = ?, updated = ? WHERE vehicle = ?", line, bought, now, vehicle) == 0) {
                Db.update(c, "INSERT INTO stsv_vehicle_tuning (vehicle, custom, bought, updated) VALUES (?, ?, ?, ?)", vehicle, line, bought, now);
            }
            return null;
        });
    }
}
