package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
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
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 흡혈귀 (vampire): a thin blood-red rapier; every wound feeds its holder, and you can watch it go.
 * <ul>
 *   <li>passive 흡혈: part of all damage dealt comes back as health (red motes drift from the wound to the vampire)</li>
 *   <li>active 박쥐 떼: a swarm of bats bursts out and carries the vampire forward a few blocks; foes in the way are
 *       cut and their screens go dark for a moment</li>
 *   <li>ultimate 피의 밤: after a short warning a crimson circle spreads round the vampire and follows them: inside,
 *       foes are drained every half second (streams of red into the vampire) and the night closes in on them. The way
 *       out is plain: the ring's edge</li>
 * </ul>
 * Colour language: deep crimson, black, a pale moon white. Red motes, never gore. Pack: ability_fx_moon; sounds
 * vampire.swarm / drain / night.
 */
public final class Vampire extends Ability {

    private static final int BLOOD = 0xB71C1C, DARK = 0x2A0A0E, MOON = 0xF3E9E9, BRIGHT = 0xFF5252;

    private long lastSip = Long.MIN_VALUE;

    /** What 흡혈 returns (pure): the share (percent) of what landed. */
    static double drain(double dealt, double percent) {
        return Math.max(0, dealt) * percent / 100.0;
    }

