package dev.stsv.economy.hand;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/**
 * 일꾼 (hands.yml, 3.198.0): one worker a work (농사 · 낚시 · 채광), Lv1~30 by work hours and a 교육 fee each level, and the
 * numbers shown to the owner of the server (2026-12-15): Lv1 about 500 G an hour, Lv30 about 1.5만; about 600 work hours and
 * 3,000만 G of 교육 to the top; the farm's Lv1 well under what one chunk grows (the early farm was far too much).
 */
class HandSpecTest {

    static HandSpec spec() {
        Path file = Path.of(System.getProperty("stsv.content")).resolve("economy/hands.yml");
        List<String> problems = new ArrayList<>();
        HandSpec s = HandSpec.parse(YamlConfiguration.loadConfiguration(file.toFile()), problems);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
        return s;
    }

    @Test
    void theRealFileParses() {
        HandSpec s = spec();
        assertEquals(List.of("farm", "fish", "mine"), List.copyOf(s.jobs().keySet()));
        assertEquals(100_000, s.hire());
        assertEquals(30, s.maxLevel());
        assertEquals(29, s.hours().size());
        assertEquals(29, s.fees().size());
        assertEquals(List.of(200_000L, 800_000L, 2_000_000L, 6_000_000L), s.upgrade());
        assertTrue(s.surnames().size() > 10);
        for (HandSpec.Job j : s.jobs().values()) {
            assertTrue(j.look(0).startsWith("economy:entity/bus/hand_" + j.id()), j.look(0));
            assertTrue(j.look(1).endsWith(" slim"), j.look(1));
            assertTrue(j.high() > j.low(), j.id());
        }
    }

    @Test
    void sixHundredHoursAndThreeThousandManToTheTop() {
        HandSpec s = spec();
        double to10 = 0, to20 = 0, all = 0;
        long fees = 0;
        for (int lv = 1; lv < 30; lv++) {
            all += s.need(lv);
            if (lv < 10) to10 += s.need(lv);
            if (lv < 20) to20 += s.need(lv);
            fees += s.fee(lv);
            assertTrue(s.fee(lv) > 0 && s.need(lv) > 0, "Lv" + lv);
            if (lv > 1) assertTrue(s.fee(lv) >= s.fee(lv - 1), "교육 never gets cheaper at Lv" + lv);
        }
        assertEquals(74, to10, 1e-9);
        assertEquals(275, to20, 1e-9);
        assertEquals(601, all, 1e-9);
        assertTrue(fees > 28_000_000 && fees < 32_000_000, "교육 " + fees);
        assertEquals(30_000, s.fee(1));
        assertEquals(5_000_000, s.fee(29));
        assertEquals(-1, s.fee(30));
        assertEquals(0, s.need(30), 1e-9);
    }

    @Test
    void theOldWorkersHoursGiveTheirLevel() {
        HandSpec s = spec();
        assertArrayEquals(new double[]{1, 0}, s.levelFor(0), 1e-9);
        assertArrayEquals(new double[]{1, 2.5}, s.levelFor(2.5), 1e-9);
        assertArrayEquals(new double[]{2, 0}, s.levelFor(3), 1e-9);
        assertArrayEquals(new double[]{10, 1}, s.levelFor(75), 1e-9);
        assertEquals(30, s.levelFor(10_000)[0], 1e-9);
    }

