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
 * 거울술사's skills as stage sprites (pure). The wall's panes are the ability's own block displays; these are the light
 * on it (it flashes up out of the floor, a sheen sweeps across the glass), its breaking, the shard thrown back, and
 * 되갚음: the mirror bursting outwards in a crown of big shards (the pack's ability_fx_mirror_shard), six of which stay
 * wheeling round the holder.
 */
final class MirrorLooks {

    private MirrorLooks() {}

    static final String SHARD = "ability_fx_mirror_shard";

    /** A hit thrown back (origin: the mirror; to: the striker's middle from it): a beam of glass-light, the blow landing there. */
    static List<Sprite> retort(Palette p, V to, boolean ult) {
        List<Sprite> out = new ArrayList<>(StageKitC.hit(p, to, ult ? 1.5 : 1.0));
        out.add(StageKitC.thread(p, v(0, 0, 0), to, ult ? 0.8 : 0.5, 2));
        out.add(Looks.flash(p, v(0, 0, 0), ult ? 2.2 : 1.5, 1));
        if (ult) out.add(Looks.ring("ring", p, to.mul(0.12), Turn.zTo(to), 0.2, 1.0, 4).rank(1));
        return out;
    }

    /**
     * The wall stands (rides on its foot's middle, +z the way it faces, turning with its holder) for ticks: light races
     * up it from the floor, its edges glint, and every dozen ticks a slanted sheen sweeps across the glass.
     */
    static List<Sprite> wall(Palette p, double half, double high, int ticks) {
        List<Sprite> out = new ArrayList<>();
        double z = -0.14;     // just in front of the glass, on the holder's side... and one behind it for the other
        for (int side = -1; side <= 1; side += 2) {
            double zz = z * side;
            // the rise: a bar of light running up the face
            Pose bar = Pose.of(0, 0.1, zz, Turn.z(90), 0.5, half * 2.1, 0.5);
            out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(side < 0 ? 0 : 1).from(bar.scaled(1, 0.2, 1)).to(bar, 1).to(bar.at(0, high, zz), 3).to(bar.at(0, high, zz).scaled(0.1, 1, 0.1), 2));
            // the sheen: a slanted streak crossing the pane
            for (int t = 6; t + 6 < ticks; t += 12) {
                Pose a = Pose.of(half * 0.95 * side, high * 0.5, zz, Turn.z(-24), 0.55, high * 0.98, 0.55), b = a.at(-half * 0.95 * side, high * 0.5, zz);
                out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(side < 0 ? 0 : 2).at(t).from(a.scaled(0.2, 1, 0.2)).to(a.mix(b, 0.15f), 1).to(a.mix(b, 0.85f), 4).to(b.scaled(0.1, 1, 0.1), 1));
            }
        }
        out.add(Looks.ring("shock", p, v(0, 0.07, 0), Turn.floor(), 0.3, half * 1.3, 4).rank(1));
        for (int i = 0; i < 4; i++) {
            V c = v((i % 2 == 0 ? 1 : -1) * half, i < 2 ? high : 0.15, 0);
            Sprite s = Sprite.fx("flare").tint(Tint.hot(p)).camera().lift(0.2).rank(i < 2 ? 0 : 2).at(3 + i).from(Pose.of(c, Turn.none(), 0.2)).to(Pose.of(c, Turn.none(), 1.5), 2);
            for (int t = 6; t < ticks - 3; t += 8) s.to(Pose.of(c, Turn.z(45), 0.7), 4).to(Pose.of(c, Turn.none(), 1.3), 4);
            out.add(s.gone(2));
        }
        return out;
    }

    /** The wall breaks (origin: its middle, +z the way it faced): a burst of light across it, big shards flung out and falling, glints. */
    static List<Sprite> shatter(Palette p, double half, double high) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.burst(p, v(0, 0, 0), Turn.none(), high * 1.5, 1));
        out.add(Looks.lines(p, v(0, 0, 0.05), Turn.none(), high, high * 2.2, 4).rank(1));
        Random rnd = new Random(7);
        for (int i = 0; i < 9; i++) {
            V at = v((i % 3 - 1) * half * 0.6, (i / 3 - 1) * high * 0.3, 0);
            V vel = v(at.x() * 0.12 + rnd.nextGaussian() * 0.05, 0.12 + 0.12 * rnd.nextDouble(), (i % 2 == 0 ? 1 : -1) * (0.1 + 0.12 * rnd.nextDouble()));
            out.add(Looks.toss(Sprite.model(SHARD).rank(i < 5 ? 1 : 2), at, vel, 0.045, 11 + rnd.nextInt(4), 1.5, rnd));
        }
        out.addAll(StageKitC.twinkle(p, v(0, 0, 0), 7, half, 0.9, 1, 8));
        return out;
    }

    /** A projectile swallowed by the glass (origin: where, +z the way the shard goes back): a flash on the pane, a ring thrown after the shard. */
    static List<Sprite> bounce(Palette p) {
        return List.of(Looks.flash(p, v(0, 0, 0), 2.2, 1), Looks.ring("shock", p, v(0, 0, 0.2), Turn.none(), 0.2, 1.1, 4), Looks.ring("ring", p, v(0, 0, 0.9), Turn.none(), 0.15, 0.7, 4).at(1).rank(1),
                Looks.lines(p, v(0, 0, 0.1), Turn.none(), 0.8, 2.4, 4).rank(2));
    }

    /** The shard flying back lands (origin: there): the blow, splinters of glass. */
    static List<Sprite> shardHit(Palette p) {
        List<Sprite> out = new ArrayList<>(StageKitC.hit(p, 1.2));
        out.addAll(StageKitC.thrown(SHARD, v(0, 0, 0), 4, 1.5, 0.26, 0.8, 10, 5));
        return out;
    }

    /**
     * 되갚음 breaks out (origin: the holder's feet): a wave of glass-light over the floor, and the mirror itself bursting
     * outwards as a crown of big shards flying to r and hanging there a beat before they drop.
     */
    static List<Sprite> burst(Palette p, double r) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r, 6));
        out.add(Looks.flash(p, v(0, 1.1, 0), 4.2, 2));
        out.add(Looks.burst(p, v(0, 0.07, 0), Turn.floor(), r * 1.5, 2));
        int n = 12;
        for (int i = 0; i < n; i++) {
            double deg = i * 360.0 / n, y = 1.1 + (i % 2) * 0.5, tilt = i % 2 == 0 ? 75 : 55;
            // each shard points outwards (its long axis thrown along the way it flies)
            Quaternionf q = Turn.of(Turn.y(deg), Turn.x(tilt), Turn.y(i * 50));
            double a = Math.toRadians(deg), far = r * (i % 2 == 0 ? 0.92 : 0.7);
            Pose from = Pose.of(Math.sin(a) * 0.5, y, Math.cos(a) * 0.5, q, 0.8), to = Pose.of(Math.sin(a) * far, y + 0.3, Math.cos(a) * far, q, i % 2 == 0 ? 4.2 : 3.2);
            out.add(Sprite.model(SHARD).rank(i % 2).from(from).ease(to, 4).to(to.turned(Turn.y(120)).moved(0, 0.15, 0), 5)
                    .to(Pose.of(to.at().x * 1.08, 0.1, to.at().z * 1.08, Turn.of(q, Turn.y(250)), 0.3), 4));
        }
        // blades of glass-light between them, low over the floor
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45 + 15);
            V d = v(Math.sin(a), 0.12, Math.cos(a));
            Quaternionf q = Turn.along(d);
            out.add(Sprite.fx("shard").tint(i % 2 == 0 ? Tint.hot(p) : Tint.of(p)).rank(1).from(Pose.of(d.mul(0.6).up(0.5), q, 0.8, 1.0, 0.8)).to(Pose.of(d.mul(r * 0.5).up(0.5), q, 1.5, r * 0.75, 1.5), 3)
                    .hold(2).recolor(Tint.cool(p)).to(Pose.of(d.mul(r * 0.95).up(0.4), q, 0.2, r * 0.3, 0.2), 3));
        }
        out.addAll(StageKitC.twinkle(p, v(0, 1.6, 0), 7, r * 0.7, 1.1, 2, 12));
        return out;
    }

    /** The rest of 되갚음 (rides on the holder's feet) for ticks: six shards wheeling round them, a ring of glass-light breathing on the floor. */
    static List<Sprite> guard(Palette p, int ticks) {
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            int k = i;
            Sprite s = Sprite.model(SHARD).rank(i % 2).at(4).from(StageKitC.around(i * 60, 0.3, 1.0, 0.2));
            out.add(StageKitC.circling(s, i * 60, 14.3, 3, ticks - 4, deg -> StageKitC.around(deg, 1.3, 1.0 + 0.25 * Math.sin(Math.toRadians(deg * 0.8) + k), 2.4)).gone(3));
        }
        Pose ring = StageKitC.flat(v(0, 0.07, 0), 3.1, 0);
        out.add(Looks.pulse(Sprite.fx("ring").tint(Tint.of(p)).rank(1).at(4), ring, 1.12, 10, ticks - 4).recolor(Tint.cool(p)).gone(3));
        return out;
    }
}
