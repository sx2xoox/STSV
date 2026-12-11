package dev.stsv.economy.factory;

import dev.stsv.economy.dock.Dock;
import dev.stsv.economy.dock.DockGoods;
import dev.stsv.economy.dock.DockLayout;
import dev.stsv.economy.dock.WeightTable;
import dev.stsv.economy.hwatu.hall.HallLayout;
import dev.stsv.economy.job.MachineSpec;
import dev.stsv.economy.shop.ShopCatalog;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/** 회사 · 공장 (README "회사 · 공장") against the real content: factory.yml, its items, the layout, the line, the export port. */
class FactoryTest {

    static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("economy");

    static YamlConfiguration yaml(String file) {
        return YamlConfiguration.loadConfiguration(PACK.resolve(file).toFile());
    }

    static FactorySpec spec() {
        List<String> problems = new ArrayList<>();
        FactorySpec s = FactorySpec.parse(yaml("factory.yml"), problems);
        assertEquals(List.of(), problems);
        return s;
    }

    static Map<String, MachineSpec> machines() {
        return MachineSpec.parse(yaml("machines.yml"), new ArrayList<>());
    }

    static ShopCatalog shop() {
        return ShopCatalog.parse(yaml("shop.yml"), new ArrayList<>());
    }

    @Test
    void sixFactoriesEachOnItsJobsMachine() {
        FactorySpec s = spec();
        assertEquals(List.of("farmer", "fisher", "miner", "blacksmith", "cook", "alchemist"), List.copyOf(s.kinds().keySet()));
        Map<String, MachineSpec> m = machines();
        DockGoods goods = DockGoods.of(m, shop(), 0.9);
        for (FactorySpec.Kind k : s.kinds().values()) {
            MachineSpec machine = m.get(k.machine());
            assertNotNull(machine, k.job() + ": machine " + k.machine());
            assertEquals(k.job(), machine.job(), k.job() + ": its machine is its job's");
            Set<String> mix = FactorySpec.mixable(k, m, goods);
            assertTrue(mix.size() >= 8, k.job() + ": a 모듬 팔레트 takes many goods, " + mix);
            assertTrue(k.color().matches("#[0-9a-f]{6}"), k.color());
        }
        assertEquals(6, s.colors().size(), "six company colours");
        assertEquals(3_000_000, s.found().cost());
        assertEquals(10_000, s.upkeep());
    }

    @Test
    void everyBasicPalletIsWorthAboutASmallOneAndTakesAnotherJobsGood() {
        FactorySpec s = spec();
        Map<String, MachineSpec> m = machines();
        ShopCatalog shop = shop();
        DockGoods goods = DockGoods.of(m, shop, 0.9);
        Map<String, Double> base = FactorySpec.bases(shop);
        Map<String, String> made = DockGoods.made(m);
        for (FactorySpec.Kind k : s.kinds().values()) {
            assertNotNull(k.basic(), k.job());
            boolean other = false;
            for (Map.Entry<String, Integer> e : k.basic().inputs().entrySet()) {
                assertTrue(goods.buys(e.getKey()), k.job() + ": " + e.getKey() + " is a machine good with a base price");
                assertTrue(e.getValue() > 0);
                String maker = m.get(made.get(e.getKey())).job();
                if (!k.job().equals(maker)) other = true;
            }
            assertTrue(other, k.job() + ": its 기본 팔레트 takes one of another job's goods");
            long v = FactorySpec.basicValue(k.basic(), base);
            assertTrue(v >= 3_000 && v <= 25_000, k.job() + ": " + v);
            double h = machineHours(k.basic().inputs(), m);
            assertTrue(h >= 1 && h <= 8, k.job() + ": a 기본 팔레트 is an hour or a few, not dozens: " + h);
        }
    }

    /** How long one machine lane (0강) works to make these goods: a pallet's size as players feel it. */
    static double machineHours(Map<String, Integer> inputs, Map<String, MachineSpec> machines) {
        Map<String, MachineSpec.Recipe> by = new HashMap<>();
        for (MachineSpec ms : machines.values()) for (MachineSpec.Recipe r : ms.recipes()) by.putIfAbsent(r.output(), r);
        double sec = 0;
        for (Map.Entry<String, Integer> e : inputs.entrySet()) {
            MachineSpec.Recipe r = by.get(e.getKey());
            if (r != null) sec += e.getValue() * r.seconds() / r.amount();
        }
        return sec / 3600;
    }

    @Test
    void theStaffForkliftDrivesOnlyWhereItIsFree() {
        for (int stage = 1; stage <= 5; stage++) {
            FactoryLayout.Layout l = FactoryLayout.of(stage, "금빛농산", "#3d7be0");
            Map<String, String> blocks = new HashMap<>();
            for (HallLayout.Block b : l.blocks()) blocks.put(b.x() + "," + b.y() + "," + b.z(), b.data());
            // each line's forklift: its own ④ in, and loads out, from its place and back to it
            for (int line = 1; line <= FactoryLayout.lines(stage); line++) {
            List<List<FactoryHaul.Leg>> drives = List.of(FactoryHaul.inLegs(line), FactoryHaul.outLegs(line));
            double[] park = FactoryHaul.park(line);
            for (int py = 0; py <= 2; py++)
                for (double dx = -1; dx <= 1; dx++) for (double dz = -1; dz <= 1; dz++) {
                    String pb = blocks.get((int) Math.floor(park[0] + dx) + "," + py + "," + (int) Math.floor(park[1] + dz));
                    assertTrue(pb == null || pb.contains("light") || pb.contains("carpet"), stage + "단계 " + line + "번 지게차 자리: " + pb);
                }
            for (List<FactoryHaul.Leg> legs : drives) {
                double x = park[0], z = park[1];
                for (FactoryHaul.Leg leg : legs) {
                    double d = Math.hypot(leg.x() - x, leg.z() - z);
                    for (double t = 0; t <= d; t += 0.25) {
                        int bx = (int) Math.floor(x + (leg.x() - x) * (d == 0 ? 0 : t / d)), bz = (int) Math.floor(z + (leg.z() - z) * (d == 0 ? 0 : t / d));
                        for (int y = 0; y <= 2; y++) {
                            String b = blocks.get(bx + "," + y + "," + bz);
                            assertTrue(b == null || b.contains("grass") || b.contains("fern") || b.contains("bush") || b.contains("carpet") || b.contains("light"),
                                    stage + "단계 " + bx + "," + y + "," + bz + ": " + b);
                        }
                    }
                    // the forks reach what they lift and where they set it down
                    double[] front = Math.abs(leg.x() - x) > Math.abs(leg.z() - z) ? new double[]{leg.x() + 1.6 * Math.signum(leg.x() - x), leg.z()}
                            : new double[]{leg.x(), leg.z() + 1.6 * Math.signum(leg.z() - z)};
                    if (leg.pick() && legs != drives.getLast()) {
                        HallLayout.Point pt = FactoryLayout.palletPoint(line);
                        assertTrue(Math.hypot(front[0] - pt.x(), front[1] - pt.z()) < 1.0, "the forks under line " + line + "'s pallet");
                    }
                    if (leg.drop() && legs == drives.getLast()) {
                        HallLayout.Box ship = l.ship();
                        assertTrue(front[0] >= ship.minX() && front[0] < ship.maxX() + 1 && front[1] >= ship.minZ() && front[1] < ship.maxZ() + 1, "set down in the 출하장");
                    }
                    if (leg.drop() && legs != drives.getLast() || leg.pick() && legs == drives.getLast())
                        assertTrue(front[0] >= FactoryLayout.HOLD_X0 && front[0] <= FactoryLayout.HOLD_X1 && front[1] <= FactoryLayout.HOLD_Z1 + 1, "at the 적재 임시 보관");
                    x = leg.x();
                    z = leg.z();
                }
                assertEquals(park[0], x);
                assertEquals(park[1], z);
            }
            }
        }
    }

