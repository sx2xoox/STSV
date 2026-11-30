package dev.stsv.core.gui;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static dev.stsv.core.gui.ItemCatalog.Category;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The admin item browser's categories and search, on the shipped content (core and economy packs). */
class ItemCatalogTest {

    private static List<ItemCatalog.Facts> shipped() throws Exception {
        List<ItemCatalog.Facts> out = new ArrayList<>();
        for (Path dir : List.of(Path.of("../content/stsv/items"), Path.of("../economy/content/economy/items"))) {
            String ns = dir.getParent().getFileName().toString();
            try (Stream<Path> files = Files.list(dir)) {
                for (Path f : files.filter(p -> p.toString().endsWith(".yml")).sorted().toList()) {
                    String source = f.getFileName().toString().replace(".yml", "");
                    YamlConfiguration y = YamlConfiguration.loadConfiguration(f.toFile());
                    for (String id : y.getKeys(false)) {
                        ConfigurationSection s = y.getConfigurationSection(id);
                        if (s == null) continue;
                        out.add(new ItemCatalog.Facts(ns + ":" + id, s.getString("name", ""), source,
                                Material.matchMaterial(s.getString("material", "paper")), s.contains("furniture"), s.contains("cosmetic"),
                                s.contains("voucher"), s.contains("skin") || s.contains("equipment"), s.contains("food"),
                                s.contains("vehicle"), s.getBoolean("browse", true), Category.byName(s.getString("browse-tab"))));
                    }
                }
            }
        }
        return out;
    }

    private static Category of(List<ItemCatalog.Facts> all, String id) {
        return ItemCatalog.of(all.stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow(() -> new AssertionError(id)));
    }

    @Test
    void shippedItemsFallIntoTheirCategories() throws Exception {
        List<ItemCatalog.Facts> all = shipped();
        assertTrue(all.size() > 300, "items: " + all.size());
        assertEquals(Category.MACHINE, of(all, "economy:forge"));
        assertEquals(Category.MACHINE, of(all, "economy:press"));
        assertEquals(Category.COSMETIC, of(all, "stsv:straw_hat"));
        assertEquals(Category.COSMETIC, of(all, "stsv:tomato_voucher"));
        assertEquals(Category.FOOD, of(all, "economy:kimchi"));
        assertEquals(Category.GOODS, of(all, "economy:ruby"));
        assertEquals(Category.GOODS, of(all, "economy:soju"));
        assertEquals(Category.OTHER, of(all, "stsv:cheque"));
        for (String v : List.of("stsv:police_car", "stsv:light_truck", "stsv:golf_cart", "stsv:fishing_boat")) assertEquals(Category.VEHICLE, of(all, v));
        assertEquals(Category.VEHICLE, of(all, "stsv:jige"), "the worn 지게 too (it is in a vehicles file, not with the armour)");
        Map<Category, Integer> count = new EnumMap<>(Category.class);
        for (ItemCatalog.Facts f : all) count.merge(ItemCatalog.of(f), 1, Integer::sum);
        for (Category c : List.of(Category.MACHINE, Category.COSMETIC, Category.CROP, Category.FISH, Category.FOOD, Category.GOODS)) {
            assertTrue(count.getOrDefault(c, 0) > 0, c + " is empty: " + count);
        }
        assertTrue(Category.values().length + 1 <= ItemBrowser.TAB_SLOTS.length, "전체 and every category have a tab slot");
    }

