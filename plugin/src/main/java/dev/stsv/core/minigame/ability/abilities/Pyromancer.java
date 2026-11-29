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
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 화염술사 (pyro): a flame staff that spits embers, everything it touches catches fire.
 * <ul>
 *   <li>passive 불씨: every hit sets the target burning (the staff's head always smoulders: embers drift off it)</li>
 *   <li>active 화염구: a heavy fireball on a slight arc that bursts in a small area (knock-back, burning)</li>
 *   <li>ultimate 화염 고리: after a short warning, a wall of fire rings the caster for a few seconds, following them:
 *       touching it burns and throws enemies out, standing inside it with them singes</li>
 * </ul>
 * Colour language: orange-red fire, white-hot cores, soot. The layers: a flare at the staff before every cast; embers
 * cooling from white to soot along every flight; a burst in steps (flash, ring of fire on the floor, chunks, smoke);
 * scorches and drifting embers after; the ring's moment a dome of heat over it.
 */
public final class Pyromancer extends Ability {

    private static final int FIRE = 0xFF7A2F, CORE = 0xFFE7A1, SOOT = 0x3A2A22;
    // materials, not block data: block data needs a running server (the content tests build abilities without one)
    private static final Material SCORCH = Material.BLACK_CONCRETE_POWDER, GLOW = Material.SHROOMLIGHT;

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
    // 화염구: the flare, the flight, the burst in steps, the scorch
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection();
        Location tip = eye.clone().add(dir.clone().multiply(0.8));
        // the wind-up: the staff's head flares (a white-hot point, a ring of flame round it) as the ball leaves it
        Fx.sound(eye, Sound.ENTITY_BLAZE_SHOOT, 1f, 0.7f);
        Fx.sound(eye, Sound.ITEM_FIRECHARGE_USE, 0.8f, 0.8f);
        Fx.sound(eye, "pyro.cast", 1f, 1f);
        Fx.particle(tip, Particle.FLAME, 12, 0.12, 0.06);
        ToolsA.fade(tip, CORE, FIRE, 1.4f, 8, 0.15);
        ToolsA.flash(ctx, tip, GLOW.createBlockData(), 0.5f, 3);
        Fx.ring(tip, 0.55, 10, FIRE, 1f);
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
                        float s = 0.26f + (ctx.now() % 3) * 0.04f;
                        glow[0].setTransformation(new Transformation(new Vector3f(-s / 2), new Quaternionf(), new Vector3f(s), new Quaternionf()));
                    }
                    Vector back = at.getDirection().multiply(-0.5);
                    Fx.particle(at, Particle.FLAME, 4, 0.12, 0.02);
                    Fx.particle(at.clone().add(back), Particle.LARGE_SMOKE, 1, 0.1, 0.01);
                    ToolsA.fade(at.clone().add(back), CORE, SOOT, 1.6f, 3, 0.18);
                    if (ctx.now() % 2 == 0) Fx.particle(at, Particle.LAVA, 1, 0.08, 0);
                    if (ctx.now() % 3 == 0) Fx.sound(at, Sound.BLOCK_FIRE_AMBIENT, 0.5f, 1.4f);
                })
                .onEnd(at -> {
                    if (glow[0] != null && glow[0].isValid()) glow[0].remove();
                    if (!gone) explode(at);
                })
                .launch();
        return Result.ok();
    }

    private void explode(Location at) {
        double r = p.num("fireball_radius");
        Location floor = ToolsA.floor(ctx, at.clone().add(0, 0.5, 0));
        boolean low = at.getY() - floor.getY() < r + 0.5;
        BlockData ground = ToolsA.floorData(floor);
        // t0: the flash, the bang
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 1f, 1.35f);
        Fx.sound(at, Sound.ENTITY_BLAZE_HURT, 0.7f, 0.6f);
        Fx.sound(at, "pyro.burst", 1.3f, 1f);
        Fx.particle(at, Particle.EXPLOSION, 1, 0, 0);
        Fx.particle(at, Particle.FLASH, 1, 0, 0, FIRE);
        ToolsA.flash(ctx, at, GLOW.createBlockData(), (float) r * 0.9f, 4);
        Fx.particle(at, Particle.FLAME, 40, r * 0.3, 0.12);
        Fx.particle(at, Particle.LAVA, 8, 0.4, 0);
        Fx.shakeAround(at, r + 3, ctx.audience());
        // the burst: a sphere of fire swelling and gone; a ring of fire racing out over the floor
        BlockDisplay ball = ctx.track(ctx.block(at, Material.ORANGE_STAINED_GLASS.createBlockData(), 0.6f, true), 10);
        ctx.later(1, () -> grow(ball, (float) r * 1.6f, 5));
        if (low) {
            ToolsA.wave(ctx, floor, "ability_fx_ring_fire", Material.ORANGE_CARPET, r + 0.6, 5);
            ToolsA.crumbs(floor.clone().add(0, 0.2, 0), ground, 24, r * 0.4, 0.1);
            ToolsA.debris(ctx, floor, ground, 3, 1.1);
        }
        for (LivingEntity t : ctx.enemiesNear(at, r + 0.6)) {
            double d = Ctx.middle(t).distance(at);
            double dmg = p.num("fireball_damage") * (d < r * 0.5 ? 1 : 0.7);
            ctx.damage(t, dmg, Hit.Kind.ACTIVE);
            Fx.hitStop(ctx, t, 2, t.getLocation().toVector().subtract(at.toVector()).setY(0).normalize().multiply(0.7).setY(0.38));
        }
        // t2..t6: embers flying out and cooling, then the smoke climbing
        ctx.later(2, () -> ToolsA.fade(at, CORE, SOOT, 1.8f, 18, r * 0.45));
        ctx.later(4, () -> {
            Fx.dust(at, SOOT, 2.2f, 16, r * 0.35);
            Fx.particle(at.clone().add(0, 0.4, 0), Particle.CAMPFIRE_COSY_SMOKE, 6, r * 0.25, 0.02);
        });
        // after: a scorch on the floor, embers drifting off it for a couple of seconds
        if (low) {
            ToolsA.blot(ctx, floor, SCORCH.createBlockData(), r * 0.8, 3, 70, false);
            ToolsA.linger(ctx, floor, r * 0.8, 0.4, 50, 3, 2, m -> {
                ToolsA.fade(m, FIRE, SOOT, 0.8f, 1, 0.02);
                if (ThreadLocalRandom.current().nextInt(4) == 0) Fx.particle(m, Particle.SMALL_FLAME, 1, 0.02, 0.01);
            });
        }
    }

    private static void grow(BlockDisplay d, float size, int ticks) {
        if (!d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(new Vector3f(-size / 2, -size / 2, -size / 2), new Quaternionf(), new Vector3f(size), new Quaternionf()));
    }

    // ------------------------------------------------------------------------------------------
    // 화염 고리: the warning swirl, the wall rising, the heat dome, the ring of scorches after
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        double r = p.num("ring_radius");
        int ticks = p.ticks("ring_seconds"), warn = p.ticks("ring_warning");
        Fx.sound(me.getLocation(), Sound.ENTITY_BLAZE_AMBIENT, 1.2f, 0.5f);
        Fx.sound(me.getLocation(), Sound.ITEM_FIRECHARGE_USE, 1f, 0.5f);
        Fx.sound(me.getLocation(), "pyro.cast", 1.2f, 0.7f);
        // the wind-up: flame spirals up round the caster, tighter and faster, the staff white-hot
        ctx.repeat(warn, 1, (task, i) -> {
            if (!me.isValid()) return;
            double k = (double) i / Math.max(1, warn);
            for (int j = 0; j < 3; j++) {
                double a = i * (0.35 + k * 0.4) + j * Math.PI * 2 / 3;
                double rr = 1.4 - k * 0.6;
                Location at = me.getLocation().add(Math.cos(a) * rr, 0.2 + k * 2 + j * 0.15, Math.sin(a) * rr);
                Fx.particle(at, Particle.FLAME, 1, 0.02, 0.01);
                ToolsA.fade(at, CORE, FIRE, 1f, 1, 0.02);
            }
        });
        ctx.telegraph(Shape.ring(r - 1, r + 1), me.getLocation(), warn).then(() -> {
            if (!gone) ring(r, ticks);
        });
        return Result.ok();
    }

    private void ring(double r, int ticks) {
        Player me = ctx.player();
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
                f.setInterpolationDuration(6);
                f.setTransformation(new Transformation(new Vector3f(-0.55f, 0, -0.55f), new Quaternionf(), new Vector3f(1.1f, 2.2f, 1.1f), new Quaternionf()));
            }
        });
        Location c0 = me.getLocation();
        // the moment: the wall bursts up, a wave of fire, heat closing over the ring, the card on every screen in it
        Fx.sound(c0, Sound.ITEM_FIRECHARGE_USE, 1.2f, 0.6f);
        Fx.sound(c0, Sound.ENTITY_GHAST_SHOOT, 0.8f, 0.6f);
        Fx.sound(c0, "pyro.ring", 1.6f, 1f);
        Fx.shockwave(c0.clone().add(0, 0.1, 0), r, FIRE);
        ToolsA.wave(ctx, c0, "ability_fx_ring_fire", Material.ORANGE_CARPET, r + 0.5, 6);
        ToolsA.flash(ctx, Ctx.middle(me), GLOW.createBlockData(), 1.6f, 4);
        ToolsA.dome(ctx, c0, r + 0.8, FIRE, CORE, 14);
        ToolsA.cue(ctx, c0, r + 3);
        ToolsA.stillness(ctx, c0, r + 1.2, 2);
        Fx.shakeAround(c0, r + 3, ctx.audience());
        double wallDamage = p.num("ring_damage"), innerDamage = p.num("ring_inner_damage");
        ctx.area(Shape.circle(r + 1), () -> me.isValid() ? me.getLocation() : null)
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
                    if (age % 2 == 0) for (int i = 0; i < 10; i++) {
                        double a = Math.random() * Math.PI * 2;
                        Location at = c.clone().add(Math.cos(a) * r, 0.2 + Math.random() * 2, Math.sin(a) * r);
                        Fx.particle(at, Particle.FLAME, 1, 0.05, 0.02);
                        if (i % 3 == 0) Fx.dust(at, CORE, 1.2f, 1, 0.05);
                        if (i % 5 == 0) ToolsA.fade(at.clone().add(0, 0.8, 0), FIRE, SOOT, 1.4f, 1, 0.1);
                    }
                    // the heat on the caster: a white-hot shimmer at the staff
                    if (age % 3 == 0) ToolsA.fade(ToolsA.held(me, 2.05, 0.45, 0.25), CORE, FIRE, 1.1f, 2, 0.08);
                    if (age % 8 == 0) Fx.sound(c, Sound.BLOCK_FIRE_AMBIENT, 1.2f, 0.8f);
                })
                .onTick((inside, i) -> {
                    Location c = me.getLocation();
                    for (LivingEntity t : inside) {
                        double d = Math.hypot(t.getLocation().getX() - c.getX(), t.getLocation().getZ() - c.getZ());
                        if (d >= r - 1.2) {
                            ctx.damage(t, wallDamage, Hit.Kind.ULTIMATE);
                            ctx.knock(t, c, 0.75, 0.35);
                            Fx.particle(Ctx.middle(t), Particle.FLAME, 14, 0.25, 0.06);
                            ToolsA.fade(Ctx.middle(t), CORE, SOOT, 1.4f, 6, 0.3);
                            Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_HURT_ON_FIRE, 0.8f, 1f);
                            Fx.sound(t.getLocation(), "pyro.burst", 0.6f, 1.4f);
                        } else {
                            ctx.damage(t, innerDamage, Hit.Kind.ULTIMATE);
                        }
                        t.setFireTicks(Math.max(t.getFireTicks(), p.ticks("burn_seconds")));
                    }
                })
                .onEnd(c -> {
                    for (BlockDisplay f : flames) if (f.isValid()) f.remove();
                    if (c == null || gone) return;
                    Fx.particle(c.clone().add(0, 1, 0), Particle.LARGE_SMOKE, 30, r * 0.4, 0.02);
                    Fx.sound(c, Sound.BLOCK_FIRE_EXTINGUISH, 1f, 0.8f);
                    // the ring burnt into the floor, smoking for a while; the caster still glowing
                    for (int i = 0; i < 8; i++) {
                        double a = Math.PI * 2 * i / 8;
                        Location at = ToolsA.floor(ctx, c.clone().add(Math.cos(a) * r, 1, Math.sin(a) * r));
                        ToolsA.decal(ctx, at, SCORCH.createBlockData(), 1.3f, 60, false);
                    }
                    ToolsA.linger(ctx, c, r + 0.3, 0.3, 40, 4, 3, m -> Fx.particle(m, Particle.SMOKE, 1, 0.05, 0.01));
                    ToolsA.aura(ctx, FIRE, 30);
                })
                .start();
    }
}
