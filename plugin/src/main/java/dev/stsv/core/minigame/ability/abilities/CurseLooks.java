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

import static dev.stsv.core.minigame.ability.abilities.StageKitC.v;

/**
 * 저주술사's skills as stage sprites (pure). Its sign is the curse circle (the pack's ability_fx_sigil) turning on the
 * floor under whoever is cursed: one under the foe of 저주, a great one under the curser for 금제 with a small one
 * snapping shut under every banned foe; souls (wisps) are what a curse pulls out of a body.
 */
final class CurseLooks {

    private CurseLooks() {}

    static final String SIGIL = "ability_fx_sigil";
    /** The sigil model's circle is this many blocks across at size 1. */
    static final double SIGIL_SIZE = 1.3;

    /** The curse circle on the floor at at, across blocks wide: turns in, turns for ticks, is drawn back into the floor. */
    static Sprite sigil(V at, double across, int ticks, double degPerTick) {
        double s = across / SIGIL_SIZE;
        Pose full = Pose.of(at, Turn.none(), s, 1, s);
        Sprite sp = Sprite.model(SIGIL).rank(0).from(Pose.of(at, Turn.y(-120), s * 0.15, 1, s * 0.15)).to(full.scaled(1.12, 1, 1.12), 3).to(full, 2);
        return Looks.spinFrame(sp, full, 'y', degPerTick, 6, Math.max(1, ticks - 5)).to(Pose.of(at, Turn.y(degPerTick * ticks + 90), s * 0.1, 1, s * 0.1), 4);
    }

    /** A soul pulled up out of a body from at: a wisp rising, swaying, thinning away. */
    static Sprite soul(Palette p, V at, double size, int delay) {
        Pose a = Pose.of(at, Turn.none(), size);
        return Sprite.fx("wisp").tint(Tint.hot(p)).facing(Sprite.Facing.UPRIGHT).rank(1).at(delay).from(a.scaled(0.3)).to(a.moved(0.1, 0.4, 0), 2)
                .recolor(Tint.of(p)).to(a.moved(-0.12, 1.0, 0), 4).recolor(Tint.cool(p)).to(a.moved(0.08, 1.7, 0).scaled(0.5, 1.2, 1), 4).gone(2);
    }

    /** 저주, at the hand (origin: the needle; to: the foe's middle from it): a violet thread shot into them. */
    static List<Sprite> needle(Palette p, V to) {
        return List.of(StageKitC.thread(p, v(0, 0, 0), to, 0.55, 3), Looks.flash(p, v(0, 0, 0), 1.3, 0),
                Sprite.fx("lance").tint(Tint.hot(p)).rank(0).from(Pose.of(to.mul(0.2), Turn.along(to), 0.5, 1.2, 0.5)).to(Pose.of(to.mul(0.9), Turn.along(to), 0.7, 2.2, 0.7), 2).gone(2));
    }

    /** 저주 takes (rides on the foe's feet; h: their middle's height): the circle opens under them, the hex bursts on the body, souls are torn loose. */
    static List<Sprite> hex(Palette p, double h) {
        List<Sprite> out = new ArrayList<>();
        out.add(sigil(v(0, 0.06, 0), 2.8, 26, 9));
        out.add(StageKitC.floor("shock", p, 0.1, 0.3, 1.7, 5).at(1));
        out.add(Looks.burst(p, v(0, h, 0), Turn.none(), 2.4, 1).camera().lift(0.2).at(1));
        out.add(Looks.lines(p, v(0, h, 0), Turn.none(), 1.3, 3.4, 4).camera().at(1));
        for (int i = 0; i < 3; i++) out.add(soul(p, v(0.35 * (i - 1), h + 0.2 * (i % 2), 0.2 * (i - 1)), 0.95, 3 + i * 3));
        // the eye of the hex closing round them: a ring at the chest drawn tight
        Pose wide = Pose.of(0, h, 0, Turn.floor(), 3.6), tight = wide.size(1.5);
        out.add(Sprite.fx("ring").tint(Tint.hot(p)).rank(1).at(2).from(wide).recolor(Tint.of(p)).to(tight, 3).hold(5).recolor(Tint.cool(p)).gone(3));
        return out;
    }

