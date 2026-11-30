package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.AbilitySpec;
import dev.stsv.core.minigame.ability.kit.FxRecorder;
import dev.stsv.core.minigame.ability.kit.Params;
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

import static dev.stsv.core.minigame.ability.kit.SkillScene.CASTER;
import static dev.stsv.core.minigame.ability.kit.SkillScene.EYE;
import static dev.stsv.core.minigame.ability.kit.SkillScene.LOOK;
import static dev.stsv.core.minigame.ability.kit.SkillScene.body;
import static dev.stsv.core.minigame.ability.kit.SkillScene.dummy;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The skills of angler, courier, wind, shadow, builder, farmer, earth, gravity, guardian and miner, drawn through the
 * same pure look methods the abilities call in a match, recorded to build/skillfx/&lt;id&gt;_active|ult.json for
 * tools/abilityfx/skill_preview.py; each kept within its budget and over in the end.
 */
class SkillFxGroup2Test {

    private static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("stsv/abilities");
    private final List<String> wrong = new ArrayList<>();

    private static AbilitySpec spec(String id) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(Files.readString(PACK.resolve(id + ".yml")));
        return AbilitySpec.parse(id, y);
    }

    private void check(String name, FxRecorder r, int budget) {
        if (r.worst() > budget) wrong.add(name + ": " + r.worst() + " a tick (budget " + budget + ")");
        if (r.events.size() < 40) wrong.add(name + ": draws too little (" + r.events.size() + ")");
        if (!r.idle()) wrong.add(name + ": still drawing after the scene");
    }

    private void active(String name, SkillScene sc, int ticks) throws Exception {
        check(name, sc.budget(Vfx.ACTIVE_BUDGET).record(ticks), Vfx.ACTIVE_BUDGET);
    }

    private void ult(String name, SkillScene sc, int ticks) throws Exception {
        check(name, sc.budget(Vfx.ULT_BUDGET).record(ticks), Vfx.ULT_BUDGET);
    }

    @Test
    void earth() throws Exception {
        AbilitySpec sp = spec("earth");
        Palette p = sp.palette();
        Params n = sp.params();
        SkillScene a = SkillScene.of("earth_active").title("땅 솟구침").at(0, s -> Earth.punchFx(s, p, CASTER, LOOK));
        int steps = (int) Math.ceil(n.num("rise_length")), over = n.ticks("rise_seconds");
        for (int i = 0; i < steps; i++) {
            int ii = i, k = 1 + (int) Math.round((double) i * over / steps);
            V g = new V(0.3, 0, i + 1.2);
            a.at(k, s -> Earth.riseFx(s, p, g, LOOK, ii));
            if (i == 5) a.at(k, s -> Vfx.strike(s, body(1), g.up(-0.5), p, 1));
        }
        active("earth_active", a, 40);
        double r = n.num("quake_radius");
        int gap = n.ticks("quake_interval");
        ult("earth_ult", SkillScene.of("earth_ult").title("지진").dummies(new V(-2, 0, 3), new V(1.5, 0, 4.5), new V(3.5, 0, 1.5))
                .camera(new V(6, 6, -8), new V(0, 0, 1))
                .at(0, s -> Earth.quakeFx(s, p, CASTER, r, false))
                .at(gap, s -> Earth.quakeFx(s, p, CASTER, r, true))
                .at(gap + 1, s -> {
                    for (V d : new V[]{new V(-2, 0, 3), new V(1.5, 0, 4.5), new V(3.5, 0, 1.5)}) Vfx.strike(s, d.up(0.95), d.up(-0.6), p, 1.6);
                }), 40);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void gravity() throws Exception {
        AbilitySpec sp = spec("gravity");
        Palette p = sp.palette();
        Params n = sp.params();
        int life = n.ticks("orb_seconds");
        V start = EYE.add(LOOK, 1.2);
        SkillScene a = SkillScene.of("gravity_active").title("중력 구체").camera(new V(7, 4, -1), new V(0, 1, 5)).at(0, s -> Gravity.castFx(s, p, start));
        for (int i = 0; i < life; i++) {
            int ii = i;
            V at = start.add(LOOK, Math.min(i * n.num("orb_speed"), 7));
            a.at(i, s -> Gravity.orbFx(s, p, at, n.num("orb_pull_radius"), ii));
        }
        a.at(life, s -> Gravity.collapseFx(s, p, start.add(LOOK, 7), n.num("orb_burst_radius")));
        active("gravity_active", a, life + 16);
        V c = new V(0.3, 0, 6.5);
        int up = n.ticks("lift_seconds");
        SkillScene u = SkillScene.of("gravity_ult").title("들었다 내리꽂기").camera(new V(8, 4, -3), new V(0.3, 2, 6.5)).at(0, s -> Gravity.liftFx(s, p, c, n.num("lift_radius"), up));
        for (int d = 0; d < 3; d++) {
            V feet = dummy(d);
            int[] left = {up};
            u.at(0, s -> Vfx.orbit(s, () -> left[0]-- > 0 ? feet.up(0.95 + 0.18 * (up - left[0])) : null, p, 0.8, 3, up));
            for (int k = 0; k < 3; k++) {
                int kk = k;
                u.at(up + k, s -> Gravity.dropFx(s, p, feet.up(0.95 + 2.5 * (1 - kk / 3.0))));
            }
            u.at(up + 3, s -> Gravity.slamFx(s, p, feet));
        }
        ult("gravity_ult", u, up + 24);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void guardian() throws Exception {
        AbilitySpec sp = spec("guardian");
        Palette p = sp.palette();
        Params n = sp.params();
        V mid = CASTER.up(0.95);
        SkillScene a = SkillScene.of("guardian_active").title("보호막").camera(new V(3.5, 2.6, -4.5), new V(0, 1, 1)).at(0, s -> Guardian.raiseFx(s, p, CASTER));
        for (int t = 1; t < 32; t++) {
            long now = t;
            a.at(t, s -> Guardian.barrierFx(s, p, mid, now));
        }
        a.at(14, s -> Guardian.blockedFx(s, p, mid, new V(0.3, 1.3, 3)));
        a.at(32, s -> Guardian.shatterFx(s, p, mid));
        active("guardian_active", a, 48);
        V[] near = {new V(-2.3, 0, 2.2), new V(0.5, 0, 3.2), new V(2.8, 0, 1.2)};
        SkillScene u = SkillScene.of("guardian_ult").title("철벽").dummies(near).camera(new V(6, 5, -7), new V(0, 1, 1))
                .at(0, s -> Guardian.slamFx(s, p, CASTER, n.num("steel_radius")))
                .at(0, s -> Guardian.raiseFx(s, p, CASTER))
                .at(1, s -> {
                    for (V d : near) Vfx.strike(s, d.up(0.95), CASTER.up(1), p, 1.5);
                });
        for (int t = 1; t < 30; t++) {
            long now = t;
            u.at(t, s -> Guardian.barrierFx(s, p, mid, now));
        }
        ult("guardian_ult", u, 40);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void shadow() throws Exception {
        AbilitySpec sp = spec("shadow");
        Palette p = sp.palette();
        Params n = sp.params();
        active("shadow_active", SkillScene.of("shadow_active").title("그림자 숨기 / 기습으로 나옴").camera(new V(3.5, 2.6, -4.5), new V(0, 1, 2))
                .at(0, s -> Shadow.hideFx(s, p, CASTER))
                .at(24, s -> Shadow.emergeFx(s, p, new V(0, 0, 3), true))
                .at(24, s -> Shadow.cutFx(s, p, body(1), new V(0, 1.62, 3), false)), 44);
        int gap = n.ticks("execute_gap"), cuts = n.integer("execute_cuts");
        SkillScene u = SkillScene.of("shadow_ult").title("처형").camera(new V(7, 5, -3), new V(0.3, 1, 6));
        V[] at = {CASTER};
        for (int i = 0; i < cuts; i++) {
            int ii = i;
            V spot = dummy(i % 3).add(new V(0, 0, 1.3)), from = at[0];
            at[0] = spot;
            u.at(i * gap, s -> Vfx.dash(s, from, spot, p, 1.8));
            u.at(i * gap + 1, s -> Shadow.cutFx(s, p, body(ii % 3), spot.up(1.62), ii == cuts - 1));
        }
        ult("shadow_ult", u, 40);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void wind() throws Exception {
        AbilitySpec sp = spec("wind");
        Palette p = sp.palette();
        Params n = sp.params();
        active("wind_active", SkillScene.of("wind_active").title("돌풍")
                .at(0, s -> Wind.gustFx(s, p, CASTER, LOOK, n.num("gust_length"), Math.toRadians(n.num("gust_angle") / 2)))
                .at(2, s -> {
                    Vfx.strike(s, body(0), EYE, p, 0.9);
                    Vfx.strike(s, body(2), EYE, p, 0.9);
                })
                .at(12, s -> Wind.landFx(s, p, new V(0, 0, 3.5), n.num("land_radius"))), 32);
        double r = n.num("tornado_radius");
        int t = n.ticks("tornado_seconds");
        V c = new V(0.3, 0, 7);
        ult("wind_ult", SkillScene.of("wind_ult").title("회오리").camera(new V(9, 5, -4), new V(0.3, 2.5, 7))
                .at(0, s -> Wind.tornadoFx(s, p, c, r, t))
                .at(t, s -> {
                    Wind.slamFx(s, p, c, r);
                    for (int i = 0; i < 3; i++) Vfx.strike(s, body(i), body(i).up(2), p, 1.4);
                }), t + 16);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void courier() throws Exception {
        AbilitySpec sp = spec("courier");
        Palette p = sp.palette();
        Params n = sp.params();
        int ticks = n.ticks("dash_seconds");
        double step = n.num("dash_distance") / ticks;
        SkillScene a = SkillScene.of("courier_active").title("돌진").camera(new V(6, 3, -2), new V(0, 1, 4)).at(0, s -> Courier.pushFx(s, p, CASTER, LOOK));
        for (int i = 0; i < 3; i++) {
            int ii = i;
            a.at(i, s -> Courier.chargeFx(s, p, new V(0.2, 0, step * ii), LOOK, ii));
        }
        V stop = new V(0.2, 0, step * 3);
        a.at(3, s -> {
            Vfx.strike(s, body(1), stop.up(1.62), p, 1.2);
            Courier.trailFx(s, p, CASTER, stop);
        });
        int[] stars = {n.ticks("dash_stun")};
        a.at(12, s -> Vfx.orbit(s, () -> stars[0]-- > 0 ? dummy(1).up(2.05) : null, p, 0.45, 3, 10));
        active("courier_active", a, 32);
        SkillScene u = SkillScene.of("courier_ult").title("당일 배송").camera(new V(6, 3, -3), new V(0, 1, 4))
                .at(0, s -> Courier.hornFx(s, p, CASTER))
                .at(0, s -> Vfx.aura(s, () -> new V(0.2, 0, Math.min(7.6, 0.2 + 2.5 * s.now())), p, 1.9, 30))
                .at(0, s -> Courier.pushFx(s, p, CASTER, LOOK));
        for (int i = 0; i < 3; i++) {
            int ii = i;
            u.at(i, s -> Courier.chargeFx(s, p, new V(0.2, 0, step * 1.4 * ii), LOOK, ii));
        }
        u.at(3, s -> {
            Vfx.strike(s, body(1), new V(0.2, 1.62, 6), p, 2);
            Courier.trailFx(s, p, CASTER, new V(0.2, 0, 6));
        });
        ult("courier_ult", u, 36);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void angler() throws Exception {
        AbilitySpec sp = spec("angler");
        Palette p = sp.palette();
        Params n = sp.params();
        V tip = new V(0.35, 1.42, 1.2), target = body(1);
        V dir = target.sub(tip).norm();
        SkillScene a = SkillScene.of("angler_active").title("갈고리").camera(new V(6, 3, -2), new V(0, 1, 4)).at(0, s -> Angler.castFx(s, p, tip, dir));
        int fly = (int) Math.ceil(target.sub(tip).len() / n.num("hook_speed"));
        for (int i = 1; i <= fly; i++) {
            V at = tip.add(dir, Math.min(i * n.num("hook_speed"), target.sub(tip).len()));
            a.at(i - 1, s -> {
                Angler.lineFx(s, p, tip, at);
                Angler.hookFx(s, p, at, dir);
            });
        }
        a.at(fly, s -> Vfx.strike(s, target, tip, p, 1.2));
        int pull = n.ticks("pull_seconds");
        for (int i = 0; i < pull; i++) {
            V at = target.lerp(new V(0.3, 0.95, 2), (i + 1.0) / pull);
            a.at(fly + 2 + i, s -> {
                Angler.lineFx(s, p, tip, at);
                Angler.wakeFx(s, p, at, dir.mul(-1));
            });
        }
        a.at(fly + 2 + pull, s -> Vfx.shockwave(s, new V(0.3, 0, 2), p, 1.6, 4));
        active("angler_active", a, fly + pull + 18);
        V c = dummy(1);
        double r = n.num("net_radius");
        ult("angler_ult", SkillScene.of("angler_ult").title("큰 그물").camera(new V(7, 5, -3), new V(0.3, 1, 6))
                .at(0, s -> Angler.throwFx(s, p, tip, c, 4))
                .at(4, s -> Angler.netFx(s, p, c, r))
                .at(5, s -> {
                    for (int i = 0; i < 3; i++) Vfx.strike(s, body(i), body(i).up(3), p, 1.3);
                }), 36);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void builder() throws Exception {
        AbilitySpec sp = spec("builder");
        Palette p = sp.palette();
        Params n = sp.params();
        int h = n.integer("wall_height");
        V wa = new V(-2, 0, 3), wb = new V(2, 0, 3);
        SkillScene a = SkillScene.of("builder_active").title("벽 (끝에 무너짐: 실제로는 3초 뒤)").camera(new V(6, 3, -3), new V(0, 1, 3)).at(0, s -> Builder.groundFx(s, p, wa, wb));
        for (int row = 0; row < h; row++) {
            int rr = row;
            a.at(row * 2, s -> Builder.rowFx(s, p, wa, wb, rr, rr == h - 1));
        }
        a.at(28, s -> {
            for (int x = -2; x <= 2; x++) for (int y = 0; y < h; y += 2) Builder.splintersFx(s, p, new V(x, y + 0.5, 3));
        });
        active("builder_active", a, 44);
        V[] near = {new V(-1.8, 0, 2), new V(0.5, 0, 2.6), new V(2.4, 0, 1)};
        int fh = n.integer("fort_height");
        ult("builder_ult", SkillScene.of("builder_ult").title("요새").dummies(near).camera(new V(6, 5, -7), new V(0, 1, 0))
                .at(0, s -> Builder.fortFx(s, p, CASTER, fh))
                .at(0, s -> {
                    for (V d : near) Vfx.strike(s, d.up(0.95), CASTER.up(1), p, 1.4);
                })
                .at(0, s -> Vfx.aura(s, () -> CASTER, p, 1.9, 30)), 40);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void farmer() throws Exception {
        AbilitySpec sp = spec("farmer");
        Palette p = sp.palette();
        Params n = sp.params();
        V from = EYE.add(LOOK, 0.6).up(-0.3), ground = dummy(1);
        double dist = ground.sub(from).len();
        int steps = (int) Math.clamp(Math.round(dist / 1.3), 4, 14);
        SkillScene a = SkillScene.of("farmer_active").title("덩굴 덫 (던짐 · 심음 · 걸림)").camera(new V(6, 3, -2), new V(0, 1, 4))
                .at(0, s -> Vfx.muzzle(s, from, LOOK, p));
        for (int i = 0; i < steps; i++) {
            int ii = i;
            double t = (i + 1.0) / steps;
            V at = from.lerp(ground, t).up(Math.sin(t * Math.PI) * Math.min(3, dist * 0.25));
            a.at(i, s -> Farmer.seedFx(s, p, at, ii));
        }
        double r = n.num("trap_radius");
        int arm = n.ticks("trap_arm");
        a.at(steps, s -> Farmer.plantFx(s, p, ground, r));
        a.at(steps + arm, s -> Vfx.pulse(s, ground.up(0.12), V.UP, p, r, 6));
        a.at(steps + arm + 10, s -> Farmer.snapFx(s, p, ground));
        active("farmer_active", a, steps + arm + 30);
        V c = dummy(1);
        ult("farmer_ult", SkillScene.of("farmer_ult").title("거대 덩굴").camera(new V(7, 5, -3), new V(0.3, 1, 6))
                .at(0, s -> Farmer.vinesFx(s, p, c, n.num("vine_radius")))
                .at(2, s -> {
                    for (int i = 0; i < 3; i++) Vfx.strike(s, body(i), c.up(1), p, 1.4);
                })
                .at(0, s -> Vfx.aura(s, () -> CASTER, p, 1.8, 30)), 36);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void miner() throws Exception {
        AbilitySpec sp = spec("miner");
        Palette p = sp.palette();
        Params n = sp.params();
        V start = new V(0.3, 0, 1.2);
        SkillScene a = SkillScene.of("miner_active").title("광차 굴리기").camera(new V(6, 3, -2), new V(0, 1, 4)).at(0, s -> Miner.shoveFx(s, p, start, LOOK));
        int hitAt = 5;
        for (int i = 0; i < hitAt; i++) {
            int ii = i;
            V at = start.add(LOOK, (i + 1) * n.num("cart_speed"));
            a.at(i + 1, s -> Miner.rollFx(s, p, at, LOOK, ii));
        }
        a.at(hitAt + 1, s -> Miner.wreckFx(s, p, start.add(LOOK, hitAt), true));
        active("miner_active", a, 34);
        V c = dummy(1), side = new V(n.num("rock_radius") * 1.2, 0, 0);
        V[] spots = {c, c.add(side), c.sub(side)};
        int fall = n.ticks("rock_warning");
        SkillScene u = SkillScene.of("miner_ult").title("낙석 (돌 모델은 미리보기에 없음)").camera(new V(9, 6, -4), new V(0.3, 3, 7));
        for (int k = 0; k < spots.length; k++) {
            V at = spots[k];
            u.at(k * 2 + 1, s -> Vfx.fall(s, at.up(13), at.up(1), p, 0.5, fall - 1, null));
            u.at(fall + k * 2, s -> Miner.rockFx(s, p, at, n.num("rock_radius")));
        }
        ult("miner_ult", u, 40);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }
}
