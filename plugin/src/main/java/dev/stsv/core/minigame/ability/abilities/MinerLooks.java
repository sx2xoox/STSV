package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.Tint;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;

import static dev.stsv.core.minigame.ability.abilities.StageKitB.v;

/** 광부's looks (pure sprite timelines; previewed by StageLooksBTest): lamp-yellow sparks off iron wheels, rock coming down in dust. */
final class MinerLooks {

    private MinerLooks() {}

    /** Rock dust lit by the lamp. */
    static Tint dust(Palette p) {
        return new Tint(p.core(), Vfx.mix(p.body(), 0x9E8A6D, 0.6), Vfx.mix(p.edge(), 0x5A5048, 0.5));
    }

    /** 갱도 감각 through a guard (origin: the middle of the one hit): a lamp-yellow crack split across them, a star, sparks thrown out of it. */
    static List<Sprite> pierce(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>();
        Pose crack = Pose.of(0, 0, 0, Turn.z(seed * 47 % 360), 2.6);
        out.add(Sprite.fx("crack").tint(Tint.hot(p)).camera().lift(0.3).rank(0).from(crack.scaled(0.3)).to(crack, 1).recolor(Tint.of(p)).hold(4).recolor(Tint.cool(p)).to(crack.scaled(1.1), 2).gone(2));
        out.add(Looks.burst(p, v(0, 0, 0), Turn.none(), 1.6, 1).camera().rank(1));
        out.addAll(Looks.spikes(p, v(0, 0, 0), 4, 1.2, 0.3, seed));
        return out;
    }

