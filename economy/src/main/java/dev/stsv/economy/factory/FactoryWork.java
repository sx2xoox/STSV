package dev.stsv.economy.factory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A factory's line and stock (README "회사 · 공장" 공정 네 칸). Pure (unit-tested); FactoryModule runs it and stores it as
 * {@link #encode} text.
 *
 * <ol>
 *   <li>입고장: the owner puts the job's goods in ({@link #stock}).</li>
 *   <li>① 투입구: the next pallet of the order ({@link #order}) is taken out of the stock ({@link #load}): a 모듬 팔레트 any of
 *       the job's goods up to its raw value, a 기본 팔레트 its fixed inputs.</li>
 *   <li>② 가공기: one batch at a time ({@link #processed}), a timing gauge each ({@link #hits}); the batches wait on the shelf.</li>
 *   <li>③ 포장대: the shelf is packed into boxes on the pallet ({@link #pack}).</li>
 *   <li>④ 적재: once every batch is packed the pallet is full ({@link #full}); the forklift takes it to the 출하 랙 ({@link #rack}).</li>
 * </ol>
 */
public final class FactoryWork {

    /** id -> count in the 입고장 */
    public final Map<String, Integer> stock = new TreeMap<>();
    /** the 출하 랙: pallet id -> count */
    public final Map<String, Integer> rack = new TreeMap<>();
    /** what the line makes next: s, m, l or basic (null: nothing ordered) */
    public FactorySpec.Size order;
    /** the pallet on the line: its product (null: none loaded), its raw value, its batches */
    public FactorySpec.Size loaded;
    public long value;
    public int batches;
    /** batches processed so far (of this pallet), of them waiting on the shelf, green hits, boxes packed */
    public int processed, shelf, hits, boxes;

    /** A 모듬 팔레트 taken out of a stock: what goes (id -> count) and its value at base (at least the target). */
    public record Pick(Map<String, Integer> take, long value) {}

    /**
     * What a 모듬 팔레트 of this raw value takes from the stock: the job's goods only (mixable), dearest first while they fit
     * under the target, then the cheapest single one that tops it up (the little over it is not paid for). Null when the
     * stock has not enough of them.
     */
    public static Pick pickMixed(Map<String, Integer> stock, java.util.Set<String> mixable, Map<String, Double> base, long target) {
        List<String> ids = new ArrayList<>();
        double have = 0;
        for (Map.Entry<String, Integer> e : stock.entrySet()) {
            if (!mixable.contains(e.getKey()) || e.getValue() <= 0) continue;
            double b = base.getOrDefault(e.getKey(), 0.0);
            if (b <= 0) continue;
            ids.add(e.getKey());
            have += b * e.getValue();
        }
        if (have + 1e-6 < target) return null;
        ids.sort(Comparator.comparingDouble((String id) -> base.get(id)).reversed().thenComparing(id -> id));
        Map<String, Integer> take = new LinkedHashMap<>();
        double sum = 0;
        for (String id : ids) {
            double b = base.get(id);
            int n = (int) Math.min(stock.get(id), Math.floor((target - sum) / b + 1e-9));
            if (n > 0) {
                take.merge(id, n, Integer::sum);
                sum += b * n;
            }
        }
        if (sum + 1e-6 < target) {
            // top up with the cheapest one left that covers the rest
            String best = null;
            for (String id : ids) {
                int left = stock.get(id) - take.getOrDefault(id, 0);
                if (left <= 0) continue;
                if (best == null || base.get(id) < base.get(best)) best = id;
            }
            while (sum + 1e-6 < target && best != null) {
                take.merge(best, 1, Integer::sum);
                sum += base.get(best);
                if (stock.get(best) - take.get(best) <= 0) {
                    String next = null;
                    for (String id : ids) {
                        int left = stock.get(id) - take.getOrDefault(id, 0);
                        if (left > 0 && (next == null || base.get(id) < base.get(next))) next = id;
                    }
                    best = next;
                }
            }
            if (sum + 1e-6 < target) return null;
        }
        return new Pick(take, Math.round(sum));
    }

    /** What a 기본 팔레트 still needs from this stock (id -> missing count; empty: it can be loaded). */
    public static Map<String, Integer> missing(Map<String, Integer> stock, Map<String, Integer> inputs) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : inputs.entrySet()) {
            int lack = e.getValue() - stock.getOrDefault(e.getKey(), 0);
            if (lack > 0) out.put(e.getKey(), lack);
        }
        return out;
    }

    /** Is a pallet on the line? */
    public boolean busy() {
        return loaded != null;
    }

    /** Takes these goods out of the stock and puts a pallet of this product and raw value on the line. */
    public void load(FactorySpec.Size product, Map<String, Integer> take, long raw, int batchCount) {
        if (busy()) throw new IllegalStateException("line busy");
        for (Map.Entry<String, Integer> e : take.entrySet()) {
            int left = stock.getOrDefault(e.getKey(), 0) - e.getValue();
            if (left < 0) throw new IllegalArgumentException("not in stock: " + e.getKey());
            if (left == 0) stock.remove(e.getKey());
            else stock.put(e.getKey(), left);
        }
        loaded = product;
        value = raw;
        batches = Math.max(1, batchCount);
        processed = shelf = hits = boxes = 0;
    }

    /** May the 가공기 run another batch? (a pallet loaded, batches left, room on the shelf) */
    public String processRefusal(int shelfMax) {
        if (!busy()) return "empty";
        if (processed >= batches) return "done";
        if (shelf >= shelfMax) return "shelf";
        return null;
    }

    /** One batch processed: on the shelf, a green hit counted. */
    public void processed(boolean hit) {
        processed++;
        shelf++;
        if (hit) hits++;
    }

    /** ③ by hand: packs one batch from the shelf (boxes per batch); 1, or 0 when the shelf is empty. */
    public int packOne(int boxesPerBatch) {
        if (shelf <= 0) return 0;
        boxes += boxesPerBatch;
        shelf--;
        return 1;
    }

    /** Packs the whole shelf (the staff, at their speed): boxes per batch each; how many batches it packed. */
    public int pack(int boxesPerBatch) {
        int n = shelf;
        boxes += n * boxesPerBatch;
        shelf = 0;
        return n;
    }

    /** All boxes the pallet will have. */
    public int boxesFull(int boxesPerBatch) {
        return batches * boxesPerBatch;
    }

    /** Every batch processed and packed: the forklift can take it. */
    public boolean full() {
        return busy() && processed >= batches && shelf == 0;
    }

    /** The pallet goes to the 출하 랙 as this id; the line is empty again. */
    public void ship(String palletId) {
        rack.merge(palletId, 1, Integer::sum);
        loaded = null;
        value = batches = processed = shelf = hits = boxes = 0;
    }

    /** One pallet out of the rack (false: none of it). */
    public boolean takeOut(String palletId) {
        int n = rack.getOrDefault(palletId, 0);
        if (n <= 0) return false;
        if (n == 1) rack.remove(palletId);
        else rack.put(palletId, n - 1);
        return true;
    }

    /** How high the boxes stand on the pallet: 0 .. 6 levels. */
    public int levels(int boxesPerBatch) {
        int all = boxesFull(boxesPerBatch);
        if (!busy() || all <= 0 || boxes <= 0) return 0;
        return Math.max(1, Math.min(6, (int) Math.round(6.0 * boxes / all)));
    }

    /** The stock's total value at base. */
    public static long value(Map<String, Integer> stock, Map<String, Double> base) {
        double v = 0;
        for (Map.Entry<String, Integer> e : stock.entrySet()) v += base.getOrDefault(e.getKey(), 0.0) * e.getValue();
        return Math.round(v);
    }

    // ------------------------------------------------------------------------------------------ as stored

    /**
     * As one line of text: "o=l|p=l,500000,20,3,1,2,6|s=economy:rice*20,...|r=economy:pallet_farmer_l_2*1,...". Ids never
     * hold '|', ',', '*' or '='.
     */
    public String encode() {
        StringBuilder sb = new StringBuilder();
        sb.append("o=").append(order == null ? "" : order.id);
        sb.append("|p=");
        if (loaded != null) sb.append(loaded.id).append(',').append(value).append(',').append(batches).append(',').append(processed).append(',')
                .append(shelf).append(',').append(hits).append(',').append(boxes);
        sb.append("|s=").append(map(stock));
        sb.append("|r=").append(map(rack));
        return sb.toString();
    }

    private static String map(Map<String, Integer> m) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            if (e.getValue() <= 0) continue;
            if (!sb.isEmpty()) sb.append(',');
            sb.append(e.getKey()).append('*').append(e.getValue());
        }
        return sb.toString();
    }

    /** 수입 원자재 상자. Before 3.167.0 a crate was 원료값 10만 under OLD_IMPORT: one of those = LEGACY_CRATES of these. */
    public static final String IMPORT = "economy:import_crate", OLD_IMPORT = "economy:import_goods";
    public static final int LEGACY_CRATES = 5;

    /** Goods into the stock (an old import crate becomes LEGACY_CRATES new ones). */
    public void stockIn(String id, int n) {
        if (OLD_IMPORT.equals(id)) {
            id = IMPORT;
            n *= LEGACY_CRATES;
        }
        stock.merge(id, n, Integer::sum);
    }

    public static FactoryWork decode(String s) {
        FactoryWork w = new FactoryWork();
        if (s == null || s.isBlank()) return w;
        for (String part : s.split("\\|")) {
            int eq = part.indexOf('=');
            if (eq < 0) continue;
            String k = part.substring(0, eq), v = part.substring(eq + 1);
            switch (k) {
                case "o" -> w.order = FactorySpec.Size.of(v);
                case "p" -> {
                    if (v.isEmpty()) break;
                    String[] p = v.split(",");
                    if (p.length != 7) break;
                    try {
                        w.loaded = FactorySpec.Size.of(p[0]);
                        w.value = Long.parseLong(p[1]);
                        w.batches = Integer.parseInt(p[2]);
                        w.processed = Integer.parseInt(p[3]);
                        w.shelf = Integer.parseInt(p[4]);
                        w.hits = Integer.parseInt(p[5]);
                        w.boxes = Integer.parseInt(p[6]);
                    } catch (NumberFormatException e) {
                        w.loaded = null;
                    }
                }
                case "s" -> {
                    read(v, w.stock);
                    Integer old = w.stock.remove(OLD_IMPORT);
                    if (old != null) w.stockIn(OLD_IMPORT, old);
                }
                case "r" -> read(v, w.rack);
                default -> {}
            }
        }
        return w;
    }

    private static void read(String v, Map<String, Integer> into) {
        if (v.isEmpty()) return;
        for (String e : v.split(",")) {
            int star = e.lastIndexOf('*');
            if (star <= 0) continue;
            try {
                int n = Integer.parseInt(e.substring(star + 1));
                if (n > 0) into.merge(e.substring(0, star), n, Integer::sum);
            } catch (NumberFormatException ignored) {
                // a broken entry is dropped
            }
        }
    }

    // ------------------------------------------------------------------------------------------ the gauge

    /**
     * The ② 가공기's timing gauge: a marker sweeping 0 .. 1 .. 0 over the gauge's seconds (one sweep there and back), a green
     * zone [start, start + width]. Pure: where the marker is after t of total seconds, and whether a stop there hits.
     */
    public record Gauge(double start, double width) {

        /** The marker at t (0 .. total seconds): up for the first half, down for the second. */
        public static double marker(double t, double total) {
            double f = Math.clamp(t / total, 0, 1) * 2;
            return f <= 1 ? f : 2 - f;
        }

        public boolean hit(double marker) {
            return marker >= start - 1e-9 && marker <= start + width + 1e-9;
        }

        /** A green zone somewhere in the middle part (never at the very ends), from a random 0 .. 1. */
        public static Gauge of(double random, double width) {
            double lo = 0.15, hi = 0.85 - width;
            return new Gauge(lo + Math.max(0, hi - lo) * Math.clamp(random, 0, 1), width);
        }

        /** As a bar of n cells: '■' green, '□' grey, '▼' the marker. */
        public String bar(double marker, int n, String green, String grey, String mark) {
            StringBuilder sb = new StringBuilder();
            int at = (int) Math.min(n - 1, Math.floor(marker * n));
            for (int i = 0; i < n; i++) {
                double mid = (i + 0.5) / n;
                if (i == at) sb.append(mark);
                else sb.append(hit(mid) ? green : grey);
            }
            return sb.toString();
        }
    }
}
