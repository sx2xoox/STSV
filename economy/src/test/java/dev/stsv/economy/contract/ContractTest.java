package dev.stsv.economy.contract;

import dev.stsv.core.data.DatabaseModule;
import dev.stsv.core.data.Db;
import dev.stsv.core.vehicle.TrailerStore;
import dev.stsv.economy.dock.DockGoods;
import dev.stsv.economy.driver.DriverSpec;
import dev.stsv.economy.job.MachineSpec;
import dev.stsv.economy.shop.ShopCatalog;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 계약 (README "계약"; docs/plans/5세대_최종안.md 4.3 · 4.4) against the shipped contracts.yml and the docks' goods: every good a
 * dock buys is in exactly one class, the board's numbers, a contract's price and what its cargo number makes of it at the
 * dock, the precious-metal price's daily step, the cargo numbers' arithmetic (신선 · 안정 · 보안), where a vault run's
 * checkpoints stand (the same every time for the same contract), escorts and what they are paid, drivers' numbers, and
 * the contracts and semi trucks' trailers kept in the database.
 */
class ContractTest {

    static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("economy");

    @TempDir
    Path dir;

    static YamlConfiguration yaml(String f) {
        return YamlConfiguration.loadConfiguration(PACK.resolve(f).toFile());
    }

    static ContractSpec spec() {
        List<String> problems = new ArrayList<>();
        ContractSpec s = ContractSpec.parse(yaml("contracts.yml"), problems);
        assertEquals(List.of(), problems);
        return s;
    }

    static DockGoods goods() {
        List<String> problems = new ArrayList<>();
        ShopCatalog shop = ShopCatalog.parse(yaml("shop.yml"), problems);
        Map<String, MachineSpec> machines = MachineSpec.parse(yaml("machines.yml"), problems);
        assertEquals(List.of(), problems);
        return DockGoods.of(machines, shop, 0.72);
    }

    // ------------------------------------------------------------------------------------------
    // Goods classes
    // ------------------------------------------------------------------------------------------

    @Test
    void everyDockGoodIsInExactlyOneClass() {
        ContractSpec s = spec();
        DockGoods g = goods();
        Map<String, Integer> count = new LinkedHashMap<>();
        List<String> twice = new ArrayList<>();
        for (String id : g.finished()) {
            List<String> m = ContractMath.matches(s, id, g.category(id), g.unit(id, 1.0));
            if (m.size() > 1) twice.add(id + " " + m);
            count.merge(m.isEmpty() ? ContractSpec.GENERAL : m.getFirst(), 1, Integer::sum);
        }
        assertEquals(List.of(), twice, "no good in two classes");
        assertTrue(g.finished().size() > 100, "the docks buy " + g.finished().size());
        int sum = 0;
        for (int n : count.values()) sum += n;
        assertEquals(g.finished().size(), sum, "every good in one");
        for (String k : List.of("cold", "vault", "hazard", ContractSpec.GENERAL)) assertTrue(count.getOrDefault(k, 0) >= 5, k + ": " + count);
        // the plan's table (4.3)
        Map<String, String> want = new LinkedHashMap<>();
        want.put("economy:kimchi", "cold");            // 조리대 전부
        want.put("economy:rice", "cold");              // 가공대 전부
        want.put("economy:doenjang", "cold");
        want.put("economy:tofu", "cold");
        want.put("economy:grape_juice", "cold");
        want.put("economy:fish_meat", "cold");         // 손질대 식품
        want.put("economy:caviar", "cold");
        want.put("economy:sikhye", "cold");            // 식혜
        want.put("economy:dried_pollack", "general");  // 말린 것은 빼고
        want.put("economy:polished_pearl", "vault");   // 연마 진주
        want.put("economy:ruby", "vault");             // 세공대
        want.put("economy:jeweled_crown", "vault");
        want.put("economy:coke", "general");           // 코크스 · 구리판은 빼고
        want.put("economy:copper_plate", "general");
        want.put("economy:steel_toolset", "vault");    // 대장간 300 G 이상
        want.put("economy:ornate_armor", "vault");
        want.put("economy:iron_plate", "general");     // 대장간 300 G 아래
        want.put("economy:gold_leaf", "vault");        // 금박
        want.put("economy:soju", "hazard");            // 증류기 술
        want.put("economy:pearl_perfume", "hazard");   // 향수
        want.put("economy:meteor_elixir", "hazard");   // 영약
        want.put("economy:refined_oil", "hazard");     // 압착기 기름
        want.put("economy:scented_candle", "hazard");  // 향초
        want.put("economy:soap", "general");
        for (Map.Entry<String, String> e : want.entrySet()) {
            if (!g.buys(e.getKey())) continue;   // (only what a dock buys has a class that matters)
            assertEquals(e.getValue(), ContractMath.classOf(s, g, e.getKey()), e.getKey());
        }
        assertTrue(g.buys("economy:kimchi") && g.buys("economy:ruby") && g.buys("economy:soju"), "the docks buy the examples");
        // each class's trailer is a semi trailer group
        for (String k : ContractSpec.KINDS) assertTrue(dev.stsv.core.vehicle.SemiSpec.GROUPS.contains(s.cls(k).trailer()), k);
    }

