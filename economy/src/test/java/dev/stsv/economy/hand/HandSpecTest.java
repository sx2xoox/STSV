package dev.stsv.economy.hand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/**
 * 일꾼 (hands.yml): the 숙련 levels, the speed they give, the owner's bonus, and the numbers told to the owner of the server
 * when the 일꾼 were planned (2026-12-15: 농사 50 / 72 / 100 harvests an hour at Lv1 / 5 / 10, 낚시 15 / 22 / 30 fish).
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
        assertEquals(List.of("farm", "fish"), List.copyOf(s.jobs().keySet()));
        assertEquals(50_000, s.hire());
        assertEquals(2, s.dormBase());
        assertEquals(10, s.dormMax());
        assertEquals(HandSpec.MAX_LEVEL - 1, s.hours().size());
        assertEquals(List.of(50_000L, 200_000L, 500_000L, 1_500_000L), s.upgrade());
        assertTrue(s.surnames().size() > 10);
        for (HandSpec.Job j : s.jobs().values()) {
            assertEquals(HandSpec.MAX_TIER + 1, j.size().size(), j.id());
            for (int t = 1; t <= HandSpec.MAX_TIER; t++) assertTrue(j.size(t) > j.size(t - 1), j.id() + " grows at " + t + "강");
            assertTrue(j.look(0).startsWith("economy:entity/bus/hand_" + j.id()), j.look(0));
            assertTrue(j.look(1).endsWith(" slim"), j.look(1));
        }
    }

    @Test
    void levelsComeFromHoursWorked() {
        HandSpec s = spec();
        assertEquals(1, s.level(0));
        assertEquals(1, s.level(5.9));
        assertEquals(2, s.level(6));
        assertEquals(5, s.level(48));
        assertEquals(9, s.level(179.9));
        assertEquals(10, s.level(180));
        assertEquals(10, s.level(10_000));
        assertEquals(6, s.toNext(0), 1e-9);
        assertEquals(0, s.toNext(500), 1e-9);
    }

    @Test
    void speedIsHalfAtLevelOneAndTheOwnersJobAddsUpToAFifth() {
        HandSpec s = spec();
        assertEquals(0.5, s.speed(1), 1e-9);
        assertEquals(1.0, s.speed(10), 1e-9);
        for (int lv = 2; lv <= 10; lv++) assertTrue(s.speed(lv) > s.speed(lv - 1));
        assertEquals(1.0, s.owner(false, 30), 1e-9);
        assertEquals(1.1, s.owner(true, 15), 1e-9);
        assertEquals(1.2, s.owner(true, 30), 1e-9);
        assertEquals(1.2, s.owner(true, 50), 1e-9);
    }

    @Test
    void theHourlyNumbersAreTheOnesShown() {
        HandSpec s = spec();
        HandSpec.Job farm = s.jobs().get("farm"), fish = s.jobs().get("fish");
        assertEquals(50, s.perHour(farm, 1, 1), 1e-9);
        assertEquals(72, Math.round(s.perHour(farm, 5, 1)));
        assertEquals(100, s.perHour(farm, 10, 1), 1e-9);
        assertEquals(15, s.perHour(fish, 1, 1), 1e-9);
        assertEquals(22, Math.round(s.perHour(fish, 5, 1)));
        assertEquals(30, s.perHour(fish, 10, 1), 1e-9);
        assertEquals(120, s.perHour(farm, 10, s.owner(true, 30)), 1e-9);
    }

    @Test
    void aFullStoreIsAboutSixHoursAtFirstAndADayAtTheTop() {
        HandSpec s = spec();
        HandSpec.Job farm = s.jobs().get("farm"), fish = s.jobs().get("fish");
        // 곳간: 64 crops a slot, about 2.7 crops a harvest (HandModule.untilFull)
        double farmHours0 = farm.size(0) * 64 / 2.7 / farm.perHour(), farmHours4 = farm.size(4) * 64 / 2.7 / farm.perHour();
        double fishHours0 = fish.size(0) / fish.perHour(), fishHours4 = fish.size(4) / fish.perHour();
        assertTrue(farmHours0 > 5 && farmHours0 < 8, "곳간 기본 " + farmHours0);
        assertTrue(fishHours0 > 5 && fishHours0 < 8, "어창 기본 " + fishHours0);
        assertTrue(farmHours4 > 22 && farmHours4 < 28, "곳간 4강 " + farmHours4);
        assertTrue(fishHours4 > 22 && fishHours4 < 28, "어창 4강 " + fishHours4);
    }

    @Test
    void upgradesCostMoreEachTier() {
        HandSpec s = spec();
        assertEquals(50_000, s.upgradeCost(1));
        assertEquals(1_500_000, s.upgradeCost(4));
        for (int t = 2; t <= HandSpec.MAX_TIER; t++) assertTrue(s.upgradeCost(t) > s.upgradeCost(t - 1));
    }
}
