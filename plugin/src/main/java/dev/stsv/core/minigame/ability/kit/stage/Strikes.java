package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static dev.stsv.core.minigame.ability.kit.stage.Looks.flash;
import static dev.stsv.core.minigame.ability.kit.stage.Looks.lines;
import static dev.stsv.core.minigame.ability.kit.stage.Looks.ring;
import static dev.stsv.core.minigame.ability.kit.stage.Looks.v;

/**
 * The shapes of a basic attack (a left click), as {@link Sprite} timelines: the four melee swings with their weapon's
 * ghost, what a landed hit leaves on the victim, and a staff's bolt (its flare, its head and tail, its end). Pure;
 * {@link dev.stsv.core.minigame.ability.kit.BasicFx} picks the shape for a weapon's fx, keeps the combo and plays them.
 *
 * <p>Frames: a swing is built round the attacker's shoulder (origin a little under the eyes, z along the aim, the
 * frame already rolled for a diagonal cut); {@link #smash} stands upright on the attacker's feet; a hit is built on
 * the victim's middle with +z towards the attacker; a bolt's parts ride on the bolt with +z along its flight.
 * step: 0 a swing before the weapon has charged (faint), 1 and 2 the combo's cuts, 3 its finisher.
 */
public final class Strikes {

    private Strikes() {}

    /** How far a weapon model's middle is above its grip, and how far from the shoulder a swing's ghost weapon is held out (blocks). */
    private static final double GRIP = 0.36, ARM = 0.7;

    // ------------------------------------------------------------------------------------------
    // Swings
    // ------------------------------------------------------------------------------------------

    /**
     * The crescent's pose in a swing plane. plane turns the canonical plane (the local x-z plane: forward z, left x)
     * into the swing's; c is where the crescent's bow points in it (degrees from forward, positive to the left); dir +1
     * when it leads to the left (the picture mirrored: its hot head is drawn on the right).
     */
    private static Pose crescent(V centre, Quaternionf plane, double c, int dir, double size) {
        // lying in the plane unturned, the bow points 20 degrees off forward, towards its tail
        Quaternionf q = new Quaternionf(plane).mul(Turn.y(c + dir * 20)).mul(Turn.floor());
        if (dir > 0) q.mul(Turn.y(180));
        return Pose.of(centre, q, size);
    }

    /**
     * A crescent sweeping through a swing: in the plane (its turn takes the local x-z plane to the swing's), the blade
     * going from angle a0 to a1 (degrees from the plane's forward, positive to its left), radius r.
     */
    private static Sprite sweep(Palette p, V centre, Quaternionf plane, double a0, double a1, double r, int rank) {
        int dir = a1 > a0 ? 1 : -1;
        double d = 2 * r / 0.96, lag = dir * 62;
        double mid = a0 + (a1 - a0) * 0.68;
        return Sprite.fx("crescent").tint(Tint.hot(p)).rank(rank)
                .from(crescent(centre, plane, a0 - lag, dir, d * 0.62))
                .to(crescent(centre, plane, mid - lag, dir, d), 2)
                .recolor(Tint.of(p)).to(crescent(centre, plane, a1 - lag, dir, d * 1.05), 2)
                .swap("crescent_thin").recolor(Tint.cool(p)).to(crescent(centre, plane, a1 - lag + dir * 16, dir, d * 1.08), 2);
    }

    /** The weapon's pose at blade angle a in a swing plane: its grip out at arm's length (inside the crescent), its edge leading. */
    private static Pose held(V centre, Quaternionf plane, double a, int dir, double scale) {
        double rad = Math.toRadians(a);
        V d = new V(Math.sin(rad), 0, Math.cos(rad)), up = new V(0, dir, 0);
        Quaternionf q = new Quaternionf(plane).mul(Turn.basis(d.cross(up), d, up));
        V at = centre.add(Turn.apply(plane, d), ARM + GRIP * scale);
        return Pose.of(at, q, scale);
    }

    /** Where along its swing the blade is after 1, 2, 3, 4 ticks: as {@link #sweep}'s crescent goes (fast, then settling). */
    private static final double[] SWEPT = {0.34, 0.68, 0.84, 1};

    /**
     * The weapon itself through the swing from a0 to a1, a quarter bigger than in the hand and a keyframe a tick (the
     * arc reads as an arc), in step with the crescent; and copies - 1 trailing it a tick apart, each smaller and gone sooner.
     */
    private static List<Sprite> ghost(String weapon, V centre, Quaternionf plane, double a0, double a1, double scale, int copies) {
        List<Sprite> out = new ArrayList<>();
        if (weapon == null) return out;
        int dir = a1 > a0 ? 1 : -1;
        for (int g = 0; g < copies; g++) {
            double s = scale * (g == 0 ? 1.25 : 1.08 - 0.2 * (g - 1));
            Sprite sp = Sprite.model(weapon).rank(g == 0 ? 1 : 2).at(g).from(held(centre, plane, a0, dir, s * (g == 0 ? 0.8 : 1)));
            for (int i = 0; i < SWEPT.length; i++) sp.to(held(centre, plane, a0 + (a1 - a0) * SWEPT[i], dir, s * (g == 0 ? 1 : 1 - 0.14 * i)), 1);
            out.add(g == 0 ? sp.hold(1).gone(1) : sp.gone(1));
        }
        return out;
    }

