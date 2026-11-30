package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static dev.stsv.core.minigame.ability.kit.stage.Looks.flash;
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

    /** How far from the shoulder the hand holds the weapon, and how far a weapon model's middle is above its grip (blocks). */
    private static final double HAND = 0.55, GRIP = 0.36;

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

    /** The weapon's pose at blade angle a in a swing plane: its grip at the hand, its edge leading. */
    private static Pose held(V centre, Quaternionf plane, double a, int dir, double scale) {
        double rad = Math.toRadians(a);
        V d = new V(Math.sin(rad), 0, Math.cos(rad)), up = new V(0, dir, 0);
        Quaternionf q = new Quaternionf(plane).mul(Turn.basis(d.cross(up), d, up));
        V at = centre.add(Turn.apply(plane, d), HAND + GRIP * scale);
        return Pose.of(at, q, scale);
    }

    /** The weapon itself sweeping from a0 to a1 as a ghost, and one fainter copy a tick behind it. */
    private static List<Sprite> ghost(String weapon, V centre, Quaternionf plane, double a0, double a1, double scale) {
        List<Sprite> out = new ArrayList<>();
        if (weapon == null) return out;
        int dir = a1 > a0 ? 1 : -1;
        for (int g = 0; g < 2; g++) {
            double s = scale * (1 - 0.14 * g);
            Sprite sp = Sprite.model(weapon).rank(1 + g).at(g).from(held(centre, plane, a0, dir, s * 0.9));
            for (int i = 1; i <= 3; i++) sp.to(held(centre, plane, a0 + (a1 - a0) * i / 3.0, dir, s), i == 1 ? 1 : i == 2 ? 1 : 2);
            out.add(sp.to(held(centre, plane, a1 + dir * 8, dir, s * 0.35), 2 - g));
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
        out.addAll(ghost(weapon, c, plane, dir * -72, dir * 76, 1.0));
        if (fin) {
            Quaternionf cross = Turn.z(dir * -34);
            out.add(sweep(p, c, cross, dir * 70, dir * -70, r * 0.94, 0).at(2));
            out.add(flash(p, v(0, 0, r * 0.95), 1.6, 1).at(3).rank(1));
        }
        return out;
    }

    /** A thrust: a needle of light straight out to the weapon's reach, the weapon lunging inside it, a ring off its point. */
    public static List<Sprite> thrust(Palette p, String weapon, double reach, int step, double side) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf q = Turn.x(90);
        double len = reach * 0.95 - 0.4;
        if (step == 0) {
            Pose n = Pose.of(side, 0, 0.4 + len * 0.35, q, 0.22, len * 0.7, 0.22);
            out.add(Sprite.fx("lance").tint(Tint.cool(p)).rank(0).from(n.scaled(1, 0.4, 1)).to(n, 1).to(n.scaled(0.2, 1.05, 0.2), 2));
            return out;
        }
        boolean fin = step == 3;
        if (fin) len += 0.6;
        double w = fin ? 0.9 : 0.6;
        Pose full = Pose.of(side, 0, 0.4 + len / 2, q, w, len, w);
        out.add(Sprite.fx("lance").tint(Tint.hot(p)).rank(0).from(Pose.of(side, 0, 0.55, q, w * 0.5, 0.5, w * 0.5)).to(full.scaled(1.2, 1, 1.2), 2)
                .recolor(Tint.of(p)).to(full, 1).recolor(Tint.cool(p)).to(full.scaled(0.1, 1.06, 0.1).moved(0, 0, 0.25), 3));
        if (weapon != null) for (int g = 0; g < 2; g++) {
            double s = 1 - 0.14 * g;
            Pose a = Pose.of(side, -0.05, 0.2 + GRIP * s, q, s * 0.9), b = Pose.of(side, -0.05, Math.max(0.9, len - 1.1) + GRIP * s, q, s);
            out.add(Sprite.model(weapon).rank(1 + g).at(g).from(a).to(b, 2).hold(1).to(a.scaled(0.4), 2));
        }
        V tip = v(side, 0, 0.4 + len);
        out.add(ring("ring", p, tip, Turn.none(), 0.1, fin ? 0.85 : 0.5, 3).at(2).rank(1));
        if (fin) {
            out.add(ring("shock", p, tip.add(v(0, 0, -0.9)), Turn.none(), 0.15, 1.15, 4).at(3).rank(1));
            for (int i = 0; i < 4; i++) {
                double a = Math.PI / 2 * i + 0.6;
                V d = new V(Math.cos(a) * 0.45, Math.sin(a) * 0.45, 1).norm();
                Pose s0 = Pose.of(tip.add(d, 0.2), Turn.yTo(d), 0.2, 0.3, 0.2), s1 = Pose.of(tip.add(d, 0.8), Turn.yTo(d), 0.2, 1.3, 0.2);
                out.add(Sprite.fx("spike").tint(Tint.hot(p)).rank(2).at(2).from(s0).to(s1, 2).recolor(Tint.cool(p)).to(s1.scaled(0.2, 0.7, 0.2).moved(d.x() * 0.5, d.y() * 0.5, d.z() * 0.5), 2));
            }
        }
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
        out.addAll(ghost(weapon, c, plane, -30, 126, 1.0));
        double z = 0.1 + r * 0.82, k = fin ? 1.5 : 1;
        V g = v(Math.sin(Math.toRadians(lean)) * -0.6, 0, z);
        List<Sprite> land = new ArrayList<>();
        land.add(flash(p, g.up(0.25), 1.5 * k, 1));
        land.add(ring("shock", p, g.up(0.07), Turn.floor(), 0.3, 1.5 * k, 4).rank(0));
        land.add(Sprite.fx("crack").tint(new Tint(p.core(), p.body(), Vfx.mix(p.edge(), 0, 0.4))).rank(1)
                .from(Pose.of(g.up(0.04), Turn.of(Turn.y(seed % 90), Turn.floor()), 0.8 * k)).to(Pose.of(g.up(0.04), Turn.of(Turn.y(seed % 90), Turn.floor()), 2.5 * k), 2)
                .recolor(Tint.cool(p)).hold(8).recolor(Tint.flat(Vfx.mix(p.edge(), 0, 0.5))).hold(5).gone(3));
        land.addAll(Looks.rubble(new Tint(p.body(), Vfx.mix(p.edge(), 0x3A342E, 0.6), 0), g, fin ? 6 : 4, 1.3 * k, 0.26, seed));
        if (fin) {
            land.add(ring("ring", p, g.up(0.12), Turn.floor(), 0.4, 2.6, 6).at(1).rank(1));
            land.addAll(Looks.spikes(p, g.up(0.1), 5, 1.5, 0.3, seed + 3).stream().peek(s -> s.rank(2)).toList());
        }
        land.addAll(Looks.smoke(Tint.DUST, g.up(0.3), fin ? 3 : 2, 0.9 * k, 0.8, 1, seed + 5));
        out.addAll(Sprite.delayed(land, SMASH_LANDS));
        return out;
    }

    /** Ticks after a smash's swing when it reaches the floor. */
    public static final int SMASH_LANDS = 3;

    /** A punch: a short fat streak from the fist (hand +1 right, -1 left), rings of air off its end. */
    public static List<Sprite> fist(Palette p, double reach, int step, int hand) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf q = Turn.x(90);
        double x = -0.28 * hand, len = reach * 0.85 - 0.3;
        if (step == 0) {
            Pose n = Pose.of(x, -0.05, 0.3 + len * 0.35, q, 0.3, len * 0.7, 0.3);
            out.add(Sprite.fx("lance").tint(Tint.cool(p)).rank(0).from(n.scaled(1, 0.4, 1)).to(n, 1).to(n.scaled(0.2, 1.05, 0.2), 2));
            return out;
        }
        boolean fin = step == 3;
        double w = fin ? 1.3 : 0.95;
        Pose full = Pose.of(x, -0.05, 0.3 + len / 2, q, w, len, w);
        out.add(Sprite.fx("lance").tint(Tint.hot(p)).rank(0).from(Pose.of(x, -0.05, 0.45, q, w * 0.6, 0.4, w * 0.6)).to(full, 1)
                .recolor(Tint.of(p)).hold(1).recolor(Tint.cool(p)).to(full.scaled(0.12, 1.05, 0.12).moved(0, 0, 0.2), 2));
        V end = v(x * 0.4, -0.05, 0.3 + len);
        int rings = fin ? 3 : 2;
        for (int i = 0; i < rings; i++)
            out.add(ring(i == 0 && fin ? "shock" : "ring", p, end.add(v(0, 0, -0.5 + 0.38 * i)), Turn.none(), 0.12, (fin ? 0.6 : 0.42) + 0.26 * i, 3).at(1 + i).rank(i == 0 ? 0 : 1));
        out.add(flash(p, end, fin ? 1.5 : 1.0, 1).at(1).rank(1));
        return out;
    }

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
        out.add(flash(p, at, 1.25 * power, 1));
        out.add(ring("ring", p, at, Turn.none(), 0.15, 0.62 * power, 3).rank(1));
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
            case THRUST -> {
                if (fin) {
                    Pose out0 = Pose.of(0, 0, -0.5, Turn.x(-90), 0.5, 0.4, 0.5), out1 = Pose.of(0, 0, -1.3, Turn.x(-90), 0.45, 1.9, 0.45);
                    out.add(Sprite.fx("lance").tint(Tint.hot(p)).rank(1).from(out0).to(out1, 2).recolor(Tint.cool(p)).to(out1.scaled(0.1, 1.2, 0.1), 3));
                }
                out.add(ring("ring", p, v(0, 0, -0.2), Turn.none(), 0.2, 0.75 * power, 4).at(1).rank(1));
            }
            case SMASH -> {
                out.addAll(Looks.rubble(new Tint(p.body(), Vfx.mix(p.edge(), 0x3A342E, 0.6), 0), v(0, -0.2, 0.2), fin ? 4 : 2, 1.0, 0.22, seed));
                out.add(ring("shock", p, at, Turn.none(), 0.2, 0.95 * power, 4).rank(1));
            }
            case FIST -> {
                out.add(ring("shock", p, at.add(v(0, 0, 0.1)), Turn.none(), 0.15, 0.8 * power, 3).at(1).rank(1));
                if (fin) out.add(ring("ring", p, at.add(v(0, 0, 0.25)), Turn.none(), 0.2, 1.5, 5).at(2).rank(2));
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

    /** The flare at the staff's tip as a bolt leaves (origin: the tip, +z along the shot). */
    public static List<Sprite> muzzle(Palette p) {
        return List.of(flash(p, v(0, 0, 0), 0.95, 0), ring("ring", p, v(0, 0, 0.25), Turn.none(), 0.08, 0.42, 3).rank(1));
    }

    private static Sprite spin(Sprite s, Pose base, Quaternionf axisTurn, double degPerTick, int life, int step) {
        s.from(base);
        double a = 0;
        for (int t = 0; t < life; t += step) {
            a += degPerTick * step;
            s.to(base.turn(new Quaternionf(axisTurn).rotateZ((float) Math.toRadians(a))), step);
        }
        return s;
    }

    /** Turns base about the flight axis (+z): the pose's own turn applied first. */
    private static Sprite roll(Sprite s, Pose base, double degPerTick, int life) {
        s.from(base);
        double a = 0;
        for (int t = 0; t < life; t += 3) {
            a += degPerTick * 3;
            s.to(base.turn(Turn.of(Turn.z(a), base.turn())), 3);
        }
        return s;
    }

    /**
     * A bolt in flight for up to life ticks (play it with follow on the bolt, +z along its flight; stop the run when
     * the bolt ends): its head by look, a tail streaming behind it. 3 to 5 sprites.
     */
    public static List<Sprite> bolt(Palette p, Bolt look, int life) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf fwd = Turn.x(90), back = Turn.x(-90);
        Tint t = Tint.of(p), hot = Tint.hot(p);
        // the tail: a streak whose head is the bolt, drawn out behind it as it leaves
        double tl = switch (look) {
            case ARROW -> 3.0;
            case GUST, VOID -> 1.6;
            default -> 2.3;
        }, tw = look == Bolt.ARROW ? 0.16 : look == Bolt.DRAGON || look == Bolt.FLAME ? 0.42 : 0.3;
        Pose tail = Pose.of(0, 0, -tl / 2, fwd, tw, tl, tw);
        out.add(Sprite.fx("streak").tint(t).rank(1).from(Pose.of(0, 0, -0.15, fwd, tw, 0.3, tw)).to(tail, 3).hold(life));
        switch (look) {
            case FLAME -> {
                out.add(pulse(Sprite.fx("glow").tint(hot).camera().rank(0), Pose.of(0, 0, 0, Turn.none(), 0.62), 1.25, life));
                Pose f = Pose.of(0, 0, -0.45, back, 0.75, 1.5, 0.75);
                out.add(roll(Sprite.fx("flame").tint(t).rank(0), f, 50, life));
            }
            case SHARD -> {
                out.add(roll(Sprite.fx("shard").tint(t).rank(0), Pose.of(0, 0, 0.05, fwd, 0.5, 1.15, 0.5), 40, life));
                out.add(pulse(Sprite.fx("glow").tint(hot).camera().rank(1), Pose.of(0, 0, -0.1, Turn.none(), 0.4), 1.2, life));
            }
            case ARROW -> {
                out.add(Sprite.fx("lance").tint(hot).rank(0).from(Pose.of(0, 0, -0.2, fwd, 0.3, 1.5, 0.3)).hold(life));
                out.add(pulse(Sprite.fx("flare").tint(t).camera().rank(1), Pose.of(0, 0, 0.5, Turn.none(), 0.55), 1.2, life));
            }
            case CARD -> {
                Pose c = Pose.of(0, 0, 0, Turn.none(), 0.36, 0.52, 0.04);
                Sprite s = Sprite.fx("cube").tint(Tint.flat(p.core())).rank(0).from(c);
                double a = 0;
                for (int i = 0; i < life; i += 2) {
                    a += 100;
                    s.to(c.turn(Turn.of(Turn.x(70), Turn.z(a))), 2);
                }
                out.add(s);
                out.add(pulse(Sprite.fx("flare").tint(t).camera().rank(1), Pose.of(0, 0, 0, Turn.none(), 0.8), 1.2, life));
            }
            case GUST -> {
                out.add(spin(Sprite.fx("swirl").tint(hot).rank(0), Pose.of(0, 0, 0, Turn.none(), 0.95), Turn.none(), 60, life, 3));
                out.add(spin(Sprite.fx("swirl").tint(t).rank(1), Pose.of(0, 0, -0.5, Turn.none(), 0.65), Turn.none(), -55, life, 3));
            }
            case STAR -> {
                out.add(spin(Sprite.fx("star").tint(hot).camera().rank(0), Pose.of(0, 0, 0, Turn.none(), 0.72), Turn.none(), 30, life, 3));
                out.add(pulse(Sprite.fx("flare").tint(t).camera().rank(1), Pose.of(0, 0, 0, Turn.none(), 1.15), 1.2, life));
            }
            case VOID -> {
                Tint dark = new Tint(p.core(), Vfx.mix(p.edge(), 0, 0.5), p.body());
                out.add(pulse(Sprite.fx("shell").tint(dark).camera().rank(0), Pose.of(0, 0, 0, Turn.none(), 0.72), 1.15, life));
                out.add(spin(Sprite.fx("swirl").tint(t).rank(1), Pose.of(0, 0, 0, Turn.none(), 1.1), Turn.none(), -70, life, 3));
            }
            case SPIRIT -> {
                out.add(pulse(Sprite.fx("glow").tint(hot).camera().rank(0), Pose.of(0, 0, 0, Turn.none(), 0.6), 1.3, life));
                for (int i = 0; i < 2; i++) {
                    Pose g = Pose.of(0, 0, -0.55 - 0.45 * i, Turn.none(), 0.4 - 0.1 * i);
                    Sprite s = Sprite.fx("glow").tint(t).camera().rank(1 + i).from(g);
                    for (int k = 0; k < life; k += 3) s.to(g.moved(((k / 3 + i) % 2 == 0 ? 0.2 : -0.2), ((k / 3) % 2 == 0 ? -0.1 : 0.12), 0), 3);
                    out.add(s);
                }
            }
            case MASK -> {
                out.add(Sprite.model("ability_fx_mask").rank(0).from(Pose.of(0, 0, 0, Turn.none(), 0.4)).to(Pose.of(0, 0, 0, Turn.none(), 0.95), 2).hold(life));
                out.add(pulse(Sprite.fx("glow").tint(t).camera().rank(1), Pose.of(0, 0, -0.2, Turn.none(), 0.85), 1.15, life));
            }
            case DRAGON -> {
                out.add(pulse(Sprite.fx("glow").tint(hot).camera().rank(0), Pose.of(0, 0, 0.1, Turn.none(), 0.6), 1.2, life));
                out.add(roll(Sprite.fx("flame").tint(t).rank(0), Pose.of(0, 0, -0.55, back, 0.95, 1.8, 0.95), 45, life));
                for (int i = -1; i <= 1; i += 2)
                    out.add(Sprite.fx("shard").tint(hot).rank(1).from(Pose.of(0.16 * i, 0, 0.12, Turn.of(Turn.y(i * 16), Turn.x(90)), 0.2, 0.6, 0.2)).hold(life));
            }
            default -> {
                out.add(pulse(Sprite.fx("glow").tint(hot).camera().rank(0), Pose.of(0, 0, 0, Turn.none(), 0.58), 1.25, life));
                out.add(spin(Sprite.fx("ring").tint(t).rank(1), Pose.of(0, 0, 0, Turn.none(), 0.8), Turn.none(), 40, life, 3));
            }
        }
        return out;
    }

    private static Sprite pulse(Sprite s, Pose base, double k, int life) {
        s.from(base.scaled(0.5)).to(base, 1);
        for (int t = 1; t < life; t += 4) s.to(base.scaled(k), 2).to(base, 2);
        return s;
    }

    /**
     * A bolt ending (origin: where, +z back the way it came): a flash, a ring, lines off it, and its look's own last
     * word (tongues of fire, splinters, a star turning, a hole closing). hit: it ended in a body (a little bigger).
     */
    public static List<Sprite> burst(Palette p, Bolt look, boolean hit, long seed) {
        List<Sprite> out = new ArrayList<>();
        double k = hit ? 1.25 : 1;
        V at = v(0, 0, 0.15);
        Random rnd = new Random(seed);
        out.add(flash(p, at, 1.15 * k, 1));
        out.add(ring(look == Bolt.GUST || look == Bolt.VOID ? "shock" : "ring", p, at, Turn.none(), 0.12, 0.7 * k, 3).rank(1));
        Tint t = Tint.of(p), hot = Tint.hot(p), cool = Tint.cool(p);
        switch (look) {
            case FLAME, DRAGON -> {
                for (int i = 0; i < 3; i++) {
                    V d = new V(rnd.nextDouble() - 0.5, 0.9, rnd.nextDouble() * 0.6).norm();
                    Quaternionf q = Turn.yTo(d);
                    out.add(Sprite.fx("flame").tint(i == 0 ? hot : t).rank(1 + i / 2).at(i).from(Pose.of(at, q, 0.3, 0.3, 0.3)).to(Pose.of(at.add(d, 0.45 * k), q, 0.6, 1.0 * k, 0.6), 2)
                            .recolor(cool).to(Pose.of(at.add(d, 0.95 * k), q, 0.2, 0.7, 0.2), 3));
                }
                if (look == Bolt.DRAGON) out.addAll(Looks.smoke(Tint.SMOKE, at, 2, 0.4, 0.6, 2, seed));
            }
            case SHARD, ARROW, CARD -> {
                for (int i = 0; i < 4; i++) {
                    V d = new V(Math.cos(i * 1.6 + rnd.nextDouble()), Math.sin(i * 1.6 + rnd.nextDouble()), 0.5).norm();
                    Sprite s = look == Bolt.CARD ? Sprite.fx("cube").tint(Tint.flat(p.core())) : Sprite.fx("shard").tint(i % 2 == 0 ? hot : t);
                    double size = look == Bolt.CARD ? 0.2 : 0.42;
                    Sprite tossed = Looks.toss(s.rank(2), at, d.mul(0.16 * k).up(0.08), 0.045, 7, size, rnd);
                    out.add(tossed);
                }
            }
            case GUST -> out.add(Sprite.fx("swirl").tint(t).rank(1).from(Pose.of(at, Turn.none(), 0.5)).to(Pose.of(at, Turn.z(120), 1.7 * k), 3)
                    .recolor(cool).to(Pose.of(at, Turn.z(220), 2.1 * k), 3));
            case STAR -> {
                out.add(Sprite.fx("star").tint(hot).camera().rank(1).from(Pose.of(at, Turn.none(), 0.4)).to(Pose.of(at, Turn.z(70), 1.3 * k), 2)
                        .recolor(t).to(Pose.of(at, Turn.z(150), 0.9), 2).gone(2));
                out.addAll(Looks.spikes(p, at, 4, 0.9 * k, 0.16, seed));
            }
            case VOID -> {
                Tint dark = new Tint(p.core(), Vfx.mix(p.edge(), 0, 0.5), p.body());
                out.add(Sprite.fx("shell").tint(dark).camera().rank(1).from(Pose.of(at, Turn.none(), 0.5)).to(Pose.of(at, Turn.none(), 1.5 * k), 2).hold(1).gone(3));
            }
            case SPIRIT -> {
                for (int i = 0; i < 3; i++) {
                    V d = new V(Math.cos(i * 2.1), 0.5, Math.sin(i * 2.1)).mul(0.5);
                    out.add(Sprite.fx("glow").tint(i == 0 ? hot : t).camera().rank(2).from(Pose.of(at, Turn.none(), 0.4)).to(Pose.of(at.add(d), Turn.none(), 0.32), 3)
                            .to(Pose.of(at.add(d).up(0.6), Turn.none(), 0.2), 5).gone(2));
                }
            }
            case MASK -> {
                out.add(Sprite.model("ability_fx_mask").rank(1).from(Pose.of(at, Turn.y(180), 0.9)).to(Pose.of(at.up(0.2), Turn.y(180), 1.5 * k), 2).hold(1).gone(3));
                out.addAll(Looks.smoke(Tint.of(Vfx.mix(p.body(), 0x808080, 0.5)), at, 2, 0.4, 0.6, 1, seed));
            }
            default -> out.addAll(Looks.spikes(p, at, 4, 0.8 * k, 0.16, seed));
        }
        return out;
    }
}
