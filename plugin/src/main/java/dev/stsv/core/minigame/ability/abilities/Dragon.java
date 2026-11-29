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
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.List;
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
 * Colour language: dragon green, white-gold fire, smoke. Its own sounds: dragon.roar, .snarl (the whelp), .breath, .flap.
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
    private ToolsE fx;
    /** The storm the great dragon brings for the players near: dusk and rain, only for them, only while it passes. */
    private static final long DUSK = 13800;

    private ToolsE fx() {
        if (fx == null) fx = new ToolsE(ctx);
        return fx;
    }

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
        // the whelp spits it: a flare at its mouth as the ember leaves
        Location mouth = perch(ctx.player()).add(ctx.player().getEyeLocation().getDirection().multiply(0.35));
        Fx.particle(mouth, Particle.SMALL_FLAME, 3, 0.04, 0.03);
        Fx.dust(mouth, PALE, 0.7f, 2, 0.05);
        shot.look(at -> ctx.block(at, Material.LIME_STAINED_GLASS.createBlockData(), 0.22f, true)).spin(25)
                .trail(at -> {
                    Fx.dust(at, GREEN, 1f, 2, 0.05);
                    Fx.particle(at, Particle.SMALL_FLAME, 1, 0.03, 0.005);
                    ToolsE.fade(at, FIRE, SMOKE, 0.8f, 1, 0.05);
                })
                .onEnd(at -> {
                    Fx.dust(at, GREEN, 1.1f, 6, 0.15);
                    Fx.particle(at, Particle.FLAME, 3, 0.08, 0.03);
                    Fx.particle(at, Particle.SMOKE, 2, 0.08, 0.02);
                });
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.particle(at, Particle.FLASH, 1, 0, 0, FIRE);
        Fx.dust(at, GREEN, 1.2f, 6, 0.25);
        Fx.particle(at, Particle.FLAME, 4, 0.12, 0.03);
        ctx.later(2, () -> ToolsE.fade(at, FIRE, SMOKE, 1f, 4, 0.25));
        Fx.sound(at, Sound.ENTITY_BLAZE_HURT, 0.35f, 1.7f);
        Fx.sound(at, "dragon.snarl", 0.25f, 1.5f);
    }

    @Override
    public void beforeTake(Hit hit) {
        if (!hit.projectile()) return;
        hit.multiply(1 - p.num("scale_guard") / 100.0);
        if (ctx.now() - lastScale > 6) {
            lastScale = ctx.now();
            Location at = Ctx.middle(ctx.player());
            Fx.dust(at, GREEN, 1.3f, 8, 0.4);
            // the scales flare where it struck: a shell of green light round the body for a blink
            for (int k = 0; k < 3; k++) Fx.ring(at.clone().add(0, -0.6 + k * 0.6, 0), 0.55 - Math.abs(k - 1) * 0.12, 12, k == 1 ? PALE : GREEN, 0.8f);
            Fx.particle(at, Particle.ENCHANTED_HIT, 6, 0.35, 0.1);
            Fx.sound(at, Sound.ITEM_ARMOR_EQUIP_TURTLE, 0.8f, 1.3f);
            Fx.sound(at, Sound.BLOCK_DEEPSLATE_TILES_HIT, 0.8f, 1.4f);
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
        // the whelp breathes: a wisp of smoke from its nose now and then; the scales catch the light
        if (!breathing && now % 40 == 0) {
            Location nose = perch(me).add(me.getLocation().getDirection().setY(0).multiply(0.3)).add(0, 0.05, 0);
            Fx.particle(nose, Particle.SMOKE, 2, 0.02, 0.01);
            Fx.particle(nose, Particle.SMALL_FLAME, 1, 0.02, 0.005);
        }
        if (now % 30 == 15) Fx.dust(Ctx.middle(me).add(0, ThreadLocalRandom.current().nextDouble(-0.5, 0.5), 0), GREEN, 0.6f, 1, 0.3);
    }

    @Override
    public void end() {
        if (whelp != null) whelp.remove();
        whelp = null;
        if (fx != null) fx.restore();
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
        Fx.sound(me.getLocation(), "dragon.snarl", 1f, 1f);
        Fx.sound(me.getLocation(), "dragon.breath", 0.9f, 1.25f);
        Fx.sound(me.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.9f);
        Fx.sound(me.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.9f, 1.1f);
        // the whelp rears: a flash in its jaws, sparks off it
        Location jaws = perch(me).add(me.getEyeLocation().getDirection().multiply(0.35));
        Fx.particle(jaws, Particle.FLASH, 1, 0, 0, FIRE);
        Fx.particle(jaws, Particle.LAVA, 2, 0.05, 0);
        boolean[] scorched = {false};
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
            // the far edge of the fire: smoke rolling off it, white-gold cooling to grey
            if (i % 2 == 1) ToolsE.fade(mouth.clone().add(dir.clone().multiply(len * 0.8)), PALE, SMOKE, 1.6f, 3, 0.8);
            if (i % 5 == 0) Fx.sound(mouth, Sound.BLOCK_FIRE_AMBIENT, 1f, 1.4f);
            // where the fire meets the floor it chars it (once a breath)
            if (!scorched[0] && i >= ticks / 2) {
                Location g = Models.ground(ctx, me.getLocation().add(dir.clone().setY(0).normalize().multiply(len * 0.6)), 3);
                if (g != null) {
                    scorched[0] = true;
                    fx().decal(g, "ability_fx_dragon_scorch", Material.BLACK_CONCRETE, 2.6f, 50);
                    ctx.repeat(10, 4, (t2, k2) -> Fx.particle(g.clone().add(0, 0.2, 0), Particle.SMALL_FLAME, 2, 0.8, 0.01));
                }
            }
            if (i % every != 0) return;
            Vector flat = dir.clone().setY(0);
            if (flat.lengthSquared() < 1e-6) return;
            for (LivingEntity t : ctx.enemiesIn(Shape.cone(flat, half, len), me.getLocation())) {
                ctx.damage(t, dmg, Hit.Kind.ACTIVE);
                t.setFireTicks(Math.max(t.getFireTicks(), 20));
                Fx.particle(Ctx.middle(t), Particle.FLAME, 6, 0.2, 0.04);
                Fx.dust(Ctx.middle(t), PALE, 1f, 2, 0.25);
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
        ctx.repeat(warn / 3, 3, (task, i) -> {
            w.pose(i % 2 == 0 ? -0.35 : 0.75, 1, 3);
            // each downstroke: a gust of dust rolling out over the ground under it
            if (i % 2 == 1) {
                Location under = Models.ground(ctx, w.body.getLocation(), 14);
                if (under != null) {
                    Fx.ring(under.clone().add(0, 0.2, 0), 2.5, 18, SMOKE, 1.4f);
                    ToolsE.crack(under, 10, 1.5);
                    Fx.particle(under.clone().add(0, 0.3, 0), Particle.CLOUD, 6, 1.2, 0.06);
                }
                Fx.sound(w.body.getLocation(), "dragon.flap", 1.8f, 0.9f);
            }
        });
        Fx.sound(start, "dragon.roar", 2.6f, 0.95f);
        Fx.sound(me.getLocation(), "dragon.roar", 1.2f, 1f);
        Fx.sound(start, Sound.ENTITY_ENDER_DRAGON_GROWL, 2.5f, 0.8f);
        Fx.sound(me.getLocation(), Sound.ENTITY_ENDER_DRAGON_AMBIENT, 1.2f, 0.9f);
        ctx.later(warn / 2, () -> Fx.sound(hover, Sound.ENTITY_ENDER_DRAGON_FLAP, 2.5f, 0.7f));
        // the signature: a storm for the players near the strip (dusk and rain, only for them, only while it passes),
        // the card on their screens, the caster's staff skull blazing green
        Location centre = start.clone().add(d.clone().multiply(len / 2));
        List<Player> near = fx().near(centre, len / 2 + 14);
        if (!near.contains(me)) near.add(me);
        fx().sky(near, DUSK, WeatherType.DOWNFALL, warn + p.ticks("breath_pass_seconds") + 26);
        fx().cue(near);
        Location staff = me.getEyeLocation().add(me.getEyeLocation().getDirection().multiply(0.8)).add(0, 0.5, 0);
        Fx.particle(staff, Particle.FLASH, 1, 0, 0, GREEN);
        ToolsE.helix(me.getLocation(), 1.1, 2.6, 16, 0, GREEN, FIRE, 1f);
        // the strip stirs before the fire: heat shimmer and embers lifting off it
        ctx.repeat(warn / 3, 3, (task, i) -> {
            for (double t = ThreadLocalRandom.current().nextDouble(2); t <= len; t += 2.5) {
                Location at = start.clone().add(d.clone().multiply(t)).add(0, 0.25, 0);
                Fx.particle(at, Particle.SMALL_FLAME, 1, half * 0.5, 0.02);
                if (i % 2 == 0) ToolsE.fade(at.clone().add(0, 0.4, 0), FIRE, SMOKE, 0.9f, 1, half * 0.4);
            }
        });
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
        Fx.sound(from, "dragon.roar", 2.4f, 1.1f);
        Fx.sound(start, "dragon.breath", 2.2f, 0.85f);
        double[] lastMark = {-99};
        ctx.repeat(ticks, 1, (task, i) -> {
            double f = (i + 1.0) / ticks;
            Location body = from.clone().add(d.clone().multiply(total * f)).add(0, -0.8 * Math.sin(Math.PI * f), 0);
            w.move(body, 1);
            if (i % 3 == 0) w.pose(i % 6 == 0 ? 0.55 : -0.2, 1, 3);
            if (i % 6 == 0) Fx.sound(body, "dragon.flap", 1.6f, 0.8f);
            if (i % 20 == 10) Fx.sound(body, "dragon.breath", 2f, 0.8f);
            // its shadow racing along the ground under it
            Location shade = Models.ground(ctx, body, 16);
            if (shade != null) Fx.dust(shade.clone().add(0, 0.12, 0), SMOKE, 2.4f, 6, 1.1);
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
            ToolsE.fade(ground.clone().add(0, 0.8, 0), PALE, SMOKE, 2f, 3, 0.9);
            if (i % 3 == 0) Fx.sound(ground, Sound.ENTITY_BLAZE_SHOOT, 1.4f, 0.6f);
            if (i % 4 == 0) Fx.shakeAround(ground, 6, ctx.audience());
            // the fire lights the ground as it rolls on; every few blocks the floor bursts and is left charred
            if (i % 3 == 0) fx().light(ground.clone().add(0, 0.8, 0), 15, 8);
            double here = Math.clamp(along, 0, len);
            if (here - lastMark[0] >= 4) {
                lastMark[0] = here;
                Location g = Models.ground(ctx, ground, 3);
                if (g != null) {
                    fx().decal(g, "ability_fx_dragon_scorch", Material.BLACK_CONCRETE, (float) (p.num("breath_width") * 1.1), 70);
                    fx().debris(g, 2, 1, 18);
                    fx().wave(g, "ability_fx_ring_jade", p.num("breath_width") * 0.9, 5, FIRE);
                }
            }
            for (LivingEntity t : ctx.enemiesIn(strip, start)) {
                double te = t.getLocation().toVector().subtract(start.toVector()).dot(d);
                if (te > along + 0.5 || !struck.add(t.getUniqueId())) continue;
                ctx.damage(t, dmg, Hit.Kind.ULTIMATE);
                t.setFireTicks(Math.max(t.getFireTicks(), burn));
                Fx.hitStop(ctx, t, 4, d.clone().multiply(0.5).setY(0.35));
                Fx.sound(t.getLocation(), "dragon.breath", 0.9f, 1.3f);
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
            Fx.sound(away, "dragon.roar", 1.6f, 1.2f);
            ctx.later(15, w::remove);
            ctx.repeat(10, 3, (t, k) -> {
                for (double s = ThreadLocalRandom.current().nextDouble(1.5); s <= len; s += 1.5)
                    Fx.particle(start.clone().add(d.clone().multiply(s)).add(0, 0.2, 0), k % 2 == 0 ? Particle.SMALL_FLAME : Particle.SMOKE, 1, 0.5, 0.01);
            });
            Fx.dust(start.clone().add(d.clone().multiply(len / 2)).add(0, 0.4, 0), SMOKE, 2f, 12, len * 0.15);
        });
    }
}
