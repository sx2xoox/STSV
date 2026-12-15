package dev.stsv.economy.hand;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * hands.yml: the 일꾼 (/직원 → 일꾼). Pure data and arithmetic (unit-tested): a worker's 숙련 level from the hours it worked at a
 * job, how fast that is, how much a storage (곳간 · 어창) of a tier holds.
 *
 * @param hire       a worker, once (G)
 * @param dormBase   workers kept without buying room
 * @param dormMax    at most
 * @param dormPrice  one more room (G)
 * @param hours      work hours (at that job) to reach Lv2, Lv3 ... Lv10, rising
 * @param low        how fast Lv1 works next to Lv10 (0.5 = half)
 * @param ownerBonus how much faster a worker of an owner of the job's own job works, at the owner's Lv30 (in step with the level)
 * @param upgrade    a storage's 1강 · 2강 · 3강 · 4강 (G)
 */
public record HandSpec(long hire, int dormBase, int dormMax, long dormPrice, List<Double> hours, double low, double ownerBonus,
                       Map<String, Job> jobs, List<Long> upgrade, List<String> surnames) {

    public static final HandSpec NONE = new HandSpec(50_000, 2, 10, 200_000, List.of(6.0, 16.0, 30.0, 48.0, 70.0, 95.0, 122.0, 150.0, 180.0),
            0.5, 0.2, Map.of(), List.of(50_000L, 200_000L, 500_000L, 1_500_000L), List.of("김"));

    public static final int MAX_LEVEL = 10;
    public static final int MAX_TIER = 4;

    /**
     * A kind of work.
     *
     * @param id      farm | fish (and what hands.yml adds)
     * @param name    "농사"
     * @param job     the jobs.yml job it is (the owner's bonus)
     * @param perHour what a Lv10 worker does in an hour: harvests (farm), catches (fish)
     * @param post    the 일터 item
     * @param bin     the 창고 item
     * @param price   the 일터 set (일터 + a plain 창고) in the /직원 → 일꾼 screen
     * @param size    the 창고 at 기본 · 1강 · 2강 · 3강 · 4강: stacks (곳간) or fish (어창)
     * @param looks   the worker's skins at this work (one of them by the worker's look)
     */
    public record Job(String id, String name, String job, double perHour, String post, String bin, long price, List<Integer> size,
                      List<String> looks) {

        /** What the 창고 of this tier holds. */
        public int size(int tier) {
            return size.isEmpty() ? 0 : size.get(Math.clamp(tier, 0, size.size() - 1));
        }

        public String look(int look) {
            return looks.isEmpty() ? null : looks.get(Math.floorMod(look, looks.size()));
        }
    }

    /** The 숙련 level of so many work hours at a job: 1 .. 10. */
    public int level(double worked) {
        int lv = 1;
        for (double h : hours) {
            if (worked + 1e-9 < h) break;
            lv++;
        }
        return Math.min(MAX_LEVEL, lv);
    }

    /** Work hours still to go to the next level (0 at Lv10). */
    public double toNext(double worked) {
        int lv = level(worked);
        if (lv >= MAX_LEVEL || lv - 1 >= hours.size()) return 0;
        return Math.max(0, hours.get(lv - 1) - worked);
    }

    /** How fast a worker of this level works next to Lv10: low at Lv1, 1 at Lv10, a straight line between. */
    public double speed(int level) {
        int lv = Math.clamp(level, 1, MAX_LEVEL);
        return low + (1 - low) * (lv - 1) / (MAX_LEVEL - 1);
    }

    /** The owner's job bonus: 1 + ownerBonus at the owner's Lv30 of the work's job (in step below it), 1 for anyone else. */
    public double owner(boolean sameJob, int ownerLevel) {
        return sameJob ? 1 + ownerBonus * Math.clamp(ownerLevel, 0, 30) / 30.0 : 1;
    }

    /** Work done in an hour: harvests or catches. */
    public double perHour(Job j, int level, double ownerFactor) {
        return j.perHour() * speed(level) * ownerFactor;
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
        List<Double> hours = new ArrayList<>();
        for (Object o : c.getList("skill.hours", NONE.hours)) if (o instanceof Number n) hours.add(n.doubleValue());
        for (int i = 1; i < hours.size(); i++) {
            if (hours.get(i) <= hours.get(i - 1)) problems.add("skill.hours 는 커져야 함 (" + hours + ")");
        }
        if (hours.size() != MAX_LEVEL - 1) problems.add("skill.hours 는 " + (MAX_LEVEL - 1) + "개 (Lv2 ~ Lv10): " + hours.size());
        List<Long> upgrade = new ArrayList<>();
        for (Object o : c.getList("upgrade", NONE.upgrade)) if (o instanceof Number n) upgrade.add(n.longValue());
        if (upgrade.size() != MAX_TIER) problems.add("upgrade 는 " + MAX_TIER + "개 (1강 ~ 4강): " + upgrade.size());
        Map<String, Job> jobs = new LinkedHashMap<>();
        ConfigurationSection js = c.getConfigurationSection("jobs");
        if (js != null) {
            for (String id : js.getKeys(false)) {
                ConfigurationSection j = js.getConfigurationSection(id);
                if (j == null) continue;
                List<Integer> size = new ArrayList<>();
                for (Object o : j.getList("size", List.of())) if (o instanceof Number n) size.add(n.intValue());
                if (size.size() != MAX_TIER + 1) problems.add("jobs." + id + ".size 는 " + (MAX_TIER + 1) + "개 (기본 ~ 4강): " + size.size());
                for (int i = 1; i < size.size(); i++) if (size.get(i) < size.get(i - 1)) problems.add("jobs." + id + ".size 가 줄어듦");
                double per = j.getDouble("per-hour", 0);
                if (per <= 0) problems.add("jobs." + id + ".per-hour 가 0");
                jobs.put(id, new Job(id, j.getString("name", id), j.getString("job", ""), per, j.getString("post", ""), j.getString("bin", ""),
                        j.getLong("price", 0), List.copyOf(size), List.copyOf(j.getStringList("looks"))));
            }
        }
        if (jobs.isEmpty()) problems.add("jobs 가 비어 있음");
        List<String> surnames = c.getStringList("surnames");
        return new HandSpec(c.getLong("hire", NONE.hire), c.getInt("dorm.base", NONE.dormBase), c.getInt("dorm.max", NONE.dormMax),
                c.getLong("dorm.price", NONE.dormPrice), List.copyOf(hours), Math.clamp(c.getDouble("skill.low", NONE.low), 0.05, 1),
                Math.max(0, c.getDouble("owner-bonus", NONE.ownerBonus)), jobs, List.copyOf(upgrade),
                surnames.isEmpty() ? NONE.surnames : List.copyOf(surnames));
    }
}
