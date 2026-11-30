package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.AirJump;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 바람술사 (wind): a great feather fan; the wind carries its holder and throws everyone else about.
 * <ul>
 *   <li>passive 가벼운 몸: a second jump in the air (a fresh press of jump while airborne: a puff of wind underfoot)</li>
 *   <li>active 돌풍: one sweep of the fan: a cone of wind in front hurts and hurls enemies away, and the holder leaps
 *       forward on it; the landing puffs out and hurts again (the second jump given back)</li>
 *   <li>ultimate 회오리: a tornado stands at once where they looked: everyone inside is torn up and hurt, held whirling
 *       in the funnel, then slammed into the ground</li>
 * </ul>
 * Colour language: mint wind, white gusts, a touch of leaf green.
 */
public final class Wind extends Ability {

    private static final int MINT = 0x9BE7C4, WHITE = 0xFFFFFF, LEAF = 0x5FAF6A, SKY = 0xD9FFF0;
    private static final String RING = "ability_fx_wind_ring";
    private static final Material[] DEBRIS = {Material.OAK_LEAVES, Material.SHORT_GRASS, Material.COARSE_DIRT, Material.CHERRY_LEAVES};

    private final AirJump air = new AirJump();

    // ------------------------------------------------------------------------------------------
    // Passive: 가벼운 몸
    // ------------------------------------------------------------------------------------------

    @Override
    public void tick(long now) {
        Player me = ctx.player();
        // the second jump in hand while airborne: a feather of mint wind drifting under the feet
        if (now % 3 == 0 && air.ready() && !((org.bukkit.entity.Entity) me).isOnGround())
            ToolsB.fade(me.getLocation().add(0, -0.05, 0), MINT, SKY, 0.8f, 2, 0.25);
        if (!air.poll(me) || !ctx.status().canMove(me)) return;
        Vector look = me.getLocation().getDirection().setY(0);
        Vector push = look.lengthSquared() < 1e-6 ? new Vector() : look.normalize().multiply(p.num("air_jump_forward"));
        ctx.dash(push.setY(p.num("air_jump_power")));
        Location feet = me.getLocation();
        Fx.sound(feet, Sound.ENTITY_BREEZE_JUMP, 0.8f, 1.3f);
        Fx.sound(feet, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.35f, 1.6f);
        Fx.sound(feet, "wind.jump", 0.8f, 1f);
        ToolsB.ringModel(ctx, feet.clone().add(0, -0.1, 0), RING, Material.LIME_STAINED_GLASS_PANE, 0.3, 1.3, 4, 8);
        Fx.particle(feet, Particle.SMALL_GUST, 3, 0.2, 0);
        Fx.ring(feet.clone().add(0, 0.05, 0), 0.7, 14, MINT, 1f);
        Fx.ring(feet.clone().add(0, -0.15, 0), 1.0, 16, WHITE, 0.7f);
    }

