package dev.stsv.economy.fishing;

import dev.stsv.economy.job.JobSpec;
import dev.stsv.economy.job.MachineSpec;
import dev.stsv.economy.shop.ShopCatalog;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The content of the fisher's update: the 통발 and 가두리 (water furniture, sold and crafted), the 손질대's tier processing (2026-11:
 * any fish of a rarity becomes that rarity's 생선살, the only fish goods the cooks' dishes take, so cooks buy from fishers), the
 * mill's fish feed (from crops: farmers sell it to fishers), round input counts, and the fisher's job effects.
 */
class FishingGearContentTest {

    /** 흔함 -> 생선살, 보통 -> 고급 생선살, 희귀 -> 특선 생선살, 전설 -> 진귀한 생선살, and the machine tier each opens at. */
    static final Map<String, String> TIER = Map.of("common", "economy:fish_meat", "uncommon", "economy:fine_fish_meat",
            "rare", "economy:prime_fish_meat", "legend", "economy:treasure_fish_meat");
    static final Map<String, Integer> OPENS = Map.of("common", 0, "uncommon", 0, "rare", 1, "legend", 2);
    /** The goods the 손질대 made before the tier processing: kept as items the shop still buys (shop.yml legacy), made by nothing. */
    static final List<String> LEGACY = List.of("economy:cod_fillet", "economy:salmon_fillet", "economy:prepared_puffer",
            "economy:tuna_sashimi", "economy:shrimp_meat", "economy:gwamegi", "economy:gulbi", "economy:hongeo",
            "economy:salted_mackerel", "economy:flatfish_hoe", "economy:dried_fish", "economy:saeujeot");
    /**
     * The fisher's own line (2026-11 말: nine of the old goods made again, on the 손질대): 어묵 반죽 -> 어묵, 액젓 -> 젓갈, 모둠회, 훈제 생선,
     * 전복 숙회, 캐비아 -> 해물 한상. Made of fish, the 손질대's own goods, the fisher's own finds (전복) and what anyone picks up (다시마,
     * 막대기, 통나무): no farm goods, nothing of another job's machine.
     */
    static final List<String> SOLO_LINE = List.of("economy:fish_paste", "economy:fish_sauce", "economy:fishcake", "economy:seabream_sashimi",
            "economy:smoked_salmon", "economy:sukhoe", "economy:jeotgal", "economy:caviar", "economy:seafood_feast");
    static final Set<String> SOLO_EXTRAS = Set.of("minecraft:kelp", "minecraft:stick", "#logs");
    static final Set<Integer> ROUND = Set.of(1, 2, 4, 8, 16, 32, 64);

    static Map<String, MachineSpec> machines() {
        List<String> problems = new ArrayList<>();
        Map<String, MachineSpec> m = MachineSpec.parse(TrapSpecTest.yaml("machines.yml"), problems);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
        return m;
    }

    static List<MachineSpec.Recipe> making(MachineSpec m, String out) {
        return m.recipes().stream().filter(r -> r.output().equals(out)).toList();
    }

    /** Each fish group's rarity (its members are all of one rarity: RulesTest). */
    static Map<String, String> groupRarity() {
        YamlConfiguration y = TrapSpecTest.yaml("machines.yml");
        FishSpec f = FishSpec.parse(TrapSpecTest.yaml("fish.yml"), new ArrayList<>());
        Map<String, String> byItem = new java.util.HashMap<>();
        f.species().values().forEach(sp -> byItem.put(sp.item(), sp.rarity()));
        byItem.put("minecraft:tropical_fish", "common");
        Map<String, String> out = new java.util.HashMap<>();
        for (var g : MachineSpec.groups(y, new ArrayList<>()).values()) {
            String r = byItem.get(g.items().getFirst());
            if (r != null) out.put("#" + g.id(), r);
        }
        return out;
    }

