package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.Tint;
import dev.stsv.core.minigame.ability.kit.stage.Turn;

import java.util.ArrayList;
import java.util.List;

import static dev.stsv.core.minigame.ability.abilities.StageKitC.v;

/**
 * 도박사's skills as stage sprites (pure). The die, the sign over it and the thrown card are the ability's own displays;
 * these are what happens round them: the die's skips, the verdict where it lands (a star and a ring in the face's colour,
 * a pillar of gold and coins on a 6), the pay-outs, the wheel of cards of 올인 and its fountain.
 */
final class GamblerLooks {

    private GamblerLooks() {}

    static final Palette LUCKY = new Palette(0xFFF6C8, 0xFFD54A, 0x8A5A00), DUD = new Palette(0xE0E0E0, 0x9E9E9E, 0x3A3A3A);
    static final String CARD = "ability_fx_card", GOLD_CARD = "ability_fx_card_gold", COIN = "ability_fx_coin";

    /** The flick of the wrist (origin: the hand, +z the throw): a glint, lines thrown forward. */
    static List<Sprite> flick(Palette p) {
        return List.of(Looks.flash(p, v(0, 0, 0), 1.1, 0), Looks.lines(p, v(0, 0, 0.3), Turn.none(), 0.5, 1.7, 3).rank(1));
    }

    /** Rides on the tumbling die for ticks: a glow behind it, so the white cube reads against any floor. */
    static List<Sprite> rolling(Palette p, int ticks) {
        Pose g = Pose.of(0, 0, 0, Turn.none(), 1.0);
        return List.of(Looks.pulse(Sprite.fx("glow").tint(Tint.hot(p)).camera().lift(-0.45).rank(0), g, 1.25, 4, ticks));
    }

    /** The die skips on the floor (origin: there): a quick ring, chips. */
    static List<Sprite> skip(Palette p) {
        List<Sprite> out = new ArrayList<>(Looks.rubble(Tint.of(p), v(0, 0, 0), 3, 0.9, 0.16, 5));
        out.add(StageKitC.floor("ring", p, 0.05, 0.1, 0.8, 3).rank(0));
        return out;
    }

    /** The die settles on face (origin: the floor under it): a star and a ring in the face's colour, glints by its number; 1 only smokes, 6 erupts in gold. */
    static List<Sprite> land(Palette p, int face) {
        Palette c = face == 6 ? LUCKY : Gambler.bad(face) ? DUD : p;
        List<Sprite> out = new ArrayList<>();
        out.add(Looks.burst(c, v(0, 0.06, 0), Turn.floor(), face == 6 ? 4.2 : 3.0, 3));
        out.add(StageKitC.floor("shock", c, 0.09, 0.3, face == 6 ? 2.6 : 1.8, 5).rank(0));
        if (face == 1) {
            out.addAll(Looks.smoke(Tint.SMOKE, v(0, 0.5, 0), 4, 0.5, 0.9, 1, 3));
            return out;
        }
        out.addAll(StageKitC.twinkle(c, v(0, 1.2, 0), 2 + face, 1.0, 0.75, 1, face));
        if (face == 6) {
            out.addAll(Sprite.delayed(Looks.pillar(c, 0.55, 4.2, 5), 1));
            out.addAll(StageKitC.thrown(COIN, v(0, 0.5, 0), 7, 2.2, 0.36, 1.0, 14, 6));
        }
        return out;
    }

    /** 2: a grey chain snapped from the die to a foe's ankles (origin: the die; to: their feet from it). */
    static List<Sprite> hobble(V to) {
        return List.of(StageKitC.thread(DUD, v(0, 0.4, 0), to.up(0.3), 0.5, 3), Looks.flash(DUD, to.up(0.3), 1.6, 1).at(1));
    }

