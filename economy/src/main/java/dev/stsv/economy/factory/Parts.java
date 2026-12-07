package dev.stsv.economy.factory;

import org.bukkit.configuration.ConfigurationSection;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 회사 부품 (factory.yml parts, README "회사 · 공장"): things one factory makes for others, ordinary items that may be traded
 * (the 통조림 캔 of the 수산 공장's 중급, the 차량 부품 of the 대형 카고 트럭). Made at the maker's office out of its stock
 * (/회사 부품), some also sold at a 수출항 (dear: a way out when nobody makes them). Pure.
 */
public record Parts(Map<String, Part> all) {

    /**
     * A part: its item id, name, the factory (job) that makes it and from what stage, how many one making gives, what it takes
     * from the stock, its raw value (what it counts for in a pallet) and its price at a 수출항 (0 = not sold there).
     */
    public record Part(String id, String name, String maker, int stage, int makes, Map<String, Integer> inputs, long value, long portPrice) {}

    public static final Parts NONE = new Parts(Map.of());

    public static Parts parse(ConfigurationSection c, List<String> problems) {
        if (c == null) return NONE;
        Map<String, Part> out = new LinkedHashMap<>();
        for (String key : c.getKeys(false)) {
            ConfigurationSection p = c.getConfigurationSection(key);
            if (p == null) continue;
            Map<String, Integer> in = new LinkedHashMap<>();
            ConfigurationSection i = p.getConfigurationSection("in");
            if (i != null) for (String id : i.getKeys(false)) in.put(FactorySpec.norm(id), i.getInt(id));
            if (in.isEmpty()) problems.add("parts." + key + ": 재료 없음");
            String id = FactorySpec.norm(key.contains(":") ? key : "economy:" + key);
            out.put(id, new Part(id, p.getString("name", key), p.getString("maker", ""), Math.max(1, p.getInt("stage", 1)),
                    Math.max(1, p.getInt("makes", 1)), java.util.Collections.unmodifiableMap(in), Math.max(0, p.getLong("value", 0)),
                    Math.max(0, p.getLong("port-price", 0))));
        }
        return new Parts(java.util.Collections.unmodifiableMap(out));
    }

    /** What a factory of this job takes into its stock for the parts it makes. */
    public Set<String> inputsFor(String job) {
        Set<String> out = new LinkedHashSet<>();
        for (Part p : all.values()) if (p.maker().equals(job)) out.addAll(p.inputs().keySet());
        return out;
    }

    /** A part by its id, its short id (tin_can) or its name. */
    public Part find(String word) {
        if (word == null) return null;
        for (Part p : all.values()) {
            if (p.id().equals(word) || p.id().equals("economy:" + word) || p.name().replace(" ", "").equals(word.replace(" ", ""))) return p;
        }
        return null;
    }
}
