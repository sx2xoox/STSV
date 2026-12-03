package dev.stsv.economy.driver;

import org.bukkit.configuration.ConfigurationSection;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * drivers.yml ride-along (동승: the owner in the passenger seat of their own run's car) and co-driver (조수석: one of their
 * idle drivers beside them while they drive themselves), README "직원". Pure data and arithmetic (unit-tested).
 *
 * <ul>
 *   <li><b>동승</b>: riding along for at least {@link #rideShare} of a run gives the driver {@link #rideXp} more 경력 for it
 *       (× (1 + ride-xp) on the run's own, 성실 included: a different source, so it multiplies). Lines now and then.</li>
 *   <li><b>조수석</b>: the driver's trait works on the owner's own trip ({@link #coEffect}: a weak trait half), and the driver
 *       earns {@link #coXpShare} of a run's 경력 for each sale at a dock with them aboard (성실's +30% in it). A sale up to
 *       {@link #graceMillis} after they got out (to sell, the owner leaves the cab) still counts.</li>
 * </ul>
 */
public record DriverRide(double rideShare, double rideXp, double boardRange, double offerRange, long offerAgainMillis,
                         double[] chatMinutes, List<String> lines, double coXpShare, long graceMillis, Map<String, Double> coEffects,
                         double[] buddyMinutes, List<String> buddyLines) {

    /** 조수석 trait effects (drivers.yml co-driver.effects): their trait ids. */
    public static final List<String> CO_TRAITS = List.of("racer", "haggler");
    /** Trait ids that once had a 조수석 effect (the 계약 specialists, gone): an old drivers.yml naming them is no problem. */
    static final List<String> RETIRED = List.of("cold", "hazard", "vault");

    /** The share of a run (0 .. 1) someone rode along: riding time over the run's length. */
    public static double share(long riddenMillis, long runMillis) {
        if (runMillis <= 0) return 0;
        return Math.clamp((double) riddenMillis / runMillis, 0, 1);
    }

    /** 경력 more for a run the owner rode along this much of: the run's own 경력 x ride-xp at ride-share or more, else 0. */
    public double rideBonus(double runXp, long riddenMillis, long runMillis) {
        return share(riddenMillis, runMillis) + 1e-9 >= rideShare ? runXp * rideXp : 0;
    }

    /** A 조수석 driver's effect of one trait (its drivers.yml number; a weak trait half, 0 = none) among its traits. */
    public double coEffect(List<DriverSpec.Pick> picks, String trait) {
        Double v = coEffects.get(trait);
        if (v == null || v <= 0) return 0;
        double best = 0;
        for (DriverSpec.Pick p : picks) if (p.id().equals(trait)) best = Math.max(best, p.weak() ? v / 2 : v);
        return best;
    }

    /** 경력 for one sale the owner made with this driver in the 조수석: co-xp-share of a run's (성실 in it). */
    public double coXp(DriverSpec spec, double straight, List<DriverSpec.Pick> picks) {
        return spec.xpFor(straight, picks) * coXpShare;
    }

    /** The same effect from two sources (흥정꾼 and the 장신구 하역 웃돈): the larger, never both. */
    public static double larger(double a, double b) {
        return Math.max(Math.max(0, a), Math.max(0, b));
    }

    /** When the next line comes (ms): between the two minutes given (u in [0, 1)). */
    public static long nextLine(long now, double[] minutes, double u) {
        double lo = minutes.length > 0 ? minutes[0] : 4, hi = minutes.length > 1 ? minutes[1] : lo;
        return now + Math.round((lo + (hi - lo) * Math.clamp(u, 0, 1)) * 60_000);
    }

    /** A line of these (u in [0, 1)), never the one said last (by index) when there is another; -1 when there are none. */
    public static int pick(int count, int last, double u) {
        if (count <= 0) return -1;
        if (count == 1) return 0;
        if (last < 0 || last >= count) return Math.min(count - 1, (int) Math.floor(Math.clamp(u, 0, 0.999999) * count));
        int i = Math.min(count - 2, (int) Math.floor(Math.clamp(u, 0, 0.999999) * (count - 1)));
        return i >= last ? i + 1 : i;
    }

    public static DriverRide parse(ConfigurationSection c, List<String> problems) {
        ConfigurationSection r = c == null ? null : c.getConfigurationSection("ride-along");
        ConfigurationSection co = c == null ? null : c.getConfigurationSection("co-driver");
        if (r == null) problems.add("ride-along 이 없음");
        if (co == null) problems.add("co-driver 가 없음");
        Map<String, Double> effects = new LinkedHashMap<>();
        ConfigurationSection es = co == null ? null : co.getConfigurationSection("effects");
        if (es != null) for (String k : es.getKeys(false)) {
            if (RETIRED.contains(k)) continue;
            if (!CO_TRAITS.contains(k)) problems.add("co-driver.effects." + k + ": 모르는 특성");
            effects.put(k, es.getDouble(k));
        }
        List<String> lines = r == null ? List.of() : r.getStringList("lines");
        List<String> buddy = co == null ? List.of() : co.getStringList("buddy-lines");
        if (r != null && lines.isEmpty()) problems.add("ride-along.lines 가 비어 있음");
        if (co != null && buddy.isEmpty()) problems.add("co-driver.buddy-lines 가 비어 있음");
        DriverRide out = new DriverRide(r == null ? 0.7 : r.getDouble("share", 0.7), r == null ? 0.2 : r.getDouble("xp", 0.2),
                r == null ? 10 : r.getDouble("board-range", 10), r == null ? 24 : r.getDouble("offer-range", 24),
                Math.round((r == null ? 90 : r.getDouble("offer-again-seconds", 90)) * 1000), minutes(r, "line-minutes", 4, 8), List.copyOf(lines),
                co == null ? 0.5 : co.getDouble("xp-share", 0.5), Math.round((co == null ? 5 : co.getDouble("grace-minutes", 5)) * 60_000),
                Map.copyOf(effects), minutes(co, "buddy-minutes", 3, 6), List.copyOf(buddy));
        if (out.rideShare() <= 0 || out.rideShare() > 1) problems.add("ride-along.share 는 0 ~ 1");
        if (out.coXpShare() < 0) problems.add("co-driver.xp-share 는 0 이상");
        return out;
    }

    private static double[] minutes(ConfigurationSection s, String key, double lo, double hi) {
        List<Double> m = s == null ? List.of() : s.getDoubleList(key);
        return new double[]{m.size() > 0 ? m.get(0) : lo, m.size() > 1 ? m.get(1) : m.size() > 0 ? m.get(0) : hi};
    }
}
