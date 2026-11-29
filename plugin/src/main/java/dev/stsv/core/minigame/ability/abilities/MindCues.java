package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.BattleArt;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The mind-game abilities' signs and effect layers (도박사 · 변장술사 · 저주술사 · 거울술사 · 흡혈귀 · 분신술사): short floating
 * words a victim reads in the middle of a fight (the die's face, the banned move, the stolen skill), and the shared
 * layers their hits are built from (a colour-fading burst, an expanding ring, debris of the real floor, display chunks
 * that fall, flat decals, a fading aura, the ultimate's signature moment). Everything is owned by the ability's ctx so it
 * never outlives it. Kept here so the six read the same way: the sign says what happens, the colours say whose it is.
 */
final class MindCues {

    private MindCues() {}

    private static ThreadLocalRandom rnd() {
        return ThreadLocalRandom.current();
    }

    // ------------------------------------------------------------------------------------------
    // Signs
    // ------------------------------------------------------------------------------------------

    /**
     * A floating sign (MiniMessage) at at for ticks: everyone sees it, or only viewers when given. Bold, lit, a dark
     * plate behind so it reads against the sky; see-through when through is set (a mark seen through walls).
     */
    static TextDisplay sign(Ctx ctx, Location at, String miniMessage, float scale, int ticks, Collection<Player> viewers, boolean through) {
        TextDisplay d = at.getWorld().spawn(at, TextDisplay.class, t -> {
            t.setPersistent(false);
            if (viewers != null) t.setVisibleByDefault(false);
            t.text(Text.mm(miniMessage));
            t.setBillboard(Display.Billboard.CENTER);
            t.setShadowed(true);
            t.setSeeThrough(through);
            t.setBackgroundColor(Color.fromARGB(110, 12, 8, 16));
            t.setBrightness(new Display.Brightness(15, 15));
            t.setTeleportDuration(1);
            t.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale), new Quaternionf()));
        });
        if (viewers != null) for (Player v : viewers) v.showEntity(ctx.host().plugin(), d);
        return ctx.track(d, ticks);
    }

    /** Keeps a display over someone's head (height above their feet) every tick while both are there. */
    static void follow(Ctx ctx, Display d, Entity over, double height, int ticks) {
        ctx.repeat(ticks, 1, (task, i) -> {
            if (!d.isValid() || !over.isValid()) {
                task.cancel();
                return;
            }
            d.teleport(over.getLocation().add(0, over.getHeight() + height, 0));
        });
    }

    /** A pop-in: from nothing to scale over a few ticks, with a little overshoot (call right after spawning). */
    static void pop(Ctx ctx, Display d, float scale) {
        Transformation t = d.getTransformation();
        d.setTransformation(new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(0.01f), t.getRightRotation()));
        ctx.later(1, () -> {
            if (!d.isValid()) return;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(3);
            d.setTransformation(new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(scale * 1.18f), t.getRightRotation()));
        });
        ctx.later(4, () -> {
            if (!d.isValid()) return;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(3);
            d.setTransformation(new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(scale), t.getRightRotation()));
        });
    }

    /** A sign's text with a punch: the new words and a quick swell back to scale. */
    static void punch(Ctx ctx, TextDisplay d, String miniMessage, float scale) {
        if (!d.isValid()) return;
        d.text(Text.mm(miniMessage));
        Transformation t = d.getTransformation();
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(1);
        d.setTransformation(new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(scale * 1.25f), t.getRightRotation()));
        ctx.later(2, () -> {
            if (!d.isValid()) return;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(3);
            d.setTransformation(new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(scale), t.getRightRotation()));
        });
    }

    // ------------------------------------------------------------------------------------------
    // Sounds: the pack's own clip with a vanilla layer under it (heard without the pack too)
    // ------------------------------------------------------------------------------------------

    static void sound(Location at, String pack, float volume, float pitch, Sound vanilla, float vVolume, float vPitch) {
        Fx.sound(at, pack, volume, pitch);
        if (vanilla != null) Fx.sound(at, vanilla, vVolume, vPitch);
    }

    // ------------------------------------------------------------------------------------------
    // Particle layers
    // ------------------------------------------------------------------------------------------

    /** Dust that fades from one colour to another as it dies (an ember cooling, a glint going dull). */
    static void fade(Location at, int from, int to, float size, int count, double spread) {
        at.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, at, count, spread, spread, spread, 0,
                new Particle.DustTransition(Color.fromRGB(from & 0xFFFFFF), Color.fromRGB(to & 0xFFFFFF), size));
    }

    /** A fading line from a to b (a thread, a beam), dots every step. */
    static void fadeLine(Location a, Location b, double step, int from, int to, float size) {
        Vector d = b.toVector().subtract(a.toVector());
        double len = d.length();
        if (len < 1e-6) return;
        d.multiply(1 / len);
        Particle.DustTransition o = new Particle.DustTransition(Color.fromRGB(from & 0xFFFFFF), Color.fromRGB(to & 0xFFFFFF), size);
        for (double t = 0; t <= len; t += step)
            a.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, a.getX() + d.getX() * t, a.getY() + d.getY() * t, a.getZ() + d.getZ() * t, 1, 0, 0, 0, 0, o);
    }

    /** A rising spiral round base (two strands), points dots in all. */
    static void helix(Location base, double r, double height, double turns, int points, int rgb, float size, double phase) {
        World w = base.getWorld();
        Particle.DustOptions o = Fx.dust(rgb, size);
        for (int i = 0; i < points; i++) {
            double t = i / (double) points;
            double a = phase + t * turns * Math.PI * 2 + (i % 2) * Math.PI;
            w.spawnParticle(Particle.DUST, base.getX() + Math.cos(a) * r, base.getY() + t * height, base.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0, o);
        }
    }

    /** A half sphere of dots over c (an ultimate's dome), drawn once. */
    static void dome(Location c, double r, int rgb, float size, int rings) {
        World w = c.getWorld();
        Particle.DustOptions o = Fx.dust(rgb, size);
        for (int k = 1; k <= rings; k++) {
            double el = Math.PI / 2 * k / (rings + 1);
            double rr = r * Math.cos(el), y = r * Math.sin(el);
            int n = Math.max(6, (int) (rr * 4));
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * i / n + k * 0.4;
                w.spawnParticle(Particle.DUST, c.getX() + Math.cos(a) * rr, c.getY() + y, c.getZ() + Math.sin(a) * rr, 1, 0, 0, 0, 0, o);
            }
        }
        Fx.ring(c.clone().add(0, 0.12, 0), r, Math.max(16, (int) (r * 5)), rgb, size);
    }

    /** A ring that runs outward from r0 to r1 over ticks (a shock wave), its dots fading from a colour to another. */
    static void wave(Ctx ctx, Location at, double r0, double r1, int ticks, int from, int to, float size) {
        Location c = at.clone();
        Particle.DustTransition o = new Particle.DustTransition(Color.fromRGB(from & 0xFFFFFF), Color.fromRGB(to & 0xFFFFFF), size);
        ctx.repeat(ticks, 1, (task, i) -> {
            double r = r0 + (r1 - r0) * (i + 1) / ticks;
            int n = Math.max(10, (int) (r * 7));
            for (int k = 0; k < n; k++) {
                double a = Math.PI * 2 * k / n + i * 0.2;
                c.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, c.getX() + Math.cos(a) * r, c.getY(), c.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0, o);
            }
        });
    }

    /** The block under at (searched a couple of blocks down), or null. */
    static BlockData floor(Location at) {
        Block b = at.getBlock();
        for (int i = 0; i < 3; i++, b = b.getRelative(0, -1, 0)) if (b.getType().isSolid()) return b.getBlockData();
        return null;
    }

    /** Debris of the real floor thrown up at at (block-crack particles), and a little dust of it. */
    static void debris(Location at, int count, double spread) {
        BlockData f = floor(at.clone().add(0, -0.2, 0));
        if (f == null) return;
        Location c = at.clone().add(0, 0.15, 0);
        c.getWorld().spawnParticle(Particle.BLOCK, c, count, spread, 0.1, spread, 0.15, f);
        c.getWorld().spawnParticle(Particle.DUST_PILLAR, c, Math.max(2, count / 3), spread * 0.6, 0.05, spread * 0.6, 0.1, f);
    }

    /** Glass breaking at at: crack particles of a glass block, white glints. */
    static void glass(Location at, Material pane, int count, double spread) {
        at.getWorld().spawnParticle(Particle.BLOCK, at, count, spread, spread, spread, 0.2, pane.createBlockData());
        Fx.particle(at, Particle.END_ROD, Math.max(2, count / 4), spread, 0.06);
    }

    /** The layered hit, by weight (0 light .. 2 heavy): flash, a ring running out, sparks, a puff of smoke after. */
    static void impact(Ctx ctx, Location at, int rgb, int fadeTo, int weight) {
        Fx.particle(at, Particle.FLASH, 1, 0, 0, rgb);
        fade(at, 0xFFFFFF, rgb, 1.4f + weight * 0.3f, 6 + weight * 6, 0.18 + weight * 0.1);
        wave(ctx, at.clone().add(0, -0.3, 0), 0.2, 0.9 + weight * 0.6, 3 + weight, rgb, fadeTo, 1.1f);
        Fx.particle(at, Particle.CRIT, 6 + weight * 6, 0.2, 0.35);
        ctx.later(3 + weight, () -> fade(at, rgb, fadeTo, 1.0f, 4 + weight * 3, 0.3 + weight * 0.12));
        if (weight > 0) ctx.later(5, () -> Fx.particle(at, Particle.SMOKE, 3 + weight * 3, 0.25, 0.02));
    }

    // ------------------------------------------------------------------------------------------
    // Displays
    // ------------------------------------------------------------------------------------------

    /** One of the pack's effect models (ability_fx_*) at at, facing at's yaw, for ticks; fallback without the pack. */
    static ItemDisplay model(Ctx ctx, Location at, String model, Material fallback, float scale, int ticks) {
        return ctx.track(Models.show(ctx, at, model, fallback, scale), ticks);
    }

    /** The same, turned to face whoever looks at it (a mask, a moon). */
    static ItemDisplay facing(Ctx ctx, Location at, String model, Material fallback, float scale, int ticks) {
        ItemDisplay d = ctx.sprite(at, "model/" + model, fallback, scale, Display.Billboard.CENTER, true);
        return ctx.track(d, ticks);
    }

    /** Shrinks a display to nothing over ticks, then removes it. */
    static void vanish(Ctx ctx, Display d, int ticks) {
        if (d == null || !d.isValid()) return;
        Transformation t = d.getTransformation();
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(0.01f), t.getRightRotation()));
        ctx.later(ticks + 1, () -> {
            if (d.isValid()) d.remove();
        });
    }

    /** A flat decal model on the floor under at (a circle, a seal): pops in, stays, shrinks away; null off the floor. */
    static ItemDisplay decal(Ctx ctx, Location at, String model, Material fallback, float scale, int life) {
        Location g = Models.ground(ctx, at, 4);
        if (g == null) return null;
        g.add(0, 0.04, 0);
        g.setYaw(rnd().nextFloat() * 360f);
        ItemDisplay d = model(ctx, g, model, fallback, 0.01f, life + 8);
        ctx.later(1, () -> Models.pose(d, new Vector3f(), new Quaternionf(), scale, 4));
        ctx.later(Math.max(5, life), () -> vanish(ctx, d, 6));
        return d;
    }

    /**
     * Pieces flung out of at that fall under gravity and shrink away (glass shards, cards, coins): models of the pack
     * (model, fallback) or, with model null, little blocks of data. n at most 8.
     */
    static void chunks(Ctx ctx, Location at, String model, Material fallback, float size, int n, double power, int life) {
        for (int k = 0; k < Math.min(8, n); k++) {
            double a = Math.PI * 2 * k / n + rnd().nextDouble(0.5);
            Vector v = new Vector(Math.cos(a) * power, power * rnd().nextDouble(0.8, 1.5), Math.sin(a) * power);
            Location from = at.clone();
            from.setYaw(rnd().nextFloat() * 360f);
            Display d = model != null ? model(ctx, from, model, fallback, size, life + 8)
                    : ctx.track(ctx.block(from, fallback.createBlockData(), size, true), life + 8);
            Location[] here = {from};
            float spin = (float) rnd().nextDouble(-0.6, 0.6);
            Quaternionf turn = new Quaternionf();
            ctx.repeat(life, 1, (task, i) -> {
                if (!d.isValid()) {
                    task.cancel();
                    return;
                }
                v.setY(v.getY() - 0.06);
                Location next = here[0].clone().add(v);
                if (!next.getBlock().isPassable()) {
                    v.multiply(new Vector(0.4, -0.3, 0.4));
                    next = here[0].clone();
                }
                here[0] = next;
                d.teleport(next);
                turn.rotateXYZ(spin, spin * 1.3f, spin * 0.7f);
                if (model != null) Models.pose(d, new Vector3f(), new Quaternionf(turn), size, 1);
            }).then(() -> vanish(ctx, d, 5));
        }
    }

    // ------------------------------------------------------------------------------------------
    // States and the big moments
    // ------------------------------------------------------------------------------------------

    /** A fading aura round someone for ticks: two dots circling their body, thinner as it fades. */
    static void aura(Ctx ctx, LivingEntity who, int rgb, int to, int ticks) {
        ctx.repeat(ticks / 2, 2, (task, i) -> {
            if (!who.isValid()) {
                task.cancel();
                return;
            }
            double left = 1 - i * 2.0 / ticks;
            Location c = who.getLocation();
            for (int k = 0; k < 2; k++) {
                double a = i * 0.7 + k * Math.PI;
                fade(c.clone().add(Math.cos(a) * 0.55, 0.2 + ((i * 0.15) % 1.6), Math.sin(a) * 0.55), rgb, to, (float) (0.6 + left * 0.6), 1, 0.02);
            }
        });
    }

    /**
     * An ultimate's signature moment round c: a dome of the colour drawn once, everyone else within r freezes for a
     * beat (a hit-stop) and sees the ability's card flash on their screen; the owner keeps the match's own banner.
     */
    static void signature(Ctx ctx, Location c, double r, int rgb, int freezeTicks) {
        dome(c, Math.min(r, 6), rgb, 1.3f, 4);
        Player me = ctx.player();
        Component card = BattleArt.card(ctx.spec().id());
        for (Player o : ctx.audience()) {
            if (o.equals(me) || !o.getWorld().equals(c.getWorld()) || o.getLocation().distanceSquared(c) > r * r) continue;
            o.showTitle(BattleArt.title(card, Component.empty(), 0, 4, 6));
        }
        if (freezeTicks > 0) for (LivingEntity t : ctx.enemiesNear(c, r)) Fx.hitStop(ctx, t, freezeTicks, null);
    }

    /** count motes circling c (a passive's charges), at time now. */
    static void orbit(Location c, int count, double r, long now, int rgb, int to) {
        for (int k = 0; k < count; k++) {
            double a = now * 0.18 + Math.PI * 2 * k / count;
            fade(c.clone().add(Math.cos(a) * r, Math.sin(now * 0.1 + k) * 0.06, Math.sin(a) * r), rgb, to, 0.8f, 1, 0);
        }
    }

    /** A ring at someone's ankles every few ticks for ticks, flicking between two colours (held, slowed). */
    static void shackle(Ctx ctx, LivingEntity t, int ticks, int a, int b) {
        ctx.repeat(Math.max(1, ticks / 4), 4, (task, i) -> {
            if (!t.isValid()) {
                task.cancel();
                return;
            }
            Fx.ring(t.getLocation().add(0, 0.2, 0), 0.5, 10, i % 2 == 0 ? a : b, 0.8f);
        });
    }

    /**
     * Sends displays flying and fading: out from c (radius out, rise up) when c is given, else each straight up / down
     * by rise from where it is; over ticks, then shrunk away.
     */
    static void scatter(Ctx ctx, java.util.List<? extends Display> ds, Location c, double out, double rise, int ticks) {
        for (int k = 0; k < ds.size(); k++) {
            Display d = ds.get(k);
            if (!d.isValid()) continue;
            double a = Math.PI * 2 * k / ds.size();
            Location to = c != null ? c.clone().add(Math.cos(a) * out, rise, Math.sin(a) * out) : d.getLocation().add(0, rise, 0);
            Models.glide(d, to, ticks);
            ctx.later(Math.max(1, ticks - 2), () -> vanish(ctx, d, 5));
        }
    }

    /** A block display's rotation and size about its own middle (a die, a pane turning in place). */
    static void turn(BlockDisplay d, Quaternionf rot, float s, int ticks) {
        if (!d.isValid()) return;
        Vector3f shift = new Quaternionf(rot).transform(new Vector3f(-s / 2, -s / 2, -s / 2));
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(shift, rot, new Vector3f(s), new Quaternionf()));
    }
}
