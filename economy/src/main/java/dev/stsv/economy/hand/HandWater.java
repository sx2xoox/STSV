package dev.stsv.economy.hand;

import dev.stsv.economy.fishing.FishSpec;
import dev.stsv.economy.land.Land;
import dev.stsv.economy.land.LandModule;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Where a fishing worker fishes: the nearest pond, river or sea to its 숙소 (open water at the surface, at least `min` blocks of
 * it joined, within `reach` blocks, on nobody else's land), and the bank beside it where its chair stands. Only loaded chunks are
 * looked at (it is looked for again while nothing is found).
 */
final class HandWater {

    private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    private HandWater() {
    }

    static HandStore.Water find(World w, int x0, int y0, int z0, int reach, int min, UUID owner, LandModule lands) {
        Set<Long> tried = new HashSet<>();
        for (int r = 2; r <= reach; r++) {
            HandStore.Water best = null;
            double bestD = Double.MAX_VALUE;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;   // the ring at r only
                    int x = x0 + dx, z = z0 + dz;
                    if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
                    Block top = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING);
                    if (top.getType() != Material.WATER || Math.abs(top.getY() - y0) > 12) continue;
                    if (!tried.add(key(top))) continue;
                    if (!free(top, owner, lands) || joined(top, min, tried) < min) continue;
                    HandStore.Water spot = bank(top, x0, z0, owner, lands);
                    if (spot == null) continue;
                    double d = dx * dx + dz * dz;
                    if (d < bestD) {
                        bestD = d;
                        best = spot;
                    }
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    private static long key(Block b) {
        return ((long) b.getX() & 0x3FFFFFF) << 38 | ((long) b.getZ() & 0x3FFFFFF) << 12 | (b.getY() & 0xFFF);
    }

    /** Nobody else's land: no land, or land the owner may use. */
    private static boolean free(Block b, UUID owner, LandModule lands) {
        Land land = lands.at(b.getLocation());
        return land == null || land.allows(owner);
    }

    /** Water blocks joined to this one at its level (counted up to `min`; each is marked tried). */
    private static int joined(Block start, int min, Set<Long> tried) {
        ArrayDeque<Block> todo = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        todo.add(start);
        seen.add(key(start));
        int n = 0;
        while (!todo.isEmpty() && n < min) {
            Block b = todo.poll();
            n++;
            for (BlockFace f : SIDES) {
                Block o = b.getRelative(f);
                if (!o.getWorld().isChunkLoaded(o.getX() >> 4, o.getZ() >> 4)) continue;
                if (o.getType() == Material.WATER && o.getRelative(BlockFace.UP).getType().isAir() && seen.add(key(o))) {
                    todo.add(o);
                    tried.add(key(o));
                }
            }
        }
        return n;
    }

    /**
     * The bank: a solid block beside the water (at its level or one up) with room above for a chair and a sitter, the nearest to
     * the 숙소; the chair faces the water.
     */
    private static HandStore.Water bank(Block water, int x0, int z0, UUID owner, LandModule lands) {
        Block best = null;
        BlockFace face = null;
        double bestD = Double.MAX_VALUE;
        for (BlockFace f : SIDES) {
            for (int up = 0; up <= 1; up++) {
                Block ground = water.getRelative(f).getRelative(0, up, 0);
                if (!ground.getType().isSolid() || ground.getType() == Material.WATER) continue;
                Block feet = ground.getRelative(BlockFace.UP), head = feet.getRelative(BlockFace.UP);
                if (!feet.isPassable() || feet.isLiquid() || !head.isPassable() || head.isLiquid()) continue;
                if (!free(ground, owner, lands)) continue;
                double dx = ground.getX() - x0, dz = ground.getZ() - z0;
                double d = dx * dx + dz * dz;
                if (d < bestD) {
                    bestD = d;
                    best = ground;
                    face = f.getOppositeFace();   // from the bank to the water
                }
                break;
            }
        }
        if (best == null) return null;
        Location seat = best.getLocation().add(0.5, 1, 0.5);
        seat.setDirection(new org.bukkit.util.Vector(face.getModX(), 0, face.getModZ()));
        String habitat = HandModule.habitatAt(water);
        return new HandStore.Water(water.getWorld().getName(), water.getX(), water.getY(), water.getZ(), habitat == null ? FishSpec.habitat(
                water.getBiome().getKey().asString(), false) : habitat, seat.getX(), seat.getY(), seat.getZ(), seat.getYaw());
    }
}
