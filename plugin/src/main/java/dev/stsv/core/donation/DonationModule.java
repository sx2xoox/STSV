package dev.stsv.core.donation;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.content.ContentPack;
import dev.stsv.core.content.CustomItem;
import dev.stsv.core.donation.DonationShop.Category;
import dev.stsv.core.donation.DonationShop.Product;
import dev.stsv.core.donation.DonationStore.Entry;
import dev.stsv.core.donation.DonationStore.Kind;
import dev.stsv.core.donation.DonationStore.Outcome;
import dev.stsv.core.gui.menu.MenuHandler;
import dev.stsv.core.gui.menu.MenuSpec;
import dev.stsv.core.gui.menu.MenuView;
import dev.stsv.core.module.StsvModule;
import dev.stsv.core.nickname.Names;
import dev.stsv.core.util.Lang;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * The donation shop (/후원).
 *
 * <p><b>How currency comes in.</b> By hand for now: a player donates (a bank transfer, outside the game), an
 * administrator checks it and credits them with /관리자 후원 지급. That command is the only way in, so whatever is
 * put in front of it later (a payment page calling it) changes nothing here.
 *
 * <p><b>Buying.</b> /후원 opens the shop: the balance, the categories, the products of one, and a screen that asks
 * once more before anything is spent. A purchase is written to the books first ({@link DonationStore}: the price
 * off, a line marked "not delivered"), then handed over and the line marked; if the player has gone meanwhile, or
 * has no room for an item, it waits and is handed over when they next join (or run /후원 받기). One purchase at a
 * time a player.
 *
 * <p><b>What is sold</b> is the file's business (content/stsv/donation_shop.yml). The rule the file's comments
 * state, and nothing here enforces: looks only, nothing that makes a player stronger or richer in the game.
 */
public final class DonationModule implements StsvModule, Listener, TabExecutor {

    public static final String PERMISSION = "stsv.donation";
    private static final String ADMIN_OWNER = "STSV 후원";
    /** Lines of history in chat (admins), in the menu's history tab, and the category tabs the menu has. */
    private static final int HISTORY = 10, MENU_HISTORY = 72, TABS = 7;
    /** The most one credit or take-back may move (a typo guard). */
    private static final long MAX_CHANGE = 10_000_000;
    /** The history's tab (no category may be called this: ids have no '#'). */
    private static final String HISTORY_TAB = "#history";
    /** A star note's id on its item (the note itself is in the books: the item only names it). */
    private static final NamespacedKey NOTE = new NamespacedKey("stsv", "star_note");

    private STSVPlugin plugin;
    private DonationStore store;
    private DonationShop shop = DonationShop.EMPTY;
    /** players with a purchase (or a delivery) under way: one at a time */
    private final Set<UUID> busy = new HashSet<>();

    @Override
    public String id() {
        return "donation";
    }

    @Override
    public void enable(STSVPlugin plugin) {
        this.plugin = plugin;
        store = new DonationStore(plugin.db());
        store.init();
        load();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.admin().add(ADMIN_OWNER, "후원", "지급|회수 <플레이어> <수량> [메모] | 조회 <플레이어> | 내역 <플레이어> | 환불 <내역 번호> [메모] | 증서 <증서 번호>",
                "후원 재화를 주기 (입금 확인 뒤) / 도로 가져가기 / 보유량 보기 / 그 사람의 내역 (출금 · 입금 포함) / 구매 한 건을 물러 값을 돌려주기 / 별 증서 한 장의 발행자 · 입금자", this::admin,
                (s, a) -> a.length == 1 ? List.of("지급", "회수", "조회", "내역", "환불", "증서")
                        : a.length == 2 && !a[0].equals("환불") && !a[0].equals("증서") ? Names.complete(s, a[1]) : a.length == 3 && a[0].equals("지급") ? List.of("100", "300", "500") : List.of());
        plugin.admin().report(ADMIN_OWNER, (s, a) -> store.totals().thenCombine(store.outstanding(), (t, n) -> {
            Bukkit.getScheduler().runTask(plugin, () -> s.sendMessage(Lang.mm("donation.report", "granted", shop.amount(t[0]), "spent", shop.amount(t[1]),
                    "held", shop.amount(t[2]), "players", t[3], "notes", n[0], "noted", shop.amount(n[1]))));
            return null;
        }));
    }

    @Override
    public void disable() {
        if (plugin != null) {
            plugin.admin().removeAll(ADMIN_OWNER);
            HandlerList.unregisterAll(this);
        }
        busy.clear();
    }

    @Override
    public void reload() {
        load();
    }

    /** Reads the last pack's donation_shop.yml that has one (one shop: a later pack replaces it whole). */
    private void load() {
        DonationShop read = DonationShop.EMPTY;
        for (ContentPack pack : plugin.content().packs()) {
            Path f = pack.dir().resolve("donation_shop.yml");
            if (!Files.isRegularFile(f)) continue;
            read = DonationShop.parse(YamlConfiguration.loadConfiguration(f.toFile()), id -> plugin.content().item(id).isPresent(),
                    problem -> plugin.getLogger().warning("[후원] " + pack.id() + "/donation_shop.yml: " + problem));
        }
        shop = read;
    }

    public boolean enabled() {
        return plugin.getConfig().getBoolean("donation.enabled");
    }

