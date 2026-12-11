package dev.stsv.economy.assets;

import dev.stsv.economy.factory.CompanyGoods;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 관리자 자산 회사: the goods inside a company, place by place, and its money; the factory itself is not valued. */
class CompanyLinesTest {

    static final String RICE = "economy:rice", PAPER = "economy:hanji", JUNK = "minecraft:dirt";
    static final String PALLET = "economy:pallet_farmer_l_1", BEST = "economy:pallet_farmer_l_3";

    static final CompanyLines.Prices PRICES = new CompanyLines.Prices() {
        @Override
        public double stock(String id) {
            return switch (id) {
                case RICE -> 30;
                case PAPER -> 120;     // the shop never buys it: the jobs.yml 거래 참고가
                default -> 0;
            };
        }

        @Override
        public double pallet(String id) {
            return switch (id) {
                case PALLET -> 27_000;
                case BEST -> 29_700;
                default -> 0;
            };
        }

        @Override
        public String name(String id) {
            return id.substring(id.indexOf(':') + 1);
        }

        @Override
        public Object item(String id, int count) {
            return null;
        }
    };

    static CompanyGoods company(String name, boolean second, Map<String, Integer> stock, Map<String, Integer> rack, Map<String, Integer> hold,
                                Map<String, Integer> pile, Map<String, Integer> forks, List<CompanyGoods.Making> making, long vault, long deposits) {
        return new CompanyGoods(name, second, "world", 100, 64, -200, stock, rack, hold, pile, forks, making, vault, deposits, deposits > 0 ? 2 : 0);
    }

    @Test
    void everyPlaceInsideIsCountedAndEmptyOnesLeftOut() {
        CompanyGoods c = company("바다상사", false, Map.of(RICE, 500, PAPER, 10, JUNK, 3), Map.of(PALLET, 2, BEST, 1), Map.of(PALLET, 1),
                Map.of(), Map.of(BEST, 2), List.of(new CompanyGoods.Making(1, "농산 모듬 팔레트 (대)", PALLET, 30_000, 3, 8)), 1_000_000, 4_500);
        List<Assets.Box> boxes = CompanyLines.boxes(List.of(c), PRICES, 77);
        List<String> kinds = boxes.stream().map(Assets.Box::kind).toList();
        assertEquals(List.of("입고장 · 바다상사", "가공 중 · 바다상사", "출하 랙 · 바다상사", "적재 임시 보관 · 바다상사", "지게차 위 · 바다상사",
                "금고 · 바다상사", "계약 보증금 · 바다상사"), kinds, "the empty ④ pile is left out");

        Assets.Box stock = boxes.get(0);
        assertEquals(500 * 30 + 10 * 120, stock.value());
        assertEquals(513, stock.items());
        assertEquals(3, stock.unpriced(), "dirt has no price");
        assertEquals("world", stock.world());
        assertEquals(100, stock.x());
        assertEquals(77, stock.seen());
        assertEquals(RICE, stock.lines().getFirst().key(), "dearest place first");

        assertEquals(30_000, boxes.get(1).value(), "a pallet on the line: the 원료값 put in");
        assertEquals(1, boxes.get(1).items());
        assertEquals(0, boxes.get(1).unpriced());
        assertTrue(boxes.get(1).lines().getFirst().name().contains("1번 라인 · 가공 3/8"));
        assertNotEquals(PALLET, boxes.get(1).lines().getFirst().key(), "not summed with the finished pallets");

        assertEquals(2 * 27_000 + 29_700, boxes.get(2).value(), "finished pallets: what a 수출항 pays");
        assertEquals(27_000, boxes.get(3).value());
        assertEquals(2 * 29_700, boxes.get(4).value());
        assertEquals(1_000_000, boxes.get(5).value());
        assertEquals(0, boxes.get(5).items(), "money is no item");
        assertEquals(4_500, boxes.get(6).value());

        List<Assets.Line> sum = CompanyLines.summary(boxes);
        assertEquals(List.of("입고 (입고장 재료)", "가공 중", "출고 (다 만든 팔레트)", "금고", "계약 보증금"), sum.stream().map(Assets.Line::name).toList());
        assertEquals(500 * 30 + 10 * 120, sum.get(0).value());
        assertEquals(30_000, sum.get(1).value());
        assertEquals(2 * 27_000 + 29_700 + 27_000 + 2 * 29_700, sum.get(2).value(), "rack, hold and forks are all 출고");
        assertEquals(1_000_000, sum.get(3).value());
        assertEquals(4_500, sum.get(4).value());

        Assets.Part part = Assets.Part.boxes(Assets.Category.COMPANY, boxes, 77, "지금");
        long all = 500 * 30 + 10 * 120 + 30_000 + 2 * 27_000 + 29_700 + 27_000 + 2 * 29_700 + 1_000_000 + 4_500;
        assertEquals(all, part.value());
        assertEquals(513 + 1 + 3 + 1 + 2, part.items());
        assertEquals(3, part.unpriced());
    }