    @Test
    void stackedPalletsStandOnTheirModelsOwnHeight() throws IOException {
        try (var files = Files.list(PACK.resolve("models"))) {
            for (Path f : files.filter(x -> x.getFileName().toString().matches("pallet_.*\\.bbmodel")).toList()) {
                String name = f.getFileName().toString().replace(".bbmodel", "");
                var root = com.google.gson.JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                double top = 0;
                for (var e : root.getAsJsonArray("elements")) top = Math.max(top, e.getAsJsonObject().getAsJsonArray("to").get(1).getAsDouble());
                assertTrue(FactoryYard.HEIGHTS.containsKey(name), name);
                assertEquals(top, FactoryYard.HEIGHTS.get(name), 0.01, name + ": FactoryYard.HEIGHTS = the model's top");
            }
        }
        assertEquals(3, FactoryLayout.HOLD_HIGH);
    }

    @Test
    void palletItemsAndModelsAreAllThere() throws IOException {
        FactorySpec s = spec();
        YamlConfiguration items = yaml("items/factory.yml");
        List<String> ids = s.palletIds();
        assertEquals(6 * 6 * 4, ids.size(), "모듬 3 + 기본 · 중급 · 고급, each in 3 qualities and 명품");
        for (String id : ids) {
            String key = id.substring("economy:".length());
            assertTrue(items.isConfigurationSection(key), "items/factory.yml: " + key);
            assertEquals(1, items.getInt(key + ".max-stack"), key);
            String model = items.getString(key + ".model");
            assertEquals(key.substring(0, key.length() - 2), model, "one 3D model per job and size (the quality is the name's colour)");
            assertTrue(Files.exists(PACK.resolve("models/" + model + ".bbmodel")), model);
            FactorySpec.Pallet p = FactorySpec.pallet(id);
            assertNotNull(p);
            assertEquals(id, FactorySpec.palletId(p.job(), p.size(), p.quality()));
            assertTrue(items.getString(key + ".name").contains(FactorySpec.QUALITY[p.quality()]), key);
        }
        assertTrue(items.isConfigurationSection("factory_blueprint"));
        assertTrue(Files.exists(PACK.resolve("textures/factory_blueprint.png")));
        assertNull(FactorySpec.pallet("economy:rice"));
        assertNull(FactorySpec.pallet("economy:pallet_farmer_x_1"));
        assertNull(FactorySpec.pallet("economy:pallet_farmer_l_5"));
        assertEquals(new FactorySpec.Pallet("farmer", FactorySpec.Size.L, FactorySpec.LUXURY), FactorySpec.pallet("economy:pallet_farmer_l_4"), "명품");
        // the shop never buys a pallet (only the export port), and no machine makes one
        DockGoods goods = DockGoods.of(machines(), shop(), 0.9);
        for (String id : ids) assertFalse(goods.buys(id), id);
    }

    /**
     * A pallet's description says what a 수출항 pays and what went in, at the prices the factory counts (FactoryModule.reload:
     * the shop's base, jobs.yml 거래 참고가). 3.175.0 lowered the 모듬 sizes and left the old numbers on the items.
     */
    @Test
    void everyPalletSaysWhatThePortPaysAndWhatWentIn() {
        FactorySpec s = spec();
        Map<String, Double> base = FactorySpec.withReference(new HashMap<>(FactorySpec.bases(shop())), yaml("jobs.yml"));
        YamlConfiguration items = yaml("items/factory.yml");
        List<String> wrong = new ArrayList<>();
        for (String id : s.palletIds()) {
            String key = id.substring("economy:".length());
            FactorySpec.Pallet p = FactorySpec.pallet(id);
            String lore = String.join("\n", items.getStringList(key + ".lore"));
            String pay = String.format("%,d", Math.round(s.exportValue(id, base) * s.export().ratio()));
            String raw = String.format("%,d", s.raw(p.job(), p.size(), base));
            if (!lore.contains("수출가 <gold>" + pay + " G</gold>") || !lore.contains("들어간 재료 값 " + raw + " G")) {
                wrong.add(key + " → 수출가 " + pay + " · 재료 값 " + raw);
            }
        }
        assertEquals(List.of(), wrong, "items/factory.yml pallet lore");
    }

    @Test
    void anOldPalletGetsTodaysWordsAndKeepsItsMaker() {
        List<String> today = List.of("수출가 27,000 G (수출항 기본 시세)", "들어간 재료 값 30,000 G · 수출항에서만 팔림", "트럭에 싣고 출발 터미널에서 봉인");
        List<String> old = List.of("[하늘농산] 제조", "수출가 90,000 G (수출항 기본 시세)", "들어간 재료 값 100,000 G · 수출항에서만 팔림",
                "트럭에 싣고 출발 터미널에서 봉인");
        List<String> want = new ArrayList<>(List.of("[하늘농산] 제조"));
        want.addAll(today);
        assertEquals(want, FactorySpec.freshLore(old, today, x -> x), "maker kept, the prices today's");
        assertNull(FactorySpec.freshLore(want, today, x -> x), "already today's: left alone");
        assertEquals(today, FactorySpec.freshLore(old.subList(1, 4), today, x -> x), "no maker line (an admin's): just today's");
        assertNull(FactorySpec.freshLore(today, today, x -> x));
        assertEquals(today, FactorySpec.freshLore(List.of(), today, x -> x), "no words at all");
    }

