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

import static dev.stsv.core.minigame.ability.abilities.StageKitB.v;

/** 농부's looks (pure sprite timelines; previewed by StageLooksBTest): thorned vines whipping up out of the ground, leaf green with a wheat-gold heart. */
final class FarmerLooks {

    private FarmerLooks() {}

    /** A vine: deep green with a pale heart. */
    static Tint vine(Palette p) {
        return new Tint(p.core(), Vfx.mix(p.body(), p.edge(), 0.25), Vfx.mix(p.body(), p.edge(), 0.75));
    }

    /** 풀밭 mending (origin: the feet): green motes rising out of the grass round them, a ring in the grass. */
    static List<Sprite> mend(Palette p, long seed) {
        List<Sprite> out = new ArrayList<>(StageKitB.rising(Tint.of(p), 0.7, 1.1, 3, 0, 2, seed));
        out.add(Looks.ring("ring", p, v(0, 0.08, 0), Turn.floor(), 0.3, 0.9, 4).rank(2));
        return out;
    }

    /** The seeds leave the hand (origin: the hand, +z the throw): a glint and a ring. */
    static List<Sprite> toss(Palette p) {
        return List.of(Looks.flash(p, v(0, 0, 0), 1.8, 1), Looks.ring("shock", p, v(0, 0, 0.3), Turn.none(), 0.15, 0.8, 3).rank(1));
    }

    /** The pouch of seeds in flight (rides on it) for life ticks: a bright heart, a star turning round it. */
    static List<Sprite> seed(Palette p, int life) {
        Pose g = Pose.of(0, 0, 0, Turn.none(), 1.3), s = Pose.of(0, 0, 0, Turn.none(), 1.6);
        return List.of(Looks.pulse(Sprite.fx("glow").tint(Tint.hot(p)).camera().rank(0), g, 1.25, 4, life),
                Looks.spin(Sprite.fx("star").tint(Tint.of(p)).camera().lift(0.1).rank(1).from(s.scaled(0.4)), s, 'z', 40, 3, life));
    }

