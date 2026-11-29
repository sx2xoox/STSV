package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.BattleArt;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Models;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Worker C's effect layers (농부, 대지술사, 중력술사, 수호자, 광부, 시간술사): the pieces the kit's {@link Fx} does not
 * have, built on it and on {@link Ctx} (so every display is the owner's and goes with them).
 * <ul>
 *   <li>colour fades (a dust that turns from one colour to another as it dies), fading rings, a ring that spreads over
 *       ticks, a helix, a sphere, a dome drawn rising</li>
 *   <li>the real floor (its block for crumbs and chunks), chunks of it thrown up that fall back</li>
 *   <li>flat effect models laid on the ground (models/ability_weapons_c.py: ability_fx_*) that grow, hold and shrink</li>
 *   <li>a hold (everyone caught stops dead for a few ticks, then goes on as they were: an ultimate's slow beat), the
 *       ability's card flashed on the screens of those caught, and {@link Sky}: a brief sky of the ability's own for
 *       the players near (their own time or weather, put back after)</li>
 * </ul>
 */
final class FxLayersC {

    private FxLayersC() {}

    // ------------------------------------------------------------------------------------------
    // Colour fades
    // ------------------------------------------------------------------------------------------

    static Particle.DustTransition fade(int from, int to, float size) {
        return new Particle.DustTransition(Color.fromRGB(from & 0xFFFFFF), Color.fromRGB(to & 0xFFFFFF), size);
    }

    /** count fading motes round at (spread each way). */
    static void fade(Location at, int from, int to, float size, int count, double spread) {
        at.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, at, count, spread, spread, spread, 0, fade(from, to, size));
    }

    /** A flat ring of fading motes, starting at phase (radians). */
    static void fadeRing(Location c, double r, int points, int from, int to, float size, double phase) {
        World w = c.getWorld();
        Particle.DustTransition d = fade(from, to, size);
        for (int i = 0; i < points; i++) {
            double a = phase + Math.PI * 2 * i / points;
            w.spawnParticle(Particle.DUST_COLOR_TRANSITION, c.getX() + Math.cos(a) * r, c.getY(), c.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0, d);
        }
    }

    /** A ring that spreads from r0 to r1 over ticks (a shock wave seen travelling), points growing with the radius. */
    static void wave(Ctx ctx, Location c, double r0, double r1, int ticks, int from, int to, float size) {
        Location at = c.clone();
        int n = Math.max(1, ticks);
        ctx.repeat(n, 1, (task, i) -> {
            double r = r0 + (r1 - r0) * (i + 1) / n;
            fadeRing(at, r, (int) Math.clamp(r * 7, 8, 56), from, to, size, i * 0.2);
        });
    }

    /** A rising helix of strands round base (height h, turns, points along each strand). */
    static void helix(Location base, double r, double h, double turns, int points, int strands, int from, int to, float size, double phase) {
        World w = base.getWorld();
        Particle.DustTransition d = fade(from, to, size);
        for (int s = 0; s < strands; s++) {
            for (int i = 0; i < points; i++) {
                double k = i / (double) Math.max(1, points - 1);
                double a = phase + s * Math.PI * 2 / strands + k * turns * Math.PI * 2;
                w.spawnParticle(Particle.DUST_COLOR_TRANSITION, base.getX() + Math.cos(a) * r, base.getY() + k * h, base.getZ() + Math.sin(a) * r,
                        1, 0, 0, 0, 0, d);
            }
        }
    }

    /** Points spread evenly over a sphere (a golden-angle spiral). */
    static void sphere(Location c, double r, int points, int from, int to, float size) {
        World w = c.getWorld();
        Particle.DustTransition d = fade(from, to, size);
        double g = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < points; i++) {
            double y = 1 - 2 * (i + 0.5) / points, rr = Math.sqrt(1 - y * y), a = g * i;
            w.spawnParticle(Particle.DUST_COLOR_TRANSITION, c.getX() + Math.cos(a) * rr * r, c.getY() + y * r, c.getZ() + Math.sin(a) * rr * r, 1, 0, 0,
                    0, 0, d);
        }
    }

    /** A dome over c drawn from the rim up over ticks (rings of latitude), each ring dotted lightly: a field closing. */
    static void dome(Ctx ctx, Location c, double r, int ticks, int from, int to, float size) {
        Location at = c.clone();
        int n = Math.max(2, ticks);
        ctx.repeat(n, 1, (task, i) -> {
            double lat = Math.PI / 2 * i / (n - 1) * 0.92;
            double rr = Math.cos(lat) * r, y = Math.sin(lat) * r;
            fadeRing(at.clone().add(0, y, 0), rr, (int) Math.clamp(rr * 6, 6, 48), from, to, size, i * 0.37);
        });
    }

    /** A trail of light from a to b (the TRAIL particle: motes that fly to b and die there), count of them. */
    static void trail(Location a, Location b, int rgb, int count, int duration) {
        World w = a.getWorld();
        Particle.Trail t = new Particle.Trail(b, Color.fromRGB(rgb & 0xFFFFFF), duration);
        w.spawnParticle(Particle.TRAIL, a, count, 0.1, 0.1, 0.1, 0, t);
    }

    // ------------------------------------------------------------------------------------------
    // The real floor
    // ------------------------------------------------------------------------------------------

    /** The block under at (the first solid one within three below), or fallback. */
    static BlockData floor(Location at, Material fallback) {
        Block b = at.getBlock();
        for (int i = 0; i < 4; i++, b = b.getRelative(0, -1, 0)) {
            Material m = b.getType();
            if (m.isSolid() && m.isOccluding()) return b.getBlockData();
        }
        return fallback.createBlockData();
    }

    /** Crumbs of the floor jumping up (BLOCK) and settling (BLOCK_CRUMBLE). */
    static void crumble(Location at, BlockData data, int n, double spread) {
        World w = at.getWorld();
        w.spawnParticle(Particle.BLOCK, at, n, spread, spread * 0.4, spread, 0.15, data);
        w.spawnParticle(Particle.BLOCK_CRUMBLE, at, Math.max(1, n / 3), spread, 0.05, spread, 0, data);
    }

    /** Dust of the floor rising in a column (DUST_PILLAR). */
    static void pillar(Location at, BlockData data, int n, double spread) {
        at.getWorld().spawnParticle(Particle.DUST_PILLAR, at, n, spread, 0.05, spread, 0.1, data);
    }

    /**
     * n chunks of data thrown up out of at and falling back (block displays that tumble out along a rough parabola,
     * land, shrink into the floor); each gone after about 16 ticks.
     */
    static void chunks(Ctx ctx, Location at, BlockData data, int n, double power, float size) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Location base = at.clone();
        base.setYaw(0);
        base.setPitch(0);
        for (int i = 0; i < n; i++) {
            float s = size * (0.6f + r.nextFloat() * 0.6f);
            double a = r.nextDouble(Math.PI * 2), out = power * (0.5 + r.nextDouble() * 0.8);
            float dx = (float) (Math.cos(a) * out), dz = (float) (Math.sin(a) * out), up = (float) (power * (0.7 + r.nextDouble() * 0.6));
            Quaternionf q0 = new Quaternionf().rotateXYZ(r.nextFloat() * 3, r.nextFloat() * 3, r.nextFloat() * 3);
            Quaternionf q1 = new Quaternionf(q0).rotateXYZ(r.nextFloat() * 4 - 2, r.nextFloat() * 4 - 2, r.nextFloat() * 4 - 2);
            BlockDisplay d = ctx.track(ctx.block(base, data, 1f, false), 18);
            Vector3f half = new Vector3f(-s / 2);
            d.setTransformation(new Transformation(new Quaternionf(q0).transform(new Vector3f(half)), q0, new Vector3f(s), new Quaternionf()));
            ctx.later(1, () -> pose(d, new Vector3f(dx * 0.55f, up, dz * 0.55f).add(new Quaternionf(q1).transform(new Vector3f(half))), q1, s, 5));
            ctx.later(6, () -> pose(d, new Vector3f(dx, 0.05f, dz).add(new Quaternionf(q1).transform(new Vector3f(half))), q1, s, 6));
            ctx.later(12, () -> pose(d, new Vector3f(dx, -s * 0.4f, dz), q1, 0.01f, 5));
        }
    }

    private static void pose(BlockDisplay d, Vector3f t, Quaternionf q, float s, int ticks) {
        if (!d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(t, q, new Vector3f(s), new Quaternionf()));
    }

    // ------------------------------------------------------------------------------------------
    // Effect models (ability_fx_*)
    // ------------------------------------------------------------------------------------------

    /**
     * A flat effect model lying on the floor at at, turned yaw degrees about up: it grows to scale over grow ticks,
     * holds, then sinks to nothing over fade ticks and is gone.
     */
    static ItemDisplay decal(Ctx ctx, Location at, String model, Material fallback, float scale, float yaw, int grow, int hold, int fade) {
        Location l = at.clone().add(0, 0.03, 0);
        l.setYaw(0);
        l.setPitch(0);
        ItemDisplay d = ctx.track(Models.show(ctx, l, model, fallback, 1f), grow + hold + fade + 3);
        d.setViewRange(1.5f);
        Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(-yaw));
        Models.pose(d, new Vector3f(), q, 0.01f, 0);
        ctx.later(1, () -> Models.pose(d, new Vector3f(), q, scale, Math.max(1, grow)));
        ctx.later(1 + grow + hold, () -> {
            if (d.isValid()) Models.pose(d, new Vector3f(0, -0.02f, 0), new Quaternionf(d.getTransformation().getLeftRotation()).rotateY(0.6f), 0.01f,
                    Math.max(1, fade));
        });
        return d;
    }

    /** A flat sweep model (ability_fx_reap) swung right to left round the player at the chest, gone in 8 ticks. */
    static void sweep(Ctx ctx, Player p, String model, Material fallback, float scale) {
        Location at = p.getLocation().add(0, 1.05, 0);
        at.setYaw(0);
        at.setPitch(0);
        float yaw = p.getLocation().getYaw();
        ItemDisplay d = ctx.track(Models.show(ctx, at, model, fallback, 0.01f), 8);
        turn(d, yaw + 55, 0.01f, 0);
        ctx.later(1, () -> turn(d, yaw - 5, scale, 2));
        ctx.later(3, () -> turn(d, yaw - 60, scale * 0.85f, 3));
        ctx.later(6, () -> turn(d, yaw - 75, 0.01f, 2));
    }

    /** Turns a shown model about up to yaw degrees and scale, eased over ticks. */
    static void turn(ItemDisplay d, float yaw, float scale, int ticks) {
        Models.pose(d, d.getTransformation().getTranslation(), new Quaternionf().rotateY((float) Math.toRadians(-yaw)), scale, ticks);
    }

    // ------------------------------------------------------------------------------------------
    // The weight of a moment
    // ------------------------------------------------------------------------------------------

    /**
     * Everyone in who stops dead for ticks (a beat of slow motion), then gets back the motion they had (or after, if
     * given: the push the ability meant for them).
     */
    static void hold(Ctx ctx, Collection<? extends LivingEntity> who, int ticks) {
        for (LivingEntity t : who) {
            Vector v = t.getVelocity();
            t.setVelocity(new Vector(0, Math.min(0, v.getY()) * 0.1, 0));
            ctx.later(Math.max(1, ticks), () -> {
                if (t.isValid()) t.setVelocity(t.getVelocity().add(v));
            });
        }
    }

    /** The ability's card flashed on the screens of the players in who (caught by an ultimate: they see whose). */
    static void cue(Ctx ctx, Collection<? extends LivingEntity> who) {
        Component card = BattleArt.card(ctx.spec().id());
        for (LivingEntity t : who) {
            if (t instanceof Player p && !p.equals(ctx.player())) p.showTitle(BattleArt.title(card, Component.empty(), 0, 8, 6));
        }
    }

    /** One of the ability's own sounds with a vanilla layer under it (heard without the pack too). */
    static void sound(Location at, String own, float volume, float pitch, Sound vanilla, float vVolume, float vPitch) {
        Fx.sound(at, own, volume, pitch);
        Fx.sound(at, vanilla, vVolume, vPitch);
    }

    /** A fading aura round the player for ticks: motes rising off them, a faint ring at their feet. */
    static void aura(Ctx ctx, Player p, int from, int to, int ticks) {
        ctx.repeat(Math.max(1, ticks / 3), 3, (task, i) -> {
            if (!p.isValid()) return;
            Location at = p.getLocation();
            fade(at.clone().add(0, 0.9, 0), from, to, 0.8f, 2, 0.35);
            if (i % 2 == 0) fadeRing(at.clone().add(0, 0.08, 0), 0.75, 8, from, to, 0.7f, i * 0.4);
        });
    }

    /** Players (other than none) within r of c. */
    static java.util.List<Player> playersNear(Ctx ctx, Location c, double r) {
        java.util.List<Player> out = new java.util.ArrayList<>();
        for (Player p : ctx.audience()) if (p.getWorld().equals(c.getWorld()) && p.getLocation().distanceSquared(c) <= r * r) out.add(p);
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // The sky
    // ------------------------------------------------------------------------------------------

    /**
     * A brief sky of the ability's own for the players near (their own time of day or weather; nobody else sees it),
     * put back as it was after: by its own timer, or by {@link #clear} (the ability's end: the owner out, the match
     * over) so a sky never outlives its ultimate.
     */
    static final class Sky {

        private record Was(long offset, boolean relative, WeatherType weather) {}

        private final Map<UUID, Was> was = new HashMap<>();
        private final Map<UUID, Player> who = new HashMap<>();
        private final Map<UUID, Long> until = new HashMap<>();

        /** A time of day (ticks, 0..24000; negative: keep theirs) for ticks; null weather keeps theirs, else that weather too. */
        void tint(Ctx ctx, Location c, double r, long time, WeatherType weather, int ticks) {
            for (Player p : playersNear(ctx, c, r)) {
                UUID id = p.getUniqueId();
                if (!was.containsKey(id)) was.put(id, new Was(p.getPlayerTimeOffset(), p.isPlayerTimeRelative(), p.getPlayerWeather()));
                who.put(id, p);
                until.merge(id, ctx.now() + ticks, Math::max);
                if (time >= 0) p.setPlayerTime(time, false);
                if (weather != null) p.setPlayerWeather(weather);
                ctx.later(ticks, () -> {
                    if (ctx.now() >= until.getOrDefault(id, 0L)) restore(id);
                });
            }
        }

        /** Moves the sky of the players already tinted to another time (a time-lapse step). */
        void step(long time) {
            for (Player p : who.values()) if (p.isOnline()) p.setPlayerTime(time, false);
        }

        boolean tinted() {
            return !who.isEmpty();
        }

        private void restore(UUID id) {
            until.remove(id);
            Was w = was.remove(id);
            Player p = who.remove(id);
            if (w == null || p == null || !p.isOnline()) return;
            p.setPlayerTime(w.offset, w.relative);
            if (w.weather == null) p.resetPlayerWeather();
            else p.setPlayerWeather(w.weather);
        }

        void clear() {
            for (UUID id : new java.util.ArrayList<>(was.keySet())) restore(id);
        }
    }

    /** A point on the ring of radius r round c at angle a (radians), at c's height plus dy. */
    static Location around(Location c, double r, double a, double dy) {
        return c.clone().add(Math.cos(a) * r, dy, Math.sin(a) * r);
    }

    /** A direction from yaw degrees (Minecraft's: 0 = +z, 90 = -x). */
    static Vector yawDir(float yaw) {
        double y = Math.toRadians(yaw);
        return new Vector(-Math.sin(y), 0, Math.cos(y));
    }
}
