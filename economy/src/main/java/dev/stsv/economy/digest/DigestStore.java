package dev.stsv.economy.digest;

import dev.stsv.core.data.Db;
import dev.stsv.economy.mail.MailStore;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** The waiting notices (table eco_digest): they stay until the player has seen them, across restarts. */
public final class DigestStore {

    /** A player never gets more than this many waiting (the oldest go first): a long absence stays one short block. */
    public static final int KEEP = 200;

    private final Db db;

    public DigestStore(Db db) {
        this.db = db;
    }

    public void init() {
        db.migrate("eco_digest", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS eco_digest (" + MailStore.autoId(db) + ", player CHAR(36) NOT NULL, kind VARCHAR(32) NOT NULL, "
                        + "text TEXT NOT NULL, at BIGINT NOT NULL)",
                "CREATE INDEX eco_digest_player ON eco_digest (player)")));
    }

    public CompletableFuture<Void> add(UUID player, String kind, String text, long now) {
        return db.async(c -> {
            Db.update(c, "INSERT INTO eco_digest (player, kind, text, at) VALUES (?, ?, ?, ?)", player.toString(), kind, text, now);
            List<Long> ids = Db.query(c, "SELECT id FROM eco_digest WHERE player = ? ORDER BY id DESC LIMIT 1 OFFSET " + KEEP,
                    rs -> rs.getLong(1), player.toString());
            if (!ids.isEmpty()) Db.update(c, "DELETE FROM eco_digest WHERE player = ? AND id <= ?", player.toString(), ids.getFirst());
            return null;
        });
    }

    public CompletableFuture<List<Digest.Entry>> list(UUID player) {
        return db.async(c -> Db.query(c, "SELECT id, player, kind, text, at FROM eco_digest WHERE player = ? ORDER BY id",
                rs -> new Digest.Entry(rs.getLong(1), UUID.fromString(rs.getString(2)), rs.getString(3), rs.getString(4), rs.getLong(5)),
                player.toString()));
    }

    /** Clears what was shown (ids up to lastId); anything posted since stays. */
    public CompletableFuture<Void> clear(UUID player, long lastId) {
        return db.execute("DELETE FROM eco_digest WHERE player = ? AND id <= ?", player.toString(), lastId);
    }

    public CompletableFuture<Void> reset() {
        return db.execute("DELETE FROM eco_digest");
    }
}
