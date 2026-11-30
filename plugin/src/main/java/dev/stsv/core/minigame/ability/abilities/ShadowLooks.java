package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.Tint;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

import static dev.stsv.core.minigame.ability.abilities.StageKitB.v;

/** 그림자's looks (pure sprite timelines; previewed by StageLooksBTest): ink pooling on the floor, crescents of dusk with a thin white edge. */
final class ShadowLooks {

    private ShadowLooks() {}

    /** Ink smoke. */
    private static Tint smoke(Palette p) {
        return new Tint(dev.stsv.core.minigame.ability.kit.Vfx.mix(p.body(), p.edge(), 0.45), dev.stsv.core.minigame.ability.kit.Vfx.mix(p.body(), p.edge(), 0.8), p.edge());
    }

    /**
     * 그림자 숨기 (origin: the feet): the body drains down into its own shadow: a column of dusk dropping into a pool
     * of ink that opens under it, crescents of shadow closing round and down, the pool whirling shut; smoke over it.
     */
    static List<Sprite> hide(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>();
        Tint ink = StageKitB.dark(p);
        Pose col = Pose.of(0, 1.0, 0, Turn.none(), 1.5, 2.1, 1.5), flat = Pose.of(0, 0.1, 0, Turn.y(140), 2.6, 0.2, 2.6);
        out.add(Sprite.fx("pillar").tint(Tint.of(p)).rank(0).from(col.scaled(0.8, 1, 0.8)).to(col, 1).recolor(ink).to(flat, 5).to(flat.scaled(0.1, 1, 0.1), 3));
        Pose pool = Pose.of(0, 0.05, 0, Turn.floor(), 3.4);
        out.add(Sprite.fx("scorch").tint(Tint.flat(p.edge())).rank(0).from(pool.scaled(0.2)).ease(pool, 4).hold(6).to(pool.scaled(0.05), 5));
        Pose whirl = Pose.of(0, 0.09, 0, Turn.floor(), 3.0);
        out.add(Looks.spinFrame(Sprite.fx("swirl").tint(Tint.of(p)).rank(1).at(1).from(whirl.scaled(0.4)), whirl, 'y', 42, 3, 9).recolor(Tint.cool(p)).to(whirl.scaled(0.1), 4));
        for (int i = 0; i < 3; i++) {
            double a = i * 120;
            Quaternionf q0 = Turn.of(Turn.y(a), Turn.x(12)), q1 = Turn.of(Turn.y(a + 150), Turn.x(40)), q2 = Turn.of(Turn.y(a + 290), Turn.x(80));
            out.add(Sprite.fx("crescent").tint(i == 0 ? Tint.hot(p) : Tint.of(p)).rank(1).at(i).from(Pose.of(0, 1.5, 0, q0, 1.2)).to(Pose.of(0, 1.0, 0, q1, 2.4), 3)
                    .swap("crescent_thin").recolor(ink).to(Pose.of(0, 0.2, 0, q2, 1.6), 3).gone(2));
        }
        out.add(Looks.ring("ring", p, v(0, 0.1, 0), Turn.floor(), 1.9, 0.3, 6).at(4).rank(1));
        out.addAll(Looks.smoke(smoke(p), v(0, 0.5, 0), 4, 0.8, 1.1, 2, seed));
        return out;
    }

