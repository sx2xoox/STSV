package dev.stsv.economy.assets;

import dev.stsv.core.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /관리자 자산 &lt;플레이어&gt;: a read-only chest screen. The first page has one icon per category (value, item count, when it was
 * checked); a category opens its items (copies; pages of 45) or, for places with several containers (machines, traps,
 * vehicles, containers in the world), the list of them, each opening its items. Every click and drag is cancelled: nothing
 * can be taken out or put in (the items are copies anyway).
 */
final class AssetGui implements Listener {

    static final int PAGE = 45;

    private final AssetModule m;

    AssetGui(AssetModule m) {
        this.m = m;
    }

    /** What a screen shows; back = the screen to go back to. */
    static final class View implements InventoryHolder {
        final Assets.Sheet sheet;
        final Assets.Category cat;     // null: the categories
        final Assets.Box box;          // the container shown, or null
        final int page;
        final List<Runnable> actions = new ArrayList<>();
        Inventory inv;

        View(Assets.Sheet sheet, Assets.Category cat, Assets.Box box, int page) {
            this.sheet = sheet;
            this.cat = cat;
            this.box = box;
            this.page = page;
            for (int i = 0; i < 54; i++) actions.add(null);
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }
    }

    void open(Player p, Assets.Sheet s) {
        show(p, new View(s, null, null, 0));
    }