    // ------------------------------------------------------------------------------------------
    // The board and the price
    // ------------------------------------------------------------------------------------------

    @Test
    void theBoardsNumbers() {
        ContractSpec s = spec();
        assertEquals(10, s.boards().get("cold").count());
        assertEquals(4, s.boards().get("vault").count());
        assertEquals(4, s.boards().get("hazard").count());
        assertEquals(90, s.boards().get("cold").minutes());
        assertEquals(180, s.boards().get("vault").minutes());
        assertEquals(120, s.boards().get("hazard").minutes());
        assertEquals(3, s.perDay());
        assertEquals(1, s.atOnce());
        assertEquals(1.2, s.over(), 1e-9);
        for (String k : ContractSpec.KINDS) {
            ContractSpec.Board b = s.boards().get(k);
            for (double u = 0; u <= 1; u += 0.05) {
                long t = ContractMath.target(b, u);
                assertTrue(t >= b.low() && t <= b.high(), k + " " + t);
                assertEquals(0, t % 10000, "rounded to 10,000");
            }
        }
        assertEquals(40, s.trucks().level());
        assertEquals(3, s.trucks().max());
        assertEquals(0.2, s.trucks().reshape(), 1e-9);
        assertEquals(30, s.trucks().installSeconds());
    }

    @Test
    void aContractsPriceFactor() {
        ContractSpec s = spec();
        assertEquals(1.15, ContractMath.priceFactor("cold", s, 1, false, false, 0, false), 1e-9);
        assertEquals(1.15 * 1.1, ContractMath.priceFactor("cold", s, 1, false, false, 0, true), 1e-9, "the wanted goods +10%");
        assertEquals(1.1, ContractMath.priceFactor("hazard", s, 1, false, false, 0, false), 1e-9);
        assertEquals(1.1 * 1.2, ContractMath.priceFactor("hazard", s, 1, true, false, 0, false), 1e-9, "a hard road");
        assertEquals(0.9, ContractMath.priceFactor("vault", s, 0.9, false, false, 0, false), 1e-9, "the metal price");
        assertEquals(1.2 * (1 + 0.15 + 2 * 0.05), ContractMath.priceFactor("vault", s, 1.2, false, true, 2, false), 1e-9, "night + two escorts");
        assertEquals(1.0 * (1 + 3 * 0.05), ContractMath.priceFactor("vault", s, 1.0, false, false, 7, false), 1e-9, "at most three escorts");
        assertTrue(ContractMath.wantedMet(s, 200000, 60001));
        assertFalse(ContractMath.wantedMet(s, 200000, 60000), "more than 30%");
    }

