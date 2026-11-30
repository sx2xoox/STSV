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

/** 순간이동술사's looks (pure sprite timelines: previewed by StageLooksATest). Its image: a tall tear in space, opening and snapping shut. */
final class BlinkLooks {

    private BlinkLooks() {}

    /** The black of the rift's heart. */
    private static final Tint VOID = new Tint(0x7FF3FF, 0x2A1650, 0x0E0820);

    /**
     * A tear in space standing at mid, h tall: a hairline of light that splits open into a blade of rift (the pack's
     * black crack in its heart), holds, and snaps shut to a line again. 4 sprites.
     */
    static List<Sprite> tear(Palette p, V mid, double h, int hold, int at) {
        Quaternionf up = Turn.y(45);
        double w = h * 0.5;
        Pose open = Pose.of(mid, up, w, h, w), slit = Pose.of(mid, up, w * 0.08, h * 1.25, w * 0.08);
        List<Sprite> out = new ArrayList<>();
        out.add(Sprite.fx("spear").tint(Tint.hot(p)).rank(0).at(at).from(slit).to(open.scaled(1.2, 1, 1.2), 2).recolor(Tint.of(p)).to(open, 1).hold(hold)
                .recolor(Tint.cool(p)).to(slit.scaled(1, 1.1, 1), 2).gone(1));
        out.add(Sprite.fx("lance").tint(VOID).rank(0).at(at + 1).from(Pose.of(mid, Turn.none(), w * 0.1, h * 0.7, w * 0.1)).to(Pose.of(mid, Turn.none(), w * 0.85, h * 0.9, w * 0.85), 2)
                .hold(hold).to(Pose.of(mid, Turn.none(), w * 0.05, h, w * 0.05), 2));
        Pose rift = Pose.of(mid, Turn.none(), h * 0.9);
        out.add(StageKitA.prop("blink_rift").facing(Sprite.Facing.UPRIGHT).lift(0.3).at(at + 1).from(rift.scaled(0.2, 1, 1)).to(rift, 2).hold(hold).to(rift.scaled(0.05, 1.1, 1), 2));
        out.add(Looks.glow(Tint.of(p), mid, h * 0.9, 2, hold, 3).lift(-0.4).rank(2).at(at));
        return out;
    }

    /**
     * 점멸 (origin: the middle of where they stood, upright, +z towards where they land; to: that place, relative):
     * the tear they step into (the air drawn in to it), a thread of light snapping across with afterimages going out
     * along it, and the tear they step out of bursting open with a ring over the floor. About 22 sprites.
     */
    static List<Sprite> blink(Palette p, V to) {
        List<Sprite> out = new ArrayList<>(tear(p, StageKitA.O, 2.6, 4, 0));
        out.add(Sprite.fx("lines").tint(Tint.of(p)).camera().rank(1).from(Pose.of(StageKitA.O, Turn.none(), 4.2)).recolor(Tint.hot(p)).to(Pose.of(StageKitA.O, Turn.z(40), 1.0), 3).gone(1));
        out.add(Looks.ring("ring", p, new V(0, -0.9, 0), Turn.floor(), 1.6, 0.2, 4).rank(2));
        // across: the thread, and where the body passed
        out.add(StageKitA.line(p, StageKitA.O, to, 0.45, 2));
        Pose blade = Pose.of(to.mul(0.5), Turn.along(to), 1.1, to.len(), 1.1);
        out.add(Sprite.fx("spear").tint(Tint.of(p)).rank(1).from(blade.scaled(1, 0.2, 1).at(to.mul(0.15))).to(blade, 1).hold(1).recolor(Tint.cool(p)).to(blade.scaled(0.08, 1, 0.08), 3));
        int n = Math.clamp((int) (to.len() / 2), 2, 4);
        for (int i = 0; i < n; i++) {
            Pose g = Pose.of(to.mul((i + 0.6) / (n + 0.6)).up(-0.1), Turn.none(), 0.9, 2.0, 0.9);
            out.add(Sprite.fx("glow").tint(Tint.of(p)).facing(Sprite.Facing.UPRIGHT).rank(2).at(1).from(g.scaled(1.3, 0.8, 1)).to(g, 1).hold(1 + i * 2)
                    .recolor(Tint.cool(p)).to(g.scaled(0.05, 1.1, 1), 3));
        }
        // out of the far tear
        out.addAll(tear(p, to, 2.2, 3, 2));
        out.add(Looks.flash(p, to, 2.6, 1).at(2));
        out.add(Looks.burst(p, to, Turn.zTo(to.mul(-1)), 2.4, 1).rank(1).at(2));
        out.add(Looks.ring("shock", p, to.up(-0.93), Turn.floor(), 0.3, 1.8, 4).rank(1).at(3));
        out.add(Looks.lines(p, to.up(-0.9), Turn.floor(), 1.5, 4.0, 4).at(3));
        return out;
    }

    /** The ambush in hand (rides on the feet) for ticks: rift sparks circling the waist, a second ring of them the other way. */
    static List<Sprite> ready(Palette p, int ticks) {
        Pose a = Pose.of(0, 1.0, 0, Turn.none(), 0.65 / 0.39), b = Pose.of(0, 1.35, 0, Turn.x(18), 0.5 / 0.39);
        return List.of(Looks.spin(Sprite.fx("orbit").tint(Tint.hot(p)).rank(0).from(a.scaled(0.3, 1, 0.3)), a, 'y', 34, 4, ticks).gone(2),
                Looks.spin(Sprite.fx("orbit").tint(Tint.of(p)).rank(1).from(b.scaled(0.3, 1, 0.3)), b, 'y', -42, 4, ticks).gone(2));
    }

