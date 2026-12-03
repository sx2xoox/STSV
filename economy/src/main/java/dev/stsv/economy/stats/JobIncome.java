package dev.stsv.economy.stats;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/**
 * Which job a sale's money came from (관리자 성적): the items sold, each attributed to the job that produces it
 * (a machine's product: that machine's job; a raw thing: shop.yml sell `job`), the money split by the items' shop value.
 * Pure. The same parser reads a live sale and an old ledger note (history before tracking started).
 */
public final class JobIncome {

    private JobIncome() {}

    /** Money no job produced (or of something with no job). */
    public static final String OTHER = "other";

    /** The sales whose ledger note names the items: shop "id xN", the docks "&lt;dock&gt;: id xN, id xM". */
    public static final List<String> REASONS = List.of("shop_sell", "urgent_order", "dock_sell", "fish_auction");

    public record Line(String item, int count) {}

    /** The items of a sale note (empty when it names none). */
    public static List<Line> parse(String reason, String note) {
        List<Line> out = new ArrayList<>();
        if (note == null || note.isBlank()) return out;
        String body = note;
        if ("dock_sell".equals(reason) || "fish_auction".equals(reason)) {
            int at = body.indexOf(": ");
            if (at >= 0) body = body.substring(at + 2);
        }
        for (String part : body.split(", ")) {
            String p = part.trim();
            int x = p.lastIndexOf(" x");
            if (x <= 0) continue;
            try {
                int n = Integer.parseInt(p.substring(x + 2).trim());
                if (n > 0) out.add(new Line(p.substring(0, x).trim(), n));
            } catch (NumberFormatException ignored) {
                // not an item line
            }
        }
        return out;
    }

    /**
     * Splits an amount over the jobs of the lines, by each line's count × unit value (a unit value of 0 or less counts
     * as 1). The parts add up to the amount exactly (the remainder goes to the largest part). No lines: all OTHER.
     */
    public static Map<String, Long> split(List<Line> lines, long amount, Function<String, String> jobOf, ToDoubleFunction<String> unitValue) {
        Map<String, Long> out = new LinkedHashMap<>();
        if (amount <= 0) return out;
        if (lines.isEmpty()) {
            out.put(OTHER, amount);
            return out;
        }
        Map<String, Double> weight = new LinkedHashMap<>();
        double total = 0;
        for (Line l : lines) {
            String job = jobOf.apply(l.item());
            if (job == null || job.isBlank()) job = OTHER;
            double v = unitValue.applyAsDouble(l.item());
            double w = l.count() * (v > 0 ? v : 1);
            weight.merge(job, w, Double::sum);
            total += w;
        }
        long given = 0;
        String largest = null;
        for (Map.Entry<String, Double> e : weight.entrySet()) {
            long part = (long) Math.floor(amount * e.getValue() / total);
            out.put(e.getKey(), part);
            given += part;
            if (largest == null || e.getValue() > weight.get(largest)) largest = e.getKey();
        }
        if (given != amount) out.merge(largest, amount - given, Long::sum);
        return out;
    }
}
