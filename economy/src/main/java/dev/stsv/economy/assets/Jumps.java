package dev.stsv.economy.assets;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * 관리자 자산, the daily record read back: day-to-day changes of each player's total and the ones worth a look (a sudden jump:
 * at least minGold and at least pct of the day before, or minGold from nothing), and big money moves between two players on
 * a day where one of them is a known 부계정 (an account allowed with /관리자 부계정 허용: the only alt link the server keeps).
 * Pure (unit-tested).
 */
public final class Jumps {

    private Jumps() {}

    /** One stored row: a player's total of a category on a day. */
    public record Row(int day, UUID player, String category, long value) {}

    /** A player's change from the day before. pct null: nothing the day before. */
    public record Jump(int day, UUID player, long before, long after, long delta, Double pct, String biggest, long biggestDelta) {}

    /** Money one player moved to another on a day (ledger TRANSFER, summed per pair). */
    public record Move(int day, UUID from, UUID to, long amount, int times) {}

    /** A flagged move: one side (or both) is a known alt account. */
    public record Flagged(Move move, boolean fromAlt, boolean toAlt) {}

    /** day -> player -> total (all categories). */
    public static Map<Integer, Map<UUID, Long>> totals(List<Row> rows) {
        Map<Integer, Map<UUID, Long>> out = new TreeMap<>();
        for (Row r : rows) out.computeIfAbsent(r.day(), k -> new HashMap<>()).merge(r.player(), r.value(), Long::sum);
        return out;
    }

    /**
     * Each player's change on each day that has the day before recorded too (a gap is not a day's change). Flagged =
     * delta >= minGold and (before <= 0 or delta / before >= pct); losses are listed only when -delta >= minGold and
     * -delta / before >= pct as well (money leaving fast can be a hand-over). The largest category change is named.
     */
    public static List<Jump> jumps(List<Row> rows, long minGold, double pct) {
        Map<Integer, Map<UUID, Long>> totals = totals(rows);
        Map<Integer, Map<UUID, Map<String, Long>>> byCat = new HashMap<>();
        for (Row r : rows) byCat.computeIfAbsent(r.day(), k -> new HashMap<>()).computeIfAbsent(r.player(), k -> new HashMap<>())
                .merge(r.category(), r.value(), Long::sum);
        List<Jump> out = new ArrayList<>();
        for (Map.Entry<Integer, Map<UUID, Long>> e : totals.entrySet()) {
            int day = e.getKey();
            Map<UUID, Long> prev = totals.get(day - 1);
            if (prev == null) continue;
            for (Map.Entry<UUID, Long> p : e.getValue().entrySet()) {
                Long b = prev.get(p.getKey());
                long before = b == null ? 0 : b, after = p.getValue(), delta = after - before;
                if (Math.abs(delta) < minGold) continue;
                Double ratio = before > 0 ? (double) delta / before : null;
                boolean flag = delta > 0 ? ratio == null || ratio >= pct : ratio != null && -ratio >= pct;
                if (!flag) continue;
                String big = null;
                long bigD = 0;
                Map<String, Long> now = byCat.get(day).getOrDefault(p.getKey(), Map.of());
                Map<String, Long> then = byCat.getOrDefault(day - 1, Map.of()).getOrDefault(p.getKey(), Map.of());
                java.util.Set<String> cats = new java.util.TreeSet<>(now.keySet());
                cats.addAll(then.keySet());
                for (String c : cats) {
                    long d = now.getOrDefault(c, 0L) - then.getOrDefault(c, 0L);
                    if (Math.abs(d) > Math.abs(bigD)) {
                        bigD = d;
                        big = c;
                    }
                }
                out.add(new Jump(day, p.getKey(), before, after, delta, ratio, big, bigD));
            }
        }
        out.sort(Comparator.comparingInt(Jump::day).reversed().thenComparing(Comparator.comparingLong((Jump j) -> Math.abs(j.delta())).reversed()));
        return out;
    }

    /** The moves of at least minGold (per pair and day) where a side is in alts. */
    public static List<Flagged> flagged(List<Move> moves, Set<UUID> alts, long minGold) {
        List<Flagged> out = new ArrayList<>();
        for (Move m : moves) {
            if (m.amount() < minGold) continue;
            boolean f = alts.contains(m.from()), t = alts.contains(m.to());
            if (f || t) out.add(new Flagged(m, f, t));
        }
        out.sort(Comparator.comparingInt((Flagged f) -> f.move().day()).reversed().thenComparing(Comparator.comparingLong((Flagged f) -> f.move().amount()).reversed()));
        return out;
    }

    /** Ledger lines (day, from, to, amount) summed per day and pair. */
    public static List<Move> moves(List<Move> lines) {
        Map<String, Move> sum = new java.util.LinkedHashMap<>();
        for (Move l : lines) {
            if (l.from() == null || l.to() == null || l.from().equals(l.to())) continue;
            sum.merge(l.day() + "|" + l.from() + "|" + l.to(), l, (a, b) -> new Move(a.day(), a.from(), a.to(), a.amount() + b.amount(), a.times() + b.times()));
        }
        return new ArrayList<>(sum.values());
    }
}
