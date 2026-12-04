package dev.stsv.core.fun;

import dev.stsv.core.data.Db;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 무한 포화 turned off (/포화 끄기): one row a player who owns it but does not want it now. No row: on. No Bukkit types
 * (unit-tested on SQLite).
 */
public final class SaturationStore {

    private static final List<List<String>> SCHEMA = List.of(List.of(
            "CREATE TABLE IF NOT EXISTS stsv_saturation_off (player CHAR(36) NOT NULL PRIMARY KEY, since BIGINT NOT NULL)"));

    private final Db db;

    public SaturationStore(Db db) {
        this.db = db;
    }

    public void init() {
        db.migrate("saturation", SCHEMA);
    }

    /** Whether the player turned it off. */
    public CompletableFuture<Boolean> off(UUID player) {
        return db.async(c -> !Db.query(c, "SELECT 1 FROM stsv_saturation_off WHERE player = ?", rs -> 1, player.toString()).isEmpty());
    }

    /** Turns it on (true) or off (false) for the player. */
    public CompletableFuture<Void> set(UUID player, boolean on, long now) {
        return db.async(c -> {
            Db.update(c, "DELETE FROM stsv_saturation_off WHERE player = ?", player.toString());
            if (!on) Db.update(c, "INSERT INTO stsv_saturation_off (player, since) VALUES (?, ?)", player.toString(), now);
            return null;
        });
    }
}
