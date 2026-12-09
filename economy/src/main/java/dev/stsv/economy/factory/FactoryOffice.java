package dev.stsv.economy.factory;

import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.util.Lang;
import dev.stsv.economy.util.Items;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * 사무실 (README "회사 · 공장"): the 사장 책상's screen (menus/factory.yml factory_office, the steel-panel theme): the
 * company at a glance on top (금고 · 회사 · 라인), the pallet to order in the middle (모듬 소 · 중 · 대 | 기본 · 특산), the
 * office's jobs below (계약 · 증축 · 설비 · 트럭 · 직원 · 수입 · 부품), and the 1공장 / 2공장 switch and the 출하 랙 at the
 * bottom. Every button does what its /회사 word does; the chat summary is still /회사 정보.
 */
final class FactoryOffice {

    /** The slots (factory_office's layout). */
    static final int VAULT = 2, COMPANY = 4, LINE = 6;
    static final int[] ORDERS = {19, 20, 21, 23, 24, 25};
    static final int BOARD = 37, UPGRADE = 38, EQUIP = 39, TRUCK = 40, STAFF = 41, IMPORT = 42, PARTS = 43;
    static final int SWITCH = 48, RACK = 50;

    final class View implements InventoryHolder {
        final Company company;
        final Map<Integer, BiConsumer<Player, Company>> act = new HashMap<>();
        Inventory inventory;

        View(Company company) {
            this.company = company;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private final FactoryModule m;

    FactoryOffice(FactoryModule m) {
        this.m = m;
    }

    void open(Player p, Company c) {
        View v = new View(c);
        v.inventory = Bukkit.createInventory(v, 54, m.screenTitle("factory_office", "name", c.name, "stage", String.valueOf(c.stage)));
        draw(v);
        p.openInventory(v.inventory);
        p.playSound(p.getLocation(), Sound.BLOCK_WOODEN_DOOR_OPEN, 0.5f, 1.2f);
        if (c.site != null && !FactoryModule.big(c)) p.sendMessage(Lang.msg("factory.old-lot", "name", c.name));
    }

    private static ItemStack icon(Material mat, Component name, List<Component> lore, boolean glow) {
        ItemStack it = new ItemStack(mat);
        it.editMeta(meta -> {
            meta.displayName(name);
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.values());
            if (glow) meta.setEnchantmentGlintOverride(true);
        });
        return it;
    }

    private static ItemStack icon(String id, Material fallback, Component name, List<Component> lore, boolean glow) {
        ItemStack it = Items.create(id, 1).orElse(new ItemStack(fallback));
        it.editMeta(meta -> {
            meta.displayName(name);
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.values());
            if (glow) meta.setEnchantmentGlintOverride(true);
        });
        return it;
    }

    /** A button: lit (it works now) or grey with why not. */
    private void button(View v, int slot, Material mat, String id, String nameKey, String loreKey, String offKey,
                        BiConsumer<Player, Company> what, Object... pairs) {
        boolean on = offKey == null;
        Component name = Lang.item(nameKey, pairs);
        List<Component> lore = new ArrayList<>(Lang.items(loreKey, pairs));
        if (!on) lore.add(Lang.item(offKey, pairs));
        ItemStack it = on ? (id == null ? icon(mat, name, lore, false) : icon(id, mat, name, lore, false))
                : icon(Material.GRAY_DYE, name, lore, false);
        v.inventory.setItem(slot, it);
        if (on) v.act.put(slot, what);
    }