    /** The hobble itself (rides on the foe's feet) for ticks: two iron rings snapping shut round the ankles and dragging there. */
    static List<Sprite> shackle(int ticks) {
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Pose open = Pose.of(0, 0.2 + 0.22 * i, 0, Turn.of(Turn.y(i * 70), Turn.x(90 + (i == 0 ? 12 : -12))), 3.2), shut = open.size(1.35);
            Sprite s = Sprite.fx("shock").tint(Tint.hot(DUD)).rank(i).at(i * 2).from(open).recolor(Tint.of(DUD)).to(shut, 2);
            out.add(Looks.spinFrame(s, shut, 'y', i == 0 ? 14 : -14, 6, Math.max(1, ticks - 4 - i * 2)).recolor(Tint.cool(DUD)).gone(3));
        }
        return out;
    }

    /** The thrown card lands (origin: there): the blow, cards knocked out of it (gold: more, and coins). */
    static List<Sprite> cardHit(Palette p, boolean gold) {
        List<Sprite> out = new ArrayList<>(StageKitC.hit(p, gold ? 1.5 : 1.1));
        out.addAll(StageKitC.thrown(gold ? GOLD_CARD : CARD, v(0, 0, 0), gold ? 5 : 3, 1.8, 0.3, 1.3, 11, 3));
        if (gold) out.addAll(StageKitC.thrown(COIN, v(0, 0, 0), 5, 2.2, 0.36, 0.9, 13, 4));
        return out;
    }

    /** 4: health (rides on the gambler's feet): a column of soft rose light, an aura, glints rising. */
    static List<Sprite> heal(Palette p) {
        List<Sprite> out = new ArrayList<>(Looks.aura(p, 0.9, 30));
        Pose col = Pose.of(0, 1.3, 0, Turn.none(), 1.7, 2.9, 1.7);
        out.add(Sprite.fx("pillar").tint(Tint.hot(p)).rank(0).from(col.scaled(1.2, 0.1, 1.2).at(0, 0.15, 0)).recolor(Tint.of(p)).to(col, 3).to(col.turned(Turn.y(80)), 8)
                .recolor(Tint.cool(p)).to(col.turned(Turn.y(120)).scaled(0.2, 1.2, 0.2), 4));
        out.addAll(StageKitC.twinkle(p, v(0, 1.6, 0), 6, 0.9, 0.6, 2, 4));
        return out;
    }

    /** 5: fireworks round the gambler (origin: their feet): a wave over the floor, the hand of cards thrown out all round, three bursts overhead. */
    static List<Sprite> fireworks(Palette p, double r) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r, 6));
        for (int i = 0; i < 8; i++) {
            double deg = i * 45 + 10;
            Pose a = StageKitC.around(deg, 0.5, 1.2, 0.8), b = StageKitC.around(deg + 50, r * 0.8, 1.1, 3.2);
            out.add(Sprite.model(i % 4 == 0 ? GOLD_CARD : CARD).rank(i % 2).from(a).to(a.mix(b, 0.7f), 3).to(b.turned(Turn.z(i % 2 == 0 ? 160 : -160)), 5).gone(3));
        }
        for (int i = 0; i < 3; i++) {
            Palette c = i == 1 ? LUCKY : p;
            V at = v(i == 0 ? 1.8 : i == 1 ? -0.4 : -2.0, 3.0 + 0.5 * i, i == 1 ? 1.2 : -0.6);
            out.add(Looks.burst(c, at, Turn.none(), 2.8, 2).camera().at(2 + i * 3));
            out.add(Looks.lines(c, at, Turn.none(), 1.6, 4.4, 4).camera().lift(-0.1).at(2 + i * 3));
        }
        return out;
    }

    /** 끗발 (rides on the gambler's feet) for ticks: n gold stars circling the head once. */
    static List<Sprite> luck(int n, int ticks) {
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < n; i++)
            out.add(StageKitC.circling(Sprite.fx("star").tint(Tint.of(LUCKY)).camera().rank(i).from(StageKitC.around(i * 360.0 / n, 0.5, 2.2, 0.34)),
                    i * 360.0 / n, 360.0 / ticks, 4, ticks, deg -> StageKitC.around(deg, 0.5, 2.2, 0.34)));
        return out;
    }

    /**
     * 올인's wheel (rides on the gambler's feet): six big cards wheeling round the waist for spin ticks, faster and
     * faster rings of light under them, then thrown out to reach as it pays.
     */
    static List<Sprite> wheel(Palette p, int spin, double reach) {
        List<Sprite> out = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            double a0 = i * 60;
            Sprite s = Sprite.model(i % 2 == 0 ? GOLD_CARD : CARD).rank(0).from(StageKitC.around(a0, 0.3, 1.2, 0.3)).to(StageKitC.around(a0 + 40, 1.8, 1.2, 3.6), 2);
            StageKitC.circling(s, a0 + 40, 40, 1, Math.max(1, spin - 2), deg -> StageKitC.around(deg, 1.8, 1.2 + 0.15 * Math.sin(Math.toRadians(deg * 3)), 3.6));
            double end = a0 + 40 * spin;
            out.add(s.to(StageKitC.around(end + 60, reach, 2.6, 4.0).turned(Turn.z(120)), 5).gone(3));
        }
        Pose ring = StageKitC.flat(v(0, 0.08, 0), 5.0, 0);
        out.add(Looks.spinFrame(Sprite.fx("swirl").tint(Tint.of(LUCKY)).rank(1).from(ring.scaled(0.3)), ring, 'y', -36, 4, spin).gone(2));
        out.add(Looks.pulse(Sprite.fx("ring").tint(Tint.of(p)).rank(1), StageKitC.flat(v(0, 0.06, 0), 4.6, 0), 1.15, 6, spin).gone(2));
        out.add(Looks.glow(Tint.hot(LUCKY), v(0, 1.1, 0), 1.6, Math.max(2, spin - 2), 1, 2).rank(2));
        return out;
    }

    /** 올인 pays out (origin: the gambler's feet): a star and a wave over the floor, cards thrown; 잭팟: a pillar of gold and a fountain of coins. */
    static List<Sprite> payout(Palette p, double r, boolean jackpot) {
        List<Sprite> out = new ArrayList<>(Looks.shockwave(p, r, 7));
        out.add(Looks.burst(p, v(0, 0.07, 0), Turn.floor(), r * (jackpot ? 1.1 : 1.25), 3));
        out.add(Looks.flash(p, v(0, 1.2, 0), jackpot ? 5 : 3.6, 2));
        out.addAll(StageKitC.twinkle(p, v(0, 2.4, 0), 10, r * 0.45, 1.1, 2, 8));
        if (!jackpot) {
            out.addAll(StageKitC.thrown(CARD, v(0, 1.2, 0), 8, r * 0.7, 0.34, 1.8, 14, 9));
            return out;
        }
        out.addAll(Sprite.delayed(Looks.pillar(p, 1.3, 7.5, 9), 1));
        out.addAll(StageKitC.thrown(COIN, v(0, 1.0, 0), 16, r * 0.55, 0.62, 1.5, 18, 10));
        out.addAll(StageKitC.thrown(GOLD_CARD, v(0, 1.4, 0), 6, r * 0.7, 0.4, 2.0, 15, 11));
        out.add(StageKitC.floor("ring", p, 0.12, r * 0.2, r * 0.8, 9).at(3).rank(1));
        return out;
    }
}
