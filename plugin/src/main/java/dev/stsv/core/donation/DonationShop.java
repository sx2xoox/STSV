package dev.stsv.core.donation;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What the donation shop sells (content/&lt;pack&gt;/donation_shop.yml). Pure: no server.
 *
 * <p>A product has a price in the donation currency and what buying it gives: an item (a custom item's id: a
 * vehicle item is bound to its buyer) and/or commands the console runs for the buyer ({player} is their name:
 * whatever an administrator could hand out with a command can be sold this way). Products stand in categories, in
 * the file's order.
 *
 * @param currency the currency's name ("별")
 * @param symbol   and its sign behind a number ("★")
 * @param notice   lines shown at the top of the shop (how to donate, that this is no official Minecraft product)
 */
public record DonationShop(String currency, String symbol, List<String> notice, Map<String, Category> categories, Map<String, Product> products) {

    public static final DonationShop EMPTY = new DonationShop("별", "★", List.of(), Map.of(), Map.of());

    /**
     * @param once     can be bought once only (something a player has or has not: a vehicle can be bought again)
     * @param item     a custom item's id ("stsv:hyper_car") given into the buyer's inventory, or null (the first of items)
     * @param items    every custom item it gives (a set: several skin books in one product); item and the file's items list together
     * @param commands console commands, {player} their name; may be empty when there is an item
     * @param unlocks  things the buyer owns for good from then on, "kind:id" ("banner:fire", "emote:twerk":
     *                 UnlockModule); a product that only unlocks can be bought once
     * @param icon     what its tile shows instead of the item or the unlocked thing: a custom item's id, an item model
     *                 of the pack ("stsv:gui/star") or a material; may be null
     * @param description lines ("\n" between them) under the name
     */
    public record Product(String id, String name, String description, long price, boolean once, String item, List<String> items,
                          List<String> commands, List<String> unlocks, String icon) {}

    /** @param icon the tab's icon: an item model of the pack or a material; may be null */
    /**
     * A tab of the shop. {@code rows}: where a new row starts in the menu (the product's index in {@code products}),
     * from a {@code "|"} between products in the file: the menu leaves the rest of the row before it empty.
     */
    public record Category(String id, String name, List<String> products, String icon, List<Integer> rows) {
        public Category(String id, String name, List<String> products, String icon) {
            this(id, name, products, icon, List.of());
        }
    }

    /** "300★" */
    /** The cosmetics a product's commands give (관리자 치장 지급 {player} <id>), as namespaced ids. */
    public static List<String> cosmeticsGiven(Product product) {
        List<String> out = new java.util.ArrayList<>();
        for (String c : product.commands()) {
            String[] w = c.trim().split("\\s+");
            if (w.length == 5 && w[0].equals("관리자") && w[1].equals("치장") && w[2].equals("지급") && w[3].equals("{player}")) {
                out.add(w[4].contains(":") ? w[4] : "stsv:" + w[4]);
            }
        }
        return out;
    }

    /** What a buyer does next with a product (the 구매 완료 screen's buttons). */
    public enum After {
        /** cosmetics: wear them, try them on */
        COSMETIC,
        /** a title banner: put it on */
        BANNER,
        /** an emote: on the wheel, play it */
        EMOTE,
        /** a vehicle item: stand it on the ground */
        VEHICLE,
        /** other items in the inventory, or anything else */
        OTHER
    }

    /** What a product is, for what to do next: cosmetics first, then what it unlocks, then its items. */
    public static After after(Product product, Predicate<String> vehicle) {
        if (!cosmeticsGiven(product).isEmpty()) return After.COSMETIC;
        for (String u : product.unlocks()) {
            if (u.startsWith("banner:")) return After.BANNER;
            if (u.startsWith("emote:")) return After.EMOTE;
        }
        List<String> items = new ArrayList<>(product.items());
        if (product.item() != null) items.add(product.item());
        for (String i : items) if (vehicle.test(i)) return After.VEHICLE;
        return After.OTHER;
    }

    /**
     * The colour a purchase is celebrated in: its best cosmetic's rarity; a product without cosmetics by its price
     * (100 and up legendary, 50 epic, else rare: a purchase is never grey).
     */
    public static dev.stsv.core.content.CustomItem.Rarity rarity(List<dev.stsv.core.content.CustomItem.Rarity> pieces, long price) {
        dev.stsv.core.content.CustomItem.Rarity best = null;
        for (dev.stsv.core.content.CustomItem.Rarity r : pieces) if (r != null && (best == null || r.compareTo(best) > 0)) best = r;
        if (best != null) return best;
        return price >= 100 ? dev.stsv.core.content.CustomItem.Rarity.LEGENDARY
                : price >= 50 ? dev.stsv.core.content.CustomItem.Rarity.EPIC : dev.stsv.core.content.CustomItem.Rarity.RARE;
    }

    public String amount(long n) {
        return String.format("%,d", n) + symbol;
    }

    /** Whether a balance buys a product. */
    public static boolean affords(long balance, Product p) {
        return balance >= p.price();
    }

