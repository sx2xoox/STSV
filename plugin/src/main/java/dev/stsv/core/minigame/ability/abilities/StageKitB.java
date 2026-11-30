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

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Small sprite shapes shared by the looks of courier, wind, shadow, builder, farmer, earth, gravity, guardian and miner
 * (pure, as kit/stage/Looks: each returns timelines in a local frame, x left, y up, z forward).
 */
final class StageKitB {

    private StageKitB() {}

    static V v(double x, double y, double z) {
        return new V(x, y, z);
    }

    /** A dark shade of a palette (ink, deep stone): its body for a core, nearly its edge for a body. */
    static Tint dark(Palette p) {
        return new Tint(p.body(), Vfx.mix(p.body(), p.edge(), 0.72), p.edge());
    }

    /** The palette with its body darkened towards its edge (spikes and rings of ink that still have a bright core). */
    static Palette inkPalette(Palette p) {
        return new Palette(p.core(), Vfx.mix(p.body(), p.edge(), 0.55), p.edge());
    }

    /** A blow landing on a body at a point: the jagged star turned to the camera over a ball of light, speed lines off it. 3 sprites. */
    static List<Sprite> impact(Palette p, V at, double size) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.burst(p, at, Turn.none(), size, 1).camera().lift(0.15));
        out.add(Looks.glow(Tint.hot(p), at, size * 0.75, 1, 1, 3).rank(1).lift(-0.1));
        out.add(Looks.lines(p, at, Turn.none(), size * 0.7, size * 1.9, 3).camera().at(1));
        return out;
    }

    /** Three sparks in orbit round c (one display), r from it, the orbit tilted, for ticks; it swells in and shrinks away. */
    static Sprite orbit(Tint t, V c, double r, double tilt, double degPerTick, int ticks) {
        Pose o = Pose.of(c, Turn.x(tilt), r / 0.39);
        return Looks.spin(Sprite.fx("orbit").tint(t).rank(1).from(o.scaled(0.3, 1, 0.3)), o, 'y', degPerTick, 4, Math.max(1, ticks - 3)).gone(3);
    }

    /** Real blocks thrown up from a point on the floor on arcs outwards (planks, stone, the ground's own block). */
    static List<Sprite> chunks(Material m, V at, int n, double reach, double size, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + rnd.nextDouble() * 0.7) / n, sp = reach * (0.5 + 0.7 * rnd.nextDouble());
            int ticks = 9 + rnd.nextInt(5);
            double up = 0.22 + 0.16 * rnd.nextDouble(), g = 2 * up / ticks * 1.05;
            out.add(Looks.toss(Sprite.block(m).rank(2), at.up(0.15), new V(Math.cos(a) * sp / ticks, up, Math.sin(a) * sp / ticks), g, ticks,
                    size * (0.7 + 0.6 * rnd.nextDouble()), rnd));
        }
        return out;
    }

    /** A mark on the floor (crack, scorch, swirl ...): pops out white-hot, glows in the palette for hold ticks, cools and is gone. */
    static Sprite decal(String fx, Palette p, V at, double yaw, double size, int hold) {
        Pose full = Pose.of(at, Turn.of(Turn.y(yaw), Turn.floor()), size);
        return Sprite.fx(fx).tint(Tint.hot(p)).rank(2).from(full.scaled(0.3)).to(full, 2).recolor(Tint.of(p)).hold(hold)
                .recolor(Tint.cool(p)).hold(Math.max(1, hold / 2)).gone(3);
    }

    /** A long sprite (its length along its own y) from a to b, w thick: grows out of a over grow ticks, stands hold ticks, draws back into a. */
    static Sprite limb(String fx, Tint hot, Tint body, Tint cool, V a, V b, double w, int grow, int hold) {
        V d = b.sub(a);
        Pose full = Pose.of(a.lerp(b, 0.5), Turn.along(d), w, d.len(), w), bud = Pose.of(a.lerp(b, 0.06), Turn.along(d), w * 0.5, d.len() * 0.12, w * 0.5);
        return Sprite.fx(fx).tint(hot).from(bud).ease(full, grow).recolor(body).hold(hold).recolor(cool).to(bud.scaled(0.3), 4);
    }

    /** n streaks rising off the floor round the origin within r, to height h, one after another from tick start. */
    static List<Sprite> rising(Tint t, double r, double h, int n, int start, int gap, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = i * 2.4 + rnd.nextDouble(), d = r * Math.sqrt((i + 0.5) / n);
            V from = v(Math.cos(a) * d, 0.15, Math.sin(a) * d);
            Pose m = Pose.of(from, Turn.y(45), 0.26, 0.9, 0.26);
            out.add(Sprite.fx("streak").tint(t).rank(2).at(start + i * gap).from(m.scaled(0.3)).to(m.at(from.up(h * 0.3)), 2).to(m.at(from.up(h)).scaled(1, 1.5, 1), 5).gone(2));
        }
        return out;
    }
}
