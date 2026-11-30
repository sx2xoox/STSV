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
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import org.joml.Quaternionf;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.Tint;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 뇌전술사 (thunder): a storm god's spear; it stabs, it charges, it calls the sky down.
 * <ul>
 *   <li>passive 충전: every third stab on the same enemy discharges a small bolt from above into them (sparks count
 *       the charge up on them before it)</li>
 *   <li>active 번개 사슬: lightning leaps from the spear to the enemy in sight, then on to the nearest enemy near them,
 *       and on again, weaker at each jump; the first is stunned for a blink</li>
 *   <li>ultimate 낙뢰: at once, every enemy within reach is struck from the sky, three times over a second and a
 *       bit; the last bolt throws them into the air (no real lightning: drawn bolts, flashes, thunder)</li>
 * </ul>
 * Colour language: electric yellow, white-hot cores, a storm-cloud grey. The skills are drawn with the stage (display
 * sprites: kit/stage): every bolt a jagged channel of bolt segments that flashes, flickers once and is gone, a column
 * of light inside the sky's bolts, a shock ring over the floor where one lands. Particles are only sparks.
 */
public final class Thunder extends Ability {

    private static final int VOLT = 0xF4F06B, CORE = 0xFFFFFF;

    private final Map<UUID, Integer> charge = new HashMap<>();
    /** Who carries a charge (to draw it on them between stabs). */
    private final Map<UUID, LivingEntity> charged = new HashMap<>();
    private boolean gone;

    @Override
    public void end() {
        gone = true;
        charge.clear();
        charged.clear();
    }