    @Test
    void whatTheCargoNumberMakesOfIt() {
        ContractSpec s = spec();
        ContractSpec.Condition c = s.condition();
        assertEquals(1.05, ContractMath.conditionFactor(c, 1.0), 1e-9);
        assertEquals(1.05, ContractMath.conditionFactor(c, 0.95), 1e-9, "95% and over: × 1.05");
        assertEquals(0.90, ContractMath.conditionFactor(c, 0.90), 1e-9, "80 - 95: × the number");
        assertEquals(0.70 * 0.8, ContractMath.conditionFactor(c, 0.70), 1e-9, "60 - 80: × the number × 0.8");
        assertEquals(-1, ContractMath.conditionFactor(c, 0.59), 1e-9, "under 60: failed");

        // under the target: missed, the dock's price
        ContractMath.Settle m = ContractMath.settle(s, 200000, 190000, 260000, 1.15, 1.0);
        assertEquals(ContractMath.Outcome.MISSED, m.outcome());
        assertEquals(0, m.delta());
        // over the target: up to 120% at the contract price, the rest at the dock's
        ContractMath.Settle d = ContractMath.settle(s, 200000, 300000, 400000, 1.15, 1.0);
        assertEquals(ContractMath.Outcome.DONE, d.outcome());
        assertEquals(Math.round(240000 * 1.15 * 1.05 + 60000), d.pay());
        assertEquals(d.pay() - 300000, d.delta());
        // a poor number: less than the dock's price (taken off)
        ContractMath.Settle poor = ContractMath.settle(s, 200000, 200000, 270000, 1.15, 0.70);
        assertEquals(Math.round(200000 * 1.15 * 0.56), poor.pay());
        assertTrue(poor.delta() < 0);
        // failed: the goods at half their shop price
        ContractMath.Settle f = ContractMath.settle(s, 200000, 210000, 280000, 1.15, 0.5);
        assertEquals(ContractMath.Outcome.FAILED, f.outcome());
        assertEquals(140000, f.pay());
        assertEquals(140000 - 210000, f.delta());
    }

    @Test
    void thePreciousMetalPriceStepsWithTheIndustries() {
        ContractSpec.Metal m = spec().metal();
        assertEquals(1.03, ContractMath.nextMetal(m, 1.0, 0.03), 1e-9);
        assertEquals(1.08, ContractMath.nextMetal(m, 1.0, 0.20), 1e-9, "at most a step a day");
        assertEquals(1.12, ContractMath.nextMetal(m, 1.2, -0.5), 1e-9);
        assertEquals(1.30, ContractMath.nextMetal(m, 1.28, 0.08), 1e-9, "never over 1.30");
        assertEquals(0.96, ContractMath.nextMetal(m, 0.97, -0.08), 1e-9, "never under 0.96: a whole delivery never loses money");
        assertEquals(1.0, ContractMath.nextMetal(m, 1.0, Double.NaN), 1e-9);
        assertEquals(0.05, ContractMath.change(100, 105), 1e-9);
        assertEquals(0, ContractMath.change(0, 105), 1e-9, "nothing recorded: no change");
        assertEquals(List.of("mining", "steel"), m.industries());
    }

    // ------------------------------------------------------------------------------------------
    // Cargo numbers
    // ------------------------------------------------------------------------------------------

    @Test
    void freshFallsByTheMinute() {
        ContractSpec.Fresh f = spec().fresh();
        CargoMeter m = new CargoMeter();
        for (int i = 0; i < 600; i++) m.fresh(f, 1, true, 1, 0);
        assertEquals(0.965, m.value(), 1e-9, "10 minutes driving: -3.5% (a straight 6,000-block run keeps its best mark)");
        CargoMeter st = new CargoMeter();
        for (int i = 0; i < 300; i++) st.fresh(f, 1, false, 1, 0);
        assertEquals(1, st.value(), 1e-9, "standing 5 minutes: nothing yet");
        for (int i = 0; i < 600; i++) st.fresh(f, 1, false, 1, 0);
        assertEquals(1 - 0.12, st.value(), 1e-6, "then -1.2% a minute");
        st.fresh(f, 1, true, 1, 0);
        st.fresh(f, 1, false, 1, 0);
        assertEquals(1 - 0.12 - f.driving() / 60, st.value(), 1e-6, "driving off starts the stand again");
        assertEquals(1.5, CargoMeter.biome(f, "desert"), 1e-9);
        assertEquals(1.5, CargoMeter.biome(f, "badlands"), 1e-9);
        assertEquals(1.5, CargoMeter.biome(f, "savanna"), 1e-9);
        assertEquals(0.5, CargoMeter.biome(f, "snowy_plains"), 1e-9);
        assertEquals(0.5, CargoMeter.biome(f, "ice_spikes"), 1e-9);
        assertEquals(1, CargoMeter.biome(f, "plains"), 1e-9);
        CargoMeter hot = new CargoMeter(), cut = new CargoMeter();
        for (int i = 0; i < 600; i++) {
            hot.fresh(f, 1, true, 1.5, 0);
            cut.fresh(f, 1, true, 1, 0.5);
        }
        assertEquals(1 - f.driving() * 10 * 1.5, hot.value(), 1e-9, "in the desert: × 1.5");
        assertEquals(1 - f.driving() * 10 * 0.5, cut.value(), 1e-9, "냉장 전문: -50%");
    }