    @Test
    void exportPortPaysRawTimesMixedTimesQuality() {
        FactorySpec s = spec();
        Map<String, Double> base = FactorySpec.bases(shop());
        assertEquals(27_000, s.exportValue("economy:pallet_farmer_l_1", base), 1e-6, "모듬 대 · 보통 = 3만 x 0.9");
        assertEquals(30_000 * 0.9 * 1.10, s.exportValue("economy:pallet_farmer_l_3", base), 1e-6, "최상 +10%");
        long rice = s.raw("farmer", FactorySpec.Size.BASIC, base);
        assertEquals(rice * 1.05, s.exportValue("economy:pallet_farmer_basic_2", base), 1e-6, "기본 팔레트: no 모듬 cut");
        // 한지 · 담금질 숫돌 (jobs.yml materials: the shop never buys them) count at their 거래 참고가
        Map<String, Double> full = FactorySpec.withReference(new java.util.HashMap<>(base), yaml("jobs.yml"));
        assertEquals(s.raw("blacksmith", FactorySpec.Size.HIGH, base) + 9 * full.get("economy:tempering_stone"),
                s.raw("blacksmith", FactorySpec.Size.HIGH, full), 1e-6, "기계 부품 팔레트 counts its 숫돌");
        assertTrue(full.get("economy:hanji") > 0);
        DockGoods export = s.exportGoods(base);
        assertTrue(export.buys("economy:pallet_cook_m_2"));
        assertFalse(export.buys("economy:kimchi"), "an export port buys pallets only");
        assertEquals(1.0, export.ratio(), 1e-9);
        // weight: raw / 1000, so a 1톤 truck (payload 1000) takes 33 big pallets
        Map<String, Double> w = s.weights(base);
        assertEquals(30, w.get("economy:pallet_farmer_l_1"), 1e-9);
        assertEquals(5, w.get("economy:pallet_farmer_s_3"), 1e-9);
        WeightTable t = WeightTable.NONE.withWeights(w);
        assertEquals(33, (int) Math.floor(1000 / t.weight("economy:pallet_miner_l_2")));
    }

    @Test
    void aYardPalletThatStaysKeepsItsPlace() {
        // 3 places, 2 high: floor first, row by row
        String[] a = FactoryYard.place(null, List.of("x", "x", "y", "z"), 3, 2);
        assertArrayEquals(new String[] {"x", "x", "y", "z", null, null}, a);
        // one x taken: the other pallets stay where they were (the top one goes, not a shuffle)
        String[] b = FactoryYard.place(a, List.of("x", "y", "z"), 3, 2);
        assertArrayEquals(new String[] {"x", null, "y", "z", null, null}, b);
        // y taken, a new w: it takes the lowest free place
        String[] c = FactoryYard.place(b, List.of("x", "z", "w"), 3, 2);
        assertArrayEquals(new String[] {"x", "w", null, "z", null, null}, c);
        // the one under another taken: the one on top comes down onto the floor
        String[] d = FactoryYard.place(FactoryYard.place(null, List.of("p", "q", "r", "s"), 3, 2), List.of("q", "r", "s"), 3, 2);
        assertArrayEquals(new String[] {"s", "q", "r", null, null, null}, d);
        // more than the places: the first ones
        assertEquals(6, java.util.Arrays.stream(FactoryYard.place(null, List.of("a", "a", "a", "a", "a", "a", "a"), 3, 2))
                .filter(java.util.Objects::nonNull).count());
    }

    @Test
    void aTerminalOffersOnlyTheDocksThatTakeTheLoad() {
        Map<String, Double> base = FactorySpec.bases(shop());
        DockGoods goods = DockGoods.of(machines(), shop(), 0.9);
        DockGoods export = spec().exportGoods(base);
        DockGoods any = DockGoods.union(goods, export);
        List<DockGoods.Slot> bed = List.of(new DockGoods.Slot(0, "economy:pallet_farmer_l_1", 1, true),
                new DockGoods.Slot(1, "economy:rice", 64, true));
        assertEquals(2, any.plan(bed).lines().size(), "the manifest at the terminal: both");
        assertEquals(1, goods.plan(bed).lines().size(), "a 하역장: the rice");
        assertEquals(1, export.plan(bed).lines().size(), "a 수출항: the pallet");
        assertEquals(27_000, export.plan(bed).total());
        assertEquals(DockLayout.Kind.EXPORT, DockLayout.Kind.of("수출항"));
        assertTrue(DockLayout.Kind.EXPORT.port(), "laid out as a port");
        Dock d = new Dock("부산", DockLayout.Kind.EXPORT, "world", 0, 64, 0, 0, "", 0);
        assertEquals(1.0, d.ratio(export.ratio()), 1e-9);
        DockLayout.Layout l = DockLayout.of(DockLayout.Kind.EXPORT, "부산");
        assertEquals(3, l.zones().size(), "the quay's mooring zones too");
    }

    // ------------------------------------------------------------------------------------------ the layout

    @Test
    void theLotFillsExactlyItsTwelveChunksWhicheverWayItFaces() {
        for (int facing = 0; facing < 4; facing++) {
            for (int[] gate : new int[][]{{0, 0}, {-7, 13}, {120, -45}}) {
                HallLayout.Site site = FactoryLayout.site("world", gate[0], gate[1], 70, facing);
                int[] box = site.box(new HallLayout.Box(FactoryLayout.X0, 0, 0, FactoryLayout.X1, 0, FactoryLayout.Z1));
                Set<String> want = new HashSet<>();
                for (long[] c : FactoryLayout.lotChunks(gate[0], gate[1], facing)) want.add(c[0] + "," + c[1]);
                assertEquals(12, want.size());
                Set<String> got = new HashSet<>();
                for (int cx = box[0] >> 4; cx <= box[3] >> 4; cx++) for (int cz = box[2] >> 4; cz <= box[5] >> 4; cz++) got.add(cx + "," + cz);
                assertEquals(want, got, "facing " + facing);
                assertEquals(0, Math.floorMod(box[0], 16));
                assertEquals(0, Math.floorMod(box[2], 16));
                assertEquals(15, Math.floorMod(box[3], 16));
                assertEquals(15, Math.floorMod(box[5], 16));
                // the gate's chunk is in the front row
                int[] g = site.block(0, 0, 0);
                assertEquals(gate[0] + "," + gate[1], (g[0] >> 4) + "," + (g[2] >> 4), "facing " + facing);
                Set<String> lot = new HashSet<>();
                for (long[] c : FactoryBuilder.chunks(site, true)) lot.add(c[0] + "," + c[1]);
                assertEquals(want, lot, "the builder's chunks, facing " + facing);
                // a factory from before stands on 3 x 2 of them (the same origin): growing keeps it inside
                Set<String> old = new HashSet<>();
                for (long[] c : FactoryBuilder.chunks(site, false)) old.add(c[0] + "," + c[1]);
                assertEquals(6, old.size());
                assertTrue(lot.containsAll(old), "facing " + facing);
            }
        }
    }