    /** Out of the shadow (origin: the feet): ink thrown off in smoke, the pool gone in a ring; struck out of it: a burst, the dark flung wide. */
    static List<Sprite> emerge(Palette p, boolean struck, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.smoke(smoke(p), v(0, 1.0, 0), struck ? 6 : 4, 0.9, struck ? 1.5 : 1.1, 0, seed));
        Pose pool = Pose.of(0, 0.05, 0, Turn.floor(), struck ? 3.6 : 2.4);
        out.add(Sprite.fx("scorch").tint(Tint.flat(p.edge())).rank(1).from(pool.scaled(0.6)).to(pool, 2).hold(2).to(pool.scaled(0.1), 4));
        out.add(Looks.ring("ring", p, v(0, 0.1, 0), Turn.floor(), 0.3, struck ? 2.2 : 1.4, 4).rank(0));
        if (struck) {
            out.addAll(StageKitB.impact(p, v(0, 1.0, 0), 2.2));
            out.addAll(Looks.spikes(p, v(0, 1.0, 0), 5, 1.6, 0.34, seed));
        }
        return out;
    }

    /**
     * A cut (origin: the middle of the one cut, +z the way the blade goes through them): a great crescent of dusk
     * swept across the body with a thin white edge after it, the shadow's own crescent model through the middle, ink
     * sprayed out the far side; big (the execution's last): a second crescent crossing it, a ring over the floor, the
     * floor cracked.
     */
    static List<Sprite> cut(Palette p, boolean big, boolean flip, long seed) {
        List<Sprite> out = new ArrayList<>();
        double s = big ? 5.4 : 3.8, roll = flip ? -1 : 1;
        for (int i = 0; i < (big ? 2 : 1); i++) {
            double r0 = roll * (i == 0 ? 1 : -1) * 35, sweep = roll * (i == 0 ? 1 : -1) * 105;
            Quaternionf a = Turn.of(Turn.y(i * 55), Turn.z(r0 - sweep)), b = Turn.of(Turn.y(i * 55), Turn.z(r0)), c = Turn.of(Turn.y(i * 55), Turn.z(r0 + sweep * 0.25));
            out.add(Sprite.fx("crescent").tint(Tint.hot(p)).rank(0).at(i * 2).from(Pose.of(0, 0.1, 0, a, s * 0.6)).to(Pose.of(0, 0.1, 0, b, s), 2).recolor(Tint.of(p)).hold(1)
                    .swap("crescent_thin").recolor(StageKitB.dark(p)).to(Pose.of(0, 0.1, 0, c, s * 1.12), 3).gone(2));
            out.add(Sprite.fx("crescent_thin").tint(Tint.WHITE).rank(1).at(1 + i * 2).from(Pose.of(0, 0.1, 0.15, a, s * 0.7)).to(Pose.of(0, 0.1, 0.15, b, s * 1.12), 2)
                    .to(Pose.of(0, 0.1, 0.15, c, s * 1.3), 2).gone(1));
        }
        Pose m = Pose.of(0, 0.2, 0.1, Turn.z(roll * -25), big ? 2.8 : 1.9);
        out.add(Sprite.model("ability_fx_shadow_crescent").rank(1).from(m.scaled(0.4)).to(m, 2).hold(4).to(m.scaled(1.15, 0.05, 1.15), 2));
        out.add(Looks.burst(p, v(0, 0, 0.5), Turn.none(), big ? 2.8 : 1.9, 1).camera().lift(0.2));
        out.addAll(Looks.spikes(StageKitB.inkPalette(p), v(0, 0, 0.3), big ? 6 : 4, big ? 2.4 : 1.6, 0.36, seed));
        if (big) {
            out.add(Looks.ring("shock", p, v(0, -0.9, 0), Turn.floor(), 0.4, 3.2, 5).at(2).rank(0));
            out.add(StageKitB.decal("crack", p, v(0, -0.94, 0), 30, 3.6, 8).at(2));
            out.add(Looks.lines(p, v(0, 0, 0), Turn.none(), 2.6, 6.5, 3).camera().at(2));
            out.addAll(Looks.smoke(smoke(p), v(0, 0, 0), 4, 1.2, 1.4, 3, seed + 1));
        }
        return out;
    }

    /** One blink of the execution (origin: where it left, on the floor, +z to where it lands, len away): a blade of dusk along the way with a white heart, streaks beside it, a ring punched where it left and ink hanging there. */
    static List<Sprite> blink(Palette p, double len, long seed) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf q = Turn.forward();
        Pose line = Pose.of(0, 1.1, len * 0.5, q, 1.5, len * 1.04, 1.5);
        out.add(Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(Pose.of(0, 1.1, len * 0.2, q, 1.0, len * 0.4, 1.0)).to(line.scaled(1.25, 1, 1.25), 1)
                .recolor(Tint.of(p)).to(line, 2).recolor(StageKitB.dark(p)).to(line.scaled(0.1, 1, 0.1), 4));
        Pose core = Pose.of(0, 1.1, len * 0.5, q, 0.5, len, 0.5);
        out.add(Sprite.fx("beam").tint(Tint.WHITE).rank(0).from(core.scaled(1, 0.3, 1).at(0, 1.1, len * 0.15)).to(core, 1).hold(2).to(core.scaled(0.08, 1, 0.08), 3));
        for (int i = 0; i < 4; i++) {
            double x = (i % 2 == 0 ? 1 : -1) * (0.55 + 0.25 * (i / 2)), y = 1.1 + (i < 2 ? 0.5 : -0.55), l = len * (0.5 + 0.1 * i);
            Pose sl = Pose.of(x, y, len * 0.45, q, 0.22, l, 0.22);
            out.add(Sprite.fx("streak").tint(Tint.of(p)).rank(2).at(1).from(sl.scaled(1, 0.3, 1)).to(sl, 1).hold(1).to(sl.scaled(0.2, 1.1, 0.2).moved(0, 0, len * 0.2), 3));
        }
        out.add(Looks.ring("shock", p, v(0, 1.1, 0.3), Turn.none(), 0.3, 1.4, 4).rank(1));
        out.add(Looks.flash(p, v(0, 1.1, len), 2.4, 1).at(1));
        out.addAll(Looks.smoke(smoke(p), v(0, 0.9, 0), 3, 0.6, 1.3, 0, seed));
        return out;
    }
}
