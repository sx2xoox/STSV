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

/** 빙결술사's looks (pure sprite timelines: previewed by StageLooksATest). Its image: hard, clear ice: a lance of it, crystals of it erupting out of the floor. */
final class FrostLooks {

    private FrostLooks() {}

    /** Splinters of ice thrown out of at. */
    private static List<Sprite> splinters(Palette p, V at, int n, double speed, long seed) {
        return StageKitA.scatter(i -> i % 3 == 0 ? StageKitA.prop("icicle") : Sprite.fx("shard").tint(i % 2 == 0 ? Tint.hot(p) : Tint.of(p)), at, n, speed, 0.7, 8, seed);
    }

    /** The lance leaves the staff (origin: its tip, +z along the aim): a white star, a jagged star of frost, a ring thrown forward, lines. */
    static List<Sprite> lanceCast(Palette p) {
        return List.of(Looks.flash(p, StageKitA.O, 2.2, 1), Looks.burst(p, new V(0, 0, 0.15), Turn.none(), 2.0, 1).rank(1),
                Looks.ring("shock", p, new V(0, 0, 0.4), Turn.none(), 0.15, 1.1, 4).rank(1), Looks.ring("ring", p, new V(0, 0, 1.1), Turn.none(), 0.1, 0.7, 4).at(1).rank(2),
                Looks.lines(p, new V(0, 0, 0.3), Turn.none(), 1.2, 3.2, 3));
    }

    /**
     * The lance in flight (rides on it, +z along its flight) for life ticks: a shaft of packed ice with the pack's
     * icicle for its point, a broad blade of cold light round it, the air split at its nose, a white streak inside a
     * wide blue one behind, a ball of light on it. 8 sprites.
     */
    static List<Sprite> lance(Palette p, int life) {
        Quaternionf q = Turn.forward();
        Pose shaft = Pose.of(0, 0, -0.2, Turn.z(45), 0.26, 0.26, 2.2), point = Pose.of(0, 0, 0.6, Turn.x(90), 0.85, 1.5, 0.85);
        Pose aura = Pose.of(0, 0, 0.3, q, 1.6, 4.6, 1.6), nose = Pose.of(0, 0, 1.9, q, 2.0, 1.7, 2.0), tail = Pose.of(0, 0, -3.4, q, 0.6, 5.6, 0.6), wide = Pose.of(0, 0, -2.4, q, 1.5, 4.0, 1.5);
        return List.of(Sprite.block(Material.PACKED_ICE).rank(0).from(shaft.scaled(1, 1, 0.2)).to(shaft, 2).hold(life),
                StageKitA.prop("icicle").from(point.scaled(0.3)).to(point, 2).hold(life),
                Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(aura.scaled(0.4)).to(aura, 2).hold(life),
                Looks.pulse(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(1), Pose.of(0, 0, 1.2, Turn.none(), 1.3), 1.25, 6, life),
                Sprite.fx("bow").tint(Tint.of(p)).rank(1).from(nose.scaled(0.4)).to(nose, 2).hold(life),
                Sprite.fx("streak").tint(Tint.hot(p)).rank(0).from(tail.scaled(1, 0.1, 1).at(0, 0, -0.5)).to(tail, 3).hold(life),
                Sprite.fx("streak").tint(Tint.of(p)).rank(1).from(wide.scaled(1, 0.1, 1).at(0, 0, -0.5)).to(wide, 3).hold(life),
                Looks.spin(Sprite.fx("swirl").tint(Tint.of(p)).rank(2).from(Pose.of(0, 0, -0.9, Turn.none(), 0.5)), Pose.of(0, 0, -0.9, Turn.none(), 1.7), 'z', 40, 4, life));
    }