    @Test
    void everyStageIsInTheLotWithItsStationsAndWays() {
        for (int stage = 1; stage <= 5; stage++) {
            FactoryLayout.Layout l = FactoryLayout.of(stage, "금빛농산", "#3d7be0");
            Map<String, String> blocks = new TreeMap<>();
            for (HallLayout.Block b : l.blocks()) {
                assertTrue(b.x() >= FactoryLayout.X0 && b.x() <= FactoryLayout.X1 && b.z() >= 0 && b.z() <= FactoryLayout.Z1, "in the lot: " + b);
                assertTrue(b.y() <= FactoryLayout.CLEAR_TOP && b.y() >= -1 - FactoryLayout.FOUNDATION, "in the cleared height: " + b);
                assertNull(blocks.put(b.x() + "," + b.y() + "," + b.z(), b.data()), "one block per place: " + b);
                for (int f = 0; f < 4; f++) assertNotNull(HallLayout.rotate(b.data(), f));
            }
            for (FactoryLayout.Role r : FactoryLayout.Role.values()) assertNotNull(l.station(r), r.name());
            for (FactoryLayout.Station s : l.stations()) {
                assertNotNull(blocks.get(s.x() + "," + s.y() + "," + s.z()), "a station is a block: " + s);
                if (s.y() >= 0) assertEquals("minecraft:barrier", blocks.get(s.x() + "," + s.y() + "," + s.z()), "a station is a barrier: " + s);
            }
            Set<String> models = new HashSet<>();
            for (FactoryLayout.Prop pr : l.props()) {
                models.add(pr.model());
                assertTrue(Files.exists(Path.of("content/economy/models/" + pr.model() + ".bbmodel")), "a drawn model: " + pr.model());
                assertTrue(pr.x() > FactoryLayout.X0 && pr.x() < FactoryLayout.X1 && pr.z() > 0 && pr.z() < FactoryLayout.Z1, "in the lot: " + pr);
            }
            for (String m : List.of("factory_hopper", "factory_processor", "factory_pack_table", "factory_conveyor", "factory_pallet_bay",
                    "factory_office", "factory_ship_rack")) assertTrue(models.contains(m), m);
            // the lines: 1~2단계 one, 3~4단계 two, 5단계 three, each with its four machines
            int lines = FactoryLayout.lines(stage);
            assertEquals(stage >= 5 ? 3 : stage >= 3 ? 2 : 1, lines);
            assertEquals(lines, l.props().stream().filter(p -> p.model().equals("factory_processor")).count());
            for (int line = 1; line <= 3; line++) {
                for (FactoryLayout.Role r : List.of(FactoryLayout.Role.INPUT, FactoryLayout.Role.PROCESS, FactoryLayout.Role.PACK, FactoryLayout.Role.PALLET)) {
                    if (line <= lines) assertNotNull(l.station(r, line), r + " of line " + line);
                    else assertNull(l.station(r, line), "no " + r + " of line " + line + " yet");
                }
            }
            // each line from the front (①) to the back (④), room to stand beside the belt between the machines
            for (int line = 1; line <= lines; line++) {
                int lx = FactoryLayout.LINE_X[line - 1];
                assertTrue(l.station(FactoryLayout.Role.INPUT, line).z() < l.station(FactoryLayout.Role.PROCESS, line).z());
                assertTrue(l.station(FactoryLayout.Role.PROCESS, line).z() < l.station(FactoryLayout.Role.PACK, line).z());
                assertTrue(l.station(FactoryLayout.Role.PACK, line).z() < l.station(FactoryLayout.Role.PALLET, line).z());
                assertEquals("minecraft:barrier", blocks.get(lx + ",0," + (FactoryLayout.INPUT_Z + 2)), "the belt");
                for (int z = FactoryLayout.INPUT_Z + 1; z < FactoryLayout.PROCESS_Z; z++)
                    for (int x : new int[]{lx - 1, lx + 1}) assertNull(blocks.get(x + ",0," + z), "room at " + x + "," + z);
            }
            // the shutter and the back door are open (5 high: a forklift with a pallet goes through)
            for (int x = FactoryLayout.SHUTTER_X0; x <= FactoryLayout.SHUTTER_X1; x++)
                for (int y = 0; y <= 4; y++) assertNull(blocks.get(x + "," + y + "," + FactoryLayout.BZ0), "shutter " + x + "," + y);
            for (int x = FactoryLayout.BACK_X0; x <= FactoryLayout.BACK_X1; x++)
                for (int y = 0; y <= 4; y++) assertNull(blocks.get(x + "," + y + "," + FactoryLayout.BZ1), "back door " + x + "," + y);
            // the forklift's way: ④ → the lane behind the lines → the back door → the lane outside → the road → the 출하장
            for (int x = FactoryLayout.LINE_X[0] - 1; x <= FactoryLayout.BACK_X1; x++)
                for (int z = FactoryLayout.AISLE_Z0; z <= FactoryLayout.AISLE_Z1; z++)
                    for (int y = 0; y <= 2; y++) assertNull(blocks.get(x + "," + y + "," + z), "inner lane " + x + "," + y + "," + z);
            for (int x = FactoryLayout.ROAD_X0; x <= FactoryLayout.BX1; x++)
                for (int z = FactoryLayout.LANE_Z0; z <= FactoryLayout.LANE_Z1; z++)
                    for (int y = 0; y <= 2; y++) {
                        String b = blocks.get(x + "," + y + "," + z);
                        assertTrue(b == null || b.contains("grass") || b.contains("fern") || b.contains("bush"), "lane " + x + "," + y + "," + z + ": " + b);
                    }
            for (int z = 0; z <= FactoryLayout.LANE_Z1; z++)
                for (int x = FactoryLayout.ROAD_X0; x <= FactoryLayout.ROAD_X1; x++) assertNull(blocks.get(x + ",0," + z), "road " + x + "," + z);
            HallLayout.Box ship = l.ship();
            assertTrue(ship.maxX() < FactoryLayout.ROAD_X0, "the 출하장 beside the road");
            for (int z = ship.minZ() + 1; z < ship.maxZ(); z++) assertNull(blocks.get(ship.maxX() + ",0," + z), "into the 출하장 from the road " + z);
            // the road is symmetric about its middle line
            assertEquals(-13, (FactoryLayout.ROAD_X0 + FactoryLayout.ROAD_X1) / 2);
            assertEquals(9, FactoryLayout.ROAD_X1 - FactoryLayout.ROAD_X0 + 1);
            // the piles' places are inside their zones
            for (double[] p : FactoryLayout.STOCK_SLOTS) assertTrue(p[0] > FactoryLayout.STOCK_X0 && p[0] < FactoryLayout.STOCK_X1 + 1 && p[1] > FactoryLayout.STOCK_Z0 && p[1] < FactoryLayout.STOCK_Z1 + 1);
            for (double[] p : FactoryLayout.YARD_SLOTS) assertEquals("minecraft:barrier", blocks.get((int) Math.floor(p[0]) + ",0," + (int) Math.floor(p[1])));
            // the 적재 임시 보관 has no barriers (forklifts drive in among its pallets); its floor still takes the clicks
            for (double[] p : FactoryLayout.HOLD_SLOTS) {
                int x = (int) Math.floor(p[0]), z = (int) Math.floor(p[1]);
                assertNull(blocks.get(x + ",0," + z), "nothing to bump into at the hold " + x + "," + z);
                assertTrue(l.stations().stream().anyMatch(t -> t.role() == FactoryLayout.Role.HOLD && t.x() == x && t.z() == z));
            }
            // 1번 라인 ④'s pile stands on the scale's own barriers
            for (double[] p : FactoryLayout.PILE_SLOTS) assertEquals("minecraft:barrier", blocks.get((int) Math.floor(p[0]) + ",0," + (int) Math.floor(p[1])));
            // the banner
            assertTrue(l.labels().stream().anyMatch(t -> t.text().contains("금빛농산") && t.scale() >= 4));
            assertTrue(FactoryLayout.roof(15) > FactoryLayout.roof(FactoryLayout.BX0), "a gable");
            // the front wall's halves mirror each other
            for (int x = FactoryLayout.BX0; x <= FactoryLayout.BX1; x++)
                for (int y = 0; y <= FactoryLayout.WALL; y++) {
                    int other = FactoryLayout.BX0 + FactoryLayout.BX1 - x;
                    assertEquals(blocks.get(x + "," + y + "," + FactoryLayout.BZ0), blocks.get(other + "," + y + "," + FactoryLayout.BZ0), "front wall " + x + "," + y);
                }
        }
    }