    void closeAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof View) p.closeInventory();
        }
    }

    private void show(Player p, View v) {
        String title;
        if (v.cat == null) title = "<#f0e2b0>자산 <gray>· " + AssetModule.esc(v.sheet.name()) + " <#9fe0a0>" + gold(v.sheet.total());
        else if (v.box != null) title = "<#f0e2b0>" + AssetModule.esc(v.box.kind()) + " <gray>· " + v.box.x() + ", " + v.box.y() + ", " + v.box.z();
        else title = "<#f0e2b0>" + v.cat.ko + " <gray>· " + AssetModule.esc(v.sheet.name());
        Inventory inv = Bukkit.createInventory(v, 54, Text.item(title));
        v.inv = inv;
        if (v.cat == null) categories(v);
        else {
            Assets.Part part = v.sheet.parts().get(v.cat);
            if (v.box != null) items(v, v.box.lines() == null ? List.of() : v.box.lines());
            else if (part != null && !part.boxes().isEmpty()) boxes(v, part.boxes());
            else items(v, part == null ? List.of() : part.lines());
            set(v, 49, icon(Material.ARROW, "<yellow>◀ 뒤로", List.of()), () -> show(p, back(v)));
        }
        p.openInventory(inv);
    }

    private static View back(View v) {
        if (v.box != null) return new View(v.sheet, v.cat, null, 0);
        return new View(v.sheet, null, null, 0);
    }

    private void categories(View v) {
        Assets.Sheet s = v.sheet;
        int slot = 0;
        for (Assets.Category c : Assets.Category.values()) {
            Assets.Part part = s.parts().get(c);
            long value = part == null ? 0 : part.value();
            int items = part == null ? 0 : part.items();
            List<String> lore = new ArrayList<>();
            lore.add("<gray>가치 <white>" + gold(value));
            if (!c.money) {
                lore.add("<gray>물건 <white>" + String.format("%,d", items) + "개" + (part != null && part.unpriced() > 0 ? " <dark_gray>(상점 값 없음 " + part.unpriced() + "개)" : ""));
                if (part != null && !part.boxes().isEmpty()) lore.add("<gray>곳 <white>" + part.boxes().size() + "곳");
                if (c == Assets.Category.COMPANY && part != null) {
                    for (Assets.Line l : CompanyLines.summary(part.boxes())) lore.add("<dark_gray>· <gray>" + AssetModule.esc(l.name()) + " <white>" + gold(l.value()));
                }
            } else if (part != null) {
                for (Assets.Line l : part.lines()) lore.add("<dark_gray>· <gray>" + AssetModule.esc(l.name()) + " <white>" + gold(l.value()));
            }
            if (part != null) lore.add("<dark_gray>확인: " + m.date(part.checked()));
            if (part != null && part.note() != null) for (String w : wrap(part.note(), 34)) lore.add("<dark_gray>" + AssetModule.esc(w));
            boolean opens = !c.money && (items > 0 || part != null && !part.boxes().isEmpty());
            if (opens) lore.add("<yellow>눌러서 보기");
            Material icon = Material.matchMaterial(c.icon);
            ItemStack it = icon(icon == null ? Material.PAPER : icon, (value > 0 || items > 0 ? "<#f0e2b0>" : "<dark_gray>") + c.ko, lore);
            if (value == 0 && items == 0) it.setAmount(1);
            set(v, slot, it, opens ? () -> showLater(v, c) : null);
            slot++;
        }
        List<String> lore = new ArrayList<>();
        lore.add("<gray>물건 <white>" + String.format("%,d", s.items()) + "개");
        lore.add("<gray>모은 때 <white>" + m.date(s.at()) + (s.online() ? " <green>(접속 중)" : " <gray>(접속 안 함: 저장 파일)"));
        lore.add("<dark_gray>값 = 상점 매입 기준가 × 개수. 상점이 안 사는 것은 개수만.");
        lore.add("<dark_gray>팔레트는 수출항 값, 회사는 공장 안 물건 · 금고만.");
        lore.add("<dark_gray>장신구는 개수만 셈 (값 없음).");
        lore.add("<dark_gray>셜커 상자·꾸러미·가방 안도 한 겹까지 셈.");
        lore.add("<dark_gray>읽기 전용: 아무것도 꺼낼 수 없음.");
        set(v, 49, icon(Material.NETHER_STAR, "<#9fe0a0>총자산 " + gold(s.total()), lore), null);
    }

    private void showLater(View from, Assets.Category c) {
        Player p = viewer(from);
        if (p != null) show(p, new View(from.sheet, c, null, 0));
    }

    private static Player viewer(View v) {
        if (v.inv == null) return null;
        for (var h : v.inv.getViewers()) if (h instanceof Player p) return p;
        return null;
    }

    private void boxes(View v, List<Assets.Box> boxes) {
        List<Assets.Box> sorted = new ArrayList<>(boxes);
        sorted.sort(java.util.Comparator.comparingLong(Assets.Box::value).reversed());
        int pages = Math.max(1, (sorted.size() + PAGE - 1) / PAGE);
        int page = Math.clamp(v.page, 0, pages - 1);
        for (int i = 0; i < PAGE; i++) {
            int at = page * PAGE + i;
            if (at >= sorted.size()) break;
            Assets.Box b = sorted.get(at);
            List<String> lore = new ArrayList<>();
            lore.add("<gray>" + AssetModule.esc(b.world()) + " <white>" + b.x() + ", " + b.y() + ", " + b.z() + (b.wild() ? " <gold>(땅 밖)" : ""));
            lore.add("<gray>가치 <white>" + gold(b.value()) + " <gray>· 물건 <white>" + b.items() + "개" + (b.unpriced() > 0 ? " <dark_gray>(값 없음 " + b.unpriced() + ")" : ""));
            lore.add("<dark_gray>마지막으로 본 때: " + m.date(b.seen()));
            if (b.lines() != null) {
                for (Assets.Top t : Assets.top(b.lines(), 4)) lore.add("<dark_gray>· " + AssetModule.esc(t.name()) + " ×" + t.count());
                lore.add("<yellow>눌러서 안에 든 것 보기");
            }
            Material icon = Material.matchMaterial(v.cat.icon);
            set(v, i, icon(icon == null ? Material.CHEST : icon, "<#f0e2b0>" + AssetModule.esc(b.kind()), lore),
                    b.lines() == null ? null : () -> {
                        Player p = viewer(v);
                        if (p != null) show(p, new View(v.sheet, v.cat, b, 0));
                    });
        }
        nav(v, page, pages);
    }

    private void items(View v, List<Assets.Line> lines) {
        int pages = Math.max(1, (lines.size() + PAGE - 1) / PAGE);
        int page = Math.clamp(v.page, 0, pages - 1);
        for (int i = 0; i < PAGE; i++) {
            int at = page * PAGE + i;
            if (at >= lines.size()) break;
            set(v, i, display(lines.get(at)), null);
        }
        nav(v, page, pages);
    }

    private void nav(View v, int page, int pages) {
        if (page > 0) set(v, 45, icon(Material.ARROW, "<yellow>◀ 이전", List.of()), () -> {
            Player p = viewer(v);
            if (p != null) show(p, new View(v.sheet, v.cat, v.box, page - 1));
        });
        if (page < pages - 1) set(v, 53, icon(Material.ARROW, "<yellow>다음 ▶", List.of()), () -> {
            Player p = viewer(v);
            if (p != null) show(p, new View(v.sheet, v.cat, v.box, page + 1));
        });
        if (pages > 1) set(v, 47, icon(Material.PAPER, "<gray>" + (page + 1) + " / " + pages + " 쪽", List.of()), null);
    }

    /** A line as an item to look at: the real item (a copy) with its value below, else a paper with its name. */
    private ItemStack display(Assets.Line l) {
        ItemStack it = l.item() instanceof ItemStack s ? s.clone() : icon(Material.PAPER, "<white>" + AssetModule.esc(l.name()), List.of());
        if (!(l.item() instanceof ItemStack)) it.setAmount(Math.clamp(l.count(), 1, 99));
        List<Component> lore = new ArrayList<>();
        try {
            if (it.lore() != null) lore.addAll(it.lore());
        } catch (RuntimeException ignored) {
            // no lore
        }
        lore.add(Text.item("<dark_gray>──────"));
        lore.add(Text.item(l.own() > 0 ? "<#9fe0a0>≈ " + gold(l.own()) + (l.count() > 1 && l.unit() > 0 ? " <dark_gray>(" + gold(Math.round(l.unit())) + " × " + l.count() + ")" : "")
                : "<dark_gray>상점 값 없음 (개수만 셈)"));
        if (!l.inside().isEmpty()) {
            long in = 0;
            int n = 0;
            for (Assets.Line x : l.inside()) {
                in += x.value();
                n += x.items();
            }
            lore.add(Text.item("<gray>안에 " + n + "개 · " + gold(in)));
            for (Assets.Top t : Assets.top(l.inside(), 6)) lore.add(Text.item("<dark_gray>· " + AssetModule.esc(t.name()) + " ×" + t.count()));
        }
        try {
            it.lore(lore);
        } catch (RuntimeException ignored) {
            // an item that cannot take lore: shown as it is
        }
        return it;
    }

    private static ItemStack icon(Material mat, String name, List<String> lore) {
        ItemStack it = new ItemStack(mat);
        it.editMeta(meta -> {
            meta.itemName(Text.item(name));
            meta.lore(Text.itemLines(lore));
        });
        return it;
    }

    private static void set(View v, int slot, ItemStack it, Runnable action) {
        v.inv.setItem(slot, it);
        v.actions.set(slot, action);
    }

    static String gold(long v) {
        return String.format(Locale.ROOT, "%,d G", v);
    }

    static List<String> wrap(String s, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String w : s.split(" ")) {
            if (line.length() > 0 && line.length() + w.length() + 1 > width) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(w);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Read only
    // ------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof View v)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= 54) return;
        Runnable r = v.actions.get(slot);
        if (r != null) Bukkit.getScheduler().runTask(m.eco(), r);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof View) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(InventoryMoveItemEvent e) {
        if (e.getSource().getHolder(false) instanceof View || e.getDestination().getHolder(false) instanceof View) e.setCancelled(true);
    }
}
