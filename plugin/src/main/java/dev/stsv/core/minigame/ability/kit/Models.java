package dev.stsv.core.minigame.ability.kit;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Big effect models of the pack (tools/assetgen/models/ability_weapons_*.py: ability_fx_*) shown by item displays, and
 * where they land. Convention of those models: an item display with display context FIXED and the model's own "fixed"
 * view left identity shows the model's pivot (model point 8, 8, 8) at the display's position; the renderer turns models
 * 180 degrees about y, so in transformation space a model's north (-z, its front) is +z and its +y stays up. The
 * display's yaw (from its location) then turns +z to where it faces.
 *
 * <pre>
 * ItemDisplay d = Models.show(ctx, at, "ability_fx_meteor", Material.MAGMA_BLOCK, 0.01f);
 * ctx.later(1, () -> Models.pose(d, new Vector3f(), Models.upTo(back), 2.2f, 4));
 * </pre>
 */
public final class Models {

    private Models() {}

    /** A model display at at (its yaw / pitch facing at's), lit, removed with the owner (or ctx.track it shorter). */
    public static ItemDisplay show(Ctx ctx, Location at, String model, Material fallback, float scale) {
        ItemDisplay d = ctx.sprite(at, "model/" + model, fallback, scale, Display.Billboard.FIXED, true);
        d.setViewRange(2.5f);
        return d;
    }

    /** Sets a display's pose, eased over ticks (0: at once). Call a tick after it was spawned for the easing to show. */
    public static void pose(Display d, Vector3f translation, Quaternionf rotation, Vector3f scale, int ticks) {
        if (d == null || !d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(Math.max(0, ticks));
        d.setTransformation(new Transformation(translation, rotation, scale, new Quaternionf()));
    }

    public static void pose(Display d, Vector3f translation, Quaternionf rotation, float scale, int ticks) {
        pose(d, translation, rotation, new Vector3f(scale), ticks);
    }

    /** Moves a display there, the client gliding it over ticks (1..59). */
    public static void glide(Display d, Location to, int ticks) {
        if (d == null || !d.isValid()) return;
        d.setTeleportDuration(Math.clamp(ticks, 0, 59));
        d.teleport(to);
    }

    /** The turn taking +y to dir (a model built upright, pointed some way). */
    public static Quaternionf upTo(Vector dir) {
        Vector3f to = new Vector3f((float) dir.getX(), (float) dir.getY(), (float) dir.getZ());
        if (to.lengthSquared() < 1e-9f) return new Quaternionf();
        return new Quaternionf().rotationTo(new Vector3f(0, 1, 0), to.normalize());
    }

    /** The turn taking +x to x and +y to y (both unit, at right angles); +z follows. */
    public static Quaternionf basis(Vector x, Vector y) {
        Vector z = x.clone().crossProduct(y);
        Matrix3f m = new Matrix3f((float) x.getX(), (float) x.getY(), (float) x.getZ(), (float) y.getX(), (float) y.getY(), (float) y.getZ(),
                (float) z.getX(), (float) z.getY(), (float) z.getZ());
        return new Quaternionf().setFromNormalized(m);
    }

    /** The floor under at (searched down depth blocks from a little above it), or null. */
    public static Location ground(Ctx ctx, Location at, double depth) {
        Location from = at.clone().add(0, 1.5, 0);
        RayTraceResult r = ctx.world().rayTraceBlocks(from, new Vector(0, -1, 0), depth + 1.5, FluidCollisionMode.ALWAYS, true);
        if (r == null) return null;
        Location g = r.getHitPosition().toLocation(ctx.world());
        g.setYaw(0);
        g.setPitch(0);
        return g;
    }

    /**
     * The floor where the owner aims within range: under the enemy on the crosshair, else under the block looked at,
     * else under the point at the end of the range. null: nothing to stand on there.
     */
    public static Location aimGround(Ctx ctx, double range) {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection();
        org.bukkit.entity.LivingEntity t = ctx.enemyInSight(range, 0.6);
        if (t != null) return ground(ctx, t.getLocation(), 8);
        RayTraceResult r = ctx.world().rayTraceBlocks(eye, dir, range, FluidCollisionMode.NEVER, true);
        Location p = r != null ? r.getHitPosition().toLocation(ctx.world()).subtract(dir.clone().multiply(0.3)) : eye.clone().add(dir.clone().multiply(range));
        Location g = ground(ctx, p, 16);
        return g != null && ctx.host().inArena(g) ? g : null;
    }
}
