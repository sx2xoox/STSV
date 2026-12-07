package dev.stsv.core;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Bukkit reads YAML 1.1: a bare key like off / on / yes / no becomes the boolean, so "off:" turns into the key
 * "false" and the code looking for "off" finds nothing (the greyed page buttons vanished that way). Quote such keys.
 */
class YamlBoolKeysTest {

    @Test
    void noContentKeyTurnsIntoABoolean() throws Exception {
        List<String> problems = new ArrayList<>();
        int files = 0;
        for (Path root : List.of(Path.of("../content"), Path.of("../economy/content"), Path.of("src/main/resources"), Path.of("../economy/src/main/resources"))) {
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> all = Files.walk(root)) {
                for (Path f : all.filter(p -> p.toString().endsWith(".yml")).toList()) {
                    files++;
                    YamlConfiguration y = new YamlConfiguration();
                    y.loadFromString(Files.readString(f));
                    walk(y, f, problems);
                }
            }
        }
        assertTrue(files > 50, "found " + files + " yml files");
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    private static void walk(ConfigurationSection s, Path f, List<String> problems) {
        for (String k : s.getKeys(false)) {
            if (k.equals("true") || k.equals("false")) {
                problems.add(f + ": '" + (s.getCurrentPath().isEmpty() ? "" : s.getCurrentPath() + ".") + k
                        + "' was a bare yes/no/on/off/true/false key; quote it");
            }
            if (s.isConfigurationSection(k)) walk(s.getConfigurationSection(k), f, problems);
        }
    }
}
