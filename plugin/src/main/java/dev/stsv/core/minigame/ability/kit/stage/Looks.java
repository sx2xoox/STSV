package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The shapes skills are made of, as {@link Sprite} timelines (pure: nothing here touches the world). Each returns the
 * sprites of one shape in a local frame (x left, y up, z forward), to be played at a {@link Place}:
 *
 * <pre>
 * Cast c = ctx.cast(Tier.ULTIMATE);
 * c.play(Place.at(at), Looks.explosion(pal, 3, true));                    // where it burst, floor under it
 * c.play(Place.look(tip, dir), Looks.beam(pal, 12, 0.5, 8));               // from the staff along the aim
 * c.follow(() -&gt; me.isValid() ? Place.at(feet(me)) : null, Looks.aura(pal, 1.0, 60));
 * </pre>
 *
 * How a shape is built so it reads in a fight: it appears small and white-hot, reaches its full size in two or three
 * ticks (one keyframe: the client makes it smooth), holds a moment, then cools (the darker tint) and thins away. The
 * heart of a shape has rank 0, its garnish (debris, smoke) rank 2: a tight budget drops the garnish first.
 * Lists can be shifted in time with {@link Sprite#delayed(List, int)} and joined with {@link #all}.
 */
public final class Looks {

    private Looks() {}

    // ------------------------------------------------------------------------------------------
    // Small things shapes are made of
    // ------------------------------------------------------------------------------------------

    @SafeVarargs
    public static List<Sprite> all(List<Sprite>... lists) {
        List<Sprite> out = new ArrayList<>();
        for (List<Sprite> l : lists) out.addAll(l);
        return out;
    }

    static V v(double x, double y, double z) {
        return new V(x, y, z);
    }

    /** A direction on the unit sphere: i of n, spread evenly (a spiral over the sphere), turned by spin. */
    public static V sphere(int i, int n, double spin) {
        double y = 1 - 2 * (i + 0.5) / n, r = Math.sqrt(Math.max(0, 1 - y * y)), a = i * 2.399963 + spin;
        return new V(Math.cos(a) * r, y, Math.sin(a) * r);
    }

    /** A star-burst flash turned to the camera: pops to size in a tick, cools, is gone. */
    public static Sprite flash(Palette p, V at, double size, int hold) {
        Pose full = Pose.of(at, Turn.none(), size);
        return Sprite.fx("flare").tint(Tint.hot(p)).camera().rank(0)
                .from(full.scaled(0.3)).to(full, 1).hold(hold)
                .recolor(Tint.of(p)).to(full.scaled(0.75).turn(Turn.z(25)), 2).gone(2);
    }

    /** A soft ball of light turned to the camera: swells to size, holds, shrinks away. */
    public static Sprite glow(Tint t, V at, double size, int swell, int hold, int fade) {
        Pose full = Pose.of(at, Turn.none(), size);
        return Sprite.fx("glow").tint(t).camera().from(full.scaled(0.25)).to(full, swell).hold(hold).gone(fade);
    }

    /**
     * A ring that rushes out: centred at, facing (its picture's plane; {@link Turn#floor()} lies it down), from radius
     * r0 to r1 over ticks, then a moment more in the cool colours and gone. sprite: ring (thin) or shock (heavy).
     */
    public static Sprite ring(String sprite, Palette p, V at, Quaternionf facing, double r0, double r1, int ticks) {
        double k = 2 / (sprite.equals("ring") ? 0.86 : 0.95);
        Pose a = Pose.of(at, facing, r0 * k), b = Pose.of(at, facing, r1 * k);
        return Sprite.fx(sprite).tint(Tint.hot(p)).from(a).recolor(Tint.of(p)).ease(b, ticks)
                .recolor(Tint.cool(p)).to(b.scaled(1.07), 2);
    }

    /**
     * The jagged star of a blow (the comic-book hit) at a point, facing (its picture's plane): pops to size across in a
     * tick, holds, cools and shrinks away turning a little. One sprite; the bold heart of an impact.
     */
    public static Sprite burst(Palette p, V at, Quaternionf facing, double size, int hold) {
        Pose full = Pose.of(at, facing, size);
        return Sprite.fx("burst").tint(Tint.hot(p)).rank(0).from(full.scaled(0.3)).to(full, 1).hold(hold)
                .recolor(Tint.of(p)).to(full.scaled(0.8).turned(Turn.z(18)), 2).recolor(Tint.cool(p)).to(full.scaled(0.25).turned(Turn.z(30)), 2);
    }

    /**
     * Speed lines flying out of a point (one sprite: a whole ring of them), facing: from d0 across to d1 over ticks,
     * then thinning away. Round a punch, off a hit, round something that just left.
     */
    public static Sprite lines(Palette p, V at, Quaternionf facing, double d0, double d1, int ticks) {
        Pose a = Pose.of(at, facing, d0), b = Pose.of(at, facing, d1);
        return Sprite.fx("lines").tint(Tint.hot(p)).rank(2).from(a).recolor(Tint.of(p)).ease(b, ticks)
                .recolor(Tint.cool(p)).to(b.scaled(1.18).turned(Turn.z(12)), 2);
    }

    /**
     * Keeps a sprite turning for ticks: every step ticks it is turned on by degPerTick * step about its own axis
     * (own: 'x', 'y' or 'z' of the sprite itself, e.g. 'z' a ring or a swirl about its middle, 'y' a long sprite about
     * its length or the orbit sprite's sparks round their centre). Keep degPerTick * step under 170.
     */
    public static Sprite spin(Sprite s, Pose base, char own, double degPerTick, int step, int ticks) {
        if (s.first() == null) s.from(base);
        double a = 0;
        for (int t = 0; t < ticks; t += step) {
            int n = Math.min(step, ticks - t);
            a += degPerTick * n;
            s.to(base.turned(own == 'x' ? Turn.x(a) : own == 'y' ? Turn.y(a) : Turn.z(a)), n);
        }
        return s;
    }

    /** As {@link #spin}, about an axis of the effect's frame through the sprite's centre ('y': something lying or standing turning about the upright). */
    public static Sprite spinFrame(Sprite s, Pose base, char axis, double degPerTick, int step, int ticks) {
        if (s.first() == null) s.from(base);
        double a = 0;
        for (int t = 0; t < ticks; t += step) {
            int n = Math.min(step, ticks - t);
            a += degPerTick * n;
            s.to(base.turn(Turn.of(axis == 'x' ? Turn.x(a) : axis == 'y' ? Turn.y(a) : Turn.z(a), base.turn())), n);
        }
        return s;
    }

    /** Swells and settles for ticks: base, then k times as big and back, every beat ticks (a head breathing, a ring pulsing). */
    public static Sprite pulse(Sprite s, Pose base, double k, int beat, int ticks) {
        if (s.first() == null) s.from(base.scaled(0.5)).to(base, 1);
        int half = Math.max(1, beat / 2);
        for (int t = 1; t < ticks; t += half * 2) s.to(base.scaled(k), half).to(base, half);
        return s;
    }

    /** Lines bursting out of a point: n spikes of length len along directions spread over the sphere (flat: in facing's plane). */
    public static List<Sprite> spikes(Palette p, V at, int n, double len, double width, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            V d = sphere(i, n, rnd.nextDouble() * 6.28);
            double l = len * (0.7 + 0.6 * rnd.nextDouble());
            Quaternionf q = Turn.yTo(d);
            Pose a = Pose.of(at.add(d, 0.12 * l), q, width, 0.24 * l, width), b = Pose.of(at.add(d, 0.55 * l), q, width, l, width);
            out.add(Sprite.fx("spike").tint(i % 3 == 0 ? Tint.hot(p) : Tint.of(p)).rank(1)
                    .from(a).to(b, 2).hold(1).recolor(Tint.cool(p)).to(Pose.of(at.add(d, 1.0 * l), q, width * 0.25, l * 0.5, width * 0.25), 2));
        }
        return out;
    }

    /**
     * Something thrown that falls: from at with velocity vel (blocks a tick), pulled down by gravity, tumbling, for
     * ticks; it shrinks away at the end. (A keyframe every two ticks or so: the arc reads as an arc.)
     */
    public static Sprite toss(Sprite s, V at, V vel, double gravity, int ticks, double size, Random rnd) {
        Quaternionf q0 = new Quaternionf().rotateXYZ(rnd.nextFloat() * 6f, rnd.nextFloat() * 6f, rnd.nextFloat() * 6f);
        float ax = rnd.nextFloat() - 0.5f, ay = rnd.nextFloat() - 0.5f, az = rnd.nextFloat() - 0.5f + 0.01f;
        double total = Math.toRadians(100 + 60 * rnd.nextDouble()) * 3;
        s.from(Pose.of(at, q0, size * 0.6));
        int parts = Math.clamp(Math.round(ticks / 2f), 3, 6);
        s.path(ticks, parts, f -> {
            double t = ticks * f;
            Quaternionf q = new Quaternionf(q0).rotateAxis((float) (total * f), ax, ay, az);
            return Pose.of(at.add(vel, t).up(-0.5 * gravity * t * t), q, f >= 1 ? size * 0.8 : size);
        });
        return s.gone(2);
    }

    /** Rubble thrown up from a point on the floor: n tinted cubes on arcs outwards. */
    public static List<Sprite> rubble(Tint t, V at, int n, double reach, double size, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + rnd.nextDouble() * 0.7) / n, sp = reach * (0.6 + 0.6 * rnd.nextDouble());
            int ticks = 9 + rnd.nextInt(5);
            double up = 0.2 + 0.14 * rnd.nextDouble(), g = 2 * up / ticks * 1.05;      // back on the floor at the end
            V vel = new V(Math.cos(a) * sp / ticks, up, Math.sin(a) * sp / ticks);
            out.add(toss(Sprite.fx("cube").tint(t).rank(2), at.up(0.1), vel, g, ticks, size * (0.6 + 0.8 * rnd.nextDouble()), rnd));
        }
        return out;
    }

    /** Smoke rolling up: n puffs (camera-facing) swelling and drifting up from around at, starting a few ticks in. */
    public static List<Sprite> smoke(Tint t, V at, int n, double spread, double size, int delay, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            V from = at.add(new V(rnd.nextGaussian(), rnd.nextGaussian() * 0.5, rnd.nextGaussian()), spread * 0.5);
            double s = size * (0.7 + 0.6 * rnd.nextDouble());
            int life = 9 + rnd.nextInt(6);
            Quaternionf roll = Turn.z(rnd.nextDouble() * 360);
            out.add(Sprite.fx("smoke").tint(t).camera().rank(2).at(delay + rnd.nextInt(3))
                    .from(Pose.of(from, roll, s * 0.4)).to(Pose.of(from.up(0.35), roll, s), 3)
                    .to(Pose.of(from.up(0.9 + 0.5 * rnd.nextDouble()), roll, s * 1.15), life).gone(4));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Skill shapes
    // ------------------------------------------------------------------------------------------

    /**
     * An explosion of radius r at the origin: a white flash, a ball of fire swelling out, its shell racing past it,
     * spikes, rubble and smoke; with floor (the floor's height below the origin, a positive number, or negative for
     * none) a shock ring over the ground. About 22 sprites at r = 3.
     */
    public static List<Sprite> explosion(Palette p, double r, double floor, long seed) {
        List<Sprite> out = new ArrayList<>();
        V c = v(0, 0, 0);
        out.add(flash(p, c, r * 2.6, 1));
        Pose orb = Pose.of(c, Turn.none(), r * 1.9);
        out.add(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0).from(orb.scaled(0.2)).ease(orb, 3).recolor(Tint.of(p)).hold(2)
                .to(orb.scaled(0.75), 2).gone(2));
        Pose shell = Pose.of(c, Turn.none(), r * 2.3);
        out.add(Sprite.fx("shell").tint(Tint.of(p)).camera().rank(1).at(1).from(shell.scaled(0.3)).ease(shell, 4).recolor(Tint.cool(p)).to(shell.scaled(1.12), 2));
        out.addAll(spikes(p, c, 8, r * 1.5, 0.3 + r * 0.08, seed));
        if (floor >= 0) {
            V g = v(0, -floor + 0.06, 0);
            out.add(ring("shock", p, g, Turn.floor(), r * 0.3, r * 1.35, 5).rank(0).at(1));
            out.add(Sprite.fx("scorch").tint(Tint.flat(Vfx.mix(p.edge(), 0x000000, 0.5))).rank(2).at(2)
                    .from(Pose.of(g.up(-0.03), Turn.floor(), r * 0.8)).to(Pose.of(g.up(-0.03), Turn.floor(), r * 1.7), 2).hold(16).gone(6));
            out.addAll(rubble(new Tint(p.core(), Vfx.mix(p.body(), 0x70645A, 0.55), 0), g, 6, r * 1.3, 0.3, seed + 1));
        }
        out.addAll(smoke(Tint.SMOKE, c.up(r * 0.2), 4, r * 0.8, r * 0.9, 3, seed + 2));
        return out;
    }

    /** A ground shock ring from the origin out to radius r over ticks, a thinner one behind it. Lies on the local x-z plane. */
    public static List<Sprite> shockwave(Palette p, double r, int ticks) {
        List<Sprite> out = new ArrayList<>();
        out.add(ring("shock", p, v(0, 0.06, 0), Turn.floor(), r * 0.15, r, ticks).rank(0));
        out.add(ring("ring", p, v(0, 0.1, 0), Turn.floor(), r * 0.1, r * 0.72, ticks + 1).rank(1).at(1));
        return out;
    }

    /**
     * A beam from the origin along +z, len long and width thick, burning for hold ticks: it snaps out thin, swells,
     * holds, and thins away; a flare where it starts, rings sliding along it.
     */
    public static List<Sprite> beam(Palette p, double len, double width, int hold) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf q = Turn.x(90);
        Pose full = Pose.of(0, 0, len / 2, q, width, len, width);
        out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(0).from(Pose.of(0, 0, len * 0.15, q, width * 0.2, len * 0.3, width * 0.2))
                .to(full.scaled(0.45, 1, 0.45), 1).recolor(Tint.of(p)).to(full.scaled(1.25, 1, 1.25), 2).to(full, 1).hold(hold)
                .recolor(Tint.cool(p)).to(full.scaled(0.08, 1, 0.08), 3));
        out.add(flash(p, v(0, 0, 0.1), width * 3.2, 1 + hold / 2));
        int rings = Math.max(1, (int) Math.min(4, len / 3));
        for (int i = 0; i < rings; i++) {
            double z = len * (i + 0.6) / (rings + 0.4);
            out.add(ring("ring", p, v(0, 0, z), Turn.none(), width * 0.4, width * (1.5 + 0.3 * i), 3 + i).at(1 + i).rank(2));
        }
        return out;
    }

    /** A jagged path from a to b (local points): about a point every step blocks, thrown off the line by up to jitter. */
    public static List<V> jagged(V a, V b, double step, double jitter, Random rnd) {
        List<V> pts = new ArrayList<>();
        pts.add(a);
        V d = b.sub(a);
        int n = Math.max(2, (int) Math.round(d.len() / step));
        V side = d.norm().cross(Math.abs(d.norm().y()) > 0.9 ? new V(1, 0, 0) : V.UP).norm(), up = side.cross(d.norm());
        for (int i = 1; i < n; i++) {
            double ang = rnd.nextDouble() * 6.283, k = jitter * (0.4 + 0.6 * rnd.nextDouble());
            pts.add(a.add(d, (double) i / n).add(side, Math.cos(ang) * k).add(up, Math.sin(ang) * k));
        }
        pts.add(b);
        return pts;
    }

    /**
     * Lightning from a to b (local points): a jagged channel of bolt segments that flashes white, flickers once and is
     * gone, a flare where it lands. width: about twice the channel's thickness (0.5 to 1 reads well). About 4 + len / 2.2 sprites.
     */
    public static List<Sprite> lightning(Palette p, V a, V b, double width, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        double len = b.sub(a).len();
        List<V> pts = jagged(a, b, Math.max(1.6, len / 7), Math.min(0.9, len * 0.09), rnd);
        for (int i = 0; i + 1 < pts.size(); i++) {
            V x = pts.get(i), y = pts.get(i + 1), d = y.sub(x);
            Quaternionf q = new Quaternionf(Turn.yTo(d)).mul(Turn.y(rnd.nextInt(4) * 90));
            double w = width * 2.2;      // the channel is a fifth of the picture's width
            Pose full = Pose.of(x.lerp(y, 0.5), q, w, d.len() * 1.06, w);
            out.add(Sprite.fx(rnd.nextBoolean() ? "bolt_a" : "bolt_b").tint(Tint.hot(p)).rank(i % 2)
                    .from(full).hold(1).recolor(Tint.of(p)).to(full.scaled(0.35, 1, 0.35), 1)
                    .recolor(Tint.hot(p)).to(full.scaled(1.15, 1, 1.15), 1).hold(1).recolor(Tint.cool(p)).to(full.scaled(0.1, 1, 0.1), 2));
        }
        out.add(flash(p, b, width * 4.2, 2));
        out.add(glow(Tint.hot(p), a, width * 1.6, 1, 2, 2).rank(2));
        return out;
    }

    /** A pillar erupting from the origin straight up: radius r, height h, standing for hold ticks; a ring and a flash at its foot. */
    public static List<Sprite> pillar(Palette p, double r, double h, int hold) {
        List<Sprite> out = new ArrayList<>();
        double w = r * 2.1;
        Pose full = Pose.of(0, h / 2, 0, Turn.none(), w, h, w);
        out.add(Sprite.fx("pillar").tint(Tint.hot(p)).rank(0).from(Pose.of(0, h * 0.06, 0, Turn.none(), w * 1.3, h * 0.12, w * 1.3))
                .recolor(Tint.of(p)).to(Pose.of(0, h * 0.55, 0, Turn.none(), w * 0.9, h * 1.1, w * 0.9), 3).to(full.turned(Turn.y(40)), 2)
                .to(full.turned(Turn.y(40 + 9 * hold)), Math.max(1, hold))
                .recolor(Tint.cool(p)).to(Pose.of(0, h * 0.62, 0, Turn.y(60 + 9 * hold), w * 0.25, h * 1.25, w * 0.25), 4));
        out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(1).at(1).from(Pose.of(0, h * 0.2, 0, Turn.none(), r * 0.5, h * 0.4, r * 0.5))
                .to(Pose.of(0, h * 0.6, 0, Turn.none(), r * 0.8, h * 1.2, r * 0.8), 3).hold(hold).to(Pose.of(0, h * 0.6, 0, Turn.none(), 0.02, h * 1.2, 0.02), 3));
        out.add(ring("shock", p, v(0, 0.06, 0), Turn.floor(), r * 0.4, r * 2.2, 4).rank(1));
        out.add(flash(p, v(0, 0.3, 0), r * 3, 1));
        return out;
    }

    /**
     * A whirlwind standing on the origin, radius r at its top, height h, for ticks: a funnel of wind turning one way
     * and a hot one inside it turning the other, levels (4 to 6) tilted rings of wind stacked up it turning against
     * each other, streaks spiralling up round it, a ring of dust swept over the floor. About 14 + levels + ticks / 3 sprites.
     */
    public static List<Sprite> vortex(Palette p, double r, double h, int ticks, int levels) {
        List<Sprite> out = new ArrayList<>();
        // the funnel (crossed planes: turning it is what makes it whirl), and a narrower white-hot one inside it
        for (int i = 0; i < 2; i++) {
            double w = r * (i == 0 ? 2.25 : 1.3), hh = h * (i == 0 ? 1.04 : 0.86), spin = i == 0 ? 34 : -46;
            Pose small = Pose.of(0, hh * 0.12, 0, Turn.none(), w * 0.35, hh * 0.24, w * 0.35), full = Pose.of(0, hh / 2, 0, Turn.none(), w, hh, w);
            Sprite s = Sprite.fx("funnel").tint(i == 0 ? Tint.of(p) : Tint.hot(p)).rank(0).at(i).from(small).to(full.turned(Turn.y(spin * 3)), 3);
            int left = Math.max(1, ticks - 3 - i);
            double a = spin * 3;
            while (left > 0) {
                int n = Math.min(4, left);
                a += spin * n;
                // breathing as it turns
                s.to(full.turned(Turn.y(a)).scaled(1 + 0.06 * Math.sin(a), 1, 1 + 0.06 * Math.sin(a)), n);
                left -= n;
            }
            out.add(s.recolor(Tint.cool(p)).to(Pose.of(0, hh * 0.6, 0, Turn.y(a + spin * 3), w * 0.2, hh * 1.2, w * 0.2), 3));
        }
        // rings of wind up the funnel, each tilted (flat ones are lines from the side) and turning against the next
        for (int i = 0; i < levels; i++) {
            double f = (i + 0.6) / levels, y = h * f, d = r * (0.3 + 0.8 * f) * 2.5, spin = (i % 2 == 0 ? 1 : -1) * 38, tilt = 90 - (i % 2 == 0 ? 20 : -16);
            Sprite s = Sprite.fx("swirl").tint(i % 2 == 1 ? Tint.hot(p) : Tint.of(p)).rank(1).at(1 + i);
            double a = i * 47;
            s.from(Pose.of(0, y * 0.4, 0, Turn.of(Turn.y(a), Turn.x(tilt)), d * 0.3));
            a += spin * 3;
            s.to(Pose.of(0, y, 0, Turn.of(Turn.y(a), Turn.x(tilt)), d), 3);
            int left = Math.max(1, ticks - 4 - i);
            while (left > 0) {
                int n = Math.min(4, left);
                a += spin * n;
                s.to(Pose.of(0, y + 0.15 * Math.sin(a), 0, Turn.of(Turn.y(a), Turn.x(tilt)), d), n);
                left -= n;
            }
            a += spin * 2;
            out.add(s.recolor(Tint.cool(p)).to(Pose.of(0, y + 0.6, 0, Turn.of(Turn.y(a), Turn.x(tilt)), d * 1.3), 2).gone(2));
        }
        // streaks torn up round it on a rising spiral
        int waves = Math.max(1, (ticks - 6) / 7);
        for (int w = 0; w < waves; w++)
            for (int k = 0; k < 3; k++) {
                double a0 = k * 2.094 + w * 1.1, turn = 3.6, len = 0.9 + 0.25 * k;
                java.util.function.DoubleFunction<Pose> at = f -> {
                    double a = a0 + turn * f, rad = r * (0.4 + 0.75 * f) * 1.08;
                    V tan = new V(-Math.sin(a) * rad * turn, h * 0.9, Math.cos(a) * rad * turn).norm();
                    return Pose.of(Math.cos(a) * rad, 0.2 + h * 0.9 * f, Math.sin(a) * rad, Turn.along(tan), 0.3, len * (0.6 + f), 0.3);
                };
                out.add(Sprite.fx("streak").tint(k == 0 ? Tint.hot(p) : Tint.of(p)).rank(2).at(2 + w * 7 + k * 2).from(at.apply(0).scaled(0.4)).path(10, 5, at).gone(1));
            }
        // the floor under it: dust swept round, a ring thrown out as it lands
        Pose dust = Pose.of(0, 0.08, 0, Turn.floor(), r * 2.6);
        Sprite sw = Sprite.fx("swirl").tint(Tint.cool(p)).rank(1).from(dust.scaled(0.3)).to(dust.turn(Turn.of(Turn.y(-90), Turn.floor())), 3);
        double a = -90;
        for (int left = Math.max(1, ticks - 3); left > 0; left -= 4) {
            a -= 30 * Math.min(4, left);
            sw.to(dust.turn(Turn.of(Turn.y(a), Turn.floor())), Math.min(4, left));
        }
        out.add(sw.gone(3));
        out.add(ring("shock", p, v(0, 0.06, 0), Turn.floor(), r * 0.3, r * 1.25, 5).rank(1));
        return out;
    }

    /** A dome of radius r over the origin for ticks: it swells up, shimmers, and drops; a ring where it meets the floor. */
    public static List<Sprite> dome(Palette p, double r, int ticks) {
        List<Sprite> out = new ArrayList<>();
        double w = r * 2 / 0.9, hgt = r / 0.88;
        Pose full = Pose.of(0, hgt / 2, 0, Turn.none(), w, hgt, w);
        out.add(Sprite.fx("dome").tint(Tint.hot(p)).facing(Sprite.Facing.UPRIGHT).rank(0)
                .from(Pose.of(0, hgt * 0.1, 0, Turn.none(), w * 0.3, hgt * 0.2, w * 0.3)).recolor(Tint.of(p)).ease(full, 4)
                .hold(Math.max(1, ticks - 4)).recolor(Tint.cool(p)).to(Pose.of(0, hgt * 0.05, 0, Turn.none(), w * 1.05, hgt * 0.1, w * 1.05), 3));
        out.add(ring("ring", p, v(0, 0.08, 0), Turn.floor(), r * 0.3, r, 4).rank(1));
        Pose base = Pose.of(0, 0.07, 0, Turn.floor(), r * 2 / 0.86);
        out.add(Sprite.fx("ring").tint(Tint.of(p)).rank(1).at(6).from(base).hold(Math.max(1, ticks - 7)).gone(2));
        return out;
    }

    /**
     * An aura round a body standing on the origin (play it with follow) for ticks: a ring on the floor that pulses,
     * wind turning over it, sparks orbiting them at knee and chest height (one display each: the orbit sprite turned),
     * motes rising. r: about 0.9 for a player. About 5 + ticks / 6 sprites.
     */
    public static List<Sprite> aura(Palette p, double r, int ticks) {
        List<Sprite> out = new ArrayList<>();
        int body = Math.max(1, ticks - 2);
        // the floor: a ring breathing, the wind turning inside it
        Pose ring = Pose.of(0, 0.07, 0, Turn.floor(), r * 1.25 * 2 / 0.86);
        out.add(pulse(Sprite.fx("ring").tint(Tint.of(p)).rank(0).from(ring.scaled(0.3)).recolor(Tint.hot(p)).to(ring, 2), ring, 1.22, 8, body).recolor(Tint.cool(p)).gone(3));
        Pose wind = Pose.of(0, 0.11, 0, Turn.floor(), r * 2.5);
        out.add(spinFrame(Sprite.fx("swirl").tint(Tint.hot(p)).rank(1).from(wind.scaled(0.4)), wind, 'y', 30, 4, body).gone(3));
        // sparks in orbit (the sprite's three sparks sit 0.39 of its size from its axis)
        for (int i = 0; i < 2; i++) {
            Pose o = Pose.of(0, 0.55 + 0.8 * i, 0, Turn.y(i * 60), r * (1.05 - 0.2 * i) / 0.39);
            out.add(spin(Sprite.fx("orbit").tint(i == 0 ? Tint.hot(p) : Tint.of(p)).rank(i).from(o.scaled(0.3, 1, 0.3)), o, 'y', i == 0 ? 30 : -36, 4, body).gone(3));
        }
        int motes = Math.max(2, ticks / 6);
        for (int i = 0; i < motes; i++) {
            double a = i * 2.4, rr = r * 0.8;
            V from = v(Math.cos(a) * rr, 0.15, Math.sin(a) * rr);
            Pose m = Pose.of(from, Turn.y(45), 0.2, 0.7, 0.2);
            out.add(Sprite.fx("streak").tint(Tint.hot(p)).rank(2).at(1 + i * 6).from(m.scaled(0.3)).to(m.at(from.up(0.5)), 2).to(m.at(from.up(1.9)), 5).gone(2));
        }
        return out;
    }

    /**
     * A dash from the origin len blocks along +z (play it at the start, facing the way of the dash; height: the middle
     * of the one dashing above the floor, about 1.1): a spear of light along the path with a white core that lingers,
     * a row of afterimages left standing on the way that go out one after another, speed lines beside it, a ring
     * punched through at the start, the air torn open and a flash at the end. 10 + len / 2 sprites at most.
     */
    public static List<Sprite> dash(Palette p, double len, double height) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf q = Turn.forward();
        Pose line = Pose.of(0, height, len * 0.48, q, 1.5, len * 1.04, 1.5);
        out.add(Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(Pose.of(0, height, len * 0.2, q, 1.0, len * 0.4, 1.0)).to(line.scaled(1.25, 1, 1.25), 1)
                .recolor(Tint.of(p)).to(line, 2).hold(1).recolor(Tint.cool(p)).to(line.scaled(0.1, 1, 0.1), 3));
        Pose core = Pose.of(0, height, len / 2, q, 0.6, len, 0.6);
        out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(0).from(core.scaled(1, 0.3, 1).at(0, height, len * 0.15)).to(core, 1).hold(4)
                .recolor(Tint.of(p)).to(core.scaled(0.08, 1, 0.08), 4));
        // afterimages: where the body was, standing (turned to the camera about the upright), going out in a row
        int n = Math.clamp((int) (len / 2), 3, 5);
        for (int i = 0; i < n; i++) {
            double z = len * (i + 0.4) / n;
            Pose g = Pose.of(0, height * 0.86, z, Turn.none(), 0.95, height * 1.9, 0.95);
            out.add(Sprite.fx("glow").tint(new Tint(p.core(), p.body(), p.body())).facing(Sprite.Facing.UPRIGHT).rank(1).at(i / 2)
                    .from(g.scaled(1.3, 0.8, 1)).to(g, 1).hold(2 + i).recolor(Tint.cool(p)).to(g.scaled(0.45, 1.05, 1), 3).to(g.scaled(0.05, 1.1, 1), 2));
        }
        for (int i = 0; i < 4; i++) {
            double x = (i % 2 == 0 ? 1 : -1) * (0.55 + 0.25 * (i / 2)), y = height + (i < 2 ? 0.5 : -0.55), l = len * (0.55 + 0.1 * i);
            Pose sl = Pose.of(x, y, len * 0.45, q, 0.22, l, 0.22);
            out.add(Sprite.fx("streak").tint(Tint.of(p)).rank(2).at(1).from(sl.scaled(1, 0.3, 1)).to(sl, 1).hold(1 + i % 2).to(sl.scaled(0.2, 1.1, 0.2).moved(0, 0, len * 0.2), 3));
        }
        out.add(ring("shock", p, v(0, height, 0.3), Turn.none(), 0.3, 1.5, 4).rank(1));
        Pose bow = Pose.of(0, height, len - 0.2, q, 2.4, 1.7, 2.4);
        out.add(Sprite.fx("bow").tint(Tint.hot(p)).rank(1).at(1).from(bow.scaled(0.4).moved(0, 0, -1.2)).to(bow, 1).recolor(Tint.of(p)).to(bow.moved(0, 0, 0.5).scaled(1.2, 0.8, 1.2), 2)
                .recolor(Tint.cool(p)).to(bow.moved(0, 0, 0.9).scaled(1.5, 0.2, 1.5), 2));
        out.add(flash(p, v(0, height, len), 2.6, 2).at(1));
        return out;
    }

    /**
     * Something falling out of the sky onto the origin: from offset (local, e.g. 6 to the side and 14 up) in ticks,
     * a white-hot head with a tail of flame along its path. The burst when it lands is the caller's ({@link #explosion}).
     */
    public static List<Sprite> meteor(Palette p, V offset, int ticks, double size) {
        List<Sprite> out = new ArrayList<>();
        V dir = offset.mul(-1).norm();
        Quaternionf tail = Turn.yTo(dir.mul(-1));
        V end = v(0, size * 0.3, 0);
        out.add(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0).from(Pose.of(offset, Turn.none(), size * 0.8)).to(Pose.of(end, Turn.none(), size * 1.5), ticks));
        out.add(Sprite.fx("cube").tint(new Tint(p.core(), Vfx.mix(p.edge(), 0x30241E, 0.5), 0)).rank(0)
                .from(Pose.of(offset, Turn.of(Turn.x(20), Turn.z(30)), size * 0.55)).to(Pose.of(end, Turn.of(Turn.x(160), Turn.z(70)), size * 0.7), ticks));
        double tl = size * 4.5;
        out.add(Sprite.fx("flame").tint(Tint.of(p)).rank(1)
                .from(Pose.of(offset.add(dir, -tl * 0.2), tail, size * 0.9, tl * 0.5, size * 0.9)).to(Pose.of(end.add(dir, -tl * 0.45), tail, size * 1.5, tl, size * 1.5), ticks));
        out.add(Sprite.fx("streak").tint(Tint.hot(p)).rank(2)
                .from(Pose.of(offset.add(dir, -tl * 0.3), Turn.yTo(dir), 0.3, tl * 0.8, 0.3)).to(Pose.of(end.add(dir, -tl * 0.7), Turn.yTo(dir), 0.4, tl * 1.6, 0.4), ticks));
        return out;
    }

    /**
     * A breath of fire (frost, venom) from the origin along +z for ticks, a cone len long and about spread wide at its
     * end: wave after wave of a rolling ball of it (bright from every side), a tongue through each and a darker, wider
     * one round every other; a white jet down the middle, a flare at the mouth. 3 + ticks * 5 / 4 sprites.
     */
    public static List<Sprite> breath(Palette p, double len, double spread, int ticks, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        int waves = Math.max(3, ticks / 2);
        for (int i = 0; i < waves; i++) {
            int at = i * ticks / waves;
            double ang = rnd.nextDouble() * 6.283, off = Math.sqrt(rnd.nextDouble()) * spread * 0.7;
            V d = new V(Math.cos(ang) * off, Math.sin(ang) * off * 0.6, len).norm();
            double far = len * (0.8 + 0.2 * rnd.nextDouble()), big = spread * (1.2 + 0.4 * rnd.nextDouble()) + 0.6;
            Quaternionf roll = Turn.z(rnd.nextDouble() * 360);
            // the body: a ball of fire rolling out, swelling, cooling
            out.add(Sprite.fx("puff").tint(Tint.hot(p)).camera().rank(i % 2).at(at)
                    .from(Pose.of(d.mul(0.5), roll, 0.7)).recolor(Tint.of(p)).to(Pose.of(d.mul(far * 0.5), roll, big * 0.8), 3)
                    .to(Pose.of(d.mul(far * 0.9), new Quaternionf(roll).rotateZ(0.9f), big * 1.15), 3).recolor(Tint.cool(p)).to(Pose.of(d.mul(far).up(0.3), roll, big * 0.4), 2));
            // the core: a tongue through it
            double l = far * (0.75 + 0.2 * rnd.nextDouble()), w = 1.1 + 0.6 * rnd.nextDouble();
            Quaternionf q = new Quaternionf(Turn.yTo(d)).mul(Turn.y(45 + rnd.nextInt(2) * 22));
            out.add(Sprite.fx("flame").tint(Tint.hot(p)).rank(0).at(at)
                    .from(Pose.of(d.mul(0.4), q, w * 0.5, 0.7, w * 0.5)).to(Pose.of(d.mul(l * 0.5), q, w * 1.2, l * 0.7, w * 1.2), 3)
                    .recolor(Tint.of(p)).to(Pose.of(d.mul(l * 0.85), q, w * 1.7, l * 0.5, w * 1.7), 3).gone(2));
            // the edge: a wider, darker one lagging round it
            if (i % 2 == 0) {
                V e = new V(-Math.cos(ang) * spread * 0.3, Math.abs(Math.sin(ang)) * spread * 0.2, len).norm();
                Quaternionf eq = new Quaternionf(Turn.yTo(e)).mul(Turn.y(rnd.nextInt(4) * 22));
                out.add(Sprite.fx("flame").tint(Tint.cool(p)).rank(2).at(at + 1)
                        .from(Pose.of(e.mul(0.5), eq, w, 0.8, w)).to(Pose.of(e.mul(far * 0.55), eq, w * 2.3, far * 0.8, w * 2.3), 4)
                        .to(Pose.of(e.mul(far * 0.95), eq, w * 3.0, far * 0.4, w * 3.0), 3).gone(2));
            }
        }
        Pose jet = Pose.of(0, 0, len * 0.3, Turn.forward(), 0.8, len * 0.6, 0.8);
        Sprite j = Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(jet.scaled(0.6, 0.3, 0.6).at(0, 0, len * 0.1)).to(jet, 2);
        for (int t = 2; t < ticks; t += 3) j.to(jet.scaled(t % 2 == 0 ? 1.25 : 0.85, t % 2 == 0 ? 0.92 : 1.1, t % 2 == 0 ? 1.25 : 0.85), Math.min(3, ticks - t));
        out.add(j.recolor(Tint.of(p)).to(jet.scaled(0.1, 1.1, 0.1), 3));
        out.add(flash(p, v(0, 0, 0.2), 1.8, Math.max(1, ticks - 3)));
        return out;
    }

    /**
     * A wave running over the ground from the origin along +z for len blocks in ticks: a crest of it thrown up (two
     * walls meeting in a bow, about width wide and 0.6 width high), a lower one behind it, a crescent sliding over the
     * floor ahead, rubble tossed up along its way, and where it ends it breaks: a ring over the floor, dust.
     * About 10 + len * 1.3 sprites.
     */
    public static List<Sprite> groundWave(Palette p, double len, double width, int ticks, long seed) {
        List<Sprite> out = new ArrayList<>();
        Tint stone = new Tint(p.core(), Vfx.mix(p.body(), 0x70645A, 0.55), 0);
        double hgt = width * 0.62, wing = width * 0.62, th = 26, sin = Math.sin(Math.toRadians(th)), cos = Math.cos(Math.toRadians(th));
        for (int row = 0; row < 2; row++)
            for (int side = -1; side <= 1; side += 2) {
                double k = row == 0 ? 1 : 0.68, back = row * width * 0.32;
                int sd = side;
                // a wall of the bow: its inner end at the middle ahead, its outer end back and out to its side
                java.util.function.BiFunction<Double, Double, Pose> wall = (z, g) -> Pose.of(sd * wing * 0.5 * cos * g * k, hgt * g * k * 0.5, z - wing * 0.5 * sin * g * k,
                        Turn.y(sd * th), wing * g * k, hgt * g * k, 1);
                Pose a = wall.apply(0.3 - back * 0.3, 0.4), b = wall.apply(len - back, 1.2), up = wall.apply(0.3 - back * 0.3 + len * 0.14, 1.0);
                out.add(Sprite.fx("crest").tint(row == 0 ? Tint.hot(p) : Tint.of(p)).rank(row).at(row * 2).from(a.scaled(1, 0.3, 1)).to(up, 2)
                        .recolor(row == 0 ? Tint.of(p) : Tint.cool(p)).to(b, Math.max(1, ticks - 2))
                        .recolor(Tint.cool(p)).to(wall.apply(len - back + 0.7, 1.3).scaled(1, 0.12, 1).moved(0, -hgt * k * 0.55, 0), 3));
            }
        // the crescent lying down, its bow forward, sliding ahead of the crest
        Quaternionf q = Turn.of(Turn.floor(), Turn.z(-68));
        Pose a = Pose.of(0, 0.1, 0.4, q, width * 0.5), b = Pose.of(0, 0.1, len - width * 0.25, q, width * 1.3);
        out.add(Sprite.fx("crescent").tint(Tint.hot(p)).rank(1).from(a).recolor(Tint.of(p)).to(b, ticks)
                .swap("crescent_thin").recolor(Tint.cool(p)).to(b.moved(0, 0, 0.6).scaled(1.12), 2));
        Random rnd = new Random(seed);
        int n = Math.max(3, (int) (len / 1.6));
        for (int i = 0; i < n; i++) {
            double z = len * (i + 0.5) / n;
            List<Sprite> r = rubble(stone, v((rnd.nextDouble() - 0.5) * width * 0.6, 0, z), 2, 1.1, 0.34, seed + i);
            out.addAll(Sprite.delayed(r, (int) (ticks * (i + 0.5) / n)));
        }
        // where it breaks
        out.add(ring("shock", p, v(0, 0.07, len), Turn.floor(), width * 0.15, width * 0.62, 4).at(ticks).rank(1));
        out.addAll(smoke(Tint.DUST, v(0, 0.4, len), 3, width * 0.5, width * 0.4, ticks, seed + 9));
        return out;
    }
}
