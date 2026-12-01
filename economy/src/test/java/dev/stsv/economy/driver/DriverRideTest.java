package dev.stsv.economy.driver;

import dev.stsv.economy.contract.CargoMeter;
import dev.stsv.economy.dock.Payday;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 동승 · 조수석 (README "기사", drivers.yml ride-along · co-driver): the ride-along 경력 bonus, the 조수석 trait effects and
 * 경력, the larger of two sources, the lines, and the menus' buttons.
 */
class DriverRideTest {

    private static final YamlConfiguration YML = YamlConfiguration.loadConfiguration(Path.of("content/economy/drivers.yml").toFile());

    static DriverRide ride() {
        List<String> problems = new ArrayList<>();
        DriverRide r = DriverRide.parse(YML, problems);
        assertEquals(List.of(), problems);
        return r;
    }

    private static List<DriverSpec.Pick> picks(String... ids) {
        List<DriverSpec.Pick> out = new ArrayList<>();
        for (String id : ids) out.add(DriverSpec.Pick.of(id));
        return out;
    }

    @Test
    void ridingAlongMostOfARunIsTwentyPercentMoreExperience() {
        DriverRide r = ride();
        DriverSpec s = DriverSpecTest.spec();
        assertEquals(0.7, r.rideShare(), 1e-9);
        assertEquals(0.2, r.rideXp(), 1e-9);
        long run = 40 * 60_000L;
        double xp = s.xpFor(7000, List.of());   // 17
        assertEquals(0, r.rideBonus(xp, run * 69 / 100, run), 1e-9);              // 69%: nothing
        assertEquals(17 * 0.2, r.rideBonus(xp, run * 70 / 100, run), 1e-9);       // 70%
        assertEquals(17 * 0.2, r.rideBonus(xp, run * 2, run), 1e-9);              // never more than the whole
        assertEquals(0, r.rideBonus(xp, 0, 0), 1e-9);
        // 성실 (+30%) is another source: they multiply, 17 x 1.3 x 1.2
        double diligent = s.xpFor(7000, picks("diligent"));
        assertEquals(17 * 1.3 * 1.2, diligent + r.rideBonus(diligent, run, run), 1e-9);
        assertEquals(0.5, DriverRide.share(30, 60), 1e-9);
        assertEquals(1, DriverRide.share(90, 60), 1e-9);
    }

    @Test
    void theCoDriversEffectsByTraitAWeakOneHalf() {
        DriverRide r = ride();
        assertEquals(0.5, r.coEffect(picks("cold"), "cold"), 1e-9);       // 신선 감소 −50%
        assertEquals(0.25, r.coEffect(picks("~cold"), "cold"), 1e-9);     // a weak 냉장 전문
        assertEquals(0.3, r.coEffect(picks("hazard"), "hazard"), 1e-9);   // 안정 손실 −30%
        assertEquals(0.15, r.coEffect(picks("racer", "lucky"), "racer"), 1e-9);
        assertEquals(0.04, r.coEffect(picks("haggler"), "haggler"), 1e-9);
        assertTrue(r.coEffect(picks("vault"), "vault") > 0, "금고 전문 takes the cargo check");
        assertEquals(0, r.coEffect(picks("sailor", "merchant", "longhaul", "owl"), "cold"), 1e-9);   // nothing from the others
        assertEquals(0, r.coEffect(picks("cold"), "hazard"), 1e-9);
        // a 위험물 전문 beside you: a 5% bump costs 3.5%
        CargoMeter m = new CargoMeter();
        m.hit(0.05, r.coEffect(picks("hazard"), "hazard"));
        assertEquals(0.965, m.value(), 1e-9);
    }

    @Test
    void halfARunsExperienceForEachSaleWithThemAboard() {
        DriverRide r = ride();
        DriverSpec s = DriverSpecTest.spec();
        assertEquals(8.5, r.coXp(s, 7000, List.of()), 1e-9);                      // 17 / 2
        assertEquals(8.5 * 1.3, r.coXp(s, 7000, picks("diligent")), 1e-9);      // 성실 x 1.3
        assertEquals(5 * 60_000L, r.graceMillis());
    }

    @Test
    void theSameEffectFromTwoSourcesTheLargerOne() {
        assertEquals(0.05, DriverRide.larger(0.05, 0.04), 1e-9);   // a +5% 하역 웃돈 bracelet beats 흥정꾼
        assertEquals(0.04, DriverRide.larger(0.0, 0.04), 1e-9);
        assertEquals(0, DriverRide.larger(-1, 0), 1e-9);
        assertEquals(104_000, Payday.of(100_000, 1, DriverRide.larger(0.02, 0.04)).total());
        assertEquals(105_000, Payday.of(100_000, 1, DriverRide.larger(0.05, 0.04)).total());
    }

    @Test
    void linesComeNowAndThenNeverTheSameTwiceInARow() {
        DriverRide r = ride();
        assertTrue(r.lines().size() >= 8, "about eight ride-along lines");
        assertTrue(r.buddyLines().size() >= 8, "about eight 말동무 lines");
        for (String l : r.lines()) assertTrue(l.length() <= 40, "short: " + l);
        for (int last = -1; last < 8; last++) {
            Set<Integer> seen = new HashSet<>();
            for (int k = 0; k < 100; k++) {
                int i = DriverRide.pick(8, last, k / 100.0);
                assertNotEquals(last, i);
                assertTrue(i >= 0 && i < 8);
                seen.add(i);
            }
            assertEquals(last < 0 ? 8 : 7, seen.size());
        }
        assertEquals(-1, DriverRide.pick(0, -1, 0.5));
        assertEquals(0, DriverRide.pick(1, 0, 0.5));
        long now = 1_000_000;
        assertEquals(now + 3 * 60_000, DriverRide.nextLine(now, r.chatMinutes(), 0));
        assertEquals(now + 6 * 60_000, DriverRide.nextLine(now, r.chatMinutes(), 1));
    }

    @Test
    void theMenusHaveTheButtons() {
        YamlConfiguration menus = YamlConfiguration.loadConfiguration(Path.of("content/economy/menus/drivers.yml").toFile());
        for (String menu : List.of("drivers", "driver")) {
            ConfigurationSection b = menus.getConfigurationSection(menu + ".buttons");
            boolean found = false;
            for (String k : b.getKeys(false)) found |= "driver:codrive".equals(b.getString(k + ".action"));
            assertTrue(found, menu + ": 조수석에 태우기");
            String layout = String.join("", menus.getStringList(menu + ".layout"));
            for (String k : b.getKeys(false)) assertTrue(layout.contains(k), menu + ": button " + k + " is on the layout");
        }
        // the dispatch screen: 같이 타기 on the bottom row, on none of the other buttons
        Set<Integer> slots = Set.of(DriverModule.D_INFO, DriverModule.D_TOGETHER, DriverModule.D_CONFIRM, DriverModule.D_CANCEL);
        assertEquals(4, slots.size());
        for (int s : slots) assertTrue(s >= 36 && s < 54);
    }
}
