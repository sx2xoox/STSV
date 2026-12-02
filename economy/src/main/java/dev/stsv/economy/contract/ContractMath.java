package dev.stsv.economy.contract;

import dev.stsv.economy.dock.DockGoods;

import dev.stsv.economy.driver.DriverSpec;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * The numbers of a 계약 (README "계약"): which class a good is in, how a new contract is drawn (its rate, a server run's
 * fare), what a load is worth by a contract and whether it may leave with it, what a delivery pays (on time, late, with a
 * 전문 driver), how many contracts the board still needs, the precious-metal price's daily step. Pure (unit-tested).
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
    // The board: a new contract
    // ------------------------------------------------------------------------------------------

    /** How many contracts of a class the board still needs: it is filled up to `want` open ones, never beyond. */
    public static int missing(int open, int want) {
        return Math.max(0, want - open);
    }

    /**
     * A class's rate for u (0 .. 1): between its low and high, + its share of the precious-metal price's distance from 1.0
     * (금고), as whole percents (what the card shows is what is paid).
     */
    public static double rate(ContractSpec.Board b, double u, double metal) {
        double r = b.rateLow() + (b.rateHigh() - b.rateLow()) * Math.clamp(u, 0, 1) + (metal - 1.0) * b.metal();
        return Math.round(r * 100) / 100.0;
    }

    /** A server run's fare for u (0 .. 1): between its low and high, rounded to its step. */
    public static long fare(ContractSpec.Server s, double u) {
        double f = s.fareLow() + (s.fareHigh() - s.fareLow()) * Math.clamp(u, 0, 1);
        return Math.clamp(Math.round(f / s.fareStep()) * s.fareStep(), s.fareLow(), s.fareHigh());
    }

    /** A contract as drawn (before it is stored). */
    public record Draft(Contract.Type type, String dock, double rate, long fare, List<String> wanted) {}

    /**
     * A new contract of a class: a dock among these, a server run with the server's chance (then a fare and nothing wanted),
     * else a rate and 1 ~ wanted of the class's goods. docks must not be empty.
     */
    public static Draft draw(ContractSpec spec, String kind, List<String> docks, List<String> goods, double metal, SplittableRandom r) {
        String dock = docks.get(r.nextInt(docks.size()));
        if (r.nextDouble() < spec.server().chance()) return new Draft(Contract.Type.SERVER, dock, 0, fare(spec.server(), r.nextDouble()), List.of());
        double rate = rate(spec.boards().get(kind), r.nextDouble(), metal);
        List<String> pool = new ArrayList<>(goods);
        List<String> wanted = new ArrayList<>();
        int n = Math.min(pool.size(), 1 + r.nextInt(spec.wanted()));
        for (int i = 0; i < n; i++) wanted.add(pool.remove(r.nextInt(pool.size())));
        return new Draft(Contract.Type.GOODS, dock, rate, 0, List.copyOf(wanted));
    }

    // ------------------------------------------------------------------------------------------
    // A load by a contract
    // ------------------------------------------------------------------------------------------

    /**
     * What goods (id -> count) are worth by a contract: each at its shop base price × the rate, the wanted ones at the rate +
     * the wanted bonus. Only the class's goods count.
     */
    public static long amount(ContractSpec spec, DockGoods goods, String kind, Map<String, Integer> load, double rate, Collection<String> wanted) {
        double sum = 0;
        for (Map.Entry<String, Integer> e : load.entrySet()) {
            if (!kind.equals(classOf(spec, goods, e.getKey()))) continue;
            sum += goods.unit(e.getKey(), 1.0) * e.getValue() * (wanted.contains(e.getKey()) ? rate + spec.wantedBonus() : rate);
        }
        return Math.round(sum);
    }

    /**
     * A bed against a contract's class: the class's goods in it (id -> count), how many slots hold anything else (another
     * class's goods, things no dock buys, marked or renamed stacks), and what the goods are worth by the contract.
     */
    public record Load(Map<String, Integer> goods, int foreign, long amount) {}

    public static Load load(ContractSpec spec, DockGoods goods, String kind, List<DockGoods.Slot> bed, double rate, Collection<String> wanted) {
        DockGoods.Plan plan = goods.plan(bed, 1.0);
        Map<String, Integer> mine = new java.util.TreeMap<>();
        int foreign = plan.kept();   // what no dock buys
        for (DockGoods.Slot s : bed) {
            if (!plan.slots().contains(s.index())) continue;
            if (kind.equals(classOf(spec, goods, s.id()))) mine.merge(s.id(), s.amount(), Integer::sum);
            else foreign++;
        }
        return new Load(mine, foreign, amount(spec, goods, kind, mine, rate, wanted));
    }

    /** Why a goods contract may not leave with this load, or OK: only its class's goods, worth at least the least load. */
    public enum Leave { OK, FOREIGN, SHORT }

    public static Leave leave(ContractSpec spec, Load l) {
        if (l.foreign() > 0) return Leave.FOREIGN;
        return l.amount() < spec.minLoad() ? Leave.SHORT : Leave.OK;
    }

    // ------------------------------------------------------------------------------------------
    // The delivery
    // ------------------------------------------------------------------------------------------

    /** What a delivery pays before a driver's share, and whether it came after its time. */
    public record Pay(long amount, boolean late) {}

    /**
     * On time: a goods contract its amount (fixed when it left), a server run its fare, either × (1 + the 전문 driver's
     * bonus). After its time: a goods contract what the dock would have paid for the goods as a plain 하역 load (dockValue:
     * the trip's promised value), a server run the late share of its fare; no bonus then.
     */
    public static Pay pay(ContractSpec spec, Contract.Type type, long amount, long fare, long dockValue, double bonus, boolean late) {
        if (type == Contract.Type.SERVER) return new Pay(late ? Math.round(fare * spec.server().late()) : Math.round(fare * (1 + Math.max(0, bonus))), late);
        return new Pay(late ? dockValue : Math.round(amount * (1 + Math.max(0, bonus))), late);
    }

    /** The share more a driver with their class's 전문 trait adds to a contract of that class (the trait's id is the class's): a weak one half. */
    public static double specialist(ContractSpec.Drivers d, String kind, List<DriverSpec.Pick> traits) {
        double best = 0;
        for (DriverSpec.Pick p : traits) if (p.id().equals(kind)) best = Math.max(best, p.weak() ? d.specialist() / 2 : d.specialist());
        return best;
    }

    /** The vault streak after a delivery: one more on time, back to nothing late. */
    public static long streak(long before, boolean late) {
        return late ? 0 : before + 1;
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
}
