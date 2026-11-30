package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Limits.Tier;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.StageScene;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The skills of blink, chrono, clone, frost, smith, archer, venom, bomber and angler as the stage draws them
 * (their &lt;Name&gt;Looks timelines, played as the abilities play them, with the timings of their files) into a recorder:
 * each stays inside its tier's display budget and leaves nothing behind, and is written to
 * build/stagefx/&lt;id&gt;_active.json / &lt;id&gt;_ult.json for tools/abilityfx/stage_preview.py.
 */
class StageLooksATest {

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

    private static StageScene high(String name, int ticks) {
        return scene(name, ticks).camera(-9.5, 9.0, -8.5, 0.5, 0, 3.5);
    }

    /** casts: how many budgets of tier the scene may use (skills that strike in waves take one a wave). */
    private static void check(StageScene sc, Tier tier, int casts) throws Exception {
        sc.record().write();
        Limits lim = Limits.DEFAULT;
        assertTrue(sc.rec.spawned() >= 6, "draws too little: " + sc.rec.spawned());
        assertTrue(sc.rec.spawned() <= lim.of(tier) * casts, sc.rec.spawned() + " displays (budget " + lim.of(tier) + " x " + casts + ")");
        assertTrue(sc.rec.peak() <= lim.perPlayer(), sc.rec.peak() + " displays at once");
        assertEquals(0, sc.rec.live(), "displays left behind");
        assertTrue(sc.rec.worstTick() <= 60, sc.rec.worstTick() + " packets in one tick");
        System.out.println("[stagefx] " + sc.rec.spawned() + " displays, peak " + sc.rec.peak() + ", worst tick " + sc.rec.worstTick() + " packets");
    }

    /** Something flying from a point along a path (f: where it is after t ticks), with sprites riding on it; then calls end. */
    private static void fly(StageScene sc, int t0, int ticks, Function<Integer, V> at, Function<StagePlayer, Cast> cast, List<Sprite> riders, Consumer<StagePlayer> end) {
        V[] here = {at.apply(0), at.apply(1)};
        boolean[] over = {false};
        sc.at(t0, st -> cast.apply(st).follow(() -> over[0] ? null : Place.look(here[0], here[1].sub(here[0])), true, riders));
        for (int t = 1; t < ticks; t++) {
            int k = t;
            sc.at(t0 + t, st -> {
                here[0] = at.apply(k);
                here[1] = at.apply(k + 1);
            });
        }
        sc.at(t0 + ticks, st -> {
            over[0] = true;
            if (end != null) end.accept(st);
        });
    }

    private static Function<StagePlayer, Cast> one(Tier tier) {
        Cast[] c = new Cast[1];
        return st -> c[0] == null ? c[0] = st.cast(StageScene.OWNER, tier) : c[0];
    }

    @Test
    void blink() throws Exception {
        Palette p = StageScene.spec("blink").palette();
        V to = new V(1, 0, 6.2);
        // 점멸 next to the first dummy
        StageScene a = scene("blink_active", 30).camera(-5.6, 3.8, 0.2, 0.4, 1.0, 4.0).casterPath(2, 3, to);
        a.at(2, st -> st.cast(StageScene.OWNER, Tier.ACTIVE).play(Place.facing(new V(0, 1, 0), to), BlinkLooks.blink(p, new V(0, 0, to.len()))));
        check(a, Tier.ACTIVE, 1);
        // 기습: in hand for a moment (sparks circling), then landing on the first dummy
        V me = new V(0.6, 0, 6.4);
        StageScene h = scene("blink_passive", 34).camera(-3.4, 3.0, 3.6, 0.3, 1.1, 7.2).noCaster().sheet(4, 10, 13, 14, 15, 16, 18, 20);
        boolean[] spent = {false};
        h.at(2, st -> st.cast(StageScene.OWNER, Tier.BASIC).follow(() -> spent[0] ? null : Place.at(me), BlinkLooks.ready(p, 60)));
        h.at(14, st -> {
            spent[0] = true;
            st.cast(StageScene.OWNER, Tier.BASIC).play(Place.look(body(0), me.up(1.6).sub(body(0))), BlinkLooks.ambush(p));
        });
        check(h, Tier.BASIC, 2);
        // 차원 교환 with the first dummy
        StageScene u = scene("blink_ult", 40).camera(-7.0, 4.4, 0.5, 0.2, 1.0, 4.4).casterPath(2, 3, DUMMY[0]);
        u.at(2, st -> st.cast(StageScene.OWNER, Tier.ULTIMATE).play(Place.facing(O, DUMMY[0]), BlinkLooks.swap(p, new V(0, 0, DUMMY[0].len()))));
        check(u, Tier.ULTIMATE, 1);
    }

