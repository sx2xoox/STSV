package dev.stsv.economy.factory;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.economy.EconomyStore;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.util.Lang;
import dev.stsv.economy.dock.DockGoods;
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
    int week;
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
        int now = eco.calendar().week();
        if (week != now || board.isEmpty()) roll(now, week != now);
        else if (renamed) save();
    }

    /** A new week's board (newWeek: last week's deliveries become the 곡선). */
    void roll(int newWeek, boolean newWeekStarted) {
        if (newWeekStarted) {
            lastWeek = thisWeek;
            thisWeek = new HashMap<>();
        }
        week = newWeek;
        board = Contracts.board(cs(), spec(), seed, week, lastWeek);
        save();
    }

    private void save() {
        m.store().putState("week", String.valueOf(week));
        m.store().putState("board", Contracts.encodeOffers(board));
        m.store().putState("curve", Contracts.encodeCounts(thisWeek));
        m.store().putState("curve-last", Contracts.encodeCounts(lastWeek));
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
                lore.add(Lang.item(o.urgent() ? "factory.board-deadline-urgent" : "factory.board-deadline", "hours", cs().urgentHours()));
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
        line.editMeta(meta -> meta.displayName(Lang.item("factory.board-mine", "n", c.deals.size(), "max", cs().perPlayer(c.stage))));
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
                        Lang.item(d.full() ? "factory.deal-done" : "factory.deal-how")));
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
        long thisWeekTaken = c.deals.stream().filter(d -> d.week() == week).count();
        if (thisWeekTaken >= cs().perPlayer(c.stage)) {
            p.sendMessage(Lang.msg("factory.deal-max", "max", cs().perPlayer(c.stage)));
            return;
        }
        long raw = m.rawOf(FactorySpec.palletId(o.job(), o.size(), 1));
        long deposit = Contracts.deposit(cs(), o, raw);
        if (deposit > 0 && !core.economy().move(p.getUniqueId(), null, deposit, EconomyStore.Kind.ESCROW, "export_deposit", c.name)) {
            p.sendMessage(Lang.msg("factory.deal-poor", "deposit", EconomyModule.format(deposit)));
            return;
        }
        long weekEnd = eco.calendar().days().next(java.time.DayOfWeek.MONDAY, now());
        long deadline = o.urgent() ? Math.min(weekEnd, now() + cs().urgentHours() * 3_600_000L) : weekEnd;
        c.deals.add(new Contracts.Deal(week, o, deadline, 0, deposit));
        m.changed(c);
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.8f, 1.1f);
        p.sendMessage(Lang.msg("factory.deal-ok", "buyer", o.buyer(), "product", m.productName(o), "pallets", o.pallets(),
                "deposit", EconomyModule.format(deposit), "when", WHEN.format(Instant.ofEpochMilli(deadline))));
    }

    // ------------------------------------------------------------------------------------------ delivery

    /**
     * Pallets were sold at a 수출항 for this owner (the dock paid the spot price, ratio × the export value): each one that a
     * deal of theirs takes is paid its contract price on top (the difference), counted toward the deal, and the 곡선.
     */
    void exported(UUID owner, List<DockGoods.Line> lines, String dock) {
        int[] rest = new int[lines.size()];
        for (int i = 0; i < rest.length; i++) rest[i] = lines.get(i).count();
        // the 1공장's deals first, then the 2번째 공장's (README "회사 · 공장": 2번째 공장)
        for (Company c : new Company[]{m.company(owner), m.second(owner)}) {
            if (c != null && !c.deals.isEmpty()) exported(owner, c, lines, rest, dock);
        }
    }

    /** What a buyer says when their deal is full (factory.yml contracts.thanks, by the first word of the name). */
    private String thanks(String buyer) {
        var y = eco.data("factory.yml");
        String who = buyer.contains(" ") ? buyer.substring(0, buyer.indexOf(' ')) : buyer;
        List<String> lines = y.getStringList("contracts.thanks." + who);
        if (lines.isEmpty()) lines = y.getStringList("contracts.thanks.default");
        if (lines.isEmpty()) return "";
        return lines.get(ThreadLocalRandom.current().nextInt(lines.size())).replace("<", "‹");
    }

    private void exported(UUID owner, Company c, List<DockGoods.Line> lines, int[] rest, String dock) {
        List<String> filled = new ArrayList<>();
        long bonus = 0;
        int counted = 0;
        long now = now();
        for (int li = 0; li < lines.size(); li++) {
            DockGoods.Line l = lines.get(li);
            FactorySpec.Pallet pl = FactorySpec.pallet(l.id());
            if (pl == null) continue;
            int left = rest[li];
            for (int i = 0; i < c.deals.size() && left > 0; i++) {
                Contracts.Deal d = c.deals.get(i);
                if (d.full() || d.deadline() <= now || !d.offer().takes(pl.job(), pl.size(), pl.quality())) continue;
                int n = Math.min(left, d.left());
                if (n >= d.left()) filled.add(d.offer().buyer());
                long raw = m.rawOf(FactorySpec.palletId(pl.job(), pl.size(), 1));
                long unit = Contracts.unitPay(spec(), cs(), d.offer(), c.stage, pl.quality(), raw);
                bonus += Math.max(0, Math.round((unit - l.unit()) * n));
                c.deals.set(i, d.delivered(n));
                thisWeek.merge(d.offer().product(), n, Integer::sum);
                left -= n;
                counted += n;
            }
            rest[li] = left;
        }
        if (counted == 0) return;
        if (bonus > 0) core.economy().move(null, owner, bonus, EconomyStore.Kind.FAUCET, "export_contract", dock + ": " + counted);
        Player p = Bukkit.getPlayer(owner);
        if (p != null) p.sendMessage(Lang.msg("factory.deal-delivered", "n", counted, "bonus", EconomyModule.format(bonus)));
        if (p != null) {
            for (String buyer : filled) {
                p.sendMessage(Lang.mm("factory.deal-thanks", "buyer", buyer, "line", thanks(buyer)));
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_CELEBRATE, 0.8f, 1.1f);
            }
        }
        // filled deals give the deposit back now
        settle(0);
        m.changed(c);
        m.store().putState("curve", Contracts.encodeCounts(thisWeek));
    }
}
