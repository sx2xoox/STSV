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

/** 시간술사's looks (pure sprite timelines: previewed by StageLooksATest). Its image: a clock face on the floor, the pack's own hands turning on it. */
final class ChronoLooks {

    private ChronoLooks() {}

    /** The stopped world's grey. */
    static final Tint GREY = new Tint(0xF2F2FA, 0xB8B8C8, 0x5A5A6C);

    /** The pack's clock hand lying on the floor at the origin, len long from the hub to its tip, pointing deg clockwise from +z (seen from above). */
    private static Pose hand(double y, double len, double deg, double width) {
        return Pose.of(0, y, 0, Turn.y(180 - deg), width * len * 1.2, 1 + len, len / 0.97);
    }

    /** A hand turned through sweep degrees over ticks (keyframes of at most 120 degrees), from deg. */
    private static Sprite sweep(Sprite s, double y, double len, double w, double deg, double sweep, int ticks) {
        int steps = Math.max(1, (int) Math.ceil(Math.abs(sweep) / 120));
        return s.path(ticks, steps, f -> hand(y, len, deg + sweep * f, w));
    }

    /**
     * A clock face lying on the origin, radius r: its rim, the minute marks (one sprite: a ring of strokes), the four
     * hours as bright studs. The hands are the caller's. 7 sprites; shows for ticks, cold (grey) after warm ticks.
     */
    private static List<Sprite> face(Palette p, double r, int ticks, int warm, int at) {
        List<Sprite> out = new ArrayList<>();
        Tint cold = warm < ticks ? GREY : Tint.of(p);
        Pose rim = Pose.of(0, 0.07, 0, Turn.floor(), r * 2 / 0.86), marks = Pose.of(0, 0.09, 0, Turn.floor(), r * 1.72), in = Pose.of(0, 0.08, 0, Turn.floor(), r * 0.5 / 0.86);
        out.add(Sprite.fx("ring").tint(Tint.hot(p)).rank(0).at(at).from(rim.scaled(0.15)).recolor(Tint.of(p)).ease(rim, 4).hold(Math.max(1, warm - 4)).recolor(cold)
                .hold(Math.max(1, ticks - warm)).to(rim.scaled(1.08), 2).gone(2));
        out.add(Sprite.fx("lines").tint(Tint.hot(p)).rank(0).at(at).from(marks.scaled(0.15)).recolor(Tint.of(p)).ease(marks, 4).hold(Math.max(1, warm - 4)).recolor(cold)
                .hold(Math.max(1, ticks - warm)).to(marks.scaled(1.1), 2).gone(2));
        out.add(Sprite.fx("ring").tint(Tint.of(p)).rank(1).at(at + 1).from(in.scaled(0.2)).to(in, 3).hold(Math.max(1, warm - 4)).recolor(cold).hold(Math.max(1, ticks - warm)).gone(3));
        for (int i = 0; i < 4; i++) {
            double a = Math.PI / 2 * i;
            Pose stud = Pose.of(Math.sin(a) * r * 0.86, 0.1, Math.cos(a) * r * 0.86, Turn.of(Turn.y(Math.toDegrees(a)), Turn.floor()), r * 0.2, r * 0.42, r * 0.2);
            out.add(Sprite.fx("shard").tint(Tint.hot(p)).rank(1).at(at + 2).from(stud.scaled(0.2)).to(stud, 2).hold(Math.max(1, warm - 4)).recolor(cold)
                    .hold(Math.max(1, ticks - warm)).gone(3));
        }
        return out;
    }

