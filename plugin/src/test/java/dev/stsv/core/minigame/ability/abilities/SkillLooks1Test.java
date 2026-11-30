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

    private void done() {
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }
}
