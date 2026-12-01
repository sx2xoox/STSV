package dev.stsv.core.vehicle;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.util.BoundingBox;

import java.util.List;

/**
 * The real world for {@link VehiclePhysics}: blocks' collision shapes (leaves, fences, slabs, stairs as they are), lava,
 * water, slow blocks. Never loads a chunk: a block in an unloaded chunk is a wall, and so is the world's floor.
 */
final class WorldTerrain implements VehiclePhysics.Terrain {

    private final World world;
    /**
     * The blocks' collision boxes asked for so far (this terrain lives for one vehicle's tick: a train asks the same
     * blocks many times over while its units try their ways past something), by block.
     */
    private final java.util.Map<Long, double[][]> shapes = new java.util.HashMap<>();
    private static final double[][] NO_BOXES = new double[0][];

    WorldTerrain(World world) {
        this.world = world;
    }

    @Override
    public void boxes(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, List<double[]> out) {
        int x0 = (int) Math.floor(minX), x1 = (int) Math.floor(maxX), y0 = (int) Math.floor(minY), y1 = (int) Math.floor(maxY);
        int z0 = (int) Math.floor(minZ), z1 = (int) Math.floor(maxZ);
        int bottom = world.getMinHeight(), top = world.getMaxHeight();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                boolean loaded = world.isChunkLoaded(x >> 4, z >> 4);
                for (int y = y0; y <= y1; y++) {
                    if (!loaded || y < bottom) {
                        out.add(new double[]{x, y, z, x + 1, y + 1, z + 1});
                        continue;
                    }
                    if (y >= top) continue;
                    for (double[] b : shape(x, y, z)) out.add(b.clone());
                }
            }
        }
    }

    /** A loaded block's collision boxes in the world (cached for this tick). */
    private double[][] shape(int x, int y, int z) {
        long key = ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
        double[][] got = shapes.get(key);
        if (got != null) return got;
        Block b = world.getBlockAt(x, y, z);
        if (b.isPassable()) {
            got = NO_BOXES;
        } else {
            java.util.Collection<BoundingBox> bbs = b.getCollisionShape().getBoundingBoxes();
            got = new double[bbs.size()][];
            int i = 0;
            for (BoundingBox bb : bbs)
                got[i++] = new double[]{x + bb.getMinX(), y + bb.getMinY(), z + bb.getMinZ(), x + bb.getMaxX(), y + bb.getMaxY(), z + bb.getMaxZ()};
        }
        shapes.put(key, got);
        return got;
    }

    @Override
    public VehiclePhysics.Medium medium(int x, int y, int z) {
        if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) return VehiclePhysics.Medium.AIR;
        Block b = world.getBlockAt(x, y, z);
        Material m = b.getType();
        if (m == Material.LAVA) return VehiclePhysics.Medium.LAVA;
        if (m == Material.WATER || m == Material.BUBBLE_COLUMN || m == Material.KELP || m == Material.KELP_PLANT || m == Material.SEAGRASS
                || m == Material.TALL_SEAGRASS || (b.getBlockData() instanceof Waterlogged w && w.isWaterlogged())) {
            return VehiclePhysics.Medium.WATER;
        }
        if (m == Material.HONEY_BLOCK || m == Material.COBWEB || m == Material.POWDER_SNOW
                || m == Material.SWEET_BERRY_BUSH) return VehiclePhysics.Medium.SLOW;
        if (m == Material.SOUL_SAND) return VehiclePhysics.Medium.SINK;
        if (m == Material.SAND || m == Material.RED_SAND || m == Material.SUSPICIOUS_SAND || m == Material.GRAVEL
                || m == Material.SUSPICIOUS_GRAVEL || m == Material.SNOW || m == Material.SNOW_BLOCK || m == Material.MUD)
            return VehiclePhysics.Medium.ROUGH;   // sand, gravel, snow (layers too), mud: slower unless all-terrain
        return VehiclePhysics.Medium.AIR;
    }

    @Override
    public FunPhysics.Ground ground(int x, int y, int z) {
        if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) return FunPhysics.Ground.OTHER;
        return switch (world.getBlockAt(x, y, z).getType()) {
            case ICE, PACKED_ICE, BLUE_ICE, FROSTED_ICE -> FunPhysics.Ground.ICE;
            case SNOW, SNOW_BLOCK, POWDER_SNOW -> FunPhysics.Ground.SNOW;
            default -> FunPhysics.Ground.OTHER;
        };
    }
}
