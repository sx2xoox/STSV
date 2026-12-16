package dev.stsv.economy.mythic;

import dev.stsv.core.gui.menu.MenuHandler;
import dev.stsv.core.gui.menu.MenuSpec;
import dev.stsv.core.gui.menu.MenuView;
import dev.stsv.core.util.Lang;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.util.Items;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 신화 상점 (/신화, mythic.yml shop): things bought with +25 신화의 주괴 only (the 일꾼 계약서 now). A buy is two clicks; the
 * stones are taken out of the bag (any +25 stone, its 기운 does not matter) and the thing goes in (or the mailbox).
 */
final class MythicShop {

    static final String MENU = "economy:mythic_shop";
    static final long ARMED = 5000;

    /** A thing of the shop: its item id and how many +25 stones it costs. */
    record Offer(String item, int stones) {
    }

    private final EcoPlugin eco;
    private final MythicModule mythic;
    private Map<String, Offer> offers = Map.of();

    MythicShop(EcoPlugin eco, MythicModule mythic) {
        this.eco = eco;
        this.mythic = mythic;
    }

    /** mythic.yml shop: [{ item, stones }]. */
    static Map<String, Offer> parse(ConfigurationSection c, List<String> problems) {
        Map<String, Offer> out = new LinkedHashMap<>();
        if (c == null) return out;
        for (Map<?, ?> row : c.getMapList("shop")) {
            Object item = row.get("item");
            Object stones = row.get("stones");
            if (!(item instanceof String id) || !(stones instanceof Number n) || n.intValue() < 1) {
                problems.add("shop: { item, stones (1 이상) } 이어야 함: " + row);
                continue;
            }
            out.put(id.contains(":") ? id : "economy:" + id, new Offer(id.contains(":") ? id : "economy:" + id, n.intValue()));
        }
        return out;
    }

    void load(ConfigurationSection c, List<String> problems) {
        offers = parse(c, problems);
    }

    /** +25 stones in the player's bag. */
    int stones(Player p) {
        int top = mythic.spec().max(), n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (MythicModule.isStone(it) && MythicModule.level(it) >= top) n += it.getAmount();
        }
        return n;
    }

    /** Takes that many +25 stones out of the bag (all or none). */
    private boolean pay(Player p, int count) {
        if (stones(p) < count) return false;
        int top = mythic.spec().max(), left = count;
        ItemStack[] bag = p.getInventory().getStorageContents();
        for (int i = 0; i < bag.length && left > 0; i++) {
            ItemStack it = bag[i];
            if (!MythicModule.isStone(it) || MythicModule.level(it) < top) continue;
            int use = Math.min(left, it.getAmount());
            it.setAmount(it.getAmount() - use);
            left -= use;
        }
        p.getInventory().setStorageContents(bag);
        return left == 0;
    }

    void open(Player p) {
        dev.stsv.core.STSVPlugin.get().menus().open(p, MENU, new Menu());
    }

    private final class Menu implements MenuHandler {
        private String armed;
        private long armedAt;

        @Override
        public Map<String, String> placeholders(MenuView v) {
            return Map.of("stones", String.valueOf(stones(v.player())));
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            String a = b.action();
            if (a.equals("mythic:shop-info")) {
                base.editMeta(x -> x.lore(Lang.items("mythic.shop-info", "have", stones(v.player()), "top", mythic.spec().max())));
                return base;
            }
            if (!a.startsWith("mythic:buy:")) return base;
            Offer o = offer(a);
            if (o == null) return null;
            List<Component> lore = new ArrayList<>();
            Items.create(o.item(), 1).ifPresent(it -> {
                if (it.hasItemMeta() && it.getItemMeta().lore() != null) lore.addAll(it.getItemMeta().lore());
            });
            lore.add(Component.empty());
            lore.add(Lang.item("mythic.shop-price", "n", o.stones(), "top", mythic.spec().max()));
            boolean on = armed != null && armed.equals(a) && System.currentTimeMillis() - armedAt < ARMED;
            lore.add(Lang.item(stones(v.player()) < o.stones() ? "mythic.shop-short" : on ? "mythic.shop-armed" : "mythic.shop-click", "top", mythic.spec().max()));
            base.editMeta(x -> x.lore(lore));
            return base;
        }

        private Offer offer(String action) {
            String id = action.substring("mythic:buy:".length());
            return offers.get(id.contains(":") ? id : "economy:" + id);
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            if (!action.startsWith("mythic:buy:")) return;
            Offer o = offer(action);
            if (o == null) return;
            if (stones(p) < o.stones()) {
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
                v.fail(Lang.mm("mythic.shop-short-toast", "n", o.stones(), "top", mythic.spec().max()));
                return;
            }
            long now = System.currentTimeMillis();
            if (armed == null || !armed.equals(action) || now - armedAt >= ARMED) {
                armed = action;
                armedAt = now;
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
                v.refresh();
                return;
            }
            armed = null;
            ItemStack it = Items.create(o.item(), 1).orElse(null);
            if (it == null || !pay(p, o.stones())) {
                v.refresh();
                return;
            }
            eco.mail().deliver(p.getUniqueId(), it, "mythic_shop");
            p.sendMessage(Lang.msg("mythic.shop-bought", "item", Items.mmName(it), "n", o.stones(), "top", mythic.spec().max()));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.2f);
            eco.getLogger().info("[신화 상점] " + p.getName() + " 님이 +" + mythic.spec().max() + " 주괴 " + o.stones() + "개로 " + o.item());
            Bukkit.getScheduler().runTask(eco, v::refresh);
        }
    }
}
