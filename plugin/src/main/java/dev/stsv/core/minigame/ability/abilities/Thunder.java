package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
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
 * Colour language: electric yellow, white-hot cores, a storm-cloud grey. The layers: the spear always crackling; the
 * charge counted in sparks round a marked head; every bolt struck twice (the flicker of real lightning) with a white
 * flash and a ring of light racing over the floor where it lands; scorches and sparks crawling after; the storm's
 * moment a shell of light over the first strike, the card on the screens under it.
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
        Vfx.lightning(VfxWorld.active(ctx), VfxWorld.v(t.getLocation()), ctx.spec().palette(), 6, 1);
        Fx.sound(at, "thunder.strike", 0.6f, 1.5f);
        ctx.damage(t, p.num("charge_damage"), Hit.Kind.PASSIVE);
        Fx.sound(at, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.7f, 1.7f);
        Fx.sound(at, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.5f, 1.8f);
        Fx.hitStop(ctx, t, 2, null);
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: previewed by SkillLooks1Test)
    // ------------------------------------------------------------------------------------------

    /** A jagged arc of lightning from a to b: a white-hot core held 3 ticks (bright half when thin), a glow round it. */
    static void arc(Sink s, V a, V b, Palette p, boolean thin) {
        List<V> pts = Vfx.jagged(a, b, 0.5, 4);
        int n = 0;
        for (int i = 0; i + 1 < pts.size(); i++) {
            V x = pts.get(i), y = pts.get(i + 1);
            int k = Math.max(1, (int) Math.round(y.sub(x).len() / 0.28));
            for (int j = 0; j < k; j++, n++) {
                if (n > 46) break;
                V v = x.lerp(y, (double) j / k);
                if (!thin || n % 2 == 0) s.trail(v, v, p.core(), thin ? 2 : 3);
                if (!thin && n % 3 == 0) s.dust(v, p.body(), p.edge(), 1.1f);
            }
        }
        s.spawn(Kind.SPARK, b, thin ? 2 : 5, 0.15, 0.25, 0xFFFFFF);
    }

    /** The spear lifting the chain: a flare at its tip, a ring of sparks thrown forward. */
    static void chainCast(Sink s, V tip, V dir, Palette p) {
        Vfx.muzzle(s, tip, dir, p);
        Vfx.pulse(s, tip, dir, p, 0.8, 3);
        s.spawn(Kind.SPARK, tip, 10, 0.2, 0.3, 0xFFFFFF);
    }

    /** One jump of the chain: the arc, the blow landing a tick later, the same channel flickering again. */
    static void hop(Sink s, V from, V to, Palette p) {
        arc(s, from, to, p, false);
        s.later(1, () -> Vfx.strike(s, to, from.sub(to), p, 1));
        s.later(2, () -> arc(s, from, to, p, true));
    }

    /** The storm's call: the spear sends a bolt straight up into the sky. */
    static void call(Sink s, V head, Palette p) {
        arc(s, head, head.up(9), p, true);
        s.later(2, () -> arc(s, head, head.up(9), p, true));
        s.spawn(Kind.FLASH, head, 1, 0, 0, p.body());
    }

    /** One bolt from the sky onto feet: the full lightning for the first of a wave, a lighter arc for the rest; the last throws a ring. */
    static void bolt(Sink s, V feet, Palette p, boolean first, boolean last) {
        if (first) Vfx.lightning(s, feet, p, 14, 3);
        else {
            arc(s, feet.add(new V(Math.random() - 0.5, 0, Math.random() - 0.5), 1).up(14), feet, p, false);
            s.spawn(Kind.FLASH, feet.up(1), 1, 0, 0, p.body());
        }
        if (last) s.later(1, () -> Vfx.pulse(s, feet.up(0.15), V.UP, p, 2.4, 4));
    }

    // ------------------------------------------------------------------------------------------
    // 번개 사슬: jump from enemy to enemy
    // ------------------------------------------------------------------------------------------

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
        Sink s = VfxWorld.active(ctx);
        chainCast(s, VfxWorld.v(tip), VfxWorld.v(me.getEyeLocation().getDirection()), pal);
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
                hop(s, VfxWorld.v(from), VfxWorld.v(to), pal);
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
        Sink s = VfxWorld.ult(ctx);
        call(s, VfxWorld.v(head), pal);
        for (int i = 0; i < strikes; i++) {
            final boolean last = i == strikes - 1;
            ctx.later(i * gap, () -> {
                if (gone || !me.isValid()) return;
                boolean first = true;
                for (LivingEntity t : ctx.enemiesNear(me.getLocation(), r)) {
                    strike(s, t, first, last);
                    first = false;
                }
            });
        }
        return Result.ok();
    }

    /** One bolt straight down onto t: white flash, the crack of thunder, damage (the last one throws them up). */
    private void strike(Sink s, LivingEntity t, boolean first, boolean last) {
        Location at = t.getLocation();
        bolt(s, VfxWorld.v(at), ctx.spec().palette(), first, last);
        Fx.sound(at, "thunder.strike", 1.6f, 1f);
        Fx.sound(at, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1f, 1.2f);
        Fx.sound(at, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 1.4f, 0.9f);
        ctx.damage(t, p.num("storm_damage"), Hit.Kind.ULTIMATE);
        if (last) {
            ctx.knockUp(t, p.num("storm_lift"), p.ticks("storm_airborne"));
        } else Fx.hitStop(ctx, t, 2, null);
    }
}