    /** A tick of the curse gnawing (origin: the foe's feet; h: their middle's height): the circle flickers under them, a soul comes off, a dark flare. */
    static List<Sprite> bite(Palette p, double h) {
        return List.of(sigil(v(0, 0.06, 0), 2.2, 7, 14), soul(p, v(0, h, 0), 0.85, 0),
                Looks.burst(p, v(0, h, 0), Turn.none(), 1.3, 0).camera().lift(0.2).tint(Tint.of(p)), StageKitC.floor("ring", p, 0.1, 1.1, 0.5, 4).rank(2));
    }

    /** 금제 (origin: the curser's feet): the great circle thrown open over the floor out to r, turning for ticks, a wave of violet before it. */
    static List<Sprite> seal(Palette p, double r, int ticks) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r, 8));
        out.add(sigil(v(0, 0.05, 0), r * 1.1, ticks, -3));
        out.add(sigil(v(0, 0.09, 0), r * 0.42, ticks, 7).at(2));
        out.add(Looks.flash(p, v(0, 1.2, 0), 3.4, 2));
        Pose col = Pose.of(0, 2.2, 0, Turn.none(), 1.6, 4.4, 1.6);
        out.add(Sprite.fx("pillar").tint(Tint.hot(p)).rank(1).from(col.scaled(1.2, 0.1, 1.2).at(0, 0.2, 0)).recolor(Tint.of(p)).to(col, 3).to(col.turned(Turn.y(60)), 5)
                .recolor(Tint.cool(p)).to(col.turned(Turn.y(100)).scaled(0.15, 1.2, 0.15), 4));
        for (int i = 0; i < 6; i++) {
            double a = Math.PI * 2 * i / 6;
            out.add(soul(p, v(Math.cos(a) * r * 0.3, 0.3, Math.sin(a) * r * 0.3), 1.3, 3 + i));
        }
        return out;
    }

    /** A banned foe (rides on their feet; h: their middle's height): a circle snaps open under them and a cage of violet closes over them for a moment. */
    static List<Sprite> bind(Palette p, double h) {
        List<Sprite> out = new ArrayList<>();
        out.add(sigil(v(0, 0.07, 0), 2.6, 18, -10));
        double w = 2.5, hgt = 2.5;
        Pose full = Pose.of(0, hgt / 2, 0, Turn.none(), w, hgt, w);
        out.add(Sprite.fx("dome").tint(Tint.hot(p)).facing(Sprite.Facing.UPRIGHT).rank(0).from(full.scaled(1.5, 0.1, 1.5).at(0, 0.1, 0)).recolor(Tint.of(p)).to(full, 3).hold(8)
                .recolor(Tint.cool(p)).to(full.scaled(0.3, 1.1, 0.3), 3));
        for (int i = 0; i < 3; i++) {
            Pose wide = Pose.of(0, 0.4 + 0.65 * i, 0, Turn.of(Turn.y(i * 60), Turn.x(90 + (i - 1) * 10)), 3.4), tight = wide.size(1.7);
            out.add(Sprite.fx("ring").tint(Tint.hot(p)).rank(1).at(1 + i).from(wide).recolor(Tint.of(p)).to(tight, 2).hold(8 - i).recolor(Tint.cool(p)).gone(3));
        }
        out.add(Looks.flash(p, v(0, h, 0), 1.8, 1).at(2));
        return out;
    }

    /** A ban broken (origin: the foe's feet; h: their middle's height): a needle of the hex falls on them out of the air, the circle snaps shut. */
    static List<Sprite> breach(Palette p, double h) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf down = Turn.of(Turn.x(180), Turn.y(45));
        out.add(Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(Pose.of(0, h + 5.5, 0, down, 0.9, 2.5, 0.9)).to(Pose.of(0, h + 1.6, 0, down, 1.5, 4.2, 1.5), 2)
                .recolor(Tint.of(p)).hold(2).recolor(Tint.cool(p)).to(Pose.of(0, h + 1.2, 0, down, 0.15, 4.6, 0.15), 3));
        out.addAll(Sprite.delayed(StageKitC.hit(p, v(0, h, 0), 1.5), 2));
        out.add(sigil(v(0, 0.07, 0), 3.0, 8, 20).at(1));
        out.add(StageKitC.floor("shock", p, 0.1, 0.3, 1.9, 4).at(2));
        return out;
    }
}
