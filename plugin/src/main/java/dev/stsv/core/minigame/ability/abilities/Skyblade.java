package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.Tint;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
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
        ctx.cast(Limits.Tier.ACTIVE).play(Place.facing(VfxWorld.v(at), VfxWorld.v(me.getLocation().getDirection())), forge(ctx.spec().palette()));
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
        Palette pal = ctx.spec().palette();
        V hand = VfxWorld.v(eye.clone().add(eye.getDirection().multiply(1)).add(0, -0.3, 0)), to = VfxWorld.v(mark).sub(hand);
        ctx.cast(Limits.Tier.ACTIVE).play(Place.look(hand, to), point(pal, to.len()));
        for (int i = 0; i < go.size(); i++) {
            ItemDisplay d = go.get(i);
            // each one turns to point the way it flies, flashes, then leaves a beat after the one before
            Models.pose(d, new Vector3f(), new Quaternionf().rotateX((float) Math.PI / 2), 1.1f, 3);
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
        Palette pal = ctx.spec().palette();
        Cast cast = ctx.cast(Limits.Tier.ACTIVE);
        double speed = p.num("blade_speed"), range = p.num("blade_range");
        cast.play(Place.look(VfxWorld.v(from), VfxWorld.v(dir)), List.of(Looks.ring("ring", pal, new V(0, 0, 0.2), Turn.none(), 0.2, 1.0, 3)));
        Location[] last = {from.clone()};
        ctx.projectile(from, dir).speed(speed).homing(p.num("blade_homing")).radius(0.5).range(range)
                .look(at -> d)
                .ride(cast, flight(pal, (int) Math.ceil(range / speed) + 2))
                .trail(at -> last[0] = at.clone())
                .onHit((t, at) -> {
                    ctx.damageShot(t, p.num("blade_damage"), Hit.Kind.ACTIVE);
                    V back = VfxWorld.v(last[0]).sub(VfxWorld.v(at));
                    cast.play(Place.look(VfxWorld.v(at), back), pierce(pal, at.getY() - t.getLocation().getY(), ctx.now()));
                    Fx.sound(at, "skyblade.hit", 1.1f, 1f);
                    Fx.sound(at, Sound.ITEM_TRIDENT_HIT, 1f, 1.3f);
                    Fx.sound(at, Sound.BLOCK_GLASS_BREAK, 0.6f, 1.6f);
                    fx().light(at, 12, 4);
                    Fx.hitStop(ctx, t, 2, null);
                })
                .onEnd(at -> {
                    cast.play(Place.at(VfxWorld.v(at)), List.of(Looks.flash(pal, new V(0, 0, 0), 1.2, 1)));
                    Fx.particle(at, Particle.END_ROD, 3, 0.1, 0.05);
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
        Cast cast = ctx.cast(Limits.Tier.ULTIMATE);
        Palette pal = ctx.spec().palette();
        Location b = to.clone().add(0, 1.1, 0);
        V way = VfxWorld.v(dir);
        // one cut of light along the path, then the cut opening on everyone it passed through
        cast.play(Place.facing(VfxWorld.v(from), way), cut(pal, len));
        for (LivingEntity t : ctx.enemiesIn(path, from)) {
            ctx.damage(t, p.num("slash_damage"), Hit.Kind.ULTIMATE);
            ctx.knockUp(t, 0.8, p.ticks("slash_lift"));
            cast.play(Place.facing(VfxWorld.v(Ctx.middle(t)), way), Sprite.delayed(wound(pal, ctx.now() + t.getEntityId()), 2));
        }
        ctx.teleport(me, to);
        me.setFallDistance(0);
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
    // The looks (pure sprite timelines: previewed by StageLooksTest)
    // ------------------------------------------------------------------------------------------

    /**
     * A sword drawn out of the air (origin: its place, upright): a star, a jagged burst of light and a ring opening
     * round it, lines flying off, a broad blade of light closing to the sword and lingering as a thin line. 5 sprites.
     */
    static List<Sprite> forge(Palette p) {
        Quaternionf up = Turn.y(45);
        Pose blade = Pose.of(0, 0.1, 0, up, 0.9, 3.4, 0.9);
        return List.of(Looks.flash(p, new V(0, 0, 0), 2.0, 1), Looks.burst(p, new V(0, 0, 0), Turn.none(), 1.9, 0).rank(1),
                Looks.ring("shock", p, new V(0, 0, 0), Turn.none(), 0.15, 1.2, 4).rank(1), Looks.lines(p, new V(0, 0, 0), Turn.none(), 1.0, 3.0, 4),
                Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(blade.scaled(1.4, 0.3, 1.4)).to(blade, 2).recolor(Tint.of(p)).hold(1)
                        .recolor(Tint.cool(p)).to(blade.scaled(0.1, 1.2, 0.1), 3));
    }

    /**
     * The sword hand thrown forward (origin: the hand, +z to the mark len away): a lance of light snapping out to the
     * mark and thinning away, the air popped open at the hand, a ring and a star on the mark: the order to go. 5 sprites.
     */
    static List<Sprite> point(Palette p, double len) {
        Quaternionf q = Turn.forward();
        Pose line = Pose.of(0, 0, len / 2, q, 0.75, len, 0.75), core = Pose.of(0, 0, len / 2, q, 0.3, len, 0.3);
        Pose b0 = Pose.of(0, 0, 0.3, q, 0.6, 0.6, 0.6), b1 = Pose.of(0, 0, 1.2, q, 1.7, 1.4, 1.7);
        V mark = new V(0, 0, len);
        return List.of(Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(line.scaled(1, 0.15, 1).at(0, 0, len * 0.08)).to(line, 2).recolor(Tint.of(p)).hold(1)
                        .recolor(Tint.cool(p)).to(line.scaled(0.1, 1, 0.1), 3),
                Sprite.fx("beam").tint(Tint.hot(p)).rank(0).from(core.scaled(1, 0.15, 1).at(0, 0, len * 0.08)).to(core, 2).hold(3).to(core.scaled(0.1, 1, 0.1), 3),
                Sprite.fx("bow").tint(Tint.hot(p)).rank(1).from(b0).to(b1, 2).recolor(Tint.cool(p)).to(b1.moved(0, 0, 0.8).scaled(1.3, 0.25, 1.3), 3),
                Looks.flash(p, mark, 1.8, 2).at(2), Looks.ring("ring", p, mark, Turn.none(), 0.2, 1.1, 4).at(2).rank(1));
    }

    /**
     * A sword in flight (rides on it, +z along its flight) for life ticks: a broad blade of light round it, the air
     * torn open at its point, a ball of light on it (bright from every side), a long white streak inside a wide blue
     * one behind. 5 sprites.
     */
    static List<Sprite> flight(Palette p, int life) {
        Quaternionf q = Turn.forward();
        Pose aura = Pose.of(0, 0, 0.2, q, 1.7, 3.6, 1.7), tail = Pose.of(0, 0, -2.9, q, 0.6, 5.4, 0.6), wide = Pose.of(0, 0, -2.0, q, 1.5, 3.8, 1.5),
                nose = Pose.of(0, 0, 1.2, q, 1.9, 1.6, 1.9);
        return List.of(Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(aura.scaled(0.4)).to(aura, 2).hold(life),
                Looks.pulse(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0), Pose.of(0, 0, 0.5, Turn.none(), 1.3), 1.25, 6, life),
                Sprite.fx("bow").tint(Tint.of(p)).rank(1).from(nose.scaled(0.4)).to(nose, 2).hold(life),
                Sprite.fx("streak").tint(Tint.hot(p)).rank(0).from(tail.scaled(1, 0.1, 1).at(0, 0, -0.3)).to(tail, 3).hold(life),
                Sprite.fx("streak").tint(Tint.of(p)).rank(1).from(wide.scaled(1, 0.1, 1).at(0, 0, -0.3)).to(wide, 3).hold(life));
    }

    /**
     * A sword strikes home (origin: where, +z back the way it came; drop: how far the floor is under it): a flash, a
     * jagged burst and a shock ring thrown back, lines flying off, the blade of light going on through and out of the
     * back, splinters of light tossed off, a ring over the floor. 10 sprites.
     */
    static List<Sprite> pierce(Palette p, double drop, long seed) {
        List<Sprite> out = new ArrayList<>();
        V at = new V(0, 0, 0.2);
        out.add(Looks.flash(p, at, 2.8, 1));
        out.add(Looks.burst(p, at, Turn.none(), 2.6, 1));
        out.add(Looks.ring("shock", p, at, Turn.none(), 0.2, 1.4, 3).rank(1));
        out.add(Looks.lines(p, at.add(new V(0, 0, 0.1)), Turn.none(), 1.4, 3.8, 3));
        Quaternionf back = Turn.backward();
        Pose out0 = Pose.of(0, 0, -0.4, back, 1.0, 0.8, 1.0), out1 = Pose.of(0, 0, -1.7, back, 1.5, 3.2, 1.5);
        out.add(Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(out0).to(out1, 2).recolor(Tint.of(p)).hold(1).recolor(Tint.cool(p))
                .to(out1.scaled(0.1, 1.15, 0.1).moved(0, 0, -0.5), 3));
        java.util.Random rnd = new java.util.Random(seed);
        for (int i = 0; i < 4; i++) {
            V d = new V(Math.cos(i * 1.57 + 0.5), Math.sin(i * 1.57 + 0.5), 0.5).norm();
            out.add(Looks.toss(Sprite.fx("shard").tint(i % 2 == 0 ? Tint.hot(p) : Tint.of(p)).rank(2), at, d.mul(0.24).up(0.1), 0.05, 8, 0.7, rnd));
        }
        out.add(Looks.ring("ring", p, new V(0, -drop + 0.1, 0), Turn.zTo(V.UP), 0.3, 1.9, 4).at(1).rank(2));
        return out;
    }

    /**
     * 일섬 (origin: where the dash starts, on the floor, +z along it): the dash's blade of light along the path, and
     * over it one great crescent sweeping the whole length a blink later.
     */
    static List<Sprite> cut(Palette p, double len) {
        List<Sprite> out = new ArrayList<>(Looks.dash(p, len, 1.1));
        // the great cut: a crescent lying along the path, leaning, its bow to the left, sweeping through
        Quaternionf lie = Turn.of(Turn.z(18), Turn.floor());
        double d = len * 1.25;
        Pose a = Pose.of(0, 1.15, len * 0.3, Turn.of(lie, Turn.z(-125)), d * 0.5), b = Pose.of(0, 1.15, len * 0.5, Turn.of(lie, Turn.z(-55)), d),
                c = Pose.of(0, 1.2, len * 0.56, Turn.of(lie, Turn.z(-30)), d * 1.06);
        out.add(Sprite.fx("crescent").tint(Tint.hot(p)).rank(0).at(1).from(a).to(b, 2).recolor(Tint.of(p)).to(c, 2)
                .swap("crescent_thin").recolor(Tint.cool(p)).to(c.turned(Turn.z(14)).scaled(1.04), 3));
        return out;
    }

    /** The cut opening on a body it passed through (origin: its middle, +z along the dash): a slanting line of light, a flash, splinters. */
    static List<Sprite> wound(Palette p, long seed) {
        Pose line = Pose.of(0, 0, 0, Turn.of(Turn.y(90), Turn.z(55)), 0.6, 3.4, 0.6);
        List<Sprite> out = new ArrayList<>();
        out.add(Sprite.fx("lance").tint(Tint.hot(p)).rank(0).from(line.scaled(1.6, 0.2, 1.6)).to(line, 1).hold(2).recolor(Tint.of(p)).to(line.scaled(0.1, 1.2, 0.1), 3));
        out.add(Looks.flash(p, new V(0, 0, 0), 2.2, 1));
        out.addAll(Looks.spikes(p, new V(0, 0, 0), 5, 1.3, 0.22, seed));
        return out;
    }
}
