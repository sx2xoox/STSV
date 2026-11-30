package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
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

/** 중력술사's looks (pure sprite timelines; previewed by StageLooksBTest): a black heart in a violet shell, everything falling in, then down. */
final class GravityLooks {

    private GravityLooks() {}

    /** The black hole's own colours: a black heart, violet round it, a pale lilac rim. */
    static Tint hole(Palette p) {
        return new Tint(Vfx.mix(p.edge(), 0x000000, 0.6), Vfx.mix(p.body(), p.edge(), 0.35), p.core());
    }

    /** The pull they carry (rides on the feet) for ticks: three motes on a tilted orbit round the body (ticks * 18 degrees: whole turns of a third, so one follows another without a jump). */
    static List<Sprite> carried(Palette p, int ticks) {
        Pose o = Pose.of(0, 1.0, 0, Turn.x(20), 0.8 / 0.39);
        return List.of(Looks.spin(Sprite.fx("orbit").tint(Tint.of(p)).rank(2).from(o), o, 'y', 18, 5, ticks));
    }

    /** 추락 (origin: an airborne enemy's feet): weights of violet streaming down off them, a ring pressed down. */
    static List<Sprite> weight(Palette p) {
        List<Sprite> out = new ArrayList<>();
        for (int k = 0; k < 3; k++) {
            double x = Math.cos(k * 2.1) * 0.32, z = Math.sin(k * 2.1) * 0.32;
            Pose a = Pose.of(x, -0.2, z, Turn.y(45), 0.3, 0.5, 0.3), b = Pose.of(x, -1.0, z, Turn.y(45), 0.34, 1.7, 0.34);
            out.add(Sprite.fx("streak").tint(k == 0 ? Tint.hot(p) : Tint.of(p)).rank(k == 0 ? 1 : 2).at(k).from(a).to(b, 3).recolor(Tint.cool(p)).to(b.moved(0, -0.7, 0).scaled(0.2, 0.5, 0.2), 2));
        }
        Pose r0 = Pose.of(0, 0.1, 0, Turn.floor(), 1.7), r1 = Pose.of(0, -0.7, 0, Turn.floor(), 0.9);
        out.add(Sprite.fx("ring").tint(Tint.of(p)).rank(1).from(r0).to(r1, 4).recolor(Tint.cool(p)).gone(2));
        return out;
    }

    /** The sphere is born (origin: where it starts): everything round it drawn in, a flash, a ring snapping shut. */
    static List<Sprite> born(Palette p) {
        return List.of(Looks.flash(p, v(0, 0, 0), 2.2, 1), Looks.lines(p, v(0, 0, 0), Turn.none(), 4.2, 1.0, 3).camera(),
                Looks.ring("ring", p, v(0, 0, 0), Turn.none(), 1.7, 0.25, 3).camera().rank(1));
    }

    /**
     * 중력 구체 in flight (rides on it) for life ticks: a black heart throbbing in a violet shell, a flat accretion
     * disc turning round it (the well model, a whirl under it, sparks in orbit), and wave after wave of lines falling
     * in from pull blocks out.
     */
    static List<Sprite> orb(Palette p, double pull, int life) {
        List<Sprite> out = new ArrayList<>();
        Pose heart = Pose.of(0, 0, 0, Turn.none(), 2.3);
        out.add(Looks.pulse(Sprite.fx("glow").tint(hole(p)).camera().lift(0.2).rank(0).from(heart.scaled(0.1)).to(heart, 3), heart, 1.18, 6, life));
        Pose shell = Pose.of(0, 0, 0, Turn.none(), 3.1);
        out.add(Looks.pulse(Sprite.fx("shell").tint(Tint.of(p)).camera().rank(0).from(shell.scaled(0.1)).to(shell, 4), shell, 0.9, 8, life));
        Quaternionf tilt = Turn.of(Turn.z(14), Turn.x(-12));
        Pose disc = Pose.of(0, 0, 0, tilt, 4.6);
        out.add(Looks.spin(Sprite.model("ability_fx_well").rank(1).from(disc.scaled(0.05)).to(disc, 4), disc, 'y', 28, 4, life));
        Pose whirl = Pose.of(0, -0.05, 0, new Quaternionf(tilt).mul(Turn.floor()), 6.0);
        out.add(Looks.spin(Sprite.fx("swirl").tint(Tint.of(p)).rank(1).at(1).from(whirl.scaled(0.2)).to(whirl, 3), whirl, 'z', -34, 4, life));
        Pose sparks = Pose.of(0, 0, 0, tilt, 1.25 / 0.39);
        out.add(Looks.spin(Sprite.fx("orbit").tint(Tint.of(p)).rank(2).at(2).from(sparks.scaled(0.3, 1, 0.3)), sparks, 'y', -30, 4, life));
        for (int t = 3; t + 6 < life; t += 6) out.add(Looks.lines(p, v(0, 0, 0), Turn.z(t * 20), pull * 1.5, 3.0, 5).camera().lift(-0.3).at(t));
        return out;
    }

