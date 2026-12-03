package dev.stsv.economy.stats;

import org.bukkit.GameMode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/**
 * 관리자 성적, 생산액 (production value): what a player made, sold or not. Pure: the rules, the arithmetic and the clamps; the
 * hooks ({@link WorkModule}) feed it creation events only.
 *
 * <ul>
 *   <li>Gathering: the items a job action creates (ore and stone drops with the miner's extra drops, gems and specials; crop
 *   harvests; fish by rod, net, trap and pen), each at its shop.yml sell base x count. No price: 0.</li>
 *   <li>Machines and the furnace: value ADDED only (finished output - the inputs used up for it), never below 0 per event.</li>
 * </ul>
 *
 * <p>Everything is whole G in a long, rounded once per event, and saturates at {@link #MAX_G} (sums of saturated values cannot
 * overflow a long). An event above its cap is clamped to the cap (and the caller logs it); a day above the day cap is kept but
 * marked 의심.
 */
public final class Production {

    private Production() {}

    /** The most any one amount may be (1조 G): far beyond anything real, so that adding thousands of them never overflows. */
    public static final long MAX_G = 1_000_000_000_000L;

    /** Where a production event comes from; job = the job it goes to when the item names none (null: the item's or "other"). */
    public enum Source {
        MINE("mine", "채광", "miner"),
        HARVEST("harvest", "수확", "farmer"),
        FISH("fish", "낚시", "fisher"),
        NET("net", "그물", "fisher"),
        TRAP("trap", "통발", "fisher"),
        PEN("pen", "가두리", "fisher"),
        SMELT("smelt", "화로", null),
        MACHINE("machine", "기계", null);

        public final String id;
        public final String ko;
        public final String job;

        Source(String id, String ko, String job) {
            this.id = id;
            this.ko = ko;
            this.job = job;
        }
    }

    // ------------------------------------------------------------------------------------------
    // Eligibility
    // ------------------------------------------------------------------------------------------

    /**
     * Whether a player's action may count at all: survival or adventure, not vanished, not in the tutorial (길라잡이: the job system
     * gives no reward there either). Creative and spectator never count (admins in creative included): they can spawn anything.
     */
    public static boolean eligible(GameMode mode, boolean vanished, boolean tutorial) {
        return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) && !vanished && !tutorial;
    }

    // ------------------------------------------------------------------------------------------
    // Arithmetic
    // ------------------------------------------------------------------------------------------

    /** unit x count in whole G (rounded), 0 for no price, a bad price or no count; saturates at {@link #MAX_G}. */
    public static long value(double unit, long count) {
        if (!(unit > 0) || Double.isInfinite(unit) || count <= 0) return 0;
        double v = unit * count;
        if (!(v < MAX_G)) return MAX_G;
        return Math.round(v);
    }

    /** a + b for amounts in [0, MAX_G]: negatives count as 0, the sum saturates at {@link #MAX_G}. */
    public static long add(long a, long b) {
        long x = Math.clamp(a, 0, MAX_G), y = Math.clamp(b, 0, MAX_G);
        return Math.min(MAX_G, x + y);
    }

    // ------------------------------------------------------------------------------------------
    // Events
    // ------------------------------------------------------------------------------------------

    /** A gathering event: G per job (after the clamp), the total, the total before the clamp, whether it was clamped. */
    public record Gathered(Map<String, Long> byJob, long total, long raw, boolean clamped) {}

    /**
     * Items one event created: each line (item -> count) at its price, given to the item's job (jobOf; none: fallback, then
     * {@link JobIncome#OTHER}). Above cap (cap > 0) the total is clamped to the cap, every job's part scaled down alike.
     */
    public static Gathered gathered(Map<String, Long> lines, ToDoubleFunction<String> price, Function<String, String> jobOf, String fallback, long cap) {
        Map<String, Long> byJob = new LinkedHashMap<>();
        long raw = 0;
        for (Map.Entry<String, Long> e : lines.entrySet()) {
            long v = value(price.applyAsDouble(e.getKey()), e.getValue() == null ? 0 : e.getValue());
            if (v <= 0) continue;
            String job = jobOf.apply(e.getKey());
            if (job == null || job.isBlank()) job = fallback == null || fallback.isBlank() ? JobIncome.OTHER : fallback;
            byJob.merge(job, v, Production::add);
            raw = add(raw, v);
        }
        if (cap <= 0 || raw <= cap) return new Gathered(byJob, raw, raw, false);
        return new Gathered(scale(byJob, raw, cap), cap, raw, true);
    }

    /** Parts that add up to total, scaled to add up to cap exactly (the rest of the rounding to the largest). */
    static Map<String, Long> scale(Map<String, Long> parts, long total, long cap) {
        Map<String, Long> out = new LinkedHashMap<>();
        long given = 0;
        String largest = null;
        for (Map.Entry<String, Long> e : parts.entrySet()) {
            long p = (long) Math.floor((double) e.getValue() * cap / total);
            out.put(e.getKey(), p);
            given += p;
            if (largest == null || e.getValue() > parts.get(largest)) largest = e.getKey();
        }
        if (largest != null && given != cap) out.merge(largest, cap - given, Long::sum);
        return out;
    }

    /**
     * A value-added event (a machine batch, a furnace's output, a pen's fish): output - inputs, never below 0. loss = the inputs
     * were worth more than a priced output (a content problem worth a log line); clamped = above cap (cap > 0), cut to the cap.
     */
    public record Added(long value, long raw, boolean clamped, boolean loss) {}

    public static Added added(long out, long in, long cap) {
        long o = Math.clamp(out, 0, MAX_G), i = Math.clamp(in, 0, MAX_G);
        long raw = Math.max(0, o - i);
        boolean loss = o > 0 && i > o;
        if (cap > 0 && raw > cap) return new Added(cap, raw, true, loss);
        return new Added(raw, raw, false, loss);
    }

    /**
     * A pen's fish taken out: worth out, of which the fish and feed put in and not yet paid back (owed) are not new. Returns
     * {value added, owed after}: the inputs are paid back first (a pen that took 16 seed fish adds nothing until 16 have come out).
     */
    public static long[] repay(long out, long owed) {
        long o = Math.clamp(out, 0, MAX_G), d = Math.clamp(owed, 0, MAX_G);
        long paid = Math.min(o, d);
        return new long[]{o - paid, d - paid};
    }

    /** A day of one job above its day cap (cap > 0) is marked 의심 (kept, not cut). */
    public static boolean suspect(long dayTotal, long dayCap) {
        return dayCap > 0 && dayTotal > dayCap;
    }
}
