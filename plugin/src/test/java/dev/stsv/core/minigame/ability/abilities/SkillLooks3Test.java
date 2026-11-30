package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.FxRecorder;
import dev.stsv.core.minigame.ability.kit.SkillScene;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static dev.stsv.core.minigame.ability.kit.SkillScene.CASTER;
import static dev.stsv.core.minigame.ability.kit.SkillScene.EYE;
import static dev.stsv.core.minigame.ability.kit.SkillScene.LOOK;
import static dev.stsv.core.minigame.ability.kit.SkillScene.body;
import static dev.stsv.core.minigame.ability.kit.SkillScene.dummy;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The skill looks of gambler, disguise, curse, mirror, vampire, meteor, skyblade, phoenix, dragon and illusion, drawn
 * as the match draws them (the abilities' own static look methods, at their params' timings) into scenes for
 * tools/abilityfx/skill_preview.py (build/skillfx/&lt;id&gt;_active.json, &lt;id&gt;_ult.json); each kept within its
 * budget and over in the end. Display-entity models (die, cards, masks, props, mirror panes and shards, the meteor's
 * rock, swords, wings, dragons, clones) are not drawn here.
 */
class SkillLooks3Test {

    static final V HIGH = new V(3, 8, -9), AIM = new V(0, 0.5, 2);
    private final List<String> wrong = new ArrayList<>();

    private void check(String name, FxRecorder r, int budget) {
        if (r.worst() > budget) wrong.add(name + ": " + r.worst() + " in one tick (budget " + budget + ")");
        if (!r.idle()) wrong.add(name + ": still drawing after the scene");
        System.out.println("[skillfx] " + name + " peak " + r.worst() + " events " + r.events.size());
    }

    private void done() {
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void meteor() throws Exception {
        Palette p = SkillLooks1Test.pal("meteor");
        V tip = EYE.add(LOOK, 0.9).up(0.45), g = dummy(1);
        check("meteor_active", SkillScene.of("meteor_active").title("meteor active: falling star (+ mark nova at 22)").camera(new V(-7, 5, -4), new V(0.3, 3, 6))
                .budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Vfx.gather(s, tip, p, 0.8, 4))
                .at(0, s -> Meteor.star(s, Meteor.sky(g, CASTER, false), g, p, 2.5, 8, false, null))
                .at(20, s -> Meteor.thread(s, tip, dummy(2).up(2.4), p, 3))
                .at(25, s -> Meteor.nova(s, dummy(2).up(2.4), body(2), EYE, p)).record(60), Vfx.ACTIVE_BUDGET);
        check("meteor_ult", SkillScene.of("meteor_ult").title("meteor ult: great star").camera(new V(-9, 6, -5), new V(0.3, 3, 7)).budget(Vfx.ULT_BUDGET)
                .at(0, s -> Vfx.pulse(s, tip, V.UP, p, 1.2, 4))
                .at(0, s -> Meteor.star(s, Meteor.sky(g, CASTER, true), g, p, 5, 10, true, null)).record(60), Vfx.ULT_BUDGET);
        done();
    }

    /** n points from a to b, one a tick (the last is b). */
    static List<V> path(V a, V b, int n) {
        List<V> out = new ArrayList<>();
        for (int i = 1; i <= n; i++) out.add(a.lerp(b, (double) i / n));
        return out;
    }

