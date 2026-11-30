package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.Tint;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.bukkit.Material;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static dev.stsv.core.minigame.ability.abilities.StageKitB.v;

/** 바람술사's looks (pure sprite timelines; previewed by StageLooksBTest): mint crescents of wind thrown out, a whirlwind that stands and slams. */
final class WindLooks {

    private WindLooks() {}

    private static final Material[] DEBRIS = {Material.OAK_LEAVES, Material.MOSS_BLOCK, Material.COARSE_DIRT, Material.CHERRY_LEAVES};

    /** A puff of air: nearly white, a mint shade. */
    private static Tint air(Palette p) {
        return new Tint(0xFFFFFF, dev.stsv.core.minigame.ability.kit.Vfx.mix(p.core(), p.body(), 0.35), p.body());
    }

    /** 가벼운 몸's second jump (origin: the feet): a ring of wind pressed down under them, a whirl of it left turning. */
    static List<Sprite> jump(Palette p) {
        Pose a = Pose.of(0, 0, 0, Turn.floor(), 0.6), b = Pose.of(0, -0.5, 0, Turn.floor(), 3.0);
        Pose w = Pose.of(0, -0.15, 0, Turn.floor(), 2.0);
        return List.of(Sprite.fx("ring").tint(Tint.hot(p)).rank(0).from(a).recolor(Tint.of(p)).to(b, 4).recolor(Tint.cool(p)).to(b.moved(0, -0.3, 0).scaled(1.15), 2),
                Looks.spinFrame(Sprite.fx("swirl").tint(Tint.hot(p)).rank(1).from(w.scaled(0.3)), w, 'y', 40, 3, 6).recolor(Tint.cool(p)).gone(2));
    }

    /**
     * 돌풍 (origin: the feet, +z the gust), len long, half the cone's half angle (radians): three crescents of wind
     * thrown out one over the other across the cone, growing as they fly, the fan's wave model in their middle;
     * streaks of air along the cone, a ring off the fan, and the far end breaking into puffs.
     */
    static List<Sprite> gust(Palette p, double len, double half, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        double wide = 2 * len * Math.tan(half);
        // the three crescents: lying over, their bows forward, tilted so each shows from the side
        for (int i = 0; i < 3; i++) {
            double y = 0.3 + 0.45 * i, tilt = (i - 1) * 9, far = len * (0.92 - 0.1 * Math.abs(i - 1));
            Quaternionf q = Turn.of(Turn.z(tilt), Turn.floor(), Turn.z(-68));
            Pose a = Pose.of(0, y, 0.7, q, wide * 0.2), b = Pose.of(0, y, far, q, wide * (i == 1 ? 0.85 : 0.62));
            out.add(Sprite.fx("crescent").tint(Tint.hot(p)).rank(i == 1 ? 0 : 1).at(i == 1 ? 0 : 1).from(a).recolor(Tint.of(p)).to(a.mix(b, 0.7f), 3).to(b, 3)
                    .swap("crescent_thin").recolor(Tint.cool(p)).to(b.moved(0, 0.2, 0.9).scaled(1.12), 3));
        }
        Pose m0 = Pose.of(0, 1.0, 1.0, Turn.none(), 1.2), m1 = Pose.of(0, 1.0, len * 0.75, Turn.none(), len * 0.9);
        out.add(Sprite.model("ability_fx_wind_gust").rank(1).from(m0).to(m1, 6).to(m1.moved(0, 0.6, 0.4).scaled(0.02), 3));
        for (int i = 0; i < 6; i++) {
            double a = (i - 2.5) / 2.5 * half * 0.85, y = 0.5 + rnd.nextDouble() * 1.3, l = len * (0.35 + 0.2 * rnd.nextDouble());
            V d = v(Math.sin(a), 0, Math.cos(a));
            Pose s0 = Pose.of(d.mul(1.0).up(y), Turn.along(d), 0.25, 0.6, 0.25), s1 = Pose.of(d.mul(len * 0.7).up(y), Turn.along(d), 0.34, l, 0.34);
            out.add(Sprite.fx("streak").tint(i % 2 == 0 ? Tint.hot(p) : Tint.of(p)).rank(2).at(i % 3).from(s0).to(s1, 4).to(Pose.of(d.mul(len * 1.05).up(y), Turn.along(d), 0.08, l * 0.6, 0.08), 3));
        }
        out.add(Looks.ring("shock", p, v(0, 1.1, 0.8), Turn.none(), 0.25, 1.15, 4).rank(1));
        out.add(Looks.lines(p, v(0, 1.1, 1.0), Turn.none(), 1.5, 4.2, 3));
        out.addAll(Looks.smoke(air(p), v(0, 0.9, len * 0.95), 3, wide * 0.5, 1.5, 6, seed));
        return out;
    }

