package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.Tint;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.bukkit.Material;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

import static dev.stsv.core.minigame.ability.abilities.StageKitB.v;

/** 건축가's looks (pure sprite timelines; previewed by StageLooksBTest): a frame of light the real blocks fill in, a mallet's knock on every row. */
final class BuilderLooks {

    private BuilderLooks() {}

    /** A beam of light lying along x. */
    private static final Quaternionf ALONG = Turn.of(Turn.z(90), Turn.y(45));

    /** 내 땅 (origin: the feet): stepping onto their own ground, a ring knocked out over the floor. */
    static List<Sprite> ground(Palette p) {
        return List.of(Looks.ring("ring", p, v(0, 0.1, 0), Turn.floor(), 0.3, 1.3, 4));
    }

    /** 내 땅 held (rides on the feet) for ticks: sawdust turning slowly round the builder. */
    static List<Sprite> guard(Palette p, int ticks) {
        Pose o = Pose.of(0, 0.75, 0, Turn.x(10), 0.8 / 0.39);
        return List.of(Looks.spin(Sprite.fx("orbit").tint(Tint.of(p)).rank(2).from(o), o, 'y', 18, 5, ticks));
    }

    /** A hit taken on their own ground (origin: the middle of the body): a knock on wood. */
    static List<Sprite> knock(Palette p) {
        return List.of(Looks.burst(p, v(0, 0, 0), Turn.none(), 1.3, 1).camera(), Looks.ring("ring", p, v(0, 0, 0), Turn.none(), 0.3, 0.9, 3).camera().rank(2));
    }

    /**
     * 벽 marked out (origin: the wall's middle on the floor, the wall along x), w wide, h high, a row every gap ticks:
     * a line of light struck across the floor and two posts of it climbing at the ends as the rows go up, a jagged
     * star where the mallet came down, dust along the foot.
     */
    static List<Sprite> frame(Palette p, double w, int h, int gap, long seed) {
        List<Sprite> out = new ArrayList<>();
        Pose line = Pose.of(0, 0.1, 0, ALONG, 0.55, w + 0.4, 0.55);
        int up = h * gap;
        out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(0).from(line.scaled(1, 0.1, 1)).to(line, 2).recolor(Tint.of(p)).hold(up).recolor(Tint.cool(p)).to(line.scaled(0.1, 1, 0.1), 3));
        for (int k = -1; k <= 1; k += 2) {
            double x = k * (w / 2 + 0.22);
            Pose post = Pose.of(x, h / 2.0, 0, Turn.y(45), 0.5, h + 0.2, 0.5), foot = Pose.of(x, 0.15, 0, Turn.y(45), 0.5, 0.3, 0.5);
            out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(0).at(1).from(foot).to(post, up).recolor(Tint.of(p)).hold(3).recolor(Tint.cool(p)).to(post.scaled(0.1, 1, 0.1), 3));
            out.add(Looks.flash(p, v(x, 0.2, 0), 1.5, 1).rank(1));
        }
        out.add(Looks.burst(p, v(0, 0.12, -0.5), Turn.floor(), 2.4, 1).rank(1));
        out.addAll(Looks.smoke(Tint.DUST, v(0, 0.3, 0), 3, w * 0.5, 0.9, 1, seed));
        return out;
    }

    /**
     * A row of the wall gone up (same origin; row from 0): a seam of light along its top edge, the mallet's knock (a
     * star) on it; the last row: the seam flares, a ring and lines burst off the finished wall.
     */
    static List<Sprite> row(Palette p, double w, int row, boolean last) {
        List<Sprite> out = new ArrayList<>();
        double y = row + 1.02;
        Pose seam = Pose.of(0, y, 0, ALONG, last ? 0.7 : 0.4, w + 0.2, last ? 0.7 : 0.4);
        out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(0).from(seam.scaled(1.6, 1, 1.6)).to(seam, 1).recolor(Tint.of(p)).hold(last ? 5 : 2).recolor(Tint.cool(p)).to(seam.scaled(0.08, 1, 0.08), 3));
        double x = (row % 2 == 0 ? -1 : 1) * w * 0.28;
        out.add(Looks.burst(p, v(x, y - 0.4, -0.56), Turn.none(), last ? 2.0 : 1.5, 1).rank(1));
        if (last) {
            out.add(Looks.flash(p, v(0, y, 0), 3.2, 2));
            out.add(Looks.ring("shock", p, v(0, y * 0.5, -0.56), Turn.none(), 0.4, w * 0.55, 4).rank(1));
            out.add(Looks.lines(p, v(0, y * 0.5, -0.6), Turn.none(), w * 0.8, w * 1.7, 3));
        }
        return out;
    }

    /** Something of theirs falling apart (origin: its middle on the floor), about w across and h high: its own blocks thrown down, dust. */
    static List<Sprite> crumble(Material m, double w, double h, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.addAll(StageKitB.chunks(m, v(0, h * 0.6, 0), 5, w * 0.6, 0.42, seed));
        out.addAll(StageKitB.chunks(m, v(0, 0.2, 0), 4, w * 0.75, 0.34, seed + 1));
        out.addAll(Looks.smoke(Tint.DUST, v(0, h * 0.4, 0), 5, w * 0.7, 1.3, 0, seed + 2));
        return out;
    }

    /**
     * 요새 (origin: the cell's middle on the floor), walls h high at 1.5 from it: the slam: a wave of dust racing out,
     * four posts of light shot up the corners as the stone rises, the floor cracked under it, stone chips thrown out;
     * when the top row is on, a square of light snaps shut over it.
     */
    static List<Sprite> fort(Palette p, int h, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, 4.6, 6));
        out.add(Looks.flash(p, v(0, 1.0, 0), 3.6, 1));
        out.add(StageKitB.decal("crack", p, v(0, 0.04, 0), 20, 5.2, 10));
        for (int cx = -1; cx <= 1; cx += 2)
            for (int cz = -1; cz <= 1; cz += 2) {
                Pose foot = Pose.of(cx * 1.55, 0.2, cz * 1.55, Turn.y(45), 1.0, 0.4, 1.0), post = Pose.of(cx * 1.55, (h + 0.5) / 2.0, cz * 1.55, Turn.y(45), 0.75, h + 0.5, 0.75);
                out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(0).at(1).from(foot).to(post, h + 1).recolor(Tint.of(p)).hold(4).recolor(Tint.cool(p)).to(post.scaled(0.1, 1, 0.1), 4));
            }
        // the top closes: four seams of light round the top row
        for (int i = 0; i < 4; i++) {
            Quaternionf q = i < 2 ? ALONG : Turn.forward();
            double x = i < 2 ? 0 : (i == 2 ? 1.55 : -1.55), z = i < 2 ? (i == 0 ? 1.55 : -1.55) : 0;
            Pose seam = Pose.of(x, h + 0.05, z, q, 0.6, 3.5, 0.6);
            out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(1).at(h + 2).from(seam.scaled(1.6, 0.2, 1.6)).to(seam, 2).recolor(Tint.of(p)).hold(4).recolor(Tint.cool(p)).to(seam.scaled(0.08, 1, 0.08), 3));
        }
        out.add(Looks.flash(p, v(0, h + 0.3, 0), 3.0, 2).at(h + 3));
        out.addAll(StageKitB.chunks(Material.STONE_BRICKS, v(0, 0, 0), 6, 3.4, 0.36, seed));
        out.addAll(Looks.smoke(Tint.DUST, v(0, 0.5, 0), 4, 2.6, 1.5, 2, seed + 1));
        return out;
    }
}
