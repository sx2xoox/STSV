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

/** 대장장이's looks (pure sprite timelines: previewed by StageLooksATest). Its image: the floor broken open red-hot, and the pack's anvil out of the sky. */
final class SmithLooks {

    private SmithLooks() {}

    /** Steel: the skin's sparks. */
    static final Palette IRON = new Palette(0xFFFFFF, 0xD9DEE8, 0x5C6170);

    private static Tint stone(Palette p) {
        return new Tint(p.core(), Vfx.mix(p.body(), 0x70645A, 0.6), 0x2A2320);
    }

    /** The lift (origin: the hammer's head, held high) for ticks: heat drawn in to it, the head white-hot as it hangs. */
    static List<Sprite> lift(Palette p, int ticks) {
        List<Sprite> out = StageKitA.gather(p, StageKitA.O, Turn.none(), 1.5, ticks);
        for (Sprite s : out) s.camera();
        out.add(Looks.flash(p, StageKitA.O, 2.0, 1).at(Math.max(0, ticks - 2)));
        return out;
    }

    /**
     * 내려찍기 lands (origin: the caster's feet, upright, +z the way of the blow; len: the cone's length, half: half its
     * angle in radians): a white-hot star where the head strikes, three glowing seams ripped out along the floor, and
     * ridge after ridge of broken floor thrown up along the cone, each wider and taller than the last; rubble, dust.
     * About 25 sprites.
     */
    static List<Sprite> slam(Palette p, double len, double half, long seed) {
        List<Sprite> out = new ArrayList<>();
        V hit = new V(0, 0.1, 1.2);
        out.add(Looks.flash(p, hit.up(0.3), 3.4, 1));
        out.add(Looks.burst(p, hit, Turn.floor(), 3.6, 1));
        out.add(Looks.ring("shock", p, hit, Turn.floor(), 0.3, len * 0.7, 4).rank(1).at(1));
        // the seams: jagged, white-hot, cooling to red and staying a while
        for (int k = -1; k <= 1; k++) {
            double a = k * half * 0.75, l = len - 0.6;
            V d = new V(Math.sin(a), 0, Math.cos(a));
            Quaternionf q = Turn.of(Turn.y(Math.toDegrees(a)), Turn.floor());
            Pose full = Pose.of(d.mul(0.7 + l / 2).up(0.05), q, 3.4, l, 1);
            out.add(Sprite.fx(k == 0 ? "bolt_a" : "bolt_b").tint(Tint.hot(p)).rank(k == 0 ? 0 : 1).from(Pose.of(d.mul(0.9).up(0.05), q, 2.0, 0.5, 1)).to(full, 3)
                    .recolor(Tint.of(p)).hold(8).recolor(Tint.cool(p)).to(full.scaled(0.5, 1, 1), 8).gone(3));
        }
        // the ridges marching out
        for (int i = 0; i < 3; i++) {
            double d = len * (i + 1.2) / 3.4, wide = 2 * d * Math.tan(half) * 0.7 + 1.2, high = 1.3 + 0.6 * i;
            for (int side = -1; side <= 1; side += 2) {
                Quaternionf q = Turn.y(side * 24);
                Pose up = Pose.of(side * wide * 0.23, high / 2, d, q, wide * 0.62, high, 1);
                out.add(Sprite.fx("crest").tint(i == 1 ? Tint.hot(p) : stone(p)).rank(i == 2 ? 0 : 1).at(1 + i * 2)
                        .from(up.scaled(0.8, 0.1, 1).moved(0, -high * 0.45, -0.5)).to(up.scaled(1, 1.2, 1).moved(0, high * 0.1, 0), 2).to(up, 1).hold(3)
                        .recolor(stone(p)).to(up.scaled(1.05, 0.1, 1).moved(0, -high * 0.45, 0.3), 4));
            }
        }
        out.addAll(Looks.rubble(stone(p), new V(0, 0, len * 0.55), 6, len * 0.55, 0.36, seed));
        out.addAll(Looks.smoke(Tint.DUST, new V(0, 0.5, len * 0.6), 3, len * 0.5, 1.4, 4, seed + 1));
        return out;
    }

    /** A body struck by the hammer's work (origin: its middle): a jagged star and a ring. */
    static List<Sprite> clang(Palette p, double size) {
        return List.of(Looks.burst(p, StageKitA.O, Turn.none(), 2.2 * size, 1).camera(), Looks.flash(p, StageKitA.O, 1.8 * size, 1),
                Looks.ring("shock", p, StageKitA.O, Turn.none(), 0.2, 1.1 * size, 3).camera().rank(1));
    }

    /** The pack's anvil (1.5 blocks long at size 1), its foot at (x, y, 0). */
    private static Pose anvil(double x, double y, double size, Quaternionf q) {
        return Pose.of(x, y, 0, q, size);
    }

