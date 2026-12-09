package dev.stsv.economy.staff;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * factory.yml staff (README "회사 · 공장" 직원): what the best of each stat on a shift does at a line, the hire and the dorm,
 * how a new worker's stats are rolled, the faces and surnames. No Bukkit types beyond reading: unit-tested.
 *
 * @param speed   속도 1 = the line's steps this much sooner
 * @param care    꼼꼼함 1 = this much more chance of green per batch
 * @param max     the green chance never goes past this
 * @param luxury  행운 1 = this chance per pallet that it comes out 명품
 * @param hire    a 고용 공고's price
 * @param lo      a stat rolls between lo and hi ...
 * @param power   ... as lo + (hi - lo) × r^power (above 1: high ones are rare)
 */
public record StaffSpec(double speed, double care, double max, double luxury, long hire, int dormBase, int dormMax, long dormPrice,
                        double lo, double hi, double power, Map<String, Face> faces, List<String> surnames, List<Title> titles) {

    /** The word before the surname for a worker whose three stats average at least min (factory.yml staff.titles). */
    public record Title(double min, String label) {}

    /** A face: the skin (a texture key, " slim" after it for the slim model) and the word before the surname. */
    public record Face(String id, String skin, String label) {}

    public static final StaffSpec NONE = new StaffSpec(0.30, 0.25, 0.95, 0.01, 150_000, 3, 8, 500_000, 0.1, 1.0, 2.0,
            Map.of("worker", new Face("worker", null, "직원")), List.of("김"), List.of(new Title(0, "직원")));

    public static StaffSpec parse(ConfigurationSection c, List<String> problems) {
        if (c == null) return NONE;
        Map<String, Face> faces = new LinkedHashMap<>();
        ConfigurationSection f = c.getConfigurationSection("faces");
        if (f != null) {
            for (String id : f.getKeys(false)) {
                ConfigurationSection one = f.getConfigurationSection(id);
                if (one == null) continue;
                faces.put(id, new Face(id, one.getString("skin"), one.getString("label", "직원")));
            }
        }
        if (faces.isEmpty()) {
            problems.add("staff.faces 가 비었음");
            faces = NONE.faces;
        }
        List<String> surnames = new ArrayList<>(c.getStringList("surnames"));
        if (surnames.isEmpty()) surnames = NONE.surnames;
        List<Title> titles = new ArrayList<>();
        ConfigurationSection t = c.getConfigurationSection("titles");
        if (t != null) for (String label : t.getKeys(false)) titles.add(new Title(t.getDouble(label), label));
        titles.sort(java.util.Comparator.comparingDouble(Title::min));
        if (titles.isEmpty()) titles = NONE.titles;
        else if (titles.getFirst().min() > 0) problems.add("staff.titles: 가장 낮은 칭호는 0 부터");
        double lo = Math.clamp(c.getDouble("roll.lo", NONE.lo), 0, 1), hi = Math.clamp(c.getDouble("roll.hi", NONE.hi), lo, 1);
        return new StaffSpec(Math.clamp(c.getDouble("speed", NONE.speed), 0, 0.9), c.getDouble("care", NONE.care),
                c.getDouble("max", NONE.max), Math.clamp(c.getDouble("luxury", NONE.luxury), 0, 1), Math.max(0, c.getLong("hire", NONE.hire)),
                Math.max(1, c.getInt("dorm.base", NONE.dormBase)), Math.max(1, c.getInt("dorm.max", NONE.dormMax)),
                Math.max(0, c.getLong("dorm.price", NONE.dormPrice)), lo, hi, Math.max(0.1, c.getDouble("roll.power", NONE.power)), faces, surnames, List.copyOf(titles));
    }

    /** The title for these stats {속도, 꼼꼼함, 행운}: their average picks it (better workers, bigger names). */
    public String title(double[] stats) {
        double avg = (stats[0] + stats[1] + stats[2]) / 3;
        String out = titles.getFirst().label();
        for (Title x : titles) if (avg + 1e-9 >= x.min()) out = x.label();
        return out;
    }

    /** One stat of a new worker from a uniform r in [0, 1). */
    public double roll(double r) {
        return round(lo + (hi - lo) * Math.pow(Math.clamp(r, 0, 1), power));
    }

    /** The chance that a new worker has a stat at least v (for the 고용 공고's odds). */
    public double atLeast(double v) {
        if (v <= lo) return 1;
        if (v > hi) return 0;
        return 1 - Math.pow((v - lo) / (hi - lo), 1 / power);
    }

    /**
     * A 기사 from before 3.173.0 as a worker: each stat (driving = 속도) plus what its 교육 and level gave at a line
     * (2%p a step, 0.3%p a level past 1), at most 1.
     */
    public static double[] fold(double driving, double care, double luck, int edu, double xp) {
        double plus = 0.02 * Math.max(0, edu) + 0.003 * (level(xp) - 1);
        return new double[]{round(Math.min(1, driving + plus)), round(Math.min(1, care + plus)), round(Math.min(1, luck + plus))};
    }

    /** An old 기사's level (1 ~ 30): Lv n from 10 × (n − 1)² experience. */
    static int level(double xp) {
        return (int) Math.min(30, Math.floor(Math.sqrt(Math.max(0, xp) / 10.0)) + 1);
    }

    /** Two decimals: what a card shows is what there is. */
    static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    /** What the best of each stat on a shift does: {steps sooner, green chance added, 명품 chance}, as fractions. */
    public double[] effects(double[] best) {
        return new double[]{best[0] * speed, best[1] * care, best[2] * luxury};
    }
}