    /**
     * 기습 landing (origin: the struck body's middle, +z back to the attacker): the air cracks: two cuts of light
     * crossing, a black crack opening behind them, a jagged burst and lines. 8 sprites.
     */
    static List<Sprite> ambush(Palette p) {
        List<Sprite> out = new ArrayList<>();
        V at = new V(0, 0, 0.3);
        for (int i = 0; i < 2; i++) {
            Pose cut = Pose.of(at, Turn.z(i == 0 ? 42 : -48), 0.7, 3.6, 0.7);
            out.add(Sprite.fx("lance").tint(Tint.hot(p)).rank(0).at(i).from(cut.scaled(1.5, 0.15, 1.5)).to(cut, 1).hold(2).recolor(Tint.of(p)).to(cut.scaled(0.1, 1.2, 0.1), 3));
        }
        Pose crack = Pose.of(0, 0, 0.1, Turn.none(), 3.0);
        out.add(Sprite.fx("crack").tint(VOID).rank(0).from(crack.scaled(0.3)).to(crack, 2).hold(5).to(crack.scaled(1.1), 2).gone(2));
        out.add(Looks.flash(p, at, 2.6, 1));
        out.add(Looks.burst(p, at, Turn.none(), 2.4, 1).rank(1));
        out.add(Looks.ring("shock", p, at, Turn.none(), 0.2, 1.5, 3).rank(1).at(1));
        out.add(Looks.lines(p, at, Turn.none(), 1.4, 4.2, 3).at(1));
        out.add(StageKitA.prop("blink_rift").facing(Sprite.Facing.UPRIGHT).lift(0.5).rank(1).from(Pose.of(StageKitA.O, Turn.none(), 0.3, 1.6, 1)).to(Pose.of(StageKitA.O, Turn.none(), 1.6), 2).hold(5)
                .to(Pose.of(StageKitA.O, Turn.none(), 0.05, 1.8, 1), 2));
        return out;
    }

    /**
     * 차원 교환 (origin: the caster's old feet, upright, +z to where they land; to: that place, relative): a great
     * tear where the victim is dropped (a burst and a cracked floor under them), a tear where the caster steps out,
     * and two comets of rift crossing between them on bowed paths: one each way. About 34 sprites.
     */
    static List<Sprite> swap(Palette p, V to) {
        V mine = new V(0, 1, 0), theirs = to.up(1);
        List<Sprite> out = new ArrayList<>(tear(p, mine, 3.4, 9, 0));
        out.addAll(tear(p, theirs, 2.6, 6, 1));
        out.add(StageKitA.line(p, mine, theirs, 0.4, 3));
        for (int i = 0; i < 2; i++) {
            V a = i == 0 ? mine : theirs, b = i == 0 ? theirs : mine;
            double side = i == 0 ? 1 : -1, bow = Math.min(3, 0.8 + to.len() * 0.18);
            java.util.function.DoubleFunction<V> at = f -> a.lerp(b, f).add(new V(side * bow * Math.sin(Math.PI * f), 0.8 * Math.sin(Math.PI * f), 0));
            java.util.function.DoubleFunction<Pose> tail = f -> {
                V here = at.apply(f), d = here.sub(at.apply(Math.max(0, f - 0.12)));
                double l = Math.min(4.5, to.len() * 0.45);
                return Pose.of(here.add(d.norm(), -l * 0.5), Turn.along(d), 1.0, l, 1.0);
            };
            out.add(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0).from(Pose.of(a, Turn.none(), 0.6)).path(5, 5, f -> Pose.of(at.apply(f), Turn.none(), 1.5)).gone(2));
            out.add(Sprite.fx("tail").tint(i == 0 ? Tint.of(p) : Tint.hot(p)).rank(0).at(1).from(tail.apply(0.15).scaled(1, 0.2, 1)).path(4, 4, f -> tail.apply(0.2 + 0.8 * f))
                    .recolor(Tint.cool(p)).to(tail.apply(1).scaled(0.1, 0.3, 0.1), 2));
        }
        // the victim thrown out where the caster stood
        out.add(Looks.flash(p, mine, 3.6, 2).at(3));
        out.add(Looks.burst(p, mine, Turn.zTo(to), 3.2, 2).at(3));
        out.add(Looks.ring("shock", p, new V(0, 0.07, 0), Turn.floor(), 0.4, 2.6, 5).rank(0).at(3));
        out.add(Looks.lines(p, new V(0, 0.12, 0), Turn.floor(), 2, 6.5, 5).at(3));
        Pose crack = Pose.of(0, 0.04, 0, Turn.floor(), 4.2);
        out.add(Sprite.fx("crack").tint(Tint.hot(p)).rank(1).at(3).from(crack.scaled(0.3)).to(crack, 2).recolor(Tint.of(p)).hold(8).recolor(VOID).hold(6).gone(3));
        out.addAll(Looks.spikes(p, mine, 6, 1.8, 0.3, 11).stream().map(s -> s.delayed(3)).toList());
        // the caster out of theirs
        out.add(Looks.flash(p, theirs, 2.4, 1).at(4));
        out.add(Looks.ring("shock", p, to.up(0.07), Turn.floor(), 0.3, 1.9, 4).rank(1).at(4));
        return out;
    }
}