    /**
     * The end (origin: the sphere): it falls in on itself for two ticks, then bursts (with the damage), radius r: a
     * flash, a ball of violet swelling out with its shell racing past, a black heart left in it a moment, spikes and
     * a ring thrown out.
     */
    static List<Sprite> collapse(Palette p, double r, long seed) {
        List<Sprite> out = new ArrayList<>();
        Pose heart = Pose.of(0, 0, 0, Turn.none(), 2.3);
        out.add(Sprite.fx("glow").tint(hole(p)).camera().lift(0.3).rank(0).from(heart).to(heart.scaled(0.25), 2).to(heart.scaled(1.1), 2).hold(3).gone(3));
        out.add(Looks.ring("ring", p, v(0, 0, 0), Turn.none(), 2.4, 0.3, 2).camera().rank(1));
        out.add(Looks.flash(p, v(0, 0, 0), r * 2.4, 1).at(2));
        Pose ball = Pose.of(0, 0, 0, Turn.none(), r * 1.9);
        out.add(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0).at(2).from(ball.scaled(0.2)).ease(ball, 3).recolor(Tint.of(p)).hold(2).to(ball.scaled(0.7), 2).gone(2));
        Pose shell = Pose.of(0, 0, 0, Turn.none(), r * 2.4);
        out.add(Sprite.fx("shell").tint(Tint.of(p)).camera().lift(-0.2).rank(1).at(3).from(shell.scaled(0.3)).ease(shell, 4).recolor(Tint.cool(p)).to(shell.scaled(1.12), 2));
        out.add(Looks.ring("shock", p, v(0, 0, 0), Turn.floor(), r * 0.3, r * 1.3, 5).at(2).rank(1));
        out.add(Looks.lines(p, v(0, 0, 0), Turn.none(), r * 1.2, r * 3.2, 4).camera().at(3));
        out.addAll(Sprite.delayed(Looks.spikes(p, v(0, 0, 0), 8, r * 1.4, 0.36, seed), 2));
        return out;
    }

    /**
     * 들었다 내리꽂기 (origin: the circle's middle on the floor), radius r, up ticks until the slam: gravity lets go:
     * the circle lit on the floor and whirling, a column of violet falling upward, stones and streaks rising out of
     * the floor and hanging; over it a lid of force gathers, and when the time is up it is slammed down flat.
     */
    static List<Sprite> lift(Palette p, double r, int up, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        Pose ring = Pose.of(0, 0.07, 0, Turn.floor(), r * 2 / 0.86);
        out.add(Looks.pulse(Sprite.fx("ring").tint(Tint.hot(p)).rank(0).from(ring.scaled(0.2)).recolor(Tint.of(p)).to(ring, 3), ring, 0.94, 6, up).recolor(Tint.cool(p)).gone(3));
        Pose whirl = Pose.of(0, 0.1, 0, Turn.floor(), r * 1.9);
        out.add(Looks.spinFrame(Sprite.fx("swirl").tint(Tint.of(p)).rank(1).from(whirl.scaled(0.3)), whirl, 'y', 26, 4, up + 2).recolor(Tint.cool(p)).gone(3));
        out.add(Looks.flash(p, v(0, 0.6, 0), r * 0.9, 1));
        double w = r * 0.85, h = 7;
        Pose col = Pose.of(0, h / 2, 0, Turn.none(), w, h, w);
        out.add(Sprite.fx("pillar").tint(Tint.hot(p)).rank(0).from(col.scaled(1.2, 0.1, 1.2).at(0, 0.3, 0)).recolor(Tint.of(p)).to(col.turned(Turn.y(50)), 4)
                .to(col.turned(Turn.y(50 + 8 * up)).scaled(0.8, 1.05, 0.8), Math.max(1, up - 4)).recolor(hole(p)).to(col.scaled(1.6, 0.04, 1.6).at(0, 0.15, 0), 3));
        // the lid: gathers high over the circle, comes down with the slam
        Pose lid = Pose.of(0, 6.4, 0, Turn.of(Turn.x(-14), Turn.floor()), r * 1.5), low = Pose.of(0, 0.14, 0, Turn.floor(), r * 2.2);
        out.add(Looks.spinFrame(Sprite.fx("shock").tint(Tint.of(p)).rank(0).at(3).from(lid.scaled(0.2)).to(lid, 3), lid, 'y', -30, 4, Math.max(1, up - 6))
                .recolor(Tint.hot(p)).to(low, 3).recolor(Tint.of(p)).to(low.scaled(1.2), 3).recolor(Tint.cool(p)).to(low.scaled(1.3), 2));
        // stones of the floor rising and hanging, dropped with the slam
        for (int i = 0; i < 7; i++) {
            double a = i * 2.4 + rnd.nextDouble(), d = r * Math.sqrt((i + 0.6) / 7.6), top = 1.6 + rnd.nextDouble() * 2.6, s = 0.3 + rnd.nextDouble() * 0.25;
            Quaternionf q = new Quaternionf().rotateXYZ(rnd.nextFloat() * 3, rnd.nextFloat() * 3, rnd.nextFloat() * 3);
            Pose a0 = Pose.of(Math.cos(a) * d, 0.1, Math.sin(a) * d, q, s * 0.5), a1 = Pose.of(Math.cos(a) * d, top, Math.sin(a) * d, new Quaternionf(q).rotateY(2f), s);
            out.add(Sprite.fx("cube").tint(new Tint(p.core(), Vfx.mix(p.body(), 0x4A4458, 0.6), 0)).rank(2).at(1 + i % 3).from(a0).ease(a1, Math.max(3, up - 2 - i % 3))
                    .to(a0.size(s), 3).gone(2));
        }
        out.addAll(StageKitB.rising(Tint.of(p), r * 0.95, 4.5, Math.clamp(up / 2, 4, 9), 2, 2, seed + 1));
        return out;
    }

    /** Held in the air (rides on the middle of a caught body) for ticks: sparks in a tight orbit, a thin shell round them. */
    static List<Sprite> held(Palette p, int ticks) {
        Pose shell = Pose.of(0, 0, 0, Turn.none(), 2.3);
        return List.of(StageKitB.orbit(Tint.of(p), v(0, 0, 0), 0.85, 16, 36, ticks),
                Sprite.fx("shell").tint(Tint.of(p)).camera().rank(2).from(shell.scaled(0.3)).to(shell, 3).hold(Math.max(1, ticks - 5)).gone(2));
    }

    /** Slammed (rides on the middle of the falling body): a streak of violet torn out above it, a white head under it. */
    static List<Sprite> drop(Palette p, int life) {
        Pose tail = Pose.of(0, 2.4, 0, Turn.y(45), 1.0, 5.0, 1.0);
        return List.of(Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(tail.scaled(1, 0.2, 1).at(0, 0.6, 0)).to(tail, 2).recolor(Tint.of(p)).hold(life),
                Looks.glow(Tint.hot(p), v(0, -0.5, 0), 1.6, 1, life, 1).rank(1));
    }

    /** The crater (origin: where the body hits the floor): a hard flash, the floor stove in and cracked, a wave racing out, stone thrown up. */
    static List<Sprite> slam(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, 3.4, 6));
        out.add(Looks.flash(p, v(0, 0.5, 0), 3.8, 1));
        out.add(Looks.burst(p, v(0, 0.1, 0), Turn.floor(), 3.6, 1).rank(0));
        Pose crater = Pose.of(0, 0.02, 0, Turn.y(seed * 37 % 360), 2.4);
        out.add(Sprite.model("ability_fx_crater").rank(1).from(crater.scaled(0.3, 1, 0.3)).to(crater, 2).hold(14).to(crater.scaled(1, 0.05, 1), 5));
        out.add(StageKitB.decal("crack", p, v(0, 0.05, 0), seed * 53 % 360, 3.6, 8));
        Pose col = Pose.of(0, 2.2, 0, Turn.y(45), 0.9, 4.4, 0.9);
        out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(1).from(col).recolor(Tint.of(p)).to(col.scaled(0.1, 1, 0.1), 3));
        out.addAll(Looks.rubble(new Tint(p.core(), Vfx.mix(p.body(), 0x4A4458, 0.6), 0), v(0, 0, 0), 5, 2.4, 0.34, seed));
        return out;
    }
}
