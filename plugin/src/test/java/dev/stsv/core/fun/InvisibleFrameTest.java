package dev.stsv.core.fun;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 투명 액자: when the frame shows, which drop is the frame itself, the two items and their recipes, the setting and text. */
class InvisibleFrameTest {

    private static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("stsv");

    @Test
    void hiddenWhileHoldingSomethingShownWhileEmpty() {
        assertFalse(InvisibleFrameModule.visible(true), "holds an item: only the item shows");
        assertTrue(InvisibleFrameModule.visible(false), "empty: the frame shows, so it can be found and taken down");
    }

    @Test
    void onlyThePlainFrameDropIsSwapped() {
        assertTrue(InvisibleFrameModule.isFrameDrop(Material.ITEM_FRAME, false, false));
        assertTrue(InvisibleFrameModule.isFrameDrop(Material.GLOW_ITEM_FRAME, true, false));
        assertFalse(InvisibleFrameModule.isFrameDrop(Material.GLOW_ITEM_FRAME, false, false), "a glow frame held in a normal one");
        assertFalse(InvisibleFrameModule.isFrameDrop(Material.ITEM_FRAME, false, true), "a 투명 액자 held in it stays as it is");
        assertFalse(InvisibleFrameModule.isFrameDrop(Material.DIAMOND, false, false));
        assertEquals("stsv:invisible_frame", InvisibleFrameModule.itemId(false));
        assertEquals("stsv:invisible_glow_frame", InvisibleFrameModule.itemId(true));
    }

    @Test
    void theItemsAndTheirRecipes() {
        YamlConfiguration items = YamlConfiguration.loadConfiguration(PACK.resolve("items/frames.yml").toFile());
        YamlConfiguration recipes = YamlConfiguration.loadConfiguration(PACK.resolve("recipes/frames.yml").toFile());
        for (boolean glow : List.of(false, true)) {
            String full = InvisibleFrameModule.itemId(glow);
            String id = full.substring("stsv:".length());
            ConfigurationSection item = items.getConfigurationSection(id);
            assertNotNull(item, full);
            Material base = glow ? Material.GLOW_ITEM_FRAME : Material.ITEM_FRAME;
            assertEquals(base, Material.matchMaterial(item.getString("material")), full + ": hangs as the vanilla frame");
            assertTrue(item.getString("name", "").contains(glow ? "투명 발광 액자" : "투명 액자"), full);
            assertFalse(item.getStringList("lore").isEmpty(), full);
            assertTrue(item.getBoolean("glint"), full + ": told apart from a normal frame");

            ConfigurationSection r = recipes.getConfigurationSection(id);
            assertNotNull(r, "recipe " + id);
            assertEquals("shapeless", r.getString("type"));
            assertEquals(List.of(base.getKey().asString(), "minecraft:glass_pane"), r.getStringList("ingredients"));
            assertEquals(full, r.getString("result"), "one frame makes one");
        }
        assertEquals(2, items.getKeys(false).size());
        assertEquals(2, recipes.getKeys(false).size());
    }

    @Test
    void settingAndText() {
        var config = YamlConfiguration.loadConfiguration(new InputStreamReader(getClass().getResourceAsStream("/config.yml"), StandardCharsets.UTF_8));
        assertTrue(config.isBoolean("invisible-frame.convert-with-pane"));
        var messages = YamlConfiguration.loadConfiguration(new InputStreamReader(getClass().getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8));
        assertTrue(messages.isString("invisible-frame.converted"));
    }
}
