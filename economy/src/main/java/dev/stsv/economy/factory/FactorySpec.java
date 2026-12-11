package dev.stsv.economy.factory;

import dev.stsv.economy.dock.DockGoods;
import dev.stsv.economy.job.MachineSpec;
import dev.stsv.economy.shop.ShopCatalog;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * contents/economy/factory.yml: the 5세대 회사 · 공장 (README "회사 · 공장"). Pure (unit-tested against the real content).
 *
 * <p>A factory is of one job (농산 · 수산 · 보석 · 제철 · 식품 · 주류). It turns that job's machine goods into pallets: a
 * 모듬 팔레트 (소 · 중 · 대: any of the job's finished goods up to a raw value) or the job's 기본 팔레트 (fixed inputs, one of
 * another job's). A pallet is an item (one id per product and quality, {@link #palletId}) that only an export port
 * (하역장 종류 수출항) buys: at its raw value x {@link Export#mixed} (모듬) x the quality's factor x the port's ratio.
 */
public record FactorySpec(Found found, long upkeep, Work work, Export export, Map<Size, Long> mixed, Map<String, Kind> kinds,
                          Map<String, String> colors, Contracts.Spec contracts, List<Stage> stages) {

    /**
     * A 단계 (1 가내 공장 .. 5 그룹 본사): what moving up to it costs (G and the job's 4세대 material), its daily upkeep,
     * its 대기 선반, whether ① 투입 · ② 가공 run by themselves while the owner is online (auto, 2단계 컨베이어: a batch
     * hits green at autoHit), the hours the line keeps running with the owner away (3단계 직원), its daily cap of
     * 수입 원자재 (G of raw value) and its lot (chunks across x along).
     */
    public record Stage(String name, long cost, int materials, long upkeep, int shelf, boolean auto, double autoHit, int awayHours,
                        long importCap, int lotX, int lotZ) {}

    /** The stage (1 ..), the last one past the end. */
    public Stage stage(int n) {
        return stages.get(Math.clamp(n, 1, stages.size()) - 1);
    }

    public int maxStage() {
        return stages.size();
    }

    /** The pallet products: the three 모듬 sizes and the 기본 팔레트. */
    public enum Size {
        S("s", "소"), M("m", "중"), L("l", "대"), BASIC("basic", "기본"), MID("mid", "중급"), HIGH("high", "고급");

        public final String id, word;

        Size(String id, String word) {
            this.id = id;
            this.word = word;
        }

        public boolean mixed() {
            return this == S || this == M || this == L;
        }

        /** The 특산 팔레트 (기본 · 중급 · 고급): fixed inputs. */
        public boolean special() {
            return !mixed();
        }

        public static Size of(String s) {
            if (s == null) return null;
            for (Size z : values()) if (z.id.equalsIgnoreCase(s) || z.word.equals(s) || z.name().equalsIgnoreCase(s)) return z;
            return null;
        }
    }

    /**
     * 보통 · 좋음 · 최상 (1 .. 3: the gauge hits over a pallet, {@link Work#quality}) and 명품 (4: only by a worker's 행운,
     * FactoryModule#quality).
     */
    public static final String[] QUALITY = {"", "보통", "좋음", "최상", "명품"};
    /** The 명품 quality: never from the gauge, only by luck. */
    public static final int LUXURY = 4;

    /**
     * Founding: cost (G), the job's 4세대 material count, the job's promotions needed, the free move window (hours) and a later
     * move's share of the cost, how far the ground may be cut and filled.
     */
    public record Found(long cost, int materials, int promotion, int moveFreeHours, double moveCost, int cut, int fill) {}

    /**
     * The line: raw value per batch, the gauge's seconds and green width, the shelf, boxes a batch packs into, the packing
     * seconds, the green-hit shares for 좋음 and 최상.
     */
    public record Work(long batchValue, int gaugeSeconds, double green, int shelf, int boxesPerBatch, int packSeconds, double good, double best) {

        /** How many batches a pallet of this raw value takes (at least 1). */
        public int batches(long raw) {
            return (int) Math.max(1, (raw + batchValue - 1) / batchValue);
        }

        /** The quality (1 보통, 2 좋음, 3 최상) of a pallet whose batches hit green this many times out of all. */
        public int quality(int hits, int batches) {
            if (batches <= 0) return 1;
            double share = (double) hits / batches;
            return share >= best - 1e-9 ? 3 : share >= good - 1e-9 ? 2 : 1;
        }
    }

    /** The export port: its default ratio, a pallet's weight (raw / valuePerWeight), the 모듬 factor, the quality factors (1..4). */
    public record Export(double ratio, double valuePerWeight, double mixed, double[] quality, double midFactor, double highFactor) {

        /** The product's factor on its raw value: 모듬 · 기본 1 · 중급 · 고급. */
        public double factor(Size s) {
            return switch (s) {
                case S, M, L -> mixed;
                case BASIC -> 1;
                case MID -> midFactor;
                case HIGH -> highFactor;
            };
        }

        public double quality(int q) {
            return quality[Math.clamp(q, 1, quality.length) - 1];
        }
    }

    /** A 기본 팔레트: its name and inputs (id -> count). */
    public record Basic(String name, Map<String, Integer> inputs) {}

    /**
     * A factory kind (by job id): its names, the machine whose goods its 모듬 팔레트 takes, its colour, its 특산 팔레트: 기본,
     * 중급 (3단계), 고급 (4단계); null = none.
     */
    public record Kind(String job, String name, String shortName, String machine, String color, Basic basic, Basic mid, Basic high) {

        /** The fixed product of a 특산 size (null for the 모듬 sizes or a product it does not have). */
        public Basic product(Size s) {
            return switch (s) {
                case BASIC -> basic;
                case MID -> mid;
                case HIGH -> high;
                default -> null;
            };
        }

        /** Every input of its 특산 팔레트. */
        public Set<String> specialInputs() {
            Set<String> out = new LinkedHashSet<>();
            for (Basic b : new Basic[]{basic, mid, high}) if (b != null) out.addAll(b.inputs().keySet());
            return out;
        }
    }

    /** The stage a product needs: 중급 3, 고급 4, the rest 1. */
    public static int stageFor(Size s) {
        return s == Size.MID ? 3 : s == Size.HIGH ? 4 : 1;
    }

    public static final FactorySpec NONE = new FactorySpec(new Found(3_000_000, 30, 1, 24, 0.1, 8, 6), 10_000,
            new Work(25_000, 8, 0.22, 4, 2, 10, 0.6, 0.9), new Export(1, 1000, 0.9, new double[]{1, 1.05, 1.1, 3.0}, 1.05, 1.1),
            Map.of(Size.S, 50_000L, Size.M, 200_000L, Size.L, 500_000L), Map.of(), Map.of(), Contracts.Spec.NONE,
            List.of(new Stage("가내 공장", 3_000_000, 30, 10_000, 4, false, 0, 0, 0, 3, 2)));

    public static FactorySpec parse(ConfigurationSection c, List<String> problems) {
        if (c == null) return NONE;
        ConfigurationSection f = c.getConfigurationSection("found");
        Found found = f == null ? NONE.found : new Found(f.getLong("cost", 3_000_000), f.getInt("materials", 30), f.getInt("promotion", 1),
                f.getInt("move-free-hours", 24), f.getDouble("move-cost", 0.1), f.getInt("cut", 8), f.getInt("fill", 6));
        ConfigurationSection w = c.getConfigurationSection("work");
        Work work = w == null ? NONE.work : new Work(Math.max(1000, w.getLong("batch-value", 25_000)), Math.max(2, w.getInt("gauge-seconds", 8)),
                Math.clamp(w.getDouble("green", 0.22), 0.05, 0.9), Math.max(1, w.getInt("shelf", 4)), Math.max(1, w.getInt("boxes-per-batch", 2)),
                Math.max(3, w.getInt("pack-seconds", 10)), w.getDouble("good", 0.6), w.getDouble("best", 0.9));
        ConfigurationSection e = c.getConfigurationSection("export");
        Export export = NONE.export;
        if (e != null) {
            List<Double> q = e.getDoubleList("quality");
            // (three, from before 명품: its factor the default's)
            double[] qs = q.size() == 4 ? new double[]{q.get(0), q.get(1), q.get(2), q.get(3)}
                    : q.size() == 3 ? new double[]{q.get(0), q.get(1), q.get(2), NONE.export.quality[3]} : NONE.export.quality;
            if (q.size() != 3 && q.size() != 4 && e.contains("quality")) problems.add("export.quality: 네 개 (보통 · 좋음 · 최상 · 명품)");
            export = new Export(e.getDouble("ratio", 1), Math.max(1, e.getDouble("value-per-weight", 1000)), e.getDouble("mixed", 0.9), qs,
                    e.getDouble("mid", 1.05), e.getDouble("high", 1.1));
        }
        Map<Size, Long> mixed = new LinkedHashMap<>(NONE.mixed);
        ConfigurationSection m = c.getConfigurationSection("mixed");
        if (m != null) for (Size s : List.of(Size.S, Size.M, Size.L)) if (m.contains(s.id)) mixed.put(s, Math.max(1000, m.getLong(s.id)));
        Map<String, Kind> kinds = new LinkedHashMap<>();
        ConfigurationSection fs = c.getConfigurationSection("factories");
        if (fs != null) {
            for (String job : fs.getKeys(false)) {
                ConfigurationSection k = fs.getConfigurationSection(job);
                if (k == null) continue;
                Basic basic = product(k, job, "basic", problems), mid = product(k, job, "mid", problems), high = product(k, job, "high", problems);
                String machine = k.getString("machine");
                if (machine == null) problems.add("factories." + job + ": machine 없음");
                kinds.put(job, new Kind(job, k.getString("name", job), k.getString("short", job), machine, k.getString("color", "#ffffff"), basic, mid, high));
            }
        }
        Map<String, String> colors = new LinkedHashMap<>();
        ConfigurationSection cs = c.getConfigurationSection("colors");
        if (cs != null) for (String n : cs.getKeys(false)) colors.put(n, cs.getString(n));
        long upkeep = Math.max(0, c.getLong("upkeep", 10_000));
        List<Stage> stages = new ArrayList<>();
        stages.add(new Stage("가내 공장", found.cost(), found.materials(), upkeep, work.shelf(), false, 0, 0, 0, 3, 2));
        for (Map<?, ?> raw : c.getMapList("stages")) {
            Map<String, Object> st = new java.util.HashMap<>();
            for (var en : raw.entrySet()) st.put(String.valueOf(en.getKey()), en.getValue());
            try {
                stages.add(new Stage(String.valueOf(st.getOrDefault("name", "단계 " + (stages.size() + 1))), num(st, "cost").longValue(),
                        num(st, "materials").intValue(), num(st, "upkeep").longValue(), Math.max(1, num(st, "shelf").intValue()),
                        Boolean.TRUE.equals(st.get("auto")), st.containsKey("auto-hit") ? num(st, "auto-hit").doubleValue() : 0.5,
                        st.containsKey("away-hours") ? num(st, "away-hours").intValue() : 0,
                        st.containsKey("import-cap") ? num(st, "import-cap").longValue() : 0,
                        st.containsKey("lot-x") ? num(st, "lot-x").intValue() : 3, st.containsKey("lot-z") ? num(st, "lot-z").intValue() : 2));
            } catch (RuntimeException ex) {
                problems.add("stages[" + stages.size() + "]: " + ex.getMessage());
            }
        }
        return new FactorySpec(found, upkeep, work, export, Map.copyOf(mixed), kinds, colors,
                Contracts.Spec.parse(c.getConfigurationSection("contracts"), problems), List.copyOf(stages));
    }

    private static Basic product(ConfigurationSection k, String job, String key, List<String> problems) {
        ConfigurationSection b = k.getConfigurationSection(key);
        if (b == null) return null;
        Map<String, Integer> in = new LinkedHashMap<>();
        ConfigurationSection i = b.getConfigurationSection("in");
        if (i != null) for (String id : i.getKeys(false)) in.put(norm(id), i.getInt(id));
        if (in.isEmpty()) problems.add("factories." + job + "." + key + ": 재료 없음");
        return new Basic(b.getString("name", job), java.util.Collections.unmodifiableMap(new LinkedHashMap<>(in)));
    }

    private static Number num(Map<String, Object> m, String k) {
        if (!(m.get(k) instanceof Number n)) throw new IllegalArgumentException(k + " 이 숫자가 아님");
        return n;
    }

    static String norm(String id) {
        String s = id.toLowerCase(Locale.ROOT);
        return s.contains(":") ? s : "minecraft:" + s;
    }

    /** The pallet item of a product and quality: economy:pallet_&lt;job&gt;_&lt;s|m|l|basic&gt;_&lt;1..4&gt; (4 = 명품). */
    public static String palletId(String job, Size size, int quality) {
        return "economy:pallet_" + job + "_" + size.id + "_" + Math.clamp(quality, 1, LUXURY);
    }

    /** A pallet id read back: {job, size, quality}, or null when it is not one. */
    public record Pallet(String job, Size size, int quality) {}

    public static Pallet pallet(String id) {
        if (id == null || !id.startsWith("economy:pallet_")) return null;
        String[] p = id.substring("economy:pallet_".length()).split("_");
        if (p.length != 3) return null;
        Size s = Size.of(p[1]);
        if (s == null || !p[2].matches("[1-4]")) return null;
        return new Pallet(p[0], s, Integer.parseInt(p[2]));
    }

    /** Every pallet id (each kind, each product, each quality). */
    public List<String> palletIds() {
        List<String> out = new ArrayList<>();
        for (Kind k : kinds.values()) {
            for (Size s : Size.values()) {
                if (s.special() && k.product(s) == null) continue;
                for (int q = 1; q <= LUXURY; q++) out.add(palletId(k.job(), s, q));
            }
        }
        return out;
    }

    /** What a factory of this job takes into a 모듬 팔레트: the finished goods (what a 하역장 buys) its machine makes. */
    public static Set<String> mixable(Kind k, Map<String, MachineSpec> machines, DockGoods goods) {
        Set<String> out = new LinkedHashSet<>();
        MachineSpec m = k == null || k.machine() == null ? null : machines.get(k.machine());
        if (m == null) return out;
        for (MachineSpec.Recipe r : m.recipes()) if (goods.buys(r.output())) out.add(r.output());
        return out;
    }

    /** A 기본 팔레트's raw value: its inputs at the shop base price. */
    public static long basicValue(Basic b, Map<String, Double> base) {
        double v = 0;
        for (Map.Entry<String, Integer> e : b.inputs().entrySet()) v += base.getOrDefault(e.getKey(), 0.0) * e.getValue();
        return Math.round(v);
    }

    /** A product's raw value (모듬: its size; 기본: its inputs at base). */
    public long raw(String job, Size size, Map<String, Double> base) {
        if (size.mixed()) return mixed.getOrDefault(size, 0L);
        Kind k = kinds.get(job);
        Basic b = k == null ? null : k.product(size);
        return b == null ? 0 : basicValue(b, base);
    }

    /** What an export port pays for one pallet at ratio 1 (its raw value x 모듬 factor x quality). */
    public double exportValue(String palletId, Map<String, Double> base) {
        Pallet p = pallet(palletId);
        if (p == null || !kinds.containsKey(p.job())) return 0;
        return raw(p.job(), p.size(), base) * export.factor(p.size()) * export.quality(p.quality());
    }

    /** The goods an export port buys: every pallet at its export value, at the export ratio. */
    public DockGoods exportGoods(Map<String, Double> base) {
        Map<String, Double> values = new LinkedHashMap<>();
        for (String id : palletIds()) values.put(id, exportValue(id, base));
        return new DockGoods(values.keySet(), values, export.ratio());
    }

    /** Every pallet's weight in a vehicle's bed: its raw value / export.value-per-weight. */
    public Map<String, Double> weights(Map<String, Double> base) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (String id : palletIds()) {
            Pallet p = pallet(id);
            out.put(id, Math.max(1, raw(p.job(), p.size(), base) / export.valuePerWeight()));
        }
        return out;
    }

    /** The shop base prices of a catalog (id -> base). */
    public static Map<String, Double> bases(ShopCatalog shop) {
        Map<String, Double> base = new LinkedHashMap<>();
        for (ShopCatalog.SellEntry e : shop.sell().values()) base.put(e.id(), e.base());
        return base;
    }

    /**
     * Adds the 거래 참고가 of jobs.yml materials and specials (한지, 담금질 숫돌 …: the shop never buys them) where the shop has no
     * price, so a pallet that takes them counts them in its raw value.
     */
    public static Map<String, Double> withReference(Map<String, Double> base, ConfigurationSection jobs) {
        if (jobs == null) return base;
        for (String part : List.of("materials", "specials")) {
            var s = jobs.getConfigurationSection(part);
            if (s == null) continue;
            for (String k : s.getKeys(false)) {
                double v = s.getDouble(k + ".value", 0);
                if (v > 0) base.putIfAbsent(k.contains(":") ? k : "economy:" + k, v);
            }
        }
        return base;
    }

    /**
     * A pallet item's description brought up to today's (an item keeps the words it was made with: 3.175.0 lowered the 모듬
     * sizes and pallets kept saying the old 10만): the maker line on top ("[회사] 제조") kept, the rest today's. Null when it
     * already says that (as text).
     */
    public static <T> List<T> freshLore(List<T> have, List<T> today, java.util.function.Function<T, String> text) {
        List<T> want = new ArrayList<>();
        if (!have.isEmpty()) {
            String top = text.apply(have.get(0));
            if (top.startsWith("[") && top.endsWith("] 제조")) want.add(have.get(0));
        }
        want.addAll(today);
        if (want.size() == have.size()) {
            boolean same = true;
            for (int i = 0; i < want.size() && same; i++) same = text.apply(want.get(i)).equals(text.apply(have.get(i)));
            if (same) return null;
        }
        return want;
    }

    /** A product's name for people: "농산 모듬 팔레트 (대)", "포장 쌀 팔레트". */
    public String productName(String job, Size size) {
        Kind k = kinds.get(job);
        if (k == null) return job;
        if (size.special()) return k.product(size) == null ? k.shortName() : k.product(size).name();
        return k.shortName() + " 모듬 팔레트 (" + size.word + ")";
    }
}
