package dev.stsv.economy.contract;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * content/economy/contracts.yml: the goods classes (냉장 · 금고 · 위험물 · 일반), the daily board, the cargo numbers (신선 ·
 * 안정 · 보안), the precious-metal price, escorts, night runs, streaks, what drivers make of a contract, and the 5th-generation
 * trucks' prices (heads, trailer kits). Pure (unit-tested against the shipped file). docs/plans/5세대_최종안.md 4장.
 */
public record ContractSpec(Map<String, GoodsClass> classes, Map<String, Board> boards, int perDay, int atOnce, double over, int wanted,
                           double wantedShare, double wantedBonus, double failPay, Condition condition, Fresh fresh, Stable stable,
                           Security security, Metal metal, Escort escort, Night night, Map<Integer, String> streak, Drivers drivers,
                           Trucks trucks) {

    /** The class of everything no rule takes. */
    public static final String GENERAL = "general";
    /** The three contract classes, in the board's order. */
    public static final List<String> KINDS = List.of("cold", "vault", "hazard");

    /** A rule of a class: a machine's goods (min-base: only those whose shop base is at least this) or one item. */
    public record Rule(String machine, String item, double minBase) {
        boolean matches(String id, String madeBy, double base) {
            if (item != null) return item.equals(id);
            return machine != null && machine.equals(madeBy) && base + 1e-9 >= minBase;
        }
    }

    /** A goods class: its name, the trailer group that carries it, what it takes and what it leaves out. */
    public record GoodsClass(String id, String name, String trailer, List<Rule> include, Set<String> exclude) {
        public boolean takes(String id, String madeBy, double base) {
            if (exclude.contains(id)) return false;
            for (Rule r : include) if (r.matches(id, madeBy, base)) return true;
            return false;
        }
    }

    /** A class's daily board: how many contracts, their target (low, high), their time (minutes), their price factor. */
    public record Board(int count, long low, long high, int minutes, double price, double hardRoad) {}

    /** What the cargo number does to the contract price: best and over, good and over, poor and over, under poor: failed. */
    public record Condition(double best, double bestBonus, double good, double poor, double poorFactor) {}

    public record Fresh(double driving, double standing, double standingAfter, double hot, Set<String> hotBiomes, double cold, Set<String> coldBiomes) {}

    public record Stable(double brakeDrop, double brake, double bump, double fallBlocks, double fall, double speeding, double speed, int cooldown) {}

    public record Security(int min, int max, int night, double from, double to, double walkSeconds, double inspectChance, double doorSeconds,
                           double skip, double leave, double offRoad, double offRoadBlocks, double boxLength, double boxSide, double show, String skin,
                           double boxAhead, double skipAfter) {}

    public record Metal(double min, double max, double start, double step, List<String> industries) {}

    public record Escort(double radius, double share, double bonus, int max, double pay, int perDay) {}

    public record Night(double bonus, long from, long to) {
        public boolean at(long worldTime) {
            long t = Math.floorMod(worldTime, 24000L);
            return from <= to ? t >= from && t < to : t >= from || t < to;
        }
    }

    /** A driver's cargo numbers: base + care x v, and the traits' cuts. */
    public record Drivers(List<String> grades, double[] fresh, double[] secure, double[] stable, double coldCut, double hazardCut) {}

    /** The level a job must be promoted to, the most a player has, another shape's share of its kit, the install's seconds. */
    public record Trucks(int level, int max, double reshape, int installSeconds) {}

    public GoodsClass cls(String id) {
        return classes.get(id);
    }

    // ------------------------------------------------------------------------------------------

    public static ContractSpec parse(ConfigurationSection c, List<String> problems) {
        Map<String, GoodsClass> classes = new LinkedHashMap<>();
        ConfigurationSection cs = c.getConfigurationSection("classes");
        if (cs != null) {
            for (String id : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(id);
                if (s == null) continue;
                List<Rule> rules = new ArrayList<>();
                for (Map<?, ?> m : s.getMapList("include")) {
                    Object machine = m.get("machine"), item = m.get("item"), min = m.get("min-base");
                    if (machine == null && item == null) {
                        problems.add("classes." + id + ".include: machine 이나 item 이 있어야 함");
                        continue;
                    }
                    rules.add(new Rule(machine == null ? null : machine.toString(), item == null ? null : item.toString(),
                            min instanceof Number n ? n.doubleValue() : 0));
                }
                classes.put(id, new GoodsClass(id, s.getString("name", id), s.getString("trailer", id), List.copyOf(rules),
                        Set.copyOf(s.getStringList("exclude"))));
            }
        }
        for (String k : KINDS) if (!classes.containsKey(k)) problems.add("classes." + k + " 이 없음");

        Map<String, Board> boards = new LinkedHashMap<>();
        ConfigurationSection b = c.getConfigurationSection("board");
        for (String k : KINDS) {
            ConfigurationSection s = b == null ? null : b.getConfigurationSection(k);
            if (s == null) {
                problems.add("board." + k + " 이 없음");
                boards.put(k, new Board(0, 100000, 100000, 60, 1, 1));
                continue;
            }
            List<Long> t = s.getLongList("target");
            long lo = t.size() == 2 ? t.get(0) : 100000, hi = t.size() == 2 ? t.get(1) : lo;
            if (hi < lo) {
                problems.add("board." + k + ".target 은 [작은, 큰]");
                hi = lo;
            }
            boards.put(k, new Board(Math.max(0, s.getInt("count")), lo, hi, Math.max(1, s.getInt("minutes", 60)), s.getDouble("price", 1),
                    s.getDouble("hard-road", 1)));
        }
        ConfigurationSection co = c.getConfigurationSection("condition");
        Condition condition = new Condition(d(co, "best", 0.95), d(co, "best-bonus", 1.05), d(co, "good", 0.80), d(co, "poor", 0.60),
                d(co, "poor-factor", 0.8));
        ConfigurationSection f = c.getConfigurationSection("fresh");
        Fresh fresh = new Fresh(d(f, "driving", 0.006), d(f, "standing", 0.012), d(f, "standing-after", 300), d(f, "hot.factor", 1.5),
                set(f, "hot.biomes"), d(f, "cold.factor", 0.5), set(f, "cold.biomes"));
        ConfigurationSection st = c.getConfigurationSection("stable");
        Stable stable = new Stable(d(st, "brake-drop", 6), d(st, "brake", 0.02), d(st, "bump", 0.05), d(st, "fall-blocks", 1.5), d(st, "fall", 0.08),
                d(st, "speeding", 12), d(st, "speed", 0.005), st == null ? 20 : st.getInt("cooldown", 20));
        ConfigurationSection se = c.getConfigurationSection("security");
        List<Integer> cp = se == null ? List.of() : se.getIntegerList("checkpoints");
        List<Double> box = se == null ? List.of() : se.getDoubleList("box");
        Security security = new Security(cp.size() == 2 ? cp.get(0) : 2, cp.size() == 2 ? cp.get(1) : 4, se == null ? 1 : se.getInt("night", 1),
                d(se, "from", 0.15), d(se, "to", 0.85), d(se, "walk-seconds", 6), d(se, "inspect-chance", 1 / 3.0), d(se, "door-seconds", 8),
                d(se, "skip", 0.2), d(se, "leave", 0.1), d(se, "off-road", 0.1), d(se, "off-road-blocks", 300), box.size() >= 2 ? box.get(0) : 8,
                box.size() == 3 ? box.get(2) : box.size() == 2 ? box.get(1) : 4.5, d(se, "show", 64), se == null ? null : se.getString("skin"),
                box.size() == 3 ? box.get(1) : 3, d(se, "skip-after", 12));
        if (security.min() < 1 || security.max() < security.min()) problems.add("security.checkpoints 는 [최소, 최대] (1 이상)");
        ConfigurationSection me = c.getConfigurationSection("metal");
        Metal metal = new Metal(d(me, "min", 0.85), d(me, "max", 1.30), d(me, "start", 1.0), d(me, "step", 0.08),
                me == null ? List.of("mining", "steel") : me.getStringList("industries"));
        ConfigurationSection es = c.getConfigurationSection("escort");
        Escort escort = new Escort(d(es, "radius", 40), d(es, "share", 0.7), d(es, "bonus", 0.05), es == null ? 3 : es.getInt("max", 3),
                d(es, "pay", 0.03), es == null ? 3 : es.getInt("per-day", 3));
        ConfigurationSection ni = c.getConfigurationSection("night");
        List<Long> nt = ni == null ? List.of() : ni.getLongList("time");
        Night night = new Night(d(ni, "bonus", 0.15), nt.size() == 2 ? nt.get(0) : 13000, nt.size() == 2 ? nt.get(1) : 23000);
        Map<Integer, String> streak = new TreeMap<>();
        ConfigurationSection sk = c.getConfigurationSection("streak");
        if (sk != null) for (String k : sk.getKeys(false)) {
            try {
                streak.put(Integer.parseInt(k), sk.getString(k));
            } catch (NumberFormatException e) {
                problems.add("streak." + k + ": 숫자가 아님");
            }
        }
        ConfigurationSection dr = c.getConfigurationSection("driver");
        Drivers drivers = new Drivers(dr == null ? List.of("A", "S") : dr.getStringList("grades"), pair(dr, "fresh", 0.88, 0.10),
                pair(dr, "secure", 0.90, 0.10), pair(dr, "stable", 0.85, 0.13), d(dr, "cold-cut", 0.5), d(dr, "hazard-cut", 0.6));
        ConfigurationSection tr = c.getConfigurationSection("trucks");
        Trucks trucks = new Trucks(tr == null ? 40 : tr.getInt("require-level", 40), tr == null ? 3 : tr.getInt("max", 3), d(tr, "reshape", 0.2),
                tr == null ? 30 : tr.getInt("install-seconds", 30));
        return new ContractSpec(java.util.Collections.unmodifiableMap(classes), Map.copyOf(boards), Math.max(1, b == null ? 3 : b.getInt("per-day", 3)),
                Math.max(1, b == null ? 1 : b.getInt("at-once", 1)), b == null ? 1.2 : b.getDouble("over", 1.2), Math.max(1, b == null ? 2 : b.getInt("wanted", 2)),
                b == null ? 0.3 : b.getDouble("wanted-share", 0.3), b == null ? 0.1 : b.getDouble("wanted-bonus", 0.1),
                b == null ? 0.5 : b.getDouble("fail-pay", 0.5), condition, fresh, stable, security, metal, escort, night, Map.copyOf(streak), drivers, trucks);
    }

    private static double d(ConfigurationSection s, String k, double def) {
        return s == null ? def : s.getDouble(k, def);
    }

    private static Set<String> set(ConfigurationSection s, String k) {
        if (s == null) return Set.of();
        List<String> out = new ArrayList<>();
        for (String v : s.getStringList(k)) out.add(v.toLowerCase(Locale.ROOT));
        return Set.copyOf(out);
    }

    private static double[] pair(ConfigurationSection s, String k, double a, double b) {
        if (s == null) return new double[]{a, b};
        List<Double> l = s.getDoubleList(k);
        return l.size() == 2 ? new double[]{l.get(0), l.get(1)} : new double[]{a, b};
    }
}
