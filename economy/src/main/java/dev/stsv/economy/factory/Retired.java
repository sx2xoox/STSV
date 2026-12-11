package dev.stsv.economy.factory;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 3.195.0 (EM: "둘은 시스템에 맞지 않는 것 같아"): 수입 원자재 and the 회사 부품 (통조림 캔 · 차량 부품) are gone. A leftover is
 * paid back once at factory.yml retired (G each: what it cost, or what went into it) wherever it turns up (a bag, a box, an
 * ender chest, out of the mail, a factory's 입고장). Pure.
 */
public record Retired(Map<String, Long> refunds) {

    public static final Retired NONE = new Retired(Map.of());

    /** factory.yml retired: { short or full item id: G each }. */
    public static Retired parse(ConfigurationSection c) {
        if (c == null) return NONE;
        Map<String, Long> out = new LinkedHashMap<>();
        for (String key : c.getKeys(false)) {
            long g = Math.max(0, c.getLong(key));
            if (g > 0) out.put(FactorySpec.norm(key.contains(":") ? key : "economy:" + key), g);
        }
        return new Retired(Collections.unmodifiableMap(out));
    }

    public boolean isEmpty() {
        return refunds.isEmpty();
    }

    /** G for one of these (0: not a retired good). */
    public long refund(String id) {
        return id == null ? 0 : refunds.getOrDefault(id, 0L);
    }

    /** Takes the retired goods out of a stock, in place: what came out, by id. */
    public Map<String, Integer> takeFrom(Map<String, Integer> stock) {
        Map<String, Integer> got = new LinkedHashMap<>();
        for (Iterator<Map.Entry<String, Integer>> it = stock.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Integer> e = it.next();
            if (refund(e.getKey()) <= 0) continue;
            if (e.getValue() > 0) got.merge(e.getKey(), e.getValue(), Integer::sum);
            it.remove();
        }
        return got;
    }

    /** What these are paid. */
    public long worth(Map<String, Integer> got) {
        long g = 0;
        for (Map.Entry<String, Integer> e : got.entrySet()) g += refund(e.getKey()) * Math.max(0, e.getValue());
        return g;
    }

    /** "id*n,id*n" (a note kept until the boss is back). */
    public static String encode(Map<String, Integer> got) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : got.entrySet()) {
            if (!sb.isEmpty()) sb.append(',');
            sb.append(e.getKey()).append('*').append(e.getValue());
        }
        return sb.toString();
    }

    public static Map<String, Integer> decode(String s) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (s == null || s.isBlank()) return out;
        for (String part : s.split(",")) {
            int star = part.lastIndexOf('*');
            if (star <= 0) continue;
            try {
                out.merge(part.substring(0, star), Integer.parseInt(part.substring(star + 1)), Integer::sum);
            } catch (NumberFormatException ignored) {
                // a broken note: that part is skipped (it was paid already)
            }
        }
        return out;
    }
}
