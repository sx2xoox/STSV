package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Models;
import org.bukkit.Color;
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
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Shared effect layers of roster B (angler courier wind shadow builder, and blink): dust that fades from one colour to
 * another, a shock ring that spreads over a few ticks, a flat ring model that grows and fades on the ground, chunks of
 * the real floor thrown up with gravity, a coloured flash in front of the eyes of everyone near (the ultimates' screen
 * cue), lingering motes and a fading aura. Everything goes through the owner's ctx, so it is cleaned up with them.
 * The ring models are tools/assetgen/models/ability_weapons_b.py's ability_fx_*_ring (outer radius 15 drawn, k 0.5).
 */
final class ToolsB {

    private ToolsB() {}

    /** Drawn outer radius of the ring models over 32 drawn units a block: radius R at scale R / RING. */
    static final float RING = 15f / 32f;

    /** Dust fading from one colour to another as it drifts. */
    static void fade(Location at, int from, int to, float size, int count, double spread) {
        at.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, at, count, spread, spread, spread, 0,
                new Particle.DustTransition(Color.fromRGB(from & 0xFFFFFF), Color.fromRGB(to & 0xFFFFFF), size));
    }

    /** A ring of fading dust spreading from r0 to r1 over ticks at at's height (points grow with the radius, capped). */
    static void shock(Ctx ctx, Location at, double r0, double r1, int ticks, int from, int to, float size) {
        Location c = at.clone();
        ctx.repeat(Math.max(1, ticks), 1, (task, i) -> {
            double k = (i + 1.0) / Math.max(1, ticks);
            double r = r0 + (r1 - r0) * (1 - (1 - k) * (1 - k));
            int n = (int) Math.min(40, 10 + r * 7);
            Particle.DustTransition d = new Particle.DustTransition(Color.fromRGB(from & 0xFFFFFF), Color.fromRGB(to & 0xFFFFFF),
                    (float) (size * (1.15 - 0.5 * k)));
            for (int p = 0; p < n; p++) {
                double a = Math.PI * 2 * p / n + i * 0.13;
                c.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, c.getX() + Math.cos(a) * r, c.getY(), c.getZ() + Math.sin(a) * r,
                        1, 0, 0, 0, 0, d);
            }
        });
    }

    /** A flat ring model on the ground growing from r0 to r1 blocks over ticks, then shrinking away (gone after life). */
    static ItemDisplay ringModel(Ctx ctx, Location at, String model, Material fallback, double r0, double r1, int ticks, int life) {
        Location g = at.clone();
        g.setYaw(ThreadLocalRandom.current().nextFloat() * 360f);
        g.setPitch(0);
        ItemDisplay d = ctx.track(Models.show(ctx, g, model, fallback, (float) (r0 / RING)), life + 2);
        ctx.later(1, () -> Models.pose(d, new Vector3f(), new Quaternionf().rotateY(0.6f), (float) (r1 / RING), ticks));
        ctx.later(Math.max(2, life - 5), () -> Models.pose(d, new Vector3f(), new Quaternionf().rotateY(1.0f), (float) (r1 * 1.15 / RING) * 0.02f, 5));
        return d;
    }

    /** The block under at (the floor's top), or null when there is only air. */
    static BlockData floor(Location at) {
        Block b = at.clone().add(0, -0.2, 0).getBlock();
        for (int i = 0; i < 3 && b.isPassable(); i++) b = b.getRelative(0, -1, 0);
        return b.isPassable() ? null : b.getBlockData();
    }

    /** Crumbs of the real floor kicked up round at. */
    static void crack(Location at, int count, double spread) {
        BlockData f = floor(at);
        if (f == null) return;
        at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, 0.15, 0), count, spread, 0.1, spread, 0.15, f);
    }

    /**
     * n chunks (block displays, of data or the floor's own block) thrown out of at with gravity, tumbling, sinking into
     * the ground at the end. n is capped at 6.
     */
    static void chunks(Ctx ctx, Location at, BlockData data, int n, double power, int life) {
        BlockData d = data != null ? data : floor(at);
        if (d == null) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double floorY = at.getY();
        for (int k = 0; k < Math.min(6, n); k++) {
            float size = (float) r.nextDouble(0.14, 0.3);
            Location from = at.clone().add(0, 0.2, 0);
            BlockDisplay b = ctx.track(ctx.block(from, d, size, false), life + 2);
            Vector v = new Vector(r.nextDouble(-1, 1), 0, r.nextDouble(-1, 1)).normalize().multiply(power * r.nextDouble(0.5, 1.0))
                    .setY(power * r.nextDouble(0.9, 1.6));
            Quaternionf spin = new Quaternionf().rotateXYZ((float) r.nextDouble(-0.6, 0.6), (float) r.nextDouble(-0.6, 0.6), (float) r.nextDouble(-0.6, 0.6));
            Vector pos = from.toVector();
            Quaternionf rot = new Quaternionf();
            ctx.repeat(life, 1, (task, i) -> {
                if (!b.isValid()) {
                    task.cancel();
                    return;
                }
                v.setY(v.getY() - 0.06);
                pos.add(v);
                if (pos.getY() < floorY + size / 2) {
                    pos.setY(floorY + size / 2);
                    v.multiply(new Vector(0.5, -0.3, 0.5));
                }
                rot.mul(spin);
                float s = i > life - 6 ? size * (life - i) / 6f : size;
                b.setInterpolationDelay(0);
                b.setInterpolationDuration(1);
                b.setTransformation(new Transformation(new Vector3f(-s / 2), new Quaternionf(rot), new Vector3f(s), new Quaternionf()));
                b.teleport(pos.toLocation(ctx.world()));
            });
        }
    }

    /** A coloured flash in front of the eyes of every player within r of at (seen by each of them only): a screen cue. */
    static void flash(Ctx ctx, Location at, double r, int rgb) {
        for (Player p : ctx.audience()) {
            if (!p.getWorld().equals(at.getWorld()) || p.getLocation().distanceSquared(at) > r * r) continue;
            Location eye = p.getEyeLocation();
            Location in = eye.add(eye.getDirection().multiply(0.6));
            if (Particle.FLASH.getDataType() == Color.class) p.spawnParticle(Particle.FLASH, in, 1, 0, 0, 0, 0, Color.fromRGB(rgb & 0xFFFFFF));
            else p.spawnParticle(Particle.FLASH, in, 1, 0, 0, 0, 0);
        }
    }

    /** Slow motes of a colour hanging round at for ticks (a few at a time, drifting up). */
    static void motes(Ctx ctx, Location at, int from, int to, double spread, int ticks) {
        Location c = at.clone();
        ctx.repeat(Math.max(1, ticks / 4), 4, (task, i) -> {
            fade(c.clone().add(0, 0.2 + i * 0.02, 0), from, to, 0.9f, 3, spread);
        });
    }

    /** A fading aura round a body for ticks: a slow spiral of dust climbing it. */
    static void aura(Ctx ctx, LivingEntity who, int from, int to, int ticks) {
        ctx.repeat(Math.max(1, ticks / 2), 2, (task, i) -> {
            if (!who.isValid()) {
                task.cancel();
                return;
            }
            double a = i * 0.9, h = (i * 0.17) % 1.8;
            Location at = who.getLocation().add(Math.cos(a) * 0.55, 0.1 + h, Math.sin(a) * 0.55);
            fade(at, from, to, 0.8f, 1, 0.02);
            fade(at.clone().add(-Math.cos(a) * 1.1, 0, -Math.sin(a) * 1.1), from, to, 0.7f, 1, 0.02);
        });
    }

    /** A model display shown a moment at at, scaled from s0 to s1 over grow ticks, gone at life (faded by scale). */
    static ItemDisplay pop(Ctx ctx, Location at, String model, Material fallback, Quaternionf rot, float s0, float s1, int grow, int life) {
        ItemDisplay d = ctx.track(Models.show(ctx, at, model, fallback, s0), life + 2);
        d.setTransformation(new Transformation(new Vector3f(), rot, new Vector3f(s0), new Quaternionf()));
        ctx.later(1, () -> Models.pose(d, new Vector3f(), rot, s1, grow));
        ctx.later(Math.max(2, life - 4), () -> Models.pose(d, new Vector3f(), rot, s1 * 0.02f, 4));
        return d;
    }

    /** A face-on billboard of a model (turns to the viewer: impact bursts). */
    static ItemDisplay facing(ItemDisplay d) {
        d.setBillboard(Display.Billboard.CENTER);
        return d;
    }

    /** Away from a to b on the ground plane, unit (or +z). */
    static Vector away(Location a, Location b) {
        Vector v = b.toVector().subtract(a.toVector()).setY(0);
        return v.lengthSquared() < 1e-6 ? new Vector(0, 0, 1) : v.normalize();
    }
}
