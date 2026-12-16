package dev.stsv.economy.stats;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.stsv.core.crop.CropSpec;
import dev.stsv.economy.fishing.FishSpec;
import dev.stsv.economy.fishing.SchoolSpec;
import dev.stsv.economy.fishing.TrapSpec;
import dev.stsv.economy.job.JobSpec;
import dev.stsv.economy.job.MachineSpec;
import dev.stsv.economy.shop.ShopCatalog;
import org.bukkit.GameMode;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 관리자 성적 생산액: every anti-absurd rule (eligibility, placed blocks, event cap, day cap, no negative value added, duplicates,
 * integer math), value added on real machines.yml recipes and the caps worked out from the real content.
 */
class ProductionTest {

    static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("economy");
    static final Path ECONOMY = PACK.getParent().getParent();

    static ShopCatalog shop;
    static ProductionCaps.Content content;
    static ProductionCaps caps;

    static YamlConfiguration yaml(String file) {
        return YamlConfiguration.loadConfiguration(PACK.resolve(file).toFile());
    }

    static double price(String item) {
        ShopCatalog.SellEntry e = shop.sell().get(item);
        return e == null ? 0 : e.base();
    }

    @BeforeAll
    static void load() {
        List<String> problems = new ArrayList<>();
        shop = ShopCatalog.parse(yaml("shop.yml"), problems);
        FishSpec fish = FishSpec.parse(yaml("fish.yml"), problems);
        YamlConfiguration crops = yaml("crops/crops.yml");
        List<CropSpec> cropSpecs = new ArrayList<>();
        for (String k : crops.getKeys(false)) cropSpecs.add(CropSpec.parse("economy", k, crops.getConfigurationSection(k)));
        content = new ProductionCaps.Content(JobSpec.parse(yaml("jobs.yml"), problems), MachineSpec.parse(yaml("machines.yml"), problems), fish,
                TrapSpec.parse(yaml("fish.yml"), problems), SchoolSpec.parse(yaml("fish.yml").getConfigurationSection("schools"), fish, problems),
                cropSpecs);
        ConfigurationSection dc = config().getConfigurationSection("admin-production.day-cap");
        Map<String, Long> day = new HashMap<>();
        for (String k : dc.getKeys(false)) if (!k.equals("default")) day.put(k, dc.getLong(k));
        caps = ProductionCaps.derive(content, ProductionTest::price, config().getDouble("admin-production.event-cap-factor"), Map.of(), day,
                dc.getLong("default"));
    }

    static YamlConfiguration config() {
        return YamlConfiguration.loadConfiguration(ECONOMY.resolve("src/main/resources/config.yml").toFile());
    }

    // ------------------------------------------------------------------------------------------
    // Rule 1: placed blocks give nothing (the job system's own natural verdict)
    // ------------------------------------------------------------------------------------------

    @Test
    void rule1PlacedBlocksGiveNothing() throws Exception {
        var m = dev.stsv.economy.job.JobModule.class.getDeclaredMethod("producedBy", Boolean.class, org.bukkit.Material.class, boolean.class);
        m.setAccessible(true);
        // natural ore / stone / ripe crop: counted, as the job reward is
        assertEquals(Production.Source.MINE, m.invoke(null, Boolean.TRUE, org.bukkit.Material.DIAMOND_ORE, false));
        assertEquals(Production.Source.MINE, m.invoke(null, Boolean.TRUE, org.bukkit.Material.STONE, false));
        assertEquals(Production.Source.HARVEST, m.invoke(null, Boolean.TRUE, org.bukkit.Material.WHEAT, true));
        assertEquals(Production.Source.HARVEST, m.invoke(null, Boolean.TRUE, org.bukkit.Material.MELON, false));
        // a placed block (natural FALSE: the PDC placed mark the XP uses), a cancelled break (no entry): nothing
        assertNull(m.invoke(null, Boolean.FALSE, org.bukkit.Material.DIAMOND_ORE, false));
        assertNull(m.invoke(null, Boolean.FALSE, org.bukkit.Material.MELON, false));
        assertNull(m.invoke(null, null, org.bukkit.Material.IRON_ORE, false));
        // blocks with no job reward: nothing (an unripe crop, logs, dirt)
        assertNull(m.invoke(null, Boolean.TRUE, org.bukkit.Material.WHEAT, false));
        assertNull(m.invoke(null, Boolean.TRUE, org.bukkit.Material.OAK_LOG, false));
        assertNull(m.invoke(null, Boolean.TRUE, org.bukkit.Material.DIRT, false));
    }

