package dev.stsv.core.vehicle;

import dev.stsv.core.data.Db;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 굴착 차량 as shipped (content/stsv/items/vehicles_drill.yml, vehicle_tools.yml drill_rig): the vehicle, its two drills
 * and three 부품; what is kept of them ({@link VehiclePartStore}) and how a vehicle's row moves between worlds.
 */
class DrillContentTest {

    private static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("stsv");

    @Test
    void theRigIsAFifthGenerationWorkingMachine() {
        VehicleSpec s = DrillRampTest.rig();
        assertEquals(5, s.generation());
        assertTrue(s.work(), "never sent on a run with a 직원");
        assertTrue(s.extras().worldTravel(), "goes along between the build and the wild world");
        assertTrue(s.extras().allTerrain());
        assertEquals(4, s.speed());
        assertEquals(1, s.seats().size());
        assertNull(s.train());
        assertEquals(54, s.cargo().slots());
        assertEquals(200, s.cargo().payload());
        assertEquals("minerals", s.cargo().accepts());
        assertTrue(s.wheels().isEmpty(), "its tracks are part of the body");
        // every other vehicle's bed takes anything, and none of them is a working machine
        for (String f : List.of("vehicles.yml", "vehicles_farm.yml", "vehicles_road.yml")) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(PACK.resolve("items/" + f).toFile());
            for (String id : y.getKeys(false)) {
                if (!y.isConfigurationSection(id + ".vehicle")) continue;
                VehicleSpec v = VehicleSpec.parse(y.getConfigurationSection(id + ".vehicle"), "stsv", m -> true);
                assertFalse(v.work(), id);
                assertFalse(v.extras().worldTravel(), id);
                if (v.cargo() != null) assertNull(v.cargo().accepts(), id);
            }
        }
    }

    @Test
    void itsItemsAndModelsAreThere() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(PACK.resolve("items/vehicles_drill.yml").toFile());
        assertEquals(List.of("drill_rig", "drill_part_filter", "drill_part_press", "drill_part_furnace"), List.copyOf(y.getKeys(false)));
        assertEquals("drill_rig", y.getString("drill_rig.model"));
        for (String m : List.of("drill_rig", "drill_rig_cone")) assertTrue(Files.exists(PACK.resolve("models/" + m + ".bbmodel")), "models/" + m + ".bbmodel");
        for (String t : List.of("drill_rig_icon", "drill_part_filter_icon", "drill_part_press_icon", "drill_part_furnace_icon")) {
            assertTrue(Files.exists(PACK.resolve("textures/" + t + ".png")), "textures/" + t + ".png");
        }
        assertEquals("drill_rig_icon", y.getString("drill_rig.icon"));
        for (String p : List.of("filter", "press", "furnace")) assertEquals("drill_part_" + p + "_icon", y.getString("drill_part_" + p + ".texture"));
        for (String id : y.getKeys(false)) {
            for (String line : y.getStringList(id + ".lore")) assertFalse(line.contains("기사"), id + ": 직원");
        }
    }

    @Test
    void itComesWithItsTunnelDrillAndTakesThreeParts() {
        VehicleToolSpec t = DrillRampTest.tools();
        assertEquals(List.of(), t.problems(DrillRampTest.rig()));
        assertTrue(t.drills());
        assertEquals(List.of("tunnel", "vein"), t.tools().stream().map(VehicleToolSpec.Tool::id).toList());
        // new (nothing saved): the tunnel drill; Ctrl: the vein follower, then the drill off, then round again
        assertEquals(1, t.mode(null));
        assertEquals(2, ToolRules.next(1, t.modes()));
        assertEquals(0, ToolRules.next(2, t.modes()));
        assertEquals(1, ToolRules.next(0, t.modes()));
        assertNull(t.saved(1), "as it comes: no row");
        assertEquals("vein", t.saved(2));
        assertEquals(VehicleToolSpec.BASE, t.saved(0));
        assertEquals(0, t.mode(VehicleToolSpec.BASE), "switched off stays off");
        assertEquals(2, t.mode("vein"));
        assertEquals(1, t.mode("gone"));
        VehicleToolSpec.Drill tunnel = t.tool(1).drill(), vein = t.tool(2).drill();
        assertFalse(tunnel.vein());
        assertEquals(12, tunnel.layerTicks());
        assertEquals(3, tunnel.width());
        assertEquals(3, tunnel.height());
        assertTrue(vein.vein());
        assertEquals(0.6, vein.pace() / tunnel.pace(), 1e-9, "the vein follower at 60 % of the tunnel drill's pace");
        assertEquals(64, vein.veinCap());
        assertEquals(6, vein.veinRange());
        // the cone: on the vehicle's axis, turning about it, only while the drill works
        for (VehicleToolSpec.Tool tool : t.tools()) {
            assertNull(tool.model());
            VehicleToolSpec.Part cone = tool.parts().getFirst();
            assertEquals("model/drill_rig_cone", cone.model().getKey());
            assertEquals('z', cone.axis());
            assertEquals(VehicleToolSpec.Spin.WORK, cone.spin());
            assertEquals(new VehicleSpec.Vec(0, 1.125, 3.0625), cone.at());
            assertEquals(1f, cone.scale());
            assertEquals(3.9, tool.drill().reach());
        }
        assertEquals(List.of(VehicleToolSpec.ModuleKind.FILTER, VehicleToolSpec.ModuleKind.PRESS, VehicleToolSpec.ModuleKind.FURNACE),
                t.modules().stream().map(VehicleToolSpec.Module::kind).toList());
        assertEquals(9, t.module("filter").slots());
        assertEquals(40, t.module("furnace").ticks(), "one item every two seconds");
        assertEquals("stsv:drill_part_press", t.module("press").item().toString());
        // a drill switches while crawling too; the farm tools only standing still
        assertEquals(ToolRules.Switch.OK, ToolRules.maySwitch(1.6, false, true));
        assertEquals(ToolRules.Switch.MOVING, ToolRules.maySwitch(3.5, false, true));
        assertEquals(ToolRules.Switch.MOVING, ToolRules.maySwitch(1.6, false, false));
        assertEquals(ToolRules.Switch.BED_OPEN, ToolRules.maySwitch(0, true, true));
    }

    @Test
    void aDrillNeedsAHoldAndPartsNeedADrill() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("tools", List.of(Map.of("id", "x", "kind", "drill")));
        VehicleToolSpec t = VehicleToolSpec.parse(y, "stsv", m -> true);
        assertEquals(VehicleToolSpec.Kind.DRILL, t.tool(1).kind());
        assertEquals(0, t.start());
        assertFalse(t.problems(VehiclePhysicsTest.car()).isEmpty(), "no hold");
        y.set("start", "nope");
        assertThrows(IllegalArgumentException.class, () -> VehicleToolSpec.parse(y, "stsv", m -> true));
        y.set("start", null);
        y.set("tools", List.of(Map.of("id", "x", "kind", "drill", "drill", Map.of("face", List.of(4, 3)))));
        assertThrows(IllegalArgumentException.class, () -> VehicleToolSpec.parse(y, "stsv", m -> true), "an even face has no middle");
        YamlConfiguration farm = new YamlConfiguration();
        farm.set("tools", List.of(Map.of("id", "x", "kind", "till", "model", "stsv:a", "work", Map.of("at", List.of(0, 0, 0), "width", 1))));
        farm.set("modules", List.of(Map.of("id", "filter", "item", "drill_part_filter", "kind", "filter")));
        assertThrows(IllegalArgumentException.class, () -> VehicleToolSpec.parse(farm, "stsv", m -> true));
    }

    @Test
    void installedPartsAndTheStationAreKept(@TempDir Path dir) throws Exception {
        Db db = dev.stsv.core.data.DatabaseModule.sqlite(dir.resolve("t.db"), java.util.logging.Logger.getLogger("test"));
        try {
            VehiclePartStore s = new VehiclePartStore(db);
            s.init();
            assertEquals(Map.of(), s.all());
            VehiclePartStore.Part filter = new VehiclePartStore.Part("filter", 1, true, "");
            s.save(7, filter, 1).join();
            s.save(7, new VehiclePartStore.Part("press", 1, false, ""), 1).join();
            s.save(8, new VehiclePartStore.Part("furnace", 1, true, ""), 1).join();
            s.save(7, filter.withSettings("minecraft:cobblestone,minecraft:dirt").withActive(false), 2).join();
            Map<Long, Map<String, VehiclePartStore.Part>> all = s.all();
            assertEquals(2, all.get(7L).size());
            assertEquals(new VehiclePartStore.Part("filter", 1, false, "minecraft:cobblestone,minecraft:dirt"), all.get(7L).get("filter"));
            assertFalse(all.get(7L).get("press").active());
            assertEquals(1, all.get(8L).get("furnace").level(), "a level is kept for later upgrades");
            s.delete(7, "filter").join();
            assertEquals(java.util.Set.of("press"), s.all().get(7L).keySet());
            // the 광산 화물역
            assertNull(s.station("mine"));
            UUID w = UUID.randomUUID();
            s.station("mine", new VehicleStore.Pos(w, "world", 10.5, 64, -3.5, 90f)).join();
            assertEquals(new VehicleStore.Pos(w, "world", 10.5, 64, -3.5, 90f), s.station("mine"));
            s.station("mine", new VehicleStore.Pos(w, "world", 0.5, 70, 0.5, 0f)).join();
            assertEquals(70, s.station("mine").y());
            s.station("mine", null).join();
            assertNull(s.station("mine"));
        } finally {
            db.close();
        }
    }

    /** Between the worlds: the vehicle's one row moves (its hold with it); it is never in two worlds, and never an item meanwhile. */
    @Test
    void aVehiclesRowMovesToTheOtherWorldWithItsHold(@TempDir Path dir) throws Exception {
        Db db = dev.stsv.core.data.DatabaseModule.sqlite(dir.resolve("t.db"), java.util.logging.Logger.getLogger("test"));
        try {
            VehicleStore s = new VehicleStore(db);
            s.init();
            UUID owner = UUID.randomUUID(), wild = UUID.randomUUID(), build = UUID.randomUUID();
            long id = s.create("stsv:drill_rig", owner, "miner", new VehicleStore.Pos(wild, "wild", 100.5, 12, -40.5, 0f), 1L, 1).join().id();
            s.cargo(id, new byte[]{1, 2, 3}, 2).join();
            s.move(id, new VehicleStore.Pos(build, "world", 8.5, 64, 8.5, 180f), 3).join();
            List<VehicleStore.Row> rows = s.placed().stream().filter(r -> r.id() == id).toList();
            assertEquals(1, rows.size(), "one row, one place");
            VehicleStore.Row r = rows.getFirst();
            assertEquals(build, r.pos().world());
            assertEquals("world", r.pos().worldName());
            assertEquals(8.5, r.pos().x());
            assertEquals(180f, r.pos().yaw());
            assertEquals(VehicleStore.State.WORLD, r.state());
            assertNotNull(r.cargo());
            assertEquals(3, r.cargo().length, "its hold went with it");
            // a reset of the wild world no longer finds it there
            assertFalse(wild.equals(r.pos().world()) || "wild".equals(r.pos().worldName()));
        } finally {
            db.close();
        }
    }
}
