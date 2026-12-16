package dev.stsv.economy.hand;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * hands.yml: the 일꾼 (/직원 → 일꾼). Pure data and arithmetic (unit-tested): one worker of each kind of work an owner may keep,
 * its level (Lv1 .. {@link #maxLevel}: the hours it worked fill a bar, then its owner pays for the 교육 to the next level), how
 * much it does in an hour at a level, how much a storage (곳간 · 어창 · 광차) of a tier holds.
 *
 * @param hire       a worker of a kind of work, once (G)
 * @param maxLevel   the top level (30)
 * @param curve      how the work grows with the level: low + (high - low) × ((Lv - 1) / (max - 1))^curve
 * @param hours      work hours from Lv1 to Lv2, Lv2 to Lv3 ... (maxLevel - 1 of them)
 * @param fees       the 교육 from Lv1 to Lv2 ... (G, as many as hours)
 * @param ownerBonus how much faster the worker of an owner of the work's own job works, at the owner's Lv30 (in step below it)
 * @param keep       a storage of 기본 · 1강 · 2강 · 3강 · 4강 holds this many hours of its worker's work (at the worker's level)
 * @param upgrade    a storage's 1강 · 2강 · 3강 · 4강 (G)
 */
public record HandSpec(long hire, int maxLevel, double curve, List<Double> hours, List<Long> fees, double ownerBonus,
                       Map<String, Job> jobs, List<Double> keep, List<Long> upgrade, List<String> surnames, boolean open) {

    public static final HandSpec NONE = new HandSpec(100_000, 30, 1.6, List.of(), List.of(), 0.2, Map.of(),
            List.of(4.0, 6.0, 10.0, 16.0, 24.0), List.of(200_000L, 800_000L, 2_000_000L, 6_000_000L), List.of("김"), true);

    public static final int MAX_TIER = 4;

    /** A 채광 depth: open from a level, the ores it gives (weights of one pick). */
    public record Depth(String id, String name, int level, Map<String, Integer> ores) {

        public int total() {
            int n = 0;
            for (int w : ores.values()) n += w;
            return n;
        }

        /** The ore of a roll in [0, 1). */
        public String pick(double roll) {
            int total = total();
            if (total <= 0) return null;
            double x = roll * total;
            String last = null;
            for (Map.Entry<String, Integer> e : ores.entrySet()) {
                last = e.getKey();
                x -= e.getValue();
                if (x < 0) return last;
            }
            return last;
        }
    }

    /**
     * A kind of work.
     *
     * @param id         farm | fish | mine
     * @param name       "농사"
     * @param job        the jobs.yml job it is (the owner's bonus)
     * @param low        what a Lv1 worker does in an hour: harvests (farm), catches (fish), picks (mine)
     * @param high       what a top-level worker does in an hour
     * @param unit       things in the storage a piece of work makes, about (a harvest of crops: 3): how big a storage is
     * @param post       the 일터 item
     * @param bin        the 창고 item
     * @param price      the 일터 set (일터 + a plain 창고) in the /직원 → 일꾼 screen
     * @param looks      the worker's skins (one of them by the worker's look)
     * @param wideLevel  farm: from this level the worker farms the 3×3 chunks around its 관리소 (0 = never)
     * @param rareLow    fish: the chance of a rare bite at Lv1 (legends stay at a plain player's odds)
     * @param rareHigh   fish: the same at the top level
     * @param depths     mine: its depths, shallow first
     */
    public record Job(String id, String name, String job, double low, double high, double unit, String post, String bin, long price,
                      List<String> looks, int wideLevel, double rareLow, double rareHigh, List<Depth> depths) {

        public String look(int look) {
            return looks.isEmpty() ? null : looks.get(Math.floorMod(look, looks.size()));
        }

        public Depth depth(String id) {
            for (Depth d : depths) if (d.id().equals(id)) return d;
            return null;
        }
    }

    /** 0 at Lv1, 1 at the top level: how far up the work's curve a level is. */
    public double shape(int level) {
        if (maxLevel <= 1) return 1;
        double t = (Math.clamp(level, 1, maxLevel) - 1) / (double) (maxLevel - 1);
        return Math.pow(t, curve);
    }

    /** The owner's job bonus: 1 + ownerBonus at the owner's Lv30 of the work's job (in step below it), 1 for anyone else. */
    public double owner(boolean sameJob, int ownerLevel) {
        return sameJob ? 1 + ownerBonus * Math.clamp(ownerLevel, 0, 30) / 30.0 : 1;
    }

    /** Work done in an hour at a level: harvests, catches or picks. */
    public double perHour(Job j, int level, double ownerFactor) {
        return (j.low() + (j.high() - j.low()) * shape(level)) * ownerFactor;
    }

    /** fish: the chance of a rare (or legend) bite at a level, a straight line from rareLow to rareHigh. */
    public double rare(Job j, int level) {
        double t = maxLevel <= 1 ? 1 : (Math.clamp(level, 1, maxLevel) - 1) / (double) (maxLevel - 1);
        return j.rareLow() + (j.rareHigh() - j.rareLow()) * t;
    }

    /** farm: chunks around the 관리소 the worker farms (0 = its own chunk, 1 = the 3×3 around it). */
    public int reach(Job j, int level) {
        return j.wideLevel() > 0 && level >= j.wideLevel() ? 1 : 0;
    }

    /** mine: the depths open at a level. */
    public List<Depth> open(Job j, int level) {
        List<Depth> out = new ArrayList<>();
        for (Depth d : j.depths()) if (level >= d.level()) out.add(d);
        return out;
    }

    /** Work hours from this level to the next (0 at the top). */
    public double need(int level) {
        return level < 1 || level >= maxLevel || level - 1 >= hours.size() ? 0 : hours.get(level - 1);
    }

    /** The 교육 from this level to the next (G; -1 at the top). */
    public long fee(int level) {
        return level < 1 || level >= maxLevel || level - 1 >= fees.size() ? -1 : fees.get(level - 1);
    }

    /** The level so many work hours reach with every 교육 given (for the workers of before the levels), and the hours over. */
    public double[] levelFor(double worked) {
        int lv = 1;
        double left = Math.max(0, worked);
        while (lv < maxLevel && left + 1e-9 >= need(lv)) {
            left -= need(lv);
            lv++;
        }
        return new double[]{lv, Math.max(0, left)};
    }

    /** What a storage of this tier holds for a worker of this level: hours of its work × what a piece of work makes. */
    public long capacity(Job j, int tier, int level) {
        double h = keep.isEmpty() ? 0 : keep.get(Math.clamp(tier, 0, keep.size() - 1));
        return (long) Math.ceil(h * perHour(j, level, 1) * Math.max(0.01, j.unit()));
    }

    /** Hours of work a storage of this tier holds. */
    public double keepHours(int tier) {
        return keep.isEmpty() ? 0 : keep.get(Math.clamp(tier, 0, keep.size() - 1));
    }

    /** What upgrading a storage to this tier (1 .. 4) costs. */
    public long upgradeCost(int tier) {
        return tier < 1 || tier > upgrade.size() ? -1 : upgrade.get(tier - 1);
    }

    public static HandSpec parse(ConfigurationSection c, List<String> problems) {
        if (c == null) {
            problems.add("hands.yml 이 비어 있음");
            return NONE;
        }
        int max = Math.max(2, c.getInt("level.max", NONE.maxLevel));
        List<Double> hours = new ArrayList<>();
        for (Object o : c.getList("level.hours", List.of())) if (o instanceof Number n) hours.add(n.doubleValue());
        List<Long> fees = new ArrayList<>();
        for (Object o : c.getList("level.fees", List.of())) if (o instanceof Number n) fees.add(n.longValue());
        if (hours.size() != max - 1) problems.add("level.hours 는 " + (max - 1) + "개 (Lv1→2 ~ Lv" + (max - 1) + "→" + max + "): " + hours.size());
        if (fees.size() != max - 1) problems.add("level.fees 는 " + (max - 1) + "개: " + fees.size());
        for (double h : hours) if (h <= 0) problems.add("level.hours 에 0 이하");
        for (int i = 1; i < fees.size(); i++) if (fees.get(i) < fees.get(i - 1)) problems.add("level.fees 가 줄어듦");
        List<Double> keep = new ArrayList<>();
        for (Object o : c.getList("keep-hours", NONE.keep)) if (o instanceof Number n) keep.add(n.doubleValue());
        if (keep.size() != MAX_TIER + 1) problems.add("keep-hours 는 " + (MAX_TIER + 1) + "개 (기본 ~ 4강): " + keep.size());
        for (int i = 1; i < keep.size(); i++) if (keep.get(i) < keep.get(i - 1)) problems.add("keep-hours 가 줄어듦");
        List<Long> upgrade = new ArrayList<>();
        for (Object o : c.getList("upgrade", NONE.upgrade)) if (o instanceof Number n) upgrade.add(n.longValue());
        if (upgrade.size() != MAX_TIER) problems.add("upgrade 는 " + MAX_TIER + "개 (1강 ~ 4강): " + upgrade.size());
        Map<String, Job> jobs = new LinkedHashMap<>();
        ConfigurationSection js = c.getConfigurationSection("jobs");
        if (js != null) {
            for (String id : js.getKeys(false)) {
                ConfigurationSection j = js.getConfigurationSection(id);
                if (j == null) continue;
                List<Double> per = new ArrayList<>();
                for (Object o : j.getList("per-hour", List.of())) if (o instanceof Number n) per.add(n.doubleValue());
                if (per.size() != 2 || per.get(0) <= 0 || per.get(1) < per.get(0)) {
                    problems.add("jobs." + id + ".per-hour 는 [Lv1, Lv" + max + "] (커지게): " + per);
                    per = List.of(1.0, 1.0);
                }
                List<Double> rare = new ArrayList<>();
                for (Object o : j.getList("rare", List.of())) if (o instanceof Number n) rare.add(n.doubleValue());
                if (!rare.isEmpty() && (rare.size() != 2 || rare.get(1) < rare.get(0) || rare.get(1) > 1)) {
                    problems.add("jobs." + id + ".rare 는 [Lv1, Lv" + max + "] (0 ~ 1): " + rare);
                    rare = List.of();
                }
                List<Depth> depths = new ArrayList<>();
                for (Map<?, ?> m : j.getMapList("depths")) {
                    Object dId = m.get("id"), name = m.get("name"), lv = m.get("level"), ores = m.get("ores");
                    Map<String, Integer> w = new LinkedHashMap<>();
                    if (ores instanceof Map<?, ?> om) {
                        for (Map.Entry<?, ?> e : om.entrySet()) {
                            if (e.getValue() instanceof Number n && n.intValue() > 0) w.put(String.valueOf(e.getKey()), n.intValue());
                        }
                    }
                    if (dId == null || w.isEmpty()) {
                        problems.add("jobs." + id + ".depths 에 id · ores 가 없는 줄");
                        continue;
                    }
                    depths.add(new Depth(String.valueOf(dId), name == null ? String.valueOf(dId) : String.valueOf(name),
                            lv instanceof Number n ? n.intValue() : 1, w));
                }
                for (int i = 1; i < depths.size(); i++) {
                    if (depths.get(i).level() < depths.get(i - 1).level()) problems.add("jobs." + id + ".depths 는 얕은 것부터 (level 이 커지게)");
                }
                if (!depths.isEmpty() && depths.getFirst().level() > 1) problems.add("jobs." + id + ".depths 첫 깊이는 Lv1 부터");
                jobs.put(id, new Job(id, j.getString("name", id), j.getString("job", ""), per.get(0), per.get(1),
                        j.getDouble("unit", 1), j.getString("post", ""), j.getString("bin", ""), j.getLong("price", 0),
                        List.copyOf(j.getStringList("looks")), j.getInt("wide-level", 0), rare.isEmpty() ? 0 : rare.get(0),
                        rare.isEmpty() ? 0 : rare.get(1), List.copyOf(depths)));
            }
        }
        if (jobs.isEmpty()) problems.add("jobs 가 비어 있음");
        List<String> surnames = c.getStringList("surnames");
        return new HandSpec(c.getLong("hire", NONE.hire), max, Math.max(0.1, c.getDouble("level.curve", NONE.curve)), List.copyOf(hours),
                List.copyOf(fees), Math.max(0, c.getDouble("owner-bonus", NONE.ownerBonus)), jobs, List.copyOf(keep), List.copyOf(upgrade),
                surnames.isEmpty() ? NONE.surnames : List.copyOf(surnames), c.getBoolean("open", true));
    }
}
