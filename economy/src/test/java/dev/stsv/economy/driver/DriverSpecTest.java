package dev.stsv.economy.driver;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** drivers.yml as docs/plans/5세대_최종안.md 1장 says: the grades, the share and time curves (no cap), education, traits. */
class DriverSpecTest {

    static DriverSpec spec() {
        List<String> problems = new ArrayList<>();
        DriverSpec s = DriverSpec.parse(YamlConfiguration.loadConfiguration(Path.of("content/economy/drivers.yml").toFile()), problems);
        assertEquals(List.of(), problems);
        return s;
    }

    private static List<DriverSpec.Pick> picks(String... ids) {
        List<DriverSpec.Pick> out = new ArrayList<>();
        for (String id : ids) out.add(DriverSpec.Pick.of(id));
        return out;
    }

    @Test
    void theGradesAndHire() {
        DriverSpec s = spec();
        assertEquals(List.of("C", "B", "A", "S"), new ArrayList<>(s.grades().keySet()));
        assertEquals(150_000, s.hirePrice());
        assertEquals(3, s.dormBase());
        assertEquals(8, s.dormMax());
        assertEquals(500_000, s.dormPrice());
        // C 78% · B 18% · A 3.6% · S 0.4%
        assertEquals("C", s.draw(0).id());
        assertEquals("C", s.draw(0.7799).id());
        assertEquals("B", s.draw(0.78).id());
        assertEquals("B", s.draw(0.9599).id());
        assertEquals("A", s.draw(0.96).id());
        assertEquals("A", s.draw(0.9959).id());
        assertEquals("S", s.draw(0.9961).id());
        DriverSpec.Grade c = s.grades().get("C"), b = s.grades().get("B"), a = s.grades().get("A"), top = s.grades().get("S");
        assertEquals(0.10, c.lo(), 1e-9);
        assertEquals(0.22, c.hi(), 1e-9);
        assertEquals(0.20, b.lo(), 1e-9);
        assertEquals(0.40, b.hi(), 1e-9);
        assertEquals(0.38, a.lo(), 1e-9);
        assertEquals(0.65, a.hi(), 1e-9);
        assertEquals(0.62, top.lo(), 1e-9);
        assertEquals(1.00, top.hi(), 1e-9);
        assertTrue(top.announce() && !a.announce());
        // traits: C · B one, A one and a weak one, S two
        assertEquals(1, c.traits());
        assertEquals(1, b.traits());
        assertEquals(2, a.traits());
        assertEquals(1, a.weak());
        assertEquals(2, top.traits());
        assertEquals(0, top.weak());
    }

    @Test
    void theDocsExampleShares() {
        DriverSpec s = spec();
        DriverSpec.Grade c = s.grades().get("C"), b = s.grades().get("B"), a = s.grades().get("A"), top = s.grades().get("S");
        // the middle of C on a 4th-generation vehicle, no education: 40% + 30% x 0.16 = 44.8% (1톤 40만 -> 17.9만)
        assertEquals(0.448, s.ratio(4, c, c.mid(), 0), 1e-9);
        assertEquals(179_200, DriverSpec.share(400_000, s.ratio(4, c, c.mid(), 0)));
        // the middle of S on a 5th-generation vehicle at +10: 55% + 40% x 0.81 + 50%p = 137.4% (no cap)
        assertEquals(1.374, s.ratio(5, top, top.mid(), 10), 1e-9);
        // 구사장 (꼼꼼함 0.98): 94% -> 144% on a 탑차, 69% -> 94% on a 1톤
        assertEquals(0.942, s.ratio(5, top, 0.98, 0), 1e-9);
        assertEquals(1.442, s.ratio(5, top, 0.98, 10), 1e-9);
        assertEquals(0.694, s.ratio(4, top, 0.98, 0), 1e-9);
        assertEquals(0.944, s.ratio(4, top, 0.98, 10), 1e-9);
        // 택배 일 하던 정씨 (B, 꼼꼼함 0.27): 66% -> 78%, 1톤 48% -> 54%
        assertEquals(0.658, s.ratio(5, b, 0.27, 0), 1e-9);
        assertEquals(0.778, s.ratio(5, b, 0.27, 10), 1e-9);
        assertEquals(0.481, s.ratio(4, b, 0.27, 0), 1e-9);
        assertEquals(0.541, s.ratio(4, b, 0.27, 10), 1e-9);
        // 버스 기사 출신 윤씨 (A, 0.52): 1톤 56% -> 66%
        assertEquals(0.556, s.ratio(4, a, 0.52, 0), 1e-9);
        assertEquals(0.656, s.ratio(4, a, 0.52, 10), 1e-9);
        // no share for generations a driver does not take (1 ~ 3, boats)
        assertFalse(s.drives(3));
        assertTrue(s.drives(4) && s.drives(5));
        assertEquals(0, s.ratio(3, c, 0.5, 0), 1e-9);
    }

