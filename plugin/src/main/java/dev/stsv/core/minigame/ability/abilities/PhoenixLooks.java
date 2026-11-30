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

import static dev.stsv.core.minigame.ability.abilities.StageKitC.v;

/**
 * 불사조's skills as stage sprites (pure). The wings and tail are the ability's own models; these are the fire they
 * make: the streaming wake of a glide (a bow of heat ahead, ribbons of flame off the wing tips), tongues of fire left
 * standing on the ground, the heap of ashes and its heartbeat, the burst of the rebirth, and the fire dropped in flight.
 */
final class PhoenixLooks {

    private PhoenixLooks() {}

    /** A tongue of fire standing at at for ticks: leaps up, flickers in its own rhythm, sinks. */
    static Sprite tongue(Palette p, V at, double w, double h, int ticks, Random rnd, boolean hot) {
        Quaternionf q = Turn.y(rnd.nextInt(8) * 22.5);
        Sprite s = Sprite.fx(hot ? "flame" : "pillar").tint(hot ? Tint.hot(p) : Tint.of(p)).from(Pose.of(at.up(0.05), q, w, 0.15, w)).to(Pose.of(at.up(h * 0.6), q, w, h * 1.2, w), 2);
        for (int left = ticks - 6; left > 0; ) {
            int n = Math.min(left, 3 + rnd.nextInt(3));
            double k = 0.65 + 0.5 * rnd.nextDouble();
            s.to(Pose.of(at.up(h * k / 2), q, w * (1.1 - 0.2 * rnd.nextDouble()), h * k, w), n);
            left -= n;
        }
        return s.recolor(Tint.cool(p)).to(Pose.of(at.up(0.05), q, w * 0.4, 0.1, w * 0.4), 4);
    }

    /** The wings snap open (origin: the feet, +z the glide): a ring of heat off the floor, a flare at the back. */
    static List<Sprite> open(Palette p) {
        return List.of(StageKitC.floor("shock", p, 0.07, 0.3, 2.0, 4), Looks.flash(p, v(0, 1.4, -0.3), 3.2, 1), Looks.lines(p, v(0, 1.3, -0.2), Turn.none(), 1.5, 4.5, 4).rank(1));
    }

    /**
     * The wake of the flying body (rides on its feet, +z its heading) for ticks, size 1 for the glide and 1.6 for the
     * great form: a bow of heat ahead of it, ribbons of flame streaming back off the wing tips, a tail of fire behind,
     * a glow at its heart.
     */
    static List<Sprite> wake(Palette p, int ticks, double size, boolean bow) {
        List<Sprite> out = new ArrayList<>();
        int body = Math.max(1, ticks - 2);
        if (bow) {
            Pose b = Pose.of(0, 1.15, 1.3, Turn.forward(), 2.6 * size, 2.0 * size, 2.6 * size);
            out.add(Looks.pulse(Sprite.fx("bow").tint(Tint.hot(p)).rank(0).from(b.scaled(0.3).moved(0, 0, -1)).to(b, 2), b, 1.1, 4, body).recolor(Tint.cool(p)).to(b.scaled(1.4, 0.2, 1.4), 2));
        }
        for (int side = -1; side <= 1; side += 2) {
            double x = side * (0.9 + 0.5 * size), len = 2.2 + 1.2 * size;
            Pose r = Pose.of(x, 1.45, -len * 0.5 - 0.2, Turn.backward(), 0.6 + 0.3 * size, len, 0.6 + 0.3 * size);
            Sprite s = Sprite.fx("tail").tint(Tint.of(p)).rank(0).from(r.scaled(1, 0.1, 1).at(x, 1.45, -0.3)).to(r, 3);
            for (int t = 3; t < ticks; t += 4) s.to(r.scaled(1.2, 1.12, 1.2).moved(0, 0.12, 0), 2).to(r.moved(0, -0.1, 0), 2);
            out.add(s.recolor(Tint.cool(p)).to(r.scaled(0.1, 1.2, 0.1), 3));
            Pose thin = Pose.of(x * 0.55, 1.2, -len * 0.65, Turn.backward(), 0.3, len * 1.15, 0.3);
            out.add(Sprite.fx("streak").tint(Tint.hot(p)).rank(1).from(thin.scaled(1, 0.1, 1).at(x * 0.55, 1.2, -0.3)).to(thin, 3).hold(body).to(thin.scaled(0.1, 1.2, 0.1), 3));
        }
        Pose f = Pose.of(0, 1.0, -1.6 * size, Turn.backward(), 1.5 * size, 3.0 * size, 1.5 * size);
        Sprite fl = Sprite.fx("flame").tint(Tint.hot(p)).rank(1).from(f.scaled(1, 0.2, 1).at(0, 1.0, -0.3)).to(f, 2);
        for (int t = 2; t < ticks; t += 3) fl.to(f.scaled(t % 2 == 0 ? 1.25 : 0.85, t % 2 == 0 ? 0.9 : 1.15, t % 2 == 0 ? 1.25 : 0.85).turned(Turn.y(t * 30)), 3);
        out.add(fl.recolor(Tint.cool(p)).gone(3));
        Pose heart = Pose.of(0, 1.25, 0, Turn.none(), 1.6 + 0.6 * size);
        out.add(Looks.pulse(Sprite.fx("glow").tint(Tint.hot(p)).camera().lift(-0.7).rank(2), heart, 1.15, 6, body).gone(3));
        return out;
    }

