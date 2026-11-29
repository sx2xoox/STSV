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
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 독술사 (venom): a two-fanged dagger; every touch leaves poison, and the poison is the weapon.
 * <ul>
 *   <li>passive 중독: every hit adds a dose of poison (stacking to a cap, each dose hurting a little every second for a
 *       while); the doses show as green beads circling the target's head</li>
 *   <li>active 독 웅덩이: a flask thrown on an arc shatters into a bubbling green pool (real carpet on the floor): inside
 *       it hurts, poisons and slows</li>
 *   <li>ultimate 맹독 폭발: every poisoned enemy in range swells green for a moment (a line from you to each), then the
 *       poison bursts out of them all at once, harder for every dose, and is gone</li>
 * </ul>
 * Colour language: venom green, a sickly yellow-green highlight, bone white. The layers: venom always beading and dripping
 * off the fangs; every cut a green streak; the flask (the pack's own, glowing) tumbling on a dripping arc and bursting
 * in a splash of glass and a ring of green over the floor, the pool fuming; the ultimate's moment a bubble of poison
 * closing over each victim, their heartbeat, then a wet burst, a splatter left on the floor and fumes drifting off it.
 */
public final class Venom extends Ability {

    private static final int VENOM = 0x6FD34B, BILE = 0xC8F55A, DARK = 0x1F5A1A, BONE = 0xF3ECD8;
    // materials, not block data: block data needs a running server (the content tests build abilities without one)
    private static final Material SPLAT = Material.LIME_CONCRETE_POWDER, SPLAT_DARK = Material.GREEN_CONCRETE_POWDER, GLASS = Material.LIME_STAINED_GLASS;

    /** Poison on one target: how many doses, until when. */
    private static final class Dose {
        final LivingEntity t;
        int stacks;
        long until;

        Dose(LivingEntity t) {
            this.t = t;
        }
    }

    private final Map<UUID, Dose> doses = new HashMap<>();
    private boolean gone, left;

    @Override
    public void end() {
        gone = true;
        doses.clear();
    }

    // ------------------------------------------------------------------------------------------
    // Poison: doses, the tick of damage, the beads
    // ------------------------------------------------------------------------------------------

    private void poison(LivingEntity t, int n) {
        Dose d = doses.computeIfAbsent(t.getUniqueId(), k -> new Dose(t));
        if (d.until <= ctx.now()) d.stacks = 0;
        d.stacks = Math.min(p.integer("poison_max"), d.stacks + n);
        d.until = ctx.now() + p.ticks("poison_seconds");
    }

    private int stacks(LivingEntity t) {
        Dose d = doses.get(t.getUniqueId());
        return d == null || d.until <= ctx.now() ? 0 : d.stacks;
    }

    @Override
    public void tick(long now) {
        // the passive, readable: venom beading on the fangs, a drop falling now and then
        if (now % 6 == 0) {
            Location fang = ToolsA.held(ctx.player(), 1.05, 0.45, 0.4);
            ToolsA.fade(fang, BILE, DARK, 0.6f, 1, 0.04);
            if (now % 24 == 0) Fx.particle(fang, Particle.DRIPPING_DRIPSTONE_WATER, 1, 0.03, 0);
        }
        if (doses.isEmpty()) return;
        for (Iterator<Dose> it = doses.values().iterator(); it.hasNext(); ) {
            Dose d = it.next();
            if (!d.t.isValid() || d.until <= now || !ctx.isEnemy(d.t)) {
                it.remove();
                continue;
            }
            if (now % 5 == 0) beads(d.t, d.stacks, now);
            if (now % 20 == 0) {
                ctx.damage(d.t, d.stacks * p.num("poison_damage"), Hit.Kind.PASSIVE);
                Fx.particle(Ctx.middle(d.t), Particle.ITEM_SLIME, 2 + d.stacks, 0.25, 0.02);
                Fx.sound(d.t.getLocation(), Sound.BLOCK_BUBBLE_COLUMN_BUBBLE_POP, 0.4f, 0.8f + d.stacks * 0.1f);
            }
        }
    }

    /** Beads of poison circling the head, one a dose, the colour brighter as they pile up. */
    private void beads(LivingEntity t, int n, long now) {
        Location head = t.getLocation().add(0, t.getHeight() + 0.35, 0);
        for (int k = 0; k < n; k++) {
            double a = now * 0.15 + k * Math.PI * 2 / n;
            Fx.dust(head.clone().add(Math.cos(a) * 0.5, 0, Math.sin(a) * 0.5), n >= p.integer("poison_max") ? BILE : VENOM, 0.9f, 1, 0);
        }
        if (n >= p.integer("poison_max")) Fx.particle(t.getLocation().add(0, 0.2, 0), Particle.ENTITY_EFFECT, 2, 0.3, 0, VENOM);
    }

    // ------------------------------------------------------------------------------------------
    // The fangs: quick alternating cuts
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        left = !left;
        Fx.slash(me, left ? VENOM : BILE, 1.5, false);
        ctx.later(1, () -> {
            if (me.isValid()) Fx.slash(me, DARK, 1.3, false);
        });
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.35f, 1.9f);
        Fx.soundVaried(me.getLocation(), Sound.ITEM_TRIDENT_THROW, 0.15f, 2f);
    }

    @Override
    public void dealt(Hit hit) {
        if (hit.kind() == Hit.Kind.PASSIVE || hit.kind() == Hit.Kind.ZONE) return;
        LivingEntity t = hit.victim();
        if (hit.kind() != Hit.Kind.ULTIMATE) poison(t, 1);
        if (!hit.basic()) return;
        Location at = Ctx.middle(t);
        Fx.sound(at, Sound.ENTITY_SLIME_SQUISH_SMALL, 0.6f, 1.6f);
        Fx.sound(at, Sound.BLOCK_HONEY_BLOCK_HIT, 0.5f, 1.4f);
        Fx.dust(at, VENOM, 1f, 6, 0.2);
        Fx.dust(at, BILE, 0.7f, 3, 0.15);
        Fx.particle(at, Particle.ITEM_SLIME, 4, 0.2, 0.05);
        ToolsA.fade(at, BILE, DARK, 0.9f, 4, 0.2);
        if (stacks(t) >= p.integer("poison_max")) Fx.sound(at, "venom.bubble", 0.5f, 1.3f);
    }

    // ------------------------------------------------------------------------------------------
    // 독 웅덩이: a thrown flask, a bubbling pool
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection();
        Fx.sound(eye, Sound.ENTITY_SPLASH_POTION_THROW, 1f, 0.8f);
        Fx.sound(eye, Sound.ENTITY_WITCH_THROW, 0.7f, 1.2f);
        Fx.sound(eye, "venom.bubble", 0.8f, 0.8f);
        // the wind-up: the flask uncorked, a puff of green from the hand
        Location hand = eye.clone().add(dir.clone().multiply(0.7)).add(0, -0.3, 0);
        ToolsA.fade(hand, BILE, DARK, 1.1f, 8, 0.2);
        ctx.projectile(eye.clone().add(dir.clone().multiply(0.7)), dir).speed(p.num("flask_speed")).gravity(0.05).radius(0.4).range(30)
                .look(at -> Models.show(ctx, at, "ability_fx_flask", Material.LIME_STAINED_GLASS, 0.75f)).spin(35)
                .trail(at -> {
                    Fx.dust(at, VENOM, 1f, 2, 0.06);
                    ToolsA.fade(at.clone().add(0, -0.15, 0), BILE, DARK, 0.7f, 1, 0.04);
                    if (ctx.now() % 2 == 0) Fx.particle(at, Particle.ITEM_SLIME, 1, 0.03, 0);
                    if (ctx.now() % 3 == 0) Fx.particle(at, Particle.FALLING_DRIPSTONE_WATER, 1, 0.05, 0);
                })
                .onEnd(this::pool)
                .launch();
        return Result.ok();
    }

    private void pool(Location hit) {
        if (gone) return;
        Location c = ToolsA.floor(ctx, hit.clone().add(0, 0.5, 0));
        double r = p.num("pool_radius");
        int ticks = p.ticks("pool_seconds");
        Fx.sound(c, Sound.ENTITY_SPLASH_POTION_BREAK, 1.3f, 0.7f);
        Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 0.8f, 1.4f);
        Fx.sound(c, Sound.ENTITY_SLIME_SQUISH, 1f, 0.6f);
        Fx.sound(c, "venom.splash", 1.4f, 1f);
        ToolsA.flash(ctx, c.clone().add(0, 0.4, 0), GLASS.createBlockData(), 1.2f, 3);
        ToolsA.wave(ctx, c, "ability_fx_ring_venom", Material.LIME_CARPET, r + 0.3, 5);
        ctx.later(2, () -> ToolsA.fade(c.clone().add(0, 0.6, 0), BILE, DARK, 1.5f, 16, r * 0.35));
        c.getWorld().spawnParticle(Particle.BLOCK, c.clone().add(0, 0.4, 0), 20, 0.3, 0.2, 0.3, 0, Material.LIME_STAINED_GLASS.createBlockData());
        Fx.particle(c.clone().add(0, 0.3, 0), Particle.ITEM_SLIME, 30, r * 0.3, 0.15);
        Fx.dust(c.clone().add(0, 0.4, 0), VENOM, 1.6f, 30, r * 0.35);
        // the pool itself: green and lime carpet splashed over the floor, ragged at the edge
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        BlockData lime = Material.LIME_CARPET.createBlockData(), green = Material.GREEN_CARPET.createBlockData();
        int ir = (int) Math.ceil(r);
        for (int dx = -ir; dx <= ir; dx++)
            for (int dz = -ir; dz <= ir; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > r + 0.3 || d > r - 0.6 && rnd.nextBoolean()) continue;
                Block b = ToolsA.floor(ctx, c.clone().add(dx, 1.2, dz)).getBlock();
                if (Math.abs(b.getY() - c.getBlockY()) > 1 || !b.getType().isAir() || !b.getRelative(0, -1, 0).getType().isSolid()) continue;
                ctx.tempBlock(b, rnd.nextInt(3) == 0 ? green : lime, ticks - rnd.nextInt(8));
            }
        List<BlockDisplay> bubbles = new ArrayList<>();
        ctx.area(Shape.circle(r), c).duration(ticks).every(p.ticks("pool_interval"))
                .draw((at, age) -> {
                    if (age % 3 == 0) {
                        double a = rnd.nextDouble(Math.PI * 2), d = r * Math.sqrt(rnd.nextDouble());
                        Location b = at.clone().add(Math.cos(a) * d, 0.15, Math.sin(a) * d);
                        Fx.particle(b, Particle.ENTITY_EFFECT, 1, 0.05, 0, rnd.nextBoolean() ? VENOM : BILE);
                        Fx.dust(b, DARK, 1.2f, 1, 0.05);
                    }
                    if (age % 8 == 0) Fx.ring(at.clone().add(0, 0.12, 0), r, 28, VENOM, 1f);
                    // fumes curling up off it
                    if (age % 4 == 0) {
                        double a = rnd.nextDouble(Math.PI * 2), d = r * Math.sqrt(rnd.nextDouble());
                        ToolsA.fade(at.clone().add(Math.cos(a) * d, 0.4, Math.sin(a) * d), VENOM, DARK, 1.4f, 1, 0.1);
                    }
                    if (age % 10 == 0 && bubbles.size() < 6) bubble(at, r, bubbles);
                })
                .onTick((inside, i) -> {
                    for (LivingEntity t : inside) {
                        ctx.damage(t, p.num("pool_damage"), Hit.Kind.ACTIVE);
                        ctx.slow(t, p.ticks("pool_interval") + 4, p.num("pool_slow") / 100.0);
                        Fx.particle(t.getLocation().add(0, 0.3, 0), Particle.ITEM_SLIME, 3, 0.2, 0.05);
                    }
                })
                .onEnd(at -> {
                    for (BlockDisplay b : bubbles) if (b.isValid()) b.remove();
                    if (at != null) Fx.sound(at, Sound.BLOCK_FIRE_EXTINGUISH, 0.6f, 1.6f);
                })
                .start();
    }

    /** A glassy green bubble that swells out of the pool and pops. */
    private void bubble(Location c, double r, List<BlockDisplay> bubbles) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double a = rnd.nextDouble(Math.PI * 2), d = r * 0.8 * Math.sqrt(rnd.nextDouble());
        Location at = c.clone().add(Math.cos(a) * d, 0.1, Math.sin(a) * d);
        BlockDisplay b = ctx.track(ctx.block(at, Material.LIME_STAINED_GLASS.createBlockData(), 0.05f, true), 16);
        bubbles.add(b);
        float size = (float) rnd.nextDouble(0.35, 0.7);
        ctx.later(1, () -> Fx.grow(b, new Vector3f(-size / 2, 0, -size / 2), size, 12));
        ctx.later(13, () -> {
            bubbles.remove(b);
            if (b.isValid()) b.remove();
            Fx.particle(at.clone().add(0, size / 2, 0), Particle.ITEM_SLIME, 4, 0.1, 0.05);
            ToolsA.fade(at.clone().add(0, size / 2, 0), BILE, DARK, 0.9f, 3, 0.1);
            Fx.soundVaried(at, Sound.BLOCK_BUBBLE_COLUMN_BUBBLE_POP, 0.6f, 1.2f);
            Fx.sound(at, "venom.bubble", 0.6f, (float) (0.8 + ThreadLocalRandom.current().nextDouble(0.5)));
        });
    }

    // ------------------------------------------------------------------------------------------
    // 맹독 폭발: everyone poisoned swells, then bursts
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        List<LivingEntity> sick = new ArrayList<>();
        for (LivingEntity t : ctx.enemiesNear(me.getLocation(), p.num("burst_range"))) if (stacks(t) > 0) sick.add(t);
        if (sick.isEmpty()) return Result.fail("중독된 적이 없음");
        int wait = p.ticks("burst_delay");
        Fx.sound(me.getLocation(), Sound.ENTITY_WITCH_CELEBRATE, 1f, 0.7f);
        Fx.sound(me.getLocation(), Sound.BLOCK_BREWING_STAND_BREW, 1.2f, 0.6f);
        Fx.sound(me.getLocation(), "venom.swell", 1.2f, 1f);
        ToolsA.aura(ctx, VENOM, wait + 30);
        boolean domes = sick.size() <= 4;
        for (LivingEntity t : sick) {
            Fx.sound(t.getLocation(), "venom.swell", 1f, 1.1f);
            // the moment: a bubble of poison closing over them, their screen marked with the card
            if (domes) ToolsA.dome(ctx, t.getLocation(), 1.5, VENOM, BILE, wait, 24);
            ToolsA.cue(ctx, t.getLocation(), 1);
            if (t instanceof Player tp) tp.playSound(tp, Sound.ENTITY_WARDEN_HEARTBEAT, 1f, 1.4f);
            BlockDisplay swell = ctx.track(ctx.block(Ctx.middle(t), Material.LIME_STAINED_GLASS.createBlockData(), 0.6f, true), wait + 2);
            ctx.later(1, () -> Fx.grow(swell, new Vector3f(-0.9f, -0.9f, -0.9f), 1.8f, wait - 1));
            ctx.repeat(wait, 2, (task, i) -> {
                if (!t.isValid()) return;
                if (swell.isValid()) swell.teleport(Ctx.middle(t));
                Fx.line(Ctx.middle(me), Ctx.middle(t), 0.8, i % 2 == 0 ? VENOM : BILE, 0.8f);
                if (i % 3 == 0 && t instanceof Player tp) tp.playSound(tp, Sound.ENTITY_WARDEN_HEARTBEAT, 0.8f, 1.6f + i * 0.04f);
            });
        }
        ctx.later(wait, () -> {
            if (gone) return;
            for (LivingEntity t : sick) burst(t);
        });
        return Result.ok();
    }

    private void burst(LivingEntity t) {
        if (!t.isValid() || !ctx.isEnemy(t)) return;
        int n = stacks(t);
        doses.remove(t.getUniqueId());
        Location m = Ctx.middle(t);
        Fx.sound(m, Sound.ENTITY_SLIME_DEATH, 1.2f, 0.6f);
        Fx.sound(m, Sound.ENTITY_SPLASH_POTION_BREAK, 1.2f, 0.5f);
        Fx.sound(m, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.7f);
        Fx.particle(m, Particle.FLASH, 1, 0, 0, VENOM);
        Fx.particle(m, Particle.ITEM_SLIME, 30, 0.4, 0.25);
        Fx.dust(m, VENOM, 1.8f, 30, 0.6);
        Fx.dust(m, BILE, 1.2f, 16, 0.8);
        m.getWorld().spawnParticle(Particle.BLOCK, m, 30, 0.4, 0.4, 0.4, 0, Material.LIME_STAINED_GLASS.createBlockData());
        Fx.shockwave(t.getLocation().add(0, 0.1, 0), 1.6, VENOM);
        Fx.sound(m, "venom.burst", 1.5f, 1f);
        Location floor = ToolsA.floor(ctx, t.getLocation().add(0, 0.5, 0));
        ToolsA.flash(ctx, m, GLASS.createBlockData(), 1.6f, 4);
        ToolsA.wave(ctx, floor, "ability_fx_ring_venom", Material.LIME_CARPET, 2.2, 4);
        ToolsA.decal(ctx, floor, SPLAT.createBlockData(), 1.6f, 70, false);
        ToolsA.decal(ctx, floor, SPLAT_DARK.createBlockData(), 0.9f, 60, false);
        ctx.later(2, () -> ToolsA.fade(m, BILE, BONE, 1.4f, 14, 0.6));
        ToolsA.linger(ctx, floor, 1.2, 0.8, 40, 4, 1, f -> ToolsA.fade(f, VENOM, DARK, 1.2f, 1, 0.05));
        if (n <= 0) return;
        ctx.damage(t, Math.min(p.num("burst_max"), n * p.num("burst_per_dose")), Hit.Kind.ULTIMATE);
        Fx.hitStop(ctx, t, 3, null);
    }
}
