package dev.stsv.economy.stats;

import dev.stsv.core.crop.CropSpec;
import dev.stsv.economy.fishing.FishSpec;
import dev.stsv.economy.fishing.SchoolSpec;
import dev.stsv.economy.fishing.TrapSpec;
import dev.stsv.economy.job.JobSpec;
import dev.stsv.economy.job.MachineSpec;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * 생산액 caps (관리자 성적), worked out from the content so that a bug can never put an absurd number on the board:
 * <ul>
 *   <li>event: the most one event of a kind can really be worth (the richest ore block with Fortune III and every bonus, the
 *   richest harvest, a legend fish caught double, a full trap of rare fish, a full stack out of the furnace, a machine's richest
 *   batch with every bonus) x factor (2). More than that is clamped and logged.</li>
 *   <li>day: per job, a generous ceiling for one player's day (config admin-production.day-cap: 3 x the best G an hour the
 *   balance model gives that job, x 24 h). Above it the day is kept but marked 의심 and logged.</li>
 * </ul>
 * Pure (the specs and a price in, numbers out).
 */
public record ProductionCaps(Map<String, Long> event, Map<String, Long> machine, Map<String, Long> day, long dayDefault) {

    /** Vanilla: the most items one ore block can drop with Fortune III (x4, redstone +3), and bare rock. */
    static final Map<String, Integer> ORE_DROPS = linked(
            "minecraft:coal", 4, "minecraft:raw_iron", 4, "minecraft:raw_copper", 20, "minecraft:raw_gold", 4, "minecraft:redstone", 8,
            "minecraft:lapis_lazuli", 36, "minecraft:diamond", 4, "minecraft:emerald", 4, "minecraft:quartz", 4, "minecraft:gold_nugget", 24,
            "minecraft:ancient_debris", 1, "minecraft:cobblestone", 1, "minecraft:cobbled_deepslate", 1);
    /** The miner's extra drop (+1) and the 장신구 풍부한 광맥 (+1 more) on the first stack. */
    static final int ORE_EXTRA = 2;
    /** Vanilla: the most one ripe crop drops with Fortune III, by its produce (and seeds). */
    static final List<Map<String, Integer>> VANILLA_CROPS = List.of(
            linked("minecraft:wheat", 1, "minecraft:wheat_seeds", 6), linked("minecraft:potato", 8, "minecraft:poisonous_potato", 1),
            linked("minecraft:carrot", 8), linked("minecraft:beetroot", 1, "minecraft:beetroot_seeds", 6), linked("minecraft:melon_slice", 9),
            linked("minecraft:pumpkin", 1), linked("minecraft:cocoa_beans", 3), linked("minecraft:nether_wart", 7));
    /** What a furnace makes that a miner sells (ores smelted): the furnace's richest stack is 64 of the dearest. */
    static final List<String> SMELT_OUTPUTS = List.of("minecraft:iron_ingot", "minecraft:gold_ingot", "minecraft:copper_ingot",
            "minecraft:diamond", "minecraft:emerald", "minecraft:coal", "minecraft:lapis_lazuli", "minecraft:redstone", "minecraft:quartz",
            "minecraft:netherite_scrap");
    static final int STACK = 64;
    /** A fish caught twice over (어부 Lv20 double); the 통발 / 가두리 hold of the 어부 Lv40 milestone (trap-hold) at most. */
    static final int FISH_DOUBLE = 2;
    static final double HOLD_MAX = 1.5;
    /** A machine batch at most: double x (1 + the job's +1 + the 장신구 장인의 손 +1) per unit, and one stack. */
    static final int MACHINE_MULT = 6;

    public long event(Production.Source s) {
        return event.getOrDefault(s.id, 0L);
    }

    /** A machine's batch cap (an unknown machine: the largest of all). */
    public long machine(String id) {
        Long v = id == null ? null : machine.get(id);
        if (v != null) return v;
        long top = 0;
        for (long x : machine.values()) top = Math.max(top, x);
        return top;
    }

    public long day(String job) {
        return job == null ? dayDefault : day.getOrDefault(job, dayDefault);
    }