    @Test
    void chrono() throws Exception {
        Palette p = StageScene.spec("chrono").palette();
        // 되감기: back from where the caster starts in this scene to four seconds ago
        V to = new V(2.5, 0, 5.5);
        StageScene a = scene("chrono_active", 40).camera(-4.0, 4.4, -1.6, 1.6, 0.8, 3.6).casterPath(2, 3, to);
        a.at(2, st -> st.cast(StageScene.OWNER, Tier.ACTIVE).play(Place.facing(to, to.mul(-1)), ChronoLooks.rewind(p, new V(0, 0, to.len()))));
        check(a, Tier.ACTIVE, 1);
        // 가속: a second and a half of it
        StageScene h = scene("chrono_passive", 44).camera(-3.2, 2.8, -2.6, 0, 0.9, 0.4);
        h.at(2, st -> st.cast(StageScene.OWNER, Tier.ACTIVE).follow(() -> Place.at(O), ChronoLooks.haste(p, 30)));
        check(h, Tier.ACTIVE, 1);
        // 시간 정지: two seconds, all three dummies held, then time runs again (a second strike: its own budget)
        StageScene u = high("chrono_ult", 70).sheet(1, 3, 5, 7, 10, 25, 41, 44);
        u.at(2, st -> {
            Cast c = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            c.play(Place.at(O), ChronoLooks.stop(p, 8, 40));
            for (V d : DUMMY) c.play(Place.at(d), ChronoLooks.held(p, 40));
        });
        u.at(42, st -> {
            Cast c = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            for (int k = 0; k < 3; k++) c.play(Place.look(body(k), O.sub(DUMMY[k])), ChronoLooks.resume(p, k));
        });
        check(u, Tier.ULTIMATE, 2);
    }

    @Test
    void cloner() throws Exception {
        Palette p = StageScene.spec("clone").palette();
        // 거울 분신: the clone two blocks to the side
        V at = new V(-2, 0, 0);
        StageScene a = scene("clone_active", 30).camera(-5.4, 3.6, -3.6, -0.6, 1.0, 1.6).sheet(1, 2, 3, 4, 6, 7, 8, 10);
        a.at(2, st -> st.cast(StageScene.OWNER, Tier.ACTIVE).play(Place.facing(O, LOOK), CloneLooks.split(p, at, 3)));
        check(a, Tier.ACTIVE, 1);
        // 거울 파편: a clone struck
        StageScene h = scene("clone_passive", 34).camera(-5.4, 3.6, -3.6, -0.6, 1.0, 1.6);
        h.at(2, st -> st.cast(StageScene.OWNER, Tier.ACTIVE).play(Place.at(at.up(1)), CloneLooks.shatter(p, 3, 1, 5)));
        check(h, Tier.ACTIVE, 1);
        // 거울 미궁: three round the caster and one where they stood
        StageScene u = scene("clone_ult", 40).camera(-7.5, 6.2, -5.5, 0, 0.8, 1.2);
        List<V> spots = List.of(new V(0, 0, 4), new V(3.46, 0, -2), new V(-3.46, 0, -2), O);
        u.at(2, st -> st.cast(StageScene.OWNER, Tier.ULTIMATE).play(Place.at(O), CloneLooks.maze(p, spots, 4, 9)));
        check(u, Tier.ULTIMATE, 1);
    }