    @Test
    void search() {
        ItemCatalog.Facts kimchi = new ItemCatalog.Facts("economy:kimchi", "<#e04a2f>배추 김치", "jobs", Material.PAPER, false, false, false, false, true);
        assertTrue(ItemCatalog.matches(kimchi, null));
        assertTrue(ItemCatalog.matches(kimchi, "김치"));
        assertTrue(ItemCatalog.matches(kimchi, "배추김치"), "spaces in the name do not matter");
        assertTrue(ItemCatalog.matches(kimchi, "KIMCHI"));
        assertTrue(ItemCatalog.matches(kimchi, "배추 kim"), "every word");
        assertFalse(ItemCatalog.matches(kimchi, "e04a2f"), "colour tags are not searched");
        assertFalse(ItemCatalog.matches(kimchi, "깍두기"));
        List<ItemCatalog.Facts> list = List.of(kimchi,
                new ItemCatalog.Facts("economy:forge", "대장간", "jobs", Material.PAPER, true, false, false, false, false));
        assertEquals(1, ItemCatalog.pick(list, f -> f, Category.MACHINE, null).size());
        assertEquals(2, ItemCatalog.pick(list, f -> f, null, "").size());
        assertEquals(List.of(kimchi), ItemCatalog.pick(list, f -> f, null, "김치"));
        assertTrue(ItemCatalog.pick(list, f -> f, Category.MACHINE, "김치").isEmpty());
    }

    private static ItemCatalog.Facts find(List<ItemCatalog.Facts> all, String id) {
        return all.stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow(() -> new AssertionError(id));
    }

    /** What may be hidden: never something a player owns for good (by its kind or its file), furniture only as a state variant. */
    private static String keeperReason(ItemCatalog.Facts f) {
        String file = ItemCatalog.file(f), key = ItemCatalog.key(f);
        if (f.cosmetic() || f.voucher()) return "a cosmetic or its voucher";
        if (f.food()) return "food";
        if (f.vehicle() && !file.equals("karts")) return "a vehicle";
        if (f.gear() && !key.startsWith("store_vest")) return "gear or a skin book";
        if (Set.of("secrets", "newcomer", "frames", "crops", "fish", "toys").contains(file) || file.startsWith("cosmetic")
                || file.startsWith("skin_books") || file.startsWith("furniture") || file.startsWith("vehicles")) return "from " + file;
        if (f.furniture() && !key.matches(".*_(half|empty|open|run|done|low|sent)|store_order_tablet_[a-z]+")) return "furniture (not a state variant)";
        return null;
    }

    @Test
    void onlyInternalItemsAreHidden() throws Exception {
        List<ItemCatalog.Facts> all = shipped();
        Map<String, Integer> byRule = new TreeMap<>();
        for (ItemCatalog.Facts f : all) {
            String rule = ItemCatalog.internalBy(f);
            boolean hidden = ItemCatalog.hidden(f);
            assertEquals(hidden, rule != null || !f.listed(), f.id());
            if (rule != null) {
                byRule.merge(rule, 1, Integer::sum);
                assertTrue(f.listed(), f.id() + ": \"browse: false\" too, but " + rule + " already hides it");
            }
            if (hidden) assertEquals(null, keeperReason(f), f.id() + " is hidden but is something players own");
        }
        for (String file : ItemCatalog.INTERNAL_FILES) assertTrue(byRule.containsKey("file " + file), "no items in " + file + ": " + byRule);
        for (String p : ItemCatalog.INTERNAL_PREFIXES) assertTrue(byRule.containsKey("prefix " + p), "no items start " + p + ": " + byRule);

        // the listing (전체, no search) has no internal item, and every tab together is the listing
        List<ItemCatalog.Facts> listed = ItemCatalog.pick(all, f -> f, null, null);
        for (ItemCatalog.Facts f : listed) assertFalse(ItemCatalog.hidden(f), f.id());
        int tabs = 0;
        for (Category c : Category.values()) tabs += ItemCatalog.pick(all, f -> f, c, null).size();
        assertEquals(listed.size(), tabs);
        assertEquals(all.size(), listed.size() + all.stream().filter(ItemCatalog::hidden).count());

        for (String id : List.of("stsv:ability_fx_warn", "stsv:ability_icon_pyro", "stsv:ability_weapon_pyro", "stsv:janggi_cho_king",
                "stsv:kart_storm", "economy:hwatu_1a", "economy:pcard_as", "economy:gamble_btn_roll", "economy:gamble_die",
                "economy:bus_hold_chicken", "economy:store_item_soju", "economy:store_btn_card", "economy:store_held_mop",
                "economy:store_shelf_snack_empty", "economy:store_microwave_open", "economy:store_vest", "economy:store_scanner",
                "stsv:cheque", "economy:accessory", "stsv:painting", "economy:cod_fillet")) {
            assertTrue(ItemCatalog.hidden(find(all, id)), id + " should be hidden");
        }
        for (String id : List.of("stsv:invisible_frame", "economy:dongbang_certificate", "economy:worn_ticket", "economy:lost_wallet",
                "economy:pear", "economy:store_counter", "economy:store_shelf_snack_full", "economy:store_license_alley",
                "economy:store_food_candy", "economy:gamble_table_round", "economy:gamble_prop_cone", "economy:poker_table",
                "economy:acc_box", "economy:skin_box", "stsv:blank_canvas", "stsv:paint_brush", "stsv:infinite_firework",
                "economy:polished_pearl", "economy:gulbi_dureum", "stsv:jige", "stsv:easel")) {
            assertFalse(ItemCatalog.hidden(find(all, id)), id + " should be listed");
        }
    }

