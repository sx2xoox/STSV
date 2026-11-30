package dev.stsv.economy.secret;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The one rule of 후속 임무 rewards (docs/admin/숨은_비밀/후속_임무_보상.md): every secret's weekly mission pays the same,
 * about 70,000 G, from common.yml {@code sequel.reward}; no secret's file sets its own.
 */
class SequelRewardTest {

    static final Path SECRETS = Path.of(System.getProperty("stsv.content")).resolve("economy").resolve("secrets");

    static List<String> withSequel() {
        List<String> out = new ArrayList<>();
        File[] files = SECRETS.toFile().listFiles((d, n) -> n.endsWith(".yml") && !n.equals("common.yml"));
        assertTrue(files != null && files.length >= 13);
        for (File f : files) if (YamlConfiguration.loadConfiguration(f).isConfigurationSection("sequel")) out.add(f.getName());
        return out;
    }

    @Test
    void everySecretPaysTheSameAboutSeventyThousand() {
        YamlConfiguration common = YamlConfiguration.loadConfiguration(SECRETS.resolve("common.yml").toFile());
        long[] r = SequelState.range(common.get("sequel.reward.money"));
        assertTrue(r[0] > 0, "common.yml sequel.reward.money");
        assertEquals(70_000, (r[0] + r[1]) / 2, "about 70,000 G");
        assertTrue(r[1] - r[0] <= 10_000, "a tight range");
        long round = Math.max(1, common.getLong("sequel.round", 1000));
        for (int i = 0; i <= 100; i++) {
            long v = SequelState.pick(r, i / 101.0, round);
            assertTrue(v >= 65_000 && v <= 75_000, "paid " + v);
        }
        List<String> files = withSequel();
        assertEquals(12, files.size(), "every secret with a weekly mission: " + files);
        for (String f : files) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(SECRETS.resolve(f).toFile());
            assertFalse(y.contains("sequel.reward"), f + ": no reward of its own (common.yml sequel.reward is the one)");
        }
    }
}
