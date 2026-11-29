package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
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
 *   <li>passive 불씨: every hit sets the target burning</li>
 *   <li>active 화염구: a heavy fireball on a slight arc that bursts in a small area (knock-back, burning)</li>
 *   <li>ultimate 화염 고리: after a short warning, a wall of fire rings the caster for a few seconds, following them:
 *       touching it burns and throws enemies out, standing inside it with them singes</li>
 * </ul>
 * Colour language: orange-red fire, white-hot cores, soot.
 */
public final class Pyromancer extends Ability {

    private static final int FIRE = 0xFF7A2F, CORE = 0xFFE7A1, SOOT = 0x3A2A22;

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.35f, 1.7f);
    }

    @Override
    public void bolt(Projectile shot) {
        shot.look(at -> ctx.block(at, Material.SHROOMLIGHT.createBlockData(), 0.18f, true)).spin(30)
                .trail(at -> {
                    Fx.particle(at, Particle.FLAME, 1, 0.02, 0.005);
                    Fx.dust(at, FIRE, 0.9f, 1, 0.03);
                })
                .onEnd(at -> {
                    Fx.particle(at, Particle.LAVA, 1, 0.05, 0);
                    Fx.particle(at, Particle.SMALL_FLAME, 6, 0.1, 0.03);
                });
    }

    @Override
    public void dealt(Hit hit) {
        LivingEntity t = hit.victim();
        t.setFireTicks(Math.max(t.getFireTicks(), p.ticks("burn_seconds")));
        if (hit.basic()) {
            Location at = Ctx.middle(t);
            Fx.particle(at, Particle.FLAME, 6, 0.15, 0.04);
            Fx.sound(at, Sound.ITEM_FIRECHARGE_USE, 0.4f, 1.6f);
        }
    }

    @Override
    public Result active() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection();
        // the wind-up: the staff's head flares for a moment before the ball leaves it
        Fx.sound(eye, Sound.ENTITY_BLAZE_SHOOT, 1f, 0.7f);
        Fx.sound(eye, Sound.ITEM_FIRECHARGE_USE, 0.8f, 0.8f);
        Fx.particle(eye.clone().add(dir.clone().multiply(0.8)), Particle.FLAME, 12, 0.12, 0.06);
        BlockDisplay[] glow = new BlockDisplay[1];
        ctx.projectile(eye.clone().add(dir.clone().multiply(0.9)), dir)
                .speed(p.num("fireball_speed")).gravity(0.012).radius(0.55).range(34)
                .look(at -> {
                    BlockDisplay core = ctx.block(at, Material.MAGMA_BLOCK.createBlockData(), 0.55f, true);
                    glow[0] = ctx.block(at, Material.SHROOMLIGHT.createBlockData(), 0.3f, true);
                    return core;
                }).spin(24)
                .trail(at -> {
                    if (glow[0] != null && glow[0].isValid()) glow[0].teleport(at);
                    Fx.particle(at, Particle.FLAME, 4, 0.12, 0.02);
                    Fx.particle(at, Particle.LARGE_SMOKE, 1, 0.1, 0.01);
                    Fx.dust(at, FIRE, 1.6f, 2, 0.15);
                    if (ctx.now() % 3 == 0) Fx.sound(at, Sound.BLOCK_FIRE_AMBIENT, 0.5f, 1.4f);
                })
                .onEnd(at -> {
                    if (glow[0] != null && glow[0].isValid()) glow[0].remove();
                    explode(at);
                })
                .launch();
        return Result.ok();
    }

    private void explode(Location at) {
        double r = p.num("fireball_radius");
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 1f, 1.35f);
        Fx.sound(at, Sound.ENTITY_BLAZE_HURT, 0.7f, 0.6f);
        Fx.particle(at, Particle.EXPLOSION, 1, 0, 0);
        Fx.particle(at, Particle.FLASH, 1, 0, 0, FIRE);
        Fx.particle(at, Particle.FLAME, 40, r * 0.3, 0.12);
        Fx.particle(at, Particle.LAVA, 8, 0.4, 0);
        Fx.dust(at, SOOT, 2.2f, 16, r * 0.35);
        Fx.shockwave(at.clone().add(0, -0.4, 0), r, FIRE);
        Fx.shakeAround(at, r + 3, ctx.audience());
        // the burst: a sphere of fire swelling and gone
        BlockDisplay ball = ctx.track(ctx.block(at, Material.ORANGE_STAINED_GLASS.createBlockData(), 0.6f, true), 10);
        ctx.later(1, () -> grow(ball, (float) r * 1.6f, 5));
        for (LivingEntity t : ctx.enemiesNear(at, r + 0.6)) {
            double d = Ctx.middle(t).distance(at);
            double dmg = p.num("fireball_damage") * (d < r * 0.5 ? 1 : 0.7);
            ctx.damage(t, dmg, Hit.Kind.ACTIVE);
            Fx.hitStop(ctx, t, 2, t.getLocation().toVector().subtract(at.toVector()).setY(0).normalize().multiply(0.7).setY(0.38));
        }
    }

    private static void grow(BlockDisplay d, float size, int ticks) {
        if (!d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(new Vector3f(-size / 2, -size / 2, -size / 2), new Quaternionf(), new Vector3f(size), new Quaternionf()));
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        double r = p.num("ring_radius");
        int ticks = p.ticks("ring_seconds");
        Fx.sound(me.getLocation(), Sound.ENTITY_BLAZE_AMBIENT, 1.2f, 0.5f);
        Fx.sound(me.getLocation(), Sound.ITEM_FIRECHARGE_USE, 1f, 0.5f);
        ctx.telegraph(Shape.ring(r - 1, r + 1), me.getLocation(), p.ticks("ring_warning")).then(() -> ring(r, ticks));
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
        Fx.sound(me.getLocation(), Sound.ITEM_FIRECHARGE_USE, 1.2f, 0.6f);
        Fx.sound(me.getLocation(), Sound.ENTITY_GHAST_SHOOT, 0.8f, 0.6f);
        Fx.shockwave(me.getLocation().add(0, 0.1, 0), r, FIRE);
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
                    }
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
                            Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_HURT_ON_FIRE, 0.8f, 1f);
                        } else {
                            ctx.damage(t, innerDamage, Hit.Kind.ULTIMATE);
                        }
                        t.setFireTicks(Math.max(t.getFireTicks(), p.ticks("burn_seconds")));
                    }
                })
                .onEnd(c -> {
                    for (BlockDisplay f : flames) if (f.isValid()) f.remove();
                    if (c != null) {
                        Fx.particle(c.clone().add(0, 1, 0), Particle.LARGE_SMOKE, 30, r * 0.4, 0.02);
                        Fx.sound(c, Sound.BLOCK_FIRE_EXTINGUISH, 1f, 0.8f);
                    }
                })
                .start();
    }
}
