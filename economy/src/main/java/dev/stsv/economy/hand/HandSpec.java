package dev.stsv.economy.hand;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * hands.yml: the 일꾼 (3.200.0; contracts from the 신화 상점, a worker lives in a 일꾼 숙소). Pure data and arithmetic
 * (unit-tested): how fast a worker of some stat points works (vanilla speeds), how long it works before a 휴게시간 and how
 * long that is, its level from the hours it worked, its points, how much a 창고 of a tier holds.
 *
 * @param open      false: the 일꾼 screens are shut ("곧 새로 열려요")
 * @param maxLevel  the top level (30)
 * @param hours     work hours from Lv1 to Lv2, Lv2 to Lv3 ... (maxLevel - 1 of them)
 * @param start     stat points at Lv1
 * @param every     one more point at each multiple of this level
 * @param respec    taking the points back (G)
 * @param speed     손놀림: work speed a point (0.08 = +8%)
 * @param luck      수완: chance a point that a piece of work gives twice (0.05)
 * @param energy    에너지: the work and rest of a day (minutes)
 * @param keep      a 창고 of 기본 · 1강 .. 4강 holds this many hours of its worker's work
 * @param upgrade   a 창고's 1강 .. 4강 (G)
 * @param dorm      the 숙소 item
 * @param near      a 창고 or a 갱도 입구 counts for a 숙소 this near (blocks)
 * @param stake     the 범위 말뚝 item
 */
