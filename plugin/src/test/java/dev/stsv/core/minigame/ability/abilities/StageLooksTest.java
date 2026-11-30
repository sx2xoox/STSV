package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Limits.Tier;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Pose;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Run;
import dev.stsv.core.minigame.ability.kit.stage.StageScene;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The skills drawn with the stage (pyro, thunder, skyblade) and the shape library, played as their abilities play
 * them into a recorder: each stays inside its tier's display budget, leaves nothing behind, and is written to
 * build/stagefx/&lt;name&gt;.json for tools/abilityfx/stage_preview.py.
 */
class StageLooksTest {

    static final V EYE = StageScene.EYE, LOOK = StageScene.LOOK;
    static final V[] DUMMY = {new V(0, 0, 8), new V(2.6, 0, 9.6), new V(-2.4, 0, 6.4)};

    private static V body(int i) {
        return DUMMY[i].up(0.99);
    }

    private static StageScene scene(String name, int ticks) {
        StageScene sc = new StageScene(name).ticks(ticks);
        for (V d : DUMMY) sc.dummy(d);
        return sc.camera(-6.2, 4.4, -2.6, 0.2, 1.0, 5.6);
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

    @Test
    void pyro() throws Exception {
        Palette p = StageScene.spec("pyro").palette();
        V tip = EYE.add(LOOK, 0.8);
        // 화염구: the flare, the comet to the first dummy (1.1 blocks a tick), the burst
        StageScene a = scene("pyro_active", 60);
        V[] at = {EYE.add(LOOK, 0.9)};
        boolean[] over = {false};
        Cast[] cast = new Cast[1];
        a.at(2, st -> {
            cast[0] = st.cast(StageScene.OWNER, Tier.ACTIVE);
            cast[0].play(Place.look(tip, LOOK), Pyromancer.castLook(p));
            cast[0].follow(() -> over[0] ? null : Place.look(at[0], LOOK), true, Pyromancer.comet(p, 33));
        });
        for (int t = 3; t < 10; t++) a.at(t, st -> at[0] = at[0].add(LOOK, 1.1));
        a.at(10, st -> {
            over[0] = true;
            cast[0].play(Place.at(body(0)), Looks.explosion(p, 3, 0.99, 7));
        });
        check(a, Tier.ACTIVE, 1);
        // 화염 고리: three seconds of the wall round the caster
        StageScene u = scene("pyro_ult", 92).camera(-7.5, 6.2, -5.5, 0, 0.8, 1.2);
        u.at(2, st -> st.cast(StageScene.OWNER, Tier.ULTIMATE).follow(() -> Place.at(new V(0, 0, 0)), Pyromancer.wall(p, 5, 60, 3)));
        check(u, Tier.ULTIMATE, 1);
    }

    @Test
    void thunder() throws Exception {
        Palette p = StageScene.spec("thunder").palette();
        V tip = EYE.add(LOOK, 1.2).up(-0.3);
        StageScene a = scene("thunder_active", 34);
        Cast[] cast = new Cast[1];
        a.at(2, st -> {
            cast[0] = st.cast(StageScene.OWNER, Tier.ACTIVE);
            cast[0].play(Place.look(tip, LOOK), Thunder.chainCast(p));
            cast[0].play(Place.at(tip), Thunder.hop(p, body(0).sub(tip), 1));
        });
        a.at(5, st -> cast[0].play(Place.at(body(0)), Thunder.hop(p, body(1).sub(body(0)), 2)));
        a.at(8, st -> cast[0].play(Place.at(body(1)), Thunder.hop(p, body(2).sub(body(1)), 3)));
        check(a, Tier.ACTIVE, 1);
        // 낙뢰: the call, then three waves on all three dummies, 12 ticks apart
        StageScene u = scene("thunder_ult", 54).camera(-7.5, 5.2, -5.0, 0.2, 3.2, 7.0);
        u.at(2, st -> st.cast(StageScene.OWNER, Tier.ULTIMATE).play(Place.at(new V(-0.4, 2.3, 0.4)), Thunder.call(p, 5)));
        for (int w = 0; w < 3; w++) {
            int wave = w;
            u.at(2 + w * 12, st -> {
                Cast c = st.cast(StageScene.OWNER, Tier.ULTIMATE);
                for (int k = 0; k < 3; k++) c.play(Place.at(DUMMY[k]), Thunder.skyBolt(p, 14, wave == 2, 10 + wave * 3 + k));
            });
        }
        check(u, Tier.ULTIMATE, 4);
    }

    @Test
    void skyblade() throws Exception {
        Palette p = StageScene.spec("skyblade").palette();
        V[] fan = {new V(0, 2.05, -0.55), new V(0.75, 1.75, -0.6), new V(-0.75, 1.75, -0.6)};
        StageScene a = scene("skyblade_active", 58).sheet(4, 9, 28, 30, 32, 34, 36, 39);
        Cast[] cast = new Cast[3];
        V[] at = {fan[0], fan[1], fan[2]};
        boolean[] over = new boolean[3];
        for (int i = 0; i < 3; i++) {
            int k = i;
            // a sword is drawn out of the air (the sword itself is the ability's own display: shown here as a sprite)
            a.at(2 + i * 5, st -> {
                st.cast(StageScene.OWNER, Tier.ACTIVE).play(Place.at(fan[k]), Skyblade.forge(p));
                st.cast(StageScene.OWNER, Tier.ACTIVE).follow(() -> over[k] ? null : Place.look(at[k], body(0).sub(at[k])), true,
                        List.of(Sprite.model("ability_fx_skysword").from(Pose.of(0, 0, 0, Turn.none(), 0.05)).to(Pose.of(0, 0, 0, Turn.none(), 1), 4).hold(18 + k * 4 - k * 5)
                                .to(Pose.of(0, 0, 0, Turn.x(90), 1.1), 3).hold(30)));
            });
            int go = 28 + i * 4;
            a.at(go, st -> {
                cast[k] = st.cast(StageScene.OWNER, Tier.ACTIVE);
                cast[k].follow(() -> over[k] ? null : Place.look(at[k], body(0).sub(at[k])), true, Skyblade.flight(p, 21));
            });
            for (int t = go + 1; t < go + 6; t++) a.at(t, st -> at[k] = at[k].add(body(0).sub(at[k]).norm(), 1.4));
            a.at(go + 6, st -> {
                over[k] = true;
                cast[k].play(Place.look(body(0), fan[k].sub(body(0))), Skyblade.pierce(p, 0.99, k));
            });
        }
        a.at(26, st -> st.cast(StageScene.OWNER, Tier.ACTIVE).play(Place.look(EYE.add(LOOK, 1).up(-0.3), LOOK), Skyblade.point(p, 6.5)));
        check(a, Tier.ACTIVE, 10);
        // 일섬: ten blocks through all three dummies (lined up for it)
        StageScene u = new StageScene("skyblade_ult").ticks(36).camera(-7.0, 4.6, 1.0, 0.5, 1.0, 5.5).casterPath(2, 3, new V(0, 0, 10));
        V[] line = {new V(0.3, 0, 3), new V(-0.4, 0, 5.5), new V(0.2, 0, 8)};
        for (V d : line) u.dummy(d);
        u.at(2, st -> {
            Cast c = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            c.play(Place.facing(new V(0, 0, 0), LOOK), Skyblade.cut(p, 10));
            for (int k = 0; k < 3; k++) c.play(Place.facing(line[k].up(0.99), LOOK), Sprite.delayed(Skyblade.wound(p, k), 2));
        });
        check(u, Tier.ULTIMATE, 1);
    }

    /** The shape library, one scene a shape (docs: 능력자_대전_이펙트_설계.md). */
    @Test
    void library() throws Exception {
        Palette fire = StageScene.spec("pyro").palette(), ice = StageScene.spec("frost").palette(), wind = StageScene.spec("wind").palette(),
                gold = StageScene.spec("thunder").palette(), rock = StageScene.spec("earth").palette(), sky = StageScene.spec("skyblade").palette();
        V mid = new V(0, 0, 6);
        record Shape(String name, Tier tier, int ticks, Place place, List<Sprite> sprites) {}
        List<Shape> shapes = List.of(
                new Shape("looks_explosion", Tier.ACTIVE, 40, Place.at(mid.up(1)), Looks.explosion(fire, 3, 1, 1)),
                new Shape("looks_beam", Tier.ACTIVE, 30, Place.look(EYE.add(LOOK, 0.8), LOOK), Looks.beam(ice, 11, 0.9, 8)),
                new Shape("looks_lightning", Tier.ACTIVE, 24, Place.at(mid), Looks.lightning(gold, new V(1, 12, -1), new V(0, 0, 0), 1.0, 4)),
                new Shape("looks_pillar", Tier.ACTIVE, 34, Place.at(mid), Looks.pillar(fire, 1.4, 6, 10)),
                new Shape("looks_vortex", Tier.ACTIVE, 50, Place.at(mid), Looks.vortex(wind, 2.2, 5, 34, 5)),
                new Shape("looks_dome", Tier.ACTIVE, 46, Place.at(mid), Looks.dome(sky, 3.2, 30)),
                new Shape("looks_aura", Tier.ACTIVE, 50, Place.at(new V(0, 0, 0)), Looks.aura(gold, 0.9, 36)),
                new Shape("looks_dash", Tier.ACTIVE, 24, Place.facing(new V(0, 0, 0), LOOK), Looks.dash(sky, 9, 1.1)),
                new Shape("looks_meteor", Tier.ULTIMATE, 54, Place.at(mid), Looks.all(Looks.meteor(fire, new V(5, 14, -3), 10, 1.6),
                        Sprite.delayed(Looks.explosion(fire, 3.6, 0.3, 2), 10))),
                new Shape("looks_breath", Tier.ACTIVE, 34, Place.look(EYE.add(LOOK, 0.6).up(-0.2), LOOK), Looks.breath(fire, 7, 1.6, 16, 5)),
                new Shape("looks_groundwave", Tier.ACTIVE, 36, Place.facing(new V(0, 0, 0.6), LOOK), Looks.groundWave(rock, 9, 3.4, 9, 6)),
                new Shape("looks_shockwave", Tier.ACTIVE, 24, Place.at(mid), Looks.shockwave(ice, 5, 7)));
        for (Shape s : shapes) {
            StageScene sc = scene(s.name(), s.ticks());
            Run[] run = new Run[1];
            sc.at(2, st -> run[0] = s.name().equals("looks_aura") ? st.cast(StageScene.OWNER, s.tier()).follow(s::place, s.sprites())
                    : st.cast(StageScene.OWNER, s.tier()).play(s.place(), s.sprites()));
            sc.record().write();
            assertTrue(sc.rec.spawned() >= 2 && sc.rec.spawned() <= Limits.DEFAULT.of(s.tier()), s.name() + ": " + sc.rec.spawned() + " displays");
            assertEquals(sc.rec.spawned(), s.sprites().size(), s.name() + ": some sprites did not fit its budget");
            assertEquals(0, sc.rec.live(), s.name() + ": displays left behind (ends at " + Sprite.end(s.sprites()) + ")");
            assertTrue(run[0].done(), s.name());
        }
    }
}
