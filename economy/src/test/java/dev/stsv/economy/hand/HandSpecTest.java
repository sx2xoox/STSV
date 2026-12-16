package dev.stsv.economy.hand;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/**
 * 일꾼 (hands.yml, 3.200.0): workers from 계약서 of the 신화 상점, at the speed of a vanilla player with good tools (the plan
 * the owner of the server took, 2026-12-16): 채광 14,400 blocks an hour with the ores' vanilla chances and drops, 낚시 three rods of
 * 8.5 s, 농사 a plant a second, all cut by 15% in 3.205.0 (the owner: "채굴 및 수확량 한 15% 정도만 너프"): 채광 12,240 blocks, 낚시
 * 10 s a rod, 농사 85% of its harvests into the 곳간; 4 hours of work and 2 of rest at 0 points; 3 points at Lv1 and one each even level (18 at Lv30);
 * Lv10 at 74 work hours, Lv20 at 275, Lv30 at 601; a 창고 holds 4 / 6 / 10 / 16 / 24 hours of its worker's work.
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
        assertTrue(s.open());
        assertEquals(List.of("farm", "fish", "mine"), List.copyOf(s.jobs().keySet()));
        assertEquals(30, s.maxLevel());
        assertEquals(29, s.hours().size());
        assertEquals(1_000_000, s.respec());
        assertEquals(List.of(200_000L, 800_000L, 2_000_000L, 6_000_000L), s.upgrade());
        assertEquals("economy:hand_dorm", s.dorm());
        assertEquals("economy:hand_stake", s.stake());
        assertTrue(s.surnames().size() > 10);
        for (HandSpec.Job j : s.jobs().values()) {
            assertEquals("economy:hand_contract_" + j.id(), j.contract());
            assertEquals(4, j.looks().size(), j.id() + ": four looks");
            assertTrue(j.look(0).startsWith("economy:entity/bus/hand_" + j.id()), j.look(0));
            assertTrue(j.look(1).endsWith(" slim"), j.look(1));
            assertTrue(j.gear().hat().startsWith("economy:hand_hat_"), j.id() + " wears a hat");
            assertTrue(!j.gear().tool().isBlank() && !j.gear().off().isBlank(), j.id() + " holds something in both hands");
            assertEquals(j, s.byContract(j.contract()));
        }
        assertNull(s.byContract("economy:mythic_stone"));
        assertEquals("economy:mine_entrance", s.job("mine").entrance());
        assertEquals("economy:hand_ore_sack", s.job("mine").gear().carry());
    }

    @Test
    void levelsByWorkHours() {
        HandSpec s = spec();
        assertEquals(74, s.hoursTo(10), 1e-9);
        assertEquals(275, s.hoursTo(20), 1e-9);
        assertEquals(601, s.hoursTo(30), 1e-9);
        assertArrayEquals(new double[]{1, 0}, s.levelFor(0), 1e-9);
        assertArrayEquals(new double[]{2, 0.5}, s.levelFor(3.5), 1e-9);
        assertArrayEquals(new double[]{10, 0}, s.levelFor(74), 1e-9);
        assertArrayEquals(new double[]{30, 0}, s.levelFor(601), 1e-9);
        assertEquals(30, s.levelFor(5000)[0], 1e-9);
        assertEquals(0, s.need(30), 1e-9);
    }

    @Test
    void threePointsAndOneEachEvenLevel() {
        HandSpec s = spec();
        assertEquals(3, s.points(1));
        assertEquals(4, s.points(2));
        assertEquals(4, s.points(3));
        assertEquals(8, s.points(10));
        assertEquals(13, s.points(20));
        assertEquals(18, s.points(30));
    }

    @Test
    void vanillaSpeedsLessFifteenPercentAtZeroPoints() {
        HandSpec s = spec();
        assertEquals(14_400 * 0.85, s.job("mine").base(), 1e-9);
        assertEquals(3 * 3600 / 8.5 * 0.85, s.job("fish").base(), 1e-9);
        assertEquals(3_600, s.job("farm").base(), 1e-9, "the farmer keeps its pace: a small farm's growth limits it first");
        assertEquals(0.85, s.job("farm").yield(), 1e-9);
        assertEquals(1, s.job("mine").yield(), 1e-9);
        assertEquals(1, s.job("fish").yield(), 1e-9);
        assertEquals(3_600 * 3 * 0.85, s.thingsPerHour(s.job("farm"), 0, 0), 1e-9);
        // 채광, ores an hour with every ore on (the plan's table less 15%): coal 288, copper 756, iron 288, gold 144, redstone 648, lapis 468
        HandSpec.Job mine = s.job("mine");
        double[] want = {288, 756, 288, 144, 648, 468, 28.8, 11.52};
        for (int i = 0; i < want.length; i++) want[i] *= 0.85;
        String[] ores = {"coal", "raw_copper", "raw_iron", "raw_gold", "redstone", "lapis_lazuli", "diamond", "emerald"};
        for (int i = 0; i < ores.length; i++) {
            HandSpec.Ore o = mine.ore(ores[i]);
            assertEquals(want[i], mine.base() * o.perBlock() * o.average(), 1e-6, ores[i]);
        }
    }

    @Test
    void statsSpeedLuckEnergy() {
        HandSpec s = spec();
        assertEquals(1.24, s.speedFactor(3), 1e-9);
        assertEquals(12_240 * 1.24, s.perHour(s.job("mine"), 3), 1e-6);
        assertEquals(0.10, s.twice(2), 1e-9);
        assertEquals(1.0, s.twice(40), 1e-9);
        HandSpec.Energy e = s.energy();
        assertEquals(240, e.workMinutes(0), 1e-9);
        assertEquals(120, e.restMinutes(0), 1e-9);
        assertEquals(330, e.workMinutes(3), 1e-9);
        assertEquals(90, e.restMinutes(3), 1e-9);
        assertEquals(510, e.workMinutes(9), 1e-9);
        assertEquals(30, e.restMinutes(9), 1e-9);
        assertEquals(30, e.restMinutes(15), 1e-9, "rest never below 30 minutes");
        assertEquals(16, e.dayHours(0), 1e-9);
        assertEquals(21, e.dayHours(6), 1e-9);
    }

    @Test
    void aStoreHoldsHoursOfTheWorkersOwnWork() {
        HandSpec s = spec();
        assertEquals(List.of(4.0, 6.0, 10.0, 16.0, 24.0), s.keep());
        HandSpec.Job mine = s.job("mine");
        double perHour = s.thingsPerHour(mine, 0, 0);
        assertEquals((long) Math.ceil(4 * perHour), s.capacity(mine, 0, 0, 0));
        assertEquals((long) Math.ceil(24 * perHour), s.capacity(mine, 4, 0, 0));
        assertTrue(s.capacity(mine, 0, 5, 2) > s.capacity(mine, 0, 0, 0), "a stronger worker's 창고 holds more");
        assertEquals(-1, s.upgradeCost(0));
        assertEquals(6_000_000, s.upgradeCost(4));
    }

    @Test
    void anOreTurnedOffIsLeftWhateverItsSpelling() {
        // the filter screen keeps hands.yml's "coal", the 광차 counts "minecraft:coal" (EM 3.203.0: the filter did nothing)
        assertTrue(HandModule.filtered(java.util.Set.of("coal"), "coal"));
        assertTrue(HandModule.filtered(java.util.Set.of("coal"), "minecraft:coal"));
        assertTrue(HandModule.filtered(java.util.Set.of("minecraft:raw_iron"), "raw_iron"));
        assertFalse(HandModule.filtered(java.util.Set.of("coal"), "raw_iron"));
        assertFalse(HandModule.filtered(java.util.Set.of(), "coal"));
    }
}
