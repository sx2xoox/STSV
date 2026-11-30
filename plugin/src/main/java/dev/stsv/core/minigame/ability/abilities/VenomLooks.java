package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.Tint;
import dev.stsv.core.minigame.ability.kit.stage.Turn;

import java.util.ArrayList;
import java.util.List;

/** 독술사's looks (pure sprite timelines: previewed by StageLooksATest). Its image: thick green venom: a splash crown, a pool that bubbles, bodies swelling and bursting. */
final class VenomLooks {

    private VenomLooks() {}

    /** Globs of venom thrown out of at. */
    private static List<Sprite> globs(Palette p, V at, int n, double speed, double size, long seed) {
        return StageKitA.scatter(i -> Sprite.fx("puff").tint(i % 2 == 0 ? Tint.hot(p) : Tint.of(p)).camera(), at, n, speed, size, 8, seed);
    }

    /** The flask leaves the hand (origin: the hand, +z along the throw): a wet star and a ring. */
    static List<Sprite> toss(Palette p) {
        return List.of(Looks.flash(p, StageKitA.O, 1.6, 1), Looks.ring("shock", p, new V(0, 0, 0.3), Turn.none(), 0.15, 0.8, 3).rank(1));
    }

    /** The flask in flight (rides on it, +z along its flight) for life ticks: the pack's flask tumbling, a sick glow round it, venom strung out behind. 4 sprites. */
    static List<Sprite> flask(Palette p, int life) {
        Pose body = Pose.of(0, 0, 0, Turn.none(), 1.25), tail = Pose.of(0, 0, -1.5, Turn.forward(), 1.0, 2.8, 1.0), thin = Pose.of(0, 0, -2.0, Turn.forward(), 0.4, 3.8, 0.4);
        return List.of(Looks.spin(StageKitA.prop("flask").from(body.scaled(0.5)), body, 'x', 35, 4, life),
                Looks.pulse(Sprite.fx("glow").tint(Tint.of(p)).camera().lift(-0.4).rank(1), Pose.of(0, 0, 0, Turn.none(), 1.7), 1.2, 6, life),
                Sprite.fx("tail").tint(Tint.of(p)).rank(1).from(tail.scaled(1, 0.1, 1).at(0, 0, -0.2)).to(tail, 3).hold(life),
                Sprite.fx("streak").tint(Tint.hot(p)).rank(2).from(thin.scaled(1, 0.1, 1).at(0, 0, -0.2)).to(thin, 3).hold(life));
    }

