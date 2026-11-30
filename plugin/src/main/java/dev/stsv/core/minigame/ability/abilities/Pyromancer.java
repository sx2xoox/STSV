package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Run;
import dev.stsv.core.minigame.ability.kit.stage.Tint;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;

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
 * Colour language: orange-red fire, white-hot cores, soot. The skills are drawn with the stage (display sprites: kit/stage):
 * a star at the staff before every cast; a comet with a long tail; a burst in steps (flash, ball of fire, shell, ring on
 * the floor, rubble, smoke); the ring a wall of leaping tongues riding on the caster. Particles are only embers.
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
        Cast cast = ctx.cast(Limits.Tier.ACTIVE);
        Fx.sound(eye, Sound.ENTITY_BLAZE_SHOOT, 1f, 0.7f);
        Fx.sound(eye, Sound.ITEM_FIRECHARGE_USE, 0.8f, 0.8f);
        Fx.sound(eye, "pyro.cast", 1f, 1f);
        cast.play(Place.look(VfxWorld.v(tip), VfxWorld.v(dir)), castLook(pal));
        Fx.particle(tip, Particle.FLAME, 6, 0.1, 0.05);
        double speed = p.num("fireball_speed");
        ctx.projectile(eye.clone().add(dir.clone().multiply(0.9)), dir)
                .speed(speed).gravity(0.012).radius(0.55).range(34)
                .look(at -> Models.show(ctx, at, "ability_fx_fireball", Material.MAGMA_BLOCK, 1.1f))
                .ride(cast, comet(pal, (int) Math.ceil(34 / speed) + 2))
                .trail(at -> {
                    Fx.particle(at, Particle.FLAME, 1, 0.12, 0.02);
                    if (ctx.now() % 3 == 0) {
                        Fx.particle(at, Particle.LAVA, 1, 0.08, 0);
                        Fx.sound(at, Sound.BLOCK_FIRE_AMBIENT, 0.5f, 1.4f);
                    }
                })
                .onEnd(at -> {
                    if (!gone) explode(cast, at);
                })
                .launch();
        return Result.ok();
    }

    /** The staff's head flares as the ball leaves it (origin: the tip, +z along the aim): a white-hot star, two rings thrown forward. */
    static List<Sprite> castLook(Palette p) {
        return List.of(Looks.flash(p, new V(0, 0, 0), 1.9, 1), Looks.ring("shock", p, new V(0, 0, 0.3), Turn.none(), 0.15, 0.8, 4).rank(1),
                Looks.ring("ring", p, new V(0, 0, 0.9), Turn.none(), 0.1, 0.5, 4).at(1).rank(2));
    }

    /** The ball in flight (rides on it, +z along its flight) for life ticks: a white-hot heart that throbs, a long tail of fire, a turning ring of heat. */
    static List<Sprite> comet(Palette p, int life) {
        List<Sprite> out = new ArrayList<>();
        Pose heart = Pose.of(0, 0, 0, Turn.none(), 1.25);
        Sprite glow = Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0).from(heart.scaled(0.4)).to(heart, 2);
        for (int t = 2; t < life; t += 4) glow.to(heart.scaled(1.22), 2).to(heart, 2);
        out.add(glow);
        Pose tail = Pose.of(0, 0, -2.3, Turn.x(90), 0.75, 4.6, 0.75);
        out.add(Sprite.fx("streak").tint(Tint.of(p)).rank(0).from(tail.scaled(1, 0.1, 1).at(0, 0, -0.3)).to(tail, 4).hold(life));
        Pose thin = Pose.of(0, 0, -3.2, Turn.x(90), 0.3, 6.4, 0.3);
        out.add(Sprite.fx("streak").tint(Tint.hot(p)).rank(1).from(thin.scaled(1, 0.1, 1).at(0, 0, -0.3)).to(thin, 5).hold(life));
        Pose ring = Pose.of(0, 0, -0.5, Turn.none(), 1.7);
        Sprite heat = Sprite.fx("swirl").tint(Tint.of(p)).rank(2).from(ring.scaled(0.3));
        for (int t = 0, a = 0; t < life; t += 3) heat.to(ring.turn(Turn.z(a += 110)), 3);
        out.add(heat);
        return out;
    }

    private void explode(Cast cast, Location at) {
        double r = p.num("fireball_radius");
        Location floor = ToolsA.floor(ctx, at.clone().add(0, 0.5, 0));
        double drop = at.getY() - floor.getY();
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 1f, 1.35f);
        Fx.sound(at, Sound.ENTITY_BLAZE_HURT, 0.7f, 0.6f);
        Fx.sound(at, "pyro.burst", 1.3f, 1f);
        Fx.shakeAround(at, r + 3, ctx.others());
        cast.play(Place.at(VfxWorld.v(at)), Looks.explosion(ctx.spec().palette(), r, drop < r + 0.5 ? drop : -1, ctx.now()));
        Fx.particle(at, Particle.LAVA, 4, 0.3, 0);
        Fx.particle(at, Particle.FLAME, 10, 0.4, 0.08);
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

    /** Tongues of the wall. */
    static final int TONGUES = 16;

    /**
     * The wall of fire (rides on the caster's feet) for ticks: a wave racing out to the ring, the ring burning on the
     * floor and slowly turning, tongues of flame all round it leaping and sinking each in its own rhythm, taller ones
     * between them; at the end they sink and smoke rolls up.
     */
    static List<Sprite> wall(Palette p, double r, int ticks, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r + 0.4, 5));
        out.add(Looks.flash(p, new V(0, 1.0, 0), 3.2, 2));
        java.util.Random rnd = new java.util.Random(seed);
        Pose floor = Pose.of(0, 0.08, 0, Turn.floor(), r * 2 / 0.86);
        Sprite ring = Sprite.fx("ring").tint(Tint.hot(p)).rank(0).at(3).from(floor.scaled(0.9));
        Sprite inner = Sprite.fx("swirl").tint(Tint.of(p)).rank(1).at(4).from(Pose.of(0, 0.1, 0, Turn.floor(), r * 1.2));
        for (int t = 0, a = 0; t < ticks - 4; t += 4) {
            ring.to(floor.scaled(t % 8 == 0 ? 1.03 : 0.99), 4);
            inner.to(Pose.of(0, 0.1, 0, Turn.of(Turn.y(a += 60), Turn.floor()), r * 1.5), 4);
        }
        out.add(ring.gone(3));
        out.add(inner.gone(3));
        for (int i = 0; i < TONGUES; i++) {
            double a = Math.PI * 2 * i / TONGUES, x = Math.cos(a) * r, z = Math.sin(a) * r;
            boolean tall = i % 2 == 0;
            double w = tall ? 2.3 : 1.7, h = tall ? 3.2 : 2.1;
            Quaternionf q = Turn.y(Math.toDegrees(-a) + rnd.nextInt(4) * 45);
            Sprite s = Sprite.fx(tall ? "pillar" : "flame").tint(tall ? Tint.of(p) : Tint.hot(p)).rank(tall ? 0 : 1).at(3 + i % 3)
                    .from(Pose.of(x, 0.1, z, q, w, 0.2, w)).to(Pose.of(x, h * 0.62, z, q, w, h * 1.25, w), 3);
            int left = ticks - 8 - i % 3;
            while (left > 0) {
                int n = Math.min(left, 3 + rnd.nextInt(3));
                double k = 0.7 + 0.5 * rnd.nextDouble();
                s.to(Pose.of(x, h * k / 2, z, q, w * (1.1 - 0.2 * rnd.nextDouble()), h * k, w), n);
                left -= n;
            }
            out.add(s.recolor(Tint.cool(p)).to(Pose.of(x, 0.1, z, q, w * 0.5, 0.2, w * 0.5), 4));
        }
        for (int i = 0; i < 6; i++) {
            double a = Math.PI * 2 * (i + 0.5) / 6;
            out.addAll(Looks.smoke(Tint.SMOKE, new V(Math.cos(a) * r, 0.8, Math.sin(a) * r), 1, 0.4, 1.5, ticks - 3, seed + i));
        }
        return out;
    }

    private void ring(double r, int ticks) {
        Player me = ctx.player();
        Palette pal = ctx.spec().palette();
        Location c0 = me.getLocation();
        Fx.sound(c0, Sound.ITEM_FIRECHARGE_USE, 1.2f, 0.6f);
        Fx.sound(c0, Sound.ENTITY_BLAZE_SHOOT, 1f, 0.6f);
        Fx.sound(c0, "pyro.ring", 1.6f, 1f);
        Run wall = ctx.cast(Limits.Tier.ULTIMATE).follow(() -> me.isValid() && !gone ? Place.at(VfxWorld.v(me.getLocation())) : null, wall(pal, r, ticks, ctx.now()));
        double burn = p.num("ring_damage");
        ctx.area(Shape.circle(r + 0.5), () -> me.isValid() ? me.getLocation() : null)
                .duration(ticks).every(10)
                .draw((c, age) -> {
                    me.setFireTicks(0);
                    // garnish: a few embers off the wall
                    double a = age * 0.9;
                    Fx.particle(c.clone().add(Math.cos(a) * r, 0.4 + (age % 5) * 0.4, Math.sin(a) * r), Particle.FLAME, 2, 0.15, 0.03);
                    if (age % 8 == 0) Fx.sound(c, Sound.BLOCK_FIRE_AMBIENT, 1.2f, 0.8f);
                })
                .onTick((inside, i) -> {
                    // everyone inside the ring burns while it lasts: no throw, they stay in the fire
                    for (LivingEntity t : inside) {
                        ctx.damage(t, burn, Hit.Kind.ULTIMATE);
                        ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(Ctx.middle(t))), List.of(Looks.flash(pal, new V(0, 0, 0), 1.3, 0)));
                        Fx.particle(Ctx.middle(t), Particle.FLAME, 6, 0.25, 0.04);
                        if (i % 2 == 0) Fx.sound(t.getLocation(), "pyro.burst", 0.5f, 1.4f);
                        t.setFireTicks(Math.max(t.getFireTicks(), p.ticks("burn_seconds")));
                    }
                })
                .onEnd(c -> {
                    if (c == null || gone) {
                        wall.fade(3);
                        return;
                    }
                    Fx.sound(c, Sound.BLOCK_FIRE_EXTINGUISH, 1f, 0.8f);
                })
                .start();
    }
}
