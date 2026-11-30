package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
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
 * 용소환사's skills as stage sprites (pure). The whelp and the great dragon are the ability's own models; these are
 * what comes out of them: the breath (a rolling cone of green-gold fire that turns with the summoner's aim), the roar
 * that goes before the great one's, fire catching on whoever stands in it, and the scales flaring when a shot glances off.
 */
final class DragonLooks {

    private DragonLooks() {}

    /** Dragon fire: white-gold at its heart, gold, rimmed in the dragon's green and going green as it cools. */
    static Palette fire(Palette p) {
        return new Palette(0xFFFBE0, Vfx.mix(p.body(), 0xFFD23A, 0.88), p.body());
    }

    /** The breath (rides on the mouth, +z the aim) for ticks: len long, the cone that hurts half radians either side. */
    static List<Sprite> breath(Palette p, double len, double half, int ticks, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.breath(fire(p), len, len * Math.tan(half) * 0.85, ticks, seed));
        out.add(Looks.ring("shock", p, v(0, 0, 0.5), Turn.none(), 0.15, 0.9 + len * 0.05, 4).rank(1));
        return out;
    }

    /** The great dragon comes roaring (origin: its mouth, +z the aim): rings of sound thrown ahead of the fire, lines off its jaws. */
    static List<Sprite> roar(Palette p) {
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < 3; i++) out.add(Looks.ring("shock", p, v(0, 0, 1.0 + 2.2 * i), Turn.none(), 0.4, 2.2 + 1.3 * i, 5).at(i * 2).rank(i == 0 ? 0 : 1));
        out.add(Looks.lines(p, v(0, 0, 0.4), Turn.none(), 2.0, 6.0, 5).rank(1));
        out.add(Looks.flash(p, v(0, 0, 0.2), 3.6, 2));
        return out;
    }

    /** The beat of its wings as it comes (origin: the summoner's feet): the air thrown down and out. */
    static List<Sprite> downbeat(Palette p) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, 4, 5));
        out.addAll(Looks.smoke(Tint.DUST, v(0, 0.4, 0), 4, 2.6, 1.6, 1, 2));
        return out;
    }

    /** Someone caught in the fire (origin: their middle): it catches on them. */
    static List<Sprite> scorch(Palette p, long seed) {
        Random rnd = new Random(seed);
        Quaternionf q = Turn.y(rnd.nextInt(8) * 22.5);
        Palette f = fire(p);
        return List.of(Looks.flash(f, v(0, 0, 0), 1.7, 0),
                Sprite.fx("flame").tint(Tint.hot(f)).rank(1).from(Pose.of(0, -0.5, 0, q, 1.2, 0.3, 1.2)).to(Pose.of(0, 0.2, 0, q, 1.4, 2.0, 1.4), 2)
                        .recolor(Tint.of(p)).to(Pose.of(0, 0.5, 0, q, 1.0, 2.6, 1.0), 3).recolor(Tint.cool(p)).to(Pose.of(0, 1.1, 0, q, 0.2, 1.6, 0.2), 3));
    }

    /** 용비늘 (origin: the summoner's middle): a shell of green light round the body for a blink, a ring off it. */
    static List<Sprite> scales(Palette p) {
        Pose shell = Pose.of(0, 0, 0, Turn.none(), 2.5);
        return List.of(Sprite.fx("shell").tint(Tint.hot(p)).camera().rank(0).from(shell.scaled(0.7)).to(shell, 1).recolor(Tint.of(p)).hold(3).recolor(Tint.cool(p)).to(shell.scaled(1.2), 2),
                Looks.ring("ring", p, v(0, 0, 0), Turn.none(), 0.6, 1.6, 4).camera().lift(0.1).rank(1));
    }
}
