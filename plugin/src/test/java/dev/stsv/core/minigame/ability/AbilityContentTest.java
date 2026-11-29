package dev.stsv.core.minigame.ability;

import dev.stsv.core.minigame.ability.kit.Abilities;
import dev.stsv.core.minigame.ability.kit.AbilitySpec;
import dev.stsv.core.minigame.ability.kit.Params;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every ability: code (the registry) and file (contents/stsv/abilities) together, every number its code asks for in its
 * file, its lore whole, its weapon within the plan's damage band, its pictures and weapon model in the pack.
 */
class AbilityContentTest {

    private static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("stsv");
    private static final Path SRC = Path.of("src/main/java/dev/stsv/core/minigame/ability/abilities");
    private static final Pattern PARAM = Pattern.compile("p\\.(?:num|ticks|integer|has)\\(\"([a-z0-9_]+)\"\\)");
    /** The plan's band for a weapon's damage a second (docs/plans/능력자_대전_기획안.md §4). */
    static final double DPS_MIN = 4.4, DPS_MAX = 5.6;

    private static AbilitySpec spec(String id) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(Files.readString(PACK.resolve("abilities/" + id + ".yml")));
        return AbilitySpec.parse(id, y);
    }

    @Test
    void everyAbilityHasCodeAndAFileThatReads() throws Exception {
        List<String> problems = new ArrayList<>();
        Catalog c = Catalog.load(List.of(PACK.resolve("abilities")), problems::add);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
        assertEquals(Abilities.all().keySet(), c.all().keySet());
        assertTrue(c.all().size() >= 4);
        Set<String> colours = new HashSet<>(), names = new HashSet<>(), models = new HashSet<>();
        for (AbilitySpec s : c.all().values()) {
            assertTrue(colours.add(s.color().toLowerCase()), s.id() + ": its colour is someone else's");
            assertTrue(names.add(s.name()), s.id() + ": its name is taken");
            assertTrue(models.add(s.weapon().model()), s.id() + ": its weapon model is taken");
            assertTrue(s.lore().size() >= 7);
            for (String line : s.lore()) assertFalse(line.contains("{"), s.id() + ": a number not filled in: " + line);
            double dps = s.weapon().dps();
            assertTrue(dps >= DPS_MIN && dps <= DPS_MAX, s.id() + ": weapon damage a second " + dps + " is outside the plan's band");
            assertTrue(s.active().cooldown() >= 3 && s.active().cooldown() <= 20, s.id() + ": the active's cooldown");
        }
    }

    @Test
    void everyNumberTheCodeAsksForIsInItsFile() throws Exception {
        for (Map.Entry<String, ?> e : Abilities.all().entrySet()) {
            String id = e.getKey();
            String cls = Abilities.create(id).getClass().getSimpleName();
            String src = Files.readString(SRC.resolve(cls + ".java"));
            AbilitySpec s = spec(id);
            Matcher m = PARAM.matcher(src);
            Set<String> used = new HashSet<>();
            while (m.find()) {
                used.add(m.group(1));
                assertTrue(s.params().has(m.group(1)), id + ": params." + m.group(1) + " is asked for but not in its file");
            }
            for (String k : s.params().all().keySet())
                assertTrue(used.contains(k) || s.lore().stream().anyMatch(l -> l.contains(Params.format(s.params().num(k)))),
                        id + ": params." + k + " is used neither by the code nor in a text");
            assertTrue(src.lines().filter(l -> !l.isBlank()).count() < 420, id + ": keep an ability small (the kit is there for that)");
        }
    }

    @Test
    void theFileIsCheckedWhenRead() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("name", "x");
        assertThrows(IllegalArgumentException.class, () -> AbilitySpec.parse("x", y), "no weapon, no skills");
        y.set("weapon.name", "w");
        y.set("weapon.model", "m");
        for (String k : List.of("passive", "active", "ultimate")) {
            y.set(k + ".name", k);
            y.set(k + ".text", "{nope} 피해");
        }
        y.set("active.cooldown", 5);
        assertThrows(IllegalArgumentException.class, () -> AbilitySpec.parse("x", y), "a number the text names must be there");
        y.set("params.nope", 2.5);
        AbilitySpec s = AbilitySpec.parse("x", y);
        assertTrue(s.lore().stream().anyMatch(l -> l.contains("2.5 피해")));
        assertEquals(100, s.cooldownTicks());
        assertEquals("3", Params.format(3.0));
        assertEquals("0.25", Params.format(0.25));
        assertEquals(40, s.params().ticks("nope") * 0 + new Params(Map.of("a", 2.0)).ticks("a"));
    }

    @Test
    void picturesAndWeaponsAreInThePack() throws Exception {
        Path assets = PACK.resolve("assets/stsv");
        String ui = Files.readString(assets.resolve("font/ability_ui.json"));
        for (char c : new char[]{BattleArt.FIGHT, BattleArt.VICTORY, BattleArt.OUT, BattleArt.ULT, BattleArt.REVEAL, BattleArt.FRAME})
            assertTrue(ui.contains(String.format("\\u%04x", (int) c)) || ui.contains(String.valueOf(c)), "ability_ui lacks " + Integer.toHexString(c));
        for (String id : Abilities.all().keySet()) {
            AbilitySpec s = spec(id);
            Path card = assets.resolve("font/ability/" + id + ".json");
            assertTrue(Files.exists(card), id + ": no card font (python3 tools/assetgen/ability_art.py)");
            String f = Files.readString(card);
            assertTrue(f.contains("\\ue000") || f.contains(""), id + ": its card is not \\ue000");
            assertTrue(Files.exists(PACK.resolve("textures/ability_icon_" + id + ".png")), id + ": no icon");
            assertTrue(Files.exists(PACK.resolve("models/" + s.weapon().model() + ".bbmodel")), id + ": no weapon model " + s.weapon().model());
        }
        YamlConfiguration items = YamlConfiguration.loadConfiguration(PACK.resolve("items/minigame_ability.yml").toFile());
        for (String id : Abilities.all().keySet()) {
            AbilitySpec s = spec(id);
            assertTrue(items.contains("ability_icon_" + id), id + ": no icon item");
            assertTrue(items.contains(s.weapon().model()), id + ": no weapon item");
        }
        assertTrue(items.contains("ability_fx_warn") && items.contains("ability_fx_clock"));
    }
}
