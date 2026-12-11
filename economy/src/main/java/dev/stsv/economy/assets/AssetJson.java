package dev.stsv.economy.assets;

import dev.stsv.economy.stats.Json;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.LongFunction;

/**
 * 관리자 자산 for the admin web page (the 자산 tab): the ranking with every category, each player's daily totals, the flagged
 * changes and moves (list), and one player's detail (categories, top items, containers with where and when seen). Never an
 * address: the alt flag comes from /관리자 부계정 허용 alone.
 */
public final class AssetJson {

    private AssetJson() {}

    static final int TOP = 30, BOXES = 80;

    static void categories(Json j) {
        j.key("categories").a();
        for (Assets.Category c : Assets.Category.values()) j.o().put("id", c.id()).put("name", c.ko).put("money", c.money).close();
        j.close();
    }

    static String list(List<AssetModule.Summary> sums, Map<UUID, String> names, AssetModule.History h, int today, AssetModule m) {
        Json j = new Json().o();
        j.put("generated", System.currentTimeMillis()).put("today", today).put("from", h.from())
                .put("calendarNote", dev.stsv.economy.stats.RealDates.note(m.calendarOffset()));
        categories(j);
        j.key("days").a();
        for (int d = h.from(); d <= today; d++) j.o().put("day", d).put("date", m.dayLabel(d)).close();
        j.close();
        // each player's total per day
        Map<UUID, Map<Integer, Long>> hist = new HashMap<>();
        for (Map.Entry<Integer, Map<UUID, Long>> e : Jumps.totals(h.rows()).entrySet()) {
            e.getValue().forEach((u, v) -> hist.computeIfAbsent(u, k -> new TreeMap<>()).put(e.getKey(), v));
        }
        j.key("players").a();
        for (AssetModule.Summary s : sums) {
            j.o().put("id", s.player().toString()).put("name", names.getOrDefault(s.player(), s.player().toString().substring(0, 8)))
                    .put("at", s.at()).put("fresh", s.fresh()).put("total", s.total()).put("items", s.items());
            j.key("cats").o();
            for (Assets.Category c : Assets.Category.values()) {
                long v = s.values().getOrDefault(c, 0L);
                if (v != 0) j.put(c.id(), v);
            }
            j.close();
            j.key("hist").a();
            Map<Integer, Long> ph = hist.getOrDefault(s.player(), Map.of());
            for (int d = h.from(); d <= today; d++) j.val(ph.get(d));
            j.close();
            j.put("alt", h.alts().contains(s.player()));
            j.close();
        }
        j.close();
        j.key("jumps").a();
        for (Jumps.Jump x : h.jumps()) {
            Assets.Category c = x.biggest() == null ? null : Assets.Category.of(x.biggest());
            j.o().put("day", x.day()).put("date", m.dayLabel(x.day())).put("id", x.player().toString()).put("name", h.names().getOrDefault(x.player(), "?"))
                    .put("before", x.before()).put("after", x.after()).put("delta", x.delta()).put("pct", x.pct() == null ? null : x.pct() * 100)
                    .put("biggest", c == null ? x.biggest() : c.ko).put("biggestDelta", x.biggestDelta()).close();
        }
        j.close();
        j.key("moves").a();
        for (Jumps.Flagged f : h.moves()) {
            Jumps.Move mv = f.move();
            j.o().put("day", mv.day()).put("date", m.dayLabel(mv.day())).put("from", mv.from().toString()).put("fromName", h.names().getOrDefault(mv.from(), "?"))
                    .put("to", mv.to().toString()).put("toName", h.names().getOrDefault(mv.to(), "?")).put("amount", mv.amount()).put("times", mv.times())
                    .put("fromAlt", f.fromAlt()).put("toAlt", f.toAlt()).close();
        }
        j.close();
        j.put("alts", h.alts().size());
        return j.close().toString();
    }

    /** One player's detail (no history: {@link #withHistory}). */
    public static String detail(Assets.Sheet s, LongFunction<String> date) {
        Json j = new Json().o();
        j.put("id", s.player().toString()).put("name", s.name()).put("at", s.at()).put("atText", date.apply(s.at())).put("online", s.online())
                .put("total", s.total()).put("items", s.items());
        int unpriced = 0;
        List<Assets.Line> all = new ArrayList<>();
        List<Object[]> boxes = new ArrayList<>();
        j.key("parts").a();
        for (Assets.Category c : Assets.Category.values()) {
            Assets.Part p = s.parts().get(c);
            if (p == null) continue;
            unpriced += p.unpriced();
            all.addAll(p.lines());
            for (Assets.Box b : p.boxes()) boxes.add(new Object[]{c, b});
            j.o().put("id", c.id()).put("name", c.ko).put("money", c.money).put("value", p.value()).put("items", p.items())
                    .put("unpriced", p.unpriced()).put("checked", p.checked()).put("checkedText", date.apply(p.checked()))
                    .put("note", p.note()).put("boxes", p.boxes().size());
            // money: its lines; 회사: its places summed (입고 · 가공 중 · 출고 · 금고 · 보증금)
            List<Assets.Line> sums = c.money ? p.lines() : c == Assets.Category.COMPANY ? CompanyLines.summary(p.boxes()) : null;
            if (sums != null) {
                j.key("lines").a();
                for (Assets.Line l : sums) j.o().put("name", l.name()).put("value", l.value()).close();
                j.close();
            }
            j.close();
        }
        j.close();
        j.put("unpriced", unpriced);
        j.key("top").a();
        for (Assets.Top t : Assets.top(all, TOP)) j.o().put("key", t.key()).put("name", t.name()).put("count", t.count()).put("value", t.value()).close();
        j.close();
        boxes.sort(Comparator.comparingLong((Object[] o) -> ((Assets.Box) o[1]).value()).reversed());
        j.put("boxCount", boxes.size());
        j.key("boxes").a();
        for (int i = 0; i < Math.min(BOXES, boxes.size()); i++) {
            Assets.Category c = (Assets.Category) boxes.get(i)[0];
            Assets.Box b = (Assets.Box) boxes.get(i)[1];
            j.o().put("cat", c.id()).put("catName", c.ko).put("kind", b.kind()).put("world", b.world()).put("x", b.x()).put("y", b.y()).put("z", b.z())
                    .put("value", b.value()).put("items", b.items()).put("unpriced", b.unpriced()).put("seen", b.seen()).put("seenText", date.apply(b.seen()))
                    .put("wild", b.wild());
            if (b.lines() != null) {
                j.key("top").a();
                for (Assets.Top t : Assets.top(b.lines(), 3)) j.o().put("name", t.name()).put("count", t.count()).close();
                j.close();
            }
            j.close();
        }
        j.close();
        return j.close().toString();
    }

    /** A detail with the player's per-category daily totals added (the live page). */
    static String withHistory(String detail, List<Jumps.Row> rows, AssetModule m) {
        Map<Integer, Map<String, Long>> by = new TreeMap<>();
        for (Jumps.Row r : rows) by.computeIfAbsent(r.day(), k -> new TreeMap<>()).merge(r.category(), r.value(), Long::sum);
        Json j = new Json();
        j.a();
        by.forEach((day, cats) -> {
            j.o().put("day", day).put("date", m.dayLabel(day));
            long t = 0;
            for (long v : cats.values()) t += v;
            j.put("total", t);
            j.map("cats", cats);
            j.close();
        });
        j.close();
        // detail is an object: put the history in before its closing brace
        return detail.substring(0, detail.length() - 1) + ",\"history\":" + j + "}";
    }
}
