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

/** 분신술사's looks (pure sprite timelines: previewed by StageLooksATest). Its image: a standing pane of mirror glass, and that glass breaking. */
final class CloneLooks {

    private CloneLooks() {}

    private static final Material GLASS = Material.LIGHT_BLUE_STAINED_GLASS;

    /** Mirror shards (the pack's) thrown out of at. */
    private static List<Sprite> shards(Palette p, V at, int n, double speed, long seed) {
        List<Sprite> out = StageKitA.scatter(i -> StageKitA.prop(i % 2 == 0 ? "clone_shard" : "mirror_shard"), at, n - n / 3, speed, 1.6, 9, seed);
        out.addAll(StageKitA.scatter(i -> Sprite.fx("shard").tint(Tint.hot(p)), at, n / 3, speed * 1.2, 0.8, 8, seed + 7));
        return out;
    }

    /**
     * A pane of mirror glass standing at to (its foot), facing yaw degrees: it slides there from from (thin, like a
     * card turned edge on), stands a moment with a glint running down it, and breaks: the clone is behind it.
     * 5 sprites + the shards.
     */
    private static List<Sprite> pane(Palette p, V from, V to, double yaw, int slide, int stand, int at, long seed) {
        List<Sprite> out = new ArrayList<>();
        Quaternionf q = Turn.y(yaw);
        Pose thin = Pose.of(from.up(1.05), Turn.of(q, Turn.y(80)), 0.5, 1.6, 0.05), full = Pose.of(to.up(1.05), q, 1.15, 2.1, 0.06);
        out.add(Sprite.block(GLASS).rank(0).at(at).from(thin).to(full, slide).hold(stand).to(full.scaled(1.25, 1.12, 1), 1).gone(1));
        // its bright rim and the glint
        for (int side = -1; side <= 1; side += 2) {
            Pose edge = Pose.of(to.add(Turn.apply(q, new V(side * 0.58, 1.05, 0))), q, 0.22, 2.5, 0.22);
            out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(1).at(at + slide).from(edge.scaled(1, 0.2, 1)).to(edge, 1).hold(Math.max(1, stand - 1)).gone(1));
        }
        Pose glint = Pose.of(to.up(1.9), Turn.of(q, Turn.z(35)), 0.35, 1.9, 0.35);
        out.add(Sprite.fx("lance").tint(Tint.WHITE).rank(1).at(at + slide).from(glint.scaled(1, 0.3, 1)).to(glint.at(to.up(1.05)), 2).to(glint.at(to.up(0.3)).scaled(0.2, 0.6, 0.2), 2));
        int br = at + slide + stand;
        out.add(Looks.flash(p, to.up(1.1), 2.6, 1).at(br));
        out.add(Looks.burst(p, to.up(1.1), q, 2.4, 1).rank(1).at(br));
        out.add(Looks.ring("ring", p, to.up(0.08), Turn.floor(), 0.3, 1.5, 4).rank(1).at(br));
        out.addAll(Sprite.delayed(shards(p, to.up(1.1), 6, 0.2, seed), br));
        return out;
    }

    /**
     * 거울 분신 (origin: the caster's feet, upright, +z the way they face; to: where the clone stands, relative): a pane
     * of mirror slides out of the caster to the clone's place, stands, glints, and shatters off the clone. 16 sprites.
     */
    static List<Sprite> split(Palette p, V to, long seed) {
        List<Sprite> out = new ArrayList<>(pane(p, StageKitA.O, to, 0, 3, 3, 0, seed));
        out.add(Looks.flash(p, new V(0, 1.1, 0), 1.8, 1));
        out.add(Looks.ring("ring", p, new V(0, 0.08, 0), Turn.floor(), 0.3, 1.2, 3).rank(2));
        return out;
    }

    /**
     * A clone struck (origin: its middle; drop: the floor under it): it breaks like a mirror: a white flash, a jagged
     * burst, shards of glass thrown wide, spikes of light, a heavy ring of glass racing over the floor to r. About 26 sprites.
     */
    static List<Sprite> shatter(Palette p, double r, double drop, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, StageKitA.O, 3.4, 1));
        out.add(Looks.burst(p, StageKitA.O, Turn.none(), 3.0, 1).camera());
        Pose pane = Pose.of(StageKitA.O, Turn.none(), 1.1, 2.0, 0.06);
        out.add(Sprite.block(GLASS).rank(0).from(pane).to(pane.scaled(1.5, 1.3, 1), 1).gone(1));
        out.addAll(Looks.spikes(p, StageKitA.O, 7, 2.0, 0.34, seed));
        out.addAll(shards(p, StageKitA.O, 10, 0.3, seed + 1));
        V floor = new V(0, -drop + 0.07, 0);
        out.add(Looks.ring("shock", p, floor, Turn.floor(), r * 0.2, r, 5).rank(0).at(1));
        out.add(Looks.ring("ring", p, floor.up(0.04), Turn.floor(), r * 0.1, r * 0.7, 6).rank(1).at(2));
        out.add(Looks.lines(p, floor.up(0.06), Turn.floor(), r * 0.8, r * 2.2, 5).at(1));
        Pose crack = Pose.of(floor.up(-0.03), Turn.floor(), r * 1.3);
        out.add(Sprite.fx("crack").tint(Tint.hot(p)).rank(2).at(1).from(crack.scaled(0.3)).to(crack, 2).recolor(Tint.cool(p)).hold(8).gone(3));
        return out;
    }

    /**
     * 거울 미궁 (origin: the caster's feet, level with the world; spots: where the clones stand, relative): a burst of
     * light, a ring of glass racing out to the clones, and a pane of mirror flying out to each place, standing there
     * and breaking off its clone one after another. About 16 a clone.
     */
    static List<Sprite> maze(Palette p, List<V> spots, double d, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, new V(0, 1, 0), 4.0, 2));
        out.add(Looks.burst(p, new V(0, 0.12, 0), Turn.floor(), 3.4, 1));
        out.addAll(Looks.shockwave(p, d + 0.6, 5));
        out.add(Looks.lines(p, new V(0, 0.15, 0), Turn.floor(), d * 0.8, d * 2.3, 5));
        for (int i = 0; i < spots.size(); i++) {
            V to = spots.get(i);
            double yaw = to.flat().len() < 0.3 ? 0 : Math.toDegrees(Math.atan2(to.x(), to.z()));
            out.addAll(pane(p, StageKitA.O, to, yaw, to.flat().len() < 0.3 ? 1 : 3, 2 + 2 * i, 0, seed + i));
            if (to.flat().len() >= 0.3) out.add(StageKitA.line(p, new V(0, 1.05, 0), to.up(1.05), 0.4, 1).rank(1));
        }
        return out;
    }

    /** Now and then while clones are out (origin: a body's chest): a glint, the same on the real one and on every clone. */
    static List<Sprite> shimmer(Palette p, long seed) {
        java.util.Random rnd = new java.util.Random(seed);
        V at = new V(rnd.nextDouble() - 0.5, rnd.nextDouble() * 0.8 - 0.2, rnd.nextDouble() - 0.5);
        return List.of(Looks.flash(p, at, 0.9, 1));
    }
}
