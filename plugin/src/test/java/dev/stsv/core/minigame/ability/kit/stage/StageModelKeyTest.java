package dev.stsv.core.minigame.ability.kit.stage;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every model a sprite names must exist in the pack under the key the stage asks for: a declared item is
 * "stsv:&lt;id&gt;", a bare 3D model only "stsv:model/&lt;id&gt;" (a wrong key is the purple-black missing texture in game).
 */
class StageModelKeyTest {

    private static final Path CONTENT = Path.of(System.getProperty("stsv.content")).resolve("stsv");

    @Test
    void everyNamedModelIsInThePack() throws Exception {
        Set<String> items = new HashSet<>();
        try (Stream<Path> s = Files.list(CONTENT.resolve("items"))) {
            for (Path f : s.filter(p -> p.toString().endsWith(".yml")).toList()) items.addAll(YamlConfiguration.loadConfiguration(f.toFile()).getKeys(false));
        }
        Set<String> models = new HashSet<>();
        try (Stream<Path> s = Files.list(CONTENT.resolve("models"))) {
            s.filter(p -> p.toString().endsWith(".bbmodel")).forEach(p -> models.add(p.getFileName().toString().replace(".bbmodel", "")));
        }
        assertEquals("model/ability_fx_mask", StageWorld.key("ability_fx_mask"));
        assertEquals("ability_fx_sp_ring", StageWorld.key("ability_fx_sp_ring"));
        assertEquals("ability_weapon_archer", StageWorld.key("ability_weapon_archer"));
        // every "ability_..." string in the ability code that is a model or an item resolves to something real
        Pattern id = Pattern.compile("\"(ability_fx_[a-z0-9_]+)\"");
        Path src = Path.of("src/main/java/dev/stsv/core/minigame/ability");
        int seen = 0;
        try (Stream<Path> s = Files.walk(src)) {
            for (Path f : s.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = id.matcher(Files.readString(f));
                while (m.find()) {
                    String name = m.group(1);
                    if (name.endsWith("_")) continue;      // a prefix that code completes
                    String key = StageWorld.key(name);
                    boolean ok = key.startsWith("model/") ? models.contains(key.substring(6)) : items.contains(key);
                    assertTrue(ok, f.getFileName() + ": " + name + " -> stsv:" + key + " is not in the pack");
                    seen++;
                }
            }
        }
        assertTrue(seen > 20, "found only " + seen + " model names");
    }
}
