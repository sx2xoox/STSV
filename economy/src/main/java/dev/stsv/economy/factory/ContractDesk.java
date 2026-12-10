package dev.stsv.economy.factory;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.economy.EconomyStore;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.util.Lang;
import dev.stsv.economy.util.Items;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The 수출 게시판 (README "회사 · 공장" 수출 계약): this week's offers ({@link Contracts#board}), taking one (its deposit held in
 * escrow), the bonus a contract pays over the 수출항's spot price when its pallets are sold there, and settling deals at
 * their deadline. Owned by {@link FactoryModule} (main thread).
 */
final class ContractDesk {

    private final FactoryModule m;
    private final EcoPlugin eco;
    private final STSVPlugin core;

    List<Contracts.Offer> board = List.of();
    /** the most deals a company has open at once (the board's two lower rows) */
    static final int OPEN_MAX = 18;
    /** what the board's offers were made by: rolled again (keeping the week) when it changes (eco 3.190.0: lower ratios) */
    static final String BOARD_VERSION = "3";   // 3: eco 3.191.0, a day per contract, fewer pallets
    /** the next offer number: every offer ever on a board has its own (a deal is known by week and number) */
    private int nextIdx;
    int week;
    /** the calendar day the board was rolled (a new board every day at 05:00) */
    int day;
    long seed;
    /** pallets delivered on contracts per product: this week (the 곡선 of next week's board) and last week (this board's) */
    Map<String, Integer> thisWeek = new HashMap<>(), lastWeek = new HashMap<>();

    ContractDesk(FactoryModule m, EcoPlugin eco, STSVPlugin core) {
        this.m = m;
        this.eco = eco;
        this.core = core;
    }

    private FactorySpec spec() {
        return m.spec();
    }

    private Contracts.Spec cs() {
        return m.spec().contracts();
    }

    private long now() {
        return System.currentTimeMillis();
    }

    /** At start: what was stored, then this week's board if it is missing or old. */
    void load(Map<String, String> state) {
        try {
            seed = Long.parseLong(state.getOrDefault("seed", "0"));
            week = Integer.parseInt(state.getOrDefault("week", "0"));
        } catch (NumberFormatException e) {
            seed = 0;
            week = 0;
        }
        if (seed == 0) {
            seed = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
            m.store().putState("seed", String.valueOf(seed));
        }
        List<Contracts.Offer> stored = Contracts.decodeOffers(state.get("board"));
        board = Contracts.withBuyers(stored, cs().buyers());   // boards rolled before the buyers had names
        board = board.stream().map(o -> Contracts.fit(o, cs())).toList();   // and before they asked for a few pallets
        boolean renamed = !board.equals(stored);
        for (Company c : m.companies()) {
            for (int i = 0; i < c.deals.size(); i++) {
                Contracts.Deal d = c.deals.get(i);
                Contracts.Offer o = Contracts.fit(Contracts.withBuyers(List.of(d.offer()), cs().buyers()).get(0), cs());
                if (o.equals(d.offer())) continue;
                c.deals.set(i, new Contracts.Deal(d.week(), o, d.deadline(), d.done(), d.deposit()));
                m.changed(c);
            }
        }
        thisWeek = Contracts.decodeCounts(state.get("curve"));
        lastWeek = Contracts.decodeCounts(state.get("curve-last"));
        try {
            nextIdx = Integer.parseInt(state.getOrDefault("next-idx", "0"));
        } catch (NumberFormatException e) {
            nextIdx = 0;
        }
        for (Contracts.Offer o : board) nextIdx = Math.max(nextIdx, o.idx() + 1);
        for (Company c : m.companies()) for (Contracts.Deal d : c.deals) if (d.week() == week) nextIdx = Math.max(nextIdx, d.offer().idx() + 1);
        try {
            day = Integer.parseInt(state.getOrDefault("day", "-1"));
        } catch (NumberFormatException e) {
            day = -1;
        }
        int now = eco.calendar().week();
        if (week != now || day != eco.calendar().day() || board.isEmpty() || !BOARD_VERSION.equals(state.get("board-v"))) roll(now, week != now);
        else if (renamed) save();
    }

    /** A new day (or week) began: a new board, once; true when it was rolled. */
    boolean refresh() {
        int w = eco.calendar().week(), d = eco.calendar().day();
        if (w == week && d == day && !board.isEmpty()) return false;
        roll(w, w != week);
        return true;
    }

    /** A new board (newWeekStarted: last week's deliveries become the 곡선). */
    void roll(int newWeek, boolean newWeekStarted) {
        if (newWeekStarted) {
            lastWeek = thisWeek;
            thisWeek = new HashMap<>();
        }
        week = newWeek;
        day = eco.calendar().day();
        board = Contracts.board(cs(), spec(), seed, week, lastWeek, nextIdx);
        nextIdx += board.size();
        save();
    }