    // ------------------------------------------------------------------------------------------
    // Rule 2: creative, spectator, vanished, tutorial
    // ------------------------------------------------------------------------------------------

    @Test
    void rule2OnlySurvivalPlayersCount() {
        assertTrue(Production.eligible(GameMode.SURVIVAL, false, false));
        assertTrue(Production.eligible(GameMode.ADVENTURE, false, false));
        assertFalse(Production.eligible(GameMode.CREATIVE, false, false), "creative (admins too)");
        assertFalse(Production.eligible(GameMode.SPECTATOR, false, false));
        assertFalse(Production.eligible(GameMode.SURVIVAL, true, false), "vanished");
        assertFalse(Production.eligible(GameMode.SURVIVAL, false, true), "길라잡이 (no job reward there either)");
        assertFalse(Production.eligible(null, false, false));
    }

    // ------------------------------------------------------------------------------------------
    // Rule 3: per-event cap
    // ------------------------------------------------------------------------------------------

    @Test
    void rule3EventAboveCapIsClamped() {
        Map<String, Long> lines = new LinkedHashMap<>();
        lines.put("minecraft:diamond", 1000L);   // a bug: 1000 diamonds from one block
        Production.Gathered g = Production.gathered(lines, ProductionTest::price, x -> "miner", "miner", caps.event(Production.Source.MINE));
        assertTrue(g.clamped());
        assertEquals(102_000, g.raw());
        assertEquals(caps.event(Production.Source.MINE), g.total());
        assertEquals(g.total(), g.byJob().get("miner"));
        // a real event stays as it is
        Production.Gathered ok = Production.gathered(Map.of("minecraft:diamond", 4L), ProductionTest::price, x -> "miner", "miner",
                caps.event(Production.Source.MINE));
        assertFalse(ok.clamped());
        assertEquals(408, ok.total());
    }

    @Test
    void rule3ClampedPartsStillAddUp() {
        Map<String, Long> lines = new LinkedHashMap<>();
        lines.put("a", 3L);
        lines.put("b", 7L);
        Production.Gathered g = Production.gathered(lines, x -> 33.3, x -> x.equals("a") ? "miner" : "farmer", null, 101);
        assertTrue(g.clamped());
        assertEquals(101, g.byJob().values().stream().mapToLong(Long::longValue).sum());
        assertTrue(g.byJob().get("farmer") > g.byJob().get("miner"));
    }

    @Test
    void rule3CapsFromRealContent() {
        // the richest ore block: diamond ore, Fortune III (4) + the miner's +1 + 풍부한 광맥 +1, a sapphire, the break specials
        // (운철 · 수정 원석 have no shop price: 0) -> (6 x 102 + 85) x 2
        assertEquals(2 * (6 * 102 + 85), caps.event(Production.Source.MINE));
        // a rod's fish: the dearest fish twice + the catch specials (no shop price), x 2
        double fish = 0;
        for (FishSpec.Species s : content.fish().species().values()) if (!s.boatOnly()) fish = Math.max(fish, price(s.item()));
        fish = Math.max(fish, price("economy:pearl"));
        assertEquals(Math.round(2 * 2 * fish), caps.event(Production.Source.FISH));
        // the furnace: a stack of the dearest smelted ore (netherite scrap 150 G) x 2
        assertEquals(2 * 64 * 150, caps.event(Production.Source.SMELT));
        // every kind and every machine has a cap, and none is absurd (under a million G for one event)
        for (Production.Source s : Production.Source.values()) {
            assertTrue(caps.event(s) > 0, s + " has no cap");
            assertTrue(caps.event(s) < 1_000_000, s + " cap " + caps.event(s));
        }
        for (MachineSpec m : content.machines().values()) {
            if (m.fixed()) continue;   // the 각인대 makes things to use (no shop price): not counted as production at all
            long c = caps.machine(m.id());
            assertTrue(c > 0 && c < 1_000_000, m.id() + " cap " + c);
            // the cap is 2 x the richest single batch: one batch with every bonus fits, twice it does not
            double best = ProductionCaps.machineBatch(m, ProductionTest::price);
            assertEquals((long) Math.ceil(best * 2), c, m.id());
        }
        // a hand-set cap wins
        ProductionCaps set = ProductionCaps.derive(content, ProductionTest::price, 2, Map.of("mine", 500L), Map.of(), 0);
        assertEquals(500, set.event(Production.Source.MINE));
        System.out.println("[생산액 상한] " + new java.util.TreeMap<>(caps.event()) + " 기계 " + new java.util.TreeMap<>(caps.machine()));
    }

