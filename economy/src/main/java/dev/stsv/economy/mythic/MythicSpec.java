package dev.stsv.economy.mythic;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;

/**
 * contents/economy/mythic.yml: the 신화의 주괴's 25 steps (chance and price of each try), when a failure drops a step, the 기운
 * gauge, how long a strike takes, and the stone's look per step. Pure data and the roll (unit-tested).
 *
 * @param chances    success % from step k to k+1 (k = 0..max-1)
 * @param costs      gold for a try at step k
 * @param drops      a failure at step k drops a step with the chance of the first band whose from is at most k (bands high first)
 * @param gaugeStep  gauge % added by every try
 * @param gaugeBoost the chance of a try made with a full gauge is multiplied by this (at most 100%)
 * @param strikes    seconds a strike takes, first band whose from is at most the step (high first)
 * @param milestones steps whose reaching gets the doubled effects and a bell
 * @param broadcastFrom reaching this step or higher is told to the whole server
 * @param looks      the stone's model number and name colour, first band whose from is at most the step (high first)
 */
public record MythicSpec(List<Integer> chances, List<Long> costs, List<Band> drops, int gaugeStep, double gaugeBoost, List<Band> strikes,
                         List<Integer> milestones, int broadcastFrom, List<Look> looks) {

    /** A value that holds from this step up (until a higher band starts). */
    public record Band(int from, double value) {}

    /** The stone's look from this step up: item model economy:mythic/ingot_&lt;model&gt; (an animated 2D bar), name colour. */
    public record Look(int from, int model, String color) {}

    /** What a try came to. */
    public enum Result { SUCCESS, FAIL, DROP, GUARDED }

    /**
     * One try's outcome.
     *
     * @param result  success, a plain failure, a failure that dropped a step, or a failure whose drop the 결계 stopped
     * @param level   the stone's step after the try
     * @param gauge   the stone's gauge after the try (%)
     * @param chance  the success chance the try had (%, after the gauge boost)
     * @param boosted the try used a full gauge
     */
    public record Outcome(Result result, int level, int gauge, double chance, boolean boosted) {}

    public static final MythicSpec NONE = new MythicSpec(List.of(), List.of(), List.of(), 10, 2, List.of(), List.of(), 99, List.of());

    /** The top step (25). */
    public int max() {
        return chances.size();
    }

    public boolean top(int level) {
        return level >= max();
    }

    /** Success % of a try at this step, without the gauge. */
    public double chance(int level) {
        return level < 0 || level >= chances.size() ? 0 : chances.get(level);
    }

    /** Success % of a try at this step with a full gauge (doubled, at most 100). */
    public double boosted(int level) {
        return Math.min(100, chance(level) * gaugeBoost);
    }

    /** Gold for a try at this step. */
    public long cost(int level) {
        return level < 0 || level >= costs.size() ? 0 : costs.get(level);
    }

    /** % that a failure at this step drops a step (0: never). */
    public double dropChance(int level) {
        return band(drops, level, 0);
    }

    /** Ticks a strike at this step takes. */
    public int strikeTicks(int level) {
        return (int) Math.round(band(strikes, level, 1) * 20);
    }

    public boolean full(int gauge) {
        return gauge >= 100;
    }

    public boolean milestone(int level) {
        return milestones.contains(level);
    }

    public Look look(int level) {
        for (Look l : looks) if (level >= l.from()) return l;
        return new Look(0, 0, "#ece6d8");
    }

    private static double band(List<Band> bands, int level, double none) {
        for (Band b : bands) if (level >= b.from()) return b.value();
        return none;
    }

    /**
     * One try at this step with this gauge: the gauge grows by gaugeStep (or, when it was full, the chance doubles and the gauge
     * starts again at 0); a failure may drop a step, unless guarded (the 결계 is used by the try whatever happens).
     */
    public Outcome roll(int level, int gauge, boolean guarded, DoubleSupplier rnd) {
        if (top(level)) return new Outcome(Result.SUCCESS, level, gauge, 100, false);
        boolean boosted = full(gauge);
        double chance = boosted ? boosted(level) : chance(level);
        int next = boosted ? 0 : Math.min(100, gauge + gaugeStep);
        if (rnd.getAsDouble() * 100 < chance) return new Outcome(Result.SUCCESS, level + 1, next, chance, boosted);
        double drop = dropChance(level);
        if (drop <= 0 || rnd.getAsDouble() * 100 >= drop) return new Outcome(Result.FAIL, level, next, chance, boosted);
        if (guarded) return new Outcome(Result.GUARDED, level, next, chance, boosted);
        return new Outcome(Result.DROP, Math.max(0, level - 1), next, chance, boosted);
    }

    public static MythicSpec parse(ConfigurationSection c, List<String> problems) {
        List<Integer> chances = c.getIntegerList("chances");
        List<Long> costs = c.getLongList("costs");
        if (chances.isEmpty()) problems.add("chances 필요");
        if (costs.size() != chances.size()) problems.add("costs 는 chances 와 같은 수 (" + chances.size() + ")");
        for (int v : chances) if (v <= 0 || v > 100) problems.add("chances 는 1~100: " + v);
        List<Band> drops = bands(c.getMapList("drop"), "chance", problems);
        List<Band> strikes = bands(c.getMapList("strike"), "seconds", problems);
        List<Look> looks = new ArrayList<>();
        for (Map<?, ?> m : c.getMapList("looks")) {
            if (!(m.get("from") instanceof Number f) || !(m.get("model") instanceof Number md)) {
                problems.add("looks: from, model 필요 (" + m + ")");
                continue;
            }
            looks.add(new Look(f.intValue(), md.intValue(), m.get("color") == null ? "#ffffff" : String.valueOf(m.get("color"))));
        }
        looks.sort(Comparator.comparingInt(Look::from).reversed());
        return new MythicSpec(List.copyOf(chances), List.copyOf(costs), drops, c.getInt("gauge-step", 10), c.getDouble("gauge-boost", 2),
                strikes, List.copyOf(c.getIntegerList("milestones")), c.getInt("broadcast-from", 20), List.copyOf(looks));
    }

    private static List<Band> bands(List<Map<?, ?>> list, String key, List<String> problems) {
        List<Band> out = new ArrayList<>();
        for (Map<?, ?> m : list) {
            if (!(m.get("from") instanceof Number f) || !(m.get(key) instanceof Number v)) {
                problems.add("from, " + key + " 필요 (" + m + ")");
                continue;
            }
            out.add(new Band(f.intValue(), v.doubleValue()));
        }
        out.sort(Comparator.comparingInt(Band::from).reversed());
        return List.copyOf(out);
    }
}