    private void save() {
        m.store().putState("week", String.valueOf(week));
        m.store().putState("day", String.valueOf(day));
        m.store().putState("board", Contracts.encodeOffers(board));
        m.store().putState("curve", Contracts.encodeCounts(thisWeek));
        m.store().putState("curve-last", Contracts.encodeCounts(lastWeek));
        m.store().putState("next-idx", String.valueOf(nextIdx));
        m.store().putState("board-v", BOARD_VERSION);
    }

    /** A filled contract: its place on the board gets a new offer of the same job (big stays big), for anyone to take. */
    void renew(int idx) {
        List<Contracts.Offer> next = new ArrayList<>(board);
        for (int i = 0; i < next.size(); i++) {
            Contracts.Offer o = next.get(i);
            if (o.idx() != idx) continue;
            next.set(i, Contracts.offer(cs(), new java.util.Random(seed ^ (nextIdx * 0x9E3779B97F4A7C15L)), nextIdx++, o.job(), o.big(), lastWeek));
            board = List.copyOf(next);
            save();
            return;
        }
    }

    /** Every day (and at a new week): deals past their deadline end; the undelivered share of the deposit is lost. */
    void settle(long now) {
        for (Company c : m.companies()) {
            boolean changed = false;
            for (var it = c.deals.iterator(); it.hasNext(); ) {
                Contracts.Deal d = it.next();
                if (d.deadline() > now && !d.full()) continue;
                it.remove();
                changed = true;
                long lost = d.full() ? 0 : d.forfeit(), back = d.deposit() - lost;
                if (back > 0) core.economy().move(null, c.boss, back, EconomyStore.Kind.ESCROW, "export_deposit", c.name);
                if (lost > 0) core.economy().burn(lost, "export_deposit_lost", c.name + ": " + d.offer().product());
                Player p = Bukkit.getPlayer(c.boss);
                if (p != null && !d.full()) p.sendMessage(Lang.msg("factory.deal-missed", "buyer", d.offer().buyer(),
                        "product", m.productName(d.offer()), "done", d.done(), "all", d.offer().pallets(), "lost", EconomyModule.format(lost)));
            }
            if (changed) m.changed(c);
        }
    }

    // ------------------------------------------------------------------------------------------ the board screen

    final class Board implements InventoryHolder {
        final Company company;
        Inventory inventory;
        /** an offer's index by slot, a deal's by slot (its place in company.deals) */
        final Map<Integer, Integer> offers = new HashMap<>(), deals = new HashMap<>();

        Board(Company company) {
            this.company = company;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    void open(Player p, Company c) {
        Board b = new Board(c);
        b.inventory = Bukkit.createInventory(b, 54, m.screenTitle("factory_board", "week", String.valueOf(week)));
        draw(b);
        p.openInventory(b.inventory);
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1f);
    }

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("M/d HH:mm").withZone(ZoneId.of("Asia/Seoul"));