    @Test
    void theStagesDifferInLooks() {
        Map<Integer, Map<String, String>> st = new HashMap<>();
        for (int stage = 1; stage <= 5; stage++) {
            Map<String, String> m = new HashMap<>();
            for (HallLayout.Block b : FactoryLayout.of(stage).blocks()) m.put(b.x() + "," + b.y() + "," + b.z(), b.data());
            st.put(stage, m);
        }
        int ridge = FactoryLayout.roof(15);
        // 1단계 a rusty tin roof and patched brick, 2단계 on a blue roof and white panels
        assertTrue(st.get(1).get("15," + ridge + ",20").contains("copper"));
        assertEquals("minecraft:blue_concrete", st.get(2).get("15," + ridge + ",20"));
        assertTrue(st.get(1).values().stream().anyMatch(v -> v.equals("minecraft:bricks")));
        assertTrue(st.get(1).values().stream().anyMatch(v -> v.equals("minecraft:cobweb")));
        assertTrue(st.get(2).values().stream().noneMatch(v -> v.equals("minecraft:cobweb")));
        // 3단계 asphalt and lamps, 4단계 trees and solar panels, 5단계 a fountain and the glass front
        assertEquals("minecraft:black_concrete", st.get(3).get("-15,-1,20"));
        assertTrue(st.get(3).values().stream().anyMatch(v -> v.startsWith("minecraft:lantern")));
        assertTrue(st.get(4).values().stream().anyMatch(v -> v.startsWith("minecraft:oak_log")));
        assertTrue(st.get(4).values().stream().anyMatch(v -> v.equals("minecraft:daylight_detector")));
        assertTrue(st.get(5).values().stream().anyMatch(v -> v.equals("minecraft:water")));
        assertTrue(st.get(5).values().stream().anyMatch(v -> v.equals("minecraft:light_blue_stained_glass")));
        for (int stage = 2; stage <= 5; stage++) assertTrue(st.get(stage).size() > st.get(stage - 1).size() * 0.9, "stage " + stage);
        assertEquals("minecraft:light_blue_concrete", FactoryLayout.concrete("#3d7be0"));
    }
    /** The layout as JSON for tools/assetgen/factory_preview.py (written under build/). */
    @Test
    void writesThePreviewJson() throws IOException {
        for (int stage = 1; stage <= 5; stage++) previewJson(stage, false);
    }

    private void previewJson(int stage, boolean big) throws IOException {
        FactoryLayout.Layout l = FactoryLayout.of(stage, "금빛농산", "#3d7be0");
        StringBuilder sb = new StringBuilder("{\"blocks\":[");
        boolean first = true;
        for (HallLayout.Block b : l.blocks()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('[').append(b.x()).append(',').append(b.y()).append(',').append(b.z()).append(",\"").append(b.data()).append("\"]");
        }
        sb.append("],\"stations\":[");
        first = true;
        for (FactoryLayout.Station s : l.stations()) {
            if (!first) sb.append(',');
            first = false;
            sb.append("[\"").append(s.role().word).append("\",").append(s.x()).append(',').append(s.y()).append(',').append(s.z()).append(']');
        }
        sb.append("],\"props\":[");
        first = true;
        for (FactoryLayout.Prop pr : l.props()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('[').append(pr.x()).append(',').append(pr.y()).append(',').append(pr.z()).append(",\"").append(pr.model()).append("\",").append(pr.yaw()).append(',').append(pr.scale()).append(']');
        }
        sb.append("]}");
        Path out = Path.of("build", "factory_" + stage + (big ? "_big" : "") + ".json");
        Files.createDirectories(out.getParent());
        Files.writeString(out, sb.toString());
        assertTrue(Files.size(out) > 1000);
    }

    // ------------------------------------------------------------------------------------------ the line

    @Test
    void aMixedPalletTakesTheJobsGoodsDearestFirstAndToppedUpByTheCheapest() {
        Map<String, Double> base = Map.of("a", 1000.0, "b", 300.0, "c", 7.0, "x", 5000.0);
        Map<String, Integer> stock = new TreeMap<>(Map.of("a", 40, "b", 100, "c", 1000, "x", 99));
        Set<String> mix = Set.of("a", "b", "c");
        FactoryWork.Pick p = FactoryWork.pickMixed(stock, mix, base, 50_000);
        assertNotNull(p);
        assertFalse(p.take().containsKey("x"), "only the job's goods");
        assertTrue(p.value() >= 50_000 && p.value() < 50_000 + 7, "just over: " + p.value());
        assertEquals(40, p.take().get("a"), "the dearest first");
        assertNull(FactoryWork.pickMixed(stock, mix, base, 200_000), "not enough of them");
        // short of a whole cheap one: topped up with the cheapest left
        Map<String, Integer> s2 = new TreeMap<>(Map.of("a", 1, "b", 1));
        FactoryWork.Pick p2 = FactoryWork.pickMixed(s2, mix, base, 1_100);
        assertEquals(1_300, p2.value());
        assertEquals(Map.of("a", 1, "b", 1), p2.take());
    }

    @Test
    void theFourStationsMakeAPalletAndItsQualityFromTheGauge() {
        FactorySpec s = spec();
        FactoryWork w = new FactoryWork();
        w.stock.put("economy:rice", 1000);
        w.stock.put("economy:iron_nails", 30);
        w.order = FactorySpec.Size.BASIC;
        assertEquals(Map.of(), FactoryWork.missing(w.stock, s.kinds().get("farmer").basic().inputs()));
        assertEquals("empty", w.processRefusal(4));
        int batches = s.work().batches(18_200);
        assertEquals(2, batches);
        w.load(FactorySpec.Size.BASIC, s.kinds().get("farmer").basic().inputs(), 18_200, batches);
        assertEquals(850, w.stock.get("economy:rice"));
        assertFalse(w.stock.containsKey("economy:iron_nails"), "used up: gone from the stock");
        assertThrows(IllegalStateException.class, () -> w.load(FactorySpec.Size.S, Map.of(), 1, 1));
        assertNull(w.processRefusal(4));
        w.processed(true);
        w.processed(false);
        assertEquals("done", w.processRefusal(4));
        assertFalse(w.full(), "not packed yet");
        assertEquals(2, w.pack(2));
        assertTrue(w.full());
        assertEquals(6, w.levels(2));
        assertEquals(1, s.work().quality(w.hits, w.batches), "1 of 2 green: 보통");
        assertEquals(3, s.work().quality(2, 2));
        assertEquals(2, s.work().quality(6, 10));
        w.ship(FactorySpec.palletId("farmer", FactorySpec.Size.BASIC, 1));
        assertFalse(w.busy());
        assertEquals(1, w.rack.get("economy:pallet_farmer_basic_1"));
        assertTrue(w.takeOut("economy:pallet_farmer_basic_1"));
        assertFalse(w.takeOut("economy:pallet_farmer_basic_1"));
        // the shelf holds only so many
        FactoryWork v = new FactoryWork();
        v.load(FactorySpec.Size.L, Map.of(), 100_000, s.work().batches(100_000));
        assertEquals(10, v.batches);
        for (int i = 0; i < 4; i++) v.processed(false);
        assertEquals("shelf", v.processRefusal(4));
    }

