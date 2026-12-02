package dev.stsv.economy.contract;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * content/economy/contracts.yml: the goods classes (냉장 · 금고 · 위험물 · 일반), the board (how many stay open, what a
 * contract pays and how long it has), the server runs, the precious-metal price, the vault streak's titles, what a 전문
 * driver adds, and the 5th-generation trucks' prices (heads, trailer kits). Pure (unit-tested against the shipped file).
 */
public record ContractSpec(Map<String, GoodsClass> classes, Map<String, Board> boards, int open, int wanted, double wantedBonus, long minLoad,
                           Server server, Metal metal, Map<Integer, String> streak, Drivers drivers, Trucks trucks) {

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

    /**
     * A class's contracts: their time (minutes, from taking one), the share of the shop base price they pay (drawn evenly
     * between low and high), and how much of the precious-metal price's distance from 1.0 goes on top (금고: 0.3).
     */
    public record Board(int minutes, double rateLow, double rateHigh, double metal) {}

    /**
     * 서버 화물 contracts: the chance a new contract is one, its fare (drawn evenly between low and high, rounded to step),
     * the share of it paid after its time, and the crates put in the bed (the item, how many).
     */
    public record Server(double chance, long fareLow, long fareHigh, long fareStep, double late, String crate, int crates) {}

    public record Metal(double min, double max, double start, double step, List<String> industries) {}

    /** The driver grades that take a contract load, and the share more a 냉장 · 금고 · 위험물 전문 adds on their class (a weak one half). */
    public record Drivers(List<String> grades, double specialist) {}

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
                boards.put(k, new Board(60, 0.8, 0.8, 0));
                continue;
            }
            List<Double> r = s.getDoubleList("rate");
            double lo = r.size() == 2 ? r.get(0) : 0.8, hi = r.size() == 2 ? r.get(1) : lo;
            if (r.size() != 2 || hi < lo || lo <= 0) {
                problems.add("board." + k + ".rate 는 [작은, 큰]");
                hi = lo;
            }
            boards.put(k, new Board(Math.max(1, s.getInt("minutes", 60)), lo, hi, s.getDouble("metal", 0)));
        }
        ConfigurationSection sv = c.getConfigurationSection("server");
        List<Long> fare = sv == null ? List.of() : sv.getLongList("fare");
        long fareLo = fare.size() == 2 ? fare.get(0) : 150000, fareHi = fare.size() == 2 ? fare.get(1) : fareLo;
        if (fareHi < fareLo) {
            problems.add("server.fare 는 [작은, 큰]");
            fareHi = fareLo;
        }
        Server server = new Server(Math.clamp(d(sv, "chance", 1 / 7.0), 0, 1), fareLo, fareHi, Math.max(1, sv == null ? 1000 : sv.getLong("fare-step", 1000)),
                Math.clamp(d(sv, "late", 0.5), 0, 1), sv == null ? "economy:freight_crate" : sv.getString("crate", "economy:freight_crate"),
                Math.clamp(sv == null ? 12 : sv.getInt("crates", 12), 1, 64));
        ConfigurationSection me = c.getConfigurationSection("metal");
        Metal metal = new Metal(d(me, "min", 0.96), d(me, "max", 1.30), d(me, "start", 1.0), d(me, "step", 0.08),
                me == null ? List.of("mining", "steel") : me.getStringList("industries"));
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
        Drivers drivers = new Drivers(dr == null ? List.of("A", "S") : dr.getStringList("grades"), d(dr, "specialist", 0.06));
        ConfigurationSection tr = c.getConfigurationSection("trucks");
        Trucks trucks = new Trucks(tr == null ? 40 : tr.getInt("require-level", 40), tr == null ? 3 : tr.getInt("max", 3), d(tr, "reshape", 0.2),
                tr == null ? 30 : tr.getInt("install-seconds", 30));
        return new ContractSpec(java.util.Collections.unmodifiableMap(classes), Map.copyOf(boards), Math.max(1, b == null ? 4 : b.getInt("open", 4)),
                Math.max(1, b == null ? 2 : b.getInt("wanted", 2)), b == null ? 0.05 : b.getDouble("wanted-bonus", 0.05),
                Math.max(0, b == null ? 200000 : b.getLong("min-load", 200000)), server, metal, Map.copyOf(streak), drivers, trucks);
    }

    private static double d(ConfigurationSection s, String k, double def) {
        return s == null ? def : s.getDouble(k, def);
    }
}
