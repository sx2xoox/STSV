package dev.stsv.economy.consign;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.LongUnaryOperator;

/**
 * The arithmetic of 위탁 운송 and 서버 화물 (docs/plans/5세대_최종안.md 2 · 3장). Pure (unit-tested).
 *
 * <pre>
 *            짐 주인                         운송한 사람
 *   직접     판매금 × (1 − 운송료)             판매금 × 운송료
 *   기사     판매금 × 받는 비율 × (1 − 운송료)  판매금 × 받는 비율 × 운송료
 * </pre>
 */
public final class ConsignMath {

    private ConsignMath() {}

    /** What one consignment's sale pays: in all (gross), to the owner of the goods, to the one who hauled them (the fee). */
    public record Split(long gross, long owner, long carrier) {}

    /** A sale split by the fee (whole percent, 0 ~ 100): the fee rounded, the owner the rest. */
    public static Split split(long gross, int feePct) {
        long g = Math.max(0, gross);
        long fee = Math.round(g * Math.clamp(feePct, 0, 100) / 100.0);
        return new Split(g, g - fee, fee);
    }

    /**
     * One consignment's part of a sealed trip's sale: what driving it there pays (the promise x the road, no 장신구) times
     * its share of the trip's promised total (its own promised value), then the driver's share when a driver sold it
     * (share: identity when the carrier drove it). Never more than the whole.
     */
    public static long gross(long dockPay, long value, long tripTotal, LongUnaryOperator share) {
        if (tripTotal <= 0 || value <= 0 || dockPay <= 0) return 0;
        long part = Math.round(dockPay * (Math.min(value, tripTotal) / (double) tripTotal));
        return Math.max(0, share.applyAsLong(Math.min(part, dockPay)));
    }

    /** One part of a trip: its promised value and its fee. */
    public record Part(long ref, long value, int feePct) {}

    /** A trip's sale split: each consignment's split (in the parts' order) and what is left for the carrier's own goods. */
    public record TripSplit(List<Split> parts, long own) {}

    /**
     * A whole sealed trip sold: `paid` is what the sale paid in all (with the seller's 장신구 when they drove it), dockPay
     * what it pays without them, share the driver's (identity: driven yourself). The consignments get their gross; the
     * carrier keeps the rest of paid (their own goods, and the 장신구 extra) plus each fee.
     */
    public static TripSplit trip(long paid, long dockPay, long tripTotal, List<Part> parts, LongUnaryOperator share) {
        List<Split> out = new ArrayList<>();
        long cut = 0;
        for (Part p : parts) {
            long g = Math.min(gross(dockPay, p.value(), tripTotal, share), Math.max(0, paid - cut));
            Split s = split(g, p.feePct());
            out.add(s);
            cut += s.gross();
        }
        return new TripSplit(out, Math.max(0, paid - cut));
    }

    /** What the board shows for one way of hauling: the hauler's share, the owner's, and whether it may (the min ratio). */
    public record Estimate(long mine, long owner, boolean ok) {}

    /** Driving it yourself: the sale (base x the dock's ratio x the road) split by the fee. */
    public static Estimate direct(long sale, int feePct) {
        Split s = split(sale, feePct);
        return new Estimate(s.carrier(), s.owner(), true);
    }

    /**
     * A driver hauling it: the sale x the driver's pay factor, split by the fee; ok only when the driver's 받는 비율 meets the
     * owner's minimum (manual consignments: never).
     */
    public static Estimate driver(long sale, double factor, double ratio, boolean auto, int minPct, int feePct) {
        Split s = split(Math.round(sale * Math.max(0, factor)), feePct);
        return new Estimate(s.carrier(), s.owner(), auto && meets(ratio, minPct));
    }

    /** Whether a driver's 받는 비율 (a fraction) meets a minimum in whole percent. */
    public static boolean meets(double ratio, int minPct) {
        return ratio * 100 + 1e-9 >= minPct;
    }

    /** Whether a consignment's base value is allowed (README "위탁 운송": 2만 ~ 60만). */
    public static boolean allowed(long base, long min, long max) {
        return base >= min && base <= max;
    }

    /** A number typed as a percent (0 ~ 100, "15", "15%"), or -1. */
    public static int percent(String text, int lo, int hi) {
        if (text == null) return -1;
        String t = text.trim().replace("%", "").replace("퍼센트", "").trim();
        try {
            int v = Integer.parseInt(t);
            return v < lo || v > hi ? -1 : v;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------------------------------
    // 서버 화물
    // ------------------------------------------------------------------------------------------

    /** A place for the freight draw: a terminal or a dock by name, its world and where it is (x, z). */
    public record Place(String name, String world, double x, double z) {}

    /** One server freight job of a day: what it carries (a name), from a terminal to a dock, its fare. */
    public record Job(String cargo, String terminal, String dock, long fare, double straight) {}

    /**
     * The day's server freight: `count` jobs, each from a terminal to a random dock in its world at least minDistance
     * away, the fare from fareMin (nearest) to fareMax (farthest pair) by distance, in whole 1,000s. Seeded by the day: the
     * same day draws the same jobs. Empty when there is no such pair.
     */
    public static List<Job> freight(int day, List<Place> terminals, List<Place> docks, List<String> cargo, int count, long fareMin, long fareMax,
                                    double minDistance) {
        List<Place[]> pairs = new ArrayList<>();
        double lo = Double.MAX_VALUE, hi = 0;
        for (Place t : terminals) {
            for (Place d : docks) {
                if (!t.world().equals(d.world())) continue;
                double far = Math.hypot(t.x() - d.x(), t.z() - d.z());
                if (far < minDistance) continue;
                pairs.add(new Place[]{t, d});
                lo = Math.min(lo, far);
                hi = Math.max(hi, far);
            }
        }
        List<Job> out = new ArrayList<>();
        if (pairs.isEmpty() || count <= 0) return out;
        Random r = new Random(0x5EED_F00DL * 31 + day);
        for (int i = 0; i < count; i++) {
            Place[] p = pairs.get(r.nextInt(pairs.size()));
            double far = Math.hypot(p[0].x() - p[1].x(), p[0].z() - p[1].z());
            out.add(new Job(cargo.isEmpty() ? "화물" : cargo.get(r.nextInt(cargo.size())), p[0].name(), p[1].name(),
                    fare(far, lo, hi, fareMin, fareMax), far));
        }
        return out;
    }

    /** A fare by distance: fareMin at the nearest pair, fareMax at the farthest (one pair: the middle), whole 1,000s. */
    public static long fare(double far, double lo, double hi, long fareMin, long fareMax) {
        double t = hi - lo < 1e-9 ? 0.5 : Math.clamp((far - lo) / (hi - lo), 0, 1);
        long f = Math.round((fareMin + (fareMax - fareMin) * t) / 1000.0) * 1000;
        return Math.clamp(f, fareMin, fareMax);
    }
}