    @Test
    void theDocsExampleTimes() {
        DriverSpec s = spec();
        DriverSpec.Grade c = s.grades().get("C"), b = s.grades().get("B"), top = s.grades().get("S");
        List<DriverSpec.Pick> none = List.of();
        // a 35-minute round trip on a 탑차: 토박이 김씨 (C, 운전 0.19) 45분 -> 36분, 정씨 (B, 0.34) 42분 -> 31분, 구사장 (S, 1.00) 28분 -> 17분
        assertEquals(45, Math.round(35 * s.timeMultiplier(5, c, 0.19, 0, none, 1000, false, false)));
        assertEquals(36, Math.round(35 * s.timeMultiplier(5, c, 0.19, 10, none, 1000, false, false)));
        assertEquals(42, Math.round(35 * s.timeMultiplier(5, b, 0.34, 0, none, 1000, false, false)));
        assertEquals(31, Math.round(35 * s.timeMultiplier(5, b, 0.34, 10, none, 1000, false, false)));
        assertEquals(28, Math.round(35 * s.timeMultiplier(5, top, 1.0, 0, none, 1000, false, false)));
        assertEquals(17, Math.round(35 * s.timeMultiplier(5, top, 1.0, 10, none, 1000, false, false)));
        // 1톤: the middle of C 59분 -> 47분, of S 43분 -> 26분
        assertEquals(59, Math.round(35 * s.timeMultiplier(4, c, c.mid(), 0, none, 1000, false, false)));
        assertEquals(47, Math.round(35 * s.timeMultiplier(4, c, c.mid(), 10, none, 1000, false, false)));
        assertEquals(43, Math.round(35 * s.timeMultiplier(4, top, top.mid(), 0, none, 1000, false, false)));
        assertEquals(26, Math.round(35 * s.timeMultiplier(4, top, top.mid(), 10, none, 1000, false, false)));
    }

    @Test
    void traitsTakeTheLargerOfTheSameEffect() {
        DriverSpec s = spec();
        DriverSpec.Grade top = s.grades().get("S");
        double base = s.baseTime(5, top, 0.7, 0);
        // 레이서 -8% always; 장거리 -15% only past 8,000 blocks; 올빼미 -20% only at night; never added together
        assertEquals(base * 0.92, s.timeMultiplier(5, top, 0.7, 0, picks("racer"), 5000, false, false), 1e-9);
        assertEquals(base * 0.92, s.timeMultiplier(5, top, 0.7, 0, picks("racer", "longhaul"), 5000, false, false), 1e-9);
        assertEquals(base * 0.85, s.timeMultiplier(5, top, 0.7, 0, picks("racer", "longhaul"), 9000, false, false), 1e-9);
        assertEquals(base * 0.80, s.timeMultiplier(5, top, 0.7, 0, picks("owl", "longhaul"), 9000, true, false), 1e-9);
        assertEquals(base * 0.80, s.timeMultiplier(5, top, 0.7, 0, picks("racer"), 1000, false, true), 1e-9, "an early arrival by luck: -20%");
        // a weak trait (an A's second) works at half
        assertEquals(base * 0.96, s.timeMultiplier(5, top, 0.7, 0, picks("~racer"), 1000, false, false), 1e-9);
        // never under the floor
        assertEquals(0.4, s.timeMultiplier(5, top, 1.0, 10, picks("racer"), 1000, true, true), 1e-9);
        // 행운아 +0.2 luck and 베테랑 +0.1 everything: luck takes the larger, never 0.3; each stat at most 1
        double[] st = s.effective(0.95, 0.5, 0.4, picks("lucky", "veteran"));
        assertEquals(1.0, st[0], 1e-9);
        assertEquals(0.6, st[1], 1e-9);
        assertEquals(0.6, st[2], 1e-9);
        // 흥정꾼 +6% and a lucky +5%: the larger
        assertEquals(0.5 * 1.06, s.payFactor(0.5, picks("haggler"), true), 1e-9);
        assertEquals(0.5 * 1.05, s.payFactor(0.5, picks("racer"), true), 1e-9);
        assertEquals(0.5, s.payFactor(0.5, picks("racer"), false), 1e-9);
        // luck: 5 + 15v % for the bonus, 3 + 12v % to arrive early
        assertEquals(0.2, s.luck().payChance(1.0), 1e-9);
        assertEquals(0.09, s.luck().earlyChance(0.5), 1e-9);
        // 교본: 1, +1 with chance v, +1 with chance v/2; 성실 +50%
        assertEquals(1, s.books(0.3, List.of(), 0.9, 0.9, 0));
        assertEquals(3, s.books(1.0, List.of(), 0.1, 0.1, 0.9));
        assertEquals(5, s.books(1.0, picks("diligent"), 0.1, 0.1, 0.1));
        assertEquals(4, s.books(1.0, picks("diligent"), 0.1, 0.1, 0.9));
        // 성실: experience +30%
        assertEquals(17, s.xpFor(7000, List.of()), 1e-9);
        assertEquals(17 * 1.3, s.xpFor(7000, picks("diligent")), 1e-9);
    }

