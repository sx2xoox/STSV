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
import java.util.Random;

/**
 * Small pieces the stage looks of the mind-game and sky abilities share (gambler, disguise, curse, mirror, vampire,
 * meteor, phoenix, dragon, illusion): pure {@link Sprite} timelines in a local frame (x left, y up, z forward), built
 * from the sprites of kit/stage and the pack's ability_fx_* models.
 */
final class StageKitC {

    private StageKitC() {}

    static V v(double x, double y, double z) {
        return new V(x, y, z);
    }

    /** A blow landing on a body at the origin (turned to the camera): the jagged star, speed lines off it, a ring of force. */
    static List<Sprite> hit(Palette p, double s) {
        return hit(p, v(0, 0, 0), s);
    }

    /** As {@link #hit(Palette, double)}, at a point of the frame. */
    static List<Sprite> hit(Palette p, V at, double s) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.burst(p, at, Turn.none(), 2.1 * s, 1).camera().lift(0.2));
        out.add(Looks.lines(p, at, Turn.none(), 1.2 * s, 3.4 * s, 4).camera().rank(1));
        out.add(Looks.ring("shock", p, at, Turn.none(), 0.2 * s, 1.1 * s, 4).camera().lift(-0.1).rank(2));
        return out;
    }

    /** A ring over the floor at height y from radius r0 to r1 (sprite: ring or shock). */
    static Sprite floor(String sprite, Palette p, double y, double r0, double r1, int ticks) {
        return Looks.ring(sprite, p, v(0, y, 0), Turn.floor(), r0, r1, ticks);
    }

    /** A flat sprite lying on the floor at at (its picture seen from above), size across, turned by yaw degrees. */
    static Pose flat(V at, double size, double yaw) {
        return Pose.of(at, Turn.of(Turn.y(yaw), Turn.floor()), size);
    }

    /** n little stars popping one after another around at (camera-facing): a twinkle of luck, of glass, of star-light. */
    static List<Sprite> twinkle(Palette p, V at, int n, double spread, double size, int delay, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            V d = Looks.sphere(i, n, rnd.nextDouble() * 6.28).mul(spread * (0.5 + 0.5 * rnd.nextDouble()));
            double s = size * (0.6 + 0.8 * rnd.nextDouble());
            Pose full = Pose.of(at.add(d), Turn.z(rnd.nextDouble() * 90), s);
            out.add(Sprite.fx(i % 3 == 2 ? "star" : "flare").tint(i % 2 == 0 ? Tint.hot(p) : Tint.of(p)).camera().rank(2).at(delay + i % 5)
                    .from(full.scaled(0.2)).to(full, 2).hold(1 + i % 3).to(full.scaled(0.1).turned(Turn.z(60)).moved(0, 0.25, 0), 3));
        }
        return out;
    }

    /** n copies of a pack model thrown out of at on arcs (cards, coins, shards, feathers), tumbling, falling for ticks. */
    static List<Sprite> thrown(String model, V at, int n, double reach, double up, double size, int ticks, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + rnd.nextDouble() * 0.6) / n, sp = reach * (0.6 + 0.5 * rnd.nextDouble()) / ticks, u = up * (0.7 + 0.6 * rnd.nextDouble());
            out.add(Looks.toss(Sprite.model(model).rank(2), at, v(Math.cos(a) * sp, u, Math.sin(a) * sp), 2 * u / ticks * 1.25, ticks + rnd.nextInt(4), size, rnd));
        }
        return out;
    }

    /** A straight thread of light from a to b: snaps out, glows for hold, thins away. */
    static Sprite thread(Palette p, V a, V b, double width, int hold) {
        V d = b.sub(a);
        Quaternionf q = Turn.along(d);
        Pose full = Pose.of(a.lerp(b, 0.5), q, width, d.len(), width);
        return Sprite.fx("beam").tint(Tint.hot(p)).rank(0).from(Pose.of(a.lerp(b, 0.15), q, width * 0.4, d.len() * 0.3, width * 0.4)).to(full.scaled(1.5, 1, 1.5), 1)
                .recolor(Tint.of(p)).to(full, 1).hold(hold).recolor(Tint.cool(p)).to(full.scaled(0.08, 1, 0.08), 3);
    }

    /** A mote of light flying from a to b over ticks on an arc (arc blocks high in the middle), camera-facing, shrinking into b. */
    static Sprite mote(Tint t, V a, V b, double arc, double size, int ticks) {
        Pose from = Pose.of(a, Turn.none(), size * 0.4);
        return Sprite.fx("glow").tint(t).camera().rank(1).from(from).to(from.scaled(2.5), 1)
                .path(ticks, Math.max(2, ticks / 2), f -> Pose.of(a.lerp(b, f).up(arc * Math.sin(Math.PI * f)), Turn.none(), size * (1 - 0.6 * f))).gone(1);
    }

    /** Rides on a thrown thing (+z its flight) for life ticks: a glow round it, a tail of light behind (len blocks). */
    static List<Sprite> comet(Palette p, int life, double size, double len) {
        List<Sprite> out = new ArrayList<>();
        Pose heart = Pose.of(0, 0, 0, Turn.none(), size);
        out.add(Looks.pulse(Sprite.fx("glow").tint(Tint.hot(p)).camera().lift(-0.25).rank(0), heart, 1.2, 4, life));
        Pose tail = Pose.of(0, 0, -len / 2, Turn.backward(), size * 0.75, len, size * 0.75);
        out.add(Sprite.fx("tail").tint(Tint.of(p)).rank(0).from(tail.scaled(1, 0.1, 1).at(0, 0, -0.2)).to(tail, 3).hold(life));
        Pose thin = Pose.of(0, 0, -len * 0.7, Turn.backward(), size * 0.25, len * 1.4, size * 0.25);
        out.add(Sprite.fx("streak").tint(Tint.hot(p)).rank(1).from(thin.scaled(1, 0.1, 1).at(0, 0, -0.2)).to(thin, 4).hold(life));
        return out;
    }

    /** A sprite kept circling for ticks: its pose at an angle (degrees) from at, starting at a0, deg a tick, a keyframe every step ticks. */
    static Sprite circling(Sprite s, double a0, double degPerTick, int step, int ticks, java.util.function.DoubleFunction<Pose> at) {
        Pose base = at.apply(a0);
        if (s.first() == null) s.from(base.scaled(0.2));
        for (int t = 0; t < ticks; t += step) {
            int n = Math.min(step, ticks - t);
            s.to(at.apply(a0 + degPerTick * (t + n)), n);
        }
        return s;
    }

    /** The pose of something on a circle round the upright: at angle deg, radius r, height y, turned to face outwards, size. */
    static Pose around(double deg, double r, double y, double size) {
        double a = Math.toRadians(deg);
        return Pose.of(Math.sin(a) * r, y, Math.cos(a) * r, Turn.y(deg), size);
    }
}