    // ------------------------------------------------------------------------------------------
    // The rapier and the thirst
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.4f, 1.6f);
        Fx.sound(me.getLocation(), Sound.ITEM_TRIDENT_THROW, 0.2f, 1.9f);
    }

    @Override
    public void dealt(Hit hit) {
        LivingEntity t = hit.victim();
        Location at = Ctx.middle(t);
        double back = drain(hit.amount(), p.num("drain_percent"));
        if (back > 0) {
            ctx.heal(back);
            motes(at, 3);
            if (ctx.now() - lastSip >= 8) {
                lastSip = ctx.now();
                MindCues.sound(ctx.player().getLocation(), "vampire.drain", 0.6f, 1.1f, null, 0, 0);
            }
        }
        if (hit.basic()) {
            Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.4f, 1.9f);
            Fx.sound(at, Sound.BLOCK_HONEY_BLOCK_HIT, 0.6f, 0.7f);
            Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.4f, 1.3f);
            MindCues.fade(at, BRIGHT, DARK, 1.1f, 7, 0.2);
            Fx.particle(at, Particle.CRIT, 4, 0.2, 0.15);
            Fx.particle(at, Particle.DAMAGE_INDICATOR, 2, 0.15, 0.05);
        }
    }

    /** Red motes from a wound drifting into the vampire's chest. */
    private void motes(Location from, int n) {
        drink(VfxWorld.active(ctx), VfxWorld.v(from), VfxWorld.v(Ctx.middle(ctx.player())), ctx.spec().palette(), n);
    }

    /** 흡혈 shows: a slow crimson pulse at the vampire's chest, a heartbeat you can see. */
    @Override
    public void tick(long now) {
        if (now % 20 != 0 && now % 20 != 5) return;
        Location chest = Ctx.middle(ctx.player());
        MindCues.fade(chest, BRIGHT, DARK, now % 20 == 0 ? 0.9f : 0.6f, 3, 0.25);
    }

    private void dark(LivingEntity t, int ticks) {
        if (t instanceof Player tp) tp.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, ticks, 0, true, false, false));
    }

    // ------------------------------------------------------------------------------------------
    // 박쥐 떼
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Vector f = me.getEyeLocation().getDirection().setY(0);
        if (f.lengthSquared() < 1e-6) return Result.fail("갈 곳이 없음");
        f.normalize();
        int dashTicks = 5;
        double speed = p.num("dash_distance") / dashTicks;
        Location start = me.getLocation();
        int swarm = 7;     // the bats are wisps of dark, never bodies: nothing to swing at by mistake
        MindCues.sound(start, "vampire.swarm", 1.2f, 1f, Sound.ENTITY_BAT_TAKEOFF, 1.3f, 0.8f);
        Fx.sound(start, Sound.ENTITY_PHANTOM_FLAP, 1f, 1.4f);
        // the kick-off: a burst of bats and smoke, a dark ring off the floor
        Sink s = VfxWorld.active(ctx);
        Palette pal = ctx.spec().palette();
        takeoff(s, VfxWorld.v(start), pal);
        Set<UUID> cut = new HashSet<>();
        ctx.repeat(dashTicks, 1, (task, i) -> {
            if (!me.isValid()) return;
            ctx.dash(f.clone().multiply(speed).setY(0.08));
            Location c = me.getLocation();
            swarm(s, VfxWorld.v(c), VfxWorld.v(f), swarm, i, pal);
            if (i % 2 == 0) Fx.soundVaried(c, Sound.ENTITY_BAT_AMBIENT, 0.8f, 1.2f);
            for (LivingEntity t : ctx.enemiesNear(c.clone().add(0, 1, 0), p.num("dash_width"))) {
                if (!cut.add(t.getUniqueId())) continue;
                ctx.damage(t, p.num("dash_damage"), Hit.Kind.ACTIVE);
                dark(t, p.ticks("dash_dark_seconds"));
                Location at = Ctx.middle(t);
                Fx.sound(at, Sound.ENTITY_BAT_HURT, 1f, 0.7f);
                Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.3f);
                Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.8f, 0.8f);
                Vfx.strike(s, VfxWorld.v(at), VfxWorld.v(c).up(1), pal, 1);
                Fx.hitStop(ctx, t, 2, f.clone().multiply(0.35).setY(0.2));
                if (t instanceof Player tp) ctx.host().flash(tp, "<#b71c1c>박쥐 떼", 900);
            }
        }).then(() -> {
            if (me.isValid()) {
                me.setVelocity(me.getVelocity().multiply(0.35));
                Location end = me.getLocation();
                Vfx.dash(s, VfxWorld.v(start), VfxWorld.v(end), pal, 1.8);
                scatter(s, VfxWorld.v(end), pal);
            }
        });
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // 피의 밤
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        double r = p.num("night_radius");
        Location c = me.getLocation();
        MindCues.sound(c, "vampire.night", 1.4f, 1f, Sound.ENTITY_WARDEN_HEARTBEAT, 1.5f, 0.8f);
        Fx.sound(c, Sound.AMBIENT_CAVE, 1f, 0.6f);
        night(r);
        return Result.ok();
    }

    private void night(double r) {
        Player me = ctx.player();
        if (!me.isValid()) return;
        Fx.sound(me.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 0.9f, 1.4f);
        Fx.sound(me.getLocation(), Sound.ENTITY_PHANTOM_SWOOP, 1.2f, 0.6f);
        Sink s = VfxWorld.ult(ctx);
        Palette pal = ctx.spec().palette();
        nightfall(s, VfxWorld.v(me.getLocation()), pal, r);
        double each = p.num("night_damage");
        int darkTicks = p.ticks("night_dark_seconds");
        int nightTicks = p.ticks("night_seconds");
        // the signature: a blood moon rises over the vampire and rides with them for the whole night
        ItemDisplay moon = MindCues.facing(ctx, me.getLocation().add(0, 4.2, 0), "ability_fx_moon", Material.REDSTONE_BLOCK, 0.01f, nightTicks + 12);
        ctx.later(1, () -> Models.pose(moon, new Vector3f(), new Quaternionf(), 2.4f, 8));
        MindCues.follow(ctx, moon, me, 2.4, nightTicks);
        ctx.later(nightTicks, () -> MindCues.vanish(ctx, moon, 10));
        ctx.area(Shape.circle(r), () -> me.isValid() ? me.getLocation() : null)
                .duration(p.ticks("night_seconds")).every(10)
                .draw((center, age) -> {
                    night(s, VfxWorld.v(center), pal, r, age);
                    if (age % 20 == 0) Fx.sound(center, Sound.ENTITY_WARDEN_HEARTBEAT, 1.2f, 1f);
                })
                .onTick((inside, i) -> {
                    for (LivingEntity t : inside) {
                        if (!ctx.isEnemy(t)) continue;
                        double before = t.getHealth();
                        ctx.damage(t, each, Hit.Kind.ULTIMATE);
                        double took = Math.max(0, before - (t.isValid() ? t.getHealth() : 0));
                        ctx.heal(took > 0 ? took : each);
                        dark(t, darkTicks);
                        Location at = Ctx.middle(t);
                        drink(s, VfxWorld.v(at), VfxWorld.v(Ctx.middle(me)), pal, 8);
                        Vfx.strike(s, VfxWorld.v(at), VfxWorld.v(Ctx.middle(me)), pal, 0.8);
                        Fx.sound(at, Sound.ENTITY_GENERIC_DRINK, 0.6f, 0.6f);
                        if (t instanceof Player tp && i % 2 == 0) ctx.host().flash(tp, "<#b71c1c><b>피의 밤</b> <gray>· 그에게서 멀어져라", 1100);
                    }
                })
                .onEnd(center -> {
                    if (center == null) return;
                    Fx.sound(center, Sound.ENTITY_BAT_TAKEOFF, 1f, 0.6f);
                    dawn(s, VfxWorld.v(center), pal, r);
                    if (me.isValid()) Vfx.aura(s, () -> me.isValid() ? VfxWorld.v(me.getLocation()) : null, pal, 1.9, 30);
                })
                .start();
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: drawn through a sink, so a test draws them as the match does)
    // ------------------------------------------------------------------------------------------

    /** Blood drawn out of a wound into the vampire's chest: n motes arcing over in a few ticks, the brightest first. */
    static void drink(Sink s, V from, V to, Palette p, int n) {
        for (int i = 0; i < n; i++) {
            V a = from.add(V.random(), 0.25), mid = a.lerp(to, 0.5).up(0.5).add(V.random(), 0.3);
            int col = i % 3 == 0 ? p.core() : p.body();
            s.trail(a, mid, col, 3);
            s.later(3, () -> s.trail(mid, to.add(V.random(), 0.1), col, 3));
        }
    }

    /** 박쥐 떼 sets off: bats and smoke bursting off them, a dark ring off the floor. */
    static void takeoff(Sink s, V feet, Palette p) {
        Vfx.pulse(s, feet.up(0.15), V.UP, p, 1.8, 4);
        s.crumbs(feet, 10, 0.4, p.edge());
        for (int i = 0; i < 6; i++) s.fling(Kind.LARGE_SMOKE, feet.up(1), V.random().mul(0.08), 0);
        s.spawn(Kind.SMOKE, feet.up(1.2), 8, 0.4, 0.1, 0);
    }

    /** The swarm round the dashing body (tick i): n bats wheeling, each a dark body and a flick of wing. */
    static void swarm(Sink s, V feet, V f, int n, int i, Palette p) {
        for (int k = 0; k < n; k++) {
            double a = i * 0.9 + k * Math.PI * 2 / n;
            V b = feet.add(new V(Math.cos(a) * 0.9, 0.7 + (k % 3) * 0.45, Math.sin(a) * 0.9)).add(f, 0.5);
            s.dust(b, p.edge(), p.edge(), 1.4f);
            V wing = new V(-Math.sin(a), 0.3, Math.cos(a));
            s.trail(b.add(wing, -0.25), b.add(wing, 0.25).add(f, -0.6), k % 2 == 0 ? p.body() : p.edge(), 3);
        }
        s.fling(Kind.SMOKE, feet.up(1), f.mul(-0.15), 0);
    }

    /** The swarm breaks up where the dash ends: bats scattering up and away. */
    static void scatter(Sink s, V feet, Palette p) {
        for (int i = 0; i < 10; i++) {
            V d = V.random();
            V o = feet.up(1.2).add(d, 0.3);
            s.trail(o, o.add(new V(d.x(), Math.abs(d.y()) + 0.6, d.z()), 1.8), i % 3 == 0 ? p.body() : p.edge(), 8);
        }
        s.spawn(Kind.SMOKE, feet.up(1), 8, 0.35, 0.03, 0);
    }

    /** 피의 밤 falls: a wave of crimson over the floor, a ring at the waist. */
    static void nightfall(Sink s, V feet, Palette p, double r) {
        s.spawn(Kind.FLASH, feet.up(1), 1, 0, 0, p.body());
        Vfx.shockwave(s, feet, p, r, 8);
        s.later(1, () -> Vfx.pulse(s, feet.up(1), V.UP, p, r * 0.5, 5));
    }

    /** The night round c (radius r) at age: blood motes rising out of the ground inside it, its edge drawn by motes rising off it. */
    static void night(Sink s, V c, Palette p, double r, long age) {
        if (age % 2 == 0) for (int i = 0; i < 5; i++) {
            double a = Math.random() * Math.PI * 2, d = Math.sqrt(Math.random()) * r;
            V o = c.add(new V(Math.cos(a) * d, 0.1, Math.sin(a) * d));
            s.trail(o, o.up(1.2 + Math.random()), i % 3 == 0 ? p.body() : p.edge(), 12);
        }
        if (age % 4 == 0) for (int i = 0; i < 18; i++) {
            double a = Math.PI * 2 * i / 18 + age * 0.05;
            V o = c.add(new V(Math.cos(a) * r, 0.1, Math.sin(a) * r));
            s.trail(o, o.up(0.9), i % 2 == 0 ? p.body() : p.edge(), 8);
        }
        if (age % 10 == 0) for (int i = 0; i < 3; i++) s.dust(c.up(4.2).add(V.random(), 0.6), p.body(), p.edge(), 1.6f);
    }

    /** The night lifts: a cloud of bats bursting up out of it. */
    static void dawn(Sink s, V c, Palette p, double r) {
        for (int i = 0; i < 24; i++) {
            V o = c.add(V.random().flat(), r * Math.sqrt(Math.random())).up(0.5);
            s.trail(o, o.up(2.5).add(V.random(), 1), i % 3 == 0 ? p.body() : p.edge(), 10);
        }
        for (int i = 0; i < 6; i++) s.fling(Kind.LARGE_SMOKE, c.add(V.random().flat(), r * 0.5).up(0.6), new V(0, 0.05, 0), 0);
    }
}
