package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Bat;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
        Fx.slash(me, BLOOD, 1.7, false);
        // the thrust's after-image: a thin crimson line fading to black where the point went
        Location eye = me.getEyeLocation().add(0, -0.35, 0);
        Vector f = eye.getDirection();
        MindCues.fadeLine(eye.clone().add(f.clone().multiply(0.7)), eye.clone().add(f.clone().multiply(2.9)), 0.25, BRIGHT, DARK, 0.6f);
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

    /** Red motes from a wound drifting into the vampire's chest over a few ticks. */
    private void motes(Location from, int n) {
        Player me = ctx.player();
        ctx.repeat(5, 1, (task, i) -> {
            if (!me.isValid()) return;
            Location to = Ctx.middle(me);
            Vector d = to.toVector().subtract(from.toVector());
            for (int k = 0; k < n; k++) {
                double t = Math.min(1, (i + 1) / 5.0 + k * 0.05);
                Location at = from.clone().add(d.clone().multiply(t)).add(0, Math.sin(t * Math.PI) * 0.4, 0);
                MindCues.fade(at, k % 2 == 0 ? BRIGHT : BLOOD, DARK, 0.8f, 1, 0.04);
            }
        });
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
        List<Bat> bats = new ArrayList<>();
        Location start = me.getLocation();
        for (int i = 0; i < 7; i++) {
            Location at = start.clone().add(ThreadLocalRandom.current().nextDouble(-0.8, 0.8), 0.6 + ThreadLocalRandom.current().nextDouble(1.4),
                    ThreadLocalRandom.current().nextDouble(-0.8, 0.8));
            Bat b = ctx.track(me.getWorld().spawn(at, Bat.class, x -> {
                x.setPersistent(false);
                x.setAwake(true);
                x.setInvulnerable(true);
                x.setSilent(true);
                x.setCollidable(false);
                x.setAI(false);
                x.setRemoveWhenFarAway(false);
            }), dashTicks + 16);
            bats.add(b);
        }
        MindCues.sound(start, "vampire.swarm", 1.2f, 1f, Sound.ENTITY_BAT_TAKEOFF, 1.3f, 0.8f);
        Fx.sound(start, Sound.ENTITY_PHANTOM_FLAP, 1f, 1.4f);
        Fx.particle(start.clone().add(0, 1, 0), Particle.LARGE_SMOKE, 16, 0.4, 0.03);
        // the kick-off: the floor cracks up where they leave, a dark ring bursts out
        MindCues.debris(start, 12, 0.4);
        MindCues.wave(ctx, start.clone().add(0, 0.12, 0), 0.3, 1.8, 4, BLOOD, DARK, 1.2f);
        Set<UUID> cut = new HashSet<>();
        ctx.repeat(dashTicks, 1, (task, i) -> {
            if (!me.isValid()) return;
            ctx.dash(f.clone().multiply(speed).setY(0.08));
            Location c = me.getLocation();
            for (int k = 0; k < bats.size(); k++) {
                Bat b = bats.get(k);
                if (!b.isValid()) continue;
                double a = i * 0.9 + k * Math.PI * 2 / bats.size();
                b.teleport(c.clone().add(Math.cos(a) * 0.9 + f.getX() * 0.5, 0.7 + (k % 3) * 0.45, Math.sin(a) * 0.9 + f.getZ() * 0.5));
            }
            Fx.dust(c.clone().add(0, 1, 0), DARK, 1.6f, 6, 0.4);
            MindCues.fade(c.clone().add(0, 1, 0), BRIGHT, DARK, 1f, 4, 0.35);
            // an after-image streak along the line of travel
            MindCues.fadeLine(c.clone().add(0, 1.1, 0), c.clone().add(0, 1.1, 0).subtract(f.clone().multiply(speed)), 0.25, BLOOD, DARK, 1.1f);
            if (i % 2 == 0) Fx.soundVaried(c, Sound.ENTITY_BAT_AMBIENT, 0.8f, 1.2f);
            for (LivingEntity t : ctx.enemiesNear(c.clone().add(0, 1, 0), p.num("dash_width"))) {
                if (!cut.add(t.getUniqueId())) continue;
                ctx.damage(t, p.num("dash_damage"), Hit.Kind.ACTIVE);
                dark(t, p.ticks("dash_dark_seconds"));
                Location at = Ctx.middle(t);
                Fx.sound(at, Sound.ENTITY_BAT_HURT, 1f, 0.7f);
                Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.3f);
                Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.8f, 0.8f);
                MindCues.impact(ctx, at, BLOOD, DARK, 1);
                Fx.hitStop(ctx, t, 2, f.clone().multiply(0.35).setY(0.2));
                if (t instanceof Player tp) ctx.host().flash(tp, "<#b71c1c>박쥐 떼", 900);
            }
        }).then(() -> {
            if (me.isValid()) {
                me.setVelocity(me.getVelocity().multiply(0.35));
                Location end = me.getLocation();
                MindCues.debris(end, 8, 0.3);
                Fx.particle(end.clone().add(0, 1, 0), Particle.SMOKE, 10, 0.35, 0.03);
                MindCues.aura(ctx, me, BLOOD, DARK, 24);
            }
            // the swarm scatters up and away
            for (Bat b : bats) if (b.isValid()) {
                Location at = b.getLocation();
                ctx.repeat(10, 1, (task, i) -> {
                    if (!b.isValid()) return;
                    b.teleport(at.clone().add((at.getX() - me.getLocation().getX()) * i * 0.15, i * 0.25, (at.getZ() - me.getLocation().getZ()) * i * 0.15));
                }).then(() -> {
                    if (b.isValid()) {
                        Fx.particle(b.getLocation(), Particle.SMOKE, 4, 0.1, 0.02);
                        b.remove();
                    }
                });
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
        // the wind-up: the vampire's cloak of dark drawing in, a spiral of crimson going up
        MindCues.helix(c, 1.1, 2.6, 2, 30, BLOOD, 1.1f, 0);
        Fx.particle(c.clone().add(0, 1, 0), Particle.LARGE_SMOKE, 10, 0.5, 0.02);
        ctx.telegraph(Shape.circle(r), c, p.ticks("night_warning")).color(BLOOD).then(() -> night(r));
        return Result.ok();
    }

    private void night(double r) {
        Player me = ctx.player();
        if (!me.isValid()) return;
        Fx.sound(me.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 0.9f, 1.4f);
        Fx.sound(me.getLocation(), Sound.ENTITY_PHANTOM_SWOOP, 1.2f, 0.6f);
        Fx.shockwave(me.getLocation().add(0, 0.1, 0), r, BLOOD);
        MindCues.wave(ctx, me.getLocation().add(0, 0.15, 0), 0.5, r, 6, BRIGHT, DARK, 1.5f);
        MindCues.debris(me.getLocation(), 14, 1.0);
        MindCues.signature(ctx, me.getLocation(), r, BLOOD, 3);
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
                    if (age % 2 == 0) Fx.ring(center.clone().add(0, 0.15, 0), r, 44, age % 4 == 0 ? BLOOD : DARK, 1.5f);
                    if (age % 3 == 0) for (int i = 0; i < 6; i++) {
                        double a = ThreadLocalRandom.current().nextDouble(Math.PI * 2), d = Math.sqrt(ThreadLocalRandom.current().nextDouble()) * r;
                        Fx.dust(center.clone().add(Math.cos(a) * d, 0.3 + ThreadLocalRandom.current().nextDouble(1.8), Math.sin(a) * d), i % 3 == 0 ? BLOOD : DARK, 1.6f, 1, 0.1);
                    }
                    if (age % 10 == 0) MindCues.fade(center.clone().add(0, 4.2, 0), BRIGHT, DARK, 1.6f, 6, 0.6);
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
                        MindCues.fadeLine(at, Ctx.middle(me), 0.35, BRIGHT, BLOOD, 1f);
                        motes(at, 2);
                        MindCues.fade(at, BRIGHT, DARK, 1.2f, 5, 0.2);
                        Fx.sound(at, Sound.ENTITY_GENERIC_DRINK, 0.6f, 0.6f);
                        if (t instanceof Player tp && i % 2 == 0) ctx.host().flash(tp, "<#b71c1c><b>피의 밤</b> <gray>· 붉은 원 밖으로", 1100);
                    }
                })
                .onEnd(center -> {
                    if (center == null) return;
                    Fx.particle(center.clone().add(0, 1, 0), Particle.LARGE_SMOKE, 24, r * 0.3, 0.02);
                    Fx.sound(center, Sound.ENTITY_BAT_TAKEOFF, 1f, 0.6f);
                    MindCues.wave(ctx, center.clone().add(0, 0.15, 0), r, 0.5, 6, BLOOD, DARK, 1.2f);
                    if (me.isValid()) MindCues.aura(ctx, me, BRIGHT, DARK, 40);
                })
                .start();
    }
}
