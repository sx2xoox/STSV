package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * 순간이동술사 (blink): a rift dagger that cuts space; quick, close, and never where you left them.
 * <ul>
 *   <li>passive 기습: the first hit within a few seconds of any teleport lands much harder (a violet crack, a hit-stop)</li>
 *   <li>active 점멸: a blink up to a few blocks where you look, to a safe spot short of walls, leaving a fading
 *       afterimage where you stood</li>
 *   <li>ultimate 차원 교환: the enemy in your sight is tied to you by a rift for a moment (everyone sees it), then you
 *       swap places and they are stunned</li>
 * </ul>
 * Colour language: violet rifts, cyan edges, black cracks.
 */
public final class Blinker extends Ability {

    private static final int RIFT = 0xA66BFF, EDGE = 0x7FF3FF, CRACK = 0x1B1030;

    private long ambushUntil = Long.MIN_VALUE;

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.slash(me, RIFT, 1.6, false);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.45f, 1.7f);
    }

    /** After a teleport: the next hit is the ambush. */
    private void teleported() {
        ambushUntil = ctx.now() + p.ticks("ambush_seconds");
        Player me = ctx.player();
        Fx.dust(me.getLocation().add(0, 1, 0), RIFT, 1.2f, 8, 0.3);
    }

    @Override
    public void beforeDeal(Hit hit) {
        if (ctx.now() > ambushUntil || hit.kind() == Hit.Kind.ZONE) return;
        hit.multiply(1 + p.num("ambush_bonus") / 100.0);
        if (hit.basic()) hit.skill(ctx.spec().passive().name());
    }

    @Override
    public void dealt(Hit hit) {
        LivingEntity t = hit.victim();
        Location at = Ctx.middle(t);
        if (ctx.now() <= ambushUntil) {
            ambushUntil = Long.MIN_VALUE;
            // the ambush: a crack in the air, a beat of stillness, then the throw
            Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.8f);
            Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1f, 0.6f);
            Fx.sound(at, Sound.ENTITY_ENDERMAN_HURT, 0.5f, 1.6f);
            Fx.particle(at, Particle.FLASH, 1, 0, 0, RIFT);
            Fx.dust(at, CRACK, 1.8f, 14, 0.35);
            Fx.dust(at, EDGE, 1.0f, 10, 0.5);
            Fx.particle(at, Particle.REVERSE_PORTAL, 30, 0.2, 0.4);
            Vector away = t.getLocation().toVector().subtract(ctx.player().getLocation().toVector()).setY(0);
            if (away.lengthSquared() > 1e-6) away.normalize();
            Fx.hitStop(ctx, t, 3, away.multiply(0.65).setY(0.3));
            Fx.shake(ctx.player());
        } else if (hit.basic()) {
            Fx.particle(at, Particle.CRIT, 6, 0.2, 0.2);
            Fx.dust(at, RIFT, 1f, 4, 0.2);
            Fx.sound(at, Sound.BLOCK_AMETHYST_CLUSTER_HIT, 0.6f, 1.6f);
        }
    }

    @Override
    public Result active() {
        Player me = ctx.player();
        Location from = me.getLocation();
        Location to = ctx.blinkSpot(from, me.getEyeLocation().getDirection(), p.num("blink_distance"), false);
        if (to == null || to.distanceSquared(from) < 1.5) return Result.fail("갈 곳이 없음");
        departure(from);
        ctx.teleport(me, to);
        me.setFallDistance(0);
        arrival(to, from);
        teleported();
        return Result.ok();
    }

    private void departure(Location from) {
        Player me = ctx.player();
        ctx.clone(me, from).glow(RIFT).life(p.ticks("afterimage_seconds")).spawn();
        Fx.sound(from, Sound.ENTITY_ENDERMAN_TELEPORT, 0.9f, 1.4f);
        Fx.particle(from.clone().add(0, 1, 0), Particle.REVERSE_PORTAL, 40, 0.3, 0.6);
        Fx.dust(from.clone().add(0, 1, 0), CRACK, 1.5f, 12, 0.35);
    }

    private void arrival(Location to, Location from) {
        Fx.line(from.clone().add(0, 1, 0), to.clone().add(0, 1, 0), 0.35, EDGE, 0.8f);
        Fx.sound(to, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.9f, 1.8f);
        Fx.sound(to, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.7f, 1.4f);
        Fx.particle(to.clone().add(0, 1, 0), Particle.PORTAL, 40, 0.3, 0.8);
        Fx.burst(to.clone().add(0, 1, 0), RIFT, 18, 0.08);
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        LivingEntity target = ctx.enemyInSight(p.num("swap_range"), 0.6);
        if (target == null) return Result.fail("보이는 적이 없음");
        int wind = p.ticks("swap_warning");
        Fx.sound(me.getLocation(), Sound.BLOCK_PORTAL_TRIGGER, 0.7f, 1.8f);
        Fx.sound(target.getLocation(), Sound.BLOCK_PORTAL_TRIGGER, 0.7f, 1.8f);
        if (target instanceof Player tp) Fx.shake(tp);
        ctx.repeat(wind, 1, (task, i) -> {
            if (!target.isValid()) {
                task.cancel();
                return;
            }
            Location a = Ctx.middle(me), b = Ctx.middle(target);
            Fx.line(a, b, 0.45, i % 2 == 0 ? RIFT : EDGE, 1.1f);
            Fx.particle(b, Particle.REVERSE_PORTAL, 6, 0.3, 0.05);
            Fx.ring(target.getLocation().add(0, 0.1, 0), 1.2 - i * 0.04, 14, RIFT, 1f);
        }).then(() -> swap(target));
        return Result.ok();
    }

    private void swap(LivingEntity target) {
        Player me = ctx.player();
        if (!target.isValid() || !ctx.isEnemy(target) || !me.isValid()) return;
        Location mine = me.getLocation(), theirs = target.getLocation();
        Location meTo = theirs.clone();
        meTo.setYaw(mine.getYaw());
        meTo.setPitch(mine.getPitch());
        Location themTo = mine.clone();
        themTo.setYaw(theirs.getYaw());
        themTo.setPitch(theirs.getPitch());
        departure(mine);
        ctx.teleport(target, themTo);
        ctx.teleport(me, meTo);
        me.setFallDistance(0);
        arrival(meTo, mine);
        Fx.particle(Ctx.middle(target), Particle.FLASH, 1, 0, 0, EDGE);
        Fx.sound(themTo, Sound.ENTITY_ENDERMAN_SCREAM, 0.5f, 1.5f);
        ctx.damage(target, p.num("swap_damage"), Hit.Kind.ULTIMATE);
        ctx.stun(target, p.ticks("swap_stun"));
        teleported();
    }
}
