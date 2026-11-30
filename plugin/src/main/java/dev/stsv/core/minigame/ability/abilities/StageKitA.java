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
import java.util.function.IntFunction;

/**
 * Small shapes shared by the looks of blink, chrono, clone, frost, smith, archer, venom, bomber and angler (pure sprite
 * timelines in a local frame: x left, y up, z forward), composed from the stage's sprites and the pack's fx models.
 */
final class StageKitA {

    private StageKitA() {}

    static final V O = new V(0, 0, 0);

    /** A pack model (ability_fx_&lt;name&gt;) as a solid prop. Arrows, harpoons and clock hands are modelled tip to -z: turn them {@link #AHEAD}. */
    static Sprite prop(String name) {
        return Sprite.model("ability_fx_" + name).rank(0);
    }

    /** Turns a model whose tip is its -z to point along the frame's +z. */
    static final Quaternionf AHEAD = Turn.y(180);

    /** A straight line of light from a to b: snaps out fat and white, holds, thins away. */
    static Sprite line(Palette p, V a, V b, double width, int hold) {
        V d = b.sub(a);
        Pose full = Pose.of(a.lerp(b, 0.5), Turn.along(d), width, d.len(), width);
        return Sprite.fx("beam").tint(Tint.hot(p)).rank(0).from(full.scaled(1.8, 1, 1.8)).to(full, 1).hold(hold).recolor(Tint.of(p)).to(full.scaled(0.08, 1, 0.08), 3);
    }

    /** Things thrown out of a point in every direction (upwards mostly), falling: n of make (i), about speed blocks a tick. */
    static List<Sprite> scatter(IntFunction<Sprite> make, V at, int n, double speed, double size, int ticks, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            V d = Looks.sphere(i, n, rnd.nextDouble() * 6.28);
            V vel = new V(d.x(), Math.abs(d.y()) * 0.7 + 0.35, d.z()).mul(speed * (0.7 + 0.6 * rnd.nextDouble()));
            out.add(Looks.toss(make.apply(i).rank(2), at, vel, speed * 0.22, ticks + rnd.nextInt(4), size * (0.7 + 0.6 * rnd.nextDouble()), rnd));
        }
        return out;
    }

    /**
     * A crown thrown up off the floor (a splash, a ring of spikes): n of sprite standing on a ring of radius r round
     * at, leaning outwards by lean degrees, shooting up to height h in 2 ticks, holding, then sinking thin.
     */
    static List<Sprite> crown(String sprite, Tint hot, Tint cold, V at, double r, int n, double h, double w, double lean, int hold, int delay) {
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            V d = new V(Math.cos(a), 0, Math.sin(a)), up = new V(d.x() * Math.sin(Math.toRadians(lean)), Math.cos(Math.toRadians(lean)), d.z() * Math.sin(Math.toRadians(lean)));
            double hh = h * (i % 2 == 0 ? 1 : 0.72);
            Quaternionf q = Turn.yTo(up).mul(Turn.y(i * 37));
            V foot = at.add(d, r);
            out.add(Sprite.fx(sprite).tint(hot).rank(i % 2 == 0 ? 1 : 2).at(delay + i % 2)
                    .from(Pose.of(foot.add(up, hh * 0.1), q, w, hh * 0.2, w)).to(Pose.of(foot.add(up, hh * 0.5), q, w, hh, w), 2).hold(hold)
                    .recolor(cold).to(Pose.of(foot.add(up, hh * 0.3), q, w * 0.25, hh * 0.6, w * 0.25), 3));
        }
        return out;
    }

    /** Props of the pack erupting out of the floor in a ring round at (each leaning outwards), standing for hold ticks, sinking back. */
    static List<Sprite> sprout(String model, V at, double r, int n, double size, double lean, int hold, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + rnd.nextDouble() * 0.5) / n, s = size * (0.75 + 0.5 * rnd.nextDouble());
            V foot = at.add(new V(Math.cos(a), 0, Math.sin(a)), r);
            Quaternionf q = Turn.of(Turn.y(90 - Math.toDegrees(a)), Turn.x(lean * (0.6 + 0.8 * rnd.nextDouble())), Turn.y(rnd.nextInt(4) * 90));
            Pose up = Pose.of(foot, q, s);
            out.add(prop(model).rank(i % 2).at(i % 3).from(Pose.of(foot.up(-0.2), q, s * 0.6, s * 0.05, s * 0.6)).to(up.scaled(1, 1.25, 1), 2).to(up, 1).hold(hold)
                    .to(Pose.of(foot.up(-0.1), q, s * 0.5, s * 0.05, s * 0.5), 4));
        }
        return out;
    }

    /** Light drawn in to a point over ticks: speed lines and a ring closing on it, a ball of light swelling there. */
    static List<Sprite> gather(Palette p, V at, Quaternionf facing, double r, int ticks) {
        List<Sprite> out = new ArrayList<>();
        Pose wide = Pose.of(at, facing, r * 2.4), tight = Pose.of(at, facing, r * 0.5);
        out.add(Sprite.fx("lines").tint(Tint.of(p)).rank(1).from(wide).recolor(Tint.hot(p)).to(tight.turned(Turn.z(30)), ticks).gone(1));
        out.add(Sprite.fx("ring").tint(Tint.of(p)).rank(1).from(Pose.of(at, facing, r * 2)).recolor(Tint.hot(p)).to(Pose.of(at, facing, r * 0.3), ticks).gone(1));
        out.add(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0).from(Pose.of(at, Turn.none(), r * 0.2)).to(Pose.of(at, Turn.none(), r * 0.9), ticks).gone(2));
        return out;
    }

    /** A blot on the floor (scorch sprite in these colours) spreading to radius r, lying for hold ticks, drying away. */
    static Sprite blot(Tint t, V at, double r, int hold) {
        Pose full = Pose.of(at, Turn.floor(), r * 2.1);
        return Sprite.fx("scorch").tint(t).rank(1).from(full.scaled(0.3)).ease(full, 4).hold(hold).gone(5);
    }
}