    /** A burn on the ground (origin: there) for ticks: two tongues of fire standing on it. */
    static List<Sprite> burn(Palette p, int ticks, long seed) {
        Random rnd = new Random(seed);
        return List.of(tongue(p, v(0, 0, 0), 1.6, 2.0, ticks, rnd, true).rank(0), tongue(p, v(rnd.nextGaussian() * 0.3, 0, rnd.nextGaussian() * 0.3), 1.9, 1.3, ticks, rnd, false).rank(1).at(1));
    }

    /** Burnt to ashes (origin: the feet) for ticks: the body goes up in a burst, embers are drawn back in over the heap, which beats like a heart. */
    static List<Sprite> ashes(Palette p, int ticks) {
        List<Sprite> out = new ArrayList<>(), shifted = out;
        Pose in = StageKitC.flat(v(0, 0.12, 0), 3.4, 0);
        shifted.add(Looks.spinFrame(Sprite.fx("swirl").tint(Tint.of(p)).rank(0).at(4).from(in.scaled(1.2)), in, 'y', 24, 4, Math.max(1, ticks - 8)).to(in.scaled(0.15), 3));
        for (int i = 0; i * 9 < ticks; i++) shifted.add(StageKitC.floor("ring", p, 0.1, 0.25, 0.8 + 0.18 * i, 3).at(i * 9).rank(0));
        Pose ember = Pose.of(0, 0.45, 0, Turn.none(), 1.3);
        shifted.add(Looks.pulse(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0).at(4), ember, 1.5, 9, Math.max(1, ticks - 5)).gone(1));
        return out;
    }

    /** Out of the ashes, or taking wing (origin: the feet): a wave of heat out to r, a pillar of fire, flame leaping up all round like a crown. */
    static List<Sprite> rebirth(Palette p, double r) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r + 0.5, 6));
        out.add(Looks.flash(p, v(0, 1.2, 0), 4.5, 2));
        out.add(Looks.burst(p, v(0, 0.07, 0), Turn.floor(), r * 1.6, 2));
        out.addAll(Sprite.delayed(Looks.pillar(p, 1.0, 5.5, 5), 2));
        Random rnd = new Random(8);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            out.add(tongue(p, v(Math.cos(a) * 1.5, 0, Math.sin(a) * 1.5), 1.5, i % 2 == 0 ? 3.4 : 2.2, 11 + i % 3, rnd, i % 2 == 1).rank(1 + i % 2).at(1 + i % 3));
        }
        return out;
    }

    /** Fire dropped from the flying phoenix (origin: half a block over where it lands; from: the flyer from there): a spear of flame down, a burst and a ring of heat. */
    static List<Sprite> dive(Palette p, V from, double r) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf q = Turn.along(from.mul(-1));
        double len = from.len();
        Pose full = Pose.of(from.mul(0.5), q, 1.5, len, 1.5);
        out.add(Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(Pose.of(from.mul(0.85), q, 0.8, len * 0.3, 0.8)).to(full, 2).recolor(Tint.of(p)).hold(1).recolor(Tint.cool(p)).to(full.scaled(0.1, 1, 0.1), 3));
        out.add(Looks.flash(p, from, 1.8, 1));
        out.addAll(Sprite.delayed(Looks.explosion(p, r * 0.75, 0.5, 6), 2));
        return out;
    }
}