    /**
     * The lance through a body (origin: its middle, upright, +z back the way the lance came; drop: the floor under
     * it): a white flash and a jagged star of frost, the lance's light going on out of its back, and ice crystals
     * erupting round its feet that stand while it is frozen (hold ticks). 12 sprites.
     */
    static List<Sprite> lanceHit(Palette p, double drop, int hold, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, new V(0, 0, 0.2), 2.8, 1));
        out.add(Looks.burst(p, new V(0, 0, 0.2), Turn.none(), 2.6, 1));
        out.add(Looks.ring("shock", p, new V(0, 0, 0.2), Turn.none(), 0.2, 1.4, 3).rank(1));
        Pose o0 = Pose.of(0, 0, -0.4, Turn.backward(), 1.0, 0.8, 1.0), o1 = Pose.of(0, 0, -1.7, Turn.backward(), 1.5, 3.2, 1.5);
        out.add(Sprite.fx("spear").tint(Tint.hot(p)).rank(0).from(o0).to(o1, 2).recolor(Tint.of(p)).hold(1).recolor(Tint.cool(p)).to(o1.scaled(0.1, 1.15, 0.1).moved(0, 0, -0.5), 3));
        V floor = new V(0, -drop, 0);
        out.addAll(StageKitA.sprout("icicle", floor, 0.55, 4, 1.05, 30, hold, seed));
        out.add(Looks.ring("ring", p, floor.up(0.08), Turn.floor(), 0.3, 1.5, 4).rank(1).at(1));
        out.addAll(splinters(p, new V(0, 0, 0.2), 3, 0.24, seed + 1));
        return out;
    }

    /** Where the lance ends (origin: there, +z back the way it came): it breaks: a star, a ring, splinters of ice and the icicle's pieces thrown back. 7 sprites. */
    static List<Sprite> lanceEnd(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, StageKitA.O, 2.2, 1));
        out.add(Looks.burst(p, StageKitA.O, Turn.none(), 2.0, 0).rank(1));
        out.add(Looks.ring("ring", p, StageKitA.O, Turn.none(), 0.2, 1.2, 4).rank(1));
        out.addAll(splinters(p, new V(0, 0, 0.2), 4, 0.22, seed));
        return out;
    }

    /** 서리 on a struck body (origin: its feet): a ring of rime under it and a crown of ice shards up its legs, higher and whiter with every stack. */
    static List<Sprite> chill(Palette p, int stacks, boolean full) {
        List<Sprite> out = new ArrayList<>(StageKitA.crown("shard", full ? Tint.hot(p) : Tint.of(p), Tint.cool(p), StageKitA.O, 0.5, 3 + 2 * Math.min(stacks, 4), 0.5 + 0.3 * stacks,
                0.34, 22, 5, 0));
        Pose rim = Pose.of(0, 0.07, 0, Turn.floor(), 0.6 * 2 / 0.86);
        out.add(Sprite.fx(full ? "shock" : "ring").tint(Tint.hot(p)).rank(0).from(rim.scaled(0.3)).recolor(full ? Tint.hot(p) : Tint.of(p)).to(rim, 2).hold(5).recolor(Tint.cool(p)).gone(3));
        return out;
    }

    /**
     * 얼음 감옥's moment (origin: the caster's feet): the cold bursts out: a white star, a ring of great icicles
     * erupting round the caster, the floor frozen in a star of frost, a heavy ring of ice racing out to the reach r. 19 sprites.
     */
    static List<Sprite> prison(Palette p, double r, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r + 0.5, 6));
        out.add(Looks.flash(p, new V(0, 1, 0), 4.2, 2));
        out.addAll(StageKitA.sprout("icicle", StageKitA.O, 1.5, 9, 1.9, 32, 9, seed));
        Pose frost = Pose.of(0, 0.04, 0, Turn.floor(), r * 1.1);
        out.add(Sprite.fx("crack").tint(Tint.hot(p)).rank(1).from(frost.scaled(0.2)).to(frost, 3).recolor(Tint.of(p)).hold(10).recolor(Tint.cool(p)).hold(8).gone(4));
        out.add(Looks.lines(p, new V(0, 0.14, 0), Turn.floor(), r * 0.6, r * 2.1, 6));
        out.add(Looks.ring("ring", p, new V(0, 1.2, 0), Turn.floor(), 0.5, r * 0.8, 6).at(1).rank(2));
        out.add(Looks.burst(p, new V(0, 0.1, 0), Turn.floor(), 4.4, 2));
        return out;
    }

    /**
     * A caged body (origin: its feet) for hold ticks: a column of cold slamming up through it, and great crystals of
     * ice bursting out of the floor round its cage, leaning out, standing until it breaks. 9 sprites.
     */
    static List<Sprite> cage(Palette p, int hold, long seed) {
        List<Sprite> out = new ArrayList<>();
        Pose col = Pose.of(0, 1.6, 0, Turn.none(), 2.3, 3.4, 2.3);
        out.add(Sprite.fx("pillar").tint(Tint.hot(p)).rank(0).from(col.scaled(1.2, 0.1, 1.2).at(0, 0.2, 0)).to(col, 2).recolor(Tint.of(p)).hold(2)
                .recolor(Tint.cool(p)).to(col.scaled(0.2, 1.15, 0.2).turned(Turn.y(50)), 3));
        out.addAll(StageKitA.sprout("icicle", StageKitA.O, 1.55, 6, 2.3, 24, Math.max(1, hold - 4), seed));
        out.add(Looks.ring("shock", p, new V(0, 0.07, 0), Turn.floor(), 0.4, 2.3, 4).rank(1));
        out.add(Looks.flash(p, new V(0, 2.9, 0), 2.2, 1).at(2).rank(2));
        return out;
    }

    /**
     * A cage breaks (origin: the body's middle; drop: the floor under it): a white flash, a jagged star, spikes of
     * light, ice thrown wide, a ring over the floor. About 20 sprites.
     */
    static List<Sprite> shatter(Palette p, double drop, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, StageKitA.O, 3.8, 1));
        out.add(Looks.burst(p, StageKitA.O, Turn.none(), 3.4, 1).camera());
        out.add(Looks.glow(Tint.hot(p), StageKitA.O, 2.6, 1, 1, 3).rank(1));
        out.addAll(Looks.spikes(p, StageKitA.O, 6, 2.1, 0.36, seed));
        out.addAll(splinters(p, StageKitA.O, 8, 0.3, seed + 1));
        out.add(Looks.ring("shock", p, new V(0, -drop + 0.07, 0), Turn.floor(), 0.4, 2.6, 5).rank(0));
        out.add(Looks.lines(p, new V(0, -drop + 0.12, 0), Turn.floor(), 2.0, 5.5, 4));
        return out;
    }
}
