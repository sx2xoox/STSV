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

}