    /**
     * 모루 낙하 (origin: the floor under it, +z the way the caster faces): the anvil appears high up in a flash,
     * hangs there swaying on a thread of iron while its shadow spreads, then drops (warn ticks after it appeared,
     * the last fall of them falling) with a tail of heat, sits in its crater a moment and sinks. 8 sprites.
     */
    static List<Sprite> anvilDrop(Palette p, double r, int warn, int fall) {
        List<Sprite> out = new ArrayList<>();
        double size = r * 1.35 / 1.5, high = 7;
        int hang = Math.max(1, warn - 3 - fall);
        Quaternionf side = Turn.y(90);
        Sprite a = StageKitA.prop("anvil").from(anvil(0, high, size * 0.2, side)).to(anvil(0, high, size * 1.1, side), 2);
        for (int t = 0; t < hang; t += 2) {
            double sway = Math.sin((t / 2 + 1) * 1.4) * 0.14;
            a.to(anvil(sway, high - 0.08 * (t + 2), size, Turn.of(side, Turn.x(sway * 40))), Math.min(2, hang - t));
        }
        a.to(anvil(0, 0, size, side), fall).to(anvil(0, -0.05, size, side).scaled(1.15, 0.8, 1.15), 1).to(anvil(0, 0, size, side), 2).hold(15).to(anvil(0, -size * 0.85, size, side), 10);
        out.add(a);
        out.add(Looks.flash(p, new V(0, high + size * 0.4, 0), size * 3.2, 2));
        out.add(Looks.ring("ring", p, new V(0, high + size * 0.4, 0), Turn.floor(), 0.4, r * 1.2, 5).rank(1));
        // the thread of iron it hangs on, and its shadow
        Pose chain = Pose.of(0, high + size * 0.7 + 6, 0, Turn.none(), 0.16, 12, 0.16);
        out.add(Sprite.fx("beam").tint(Tint.flat(0x9AA0AE)).rank(1).from(chain.scaled(1, 0.1, 1)).to(chain, 2).hold(hang).to(chain.scaled(0.1, 1, 0.1), 2));
        Pose shade = Pose.of(0, 0.05, 0, Turn.floor(), r * 2.0);
        out.add(Sprite.fx("scorch").tint(Tint.flat(0x14100E)).rank(1).from(shade.scaled(0.25)).to(shade, Math.max(1, warn - 1)).hold(20).gone(6));
        // the fall: heat torn off it
        int go = 3 + hang;
        Quaternionf down = Turn.along(new V(0, -1, 0));
        Pose t0 = Pose.of(0, high + size * 1.0, 0, down, size * 0.7, 1.0, size * 0.7), t1 = Pose.of(0, size * 0.7 + 3.4, 0, down, size * 0.8, 6.8, size * 0.8);
        out.add(Sprite.fx("tail").tint(Tint.hot(p)).rank(0).at(go).from(t0).to(t1, fall).recolor(Tint.of(p)).to(t1.scaled(0.1, 1.0, 0.1).moved(0, 1.5, 0), 2));
        Pose s1 = Pose.of(0, 5, 0, Turn.y(45), 0.5, 10, 0.5);
        out.add(Sprite.fx("streak").tint(Tint.hot(p)).rank(1).at(go + 1).from(s1.scaled(1, 0.2, 1).at(0, high, 0)).to(s1, Math.max(1, fall - 1)).to(s1.scaled(0.1, 1, 0.1), 3));
        return out;
    }

    /**
     * The anvil lands (origin: the floor under it; r: its reach): a white flash, a jagged star over the floor, the
     * floor split in a great star of glowing cracks that cool slowly, a crown of sparks, a heavy ring to the reach
     * and a second after it, rubble thrown wide, dust rolling up. About 34 sprites.
     */
    static List<Sprite> anvilLand(Palette p, double r, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.flash(p, new V(0, 0.8, 0), r * 2.2, 2));
        out.add(Looks.burst(p, new V(0, 0.14, 0), Turn.floor(), r * 2.5, 2));
        out.add(Looks.glow(Tint.hot(p), new V(0, 0.8, 0), r * 1.3, 1, 2, 3).rank(1));
        Pose crack = Pose.of(0, 0.04, 0, Turn.of(Turn.y(seed * 37 % 360), Turn.floor()), r * 2.5);
        out.add(Sprite.fx("crack").tint(Tint.hot(p)).rank(0).from(crack.scaled(0.25)).to(crack, 2).recolor(Tint.of(p)).hold(12).recolor(Tint.cool(p)).hold(14).gone(5));
        out.add(Looks.ring("shock", p, new V(0, 0.08, 0), Turn.floor(), r * 0.3, r * 1.5, 6).rank(0));
        out.add(Looks.ring("ring", p, new V(0, 0.12, 0), Turn.floor(), r * 0.2, r * 1.15, 7).rank(1).at(2));
        out.add(Looks.lines(p, new V(0, 0.16, 0), Turn.floor(), r * 1.2, r * 3.4, 5));
        out.addAll(StageKitA.crown("spike", Tint.hot(p), Tint.of(p), StageKitA.O, r * 0.55, 8, 3.2, 0.5, 38, 1, 0));
        out.addAll(Looks.rubble(stone(p), StageKitA.O, 9, r * 1.5, 0.42, seed));
        out.addAll(Looks.smoke(Tint.DUST, new V(0, 0.6, 0), 5, r * 1.1, r * 0.55, 3, seed + 1));
        return out;
    }
}
