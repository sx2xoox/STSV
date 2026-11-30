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
        StageScene a = scene("earth_active", 50).sheet(3, 5, 7, 9, 11, 13, 18, 26);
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
                .sheet(3, 6, 9, 13, 14, 16, 18, 24);
        u.at(2, st -> all(st.cast(StageScene.OWNER, Tier.ULTIMATE), Place.at(FEET), EarthLooks.quake(p, 7, false, Material.STONE, 3)));
        u.at(12, st -> all(st.cast(StageScene.OWNER, Tier.ULTIMATE), Place.at(FEET), EarthLooks.quake(p, 7, true, Material.STONE, 4)));
        check(u, Tier.ULTIMATE, 2);
    }

    /** A stand-in for something the ability shows itself (real blocks, its own block displays): block sprites for ticks. */
    private static List<Sprite> prop(Material m, int ticks, V... at) {
        List<Sprite> out = new java.util.ArrayList<>();
        for (V a : at) out.add(Sprite.block(m).from(Pose.of(a, Turn.none(), 0.05)).to(Pose.of(a, Turn.none(), 1), 1).hold(ticks).gone(1));
        return out;
    }

    @Test
    void courier() throws Exception {
        Palette p = pal("courier");
        // 돌진: the push-off, five ticks of charge into the first dummy, the crash, the daze
        for (boolean express : new boolean[]{false, true}) {
            Tier tier = express ? Tier.ULTIMATE : Tier.ACTIVE;
            StageScene a = scene(express ? "courier_ult" : "courier_active", express ? 60 : 44).casterPath(2, 7, new V(0, 0, 6.6)).sheet(3, 5, 6, 7, 8, 9, 12, 18);
            V[] at = {FEET};
            boolean[] over = {false};
            Cast[] cast = new Cast[1];
            a.at(2, st -> {
                if (express) {
                    Cast horn = st.cast(StageScene.OWNER, Tier.ULTIMATE);
                    all(horn, Place.at(FEET), CourierLooks.horn(p, 3));
                    horn.follow(() -> Place.at(at[0]), Looks.aura(p, 0.9, 50));
                }
                cast[0] = st.cast(StageScene.OWNER, tier);
                all(cast[0], Place.facing(FEET, LOOK), CourierLooks.push(p, 1));
                cast[0].follow(() -> over[0] ? null : Place.facing(at[0], LOOK), CourierLooks.charge(p, 7, express));
            });
            for (int t = 3; t <= 7; t++) a.at(t, st -> at[0] = at[0].add(LOOK, 6.6 / 5));
            a.at(7, st -> {
                over[0] = true;
                all(cast[0], Place.facing(body(0), LOOK), CourierLooks.crash(p, express, 5));
                all(cast[0], Place.facing(FEET, LOOK), CourierLooks.wake(p, 6.6));
            });
            a.at(16, st -> all(cast[0], Place.at(DUMMY[0].up(2.1)), CourierLooks.dazed(p, 10)));
            check(a, tier, express ? 2 : 1);
        }
    }

    @Test
    void wind() throws Exception {
        Palette p = pal("wind");
        V[] near = {new V(0.4, 0, 4.6), new V(-2.0, 0, 3.6), new V(2.2, 0, 4.0)};
        // 돌풍: the gust over six blocks, the leap on its back, the landing
        StageScene a = scene("wind_active", 40, near).casterPath(3, 13, new V(0, 0, 2.6)).sheet(3, 4, 6, 8, 10, 12, 15, 17);
        Cast[] cast = new Cast[1];
        a.at(2, st -> {
            cast[0] = st.cast(StageScene.OWNER, Tier.ACTIVE);
            all(cast[0], Place.facing(FEET, LOOK), WindLooks.gust(p, 6, Math.toRadians(35), 2));
            for (V d : near) all(cast[0], Place.at(d.up(0.99)), Sprite.delayed(StageKitB.impact(p, FEET, 1.5), 2));
        });
        a.at(14, st -> all(cast[0], Place.at(new V(0, 0, 2.6)), WindLooks.land(p, 2.5, 3)));
        check(a, Tier.ACTIVE, 1);
        // 회오리: thirty ticks of it over the dummies, then the slam
        V c = new V(0, 0, 8);
        StageScene u = scene("wind_ult", 64).camera(-9.5, 6.8, -3.5, 0, 2.6, 7.5).sheet(3, 5, 8, 16, 26, 33, 35, 38);
        Cast[] ult = new Cast[1];
        u.at(2, st -> {
            ult[0] = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            all(ult[0], Place.at(c), WindLooks.tornado(p, 5.5, 30, 4));
        });
        u.at(32, st -> {
            all(ult[0], Place.at(c), WindLooks.slam(p, 5.5, 5));
            for (V d : DUMMY) all(ult[0], Place.at(d), Sprite.delayed(StageKitB.impact(p, new V(0, 0.5, 0), 1.8), 3));
        });
        check(u, Tier.ULTIMATE, 1);
    }

    @Test
    void shadow() throws Exception {
        Palette p = pal("shadow");
        // 그림자 숨기: sinking into the floor; later out of it behind the first dummy with a cut from behind
        StageScene a = scene("shadow_active", 50).sheet(3, 5, 7, 9, 12, 27, 29, 32);
        a.at(2, st -> all(st.cast(StageScene.OWNER, Tier.ACTIVE), Place.at(FEET), ShadowLooks.hide(p, 1)));
        a.at(26, st -> {
            all(st.cast(StageScene.OWNER, Tier.ACTIVE), Place.at(new V(0, 0, 9.4)), ShadowLooks.emerge(p, true, 2));
            all(st.cast(StageScene.OWNER, Tier.ACTIVE), Place.facing(body(0), LOOK.mul(-1)), ShadowLooks.cut(p, false, true, 3));
        });
        check(a, Tier.ACTIVE, 3);
        // 처형: three blinks, five ticks apart, each behind a dummy with a cut; the last the big one
        StageScene u = scene("shadow_ult", 40).camera(-7.5, 5.0, 1.5, 0.2, 1.0, 8.0).sheet(3, 5, 6, 8, 11, 13, 15, 19);
        V[] from = {FEET};
        for (int i = 0; i < 3; i++) {
            int k = i;
            u.at(2 + i * 5, st -> {
                Cast c = st.cast(StageScene.OWNER, Tier.ULTIMATE);
                V spot = DUMMY[k].add(new V(0, 0, 1.3));
                all(c, Place.facing(from[0], spot.sub(from[0])), ShadowLooks.blink(p, spot.sub(from[0]).len(), k));
                all(c, Place.facing(body(k), LOOK.mul(-1)), Sprite.delayed(ShadowLooks.cut(p, k == 2, k % 2 == 1, 7 + k), 1));
                from[0] = spot;
            });
        }
        check(u, Tier.ULTIMATE, 3);
    }

    @Test
    void builder() throws Exception {
        Palette p = pal("builder");
        // 벽: five wide, three high, a row every two ticks (the planks stand in for the real blocks), falling apart at the end
        StageScene a = scene("builder_active", 72).sheet(3, 4, 5, 7, 9, 14, 43, 46);
        Place wall = Place.facing(new V(0, 0, 3), LOOK);
        Cast[] cast = new Cast[1];
        a.at(2, st -> {
            cast[0] = st.cast(StageScene.OWNER, Tier.ACTIVE);
            all(cast[0], wall, BuilderLooks.frame(p, 5, 3, 2, 1));
        });
        for (int row = 0; row < 3; row++) {
            int r = row;
            a.at(2 + row * 2, st -> {
                all(cast[0], wall, BuilderLooks.row(p, 5, r, r == 2));
                V[] at = new V[5];
                for (int i = 0; i < 5; i++) at[i] = new V(i - 2, r + 0.5, 3);
                st.cast(StageScene.OWNER, Tier.ACTIVE).play(Place.at(FEET), prop(r == 2 ? Material.SPRUCE_PLANKS : Material.OAK_PLANKS, 38 - r * 2, at));
            });
        }
        a.at(42, st -> all(st.cast(StageScene.OWNER, Tier.ACTIVE), Place.at(new V(0, 0, 3)), BuilderLooks.crumble(Material.OAK_PLANKS, 5, 3, 2)));
        check(a, Tier.ACTIVE, 3);
        // 요새: the slam, the stone rising a row a tick (stand-ins), the mending inside
        StageScene u = scene("builder_ult", 78, new V(2.2, 0, 2.4), new V(-2.6, 0, 1.0)).camera(-7.0, 6.0, -6.0, 0, 1.4, 0).sheet(3, 4, 5, 7, 9, 11, 14, 53);
        u.at(2, st -> {
            Cast c = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            all(c, Place.at(FEET), BuilderLooks.fort(p, 3, 1));
            c.follow(() -> Place.at(FEET), Looks.aura(p, 0.9, 46));
            for (int i = 1; i < 3; i++) all(c, Place.at(new V(i == 1 ? 2.2 : -2.6, 0.99, i == 1 ? 2.4 : 1.0)), StageKitB.impact(p, FEET, 1.8));
        });
        for (int row = 0; row < 3; row++) {
            int r = row;
            u.at(4 + row, st -> {
                List<V> at = new java.util.ArrayList<>();
                for (int[] col : Builder.cellRing(-1, -1)) at.add(new V(col[0] + 0.5, r + 0.5, col[1] + 0.5));
                st.cast(StageScene.OWNER, Tier.ULTIMATE).play(Place.at(FEET), prop(Material.STONE_BRICKS, 44 - r, at.toArray(new V[0])));
            });
        }
        u.at(50, st -> all(st.cast(StageScene.OWNER, Tier.ACTIVE), Place.at(FEET), BuilderLooks.crumble(Material.STONE_BRICKS, 4, 3, 2)));
        check(u, Tier.ULTIMATE, 2);
    }

    @Test
    void farmer() throws Exception {
        Palette p = pal("farmer");
        // 덩굴 덫: the pouch thrown on its arc, the patch planted, armed; a dummy on it snared
        V spot = new V(0, 0, 6);
        StageScene a = scene("farmer_active", 78, spot, new V(2.4, 0, 7.4)).camera(-5.0, 3.6, -1.6, 0.2, 1.0, 4.4).sheet(3, 7, 11, 12, 14, 24, 34, 37);
        V hand = EYE.add(LOOK, 0.6).up(-0.3);
        V[] seed = {hand};
        Cast[] cast = new Cast[1];
        a.at(2, st -> {
            cast[0] = st.cast(StageScene.OWNER, Tier.ACTIVE);
            all(cast[0], Place.look(hand, LOOK), FarmerLooks.toss(p));
            cast[0].follow(() -> seed[0] == null ? null : Place.at(seed[0]), FarmerLooks.seed(p, 10));
        });
        for (int i = 0; i < 8; i++) {
            double t = (i + 1) / 8.0;
            a.at(3 + i, st -> seed[0] = hand.lerp(spot, t).up(Math.sin(t * Math.PI) * 2));
        }
        a.at(11, st -> {
            seed[0] = null;
            all(cast[0], Place.at(spot), FarmerLooks.plant(p, 1.2, 2));
            cast[0].play(Place.at(spot), List.of(Sprite.model("ability_fx_sprout").from(Pose.of(0, 0.02, 0, Turn.none(), 0.05)).to(Pose.of(0, 0.02, 0, Turn.y(40), 1.25), 5).hold(16).gone(1)));
        });
        a.at(23, st -> all(cast[0], Place.at(spot), FarmerLooks.armed(p, 1.2)));
        a.at(33, st -> all(st.cast(StageScene.OWNER, Tier.ACTIVE), Place.at(spot), FarmerLooks.snare(p, 5, 30, 3)));
        a.at(2, st -> st.cast(StageScene.OWNER, Tier.BASIC).play(Place.at(FEET), FarmerLooks.mend(p, 1)));
        check(a, Tier.ACTIVE, 2);
        // 거대 덩굴: radius 5 round the dummies, held 30 ticks
        V c = new V(0, 0, 7.5);
        StageScene u = scene("farmer_ult", 60).camera(-9.0, 7.0, -3.0, 0, 1.2, 7.0).sheet(3, 4, 5, 7, 9, 14, 30, 36);
        Cast[] farm = new Cast[1];
        u.at(2, st -> {
            Cast cu = farm[0] = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            all(cu, Place.at(c), FarmerLooks.vines(p, 5, 30, 1));
            for (int k = 0; k < 4; k++) all(cu, Place.at(DUMMY[k % 3].up(0.99)), Sprite.delayed(StageKitB.impact(p, FEET, 1.7), 2));
            cu.follow(() -> Place.at(FEET), Looks.aura(p, 0.9, 40));
        });
        u.at(8, st -> {
            for (int k = 0; k < 4; k++) all(farm[0], Place.at(DUMMY[k % 3].add(new V(k / 3 * 1.5, 0, 0))), FarmerLooks.snare(p, 3, 24, false, k));
        });
        check(u, Tier.ULTIMATE, 1);
    }

    @Test
    void gravity() throws Exception {
        Palette p = pal("gravity");
        // 중력 구체: born at the staff, seven ticks of flight, hanging between the dummies, the collapse
        StageScene a = scene("gravity_active", 52).sheet(3, 5, 8, 14, 22, 31, 33, 36);
        V[] at = {EYE.add(LOOK, 1.2)};
        boolean[] over = {false};
        Cast[] cast = new Cast[1];
        a.at(2, st -> {
            cast[0] = st.cast(StageScene.OWNER, Tier.ACTIVE);
            all(cast[0], Place.at(at[0]), GravityLooks.born(p));
            int before = cast[0].left();
            List<Sprite> orb = GravityLooks.orb(p, 5, 30);
            cast[0].follow(() -> over[0] ? null : Place.at(at[0]), orb);
            assertEquals(orb.size(), before - cast[0].left());
        });
        for (int t = 3; t < 10; t++) a.at(t, st -> at[0] = at[0].add(LOOK, 1));
        a.at(30, st -> {
            over[0] = true;
            all(cast[0], Place.at(at[0]), GravityLooks.collapse(p, 3, 4));
        });
        check(a, Tier.ACTIVE, 1);
        // 들었다 내리꽂기: fourteen ticks up, then each dummy slammed (three ticks of fall)
        V c = new V(0, 0, 8);
        StageScene u = scene("gravity_ult", 56).camera(-8.5, 5.6, -2.5, 0, 2.4, 7.5).sheet(3, 6, 10, 14, 17, 19, 20, 23);
        u.at(2, st -> {
            Cast cu = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            all(cu, Place.at(c), GravityLooks.lift(p, 4.5, 14, 1));
            for (int k = 0; k < 3; k++) all(cu, Place.at(body(k)), GravityLooks.held(p, 14));
            all(cu, Place.at(DUMMY[0]), GravityLooks.weight(p));
        });
        boolean[] landed = {false};
        Cast[] down = new Cast[1];
        u.at(16, st -> {
            down[0] = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            for (int k = 0; k < 3; k++) {
                int kk = k;
                down[0].follow(() -> landed[0] ? null : Place.at(body(kk)), GravityLooks.drop(p, 12));
            }
        });
        u.at(19, st -> {
            landed[0] = true;
            for (int k = 0; k < 3; k++) all(down[0], Place.at(DUMMY[k]), GravityLooks.slam(p, 5 + k));
        });
        check(u, Tier.ULTIMATE, 2);
    }

    @Test
    void guardian() throws Exception {
        Palette p = pal("guardian");
        // 보호막: raised, a blow swallowed, spent and shattered
        StageScene a = scene("guardian_active", 60).camera(-3.6, 2.8, -3.4, 0, 1.0, 0.6).sheet(3, 4, 5, 10, 21, 22, 41, 43);
        Run[] bubble = new Run[1];
        a.at(2, st -> {
            Cast c = st.cast(StageScene.OWNER, Tier.ACTIVE);
            List<Sprite> b = GuardianLooks.barrier(p, 84);
            bubble[0] = c.follow(() -> Place.at(FEET), b);
            assertEquals(b.size(), bubble[0].size());
            all(c, Place.at(FEET), GuardianLooks.raise(p));
        });
        a.at(20, st -> all(st.cast(StageScene.OWNER, Tier.BASIC), Place.look(new V(0, 1, 0), new V(-0.6, 0.1, 1)), GuardianLooks.blocked(p)));
        a.at(40, st -> {
            bubble[0].stop();
            all(st.cast(StageScene.OWNER, Tier.ACTIVE), Place.at(new V(0, 1, 0)), GuardianLooks.shatter(p, 3));
        });
        check(a, Tier.ACTIVE, 2);
        // 철벽: the slam, radius 4, the barrier up after it; its time up at the end
        StageScene u = scene("guardian_ult", 70, new V(0.5, 0, 3.2), new V(-3.0, 0, 1.2), new V(2.8, 0, -1.5)).camera(-7.4, 6.2, -6.0, 0, 1.2, 0).sheet(3, 4, 5, 6, 8, 11, 16, 50);
        u.at(2, st -> {
            Cast c = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            all(c, Place.at(FEET), GuardianLooks.slam(p, 4, 2));
            all(c, Place.at(new V(0.5, 0.99, 3.2)), Sprite.delayed(StageKitB.impact(p, FEET, 1.8), 1));
            bubble[0] = c.follow(() -> Place.at(FEET), GuardianLooks.barrier(p, 124));
            all(c, Place.at(FEET), GuardianLooks.raise(p));
            st.cast(StageScene.OWNER, Tier.BASIC).follow(() -> Place.at(FEET), GuardianLooks.ward(p, 40));
        });
        u.at(48, st -> {
            bubble[0].fade(5);
            Cast c = st.cast(StageScene.OWNER, Tier.ACTIVE);
            all(c, Place.at(new V(0, 1, 0)), GuardianLooks.lapse(p, 1));
            all(c, Place.at(FEET), GuardianLooks.braced(p));
        });
        check(u, Tier.ULTIMATE, 2);
    }

    @Test
    void miner() throws Exception {
        Palette p = pal("miner");
        // 광차 굴리기: the shove, six ticks of rolling into the first dummy (the cart: stand-in blocks), the wreck
        StageScene a = scene("miner_active", 44).sheet(3, 5, 7, 8, 10, 11, 13, 18);
        V[] at = {new V(0, 0, 1.2)};
        boolean[] over = {false};
        Cast[] cast = new Cast[1];
        a.at(2, st -> {
            cast[0] = st.cast(StageScene.OWNER, Tier.ACTIVE);
            all(cast[0], Place.facing(at[0], LOOK), MinerLooks.shove(p, 1));
            cast[0].follow(() -> over[0] ? null : Place.facing(at[0], LOOK), MinerLooks.roll(p, 20));
            st.cast(StageScene.OWNER, Tier.ACTIVE).follow(() -> over[0] ? null : Place.at(at[0]), List.of(
                    Sprite.block(Material.SPRUCE_PLANKS).from(Pose.of(0, 0.52, 0, Turn.none(), 1.1, 0.6, 1.4)).hold(30),
                    Sprite.block(Material.BLACKSTONE).from(Pose.of(0, 0.14, -0.33, Turn.none(), 1.24, 0.24, 0.24)).hold(30),
                    Sprite.block(Material.BLACKSTONE).from(Pose.of(0, 0.14, 0.37, Turn.none(), 1.24, 0.24, 0.24)).hold(30),
                    Sprite.block(Material.GOLD_ORE).from(Pose.of(0.1, 0.9, 0, Turn.y(20), 0.5)).hold(30)));
        });
        for (int t = 3; t < 9; t++) {
            int i = t;
            a.at(t, st -> {
                at[0] = at[0].add(LOOK, 1);
                if (i % 3 == 1) all(cast[0], Place.at(at[0]), MinerLooks.puff(i));
            });
        }
        a.at(9, st -> {
            over[0] = true;
            all(cast[0], Place.facing(at[0], LOOK), MinerLooks.wreck(p, true, 3));
        });
        check(a, Tier.ACTIVE, 2);
        // 낙석: three rocks, two ticks apart, eight ticks of warning (the boulders: stand-in blocks)
        V[] spots = {new V(0, 0, 8), new V(2.4, 0, 8), new V(-2.4, 0, 8)};
        StageScene u = scene("miner_ult", 56, new V(0.3, 0, 8.2), new V(2.2, 0, 7.6), new V(-2.6, 0, 8.3)).camera(-8.5, 5.6, -2.5, 0, 2.6, 7.5).sheet(4, 7, 9, 10, 11, 12, 14, 20);
        Cast[] ult = new Cast[1];
        u.at(2, st -> {
            ult[0] = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            for (int k = 0; k < 3; k++) {
                all(ult[0], Place.at(spots[k]), Sprite.delayed(MinerLooks.falling(p, 2, 13, 7), k * 2 + 1));
                st.cast(StageScene.OWNER, Tier.ACTIVE).play(Place.at(spots[k]), List.of(Sprite.block(Material.STONE).at(k * 2 + 1)
                        .from(Pose.of(0, 14, 0, Turn.of(Turn.x(20), Turn.y(30)), 1.7)).to(Pose.of(0, 0.9, 0, Turn.of(Turn.x(50), Turn.y(70)), 1.7), 7)
                        .to(Pose.of(0.6, 0.4, 0.4, Turn.of(Turn.x(80), Turn.y(120)), 1.0), 6).hold(8).gone(6)));
            }
        });
        for (int k = 0; k < 3; k++) {
            int kk = k;
            u.at(2 + 8 + k * 2, st -> all(ult[0], Place.at(spots[kk]), MinerLooks.rock(p, 2, 3 + kk)));
        }
        check(u, Tier.ULTIMATE, 2);
    }
}
