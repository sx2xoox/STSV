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
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * 천검 (skyblade): a long sword of white light, and more swords waiting in the air behind its holder.
 * <ul>
 *   <li>passive 떠도는 검: every few sword hits a light sword appears floating behind their back (a fan of up to three)</li>
 *   <li>active 검 날리기: the floating swords turn on the enemy and fly at them one after another, homing</li>
 *   <li>ultimate 일섬: at once, the holder flashes forward along their aim, cutting everyone on the way and throwing
 *       them up; a streak of white light hangs on the path for a moment</li>
 * </ul>
 * Colour language: sky blue, white light, a pale gold for the guard. Its own sounds: skyblade.summon, .launch, .hit,
 * .descend (the great sword forming), .slam.
 */
public final class Skyblade extends Ability {

    private static final int SKY = 0x90CAF9, WHITE = 0xFFFFFF, GILT = 0xFFE9A8, DEEP = 0x3D7CC9;
    /** The floating swords' places behind the back: (to the side, up, back) in blocks, and their lean (radians). */
    private static final double[][] FAN = {{0, 2.05, 0.55, 0}, {-0.75, 1.75, 0.6, 0.38}, {0.75, 1.75, 0.6, -0.38}};

    private final List<ItemDisplay> floating = new ArrayList<>();
    private int hits;
    private ToolsE fx;

