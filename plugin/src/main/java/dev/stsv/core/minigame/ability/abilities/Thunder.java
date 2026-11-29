package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.data.BlockData;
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
 *   <li>ultimate 낙뢰: a storm gathers over where you look; three bolts fall one after another, each a step nearer
 *       you, each throwing whoever is under it into the air (no real lightning: drawn bolts, flashes, thunder)</li>
 * </ul>
 * Colour language: electric yellow, white-hot cores, a storm-cloud grey. The layers: the spear always crackling; the
 * charge counted in sparks round a marked head; every bolt struck twice (the flicker of real lightning) with a white
 * flash and a ring of light racing over the floor where it lands; scorches and sparks crawling after; the storm's
 * moment a shell of light over the first strike, the card on the screens under it.
 */
public final class Thunder extends Ability {

    private static final int VOLT = 0xF4F06B, CORE = 0xFFFFFF, CLOUD = 0x4A4E5C;
    // materials, not block data: block data needs a running server (the content tests build abilities without one)
    private static final Material WHITE = Material.WHITE_STAINED_GLASS, SCORCH = Material.BLACK_CONCRETE_POWDER;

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
        // a thrust, not an arc: a straight streak out to the spear's reach, sparks at its point
        Fx.line(eye.clone().add(f.clone().multiply(0.8)), eye.clone().add(f.clone().multiply(3.4)), 0.3, VOLT, 0.8f);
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
        Location top = t.getLocation().add(ThreadLocalRandom.current().nextDouble(-0.6, 0.6), 6, ThreadLocalRandom.current().nextDouble(-0.6, 0.6));
        bolt(top, t.getLocation(), 0.12f, 5);
        ctx.later(2, () -> bolt(top, t.getLocation(), 0.07f, 2));
        ToolsA.flash(ctx, at, WHITE.createBlockData(), 1f, 3);
        ToolsA.wave(ctx, t.getLocation(), "ability_fx_ring_volt", Material.YELLOW_CARPET, 1.3, 3);
        ToolsA.decal(ctx, t.getLocation(), SCORCH.createBlockData(), 0.9f, 40, false);
        Fx.sound(at, "thunder.strike", 0.6f, 1.5f);
        ctx.damage(t, p.num("charge_damage"), Hit.Kind.PASSIVE);
        Fx.particle(at, Particle.FLASH, 1, 0, 0, VOLT);
        Fx.sound(at, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.7f, 1.7f);
        Fx.sound(at, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.5f, 1.8f);
        Fx.hitStop(ctx, t, 2, null);
    }

    // ------------------------------------------------------------------------------------------
    // Lightning drawn with stretched blocks: a jagged line, white core in a yellow sheath
    // ------------------------------------------------------------------------------------------

    /** A jagged bolt from a to b (segments of thick blocks, gone after life ticks), with sparks along it. */
    private void bolt(Location a, Location b, float thick, int life) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Vector d = b.toVector().subtract(a.toVector());
        double len = d.length();
        int n = Math.max(3, Math.min(9, (int) Math.ceil(len / 1.6)));
        Vector side = d.clone().crossProduct(new Vector(0, 1, 0));
        if (side.lengthSquared() < 1e-6) side = new Vector(1, 0, 0);
        side.normalize();
        Vector side2 = d.clone().crossProduct(side).normalize();
        double jag = Math.min(0.9, len * 0.08);
        Location prev = a.clone();
        for (int i = 1; i <= n; i++) {
            Location next = a.clone().add(d.clone().multiply((double) i / n));
            if (i < n) next.add(side.clone().multiply(rnd.nextDouble(-jag, jag))).add(side2.clone().multiply(rnd.nextDouble(-jag, jag)));
            ToolsA.beam(ctx, prev, next, Material.WHITE_CONCRETE.createBlockData(), thick, life);
            if (thick >= 0.15) ToolsA.beam(ctx, prev, next, Material.YELLOW_STAINED_GLASS.createBlockData(), thick * 2.6f, life - 1);
            Fx.particle(next, Particle.ELECTRIC_SPARK, 2, 0.05, 0.1);
            prev = next;
        }
        Fx.line(a, b, 0.5, VOLT, 0.9f);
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
        Fx.particle(tip, Particle.ELECTRIC_SPARK, 20, 0.2, 0.3);
        Fx.sound(tip, "thunder.chain", 1.2f, 1f);
        ToolsA.flash(ctx, tip, WHITE.createBlockData(), 0.5f, 2);
        Fx.ring(tip, 0.5, 10, VOLT, 0.8f);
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
                bolt(from, to, 0.1f, 6);
                // the flicker: struck again a tick later along another path
                ctx.later(2, () -> {
                    if (t.isValid()) bolt(from, Ctx.middle(t), 0.06f, 2);
                });
                ctx.damage(t, dmg[Math.min(k, dmg.length - 1)], Hit.Kind.ACTIVE);
                ToolsA.flash(ctx, to, WHITE.createBlockData(), 0.9f, 3);
                ToolsA.wave(ctx, t.getLocation(), "ability_fx_ring_volt", Material.YELLOW_CARPET, 1.4, 3);
                Fx.sound(to, "thunder.zap", 1f, 0.9f + k * 0.15f);
                ToolsA.linger(ctx, to.clone().add(0, -0.6, 0), 0.4, 1.4, k == 0 ? p.ticks("chain_stun") + 6 : 8, 2, 1,
                        m -> Fx.particle(m, Particle.ELECTRIC_SPARK, 1, 0.02, 0.05));
                if (k == 0) ctx.stun(t, p.ticks("chain_stun"));
                Fx.particle(to, Particle.FLASH, 1, 0, 0, VOLT);
                Fx.particle(to, Particle.ELECTRIC_SPARK, 24, 0.3, 0.4);
                Fx.dust(to, CORE, 1.2f, 8, 0.3);
                Fx.sound(to, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.9f, 1.6f + k * 0.15f);
                Fx.sound(to, Sound.BLOCK_COPPER_BULB_TURN_OFF, 0.8f, 1.2f);
                Fx.hitStop(ctx, t, 2, null);
            });
        }
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // 낙뢰: three bolts marching towards you
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = ToolsA.ground(ctx, p.num("storm_range"));
        Vector back = me.getLocation().toVector().subtract(c.toVector()).setY(0);
        double dist = back.length();
        if (back.lengthSquared() > 1e-6) back.normalize();
        double r = p.num("storm_radius"), step = Math.min(p.num("storm_step"), Math.max(0, (dist - r) / 2));
        int strikes = p.integer("storm_strikes"), warn = p.ticks("storm_warning"), gap = p.ticks("storm_gap");
        Fx.sound(me.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 1.2f, 1.2f);
        Fx.sound(c, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 1.6f);
        Fx.particle(me.getEyeLocation(), Particle.ELECTRIC_SPARK, 30, 0.4, 0.4);
        Fx.sound(me.getLocation(), "thunder.charge", 1f, 1.2f);
        // the caster raises the spear to the sky: a bolt of light up from its head
        Location head = ToolsA.held(me, 2.35, 0.45, 0.45);
        bolt(head, head.clone().add(0, 7, 0), 0.06f, 4);
        ToolsA.aura(ctx, VOLT, 40);
        Set<UUID> struck = new HashSet<>();
        for (int i = 0; i < strikes; i++) {
            final int i0 = i;
            Location at = ToolsA.floor(ctx, c.clone().add(back.clone().multiply(step * i)).add(0, 1.5, 0));
            ctx.later(i * gap, () -> {
                if (gone) return;
                // the storm cloud gathers over the circle while it warns
                Fx.sound(at, "thunder.charge", 1.3f, 1f);
                ctx.repeat(warn / 2, 2, (task, k) -> {
                    Location sky = at.clone().add(0, 9, 0);
                    Fx.dust(sky, CLOUD, 3f, 6, r * 0.6);
                    Fx.particle(sky, Particle.LARGE_SMOKE, 3, r * 0.4, 0.01);
                    if (k % 3 == 0) Fx.particle(sky, Particle.ELECTRIC_SPARK, 6, r * 0.5, 0.2);
                    // static climbing out of the ground under it, thicker as the strike nears
                    for (int j = 0; j < 1 + k / 2; j++) {
                        double a = ThreadLocalRandom.current().nextDouble(Math.PI * 2), d = r * Math.sqrt(ThreadLocalRandom.current().nextDouble());
                        Fx.particle(at.clone().add(Math.cos(a) * d, 0.1, Math.sin(a) * d), Particle.ELECTRIC_SPARK, 1, 0.02, 0.15);
                    }
                });
                final boolean first = i0 == 0;
                ctx.telegraph(Shape.circle(r), at, warn).color(VOLT).then(() -> {
                    if (!gone) strike(at, r, struck, first);
                });
            });
        }
        return Result.ok();
    }

    private void strike(Location at, double r, Set<UUID> struck, boolean first) {
        Location sky = at.clone().add(ThreadLocalRandom.current().nextDouble(-1, 1), 16, ThreadLocalRandom.current().nextDouble(-1, 1));
        bolt(sky, at.clone().add(0, 0.1, 0), 0.32f, 6);
        // the return stroke: the same channel lit again, thinner, two ticks later
        ctx.later(2, () -> bolt(sky, at.clone().add(0, 0.1, 0), 0.12f, 2));
        Fx.sound(at, "thunder.strike", 2f, 1f);
        ToolsA.flash(ctx, at.clone().add(0, 1, 0), WHITE.createBlockData(), 2.4f, 4);
        ToolsA.wave(ctx, at, "ability_fx_ring_volt", Material.YELLOW_CARPET, r + 0.8, 4);
        if (first) {
            ToolsA.dome(ctx, at, r + 1.5, VOLT, CORE, 10);
            ToolsA.cue(ctx, at, r + 4);
        }
        // a forked twig off the main bolt
        bolt(sky.clone().add(0, -6, 0), at.clone().add(ThreadLocalRandom.current().nextDouble(-2.5, 2.5), 0.2, ThreadLocalRandom.current().nextDouble(-2.5, 2.5)),
                0.1f, 4);
        Fx.sound(at, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.4f, 1.1f);
        Fx.sound(at, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 1.6f, 0.8f);
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.4f);
        Fx.particle(at.clone().add(0, 1, 0), Particle.FLASH, 2, 0.2, 0, CORE);
        Fx.particle(at.clone().add(0, 0.5, 0), Particle.EXPLOSION, 1, 0, 0);
        Fx.particle(at.clone().add(0, 0.3, 0), Particle.ELECTRIC_SPARK, 45, r * 0.4, 0.5);
        Fx.shockwave(at.clone().add(0, 0.05, 0), r, VOLT);
        at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, 0.2, 0), 40, r * 0.3, 0.1, r * 0.3, 0, ToolsA.floorData(at));
        ToolsA.debris(ctx, at, ToolsA.floorData(at), 3, 1.2);
        ToolsA.kick(at, ToolsA.floorData(at), r * 0.8, 10);
        ToolsA.blot(ctx, at, SCORCH.createBlockData(), r * 0.55, 2, 60, false);
        Fx.shakeAround(at, r + 6, ctx.audience());
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), at)) {
            if (!struck.add(t.getUniqueId())) {
                ctx.knockUp(t, p.num("storm_lift") * 0.6, p.ticks("storm_airborne"));
                continue;
            }
            ctx.damage(t, p.num("storm_damage"), Hit.Kind.ULTIMATE);
            ctx.knockUp(t, p.num("storm_lift"), p.ticks("storm_airborne"));
            Fx.particle(Ctx.middle(t), Particle.ELECTRIC_SPARK, 30, 0.3, 0.6);
            Fx.dust(Ctx.middle(t), CORE, 1.6f, 10, 0.4);
        }
        // sparks crawl over the scorched ground for a while, smoke curling off it
        ctx.repeat(5, 3, (task, i) -> Fx.particle(at.clone().add(0, 0.15, 0), Particle.ELECTRIC_SPARK, 10, r * 0.45, 0.05));
        ToolsA.linger(ctx, at, r * 0.6, 0.3, 50, 4, 2, m -> {
            Fx.particle(m, Particle.ELECTRIC_SPARK, 1, 0.02, 0.08);
            if (ThreadLocalRandom.current().nextInt(3) == 0) Fx.particle(m, Particle.SMOKE, 1, 0.02, 0.01);
        });
    }
}