    /** The content a derivation reads. crops = the custom crops (the core's crops.yml). */
    public record Content(JobSpec jobs, Map<String, MachineSpec> machines, FishSpec fish, TrapSpec traps, SchoolSpec schools,
                          Collection<CropSpec> crops) {}

    /**
     * The caps of this content. factor = how many times the richest real event an event may be (2); overrides = event caps set by
     * hand (source id or "machine:&lt;id&gt;" -> G, 0 or missing = derived); day = day cap per job, dayDefault for any other.
     */
    public static ProductionCaps derive(Content c, ToDoubleFunction<String> price, double factor, Map<String, Long> overrides,
                                        Map<String, Long> day, long dayDefault) {
        Map<String, Double> best = new LinkedHashMap<>();
        best.put(Production.Source.MINE.id, mine(c, price));
        best.put(Production.Source.HARVEST.id, harvest(c, price));
        best.put(Production.Source.FISH.id, fish(c, price));
        best.put(Production.Source.NET.id, net(c, price));
        best.put(Production.Source.TRAP.id, trap(c, price));
        best.put(Production.Source.PEN.id, pen(c, price));
        double smelt = 0;
        for (String s : SMELT_OUTPUTS) smelt = Math.max(smelt, price(price, s) * STACK);
        best.put(Production.Source.SMELT.id, smelt);
        double f = factor > 0 ? factor : 2;
        Map<String, Long> event = new LinkedHashMap<>();
        best.forEach((k, v) -> event.put(k, over(overrides, k, ceil(v * f))));
        Map<String, Long> machine = new LinkedHashMap<>();
        double top = 0;
        for (MachineSpec m : c.machines().values()) {
            double b = machineBatch(m, price);
            top = Math.max(top, b);
            machine.put(m.id(), over(overrides, "machine:" + m.id(), ceil(b * f)));
        }
        event.put(Production.Source.MACHINE.id, over(overrides, Production.Source.MACHINE.id, ceil(top * f)));
        return new ProductionCaps(Map.copyOf(event), Map.copyOf(machine), Map.copyOf(day), dayDefault);
    }

    /** The richest batch of a machine: price(out) x the most one batch makes (amount x 6, one stack at most). */
    static double machineBatch(MachineSpec m, ToDoubleFunction<String> price) {
        double b = 0;
        for (MachineSpec.Recipe r : m.recipes()) b = Math.max(b, price(price, r.output()) * Math.min(STACK, r.amount() * MACHINE_MULT));
        return b;
    }

    /** One ore block: its richest drop with the extra +2, a gem, and every special of a break at once. */
    static double mine(Content c, ToDoubleFunction<String> price) {
        double ore = 0;
        for (Map.Entry<String, Integer> e : ORE_DROPS.entrySet()) ore = Math.max(ore, price(price, e.getKey()) * (e.getValue() + ORE_EXTRA));
        double gem = 0;
        JobSpec.Job miner = c.jobs().jobs().get("miner");
        if (miner != null && miner.finds() != null) {
            for (List<String> l : miner.finds().drops().values()) for (String g : l) gem = Math.max(gem, price(price, g));
        }
        return ore + gem + specials(c, "break", price);
    }

    /** One ripe crop: the richest vanilla or custom crop with Fortune III and the farmer's every bonus, and every special at once. */
    static double harvest(Content c, ToDoubleFunction<String> price) {
        JobSpec.Job farmer = c.jobs().jobs().get("farmer");
        int max = c.jobs().maxLevel();
        // vanilla: harvest-bonus (the fraction as a chance: its ceiling), then the 장신구 풍작 doubles each
        int bonus = farmer == null ? 0 : 2 * (int) Math.ceil(farmer.harvestBonus(max, max));
        // custom: Fortune (a share of the produce: at most x2), then harvest-pct (whole + 1 a unit) and 풍작 on those
        double pct = farmer == null ? 0 : farmer.harvestPct(max, max);
        int mainMult = 2 * (1 + 2 * ((int) Math.floor(pct) + 1));
        double best = 0;
        for (Map<String, Integer> crop : VANILLA_CROPS) {
            double v = 0;
            String produce = null;
            for (Map.Entry<String, Integer> e : crop.entrySet()) {
                if (produce == null) produce = e.getKey();
                v += price(price, e.getKey()) * e.getValue();
            }
            best = Math.max(best, v + price(price, produce) * bonus);
        }
        for (CropSpec s : c.crops()) {
            double v = 0;
            for (CropSpec.Drop d : s.harvest()) v += price(price, d.item()) * d.max() * (d == s.harvest().getFirst() ? mainMult : 1);
            best = Math.max(best, v);
        }
        return best + specials(c, "harvest", price);
    }