    private ToolsE fx() {
        if (fx == null) fx = new ToolsE(ctx);
        return fx;
    }

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.45f, 1.45f);
        Fx.sound(me.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.3f, 1.9f);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.6f, 1.7f);
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.7f, 2f);
        Fx.sound(at, "skyblade.hit", 0.5f, 1.25f);
        Fx.particle(at, Particle.FLASH, 1, 0, 0, SKY);
        Fx.dust(at, SKY, 1.1f, 5, 0.25);
        ToolsE.fade(at, WHITE, SKY, 1f, 4, 0.3);
        Fx.particle(at, Particle.END_ROD, 4, 0.15, 0.08);
        Fx.particle(at, Particle.CRIT, 6, 0.2, 0.25);
        if (++hits % p.integer("hits_per_sword") == 0 && floating.size() < p.integer("max_swords")) summon();
    }

    /** One more light sword behind the back: it rises out of a glint into its place in the fan. */
    private void summon() {
        Player me = ctx.player();
        Location at = place(me, floating.size(), ctx.now());
        ItemDisplay d = Models.show(ctx, at, "ability_fx_skysword", Material.END_ROD, 0.01f);
        floating.add(d);
        float lean = (float) FAN[floating.size() - 1][3];
        ctx.later(1, () -> Models.pose(d, new Vector3f(), new Quaternionf().rotateZ(lean), 1f, 6));
        // it is drawn out of the air, motes streaming in to it, a ring of light as it takes its place
        forge(VfxWorld.active(ctx), VfxWorld.v(at), ctx.spec().palette());
        Fx.sound(at, "skyblade.summon", 0.9f, 1f + 0.08f * floating.size());
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 1.6f);
        Fx.sound(at, Sound.ITEM_TRIDENT_RETURN, 0.6f, 1.6f);
    }

    /** Where floating sword i hangs: behind the back, bobbing, turned with its holder. */
    private static Location place(Player me, int i, long now) {
        Location l = me.getLocation();
        double yaw = Math.toRadians(l.getYaw());
        Vector fwd = new Vector(-Math.sin(yaw), 0, Math.cos(yaw)), right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        double[] f = FAN[Math.min(i, FAN.length - 1)];
        Location at = l.clone().add(right.multiply(f[0])).add(fwd.multiply(-f[2])).add(0, f[1] + 0.07 * Math.sin(now * 0.12 + i * 2.1), 0);
        at.setYaw(l.getYaw());
        at.setPitch(0);
        return at;
    }

    @Override
    public void tick(long now) {
        Player me = ctx.player();
        // the next sword gathering: a glint in its place behind the back, brighter with each hit towards it
        int per = p.integer("hits_per_sword"), toward = hits % per;
        if (toward > 0 && floating.size() < p.integer("max_swords") && now % 4 == 0) {
            Location next = place(me, floating.size(), now);
            Fx.dust(next, toward * 2 >= per ? WHITE : SKY, 0.4f + 0.25f * toward, toward, 0.12);
        }
        if (floating.isEmpty()) return;
        for (int i = 0; i < floating.size(); i++) {
            ItemDisplay d = floating.get(i);
            Location at = place(me, i, now);
            Models.glide(d, at, 2);
            if ((now + i * 5) % 12 == 0) Fx.dust(at.clone().add(0, 0.6, 0), i % 2 == 0 ? SKY : WHITE, 0.7f, 1, 0.1);
            if ((now + i * 7) % 20 == 0) Fx.particle(at.clone().add(0, -0.4, 0), Particle.END_ROD, 1, 0.05, 0.01);
        }
        // a full fan: a faint halo of light behind the shoulders
        if (floating.size() >= p.integer("max_swords") && now % 6 == 0) {
            Location c = place(me, 0, now).add(0, -0.35, 0);
            double a = now * 0.08;
            for (int k = 0; k < 3; k++) {
                double b = a + k * Math.PI * 2 / 3;
                Fx.dust(c.clone().add(Math.cos(b) * 0.55 * Math.cos(Math.toRadians(c.getYaw())), Math.sin(b) * 0.55,
                        Math.cos(b) * 0.55 * Math.sin(Math.toRadians(c.getYaw()))), GILT, 0.6f, 1, 0);
            }
        }
    }

    @Override
    public Result active() {
        floating.removeIf(d -> !d.isValid());
        if (floating.isEmpty()) return Result.fail("떠도는 검이 없음");
        Player me = ctx.player();
        LivingEntity aim = ctx.enemyInSight(p.num("blade_range"), 1.2);
        List<ItemDisplay> go = new ArrayList<>(floating);
        floating.clear();
        Fx.sound(me.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, 0.9f, 1.5f);
        Fx.sound(me.getLocation(), "skyblade.summon", 1f, 0.85f);
        // the sword hand thrown forward: a line of light out of it towards the mark
        Location eye = me.getEyeLocation();
        Location mark = aim != null && aim.isValid() ? Ctx.middle(aim) : eye.clone().add(eye.getDirection().multiply(8));
        Sink s = VfxWorld.active(ctx);
        Palette pal = ctx.spec().palette();
        point(s, VfxWorld.v(eye.clone().add(eye.getDirection().multiply(1)).add(0, -0.3, 0)), VfxWorld.v(mark), pal);
        for (int i = 0; i < go.size(); i++) {
            ItemDisplay d = go.get(i);
            // each one turns to point the way it flies, flashes, then leaves a beat after the one before
            Models.pose(d, new Vector3f(), new Quaternionf().rotateX((float) Math.PI / 2), 1.1f, 3);
            s.spawn(Kind.FLASH, VfxWorld.v(d.getLocation()), 1, 0, 0, pal.body());
            ctx.later(2 + i * 4, () -> launch(d, aim));
        }
        return Result.ok();
    }

    private void launch(ItemDisplay d, LivingEntity aim) {
        if (!d.isValid()) return;
        Player me = ctx.player();
        Location from = d.getLocation();
        Vector dir = aim != null && aim.isValid() ? Ctx.middle(aim).toVector().subtract(from.toVector()) : me.getEyeLocation().getDirection();
        Fx.sound(from, Sound.ITEM_TRIDENT_THROW, 1f, 1.3f);
        Fx.sound(from, "skyblade.launch", 1f, 1f);
        Sink s = VfxWorld.active(ctx);
        Palette pal = ctx.spec().palette();
        Vfx.pulse(s, VfxWorld.v(from), VfxWorld.v(dir), pal, 0.7, 3);
        Location[] last = {from.clone()};
        ctx.projectile(from, dir).speed(p.num("blade_speed")).homing(p.num("blade_homing")).radius(0.5).range(p.num("blade_range"))
                .look(at -> d)
                .trail(at -> {
                    // a streak of light behind it, the afterimages fading white to sky
                    streak(s, VfxWorld.v(last[0]), VfxWorld.v(at), pal);
                    last[0] = at.clone();
                })
                .onHit((t, at) -> {
                    ctx.damageShot(t, p.num("blade_damage"), Hit.Kind.ACTIVE);
                    pierce(s, VfxWorld.v(at), VfxWorld.v(last[0]), VfxWorld.v(t.getLocation()), pal);
                    Fx.sound(at, "skyblade.hit", 1.1f, 1f);
                    Fx.sound(at, Sound.ITEM_TRIDENT_HIT, 1f, 1.3f);
                    Fx.sound(at, Sound.BLOCK_GLASS_BREAK, 0.6f, 1.6f);
                    fx().light(at, 12, 4);
                    Fx.hitStop(ctx, t, 2, null);
                })
                .onEnd(at -> {
                    Vfx.sparkle(s, VfxWorld.v(at), VfxWorld.v(ctx.player().getEyeLocation()), pal, 0.4, 4);
                    Fx.sound(at, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 0.6f, 1.6f);
                })
                .launch();
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location from = me.getLocation();
        Vector dir = from.getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) return Result.fail("갈 곳이 없음");
        dir.normalize();
        Location to = ctx.blinkSpot(from, dir, p.num("slash_length"), false);
        if (to == null) return Result.fail("앞이 막힘");
        double len = Math.max(1, to.toVector().subtract(from.toVector()).setY(0).length()), half = p.num("slash_width") / 2;
        // the cut is resolved before the step: everyone on the path, struck once
        Shape path = Shape.line(dir, len + 1, half);
        Sink s = VfxWorld.ult(ctx);
        Palette pal = ctx.spec().palette();
        Location a = from.clone().add(0, 1.1, 0), b = to.clone().add(0, 1.1, 0);
        for (LivingEntity t : ctx.enemiesIn(path, from)) {
            ctx.damage(t, p.num("slash_damage"), Hit.Kind.ULTIMATE);
            ctx.knockUp(t, 0.8, p.ticks("slash_lift"));
            Location m = Ctx.middle(t);
            s.later(2, () -> Vfx.strike(s, VfxWorld.v(m), VfxWorld.v(m).add(VfxWorld.v(dir), -1).up(0.6), pal, 2));
        }
        ctx.teleport(me, to);
        me.setFallDistance(0);
        // one cut of light along the path: the body's afterimages, then the line itself blazing and breaking up
        cut(s, VfxWorld.v(from), VfxWorld.v(to), pal);
        Fx.sound(from, "skyblade.slam", 1.6f, 1.2f);
        Fx.sound(to, Sound.ITEM_TRIDENT_RIPTIDE_1, 1.2f, 1.4f);
        Fx.sound(to, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.4f, 0.7f);
        Fx.shakeAround(b, 6, ctx.others());
        return Result.ok();
    }

    @Override
    public void end() {
        for (ItemDisplay d : floating) if (d.isValid()) d.remove();
        floating.clear();
        if (fx != null) fx.restore();
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: drawn through a sink, so a test draws them as the match does)
    // ------------------------------------------------------------------------------------------

    /** A sword drawn out of the air: motes streaming in, then a ring of light as it takes its place. */
    static void forge(Sink s, V at, Palette p) {
        Vfx.gather(s, at, p, 0.8, 4);
        s.later(4, () -> {
            s.spawn(Kind.FLASH, at, 1, 0, 0, p.body());
            Vfx.pulse(s, at, V.UP, p, 0.9, 3);
        });
    }

    /** The sword hand thrown forward: three motes of light running out to the mark. */
    static void point(Sink s, V hand, V mark, Palette p) {
        for (int i = 0; i < 3; i++) s.later(i, () -> s.trail(hand, mark.add(V.random(), 0.15), p.core(), 4));
    }

    /** A sword in flight (last tick at prev, now at at): a hard white edge and a sky-blue streak behind it. */
    static void streak(Sink s, V prev, V at, Palette p) {
        s.dust(at, p.core(), p.body(), 1.0f);
        s.trail(prev, at, p.core(), 2);
        for (int i = 0; i < 3; i++) {
            V o = prev.lerp(at, Math.random());
            s.trail(o, o.add(V.random(), 0.2), i == 0 ? p.body() : p.edge(), 5);
        }
    }

    /** A sword strikes home: the blow, glints off it, a thin ring off the floor round them. */
    static void pierce(Sink s, V at, V from, V feet, Palette p) {
        Vfx.strike(s, at, from, p, 1.2);
        s.later(1, () -> Vfx.pulse(s, feet.up(0.15), V.UP, p, 1.6, 4));
        s.later(2, () -> Vfx.sparkle(s, at, from, p, 0.6, 5));
    }

    /** 일섬: afterimages along the path, then a line of light blazing along it and breaking into motes. */
    static void cut(Sink s, V from, V to, Palette p) {
        V a = from.up(1.1), b = to.up(1.1);
        s.spawn(Kind.FLASH, a, 1, 0, 0, p.body());
        Vfx.dash(s, from, to, p, 1.8);
        s.later(1, () -> {
            Vfx.beam(s, a, b, p, 0.45, 5);
            s.spawn(Kind.FLASH, b, 1, 0, 0, p.body());
            s.spawn(Kind.SWEEP, b, 2, 0.4, 0, 0);
        });
    }
}