    @Test
    void stableLosesToHardDriving() {
        ContractSpec.Stable s = spec().stable();
        // a hard brake: 9 blocks/s to a stop within half a second
        CargoMeter m = new CargoMeter();
        for (int i = 0; i < 40; i++) m.stable(s, 9, false, true, 64, 0);
        for (int i = 0; i < 10; i++) m.stable(s, Math.max(0, 9 - (i + 1)), false, true, 64, 0);
        for (int i = 0; i < 40; i++) m.stable(s, 0, false, true, 64, 0);
        assertEquals(0.98, m.value(), 1e-9, "one hard brake: -2%");
        // a gentle stop costs nothing
        CargoMeter g = new CargoMeter();
        for (int i = 0; i < 40; i++) g.stable(s, 9, false, true, 64, 0);
        for (int i = 0; i < 60; i++) g.stable(s, Math.max(0, 9 - (i + 1) * 0.15), false, true, 64, 0);
        assertEquals(1, g.value(), 1e-9, "a gentle stop");
        // a bump: -5%, not again the next ticks it is still against the wall
        CargoMeter b = new CargoMeter();
        for (int i = 0; i < 5; i++) b.stable(s, 0.5, true, true, 64, 0);
        assertEquals(0.95, b.value(), 1e-9);
        // a fall of two blocks -8%, one block nothing
        CargoMeter f = new CargoMeter();
        f.stable(s, 3, false, false, 66, 0);
        f.stable(s, 3, false, false, 65, 0);
        f.stable(s, 3, false, true, 64, 0);
        assertEquals(0.92, f.value(), 1e-9);
        CargoMeter step = new CargoMeter();
        step.stable(s, 3, false, false, 65, 0);
        step.stable(s, 3, false, true, 64, 0);
        assertEquals(1, step.value(), 1e-9, "a block's drop is no fall");
        // over 12 blocks/s: -0.5% a second
        CargoMeter fast = new CargoMeter();
        for (int i = 0; i < 60; i++) fast.stable(s, 13, false, true, 64, 0);
        assertEquals(1 - 0.015, fast.value(), 1e-9);
        // 위험물 전문 (-60%)
        CargoMeter pro = new CargoMeter();
        pro.stable(s, 1, true, true, 64, 0.6);
        assertEquals(1 - 0.02, pro.value(), 1e-9);
        assertEquals("❄ 97%", CargoMeter.bar("cold", 0.975));
        assertEquals("⚗ 안정 94%", CargoMeter.bar("hazard", 0.94));
        assertEquals("🔒 보안 100%", CargoMeter.bar("vault", 1));
    }

    @Test
    void securityHits() {
        ContractSpec.Security s = spec().security();
        CargoMeter m = new CargoMeter();
        m.hit(s.skip());
        assertEquals(0.8, m.value(), 1e-9, "a checkpoint skipped: -20%");
        m.hit(s.leave());
        assertEquals(0.7, m.value(), 1e-9, "left mid-check: -10%");
        m.hit(s.offRoad());
        assertEquals(0.6, m.value(), 1e-9, "far off the road: -10%");
        assertEquals(300, s.offRoadBlocks(), 1e-9);
        assertEquals(6, s.walkSeconds(), 1e-9);
        assertEquals(8, s.doorSeconds(), 1e-9);
    }

