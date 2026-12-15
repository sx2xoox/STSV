package dev.stsv.economy.stats;

import dev.stsv.core.vehicle.Hauled;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.calendar.DailyListener;
import dev.stsv.economy.job.MachineSpec;
import dev.stsv.economy.land.Land;
import dev.stsv.economy.shop.ShopCatalog;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 관리자 성적, the recording half: every online player's minutes, active or AFK and on what kind of work
 * ({@link ActivityTrack}), ores / crops / fish, and the sale income per producing job ({@link JobIncome}), per day in
 * {@link DetailStore}. Admin data only: nothing of it is shown to players.
 *
 * <p>Main-thread cost: one position sample per online player every 15 seconds and a counter bump per event; the
 * database is written once a minute (and on quit / a new day), never per event.
 */
public final class WorkModule extends EcoModule implements DailyListener {

    /** Ticks between position samples (15 s); four make a minute. */
    static final long SAMPLE_TICKS = 300L;
    static final int SAMPLES_PER_MINUTE = 4;
    static final String SINCE_KEY = "activity.tracking-since";
    /** The first day 생산액 (production value) was recorded: the days before it say 기록 없음. */
    static final String PROD_SINCE_KEY = "activity.production-since";

    private static final class Session {
        final ActivityTrack track = new ActivityTrack();
        int samples;
        /** movement keys since the last sample */
        boolean input;
        /** this client sends its input on foot (a modern client) */
        boolean strict;
        boolean teleported;
    }

    private DetailStore store;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final Set<UUID> chatted = ConcurrentHashMap.newKeySet();
    /** player|job already logged as over its day cap today (one warning a day, not one per event) */
    private final Set<String> overDay = ConcurrentHashMap.newKeySet();
    private volatile ProductionCaps caps;
    /** furnace output -> the dearest input any cooking recipe makes it from (G), built once */
    private volatile Map<String, Double> smeltInputs;

