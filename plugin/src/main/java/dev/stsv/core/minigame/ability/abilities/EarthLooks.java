package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx;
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

/** 대지술사's looks (pure sprite timelines; previewed by StageLooksBTest): stone thrown up out of a floor that cracks and glows amber. */
final class EarthLooks {

    private EarthLooks() {}

    /** Stone with an amber heart. */
    static Tint rock(Palette p) {
        return new Tint(p.core(), Vfx.mix(p.body(), 0x70645A, 0.5), Vfx.mix(p.edge(), 0x30241E, 0.5));
    }

    /** 뿌리내림 (origin: the feet): the ground closing on them, a ring drawn in to the boots. */
    static List<Sprite> rooted(Palette p) {
        Pose a = Pose.of(0, 0.06, 0, Turn.floor(), 2.6), b = Pose.of(0, 0.06, 0, Turn.of(Turn.y(50), Turn.floor()), 1.1);
        return List.of(Sprite.fx("shock").tint(Tint.cool(p)).rank(2).from(a.scaled(1.1)).recolor(Tint.of(p)).to(b, 6).gone(2));
    }

    /** A hit taken, feet dug in (origin: the feet): a ring of grit knocked out, two stones. */
    static List<Sprite> dug(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.rubble(rock(p), v(0, 0, 0), 2, 0.9, 0.22, seed));
        out.add(Looks.ring("shock", p, v(0, 0.06, 0), Turn.floor(), 0.3, 0.9, 3));
        return out;
    }

    /** The fist into the ground (origin: the feet, +z the way of the line): a jagged star and a flash on the floor, a shock ring, the first crack. */
    static List<Sprite> punch(Palette p) {
        V dent = v(0, 0.08, 0.9);
        return List.of(Looks.flash(p, dent.up(0.4), 2.6, 1), Looks.burst(p, dent, Turn.floor(), 3.0, 1),
                Looks.ring("shock", p, dent, Turn.floor(), 0.3, 2.4, 5).rank(1), StageKitB.decal("crack", p, dent.up(-0.03), 0, 3.4, 8));
    }

    /**
     * One spike of the line (origin: the floor where it breaks out, +z along the line): a tall shard of stone with an
     * amber heart thrust up at a lean, a slab of the ground's own block riding up beside it, the floor split open under
     * it; they stand a moment and sink back. 4 sprites.
     */
    static List<Sprite> spike(Palette p, Material ground, int i, long seed) {
        Random r = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        double h = 2.5 + (i % 3) * 0.45 + r.nextDouble() * 0.4, w = 1.25 + r.nextDouble() * 0.3, lean = (i % 2 == 0 ? 1 : -1) * (8 + r.nextDouble() * 10);
        Quaternionf q = Turn.of(Turn.y(r.nextDouble() * 90), Turn.z(lean), Turn.x(-10));
        int stand = 13 + r.nextInt(5);
        Pose up = Pose.of(0, h * 0.42, 0, q, w, h, w), down = Pose.of(0, -h * 0.5, 0, q, w * 0.8, h * 0.6, w * 0.8);
        out.add(Sprite.fx("shard").tint(Tint.hot(p)).rank(0).from(down).to(up.scaled(1, 1.12, 1), 2).recolor(rock(p)).to(up, 1).hold(stand)
                .recolor(Tint.cool(p)).to(down, 6));
        double bw = 0.75 + r.nextDouble() * 0.2, bh = 1.0 + r.nextDouble() * 0.5, side = (i % 2 == 0 ? -1 : 1) * 0.55;
        Quaternionf bq = Turn.of(Turn.y(r.nextDouble() * 360), Turn.x((r.nextDouble() - 0.5) * 30));
        Pose slab = Pose.of(side, bh * 0.3, 0.2, bq, bw, bh, bw), sunk = Pose.of(side, -bh * 0.6, 0.2, bq, bw, bh, bw);
        out.add(Sprite.block(ground).rank(1).from(sunk).to(slab, 2).hold(stand + 2).to(sunk, 6));
        out.add(Looks.ring("shock", p, v(0, 0.07, 0), Turn.floor(), 0.25, 1.15, 3).rank(2));
        if (i % 2 == 0) out.add(StageKitB.decal("crack", p, v(0, 0.04, 0), r.nextDouble() * 360, 2.4, 6).rank(1));
        else out.addAll(Looks.rubble(rock(p), v(0, 0, 0), 1, 1.1, 0.3, seed + 3));
        return out;
    }

    /**
     * A heave of the quake (origin: the caster's feet), radius r: the floor's wave rolling out to the edge, the ground
     * cracked open in the middle and all round, blocks of it jumping; the last heave throws a ring of stone crests and
     * shards up out of the cracks.
     */
    static List<Sprite> quake(Palette p, double r, boolean last, Material ground, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.ring("shock", p, v(0, 0.07, 0), Turn.floor(), r * 0.12, r, 8).rank(0));
        out.add(Looks.ring("ring", p, v(0, 0.1, 0), Turn.floor(), r * 0.1, r * 0.7, 9).at(1).rank(1));
        out.add(Looks.flash(p, v(0, 0.5, 0), last ? 4.2 : 3.0, 1));
        out.add(StageKitB.decal("crack", p, v(0, 0.04, 0), rnd.nextDouble() * 360, r * 0.9, last ? 12 : 8).rank(0));
        int cracks = 5;
        for (int k = 0; k < cracks; k++) {
            double a = Math.PI * 2 * (k + rnd.nextDouble() * 0.5) / cracks, d = r * (0.5 + 0.2 * rnd.nextDouble());
            out.add(StageKitB.decal("crack", p, v(Math.cos(a) * d, 0.04, Math.sin(a) * d), rnd.nextDouble() * 360, r * 0.55, last ? 10 : 6).at(1 + k % 3).rank(1));
        }
        // chunks of the ground jump and fall back
        for (int k = 0; k < (last ? 9 : 7); k++) {
            double a = rnd.nextDouble() * 6.283, d = 1 + rnd.nextDouble() * (r - 1.5), s = 0.45 + rnd.nextDouble() * 0.35, up = 0.8 + rnd.nextDouble() * (last ? 1.6 : 0.9);
            Quaternionf q = new Quaternionf().rotateXYZ(rnd.nextFloat(), rnd.nextFloat() * 3, rnd.nextFloat());
            Pose low = Pose.of(Math.cos(a) * d, -s * 0.5, Math.sin(a) * d, q, s);
            out.add(Sprite.block(ground).rank(2).at(k % 3).from(low).ease(low.moved(0, up + s * 0.5, 0).turned(Turn.x(40)), 5).to(low.turned(Turn.x(70)), 6));
        }
        if (last) {
            // the ring of stone thrown up: crests standing in a circle, shards between them and the middle
            int n = 9;
            for (int k = 0; k < n; k++) {
                double a = Math.PI * 2 * k / n, d = r * 0.78, hgt = 2.2 + (k % 3) * 0.5, wid = 3.3;
                Quaternionf q = Turn.y(90 - Math.toDegrees(a));
                Pose full = Pose.of(Math.cos(a) * d, hgt * 0.5, Math.sin(a) * d, q, wid, hgt, 1), flat = Pose.of(Math.cos(a) * d, 0.05, Math.sin(a) * d, q, wid * 0.7, 0.1, 1);
                out.add(Sprite.fx("crest").tint(Tint.hot(p)).rank(k % 2).at(2 + k % 2).from(flat).to(full.scaled(1, 1.15, 1), 2).recolor(rock(p)).to(full, 2).hold(7)
                        .recolor(Tint.cool(p)).to(flat, 5));
            }
            for (int k = 0; k < 7; k++) {
                double a = k * 2.4 + 0.5, d = r * (0.2 + 0.4 * rnd.nextDouble()), h = 2.2 + rnd.nextDouble() * 1.4;
                Quaternionf q = Turn.of(Turn.y(rnd.nextDouble() * 90), Turn.z((rnd.nextDouble() - 0.5) * 34));
                Pose up = Pose.of(Math.cos(a) * d, h * 0.42, Math.sin(a) * d, q, 1.2, h, 1.2), down = up.moved(0, -h * 0.9, 0).scaled(0.8, 0.5, 0.8);
                out.add(Sprite.fx("shard").tint(Tint.hot(p)).rank(1).at(1 + k % 3).from(down).to(up, 2).recolor(rock(p)).hold(9).recolor(Tint.cool(p)).to(down, 5));
            }
        }
        out.addAll(Looks.smoke(Tint.DUST, v(0, 0.5, 0), last ? 5 : 3, r * 0.9, 1.6, 3, seed + 5));
        return out;
    }
}
