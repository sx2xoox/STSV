package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.BattleArt;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Models;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.WeatherType;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The spectacle helpers of roster E (meteor skyblade phoenix dragon illusion): the layers of a big hit (a flash, a
 * shock-wave ring model racing out, chunks of the real floor thrown up and falling back, a scorch decal that lingers, a
 * burst of light from a light block), the ultimates' signature moments (a sky turned for the players near, a card cue on
 * their screen) and a cap on how many display entities one ability keeps alive at once. One per ability instance; all of
 * it goes through the owner's ctx, so it is cleaned up with them ({@link #restore} in the ability's end).
 */
final class ToolsE {

    /** The most effect displays (this helper's) alive at once for one ability; the rest fall back to particles. */
    static final int CAP = 30;

    private final Ctx ctx;
    private final List<Display> live = new ArrayList<>();

    ToolsE(Ctx ctx) {
        this.ctx = ctx;
    }

    // ------------------------------------------------------------------------------------------
    // The display budget
    // ------------------------------------------------------------------------------------------

    /** Is there room for n more effect displays? */
    boolean room(int n) {
        live.removeIf(d -> !d.isValid());
        return live.size() + n <= CAP;
    }

    <D extends Display> D keep(D d, int life) {
        live.add(d);
        return ctx.track(d, life);
    }

    /** A model display (see {@link Models#show}) removed after life ticks, or null when the budget is spent. */
    ItemDisplay model(Location at, String model, Material fallback, int life) {
        if (!room(1)) return null;
        return keep(Models.show(ctx, at, model, fallback, 0.01f), life);
    }

    // ------------------------------------------------------------------------------------------
    // Impact layers
    // ------------------------------------------------------------------------------------------

    /**
     * A shock wave on the ground: the ring model (ability_fx_ring_*) racing out from a hand's width to r over ticks, a
     * dust ring of rgb chasing its edge and a puff of the floor's dust under it.
     */
    void wave(Location ground, String ring, double r, int ticks, int rgb) {
        Location at = ground.clone().add(0, 0.08, 0);
        at.setPitch(0);
        at.setYaw(ThreadLocalRandom.current().nextFloat() * 90);
        ItemDisplay d = model(at, ring, Material.WHITE_STAINED_GLASS_PANE, ticks + 3);
        if (d != null) {
            ctx.later(1, () -> Models.pose(d, new Vector3f(), new Quaternionf(), new Vector3f(0.4f, 1, 0.4f), 0));
            ctx.later(2, () -> Models.pose(d, new Vector3f(), new Quaternionf(), new Vector3f((float) (r * 2), 1, (float) (r * 2)), ticks));
        }
        BlockData floor = floor(ground);
        ctx.repeat(Math.max(1, ticks / 2), 2, (task, i) -> {
            double f = (i + 1.0) * 2 / ticks;
            double rr = 0.4 + (r - 0.4) * Math.min(1, f);
            Fx.ring(at.clone().add(0, 0.1, 0), rr, Math.max(10, (int) (rr * 7)), rgb, 1.3f);
            if (floor != null && i % 2 == 0) {
                for (int k = 0; k < 6; k++) {
                    double a = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
                    at.getWorld().spawnParticle(Particle.BLOCK, at.getX() + Math.cos(a) * rr, at.getY() + 0.1, at.getZ() + Math.sin(a) * rr, 2, 0.1, 0.05, 0.1, 0.1, floor);
                }
            }
        });
    }

    /** The block of the floor under ground (for its crack dust and chunks), or null where there is none. */
    static BlockData floor(Location ground) {
        Block b = ground.clone().add(0, -0.2, 0).getBlock();
        if (b.isPassable()) b = b.getRelative(0, -1, 0);
        return b.getType().isSolid() ? b.getBlockData() : null;
    }

    /** Dust of the real floor bursting up at ground (count particles over spread). */
    static void crack(Location ground, int count, double spread) {
        BlockData data = floor(ground);
        if (data == null) return;
        ground.getWorld().spawnParticle(Particle.BLOCK, ground.clone().add(0, 0.2, 0), count, spread, 0.15, spread, 0.15, data);
    }

