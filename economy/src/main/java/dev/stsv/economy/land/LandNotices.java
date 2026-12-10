package dev.stsv.economy.land;

import dev.stsv.core.data.Db;
import dev.stsv.economy.mail.MailStore;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Chunks released for unpaid tax while a person of that land was offline (table eco_land_notice, one row per person):
 * shown on their next join with the coordinates and an outline, then cleared. empty: the land was left empty (nobody
 * of it came for the absent days), so only the 금고 paid.
 */
public final class LandNotices {

    /** One release: the chunks (one world), the land's size after it, and whether the land was left empty. */
    public record Notice(long id, List<ChunkPos> chunks, int size, long at, boolean empty) {}

    private final Db db;

    public LandNotices(Db db) {
        this.db = db;
    }

    public void init() {
        db.migrate("eco_land_notice", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS eco_land_notice (" + MailStore.autoId(db) + ", player CHAR(36) NOT NULL, chunks TEXT NOT NULL, "
                        + "size INT NOT NULL, at BIGINT NOT NULL)",
                "CREATE INDEX eco_land_notice_player ON eco_land_notice (player)"),
                List.of("ALTER TABLE eco_land_notice ADD COLUMN empty_land INT NOT NULL DEFAULT 0")));
    }

    public CompletableFuture<Void> add(UUID player, List<ChunkPos> chunks, int size, long now, boolean empty) {
        return db.execute("INSERT INTO eco_land_notice (player, chunks, size, at, empty_land) VALUES (?, ?, ?, ?, ?)", player.toString(),
                encode(chunks), size, now, empty ? 1 : 0);
    }

    public CompletableFuture<List<Notice>> list(UUID player) {
        return db.async(c -> Db.query(c, "SELECT id, chunks, size, at, empty_land FROM eco_land_notice WHERE player = ? ORDER BY id",
                rs -> new Notice(rs.getLong(1), decode(rs.getString(2)), rs.getInt(3), rs.getLong(4), rs.getInt(5) != 0), player.toString()));
    }

    public CompletableFuture<Void> clear(UUID player, long lastId) {
        return db.execute("DELETE FROM eco_land_notice WHERE player = ? AND id <= ?", player.toString(), lastId);
    }

    public CompletableFuture<Void> reset() {
        return db.execute("DELETE FROM eco_land_notice");
    }

    // ------------------------------------------------------------------------------------------

    /** "x,z,world;x,z,world" (chunk coordinates; the world last, so its name may hold anything but ';'). */
    public static String encode(List<ChunkPos> chunks) {
        List<String> parts = new ArrayList<>();
        for (ChunkPos c : chunks) parts.add(c.x() + "," + c.z() + "," + c.world());
        return String.join(";", parts);
    }

    public static List<ChunkPos> decode(String s) {
        List<ChunkPos> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String part : s.split(";")) {
            String[] xzw = part.split(",", 3);
            if (xzw.length != 3 || xzw[2].isEmpty()) continue;
            try {
                out.add(new ChunkPos(xzw[2], Integer.parseInt(xzw[0].trim()), Integer.parseInt(xzw[1].trim())));
            } catch (NumberFormatException ignored) {
                // a damaged entry: skip that chunk
            }
        }
        return out;
    }

    /** The block coordinates players see (F3) of each chunk's middle: "(120, -40), (136, -40)", at most max, then "+n". */
    public static String places(List<ChunkPos> chunks, int max) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < Math.min(max, chunks.size()); i++) {
            ChunkPos c = chunks.get(i);
            parts.add("(" + (c.minX() + 8) + ", " + (c.minZ() + 8) + ")");
        }
        String s = String.join(", ", parts);
        return chunks.size() > max ? s + " +" + (chunks.size() - max) : s;
    }
}