    // ------------------------------------------------------------------------------------------
    // /후원
    // ------------------------------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] a) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Lang.msg("common.players-only"));
            return true;
        }
        if (!enabled()) {
            p.sendMessage(Lang.msg("donation.disabled"));
            return true;
        }
        String sub = a.length == 0 ? "" : a[0];
        switch (sub) {
            case "내역", "history" -> openShop(p, HISTORY_TAB);
            case "받기", "claim" -> deliverPending(p, true);
            case "출금", "withdraw" -> withdraw(p, a);
            default -> openShop(p, null);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] a) {
        if (a.length == 2 && a[0].equals("출금")) return List.of(String.valueOf(withdrawMin()), "50", "100");
        return a.length == 1 ? List.of("내역", "받기", "출금").stream().filter(s -> s.startsWith(a[0])).toList() : List.of();
    }

    /** What a shop screen shows of a player's books (read once when it opens). */
    private record Books(DonationStore.Account account, Set<String> owned, int pending, List<Entry> history) {}

    /** Opens the shop (the pack's own menu, menus/donation.yml) on a tab: a category's id, {@link #HISTORY_TAB}, or null for the first category. */
    private void openShop(Player p, String tab) {
        books(p.getUniqueId()).thenAccept(books -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline()) return;
                    String open = HISTORY_TAB.equals(tab) || shop.categories().containsKey(tab) ? tab
                            : shop.categories().isEmpty() ? HISTORY_TAB : shop.categories().keySet().iterator().next();
                    plugin.menus().open(p, "stsv:donation", new ShopScreen(open, books));
                })).exceptionally(err -> failed(p, err));
    }

    /** A player's books, read afresh. */
    private CompletableFuture<Books> books(UUID id) {
        return store.account(id).thenCompose(account -> store.owned(id).thenCompose(owned -> store.undelivered(id).thenCompose(pending ->
                store.history(id, MENU_HISTORY).thenApply(history -> new Books(account, owned, pending.size(), history)))));
    }

    /** The buy screen of a product again (after a preview), with the books read afresh; then, if given, a toast on it. */
    private void openBuy(Player p, Product product, String tab, Component toast) {
        books(p.getUniqueId()).thenAccept(books -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            plugin.menus().open(p, "stsv:donation_buy", new BuyScreen(product, tab, books)).ifPresent(v -> {
                if (toast != null) v.fail(toast);
            });
        })).exceptionally(err -> failed(p, err));
    }

    /** Whether a player has what a product gives for good (bought once, or every thing it unlocks is theirs already). */
    private boolean has(Player p, Product product, Set<String> owned) {
        if (product.once() && owned.contains(product.id())) return true;
        // a product that only gives cosmetics (관리자 치장 지급 {player} <id>) is had once every one of them is
        // (a set's piece bought with the set, or the other way round, is not sold again)
        List<String> cosmetics = DonationShop.cosmeticsGiven(product);
        if (!cosmetics.isEmpty() && cosmetics.size() == product.commands().size() && product.items().isEmpty() && product.unlocks().isEmpty()
                && plugin.cosmetics() != null && plugin.cosmetics().owned(p).containsAll(cosmetics)) return true;
        if (product.unlocks().isEmpty() || plugin.unlocks() == null) return false;
        for (String u : product.unlocks()) if (!plugin.unlocks().has(p.getUniqueId(), u)) return false;
        return true;
    }

    /** A product as an item to look at: its own icon, the item it gives, or the thing it unlocks. */
    private ItemStack look(Product product) {
        ItemStack it = null;
        String icon = product.icon() != null ? product.icon() : product.item();
        if (icon != null) {
            Optional<CustomItem> custom = plugin.content().item(icon);
            if (custom.isPresent()) {
                it = custom.get().create(1);
            } else if (icon.contains(":")) {
                NamespacedKey model = NamespacedKey.fromString(icon);
                it = new ItemStack(Material.PAPER);
                if (model != null) it.editMeta(m -> m.setItemModel(model));
            } else {
                Material material = Material.matchMaterial(icon);
                if (material != null && material.isItem()) it = new ItemStack(material);
            }
        }
        if (it == null && !product.unlocks().isEmpty() && plugin.unlocks() != null) it = plugin.unlocks().icon(product.unlocks().getFirst());
        return it == null ? new ItemStack(Material.PAPER) : it;
    }

    /** A product's tile: its look, its name, what it is (with the player's own preview where there is one), and the lines under it. */
    private ItemStack tile(Player p, Product product, List<Component> under) {
        ItemStack it = look(product);
        it.editMeta(m -> {
            m.itemName(Lang.item("donation.tile-name", "name", product.name()));
            List<Component> lore = new ArrayList<>();
            if (plugin.unlocks() != null) {
                for (String u : product.unlocks()) {
                    for (Component line : plugin.unlocks().preview(p, u)) lore.add(line.decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
                }
            }
            for (String line : product.description().split("\n")) if (!line.isBlank()) lore.add(dev.stsv.core.util.Text.item(line));
            lore.addAll(under);
            m.lore(lore);
            m.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES);
        });
        return it;
    }

    /** The shop: a tab a category (and the history), the products of the open one. */
    private final class ShopScreen implements MenuHandler {
        private final String tab;
        private final Books books;
        private List<Product> shown = List.of();

        ShopScreen(String tab, Books books) {
            this.tab = tab;
            this.books = books;
        }

        private List<Category> categories() {
            return List.copyOf(shop.categories().values());
        }

        @Override
        public Map<String, String> placeholders(MenuView view) {
            Map<String, String> out = new HashMap<>();
            Category open = shop.categories().get(tab);
            out.put("tab", open == null ? Lang.raw("donation.tab-history") : open.name());
            out.put("balance", shop.amount(books.account().balance()));
            out.put("currency", shop.currency());
            out.put("pending", String.valueOf(books.pending()));
            List<Category> cs = categories();
            for (int k = 1; k <= TABS; k++) {
                out.put("cat_" + k, k <= cs.size() ? cs.get(k - 1).name() : "");
                out.put("count_" + k, k <= cs.size() ? String.valueOf(cs.get(k - 1).products().size()) : "0");
            }
            return out;
        }

        @Override
        public ItemStack button(MenuView view, MenuSpec.Button button, ItemStack base) {
            String action = button.action();
            if (base == null) return null;
            if (action.equals("donation:tab:history")) {
                if (HISTORY_TAB.equals(tab)) base.editMeta(m -> m.setEnchantmentGlintOverride(true));
                return base;
            }
            if (action.startsWith("donation:tab:")) {
                int k = Integer.parseInt(action.substring("donation:tab:".length()));
                List<Category> cs = categories();
                if (k > cs.size()) return null;                 // no such category: an empty tab
                Category c = cs.get(k - 1);
                ItemStack it = c.icon() == null ? base : icon(c.icon(), base);
                it.editMeta(m -> {
                    m.itemName(base.getItemMeta().itemName());
                    m.lore(base.getItemMeta().lore());
                    if (c.id().equals(tab)) m.setEnchantmentGlintOverride(true);
                });
                return it;
            }
            if (button.key() == 'I') {
                List<Component> lines = new ArrayList<>();
                for (String line : shop.notice()) lines.add(dev.stsv.core.util.Text.item(line));
                base.editMeta(m -> m.lore(lines));
            }
            return base;
        }

        /** A category's icon: an item model of the pack ("stsv:gui/don_car") or a material ("NAME_TAG"). */
        private ItemStack icon(String icon, ItemStack base) {
            if (icon.contains(":")) {
                NamespacedKey model = NamespacedKey.fromString(icon);
                ItemStack it = new ItemStack(Material.PAPER);
                if (model != null) it.editMeta(m -> m.setItemModel(model));
                return it;
            }
            Material material = Material.matchMaterial(icon);
            return material != null && material.isItem() ? new ItemStack(material) : base;
        }

        @Override
        public List<ItemStack> list(MenuView view) {
            Player p = view.player();
            List<ItemStack> out = new ArrayList<>();
            if (HISTORY_TAB.equals(tab)) {
                shown = List.of();
                for (Entry e : books.history()) {
                    boolean waiting = e.kind() == Kind.BUY && !e.delivered();
                    ItemStack it = new ItemStack(switch (e.kind()) {
                        case BUY -> Material.PAPER;
                        case GRANT -> Material.NETHER_STAR;
                        case WITHDRAW -> Material.GOLD_NUGGET;
                        case DEPOSIT -> Material.GOLD_INGOT;
                        default -> Material.MAP;
                    });
                    it.editMeta(m -> {
                        m.itemName(Lang.item("donation.history-tile-name", "number", e.id(), "what", what(e)));
                        m.lore(Lang.items(waiting ? "donation.history-tile-lore-pending" : "donation.history-tile-lore", "when", when(e.created()),
                                "amount", (e.amount() > 0 ? "+" : "") + shop.amount(e.amount()), "balance", shop.amount(e.balance())));
                    });
                    out.add(it);
                }
                return out;
            }
            Category c = shop.categories().get(tab);
            // a "|" in the tab's list starts a new row: the rest of the row before it stays empty (null in shown)
            List<Product> products = new ArrayList<>();
            List<String> ids = c == null ? List.of() : c.products();
            for (int i = 0; i < ids.size(); i++) {
                if (c.rows().contains(i)) while (products.size() % 9 != 0) products.add(null);
                products.add(shop.products().get(ids.get(i)));
            }
            shown = products;
            for (Product product : products) {
                if (product == null) {
                    out.add(null);
                    continue;
                }
                boolean owned = has(p, product, books.owned()), affords = DonationShop.affords(books.account().balance(), product);
                out.add(tile(p, product, Lang.items(owned ? "donation.tile-lore-owned" : affords ? "donation.tile-lore" : "donation.tile-lore-short",
                        "price", shop.amount(product.price()), "short", shop.amount(Math.max(0, product.price() - books.account().balance())))));
            }
            return out;
        }

        @Override
        public void onListClick(MenuView view, int index, ClickType click) {
            Player p = view.player();
            if (index < 0 || index >= shown.size()) return;
            Product product = shown.get(index);
            if (product == null) return;   // an empty slot at a row's end
            if (has(p, product, books.owned())) {
                view.fail(Lang.mm("donation.toast-owned"));
                return;
            }
            if (!DonationShop.affords(books.account().balance(), product)) {
                view.fail(Lang.mm("donation.toast-short", "short", shop.amount(product.price() - books.account().balance())));
                return;
            }
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) plugin.menus().open(p, "stsv:donation_buy", new BuyScreen(product, tab, books));
            });
        }

        @Override
        public void onAction(MenuView view, String action, ClickType click) {
            Player p = view.player();
            if (action.equals("donation:claim")) {
                view.close();
                deliverPending(p, true);
                return;
            }
            if (!action.startsWith("donation:tab:")) return;
            String word = action.substring("donation:tab:".length());
            String next;
            if (word.equals("history")) {
                next = HISTORY_TAB;
            } else {
                int k = Integer.parseInt(word);
                List<Category> cs = categories();
                if (k > cs.size()) return;
                next = cs.get(k - 1).id();
            }
            if (next.equals(tab)) return;
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.6f);
            // the title names the tab: the menu is opened again (next tick, never inside its own click)
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) plugin.menus().open(p, "stsv:donation", new ShopScreen(next, books));
            });
        }
    }

    /** The skinned tools a product's skin books would show (one a book: a set shows its six in turn). */
    private List<ItemStack> previewTools(Product product) {
        List<ItemStack> out = new ArrayList<>();
        if (plugin.skins() == null) return out;
        List<String> ids = new ArrayList<>(product.items());
        if (product.item() != null && !ids.contains(product.item())) ids.add(product.item());
        for (String id : ids) plugin.content().item(id).flatMap(plugin.skins()::previewTool).ifPresent(out::add);
        return out;
    }

    /** One product, once more, with the one button that buys it: nothing is bought by a single click in the shop. */
    private final class BuyScreen implements MenuHandler {
        private final Product product;
        private final String tab;
        private final Books books;
        private boolean done;

        BuyScreen(Product product, String tab, Books books) {
            this.product = product;
            this.tab = tab;
            this.books = books;
        }

        @Override
        public Map<String, String> placeholders(MenuView view) {
            return Map.of("head", Lang.raw("donation.buy-head"), "name", product.name(), "price", shop.amount(product.price()),
                    "balance", shop.amount(books.account().balance()), "after", shop.amount(books.account().balance() - product.price()));
        }

        @Override
        public ItemStack button(MenuView view, MenuSpec.Button button, ItemStack base) {
            if (button.key() == 'V' && base != null) {
                // what 미리보기 does for this product: a test drive, the emote on my puppet, the wardrobe's mannequin
                String key = switch (preview(product)) {
                    case VEHICLE -> "donation.preview-drive";
                    case EMOTE -> "donation.preview-emote";
                    case COSMETIC -> null;
                    default -> "donation.preview-none";
                };
                if (key != null) base.editMeta(m -> {
                    m.itemName(Lang.item(key));
                    m.lore(Lang.items(key + "-lore"));
                });
                return base;
            }
            if (button.key() != 'O') return base;
            return tile(view.player(), product, Lang.items("donation.tile-lore-confirm", "price", shop.amount(product.price())));
        }

        @Override
        public void onAction(MenuView view, String action, ClickType click) {
            Player p = view.player();
            if (action.equals("donation:back")) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline()) openShop(p, tab);
                });
            } else if (action.equals("donation:preview")) {
                preview(view, p, product, tab);
            } else if (action.equals("donation:confirm") && !done) {
                Component why = refusal(p, product);
                if (why != null) {
                    view.fail(why);
                    return;
                }
                done = true;                    // one purchase a screen, however fast the clicks come
                buy(p, product, tab, view);
            }
        }
    }

    /** What a product's 미리보기 shows: a car to drive, an emote, looks on the mannequin (COSMETIC), or nothing (OTHER). */
    private DonationShop.After preview(Product product) {
        if (!DonationShop.cosmeticsGiven(product).isEmpty() || !previewTools(product).isEmpty()) return DonationShop.After.COSMETIC;
        if (previewCar(product) != null) return DonationShop.After.VEHICLE;
        if (previewEmote(product) != null) return DonationShop.After.EMOTE;
        return DonationShop.After.OTHER;
    }

    /** The vehicle a product gives, to drive for a while (null: none, or no vehicles on this server). */
    private CustomItem previewCar(Product product) {
        if (plugin.vehicles() == null) return null;
        List<String> ids = new ArrayList<>(product.items());
        if (product.item() != null) ids.add(product.item());
        for (String id : ids) {
            Optional<CustomItem> c = plugin.content().item(id).filter(CustomItem::isVehicle);
            if (c.isPresent()) return c.get();
        }
        return null;
    }

    /** The emote a product unlocks (null: none, or emotes are off). */
    private dev.stsv.core.emote.EmoteSpec previewEmote(Product product) {
        if (plugin.emotes() == null || !plugin.emotes().enabled()) return null;
        for (String u : product.unlocks()) {
            if (u.startsWith("emote:")) {
                dev.stsv.core.emote.EmoteSpec e = plugin.emotes().all().get(u.substring("emote:".length()));
                if (e != null) return e;
            }
        }
        return null;
    }

    /** A test drive lasts this long; an emote's preview at most this long (seconds). */
    private static final int DRIVE_SECONDS = 30, EMOTE_SECONDS = 10;

    /** 미리보기: shows the product, and comes back to its buy screen afterwards. */
    private void preview(MenuView view, Player p, Product product, String tab) {
        Runnable back = () -> openBuy(p, product, tab, null);
        switch (preview(product)) {
            case COSMETIC -> {
                if (plugin.cosmetics() == null) {
                    view.fail(Lang.mm("donation.no-preview"));
                    return;
                }
                List<String> looks = DonationShop.cosmeticsGiven(product);
                List<ItemStack> tools = previewTools(product);
                view.close();
                // the wardrobe's camera: it says itself why it cannot open (in the air, hurt, riding...)
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline()) plugin.cosmetics().tryOn(p, looks, tools, back);
                });
            }
            case VEHICLE -> {
                CustomItem car = previewCar(product);
                view.close();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline()) return;
                    String why = plugin.vehicles().testDrive(p, car, DRIVE_SECONDS, back);
                    if (why != null) openBuy(p, product, tab, Lang.mm(why));   // said on the product's screen again
                });
            }
            case EMOTE -> {
                dev.stsv.core.emote.EmoteSpec emote = previewEmote(product);
                view.close();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline()) plugin.emotes().preview(p, emote, EMOTE_SECONDS, back);
                });
            }
            default -> view.fail(Lang.mm("donation.no-preview"));
        }
    }

    /** Why a product cannot be bought by this player now (said on the buy screen), or null. Nothing is spent. */
    private Component refusal(Player p, Product product) {
        if (!sellable(product)) return Lang.mm("donation.not-sellable", "name", product.name());
        if (has(p, product, Set.of())) return Lang.mm("donation.already", "name", product.name());
        if (!room(p, product)) return Lang.mm("donation.no-room");
        if (busy.contains(p.getUniqueId())) return Lang.mm("donation.busy");
        return null;
    }

    /** Says something on the menu if it is still open (a toast), else in the chat. */
    private void tell(Player p, MenuView view, Component message) {
        if (!p.isOnline()) return;
        if (view != null && p.getOpenInventory().getTopInventory().getHolder(false) == view) view.fail(message);
        else p.sendMessage(dev.stsv.core.util.Text.mm(Lang.prefix()).append(message));
    }

    private Void failed(Player p, Throwable err) {
        plugin.getLogger().log(Level.WARNING, "[후원] " + p.getName() + ": 장부를 읽거나 쓰지 못함", err);
        Bukkit.getScheduler().runTask(plugin, () -> {
            busy.remove(p.getUniqueId());
            if (p.isOnline()) p.sendMessage(Lang.msg("donation.error"));
        });
        return null;
    }

    // ------------------------------------------------------------------------------------------
    // Buying and handing over
    // ------------------------------------------------------------------------------------------

    /** Whether what a product gives can be put into the player's hands now (an empty slot for each of its items). */
    private boolean room(Player p, Product product) {
        if (product.items().isEmpty()) return true;
        int free = 0;
        for (ItemStack slot : p.getInventory().getStorageContents()) if (slot == null || slot.isEmpty()) free++;
        return free >= product.items().size();
    }

    /** Whether everything a product unlocks still exists (a theme that was taken out of the pack cannot be sold). */
    private boolean sellable(Product product) {
        if (product.unlocks().isEmpty()) return true;
        if (plugin.unlocks() == null) return false;
        for (String u : product.unlocks()) if (!plugin.unlocks().exists(u)) return false;
        return true;
    }

    /**
     * tab: the shop's tab to come back to from the 구매 완료 screen. view: the buy screen, where a refusal is said
     * while it is open (else in the chat).
     */
    private void buy(Player p, Product product, String tab, MenuView view) {
        UUID id = p.getUniqueId();
        Component why = refusal(p, product);
        if (why != null) {
            tell(p, view, why);
            return;
        }
        busy.add(id);
        store.change(id, p.getName(), -product.price(), Kind.BUY, product.id(), product.name(), p.getName(), product.once(), System.currentTimeMillis())
                .thenAccept(r -> Bukkit.getScheduler().runTask(plugin, () -> {
                    busy.remove(id);
                    if (r.outcome() == Outcome.SHORT) {
                        tell(p, view, Lang.mm("donation.short", "price", shop.amount(product.price()), "balance", shop.amount(r.balance())));
                        return;
                    }
                    if (r.outcome() == Outcome.ALREADY) {
                        tell(p, view, Lang.mm("donation.already", "name", product.name()));
                        return;
                    }
                    plugin.getLogger().info("[후원] " + p.getName() + " 구매 #" + r.entry() + ": " + product.id() + " (" + shop.amount(product.price())
                            + ", 남은 " + shop.amount(r.balance()) + ")");
                    if (!p.isOnline()) return;      // paid, not delivered: handed over when they join
                    p.sendMessage(Lang.msg("donation.bought", "name", product.name(), "price", shop.amount(product.price()), "balance", shop.amount(r.balance())));
                    // handed over, then one celebration and the 구매 완료 screen with what to do next
                    handOver(p, r.entry(), product, () -> openDone(p, product, tab, r.balance()));
                })).exceptionally(err -> failed(p, err));
    }

    /**
     * Hands a paid purchase over: first the line is marked delivered (only one caller ever gets a yes), then the
     * item and the commands follow, and one celebration. No room for the item: it stays undelivered, and the player is
     * told how to get it. done: what follows a fresh purchase (the 구매 완료 screen); null for one handed over late
     * (on joining, /후원 받기), which says so in the chat instead.
     */
    private void handOver(Player p, long entry, Product product, Runnable done) {
        if (!room(p, product)) {
            if (done != null) p.closeInventory();   // the buy screen would hide the line
            p.sendMessage(Lang.msg("donation.pending-room", "name", product.name()));
            return;
        }
        store.delivered(entry).thenAccept(first -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!first) return;
            if (!p.isOnline()) {
                // marked, and they left before the next tick: unmarking is not safe (it might be handed over twice), so say so loudly
                plugin.getLogger().warning("[후원] 구매 #" + entry + " (" + product.id() + "): 지급 표시 뒤 " + p.getName()
                        + " 이(가) 나갔습니다. 직접 지급해 주세요: " + (product.items().isEmpty() ? product.commands() : "/관리자 지급 " + p.getName() + " " + String.join(", ", product.items())));
                return;
            }
            int pieces = give(p, product);
            celebrate(p, product, pieces);
            if (done != null) done.run();
            else p.sendMessage(Lang.msg("donation.delivered", "name", product.name()));
        })).exceptionally(err -> failed(p, err));
    }

    /** The 구매 완료 screen (the buy screen's menu, its buttons now what to do next). */
    private void openDone(Player p, Product product, String tab, long balance) {
        if (!p.isOnline()) return;
        plugin.menus().open(p, "stsv:donation_buy", new DoneScreen(product, tab, balance));
    }

    /**
     * After a purchase: the product, and what to do with it now. The buy screen's three buttons become: the main next
     * step (장착 · 휠에 놓기 · 세우기, or 확인), a second one where there is one (입어 보기 · 해 보기), and back to the shop.
     */
    private final class DoneScreen implements MenuHandler {
        private final Product product;
        private final String tab;
        private final long balance;
        private final DonationShop.After after;

        DoneScreen(Product product, String tab, long balance) {
            this.product = product;
            this.tab = tab;
            this.balance = balance;
            this.after = DonationShop.after(product, id -> plugin.content().item(id).map(CustomItem::isVehicle).orElse(false));
        }

        @Override
        public Map<String, String> placeholders(MenuView view) {
            return Map.of("head", Lang.raw("donation.done-head"), "name", product.name(), "price", shop.amount(product.price()),
                    "balance", shop.amount(balance), "after", shop.amount(balance));
        }

        /** The key of a button's words (its name; its lore is key + "-lore"), null for no button. */
        private String words(char key) {
            return switch (key) {
                case 'Y' -> switch (after) {
                    case COSMETIC -> plugin.cosmetics() == null ? "donation.done-ok" : "donation.done-wear";
                    case BANNER -> "donation.done-wear";
                    case EMOTE -> "donation.done-wheel";
                    case VEHICLE -> "donation.done-place";
                    default -> "donation.done-ok";
                };
                case 'V' -> switch (after) {
                    case COSMETIC -> plugin.cosmetics() == null ? null : "donation.done-try";
                    case EMOTE -> "donation.done-play";
                    default -> null;
                };
                case 'C' -> "donation.done-shop";
                default -> "";
            };
        }

        @Override
        public ItemStack button(MenuView view, MenuSpec.Button button, ItemStack base) {
            if (button.key() == 'O') return tile(view.player(), product, Lang.items("donation.done-lore"));
            String key = words(button.key());
            if (key == null) return null;
            if (key.isEmpty() || base == null) return base;
            base.editMeta(m -> {
                m.itemName(Lang.item(key));
                m.lore(Lang.items(key + "-lore"));
            });
            return base;
        }

        @Override
        public void onAction(MenuView view, String action, ClickType click) {
            Player p = view.player();
            switch (action) {
                case "donation:confirm" -> next(view, p);
                case "donation:preview" -> second(view, p);
                case "donation:back" -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline()) openShop(p, tab);
                });
                default -> { }
            }
        }

        /** The main next step. */
        private void next(MenuView view, Player p) {
            switch (after) {
                case COSMETIC -> {
                    if (plugin.cosmetics() == null) {
                        view.close();
                        return;
                    }
                    int worn = 0;
                    for (String id : DonationShop.cosmeticsGiven(product)) {
                        Optional<CustomItem> c = plugin.content().item(id).filter(i -> i.cosmetic() != null && plugin.cosmetics().owns(p, i));
                        if (c.isPresent()) {
                            plugin.cosmetics().equip(p, c.get());
                            worn++;
                        }
                    }
                    if (worn > 0) view.toast(true, Lang.mm("donation.done-worn"));
                    else view.fail(Lang.mm("donation.done-not-yet"));
                }
                case BANNER -> {
                    String theme = product.unlocks().stream().filter(u -> u.startsWith("banner:")).map(u -> u.substring(7)).findFirst().orElse(null);
                    if (plugin.banners() != null && theme != null && plugin.banners().wear(p, theme)) view.toast(true, Lang.mm("donation.done-banner-worn"));
                    else view.fail(Lang.mm("donation.done-not-yet"));
                }
                case EMOTE -> {
                    view.close();
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (p.isOnline()) p.performCommand("감정표현");   // the wheel: a right-click on a place picks what goes there
                    });
                }
                case VEHICLE -> {
                    view.close();
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (p.isOnline()) toHand(p);
                    });
                }
                default -> view.close();
            }
        }

        /** The second step: try the looks on, play the emote. */
        private void second(MenuView view, Player p) {
            if (after == DonationShop.After.COSMETIC && plugin.cosmetics() != null) {
                List<String> looks = DonationShop.cosmeticsGiven(product);
                view.close();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline()) plugin.cosmetics().tryOn(p, looks, List.of(), () -> openDone(p, product, tab, balance));
                });
            } else if (after == DonationShop.After.EMOTE) {
                dev.stsv.core.emote.EmoteSpec e = previewEmote(product);
                if (e == null) return;
                view.close();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline()) plugin.emotes().play(p, e);
                });
            }
        }

        /** 세우기: the vehicle bought into the hand (from the bag onto the hotbar's held place), and how to stand it up. */
        private void toHand(Player p) {
            var inv = p.getInventory();
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack it = inv.getItem(i);
                Optional<CustomItem> c = plugin.content().itemOf(it).filter(CustomItem::isVehicle);
                if (c.isEmpty() || !product.items().contains(c.get().key().asString()) && !c.get().key().asString().equals(product.item())) continue;
                if (i < 9) {
                    inv.setHeldItemSlot(i);
                } else {
                    int held = inv.getHeldItemSlot();
                    ItemStack was = inv.getItem(held);
                    inv.setItem(held, it);
                    inv.setItem(i, was);
                }
                break;
            }
            dev.stsv.core.hud.HudModule.flash(p, Lang.mm("donation.done-place-hint", "name", product.name()), 5000);
            p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_GENERIC, 0.7f, 1.2f);
        }
    }

    /** One celebration for a purchase, however many pieces it gave: its name as a title in its rarity's colour, sparkles, a fanfare. */
    private void celebrate(Player p, Product product, int pieces) {
        List<CustomItem.Rarity> rarities = new ArrayList<>();
        for (String id : DonationShop.cosmeticsGiven(product)) {
            plugin.content().item(id).filter(c -> c.cosmetic() != null).ifPresent(c -> rarities.add(c.cosmetic().rarity()));
        }
        CustomItem.Rarity r = DonationShop.rarity(rarities, product.price());
        Component sub = pieces > 1 ? Lang.mm("donation.celebrate-subtitle-set", "count", pieces) : Lang.mm("donation.celebrate-subtitle");
        p.showTitle(net.kyori.adventure.title.Title.title(Lang.mm("donation.celebrate-title", "name", product.name(), "color", r.color), sub,
                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(200), java.time.Duration.ofMillis(3000), java.time.Duration.ofMillis(700))));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.1f);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.3f);
        org.bukkit.Location at = p.getLocation().add(0, 1, 0);
        p.getWorld().spawnParticle(org.bukkit.Particle.TOTEM_OF_UNDYING, at, 70, 0.4, 0.6, 0.4, 0.4);
        p.getWorld().spawnParticle(org.bukkit.Particle.END_ROD, at, 25, 0.6, 0.8, 0.6, 0.05);
    }

    /** Hands over what a product gives; how many pieces (items, unlocks, cosmetics) that was, for the one celebration. */
    private int give(Player p, Product product) {
        int pieces = 0;
        for (String id : product.items()) {
            Optional<CustomItem> item = plugin.content().item(id);
            if (item.isPresent()) {
                ItemStack stack = item.get().create(1);
                // a vehicle is its buyer's from the start (bound: only they place it)
                if (plugin.vehicles() != null) plugin.vehicles().bind(stack, p.getUniqueId(), p.getName());
                p.getInventory().addItem(stack).values().forEach(rest -> p.getWorld().dropItem(p.getLocation(), rest));
                pieces++;
            } else {
                plugin.getLogger().warning("[후원] 상품 " + product.id() + " 의 아이템 " + id + " 이 없어 " + p.getName() + " 에게 주지 못했습니다.");
            }
        }
        if (plugin.unlocks() != null) {
            for (String u : product.unlocks()) {
                String[] thing = dev.stsv.core.unlock.UnlockModule.split(u);
                if (thing != null) {
                    plugin.unlocks().grant(p.getUniqueId(), thing[0], thing[1], "donation:" + product.id());
                    pieces++;
                }
            }
        }
        // a set's pieces come one command each: each would celebrate on its own (nine titles at once), so they are only
        // counted here and the purchase celebrates once (celebrate)
        dev.stsv.core.util.Celebrations.SHARED.hold(p.getUniqueId());
        int other = 0;
        try {
            for (String command : product.commands()) {
                String line = command.replace("{player}", p.getName());
                try {
                    if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line)) plugin.getLogger().warning("[후원] 상품 " + product.id() + " 의 명령어를 모름: " + line);
                    else other++;
                } catch (RuntimeException e) {
                    plugin.getLogger().log(Level.WARNING, "[후원] 상품 " + product.id() + " 의 명령어 실패: " + line, e);
                }
            }
        } finally {
            int cosmetics = dev.stsv.core.util.Celebrations.SHARED.release(p.getUniqueId()).size();
            pieces += Math.max(cosmetics, other);
        }
        return pieces;
    }

    /** Hands over what a player paid for and has not got yet. loud: tell them when there is nothing. */
    private void deliverPending(Player p, boolean loud) {
        store.undelivered(p.getUniqueId()).thenAccept(list -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            if (list.isEmpty()) {
                if (loud) p.sendMessage(Lang.msg("donation.nothing-pending"));
                return;
            }
            for (Entry e : list) {
                Product product = shop.products().get(e.product());
                if (product == null) {
                    plugin.getLogger().warning("[후원] " + p.getName() + " 의 구매 #" + e.id() + ": 상품 " + e.product() + " 이 이제 상점에 없어 주지 못했습니다 (환불: /관리자 후원 환불 " + e.id() + ")");
                    p.sendMessage(Lang.msg("donation.pending-gone", "number", e.id()));
                    continue;
                }
                handOver(p, e.id(), product, null);
            }
        })).exceptionally(err -> failed(p, err));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!enabled()) return;
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) deliverPending(p, false);
        }, 60L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        busy.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------------------------------
    // Star notes: currency out as an item (traded between players), paid in by whoever uses it
    // ------------------------------------------------------------------------------------------

    private boolean withdrawOn() {
        return plugin.getConfig().getBoolean("donation.withdraw.enabled");
    }

    private long withdrawMin() {
        return Math.max(1, plugin.getConfig().getLong("donation.withdraw.min"));
    }

    /** /후원 출금 <수량>: the stars off the books first, then the note into the inventory. */
    private void withdraw(Player p, String[] a) {
        if (!withdrawOn()) {
            p.sendMessage(Lang.msg("donation.withdraw-off"));
            return;
        }
        long amount;
        try {
            amount = a.length > 1 ? Long.parseLong(a[1].replace(",", "")) : 0;
        } catch (NumberFormatException e) {
            amount = 0;
        }
        long min = withdrawMin();
        if (amount < 1 || amount > 10_000_000) {
            p.sendMessage(Lang.msg("donation.withdraw-usage", "min", shop.amount(min)));
            return;
        }
        if (amount < min) {
            p.sendMessage(Lang.msg("donation.withdraw-min", "min", shop.amount(min)));
            return;
        }
        if (p.getInventory().firstEmpty() < 0) {
            p.sendMessage(Lang.msg("donation.withdraw-no-room"));
            return;
        }
        UUID id = p.getUniqueId();
        if (!busy.add(id)) {
            p.sendMessage(Lang.msg("donation.busy"));
            return;
        }
        final long n = amount;
        long now = System.currentTimeMillis();
        store.withdraw(id, p.getName(), n, now).thenAccept(w -> Bukkit.getScheduler().runTask(plugin, () -> {
            busy.remove(id);
            if (w.result().outcome() != Outcome.DONE) {
                if (p.isOnline()) p.sendMessage(Lang.msg("donation.short", "price", shop.amount(n), "balance", shop.amount(w.result().balance())));
                return;
            }
            ItemStack note = noteItem(w.note(), n, p.getName(), now);
            plugin.getLogger().info("[후원] " + p.getName() + " 출금 #" + w.result().entry() + ": 증서 " + w.note() + " " + shop.amount(n)
                    + " (남은 " + shop.amount(w.result().balance()) + ")");
            if (!p.isOnline()) {
                // off the books and the player gone before the next tick: the note is in the books, an admin can hand it over
                plugin.getLogger().warning("[후원] 증서 " + w.note() + " 를 " + p.getName() + " 에게 주지 못함 (접속 종료). /관리자 후원 증서 "
                        + DonationStore.shortId(w.note()) + " 로 확인 뒤 같은 양을 지급해 주세요 (증서는 입금되지 않은 채로 남음).");
                return;
            }
            p.getInventory().addItem(note).values().forEach(rest -> p.getWorld().dropItem(p.getLocation(), rest));
            p.sendMessage(Lang.msg("donation.withdrawn", "amount", shop.amount(n), "note", DonationStore.shortId(w.note()),
                    "balance", shop.amount(w.result().balance()), "number", w.result().entry()));
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.1f);
        })).exceptionally(err -> {
            Bukkit.getScheduler().runTask(plugin, () -> busy.remove(id));
            return failed(p, err);
        });
    }

    private ItemStack noteItem(String note, long amount, String issuer, long created) {
        ItemStack item = plugin.content().item("stsv:star_note").map(i -> i.create(1)).orElseGet(() -> new ItemStack(Material.PAPER));
        Object[] args = {"amount", shop.amount(amount), "note", DonationStore.shortId(note), "issuer", issuer,
                "date", new SimpleDateFormat("yyyy-MM-dd").format(new Date(created))};
        item.editMeta(m -> {
            m.itemName(Lang.item("donation.note-name", args));
            m.lore(Lang.items("donation.note-lore", args));
            m.setMaxStackSize(1);
            m.getPersistentDataContainer().set(NOTE, PersistentDataType.STRING, note);
        });
        return item;
    }

    private static String noteId(ItemStack item) {
        if (item == null || item.isEmpty() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(NOTE, PersistentDataType.STRING);
    }

    /** Is this a star note (for menus that must treat it apart)? */
    public static boolean isNote(ItemStack item) {
        return noteId(item) != null;
    }

    /** Right-click with a note: the item leaves the hand first, then the books pay it in once. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        String note = noteId(hand);
        if (note == null) return;
        e.setCancelled(true);
        UUID id = p.getUniqueId();
        if (!busy.add(id)) {
            p.sendMessage(Lang.msg("donation.busy"));
            return;
        }
        ItemStack taken = hand.asOne();
        hand.subtract(1);
        store.deposit(note, id, p.getName(), System.currentTimeMillis()).whenComplete((d, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            busy.remove(id);
            if (err != null) {
                plugin.getLogger().log(Level.WARNING, "[후원] 증서 입금 실패 (" + note + ")", err);
                giveBack(p, taken, note);
                if (p.isOnline()) p.sendMessage(Lang.msg("donation.note-error"));
                return;
            }
            if (d.note() == null || !d.fresh()) {
                plugin.getLogger().warning("[후원] " + p.getName() + " 이(가) " + (d.note() == null ? "없는" : "이미 입금된") + " 증서를 쓰려 함: " + note);
                if (p.isOnline()) p.sendMessage(Lang.msg("donation.note-used"));
                return;
            }
            plugin.getLogger().info("[후원] " + p.getName() + " 입금 #" + d.result().entry() + ": 증서 " + note + " " + shop.amount(d.note().amount())
                    + " (발행 " + d.note().issuerName() + ", 보유 " + shop.amount(d.result().balance()) + ")");
            if (!p.isOnline()) return;
            p.sendMessage(Lang.msg("donation.deposited", "amount", shop.amount(d.note().amount()), "note", DonationStore.shortId(note),
                    "issuer", d.note().issuerName(), "balance", shop.amount(d.result().balance()), "number", d.result().entry()));
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        }));
    }

    private void giveBack(Player p, ItemStack item, String note) {
        if (!p.isOnline()) {
            plugin.getLogger().warning("[후원] 증서를 돌려주지 못함 (접속 종료): " + p.getName() + " " + note + " (입금되지 않은 채로 남음)");
            return;
        }
        p.getInventory().addItem(item).values().forEach(rest -> p.getWorld().dropItem(p.getLocation(), rest));
    }

    private void noteInfo(CommandSender s, String prefix) {
        store.notes(prefix).thenAccept(list -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (list.isEmpty()) {
                s.sendMessage(Lang.msg("donation.admin-note-none", "note", prefix));
                return;
            }
            for (DonationStore.Note n : list) {
                String state = n.cashedBy() == null ? Lang.raw("donation.admin-note-out")
                        : Lang.raw("donation.admin-note-cashed", "player", n.cashedName(), "when", when(n.cashedAt()));
                s.sendMessage(Lang.mm("donation.admin-note", "note", n.id(), "amount", shop.amount(n.amount()), "issuer", n.issuerName(),
                        "created", when(n.created()), "state", state));
            }
        })).exceptionally(err -> {
            plugin.getLogger().log(Level.WARNING, "[후원] 증서 조회 실패", err);
            return null;
        });
    }

    // ------------------------------------------------------------------------------------------
    // History, administrators
    // ------------------------------------------------------------------------------------------

    private static String when(long millis) {
        return new SimpleDateFormat("MM-dd HH:mm").format(new Date(millis));
    }

    private String what(Entry e) {
        Product product = e.product() == null ? null : shop.products().get(e.product());
        String name = product != null ? product.name() : e.product() != null ? e.product() : e.note() == null ? "" : e.note();
        return Lang.raw("donation.kind." + e.kind().name().toLowerCase(java.util.Locale.ROOT)) + (name.isBlank() ? "" : " · " + name);
    }

    private void history(CommandSender to, UUID player, String name) {
        store.account(player).thenCombine(store.history(player, HISTORY), (account, list) -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                to.sendMessage(Lang.msg("donation.history-head", "player", name, "balance", shop.amount(account.balance()), "granted", shop.amount(account.granted()),
                        "spent", shop.amount(account.spent())));
                if (list.isEmpty()) to.sendMessage(Lang.msg("donation.history-none"));
                for (Entry e : list) {
                    to.sendMessage(Lang.mm(e.kind() == Kind.BUY && !e.delivered() ? "donation.history-pending" : "donation.history-entry", "number", e.id(),
                            "when", when(e.created()), "what", what(e), "amount", (e.amount() > 0 ? "+" : "") + shop.amount(e.amount()), "balance", shop.amount(e.balance())));
                }
            });
            return null;
        }).exceptionally(err -> {
            plugin.getLogger().log(Level.WARNING, "[후원] 내역을 읽지 못함", err);
            return null;
        });
    }

    // ------------------------------------------------------------------------------------------
    // For other plugins: credits by the server itself (a fishing tournament's prize)
    // ------------------------------------------------------------------------------------------

    /**
     * Credits stars to a player exactly as /관리자 후원 지급 does: one GRANT line in the books (the same store call),
     * the same server log line, and the same message and sound to the player if they are online. For prizes the
     * server hands out itself; {@code actor} names the source, e.g. "system:fishing" (it is what
     * {@link #starsGrantedSince} sums by, at most 32 characters are kept).
     *
     * @param name   the player's account name (null: looked up)
     * @param amount 1 .. 10,000,000
     * @return true when the line went in; false for a refused amount or a failure (logged). Completes on the
     *         database's thread: go back to the main thread before touching the world.
     */
    public CompletableFuture<Boolean> grantStars(UUID player, String name, long amount, String note, String actor) {
        if (player == null || store == null || amount < 1 || amount > MAX_CHANGE || actor == null || actor.isBlank()) {
            return CompletableFuture.completedFuture(false);
        }
        String who = name == null || name.isBlank() ? Names.real(player) : name;
        return change(player, who, amount, true, note, actor).handle((r, err) -> {
            if (err != null) {
                plugin.getLogger().log(Level.WARNING, "[후원] " + actor + " 지급 실패 (" + who + ", " + amount + ")", err);
                return false;
            }
            return r.outcome() == Outcome.DONE;
        });
    }

    /**
     * The stars credited to a player by one actor (as {@link #grantStars} wrote it) since a moment, from the books:
     * for a daily cap. Completes on the database's thread.
     */
    public CompletableFuture<Long> starsGrantedSince(UUID player, String actor, long sinceMillis) {
        if (player == null || store == null || actor == null) return CompletableFuture.completedFuture(0L);
        return store.grantedSince(player, actor, sinceMillis);
    }

    /**
     * One credit (give) or take-back in the books; once written, the server log line and, for a credit, the
     * player's message and sound (on the main thread). The result completes on the database's thread.
     */
    private CompletableFuture<DonationStore.Result> change(UUID id, String name, long amount, boolean give, String note, String actor) {
        return store.change(id, name, give ? amount : -amount, give ? Kind.GRANT : Kind.REVOKE, null, note, actor, false, System.currentTimeMillis())
                .thenApply(r -> {
                    if (r.outcome() != Outcome.DONE) return r;
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        plugin.getLogger().info("[후원] " + actor + " → " + name + " " + (give ? "지급 " : "회수 ") + shop.amount(amount) + " (#" + r.entry()
                                + ", 보유 " + shop.amount(r.balance()) + (note == null ? "" : ", " + note) + ")");
                        Player target = Bukkit.getPlayer(id);
                        if (target != null && give) {
                            target.sendMessage(Lang.msg("donation.received", "amount", shop.amount(amount), "balance", shop.amount(r.balance())));
                            target.playSound(target.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.1f);
                        }
                    });
                    return r;
                });
    }

    private void admin(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "" : a[0];
        String actor = s instanceof Player p ? p.getName() : "console";
        switch (sub) {
            case "지급", "give", "회수", "take" -> {
                boolean give = sub.equals("지급") || sub.equals("give");
                long parsed;
                try {
                    parsed = a.length > 2 ? Long.parseLong(a[2].replace(",", "")) : 0;
                } catch (NumberFormatException e) {
                    parsed = 0;
                }
                final long amount = parsed;
                if (amount < 1 || amount > MAX_CHANGE) {
                    s.sendMessage(Lang.msg("donation.admin-usage"));
                    return;
                }
                String note = a.length > 3 ? String.join(" ", java.util.Arrays.copyOfRange(a, 3, a.length)) : null;
                Names.find(a[1], found -> {
                    if (found.isEmpty()) {
                        s.sendMessage(Lang.msg("donation.admin-no-player", "name", a[1]));
                        return;
                    }
                    UUID id = found.get();
                    String name = Names.real(id);
                    change(id, name, amount, give, note, actor)
                            .thenAccept(r -> Bukkit.getScheduler().runTask(plugin, () -> {
                                if (r.outcome() != Outcome.DONE) {
                                    s.sendMessage(Lang.msg("donation.admin-short", "player", name, "balance", shop.amount(r.balance())));
                                    return;
                                }
                                s.sendMessage(Lang.msg(give ? "donation.admin-given" : "donation.admin-taken", "player", name, "amount", shop.amount(amount),
                                        "balance", shop.amount(r.balance()), "number", r.entry()));
                            })).exceptionally(err -> {
                                plugin.getLogger().log(Level.WARNING, "[후원] 지급·회수 실패", err);
                                Bukkit.getScheduler().runTask(plugin, () -> s.sendMessage(Lang.msg("donation.error")));
                                return null;
                            });
                });
            }
            case "조회", "내역", "info", "history" -> {
                if (a.length < 2) {
                    s.sendMessage(Lang.msg("donation.admin-usage"));
                    return;
                }
                Names.find(a[1], found -> {
                    if (found.isEmpty()) s.sendMessage(Lang.msg("donation.admin-no-player", "name", a[1]));
                    else history(s, found.get(), Names.real(found.get()));
                });
            }
            case "증서", "note" -> {
                if (a.length < 2) s.sendMessage(Lang.msg("donation.admin-usage"));
                else noteInfo(s, a[1]);
            }
            case "환불", "refund" -> {
                long number;
                try {
                    number = a.length > 1 ? Long.parseLong(a[1].replace("#", "")) : 0;
                } catch (NumberFormatException e) {
                    number = 0;
                }
                String note = a.length > 2 ? String.join(" ", java.util.Arrays.copyOfRange(a, 2, a.length)) : null;
                refund(s, actor, number, note);
            }
            default -> s.sendMessage(Lang.msg("donation.admin-usage"));
        }
    }

    /**
     * Undoes one purchase in the books: its price back. What was handed over is not taken away by this (an item is
     * in the world, a command was run): the administrator sees to that, and is told so.
     */
    private void refund(CommandSender s, String actor, long number, String note) {
        store.refund(number, note, actor, System.currentTimeMillis()).thenAccept(done -> Bukkit.getScheduler().runTask(plugin, () -> {
            Entry e = done.entry();
            if (e == null) {
                s.sendMessage(Lang.msg("donation.admin-no-entry", "number", number));
                return;
            }
            String name = Names.real(e.player());
            if (done.result().outcome() != Outcome.DONE) {
                s.sendMessage(Lang.msg("donation.admin-refunded-before", "number", e.id()));
                return;
            }
            plugin.getLogger().info("[후원] " + actor + " 환불 #" + e.id() + " (" + name + ", " + e.product() + ", " + shop.amount(-e.amount()) + ")");
            Product product = e.product() == null ? null : shop.products().get(e.product());
            if (product != null && !done.wasPending() && plugin.unlocks() != null) {
                // what was unlocked goes back with the price (an item or a command's doing stays: the admin sees to that)
                for (String u : product.unlocks()) {
                    String[] thing = dev.stsv.core.unlock.UnlockModule.split(u);
                    if (thing != null) plugin.unlocks().revoke(e.player(), thing[0], thing[1]);
                }
            }
            s.sendMessage(Lang.msg(done.wasPending() ? "donation.admin-refunded-pending" : "donation.admin-refunded", "number", e.id(), "player", name,
                    "amount", shop.amount(-e.amount()), "balance", shop.amount(done.result().balance())));
        })).exceptionally(err -> {
            plugin.getLogger().log(Level.WARNING, "[후원] 환불 실패", err);
            Bukkit.getScheduler().runTask(plugin, () -> s.sendMessage(Lang.msg("donation.error")));
            return null;
        });
    }
}
