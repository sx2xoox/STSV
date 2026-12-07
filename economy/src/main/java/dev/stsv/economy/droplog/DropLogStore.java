package dev.stsv.economy.droplog;

import dev.stsv.core.data.Db;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 떨군 아이템 기록 (stsv_drop_log): items a player threw (Q) or spilled by dying, and where each went after: picked up
 * (by whom), sucked into a hopper, picked up by a mob, or lost (despawned, burned, blown up, fell out of the world).
 */
public final class DropLogStore {

    /** What a line is. */
    public enum Kind {
        /** thrown on the ground (actor = owner) */
        DROP,
        /** spilled on death (actor = owner) */
        DEATH,
        /** a player picked it up (actor = them; may be the owner) */
        PICKUP,
        /** a hopper (or hopper minecart) took it (actor = null) */
        HOPPER,
        /** a mob picked it up (actor = null, note = the mob's type) */
        MOB,
        /** gone: despawned, burned, exploded, out of the world (actor = null, note = why) */
        LOST
    }

    /**
     * One line. actor: who did it (null: no player). owner: whose item it was (who dropped it). item: the stack serialized
     * (kept for a return by hand). name: the item's name as MiniMessage. entity: the item entity on the ground.
     */
    public record Row(long id, long at, Kind kind, UUID actor, String actorName, UUID owner, String ownerName, String world, int x, int y, int z,
                      byte[] item, String name, int amount, String note, UUID entity) {}

    private final Db db;

    public DropLogStore(Db db) {
        this.db = db;
    }

    public void init() {
        boolean mysql = db.dialect() == Db.Dialect.MYSQL;
        String id = mysql ? "id BIGINT PRIMARY KEY AUTO_INCREMENT" : "id INTEGER PRIMARY KEY AUTOINCREMENT";
        String blob = mysql ? "MEDIUMBLOB" : "BLOB";
        db.migrate("drop_log", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS stsv_drop_log (" + id + ", at BIGINT NOT NULL, kind VARCHAR(8) NOT NULL, actor CHAR(36), actor_name VARCHAR(16), "
                        + "owner CHAR(36) NOT NULL, owner_name VARCHAR(16) NOT NULL, world VARCHAR(64) NOT NULL, x INT NOT NULL, y INT NOT NULL, z INT NOT NULL, "
                        + "item " + blob + ", name TEXT NOT NULL, amount INT NOT NULL, note VARCHAR(64), entity CHAR(36))",
                "CREATE INDEX stsv_drop_log_actor ON stsv_drop_log (actor, at)",
                "CREATE INDEX stsv_drop_log_owner ON stsv_drop_log (owner, at)",
                "CREATE INDEX stsv_drop_log_at ON stsv_drop_log (at)")));
    }

    private static final String COLS = "id, at, kind, actor, actor_name, owner, owner_name, world, x, y, z, item, name, amount, note, entity";

    private static UUID uuid(String s) {
        return s == null ? null : UUID.fromString(s);
    }

    private static Row row(java.sql.ResultSet rs) throws SQLException {
        return new Row(rs.getLong(1), rs.getLong(2), Kind.valueOf(rs.getString(3)), uuid(rs.getString(4)), rs.getString(5), uuid(rs.getString(6)),
                rs.getString(7), rs.getString(8), rs.getInt(9), rs.getInt(10), rs.getInt(11), rs.getBytes(12), rs.getString(13), rs.getInt(14),
                rs.getString(15), uuid(rs.getString(16)));
    }

    private static String cut(String s, int n) {
        return s == null ? null : s.length() <= n ? s : s.substring(0, n);
    }

    /** Writes a batch of lines in one transaction (off the main thread). */
    public CompletableFuture<Void> write(List<Row> rows) {
        if (rows.isEmpty()) return CompletableFuture.completedFuture(null);
        return db.async(c -> {
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try (var ps = c.prepareStatement("INSERT INTO stsv_drop_log (at, kind, actor, actor_name, owner, owner_name, world, x, y, z, item, name, amount, "
                    + "note, entity) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                for (Row r : rows) {
                    ps.setLong(1, r.at());
                    ps.setString(2, r.kind().name());
                    ps.setString(3, r.actor() == null ? null : r.actor().toString());
                    ps.setString(4, cut(r.actorName(), 16));
                    ps.setString(5, r.owner().toString());
                    ps.setString(6, r.ownerName() == null ? "?" : cut(r.ownerName(), 16));
                    ps.setString(7, cut(r.world(), 64));
                    ps.setInt(8, r.x());
                    ps.setInt(9, r.y());
                    ps.setInt(10, r.z());
                    ps.setBytes(11, r.item());
                    ps.setString(12, r.name() == null ? "?" : r.name());
                    ps.setInt(13, r.amount());
                    ps.setString(14, cut(r.note(), 64));
                    ps.setString(15, r.entity() == null ? null : r.entity().toString());
                    ps.addBatch();
                }
                ps.executeBatch();
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(auto);
            }
            return null;
        });
    }

    /** Lines about one person (they did it, or it was their item), newest first. */
    public CompletableFuture<List<Row>> of(UUID who, long since, int offset, int limit) {
        String u = who.toString();
        return db.async(c -> Db.query(c, "SELECT " + COLS + " FROM stsv_drop_log WHERE (actor = ? OR owner = ?) AND at >= ? ORDER BY id DESC LIMIT "
                + Math.clamp(limit, 1, 500) + " OFFSET " + Math.max(0, offset), DropLogStore::row, u, u, since));
    }

    /** Lines within r blocks (a box) of a spot, newest first. */
    public CompletableFuture<List<Row>> near(String world, int x, int y, int z, int r, long since, int offset, int limit) {
        return db.async(c -> Db.query(c, "SELECT " + COLS + " FROM stsv_drop_log WHERE at >= ? AND world = ? AND x BETWEEN ? AND ? AND y BETWEEN ? AND ? "
                        + "AND z BETWEEN ? AND ? ORDER BY id DESC LIMIT " + Math.clamp(limit, 1, 500) + " OFFSET " + Math.max(0, offset), DropLogStore::row,
                since, world, x - r, x + r, y - r, y + r, z - r, z + r));
    }

    /** What became of one item entity (its drop, pickups, loss), oldest first. */
    public CompletableFuture<List<Row>> trail(UUID entity) {
        return db.async(c -> Db.query(c, "SELECT " + COLS + " FROM stsv_drop_log WHERE entity = ? ORDER BY id", DropLogStore::row, entity.toString()));
    }

    /** Deletes lines older than before; returns how many. */
    public CompletableFuture<Integer> prune(long before) {
        return db.async(c -> Db.update(c, "DELETE FROM stsv_drop_log WHERE at < ?", before));
    }
}
