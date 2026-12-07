package dev.stsv.economy.license;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 운전면허 (README "운전면허", licenses.yml): a ladder of licences, each letting its holder take the driver's seat of some
 * vehicle 세대 (and named vehicles: the buses, the boats). Holding a rung holds every rung below it. A rung is earned with
 * what the player did with the rung below (sales at a dock with those vehicles, or the bus passengers / the fish they
 * brought in) and their highest job level; the first rung with the 길라잡이 topic about docks and vehicles.
 */
public record LicenseSpec(List<License> ladder) {

    /**
     * What a rung asks (all of it): guide = a 길라잡이 topic finished (null = none); dock = sales at a dock with vehicles of the
     * dockWith 세대 (0 = none), or instead bus passengers carried / fish caught (0 = that way is closed); level = the highest
     * job level.
     */
    public record Need(String guide, int dock, Set<Integer> dockWith, int level, int bus, int fish) {
        static final Need NONE = new Need(null, 0, Set.of(), 0, 0, 0);
    }

    /**
     * 도로주행 시험 (README "운전면허"): with the conditions met, the rung is given only after driving the 시험장 course in a
     * 시험 차 (vehicle, lent for the test) within seconds, hitting a wall at most bumps times; fee is paid each try.
     * Without a course set up the rung comes at once, as before.
     */
    public record Test(String vehicle, long fee, int seconds, int bumps) {}

    public record License(String id, String name, String color, Set<Integer> generations, Set<String> vehicles, Need need, Test test) {
        /** The name in its colour (MiniMessage). */
        public String tag() {
            return "<" + color + ">" + name + "</" + color + ">";
        }
    }

    /** What a player has done so far (all time). */
    public record Progress(boolean guide, double dock, int level, double bus, double fish) {}

    public static final LicenseSpec NONE = new LicenseSpec(List.of());

    public static LicenseSpec parse(ConfigurationSection c, List<String> problems) {
        ConfigurationSection l = c == null ? null : c.getConfigurationSection("licenses");
        if (l == null) return NONE;
        List<License> out = new ArrayList<>();
        Set<Integer> gensSeen = new java.util.HashSet<>();
        Set<String> vehiclesSeen = new java.util.HashSet<>();
        for (String id : l.getKeys(false)) {
            ConfigurationSection s = l.getConfigurationSection(id);
            if (s == null) continue;
            Set<Integer> gens = new LinkedHashSet<>();
            for (Integer g : s.getIntegerList("generations")) {
                if (g < 1 || g > 5) problems.add(id + ": 세대는 1 ~ 5 (" + g + ")");
                else if (!gensSeen.add(g)) problems.add(id + ": " + g + "세대가 두 면허에 있음");
                else gens.add(g);
            }
            Set<String> vehicles = new LinkedHashSet<>();
            for (String v : s.getStringList("vehicles")) {
                String key = v.contains(":") ? v : "stsv:" + v;
                if (!vehiclesSeen.add(key)) problems.add(id + ": " + key + " 이(가) 두 면허에 있음");
                else vehicles.add(key);
            }
            ConfigurationSection n = s.getConfigurationSection("need");
            Need need = Need.NONE;
            if (n != null) {
                Set<Integer> with = new LinkedHashSet<>(n.getIntegerList("dock-with"));
                need = new Need(n.getString("guide"), Math.max(0, n.getInt("dock")), Set.copyOf(with), Math.max(0, n.getInt("level")),
                        Math.max(0, n.getInt("bus")), Math.max(0, n.getInt("fish")));
            }
            ConfigurationSection t = s.getConfigurationSection("test");
            Test test = null;
            if (t != null) {
                String v = t.getString("vehicle");
                if (v == null || v.isBlank()) problems.add(id + ": test.vehicle 없음");
                else test = new Test(v.contains(":") ? v : "stsv:" + v, Math.max(0, t.getLong("fee")), Math.max(20, t.getInt("seconds", 120)),
                        Math.max(0, t.getInt("bumps", 3)));
            }
            out.add(new License(id, s.getString("name", id), s.getString("color", "white"), Set.copyOf(gens), Set.copyOf(vehicles), need, test));
        }
        return new LicenseSpec(List.copyOf(out));
    }

    /** The rung (1-based) a vehicle needs: its own listing first, else its 세대; 0 = no licence (세대 0, fun and event vehicles). */
    public int needed(String itemKey, int generation) {
        for (int i = 0; i < ladder.size(); i++) if (ladder.get(i).vehicles().contains(itemKey)) return i + 1;
        if (generation <= 0) return 0;
        for (int i = 0; i < ladder.size(); i++) if (ladder.get(i).generations().contains(generation)) return i + 1;
        return 0;
    }

    /** A rung, 1-based. */
    public License rung(int n) {
        return ladder.get(n - 1);
    }

    public int size() {
        return ladder.size();
    }

    /** Has this player done what the rung asks? */
    public static boolean met(Need n, Progress p) {
        if (n.guide() != null && !p.guide()) return false;
        if (p.level() < n.level()) return false;
        if (n.dock() <= 0 && n.bus() <= 0 && n.fish() <= 0) return true;
        return (n.dock() > 0 && p.dock() >= n.dock()) || (n.bus() > 0 && p.bus() >= n.bus()) || (n.fish() > 0 && p.fish() >= n.fish());
    }

    /** The stat a sale at a dock with a vehicle of this 세대 counts (core profile stats, all time). */
    public static String dockStat(int generation) {
        return "dock_gen_" + generation;
    }

    /** A player's licence: the rung they hold (0 = none) and when they got each (epoch ms, one per rung). */
    public record Held(int rung, List<Long> since) {
        public static final Held NONE = new Held(0, List.of());

        public static Held decode(String s) {
            if (s == null || s.isBlank()) return NONE;
            try {
                String[] parts = s.split(";", 2);
                int rung = Integer.parseInt(parts[0].trim());
                List<Long> since = new ArrayList<>();
                if (parts.length > 1 && !parts[1].isBlank()) for (String t : parts[1].split(",")) since.add(Long.parseLong(t.trim()));
                return new Held(Math.max(0, rung), List.copyOf(since));
            } catch (NumberFormatException e) {
                return NONE;
            }
        }

        public String encode() {
            StringBuilder b = new StringBuilder().append(rung).append(';');
            for (int i = 0; i < since.size(); i++) b.append(i == 0 ? "" : ",").append(since.get(i));
            return b.toString();
        }

        /** Up to this rung (the ones below it given now too, if they were missing). */
        public Held upTo(int to, long now) {
            if (to <= rung) return this;
            List<Long> s = new ArrayList<>(since);
            while (s.size() < to) s.add(now);
            return new Held(to, List.copyOf(s));
        }
    }
}