    @Test
    void gambler() throws Exception {
        Palette p = SkillLooks1Test.pal("gambler");
        V from = EYE.add(LOOK, 0.6).up(-0.3), land = new V(0, 0.19, 2.4);
        SkillScene sc = SkillScene.of("gambler_active").title("gambler active: die (6 -> gold card; 5 at 40)").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Vfx.pulse(s, from, LOOK, p, 0.6, 3));
        for (int i = 0; i < 12; i++) {
            double t = (i + 1) / 12.0, h = t < 0.65 ? Math.sin(t / 0.65 * Math.PI) * 0.9 : Math.sin((t - 0.65) / 0.35 * Math.PI) * 0.25;
            V at = from.lerp(land, t);
            V on = new V(at.x(), from.y() + (land.y() - from.y()) * Math.min(1, t / 0.65) + h, at.z());
            boolean skip = h < 0.08 && i % 2 == 0;
            sc.at(i + 1, s -> Gambler.hop(s, on, p, skip));
        }
        sc.at(12, s -> Gambler.land(s, land, EYE, p, 6));
        V hand = EYE.add(body(1).sub(EYE).norm(), 0.6);
        sc.at(18, s -> Vfx.pulse(s, hand, body(1).sub(EYE), Gambler.LUCKY, 0.8, 3));
        List<V> fly = path(hand, body(1), 5);
        for (int i = 0; i < fly.size(); i++) {
            V v = fly.get(i);
            sc.at(19 + i, s -> Gambler.cardTrail(s, v, Gambler.LUCKY));
        }
        sc.at(24, s -> Vfx.strike(s, body(1), EYE, Gambler.LUCKY, 2));
        sc.at(40, s -> Gambler.land(s, land, EYE, p, 5));
        sc.at(46, s -> {
            Gambler.fireworks(s, CASTER, EYE, p, 6);
            Vfx.strike(s, body(2), CASTER.up(1), p, 1);
        });
        check("gambler_active", sc.record(80), Vfx.ACTIVE_BUDGET);
        check("gambler_ult", SkillScene.of("gambler_ult").title("gambler ult: all in (jackpot)").camera(HIGH, AIM).budget(Vfx.ULT_BUDGET)
                .at(0, s -> Vfx.gather(s, CASTER.up(1.1), p, 1.8, 12))
                .at(12, s -> {
                    Gambler.allIn(s, CASTER, EYE, Gambler.LUCKY, 10, true);
                    Vfx.aura(s, () -> CASTER, Gambler.LUCKY, 1.9, 40);
                })
                .at(14, s -> {
                    for (int i = 0; i < 3; i++) Vfx.strike(s, body(i), CASTER.up(1), Gambler.LUCKY, 2);
                }).record(60), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void disguise() throws Exception {
        Palette p = SkillLooks1Test.pal("disguise"), theirs = Palette.of(0xFF6A1F);
        check("disguise_active", SkillScene.of("disguise_active").title("disguise active: smoke bomb (+unmask 24, ambush 28)").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Disguise.smokeBomb(s, CASTER, p))
                .at(24, s -> Disguise.pop(s, CASTER, EYE.add(LOOK, 3), p))
                .at(28, s -> Disguise.ambush(s, body(1), CASTER.up(1), p)).record(60), Vfx.ACTIVE_BUDGET);
        V mFrom = body(1).up(0.5), mTo = CASTER.up(1.45);
        SkillScene u = SkillScene.of("disguise_ult").title("disguise ult: steal (pyro's colour)").budget(Vfx.ULT_BUDGET)
                .at(0, s -> {
                    Vfx.strike(s, body(1), CASTER.up(0.95), theirs, 1.5);
                    Vfx.aura(s, () -> dummy(1), theirs, 1.9, 30);
                });
        for (int i = 0; i < 8; i++) {
            double k = (i + 1) / 8.0;
            V at = mFrom.lerp(mTo, k).up(Math.sin(k * Math.PI) * 1.2);
            u.at(i + 1, s -> Disguise.streak(s, at, theirs));
        }
        u.at(8, s -> {
            Disguise.worn(s, CASTER, EYE.add(LOOK, 3), theirs);
            Vfx.aura(s, () -> CASTER, theirs, 1.9, 24);
        });
        check("disguise_ult", u.record(50), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void curse() throws Exception {
        Palette p = SkillLooks1Test.pal("curse");
        SkillScene sc = SkillScene.of("curse_active").title("curse active: hex (+ticks)").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Curse.hex(s, EYE.add(LOOK, 0.6).up(-0.3), body(1), p));
        for (int t = 10; t <= 50; t += 10) sc.at(t, s -> Curse.bite(s, body(1), p));
        for (int t = 6; t <= 54; t += 6) sc.at(t, s -> Curse.wisp(s, dummy(1), p));
        check("curse_active", sc.record(60), Vfx.ACTIVE_BUDGET);
        SkillScene u = SkillScene.of("curse_ult").title("curse ult: ban (+breach at 30)").camera(HIGH, AIM).budget(Vfx.ULT_BUDGET)
                .at(0, s -> Curse.seal(s, CASTER, p, 10));
        for (int i = 0; i < 3; i++) {
            V b = body(i);
            u.at(4 + 2 * i, s -> Curse.bind(s, b, p));
        }
        u.at(30, s -> Curse.breach(s, body(0), dummy(0), p));
        check("curse_ult", u.record(60), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void mirror() throws Exception {
        Palette p = SkillLooks1Test.pal("mirror");
        V c = new V(0, 0, 1.6), right = new V(-1, 0, 0);
        SkillScene sc = SkillScene.of("mirror_active").title("mirror active: wall (+shard back at 14, shatter at 40)").camera(new V(4, 3.5, -5), new V(0, 1.2, 3))
                .budget(Vfx.ACTIVE_BUDGET).at(0, s -> Mirror.rise(s, c, right, 1.5, 2.6, p));
        for (int i = 0; i < 40; i++) {
            int ii = i;
            sc.at(i, s -> Mirror.sheen(s, c.up(0).add(LOOK, -0.1), right, 1.5, 2.6, ii, p));
        }
        V hitAt = new V(0.6, 1.3, 1.7);
        sc.at(14, s -> {
            s.spawn(Vfx.Kind.FLASH, hitAt, 1, 0, 0, p.body());
            Vfx.pulse(s, hitAt, body(2).sub(hitAt), p, 0.9, 3);
        });
        List<V> fly = path(hitAt, body(2), 4);
        for (int i = 0; i < fly.size(); i++) {
            V v = fly.get(i);
            sc.at(15 + i, s -> Mirror.glint(s, v, p));
        }
        sc.at(19, s -> Vfx.strike(s, body(2), hitAt, p, 1));
        sc.at(40, s -> Mirror.shatter(s, c.up(1.3), EYE, p));
        check("mirror_active", sc.record(70), Vfx.ACTIVE_BUDGET);
        V[] near = {new V(-2.2, 0, 3), new V(0.3, 0, 4), new V(2.6, 0, 3.2)};
        SkillScene u = SkillScene.of("mirror_ult").title("mirror ult: payback (+return at 30)").camera(HIGH, AIM).budget(Vfx.ULT_BUDGET).dummies(near)
                .at(0, s -> {
                    Mirror.burst(s, CASTER, EYE.add(LOOK, 4), p, 5);
                    Vfx.orbit(s, () -> CASTER.up(0.95), p, 1.3, 3, 60);
                });
        for (V d : near) u.at(2, s -> Vfx.strike(s, d.up(0.95), CASTER.up(0.95), p, 2));
        u.at(30, s -> Mirror.retort(s, CASTER.up(0.95), near[1].up(0.95), p, true));
        check("mirror_ult", u.record(70), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void vampire() throws Exception {
        Palette p = SkillLooks1Test.pal("vampire");
        V end = new V(0, 0, 6), f = LOOK;
        SkillScene sc = SkillScene.of("vampire_active").title("vampire active: bat swarm dash").budget(Vfx.ACTIVE_BUDGET)
                .dummies(new V(0.6, 0, 3.5), new V(-2.2, 0, 7), new V(2.6, 0, 7))
                .at(0, s -> Vampire.takeoff(s, CASTER, p));
        for (int i = 0; i < 5; i++) {
            V at = CASTER.lerp(end, (i + 1) / 5.0);
            int ii = i;
            sc.at(i, s -> Vampire.swarm(s, at, f, 7, ii, p));
        }
        V hit = new V(0.6, 0.95, 3.5);
        sc.at(3, s -> Vfx.strike(s, hit, new V(0, 1, 3.6), p, 1));
        sc.at(4, s -> Vampire.drink(s, hit, new V(0, 0.95, 4.8), p, 3));
        sc.at(5, s -> {
            Vfx.dash(s, CASTER, end, p, 1.8);
            Vampire.scatter(s, end, p);
        });
        check("vampire_active", sc.record(45), Vfx.ACTIVE_BUDGET);
        SkillScene u = SkillScene.of("vampire_ult").title("vampire ult: blood night").camera(HIGH, AIM).budget(Vfx.ULT_BUDGET)
                .at(0, s -> Vampire.nightfall(s, CASTER, p, 7));
        for (int t = 0; t < 60; t++) {
            long age = t;
            u.at(t, s -> Vampire.night(s, CASTER, p, 7, age));
        }
        for (int t = 10; t < 60; t += 10) for (int i = 0; i < 3; i++) {
            V b = body(i);
            u.at(t, s -> {
                Vampire.drink(s, b, CASTER.up(0.95), p, 8);
                Vfx.strike(s, b, CASTER.up(0.95), p, 0.8);
            });
        }
        u.at(60, s -> {
            Vampire.dawn(s, CASTER, p, 7);
            Vfx.aura(s, () -> CASTER, p, 1.9, 30);
        });
        check("vampire_ult", u.record(95), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void skyblade() throws Exception {
        Palette p = SkillLooks1Test.pal("skyblade");
        V[] fan = {new V(0, 2.05, -0.55), new V(0.75, 1.75, -0.6), new V(-0.75, 1.75, -0.6)};
        SkillScene sc = SkillScene.of("skyblade_active").title("skyblade active: swords (+forge at 50)").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> {
                    Skyblade.point(s, EYE.add(LOOK, 1).up(-0.3), body(1), p);
                    for (V v : fan) s.spawn(Vfx.Kind.FLASH, v, 1, 0, 0, p.body());
                });
        for (int k = 0; k < 3; k++) {
            V from = fan[k];
            int t0 = 2 + k * 4;
            sc.at(t0, s -> Vfx.pulse(s, from, body(1).sub(from), p, 0.7, 3));
            List<V> fly = path(from, body(1), (int) Math.ceil(body(1).sub(from).len() / 1.4));
            for (int i = 0; i < fly.size(); i++) {
                V prev = i == 0 ? from : fly.get(i - 1), at = fly.get(i);
                sc.at(t0 + 1 + i, s -> Skyblade.streak(s, prev, at, p));
            }
            V last = fly.get(fly.size() - 2);
            sc.at(t0 + 1 + fly.size(), s -> Skyblade.pierce(s, body(1), last, dummy(1), p));
        }
        sc.at(50, s -> Skyblade.forge(s, fan[0], p));
        check("skyblade_active", sc.record(70), Vfx.ACTIVE_BUDGET);
        V to = new V(0, 0, 10);
        V[] line = {new V(0.4, 0, 4), new V(-0.5, 0, 7)};
        SkillScene u = SkillScene.of("skyblade_ult").title("skyblade ult: one cut").camera(new V(-7, 3.5, 2), new V(0, 1, 5)).budget(Vfx.ULT_BUDGET).dummies(line)
                .at(0, s -> Skyblade.cut(s, CASTER, to, p));
        for (V d : line) u.at(2, s -> Vfx.strike(s, d.up(0.95), d.up(0.95).add(LOOK, -1).up(0.6), p, 2));
        check("skyblade_ult", u.record(40), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void phoenix() throws Exception {
        Palette p = SkillLooks1Test.pal("phoenix");
        V end = new V(0, 0, 10);
        SkillScene sc = SkillScene.of("phoenix_active").title("phoenix active: wings of fire (+burning strip)").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> {
                    Vfx.pulse(s, CASTER.up(0.2), V.UP, p, 1.8, 4);
                    s.spawn(Vfx.Kind.FLAME, CASTER.up(1.3), 10, 0.5, 0.06, 0);
                });
        List<V> trail = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            V at = CASTER.lerp(end, (i + 1) / 8.0);
            trail.add(at);
            sc.at(i, s -> Phoenix.wake(s, at, LOOK, p, 1));
        }
        sc.at(5, s -> Vfx.strike(s, body(1), new V(0, 1, 6.2), p, 1));
        sc.at(8, s -> Vfx.dash(s, CASTER, end, p, 1.9));
        for (int t = 0; t < 60; t += 2) {
            int tt = t;
            sc.at(t + 1, s -> {
                for (int k = 0; k < trail.size(); k++) if ((k + tt / 2) % 2 == 0 && k <= tt) Phoenix.burn(s, trail.get(k), p);
            });
        }
        check("phoenix_active", sc.record(70), Vfx.ACTIVE_BUDGET);
        SkillScene u = SkillScene.of("phoenix_ult").title("phoenix ult: take-off, fire drops").camera(new V(-9, 6, -6), new V(0, 3, 5)).budget(Vfx.ULT_BUDGET)
                .at(0, s -> Phoenix.rebirth(s, CASTER, p, 4));
        for (int t = 1; t < 80; t++) {
            V at = new V(0, Math.min(6, t * 0.5), t * 0.12);
            int tt = t;
            u.at(t, s -> {
                Phoenix.wake(s, at, LOOK, p, 1.6);
                if (tt >= 6 && (tt - 6) % 10 == 0) Phoenix.dive(s, at.up(0.4), new V(at.x(), 0, at.z() + 1.5), p, 2.5);
            });
        }
        check("phoenix_ult", u.record(100), Vfx.ULT_BUDGET);
        check("phoenix_revive", SkillScene.of("phoenix_revive").title("phoenix passive: to ashes, rebirth at 30").budget(Vfx.ULT_BUDGET)
                .at(0, s -> Vfx.explosion(s, new V(0, 1, 3), p, 1.3))
                .at(4, s -> Vfx.gather(s, new V(0, 0.5, 3), p, 1.6, 26))
                .at(30, s -> Phoenix.rebirth(s, new V(0, 0, 3), p, 3)).record(60), Vfx.ULT_BUDGET);
        done();
    }

    @Test
    void dragon() throws Exception {
        Palette p = SkillLooks1Test.pal("dragon");
        V jaws = new V(-0.48, 1.62, 0.35), dir = new V(0, -0.08, 1).norm();
        SkillScene sc = SkillScene.of("dragon_active").title("dragon active: whelp's breath").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> {
                    Vfx.pulse(s, jaws, dir, p, 0.8, 3);
                    s.spawn(Vfx.Kind.FLASH, jaws, 1, 0, 0, p.body());
                });
        for (int t = 0; t < 20; t++) {
            int tt = t;
            sc.at(t, s -> {
                Dragon.fire(s, jaws, dir, p, 7, Math.toRadians(25), 4);
                if (tt % 5 == 0) Dragon.scorch(s, body(1), jaws, p);
            });
        }
        check("dragon_active", sc.record(45), Vfx.ACTIVE_BUDGET);
        V mouth = new V(0, 2.3, 1.27), d2 = new V(0, -0.12, 1);
        SkillScene u = SkillScene.of("dragon_ult").title("dragon ult: great dragon's breath").camera(new V(-8, 5, -6), new V(0, 1.5, 6)).budget(Vfx.ULT_BUDGET)
                .at(0, s -> Vfx.shockwave(s, CASTER, p, 4, 5));
        for (int t = 0; t < 40; t++) {
            int tt = t;
            u.at(t, s -> {
                Dragon.fire(s, mouth, d2, p, 12, Math.toRadians(35), 8);
                if (tt % 5 == 0) for (int i = 0; i < 3; i++) Dragon.scorch(s, body(i), mouth, p);
            });
        }
        check("dragon_ult", u.record(60), Vfx.ULT_BUDGET);
        check("dragon_scales", SkillScene.of("dragon_scales").title("dragon passive: scales flare").budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Vfx.dome(s, body(1), p, 0.8, 6, true)).record(20), Vfx.ACTIVE_BUDGET);
        done();
    }

    @Test
    void illusion() throws Exception {
        Palette p = SkillLooks1Test.pal("illusion");
        SkillScene sc = SkillScene.of("illusion_active").title("illusion active: scatter (fakes, as their viewers see them)").camera(HIGH, AIM)
                .budget(Vfx.ACTIVE_BUDGET).at(0, s -> Illusion.mirage(s, CASTER, EYE.add(LOOK, 4), p, 3));
        V[] run = {new V(-1, 0, 0.6).norm(), new V(0, 0, -1), new V(1, 0, 0.6).norm()};
        for (V r : run) {
            for (int t = 5; t < 40; t += 6) {
                V a = r.mul((t - 5) * 0.28), b = r.mul(t * 0.28);
                sc.at(t, s -> Vfx.dash(s, a, b, p, 1.8));
            }
            sc.at(40, s -> Illusion.gone(s, r.mul(40 * 0.28), EYE, p));
        }
        check("illusion_active", sc.record(60), Vfx.ACTIVE_BUDGET);
        SkillScene u = SkillScene.of("illusion_ult").title("illusion ult: all of me (copies burst)").budget(Vfx.ULT_BUDGET)
                .at(0, s -> Illusion.mirage(s, CASTER, EYE.add(LOOK, 4), p, 4));
        for (int i = 0; i < 3; i++) {
            V a = new V(Math.sin(Math.PI * 2 * i / 3) * 1.2, 0, Math.cos(Math.PI * 2 * i / 3) * 1.2), goal = dummy(i);
            int n = (int) Math.ceil((goal.sub(a).len() - 1.6) / 0.6);
            V stop = a.lerp(goal, 1 - 1.6 / goal.sub(a).len());
            for (int t = 0; t < n; t++) {
                V x = a.lerp(stop, (double) t / n), y = a.lerp(stop, (t + 1.0) / n);
                u.at(t + 1, s -> Illusion.chase(s, x, y, p));
            }
            u.at(n + 1, s -> Illusion.burst(s, stop.up(1), EYE, p, 2.5));
        }
        check("illusion_ult", u.record(50), Vfx.ULT_BUDGET);
        done();
    }
}
