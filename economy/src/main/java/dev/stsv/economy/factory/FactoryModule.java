package dev.stsv.economy.factory;

import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.economy.EconomyStore;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.calendar.DailyListener;
import dev.stsv.economy.dock.DockGoods;
import dev.stsv.economy.hwatu.hall.HallBuilder;
import dev.stsv.economy.hwatu.hall.HallLayout;
import dev.stsv.economy.land.ChunkPos;
import dev.stsv.economy.land.Land;
import dev.stsv.economy.road.RoadPreview;
import dev.stsv.economy.util.Items;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 5세대 회사 · 공장 (README "회사 · 공장", 1차).
 *
 * <ul>
 *   <li><b>설립</b>: /회사 설립 &lt;직업&gt; &lt;이름&gt; [색] gives a 공장 설계도 (nothing paid yet). Held in the hand it shows
 *       the lot on the owner's land (3 x 2 chunks on the chunk grid, only its holder sees it): each chunk green (mine, the
 *       ground within reach) or red, the lot's edges and corners, the gate. Right-click turns it, sneak + right-click
 *       fixes it (walk round and look); fixed, right-click shows what it costs and clears, with [짓기] · [실제 모습] · [취소].
 *       [짓기] checks it all again, takes the money and the job's 4세대 material, and builds (FactoryBuilder).</li>
 *   <li><b>공정 네 칸</b> ({@link FactoryWork}): the 입고장 (goods in), ① 투입구 (the next pallet's goods onto the line), ② 가공기
 *       (a batch, its timing gauge on a boss bar: stop the marker in the green), ③ 포장대 (take the dented boxes out, tape),
 *       ④ 적재 (the forklift: carry the full pallet to the 출하장), the 출하 랙 (pallets out as items), the 사무실 desk.</li>
 *   <li><b>금고 · 유지비</b>: the daily upkeep is burnt from the 금고 at 05:00; short of it, the line stops till it is filled.</li>
 *   <li><b>이전</b>: /회사 이전 takes the factory away (the ground put back) and gives the blueprint again: free within
 *       found.move-free-hours of building, else found.move-cost of the founding cost.</li>
 * </ul>
 * Pallets sell only at an export port (a 하역장 of kind 수출항, DockModule): {@link #exportGoods}, {@link #palletWeights}.
 */
public final class FactoryModule extends EcoModule implements DailyListener, dev.stsv.economy.calendar.WeeklyListener {

    public static final String BLUEPRINT = "economy:factory_blueprint";
    /** 대형 카고 트럭: the company's truck (sold at the office; only pallets go through a terminal in it). */
    public static final String CARGO_TRUCK = "economy:cargo_truck";
    /**
     * The five 대형 카고 트럭 (items/factory.yml, models/factory_vehicles.py STYLES): the same truck, five looks, picked at
     * /회사 트럭. Key -> its message key (the look's words).
     */
    public static final Map<String, String> TRUCKS;

    static {
        Map<String, String> t = new LinkedHashMap<>();
        t.put(CARGO_TRUCK, "factory.truck-look-white");
        t.put("economy:cargo_truck_bonnet", "factory.truck-look-bonnet");
        t.put("economy:cargo_truck_curtain", "factory.truck-look-curtain");
        t.put("economy:cargo_truck_retro", "factory.truck-look-retro");
        t.put("economy:cargo_truck_black", "factory.truck-look-black");
        TRUCKS = java.util.Collections.unmodifiableMap(t);
    }

    /** The beds that take 팔레트 and 수입 원자재 besides the 대형 카고 트럭 (factory.yml carriers: the 4세대 trucks and vans up). */
    private volatile Set<String> carriers = Set.of();

    /** Why this stack may not go into the bed of this vehicle (its item key): factory goods ride only in the carriers. */
    private net.kyori.adventure.text.Component bedRefusal(String vehicle, ItemStack it) {
        if (!isFactoryGoods(it) || isCargoTruck(vehicle) || carriers.contains(vehicle)) return null;
        return Lang.mm("factory.bed-no-pallets");
    }

    /** Is this item one of the 대형 카고 트럭? */
    public static boolean isCargoTruck(String id) {
        return id != null && TRUCKS.containsKey(id);
    }
    /** 수입 원자재 상자 (3단계부터): bought at a 수출항, fills up to 80% of a 모듬 팔레트 (factory.yml import). */
    public static final String IMPORT = FactoryWork.IMPORT;
    /** The 수입 원자재 상자 from before 3.167.0 (원료값 10만): still taken, as FactoryWork.LEGACY_CRATES new ones. */
    public static final String OLD_IMPORT = FactoryWork.OLD_IMPORT;
    /** On a blueprint: the factory's job, name, colour; who moves theirs with it; a test blueprint (nothing paid). */
    static final NamespacedKey BP_JOB = new NamespacedKey("economy", "factory_job"), BP_NAME = new NamespacedKey("economy", "factory_name"),
            BP_COLOR = new NamespacedKey("economy", "factory_color"), BP_MOVE = new NamespacedKey("economy", "factory_move"),
            BP_FREE = new NamespacedKey("economy", "factory_free"), BP_SECOND = new NamespacedKey("economy", "factory_second"), BP_OWNER = new NamespacedKey("economy", "factory_owner");
    /** On a pallet: whose company made it. */
    public static final NamespacedKey PALLET_OWNER = new NamespacedKey("economy", "pallet_owner");
    /** On what only one player sees (the preview) and on the pallet's boxes: not saved. */
    static final NamespacedKey SHOWN = new NamespacedKey("economy", "factory_shown");

    private FactorySpec spec = FactorySpec.NONE;
    private CompanyStore store;
    /** the 수출 게시판 (주간 수출 계약) */
    ContractDesk desk;
    FactoryOffice offices;
    /** 2단계 컨베이어: seconds since the last automatic step, by owner; when an owner was last online (ms) */
    private final Map<UUID, Integer> autoClock = new HashMap<>();
    /** lines 2 and 3: seconds since their last step, by owner */
    private final Map<UUID, int[]> lineClock = new HashMap<>();
    /** factories whose rebuild to today's look could not start (tried again after a restart) */
    private final Set<UUID> rebuildFailed = new java.util.HashSet<>();
    /** the piles in the 입고장, the 적재 임시 보관 and the 출하 물품 yard, the parked forklift */
    private final FactoryYard yard = new FactoryYard(this);
    private final Map<UUID, Long> lastSeen = new HashMap<>();
    /** with two companies: is /회사 about the 2번째 공장 now (the last one touched)? */
    private final Map<UUID, Boolean> onSecond = new HashMap<>();
    /** ② 가공기 hits in a row, by company (not saved: a run is one sitting) */
    private final Map<UUID, Integer> streaks = new HashMap<>();
    /** the 직원 seen at the lines */
    private final FactoryStaff staff = new FactoryStaff(this);
    private final FactoryBelt belt = new FactoryBelt(this);
    /** the 직원 on the forklift: ④ → 적재 임시 보관 → 출하장 */
    final FactoryHaul haul = new FactoryHaul(this);
    final FactoryBuyer buyer = new FactoryBuyer(this);
    final FactoryGuard guard = new FactoryGuard(this);
    /** 수입 원자재: one crate's raw value, its price (× value), the most of a 모듬 팔레트 it may fill, how near a 수출항 it is bought */
    private long importValue = 100_000;
    /** 회사 부품 (factory.yml parts) */
    private Parts parts = Parts.NONE;
    private double importPrice = 0.9, importShare = 0.8;
    private int importNear = 64;
    private final Map<UUID, Company> companies = new LinkedHashMap<>();
    /** every station's world block -> its company and role */
    private final Map<Pos, Hit> stations = new HashMap<>();
    private FactoryBuilder job;
    private final Map<UUID, Preview> previews = new HashMap<>();
    private final Map<UUID, Gauging> gauges = new HashMap<>();
    private final Map<UUID, Carry> carries = new HashMap<>();
    /** the boxes on each company's pallet spot (not saved) */
    private final Map<UUID, List<org.bukkit.entity.Display>> stacks = new HashMap<>();
    private final Set<UUID> dirty = new java.util.HashSet<>();
    private volatile Map<String, Double> base = Map.of();
    private Map<String, Set<String>> mixable = Map.of();

    record Pos(String world, int x, int y, int z) {
        static Pos of(Block b) {
            return new Pos(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
        }
    }

    record Hit(UUID owner, FactoryLayout.Role role, int line) {}

    public FactoryModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "eco-factory";
    }

    @Override
    protected void start() {
        store = new CompanyStore(core.db());
        store.init();
        reload();
        for (Company c : store.loadAll()) {
            companies.put(c.owner, c);
            try {
                if (c.more.containsKey("seen")) lastSeen.put(c.boss, Long.parseLong(c.more.get("seen")));
            } catch (NumberFormatException ignored) {
                // no last seen: the line waits for its owner
            }
        }
        reindex();
        if (core.vehicles() != null) core.vehicles().cargoAccept(this::bedRefusal);
        desk = new ContractDesk(this, eco, core);
        offices = new FactoryOffice(this);
        desk.load(store.loadState());
        eco.calendar().onDaily(this);
        eco.calendar().onWeekly(this);
        every(2, this::frame);
        every(20, this::second);
        every(20 * 60, this::autoInTick);
        every(20 * 60, this::freightTick);
        every(20 * 60, () -> desk.settle(System.currentTimeMillis()));   // each contract ends at its own hour
        every(100, this::flush);
    }

    @Override
    protected void stop() {
        if (core.vehicles() != null) core.vehicles().cargoAccept(null);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof StockView v) absorb(p, v);
        }
        for (UUID u : new ArrayList<>(previews.keySet())) endPreview(u);
        for (UUID u : new ArrayList<>(gauges.keySet())) endGauge(u, false);
        for (UUID u : new ArrayList<>(carries.keySet())) endCarry(u, null);
        haul.clearAll();
        buyer.clearAll();
        staff.clearAll();
        belt.clearAll();
        yard.clearAll();
        for (List<org.bukkit.entity.Display> l : stacks.values()) l.forEach(Entity::remove);
        stacks.clear();
        if (job != null) job.cancel();
        for (Company c : companies.values()) store.save(c);
        dirty.clear();
    }

    @Override
    public void reload() {
        List<String> problems = new ArrayList<>();
        spec = FactorySpec.parse(eco.data("factory.yml"), problems);
        problems.forEach(p -> eco.getLogger().warning("[factory.yml] " + p));
        carriers = Set.copyOf(eco.data("factory.yml").getStringList("carriers"));
        // built whole, then set: the assets thread reads it (goodsValue, stockValue)
        Map<String, Double> b = FactorySpec.withReference(new HashMap<>(FactorySpec.bases(eco.shop().catalog())), eco.data("jobs.yml"));
        var imp = eco.data("factory.yml").getConfigurationSection("import");
        importValue = imp == null ? 100_000 : Math.max(1000, imp.getLong("value", 100_000));
        importPrice = imp == null ? 0.9 : Math.clamp(imp.getDouble("price", 0.9), 0.1, 5);
        importShare = imp == null ? 0.8 : Math.clamp(imp.getDouble("share", 0.8), 0, 1);
        importNear = imp == null ? 64 : Math.max(8, imp.getInt("near", 64));
        b.put(IMPORT, (double) importValue);
        b.put(OLD_IMPORT, (double) importValue * FactoryWork.LEGACY_CRATES);
        List<String> partProblems = new ArrayList<>();
        parts = Parts.parse(eco.data("factory.yml").getConfigurationSection("parts"), partProblems);
        partProblems.forEach(x -> eco.getLogger().warning("[factory.yml] " + x));
        for (Parts.Part pt : parts.all().values()) if (pt.value() > 0) b.putIfAbsent(pt.id(), (double) pt.value());
        base = b;
        DockGoods goods = DockGoods.of(eco.machines().specs(), eco.shop().catalog(), 1);
        Map<String, Set<String>> m = new HashMap<>();
        for (FactorySpec.Kind k : spec.kinds().values()) m.put(k.job(), FactorySpec.mixable(k, eco.machines().specs(), goods));
        mixable = m;
    }

    public FactorySpec spec() {
        return spec;
    }

    /** What an export port buys (every pallet, at its export value) at the export ratio. */
    public DockGoods exportGoods() {
        return spec.exportGoods(base);
    }

    /** Every pallet's weight in a bed. */
    public Map<String, Double> palletWeights() {
        Map<String, Double> w = new HashMap<>(spec.weights(base));
        w.put(IMPORT, importValue / spec.export().valuePerWeight());
        w.put(OLD_IMPORT, importValue * FactoryWork.LEGACY_CRATES / spec.export().valuePerWeight());
        return w;
    }

    public Company company(UUID owner) {
        return companies.get(owner);
    }

    public java.util.Collection<Company> companies() {
        return companies.values();
    }

    CompanyStore store() {
        return store;
    }

    /**
     * 관리자 자산: what a boss's companies (1공장 · 2공장) hold now, as copies. Main thread (the companies change there);
     * valued afterwards on the assets thread.
     */
    public List<CompanyGoods> goods(UUID boss) {
        List<CompanyGoods> out = new ArrayList<>();
        for (Company c : companies.values()) {
            if (!boss.equals(c.boss)) continue;
            Map<String, Integer> stock = new java.util.TreeMap<>(), rack = new java.util.TreeMap<>(), forks = new java.util.TreeMap<>();
            List<CompanyGoods.Making> making = new ArrayList<>();
            for (int i = 1; i <= 3; i++) {
                FactoryWork w = c.line(i);
                w.stock.forEach((id, n) -> stock.merge(id, n, Integer::sum));
                w.rack.forEach((id, n) -> rack.merge(id, n, Integer::sum));
                if (w.busy()) making.add(new CompanyGoods.Making(i, spec.productName(c.job, w.loaded), FactorySpec.palletId(c.job, w.loaded, 1),
                        w.value, w.processed, w.batches));
            }
            // on the forks: out of the 적재 임시 보관 already (line 1's own, LINE1, is still the line's)
            for (Carry k : carries.values()) {
                if (k.company != c) continue;
                for (String id : k.loads) if (!id.equals(LINE1)) forks.merge(id, 1, Integer::sum);
            }
            long deposits = 0;
            for (Contracts.Deal d : c.deals) deposits += d.deposit();
            HallLayout.Site s = c.site;
            out.add(new CompanyGoods(c.name, c.second(), s == null ? null : s.world(), s == null ? 0 : s.x(), s == null ? 0 : s.y(),
                    s == null ? 0 : s.z(), stock, rack, new java.util.TreeMap<>(c.hold), new java.util.TreeMap<>(c.pile), forks, making,
                    c.vault, deposits, c.deals.size()));
        }
        return out;
    }

    /**
     * 관리자 자산: the worth of one factory good the shop does not buy, 0 for anything else. A pallet: what a 수출항 pays for
     * it (its export value × export.ratio, no contract bonus); a 수입 원자재 상자 and a 회사 부품: their 원료값.
     */
    public double goodsValue(String id) {
        if (id == null) return 0;
        if (FactorySpec.pallet(id) != null) return spec.exportValue(id, base) * spec.export().ratio();
        if (id.equals(IMPORT) || id.equals(OLD_IMPORT) || parts.all().containsKey(id)) return base.getOrDefault(id, 0.0);
        return 0;
    }

    /** 관리자 자산: a good in the 입고장 at what the office counts it (the shop's base, else the jobs.yml 거래 참고가). */
    public double stockValue(String id) {
        return base.getOrDefault(id, 0.0);
    }

    /** A pallet's 원료값 (its product's, whatever the quality), 0 when it is not one. */
    long rawOf(String palletId) {
        FactorySpec.Pallet pl = FactorySpec.pallet(palletId);
        return pl == null ? 0 : spec.raw(pl.job(), pl.size(), base);
    }

    String productName(Contracts.Offer o) {
        return spec.productName(o.job(), o.size());
    }


    @Override
    public void newWeek(int week, long weekStart) {
        if (desk == null) return;
        desk.settle(System.currentTimeMillis());
        boardNews();
    }

    void changed(Company c) {
        dirty.add(c.owner);
    }

    /** Every day at 05:00 a new 수출 계약 board (once, whichever of the day and week turns comes first). */
    private void boardNews() {
        if (!desk.refresh()) return;
        for (Player p : Bukkit.getOnlinePlayers()) if (companies.containsKey(p.getUniqueId())) p.sendMessage(Lang.msg("factory.board-new"));
    }

    private void flush() {
        for (UUID u : dirty) {
            Company c = companies.get(u);
            if (c != null) store.save(c);
        }
        dirty.clear();
    }

    private void reindex() {
        stations.clear();
        for (Company c : companies.values()) {
            if (!standing(c)) continue;
            for (FactoryLayout.Station s : layout(c).stations()) {
                int[] w = c.site.block(s.x(), s.y(), s.z());
                stations.put(new Pos(c.site.world(), w[0], w[1], w[2]), new Hit(c.owner, s.role(), s.line()));
            }
        }
    }

    /** A factory screen's title: its steel panel (menus/factory.yml) and its words, {placeholders} filled. */
    Component screenTitle(String menu, String... kv) {
        String t = core.menus().menu("economy:" + menu).map(m -> m.backgroundPrefix() + m.title()).orElse("<dark_gray>" + menu);
        for (int i = 0; i + 1 < kv.length; i += 2) t = t.replace("{" + kv[i] + "}", kv[i + 1]);
        return dev.stsv.core.util.Text.mm(t);
    }

    dev.stsv.economy.EcoPlugin eco() {
        return eco;
    }

    boolean isBuilding(Company c) {
        return building(c.owner);
    }

    /** A pallet shipped by the staff: they cheer. */
    private void staffCheer(Company c) {
        staff.worked(c, "ship");
    }

    private boolean building(UUID owner) {
        return job != null && job.running() && job.owner().equals(owner);
    }

    // ==========================================================================================
    // /회사
    // ==========================================================================================

    public void command(Player p, String[] a) {
        String sub = a.length == 0 ? "정보" : a[0];
        switch (sub) {
            case "설립" -> found(p, a, false);
            case "2공장" -> {
                Company two = second(p.getUniqueId());
                if (two == null) found(p, a, true);
                else {
                    onSecond.put(p.getUniqueId(), true);
                    offices.open(p, two);
                }
            }
            case "1공장" -> {
                Company one = companies.get(p.getUniqueId());
                if (one == null) p.sendMessage(Lang.msg("factory.none"));
                else {
                    onSecond.put(p.getUniqueId(), false);
                    offices.open(p, one);
                }
            }
            case "이전" -> move(p);
            case "금고" -> vault(p, a);
            case "주문" -> {
                Company c = mine(p);
                if (c != null) order(p, c, a.length > 1 ? FactorySpec.Size.of(a[1]) : null);
            }
            case "계약" -> {
                Company c = mine(p);
                if (c != null) desk.open(p, c);
            }
            case "증축" -> {
                Company c = mine(p);
                if (c != null) upgrade(p, c, a.length > 1 && a[1].equals("확인"));
            }
            case "수입" -> {
                Company c = mine(p);
                if (c != null) buyImport(p, c, a.length > 1 ? a[1] : null);
            }
            case "화물차" -> {
                Company c = mine(p);
                if (c != null) freightToggle(p, c);
            }
            case "설비" -> {
                Company c = mine(p);
                if (c != null) equipment(p, c, a.length > 1 ? a[1] : null);
            }
            case "부품" -> {
                Company c = mine(p);
                if (c != null) parts(p, c, a);
            }
            case "트럭" -> {
                Company c = mine(p);
                if (c != null) truck(p, c, a.length > 1 && a[1].equals("확인"));
            }
            case "자동입고" -> {
                Company c = mine(p);
                if (c != null) autoIn(p, c);
            }
            case "부지" -> {
                Company c = mine(p);
                if (c != null) grow(p, c, a.length > 1 && a[1].equals("확인"));
            }
            case "도움말" -> p.sendMessage(Lang.msg("factory.usage"));
            default -> {
                Company c = current(p);
                if (c == null) {
                    p.sendMessage(Lang.msg("factory.none"));
                    kinds(p);
                } else if (a.length == 0) offices.open(p, c);   // the 사무실 screen; /회사 정보: the same in chat
                else office(p, c);
            }
        }
    }

    public List<String> complete(String[] a) {
        if (a.length == 1) return List.of("정보", "설립", "2공장", "1공장", "이전", "금고", "주문", "계약", "증축", "수입", "설비", "화물차", "부품", "트럭", "자동입고", "부지", "도움말");
        if (a.length == 2 && (a[0].equals("설립") || a[0].equals("2공장"))) return jobWords();
        if (a.length == 4 && (a[0].equals("설립") || a[0].equals("2공장"))) return new ArrayList<>(spec.colors().keySet());
        if (a.length == 2 && a[0].equals("금고")) return List.of("넣기", "빼기");
        if (a.length == 2 && a[0].equals("주문")) return List.of("소", "중", "대", "기본", "중급", "고급");
        return List.of();
    }

    private List<String> jobWords() {
        List<String> out = new ArrayList<>();
        for (String j : spec.kinds().keySet()) out.add(jobName(j));
        return out;
    }

    String jobName(String job) {
        var j = eco.jobs().spec().jobs().get(job);
        return j == null ? job : j.name();
    }

    private String jobOf(String word) {
        for (String j : spec.kinds().keySet()) if (j.equalsIgnoreCase(word) || jobName(j).equals(word)) return j;
        for (Map.Entry<String, FactorySpec.Kind> e : spec.kinds().entrySet()) {
            if (e.getValue().shortName().equals(word) || e.getValue().name().replace(" ", "").equals(word.replace(" ", ""))) return e.getKey();
        }
        return null;
    }

    private Company mine(Player p) {
        Company c = current(p);
        if (c == null) p.sendMessage(Lang.msg("factory.none"));
        return c;
    }

    /** A boss's 2번째 공장 (null: none). */
    public Company second(UUID boss) {
        return companies.get(Company.secondKey(boss));
    }

    /**
     * The company /회사 means for this player: with two, the one whose lot they stand on, else the one they last touched
     * (a station, /회사 1공장 · 2공장).
     */
    /** /직원's 사무실로: the 사무실 screen of the factory the boss is at. */
    public void openOffice(Player p) {
        Company c = current(p);
        if (c == null) p.sendMessage(Lang.msg("factory.none"));
        else offices.open(p, c);
    }

    /** /직원's 모두 대기로: every worker of this boss off their place (both factories). */
    public void unplaceAll(UUID boss) {
        for (Company c : java.util.Arrays.stream(new Company[]{companies.get(boss), second(boss)}).filter(java.util.Objects::nonNull).toList()) {
            if (c.more.keySet().removeIf(k -> k.startsWith("post."))) changed(c);
        }
    }

    /** Where this worker stands: {line, role} of the factory the boss is at, or null at 대기. */
    public String[] placeOf(dev.stsv.economy.staff.Worker w) {
        for (Company c : new Company[]{companies.get(w.owner()), second(w.owner())}) {
            if (c == null) continue;
            String v = c.more.get(FactoryStaff.postKey(w.id()));
            if (v == null) continue;
            int colon = v.indexOf(':');
            if (colon <= 0) continue;
            return new String[]{v.substring(0, colon), FactoryStaff.roleName(v.substring(colon + 1))};
        }
        return null;
    }

    Company current(Player p) {
        UUID u = p.getUniqueId();
        Company one = companies.get(u), two = second(u);
        if (two == null) return one;
        if (one == null) return two;
        if (standsOn(p, two)) return two;
        if (standsOn(p, one)) return one;
        return Boolean.TRUE.equals(onSecond.get(u)) ? two : one;
    }

    /** Company more key: "4x3" once it stands on the 4 x 3 lot (every factory built since DECOR 8; older ones once grown). */
    static final String LOT = "lot", GROWN = "4x3";

    /** Does the company's factory stand on the 4 x 3 lot? */
    static boolean big(Company c) {
        return GROWN.equals(c.more.get(LOT));
    }

    /**
     * Is the factory standing as the layout has it (built on the 4 x 3 lot, today's look), so its stations work? A factory
     * still on the old 3 x 2 lot waits for /회사 부지; one on the 4 x 3 lot with an older look is rebuilt in place (rebuildOld).
     */
    boolean standing(Company c) {
        return c.site != null && big(c) && FactoryLayout.DECOR.equals(c.more.get("decor"));
    }

    /** The blocks and stations of the company's factory as it stands. */
    static FactoryLayout.Layout layout(Company c) {
        return FactoryLayout.of(c.stage);
    }

    private static boolean standsOn(Player p, Company c) {
        if (c.site == null || !c.site.world().equals(p.getWorld().getName())) return false;
        int cx = p.getLocation().getBlockX() >> 4, cz = p.getLocation().getBlockZ() >> 4;
        for (long[] ch : FactoryBuilder.chunks(c.site, big(c))) if (ch[0] == cx && ch[1] == cz) return true;
        return false;
    }

    /** What each kind of factory takes (no company yet). */
    private void kinds(Player p) {
        for (FactorySpec.Kind k : spec.kinds().values()) {
            int passed = eco.jobs().promoted(p.getUniqueId(), k.job());
            p.sendMessage(Lang.mm(passed >= spec.found().promotion() ? "factory.kind-open" : "factory.kind-locked", "factory", k.name(),
                    "job", jobName(k.job()), "color", k.color()));
        }
        p.sendMessage(Lang.mm("factory.found-how", "cost", EconomyModule.format(spec.found().cost()), "materials", spec.found().materials()));
    }

    private void found(Player p, String[] a, boolean secondOne) {
        boolean admin = p.hasPermission("stsv.economy.admin");
        Company one = companies.get(p.getUniqueId());
        if (!secondOne && one != null) {
            p.sendMessage(Lang.msg("factory.already"));
            return;
        }
        if (secondOne && (one == null || one.stage < spec.maxStage()) && !admin) {
            p.sendMessage(Lang.msg("factory.second-locked", "stage", spec.maxStage()));
            return;
        }
        if (a.length < 3) {
            p.sendMessage(Lang.msg(secondOne ? "factory.second-usage" : "factory.found-usage"));
            kinds(p);
            return;
        }
        String job = jobOf(a[1]);
        if (job == null) {
            p.sendMessage(Lang.msg("factory.bad-job", "jobs", String.join(", ", jobWords())));
            return;
        }
        if (secondOne && one != null && one.job.equals(job)) {
            p.sendMessage(Lang.msg("factory.second-same-job", "job", jobName(job)));
            return;
        }
        String name = a[2];
        if (!Company.validName(name)) {
            p.sendMessage(Lang.msg("factory.bad-name"));
            return;
        }
        for (Company c : companies.values()) {
            if (c.name.equalsIgnoreCase(name)) {
                p.sendMessage(Lang.msg("factory.name-taken", "name", name));
                return;
            }
        }
        String colorWord = a.length > 3 ? a[3] : spec.colors().keySet().stream().findFirst().orElse("파랑");
        String color = spec.colors().get(colorWord);
        if (color == null) {
            p.sendMessage(Lang.msg("factory.bad-color", "colors", String.join(", ", spec.colors().keySet())));
            return;
        }
        if (eco.jobs().promoted(p.getUniqueId(), job) < spec.found().promotion() && !admin) {
            p.sendMessage(Lang.msg("factory.not-promoted", "job", jobName(job)));
            return;
        }
        giveBlueprint(p, job, name, color, null, false, secondOne);
        p.sendMessage(Lang.msg("factory.blueprint-given", "factory", spec.kinds().get(job).name(), "name", name));
    }

    /** A blueprint into the hand (or inventory): its factory, and who moves theirs with it (null: a new company). */
    void giveBlueprint(Player p, String job, String name, String color, UUID moving, boolean free) {
        giveBlueprint(p, job, name, color, moving, free, false);
    }

    /** ... and whether it founds a 2번째 공장. */
    void giveBlueprint(Player p, String job, String name, String color, UUID moving, boolean free, boolean secondOne) {
        ItemStack bp = Items.create(BLUEPRINT, 1).orElse(new ItemStack(Material.PAPER));
        bp.editMeta(m -> {
            PersistentDataContainer d = m.getPersistentDataContainer();
            d.set(BP_JOB, PersistentDataType.STRING, job);
            d.set(BP_NAME, PersistentDataType.STRING, name);
            d.set(BP_COLOR, PersistentDataType.STRING, color);
            d.set(BP_OWNER, PersistentDataType.STRING, p.getUniqueId().toString());
            if (moving != null) d.set(BP_MOVE, PersistentDataType.STRING, moving.toString());
            if (free) d.set(BP_FREE, PersistentDataType.BYTE, (byte) 1);
            if (secondOne) d.set(BP_SECOND, PersistentDataType.BYTE, (byte) 1);
            List<Component> lore = new ArrayList<>(m.hasLore() ? m.lore() : List.of());
            lore.add(0, Lang.item("factory.bp-lore", "factory", spec.kinds().get(job).name(), "name", name, "color", color));
            m.lore(lore);
        });
        for (ItemStack left : Items.give(p, bp)) eco.mail().deliver(p.getUniqueId(), left, "factory_blueprint");
    }

    private static String bp(ItemStack it, NamespacedKey k) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(k, PersistentDataType.STRING);
    }

    static boolean isBlueprint(ItemStack it) {
        return it != null && !it.isEmpty() && BLUEPRINT.equals(Items.key(it)) && bp(it, BP_JOB) != null;
    }

    // ------------------------------------------------------------------------------------------ 금고 · 이전

    private void vault(Player p, String[] a) {
        Company c = mine(p);
        if (c == null) return;
        if (a.length < 3) {
            p.sendMessage(Lang.msg("factory.vault", "vault", EconomyModule.format(c.vault), "upkeep", EconomyModule.format(upkeep(c)),
                    "days", upkeep(c) <= 0 ? "∞" : String.valueOf(c.vault / upkeep(c))));
            return;
        }
        long amount;
        try {
            amount = Long.parseLong(a[2].replace(",", ""));
        } catch (NumberFormatException e) {
            amount = -1;
        }
        if (amount <= 0) {
            p.sendMessage(Lang.msg("factory.usage"));
            return;
        }
        if (a[1].equals("넣기")) {
            if (!core.economy().move(p.getUniqueId(), null, amount, EconomyStore.Kind.ESCROW, "company_vault", c.name)) {
                p.sendMessage(Lang.msg("factory.not-enough", "price", EconomyModule.format(amount)));
                return;
            }
            c.vault += amount;
            if (c.paused && c.vault >= upkeep(c)) {
                payUpkeep(c);
                p.sendMessage(Lang.msg("factory.resumed"));
            }
            changed(c);
            p.sendMessage(Lang.msg("factory.vault-in", "amount", EconomyModule.format(amount), "vault", EconomyModule.format(c.vault)));
        } else if (a[1].equals("빼기")) {
            if (amount > c.vault) {
                p.sendMessage(Lang.msg("factory.vault-short", "vault", EconomyModule.format(c.vault)));
                return;
            }
            c.vault -= amount;
            core.economy().move(null, p.getUniqueId(), amount, EconomyStore.Kind.ESCROW, "company_vault", c.name);
            changed(c);
            p.sendMessage(Lang.msg("factory.vault-out", "amount", EconomyModule.format(amount), "vault", EconomyModule.format(c.vault)));
        } else p.sendMessage(Lang.msg("factory.usage"));
    }

    long upkeep(Company c) {
        return spec.stage(c.stage).upkeep();
    }

    int shelf(Company c) {
        return spec.stage(c.stage).shelf();
    }

    private void payUpkeep(Company c) {
        c.vault -= upkeep(c);
        if (upkeep(c) > 0) core.economy().burn(upkeep(c), "company_upkeep", c.name);
        c.paused = false;
    }

    @Override
    public void newDay(int day, long dayStart) {
        if (desk != null) {
            desk.settle(System.currentTimeMillis());
            boardNews();
        }
        for (Company c : companies.values()) {
            c.more.remove("imported");
            if (c.site == null) continue;
            if (c.vault >= upkeep(c)) payUpkeep(c);
            else {
                c.paused = true;
                Player p = Bukkit.getPlayer(c.boss);
                if (p != null) p.sendMessage(Lang.msg("factory.paused", "upkeep", EconomyModule.format(upkeep(c))));
            }
            changed(c);
        }
    }

    private void move(Player p) {
        Company c = mine(p);
        if (c == null) return;
        if (c.site == null) {
            p.sendMessage(Lang.msg("factory.move-holding"));
            if (!holdsBlueprintOf(p, c.owner)) giveBlueprint(p, c.job, c.name, c.color, c.owner, true);
            return;
        }
        if (job != null && job.running()) {
            p.sendMessage(Lang.msg("factory.builder-busy"));
            return;
        }
        boolean free = now() - c.built < spec.found().moveFreeHours() * 3_600_000L;
        long cost = free ? 0 : Math.round(spec.found().cost() * spec.found().moveCost());
        Component yes = button("factory.move-confirm", q -> takeDown(q, c, free));
        p.sendMessage(Lang.msg(free ? "factory.move-ask-free" : "factory.move-ask", "cost", EconomyModule.format(cost)).append(Component.space()).append(yes));
    }

    private boolean holdsBlueprintOf(Player p, UUID owner) {
        for (ItemStack it : p.getInventory().getStorageContents()) if (isBlueprint(it) && owner.toString().equals(bp(it, BP_MOVE))) return true;
        return false;
    }

    private void takeDown(Player p, Company c, boolean free) {
        if (c.site == null || companies.get(c.owner) != c) return;
        if (job != null && job.running()) {
            p.sendMessage(Lang.msg("factory.builder-busy"));
            return;
        }
        HallLayout.Site at = c.site;
        endCarry(c.owner, null);
        dropStack(c.owner);
        try {
            job = FactoryBuilder.remove(eco, c.owner, at, big(c), undoFile(c.owner), HallBuilder.Settings.of(eco.getConfig()), pct -> progress(p, pct), n -> {
                c.site = null;
                changed(c);
                reindex();
                Player q = Bukkit.getPlayer(c.boss);
                if (q != null) {
                    giveBlueprint(q, c.job, c.name, c.color, c.owner, free);
                    q.sendMessage(Lang.msg("factory.moved-out"));
                }
            });
            p.sendMessage(Lang.msg("factory.taking-down"));
        } catch (IOException e) {
            p.sendMessage(Lang.msg("factory.error", "error", e.getMessage()));
        }
    }

    Path undoFile(UUID owner) {
        return eco.getDataFolder().toPath().resolve("factories").resolve(owner + ".undo");
    }

    private void progress(Player p, int pct) {
        if (p.isOnline()) HudModule.flash(p, Lang.mm("factory.progress", "pct", pct));
    }

    private static Component button(String key, java.util.function.Consumer<Player> act) {
        return Lang.mm(key).clickEvent(ClickEvent.callback(a -> {
            if (a instanceof Player p) act.accept(p);
        }, o -> o.uses(1).lifetime(java.time.Duration.ofMinutes(5))));
    }

    // ==========================================================================================
    // the blueprint: preview, fix, confirm, build
    // ==========================================================================================

    /** One player's preview: the facing, the fixed gate chunk (or null: following the look), its displays. */
    final class Preview {
        final UUID player;
        int facing;
        Lot fixed, shown;
        String look;
        final List<Entity> shapes = new ArrayList<>();
        /** the fake building sent to them (block positions), and until when */
        List<Location> ghost;
        long ghostUntil;

        Preview(UUID player, int facing) {
            this.player = player;
            this.facing = facing;
        }
    }

    /** A lot: its world, gate chunk, facing, floor y (the yard's floor block is y - 1). */
    record Lot(String world, int cx, int cz, int facing, int y) {
        HallLayout.Site site() {
            return FactoryLayout.site(world, cx, cz, y, facing);
        }

        List<long[]> chunks() {
            return FactoryLayout.lotChunks(cx, cz, facing);
        }
    }

    /** What is wrong with one chunk of a lot (null: fine). */
    String chunkProblem(Player p, Lot lot, long[] c) {
        Land l = eco.land().store().index().at(new ChunkPos(lot.world(), (int) c[0], (int) c[1]));
        if (l == null) return "factory.why-wild";
        if (l.server()) return "factory.why-server";
        if (!l.isOwner(p.getUniqueId())) return "factory.why-other";
        for (Company o : companies.values()) {
            if (o.site == null) continue;
            if (!o.site.world().equals(lot.world())) continue;
            for (long[] oc : FactoryBuilder.chunks(o.site, big(o))) if (oc[0] == c[0] && oc[1] == c[1]) return "factory.why-factory";
        }
        World w = Bukkit.getWorld(lot.world());
        if (w == null || !w.isChunkLoaded((int) c[0], (int) c[1])) return null;   // too far to look at its ground: checked again when built
        int floor = lot.y() - 1;
        for (int dx = 1; dx < 16; dx += 3) {
            for (int dz = 1; dz < 16; dz += 3) {
                int x = (int) c[0] * 16 + dx, z = (int) c[1] * 16 + dz;
                Block top = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                if (top.isLiquid() && top.getY() >= floor - 1) return "factory.why-water";
                int h = top.getY();
                if (h - floor > spec.found().cut()) return "factory.why-high";
                if (floor - h > spec.found().fill()) return "factory.why-low";
            }
        }
        return null;
    }

    private Lot aimed(Player p, Preview pv) {
        if (pv.fixed != null) return pv.fixed;
        RayTraceResult r = p.rayTraceBlocks(64, org.bukkit.FluidCollisionMode.ALWAYS);
        if (r == null || r.getHitBlock() == null) return null;
        Block b = r.getHitBlock();
        return new Lot(b.getWorld().getName(), b.getX() >> 4, b.getZ() >> 4, pv.facing, b.getY() + 1);
    }

    private void frame() {
        ticks++;
        // previews: whoever holds a blueprint
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean holds = isBlueprint(p.getInventory().getItemInMainHand());
            Preview pv = previews.get(p.getUniqueId());
            if (!holds) {
                if (pv != null) endPreview(p.getUniqueId());
                continue;
            }
            if (pv == null) {
                pv = new Preview(p.getUniqueId(), HallLayout.Site.facing(p.getLocation().getYaw()));
                previews.put(p.getUniqueId(), pv);
            }
            if (ticks % 2 == 0) showPreview(p, pv);
        }
        gaugesTick();
        carriesTick();
        haul.frame();
        buyer.frame();
    }

    private long ticks;

    private void showPreview(Player p, Preview pv) {
        Lot lot = aimed(p, pv);
        if (lot == null) return;
        if (pv.ghost != null && now() > pv.ghostUntil) unghost(p, pv);
        boolean same = lot.equals(pv.shown) && pv.shapes.stream().allMatch(Entity::isValid);
        if (same && ticks % 40 != 0) return;
        World w = Bukkit.getWorld(lot.world());
        if (w == null || !w.equals(p.getWorld())) return;
        List<long[]> chunks = lot.chunks();
        boolean allOk = true;
        List<String> whys = new ArrayList<>();
        for (long[] c : chunks) {
            String why = chunkProblem(p, lot, c);
            if (why != null) allOk = false;
            whys.add(String.valueOf(why));
        }
        String look = lot + whys.toString() + (pv.fixed != null);
        if (same && look.equals(pv.look)) return;
        pv.shown = lot;
        pv.look = look;
        pv.shapes.forEach(Entity::remove);
        pv.shapes.clear();
        for (int i = 0; i < chunks.size(); i++) {
            long[] c = chunks.get(i);
            boolean ok = whys.get(i).equals("null");
            Material m = ok ? Material.LIME_STAINED_GLASS : Material.RED_STAINED_GLASS;
            pv.shapes.add(shape(p, w, c[0] * 16 + 0.05, lot.y() + 0.02, c[1] * 16 + 0.05, m, 15.9f, 0.06f, 15.9f, ok ? Color.LIME : Color.RED));
        }
        HallLayout.Site site = lot.site();
        int[] box = site.box(new HallLayout.Box(FactoryLayout.X0, 0, 0, FactoryLayout.X1, 0, FactoryLayout.Z1));
        double x0 = box[0], z0 = box[2], x1 = box[3] + 1, z1 = box[5] + 1, y = lot.y();
        Color edge = allOk ? Color.WHITE : Color.ORANGE;
        pv.shapes.add(shape(p, w, x0, y, z0, Material.WHITE_CONCRETE, (float) (x1 - x0), 0.15f, 0.15f, edge));
        pv.shapes.add(shape(p, w, x0, y, z1 - 0.15, Material.WHITE_CONCRETE, (float) (x1 - x0), 0.15f, 0.15f, edge));
        pv.shapes.add(shape(p, w, x0, y, z0, Material.WHITE_CONCRETE, 0.15f, 0.15f, (float) (z1 - z0), edge));
        pv.shapes.add(shape(p, w, x1 - 0.15, y, z0, Material.WHITE_CONCRETE, 0.15f, 0.15f, (float) (z1 - z0), edge));
        for (double[] corner : new double[][]{{x0, z0}, {x1 - 0.25, z0}, {x0, z1 - 0.25}, {x1 - 0.25, z1 - 0.25}}) {
            pv.shapes.add(shape(p, w, corner[0], y, corner[1], Material.WHITE_CONCRETE, 0.25f, 6f, 0.25f, edge));
        }
        // the building's footprint (white) and the gate (yellow)
        int[] bb = site.box(new HallLayout.Box(FactoryLayout.BX0, 0, FactoryLayout.BZ0, FactoryLayout.BX1, 0, FactoryLayout.BZ1));
        pv.shapes.add(shape(p, w, bb[0], y + 0.04, bb[2], Material.WHITE_STAINED_GLASS, bb[3] + 1 - bb[0], 0.08f, bb[5] + 1 - bb[2], Color.WHITE));
        int[] gate = site.box(new HallLayout.Box(FactoryLayout.ROAD_X0, 0, 0, FactoryLayout.ROAD_X1, 0, 1));
        pv.shapes.add(shape(p, w, gate[0], y + 0.06, gate[2], Material.YELLOW_STAINED_GLASS, gate[3] + 1 - gate[0], 0.08f, gate[5] + 1 - gate[2], Color.YELLOW));
        double[] g = site.at((FactoryLayout.ROAD_X0 + FactoryLayout.ROAD_X1 + 1) / 2.0, 2.2, 0.5);
        Component label = Lang.mm(pv.fixed == null ? "factory.preview-follow" : "factory.preview-fixed", "ok",
                allOk ? Lang.raw("factory.preview-ok") : Lang.raw("factory.preview-bad"));
        TextDisplay t = w.spawn(new Location(w, g[0], g[1], g[2]), TextDisplay.class, d -> {
            d.setPersistent(false);
            d.setVisibleByDefault(false);
            d.setBillboard(Display.Billboard.CENTER);
            d.text(label);
            d.getPersistentDataContainer().set(SHOWN, PersistentDataType.BYTE, (byte) 1);
        });
        p.showEntity(eco, t);
        pv.shapes.add(t);
    }

    private BlockDisplay shape(Player p, World w, double x, double y, double z, Material m, float sx, float sy, float sz, Color glow) {
        BlockDisplay d = w.spawn(new Location(w, x, y, z), BlockDisplay.class, e -> {
            e.setPersistent(false);
            e.setVisibleByDefault(false);
            e.setBlock(m.createBlockData());
            e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(sx, sy, sz), new Quaternionf()));
            e.setGlowing(true);
            e.setGlowColorOverride(glow);
            e.setBrightness(new Display.Brightness(15, 15));
            e.setViewRange(2f);
            e.getPersistentDataContainer().set(SHOWN, PersistentDataType.BYTE, (byte) 1);
        });
        p.showEntity(eco, d);
        return d;
    }

    private void endPreview(UUID u) {
        Preview pv = previews.remove(u);
        if (pv == null) return;
        pv.shapes.forEach(Entity::remove);
        Player p = Bukkit.getPlayer(u);
        if (p != null && pv.ghost != null) unghost(p, pv);
    }

    /** The blueprint used: turn, fix, or (fixed) the confirm screen. */
    private void useBlueprint(Player p, ItemStack it) {
        Preview pv = previews.computeIfAbsent(p.getUniqueId(), u -> new Preview(u, HallLayout.Site.facing(p.getLocation().getYaw())));
        if (p.isSneaking()) {
            if (pv.fixed == null) {
                Lot lot = aimed(p, pv);
                if (lot == null) return;
                pv.fixed = lot;
                p.sendMessage(Lang.msg("factory.fixed"));
            } else {
                pv.fixed = null;
                p.sendMessage(Lang.msg("factory.unfixed"));
            }
            pv.shown = null;
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 1.4f);
            return;
        }
        if (pv.fixed == null) {
            pv.facing = (pv.facing + 1) % 4;
            pv.shown = null;
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.2f);
            return;
        }
        confirmScreen(p, it, pv);
    }

    /** What building here takes and clears, and the buttons. */
    private void confirmScreen(Player p, ItemStack it, Preview pv) {
        Lot lot = pv.fixed;
        String job = bp(it, BP_JOB), name = bp(it, BP_NAME);
        FactorySpec.Kind kind = spec.kinds().get(job);
        if (kind == null) return;
        List<String> bad = new ArrayList<>();
        for (long[] c : lot.chunks()) {
            String why = chunkProblem(p, lot, c);
            if (why != null) bad.add(Lang.raw(why) + " (" + c[0] + ", " + c[1] + ")");
        }
        Scan s = scan(lot);
        UUID moving = uuid(bp(it, BP_MOVE));
        boolean free = it.getItemMeta().getPersistentDataContainer().has(BP_FREE);
        long cost = moving != null ? (free ? 0 : Math.round(spec.found().cost() * spec.found().moveCost())) : spec.found().cost();
        boolean test = moving == null && p.hasPermission("stsv.economy.admin") && it.getItemMeta().getPersistentDataContainer().has(BP_FREE);
        p.sendMessage(Lang.mm("factory.confirm-head", "name", name, "factory", kind.name()));
        p.sendMessage(Lang.mm(bad.isEmpty() ? "factory.confirm-land-ok" : "factory.confirm-land-bad", "chunks", lot.chunks().size(),
                "why", String.join(", ", bad)));
        p.sendMessage(Lang.mm("factory.confirm-ground", "cut", s.cut, "fill", s.fill));
        p.sendMessage(Lang.mm(s.kinds.isEmpty() && s.contents == 0 ? "factory.confirm-clear-none" : "factory.confirm-clear",
                "what", s.words(), "contents", s.contents));
        String material = eco.jobs().gateItem(job);
        String mats = moving != null || test ? "" : Lang.raw("factory.confirm-materials", "item", material == null ? "-" : Items.mmName(material),
                "count", spec.found().materials());
        p.sendMessage(Lang.mm("factory.confirm-cost", "cost", test ? Lang.raw("factory.test-free") : EconomyModule.format(cost), "materials", mats));
        if (!bad.isEmpty()) {
            p.sendMessage(Lang.mm("factory.confirm-cannot"));
            return;
        }
        Component build = button("factory.btn-build", q -> build(q, lot));
        Component look = button("factory.btn-ghost", q -> ghost(q, lot));
        Component again = button("factory.btn-again", q -> {
            Preview v = previews.get(q.getUniqueId());
            if (v != null) {
                v.fixed = null;
                v.shown = null;
            }
        });
        p.sendMessage(build.append(Component.text("  ")).append(look).append(Component.text("  ")).append(again));
    }

    private static UUID uuid(String s) {
        try {
            return s == null ? null : UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** What building on a lot clears: the player-built blocks by kind, chests' stacks, the deepest cut and fill (loaded chunks). */
    static final class Scan {
        final Map<RoadPreview.Kind, Integer> kinds = new EnumMap<>(RoadPreview.Kind.class);
        int contents, cut, fill;

        String words() {
            StringBuilder sb = new StringBuilder();
            kinds.entrySet().stream().sorted(Map.Entry.<RoadPreview.Kind, Integer>comparingByValue().reversed()).forEach(e -> {
                if (!sb.isEmpty()) sb.append(" · ");
                sb.append(e.getKey().word).append(' ').append(e.getValue());
            });
            return sb.toString();
        }
    }

    private Scan scan(Lot lot) {
        Scan s = new Scan();
        World w = Bukkit.getWorld(lot.world());
        if (w == null) return s;
        HallLayout.Site site = lot.site();
        int[] box = site.box(new HallLayout.Box(FactoryLayout.X0, -1, 0, FactoryLayout.X1, FactoryLayout.CLEAR_TOP, FactoryLayout.Z1));
        int floor = lot.y() - 1;
        for (int x = box[0]; x <= box[3]; x++) {
            for (int z = box[2]; z <= box[5]; z++) {
                if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
                int h = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                s.cut = Math.max(s.cut, h - floor);
                s.fill = Math.max(s.fill, floor - h);
                for (int y = box[1]; y <= Math.min(box[4], h); y++) {
                    Block b = w.getBlockAt(x, y, z);
                    Material m = b.getType();
                    if (m.isAir()) continue;
                    RoadPreview.Kind k = RoadPreview.cached(m);
                    if (k != null) s.kinds.merge(k, 1, Integer::sum);
                    if (b.getState(false) instanceof Container c) for (ItemStack i : c.getInventory().getContents()) if (i != null && !i.isEmpty()) s.contents++;
                }
            }
        }
        return s;
    }

    /** The factory as fake blocks only this player sees, for 30 seconds. */
    private void ghost(Player p, Lot lot) {
        Preview pv = previews.get(p.getUniqueId());
        if (pv == null) return;
        if (pv.ghost != null) unghost(p, pv);
        World w = Bukkit.getWorld(lot.world());
        if (w == null) return;
        HallLayout.Site site = lot.site();
        Company c = companies.get(p.getUniqueId());
        FactoryLayout.Layout l = FactoryLayout.of(1);
        List<BlockState> states = new ArrayList<>();
        List<Location> at = new ArrayList<>();
        Map<Long, BlockData> fake = new HashMap<>();
        Map<Long, int[]> where = new HashMap<>();
        for (HallLayout.Block b : l.blocks()) {
            int[] q = site.block(b.x(), b.y(), b.z());
            fake.put(key(q[0], q[1], q[2]), Bukkit.createBlockData(site.state(b.data())));
            where.put(key(q[0], q[1], q[2]), q);
        }
        int[] box = site.box(new HallLayout.Box(FactoryLayout.X0, 0, 0, FactoryLayout.X1, FactoryLayout.CLEAR_TOP, FactoryLayout.Z1));
        BlockData air = Material.AIR.createBlockData();
        for (int x = box[0]; x <= box[3]; x++) {
            for (int z = box[2]; z <= box[5]; z++) {
                if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = box[1]; y <= box[4]; y++) {
                    BlockData d = fake.remove(key(x, y, z));
                    Block b = w.getBlockAt(x, y, z);
                    if (d == null && b.getType().isAir()) continue;
                    BlockState st = b.getState();
                    st.setBlockData(d == null ? air : d);
                    states.add(st);
                    at.add(b.getLocation());
                }
            }
        }
        for (Map.Entry<Long, BlockData> e : fake.entrySet()) {   // the floor (y - 1)
            int[] q = where.get(e.getKey());
            if (!w.isChunkLoaded(q[0] >> 4, q[2] >> 4)) continue;
            Block b = w.getBlockAt(q[0], q[1], q[2]);
            BlockState st = b.getState();
            st.setBlockData(e.getValue());
            states.add(st);
            at.add(b.getLocation());
        }
        p.sendBlockChanges(states);
        pv.ghost = at;
        pv.ghostUntil = now() + 30_000;
        p.sendMessage(Lang.msg("factory.ghost", "seconds", 30));
        if (c != null) changed(c);
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    private void unghost(Player p, Preview pv) {
        List<BlockState> real = new ArrayList<>();
        for (Location l : pv.ghost) if (l.getWorld() != null && l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) real.add(l.getBlock().getState());
        pv.ghost = null;
        if (p.isOnline()) p.sendBlockChanges(real);
    }

    /** [짓기]: everything checked again, paid, built. */
    private void build(Player p, Lot lot) {
        ItemStack it = p.getInventory().getItemInMainHand();
        Preview pv = previews.get(p.getUniqueId());
        if (!isBlueprint(it) || pv == null || !lot.equals(pv.fixed)) {
            p.sendMessage(Lang.msg("factory.hold-blueprint"));
            return;
        }
        if (job != null && job.running()) {
            p.sendMessage(Lang.msg("factory.builder-busy"));
            return;
        }
        for (long[] c : lot.chunks()) {
            if (chunkProblem(p, lot, c) != null) {
                p.sendMessage(Lang.msg("factory.changed"));
                pv.shown = null;
                return;
            }
        }
        String jobId = bp(it, BP_JOB), name = bp(it, BP_NAME), color = bp(it, BP_COLOR);
        UUID moving = uuid(bp(it, BP_MOVE));
        boolean free = it.getItemMeta().getPersistentDataContainer().has(BP_FREE);
        boolean secondOne = it.getItemMeta().getPersistentDataContainer().has(BP_SECOND);
        UUID key = secondOne ? Company.secondKey(p.getUniqueId()) : p.getUniqueId();
        Company c = companies.get(moving != null ? moving : key);
        if (moving == null && c != null) {
            p.sendMessage(Lang.msg("factory.already"));
            return;
        }
        if (moving != null && (c == null || !c.boss.equals(p.getUniqueId()) || c.site != null)) {
            p.sendMessage(Lang.msg("factory.not-your-blueprint"));
            return;
        }
        if (moving == null) {
            for (Company o : companies.values()) {
                if (o.name.equalsIgnoreCase(name)) {
                    p.sendMessage(Lang.msg("factory.name-taken", "name", name));
                    return;
                }
            }
        }
        boolean test = moving == null && free && p.hasPermission("stsv.economy.admin");
        long cost = moving != null ? (free ? 0 : Math.round(spec.found().cost() * spec.found().moveCost())) : test ? 0 : spec.found().cost();
        String material = moving != null || test ? null : eco.jobs().gateItem(jobId);
        int need = material == null ? 0 : spec.found().materials();
        if (need > 0 && Items.count(p.getInventory(), s -> Items.plain(s, material)) < need) {
            p.sendMessage(Lang.msg("factory.no-materials", "item", Items.mmName(material), "count", need));
            return;
        }
        if (cost > 0 && !core.economy().move(p.getUniqueId(), null, cost, EconomyStore.Kind.SINK, moving != null ? "company_move" : "company_found", name)) {
            p.sendMessage(Lang.msg("factory.not-enough", "price", EconomyModule.format(cost)));
            return;
        }
        if (need > 0) Items.remove(p.getInventory(), s -> Items.plain(s, material), need);
        it.setAmount(it.getAmount() - 1);
        endPreview(p.getUniqueId());
        if (c == null) {
            c = new Company(key, name, jobId, color, now());
            if (secondOne) c.runBy(p.getUniqueId());
            companies.put(c.owner, c);
            if (secondOne) onSecond.put(p.getUniqueId(), true);
        }
        Company co = c;
        co.site = lot.site();
        co.built = now();
        co.more.put(LOT, GROWN);
        co.more.remove("decor");
        changed(co);
        store.save(co);
        reindex();
        try {
            job = FactoryBuilder.build(eco, co.owner, co.site, FactoryLayout.of(co.stage, co.name, co.color), undoFile(co.owner),
                    HallBuilder.Settings.of(eco.getConfig()), pct -> progress(p, pct), done -> {
                        co.more.put("decor", FactoryLayout.DECOR);
                        changed(co);
                        reindex();
                        for (ItemStack r : done.returned()) eco.mail().deliver(co.boss, r, "factory_cleared");
                        Player q = Bukkit.getPlayer(co.boss);
                        if (q != null) q.sendMessage(Lang.msg("factory.built", "name", co.name, "returned", done.returned().size()));
                        if (moving == null) Bukkit.broadcast(Lang.msg("factory.announce", "player", p.getName(), "name", co.name,
                                "factory", spec.kinds().get(co.job).name()));
                        eco.getLogger().info("[회사] " + p.getName() + " 의 " + co.name + " 공장을 지음: " + Company.siteText(co.site));
                    });
            p.sendMessage(Lang.msg("factory.building"));
        } catch (IOException | IllegalArgumentException e) {
            p.sendMessage(Lang.msg("factory.error", "error", String.valueOf(e.getMessage())));
        }
    }

    // ==========================================================================================
    // the stations
    // ==========================================================================================

    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) && isBlueprint(e.getItem())) {
            e.setCancelled(true);
            useBlueprint(p, e.getItem());
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        if (placing.containsKey(p.getUniqueId()) && placeWorker(p, e.getClickedBlock())) {
            e.setCancelled(true);
            return;
        }
        Hit h = stations.get(Pos.of(e.getClickedBlock()));
        if (h == null) return;
        e.setCancelled(true);
        Company c = companies.get(h.owner());
        if (c == null || c.site == null || building(c.owner)) return;
        if (!c.boss.equals(p.getUniqueId()) && !p.hasPermission("stsv.economy.admin")) {
            HudModule.flash(p, Lang.mm("factory.not-yours", "name", c.name));
            return;
        }
        if (c.boss.equals(p.getUniqueId())) onSecond.put(p.getUniqueId(), c.second());
        if (h.line() > 1) {
            lineInfo(p, c, h.line());
            return;
        }
        switch (h.role()) {
            case STOCK -> openStock(p, c);
            case INPUT -> input(p, c);
            case PROCESS -> process(p, c);
            case PACK -> openPack(p, c);
            case PALLET -> pallet(p, c);
            case RACK -> openRack(p, c);
            case DESK -> offices.open(p, c);
            case HOLD -> fromHold(p, c);
        }
    }

    /** A click on line 2 or 3: the 직원 run it; what it is doing. */
    private void lineInfo(Player p, Company c, int line) {
        FactoryWork w = c.line(line);
        if (!lineRuns(c, line)) {
            HudModule.flash(p, Lang.mm("factory.line-idle", "line", line));
            return;
        }
        if (!w.busy()) HudModule.flash(p, Lang.mm("factory.line-wait", "line", line));
        else HudModule.flash(p, Lang.mm("factory.line-busy", "line", line, "product", spec.productName(c.job, w.loaded),
                "done", w.processed, "all", w.batches));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (stations.containsKey(Pos.of(e.getBlock()))) {
            e.setCancelled(true);
            return;
        }
        // 공장 건물: nobody breaks it (the boss neither), only an admin
        if (e.getPlayer().hasPermission("stsv.economy.admin") || !guard.guarded(e.getBlock())) return;
        e.setCancelled(true);
        HudModule.flash(e.getPlayer(), Lang.mm("factory.wall-locked"));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(org.bukkit.event.block.BlockExplodeEvent e) {
        e.blockList().removeIf(guard::guarded);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(org.bukkit.event.entity.EntityExplodeEvent e) {
        e.blockList().removeIf(guard::guarded);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonPush(org.bukkit.event.block.BlockPistonExtendEvent e) {
        if (e.getBlocks().stream().anyMatch(guard::guarded)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonPull(org.bukkit.event.block.BlockPistonRetractEvent e) {
        if (e.getBlocks().stream().anyMatch(guard::guarded)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(org.bukkit.event.block.BlockBurnEvent e) {
        if (guard.guarded(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDecay(org.bukkit.event.block.LeavesDecayEvent e) {
        if (guard.guarded(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFade(org.bukkit.event.block.BlockFadeEvent e) {
        if (guard.guarded(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(org.bukkit.event.block.BlockFromToEvent e) {
        if (guard.guarded(e.getToBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobChange(org.bukkit.event.entity.EntityChangeBlockEvent e) {
        if (e.getEntity() instanceof Player) return;
        if (guard.guarded(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (isBlueprint(e.getItemInHand())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHopper(InventoryMoveItemEvent e) {
        if (e.getDestination().getLocation() != null && stations.containsKey(Pos.of(e.getDestination().getLocation().getBlock()))) e.setCancelled(true);
        else if (e.getSource().getLocation() != null && stations.containsKey(Pos.of(e.getSource().getLocation().getBlock()))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHopperPickup(InventoryPickupItemEvent e) {
        if (e.getInventory().getLocation() != null && stations.containsKey(Pos.of(e.getInventory().getLocation().getBlock()))) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        endPreview(u);
        endGauge(u, false);
        endCarry(u, null);
        placing.remove(u);
        lastSeen.put(u, now());
        Company c = companies.get(u);
        if (c != null) {
            c.more.put("seen", String.valueOf(now()));
            changed(c);
        }
    }

    /** A player's own pallets say today's prices (pallets made before 3.194.0 said the 모듬 sizes of before 3.175.0). */
    @EventHandler
    public void onJoinFreshen(org.bukkit.event.player.PlayerJoinEvent e) {
        freshen(e.getPlayer().getInventory());
    }

    /** Opening a chest (or any block's box) freshens its pallets and the player's own. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpenFreshen(org.bukkit.event.inventory.InventoryOpenEvent e) {
        freshen(e.getPlayer().getInventory());
        InventoryHolder h = e.getInventory().getHolder(false);
        if (h instanceof Container || h instanceof org.bukkit.block.DoubleChest) freshen(e.getInventory());
    }

    /** Every pallet of this inventory with today's description (FactorySpec#freshLore), the maker line kept. */
    private void freshen(Inventory inv) {
        ItemStack[] all = inv.getContents();
        for (int i = 0; i < all.length; i++) {
            ItemStack it = all[i];
            if (!isPallet(it)) continue;
            List<Component> today = Items.create(Items.key(it), 1).map(x -> x.getItemMeta().lore()).orElse(null);
            if (today == null) continue;
            var meta = it.getItemMeta();
            List<Component> want = FactorySpec.freshLore(meta.hasLore() ? meta.lore() : List.of(), today,
                    c -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(c));
            if (want == null) continue;
            ItemStack fresh = it.clone();
            fresh.editMeta(m -> m.lore(want));
            inv.setItem(i, fresh);
        }
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent e) {
        Carry c = carries.get(e.getPlayer().getUniqueId());
        if (c != null && (c.forklift == 0 || core.vehicles() != null && core.vehicles().drivesTemporary(c.forklift, e.getPlayer())))
            e.setCancelled(true);   // both hands on the forklift's levers
    }

    // ------------------------------------------------------------------------------------------ 입고장

    final class StockView implements InventoryHolder {
        final Company company;
        Inventory inventory;

        StockView(Company company) {
            this.company = company;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    /** May this stack go into this company's stock? (its job's goods, its 기본 팔레트's inputs; plain, not bought) */
    boolean takes(Company c, ItemStack it) {
        if (it == null || it.isEmpty()) return false;
        String id = Items.key(it);
        if (!Items.plain(it, id)) return false;
        if (mixable.getOrDefault(c.job, Set.of()).contains(id)) return true;
        if (IMPORT.equals(id) || OLD_IMPORT.equals(id)) return spec.stage(c.stage).importCap() > 0;
        if (parts.inputsFor(c.job).contains(id)) return true;
        FactorySpec.Kind k = spec.kinds().get(c.job);
        return k != null && k.specialInputs().contains(id);
    }

    private void openStock(Player p, Company c) {
        StockView v = new StockView(c);
        v.inventory = Bukkit.createInventory(v, 54, screenTitle("factory_stock", "name", c.name));
        p.openInventory(v.inventory);
        p.sendMessage(Lang.msg("factory.stock-how", "value", EconomyModule.format(FactoryWork.value(c.work.stock, base))));
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.6f, 1f);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof StockView v && e.getPlayer() instanceof Player p) absorb(p, v);
        if (e.getInventory().getHolder() instanceof PackView v) packs.remove(v.owner);
        if (e.getInventory().getHolder() instanceof InputView) inputs.remove(e.getPlayer().getUniqueId());
    }

    /** The 입고장 menu closed: what it takes goes into the stock, the rest back to the player. */
    private void absorb(Player p, StockView v) {
        Company c = v.company;
        int kinds = 0, items = 0;
        long value = 0;
        List<ItemStack> back = new ArrayList<>();
        for (ItemStack it : v.inventory.getContents()) {
            if (it == null || it.isEmpty()) continue;
            if (companies.get(c.owner) == c && takes(c, it)) {
                String id = Items.key(it);
                c.work.stockIn(id, it.getAmount());
                items += it.getAmount();
                value += Math.round(base.getOrDefault(id, 0.0) * it.getAmount());
                kinds++;
            } else back.add(it);
        }
        v.inventory.clear();
        for (ItemStack it : back) for (ItemStack left : Items.give(p, it)) eco.mail().deliver(p.getUniqueId(), left, "factory_stock");
        if (items > 0) {
            changed(c);
            p.sendMessage(Lang.msg("factory.stock-in", "count", items, "value", EconomyModule.format(value),
                    "total", EconomyModule.format(FactoryWork.value(c.work.stock, base))));
        }
        if (!back.isEmpty()) p.sendMessage(Lang.msg("factory.stock-refused", "count", back.size(), "job", jobName(c.job)));
    }

    // ------------------------------------------------------------------------------------------ 사무실 · 주문

    void office(Player p, Company c) {
        FactorySpec.Kind k = spec.kinds().get(c.job);
        FactoryWork w = c.work;
        p.sendMessage(Lang.mm("factory.office-head", "name", c.name, "factory", k == null ? c.job : k.name(), "stage", c.stage, "color", c.color));
        p.sendMessage(Lang.mm("factory.office-vault", "vault", EconomyModule.format(c.vault), "upkeep", EconomyModule.format(upkeep(c)),
                "state", Lang.raw(c.paused ? "factory.state-paused" : c.site == null ? "factory.state-moving" : "factory.state-running")));
        p.sendMessage(Lang.mm("factory.office-stock", "value", EconomyModule.format(FactoryWork.value(w.stock, base)), "kinds", w.stock.size()));
        p.sendMessage(Lang.mm("factory.office-order", "order", w.order == null ? Lang.raw("factory.no-order") : spec.productName(c.job, w.order)));
        if (w.busy()) {
            p.sendMessage(Lang.mm("factory.office-line", "product", spec.productName(c.job, w.loaded), "done", w.processed, "all", w.batches,
                    "shelf", w.shelf, "boxes", w.boxes, "full", w.boxesFull(spec.work().boxesPerBatch())));
        }
        int pallets = w.rack.values().stream().mapToInt(Integer::intValue).sum();
        p.sendMessage(Lang.mm("factory.office-rack", "count", pallets));
        Component row = Lang.mm("factory.office-pick");
        for (FactorySpec.Size s : FactorySpec.Size.values()) {
            long raw = spec.raw(c.job, s, base);
            if (raw <= 0 || c.stage < FactorySpec.stageFor(s)) continue;
            FactorySpec.Size size = s;
            Component b = Lang.mm(s == w.order ? "factory.order-on" : "factory.order-btn", "product", spec.productName(c.job, s),
                    "raw", EconomyModule.format(raw), "batches", spec.work().batches(raw));
            b = b.clickEvent(ClickEvent.callback(a -> {
                if (a instanceof Player q) order(q, c, size);
            }, o -> o.uses(1).lifetime(java.time.Duration.ofMinutes(10))));
            row = row.append(Component.space()).append(b);
        }
        p.sendMessage(row);
        if (k != null) {
            for (FactorySpec.Size s : List.of(FactorySpec.Size.BASIC, FactorySpec.Size.MID, FactorySpec.Size.HIGH)) {
                FactorySpec.Basic b = k.product(s);
                if (b == null) continue;
                StringBuilder sb = new StringBuilder();
                for (Map.Entry<String, Integer> e : b.inputs().entrySet()) {
                    if (!sb.isEmpty()) sb.append(" · ");
                    sb.append(Items.mmName(e.getKey())).append(" ×").append(e.getValue());
                }
                if (c.stage >= FactorySpec.stageFor(s)) p.sendMessage(Lang.mm("factory.office-basic", "product", b.name(), "inputs", sb.toString()));
                else p.sendMessage(Lang.mm("factory.office-special-locked", "product", b.name(), "stage", FactorySpec.stageFor(s)));
            }
        }
        Component more = button("factory.btn-board", q -> desk.open(q, c));
        if (c.stage < spec.maxStage()) more = more.append(Component.space()).append(button("factory.btn-upgrade", q -> upgrade(q, c, false)));
        if (spec.stage(c.stage).auto()) more = more.append(Component.space()).append(button("factory.btn-equip", q -> equipment(q, c, null)));
        if (spec.stage(c.stage).awayHours() > 0 && !staffed(c)) p.sendMessage(Lang.mm("factory.office-no-staff"));
        if (c.stage >= dev.stsv.economy.staff.StaffModule.FACTORY_STAGE && eco.staff() != null)
            more = more.append(Component.space()).append(button("factory.btn-staff", q -> eco.staff().open(q)));
        more = more.append(Component.space()).append(button("factory.btn-truck", q -> truck(q, c, false)));
        Company other = c.second() ? companies.get(c.boss) : second(c.boss);
        if (other != null) {
            more = more.append(Component.space()).append(button(other.second() ? "factory.btn-second" : "factory.btn-first", q -> {
                onSecond.put(q.getUniqueId(), other.second());
                office(q, other);
            }));
        } else if (!c.second() && c.stage >= spec.maxStage()) {
            more = more.append(Component.space()).append(button("factory.btn-second-new", q -> q.sendMessage(Lang.msg("factory.second-usage"))));
        }
        p.sendMessage(more);
        p.sendMessage(Lang.mm("factory.office-cmds"));
    }

    void order(Player p, Company c, FactorySpec.Size s) {
        if (s == null || spec.raw(c.job, s, base) <= 0) {
            p.sendMessage(Lang.msg("factory.usage"));
            return;
        }
        if (c.stage < FactorySpec.stageFor(s)) {
            p.sendMessage(Lang.msg("factory.special-locked", "product", spec.productName(c.job, s), "stage", FactorySpec.stageFor(s)));
            return;
        }
        c.work.order = s;
        changed(c);
        p.sendMessage(Lang.msg("factory.ordered", "product", spec.productName(c.job, s)));
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1f);
    }

    private String refusePaused(Player p, Company c) {
        if (!c.paused) return null;
        HudModule.flash(p, Lang.mm("factory.paused-short"));
        return "paused";
    }

    // ------------------------------------------------------------------------------------------ ① 투입구

    private void input(Player p, Company c) {
        if (refusePaused(p, c) != null) return;
        FactoryWork w = c.work;
        if (w.busy()) {
            HudModule.flash(p, Lang.mm("factory.input-busy", "done", w.processed, "all", w.batches));
            return;
        }
        if (w.order == null) {
            HudModule.flash(p, Lang.mm("factory.input-no-order"));
            office(p, c);
            return;
        }
        Map<String, Integer> take = takeFor(p, c);
        if (take == null) return;
        openInput(p, c, take);
    }

    /** What the order's next pallet takes from the stock now, or null (told why). */
    private Map<String, Integer> takeFor(Player p, Company c) {
        FactoryWork w = c.work;
        long raw = spec.raw(c.job, w.order, base);
        if (w.order.mixed()) {
            FactoryWork.Pick pick = mixedPick(c, w.stock, raw);
            if (pick == null) {
                long have = 0;
                for (Map.Entry<String, Integer> e : w.stock.entrySet()) {
                    if (mixable.getOrDefault(c.job, Set.of()).contains(e.getKey())) have += Math.round(base.getOrDefault(e.getKey(), 0.0) * e.getValue());
                }
                p.sendMessage(Lang.msg("factory.input-short-mixed", "have", EconomyModule.format(have), "need", EconomyModule.format(raw), "job", jobName(c.job)));
                return null;
            }
            return pick.take();
        }
        FactorySpec.Kind k = spec.kinds().get(c.job);
        Map<String, Integer> missing = FactoryWork.missing(w.stock, k.product(w.order).inputs());
        if (!missing.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Integer> e : missing.entrySet()) {
                if (!sb.isEmpty()) sb.append(" · ");
                sb.append(Items.mmName(e.getKey())).append(" ×").append(e.getValue());
            }
            p.sendMessage(Lang.msg("factory.input-short-basic", "missing", sb.toString()));
            return null;
        }
        return k.product(w.order).inputs();
    }

    /** The batch goes in: the line is loaded with what it takes. */
    private void load(Player p, Company c, Map<String, Integer> take) {
        FactoryWork w = c.work;
        long raw = spec.raw(c.job, w.order, base);
        w.load(w.order, take, raw, spec.work().batches(raw));
        changed(c);
        refreshStack(c);
        Location at = stationLoc(c, FactoryLayout.Role.INPUT);
        if (at != null) {
            at.getWorld().playSound(at, Sound.BLOCK_COMPOSTER_FILL_SUCCESS, 0.8f, 0.8f);
            at.getWorld().playSound(at, Sound.BLOCK_PISTON_CONTRACT, 0.5f, 0.7f);
            at.getWorld().spawnParticle(org.bukkit.Particle.HAPPY_VILLAGER, at.clone().add(0.5, 1.1, 0.5), 8, 0.3, 0.2, 0.3);
        }
        HudModule.flash(p, Lang.mm("factory.input-done", "product", spec.productName(c.job, w.loaded), "batches", w.batches));
    }

    // ------------------------------------------------------------------------------------------ ① 투입 screen

    /** The 투입 screen: the order of the feed (top), the hoppers (shuffled, bottom), how far it got, a jam. */
    final class InputView implements InventoryHolder {
        final Company company;
        final FactorySpec.Size order;
        final List<String> sequence = new ArrayList<>();
        final Map<Integer, String> hoppers = new HashMap<>();
        int next;
        long jamUntil;
        Inventory inventory;

        InputView(Company company) {
            this.company = company;
            this.order = company.work.order;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    static final int SEQ0 = 2, HOP0 = 20, FEED = 5;

    /** Up to five of the batch's goods (the most first), to be fed in a shuffled order through shuffled hoppers. */
    private void openInput(Player p, Company c, Map<String, Integer> take) {
        InputView v = new InputView(c);
        List<Map.Entry<String, Integer>> kinds = new ArrayList<>(take.entrySet());
        kinds.sort((x, y) -> Integer.compare(y.getValue(), x.getValue()));
        for (int i = 0; i < kinds.size() && i < FEED; i++) v.sequence.add(kinds.get(i).getKey());
        java.util.Collections.shuffle(v.sequence);
        List<String> mix = new ArrayList<>(v.sequence);
        java.util.Collections.shuffle(mix);
        v.inventory = Bukkit.createInventory(v, 27, screenTitle("factory_input", "product", spec.productName(c.job, c.work.order)));
        for (int i = 0; i < mix.size(); i++) v.hoppers.put(HOP0 + i, mix.get(i));
        drawInput(v, take);
        inputs.put(p.getUniqueId(), v);
        p.openInventory(v.inventory);
        p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_OPEN, 0.7f, 0.8f);
    }

    private void drawInput(InputView v, Map<String, Integer> take) {
        for (int i = 0; i < v.sequence.size(); i++) {
            String id = v.sequence.get(i);
            int n = take.getOrDefault(id, 0);
            ItemStack it = i < v.next ? Items.create("economy:factory_ui_done", 1).orElse(new ItemStack(Material.LIME_DYE))
                    : Items.create(id, 1).orElse(new ItemStack(Material.PAPER));
            int step = i + 1;
            it.editMeta(m -> {
                m.displayName(Lang.item("factory.feed-step", "n", step, "item", Items.mmName(id), "count", n));
                m.lore(List.of(Lang.item(step - 1 < v.next ? "factory.feed-done" : step - 1 == v.next ? "factory.feed-next" : "factory.feed-later")));
            });
            it.setAmount(Math.clamp(step, 1, 64));
            v.inventory.setItem(SEQ0 + i, it);
        }
        for (Map.Entry<Integer, String> e : v.hoppers.entrySet()) {
            ItemStack it = Items.create(e.getValue(), 1).orElse(new ItemStack(Material.PAPER));
            it.editMeta(m -> {
                m.displayName(Lang.item("factory.feed-hopper", "item", Items.mmName(e.getValue())));
                m.lore(List.of(Lang.item("factory.feed-hopper-lore")));
            });
            v.inventory.setItem(e.getKey(), it);
        }
    }

    private void inputClick(Player p, InputView v, int slot) {
        String id = v.hoppers.get(slot);
        if (id == null) return;
        if (now() < v.jamUntil) {
            p.playSound(p.getLocation(), Sound.BLOCK_CHAIN_HIT, 0.7f, 0.6f);
            HudModule.flash(p, Lang.mm("factory.feed-jammed"));
            return;
        }
        Company c = v.company;
        if (companies.get(c.owner) != c || c.work.busy() || c.work.order != v.order) {
            p.closeInventory();
            return;
        }
        if (!id.equals(v.sequence.get(v.next))) {
            v.jamUntil = now() + 1500;
            p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.4f, 0.6f);
            HudModule.flash(p, Lang.mm("factory.feed-wrong", "item", Items.mmName(v.sequence.get(v.next))));
            return;
        }
        v.next++;
        p.playSound(p.getLocation(), Sound.BLOCK_COMPOSTER_FILL, 0.8f, 0.7f + 0.12f * v.next);
        Map<String, Integer> take = takeFor(p, c);
        if (take == null) {
            p.closeInventory();
            return;
        }
        if (v.next >= v.sequence.size()) {
            p.closeInventory();
            load(p, c, take);
            return;
        }
        drawInput(v, take);
    }

    private Location stationLoc(Company c, FactoryLayout.Role r) {
        return stationLoc(c, r, 0);
    }

    /** A station's block (of a line, 1 .. 3; 0: the first of its role). */
    private Location stationLoc(Company c, FactoryLayout.Role r, int line) {
        if (c.site == null) return null;
        FactoryLayout.Station s = line > 0 ? layout(c).station(r, line) : layout(c).station(r);
        World w = Bukkit.getWorld(c.site.world());
        if (s == null || w == null) return null;
        int[] q = c.site.block(s.x(), s.y(), s.z());
        return new Location(w, q[0], q[1], q[2]);
    }

    // ------------------------------------------------------------------------------------------ ② 가공기 (the gauge)

    /** A batch being processed: whose line, the green zone, when it started, its boss bar. */
    final class Gauging {
        final Company company;
        final FactoryWork.Gauge gauge;
        final long start = now();
        final BossBar bar;

        Gauging(Company company, FactoryWork.Gauge gauge, BossBar bar) {
            this.company = company;
            this.gauge = gauge;
            this.bar = bar;
        }

        double marker() {
            return FactoryWork.Gauge.marker((now() - start) / 1000.0, spec.work().gaugeSeconds());
        }
    }

    private void process(Player p, Company c) {
        Gauging g = gauges.get(p.getUniqueId());
        if (g != null) {
            endGauge(p.getUniqueId(), true);
            return;
        }
        for (Gauging o : gauges.values()) {
            if (o.company == c) {
                HudModule.flash(p, Lang.mm("factory.process-running"));
                return;
            }
        }
        if (refusePaused(p, c) != null) return;
        String why = c.work.processRefusal(shelf(c));
        if (why != null) {
            HudModule.flash(p, Lang.mm(switch (why) {
                case "empty" -> "factory.process-empty";
                case "done" -> "factory.process-done";
                default -> "factory.process-shelf";
            }, "shelf", shelf(c)));
            return;
        }
        // 중급 · 고급 특산품은 초록 칸이 좁음 (손이 더 감)
        double green = spec.work().green() * (c.work.loaded == FactorySpec.Size.HIGH ? 0.7 : c.work.loaded == FactorySpec.Size.MID ? 0.85 : 1.0);
        FactoryWork.Gauge zone = FactoryWork.Gauge.of(ThreadLocalRandom.current().nextDouble(), green);
        BossBar bar = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        gauges.put(p.getUniqueId(), new Gauging(c, zone, bar));
        p.showBossBar(bar);
        Location at = stationLoc(c, FactoryLayout.Role.PROCESS);
        if (at != null) at.getWorld().playSound(at, Sound.BLOCK_LEVER_CLICK, 0.8f, 0.7f);
    }

    private void gaugesTick() {
        for (Map.Entry<UUID, Gauging> e : new ArrayList<>(gauges.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            Gauging g = e.getValue();
            if (p == null) {
                endGauge(e.getKey(), false);
                continue;
            }
            double t = (now() - g.start) / 1000.0;
            if (t >= spec.work().gaugeSeconds()) {
                endGauge(e.getKey(), false);
                continue;
            }
            double m = g.marker();
            g.bar.name(Lang.mm("factory.gauge", "bar", g.gauge.bar(m, 24, "<green>■</green>", "<dark_gray>■</dark_gray>", "<white><b>▼</b></white>")));
            g.bar.progress((float) Math.clamp(1 - t / spec.work().gaugeSeconds(), 0, 1));
            g.bar.color(g.gauge.hit(m) ? BossBar.Color.GREEN : BossBar.Color.YELLOW);
            Location at = stationLoc(g.company, FactoryLayout.Role.PROCESS);
            if (at != null && ticks % 6 == 0) {
                at.getWorld().spawnParticle(org.bukkit.Particle.SMOKE, at.clone().add(0.5, 3.2, 0.5), 2, 0.1, 0.05, 0.1, 0.01);
                if (ticks % 12 == 0) at.getWorld().playSound(at, Sound.BLOCK_PISTON_EXTEND, 0.25f, 0.6f);
            }
        }
    }

    /** The batch ends: stopped by the player (a hit if the marker is in the green) or ran out (no hit). */
    private void endGauge(UUID u, boolean stopped) {
        Gauging g = gauges.remove(u);
        if (g == null) return;
        Player p = Bukkit.getPlayer(u);
        if (p != null) p.hideBossBar(g.bar);
        Company c = g.company;
        if (companies.get(c.owner) != c || c.work.processRefusal(shelf(c)) != null) return;
        boolean hit = stopped && g.gauge.hit(g.marker());
        c.work.processed(hit);
        changed(c);
        Location at = stationLoc(c, FactoryLayout.Role.PROCESS);
        if (at != null) at.getWorld().playSound(at, hit ? Sound.BLOCK_ANVIL_LAND : Sound.BLOCK_IRON_DOOR_CLOSE, 0.5f, hit ? 1.6f : 0.9f);
        // a run of hits in a row: a rising note and the count (it ends on a miss)
        int run = hit ? streaks.merge(c.owner, 1, Integer::sum) : 0;
        if (!hit) streaks.remove(c.owner);
        Component said = Lang.mm(hit ? "factory.process-hit" : stopped ? "factory.process-miss" : "factory.process-late",
                "done", c.work.processed, "all", c.work.batches, "shelf", c.work.shelf);
        if (run >= 3) said = said.append(Lang.mm("factory.process-streak", "n", run));
        if (p != null) {
            HudModule.flash(p, said);
            if (run >= 3) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, (float) Math.min(2.0, 0.9 + run * 0.1));
        }
    }

    // ------------------------------------------------------------------------------------------ ③ 포장대

    final class PackView implements InventoryHolder {
        final UUID owner;
        final Company company;
        final long until;
        /** the seven places on the belt: 0 empty, 1 a carton, 2 labelled, 3 crushed */
        final int[] boxes = new int[BOXES];
        Inventory inventory;

        PackView(UUID owner, Company company, long until) {
            this.owner = owner;
            this.company = company;
            this.until = until;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private final Map<UUID, PackView> packs = new HashMap<>();
    private final Map<UUID, InputView> inputs = new HashMap<>();
    static final int BOX0 = 1, BOXES = 7, NEW_BOX = 11, TAPE = 15;
    static final int EMPTY = 0, CARTON = 1, LABELED = 2, DENTED = 3;

    private void openPack(Player p, Company c) {
        if (c.work.shelf <= 0) {
            HudModule.flash(p, Lang.mm(c.work.full() ? "factory.pack-full" : "factory.pack-nothing"));
            return;
        }
        PackView v = new PackView(p.getUniqueId(), c, now() + spec.work().packSeconds() * 1000L);
        v.inventory = Bukkit.createInventory(v, 27, screenTitle("factory_pack", "shelf", String.valueOf(c.work.shelf)));
        ThreadLocalRandom r = ThreadLocalRandom.current();
        java.util.Arrays.fill(v.boxes, CARTON);
        int dents = 1 + r.nextInt(2);
        List<Integer> slots = new ArrayList<>(List.of(0, 1, 2, 3, 4, 5, 6));
        java.util.Collections.shuffle(slots);
        for (int i = 0; i < dents; i++) v.boxes[slots.get(i)] = DENTED;
        v.inventory.setItem(NEW_BOX, ui("economy:factory_ui_box_new", "factory.pack-new-lore"));
        v.inventory.setItem(TAPE, ui("economy:factory_ui_tape", "factory.pack-tape-lore"));
        drawPack(v);
        packs.put(p.getUniqueId(), v);
        p.openInventory(v.inventory);
        p.playSound(p.getLocation(), Sound.ITEM_BUNDLE_INSERT, 0.7f, 1f);
    }

    private ItemStack ui(String id, String loreKey) {
        ItemStack it = Items.create(id, 1).orElse(new ItemStack(Material.PAPER));
        if (loreKey != null) it.editMeta(m -> m.lore(List.of(Lang.item(loreKey))));
        return it;
    }

    private void drawPack(PackView v) {
        for (int i = 0; i < BOXES; i++) {
            v.inventory.setItem(BOX0 + i, switch (v.boxes[i]) {
                case CARTON -> ui("economy:factory_ui_box", "factory.pack-box-lore");
                case LABELED -> ui("economy:factory_ui_box_labeled", null);
                case DENTED -> ui("economy:factory_ui_box_dented", "factory.pack-dented-lore");
                default -> null;
            });
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder h = e.getInventory().getHolder();
        if (h instanceof PackView v) {
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != v.inventory) return;
            packClick(p, v, e.getSlot());
        } else if (h instanceof InputView v) {
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != v.inventory) return;
            inputClick(p, v, e.getSlot());
        } else if (h instanceof RackView v) {
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != v.inventory) return;
            rackClick(p, v, e.getSlot());
        } else if (h instanceof ContractDesk.Board v) {
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != v.inventory) return;
            desk.click(p, v, e.getSlot());
        } else if (h instanceof FactoryOffice.View v) {
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != v.inventory) return;
            offices.click(p, v, e.getSlot());
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getInventory().getHolder();
        if (h instanceof PackView || h instanceof InputView || h instanceof RackView || h instanceof ContractDesk.Board || h instanceof FactoryOffice.View) e.setCancelled(true);
    }

    private void packClick(Player p, PackView v, int slot) {
        if (now() > v.until) {
            p.closeInventory();
            HudModule.flash(p, Lang.mm("factory.pack-late"));
            return;
        }
        if (slot == TAPE) {
            for (int b : v.boxes) {
                if (b != LABELED) {
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.6f);
                    HudModule.flash(p, Lang.mm(b == DENTED ? "factory.pack-dents-left" : b == EMPTY ? "factory.pack-empty-left" : "factory.pack-labels-left"));
                    return;
                }
            }
            Company c = v.company;
            p.closeInventory();
            if (companies.get(c.owner) != c || c.work.shelf <= 0) return;
            int n = c.work.packOne(spec.work().boxesPerBatch());
            changed(c);
            refreshStack(c);
            Location at = stationLoc(c, FactoryLayout.Role.PACK);
            if (at != null) {
                at.getWorld().playSound(at, Sound.ITEM_BOOK_PAGE_TURN, 1f, 0.6f);
                at.getWorld().playSound(at, Sound.BLOCK_WOOL_PLACE, 0.8f, 0.8f);
            }
            HudModule.flash(p, Lang.mm(c.work.full() ? "factory.packed-full" : "factory.packed", "batches", n, "shelf", c.work.shelf, "boxes", c.work.boxes,
                    "full", c.work.boxesFull(spec.work().boxesPerBatch())));
            return;
        }
        if (slot == NEW_BOX) {
            for (int i = 0; i < BOXES; i++) {
                if (v.boxes[i] == EMPTY) {
                    v.boxes[i] = CARTON;
                    p.playSound(p.getLocation(), Sound.ITEM_BUNDLE_DROP_CONTENTS, 0.6f, 1.2f);
                    drawPack(v);
                    return;
                }
            }
            HudModule.flash(p, Lang.mm("factory.pack-no-room"));
            return;
        }
        int i = slot - BOX0;
        if (i < 0 || i >= BOXES) return;
        switch (v.boxes[i]) {
            case DENTED -> {
                v.boxes[i] = EMPTY;
                p.playSound(p.getLocation(), Sound.BLOCK_WOOD_BREAK, 0.6f, 1.2f);
            }
            case CARTON -> {
                v.boxes[i] = LABELED;
                p.playSound(p.getLocation(), Sound.ITEM_BOOK_PUT, 0.8f, 1.4f);
            }
            case EMPTY -> HudModule.flash(p, Lang.mm("factory.pack-place-empty"));
            default -> p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.3f, 1.6f);
        }
        drawPack(v);
    }

    // ------------------------------------------------------------------------------------------ ④ 적재 (forklift)

    /** The parked forklift's seat (FactoryYard: an Interaction over it): the company's key. */
    static final NamespacedKey FORK_KEY = new NamespacedKey("economy", "factory_fork");

    /**
     * Someone on this company's forklift: driven by hand from its bay (pick a pallet up at ④ or the 적재 임시 보관 by
     * driving the forks to it, take it to the 출하장, drive back into the bay to park), or, without the vehicle model,
     * one pallet carried on foot.
     */
    final class Carry {
        final Company company;
        final List<org.bukkit.entity.Display> shown = new ArrayList<>();
        /** since the last thing done (the run's time limit counts from it) */
        long since = now();
        /** the factory forklift (a temporary vehicle the player drives), or 0: carried on foot (no vehicle model loaded) */
        long forklift;
        /**
         * the pallets on the forks, bottom first (up to FactoryHaul.FORKS): each one's id, out of the 적재 임시 보관
         * already, or {@link #LINE1} for line 1's finished pallet from ④ (still counted there until it is shipped)
         */
        final List<String> loads = new ArrayList<>();
        /** when the last one went up (the next waits a moment: the forks are lowered to it) */
        long picked;
        /** set down at the 적재 임시 보관 just now: nothing is picked up there again until the forks leave it */
        boolean stashed;
        /** a finished pallet from ④ is on the forks (it may go to the 적재 임시 보관 or the 출하장) */
        boolean fromLine;
        /** the forklift has left its bay (driving back in parks it) */
        boolean out;
        int trips;
        /** the last place inside the lot it stood (it cannot be driven out): x, y, z, yaw; null before the first */
        double[] last;
        /** where it stands with nobody on it: the click to get back on (FORK_KEY), or null while driven */
        org.bukkit.entity.Interaction seat;

        void dropSeat() {
            if (seat != null && seat.isValid()) seat.remove();
            seat = null;
        }

        Carry(Company company) {
            this.company = company;
        }

        boolean loaded() {
            return !loads.isEmpty();
        }
    }

    /** On the forks: line 1's finished pallet from ④ (not an id). */
    static final String LINE1 = "";

    /** Is line 1's finished pallet on the forks now? (then ④ shows nothing and the 직원 leave it) */
    private boolean lifting(Company c) {
        for (Carry o : carries.values()) if (o.company == c && o.loads.contains(LINE1)) return true;
        return false;
    }

    /** Can the forklift be driven? (the vehicle and its model are there) */
    private boolean forkliftReady() {
        return core.vehicles() != null && core.content().item("economy:factory_forklift").isPresent();
    }

    /** Someone moving a worker: whose, which, its name, until when. */
    private record Placing(UUID company, long worker, String name, long until) {}

    private final Map<UUID, Placing> placing = new HashMap<>();

    /** A 직원 at the line right-clicked by the boss: put them somewhere else (sneaking: back to their own place). */
    @EventHandler(priority = EventPriority.LOW)
    public void onStaffClick(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof org.bukkit.entity.Mannequin mq)) return;
        String tag = mq.getPersistentDataContainer().get(FactoryStaff.STAFF_KEY, PersistentDataType.STRING);
        if (tag == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        String[] t = tag.split(";", 3);
        if (t.length < 3) return;
        Player p = e.getPlayer();
        Company c;
        long worker;
        try {
            c = companies.get(UUID.fromString(t[0]));
            worker = Long.parseLong(t[1]);
        } catch (IllegalArgumentException ex) {
            return;
        }
        if (c == null || c.site == null) return;
        if (!c.boss.equals(p.getUniqueId()) && !p.hasPermission("stsv.economy.admin")) {
            HudModule.flash(p, Lang.mm("factory.not-yours", "name", c.name));
            return;
        }
        if (p.isSneaking()) {
            if (c.more.remove(FactoryStaff.postKey(worker)) != null) changed(c);
            placing.remove(p.getUniqueId());
            HudModule.flash(p, Lang.mm("factory.staff-home", "name", t[2]));
            return;
        }
        placing.put(p.getUniqueId(), new Placing(c.owner, worker, t[2], now() + 60_000));
        mq.swingMainHand();
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
        HudModule.flash(p, Lang.mm("factory.staff-pick", "name", t[2]));
    }

    /**
     * A station clicked while moving a worker: they work there now (① ~ ④ of any line the stage has); whoever stood
     * there takes their old place. True: the click was that.
     */
    private boolean placeWorker(Player p, org.bukkit.block.Block clicked) {
        Placing pl = placing.get(p.getUniqueId());
        if (pl == null) return false;
        if (now() > pl.until()) {
            placing.remove(p.getUniqueId());
            return false;
        }
        Company c = companies.get(pl.company());
        if (c == null || c.site == null) {
            placing.remove(p.getUniqueId());
            return false;
        }
        Hit h = stations.get(Pos.of(clicked));
        String role = h == null || !h.owner().equals(c.owner) ? null : FactoryStaff.role(h.role());
        int line = h == null ? 0 : Math.max(1, h.line());
        if (role == null || line > FactoryLayout.lines(c.stage)) {
            HudModule.flash(p, Lang.mm("factory.staff-pick-bad"));
            return true;
        }
        FactoryStaff.Post mine = null;
        for (Map.Entry<FactoryStaff.Post, dev.stsv.economy.staff.Worker> e : staff.crew(c).entrySet())
            if (e.getValue().id() == pl.worker()) mine = e.getKey();
        dev.stsv.economy.staff.Worker there = staff.at(c, line, role);
        if (there != null && there.id() != pl.worker()) {
            if (mine != null) c.more.put(FactoryStaff.postKey(there.id()), FactoryStaff.postValue(mine));
            else c.more.remove(FactoryStaff.postKey(there.id()));
        }
        c.more.put(FactoryStaff.postKey(pl.worker()), line + ":" + role);
        changed(c);
        placing.remove(p.getUniqueId());
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.5f);
        HudModule.flash(p, Lang.mm("factory.staff-placed", "name", pl.name(), "line", line, "role", FactoryStaff.roleName(role)));
        return true;
    }

    /** The parked forklift right-clicked: get on it. */
    @EventHandler(priority = EventPriority.LOW)
    public void onForklift(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        // its seat, or a 직원 driving it (the boss takes over)
        Entity it = e.getRightClicked();
        if (!(it instanceof org.bukkit.entity.Interaction) && !(it instanceof org.bukkit.entity.Mannequin)) return;
        String key = it.getPersistentDataContainer().get(FORK_KEY, PersistentDataType.STRING);
        if (key == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Company c;
        try {
            c = companies.get(UUID.fromString(key));
        } catch (IllegalArgumentException ex) {
            return;
        }
        if (c == null || c.site == null || building(c.owner) || !standing(c)) return;
        if (!c.boss.equals(p.getUniqueId()) && !p.hasPermission("stsv.economy.admin")) {
            HudModule.flash(p, Lang.mm("factory.not-yours", "name", c.name));
            return;
        }
        if (c.boss.equals(p.getUniqueId())) onSecond.put(p.getUniqueId(), c.second());
        for (Map.Entry<UUID, Carry> o : new ArrayList<>(carries.entrySet())) {
            if (o.getValue().company != c) continue;
            // the forklift left standing where someone got off: get back on it
            Carry left = o.getValue();
            var vm = core.vehicles();
            if (left.forklift == 0 || vm == null || vm.temporaryDriver(left.forklift) != null || p.isInsideVehicle()) return;
            if (!o.getKey().equals(p.getUniqueId()) && carries.containsKey(p.getUniqueId())) return;
            if (!vm.seatTemporary(left.forklift, p)) return;
            carries.remove(o.getKey());
            carries.put(p.getUniqueId(), left);
            left.dropSeat();
            p.playSound(p.getLocation(), Sound.BLOCK_PISTON_EXTEND, 0.7f, 0.5f);
            HudModule.flash(p, Lang.mm("factory.forklift-again"));
            return;
        }
        if (carries.containsKey(p.getUniqueId()) || p.isInsideVehicle()) return;
        double[] bay = c.site.at((FactoryLayout.FORK_X0 + FactoryLayout.FORK_X1 + 1) / 2.0, 0, (FactoryLayout.AISLE_Z0 + FactoryLayout.AISLE_Z1 + 1) / 2.0);
        double[] took = haul.yield(c, it);   // the 직원 get off where they are: the boss drives on from there
        Carry carry = new Carry(c);
        carry.forklift = spawnForklift(p, c, new Location(p.getWorld(), bay[0], bay[1], bay[2]));
        if (carry.forklift == 0) return;
        if (took != null) {
            core.vehicles().placeTemporary(carry.forklift, took[0], took[1], took[2], (float) took[3]);
            p.sendMessage(Lang.msg("factory.forklift-took"));
        }
        carries.put(p.getUniqueId(), carry);
        yard.refresh(c);
        p.playSound(p.getLocation(), Sound.BLOCK_PISTON_EXTEND, 0.7f, 0.5f);
        HudModule.flash(p, Lang.mm("factory.forklift-start"));
    }

    /** 적재 임시 보관 clicked: drive the forklift's forks to it (on foot, without the vehicle: one pallet carried). */
    private void fromHold(Player p, Company c) {
        if (haul.free(c, 1).isEmpty()) {
            HudModule.flash(p, Lang.mm("factory.hold-empty"));
            return;
        }
        if (forkliftReady()) {
            if (!carries.containsKey(p.getUniqueId())) HudModule.flash(p, Lang.mm("factory.forklift-go"));
            return;
        }
        for (Carry o : carries.values()) if (o.company == c) return;
        if (carries.containsKey(p.getUniqueId())) return;
        Carry carry = new Carry(c);
        String held = takeHeld(c);
        if (held == null) return;
        carry.loads.add(held);
        carry.shown.addAll(stackDisplays(p.getWorld(), p.getLocation(), 6, true, heldModel(held)));
        carries.put(p.getUniqueId(), carry);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 * CARRY_SECONDS, 0, false, false, false));
        p.playSound(p.getLocation(), Sound.BLOCK_PISTON_EXTEND, 0.7f, 0.5f);
        HudModule.flash(p, Lang.mm("factory.carry-start"));
        yard.refresh(c);
    }

    /** One pallet out of the 적재 임시 보관 that the 직원 are not moving (its id), or null. */
    private String takeHeld(Company c) {
        List<String> free = haul.free(c, 1);
        if (free.isEmpty()) return null;
        String id = free.getFirst();
        int n = c.hold.get(id);
        if (n <= 1) c.hold.remove(id);
        else c.hold.put(id, n - 1);
        changed(c);
        return id;
    }

    private static String heldModel(String id) {
        FactorySpec.Pallet pl = FactorySpec.pallet(id);
        String model = pl == null ? null : FactorySpec.palletId(pl.job(), pl.size(), 1);
        return model == null ? null : model.substring(model.indexOf(':') + 1, model.length() - 2);
    }

    /** How long the forklift may go without doing anything (s), and a pallet carried on foot at most. */
    static final int CARRY_SECONDS = 240;

    private void pallet(Player p, Company c) {
        FactoryWork w = c.work;
        if (!w.busy()) {
            HudModule.flash(p, !c.pile.isEmpty() && forkliftReady() ? Lang.mm("factory.forklift-go") : Lang.mm("factory.pallet-empty"));
            return;
        }
        if (!w.full()) {
            HudModule.flash(p, Lang.mm("factory.pallet-filling", "boxes", w.boxes, "full", w.boxesFull(spec.work().boxesPerBatch())));
            return;
        }
        if (forkliftReady()) {
            if (!carries.containsKey(p.getUniqueId())) HudModule.flash(p, Lang.mm("factory.forklift-go"));
            return;
        }
        for (Carry o : carries.values()) if (o.company == c) return;
        if (carries.containsKey(p.getUniqueId())) return;
        Carry carry = new Carry(c);
        carry.loads.add(LINE1);
        carry.shown.addAll(stackDisplays(p.getWorld(), p.getLocation(), 6, true, palletModel(c)));
        carries.put(p.getUniqueId(), carry);
        dropStack(c.owner);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 * CARRY_SECONDS, 0, false, false, false));
        p.playSound(p.getLocation(), Sound.BLOCK_PISTON_EXTEND, 0.7f, 0.5f);
        HudModule.flash(p, Lang.mm("factory.carry-start"));
    }

    /**
     * The factory forklift (items/factory.yml factory_forklift) at a place (its bay), facing along the lane to the back
     * door, with this player at its wheel; its id, or 0 when there is none.
     */
    private long spawnForklift(Player p, Company c, Location at) {
        var vm = core.vehicles();
        var item = vm == null ? java.util.Optional.<dev.stsv.core.content.CustomItem>empty() : core.content().item("economy:factory_forklift");
        if (item.isEmpty() || c.site == null) return 0;
        World w = Bukkit.getWorld(c.site.world());
        if (w == null) return 0;
        double[] to = c.site.at(FactoryLayout.BACK_X0 + 2.5, 0, (FactoryLayout.AISLE_Z0 + FactoryLayout.AISLE_Z1 + 1) / 2.0);
        double dx = to[0] - at.getX(), dz = to[2] - at.getZ(), len = Math.max(1e-6, Math.hypot(dx, dz));
        float yaw = (float) Math.toDegrees(Math.atan2(-dx / len, dz / len));
        long id = vm.spawnTemporary(item.get(), w, at.getX(), at.getY(), at.getZ(), yaw, null, p);
        if (id != 0) vm.letOutOfTemporary(id);
        return id;
    }

    private void carriesTick() {
        for (Map.Entry<UUID, Carry> e : new ArrayList<>(carries.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            Carry c = e.getValue();
            if (p == null || c.company.site == null || !p.getWorld().getName().equals(c.company.site.world())) {
                endCarry(e.getKey(), null);
                continue;
            }
            if (c.forklift == 0 && now() - c.since > CARRY_SECONDS * 1000L) {
                endCarry(e.getKey(), null);
                continue;
            }
            Location l = p.getLocation();
            Location front;
            boolean driving = true;
            HallLayout.Site s = c.company.site;
            FactoryLayout.Layout lay = layout(c.company);
            HallLayout.Box lb = lay.bounds();
            int[] lot = s.box(new HallLayout.Box(lb.minX(), -2, lb.minZ(), lb.maxX(), FactoryLayout.CLEAR_TOP, lb.maxZ()));
            if (c.forklift != 0) {
                var vm = core.vehicles();
                var st = vm == null ? null : vm.temporaryState(c.forklift);
                if (st == null || !vm.temporaryAlive(c.forklift)) {
                    endCarry(e.getKey(), null);
                    continue;
                }
                driving = vm.drivesTemporary(c.forklift, p);
                // it cannot leave the lot: driven past its edge it is put back where it last stood inside
                if (!in(new Location(p.getWorld(), st.x, st.y, st.z), lot) && c.last != null) {
                    vm.placeTemporary(c.forklift, c.last[0], c.last[1], c.last[2], (float) c.last[3]);
                    if (driving) HudModule.flash(p, Lang.mm("factory.carry-out"));
                } else {
                    c.last = new double[]{st.x, st.y, st.z, st.yaw};
                }
                double rad = Math.toRadians(st.yaw);
                l = new Location(p.getWorld(), st.x, st.y, st.z, (float) st.yaw, 0);
                front = new Location(p.getWorld(), st.x - Math.sin(rad) * 1.6, st.y + 0.05, st.z + Math.cos(rad) * 1.6, (float) st.yaw, 0);
                if (!driving) {
                    // got off: it stays where it is (with what is on its forks) until someone gets back on
                    if (c.seat == null || !c.seat.isValid()) {
                        if (c.seat == null) HudModule.flash(p, Lang.mm("factory.forklift-left"));
                        Company co = c.company;
                        c.seat = p.getWorld().spawn(l, org.bukkit.entity.Interaction.class, it -> {
                            it.setPersistent(false);
                            it.setInteractionWidth(2.2f);
                            it.setInteractionHeight(2.0f);
                            it.setResponsive(true);
                            it.getPersistentDataContainer().set(FORK_KEY, PersistentDataType.STRING, co.owner.toString());
                        });
                    } else c.seat.teleport(l);
                } else c.dropSeat();
            } else {
                org.bukkit.util.Vector dir = l.getDirection().setY(0);
                if (dir.lengthSquared() < 1e-6) dir = new org.bukkit.util.Vector(0, 0, 1);
                dir.normalize().multiply(1.3);
                front = l.clone().add(dir);
                front.setYaw(l.getYaw());
                front.setPitch(0);
            }
            for (org.bukkit.entity.Display d : c.shown) d.teleport(front);
            if (!driving) continue;
            int[] ship = s.box(lay.ship());
            if (c.forklift == 0) {
                if (!in(l, lot)) {
                    HudModule.flash(p, Lang.mm("factory.carry-out"));
                    endCarry(e.getKey(), null);
                } else if (in(l, ship)) endCarry(e.getKey(), p);
                continue;
            }
            int[] bay = s.box(new HallLayout.Box(FactoryLayout.FORK_X0, -1, FactoryLayout.AISLE_Z0, FactoryLayout.FORK_X1, 3, FactoryLayout.AISLE_Z1));
            boolean inBay = in(l, bay);
            if (!inBay) c.out = true;
            int[] hold = holdBox(s);
            if (!in(front, hold)) c.stashed = false;
            if (c.loaded() && (in(l, ship) || in(front, ship))) ship(c, p);
            else if (c.fromLine && in(front, hold)) stash(c, p);
            else if (!c.loaded() && c.out && inBay) {
                p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.8f, 0.7f);
                HudModule.flash(p, Lang.mm("factory.forklift-parked", "trips", c.trips));
                endCarry(e.getKey(), null);
            } else if (c.loads.size() < FactoryHaul.FORKS && now() - c.picked > 1200) {
                pickUp(p, c, front);
            }
        }
    }

    /**
     * Forks near ④'s finished pallet or at the 적재 임시 보관 with room on them: one more pallet goes up, on top of
     * what is there (up to FactoryHaul.FORKS; one at a time, a moment apart).
     */
    private void pickUp(Player p, Carry c, Location front) {
        Company co = c.company;
        HallLayout.Site s = co.site;
        String got = null;
        if (co.work.busy() && co.work.full()) {
            HallLayout.Point pt = FactoryLayout.palletPoint(1);
            double[] at = s.at(pt.x(), pt.y(), pt.z());
            double dx = front.getX() - at[0], dz = front.getZ() - at[2];
            if (dx * dx + dz * dz < 2.2 * 2.2 && Math.abs(front.getY() - at[1]) < 2.5) got = LINE1;
        }
        if (got == null && !co.pile.isEmpty()) {
            HallLayout.Point pt = FactoryLayout.palletPoint(1);
            double[] at = s.at(pt.x(), pt.y(), pt.z());
            double dx = front.getX() - at[0], dz = front.getZ() - at[2];
            if (dx * dx + dz * dz < 3.2 * 3.2 && Math.abs(front.getY() - at[1]) < 2.5) {
                got = co.pile.keySet().iterator().next();
                take(co.pile, got);
                changed(co);
                c.fromLine = true;
            }
        }
        if (got == null && !co.hold.isEmpty() && !c.stashed && !c.fromLine && in(front, holdBox(s))) got = takeHeld(co);
        if (got == null) return;
        if (got.equals(LINE1)) {
            // off the scale at once: the line starts the next pallet while this one rides on the forks
            int q = quality(co, co.work.hits, co.work.batches, 1);
            String id = FactorySpec.palletId(co.job, co.work.loaded, q);
            if (q == FactorySpec.LUXURY) luxury(co, co.work.loaded);
            co.work.ship(id);
            if (!co.work.takeOut(id)) {
                changed(co);
                refreshStack(co);
                return;
            }
            changed(co);
            c.fromLine = true;
            got = id;
            refreshStack(co);
        }
        c.loads.add(got);
        c.since = now();
        c.picked = now();
        showLoads(c, front);
        yard.refresh(co);
        p.playSound(front, Sound.BLOCK_PISTON_EXTEND, 0.8f, 0.6f);
        p.playSound(front, Sound.BLOCK_CHAIN_PLACE, 0.8f, 0.8f);
        HudModule.flash(p, c.loads.size() == 1 ? Lang.mm("factory.forklift-loaded")
                : Lang.mm("factory.forklift-more", "n", c.loads.size(), "max", FactoryHaul.FORKS));
    }

    /** How many pallets the pile at 1번 라인's ④ holds; more go straight to the 적재 임시 보관. */
    static final int PILE_MAX = FactoryLayout.PILE_SLOTS.size() * FactoryLayout.PILE_HIGH;

    /**
     * 1번 라인's finished pallet off the scale onto the pile beside it (the line starts the next one); with 직원 on
     * shift the pile goes to the 적재 임시 보관 one a second, their forklift fetching each.
     */
    private void pileUp(Company c) {
        FactoryWork w = c.work;
        boolean staffed = staffed(c);
        if (staffed && !c.pile.isEmpty()) {
            String id = c.pile.keySet().iterator().next();
            take(c.pile, id);
            c.hold.merge(id, 1, Integer::sum);
            haul.finished(c, 1, id);
            changed(c);
            yard.refresh(c);
        }
        if (staffed || !w.busy() || !w.full() || lifting(c)) return;
        for (Gauging g : gauges.values()) if (g.company == c) return;
        int q = quality(c, w.hits, w.batches, 1);
        String id = FactorySpec.palletId(c.job, w.loaded, q);
        if (q == FactorySpec.LUXURY) luxury(c, w.loaded);
        w.ship(id);
        if (w.takeOut(id)) (c.piled() < PILE_MAX ? c.pile : c.hold).merge(id, 1, Integer::sum);
        changed(c);
        refreshStack(c);
        yard.refresh(c);
        Location at = stationLoc(c, FactoryLayout.Role.PALLET);
        if (at != null) at.getWorld().playSound(at, Sound.BLOCK_WOOD_PLACE, 0.8f, 0.8f);
    }

    private static void take(Map<String, Integer> counts, String id) {
        int n = counts.getOrDefault(id, 0);
        if (n <= 1) counts.remove(id);
        else counts.put(id, n - 1);
    }

    /** Where the forks reach the 적재 임시 보관 (to pick up or to set down). */
    private static int[] holdBox(HallLayout.Site s) {
        return s.box(new HallLayout.Box(FactoryLayout.HOLD_X0 - 2, -1, FactoryLayout.HOLD_Z0 - 2, FactoryLayout.HOLD_X1 + 2, 3, FactoryLayout.HOLD_Z1 + 1));
    }

    /**
     * Line 1's finished pallet (and whatever is on top of it) set down at the 적재 임시 보관: the boss's own ④ into
     * the hold, like the 직원 do; the 직원's forklifts take it on to the 출하장 later.
     */
    private void stash(Carry c, Player p) {
        Company co = c.company;
        if (companies.get(co.owner) != co) return;
        int done = 0;
        for (String held : c.loads) {
            if (!held.equals(LINE1)) {
                co.hold.merge(held, 1, Integer::sum);
                done++;
            } else if (co.work.full()) {
                int q = quality(co, co.work.hits, co.work.batches, 1);
                String id = FactorySpec.palletId(co.job, co.work.loaded, q);
                if (q == FactorySpec.LUXURY) luxury(co, co.work.loaded);
                co.work.ship(id);
                if (co.work.takeOut(id)) co.hold.merge(id, 1, Integer::sum);
                done++;
            }
        }
        changed(co);
        c.loads.clear();
        c.fromLine = false;
        c.shown.forEach(Entity::remove);
        c.shown.clear();
        c.since = now();
        c.stashed = true;
        p.playSound(p.getLocation(), Sound.BLOCK_PISTON_CONTRACT, 0.8f, 0.6f);
        p.playSound(p.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.9f, 0.8f);
        HudModule.flash(p, Lang.mm("factory.forklift-stashed", "n", done));
        refreshStack(co);
        yard.refresh(co);
    }

    /**
     * The pallets on the forks: one more went up, so only it is added on top of those already shown (nothing taken away
     * and put back, which would blink); drawn whole only when what is shown is not the forks with the loads under it.
     */
    private void showLoads(Carry c, Location front) {
        List<String> models = new ArrayList<>();
        for (String id : c.loads) {
            String model = id.equals(LINE1) ? palletModel(c.company) : heldModel(id);
            if (model != null) models.add(model);
        }
        int have = c.shown.size() - 1;
        boolean onForks = have >= 0 && have < models.size() && c.shown.stream().allMatch(Entity::isValid)
                && c.shown.getFirst() instanceof BlockDisplay;
        if (onForks) {
            float lift = 0.35f;
            for (int i = 0; i < have; i++) lift += FactoryYard.HEIGHTS.getOrDefault(models.get(i), 16f) / 16f;
            Location base = c.shown.getFirst().getLocation();
            for (int i = have; i < models.size(); i++) {
                c.shown.add(palletDisplay(front.getWorld(), base, models.get(i), lift));
                lift += FactoryYard.HEIGHTS.getOrDefault(models.get(i), 16f) / 16f;
            }
            return;
        }
        c.shown.forEach(Entity::remove);
        c.shown.clear();
        c.shown.addAll(forkDisplays(front.getWorld(), front, models, true));
    }

    /**
     * Pallets (their models, bottom first) as carried on forks (carried: lifted a little, a yellow fork under them) or
     * standing on the floor, each right on the one under it (FactoryYard.HEIGHTS). Not saved.
     */
    List<org.bukkit.entity.Display> forkDisplays(World w, Location at, List<String> models, boolean carried) {
        List<org.bukkit.entity.Display> out = new ArrayList<>();
        Location base = at.clone();
        base.setPitch(0);
        if (carried) out.add(w.spawn(base, BlockDisplay.class, d -> look(d, Material.YELLOW_CONCRETE.createBlockData(), new Vector3f(-0.45f, 0.05f, -0.9f),
                new Vector3f(0.12f, 0.3f, 0.5f))));
        float lift = carried ? 0.35f : 0f;
        for (String model : models) {
            out.add(palletDisplay(w, base, model, lift));
            lift += FactoryYard.HEIGHTS.getOrDefault(model, 16f) / 16f;
        }
        return out;
    }

    private static boolean in(Location l, int[] b) {
        return l.getX() >= b[0] && l.getX() < b[3] + 1 && l.getZ() >= b[2] && l.getZ() < b[5] + 1 && l.getY() >= b[1] - 1 && l.getY() < b[4] + 2;
    }

    /** The pallets on the forks are set down at the 출하장: on the 출하 랙 (the forks are empty again). */
    private void ship(Carry c, Player p) {
        Company co = c.company;
        int done = 0;
        boolean live = companies.get(co.owner) == co;
        for (String held : c.loads) {
            if (!live) break;
            if (!held.equals(LINE1)) {
                co.work.rack.merge(held, 1, Integer::sum);
                changed(co);
                FactorySpec.Pallet pl = FactorySpec.pallet(held);
                String product = pl == null ? held : spec.productName(pl.job(), pl.size());
                String q = pl == null ? "" : FactorySpec.QUALITY[Math.clamp(pl.quality(), 1, FactorySpec.QUALITY.length - 1)];
                shippedNote(p, co, product, q);
                done++;
            } else if (co.work.full()) {
                int q = quality(co, co.work.hits, co.work.batches, 1);
                String id = FactorySpec.palletId(co.job, co.work.loaded, q);
                if (q == FactorySpec.LUXURY) luxury(co, co.work.loaded);
                String product = spec.productName(co.job, co.work.loaded);
                co.work.ship(id);
                changed(co);
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.9f, 1.0f);
                shippedNote(p, co, product, FactorySpec.QUALITY[q]);
                done++;
            }
        }
        if (done > 1) HudModule.flash(p, Lang.mm("factory.shipped-many", "n", done));
        c.loads.clear();
        c.fromLine = false;
        c.shown.forEach(Entity::remove);
        c.shown.clear();
        c.since = now();
        if (done > 0) {
            c.trips++;
            if (c.forklift != 0 && c.trips == 1) p.sendMessage(Lang.msg("factory.forklift-back"));
        }
        refreshStack(co);
        yard.refresh(co);
    }

    private void shippedNote(Player p, Company co, String product, String quality) {
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.9f, 1.3f);
        HudModule.flash(p, Lang.mm("factory.shipped", "product", product, "quality", quality));
        p.sendMessage(Lang.msg("factory.shipped-chat", "product", product, "quality", quality,
                "rack", co.work.rack.values().stream().mapToInt(Integer::intValue).sum()));
    }

    /** The forklift run ends: shipped first if this player brought it to the 출하장 on foot; a pallet still on the forks goes back. */
    private void endCarry(UUID u, Player shippedBy) {
        Carry c = carries.get(u);
        if (c == null) return;
        if (shippedBy != null && c.loaded()) ship(c, shippedBy);
        carries.remove(u);
        c.dropSeat();
        c.shown.forEach(Entity::remove);
        if (c.forklift != 0 && core.vehicles() != null) core.vehicles().removeTemporary(c.forklift);
        Player p = Bukkit.getPlayer(u);
        if (p != null && c.forklift == 0) p.removePotionEffect(PotionEffectType.SLOWNESS);
        Company co = c.company;
        if (companies.get(co.owner) == co) {
            boolean back = false;
            for (String held : c.loads) {
                if (held.equals(LINE1)) continue;
                co.hold.merge(held, 1, Integer::sum);   // back where it was taken from
                back = true;
            }
            if (back) changed(co);
        }
        c.loads.clear();
        c.fromLine = false;
        refreshStack(co);
        yard.refresh(co);
    }

    // ------------------------------------------------------------------------------------------ the boxes on the pallet spot

    /** The finished pallet's own 3D model (models/factory_pallets.py: one per job and size), or null when nothing is loaded. */
    private static String palletModel(Company c) {
        if (c.work.loaded == null) return null;
        String id = FactorySpec.palletId(c.job, c.work.loaded, 1);
        return id.substring(id.indexOf(':') + 1, id.length() - 2);
    }

    /** The finished pallet as its model on the floor at a point (raised by lift), turned to yaw. */
    private org.bukkit.entity.ItemDisplay palletDisplay(World w, Location at, String model, float lift) {
        ItemStack shown = new ItemStack(Material.PAPER);
        shown.editMeta(m -> m.setItemModel(new org.bukkit.NamespacedKey("economy", "model/" + model)));
        return w.spawn(at, org.bukkit.entity.ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(shown);
            d.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.FIXED);
            // drawn at real size, its floor at model y 0: FIXED draws model (8, 8, 8) at the entity
            d.setTransformation(new Transformation(new Vector3f(0, 0.5f + lift, 0), new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf()));
            d.setTeleportDuration(2);
            d.setViewRange(0.6f);
            d.getPersistentDataContainer().set(SHOWN, PersistentDataType.BYTE, (byte) 1);
        });
    }

    /** Displays of a pallet with this many levels of boxes (or the finished one's model), at a point (not saved, seen by all near). */
    private List<org.bukkit.entity.Display> stackDisplays(World w, Location at, int levels, boolean carried, String model) {
        List<org.bukkit.entity.Display> out = new ArrayList<>();
        Location base0 = at.clone();
        base0.setPitch(0);
        float lift = carried ? 0.35f : 0f;
        if (model != null) {
            if (carried) out.add(w.spawn(base0, BlockDisplay.class, d -> look(d, Material.YELLOW_CONCRETE.createBlockData(), new Vector3f(-0.45f, 0.05f, -0.9f),
                    new Vector3f(0.12f, 0.3f, 0.5f))));
            out.add(palletDisplay(w, base0, model, lift));
            return out;
        }
        out.add(w.spawn(base0, BlockDisplay.class, d -> look(d, Material.OAK_SLAB.createBlockData(), new Vector3f(-0.5f, lift, -0.5f), new Vector3f(1, 1, 1))));
        if (carried) {
            out.add(w.spawn(base0, BlockDisplay.class, d -> look(d, Material.YELLOW_CONCRETE.createBlockData(), new Vector3f(-0.45f, 0.05f, -0.9f),
                    new Vector3f(0.12f, 0.3f, 0.5f))));
            out.add(w.spawn(base0, BlockDisplay.class, d -> look(d, Material.YELLOW_CONCRETE.createBlockData(), new Vector3f(0.33f, 0.05f, -0.9f),
                    new Vector3f(0.12f, 0.3f, 0.5f))));
        }
        BlockData crate = Bukkit.createBlockData("minecraft:barrel[facing=up]");
        for (int i = 0; i < levels; i++) {
            float y = lift + 0.5f + i * 0.27f;
            out.add(w.spawn(base0, BlockDisplay.class, d -> look(d, crate, new Vector3f(-0.42f, y, -0.42f), new Vector3f(0.84f, 0.26f, 0.84f))));
        }
        return out;
    }

    private void look(BlockDisplay d, BlockData data, Vector3f at, Vector3f size) {
        d.setPersistent(false);
        d.setBlock(data);
        d.setTransformation(new Transformation(at, new Quaternionf(), size, new Quaternionf()));
        d.setTeleportDuration(2);
        d.setViewRange(0.6f);
        d.getPersistentDataContainer().set(SHOWN, PersistentDataType.BYTE, (byte) 1);
    }

    private void dropStack(UUID owner) {
        List<org.bukkit.entity.Display> l = stacks.remove(owner);
        if (l != null) l.forEach(Entity::remove);
    }

    /**
     * A factory on the 4 x 3 lot built before today's look (its "decor" older): rebuilt in place as the layout has it now,
     * one at a time, once nobody is using its line; what was in chests goes to the boss by mail. (A factory still on the
     * old 3 x 2 lot waits: /회사 부지 grows it onto its 4 x 3 chunks, the same rebuild.)
     */
    private void rebuildOld() {
        if (job != null && job.running()) return;
        for (Company c : companies.values()) {
            if (c.site == null || !big(c) || FactoryLayout.DECOR.equals(c.more.get("decor")) || rebuildFailed.contains(c.owner)) continue;
            if (carries.values().stream().anyMatch(o -> o.company == c) || haul.busy(c) || gauges.values().stream().anyMatch(g -> g.company == c)) continue;
            if (Bukkit.getWorld(c.site.world()) == null) continue;
            dropStack(c.owner);
            belt.reset(c.owner);
            yard.reset(c.owner);
            try {
                job = FactoryBuilder.grow(eco, c.owner, c.site, FactoryLayout.of(c.stage, c.name, c.color), null, undoFile(c.owner),
                        HallBuilder.Settings.of(eco.getConfig()), null, done -> {
                            c.more.put("decor", FactoryLayout.DECOR);
                            changed(c);
                            reindex();
                            for (ItemStack r : done.returned()) eco.mail().deliver(c.boss, r, "factory_cleared");
                            refreshStack(c);
                            Player boss = Bukkit.getPlayer(c.boss);
                            if (boss != null) boss.sendMessage(Lang.msg("factory.refit-done", "name", c.name, "mailed", done.returned().size()));
                            eco.getLogger().info("[회사] " + c.name + " 공장을 새 설계도로 다시 지음");
                        });
            } catch (IOException | IllegalArgumentException e) {
                eco.getLogger().warning("[회사] " + c.name + " 공장을 다시 짓지 못함: " + e);
                rebuildFailed.add(c.owner);
            }
            return;   // one at a time
        }
    }

    /** How many displays the pallet spot shows now: the finished model (1), the pallet and its levels of boxes, or none. */
    private int stackShown(Company c) {
        int levels = c.work.levels(spec.work().boxesPerBatch());
        if (!c.work.busy() || levels == 0) return 0;
        if (lifting(c)) return 0;
        return c.work.full() && palletModel(c) != null ? 1 : levels + 1;
    }

    /** The pallet spot shows the boxes packed so far (not while it is being carried). */
    private void refreshStack(Company c) {
        dropStack(c.owner);
        if (c.site == null) return;
        if (lifting(c)) return;
        int levels = c.work.levels(spec.work().boxesPerBatch());
        if (!c.work.busy() || levels == 0) return;
        World w = Bukkit.getWorld(c.site.world());
        if (w == null) return;
        FactoryLayout.Layout l = layout(c);
        double[] at = c.site.at(l.pallet().x(), l.pallet().y(), l.pallet().z());
        if (!w.isChunkLoaded((int) Math.floor(at[0]) >> 4, (int) Math.floor(at[2]) >> 4)) return;
        // done: the finished pallet itself (its 3D model); filling: a wooden pallet on the scale, the boxes on it
        List<org.bukkit.entity.Display> shown = new ArrayList<>();
        if (c.work.full() && palletModel(c) != null) {
            shown.add(palletDisplay(w, new Location(w, at[0], at[1], at[2], c.site.yaw(0), 0), palletModel(c), 0));
            stacks.put(c.owner, shown);
            return;
        }
        BlockData crate = Bukkit.createBlockData("minecraft:barrel[facing=up]");
        Location loc = new Location(w, at[0], at[1], at[2], c.site.yaw(0), 0);
        BlockData wood = Bukkit.createBlockData("minecraft:oak_planks");
        shown.add(w.spawn(loc, BlockDisplay.class, d -> look(d, wood, new Vector3f(-0.45f, 0, -0.45f), new Vector3f(0.9f, 0.12f, 0.9f))));
        for (int i = 0; i < levels; i++) {
            float y = 0.12f + i * 0.27f;
            shown.add(w.spawn(loc, BlockDisplay.class, d -> look(d, crate, new Vector3f(-0.42f, y, -0.42f), new Vector3f(0.84f, 0.26f, 0.84f))));
        }
        if (!shown.isEmpty()) stacks.put(c.owner, shown);
    }

    // ------------------------------------------------------------------------------------------ 출하 랙

    final class RackView implements InventoryHolder {
        final Company company;
        final List<String> ids = new ArrayList<>();
        Inventory inventory;

        RackView(Company company) {
            this.company = company;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    /** For the 사무실 screen: the base prices, a company's upkeep, the companies, the 1공장 / 2공장 a boss works now. */
    Map<String, Double> base() {
        return base;
    }

    long upkeepOf(Company c) {
        return upkeep(c);
    }

    /** A boss's first factory (null: none). */
    Company firstOf(UUID boss) {
        return companies.get(boss);
    }

    void onSecondOf(Player p, boolean second) {
        onSecond.put(p.getUniqueId(), second);
    }

    void openRackOf(Player p, Company c) {
        openRack(p, c);
    }

    /** May this player work this company's office now (its boss, an admin) and is it standing (not being built)? */
    boolean mayRun(Player p, Company c) {
        return companies.containsValue(c) && !building(c.owner) && (c.boss.equals(p.getUniqueId()) || p.hasPermission("stsv.economy.admin"));
    }

    private void openRack(Player p, Company c) {
        RackView v = new RackView(c);
        v.inventory = Bukkit.createInventory(v, 27, screenTitle("factory_rack", "name", c.name));
        drawRack(v);
        p.openInventory(v.inventory);
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.6f, 0.9f);
    }

    private void drawRack(RackView v) {
        v.inventory.clear();
        v.ids.clear();
        int slot = 0;
        for (Map.Entry<String, Integer> e : v.company.work.rack.entrySet()) {
            if (slot >= 27) break;
            ItemStack icon = pallet(v.company, e.getKey());
            icon.setAmount(Math.clamp(e.getValue(), 1, 64));
            int n = e.getValue();
            icon.editMeta(m -> {
                List<Component> lore = new ArrayList<>(m.hasLore() ? m.lore() : List.of());
                lore.add(Lang.item("factory.rack-count", "count", n));
                lore.add(Lang.item("factory.rack-take"));
                m.lore(lore);
                m.setMaxStackSize(64);
            });
            v.inventory.setItem(slot++, icon);
            v.ids.add(e.getKey());
        }
    }

    private void rackClick(Player p, RackView v, int slot) {
        if (slot < 0 || slot >= v.ids.size()) return;
        String id = v.ids.get(slot);
        Company c = v.company;
        if (companies.get(c.owner) != c) return;
        ItemStack it = pallet(c, id);
        if (Items.room(p.getInventory(), it) < 1) {
            HudModule.flash(p, Lang.mm("factory.rack-full"));
            return;
        }
        if (!c.work.takeOut(id)) return;
        changed(c);
        p.getInventory().addItem(it);
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 0.8f);
        drawRack(v);
    }

    /** One pallet item of a company: its company's name on it, whose it is. */
    ItemStack pallet(Company c, String id) {
        ItemStack it = Items.create(id, 1).orElse(new ItemStack(Material.PAPER));
        it.editMeta(m -> {
            List<Component> lore = new ArrayList<>(m.hasLore() ? m.lore() : List.of());
            lore.add(0, Lang.item("factory.pallet-maker", "name", c.name, "color", c.color));
            m.lore(lore);
            m.getPersistentDataContainer().set(PALLET_OWNER, PersistentDataType.STRING, c.boss.toString());
        });
        return it;
    }

    /** Is this a pallet (only an export port buys it)? */
    public static boolean isPallet(ItemStack it) {
        return it != null && !it.isEmpty() && FactorySpec.pallet(Items.key(it)) != null;
    }

    // ------------------------------------------------------------------------------------------ every second

    private void second() {
        // 2단계 컨베이어 (3단계 직원): ① 투입 · ② 가공 by themselves while the owner is on (or away, up to the stage's hours)
        for (Company c : companies.values()) {
            FactorySpec.Stage st = spec.stage(c.stage);
            if (!st.auto() || !standing(c) || c.paused || building(c.owner) || !running(c, st)) continue;
            int t = autoClock.merge(c.owner, 1, Integer::sum);
            if (t < stepSeconds(c, 1, nextRole(c, 1))) continue;
            autoClock.put(c.owner, 0);
            autoStep(c, st);
        }
        // 3단계 2번 라인, 5단계 3번 라인: run by the 직원 on shift, beside the first; their pallets go to the 적재 임시 보관
        for (Company c : companies.values()) {
            if (building(c.owner) || !standing(c)) continue;
            int[] t = lineClock.computeIfAbsent(c.owner, k -> new int[4]);
            for (int line = 2; line <= 3; line++) {
                if (!lineRuns(c, line)) continue;
                if (++t[line] < stepSeconds(c, line, nextRole(c, line))) continue;
                t[line] = 0;
                lineStep(c, spec.stage(c.stage), line);
            }
        }
        // 1번 라인 ④: a finished pallet goes on the pile beside the scale, so the line never waits for the forklift
        for (Company c : companies.values()) if (standing(c) && !building(c.owner)) pileUp(c);
        // the 직원 drive the forklift whenever it is free: ④ → 적재 임시 보관 → 출하장
        haul.second(companies.values());
        buyer.second(companies.values());
        guard.second(companies.values());
        staff.tick(companies.values());
        belt.tick(companies.values());
        yard.tick(companies.values());
        rebuildOld();
        // the pallet spots of loaded factories with someone near show their boxes
        for (Company c : companies.values()) {
            if (!standing(c) || building(c.owner)) {
                if (stacks.containsKey(c.owner)) dropStack(c.owner);
                continue;
            }
            List<org.bukkit.entity.Display> l = stacks.get(c.owner);
            boolean valid = l != null && l.stream().allMatch(Entity::isValid);
            int want = stackShown(c);
            if ((l == null ? 0 : l.size()) == want && (valid || want == 0)) continue;
            refreshStack(c);
        }
    }

    /** Is a batch in the 가공기 now: its owner at the lever, or the automatic line running with a batch to process? */
    boolean processing(Company c) {
        for (Gauging g : gauges.values()) if (g.company == c) return true;
        FactorySpec.Stage st = spec.stage(c.stage);
        return st.auto() && !c.paused && c.work.processRefusal(shelf(c)) == null && running(c, st);
    }

    /** Is a batch in this line's 가공기 now (line 1: processing(c); 2 and 3: run by the 직원 with a batch to do)? */
    boolean processing(Company c, int line) {
        if (line <= 1) return processing(c);
        FactoryWork w = c.line(line);
        return lineRuns(c, line) && w.busy() && w.processRefusal(shelf(c)) == null;
    }

    /**
     * Does line 2 (3단계 and up) or 3 (5단계) run now: the stage has it, 직원 on shift, the line running as the first does?
     * It makes the same order as the first line, from the same 입고장; its pallets go to the 적재 임시 보관.
     */
    boolean lineRuns(Company c, int line) {
        if (line <= 1) return true;
        FactorySpec.Stage st = spec.stage(c.stage);
        return line <= FactoryLayout.lines(c.stage) && st.awayHours() > 0 && !c.paused && standing(c) && onLine(c, line) && running(c, st);
    }

    /** Has the boss put anyone at this line? (a line nobody works stands still) */
    boolean onLine(Company c, int line) {
        for (FactoryStaff.Post p : staff.crew(c).keySet()) if (p.line() == line) return true;
        return false;
    }

    /** Line 2 (kept for callers): does it run now? */
    boolean line2Runs(Company c) {
        return lineRuns(c, 2);
    }

    /** One step of line 2 or 3: load the order from the stock, process a batch, pack, or put a full pallet in the 적재 임시 보관. */
    private void lineStep(Company c, FactorySpec.Stage st, int line) {
        FactoryWork w = c.line(line);
        java.util.concurrent.ThreadLocalRandom rnd = java.util.concurrent.ThreadLocalRandom.current();
        Location robots = stationLoc(c, FactoryLayout.Role.PROCESS, line);
        if (!w.busy()) {
            FactorySpec.Size order = c.work.order;
            if (order == null) return;
            long raw = spec.raw(c.job, order, base);
            Map<String, Integer> take = picks(c, raw);
            if (take == null) return;
            double save = equipLevel(c, "save") * equipCfg("save", 0.015);
            if (rnd.nextDouble() >= save) {
                for (Map.Entry<String, Integer> e : take.entrySet()) {
                    int left = c.work.stock.getOrDefault(e.getKey(), 0) - e.getValue();
                    if (left <= 0) c.work.stock.remove(e.getKey());
                    else c.work.stock.put(e.getKey(), left);
                }
            }
            w.load(order, Map.of(), raw, spec.work().batches(raw));
            changed(c);
            if (robots != null) robots.getWorld().playSound(robots, Sound.BLOCK_COMPOSTER_FILL_SUCCESS, 0.4f, 0.9f);
            return;
        }
        if (w.full()) {
            int q = quality(c, w.hits, w.batches, line);
            w.ship(FactorySpec.palletId(c.job, w.loaded, q));
            if (q == FactorySpec.LUXURY) luxury(c, w.loaded);
            w.rack.forEach((id, n) -> {
                c.hold.merge(id, n, Integer::sum);
                for (int i = 0; i < n; i++) haul.finished(c, line, id);
            });
            w.rack.clear();
            changed(c);
            Location at = stationLoc(c, FactoryLayout.Role.PALLET, line);
            if (at != null) at.getWorld().playSound(at, Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 1.4f);
            return;
        }
        if (w.shelf > 0 && (w.processed >= w.batches || w.shelf >= shelf(c))) {
            w.pack(spec.work().boxesPerBatch());
            changed(c);
            if (robots != null) robots.getWorld().playSound(robots, Sound.ITEM_BOOK_PAGE_TURN, 0.5f, 0.8f);
            staff.worked(c, "pack", line);
            return;
        }
        if (w.processRefusal(shelf(c)) != null) return;
        boolean hit = rnd.nextDouble() < autoHit(c, st, line);
        w.processed(hit);
        changed(c);
        staff.worked(c, "process", line);
        if (robots != null) robots.getWorld().playSound(robots, Sound.BLOCK_PISTON_EXTEND, 0.35f, hit ? 1.5f : 1.0f);
    }

    /** Is this company's automatic line running now: its owner on, or away within the stage's hours? */
    private boolean running(Company c, FactorySpec.Stage st) {
        if (Bukkit.getPlayer(c.boss) != null) return true;
        Long seen = lastSeen.get(c.boss);
        return st.awayHours() > 0 && staffed(c) && seen != null && now() - seen < st.awayHours() * 3_600_000L;
    }

    /** One automatic step: load the next order from the stock, or process one batch (it hits green at the stage's rate). */
    private void autoStep(Company c, FactorySpec.Stage st) {
        FactoryWork w = c.work;
        for (Gauging g : gauges.values()) if (g.company == c) return;   // the owner is at the lever
        if (!w.busy()) {
            if (w.order == null) return;
            long raw = spec.raw(c.job, w.order, base);
            Map<String, Integer> take = picks(c, raw);
            if (take == null) return;
            // 설비 절약: now and then the line uses nothing up
            double save = equipLevel(c, "save") * equipCfg("save", 0.015);
            if (java.util.concurrent.ThreadLocalRandom.current().nextDouble() < save) take = Map.of();
            w.load(w.order, take, raw, spec.work().batches(raw));
            changed(c);
            refreshStack(c);
            staff.worked(c, "input");
            Location at = stationLoc(c, FactoryLayout.Role.INPUT);
            if (at != null) at.getWorld().playSound(at, Sound.BLOCK_COMPOSTER_FILL_SUCCESS, 0.5f, 0.8f);
            return;
        }
        boolean staffed = staffed(c);
        if (staffed && w.full() && !lifting(c)) {
            // 3단계 직원: ④ 적재 too, into the 적재 임시 보관 (the forklift takes it on to the 출하장)
            int q = quality(c, w.hits, w.batches, 1);
            String id = FactorySpec.palletId(c.job, w.loaded, q);
            if (q == FactorySpec.LUXURY) luxury(c, w.loaded);
            w.ship(id);
            if (w.takeOut(id)) {
                c.hold.merge(id, 1, Integer::sum);
                haul.finished(c, 1, id);
            }
            changed(c);
            refreshStack(c);
            staffCheer(c);
            Location at = stationLoc(c, FactoryLayout.Role.HOLD);
            if (at != null) at.getWorld().playSound(at, Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 1.2f);
            return;
        }
        if (staffed && w.shelf > 0 && (w.processed >= w.batches || w.shelf >= shelf(c))) {
            // 3단계 직원: ③ 포장 as the shelf fills (or the last batch is done)
            w.pack(spec.work().boxesPerBatch());
            changed(c);
            refreshStack(c);
            staff.worked(c, "pack");
            Location at = stationLoc(c, FactoryLayout.Role.PACK);
            if (at != null) at.getWorld().playSound(at, Sound.ITEM_BOOK_PAGE_TURN, 0.6f, 0.7f);
            return;
        }
        if (w.processRefusal(shelf(c)) != null) return;
        boolean hit = java.util.concurrent.ThreadLocalRandom.current().nextDouble() < autoHit(c, st, 1);
        w.processed(hit);
        changed(c);
        staff.worked(c, "process");
        Location at = stationLoc(c, FactoryLayout.Role.PROCESS);
        if (at != null) at.getWorld().playSound(at, Sound.BLOCK_PISTON_EXTEND, 0.4f, hit ? 1.3f : 0.9f);
    }

    /** Is someone driving this company's forklift now? */
    boolean carriedNow(Company c) {
        return carried(c);
    }

    dev.stsv.core.vehicle.VehicleModule vehicles() {
        return core.vehicles() != null && core.content().item("economy:factory_forklift").isPresent() ? core.vehicles() : null;
    }

    boolean yardNear(Company c, World w) {
        return yard.near(c, w);
    }

    void yardRefresh(Company c) {
        yard.refresh(c);
    }

    /** Is this company's automatic work going on now (its owner on, or away within the stage's hours)? */
    boolean runningNow(Company c) {
        return running(c, spec.stage(c.stage));
    }

    /** Is this still the company the factory has (not moved or closed meanwhile)? */
    boolean companyLive(Company c) {
        return companies.get(c.owner) == c;
    }

    dev.stsv.economy.staff.Worker staffAt(Company c, int line, String role) {
        return staffed(c) ? staff.at(c, line, role) : null;
    }

    java.util.Collection<dev.stsv.economy.staff.Worker> staffCrew(Company c) {
        return staff.crew(c).values();
    }

    /** Is someone carrying this company's pallet on the forklift now? */
    private boolean carried(Company c) {
        for (Carry o : carries.values()) if (o.company == c) return true;
        return false;
    }

    /**
     * How often an automatic batch on this line hits green: the stage's rate, the 검수기, and from 3단계 the 꼼꼼함 of the
     * 직원 at that line's ② 가공 (× factory.yml staff.care, at most staff.max).
     */
    double autoHit(Company c, FactorySpec.Stage st, int line) {
        double hit = st.autoHit() + equipLevel(c, "check") * equipCfg("check", 0.03);
        if (staffed(c)) {
            var ss = eco.staff().spec();
            return Math.min(ss.max(), hit + staff.stats(c, line, "process")[1] * ss.care());
        }
        return Math.min(0.95, hit);
    }

    // ------------------------------------------------------------------------------------------ 회사 부품

    /**
     * /회사 부품: the parts (what each takes, who makes them). /회사 부품 &lt;이름&gt; [횟수]: the maker makes it out of its stock
     * (into the bag). /회사 부품 사기 &lt;이름&gt; [개수]: buys one sold at a 수출항 (near one: a sink).
     */
    void parts(Player p, Company c, String[] a) {
        if (a.length >= 3 && a[1].equals("사기")) {
            Parts.Part pt = parts.find(a[2]);
            if (pt == null || pt.portPrice() <= 0) {
                p.sendMessage(Lang.msg("factory.part-not-sold"));
                return;
            }
            if (!nearExportPort(p)) {
                p.sendMessage(Lang.msg("factory.import-not-here", "near", importNear));
                return;
            }
            int n = a.length > 3 ? parseCount(a[3]) : 1;
            if (n <= 0 || n > 64 * 9) {
                p.sendMessage(Lang.msg("factory.usage"));
                return;
            }
            var item = Items.create(pt.id(), 1);
            if (item.isEmpty()) return;
            long cost = pt.portPrice() * n;
            if (!core.economy().move(p.getUniqueId(), null, cost, EconomyStore.Kind.SINK, "company_part_buy", pt.name() + " ×" + n)) {
                p.sendMessage(Lang.msg("factory.not-enough", "price", EconomyModule.format(cost)));
                return;
            }
            give(p, item.get(), n, "company_part");
            p.sendMessage(Lang.msg("factory.part-bought", "part", pt.name(), "count", n, "cost", EconomyModule.format(cost)));
            return;
        }
        Parts.Part pt = a.length >= 2 ? parts.find(a[1]) : null;
        if (pt == null) {
            p.sendMessage(Lang.msg("factory.part-head"));
            for (Parts.Part x : parts.all().values()) {
                StringBuilder sb = new StringBuilder();
                for (Map.Entry<String, Integer> e : x.inputs().entrySet()) {
                    if (!sb.isEmpty()) sb.append(" · ");
                    sb.append(Items.mmName(e.getKey())).append(" ×").append(e.getValue());
                }
                FactorySpec.Kind k = spec.kinds().get(x.maker());
                p.sendMessage(Lang.mm("factory.part-line", "part", Items.mmName(x.id()), "maker", k == null ? x.maker() : k.name(), "stage", x.stage(),
                        "makes", x.makes(), "inputs", sb.toString(), "port", x.portPrice() > 0
                                ? Lang.raw("factory.part-port", "price", EconomyModule.format(x.portPrice())) : ""));
            }
            return;
        }
        if (!pt.maker().equals(c.job) || c.stage < pt.stage()) {
            FactorySpec.Kind k = spec.kinds().get(pt.maker());
            p.sendMessage(Lang.msg("factory.part-not-maker", "part", pt.name(), "maker", k == null ? pt.maker() : k.name(), "stage", pt.stage()));
            return;
        }
        int times = a.length > 2 ? parseCount(a[2]) : 1;
        if (times <= 0 || times > 1000) {
            p.sendMessage(Lang.msg("factory.usage"));
            return;
        }
        Map<String, Integer> need = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : pt.inputs().entrySet()) need.put(e.getKey(), e.getValue() * times);
        Map<String, Integer> missing = FactoryWork.missing(c.work.stock, need);
        if (!missing.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Integer> e : missing.entrySet()) {
                if (!sb.isEmpty()) sb.append(" · ");
                sb.append(Items.mmName(e.getKey())).append(" ×").append(e.getValue());
            }
            p.sendMessage(Lang.msg("factory.input-short-basic", "missing", sb.toString()));
            return;
        }
        var item = Items.create(pt.id(), 1);
        if (item.isEmpty()) return;
        for (Map.Entry<String, Integer> e : need.entrySet()) {
            int left = c.work.stock.getOrDefault(e.getKey(), 0) - e.getValue();
            if (left <= 0) c.work.stock.remove(e.getKey());
            else c.work.stock.put(e.getKey(), left);
        }
        changed(c);
        give(p, item.get(), pt.makes() * times, "company_part");
        p.sendMessage(Lang.msg("factory.part-made", "part", pt.name(), "count", pt.makes() * times));
        p.playSound(p.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 0.8f, 1f);
        eco.getLogger().info("[회사] " + c.name + " 부품 " + pt.name() + " ×" + pt.makes() * times);
    }

    private static int parseCount(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** n of this item into the bag (stacks as it may), the rest by mail. */
    private void give(Player p, ItemStack one, int n, String reason) {
        int max = Math.max(1, one.getMaxStackSize());
        while (n > 0) {
            ItemStack it = one.clone();
            it.setAmount(Math.min(max, n));
            n -= it.getAmount();
            for (ItemStack left : Items.give(p, it)) eco.mail().deliver(p.getUniqueId(), left, reason);
        }
    }

    public Parts partsSpec() {
        return parts;
    }

    // ------------------------------------------------------------------------------------------ 설비 강화

    static final List<String> EQUIPMENT = List.of("speed", "save", "check");

    int equipLevel(Company c, String kind) {
        try {
            return Math.clamp(Integer.parseInt(c.more.getOrDefault("eq-" + kind, "0")), 0, 10);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private double equipCfg(String key, double def) {
        var e = eco.data("factory.yml").getConfigurationSection("equipment");
        return e == null ? def : e.getDouble(key, def);
    }

    private List<Long> equipPrices() {
        var e = eco.data("factory.yml").getConfigurationSection("equipment");
        List<Long> out = new ArrayList<>();
        if (e != null) for (Object o : e.getList("prices", List.of())) if (o instanceof Number n) out.add(n.longValue());
        return out;
    }

    /**
     * Seconds before a line's next automatic step: the gauge's, less the 속도 설비, less the 속도 of the 직원 at the place
     * that does that step (at least 2).
     */
    int stepSeconds(Company c, int line, String role) {
        double fast = staffed(c) ? staff.stats(c, line, role)[0] * eco.staff().spec().speed() : 0;
        return Math.max(2, (int) Math.round(spec.work().gaugeSeconds() * (1 - equipLevel(c, "speed") * equipCfg("speed", 0.05)) * (1 - fast)));
    }

    /** What a line does next by itself: "input" (load the order), "load" (the pallet out), "pack" or "process". */
    String nextRole(Company c, int line) {
        FactoryWork w = c.line(line);
        if (!w.busy()) return "input";
        if (w.full()) return "load";
        if (w.shelf > 0 && (w.processed >= w.batches || w.shelf >= shelf(c))) return "pack";
        return "process";
    }

    /** What the 직원 at a place adds there, as fractions: {sooner, green added (② only), 명품 chance (④ only)}. */
    double[] postBonus(Company c, int line, String role) {
        if (!staffed(c)) return new double[3];
        double[] st = staff.stats(c, line, role);
        double[] fx = eco.staff().spec().effects(st);
        return new double[]{fx[0], role.equals("process") ? fx[1] : 0, role.equals("load") ? fx[2] : 0};
    }

    /** Who works at a place (null: nobody). */
    dev.stsv.economy.staff.Worker worker(Company c, int line, String role) {
        return staffed(c) ? staff.at(c, line, role) : null;
    }

    /** Does this company have staff at work (3단계 자동화 and someone the boss put at a place)? */
    boolean staffed(Company c) {
        return spec.stage(c.stage).awayHours() > 0 && eco.staff() != null && !staff.crew(c).isEmpty();
    }

    /**
     * A pallet's quality: the gauge's green hits (보통 · 좋음 · 최상), or now and then 명품 (factory.yml staff.luxury × the
     * 행운 of the 직원 at that line's ④ 적재; never without one).
     */
    int quality(Company c, int hits, int batches, int line) {
        int q = spec.work().quality(hits, batches);
        double chance = postBonus(c, line, "load")[2];
        return chance > 0 && java.util.concurrent.ThreadLocalRandom.current().nextDouble() < chance ? FactorySpec.LUXURY : q;
    }

    /** A 명품 pallet came out: the owner hears it (and the whole server: it is rare). */
    private void luxury(Company c, FactorySpec.Size size) {
        String product = spec.productName(c.job, size);
        eco.getLogger().info("[회사] " + c.name + ": 명품 " + product);
        Player p = Bukkit.getPlayer(c.boss);
        if (p != null) p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
        Bukkit.broadcast(Lang.msg("factory.luxury", "company", c.name, "color", c.color, "product", product));
    }

    /** /회사 설비 [속도|절약|검수기]: the three, their levels and the next price; with a word, buys its next level. */
    void equipment(Player p, Company c, String word) {
        if (!spec.stage(c.stage).auto()) {
            p.sendMessage(Lang.msg("factory.equip-locked"));
            return;
        }
        List<Long> prices = equipPrices();
        String kind = word == null ? null : switch (word) {
            case "속도", "speed" -> "speed";
            case "절약", "save" -> "save";
            case "검수기", "검수", "check" -> "check";
            default -> "";
        };
        if (kind == null || kind.isEmpty()) {
            p.sendMessage(Lang.msg("factory.equip-head"));
            for (String k : EQUIPMENT) {
                int lv = equipLevel(c, k);
                String next = lv >= Math.min(10, prices.size()) ? Lang.raw("factory.equip-max") : EconomyModule.format(prices.get(lv)) + " G";
                String name = Lang.raw(switch (k) {
                    case "speed" -> "factory.equip-speed";
                    case "save" -> "factory.equip-save";
                    default -> "factory.equip-check";
                });
                p.sendMessage(Lang.mm("factory.equip-line", "name", name, "level", lv, "next", next, "word", switch (k) {
                    case "speed" -> "속도";
                    case "save" -> "절약";
                    default -> "검수기";
                }));
            }
            return;
        }
        int lv = equipLevel(c, kind);
        if (lv >= Math.min(10, prices.size())) {
            p.sendMessage(Lang.msg("factory.equip-maxed"));
            return;
        }
        long price = prices.get(lv);
        if (!core.economy().move(p.getUniqueId(), null, price, EconomyStore.Kind.SINK, "company_equip", c.name + " " + kind + " " + (lv + 1))) {
            p.sendMessage(Lang.msg("factory.not-enough", "price", EconomyModule.format(price)));
            return;
        }
        c.more.put("eq-" + kind, String.valueOf(lv + 1));
        changed(c);
        p.sendMessage(Lang.msg("factory.equip-up", "word", word, "level", lv + 1));
        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.6f, 1.3f);
    }

    // ------------------------------------------------------------------------------------------ 정기 화물차 (4단계)

    private void freightToggle(Player p, Company c) {
        int from = eco.data("factory.yml").getInt("freight.stage", 4);
        if (c.stage < from) {
            p.sendMessage(Lang.msg("factory.freight-locked", "stage", from));
            return;
        }
        boolean off = !"1".equals(c.more.get("freight-off"));
        if (off) c.more.put("freight-off", "1");
        else c.more.remove("freight-off");
        changed(c);
        p.sendMessage(Lang.msg(off ? "factory.freight-off" : "factory.freight-on"));
    }

    /** Every minute: at each of freight.times (Korean time) the 정기 화물차 takes every pallet in the racks of 4단계 factories. */
    private void freightTick() {
        var cfg = eco.data("factory.yml").getConfigurationSection("freight");
        if (cfg == null) return;
        java.time.ZonedDateTime t = java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Seoul"));
        if (!cfg.getIntegerList("times").contains(t.getHour())) return;
        String slot = t.toLocalDate() + "-" + t.getHour();
        int from = cfg.getInt("stage", 4);
        double fee = Math.clamp(cfg.getDouble("fee", 0.08), 0, 1);
        for (Company c : companies.values()) {
            if (c.stage < from || c.site == null || "1".equals(c.more.get("freight-off")) || slot.equals(c.more.get("freight-slot"))) continue;
            c.more.put("freight-slot", slot);
            changed(c);
            if (c.work.rack.isEmpty() || buyer.busy(c)) continue;   // a buyer on the way: the 출하장 is theirs this time
            freight(c, fee);
        }
    }

    /** Sells this company's rack at the 수출항's own default price, less the fee (never paid out: gone). */
    void freight(Company c, double fee) {
        long paid = 0;
        int count = 0;
        for (Map.Entry<String, Integer> e : new java.util.TreeMap<>(c.work.rack).entrySet()) {
            double unit = spec.exportValue(e.getKey(), base) * spec.export().ratio();
            int n = e.getValue();
            if (unit <= 0 || n <= 0) continue;
            paid += Math.round(unit * n * (1 - fee));
            count += n;
        }
        if (count == 0) return;
        c.work.rack.clear();
        changed(c);
        refreshStack(c);
        if (paid > 0) core.economy().move(null, c.boss, paid, EconomyStore.Kind.FAUCET, "freight_export", c.name + ": " + count);
        if (eco.work() != null && paid > 0) eco.work().sale(c.boss, "freight_export", c.name + ": " + count, paid);
        Player p = Bukkit.getPlayer(c.boss);
        if (p != null) p.sendMessage(Lang.msg("factory.freight-done", "count", count, "paid", EconomyModule.format(paid), "fee", Math.round(fee * 100)));
        eco.getLogger().info("[회사] " + c.name + " 정기 화물차: 팔레트 " + count + "개 " + paid + " G");
    }

    // ------------------------------------------------------------------------------------------ 수입 원자재 (3단계)

    /**
     * /회사 수입 [개수]: at a 수출항 (within import.near blocks of it), buys 수입 원자재 상자 at import.price × its value (the money
     * goes: a sink), up to the stage's daily cap (import-cap, raw value). Without a count: what it costs and what is left today.
     */
    void buyImport(Player p, Company c, String countText) {
        FactorySpec.Stage st = spec.stage(c.stage);
        if (st.importCap() <= 0) {
            p.sendMessage(Lang.msg("factory.import-locked"));
            return;
        }
        long used = 0;
        try {
            used = Long.parseLong(c.more.getOrDefault("imported", "0"));
        } catch (NumberFormatException ignored) {
            // a broken count: nothing bought today
        }
        long leftValue = Math.max(0, st.importCap() - used);
        int canBuy = (int) (leftValue / importValue);
        long unit = Math.round(importValue * importPrice);
        if (countText == null) {
            p.sendMessage(Lang.msg("factory.import-info", "value", EconomyModule.format(importValue), "price", EconomyModule.format(unit),
                    "left", canBuy, "cap", EconomyModule.format(st.importCap())));
            return;
        }
        if (!nearExportPort(p)) {
            p.sendMessage(Lang.msg("factory.import-not-here", "near", importNear));
            return;
        }
        int n;
        try {
            n = countText.equals("전부") ? canBuy : Integer.parseInt(countText);
        } catch (NumberFormatException e) {
            n = -1;
        }
        if (n <= 0) {
            p.sendMessage(Lang.msg(canBuy <= 0 ? "factory.import-cap" : "factory.usage"));
            return;
        }
        if (n > canBuy) {
            p.sendMessage(Lang.msg("factory.import-cap-left", "left", canBuy));
            return;
        }
        var crate = Items.create(IMPORT, 1);
        if (crate.isEmpty()) {
            p.sendMessage(Lang.msg("factory.error", "error", IMPORT));
            return;
        }
        long cost = unit * n;
        if (!core.economy().move(p.getUniqueId(), null, cost, EconomyStore.Kind.SINK, "company_import", c.name + " ×" + n)) {
            p.sendMessage(Lang.msg("factory.not-enough", "price", EconomyModule.format(cost)));
            return;
        }
        c.more.put("imported", String.valueOf(used + (long) n * importValue));
        changed(c);
        for (int i = 0; i < n; i++) for (ItemStack left : Items.give(p, crate.get().clone())) eco.mail().deliver(p.getUniqueId(), left, "company_import");
        p.sendMessage(Lang.msg("factory.import-bought", "count", n, "cost", EconomyModule.format(cost), "left", canBuy - n));
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_CLOSE, 0.8f, 0.8f);
    }

    private boolean nearExportPort(Player p) {
        if (eco.docks() == null) return false;
        for (var d : eco.docks().docks()) {
            if (d.kind() != dev.stsv.economy.dock.DockLayout.Kind.EXPORT || !d.world().equals(p.getWorld().getName())) continue;
            double[] c = d.centre();
            double dx = c[0] - p.getLocation().getX(), dz = c[c.length - 1] - p.getLocation().getZ();
            if (dx * dx + dz * dz <= (double) importNear * importNear) return true;
        }
        return false;
    }

    /** May only a factory use this (its pallets, its 수입 원자재): not on the 거래소, 경매 or 직거래. */
    public static boolean isFactoryGoods(ItemStack it) {
        return isPallet(it) || (it != null && !it.isEmpty() && (IMPORT.equals(Items.key(it)) || OLD_IMPORT.equals(Items.key(it))));
    }

    /** What the next pallet of the order takes from the stock, or null when the stock is short. */
    /**
     * A 모듬 팔레트's goods from the stock: first leaving alone what this kind's 특산 팔레트 (기본 · 중급 · 고급) are made
     * of, and only if the rest is not enough, those too.
     */
    private FactoryWork.Pick mixedPick(Company c, Map<String, Integer> stock, long raw) {
        Set<String> all = mixable.getOrDefault(c.job, Set.of());
        FactorySpec.Kind k = spec.kinds().get(c.job);
        Set<String> free = new java.util.HashSet<>(all);
        if (k != null) for (FactorySpec.Basic b : new FactorySpec.Basic[]{k.basic(), k.mid(), k.high()}) if (b != null) free.removeAll(b.inputs().keySet());
        FactoryWork.Pick pick = free.size() < all.size() ? FactoryWork.pickMixed(stock, free, base, raw) : null;
        return pick != null ? pick : FactoryWork.pickMixed(stock, all, base, raw);
    }

    private Map<String, Integer> picks(Company c, long raw) {
        FactoryWork w = c.work;
        if (w.order == null) return null;
        if (w.order.mixed()) {
            // 3단계 수입 가공: 수입 원자재 fill up to import.share of it, the job's own goods the rest
            int crates = spec.stage(c.stage).importCap() <= 0 ? 0
                    : (int) Math.min(w.stock.getOrDefault(IMPORT, 0), Math.floor(raw * importShare / importValue + 1e-9));
            long rest = raw - (long) crates * importValue;
            Map<String, Integer> own = new java.util.TreeMap<>(w.stock);
            own.remove(IMPORT);
            FactoryWork.Pick pick = rest <= 0 ? new FactoryWork.Pick(Map.of(), 0)
                    : mixedPick(c, own, rest);
            if (pick == null) return null;
            Map<String, Integer> take = new LinkedHashMap<>(pick.take());
            if (crates > 0) take.put(IMPORT, crates);
            return take;
        }
        FactorySpec.Kind k = spec.kinds().get(c.job);
        FactorySpec.Basic b = k == null ? null : k.product(w.order);
        if (b == null || !FactoryWork.missing(w.stock, b.inputs()).isEmpty()) return null;
        return b.inputs();
    }

    // ------------------------------------------------------------------------------------------ 자동 입고 (2단계)

    /** /회사 자동입고: 거래소 구매 주문으로 산 물건 (우편함) 중 공장이 쓰는 것을 입고장으로 바로 (2단계부터). */
    private void autoIn(Player p, Company c) {
        if (!spec.stage(c.stage).auto()) {
            p.sendMessage(Lang.msg("factory.autoin-locked"));
            return;
        }
        boolean on = !"1".equals(c.more.get("autoin"));
        if (on) c.more.put("autoin", "1");
        else c.more.remove("autoin");
        changed(c);
        p.sendMessage(Lang.msg(on ? "factory.autoin-on" : "factory.autoin-off"));
        if (on) autoIn(c);
    }

    private void autoInTick() {
        for (Company c : companies.values()) {
            if (!"1".equals(c.more.get("autoin")) || !spec.stage(c.stage).auto() || c.site == null) continue;
            if (!running(c, spec.stage(c.stage))) continue;
            autoIn(c);
        }
    }

    /** Moves the company's goods that came by 구매 주문 (the owner's mailbox) into its stock. */
    private void autoIn(Company c) {
        var mail = eco.mail();
        if (mail == null) return;
        mail.store().list(c.boss).thenAccept(list -> sync(() -> {
            for (var m : list) {
                if (!dev.stsv.economy.market.BuyOrderStore.MAIL.equals(m.reason())) continue;
                ItemStack it;
                try {
                    it = Items.fromBytes(m.item());
                } catch (RuntimeException e) {
                    continue;
                }
                if (it == null || !takes(c, it)) continue;
                String id = Items.key(it);
                int n = it.getAmount();
                mail.store().take(m.id(), c.boss).thenAccept(ok -> sync(() -> {
                    if (!Boolean.TRUE.equals(ok) || companies.get(c.owner) != c) {
                        if (Boolean.TRUE.equals(ok)) mail.deliver(c.boss, it, dev.stsv.economy.market.BuyOrderStore.MAIL);
                        return;
                    }
                    c.work.stockIn(id, n);
                    changed(c);
                    Player p = Bukkit.getPlayer(c.boss);
                    if (p != null) p.sendMessage(Lang.msg("factory.autoin-moved", "item", Items.mmName(id), "count", n));
                }));
            }
        }));
    }

    // ------------------------------------------------------------------------------------------ 증축

    /** /회사 증축: what the next stage costs and brings (a button to go), then (확인) it is paid and built. */
    /** 대형 카고 트럭 at the office: factory.yml truck.cost (gone from the game: a sink); the truck itself, into the bag or the mail. */
    void truck(Player p, Company c, boolean go) {
        if (go) {
            truck(p, c, CARGO_TRUCK, true);
            return;
        }
        // the five looks: the same truck, pick one
        p.sendMessage(Lang.msg("factory.truck-head"));
        p.sendMessage(Lang.msg("factory.truck-pick"));
        for (Map.Entry<String, String> e : TRUCKS.entrySet()) {
            String key = e.getKey();
            p.sendMessage(Lang.mm("factory.btn-truck-style", "name", Items.mmName(key), "look", Lang.raw(e.getValue()))
                    .clickEvent(ClickEvent.callback(a -> {
                        if (a instanceof Player q) truck(q, c, key, false);
                    }, o -> o.uses(1).lifetime(java.time.Duration.ofMinutes(5)))));
        }
    }

    /** One look of the 대형 카고 트럭: its price (go = false, a [사기] button), or bought (go = true). */
    void truck(Player p, Company c, String key, boolean go) {
        long cost = Math.max(0, eco.data("factory.yml").getLong("truck.cost", 15_000_000));
        String id = isCargoTruck(key) ? key : CARGO_TRUCK;
        var item = Items.create(id, 1);
        if (item.isEmpty()) {
            p.sendMessage(Lang.msg("factory.error", "error", id));
            return;
        }
        String partId = eco.data("factory.yml").getString("truck.part", "economy:vehicle_parts");
        int partCount = Math.max(0, eco.data("factory.yml").getInt("truck.parts", 2));
        if (!go) {
            p.sendMessage(Lang.mm("factory.truck-chosen", "name", Items.mmName(id), "look", Lang.raw(TRUCKS.get(id))));
            p.sendMessage(Lang.mm("factory.truck-cost", "cost", EconomyModule.format(cost), "part", Items.mmName(partId), "count", partCount));
            p.sendMessage(button("factory.btn-truck-go", q -> truck(q, c, id, true)));
            return;
        }
        if (partCount > 0 && Items.count(p.getInventory(), x -> Items.plain(x, partId)) < partCount) {
            p.sendMessage(Lang.msg("factory.no-materials", "item", Items.mmName(partId), "count", partCount));
            return;
        }
        if (cost > 0 && !core.economy().move(p.getUniqueId(), null, cost, EconomyStore.Kind.SINK, "company_truck", c.name)) {
            p.sendMessage(Lang.msg("factory.not-enough", "price", EconomyModule.format(cost)));
            return;
        }
        if (partCount > 0) Items.remove(p.getInventory(), x -> Items.plain(x, partId), partCount);
        for (ItemStack left : p.getInventory().addItem(item.get()).values()) eco.mail().deliver(p.getUniqueId(), left, "company_truck");
        p.sendMessage(Lang.msg("factory.truck-bought", "name", Items.mmName(id)));
        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 0.8f);
        eco.getLogger().info("[회사] " + p.getName() + " (" + c.name + ") " + id + " 구매 " + cost + " G");
    }

    void upgrade(Player p, Company c, boolean go) {
        if (c.stage >= spec.maxStage()) {
            p.sendMessage(Lang.msg("factory.upgrade-max"));
            return;
        }
        if (c.site == null) {
            p.sendMessage(Lang.msg("factory.upgrade-moving"));
            return;
        }
        int next = c.stage + 1;
        FactorySpec.Stage st = spec.stage(next);
        String material = eco.jobs().gateItem(c.job);
        if (!go) {
            p.sendMessage(Lang.msg("factory.upgrade-head", "stage", next, "name", st.name()));
            p.sendMessage(Lang.mm("factory.upgrade-cost", "cost", EconomyModule.format(st.cost()), "item",
                    material == null ? "-" : Items.mmName(material), "count", st.materials(), "upkeep", EconomyModule.format(st.upkeep())));
            p.sendMessage(Lang.mm(switch (next) {
                case 2 -> "factory.upgrade-what-2";
                case 3 -> "factory.upgrade-what-3";
                case 4 -> "factory.upgrade-what-4";
                default -> "factory.upgrade-what-5";
            }));
            if (!big(c)) {
                p.sendMessage(Lang.msg("factory.grow-first"));
                return;
            }
            p.sendMessage(button("factory.btn-upgrade-go", q -> upgrade(q, c, true)));
            return;
        }
        if (!big(c)) {
            p.sendMessage(Lang.msg("factory.grow-first"));
            return;
        }
        if (job != null && job.running()) {
            p.sendMessage(Lang.msg("factory.builder-busy"));
            return;
        }
        for (Carry o : carries.values()) {
            if (o.company == c) {
                p.sendMessage(Lang.msg("factory.upgrade-carrying"));
                return;
            }
        }
        if (material != null && st.materials() > 0 && Items.count(p.getInventory(), x -> Items.plain(x, material)) < st.materials()) {
            p.sendMessage(Lang.msg("factory.no-materials", "item", Items.mmName(material), "count", st.materials()));
            return;
        }
        if (st.cost() > 0 && !core.economy().move(p.getUniqueId(), null, st.cost(), EconomyStore.Kind.SINK, "company_upgrade", c.name + " " + next)) {
            p.sendMessage(Lang.msg("factory.not-enough", "price", EconomyModule.format(st.cost())));
            return;
        }
        if (material != null && st.materials() > 0) Items.remove(p.getInventory(), x -> Items.plain(x, material), st.materials());
        dropStack(c.owner);
        try {
            belt.reset(c.owner);
            yard.reset(c.owner);
            job = FactoryBuilder.grow(eco, c.owner, c.site, FactoryLayout.of(next, c.name, c.color), null, undoFile(c.owner),
                    HallBuilder.Settings.of(eco.getConfig()), pct -> progress(p, pct), done -> {
                        c.stage = next;
                        c.more.put("decor", FactoryLayout.DECOR);
                        changed(c);
                        reindex();
                        String title = eco.data("factory.yml").getString("chairman-title");
                        if (next >= spec.maxStage() && title != null && core.profiles() != null) core.profiles().grantTitle(c.boss, title);
                        for (ItemStack r : done.returned()) eco.mail().deliver(c.boss, r, "factory_cleared");
                        refreshStack(c);
                        Player q = Bukkit.getPlayer(c.boss);
                        if (q != null) q.sendMessage(Lang.msg("factory.upgraded", "name", c.name, "stage", next, "what", st.name()));
                        Bukkit.broadcast(Lang.msg("factory.announce-upgrade", "player", p.getName(), "name", c.name, "stage", next, "what", st.name()));
                        eco.getLogger().info("[회사] " + c.name + " " + next + "단계 증축");
                    });
            p.sendMessage(Lang.msg("factory.upgrading", "stage", next));
        } catch (IOException | IllegalArgumentException e) {
            p.sendMessage(Lang.msg("factory.error", "error", String.valueOf(e.getMessage())));
        }
    }

    /** The grown lot's new chunks (those the first lot does not hold), in order. */
    private List<long[]> newChunks(Company c) {
        List<long[]> old = FactoryBuilder.chunks(c.site, false), out = new ArrayList<>();
        for (long[] ch : FactoryBuilder.chunks(c.site, true)) {
            boolean had = false;
            for (long[] o : old) had |= o[0] == ch[0] && o[1] == ch[1];
            if (!had) out.add(ch);
        }
        return out;
    }

    /** What is wrong with the grown lot's new chunks for this player: chunk x, z and the reason's message key. */
    List<String[]> growProblems(Player p, Company c) {
        List<String[]> out = new ArrayList<>();
        if (c.site == null) return out;
        Lot here = new Lot(c.site.world(), 0, 0, 0, c.site.y());
        for (long[] ch : newChunks(c)) {
            String why = chunkProblem(p, here, ch);
            if (why != null) out.add(new String[]{String.valueOf(ch[0]), String.valueOf(ch[1]), why});
        }
        return out;
    }

    /** Tells the player about the land the lot grows onto: all theirs (true), or which chunks are not (false). */
    private boolean landReport(Player p, Company c) {
        List<long[]> more = newChunks(c);
        List<String[]> bad = growProblems(p, c);
        if (bad.isEmpty()) {
            p.sendMessage(Lang.msg("factory.grow-land-ok", "count", more.size()));
            return true;
        }
        p.sendMessage(Lang.msg("factory.grow-land-bad", "count", more.size(), "bad", bad.size()));
        for (String[] b : bad) {
            int x = Integer.parseInt(b[0]) * 16 + 8, z = Integer.parseInt(b[1]) * 16 + 8;
            p.sendMessage(Lang.msg("factory.grow-land-line", "x", x, "z", z, "why", Lang.raw(b[2])));
        }
        return false;
    }

    /**
     * /회사 부지: a factory already at 4단계 or more (built before the lot grew, or moved) grows onto its 4 x 3 chunks
     * (the 물류 창고, the truck yard), free: the land is the price.
     */
    void grow(Player p, Company c, boolean go) {
        if (c.site == null) {
            p.sendMessage(Lang.msg("factory.upgrade-moving"));
            return;
        }
        if (big(c)) {
            p.sendMessage(Lang.msg("factory.grow-done-already"));
            return;
        }
        if (!go) {
            p.sendMessage(Lang.msg("factory.grow-head"));
            if (landReport(p, c)) p.sendMessage(button("factory.btn-grow-go", q -> grow(q, c, true)));
            return;
        }
        if (job != null && job.running()) {
            p.sendMessage(Lang.msg("factory.builder-busy"));
            return;
        }
        for (Carry o : carries.values()) {
            if (o.company == c) {
                p.sendMessage(Lang.msg("factory.upgrade-carrying"));
                return;
            }
        }
        if (!growProblems(p, c).isEmpty()) {
            landReport(p, c);
            return;
        }
        dropStack(c.owner);
        try {
            belt.reset(c.owner);
            yard.reset(c.owner);
            job = FactoryBuilder.grow(eco, c.owner, c.site, FactoryLayout.of(c.stage, c.name, c.color), FactoryLayout.OLD_BOUNDS,
                    undoFile(c.owner), HallBuilder.Settings.of(eco.getConfig()), pct -> progress(p, pct), done -> {
                        c.more.put(LOT, GROWN);
                        c.more.put("decor", FactoryLayout.DECOR);
                        changed(c);
                        reindex();
                        for (ItemStack r : done.returned()) eco.mail().deliver(c.boss, r, "factory_cleared");
                        refreshStack(c);
                        Player q = Bukkit.getPlayer(c.boss);
                        if (q != null) q.sendMessage(Lang.msg("factory.grown", "name", c.name, "returned", done.returned().size()));
                        eco.getLogger().info("[회사] " + c.name + " 부지를 4 x 3 청크로 넓혀 새로 지음");
                    });
            p.sendMessage(Lang.msg("factory.growing"));
        } catch (IOException | IllegalArgumentException e) {
            p.sendMessage(Lang.msg("factory.error", "error", String.valueOf(e.getMessage())));
        }
    }

    // ==========================================================================================
    // /관리자 회사
    // ==========================================================================================

    public static final String ADMIN_USAGE = "목록 | 정보 <플레이어> | 설계도 <직업> <이름> | 철거 <플레이어> | 날짜넘기기";

    public void admin(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "목록" : a[0];
        switch (sub) {
            case "목록" -> {
                if (companies.isEmpty()) s.sendMessage(Lang.msg("factory.admin-none"));
                for (Company c : companies.values()) {
                    s.sendMessage(Lang.mm("factory.admin-line", "name", c.name, "owner", dev.stsv.economy.util.Players.accountName(c.boss),
                            "factory", spec.kinds().containsKey(c.job) ? spec.kinds().get(c.job).name() : c.job, "stage", c.stage,
                            "site", c.site == null ? "-" : c.site.world() + " " + c.site.x() + " " + c.site.y() + " " + c.site.z(),
                            "vault", EconomyModule.format(c.vault), "paused", c.paused ? " ⏸" : ""));
                }
            }
            case "정보" -> {
                Company c = a.length > 1 ? byName(a[1]) : null;
                if (c == null) s.sendMessage(Lang.msg("factory.admin-no-company"));
                else if (s instanceof Player p) office(p, c);
                else s.sendMessage(Lang.mm("factory.admin-line-raw", "work", c.work.encode()));
            }
            case "설계도" -> {
                if (!(s instanceof Player p)) return;
                String job = a.length > 1 ? jobOf(a[1]) : null;
                String name = a.length > 2 ? a[2] : "테스트공장";
                if (job == null || !Company.validName(name)) {
                    s.sendMessage(Lang.msg("factory.admin-usage", "usage", ADMIN_USAGE));
                    return;
                }
                giveBlueprint(p, job, name, spec.colors().values().stream().findFirst().orElse("#3d7be0"), null, true);
                s.sendMessage(Lang.msg("factory.admin-blueprint"));
            }
            case "철거" -> {
                Company c = a.length > 1 ? byName(a[1]) : null;
                if (c == null) {
                    s.sendMessage(Lang.msg("factory.admin-no-company"));
                    return;
                }
                adminRemove(s, c);
            }
            case "날짜넘기기" -> {
                newDay(0, now());
                s.sendMessage(Lang.msg("factory.admin-day"));
            }
            default -> s.sendMessage(Lang.msg("factory.admin-usage", "usage", ADMIN_USAGE));
        }
    }

    public List<String> adminComplete(String[] a) {
        if (a.length == 1) return List.of("목록", "정보", "설계도", "철거", "날짜넘기기");
        if (a.length == 2 && a[0].equals("설계도")) return jobWords();
        if (a.length == 2) return companies.values().stream().map(c -> dev.stsv.economy.util.Players.accountName(c.boss)).toList();
        return List.of();
    }

    private Company byName(String who) {
        for (Company c : companies.values()) {
            if (c.name.equalsIgnoreCase(who) || who.equalsIgnoreCase(dev.stsv.economy.util.Players.accountName(c.boss))) return c;
        }
        return null;
    }

    /** Takes a company away: its factory (the ground back), its 금고 back to the owner, its rack's pallets by mail. */
    private void adminRemove(CommandSender s, Company c) {
        if (job != null && job.running()) {
            s.sendMessage(Lang.msg("factory.builder-busy"));
            return;
        }
        endCarry(c.owner, null);
        dropStack(c.owner);
        Runnable gone = () -> {
            companies.remove(c.owner);
            if (c.vault > 0) core.economy().move(null, c.boss, c.vault, EconomyStore.Kind.ESCROW, "company_vault", c.name + " 철거");
            for (Map.Entry<String, Integer> e : c.work.rack.entrySet()) {
                for (int i = 0; i < e.getValue(); i++) eco.mail().deliver(c.boss, pallet(c, e.getKey()), "factory_removed");
            }
            store.delete(c.owner);
            dirty.remove(c.owner);
            reindex();
            s.sendMessage(Lang.msg("factory.admin-removed", "name", c.name));
        };
        if (c.site == null) {
            gone.run();
            return;
        }
        try {
            job = FactoryBuilder.remove(eco, c.owner, c.site, big(c), undoFile(c.owner), HallBuilder.Settings.of(eco.getConfig()), null, n -> gone.run());
            s.sendMessage(Lang.msg("factory.taking-down"));
        } catch (IOException e) {
            s.sendMessage(Lang.msg("factory.error", "error", e.getMessage()));
        }
    }
}