    /**
     * Chunks of the floor thrown up at ground (as many as the budget allows, at most n): small block displays of the
     * real floor flung out and up by power, tumbling, falling back under gravity and crumbling away; plus the floor's dust.
     */
    void debris(Location ground, int n, double power, int life) {
        BlockData data = floor(ground);
        crack(ground, 14 + n * 3, 0.6);
        if (data == null) return;
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        List<BlockDisplay> chunks = new ArrayList<>();
        List<Vector> pos = new ArrayList<>(), vel = new ArrayList<>();
        double floorY = ground.getY();
        for (int k = 0; k < n && room(1); k++) {
            Location at = ground.clone().add(rnd.nextDouble(-0.4, 0.4), 0.3, rnd.nextDouble(-0.4, 0.4));
            at.setYaw(0);
            at.setPitch(0);
            float s = (float) rnd.nextDouble(0.16, 0.32);
            BlockDisplay d = keep(ctx.block(at, data, s, false), life + 2);
            d.setTeleportDuration(1);
            chunks.add(d);
            pos.add(at.toVector());
            double a = rnd.nextDouble(Math.PI * 2);
            vel.add(new Vector(Math.cos(a), 0, Math.sin(a)).multiply(power * rnd.nextDouble(0.12, 0.22)).setY(power * rnd.nextDouble(0.3, 0.5)));
            Quaternionf spin = new Quaternionf().rotateXYZ((float) rnd.nextDouble(-3, 3), (float) rnd.nextDouble(-3, 3), (float) rnd.nextDouble(-3, 3));
            ctx.later(1, () -> Models.pose(d, new Vector3f(-s / 2), spin, s, life - 6));
        }
        if (chunks.isEmpty()) return;
        ctx.repeat(life, 1, (task, i) -> {
            for (int k = 0; k < chunks.size(); k++) {
                BlockDisplay d = chunks.get(k);
                if (!d.isValid()) continue;
                Vector p = pos.get(k), v = vel.get(k);
                p.add(v);
                v.setY(v.getY() - 0.07);
                if (p.getY() < floorY + 0.08) {
                    p.setY(floorY + 0.08);
                    v.multiply(0.35).setY(Math.abs(v.getY()) * 0.3);
                }
                Location to = p.toLocation(ground.getWorld());
                to.setYaw(0);
                to.setPitch(0);
                Models.glide(d, to, 1);
                if (i == life - 6) Models.pose(d, new Vector3f(), d.getTransformation().getLeftRotation(), 0.01f, 5);
            }
        });
    }

    /**
     * A decal flat on the ground (ability_fx_crater / scorch / ...): it spreads out in 3 ticks, lingers, then shrinks
     * away over its last 10 ticks. width x length in blocks (length along yaw). null: no room.
     */
    ItemDisplay decal(Location ground, String model, Material fallback, float width, float length, float yaw, int life) {
        Location at = ground.clone().add(0, 0.015 + ThreadLocalRandom.current().nextDouble(0.01), 0);
        at.setYaw(yaw);
        at.setPitch(0);
        ItemDisplay d = model(at, model, fallback, life + 2);
        if (d == null) return null;
        ctx.later(1, () -> Models.pose(d, new Vector3f(), new Quaternionf(), new Vector3f(width, 1, length), 3));
        ctx.later(Math.max(4, life - 10), () -> Models.pose(d, new Vector3f(), new Quaternionf(), new Vector3f(0.01f, 1, 0.01f), 10));
        return d;
    }

    ItemDisplay decal(Location ground, String model, Material fallback, float size, int life) {
        return decal(ground, model, fallback, size, size, ThreadLocalRandom.current().nextFloat() * 360, life);
    }

