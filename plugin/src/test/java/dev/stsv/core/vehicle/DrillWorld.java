package dev.stsv.core.vehicle;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A block world for the drill's tests: solid rock everywhere but where something else was put. Both what the drill and what the physics see. */
final class DrillWorld implements DrillRules.Cells, VehiclePhysics.Terrain {

    final Map<Long, DrillRules.Cell> cells = new HashMap<>();
    /** what everything not set is */
    DrillRules.Cell rest = DrillRules.Cell.SOLID;
    int mined;

    DrillWorld set(int x, int y, int z, DrillRules.Cell c) {
        cells.put(DrillRules.key(x, y, z), c);
        return this;
    }

    /** Air from (x0, y0, z0) to (x1, y1, z1), both included. */
    DrillWorld room(int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, DrillRules.Cell.AIR);
        return this;
    }

    void mine(int[] b) {
        if (at(b[0], b[1], b[2]) == DrillRules.Cell.SOLID) mined++;
        set(b[0], b[1], b[2], DrillRules.Cell.AIR);
    }

    @Override
    public DrillRules.Cell at(int x, int y, int z) {
        return cells.getOrDefault(DrillRules.key(x, y, z), rest);
    }

    @Override
    public boolean floor(int x, int y, int z) {
        DrillRules.Cell c = at(x, y, z);
        return c == DrillRules.Cell.SOLID || c == DrillRules.Cell.FIXED || c == DrillRules.Cell.UNLOADED;
    }

    @Override
    public void boxes(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, List<double[]> out) {
        for (int x = (int) Math.floor(minX); x <= (int) Math.floor(maxX); x++)
            for (int y = (int) Math.floor(minY); y <= (int) Math.floor(maxY); y++)
                for (int z = (int) Math.floor(minZ); z <= (int) Math.floor(maxZ); z++)
                    if (floor(x, y, z)) out.add(new double[]{x, y, z, x + 1, y + 1, z + 1});
    }

    @Override
    public VehiclePhysics.Medium medium(int x, int y, int z) {
        return switch (at(x, y, z)) {
            case WATER -> VehiclePhysics.Medium.WATER;
            case LAVA -> VehiclePhysics.Medium.LAVA;
            default -> VehiclePhysics.Medium.AIR;
        };
    }
}