    /**
     * Reads the file.
     *
     * @param itemExists is there a custom item of this id?
     * @param problems   one line for each thing left out
     */
    public static DonationShop parse(ConfigurationSection file, Predicate<String> itemExists, Consumer<String> problems) {
        String currency = file.getString("currency.name", "별").trim(), symbol = file.getString("currency.symbol", "★").trim();
        // the game's own currency must not be imitated (Minecraft Usage Guidelines)
        if (currency.isEmpty() || currency.toLowerCase(java.util.Locale.ROOT).contains("minecoin") || currency.contains("마인코인")) {
            problems.accept("currency.name: 비어 있거나 마인코인을 떠올리게 하는 이름은 쓸 수 없음 (\"별\" 로 둠)");
            currency = "별";
        }
        Map<String, Product> products = new LinkedHashMap<>();
        ConfigurationSection ps = file.getConfigurationSection("products");
        for (String id : ps == null ? List.<String>of() : ps.getKeys(false)) {
            ConfigurationSection p = ps.getConfigurationSection(id);
            if (p == null || !id.matches("[a-z0-9_]{1,48}")) {
                problems.accept("products." + id + ": id 는 영문 소문자·숫자·_ (48자까지), 값은 { name, price, ... }");
                continue;
            }
            long price = p.getLong("price", -1);
            List<String> items = new ArrayList<>();
            if (p.isString("item")) items.add(p.getString("item"));
            items.addAll(p.getStringList("items"));
            String item = items.isEmpty() ? null : items.getFirst();
            List<String> commands = p.getStringList("commands").stream().map(String::trim).filter(s -> !s.isEmpty())
                    .map(s -> s.startsWith("/") ? s.substring(1) : s).toList();
            if (price < 1) {
                problems.accept("products." + id + ": price 는 1 이상");
                continue;
            }
            List<String> unlocks = new ArrayList<>();
            boolean bad = false;
            for (String u : p.getStringList("unlocks")) {
                if (!u.trim().matches("[a-z_]{1,24}:[a-z0-9_]{1,64}")) {
                    problems.accept("products." + id + ": unlocks 는 \"종류:id\" (예: banner:fire) 인데 " + u);
                    bad = true;
                } else {
                    unlocks.add(u.trim());
                }
            }
            if (bad) continue;
            if (item == null && commands.isEmpty() && unlocks.isEmpty()) {
                problems.accept("products." + id + ": item(s), commands, unlocks 중 하나는 있어야 함 (사도 받는 것이 없음)");
                continue;
            }
            String missing = items.stream().filter(i -> !itemExists.test(i)).findFirst().orElse(null);
            if (missing != null) {
                problems.accept("products." + id + ": 아이템 " + missing + " 이 없음");
                continue;
            }
            if (items.size() > 27) {
                problems.accept("products." + id + ": 아이템은 한 상품에 27개까지");
                continue;
            }
            String description = p.isList("description") ? String.join("\n", p.getStringList("description")) : p.getString("description", "");
            // what is owned for good is bought once (nothing else comes with it that could be wanted twice)
            boolean once = p.getBoolean("once") || (!unlocks.isEmpty() && item == null && commands.isEmpty());
            products.put(id, new Product(id, p.getString("name", id), description, price, once, item, List.copyOf(items), commands, List.copyOf(unlocks),
                    p.getString("icon")));
        }
        Map<String, Category> categories = new LinkedHashMap<>();
        java.util.Set<String> placed = new java.util.HashSet<>();
        ConfigurationSection cs = file.getConfigurationSection("categories");
        for (String id : cs == null ? List.<String>of() : cs.getKeys(false)) {
            ConfigurationSection c = cs.getConfigurationSection(id);
            if (c == null || !id.matches("[a-z0-9_]{1,32}")) {
                problems.accept("categories." + id + ": id 는 영문 소문자·숫자·_, 값은 { name, products: [...] }");
                continue;
            }
            List<String> in = new ArrayList<>();
            List<Integer> rows = new ArrayList<>();
            for (String product : c.getStringList("products")) {
                if (product.equals("|")) {
                    if (!in.isEmpty() && !rows.contains(in.size())) rows.add(in.size());
                } else if (!products.containsKey(product)) problems.accept("categories." + id + ": 모르는 상품 " + product);
                else if (!placed.add(product)) problems.accept("categories." + id + ": " + product + " 는 이미 다른 분류에 있음");
                else in.add(product);
            }
            if (!in.isEmpty()) categories.put(id, new Category(id, c.getString("name", id), List.copyOf(in), c.getString("icon"), List.copyOf(rows)));
        }
        for (String id : products.keySet()) if (!placed.contains(id)) problems.accept("products." + id + ": 어느 분류에도 없어 상점에 보이지 않음");
        return new DonationShop(currency, symbol, List.copyOf(file.getStringList("notice")), Collections.unmodifiableMap(categories),
                Collections.unmodifiableMap(products));
    }
}
