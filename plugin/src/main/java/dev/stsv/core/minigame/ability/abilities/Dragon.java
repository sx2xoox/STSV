package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoublePredicate;

/**
 * 용소환사 (dragon): a dragon-skull staff, a dragon whelp on the shoulder, and a great dragon on call.
 * <ul>
 *   <li>passive 용비늘: projectiles hurt them less</li>
 *   <li>active 새끼 용: the whelp on their shoulder rears up and breathes a cone of fire where they look for a second</li>
 *   <li>ultimate 용의 숨결: a strip across the arena is marked; a great green dragon rises over the arena's edge at one
 *       end, roars, and sweeps low along the strip breathing fire down on it, then climbs away and is gone</li>
 * </ul>
 * Colour language: dragon green, white-gold fire, smoke.
 */
public final class Dragon extends Ability {

    private static final int GREEN = 0x43A047, FIRE = 0xFFB347, PALE = 0xFFF1C1, SMOKE = 0x3B3F3A;
    /** Where the wings join the body (blocks at scale 1, in the dragon's own frame: x to its left, y up, z ahead). */
    private static final Vector3f SHOULDER = new Vector3f(0, 0.22f, 0.25f);
    /** How far ahead of the body's pivot its mouth is (blocks at scale 1). */
    private static final double MOUTH = 1.45;
    private static final float WHELP = 0.2f, GREAT = 3.2f;

    /** A dragon of the pack's three pieces (body, wings), posed together. */
    private final class Wyrm {
        final ItemDisplay body, left, right;
        final float scale;

        Wyrm(Location at, float scale) {
            this.scale = scale;
            body = Models.show(ctx, at, "ability_fx_dragon", Material.GREEN_CONCRETE, 0.01f);
            left = Models.show(ctx, at, "ability_fx_dragon_wing_l", Material.GREEN_STAINED_GLASS, 0.01f);
            right = Models.show(ctx, at, "ability_fx_dragon_wing_r", Material.GREEN_STAINED_GLASS, 0.01f);
        }

        void move(Location at, int ticks) {
            Models.glide(body, at, ticks);
            Models.glide(left, at, ticks);
            Models.glide(right, at, ticks);
        }

        /** Wings raised by flap radians, eased over ticks; size: this much of its scale. */
        void pose(double flap, float size, int ticks) {
            float s = scale * size;
            Vector3f sh = new Vector3f(SHOULDER).mul(s);
            Models.pose(body, new Vector3f(), new Quaternionf(), s, ticks);
            Models.pose(left, sh, new Quaternionf().rotateZ((float) -flap), s, ticks);
            Models.pose(right, sh, new Quaternionf().rotateZ((float) flap), s, ticks);
        }

        void remove() {
            body.remove();
            left.remove();
            right.remove();
        }
    }

    private Wyrm whelp;
    private long breathUntil = Long.MIN_VALUE, lastScale;

    // ------------------------------------------------------------------------------------------
    // The staff, the scales, the whelp on the shoulder
    // ------------------------------------------------------------------------------------------

    @Override
    public void start() {
        whelp = new Wyrm(perch(ctx.player()), WHELP);
        ctx.later(1, () -> whelp.pose(0.2, 1, 4));
    }

    @Override
    public void swing() {
        Fx.soundVaried(ctx.player().getLocation(), Sound.ENTITY_WOLF_GROWL, 0.3f, 0.55f);
    }

    @Override
    public void bolt(Projectile shot) {
        shot.look(at -> ctx.block(at, Material.LIME_STAINED_GLASS.createBlockData(), 0.22f, true)).spin(25)
                .trail(at -> {
                    Fx.dust(at, GREEN, 1f, 2, 0.05);
                    Fx.particle(at, Particle.SMALL_FLAME, 1, 0.03, 0.005);
                })
                .onEnd(at -> {
                    Fx.dust(at, GREEN, 1.1f, 6, 0.15);
                    Fx.particle(at, Particle.FLAME, 3, 0.08, 0.03);
                });
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.dust(at, GREEN, 1.2f, 6, 0.25);
        Fx.particle(at, Particle.FLAME, 4, 0.12, 0.03);
        Fx.sound(at, Sound.ENTITY_BLAZE_HURT, 0.35f, 1.7f);
    }

    @Override
    public void beforeTake(Hit hit) {
        if (!hit.projectile()) return;
        hit.multiply(1 - p.num("scale_guard") / 100.0);
        if (ctx.now() - lastScale > 6) {
            lastScale = ctx.now();
            Location at = Ctx.middle(ctx.player());
            Fx.dust(at, GREEN, 1.3f, 8, 0.4);
            Fx.sound(at, Sound.ITEM_ARMOR_EQUIP_TURTLE, 0.8f, 1.3f);
        }
    }

