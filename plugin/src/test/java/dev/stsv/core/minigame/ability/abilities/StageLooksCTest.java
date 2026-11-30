package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Limits.Tier;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.StageScene;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The skills of gambler, disguise, curse, mirror, vampire, meteor, phoenix, dragon and illusion drawn with the stage,
 * played as their abilities play them into a recorder: each stays inside its tier's display budget, leaves nothing
 * behind, and is written to build/stagefx/&lt;id&gt;_active.json / _ult.json for tools/abilityfx/stage_preview.py.
 * (The abilities' own displays, the die, the wings, the dragon, are shown here as sprites of the same models.)
 */
class StageLooksCTest {

    static final V EYE = StageScene.EYE, LOOK = StageScene.LOOK, O = new V(0, 0, 0);
    static final V[] DUMMY = {new V(0, 0, 8), new V(2.6, 0, 9.6), new V(-2.4, 0, 6.4)};

    private static V body(int i) {
        return DUMMY[i].up(0.99);
    }

    private static StageScene scene(String name, int ticks) {
        StageScene sc = new StageScene(name).ticks(ticks);
        for (V d : DUMMY) sc.dummy(d);
        return sc.camera(-6.2, 4.4, -2.6, 0.2, 1.0, 5.6);
    }

    /** Dummies close round the caster (the skills that burst round their caster). */
    private static StageScene near(String name, int ticks, V... dummies) {
        StageScene sc = new StageScene(name).ticks(ticks);
        for (V d : dummies) sc.dummy(d);
        return sc.camera(-7.5, 6.2, -5.5, 0, 0.8, 1.2);
    }

    private static void check(StageScene sc, Tier tier, int casts) throws Exception {
        sc.record().write();
        Limits lim = Limits.DEFAULT;
        assertTrue(sc.rec.spawned() >= 6, "draws too little: " + sc.rec.spawned());
        assertTrue(sc.rec.spawned() <= lim.of(tier) * casts, sc.rec.spawned() + " displays (budget " + lim.of(tier) + " x " + casts + ")");
        assertTrue(sc.rec.peak() <= lim.perPlayer(), sc.rec.peak() + " displays at once");
        assertEquals(0, sc.rec.live(), "displays left behind");
        assertTrue(sc.rec.worstTick() <= 60, sc.rec.worstTick() + " packets in one tick");
    }

    /** One cast of a tier playing sprites at a place: every sprite must fit the tier's budget. */
    private static Cast cast(StagePlayer st, Tier tier) {
        return st.cast(StageScene.OWNER, tier);
    }

    private static void fits(Tier tier, List<Sprite> sprites, String what) {
        assertTrue(sprites.size() <= Limits.DEFAULT.of(tier), what + ": " + sprites.size() + " sprites in one cast (budget " + Limits.DEFAULT.of(tier) + ")");
    }

    /** A prop of the ability's own (a model moved by its code), as a sprite: from a to b over ticks, then held. */
    private static List<Sprite> prop(String model, Pose a, Pose b, int ticks, int hold) {
        return List.of(Sprite.model(model).from(a).to(b, ticks).hold(hold));
    }

    @Test
    void gambler() throws Exception {
        Palette p = StageScene.spec("gambler").palette();
        V hand = EYE.add(LOOK, 0.6).up(-0.3), land = new V(0, 0, 2.4), die = land.up(0.19);
        // 주사위: the throw, two skips, a 6 (the gold card flung at the first dummy), then a 5 beside it for the fireworks
        StageScene a = scene("gambler_active", 64).sheet(3, 9, 13, 15, 18, 22, 25, 28);
        Cast[] c = new Cast[2];
        V[] at = {hand};
        boolean[] over = new boolean[2];
        a.at(2, st -> {
            c[0] = cast(st, Tier.ACTIVE);
            c[0].play(Place.look(hand, LOOK), GamblerLooks.flick(p));
            c[0].follow(() -> over[0] ? null : Place.at(at[0]), GamblerLooks.rolling(p, 14));
            // the die itself (the ability's display)
            c[0].follow(() -> Place.at(at[0]), List.of(Sprite.model("ability_fx_die").from(Pose.of(0, 0, 0, Turn.none(), 0.9))
                    .to(Pose.of(0, 0, 0, Turn.x(170), 0.9), 4).to(Pose.of(0, 0, 0, Turn.of(Turn.x(340), Turn.z(120)), 0.9), 4).to(Pose.of(0, 0, 0, Turn.x(180), 0.9), 4).hold(22).gone(4)));
        });
        for (int i = 0; i < 12; i++) {
            double t = (i + 1) / 12.0, h = t < 0.65 ? Math.sin(t / 0.65 * Math.PI) * 0.9 : Math.sin((t - 0.65) / 0.35 * Math.PI) * 0.25;
            V pos = hand.lerp(die, t).up(h + (hand.y() - die.y()) * (Math.min(1, t / 0.65) - t) * -1);
            a.at(3 + i, st -> at[0] = pos);
            if (i == 7 || i == 11) a.at(3 + i, st -> c[0].play(Place.at(land), GamblerLooks.skip(p)));
        }
        a.at(15, st -> {
            over[0] = true;
            c[0].play(Place.at(land), GamblerLooks.land(p, 6));
        });
        V[] card = {EYE.add(LOOK, 0.6)};
        a.at(21, st -> {
            c[1] = cast(st, Tier.ACTIVE);
            c[1].follow(() -> over[1] ? null : Place.look(card[0], body(0).sub(card[0])), true, StageKitC.comet(GamblerLooks.LUCKY, 16, 1.9, 4.2));
            c[1].follow(() -> over[1] ? null : Place.look(card[0], body(0).sub(card[0])), true, List.of(Sprite.model(GamblerLooks.GOLD_CARD)
                    .from(Pose.of(0, 0, 0, Turn.x(-90), 3)).to(Pose.of(0, 0, 0, Turn.of(Turn.y(160), Turn.x(-90)), 3), 3).to(Pose.of(0, 0, 0, Turn.of(Turn.y(320), Turn.x(-90)), 3), 3).hold(9)));
            c[1].follow(() -> Place.at(O), Looks.aura(GamblerLooks.LUCKY, 0.9, 40));
        });
        for (int t = 22; t < 27; t++) a.at(t, st -> card[0] = card[0].add(body(0).sub(card[0]).norm(), 1.5));
        a.at(27, st -> {
            over[1] = true;
            c[1].play(Place.at(body(0)), GamblerLooks.cardHit(GamblerLooks.LUCKY, true));
        });
        check(a, Tier.ACTIVE, 2);
        fits(Tier.ACTIVE, Looks.all(GamblerLooks.flick(p), GamblerLooks.rolling(p, 14), GamblerLooks.skip(p), GamblerLooks.skip(p), GamblerLooks.land(p, 6)), "gambler roll");
        // the other faces, side by side: 2 (the chain and the shackle), 4 (health), 5 (fireworks)
        StageScene f = near("gambler_faces", 50, new V(2.5, 0, 3), new V(-3, 0, 2.5)).sheet(2, 4, 6, 9, 12, 16, 20, 26);
        f.at(2, st -> {
            Cast k = cast(st, Tier.ACTIVE);
            k.play(Place.at(O), GamblerLooks.fireworks(p, 6));
            for (V d : new V[]{new V(2.5, 0, 3), new V(-3, 0, 2.5)}) cast(st, Tier.BASIC).play(Place.at(d.up(0.99)), StageKitC.hit(p, 1));
        });
        f.at(20, st -> {
            Cast k = cast(st, Tier.ACTIVE);
            k.play(Place.at(new V(0, 0.19, 2.4)), GamblerLooks.hobble(new V(2.5, 0, 3).sub(new V(0, 0.19, 2.4))));
            k.follow(() -> Place.at(new V(2.5, 0, 3)), Sprite.delayed(GamblerLooks.shackle(22), 2));
            cast(st, Tier.ACTIVE).follow(() -> Place.at(O), GamblerLooks.heal(p));
        });
        check(f, Tier.ACTIVE, 3);
        fits(Tier.ACTIVE, GamblerLooks.fireworks(p, 6), "gambler fireworks");
        // 올인: the wheel for 0.6 s, then 잭팟
        V[] foes = {new V(3.5, 0, 4), new V(-4, 0, 2), new V(1, 0, -5)};
        StageScene u = near("gambler_ult", 60, foes).camera(-9.5, 8.0, -7.5, 0, 1.4, 1.0).sheet(2, 5, 9, 12, 14, 16, 19, 24);
        u.at(2, st -> cast(st, Tier.ULTIMATE).follow(() -> Place.at(O), GamblerLooks.wheel(p, 12, 6)));
        u.at(14, st -> {
            Cast k = cast(st, Tier.ULTIMATE);
            k.play(Place.at(O), GamblerLooks.payout(GamblerLooks.LUCKY, 10, true));
            k.follow(() -> Place.at(O), Looks.aura(GamblerLooks.LUCKY, 0.9, 40));
            for (V d : foes) cast(st, Tier.BASIC).play(Place.at(d.up(0.99)), Sprite.delayed(StageKitC.hit(GamblerLooks.LUCKY, 1.6), 2));
        });
        check(u, Tier.ULTIMATE, 3);
        fits(Tier.ULTIMATE, Looks.all(GamblerLooks.payout(GamblerLooks.LUCKY, 10, true), Looks.aura(GamblerLooks.LUCKY, 0.9, 40)), "gambler jackpot");
        fits(Tier.BASIC, GamblerLooks.luck(2, 20), "gambler luck");
    }
}