    private void draw(Board b) {
        b.inventory.clear();
        b.offers.clear();
        b.deals.clear();
        Company c = b.company;
        int slot = 0;
        for (Contracts.Offer o : board) {
            if (slot >= 27) break;
            boolean taken = taken(c, o);
            long raw = m.rawOf(FactorySpec.palletId(o.job(), o.size(), 1));
            ItemStack icon = Items.create(FactorySpec.palletId(o.job(), o.size(), Math.max(1, o.minQuality())), 1)
                    .orElse(new ItemStack(Material.PAPER));
            int slotNow = slot;
            icon.editMeta(meta -> {
                meta.displayName(Lang.item("factory.board-offer", "buyer", o.buyer(), "product", m.productName(o),
                        "tag", o.big() ? Lang.raw("factory.board-big") : o.urgent() ? Lang.raw("factory.board-urgent") : ""));
                List<Component> lore = new ArrayList<>();
                lore.add(Lang.item("factory.board-amount", "pallets", o.pallets(), "quality", FactorySpec.QUALITY[Math.max(1, o.minQuality())]));
                lore.add(Lang.item("factory.board-price", "pay", EconomyModule.format(Contracts.unitPay(spec(), cs(), o, c.stage, Math.max(1, o.minQuality()), raw)),
                        "pct", Math.round(o.ratio() * cs().stageRatio(c.stage) * 100)));
                lore.add(Lang.item("factory.board-spot", "spot", EconomyModule.format(Math.round(raw * (o.size().mixed() ? spec().export().mixed() : 1)
                        * spec().export().quality(Math.max(1, o.minQuality()))))));
                lore.add(Lang.item("factory.board-deposit", "deposit", EconomyModule.format(Contracts.deposit(cs(), o, raw))));
                lore.add(Lang.item(o.urgent() ? "factory.board-deadline-urgent" : "factory.board-deadline", "hours",
                        o.urgent() ? cs().urgentHours() : cs().hours()));
                if (!o.job().equals(c.job)) lore.add(Lang.item("factory.board-other-job"));
                else if (o.big() && c.stage < cs().bigStage()) lore.add(Lang.item("factory.board-big-locked", "stage", cs().bigStage()));
                else if (taken) lore.add(Lang.item("factory.board-taken"));
                else lore.add(Lang.item("factory.board-take"));
                meta.lore(lore);
                meta.setMaxStackSize(64);
            });
            icon.setAmount(Math.clamp(o.pallets(), 1, 64));
            b.inventory.setItem(slotNow, icon);
            b.offers.put(slotNow, o.idx());
            slot++;
        }
        // my deals (the row under a divider)
        ItemStack line = new ItemStack(Material.CLOCK);
        line.editMeta(meta -> meta.displayName(Lang.item("factory.board-mine", "n", c.deals.size(), "max", OPEN_MAX)));
        b.inventory.setItem(31, line);
        for (int i = 0; i < c.deals.size() && i < 18; i++) {
            Contracts.Deal d = c.deals.get(i);
            ItemStack icon = Items.create(FactorySpec.palletId(d.offer().job(), d.offer().size(), Math.max(1, d.offer().minQuality())), 1)
                    .orElse(new ItemStack(d.full() ? Material.WRITTEN_BOOK : Material.WRITABLE_BOOK));
            icon.editMeta(meta -> {
                meta.displayName(Lang.item("factory.deal-name", "buyer", d.offer().buyer(), "product", m.productName(d.offer())));
                meta.lore(List.of(
                        Lang.item("factory.deal-progress", "done", d.done(), "all", d.offer().pallets(), "bar", bar(d.done(), d.offer().pallets())),
                        Lang.item("factory.deal-until", "when", WHEN.format(Instant.ofEpochMilli(d.deadline()))),
                        Lang.item("factory.deal-deposit", "deposit", EconomyModule.format(d.deposit())),
                        d.full() ? Lang.item("factory.deal-done")
                                : m.buyer.coming(c, key(d)) ? Lang.item("factory.deal-coming")
                                : Lang.item("factory.deal-how", "n", matching(c, d))));
            });
            b.inventory.setItem(36 + i, icon);
            b.deals.put(36 + i, i);
        }
    }

    private static String bar(int done, int all) {
        int n = all <= 0 ? 0 : Math.clamp(Math.round(10.0f * done / all), 0, 10);
        return "<green>" + "■".repeat(n) + "<dark_gray>" + "■".repeat(10 - n);
    }

    private boolean taken(Company c, Contracts.Offer o) {
        for (Contracts.Deal d : c.deals) if (d.week() == week && d.offer().idx() == o.idx()) return true;
        return false;
    }

    void click(Player p, Board b, int slot) {
        Integer di = b.deals.get(slot);
        if (di != null) {
            if (di < b.company.deals.size()) m.buyer.call(p, b.company, b.company.deals.get(di));
            draw(b);
            return;
        }
        Integer idx = b.offers.get(slot);
        if (idx == null) return;
        Contracts.Offer o = null;
        for (Contracts.Offer x : board) if (x.idx() == idx) o = x;
        if (o == null) return;
        take(p, b.company, o);
        draw(b);
    }

    /** Takes an offer: its deposit moves into escrow, it joins the company's deals. */
    void take(Player p, Company c, Contracts.Offer o) {
        if (!o.job().equals(c.job)) {
            p.sendMessage(Lang.msg("factory.deal-other-job"));
            return;
        }
        if (o.big() && c.stage < cs().bigStage()) {
            p.sendMessage(Lang.msg("factory.deal-big-locked", "stage", cs().bigStage()));
            return;
        }
        if (taken(c, o)) {
            p.sendMessage(Lang.msg("factory.deal-taken"));
            return;
        }
        // no weekly limit (EM): only as many open at once as the board's lower rows show
        if (c.deals.size() >= OPEN_MAX) {
            p.sendMessage(Lang.msg("factory.deal-max", "max", OPEN_MAX));
            return;
        }
        long raw = m.rawOf(FactorySpec.palletId(o.job(), o.size(), 1));
        long deposit = Contracts.deposit(cs(), o, raw);
        if (deposit > 0 && !core.economy().move(p.getUniqueId(), null, deposit, EconomyStore.Kind.ESCROW, "export_deposit", c.name)) {
            p.sendMessage(Lang.msg("factory.deal-poor", "deposit", EconomyModule.format(deposit)));
            return;
        }
        // every contract its own deadline from when it is taken (EM: a day; 긴급 fewer hours)
        long deadline = now() + (o.urgent() ? cs().urgentHours() : cs().hours()) * 3_600_000L;
        c.deals.add(new Contracts.Deal(week, o, deadline, 0, deposit));
        m.changed(c);
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.8f, 1.1f);
        p.sendMessage(Lang.msg("factory.deal-ok", "buyer", o.buyer(), "product", m.productName(o), "pallets", o.pallets(),
                "deposit", EconomyModule.format(deposit), "when", WHEN.format(Instant.ofEpochMilli(deadline))));
    }

