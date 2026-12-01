package dev.stsv.economy.contract;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.core.vehicle.Hauled;
import dev.stsv.core.vehicle.SemiSpec;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.dock.Dock;
import dev.stsv.economy.shop.ShopCatalog;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 5세대 대형 트럭 (README "5세대 대형 트럭"; docs/plans/5세대_최종안.md 4.1): buying a head in the shop (any job promoted to
 * Lv40, at most 3 a player) asks which of the 8 trailers it comes with; the 정비 칸 (a terminal's inspection bay: an empty
 * truck of theirs standing in it, the counter right-clicked) puts a trailer kit on in 30 seconds (the trailer taken off
 * becomes its kit) or turns the trailer into the other shape of its kind for 20% of that kind's kit. The trailer belongs
 * to the vehicle (core VehicleModule#setTrailer).
 */
public final class TruckModule extends EcoModule {

    /** the trailer groups' words: truck.group-general · -cold · -vault · -hazard */
    static final String GROUP = "truck.group-";
    /** a trailer group's bare name in a contract's texts ("냉장") */
    static final String TRAILER = "truck.trailer-";

    private ContractSpec.Trucks spec;
    /** installs going on, by player: the vehicle, the kind going on, whether a kit was taken (else the reshape's price) */
    private final Map<UUID, Install> installs = new HashMap<>();

    private record Install(long vehicle, String kind, String kit, long paid, long until, Dock terminal) {}

    public TruckModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "economy-trucks";
    }

    @Override
    protected void start() {
        load();
        if (eco.docks() != null) eco.docks().service(this::service);
        every(20L, this::tickInstalls);
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "트럭", "지급 <플레이어> <브랜드> <트레일러>",
                "5세대 대형 트럭 한 대를 그 트레일러를 단 채로 줌 (브랜드: hangang · baekdu · eunha · taeyang · baram)", this::admin,
                (s, a) -> a.length == 1 ? List.of("지급") : a.length == 2 ? Players.complete(s, a[1])
                        : a.length == 3 ? List.of("hangang", "baekdu", "eunha", "taeyang", "baram")
                        : a.length == 4 ? kinds("stsv:truck5_" + a[2]) : List.of());
    }

    @Override
    public void reload() {
        load();
    }

    @Override
    protected void stop() {
        if (eco.docks() != null) eco.docks().service(null);
        for (UUID u : List.copyOf(installs.keySet())) cancel(u, null);
    }

    private void load() {
        List<String> problems = new ArrayList<>();
        spec = ContractSpec.parse(eco.data("contracts.yml"), problems).trucks();
    }

    private List<String> kinds(String item) {
        List<String> out = new ArrayList<>();
        if (core.vehicles() != null) for (SemiSpec.Kind k : core.vehicles().trailerKinds(item)) out.add(k.id());
        return out;
    }

    /** Is this shop good a semi truck's head (bought through {@link #buy})? */
    public boolean sells(String id) {
        return core.vehicles() != null && core.vehicles().isSemi(id);
    }

    /** What a trailer kind's kit costs in the shop (0: not sold). */
    long kitPrice(String kind) {
        String id = "stsv:cargo_kit_" + kind;
        for (ShopCatalog.BuyCategory c : eco.shop().catalog().buyCategories())
            for (ShopCatalog.Good g : c.goods()) if (id.equals(g.id())) return g.price();
        return 0;
    }

    // ------------------------------------------------------------------------------------------
    // Buying a head: the trailer it comes with
    // ------------------------------------------------------------------------------------------

    /** The trailer choice (the shop's buy click on a head). */
    final class Choice implements InventoryHolder {
        final String item;
        final long price;
        final List<SemiSpec.Kind> kinds;
        Inventory inventory;

        Choice(String item, long price, List<SemiSpec.Kind> kinds) {
            this.item = item;
            this.price = price;
            this.kinds = kinds;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    /** Why this player may not buy a head now (a message key), or null: the promotion. The count is checked when it is chosen. */
    String refusal(Player p) {
        if (eco.jobs() != null && !eco.jobs().promotedTo(p.getUniqueId(), spec.level())) return "truck.why-level";
        return null;
    }

    /** The shop's buy click on a head: checked, then the 8 trailers to choose from. */
    public void buy(Player p, String item, long price) {
        String why = refusal(p);
        if (why != null) {
            HudModule.flash(p, Lang.mm(why, "level", spec.level()));
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
            return;
        }
        List<SemiSpec.Kind> kinds = core.vehicles().trailerKinds(item);
        Choice c = new Choice(item, price, kinds);
        Inventory inv = Bukkit.createInventory(c, 27, Lang.mm("truck.choose-title"));
        c.inventory = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
        for (int i = 0; i < kinds.size() && i < 9; i++) {
            SemiSpec.Kind k = kinds.get(i);
            ItemStack icon = Items.create("stsv:cargo_kit_" + k.id(), 1).orElse(new ItemStack(Material.CHEST_MINECART));
            icon.editMeta(m -> {
                m.itemName(dev.stsv.core.util.Text.item(Lang.raw("truck.choose-kind", "name", k.name())));
                m.lore(List.of(Lang.item(GROUP + k.group()), Lang.item("truck.choose-lore", "price", EconomyModule.format(price))));
            });
            inv.setItem(9 + i, icon);
        }
        inv.setItem(22, pane(Material.BARRIER, Lang.raw("dock.cancel")));
        p.openInventory(inv);
    }

    /** A trailer chosen: the count checked (async), then paid and given. */
    private void chosen(Player p, Choice c, SemiSpec.Kind k) {
        UUID u = p.getUniqueId();
        core.vehicles().semisOf(u).thenAccept(ids -> sync(() -> {
            if (!p.isOnline()) return;
            int have = ids.size() + unplaced(p);
            if (have >= spec.max()) {
                p.sendMessage(Lang.msg("truck.why-max", "max", spec.max()));
                return;
            }
            ItemStack it = Items.create(c.item, 1).orElse(null);
            if (it == null) return;
            if (Items.room(p.getInventory(), it) < 1) {
                HudModule.flash(p, Lang.mm("shop.no-room"));
                return;
            }
            if (!core.economy().withdraw(u, c.price, "truck_buy")) {
                HudModule.flash(p, Lang.mm("shop.not-enough", "price", EconomyModule.format(c.price)));
                return;
            }
            core.vehicles().bind(it, u, p.getName());
            core.vehicles().bindTrailer(it, k.id());
            give(p, it);
            p.sendMessage(Lang.msg("truck.bought", "item", Items.mmName(it), "trailer", k.name(), "amount", EconomyModule.format(c.price)));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.2f);
            eco.getLogger().info("[트럭] " + p.getName() + " 님이 " + c.item + " (" + k.id() + ") 을 " + c.price + " G 에 삼");
            if (eco.drivers() != null) eco.drivers().semisChanged(u);
        }));
    }

    /** Semi truck items not placed yet (no number) in a player's inventory and ender chest. */
    private int unplaced(Player p) {
        int n = 0;
        List<ItemStack> all = new ArrayList<>(java.util.Arrays.asList(p.getInventory().getContents()));
        all.addAll(java.util.Arrays.asList(p.getEnderChest().getContents()));
        for (ItemStack it : all) {
            if (it == null || it.isEmpty() || !sells(Items.key(it))) continue;
            if (dev.stsv.core.vehicle.VehicleModule.trailerOnItem(it) != null) n += it.getAmount();
        }
        return n;
    }

    // ------------------------------------------------------------------------------------------
    // 정비 칸 (the terminal's bay): kits
    // ------------------------------------------------------------------------------------------

    final class Service implements InventoryHolder {
        final long vehicle;
        final String item;
        final Dock terminal;
        final List<String> kinds = new ArrayList<>();
        Inventory inventory;

        Service(long vehicle, String item, Dock terminal) {
            this.vehicle = vehicle;
            this.item = item;
            this.terminal = terminal;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    static final int S_INFO = 4, S_KINDS = 18, S_RESHAPE = 40, S_FREIGHT = 36, S_CLOSE = 44;

    /** The terminal counter with an empty semi truck of theirs in the bay: the 정비 칸. */
    private boolean service(Player p, Hauled h) {
        if (core.vehicles() == null || !core.vehicles().isSemi(h.item())) return false;
        String now = core.vehicles().trailerOf(h.id());
        if (now == null) return false;
        Dock t = eco.docks().terminalOf(h);
        Service s = new Service(h.id(), h.item(), t);
        Inventory inv = Bukkit.createInventory(s, 45, Lang.mm("truck.service-title"));
        s.inventory = inv;
        for (int i = 0; i < 45; i++) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
        List<SemiSpec.Kind> kinds = core.vehicles().trailerKinds(h.item());
        SemiSpec.Kind cur = kinds.stream().filter(k -> k.id().equals(now)).findFirst().orElse(null);
        ItemStack info = Items.create("stsv:cargo_kit_" + now, 1).orElse(new ItemStack(Material.MINECART));
        info.editMeta(m -> {
            m.itemName(dev.stsv.core.util.Text.item(Lang.raw("truck.service-now", "vehicle", h.name(), "name", cur == null ? now : cur.name())));
            m.lore(Lang.items("truck.service-lore", "seconds", spec.installSeconds()));
        });
        inv.setItem(S_INFO, info);
        for (int i = 0; i < kinds.size() && i < 9; i++) {
            SemiSpec.Kind k = kinds.get(i);
            s.kinds.add(k.id());
            int have = Items.count(p.getInventory(), it -> ("stsv:cargo_kit_" + k.id()).equals(Items.key(it)));
            ItemStack icon = Items.create("stsv:cargo_kit_" + k.id(), 1).orElse(new ItemStack(Material.CHEST_MINECART));
            boolean on = k.id().equals(now);
            icon.editMeta(m -> {
                m.itemName(dev.stsv.core.util.Text.item(Lang.raw(on ? "truck.service-on" : "truck.service-kit", "name", k.name())));
                m.lore(List.of(Lang.item(GROUP + k.group()), Lang.item(on ? "truck.service-on-lore" : have > 0 ? "truck.service-have"
                        : "truck.service-none", "count", have)));
                if (on) m.setEnchantmentGlintOverride(true);
            });
            inv.setItem(S_KINDS + i, icon);
        }
        // the other shape of the kind it has: 20% of that kit, no kit needed
        String other = cur == null ? null : kinds.stream().filter(k -> k.group().equals(cur.group()) && !k.id().equals(now)).map(SemiSpec.Kind::id)
                .findFirst().orElse(null);
        if (other != null && reshapePrice(other) > 0) {
            SemiSpec.Kind o = kinds.stream().filter(k -> k.id().equals(other)).findFirst().orElseThrow();
            long price = reshapePrice(other);
            ItemStack b = pane(Material.ANVIL, Lang.raw("truck.reshape", "name", o.name()));
            b.editMeta(m -> m.lore(List.of(Lang.item("truck.reshape-lore", "price", EconomyModule.format(price)))));
            inv.setItem(S_RESHAPE, b);
        }
        if (eco.consign() != null) {
            ItemStack f = pane(Material.BARREL, Lang.raw("terminal.freight"));
            f.editMeta(m -> m.lore(Lang.items("terminal.freight-lore")));
            inv.setItem(S_FREIGHT, f);
        }
        inv.setItem(S_CLOSE, pane(Material.BARRIER, Lang.raw("dock.cancel")));
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 0.6f, 1.0f);
        return true;
    }

    /** Another shape of the kind it has: a share of that kind's kit. */
    long reshapePrice(String kind) {
        return Math.round(kitPrice(kind) * spec.reshape());
    }

    /** Why a semi truck may not take a trailer now (a message key), or null: in a terminal's bay, standing, empty, nobody on it. */
    private String serviceRefusal(Player p, long vehicle, Dock terminal) {
        Hauled h = core.vehicles().hauled(vehicle);
        if (h == null || !core.vehicles().mayUse(p, vehicle)) return "truck.why-gone";
        if (terminal == null || eco.docks().terminalOf(h) != terminal) return "truck.why-bay";
        if (h.moving()) return "truck.why-moving";
        for (ItemStack it : h.contents()) if (it != null && !it.isEmpty()) return "truck.why-cargo";
        if (eco.docks().sealedTrip(vehicle) != null) return "truck.why-cargo";
        return null;
    }

    private void start(Player p, Service s, String kind, boolean reshape) {
        UUID u = p.getUniqueId();
        if (installs.containsKey(u)) {
            HudModule.flash(p, Lang.mm("truck.busy"));
            return;
        }
        String why = serviceRefusal(p, s.vehicle, s.terminal);
        if (why == null && kind.equals(core.vehicles().trailerOf(s.vehicle))) why = "truck.why-same";
        if (why != null) {
            p.sendMessage(Lang.msg("truck.cannot", "why", Lang.raw(why)));
            return;
        }
        String kit = "stsv:cargo_kit_" + kind;
        long paid = 0;
        if (reshape) {
            paid = reshapePrice(kind);
            if (paid <= 0 || !core.economy().withdraw(u, paid, "truck_reshape")) {
                p.sendMessage(Lang.msg("driver.no-money"));
                return;
            }
            kit = null;
        } else {
            String k = kit;
            if (Items.remove(p.getInventory(), it -> k.equals(Items.key(it)), 1) < 1) {
                p.sendMessage(Lang.msg("truck.why-no-kit"));
                return;
            }
        }
        installs.put(u, new Install(s.vehicle, kind, kit, paid, now() + spec.installSeconds() * 1000L, s.terminal));
        p.closeInventory();
        p.sendMessage(Lang.msg("truck.install-start", "seconds", spec.installSeconds()));
        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.6f, 0.9f);
    }

    /** Every second: the installs go on (a progress bar), stop when the truck left the bay, finish at their time. */
    private void tickInstalls() {
        for (Map.Entry<UUID, Install> e : List.copyOf(installs.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            Install in = e.getValue();
            if (p == null) {
                cancel(e.getKey(), null);
                continue;
            }
            String why = serviceRefusal(p, in.vehicle(), in.terminal());
            if (why != null) {
                cancel(e.getKey(), why);
                continue;
            }
            long left = in.until() - now();
            if (left > 0) {
                int total = spec.installSeconds(), done = (int) Math.clamp(total - left / 1000, 0, total);
                int bars = (int) Math.round(10.0 * done / Math.max(1, total));
                p.sendActionBar(Lang.mm("truck.install-bar", "bar", "■".repeat(bars) + "□".repeat(10 - bars), "left", (left + 999) / 1000));
                if (done % 5 == 0) p.playSound(p.getLocation(), Sound.BLOCK_CHAIN_PLACE, 0.5f, 0.8f);
                continue;
            }
            String old = core.vehicles().trailerOf(in.vehicle());
            String no = core.vehicles().setTrailer(in.vehicle(), in.kind());
            installs.remove(e.getKey());
            if (no != null) {
                refund(p, in);
                p.sendMessage(Lang.msg("truck.install-failed"));
                continue;
            }
            // the trailer taken off becomes its kit (a reshape: it was the same kind, nothing comes back)
            if (in.kit() != null && old != null) Items.create("stsv:cargo_kit_" + old, 1).ifPresent(it -> give(p, it));
            String name = core.vehicles().trailerKinds(core.vehicles().hauled(in.vehicle()) == null ? "" : core.vehicles().hauled(in.vehicle()).item())
                    .stream().filter(k -> k.id().equals(in.kind())).map(SemiSpec.Kind::name).findFirst().orElse(in.kind());
            p.sendMessage(Lang.msg(in.kit() != null ? "truck.installed" : "truck.reshaped", "name", name));
            p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.8f, 1.0f);
            eco.getLogger().info("[트럭] " + p.getName() + ": #" + in.vehicle() + " 트레일러 " + old + " → " + in.kind() + (in.kit() == null ? " (모양 바꿈, " + in.paid() + " G)" : ""));
        }
    }

    private void cancel(UUID u, String why) {
        Install in = installs.remove(u);
        if (in == null) return;
        Player p = Bukkit.getPlayer(u);
        if (p != null) {
            refund(p, in);
            if (why != null) p.sendMessage(Lang.msg("truck.install-stopped", "why", Lang.raw(why)));
        } else {
            // offline: the kit or the money back by mail / account
            if (in.kit() != null) Items.create(in.kit(), 1).ifPresent(it -> eco.mail().deliver(u, it, "truck"));
            if (in.paid() > 0) core.economy().deposit(u, in.paid(), "truck_reshape_refund");
        }
    }

    private void refund(Player p, Install in) {
        if (in.kit() != null) Items.create(in.kit(), 1).ifPresent(it -> give(p, it));
        if (in.paid() > 0) core.economy().deposit(p.getUniqueId(), in.paid(), "truck_reshape_refund");
    }

    // ------------------------------------------------------------------------------------------
    // Menus
    // ------------------------------------------------------------------------------------------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Object holder = e.getView().getTopInventory().getHolder(false);
        if (!(holder instanceof Choice) && !(holder instanceof Service)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        int slot = e.getSlot();
        if (holder instanceof Choice c) {
            if (slot == 22) p.closeInventory();
            int i = slot - 9;
            if (i >= 0 && i < c.kinds.size() && i < 9) {
                p.closeInventory();
                SemiSpec.Kind k = c.kinds.get(i);
                Bukkit.getScheduler().runTask(eco, () -> chosen(p, c, k));
            }
            return;
        }
        Service s = (Service) holder;
        if (slot == S_CLOSE) p.closeInventory();
        else if (slot == S_FREIGHT && eco.consign() != null) {
            p.closeInventory();
            Bukkit.getScheduler().runTask(eco, () -> eco.consign().openBoard(p));
        } else if (slot == S_RESHAPE) {
            String now = core.vehicles().trailerOf(s.vehicle);
            List<SemiSpec.Kind> kinds = core.vehicles().trailerKinds(s.item);
            SemiSpec.Kind cur = kinds.stream().filter(k -> k.id().equals(now)).findFirst().orElse(null);
            if (cur == null) return;
            kinds.stream().filter(k -> k.group().equals(cur.group()) && !k.id().equals(now)).findFirst().ifPresent(o -> start(p, s, o.id(), true));
        } else {
            int i = slot - S_KINDS;
            if (i >= 0 && i < s.kinds.size()) start(p, s, s.kinds.get(i), false);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        Object holder = e.getView().getTopInventory().getHolder(false);
        if (holder instanceof Choice || holder instanceof Service) e.setCancelled(true);
    }

    /** Into the inventory; what does not fit drops at their feet. */
    static void give(Player p, ItemStack it) {
        for (ItemStack left : Items.give(p, it)) p.getWorld().dropItem(p.getLocation(), left);
    }

    private static ItemStack pane(Material m, String name) {
        ItemStack s = new ItemStack(m);
        s.editMeta(meta -> {
            meta.itemName(dev.stsv.core.util.Text.item(name));
            meta.setMaxStackSize(1);
        });
        return s;
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 트럭 지급 <플레이어> <브랜드> <트레일러>
    // ------------------------------------------------------------------------------------------

    private void admin(CommandSender s, String[] a) {
        if (a.length < 4 || !a[0].equals("지급")) {
            s.sendMessage(Lang.msg("truck.admin-usage"));
            return;
        }
        String item = "stsv:truck5_" + a[2];
        if (!sells(item)) {
            s.sendMessage(Lang.msg("truck.admin-brand", "brand", a[2]));
            return;
        }
        if (!kinds(item).contains(a[3])) {
            s.sendMessage(Lang.msg("truck.admin-kind", "kind", a[3], "kinds", String.join(", ", kinds(item))));
            return;
        }
        Players.find(a[1], found -> sync(() -> {
            if (found.isEmpty()) {
                s.sendMessage(Lang.msg("truck.admin-nobody", "player", a[1]));
                return;
            }
            UUID u = found.get();
            ItemStack it = Items.create(item, 1).orElse(null);
            if (it == null) return;
            core.vehicles().bind(it, u, Players.accountName(u));
            core.vehicles().bindTrailer(it, a[3]);
            Player p = Bukkit.getPlayer(u);
            if (p != null) give(p, it);
            else eco.mail().deliver(u, it, "truck");
            s.sendMessage(Lang.msg("truck.admin-given", "player", Players.accountName(u), "item", Items.mmName(it), "kind", a[3]));
            eco.getLogger().info("[트럭] " + s.getName() + " 이(가) " + Players.accountName(u) + " 님에게 " + item + " (" + a[3] + ") 지급");
        }));
    }
}
