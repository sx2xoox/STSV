package dev.stsv.economy.assets;

import dev.stsv.core.data.Db;
import dev.stsv.economy.mail.MailStore;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 관리자 자산's tables: who placed which container (eco_asset_placed), the last snapshot of each tracked container
 * (eco_asset_container) and the daily per-player per-category totals (eco_asset_daily). Writes are queued and sent to the
 * database thread in one transaction every few seconds ({@link #flush}), never one statement per event.
 */
public final class AssetStore {

    public record Placed(String world, int x, int y, int z, UUID player, long at) {}

    /** A container row. items = ItemStack.serializeItemsAsBytes of what it held (null when read without them). */
    public record Snap(String world, int x, int y, int z, UUID owner, String kind, boolean wild, byte[] items, int count, long value,
                       int unpriced, long hash, long seen, long changed) {}

    private final Db db;
    private final ConcurrentLinkedQueue<Op> queue = new ConcurrentLinkedQueue<>();

    private sealed interface Op permits PutPlaced, DelPlaced, PutSnap, Seen, DelSnap {}

    private record PutPlaced(Placed p) implements Op {}

    private record DelPlaced(String world, int x, int y, int z) implements Op {}

    private record PutSnap(Snap s) implements Op {}

    private record Seen(String world, int x, int y, int z, long seen) implements Op {}

    private record DelSnap(String world, int x, int y, int z) implements Op {}

    public AssetStore(Db db) {
        this.db = db;
    }

    public void init() {
        String blob = MailStore.blob(db);
        db.migrate("eco_asset", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS eco_asset_placed (world VARCHAR(64) NOT NULL, x INT NOT NULL, y INT NOT NULL, z INT NOT NULL, "
                        + "player CHAR(36) NOT NULL, at BIGINT NOT NULL, PRIMARY KEY (world, x, y, z))",
                "CREATE TABLE IF NOT EXISTS eco_asset_container (world VARCHAR(64) NOT NULL, x INT NOT NULL, y INT NOT NULL, z INT NOT NULL, "
                        + "owner CHAR(36) NOT NULL, kind VARCHAR(48) NOT NULL, wild INT NOT NULL, items " + blob + ", count INT NOT NULL, "
                        + "value BIGINT NOT NULL, unpriced INT NOT NULL, hash BIGINT NOT NULL, seen BIGINT NOT NULL, changed BIGINT NOT NULL, "
                        + "PRIMARY KEY (world, x, y, z))",
                "CREATE INDEX eco_asset_container_owner ON eco_asset_container (owner)",
                "CREATE TABLE IF NOT EXISTS eco_asset_daily (day INT NOT NULL, player CHAR(36) NOT NULL, category VARCHAR(16) NOT NULL, "
                        + "value BIGINT NOT NULL, count INT NOT NULL, PRIMARY KEY (day, player, category))",
                "CREATE INDEX eco_asset_daily_player ON eco_asset_daily (player, day)")));
    }

    // ------------------------------------------------------------------------------------------
    // Loading (start)
    // ------------------------------------------------------------------------------------------

    public List<Placed> loadPlaced() {
        return db.sync(c -> Db.query(c, "SELECT world, x, y, z, player, at FROM eco_asset_placed",
                rs -> new Placed(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), UUID.fromString(rs.getString(5)), rs.getLong(6))));
    }

    /** Every container row without its items (the index of what is tracked). */
    public List<Snap> loadIndex() {
        return db.sync(c -> Db.query(c, "SELECT world, x, y, z, owner, kind, wild, count, value, unpriced, hash, seen, changed FROM eco_asset_container",
                rs -> new Snap(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), UUID.fromString(rs.getString(5)), rs.getString(6),
                        rs.getInt(7) != 0, null, rs.getInt(8), rs.getLong(9), rs.getInt(10), rs.getLong(11), rs.getLong(12), rs.getLong(13))));
    }

    // ------------------------------------------------------------------------------------------
    // Queued writes
    // ------------------------------------------------------------------------------------------

    public void placed(Placed p) {
        queue.add(new PutPlaced(p));
    }

    public void unplaced(String world, int x, int y, int z) {
        queue.add(new DelPlaced(world, x, y, z));
    }

    public void snap(Snap s) {
        queue.add(new PutSnap(s));
    }

    public void seen(String world, int x, int y, int z, long at) {
        queue.add(new Seen(world, x, y, z, at));
    }

    public void unsnap(String world, int x, int y, int z) {
        queue.add(new DelSnap(world, x, y, z));
    }

    public int queued() {
        return queue.size();
    }

    /** Sends what is queued in one transaction on the database thread; how many writes. */
    public CompletableFuture<Integer> flush() {
        List<Op> ops = new ArrayList<>();
        for (Op o; (o = queue.poll()) != null; ) ops.add(o);
        if (ops.isEmpty()) return CompletableFuture.completedFuture(0);
        String putPlaced = db.upsert("eco_asset_placed", List.of("world", "x", "y", "z"), List.of("player", "at"));
        String putSnap = db.upsert("eco_asset_container", List.of("world", "x", "y", "z"),
                List.of("owner", "kind", "wild", "items", "count", "value", "unpriced", "hash", "seen", "changed"));
        return db.async(c -> {
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                for (Op o : ops) apply(c, o, putPlaced, putSnap);
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(auto);
            }
            return ops.size();
        });
    }

    private static void apply(Connection c, Op o, String putPlaced, String putSnap) throws SQLException {
        switch (o) {
            case PutPlaced(Placed p) -> Db.update(c, putPlaced, p.world(), p.x(), p.y(), p.z(), p.player().toString(), p.at());
            case DelPlaced(String w, int x, int y, int z) -> Db.update(c, "DELETE FROM eco_asset_placed WHERE world = ? AND x = ? AND y = ? AND z = ?", w, x, y, z);
            case PutSnap(Snap s) -> Db.update(c, putSnap, s.world(), s.x(), s.y(), s.z(), s.owner().toString(), s.kind(), s.wild() ? 1 : 0,
                    s.items(), s.count(), s.value(), s.unpriced(), s.hash(), s.seen(), s.changed());
            case Seen(String w, int x, int y, int z, long at) -> Db.update(c, "UPDATE eco_asset_container SET seen = ? WHERE world = ? AND x = ? AND y = ? AND z = ?", at, w, x, y, z);
            case DelSnap(String w, int x, int y, int z) -> Db.update(c, "DELETE FROM eco_asset_container WHERE world = ? AND x = ? AND y = ? AND z = ?", w, x, y, z);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Reads (the database thread)
    // ------------------------------------------------------------------------------------------

    /** A player's containers with their items (after the queued writes: the database thread runs in order). */
    public static List<Snap> containers(Connection c, UUID owner) throws SQLException {
        return Db.query(c, "SELECT world, x, y, z, owner, kind, wild, items, count, value, unpriced, hash, seen, changed FROM eco_asset_container "
                        + "WHERE owner = ? ORDER BY value DESC",
                rs -> new Snap(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), UUID.fromString(rs.getString(5)), rs.getString(6),
                        rs.getInt(7) != 0, rs.getBytes(8), rs.getInt(9), rs.getLong(10), rs.getInt(11), rs.getLong(12), rs.getLong(13), rs.getLong(14)),
                owner.toString());
    }

    public CompletableFuture<Void> saveDaily(int day, List<Jumps.Row> rows, List<Integer> counts) {
        String up = db.upsert("eco_asset_daily", List.of("day", "player", "category"), List.of("value", "count"));
        return db.async(c -> {
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                for (int i = 0; i < rows.size(); i++) {
                    Jumps.Row r = rows.get(i);
                    Db.update(c, up, day, r.player().toString(), r.category(), r.value(), counts.get(i));
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(auto);
            }
            return null;
        });
    }

    public CompletableFuture<List<Jumps.Row>> daily(int fromDay) {
        return db.async(c -> Db.query(c, "SELECT day, player, category, value FROM eco_asset_daily WHERE day >= ?",
                rs -> new Jumps.Row(rs.getInt(1), UUID.fromString(rs.getString(2)), rs.getString(3), rs.getLong(4)), fromDay));
    }

    public CompletableFuture<Integer> lastDay() {
        return db.async(c -> Db.query(c, "SELECT MAX(day) FROM eco_asset_daily", rs -> rs.getInt(1)).getFirst());
    }

    public Db db() {
        return db;
    }
}