    /** The passive, readable: sparks always jumping on the spear's head, a short arc now and then; the charge on whoever carries it. */
    @Override
    public void tick(long now) {
        Player me = ctx.player();
        if (now % 6 == 0) {
            Location head = ToolsA.held(me, 2.35, 0.45, 0.45);
            Fx.particle(head, Particle.ELECTRIC_SPARK, 1, 0.08, 0.05);
            if (now % 36 == 0) {
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                Fx.line(head, head.clone().add(rnd.nextDouble(-0.4, 0.4), rnd.nextDouble(-0.6, 0.1), rnd.nextDouble(-0.4, 0.4)), 0.12, VOLT, 0.5f);
            }
        }
        if (now % 3 != 0 || charged.isEmpty()) return;
        charged.entrySet().removeIf(e -> !e.getValue().isValid() || !charge.containsKey(e.getKey()));
        for (Map.Entry<UUID, LivingEntity> e : charged.entrySet()) {
            LivingEntity t = e.getValue();
            int n = charge.getOrDefault(e.getKey(), 0);
            for (int k = 0; k < n; k++) {
                double a = now * 0.4 + k * Math.PI;
                Fx.dust(t.getLocation().add(Math.cos(a) * 0.5, t.getHeight() + 0.3, Math.sin(a) * 0.5), n + 1 >= p.integer("charge_hits") ? CORE : VOLT, 1.1f, 1, 0.02);
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // The spear: a stab, a crackle; every third stab on one enemy discharges
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation().add(0, -0.3, 0);
        Vector f = eye.getDirection();
        // sparks at the spear's point and a crackle along it (the thrust itself is BasicFx's)
        Fx.particle(eye.clone().add(f.clone().multiply(3.4)), Particle.ELECTRIC_SPARK, 4, 0.08, 0.15);
        ToolsA.fade(eye.clone().add(f.clone().multiply(2.2)), CORE, VOLT, 0.7f, 3, 0.25);
        Fx.soundVaried(me.getLocation(), Sound.ITEM_TRIDENT_THROW, 0.35f, 1.5f);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.25f, 1.6f);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        LivingEntity t = hit.victim();
        Location at = Ctx.middle(t);
        Fx.particle(at, Particle.ELECTRIC_SPARK, 10, 0.25, 0.3);
        Fx.sound(at, Sound.BLOCK_COPPER_BULB_TURN_ON, 0.5f, 1.8f);
        Fx.soundVaried(at, Sound.ENTITY_BEE_STING, 0.3f, 1.6f);
        Fx.sound(at, "thunder.zap", 0.35f, 1.3f);
        int n = charge.merge(t.getUniqueId(), 1, Integer::sum);
        charged.put(t.getUniqueId(), t);
        int need = p.integer("charge_hits");
        // the charge, readable on them: one, two sparks circling the head, then the bolt
        for (int k = 0; k < n; k++) {
            double a = ctx.now() * 0.4 + k * Math.PI;
            Fx.dust(t.getLocation().add(Math.cos(a) * 0.5, t.getHeight() + 0.3, Math.sin(a) * 0.5), VOLT, 1.3f, 2, 0.02);
        }
        if (n < need) return;
        charge.remove(t.getUniqueId());
        charged.remove(t.getUniqueId());
        ctx.cast(Limits.Tier.ACTIVE).play(Place.at(VfxWorld.v(t.getLocation())), skyBolt(ctx.spec().palette(), 6, false, ctx.now()));
        Fx.sound(at, "thunder.strike", 0.6f, 1.5f);
        ctx.damage(t, p.num("charge_damage"), Hit.Kind.PASSIVE);
        Fx.sound(at, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.7f, 1.7f);
        Fx.sound(at, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.5f, 1.8f);
        Fx.hitStop(ctx, t, 2, null);
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure sprite timelines: previewed by StageLooksTest)
    // ------------------------------------------------------------------------------------------

    /** The chain leaves the spear (origin: its head, +z along the aim): a flare, a jagged burst, a shock ring, lines flying off. */
    static List<Sprite> chainCast(Palette p) {
        return List.of(Looks.flash(p, new V(0, 0, 0), 2.4, 1), Looks.burst(p, new V(0, 0, 0.15), Turn.none(), 1.8, 1).rank(1),
                Looks.ring("shock", p, new V(0, 0, 0.3), Turn.none(), 0.15, 1.0, 3).rank(1), Looks.lines(p, new V(0, 0, 0.35), Turn.none(), 1.2, 3.2, 3));
    }

    /**
     * One jump of the chain (origin: where it leaps from; to: where it lands, relative): a thick jagged channel
     * flashing and flickering round a straight white core, and on the struck body a ball of light, a jagged burst and
     * a shock ring snapping out, lines and sparks of lightning off it. At most 14 sprites (three jumps fit an active).
     */
    static List<Sprite> hop(Palette p, V to, long seed) {
        List<Sprite> out = new ArrayList<>();
        java.util.Random rnd = new java.util.Random(seed);
        double len = to.len();
        // the channel: few, fat segments (read from across an arena), each flashing white, flickering, gone
        List<V> pts = Looks.jagged(new V(0, 0, 0), to, Math.max(2.2, len / 5), Math.min(1.0, len * 0.11), rnd);
        for (int i = 0; i + 1 < pts.size(); i++) {
            V x = pts.get(i), y = pts.get(i + 1), d = y.sub(x);
            Quaternionf q = new Quaternionf(Turn.along(d)).mul(Turn.y(rnd.nextInt(2) * 90));
            Pose full = Pose.of(x.lerp(y, 0.5), q, 3.4, d.len() * 1.08, 3.4);
            out.add(Sprite.fx(rnd.nextBoolean() ? "bolt_a" : "bolt_b").tint(Tint.hot(p)).rank(i % 2)
                    .from(full).hold(1).recolor(Tint.of(p)).to(full.scaled(0.4, 1, 0.4), 1)
                    .recolor(Tint.hot(p)).to(full.scaled(1.2, 1, 1.2), 1).hold(1).recolor(Tint.cool(p)).to(full.scaled(0.1, 1, 0.1), 2));
        }
        Pose core = Pose.of(to.mul(0.5), Turn.along(to), 0.55, len, 0.55);
        out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(0).from(core.scaled(1.6, 1, 1.6)).to(core, 1).hold(1).recolor(Tint.of(p)).to(core.scaled(0.08, 1, 0.08), 3));
        // the struck body
        Quaternionf face = Turn.zTo(to.mul(-1));
        out.add(Looks.flash(p, to, 3.6, 2));
        out.add(Looks.glow(Tint.hot(p), to, 2.3, 1, 2, 3).rank(0));
        out.add(Looks.burst(p, to, face, 2.6, 1).rank(1));
        out.add(Looks.ring("shock", p, to, face, 0.2, 1.4, 3).at(1).rank(1));
        out.add(Looks.lines(p, to, face, 1.4, 4.0, 3).at(1));
        for (int i = 0; i < 2; i++) {
            V d = Looks.sphere(i, 2, rnd.nextDouble() * 6).add(V.UP, 0.6).norm();
            Pose a = Pose.of(to.add(d, 0.4), Turn.along(d), 0.9, 0.7, 0.9), b = Pose.of(to.add(d, 1.2), Turn.along(d), 1.1, 1.9, 1.1);
            out.add(Sprite.fx(i % 2 == 0 ? "bolt_a" : "bolt_b").tint(Tint.hot(p)).rank(2).at(1).from(a).to(b, 2).recolor(Tint.of(p)).to(b.scaled(0.15, 1.1, 0.15), 2));
        }
        return out;
    }