    // ------------------------------------------------------------------------------------------
    // Checkpoints
    // ------------------------------------------------------------------------------------------

    @Test
    void checkpointsStandTheSameForTheSameContract() {
        ContractSpec.Security s = spec().security();
        int[] seen = new int[8];
        int inspections = 0, all = 0;
        for (long seed = 1; seed <= 400; seed++) {
            int n = ContractMath.checkpoints(s, seed, false);
            assertTrue(n >= 2 && n <= 4, "2 ~ 4: " + n);
            assertEquals(n + 1, ContractMath.checkpoints(s, seed, true), "one more at night");
            seen[n]++;
            double[] a = ContractMath.place(s, seed, n, 20, 2020), b = ContractMath.place(s, seed, n, 20, 2020);
            assertArrayEquals(a, b, "the same seed, the same places");
            for (int i = 0; i < n; i++) {
                assertTrue(a[i] >= 20 + 2000 * 0.15 - 1e-9 && a[i] <= 20 + 2000 * 0.85 + 200, "on the road's stretch: " + a[i]);
                if (i > 0) assertTrue(a[i] - a[i - 1] >= 40 - 1e-9, "40 blocks apart at least");
                assertEquals(ContractMath.inspects(s, seed, i), ContractMath.inspects(s, seed, i));
                if (ContractMath.inspects(s, seed, i)) inspections++;
                all++;
            }
        }
        assertTrue(seen[2] > 0 && seen[3] > 0 && seen[4] > 0, "every count happens");
        assertEquals(1 / 3.0, inspections / (double) all, 0.06, "about one in three inspects the load");
        assertFalse(java.util.Arrays.equals(ContractMath.place(s, 1, 3, 0, 2000), ContractMath.place(s, 2, 3, 0, 2000)), "another contract, other places");
        // the stop box: up to 5 before the line, half a block past it, 2.5 to the side
        assertTrue(ContractMath.inBox(s, 98, 1, 100));
        assertTrue(ContractMath.inBox(s, 102.5, -4, 100), "a little over the line still counts");
        assertTrue(ContractMath.inBox(s, 93, 3, 100), "anywhere on the road just before the line");
        assertFalse(ContractMath.inBox(s, 104, 0, 100), "well over the line");
        assertFalse(ContractMath.inBox(s, 90, 0, 100), "short of it");
        assertFalse(ContractMath.inBox(s, 99, 5, 100), "off the road");
        assertTrue(s.skipAfter() > s.boxAhead() + 5, "a short overrun can back up before it counts as skipped");
    }

    // ------------------------------------------------------------------------------------------
    // Escorts and drivers
    // ------------------------------------------------------------------------------------------

    @Test
    void escortsCountAndArePaidAFewADay() {
        ContractSpec.Escort e = spec().escort();
        Map<String, Integer> near = new HashMap<>();
        near.put("a", 70);
        near.put("b", 69);
        near.put("c", 100);
        near.put("d", 90);
        near.put("e", 80);
        assertEquals(List.of("c", "d", "e"), ContractMath.escorts(near, 100, e), "70% of the way and more, the most near first, three at most");
        near.remove("c");
        near.remove("d");
        assertEquals(List.of("e", "a"), ContractMath.escorts(near, 100, e));
        assertEquals(List.of(), ContractMath.escorts(near, 0, e), "no samples: nobody");
        assertEquals(9000, ContractMath.escortPay(e, 300000, 0), "3% of the contract price");
        assertEquals(9000, ContractMath.escortPay(e, 300000, 2));
        assertEquals(0, ContractMath.escortPay(e, 300000, 3), "three a day");
    }

