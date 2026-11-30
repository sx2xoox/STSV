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
 *   <li>ultimate 맹독 폭발: a wave of poison runs out from you; every enemy in range takes extra doses, swells green
 *       for a blink, then the poison bursts out of them all at once, harder for every dose, and is gone</li>
 * </ul>
 * Colour language: venom green, a sickly yellow-green highlight, bone white. The layers: venom always beading and dripping
 * off the fangs; every cut a green streak; the flask (the pack's own, glowing) tumbling on a dripping arc and bursting
 * in a splash of glass and a ring of green over the floor, the pool fuming; the ultimate's moment a bubble of poison
 * closing over each victim, their heartbeat, then a wet burst, a splatter left on the floor and fumes drifting off it.
 */
public final class Venom extends Ability {

    private static final int VENOM = 0x6FD34B, BILE = 0xC8F55A, DARK = 0x1F5A1A;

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
    private boolean gone;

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
        Palette pal = ctx.spec().palette();
        Sink s = VfxWorld.active(ctx);
        toss(s, VfxWorld.v(hand), VfxWorld.v(dir), pal);
        ctx.projectile(eye.clone().add(dir.clone().multiply(0.7)), dir).speed(p.num("flask_speed")).gravity(0.05).radius(0.4).range(30)
                .look(at -> Models.show(ctx, at, "ability_fx_flask", Material.LIME_STAINED_GLASS, 0.75f)).spin(35)
                .trail(at -> {
                    fly(s, VfxWorld.v(at), pal, ctx.now());
                    if (ctx.now() % 2 == 0) Fx.particle(at, Particle.ITEM_SLIME, 1, 0.03, 0);
                })
                .onEnd(at -> pool(s, at))
                .launch();
        return Result.ok();
    }

    private void pool(Sink s, Location hit) {
        if (gone) return;
        Location c = ToolsA.floor(ctx, hit.clone().add(0, 0.5, 0));
        double r = p.num("pool_radius");
        int ticks = p.ticks("pool_seconds");
        Fx.sound(c, Sound.ENTITY_SPLASH_POTION_BREAK, 1.3f, 0.7f);
        Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 0.8f, 1.4f);
        Fx.sound(c, Sound.ENTITY_SLIME_SQUISH, 1f, 0.6f);
        Fx.sound(c, "venom.splash", 1.4f, 1f);
        Palette pal = ctx.spec().palette();
        c.getWorld().spawnParticle(Particle.BLOCK, c.clone().add(0, 0.4, 0), 14, 0.3, 0.2, 0.3, 0, Material.LIME_STAINED_GLASS.createBlockData());
        Fx.particle(c.clone().add(0, 0.3, 0), Particle.ITEM_SLIME, 16, r * 0.3, 0.15);
        splash(s, VfxWorld.v(c), r, pal);
        // the pool itself: green and lime carpet splashed over the floor, ragged at the edge
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        BlockData lime = Material.LIME_CARPET.createBlockData(), green = Material.GREEN_CARPET.createBlockData();
        int ir = (int) Math.ceil(r);
        Block mine = ctx.player().getLocation().getBlock();
        for (int dx = -ir; dx <= ir; dx++)
            for (int dz = -ir; dz <= ir; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > r + 0.3 || d > r - 0.6 && rnd.nextBoolean()) continue;
                Block b = ToolsA.floor(ctx, c.clone().add(dx, 1.2, dz)).getBlock();
                if (b.equals(mine) || Math.abs(b.getY() - c.getBlockY()) > 1 || !b.getType().isAir() || !b.getRelative(0, -1, 0).getType().isSolid()) continue;
                ctx.tempBlock(b, rnd.nextInt(3) == 0 ? green : lime, ticks - rnd.nextInt(8));
            }
        List<BlockDisplay> bubbles = new ArrayList<>();
        ctx.area(Shape.circle(r), c).duration(ticks).every(p.ticks("pool_interval"))
                .draw((at, age) -> {
                    if (age > 4) fumes(s, VfxWorld.v(at), r, pal, age);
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
            pop(new VfxWorld(ctx), VfxWorld.v(at.clone().add(0, size / 2, 0)), ctx.spec().palette());
            Fx.soundVaried(at, Sound.BLOCK_BUBBLE_COLUMN_BUBBLE_POP, 0.6f, 1.2f);
            Fx.sound(at, "venom.bubble", 0.6f, (float) (0.8 + ThreadLocalRandom.current().nextDouble(0.5)));
        });
    }

    // ------------------------------------------------------------------------------------------
    // 맹독 폭발: everyone near is dosed and the poison bursts out of them
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        double range = p.num("burst_range");
        List<LivingEntity> sick = ctx.enemiesNear(me.getLocation(), range);
        if (sick.isEmpty()) return Result.fail("주변에 적이 없음");
        int wait = p.ticks("burst_delay");
        Fx.sound(me.getLocation(), Sound.BLOCK_BREWING_STAND_BREW, 1.2f, 0.6f);
        Fx.sound(me.getLocation(), "venom.swell", 1.2f, 1f);
        // a green wave of poison runs out from the caster; everyone it reaches takes a dose and swells
        Palette pal = ctx.spec().palette();
        Sink s = VfxWorld.ult(ctx);
        Vfx.shockwave(s, VfxWorld.v(me.getLocation()), pal, range, 7);
        for (LivingEntity t : sick) {
            poison(t, p.integer("burst_dose"));
            Fx.sound(t.getLocation(), "venom.swell", 1f, 1.1f);
            Vfx.gather(s, VfxWorld.v(Ctx.middle(t)), pal, 1.1, Math.max(2, wait));
        }
        ctx.later(wait, () -> {
            if (gone) return;
            for (int i = 0; i < sick.size(); i++) burst(s, sick.get(i), i % 3);
        });
        return Result.ok();
    }

    private void burst(Sink s, LivingEntity t, int delay) {
        if (!t.isValid() || !ctx.isEnemy(t)) return;
        int n = stacks(t);
        doses.remove(t.getUniqueId());
        Location m = Ctx.middle(t);
        Fx.sound(m, Sound.ENTITY_SLIME_DEATH, 1.2f, 0.6f);
        Fx.sound(m, Sound.ENTITY_SPLASH_POTION_BREAK, 1.2f, 0.5f);
        Fx.sound(m, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.7f);
        Fx.particle(m, Particle.ITEM_SLIME, 16, 0.4, 0.25);
        Fx.sound(m, "venom.burst", 1.5f, 1f);
        V mid = VfxWorld.v(m);
        Palette pal = ctx.spec().palette();
        s.later(delay, () -> Vfx.explosion(s, mid, pal, 1.6));
        if (n <= 0) return;
        ctx.damage(t, Math.min(p.num("burst_max"), n * p.num("burst_per_dose")), Hit.Kind.ULTIMATE);
        Fx.hitStop(ctx, t, 3, null);
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: previewed by SkillLooks1Test)
    // ------------------------------------------------------------------------------------------

    /** The flask uncorked and thrown: a puff of green off the hand, a ring of air after it. */
    static void toss(Sink s, V hand, V dir, Palette p) {
        for (int i = 0; i < 6; i++) s.dust(hand.add(V.random(), 0.15), p.core(), p.edge(), 1.1f);
        Vfx.pulse(s, hand, dir, p, 0.7, 3);
    }

    /** One tick of the flask's flight: venom dripping off it in strings, a green glow round it. */
    static void fly(Sink s, V at, Palette p, long now) {
        s.dust(at.add(V.random(), 0.08), p.core(), p.body(), 1.1f);
        s.trail(at.up(-0.15), at.up(-1.2).add(V.random(), 0.1), p.body(), 7);
        if (now % 2 == 0) s.trail(at, at.up(-0.8), p.edge(), 5);
    }

    /** The flask bursting: a splash of venom thrown out over the pool, glass glinting, a wave to its edge. */
    static void splash(Sink s, V c, double r, Palette p) {
        V mid = c.up(0.4);
        s.spawn(Kind.FLASH, mid, 1, 0, 0, p.body());
        Vfx.shell(s, mid, 0.4, 14, p.core(), p.body(), 1.5f);
        for (int i = 0; i < 18; i++) {
            double a = Math.PI * 2 * i / 18;
            V d = new V(Math.cos(a), 0, Math.sin(a));
            s.trail(mid.up(0.3), c.add(d, r * (0.5 + 0.12 * (i % 4))).up(0.1), i % 3 == 0 ? p.core() : p.body(), 5 + i % 3);
        }
        s.later(1, () -> Vfx.shockwave(s, c, p, r + 0.3, 5));
        s.later(3, () -> Vfx.sparkle(s, mid, mid.up(2), p, 0.5, 3));
    }

    /** One tick of the pool: fumes curling up off it, dark bubbles at its surface, its edge drawn now and then. */
    static void fumes(Sink s, V c, double r, Palette p, long age) {
        java.util.concurrent.ThreadLocalRandom rnd = java.util.concurrent.ThreadLocalRandom.current();
        for (int i = 0; i < 2; i++) {
            double a = rnd.nextDouble(Math.PI * 2), d = r * Math.sqrt(rnd.nextDouble());
            V at = c.add(new V(Math.cos(a), 0, Math.sin(a)), d).up(0.15);
            s.trail(at, at.up(rnd.nextDouble(1.0, 1.8)).add(V.random(), 0.2), i == 0 ? p.body() : p.core(), rnd.nextInt(12, 20));
        }
        if (age % 3 == 0) {
            double a = rnd.nextDouble(Math.PI * 2), d = r * Math.sqrt(rnd.nextDouble());
            s.dust(c.add(new V(Math.cos(a), 0, Math.sin(a)), d).up(0.12), p.edge(), p.edge(), 1.3f);
        }
        if (age % 20 == 0) Vfx.ring(s, c.up(0.12), V.UP, r, 28, p.body(), p.edge(), 0.9f, age * 0.1);
    }

    /** A bubble of the pool popping. */
    static void pop(Sink s, V at, Palette p) {
        for (int i = 0; i < 5; i++) s.trail(at, at.add(V.random(), 0.45).up(0.2), i % 2 == 0 ? p.core() : p.body(), 4);
    }
}
