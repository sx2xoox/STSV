package dev.stsv.economy.driver;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.random.RandomGenerator;

/**
 * contents/economy/drivers.yml: grades, the vehicles' pay and time curves, education, levels, traits, the dorm, the hire.
 * Pure data and arithmetic (unit-tested). docs/plans/5세대_최종안.md 1장.
 *
 * <p>A driver's share of what driving it yourself pays ({@link #ratio}) and the time it takes ({@link #timeMultiplier}) are
 * set by the vehicle's generation, not by the driver: a driver has no generation. There is no cap on the share.
 */
public record DriverSpec(long hirePrice, int dormBase, int dormMax, long dormPrice, Map<String, Grade> grades, Map<Integer, Vehicle> vehicles,
                         double timeFloor, double handlingMinutes, double longHaul, int nightFrom, int nightTo, Luck luck, int maxLevel,
                         double curve, double xpBase, double xpPer1000, String book, String charm, int dropFrom, List<Step> steps,
                         NavigableMap<Integer, Integer> levelCaps, int refines, long refineCost, List<Integer> refineBooks, long retrainCost,
                         double retrainStep, double fireRefund, Map<String, Trait> traits, Map<String, Face> faces, Map<String, String> faceTraits,
                         List<String> randomFaces, List<String> surnames) {

    /** The three abilities, as stored and named. */
    public static final List<String> STATS = List.of("driving", "care", "luck");

    /**
     * A grade: how often a hire draws it (weight, %), the range its three stats are rolled in, what one education step adds
     * (ratio: of the share on a 5th-generation vehicle; time: off the time), its cost multiplier, how many traits (weak:
     * of them at half effect), and whether a hire is announced to the server.
     */
    public record Grade(String id, int index, String name, String color, double weight, double lo, double hi, double ratioStep, double timeStep,
                        double cost, int traits, int weak, boolean announce) {

        /** A stat rolled in this grade's range (u in [0, 1)). */
        public double roll(double u) {
            return lo + (hi - lo) * Math.clamp(u, 0, 1);
        }

        /** The middle of its range. */
        public double mid() {
            return (lo + hi) / 2;
        }
    }

    /** A vehicle generation's curve: share = base + care x 꼼꼼함 + edu x step x 교육; time = (time - drive x 운전) x ...; dispatch slots. */
    public record Vehicle(int generation, double base, double care, double edu, double time, double drive, int slots) {}

    /** 운: chance of a pay bonus (a + b x v) and its size, chance of an early arrival and how much earlier. */
    public record Luck(double payA, double payB, double pay, double earlyA, double earlyB, double early) {
        public double payChance(double v) {
            return payA + payB * v;
        }

        public double earlyChance(double v) {
            return earlyA + earlyB * v;
        }
    }

    public record Step(long cost, int books, double chance) {}

    /** A driver's face: its skin (a texture key, " slim" after it for the slim model) and the word before its surname. */
    public record Face(String id, String skin, String label) {}

    /** The old default labels (the hired were 기사 then): a name made with one of them is renamed when it is loaded. */
    private static final List<String> OLD_LABELS = List.of("트럭 기사", "신입 기사", "위험물 기사", "기사");

    /**
     * A name hired under the old labels ("트럭 기사 김씨") with today's label of its face ("운송 담당 김씨"), or the name as it
     * is. label = the face's label now (null = the face is gone: "직원").
     */
    public static String renamed(String name, String label) {
        if (name == null) return null;
        for (String old : OLD_LABELS) {
            if (!name.startsWith(old + " ")) continue;
            String now = label == null || label.contains("기사") ? "직원" : label;
            return now + name.substring(old.length());
        }
        return name;
    }

    /**
     * The face for a new driver with these traits: the first of face-traits (in its order) whose trait it has, else one of
     * random-faces (u in [0, 1)). null when there are no faces.
     */
    public Face face(List<Pick> picks, double u) {
        for (Map.Entry<String, String> e : faceTraits.entrySet()) {
            if (picks.stream().anyMatch(p -> p.id().equals(e.getKey())) && faces.containsKey(e.getValue())) return faces.get(e.getValue());
        }
        if (randomFaces.isEmpty()) return faces.isEmpty() ? null : faces.values().iterator().next();
        String id = randomFaces.get(Math.min(randomFaces.size() - 1, (int) Math.floor(Math.clamp(u, 0, 0.999999) * randomFaces.size())));
        return faces.get(id);
    }

    /**
     * A trait: its effects (time, time-long, time-night, pay, xp, books, luck, stats) as fractions; inactive ones are never
     * drawn. Its desc is a template: {v}, {v2} ... = the numbers in `shown` as percents ("8", "7.5"), {n}, {n2} ... = the
     * same as they are ("0.2"); a weak trait shows them halved (or its own weak-desc when it has one). A desc without
     * placeholders is shown as it is.
     */
    public record Trait(String id, String name, double weight, boolean active, String desc, String weakDesc, List<Double> shown,
                        Map<String, Double> effects) {

        /** What it does in words, with the numbers a strong or a weak (half) one has. */
        public String describe(boolean weak) {
            String out = weak && !weakDesc.isEmpty() ? weakDesc : desc;
            for (int i = shown.size() - 1; i >= 0; i--) {
                double v = weak ? shown.get(i) / 2 : shown.get(i);
                String n = i == 0 ? "" : String.valueOf(i + 1);
                out = out.replace("{v" + n + "}", number(v * 100)).replace("{n" + n + "}", number(v));
            }
            return out;
        }

        /** "8", "7.5", "0.05": at most three decimals, none it does not need. */
        static String number(double v) {
            String s = java.math.BigDecimal.valueOf(Math.round(v * 1000) / 1000.0).stripTrailingZeros().toPlainString();
            return s.equals("-0") ? "0" : s;
        }
    }

    /** A driver's trait: its id, and whether it is a weak one (half effect, an A's second trait). Stored as "id" or "~id". */
    public record Pick(String id, boolean weak) {
        public static Pick of(String s) {
            return s.startsWith("~") ? new Pick(s.substring(1), true) : new Pick(s, false);
        }

        public String code() {
            return weak ? "~" + id : id;
        }
    }

    // ---- the stats a driver works with

    /**
     * A driver's three stats as they work: rolled, plus their traits' stat bonuses (행운아: luck, 베테랑: all three; a weak
     * trait half), the larger of two bonuses on one stat (never both), each at most 1.
     */
    public double[] effective(double driving, double care, double luck, List<Pick> picks) {
        double all = effect(picks, "stats"), lucky = effect(picks, "luck");
        return new double[]{Math.min(1, driving + all), Math.min(1, care + all), Math.min(1, luck + Math.max(all, lucky))};
    }

    /** The largest amount of one effect among these traits (a weak one counts half); 0 = none. */
    public double effect(List<Pick> picks, String effect) {
        double best = 0;
        for (Pick p : picks) {
            Trait t = traits.get(p.id());
            if (t == null || !t.active()) continue;
            Double v = t.effects().get(effect);
            if (v != null) best = Math.max(best, p.weak() ? v / 2 : v);
        }
        return best;
    }

    public boolean has(List<Pick> picks, String effect) {
        return effect(picks, effect) > 0;
    }

    // ---- share and time

    /** Whether a driver can take a vehicle of this generation (1 ~ 3 and boats: none). */
    public boolean drives(int generation) {
        return vehicles.containsKey(generation);
    }

    /**
     * The share of what driving it yourself pays: base + care x 꼼꼼함 + edu x the grade's step x education. No cap: a
     * well-trained S on a 5th-generation vehicle passes 100%.
     */
    public double ratio(int generation, Grade g, double care, int edu) {
        Vehicle v = vehicles.get(generation);
        if (v == null) return 0;
        return v.base() + v.care() * care + v.edu() * g.ratioStep() * edu;
    }

    /** The time against driving it yourself, before traits and luck: (time - drive x 운전) x (1 - the grade's time step x education). */
    public double baseTime(int generation, Grade g, double driving, int edu) {
        Vehicle v = vehicles.get(generation);
        if (v == null) return 1;
        return (v.time() - v.drive() * driving) * (1 - g.timeStep() * edu);
    }

    /** How much of its time a run loses going from one education step to another (0.03 = 3% shorter), the floor minded. */
    public double eduTimeCut(int generation, Grade g, double driving, int from, int to) {
        double now = Math.max(timeFloor, baseTime(generation, g, driving, from)), next = Math.max(timeFloor, baseTime(generation, g, driving, to));
        return now <= 0 ? 0 : Math.max(0, 1 - next / now);
    }

    /**
     * The time multiplier of one run: {@link #baseTime}, less the largest of the time effects that apply (레이서 always,
     * 장거리 past {@link #longHaul}, 올빼미 at night, an early arrival by luck), never under {@link #timeFloor}.
     */
    public double timeMultiplier(int generation, Grade g, double driving, int edu, List<Pick> picks, double straight, boolean night, boolean early) {
        double cut = effect(picks, "time");
        if (straight > longHaul) cut = Math.max(cut, effect(picks, "time-long"));
        if (night) cut = Math.max(cut, effect(picks, "time-night"));
        if (early) cut = Math.max(cut, luck.early());
        return Math.max(timeFloor, baseTime(generation, g, driving, edu) * (1 - cut));
    }

    /** Whether a world time (ticks, 0 ~ 23999) is night for 올빼미. */
    public boolean night(long worldTime) {
        long t = Math.floorMod(worldTime, 24000L);
        return nightFrom <= nightTo ? t >= nightFrom && t < nightTo : t >= nightFrom || t < nightTo;
    }

    /** What the owner gets of a sale's dock pay: the share, then the larger of 흥정꾼 and a lucky bonus (never both). */
    public double payFactor(int generation, Grade g, double care, int edu, List<Pick> picks, boolean luckyPay) {
        return payFactor(ratio(generation, g, care, edu), picks, luckyPay);
    }

    /** The same from a share worked out before (when the run left). */
    public double payFactor(double ratio, List<Pick> picks, boolean luckyPay) {
        double bonus = effect(picks, "pay");
        if (luckyPay) bonus = Math.max(bonus, luck.pay());
        return ratio * (1 + bonus);
    }

    /** The owner's money: the dock's pay (as driving it there yourself, without your own 장신구) x the factor, rounded. */
    public static long share(long dockPay, double factor) {
        return Math.max(0, Math.round(dockPay * factor));
    }

    /** Driving it yourself there and back (ms): the straight way twice at the vehicle's top speed (blocks/s), plus the handling. */
    public long roundTripMillis(double straight, double speed) {
        double s = Math.max(0.5, speed);
        return Math.round((straight * 2 / s + handlingMinutes * 60) * 1000);
    }

    /** A run's length (ms): the round trip x the time multiplier. Its sale is at half of it. */
    public static long runMillis(long roundTrip, double timeMultiplier) {
        return Math.max(1000, Math.round(roundTrip * timeMultiplier));
    }

    /**
     * How many runs of this generation an owner may have out at once. 5th: one per semi truck owned, at most its slots and
     * never under one (탑차 · 트랙터 are 5th-generation vehicles without being semi trucks: they share that one).
     */
    public int slots(int generation, int semis) {
        Vehicle v = vehicles.get(generation);
        if (v == null) return 0;
        return generation >= 5 ? Math.min(v.slots(), Math.max(1, semis)) : v.slots();
    }

    /** The slot group a generation's runs are counted in: 5 (대형 트럭 and the other 5th-generation vehicles) or 4. */
    public static int slotGroup(int generation) {
        return generation >= 5 ? 5 : 4;
    }

    /**
     * How many more runs an owner may send with the vehicles they can use: the 4th-generation slots left, plus the 5th's
     * when they have such a vehicle (out4, out5: their runs out or leaving now).
     */
    public int freeSlots(boolean hasFifth, int semis, int out4, int out5) {
        int free = Math.max(0, slots(4, 0) - out4);
        if (hasFifth) free += Math.max(0, slots(5, semis) - out5);
        return free;
    }

    /** The level that lets a driver be educated to this step (the first level-cap reaching it); 0 when none does. */
    public int levelForEdu(int to) {
        for (Map.Entry<Integer, Integer> e : levelCaps.entrySet()) if (e.getValue() >= to) return e.getKey();
        return 0;
    }

    /** The next level that lets a driver be educated further than this one does: {level, its cap}, or null at the last. */
    public int[] nextCap(int level) {
        int now = eduCap(level);
        for (Map.Entry<Integer, Integer> e : levelCaps.tailMap(level, false).entrySet()) {
            if (e.getValue() > now) return new int[]{e.getKey(), e.getValue()};
        }
        return null;
    }

    // ---- levels, books

    /** Cumulative experience a level needs: curve x (n-1)². */
    public double xpFor(int level) {
        int n = Math.max(1, Math.min(level, maxLevel)) - 1;
        return curve * n * n;
    }

    public int levelFor(double xp) {
        int lv = 1;
        while (lv < maxLevel && xp >= xpFor(lv + 1)) lv++;
        return lv;
    }

    /** How far this level lets a driver be educated. */
    public int eduCap(int level) {
        Map.Entry<Integer, Integer> e = levelCaps.floorEntry(level);
        return e == null ? 0 : e.getValue();
    }

    /** Experience for one run: xp-base + xp-per-1000 per 1,000 blocks of the straight way, + 성실. */
    public double xpFor(double straight, List<Pick> picks) {
        return (xpBase + xpPer1000 * straight / 1000) * (1 + effect(picks, "xp"));
    }

    /**
     * 교본 for one run: 1, +1 with chance v, +1 with chance v/2 (u1, u2 in [0, 1)); 성실 + its share (the fraction a chance
     * of one more, u3).
     */
    public int books(double luckV, List<Pick> picks, double u1, double u2, double u3) {
        int n = 1;
        if (u1 < luckV) n++;
        if (u2 < luckV / 2) n++;
        double more = n * effect(picks, "books");
        int whole = (int) Math.floor(more);
        if (u3 < more - whole) whole++;
        return n + whole;
    }

    // ---- costs

    public long eduCost(Grade g, int to) {
        return Math.round(steps.get(to - 1).cost() * g.cost());
    }

    public int eduBooks(int to) {
        return steps.get(to - 1).books();
    }

    public double eduChance(int to) {
        return steps.get(to - 1).chance();
    }

    public long refineCost(Grade g) {
        return Math.round(refineCost * g.cost());
    }

    /** 교본 for the (done + 1)th 연수. */
    public int refineBooks(int done) {
        if (refineBooks.isEmpty()) return 0;
        return refineBooks.get(Math.min(done, refineBooks.size() - 1));
    }

    /** 재교육 after `done` of them on this driver: the grade's share, + step each time. */
    public long retrainCost(Grade g, int done) {
        return Math.round(retrainCost * g.cost() * Math.pow(1 + retrainStep, done));
    }

    // ---- drawing a driver

    /** A grade drawn by the hire weights (u in [0, 1)). */
    public Grade draw(double u) {
        double sum = 0;
        for (Grade g : grades.values()) sum += g.weight();
        double at = u * sum, acc = 0;
        for (Grade g : grades.values()) {
            acc += g.weight();
            if (at < acc) return g;
        }
        return grades.values().iterator().next();
    }

    /** The grade's traits: its count drawn without repeats from the active ones, the last `weak` of them weak. */
    public List<Pick> drawTraits(Grade g, RandomGenerator r) {
        List<Pick> out = new ArrayList<>();
        for (int i = 0; i < g.traits(); i++) {
            String id = drawTrait(out, r);
            if (id == null) break;
            out.add(new Pick(id, i >= g.traits() - g.weak()));
        }
        return out;
    }

    /** One active trait not among these (by weight), or null when none is left. */
    public String drawTrait(List<Pick> have, RandomGenerator r) {
        List<Trait> pool = new ArrayList<>();
        double sum = 0;
        for (Trait t : traits.values()) {
            if (!t.active() || t.weight() <= 0 || have.stream().anyMatch(p -> p.id().equals(t.id()))) continue;
            pool.add(t);
            sum += t.weight();
        }
        if (pool.isEmpty()) return null;
        double at = r.nextDouble() * sum, acc = 0;
        for (Trait t : pool) {
            acc += t.weight();
            if (at < acc) return t.id();
        }
        return pool.getLast().id();
    }

    // ---- parse

    public static DriverSpec parse(ConfigurationSection c, List<String> problems) {
        Map<String, Grade> grades = new LinkedHashMap<>();
        ConfigurationSection gs = c.getConfigurationSection("grades");
        int i = 0;
        if (gs != null) for (String id : gs.getKeys(false)) {
            ConfigurationSection g = gs.getConfigurationSection(id);
            List<Double> r = g.getDoubleList("range");
            if (r.size() != 2 || r.get(0) > r.get(1)) problems.add("grades." + id + ".range: [lo, hi]");
            Grade gr = new Grade(id, i++, g.getString("name", id), g.getString("color", "#ffffff"), g.getDouble("weight"),
                    r.size() > 0 ? r.get(0) : 0, r.size() > 1 ? r.get(1) : 1, g.getDouble("ratio-step"), g.getDouble("time-step"),
                    g.getDouble("cost", 1), g.getInt("traits", 1), g.getInt("weak", 0), g.getBoolean("announce"));
            if (gr.weight() <= 0) problems.add("grades." + id + ".weight 는 0보다 커야 함");
            if (gr.weak() > gr.traits()) problems.add("grades." + id + ".weak 는 traits 이하");
            grades.put(id, gr);
        }
        if (grades.isEmpty()) problems.add("grades 가 비어 있음");
        Map<Integer, Vehicle> vehicles = new TreeMap<>();
        ConfigurationSection vs = c.getConfigurationSection("vehicles");
        if (vs != null) for (String k : vs.getKeys(false)) {
            ConfigurationSection v = vs.getConfigurationSection(k);
            int gen;
            try {
                gen = Integer.parseInt(k.trim());
            } catch (NumberFormatException e) {
                problems.add("vehicles." + k + ": 세대는 숫자");
                continue;
            }
            vehicles.put(gen, new Vehicle(gen, v.getDouble("base"), v.getDouble("care"), v.getDouble("edu", 1), v.getDouble("time", 1),
                    v.getDouble("drive"), v.getInt("slots", 1)));
        }
        if (vehicles.isEmpty()) problems.add("vehicles 가 비어 있음");
        List<Step> steps = new ArrayList<>();
        for (Map<?, ?> m : c.getMapList("education.steps")) steps.add(new Step((long) d(m.get("cost")), (int) d(m.get("books")), d(m.get("chance"))));
        if (steps.isEmpty()) problems.add("education.steps 가 비어 있음");
        for (Step s : steps) if (s.chance() <= 0 || s.chance() > 1) problems.add("education.steps.chance 는 0 ~ 1");
        NavigableMap<Integer, Integer> caps = new TreeMap<>();
        ConfigurationSection lc = c.getConfigurationSection("education.level-caps");
        if (lc != null) for (String k : lc.getKeys(false)) caps.put(Integer.parseInt(k.trim()), lc.getInt(k));
        Map<String, Trait> traits = new LinkedHashMap<>();
        ConfigurationSection ts = c.getConfigurationSection("traits");
        List<String> kinds = List.of("time", "time-long", "time-night", "pay", "xp", "books", "luck", "stats");
        if (ts != null) for (String id : ts.getKeys(false)) {
            ConfigurationSection t = ts.getConfigurationSection(id);
            Map<String, Double> effects = new LinkedHashMap<>();
            ConfigurationSection es = t.getConfigurationSection("effects");
            if (es != null) for (String k : es.getKeys(false)) {
                if (!kinds.contains(k)) problems.add("traits." + id + ".effects." + k + ": 모르는 효과");
                effects.put(k, es.getDouble(k));
            }
            // the numbers its desc shows: desc-values when given (an effect kept elsewhere: contracts.yml), else its effects in order
            List<Double> shown = t.contains("desc-values") ? t.getDoubleList("desc-values") : new ArrayList<>(effects.values());
            traits.put(id, new Trait(id, t.getString("name", id), t.getDouble("weight", 1), t.getBoolean("active", true), t.getString("desc", ""),
                    t.getString("weak-desc", ""), List.copyOf(shown), java.util.Collections.unmodifiableMap(effects)));
        }
        if (traits.values().stream().filter(Trait::active).count() < 3) problems.add("traits: 뽑을 수 있는 특성이 너무 적음");
        List<Integer> night = c.getIntegerList("night");
        ConfigurationSection l = c.getConfigurationSection("luck");
        List<Double> pc = l == null ? List.of() : l.getDoubleList("pay-chance"), ec = l == null ? List.of() : l.getDoubleList("early-chance");
        Luck luck = new Luck(pc.size() > 0 ? pc.get(0) : 0.05, pc.size() > 1 ? pc.get(1) : 0.15, l == null ? 0.05 : l.getDouble("pay", 0.05),
                ec.size() > 0 ? ec.get(0) : 0.03, ec.size() > 1 ? ec.get(1) : 0.12, l == null ? 0.2 : l.getDouble("early", 0.2));
        List<String> surnames = c.getStringList("surnames");
        Map<String, Face> faces = new LinkedHashMap<>();
        ConfigurationSection fs = c.getConfigurationSection("faces");
        if (fs != null) for (String id : fs.getKeys(false)) {
            ConfigurationSection f = fs.getConfigurationSection(id);
            if (f == null || f.getString("skin") == null) {
                problems.add("faces." + id + ": skin 이 없음");
                continue;
            }
            faces.put(id, new Face(id, f.getString("skin"), f.getString("label", "직원")));
        }
        if (faces.isEmpty()) problems.add("faces 가 비어 있음");
        Map<String, String> faceTraits = new LinkedHashMap<>();
        ConfigurationSection ft = c.getConfigurationSection("face-traits");
        if (ft != null) for (String k : ft.getKeys(false)) {
            String f = ft.getString(k);
            if (!faces.containsKey(f)) problems.add("face-traits." + k + ": 없는 얼굴 " + f);
            else faceTraits.put(k, f);
        }
        List<String> randomFaces = new ArrayList<>();
        for (String f : c.getStringList("random-faces")) {
            if (faces.containsKey(f)) randomFaces.add(f);
            else problems.add("random-faces: 없는 얼굴 " + f);
        }
        if (randomFaces.isEmpty()) problems.add("random-faces 가 비어 있음");
        if (surnames.isEmpty()) problems.add("surnames 가 비어 있음");
        return new DriverSpec(c.getLong("hire.price", 150000), c.getInt("dorm.base", 3), c.getInt("dorm.max", 8), c.getLong("dorm.price", 500000),
                grades, vehicles, c.getDouble("time-floor", 0.4), c.getDouble("handling-minutes", 3), c.getDouble("long-haul", 8000),
                night.size() > 0 ? night.get(0) : 13000, night.size() > 1 ? night.get(1) : 23000, luck, c.getInt("levels.max", 30),
                c.getDouble("levels.curve", 10), c.getDouble("levels.xp-base", 10), c.getDouble("levels.xp-per-1000", 1),
                c.getString("education.item", "economy:driver_manual"), c.getString("education.charm", "economy:guard_charm"),
                c.getInt("education.drop-from", 6), List.copyOf(steps), caps, c.getInt("refine.times", 3), c.getLong("refine.cost", 240000),
                c.getIntegerList("refine.books"), c.getLong("retrain.cost", 240000), c.getDouble("retrain.step", 0.15),
                c.getDouble("fire-refund", 0.5), traits, Map.copyOf(faces), faceTraits, List.copyOf(randomFaces), List.copyOf(surnames));
    }

    private static double d(Object o) {
        return o instanceof Number n ? n.doubleValue() : 0;
    }
}