public record HandSpec(boolean open, int maxLevel, List<Double> hours, int start, int every, long respec, double speed, double luck,
                       Energy energy, List<Double> keep, List<Long> upgrade, String dorm, int near, String stake, Map<String, Job> jobs,
                       List<String> surnames) {

    public static final int MAX_TIER = 4;
    public static final String FARM = "farm", FISH = "fish", MINE = "mine";

    public static final HandSpec NONE = new HandSpec(false, 30, List.of(), 3, 2, 1_000_000, 0.08, 0.05,
            new Energy(240, 120, 30, 10, 30), List.of(4.0, 6.0, 10.0, 16.0, 24.0), List.of(200_000L, 800_000L, 2_000_000L, 6_000_000L),
            "economy:hand_dorm", 16, "economy:hand_stake", Map.of(), List.of("김"));

    /** 에너지 (minutes): work before a rest and the rest at 0 points, what a point adds to the work and takes off the rest. */
    public record Energy(double work, double rest, double workPerPoint, double restPerPoint, double restMin) {

        public double workMinutes(int points) {
            return work + workPerPoint * Math.max(0, points);
        }

        public double restMinutes(int points) {
            return Math.max(restMin, rest - restPerPoint * Math.max(0, points));
        }

        /** Hours of a day spent working, worked and rested in turn. */
        public double dayHours(int points) {
            double w = workMinutes(points), r = restMinutes(points);
            return 24 * w / (w + r);
        }
    }

    /** A 채광 ore: % a block of stone, the drops of one (vanilla, no Fortune). */
    public record Ore(String item, double chance, int min, int max) {

        public double perBlock() {
            return chance / 100.0;
        }

        public double average() {
            return (min + max) / 2.0;
        }

        public int roll(Random r) {
            return max > min ? min + r.nextInt(max - min + 1) : min;
        }
    }

    /** What a worker holds and wears (3D items: economy:model/<name>): hat on the head, tool in the main hand, off in the other. */
    public record Gear(String hat, String tool, String off, String carry) {
    }

    /**
     * A kind of work.
     *
     * @param id       farm | fish | mine
     * @param name     "농사"
     * @param contract the 계약서 item that makes a worker of it
     * @param perHour  farm: harvests an hour; mine: blocks of stone an hour (0 points); fish: from rods and castSeconds
     * @param rods     fish: rods in turn
     * @param cast     fish: seconds a rod takes from a cast to a catch
     * @param unit     things in the 창고 a piece of work makes, about (a 창고's size); mine: from its ores
     * @param waterMin fish: the least water a place to fish has (blocks joined)
     * @param reach    fish: how far from the 숙소 it walks to the water
     * @param bin      the 창고 item
     * @param entrance mine: the 갱도 입구 item
     * @param looks    the worker's skins
     * @param gear     what it wears and holds
     * @param agesPerHour farm: the ages a crop grows in an hour (for the time nobody is near)
     * @param away     farm: harvests a plant gives in an hour, for the plants that do not grow by ages (cane, melons ..)
     * @param ores     mine: the ores of a block, in order
     * @param yield    the share of what it takes that goes into its 창고 (farm 0.85 since 3.205.0: a small farm's growth, not the
     *                 worker's pace, limits its harvests, so the 15% cut is taken from them; mine and fish are slower instead)
     */
    public record Job(String id, String name, String contract, double perHour, int rods, double cast, double unit, int waterMin, int reach,
                      String bin, String entrance, List<String> looks, Gear gear, double agesPerHour, Map<String, Double> away,
                      List<Ore> ores, double yield) {

        public String look(int look) {
            return looks.isEmpty() ? null : looks.get(Math.floorMod(look, looks.size()));
        }

        /** Pieces of work an hour at 0 points: harvests, catches, blocks. */
        public double base() {
            if (FISH.equals(id)) return cast <= 0 ? 0 : rods * 3600.0 / cast;
            return perHour;
        }

        /** mine: things an ore table gives a block, on average (all on). */
        public double perBlock() {
            double n = 0;
            for (Ore o : ores) n += o.perBlock() * o.average();
            return n;
        }

        /** Things in the 창고 a piece of work makes, about. */
        public double things() {
            return MINE.equals(id) ? perBlock() : unit;
        }

        public Ore ore(String item) {
            for (Ore o : ores) if (o.item().equals(item)) return o;
            return null;
        }
    }

    // ------------------------------------------------------------------------------------------ numbers

    /** Stat points at a level: the start and one at each multiple of `every`. */
    public int points(int level) {
        return start + (every <= 0 ? 0 : Math.clamp(level, 1, maxLevel) / every);
    }

    /** How much faster for these 손놀림 points. */
    public double speedFactor(int points) {
        return 1 + speed * Math.max(0, points);
    }

    /** The chance a piece of work gives twice for these 수완 points (at most 1). */
    public double twice(int points) {
        return Math.min(1, luck * Math.max(0, points));
    }

    /** Pieces of work an hour of a worker with these 손놀림 points. */
    public double perHour(Job j, int speedPoints) {
        return j.base() * speedFactor(speedPoints);
    }

    /** Things an hour into the 창고 (luck and the job's yield counted). */
    public double thingsPerHour(Job j, int speedPoints, int luckPoints) {
        return perHour(j, speedPoints) * j.things() * (1 + twice(luckPoints)) * j.yield();
    }

    /** Work hours from this level to the next (0 at the top). */
    public double need(int level) {
        return level < 1 || level >= maxLevel || level - 1 >= hours.size() ? 0 : hours.get(level - 1);
    }

    /** The level reached by so many hours worked in all, and the hours over it. */
    public double[] levelFor(double worked) {
        int lv = 1;
        double left = Math.max(0, worked);
        while (lv < maxLevel && need(lv) > 0 && left + 1e-9 >= need(lv)) {
            left -= need(lv);
            lv++;
        }
        return new double[]{lv, Math.max(0, left)};
    }

    /** Hours worked in all to reach a level. */
    public double hoursTo(int level) {
        double h = 0;
        for (int lv = 1; lv < Math.min(level, maxLevel); lv++) h += need(lv);
        return h;
    }

    /** What a 창고 of this tier holds for this worker. */
    public long capacity(Job j, int tier, int speedPoints, int luckPoints) {
        return (long) Math.ceil(keepHours(tier) * thingsPerHour(j, speedPoints, luckPoints));
    }

    public double keepHours(int tier) {
        return keep.isEmpty() ? 0 : keep.get(Math.clamp(tier, 0, keep.size() - 1));
    }

    public long upgradeCost(int tier) {
        return tier < 1 || tier > upgrade.size() ? -1 : upgrade.get(tier - 1);
    }

    public Job job(String id) {
        return id == null ? null : jobs.get(id);
    }

    /** The work whose contract this item id is, or null. */
    public Job byContract(String item) {
        for (Job j : jobs.values()) if (j.contract().equals(item)) return j;
        return null;
    }

    // ------------------------------------------------------------------------------------------ parse

    public static HandSpec parse(ConfigurationSection c, List<String> problems) {
        if (c == null) {
            problems.add("hands.yml 이 비어 있음");
            return NONE;
        }
        int max = Math.max(2, c.getInt("level.max", NONE.maxLevel));
        List<Double> hours = numbers(c.getList("level.hours", List.of()));
        if (hours.size() != max - 1) problems.add("level.hours 는 " + (max - 1) + "개 (Lv1→2 ~ Lv" + (max - 1) + "→" + max + "): " + hours.size());
        for (double h : hours) if (h <= 0) problems.add("level.hours 에 0 이하");
        List<Double> keep = numbers(c.getList("keep-hours", NONE.keep));
        if (keep.size() != MAX_TIER + 1) problems.add("keep-hours 는 " + (MAX_TIER + 1) + "개 (기본 ~ 4강): " + keep.size());
        for (int i = 1; i < keep.size(); i++) if (keep.get(i) < keep.get(i - 1)) problems.add("keep-hours 가 줄어듦");
        List<Long> upgrade = new ArrayList<>();
        for (Object o : c.getList("upgrade", NONE.upgrade)) if (o instanceof Number n) upgrade.add(n.longValue());
        if (upgrade.size() != MAX_TIER) problems.add("upgrade 는 " + MAX_TIER + "개 (1강 ~ 4강): " + upgrade.size());
        Energy e = new Energy(c.getDouble("stats.energy.work", 240), c.getDouble("stats.energy.rest", 120),
                c.getDouble("stats.energy.work-per-point", 30), c.getDouble("stats.energy.rest-per-point", 10),
                c.getDouble("stats.energy.rest-min", 30));
        if (e.work() <= 0 || e.rest() < e.restMin() || e.restMin() <= 0) problems.add("stats.energy: work > 0, rest >= rest-min > 0");
        Map<String, Job> jobs = new LinkedHashMap<>();
        ConfigurationSection js = c.getConfigurationSection("jobs");
        if (js != null) {
            for (String id : js.getKeys(false)) {
                ConfigurationSection j = js.getConfigurationSection(id);
                if (j == null) continue;
                List<Ore> ores = new ArrayList<>();
                ConfigurationSection os = j.getConfigurationSection("ores");
                if (os != null) {
                    for (String ore : os.getKeys(false)) {
                        List<Integer> drop = os.getIntegerList(ore + ".drop");
                        double chance = os.getDouble(ore + ".chance", 0);
                        if (chance <= 0 || drop.size() != 2 || drop.get(0) < 1 || drop.get(1) < drop.get(0)) {
                            problems.add("jobs." + id + ".ores." + ore + ": chance > 0, drop [최소, 최대]");
                            continue;
                        }
                        ores.add(new Ore(ore, chance, drop.get(0), drop.get(1)));
                    }
                }
                Map<String, Double> away = new LinkedHashMap<>();
                ConfigurationSection as = j.getConfigurationSection("away");
                if (as != null) for (String k : as.getKeys(false)) away.put(k, as.getDouble(k));
                ConfigurationSection g = j.getConfigurationSection("gear");
                Gear gear = new Gear(g == null ? "" : g.getString("hat", ""), g == null ? "" : g.getString("tool", ""),
                        g == null ? "" : g.getString("offhand", ""), g == null ? "" : g.getString("carry", ""));
                Job job = new Job(id, j.getString("name", id), j.getString("contract", ""), j.getDouble("per-hour", 0), j.getInt("rods", 0),
                        j.getDouble("cast-seconds", 0), j.getDouble("unit", 1), j.getInt("water.min", 12), j.getInt("water.reach", 64),
                        j.getString("bin", ""), j.getString("entrance", ""), List.copyOf(j.getStringList("looks")), gear,
                        j.getDouble("ages-per-hour", 17.5), Map.copyOf(away), List.copyOf(ores), j.getDouble("yield", 1));
                if (!(job.yield() > 0 && job.yield() <= 1)) problems.add("jobs." + id + ".yield 는 0 보다 크고 1 까지: " + job.yield());
                if (job.base() <= 0) problems.add("jobs." + id + ": 한 시간에 하는 일이 0 (per-hour, 낚시는 rods · cast-seconds)");
                if (job.contract().isBlank()) problems.add("jobs." + id + ".contract 가 없음");
                if (job.looks().isEmpty()) problems.add("jobs." + id + ".looks 가 없음");
                if (MINE.equals(id) && ores.isEmpty()) problems.add("jobs.mine.ores 가 비어 있음");
                if (MINE.equals(id) && job.entrance().isBlank()) problems.add("jobs.mine.entrance 가 없음");
                jobs.put(id, job);
            }
        }
        if (jobs.isEmpty()) problems.add("jobs 가 비어 있음");
        List<String> surnames = c.getStringList("surnames");
        return new HandSpec(c.getBoolean("open", true), max, List.copyOf(hours), Math.max(0, c.getInt("points.start", 3)),
                Math.max(1, c.getInt("points.every", 2)), c.getLong("respec", NONE.respec), c.getDouble("stats.speed", 0.08),
                c.getDouble("stats.luck", 0.05), e, List.copyOf(keep), List.copyOf(upgrade), c.getString("dorm", NONE.dorm),
                Math.max(4, c.getInt("near", 16)), c.getString("stake", NONE.stake), jobs,
                surnames.isEmpty() ? NONE.surnames : List.copyOf(surnames));
    }

    private static List<Double> numbers(List<?> l) {
        List<Double> out = new ArrayList<>();
        if (l != null) for (Object o : l) if (o instanceof Number n) out.add(n.doubleValue());
        return out;
    }
}
