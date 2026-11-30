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
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * 화염술사 (pyro): a flame staff that spits embers, everything it touches catches fire.
 * <ul>
 *   <li>passive 불씨: every hit sets the target burning (the staff's head always smoulders: embers drift off it)</li>
 *   <li>active 화염구: a heavy fireball on a slight arc that bursts in a small area (knock-back, burning)</li>
 *   <li>ultimate 화염 고리: at once, a wall of fire rings the caster for a few seconds, following them: every enemy
 *       inside it burns each half second</li>
 * </ul>
 * Colour language: orange-red fire, white-hot cores, soot. The layers: a flare at the staff before every cast; embers
 * cooling from white to soot along every flight; a burst in steps (flash, ring of fire on the floor, chunks, smoke);
 * scorches and drifting embers after; the ring's moment a dome of heat over it.
 */
public final class Pyromancer extends Ability {

    private static final int FIRE = 0xFF7A2F, CORE = 0xFFE7A1, SOOT = 0x3A2A22;
    // materials, not block data: block data needs a running server (the content tests build abilities without one)
    private static final Material GLOW = Material.SHROOMLIGHT;

    private boolean gone;

    @Override
    public void end() {
        gone = true;
    }

    /** The passive, readable: the staff's head smoulders, embers drifting up off it. */
    @Override
    public void tick(long now) {
        if (now % 4 != 0) return;
        Player me = ctx.player();
        Location head = ToolsA.held(me, 2.05, 0.45, 0.25);
        ToolsA.fade(head, CORE, SOOT, 0.7f, 1, 0.06);
        if (now % 12 == 0) Fx.particle(head, Particle.SMALL_FLAME, 1, 0.04, 0.01);
    }

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.35f, 1.7f);
    }

    @Override
    public void bolt(Projectile shot) {
        Location tip = ctx.player().getEyeLocation().add(ctx.player().getEyeLocation().getDirection().multiply(0.7));
        ToolsA.fade(tip, CORE, FIRE, 0.9f, 3, 0.08);
        shot.look(at -> ctx.block(at, GLOW.createBlockData(), 0.18f, true)).spin(30)
                .trail(at -> {
                    Fx.particle(at, Particle.FLAME, 1, 0.02, 0.005);
                    ToolsA.fade(at, CORE, SOOT, 0.9f, 1, 0.04);
                })
                .onEnd(at -> {
                    Fx.particle(at, Particle.LAVA, 1, 0.05, 0);
                    Fx.particle(at, Particle.SMALL_FLAME, 6, 0.1, 0.03);
                    ToolsA.fade(at, FIRE, SOOT, 1.1f, 4, 0.12);
                });
    }

    @Override
    public void dealt(Hit hit) {
        LivingEntity t = hit.victim();
        t.setFireTicks(Math.max(t.getFireTicks(), p.ticks("burn_seconds")));
        if (hit.basic()) {
            Location at = Ctx.middle(t);
            Fx.particle(at, Particle.FLAME, 6, 0.15, 0.04);
            ToolsA.fade(at.clone().add(0, 0.3, 0), CORE, SOOT, 1f, 4, 0.2);
            Fx.sound(at, Sound.ITEM_FIRECHARGE_USE, 0.4f, 1.6f);
            Fx.sound(at, "pyro.burst", 0.25f, 1.7f);
        }
    }

    // ------------------------------------------------------------------------------------------
    // 화염구: a flare at the staff, a comet of fire, a real explosion
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection();
        Location tip = eye.clone().add(dir.clone().multiply(0.8));
        Palette pal = ctx.spec().palette();
        Sink s = VfxWorld.active(ctx);
        Fx.sound(eye, Sound.ENTITY_BLAZE_SHOOT, 1f, 0.7f);
        Fx.sound(eye, Sound.ITEM_FIRECHARGE_USE, 0.8f, 0.8f);
        Fx.sound(eye, "pyro.cast", 1f, 1f);
        cast(s, VfxWorld.v(tip), VfxWorld.v(dir), pal);
        BlockDisplay[] glow = new BlockDisplay[1];
        ctx.projectile(eye.clone().add(dir.clone().multiply(0.9)), dir)
                .speed(p.num("fireball_speed")).gravity(0.012).radius(0.55).range(34)
                .look(at -> {
                    glow[0] = ctx.block(at, GLOW.createBlockData(), 0.3f, true);
                    return Models.show(ctx, at, "ability_fx_fireball", Material.MAGMA_BLOCK, 1.1f);
                })
                .trail(at -> {
                    if (glow[0] != null && glow[0].isValid()) {
                        glow[0].teleport(at);
                        // the core flickers: a hair bigger, a hair smaller
                        float k = 0.26f + (ctx.now() % 3) * 0.04f;
                        glow[0].setTransformation(new Transformation(new Vector3f(-k / 2), new Quaternionf(), new Vector3f(k), new Quaternionf()));
                    }
                    fly(s, VfxWorld.v(at), VfxWorld.v(at.getDirection()), pal, ctx.now());
                    if (ctx.now() % 3 == 0) Fx.sound(at, Sound.BLOCK_FIRE_AMBIENT, 0.5f, 1.4f);
                })
                .onEnd(at -> {
                    if (glow[0] != null && glow[0].isValid()) glow[0].remove();
                    if (!gone) explode(s, at);
                })
                .launch();
        return Result.ok();
    }

    /** The staff's head flares as the ball leaves it: a white-hot flare, a ring of air thrown forward, flames. */
    static void cast(Sink s, V tip, V dir, Palette p) {
        Vfx.muzzle(s, tip, dir, p);
        Vfx.pulse(s, tip, dir, p, 0.9, 3);
        s.spawn(Kind.FLAME, tip, 8, 0.1, 0.05, 0);
    }

    /** One tick of the ball's flight: a comet's tail of embers cooling white to soot, flames licking, a wisp of smoke. */
    static void fly(Sink s, V at, V dir, Palette p, long now) {
        V back = at.add(dir.norm(), -0.4);
        for (int i = 0; i < 4; i++)
            s.trail(at.add(V.random(), 0.18), back.add(dir.norm(), -0.5 - 0.4 * i).add(V.random(), 0.3), i < 2 ? p.core() : p.body(), 3 + 2 * i);
        s.dust(back, p.core(), p.body(), 1.7f);
        s.dust(back.add(dir.norm(), -0.45).add(V.random(), 0.1), p.body(), p.edge(), 1.4f);
        s.spawn(Kind.FLAME, at, 2, 0.12, 0.02, 0);
        if (now % 2 == 0) s.fling(Kind.LARGE_SMOKE, back.add(dir.norm(), -0.6), new V(0, 0.03, 0), 0);
        if (now % 3 == 0) s.spawn(Kind.LAVA, at, 1, 0.08, 0, 0);
    }

    /** The burst: a fireball swelling out of a white flash, debris, smoke rolling up; a wave of fire over the floor after. */
    static void burst(Sink s, V at, V floor, double r, Palette p) {
        Vfx.explosion(s, at, p, r * 0.75);
        s.spawn(Kind.LAVA, at, 4, 0.3, 0, 0);
        if (floor != null) s.later(4, () -> Vfx.shockwave(s, floor, p, r + 0.6, 5));
    }

    private void explode(Sink s, Location at) {
        double r = p.num("fireball_radius");
        Location floor = ToolsA.floor(ctx, at.clone().add(0, 0.5, 0));
        boolean low = at.getY() - floor.getY() < r + 0.5;
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 1f, 1.35f);
        Fx.sound(at, Sound.ENTITY_BLAZE_HURT, 0.7f, 0.6f);
        Fx.sound(at, "pyro.burst", 1.3f, 1f);
        Fx.shakeAround(at, r + 3, ctx.others());
        burst(s, VfxWorld.v(at), low ? VfxWorld.v(floor) : null, r, ctx.spec().palette());
        for (LivingEntity t : ctx.enemiesNear(at, r + 0.6)) {
            double d = Ctx.middle(t).distance(at);
            double dmg = p.num("fireball_damage") * (d < r * 0.5 ? 1 : 0.7);
            ctx.damage(t, dmg, Hit.Kind.ACTIVE);
            Fx.hitStop(ctx, t, 2, t.getLocation().toVector().subtract(at.toVector()).setY(0).normalize().multiply(0.7).setY(0.38));
        }
    }

    // ------------------------------------------------------------------------------------------
    // 화염 고리: a ring of fire bursting up round the caster and following them
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        if (!gone) ring(p.num("ring_radius"), p.ticks("ring_seconds"));
        return Result.ok();
    }

    /** The moment: a wave of fire racing out to the ring, the ring erupting all round in jets of flame. */
    static void ringOpen(Sink s, V c, double r, Palette p) {
        Vfx.shockwave(s, c, p, r + 0.5, 5);
        s.later(3, () -> {
            for (int i = 0; i < 16; i++) {
                double a = Math.PI * 2 * i / 16;
                V at = c.add(new V(Math.cos(a), 0, Math.sin(a)), r).up(0.1);
                s.trail(at, at.up(2.4 + (i % 3) * 0.5), i % 2 == 0 ? p.core() : p.body(), 6);
                s.fling(Kind.FLAME, at, new V(0, 0.18 + (i % 3) * 0.04, 0), 0);
                if (i % 2 == 0) s.dust(at.up(0.6), p.core(), p.body(), 2f);
            }
        });
    }

    /** One tick of the wall: flames and embers streaming up off the ring as it turns, heat haze darkening above it. */
    static void ringTick(Sink s, V c, double r, Palette p, long age) {
        java.util.concurrent.ThreadLocalRandom rnd = java.util.concurrent.ThreadLocalRandom.current();
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2 * (i + rnd.nextDouble()) / 12 + age * 0.03;
            V at = c.add(new V(Math.cos(a), 0, Math.sin(a)), r).up(0.2);
            s.trail(at, at.up(rnd.nextDouble(1.6, 2.8)).add(V.random(), 0.15), i % 3 == 0 ? p.core() : p.body(), rnd.nextInt(6, 11));
            if (i % 3 == 0) s.fling(Kind.FLAME, at.up(rnd.nextDouble(0.1, 1.4)), new V(0, 0.04, 0), 0);
        }
        if (age % 3 == 0) {
            double a = rnd.nextDouble(Math.PI * 2);
            s.dust(c.add(new V(Math.cos(a), 0, Math.sin(a)), r).up(2.2), p.body(), p.edge(), 1.8f);
        }
    }

    /** The ring going out: smoke rising all round where it stood. */
    static void ringClose(Sink s, V c, double r, Palette p) {
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2 * i / 12;
            V at = c.add(new V(Math.cos(a), 0, Math.sin(a)), r).up(0.6);
            s.fling(Kind.LARGE_SMOKE, at, new V(0, 0.05, 0), 0);
            s.dust(at.up(0.5), p.edge(), 0x3a3a3a, 1.6f);
        }
    }

    private void ring(double r, int ticks) {
        Player me = ctx.player();
        Palette pal = ctx.spec().palette();
        Sink s = VfxWorld.ult(ctx);
        int n = 22;
        List<BlockDisplay> flames = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            BlockDisplay f = ctx.track(ctx.block(me.getLocation(), Material.FIRE.createBlockData(), 1.0f, true), ticks + 4);
            f.setTransformation(new Transformation(new Vector3f(-0.5f, 0, -0.5f), new Quaternionf(), new Vector3f(1.1f, 0.1f, 1.1f), new Quaternionf()));
            flames.add(f);
        }
        ctx.later(1, () -> {
            for (BlockDisplay f : flames) {
                if (!f.isValid()) continue;
                f.setInterpolationDelay(0);
                f.setInterpolationDuration(4);
                f.setTransformation(new Transformation(new Vector3f(-0.55f, 0, -0.55f), new Quaternionf(), new Vector3f(1.1f, 2.2f, 1.1f), new Quaternionf()));
            }
        });
        Location c0 = me.getLocation();
        Fx.sound(c0, Sound.ITEM_FIRECHARGE_USE, 1.2f, 0.6f);
        Fx.sound(c0, Sound.ENTITY_BLAZE_SHOOT, 1f, 0.6f);
        Fx.sound(c0, "pyro.ring", 1.6f, 1f);
        ringOpen(s, VfxWorld.v(c0), r, pal);
        double burn = p.num("ring_damage");
        ctx.area(Shape.circle(r + 0.5), () -> me.isValid() ? me.getLocation() : null)
                .duration(ticks).every(10)
                .draw((c, age) -> {
                    me.setFireTicks(0);
                    double spin = age * 0.03;
                    for (int i = 0; i < flames.size(); i++) {
                        double a = 2 * Math.PI * i / flames.size() + spin;
                        Location at = c.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r);
                        Location stand = ctx.standAt(at);
                        flames.get(i).teleport(stand != null ? stand : at);
                    }
                    if (age > 4) ringTick(s, VfxWorld.v(c), r, pal, age);
                    if (age % 8 == 0) Fx.sound(c, Sound.BLOCK_FIRE_AMBIENT, 1.2f, 0.8f);
                })
                .onTick((inside, i) -> {
                    // everyone inside the ring burns while it lasts: no throw, they stay in the fire
                    for (LivingEntity t : inside) {
                        ctx.damage(t, burn, Hit.Kind.ULTIMATE);
                        Vfx.tap(s, VfxWorld.v(Ctx.middle(t)), VfxWorld.v(t.getLocation().subtract(me.getLocation())).mul(-1), pal);
                        s.spawn(Kind.FLAME, VfxWorld.v(Ctx.middle(t)), 6, 0.25, 0.04, 0);
                        if (i % 2 == 0) Fx.sound(t.getLocation(), "pyro.burst", 0.5f, 1.4f);
                        t.setFireTicks(Math.max(t.getFireTicks(), p.ticks("burn_seconds")));
                    }
                })
                .onEnd(c -> {
                    for (BlockDisplay f : flames) if (f.isValid()) f.remove();
                    if (c == null || gone) return;
                    Fx.sound(c, Sound.BLOCK_FIRE_EXTINGUISH, 1f, 0.8f);
                    ringClose(s, VfxWorld.v(c), r, pal);
                })
                .start();
    }
}