    public WorkModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "eco-work";
    }

    @Override
    protected void start() {
        store = new DetailStore(core.db());
        store.init(eco.calendar().day());
        trackedSince();
        productionSince();
        for (Player p : Bukkit.getOnlinePlayers()) sessions.put(p.getUniqueId(), new Session());
        every(SAMPLE_TICKS, this::sampleAll);
        every(1200L, store::flush);
        eco.calendar().onDaily(this);
        eco.onReset(() -> {
            store.reset();
            overDay.clear();
            sessions.replaceAll((k, v) -> new Session());
            realDates = Map.of();
            realDatesAt = 0;
        });
        refreshRealDates();
    }

    @Override
    public void reload() {
        caps = null;   // worked out again from the reloaded content on the next event
    }

    @Override
    protected void stop() {
        for (Map.Entry<UUID, Session> e : sessions.entrySet()) close(e.getKey(), e.getValue());
        sessions.clear();
        store.flush();
    }

    public DetailStore store() {
        return store;
    }

    /** The first day with activity tracking (set the first time this ran; a reset starts it again). */
    public int trackedSince() {
        long v = eco.kv().getLong(SINCE_KEY, 0);
        if (v > 0) return (int) v;
        int today = eco.calendar().day();
        eco.kv().set(SINCE_KEY, today);
        return today;
    }

    /** The first day with 생산액 (set the first time this ran; a reset starts it again). */
    public int productionSince() {
        long v = eco.kv().getLong(PROD_SINCE_KEY, 0);
        if (v > 0) return (int) v;
        int today = eco.calendar().day();
        eco.kv().set(PROD_SINCE_KEY, today);
        return today;
    }

    @Override
    public void newDay(int day, long dayStart) {
        overDay.clear();
        // what is left of the old day (a part minute, held look-only minutes) goes to the old day
        for (Map.Entry<UUID, Session> e : sessions.entrySet()) {
            Session s = e.getValue();
            resolve(e.getKey(), s.track.endMinute(s.samples * 15));
            resolve(e.getKey(), s.track.flush());
            s.samples = 0;
        }
        store.newDay(day);
        realDatesAt = 0;
        refreshRealDates();
    }

    // ------------------------------------------------------------------------------------------
    // Real dates (관리자 성적 only: the calendar can run ahead of real time, calendar.offset)
    // ------------------------------------------------------------------------------------------

    private volatile Map<Integer, java.time.LocalDate> realDates = Map.of();
    private volatile long realDatesAt;

    private java.time.ZoneId zone() {
        return eco.calendar().days().zone();
    }

    private int resetHour() {
        return eco.getConfig().getInt("time.reset-hour");
    }

    /** How many days the calendar runs ahead of real time (the testing skip-day); 0 = none. */
    public int calendarOffset() {
        return (int) eco.kv().getLong("calendar.offset", 0);
    }

    /** The real date of an economy day, null if it cannot be told for sure ({@link RealDates}). */
    public java.time.LocalDate realDate(int day) {
        if (System.currentTimeMillis() - realDatesAt > 10 * 60_000L) refreshRealDates();
        if (day == eco.calendar().day()) return RealDates.realDate(System.currentTimeMillis(), zone(), resetHour());
        return realDates.get(day);
    }

    /** "N일차 · 실제 MM.dd" */
    public String dayLabel(int day) {
        return RealDates.label(day, realDate(day));
    }

    /**
     * Writes today's real date (first write wins) and works the whole table out again, off the main thread: the stored dates,
     * and for the days before they were stored, what the database tells ({@link RealDates}).
     */
    public void refreshRealDates() {
        realDatesAt = System.currentTimeMillis();
        long now = System.currentTimeMillis();
        java.time.ZoneId zone = zone();
        int hour = resetHour();
        int today = eco.calendar().day();
        java.time.LocalDate real = RealDates.realDate(now, zone, hour);
        long epoch = eco.calendar().days().epoch();
        java.time.LocalDate first = epoch > 0 ? RealDates.realDate(epoch, zone, hour) : null;
        store.realDate(today, real);
        core.db().async(c -> {
            Map<Integer, java.time.LocalDate> stored = new java.util.HashMap<>();
            for (Object[] r : dev.stsv.core.data.Db.query(c, "SELECT day, real_date FROM eco_day_real", rs -> new Object[]{rs.getInt(1), rs.getString(2)})) {
                try {
                    stored.put((Integer) r[0], java.time.LocalDate.parse((String) r[1]));
                } catch (java.time.format.DateTimeParseException e) {
                    // a bad row: that day is worked out like the rest
                }
            }
            Map<Integer, java.util.Set<java.time.LocalDate>> exact = Map.of();
            Map<Integer, java.time.LocalDate> notBefore = Map.of();
            try {
                Map<String, List<Integer>> delivered = new java.util.HashMap<>();
                for (Object[] r : dev.stsv.core.data.Db.query(c, "SELECT day, player FROM eco_request_done ORDER BY day, idx",
                        rs -> new Object[]{rs.getInt(1), rs.getString(2)})) {
                    delivered.computeIfAbsent((String) r[1], k -> new java.util.ArrayList<>()).add((Integer) r[0]);
                }
                Map<String, List<java.time.LocalDate>> paid = new java.util.HashMap<>();
                for (Object[] r : dev.stsv.core.data.Db.query(c, "SELECT at, to_player FROM ledger WHERE reason = 'request' AND to_player IS NOT NULL ORDER BY at, id",
                        rs -> new Object[]{rs.getLong(1), rs.getString(2)})) {
                    paid.computeIfAbsent((String) r[1], k -> new java.util.ArrayList<>()).add(RealDates.realDate((Long) r[0], zone, hour));
                }
                exact = RealDates.pairRequests(delivered, paid);
            } catch (java.sql.SQLException | RuntimeException e) {
                // no requests table: no exact dates from it
            }
            try {
                Map<String, java.time.LocalDate> joined = new java.util.HashMap<>();
                for (Object[] r : dev.stsv.core.data.Db.query(c, "SELECT to_player, MIN(at) FROM ledger WHERE reason = 'start' AND to_player IS NOT NULL GROUP BY to_player",
                        rs -> new Object[]{rs.getString(1), rs.getLong(2)})) {
                    joined.put((String) r[0], RealDates.realDate((Long) r[1], zone, hour));
                }
                List<Map.Entry<Integer, String>> seen = dev.stsv.core.data.Db.query(c, "SELECT DISTINCT day, player FROM eco_activity",
                        rs -> Map.entry(rs.getInt(1), rs.getString(2)));
                notBefore = RealDates.notBefore(seen, joined);
            } catch (java.sql.SQLException | RuntimeException e) {
                // no bounds from it
            }
            return RealDates.resolve(today, first, real, stored, exact, notBefore);
        }).whenComplete((m, err) -> {
            if (err != null) eco.getLogger().log(java.util.logging.Level.WARNING, "[관리자 성적] 실제 날짜 계산 실패", err);
            else realDates = Map.copyOf(m);
        });
    }

    private void resolve(UUID u, List<ActivityTrack.Minute> minutes) {
        for (ActivityTrack.Minute m : minutes) store.add(u, m);
    }

    private void close(UUID u, Session s) {
        resolve(u, s.track.endMinute(s.samples * 15));
        resolve(u, s.track.flush());
        s.samples = 0;
    }

    // ------------------------------------------------------------------------------------------
    // Sampling
    // ------------------------------------------------------------------------------------------

    private void sampleAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID u = p.getUniqueId();
            Session s = sessions.computeIfAbsent(u, k -> new Session());
            if (chatted.remove(u)) s.track.action();
            sample(p, s);
            if (++s.samples >= SAMPLES_PER_MINUTE) {
                s.samples = 0;
                resolve(u, s.track.endMinute(60));
            }
        }
    }

    private void sample(Player p, Session s) {
        Entity v = p.getVehicle();
        boolean riding = v != null;
        while (v != null && v.getVehicle() != null) v = v.getVehicle();
        Location at = riding ? v.getLocation() : p.getLocation();
        Location eye = p.getLocation();
        boolean keys = keys(p.getCurrentInput());
        ActivityTrack.Sample sample = new ActivityTrack.Sample(at.getWorld() == null ? "" : at.getWorld().getName(), at.getX(), at.getY(), at.getZ(),
                eye.getYaw(), eye.getPitch(), riding, s.input || keys, p.isInWater(), s.strict, s.teleported);
        s.input = false;
        s.teleported = false;
        if (s.track.sample(sample) && hauling(p, riding)) s.track.signal(Work.HAULING, 2);
    }

    private static boolean keys(Input in) {
        return in != null && (in.isForward() || in.isBackward() || in.isLeft() || in.isRight() || in.isJump());
    }

    /** Moving a load: a sealed cargo trip of theirs (any vehicle, a 지게), or a loaded vehicle moving with them. */
    private boolean hauling(Player p, boolean riding) {
        if (eco.docks() != null && eco.docks().carrying(p.getUniqueId())) return true;
        if (core.vehicles() == null) return false;
        for (Hauled h : core.vehicles().hauledNear(p.getLocation(), 4)) {
            if (!h.moving() || !loaded(h.contents())) continue;
            if (riding || p.getUniqueId().equals(h.owner())) return true;
        }
        return false;
    }

    private static boolean loaded(ItemStack[] contents) {
        if (contents == null) return false;
        for (ItemStack it : contents) if (it != null && !it.isEmpty()) return true;
        return false;
    }

    private Session session(Player p) {
        return sessions.computeIfAbsent(p.getUniqueId(), k -> new Session());
    }

    // ------------------------------------------------------------------------------------------
    // What other modules report
    // ------------------------------------------------------------------------------------------

    /** A job action (JobModule): break / rock (mining), harvest / breed (farming), catch / trap (fishing), craft / smith (machines). */
    public void jobAction(Player p, String action, double times) {
        if (p == null || store == null) return;
        Session s = session(p);
        UUID u = p.getUniqueId();
        long n = Math.max(1, Math.round(times));
        switch (action) {
            case "break" -> {
                s.track.signal(Work.MINING, 3);
                store.count(u, DetailStore.ORES, n);
            }
            case "rock" -> s.track.signal(Work.MINING, 3);
            case "harvest" -> {
                s.track.signal(Work.FARMING, 3);
                store.count(u, DetailStore.CROPS, n);
            }
            case "breed" -> s.track.signal(Work.FARMING, 2);
            case "catch" -> {
                s.track.signal(Work.FISHING, 3);
                store.count(u, DetailStore.FISH, n);
            }
            case "trap" -> s.track.signal(Work.FISHING, 2);
            case "craft", "smith" -> s.track.signal(Work.MACHINES, 3);
            default -> s.track.action();
        }
    }

    /** A dock sale or a cargo inspection by this player (hauling). */
    public void hauled(Player p) {
        if (p != null && store != null) session(p).track.signal(Work.HAULING, 3);
    }

    /**
     * Money from a sale (shop_sell, urgent_order, dock_sell, fish_auction), the ledger note as written: split over the
     * jobs that produce the items. owner = who got the money.
     */
    public void sale(UUID owner, String reason, String note, long amount) {
        if (owner == null || amount <= 0 || store == null) return;
        JobIncome.split(JobIncome.parse(reason, note), amount, this::jobOf, this::unitValue).forEach((job, n) -> store.addIncome(owner, job, n));
    }

    /** The job that produces an item: its machine's job (a machine product), else shop.yml sell job; null if none. */
    public String jobOf(String item) {
        if (eco.machines() != null) {
            String m = eco.machines().madeOn(item);
            MachineSpec spec = m == null ? null : eco.machines().specs().get(m);
            if (spec != null && spec.job() != null) return spec.job();
        }
        ShopCatalog.SellEntry e = eco.shop() == null ? null : eco.shop().catalog().sell().get(item);
        return e == null ? null : e.job();
    }

    private double unitValue(String item) {
        ShopCatalog.SellEntry e = eco.shop() == null ? null : eco.shop().catalog().sell().get(item);
        return e == null ? 1 : e.base();
    }

    // ------------------------------------------------------------------------------------------
    // 생산액 (production value): creation events only (see Production)
    // ------------------------------------------------------------------------------------------

    /** shop.yml sell base of an item, 0 if the shop does not buy it (the reference price of JobIncome and the asset tracker). */
    public double price(String item) {
        ShopCatalog.SellEntry e = eco.shop() == null || item == null ? null : eco.shop().catalog().sell().get(item);
        return e == null ? 0 : e.base();
    }

    /** The caps (from the content, config admin-production), worked out on first use and again after a reload. */
    public ProductionCaps caps() {
        ProductionCaps c = caps;
        if (c != null) return c;
        var cfg = eco.getConfig();
        Map<String, Long> over = longs(cfg, "admin-production.event-cap");
        Map<String, Long> day = longs(cfg, "admin-production.day-cap");
        Long dd = day.remove("default");
        long dayDefault = dd == null ? 0 : dd;
        java.util.Collection<dev.stsv.core.crop.CropSpec> crops = core.crops() == null ? List.of() : core.crops().specs().values();
        ProductionCaps.Content content = new ProductionCaps.Content(eco.jobs().spec(),
                eco.machines() == null ? Map.of() : eco.machines().specs(), eco.fishing().spec(),
                eco.traps() == null ? dev.stsv.economy.fishing.TrapSpec.parse(new org.bukkit.configuration.file.YamlConfiguration(), new java.util.ArrayList<>()) : eco.traps().spec(),
                eco.schools() == null ? dev.stsv.economy.fishing.SchoolSpec.NONE : eco.schools().spec(), crops);
        c = ProductionCaps.derive(content, this::price, cfg.getDouble("admin-production.event-cap-factor"), over, day, dayDefault);
        caps = c;
        eco.getLogger().info("[관리자 성적] 생산액 한 번 상한(G): " + new java.util.TreeMap<>(c.event()) + ", 기계별 " + new java.util.TreeMap<>(c.machine())
                + ", 하루 의심선: " + new java.util.TreeMap<>(c.day()) + " 그 밖 " + c.dayDefault());
        return c;
    }

    /**
     * A map of numbers under path: the plugin's own config.yml first, then the server's on top (key by key). Read this way because
     * an older server config.yml without the section would otherwise give an empty section (Bukkit makes one, it does not fall back
     * to the default's keys).
     */
    private static Map<String, Long> longs(org.bukkit.configuration.Configuration cfg, String path) {
        Map<String, Long> out = new java.util.HashMap<>();
        if (cfg.getDefaults() != null && cfg.getDefaults().get(path, null) instanceof org.bukkit.configuration.ConfigurationSection d) {
            for (String k : d.getKeys(false)) out.put(k, d.getLong(k));
        }
        if (cfg.get(path, null) instanceof org.bukkit.configuration.ConfigurationSection s) {
            for (String k : s.getKeys(false)) out.put(k, s.getLong(k));
        }
        return out;
    }

    private boolean prodOn() {
        return store != null && eco.getConfig().getBoolean("admin-production.enabled");
    }

    /** Rule 2: survival or adventure, not vanished (the vanish plugins' "vanished" metadata), not in the tutorial. */
    @SuppressWarnings("deprecation")
    public boolean eligible(Player p) {
        if (p == null) return false;
        boolean vanished = false;
        for (var v : p.getMetadata("vanished")) if (v.asBoolean()) vanished = true;
        return Production.eligible(p.getGameMode(), vanished, eco.guide() != null && eco.guide().active(p));
    }

    /** Items a job action just created for this player (dropped at the spot or put in their bag): their worth, once. */
    public void gathered(Player p, Production.Source src, List<ItemStack> items) {
        if (items == null || items.isEmpty()) return;
        Map<String, Long> lines = new java.util.LinkedHashMap<>();
        for (ItemStack it : items) {
            if (it == null || it.isEmpty() || dev.stsv.economy.util.Items.shopBought(it) || dev.stsv.economy.util.Items.trial(it)) continue;
            lines.merge(dev.stsv.economy.util.Items.key(it), (long) it.getAmount(), Long::sum);
        }
        gathered(p, src, lines);
    }

    /** As {@link #gathered(Player, Production.Source, List)}, by item id and count. */
    public void gathered(Player p, Production.Source src, Map<String, Long> lines) {
        if (lines.isEmpty() || !prodOn() || !eligible(p)) return;
        long cap = caps().event(src);
        Production.Gathered g = Production.gathered(lines, this::price, this::jobOf, src.job, cap);
        if (g.clamped()) {
            eco.getLogger().warning("[관리자 성적] 생산액 상한에 걸림 (잘라 씀): " + p.getName() + " " + src.id + " " + lines + " = " + g.raw() + "G > 상한 " + cap + "G");
        }
        for (Map.Entry<String, Long> e : g.byJob().entrySet()) record(p.getUniqueId(), p.getName(), e.getKey(), e.getValue(), 0, g.clamped());
    }

    /** 관리자 성적 "자동" (job id): what an owner's 일꾼 made, by item id and count (offline owners count: workers work on their own). */
    public static final String AUTO = "auto";

    public void automated(java.util.UUID owner, Map<String, Long> lines) {
        if (owner == null || lines.isEmpty() || !prodOn()) return;
        long sum = 0;
        for (Map.Entry<String, Long> e : lines.entrySet()) sum = Production.add(sum, Production.value(price(e.getKey()), e.getValue()));
        if (sum <= 0) return;
        record(owner, dev.stsv.economy.util.Players.accountName(owner), AUTO, sum, 0, false);
    }

    /**
     * A machine batch just finished (MachineModule): out x outCount made, inputs worth usedValue used up. op = the lane's operator
     * (who gets the XP); job = the machine's job (none: the product's). Offline operators count (machines run on their own).
     */
    public void machineBatch(UUID op, String machine, String job, String out, long outCount, long usedValue) {
        if (op == null || !prodOn()) return;
        Player p = Bukkit.getPlayer(op);
        if (p != null && !eligible(p)) return;
        long cap = caps().machine(machine);
        long outValue = Production.value(price(out), outCount);
        Production.Added a = Production.added(outValue, usedValue, cap);
        String who = p != null ? p.getName() : op.toString();
        if (a.loss()) eco.getLogger().warning("[관리자 성적] 재료가 완성품보다 비쌈 (0 으로 셈, 내용 확인): " + machine + " " + out + " x" + outCount
                + " = " + outValue + "G < 재료 " + usedValue + "G (" + who + ")");
        if (a.clamped()) eco.getLogger().warning("[관리자 성적] 생산액 상한에 걸림 (잘라 씀): " + who + " 기계 " + machine + " " + out + " x" + outCount
                + " 더한 값 " + a.raw() + "G > 상한 " + cap + "G");
        String j = job != null ? job : jobOf(out);
        record(op, who, j == null ? JobIncome.OTHER : j, 0, a.value(), a.clamped());
    }

    /** Taken out of a furnace (FurnaceExtractEvent): value added = output - the dearest input any recipe makes it from. */
    public void smelted(Player p, String out, long count) {
        if (!prodOn() || count <= 0 || price(out) <= 0 || !eligible(p)) return;
        long outValue = Production.value(price(out), count);
        long in = Production.value(smeltInputs().getOrDefault(out, 0.0), count);
        long cap = caps().event(Production.Source.SMELT);
        Production.Added a = Production.added(outValue, in, cap);
        if (a.loss()) eco.getLogger().warning("[관리자 성적] 화로 재료가 결과보다 비쌈 (0 으로 셈): " + out + " x" + count + " " + outValue + "G < " + in + "G");
        if (a.clamped()) eco.getLogger().warning("[관리자 성적] 생산액 상한에 걸림 (잘라 씀): " + p.getName() + " smelt " + out + " x" + count
                + " = " + a.raw() + "G > 상한 " + cap + "G");
        String j = jobOf(out);
        record(p.getUniqueId(), p.getName(), j == null ? JobIncome.OTHER : j, 0, a.value(), a.clamped());
    }

    /** A pen's fish taken out: what is new over the fish and feed put in (owed, G). Returns what is still owed after. */
    public long penTaken(Player p, String item, long count, long owed) {
        long out = Production.value(price(item), count);
        long[] r = Production.repay(out, owed);
        if (!prodOn() || !eligible(p) || r[0] <= 0) return r[1];
        long cap = caps().event(Production.Source.PEN);
        Production.Added a = Production.added(r[0], 0, cap);
        if (a.clamped()) eco.getLogger().warning("[관리자 성적] 생산액 상한에 걸림 (잘라 씀): " + p.getName() + " pen " + item + " x" + count
                + " = " + a.raw() + "G > 상한 " + cap + "G");
        String j = jobOf(item);
        record(p.getUniqueId(), p.getName(), j == null ? "fisher" : j, a.value(), 0, a.clamped());
        return r[1];
    }

    private void record(UUID u, String name, String job, long gathered, long added, boolean clamped) {
        store.addProduction(u, job, gathered, added, clamped);
        long cap = caps().day(job);
        long total = store.production(u, job);
        if (Production.suspect(total, cap) && overDay.add(u + "|" + job)) {
            eco.getLogger().warning("[관리자 성적] 생산액 의심: " + name + " " + job + " 오늘 " + total + "G > 하루 의심선 " + cap
                    + "G (계속 기록하고 성적에 '의심' 표시)");
        }
    }

    /** furnace output -> the dearest of the inputs that cook into it (any furnace, smoker, blast furnace or campfire recipe). */
    private Map<String, Double> smeltInputs() {
        Map<String, Double> m = smeltInputs;
        if (m != null) return m;
        Map<String, Double> out = new java.util.HashMap<>();
        java.util.Iterator<org.bukkit.inventory.Recipe> it = Bukkit.recipeIterator();
        while (it.hasNext()) {
            if (!(it.next() instanceof org.bukkit.inventory.CookingRecipe<?> r)) continue;
            String key = dev.stsv.economy.util.Items.key(r.getResult());
            double top = 0;
            org.bukkit.inventory.RecipeChoice ch = r.getInputChoice();
            if (ch instanceof org.bukkit.inventory.RecipeChoice.MaterialChoice mc) {
                for (Material mat : mc.getChoices()) top = Math.max(top, price(mat.getKey().asString()));
            } else if (ch instanceof org.bukkit.inventory.RecipeChoice.ExactChoice ec) {
                for (ItemStack s : ec.getChoices()) top = Math.max(top, price(dev.stsv.economy.util.Items.key(s)));
            }
            out.merge(key, top, Math::max);
        }
        smeltInputs = out;
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Signals
    // ------------------------------------------------------------------------------------------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        sessions.put(e.getPlayer().getUniqueId(), new Session());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        chatted.remove(u);
        Session s = sessions.remove(u);
        if (s != null) close(u, s);
        store.save(u);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInput(PlayerInputEvent e) {
        if (!keys(e.getInput())) return;
        Session s = session(e.getPlayer());
        s.input = true;
        // movement keys on foot: this client sends its input (old clients through ViaVersion send it only when steering)
        if (e.getPlayer().getVehicle() == null) s.strict = true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        session(e.getPlayer()).teleported = true;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        session(e.getPlayer()).teleported = true;
    }

    private boolean ownLand(Player p, Location at) {
        if (eco.land() == null) return false;
        Land l = eco.land().at(at);
        return l != null && !l.server() && l.allows(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Session s = session(e.getPlayer());
        if (ownLand(e.getPlayer(), e.getBlock().getLocation())) s.track.signal(Work.BUILDING, 1);
        else s.track.action();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Session s = session(e.getPlayer());
        Material m = e.getBlockPlaced().getType();
        if (planted(m)) s.track.signal(Work.FARMING, 2);
        else if (ownLand(e.getPlayer(), e.getBlockPlaced().getLocation())) s.track.signal(Work.BUILDING, 1);
        else s.track.action();
    }

    static boolean planted(Material m) {
        return Tag.CROPS.isTagged(m) || Tag.SAPLINGS.isTagged(m) || m == Material.SUGAR_CANE || m == Material.NETHER_WART
                || m == Material.COCOA || m == Material.CACTUS || m == Material.BAMBOO_SAPLING;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        session(e.getPlayer()).track.signal(Work.FISHING, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        if (machine(e.getInventory())) session(p).track.signal(Work.MACHINES, 2);
        else session(p).track.action();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (machine(e.getView().getTopInventory())) session(p).track.signal(Work.MACHINES, 1);
        else session(p).track.action();
    }

    private boolean machine(org.bukkit.inventory.Inventory inv) {
        return eco.machines() != null && eco.machines().machineOf(inv) != null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        session(e.getPlayer()).track.action();
    }

    /** Off the main thread: only remembered, taken at the next sample. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        chatted.add(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Player shooter) d = shooter;
        if (d instanceof Player p) session(p).track.action();
    }
}
