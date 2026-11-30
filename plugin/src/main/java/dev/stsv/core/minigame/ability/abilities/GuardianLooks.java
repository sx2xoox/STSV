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

import static dev.stsv.core.minigame.ability.abilities.StageKitB.v;

/** 수호자's looks (pure sprite timelines; previewed by StageLooksBTest): a shell of blue light with wards turning round it, a palisade of light slammed down. */
final class GuardianLooks {

    private GuardianLooks() {}

    /** 버팀 (origin: the feet): braced: a ring knocked out over the floor, a star of light at the shield. */
    static List<Sprite> braced(Palette p) {
        return List.of(Looks.ring("shock", p, v(0, 0.08, 0), Turn.floor(), 0.3, 1.6, 4), Looks.flash(p, v(0, 1.2, 0), 2.0, 1));
    }

    /** Braced or steeled (rides on the feet) for ticks: a slow blue ward turning round the waist. */
    static List<Sprite> ward(Palette p, int ticks) {
        Pose o = Pose.of(0, 0.9, 0, Turn.none(), 0.78 / 0.39);
        return List.of(Looks.spin(Sprite.fx("orbit").tint(Tint.of(p)).rank(2).from(o), o, 'y', 9, 10, ticks));
    }

    /**
     * 보호막 (rides on the feet) for ticks: a shell of blue light snapping up round the body and breathing, a
     * brighter one inside it, three ward plates turning round it at chest height, a ring on the floor under it.
     */
    static List<Sprite> barrier(Palette p, int ticks) {
        List<Sprite> out = new ArrayList<>();
        int body = Math.max(2, ticks - 5);
        Pose shell = Pose.of(0, 0.98, 0, Turn.none(), 2.9);
        out.add(Looks.pulse(Sprite.fx("shell").tint(Tint.hot(p)).camera().rank(0).from(shell.scaled(0.2)).to(shell.scaled(1.15), 2).recolor(Tint.of(p)).to(shell, 2), shell, 1.05, 10, body)
                .recolor(Tint.cool(p)).gone(3));
        Pose inner = Pose.of(0, 0.98, 0, Turn.none(), 2.2);
        out.add(Looks.pulse(Sprite.fx("shell").tint(Tint.hot(p)).camera().lift(0.2).rank(1).at(1).from(inner.scaled(0.2)).to(inner, 3), inner, 0.93, 10, body).gone(2));
        for (int i = 0; i < 3; i++) {
            double a0 = i * 120;
            Sprite w = Sprite.model("ability_fx_ward").rank(1).at(2 + i);
            java.util.function.DoubleFunction<Pose> at = deg -> {
                double a = Math.toRadians(deg);
                return Pose.of(Math.sin(a) * 1.55, 1.05, Math.cos(a) * 1.55, Turn.of(Turn.y(deg), Turn.x(90)), 1.25);
            };
            w.from(at.apply(a0).scaled(0.1));
            int left = Math.max(1, body - 2 - i);
            for (double a = a0; left > 0; left -= 4) w.to(at.apply(a += 6.0 * Math.min(4, left)), Math.min(4, left));
            out.add(w.gone(3));
        }
        Pose floor = Pose.of(0, 0.07, 0, Turn.floor(), 1.45 * 2 / 0.86);
        out.add(Looks.pulse(Sprite.fx("ring").tint(Tint.hot(p)).rank(1).from(floor.scaled(0.2)).recolor(Tint.of(p)).to(floor, 3), floor, 1.1, 10, body).recolor(Tint.cool(p)).gone(3));
        return out;
    }

    /** Raised (origin: the feet): a flash, a ring of air out from the feet, lines off the new shell. */
    static List<Sprite> raise(Palette p) {
        return List.of(Looks.flash(p, v(0, 1.0, 0), 3.0, 1), Looks.ring("shock", p, v(0, 0.08, 0), Turn.floor(), 0.4, 2.0, 4).rank(1),
                Looks.lines(p, v(0, 1.0, 0), Turn.none(), 3.0, 5.4, 3).camera().at(1));
    }

    /**
     * A blow swallowed (origin: the middle of the body, +z to the attacker): the shell flaring where it was struck:
     * a star and rings rippling out over its skin, the whole shell flashing white for a blink.
     */
    static List<Sprite> blocked(Palette p) {
        List<Sprite> out = new ArrayList<>();
        V skin = v(0, 0, 1.3);
        out.add(Looks.burst(p, skin, Turn.none(), 1.7, 1).rank(0));
        out.add(Looks.ring("ring", p, skin, Turn.none(), 0.2, 0.8, 3).rank(1));
        out.add(Looks.ring("ring", p, v(0, 0, 1.1), Turn.none(), 0.4, 1.3, 4).at(1).rank(2));
        Pose shell = Pose.of(0, 0, 0, Turn.none(), 3.0);
        out.add(Sprite.fx("shell").tint(Tint.hot(p)).camera().lift(0.3).rank(1).from(shell).to(shell.scaled(1.18), 1).recolor(Tint.of(p)).to(shell, 3).gone(1));
        return out;
    }