    @Test
    void theSecondLineIsKeptWithTheCompanyAndUsesTheSameStockAndRack() {
        Company c = new Company(java.util.UUID.randomUUID(), "금빛농산", "farmer", "#3d7be0", 1L);
        assertFalse(c.line2.busy());
        assertFalse(c.extraText().contains("line2="), "an idle second line is not stored");
        c.line2.load(FactorySpec.Size.BASIC, Map.of(), 18_200, 2);
        c.line2.processed(true);
        Company back = new Company(c.owner, c.name, c.job, c.color, 1L);
        back.readExtra(c.extraText());
        assertTrue(back.line2.busy());
        assertEquals(1, back.line2.processed);
        assertEquals(2, back.line2.batches);
        assertTrue(back.line2.stock.isEmpty() && back.line2.rack.isEmpty(), "its stock and rack are the first line's");
        // line 3 and the 적재 임시 보관 are kept the same way
        c.line3.load(FactorySpec.Size.BASIC, Map.of(), 18_200, 2);
        c.hold.put("economy:pallet_farmer_s_1", 2);
        c.hold.put("economy:pallet_farmer_l_4", 1);
        back = new Company(c.owner, c.name, c.job, c.color, 1L);
        back.readExtra(c.extraText());
        assertTrue(back.line3.busy());
        assertEquals(Map.of("economy:pallet_farmer_s_1", 2, "economy:pallet_farmer_l_4", 1), back.hold);
        assertEquals(3, back.held());
        assertSame(back.line2, back.line(2));
        assertSame(back.work, back.line(1));
        c.hold.clear();
        assertFalse(c.extraText().contains("hold="), "an empty 적재 임시 보관 is not stored");
    }

    /** 3.195.0 (EM): 수입 원자재 and the 회사 부품 are gone; what is left is paid back once, at what it cost or what went in. */
    @Test
    void leftImportCratesAndPartsArePaidBackOnce() {
        YamlConfiguration f = yaml("factory.yml");
        Retired r = Retired.parse(f.getConfigurationSection("retired"));
        assertEquals(18_000, r.refund("economy:import_crate"), "what one cost: 원료값 2만 × 0.9");
        assertEquals(90_000, r.refund("economy:import_goods"), "the big crate of before 3.167.0: 10만 × 0.9");
        assertEquals(150, r.refund("economy:tin_can"), "the 수출항 price");
        Map<String, Double> base = FactorySpec.withReference(new HashMap<>(FactorySpec.bases(shop())), yaml("jobs.yml"));
        assertEquals(Math.round(200 * base.get("economy:steel_ingot") + 40 * base.get("economy:tempering_stone")
                + 100 * base.get("economy:cut_crystal")), r.refund("economy:vehicle_parts"), "차량 부품: what went in");
        assertEquals(0, r.refund("economy:rice"));
        assertEquals(0, r.refund(null));
        // a 입고장 gives them up, the rest stays
        FactoryWork w = FactoryWork.decode("s=economy:import_crate*3,economy:tin_can*50,economy:fish_meat*10");
        Map<String, Integer> got = r.takeFrom(w.stock);
        assertEquals(Map.of("economy:fish_meat", 10), w.stock);
        assertEquals(3 * 18_000 + 50 * 150, r.worth(got));
        assertEquals(Map.of(), r.takeFrom(w.stock), "paid once");
        assertEquals(got, Retired.decode(Retired.encode(got)), "the note for the boss");
        // nothing sells, makes or takes them any more; they stay defined (a leftover must still be known) with their look
        assertFalse(f.contains("import"));
        assertFalse(f.contains("parts"));
        assertFalse(f.contains("truck.part"));
        YamlConfiguration items = yaml("items/factory.yml");
        for (String id : r.refunds().keySet()) {
            String key = id.substring("economy:".length());
            assertTrue(items.contains(key), key);
            assertFalse(items.contains(key + ".browse-tab"), key + " is not browsed");
            assertTrue(Files.exists(PACK.resolve("textures/" + items.getString(key + ".texture") + ".png")), key);
            assertFalse(shop().goods().stream().anyMatch(g -> g.id().equals(id)), id + " is not sold");
        }
        for (FactorySpec.Kind k : spec().kinds().values()) {
            for (FactorySpec.Basic b : new FactorySpec.Basic[]{k.basic(), k.mid(), k.high()}) {
                for (String in : b.inputs().keySet()) assertEquals(0, r.refund(in), k.job() + " " + b.name() + " takes " + in);
            }
        }
    }