    /** Planted (origin: the patch on the floor), radius r: a green wave out past the snare's edge, a shoot of light with thorns thrown out of the turf round it, a star on the floor, leaves flicked up. */
    static List<Sprite> plant(Palette p, double r, long seed) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r * 1.7, 4));
        out.add(StageKitB.limb("spear", Tint.hot(p), Tint.of(p), Tint.cool(p), v(0, -0.2, 0), v(0, 3.0, 0), 1.5, 3, 3).rank(0));
        for (int i = 0; i < 3; i++) {
            double a = i * 2.094 + 0.4;
            out.add(StageKitB.limb("spike", Tint.hot(p), vine(p), Tint.cool(p), v(0, 0, 0), v(Math.cos(a) * 1.3, 1.5, Math.sin(a) * 1.3), 1.0, 3, 2).at(1).rank(1));
        }
        out.add(Looks.burst(p, v(0, 0.09, 0), Turn.floor(), r * 2.6, 1).rank(1));
        out.add(Looks.flash(p, v(0, 0.4, 0), 2.6, 1));
        out.addAll(leaves(p, v(0, 0.1, 0), 5, 1.8, seed));
        return out;
    }

    /** n leaves flicked up from a point and falling. */
    static List<Sprite> leaves(Palette p, V at, int n, double reach, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + rnd.nextDouble() * 0.7) / n, sp = reach * (0.5 + 0.7 * rnd.nextDouble());
            int ticks = 10 + rnd.nextInt(5);
            double up = 0.2 + 0.12 * rnd.nextDouble();
            out.add(Looks.toss(Sprite.fx("shard").tint(i % 2 == 0 ? Tint.of(p) : vine(p)).rank(2), at, new V(Math.cos(a) * sp / ticks, up, Math.sin(a) * sp / ticks),
                    2 * up / ticks * 1.05, ticks, 0.3 + 0.2 * rnd.nextDouble(), rnd));
        }
        return out;
    }

    /** The trap armed (origin: the patch), radius r: a wheat-gold ring closing in on it twice. */
    static List<Sprite> armed(Palette p, double r) {
        Sprite a = Looks.ring("ring", p, v(0, 0.1, 0), Turn.floor(), r * 1.2, r * 0.4, 3);
        return List.of(a, a.delayed(3));
    }

    /**
     * Vines whip up round a body's legs (rides on its feet) and hold for ticks: n thorned tendrils shot up out of the
     * floor leaning in over the knees, a ring of leaf wound round the shins, a jagged star on the floor as they shut.
     */
    static List<Sprite> snare(Palette p, int n, int ticks, long seed) {
        return snare(p, n, ticks, true, seed);
    }

    /** As {@link #snare}; not full (one of many at once, under the giant vines): the tendrils, the ring of leaf and the star only. */
    static List<Sprite> snare(Palette p, int n, int ticks, boolean full, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>();
        double turn = rnd.nextDouble() * 6.283;
        for (int i = 0; i < n; i++) {
            double a = turn + Math.PI * 2 * i / n, h = 1.9 + (i % 2) * 0.6;
            V foot = v(Math.cos(a) * 1.15, -0.2, Math.sin(a) * 1.15), tip = v(Math.cos(a + 1.1) * 0.25, h, Math.sin(a + 1.1) * 0.25);
            out.add(StageKitB.limb("spear", Tint.hot(p), i % 2 == 0 ? vine(p) : Tint.of(p), Tint.cool(p), foot, tip, 1.05, 3, Math.max(1, ticks - 3)).rank(i < 2 ? 0 : 1));
        }
        Pose w = Pose.of(0, 0.6, 0, Turn.of(Turn.x(12), Turn.floor()), 2.6);
        out.add(Looks.spinFrame(Sprite.fx("swirl").tint(Tint.of(p)).rank(1).at(1).from(w.scaled(0.3)), w, 'y', 34, 4, Math.max(1, ticks - 3)).recolor(Tint.cool(p)).gone(3));
        out.add(Looks.burst(p, v(0, 0.08, 0), Turn.floor(), 3.4, 1).rank(1));
        if (!full) return out;
        out.add(Looks.ring("shock", p, v(0, 0.07, 0), Turn.floor(), 0.3, 1.9, 3).rank(2));
        out.add(Looks.flash(p, v(0, 0.9, 0), 2.6, 1).rank(1));
        return out;
    }

    /**
     * 거대 덩굴 (origin: the circle's middle on the floor), radius r, held for hold ticks: a green wave rolling out,
     * and ten giant vines bursting from the edge, arching over and closing on the middle like a hand: each a thick
     * stalk up and in and a thorned claw down from its knuckle; a bloom of light where they meet, the turf thrown up
     * where they broke out.
     */
    static List<Sprite> vines(Palette p, double r, int hold, long seed) {
        Random rnd = new Random(seed);
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r * 1.1, 5));
        int n = 10;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n, c = Math.cos(a), s = Math.sin(a), top = 3.3 + (i % 3) * 0.6;
            V foot = v(c * r * 1.04, -0.5, s * r * 1.04), knuckle = v(c * r * 0.42, top, s * r * 0.42), tip = v(c * r * 0.08, 1.3 + (i % 2) * 0.5, s * r * 0.08);
            int at = i % 2;
            out.add(StageKitB.limb("spear", Tint.hot(p), vine(p), Tint.cool(p), foot, knuckle.lerp(foot, -0.12), 1.7, 3, hold + 3 - at).at(at).rank(i % 2));
            out.add(StageKitB.limb("spike", Tint.hot(p), Tint.of(p), Tint.cool(p), knuckle, tip, 1.5, 3, hold - at).at(3 + at).rank(i % 2 + 1));
        }
        out.add(StageKitB.decal("crack", p, v(0, 0.04, 0), rnd.nextDouble() * 360, r * 1.2, hold / 2));
        // the bloom in the middle, as the hand shuts
        Pose bloom = Pose.of(0, 0.12, 0, Turn.floor(), r * 0.9);
        out.add(Sprite.fx("burst").tint(Tint.hot(p)).rank(0).at(5).from(bloom.scaled(0.2)).to(bloom, 2).recolor(Tint.of(p)).to(bloom.turned(Turn.z(40)), hold).recolor(Tint.cool(p)).gone(4));
        out.add(Looks.flash(p, v(0, 1.4, 0), r * 0.9, 2).at(6));
        out.add(Looks.ring("ring", p, v(0, 1.3, 0), Turn.floor(), r * 0.9, 0.5, 5).at(2).rank(1));
        out.addAll(StageKitB.chunks(Material.ROOTED_DIRT, v(0, 0, 0), 4, r * 1.2, 0.4, seed));
        out.addAll(leaves(p, v(0, 1.2, 0), 3, r * 0.8, seed + 1));
        return out;
    }
}
