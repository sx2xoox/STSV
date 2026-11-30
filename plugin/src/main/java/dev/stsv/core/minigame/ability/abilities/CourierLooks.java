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
import java.util.Random;

import static dev.stsv.core.minigame.ability.abilities.StageKitB.v;

/** 택배 기사's looks (pure sprite timelines; previewed by StageLooksBTest): a gold shock cone on the shoulder, a comic-book POW, parcels flying. */
final class CourierLooks {

    private CourierLooks() {}

    static final Material BOX = Material.PACKED_MUD;
    /** A parcel: kraft cardboard with a pale edge of tape. */
    private static final Tint KRAFT = new Tint(0xF4EEDC, 0xC08A4E, 0x6A4520);

    /** 배송 중 at full speed (origin: the feet, +z the way they look): two gold speed lines peeling off the shoulders. */
    static List<Sprite> speed(Palette p) {
        List<Sprite> out = new ArrayList<>();
        for (int k = -1; k <= 1; k += 2) {
            Pose a = Pose.of(0.45 * k, 1.25, -0.4, Turn.backward(), 0.22, 0.6, 0.22), b = Pose.of(0.5 * k, 1.2, -1.3, Turn.backward(), 0.3, 2.0, 0.3);
            out.add(Sprite.fx("streak").tint(k < 0 ? Tint.hot(p) : Tint.of(p)).rank(2).from(a).to(b, 2).recolor(Tint.cool(p)).to(b.moved(0, 0, -0.8).scaled(0.2, 1, 0.2), 3));
        }
        return out;
    }

    /** The second wind (origin: the feet): a ring over the floor. */
    static List<Sprite> rush(Palette p) {
        return List.of(Looks.ring("ring", p, v(0, 0.1, 0), Turn.floor(), 0.3, 1.3, 3), Looks.lines(p, v(0, 0.12, 0), Turn.floor(), 1.2, 3.0, 3));
    }