    @Test
    void anHourOfWorkFromLevelOneToThirty() {
        HandSpec s = spec();
        HandSpec.Job farm = s.jobs().get("farm"), fish = s.jobs().get("fish"), mine = s.jobs().get("mine");
        assertEquals(100, s.perHour(farm, 1, 1), 1e-9);
        assertEquals(3000, s.perHour(farm, 30, 1), 1e-9);
        assertEquals(30, s.perHour(fish, 1, 1), 1e-9);
        assertEquals(380, s.perHour(fish, 30, 1), 1e-9);
        assertEquals(50, s.perHour(mine, 1, 1), 1e-9);
        assertEquals(400, s.perHour(mine, 30, 1), 1e-9);
        for (HandSpec.Job j : s.jobs().values()) {
            for (int lv = 2; lv <= 30; lv++) assertTrue(s.perHour(j, lv, 1) > s.perHour(j, lv - 1, 1), j.id() + " Lv" + lv);
        }
        // the farm's Lv1 is a fifth of what one full chunk grows in an hour (about 500 harvests): no more than a farmer
        assertTrue(s.perHour(farm, 1, 1) <= 500 / 5.0);
        // a farm Lv10 does about one chunk's growth, and from then it works the 3×3 chunks round the 관리소
        double lv10 = s.perHour(farm, 10, 1);
        assertTrue(lv10 > 450 && lv10 < 650, "farm Lv10 " + lv10);
        assertEquals(0, s.reach(farm, 9));
        assertEquals(1, s.reach(farm, 10));
        assertEquals(0, s.reach(fish, 30));
        assertEquals(1.0, s.owner(false, 30), 1e-9);
        assertEquals(1.1, s.owner(true, 15), 1e-9);
        assertEquals(1.2, s.owner(true, 30), 1e-9);
    }

    @Test
    void rareFishFromOnePercentToAFifth() {
        HandSpec s = spec();
        HandSpec.Job fish = s.jobs().get("fish"), farm = s.jobs().get("farm");
        assertEquals(0.01, s.rare(fish, 1), 1e-9);
        assertEquals(0.20, s.rare(fish, 30), 1e-9);
        for (int lv = 2; lv <= 30; lv++) assertTrue(s.rare(fish, lv) > s.rare(fish, lv - 1));
        assertEquals(0, s.rare(farm, 30), 1e-9);
    }

    @Test
    void deeperMinesOpenAtTenAndTwenty() {
        HandSpec s = spec();
        HandSpec.Job mine = s.jobs().get("mine");
        assertEquals(List.of("shallow"), s.open(mine, 1).stream().map(HandSpec.Depth::id).toList());
        assertEquals(List.of("shallow", "deep"), s.open(mine, 10).stream().map(HandSpec.Depth::id).toList());
        assertEquals(List.of("shallow", "deep", "deepest"), s.open(mine, 20).stream().map(HandSpec.Depth::id).toList());
        HandSpec.Depth shallow = mine.depth("shallow"), deepest = mine.depth("deepest");
        assertEquals("coal", shallow.pick(0));
        assertTrue(deepest.ores().containsKey("diamond"));
        assertTrue(!shallow.ores().containsKey("diamond"));
        for (HandSpec.Depth d : mine.depths()) {
            assertTrue(d.total() > 0, d.id());
            assertTrue(d.pick(0.999999) != null, d.id());
            for (String ore : d.ores().keySet()) {
                assertTrue(ore.matches("coal|raw_(copper|iron|gold)|redstone|lapis_lazuli|emerald|diamond"), d.id() + ": " + ore);
            }
        }
    }

    @Test
    void aStoreHoldsHoursOfTheWorkersOwnWork() {
        HandSpec s = spec();
        HandSpec.Job farm = s.jobs().get("farm"), fish = s.jobs().get("fish");
        assertEquals(List.of(4.0, 6.0, 10.0, 16.0, 24.0), s.keep());
        assertEquals(1200, s.capacity(farm, 0, 1));          // 4 h x 100 harvests x 3 crops
        assertEquals(24 * 3000 * 3, s.capacity(farm, 4, 30));
        assertEquals(120, s.capacity(fish, 0, 1));
        for (int t = 1; t <= HandSpec.MAX_TIER; t++) {
            assertTrue(s.capacity(fish, t, 1) > s.capacity(fish, t - 1, 1), "어창 grows at " + t + "강");
            assertTrue(s.upgradeCost(t) > 0);
            if (t > 1) assertTrue(s.upgradeCost(t) > s.upgradeCost(t - 1));
        }
        assertTrue(s.capacity(fish, 0, 20) > s.capacity(fish, 0, 10), "a store grows with its worker");
    }
}
