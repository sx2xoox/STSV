package dev.stsv.core.gui;

import dev.stsv.core.content.CustomItem;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * How the admin item browser (/관리자 아이템목록) groups the custom items: by what they are (machines and furniture,
 * vehicles, cosmetics and their vouchers, gear and tools, food) and by the content file they come from (crops, fish, job goods),
 * and a search over the id and the shown name. Pure (unit-tested).
 *
 * <p>Only what is worth handing out is listed. Left out ({@link #hidden}): whole families the game only shows ({@link #INTERNAL_FILES},
 * {@link #INTERNAL_PREFIXES}: item-display models, table buttons and cards, a minigame's own kit) and one-offs marked
 * {@code browse: false} in their items file (state variants, shells the plugin fills in when it issues them, old goods that can no
 * longer be made). Hidden items are still found by their exact id in the search ({@code pcard_as} or {@code economy:pcard_as}), and
 * /관리자 지급 gives any item. An item can pick its tab with {@code browse-tab: <tab>} ({@link Category#byName}).
 */
public final class ItemCatalog {

    private ItemCatalog() {}

    /** Browser tabs, in order (with "전체" before them: the top row, then the free slots of the bottom row). */
    public enum Category {
        MACHINE("기계·가구", Material.FURNACE),
        VEHICLE("탈것", Material.MINECART),
        COSMETIC("치장·교환권", Material.LEATHER_HELMET),
        GEAR("장비·도구·스킨", Material.IRON_PICKAXE),
        CROP("작물·씨앗", Material.WHEAT),
        FISH("물고기", Material.COD),
        FOOD("음식", Material.BREAD),
        GOODS("직업 생산품·재료", Material.EMERALD),
        OTHER("기타", Material.PAPER);

        public final String label;
        public final Material icon;

        Category(String label, Material icon) {
            this.label = label;
            this.icon = icon;
        }

        /** A browse-tab value: the name in any case ("fish", "FISH"); null if none matches. */
        public static Category byName(String name) {
            if (name == null) return null;
            for (Category c : values()) if (c.name().equalsIgnoreCase(name.trim())) return c;
            return null;
        }
    }

    /**
     * Items files whose every item only the game uses, never handed out: 능력자 대전's icons, weapon models and effect sprites
     * (the match puts them on its own items as item models), 장기알까기's pieces and board (item displays), the 화투방's cards
     * (shown on the table only), the circuit karts (exist only during a race) and the /미니게임 picker's game icons (menu sockets).
     */
    public static final java.util.Set<String> INTERNAL_FILES = java.util.Set.of("minigame_ability", "minigames_extra", "minigame_bowling", "minigame_icons", "hwatu", "karts");

    /**
     * Id families (the part after the namespace) that are display models only: the bus passengers' held props, the 도박장's cards,
     * chips and buttons (item displays on the table), and the GS26 store's goods, buttons, boxes, money and held props
     * (item displays and the worker's moment-in-hand props).
     */
    public static final List<String> INTERNAL_PREFIXES = List.of("bus_hold_", "pcard_", "gamble_card_", "gamble_chips_", "gamble_btn_",
            "baccarat_chip_", "store_item_", "store_btn_", "store_held_", "store_box_", "store_cash_", "store_coin_");

    /** What the grouping looks at; source = the items file it came from without ".yml" ("crops", "fish", "jobs", ...). */
    /** listed = not marked "browse: false"; tab = its "browse-tab" (null: grouped by the rules below). */
    public record Facts(String id, String name, String source, Material material, boolean furniture, boolean cosmetic,
                        boolean voucher, boolean gear, boolean food, boolean vehicle, boolean listed, Category tab) {
        public Facts(String id, String name, String source, Material material, boolean furniture, boolean cosmetic,
                     boolean voucher, boolean gear, boolean food, boolean vehicle) {
            this(id, name, source, material, furniture, cosmetic, voucher, gear, food, vehicle, true, null);
        }

        public Facts(String id, String name, String source, Material material, boolean furniture, boolean cosmetic,
                     boolean voucher, boolean gear, boolean food) {
            this(id, name, source, material, furniture, cosmetic, voucher, gear, food, false);
        }
    }

    public static Facts facts(CustomItem i, String source) {
        return facts(i, source, true, null);
    }

    public static Facts facts(CustomItem i, String source, boolean listed, String tab) {
        return new Facts(i.key().asString(), i.name() == null ? "" : i.name(), source == null ? "" : source, i.material(),
                i.isFurniture(), i.cosmetic() != null, i.voucher() != null, i.skin() != null || i.equipment() != null, i.food() != null,
                i.isVehicle(), listed, Category.byName(tab));
    }

    /** The items file's name without folders ("crops" for "crops" or "farm/crops"), lower case. */
    static String file(Facts f) {
        String file = f.source().toLowerCase(Locale.ROOT);
        return file.substring(file.lastIndexOf('/') + 1);
    }

    /** The id without its namespace, lower case. */
    static String key(Facts f) {
        String id = f.id().toLowerCase(Locale.ROOT);
        return id.substring(id.indexOf(':') + 1);
    }

    /** Which family rule leaves the item out ("file minigame_ability", "prefix pcard_"), or null if none does. */
    public static String internalBy(Facts f) {
        String file = file(f);
        if (INTERNAL_FILES.contains(file)) return "file " + file;
        String key = key(f);
        for (String p : INTERNAL_PREFIXES) if (key.startsWith(p)) return "prefix " + p;
        return null;
    }

    /** Left out of the tabs and the plain listing: an internal family, or marked "browse: false". */
    public static boolean hidden(Facts f) {
        return !f.listed() || internalBy(f) != null;
    }

    /** The search is the item's exact id, with or without the namespace: shows it even when hidden. */
    static boolean exact(Facts f, String query) {
        if (query == null || query.isBlank()) return false;
        String q = query.trim().toLowerCase(Locale.ROOT);
        return q.equals(f.id().toLowerCase(Locale.ROOT)) || q.equals(key(f));
    }

    private static final String[] TOOLS = {"_SWORD", "_AXE", "_PICKAXE", "_SHOVEL", "_HOE", "_HELMET", "_CHESTPLATE", "_LEGGINGS", "_BOOTS",
            "BOW", "TRIDENT", "FISHING_ROD", "SHIELD", "MACE", "SHEARS", "SPEAR", "BRUSH"};

    static boolean tool(Material m) {
        if (m == null) return false;
        String n = m.name();
        for (String t : TOOLS) if (n.endsWith(t)) return true;
        return false;
    }

    public static Category of(Facts f) {
        if (f.tab() != null) return f.tab();
        if (f.vehicle()) return Category.VEHICLE;
        String last = file(f);
        if (last.startsWith("vehicle")) return Category.VEHICLE;   // the transport files' other items too (the worn 지게)
        if (f.furniture()) return Category.MACHINE;
        if (f.cosmetic() || f.voucher()) return Category.COSMETIC;
        if (f.gear() || tool(f.material())) return Category.GEAR;
        if (last.startsWith("crop") || last.startsWith("seed")) return Category.CROP;
        if (last.startsWith("fish")) return Category.FISH;
        if (f.food()) return Category.FOOD;
        if (last.startsWith("job") || last.startsWith("good") || last.startsWith("material")) return Category.GOODS;
        return Category.OTHER;
    }

    /** The name without MiniMessage tags, for searching. */
    static String plain(String miniMessage) {
        return miniMessage == null ? "" : miniMessage.replaceAll("<[^>]*>", "");
    }

    /** Search: every word of the query is in the id or the shown name (ignoring case and spaces in the name). */
    public static boolean matches(Facts f, String query) {
        if (query == null || query.isBlank()) return true;
        String id = f.id().toLowerCase(Locale.ROOT);
        String name = plain(f.name()).toLowerCase(Locale.ROOT);
        String compact = name.replace(" ", "");
        for (String w : query.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
            if (!id.contains(w) && !name.contains(w) && !compact.contains(w)) return false;
        }
        return true;
    }

    /** The items of a category (null = all) that match the query, in content order; hidden ones only on an exact id search. */
    public static <T> List<T> pick(Collection<T> items, Function<T, Facts> facts, Category category, String query) {
        List<T> out = new ArrayList<>();
        for (T t : items) {
            Facts f = facts.apply(t);
            if (hidden(f) && !exact(f, query)) continue;
            if ((category == null || of(f) == category) && matches(f, query)) out.add(t);
        }
        return out;
    }
}