    @Test
    void driversNumbers() {
        ContractSpec.Drivers d = spec().drivers();
        assertEquals(List.of("A", "S"), d.grades());
        assertEquals(0.88 + 0.10 * 0.5, ContractMath.driverNumber(d, "cold", 0.5, false), 1e-9);
        assertEquals(0.90 + 0.10 * 0.5, ContractMath.driverNumber(d, "vault", 0.5, false), 1e-9);
        assertEquals(1, ContractMath.driverNumber(d, "vault", 0.1, true), 1e-9, "금고 전문: 100%");
        assertEquals(0.85 + 0.13 * 0.5, ContractMath.driverNumber(d, "hazard", 0.5, false), 1e-9);
        assertTrue(ContractMath.driverNumber(d, "hazard", 1.5, false) <= 1, "never over 100%");
        assertEquals(1 - 0.12 * 0.5, ContractMath.cut(0.88, 0.5), 1e-9, "냉장 전문 halves the loss");
        // the 5th-generation dispatch slots: one per semi truck owned (at least one: a 탑차 has no semi; three at most)
        List<String> problems = new ArrayList<>();
        DriverSpec ds = DriverSpec.parse(YamlConfiguration.loadConfiguration(PACK.resolve("drivers.yml").toFile()), problems);
        assertEquals(1, ds.slots(4, 3));
        assertEquals(1, ds.slots(5, 0));
        assertEquals(1, ds.slots(5, 1));
        assertEquals(3, ds.slots(5, 3));
        assertEquals(3, ds.slots(5, 9), "the most a player owns is three");
        assertEquals(4, ds.slots(4, 3) + ds.slots(5, 3), "four at once at most");
    }

    // ------------------------------------------------------------------------------------------
    // The database
    // ------------------------------------------------------------------------------------------

    @Test
    void contractsAndTrailersAreKept() throws Exception {
        Db db = DatabaseModule.sqlite(dir.resolve("c.db"), Logger.getLogger("test"));
        try {
            ContractStore s = new ContractStore(db);
            s.init();
            assertFalse(s.drawn(7));
            Contract a = s.add(new Contract(0, 7, "vault", 300000, "동해", 180, List.of("economy:ruby", "economy:gold_leaf"), Contract.Status.OPEN)).join();
            Contract b = s.add(new Contract(0, 7, "cold", 150000, "서해", 90, List.of("economy:kimchi"), Contract.Status.OPEN)).join();
            assertTrue(a.id > 0 && b.id > a.id);
            assertTrue(s.drawn(7));
            UUID u = UUID.randomUUID();
            a.status = Contract.Status.RUNNING;
            a.taker = u;
            a.takerName = "운전수";
            a.takenAt = 1000;
            a.deadline = 1000 + 180 * 60_000L;
            a.trip = 42;
            a.vehicle = 9;
            a.condition = 0.8;
            a.night = true;
            a.metal = 1.12;
            a.checkpoints(List.of(new Contract.Checkpoint(312.5, true, Contract.Cp.PASSED), new Contract.Checkpoint(900, false, Contract.Cp.WAIT)));
            s.save(a).join();
            b.status = Contract.Status.EXPIRED;
            b.taker = u;
            b.takenAt = 2000;
            s.save(b).join();
            ContractStore again = new ContractStore(db);
            again.init();
            List<Contract> open = again.open();
            assertEquals(1, open.size(), "only the ones not over");
            Contract x = open.getFirst();
            assertEquals("vault", x.kind);
            assertEquals(List.of("economy:ruby", "economy:gold_leaf"), x.wanted);
            assertEquals(u, x.taker);
            assertEquals(0.8, x.condition, 1e-9);
            assertTrue(x.night);
            assertEquals(1.12, x.metal, 1e-9);
            assertEquals(2, x.checkpoints().size());
            assertEquals(Contract.Cp.PASSED, x.checkpoints().getFirst().state());
            assertTrue(x.checkpoints().getFirst().inspect());
            assertEquals(312.5, x.checkpoints().getFirst().along(), 1e-9);
            assertEquals(2, again.taken(u, 7), "both count for the day");
            assertEquals(0, again.taken(u, 8));

            TrailerStore t = new TrailerStore(db);
            t.init();
            t.save(5, "cold_wing", 1).join();
            t.save(5, "vault_cash", 2).join();
            t.save(6, "tank_iso", 2).join();
            TrailerStore t2 = new TrailerStore(db);
            t2.init();
            assertEquals(Map.of(5L, "vault_cash", 6L, "tank_iso"), t2.all());
            t2.delete(6).join();
            assertEquals(Map.of(5L, "vault_cash"), t2.all());
        } finally {
            db.close();
        }
    }
}
