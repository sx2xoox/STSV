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
            assertTrue(h >= 2 && h <= 8, k.job() + ": a 기본 팔레트 is a few machine hours, not dozens: " + h);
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

    @Test
    void exportPortPaysRawTimesMixedTimesQuality() {
        FactorySpec s = spec();
        Map<String, Double> base = FactorySpec.bases(shop());
        assertEquals(90_000, s.exportValue("economy:pallet_farmer_l_1", base), 1e-6, "모듬 대 · 보통 = 10만 x 0.9");
        assertEquals(100_000 * 0.9 * 1.10, s.exportValue("economy:pallet_farmer_l_3", base), 1e-6, "최상 +10%");
        long rice = s.raw("farmer", FactorySpec.Size.BASIC, base);
        assertEquals(rice * 1.05, s.exportValue("economy:pallet_farmer_basic_2", base), 1e-6, "기본 팔레트: no 모듬 cut");
        DockGoods export = s.exportGoods(base);
        assertTrue(export.buys("economy:pallet_cook_m_2"));
        assertFalse(export.buys("economy:kimchi"), "an export port buys pallets only");
        assertEquals(1.0, export.ratio(), 1e-9);
        // weight: raw / 1000, so a 1톤 truck (payload 1000) takes ten big pallets
        Map<String, Double> w = s.weights(base);
        assertEquals(100, w.get("economy:pallet_farmer_l_1"), 1e-9);
        assertEquals(10, w.get("economy:pallet_farmer_s_3"), 1e-9);
        WeightTable t = WeightTable.NONE.withWeights(w);
        assertEquals(10, (int) Math.floor(1000 / t.weight("economy:pallet_miner_l_2")));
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
        assertEquals(90_000, export.plan(bed).total());
        assertEquals(DockLayout.Kind.EXPORT, DockLayout.Kind.of("수출항"));
        assertTrue(DockLayout.Kind.EXPORT.port(), "laid out as a port");
        Dock d = new Dock("부산", DockLayout.Kind.EXPORT, "world", 0, 64, 0, 0, "", 0);
        assertEquals(1.0, d.ratio(export.ratio()), 1e-9);
        DockLayout.Layout l = DockLayout.of(DockLayout.Kind.EXPORT, "부산");
        assertEquals(3, l.zones().size(), "the quay's mooring zones too");
    }

    // ------------------------------------------------------------------------------------------ the layout

    @Test
    void theLotFillsExactlyItsSixChunksWhicheverWayItFaces() {
        for (int facing = 0; facing < 4; facing++) {
            for (int[] gate : new int[][]{{0, 0}, {-7, 13}, {120, -45}}) {
                HallLayout.Site site = FactoryLayout.site("world", gate[0], gate[1], 70, facing);
                int[] box = site.box(new HallLayout.Box(FactoryLayout.X0, 0, 0, FactoryLayout.X1, 0, FactoryLayout.Z1));
                Set<String> want = new HashSet<>();
                for (long[] c : FactoryLayout.lotChunks(gate[0], gate[1], facing)) want.add(c[0] + "," + c[1]);
                assertEquals(6, want.size());
                Set<String> got = new HashSet<>();
                for (int cx = box[0] >> 4; cx <= box[3] >> 4; cx++) for (int cz = box[2] >> 4; cz <= box[5] >> 4; cz++) got.add(cx + "," + cz);
                assertEquals(want, got, "facing " + facing);
                assertEquals(0, Math.floorMod(box[0], 16));
                assertEquals(0, Math.floorMod(box[2], 16));
                assertEquals(15, Math.floorMod(box[3], 16));
                assertEquals(15, Math.floorMod(box[5], 16));
                // the gate's chunk is in the front row, its middle
                int[] g = site.block(0, 0, 0);
                assertEquals(gate[0] + "," + gate[1], (g[0] >> 4) + "," + (g[2] >> 4), "facing " + facing);
                int[] back = site.block(0, 0, FactoryLayout.Z1);
                assertNotEquals((g[0] >> 4) + "," + (g[2] >> 4), (back[0] >> 4) + "," + (back[2] >> 4), "the building is away from the gate");
            }
        }
    }

    @Test
    void everyStationIsABlockOfTheFactoryAndTheBuildingHasAWayIn() {
        for (int stage = 1; stage <= 5; stage++) stationsAndWays(stage);
        // 2단계: the 포장동 stands beside 1동, the belt goes through both walls
        Set<String> two = new HashSet<>();
        for (HallLayout.Block b : FactoryLayout.of(2).blocks()) two.add(b.x() + "," + b.y() + "," + b.z());
        assertTrue(two.contains(FactoryLayout.AX0 + ",0," + FactoryLayout.AZ0), "the 포장동");
        assertFalse(two.contains(FactoryLayout.BX0 + ",0,19"), "a way through 1동's wall");
        assertFalse(two.contains(FactoryLayout.AX1 + ",0,19"), "a way through 2동's wall");
        assertTrue(FactoryLayout.of(2).blocks().size() > FactoryLayout.of(1).blocks().size());
    }

    private void stationsAndWays(int stage) {
        FactoryLayout.Layout l = FactoryLayout.of(stage, "금빛농산", "#3d7be0");
        Map<String, String> blocks = new TreeMap<>();
        for (HallLayout.Block b : l.blocks()) {
            assertTrue(b.x() >= FactoryLayout.X0 && b.x() <= FactoryLayout.X1 && b.z() >= 0 && b.z() <= FactoryLayout.Z1, "in the lot: " + b);
            assertTrue(b.y() <= FactoryLayout.CLEAR_TOP, "under the cleared height: " + b);
            assertNull(blocks.put(b.x() + "," + b.y() + "," + b.z(), b.data()), "one block per place: " + b);
            for (int f = 0; f < 4; f++) assertNotNull(HallLayout.rotate(b.data(), f));
        }
        for (FactoryLayout.Role r : FactoryLayout.Role.values()) assertNotNull(l.station(r), r.name());
        for (FactoryLayout.Station s : l.stations()) assertNotNull(blocks.get(s.x() + "," + s.y() + "," + s.z()), "a station is a block: " + s);
        // the line's stations are barriers under 3D pieces, each piece a model of the content pack, standing in the lot
        Set<String> models = new HashSet<>();
        for (FactoryLayout.Prop pr : l.props()) {
            models.add(pr.model());
            assertTrue(Files.exists(Path.of("content/economy/models/" + pr.model() + ".bbmodel")), "a drawn model: " + pr.model());
            assertTrue(pr.x() > FactoryLayout.X0 && pr.x() < FactoryLayout.X1 && pr.z() > 0 && pr.z() < FactoryLayout.Z1, "in the lot: " + pr);
        }
        for (String m : List.of("factory_stock_rack", "factory_hopper", "factory_processor", "factory_pack_table", "factory_conveyor",
                "factory_pallet_bay", "factory_office", "factory_ship_rack")) assertTrue(models.contains(m), m);
        if (stage >= 3) assertTrue(models.contains("factory_robot_arm") && models.contains("factory_packer"), "the 자동화동's robots");
        for (FactoryLayout.Station s : l.stations()) {
            if (s.y() >= 0) assertEquals("minecraft:barrier", blocks.get(s.x() + "," + s.y() + "," + s.z()), "a station under a piece: " + s);
        }
        // between the machines there is room to stand on both sides of the belt (only the belt itself is blocked)
        for (int x : new int[]{FactoryLayout.INPUT_X - 2, FactoryLayout.PROCESS_X - 2, FactoryLayout.PACK_X - 2})
            for (int z : new int[]{FactoryLayout.LINE_Z - 1, FactoryLayout.LINE_Z + 1}) {
                assertNull(blocks.get(x + ",0," + z), "room to stand at " + x + "," + z);
                assertNull(blocks.get(x + ",1," + z), "room to stand at " + x + "," + z);
            }
        assertEquals("minecraft:barrier", blocks.get((FactoryLayout.INPUT_X - 2) + ",0," + FactoryLayout.LINE_Z), "the belt");
        // the gaps are wide: everything between two machines' middles is free beside the belt
        for (int[] gap : new int[][]{{FactoryLayout.PROCESS_X + 1, FactoryLayout.INPUT_X - 1}, {FactoryLayout.PACK_X + 1, FactoryLayout.PROCESS_X - 1}}) {
            assertTrue(gap[1] - gap[0] + 1 >= 4, "4 blocks between machines");
            for (int x = gap[0]; x <= gap[1]; x++)
                for (int z : new int[]{FactoryLayout.LINE_Z - 1, FactoryLayout.LINE_Z + 1}) assertNull(blocks.get(x + ",0," + z), "room at " + x + "," + z);
        }
        // the shutter is open (4 high) and the yard in front of it is free to the 출하장
        for (int x = FactoryLayout.SHUTTER_X0; x <= FactoryLayout.SHUTTER_X1; x++)
            for (int y = 0; y <= 3; y++) assertNull(blocks.get(x + "," + y + "," + FactoryLayout.BZ0), "shutter " + x + "," + y);
        HallLayout.Box ship = l.ship();
        assertTrue(ship.maxZ() < FactoryLayout.BZ0, "the 출하장 is in the yard");
        for (int x = ship.minX(); x <= ship.maxX(); x++) for (int z = ship.minZ(); z <= ship.maxZ(); z++) {
            assertNull(blocks.get(x + ",0," + z), "nothing stands in the 출하장");
        }
        // the gate is open
        for (int x = -5; x <= 4; x++) assertNull(blocks.get(x + ",0,0"), "gate " + x);
        // the banner
        assertTrue(l.labels().stream().anyMatch(t -> t.text().contains("금빛농산")));
        // the 입고장 behind ①, the line's stations from the right to the left
        assertTrue(l.station(FactoryLayout.Role.STOCK).z() > l.station(FactoryLayout.Role.INPUT).z());
        assertTrue(l.station(FactoryLayout.Role.INPUT).x() > l.station(FactoryLayout.Role.PROCESS).x());
        assertTrue(l.station(FactoryLayout.Role.PROCESS).x() > l.station(FactoryLayout.Role.PACK).x());
        assertTrue(l.station(FactoryLayout.Role.PACK).x() > l.station(FactoryLayout.Role.PALLET).x());
        assertTrue(FactoryLayout.roof(0) > FactoryLayout.roof(FactoryLayout.BX0), "a gable");
    }

    @Test
    void fromTheFourthStageTheLotGrowsToTwelveChunksAroundTheOldOne() {
        for (int facing = 0; facing < 4; facing++) {
            for (int[] gate : new int[][]{{0, 0}, {-7, 13}, {120, -45}}) {
                HallLayout.Site site = FactoryLayout.site("world", gate[0], gate[1], 70, facing);
                Set<String> small = new HashSet<>(), big = new HashSet<>();
                for (long[] c : FactoryBuilder.chunks(site, false)) small.add(c[0] + "," + c[1]);
                for (long[] c : FactoryBuilder.chunks(site, true)) big.add(c[0] + "," + c[1]);
                assertEquals(6, small.size());
                assertEquals(12, big.size(), "4 x 3 chunks, facing " + facing);
                assertTrue(big.containsAll(small), "the first lot stays inside, facing " + facing);
                int[] box = site.box(FactoryLayout.of(FactoryLayout.BIG_STAGE, true).bounds());
                assertEquals(0, Math.floorMod(box[0], 16));
                assertEquals(0, Math.floorMod(box[2], 16));
                assertEquals(15, Math.floorMod(box[3], 16));
                assertEquals(15, Math.floorMod(box[5], 16));
            }
        }
        // under 4단계 there is no grown lot
        assertEquals(FactoryLayout.of(3).bounds(), FactoryLayout.of(3, true).bounds());
    }

    @Test
    void theGrownLotHasTheWarehouseTheTruckGateAndKeepsTheFactory() {
        for (int stage = FactoryLayout.BIG_STAGE; stage <= 5; stage++) {
            FactoryLayout.Layout l = FactoryLayout.of(stage, "금빛농산", "#3d7be0", true), first = FactoryLayout.of(stage);
            Map<String, String> blocks = new TreeMap<>();
            for (HallLayout.Block b : l.blocks()) {
                assertTrue(b.x() >= FactoryLayout.X0 && b.x() <= FactoryLayout.XB1 && b.z() >= 0 && b.z() <= FactoryLayout.ZB1, "in the lot: " + b);
                assertTrue(b.y() <= FactoryLayout.CLEAR_TOP, "under the cleared height: " + b);
                assertNull(blocks.put(b.x() + "," + b.y() + "," + b.z(), b.data()), "one block per place: " + b);
                for (int f = 0; f < 4; f++) assertNotNull(HallLayout.rotate(b.data(), f));
            }
            for (FactoryLayout.Station s : l.stations()) {
                if (s.y() >= 0) assertEquals("minecraft:barrier", blocks.get(s.x() + "," + s.y() + "," + s.z()), "a station under a piece: " + s);
            }
            for (FactoryLayout.Prop pr : l.props()) {
                assertTrue(Files.exists(Path.of("content/economy/models/" + pr.model() + ".bbmodel")), "a drawn model: " + pr.model());
                assertTrue(pr.x() > FactoryLayout.X0 && pr.x() < FactoryLayout.XB1 && pr.z() > 0 && pr.z() < FactoryLayout.ZB1, "in the lot: " + pr);
            }
            // the factory itself is the same: every station and piece of the first lot is still there
            for (FactoryLayout.Station s : first.stations()) assertTrue(l.stations().contains(s), "kept: " + s);
            assertTrue(l.props().containsAll(first.props()));
            // more 입고장 (the warehouse racks) and a second 출하 랙
            assertTrue(l.stations().stream().filter(s -> s.role() == FactoryLayout.Role.STOCK).count()
                    > 3 * first.stations().stream().filter(s -> s.role() == FactoryLayout.Role.STOCK).count());
            assertTrue(l.stations().stream().anyMatch(s -> s.role() == FactoryLayout.Role.RACK && s.z() > FactoryLayout.Z1));
            // the old fence is gone where the lot grew, both gates are open, the docks are open onto a clear apron
            for (int z = 1; z < FactoryLayout.Z1; z++) assertNull(blocks.get(FactoryLayout.X1 + ",0," + z), "old right fence " + z);
            for (int x = FactoryLayout.X0 + 1; x < FactoryLayout.X1; x++) {
                String at = blocks.get(x + ",0," + FactoryLayout.Z1);
                assertTrue(at == null || !at.contains("iron_bars"), "old back fence " + x);
            }
            for (int x = -5; x <= 4; x++) assertNull(blocks.get(x + ",0,0"), "gate " + x);
            for (int x = FactoryLayout.TG0; x <= FactoryLayout.TG1; x++) {
                assertNull(blocks.get(x + ",0,0"), "truck gate " + x);
                for (int z = 1; z <= 33; z++) assertNull(blocks.get(x + ",0," + z), "the road is clear " + x + "," + z);
            }
            for (int[] d : FactoryLayout.DOCKS) {
                for (int x = d[0]; x <= d[1]; x++) {
                    for (int y = 0; y <= 3; y++) assertNull(blocks.get(x + "," + y + "," + FactoryLayout.WZ0), "dock " + x + "," + y);
                    for (int z = 29; z < FactoryLayout.WZ0; z++) assertNull(blocks.get(x + ",0," + z), "apron " + x + "," + z);
                }
            }
            assertTrue(l.labels().stream().anyMatch(t -> t.text().contains("물류 창고")));
        }
    }

    @Test
    void anOldFactoryIsRefittedInPlace() {
        for (int stage = 1; stage <= 5; stage++) {
            for (boolean big : new boolean[]{false, true}) {
                FactoryLayout.Layout l = FactoryLayout.of(stage, big);
                Map<String, String> want = new HashMap<>();
                for (HallLayout.Block b : l.blocks()) want.put(b.x() + "," + b.y() + "," + b.z(), b.data());
                Set<String> places = new HashSet<>();
                for (HallLayout.Block b : FactoryLayout.refit(stage, big)) {
                    String k = b.x() + "," + b.y() + "," + b.z();
                    assertTrue(places.add(k), "once: " + k);
                    assertEquals(want.getOrDefault(k, "minecraft:air"), b.data(), "as the layout has it: " + k);
                }
                // every station and the whole of 1동 is in it; the yard in front is not
                for (FactoryLayout.Station st : l.stations()) {
                    if (st.z() >= FactoryLayout.BZ0 && st.z() <= FactoryLayout.BZ1 && st.x() >= FactoryLayout.BX0 && st.x() <= FactoryLayout.BX1)
                        assertTrue(places.contains(st.x() + "," + st.y() + "," + st.z()), "a station of 1동: " + st);
                }
                assertFalse(places.contains("0,0,5"), "the yard stays");
            }
        }
    }

    @Test
    void theLineRunsAcrossTheHallWithRoomForTheForklift() {
        FactoryLayout.Layout l = FactoryLayout.of(1);
        Map<String, String> blocks = new HashMap<>();
        for (HallLayout.Block b : l.blocks()) blocks.put(b.x() + "," + b.y() + "," + b.z(), b.data());
        // the stations go from the right (①) to the left (④), five blocks apart, the 입고장 behind ①
        assertTrue(FactoryLayout.INPUT_X - FactoryLayout.PALLET_X >= 15, "a long line");
        assertTrue(FactoryLayout.INPUT_X > FactoryLayout.PROCESS_X && FactoryLayout.PROCESS_X > FactoryLayout.PACK_X && FactoryLayout.PACK_X > FactoryLayout.PALLET_X);
        assertEquals(FactoryLayout.LINE_Z + 0.5, l.pallet().z());
        // from ④ to the shutter the hall is open (the forklift drives it), and the way to the 출하장 is long
        HallLayout.Point pal = l.pallet();
        for (int z = FactoryLayout.BZ0 + 1; z < FactoryLayout.LINE_Z - 1; z++) {
            for (int x = FactoryLayout.PALLET_X - 1; x <= FactoryLayout.PALLET_X + 1; x++) assertNull(blocks.get(x + ",0," + z), "lane " + x + "," + z);
        }
        for (int x = FactoryLayout.PALLET_X; x <= FactoryLayout.SHUTTER_X0; x++) {
            for (int z = FactoryLayout.BZ0 + 1; z <= FactoryLayout.BZ0 + 3; z++) assertNull(blocks.get(x + ",0," + z), "to the shutter " + x + "," + z);
        }
        HallLayout.Box ship = l.ship();
        double haul = Math.abs(pal.z() - FactoryLayout.BZ0) + Math.abs(pal.x() - (ship.minX() + ship.maxX()) / 2.0) + (FactoryLayout.BZ0 - ship.maxZ());
        assertTrue(haul >= 15, "a real haul: " + haul);
        // the office is a glass room at the front right, its desk a station
        assertTrue(l.station(FactoryLayout.Role.DESK).z() < FactoryLayout.OFFICE_WALL);
        // the company's name is big over the shutter
        FactoryLayout.Layout named = FactoryLayout.of(1, "금빛농산", "#3d7be0");
        assertTrue(named.labels().stream().anyMatch(t -> t.text().contains("금빛농산") && t.scale() >= 4));
    }

    /** The layout as JSON for tools/assetgen/factory_preview.py (written under build/). */
    @Test
    void writesThePreviewJson() throws IOException {
        for (int stage = 1; stage <= 5; stage++) previewJson(stage, false);
        for (int stage = FactoryLayout.BIG_STAGE; stage <= 5; stage++) previewJson(stage, true);
    }

    private void previewJson(int stage, boolean big) throws IOException {
        FactoryLayout.Layout l = FactoryLayout.of(stage, "금빛농산", "#3d7be0", big);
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
        // the 4단계 yard: the silos' intake is a 입고장, the crane's stand a 출하 랙
        FactoryLayout.Layout l = FactoryLayout.of(4);
        assertTrue(l.stations().contains(new FactoryLayout.Station(FactoryLayout.Role.STOCK, FactoryLayout.SILO_IN_X, 0, FactoryLayout.SILO_IN_Z)));
        assertTrue(l.stations().contains(new FactoryLayout.Station(FactoryLayout.Role.RACK, FactoryLayout.CRANE_X, 0, FactoryLayout.CRANE_Z)));
        assertFalse(FactoryLayout.of(3).stations().contains(new FactoryLayout.Station(FactoryLayout.Role.STOCK, FactoryLayout.SILO_IN_X, 0, FactoryLayout.SILO_IN_Z)));
    }

    @Test
    void anOldBigImportCrateBecomesFiveOfTheNewOnes() {
        FactoryWork w = new FactoryWork();
        w.stockIn(FactoryWork.OLD_IMPORT, 2);
        w.stockIn(FactoryWork.IMPORT, 1);
        assertEquals(Map.of(FactoryWork.IMPORT, 11), w.stock);
        FactoryWork back = FactoryWork.decode("s=" + FactoryWork.OLD_IMPORT + "*3");
        assertEquals(15, back.stock.get(FactoryWork.IMPORT), "stored before 3.167.0");
        assertEquals(20_000, yaml("factory.yml").getLong("import.value"));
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
    void fromTheThirdStageStaffRunItAwayAndBuyImports() {
        FactorySpec s = spec();
        assertEquals(5, s.maxStage());
        assertEquals(0, s.stage(2).awayHours(), "2단계: only while the owner is on");
        assertEquals(0, s.stage(2).importCap());
        assertEquals(12, s.stage(3).awayHours());
        assertEquals(24, s.stage(4).awayHours());
        for (int i = 3; i <= 5; i++) {
            assertTrue(s.stage(i).auto() && s.stage(i).importCap() > s.stage(i - 1).importCap(), i + "단계 imports more");
            assertTrue(s.stage(i).autoHit() >= s.stage(i - 1).autoHit());
        }
        YamlConfiguration f = yaml("factory.yml");
        List<Integer> prices = f.getIntegerList("equipment.prices");
        assertEquals(10, prices.size());
        for (int i = 1; i < prices.size(); i++) assertTrue(prices.get(i) > prices.get(i - 1));
        assertEquals(List.of(9, 21), f.getIntegerList("freight.times"));
        assertEquals("economy:chairman", f.getString("chairman-title"));
        assertTrue(yaml("titles/titles.yml").contains("chairman"));
        assertTrue(f.getDouble("import.share") < 1, "수입 원자재 never fills a whole pallet");
        assertTrue(Files.exists(PACK.resolve("textures/import_goods.png")));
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
        base.put("economy:tin_can", 90.0);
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
        // 회사 부품: the 제철소 makes them, the 통조림 캔 goes into the 수산 공장's 중급
        Parts parts = Parts.parse(yaml("factory.yml").getConfigurationSection("parts"), new ArrayList<>());
        assertEquals("blacksmith", parts.find("tin_can").maker());
        assertEquals("blacksmith", parts.find("차량 부품").maker());
        assertTrue(s.kinds().get("fisher").mid().inputs().containsKey("economy:tin_can"));
        assertEquals("economy:vehicle_parts", yaml("factory.yml").getString("truck.part"));
        for (Parts.Part p : parts.all().values()) {
            assertTrue(Files.exists(PACK.resolve("textures/" + p.id().substring(8) + ".png")), p.id());
            for (String in : p.inputs().keySet()) assertTrue(in.startsWith("economy:"), in);
        }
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
}
