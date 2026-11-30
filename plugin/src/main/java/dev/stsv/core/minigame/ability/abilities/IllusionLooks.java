package dev.stsv.core.minigame.ability.abilities;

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
 * 환영술사's skills as stage sprites (pure), for what everyone sees (what only a fooled viewer sees stays that viewer's
 * own particles: a display cannot be shown to one player's trick alone). Its sign is the afterimage: a pale standing
 * shape of light where a body was. The split throws six of them out in a star; every charging copy drags a row of them
 * and breaks in violet glass (the pack's ability_fx_shard).
 */
final class IllusionLooks {

    private IllusionLooks() {}

    static final String SHARD = "ability_fx_shard";

    /** An afterimage standing on the floor at at (turned to the camera about the upright): appears, slides to to over ticks, thins away. */
    static Sprite ghost(Palette p, V at, V to, int ticks, boolean hot) {
        Pose g = Pose.of(at.up(1.0), Turn.none(), 1.5, 2.2, 1.0);
        return Sprite.fx("wisp").tint(hot ? Tint.hot(p) : Tint.of(p)).facing(Sprite.Facing.UPRIGHT)
                .from(g.scaled(1.3, 0.8, 1)).to(g, 1).to(g.at(to.up(1.0)), ticks).recolor(Tint.cool(p)).to(g.at(to.up(1.0)).scaled(0.4, 1.06, 1), 3).to(g.at(to.up(1.05)).scaled(0.04, 1.12, 1), 2);
    }

    /** The split, and 분신 돌격 (origin: the feet): a ring of lilac air out to r, the body breaking into six afterimages thrown out in a star, glints. */
    static List<Sprite> mirage(Palette p, double r) {
        List<Sprite> out = new ArrayList<>();
        out.add(StageKitC.floor("shock", p, 0.07, 0.3, r, 5).rank(0));
        out.add(StageKitC.floor("ring", p, 1.1, 0.2, r * 0.6, 4).at(1).rank(1));
        out.add(Looks.flash(p, v(0, 1.1, 0), 3.0, 1));
        for (int i = 0; i < 6; i++) {
            double a = Math.PI * 2 * i / 6 + 0.3;
            out.add(ghost(p, v(Math.cos(a) * 0.3, 0, Math.sin(a) * 0.3), v(Math.cos(a) * r * 0.85, 0, Math.sin(a) * r * 0.85), 5 + i % 2, i % 2 == 0).rank(i < 3 ? 0 : 1).at(i % 2));
        }
        out.addAll(StageKitC.twinkle(p, v(0, 1.4, 0), 6, r * 0.5, 0.8, 2, 3));
        return out;
    }

    /** A copy running at a foe (rides on its feet, +z its run) for ticks: afterimages dragged behind it, lines of speed. */
    static List<Sprite> chase(Palette p, int ticks) {
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Pose g = Pose.of(0, 1.0, -0.8 * (i + 1), Turn.none(), 1.5 - 0.2 * i, 2.2 - 0.2 * i, 1);
            Sprite s = Sprite.fx("wisp").tint(i == 0 ? Tint.hot(p) : i == 1 ? Tint.of(p) : Tint.cool(p)).facing(Sprite.Facing.UPRIGHT).rank(i).from(g.scaled(0.3, 1, 1).at(0, 1.0, 0)).to(g, 2);
            out.add(Looks.pulse(s, g, 0.85, 4 + i * 2, Math.max(1, ticks - 3)).to(g.scaled(0.05, 1.1, 1), 3));
        }
        for (int side = -1; side <= 1; side += 2) {
            Pose l = Pose.of(side * 0.5, 1.3 - 0.3 * side, -1.8, Turn.backward(), 0.25, 3.0, 0.25);
            out.add(Sprite.fx("streak").tint(Tint.hot(p)).rank(2).from(l.scaled(1, 0.1, 1).at(side * 0.5, 1.3 - 0.3 * side, -0.2)).to(l, 2).hold(Math.max(1, ticks - 2)).gone(2));
        }
        return out;
    }

    /** A copy bursts on a foe (origin: its middle; floor: that far below): the blow, violet glass flying out of it, a ring over the floor. */
    static List<Sprite> burst(Palette p, double r, double floor) {
        List<Sprite> out = new ArrayList<>(StageKitC.hit(p, 1.7));
        out.add(StageKitC.floor("shock", p, -floor + 0.07, 0.3, r, 4).at(1).rank(0));
        Random rnd = new Random(11);
        for (int i = 0; i < 8; i++) {
            V d = Looks.sphere(i, 8, rnd.nextDouble() * 6.28);
            Quaternionf q = Turn.yTo(d);
            double l = r * (0.7 + 0.4 * rnd.nextDouble());
            out.add(Sprite.fx("shard").tint(i % 3 == 0 ? Tint.hot(p) : Tint.of(p)).rank(1).from(Pose.of(d.mul(0.2), q, 0.5, 0.5, 0.5)).to(Pose.of(d.mul(l * 0.6), q, 0.75, 1.5, 0.75), 2)
                    .to(Pose.of(d.mul(l), q, 0.7, 1.2, 0.7), 3).recolor(Tint.cool(p)).to(Pose.of(d.mul(l * 1.15).up(-0.4), q, 0.15, 0.6, 0.15), 3));
        }
        out.addAll(StageKitC.thrown(SHARD, v(0, 0, 0), 5, 1.8, 0.3, 1.5, 9, 12));
        return out;
    }

    /** A copy gone (origin: its feet): the shape of it thins up into the air, a few glints. */
    static List<Sprite> gone(Palette p) {
        List<Sprite> out = new ArrayList<>();
        out.add(ghost(p, v(0, 0, 0), v(0, 0.5, 0), 3, true).rank(0));
        out.add(StageKitC.floor("ring", p, 0.08, 0.2, 0.9, 4).rank(1));
        out.addAll(StageKitC.twinkle(p, v(0, 1.1, 0), 4, 0.7, 0.6, 1, 13));
        return out;
    }

    /** 흔들림 (origin: where they stood): the air rings where the blow met nothing, an afterimage left reeling. */
    static List<Sprite> slip(Palette p) {
        return List.of(StageKitC.floor("ring", p, 0.08, 0.3, 1.3, 3), ghost(p, v(0, 0, 0), v(0, 0, 0), 2, false).rank(1), Looks.lines(p, v(0, 1.1, 0), Turn.none(), 1.0, 2.6, 3).camera().rank(2));
    }

    /** 흔들림 ready (rides on the feet) for ticks: sparks of lilac circling the waist. */
    static List<Sprite> ready(Palette p, int ticks) {
        Pose o = Pose.of(0, 0.9, 0, Turn.none(), 0.7 / 0.39);
        return List.of(Looks.spin(Sprite.fx("orbit").tint(Tint.of(p)).rank(0).from(o), o, 'y', 120.0 / ticks * 2, 4, ticks));
    }
}
