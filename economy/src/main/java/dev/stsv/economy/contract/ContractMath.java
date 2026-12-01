package dev.stsv.economy.contract;

import dev.stsv.economy.dock.DockGoods;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * The numbers of a 계약 (README "계약"; docs/plans/5세대_최종안.md 4.3 · 4.4): which class a good is in, a contract's target and
 * price, what its goods are paid at delivery by their cargo number, the precious-metal price's daily step, the escorts that
 * count, where a vault run's checkpoints stand, a driver's cargo numbers. Pure (unit-tested).
 */
public final class ContractMath {

    private ContractMath() {}

    // ------------------------------------------------------------------------------------------
    // Goods classes
    // ------------------------------------------------------------------------------------------

    /** Every class whose rules take this good (made by: the machine that makes it first; base: its shop base price). */
    public static List<String> matches(ContractSpec spec, String id, String madeBy, double base) {
        List<String> out = new ArrayList<>();
        for (ContractSpec.GoodsClass c : spec.classes().values()) if (c.takes(id, madeBy, base)) out.add(c.id());
        return out;
    }

    /** A good's class: the first that takes it, else general. */
    public static String classOf(ContractSpec spec, String id, String madeBy, double base) {
        for (ContractSpec.GoodsClass c : spec.classes().values()) if (c.takes(id, madeBy, base)) return c.id();
        return ContractSpec.GENERAL;
    }

    /** A dock good's class (its machine and shop base from the docks' goods). */
    public static String classOf(ContractSpec spec, DockGoods goods, String id) {
        return classOf(spec, id, goods.category(id), goods.unit(id, 1.0));
    }

    // ------------------------------------------------------------------------------------------
    // The board
    // ------------------------------------------------------------------------------------------

    /** A target between the board's low and high for u (0 .. 1), rounded to 10,000. */
    public static long target(ContractSpec.Board b, double u) {
        double t = b.low() + (b.high() - b.low()) * Math.clamp(u, 0, 1);
        return Math.max(10000, Math.round(t / 10000.0) * 10000);
    }

    /**
     * The contract price's factor on the goods' dock value: 냉장 the board's (1.15); 금고 the precious-metal price, + the night
     * run, + every escort counted; 위험물 the board's (1.1), × hard-road on a 어려운길 dock; and + the wanted goods' bonus.
     */
    public static double priceFactor(String kind, ContractSpec spec, double metal, boolean hardRoad, boolean night, int escorts, boolean wanted) {
        ContractSpec.Board b = spec.boards().get(kind);
        double f = switch (kind) {
            case "vault" -> metal * (1 + (night ? spec.night().bonus() : 0) + Math.min(escorts, spec.escort().max()) * spec.escort().bonus());
            case "hazard" -> b.price() * (hardRoad ? b.hardRoad() : 1);
            default -> b.price();
        };
        return f * (wanted ? 1 + spec.wantedBonus() : 1);
    }

    /** Whether the wanted goods (their dock value in the load) reach the share of the target that earns the bonus. */
    public static boolean wantedMet(ContractSpec spec, long target, long wantedValue) {
        return wantedValue > spec.wantedShare() * target;
    }

    /**
     * What the cargo number (0 .. 1) makes of the contract price: at best and over × best-bonus (1.05), good and over × the
     * number, poor and over × the number × poor-factor (0.8); under poor -1 (failed).
     */
    public static double conditionFactor(ContractSpec.Condition c, double v) {
        if (v + 1e-9 >= c.best()) return c.bestBonus();
        if (v + 1e-9 >= c.good()) return v;
        if (v + 1e-9 >= c.poor()) return v * c.poorFactor();
        return -1;
    }

    /** How a contract's delivery came out. */
    public enum Outcome { DONE, MISSED, FAILED }

    /**
     * A delivery: the class's goods in the load are worth value at the dock (their promised value), base at the shop's base
     * price. Under the target: MISSED (sold at the dock's price, nothing more). The cargo number under poor: FAILED (the goods
     * paid at fail-pay of their shop base). Else the goods up to over × target at the contract price × the condition, the
     * rest at the dock's price. delta: what the owner gets on top of the dock's price (negative: taken off).
     */
    public record Settle(Outcome outcome, long pay, long delta, double factor) {}

    public static Settle settle(ContractSpec spec, long target, long value, long base, double priceFactor, double condition) {
        if (value < target) return new Settle(Outcome.MISSED, value, 0, 0);
        double cf = conditionFactor(spec.condition(), condition);
        if (cf < 0) {
            long pay = Math.round(base * spec.failPay());
            return new Settle(Outcome.FAILED, pay, pay - value, cf);
        }
        double capped = Math.min(value, spec.over() * target);
        long pay = Math.round(capped * priceFactor * cf + (value - capped));
        return new Settle(Outcome.DONE, pay, pay - value, cf);
    }