    /**
     * A slash: a crescent through the swing (dir +1 right to left, -1 left to right), the weapon's ghost following
     * it; the finisher is wider, with a second cut crossing the first.
     */
    public static List<Sprite> slash(Palette p, String weapon, double reach, int step, int dir) {
        List<Sprite> out = new ArrayList<>();
        V c = v(0, 0, 0.1);
        Quaternionf plane = Turn.none();
        if (step == 0) {
            double d = 2 * reach * 0.6 / 0.96;
            Tint dim = Tint.cool(p);
            out.add(Sprite.fx("crescent_thin").tint(dim).rank(0).from(crescent(c, plane, dir * -60, dir, d * 0.7))
                    .to(crescent(c, plane, dir * 10, dir, d), 2).to(crescent(c, plane, dir * 30, dir, d * 1.03), 1));
            return out;
        }
        boolean fin = step == 3;
        double r = Math.clamp(reach * 0.72, 2.0, 2.6) * (fin ? 1.22 : 1);
        out.add(sweep(p, c, plane, dir * -72, dir * 76, r, 0));
        out.addAll(ghost(weapon, c, plane, dir * -72, dir * 76, 1.0, 3));
        if (fin) {
            Quaternionf cross = Turn.z(dir * -22);
            out.add(sweep(p, c, cross, dir * 70, dir * -70, r * 0.94, 0).at(2));
            out.add(flash(p, v(0, 0, r * 0.95), 1.6, 1).at(3).rank(1));
        }
        return out;
    }

