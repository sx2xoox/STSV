package dev.stsv.economy.digest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * "자리 비운 사이": what happened to a player while they were away, shown once on their next join. Pure (unit-tested):
 * entries with the same kind and text fold into one line (×n), in the order they first happened; past {@code max}
 * lines the rest is only counted.
 */
public final class Digest {

    private Digest() {}

    /** One stored notice: kind (land, auction, request, rank, stock, ...) and its text (MiniMessage, already filled in). */
    public record Entry(long id, UUID player, String kind, String text, long at) {}

    public record Line(String kind, String text, int times) {}

    /** lines: what is shown; more: notices left out (counted, not shown); total: every notice. */
    public record Summary(List<Line> lines, int more, int total) {
        public boolean empty() {
            return total == 0;
        }
    }

    public static Summary compact(List<Entry> entries, int max) {
        Map<String, Line> folded = new LinkedHashMap<>();
        for (Entry e : entries) {
            String key = e.kind() + "\0" + e.text();
            Line was = folded.get(key);
            folded.put(key, was == null ? new Line(e.kind(), e.text(), 1) : new Line(was.kind(), was.text(), was.times() + 1));
        }
        List<Line> all = new ArrayList<>(folded.values());
        int keep = Math.max(0, Math.min(max, all.size()));
        int more = 0;
        for (int i = keep; i < all.size(); i++) more += all.get(i).times();
        return new Summary(List.copyOf(all.subList(0, keep)), more, entries.size());
    }

    /** The newest id among these (what is cleared once shown: later posts stay for the next join). */
    public static long lastId(List<Entry> entries) {
        long max = 0;
        for (Entry e : entries) max = Math.max(max, e.id());
        return max;
    }
}