    @Test
    void theFishBenchProcessesAnyFishByRarity() {
        Map<String, MachineSpec> ms = machines();
        Map<String, String> rarity = groupRarity();
        MachineSpec bench = ms.get("fish_bench");
        for (MachineSpec.Recipe r : bench.recipes()) {
            // 4세대: 부레풀 (3강, 어부 승급 재료) · 진상 어란 · 굴비 두름 (4강) take 생선살 and 4세대 재료, not a fish group
            if (SOLO_LINE.contains(r.output())) continue;       // the fisher's own line: theFisherHasALineOfItsOwn
            if (r.tier() >= 4 || r.output().equals("economy:fish_glue")) continue;
            if (r.output().equals("economy:polished_pearl")) {
                assertEquals(Map.of("economy:pearl", 1), r.inputs(), "연마 진주 stays as it was");
                continue;
            }
            if (r.output().equals("economy:dried_pollack")) {
                // 북어포: the one catch dried whole. The stick is what tells its lane from the 생선살 one (명태 alone is #fish_common)
                assertEquals(Map.of("economy:pollack", 4, "minecraft:stick", 1), r.inputs(), "북어포: four 명태 on a skewer");
                assertEquals(0, r.tier(), "any 손질대 dries");
                continue;
            }
            assertEquals(1, r.inputs().size(), r.output() + ": one fish group");
            String g = r.inputs().keySet().iterator().next();
            assertTrue(rarity.containsKey(g), r.output() + " takes a fish group: " + g);
            assertEquals(TIER.get(rarity.get(g)), r.output(), g + " makes its rarity's 생선살");
            assertEquals(OPENS.get(rarity.get(g)), r.tier(), g + " opens at its rarity's tier");
        }
        // the tier items come from the 손질대 only; the old goods from nothing
        for (String t : TIER.values()) {
            assertFalse(making(bench, t).isEmpty(), t + " on the 손질대");
            for (MachineSpec m : ms.values()) if (!m.id().equals("fish_bench")) assertTrue(making(m, t).isEmpty(), t + " only on the 손질대");
        }
        for (String old : LEGACY) for (MachineSpec m : ms.values()) assertTrue(making(m, old).isEmpty(), old + " is not made any more");
    }

    /** Every good of the fisher's own line is made on the 손질대 only, from fish, the 손질대's goods and 다시마 / 막대기 / 통나무, and sells in a tab. */
    @Test
    void theFisherHasALineOfItsOwn() {
        Map<String, MachineSpec> ms = machines();
        MachineSpec bench = ms.get("fish_bench");
        FishSpec f = FishSpec.parse(TrapSpecTest.yaml("fish.yml"), new ArrayList<>());
        Set<String> own = new java.util.HashSet<>(groupRarity().keySet());
        f.species().values().forEach(sp -> own.add(sp.item()));
        bench.recipes().forEach(r -> own.add(r.output()));
        own.addAll(SOLO_EXTRAS);
        List<String> problems = new ArrayList<>();
        JobSpec.parse(TrapSpecTest.yaml("jobs.yml"), problems).specials().values().stream().filter(sp -> sp.job().equals("fisher"))
                .forEach(sp -> own.add(sp.item()));
        ShopCatalog shop = ShopCatalog.parse(TrapSpecTest.yaml("shop.yml"), problems);
        Set<String> tabbed = new java.util.HashSet<>();
        shop.sellCategories().forEach(c -> tabbed.addAll(c.items()));
        for (String g : SOLO_LINE) {
            assertEquals(1, making(bench, g).size(), g + " on the 손질대");
            for (MachineSpec m : ms.values()) if (m != bench) assertTrue(making(m, g).isEmpty(), g + " only on the 손질대");
            for (String in : making(bench, g).getFirst().inputs().keySet()) assertTrue(own.contains(in), g + " takes " + in + " (not the fisher's)");
            assertTrue(tabbed.contains(g), g + " sells in a tab");
            assertFalse(LEGACY.contains(g), g);
        }
    }