    // ------------------------------------------------------------------------------------------
    // The precious-metal price (귀금속 시세)
    // ------------------------------------------------------------------------------------------

    /** The next day's price: today's moved by the industries' change (a fraction), at most a step, kept in its range. */
    public static double nextMetal(ContractSpec.Metal m, double now, double change) {
        double moved = now + Math.clamp(Double.isFinite(change) ? change : 0, -m.step(), m.step());
        return Math.clamp(moved, m.min(), m.max());
    }

    /** The industries' mean price now against the one recorded a day before (0 when there is none). */
    public static double change(double before, double now) {
        return before > 0 && now > 0 ? now / before - 1 : 0;
    }

    // ------------------------------------------------------------------------------------------
    // Escorts (호송)
    // ------------------------------------------------------------------------------------------

    /**
     * The escorts that count: those near for more than the share of the samples taken while the vault truck was driven,
     * the most near first, at most max.
     */
    public static <K> List<K> escorts(Map<K, Integer> near, int samples, ContractSpec.Escort e) {
        List<Map.Entry<K, Integer>> list = new ArrayList<>(near.entrySet());
        list.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        List<K> out = new ArrayList<>();
        if (samples <= 0) return out;
        for (Map.Entry<K, Integer> en : list) {
            if (out.size() >= e.max()) break;
            if (en.getValue() + 1e-9 >= e.share() * samples) out.add(en.getKey());
        }
        return out;
    }

    /** What an escort is paid (the contract price's share), or 0 when they had their day's escorts already. */
    public static long escortPay(ContractSpec.Escort e, long contractPay, int paidToday) {
        return paidToday >= e.perDay() ? 0 : Math.round(contractPay * e.pay());
    }

    // ------------------------------------------------------------------------------------------
    // Checkpoints (검문)
    // ------------------------------------------------------------------------------------------

    /** How many checkpoints a vault run has: min .. max by the seed, + night ones. */
    public static int checkpoints(ContractSpec.Security s, long seed, boolean night) {
        SplittableRandom r = new SplittableRandom(seed);
        return s.min() + r.nextInt(s.max() - s.min() + 1) + (night ? s.night() : 0);
    }

    /**
     * Where they stand (blocks along the way), front to back, spread evenly over the road's stretch from..to of its length
     * (each a little off its even place by the seed), never closer than 40 blocks. The same seed, the same places.
     */
    public static double[] place(ContractSpec.Security s, long seed, int count, double roadFrom, double roadTo) {
        double a = roadFrom + (roadTo - roadFrom) * s.from(), b = roadFrom + (roadTo - roadFrom) * s.to();
        double[] out = new double[Math.max(0, count)];
        if (count <= 0) return out;
        SplittableRandom r = new SplittableRandom(seed * 31 + 7);
        double span = (b - a) / count;
        for (int i = 0; i < count; i++) out[i] = a + span * (i + 0.5) + (r.nextDouble() - 0.5) * span * 0.5;
        for (int i = 1; i < count; i++) out[i] = Math.max(out[i], out[i - 1] + Math.min(40, span * 0.5));
        return out;
    }

    /** Whether checkpoint i of a run is a cargo inspection (one in three, by the seed). */
    public static boolean inspects(ContractSpec.Security s, long seed, int i) {
        return new SplittableRandom(seed * 131 + i * 17L + 3).nextDouble() < s.inspectChance();
    }

    /**
     * Whether the head stands in a checkpoint's stop box: its centre at most box-length before the stop line and at most
     * half a block past it, at most box-side off the lane's line.
     */
    public static boolean inBox(ContractSpec.Security s, double along, double side, double stopAt) {
        return along >= stopAt - s.boxLength() && along <= stopAt + s.boxAhead() && Math.abs(side) <= s.boxSide();
    }

    // ------------------------------------------------------------------------------------------
    // Drivers (A · S)
    // ------------------------------------------------------------------------------------------

    /** A driver's cargo number for a class: base + care × v; 금고 전문 on a vault contract: 100%. */
    public static double driverNumber(ContractSpec.Drivers d, String kind, double care, boolean vaultTrait) {
        double[] p = switch (kind) {
            case "cold" -> d.fresh();
            case "vault" -> d.secure();
            default -> d.stable();
        };
        if ("vault".equals(kind) && vaultTrait) return 1;
        return Math.min(1, p[0] + p[1] * Math.clamp(care, 0, 1));
    }

    /** The same with a trait that cuts the loss (냉장 전문 on fresh, 위험물 전문 on stable): 1 - (1 - n) × (1 - cut). */
    public static double cut(double number, double cut) {
        return 1 - (1 - number) * (1 - Math.clamp(cut, 0, 1));
    }
}
