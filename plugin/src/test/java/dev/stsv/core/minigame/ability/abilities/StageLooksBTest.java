package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Limits.Tier;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Run;
import dev.stsv.core.minigame.ability.kit.stage.StageScene;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The skills of courier, wind, shadow, builder, farmer, earth, gravity, guardian and miner drawn with the stage, played
 * as their abilities play them into a recorder: each stays inside its tier's display budget, leaves nothing behind,
 * and is written to build/stagefx/&lt;id&gt;_active.json / &lt;id&gt;_ult.json for tools/abilityfx/stage_preview.py.
 */
class StageLooksBTest {

    static final V EYE = StageScene.EYE, LOOK = StageScene.LOOK, FEET = new V(0, 0, 0);
    static final V[] DUMMY = {new V(0, 0, 8), new V(2.6, 0, 9.6), new V(-2.4, 0, 6.4)};

    private static V body(int i) {
        return DUMMY[i].up(0.99);
    }

    private static StageScene scene(String name, int ticks, V... dummies) {
        StageScene sc = new StageScene(name).ticks(ticks);
        for (V d : dummies.length == 0 ? DUMMY : dummies) sc.dummy(d);
        return sc.camera(-6.2, 4.4, -2.6, 0.2, 1.0, 5.6);
    }

    private static Palette pal(String id) {
        return StageScene.spec(id).palette();
    }

    /** casts: how many budgets the scene may use (a skill that plays in waves has one each). */
    private static void check(StageScene sc, Tier tier, int casts) throws Exception {
        sc.record().write();
        Limits lim = Limits.DEFAULT;
        assertTrue(sc.rec.spawned() >= 6, "draws too little: " + sc.rec.spawned());
        assertTrue(sc.rec.spawned() <= lim.of(tier) * casts, sc.rec.spawned() + " displays (budget " + lim.of(tier) + " x " + casts + ")");
        assertTrue(sc.rec.peak() <= lim.perPlayer(), sc.rec.peak() + " displays at once");
        assertEquals(0, sc.rec.live(), "displays left behind");
        assertTrue(sc.rec.worstTick() <= 60, sc.rec.worstTick() + " packets in one tick");
    }

    /** Plays sprites with a cast that must hold them all (nothing dropped for the budget). */
    private static Run all(Cast c, Place at, List<Sprite> sprites) {
        int before = c.left();
        Run r = c.play(at, sprites);
        assertEquals(sprites.size(), before - c.left(), "some sprites did not fit the budget (" + before + " left, " + sprites.size() + " wanted)");
        return r;
    }

    @Test
    void earth() throws Exception {
        Palette p = pal("earth");
        // 땅 솟구침: the punch, then twelve spikes over 8 ticks along the line through the first dummy
        StageScene a = scene("earth_active", 50).sheet(1, 3, 5, 7, 9, 12, 18, 26);
        Cast[] cast = new Cast[1];
        a.at(2, st -> {
            cast[0] = st.cast(StageScene.OWNER, Tier.ACTIVE);
            all(cast[0], Place.facing(FEET, LOOK), EarthLooks.punch(p));
        });
        for (int i = 0; i < 12; i++) {
            int k = i;
            a.at(3 + (int) Math.round(i * 8.0 / 12), st -> all(cast[0], Place.facing(new V(0, 0, k + 1.2), LOOK), EarthLooks.spike(p, Material.STONE, k, 40 + k)));
        }
        a.at(10, st -> cast[0].play(Place.at(body(0)), StageKitB.impact(p, FEET, 1.7)));
        check(a, Tier.ACTIVE, 1);
        // 지진: two heaves ten ticks apart, radius 7
        StageScene u = scene("earth_ult", 50, new V(0, 0, 5), new V(3.5, 0, 3), new V(-4, 0, -2)).camera(-9.5, 8.5, -8.5, 0, 0.6, 0.5)
                .sheet(1, 3, 6, 9, 11, 13, 16, 22);
        u.at(2, st -> all(st.cast(StageScene.OWNER, Tier.ULTIMATE), Place.at(FEET), EarthLooks.quake(p, 7, false, Material.STONE, 3)));
        u.at(12, st -> all(st.cast(StageScene.OWNER, Tier.ULTIMATE), Place.at(FEET), EarthLooks.quake(p, 7, true, Material.STONE, 4)));
        check(u, Tier.ULTIMATE, 2);
    }
}
