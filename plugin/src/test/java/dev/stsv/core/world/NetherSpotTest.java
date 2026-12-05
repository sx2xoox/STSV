package dev.stsv.core.world;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** /네더: the first open ground under the roof, never a sealed pocket, lava or bedrock. */
class NetherSpotTest {

    /** A column: netherrack everywhere except the given heights. */
    private static int scan(Map<Integer, Material> col) {
        return SafeSpot.netherFloor(y -> col.getOrDefault(y, Material.NETHERRACK),
                y -> SOLID.contains(col.getOrDefault(y, Material.NETHERRACK)), SafeSpot.NETHER_TOP, 0, 256);
    }

    private static final java.util.Set<Material> SOLID = java.util.Set.of(Material.NETHERRACK, Material.MAGMA_BLOCK, Material.BEDROCK);

    private static Map<Integer, Material> air(int from, int to) {
        Map<Integer, Material> m = new HashMap<>();
        for (int y = from; y <= to; y++) m.put(y, Material.AIR);
        return m;
    }

    @Test
    void groundUnderAnOpenCave() {
        assertEquals(40, scan(air(41, 80)));
    }

    @Test
    void aTwoHighPocketIsNotOpenEnough() {
        Map<Integer, Material> col = air(91, 92);   // sealed two-block pocket: skipped
        col.putAll(air(41, 80));
        assertEquals(40, scan(col));
    }

    @Test
    void neverLavaOrBedrock() {
        Map<Integer, Material> col = air(32, 80);
        col.put(31, Material.LAVA);   // a lava sea: lava is not solid, the scan goes on down
        col.put(30, Material.LAVA);
        assertEquals(Integer.MIN_VALUE, SafeSpot.netherFloor(y -> y <= 31 && y >= 30 ? Material.LAVA : col.getOrDefault(y, Material.BEDROCK),
                y -> !(y <= 31 && y >= 30) && !col.containsKey(y), SafeSpot.NETHER_TOP, 0, 256));
        Map<Integer, Material> magma = air(41, 80);
        magma.put(40, Material.MAGMA_BLOCK);
        org.junit.jupiter.api.Assertions.assertNotEquals(40, scan(magma), "magma is not ground");
    }

    @Test
    void nothingOpen() {
        assertEquals(Integer.MIN_VALUE, scan(new HashMap<>()));
    }
}
