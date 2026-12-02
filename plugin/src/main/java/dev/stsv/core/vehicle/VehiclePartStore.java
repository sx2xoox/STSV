package dev.stsv.core.vehicle;

import dev.stsv.core.data.Db;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 부품: what is installed in each vehicle (the 굴착 차량's 선별기, 압축기, 용광로: vehicle_tools.yml {@code modules}), in
 * its own table ({@code stsv_vehicle_part}, one row per vehicle and 부품). A row = installed; {@code active} = switched
 * on; {@code lvl} = its upgrade level (1 for now: levels come later); {@code settings} = what it was told (the 선별기's
 * list, kinds separated by commas). Kept across restarts and while the vehicle is an item, until the 부품 is taken out.
 * No Bukkit types: unit-tested on SQLite.
 */
public final class VehiclePartStore {

    /** One installed 부품. */
    public record Part(String id, int level, boolean active, String settings) {
        public Part withActive(boolean on) {
            return new Part(id, level, on, settings);
        }

        public Part withSettings(String s) {
            return new Part(id, level, active, s);
        }
    }

    private final Db db;

    public VehiclePartStore(Db db) {
        this.db = db;
    }

    public void init() {
        db.migrate("vehicle_parts", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS stsv_vehicle_part (vehicle BIGINT NOT NULL, part VARCHAR(32) NOT NULL, lvl INT NOT NULL, "
                        + "active INT NOT NULL, settings TEXT, updated BIGINT NOT NULL, PRIMARY KEY (vehicle, part))")));
        db.migrate("vehicle_station", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS stsv_vehicle_station (id VARCHAR(32) PRIMARY KEY, world CHAR(36) NOT NULL, world_name VARCHAR(64) NOT NULL, "
                        + "x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw DOUBLE NOT NULL)")));
    }

    /** The 광산 화물역: where a 굴착 차량 sent to the build world arrives (set by an admin), or null. */
    public VehicleStore.Pos station(String id) {
        return db.sync(c -> {
            for (VehicleStore.Pos p : Db.query(c, "SELECT world, world_name, x, y, z, yaw FROM stsv_vehicle_station WHERE id = ?",
                    rs -> new VehicleStore.Pos(java.util.UUID.fromString(rs.getString(1)), rs.getString(2), rs.getDouble(3), rs.getDouble(4),
                            rs.getDouble(5), (float) rs.getDouble(6)), id)) return p;
            return null;
        });
    }

    /** Sets a station (null: none). */
    public CompletableFuture<Void> station(String id, VehicleStore.Pos pos) {
        if (pos == null) return db.execute("DELETE FROM stsv_vehicle_station WHERE id = ?", id);
        return db.execute(db.upsert("stsv_vehicle_station", List.of("id"), List.of("world", "world_name", "x", "y", "z", "yaw")),
                id, pos.world().toString(), pos.worldName(), pos.x(), pos.y(), pos.z(), (double) pos.yaw());
    }

    /** Every vehicle's 부품 (loaded at start): vehicle id -> 부품 id -> the 부품. */
    public Map<Long, Map<String, Part>> all() {
        return db.sync(c -> {
            Map<Long, Map<String, Part>> out = new HashMap<>();
            for (Object[] r : Db.query(c, "SELECT vehicle, part, lvl, active, settings FROM stsv_vehicle_part",
                    rs -> new Object[]{rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getString(5)})) {
                out.computeIfAbsent((Long) r[0], k -> new java.util.LinkedHashMap<>())
                        .put((String) r[1], new Part((String) r[1], (Integer) r[2], (Integer) r[3] != 0, r[4] == null ? "" : (String) r[4]));
            }
            return out;
        });
    }

    public CompletableFuture<Void> save(long vehicle, Part p, long now) {
        return db.execute(db.upsert("stsv_vehicle_part", List.of("vehicle", "part"), List.of("lvl", "active", "settings", "updated")),
                vehicle, p.id(), p.level(), p.active() ? 1 : 0, p.settings(), now);
    }

    public CompletableFuture<Void> delete(long vehicle, String part) {
        return db.execute("DELETE FROM stsv_vehicle_part WHERE vehicle = ? AND part = ?", vehicle, part);
    }
}