    /**
     * 되감기 (origin: the feet where they land, upright, +z back to where they were; from: that place, relative): a
     * clock face under them whose hands spin BACKWARDS, a thread of gold reeled in from where they were with arrowheads
     * lit one after another back along it, a ring closing where they left. About 20 sprites.
     */
    static List<Sprite> rewind(Palette p, V from) {
        double r = 2.3;
        List<Sprite> out = new ArrayList<>(face(p, r, 16, 16, 0));
        out.add(sweep(StageKitA.prop("clock_hand").at(1).from(hand(0.16, r * 0.3, 60, 0.4)).to(hand(0.16, r * 0.82, 60, 0.4), 2), 0.16, r * 0.82, 0.4, 60, -720, 9)
                .to(hand(0.16, r * 0.82, 60 - 720 + 12, 0.4), 1).to(hand(0.16, r * 0.82, 60 - 720, 0.4), 1).hold(2).gone(3));
        out.add(sweep(StageKitA.prop("clock_hand").at(1).from(hand(0.13, r * 0.2, 200, 0.6)).to(hand(0.13, r * 0.52, 200, 0.6), 2), 0.13, r * 0.52, 0.6, 200, -150, 9).hold(4).gone(3));
        out.add(Looks.flash(p, new V(0, 1.0, 0), 2.6, 1));
        // the way back: a thread reeled in, afterimages along it going out from the far end first
        V a = from.up(1), b = new V(0, 1, 0), d = a.sub(b);
        Pose thread = Pose.of(b.lerp(a, 0.5), Turn.along(d), 0.5, d.len(), 0.5);
        out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(0).from(thread.scaled(1.6, 1, 1.6)).to(thread, 1).hold(1).recolor(Tint.of(p))
                .to(Pose.of(b.add(d, 0.08), Turn.along(d), 0.2, d.len() * 0.16, 0.2), 5).gone(1));
        // the sign of it: arrowheads along the way, pointing back, lit one after another towards the clock
        int n = Math.clamp((int) (d.len() / 1.8), 2, 4);
        Quaternionf back = Turn.of(Turn.along(d.mul(-1)), Turn.y(-45));
        for (int i = 0; i < n; i++) {
            double f = (n - i) / (n + 0.6);
            Pose g = Pose.of(b.lerp(a, f), back, 1.5, 2.0, 1);
            out.add(Sprite.fx("arrow").tint(Tint.hot(p)).rank(1).at(i * 2).from(g.scaled(0.4)).to(g, 1).recolor(Tint.of(p)).to(g.at(b.lerp(a, f - 0.1)), 3)
                    .recolor(Tint.cool(p)).to(g.at(b.lerp(a, f - 0.16)).scaled(0.15, 1, 1), 2));
        }
        out.add(Looks.ring("ring", p, from.up(0.08), Turn.floor(), 1.7, 0.15, 5).rank(1));
        out.add(Looks.ring("shock", p, new V(0, 0.07, 0), Turn.floor(), r * 0.4, r * 1.3, 4).rank(1).at(9));
        return out;
    }

    /**
     * 시간 정지 (origin: the caster's feet) for ticks: a great clock face thrown open over the whole reach, its long
     * hand racing round and STOPPING dead, a ring of gold rushing out; then everything gold goes grey and stays, the
     * hands still, its rim heavy; at the end the face lets go. About 20 sprites.
     */
    static List<Sprite> stop(Palette p, double r, int ticks) {
        int warm = 9;
        List<Sprite> out = new ArrayList<>(face(p, r, ticks, warm, 0));
        Tint gold = new Tint(0xFFFFFF, p.core(), p.body());
        Sprite big = StageKitA.prop("clock_hand").from(hand(0.2, r * 0.25, 30, 0.5)).to(hand(0.2, r * 0.8, 30, 0.5), 2);
        out.add(sweep(big, 0.2, r * 0.8, 0.5, 30, 330, 5).to(hand(0.2, r * 0.8, 366, 0.5), 1).to(hand(0.2, r * 0.8, 360, 0.5), 1).hold(Math.max(1, ticks - 9))
                .to(hand(0.2, r * 0.8, 400, 0.5), 2).gone(2));
        Sprite small = StageKitA.prop("clock_hand").from(hand(0.16, r * 0.15, 250, 0.8)).to(hand(0.16, r * 0.5, 250, 0.8), 2);
        out.add(sweep(small, 0.16, r * 0.5, 0.8, 250, 50, 5).hold(Math.max(1, ticks - 7)).gone(3));
        out.add(Looks.flash(p, new V(0, 0.4, 0), r * 0.7, 2));
        out.add(Looks.ring("shock", p, new V(0, 0.12, 0), Turn.floor(), r * 0.1, r * 1.05, 6).rank(0));
        // light beating on the hub while it turns, then the stopped air: the rim heavy and grey until time runs again
        out.add(Looks.glow(gold, new V(0, 0.5, 0), 1.6, 2, warm - 3, 3).rank(1));
        Pose edge = Pose.of(0, 0.05, 0, Turn.floor(), r * 2 / 0.95);
        out.add(Sprite.fx("shock").tint(Tint.of(p)).rank(1).at(6).from(edge.scaled(0.97)).to(edge, 2).recolor(GREY).hold(Math.max(1, ticks - 10)).to(edge.scaled(1.1), 2).gone(1));
        return out;
    }

    /**
     * A body stopped in time (origin: its feet) for ticks: a grey bubble of stopped air closed on it, a small dial at
     * its feet whose hand ticks on once every half second. 4 sprites.
     */
    static List<Sprite> held(Palette p, int ticks) {
        List<Sprite> out = new ArrayList<>();
        Pose shell = Pose.of(0, 1.0, 0, Turn.none(), 2.5);
        out.add(Sprite.fx("shell").tint(Tint.hot(p)).camera().rank(0).at(4).from(shell.scaled(1.8)).to(shell, 2).recolor(GREY).hold(Math.max(1, ticks - 7)).to(shell.scaled(1.15), 1));
        Pose rim = Pose.of(0, 0.14, 0, Turn.floor(), 0.9 * 2 / 0.86);
        out.add(Sprite.fx("ring").tint(Tint.of(p)).rank(1).at(4).from(rim.scaled(0.3)).to(rim, 2).hold(Math.max(1, ticks - 7)).gone(2));
        Sprite h = StageKitA.prop("clock_hand").rank(1).at(4).from(hand(0.2, 0.2, 0, 0.6)).to(hand(0.2, 0.8, 0, 0.6), 2);
        int beats = Math.max(0, (ticks - 9) / 10);
        for (int k = 1; k <= beats; k++) h.hold(8).to(hand(0.2, 0.8, 30 * k, 0.6), 2);
        out.add(h.hold(Math.max(1, ticks - 9 - beats * 10)).gone(2));
        out.add(Looks.flash(p, new V(0, 1.0, 0), 1.8, 1).at(4));
        return out;
    }

    /**
     * Time runs again on a body (origin: its middle, +z back to the caster): the stopped moment breaks off it like
     * glass: a jagged burst, the bubble flying apart in grey shards, a ring. 11 sprites.
     */
    static List<Sprite> resume(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, StageKitA.O, 2.8, 1));
        out.add(Looks.burst(p, StageKitA.O, Turn.none(), 2.8, 1));
        Pose shell = Pose.of(StageKitA.O, Turn.none(), 2.5);
        out.add(Sprite.fx("shell").tint(GREY).camera().rank(1).from(shell).to(shell.scaled(1.5), 2).gone(1));
        out.add(Looks.ring("shock", p, StageKitA.O, Turn.none(), 0.3, 1.7, 3).rank(1));
        out.add(Looks.lines(p, StageKitA.O, Turn.none(), 1.6, 4.4, 3));
        out.addAll(StageKitA.scatter(i -> Sprite.fx("shard").tint(i % 2 == 0 ? GREY : Tint.of(p)), StageKitA.O, 6, 0.3, 0.75, 8, seed));
        return out;
    }

    /** 가속 (rides on the feet) for ticks: a ring of sand thrown off, then the stage's aura wound round them with a clock hand racing round their feet. */
    static List<Sprite> haste(Palette p, int ticks) {
        List<Sprite> out = new ArrayList<>(Looks.aura(p, 0.9, ticks));
        out.add(Looks.ring("shock", p, new V(0, 0.08, 0), Turn.floor(), 0.3, 1.6, 4).rank(1));
        Sprite h = StageKitA.prop("clock_hand").rank(1).from(hand(0.15, 0.3, 0, 0.5)).to(hand(0.15, 1.1, 0, 0.5), 2);
        out.add(sweep(h, 0.15, 1.1, 0.5, 0, 36.0 * (ticks - 4), Math.max(1, ticks - 4)).gone(2));
        return out;
    }
}