    /** The leap's landing (origin: the feet), radius r: a puff of wind flattening out, a whirl over the floor, dust. */
    static List<Sprite> land(Palette p, double r, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r * 1.2, 4));
        Pose w = Pose.of(0, 0.12, 0, Turn.floor(), r * 1.9);
        out.add(Looks.spinFrame(Sprite.fx("swirl").tint(Tint.hot(p)).rank(0).from(w.scaled(0.25)).to(w.turn(Turn.of(Turn.y(-100), Turn.floor())), 2), w.turn(Turn.of(Turn.y(-100), Turn.floor())),
                'y', -40, 3, 6).recolor(Tint.cool(p)).gone(2));
        out.add(Looks.lines(p, v(0, 0.14, 0), Turn.floor(), r * 0.8, r * 2.6, 3));
        out.addAll(Looks.smoke(air(p), v(0, 0.4, 0), 3, r * 0.7, 1.1, 1, seed));
        return out;
    }

    /**
     * 회오리 (origin: its foot), radius r, for ticks: a ring of wind thrown out over the ground and the whirlwind
     * standing at once (a funnel, rings of wind up it, streaks), leaves and clods torn up and whirled round it.
     */
    static List<Sprite> tornado(Palette p, double r, int ticks, long seed) {
        Random rnd = new Random(seed);
        double top = Math.max(1.6, r * 0.7), h = 8;
        List<Sprite> out = new ArrayList<>(Looks.vortex(p, top, h, ticks, 5));
        out.add(Looks.ring("shock", p, v(0, 0.07, 0), Turn.floor(), r * 0.2, r * 1.3, 6).rank(0));
        for (int k = 0; k < 7; k++) {
            double a0 = k * 0.9, turns = 4.4 + rnd.nextDouble(), s = 0.3 + rnd.nextDouble() * 0.25;
            int start = 2 + k * 2, life = Math.max(6, ticks - start - 1);
            Quaternionf q = new Quaternionf().rotateXYZ(rnd.nextFloat() * 3, rnd.nextFloat() * 3, rnd.nextFloat() * 3);
            java.util.function.DoubleFunction<Pose> at = f -> {
                double a = a0 + turns * f * 2, rad = top * (0.45 + 0.75 * f);
                return Pose.of(Math.cos(a) * rad, 0.3 + h * 0.85 * f, Math.sin(a) * rad, new Quaternionf(q).rotateY((float) (a * 1.7)), s);
            };
            out.add(Sprite.block(DEBRIS[k % DEBRIS.length]).rank(2).at(start).from(at.apply(0).scaled(0.4)).path(life, Math.max(3, life / 2), at).gone(2));
        }
        return out;
    }

    /**
     * The funnel lets go (origin: its foot), radius r: the last of it driven down into the floor, a lid of wind
     * slammed flat from above, the floor's dust thrown out in a wave.
     */
    static List<Sprite> slam(Palette p, double r, long seed) {
        List<Sprite> out = new ArrayList<>();
        double top = Math.max(1.6, r * 0.7);
        Pose f0 = Pose.of(0, 4.0, 0, Turn.none(), top * 2.2, 8.0, top * 2.2), f1 = Pose.of(0, 0.25, 0, Turn.y(120), top * 4.2, 0.5, top * 4.2);
        out.add(Sprite.fx("funnel").tint(Tint.hot(p)).rank(0).from(f0).recolor(Tint.of(p)).to(f1, 3).recolor(Tint.cool(p)).to(f1.scaled(1.3, 0.2, 1.3), 2));
        Pose l0 = Pose.of(0, 7.5, 0, Turn.floor(), top * 2.0), l1 = Pose.of(0, 0.15, 0, Turn.floor(), r * 2.2);
        out.add(Sprite.fx("shock").tint(Tint.hot(p)).rank(0).from(l0).to(l1, 3).recolor(Tint.of(p)).to(l1.scaled(1.25), 3).recolor(Tint.cool(p)).to(l1.scaled(1.4), 2));
        for (int i = 0; i < 5; i++) {
            double a = i * 1.257, d = top * 0.7;
            Pose s0 = Pose.of(Math.cos(a) * d, 6.0, Math.sin(a) * d, Turn.y(45), 0.5, 3.4, 0.5), s1 = Pose.of(Math.cos(a) * d * 1.4, 0.9, Math.sin(a) * d * 1.4, Turn.y(45), 0.5, 1.8, 0.5);
            out.add(Sprite.fx("streak").tint(Tint.hot(p)).rank(1).from(s0).to(s1, 3).to(s1.moved(0, -0.7, 0).scaled(0.2, 0.3, 0.2), 2));
        }
        out.add(Looks.flash(p, v(0, 0.6, 0), r * 0.9, 1).at(3));
        out.addAll(Sprite.delayed(Looks.shockwave(p, r * 1.5, 6), 3));
        out.add(Looks.lines(p, v(0, 0.14, 0), Turn.floor(), r * 1.2, r * 3.4, 4).at(3));
        out.addAll(Looks.smoke(Tint.DUST, v(0, 0.5, 0), 5, r * 0.9, 1.7, 4, seed));
        return out;
    }
}
