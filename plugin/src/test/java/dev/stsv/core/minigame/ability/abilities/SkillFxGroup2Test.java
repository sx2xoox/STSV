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
}
