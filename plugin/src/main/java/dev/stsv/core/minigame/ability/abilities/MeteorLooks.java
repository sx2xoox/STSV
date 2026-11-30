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
import java.util.Random;

import static dev.stsv.core.minigame.ability.abilities.StageKitC.v;

/**
 * 유성술사's skills as stage sprites (pure). Its sign is the star: the falling rock (the pack's ability_fx_meteor) comes
 * down a slanting line of fire onto a thin ring, and where it lands a star of light is stamped on the floor under the
 * burst; marks are threads of star-light and a star that bursts.
 */
final class MeteorLooks {

    private MeteorLooks() {}

    static final String ROCK = "ability_fx_meteor";

    /** The staff calls the sky (origin: its tip): a star flares on it, n streaks of light shoot up off it. */
    static List<Sprite> call(Palette p, int n) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, v(0, 0, 0), n > 4 ? 2.6 : 1.7, 2));
        Random rnd = new Random(n);
        for (int i = 0; i < n; i++) {
            V top = v(rnd.nextGaussian() * 0.7, 6 + rnd.nextDouble() * 2, rnd.nextGaussian() * 0.7);
            Quaternionf q = Turn.along(top);
            out.add(Sprite.fx("streak").tint(i % 2 == 0 ? Tint.hot(p) : Tint.of(p)).rank(1 + i / 4).at(i / 2)
                    .from(Pose.of(top.mul(0.05), q, 0.3, 0.6, 0.3)).to(Pose.of(top.mul(0.45), q, 0.4, 3.2, 0.4), 3).to(Pose.of(top, q, 0.1, 1.2, 0.1), 3));
        }
        return out;
    }

    /**
     * A star falls (origin: where it lands; offset: where it starts from there) over ticks and bursts over radius r: the
     * warning ring on the floor closing under it, the rock on a line of fire, then the burst with a star of light
     * stamped on the floor. big: 대유성 (rings torn in the air along its way, a pillar of light after it, more of everything).
     */
    static List<Sprite> star(Palette p, V offset, double r, int ticks, boolean big) {
        List<Sprite> out = new ArrayList<>();
        // the warning: the ring of where it will hurt, a star drawn inside it as it comes
        Pose ring = StageKitC.flat(v(0, 0.07, 0), r * 2 / 0.86, 0);
        out.add(Sprite.fx("ring").tint(Tint.of(p)).rank(0).from(ring.scaled(1.25)).to(ring, 2).hold(Math.max(1, ticks - 2)).recolor(Tint.hot(p)).to(ring.scaled(1.08), 2).gone(2));
        Pose mark = StageKitC.flat(v(0, 0.05, 0), r * 1.5, 0);
        out.add(Sprite.fx("star").tint(Tint.cool(p)).rank(1).from(mark.scaled(0.1)).to(StageKitC.flat(v(0, 0.05, 0), r * 1.5, 50), ticks).gone(1));
        // the fall
        double size = big ? 2.0 : 1.2;
        out.addAll(Looks.meteor(p, offset, ticks, size));
        Quaternionf q = Turn.yTo(offset);
        out.add(Sprite.model(ROCK).rank(0).from(Pose.of(offset, q, big ? 4 : 2.2)).to(Pose.of(offset.norm().mul(0.6).up(0.4), q, big ? 4 : 2.2), Math.max(1, ticks - 1)).gone(1));
        if (big) for (int i = 0; i < 3; i++) {
            V c = offset.mul(0.75 - 0.25 * i);
            int at = Math.max(0, (int) (ticks * (0.25 + 0.25 * i)) - 1);
            out.add(Looks.ring("shock", p, c, Turn.zTo(offset), 0.5, 3.4 - 0.5 * i, 5).rank(1).at(at));
        }
        out.addAll(Sprite.delayed(impact(p, r, big), ticks));
        return out;
    }

    /**
     * The star lands (origin: the floor under it): a white flash and a ball of star-light, a dome of it thrown up over
     * the floor, a great star stamped on the ground, rays, chips of the floor, glints (no smoke: this is light, not fire).
     */
    static List<Sprite> impact(Palette p, double r, boolean big) {
        List<Sprite> land = new ArrayList<>();
        double h = big ? 0.9 : 0.5, blast = big ? 3.4 : 1.9;
        V c = v(0, h, 0), g = v(0, 0.06, 0);
        land.add(Looks.flash(p, c, blast * 2.8, 1));
        Pose orb = Pose.of(c, Turn.none(), blast * 1.8);
        land.add(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0).from(orb.scaled(0.2)).ease(orb, 3).recolor(Tint.of(p)).hold(2).to(orb.scaled(0.7), 2).gone(2));
        double w = r * 1.7 / 0.9, hgt = r * 0.75;
        Pose dome = Pose.of(0, hgt / 2, 0, Turn.none(), w, hgt, w);
        land.add(Sprite.fx("dome").tint(Tint.hot(p)).facing(Sprite.Facing.UPRIGHT).rank(1).at(1).from(Pose.of(0, hgt * 0.1, 0, Turn.none(), w * 0.3, hgt * 0.2, w * 0.3))
                .recolor(Tint.of(p)).ease(dome, 4).recolor(Tint.cool(p)).to(dome.scaled(1.1, 0.15, 1.1).at(0, hgt * 0.08, 0), 3));
        Pose stamp = StageKitC.flat(g, r * 2.7, 20);
        land.add(Sprite.fx("star").tint(Tint.hot(p)).rank(0).from(stamp.scaled(0.25)).to(stamp, 2).recolor(Tint.of(p)).to(StageKitC.flat(g, r * 2.7, 32), 6)
                .recolor(Tint.cool(p)).to(StageKitC.flat(g, r * 1.4, 50), 5).gone(2));
        land.add(Looks.ring("shock", p, g.up(0.04), Turn.floor(), r * 0.3, r + 0.6, big ? 7 : 5).rank(0).at(1));
        land.addAll(Looks.spikes(p, c, big ? 10 : 8, blast * 1.5, 0.3 + blast * 0.1, 9));
        land.addAll(Looks.rubble(new Tint(p.core(), Vfx.mix(p.body(), 0x8A7F8C, 0.5), 0), g, big ? 8 : 5, r * 1.1, big ? 0.4 : 0.3, 5));
        land.addAll(StageKitC.twinkle(p, c.up(1.2), big ? 10 : 5, r * 0.8, big ? 1.5 : 1.0, 2, 4));
        if (big) {
            land.addAll(Sprite.delayed(Looks.pillar(p, 1.5, 9, 6), 1));
            land.add(Looks.ring("ring", p, g.up(0.1), Turn.floor(), r * 0.2, r * 0.8, 9).rank(1).at(3));
        }
        return land;
    }

    /** A mark lands (origin: the staff's tip; to: the star over their head from it): a thread of star-light, a ring where it ties on. */
    static List<Sprite> mark(Palette p, V to, int stacks) {
        return List.of(StageKitC.thread(p, v(0, 0, 0), to, 0.25 + 0.1 * stacks, 2), Looks.flash(p, to, 0.9 + 0.3 * stacks, 1).at(1),
                Looks.ring("ring", p, to, Turn.none(), 0.15, 0.5 + 0.15 * stacks, 3).camera().at(1).rank(1));
    }

    /** The star over a head bursts (origin: it; h: how far below it their middle is): a nova, a blade of light down into the body. */
    static List<Sprite> nova(Palette p, double h) {
        List<Sprite> out = new ArrayList<>();
        Pose big = Pose.of(0, 0, 0, Turn.none(), 3.4);
        out.add(Sprite.fx("star").tint(Tint.hot(p)).camera().lift(0.2).rank(0).from(big.scaled(0.15)).to(big, 2).recolor(Tint.of(p)).to(big.turned(Turn.z(40)).scaled(0.8), 3)
                .recolor(Tint.cool(p)).to(big.turned(Turn.z(90)).scaled(0.1), 3));
        out.add(Looks.lines(p, v(0, 0, 0), Turn.none(), 1.6, 4.4, 4).camera().rank(0));
        out.add(Looks.ring("shock", p, v(0, 0, 0), Turn.none(), 0.3, 1.9, 4).camera().lift(-0.1).rank(1));
        Quaternionf down = Turn.of(Turn.x(180), Turn.y(45));
        out.add(Sprite.fx("lance").tint(Tint.hot(p)).rank(0).at(2).from(Pose.of(0, -0.2, 0, down, 0.5, 0.6, 0.5)).to(Pose.of(0, -h * 0.6, 0, down, 0.9, h * 1.5, 0.9), 2)
                .recolor(Tint.cool(p)).to(Pose.of(0, -h, 0, down, 0.1, h * 0.8, 0.1), 3));
        out.addAll(Sprite.delayed(StageKitC.hit(p, v(0, -h, 0), 1.1), 3));
        out.addAll(StageKitC.twinkle(p, v(0, 0, 0), 6, 1.3, 0.8, 1, 6));
        return out;
    }

    /** The constellation (origin: one marked head; to: the next from it): a faint line of star-light between them for a moment. */
    static List<Sprite> link(Palette p, V to) {
        Quaternionf q = Turn.along(to);
        Pose line = Pose.of(to.mul(0.5), q, 0.16, to.len(), 0.16);
        return List.of(Sprite.fx("beam").tint(Tint.of(p)).rank(2).from(line.scaled(0.3, 1, 0.3)).to(line, 2).hold(2).to(line.scaled(0.2, 1, 0.2), 3));
    }
}
