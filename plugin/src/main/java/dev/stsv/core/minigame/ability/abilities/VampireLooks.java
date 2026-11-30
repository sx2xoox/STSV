package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx;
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
 * 흡혈귀's skills as stage sprites (pure). Its sign is the bat: two dark crescent wings beating round a red spark
 * ({@link #bat}); a swarm of them carries the dash, a ring of them wheels at the edge of 피의 밤 under the blood moon
 * (the pack's ability_fx_moon), and blood is always motes of red light arcing into the vampire.
 */
final class VampireLooks {

    private VampireLooks() {}

    static final String MOON = "ability_fx_moon";

    private static Tint wing(Palette p) {
        return new Tint(p.body(), Vfx.mix(p.edge(), 0x000000, 0.25), Vfx.mix(p.edge(), 0x000000, 0.6));
    }

    /**
     * A bat flying for ticks: where it is and which way it heads from at (0..1), size its wing span. Two crescent wings
     * beating about its heading (a keyframe every two ticks) and a red spark for its body. Three displays.
     */
    static List<Sprite> bat(Palette p, java.util.function.DoubleFunction<V> at, int ticks, double size, int delay, int rank) {
        List<Sprite> out = new ArrayList<>();
        int steps = Math.max(2, ticks / 2);
        for (int side = -1; side <= 1; side += 2) {
            int sd = side;
            java.util.function.BiFunction<Double, Integer, Pose> pose = (f, k) -> {
                V c = at.apply(f), d = at.apply(Math.min(1, f + 0.05)).sub(at.apply(Math.max(0, f - 0.05)));
                double yaw = Math.toDegrees(Math.atan2(d.x(), d.z())), flap = k % 2 == 0 ? 38 : -30;
                // a wing: the crescent laid flat, its horn out to the side, raised and lowered about the heading
                Quaternionf q = Turn.of(Turn.y(yaw), Turn.z(sd * flap), Turn.y(sd < 0 ? 180 : 0), Turn.x(90), Turn.z(20));
                V off = Turn.apply(Turn.of(Turn.y(yaw), Turn.z(sd * flap)), v(sd * size * 0.3, 0, 0));
                return Pose.of(c.add(off), q, size * 0.8);
            };
            Sprite s = Sprite.fx("crescent").tint(wing(p)).rank(rank).at(delay).from(pose.apply(0.0, 0).scaled(0.2));
            for (int k = 1; k <= steps; k++) s.to(pose.apply(k / (double) steps, k), Math.max(1, ticks / steps));
            out.add(s.gone(2));
        }
        out.add(Sprite.fx("glow").tint(Tint.of(p)).camera().rank(rank + 1).at(delay).from(Pose.of(at.apply(0), Turn.none(), size * 0.1))
                .path(ticks, steps, f -> Pose.of(at.apply(f), Turn.none(), size * 0.34)).gone(2));
        return out;
    }

    /** Blood drawn (origin: the wound; to: the vampire's chest from it): n motes arcing over, the brightest first. */
    static List<Sprite> drink(Palette p, V to, int n) {
        List<Sprite> out = new ArrayList<>();
        Random rnd = new Random(n * 31L + (long) (to.x() * 7));
        for (int i = 0; i < n; i++) {
            V a = v(rnd.nextGaussian() * 0.2, rnd.nextGaussian() * 0.2, rnd.nextGaussian() * 0.2);
            out.add(StageKitC.mote(i % 3 == 0 ? Tint.hot(p) : Tint.of(p), a, to, 0.5 + 0.4 * rnd.nextDouble(), 0.5 + 0.2 * rnd.nextDouble(), 6).at(i).rank(i == 0 ? 0 : 2));
        }
        return out;
    }

    /** 흡혈's heartbeat (origin: the chest): one soft red throb. */
    static List<Sprite> beat(Palette p, double size) {
        return List.of(Looks.glow(Tint.of(p), v(0, 0, 0), size, 2, 0, 3).rank(2));
    }

    /**
     * 박쥐 떼 (rides on the dashing vampire's feet, +z the dash) for ticks: the kick-off ring, and seven bats wheeling
     * round the body as it goes, breaking away up and outwards at the end.
     */
    static List<Sprite> swarm(Palette p, int ticks) {
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            double a0 = i * Math.PI * 2 / 7, y = 0.6 + (i % 3) * 0.5, r = 0.95 + 0.2 * (i % 2), dir = i % 2 == 0 ? 1 : -1;
            int fly = ticks + 8;
            double hold = ticks / (double) fly;
            out.addAll(bat(p, f -> {
                double a = a0 + dir * f * 5.5, k = f < hold ? 1 : 1 + (f - hold) / (1 - hold) * 2.2;
                return v(Math.cos(a) * r * k, y + (f < hold ? 0 : (f - hold) / (1 - hold) * 1.8), Math.sin(a) * r * k + 0.4);
            }, fly, 2.0, i % 3, i < 4 ? 0 : 1));
        }
        Pose dark = Pose.of(0, 1.0, 0.2, Turn.none(), 1.9);
        out.add(Sprite.fx("smoke").tint(wing(p)).camera().lift(-0.6).rank(1).from(dark.scaled(0.4)).to(dark, 2).hold(ticks).gone(4));
        return out;
    }

    /** The kick-off (origin: where the dash starts): a dark ring off the floor, a puff of night. */
    static List<Sprite> takeoff(Palette p) {
        List<Sprite> out = new ArrayList<>(Looks.smoke(wing(p), v(0, 0.6, 0), 2, 0.6, 1.0, 0, 2));
        out.add(StageKitC.floor("shock", p, 0.07, 0.3, 2.0, 4).rank(0));
        return out;
    }

    /**
     * 피의 밤 (rides on the vampire's feet) for ticks: a wave of crimson out to r, the circle's edge burning on the floor
     * and the night turning inside it, the blood moon risen over them, bats wheeling round the edge, blood rising out of
     * the ground; at the end the bats burst up and away.
     */
    static List<Sprite> night(Palette p, double r, int ticks) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r, 8));
        Pose edge = StageKitC.flat(v(0, 0.08, 0), r * 2 / 0.86, 0);
        out.add(Looks.pulse(Sprite.fx("ring").tint(Tint.of(p)).rank(0).at(5).from(edge.scaled(0.92)), edge, 1.03, 10, ticks - 5).recolor(Tint.cool(p)).gone(4));
        Pose dark = StageKitC.flat(v(0, 0.05, 0), r * 2.1, 0);
        out.add(Looks.spinFrame(Sprite.fx("swirl").tint(wing(p)).rank(0).from(dark.scaled(0.2)).to(dark, 5), dark, 'y', 9, 6, ticks - 5).gone(4));
        Pose inner = StageKitC.flat(v(0, 0.1, 0), r * 1.0, 0);
        out.add(Looks.spinFrame(Sprite.fx("swirl").tint(Tint.of(p)).rank(1).at(3).from(inner.scaled(0.2)).to(inner, 4), inner, 'y', -14, 6, ticks - 7).gone(4));
        // the blood moon over them, a halo behind it
        Pose moon = Pose.of(0, 4.4, 0, Turn.none(), 3.0);
        out.add(Sprite.model(MOON).camera().rank(0).from(moon.scaled(0.05).moved(0, -2.5, 0)).ease(moon, 8).hold(ticks - 8).to(moon.scaled(0.05), 10));
        out.add(Looks.pulse(Sprite.fx("glow").tint(new Tint(p.body(), p.body(), p.edge())).camera().lift(-0.6).rank(1).at(3).from(moon.scaled(0.3)).to(moon.scaled(1.7), 5),
                moon.scaled(1.7), 1.12, 12, ticks - 6).gone(8));
        // bats round the edge, then away
        int bats = 6;
        for (int i = 0; i < bats; i++) {
            double a0 = i * Math.PI * 2 / bats, y = 1.4 + (i % 3) * 0.6;
            int fly = ticks + 6;
            double hold = (ticks - 4) / (double) fly;
            out.addAll(bat(p, f -> {
                double a = a0 + f * fly * 0.11, up = f < hold ? 0 : (f - hold) / (1 - hold);
                return v(Math.cos(a) * r * (0.96 + 0.5 * up), y + 0.3 * Math.sin(a * 3) + up * 4, Math.sin(a) * r * (0.96 + 0.5 * up));
            }, fly, 2.4, 4 + i, 1));
        }
        // blood drawn up out of the floor
        Random rnd = new Random(5);
        for (int i = 0; i < Math.max(4, ticks / 5); i++) {
            double a = rnd.nextDouble() * 6.283, d = Math.sqrt(rnd.nextDouble()) * r * 0.9;
            Pose m = Pose.of(Math.cos(a) * d, 0.3, Math.sin(a) * d, Turn.y(45), 0.28, 0.9, 0.28);
            out.add(Sprite.fx("streak").tint(i % 3 == 0 ? Tint.hot(p) : Tint.of(p)).rank(2).at(6 + i * 5).from(m.scaled(0.3)).to(m.moved(0, 0.5, 0), 2).to(m.moved(0, 2.2, 0).scaled(1, 1.5, 1), 6).gone(2));
        }
        return out;
    }

    /** A foe drained in the night (origin: their middle; to: the vampire's chest from it): the bite, a stream of blood going over. */
    static List<Sprite> drain(Palette p, V to) {
        List<Sprite> out = new ArrayList<>(drink(p, to, 6));
        out.add(Looks.burst(p, v(0, 0, 0), Turn.none(), 1.5, 0).camera().lift(0.2));
        out.add(StageKitC.thread(p, v(0, 0, 0), to, 0.3, 1).rank(1));
        return out;
    }
}
