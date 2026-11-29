package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ctx;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Small shared helpers of roster A (frost thunder smith archer venom bomber): where on the ground the owner aims, a
 * stretched block between two points (a beam, a bolt's segment, an arrow's shaft), chunks of the floor thrown up by
 * an impact. Everything goes through the owner's ctx, so it is cleaned up with them.
 */
final class ToolsA {

    private ToolsA() {}

    /** The floor under the point the owner looks at (at most range away; short of a wall). */
    static Location ground(Ctx ctx, double range) {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection();
        RayTraceResult r = ctx.world().rayTraceBlocks(eye, dir, range, FluidCollisionMode.NEVER, true);
        Location at = r != null ? r.getHitPosition().toLocation(ctx.world()).subtract(dir.clone().multiply(0.3))
                : eye.clone().add(dir.clone().multiply(range));
        return floor(ctx, at);
    }

    /** The first floor at or under at (searched down 16 blocks), at the height a player would stand there. */
    static Location floor(Ctx ctx, Location at) {
        Block b = at.getBlock();
        for (int i = 0; i < 16 && b.isPassable() && b.getY() > ctx.world().getMinHeight(); i++) b = b.getRelative(0, -1, 0);
        Location f = new Location(ctx.world(), at.getX(), b.isPassable() ? at.getY() : b.getY() + 1, at.getZ());
        Location s = ctx.standAt(f);
        return s != null && Math.abs(s.getY() - f.getY()) <= 1 ? s : f;
    }

    /** The rotation that turns +z towards d. */
    static Quaternionf toward(Vector d) {
        Vector u = d.lengthSquared() < 1e-9 ? new Vector(0, 0, 1) : d.clone().normalize();
        return new Quaternionf().rotationTo(0, 0, 1, (float) u.getX(), (float) u.getY(), (float) u.getZ());
    }

    /** A block stretched from a to b, thick blocks across, gone after life ticks. */
    static BlockDisplay beam(Ctx ctx, Location a, Location b, BlockData data, float thick, int life) {
        Vector d = b.toVector().subtract(a.toVector());
        BlockDisplay x = ctx.track(ctx.block(a, data, 1, true), life);
        x.setTransformation(stretched(d, thick, (float) d.length()));
        return x;
    }

    /** A transformation for a block display at the start of d: thick across, len along d, centred on the line. */
    static Transformation stretched(Vector d, float thick, float len) {
        Quaternionf q = toward(d);
        Vector3f shift = q.transform(new Vector3f(-thick / 2, -thick / 2, 0));
        return new Transformation(shift, q, new Vector3f(thick, thick, len), new Quaternionf());
    }

    /** What the floor at at is made of (stone when it is air). */
    static BlockData floorData(Location at) {
        Block b = at.clone().add(0, -0.5, 0).getBlock();
        if (b.isPassable()) b = b.getRelative(0, -1, 0);
        return b.getType().isSolid() ? b.getBlockData() : Material.COBBLESTONE.createBlockData();
    }

    /** n chunks of the floor (or of data) thrown up from at on arcs, tumbling, gone when they land. */
    static void debris(Ctx ctx, Location at, BlockData data, int n, double power) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int k = 0; k < n; k++) {
            float size = (float) rnd.nextDouble(0.18, 0.38);
            BlockDisplay chunk = ctx.track(ctx.block(at.clone().add(0, 0.3, 0), data, size, false), 22);
            Vector v = new Vector(rnd.nextDouble(-1, 1), 0, rnd.nextDouble(-1, 1)).normalize().multiply(power * rnd.nextDouble(0.15, 0.3))
                    .setY(power * rnd.nextDouble(0.35, 0.6));
            Location p = at.clone().add(0, 0.3, 0);
            float turn = (float) rnd.nextDouble(-40, 40);
            ctx.repeat(20, 1, (task, i) -> {
                if (!chunk.isValid()) {
                    task.cancel();
                    return;
                }
                v.setY(v.getY() - 0.08);
                p.add(v);
                if (!p.getBlock().isPassable() && v.getY() < 0) {
                    task.cancel();
                    chunk.remove();
                    return;
                }
                p.setYaw(p.getYaw() + turn);
                p.setPitch(Math.clamp(p.getPitch() + turn * 0.5f, -90f, 90f));
                chunk.teleport(p);
            });
        }
    }
}
