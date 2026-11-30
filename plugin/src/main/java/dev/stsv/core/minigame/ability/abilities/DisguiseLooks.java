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
 * 변장술사's skills as stage sprites (pure): the smoke bomb the disguiser vanishes in (a grinning mask left hanging in
 * it for a blink), the pop out of the prop, the ambush, and the theft of 능력 복사 (a mask torn off the victim flying
 * to the thief in the victim's colour).
 */
final class DisguiseLooks {

    private DisguiseLooks() {}

    static final String MASK = "ability_fx_mask";
    private static final Tint ASH = new Tint(0xFFFFFF, 0xC4C4C8, 0x77777E);

    /** Rolling balls of stage smoke round at: n of them swelling out to spread and lifting, pale (they are lit like the sky). */
    private static List<Sprite> cloud(V at, int n, double spread, double size, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n + rnd.nextDouble(), d = spread * (0.6 + 0.4 * rnd.nextDouble()), s = size * (0.8 + 0.5 * rnd.nextDouble());
            V to = at.add(v(Math.cos(a) * d, 0.3 * rnd.nextDouble(), Math.sin(a) * d));
            Quaternionf roll = Turn.z(rnd.nextDouble() * 360);
            out.add(Sprite.fx("smoke").tint(ASH).camera().rank(i < n / 2 ? 0 : 1).at(i % 2)
                    .from(Pose.of(at, roll, s * 0.3)).ease(Pose.of(to, roll, s), 4).to(Pose.of(to.up(0.5), roll, s * 1.15), 8)
                    .recolor(Tint.SMOKE).to(Pose.of(to.up(1.0), roll, s * 0.3), 5));
        }
        return out;
    }

    /** The mask alone, turned to the camera at at: pops to size, hangs a moment grinning, tilts and is gone. */
    static Sprite mask(V at, double size, int hold) {
        Pose full = Pose.of(at, Turn.none(), size);
        return Sprite.model(MASK).camera().rank(0).lift(1.6).from(full.scaled(0.1)).to(full.scaled(1.25), 2).to(full, 1).hold(hold)
                .to(full.turned(Turn.z(-20)).scaled(1.1), 2).to(full.turned(Turn.z(25)).scaled(0.05).moved(0, 0.5, 0), 3);
    }

    /** Into a prop (origin: the feet): a flash, a ball of smoke rolling out, a ring of dust, the grin hanging in it. */
    static List<Sprite> smokeBomb(Palette p) {
        List<Sprite> out = new ArrayList<>(cloud(v(0, 0.9, 0), 8, 1.5, 2.4, 1));
        out.add(Looks.flash(p, v(0, 1.0, 0), 3.0, 1));
        out.add(Sprite.fx("puff").tint(Tint.hot(p)).camera().rank(0).from(Pose.of(0, 0.9, 0, Turn.none(), 0.6)).to(Pose.of(0, 1.0, 0, Turn.none(), 3.0), 3)
                .recolor(ASH).to(Pose.of(0, 1.3, 0, Turn.z(40), 2.4), 6).gone(4));
        out.add(StageKitC.floor("shock", p, 0.07, 0.3, 2.2, 5).rank(0));
        out.add(mask(v(0, 2.3, 0), 3.0, 5).at(2));
        return out;
    }

    /** Out of the prop (origin: the feet): a pop of smoke, a ring of air off the floor, lines flying up off them. */
    static List<Sprite> pop(Palette p) {
        List<Sprite> out = new ArrayList<>(cloud(v(0, 0.8, 0), 4, 0.9, 1.5, 2));
        out.add(StageKitC.floor("ring", p, 0.08, 0.3, 1.7, 4).rank(0));
        out.add(Looks.lines(p, v(0, 1.0, 0), Turn.none(), 1.2, 3.2, 4).camera().rank(0));
        out.addAll(StageKitC.twinkle(p, v(0, 1.6, 0), 4, 0.8, 0.6, 1, 3));
        return out;
    }

    /** The ambush lands (origin: the victim's middle): a heavy blow, and the grin itself bursting out of it over their head. */
    static List<Sprite> ambush(Palette p) {
        List<Sprite> out = new ArrayList<>(StageKitC.hit(p, 1.7));
        out.add(mask(v(0, 1.3, 0), 3.2, 6).at(1));
        out.add(Looks.glow(Tint.hot(p), v(0, 1.3, 0), 3.6, 2, 6, 3).lift(-0.3).rank(1).at(1));
        out.addAll(cloud(v(0, 0, 0), 3, 0.8, 1.2, 4));
        return out;
    }

    /**
     * The theft (origin: the victim's face; to: the thief's from there): the blow of it on the victim, a mask peeled off
     * them flying to the thief on an arc over fly ticks, a comet of the victim's colour behind it.
     */
    static List<Sprite> steal(Palette theirs, V to, int fly) {
        List<Sprite> out = new ArrayList<>(StageKitC.hit(theirs, 1.3));
        java.util.function.DoubleFunction<V> at = f -> to.mul(f).up(Math.sin(f * Math.PI) * 1.2);
        out.add(Sprite.model(MASK).camera().lift(0.3).rank(0).from(Pose.of(at.apply(0), Turn.none(), 1.2))
                .path(fly, fly / 2, f -> Pose.of(at.apply(f), Turn.z(15 - 30 * f), 1.2 + 1.6 * Math.min(1, f * 3) - 0.7 * f)).gone(3));
        out.add(Sprite.fx("glow").tint(Tint.hot(theirs)).camera().lift(-0.2).rank(0).from(Pose.of(at.apply(0), Turn.none(), 1.0))
                .path(fly, fly / 2, f -> Pose.of(at.apply(f), Turn.none(), 1.0 + 2.6 * Math.min(1, f * 3) - f)).gone(2));
        for (int i = 1; i <= 5; i++) {
            int lag = i;
            out.add(Sprite.fx(i % 2 == 0 ? "star" : "glow").tint(i % 2 == 0 ? Tint.hot(theirs) : Tint.of(theirs)).camera().lift(-0.3).rank(1 + i / 3).at(lag)
                    .from(Pose.of(at.apply(0), Turn.none(), 0.3)).path(fly, fly / 2, f -> Pose.of(at.apply(f), Turn.z(f * 120), 1.5 - 0.2 * lag)).gone(2));
        }
        return out;
    }

    /** The mask reaches the thief (origin: their feet): the stolen colour bursts round them, a column of it, glints. */
    static List<Sprite> worn(Palette theirs) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(theirs, 2.6, 5));
        out.add(Looks.flash(theirs, v(0, 1.4, 0), 3.0, 1));
        Pose col = Pose.of(0, 1.5, 0, Turn.none(), 1.9, 3.2, 1.9);
        out.add(Sprite.fx("pillar").tint(Tint.hot(theirs)).rank(0).from(col.scaled(1.2, 0.1, 1.2).at(0, 0.15, 0)).recolor(Tint.of(theirs)).to(col, 3).to(col.turned(Turn.y(70)), 6)
                .recolor(Tint.cool(theirs)).to(col.turned(Turn.y(110)).scaled(0.15, 1.2, 0.15), 4));
        out.addAll(StageKitC.twinkle(theirs, v(0, 1.8, 0), 6, 1.0, 0.7, 2, 5));
        return out;
    }

    /** A borrowed trick held (rides on the thief's feet) for ticks: sparks of the stolen colour circling the wand hand. */
    static List<Sprite> held(Palette theirs, int ticks) {
        Pose o = Pose.of(0, 1.1, 0, Turn.none(), 0.65 / 0.39);
        return List.of(Looks.spin(Sprite.fx("orbit").tint(Tint.of(theirs)).rank(0).from(o), o, 'y', 360.0 / ticks * 2, 4, ticks));
    }

    /** The stolen skill is spent (origin: the feet): a ring of its colour let go. */
    static List<Sprite> spent(Palette theirs) {
        return List.of(StageKitC.floor("ring", theirs, 1.0, 0.3, 1.5, 4), StageKitC.floor("shock", theirs, 0.08, 0.3, 1.2, 4));
    }
}
