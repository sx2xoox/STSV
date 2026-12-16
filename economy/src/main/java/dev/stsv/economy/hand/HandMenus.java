package dev.stsv.economy.hand;

import dev.stsv.core.crop.CropSpec;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.gui.menu.MenuHandler;
import dev.stsv.core.gui.menu.MenuSpec;
import dev.stsv.core.gui.menu.MenuView;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.economy.staff.StaffModule;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The 일꾼's screens (menus/hands.yml): /직원 (company staff or workers), the list of one's workers, a 숙소's workers, one worker
 * (its card, stat points, 다시 찍기, its look; a farmer's filter and 범위, a fisher's water, a miner's filter; its 창고), the filter,
 * the 범위 list and the 창고 (곳간 · 어창 · 광차). What the owner changes is the owner's alone: a member of the land sees, the owner
 * changes.
 */
final class HandMenus {

    static final String LIST = "economy:hands", WORKER = "economy:hand_worker_";
    /** two clicks: the first only arms a button (this long, ms) */
    static final long ARMED = 5000;

    private final HandModule m;

    HandMenus(HandModule m) {
        this.m = m;
    }

    private HandSpec spec() {
        return m.spec();
    }

    private HandStore store() {
        return m.store();
    }

    private long now() {
        return m.clock();
    }

    private void open(Player p, String id, MenuHandler h) {
        Bukkit.getScheduler().runTask(m.eco(), () -> m.core().menus().open(p, id, h));
    }

    /** Two clicks: the first only arms a button. */
    private static final class Armed {
        String action;
        long at;

        boolean on(String a, long now) {
            return a.equals(action) && now - at < ARMED;
        }

        boolean click(String a, long now) {
            if (on(a, now)) {
                action = null;
                return true;
            }
            action = a;
            at = now;
            return false;
        }
    }

    private static void tick(Player p) {
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
    }

    private static void no(Player p) {
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
    }

    private static ItemStack lore(ItemStack base, List<Component> lore) {
        base.editMeta(x -> x.lore(lore));
        return base;
    }

    private static HandSpec.Job jobOf(HandModule m, String action) {
        return m.job(action.substring(action.lastIndexOf(':') + 1));
    }

    // ------------------------------------------------------------------------------------------ /직원

    void choose(Player p) {
        open(p, HandModule.CHOOSE, new ChooseMenu());
    }

    void openList(Player p) {
        open(p, LIST, new ListMenu());
    }

    void openDorm(Player p, HandStore.Dorm d) {
        open(p, HandModule.DORM_MENU, new DormMenu(d.id()));
    }

    void openWorker(Player p, HandStore.Worker w) {
        openWorker(p, w, () -> openList(p));
    }

    void openWorker(Player p, HandStore.Worker w, Runnable back) {
        open(p, WORKER + w.job, new WorkerMenu(w.id, back));
    }

    /**
     * Once a second: an open 창고 follows what its worker brings in. A menu is otherwise drawn only on a click, so the
     * counts stood still while the player watched. Redrawn only when something in it changed.
     */
    void live() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof MenuView v && v.handler() instanceof BinMenu bin) bin.live(v);
        }
    }

    void openBin(Player p, HandStore.Bin b) {
        String id = HandModule.FISH.equals(b.job) ? HandModule.TANK : HandModule.MINE.equals(b.job) ? HandModule.CART : HandModule.GRANARY;
        open(p, id, new BinMenu(b.id));
    }

    private final class ChooseMenu implements MenuHandler {
        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            switch (b.action()) {
                case "hand:company" -> {
                    boolean may = m.eco().staff() != null && m.eco().staff().mayManage(v.player());
                    return lore(base, Lang.items(may ? "hand.choose-company" : "hand.choose-company-locked", "stage", StaffModule.FACTORY_STAGE));
                }
                case "hand:hands" -> {
                    return lore(base, !spec().open() ? Lang.items("hand.choose-hands-soon")
                            : Lang.items("hand.choose-hands", "have", store().of(v.player().getUniqueId()).size(), "all", spec().jobs().size()));
                }
                default -> {
                    return base;
                }
            }
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            if (action.equals("hand:company")) {
                if (m.eco().staff() != null && m.eco().staff().mayManage(p)) Bukkit.getScheduler().runTask(m.eco(), () -> m.eco().staff().open(p));
                else {
                    no(p);
                    v.fail(Lang.mm("staff.factory-only", "stage", StaffModule.FACTORY_STAGE));
                }
            } else if (action.equals("hand:hands")) {
                if (!spec().open()) {
                    no(p);
                    v.fail(Lang.mm("hand.soon"));
                } else openList(p);
            }
        }
    }

    // ------------------------------------------------------------------------------------------ the card

    /** A worker's card lines: its level, what it does now, its pace, its points, its 숙소. */
    List<Component> card(HandStore.Worker w) {
        HandSpec.Job j = m.job(w.job);
        List<Component> out = new ArrayList<>();
        if (j == null) return out;
        double need = spec().need(w.level);
        if (need <= 0) out.add(Lang.item("hand.card-level-max", "job", j.name(), "level", w.level));
        else out.add(Lang.item("hand.card-level", "job", j.name(), "level", w.level, "xp", HandModule.one(Math.floor(w.xp * 10) / 10),
                "need", HandModule.one(need)));
        out.add(stateLine(w, j));
        out.add(Lang.item("hand.card-rate", "rate", rate(w, j)));
        out.add(Lang.item("hand.card-stats", "speed", w.speed, "luck", w.luck, "energy", w.energy));
        int free = m.free(w);
        if (free > 0) out.add(Lang.item("hand.card-free", "n", free));
        HandStore.Dorm d = store().dorm(w.dorm);
        out.add(d == null ? Lang.item("hand.card-no-dorm") : Lang.item("hand.card-dorm", "x", d.x(), "y", d.y(), "z", d.z()));
        return out;
    }

    /** "휴게시간 0:42", "일하는 중 · 쉬기까지 3:10", or why it waits. */
    Component stateLine(HandStore.Worker w, HandSpec.Job j) {
        String s = m.state(w);
        if (w.resting) return Lang.item("hand.state.rest", "time", HandModule.clock(w.restUntil - now()));
        if ("work".equals(s)) return Lang.item("hand.state.work", "time", HandModule.clock((long) w.workLeft));
        return Lang.item("hand.state." + s, "bin", Lang.raw("hand.bin." + j.id()));
    }

    /** "시간당 약 1,270개" (stat points counted). */
    String rate(HandStore.Worker w, HandSpec.Job j) {
        return Lang.raw("hand.rate." + j.id(), "n", HandModule.count(Math.round(spec().thingsPerHour(j, w.speed, w.luck))),
                "work", HandModule.count(Math.round(spec().perHour(j, w.speed))));
    }

    // ------------------------------------------------------------------------------------------ /직원 → 일꾼

    /** One's workers, a slot each work; an empty one tells where a worker comes from. */
    private final class ListMenu implements MenuHandler {
        @Override
        public Map<String, String> placeholders(MenuView v) {
            return Map.of("have", String.valueOf(store().of(v.player().getUniqueId()).size()), "all", String.valueOf(spec().jobs().size()));
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            String a = b.action();
            if (a.equals("hand:info")) return lore(base, Lang.items("hand.info-lore", "near", spec().near()));
            if (a.equals("hand:shop")) return lore(base, Lang.items("hand.shop-lore"));
            if (a.startsWith("hand:worker:")) {
                HandSpec.Job j = jobOf(m, a);
                if (j == null) return null;
                HandStore.Worker w = store().of(v.player().getUniqueId(), j.id());
                if (w == null) return lore(base, Lang.items("hand.none-lore", "job", j.name()));
                m.settle(w, now());
                base.editMeta(x -> x.itemName(Lang.item("hand.card-name", "name", w.name)));
                List<Component> lore = card(w);
                lore.add(Component.empty());
                lore.add(Lang.item("hand.card-open"));
                return lore(base, lore);
            }
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            if (action.equals("hand:back")) choose(p);
            else if (action.equals("hand:shop")) {
                if (m.eco().mythic() != null) Bukkit.getScheduler().runTask(m.eco(), () -> m.eco().mythic().openShop(p));
            } else if (action.startsWith("hand:worker:")) {
                HandSpec.Job j = jobOf(m, action);
                HandStore.Worker w = j == null ? null : store().of(p.getUniqueId(), j.id());
                if (w == null) {
                    no(p);
                    v.fail(Lang.mm("hand.none-toast", "job", j == null ? "" : j.name()));
                    return;
                }
                openWorker(p, w, () -> openList(p));
            }
        }
    }

    // ------------------------------------------------------------------------------------------ a 숙소

    private final class DormMenu implements MenuHandler {
        private final UUID id;
        private final Armed armed = new Armed();

        DormMenu(UUID id) {
            this.id = id;
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            return Map.of("in", String.valueOf(store().in(id).size()));
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            HandStore.Dorm d = store().dorm(id);
            if (d == null) return base;
            String a = b.action();
            if (a.equals("hand:dorm-info")) {
                List<Component> lore = new ArrayList<>(Lang.items("hand.dorm-info", "near", spec().near(), "owner", Players.name(d.owner())));
                for (HandSpec.Job j : spec().jobs().values()) {
                    boolean bin = m.binNear(d, d.owner(), j.id()) != null;
                    lore.add(Lang.item(bin ? "hand.dorm-has" : "hand.dorm-lacks", "thing", Lang.raw("hand.bin." + j.id())));
                    if (HandModule.MINE.equals(j.id())) {
                        lore.add(Lang.item(m.entranceNear(d, d.owner()) != null ? "hand.dorm-has" : "hand.dorm-lacks", "thing",
                                Lang.raw("hand.entrance")));
                    }
                }
                return lore(base, lore);
            }
            if (!a.startsWith("hand:dorm:")) return base;
            HandSpec.Job j = jobOf(m, a);
            if (j == null) return null;
            HandStore.Worker w = store().of(d.owner(), j.id());
            if (w == null) return lore(base, Lang.items("hand.dorm-none", "job", j.name()));
            m.settle(w, now());
            base.editMeta(x -> x.itemName(Lang.item("hand.card-name", "name", w.name)));
            List<Component> lore = card(w);
            lore.add(Component.empty());
            if (id.equals(w.dorm)) lore.add(Lang.item("hand.card-open"));
            else {
                lore.add(Lang.item("hand.dorm-elsewhere"));
                lore.add(Lang.item(armed.on(a, now()) ? "hand.dorm-move-armed" : "hand.dorm-move"));
            }
            return lore(base, lore);
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            HandStore.Dorm d = store().dorm(id);
            if (d == null || !action.startsWith("hand:dorm:")) return;
            HandSpec.Job j = jobOf(m, action);
            HandStore.Worker w = j == null ? null : store().of(d.owner(), j.id());
            if (w == null) {
                no(p);
                v.fail(Lang.mm("hand.dorm-none-toast"));
                return;
            }
            if (id.equals(w.dorm)) {
                openWorker(p, w, () -> {
                    HandStore.Dorm again = store().dorm(id);
                    if (again != null) openDorm(p, again);
                });
                return;
            }
            if (!p.getUniqueId().equals(w.owner)) {
                no(p);
                v.fail(Lang.mm("hand.owner-only"));
                return;
            }
            if (!armed.click(action, now())) {
                tick(p);
                v.refresh();
                return;
            }
            m.moveTo(w, d);
            p.sendMessage(Lang.msg("hand.moved", "name", w.name));
            p.playSound(p.getLocation(), Sound.BLOCK_WOODEN_DOOR_OPEN, 0.7f, 1.0f);
            v.refresh();
        }
    }

    // ------------------------------------------------------------------------------------------ one worker

    private final class WorkerMenu implements MenuHandler {
        private final long id;
        private final Runnable back;
        private final Armed armed = new Armed();

        WorkerMenu(long id, Runnable back) {
            this.id = id;
            this.back = back;
        }

        private HandStore.Worker worker() {
            return store().worker(id);
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            HandStore.Worker w = worker();
            if (w == null) return Map.of("name", "", "job", "", "level", "", "free", "");
            return Map.of("name", w.name, "job", m.jobName(w), "level", String.valueOf(w.level), "free", String.valueOf(m.free(w)));
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            HandStore.Worker w = worker();
            HandSpec.Job j = w == null ? null : m.job(w.job);
            if (w == null || j == null) return base;
            String a = b.action();
            int free = m.free(w);
            List<Component> lore = new ArrayList<>();
            switch (a) {
                case "hand:card" -> {
                    m.settle(w, now());
                    lore.addAll(card(w));
                    if (HandModule.FARM.equals(j.id())) lore.add(Lang.item("hand.card-zones", "n", w.zones.size()));
                    if (HandModule.FISH.equals(j.id()) && w.water != null) {
                        lore.add(Lang.item("hand.card-water", "water", m.habitatName(w.water.habitat())));
                    }
                }
                case "hand:look" -> {
                    lore.addAll(Lang.items("hand.look-lore", "n", Math.floorMod(w.look, Math.max(1, j.looks().size())) + 1,
                            "all", j.looks().size()));
                }
                case "hand:stat:speed" -> {
                    lore.add(Lang.item("hand.stat-speed", "n", w.speed, "pct", HandModule.one(Math.round(spec().speed() * 1000 * w.speed) / 10.0),
                            "per", HandModule.one(spec().speed() * 100)));
                    lore.add(Lang.item("hand.stat-speed-rate", "rate", rate(w, j)));
                    pointLore(lore, a, free);
                }
                case "hand:stat:luck" -> {
                    lore.add(Lang.item("hand.stat-luck", "n", w.luck, "pct", HandModule.one(Math.round(spec().twice(w.luck) * 1000) / 10.0),
                            "per", HandModule.one(spec().luck() * 100)));
                    pointLore(lore, a, free);
                }
                case "hand:stat:energy" -> {
                    HandSpec.Energy e = spec().energy();
                    lore.add(Lang.item("hand.stat-energy", "n", w.energy, "work", minutes(e.workMinutes(w.energy)),
                            "rest", minutes(e.restMinutes(w.energy)), "day", HandModule.one(Math.round(e.dayHours(w.energy) * 10) / 10.0)));
                    lore.add(Lang.item("hand.stat-energy-per", "work", HandModule.one(e.workPerPoint()), "rest", HandModule.one(e.restPerPoint())));
                    pointLore(lore, a, free);
                }
                case "hand:respec" -> {
                    lore.addAll(Lang.items("hand.respec-lore", "spent", w.spent(), "price", EconomyModule.format(spec().respec())));
                    if (w.spent() > 0) lore.add(Lang.item(armed.on(a, now()) ? "hand.confirm" : "hand.click-twice"));
                }
                case "hand:filter" -> {
                    int all = kinds(w, j).size();
                    lore.addAll(Lang.items("hand.filter-lore." + j.id(), "on", all - offCount(w, j), "all", all));
                }
                case "hand:stake" -> lore.addAll(Lang.items("hand.stake-lore"));
                case "hand:zones" -> lore.addAll(Lang.items("hand.zones-lore", "n", w.zones.size()));
                case "hand:water" -> {
                    if (w.water == null) lore.addAll(Lang.items("hand.water-none", "reach", j.reach(), "min", j.waterMin()));
                    else lore.addAll(Lang.items("hand.water-lore", "water", m.habitatName(w.water.habitat()), "x", w.water.x(), "y", w.water.y(),
                            "z", w.water.z()));
                    lore.add(Lang.item(armed.on(a, now()) ? "hand.water-again-armed" : "hand.water-again"));
                }
                case "hand:open-bin" -> {
                    HandStore.Dorm d = store().dorm(w.dorm);
                    HandStore.Bin bin = d == null ? null : m.binNear(d, w.owner, j.id());
                    if (bin == null) lore.addAll(Lang.items("hand.bin-missing", "bin", Lang.raw("hand.bin." + j.id()), "near", spec().near()));
                    else lore.add(Lang.item("hand.open-bin-lore", "tier", m.tierName(bin.tier), "fill", Math.round(m.fill(bin, j) * 100)));
                }
                case "hand:back" -> {
                    return base;
                }
                default -> {
                    return base;
                }
            }
            lore(base, lore);
            if (a.equals("hand:card")) base.editMeta(x -> x.itemName(Lang.item("hand.card-name", "name", w.name)));
            return base;
        }

        private void pointLore(List<Component> lore, String action, int free) {
            if (free <= 0) lore.add(Lang.item("hand.stat-no-point"));
            else lore.add(Lang.item(armed.on(action, now()) ? "hand.stat-armed" : "hand.stat-click", "free", free));
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            HandStore.Worker w = worker();
            HandSpec.Job j = w == null ? null : m.job(w.job);
            if (w == null || j == null) {
                v.close();
                return;
            }
            if (action.equals("hand:back")) {
                Bukkit.getScheduler().runTask(m.eco(), back);
                return;
            }
            if (action.equals("hand:card")) {
                v.refresh();
                return;
            }
            if (action.equals("hand:open-bin")) {
                HandStore.Dorm d = store().dorm(w.dorm);
                HandStore.Bin bin = d == null ? null : m.binNear(d, w.owner, j.id());
                if (bin == null) {
                    no(p);
                    v.fail(Lang.mm("hand.bin-missing-toast", "bin", Lang.raw("hand.bin." + j.id())));
                    return;
                }
                openBin(p, bin);
                return;
            }
            if (action.equals("hand:zones")) {
                open(p, HandModule.ZONES_MENU, new ZonesMenu(w.id, () -> openWorker(p, w, back)));
                return;
            }
            if (action.equals("hand:filter")) {
                open(p, HandModule.FILTER_MENU, new FilterMenu(w.id, () -> openWorker(p, w, back)));
                return;
            }
            if (!p.getUniqueId().equals(w.owner)) {
                no(p);
                v.fail(Lang.mm("hand.owner-only"));
                return;
            }
            switch (action) {
                case "hand:look" -> {
                    m.settle(w, now());
                    w.look = Math.floorMod(w.look + 1, Math.max(1, j.looks().size()));
                    store().save(w);
                    m.show().forget(w);
                    tick(p);
                }
                case "hand:stat:speed", "hand:stat:luck", "hand:stat:energy" -> {
                    if (m.free(w) <= 0) {
                        no(p);
                        v.fail(Lang.mm("hand.stat-none"));
                        return;
                    }
                    if (!armed.click(action, now())) {
                        tick(p);
                        v.refresh();
                        return;
                    }
                    m.settle(w, now());
                    point(w, action.substring(action.lastIndexOf(':') + 1));
                    store().save(w);
                    m.show().relabel(w);
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.6f);
                    m.eco().getLogger().info("[일꾼] " + p.getName() + " 님의 " + j.name() + " " + w.name + " 손" + w.speed + " 수" + w.luck + " 에" + w.energy);
                }
                case "hand:respec" -> {
                    if (w.spent() <= 0) {
                        no(p);
                        return;
                    }
                    if (!armed.click(action, now())) {
                        tick(p);
                        v.refresh();
                        return;
                    }
                    if (!m.core().economy().withdraw(p.getUniqueId(), spec().respec(), HandModule.RESPEC)) {
                        no(p);
                        v.refresh();
                        v.fail(Lang.mm("hand.no-money"));
                        return;
                    }
                    m.settle(w, now());
                    w.speed = w.luck = w.energy = 0;
                    if (!w.resting) w.workLeft = Math.min(w.workLeft, m.workMs(w));
                    store().save(w);
                    p.sendMessage(Lang.msg("hand.respecced", "name", w.name, "n", m.free(w)));
                    p.playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.6f, 1.2f);
                    m.eco().getLogger().info("[일꾼] " + p.getName() + " 님의 " + j.name() + " " + w.name + " 다시 찍기 (" + spec().respec() + " G)");
                }
                case "hand:stake" -> {
                    m.giveStake(p, w);
                    v.close();
                    return;
                }
                case "hand:water" -> {
                    if (!armed.click(action, now())) {
                        tick(p);
                        v.refresh();
                        return;
                    }
                    m.settle(w, now());
                    m.waterAgain(w);
                    p.sendMessage(Lang.msg(w.water == null ? "hand.water-looking" : "hand.water-again-done", "name", w.name));
                }
                default -> {
                    return;
                }
            }
            v.refresh();
        }
    }

    /** One stat point more (its effect on the shift it is in now, too). */
    private void point(HandStore.Worker w, String stat) {
        HandSpec.Energy e = spec().energy();
        switch (stat) {
            case "speed" -> w.speed++;
            case "luck" -> w.luck++;
            case "energy" -> {
                double restBefore = e.restMinutes(w.energy);
                w.energy++;
                if (w.resting) {
                    long less = (long) ((restBefore - e.restMinutes(w.energy)) * 60_000);
                    w.restUntil = Math.max(now(), w.restUntil - less);
                } else w.workLeft += e.workPerPoint() * 60_000;
            }
            default -> {
            }
        }
    }

    private static String minutes(double min) {
        long m = Math.round(min);
        return m / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", m % 60);
    }

    // ------------------------------------------------------------------------------------------ the filter

    /** The kinds a worker's filter has: a farmer's plants (vanilla, then the plugin's crops), a miner's ores. */
    List<String> kinds(HandStore.Worker w, HandSpec.Job j) {
        List<String> out = new ArrayList<>();
        if (HandModule.MINE.equals(j.id())) {
            for (HandSpec.Ore o : j.ores()) out.add(o.item());
            return out;
        }
        if (!HandModule.FARM.equals(j.id())) return out;
        out.addAll(HandFarm.VANILLA);
        if (m.core().crops() != null) for (String id : m.core().crops().specs().keySet()) if (!out.contains(id)) out.add(id);
        return out;
    }

    private int offCount(HandStore.Worker w, HandSpec.Job j) {
        int n = 0;
        for (String k : kinds(w, j)) if (w.off.contains(k)) n++;
        return n;
    }

    /** The item a kind is shown as: a plant's harvest (a vanilla block's item), an ore. */
    ItemStack kindItem(String kind) {
        String item = switch (kind) {
            case HandFarm.CARROTS -> "minecraft:carrot";
            case HandFarm.POTATOES -> "minecraft:potato";
            case HandFarm.BEETROOTS -> "minecraft:beetroot";
            default -> kind;
        };
        CropSpec c = m.core().crops() == null ? null : m.core().crops().specs().get(kind);
        if (c != null) item = c.produce();
        if (!item.contains(":")) item = "minecraft:" + item;
        ItemStack it = Items.create(item, 1).orElse(null);
        return it == null ? new ItemStack(Material.PAPER) : it;
    }

    /** A kind's name as MiniMessage: the plugin crop's own name, else its item's. */
    String kindName(String kind) {
        CropSpec c = m.core().crops() == null ? null : m.core().crops().specs().get(kind);
        if (c != null) return c.name();
        return Items.mmName(kindItem(kind));
    }

    private final class FilterMenu implements MenuHandler {
        private final long id;
        private final Runnable back;
        private List<String> shown = List.of();

        FilterMenu(long id, Runnable back) {
            this.id = id;
            this.back = back;
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            HandStore.Worker w = store().worker(id);
            HandSpec.Job j = w == null ? null : m.job(w.job);
            if (w == null || j == null) return Map.of("name", "", "on", "", "all", "");
            int all = kinds(w, j).size();
            return Map.of("name", w.name, "on", String.valueOf(all - offCount(w, j)), "all", String.valueOf(all));
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            HandStore.Worker w = store().worker(id);
            HandSpec.Job j = w == null ? null : m.job(w.job);
            if (w == null || j == null) return List.of();
            Map<String, int[]> tally = HandModule.FARM.equals(j.id()) ? m.farm().tally(w) : Map.of();
            List<String> ks = kinds(w, j);
            List<ItemStack> out = new ArrayList<>();
            for (String k : ks) {
                ItemStack it = kindItem(k);
                boolean on = !w.off.contains(k);
                List<Component> lore = new ArrayList<>();
                if (HandModule.MINE.equals(j.id())) {
                    HandSpec.Ore o = j.ore(k);
                    double perHour = spec().perHour(j, w.speed) * o.perBlock() * o.average() * (1 + spec().twice(w.luck));
                    lore.add(Lang.item("hand.filter-ore", "pct", HandModule.one(o.chance()), "n", HandModule.count(Math.round(perHour))));
                } else {
                    int[] t = tally.get(k);
                    lore.add(t == null ? Lang.item("hand.filter-crop-none") : Lang.item("hand.filter-crop", "n", HandModule.count(t[0]),
                            "ripe", HandModule.count(t[1])));
                }
                lore.add(Lang.item(on ? "hand.filter-on" : "hand.filter-off"));
                lore.add(Lang.item("hand.filter-click"));
                it.editMeta(x -> {
                    x.itemName(Lang.item(on ? "hand.filter-name-on" : "hand.filter-name-off", "kind", kindName(k)));
                    x.lore(lore);
                    x.setEnchantmentGlintOverride(on);
                });
                out.add(it);
            }
            shown = ks;
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            Player p = v.player();
            HandStore.Worker w = store().worker(id);
            if (w == null || index < 0 || index >= shown.size()) return;
            if (!p.getUniqueId().equals(w.owner)) {
                no(p);
                v.fail(Lang.mm("hand.owner-only"));
                return;
            }
            String k = shown.get(index);
            if (!w.off.remove(k)) w.off.add(k);
            changed(w);
            tick(p);
            v.refresh();
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            HandStore.Worker w = store().worker(id);
            HandSpec.Job j = w == null ? null : m.job(w.job);
            if (w == null || j == null) return base;
            return switch (b.action()) {
                case "hand:filter-info" -> lore(base, Lang.items("hand.filter-info." + j.id()));
                case "hand:filter-all" -> lore(base, Lang.items("hand.filter-all-lore"));
                default -> base;
            };
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            HandStore.Worker w = store().worker(id);
            if (w == null) return;
            if (action.equals("hand:back")) {
                Bukkit.getScheduler().runTask(m.eco(), back);
                return;
            }
            if (action.equals("hand:filter-all")) {
                if (!p.getUniqueId().equals(w.owner)) {
                    no(p);
                    v.fail(Lang.mm("hand.owner-only"));
                    return;
                }
                w.off.clear();
                changed(w);
                tick(p);
                v.refresh();
            }
        }

        private void changed(HandStore.Worker w) {
            m.settle(w, now());
            store().save(w);
            if (HandModule.FARM.equals(w.job)) m.farm().forget(w.id);
        }
    }

    // ------------------------------------------------------------------------------------------ 범위

    private final class ZonesMenu implements MenuHandler {
        private final long id;
        private final Runnable back;
        private final Armed armed = new Armed();

        ZonesMenu(long id, Runnable back) {
            this.id = id;
            this.back = back;
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            HandStore.Worker w = store().worker(id);
            return w == null ? Map.of("name", "", "n", "") : Map.of("name", w.name, "n", String.valueOf(w.zones.size()));
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            HandStore.Worker w = store().worker(id);
            if (w == null) return List.of();
            List<ItemStack> out = new ArrayList<>();
            for (int i = 0; i < w.zones.size(); i++) {
                HandStore.Zone z = w.zones.get(i);
                ItemStack it = new ItemStack(Material.FILLED_MAP);
                List<Component> lore = new ArrayList<>();
                lore.add(Lang.item("hand.zone-size", "w", z.x2 - z.x1 + 1, "d", z.z2 - z.z1 + 1, "x", z.x1, "z", z.z1));
                int shownKinds = 0;
                for (Map.Entry<String, Integer> e : z.census.entrySet()) {
                    if (shownKinds++ >= 6) break;
                    lore.add(Lang.item("hand.zone-kind", "kind", kindName(e.getKey()), "n", HandModule.count(e.getValue())));
                }
                lore.add(Component.empty());
                lore.add(Lang.item("hand.zone-show"));
                lore.add(Lang.item(armed.on("zone:" + i, now()) ? "hand.zone-delete-armed" : "hand.zone-delete"));
                int n = i + 1;
                it.editMeta(x -> {
                    x.itemName(Lang.item("hand.zone-name", "n", n));
                    x.lore(lore);
                });
                out.add(it);
            }
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            Player p = v.player();
            HandStore.Worker w = store().worker(id);
            if (w == null || index < 0 || index >= w.zones.size()) return;
            HandStore.Zone z = w.zones.get(index);
            if (click != ClickType.SHIFT_RIGHT) {
                m.show().border(p, List.of(z), 10);
                tick(p);
                v.close();
                return;
            }
            if (!p.getUniqueId().equals(w.owner)) {
                no(p);
                v.fail(Lang.mm("hand.owner-only"));
                return;
            }
            if (!armed.click("zone:" + index, now())) {
                tick(p);
                v.refresh();
                return;
            }
            m.settle(w, now());
            w.zones.remove(index);
            store().save(w);
            m.farm().forget(w.id);
            p.sendMessage(Lang.msg("hand.zone-deleted", "n", index + 1, "left", w.zones.size()));
            p.playSound(p.getLocation(), Sound.ITEM_AXE_STRIP, 0.6f, 1.0f);
            v.refresh();
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            HandStore.Worker w = store().worker(id);
            if (w == null) return base;
            return switch (b.action()) {
                case "hand:zones-info" -> {
                    Map<String, int[]> tally = m.farm().tally(w);
                    List<Component> lore = new ArrayList<>();
                    if (tally.isEmpty()) lore.addAll(Lang.items("hand.zones-empty"));
                    int n = 0;
                    for (Map.Entry<String, int[]> e : tally.entrySet()) {
                        if (n++ >= 12) break;
                        lore.add(Lang.item("hand.zones-kind", "kind", kindName(e.getKey()), "n", HandModule.count(e.getValue()[0]),
                                "ripe", HandModule.count(e.getValue()[1])));
                    }
                    yield lore(base, lore);
                }
                case "hand:stake" -> lore(base, Lang.items("hand.stake-lore"));
                case "hand:zones-show" -> lore(base, Lang.items("hand.zones-show-lore"));
                default -> base;
            };
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            HandStore.Worker w = store().worker(id);
            if (w == null) return;
            switch (action) {
                case "hand:back" -> Bukkit.getScheduler().runTask(m.eco(), back);
                case "hand:zones-show" -> {
                    if (w.zones.isEmpty()) {
                        no(p);
                        v.fail(Lang.mm("hand.zones-none"));
                        return;
                    }
                    m.show().border(p, w.zones, 10);
                    v.close();
                }
                case "hand:stake" -> {
                    if (!p.getUniqueId().equals(w.owner)) {
                        no(p);
                        v.fail(Lang.mm("hand.owner-only"));
                        return;
                    }
                    m.giveStake(p, w);
                    v.close();
                }
                default -> {
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------ the 창고

    private final class BinMenu implements MenuHandler {
        private final UUID id;
        private final Armed armed = new Armed();
        private List<String> keys = List.of();

        BinMenu(UUID id) {
            this.id = id;
        }

        private HandStore.Bin bin() {
            return store().bin(id);
        }

        /** what the screen showed when it was last drawn */
        private int drawn;

        private static int look(HandStore.Bin b) {
            return java.util.Objects.hash(b.stock, b.tier, b.release, b.seeds.stream().mapToInt(ItemStack::getAmount).sum());
        }

        void live(MenuView v) {
            HandStore.Bin b = bin();
            if (b == null) return;
            HandStore.Worker w = m.workerOf(b);
            if (w != null) m.settle(w, now());
            if (look(b) != drawn) v.refresh();
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            HandStore.Bin b = bin();
            HandSpec.Job j = b == null ? null : m.job(b.job);
            if (b == null || j == null) return Map.of("tier", "", "fill", "");
            drawn = look(b);
            return Map.of("tier", m.tierName(b.tier), "fill", Math.round(m.fill(b, j) * 100) + "%");
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            HandStore.Bin b = bin();
            if (b == null) return List.of();
            List<String> ks = new ArrayList<>();
            List<ItemStack> out = new ArrayList<>();
            for (Map.Entry<String, Long> e : new LinkedHashMap<>(b.stock).entrySet()) {
                ItemStack it = Items.create(e.getKey(), 1).orElse(null);
                if (it == null) continue;
                long n = e.getValue();
                it.setAmount((int) Math.clamp(n, 1, it.getMaxStackSize()));
                it.editMeta(x -> {
                    List<Component> lore = new ArrayList<>(x.hasLore() && x.lore() != null ? x.lore() : List.of());
                    lore.add(Lang.item("hand.stock-count", "n", HandModule.count(n)));
                    lore.add(Lang.item("hand.stock-take"));
                    x.lore(lore);
                });
                ks.add(e.getKey());
                out.add(it);
            }
            keys = ks;
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            HandStore.Bin b = bin();
            if (b == null || index < 0 || index >= keys.size()) return;
            take(v.player(), b, List.of(keys.get(index)));
            v.refresh();
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button btn, ItemStack base) {
            if (base == null) return null;
            HandStore.Bin b = bin();
            HandSpec.Job j = b == null ? null : m.job(b.job);
            if (b == null || j == null) return base;
            HandStore.Worker w = m.workerOf(b);
            List<Component> lore = new ArrayList<>();
            switch (btn.action()) {
                case "hand:bin-info" -> {
                    lore.add(Lang.item("hand.bin-info-size", "tier", m.tierName(b.tier), "hours", HandModule.one(spec().keepHours(b.tier)),
                            "have", HandModule.count(b.count()), "all", HandModule.count(m.capacity(b, j))));
                    if (w == null) lore.add(Lang.item("hand.bin-info-idle", "near", spec().near()));
                    else if (m.full(b, j, w)) lore.add(Lang.item("hand.bin-info-full", "name", w.name));
                    else {
                        double per = spec().thingsPerHour(j, w.speed, w.luck);
                        double hours = per <= 0 ? 0 : (m.capacity(b, j, w) - b.count()) / per;
                        lore.add(Lang.item("hand.bin-info-left", "name", w.name, "hours", HandModule.one(Math.round(hours * 10) / 10.0)));
                    }
                    lore.addAll(Lang.items("hand.bin-info." + j.id()));
                }
                case "hand:upgrade" -> {
                    int next = b.tier + 1;
                    if (next > HandSpec.MAX_TIER) lore.add(Lang.item("hand.upgrade-max"));
                    else {
                        lore.add(Lang.item("hand.upgrade-lore", "tier", m.tierName(next), "hours", HandModule.one(spec().keepHours(next)),
                                "price", EconomyModule.format(spec().upgradeCost(next))));
                        if (!b.owner.equals(v.player().getUniqueId())) lore.add(Lang.item("hand.upgrade-owner"));
                        else lore.add(Lang.item(armed.on("hand:upgrade", now()) ? "hand.confirm" : "hand.click-twice"));
                    }
                }
                case "hand:take-all" -> lore.add(Lang.item("hand.take-all-lore", "count", HandModule.count(b.count())));
                case "hand:seeds" -> {
                    int n = 0;
                    for (ItemStack it : b.seeds) n += it.getAmount();
                    lore.addAll(Lang.items("hand.seeds-lore", "count", n));
                }
                case "hand:release" -> lore.addAll(Lang.items(b.release ? "hand.release-on" : "hand.release-off"));
                default -> {
                    return base;
                }
            }
            lore(base, lore);
            if (btn.action().equals("hand:release") && b.release) base.editMeta(x -> x.setEnchantmentGlintOverride(true));
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player pl = v.player();
            HandStore.Bin b = bin();
            HandSpec.Job j = b == null ? null : m.job(b.job);
            if (b == null || j == null) return;
            switch (action) {
                case "hand:take-all" -> take(pl, b, List.copyOf(b.stock.keySet()));
                case "hand:seeds" -> takeSeeds(pl, b);
                case "hand:release" -> {
                    b.release = !b.release;
                    store().save(b);
                    tick(pl);
                }
                case "hand:upgrade" -> {
                    int next = b.tier + 1;
                    if (next > HandSpec.MAX_TIER || !b.owner.equals(pl.getUniqueId())) {
                        no(pl);
                        return;
                    }
                    if (!armed.click(action, now())) {
                        tick(pl);
                        v.refresh();
                        return;
                    }
                    long cost = spec().upgradeCost(next);
                    if (!m.core().economy().withdraw(pl.getUniqueId(), cost, HandModule.UPGRADE)) {
                        no(pl);
                        v.refresh();
                        v.fail(Lang.mm("hand.no-money"));
                        return;
                    }
                    b.tier = next;
                    store().save(b);
                    m.binLooks(b, j);
                    pl.sendMessage(Lang.msg("hand.upgraded", "bin", Lang.raw("hand.bin." + j.id()), "tier", m.tierName(next),
                            "hours", HandModule.one(spec().keepHours(next))));
                    pl.playSound(pl.getLocation(), Sound.BLOCK_ANVIL_USE, 0.6f, 1.2f);
                    m.eco().getLogger().info("[일꾼] " + pl.getName() + " 님의 " + Lang.raw("hand.bin." + j.id()) + " " + next + "강 (" + cost + " G)");
                }
                default -> {
                    return;
                }
            }
            v.refresh();
        }
    }

    /** Moves the counts of these kinds out of a 창고 into the player's bag, a stack at a time, as much as fits. */
    private void take(Player p, HandStore.Bin b, List<String> which) {
        HandStore.Worker before = m.workerOf(b);
        if (before != null) m.settle(before, now());
        long took = 0;
        boolean blocked = false;
        outer:
        for (String key : which) {
            long have = b.stock.getOrDefault(key, 0L);
            while (have > 0) {
                ItemStack one = Items.create(key, 1).orElse(null);
                if (one == null) break;
                int n = (int) Math.min(have, one.getMaxStackSize());
                one.setAmount(n);
                int left = 0;
                for (ItemStack l : p.getInventory().addItem(one).values()) left += l.getAmount();
                int put = n - left;
                have -= put;
                took += put;
                if (left > 0) {
                    blocked = true;
                    if (have > 0) b.stock.put(key, have);
                    else b.stock.remove(key);
                    break outer;
                }
            }
            if (have > 0) b.stock.put(key, have);
            else b.stock.remove(key);
        }
        store().save(b);
        if (took > 0) p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.0f);
        if (blocked && took == 0) {
            no(p);
            HudModule.flash(p, Lang.mm("mail.no-room"));
        }
    }

    private void takeSeeds(Player p, HandStore.Bin b) {
        List<ItemStack> keep = new ArrayList<>();
        boolean any = false;
        for (ItemStack it : b.seeds) {
            int before = it.getAmount();
            int left = 0;
            for (ItemStack l : p.getInventory().addItem(it.clone()).values()) left += l.getAmount();
            if (left < before) any = true;
            if (left > 0) {
                ItemStack rest = it.clone();
                rest.setAmount(left);
                keep.add(rest);
            }
        }
        b.seeds.clear();
        b.seeds.addAll(keep);
        store().save(b);
        if (any) p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.0f);
        else if (!keep.isEmpty()) {
            no(p);
            HudModule.flash(p, Lang.mm("mail.no-room"));
        }
    }
}