    /** The shove (origin: under the cart, +z its way): a ring of air off its back, lines, dust. */
    static List<Sprite> shove(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.ring("shock", p, v(0, 0.6, -0.7), Turn.none(), 0.3, 1.4, 4).rank(0));
        out.add(Looks.lines(p, v(0, 0.6, -0.4), Turn.none(), 1.4, 3.6, 3));
        out.addAll(Looks.smoke(Tint.DUST, v(0, 0.3, -0.8), 2, 0.6, 0.9, 0, seed));
        return out;
    }

    /**
     * The cart rolling (rides under it, +z its way) for ticks: a bow wave of dust and light pushed ahead of it, the
     * lantern's glow on its corner with a long streak of light behind, sparks streaming back off both wheels.
     */
    static List<Sprite> roll(Palette p, int ticks) {
        List<Sprite> out = new ArrayList<>();
        Pose bow = Pose.of(0, 0.55, 1.0, Turn.forward(), 2.0, 1.4, 2.0);
        out.add(Looks.pulse(Sprite.fx("bow").tint(Tint.hot(p)).rank(0).from(bow.scaled(0.4)).recolor(Tint.of(p)).to(bow, 2), bow, 1.12, 4, ticks));
        out.add(Looks.pulse(Sprite.fx("glow").tint(Tint.hot(p)).camera().lift(0.2).rank(0), Pose.of(-0.45, 0.9, 0.5, Turn.none(), 1.0), 1.25, 4, ticks));
        Pose beam = Pose.of(-0.45, 0.9, -1.4, Turn.forward(), 0.5, 3.6, 0.5);
        out.add(Sprite.fx("streak").tint(Tint.of(p)).rank(1).from(beam.scaled(1, 0.1, 1).at(-0.45, 0.9, 0.3)).to(beam, 3).hold(ticks));
        for (int k = -1; k <= 1; k += 2) {
            Pose a = Pose.of(0.62 * k, 0.22, -1.0, Turn.along(v(0.25 * k, 0.3, 1)), 0.34, 1.8, 0.34), b = Pose.of(0.7 * k, 0.3, -1.4, Turn.along(v(0.3 * k, 0.4, 1)), 0.5, 2.8, 0.5);
            Sprite s = Sprite.fx("streak").tint(Tint.hot(p)).rank(1).from(a.scaled(1, 0.2, 1));
            for (int t = 0; t < ticks; t += 4) s.to(b, 2).to(a, 2);
            out.add(s);
        }
        return out;
    }

    /** Dust left behind a wheel (origin: under the cart). */
    static List<Sprite> puff(long seed) {
        return Looks.smoke(Tint.DUST, v(0, 0.25, 0), 1, 0.5, 0.9, 0, seed);
    }

    /**
     * The cart coming apart (origin: under it, +z its way): hard (into someone): a flash and a jagged star, a ball of
     * lamp fire, a wave over the floor, planks and ore thrown out; soft (out of track): a knock, planks, dust.
     */
    static List<Sprite> wreck(Palette p, boolean hard, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.burst(p, v(0, 0.7, 0.3), Turn.none(), hard ? 3.6 : 1.9, 1).camera().lift(0.2));
        out.addAll(StageKitB.chunks(Material.SPRUCE_PLANKS, v(0, 0.5, 0), hard ? 5 : 4, 2.2, 0.38, seed));
        out.addAll(Looks.smoke(Tint.DUST, v(0, 0.6, 0), 3, 1.0, 1.2, 2, seed + 2));
        if (!hard) {
            out.add(Looks.ring("ring", p, v(0, 0.08, 0), Turn.floor(), 0.3, 1.5, 4));
            return out;
        }
        out.add(Looks.flash(p, v(0, 0.7, 0.3), 4.2, 1));
        Pose ball = Pose.of(0, 0.8, 0.3, Turn.none(), 3.0);
        out.add(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0).from(ball.scaled(0.2)).ease(ball, 3).recolor(Tint.of(p)).hold(2).to(ball.scaled(0.7), 2).gone(2));
        out.add(Looks.ring("shock", p, v(0, 0.07, 0), Turn.floor(), 0.5, 2.7, 5).at(1).rank(0));
        out.add(Looks.lines(p, v(0, 0.7, 0.3), Turn.none(), 2.6, 6.0, 3).camera().at(1));
        out.addAll(Looks.spikes(p, v(0, 0.7, 0.3), 5, 2.0, 0.36, seed + 1));
        out.addAll(StageKitB.chunks(Material.RAW_GOLD_BLOCK, v(0, 0.6, 0), 2, 1.6, 0.3, seed + 3));
        return out;
    }

    /**
     * A rock on its way (origin: its spot on the floor), sky blocks up, landing after fall ticks: its shadow closing
     * on the spot, a ring drawn in round it, and a tail of dust and light torn out behind the falling stone.
     */
    static List<Sprite> falling(Palette p, double r, double sky, int fall) {
        List<Sprite> out = new ArrayList<>();
        Pose shade = Pose.of(0, 0.04, 0, Turn.floor(), r * 2.4);
        out.add(Sprite.fx("scorch").tint(Tint.flat(Vfx.mix(p.edge(), 0x000000, 0.4))).rank(1).from(shade.scaled(0.3)).to(shade, fall).gone(2));
        out.add(Looks.ring("ring", p, v(0, 0.08, 0), Turn.floor(), r * 1.6, r * 0.5, fall).rank(0));
        Pose hi = Pose.of(0, sky + 3.5, 0, Turn.y(45), 1.2, 5.0, 1.2), lo = Pose.of(0, 4.6, 0, Turn.y(45), 1.6, 7.0, 1.6);
        out.add(Sprite.fx("tail").tint(Tint.hot(p)).rank(0).from(hi).to(lo, fall).recolor(Tint.cool(p)).to(lo.moved(0, -3.2, 0).scaled(1.2, 0.1, 1.2), 2));
        return out;
    }

    /**
     * A rock lands (origin: its spot on the floor), radius r: a flash and a ball of lit dust, a heavy wave rolling
     * out over the floor, the floor stove in and cracked, stone thrown up, dust rolling after.
     */
    static List<Sprite> rock(Palette p, double r, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r + 1.2, 6));
        out.add(Looks.flash(p, v(0, 0.8, 0), r * 2.2, 1));
        out.add(Looks.burst(p, v(0, 0.1, 0), Turn.floor(), r * 2.4, 1).rank(0));
        Pose ball = Pose.of(0, 0.9, 0, Turn.none(), r * 2.0);
        out.add(Sprite.fx("puff").tint(dust(p)).camera().rank(1).from(ball.scaled(0.3)).ease(ball, 3).recolor(Tint.DUST).to(ball.scaled(1.15).moved(0, 0.5, 0), 4).gone(3));
        Pose crater = Pose.of(0, 0.02, 0, Turn.y(seed * 37 % 360), r * 1.25);
        out.add(Sprite.model("ability_fx_crater").rank(1).from(crater.scaled(0.3, 1, 0.3)).to(crater, 2).hold(16).to(crater.scaled(1, 0.05, 1), 5));
        out.add(StageKitB.decal("crack", p, v(0, 0.05, 0), seed * 53 % 360, r * 2.2, 8));
        out.addAll(StageKitB.chunks(Material.COBBLESTONE, v(0, 0.2, 0), 4, r * 1.5, 0.42, seed));
        out.addAll(Looks.spikes(p, v(0, 0.5, 0), 4, r * 1.2, 0.36, seed + 1));
        out.addAll(Looks.smoke(Tint.DUST, v(0, 0.6, 0), 3, r, r * 0.8, 3, seed + 2));
        return out;
    }
}
