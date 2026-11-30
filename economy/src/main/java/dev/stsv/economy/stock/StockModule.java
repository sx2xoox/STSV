package dev.stsv.economy.stock;

import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.economy.EconomyStore;
import dev.stsv.core.gui.menu.MenuHandler;
import dev.stsv.core.gui.menu.MenuView;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.calendar.DailyListener;
import dev.stsv.economy.calendar.WeeklyListener;
import dev.stsv.economy.event.ActiveEvent;
import dev.stsv.economy.event.EventSpec;
import dev.stsv.economy.job.JobSpec;
import dev.stsv.economy.shop.ShopCatalog;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * 주식: 42 make-believe companies in six industries. Prices move every 10 minutes (own wobble, the
 * industry, a pull back to the company's value, now and then company news), ±20% a day at most. Server
 * activity moves the industries once a day, without the activity of people who hold shares in them (so no
 * one can push their own stock), and events shake them (품귀, 폭락, 풍년, 광산 호황, 실적 발표).
 * Buy and sell by 1 / 10 / 100 shares in /주식, sell 10 minutes after buying, 1% fee (the first buy is
 * free), 30% of a company at most. Dividends every Monday from part of the money destroyed that week;
 * the week's best three investors get the 주식왕 titles. The window draws a candle chart in its title.
 */
public final class StockModule extends EcoModule implements DailyListener, WeeklyListener {

    private StockSpec spec;
    private StockEngine engine;
    private NewsSpec news;
    private StockStore store;
    private final NewsSpec.Writer writer = new NewsSpec.Writer(30);
    private final Random rnd = new Random();
    /** industry -> today's move from activity (a fraction for the whole day) */
    private final Map<String, Double> drift = new HashMap<>();
    private TextDisplay board;
    private Hidden hidden;

    /**
     * A company only some players see (the 숨은 비밀 동방해운): not stored with the others, it only adds a last row to a
     * player's list and opens its own window. Errors in it never break /주식.
     */
    public interface Hidden {
        /** The row to add at the end of this player's list on a tab ("all", "mine" or an industry id), or null for none. */
        ItemStack icon(Player viewer, String tab);

        /** They clicked that row. */
        void open(Player viewer);

        /**
         * The news list (oldest first, MiniMessage) as this viewer is to see it in /주식 뉴스: the same list, or a changed
         * copy for them alone. The stored news is never touched.
         */
        default List<String> news(Player viewer, List<String> lines) {
            return lines;
        }

        /** A company's latest news line in its window, as this viewer is to see it. */
        default String companyNews(Player viewer, String line) {
            return line;
        }

        /** A news line was just broadcast to everyone (it may follow it up for some players). */
        default void broadcast(String line) {}
    }

    /** Sets (or with null, clears) the hidden company. */
    public void hidden(Hidden h) {
        hidden = h;
    }

    public StockModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "eco-stocks";
    }

    @Override
    protected void start() {
        store = new StockStore(core.db());
        store.init();
        load();
        for (String ind : spec.industries().keySet()) drift.put(ind, Double.parseDouble(eco.kv().get("stock.drift." + ind, "0")));
        every(spec.settings().tickMinutes() * 1200L, this::tick);
        every(1200L, this::updateBoard);
        eco.calendar().onDaily(this);
        eco.calendar().onWeekly(this);
        double shock = spec.settings().eventShock();
        // 품귀 · 폭락 name the job of the dock goods they are about (the dock picks them first); an older one named an item
        eco.events().onStart("shortage", e -> {
            if (e.param("item") != null) shock(industryOf(e.param("item")), shock, e);
            else shockJobs(e, shock);
        });
        eco.events().onStart("crash", e -> {
            if (e.param("item") != null) shock(industryOf(e.param("item")), -shock, e);
            else shockJobs(e, -shock);
        });
        eco.events().onStart("harvest", e -> shockJobs(e, shock));
        eco.events().onStart("mining_boom", e -> shockJobs(e, shock));
        eco.onReset(() -> {
            store.reset();
            drift.clear();
            load();
        });
    }

    @Override
    public void reload() {
        load();
    }

    @Override
    protected void stop() {
        if (board != null) board.remove();
    }

    private void load() {
        List<String> problems = new ArrayList<>();
        org.bukkit.configuration.file.YamlConfiguration yaml = eco.dataStrict("stocks.yml");   // null: it does not parse
        StockSpec parsed = yaml == null ? null : StockSpec.parse(yaml, problems);
        news = NewsSpec.parse(eco.data("news.yml"), problems);
        problems.forEach(p -> eco.getLogger().warning("[stocks.yml/news.yml] " + p));
        // a broken or empty stocks.yml must not delist every company (holders would be paid out, delisting is for good):
        // keep what was loaded before, or run on the stored companies with default rules until the file is fixed
        if (!usable(parsed)) {
            eco.getLogger().severe("[stocks.yml] 파일을 읽을 수 없거나 회사가 하나도 없습니다. 회사를 상장폐지하지 않고 "
                    + (spec != null ? "이전 설정을 그대로 씁니다" : "저장된 회사와 기본 규칙으로 운영합니다") + ". 고친 뒤 /관리자 리로드 하세요.");
            if (spec == null) spec = parsed != null ? parsed : StockSpec.parse(new org.bukkit.configuration.file.YamlConfiguration(), new ArrayList<>());
            if (engine == null) engine = new StockEngine(spec);
            return;
        }
        spec = parsed;
        engine = new StockEngine(spec);
        for (StockSpec.Company c : spec.companies().values()) {
            StockStore.Co co = store.create(c.id());
            boolean fresh = co.name == null;
            if (fresh) {
                co.start = co.base = co.price = co.prevClose = co.dayHigh = co.dayLow = c.price();
            }
            if (fresh || !co.overridden("name")) co.name = c.name();
            co.industry = c.industry();
            co.risk = c.risk();
            co.shares = c.shares();
            if (fresh || !co.overridden("volatility")) co.volatility = c.volatility();
            if (fresh || !co.overridden("sensitivity")) co.sensitivity = c.sensitivity();
            if (fresh || !co.overridden("dividend")) co.dividend = c.dividend();
            if (!co.overridden("start")) co.start = c.price();
            store.save(co);
        }
        // a company taken out of stocks.yml (not one an admin listed) is delisted: holders get the price
        for (StockStore.Co co : List.copyOf(store.companies().values())) {
            if (!co.delisted && !co.listed && !spec.companies().containsKey(co.id)) delist(co);
        }
    }

    /** May this stocks.yml replace the running one (and delist the companies it no longer has)? It parsed and lists companies. */
    static boolean usable(StockSpec parsed) {
        return parsed != null && !parsed.companies().isEmpty();
    }

    public StockSpec spec() {
        return spec;
    }

    public StockStore store() {
        return store;
    }

    // ------------------------------------------------------------------------------------------
    // Lookups
    // ------------------------------------------------------------------------------------------

    public List<StockStore.Co> listed() {
        List<StockStore.Co> out = new ArrayList<>();
        for (StockStore.Co c : store.companies().values()) if (!c.delisted) out.add(c);
        out.sort(Comparator.comparingInt((StockStore.Co c) -> industryOrder(c.industry)).thenComparingInt(c -> c.risk).thenComparing(c -> c.id));
        return out;
    }

    private int industryOrder(String id) {
        int i = new ArrayList<>(spec.industries().keySet()).indexOf(id);
        return i < 0 ? 99 : i;
    }

    /** A company by id or Korean name (spaces ignored). */
    public StockStore.Co find(String word) {
        if (word == null) return null;
        String w = word.replace(" ", "");
        for (StockStore.Co c : store.companies().values()) {
            if (!c.delisted && (c.id.equalsIgnoreCase(w) || c.name.replace(" ", "").equals(w))) return c;
        }
        return null;
    }

    /** The industry of a thing sold: by the shop's job of a gathered item, or the job of the machine that makes it. */
    public String industryOf(String item) {
        if (item == null) return null;
        String job = null;
        ShopCatalog.SellEntry e = eco.shop().catalog().sell().get(item);
        if (e != null && e.job() != null) job = e.job();
        if (job == null) {
            String machine = eco.machines().madeOn(item);
            JobSpec.Job j = machine == null ? null : eco.jobs().spec().ofMachine(machine);
            job = j == null ? null : j.id();
        }
        if (job == null) return null;
        for (StockSpec.Industry i : spec.industries().values()) if (job.equals(i.job())) return i.id();
        return null;
    }

    private boolean holdsIndustry(UUID player, String industry) {
        for (StockStore.Hold h : store.holdings(player).values()) {
            StockStore.Co c = store.company(h.company);
            if (c != null && h.shares > 0 && industry.equals(c.industry)) return true;
        }
        return false;
    }

    /** Shop sales and request deliveries count for their industry, unless the seller holds shares in it. */
    public void recordSale(UUID seller, String item, double value) {
        String ind = industryOf(item);
        if (ind == null || value <= 0 || holdsIndustry(seller, ind)) return;
        store.addActivity(eco.calendar().day(), ind, value);
    }

    public double value(UUID player) {
        double v = 0;
        for (StockStore.Hold h : store.holdings(player).values()) {
            StockStore.Co c = store.company(h.company);
            if (c != null) v += h.shares * c.price;
        }
        return v;
    }

    private static String stars(int risk) {
        return "★".repeat(risk) + "☆".repeat(3 - risk);
    }

    static String money(double v) {
        return EconomyModule.format(Math.round(v));
    }

    private static String pct(double v) {
        return String.format(Locale.ROOT, "%.1f", Math.abs(v));
    }

    private String changeText(double pctValue) {
        if (Math.abs(pctValue) < 0.05) return Lang.raw("stock.flat");
        return Lang.raw(pctValue > 0 ? "stock.up" : "stock.down", "pct", pct(pctValue));
    }

    private StockSpec.Industry industry(StockStore.Co c) {
        return spec.industries().get(c.industry);
    }

    // ------------------------------------------------------------------------------------------
    // Price moves
    // ------------------------------------------------------------------------------------------

    private static final long TEN_MINUTES = 600_000L;

    private long hourStart() {
        return now() / 3_600_000L * 3_600_000L;
    }

    private void record(StockStore.Co c) {
        c.dayHigh = Math.max(c.dayHigh, c.price);
        c.dayLow = Math.min(c.dayLow, c.price);
        store.candle(c.id, 'm', now() / TEN_MINUTES * TEN_MINUTES, c.price, 48, TEN_MINUTES);   // 16 shown + 19 for the 20-candle average
        store.candle(c.id, 'h', hourStart(), c.price, 72, 0);
        store.candle(c.id, 'd', eco.calendar().day(), c.price, 60, 0);
        int at = StockSpec.atLimit(c.price, c.prevClose, spec.settings().limit());
        if (at != 0 && c.limitShown != at) {
            c.limitShown = at;
            Bukkit.broadcast(Lang.msg(at > 0 ? "stock.limit-up" : "stock.limit-down", "company", c.name, "price", money(c.price),
                    "pct", pct(spec.settings().limit() * 100)));
            limitFeedback(c, at > 0);
        }
        store.save(c);
    }

    /** A limit move: everyone holding it hears it (a bright chime up, a low thud down) and sees it on screen. */
    private void limitFeedback(StockStore.Co c, boolean up) {
        for (StockStore.Hold h : store.holders(c.id)) {
            Player p = Bukkit.getPlayer(h.player);
            if (p == null) continue;
            HudModule.flash(p, Lang.mm(up ? "stock.flash-limit-up" : "stock.flash-limit-down", "company", c.name));
            if (up) {
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.6f);
            } else {
                p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.4f, 0.6f);
            }
        }
    }


    /** When the next 실적 발표 comes (stocks.yml earnings-days apart; 0 = off). */
    public long nextEarnings() {
        return spec.settings().earningsDays() <= 0 ? 0 : eco.kv().getLong(EARNINGS_NEXT, 0);
    }

    private static final String EARNINGS_NEXT = "stock.earnings-next";

    /** 실적 발표 on its own schedule (it used to be an event of the chain): every earnings-days, at a tick. */
    private void earningsClock() {
        double days = spec.settings().earningsDays();
        if (days <= 0) return;
        long next = eco.kv().getLong(EARNINGS_NEXT, 0);
        long every = (long) (days * 86_400_000L);
        if (next <= 0) {
            eco.kv().set(EARNINGS_NEXT, now() + every);
            return;
        }
        if (now() < next) return;
        eco.kv().set(EARNINGS_NEXT, now() + every);
        earnings();
    }

    private void tick() {
        earningsClock();
        List<StockStore.Co> l = listed();
        List<StockEngine.Event> events = engine.tick(l, drift, rnd);
        for (StockStore.Co c : l) if (!c.halted) record(c);
        for (StockEngine.Event e : events) {
            switch (e.kind()) {
                case NEWS -> publish(e.company(), e.pct(), null, false);
                case CRASH, REBOUND -> publish(e.company(), e.pct(), marketCause(e.kind() == StockEngine.Kind.REBOUND), false);
                default -> { }
            }
        }
        alerts();
    }

    /** A crash or a rebound has its own reasons (news.yml market), else the industry's. */
    private String marketCause(boolean up) {
        List<String> l = news.market().getOrDefault(up, List.of());
        return l.isEmpty() ? null : l.get(rnd.nextInt(l.size()));
    }

    /** A company news: the tier's size (or the given move), a line in chat and in /주식 뉴스. */
    public void news(StockStore.Co c, Double pctWanted, String cause) {
        double want = pctWanted != null ? pctWanted : engine.newsSize(c.risk, false, rnd);
        double moved = engine.news(c, want, rnd);
        record(c);
        publish(c, moved, cause, false);
        alerts();
    }

    /** Writes, stores and sends the line of a move that already happened (holders get it marked, with a sound). */
    private void publish(StockStore.Co c, double moved, String cause, boolean earnings) {
        String line = writer.line(news, c.id, c.name, c.industry, moved, cause, rnd);
        store.addNews(now(), c.id, line, c.price, moved);
        Component msg = earnings ? Lang.mm("stock.earnings-line", "line", line) : Lang.msg("stock.news", "line", line);
        Bukkit.getConsoleSender().sendMessage(msg);
        for (Player p : Bukkit.getOnlinePlayers()) {
            StockStore.Hold h = store.holdings(p.getUniqueId()).get(c.id);
            if (h == null || h.shares <= 0) {
                p.sendMessage(msg);
                continue;
            }
            p.sendMessage(Lang.msg(earnings ? "stock.earnings-line-mine" : "stock.news-mine", "line", line));
            if (Math.abs(moved) >= 5 && !eco.kv().has("stock.mute." + p.getUniqueId())) {
                p.playSound(p.getLocation(), moved > 0 ? Sound.BLOCK_NOTE_BLOCK_BELL : Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, moved > 0 ? 1.4f : 0.6f);
            }
        }
        broadcastHidden(line);
    }

    /** 실적 발표: one industry, every company moves on its own, a little more than news (now and then a 어닝 쇼크/서프라이즈). */
    private void earnings() {
        List<String> inds = new ArrayList<>(spec.industries().keySet());
        if (inds.isEmpty()) return;
        String ind = inds.get(rnd.nextInt(inds.size()));
        StockSpec.Industry i = spec.industries().get(ind);
        Bukkit.broadcast(Lang.msg("stock.earnings", "color", i.color(), "industry", i.name()));
        for (StockEngine.Event e : engine.earnings(listed(), ind, rnd)) {
            record(e.company());
            publish(e.company(), e.pct(), null, true);
        }
        alerts();
    }

    /** An event moves an industry: every company by the shock times its sensitivity, half of it lasting. */
    private void shock(String industry, double amount, ActiveEvent e) {
        if (industry == null) return;
        for (StockStore.Co c : listed()) {
            if (c.industry.equals(industry) && !c.halted) {
                engine.jump(c, (Math.exp(amount * c.sensitivity) - 1) * 100, 0.5);
                record(c);
            }
        }
        StockSpec.Industry i = spec.industries().get(industry);
        if (i != null) Bukkit.broadcast(Lang.msg(amount > 0 ? "stock.event-up" : "stock.event-down", "color", i.color(), "industry", i.name(),
                "event", eco.events().name(e.type())));
        alerts();
    }

    private void shockJobs(ActiveEvent e, double amount) {
        for (String job : EventSpec.list(e.param("jobs"))) {
            for (StockSpec.Industry i : spec.industries().values()) if (job.equals(i.job())) shock(i.id(), amount, e);
        }
    }

    private void alerts() {
        List<Double> thresholds = spec.settings().alerts();
        for (UUID u : List.copyOf(store.investors())) {
            for (StockStore.Hold h : store.holdings(u).values()) {
                StockStore.Co c = store.company(h.company);
                if (c == null || h.shares <= 0) continue;
                int band = StockSpec.band(h.shares * c.price, h.cost, thresholds);
                if (band == h.band) continue;
                boolean further = Math.abs(band) > Math.abs(h.band);
                h.band = band;
                store.save(h);
                Player p = Bukkit.getPlayer(u);
                if (p == null || !further || eco.kv().has("stock.mute." + u)) continue;
                double ch = (h.shares * c.price / h.cost - 1) * 100;
                p.sendMessage(Lang.msg(ch >= 0 ? "stock.alert-up" : "stock.alert-down", "company", c.name, "pct", pct(ch),
                        "value", money(h.shares * c.price), "profit", money(Math.abs(h.shares * c.price - h.cost)), "today", changeText(c.dayChange())));
                HudModule.flash(p, Lang.mm(ch >= 0 ? "stock.flash-alert-up" : "stock.flash-alert-down", "company", c.name, "pct", pct(ch)));
                p.playSound(p.getLocation(), ch >= 0 ? Sound.BLOCK_NOTE_BLOCK_PLING : Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.5f, ch >= 0 ? 1.5f : 0.8f);
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Days and weeks
    // ------------------------------------------------------------------------------------------

    @Override
    public void newDay(int day, long dayStart) {
        for (StockStore.Co c : store.companies().values()) {
            StockEngine.newDay(c);
            store.save(c);
        }
        StockSpec.Settings s = spec.settings();
        Map<String, Double> yesterday = store.activity(day - 1);
        for (String ind : spec.industries().keySet()) {
            double sum = 0;
            int n = 0;
            for (int d = day - 8; d <= day - 2; d++) {
                if (d < 1) continue;
                sum += store.activity(d).getOrDefault(ind, 0.0);
                n++;
            }
            double move = n == 0 ? 0 : StockSpec.activityMove(yesterday.getOrDefault(ind, 0.0), sum / n, s.activityScale(), s.activityCap());
            drift.put(ind, move);
            eco.kv().set("stock.drift." + ind, move);
        }
    }

    @Override
    public void newWeek(int week, long weekStart) {
        // 주식왕: the week that ended, among people who put at least min-invested in
        List<Map.Entry<UUID, Double>> profits = new ArrayList<>();
        for (StockStore.Week w : store.weeks().values()) {
            if (w.week != week - 1 || w.invested < spec.settings().minInvested()) continue;
            profits.add(Map.entry(w.player, value(w.player) + w.flow - w.startValue));
        }
        profits.sort(Map.Entry.<UUID, Double>comparingByValue().reversed());
        for (int i = 0; i < Math.min(3, profits.size()); i++) {
            Map.Entry<UUID, Double> e = profits.get(i);
            if (e.getValue() <= 0) break;
            core.profiles().grantTitle(e.getKey(), "economy:stock_king_" + (i + 1));
            Bukkit.broadcast(Lang.msg("stock.king", "rank", i + 1, "player", Players.name(e.getKey()), "profit", money(e.getValue())));
        }
        // the new week starts from what everyone holds now
        for (UUID u : List.copyOf(store.investors())) {
            StockStore.Week w = store.week(u, week);
            w.startValue = value(u);
            w.invested = w.startValue;
            store.save(w);
        }
        // dividends: part of the money destroyed last week goes back to shareholders. Only real sinks count (taxes,
        // fees, shop sales): money put in a land 금고 or in shares is ESCROW (held, it comes back), not destroyed
        core.economy().store().stats(weekStart - 7L * 86_400_000L).thenAccept(st -> sync(() -> payDividends(st.sink() * spec.settings().dividendShare())));
    }

    private void payDividends(double pool) {
        int day = eco.calendar().day();
        Map<String, Double> activity = new HashMap<>();
        for (int d = day - 7; d < day; d++) {
            if (d < 1) continue;
            store.activity(d).forEach((k, v) -> activity.merge(k, v, Double::sum));
        }
        Map<String, StockSpec.Company> companies = new LinkedHashMap<>();
        Map<String, Double> prices = new HashMap<>();
        for (StockStore.Co c : listed()) {
            companies.put(c.id, new StockSpec.Company(c.id, c.name, c.industry, c.risk, c.shares, c.start, c.volatility, c.sensitivity, c.dividend));
            prices.put(c.id, c.price);
        }
        Map<String, Double> perShare = StockSpec.dividends(pool, activity, companies, prices);
        // remembered for the windows: "지난번 1주당 ..."
        for (StockStore.Co c : listed()) if (c.dividend > 0) eco.kv().set("stock.div." + c.id, perShare.getOrDefault(c.id, 0.0));
        long total = 0;
        for (UUID u : List.copyOf(store.investors())) {
            double amount = 0;
            for (StockStore.Hold h : store.holdings(u).values()) amount += h.shares * perShare.getOrDefault(h.company, 0.0);
            long paid = (long) Math.floor(amount);
            if (paid <= 0) continue;
            core.economy().move(null, u, paid, EconomyStore.Kind.FAUCET, "stock_dividend", null);
            total += paid;
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.sendMessage(Lang.msg("stock.dividend-you", "amount", money(paid)));
            else eco.kv().set(OFF_DIV + u, eco.kv().getLong(OFF_DIV + u, 0) + paid);   // told when they come back
        }
        if (total > 0) Bukkit.broadcast(Lang.msg("stock.dividend", "amount", money(total)));
    }

    // ------------------------------------------------------------------------------------------
    // Buying and selling
    // ------------------------------------------------------------------------------------------

    private boolean feeFree() {
        return eco.events().isActive("fee_free");
    }

    /** Returns null on success, else the message key of the refusal; params get filled for the message. */
    public String buy(Player p, StockStore.Co c, long qty, Map<String, Object> params) {
        if (c == null || c.delisted) return "stock.no-such";
        if (c.halted) return "stock.halted";
        if (qty <= 0) return "stock.bad-amount";
        UUID u = p.getUniqueId();
        StockStore.Hold h = store.hold(u, c.id);
        long cap = (long) Math.floor(c.shares * spec.settings().holdingCap());
        if (h.shares + qty > cap) {
            params.put("max", Math.max(0, cap - h.shares));
            return "stock.cap";
        }
        long free = c.shares - store.held(c.id);
        if (qty > free) {
            params.put("max", Math.max(0, free));
            return "stock.sold-out";
        }
        double cost = c.price * qty;
        boolean first = !eco.kv().has("stock.first." + u);
        long fee = first || feeFree() ? 0 : (long) Math.ceil(cost * spec.settings().fee());
        long principal = (long) Math.ceil(cost);
        long total = principal + fee;
        params.put("cost", money(total));
        // the price is held in the shares (ESCROW: it comes back when they are sold), only the fee is destroyed (SINK)
        if (!core.economy().has(u, total)) return "stock.not-enough";
        if (!core.economy().move(u, null, principal, EconomyStore.Kind.ESCROW, "stock_buy", c.name + " x" + qty)) return "stock.not-enough";
        if (fee > 0) core.economy().withdraw(u, fee, "stock_fee");
        long nowMs = now();
        h.shares += qty;
        h.cost += cost;
        h.locked = nowMs < h.lockUntil ? h.locked + qty : qty;
        h.lockUntil = nowMs + spec.settings().sellWaitMinutes() * 60_000L;
        h.band = StockSpec.band(h.shares * c.price, h.cost, spec.settings().alerts());
        store.save(h);
        c.boughtToday += qty;
        c.traded += qty;
        store.save(c);
        StockStore.Week w = store.week(u, eco.calendar().week());
        w.flow -= total;
        w.invested += total;
        store.save(w);
        if (first) {
            eco.kv().set("stock.first." + u, 1);
            params.put("first", true);
        }
        params.put("fee", money(fee));
        params.put("avg", money(h.cost / h.shares));
        params.put("have", String.format("%,d", h.shares));
        return null;
    }

    public String sell(Player p, StockStore.Co c, long qty, Map<String, Object> params) {
        if (c == null) return "stock.no-such";
        if (c.halted) return "stock.halted";
        UUID u = p.getUniqueId();
        StockStore.Hold h = store.holdings(u).get(c.id);
        if (h == null || h.shares <= 0) return "stock.none";
        long nowMs = now();
        long sellable = h.sellable(nowMs);
        if (sellable <= 0) {
            params.put("left", Math.max(1, (h.lockUntil - nowMs + 59_999) / 60_000));
            return "stock.locked";
        }
        qty = Math.min(qty, sellable);
        if (qty <= 0) return "stock.bad-amount";
        double gross = c.price * qty;
        long fee = feeFree() ? 0 : (long) Math.ceil(gross * spec.settings().fee());
        long whole = (long) Math.floor(gross);
        long net = Math.max(0, whole - fee);
        double basis = h.cost * qty / h.shares;
        // the shares' worth comes back out of the market (ESCROW); the fee taken from it is destroyed (SINK)
        core.economy().move(null, u, whole, EconomyStore.Kind.ESCROW, "stock_sell", c.name + " x" + qty);
        if (whole - net > 0) core.economy().withdraw(u, whole - net, "stock_fee");
        h.cost -= basis;
        h.shares -= qty;
        h.locked = Math.min(h.locked, h.shares);
        store.save(h);
        c.traded += qty;
        store.save(c);
        StockStore.Week w = store.week(u, eco.calendar().week());
        w.flow += net;
        store.save(w);
        params.put("count", qty);
        params.put("amount", money(net));
        params.put("fee", money(fee));
        params.put("profit", money(Math.abs(net - basis)));
        params.put("sign", net - basis >= 0 ? "+" : "-");
        params.put("pl", plText(net, basis));
        params.put("gain", net - basis);
        return null;
    }

    /** A trade worth less than this (G) is not counted in stock_trades. */
    static final long COUNTED_TRADE_MIN = 500;

    private void trade(Player p, StockStore.Co c, boolean buying, long qty) {
        Map<String, Object> params = new HashMap<>();
        String refused = buying ? buy(p, c, qty, params) : sell(p, c, qty, params);
        // a trade counts for the 주식 missions and achievements only from COUNTED_TRADE_MIN: not one share bought and sold 1,000 times
        long done = ((Number) params.getOrDefault("count", qty)).longValue();
        if (refused == null && c != null && c.price * done >= COUNTED_TRADE_MIN) core.profiles().add(p.getUniqueId(), "stock_trades", 1);
        params.put("company", c == null ? "-" : c.name);
        params.put("count", params.getOrDefault("count", qty));
        List<Object> flat = new ArrayList<>();
        params.forEach((k, v) -> {
            flat.add(k);
            flat.add(v);
        });
        if (refused != null) {
            HudModule.flash(p, Lang.mm(refused, flat.toArray()));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.7f);
            return;
        }
        p.sendMessage(Lang.msg(buying ? (params.containsKey("first") ? "stock.bought-first" : "stock.bought") : "stock.sold", flat.toArray()));
        // a buy chimes; a sale sounds like what it made: coins for a gain, a dull note for a loss
        if (buying) {
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.6f, 1.3f);
            HudModule.flash(p, Lang.mm("stock.flash-bought", flat.toArray()));
        } else {
            double gain = ((Number) params.getOrDefault("gain", 0.0)).doubleValue();
            p.playSound(p.getLocation(), gain >= 0 ? Sound.ENTITY_EXPERIENCE_ORB_PICKUP : Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, gain >= 0 ? 1.3f : 0.7f);
            if (gain >= 0) p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.3f, 1.8f);
            HudModule.flash(p, Lang.mm("stock.flash-sold", flat.toArray()));
        }
    }

    // ------------------------------------------------------------------------------------------
    // Admin
    // ------------------------------------------------------------------------------------------

    public String list(String name, String industry, long shares, double price) {
        if (!spec.industries().containsKey(industry)) {
            for (StockSpec.Industry i : spec.industries().values()) if (i.name().equals(industry)) industry = i.id();
        }
        if (!spec.industries().containsKey(industry)) return "없는 산업: " + industry;
        if (find(name) != null) return "이미 있는 회사: " + name;
        String id = "c" + Long.toString(now(), 36);
        StockStore.Co c = store.create(id);
        c.name = name;
        c.industry = industry;
        c.risk = price >= 1000 ? 1 : price >= 250 ? 2 : 3;
        c.shares = shares;
        c.start = c.base = c.price = c.prevClose = c.dayHigh = c.dayLow = price;
        c.volatility = spec.settings().tier(c.risk).volatility();
        c.sensitivity = 1;
        c.dividend = spec.settings().tier(c.risk).dividend();
        c.listed = true;
        record(c);
        Bukkit.broadcast(Lang.msg("stock.listed", "company", name, "industry", spec.industries().get(industry).name(), "price", money(price)));
        return null;
    }

    /** Delists a company: every holder gets the current price for their shares. */
    public void delist(StockStore.Co c) {
        for (StockStore.Hold h : store.holders(c.id)) {
            long pay = (long) Math.floor(h.shares * c.price);
            if (pay > 0) core.economy().move(null, h.player, pay, EconomyStore.Kind.ESCROW, "stock_delist", c.name);
            h.shares = 0;
            store.save(h);
        }
        c.delisted = true;
        store.save(c);
        if (c.name != null) Bukkit.broadcast(Lang.msg("stock.delisted", "company", c.name, "price", money(c.price)));
    }

    public void setPrice(StockStore.Co c, double price) {
        c.price = Math.max(1, price);
        c.base = c.price;
        c.trend = 0;
        c.dayHigh = Math.max(c.dayHigh, c.price);
        c.dayLow = Math.min(c.dayLow, c.price);
        record(c);
        alerts();
    }

    public void halt(StockStore.Co c, boolean on) {
        c.halted = on;
        store.save(c);
        Bukkit.broadcast(Lang.msg(on ? "stock.halted-notice" : "stock.resumed-notice", "company", c.name));
    }

    /** "volatility" (변동성), "sensitivity" (민감도), "dividend" (배당). */
    public boolean personality(StockStore.Co c, String field, double v) {
        switch (field) {
            case "volatility" -> c.volatility = Math.max(0, v);
            case "sensitivity" -> c.sensitivity = v;
            case "dividend" -> c.dividend = Math.max(0, v);
            default -> {
                return false;
            }
        }
        c.override(field);
        store.save(c);
        return true;
    }

    /** Admin: n price moves now (one is 10 minutes of the game's time); returns the biggest movers, as text. */
    public List<String> forceTicks(int n) {
        Map<String, Double> before = new HashMap<>();
        for (StockStore.Co c : listed()) before.put(c.id, c.price);
        for (int i = 0; i < Math.max(1, n); i++) tick();
        List<StockStore.Co> l = new ArrayList<>(listed());
        l.sort(Comparator.comparingDouble((StockStore.Co c) -> c.price / before.getOrDefault(c.id, c.price)));
        List<String> out = new ArrayList<>();
        for (StockStore.Co c : List.of(l.getLast(), l.getFirst())) {
            double b = before.getOrDefault(c.id, c.price);
            out.add(c.name + " " + money(b) + " → " + money(c.price) + " " + changeText((c.price / b - 1) * 100));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Chat: /주식 <회사>, /주식 뉴스
    // ------------------------------------------------------------------------------------------

    public void quote(Player p, StockStore.Co c) {
        StockSpec.Industry i = industry(c);
        double[] range = range24(c);
        p.sendMessage(Lang.msg("stock.quote", "company", c.name, "color", i == null ? "white" : i.color(), "industry", i == null ? "-" : i.name(),
                "stars", stars(c.risk), "price", money(c.price), "change", changeText(c.dayChange()), "low", money(range[0]), "high", money(range[1])));
        p.sendMessage(Lang.msg("stock.quote-detail", details(c)));
        StockStore.Hold h = store.holdings(p.getUniqueId()).get(c.id);
        if (h != null && h.shares > 0) p.sendMessage(Lang.msg("stock.quote-mine", mine(h, c)));
    }

    /** The lowest and highest price of the last 24 hours, from the same hourly candles the 24-hour chart draws. */
    private double[] range24(StockStore.Co c) {
        List<StockStore.Candle> l = store.hourly(c.id);
        if (l.size() > 24) l = l.subList(l.size() - 24, l.size());
        double lo = c.price, hi = c.price;
        for (StockStore.Candle k : l) {
            lo = Math.min(lo, k.low());
            hi = Math.max(hi, k.high());
        }
        return new double[]{lo, hi};
    }

    /** Days the period high and low look back (the day candles kept). */
    static final int PERIOD_DAYS = 60;

    /**
     * Placeholders of a company's details: 시가총액, PER with 쌈/적정/비쌈, the period's high and low, 거래량 today and
     * yesterday, dividend yield.
     */
    private Object[] details(StockStore.Co c) {
        double per = engine.per(c), fair = spec.settings().tier(c.risk).per();
        double[] period = StockInfo.periodRange(store.daily(c.id), eco.calendar().day(), PERIOD_DAYS, c.price);
        Double div = c.dividend > 0 ? lastDividend(c) : null;
        return new Object[]{"cap", StockInfo.korean(StockInfo.marketCap(c)), "per", String.format(Locale.ROOT, "%.1f", per),
                "per_label", Lang.raw("stock.per." + StockInfo.perLabel(per, fair)), "fair", String.format(Locale.ROOT, "%.0f", fair),
                "plow", money(period[0]), "phigh", money(period[1]), "days", PERIOD_DAYS,
                "volume", String.format("%,d", c.traded), "volume_prev", String.format("%,d", c.tradedPrev),
                "yield", div == null ? "-" : String.format(Locale.ROOT, "%.1f%%", StockInfo.yieldPct(div, c.price))};
    }

    /** Placeholders of a holding: count, value, 평균 단가, profit with its sign, colour (Korean: gain red, loss blue), percent. */
    private Object[] mine(StockStore.Hold h, StockStore.Co c) {
        double v = h.shares * c.price, gain = v - h.cost, pct = StockInfo.returnPct(v, h.cost);
        boolean flat = Math.abs(pct) < 0.05 && Math.abs(gain) < 0.5;
        String colour = flat ? "gray" : gain > 0 ? "#ff5f57" : "#4d9bff";
        String sign = flat ? "" : gain > 0 ? "+" : "-";
        return new Object[]{"count", String.format("%,d", h.shares), "value", money(v), "color", colour,
                "profit", sign + money(Math.abs(gain)), "pct", sign + pct(pct), "avg", money(StockInfo.average(h)), "today", changeText(c.dayChange())};
    }

    /** "+9,102 G (+0.3%)" in red, a loss in blue, nothing in grey. */
    private String plText(double value, double cost) {
        double gain = value - cost, pct = StockInfo.returnPct(value, cost);
        boolean flat = Math.abs(pct) < 0.05 && Math.abs(gain) < 0.5;
        String sign = flat ? "" : gain > 0 ? "+" : "-";
        return "<" + (flat ? "gray" : gain > 0 ? "#ff5f57" : "#4d9bff") + ">" + sign + money(Math.abs(gain)) + " (" + sign + pct(pct) + "%)";
    }

    /** The dividend per share paid last Monday, or null before the first one. */
    private Double lastDividend(StockStore.Co c) {
        String v = eco.kv().get("stock.div." + c.id);
        try {
            return v == null ? null : Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A small amount with cents (dividends per share are often under 1 G). */
    private static String amountFine(double v) {
        return v >= 100 ? money(v) : Lang.raw("stock.amount-fine", "amount", String.format(Locale.ROOT, "%,.2f", v));
    }

    /** When and how much: every Monday 05:00, last time per share (or none, or not yet). */
    private String dividendLine(StockStore.Co c) {
        if (c.dividend <= 0) return Lang.raw("stock.dividend-no");
        Double per = lastDividend(c);
        return per == null ? Lang.raw("stock.dividend-soon") : Lang.raw("stock.dividend-yes", "per", amountFine(per));
    }

    /** What a holding got last time (an estimate for the next Monday). */
    private String myDividend(StockStore.Co c, long shares) {
        if (c.dividend <= 0) return Lang.raw("stock.my-dividend-none");
        Double per = lastDividend(c);
        return per == null ? Lang.raw("stock.my-dividend-soon") : Lang.raw("stock.my-dividend", "amount", amountFine(per * shares));
    }

    public void showNews(Player p) {
        showNews(p, viewNews(p, recentNews()));
    }

    /** Sends these news lines (oldest first) as the news list, each with how its price went since (when it is a stored one). */
    public void showNews(Player p, List<String> lines) {
        if (lines.isEmpty()) {
            p.sendMessage(Lang.msg("stock.no-news"));
            return;
        }
        p.sendMessage(Lang.msg("stock.news-header"));
        for (String line : lines) {
            String reaction = reaction(stored(line));
            p.sendMessage(Lang.mm("stock.news-line", "line", reaction.isEmpty() ? line : line + " " + reaction));
        }
    }

    /** The stored news of this line (the latest one), or null for a line the hidden company made up. */
    private StockStore.News stored(String line) {
        List<StockStore.News> l = store.news();
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).line().equals(line)) return l.get(i);
        return null;
    }

    /** "→ 지금 1,234 G ▲3.1%": how the price went since the news; empty for an old or unknown one. */
    private String reaction(StockStore.News n) {
        if (n == null) return "";
        StockStore.Co c = store.company(n.company());
        if (c == null) return "";
        double since = StockInfo.sinceNews(n, c.price);
        if (Double.isNaN(since)) return "";
        return Lang.raw("stock.news-since", "price", money(c.price), "change", changeText(since));
    }

    /** The last 10 news lines, oldest first, as stored. */
    public List<String> recentNews() {
        List<StockStore.News> l = store.news();
        List<String> out = new ArrayList<>();
        for (StockStore.News n : l.subList(Math.max(0, l.size() - 10), l.size())) out.add(n.line());
        return out;
    }

    /** The news list as this player sees it (the hidden company may change their copy; its errors never break /주식). */
    private List<String> viewNews(Player p, List<String> lines) {
        if (hidden == null) return lines;
        try {
            List<String> out = hidden.news(p, List.copyOf(lines));
            return out == null ? lines : out;
        } catch (RuntimeException e) {
            eco.getLogger().log(java.util.logging.Level.WARNING, "숨은 회사 뉴스 오류", e);
            return lines;
        }
    }

    private String viewCompanyNews(Player p, String line) {
        if (hidden == null) return line;
        try {
            String out = hidden.companyNews(p, line);
            return out == null ? line : out;
        } catch (RuntimeException e) {
            eco.getLogger().log(java.util.logging.Level.WARNING, "숨은 회사 뉴스 오류", e);
            return line;
        }
    }

    private void broadcastHidden(String line) {
        if (hidden == null) return;
        try {
            hidden.broadcast(line);
        } catch (RuntimeException e) {
            eco.getLogger().log(java.util.logging.Level.WARNING, "숨은 회사 뉴스 오류", e);
        }
    }

    public void toggleAlerts(Player p) {
        String k = "stock.mute." + p.getUniqueId();
        boolean muted = eco.kv().has(k);
        if (muted) eco.kv().remove(k);
        else eco.kv().set(k, 1);
        p.sendMessage(Lang.msg(muted ? "stock.alerts-on" : "stock.alerts-off"));
    }

    // ------------------------------------------------------------------------------------------
    // Coming back: what the market did while they were away
    // ------------------------------------------------------------------------------------------

    private static final String SEEN_AT = "stock.seen.", SEEN_VALUE = "stock.seenval.", OFF_DIV = "stock.offdiv.";

    @org.bukkit.event.EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        if (store == null || store.holdings(u).isEmpty()) return;
        eco.kv().set(SEEN_AT + u, now());
        eco.kv().set(SEEN_VALUE + u, Math.round(value(u)));
    }

    @org.bukkit.event.EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(eco, () -> {
            if (p.isOnline()) welcomeBack(p);
        }, 80L);
    }

    /** A short summary for a returning investor: value then and now, dividends paid meanwhile, news of what they hold. */
    private void welcomeBack(Player p) {
        if (store == null || spec == null) return;
        UUID u = p.getUniqueId();
        long div = eco.kv().getLong(OFF_DIV + u, 0);
        if (div > 0) eco.kv().remove(OFF_DIV + u);
        Map<String, StockStore.Hold> mine = store.holdings(u);
        long seen = eco.kv().getLong(SEEN_AT + u, 0);
        if (mine.isEmpty() && div <= 0) return;
        List<StockStore.News> held = new ArrayList<>();
        for (StockStore.News n : store.news()) {
            StockStore.Hold h = mine.get(n.company());
            if (seen > 0 && n.at() > seen && h != null && h.shares > 0) held.add(n);
        }
        double then = eco.kv().getLong(SEEN_VALUE + u, -1), now = value(u);
        boolean moved = seen > 0 && then > 0 && !mine.isEmpty();
        if (!moved && div <= 0 && held.isEmpty()) return;
        p.sendMessage(Lang.msg("stock.back-header"));
        if (moved) p.sendMessage(Lang.mm("stock.back-value", "then", money(then), "now", money(now), "pl", plText(now, then)));
        if (div > 0) p.sendMessage(Lang.mm("stock.back-dividend", "amount", money(div)));
        for (StockStore.News n : held.subList(Math.max(0, held.size() - 3), held.size())) {
            String r = reaction(n);
            p.sendMessage(Lang.mm("stock.news-line", "line", r.isEmpty() ? n.line() : n.line() + " " + r));
        }
        if (held.size() > 3) p.sendMessage(Lang.mm("stock.back-more", "count", held.size() - 3));
        eco.kv().set(SEEN_AT + u, now());
        eco.kv().set(SEEN_VALUE + u, Math.round(now));
    }

    // ------------------------------------------------------------------------------------------
    // The windows
    // ------------------------------------------------------------------------------------------

    public void open(Player p) {
        String k = "stock.intro." + p.getUniqueId();
        if (!eco.kv().has(k)) {
            eco.kv().set(k, 1);
            Lang.items("stock.intro").forEach(p::sendMessage);
        }
        // someone who holds shares starts on 내 주식
        boolean holds = store.holdings(p.getUniqueId()).values().stream().anyMatch(h -> h.shares > 0);
        core.menus().open(p, "economy:stocks", new ListMenu(holds ? "mine" : "all", "industry"));
    }

    public void openCompany(Player p, StockStore.Co c, String period) {
        openCompany(p, c, period, "all", "industry");
    }

    private void openCompany(Player p, StockStore.Co c, String period, String tab, String sort) {
        core.menus().open(p, "economy:stock", new CompanyMenu(c.id, period, tab, sort));
    }

    private ItemStack companyIcon(StockStore.Co c, UUID viewer) {
        StockSpec.Industry i = industry(c);
        ItemStack it = logo(c);
        double[] range = range24(c);
        List<Component> lore = new ArrayList<>(Lang.items("stock.icon-lore", "color", i == null ? "white" : i.color(), "industry", i == null ? "-" : i.name(),
                "risk", Lang.raw("stock.risk." + c.risk), "price", money(c.price), "change", changeText(c.dayChange()),
                "low", money(range[0]), "high", money(range[1]), "dividend", dividendLine(c)));
        lore.addAll(Lang.items("stock.icon-detail", details(c)));
        StockStore.Hold h = store.holdings(viewer).get(c.id);
        if (h != null && h.shares > 0) {
            lore.addAll(Lang.items("stock.icon-mine", mine(h, c)));
            lore.add(Text.item(myDividend(c, h.shares)));
        }
        if (c.halted) lore.add(Lang.item("stock.icon-halted"));
        lore.add(Lang.item("stock.icon-click"));
        it.editMeta(meta -> {
            meta.itemName(Text.item("<white>" + c.name + " " + changeText(c.dayChange())));
            meta.lore(lore);
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.values());
        });
        return it;
    }

    /** Its own logo (economy_logos.py); a company an admin listed later shows its industry's item. */
    private ItemStack logo(StockStore.Co c) {
        if (spec.companies().containsKey(c.id)) {
            ItemStack it = new ItemStack(Material.PAPER);
            it.editMeta(meta -> meta.setItemModel(new org.bukkit.NamespacedKey("economy", "gui/logo_" + c.id)));
            return it;
        }
        StockSpec.Industry i = industry(c);
        return Items.create(i == null ? "minecraft:paper" : i.icon(), 1).orElse(new ItemStack(Material.PAPER));
    }

    /** The list orders, in the order the sort button goes through them, with their icons. */
    private static final List<String> SORTS = List.of("industry", "up", "down", "popular");
    private static final Map<String, String> SORT_ICONS = Map.of("industry", "gui/refresh", "up", "gui/rise", "down", "gui/fall", "popular", "gui/trophy");

    private final class ListMenu implements MenuHandler {
        private final String tab;
        private final String sort;
        private List<StockStore.Co> shown = List.of();
        /** The hidden company's row is last in the list. */
        private boolean extra;

        ListMenu(String tab, String sort) {
            this.tab = tab;
            this.sort = sort;
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            UUID u = v.player().getUniqueId();
            double value = value(u), cost = 0;
            for (StockStore.Hold h : store.holdings(u).values()) cost += h.cost;
            StockSpec.Industry i = spec.industries().get(tab);
            String tabName = tab.equals("all") ? Lang.raw("stock.tab-all") : tab.equals("mine") ? Lang.raw("stock.tab-mine")
                    : i == null ? tab : "<" + i.color() + ">" + i.name();
            return Map.of("tab", tabName, "value", money(value), "profit", money(Math.abs(value - cost)), "sign", value >= cost ? "+" : "-",
                    "pl", plText(value, cost), "sort", Lang.raw("stock.sort." + sort), "cost", money(cost));
        }

        @Override
        public ItemStack button(MenuView v, dev.stsv.core.gui.menu.MenuSpec.Button b, ItemStack base) {
            if (b.key() == 'S') base.editMeta(meta -> meta.setItemModel(new org.bukkit.NamespacedKey("economy", SORT_ICONS.getOrDefault(sort, "gui/refresh"))));
            // the tab being shown glints (as in /도감 and /치장)
            if (b.action().equals("stock:tab:" + tab)) base.editMeta(meta -> meta.setEnchantmentGlintOverride(true));
            return base;
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            UUID u = v.player().getUniqueId();
            List<StockStore.Co> l = new ArrayList<>();
            for (StockStore.Co c : listed()) {
                if (tab.equals("mine")) {
                    StockStore.Hold h = store.holdings(u).get(c.id);
                    if (h == null || h.shares <= 0) continue;
                } else if (!tab.equals("all") && !tab.equals(c.industry)) continue;
                l.add(c);
            }
            switch (sort) {
                case "up" -> l.sort(Comparator.comparingDouble(StockStore.Co::dayChange).reversed());
                case "down" -> l.sort(Comparator.comparingDouble(StockStore.Co::dayChange));
                case "popular" -> l.sort(Comparator.comparingLong((StockStore.Co c) -> c.traded).reversed());
                default -> { }
            }
            shown = l;
            List<ItemStack> out = new ArrayList<>();
            for (StockStore.Co c : l) out.add(companyIcon(c, u));
            extra = false;
            if (hidden != null) {
                try {
                    ItemStack it = hidden.icon(v.player(), tab);
                    if (it != null) {
                        out.add(it);
                        extra = true;
                    }
                } catch (RuntimeException e) {
                    eco.getLogger().log(java.util.logging.Level.WARNING, "숨은 회사 오류", e);
                }
            }
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            if (index < shown.size()) openCompany(v.player(), shown.get(index), "h24", tab, sort);
            else if (extra && index == shown.size() && hidden != null) {
                try {
                    hidden.open(v.player());
                } catch (RuntimeException e) {
                    eco.getLogger().log(java.util.logging.Level.WARNING, "숨은 회사 오류", e);
                }
            }
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            if (action.startsWith("stock:tab:")) core.menus().open(p, "economy:stocks", new ListMenu(action.substring(10), sort));
            else if (action.equals("stock:sort:next")) {
                int at = Math.max(0, SORTS.indexOf(sort)), step = click.isRightClick() ? SORTS.size() - 1 : 1;
                core.menus().open(p, "economy:stocks", new ListMenu(tab, SORTS.get((at + step) % SORTS.size())));
            } else if (action.startsWith("stock:sort:")) core.menus().open(p, "economy:stocks", new ListMenu(tab, action.substring(11)));
            else if (action.equals("stock:news")) core.menus().open(p, "economy:stock_info", new InfoMenu("news", tab, sort));
            else if (action.equals("stock:help")) core.menus().open(p, "economy:stock_info", new InfoMenu("help", tab, sort));
        }
    }

    /** What the info page's tabs show, in order. */
    static final List<String> INFO_TABS = List.of("news", "up", "down", "volume", "help");

    /**
     * The 시장 정보 page: 최근 뉴스 (with how each price went since), 상승 TOP, 하락 TOP, 거래량 TOP, 주식 안내; a click
     * on a company opens it, 목록으로 goes back to the list the player came from.
     */
    private final class InfoMenu implements MenuHandler {
        private final String tab, backTab, backSort;
        private List<StockStore.Co> shown = List.of();

        InfoMenu(String tab, String backTab, String backSort) {
            this.tab = INFO_TABS.contains(tab) ? tab : "news";
            this.backTab = backTab;
            this.backSort = backSort;
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            return Map.of("tab", Lang.raw("stock.info-tab." + tab));
        }

        @Override
        public ItemStack button(MenuView v, dev.stsv.core.gui.menu.MenuSpec.Button b, ItemStack base) {
            if (b.action().equals("stock:info:" + tab)) base.editMeta(meta -> meta.setEnchantmentGlintOverride(true));
            return base;
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            Player p = v.player();
            List<ItemStack> out = new ArrayList<>();
            List<StockStore.Co> companies = new ArrayList<>();
            switch (tab) {
                case "news" -> {
                    // newest first, as this player sees the list (the hidden company may change it)
                    List<String> lines = new ArrayList<>(viewNews(p, recentNews()));
                    java.util.Collections.reverse(lines);
                    for (String line : lines) {
                        StockStore.News n = stored(line);
                        StockStore.Co c = n == null ? null : store.company(n.company());
                        companies.add(c);
                        out.add(newsIcon(line, n, c, p.getUniqueId()));
                    }
                    if (out.isEmpty()) out.add(note(Lang.raw("stock.no-news")));
                }
                case "help" -> {
                    for (Component line : Lang.items("stock.help-pages")) out.add(note(line));
                }
                default -> {
                    for (StockStore.Co c : StockInfo.top(listed(), tab, 27)) {
                        companies.add(c);
                        out.add(companyIcon(c, p.getUniqueId()));
                    }
                    if (out.isEmpty()) out.add(note(Lang.raw("stock.top-none")));
                }
            }
            shown = companies;
            return out;
        }

        private ItemStack newsIcon(String line, StockStore.News n, StockStore.Co c, UUID viewer) {
            ItemStack it = c == null ? new ItemStack(Material.PAPER) : logo(c);
            List<Component> lore = new ArrayList<>();
            if (n != null) {
                lore.add(Lang.item("stock.news-ago", "ago", ago(now() - n.at())));
                if (n.price() > 0) lore.add(Lang.item("stock.news-then", "price", money(n.price()), "change", changeText(n.pct())));
                String r = reaction(n);
                if (!r.isEmpty()) lore.add(Text.item("<gray>" + r));
                StockStore.Hold h = store.holdings(viewer).get(n.company());
                if (h != null && h.shares > 0) lore.add(Lang.item("stock.news-held"));
            }
            if (c != null) lore.add(Lang.item("stock.icon-click"));
            it.editMeta(meta -> {
                meta.itemName(Text.item(line));
                meta.lore(lore);
                meta.addItemFlags(org.bukkit.inventory.ItemFlag.values());
            });
            return it;
        }

        private ItemStack note(String text) {
            return note(Text.item(text));
        }

        private ItemStack note(Component text) {
            ItemStack it = new ItemStack(Material.PAPER);
            it.editMeta(meta -> {
                meta.setItemModel(new org.bukkit.NamespacedKey("economy", "gui/ledger"));
                meta.itemName(text);
            });
            return it;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            if (index < 0 || index >= shown.size() || shown.get(index) == null) return;
            openCompany(v.player(), shown.get(index), "h24", backTab, backSort);
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            if (action.startsWith("stock:info:")) core.menus().open(p, "economy:stock_info", new InfoMenu(action.substring(11), backTab, backSort));
            else if (action.equals("stock:back")) core.menus().open(p, "economy:stocks", new ListMenu(backTab, backSort));
        }
    }

    /** "3분 전", "2시간 전", "1일 전". */
    static String ago(long ms) {
        long m = Math.max(0, ms) / 60_000;
        if (m < 1) return Lang.raw("stock.ago-now");
        if (m < 60) return Lang.raw("stock.ago-min", "n", m);
        if (m < 1440) return Lang.raw("stock.ago-hour", "n", m / 60);
        return Lang.raw("stock.ago-day", "n", m / 1440);
    }

    /** The candles that start at `from` or later (t: a time in ms, or a day number for day candles). */
    private static List<StockStore.Candle> since(List<StockStore.Candle> src, long from) {
        List<StockStore.Candle> out = new ArrayList<>();
        for (StockStore.Candle k : src) if (k.t() >= from) out.add(k);
        return out;
    }

    private static List<StockGraph.Candle> candles(List<StockStore.Candle> src) {
        List<StockGraph.Candle> out = new ArrayList<>();
        for (StockStore.Candle k : src) out.add(new StockGraph.Candle(k.open(), k.high(), k.low(), k.close()));
        return out;
    }

    /** The start (ms) of each two-hour candle {@link #twoHour} makes of these hourly ones. */
    static List<Long> twoHourStarts(List<StockStore.Candle> hourly) {
        List<Long> out = new ArrayList<>();
        for (StockStore.Candle k : hourly) {
            long b = Math.floorDiv(k.t(), 7_200_000L) * 7_200_000L;
            if (out.isEmpty() || out.getLast() != b) out.add(b);
        }
        return out;
    }

    /** Hourly candles merged two by two (even hours), for the 24-hour chart's bigger bars. */
    static List<StockGraph.Candle> twoHour(List<StockStore.Candle> hourly) {
        List<StockGraph.Candle> out = new ArrayList<>();
        long bucket = Long.MIN_VALUE;
        double open = 0, high = 0, low = 0, close = 0;
        for (StockStore.Candle k : hourly) {
            long b = Math.floorDiv(k.t(), 7_200_000L);
            if (b != bucket) {
                if (bucket != Long.MIN_VALUE) out.add(new StockGraph.Candle(open, high, low, close));
                bucket = b;
                open = k.open();
                high = k.high();
                low = k.low();
            } else {
                high = Math.max(high, k.high());
                low = Math.min(low, k.low());
            }
            close = k.close();
        }
        if (bucket != Long.MIN_VALUE) out.add(new StockGraph.Candle(open, high, low, close));
        return out;
    }

    /** Trades that need a second click (within CONFIRM_MS): 100 shares either way and selling everything. */
    static final java.util.Set<String> CONFIRMED = java.util.Set.of("stock:buy:100", "stock:sell:100", "stock:sell:all");
    static final long CONFIRM_MS = 5000;

    private final class CompanyMenu implements MenuHandler {
        private final String id;
        private final String period;
        /** the list the player came from, for 목록으로 */
        private final String tab, sort;
        private String armed;
        private long armedAt;

        CompanyMenu(String id, String period, String tab, String sort) {
            this.id = id;
            this.period = period;
            this.tab = tab;
            this.sort = sort;
        }

        private StockStore.Co c() {
            return store.company(id);
        }

        private boolean isArmed(String action) {
            return action.equals(armed) && now() - armedAt < CONFIRM_MS;
        }

        /**
         * 10분: the 10-minute candles of the last 160 minutes (16); 24시간: the last 24 hours in 2-hour
         * candles (12); 7일: the day candles of the last 7 days. Only candles inside the period are drawn:
         * hours or days the server was off leave none, so an old candle never shows as a recent one. Up to 19
         * candles before the period feed the moving averages; news, limit days and my average price are marked.
         */
        private String graph(UUID viewer) {
            StockStore.Co c = c();
            long now = now();
            int today = eco.calendar().day();
            int slots = switch (period) {
                case "m10" -> 16;
                case "d7" -> 7;
                default -> 12;
            };
            int back = StockGraph.MA_LONG_N - 1;
            List<StockGraph.Candle> shown, before;
            List<Long> starts = new ArrayList<>();   // each shown candle's start (ms), or day number for 7일
            long span;
            switch (period) {
                case "m10" -> {
                    long from = now - 16 * TEN_MINUTES;
                    List<StockStore.Candle> in = since(store.tenMinute(id), from);
                    shown = candles(in);
                    before = candles(store.tenMinute(id).stream().filter(k -> k.t() < from).toList());
                    for (StockStore.Candle k : in) starts.add(k.t());
                    span = TEN_MINUTES;
                }
                case "d7" -> {
                    List<StockStore.Candle> in = since(store.daily(id), today - 6);
                    shown = candles(in);
                    before = candles(store.daily(id).stream().filter(k -> k.t() < today - 6).toList());
                    for (StockStore.Candle k : in) starts.add(k.t());
                    span = 1;
                }
                default -> {
                    long from = now - 24 * 3_600_000L + 1;
                    List<StockStore.Candle> in = since(store.hourly(id), from);
                    shown = twoHour(in);
                    before = twoHour(store.hourly(id).stream().filter(k -> k.t() < from).toList());
                    starts.addAll(twoHourStarts(in));
                    span = 7_200_000L;
                }
            }
            int cut = Math.max(0, shown.size() - slots);
            shown = shown.subList(cut, shown.size());
            starts = starts.subList(cut, starts.size());
            before = before.subList(Math.max(0, before.size() - back), before.size());
            if (shown.isEmpty()) return "";
            // news: the candle each news of this company fell in
            java.util.Set<Integer> newsAt = new java.util.HashSet<>();
            dev.stsv.economy.util.Days days = eco.calendar().days();
            for (StockStore.News n : store.news()) {
                if (!n.company().equals(id)) continue;
                long key = period.equals("d7") ? days.day(n.at()) : n.at();
                for (int i = 0; i < starts.size(); i++) if (key >= starts.get(i) && key < starts.get(i) + span) newsAt.add(i);
            }
            // limits: a day that closed at its limit (7일), or today's candles at today's limit
            Map<Integer, Integer> limits = new HashMap<>();
            double limit = spec.settings().limit();
            if (period.equals("d7")) {
                List<StockGraph.Candle> all = new ArrayList<>(before);
                all.addAll(shown);
                for (int i = 0; i < shown.size(); i++) {
                    int k = before.size() + i;
                    if (k == 0) continue;
                    int at = StockSpec.atLimit(all.get(k).close(), all.get(k - 1).close(), limit - 0.001);
                    if (at != 0) limits.put(i, at);
                }
            } else if (c.prevClose > 0) {
                long dayStart = days.dayStart(now);
                for (int i = 0; i < shown.size(); i++) {
                    if (starts.get(i) + span <= dayStart) continue;
                    int at = StockSpec.atLimit(shown.get(i).close(), c.prevClose, limit - 0.001);
                    if (at != 0) limits.put(i, at);
                }
            }
            StockStore.Hold h = store.holdings(viewer).get(id);
            Double avg = h == null || h.shares <= 0 ? null : StockInfo.average(h);
            String avgText = avg == null ? null : String.format(Locale.ROOT, "%+.1f%%", StockInfo.returnPct(c.price * h.shares, h.cost));
            return StockGraph.title(shown, slots, new StockGraph.Marks(before, avg, avgText, newsAt, limits));
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            StockStore.Co c = c();
            if (c == null) return Map.of();
            UUID u = v.player().getUniqueId();
            StockStore.Hold h = store.holdings(u).get(id);
            long have = h == null ? 0 : h.shares, sellable = h == null ? 0 : h.sellable(now());
            double val = have * c.price, cost = h == null ? 0 : h.cost;
            StockSpec.Industry i = industry(c);
            Map<String, String> m = new HashMap<>();
            m.put("graph", graph(u));
            m.put("name", c.name);
            m.put("price", money(c.price));
            m.put("change", changeText(c.dayChange()));
            m.put("stars", stars(c.risk));
            m.put("industry", i == null ? "-" : "<" + i.color() + ">" + i.name());
            m.put("high", money(c.dayHigh));
            m.put("low", money(c.dayLow));
            m.put("close", money(c.prevClose));
            m.put("shares", String.format("%,d", c.shares));
            m.put("held", String.format("%,d", store.held(id)));
            m.put("dividend", dividendLine(c));
            m.put("risk", Lang.raw("stock.risk." + c.risk));
            m.put("pl", plText(val, cost));
            m.put("mydiv", myDividend(c, have));
            m.put("period", Lang.raw("stock.period." + period));
            m.put("have", String.format("%,d", have));
            m.put("sellable", String.format("%,d", sellable));
            m.put("value", money(val));
            m.put("profit", money(Math.abs(val - cost)));
            m.put("sign", val >= cost ? "+" : "-");
            m.put("avg", have > 0 ? money(StockInfo.average(h)) : "-");
            Object[] d = details(c);
            for (int k = 0; k + 1 < d.length; k += 2) m.put((String) d[k], String.valueOf(d[k + 1]));
            boolean first = !eco.kv().has("stock.first." + u);
            double fee = first || feeFree() ? 0 : spec.settings().fee();
            for (int n : new int[]{1, 10, 100}) m.put("p" + n, money(Math.ceil(c.price * n) + Math.ceil(c.price * n * fee)));
            m.put("fee", first ? Lang.raw("stock.fee-first") : feeFree() ? Lang.raw("stock.fee-free") : Lang.raw("stock.fee", "pct", pct(spec.settings().fee() * 100)));
            m.put("halted", c.halted ? Lang.raw("stock.icon-halted") : "");
            List<StockStore.News> mineNews = new ArrayList<>();
            for (StockStore.News n : store.news()) if (n.company().equals(id)) mineNews.add(n);
            if (mineNews.isEmpty()) m.put("news", Lang.raw("stock.no-news-company"));
            else {
                StockStore.News last = mineNews.getLast();
                String r = reaction(last);
                m.put("news", viewCompanyNews(v.player(), last.line()) + (r.isEmpty() ? "" : "\n<gray>" + r));
            }
            return m;
        }

        @Override
        public ItemStack button(MenuView v, dev.stsv.core.gui.menu.MenuSpec.Button b, ItemStack base) {
            // an armed trade asks for its second click
            if (isArmed(b.action())) {
                base.editMeta(meta -> {
                    List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
                    lore.add(Lang.item("stock.confirm-lore"));
                    meta.lore(lore);
                    meta.setEnchantmentGlintOverride(true);
                });
            }
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            StockStore.Co c = c();
            if (c == null) {
                p.closeInventory();
                return;
            }
            if (CONFIRMED.contains(action) && !isArmed(action)) {
                armed = action;
                armedAt = now();
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
                HudModule.flash(p, Lang.mm("stock.confirm-flash"));
                v.refresh();
                return;
            }
            armed = null;
            if (action.startsWith("stock:period:")) {
                openCompany(p, c, action.substring(13), tab, sort);
            } else if (action.startsWith("stock:buy:")) {
                trade(p, c, true, Long.parseLong(action.substring(10)));
                v.refresh();
            } else if (action.startsWith("stock:sell:")) {
                String n = action.substring(11);
                StockStore.Hold h = store.holdings(p.getUniqueId()).get(id);
                trade(p, c, false, n.equals("all") ? (h == null ? 0 : h.shares) : Long.parseLong(n));
                v.refresh();
            } else if (action.equals("stock:back")) {
                core.menus().open(p, "economy:stocks", new ListMenu(tab, sort));
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // The 주식판 hologram (/관리자 위치 주식판): industries and today's biggest movers
    // ------------------------------------------------------------------------------------------

    public void updateBoard() {
        Location at = eco.location("stock-board");
        if (at == null) {
            if (board != null) board.remove();
            board = null;
            return;
        }
        if (!at.isChunkLoaded()) return;
        // upright whatever way the admin was looking when saving the spot (a pitch tilts the text away)
        at.setPitch(0);
        at.setYaw(0);
        if (board == null || !board.isValid()) {
            for (var ent : at.getWorld().getNearbyEntitiesByType(TextDisplay.class, at, 1.5)) {
                if (ent.getScoreboardTags().contains("stsv-stock-board")) ent.remove();
            }
            board = at.getWorld().spawn(at, TextDisplay.class, t -> {
                t.addScoreboardTag("stsv-stock-board");
                t.setPersistent(false);
                t.setBillboard(Display.Billboard.CENTER);
                t.setLineWidth(300);
                t.setBackgroundColor(org.bukkit.Color.fromARGB(160, 10, 10, 14));
            });
        }
        StringBuilder sb = new StringBuilder(Lang.raw("stock.board-title"));
        for (StockSpec.Industry i : spec.industries().values()) {
            double now = 0, prev = 0;
            int n = 0;
            for (StockStore.Co c : listed()) {
                if (!c.industry.equals(i.id())) continue;
                now += c.price / c.start;
                prev += c.prevClose / c.start;
                n++;
            }
            if (n == 0 || prev <= 0) continue;
            // 산업 지수: listing prices = 1,000
            sb.append('\n').append(Lang.raw("stock.board-industry", "color", i.color(), "industry", i.name(),
                    "index", String.format("%,.0f", now / n * 1000), "change", changeText((now / prev - 1) * 100)));
        }
        List<StockStore.Co> movers = new ArrayList<>(listed());
        movers.sort(Comparator.comparingDouble(StockStore.Co::dayChange).reversed());
        if (!movers.isEmpty()) {
            sb.append('\n').append(Lang.raw("stock.board-movers"));
            for (StockStore.Co c : movers.subList(0, Math.min(3, movers.size()))) {
                sb.append('\n').append(Lang.raw("stock.board-line", "company", c.name, "price", money(c.price), "change", changeText(c.dayChange())));
            }
            for (StockStore.Co c : movers.subList(Math.max(0, movers.size() - 3), movers.size()).reversed()) {
                sb.append('\n').append(Lang.raw("stock.board-line", "company", c.name, "price", money(c.price), "change", changeText(c.dayChange())));
            }
        }
        board.text(Text.mm(sb.toString()));
    }

    /** For the chat command: the trade by name. */
    public void tradeByCommand(Player p, String company, String amount, boolean buying) {
        StockStore.Co c = find(company);
        if (c == null) {
            p.sendMessage(Lang.msg("stock.no-such"));
            return;
        }
        long qty;
        if (!buying && amount.equals("전부")) {
            StockStore.Hold h = store.holdings(p.getUniqueId()).get(c.id);
            qty = h == null ? 0 : h.shares;
        } else {
            try {
                qty = Long.parseLong(amount);
            } catch (NumberFormatException e) {
                p.sendMessage(Lang.msg("stock.bad-amount"));
                return;
            }
        }
        trade(p, c, buying, qty);
    }
}
