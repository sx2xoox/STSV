package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.BattleArt;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Models;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Small shared helpers of roster A (frost thunder smith archer venom bomber, and the reference pyro): where on the
 * ground the owner aims, a stretched block between two points (a beam, a bolt's segment, an arrow's shaft), chunks of
 * the floor thrown up by an impact; and the layers of an effect that every one of them builds the same way:
 * <ol>
 *   <li>anticipation: {@link #gather} (motes drawn in to a point), {@link #decal} under a big hit</li>
 *   <li>impact: {@link #flash} (a lit block swelling and gone), {@link #wave} (the pack's shock-wave ring spreading on the
 *       floor), {@link #debris}, {@link #crumbs} (the real floor's crumbs)</li>
 *   <li>aftermath: {@link #linger} (motes for a while), {@link #decal} (a scorch, frost, a crack fading), {@link #aura}
 *       (a fading glow on the caster)</li>
 *   <li>the ultimate's moment: {@link #dome} (a shell of the colour over the place, for a breath), {@link #cue} (the
 *       ability's card flashed on the screens of those caught in it)</li>
 * </ol>
 * Everything goes through the owner's ctx, so it is cleaned up with them.
 */
final class ToolsA {

    private ToolsA() {}

    /** The pack's shock-wave ring at scale 1 is this wide from its middle to its outer edge, in blocks. */
    private static final float RING_R = 15f / 32f;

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

    /** Roughly where the weapon in the owner's main hand reaches: up from the feet, out to the right, ahead. */
    static Location held(Player me, double up, double right, double ahead) {
        Location l = me.getLocation();
        double yaw = Math.toRadians(l.getYaw());
        Vector f = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        Vector r = new Vector(-f.getZ(), 0, f.getX());
        return l.add(0, up, 0).add(r.multiply(right)).add(f.multiply(ahead));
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

    // ------------------------------------------------------------------------------------------
    // Particles the kit's Fx does not shape
    // ------------------------------------------------------------------------------------------

    /** Dust that fades from one colour to another as it lives (a cooling ember, ice turning to mist). */
    static void fade(Location at, int from, int to, float size, int count, double spread) {
        at.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, at, count, spread, spread, spread, 0,
                new Particle.DustTransition(Color.fromRGB(from & 0xFFFFFF), Color.fromRGB(to & 0xFFFFFF), size));
    }

    /** Crumbs of a block (the real floor's, ice, glass) bursting from at. */
    static void crumbs(Location at, BlockData data, int count, double spread, double up) {
        at.getWorld().spawnParticle(Particle.BLOCK, at, count, spread, up, spread, 0, data);
    }

    /** Dust kicked up off the floor at at in a low ring (the floor's own block). */
    static void kick(Location at, BlockData floor, double r, int count) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            double a = rnd.nextDouble(Math.PI * 2), d = r * rnd.nextDouble(0.6, 1.0);
            Location p = at.clone().add(Math.cos(a) * d, 0.15, Math.sin(a) * d);
            at.getWorld().spawnParticle(Particle.DUST_PILLAR, p, 1, 0.05, 0.05, 0.05, 0, floor);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Anticipation
    // ------------------------------------------------------------------------------------------

    /** Motes drawn in from a sphere of radius r to at over ticks (a charge gathering), each drawn by draw. */
    static void gather(Ctx ctx, Location at, double r, int ticks, int perTick, Consumer<Location> draw) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        ctx.repeat(ticks, 1, (task, i) -> {
            double k = 1 - (double) i / ticks;
            for (int n = 0; n < perTick; n++) {
                Vector v = new Vector(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian());
                if (v.lengthSquared() < 1e-6) continue;
                draw.accept(at.clone().add(v.normalize().multiply(r * k * rnd.nextDouble(0.7, 1.0))));
            }
        });
    }

    // ------------------------------------------------------------------------------------------
    // Impact
    // ------------------------------------------------------------------------------------------

    /** A lit block (data) at at swelling to size in 2 ticks and shrinking to nothing in the next few: a flash of matter. */
    static BlockDisplay flash(Ctx ctx, Location at, BlockData data, float size, int ticks) {
        BlockDisplay d = ctx.track(ctx.block(at, data, size * 0.25f, true), ticks + 3);
        float turn = (float) ThreadLocalRandom.current().nextDouble(0, 90);
        ctx.later(1, () -> pose(d, size, turn, 2));
        ctx.later(3, () -> pose(d, 0.01f, turn + 40, Math.max(1, ticks - 2)));
        return d;
    }

    private static void pose(BlockDisplay d, float size, float turn, int ticks) {
        if (!d.isValid()) return;
        Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(turn));
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(q.transform(new Vector3f(-size / 2)), q, new Vector3f(size), new Quaternionf()));
    }

    /**
     * The pack's shock-wave ring (ring: ability_fx_ring_&lt;colour&gt;, a carpet without the pack) lying on the floor at at,
     * spreading out to radius r in ticks, then flattening away. One display.
     */
    static ItemDisplay wave(Ctx ctx, Location at, String ring, Material fallback, double r, int ticks) {
        Location p = at.clone();
        p.setYaw((float) ThreadLocalRandom.current().nextDouble(0, 360));
        p.setPitch(0);
        p.add(0, 0.06, 0);
        ItemDisplay d = ctx.track(Models.show(ctx, p, ring, fallback, 0.3f / RING_R), ticks + 8);
        float s = (float) r / RING_R;
        ctx.later(1, () -> Models.pose(d, new Vector3f(), new Quaternionf(), new Vector3f(s), ticks));
        ctx.later(1 + ticks, () -> Models.pose(d, new Vector3f(), new Quaternionf(), new Vector3f(s * 1.12f, 0.01f, s * 1.12f), 6));
        return d;
    }

    // ------------------------------------------------------------------------------------------
    // Aftermath
    // ------------------------------------------------------------------------------------------

    /** A flat patch of data lying on the floor at at (a scorch, a frost, a crack), size across, turned at random, shrinking away at the end of life. */
    static BlockDisplay decal(Ctx ctx, Location at, BlockData data, float size, int life, boolean lit) {
        Location p = at.clone().add(0, 0.015 + ThreadLocalRandom.current().nextDouble(0.01), 0);
        p.setYaw(0);
        p.setPitch(0);
        BlockDisplay d = ctx.track(ctx.block(p, data, 1, lit), life);
        Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(ThreadLocalRandom.current().nextDouble(0, 90)));
        d.setTransformation(new Transformation(q.transform(new Vector3f(-size / 2, 0, -size / 2)), q, new Vector3f(size, 0.02f, size), new Quaternionf()));
        int fade = Math.min(12, life / 3);
        ctx.later(Math.max(1, life - fade), () -> {
            if (!d.isValid()) return;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(fade);
            d.setTransformation(new Transformation(new Vector3f(), q, new Vector3f(0.01f, 0.01f, 0.01f), new Quaternionf()));
        });
        return d;
    }

    /** A blot of decals (n patches of a few sizes about at, within r): an irregular scorch rather than one square. */
    static void blot(Ctx ctx, Location at, BlockData data, double r, int n, int life, boolean lit) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < n; i++) {
            double a = rnd.nextDouble(Math.PI * 2), d = i == 0 ? 0 : r * rnd.nextDouble(0.3, 0.75);
            float size = (float) (i == 0 ? r * 1.1 : r * rnd.nextDouble(0.4, 0.7));
            decal(ctx, at.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d), data, size, life - rnd.nextInt(Math.max(1, life / 5)), lit);
        }
    }

    /** Motes over a disc of radius r about at for ticks, every period ticks, drawn by draw at random points (0..height up). */
    static void linger(Ctx ctx, Location at, double r, double height, int ticks, int period, int perRun, Consumer<Location> draw) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Location c = at.clone();
        ctx.repeat(Math.max(1, ticks / period), period, (task, i) -> {
            for (int n = 0; n < perRun; n++) {
                double a = rnd.nextDouble(Math.PI * 2), d = r * Math.sqrt(rnd.nextDouble());
                draw.accept(c.clone().add(Math.cos(a) * d, rnd.nextDouble(height), Math.sin(a) * d));
            }
        });
    }

    /** A glow on the caster fading over ticks: motes of rgb circling them, fewer as it fades. */
    static void aura(Ctx ctx, int rgb, int ticks) {
        Player me = ctx.player();
        ctx.repeat(Math.max(1, ticks / 2), 2, (task, i) -> {
            if (!me.isValid()) return;
            double k = 1 - (double) i * 2 / ticks;
            int n = Math.max(1, (int) Math.round(4 * k));
            for (int j = 0; j < n; j++) {
                double a = i * 0.7 + j * Math.PI * 2 / n;
                Location at = me.getLocation().add(Math.cos(a) * 0.6, 0.2 + (i * 0.13 + j * 0.5) % 1.8, Math.sin(a) * 0.6);
                Fx.dust(at, rgb, (float) (0.6 + 0.6 * k), 1, 0);
            }
        });
    }

    // ------------------------------------------------------------------------------------------
    // The ultimate's moment
    // ------------------------------------------------------------------------------------------

    /** A shell of dust over at (radius r) drawn for ticks: the colour closing over the place for a breath. */
    static void dome(Ctx ctx, Location at, double r, int rgb, int edge, int ticks) {
        dome(ctx, at, r, rgb, edge, ticks, 36);
    }

    /** The same with n points a frame (every other tick). */
    static void dome(Ctx ctx, Location at, double r, int rgb, int edge, int ticks, int n) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Location c = at.clone();
        ctx.repeat(Math.max(1, ticks / 2), 2, (task, i) -> {
            for (int k = 0; k < n; k++) {
                double a = rnd.nextDouble(Math.PI * 2), up = Math.asin(rnd.nextDouble());   // even over the hemisphere
                Location p = c.clone().add(Math.cos(a) * Math.cos(up) * r, Math.sin(up) * r, Math.sin(a) * Math.cos(up) * r);
                Fx.dust(p, k % 4 == 0 ? edge : rgb, 1.6f, 1, 0);
            }
        });
    }

    /** The ability's card flashed on the screens of the players within r of at but the owner (theirs is the ult banner). */
    static void cue(Ctx ctx, Location at, double r) {
        Component card = BattleArt.card(ctx.spec().id());
        for (Player p : ctx.audience()) {
            if (p.equals(ctx.player()) || !p.getWorld().equals(at.getWorld()) || p.getLocation().distanceSquared(at) > r * r) continue;
            p.showTitle(BattleArt.title(card, Component.empty(), 0, 6, 5));
        }
    }

    /** Everyone within r of at (the owner's enemies) held still for ticks: the blow's weight, a breath of slow motion. */
    static void stillness(Ctx ctx, Location at, double r, int ticks) {
        for (LivingEntity t : ctx.enemiesNear(at, r)) Fx.hitStop(ctx, t, ticks, null);
    }

    /** A sound of the pack (id.kind) and a vanilla one under it (a player without the pack still hears the second). */
    static void sound(Location at, String packSound, float volume, float pitch, org.bukkit.Sound vanilla, float vVolume, float vPitch) {
        Fx.sound(at, packSound, volume, pitch);
        Fx.sound(at, vanilla, vVolume, vPitch);
    }

    /** A display's glow (outline) in the colour, gone after ticks (for a display: never a player). */
    static void outline(Ctx ctx, Display d, int rgb, int ticks) {
        d.setGlowing(true);
        d.setGlowColorOverride(Color.fromRGB(rgb & 0xFFFFFF));
        ctx.later(ticks, () -> {
            if (d.isValid()) d.setGlowing(false);
        });
    }
}
