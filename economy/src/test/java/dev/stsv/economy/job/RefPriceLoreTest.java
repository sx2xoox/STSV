package dev.stsv.economy.job;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 거래 참고가 line of the specials and 4세대 materials: the item's lore names jobs.yml's value, and an item made before a
 * value changed is found by its line (MachineModule.refreshRefPrice sets it to the content's again).
 */
class RefPriceLoreTest {

    private static final Path ECONOMY = Path.of(System.getProperty("stsv.content")).resolve("economy");
    private static final Pattern REF = Pattern.compile("거래 참고가 <white>([\\d,]+)G</white>");

    @Test
    void theLoreNamesTheValueOfJobsYml() {
        YamlConfiguration jobs = YamlConfiguration.loadConfiguration(ECONOMY.resolve("jobs.yml").toFile());
        YamlConfiguration items = YamlConfiguration.loadConfiguration(ECONOMY.resolve("items/jobs.yml").toFile());
        List<String> bad = new ArrayList<>();
        int seen = 0;
        for (String section : List.of("specials", "materials")) {
            ConfigurationSection c = jobs.getConfigurationSection(section);
            for (String key : c.getKeys(false)) {
                double value = c.getDouble(key + ".value");
                String id = key.substring(key.indexOf(':') + 1);
                for (String line : items.getStringList(id + ".lore")) {
                    Matcher m = REF.matcher(line);
                    if (!m.find()) continue;
                    seen++;
                    double lore = Double.parseDouble(m.group(1).replace(",", ""));
                    if (Math.abs(lore - value) > 1e-9) bad.add(id + ": lore " + m.group(1) + "G, jobs.yml " + value);
                }
            }
        }
        assertTrue(seen >= 10, "the specials and the 4세대 materials name their value: " + seen);
        assertEquals(List.of(), bad);
    }

    @Test
    void theLineIsFoundByItsWords() {
        assertEquals(1, MachineModule.refLine(List.of("특별 재료 · 낚시 (어부가 자주)", "거래 참고가 90G · 상점 안 삼", "쓰임: ...")));
        assertEquals(-1, MachineModule.refLine(List.of("제작: 누구", "쓰임: 거래 참고가 없음")));
        assertEquals(-1, MachineModule.refLine(List.of()));
    }
}
