package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;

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

    private static final String RING = "ability_fx_blink_ring", RIFT_MODEL = "ability_fx_blink_rift";

    private long ambushUntil = Long.MIN_VALUE;

    /** A tear in the air at at (upright, always turned to whoever looks), opening over 2 ticks, closing at life. */
    private void tear(Location at, float size, int life) {
        Location c = at.clone();
        c.setPitch(0);
        ToolsB.pop(ctx, c, RIFT_MODEL, Material.AMETHYST_SHARD, new Quaternionf(), size * 0.2f, size, 2, life).setBillboard(Display.Billboard.VERTICAL);
    }

    @Override
    public void tick(long now) {
        // the ambush in hand: violet sparks crackling round the dagger until it is spent
        if (now > ambushUntil || now % 3 != 0) return;
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector f = eye.getDirection().setY(0);
        if (f.lengthSquared() < 1e-6) return;
        f.normalize();
        Location hand = me.getLocation().add(0, 1.0, 0).add(f.clone().multiply(0.35)).add(new Vector(-f.getZ(), 0, f.getX()).multiply(0.4));
        ToolsB.fade(hand, EDGE, RIFT, 0.7f, 2, 0.12);
    }

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.slash(me, RIFT, 1.6, false);
        Location eye = me.getEyeLocation();
        ToolsB.fade(eye.clone().add(eye.getDirection().multiply(1.4)).add(0, -0.35, 0), EDGE, RIFT, 0.8f, 3, 0.12);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.45f, 1.7f);
    }

    /** After a teleport: the next hit is the ambush. */
    private void teleported() {
        ambushUntil = ctx.now() + p.ticks("ambush_seconds");
        Player me = ctx.player();
        Fx.dust(me.getLocation().add(0, 1, 0), RIFT, 1.2f, 8, 0.3);
        ToolsB.aura(ctx, me, RIFT, CRACK, p.ticks("ambush_seconds"));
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
            Fx.sound(at, "blink.ambush", 1.1f, 1f);
            // the crack in layers: a violet flash in the victim's eyes, a tear through them, a ring on the floor,
            // then shards of rift hanging a moment
            ToolsB.flash(ctx, at, 1.5, RIFT);
            Fx.particle(at, Particle.FLASH, 1, 0, 0, RIFT);
            tear(at, 1.4f, 8);
            ToolsB.ringModel(ctx, t.getLocation().add(0, 0.06, 0), RING, Material.PURPLE_CARPET, 0.3, 1.6, 4, 12);
            ctx.later(1, () -> ToolsB.shock(ctx, at, 0.3, 1.6, 4, EDGE, RIFT, 1.1f));
            ToolsB.motes(ctx, at, RIFT, CRACK, 0.35, 24);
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
            ToolsB.fade(at, EDGE, CRACK, 0.9f, 3, 0.2);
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
        Fx.sound(from, "blink.tear", 1f, 1f);
        tear(from.clone().add(0, 1, 0), 1.6f, 12);
        ToolsB.ringModel(ctx, from.clone().add(0, 0.06, 0), RING, Material.PURPLE_CARPET, 1.2, 0.2, 6, 8);
        Fx.particle(from.clone().add(0, 1, 0), Particle.REVERSE_PORTAL, 40, 0.3, 0.6);
        Fx.dust(from.clone().add(0, 1, 0), CRACK, 1.5f, 12, 0.35);
    }

    private void arrival(Location to, Location from) {
        Fx.line(from.clone().add(0, 1, 0), to.clone().add(0, 1, 0), 0.35, EDGE, 0.8f);
        Fx.sound(to, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.9f, 1.8f);
        Fx.sound(to, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.7f, 1.4f);
        Fx.particle(to.clone().add(0, 1, 0), Particle.PORTAL, 40, 0.3, 0.8);
        Fx.burst(to.clone().add(0, 1, 0), RIFT, 18, 0.08);
        Fx.sound(to, "blink.tear", 0.8f, 1.3f);
        tear(to.clone().add(0, 1, 0), 1.2f, 6);
        ToolsB.shock(ctx, to.clone().add(0, 0.1, 0), 0.2, 1.4, 3, EDGE, RIFT, 1f);
        ToolsB.crack(to, 8, 0.3);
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
        // the swap's whine winds up over the tie and snaps with it; rift rings close on both ends
        ctx.later(Math.max(0, wind - 15), () -> {
            Fx.sound(me.getLocation(), "blink.swap", 1.2f, 1f);
            if (target.isValid()) Fx.sound(target.getLocation(), "blink.swap", 1.2f, 1f);
        });
        ToolsB.ringModel(ctx, me.getLocation().add(0, 0.06, 0), RING, Material.PURPLE_CARPET, 1.8, 0.4, wind, wind + 2);
        ToolsB.ringModel(ctx, target.getLocation().add(0, 0.06, 0), RING, Material.PURPLE_CARPET, 1.8, 0.4, wind, wind + 2);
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
        // the signature: everyone near both ends sees the violet flash, the floor cracks at both, the victim hangs
        ToolsB.flash(ctx, meTo, 7, RIFT);
        ToolsB.flash(ctx, themTo, 7, RIFT);
        tear(Ctx.middle(target), 2.0f, 12);
        ToolsB.shock(ctx, themTo.clone().add(0, 0.1, 0), 0.3, 2.6, 5, EDGE, RIFT, 1.3f);
        ToolsB.crack(themTo, 20, 0.5);
        ToolsB.chunks(ctx, themTo, null, 3, 0.3, 12);
        ToolsB.motes(ctx, Ctx.middle(target), RIFT, CRACK, 0.5, 40);
        Fx.hitStop(ctx, target, 4, null);
        Fx.shakeAround(themTo, 6, ctx.audience());
        ctx.damage(target, p.num("swap_damage"), Hit.Kind.ULTIMATE);
        ctx.stun(target, p.ticks("swap_stun"));
        teleported();
    }
}