    @Test
    void traitsAreDrawnWithoutRepeatsAndNeverTheInactiveOnes() {
        DriverSpec s = spec();
        assertFalse(s.traits().get("sailor").active());
        assertFalse(s.traits().get("merchant").active());
        assertEquals(13, s.traits().size());
        Random r = new Random(7);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 3000; i++) {
            for (DriverSpec.Grade g : s.grades().values()) {
                List<DriverSpec.Pick> t = s.drawTraits(g, r);
                assertEquals(g.traits(), t.size());
                assertEquals(t.size(), t.stream().map(DriverSpec.Pick::id).distinct().count(), "no repeats");
                assertEquals(g.weak(), t.stream().filter(DriverSpec.Pick::weak).count());
                if (g.weak() > 0) assertTrue(t.getLast().weak() && !t.getFirst().weak(), "the second is the weak one");
                for (DriverSpec.Pick p : t) {
                    assertTrue(s.traits().get(p.id()).active(), p.id());
                    seen.add(p.id());
                }
            }
        }
        assertEquals(11, seen.size(), "every active trait comes up");
        assertEquals("racer,~longhaul", new Driver(0, java.util.UUID.randomUUID(), "x", "resident", null, "A", 0.5, 0.5, 0.5,
                picks("racer", "~longhaul"), 0, 0, 0, 0, 0, 0, 0).traitCodes());
        assertEquals(picks("racer", "~longhaul"), Driver.traits("racer,~longhaul"));
    }

    @Test
    void educationLevelsAndCosts() {
        DriverSpec s = spec();
        DriverSpec.Grade c = s.grades().get("C"), b = s.grades().get("B"), a = s.grades().get("A"), top = s.grades().get("S");
        assertEquals(10, s.steps().size());
        assertEquals(6, s.dropFrom());
        assertEquals("economy:guard_charm", s.charm());
        assertEquals("economy:driver_manual", s.book());
        assertEquals(16_320, s.eduCost(a, 1));
        assertEquals(1_134_000, s.eduCost(a, 10));
        assertEquals(Math.round(16_320 * 0.3), s.eduCost(c, 1));
        assertEquals(Math.round(1_134_000 * 1.5), s.eduCost(top, 10));
        assertEquals(27, s.eduBooks(10));
        assertEquals(0.95, s.eduChance(1), 1e-9);
        assertEquals(0.19, s.eduChance(10), 1e-9);
        // what +10 costs on average (every step tried until it succeeds): about 1,156만 for A, 347만 for C, 326 교본 for anyone
        double gold = 0, books = 0;
        for (int to = 1; to <= 10; to++) {
            gold += s.eduCost(a, to) / s.eduChance(to);
            books += s.eduBooks(to) / s.eduChance(to);
        }
        assertEquals(1156, Math.round(gold / 10_000));
        assertEquals(326, Math.round(books));
        // the share each step adds: C +0.8%p · B +1.2%p · A +2.0%p · S +5.0%p (a 4th-generation vehicle: half); time -2 · -2.5 · -3 · -4%
        assertEquals(0.08, s.ratio(5, c, 0.2, 10) - s.ratio(5, c, 0.2, 0), 1e-9);
        assertEquals(0.12, s.ratio(5, b, 0.2, 10) - s.ratio(5, b, 0.2, 0), 1e-9);
        assertEquals(0.20, s.ratio(5, a, 0.2, 10) - s.ratio(5, a, 0.2, 0), 1e-9);
        assertEquals(0.50, s.ratio(5, top, 0.2, 10) - s.ratio(5, top, 0.2, 0), 1e-9);
        assertEquals(0.25, s.ratio(4, top, 0.2, 10) - s.ratio(4, top, 0.2, 0), 1e-9);
        assertEquals(0.80, s.baseTime(5, c, 0.2, 10) / s.baseTime(5, c, 0.2, 0), 1e-9);
        assertEquals(0.60, s.baseTime(5, top, 0.2, 10) / s.baseTime(5, top, 0.2, 0), 1e-9);
        // levels: 10 x (n-1)², Lv1 +3, Lv10 +6, Lv20 +10, at most Lv30
        assertEquals(0, s.xpFor(1), 1e-9);
        assertEquals(810, s.xpFor(10), 1e-9);
        assertEquals(3610, s.xpFor(20), 1e-9);
        assertEquals(1, s.levelFor(0));
        assertEquals(10, s.levelFor(810));
        assertEquals(30, s.levelFor(1e9));
        assertEquals(3, s.eduCap(1));
        assertEquals(3, s.eduCap(9));
        assertEquals(6, s.eduCap(10));
        assertEquals(10, s.eduCap(20));
        assertEquals(10, s.eduCap(30));
        // 연수: A 240,000 (C x 0.3 = 72,000: three of them about 22만), 3 times, 교본 6 · 15; 재교육 +15% each time
        assertEquals(3, s.refines());
        assertEquals(72_000, s.refineCost(c));
        assertEquals(360_000, s.refineCost(top));
        assertEquals(6, s.refineBooks(0));
        assertEquals(15, s.refineBooks(1));
        assertEquals(15, s.refineBooks(5));
        assertEquals(240_000, s.retrainCost(a, 0));
        assertEquals(276_000, s.retrainCost(a, 1));
        assertEquals(Math.round(240_000 * 0.5 * 1.15 * 1.15), s.retrainCost(b, 2));
    }

    @Test
    void slotsAndNight() {
        DriverSpec s = spec();
        assertEquals(1, s.slots(4, 0), "one 4th-generation run at a time");
        assertEquals(1, s.slots(4, 5));
        // 5th generation: one per semi truck owned, never under one (탑차 · 트랙터 are 5th generation without being semi trucks)
        assertEquals(1, s.slots(5, 0), "no semi truck: a 탑차 can still go");
        assertEquals(1, s.slots(5, 1));
        assertEquals(2, s.slots(5, 2));
        assertEquals(3, s.slots(5, 7), "at most three");
        assertEquals(3, s.slots(5, Integer.MAX_VALUE), "not counted yet: the most");
        assertEquals(1, s.slots(5, -1));
        assertEquals(0, s.slots(3, 2), "no such generation");
        assertEquals(4, DriverSpec.slotGroup(4));
        assertEquals(5, DriverSpec.slotGroup(5));
        assertEquals(5, DriverSpec.slotGroup(6));
        // what the dispatch screen says may still go: the 4th slot, and the 5th's only with a 5th-generation vehicle
        assertEquals(1, s.freeSlots(false, 0, 0, 0));
        assertEquals(0, s.freeSlots(false, 0, 1, 0));
        assertEquals(2, s.freeSlots(true, 0, 0, 0), "a 탑차 and a 1-ton truck");
        assertEquals(1, s.freeSlots(true, 0, 0, 1));
        assertEquals(4, s.freeSlots(true, 3, 0, 0));
        assertEquals(1, s.freeSlots(true, 3, 1, 2));
        assertEquals(0, s.freeSlots(true, 2, 1, 5), "never under none");
        assertTrue(s.night(18_000));
        assertTrue(s.night(13_000));
        assertFalse(s.night(23_000));
        assertFalse(s.night(6_000));
        assertTrue(s.night(18_000 + 24_000 * 5));
    }

    /** A trait's words carry its numbers, a weak one (an A's second) its halved ones. */
    @Test
    void traitWordsShowTheNumbersAWeakOneHalved() {
        DriverSpec s = spec();
        assertEquals("운송 시간 −8%", s.traits().get("racer").describe(false));
        assertEquals("운송 시간 −4%", s.traits().get("racer").describe(true));
        assertEquals("먼 하역장 시간 −7.5%", s.traits().get("longhaul").describe(true));
        assertEquals("밤에 출발하면 시간 −20%", s.traits().get("owl").describe(false));
        assertEquals("받는 돈 +3%", s.traits().get("haggler").describe(true));
        assertEquals("경력 +30% · 교본 +50%", s.traits().get("diligent").describe(false));
        assertEquals("경력 +15% · 교본 +25%", s.traits().get("diligent").describe(true));
        assertEquals("운 +0.2", s.traits().get("lucky").describe(false));
        assertEquals("운 +0.1", s.traits().get("lucky").describe(true));
        assertEquals("능력치 셋 모두 +0.05", s.traits().get("veteran").describe(true));
        // the words say what the numbers do
        for (DriverSpec.Trait t : s.traits().values()) {
            for (boolean weak : new boolean[]{false, true}) {
                assertFalse(t.describe(weak).contains("{"), t.id() + ": " + t.describe(weak));
                assertFalse(t.describe(weak).isBlank(), t.id());
            }
            int i = 0;
            for (double v : t.effects().values()) assertEquals(v, t.shown().get(i++), 1e-9, t.id());
        }
        // the contract traits' numbers are the contracts' (contracts.yml driver.cold-cut · hazard-cut)
        YamlConfiguration contracts = YamlConfiguration.loadConfiguration(Path.of("content/economy/contracts.yml").toFile());
        assertEquals(contracts.getDouble("driver.cold-cut"), s.traits().get("cold").shown().getFirst(), 1e-9);
        assertEquals(contracts.getDouble("driver.hazard-cut"), s.traits().get("hazard").shown().getFirst(), 1e-9);
        assertEquals("계약 짐 신선도가 50% 덜 떨어짐", s.traits().get("cold").describe(false));
        assertEquals("계약 짐 신선도가 25% 덜 떨어짐", s.traits().get("cold").describe(true));
        assertEquals("계약 짐 안정 손실이 30% 줄어듦", s.traits().get("hazard").describe(true));
        // a weak 금고 전문 does not pass the checkpoints on a run (only beside its owner): its own words
        assertEquals("계약 검문을 알아서 통과", s.traits().get("vault").describe(false));
        assertFalse(s.traits().get("vault").describe(true).equals(s.traits().get("vault").describe(false)));
        // a desc without placeholders is shown as it is, weak or not
        DriverSpec.Trait plain = new DriverSpec.Trait("x", "x", 1, true, "운송 시간 −8%", "", List.of(0.08), java.util.Map.of("time", 0.08));
        assertEquals("운송 시간 −8%", plain.describe(true));
        assertEquals("8", DriverSpec.Trait.number(8.000000001));
        assertEquals("7.5", DriverSpec.Trait.number(7.5));
        assertEquals("0.05", DriverSpec.Trait.number(0.05));
    }

    /** The education button: which level opens a step, what comes next, how much sooner a run is back. */
    @Test
    void educationCapsAndTime() {
        DriverSpec s = spec();
        assertEquals(1, s.levelForEdu(1));
        assertEquals(1, s.levelForEdu(3));
        assertEquals(10, s.levelForEdu(4));
        assertEquals(10, s.levelForEdu(6));
        assertEquals(20, s.levelForEdu(7));
        assertEquals(20, s.levelForEdu(10));
        assertEquals(0, s.levelForEdu(11));
        assertEquals(List.of(10, 6), java.util.Arrays.stream(s.nextCap(1)).boxed().toList());
        assertEquals(List.of(10, 6), java.util.Arrays.stream(s.nextCap(9)).boxed().toList());
        assertEquals(List.of(20, 10), java.util.Arrays.stream(s.nextCap(10)).boxed().toList());
        assertEquals(null, s.nextCap(20));
        assertEquals(null, s.nextCap(30));
        DriverSpec.Grade c = s.grades().get("C"), top = s.grades().get("S");
        // C: 2% of the uneducated time a step, so the first step is 2% and later ones a little more of what is left
        assertEquals(0.02, s.eduTimeCut(4, c, 0.16, 0, 1), 1e-9);
        assertEquals(1 - (1 - 0.04) / (1 - 0.02), s.eduTimeCut(4, c, 0.16, 1, 2), 1e-9);
        assertEquals(1 - 0.60 / 0.64, s.eduTimeCut(5, top, 1.0, 9, 10), 1e-9, "S: 4% a step");
        assertEquals(0, s.eduTimeCut(5, top, 1.0, 10, 10), 1e-9);
    }

    /** Drivers wear only the 12 driver skins: a trait picks the face first, else one of the plain ones; every skin is in the pack. */
    @Test
    void facesAreTheDriverSkinsPickedByTrait() {
        DriverSpec s = spec();
        assertEquals(12, s.faces().size());
        for (DriverSpec.Face f : s.faces().values()) {
            String key = f.skin().endsWith(" slim") ? f.skin().substring(0, f.skin().length() - 5) : f.skin();
            assertTrue(key.startsWith("economy:entity/bus/driver_"), f.skin());
            assertTrue(java.nio.file.Files.exists(Path.of("content/economy/assets/economy/textures/" + key.substring("economy:".length()) + ".png")), key);
        }
        assertTrue(s.faces().get("trucker_4").skin().endsWith(" slim"));
        assertTrue(s.faces().get("young_2").skin().endsWith(" slim"));
        assertTrue(s.faces().get("grandpa_1").skin().endsWith(" slim"));
        assertEquals("guard_1", s.face(List.of(DriverSpec.Pick.of("vault")), 0.5).id());
        assertEquals("cold_1", s.face(List.of(DriverSpec.Pick.of("diligent"), DriverSpec.Pick.of("~cold")), 0.5).id());
        assertEquals("hazmat_1", s.face(List.of(DriverSpec.Pick.of("hazard")), 0.5).id());
        assertEquals("racer_1", s.face(List.of(DriverSpec.Pick.of("racer")), 0.5).id());
        assertEquals("grandpa_1", s.face(List.of(DriverSpec.Pick.of("buddy")), 0.5).id());
        assertEquals("veteran_1", s.face(List.of(DriverSpec.Pick.of("veteran")), 0.5).id());
        // two such traits: the first in face-traits' order (금고 전문 before 레이서)
        assertEquals("guard_1", s.face(List.of(DriverSpec.Pick.of("racer"), DriverSpec.Pick.of("vault")), 0.5).id());
        java.util.Set<String> plain = new java.util.HashSet<>();
        for (int i = 0; i < 100; i++) plain.add(s.face(List.of(DriverSpec.Pick.of("owl")), i / 100.0).id());
        assertEquals(java.util.Set.of("trucker_1", "trucker_2", "trucker_3", "trucker_4", "young_1", "young_2", "veteran_1"), plain);
        assertEquals("레이서", s.faces().get("racer_1").label());
        // nobody is called 기사 any more (직원): no label, and the names hired under the old labels follow their faces
        for (DriverSpec.Face f : s.faces().values()) assertTrue(!f.label().contains("기사"), f.id());
        assertEquals("운송 담당 김씨", DriverSpec.renamed("트럭 기사 김씨", s.faces().get("trucker_1").label()));
        assertEquals("신입 박씨", DriverSpec.renamed("신입 기사 박씨", s.faces().get("young_1").label()));
        assertEquals("위험물 담당 윤씨", DriverSpec.renamed("위험물 기사 윤씨", s.faces().get("hazmat_1").label()));
        assertEquals("직원 최씨", DriverSpec.renamed("기사 최씨", null));
        assertEquals("베테랑 이씨", DriverSpec.renamed("베테랑 이씨", "베테랑"));
        assertEquals("운송 담당 김씨", DriverSpec.renamed("운송 담당 김씨", "운송 담당"));
    }
}