    /** The storm's call (origin: the spear's head): a thin bolt straight up into the sky, a ring opening round the caster's raised spear. */
    static List<Sprite> call(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.lightning(p, new V(0, 0, 0), new V(0, 10, 0), 0.6, seed));
        out.add(Looks.ring("ring", p, new V(0, 0.2, 0), Turn.floor(), 0.3, 2.4, 5).rank(1));
        return out;
    }

    /**
     * One bolt out of the sky onto the origin (a body's feet) from height up: a thick channel, a column of light inside
     * it for a blink, a flash and a shock ring over the floor where it lands; the last of a storm throws a second,
     * wider ring and leaves the floor cracked and glowing.
     */
    static List<Sprite> skyBolt(Palette p, double height, boolean last, long seed) {
        java.util.Random rnd = new java.util.Random(seed);
        V top = new V(rnd.nextDouble() * 3 - 1.5, height, rnd.nextDouble() * 3 - 1.5);
        List<Sprite> out = new ArrayList<>(Looks.lightning(p, top, new V(0, 0.1, 0), 1.1, seed));
        Pose col = Pose.of(top.x() / 2, height / 2, top.z() / 2, Turn.yTo(top), 0.5, height * 1.02, 0.5);
        out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(1).from(col.scaled(1.5, 1, 1.5)).to(col.scaled(0.1, 1, 0.1), 2));
        out.add(Looks.ring("shock", p, new V(0, 0.07, 0), Turn.floor(), 0.3, last ? 2.0 : 1.5, 4).rank(0));
        if (last) {
            out.add(Looks.ring("ring", p, new V(0, 0.12, 0), Turn.floor(), 0.4, 3.2, 6).at(1).rank(1));
            out.add(Sprite.fx("crack").tint(Tint.hot(p)).rank(2).from(Pose.of(0, 0.04, 0, Turn.floor(), 1.0)).to(Pose.of(0, 0.04, 0, Turn.floor(), 3.2), 2)
                    .recolor(Tint.of(p)).hold(6).recolor(Tint.cool(p)).hold(5).gone(3));
        }
        return out;
    }

    @Override
    public Result active() {
        Player me = ctx.player();
        LivingEntity first = ctx.enemyInSight(p.num("chain_range"), 0.7);
        if (first == null) return Result.fail("보이는 적이 없음");
        List<LivingEntity> chain = new ArrayList<>();
        chain.add(first);
        Set<UUID> seen = new HashSet<>();
        seen.add(first.getUniqueId());
        int max = p.integer("chain_targets");
        while (chain.size() < max) {
            LivingEntity last = chain.getLast(), next = null;
            for (LivingEntity t : ctx.enemiesNear(Ctx.middle(last), p.num("chain_jump")))
                if (seen.add(t.getUniqueId())) {
                    next = t;
                    break;
                }
            if (next == null) break;
            chain.add(next);
        }
        Location tip = me.getEyeLocation().add(me.getEyeLocation().getDirection().multiply(1.2)).add(0, -0.3, 0);
        Fx.sound(tip, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 1f, 1.4f);
        Fx.sound(tip, Sound.BLOCK_BEACON_POWER_SELECT, 0.8f, 2f);
        Fx.sound(tip, "thunder.chain", 1.2f, 1f);
        Palette pal = ctx.spec().palette();
        Cast cast = ctx.cast(Limits.Tier.ACTIVE);
        cast.play(Place.look(VfxWorld.v(tip), VfxWorld.v(me.getEyeLocation().getDirection())), chainCast(pal));
        Fx.particle(tip, Particle.ELECTRIC_SPARK, 8, 0.2, 0.3);
        double[] dmg = {p.num("chain_damage_1"), p.num("chain_damage_2"), p.num("chain_damage_3")};
        int gap = 3;
        for (int i = 0; i < chain.size(); i++) {
            final int k = i;
            ctx.later(i * gap, () -> {
                LivingEntity t = chain.get(k);
                if (gone || !t.isValid() || !ctx.isEnemy(t)) return;
                Location from = k == 0 ? me.getEyeLocation().add(me.getEyeLocation().getDirection().multiply(1.2)).add(0, -0.3, 0)
                        : Ctx.middle(chain.get(k - 1));
                Location to = Ctx.middle(t);
                cast.play(Place.at(VfxWorld.v(from)), hop(pal, VfxWorld.v(to).sub(VfxWorld.v(from)), ctx.now() + k));
                Fx.particle(to, Particle.ELECTRIC_SPARK, 5, 0.15, 0.25);
                ctx.damage(t, dmg[Math.min(k, dmg.length - 1)], Hit.Kind.ACTIVE);
                Fx.sound(to, "thunder.zap", 1f, 0.9f + k * 0.15f);
                if (k == 0) ctx.stun(t, p.ticks("chain_stun"));
                Fx.sound(to, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.9f, 1.6f + k * 0.15f);
                Fx.sound(to, Sound.BLOCK_COPPER_BULB_TURN_OFF, 0.8f, 1.2f);
                Fx.hitStop(ctx, t, 2, null);
            });
        }
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // 낙뢰: every enemy in reach struck from the sky, a few times
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        double r = p.num("storm_radius");
        if (ctx.enemiesNear(me.getLocation(), r).isEmpty()) return Result.fail("주변에 적이 없음");
        int strikes = p.integer("storm_strikes"), gap = p.ticks("storm_gap");
        Fx.sound(me.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 1.2f, 1.2f);
        Fx.sound(me.getLocation(), "thunder.charge", 1f, 1.2f);
        // the caster raises the spear to the sky: a bolt of light up from its head
        Location head = ToolsA.held(me, 2.35, 0.45, 0.45);
        Palette pal = ctx.spec().palette();
        ctx.cast(Limits.Tier.ULTIMATE).play(Place.at(VfxWorld.v(head)), call(pal, ctx.now()));
        for (int i = 0; i < strikes; i++) {
            final boolean last = i == strikes - 1;
            ctx.later(i * gap, () -> {
                if (gone || !me.isValid()) return;
                // each wave of the storm has its own budget: the nearest are struck first, a crowd shares what there is
                Cast wave = ctx.cast(Limits.Tier.ULTIMATE);
                for (LivingEntity t : ctx.enemiesNear(me.getLocation(), r)) strike(wave, t, last);
            });
        }
        return Result.ok();
    }

    /** One bolt straight down onto t: white flash, the crack of thunder, damage (the last one throws them up). */
    private void strike(Cast wave, LivingEntity t, boolean last) {
        Location at = t.getLocation();
        wave.play(Place.at(VfxWorld.v(at)), skyBolt(ctx.spec().palette(), 14, last, ctx.now() + t.getEntityId()));
        Fx.particle(at.clone().add(0, 1, 0), Particle.ELECTRIC_SPARK, 6, 0.3, 0.4);
        Fx.sound(at, "thunder.strike", 1.6f, 1f);
        Fx.sound(at, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1f, 1.2f);
        Fx.sound(at, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 1.4f, 0.9f);
        ctx.damage(t, p.num("storm_damage"), Hit.Kind.ULTIMATE);
        if (last) {
            ctx.knockUp(t, p.num("storm_lift"), p.ticks("storm_airborne"));
        } else Fx.hitStop(ctx, t, 2, null);
    }
}
