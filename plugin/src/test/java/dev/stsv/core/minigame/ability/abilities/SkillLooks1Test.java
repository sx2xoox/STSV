package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.FxRecorder;
import dev.stsv.core.minigame.ability.kit.SkillScene;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static dev.stsv.core.minigame.ability.kit.SkillScene.EYE;
import static dev.stsv.core.minigame.ability.kit.SkillScene.LOOK;
import static dev.stsv.core.minigame.ability.kit.SkillScene.body;
import static dev.stsv.core.minigame.ability.kit.SkillScene.dummy;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The skill looks of pyro, blink, chrono, clone, frost, thunder, smith, archer, venom and bomber, drawn as the match
 * draws them (the abilities' own static look methods, the timings of their params) into scenes for
 * tools/abilityfx/skill_preview.py (build/skillfx/&lt;id&gt;_active.json, &lt;id&gt;_ult.json); each kept within its budget
 * and over in the end. Display-entity models (fireball, keg, anvil, arrows, ice cages...) are not drawn here.
 */
class SkillLooks1Test {

    private static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("stsv/abilities");
    /** A camera high behind the caster, for skills round them. */
    static final V HIGH = new V(3, 8, -9), AIM = new V(0, 0.5, 2);
    private final List<String> wrong = new ArrayList<>();

    static Palette pal(String id) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(Files.readString(PACK.resolve(id + ".yml")));
        return Palette.parse(y.getStringList("palette"), y.getString("color"), id);
    }

    private void check(String name, FxRecorder r, int budget) {
        if (r.worst() > budget) wrong.add(name + ": " + r.worst() + " in one tick (budget " + budget + ")");
        if (!r.idle()) wrong.add(name + ": still drawing after the scene");
        System.out.println("[skillfx] " + name + " peak " + r.worst() + " events " + r.events.size());
    }

    /** A straight flight from a to b at speed blocks a tick: the points, one a tick. */
    static List<V> flight(V a, V b, double speed) {
        List<V> out = new ArrayList<>();
        V d = b.sub(a);
        int n = Math.max(1, (int) Math.ceil(d.len() / speed));
        for (int i = 1; i <= n; i++) out.add(a.add(d, (double) i / n));
        return out;
    }

    @Test
    void pyro() throws Exception {
        Palette p = pal("pyro");
        V tip = EYE.add(LOOK, 0.8), at = body(1).up(0.2);
        List<V> path = flight(tip, at, 1.1);
        SkillScene sc = SkillScene.of("pyro_active").title("pyro active: fireball").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Pyromancer.cast(s, tip, LOOK, p));
        for (int i = 0; i < path.size(); i++) {
            V v = path.get(i);
            long t = i;
            sc.at(i + 1, s -> Pyromancer.fly(s, v, LOOK, p, t));
        }
        sc.at(path.size() + 1, s -> Pyromancer.burst(s, at, dummy(1), 3, p));
        check("pyro_active", sc.record(path.size() + 40), Vfx.ACTIVE_BUDGET);
        SkillScene u = SkillScene.of("pyro_ult").title("pyro ult: ring of fire").camera(HIGH, AIM).budget(Vfx.ULT_BUDGET)
                .at(0, s -> Pyromancer.ringOpen(s, SkillScene.CASTER, 5, p));
        for (int t = 5; t < 40; t++) {
            int age = t;
            u.at(t, s -> Pyromancer.ringTick(s, SkillScene.CASTER, 5, p, age));
        }
        u.at(40, s -> Pyromancer.ringClose(s, SkillScene.CASTER, 5, p));
        check("pyro_ult", u.record(80), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void blink() throws Exception {
        Palette p = pal("blink");
        V to = new V(1, 0, 7.8);
        check("blink_active", SkillScene.of("blink_active").title("blink active: blink (+ambush at 14)").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> {
                    Blinker.out(s, SkillScene.CASTER.up(1), p);
                    Vfx.dash(s, SkillScene.CASTER, to, p, 1.8);
                    Blinker.in(s, to.up(1), SkillScene.CASTER.up(1), p);
                })
                .at(14, s -> Blinker.ambush(s, body(2), to.up(1.6), p)).record(50), Vfx.ACTIVE_BUDGET);
        V beside = dummy(1).add(new V(0.9, 0, 0));
        check("blink_ult", SkillScene.of("blink_ult").title("blink ult: swap").budget(Vfx.ULT_BUDGET).dummies(SkillScene.CASTER.add(new V(0.01, 0, 0)), dummy(0), dummy(2))
                .at(0, s -> Blinker.swap(s, SkillScene.CASTER, beside, SkillScene.CASTER.up(0.95), p)).record(40), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void chrono() throws Exception {
        Palette p = pal("chrono");
        check("chrono_active", SkillScene.of("chrono_active").title("chrono active: rewind").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Chrono.rewind(s, new V(2.5, 0, 6), new V(-1, 0, 1), p)).record(40), Vfx.ACTIVE_BUDGET);
        SkillScene u = SkillScene.of("chrono_ult").title("chrono ult: time stop").camera(HIGH, AIM).budget(Vfx.ULT_BUDGET)
                .at(0, s -> Chrono.stop(s, SkillScene.CASTER, 8, p));
        for (int i = 0; i < 40; i += 5) {
            long t = i;
            u.at(i, s -> {
                for (int k = 0; k < 3; k++) Chrono.dial(s, body(k), p, t);
            });
        }
        u.at(40, s -> {
            for (int k = 0; k < 3; k++) Chrono.resume(s, body(k), EYE, p);
        });
        check("chrono_ult", u.record(70), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void cloner() throws Exception {
        Palette p = pal("clone");
        V at = new V(2, 0, 0.3);
        check("clone_active", SkillScene.of("clone_active").title("clone active: split (+shatter at 20)").budget(Vfx.ACTIVE_BUDGET)
                .dummies(dummy(0), dummy(1), dummy(2), at)
                .at(0, s -> Vfx.dash(s, SkillScene.CASTER, at, p, 1.8))
                .at(2, s -> Cloner.stepOut(s, at, p))
                .at(20, s -> Cloner.shatter(s, at.up(1), at, 3, p)).record(50), Vfx.ACTIVE_BUDGET);
        SkillScene u = SkillScene.of("clone_ult").title("clone ult: mirror maze").budget(Vfx.ULT_BUDGET)
                .at(0, s -> Cloner.maze(s, SkillScene.CASTER, 4, p));
        List<V> spots = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            double a = Math.PI / 2 + Math.PI * 2 * i / 3;
            spots.add(new V(Math.cos(a) * 4, 0, Math.sin(a) * 4));
        }
        spots.add(SkillScene.CASTER);
        for (int i = 0; i < spots.size(); i++) {
            V v = spots.get(i);
            u.at(1 + 2 * i, s -> Cloner.stepOut(s, v, p));
        }
        check("clone_ult", u.record(40), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void frost() throws Exception {
        Palette p = pal("frost");
        V from = EYE.add(LOOK, 0.8).up(-0.2), hit = body(1), end = new V(0.4, 1.0, 16);
        SkillScene sc = SkillScene.of("frost_active").title("frost active: ice lance").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Frost.lanceCast(s, from, LOOK, p));
        List<V> path = flight(from, end, 2);
        V dir = end.sub(from).norm();
        boolean[] hitDone = {false};
        for (int i = 0; i < path.size(); i++) {
            V v = path.get(i);
            long t = i;
            boolean strike = !hitDone[0] && v.z() >= hit.z() - 0.5;
            if (strike) hitDone[0] = true;
            sc.at(i + 1, s -> {
                Frost.lanceFly(s, v, dir, p, t);
                if (strike) Frost.lanceHit(s, hit, EYE, p);
            });
        }
        sc.at(path.size() + 1, s -> Frost.lanceEnd(s, end, dir, p));
        check("frost_active", sc.record(path.size() + 35), Vfx.ACTIVE_BUDGET);
        SkillScene u = SkillScene.of("frost_ult").title("frost ult: ice prison").camera(HIGH, AIM).budget(Vfx.ULT_BUDGET)
                .at(0, s -> Frost.burst(s, SkillScene.CASTER, 8, p));
        for (int k = 0; k < 3; k++) {
            int kk = k;
            u.at(2 + k, s -> Vfx.pillar(s, dummy(kk), p, 0.75, 2.8, 3));
            u.at(40 + k, s -> Frost.shatter(s, body(kk), p));
        }
        check("frost_ult", u.record(75), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void thunder() throws Exception {
        Palette p = pal("thunder");
        V tip = EYE.add(LOOK, 1.2).up(-0.3);
        check("thunder_active", SkillScene.of("thunder_active").title("thunder active: chain").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> {
                    Thunder.chainCast(s, tip, LOOK, p);
                    Thunder.hop(s, tip, body(1), p);
                })
                .at(3, s -> Thunder.hop(s, body(1), body(0), p))
                .at(6, s -> Thunder.hop(s, body(0), body(2), p)).record(40), Vfx.ACTIVE_BUDGET);
        check("thunder_charge", SkillScene.of("thunder_charge").title("thunder passive: charge bolt").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Vfx.lightning(s, dummy(1), p, 6, 1)).record(30), Vfx.ACTIVE_BUDGET);
        V head = new V(0.45, 2.35, 0.45);
        SkillScene u = SkillScene.of("thunder_ult").title("thunder ult: storm").camera(new V(-7, 4, -4), new V(0.3, 3.5, 6)).budget(Vfx.ULT_BUDGET)
                .at(0, s -> Thunder.call(s, head, p));
        for (int w = 0; w < 3; w++) {
            boolean last = w == 2;
            u.at(w * 12, s -> {
                for (int k = 0; k < 3; k++) Thunder.bolt(s, dummy(k), p, k == 0, last);
            });
        }
        check("thunder_ult", u.record(70), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void smith() throws Exception {
        Palette p = pal("smith");
        check("smith_active", SkillScene.of("smith_active").title("smith active: slam").camera(new V(-5, 4.5, -2), new V(0, 0.5, 2.5)).budget(Vfx.ACTIVE_BUDGET)
                .dummies(new V(-1, 0, 3), new V(0.4, 0, 3.6), new V(1.4, 0, 2.6))
                .at(0, s -> Smith.lift(s, new V(0, 2.5, 0), p, 6))
                .at(6, s -> Smith.slam(s, SkillScene.CASTER, LOOK, 4, Math.toRadians(30), p)).record(45), Vfx.ACTIVE_BUDGET);
        V c = dummy(1);
        check("smith_ult", SkillScene.of("smith_ult").title("smith ult: anvil drop").camera(new V(-7, 6, -4), new V(0.3, 2, 7)).budget(Vfx.ULT_BUDGET)
                .at(6, s -> Smith.drop(s, c.up(7), c, p, 4))
                .at(10, s -> Smith.land(s, c, 3.5, p)).record(50), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void archer() throws Exception {
        Palette p = pal("archer");
        V nock = EYE.add(LOOK, 0.9).up(-0.15);
        SkillScene sc = SkillScene.of("archer_active").title("archer active: fan (+headshot)").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Archer.loose(s, nock, LOOK, p));
        V[] ends = {dummy(0).up(1.75), body(1), dummy(2).up(0.9)};
        for (int a = 0; a < 3; a++) {
            List<V> path = flight(nock, ends[a], 2.4);
            V dir = ends[a].sub(nock).norm();
            for (int i = 0; i < path.size(); i++) {
                V v = path.get(i);
                long t = i;
                sc.at(i + 1, s -> Archer.streak(s, v, dir, p, true, t));
            }
            V e = ends[a];
            if (a == 0) sc.at(path.size() + 1, s -> Archer.headshot(s, e, EYE));
            else sc.at(path.size() + 1, s -> Vfx.strike(s, e, EYE.sub(e), p, 1));
        }
        check("archer_active", sc.record(40), Vfx.ACTIVE_BUDGET);
        V c = new V(0, 0, 9);
        SkillScene u = SkillScene.of("archer_ult").title("archer ult: arrow rain").camera(new V(-6, 7, -5), new V(0, 2, 8)).budget(Vfx.ULT_BUDGET)
                .at(0, s -> {
                    Archer.volley(s, EYE, c, p);
                    Archer.storm(s, c, 5, p, 60);
                });
        java.util.Random rnd = new java.util.Random(3);
        for (int v = 0; v < 12; v++)
            for (int k = 0; k < 3; k++) {
                double a = rnd.nextDouble() * Math.PI * 2, d = 5 * Math.sqrt(rnd.nextDouble());
                V ground = c.add(new V(Math.cos(a) * d, 0, Math.sin(a) * d));
                V sky = ground.add(new V(rnd.nextDouble() - 0.5, 8, rnd.nextDouble() - 0.5));
                List<V> path = flight(sky, ground, 1.8);
                V dir = ground.sub(sky).norm();
                for (int i = 0; i < path.size(); i++) {
                    V at = path.get(i);
                    long t = i;
                    u.at(v * 5 + i + 1, s -> Archer.streak(s, at, dir, p, false, t));
                }
                u.at(v * 5 + path.size() + 1, s -> Archer.thud(s, ground, p));
            }
        check("archer_ult", u.record(90), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void venom() throws Exception {
        Palette p = pal("venom");
        V hand = EYE.add(LOOK, 0.7).up(-0.3), land = dummy(1).up(0.1);
        SkillScene sc = SkillScene.of("venom_active").title("venom active: flask pool").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Venom.toss(s, hand, LOOK, p));
        List<V> path = flight(hand, land, 0.9);
        for (int i = 0; i < path.size(); i++) {
            V v = path.get(i).up(Math.sin(Math.PI * (i + 1) / path.size()) * 1.2);
            long t = i;
            sc.at(i + 1, s -> Venom.fly(s, v, p, t));
        }
        int t0 = path.size() + 1;
        sc.at(t0, s -> Venom.splash(s, dummy(1), 3, p));
        for (int t = 5; t < 60; t++) {
            long age = t;
            sc.at(t0 + t, s -> Venom.fumes(s, dummy(1), 3, p, age));
        }
        sc.at(t0 + 20, s -> Venom.pop(s, dummy(1).add(new V(0.8, 0.4, 0.3)), p));
        check("venom_active", sc.record(t0 + 70), Vfx.ACTIVE_BUDGET);
        SkillScene u = SkillScene.of("venom_ult").title("venom ult: toxic burst").camera(HIGH, AIM).budget(Vfx.ULT_BUDGET)
                .at(0, s -> {
                    Vfx.shockwave(s, SkillScene.CASTER, p, 12, 7);
                    for (int k = 0; k < 3; k++) Vfx.gather(s, body(k), p, 1.1, 5);
                });
        for (int k = 0; k < 3; k++) {
            int kk = k;
            u.at(5 + k, s -> Vfx.explosion(s, body(kk), p, 1.6));
        }
        check("venom_ult", u.record(45), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void bomber() throws Exception {
        Palette p = pal("bomber");
        V from = EYE.add(LOOK, 0.8);
        SkillScene sc = SkillScene.of("bomber_active").title("bomber active: bouncing keg").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Vfx.muzzle(s, from, LOOK, p));
        V[] stops = {from, new V(0, 0.1, 3.5), new V(0.1, 0.1, 5.5), new V(0.3, 0.4, 6.4)};
        int t = 1;
        for (int k = 0; k + 1 < stops.length; k++) {
            List<V> path = flight(stops[k], stops[k + 1], 0.8);
            for (V v : path) {
                V top = v.up(0.35 + (k < 2 ? 0.6 * Math.sin(Math.PI * path.indexOf(v) / path.size()) : 0));
                sc.at(t++, s -> Bomber.fuse(s, top, p));
            }
            V b = stops[k + 1];
            if (k < 2) sc.at(t, s -> Bomber.bounce(s, b, p));
        }
        sc.at(t, s -> Bomber.boom(s, stops[3], dummy(1), 3, p, false));
        check("bomber_active", sc.record(t + 40), Vfx.ACTIVE_BUDGET);
        check("bomber_charge", SkillScene.of("bomber_charge").title("bomber passive: charge blast").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Bomber.boom(s, body(1), dummy(1), 2, p, false)).record(30), Vfx.ACTIVE_BUDGET);
        SkillScene u = SkillScene.of("bomber_ult").title("bomber ult: carpet bombing").camera(new V(-8, 7, -3), new V(0, 1, 9)).budget(Vfx.ULT_BUDGET);
        for (int i = 0; i < 6; i++) {
            V at = new V(0, 0, 3 + 13.0 * i / 5);
            boolean last = i == 5;
            u.at(i * 2, s -> Bomber.drop(s, at, p));
            u.at(i * 2 + 3, s -> Bomber.boom(s, at.up(0.5), last ? at : null, 2.5, p, true));
        }
        check("bomber_ult", u.record(55), Vfx.ULT_BUDGET);
        done();
    }

    private void done() {
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }
}
