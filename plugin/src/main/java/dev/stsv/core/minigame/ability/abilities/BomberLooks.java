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

/** 폭탄마's looks (pure sprite timelines: previewed by StageLooksATest). Its image: the pack's powder keg, and a comic-book blast: a jagged star in a ball of fire. */
final class BomberLooks {

    private BomberLooks() {}

    /** The keg leaves the hand (origin: the hand, +z along the throw): the fuse's star, a ring. */
    static List<Sprite> light(Palette p) {
        return List.of(Looks.flash(p, StageKitA.O, 1.8, 1), Looks.ring("shock", p, new V(0, 0, 0.3), Turn.none(), 0.15, 0.9, 3).rank(1));
    }

    /** A keg in flight (rides on it, +z along its flight) for life ticks: the pack's keg tumbling, its fuse a spitting star, sparks strung out behind. 4 sprites. */
    static List<Sprite> keg(Palette p, int life) {
        Pose body = Pose.of(0, -0.1, 0, Turn.none(), 1.05), tail = Pose.of(0, 0.2, -1.3, Turn.forward(), 0.5, 2.4, 0.5);
        Sprite fuse = Sprite.fx("flare").tint(Tint.hot(p)).camera().lift(0.5).rank(0).from(Pose.of(0, 0.35, 0, Turn.none(), 0.5));
        for (int t = 0; t < life; t += 2) fuse.to(Pose.of(0, 0.35, 0, Turn.z(t * 40), t % 4 == 0 ? 1.5 : 0.8), 2);
        return List.of(Looks.spin(StageKitA.prop("keg").from(body.scaled(0.5)), body, 'x', 20, 4, life), fuse,
                Looks.pulse(Sprite.fx("glow").tint(Tint.of(p)).camera().lift(-0.5).rank(2), Pose.of(0, 0, 0, Turn.none(), 1.5), 1.25, 4, life),
                Sprite.fx("streak").tint(Tint.hot(p)).rank(1).from(tail.scaled(1, 0.1, 1).at(0, 0.2, -0.2)).to(tail, 3).hold(life));
    }

    /** A keg strikes the floor and bounces (origin: where): a ring of dust, a small jagged star, a puff. 4 sprites. */
    static List<Sprite> bounce(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.smoke(Tint.DUST, new V(0, 0.2, 0), 2, 0.5, 0.8, 0, seed));
        out.add(Looks.ring("ring", p, new V(0, 0.08, 0), Turn.floor(), 0.2, 1.1, 3).rank(0));
        out.add(Looks.burst(p, new V(0, 0.1, 0), Turn.floor(), 1.6, 0).rank(1));
        return out;
    }

    /**
     * A blast of radius r (origin: its heart; floor: how far the floor is under it, negative for none): a white
     * flash, a ball of fire with a jagged star burnt into it, its shell racing out, spikes of fire, and on the floor
     * a ring, a scorch, rubble; smoke after. big (the bombing's): a column of fire through it and fewer small parts
     * (many go off together). About 24 sprites, 17 for a big one.
     */
    static List<Sprite> boom(Palette p, double r, double floor, boolean big, boolean wave, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, StageKitA.O, r * 2.6, 1));
        Pose orb = Pose.of(StageKitA.O, Turn.none(), r * 1.9), shell = Pose.of(StageKitA.O, Turn.none(), r * 2.3);
        out.add(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0).from(orb.scaled(0.2)).ease(orb, 3).recolor(Tint.of(p)).hold(2).to(orb.scaled(0.75), 2).gone(2));
        out.add(Looks.burst(p, StageKitA.O, Turn.none(), r * 2.2, 2).camera().lift(0.4));
        out.add(Sprite.fx("shell").tint(Tint.of(p)).camera().rank(1).at(1).from(shell.scaled(0.3)).ease(shell, 4).recolor(Tint.cool(p)).to(shell.scaled(1.12), 2));
        out.addAll(Looks.spikes(p, StageKitA.O, big ? 4 : 8, r * 1.5, 0.3 + r * 0.08, seed));
        if (big) {
            Pose col = Pose.of(0, r * 1.2, 0, Turn.none(), r * 1.5, r * 3.6, r * 1.5);
            out.add(Sprite.fx("pillar").tint(Tint.hot(p)).rank(0).from(col.scaled(1.3, 0.1, 1.3).at(0, 0, 0)).recolor(Tint.of(p)).to(col, 3).to(col.turned(Turn.y(50)), 3)
                    .recolor(Tint.cool(p)).to(col.scaled(0.2, 1.2, 0.2).turned(Turn.y(90)), 3));
        } else out.add(Looks.lines(p, StageKitA.O, Turn.none(), r * 1.4, r * 3.6, 4).camera());
        if (floor >= 0) {
            V g = new V(0, -floor + 0.06, 0);
            out.add(Looks.ring("shock", p, g, Turn.floor(), r * 0.3, r * (wave ? 2.0 : 1.3), wave ? 7 : 5).rank(0).at(1));
            out.add(Sprite.fx("scorch").tint(Tint.flat(Vfx.mix(p.edge(), 0x000000, 0.5))).rank(2).at(2).from(Pose.of(g.up(-0.03), Turn.floor(), r * 0.8))
                    .to(Pose.of(g.up(-0.03), Turn.floor(), r * 1.7), 2).hold(16).gone(6));
            out.addAll(Looks.rubble(new Tint(p.core(), Vfx.mix(p.body(), 0x70645A, 0.55), 0), g, big ? 3 : 6, r * 1.3, 0.3, seed + 1));
        }
        out.addAll(Looks.smoke(Tint.SMOKE, new V(0, r * 0.2, 0), big ? 2 : 4, r * 0.8, r * 0.9, 3, seed + 2));
        return out;
    }

    /**
     * A keg of the bombing drops (origin: the floor where it lands): the pack's keg falling out of the air in fall
     * ticks with a tail of fuse sparks, the spot it falls on ringed and closing. 4 sprites.
     */
    static List<Sprite> kegDrop(Palette p, int fall) {
        Quaternionf down = Turn.along(new V(0, -1, 0));
        Pose top = Pose.of(0, 4.3, 0, Turn.z(25), 1.2), low = Pose.of(0, 0.45, 0, Turn.z(-10), 1.2);
        Pose t0 = Pose.of(0, 5.0, 0, down, 0.9, 1.0, 0.9), t1 = Pose.of(0, 2.4, 0, down, 1.1, 3.6, 1.1);
        Pose spot = Pose.of(0, 0.07, 0, Turn.floor(), 2.4 * 2 / 0.86);
        return List.of(StageKitA.prop("keg").from(top).to(low, fall),
                Sprite.fx("tail").tint(Tint.hot(p)).rank(1).from(t0).to(t1, fall),
                Sprite.fx("flare").tint(Tint.hot(p)).camera().lift(0.5).rank(1).from(Pose.of(0, 4.8, 0, Turn.none(), 1.4)).to(Pose.of(0, 0.95, 0, Turn.z(90), 1.0), fall),
                Sprite.fx("ring").tint(Tint.hot(p)).rank(1).from(spot).to(spot.scaled(0.2), fall));
    }
}
