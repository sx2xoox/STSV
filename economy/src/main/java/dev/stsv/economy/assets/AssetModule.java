package dev.stsv.economy.assets;

import dev.stsv.core.data.Db;
import dev.stsv.core.nickname.Names;
import dev.stsv.core.util.Text;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.auction.Auction;
import dev.stsv.economy.calendar.DailyListener;
import dev.stsv.economy.factory.CompanyGoods;
import dev.stsv.economy.land.Land;
import dev.stsv.economy.util.Days;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * 관리자 자산 (README "관리자 자산"): everything a player owns, in one place, for the admins: money (balance, escrow, cheques,
 * shares, land, chips), the items on them and in their ender chest (online: live; offline: their saved file, read on the
 * assets thread, never written), what the server keeps for them (mail, listings, auctions, accessories and bags, machines,
 * traps, vehicle beds, a 지게, an inventory kept aside in the tutorial or a minigame), what their companies hold (the goods
 * inside the factory and its money, {@link CompanyLines}) and the containers in the world that are theirs ({@link Containers}).
 *
 * <p>Lag: the main thread only copies (an online player's inventory, a loaded container's items), in steps of a
 * {@link TickBudget} (config admin-assets.tick-budget-ms per tick); reading files, valuing, encoding and the database run
 * elsewhere. No chunk is ever loaded for this. Once a day at the day change (05:00) every player's totals are recorded
 * (eco_asset_daily), one player after the other on the assets thread.
 */
public final class AssetModule extends EcoModule implements DailyListener {

    static final NamespacedKey GUIDE_KEPT = new NamespacedKey("economy", "guide_return");
    static final NamespacedKey GAME_KEPT = new NamespacedKey("stsv", "minigame_return");
    static final long VIEW_CACHE_MS = 60_000;

    /** A player's totals (the ranking): from the last daily record or a fresher look. */
    public record Summary(UUID player, long at, Map<Assets.Category, Long> values, int items, boolean fresh) {
        public long total() {
            long t = 0;
            for (long v : values.values()) t += v;
            return t;
        }
    }

    private AssetStore store;
    private TickBudget budget;
    private Containers containers;
    private ScheduledExecutorService worker;
    private AssetGui gui;
    private long budgetNanos;
    private final Map<UUID, Summary> summaries = new ConcurrentHashMap<>();
    /** the detail JSON of each player's last full look (the exported page), no items held */
    private final Map<UUID, String> details = new ConcurrentHashMap<>();
    private final Map<UUID, Long> fileSeen = new ConcurrentHashMap<>();
    private record View(long at, CompletableFuture<Assets.Sheet> sheet) {}
    private final Map<UUID, View> views = new ConcurrentHashMap<>();
    private volatile boolean passRunning;
    private volatile String passState = "";
    private int passDay = -1;
    private final java.util.ArrayDeque<Runnable> passSteps = new java.util.ArrayDeque<>();
    private long tickCount;
    /** main-thread time of the two kinds of step (/관리자 자산 상태) */
    final Timing liveTime = new Timing(), lookTime = new Timing();

    /** count, total and largest of some nanoTime spans. */
    static final class Timing {
        long n, total, max;

        synchronized void add(long nanos) {
            n++;
            total += nanos;
            max = Math.max(max, nanos);
        }

        synchronized String text() {
            return n == 0 ? "없음" : String.format(Locale.ROOT, "%d번 평균 %.0f µs 최대 %.0f µs", n, total / 1e3 / n, max / 1e3);
        }

        synchronized void reset() {
            n = total = max = 0;
        }
    }

