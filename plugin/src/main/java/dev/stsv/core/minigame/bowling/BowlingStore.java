package dev.stsv.core.minigame.bowling;

import dev.stsv.core.data.Db;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 볼링 records: per player the best score (and how that game was played), the games and the pins of all of them (for
 * the average), strikes, spares and perfect games. Kept in memory (a row a player, read once at start), every write
 * goes to the database thread. No Bukkit types.
 *
 * <p>Only a game bowled to the end of its ten frames counts. Bowling is a score game, so a game alone or with the bot
 * counts as much as one with people; the best score remembers which it was.</p>
 */
public final class BowlingStore {

    private static final List<List<String>> SCHEMA = List.of(List.of(
            "CREATE TABLE IF NOT EXISTS stsv_bowling_records (player CHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(32) NOT NULL, "
                    + "games INT NOT NULL, pins BIGINT NOT NULL, best INT NOT NULL, best_with INT NOT NULL, best_at BIGINT NOT NULL, "
                    + "strikes INT NOT NULL, spares INT NOT NULL, perfects INT NOT NULL, updated BIGINT NOT NULL)"));

    /** Who a game was bowled with. */
    public enum With {
        PEOPLE, BOT, ALONE;

        static With of(int i) {
            return i >= 0 && i < values().length ? values()[i] : PEOPLE;
        }
    }

    public record Row(UUID player, String name, int games, long pins, int best, With bestWith, long bestAt, int strikes, int spares, int perfects,
                      long updated) {
        /** The average score, rounded. */
        public int average() {
            return games == 0 ? 0 : (int) Math.round(pins / (double) games);
        }
    }

    private final Db db;
    private final Map<UUID, Row> rows = new HashMap<>();

    public BowlingStore(Db db) {
        this.db = db;
    }

    public void init() {
        db.migrate("bowling", SCHEMA);
        List<Row> all = db.sync(c -> Db.query(c,
                "SELECT player, name, games, pins, best, best_with, best_at, strikes, spares, perfects, updated FROM stsv_bowling_records",
                rs -> new Row(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getInt(3), rs.getLong(4), rs.getInt(5), With.of(rs.getInt(6)),
                        rs.getLong(7), rs.getInt(8), rs.getInt(9), rs.getInt(10), rs.getLong(11))));
        rows.clear();
        for (Row r : all) rows.put(r.player(), r);
    }

    /** One whole game bowled. Returns the new row. */
    public synchronized Row record(UUID player, String name, int score, int strikes, int spares, With with, long now) {
        Row old = rows.get(player);
        Row r = apply(old == null ? new Row(player, name, 0, 0, 0, With.PEOPLE, 0, 0, 0, 0, 0) : old, name, score, strikes, spares, with, now);
        rows.put(player, r);
        db.async(c -> Db.update(c, db.upsert("stsv_bowling_records", List.of("player"),
                        List.of("name", "games", "pins", "best", "best_with", "best_at", "strikes", "spares", "perfects", "updated")),
                r.player().toString(), r.name(), r.games(), r.pins(), r.best(), r.bestWith().ordinal(), r.bestAt(), r.strikes(), r.spares(),
                r.perfects(), r.updated()));
        return r;
    }

    /** The row after one more game (pure). */
    static Row apply(Row r, String name, int score, int strikes, int spares, With with, long now) {
        boolean better = score > r.best() || r.games() == 0;
        return new Row(r.player(), name, r.games() + 1, r.pins() + score, better ? score : r.best(), better ? with : r.bestWith(),
                better ? now : r.bestAt(), r.strikes() + strikes, r.spares() + spares, r.perfects() + (score >= Score.PERFECT ? 1 : 0), now);
    }

    public synchronized Row get(UUID player) {
        return rows.get(player);
    }

    /** The top n by best score (then who got there first). */
    public synchronized List<Row> top(int n) {
        List<Row> out = new ArrayList<>();
        for (Row r : rows.values()) if (r.games() > 0) out.add(r);
        out.sort(Comparator.comparingInt(Row::best).reversed().thenComparingLong(Row::bestAt).thenComparing(Row::name));
        return out.size() > n ? List.copyOf(out.subList(0, n)) : List.copyOf(out);
    }

    /** A player's place by best score (1 = highest), 0 = no game yet. */
    public synchronized int rank(UUID player) {
        List<Row> all = top(Integer.MAX_VALUE);
        for (int i = 0; i < all.size(); i++) if (all.get(i).player().equals(player)) return i + 1;
        return 0;
    }

    /** Finds a player by their stored name (any case). */
    public synchronized Row byName(String name) {
        for (Row r : rows.values()) if (r.name().equalsIgnoreCase(name)) return r;
        return null;
    }

    /** Wipes a player's record (null = everyone). Returns how many rows went. */
    public synchronized CompletableFuture<Integer> reset(UUID player) {
        int n;
        if (player == null) {
            n = rows.size();
            rows.clear();
            return db.async(c -> Db.update(c, "DELETE FROM stsv_bowling_records")).thenApply(x -> n);
        }
        n = rows.remove(player) != null ? 1 : 0;
        return db.async(c -> Db.update(c, "DELETE FROM stsv_bowling_records WHERE player = ?", player.toString())).thenApply(x -> n);
    }
}