    /**
     * The flask bursts (origin: the floor where it broke; r: the pool's radius): a flash, a ball of venom swelling, a
     * crown of it thrown up all round, globs flung wide, a heavy ring racing over the floor to the pool's edge. 15 sprites.
     */
    static List<Sprite> splash(Palette p, double r, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, new V(0, 0.5, 0), 2.8, 1));
        Pose ball = Pose.of(0, 0.7, 0, Turn.none(), r * 1.1);
        out.add(Sprite.fx("puff").tint(Tint.hot(p)).camera().rank(0).from(ball.scaled(0.25)).recolor(Tint.of(p)).ease(ball, 3).hold(1).recolor(Tint.cool(p)).to(ball.scaled(0.5).moved(0, 0.5, 0), 3).gone(1));
        out.addAll(StageKitA.crown("spike", Tint.hot(p), Tint.of(p), StageKitA.O, r * 0.42, 8, 2.5, 0.62, 30, 1, 0));
        out.add(Looks.ring("shock", p, new V(0, 0.08, 0), Turn.floor(), r * 0.2, r + 0.3, 5).rank(0).at(1));
        out.addAll(globs(p, new V(0, 0.4, 0), 4, 0.26, 0.6, seed));
        return out;
    }

    /**
     * The pool (origin: its middle on the floor) for ticks: venom lying to its edge, its rim breathing, a slow
     * swirl of scum turning on it; at the end it dries away. 3 sprites.
     */
    static List<Sprite> pool(Palette p, double r, int ticks) {
        List<Sprite> out = new ArrayList<>();
        out.add(StageKitA.blot(new Tint(p.body(), Tint.cool(p).body(), p.edge()), new V(0, 0.05, 0), r * 0.96, Math.max(1, ticks - 9)).rank(0));
        Pose rim = Pose.of(0, 0.07, 0, Turn.floor(), r * 2 / 0.86);
        out.add(Looks.pulse(Sprite.fx("ring").tint(Tint.of(p)).rank(0).at(4).from(rim.scaled(0.96)).to(rim, 1), rim, 1.03, 14, ticks - 8).recolor(Tint.cool(p)).gone(3));
        Pose scum = Pose.of(0, 0.09, 0, Turn.floor(), r * 1.5);
        out.add(Looks.spinFrame(Sprite.fx("swirl").tint(Tint.hot(p)).rank(1).at(4).from(scum.scaled(0.3)), scum, 'y', 5, 8, ticks - 8).gone(3));
        return out;
    }

    /** A bubble of the pool (origin: where, on the pool): it swells out of the venom, wobbling, and pops with a wet star after swell ticks. 2 sprites. */
    static List<Sprite> bubble(Palette p, double size, int swell) {
        Pose b = Pose.of(0, size * 0.42, 0, Turn.none(), size);
        return List.of(Sprite.fx("shell").tint(Tint.of(p)).camera().rank(2).from(b.scaled(0.1).at(0, 0.05, 0)).to(b.scaled(0.8, 0.7, 1), swell / 2).recolor(Tint.hot(p))
                        .to(b.scaled(1.05, 1.1, 1), swell - swell / 2 - 1).to(b.scaled(1.5), 1),
                Looks.burst(p, new V(0, size * 0.45, 0), Turn.none(), size * 1.7, 0).camera().rank(2).at(swell));
    }

    /** 중독's doses on a body (rides over its head) for ticks: one bead of venom a dose circling it (a: where the first is now, radians), brighter when it is full. */
    static List<Sprite> doses(Palette p, int n, boolean full, double a, int ticks) {
        List<Sprite> out = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            double a0 = a + k * Math.PI * 2 / n;
            java.util.function.DoubleFunction<Pose> at = f -> Pose.of(Math.cos(a0 + 0.15 * ticks * f) * 0.5, 0, Math.sin(a0 + 0.15 * ticks * f) * 0.5, Turn.none(), full ? 0.46 : 0.36);
            out.add(Sprite.fx("puff").tint(full ? Tint.hot(p) : Tint.of(p)).camera().rank(k == 0 ? 0 : 1).from(at.apply(0)).path(ticks, 3, at));
        }
        return out;
    }

    /** 맹독 폭발's call (origin: the caster's feet; r: its reach): a wave of venom racing out over the floor, a thin ring on to the reach, a sick star. 6 sprites. */
    static List<Sprite> wave(Palette p, double r) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, Math.min(r, 6), 5));
        out.add(Looks.ring("ring", p, new V(0, 0.1, 0), Turn.floor(), 2, r, 7).rank(0).at(2));
        out.add(Looks.flash(p, new V(0, 1, 0), 3.4, 2));
        out.add(Looks.burst(p, new V(0, 0.12, 0), Turn.floor(), 3.6, 1).rank(1));
        out.add(Looks.lines(p, new V(0, 0.16, 0), Turn.floor(), 2.5, Math.min(r, 6) * 1.9, 5));
        return out;
    }

    /** A body swelling with poison (origin: its middle) for ticks: a bubble of venom closing on it, beating, lines drawn in. 3 sprites. */
    static List<Sprite> swell(Palette p, int ticks) {
        Pose tight = Pose.of(StageKitA.O, Turn.none(), 2.3);
        return List.of(Sprite.fx("shell").tint(Tint.of(p)).camera().rank(0).from(tight.scaled(1.8)).to(tight, Math.max(1, ticks - 2)).recolor(Tint.hot(p)).to(tight.scaled(1.2), 1).to(tight.scaled(1.35), 1),
                Sprite.fx("glow").tint(Tint.of(p)).camera().lift(-0.3).rank(1).from(tight.scaled(0.3)).to(tight.scaled(0.95), ticks).gone(1),
                Sprite.fx("lines").tint(Tint.hot(p)).camera().rank(2).from(tight.scaled(2.2)).to(tight.scaled(0.9).turned(Turn.z(40)), Math.max(1, ticks - 1)).gone(1));
    }

    /**
     * The poison bursts out of a body (origin: its middle; drop: the floor under it; k: 1 for a few doses, up to about
     * 1.5 for a full load): a flash, a ball of venom blown open, its skin flying apart, spikes and globs of it thrown
     * wide, a splatter left on the floor that dries slowly, a ring. About 20 sprites.
     */
    static List<Sprite> burst(Palette p, double drop, double k, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, StageKitA.O, 3.2 * k, 1));
        Pose ball = Pose.of(StageKitA.O, Turn.none(), 3.0 * k), skin = Pose.of(StageKitA.O, Turn.none(), 2.4);
        out.add(Sprite.fx("puff").tint(Tint.hot(p)).camera().rank(0).from(ball.scaled(0.3)).recolor(Tint.of(p)).ease(ball, 3).hold(2).recolor(Tint.cool(p)).to(ball.scaled(0.6), 3).gone(1));
        out.add(Sprite.fx("shell").tint(Tint.hot(p)).camera().lift(0.2).rank(1).from(skin).to(skin.scaled(1.7 * k), 3).recolor(Tint.cool(p)).to(skin.scaled(1.9 * k), 1).gone(1));
        out.add(Looks.burst(p, StageKitA.O, Turn.none(), 3.4 * k, 1).camera().lift(0.4).rank(1));
        out.addAll(Looks.spikes(p, StageKitA.O, 6, 2.0 * k, 0.4, seed));
        out.addAll(globs(p, StageKitA.O, 5, 0.3, 0.7 * k, seed + 1));
        V floor = new V(0, -drop + 0.05, 0);
        out.add(StageKitA.blot(new Tint(p.body(), Tint.cool(p).body(), p.edge()), floor, 1.5 * k, 22).rank(2).at(2));
        out.add(Looks.ring("shock", p, floor.up(0.03), Turn.floor(), 0.4, 2.4 * k, 5).rank(1).at(1));
        out.addAll(Looks.smoke(new Tint(p.body(), Tint.cool(p).body(), p.edge()), new V(0, 0.4, 0), 2, 1.0, 1.4 * k, 4, seed + 2));
        return out;
    }
}
