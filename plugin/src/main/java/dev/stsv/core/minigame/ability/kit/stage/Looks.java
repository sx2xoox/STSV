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
     * ticks; it shrinks away at the end. (Four keyframes: the arc is drawn in three straight pieces.)
     */
    public static Sprite toss(Sprite s, V at, V vel, double gravity, int ticks, double size, Random rnd) {
        Quaternionf q = new Quaternionf().rotateXYZ(rnd.nextFloat() * 6f, rnd.nextFloat() * 6f, rnd.nextFloat() * 6f);
        Quaternionf step = new Quaternionf().rotateAxis((float) Math.toRadians(100 + 60 * rnd.nextDouble()), rnd.nextFloat() - 0.5f, rnd.nextFloat() - 0.5f,
                rnd.nextFloat() - 0.5f + 0.01f);
        s.from(Pose.of(at, q, size * 0.6));
        int parts = 3, done = 0;
        for (int i = 1; i <= parts; i++) {
            int t = Math.round(ticks * i / (float) parts);
            q = new Quaternionf(q).mul(step);
            V pos = at.add(vel, t).up(-0.5 * gravity * t * t);
            s.to(Pose.of(pos, q, i == parts ? size * 0.8 : size), Math.max(1, t - done));
            done = t;
        }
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
     * A whirlwind standing on the origin: rings of wind stacked up to height h, wider with height, each turning about
     * the upright axis, for ticks. levels rings (4 to 6).
     */
    public static List<Sprite> vortex(Palette p, double r, double h, int ticks, int levels) {
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < levels; i++) {
            double f = (i + 0.5) / levels, y = h * f, rad = r * (0.35 + 0.75 * f), d = rad * 2.1;
            double spin = (i % 2 == 0 ? 1 : -1) * 115;
            Sprite s = Sprite.fx("swirl").tint(i == levels - 1 ? Tint.hot(p) : Tint.of(p)).rank(i == 0 ? 0 : 1).at(i);
            Quaternionf q = Turn.of(Turn.y(i * 47), Turn.floor());
            s.from(Pose.of(0, y * 0.4, 0, q, d * 0.3));
            double a = i * 47;
            int left = ticks - i, first = 3;
            a += spin * 0.7;
            s.to(Pose.of(0, y, 0, Turn.of(Turn.y(a), Turn.floor()), d), first);
            left -= first;
            while (left > 0) {
                int n = Math.min(4, left);
                a += spin * n / 4.0;
                s.to(Pose.of(0, y + 0.12 * Math.sin(a), 0, Turn.of(Turn.y(a), Turn.floor()), d), n);
                left -= n;
            }
            a += spin * 0.5;
            out.add(s.recolor(Tint.cool(p)).to(Pose.of(0, y + 0.5, 0, Turn.of(Turn.y(a), Turn.floor()), d * 1.25), 2).gone(2));
        }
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
     * An aura round a body standing on the origin (play it with follow): two rings of wind turning about them at knee
     * and chest height, motes rising, for ticks. r: about 0.9 for a player.
     */
    public static List<Sprite> aura(Palette p, double r, int ticks) {
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            double y = 0.35 + 0.95 * i, d = r * (2.3 - 0.4 * i), spin = i == 0 ? 120 : -120, a = 0;
            Sprite s = Sprite.fx("swirl").tint(i == 0 ? Tint.of(p) : Tint.hot(p)).rank(i).from(Pose.of(0, y, 0, Turn.floor(), d * 0.4));
            int left = ticks - 2;
            s.to(Pose.of(0, y, 0, Turn.of(Turn.y(spin * 0.5), Turn.floor()), d), 2);
            a = spin * 0.5;
            while (left > 0) {
                int n = Math.min(4, left);
                a += spin * n / 4.0;
                s.to(Pose.of(0, y, 0, Turn.of(Turn.y(a), Turn.floor()), d), n);
                left -= n;
            }
            out.add(s.gone(3));
        }
        int motes = Math.max(2, ticks / 8);
        for (int i = 0; i < motes; i++) {
            double a = i * 2.4, rr = r * 0.75;
            V from = v(Math.cos(a) * rr, 0.2, Math.sin(a) * rr);
            Pose m = Pose.of(from, Turn.x(0), 0.12, 0.5, 0.12);
            out.add(Sprite.fx("streak").tint(Tint.hot(p)).rank(2).at(i * 8).from(m.scaled(0.3)).to(m.at(from.up(0.5)), 2).to(m.at(from.up(1.7)), 5).gone(2));
        }
        return out;
    }

    /**
     * A dash from the origin len blocks along +z (play it at the start, facing the way of the dash): a blade of light
     * along the path that thins away, speed lines beside it, a ring punched through at the start, a flash at the end.
     */
    public static List<Sprite> dash(Palette p, double len, double height) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf q = Turn.x(90);
        Pose line = Pose.of(0, height, len / 2, q, 0.7, len, 0.7);
        out.add(Sprite.fx("lance").tint(Tint.hot(p)).rank(0).from(Pose.of(0, height, len * 0.2, q, 0.5, len * 0.4, 0.5)).to(line.scaled(1.4, 1.08, 1.4), 1)
                .recolor(Tint.of(p)).to(line, 2).hold(2).recolor(Tint.cool(p)).to(line.scaled(0.1, 1, 0.1), 4));
        for (int i = 0; i < 4; i++) {
            double x = (i % 2 == 0 ? 1 : -1) * (0.45 + 0.2 * (i / 2)), y = height + (i < 2 ? 0.45 : -0.5), l = len * (0.55 + 0.1 * i);
            Pose sl = Pose.of(x, y, len * 0.45, q, 0.14, l, 0.14);
            out.add(Sprite.fx("streak").tint(Tint.of(p)).rank(2).at(1).from(sl.scaled(1, 0.3, 1)).to(sl, 1).hold(1 + i % 2).to(sl.scaled(0.2, 1.1, 0.2).moved(0, 0, len * 0.2), 3));
        }
        out.add(ring("ring", p, v(0, height, 0.3), Turn.none(), 0.3, 1.5, 4).rank(1));
        out.add(flash(p, v(0, height, len), 2.4, 2).at(1));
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
     * A breath of fire (frost, venom) from the origin along +z: tongues thrown out in a cone len long, half as wide at
     * its end as spread, wave after wave for ticks.
     */
    public static List<Sprite> breath(Palette p, double len, double spread, int ticks, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        int n = Math.max(4, ticks * 3 / 2);
        for (int i = 0; i < n; i++) {
            int at = i * ticks / n;
            double ang = rnd.nextDouble() * 6.283, off = Math.sqrt(rnd.nextDouble()) * spread;
            V d = new V(Math.cos(ang) * off, Math.sin(ang) * off * 0.7, len).norm();
            double l = len * (0.75 + 0.3 * rnd.nextDouble()), w = 0.5 + 0.5 * rnd.nextDouble();
            Quaternionf q = new Quaternionf(Turn.yTo(d)).mul(Turn.y(rnd.nextInt(4) * 45));
            Pose a = Pose.of(d.mul(0.4), q, w * 0.4, 0.6, w * 0.4), b = Pose.of(d.mul(l * 0.55), q, w * 1.2, l * 0.55, w * 1.2),
                    c = Pose.of(d.mul(l * 0.95), q, w * 1.9, l * 0.35, w * 1.9);
            out.add(Sprite.fx("flame").tint(i % 3 == 0 ? Tint.hot(p) : Tint.of(p)).rank(i % 3 == 0 ? 0 : 1).at(at)
                    .from(a).to(b, 3).recolor(Tint.cool(p)).to(c, 3).gone(2));
        }
        out.add(flash(p, v(0, 0, 0.2), 1.4, Math.max(1, ticks / 2)));
        return out;
    }

    /**
     * A wave running over the ground from the origin along +z for len blocks: a crescent front that widens as it goes,
     * a second behind it, rubble thrown up along its way.
     */
    public static List<Sprite> groundWave(Palette p, double len, double width, int ticks, long seed) {
        List<Sprite> out = new ArrayList<>();
        // the crescent lying down, its bow forward
        Quaternionf q = Turn.of(Turn.floor(), Turn.z(-68));
        for (int i = 0; i < 2; i++) {
            double w = width * (1 - 0.3 * i);
            Pose a = Pose.of(0, 0.1 + 0.05 * i, 0.2, q, w * 0.5), b = Pose.of(0, 0.1 + 0.05 * i, len - w * 0.4, q, w * 1.25);
            out.add(Sprite.fx("crescent").tint(i == 0 ? Tint.hot(p) : Tint.of(p)).rank(i).at(i * 2).from(a).recolor(Tint.of(p)).to(b, ticks)
                    .swap("crescent_thin").recolor(Tint.cool(p)).to(b.moved(0, 0, 0.5).scaled(1.1), 2));
        }
        Random rnd = new Random(seed);
        int n = Math.max(3, (int) (len / 1.4));
        for (int i = 0; i < n; i++) {
            double z = len * (i + 0.5) / n;
            List<Sprite> r = rubble(new Tint(p.core(), Vfx.mix(p.body(), 0x70645A, 0.55), 0), v((rnd.nextDouble() - 0.5) * width * 0.5, 0, z), 2, 0.9, 0.26, seed + i);
            out.addAll(Sprite.delayed(r, (int) (ticks * (i + 0.5) / n)));
        }
        return out;
    }
}