    @Test
    void frost() throws Exception {
        Palette p = StageScene.spec("frost").palette();
        V tip = EYE.add(LOOK, 0.8).up(-0.2);
        // 얼음 창: two blocks a tick, through the first dummy, breaking a little past it
        StageScene a = scene("frost_active", 60).camera(-5.8, 3.8, 1.0, 0.4, 1.0, 6.4).sheet(1, 2, 3, 4, 5, 6, 9, 14);
        Function<StagePlayer, Cast> cast = one(Tier.ACTIVE);
        a.at(2, st -> cast.apply(st).play(Place.look(tip, LOOK), FrostLooks.lanceCast(p)));
        fly(a, 2, 6, t -> tip.add(LOOK, 2.0 * t), cast, FrostLooks.lance(p, 15), st -> cast.apply(st).play(Place.look(tip.add(LOOK, 12), LOOK.mul(-1)), FrostLooks.lanceEnd(p, 4)));
        a.at(5, st -> cast.apply(st).play(Place.facing(body(0), LOOK.mul(-1)), FrostLooks.lanceHit(p, 0.99, 34, 2)));
        check(a, Tier.ACTIVE, 1);
        // 서리: one, two and four stacks (the cap) on the three dummies
        StageScene h = scene("frost_passive", 24).camera(-4.2, 3.2, 3.6, 0.2, 0.6, 8.0).noCaster();
        for (int k = 0; k < 3; k++) {
            int n = k == 2 ? 4 : k + 1;
            V d = DUMMY[k];
            h.at(2, st -> st.cast(StageScene.OWNER, Tier.BASIC).play(Place.at(d), FrostLooks.chill(p, n, n == 4)));
        }
        check(h, Tier.BASIC, 3);
        // 얼음 감옥: everyone caged for two seconds, then the cages break
        StageScene u = high("frost_ult", 70).sheet(1, 2, 4, 6, 9, 30, 43, 46);
        u.at(2, st -> {
            Cast c = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            c.play(Place.at(O), FrostLooks.prison(p, 8, 3));
            for (int k = 0; k < 3; k++) c.play(Place.at(DUMMY[k]), Sprite.delayed(FrostLooks.cage(p, 40, k), 2 + k));
        });
        u.at(42, st -> {
            Cast c = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            for (int k = 0; k < 3; k++) c.play(Place.at(body(k)), Sprite.delayed(FrostLooks.shatter(p, 0.99, k), k));
        });
        check(u, Tier.ULTIMATE, 2);
    }

    @Test
    void smith() throws Exception {
        Palette p = StageScene.spec("smith").palette();
        // 내려찍기: six ticks up, then down
        StageScene a = new StageScene("smith_active").ticks(50).camera(-5.6, 4.2, -3.4, 0.2, 0.6, 2.6).dummy(new V(0.4, 0, 3)).dummy(new V(-1.2, 0, 3.6));
        Function<StagePlayer, Cast> cast = one(Tier.ACTIVE);
        a.at(2, st -> cast.apply(st).play(Place.at(new V(0, 2.5, 0)), SmithLooks.lift(p, 6)));
        a.at(8, st -> {
            cast.apply(st).play(Place.facing(O, LOOK), SmithLooks.slam(p, 4, Math.toRadians(30), 3));
            cast.apply(st).play(Place.at(new V(0.4, 1, 3)), SmithLooks.clang(p, 1));
        });
        a.sheet(1, 4, 7, 8, 9, 11, 14, 20);
        check(a, Tier.ACTIVE, 1);
        // 모루 낙하 on the first dummy: half a second of warning
        StageScene u = scene("smith_ult", 70).camera(-7.5, 5.0, -3.5, 0.2, 2.4, 7.0).sheet(1, 3, 6, 9, 11, 12, 14, 20);
        Function<StagePlayer, Cast> ult = one(Tier.ULTIMATE);
        u.at(2, st -> ult.apply(st).play(Place.facing(DUMMY[0], LOOK), SmithLooks.anvilDrop(p, 3.5, 10, 4)));
        u.at(12, st -> ult.apply(st).play(Place.at(DUMMY[0]), SmithLooks.anvilLand(p, 3.5, 5)));
        check(u, Tier.ULTIMATE, 1);
    }