    @Test
    void exactIdFindsAHiddenItem() throws Exception {
        List<ItemCatalog.Facts> all = shipped();
        ItemCatalog.Facts card = find(all, "economy:pcard_as");
        assertEquals(List.of(card), ItemCatalog.pick(all, f -> f, null, "economy:pcard_as"));
        assertEquals(List.of(card), ItemCatalog.pick(all, f -> f, null, " PCARD_AS "));
        assertTrue(ItemCatalog.pick(all, f -> f, null, "pcard").isEmpty(), "not on a partial word");
        assertTrue(ItemCatalog.pick(all, f -> f, null, "스페이드").isEmpty(), "not by name");
        assertEquals(List.of(find(all, "stsv:cheque")), ItemCatalog.pick(all, f -> f, null, "cheque"));
        assertEquals(List.of(find(all, "stsv:cheque")), ItemCatalog.pick(all, f -> f, Category.OTHER, "stsv:cheque"));
    }

    @Test
    void tabsAfterTheCleanup() throws Exception {
        List<ItemCatalog.Facts> all = shipped();
        for (String id : List.of("economy:red_seabream", "economy:bluefin_tuna", "economy:sturgeon")) {
            assertEquals(Category.FISH, of(all, id), id + " (browse-tab: fish)");
        }
        Map<Category, Integer> count = new EnumMap<>(Category.class);
        for (ItemCatalog.Facts f : ItemCatalog.pick(all, f -> f, null, null)) count.merge(ItemCatalog.of(f), 1, Integer::sum);
        assertTrue(count.get(Category.OTHER) < 80, "기타 is overflowing again: " + count);
        for (Category c : Category.values()) assertTrue(count.getOrDefault(c, 0) > 0, c + " is empty: " + count);
    }

    /** "browse" is written false (never yes/no/on/off), only where it hides something; "browse-tab" names a tab. */
    @Test
    void browseKeysAreWellFormed() throws Exception {
        Pattern line = Pattern.compile("^\\s+(browse|browse-tab):\\s*(.*?)\\s*$");
        int flags = 0;
        for (Path dir : List.of(Path.of("../content/stsv/items"), Path.of("../economy/content/economy/items"))) {
            try (Stream<Path> files = Files.list(dir)) {
                for (Path f : files.filter(p -> p.toString().endsWith(".yml")).sorted().toList()) {
                    for (String l : Files.readAllLines(f)) {
                        Matcher m = line.matcher(l);
                        if (!m.matches()) continue;
                        if (m.group(1).equals("browse")) {
                            assertEquals("false", m.group(2), f + ": " + l);
                            flags++;
                        } else {
                            assertNotNull(Category.byName(m.group(2)), f + ": " + l);
                        }
                    }
                }
            }
        }
        assertTrue(flags > 0);
    }
}