    /** Spent (origin: the middle of the body): the shell shatters: a flash, a jagged star, its shards thrown out and falling, a ring of blue racing out. */
    static List<Sprite> shatter(Palette p, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, v(0, 0, 0), 4.0, 1));
        out.add(Looks.burst(p, v(0, 0, 0), Turn.none(), 3.6, 1).camera().lift(-0.2));
        Pose shell = Pose.of(0, 0, 0, Turn.none(), 3.0);
        out.add(Sprite.fx("shell").tint(Tint.hot(p)).camera().rank(1).from(shell).to(shell.scaled(1.5), 2).recolor(Tint.cool(p)).to(shell.scaled(1.7), 1));
        for (int i = 0; i < 10; i++) {
            V d = Looks.sphere(i, 10, rnd.nextDouble() * 6);
            int ticks = 9 + rnd.nextInt(5);
            out.add(Looks.toss(Sprite.fx("shard").tint(i % 3 == 0 ? Tint.hot(p) : Tint.of(p)).rank(i < 5 ? 1 : 2), d.mul(1.2), d.mul(0.2).up(0.12), 0.05, ticks, 0.5 + rnd.nextDouble() * 0.35, rnd));
        }
        out.add(Looks.ring("shock", p, v(0, -0.85, 0), Turn.floor(), 0.4, 2.8, 5).rank(1));
        return out;
    }

    /** Its time up (origin: the middle of the body): the shell lets go: a ring rising off it, motes of it drifting up. */
    static List<Sprite> lapse(Palette p, long seed) {
        Pose a = Pose.of(0, 0.2, 0, Turn.floor(), 2.6), b = Pose.of(0, 1.6, 0, Turn.floor(), 1.2);
        List<Sprite> out = new ArrayList<>(StageKitB.rising(Tint.of(p), 1.1, 2.4, 4, 0, 1, seed));
        out.add(Sprite.fx("ring").tint(Tint.of(p)).rank(1).from(a).to(b, 5).recolor(Tint.cool(p)).gone(2));
        return out;
    }

    /**
     * 철벽 (origin: the feet), radius r: the shield driven into the floor: a column of light, a wave of it rolling out
     * to the edge, and a palisade of blue blades slammed down out of the air all round at the edge, standing a moment
     * (ward sigils lit on the floor between them); the floor cracked under the blow.
     */
    static List<Sprite> slam(Palette p, double r, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.pillar(p, 0.75, 5.0, 3));
        out.addAll(Sprite.delayed(Looks.shockwave(p, r + 0.6, 6), 1));
        out.add(Looks.burst(p, v(0, 0.09, 0), Turn.floor(), r * 1.1, 2).rank(1));
        out.add(StageKitB.decal("crack", p, v(0, 0.04, 0), seed * 41 % 360, r * 1.3, 8));
        int n = 10;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n, x = Math.cos(a) * r, z = Math.sin(a) * r, h = 3.0 + (i % 2) * 0.8;
            Quaternionf q = Turn.of(Turn.y(90 - Math.toDegrees(a) + 45), Turn.x(180));
            Pose high = Pose.of(x, 6.5, z, q, 0.9, h * 0.6, 0.9), down = Pose.of(x, h * 0.5 - 0.1, z, q, 1.35, h, 1.35);
            out.add(Sprite.fx("spear").tint(Tint.hot(p)).rank(i % 2).at(1 + i % 3).from(high).to(down, 2).recolor(Tint.of(p)).to(down.scaled(1.12, 0.96, 1.12), 2).to(down, 2).hold(7)
                    .recolor(Tint.cool(p)).to(down.scaled(0.15, 1.05, 0.15), 4));
            if (i % 2 == 0) {
                double b = a + Math.PI / n;
                Pose w = Pose.of(Math.cos(b) * r, 0.08, Math.sin(b) * r, Turn.y(90 - Math.toDegrees(b)), 1.9);
                out.add(Sprite.model("ability_fx_ward").rank(2).at(4).from(w.scaled(0.1)).to(w, 2).hold(9).to(w.scaled(1.1, 0.05, 1.1), 3));
            }
        }
        out.add(Looks.lines(p, v(0, 0.14, 0), Turn.floor(), r * 1.2, r * 3.0, 4).at(2));
        return out;
    }
}
