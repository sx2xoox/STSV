package dev.stsv.economy.assets;

import dev.stsv.economy.accessory.Accessory;
import dev.stsv.economy.accessory.AccessorySpec;
import dev.stsv.economy.shop.ShopCatalog;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 관리자 자산: values, nesting one level deep, totals per category, the accessory estimate, the JSON. */
class AssetsTest {

    static Assets.Line l(String key, int n, double unit, Assets.Line... inside) {
        return new Assets.Line(key, key, n, unit, 0, List.of(inside), null);
    }

    @Test
    void valueIsCountTimesShopPriceAndUnpricedOnlyCounts() {
        Assets.Line diamonds = l("minecraft:diamond", 12, 150);
        Assets.Line dirt = l("minecraft:dirt", 64, 0);
        assertEquals(1800, diamonds.value());
        assertEquals(0, dirt.value());
        assertEquals(64, dirt.unpriced());
        assertEquals(0, diamonds.unpriced());
        Assets.Part p = Assets.Part.of(Assets.Category.INVENTORY, List.of(diamonds, dirt), 1, null);
        assertEquals(1800, p.value());
        assertEquals(76, p.items());
        assertEquals(64, p.unpriced());
    }

    @Test
    void whatABoxHoldsCountsOneLevelDeep() {
        // a shulker box (no price) holding 3 stacks of rubies and a bundle; the bundle's own contents are the second level
        Assets.Line bundle = l("minecraft:bundle", 1, 0);   // read at depth 1: its contents are not looked at
        Assets.Line box = l("minecraft:shulker_box", 1, 0, l("economy:ruby", 64, 40), l("economy:ruby", 10, 40), bundle);
        assertEquals(74 * 40, box.value());
        assertEquals(1 + 74 + 1, box.items());
        assertEquals(2, box.unpriced(), "the box and the bundle themselves");
        List<Assets.Top> top = Assets.top(List.of(box, l("economy:ruby", 6, 40)), 10);
        assertEquals("economy:ruby", top.getFirst().key());
        assertEquals(80, top.getFirst().count());
        assertEquals(3200, top.getFirst().value());
        assertEquals(3, top.size());
    }

    @Test
    void chequesAndMoneyAtFaceValue() {
        Assets.Line cheque = new Assets.Line(ItemLines.CHEQUE, "수표", 2, 0, 500_000, List.of(), null);
        assertEquals(500_000, cheque.value());
        assertEquals(0, cheque.unpriced());
        Assets.Part money = Assets.Part.of(Assets.Category.ESCROW, List.of(Assets.Line.money("경매 입찰", 30_000), Assets.Line.money("구매 주문", 12_000)), 1, null);
        assertEquals(42_000, money.value());
        assertEquals(0, money.items());
        assertTrue(Assets.top(money.lines(), 5).isEmpty(), "money is no item");
    }

    @Test
    void sheetTotalsAndJoinedParts() {
        UUID u = UUID.randomUUID();
        Assets.Box chest = new Assets.Box("world", 1, 64, 2, "상자", false, 5000, 30, 4, 100, List.of(l("economy:ruby", 125, 40)));
        Assets.Box old = new Assets.Box("world", 9, 64, 9, "통", false, 700, 7, 0, 50, null);
        List<Assets.Part> parts = new ArrayList<>();
        parts.add(Assets.Part.of(Assets.Category.BALANCE, List.of(Assets.Line.money("잔고", 10_000)), 200, null));
        parts.add(Assets.Part.boxes(Assets.Category.LAND_BOX, List.of(chest, old), 200, "본 때 기준"));
        parts.add(Assets.Part.of(Assets.Category.MACHINE, List.of(l("economy:ruby", 1, 40)), 200, "a"));
        parts.add(Assets.Part.of(Assets.Category.MACHINE, List.of(l("economy:ruby", 2, 40)), 150, "b"));
        Assets.Sheet s = Assets.sheet(u, "가", 200, parts, false);
        assertEquals(10_000 + 5700 + 120, s.total());
        assertEquals(50, s.parts().get(Assets.Category.LAND_BOX).checked(), "the oldest sighting");
        assertEquals(37, s.parts().get(Assets.Category.LAND_BOX).items());
        assertEquals(120, s.value(Assets.Category.MACHINE));
        assertEquals("a · b", s.parts().get(Assets.Category.MACHINE).note());
        assertEquals(0L, s.values().get(Assets.Category.STOCK));

        String json = AssetJson.detail(s, ms -> "t" + ms);
        assertTrue(json.startsWith("{\"id\":\"" + u + "\""));
        assertTrue(json.contains("\"boxCount\":2"));
        assertTrue(json.contains("\"total\":15820"));
        assertEquals(json.chars().filter(c -> c == '{').count(), json.chars().filter(c -> c == '}').count());
        assertEquals(json.chars().filter(c -> c == '[').count(), json.chars().filter(c -> c == ']').count());
    }

    @Test
    void categoryIdsRoundTrip() {
        for (Assets.Category c : Assets.Category.values()) {
            assertSame(c, Assets.Category.of(c.id()));
            assertTrue(c.id().length() <= 16, "fits eco_asset_daily.category");
        }
    }

    @Test
    void accessoryEstimateIsWhatWasPutIn() {
        List<String> problems = new ArrayList<>();
        AccessorySpec spec = AccessorySpec.parse(YamlConfiguration.loadConfiguration(Path.of("content/economy/accessories.yml").toFile()), problems);
        ShopCatalog shop = ShopCatalog.parse(YamlConfiguration.loadConfiguration(Path.of("content/economy/shop.yml").toFile()), problems);
        Map<String, ShopCatalog.SellEntry> sell = shop.sell();
        ItemLines il = new ItemLines(k -> sell.containsKey(k) ? sell.get(k).base() : 0, spec);
        AccessorySpec.Grade g = spec.grades().get("treasure");
        assertNotNull(g);
        Accessory a = new Accessory(UUID.randomUUID(), spec.effects().keySet().iterator().next(), "treasure", 0.9);
        a.enhance = 5;
        a.refines = 1;
        long expect = 0;
        for (int to = 1; to <= 5; to++) expect += spec.enhanceCost(g, to);
        expect += g.refine();
        double frag = sell.containsKey(spec.fragmentItem()) ? sell.get(spec.fragmentItem()).base() : 0;
        double stone = sell.containsKey(spec.stone()) ? sell.get(spec.stone()).base() : 0;
        expect += Math.round(spec.dismantleFragments(g) * frag) + Math.round(spec.dismantleStones(g, 5) * stone);
        assertEquals(expect, il.accessoryValue(a));
        assertTrue(il.accessoryValue(a) > g.refine());
        Accessory plain = new Accessory(UUID.randomUUID(), a.effect, "treasure", 0.5);
        assertTrue(il.accessoryValue(plain) < il.accessoryValue(a), "+0 is worth less than +5");
        assertEquals(0, il.accessoryValue(new Accessory(UUID.randomUUID(), a.effect, "nope", 0.5)), "an unknown grade");
    }

    @Test
    void quietHours() {
        assertArrayEquals(new int[]{3, 7}, AssetModule.hours("3-7"));
        assertArrayEquals(new int[]{22, 4}, AssetModule.hours(" 22 - 4 "));
        assertArrayEquals(new int[]{3, 7}, AssetModule.hours("soon"));
        assertArrayEquals(new int[]{3, 7}, AssetModule.hours("3-99"));
    }
}