    // ------------------------------------------------------------------------------------------
    // The fan
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_BREEZE_SHOOT, 0.35f, 1.6f);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.3f, 1.8f);
        // the fan's flick: a puff of mint fading to sky in front of the chest
        Location eye = me.getEyeLocation();
        ToolsB.fade(eye.clone().add(eye.getDirection().multiply(1.1)).add(0, -0.3, 0), MINT, SKY, 0.9f, 4, 0.18);
    }

    @Override
    public void bolt(Projectile shot) {
        shot.trail(at -> {
            // a little ring of wind turning about its flight, a white streak behind
            Vector f = at.getDirection();
            Vector u = Math.abs(f.getY()) > 0.9 ? new Vector(1, 0, 0) : new Vector(0, 1, 0);
            Vector a = f.clone().crossProduct(u).normalize(), b = f.clone().crossProduct(a).normalize();
            double spin = ctx.now() * 0.9;
            for (int i = 0; i < 5; i++) {
                double t = spin + i * Math.PI * 2 / 5;
                Fx.dust(at.clone().add(a.clone().multiply(Math.cos(t) * 0.28)).add(b.clone().multiply(Math.sin(t) * 0.28)), i % 2 == 0 ? MINT : WHITE,
                        0.7f, 1, 0);
            }
            Fx.dust(at.clone().subtract(f.clone().multiply(0.5)), SKY, 0.5f, 1, 0.02);
        }).onEnd(at -> {
            Fx.particle(at, Particle.SMALL_GUST, 1, 0, 0);
            Fx.ring(at, 0.5, 10, MINT, 0.8f);
            ToolsB.fade(at, WHITE, MINT, 0.9f, 5, 0.2);
        });
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.ring(at, 0.6, 12, MINT, 1f);
        Fx.ring(at.clone().add(0, 0.25, 0), 0.9, 14, WHITE, 0.6f);
        Fx.soundVaried(at, Sound.ENTITY_BREEZE_DEFLECT, 0.5f, 1.5f);
        Fx.sound(at, "wind.jump", 0.45f, 1.5f);
        ToolsB.fade(at, WHITE, MINT, 1f, 6, 0.3);
    }

    // ------------------------------------------------------------------------------------------
    // Active: 돌풍
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location c = me.getLocation();
        Vector f = c.getDirection().setY(0);
        if (f.lengthSquared() < 1e-6) f = new Vector(0, 0, 1);
        f.normalize();
        double len = p.num("gust_length"), half = p.num("gust_angle") / 2;
        Fx.sound(c, Sound.ENTITY_BREEZE_WIND_BURST, 1.2f, 0.8f);
        Fx.sound(c, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1f, 0.7f);
        Fx.sound(c, Sound.ITEM_ELYTRA_FLYING, 0.5f, 1.8f);
        Fx.sound(c, "wind.gust", 1.3f, 1f);
        Vector dir = f.clone();
        // the gust itself: a crescent of wind thrown out across the cone, growing as it goes, gone at its end
        Location g = c.clone().add(0, 1.0, 0).add(dir.clone().multiply(1.0));
        g.setDirection(dir);
        g.setPitch(0);
        ItemDisplay wave = ctx.track(Models.show(ctx, g, "ability_fx_wind_gust", Material.WHITE_STAINED_GLASS_PANE, 1.2f), 9);
        ctx.later(1, () -> {
            Models.pose(wave, new Vector3f(), new Quaternionf(), (float) (len * 0.9), 6);
            Models.glide(wave, g.clone().add(dir.clone().multiply(len * 0.75)), 6);
        });
        ctx.later(6, () -> Models.pose(wave, new Vector3f(0, 0.6f, 0), new Quaternionf(), (float) len * 0.02f, 3));
        ToolsB.ringModel(ctx, c.clone().add(0, 0.06, 0), RING, Material.LIME_STAINED_GLASS_PANE, 0.4, 1.8, 4, 9);
        ToolsB.crack(c, 12, 0.4);
        // the gust: arcs of wind rushing out across the cone over a few ticks
        ctx.repeat(5, 1, (task, i) -> {
            double r = len * (i + 1) / 5;
            double base = Math.atan2(dir.getZ(), dir.getX()), h = Math.toRadians(half);
            int n = 6 + i * 3;
            for (int k = 0; k <= n; k++) {
                double a = base - h + 2 * h * k / n;
                Location at = c.clone().add(Math.cos(a) * r, 1.0 + Math.sin(k * 1.7 + i) * 0.35, Math.sin(a) * r);
                Fx.dust(at, k % 3 == 0 ? WHITE : MINT, 1.3f, 1, 0.05);
                if (k % 4 == i % 4) Fx.particle(at, Particle.CLOUD, 1, 0.05, 0.08);
            }
            if (i == 2) Fx.particle(c.clone().add(dir.clone().multiply(r)).add(0, 1, 0), Particle.GUST, 1, 0, 0);
        });
        for (LivingEntity t : ctx.enemiesIn(Shape.cone(f, half, len), c)) {
            ctx.damage(t, p.num("gust_damage"), Hit.Kind.ACTIVE);
            Vector away = t.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() < 1e-6) away = dir.clone();
            Fx.hitStop(ctx, t, 2, away.normalize().multiply(p.num("gust_push")).setY(0.45));
            Fx.particle(Ctx.middle(t), Particle.GUST, 1, 0, 0);
            ToolsB.fade(Ctx.middle(t), WHITE, LEAF, 1.1f, 8, 0.35);
            Fx.sound(t.getLocation(), Sound.ENTITY_BREEZE_DEFLECT, 0.8f, 0.8f);
        }
        // the leap: forward on the gust's back, low and fast, and the second jump given back for the landing
        ctx.dash(dir.clone().multiply(p.num("gust_leap")).setY(0.42));
        air.recharge();
        Fx.particle(c.clone().add(0, 0.2, 0), Particle.CLOUD, 12, 0.3, 0.06);
        ctx.every(4, 1, (task, i) -> {
            Player m = ctx.player();
            if (!m.isValid() || i > 30) {
                task.cancel();
                return;
            }
            if (!((org.bukkit.entity.Entity) m).isOnGround()) return;
            task.cancel();
            land(m.getLocation());
        });
        return Result.ok();
    }

    /** The leap's landing: a puff of wind round the feet that hurts and pops up everyone close. */
    private void land(Location at) {
        double r = p.num("land_radius");
        Fx.sound(at, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1f, 1.1f);
        Fx.particle(at.clone().add(0, 0.3, 0), Particle.GUST, 1, 0, 0);
        ToolsB.ringModel(ctx, at.clone().add(0, 0.06, 0), RING, Material.LIME_STAINED_GLASS_PANE, 0.4, r * 1.2, 4, 8);
        for (LivingEntity t : ctx.enemiesNear(at.clone().add(0, 1, 0), r)) {
            ctx.damage(t, p.num("land_damage"), Hit.Kind.ACTIVE);
            ctx.knock(t, at, 0.5, 0.5);
            Fx.particle(Ctx.middle(t), Particle.SMALL_GUST, 2, 0.3, 0);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Ultimate: 회오리
    // ------------------------------------------------------------------------------------------

    private Location aim(double range) {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        RayTraceResult r = ctx.world().rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
        Location at = r != null ? r.getHitPosition().toLocation(ctx.world()).subtract(eye.getDirection().multiply(0.4))
                : eye.clone().add(eye.getDirection().multiply(range));
        Location ground = ctx.standAt(at);
        for (int dy = 0; ground == null && dy < 12; dy += 2) ground = ctx.standAt(at.clone().subtract(0, dy, 0));
        return ground;
    }

    @Override
    public Result ultimate() {
        Location c = aim(p.num("tornado_range"));
        if (c == null || !ctx.host().inArena(c)) return Result.fail("회오리를 일으킬 곳이 없음");
        Fx.sound(ctx.player().getLocation(), "wind.inhale", 0.8f, 1.1f);
        tornado(c, p.num("tornado_radius"));
        return Result.ok();
    }

    private void tornado(Location c, double r) {
        int ticks = p.ticks("tornado_seconds");
        double pull = p.num("tornado_pull");
        Fx.sound(c, Sound.ENTITY_BREEZE_WIND_BURST, 1.5f, 0.5f);
        Fx.sound(c, Sound.ENTITY_BREEZE_WHIRL, 1.5f, 0.6f);
        Fx.sound(c, Sound.ITEM_ELYTRA_FLYING, 1.2f, 0.7f);
        Fx.sound(c, "wind.tornado", 1.6f, 0.9f);
        Map<UUID, Long> lifted = new HashMap<>();
        // the signature in two layers: a ring of wind thrown out over the ground, and the funnel rising at once
        ToolsB.shock(ctx, c.clone().add(0, 0.2, 0), r * 0.5, r * 1.3, 5, WHITE, MINT, 1.4f);
        Fx.shakeAround(c, r + 2, ctx.others());
        // everyone in reach is torn off the ground at once
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), c)) {
            ctx.damage(t, p.num("tornado_damage"), Hit.Kind.ULTIMATE);
            ctx.knockUp(t, p.num("tornado_lift"), p.ticks("tornado_seconds"));
            lifted.put(t.getUniqueId(), ctx.now());
            Fx.particle(Ctx.middle(t), Particle.SMALL_GUST, 2, 0.3, 0);
        }
        Location fc = c.clone();
        fc.setYaw(0);
        fc.setPitch(0);
        ItemDisplay funnel = ctx.track(Models.show(ctx, fc, "ability_fx_wind_tornado", Material.WHITE_STAINED_GLASS_PANE, 0.5f), ticks + 8);
        float big = (float) Math.max(3.5, r * 1.45);
        ctx.later(1, () -> Models.pose(funnel, new Vector3f(), new Quaternionf().rotateY(1.2f), big, 6));
        // debris torn up from the ground whirls up the funnel
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        List<BlockDisplay> bits = new ArrayList<>();
        for (int k = 0; k < 10; k++)
            bits.add(ctx.track(ctx.block(c, DEBRIS[k % DEBRIS.length].createBlockData(), (float) rnd.nextDouble(0.22, 0.45), false), ticks + 2));
        double[] phase = new double[bits.size()];
        for (int k = 0; k < phase.length; k++) phase[k] = rnd.nextDouble(0, 1);
        ctx.area(Shape.circle(r + 0.5), c).duration(ticks)
                .draw((ctr, age) -> {
                    double spin = age * 0.45;
                    // the funnel: spiral bands, narrow at the ground, wide at the top
                    for (int band = 0; band < 3; band++) {
                        for (int k = 0; k < 9; k++) {
                            double h = k * 0.7, w = 0.5 + h * 0.42;
                            double a = spin * (1.4 - k * 0.06) + band * Math.PI * 2 / 3 + k * 0.5;
                            Location at = ctr.clone().add(Math.cos(a) * w, h + 0.1, Math.sin(a) * w);
                            Fx.dust(at, (k + band) % 4 == 0 ? WHITE : MINT, 1.4f - k * 0.05f, 1, 0.04);
                        }
                    }
                    if (age % 3 == 0) Fx.particle(ctr.clone().add(0, 0.3, 0), Particle.CLOUD, 4, r * 0.25, 0.04);
                    if (age % 6 == 0) Fx.particle(ctr.clone().add(0, 2 + rnd.nextDouble() * 3, 0), Particle.SMALL_GUST, 1, 0.8, 0);
                    if (age % 20 == 0) Fx.sound(ctr, Sound.ENTITY_BREEZE_WHIRL, 1.3f, 0.6f + age * 0.004f);
                    if (age % 24 == 12) Fx.sound(ctr, "wind.tornado", 1.4f, 0.9f + (age % 48 == 12 ? 0.05f : 0f));
                    // the funnel model turning (a quarter turn every 4 ticks, eased) and following the centre
                    if (age % 4 == 0 && age > 6 && funnel.isValid()) {
                        Models.glide(funnel, ctr.clone(), 4);
                        Models.pose(funnel, new Vector3f(), new Quaternionf().rotateY((float) (age * 0.4)), big * (1 + 0.04f * (float) Math.sin(age * 0.3)), 4);
                    }
                    for (int k = 0; k < bits.size(); k++) {
                        BlockDisplay b = bits.get(k);
                        if (!b.isValid()) continue;
                        double t = (phase[k] + age * 0.012) % 1.0;
                        double h = t * 6, w = 0.6 + h * 0.4, a = spin * 1.2 + k * 2.4;
                        b.teleport(ctr.clone().add(Math.cos(a) * w, h, Math.sin(a) * w));
                    }
                    // the suck: round, in and held up in the funnel
                    if (age % 3 != 0) return;
                    for (LivingEntity t : ctx.enemiesNear(ctr.clone().add(0, 1, 0), r + 1.5)) {
                        Long up = lifted.get(t.getUniqueId());
                        if (up != null && ctx.now() - up < 6) continue;
                        Vector in = ctr.toVector().subtract(t.getLocation().toVector()).setY(0);
                        double d = in.length();
                        if (d < 0.3) continue;
                        in.normalize();
                        Vector round = new Vector(-in.getZ(), 0, in.getX());
                        Vector want = in.multiply(pull * Math.min(1, d / 1.5)).add(round.multiply(pull * 1.2));
                        t.setVelocity(want.setY(up != null ? 0.12 : 0));
                        t.setFallDistance(0);
                    }
                })
                .onEnd(ctr -> {
                    for (BlockDisplay b : bits) if (b.isValid()) b.remove();
                    if (funnel.isValid()) Models.pose(funnel, new Vector3f(0, 2f, 0), new Quaternionf().rotateY(4f), big * 1.6f * 0.02f, 6);
                    if (ctr == null) return;
                    Fx.sound(ctr, "wind.gust", 1.4f, 0.7f);
                    Fx.sound(ctr, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1.2f, 0.6f);
                    Fx.sound(ctr, Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1.2f, 0.6f);
                    // the slam: the funnel lets go and drives everyone in it into the ground
                    ToolsB.ringModel(ctx, ctr.clone().add(0, 0.08, 0), RING, Material.LIME_STAINED_GLASS_PANE, r * 0.4, r * 1.5, 5, 10);
                    Fx.particle(ctr.clone().add(0, 0.5, 0), Particle.CLOUD, 40, r * 0.5, 0.08);
                    for (LivingEntity t : ctx.enemiesNear(ctr.clone().add(0, 2, 0), r + 2.5)) {
                        if (!lifted.containsKey(t.getUniqueId()) && !ctx.enemiesIn(Shape.circle(r + 0.5), ctr).contains(t)) continue;
                        ctx.damage(t, p.num("tornado_slam"), Hit.Kind.ULTIMATE);
                        Fx.hitStop(ctx, t, 3, new Vector(0, -1.4, 0));
                        if (t instanceof Player tp) Fx.shake(tp);
                    }
                })
                .start();
    }
}