    @Test
    void rule3RealEventsFitUnderTheCaps() {
        // a full trap (fish.yml trap.storage x the Lv40 hold) of the dearest common fish: well under the trap cap
        long trap = Production.value(price("minecraft:cod"), Math.round(content.traps().trap().storage() * 1.5));
        assertTrue(trap <= caps.event(Production.Source.TRAP));
        // a full pen taken out at once
        long pen = Production.value(price("minecraft:cod"), Math.round(content.traps().pen().capacity() * 1.5));
        assertTrue(pen <= caps.event(Production.Source.PEN));
        // the richest custom crop harvest without bonuses
        for (CropSpec s : content.crops()) {
            double v = 0;
            for (CropSpec.Drop d : s.harvest()) v += price(d.item()) * d.max();
            assertTrue(v <= caps.event(Production.Source.HARVEST), s.id());
        }
    }

    // ------------------------------------------------------------------------------------------
    // Rule 4: day cap (의심)
    // ------------------------------------------------------------------------------------------

    @Test
    void rule4DayAboveCapIsSuspectNotCut() {
        assertFalse(Production.suspect(1000, 1000));
        assertTrue(Production.suspect(1001, 1000));
        assertFalse(Production.suspect(Long.MAX_VALUE, 0), "no cap: never");
        UUID a = UUID.randomUUID();
        List<DetailStore.ProdRow> rows = List.of(new DetailStore.ProdRow(2, a, "miner", 2_000, 0, 10, 0),
                new DetailStore.ProdRow(3, a, "miner", 900, 0, 5, 0));
        Scores.Board b = board(rows, Map.of("miner", 1_000L), Map.of(), a);
        Scores.PlayerScore p = b.players().getFirst();
        assertEquals(2_900, p.prod().total(), "kept, not cut");
        assertEquals(1, p.prod().suspectDays());
        assertTrue(p.days().stream().filter(d -> d.day() == 2).findFirst().orElseThrow().prod().suspect());
        assertFalse(p.days().stream().filter(d -> d.day() == 3).findFirst().orElseThrow().prod().suspect());
    }

    /**
     * The day caps in config.yml: at least 3 x the best G an hour the balance model gives each job (its 6-hour day, any level) x 24 h,
     * and not wildly more.
     */
    @Test
    void rule4DayCapsFromTheBalanceModel() throws IOException {
        JsonObject parity = JsonParser.parseString(Files.readString(ECONOMY.resolve("src/test/resources/balance/parity.json"))).getAsJsonObject();
        JsonObject net = parity.getAsJsonObject("net");
        Map<String, Double> bestPerHour = new HashMap<>();
        for (String point : net.keySet()) {
            // the 6-hour day with 4 machines (hardcore): the casual and regular days' G an hour count the machines that run on while
            // the player is away, which does not scale to 24 hours of play
            if (!point.startsWith("hardcore")) continue;
            double hours = 6;
            JsonObject jobs = net.getAsJsonObject(point);
            for (String job : jobs.keySet()) bestPerHour.merge(job, jobs.get(job).getAsDouble() / hours, Math::max);
        }
        long top = 0;
        for (Map.Entry<String, Double> e : bestPerHour.entrySet()) {
            long want = Math.round(3 * e.getValue() * 24);
            long cap = caps.day(e.getKey());
            assertTrue(cap >= want, e.getKey() + " day cap " + cap + " < 3 x best G/h x 24 = " + want);
            assertTrue(cap <= want * 1.5, e.getKey() + " day cap " + cap + " far above " + want);
            top = Math.max(top, want);
        }
        assertTrue(caps.dayDefault() >= top, "the default covers every job");
    }

