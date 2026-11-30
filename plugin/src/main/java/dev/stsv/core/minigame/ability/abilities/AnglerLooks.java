package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.Tint;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/** 낚시꾼's looks (pure sprite timelines: previewed by StageLooksATest). Its image: the pack's harpoon on a taut white line, the pack's net, white water thrown up. */
final class AnglerLooks {

    private AnglerLooks() {}

    /** The net model's radius in blocks at size 1. */
    private static final double NET = 0.975;

    /** White water: a crown of it thrown up round at. */
    private static List<Sprite> spray(Palette p, V at, double r, int n, double h) {
        return StageKitA.crown("spike", Tint.hot(p), Tint.of(p), at, r, n, h, 0.5, 24, 1, 0);
    }

    /** The cast (origin: the rod's tip, +z along the throw): the whip of the rod: a star, a ring of spray, lines. */
    static List<Sprite> cast(Palette p) {
        return List.of(Looks.flash(p, StageKitA.O, 1.8, 1), Looks.ring("shock", p, new V(0, 0, 0.3), Turn.none(), 0.15, 1.0, 3).rank(1),
                Looks.lines(p, new V(0, 0, 0.3), Turn.none(), 1.0, 2.8, 3));
    }

    /** The hook in flight (rides on it, +z along its flight) for life ticks: the pack's harpoon, the air split at its point, a white wake behind. 4 sprites. */
    static List<Sprite> hook(Palette p, int life) {
        Quaternionf q = Turn.forward();
        Pose body = Pose.of(0, 0, 0, StageKitA.AHEAD, 2.1), nose = Pose.of(0, 0, 1.0, q, 1.5, 1.3, 1.5), wake = Pose.of(0, 0, -1.7, q, 0.9, 3.2, 0.9);
        return List.of(StageKitA.prop("angler_harpoon").from(body.scaled(0.5)).to(body, 1).hold(life),
                Sprite.fx("bow").tint(Tint.hot(p)).rank(1).from(nose.scaled(0.4)).to(nose, 2).hold(life),
                Sprite.fx("tail").tint(Tint.of(p)).rank(1).from(wake.scaled(1, 0.1, 1).at(0, 0, -0.2)).to(wake, 3).hold(life),
                Looks.pulse(Sprite.fx("flare").tint(Tint.hot(p)).camera().rank(2), Pose.of(0, 0, 0.9, Turn.none(), 0.9), 1.3, 4, life));
    }

    /** The line paying out (rides on the rod's tip, +z to the hook) for ticks at speed blocks a tick: one white thread growing with the hook. 1 sprite. */
    static List<Sprite> lineOut(Palette p, double speed, int ticks) {
        double len = speed * ticks;
        return List.of(Sprite.fx("beam").tint(Tint.hot(p)).rank(0).from(Pose.of(0, 0, speed / 2, Turn.x(90), 0.18, speed, 0.18)).to(Pose.of(0, 0, len / 2 + speed / 2, Turn.x(90), 0.18, len + speed, 0.18), ticks));
    }

    /** The line taut for one tick of a reel (origin: the rod's tip, +z to what is hooked, len away). 1 sprite. */
    static List<Sprite> lineTaut(Palette p, double len) {
        Pose l = Pose.of(0, 0, len / 2, Turn.x(90), 0.2, len, 0.2);
        return List.of(Sprite.fx("beam").tint(Tint.hot(p)).rank(0).from(l).to(l.scaled(0.7, 1, 0.7), 1));
    }