    @Test
    void cooksCookTheTierItemsAndTheOldGoodsStillSell() {
        Map<String, MachineSpec> ms = machines();
        Map<String, String> rarity = groupRarity();
        // no machine but the 손질대 takes a fish or a fish group; the kitchen's fish dishes take the tier items, each used somewhere
        Set<String> fishGroups = rarity.keySet();
        FishSpec f = FishSpec.parse(TrapSpecTest.yaml("fish.yml"), new ArrayList<>());
        Set<String> fish = new java.util.HashSet<>();
        f.species().values().forEach(sp -> fish.add(sp.item()));
        for (MachineSpec m : ms.values()) {
            if (m.id().equals("fish_bench")) continue;
            for (MachineSpec.Recipe r : m.recipes()) for (String in : r.inputs().keySet()) {
                assertFalse(fishGroups.contains(in) || fish.contains(in), m.id() + " " + r.output() + " takes " + in);
                assertFalse(LEGACY.contains(in), m.id() + " " + r.output() + " takes the old " + in);
            }
        }
        for (String t : TIER.values()) {
            assertTrue(ms.get("kitchen").recipes().stream().anyMatch(r -> r.inputs().containsKey(t)), t + " is cooked");
        }
        // the shop buys the tier items in their tabs, and the old goods only as 예전 물건 (no tab, no codex)
        List<String> problems = new ArrayList<>();
        ShopCatalog shop = ShopCatalog.parse(TrapSpecTest.yaml("shop.yml"), problems);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
        Set<String> tabbed = new java.util.HashSet<>();
        shop.sellCategories().forEach(c -> tabbed.addAll(c.items()));
        for (String t : TIER.values()) assertTrue(tabbed.contains(t), t + " sells in a tab");
        for (String old : LEGACY) {
            assertTrue(shop.sell().containsKey(old), old + " still sells");
            assertFalse(tabbed.contains(old), old + " is in no tab (예전 물건)");
        }
    }

    @Test
    void theNewRecipesTakeRoundCounts() {
        Map<String, MachineSpec> ms = machines();
        Set<String> tier = Set.copyOf(TIER.values());
        for (MachineSpec m : ms.values()) {
            for (MachineSpec.Recipe r : m.recipes()) {
                boolean fishy = tier.contains(r.output()) || r.inputs().keySet().stream().anyMatch(tier::contains)
                        || r.output().equals("economy:fish_feed");
                if (!fishy) continue;
                for (var in : r.inputs().entrySet()) {
                    // crops keep the counts the crop rework set (balance2): only the fish and the tier items are round
                    if (in.getKey().startsWith("#economy:fish_") || tier.contains(in.getKey()) || r.output().equals("economy:fish_feed")) {
                        assertTrue(ROUND.contains(in.getValue()), r.output() + ": " + in.getKey() + " x" + in.getValue());
                    }
                }
            }
        }
        // the feed is the farmer's: made on the mill from crops only, appended (the lanes keep their pinned recipes by number)
        List<MachineSpec.Recipe> feed = making(ms.get("mill"), "economy:fish_feed");
        assertEquals(1, feed.size());
        assertEquals(Set.of("economy:soybean", "economy:corn"), feed.getFirst().inputs().keySet());
        // the last recipe below 4강: the 4세대 recipes are appended after it (pinned lanes keep their numbers)
        // (after it come the 4세대 recipes: 한지, the farmer's promotion item, at 3강, then the 4강 goods)
        assertEquals("economy:fish_feed", ms.get("mill").recipes().stream().filter(r -> r.tier() < 4 && !r.output().equals("economy:hanji")).toList().getLast().output());
    }