    // ------------------------------------------------------------------------------------------
    // Rule 5: value added never below 0
    // ------------------------------------------------------------------------------------------

    @Test
    void rule5ValueAddedIsNeverNegative() {
        Production.Added a = Production.added(100, 250, 10_000);
        assertEquals(0, a.value());
        assertTrue(a.loss(), "inputs worth more: logged");
        Production.Added unpriced = Production.added(0, 250, 10_000);
        assertEquals(0, unpriced.value());
        assertFalse(unpriced.loss(), "an output with no price is not a content problem");
        assertEquals(150, Production.added(250, 100, 10_000).value());
        Production.Added big = Production.added(50_000, 100, 10_000);
        assertTrue(big.clamped());
        assertEquals(10_000, big.value());
        assertEquals(0, Production.added(-5, -9, 0).value());
    }

    /** Value added on real recipes: output at its base x count - the inputs used up, at theirs. */
    @Test
    void valueAddedOnRealMachineRecipes() {
        int checked = 0;
        for (MachineSpec m : content.machines().values()) {
            for (MachineSpec.Recipe r : m.recipes()) {
                if (r.inputs().keySet().stream().anyMatch(k -> k.startsWith("#"))) continue;   // groups: the item put in decides
                long out = Production.value(price(r.output()), r.amount());
                long in = 0;
                for (Map.Entry<String, Integer> e : r.inputs().entrySet()) in = Production.add(in, Production.value(price(e.getKey()), e.getValue()));
                Production.Added a = Production.added(out, in, caps.machine(m.id()));
                assertEquals(Math.max(0, out - in), a.value(), m.id() + " " + r.output());
                assertFalse(a.clamped(), m.id() + " " + r.output() + ": one plain batch must fit under its cap");
                checked++;
            }
        }
        assertTrue(checked > 30, "real recipes checked: " + checked);
        // a worked example: 생선 사료 (soybean 8 + corn 8 -> 6 feed at 7 G): 42 - (8 x 1 + 8 x 2.625 = 29) = 13 G
        long out = Production.value(price("economy:fish_feed"), 6);
        long in = Production.add(Production.value(price("economy:soybean"), 8), Production.value(price("economy:corn"), 8));
        assertEquals(42, out);
        assertEquals(29, in);
        assertEquals(13, Production.added(out, in, caps.machine("fish_bench")).value());
    }

