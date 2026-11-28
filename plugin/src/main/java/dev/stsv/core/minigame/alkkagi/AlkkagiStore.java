package dev.stsv.core.minigame.alkkagi;

import dev.stsv.core.data.Db;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 장기알까기 records: per player wins, losses, draws, the streak now and the best streak, and games against the bot.
 * Kept in memory (a row a player, read once at start), every write goes to the database thread. No Bukkit types.
 *
 * <p>What counts for wins, losses and the streak: games against a person, and against the bot on 어려움. Games against
 * the bot on 쉬움 · 보통 are only counted as bot games (so the streak cannot be farmed).</p>
 */
public final class AlkkagiStore {

    private static final List<List<String>> SCHEMA = List.of(List.of(
            "CREATE TABLE IF NOT EXISTS stsv_alkkagi_records (player CHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(32) NOT NULL, "
                    + "wins INT NOT NULL, losses INT NOT NULL, draws INT NOT NULL, streak INT NOT NULL, best_streak INT NOT NULL, "
                    + "bot_games INT NOT NULL, bot_wins INT NOT NULL, updated BIGINT NOT NULL)"));

    public record Row(UUID player, String name, int wins, int losses, int draws, int streak, int bestStreak, int botGames, int botWins,
                      long updated) {
        public int games() {
            return wins + losses + draws;
        }
    }

    /** How one game ended for a player. */
    public enum Outcome { WIN, LOSS, DRAW }

    private final Db db;
    private final Map<UUID, Row> rows = new HashMap<>();

    public AlkkagiStore(Db db) {
        this.db = db;
    }

    public void init() {
        db.migrate("alkkagi", SCHEMA);
        List<Row> all = db.sync(c -> Db.query(c, "SELECT player, name, wins, losses, draws, streak, best_streak, bot_games, bot_wins, updated FROM stsv_alkkagi_records",
                rs -> new Row(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getInt(6), rs.getInt(7),
                        rs.getInt(8), rs.getInt(9), rs.getLong(10))));
        rows.clear();
        for (Row r : all) rows.put(r.player(), r);
    }

    /**
     * One game played: ranked = it counts for wins / losses / the streak (a person, or the bot on 어려움); bot = it was
     * against the bot. Returns the new row.
     */
    public synchronized Row record(UUID player, String name, Outcome o, boolean ranked, boolean bot, long now) {
        Row old = rows.get(player);
        Row r = apply(old == null ? new Row(player, name, 0, 0, 0, 0, 0, 0, 0, 0) : old, name, o, ranked, bot, now);
        rows.put(player, r);
        db.async(c -> Db.update(c, db.upsert("stsv_alkkagi_records", List.of("player"),
                        List.of("name", "wins", "losses", "draws", "streak", "best_streak", "bot_games", "bot_wins", "updated")),
                r.player().toString(), r.name(), r.wins(), r.losses(), r.draws(), r.streak(), r.bestStreak(), r.botGames(), r.botWins(), r.updated()));
        return r;
    }

    /** The row after one more game (pure). A draw keeps the streak; a loss ends it. */
    static Row apply(Row r, String name, Outcome o, boolean ranked, boolean bot, long now) {
        int wins = r.wins(), losses = r.losses(), draws = r.draws(), streak = r.streak(), best = r.bestStreak();
        if (ranked) {
            switch (o) {
                case WIN -> {
                    wins++;
                    streak++;
                    best = Math.max(best, streak);
                }
                case LOSS -> {
                    losses++;
                    streak = 0;
                }
                case DRAW -> draws++;
            }
        }
        int botGames = r.botGames() + (bot ? 1 : 0), botWins = r.botWins() + (bot && o == Outcome.WIN ? 1 : 0);
        return new Row(r.player(), name, wins, losses, draws, streak, best, botGames, botWins, now);
    }

    public synchronized Row get(UUID player) {
        return rows.get(player);
    }

    /** The top n by wins (then the best streak, then fewer losses); players with no win are left out. */
    public synchronized List<Row> top(int n) {
        List<Row> out = new ArrayList<>();
        for (Row r : rows.values()) if (r.wins() > 0) out.add(r);
        out.sort(Comparator.comparingInt(Row::wins).reversed().thenComparing(Comparator.comparingInt(Row::bestStreak).reversed())
                .thenComparingInt(Row::losses).thenComparingLong(Row::updated));
        return out.size() > n ? List.copyOf(out.subList(0, n)) : List.copyOf(out);
    }

    /** A player's place by wins (1 = most), 0 = no win yet. */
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
            return db.async(c -> Db.update(c, "DELETE FROM stsv_alkkagi_records")).thenApply(x -> n);
        }
        n = rows.remove(player) != null ? 1 : 0;
        return db.async(c -> Db.update(c, "DELETE FROM stsv_alkkagi_records WHERE player = ?", player.toString())).thenApply(x -> n);
    }

    /** Is this streak one the whole server hears about (3, 5, 10, then every 5)? */
    public static boolean milestone(int streak) {
        return streak == 3 || streak == 5 || (streak >= 10 && streak % 5 == 0);
    }
}