    /** Every key drawn on the 사무실 screen has its button or is one of the empty keys EM kept, and every button sits on its key. */
    @Test
    void theOfficeButtonsSitOnTheirDrawnKeys() {
        List<String> rows = yaml("menus/factory.yml").getStringList("factory_office.layout");
        Map<Character, Integer> at = new HashMap<>();
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < 9; c++) {
                char k = rows.get(r).charAt(c);
                int slot = r * 9 + c;
                if (k == 'X') assertTrue(java.util.Arrays.stream(FactoryOffice.EMPTY).anyMatch(e -> e == slot), "empty key at " + slot);
                else if (k != 'O') at.putIfAbsent(k, slot);
            }
        }
        for (int e : FactoryOffice.EMPTY) assertEquals('X', rows.get(e / 9).charAt(e % 9), "empty key " + e);
        Map<Character, Integer> want = Map.of('V', FactoryOffice.VAULT, 'C', FactoryOffice.COMPANY, 'L', FactoryOffice.LINE,
                'B', FactoryOffice.BOARD, 'U', FactoryOffice.UPGRADE, 'E', FactoryOffice.EQUIP, 'T', FactoryOffice.TRUCK,
                'S', FactoryOffice.STAFF, 'F', FactoryOffice.SWITCH, 'R', FactoryOffice.RACK);
        at.remove('.');
        assertEquals(want, at);
        for (int i = 0; i < FactoryOffice.ORDERS.length; i++) {
            assertEquals('O', rows.get(FactoryOffice.ORDERS[i] / 9).charAt(FactoryOffice.ORDERS[i] % 9), "order " + i);
        }
    }

    /** The 증축 card says the contract ratio of its stage (it said the ratios of before 3.190.0 until 3.195.0). */
    @Test
    void theUpgradeCardsSayTheirStagesContractRatio() {
        YamlConfiguration m = YamlConfiguration.loadConfiguration(new java.io.File("src/main/resources/messages.yml"));
        List<Double> ratios = yaml("factory.yml").getDoubleList("contracts.stage-ratio");
        assertEquals(5, ratios.size());
        for (int stage = 2; stage <= 5; stage++) {
            String text = m.getString("factory.upgrade-what-" + stage, "");
            String want = "계약 값 ×" + String.format(java.util.Locale.ROOT, "%.2f", ratios.get(stage - 1));
            assertTrue(text.contains(want), stage + "단계: " + want + " in " + text);
            assertFalse(text.contains("수입"), stage + "단계");
        }
    }

    @Test
    void theLineIsStoredAsOneLineAndReadBack() {
        FactoryWork w = new FactoryWork();
        w.stock.put("economy:rice", 20);
        w.stock.put("minecraft:wheat", 3);
        w.rack.put("economy:pallet_farmer_l_2", 2);
        w.order = FactorySpec.Size.L;
        w.load(FactorySpec.Size.M, Map.of("economy:rice", 5), 200_000, 8);
        w.processed(true);
        w.processed(true);
        w.pack(2);
        w.processed(false);
        String text = w.encode();
        FactoryWork r = FactoryWork.decode(text);
        assertEquals(text, r.encode());
        assertEquals(FactorySpec.Size.L, r.order);
        assertEquals(FactorySpec.Size.M, r.loaded);
        assertEquals(15, r.stock.get("economy:rice"));
        assertEquals(3, r.processed);
        assertEquals(1, r.shelf);
        assertEquals(2, r.hits);
        assertEquals(4, r.boxes);
        assertEquals(new LinkedHashMap<>(w.rack), new LinkedHashMap<>(r.rack));
        assertEquals("o=|p=|s=|r=", new FactoryWork().encode());
        assertFalse(FactoryWork.decode("garbage|p=1,2|s=x*y").busy());
        assertFalse(FactoryWork.decode(null).busy());
    }

    @Test
    void theGaugeSweepsThereAndBack() {
        assertEquals(0, FactoryWork.Gauge.marker(0, 8), 1e-9);
        assertEquals(1, FactoryWork.Gauge.marker(4, 8), 1e-9);
        assertEquals(0, FactoryWork.Gauge.marker(8, 8), 1e-9);
        assertEquals(0.5, FactoryWork.Gauge.marker(2, 8), 1e-9);
        FactoryWork.Gauge g = FactoryWork.Gauge.of(0.5, 0.2);
        assertTrue(g.start() >= 0.15 && g.start() + g.width() <= 0.85 + 1e-9);
        assertTrue(g.hit(g.start() + 0.1));
        assertFalse(g.hit(g.start() - 0.01));
        String bar = g.bar(g.start() + 0.1, 20, "G", ".", "V");
        assertEquals(20, bar.length());
        assertEquals(1, bar.chars().filter(c -> c == 'V').count());
        assertTrue(bar.contains("G"));
        assertTrue(FactoryWork.Gauge.of(0, 0.2).start() >= 0.15 - 1e-9);
        assertTrue(FactoryWork.Gauge.of(1, 0.2).start() + 0.2 <= 0.85 + 1e-9);
    }

    @Test
    void companyNamesAndSites() {
        assertTrue(Company.validName("금빛농산"));
        assertTrue(Company.validName("STSV2"));
        assertFalse(Company.validName("a"));
        assertFalse(Company.validName("금빛 농산"), "no spaces");
        assertFalse(Company.validName("<red>x"), "no tags");
        assertFalse(Company.validName("가나다라마바사아자차카타파"), "12 at most");
        HallLayout.Site s = new HallLayout.Site("world", -10, 64, 33, 3);
        assertEquals(s, Company.parseSite(Company.siteText(s)));
        assertNull(Company.parseSite("x;1"));
        assertNull(Company.siteText(null));
    }

    // ------------------------------------------------------------------------------------------ 2차: stages, the forklift

    @Test
    void stagesCostMoreAndRunMore() {
        FactorySpec s = spec();
        assertTrue(s.maxStage() >= 2);
        assertFalse(s.stage(1).auto(), "1단계 is worked by hand");
        assertTrue(s.stage(2).auto(), "2단계: the belt loads and processes");
        for (int i = 2; i <= s.maxStage(); i++) {
            assertTrue(s.stage(i).cost() > s.stage(i - 1).cost(), "stage " + i + " costs more");
            assertTrue(s.stage(i).upkeep() > s.stage(i - 1).upkeep(), "stage " + i + ": more upkeep");
            assertTrue(s.stage(i).shelf() >= s.stage(i - 1).shelf());
        }
        assertEquals(s.found().cost(), s.stage(1).cost());
    }

    @Test
    void theForkliftIsAVehicleNobodyCanBuyOrKeep() {
        YamlConfiguration items = yaml("items/factory.yml");
        var f = items.getConfigurationSection("factory_forklift");
        assertNotNull(f);
        assertNotNull(f.getConfigurationSection("vehicle"));
        assertTrue(Files.exists(PACK.resolve("models/factory_forklift.bbmodel")));
        assertFalse(shop().goods().stream().anyMatch(g -> g.id().equals("economy:factory_forklift")));
    }

    @Test
    void fromTheThirdStageStaffRunItAway() {
        FactorySpec s = spec();
        assertEquals(5, s.maxStage());
        assertEquals(0, s.stage(2).awayHours(), "2단계: only while the owner is on");
        assertEquals(12, s.stage(3).awayHours());
        assertEquals(24, s.stage(4).awayHours());
        for (int i = 3; i <= 5; i++) {
            assertTrue(s.stage(i).auto(), i + "단계");
            assertTrue(s.stage(i).autoHit() >= s.stage(i - 1).autoHit());
        }
        YamlConfiguration f = yaml("factory.yml");
        List<Integer> prices = f.getIntegerList("equipment.prices");
        assertEquals(10, prices.size());
        for (int i = 1; i < prices.size(); i++) assertTrue(prices.get(i) > prices.get(i - 1));
        assertEquals(List.of(9, 21), f.getIntegerList("freight.times"));
        assertEquals("economy:chairman", f.getString("chairman-title"));
        assertTrue(yaml("titles/titles.yml").contains("chairman"));
    }

    @Test
    void theBiggerStagesStayOnTheLot() {
        for (int stage = 3; stage <= 5; stage++) {
            FactoryLayout.Layout l = FactoryLayout.of(stage);
            for (HallLayout.Block b : l.blocks()) {
                assertTrue(b.x() >= FactoryLayout.X0 && b.x() <= FactoryLayout.X1 && b.z() >= 0 && b.z() <= FactoryLayout.Z1
                        && b.y() <= FactoryLayout.CLEAR_TOP, stage + "단계 " + b);
            }
            assertTrue(l.blocks().size() > FactoryLayout.of(stage - 1).blocks().size(), stage + "단계 builds more");
        }
    }

    @Test
    void specialPalletsClimbWithTheStagesAndTakeAnotherJobsGoods() {
        FactorySpec s = spec();
        var base = FactorySpec.bases(shop());
        for (FactorySpec.Kind k : s.kinds().values()) {
            assertNotNull(k.mid(), k.job());
            assertNotNull(k.high(), k.job());
            long basic = s.raw(k.job(), FactorySpec.Size.BASIC, base), mid = s.raw(k.job(), FactorySpec.Size.MID, base),
                    high = s.raw(k.job(), FactorySpec.Size.HIGH, base);
            assertTrue(basic < mid && mid < high, k.job() + ": " + basic + " < " + mid + " < " + high);
            assertTrue(mid >= 5_000 && high <= 200_000, k.job());
            double hm = machineHours(k.mid().inputs(), machines()), hh = machineHours(k.high().inputs(), machines());
            assertTrue(hm <= 14 && hh <= 14, k.job() + ": 중급 " + hm + "h · 고급 " + hh + "h");
        }
        assertEquals(3, FactorySpec.stageFor(FactorySpec.Size.MID));
        assertEquals(4, FactorySpec.stageFor(FactorySpec.Size.HIGH));
        assertTrue(s.export().factor(FactorySpec.Size.HIGH) > s.export().factor(FactorySpec.Size.MID));
        assertTrue(s.export().factor(FactorySpec.Size.MID) > s.export().factor(FactorySpec.Size.BASIC));
        assertEquals(FactorySpec.Size.MID, FactorySpec.Size.of("중급"));
        assertEquals(FactorySpec.Size.M, FactorySpec.Size.of("중"));
        // 3.195.0: no 회사 부품; the 수산 공장's 중급 takes 철판 (the 대장장이's) where it took 통조림 캔, the truck is money only
        assertTrue(s.kinds().get("fisher").mid().inputs().containsKey("economy:iron_plate"));
        assertTrue(yaml("factory.yml").getLong("truck.cost") > 0);
    }

    @Test
    void aSecondFactoryHasItsOwnKeyAndKeepsItsBossThroughTheStore() {
        java.util.UUID boss = java.util.UUID.randomUUID();
        java.util.UUID key = Company.secondKey(boss);
        assertNotEquals(boss, key);
        assertEquals(key, Company.secondKey(boss));
        Company two = new Company(key, "둘째", "cook", "#ffffff", 1);
        assertFalse(two.second());
        two.runBy(boss);
        assertTrue(two.second());
        Company back = new Company(key, "둘째", "cook", "#ffffff", 1);
        back.readExtra(two.extraText());
        assertEquals(boss, back.boss);
        assertTrue(back.second());
        Company one = new Company(boss, "첫째", "farmer", "#ffffff", 1);
        one.readExtra(one.extraText());
        assertEquals(boss, one.boss);
        assertFalse(one.second());
    }

    @Test
    void everyBuyerHasAVisit() throws IOException {
        YamlConfiguration f = yaml("factory.yml");
        Set<String> countries = new HashSet<>();
        for (String b : f.getStringList("contracts.buyers")) countries.add(b.substring(0, b.indexOf(' ')));
        assertTrue(countries.size() >= 10);
        for (String who : countries) {
            String at = "contracts.visit." + who;
            assertTrue(f.isConfigurationSection(at), "바이어 방문: " + who);
            String skin = f.getString(at + ".skin");
            assertNotNull(skin, who);
            String file = skin.replace(" slim", "").substring("economy:".length());
            assertTrue(Files.exists(PACK.resolve("assets/economy/textures/" + file + ".png")), who + ": " + file);
            assertTrue(FactoryModule.isCargoTruck(f.getString(at + ".truck")), who + " drives a cargo truck");
            String voice = f.getString(at + ".voice", "low");
            assertTrue(voice.equals("low") || voice.equals("high"), who + ": voice " + voice);
            assertEquals(skin.endsWith(" slim"), voice.equals("high"), who + ": the voice goes with the skin");
            List<String> check = f.getStringList(at + ".check"), thanks = f.getStringList(at + ".thanks");
            assertTrue(check.size() >= 3 && thanks.size() >= 1, who);
            List<String> all = new ArrayList<>(check);
            all.addAll(thanks);
            all.add(f.getString(at + ".none"));
            for (String line : all) {
                FactoryBuyer.Talk t = FactoryBuyer.Talk.of(line);
                assertNotNull(t, who);
                assertFalse(t.said().isEmpty() || t.means().isEmpty(), who + ": " + line);
                assertTrue(t.means().endsWith("뜻"), "말풍선 아래는 \"(… 라는 뜻)\": " + line);
                assertFalse(line.contains("<"), who + ": " + line);
            }
        }
        assertTrue(f.getInt("contracts.inspect") == 30);
        // their voices are in the core pack (sounds_voice.py)
        String sounds = Files.readString(Path.of(System.getProperty("stsv.content")).getParent().resolve("../content/stsv/assets/stsv/sounds.json").normalize());
        for (String voice : List.of("low", "high")) {
            for (String kind : List.of("talk_1", "talk_2", "talk_3", "talk_4", "hmm", "laugh")) {
                assertTrue(sounds.contains("\"npc." + voice + "." + kind + "\""), "sounds.json: npc." + voice + "." + kind);
            }
        }
        List<Integer> arrive = f.getIntegerList("contracts.arrive");
        assertTrue(arrive.size() == 2 && arrive.get(0) <= arrive.get(1) && arrive.get(1) <= 180, "바이어는 3분 안에 와요");
    }

    @Test
    void theFactoryBuildingIsGuarded() {
        for (int facing = 0; facing < 4; facing++) {
            HallLayout.Site site = new HallLayout.Site("world", 100, 64, -200, facing);
            for (int[] q : new int[][]{{0, 0, 0}, {-24, 5, 47}, {39, -3, 12}, {7, 20, 30}}) {
                int[] w = site.block(q[0], q[1], q[2]);
                assertArrayEquals(q, FactoryGuard.local(site, w[0], w[1], w[2]), "facing " + facing);
            }
        }
        for (int stage = 1; stage <= 5; stage++) {
            Map<Long, String> shape = FactoryGuard.shape(stage);
            assertTrue(shape.size() > 1000, stage + "단계: " + shape.size());
            for (String d : shape.values()) assertFalse(FactoryGuard.air(d), d);
            // the hall's side walls (x -4 and 35) stand all along
            for (int z = 8; z <= 38; z += 6) {
                assertTrue(shape.containsKey(FactoryGuard.key(-4, 2, z)) && shape.containsKey(FactoryGuard.key(35, 2, z)), stage + "단계 벽 z " + z);
            }
        }
        assertTrue(FactoryGuard.air("minecraft:air") && FactoryGuard.air("cave_air") && !FactoryGuard.air("minecraft:stairs"));
        assertNotEquals(FactoryGuard.key(1, 2, 3), FactoryGuard.key(3, 2, 1));
        assertNotEquals(FactoryGuard.key(-24, -6, 0), FactoryGuard.key(-24, -5, 0));
    }
}