    /**
     * A thrust: a lance of light shot straight out to the weapon's reach (a broad spearhead on a shaft of light, its
     * afterimage a beat behind), the air torn open ahead of it, the weapon lunging inside it, and where its point
     * stops a shock ring and lines flying off. The finisher is longer and wider: it goes through (see {@link #impact}).
     * 6 sprites (7 the finisher), and 2 for the weapon.
     */
    public static List<Sprite> thrust(Palette p, String weapon, double reach, int step, double side) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf q = Turn.forward();
        double len = reach * 0.95 - 0.4, z0 = 0.35;
        if (step == 0) {
            Pose n = Pose.of(side, 0, 0.4 + len * 0.35, q, 0.3, len * 0.7, 0.3);
            out.add(Sprite.fx("lance").tint(Tint.cool(p)).rank(0).from(n.scaled(1, 0.4, 1)).to(n, 1).to(n.scaled(0.2, 1.05, 0.2), 2));
            return out;
        }
        boolean fin = step == 3;
        if (fin) len += 1.1;
        double w = fin ? 2.1 : 1.5;
        Tint hot = Tint.hot(p), mid = Tint.of(p), cool = Tint.cool(p);
        Pose start = Pose.of(side, 0, z0 + 0.5, q, w * 0.55, 1.0, w * 0.55), full = Pose.of(side, 0, z0 + len / 2, q, w, len, w);
        out.add(Sprite.fx("spear").tint(hot).rank(0).from(start).to(full.scaled(1.18, 1, 1.18), 2)
                .recolor(mid).to(full, 1).hold(1).recolor(cool).to(full.scaled(0.1, 1.05, 0.1).moved(0, 0, 0.3), 3));
        // its afterimage: wider, in the body colour, a tick behind, hanging a moment longer
        out.add(Sprite.fx("lance").tint(mid).rank(2).at(1).from(start.scaled(1.2, 1, 1.2)).to(full.scaled(1.35, 0.94, 1.35).moved(0, 0, -0.2), 2)
                .recolor(cool).to(full.scaled(0.6, 1, 0.6), 2).to(full.scaled(0.05, 1.06, 0.05), 3));
        // a ball of light riding the head: bright from wherever it is seen
        V tip = v(side, 0, z0 + len);
        out.add(Sprite.fx("glow").tint(hot).camera().rank(1).from(Pose.of(side, 0, z0 + 0.6, Turn.none(), w * 0.45))
                .to(Pose.of(side, 0, z0 + len * 0.72, Turn.none(), w * 0.8), 2).recolor(mid).to(Pose.of(tip, Turn.none(), w * 0.5), 1).gone(2));
        // the air torn open ahead of the point
        Pose b0 = Pose.of(side, 0, z0 + 0.6, q, w * 0.6, 0.8, w * 0.6), b1 = Pose.of(side, 0, z0 + len - 0.55, q, w * 1.15, 1.5, w * 1.15);
        out.add(Sprite.fx("bow").tint(hot).rank(1).from(b0).to(b1, 2).recolor(mid).to(b1.moved(0, 0, 0.35).scaled(1.25, 0.85, 1.25), 2)
                .recolor(cool).to(b1.moved(0, 0, 0.7).scaled(1.55, 0.25, 1.55), 2));
        if (weapon != null) for (int g = 0; g < 2; g++) {
            double s = 1.35 - 0.2 * g;
            Quaternionf wq = Turn.x(90);
            Pose a = Pose.of(side, -0.05, 0.2 + GRIP * s, wq, s * 0.8), b = Pose.of(side, -0.05, Math.max(0.9, len - 1.3) + GRIP * s, wq, s);
            out.add(Sprite.model(weapon).rank(1 + g).at(g).from(a).to(b, 2).hold(1).to(a.scaled(0.4), 2));
        }
        out.add(ring("shock", p, tip, Turn.none(), 0.15, fin ? 1.15 : 0.8, 3).at(2).rank(1));
        out.add(lines(p, tip.add(v(0, 0, -0.1)), Turn.none(), 0.8, fin ? 3.2 : 2.3, 3).at(2));
        if (fin) out.add(ring("ring", p, v(side, 0, z0 + len * 0.45), Turn.none(), 0.2, 1.35, 4).at(1).rank(2));
        return out;
    }

    /**
     * An overhead smash, standing on the attacker's feet (origin on the floor, z ahead): the crescent coming over and
     * down, the weapon's ghost in it, and where it lands the floor answers: a shock ring, cracks, rubble thrown up,
     * dust. lean tilts the swing's plane (the combo's alternation). The floor's part starts at {@link #SMASH_LANDS}.
     */
    public static List<Sprite> smash(Palette p, String weapon, double reach, int step, double lean, long seed) {
        List<Sprite> out = new ArrayList<>();
        // the swing's plane: the local x-z plane stood up (its forward is up, its left is ahead), then leaned
        Quaternionf plane = Turn.of(Turn.z(lean), Turn.basis(new V(0, 0, 1), new V(1, 0, 0), new V(0, 1, 0)));
        V c = v(0, 1.3, 0.1);
        if (step == 0) {
            double d = 2 * 1.5 / 0.96;
            out.add(Sprite.fx("crescent_thin").tint(Tint.cool(p)).rank(0).from(crescent(c, plane, -40, 1, d * 0.7)).to(crescent(c, plane, 30, 1, d), 2)
                    .to(crescent(c, plane, 50, 1, d), 1));
            return out;
        }
        boolean fin = step == 3;
        double r = fin ? 2.3 : 2.0;
        out.add(sweep(p, c, plane, -30, 126, r, 0));
        out.addAll(ghost(weapon, c, plane, -30, 126, 1.0, 2));
        double z = 0.1 + r * 0.82, k = fin ? 1.5 : 1;
        V g = v(Math.sin(Math.toRadians(lean)) * -0.6, 0, z);
        List<Sprite> land = new ArrayList<>();
        land.add(flash(p, g.up(0.25), 1.5 * k, 1));
        land.add(ring("shock", p, g.up(0.07), Turn.floor(), 0.3, 1.5 * k, 4).rank(0));
        land.add(Sprite.fx("crack").tint(Tint.hot(p)).rank(1)
                .from(Pose.of(g.up(0.04), Turn.of(Turn.y(seed % 90), Turn.floor()), 0.8 * k)).to(Pose.of(g.up(0.04), Turn.of(Turn.y(seed % 90), Turn.floor()), 2.5 * k), 2)
                .recolor(Tint.of(p)).hold(4).recolor(Tint.cool(p)).hold(4).gone(3));
        land.addAll(Looks.rubble(new Tint(p.core(), Vfx.mix(p.body(), 0x70645A, 0.55), 0), g, fin ? 6 : 3, 1.3 * k, 0.26, seed));
        if (fin) {
            land.add(ring("ring", p, g.up(0.12), Turn.floor(), 0.4, 2.6, 6).at(1).rank(1));
            land.addAll(Looks.spikes(p, g.up(0.1), 5, 1.5, 0.3, seed + 3).stream().peek(s -> s.rank(2)).toList());
        }
        land.addAll(Looks.smoke(Tint.DUST, g.up(0.3), fin ? 3 : 1, 0.9 * k, 0.8, 1, seed + 5));
        out.addAll(Sprite.delayed(land, SMASH_LANDS));
        return out;
    }

    /** Ticks after a smash's swing when it reaches the floor. */
    public static final int SMASH_LANDS = 3;

    /**
     * A punch (hand +1 right, -1 left): a fat cone of torn air shot from the fist, and where the fist stops the blow
     * itself: a jagged star, a flare, a shock ring, speed lines round its way and beside it. The finisher is half as big
     * again (and cracks the floor: {@link #quake}). 7 sprites.
     */
    public static List<Sprite> fist(Palette p, double reach, int step, int hand) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf q = Turn.forward();
        double x = -0.28 * hand, len = reach * 0.85 - 0.3;
        if (step == 0) {
            Pose n = Pose.of(x, -0.05, 0.3 + len * 0.35, q, 0.3, len * 0.7, 0.3);
            out.add(Sprite.fx("lance").tint(Tint.cool(p)).rank(0).from(n.scaled(1, 0.4, 1)).to(n, 1).to(n.scaled(0.2, 1.05, 0.2), 2));
            return out;
        }
        boolean fin = step == 3;
        double k = fin ? 1.45 : 1;
        Tint hot = Tint.hot(p), mid = Tint.of(p), cool = Tint.cool(p);
        V end = v(x * 0.4, -0.05, 0.3 + len);
        Pose c0 = Pose.of(x, -0.05, 0.5, q, 0.9 * k, 0.8, 0.9 * k), c1 = Pose.of(x * 0.6, -0.05, 0.3 + len - 0.8 * k, q, 1.75 * k, 1.8 * k, 1.75 * k);
        out.add(Sprite.fx("bow").tint(hot).rank(0).from(c0).to(c1, 2).recolor(mid).to(c1.moved(0, 0, 0.3).scaled(1.15, 0.9, 1.15), 1)
                .recolor(cool).to(c1.moved(0, 0, 0.75).scaled(1.5, 0.25, 1.5), 2));
        out.add(Looks.burst(p, end, Turn.none(), 1.9 * k, 1).at(1));
        out.add(flash(p, end.add(v(0, 0, -0.12)), 1.6 * k, 1).at(1).rank(1));
        out.add(ring("shock", p, end.add(v(0, 0, -0.3)), Turn.none(), 0.15, 0.9 * k, 3).at(1).rank(1));
        out.add(lines(p, v(x * 0.7, -0.05, 0.3 + len * 0.6), Turn.none(), 1.1 * k, 2.8 * k, 3));
        for (int i = -1; i <= 1; i += 2) {
            Pose s0 = Pose.of(x + i * 0.5 * k, -0.05 + i * 0.28, 0.5, q, 0.26, 0.5, 0.26), s1 = Pose.of(x + i * 0.55 * k, -0.05 + i * 0.3, 0.3 + len * 0.55, q, 0.3 * k, len * 0.95, 0.3 * k);
            out.add(Sprite.fx("streak").tint(i < 0 ? hot : mid).rank(2).from(s0).to(s1, 1).hold(1).recolor(cool).to(s1.scaled(0.15, 0.7, 0.15).moved(0, 0, len * 0.4), 2));
        }
        return out;
    }

    /**
     * The floor answering a blow struck above it (a punch's finisher): play it on the floor (origin under the striker,
     * +z ahead), dist ahead: cracks running out and glowing a while, a shock ring over the floor, two stones thrown up.
     * It starts at {@link #QUAKE_LANDS}. 4 sprites.
     */
    public static List<Sprite> quake(Palette p, double dist, long seed) {
        V g = v(0, 0, dist);
        Quaternionf lie = Turn.of(Turn.y(seed % 90), Turn.floor());
        List<Sprite> land = new ArrayList<>();
        land.add(Sprite.fx("crack").tint(Tint.hot(p)).rank(1).from(Pose.of(g.up(0.04), lie, 0.9)).to(Pose.of(g.up(0.04), lie, 3.4), 2)
                .recolor(Tint.of(p)).hold(4).recolor(Tint.cool(p)).hold(4).gone(3));
        land.add(ring("shock", p, g.up(0.07), Turn.floor(), 0.3, 1.8, 4).rank(1));
        land.addAll(Looks.rubble(new Tint(p.core(), Vfx.mix(p.body(), 0x70645A, 0.55), 0), g, 2, 1.3, 0.3, seed));
        return Sprite.delayed(land, QUAKE_LANDS);
    }

    /** Ticks after a punch when the floor answers. */
    public static final int QUAKE_LANDS = 2;

    // ------------------------------------------------------------------------------------------
    // A landed hit (origin: the victim's middle, +z towards the attacker)
    // ------------------------------------------------------------------------------------------

    /** Which melee look a hit belongs to. */
    public enum Blow { SLASH, THRUST, SMASH, FIST, BOLT }

    /**
     * A hit landing: a flash and a ring thrown back at the attacker, lines flying off; and the blow's own mark (a
     * cut across the body at the swing's roll, a needle out of the back, rubble, rings of air). power: 0.55 a tap,
     * 1 a combo hit, 1.6 the finisher.
     */
    public static List<Sprite> impact(Palette p, Blow blow, double power, double roll, long seed) {
        List<Sprite> out = new ArrayList<>();
        V at = v(0, 0, 0.4);
        if (power < 0.7) {
            out.add(flash(p, at, 0.8, 0));
            return out;
        }
        boolean fin = power > 1.3;
        if (blow == Blow.THRUST || blow == Blow.FIST) {
            // one sprite of speed lines instead of loose streaks: the swing's own shapes carry the rest
            boolean punch = blow == Blow.FIST;
            out.add(flash(p, at, 1.9 * power, 1));
            out.add(ring("shock", p, at, Turn.none(), 0.15, (punch ? 1.0 : 0.85) * power, 3).rank(1));
            out.add(lines(p, at.add(v(0, 0, 0.06)), Turn.none(), 1.0 * power, 2.5 * power, 3));
            if (punch) {
                out.add(Looks.burst(p, at.add(v(0, 0, 0.1)), Turn.none(), 1.8 * power, 1));
                if (fin) out.add(ring("ring", p, at.add(v(0, 0, 0.25)), Turn.none(), 0.2, 1.8, 5).at(2).rank(2));
                return out;
            }
            out.add(ring("ring", p, v(0, 0, -0.2), Turn.none(), 0.2, 0.8 * power, 4).at(1).rank(1));
            if (fin) {
                // through and out of the back: the point, a burst behind the body, a ring thrown off it
                Quaternionf bq = Turn.backward();
                Pose out0 = Pose.of(0, 0, -0.5, bq, 0.9, 0.6, 0.9), out1 = Pose.of(0, 0, -1.55, bq, 1.5, 2.7, 1.5);
                out.add(Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(out0).to(out1, 2).recolor(Tint.of(p)).hold(1)
                        .recolor(Tint.cool(p)).to(out1.scaled(0.1, 1.15, 0.1).moved(0, 0, -0.4), 3));
                out.add(Looks.burst(p, v(0, 0, -0.75), Turn.none(), 2.6, 1).at(1).rank(1));
                out.add(ring("shock", p, v(0, 0, -1.2), Turn.none(), 0.2, 1.3, 4).at(2).rank(2));
            }
            return out;
        }
        out.add(flash(p, at, 1.7 * power, 1));
        out.add(ring("shock", p, at, Turn.none(), 0.15, 0.7 * power, 3).rank(1));
        Random rnd = new Random(seed);
        int n = fin ? 5 : 3;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + rnd.nextDouble() * 0.6) / n;
            V d = new V(Math.cos(a), Math.sin(a), 0.35 + 0.4 * rnd.nextDouble()).norm();
            double l = (0.7 + 0.5 * rnd.nextDouble()) * power;
            Quaternionf q = Turn.yTo(d);
            out.add(Sprite.fx("streak").tint(i == 0 ? Tint.hot(p) : Tint.of(p)).rank(2)
                    .from(Pose.of(at.add(d, 0.2), q, 0.16, 0.3, 0.16)).to(Pose.of(at.add(d, 0.3 + l * 0.6), q, 0.18, l, 0.18), 2)
                    .recolor(Tint.cool(p)).to(Pose.of(at.add(d, 0.5 + l * 1.3), q, 0.05, l * 0.5, 0.05), 3));
        }
        switch (blow) {
            case SLASH -> {
                // the cut itself, across the body at the swing's angle
                Pose cut = Pose.of(0, 0, 0.45, Turn.z(90 - Math.toDegrees(roll)), 0.5, 2.3 * power, 0.5);
                out.add(Sprite.fx("lance").tint(Tint.hot(p)).rank(0).from(cut.scaled(1.5, 0.3, 1.5)).to(cut, 1).hold(1).recolor(Tint.of(p))
                        .to(cut.scaled(0.12, 1.15, 0.12), 3));
            }
            case SMASH -> {
                out.addAll(Looks.rubble(new Tint(p.core(), Vfx.mix(p.body(), 0x70645A, 0.55), 0), v(0, -0.2, 0.2), fin ? 3 : 0, 1.0, 0.22, seed));
                out.add(ring("shock", p, at, Turn.none(), 0.2, 0.95 * power, 4).rank(1));
            }
            default -> { }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Bolts
    // ------------------------------------------------------------------------------------------

    /** A bolt's look. */
    public enum Bolt { ORB, FLAME, SHARD, ARROW, CARD, GUST, STAR, VOID, SPIRIT, MASK, DRAGON }

    /** A staff fired (origin: its tip, +z along the shot): a flare, a ring, lines flying off round the shot. 3 sprites. */
    public static List<Sprite> muzzle(Palette p) {
        return List.of(flash(p, v(0, 0, 0), 1.45, 0), ring("ring", p, v(0, 0, 0.3), Turn.none(), 0.08, 0.65, 3).rank(1),
                lines(p, v(0, 0, 0.2), Turn.none(), 0.7, 1.9, 2));
    }

    /** Swells and settles (a head breathing): every 6 ticks. */
    private static Sprite pulse(Sprite s, Pose base, double k, int life) {
        return Looks.pulse(s, base, k, 6, life);
    }

    /** Turns base about the flight axis (+z), whatever its own turn: a key every 3 ticks. */
    private static Sprite roll(Sprite s, Pose base, double degPerTick, int life) {
        return Looks.spinFrame(s, base, 'z', degPerTick, 3, life);
    }

    /** Turns a flat sprite facing along the flight about its own middle. */
    private static Sprite spin(Sprite s, Pose base, double degPerTick, int life) {
        return Looks.spin(s, base, 'z', degPerTick, 3, life);
    }

    /** How much bigger than drawn a bolt is shown: big enough to follow across an arena. */
    private static final double BOLT = 1.3;

    /**
     * A bolt in flight for up to life ticks (play it with follow on the bolt, +z along its flight; stop the run when
     * the bolt ends): its head by look (about 1.4 blocks, turning or breathing) and a tail in two layers behind it,
     * a long white one inside a shorter, wider one in the colour. 5 or 6 sprites.
     */
    public static List<Sprite> bolt(Palette p, Bolt look, int life) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf fwd = Turn.forward(), back = Turn.backward(), none = Turn.none();
        Tint t = Tint.of(p), hot = Tint.hot(p), cool = Tint.cool(p);
        double tl = switch (look) {
            case ARROW -> 3.4;
            case GUST, VOID, MASK -> 2.0;
            default -> 2.7;
        }, tw = look == Bolt.ARROW || look == Bolt.CARD ? 0.36 : look == Bolt.DRAGON || look == Bolt.FLAME ? 0.6 : 0.48;
        // the tail: streaks whose head is the bolt, drawn out behind it as it leaves; the outer one flutters
        Pose inner = Pose.of(0, 0, -tl / 2, fwd, tw, tl, tw), outer = Pose.of(0, 0, -tl * 0.33, fwd, tw * 1.7, tl * 0.66, tw * 1.7);
        out.add(Sprite.fx("tail").tint(hot).rank(1).from(Pose.of(0, 0, -0.15, fwd, tw, 0.3, tw)).to(inner, 3).hold(life));
        Sprite wide = Sprite.fx("tail").tint(t).rank(2).from(Pose.of(0, 0, -0.15, fwd, tw * 1.5, 0.3, tw * 1.5)).to(outer, 3);
        for (int i = 3; i < life; i += 8) wide.to(outer.scaled(0.75, 1.12, 0.75).moved(0, 0, -tl * 0.04), 4).to(outer, 4);
        out.add(wide);
        switch (look) {
            case FLAME -> {
                out.add(pulse(Sprite.fx("puff").tint(hot).camera().rank(0), Pose.of(0, 0, 0, none, 1.0), 1.22, life));
                out.add(pulse(Sprite.fx("puff").tint(t).camera().rank(1), Pose.of(0, 0, -0.55, Turn.z(70), 0.72), 1.3, life));
                Pose lick = Pose.of(0, 0, -0.95, back, 0.85, 1.7, 0.85);
                out.add(roll(Sprite.fx("flame").tint(t).rank(1).from(lick.scaled(0.4)).to(lick, 2), lick, 36, life));
            }
            case SHARD -> {
                out.add(roll(Sprite.fx("shard").tint(t).rank(0), Pose.of(0, 0, 0.05, fwd, 0.78, 1.75, 0.78), 42, life));
                out.add(pulse(Sprite.fx("flare").tint(hot).camera().rank(0), Pose.of(0, 0, 0.1, none, 1.15), 1.25, life));
                for (int i = -1; i <= 1; i += 2)
                    out.add(roll(Sprite.fx("shard").tint(hot).rank(1 + (i + 1) / 2), Pose.of(0.42 * i, 0.1 * i, -0.5, fwd, 0.3, 0.8, 0.3), 42, life));
            }
            case ARROW -> {
                out.add(roll(Sprite.fx("arrow").tint(hot).rank(0), Pose.of(0, 0, -0.15, fwd, 1.0, 2.4, 1.0), 24, life));
                out.add(Sprite.fx("bow").tint(t).rank(1).from(Pose.of(0, 0, 0.3, fwd, 0.5, 0.5, 0.5)).to(Pose.of(0, 0, 0.62, fwd, 1.25, 1.15, 1.25), 2).hold(life));
                out.add(pulse(Sprite.fx("flare").tint(hot).camera().rank(1), Pose.of(0, 0, 0.75, none, 0.95), 1.3, life));
            }
            case CARD -> {
                // a card on edge to the flight, leaning back, spinning about it; a second one trailing it
                Pose c = Pose.of(0, 0, 0, Turn.y(62), 0.8, 1.2, 1);
                out.add(Looks.spinFrame(Sprite.fx("card").tint(hot).rank(0), c, 'z', 48, 3, life));
                Pose c2 = Pose.of(0, 0, -0.75, Turn.of(Turn.z(90), Turn.y(62)), 0.62, 0.93, 1);
                out.add(Looks.spinFrame(Sprite.fx("card").tint(t).rank(1), c2, 'z', 48, 3, life));
                out.add(pulse(Sprite.fx("flare").tint(t).camera().rank(1), Pose.of(0, 0, 0, none, 1.35), 1.2, life));
            }
            case GUST -> {
                out.add(spin(Sprite.fx("swirl").tint(hot).rank(0), Pose.of(0, 0, 0, none, 1.3), 56, life));
                out.add(spin(Sprite.fx("swirl").tint(t).rank(1), Pose.of(0, 0, -0.6, none, 0.9), -50, life));
                out.add(Sprite.fx("bow").tint(t).rank(0).from(Pose.of(0, 0, 0.1, fwd, 0.6, 0.5, 0.6)).to(Pose.of(0, 0, 0.3, fwd, 1.45, 1.3, 1.45), 2).hold(life));
            }
            case STAR -> {
                out.add(pulse(Sprite.fx("flare").tint(t).camera().lift(-0.2).rank(1), Pose.of(0, 0, 0, none, 1.7), 1.2, life));
                out.add(spin(Sprite.fx("star").tint(hot).camera().rank(0), Pose.of(0, 0, 0, none, 1.05), 30, life));
                out.add(Looks.spin(Sprite.fx("orbit").tint(hot).rank(1), Pose.of(0, 0, -0.1, Turn.x(90), 1.7), 'y', 40, 3, life));
            }
            case VOID -> {
                Tint dark = new Tint(p.core(), Vfx.mix(p.edge(), 0, 0.5), p.body());
                out.add(pulse(Sprite.fx("shell").tint(dark).camera().rank(0), Pose.of(0, 0, 0, none, 0.95), 1.15, life));
                out.add(spin(Sprite.fx("swirl").tint(t).rank(0), Pose.of(0, 0, 0, Turn.x(25), 1.6), -56, life));
                out.add(spin(Sprite.fx("swirl").tint(hot).rank(1), Pose.of(0, 0, -0.5, Turn.x(-25), 1.05), 50, life));
            }
            case SPIRIT -> {
                out.add(pulse(Sprite.fx("glow").tint(t).camera().lift(-0.25).rank(0), Pose.of(0, 0, 0, none, 1.25), 1.2, life));
                Pose g = Pose.of(0, 0.05, 0, none, 0.85, 1.3, 1);
                Sprite w = Sprite.fx("wisp").tint(hot).facing(Sprite.Facing.UPRIGHT).rank(0).from(g.scaled(0.5)).to(g, 1);
                for (int k = 1; k < life; k += 6) w.to(g.moved(0, 0.12, 0).turned(Turn.z(9)), 3).to(g.moved(0, -0.08, 0).turned(Turn.z(-9)), 3);
                out.add(w);
                for (int i = 0; i < 2; i++) {
                    Pose m = Pose.of(0, 0, -0.7 - 0.5 * i, none, 0.5 - 0.12 * i);
                    Sprite s = Sprite.fx("glow").tint(i == 0 ? hot : t).camera().rank(1 + i).from(m);
                    for (int k = 0; k < life; k += 4) s.to(m.moved(((k / 4 + i) % 2 == 0 ? 0.24 : -0.24), ((k / 4) % 2 == 0 ? -0.12 : 0.14), 0), 4);
                    out.add(s);
                }
            }
            case MASK -> {
                // a dark halo behind the pale face: the face reads against it, its eyes and grin are holes onto it
                out.add(pulse(Sprite.fx("glow").tint(new Tint(p.body(), p.edge(), Vfx.mix(p.edge(), 0, 0.5))).camera().lift(-0.25).rank(0), Pose.of(0, 0, 0, none, 1.6), 1.15, life));
                Pose m = Pose.of(0, 0, 0, none, 1.25);
                Sprite s = Sprite.fx("mask").tint(new Tint(0xFFFFFF, Vfx.mix(p.core(), 0xFFFFFF, 0.35), p.edge())).camera().rank(0).from(m.scaled(0.4)).to(m, 2);
                for (int k = 2; k < life; k += 6) s.to(m.turned(Turn.z(16)), 3).to(m.turned(Turn.z(-16)), 3);
                out.add(s);
                out.add(spin(Sprite.fx("swirl").tint(cool).rank(1), Pose.of(0, 0, -0.45, none, 1.5), 44, life));
            }
            case DRAGON -> {
                out.add(pulse(Sprite.fx("puff").tint(hot).camera().rank(0), Pose.of(0, 0, 0.05, none, 0.95), 1.2, life));
                Pose lick = Pose.of(0, 0, -0.9, back, 0.8, 1.6, 0.8);
                out.add(roll(Sprite.fx("flame").tint(t).rank(1).from(lick.scaled(0.4)).to(lick, 2), lick, -36, life));
                for (int i = -1; i <= 1; i += 2)
                    out.add(Sprite.fx("shard").tint(hot).rank(1).from(Pose.of(0.26 * i, 0, 0.3, Turn.of(Turn.y(i * 20), Turn.x(90), Turn.y(45)), 0.34, 1.0, 0.34)).hold(life));
            }
            default -> {
                out.add(pulse(Sprite.fx("glow").tint(hot).camera().rank(0), Pose.of(0, 0, 0, none, 0.85), 1.25, life));
                out.add(spin(Sprite.fx("ring").tint(t).rank(1), Pose.of(0, 0, 0, none, 1.15), 40, life));
                out.add(Looks.spin(Sprite.fx("orbit").tint(hot).rank(1), Pose.of(0, 0, 0, Turn.x(90), 1.6), 'y', 44, 3, life));
            }
        }
        for (Sprite s : out) s.grown(BOLT);
        return out;
    }

    /**
     * A bolt ending (origin: where, +z back the way it came): a flash, a jagged star and a ring thrown back, lines
     * flying off, and its look's own last word (tongues of fire, splinters, cards, a star turning, a hole closing).
     * hit: it ended in a body (a little bigger). 6 or 7 sprites.
     */
    public static List<Sprite> burst(Palette p, Bolt look, boolean hit, long seed) {
        List<Sprite> out = new ArrayList<>();
        double k = hit ? 1.25 : 1;
        V at = v(0, 0, 0.15);
        Random rnd = new Random(seed);
        Quaternionf none = Turn.none();
        out.add(flash(p, at, 1.6 * k, 1));
        out.add(Looks.burst(p, at.add(v(0, 0, 0.05)), none, 2.0 * k, 1).rank(0));
        out.add(ring(look == Bolt.GUST || look == Bolt.VOID ? "shock" : "ring", p, at, none, 0.12, 0.95 * k, 3).rank(1));
        out.add(lines(p, at.add(v(0, 0, 0.1)), none, 1.1 * k, 2.9 * k, 3));
        Tint t = Tint.of(p), hot = Tint.hot(p), cool = Tint.cool(p);
        switch (look) {
            case FLAME, DRAGON -> {
                for (int i = 0; i < 2; i++) {
                    V d = new V((i == 0 ? -0.5 : 0.5) + rnd.nextDouble() * 0.3 - 0.15, 0.9, rnd.nextDouble() * 0.6).norm();
                    Quaternionf q = Turn.along(d);
                    out.add(Sprite.fx("flame").tint(i == 0 ? hot : t).rank(1).at(i).from(Pose.of(at, q, 0.4, 0.4, 0.4)).to(Pose.of(at.add(d, 0.6 * k), q, 0.9, 1.5 * k, 0.9), 2)
                            .recolor(cool).to(Pose.of(at.add(d, 1.2 * k), q, 0.3, 1.0, 0.3), 3));
                }
                Pose ball = Pose.of(at, none, 1.7 * k);
                out.add(Sprite.fx("puff").tint(hot).camera().rank(1).from(ball.scaled(0.3)).recolor(t).to(ball, 2)
                        .recolor(look == Bolt.DRAGON ? Tint.SMOKE : cool).to(ball.moved(0, 0.35, 0).scaled(1.1).turned(Turn.z(40)), 3).gone(3));
            }
            case SHARD, ARROW, CARD -> {
                for (int i = 0; i < 3; i++) {
                    V d = new V(Math.cos(i * 2.1 + rnd.nextDouble()), Math.sin(i * 2.1 + rnd.nextDouble()), 0.5).norm();
                    Sprite s = look == Bolt.CARD ? Sprite.fx("card").tint(i == 0 ? hot : t) : Sprite.fx("shard").tint(i % 2 == 0 ? hot : t);
                    out.add(Looks.toss(s.rank(2), at, d.mul(0.19 * k).up(0.1), 0.05, 8, look == Bolt.CARD ? 0.55 : 0.6, rnd));
                }
            }
            case GUST -> {
                out.add(Sprite.fx("swirl").tint(t).rank(1).from(Pose.of(at, none, 0.6)).to(Pose.of(at, Turn.z(120), 2.2 * k), 3)
                        .recolor(cool).to(Pose.of(at, Turn.z(220), 2.8 * k), 3));
                out.add(Sprite.fx("swirl").tint(hot).rank(2).at(1).from(Pose.of(at.add(v(0, 0, 0.3)), none, 0.4)).to(Pose.of(at.add(v(0, 0, 0.5)), Turn.z(-120), 1.4 * k), 3)
                        .recolor(cool).to(Pose.of(at.add(v(0, 0, 0.7)), Turn.z(-200), 1.8 * k), 2));
            }
            case STAR -> {
                out.add(Sprite.fx("star").tint(hot).camera().rank(1).from(Pose.of(at, none, 0.5)).to(Pose.of(at, Turn.z(70), 1.7 * k), 2)
                        .recolor(t).to(Pose.of(at, Turn.z(150), 1.2), 2).gone(2));
                Pose o = Pose.of(at, Turn.x(90), 1.0);
                out.add(Sprite.fx("orbit").tint(hot).rank(2).from(o).to(o.scaled(2.6 * k).turned(Turn.y(120)), 3).recolor(t).to(o.scaled(3.6 * k).turned(Turn.y(220)), 3).gone(2));
            }
            case VOID -> {
                Tint dark = new Tint(p.core(), Vfx.mix(p.edge(), 0, 0.5), p.body());
                out.add(Sprite.fx("shell").tint(dark).camera().rank(1).from(Pose.of(at, none, 0.5)).to(Pose.of(at, none, 1.9 * k), 2).hold(1).gone(3));
                out.add(Sprite.fx("swirl").tint(t).rank(2).from(Pose.of(at, none, 2.8 * k)).to(Pose.of(at, Turn.z(-140), 1.6 * k), 3).to(Pose.of(at, Turn.z(-280), 0.2), 3));
            }
            case SPIRIT -> {
                for (int i = 0; i < 2; i++) {
                    V d = new V(i == 0 ? -0.6 : 0.6, 0.4, 0.2);
                    Pose g = Pose.of(at, none, 0.6, 0.9, 1);
                    out.add(Sprite.fx("wisp").tint(i == 0 ? hot : t).facing(Sprite.Facing.UPRIGHT).rank(2).from(g.scaled(0.5)).to(g.at(at.add(d)), 3)
                            .recolor(cool).to(g.at(at.add(d).up(0.9)).scaled(0.8), 5).gone(2));
                }
            }
            case MASK -> {
                Tint face = new Tint(0xFFFFFF, Vfx.mix(p.core(), 0xFFFFFF, 0.35), p.edge());
                out.add(Sprite.fx("mask").tint(face).camera().rank(1).from(Pose.of(at, none, 0.9)).to(Pose.of(at.up(0.25), Turn.z(-14), 2.0 * k), 2)
                        .to(Pose.of(at.up(0.35), Turn.z(12), 1.8 * k), 2).recolor(Tint.of(p)).to(Pose.of(at.up(0.6), Turn.z(-8), 0.3), 3));
                out.addAll(Looks.smoke(Tint.of(Vfx.mix(p.body(), 0x808080, 0.5)), at, 1, 0.4, 0.8, 1, seed));
            }
            default -> {
                Pose o = Pose.of(at, Turn.x(90), 1.0);
                out.add(Sprite.fx("orbit").tint(hot).rank(1).from(o).to(o.scaled(2.4 * k).turned(Turn.y(130)), 3).recolor(t).to(o.scaled(3.2 * k).turned(Turn.y(230)), 3).gone(2));
                out.addAll(Looks.spikes(p, at, 2, 0.9 * k, 0.2, seed));
            }
        }
        return out;
    }
}