    void draw(View v) {
        v.inventory.clear();
        v.act.clear();
        Company c = v.company;
        FactorySpec spec = m.spec();
        FactorySpec.Kind k = spec.kinds().get(c.job);
        FactoryWork w = c.work;
        FactorySpec.Stage st = spec.stage(c.stage);
        // the top: 금고 · 회사 · 라인
        String state = Lang.raw(c.paused ? "factory.state-paused" : c.site == null ? "factory.state-moving" : "factory.state-running");
        v.inventory.setItem(VAULT, icon(Material.GOLD_INGOT, Lang.item("factory.oi-vault", "vault", EconomyModule.format(c.vault)),
                Lang.items("factory.oi-vault-lore", "upkeep", EconomyModule.format(m.upkeepOf(c)), "state", state), false));
        v.inventory.setItem(COMPANY, icon(FactoryModule.BLUEPRINT, Material.PAPER, Lang.item("factory.oi-company", "name", c.name, "color", c.color),
                Lang.items("factory.oi-company-lore", "factory", k == null ? c.job : k.name(), "stage", c.stage, "what", st.name(),
                        "value", EconomyModule.format(FactoryWork.value(w.stock, m.base())), "kinds", w.stock.size()), true));
        List<Component> line = new ArrayList<>();
        if (w.busy()) {
            line.addAll(Lang.items("factory.oi-line-busy", "product", spec.productName(c.job, w.loaded), "done", w.processed, "all", w.batches,
                    "shelf", w.shelf, "boxes", w.boxes, "full", w.boxesFull(spec.work().boxesPerBatch())));
        } else {
            line.add(Lang.item("factory.oi-line-idle"));
        }
        line.add(Lang.item("factory.oi-line-rack", "count", w.rack.values().stream().mapToInt(Integer::intValue).sum()));
        if (st.awayHours() > 0) line.add(Lang.item(m.staffed(c) ? "factory.oi-line-staff" : "factory.oi-line-no-staff"));
        if (m.staffed(c)) {
            // each place and its 직원: what they add there (empty: the plain speed)
            for (int n = 1; n <= FactoryLayout.lines(c.stage); n++) {
                for (String role : new String[]{"input", "process", "pack", "load"}) {
                    dev.stsv.economy.staff.Worker wk = m.worker(c, n, role);
                    String where = FactoryStaff.roleName(role);
                    if (wk == null) {
                        line.add(Lang.item("factory.oi-post-empty", "line", n, "role", where));
                        continue;
                    }
                    double[] b = m.postBonus(c, n, role);
                    String fx = Lang.raw("factory.oi-fx-speed", "v", Math.round(b[0] * 100));
                    if (role.equals("process")) fx += Lang.raw("factory.oi-fx-green", "v", Math.round(b[1] * 100));
                    if (role.equals("load")) fx += Lang.raw("factory.oi-fx-luxury", "v", String.format(java.util.Locale.ROOT, "%.2f", b[2] * 100));
                    line.add(Lang.item("factory.oi-post", "line", n, "role", where, "name", wk.name(), "fx", fx));
                }
            }
        }
        for (int n = 2; n <= FactoryLayout.lines(c.stage); n++) {
            FactoryWork lw = c.line(n);
            line.add(lw.busy()
                    ? Lang.item("factory.oi-line2-busy", "line", n, "product", spec.productName(c.job, lw.loaded), "done", lw.processed, "all", lw.batches)
                    : Lang.item("factory.oi-line2-idle", "line", n));
        }
        if (c.piled() > 0) line.add(Lang.item("factory.oi-line-pile", "count", c.piled()));
        if (c.held() > 0) line.add(Lang.item("factory.oi-line-hold", "count", c.held()));
        if (FactoryLayout.lines(c.stage) < 3) line.add(Lang.item("factory.oi-line-more", "stage", FactoryLayout.lineStage(FactoryLayout.lines(c.stage) + 1),
                "line", FactoryLayout.lines(c.stage) + 1));
        String loadedModel = w.loaded == null ? null : FactorySpec.palletId(c.job, w.loaded, 1);
        v.inventory.setItem(LINE, loadedModel == null ? icon(Material.HOPPER, Lang.item("factory.oi-line"), line, false)
                : icon(loadedModel, Material.HOPPER, Lang.item("factory.oi-line"), line, false));
        // the middle: what to order
        FactorySpec.Size[] sizes = FactorySpec.Size.values();
        for (int i = 0; i < Math.min(sizes.length, ORDERS.length); i++) {
            FactorySpec.Size s = sizes[i];
            long raw = spec.raw(c.job, s, m.base());
            if (raw <= 0) continue;
            String product = spec.productName(c.job, s);
            boolean locked = c.stage < FactorySpec.stageFor(s);
            boolean now = s == w.order;
            List<Component> lore = new ArrayList<>(Lang.items("factory.oi-order-lore", "raw", EconomyModule.format(raw), "batches", spec.work().batches(raw)));
            if (k != null && k.product(s) != null) {
                StringBuilder sb = new StringBuilder();
                for (Map.Entry<String, Integer> e : k.product(s).inputs().entrySet()) {
                    if (!sb.isEmpty()) sb.append(" · ");
                    sb.append(Items.mmName(e.getKey())).append(" ×").append(e.getValue());
                }
                lore.add(Lang.item("factory.oi-order-inputs", "inputs", sb.toString()));
            }
            lore.add(Lang.item(locked ? "factory.oi-order-locked" : now ? "factory.oi-order-now" : "factory.oi-order-click", "stage", FactorySpec.stageFor(s)));
            ItemStack it = locked ? icon(Material.GRAY_DYE, Lang.item("factory.oi-order-name-off", "product", product), lore, false)
                    : icon(FactorySpec.palletId(c.job, s, 1), Material.PAPER, Lang.item("factory.oi-order-name", "product", product), lore, now);
            v.inventory.setItem(ORDERS[i], it);
            if (!locked) v.act.put(ORDERS[i], (q, co) -> m.order(q, co, s));
        }
        // the office's jobs
        int max = spec.maxStage();
        button(v, BOARD, Material.WRITABLE_BOOK, null, "factory.oi-board", "factory.oi-board-lore", null, (q, co) -> m.desk.open(q, co));
        if (!FactoryModule.big(c)) {
            // built on the old 3 x 2 lot: the land first (the new factory is built on 4 x 3)
            button(v, UPGRADE, Material.OAK_FENCE, null, "factory.oi-grow", "factory.oi-grow-lore", null, (q, co) -> {
                q.closeInventory();
                m.grow(q, co, false);
            });
        } else {
            button(v, UPGRADE, Material.BRICKS, null, "factory.oi-upgrade", "factory.oi-upgrade-lore", c.stage >= max ? "factory.oi-off-max" : null,
                    (q, co) -> {
                        q.closeInventory();
                        m.upgrade(q, co, false);
                    }, "next", Math.min(max, c.stage + 1));
        }
        button(v, EQUIP, Material.ANVIL, null, "factory.oi-equip", "factory.oi-equip-lore", st.auto() ? null : "factory.oi-off-stage2",
                (q, co) -> {
                    q.closeInventory();
                    m.equipment(q, co, null);
                });
        button(v, TRUCK, Material.MINECART, FactoryModule.CARGO_TRUCK, "factory.oi-truck", "factory.oi-truck-lore", null, (q, co) -> {
            q.closeInventory();
            m.truck(q, co, false);
        });
        boolean staffOk = c.stage >= dev.stsv.economy.staff.StaffModule.FACTORY_STAGE && m.eco().staff() != null;
        button(v, STAFF, Material.PLAYER_HEAD, null, "factory.oi-staff", "factory.oi-staff-lore", staffOk ? null : "factory.oi-off-stage3",
                (q, co) -> m.eco().staff().open(q));
        button(v, IMPORT, Material.CHEST, FactoryModule.IMPORT, "factory.oi-import", "factory.oi-import-lore", st.auto() && c.stage >= 3 ? null : "factory.oi-off-stage3",
                (q, co) -> {
                    q.closeInventory();
                    m.buyImport(q, co, null);
                });
        button(v, PARTS, Material.IRON_INGOT, "economy:vehicle_parts", "factory.oi-parts", "factory.oi-parts-lore", null, (q, co) -> {
            q.closeInventory();
            m.parts(q, co, new String[]{"부품"});
        });
        // the bottom: the other factory, the rack
        Company other = c.second() ? m.firstOf(c.boss) : m.second(c.boss);
        if (other != null) {
            button(v, SWITCH, Material.COMPASS, null, other.second() ? "factory.oi-to-second" : "factory.oi-to-first", "factory.oi-switch-lore", null,
                    (q, co) -> {
                        m.onSecondOf(q, other.second());
                        open(q, other);
                    }, "name", other.name);
        } else {
            button(v, SWITCH, Material.COMPASS, null, "factory.oi-second-new", "factory.oi-second-new-lore",
                    !c.second() && c.stage >= max ? null : "factory.oi-off-max-first", (q, co) -> {
                        q.closeInventory();
                        q.sendMessage(Lang.msg("factory.second-usage"));
                    });
        }
        button(v, RACK, Material.BARREL, null, "factory.oi-rack", "factory.oi-rack-lore", c.site == null ? "factory.oi-off-moving" : null,
                (q, co) -> m.openRackOf(q, co));
    }

    void click(Player p, View v, int slot) {
        BiConsumer<Player, Company> a = v.act.get(slot);
        if (a == null) return;
        if (!m.mayRun(p, v.company)) {
            p.closeInventory();
            return;
        }
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
        a.accept(p, v.company);
        if (p.getOpenInventory().getTopInventory() == v.inventory) draw(v);
    }
}
