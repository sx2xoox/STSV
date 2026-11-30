package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Run;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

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
 * vampire.swarm / drain / night. The skills are drawn with the stage (display sprites: {@link VampireLooks}).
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
        ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(from)), VampireLooks.drink(ctx.spec().palette(), VfxWorld.v(Ctx.middle(ctx.player())).sub(VfxWorld.v(from)), n));
    }

    /** 흡혈 shows: a slow crimson pulse at the vampire's chest, a heartbeat you can see. */
    @Override
    public void tick(long now) {
        if (now % 20 != 0 && now % 20 != 5) return;
        Player me = ctx.player();
        ctx.cast(Limits.Tier.BASIC).follow(() -> me.isValid() ? Place.at(VfxWorld.v(Ctx.middle(me))) : null, VampireLooks.beat(ctx.spec().palette(), now % 20 == 0 ? 1.1 : 0.75));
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
        MindCues.sound(start, "vampire.swarm", 1.2f, 1f, Sound.ENTITY_BAT_TAKEOFF, 1.3f, 0.8f);
        Fx.sound(start, Sound.ENTITY_PHANTOM_FLAP, 1f, 1.4f);
        // the kick-off: a burst of bats and smoke, a dark ring off the floor
        Palette pal = ctx.spec().palette();
        Cast cast = ctx.cast(Limits.Tier.ACTIVE);
        cast.play(Place.at(VfxWorld.v(start)), VampireLooks.takeoff(pal));
        cast.follow(() -> me.isValid() ? Place.facing(VfxWorld.v(me.getLocation()), VfxWorld.v(f)) : null, VampireLooks.swarm(pal, dashTicks));
        Set<UUID> cut = new HashSet<>();
        ctx.repeat(dashTicks, 1, (task, i) -> {
            if (!me.isValid()) return;
            ctx.dash(f.clone().multiply(speed).setY(0.08));
            Location c = me.getLocation();
            if (i % 2 == 0) Fx.soundVaried(c, Sound.ENTITY_BAT_AMBIENT, 0.8f, 1.2f);
            for (LivingEntity t : ctx.enemiesNear(c.clone().add(0, 1, 0), p.num("dash_width"))) {
                if (!cut.add(t.getUniqueId())) continue;
                ctx.damage(t, p.num("dash_damage"), Hit.Kind.ACTIVE);
                dark(t, p.ticks("dash_dark_seconds"));
                Location at = Ctx.middle(t);
                Fx.sound(at, Sound.ENTITY_BAT_HURT, 1f, 0.7f);
                Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.3f);
                Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.8f, 0.8f);
                ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(at)), StageKitC.hit(pal, 1.1));
                Fx.hitStop(ctx, t, 2, f.clone().multiply(0.35).setY(0.2));
                if (t instanceof Player tp) ctx.host().flash(tp, "<#b71c1c>박쥐 떼", 900);
            }
        }).then(() -> {
            if (me.isValid()) {
                me.setVelocity(me.getVelocity().multiply(0.35));
                Location end = me.getLocation();
                double len = end.toVector().subtract(start.toVector()).setY(0).length();
                if (len > 1) cast.play(Place.facing(VfxWorld.v(start), VfxWorld.v(f)), Looks.dash(pal, len, 1.0));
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
        Palette pal = ctx.spec().palette();
        double each = p.num("night_damage");
        int darkTicks = p.ticks("night_dark_seconds");
        int nightTicks = p.ticks("night_seconds");
        // the signature: a blood moon rises over the vampire and rides with them for the whole night, bats wheeling round its edge
        Cast cast = ctx.cast(Limits.Tier.ULTIMATE);
        Run night = cast.follow(() -> me.isValid() ? Place.at(VfxWorld.v(me.getLocation())) : null, VampireLooks.night(pal, r, nightTicks));
        ctx.area(Shape.circle(r), () -> me.isValid() ? me.getLocation() : null)
                .duration(p.ticks("night_seconds")).every(10)
                .draw((center, age) -> {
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
                        ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(at)), VampireLooks.drain(pal, VfxWorld.v(Ctx.middle(me)).sub(VfxWorld.v(at))));
                        Fx.sound(at, Sound.ENTITY_GENERIC_DRINK, 0.6f, 0.6f);
                        if (t instanceof Player tp && i % 2 == 0) ctx.host().flash(tp, "<#b71c1c><b>피의 밤</b> <gray>· 그에게서 멀어져라", 1100);
                    }
                })
                .onEnd(center -> {
                    if (center == null) {
                        night.fade(4);
                        return;
                    }
                    Fx.sound(center, Sound.ENTITY_BAT_TAKEOFF, 1f, 0.6f);
                    if (me.isValid()) cast.follow(() -> me.isValid() ? Place.at(VfxWorld.v(me.getLocation())) : null, Looks.aura(pal, 0.9, 30));
                })
                .start();
    }
}