    @Test
    void trapsAndPensAreWaterFurnitureSoldAndCrafted() {
        YamlConfiguration items = TrapSpecTest.yaml("items/jobs.yml");
        for (String[] t : new String[][]{{"fish_trap", TrapModule.TRAP, "1"}, {"fish_pen", TrapModule.PEN, "4"}}) {
            ConfigurationSection s = items.getConfigurationSection(t[0]);
            assertNotNull(s, t[0]);
            assertEquals(t[1], s.getString("furniture.behavior"));
            assertFalse(s.getBoolean("furniture.solid", true), t[0] + ": not solid, the water stays");
            assertEquals(Integer.parseInt(t[2]), s.getList("furniture.cells").size());
            assertTrue(Files.exists(TrapSpecTest.PACK.resolve("models/" + s.getString("model") + ".bbmodel")), t[0] + " model");
            assertTrue(Files.exists(TrapSpecTest.PACK.resolve("textures/" + s.getString("icon") + ".png")), t[0] + " icon");
        }
        List<String> problems = new ArrayList<>();
        ShopCatalog shop = ShopCatalog.parse(TrapSpecTest.yaml("shop.yml"), problems);
        long trap = price(shop, "economy:fish_trap"), pen = price(shop, "economy:fish_pen");
        assertTrue(trap > 0 && pen > 0, "both in the shop");
        assertTrue(pen >= 5 * trap, "the pen is the bigger investment");
        assertFalse(shop.sell().containsKey("economy:fish_trap") || shop.sell().containsKey("economy:fish_pen"), "not bought back");
        // only from the shop: no crafting recipe makes them (nor a machine)
        YamlConfiguration recipes = TrapSpecTest.yaml("recipes/jobs.yml");
        for (String k : recipes.getKeys(false)) {
            String result = recipes.isConfigurationSection(k + ".result") ? recipes.getString(k + ".result.item") : recipes.getString(k + ".result");
            assertFalse(List.of("economy:fish_trap", "economy:fish_pen").contains(result), "recipe " + k);
        }
    }

    static long price(ShopCatalog shop, String id) {
        return shop.goods().stream().filter(g -> g.id().equals(id)).mapToLong(ShopCatalog.Good::price).findFirst().orElse(0);
    }

    @Test
    void theFisherHasTheTrapAndBoatEffects() {
        List<String> problems = new ArrayList<>();
        JobSpec j = JobSpec.parse(TrapSpecTest.yaml("jobs.yml"), problems);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
        JobSpec.Job f = j.jobs().get("fisher");
        for (String k : List.of("trap-speed", "trap-uncommon", "trap-rare", "boat-rare")) {
            assertTrue(f.range(k, 30, 30) > f.range(k, 1, 30) && f.range(k, 1, 30) > 0, k + " grows with the level");
            for (JobSpec.Job o : j.jobs().values()) if (o != f) assertEquals(0, o.range(k, 30, 30), o.id() + " has no " + k);
        }
        assertTrue(f.xp("trap", "economy:mackerel") > 0 && f.xp("trap", "economy:mackerel") < f.xp("catch", "economy:mackerel"),
                "a trap's fish is worth less XP than one on the rod");
    }

    @Test
    void aPearlComesUpFromTheSeaAndFromRivers() {
        FishSpec f = FishSpec.parse(TrapSpecTest.yaml("fish.yml"), new ArrayList<>());
        String river = FishSpec.habitat("minecraft:river", false), frozen = FishSpec.habitat("minecraft:frozen_river", false);
        assertEquals("river", river);
        assertEquals("coldriver", frozen);
        assertTrue(f.pearlChance(river) > 0, "a river's rare bite can be a pearl");
        assertTrue(f.pearlChance(frozen) > 0, "a frozen river's too");
        assertEquals(f.pearl(), f.pearlChance(FishSpec.habitat("minecraft:ocean", false)), 1e-12);
        assertEquals(f.pearl(), f.pearlChance(FishSpec.habitat("minecraft:beach", false)), 1e-12);
        for (String none : List.of("minecraft:swamp", "minecraft:jungle", "minecraft:lush_caves"))
            assertEquals(0, f.pearlChance(FishSpec.habitat(none, false)), none);
        assertEquals(0, f.pearlChance(FishSpec.habitat("minecraft:river", true)), "underground water: a cave");
    }
}