    /** The push-off (origin: the feet, +z the charge): a ring of air punched out behind the shoulder, lines, the floor's dust kicked back. */
    static List<Sprite> push(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.ring("shock", p, v(0, 1.0, -0.3), Turn.none(), 0.3, 1.5, 4).rank(0));
        out.add(Looks.lines(p, v(0, 1.0, 0.1), Turn.none(), 1.4, 3.8, 3));
        out.addAll(Looks.smoke(Tint.DUST, v(0, 0.3, -0.7), 3, 0.7, 0.9, 0, seed));
        return out;
    }

    /**
     * The charge itself (rides on the courier's feet, +z the charge) for ticks: a shock cone of gold on the leading
     * shoulder, a white heart in it, a long tail of light behind and streaks whipping back past the body.
     */
    static List<Sprite> charge(Palette p, int ticks, boolean express) {
        List<Sprite> out = new ArrayList<>();
        double k = express ? 1.3 : 1;
        Pose bow = Pose.of(0, 1.1, 1.0, Turn.forward(), 2.5 * k, 1.9 * k, 2.5 * k);
        out.add(Sprite.fx("bow").tint(Tint.hot(p)).rank(0).from(bow.scaled(0.4)).to(bow, 1).recolor(Tint.of(p)).to(bow.scaled(1.12, 0.92, 1.12), Math.max(1, ticks / 2))
                .to(bow, Math.max(1, ticks - ticks / 2)).hold(2));
        out.add(Looks.glow(Tint.hot(p), v(0, 1.1, 0.7), 1.5 * k, 1, ticks + 1, 2).rank(0));
        Pose tail = Pose.of(0, 1.1, -2.2, Turn.forward(), 1.3 * k, 5.2, 1.3 * k);
        out.add(Sprite.fx("spear").tint(Tint.of(p)).rank(1).from(tail.scaled(1, 0.15, 1).at(0, 1.1, 0)).to(tail, 3).hold(ticks));
        for (int i = 0; i < 4; i++) {
            double x = (i % 2 == 0 ? 1 : -1) * (0.6 + 0.2 * (i / 2)), y = i < 2 ? 1.7 : 0.5, l = 2.6 + 0.6 * i;
            Pose s = Pose.of(x, y, -l * 0.5, Turn.forward(), 0.26, l, 0.26);
            out.add(Sprite.fx("streak").tint(i % 2 == 0 ? Tint.hot(p) : Tint.of(p)).rank(2).at(i % 2).from(s.scaled(1, 0.2, 1).at(x, y, 0.2)).to(s, 2).hold(ticks));
        }
        return out;
    }

    /** Where the charge went (origin: its start on the floor, +z along it, len long): the line of light it left, thinning away. */
    static List<Sprite> wake(Palette p, double len) {
        List<Sprite> out = new ArrayList<>();
        Pose line = Pose.of(0, 1.1, len * 0.5, Turn.forward(), 0.9, len, 0.9);
        out.add(Sprite.fx("spear").tint(Tint.of(p)).rank(1).from(line).recolor(Tint.cool(p)).to(line.scaled(0.08, 1, 0.08), 5));
        Pose core = Pose.of(0, 1.1, len * 0.5, Turn.forward(), 0.4, len, 0.4);
        out.add(Sprite.fx("beam").tint(Tint.hot(p)).rank(2).from(core).to(core.scaled(0.08, 1, 0.08), 4));
        return out;
    }

    /**
     * The parcel lands (origin: the middle of the one hit, +z the charge): a big gold POW turned to everyone on a
     * jagged star, a shock ring punched through along the charge, lines, and parcels knocked flying.
     */
    static List<Sprite> crash(Palette p, boolean express, long seed) {
        List<Sprite> out = new ArrayList<>();
        double s = express ? 2.3 : 1.6;
        Pose pow = Pose.of(0, 0.35, 0, Turn.z(-10), s);
        out.add(Sprite.model("ability_fx_courier_pow").camera().lift(0.5).rank(0).from(pow.scaled(0.2)).to(pow.scaled(1.3).turned(Turn.z(8)), 2).to(pow, 1).hold(5)
                .to(pow.scaled(1.08).turned(Turn.z(6)), 2).gone(2));
        out.add(Looks.burst(p, v(0, 0.2, 0), Turn.none(), s * 2.3, 3).camera().lift(-0.3));
        out.add(Looks.flash(p, v(0, 0.2, 0), s * 2.6, 1).lift(0.2));
        out.add(Looks.ring("shock", p, v(0, 0, 0.3), Turn.none(), 0.3, s * 1.2, 4).rank(1));
        out.add(Looks.lines(p, v(0, 0.2, 0), Turn.none(), s * 1.6, s * 4.0, 3).camera().at(1));
        out.addAll(parcels(v(0, 0.2, 0), v(0, 0.1, express ? 0.2 : 0.14), express ? 5 : 3, 0.45, seed));
        return out;
    }

    /** n parcels (kraft boxes) thrown from a point: each on its own arc, all drifting by drift a tick, tumbling, shrinking away where they land. */
    static List<Sprite> parcels(V at, V drift, int n, double size, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + rnd.nextDouble() * 0.6) / n, sp = 0.05 + 0.07 * rnd.nextDouble();
            int ticks = 12 + rnd.nextInt(6);
            V vel = drift.add(new V(Math.cos(a) * sp, 0.16 + 0.1 * rnd.nextDouble(), Math.sin(a) * sp));
            out.add(Looks.toss(Sprite.fx("cube").tint(KRAFT).rank(i == 0 ? 1 : 2).at(i % 2), at, vel, 2 * vel.y() / ticks * 1.25, ticks, size * (0.8 + 0.4 * rnd.nextDouble()), rnd));
        }
        return out;
    }

    /** Dazed (rides on the top of the head) for ticks: gold sparks circling it. */
    static List<Sprite> dazed(Palette p, int ticks) {
        return List.of(StageKitB.orbit(Tint.of(p), v(0, 0.1, 0), 0.55, 12, 32, ticks));
    }

    /**
     * 당일 배송's horn (origin: the feet): a gold wave racing out over the floor, a ring of air up the body, a star of
     * light, and a stack of parcels bursting off the courier's back.
     */
    static List<Sprite> horn(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, 3.8, 6));
        out.add(Looks.flash(p, v(0, 1.3, 0), 3.4, 2));
        out.add(Looks.burst(p, v(0, 0.09, 0), Turn.floor(), 4.2, 2).rank(1));
        Quaternionf up = Turn.floor();
        Pose a = Pose.of(0, 0.3, 0, up, 1.6), b = Pose.of(0, 2.3, 0, up, 3.0);
        out.add(Sprite.fx("ring").tint(Tint.hot(p)).rank(1).at(1).from(a).recolor(Tint.of(p)).to(b, 4).recolor(Tint.cool(p)).to(b.moved(0, 0.5, 0).scaled(1.2), 2));
        out.add(Looks.lines(p, v(0, 0.12, 0), Turn.floor(), 2.0, 6.5, 4).at(1));
        out.addAll(parcels(v(0, 2.3, -0.3), v(0, 0.06, 0), 5, 0.5, seed));
        return out;
    }
}