    // ------------------------------------------------------------------------------------------ delivery

    /*
     * A deal is delivered by its buyer (FactoryBuyer): called from the board, they drive to the factory and take its
     * pallets off the 출하장 one by one, each paid the contract's price (the 수출항 no longer counts toward deals).
     */

    /** A deal's key (stable while the list changes): its week and offer. */
    static String key(Contracts.Deal d) {
        return d.week() + ":" + d.offer().idx();
    }

    /** The company's deal with this key that still takes pallets now, or null. */
    Contracts.Deal deal(Company c, String key) {
        long now = now();
        for (Contracts.Deal d : c.deals) if (key(d).equals(key) && !d.full() && d.deadline() > now) return d;
        return null;
    }

    /** How many of the 출하장's pallets this deal would take now (at most what it still wants). */
    int matching(Company c, Contracts.Deal d) {
        int n = 0;
        for (Map.Entry<String, Integer> e : c.work.rack.entrySet()) {
            FactorySpec.Pallet pl = FactorySpec.pallet(e.getKey());
            if (pl != null && d.offer().takes(pl.job(), pl.size(), pl.quality())) n += e.getValue();
        }
        return Math.min(n, d.left());
    }

    /** The 출하장's best pallet this deal takes (the highest quality first), or null. */
    String nextPallet(Company c, Contracts.Deal d) {
        String best = null;
        int q = -1;
        for (Map.Entry<String, Integer> e : c.work.rack.entrySet()) {
            FactorySpec.Pallet pl = FactorySpec.pallet(e.getKey());
            if (pl == null || e.getValue() <= 0 || !d.offer().takes(pl.job(), pl.size(), pl.quality())) continue;
            if (pl.quality() > q) {
                q = pl.quality();
                best = e.getKey();
            }
        }
        return best;
    }

    /**
     * One pallet off the 출하장 onto the buyer's truck: counted toward the deal and paid its contract price to the boss.
     * Returns what it paid (0: the deal or the pallet is gone).
     */
    long deliverOne(Company c, String key, String palletId) {
        Contracts.Deal d = deal(c, key);
        FactorySpec.Pallet pl = FactorySpec.pallet(palletId);
        Integer have = c.work.rack.get(palletId);
        if (d == null || pl == null || have == null || have <= 0 || !d.offer().takes(pl.job(), pl.size(), pl.quality())) return 0;
        if (have <= 1) c.work.rack.remove(palletId);
        else c.work.rack.put(palletId, have - 1);
        long raw = m.rawOf(FactorySpec.palletId(pl.job(), pl.size(), 1));
        long unit = Contracts.unitPay(spec(), cs(), d.offer(), c.stage, pl.quality(), raw);
        for (int i = 0; i < c.deals.size(); i++) if (c.deals.get(i) == d) c.deals.set(i, d.delivered(1));
        thisWeek.merge(d.offer().product(), 1, Integer::sum);
        if (unit > 0) core.economy().move(null, c.boss, unit, EconomyStore.Kind.FAUCET, "export_contract", c.name + ": " + d.offer().buyer());
        m.changed(c);
        m.yardRefresh(c);
        return unit;
    }

    /** The buyer drove off: what they took and paid, the deposit back when the deal is full. */
    void visited(Company c, String key, String buyer, int n, long paid, String thanks) {
        boolean full = false;
        for (Contracts.Deal d : c.deals) if (key(d).equals(key)) full = d.full();
        Player p = Bukkit.getPlayer(c.boss);
        if (p != null && n > 0) {
            p.sendMessage(Lang.msg("factory.deal-delivered", "buyer", buyer, "n", n, "pay", EconomyModule.format(paid)));
            if (full) p.sendMessage(Lang.mm("factory.deal-thanks", "buyer", buyer, "line", thanks.replace("<", "‹")));
            p.playSound(p.getLocation(), full ? Sound.ENTITY_VILLAGER_CELEBRATE : Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.1f);
        }
        if (full) {
            for (Contracts.Deal d : c.deals) if (key(d).equals(key)) renew(d.offer().idx());
            settle(0);
        }
        m.changed(c);
        m.store().putState("curve", Contracts.encodeCounts(thisWeek));
    }
}