    /**
     * Pieces of a model (feathers, shards: built along z) bursting out from at in n directions, each pointing the way
     * it flies, tumbling a little, flying reach blocks over ticks, then shrinking away. up: how much they rise.
     */
    void scatter(Location at, String model, Material fallback, int n, double reach, float size, double up, int ticks) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double base = rnd.nextDouble(Math.PI * 2);
        Location from = at.clone();
        from.setYaw(0);
        from.setPitch(0);
        for (int i = 0; i < n && room(1); i++) {
            double a = base + i * Math.PI * 2 / n;
            ItemDisplay d = model(from, model, fallback, ticks + 12);
            if (d == null) return;
            float rise = (float) (up * rnd.nextDouble(0.5, 1.2));
            Vector3f out = new Vector3f((float) (Math.cos(a) * reach), rise, (float) (Math.sin(a) * reach));
            // +z (the piece's length) turned to point along (cos a, sin a), tipped up the way it rises
            Quaternionf aim = new Quaternionf().rotateY((float) (Math.PI / 2 - a)).rotateX((float) -Math.atan2(rise, reach));
            Quaternionf tumble = new Quaternionf(aim).rotateZ((float) rnd.nextDouble(-2.5, 2.5)).rotateX((float) rnd.nextDouble(-0.6, 0.6));
            ctx.later(1, () -> Models.pose(d, new Vector3f(), aim, size * 0.5f, 0));
            ctx.later(2, () -> Models.pose(d, out, tumble, size, ticks));
            ctx.later(ticks + 2, () -> Models.pose(d, new Vector3f(out).mul(1.15f).add(0, -0.4f, 0), tumble, 0.01f, 9));
        }
    }

    /** A real light for a moment at at (a light block where there is air): the flash lights up the floor and walls. */
    void light(Location at, int level, int ticks) {
        Block b = at.getBlock();
        if (!b.getType().isAir()) return;
        BlockData data = Material.LIGHT.createBlockData(d -> ((Levelled) d).setLevel(Math.clamp(level, 1, 15)));
        ctx.tempBlock(b, data, ticks);
    }

    /** A double helix of dust climbing from base to height over the points, turned by phase (radians). */
    static void helix(Location base, double r, double height, int points, double phase, int rgb, int rgb2, float size) {
        for (int i = 0; i < points; i++) {
            double f = (double) i / points, a = phase + f * Math.PI * 4;
            double rr = r * (1 - 0.5 * f);
            Fx.dust(base.clone().add(Math.cos(a) * rr, f * height, Math.sin(a) * rr), rgb, size, 1, 0);
            Fx.dust(base.clone().add(Math.cos(a + Math.PI) * rr, f * height, Math.sin(a + Math.PI) * rr), rgb2, size, 1, 0);
        }
    }

    /** A dome of points over center (radius r), for a moment: the edge of an ultimate's reach drawn in the air. */
    static void dome(Location center, double r, int points, int rgb, float size) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < points; i++) {
            double a = rnd.nextDouble(Math.PI * 2), y = rnd.nextDouble(0.05, 1);
            double h = Math.sqrt(1 - y * y);
            Fx.dust(center.clone().add(Math.cos(a) * h * r, y * r, Math.sin(a) * h * r), rgb, size, 1, 0);
        }
    }

    /** A colour ramp's particle (DUST_COLOR_TRANSITION): from one colour to another as it fades. */
    static void fade(Location at, int from, int to, float size, int count, double spread) {
        at.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, at, count, spread, spread, spread, 0,
                new Particle.DustTransition(org.bukkit.Color.fromRGB(from & 0xFFFFFF), org.bukkit.Color.fromRGB(to & 0xFFFFFF), size));
    }

    // ------------------------------------------------------------------------------------------
    // Signature moments
    // ------------------------------------------------------------------------------------------

    /** The match's players within r of at, but the caster (skies and screen cues are for the ones caught). */
    List<Player> near(Location at, double r) {
        List<Player> out = new ArrayList<>();
        for (Player p : ctx.others()) if (p.getWorld().equals(at.getWorld()) && p.getLocation().distanceSquared(at) <= r * r) out.add(p);
        return out;
    }

    /** The ability's card flashing on screen (a subtitle, so the middle stays clear) for who, but not the owner. */
    void cue(Collection<Player> who) {
        Component card = BattleArt.badge(ctx.spec());
        // titles over the fight read as clutter: the hit itself says whose it was
        if (card == null || who.isEmpty()) return;
    }

    /**
     * Their sky turned for ticks: a time of day (and weather, or null), only for them. Put back after (and at the
     * owner's end). Shared by every ability of roster E: what a player's sky was before the first turn is kept once, and
     * put back when the last turn on them ends; a player whose sky someone else changed meanwhile (they left the match)
     * is left alone.
     */
    void sky(Collection<Player> who, long time, WeatherType weather, int ticks) {
        for (Player p : who) {
            UUID id = p.getUniqueId();
            ORIGINAL.putIfAbsent(id, new Object[]{p.getPlayerTimeOffset(), p.isPlayerTimeRelative(), p.getPlayerWeather()});
            HOLDS.merge(id, 1, Integer::sum);
            LAST.put(id, time);
            held.add(id);
            p.setPlayerTime(time, false);
            if (weather != null) p.setPlayerWeather(weather);
            ctx.later(ticks, () -> release(id));
        }
    }

    /** What each turned player's sky was, how many turns hold it, the time last set. Main thread only. */
    private static final Map<UUID, Object[]> ORIGINAL = new HashMap<>();
    private static final Map<UUID, Integer> HOLDS = new HashMap<>();
    private static final Map<UUID, Long> LAST = new HashMap<>();
    /** This ability's turns still running (one entry a turn). */
    private final List<UUID> held = new ArrayList<>();

    private void release(UUID id) {
        if (!held.remove(id)) return;
        int left = HOLDS.merge(id, -1, Integer::sum);
        if (left > 0) return;
        HOLDS.remove(id);
        Object[] was = ORIGINAL.remove(id);
        Long last = LAST.remove(id);
        Player p = Bukkit.getPlayer(id);
        if (was == null || last == null || p == null || !p.isOnline()) return;
        if (p.isPlayerTimeRelative() || p.getPlayerTimeOffset() != last) return;   // someone else set it since
        long offset = (long) was[0];
        boolean relative = (boolean) was[1];
        if (relative && offset == 0) p.resetPlayerTime();
        else p.setPlayerTime(offset, relative);
        if (was[2] == null) p.resetPlayerWeather();
        else p.setPlayerWeather((WeatherType) was[2]);
    }

    /** Puts back every sky this ability still holds (the ability's end). */
    void restore() {
        for (UUID id : new ArrayList<>(held)) release(id);
    }
}