    /** The barb bites a body (origin: its middle, +z back to the angler; drop: the floor under it): a jagged star, a ring, white water bursting off it. 8 sprites. */
    static List<Sprite> bite(Palette p, double drop, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, new V(0, 0, 0.2), 2.6, 1));
        out.add(Looks.burst(p, new V(0, 0, 0.2), Turn.none(), 2.6, 1));
        out.add(Looks.ring("shock", p, new V(0, 0, 0.3), Turn.none(), 0.2, 1.4, 3).rank(1));
        out.add(Looks.lines(p, new V(0, 0, 0.3), Turn.none(), 1.4, 3.8, 3));
        out.addAll(spray(p, new V(0, -drop, 0), 0.5, 4, 1.8));
        return out;
    }

    /** The barb bites a wall (origin: where, +z the way the hook flew) and stays lodged for hold ticks: the pack's harpoon stuck in, a star and a ring thrown back, sparks. 8 sprites. */
    static List<Sprite> lodge(Palette p, int hold, long seed) {
        List<Sprite> out = new ArrayList<>();
        Pose in = Pose.of(0, 0, -0.4, StageKitA.AHEAD, 2.1);
        out.add(StageKitA.prop("angler_harpoon").from(in.moved(0, 0, -0.3)).to(in.turned(Turn.x(6)), 1).to(in.turned(Turn.x(-4)), 2).to(in, 2).hold(hold).gone(2));
        V at = new V(0, 0, -0.4);
        out.add(Looks.flash(p, at, 2.2, 1));
        out.add(Looks.burst(p, at, Turn.none(), 2.2, 1).rank(1));
        out.add(Looks.ring("shock", p, at, Turn.none(), 0.2, 1.3, 3).rank(1));
        out.addAll(StageKitA.scatter(i -> Sprite.fx("shard").tint(i % 2 == 0 ? Tint.hot(p) : Tint.of(p)), at, 4, 0.2, 0.6, 7, seed));
        return out;
    }

    /** A body reeled along (rides on its middle, +z the way it is pulled) for ticks: the water split ahead of it, a white wake streaming off behind. 3 sprites. */
    static List<Sprite> wake(Palette p, int ticks) {
        Quaternionf q = Turn.forward();
        Pose nose = Pose.of(0, 0, 0.7, q, 2.0, 1.5, 2.0), tail = Pose.of(0, 0, -1.9, q, 1.3, 3.6, 1.3);
        List<Sprite> out = new ArrayList<>();
        out.add(Sprite.fx("bow").tint(Tint.hot(p)).rank(0).from(nose.scaled(0.4)).to(nose, 2).hold(ticks).recolor(Tint.cool(p)).to(nose.scaled(1.4, 0.2, 1.4), 2));
        out.add(Sprite.fx("tail").tint(Tint.of(p)).rank(1).from(tail.scaled(1, 0.1, 1).at(0, 0, -0.3)).to(tail, 3).hold(ticks).to(tail.scaled(0.1, 1, 0.1), 2));
        Pose s = Pose.of(0, 0, -2.6, q, 0.45, 5.0, 0.45);
        out.add(Sprite.fx("streak").tint(Tint.hot(p)).rank(2).from(s.scaled(1, 0.1, 1).at(0, 0, -0.2)).to(s, 3).hold(ticks).to(s.scaled(0.1, 1, 0.1), 2));
        return out;
    }

    /** Something lands wet (origin: the floor there): a ring of water racing out to r, a crown of spray, a star. 7 sprites. */
    static List<Sprite> slap(Palette p, double r) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r, 4));
        out.addAll(spray(p, StageKitA.O, r * 0.4, 4, 1.5));
        out.add(Looks.flash(p, new V(0, 0.4, 0), r * 1.3, 1));
        return out;
    }

    /** 물고기's burst of speed (rides on the feet) for ticks: a ring of water thrown off, then the stage's aura streaming round them. */
    static List<Sprite> surge(Palette p, int ticks) {
        List<Sprite> out = new ArrayList<>(Looks.aura(p, 0.9, ticks));
        out.add(Looks.ring("shock", p, new V(0, 0.08, 0), Turn.floor(), 0.3, 1.5, 4).rank(1));
        out.addAll(spray(p, StageKitA.O, 0.5, 5, 1.3));
        return out;
    }

    /**
     * 큰 그물 (origin: the rod's tip, level with the world; to: the floor it lands on, relative; r: its radius): the
     * pack's net flung on an arc in fly ticks, opening and turning as it goes, a line paid out after it; it slams
     * flat on the floor, lies a moment and is hauled away. 4 sprites (the slam is {@link #netLand}).
     */
    static List<Sprite> net(Palette p, V to, double r, int fly) {
        List<Sprite> out = new ArrayList<>();
        java.util.function.DoubleFunction<Pose> at = f -> {
            double s = (0.15 + (r - 0.15) * f) / NET;
            return Pose.of(to.up(0.2).mul(f).up(Math.sin(Math.PI * f) * 1.2), Turn.of(Turn.y(f * fly * 20), Turn.x(-50 * (1 - f))), s, s * 2, s);
        };
        Pose flat = Pose.of(to.up(0.1), Turn.y(fly * 20), r / NET, r / NET * 2, r / NET);
        out.add(StageKitA.prop("angler_net").from(at.apply(0)).path(Math.max(1, fly - 1), fly, at).to(flat, 1).hold(6).to(flat.scaled(0.3, 1, 0.3).moved(0, 0.6, 0), 6).gone(2));
        out.add(StageKitA.line(p, StageKitA.O, to.up(0.3), 0.22, fly + 3).rank(1));
        out.add(Looks.flash(p, StageKitA.O, 2.2, 1));
        out.add(Looks.ring("shock", p, StageKitA.O, Turn.zTo(to), 0.2, 1.2, 3).rank(1));
        return out;
    }

    /**
     * The net slams down (origin: the floor under its middle; r: its radius): a white star, a jagged star over the
     * floor, a wall of white water thrown up all round its rim, a heavy ring of water racing out past it. About 20 sprites.
     */
    static List<Sprite> netLand(Palette p, double r) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r * 1.35, 7));
        out.add(Looks.flash(p, new V(0, 0.6, 0), r * 1.6, 2));
        out.add(Looks.burst(p, new V(0, 0.14, 0), Turn.floor(), r * 1.8, 1).rank(1));
        out.addAll(StageKitA.crown("pillar", Tint.hot(p), Tint.of(p), StageKitA.O, r * 0.95, 10, 3.2, 1.3, 12, 2, 0));
        out.add(Looks.lines(p, new V(0, 0.16, 0), Turn.floor(), r * 1.4, r * 3.2, 5));
        Pose rim = Pose.of(0, 0.09, 0, Turn.floor(), r * 2 / 0.86);
        out.add(Sprite.fx("ring").tint(Tint.hot(p)).rank(1).from(rim.scaled(1.2)).to(rim, 1).hold(6).recolor(Tint.cool(p)).to(rim.scaled(0.3), 6).gone(1));
        return out;
    }

    /** A catch yanked up out of the water (origin: its middle): a line of light straight up off it, a star, a ring left under it. 3 sprites. */
    static List<Sprite> yank(Palette p) {
        Pose up = Pose.of(0, 1.6, 0, Turn.y(45), 0.6, 3.4, 0.6);
        return List.of(Sprite.fx("lance").tint(Tint.hot(p)).rank(0).from(up.scaled(1.4, 0.2, 1.4).at(0, 0.3, 0)).to(up, 2).recolor(Tint.of(p)).to(up.scaled(0.1, 1.2, 0.1).moved(0, 0.8, 0), 3),
                Looks.burst(p, StageKitA.O, Turn.none(), 2.2, 1).camera(), Looks.ring("ring", p, new V(0, -0.5, 0), Turn.floor(), 0.3, 1.4, 4).rank(1));
    }
}