    /** One fish on the rod: the dearest fish (a pearl too) twice, and every special of a catch at once. */
    static double fish(Content c, ToDoubleFunction<String> price) {
        double top = price(price, "economy:pearl");
        for (FishSpec.Species s : c.fish().species().values()) if (!s.boatOnly()) top = Math.max(top, price(price, s.item()));
        return top * FISH_DOUBLE + specials(c, "catch", price);
    }

    /** One haul of a boat's net: a common or uncommon fish twice, or a school's haul (the best boat on the farthest sea). */
    static double net(Content c, ToDoubleFunction<String> price) {
        double one = 0;
        for (FishSpec.Species s : c.fish().species().values()) if (rarity(c, s) <= 1 && !s.boatOnly()) one = Math.max(one, price(price, s.item()));
        double haul = 0, bonus = 0, school = 0;
        for (SchoolSpec.Boat b : c.schools().boats().values()) haul = Math.max(haul, b.haul());
        for (SchoolSpec.Band b : c.schools().bands()) {
            bonus = Math.max(bonus, b.bonus());
            for (String f : b.fish().keySet()) {
                FishSpec.Species s = c.fish().species().get(f);
                if (s != null) school = Math.max(school, price(price, s.item()));
            }
        }
        // the haul's count is rounded (haul x bonus / price): at most one fish more than the haul's G
        return Math.max(one * FISH_DOUBLE, haul * bonus + school);
    }

    /** A full trap of the dearest fish it can catch (common to rare), at the largest hold. */
    static double trap(Content c, ToDoubleFunction<String> price) {
        double top = 0;
        for (FishSpec.Species s : c.fish().species().values()) if (rarity(c, s) <= 2 && !s.boatOnly()) top = Math.max(top, price(price, s.item()));
        return Math.ceil(c.traps().trap().storage() * HOLD_MAX) * top;
    }

    /** A full pen taken out at once (crouching): the dearest pen fish (common, uncommon) at the largest hold. */
    static double pen(Content c, ToDoubleFunction<String> price) {
        double top = 0;
        for (FishSpec.Species s : c.fish().species().values()) {
            FishSpec.Rarity r = c.fish().rarities().get(s.rarity());
            if (!s.boatOnly() && TrapSpec.penFish(r)) top = Math.max(top, price(price, s.item()));
        }
        return Math.ceil(c.traps().pen().capacity() * HOLD_MAX) * top;
    }

    private static int rarity(Content c, FishSpec.Species s) {
        FishSpec.Rarity r = c.fish().rarities().get(s.rarity());
        return r == null ? Integer.MAX_VALUE : r.index();
    }

    private static double specials(Content c, String from, ToDoubleFunction<String> price) {
        double v = 0;
        for (JobSpec.Special s : c.jobs().specials(from)) v += price(price, s.item());
        return v;
    }

    private static double price(ToDoubleFunction<String> price, String item) {
        double p = price.applyAsDouble(item);
        return p > 0 && Double.isFinite(p) ? p : 0;
    }

    private static long ceil(double v) {
        if (!(v > 0)) return 0;
        return v >= Production.MAX_G ? Production.MAX_G : (long) Math.ceil(v);
    }

    private static long over(Map<String, Long> overrides, String key, long derived) {
        Long o = overrides == null ? null : overrides.get(key);
        return o != null && o > 0 ? Math.min(o, Production.MAX_G) : derived;
    }

    @SuppressWarnings("unchecked")
    private static <V> Map<String, V> linked(Object... kv) {
        Map<String, V> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (V) kv[i + 1]);
        return m;
    }
}
