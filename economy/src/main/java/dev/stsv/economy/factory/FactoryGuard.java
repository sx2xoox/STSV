package dev.stsv.economy.factory;

import dev.stsv.economy.hwatu.hall.HallLayout;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 공장 건물 보호 (README "회사 · 공장"): the blocks a factory's layout puts down (walls, roof, floor, road, props' barriers …)
 * cannot be broken by anyone but an admin, nor blown up, pushed by pistons, burnt, decayed or taken by mobs; the boss
 * included (EM: players cut forklift shortcuts through the walls). Holes made before this are filled again once a server
 * start, the first time someone is near the factory with its lot loaded: only where the block is now air or liquid, so
 * nothing a player put there is lost.
 */
final class FactoryGuard {

    /** stage → (lot-local block key → block data) of every non-air block of that stage's layout */
    private static final Map<Integer, Map<Long, String>> SHAPES = new HashMap<>();

    private final FactoryModule m;
    /** companies already looked over for holes since the server started */
    private final Set<UUID> repaired = new HashSet<>();

    FactoryGuard(FactoryModule m) {
        this.m = m;
    }

    static long key(int x, int y, int z) {
        return ((long) (x + 1024) << 22) | ((long) (y + 1024) << 11) | (z + 1024);
    }

    private static int[] unkey(long k) {
        return new int[]{(int) (k >> 22) - 1024, (int) ((k >> 11) & 2047) - 1024, (int) (k & 2047) - 1024};
    }

    /** Is this block data nothing at all (the layout clearing a place)? */
    static boolean air(String data) {
        String d = data.startsWith("minecraft:") ? data.substring(10) : data;
        return d.equals("air") || d.equals("cave_air") || d.equals("void_air");
    }

    /** The blocks a stage's factory stands of, by lot-local position. */
    static synchronized Map<Long, String> shape(int stage) {
        return SHAPES.computeIfAbsent(stage, s -> {
            Map<Long, String> out = new HashMap<>();
            for (HallLayout.Block b : FactoryLayout.of(s).blocks()) {
                if (air(b.data())) out.remove(key(b.x(), b.y(), b.z()));
                else out.put(key(b.x(), b.y(), b.z()), b.data());
            }
            return Collections.unmodifiableMap(out);
        });
    }

    /** A world block in a site's own space (right, up, forward): the inverse of Site.block. */
    static int[] local(HallLayout.Site s, int wx, int wy, int wz) {
        int[] f = switch (Math.floorMod(s.facing(), 4)) {
            case 0 -> new int[]{0, 1};
            case 1 -> new int[]{-1, 0};
            case 2 -> new int[]{0, -1};
            default -> new int[]{1, 0};
        };
        int dx = wx - s.x(), dz = wz - s.z();
        return new int[]{-f[1] * dx + f[0] * dz, wy - s.y(), f[0] * dx + f[1] * dz};
    }

    /** The factory whose building this block is part of, or null. */
    Company owner(Block b) {
        String world = b.getWorld().getName();
        for (Company c : m.companies()) {
            if (c.site == null || !world.equals(c.site.world()) || !m.standing(c) || m.isBuilding(c)) continue;
            int[] q = local(c.site, b.getX(), b.getY(), b.getZ());
            if (!FactoryLayout.BOUNDS.contains(q[0], q[1], q[2])) continue;
            if (shape(c.stage).containsKey(key(q[0], q[1], q[2]))) return c;
        }
        return null;
    }

    boolean guarded(Block b) {
        return owner(b) != null;
    }

    /** Once a second: one factory with someone near has its holes filled (once a server start). */
    void second(Iterable<Company> companies) {
        for (Company c : companies) {
            if (repaired.contains(c.owner) || c.site == null || !m.standing(c) || m.isBuilding(c)) continue;
            World w = Bukkit.getWorld(c.site.world());
            if (w == null || !m.yardNear(c, w) || !lotLoaded(c, w)) continue;
            repaired.add(c.owner);
            int fixed = 0;
            for (Map.Entry<Long, String> e : shape(c.stage).entrySet()) {
                int[] q = unkey(e.getKey());
                int[] at = c.site.block(q[0], q[1], q[2]);
                Block b = w.getBlockAt(at[0], at[1], at[2]);
                if (!b.getType().isAir() && !b.isLiquid()) continue;
                try {
                    b.setBlockData(Bukkit.createBlockData(c.site.state(e.getValue())), false);
                    fixed++;
                } catch (IllegalArgumentException ignored) {
                    // a block this server does not know: left as it is
                }
            }
            if (fixed > 0) m.eco().getLogger().info("[회사] " + c.name + " 공장 구멍 " + fixed + "칸 메움");
            return;   // one a second
        }
    }

    private static boolean lotLoaded(Company c, World w) {
        HallLayout.Box b = FactoryLayout.BOUNDS;
        for (int x = b.minX(); x <= b.maxX() + 15; x += 16) {
            for (int z = b.minZ(); z <= b.maxZ() + 15; z += 16) {
                int[] at = c.site.block(Math.min(x, b.maxX()), 0, Math.min(z, b.maxZ()));
                if (!w.isChunkLoaded(at[0] >> 4, at[2] >> 4)) return false;
            }
        }
        return true;
    }
}
