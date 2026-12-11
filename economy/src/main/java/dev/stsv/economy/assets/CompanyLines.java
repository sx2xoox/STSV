package dev.stsv.economy.assets;

import dev.stsv.economy.factory.CompanyGoods;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 관리자 자산 회사 (README "관리자 자산"): a company's goods as places ({@link Assets.Box}), one per place in the factory that
 * holds something: 입고장, the lines (가공 중), 출하 랙, 적재 임시 보관, beside ④, on the forks, and its money (금고, 계약
 * 보증금). Not an estimate of the company: only what is inside. Pure (unit-tested).
 *
 * <p>Values: a good in the 입고장 at what the office counts it ({@link Prices#stock}); a finished pallet at what a 수출항 pays
 * ({@link Prices#pallet}); a pallet still on a line at the 원료값 that went into it; money as it is.
 */
public final class CompanyLines {

    private CompanyLines() {}

    /** Prices and pictures (the server's; a test gives its own). */
    public interface Prices {
        /** one of a good in the 입고장 */
        double stock(String id);

        /** one finished pallet */
        double pallet(String id);

        /** a name for people */
        String name(String id);

        /** the item to show for it (count of it), or null */
        Object item(String id, int count);
    }

    /** Every place of these companies that holds something; seen = when it was read. */
    public static List<Assets.Box> boxes(List<CompanyGoods> companies, Prices p, long seen) {
        List<Assets.Box> out = new ArrayList<>();
        boolean two = companies.size() > 1;
        for (CompanyGoods c : companies) {
            String who = c.name() + (two ? (c.second() ? " (2공장)" : " (1공장)") : "");
            add(out, c, "입고장 · " + who, seen, goods(c.stock(), p, false));
            List<Assets.Line> making = new ArrayList<>();
            for (CompanyGoods.Making m : c.making()) {
                making.add(new Assets.Line("making:" + m.pallet(), m.product() + " (" + m.line() + "번 라인 · 가공 " + m.done() + "/" + m.batches() + ")",
                        1, m.raw(), 0, List.of(), p.item(m.pallet(), 1)));
            }
            add(out, c, "가공 중 · " + who, seen, making);
            add(out, c, "출하 랙 · " + who, seen, goods(c.rack(), p, true));
            add(out, c, "적재 임시 보관 · " + who, seen, goods(c.hold(), p, true));
            add(out, c, "1번 라인 ④ 옆 · " + who, seen, goods(c.pile(), p, true));
            add(out, c, "지게차 위 · " + who, seen, goods(c.forks(), p, true));
            if (c.vault() != 0) add(out, c, "금고 · " + who, seen, List.of(Assets.Line.money("회사 금고", c.vault())));
            if (c.deposits() != 0) add(out, c, "계약 보증금 · " + who, seen, List.of(Assets.Line.money("수출 계약 " + c.deals() + "건의 보증금", c.deposits())));
        }
        return out;
    }

    /**
     * The places summed the way an owner thinks of them (as money lines, in this order, none left out when 0 is all there
     * is): 입고 (the 입고장), 가공 중, 출고 (every finished pallet: 출하 랙, 적재 임시 보관, beside ④, on the forks), 금고, 계약
     * 보증금. For the page's 회사 row and the screen's icon.
     */
    public static List<Assets.Line> summary(List<Assets.Box> boxes) {
        Map<String, Long> sum = new java.util.LinkedHashMap<>();
        for (String g : List.of(IN, MAKING, OUT, VAULT, DEPOSIT)) sum.put(g, 0L);
        boolean any = false;
        for (Assets.Box b : boxes) {
            String place = b.kind().contains(" · ") ? b.kind().substring(0, b.kind().indexOf(" · ")) : b.kind();
            String g = switch (place) {
                case "입고장" -> IN;
                case "가공 중" -> MAKING;
                case "금고" -> VAULT;
                case "계약 보증금" -> DEPOSIT;
                default -> OUT;
            };
            sum.merge(g, b.value(), Long::sum);
            any = true;
        }
        List<Assets.Line> out = new ArrayList<>();
        if (any) sum.forEach((g, v) -> {
            if (v != 0) out.add(Assets.Line.money(g, v));
        });
        return out;
    }

    static final String IN = "입고 (입고장 재료)", MAKING = "가공 중", OUT = "출고 (다 만든 팔레트)", VAULT = "금고", DEPOSIT = "계약 보증금";

    private static List<Assets.Line> goods(Map<String, Integer> counts, Prices p, boolean pallets) {
        List<Assets.Line> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            int n = e.getValue();
            if (n <= 0) continue;
            String id = e.getKey();
            double unit = Math.max(0, pallets ? p.pallet(id) : p.stock(id));
            out.add(new Assets.Line(id, p.name(id), n, unit, 0, List.of(), p.item(id, n)));
        }
        out.sort((a, b) -> Long.compare(b.value(), a.value()));
        return out;
    }

    private static void add(List<Assets.Box> out, CompanyGoods c, String kind, long seen, List<Assets.Line> lines) {
        if (lines.isEmpty()) return;
        long v = 0;
        int n = 0, u = 0;
        for (Assets.Line l : lines) {
            v += l.value();
            n += l.items();
            u += l.unpriced();
        }
        out.add(new Assets.Box(c.world() == null ? "?" : c.world(), c.x(), c.y(), c.z(), kind, false, v, n, u, seen, lines));
    }
}