    @Test
    void archer() throws Exception {
        Palette p = StageScene.spec("archer").palette();
        V nock = EYE.add(LOOK, 0.9).up(-0.15);
        // 부채살: three arrows, the middle one a headshot on the first dummy
        StageScene a = scene("archer_active", 40).sheet(1, 2, 3, 4, 5, 6, 8, 11);
        Function<StagePlayer, Cast> cast = one(Tier.ACTIVE);
        a.at(2, st -> cast.apply(st).play(Place.look(nock, LOOK), ArcherLooks.loose(p, 3, 12)));
        for (int i = 0; i < 3; i++) {
            double deg = Math.toRadians(-12 + 12 * i);
            V d = new V(Math.sin(deg), i == 1 ? 0.02 : 0, Math.cos(deg)).norm();
            int k = i;
            fly(a, 2, i == 1 ? 3 : 7, t -> nock.add(d, 2.4 * t), cast, ArcherLooks.arrow(p, 15), st -> {
                if (k != 1) return;
                cast.apply(st).play(Place.look(DUMMY[0].up(1.7), d.mul(-1)), ArcherLooks.hit(p));
            });
        }
        check(a, Tier.ACTIVE, 1);
        // 헤드샷 on the first dummy
        StageScene h = scene("archer_passive", 24).camera(-3.4, 3.0, 3.6, 0.3, 1.5, 7.6).noCaster();
        h.at(2, st -> st.cast(StageScene.OWNER, Tier.BASIC).play(Place.look(DUMMY[0].up(1.85), LOOK.mul(-1)), ArcherLooks.headshot()));
        check(h, Tier.BASIC, 1);
        // 화살비: three seconds on the dummies, three arrows every quarter second (each volley its own budget)
        V c = new V(0, 0, 8);
        StageScene u = scene("archer_ult", 110).camera(-7.5, 6.0, -3.0, 0.2, 2.0, 7.0).sheet(2, 4, 6, 8, 11, 14, 30, 50);
        u.at(2, st -> {
            Cast first = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            first.play(Place.at(EYE), ArcherLooks.volley(p, c.sub(EYE), 1));
            first.play(Place.at(c), ArcherLooks.mark(p, 5, 60));
        });
        Random rnd = new Random(4);
        for (int v = 0; v < 12; v++) {
            Function<StagePlayer, Cast> wave = one(Tier.ULTIMATE);
            for (int k = 0; k < 3; k++) {
                double ang = rnd.nextDouble() * 6.28, dist = 5 * Math.sqrt(rnd.nextDouble());
                V ground = c.add(new V(Math.cos(ang) * dist, 0, Math.sin(ang) * dist)), sky = ground.add(new V(rnd.nextDouble() * 1.6 - 0.8, 8, rnd.nextDouble() * 1.6 - 0.8));
                V down = ground.sub(sky).norm();
                fly(u, 2 + v * 5, 5, t -> sky.add(down, Math.min(1.8 * t, 8.1)), wave, ArcherLooks.rainArrow(p, 7), st -> {
                    wave.apply(st).play(Place.at(ground), ArcherLooks.thud(p));
                    wave.apply(st).play(Place.look(ground.add(down, -0.3), down), ArcherLooks.planted(30));
                });
            }
        }
        check(u, Tier.ULTIMATE, 13);
    }

