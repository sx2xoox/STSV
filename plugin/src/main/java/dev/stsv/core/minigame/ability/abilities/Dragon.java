package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoublePredicate;

/**
 * 용소환사 (dragon): a dragon-skull staff, a dragon whelp on the shoulder, and a great dragon on call.
 * <ul>
 *   <li>passive 용비늘: projectiles hurt them less</li>
 *   <li>active 새끼 용: the whelp on their shoulder rears up and breathes a cone of fire where they look for a second</li>
 *   <li>ultimate 용의 숨결: at once a great green dragon is over the summoner's shoulders, roaring, and breathes a wide
 *       cone of fire where they look for a couple of seconds, then is gone</li>
 * </ul>
 * Colour language: dragon green, white-gold fire, smoke. Its own sounds: dragon.roar, .snarl (the whelp), .breath, .flap.
 */
public final class Dragon extends Ability {

    private static final int GREEN = 0x43A047, FIRE = 0xFFB347, PALE = 0xFFF1C1, SMOKE = 0x3B3F3A;
    /** Where the wings join the body (blocks at scale 1, in the dragon's own frame: x to its left, y up, z ahead). */
    private static final Vector3f SHOULDER = new Vector3f(0, 0.22f, 0.25f);
    /** How far ahead of the body's pivot its mouth is (blocks at scale 1). */
    private static final double MOUTH = 1.45;
    private static final float WHELP = 0.2f, GREAT = 1.7f;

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
            // the scales flare where it struck: a shell of green light round the body for a blink
            Vfx.dome(VfxWorld.active(ctx), VfxWorld.v(at), ctx.spec().palette(), 0.8, 6, true);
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
        Sink s = VfxWorld.active(ctx);
        Palette pal = ctx.spec().palette();
        Vfx.pulse(s, VfxWorld.v(jaws), VfxWorld.v(me.getEyeLocation().getDirection()), pal, 0.8, 3);
        s.spawn(Kind.FLASH, VfxWorld.v(jaws), 1, 0, 0, pal.body());
        boolean[] scorched = {false};
        ctx.repeat(ticks, 1, (task, i) -> {
            if (!me.isValid()) return;
            Vector dir = me.getEyeLocation().getDirection();
            Location mouth = perch(me).add(dir.clone().multiply(0.35));
            fire(s, VfxWorld.v(mouth), VfxWorld.v(dir), pal, len, Math.toRadians(half), 4);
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
                scorch(s, VfxWorld.v(Ctx.middle(t)), VfxWorld.v(mouth), pal);
            }
        });
        return Result.ok();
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
        int ticks = p.ticks("ult_seconds"), every = p.ticks("ult_every");
        double half = p.num("ult_angle") / 2, len = p.num("ult_length"), dmg = p.num("ult_damage");
        int burn = p.ticks("ult_burn_seconds");
        Wyrm w = new Wyrm(over(me), GREAT);
        ctx.later(1, () -> w.pose(0.7, 1, 3));
        Sink s = VfxWorld.ult(ctx);
        Palette pal = ctx.spec().palette();
        Vfx.shockwave(s, VfxWorld.v(me.getLocation()), pal, 4, 5);     // the downbeat of its wings as it comes
        Fx.sound(me.getLocation(), "dragon.roar", 2f, 1f);
        Fx.sound(me.getLocation(), "dragon.breath", 1.6f, 0.9f);
        Fx.sound(me.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.4f, 0.9f);
        ctx.repeat(ticks, 1, (task, i) -> {
            if (!me.isValid()) return;
            w.move(over(me), 1);
            if (i % 4 == 0) w.pose(i % 8 == 0 ? 0.6 : 0.1, 1, 4);
            if (i % 8 == 0) Fx.sound(me.getLocation(), "dragon.flap", 1.2f, 0.9f);
            Vector dir = me.getEyeLocation().getDirection();
            Location mouth = over(me).add(dir.clone().setY(0).normalize().multiply(MOUTH * GREAT)).add(0, -0.3, 0);
            fire(s, VfxWorld.v(mouth), VfxWorld.v(dir).up(-0.12), pal, len, Math.toRadians(half), 8);
            if (i % 5 == 0) Fx.sound(mouth, Sound.ENTITY_BLAZE_SHOOT, 1.2f, 0.6f);
            if (i % every != 0) return;
            Vector flat = dir.clone().setY(0);
            if (flat.lengthSquared() < 1e-6) return;
            for (LivingEntity t : ctx.enemiesIn(Shape.cone(flat, half, len), me.getLocation())) {
                ctx.damage(t, dmg, Hit.Kind.ULTIMATE);
                t.setFireTicks(Math.max(t.getFireTicks(), burn));
                scorch(s, VfxWorld.v(Ctx.middle(t)), VfxWorld.v(mouth), pal);
            }
        }).then(() -> {
            w.pose(0.6, 0.05f, 8);
            Fx.particle(over(me), Particle.LARGE_SMOKE, 12, 0.8, 0.02);
            ctx.later(9, w::remove);
        });
        return Result.ok();
    }

    /** The great dragon's place: just behind and over the summoner, facing where they face. */
    private static Location over(Player me) {
        Location l = me.getLocation();
        Vector back = l.getDirection().setY(0);
        if (back.lengthSquared() < 1e-6) back = new Vector(0, 0, 1);
        Location at = l.clone().subtract(back.normalize().multiply(1.2)).add(0, 2.6, 0);
        at.setPitch(0);
        return at;
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: drawn through a sink, so a test draws them as the match does)
    // ------------------------------------------------------------------------------------------

    /** One tick of fire out of a mouth along dir: the breath cone (squashed a little, as the cone that hurts is flat), and flames. */
    static void fire(Sink s, V mouth, V dir, Palette p, double len, double half, int flames) {
        Vfx.breath(s, mouth, dir, p, len, half * 0.75, 1);
        for (int k = 0; k < flames; k++) {
            double a = (Math.random() * 2 - 1) * half, c = Math.cos(a), sn = Math.sin(a);
            V v = new V(dir.x() * c - dir.z() * sn, dir.y() + (Math.random() - 0.6) * 0.2, dir.x() * sn + dir.z() * c).norm();
            s.fling(k % 3 == 0 ? Kind.SMALL_FLAME : Kind.FLAME, mouth, v.mul(0.4 + Math.random() * 0.4), 0);
        }
    }

    /** Someone caught in the fire: it catches on them. */
    static void scorch(Sink s, V mid, V mouth, Palette p) {
        Vfx.tap(s, mid, mouth, p);
        s.spawn(Kind.FLAME, mid, 4, 0.25, 0.04, 0);
    }
}