    public AssetModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "eco-assets";
    }

    @Override
    protected void start() {
        store = new AssetStore(core.db());
        store.init();
        budget = new TickBudget(System::nanoTime, 20_000);
        budgetNanos = Math.max(50_000L, (long) (eco.getConfig().getDouble("admin-assets.tick-budget-ms") * 1_000_000));
        worker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "STSV-Assets");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        containers = new Containers(store, budget, worker, () -> eco.land() == null ? null : eco.land().store().index(), this::valueContainer, eco.getLogger(), lookTime::add);
        containers.load();
        Bukkit.getPluginManager().registerEvents(containers, eco);
        gui = new AssetGui(this);
        Bukkit.getPluginManager().registerEvents(gui, eco);
        every(1L, this::tick);
        every(100L, () -> store.flush().exceptionally(t -> {
            eco.getLogger().log(Level.WARNING, "[관리자 자산] 저장 실패", t);
            return 0;
        }));
        every(1200L, this::passCheck);
        eco.calendar().onDaily(this);
        loadSummaries();
        // a day missed while the server was off: recorded a few minutes after the start
        Bukkit.getScheduler().runTaskLater(eco, () -> {
            if (!eco.isEnabled()) return;
            store.lastDay().thenAccept(last -> sync(() -> {
                int today = eco.calendar().day();
                if (last == null || last < today) dailyPass(today, "시작 후 따라잡기");
            }));
        }, 20L * 60 * 3);
        core.admin().add(EcoPlugin.ADMIN_OWNER, "자산", "<플레이어> | 순위 [개수] | 갱신 | 상태",
                "관리자 자산: 플레이어가 가진 모든 것 (돈, 인벤토리·엔더 상자 (접속 안 했으면 저장 파일), 우편함, 거래소·경매, 장신구·가방, 기계, 통발, 탈것 짐칸, 회사 (공장 안 물건 · 금고), 땅과 직접 놓은 보관함). 읽기 전용",
                this::command, this::complete);
    }

    @Override
    protected void stop() {
        org.bukkit.event.HandlerList.unregisterAll(containers);
        if (gui != null) {
            gui.closeAll();
            org.bukkit.event.HandlerList.unregisterAll(gui);
        }
        budget.clear();
        passSteps.clear();
        if (worker != null) {
            worker.shutdown();
            try {
                worker.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        try {
            store.flush().get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            eco.getLogger().warning("[관리자 자산] 끝낼 때 저장 실패: " + e);
        }
    }

    public AssetStore store() {
        return store;
    }

    TickBudget budget() {
        return budget;
    }

    EcoPlugin eco() {
        return eco;
    }

    // ------------------------------------------------------------------------------------------
    // The tick
    // ------------------------------------------------------------------------------------------

    private void tick() {
        tickCount++;
        // the slow pass hands its chunks over two at a time (each chunk then queues its own containers)
        for (int i = 0; i < 2 && !passSteps.isEmpty() && budget.pendingBackground() < 64; i++) passSteps.poll().run();
        budget.tick(budgetNanos, true, e -> eco.getLogger().log(Level.WARNING, "[관리자 자산] 단계 오류", e));
    }

    /** The quiet hours (config admin-assets.pass-hours "3-7", the calendar's time zone): the slow pass once a day. */
    private void passCheck() {
        Days d = eco.calendar().days();
        int hour = ZonedDateTime.now(d.zone()).getHour();
        int[] h = hours(eco.getConfig().getString("admin-assets.pass-hours"));
        int today = eco.calendar().day();
        boolean inWindow = h[0] <= h[1] ? hour >= h[0] && hour < h[1] : hour >= h[0] || hour < h[1];
        if (!inWindow || passDay == today || !passSteps.isEmpty()) return;
        passDay = today;
        startPass();
    }

    /** "3-7" -> [3, 7]; anything wrong: [3, 7]. */
    static int[] hours(String s) {
        try {
            String[] p = s.trim().split("-");
            int a = Integer.parseInt(p[0].trim()), b = Integer.parseInt(p[1].trim());
            if (a >= 0 && a <= 24 && b >= 0 && b <= 24) return new int[]{a, b};
        } catch (RuntimeException ignored) {
            // the default
        }
        return new int[]{3, 7};
    }

    private int startPass() {
        List<Runnable> steps = containers.passSteps();
        passSteps.addAll(steps);
        return steps.size();
    }

    // ------------------------------------------------------------------------------------------
    // Containers: valuing a copy (assets thread)
    // ------------------------------------------------------------------------------------------

    private void valueContainer(Containers.Copy c) {
        ItemLines il = lines();
        List<Assets.Line> lines = il.lines(c.items());
        if (!il.cheques.isEmpty()) lines = ItemLines.resolveCheques(lines, faces(il.cheques).join().faces());
        long v = 0;
        int n = 0, u = 0;
        for (Assets.Line l : lines) {
            v += l.value();
            n += l.items();
            u += l.unpriced();
        }
        byte[] bytes = n == 0 ? new byte[0] : ItemStack.serializeItemsAsBytes(orEmpty(c.items()));
        containers.record(c, bytes, v, n, u);
    }

    private static ItemStack[] orEmpty(ItemStack[] in) {
        ItemStack[] out = new ItemStack[in.length];
        for (int i = 0; i < in.length; i++) out[i] = in[i] == null ? ItemStack.empty() : in[i];
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Prices
    // ------------------------------------------------------------------------------------------

    /**
     * shop.yml sell base of an item (0: the shop does not buy it). The same reference price as the 관리자 성적 job split. A
     * factory good the shop does not buy (a pallet, a 수입 원자재 상자, a 회사 부품) at what the factory counts it
     * ({@link dev.stsv.economy.factory.FactoryModule#goodsValue}), wherever it is.
     */
    double unit(String key) {
        var shop = eco.shop();
        if (shop == null) return 0;
        double ratio = eco.getConfig().getDouble("admin-assets.value-ratio");
        var e = shop.catalog().sell().get(key);
        if (e != null) return e.base() * ratio;
        var f = eco.factory();
        return f == null ? 0 : f.goodsValue(key) * ratio;
    }

    /** A company's goods: the 입고장 at the office's own count (the shop's, else the jobs.yml 거래 참고가), pallets as anywhere. */
    private CompanyLines.Prices companyPrices() {
        var f = eco.factory();
        double ratio = eco.getConfig().getDouble("admin-assets.value-ratio");
        Map<String, ItemStack> made = new HashMap<>();
        return new CompanyLines.Prices() {
            @Override
            public double stock(String id) {
                double u = unit(id);
                return u > 0 || f == null ? u : f.stockValue(id) * ratio;
            }

            @Override
            public double pallet(String id) {
                return unit(id);
            }

            private ItemStack make(String id) {
                return made.computeIfAbsent(id, k -> {
                    try {
                        return dev.stsv.economy.util.Items.create(k, 1).orElse(null);
                    } catch (RuntimeException e) {
                        return null;
                    }
                });
            }

            @Override
            public String name(String id) {
                ItemStack it = make(id);
                return it == null ? id : ItemLines.name(it, id);
            }

            @Override
            public Object item(String id, int count) {
                ItemStack it = make(id);
                if (it == null) return null;
                ItemStack c = it.clone();
                c.setAmount(Math.clamp(count, 1, Math.max(1, c.getMaxStackSize())));
                return c;
            }
        };
    }

    private ItemLines lines() {
        return new ItemLines(this::unit);
    }

    // ------------------------------------------------------------------------------------------
    // One player
    // ------------------------------------------------------------------------------------------

    /** What is read on the main thread: money, and an online player's items (copies). */
    record Live(UUID id, String name, boolean online, long at, long balance, long bids, long deposits, long escrow, long issued,
                long stocks, long landSpent, long landVault, long chips, ItemStack[] inv, ItemStack cursor, ItemStack[] ender,
                List<String> kept, ItemStack[] worn, List<CompanyGoods> companies, Path world) {}

    private Live live(UUID u) {
        long now = System.currentTimeMillis();
        Player p = Bukkit.getPlayer(u);
        long bids = 0, deposits = 0;
        if (eco.auction() != null) {
            for (Auction a : eco.auction().store().running()) {
                if (u.equals(a.bidder)) bids += a.bid;
                if (u.equals(a.seller)) deposits += a.deposit;
            }
        }
        long escrow = eco.orders() != null && eco.orders().store() != null ? eco.orders().store().escrowOf(u) : 0;
        Land own = eco.land() == null ? null : eco.land().store().index().ownedBy(u);
        ItemStack[] worn = eco.accessories() == null ? null : eco.accessories().wornCopy(u);
        ItemStack[] inv = null, ender = null;
        ItemStack cursor = null;
        List<String> kept = new ArrayList<>();
        if (p != null) {
            inv = copy(p.getInventory().getContents());
            ender = copy(p.getEnderChest().getContents());
            ItemStack c = p.getItemOnCursor();
            cursor = c == null || c.isEmpty() ? null : c.clone();
            for (NamespacedKey k : List.of(GUIDE_KEPT, GAME_KEPT)) {
                String v = p.getPersistentDataContainer().get(k, PersistentDataType.STRING);
                if (v != null) kept.add(v);
            }
        }
        List<CompanyGoods> companies = eco.factory() == null ? List.of() : eco.factory().goods(u);
        Path world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().getFirst().getWorldFolder().toPath();
        return new Live(u, p != null ? p.getName() : null, p != null, now, core.economy().balance(u), bids, deposits, escrow,
                core.economy().store().outstanding(u), eco.stocks() == null ? 0 : Math.round(eco.stocks().value(u)),
                eco.land() == null ? 0 : eco.land().store().spent(u), own == null ? 0 : own.vault,
                eco.hwatu() == null ? 0 : eco.hwatu().worth(u), inv, cursor, ender, kept, worn, companies, world);
    }

    private static ItemStack[] copy(ItemStack[] in) {
        ItemStack[] out = new ItemStack[in.length];
        for (int i = 0; i < in.length; i++) out[i] = in[i] == null || in[i].isEmpty() ? null : in[i].clone();
        return out;
    }

    /** A player's assets, looked at now (an admin's view: cached a minute). */
    public CompletableFuture<Assets.Sheet> view(UUID u) {
        long now = System.currentTimeMillis();
        View v = views.get(u);
        if (v != null && now - v.at() < VIEW_CACHE_MS && !v.sheet().isCompletedExceptionally()) return v.sheet();
        CompletableFuture<Assets.Sheet> f = collect(u, true, true);
        views.put(u, new View(now, f));
        if (views.size() > 64) views.entrySet().removeIf(e -> now - e.getValue().at() > VIEW_CACHE_MS);
        return f;
    }

    /** The main-thread part as a budget step, then everything else off it. urgent: an admin is waiting. */
    CompletableFuture<Assets.Sheet> collect(UUID u, boolean urgent, boolean decodeBoxes) {
        CompletableFuture<Live> l = new CompletableFuture<>();
        Runnable step = () -> {
            try {
                long t0 = System.nanoTime();
                Live x = live(u);
                liveTime.add(System.nanoTime() - t0);
                l.complete(x);
            } catch (Throwable t) {
                l.completeExceptionally(t);
            }
        };
        sync(() -> {
            if (urgent) budget.urgent(step);
            else if (!budget.background(step)) l.completeExceptionally(new IllegalStateException("대기열이 가득 참"));
        });
        CompletableFuture<Loaded> db = loaded(u, decodeBoxes);
        return l.thenCombineAsync(db, (live, loaded) -> new Built(live, loaded), worker)
                .thenComposeAsync(b -> finish(b, decodeBoxes), worker)
                .whenComplete((s, t) -> {
                    if (s != null) remember(s);
                });
    }

    private void remember(Assets.Sheet s) {
        Map<Assets.Category, Long> vals = new EnumMap<>(s.values());
        summaries.put(s.player(), new Summary(s.player(), s.at(), vals, s.items(), true));
        try {
            details.put(s.player(), AssetJson.detail(s, this::date));
        } catch (RuntimeException e) {
            eco.getLogger().log(Level.WARNING, "[관리자 자산] 자세히 만들기 실패", e);
        }
    }

    /** Rows read from the database for one player. */
    record Loaded(List<byte[]> mail, List<byte[]> listings, List<byte[]> auctions, List<Object[]> machines, List<Object[]> traps,
                  List<Object[]> vehicles, List<Object[]> jige, List<AssetStore.Snap> boxes, List<String> failed) {}

    private record Built(Live live, Loaded loaded) {}

    private CompletableFuture<Loaded> loaded(UUID u, boolean decodeBoxes) {
        String id = u.toString();
        return core.db().async(c -> {
            List<String> failed = new ArrayList<>();
            List<byte[]> mail = q(c, failed, "우편함", "SELECT item FROM eco_mail WHERE player = ?", rs -> rs.getBytes(1), id);
            List<byte[]> listings = q(c, failed, "거래소", "SELECT item FROM eco_listing WHERE seller = ? AND state = 0", rs -> rs.getBytes(1), id);
            List<byte[]> auctions = q(c, failed, "경매", "SELECT item FROM eco_auction WHERE seller = ? AND state = 0", rs -> rs.getBytes(1), id);
            List<Object[]> machines = q(c, failed, "기계", "SELECT type, tier, contents, world, x, y, z FROM eco_machines WHERE owner = ?",
                    rs -> new Object[]{rs.getString(1), rs.getInt(2), rs.getBytes(3), rs.getString(4), rs.getObject(5), rs.getObject(6), rs.getObject(7)}, id);
            List<Object[]> traps = q(c, failed, "통발", "SELECT kind, contents, species, fish, world, x, y, z, last_at FROM eco_fish_traps WHERE owner = ?",
                    rs -> new Object[]{rs.getString(1), rs.getBytes(2), rs.getString(3), rs.getInt(4), rs.getString(5), rs.getInt(6), rs.getInt(7), rs.getInt(8), rs.getLong(9)}, id);
            List<Object[]> vehicles = q(c, failed, "탈것", "SELECT id, item, state, cargo, world_name, x, y, z, updated FROM stsv_vehicle WHERE owner = ?",
                    rs -> new Object[]{rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBytes(4), rs.getString(5), rs.getObject(6), rs.getObject(7), rs.getObject(8), rs.getLong(9)}, id);
            List<Object[]> jige = q(c, failed, "지게", "SELECT id, contents, updated, gone FROM stsv_jige WHERE owner = ?",
                    rs -> new Object[]{rs.getLong(1), rs.getBytes(2), rs.getLong(3), rs.getInt(4)}, id);
            List<AssetStore.Snap> boxes;
            try {
                boxes = AssetStore.containers(c, u);
                if (!decodeBoxes) boxes = boxes.stream().map(s -> new AssetStore.Snap(s.world(), s.x(), s.y(), s.z(), s.owner(), s.kind(), s.wild(),
                        null, s.count(), s.value(), s.unpriced(), s.hash(), s.seen(), s.changed())).toList();
            } catch (SQLException e) {
                failed.add("보관함");
                boxes = List.of();
            }
            return new Loaded(mail, listings, auctions, machines, traps, vehicles, jige, boxes, failed);
        });
    }

    private static <T> List<T> q(Connection c, List<String> failed, String what, String sql, Db.Row<T> row, Object... args) {
        try {
            return Db.query(c, sql, row, args);
        } catch (SQLException e) {
            failed.add(what);
            return List.of();
        }
    }

    /** cheque id -> face value (uncashed), and the ones a player wrote themselves. */
    record Faces(Map<String, Long> faces, Map<String, UUID> issuers) {}

    private CompletableFuture<Faces> faces(Set<String> ids) {
        if (ids.isEmpty()) return CompletableFuture.completedFuture(new Faces(Map.of(), Map.of()));
        List<String> list = new ArrayList<>(ids);
        return core.db().async(c -> {
            Map<String, Long> f = new HashMap<>();
            Map<String, UUID> by = new HashMap<>();
            for (int i = 0; i < list.size(); i += 200) {
                List<String> part = list.subList(i, Math.min(list.size(), i + 200));
                String in = String.join(",", java.util.Collections.nCopies(part.size(), "?"));
                for (Object[] r : Db.query(c, "SELECT id, amount, issuer FROM cheque WHERE cashed_by IS NULL AND id IN (" + in + ")",
                        rs -> new Object[]{rs.getString(1), rs.getLong(2), rs.getString(3)}, part.toArray())) {
                    f.put((String) r[0], (Long) r[1]);
                    by.put((String) r[0], UUID.fromString((String) r[2]));
                }
            }
            return new Faces(f, by);
        });
    }

    private CompletableFuture<Map<UUID, ItemStack[]>> bags(Set<UUID> serials) {
        if (serials.isEmpty()) return CompletableFuture.completedFuture(Map.of());
        // the bags in memory are the freshest (written when closed); the database for the rest
        Map<UUID, ItemStack[]> out = new ConcurrentHashMap<>();
        List<String> ids = serials.stream().map(UUID::toString).toList();
        return core.db().async(c -> {
            String in = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
            for (Object[] r : Db.query(c, "SELECT serial, items FROM eco_accessory_bag WHERE serial IN (" + in + ")",
                    rs -> new Object[]{rs.getString(1), rs.getBytes(2)}, ids.toArray())) {
                if (r[1] != null) out.put(UUID.fromString((String) r[0]), ItemStack.deserializeItemsFromBytes((byte[]) r[1]));
            }
            return out;
        });
    }

    /** Assets thread: the items into lines, then the bags and cheques found on the way. */
    private CompletableFuture<Assets.Sheet> finish(Built b, boolean decodeBoxes) {
        Live l = b.live();
        Loaded d = b.loaded();
        ItemLines il = lines();
        Map<Assets.Category, List<Assets.Line>> lines = new EnumMap<>(Assets.Category.class);
        Map<Assets.Category, List<Assets.Box>> boxes = new EnumMap<>(Assets.Category.class);
        Map<Assets.Category, String> notes = new EnumMap<>(Assets.Category.class);
        Map<Assets.Category, Long> checked = new EnumMap<>(Assets.Category.class);
        long now = l.at();

        // on them, the ender chest, what was kept aside
        List<String> kept = new ArrayList<>(l.kept());
        if (l.online()) {
            List<Assets.Line> inv = new ArrayList<>(il.lines(l.inv()));
            if (l.cursor() != null) inv.add(il.line(l.cursor(), 0));
            lines.put(Assets.Category.INVENTORY, inv);
            lines.put(Assets.Category.ENDER, il.lines(l.ender()));
            notes.put(Assets.Category.INVENTORY, "접속 중: 지금 모습");
            notes.put(Assets.Category.ENDER, "접속 중: 지금 모습");
        } else {
            Path f = l.world() == null ? null : PlayerFile.find(l.world(), l.id());
            if (f == null) {
                notes.put(Assets.Category.INVENTORY, "저장 파일 없음");
                notes.put(Assets.Category.ENDER, "저장 파일 없음");
            } else {
                try {
                    long mtime = Files.getLastModifiedTime(f).toMillis();
                    PlayerFile.Stored s = PlayerFile.read(f);
                    List<Assets.Line> inv = fileLines(il, s.inventory(), s.dataVersion());
                    inv.addAll(fileLines(il, s.equipment(), s.dataVersion()));
                    lines.put(Assets.Category.INVENTORY, inv);
                    lines.put(Assets.Category.ENDER, fileLines(il, s.ender(), s.dataVersion()));
                    String when = "저장 파일 (" + date(mtime) + " 저장)";
                    notes.put(Assets.Category.INVENTORY, when);
                    notes.put(Assets.Category.ENDER, when);
                    checked.put(Assets.Category.INVENTORY, mtime);
                    checked.put(Assets.Category.ENDER, mtime);
                    fileSeen.put(l.id(), mtime);
                    for (String k : List.of(GUIDE_KEPT.asString(), GAME_KEPT.asString())) {
                        String v = PlayerFile.tag(s, k);
                        if (v != null) kept.add(v);
                    }
                } catch (Exception e) {
                    notes.put(Assets.Category.INVENTORY, "저장 파일을 읽지 못함: " + e.getClass().getSimpleName());
                    notes.put(Assets.Category.ENDER, "저장 파일을 읽지 못함");
                }
            }
        }
        List<Assets.Line> keptLines = new ArrayList<>();
        for (String raw : kept) keptLines.addAll(il.lines(keptItems(raw)));
        if (!keptLines.isEmpty()) {
            lines.put(Assets.Category.KEPT, keptLines);
            notes.put(Assets.Category.KEPT, "길라잡이 · 미니게임 동안 맡겨 둔 원래 인벤토리 (끝나면 돌려받음)");
        }
        if (l.worn() != null) lines.put(Assets.Category.ACCESSORY, il.lines(l.worn()));

        // what the server keeps
        lines.put(Assets.Category.MAIL, decode(il, d.mail()));
        lines.put(Assets.Category.MARKET, decode(il, d.listings()));
        lines.put(Assets.Category.AUCTION, decode(il, d.auctions()));
        List<Assets.Box> machines = new ArrayList<>();
        for (Object[] r : d.machines()) {
            String type = (String) r[0];
            var spec = eco.machines() == null ? null : eco.machines().specs().get(type);
            String kind = (spec == null ? type : spec.name()) + " " + r[1] + "강";
            List<Assets.Line> ls = r[2] == null ? List.of() : il.lines(ItemStack.deserializeItemsFromBytes((byte[]) r[2]));
            machines.add(box((String) r[3], num(r[4]), num(r[5]), num(r[6]), kind, false, now, ls));
        }
        boxes.put(Assets.Category.MACHINE, machines);
        notes.put(Assets.Category.MACHINE, "30초마다 저장한 것 기준");
        List<Assets.Box> traps = new ArrayList<>();
        for (Object[] r : d.traps()) {
            List<Assets.Line> ls = new ArrayList<>();
            if (r[1] != null) ls.addAll(il.lines(ItemStack.deserializeItemsFromBytes((byte[]) r[1])));
            String species = (String) r[2];
            int fish = (Integer) r[3];
            if (species != null && fish > 0) {
                var sp = eco.fishing() == null ? null : eco.fishing().spec().species().get(species);
                String key = sp == null ? species : sp.item();
                ls.add(new Assets.Line(key, (sp == null ? species : sp.name()) + " (가두리)", fish, unit(key), 0, List.of(), null));
            }
            String kind = "PEN".equals(r[0]) ? "가두리" : "통발";
            traps.add(box((String) r[4], (Integer) r[5], (Integer) r[6], (Integer) r[7], kind, false, (Long) r[8], ls));
        }
        boxes.put(Assets.Category.TRAP, traps);
        notes.put(Assets.Category.TRAP, "통발은 열었을 때까지 쌓인 잡이만 (그 뒤 새로 생긴 몫은 열 때 계산)");
        List<Assets.Box> vehicles = new ArrayList<>();
        for (Object[] r : d.vehicles()) {
            String item = (String) r[1], state = (String) r[2];
            List<Assets.Line> ls = new ArrayList<>();
            if (!"ITEM".equals(state)) ls.add(new Assets.Line(item, "탈것 " + item + " (" + stateKo(state) + ")", 1, unit(item), 0, List.of(), null));
            if (r[3] != null) ls.addAll(il.lines(ItemStack.deserializeItemsFromBytes((byte[]) r[3])));
            if (ls.isEmpty()) continue;
            vehicles.add(box(r[4] == null ? "?" : (String) r[4], num(r[5]), num(r[6]), num(r[7]), "탈것 #" + r[0], false, (Long) r[8], ls));
        }
        for (Object[] r : d.jige()) {
            if (r[1] == null) continue;
            List<Assets.Line> ls = il.lines(ItemStack.deserializeItemsFromBytes((byte[]) r[1]));
            if (!ls.isEmpty()) vehicles.add(box("?", 0, 0, 0, "지게 #" + r[0] + ((Integer) r[3] != 0 ? " (잃어버린 듯)" : ""), false, (Long) r[2], ls));
        }
        boxes.put(Assets.Category.VEHICLE, vehicles);
        notes.put(Assets.Category.VEHICLE, "짐칸·지게: 마지막 저장 기준 (탈것 자체는 상점 값이 없으면 개수만)");

        // the companies: what is inside the factories now (not the factory itself)
        boxes.put(Assets.Category.COMPANY, CompanyLines.boxes(l.companies(), companyPrices(), now));
        notes.put(Assets.Category.COMPANY, "지금 모습. 공장 안 물건만 셈 (공장 자체는 안 셈): 입고장 원료는 원료값, 다 만든 팔레트는 수출항 값, 가공 중인 팔레트는 넣은 원료값, 금고 · 계약 보증금은 그대로");

        // containers in the world
        List<Assets.Box> land = new ArrayList<>(), wild = new ArrayList<>();
        for (AssetStore.Snap s : d.boxes()) {
            Assets.Box bx;
            if (decodeBoxes && s.items() != null && s.items().length > 0) {
                bx = box(s.world(), s.x(), s.y(), s.z(), kindKo(s.kind()), s.wild(), s.seen(), il.lines(ItemStack.deserializeItemsFromBytes(s.items())));
            } else {
                bx = new Assets.Box(s.world(), s.x(), s.y(), s.z(), kindKo(s.kind()), s.wild(), s.value(), s.count(), s.unpriced(), s.seen(), null);
            }
            (s.wild() ? wild : land).add(bx);
        }
        boxes.put(Assets.Category.LAND_BOX, land);
        boxes.put(Assets.Category.WILD_BOX, wild);
        notes.put(Assets.Category.LAND_BOX, "마지막으로 본 때 기준 (닫을 때 · 청크가 불러와질 때 · 새벽 훑기). 강제로 청크를 불러오지 않음");
        notes.put(Assets.Category.WILD_BOX, "이 기능이 생긴 뒤 직접 놓은 것만 (그 전에 땅 밖에 놓은 상자는 누구 것인지 알 수 없음)");
        if (!d.failed().isEmpty()) notes.put(Assets.Category.MAIL, (notes.containsKey(Assets.Category.MAIL) ? notes.get(Assets.Category.MAIL) + " · " : "")
                + "읽지 못함: " + String.join(", ", d.failed()));

        Set<UUID> bagSerials = new java.util.LinkedHashSet<>(il.bags);
        return bags(bagSerials).thenComposeAsync(bags -> {
            List<Assets.Line> bagLines = new ArrayList<>();
            for (ItemStack[] items : bags.values()) bagLines.addAll(il.lines(items));
            if (!bagLines.isEmpty()) {
                lines.put(Assets.Category.BAG, bagLines);
                notes.put(Assets.Category.BAG, "착용하거나 가진 가방 " + bags.size() + "개의 안 (마지막으로 닫은 때 기준)");
            }
            return faces(il.cheques);
        }, worker).thenApplyAsync(faces -> {
            List<Assets.Part> parts = new ArrayList<>();
            long ownCheques = 0;
            for (Map.Entry<String, UUID> e : faces.issuers().entrySet()) if (e.getValue().equals(l.id())) ownCheques += faces.faces().getOrDefault(e.getKey(), 0L);
            money(parts, Assets.Category.BALANCE, now, "지금", Assets.Line.money("잔고", l.balance()));
            money(parts, Assets.Category.ESCROW, now, "경매·구매 주문에 묶여 있다가 돌아오거나 물건이 되는 돈",
                    Assets.Line.money("경매 입찰", l.bids()), Assets.Line.money("경매 보증금", l.deposits()), Assets.Line.money("구매 주문", l.escrow()));
            money(parts, Assets.Category.CHEQUE, now, "아직 아무도 바꾸지 않은 발행 수표 (본인이 들고 있는 것은 그 자리에서 셈)",
                    Assets.Line.money("발행 수표", Math.max(0, l.issued() - ownCheques)));
            money(parts, Assets.Category.STOCK, now, "오늘 주가", Assets.Line.money("주식", l.stocks()));
            money(parts, Assets.Category.LAND, now, "땅을 산 돈 + 가진 땅의 금고", Assets.Line.money("땅 산 돈", l.landSpent()), Assets.Line.money("금고", l.landVault()));
            money(parts, Assets.Category.CHIPS, now, "산 값 기준", Assets.Line.money("화투 칩", l.chips()));
            for (Assets.Category c : Assets.Category.values()) {
                if (c.money) continue;
                long when = checked.getOrDefault(c, now);
                if (boxes.containsKey(c)) {
                    List<Assets.Box> bs = new ArrayList<>();
                    for (Assets.Box bx : boxes.get(c)) bs.add(bx.lines() == null ? bx : rebox(bx, ItemLines.resolveCheques(bx.lines(), faces.faces())));
                    parts.add(Assets.Part.boxes(c, bs, now, notes.get(c)));
                } else {
                    List<Assets.Line> ls = lines.getOrDefault(c, List.of());
                    parts.add(Assets.Part.of(c, ItemLines.resolveCheques(ls, faces.faces()), when, notes.get(c)));
                }
            }
            // the name off the main thread: for someone offline it may be read from their saved file
            return Assets.sheet(l.id(), l.name() != null ? l.name() : Names.real(l.id()), now, parts, l.online());
        }, worker);
    }

    private static int num(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }

    private static void money(List<Assets.Part> parts, Assets.Category c, long now, String note, Assets.Line... ls) {
        List<Assets.Line> keep = new ArrayList<>();
        for (Assets.Line l : ls) if (l.extra() != 0) keep.add(l);
        parts.add(Assets.Part.of(c, keep, now, note));
    }

    private static Assets.Box box(String world, int x, int y, int z, String kind, boolean wild, long seen, List<Assets.Line> ls) {
        long v = 0;
        int n = 0, u = 0;
        for (Assets.Line l : ls) {
            v += l.value();
            n += l.items();
            u += l.unpriced();
        }
        return new Assets.Box(world, x, y, z, kind, wild, v, n, u, seen, ls);
    }

    private static Assets.Box rebox(Assets.Box b, List<Assets.Line> ls) {
        return box(b.world(), b.x(), b.y(), b.z(), b.kind(), b.wild(), b.seen(), ls);
    }

    private List<Assets.Line> decode(ItemLines il, List<byte[]> blobs) {
        List<Assets.Line> out = new ArrayList<>();
        for (byte[] b : blobs) {
            if (b == null) continue;
            try {
                Assets.Line l = il.line(ItemStack.deserializeBytes(b), 0);
                if (l != null) out.add(l);
            } catch (RuntimeException e) {
                out.add(new Assets.Line("?", "읽지 못한 물건", 1, 0, 0, List.of(), null));
            }
        }
        return out;
    }

    /** A saved file's items: the server reads each back (its data upgraded to now); one it cannot read counts by its id. */
    private List<Assets.Line> fileLines(ItemLines il, List<PlayerFile.Item> items, int dataVersion) {
        List<Assets.Line> out = new ArrayList<>();
        for (PlayerFile.Item it : items) {
            try {
                Assets.Line l = il.line(ItemStack.deserializeBytes(PlayerFile.itemBytes(it.tag(), dataVersion)), 0);
                if (l != null) out.add(l);
            } catch (RuntimeException e) {
                String id = PlayerFile.id(it.tag());
                out.add(new Assets.Line(id, id + " (읽지 못함)", PlayerFile.count(it.tag()), unit(id), 0, List.of(), null));
            }
        }
        return out;
    }

    /** The inventory kept in a 길라잡이 / minigame return tag (YAML with base64 items); none when it only keeps a place. */
    static ItemStack[] keptItems(String raw) {
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.loadFromString(raw);
        } catch (InvalidConfigurationException e) {
            return new ItemStack[0];
        }
        if (y.getBoolean("place-only")) return new ItemStack[0];
        String b64 = y.getString("items");
        if (b64 == null || b64.isEmpty()) return new ItemStack[0];
        try {
            return ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(b64));
        } catch (RuntimeException e) {
            return new ItemStack[0];
        }
    }

    static String stateKo(String s) {
        return switch (s == null ? "" : s) {
            case "WORLD" -> "세워 둠";
            case "OWED" -> "받을 것";
            case "GONE" -> "잃어버린 듯";
            default -> s;
        };
    }

    static String kindKo(String kind) {
        if (kind == null) return "?";
        if (kind.endsWith("shulker_box")) return "셜커 상자";
        return switch (kind) {
            case "chest" -> "상자";
            case "trapped_chest" -> "덫 상자";
            case "barrel" -> "통";
            case "hopper" -> "깔때기";
            case "furnace" -> "화로";
            case "blast_furnace" -> "용광로";
            case "smoker" -> "훈연기";
            case "dispenser" -> "발사기";
            case "dropper" -> "공급기";
            case "brewing_stand" -> "양조기";
            case "crafter" -> "제작기";
            case "decorated_pot" -> "장식 단지";
            case "chiseled_bookshelf" -> "조각된 책장";
            case "lectern" -> "독서대";
            default -> kind;
        };
    }

    // ------------------------------------------------------------------------------------------
    // Everyone: the daily record
    // ------------------------------------------------------------------------------------------

    @Override
    public void newDay(int day, long dayStart) {
        dailyPass(day, "05시 하루 기록");
    }

    /** Every player with an account, one after the other (a pause between players), then the day's rows in one transaction. */
    void dailyPass(int day, String why) {
        if (passRunning) return;
        passRunning = true;
        List<UUID> all = new ArrayList<>(core.economy().balances().keySet());
        long gap = Math.max(0, eco.getConfig().getLong("admin-assets.player-gap-ms"));
        long started = System.currentTimeMillis();
        List<Jumps.Row> rows = java.util.Collections.synchronizedList(new ArrayList<>());
        List<Integer> counts = java.util.Collections.synchronizedList(new ArrayList<>());
        eco.getLogger().info("[관리자 자산] " + why + ": " + all.size() + "명 계산 시작 (" + day + "일차)");
        next(all, 0, day, gap, rows, counts, started);
    }

    private void next(List<UUID> all, int i, int day, long gap, List<Jumps.Row> rows, List<Integer> counts, long started) {
        if (!eco.isEnabled()) {
            passRunning = false;
            return;
        }
        if (i >= all.size()) {
            store.saveDaily(day, new ArrayList<>(rows), new ArrayList<>(counts)).whenComplete((x, t) -> {
                passRunning = false;
                passState = day + "일차 " + all.size() + "명, " + (System.currentTimeMillis() - started) / 1000 + "초";
                if (t != null) eco.getLogger().log(Level.WARNING, "[관리자 자산] 하루 기록 저장 실패", t);
                else eco.getLogger().info("[관리자 자산] 하루 기록 끝: " + passState);
            });
            return;
        }
        passState = "계산 중 " + i + " / " + all.size();
        UUID u = all.get(i);
        collect(u, false, false).whenComplete((s, t) -> {
            if (s != null) {
                for (Assets.Category c : Assets.Category.values()) {
                    Assets.Part p = s.parts().get(c);
                    if (p == null || p.value() == 0 && p.items() == 0) continue;
                    rows.add(new Jumps.Row(day, u, c.id(), p.value()));
                    counts.add(p.items());
                }
            } else if (t != null) eco.getLogger().log(Level.FINE, "[관리자 자산] " + u + " 계산 실패", t);
            worker.schedule(() -> next(all, i + 1, day, gap, rows, counts, started), gap, TimeUnit.MILLISECONDS);
        });
    }

    private void loadSummaries() {
        store.lastDay().thenCompose(last -> last == null || last <= 0 ? CompletableFuture.completedFuture(List.<Jumps.Row>of()) : store.daily(last))
                .thenAccept(rows -> {
                    Map<UUID, Map<Assets.Category, Long>> by = new HashMap<>();
                    int day = 0;
                    for (Jumps.Row r : rows) {
                        Assets.Category c = Assets.Category.of(r.category());
                        if (c == null) continue;
                        by.computeIfAbsent(r.player(), k -> new EnumMap<>(Assets.Category.class)).put(c, r.value());
                        day = Math.max(day, r.day());
                    }
                    long at = day == 0 ? 0 : startOf(day);
                    by.forEach((u, v) -> summaries.putIfAbsent(u, new Summary(u, at, v, 0, false)));
                }).exceptionally(t -> {
                    eco.getLogger().log(Level.WARNING, "[관리자 자산] 하루 기록 읽기 실패", t);
                    return null;
                });
    }

    long startOf(int day) {
        Days d = eco.calendar().days();
        long now = System.currentTimeMillis();
        return d.dayStart(now) - (long) (eco.calendar().day() - day) * Days.DAY;
    }

    String date(long ms) {
        return ms <= 0 ? "-" : DateTimeFormatter.ofPattern("MM.dd HH:mm", Locale.KOREAN).format(Instant.ofEpochMilli(ms).atZone(eco.calendar().days().zone()));
    }

    /** How many days the server calendar runs ahead of real time (the testing skip-day). */
    int calendarOffset() {
        return (int) eco.kv().getLong("calendar.offset", 0);
    }

    /** The REAL date of an economy day ("MM.dd", "?" = cannot be told): the calendar can run ahead of it (calendar.offset). */
    String dayLabel(int day) {
        return dev.stsv.economy.stats.RealDates.date(eco.work() == null ? null : eco.work().realDate(day));
    }

    public List<Summary> ranking() {
        List<Summary> out = new ArrayList<>(summaries.values());
        out.sort(java.util.Comparator.comparingLong(Summary::total).reversed());
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // The web page
    // ------------------------------------------------------------------------------------------

    private <T> CompletableFuture<T> onMain(Supplier<T> s) {
        CompletableFuture<T> f = new CompletableFuture<>();
        Runnable r = () -> {
            try {
                f.complete(s.get());
            } catch (Throwable t) {
                f.completeExceptionally(t);
            }
        };
        if (Bukkit.isPrimaryThread()) r.run();
        else if (!eco.isEnabled()) f.completeExceptionally(new IllegalStateException("plugin disabled"));
        else Bukkit.getScheduler().runTask(eco, r);
        return f;
    }

    /** What the list needs from the main thread: names, today. */
    private record ListSnap(List<Summary> sums, Map<UUID, String> names, int today) {}

    private CompletableFuture<ListSnap> listSnap() {
        int today = eco.calendar().day();
        return CompletableFuture.supplyAsync(() -> {
            // names off the main thread (an offline one may come from their saved file)
            List<Summary> sums = ranking();
            Map<UUID, String> names = new HashMap<>();
            for (Summary s : sums) names.put(s.player(), Names.real(s.player()));
            return new ListSnap(sums, names, today);
        }, worker);
    }

    /** The 자산 tab's data: ranking with categories, each one's daily totals, the flagged changes and moves. */
    public CompletableFuture<String> listJson() {
        return listSnap().thenCompose(ls -> history(ls).thenApply(h -> AssetJson.list(ls.sums(), ls.names(), h, ls.today(), this)));
    }

    /** History: the daily rows of the last days, the flags, the moves. */
    record History(int from, List<Jumps.Row> rows, List<Jumps.Jump> jumps, List<Jumps.Flagged> moves, Set<UUID> alts, Map<UUID, String> names) {}

    private CompletableFuture<History> history(ListSnap ls) {
        int days = Math.clamp(eco.getConfig().getInt("admin-assets.history-days"), 2, 120);
        int from = Math.max(1, ls.today() - days + 1);
        long minJump = eco.getConfig().getLong("admin-assets.jump-min-gold");
        double pct = eco.getConfig().getDouble("admin-assets.jump-pct");
        long minMove = eco.getConfig().getLong("admin-assets.transfer-min-gold");
        long fromTs = startOf(from);
        Days dd = eco.calendar().days();
        return store.daily(from).thenCombine(core.db().async(c -> {
            Set<UUID> alts = new java.util.HashSet<>();
            for (String s : q(c, new ArrayList<>(), "부계정", "SELECT player FROM stsv_alt_allow", rs -> rs.getString(1))) alts.add(UUID.fromString(s));
            List<Jumps.Move> lines = new ArrayList<>();
            if (!alts.isEmpty()) {
                for (Object[] r : q(c, new ArrayList<>(), "송금", "SELECT at, from_player, to_player, amount FROM ledger WHERE kind = 'TRANSFER' AND reverted = 0 "
                        + "AND at >= ? AND from_player IS NOT NULL AND to_player IS NOT NULL", rs -> new Object[]{rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4)}, fromTs)) {
                    UUID a = UUID.fromString((String) r[1]), b = UUID.fromString((String) r[2]);
                    if (alts.contains(a) || alts.contains(b)) lines.add(new Jumps.Move(dd.day((Long) r[0]), a, b, (Long) r[3], 1));
                }
            }
            return new Object[]{alts, lines};
        }), (rows, x) -> {
            @SuppressWarnings("unchecked") Set<UUID> alts = (Set<UUID>) x[0];
            @SuppressWarnings("unchecked") List<Jumps.Move> lines = (List<Jumps.Move>) x[1];
            return new History(from, rows, Jumps.jumps(rows, minJump, pct), Jumps.flagged(Jumps.moves(lines), alts, minMove), alts, ls.names());
        }).thenCompose(h -> {
            // names of people in the history or the moves that are not in the ranking
            Set<UUID> missing = new java.util.HashSet<>();
            for (Jumps.Row r : h.rows()) if (!h.names().containsKey(r.player())) missing.add(r.player());
            for (Jumps.Flagged f : h.moves()) {
                if (!h.names().containsKey(f.move().from())) missing.add(f.move().from());
                if (!h.names().containsKey(f.move().to())) missing.add(f.move().to());
            }
            if (missing.isEmpty()) return CompletableFuture.completedFuture(h);
            return CompletableFuture.supplyAsync(() -> {
                Map<UUID, String> n = new HashMap<>(h.names());
                for (UUID u : missing) n.put(u, Names.real(u));
                return new History(h.from(), h.rows(), h.jumps(), h.moves(), h.alts(), n);
            }, worker);
        });
    }

    /** One player's detail, looked at now (cached a minute), with their daily totals per category. */
    public CompletableFuture<String> playerJson(UUID u) {
        int from = Math.max(1, eco.calendar().day() - Math.clamp(eco.getConfig().getInt("admin-assets.history-days"), 2, 120) + 1);
        CompletableFuture<List<Jumps.Row>> rows = core.db().async(c -> Db.query(c,
                "SELECT day, player, category, value FROM eco_asset_daily WHERE player = ? AND day >= ? ORDER BY day",
                rs -> new Jumps.Row(rs.getInt(1), UUID.fromString(rs.getString(2)), rs.getString(3), rs.getLong(4)), u.toString(), from));
        return view(u).thenCombine(rows, (s, r) -> AssetJson.withHistory(AssetJson.detail(s, this::date), r, this));
    }

    /** For the exported file: the list and every detail made so far (no look is started for it). */
    public CompletableFuture<String> exportScript() {
        return listJson().thenApply(list -> {
            StringBuilder sb = new StringBuilder("window.STSV_ASSETS={\"list\":").append(list).append(",\"players\":{");
            boolean first = true;
            for (Map.Entry<UUID, String> e : details.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append('"').append(e.getKey()).append("\":").append(e.getValue());
            }
            return sb.append("}};").toString();
        });
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 자산
    // ------------------------------------------------------------------------------------------

    private List<String> complete(CommandSender s, String[] args) {
        List<String> out = new ArrayList<>(List.of("순위", "갱신", "상태"));
        for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        String last = args.length == 0 ? "" : args[args.length - 1];
        return out.stream().filter(x -> x.startsWith(last)).toList();
    }

    private void command(CommandSender s, String[] args) {
        if (args.length == 0) {
            s.sendMessage(Text.msg("<gray>/관리자 자산 <플레이어> · 순위 [개수] · 갱신 · 상태"));
            return;
        }
        switch (args[0]) {
            case "순위" -> rankChat(s, args.length > 1 && args[1].matches("\\d{1,3}") ? Math.clamp(Integer.parseInt(args[1]), 1, 100) : 10);
            case "갱신" -> {
                if (passRunning) {
                    s.sendMessage(Text.msg("<yellow>이미 계산 중입니다: " + passState));
                    return;
                }
                int n = startPass();
                dailyPass(eco.calendar().day(), "관리자 요청 (" + s.getName() + ")");
                s.sendMessage(Text.msg("<green>모두의 자산을 다시 계산합니다 (한 명씩 천천히, 오늘 기록을 덮어씀). 불러와진 보관함 청크 " + n + "개도 다시 봅니다."));
            }
            case "상태" -> status(s);
            default -> open(s, args[0]);
        }
    }

    private void status(CommandSender s) {
        TickBudget.Stats st = budget.stats();
        s.sendMessage(Text.msg("<gold>[관리자 자산] 상태"));
        s.sendMessage(Text.msg(String.format(Locale.ROOT, "<white> 틱 예산 %.2f ms · 대기 %d (배경 %d) · 바쁜 틱 %d/%d · 평균 %.0f µs · 최대 틱 %.0f µs · 최대 한 단계 %.0f µs · 버림 %d",
                budgetNanos / 1e6, budget.pending(), budget.pendingBackground(), st.busyTicks(), st.ticks(), st.avgBusyMicros(),
                st.maxTickNanos() / 1e3, st.maxStepNanos() / 1e3, st.dropped())));
        s.sendMessage(Text.msg("<white> 놓은 사람 기록 " + containers.placedCount() + "곳 · 아는 보관함 " + containers.knownCount() + "개 · 본 횟수 "
                + containers.looked() + " · 저장 " + containers.written() + " · 그대로 " + containers.skipped() + " · 쓰기 대기 " + store.queued()));
        s.sendMessage(Text.msg("<white> 한 사람 접속 정보 읽기 " + liveTime.text() + " · 보관함 하나 보기 " + lookTime.text()));
        s.sendMessage(Text.msg("<white> 새벽 훑기 남은 청크 " + passSteps.size() + " · 하루 기록: " + (passRunning ? "<yellow>" : "<gray>") + (passState.isEmpty() ? "아직 없음" : passState)));
        budget.resetStats();
        liveTime.reset();
        lookTime.reset();
    }

    private void rankChat(CommandSender s, int n) {
        List<Summary> all = ranking();
        if (all.isEmpty()) {
            s.sendMessage(Text.msg("<gray>아직 기록이 없습니다. /관리자 자산 갱신 으로 계산하세요 (몇 분 걸림)."));
            return;
        }
        List<Summary> top = all.subList(0, Math.min(n, all.size()));
        // names off the main thread (an offline one may come from their saved file)
        CompletableFuture.supplyAsync(() -> top.stream().map(m -> Names.real(m.player())).toList(), worker).thenAccept(names -> sync(() -> {
            s.sendMessage(Text.msg("<gold>[관리자 자산] 총자산 순위 (상위 " + top.size() + " / " + all.size() + "명)"));
            for (int i = 0; i < top.size(); i++) {
                Summary m = top.get(i);
                StringBuilder parts = new StringBuilder();
                m.values().entrySet().stream().filter(e -> e.getValue() > 0).sorted(Map.Entry.<Assets.Category, Long>comparingByValue().reversed()).limit(3)
                        .forEach(e -> parts.append(parts.isEmpty() ? "" : ", ").append(e.getKey().ko).append(' ').append(String.format("%,d", e.getValue())));
                s.sendMessage(Text.msg("<white>" + (i + 1) + ". <yellow>" + esc(names.get(i)) + "</yellow> <green>" + String.format("%,d G", m.total())
                        + "</green> <gray>(" + esc(parts.toString()) + ") · " + date(m.at()) + (m.fresh() ? "" : " 하루 기록")));
            }
        }));
    }

    private void open(CommandSender s, String name) {
        UUID u = resolve(name);
        if (u == null) {
            s.sendMessage(Text.msg("<red>그런 플레이어를 모릅니다: " + esc(name)));
            return;
        }
        s.sendMessage(Text.msg("<gray>" + esc(name) + " 의 자산을 모으는 중..."));
        long t0 = System.nanoTime();
        view(u).whenComplete((sheet, err) -> sync(() -> {
            if (err != null || sheet == null) {
                s.sendMessage(Text.msg("<red>자산을 모으지 못했습니다: " + (err == null ? "?" : esc(String.valueOf(err.getMessage())))));
                eco.getLogger().log(Level.WARNING, "[관리자 자산]", err);
                return;
            }
            if (s instanceof Player p) gui.open(p, sheet);
            else {
                s.sendMessage(Text.msg("<white>" + esc(sheet.name()) + " 총 " + String.format("%,d G", sheet.total()) + " (물건 " + sheet.items() + "개)"));
                for (Assets.Part part : sheet.parts().values()) {
                    boolean place = part.category() == Assets.Category.INVENTORY || part.category() == Assets.Category.ENDER;
                    if (place && part.note() != null) s.sendMessage(Text.msg("<dark_gray>  (" + part.category().ko + ": " + esc(part.note()) + ")"));
                    if (part.value() == 0 && part.items() == 0) continue;
                    s.sendMessage(Text.msg("<gray> " + part.category().ko + ": " + String.format("%,d G", part.value()) + " · " + part.items() + "개"
                            + (part.unpriced() > 0 ? " (값 없음 " + part.unpriced() + ")" : "")));
                }
            }
            eco.getLogger().fine("[관리자 자산] " + sheet.name() + " 모으기 " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        }));
    }

    static String esc(String s) {
        return net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(s == null ? "" : s);
    }

    private static UUID resolve(String name) {
        Player p = Bukkit.getPlayerExact(name);
        if (p != null) return p.getUniqueId();
        var nick = Names.byNickname(name);
        if (nick.isPresent()) return nick.get();
        OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(name);
        if (op != null) return op.getUniqueId();
        try {
            return UUID.fromString(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** /관리자 자산 상태 numbers (tests and the log). */
    public TickBudget.Stats stats() {
        return budget.stats();
    }

    Map<UUID, Summary> summaries() {
        return summaries;
    }

    static Map<String, String> categoryNames() {
        Map<String, String> m = new LinkedHashMap<>();
        for (Assets.Category c : Assets.Category.values()) m.put(c.id(), c.ko);
        return m;
    }
}