    @Test
    void venom() throws Exception {
        Palette p = StageScene.spec("venom").palette();
        V hand = EYE.add(LOOK, 0.7).up(-0.3), c = new V(0.6, 0, 7.6);
        // 독 웅덩이: the flask on its arc, the splash, five seconds of pool with its bubbles
        StageScene a = scene("venom_active", 130).sheet(2, 6, 10, 11, 12, 14, 18, 40);
        Function<StagePlayer, Cast> cast = one(Tier.ACTIVE);
        a.at(2, st -> cast.apply(st).play(Place.look(hand, LOOK), VenomLooks.toss(p)));
        Random rnd = new Random(2);
        fly(a, 2, 9, t -> hand.lerp(c, t / 9.0).up(Math.sin(Math.PI * Math.min(1, t / 9.0)) * 1.6), cast, VenomLooks.flask(p, 30), st -> {
            cast.apply(st).play(Place.at(c), VenomLooks.splash(p, 3, 5));
            cast.apply(st).play(Place.at(c), VenomLooks.pool(p, 3, 100));
        });
        for (int t = 10; t < 100; t += 10) {
            double ang = rnd.nextDouble() * 6.28, d = 2.4 * Math.sqrt(rnd.nextDouble()), size = 0.7 + 0.7 * rnd.nextDouble();
            a.at(11 + t, st -> cast.apply(st).play(Place.at(c.add(new V(Math.cos(ang) * d, 0.1, Math.sin(ang) * d))), VenomLooks.bubble(p, size, 13)));
        }
        check(a, Tier.ACTIVE, 1);
        // 중독: two, four and five (full) doses over the dummies' heads, two seconds of it (a new loop every half second)
        StageScene h = scene("venom_passive", 46).camera(-4.2, 3.6, 3.6, 0.2, 1.6, 8.0).noCaster();
        for (int t = 0; t < 40; t += 10) {
            int now = t;
            for (int k = 0; k < 3; k++) {
                int n = k == 0 ? 2 : k == 1 ? 4 : 5;
                V d = DUMMY[k].up(2.15);
                h.at(2 + t, st -> st.cast(StageScene.OWNER, Tier.BASIC).play(Place.at(d), VenomLooks.doses(p, n, n == 5, now * 0.15, 10)));
            }
        }
        check(h, Tier.BASIC, 12);
        // 맹독 폭발: the wave, everyone swelling for a quarter second, then bursting
        StageScene u = scene("venom_ult", 60).camera(-7.5, 6.4, -1.0, 0.2, 0.8, 6.6).sheet(1, 3, 5, 7, 8, 9, 11, 16);
        u.at(2, st -> {
            Cast w = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            w.play(Place.at(O), VenomLooks.wave(p, 12));
            for (int k = 0; k < 3; k++) w.play(Place.at(body(k)), VenomLooks.swell(p, 5));
        });
        u.at(7, st -> {
            Cast b = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            for (int k = 0; k < 3; k++) b.play(Place.at(body(k)), Sprite.delayed(VenomLooks.burst(p, 0.99, 1 + 0.15 * k, k), k % 3));
        });
        check(u, Tier.ULTIMATE, 2);
    }

    @Test
    void bomber() throws Exception {
        Palette p = StageScene.spec("bomber").palette();
        V hand = EYE.add(LOOK, 0.8);
        // 튀는 폭탄: thrown, two bounces, the blast at the first dummy
        StageScene a = scene("bomber_active", 70).sheet(2, 6, 9, 13, 17, 18, 20, 24);
        Function<StagePlayer, Cast> cast = one(Tier.ACTIVE);
        a.at(2, st -> cast.apply(st).play(Place.look(hand, LOOK), BomberLooks.light(p)));
        V[] stops = {hand, new V(0, 0.3, 3.6), new V(0, 0.3, 6.0), new V(0, 0.5, 7.6)};
        double[] hop = {0.6, 0.9, 0.5};
        fly(a, 2, 15, t -> {
            int leg = Math.min(2, t / 5);
            double f = Math.min(1, (t - leg * 5) / 5.0);
            return stops[leg].lerp(stops[leg + 1], f).up(Math.sin(Math.PI * f) * hop[leg]);
        }, cast, BomberLooks.keg(p, 32), st -> cast.apply(st).play(Place.at(stops[3]), BomberLooks.boom(p, 2.0, 0.5, false, false, 3)));
        for (int k = 1; k <= 2; k++) {
            V b = stops[k].up(-0.3);
            int kk = k;
            a.at(2 + k * 5, st -> cast.apply(st).play(Place.at(b), BomberLooks.bounce(p, kk)));
        }
        check(a, Tier.ACTIVE, 1);
        // 융단 폭격: six kegs, two ticks apart, each going off three ticks after it appears
        StageScene u = scene("bomber_ult", 70).camera(-9.0, 6.0, -1.0, 0.5, 1.2, 8.0).sheet(2, 4, 6, 8, 10, 12, 14, 18);
        for (int i = 0; i < 6; i++) {
            V at = new V(0, 0, 3 + 13 * i / 5.0);
            boolean last = i == 5;
            int k = i;
            Function<StagePlayer, Cast> keg = one(Tier.ULTIMATE);
            u.at(2 + i * 2, st -> keg.apply(st).play(Place.at(at), BomberLooks.kegDrop(p, 3)));
            u.at(5 + i * 2, st -> keg.apply(st).play(Place.at(at.up(0.5)), BomberLooks.boom(p, 2.4, 0.5, true, last, k)));
        }
        check(u, Tier.ULTIMATE, 6);
    }

