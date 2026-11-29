package dev.stsv.core.minigame.ability;

import dev.stsv.core.data.Db;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 능력자 대전 records: per player games, wins, kills, assists, damage and the most kills in one game; per ability how
 * often it was played, won, killed and how much it hurt (for balancing: /관리자 능력자대전 통계). In memory, one read at
 * start, every write on the database thread. No Bukkit types. Practice never counts.
 */
public final class BattleStore {

    private static final List<List<String>> SCHEMA = List.of(List.of(
            "CREATE TABLE IF NOT EXISTS stsv_ability_records (player CHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(32) NOT NULL, games INT NOT NULL, "
                    + "wins INT NOT NULL, kills INT NOT NULL, assists INT NOT NULL, damage BIGINT NOT NULL, best_kills INT NOT NULL, updated BIGINT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS stsv_ability_picks (ability VARCHAR(48) NOT NULL PRIMARY KEY, picks INT NOT NULL, wins INT NOT NULL, "
                    + "kills INT NOT NULL, damage BIGINT NOT NULL, updated BIGINT NOT NULL)"));

    public record Row(UUID player, String name, int games, int wins, int kills, int assists, long damage, int bestKills, long updated) {}

    public record Pick(String ability, int picks, int wins, int kills, long damage, long updated) {}

    /** One game of one player, as the match ends. */
    public record Game(UUID player, String name, String ability, boolean won, int kills, int assists, double damage) {}

    private final Db db;
    private final Map<UUID, Row> rows = new HashMap<>();
    private final Map<String, Pick> picks = new HashMap<>();

    public BattleStore(Db db) {
        this.db = db;
    }

    public void init() {
        db.migrate("ability_battle", SCHEMA);
        List<Row> all = db.sync(c -> Db.query(c, "SELECT player, name, games, wins, kills, assists, damage, best_kills, updated FROM stsv_ability_records",
                rs -> new Row(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getInt(6), rs.getLong(7),
                        rs.getInt(8), rs.getLong(9))));
        List<Pick> ps = db.sync(c -> Db.query(c, "SELECT ability, picks, wins, kills, damage, updated FROM stsv_ability_picks",
                rs -> new Pick(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getLong(5), rs.getLong(6))));
        synchronized (this) {
            rows.clear();
            for (Row r : all) rows.put(r.player(), r);
            picks.clear();
            for (Pick p : ps) picks.put(p.ability(), p);
        }
    }

    /** The row after one more game (pure). */
    static Row apply(Row r, Game g, long now) {
        return new Row(r.player(), g.name(), r.games() + 1, r.wins() + (g.won() ? 1 : 0), r.kills() + g.kills(), r.assists() + g.assists(),
                r.damage() + Math.round(g.damage()), Math.max(r.bestKills(), g.kills()), now);
    }

    /** The ability's numbers after one more game of it (pure). */
    static Pick apply(Pick p, Game g, long now) {
        return new Pick(p.ability(), p.picks() + 1, p.wins() + (g.won() ? 1 : 0), p.kills() + g.kills(), p.damage() + Math.round(g.damage()), now);
    }

    /** Records one finished game for everyone in it; returns the new rows. */
    public synchronized List<Row> record(List<Game> games, long now) {
        List<Row> out = new ArrayList<>();
        for (Game g : games) {
            Row old = rows.get(g.player());
            Row r = apply(old == null ? new Row(g.player(), g.name(), 0, 0, 0, 0, 0, 0, 0) : old, g, now);
            rows.put(r.player(), r);
            out.add(r);
            db.async(c -> Db.update(c, db.upsert("stsv_ability_records", List.of("player"),
                            List.of("name", "games", "wins", "kills", "assists", "damage", "best_kills", "updated")),
                    r.player().toString(), r.name(), r.games(), r.wins(), r.kills(), r.assists(), r.damage(), r.bestKills(), r.updated()));
            if (g.ability() == null) continue;
            Pick op = picks.get(g.ability());
            Pick p = apply(op == null ? new Pick(g.ability(), 0, 0, 0, 0, 0) : op, g, now);
            picks.put(p.ability(), p);
            db.async(c -> Db.update(c, db.upsert("stsv_ability_picks", List.of("ability"), List.of("picks", "wins", "kills", "damage", "updated")),
                    p.ability(), p.picks(), p.wins(), p.kills(), p.damage(), p.updated()));
        }
        return out;
    }

    public synchronized Row get(UUID player) {
        return rows.get(player);
    }

    public synchronized Row byName(String name) {
        for (Row r : rows.values()) if (r.name().equalsIgnoreCase(name)) return r;
        return null;
    }

    /** The top n by wins, then kills, then fewer games. */
    public synchronized List<Row> top(int n) {
        List<Row> out = new ArrayList<>();
        for (Row r : rows.values()) if (r.games() > 0) out.add(r);
        out.sort(Comparator.comparingInt(Row::wins).reversed().thenComparing(Comparator.comparingInt(Row::kills).reversed())
                .thenComparingInt(Row::games));
        return out.size() > n ? List.copyOf(out.subList(0, n)) : List.copyOf(out);
    }

    public synchronized List<Pick> picks() {
        List<Pick> out = new ArrayList<>(picks.values());
        out.sort(Comparator.comparingInt(Pick::picks).reversed());
        return out;
    }

    public synchronized CompletableFuture<Integer> reset(UUID player) {
        if (player == null) {
            int n = rows.size();
            rows.clear();
            picks.clear();
            return db.async(c -> {
                Db.update(c, "DELETE FROM stsv_ability_picks");
                return Db.update(c, "DELETE FROM stsv_ability_records");
            }).thenApply(x -> n);
        }
        int n = rows.remove(player) != null ? 1 : 0;
        return db.async(c -> Db.update(c, "DELETE FROM stsv_ability_records WHERE player = ?", player.toString())).thenApply(x -> n);
    }
}
