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

/** 궁수's looks (pure sprite timelines: previewed by StageLooksATest). Its image: the pack's own arrows, each inside a blade of green light; a hunter's mark on the ground under the rain. */
final class ArcherLooks {

    private ArcherLooks() {}

    /** The headshot's own colours, whatever the ability's palette. */
    static final Palette HEAD = new Palette(0xFFFBE0, 0xFFD54A, 0x6B4A00);

    /** The pack's arrow (a block long at size 1), its middle at z, pointing along +z. */
    private static Pose shaft(double z, double size) {
        return Pose.of(0, 0, z, StageKitA.AHEAD, size);
    }

    /**
     * 부채살 let go (origin: the nock, +z along the aim): the string's snap: a star, an arc of air thrown forward off
     * the bow, a ring, and a ray of light down each arrow's way (n of them, spread degrees to each side). 4 + n sprites.
     */
    static List<Sprite> loose(Palette p, int n, double spread) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, StageKitA.O, 2.0, 1));
        Quaternionf arc = Turn.of(Turn.z(90), Turn.floor(), Turn.z(-68));
        Pose a = Pose.of(0, 0, 0.2, arc, 1.4), b = Pose.of(0, 0, 1.3, arc, 2.6);
        out.add(Sprite.fx("crescent").tint(Tint.hot(p)).rank(0).from(a).recolor(Tint.of(p)).to(b, 3).swap("crescent_thin").recolor(Tint.cool(p)).to(b.moved(0, 0, 0.7).scaled(1.15), 3));
        out.add(Looks.ring("shock", p, new V(0, 0, 0.5), Turn.none(), 0.15, 1.0, 4).rank(1));
        out.add(Looks.lines(p, new V(0, 0, 0.4), Turn.none(), 1.0, 2.8, 3));
        for (int i = 0; i < n; i++) {
            double deg = n == 1 ? 0 : -spread + 2 * spread * i / (n - 1);
            V d = new V(Math.sin(Math.toRadians(deg)), 0, Math.cos(Math.toRadians(deg)));
            Pose ray = Pose.of(d.mul(3.4), Turn.along(d), 0.5, 5.6, 0.5);
            out.add(Sprite.fx("lance").tint(Tint.hot(p)).rank(1).from(ray.scaled(1, 0.15, 1).at(d.mul(0.8))).to(ray, 2).recolor(Tint.of(p)).to(ray.scaled(0.1, 1.1, 0.1).at(d.mul(4.4)), 3));
        }
        return out;
    }

    /**
     * An arrow of a skill in flight (rides on it, +z along its flight) for life ticks: the pack's arrow, a blade of
     * green light round it, a spark on its head, a white streak inside a wide green one behind. 5 sprites.
     */
    static List<Sprite> arrow(Palette p, int life) {
        Quaternionf q = Turn.forward();
        Pose aura = Pose.of(0, 0, 0.1, q, 1.2, 3.4, 1.2), tail = Pose.of(0, 0, -2.6, q, 0.45, 4.6, 0.45), wide = Pose.of(0, 0, -1.8, q, 1.1, 3.2, 1.1);
        return List.of(StageKitA.prop("arrow").from(shaft(0, 0.6)).to(shaft(0, 1.5), 1).hold(life),
                Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(aura.scaled(0.4)).to(aura, 2).hold(life),
                Looks.pulse(Sprite.fx("flare").tint(Tint.hot(p)).camera().rank(1), Pose.of(0, 0, 0.8, Turn.none(), 1.1), 1.3, 4, life),
                Sprite.fx("streak").tint(Tint.hot(p)).rank(1).from(tail.scaled(1, 0.1, 1).at(0, 0, -0.3)).to(tail, 3).hold(life),
                Sprite.fx("streak").tint(Tint.of(p)).rank(2).from(wide.scaled(1, 0.1, 1).at(0, 0, -0.3)).to(wide, 3).hold(life));
    }

    /** An arrow strikes a body (origin: where, +z back the way it came): a jagged star, a flash, a ring thrown back. */
    static List<Sprite> hit(Palette p) {
        return List.of(Looks.burst(p, new V(0, 0, 0.2), Turn.none(), 2.0, 1), Looks.flash(p, new V(0, 0, 0.2), 1.9, 1),
                Looks.ring("ring", p, new V(0, 0, 0.3), Turn.none(), 0.2, 1.0, 3).rank(1), Looks.lines(p, new V(0, 0, 0.3), Turn.none(), 1.0, 2.8, 3));
    }

    /**
     * 헤드샷 (origin: the head, +z back to the archer): gold: a flash and a jagged star on the head, a gold star
     * popping up over it and turning, a halo flying out level, lines. 6 sprites.
     */
    static List<Sprite> headshot() {
        Palette p = HEAD;
        Pose star = Pose.of(0, 1.0, 0, Turn.none(), 1.5);
        return List.of(Looks.flash(p, StageKitA.O, 3.0, 2), Looks.burst(p, StageKitA.O, Turn.none(), 2.8, 1).camera(),
                Sprite.fx("star").tint(Tint.hot(p)).camera().rank(0).at(1).from(Pose.of(0, 0.2, 0, Turn.z(-60), 0.3)).to(star.turned(Turn.z(20)), 2).recolor(Tint.of(p))
                        .to(star.moved(0, 0.15, 0).turned(Turn.z(60)), 4).to(star.moved(0, 0.3, 0).turned(Turn.z(120)).scaled(0.1), 3),
                Looks.ring("shock", p, new V(0, 0.3, 0), Turn.floor(), 0.2, 1.3, 4).rank(1), Looks.ring("ring", p, new V(0, 0.45, 0), Turn.floor(), 0.2, 2.0, 5).rank(2).at(1),
                Looks.lines(p, StageKitA.O, Turn.none(), 1.6, 4.4, 3).camera());
    }

    /**
     * 화살비's volley going up (origin: the archer's eye; to: the middle of the circle, relative): a sheaf of arrows
     * of light off the bow, high over where the rain will fall, a star and a ring at the bow. 9 sprites.
     */
    static List<Sprite> volley(Palette p, V to, long seed) {
        List<Sprite> out = new ArrayList<>();
        Random rnd = new Random(seed);
        out.add(Looks.flash(p, new V(0, 0.3, 0), 2.4, 1));
        out.add(Looks.ring("shock", p, new V(0, 0.3, 0), Turn.floor(), 0.2, 1.4, 4).rank(1));
        V top = to.mul(0.5).up(11);
        for (int i = 0; i < 7; i++) {
            V aim = top.add(new V(rnd.nextGaussian(), rnd.nextGaussian() * 0.5, rnd.nextGaussian()), 1.3), d = aim.norm();
            Quaternionf q = Turn.along(d);
            out.add(Sprite.fx("arrow").tint(i % 3 == 0 ? Tint.hot(p) : Tint.of(p)).rank(i < 3 ? 0 : 1).at(i % 3).from(Pose.of(d.mul(0.8), q, 0.8, 1.4, 0.8))
                    .to(Pose.of(aim.mul(0.55), q, 1.2, 3.6, 1.2), 3).to(Pose.of(aim, q, 0.5, 4.5, 0.5), 3).gone(1));
        }
        return out;
    }

    /**
     * The hunter's mark over the circle while it rains (origin: its middle; r: its radius) for ticks: a heavy ring
     * racing out to the rim, the rim burning there, four arrowheads on it pointing in that close and open as it beats, and\n     * streaks of light falling all through it (the real arrows fall among them). 8 + ticks / 2 sprites.
     */
    static List<Sprite> mark(Palette p, double r, int ticks) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.ring("shock", p, new V(0, 0.08, 0), Turn.floor(), r * 0.15, r, 5).rank(0));
        out.add(Looks.lines(p, new V(0, 0.14, 0), Turn.floor(), r * 2.4, r * 1.0, 5));
        Pose rim = Pose.of(0, 0.07, 0, Turn.floor(), r * 2 / 0.86);
        out.add(Looks.pulse(Sprite.fx("ring").tint(Tint.of(p)).rank(0).at(4).from(rim.scaled(0.95)).to(rim, 1), rim, 1.03, 10, ticks - 6).recolor(Tint.cool(p)).gone(3));
        Pose in = Pose.of(0, 0.09, 0, Turn.floor(), r * 0.9);
        out.add(Looks.spinFrame(Sprite.fx("ring").tint(Tint.hot(p)).rank(1).at(4).from(in.scaled(0.4)), in, 'y', 6, 6, ticks - 6).gone(3));
        for (int i = 0; i < 4; i++) {
            double a = Math.PI / 2 * i + Math.PI / 4;
            V d = new V(Math.sin(a), 0, Math.cos(a));
            Quaternionf q = Turn.of(Turn.y(Math.toDegrees(a) + 180), Turn.floor());
            Pose far = Pose.of(d.mul(r * 0.82).up(0.11), q, r * 0.34, r * 0.5, 1), near = Pose.of(d.mul(r * 0.62).up(0.11), q, r * 0.34, r * 0.5, 1);
            Sprite s = Sprite.fx("arrow").tint(Tint.hot(p)).rank(1).at(4).from(Pose.of(d.mul(r * 1.3).up(0.11), q, r * 0.2, r * 0.3, 1)).to(far, 3);
            for (int t = 3; t + 10 <= ticks - 6; t += 10) s.to(near, 3).to(far, 7);
            out.add(s.recolor(Tint.cool(p)).gone(3));
        }
        // the rain itself between the real arrows: streaks of light falling all over the circle
        Random rnd = new Random(ticks * 31L);
        for (int t = 2; t < ticks - 4; t += 2) {
            double a = rnd.nextDouble() * 6.283, d = r * Math.sqrt(rnd.nextDouble());
            V g = new V(Math.cos(a) * d, 0, Math.sin(a) * d), lean = new V(0.08, -1, 0.05);
            Pose top = Pose.of(g.add(lean, -8), Turn.along(lean), 0.9, 3.8, 0.9), low = Pose.of(g.add(lean, -1.7), Turn.along(lean), 0.9, 3.8, 0.9);
            out.add(Sprite.fx("lance").tint(t % 6 == 0 ? Tint.hot(p) : Tint.of(p)).rank(2).at(t).from(top).to(low, 4).to(low.scaled(0.3, 0.2, 0.3).moved(0, -1.5, 0), 1));
        }
        return out;
    }

    /** An arrow of the rain falling (rides on it, +z along its flight) for life ticks: the pack's arrow, a streak of light behind. 2 sprites. */
    static List<Sprite> rainArrow(Palette p, int life) {
        Pose tail = Pose.of(0, 0, -2.4, Turn.forward(), 0.8, 4.2, 0.8);
        return List.of(StageKitA.prop("arrow").from(shaft(0, 1.9)).hold(life),
                Sprite.fx("streak").tint(Tint.hot(p)).rank(1).from(tail.scaled(1, 0.2, 1).at(0, 0, -0.4)).to(tail, 2).hold(life));
    }

    /** An arrow of the rain strikes the floor (origin: where): a small ring and a jagged star over the floor. 2 sprites. */
    static List<Sprite> thud(Palette p) {
        return List.of(Looks.ring("ring", p, new V(0, 0.08, 0), Turn.floor(), 0.15, 0.8, 3).rank(1), Looks.burst(p, new V(0, 0.1, 0), Turn.floor(), 1.3, 0).rank(2));
    }

    /** An arrow left standing where it struck (origin: its middle, +z the way it flew) for life ticks: it quivers, stands, sinks in. 1 sprite. */
    static List<Sprite> planted(int life) {
        Pose a = shaft(0, 0.9);
        return List.of(StageKitA.prop("arrow").rank(2).from(a.turned(Turn.x(7))).to(a.turned(Turn.x(-5)), 2).to(a.turned(Turn.x(2)), 2).to(a, 1).hold(Math.max(1, life - 10))
                .to(a.moved(0, 0, 0.35).scaled(0.6, 0.6, 1), 4));
    }
}
