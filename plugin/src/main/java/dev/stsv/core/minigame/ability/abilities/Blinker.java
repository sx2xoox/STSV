package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Place;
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
 *   <li>ultimate 차원 교환: you swap places with the enemy in your sight at once (you land on free ground beside
 *       their spot, facing them) and they are stunned</li>
 * </ul>
 * Colour language: violet rifts, cyan edges, black cracks. The skills are drawn with the stage (display sprites:
 * {@link BlinkLooks}): a tall tear in space opening and snapping shut wherever they leave or arrive. Particles are only motes.
 */
public final class Blinker extends Ability {

    private static final int RIFT = 0xA66BFF, EDGE = 0x7FF3FF, CRACK = 0x1B1030;

    private long ambushUntil = Long.MIN_VALUE;

    /** The local frame for a look that runs from one place to another: at from, upright, +z towards to; and to in that frame. */
    private static Place span(Location from, Location to) {
        return Place.facing(VfxWorld.v(from), VfxWorld.v(to).sub(VfxWorld.v(from)));
    }

    private static V reach(Location from, Location to) {
        V d = VfxWorld.v(to).sub(VfxWorld.v(from));
        return new V(0, d.y(), d.flat().len());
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
        Location eye = me.getEyeLocation();
        ToolsB.fade(eye.clone().add(eye.getDirection().multiply(1.4)).add(0, -0.35, 0), EDGE, RIFT, 0.8f, 3, 0.12);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.45f, 1.7f);
    }

    /** After a teleport: the next hit is the ambush. */
    private void teleported() {
        ambushUntil = ctx.now() + p.ticks("ambush_seconds");
        Player me = ctx.player();
        // the ambush ready: rift sparks circling them until it is spent
        ctx.cast(Limits.Tier.BASIC).follow(() -> me.isValid() && ctx.now() <= ambushUntil ? Place.at(VfxWorld.v(me.getLocation())) : null,
                BlinkLooks.ready(ctx.spec().palette(), p.ticks("ambush_seconds")));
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
            ctx.cast(Limits.Tier.BASIC).play(Place.look(VfxWorld.v(at), VfxWorld.v(ctx.player().getEyeLocation()).sub(VfxWorld.v(at))), BlinkLooks.ambush(ctx.spec().palette()));
            Fx.particle(at, Particle.REVERSE_PORTAL, 6, 0.2, 0.4);
            Vector away = t.getLocation().toVector().subtract(ctx.player().getLocation().toVector()).setY(0);
            if (away.lengthSquared() > 1e-6) away.normalize();
            Fx.hitStop(ctx, t, 3, away.multiply(0.65).setY(0.3));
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
        Palette pal = ctx.spec().palette();
        ctx.clone(me, from).glow(RIFT).life(p.ticks("afterimage_seconds")).spawn();
        Fx.sound(from, Sound.ENTITY_ENDERMAN_TELEPORT, 0.9f, 1.4f);
        Fx.sound(from, "blink.tear", 1f, 1f);
        ctx.teleport(me, to);
        me.setFallDistance(0);
        // the tear they step into, the thread across, the tear they step out of
        Location mid = from.clone().add(0, 1, 0);
        ctx.cast(Limits.Tier.ACTIVE).play(span(mid, to.clone().add(0, 1, 0)), BlinkLooks.blink(pal, reach(mid, to.clone().add(0, 1, 0))));
        Fx.particle(mid, Particle.REVERSE_PORTAL, 8, 0.25, 0.3);
        Fx.sound(to, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.9f, 1.8f);
        Fx.sound(to, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.7f, 1.4f);
        Fx.sound(to, "blink.tear", 0.8f, 1.3f);
        Fx.particle(to.clone().add(0, 1, 0), Particle.PORTAL, 6, 0.3, 0.6);
        teleported();
        return Result.ok();
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        LivingEntity target = ctx.enemyInSight(p.num("swap_range"), 0.6);
        if (target == null) return Result.fail("보이는 적이 없음");
        Location mine = me.getLocation(), theirs = target.getLocation();
        Location meTo = safeBeside(theirs, mine);
        if (meTo == null) return Result.fail("그 자리에 설 곳이 없음");
        // at once: they are thrown to where I stood, I step out of the rift where they were, facing them
        Location themTo = mine.clone();
        themTo.setYaw(theirs.getYaw());
        themTo.setPitch(theirs.getPitch());
        Vector look = themTo.toVector().subtract(meTo.toVector());
        meTo.setDirection(look.lengthSquared() > 1e-6 ? look : mine.getDirection());
        meTo.setPitch(0);
        Fx.sound(mine, "blink.swap", 1.2f, 1.1f);
        Fx.sound(theirs, "blink.swap", 1.2f, 1.1f);
        ctx.clone(me, mine).glow(RIFT).life(p.ticks("afterimage_seconds")).spawn();
        Fx.sound(mine, Sound.ENTITY_ENDERMAN_TELEPORT, 0.9f, 1.4f);
        ctx.teleport(target, themTo);
        ctx.teleport(me, meTo);
        me.setFallDistance(0);
        Fx.sound(meTo, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.9f, 1.8f);
        Fx.sound(themTo, Sound.ENTITY_ENDERMAN_SCREAM, 0.5f, 1.5f);
        // a great tear where they are dropped, one where the caster steps out, two comets crossing between
        ctx.cast(Limits.Tier.ULTIMATE).play(span(mine, meTo), BlinkLooks.swap(ctx.spec().palette(), reach(mine, meTo)));
        Fx.particle(Ctx.middle(target), Particle.REVERSE_PORTAL, 10, 0.3, 0.4);
        Fx.hitStop(ctx, target, 4, null);
        ctx.damage(target, p.num("swap_damage"), Hit.Kind.ULTIMATE);
        ctx.stun(target, p.ticks("swap_stun"));
        teleported();
        return Result.ok();
    }

    /** Where the caster can stand at the target's spot: on it if there is room, else the nearest free spot round it. */
    private Location safeBeside(Location theirs, Location mine) {
        Location on = ctx.standAt(theirs);
        if (on != null && Math.abs(on.getY() - theirs.getY()) < 1.1 && on.getBlock().isPassable()) return on;
        Vector back = mine.toVector().subtract(theirs.toVector()).setY(0);
        double base = back.lengthSquared() > 1e-6 ? Math.atan2(back.getZ(), back.getX()) : 0;
        for (double d : new double[]{1.2, 2.0})
            for (int i = 0; i < 8; i++) {
                double a = base + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.PI / 4;
                Location at = ctx.standAt(theirs.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d));
                if (at != null && Math.abs(at.getY() - theirs.getY()) < 2.1) return at;
            }
        return null;
    }
}