    @Test
    void angler() throws Exception {
        Palette p = StageScene.spec("angler").palette();
        V tip = new V(-0.35, 1.42, 1.2), target = body(1), dir = target.sub(tip).norm();
        // 갈고리: out to the second dummy, the bite, the haul to the angler's feet, the wet slap
        StageScene a = scene("angler_active", 60).camera(-6.2, 3.6, -1.6, 0.6, 1.0, 5.0).sheet(1, 3, 5, 7, 8, 10, 16, 27);
        Function<StagePlayer, Cast> cast = one(Tier.ACTIVE);
        int out = (int) Math.ceil(target.sub(tip).len() / 1.8);
        boolean[] hit = {false};
        V[] hooked = {target};
        a.at(2, st -> {
            cast.apply(st).play(Place.look(tip, dir), AnglerLooks.cast(p));
            cast.apply(st).follow(() -> hit[0] ? null : Place.look(tip, dir), true, AnglerLooks.lineOut(p, 1.8, 14));
        });
        fly(a, 2, out, t -> tip.add(dir, 1.8 * t), cast, AnglerLooks.hook(p, 16), st -> {
            hit[0] = true;
            cast.apply(st).play(Place.facing(target, dir.mul(-1)), AnglerLooks.bite(p, 0.99, 2));
        });
        int pull = 18, t0 = 2 + out + 2;
        V stop = new V(0, 0.99, 2);
        Function<StagePlayer, Cast> reel = cast;
        a.at(t0, st -> reel.apply(st).follow(() -> hooked[0] == null ? null : Place.look(hooked[0], stop.sub(target)), true, AnglerLooks.wake(p, pull)));
        for (int i = 0; i < pull; i++) {
            V at = target.lerp(stop, (i + 1.0) / pull);
            a.at(t0 + i, st -> {
                hooked[0] = at;
                reel.apply(st).play(Place.look(tip, at.sub(tip)), AnglerLooks.lineTaut(p, at.sub(tip).len()));
            });
        }
        a.at(t0 + pull, st -> {
            hooked[0] = null;
            reel.apply(st).play(Place.at(stop.up(-0.99)), AnglerLooks.slap(p, 1.6));
        });
        check(a, Tier.ACTIVE, 1);
        // 큰 그물 over the dummies: four ticks of flight, the slam, the catch yanked up
        V c = new V(0.2, 0, 8);
        StageScene u = scene("angler_ult", 50).camera(-7.5, 5.4, -3.0, 0.2, 1.0, 6.0);
        u.at(2, st -> st.cast(StageScene.OWNER, Tier.ULTIMATE).play(Place.at(tip), AnglerLooks.net(p, c.sub(tip), 4, 4)));
        u.at(6, st -> {
            Cast land = st.cast(StageScene.OWNER, Tier.ULTIMATE);
            land.play(Place.at(c), AnglerLooks.netLand(p, 4));
            for (int k = 0; k < 3; k++) land.play(Place.at(body(k)), Sprite.delayed(AnglerLooks.yank(p), 1));
        });
        check(u, Tier.ULTIMATE, 1);
    }
}
