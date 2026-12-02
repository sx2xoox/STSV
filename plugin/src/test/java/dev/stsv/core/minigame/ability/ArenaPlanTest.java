package dev.stsv.core.minigame.ability;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The arena's plot is its own, it is the size asked for, everyone can stand where they start, every block is a block. */
class ArenaPlanTest {

    /** What else the minigame world holds (absolute, generous). */
    static List<ArenaPlan.Area> others() {
        List<ArenaPlan.Area> out = new java.util.ArrayList<>();
        // 장기알까기: from x -8188 every 48 blocks along x (up to 8 tables), z -8189
        out.add(new ArenaPlan.Area(-8188 - 40, -8188 + 8 * 48 + 40, -8189 - 40, -8189 + 40));
        // 서킷: a track a slot, centred on x = slot * 1024, z = 0 (16 slots, half a slot either way)
        for (int slot = 0; slot < 16; slot++) out.add(new ArenaPlan.Area(slot * 1024 - 512, slot * 1024 + 512, -700, 700));
        // 볼링: the hall at x -8160, z -4096 (up to 8 lanes east, the lanes running north)
        out.add(new ArenaPlan.Area(-8160 - 40, -8160 + 8 * 9 + 40, -4096 - 70, -4096 + 50));
        // the old 점프맵 plots near z 8192 (being taken down; kept clear anyway)
        out.add(new ArenaPlan.Area(-16384, 16384, 8192 - 1024, 8192 + 1024));
        return out;
    }

    @Test
    void thePlotsAreFreeOfEverythingElse() {
        for (ArenaPlan.Area mine : ArenaPlan.plots())
            for (ArenaPlan.Area other : others()) assertFalse(mine.overlaps(other), mine + " overlaps " + other);
        List<ArenaPlan.Area> plots = ArenaPlan.plots();
        for (int i = 0; i < plots.size(); i++) for (int j = i + 1; j < plots.size(); j++) assertFalse(plots.get(i).overlaps(plots.get(j)));
        assertTrue(new ArenaPlan.Area(0, 10, 0, 10).overlaps(new ArenaPlan.Area(10, 20, 5, 6)), "the overlap test itself");
    }

    @Test
    void wideEnoughAndWalled() {
        assertTrue(ArenaPlan.PLAY_R >= 55, "the owner wanted it wider than 40");
        List<ArenaPlan.Block> blocks = ArenaPlan.arena();
        assertTrue(blocks.size() > 30_000);
        Pattern ok = Pattern.compile("minecraft:[a-z_]+(\\[[a-z_]+=[a-z0-9_]+(,[a-z_]+=[a-z0-9_]+)*])?");
        Set<String> kinds = new HashSet<>();
        for (ArenaPlan.Block b : blocks) {
            assertTrue(ok.matcher(b.data()).matches(), b.data());
            kinds.add(b.data().replaceAll("\\[.*", ""));
        }
        for (String need : List.of("minecraft:water", "minecraft:bamboo", "minecraft:cherry_leaves", "minecraft:deepslate_tile_stairs",
                "minecraft:stripped_mangrove_log", "minecraft:barrier", "minecraft:lantern", "minecraft:decorated_pot"))
            assertTrue(kinds.contains(need), "the arena has " + need);
        // the barrier rings the play area all the way round at head height
        int barrier = 0;
        for (ArenaPlan.Block b : blocks) if (b.data().equals("minecraft:barrier") && b.y() == 3) barrier++;
        assertTrue(barrier > 2 * Math.PI * ArenaPlan.BARRIER_R * 0.9, "barrier ring " + barrier);
        for (ArenaPlan.Block b : blocks) assertTrue(Math.hypot(b.x(), b.z()) <= ArenaPlan.ISLAND_R + 1.5, "inside the plot: " + b);
    }

    @Test
    void everySpawnStandsFreeOnTheGround() {
        List<ArenaPlan.Block> blocks = ArenaPlan.arena();
        Set<Long> solid = new HashSet<>();
        for (ArenaPlan.Block b : blocks) if (!b.data().contains("short_grass") && !b.data().contains("fern") && !b.data().contains("petals"))
            solid.add(key(b.x(), b.y(), b.z()));
        Map<Long, Integer> surface = ArenaPlan.surfaceOf(false);
        List<ArenaPlan.Spot> spawns = ArenaPlan.spawns(surface);
        assertEquals(8, spawns.size());
        for (ArenaPlan.Spot s : spawns) {
            int x = (int) Math.floor(s.x()), y = (int) s.y(), z = (int) Math.floor(s.z());
            assertTrue(solid.contains(key(x, y - 1, z)), "ground under " + s);
            assertFalse(solid.contains(key(x, y, z)) || solid.contains(key(x, y + 1, z)), "room at " + s);
            assertTrue(Math.hypot(s.x(), s.z()) < ArenaPlan.PLAY_R - 5);
            for (ArenaPlan.Spot o : spawns) if (o != s) assertTrue(Math.hypot(o.x() - s.x(), o.z() - s.z()) > 20, "spawns far apart");
        }
        List<ArenaPlan.Block> yard = ArenaPlan.yard();
        Set<Long> ys = new HashSet<>();
        for (ArenaPlan.Block b : yard) ys.add(key(b.x(), b.y(), b.z()));
        ArenaPlan.Spot st = ArenaPlan.yardStart();
        assertTrue(ys.contains(key((int) Math.floor(st.x()), 0, (int) Math.floor(st.z()))));
        for (ArenaPlan.Spot d : ArenaPlan.dummySpots()) assertFalse(ys.contains(key((int) Math.floor(d.x()), 1, (int) Math.floor(d.z()))), "dummy room " + d);
    }

    private static long key(int x, int y, int z) {
        return ((long) (x + 512) << 32) | ((long) (y + 512) << 16) | (z + 512);
    }
}
