package dev.stsv.core.vehicle;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The 탈것 세대 on the vehicle items ({@code vehicle.generation}): the ladder's vehicles carry the generation their lore
 * names (the economy server's 기사 take the 4th generation's land vehicles), every other vehicle none (0).
 */
class VehicleGenerationTest {

    private static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("stsv");

    private static VehicleSpec spec(String file, String id) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(PACK.resolve("items/" + file).toFile());
        ConfigurationSection s = y.getConfigurationSection(id + ".vehicle");
        assertNotNull(s, id);
        return VehicleSpec.parse(s, "stsv", m -> Files.exists(PACK.resolve("models/" + m + ".bbmodel")));
    }

    @Test
    void theLadderHasItsGenerations() {
        Map<String, Integer> want = Map.ofEntries(
                Map.entry("vehicles.yml:hand_cart", 1), Map.entry("vehicles.yml:light_truck", 4),
                Map.entry("vehicles_road.yml:cargo_bicycle", 2), Map.entry("vehicles_road.yml:delivery_scooter", 3),
                Map.entry("vehicles_road.yml:cargo_van", 4), Map.entry("vehicles_road.yml:box_truck", 5),
                Map.entry("vehicles_farm.yml:ox_cart", 2), Map.entry("vehicles_farm.yml:power_tiller", 3),
                Map.entry("vehicles_farm.yml:combine", 4), Map.entry("vehicles_farm.yml:tractor_trailer", 5),
                Map.entry("vehicles_misc.yml:raft", 1), Map.entry("vehicles_misc.yml:rowboat", 2),
                Map.entry("vehicles_misc.yml:fishing_boat", 3), Map.entry("vehicles_misc.yml:coastal_boat", 4),
                Map.entry("vehicles_misc.yml:trawler", 5),
                Map.entry("vehicles.yml:police_car", 0), Map.entry("vehicles.yml:sports_car", 0), Map.entry("vehicles_road.yml:atv", 0),
                Map.entry("vehicles_road.yml:village_bus", 0));
        for (Map.Entry<String, Integer> e : want.entrySet()) {
            String[] f = e.getKey().split(":");
            assertEquals(e.getValue(), spec(f[0], f[1]).generation(), e.getKey());
        }
    }

    @Test
    void aGenerationOutOfRangeIsRefused() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(PACK.resolve("items/vehicles.yml").toFile());
        ConfigurationSection s = y.getConfigurationSection("light_truck.vehicle");
        s.set("generation", 7);
        assertThrows(IllegalArgumentException.class, () -> VehicleSpec.parse(s, "stsv", m -> true));
    }
}