    /** The whelp's place: on the right shoulder, facing where its owner faces (looking down a little with them). */
    private static Location perch(Player me) {
        Location l = me.getLocation();
        double yaw = Math.toRadians(l.getYaw());
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        Location at = l.clone().add(right.multiply(0.48)).add(0, 1.62, 0);
        at.setYaw(l.getYaw());
        at.setPitch(Math.clamp(l.getPitch() * 0.5f, -25f, 25f));
        return at;
    }

    @Override
    public void tick(long now) {
        if (whelp == null) return;
        Player me = ctx.player();
        whelp.move(perch(me), 2);
        boolean breathing = now < breathUntil;
        if (now % 4 == 0) whelp.pose(breathing ? 0.6 * Math.sin(now * 0.9) + 0.2 : 0.25 * Math.sin(now * 0.12) + 0.1, breathing ? 1.25f : 1, 4);
    }

    @Override
    public void end() {
        if (whelp != null) whelp.remove();
        whelp = null;
    }

    // ------------------------------------------------------------------------------------------
    // 새끼 용: a cone of fire
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        int ticks = p.ticks("breath_seconds"), every = p.ticks("breath_every");
        breathUntil = ctx.now() + ticks;
        double half = p.num("breath_angle") / 2, len = p.num("breath_length"), dmg = p.num("breath_damage");
        Fx.sound(me.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.9f);
        Fx.sound(me.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.9f, 1.1f);
        ctx.repeat(ticks, 1, (task, i) -> {
            if (!me.isValid()) return;
            Vector dir = me.getEyeLocation().getDirection();
            Location mouth = perch(me).add(dir.clone().multiply(0.35));
            World w = mouth.getWorld();
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            for (int k = 0; k < 7; k++) {
                double a = Math.toRadians(rnd.nextDouble(-half, half)), up = rnd.nextDouble(-0.12, 0.12);
                Vector v = rotateY(dir.clone(), a).add(new Vector(0, up, 0)).normalize().multiply(rnd.nextDouble(0.35, 0.6));
                w.spawnParticle(k % 3 == 0 ? Particle.SMALL_FLAME : Particle.FLAME, mouth, 0, v.getX(), v.getY(), v.getZ(), 1);
            }
            if (i % 2 == 0) Fx.dust(mouth.clone().add(dir.clone().multiply(len * 0.5)), i % 4 == 0 ? FIRE : PALE, 1.4f, 2, 0.6);
            if (i % 5 == 0) Fx.sound(mouth, Sound.BLOCK_FIRE_AMBIENT, 1f, 1.4f);
            if (i % every != 0) return;
            Vector flat = dir.clone().setY(0);
            if (flat.lengthSquared() < 1e-6) return;
            for (LivingEntity t : ctx.enemiesIn(Shape.cone(flat, half, len), me.getLocation())) {
                ctx.damage(t, dmg, Hit.Kind.ACTIVE);
                t.setFireTicks(Math.max(t.getFireTicks(), 20));
                Fx.particle(Ctx.middle(t), Particle.FLAME, 6, 0.2, 0.04);
            }
        });
        return Result.ok();
    }

    private static Vector rotateY(Vector v, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new Vector(v.getX() * c - v.getZ() * s, v.getY(), v.getX() * s + v.getZ() * c);
    }

    // ------------------------------------------------------------------------------------------
    // 용의 숨결
    // ------------------------------------------------------------------------------------------

    /** How far from 0 along a line the inside goes on unbroken (step by step, at most max). Pure: tested. */
    static double reach(DoublePredicate inside, double max, double step) {
        double t = 0;
        while (t + step <= max && inside.test(t + step)) t += step;
        return t;
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Vector dir = me.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) return Result.fail("방향이 없음");
        Vector d = dir.normalize();
        Location through = Models.aimGround(ctx, p.num("breath_range"));
        if (through == null) through = Models.ground(ctx, me.getLocation(), 6);
        if (through == null) return Result.fail("용이 지날 곳이 없음");
        Location mid = through;
        double max = p.num("breath_span");
        double back = reach(t -> ctx.host().inArena(mid.clone().subtract(d.clone().multiply(t)).add(0, 1, 0)), max, 1);
        double fwd = reach(t -> ctx.host().inArena(mid.clone().add(d.clone().multiply(t)).add(0, 1, 0)), max, 1);
        double len = back + fwd;
        if (len < 8) return Result.fail("용이 지날 곳이 없음");
        Location start = mid.clone().subtract(d.clone().multiply(back));
        start.setDirection(d);
        start.setPitch(0);
        double half = p.num("breath_width") / 2;
        int warn = p.ticks("breath_warning");
        Shape strip = Shape.line(d, len, half);
        // the dragon climbs into view over the edge while the strip fills, roaring
        Location rise = start.clone().subtract(d.clone().multiply(10)).add(0, -2, 0);
        Location hover = start.clone().subtract(d.clone().multiply(3)).add(0, p.num("fly_height"), 0);
        Wyrm w = new Wyrm(rise, GREAT);
        ctx.telegraph(strip, start, warn).then(() -> pass(start, d, len, strip, w));
        ctx.later(1, () -> {
            w.pose(0.7, 1, 6);
            w.move(hover, warn - 2);
        });
        ctx.repeat(warn / 3, 3, (task, i) -> w.pose(i % 2 == 0 ? -0.35 : 0.75, 1, 3));
        Fx.sound(start, Sound.ENTITY_ENDER_DRAGON_GROWL, 2.5f, 0.8f);
        Fx.sound(me.getLocation(), Sound.ENTITY_ENDER_DRAGON_AMBIENT, 1.2f, 0.9f);
        ctx.later(warn / 2, () -> Fx.sound(hover, Sound.ENTITY_ENDER_DRAGON_FLAP, 2.5f, 0.7f));
        return Result.ok();
    }

    private void pass(Location start, Vector d, double len, Shape strip, Wyrm w) {
        int ticks = p.ticks("breath_pass_seconds");
        double height = p.num("fly_height"), dmg = p.num("breath_ult_damage");
        int burn = p.ticks("breath_burn_seconds");
        Location from = start.clone().subtract(d.clone().multiply(3)).add(0, height, 0);
        double total = len + 3 + MOUTH * GREAT + 4;
        Set<UUID> struck = new HashSet<>();
        Fx.sound(from, Sound.ENTITY_ENDER_DRAGON_SHOOT, 2.5f, 0.6f);
        ctx.repeat(ticks, 1, (task, i) -> {
            double f = (i + 1.0) / ticks;
            Location body = from.clone().add(d.clone().multiply(total * f)).add(0, -0.8 * Math.sin(Math.PI * f), 0);
            w.move(body, 1);
            if (i % 3 == 0) w.pose(i % 6 == 0 ? 0.55 : -0.2, 1, 3);
            Location mouth = body.clone().add(d.clone().multiply(MOUTH * GREAT)).add(0, -0.4, 0);
            double along = mouth.toVector().subtract(start.toVector()).dot(d);
            if (along < -1 || along > len + 1) return;
            // the breath: a sheet of fire pouring from the mouth down onto the strip
            World world = mouth.getWorld();
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            for (int k = 0; k < 10; k++) {
                Vector v = d.clone().multiply(0.25).add(new Vector(rnd.nextDouble(-0.18, 0.18), -0.55, rnd.nextDouble(-0.18, 0.18)));
                world.spawnParticle(k % 4 == 0 ? Particle.SMALL_FLAME : Particle.FLAME, mouth, 0, v.getX(), v.getY(), v.getZ(), 1);
            }
            Location ground = start.clone().add(d.clone().multiply(Math.clamp(along, 0, len))).add(0, 0.3, 0);
            Fx.dust(ground, FIRE, 2f, 4, 0.9);
            Fx.dust(ground, PALE, 1.2f, 2, 0.6);
            Fx.particle(ground, Particle.LAVA, 1, 0.5, 0);
            Fx.particle(ground, Particle.LARGE_SMOKE, 1, 0.6, 0.02);
            if (i % 3 == 0) Fx.sound(ground, Sound.ENTITY_BLAZE_SHOOT, 1.4f, 0.6f);
            if (i % 4 == 0) Fx.shakeAround(ground, 6, ctx.audience());
            for (LivingEntity t : ctx.enemiesIn(strip, start)) {
                double te = t.getLocation().toVector().subtract(start.toVector()).dot(d);
                if (te > along + 0.5 || !struck.add(t.getUniqueId())) continue;
                ctx.damage(t, dmg, Hit.Kind.ULTIMATE);
                t.setFireTicks(Math.max(t.getFireTicks(), burn));
                Fx.hitStop(ctx, t, 3, d.clone().multiply(0.5).setY(0.35));
                Fx.particle(Ctx.middle(t), Particle.FLASH, 1, 0, 0, FIRE);
                Fx.particle(Ctx.middle(t), Particle.FLAME, 20, 0.3, 0.08);
                Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_HURT_ON_FIRE, 1f, 0.8f);
            }
        }).then(() -> {
            // it climbs away and is gone; the strip smoulders a moment
            Location away = from.clone().add(d.clone().multiply(total + 10)).add(0, 9, 0);
            w.move(away, 14);
            w.pose(0.6, 0.05f, 14);
            Fx.sound(away, Sound.ENTITY_ENDER_DRAGON_FLAP, 2f, 0.6f);
            ctx.later(15, w::remove);
            ctx.repeat(10, 3, (t, k) -> {
                for (double s = ThreadLocalRandom.current().nextDouble(1.5); s <= len; s += 1.5)
                    Fx.particle(start.clone().add(d.clone().multiply(s)).add(0, 0.2, 0), k % 2 == 0 ? Particle.SMALL_FLAME : Particle.SMOKE, 1, 0.5, 0.01);
            });
            Fx.dust(start.clone().add(d.clone().multiply(len / 2)).add(0, 0.4, 0), SMOKE, 2f, 12, len * 0.15);
        });
    }
}