    @Test
    void twoFactoriesAreToldApartAndNothingInsideIsNothing() {
        CompanyGoods one = company("바다상사", false, Map.of(RICE, 10), Map.of(), Map.of(), Map.of(), Map.of(), List.of(), 0, 0);
        CompanyGoods two = company("바다물산", true, Map.of(), Map.of(PALLET, 1), Map.of(), Map.of(), Map.of(), List.of(), 0, 0);
        List<Assets.Box> boxes = CompanyLines.boxes(List.of(one, two), PRICES, 1);
        assertEquals(List.of("입고장 · 바다상사 (1공장)", "출하 랙 · 바다물산 (2공장)"), boxes.stream().map(Assets.Box::kind).toList());

        CompanyGoods empty = company("빈회사", false, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of(), 0, 0);
        assertTrue(CompanyLines.boxes(List.of(empty), PRICES, 1).isEmpty());
        assertTrue(CompanyLines.boxes(List.of(), PRICES, 1).isEmpty());

        CompanyGoods moving = new CompanyGoods("이사중", false, null, 0, 0, 0, Map.of(RICE, 1), Map.of(), Map.of(), Map.of(), Map.of(), List.of(), 0, 0, 0);
        assertEquals("?", CompanyLines.boxes(List.of(moving), PRICES, 1).getFirst().world(), "being moved: no place");
    }

    @Test
    void theCompanyIsInTheTotalAndThePage() {
        CompanyGoods c = company("바다상사", false, Map.of(RICE, 100), Map.of(PALLET, 1), Map.of(), Map.of(), Map.of(), List.of(), 50_000, 0);
        UUID u = UUID.randomUUID();
        Assets.Sheet s = Assets.sheet(u, "가", 5, List.of(
                Assets.Part.of(Assets.Category.BALANCE, List.of(Assets.Line.money("잔고", 1_000)), 5, null),
                Assets.Part.boxes(Assets.Category.COMPANY, CompanyLines.boxes(List.of(c), PRICES, 5), 5, "지금 모습")), true);
        assertEquals(1_000 + 3_000 + 27_000 + 50_000, s.total());
        assertEquals(3_000 + 27_000 + 50_000, s.value(Assets.Category.COMPANY));
        assertEquals("company", Assets.Category.COMPANY.id());
        assertSame(Assets.Category.COMPANY, Assets.Category.of("company"));

        String json = AssetJson.detail(s, ms -> "t" + ms);
        assertTrue(json.contains("\"id\":\"company\",\"name\":\"회사\""), json);
        assertTrue(json.contains("\"kind\":\"출하 랙 · 바다상사\""), json);
        assertTrue(json.contains("\"catName\":\"회사\""), json);
        assertTrue(json.contains("\"boxCount\":3"), json);
        assertTrue(json.contains("\"lines\":[{\"name\":\"입고 (입고장 재료)\",\"value\":3000},{\"name\":\"출고 (다 만든 팔레트)\",\"value\":27000},"
                + "{\"name\":\"금고\",\"value\":50000}]"), json);
    }
}