    /** No recipe chain loops back to one of its own inputs: a floor of 0 per batch could otherwise be farmed by going round. */
    @Test
    void noMachineRecipeCycles() {
        Map<String, List<String>> next = new HashMap<>();
        for (MachineSpec m : content.machines().values()) {
            for (MachineSpec.Recipe r : m.recipes()) for (String in : r.inputs().keySet()) next.computeIfAbsent(in, k -> new ArrayList<>()).add(r.output());
        }
        for (String start : next.keySet()) {
            java.util.ArrayDeque<String> q = new java.util.ArrayDeque<>(next.get(start));
            java.util.Set<String> seen = new java.util.HashSet<>();
            while (!q.isEmpty()) {
                String x = q.poll();
                assertFalse(x.equals(start), "a recipe loop back to " + start);
                if (seen.add(x)) q.addAll(next.getOrDefault(x, List.of()));
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Rule 6: duplicates (creation events only; a pen's inputs paid back first)
    // ------------------------------------------------------------------------------------------

    @Test
    void rule6PenPaysBackWhatWentIn() {
        // 16 seed fish (10 G) and 4 feed (7 G) went in: 188 G owed
        long owed = Production.add(Production.value(10, 16), Production.value(7, 4));
        long[] first = Production.repay(Production.value(10, 4), owed);   // 4 fish out: all repayment
        assertEquals(0, first[0]);
        assertEquals(148, first[1]);
        long[] second = Production.repay(Production.value(10, 20), first[1]);   // 20 more: 52 G new
        assertEquals(52, second[0]);
        assertEquals(0, second[1]);
        // over the pen's life: 240 G out - 188 G in = 52 G, never the seed fish twice
        assertEquals(240 - 188, first[0] + second[0]);
    }

    /** Production is recorded only by the creation hooks: never on a pickup, a move, a sale, a trade, mail or the market. */
    @Test
    void rule6OnlyCreationHooksRecord() throws IOException {
        Path src = ECONOMY.resolve("src/main/java/dev/stsv/economy");
        Pattern call = Pattern.compile("work\\(\\)\\.(gathered|machineBatch|smelted|penTaken)\\(");
        Map<String, Integer> where = new java.util.TreeMap<>();
        try (Stream<Path> files = Files.walk(src)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String text = Files.readString(f);
                Matcher m = call.matcher(text);
                while (m.find()) where.merge(src.relativize(f).toString().replace('\\', '/') + "#" + m.group(1), 1, Integer::sum);
            }
        }
        Map<String, Integer> expected = new java.util.TreeMap<>(Map.of(
                "job/JobModule.java#gathered", 2,          // ore / stone / vanilla crop drops (+ gems, farmer's extra, specials), custom crops
                "job/JobModule.java#smelted", 1,           // furnace output
                "job/MachineModule.java#machineBatch", 1,  // a machine batch, as it is made
                "fishing/FishingModule.java#gathered", 2,  // the rod's fish (+ specials), the net's fish
                "fishing/SchoolModule.java#gathered", 1,   // a net's haul from a school
                "fishing/TrapModule.java#gathered", 1,     // a trap's catch as it comes out
                "fishing/TrapModule.java#penTaken", 1));   // a pen's fish as they come out
        assertEquals(expected, where);
        // and no pickup handler anywhere reaches it
        String job = Files.readString(src.resolve("job/JobModule.java"));
        assertFalse(Pattern.compile("EntityPickupItemEvent[^}]*work\\(\\)", Pattern.DOTALL).matcher(job).find());
    }

    // ------------------------------------------------------------------------------------------
    // Rule 7: integer math
    // ------------------------------------------------------------------------------------------

    @Test
    void rule7IntegerMathSaturates() {
        assertEquals(0, Production.value(0, 5));
        assertEquals(0, Production.value(Double.NaN, 5));
        assertEquals(0, Production.value(-3, 5));
        assertEquals(0, Production.value(10, -5));
        assertEquals(3, Production.value(0.5, 5), "2.5 rounds once, per event");
        assertEquals(Production.MAX_G, Production.value(1e300, 2));
        assertEquals(0, Production.value(Double.POSITIVE_INFINITY, 1), "a broken price counts nothing");
        assertEquals(Production.MAX_G, Production.value(150, Long.MAX_VALUE));
        assertEquals(Production.MAX_G, Production.add(Production.MAX_G, Production.MAX_G));
        assertEquals(Production.MAX_G, Production.add(Long.MAX_VALUE, Long.MAX_VALUE));
        assertEquals(5, Production.add(-100, 5));
        long sum = 0;
        for (int i = 0; i < 1_000_000; i++) sum = Production.add(sum, Production.MAX_G);
        assertEquals(Production.MAX_G, sum);
    }

    // ------------------------------------------------------------------------------------------
    // The board: production, per active hour, sales / production, main job, assets, 기록 없음
    // ------------------------------------------------------------------------------------------

    static Scores.Board board(List<DetailStore.ProdRow> prod, Map<String, Long> dayCaps, Map<UUID, Map<Integer, Long>> assets, UUID... who) {
        List<Scores.Act> act = new ArrayList<>();
        List<DetailStore.Row> rows = new ArrayList<>();
        List<DetailStore.JobRow> income = new ArrayList<>();
        for (UUID u : who) {
            for (int d = 1; d <= 3; d++) {
                act.add(new Scores.Act(d, u, 7200, 1000));
                long[] v = new long[DetailStore.SIZE];
                v[DetailStore.ACTIVE] = 3600;
                rows.add(new DetailStore.Row(d, u, v));
                income.add(new DetailStore.JobRow(d, u, "miner", 500));
            }
        }
        Map<String, String> jobNames = new LinkedHashMap<>();
        jobNames.put("miner", "광부");
        jobNames.put("farmer", "농부");
        return Scores.build(1, 3, 1, act, rows, income, Map.of(), jobNames, List.of("12.01", "12.02", "12.03"), 0,
                new Scores.ProdData(2, prod, dayCaps, 1_000_000, assets));
    }

    @Test
    void boardMeasures() {
        UUID a = UUID.randomUUID();
        List<DetailStore.ProdRow> prod = List.of(
                new DetailStore.ProdRow(1, a, "miner", 99_999, 0, 1, 0),   // before production was recorded: ignored
                new DetailStore.ProdRow(2, a, "miner", 3_000, 1_000, 20, 1),
                new DetailStore.ProdRow(3, a, "farmer", 500, 0, 4, 0),
                new DetailStore.ProdRow(3, a, "miner", 500, 0, 4, 0));
        Map<UUID, Map<Integer, Long>> assets = Map.of(a, Map.of(1, 10_000L, 2, 12_500L, 3, 11_000L));
        Scores.Board b = board(prod, Map.of(), assets, a);
        Scores.PlayerScore p = b.players().getFirst();
        Scores.Prod pr = p.prod();
        assertNotNull(pr);
        assertEquals(4_000, pr.gathered());
        assertEquals(5_000, pr.total());
        assertEquals(1_000, pr.added());
        assertEquals(2, pr.days());
        assertEquals(7_200, pr.active(), "active time of the production days only");
        assertEquals(2_500.0, pr.perActiveHour(), 1e-9);
        assertEquals(1_000, pr.sales(), "sales of the production days: 2 x 500");
        assertEquals(0.2, pr.salesRatio(), 1e-9);
        assertEquals("miner", pr.mainJob());
        assertEquals(1, pr.clamped());
        Scores.Day d1 = p.days().get(0), d2 = p.days().get(1), d3 = p.days().get(2);
        assertNull(d1.prod(), "before production was recorded: 기록 없음");
        assertEquals(4_000, d2.prod().total());
        assertEquals(2_500, d1.asset(), "the day's change: next 05:00 - this 05:00");
        assertEquals(-1_500, d2.asset());
        assertNull(d3.asset(), "today: no next record yet");
        assertEquals(500, d2.sales());
        Scores.JobScore miner = b.jobs().stream().filter(j -> j.job().equals("miner")).findFirst().orElseThrow();
        assertEquals(1, miner.prodPlayers());
        assertEquals(2_500.0, miner.prodMedian(), 1e-9);
        JsonObject json = JsonParser.parseString(Scores.json(b)).getAsJsonObject();
        assertEquals(2, json.get("prodSince").getAsInt());
        JsonObject jp = json.getAsJsonArray("players").get(0).getAsJsonObject();
        assertEquals(5_000, jp.getAsJsonObject("prod").get("total").getAsLong());
        assertTrue(jp.getAsJsonArray("daily").get(0).getAsJsonObject().get("prod").isJsonNull());
        assertEquals(2_500, jp.getAsJsonArray("daily").get(0).getAsJsonObject().get("asset").getAsLong());
    }

    @Test
    void boardBeforeProductionSaysNoRecord() {
        UUID a = UUID.randomUUID();
        Scores.Board b = Scores.build(1, 1, 1, List.of(new Scores.Act(1, a, 600, 0)), List.of(), List.of(), Map.of(), Map.of(),
                List.of("12.01"), 0, new Scores.ProdData(5, List.of(), Map.of(), 0, Map.of()));
        assertNull(b.players().getFirst().prod());
        JsonObject jp = JsonParser.parseString(Scores.json(b)).getAsJsonObject().getAsJsonArray("players").get(0).getAsJsonObject();
        assertTrue(jp.get("prod").isJsonNull());
    }
}
