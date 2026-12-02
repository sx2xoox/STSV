package dev.stsv.economy.dock;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.economy.EconomyStore;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.core.vehicle.Hauled;
import dev.stsv.core.vehicle.JigeModule;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.road.ChunkQueue;
import dev.stsv.economy.road.LoadGate;
import dev.stsv.economy.road.RoadModule;
import dev.stsv.economy.road.RoadOrigin;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.ShulkerBox;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 하역장 (cargo docks) and 적재 무게 (README "하역장", "적재 무게").
 *
 * <ul>
 *   <li><b>Weights</b>: weights.yml ({@link WeightTable}) gives the core a weight for every stack (shulker boxes and bundles
 *       with what is in them): vehicles and the 지게 take no more than their payload. Finished goods ({@link DockGoods})
 *       weigh what one fetches at the default dock price / finished-value-per-weight (500 G per weight unit, whichever
 *       dock), everything else raw (a stack of 64 = 1): slots limit raw hauls, weight the dock trade.</li>
 *   <li><b>Docks</b>: built by command ({@link DockLayout}, {@link DockBuilder}), kept in the database ({@link DockStore}),
 *       their ground claimed as the server's land. At a dock, sneak + right-click on a vehicle's bed whose vehicle (any unit
 *       of a train, a boat at the pier) stands in the unloading zone, or on the 하역 창구, or sneak + right-click with an empty
 *       hand wearing a 지게 in the zone, opens the 하역장 판매 menu.</li>
 *   <li><b>Selling</b>: only finished goods ({@link DockGoods}) in the vehicle's bed, inspected and sealed for this dock at a
 *       departure terminal ({@link CargoTrip}), at the value sealed then: base price x the dock's ratio at seal time (its
 *       own, /관리자 하역장 가격, else docks.price-ratio). The money goes to the vehicle's owner; who may sell = who may open
 *       the bed. Every sale is logged.</li>
 * </ul>
 */
public final class DockModule extends EcoModule {

    /**
     * docks.* in config.yml
     *
     * @param buildBlocks blocks a tick when building ({@link DockBuilder})
     * @param gate        when building and the scout pause or slow down, chunk loads at once (nobody / players online)
     */
    record Rules(double minDistance, double ratio, int buildBlocks, int scoutStep, LoadGate.Settings gate) {}

    private DockStore store;
    private Rules rules;
    private WeightTable weights = WeightTable.NONE;
    private DockGoods goods;
    private final Map<String, Dock> docks = new LinkedHashMap<>();
    private final Map<String, Double> unitWeight = new HashMap<>();
    private DockBuilder building;
    private Scout scout;
    /** 출발 터미널 (by name, lower case) and the sealed trips (by load id) */
    private final Map<String, Dock> terminals = new LinkedHashMap<>();
    /** 튜닝샵 건물 (by name, lower case): the core's tuning shop works inside them (dev.stsv.core.vehicle.TuningShops) */
    private final Map<String, Dock> tuningShops = new LinkedHashMap<>();
    private TripStore trips;
    private FishAuction auction;
    /** the 터미널 직원 · 하역장 직원 at the counters */
    private DockClerks clerks;
    /** 위탁 운송 · 서버 화물: what else a sealed trip carries (ConsignModule); 계약 (ContractModule); both together */
    private TripHook hook = TripHook.NONE, consignHook = TripHook.NONE, contractHook = TripHook.NONE;
    /** 5세대 대형 트럭: the 정비 칸 (an empty semi truck of theirs in a terminal's bay: TruckModule), or null */
    private java.util.function.BiPredicate<Player, Hauled> service;
    private final Map<Long, CargoTrip> sealed = new HashMap<>();
    /**
     * Loads being sealed now (their trip on its way into the database): locked as if sealed already (their bed does not
     * open, they are not sealed again) until it is stored.
     */
    private final Map<Long, Sealing> sealing = new HashMap<>();

    /** A seal on its way into the database: its trip, and whether the load's trip was broken off meanwhile. */
    private static final class Sealing {
        final CargoTrip draft;
        boolean broken;

        Sealing(CargoTrip draft) {
            this.draft = draft;
        }
    }

    public DockModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "eco-docks";
    }

    @Override
    protected void start() {
        store = new DockStore(core.db());
        store.init();
        for (Dock d : store.all()) docks.put(key(d.name()), d);
        for (Dock t : store.terminals()) terminals.put(key(t.name()), t);
        for (Dock t : store.tuningShops()) tuningShops.put(key(t.name()), t);
        trips = new TripStore(core.db());
        trips.init();
        for (CargoTrip t : trips.sealed()) sealed.put(t.vehicle(), t);
        load();
        counters = counterTypes();
        auction = new FishAuction(eco, this);   // 위판: a boat's crates of catch, at a harbour
        Bukkit.getPluginManager().registerEvents(auction, eco);
        clerks = new DockClerks(eco, this);
        Bukkit.getPluginManager().registerEvents(clerks, eco);
        every(20L, () -> clerks.tick(terminals.values(), docks.values()));
        if (core.vehicles() != null) {
            core.vehicles().cargoWeight(this::weigh);
            core.vehicles().cargoClick(this::bedClicked);
            core.vehicles().cargoSeal(this::seal);
            core.vehicles().tripBroken(this::broken);
            core.vehicles().tuningShops(new TuningShopBuilder());
        }
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "출발지", "설치 <이름> | 목록 | 제거 <이름> | 다시꾸미기 <이름>",
                "출발 터미널: 지금 자리에 짓기(보는 방향, 앞이 출구) — 화물 검사소·검사대·주차장, 국도 기준점이 그 출구로 / 목록 / 기록 지우기 / 장식만 다시",
                this::terminalCommand,
                (s, a) -> a.length == 1 ? List.of("설치", "목록", "제거", "다시꾸미기")
                        : a.length == 2 && (a[0].equals("제거") || a[0].equals("다시꾸미기")) ? terminals.values().stream().map(Dock::name).toList()
                        : List.of());
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "하역장",
                "설치 <이름> [육지|항구] | 목록 | 가격 <이름> <퍼센트|기본> | 제거 <이름> | 다시꾸미기 <이름> | 후보 <거리> | 기록 [이름]",
                "하역장: 지금 자리에 짓기(보는 방향) / 목록(매입가·거리) / 그 하역장 매입가(기준가의 1~300%, 기본 = docks.price-ratio) / 기록 지우기 / "
                        + "땅은 그대로 장식(컨테이너·모델·블록)만 다시 / 국도 기준점(없으면 건축월드 스폰)에서 8방향으로 후보지 살피기 / 판매 기록",
                this::command,
                (s, a) -> a.length == 1 ? List.of("설치", "목록", "가격", "제거", "다시꾸미기", "후보", "기록")
                        : a.length == 2 && (a[0].equals("제거") || a[0].equals("기록") || a[0].equals("다시꾸미기") || a[0].equals("가격")) ? new ArrayList<>(names())
                        : a.length == 2 && a[0].equals("후보") ? List.of("7000", "5000")
                        : a.length == 3 && a[0].equals("가격") ? List.of(Dock.DEFAULT_WORD, "95", "100", "110")
                        : a.length == 3 && a[0].equals("설치") ? List.of("육지", "항구") : List.of());
        every(1L, () -> {
            if (scout != null) scout.tick();
        });
        // 품귀 · 시장 폭락 · 고가 매입상 (README "사건"): the dock and the category, picked from what was sold lately
        eco.events().onPrepare(this::prepareEvent);
        refreshSold();
        every(12_000L, this::refreshSold);
    }

    // ------------------------------------------------------------------------------------------
    // Events at the docks (README "사건")
    // ------------------------------------------------------------------------------------------

    /** What the docks bought lately (dock -> category -> base gold), read every 10 minutes off the main thread. */
    private volatile Map<String, Map<String, Double>> soldLately = Map.of();

    private void refreshSold() {
        long since = now() - (long) (eco.events().recentDays() * 86_400_000L);
        store.salesSince(since).thenAccept(sales -> {
            Map<String, Map<String, Double>> m = DockBoost.sold(sales, goods);
            soldLately = m;
        });
    }

    /**
     * An event with a dock-factor (events.yml) starting: picks its dock and category unless given (dock-pick least: of what was
     * sold least lately, most: most, any: a dock at random; category all = every good), names the job behind the category
     * (the stock market moves that industry) and writes what it means for people.
     */
    private void prepareEvent(dev.stsv.economy.event.ActiveEvent e) {
        Map<String, String> p = e.params();
        if (p.get("dock-factor") == null) return;
        java.util.Random r = java.util.concurrent.ThreadLocalRandom.current();
        List<String> names = new ArrayList<>();
        for (Dock d : docks.values()) names.add(d.name());
        boolean all = DockBoost.ALL.equals(p.get("category"));
        List<String> cats = new ArrayList<>();
        for (String c : eco.events().categories().keySet()) if (goods.finished().stream().anyMatch(id -> c.equals(goods.category(id)))) cats.add(c);
        if (p.get("dock") == null) {
            String how = p.getOrDefault("dock-pick", "any");
            String[] pick = names.isEmpty() ? null
                    : how.equals("any") || all ? new String[]{names.get(r.nextInt(names.size())), all ? DockBoost.ALL : cats.isEmpty() ? DockBoost.ALL : cats.get(r.nextInt(cats.size()))}
                    : DockBoost.pick(soldLately, names, cats, how.equals("least"), eco.events().pickFrom(), r);
            if (pick == null) {
                p.put("detail", Lang.raw("event.dock-none"));
                return;
            }
            p.put("dock", pick[0]);
            if (!all) p.put("category", pick[1]);
        }
        String cat = p.getOrDefault("category", DockBoost.ALL);
        if (!cat.equals(DockBoost.ALL) && p.get("jobs") == null) {
            var m = eco.machines().specs().get(cat);
            if (m != null && m.job() != null) p.put("jobs", m.job());
        }
        double f = e.number("dock-factor", 1);
        String pct = new DockBoost.Hit(f, List.of(e.type())).pct();
        String catName = eco.events().categoryName(cat);
        p.put("detail", Lang.raw("event.dock-detail", "dock", p.get("dock"), "category", catName, "pct", pct));
        p.put("hint", Lang.raw(f >= 1 ? "event.dock-hint-up" : "event.dock-hint-down", "dock", p.get("dock"), "category", catName, "pct", pct));
    }

    /** The running events' effects at the docks. */
    List<DockBoost> boosts() {
        return DockBoost.of(eco.events().active(), now());
    }

    /** The events on each good at this dock now. */
    java.util.function.Function<String, DockBoost.Hit> boostAt(Dock d) {
        List<DockBoost> b = boosts();
        return id -> DockBoost.at(b, d.name(), goods.category(id));
    }

    /** The bands of the events running at this dock ("품귀: 서해 하역장 요리 +12%"), for its screens. */
    List<Component> bands(Dock d) {
        List<Component> out = new ArrayList<>();
        for (dev.stsv.economy.event.ActiveEvent e : eco.events().active()) {
            DockBoost b = DockBoost.of(e);
            if (b == null || (b.dock() != null && !b.dock().equalsIgnoreCase(d.name()))) continue;
            out.add(Lang.item("dock.event-band", "event", eco.events().name(e.type()), "detail", e.params().getOrDefault("detail", ""),
                    "left", dev.stsv.economy.event.EventModule.hoursText(e.ends() - now())));
        }
        return out;
    }

    /** A sale line's lore: count x unit = total, and the events on it (품귀!). */
    private List<Component> lineLore(DockGoods.Line l) {
        List<Component> lore = new ArrayList<>();
        lore.add(Lang.item("dock.line", "count", l.count(), "unit", String.format(Locale.ROOT, "%.1f", l.unit()),
                "total", EconomyModule.format((long) Math.floor(l.total()))));
        if (!l.hit().none()) {
            List<String> names = l.hit().types().stream().map(t -> eco.events().name(t)).toList();
            lore.add(Lang.item(l.hit().factor() > 1 ? "dock.line-event-up" : "dock.line-event-down", "event", String.join(" · ", names),
                    "pct", l.hit().pct()));
        }
        return lore;
    }

    @Override
    public void reload() {
        load();
    }

    @Override
    protected void stop() {
        if (core.vehicles() != null) {
            core.vehicles().cargoWeight(null);
            core.vehicles().cargoClick(null);
            core.vehicles().cargoSeal(null);
            core.vehicles().tripBroken(null);
            core.vehicles().tuningShops(null);
        }
        if (auction != null) org.bukkit.event.HandlerList.unregisterAll(auction);
        if (clerks != null) {
            org.bukkit.event.HandlerList.unregisterAll(clerks);
            clerks.clear();
        }
        if (building != null) building.cancel();
        if (scout != null) scout.queue.stop();
    }

    private void load() {
        rules = new Rules(eco.getConfig().getDouble("docks.min-distance"), eco.getConfig().getDouble("docks.price-ratio"),
                Math.clamp(eco.getConfig().getInt("docks.build-blocks-per-tick"), 100, 50000), Math.max(16, eco.getConfig().getInt("docks.scout-step")),
                new LoadGate.Settings(eco.getConfig().getDouble("docks.max-mspt"), Math.clamp(eco.getConfig().getInt("docks.scout-concurrent"), 1, 16),
                        Math.clamp(eco.getConfig().getInt("docks.scout-concurrent-online"), 1, 16)));
        goods = DockGoods.of(eco.machines().specs(), eco.shop().catalog(), rules.ratio());
        List<String> problems = new ArrayList<>();
        // only what the dock buys has a real weight, by its price at the default ratio (never a dock's own): what one fetches
        // / finished-value-per-weight; everything else weighs weights.yml raw (README "적재 무게")
        weights = WeightTable.parse(eco.data("weights.yml"), problems).withGoods(goods);
        problems.forEach(p -> eco.getLogger().warning("[weights.yml] " + p));
        unitWeight.clear();
        if (core.vehicles() != null) core.vehicles().weightsChanged();   // the beds' weights are worked out again
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    public java.util.Collection<String> names() {
        return docks.values().stream().map(Dock::name).toList();
    }

    public Dock dock(String name) {
        return docks.get(key(name));
    }

    /** the chunks docks and terminals stand in, by world; null: worked out again on the next look (a dock or terminal came or went) */
    private Map<String, java.util.Set<Long>> cover;

    /**
     * Whether a dock or a departure terminal stands in this chunk (no snow settles there: RoadModule, on every snow event:
     * a lookup, the chunks worked out only after a dock or terminal comes or goes).
     */
    /** The chunks of a world that docks, terminals and tuning shops stand in ({chunk x, chunk z} each). */
    public List<int[]> coveredChunks(String world) {
        covers(world, 0, 0);          // the cover is laid out
        Map<String, java.util.Set<Long>> c = cover;
        java.util.Set<Long> in = c == null ? null : c.get(world);
        List<int[]> out = new ArrayList<>();
        if (in != null) for (long k : in) out.add(new int[]{(int) (k >> 32), (int) k});
        return out;
    }

    public boolean covers(String world, int cx, int cz) {
        Map<String, java.util.Set<Long>> c = cover;
        if (c == null) {
            c = new java.util.HashMap<>();
            for (Dock d : docks.values()) for (long[] ch : d.chunksTouched()) c.computeIfAbsent(d.world(), w -> new java.util.HashSet<>()).add(ch[0] << 32 ^ (ch[1] & 0xffffffffL));
            for (Dock d : terminals.values()) for (long[] ch : d.chunksTouched()) c.computeIfAbsent(d.world(), w -> new java.util.HashSet<>()).add(ch[0] << 32 ^ (ch[1] & 0xffffffffL));
            for (Dock d : tuningShops.values()) for (long[] ch : d.chunksTouched()) c.computeIfAbsent(d.world(), w -> new java.util.HashSet<>()).add(ch[0] << 32 ^ (ch[1] & 0xffffffffL));
            cover = c;
        }
        java.util.Set<Long> in = c.get(world);
        return in != null && in.contains((long) cx << 32 ^ (cz & 0xffffffffL));
    }

    /** The departure terminals (출발 터미널): a 국도 sign for the way back names the one its road started from. */
    public java.util.Collection<Dock> terminals() {
        return terminals.values();
    }

    public java.util.Collection<Dock> docks() {
        return docks.values();
    }

    public DockGoods goods() {
        return goods;
    }

    // ------------------------------------------------------------------------------------------
    // 적재 무게
    // ------------------------------------------------------------------------------------------

    /**
     * What a stack weighs: its count x one item's weight, plus what a shulker box or bundle holds. Asked for many slots on
     * every click in a big bed: its id is read without copying the item's meta ({@link #idOf}), and only a shulker box or
     * a bundle has its meta (what it holds) read.
     */
    double weigh(ItemStack it) {
        if (it == null || it.isEmpty()) return 0;
        String id = idOf(it);
        // a crate of catch (fish.yml net: the boats' nets) weighs what its sea says: a hold fills in about a trip
        dev.stsv.economy.fishing.NetSpec.Zone crate = eco.fishing() == null ? null : eco.fishing().net().ofItem(id);
        double freight = eco.consign() == null ? -1 : eco.consign().crateWeight(id);   // 서버 화물's 화물 상자
        double unit = crate != null ? crate.weight() : freight >= 0 ? freight : unitWeight.computeIfAbsent(id, weights::weight);
        double inner = 0;
        Material type = it.getType();
        if ((Tag.SHULKER_BOXES.isTagged(type) || Tag.ITEMS_BUNDLES.isTagged(type)) && it.hasItemMeta()) {
            var meta = it.getItemMeta();
            if (meta instanceof BlockStateMeta b && b.hasBlockState() && b.getBlockState() instanceof ShulkerBox box)
                for (ItemStack in : box.getInventory().getContents()) inner += weigh(in);
            if (meta instanceof BundleMeta b) for (ItemStack in : b.getItems()) inner += weigh(in);
        }
        return unit * it.getAmount() + inner;
    }

    /** {@link Items#key}, read through the stack's data view (no copy of its meta): a known custom item's id, else the material's. */
    private static String idOf(ItemStack it) {
        if (it.hasItemMeta()) {
            String id = it.getPersistentDataContainer().get(dev.stsv.core.content.CustomItem.idKey(), PersistentDataType.STRING);
            org.bukkit.NamespacedKey k = id == null ? null : org.bukkit.NamespacedKey.fromString(id);
            if (k != null) {
                var c = STSVPlugin.get().content().item(k);
                if (c.isPresent()) return c.get().key().asString();
            }
        }
        return it.getType().getKey().asString();
    }

    // ------------------------------------------------------------------------------------------
    // Where a load is: in a dock's zone?
    // ------------------------------------------------------------------------------------------

    /** May this player sell this load ({@link FishAuction})? */
    boolean mayUseLoad(Player p, Hauled h) {
        return mayUse(p, h);
    }

    /** One more line in the dock's sales ({@link FishAuction}). */
    void logSale(DockStore.Sale sale) {
        store.log(sale);
    }

    /** The dock whose zone holds any unit of this load, or null. */
    Dock dockOf(Hauled h) {
        for (Dock d : docks.values()) if (d.anyInZone(h.world().getName(), h.points())) return d;
        return null;
    }

    /** A sneak + right-click on a bed (or a 지게 opened) inside a dock's zone: the sale menu instead. */
    private boolean bedClicked(Player p, Hauled h) {
        Dock d = dockOf(h);
        if (d != null && d.kind() == DockLayout.Kind.PORT && FishAuction.boat(h) && auction.has(h)) {
            auction.open(p, d, h);   // a boat with crates of catch left in its hold, moored in a harbour: the fish auction (위판)
            return true;
        }
        if (d != null) {
            open(p, d, h);
            return true;
        }
        CargoTrip t = sealed.get(h.id());
        if (t != null) {   // sealed on the way: what it is, and the owner may call it off
            sealedMenu(p, h, t);
            return true;
        }
        Dock term = terminalOf(h);
        if (term != null) {   // in a terminal's bay: the inspection
            inspect(p, term, h);
            return true;
        }
        return false;
    }

    /** What the counters are made of (a dock's 하역 창구, a terminal's): a right-click on anything else is never one. */
    private java.util.Set<Material> counters = java.util.Set.of();

    private static java.util.Set<Material> counterTypes() {
        java.util.Set<Material> out = java.util.EnumSet.noneOf(Material.class);
        for (DockLayout.Kind k : DockLayout.Kind.values()) {
            String data = DockLayout.of(k, "_").counter().data();
            int cut = data.indexOf('[');
            Material m = Material.matchMaterial(cut < 0 ? data : data.substring(0, cut));
            if (m != null) out.add(m);
        }
        return out;
    }

    /** On every block right-click by anyone: only a counter's material in a dock's or terminal's chunks is looked at further. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onCounter(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null || e.getHand() != EquipmentSlot.HAND) return;
        Block b = e.getClickedBlock();
        if (!counters.contains(b.getType())) return;
        String w = b.getWorld().getName();
        if (!covers(w, b.getX() >> 4, b.getZ() >> 4)) return;
        for (Dock t : tuningShops.values()) {
            if (!t.isCounter(w, b.getX(), b.getY(), b.getZ())) continue;
            e.setCancelled(true);       // the smith's table does not open: it is the shop's counter
            if (core.vehicles() != null) core.vehicles().tune(e.getPlayer(), new String[0]);
            return;
        }
        for (Dock t : terminals.values()) {
            if (!t.isCounter(w, b.getX(), b.getY(), b.getZ())) continue;
            e.setCancelled(true);
            inspectAt(e.getPlayer(), t);
            return;
        }
        for (Dock d : docks.values()) {
            if (!d.isCounter(w, b.getX(), b.getY(), b.getZ())) continue;
            e.setCancelled(true);
            counter(e.getPlayer(), d);
            return;
        }
    }

    /** A word with a clerk ({@link DockClerks}): what the counter block does. */
    void clerk(Player p, boolean terminal, String name) {
        Dock d = (terminal ? terminals : docks).get(key(name));
        if (d == null) return;
        if (terminal) inspectAt(p, d);
        else counter(p, d);
    }

    /** The 하역 창구: the player's 지게 if they stand in the zone with one, else the nearest vehicle in the zone they may use. */
    private void counter(Player p, Dock d) {
        Hauled jige = jige(p);
        if (jige != null && dockOf(jige) == d && !empty(jige)) {
            open(p, d, jige);
            return;
        }
        Hauled best = null;
        double bestD = Double.MAX_VALUE;
        double[] c = d.centre();
        if (core.vehicles() != null) {
            for (Hauled h : core.vehicles().hauledNear(new Location(p.getWorld(), c[0], c[1], c[2]), 64)) {
                if (dockOf(h) != d || empty(h) || !core.vehicles().mayUse(p, h.id())) continue;
                double dd = p.getLocation().distanceSquared(new Location(p.getWorld(), h.centre()[0], h.centre()[1], h.centre()[2]));
                if (dd < bestD) {
                    bestD = dd;
                    best = h;
                }
            }
        }
        if (best == null) {
            HudModule.flash(p, Lang.mm("dock.counter-nothing"));
            return;
        }
        open(p, d, best);
    }

    private static boolean empty(Hauled h) {
        for (ItemStack it : h.contents()) if (it != null && !it.isEmpty()) return false;
        return true;
    }

    private JigeModule jigeModule() {
        return core.modules().get("jige", JigeModule.class).orElse(null);
    }

    private Hauled jige(Player p) {
        JigeModule j = jigeModule();
        return j == null ? null : j.hauled(p);
    }

    /** The load again as it is now (a vehicle by id, a 지게 on this player's back). */
    private Hauled again(Player p, long id) {
        if (id < 0) {
            Hauled h = jige(p);
            return h != null && h.id() == id ? h : null;
        }
        return core.vehicles() == null ? null : core.vehicles().hauled(id);
    }

    private boolean mayUse(Player p, Hauled h) {
        return h.id() < 0 ? h.owner().equals(p.getUniqueId()) : core.vehicles().mayUse(p, h.id());
    }

    // ------------------------------------------------------------------------------------------
    // 하역장 판매 (the menu)
    // ------------------------------------------------------------------------------------------

    /**
     * Why a load may not be sold here (a message key), or null: it must be an inspected trip (출발 터미널) for this dock, its
     * load as it was sealed, driven at least {@link CargoTrip#MIN_DRIVEN} of the straight way since.
     */
    String refusal(Dock d, Hauled h) {
        if (h.moving()) return "dock.why-moving";
        CargoTrip t = sealed.get(h.id());
        if (t == null) return "dock.why-no-trip";
        return switch (t.check(d.name(), h.trip().changed(), CargoTrip.manifest(plan(h).lines()), h.trip().odometer())) {
            case OTHER_DOCK -> "dock.why-other-dock";
            case MISMATCH -> "dock.why-mismatch";
            case SHORT -> "dock.why-short";
            case OK -> null;
        };
    }

    /** A trip whose load is not what was sealed: void (unsealed, never paid). */
    private void voidTrip(CargoTrip t, Player tell) {
        voidTrip(t, tell, "terminal.voided", "짐이 검사 때와 다름");
    }

    private void voidTrip(CargoTrip t, Player tell, String key, String why) {
        CargoTrip v = t.end(CargoTrip.Status.VOID, now());
        sealed.remove(t.vehicle());
        trips.end(v);
        eco.getLogger().info("[출발 터미널] 운송 #" + t.id() + " 무효 (" + why + "): " + t);
        ended(v, CargoTrip.Status.VOID);
        if (tell != null) tell.sendMessage(Lang.msg(key, "dock", t.dock(), "terminal", t.terminal()));
        Player o = Bukkit.getPlayer(t.owner());
        if (o != null && o != tell) o.sendMessage(Lang.msg(key, "dock", t.dock(), "terminal", t.terminal()));
    }

    /** A load's trip was broken off (its 지게's wearer teleported: the core says so at once): its seal is void now. */
    private void broken(long id) {
        Sealing on = sealing.get(id);
        if (on != null) on.broken = true;   // void once it is stored
        CargoTrip t = sealed.get(id);
        if (t != null) voidTrip(t, null, "terminal.voided-teleport", "순간이동");
    }

    /** The bed as the dock trade sees it. */
    static List<DockGoods.Slot> bed(Hauled h) {
        return bed(h.contents());
    }

    /** A bed's contents (by slot, empty slots null) as the dock trade sees them. */
    static List<DockGoods.Slot> bed(ItemStack[] c) {
        List<DockGoods.Slot> bed = new ArrayList<>();
        for (int i = 0; i < c.length; i++) {
            if (c[i] == null || c[i].isEmpty()) continue;
            String id = Items.key(c[i]);
            bed.add(new DockGoods.Slot(i, id, c[i].getAmount(), Items.plain(c[i], id)));
        }
        return bed;
    }

    /** What a load would sell (its manifest and slots: the same at every dock), priced at the global ratio. */
    DockGoods.Plan plan(Hauled h) {
        return goods.plan(bed(h));
    }

    /** What a dock pays as a share of the base now: its own price, else docks.price-ratio. */
    double ratio(Dock d) {
        return d.ratio(rules.ratio());
    }

    /** A dock's price for people: "110%", or "90% (기본)" on the global ratio. */
    String priceWords(Dock d) {
        String pct = Dock.percent(ratio(d));
        return d.ownPrice() ? Lang.raw("dock.price-own", "pct", pct) : Lang.raw("dock.price-default", "pct", pct);
    }

    /** The menu: what goes and for how much, the trip, a confirm button (or why not), the bed. */
    final class Sale implements InventoryHolder {
        final Dock dock;
        final long vehicle, version;
        final DockGoods.Plan plan;
        final boolean ok;
        Inventory inventory;

        Sale(Dock dock, Hauled h, DockGoods.Plan plan, boolean ok) {
            this.dock = dock;
            this.vehicle = h.id();
            this.version = h.version();
            this.plan = plan;
            this.ok = ok;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    static final int LIST = 36, INFO = 45, CANCEL = 47, BED = 49, CONTRACT = 51, CONFIRM = 53;

    void open(Player p, Dock d, Hauled h) {
        if (!mayUse(p, h)) {
            HudModule.flash(p, Lang.mm("dock.not-yours", "owner", h.ownerName()));
            return;
        }
        String why = refusal(d, h);
        if ("dock.why-mismatch".equals(why)) voidTrip(sealed.get(h.id()), p);
        CargoTrip trip = sealed.get(h.id());
        // the lines at the ratio this load was sealed with for this dock (its promised value), else at the dock's ratio now
        boolean promised = trip != null && trip.ratio() > 0 && trip.dock().equalsIgnoreCase(d.name());
        // the events: the ones on it when it was sealed (its promised value), else the ones at this dock now
        Map<String, DockBoost.Hit> sealedHits = promised ? trip.hits() : Map.of();
        DockGoods.Plan plan = promised ? goods.plan(bed(h), trip.ratio(), id -> sealedHits.getOrDefault(id, DockBoost.Hit.NONE))
                : goods.plan(bed(h), ratio(d), boostAt(d));
        boolean ok = why == null && (!plan.empty() || trip != null && hook.attached(trip));
        Sale s = new Sale(d, h, plan, ok);
        Inventory inv = Bukkit.createInventory(s, 54, Lang.mm("dock.title"));
        s.inventory = inv;
        int slot = 0;
        for (DockGoods.Line l : plan.lines()) {
            if (slot >= LIST) break;
            ItemStack icon = Items.create(l.id(), 1).orElse(new ItemStack(Material.PAPER));
            icon.setAmount(Math.clamp(l.count(), 1, icon.getMaxStackSize()));
            List<Component> lore = lineLore(l);
            icon.editMeta(m -> m.lore(lore));
            if (!l.hit().none()) icon.editMeta(m -> m.setEnchantmentGlintOverride(true));
            inv.setItem(slot++, icon);
        }
        for (int i = LIST; i < 54; i++) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
        ItemStack info = pane(Material.MAP, Lang.raw("dock.info-title", "vehicle", h.name(), "owner", h.ownerName()));
        List<Component> infoLore = new ArrayList<>(List.of(
                trip == null ? Lang.item("dock.info-no-trip") : Lang.item("dock.info-trip", "terminal", trip.terminal(), "dock", trip.dock()),
                trip == null ? Lang.item("dock.info-no-trip-how") : Lang.item("dock.info-driven", "driven", Math.round(trip.driven(h.trip().odometer())),
                        "needed", Math.round(trip.needed())),
                Lang.item("dock.info-weight", "weight", dev.stsv.core.vehicle.CargoWeights.format(h.weight()),
                        "payload", dev.stsv.core.vehicle.CargoWeights.format(h.payload())),
                // (서버 화물's crates are not kept: they are handed over on delivery)
                Lang.item("dock.info-kept", "kept", Math.max(0, plan.kept() - (trip == null ? 0 : hook.crates(trip)))),
                Lang.item("dock.info-price", "price", priceWords(d))));
        if (trip != null) infoLore.add(Lang.item("dock.info-promised", "total", EconomyModule.format(trip.total())));
        if (trip != null) infoLore.addAll(hook.saleLore(trip));
        List<Component> bands = bands(d);
        if (!bands.isEmpty()) {
            infoLore.addAll(bands);
            infoLore.add(Lang.item("dock.event-sealed-only"));
        }
        info.editMeta(m -> m.lore(infoLore));
        inv.setItem(INFO, info);
        inv.setItem(CANCEL, pane(Material.BARRIER, Lang.raw("dock.cancel")));
        inv.setItem(BED, pane(Material.CHEST, Lang.raw("dock.open-bed")));
        // 계약: a card of its own (the dock's sale and the contract's extra never in one sum)
        ItemStack contract = trip == null ? null : hook.card(trip);
        if (contract != null) inv.setItem(CONTRACT, contract);
        if (ok) {
            // what it pays: the value sealed at inspection (the dock's ratio then), whatever its price is now
            // (with the road's and the seller's 장신구 extra on top: the same sum confirm() pays)
            Payday pd = payday(p.getUniqueId(), h.id(), d.name(), trip.total());
            long fare = hook.fare(trip);
            // (only 서버 화물 aboard: nothing is sold, the crates are handed over for their fare)
            ItemStack confirm = plan.empty() ? pane(Material.EMERALD_BLOCK, Lang.raw("dock.confirm-freight", "fare", EconomyModule.format(fare)))
                    : pane(Material.EMERALD_BLOCK, Lang.raw("dock.confirm", "total", EconomyModule.format(pd.total())));
            List<Component> lore = new ArrayList<>();
            if (!plan.empty() && fare > 0) lore.add(Lang.item("dock.confirm-fare", "fare", EconomyModule.format(fare)));
            if (pd.extra()) lore.add(dev.stsv.core.util.Text.item(Lang.raw("dock.confirm-parts", "parts", breakdown(pd, haggled(p.getUniqueId(), h.id())))));
            if (!plan.empty() && hook.attached(trip)) lore.add(Lang.item("dock.confirm-mixed"));
            lore.add(Lang.item("dock.confirm-to", "owner", h.ownerName()));
            confirm.editMeta(m -> m.lore(lore));
            inv.setItem(CONFIRM, confirm);
        } else {
            String reason = why != null ? why : "dock.why-nothing";
            ItemStack no = pane(Material.GRAY_DYE, Lang.raw("dock.cannot"));
            no.editMeta(m -> m.lore(List.of(Lang.item(reason, "dock", trip == null ? "" : trip.dock(),
                    "needed", trip == null ? 0 : Math.round(trip.needed())))));
            inv.setItem(CONFIRM, no);
        }
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.6f, 0.8f);
    }

    private static ItemStack pane(Material m, String name) {
        ItemStack s = new ItemStack(m);
        s.editMeta(meta -> {
            meta.itemName(dev.stsv.core.util.Text.item(name));
            meta.setMaxStackSize(1);
        });
        return s;
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Sale s)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        switch (e.getSlot()) {
            case CANCEL -> p.closeInventory();
            case BED -> {
                p.closeInventory();
                Bukkit.getScheduler().runTask(eco, () -> {
                    if (s.vehicle < 0) {
                        JigeModule j = jigeModule();
                        if (j != null) j.openFor(p);
                    } else if (core.vehicles() != null) core.vehicles().openBed(p, s.vehicle);
                });
            }
            case CONFIRM -> {
                if (!s.ok) return;
                p.closeInventory();
                Bukkit.getScheduler().runTask(eco, () -> confirm(p, s));
            }
            default -> { }
        }
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Sale) e.setCancelled(true);
    }

    /** Over its payload (loaded before the weights changed, or while they were off): neither sealed nor sold, told why. */
    private boolean overloaded(Player p, Hauled h) {
        if (h.payload() <= 0 || h.weight() <= h.payload() + 1e-6) return false;
        p.sendMessage(Lang.msg("dock.overloaded", "weight", dev.stsv.core.vehicle.CargoWeights.format(h.weight()),
                "payload", dev.stsv.core.vehicle.CargoWeights.format(h.payload())));
        return true;
    }

    /** The sale, checked again against the load as it is now: same bed, still in the zone, still far-hauled. */
    private void confirm(Player p, Sale s) {
        Hauled h = again(p, s.vehicle);
        if (h == null || h.version() != s.version) {
            p.sendMessage(Lang.msg("dock.changed"));
            return;
        }
        Dock here = dockOf(h);   // by name: its price may have been set since the menu opened (a new record)
        if (!mayUse(p, h) || here == null || !here.name().equals(s.dock.name()) || refusal(here, h) != null) {
            p.sendMessage(Lang.msg("dock.changed"));
            return;
        }
        if (overloaded(p, h)) return;
        DockGoods.Plan plan = plan(h);
        CargoTrip trip = sealed.get(h.id());
        if (trip == null || (plan.empty() && !hook.attached(trip)) || !CargoTrip.manifest(plan.lines()).equals(trip.manifest())) {
            p.sendMessage(Lang.msg("dock.changed"));
            return;
        }
        double straight = trip.straight(), odometer = trip.driven(h.trip().odometer());
        List<ItemStack> taken = h.id() < 0 ? jigeModule().unload(p, h.version(), plan.slots()::contains)
                : core.vehicles().unload(h.id(), h.version(), plan.slots()::contains);
        if (taken != null && h.id() > 0) core.vehicles().openWings(h.id(), 160);   // a wing body opens its sides while it unloads
        if (taken == null) {
            p.sendMessage(Lang.msg("dock.changed"));
            return;
        }
        // what was taken is what was sealed (the version matched): pay the owner what it was worth at inspection
        UUID owner = h.owner();
        Payday pd = payday(p.getUniqueId(), h.id(), s.dock.name(), trip.total());
        boolean haggled = haggled(p.getUniqueId(), h.id());
        long paid = pd.total();
        if (eco.accessories() != null) eco.accessories().activity(p.getUniqueId(), "dock", paid);
        CargoTrip done = trip.end(CargoTrip.Status.DONE, now());
        sealed.remove(h.id());
        trips.end(done);
        StringBuilder items = new StringBuilder();
        for (DockGoods.Line l : plan.lines()) {
            if (!items.isEmpty()) items.append(", ");
            items.append(l.id()).append(" x").append(l.count());
        }
        long fare = hook.fare(done);   // (before the hook pays it: the jobs are closed then)
        // 위탁 운송 · 서버 화물: the consigned part goes to its owner (and the fee to the hauler) by the hook, the freight's fare too
        long others = hook == TripHook.NONE ? 0 : Math.clamp(hook.sold(done, paid, Payday.of(trip.total(), roadOf(s.dock.name()), 0).total(),
                x -> x, p.getName()), 0, paid);
        long own = paid - others;
        if (own > 0) core.economy().move(null, owner, own, EconomyStore.Kind.FAUCET, "dock_sell", s.dock.name() + ": " + items);
        if (paid > 0) core.profiles().add(p.getUniqueId(), "dock_sales", 1);   // missions: a sale at a dock (README "미션")
        store.log(new DockStore.Sale(now(), s.dock.name(), h.id(), owner, p.getUniqueId(), items.toString(), paid, straight, odometer));
        eco.getLogger().info("[하역장] " + s.dock.name() + ": " + p.getName() + " 님이 " + h.name() + " #" + Math.abs(h.id()) + " (주인 "
                + h.ownerName() + ") 의 짐을 " + paid + " G 에 팜 (거리 " + Math.round(straight) + ", 주행 " + Math.round(odometer) + "): " + items);
        // (what is said is what the owner got: a consigned part, a failed contract's cut are not theirs)
        // (only 서버 화물 aboard: no sale to tell of; its fare is told by the hook)
        if (!plan.lines().isEmpty()) p.sendMessage(Lang.msg("dock.sold", "kinds", plan.lines().size(), "amount", EconomyModule.format(own), "owner", h.ownerName()));
        if (pd.extra()) p.sendMessage(Lang.mm("dock.sold-breakdown", "parts", breakdown(pd, haggled)));
        if (others > 0) p.sendMessage(Lang.msg("dock.sold-others", "paid", EconomyModule.format(paid), "others", EconomyModule.format(others)));
        // 조수석: the driver beside the seller (the owner) gets its share of a run's 경력 for this trip
        if (eco.drivers() != null && h.id() > 0 && p.getUniqueId().equals(owner)) eco.drivers().coSold(h.id(), p.getUniqueId(), straight);
        if (plan.lines().isEmpty()) payday(p, Lang.mm("dock.payday-sub-freight", "dock", s.dock.name()), fare);
        else payday(p, s.dock.name(), plan.lines().size(), own);
        Player o = Bukkit.getPlayer(owner);
        if (o != null && !o.equals(p) && !plan.lines().isEmpty()) o.sendMessage(Lang.msg("dock.sold-owner", "player", p.getName(), "dock", s.dock.name(),
                "amount", EconomyModule.format(own)));
    }

    /**
     * What a sale pays: the promise (the value sealed), × the dock's road (README "국도", 성격 · "하역장":
     * roads.characters.&lt;id&gt;.dock-pay, default 1), then × the seller's 장신구 하역 웃돈 (usually the owner, who drove it here).
     */
    private Payday payday(UUID seller, long vehicle, String dock, long promised) {
        double road = eco.roads() != null ? dev.stsv.economy.road.RoadRewards.dock(eco.roads().characterOf(dock)) : 1;
        // the seller's 장신구 하역 웃돈, or 흥정꾼 in the 조수석 of their own vehicle: the same effect, the larger one only
        return Payday.of(promised, road, dev.stsv.economy.driver.DriverRide.larger(accessoryBonus(seller), haggle(seller, vehicle)));
    }

    private double accessoryBonus(UUID seller) {
        return eco.accessories() != null ? eco.accessories().value(seller, "dock_bonus") : 0;
    }

    /** 흥정꾼 beside the seller in their own vehicle (or just got out of it to sell), 0 = none. */
    private double haggle(UUID seller, long vehicle) {
        return eco.drivers() != null && vehicle > 0 ? eco.drivers().coPay(vehicle, seller) : 0;
    }

    /** Whether the bonus on this sale is 흥정꾼's (larger than the 장신구's), for the breakdown's word. */
    private boolean haggled(UUID seller, long vehicle) {
        double h = haggle(seller, vehicle);
        return h > 0 && h > accessoryBonus(seller);
    }

    // ------------------------------------------------------------------------------------------
    // A sale without anyone at the dock (기사: a driver sells the load of a vehicle away on a job)
    // ------------------------------------------------------------------------------------------

    /**
     * How a sale without a seller at the dock went: SOLD (paid), or why nothing was sold: the trip is no longer sealed (or
     * another), its dock is gone, the vehicle is not away, the load is not what was sealed.
     */
    public enum Settle { SOLD, NO_TRIP, NO_DOCK, NOT_AWAY, CHANGED }

    /**
     * What it paid: what driving it there yourself would have paid (the promise x the dock's road, no 장신구: those work
     * only for whoever drives), the owner's share of it, the goods sold ("id xN, ...") and how many kinds.
     */
    public record Settled(Settle outcome, long dockPay, long paid, String items, int kinds, String dock) {
        static Settled no(Settle why, String dock) {
            return new Settled(why, 0, 0, "", 0, dock);
        }
    }

    /**
     * Sells the sealed load of a vehicle that is away (VehicleModule#sendAway) at its trip's dock, with nobody there: the
     * sealed goods come out of its bed (the rest stays), the trip is done, the owner is paid share(dock pay) with this
     * ledger reason (FAUCET) and the note, the sale is logged with the owner as seller and `who` before the goods. Only
     * the trip with this id, still sealed, its dock still there, the load as sealed.
     */
    public Settled settleAway(long vehicle, long tripId, java.util.function.LongUnaryOperator share, String reason, String who) {
        CargoTrip t = sealed.get(vehicle);
        if (t == null || t.id() != tripId) return Settled.no(Settle.NO_TRIP, t == null ? "" : t.dock());
        Dock d = dock(t.dock());
        if (d == null) return Settled.no(Settle.NO_DOCK, t.dock());
        if (core.vehicles() == null) return Settled.no(Settle.NOT_AWAY, t.dock());
        ItemStack[] contents = core.vehicles().awayContents(vehicle);
        if (contents == null) return Settled.no(Settle.NOT_AWAY, t.dock());
        DockGoods.Plan plan = goods.plan(bed(contents));
        if ((plan.empty() && !hook.attached(t)) || !CargoTrip.manifest(plan.lines()).equals(t.manifest())) return Settled.no(Settle.CHANGED, t.dock());
        List<ItemStack> taken = core.vehicles().unloadAway(vehicle, plan.slots()::contains);
        if (taken == null) return Settled.no(Settle.NOT_AWAY, t.dock());
        double road = eco.roads() != null ? dev.stsv.economy.road.RoadRewards.dock(eco.roads().characterOf(d.name())) : 1;
        long dockPay = Payday.of(t.total(), road, 0).total();
        long all = Math.max(0, share.applyAsLong(dockPay));
        CargoTrip done = t.end(CargoTrip.Status.DONE, now());
        sealed.remove(vehicle);
        trips.end(done);
        String items = CargoTrip.words(t.manifest());
        String note = d.name() + " (" + who + "): " + items;
        // 위탁 운송 · 서버 화물: the consigned part (x the driver's share) to its owner and the fee, the fare, by the hook
        long others = hook == TripHook.NONE ? 0 : Math.clamp(hook.sold(done, all, dockPay, share, who), 0, all);
        long paid = all - others;
        if (paid > 0) core.economy().move(null, t.owner(), paid, EconomyStore.Kind.FAUCET, reason, note);
        store.log(new DockStore.Sale(now(), d.name(), vehicle, t.owner(), t.owner(), "[" + who + "] " + items, paid, t.straight(), t.straight()));
        eco.getLogger().info("[하역장] " + d.name() + ": " + who + " 가 #" + vehicle + " (주인 " + dev.stsv.economy.util.Players.accountName(t.owner())
                + ") 의 짐을 " + paid + " G 에 팜 (직접 몰면 " + dockPay + " G): " + items);
        return new Settled(Settle.SOLD, dockPay, paid, items, plan.lines().size(), d.name());
    }

    // ------------------------------------------------------------------------------------------
    // 위탁 운송 · 서버 화물 (ConsignModule)
    // ------------------------------------------------------------------------------------------

    /** What else sealed trips carry (null: nothing). */
    public void hook(TripHook h) {
        consignHook = h == null ? TripHook.NONE : h;
        hook = TripHook.both(consignHook, contractHook);
    }

    /** 계약: what a contract does with a sealed trip (null: nothing). */
    public void contractHook(TripHook h) {
        contractHook = h == null ? TripHook.NONE : h;
        hook = TripHook.both(consignHook, contractHook);
    }

    /** 5세대 대형 트럭: the terminal counter's 정비 칸 for an empty semi truck in the bay (true: it opened). null: none. */
    public void service(java.util.function.BiPredicate<Player, Hauled> s) {
        service = s;
    }

    /** What the hook says about a sealed trip (the 계약 board's and /직원's lines). */
    public List<Component> tripLore(CargoTrip t) {
        return t == null ? List.of() : hook.lore(t);
    }

    /** The sealed trip of a load now, or null. */
    public CargoTrip sealedTrip(long vehicle) {
        return sealed.get(vehicle);
    }

    private void sealedHook(CargoTrip old, CargoTrip t) {
        try {
            hook.sealed(old, t);
        } catch (RuntimeException ex) {
            eco.getLogger().log(java.util.logging.Level.WARNING, "[출발 터미널] 운송 #" + t.id() + " 봉인 알림 실패", ex);
        }
    }

    private void ended(CargoTrip t, CargoTrip.Status how) {
        try {
            hook.ended(t, how);
        } catch (RuntimeException ex) {
            eco.getLogger().log(java.util.logging.Level.WARNING, "[출발 터미널] 운송 #" + t.id() + " 정리 실패", ex);
        }
    }

    /** docks.min-distance: the nearest a dock may be to its terminal for a trip. */
    public double minDistance() {
        return rules.minDistance();
    }

    /** What a dock pays as a share of the base now (its own price, else the global one). */
    public double priceRatio(Dock d) {
        return ratio(d);
    }

    /** The dock's road multiplier (README "국도" 성격: dock-pay; 1 without roads). */
    public double roadOf(String dock) {
        return eco.roads() != null ? dev.stsv.economy.road.RoadRewards.dock(eco.roads().characterOf(dock)) : 1;
    }

    /**
     * The dock a trip from this terminal goes to when the goods may go anywhere: the best paying in its world at least
     * docks.min-distance away (the nearer of two that pay the same), or null.
     */
    public Dock bestDock(Dock terminal) {
        Dock best = null;
        double bestR = -1, bestFar = 0;
        for (Dock d : docks.values()) {
            double far = straight(terminal, d);
            if (!Double.isFinite(far) || far < rules.minDistance()) continue;
            double r = ratio(d) * roadOf(d.name());
            if (best == null || r > bestR + 1e-9 || (Math.abs(r - bestR) <= 1e-9 && far < bestFar)) {
                best = d;
                bestR = r;
                bestFar = far;
            }
        }
        return best;
    }

    /** What these goods were promised at in a sealed trip (its ratio and events then): their part of its total. */
    public long promised(CargoTrip t, ItemStack[] goods) {
        Map<String, DockBoost.Hit> hits = t.hits();
        double r = t.ratio() > 0 ? t.ratio() : rules.ratio();
        return this.goods.plan(bed(goods), r, id -> hits.getOrDefault(id, DockBoost.Hit.NONE)).total();
    }

    /** What these goods are worth at the shop's base price (ratio 1), and the plan (which slots the docks buy). */
    public DockGoods.Plan basePlan(ItemStack[] goods) {
        return this.goods.plan(bed(goods), 1.0);
    }

    /** Whether a load is being sealed right now (its trip on its way into the database). */
    public boolean sealingNow(long vehicle) {
        return sealing.containsKey(vehicle);
    }

    /**
     * Seals a vehicle standing in a terminal's bay for a dock now, its bed as it is (위탁 운송 · 서버 화물: done when the
     * goods were put in). A load sealed already is sealed again with everything now in it: the old trip ends quietly
     * (its things are carried on by the new one) and what it had keeps its promised ratio and events. Completes on the
     * main thread with the new trip, or null when it could not be sealed (the old one is gone then too).
     */
    public java.util.concurrent.CompletableFuture<CargoTrip[]> sealNow(long vehicle, Dock terminal, Dock to) {
        java.util.concurrent.CompletableFuture<CargoTrip[]> out = new java.util.concurrent.CompletableFuture<>();
        Hauled h = core.vehicles() == null ? null : core.vehicles().hauled(vehicle);
        if (h == null || sealing.containsKey(vehicle) || to == null || terminal == null) {
            out.complete(null);
            return out;
        }
        CargoTrip old = sealed.get(vehicle);
        double r = old != null && old.ratio() > 0 ? old.ratio() : ratio(to);
        Map<String, DockBoost.Hit> oldHits = old == null ? Map.of() : old.hits();
        java.util.function.Function<String, DockBoost.Hit> now = boostAt(to);
        DockGoods.Plan plan = goods.plan(bed(h), r, id -> oldHits.containsKey(id) ? oldHits.get(id) : now.apply(id));
        Map<String, DockBoost.Hit> hits = new java.util.TreeMap<>();
        for (DockGoods.Line l : plan.lines()) hits.put(l.id(), l.hit());
        CargoTrip draft = new CargoTrip(0, vehicle, h.owner(), terminal.name(), to.name(), CargoTrip.manifest(plan.lines()), plan.total(),
                h.trip().changed(), h.trip().odometer(), straight(terminal, to), now(), CargoTrip.Status.SEALED, 0, r, DockBoost.encode(hits));
        if (old != null) {   // carried on by the new trip: ended quietly (no void, nothing taken back out)
            sealed.remove(vehicle);
            trips.end(old.end(CargoTrip.Status.CANCELLED, now()));
        }
        core.vehicles().closeLoad(vehicle);
        Sealing on = new Sealing(draft);
        sealing.put(vehicle, on);
        trips.openAsync(draft).whenComplete((t, err) -> sync(() -> {
            sealing.remove(vehicle, on);
            if (err != null || t == null) {
                eco.getLogger().log(java.util.logging.Level.WARNING, "[출발 터미널] 봉인 저장 실패: " + draft, err);
                out.complete(null);
                return;
            }
            sealed.put(vehicle, t);
            sealedHook(old, t);
            eco.getLogger().info("[출발 터미널] " + terminal.name() + ": #" + vehicle + " (주인 " + h.ownerName() + ") " + to.name() + " 하역장으로 봉인"
                    + (old != null ? " (운송 #" + old.id() + " 이어서)" : "") + " (" + t.total() + " G): " + CargoTrip.words(t.manifest()));
            out.complete(new CargoTrip[]{old, t});
        }));
        return out;
    }

    /** A sealed trip called off without a sale (a driver could not sell it): void, its owner told why (a message key). */
    public void voidSealed(long vehicle, long tripId, String key, String why) {
        CargoTrip t = sealed.get(vehicle);
        if (t != null && t.id() == tripId) voidTrip(t, null, key, why);
    }

    /**
     * Why this load may not be handed to a driver now (a message key), or null: sealed (stored), its owner's, standing still
     * in the bay of the terminal it was sealed at, the load as it was sealed, not over its payload.
     */
    public String driverRefusal(Hauled h) {
        // a working machine (the 굴착 차량: vehicle.work) is no hauling truck, whatever its generation
        if (core.vehicles() != null && core.vehicles().isWork(h.item())) return "dock.why-work-vehicle";
        if (h.moving()) return "driver.why-moving";
        CargoTrip t = sealed.get(h.id());
        if (t == null || sealing.containsKey(h.id())) return "driver.why-not-sealed";
        Dock term = terminalOf(h);
        if (term == null || !term.name().equalsIgnoreCase(t.terminal())) return "driver.why-not-in-bay";
        if (h.trip().changed() != t.changed() || !CargoTrip.manifest(plan(h).lines()).equals(t.manifest())) return "driver.why-changed";
        if (h.payload() > 0 && h.weight() > h.payload() + 1e-6) return "driver.why-heavy";
        if (dock(t.dock()) == null) return "driver.why-no-dock";
        return null;
    }

    /** The loads sealed for this owner that stand in a terminal's bay now (shown vehicles only), nearest terminal first. */
    public List<Hauled> sealedInBays(UUID owner) {
        List<Hauled> out = new ArrayList<>();
        if (core.vehicles() == null) return out;
        for (Dock t : terminals.values()) {
            World w = Bukkit.getWorld(t.world());
            if (w == null) continue;
            double[] c = bay(t);
            for (Hauled h : core.vehicles().hauledNear(new Location(w, c[0], c[1], c[2]), 48)) {
                if (h.id() <= 0 || !owner.equals(h.owner()) || !sealed.containsKey(h.id()) || terminalOf(h) != t) continue;
                if (out.stream().noneMatch(o -> o.id() == h.id())) out.add(h);
            }
        }
        return out;
    }

    /** "약속 120,000 + 국도 +10% (+12,000) + 장신구 +5% (+6,600) = 138,600 G" */
    static String breakdown(Payday pd) {
        return breakdown(pd, false);
    }

    /** The same, the bonus named 흥정꾼 when it is the 조수석's. */
    static String breakdown(Payday pd, boolean haggled) {
        StringBuilder b = new StringBuilder(Lang.raw("dock.part-promised", "g", String.format("%,d", pd.promised())));
        if (pd.road() != 0) b.append(Lang.raw("dock.part-road", "pct", Payday.percent(pd.roadRate()), "g", Payday.signed(pd.road())));
        if (pd.bonus() != 0) b.append(Lang.raw(haggled ? "dock.part-haggle" : "dock.part-bonus", "pct", Payday.percent(pd.bonusRate()), "g", Payday.signed(pd.bonus())));
        return b.toString();
    }

    /** The payday moment at the dock: a title, coins in the air, the till's ring. */
    private void payday(Player p, String dock, int kinds, long paid) {
        payday(p, Lang.mm("dock.payday-sub", "dock", dock, "kinds", kinds), paid);
    }

    private void payday(Player p, Component sub, long paid) {
        p.showTitle(net.kyori.adventure.title.Title.title(Lang.mm("dock.payday-title", "amount", EconomyModule.format(paid)),
                sub,
                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(200), java.time.Duration.ofMillis(2200), java.time.Duration.ofMillis(600))));
        Location at = p.getLocation().add(0, 1.2, 0);
        p.getWorld().spawnParticle(org.bukkit.Particle.ITEM, at, 24, 0.4, 0.4, 0.4, 0.15, new ItemStack(Material.GOLD_NUGGET));
        p.getWorld().spawnParticle(org.bukkit.Particle.WAX_OFF, at, 12, 0.6, 0.5, 0.6, 0.5);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.6f);
        Bukkit.getScheduler().runTaskLater(eco, () -> {
            if (p.isOnline()) p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.8f);
        }, 4L);
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 하역장
    // ------------------------------------------------------------------------------------------

    private void command(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "목록" : a[0];
        switch (sub) {
            case "설치" -> install(s, a);
            case "제거" -> remove(s, a.length > 1 ? a[1] : null);
            case "다시꾸미기" -> redecorate(s, a.length > 1 ? a[1] : null);
            case "후보" -> scout(s, a.length > 1 ? a[1] : null);
            case "기록" -> sales(s, a.length > 1 ? a[1] : null);
            case "가격" -> price(s, a.length > 1 ? a[1] : null, a.length > 2 ? a[2] : null);
            default -> list(s);
        }
    }

    private void list(CommandSender s) {
        s.sendMessage(Lang.msg("dock.list", "count", docks.size(), "pct", Dock.percent(rules.ratio())));
        for (Dock d : docks.values()) {
            double[] c = d.centre();
            World w = Bukkit.getWorld(d.world());
            RoadOrigin.Use u = w == null ? null : eco.roads() != null ? eco.roads().from(w)
                    : new RoadOrigin.Use(w.getName(), w.getSpawnLocation().getX(), 0, w.getSpawnLocation().getZ(), false);
            String far = u == null || !u.world().equals(d.world()) ? Lang.raw("dock.list-far-none")
                    : Lang.raw("dock.list-far", "far", String.format(Locale.ROOT, "%,d", Math.round(Math.hypot(c[0] - u.x(), c[2] - u.z()))));
            List<String> fromTerminals = new ArrayList<>();
            for (Dock t : terminals.values()) {
                double st = straight(t, d);
                if (Double.isFinite(st)) fromTerminals.add(Lang.raw("dock.list-terminal", "terminal", t.name(),
                        "far", String.format(Locale.ROOT, "%,d", Math.round(st))));
            }
            s.sendMessage(Lang.mm("dock.list-line", "name", d.name(), "kind", d.kind().word, "world", d.world(), "x", d.x(), "y", d.y(), "z", d.z(),
                    "price", priceWords(d), "far", far,
                    "terminals", fromTerminals.isEmpty() ? "" : Lang.raw("dock.list-terminals", "list", String.join(", ", fromTerminals))));
        }
    }

    /**
     * /관리자 하역장 가격 &lt;이름&gt; &lt;퍼센트|기본&gt;: what this dock pays, in percent of the shop base price (1 .. 300), or the
     * global docks.price-ratio again. Trips sealed before keep the value they were sealed with.
     */
    private void price(CommandSender s, String name, String pctText) {
        String global = Dock.percent(rules.ratio());
        if (name == null) {
            s.sendMessage(Lang.msg("dock.price-usage", "pct", global));
            return;
        }
        Dock d = docks.get(key(name));
        if (d == null) {
            s.sendMessage(Lang.msg("dock.unknown", "name", name));
            return;
        }
        if (pctText == null) {
            s.sendMessage(Lang.msg("dock.price-show", "name", d.name(), "price", priceWords(d)));
            s.sendMessage(Lang.msg("dock.price-usage", "pct", global));
            return;
        }
        int pct = Dock.parsePrice(pctText);
        if (pct == Dock.BAD_PRICE) {
            s.sendMessage(Lang.msg("dock.price-bad", "value", pctText, "min", Dock.MIN_PRICE, "max", Dock.MAX_PRICE));
            return;
        }
        Dock priced = d.withPrice(pct);
        docks.put(key(d.name()), priced);
        store.price(d.name(), pct);
        long open = sealed.values().stream().filter(t -> t.dock().equalsIgnoreCase(d.name())).count();
        eco.getLogger().info("[하역장] " + d.name() + " 매입가: " + (pct == Dock.DEFAULT_PRICE ? "기본 (" + global + "%)" : pct + "%")
                + " (" + s.getName() + ", 봉인된 운송 " + open + "건은 봉인 때 값 그대로)");
        s.sendMessage(pct == Dock.DEFAULT_PRICE ? Lang.msg("dock.price-reset", "name", d.name(), "pct", global, "open", open)
                : Lang.msg("dock.price-set", "name", d.name(), "pct", pct, "open", open));
    }

    private void install(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage(Lang.msg("common.players-only"));
            return;
        }
        if (a.length < 2 || !Dock.validName(a[1])) {
            s.sendMessage(Lang.msg("dock.usage"));
            return;
        }
        DockLayout.Kind kind = DockLayout.Kind.of(a.length > 2 ? a[2] : null);
        if (kind == null) {
            s.sendMessage(Lang.msg("dock.usage"));
            return;
        }
        if (docks.containsKey(key(a[1])) || terminals.containsKey(key(a[1]))) {
            s.sendMessage(Lang.msg("dock.exists", "name", a[1]));
            return;
        }
        if (building != null) {
            s.sendMessage(Lang.msg("dock.busy"));
            return;
        }
        Location at = p.getLocation();
        Dock draft = new Dock(a[1], kind, at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ(), Dock.facing(at.getYaw()), "", now());
        List<long[]> claimed = eco.land().claimServerChunks(draft.world(), draft.chunksTouched());
        if (claimed == null) {
            s.sendMessage(Lang.msg("dock.player-land"));
            return;
        }
        Dock d = new Dock(draft.name(), kind, draft.world(), draft.x(), draft.y(), draft.z(), draft.facing(), Dock.chunkText(claimed), draft.created());
        docks.put(key(d.name()), d);
        cover = null;
        store.save(d);
        for (Dock t : terminals.values()) {
            double far = straight(t, d);
            if (far < rules.minDistance()) s.sendMessage(Lang.msg("terminal.too-close", "terminal", t.name(), "dock", d.name(), "far", Math.round(far),
                    "min", Math.round(rules.minDistance())));
        }
        s.sendMessage(Lang.msg("dock.building", "name", d.name(), "kind", kind.word, "chunks", d.chunksTouched().size(), "claimed", claimed.size()));
        if (core.worlds() != null && !core.worlds().isBuild(at.getWorld())) s.sendMessage(Lang.msg("dock.not-build-world"));
        UUID who = p.getUniqueId();
        building = new DockBuilder(eco, d, at.getWorld(), rules.buildBlocks(), rules.gate(), pct -> {
            Player q = Bukkit.getPlayer(who);
            if (q != null) q.sendActionBar(Lang.mm("dock.progress", "name", d.name(), "pct", pct));
        }, () -> {
            building = null;
            Player q = Bukkit.getPlayer(who);
            if (q != null) q.sendMessage(Lang.msg("dock.built", "name", d.name()));
            eco.getLogger().info("[하역장] " + d.name() + " (" + kind.word + ") 지음: " + d.world() + " " + d.x() + ", " + d.y() + ", " + d.z());
        });
        building.start();
    }

    /**
     * /관리자 하역장 다시꾸미기 &lt;이름&gt;: the dock's decorations as the current layout has them, in place: its blocks put again
     * (no clearing, no foundations: the ground stays as it is), the containers that were blocks taken away, its models and
     * floating name spawned again. For a dock built before the containers became models.
     */
    private void redecorate(CommandSender s, String name) {
        Dock d = name == null ? null : docks.get(key(name));
        if (d == null) {
            s.sendMessage(Lang.msg("dock.unknown", "name", name == null ? "" : name));
            return;
        }
        if (building != null) {
            s.sendMessage(Lang.msg("dock.busy"));
            return;
        }
        World w = Bukkit.getWorld(d.world());
        if (w == null) {
            s.sendMessage(Lang.msg("dock.unknown", "name", d.name()));
            return;
        }
        UUID who = s instanceof Player p ? p.getUniqueId() : null;
        s.sendMessage(Lang.msg("dock.redecorating", "name", d.name()));
        building = new DockBuilder(eco, d, w, rules.buildBlocks(), rules.gate(), pct -> {
            Player q = who == null ? null : Bukkit.getPlayer(who);
            if (q != null) q.sendActionBar(Lang.mm("dock.progress", "name", d.name(), "pct", pct));
        }, () -> {
            building = null;
            Player q = who == null ? null : Bukkit.getPlayer(who);
            (q != null ? q : Bukkit.getConsoleSender()).sendMessage(Lang.msg("dock.redecorated", "name", d.name()));
        }).decorOnly();
        building.start();
    }

    private void remove(CommandSender s, String name) {
        Dock d = name == null ? null : docks.get(key(name));
        if (d == null) {
            s.sendMessage(Lang.msg("dock.unknown", "name", name == null ? "" : name));
            return;
        }
        docks.remove(key(d.name()));
        cover = null;
        store.delete(d.name());
        int land = eco.land().releaseServerChunks(d.world(), d.claimed());
        World w = Bukkit.getWorld(d.world());
        int gone = (w == null ? 0 : DockBuilder.removeEntities(w, d.name(), d)) + (eco.roads() == null ? 0 : eco.roads().clearSigns(d.name()));
        s.sendMessage(Lang.msg("dock.removed", "name", d.name(), "land", land, "entities", gone));
    }

    /** A dock's display entities whose dock is gone (removed while their chunk was not loaded) go when it loads. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            String name = en.getPersistentDataContainer().get(DockBuilder.TAG, PersistentDataType.STRING);
            if (name == null) continue;
            if (!docks.containsKey(key(name)) && !terminals.containsKey(key(name)) && !tuningShops.containsKey(key(name))) en.remove();
            else if (en instanceof org.bukkit.entity.Display d) {   // built before: drawn as far as new ones (DockBuilder)
                float v = d instanceof org.bukkit.entity.TextDisplay ? DockBuilder.LABEL_VIEW : DockBuilder.PROP_VIEW;
                if (d.getViewRange() > v) d.setViewRange(v);
            }
        }
    }

    private void sales(CommandSender s, String name) {
        store.sales(name, 15).thenAccept(list -> sync(() -> {
            s.sendMessage(Lang.msg("dock.sales", "count", list.size()));
            var fmt = java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(java.time.ZoneId.of(eco.getConfig().getString("time.zone")));
            for (DockStore.Sale x : list) {
                s.sendMessage(Lang.mm("dock.sales-line", "at", fmt.format(java.time.Instant.ofEpochMilli(x.at())), "dock", x.dock(),
                        "seller", Players.name(x.seller()), "owner", Players.name(x.owner()), "amount", EconomyModule.format(x.paid()),
                        "distance", Math.round(x.distance()), "items", x.items()));
            }
        }));
    }

    // ------------------------------------------------------------------------------------------
    // 출발 터미널: the inspection (화물 검사) and the seal
    // ------------------------------------------------------------------------------------------

    /** Why a load is sealed (the core asks before its bed or 지게 opens), or null. Being sealed now counts. */
    private Component seal(long id) {
        CargoTrip t = sealed.get(id);
        if (t == null && sealing.containsKey(id)) t = sealing.get(id).draft;
        if (t == null) return hook.hold(id);   // 위탁 짐 · 화물 상자 still to come out of it
        return Lang.mm("terminal.sealed", "dock", t.dock(), "terminal", t.terminal());
    }

    /** The trip sealed for a load (by its id), or null. */
    public CargoTrip trip(long id) {
        return sealed.get(id);
    }

    /** A departure terminal by name, or null. */
    public Dock terminal(String name) {
        return name == null ? null : terminals.get(key(name));
    }

    /** The terminal whose bay holds any unit of this load, or null. */
    public Dock terminalOf(Hauled h) {
        for (Dock t : terminals.values()) if (t.anyInZone(h.world().getName(), h.points())) return t;
        return null;
    }

    /** Where a terminal's loads are measured from: the middle of its bay. */
    static double[] bay(Dock t) {
        DockLayout.Box b = DockLayout.BAY;
        return t.world((b.minX() + b.maxX() + 1) / 2.0 - 0.5, 0, (b.minZ() + b.maxZ() + 1) / 2.0 - 0.5);
    }

    /** The middle of a terminal's bay (world x, y, z): where its loads are measured from. */
    public static double[] bayCentre(Dock t) {
        return bay(t);
    }

    /** The straight way from a terminal's bay to a dock's zone (blocks; infinite in another world). */
    public static double straight(Dock terminal, Dock dock) {
        if (!terminal.world().equals(dock.world())) return Double.POSITIVE_INFINITY;
        double[] a = bay(terminal), b = dock.centre();
        return Math.hypot(a[0] - b[0], a[2] - b[2]);
    }

    /** The counter: the player's 지게 in the bay, else the nearest load in the bay they may use. */
    private void inspectAt(Player p, Dock t) {
        Hauled jige = jige(p);
        if (jige != null && terminalOf(jige) == t && !empty(jige)) {
            Hauled j = jige;
            if (sealed.containsKey(j.id())) sealedMenu(p, j, sealed.get(j.id()));
            else inspect(p, t, j);
            return;
        }
        Hauled best = null;
        double bestD = Double.MAX_VALUE;
        double[] c = bay(t);
        if (core.vehicles() != null) {
            for (Hauled h : core.vehicles().hauledNear(new Location(p.getWorld(), c[0], c[1], c[2]), 48)) {
                if (terminalOf(h) != t || empty(h) || !core.vehicles().mayUse(p, h.id())) continue;
                double dd = p.getLocation().distanceSquared(new Location(p.getWorld(), h.centre()[0], h.centre()[1], h.centre()[2]));
                if (dd < bestD) {
                    bestD = dd;
                    best = h;
                }
            }
        }
        if (best == null && service != null && core.vehicles() != null) {
            // 5세대 대형 트럭: an empty semi truck of theirs in the bay: the 정비 칸 (트레일러 키트)
            for (Hauled h : core.vehicles().hauledNear(new Location(p.getWorld(), c[0], c[1], c[2]), 48)) {
                if (h.id() <= 0 || terminalOf(h) != t || !empty(h) || !core.vehicles().mayUse(p, h.id()) || !core.vehicles().isSemi(h.item())) continue;
                if (service.test(p, h)) return;
            }
        }
        if (best == null) {
            // nothing of theirs in the bay: the terminal's desk (how it goes, and the boards)
            desk(p, t);
            return;
        }
        if (sealed.containsKey(best.id())) sealedMenu(p, best, sealed.get(best.id()));
        else inspect(p, t, best);
    }

    /** A destination at inspection: a dock, how far it is from the terminal, its ratio now and what this load fetches there. */
    record Offer(Dock dock, double far, double ratio, DockGoods.Plan plan) {
        long total() {
            return plan.total();
        }
    }

    /**
     * The destinations of a load at a terminal: every dock in its world, nearest first, each with what the load fetches at
     * that dock's ratio now (its own price, else the global one). Pure (unit-tested).
     */
    static List<Offer> offers(DockGoods goods, List<DockGoods.Slot> bed, Dock terminal, java.util.Collection<Dock> docks) {
        return offers(goods, bed, terminal, docks, d -> id -> DockBoost.Hit.NONE);
    }

    /** The same with the events running at each dock (품귀 · 폭락 · 고가 매입상) in what the load fetches there. */
    static List<Offer> offers(DockGoods goods, List<DockGoods.Slot> bed, Dock terminal, java.util.Collection<Dock> docks,
                              java.util.function.Function<Dock, java.util.function.Function<String, DockBoost.Hit>> events) {
        List<Offer> out = new ArrayList<>();
        for (Dock d : docks) {
            double far = straight(terminal, d);
            if (!Double.isFinite(far)) continue;
            double r = d.ratio(goods.ratio());
            out.add(new Offer(d, far, r, goods.plan(bed, r, events.apply(d))));
        }
        out.sort(Comparator.comparingDouble(Offer::far));
        return out;
    }

    /** The 화물 검사 menu: the manifest (what the docks buy and what it is worth), where it goes, the seal. */
    final class Inspect implements InventoryHolder {
        final Dock terminal;
        final long vehicle, version;
        final List<DockGoods.Slot> bed;
        /** at the global ratio: the manifest, the slots, what is kept (the same at every dock) */
        final DockGoods.Plan plan;
        final List<Offer> choices = new ArrayList<>();
        Offer chosen;
        Inventory inventory;
        /** who looks at it (the 계약 card is theirs) */
        UUID viewer;

        Inspect(Dock terminal, Hauled h, List<DockGoods.Slot> bed, DockGoods.Plan plan) {
            this.terminal = terminal;
            this.vehicle = h.id();
            this.version = h.version();
            this.bed = bed;
            this.plan = plan;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    static final int I_DOCKS = 27, I_LIST = 27, I_CONTRACT = 51;

    /** The 화물 창고 button (위탁 운송 · 서버 화물: /화물). */
    private static ItemStack freightButton() {
        ItemStack b = pane(Material.BARREL, Lang.raw("terminal.freight"));
        b.editMeta(m -> m.lore(Lang.items("terminal.freight-lore")));
        return b;
    }

    void inspect(Player p, Dock t, Hauled h) {
        if (!mayUse(p, h)) {
            HudModule.flash(p, Lang.mm("dock.not-yours", "owner", h.ownerName()));
            return;
        }
        if (h.moving()) {
            HudModule.flash(p, Lang.mm("terminal.moving"));
            return;
        }
        Component held = hook.hold(h.id());   // 위탁 짐 · 화물 상자 still to come out of it: never sealed with the rest
        if (held != null) {
            HudModule.flash(p, held);
            return;
        }
        List<DockGoods.Slot> bed = bed(h);
        Inspect in = new Inspect(t, h, bed, goods.plan(bed));
        in.choices.addAll(offers(goods, bed, t, docks.values(), this::boostAt));
        in.viewer = p.getUniqueId();
        if (in.choices.size() == 1) in.chosen = in.choices.getFirst();
        Inventory inv = Bukkit.createInventory(in, 54, Lang.mm("terminal.title"));
        in.inventory = inv;
        draw(in, h);
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.6f, 1.1f);
    }

    private void draw(Inspect in, Hauled h) {
        Inventory inv = in.inventory;
        inv.clear();
        int slot = 0;
        // the goods priced at the chosen dock (none chosen yet: at the global ratio)
        for (DockGoods.Line l : (in.chosen != null ? in.chosen.plan() : in.plan).lines()) {
            if (slot >= I_LIST) break;
            ItemStack icon = Items.create(l.id(), 1).orElse(new ItemStack(Material.PAPER));
            icon.setAmount(Math.clamp(l.count(), 1, icon.getMaxStackSize()));
            // (no dock chosen yet: no price, so a line never shows one sum and a dock another)
            List<Component> lore = in.chosen != null ? lineLore(l) : List.of(Lang.item("terminal.line-unpriced", "count", l.count()));
            icon.editMeta(m -> m.lore(lore));
            if (in.chosen != null && !l.hit().none()) icon.editMeta(m -> m.setEnchantmentGlintOverride(true));
            inv.setItem(slot++, icon);
        }
        for (int i = I_DOCKS; i < 54; i++) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
        for (int i = 0; i < Math.min(9, in.choices.size()); i++) {
            Offer o = in.choices.get(i);
            Dock d = o.dock();
            boolean on = o == in.chosen;
            double far = o.far();
            ItemStack icon = pane(on ? Material.FILLED_MAP : Material.MAP, Lang.raw(on ? "terminal.dock-chosen" : "terminal.dock", "dock", d.name()));
            icon.editMeta(m -> {
                List<Component> lore = new ArrayList<>();
                lore.add(Lang.item("terminal.dock-price", "price", priceWords(d), "total", EconomyModule.format(o.total())));
                lore.add(Lang.item("terminal.dock-far", "far", Math.round(far), "needed", Math.round(far * CargoTrip.MIN_DRIVEN)));
                lore.addAll(bands(d));
                if (far < rules.minDistance()) lore.add(Lang.item("terminal.dock-near", "min", Math.round(rules.minDistance())));
                lore.add(Lang.item(on ? "terminal.dock-on" : "terminal.dock-pick"));
                m.lore(lore);
                if (on) m.setEnchantmentGlintOverride(true);
            });
            inv.setItem(I_DOCKS + i, icon);
        }
        ItemStack info = pane(Material.WRITABLE_BOOK, Lang.raw("terminal.info-title", "vehicle", h.name(), "owner", h.ownerName()));
        info.editMeta(m -> m.lore(List.of(
                Lang.item("dock.info-weight", "weight", dev.stsv.core.vehicle.CargoWeights.format(h.weight()),
                        "payload", dev.stsv.core.vehicle.CargoWeights.format(h.payload())),
                Lang.item("terminal.info-kept", "kept", in.plan.kept()),
                Lang.item("terminal.info-seal"),
                Lang.item("terminal.info-price"))));
        List<Component> bandsAll = new ArrayList<>();
        for (Dock d : docks.values()) for (Component c : bands(d)) if (!bandsAll.contains(c)) bandsAll.add(c);
        if (!bandsAll.isEmpty()) info.editMeta(m -> {
            List<Component> lore = new ArrayList<>(m.lore());
            lore.addAll(bandsAll);
            lore.add(Lang.item("dock.event-sealed-only"));
            m.lore(lore);
        });
        inv.setItem(INFO, info);
        inv.setItem(CANCEL, pane(Material.BARRIER, Lang.raw("dock.cancel")));
        inv.setItem(BED, pane(Material.CHEST, Lang.raw("terminal.open-bed")));
        // 계약: its own card beside the 하역 (the player's contract against this load; a contract trailer: the board).
        // (the 화물 게시판 is at the clerk's desk and /화물: a plain load shows only its own business)
        Player viewer = in.viewer == null ? null : Bukkit.getPlayer(in.viewer);
        ItemStack contract = eco.contracts() == null || h.id() <= 0 || viewer == null ? null : eco.contracts().inspectCard(viewer, h.id(),
                in.chosen == null ? null : in.chosen.dock().name(), (in.chosen != null ? in.chosen.plan() : in.plan).lines());
        if (contract != null) inv.setItem(I_CONTRACT, contract);
        boolean ok = in.chosen != null && !in.plan.empty();
        if (ok) {
            Offer o = in.chosen;
            ItemStack confirm = pane(Material.EMERALD_BLOCK, Lang.raw("terminal.confirm", "dock", o.dock().name(), "total", EconomyModule.format(o.total())));
            confirm.editMeta(m -> m.lore(List.of(Lang.item("terminal.confirm-lore"),
                    Lang.item("terminal.confirm-promise", "pct", Dock.percent(o.ratio())))));
            inv.setItem(CONFIRM, confirm);
        } else {
            ItemStack no = pane(Material.GRAY_DYE, Lang.raw("dock.cannot"));
            no.editMeta(m -> m.lore(List.of(Lang.item(in.plan.empty() ? "terminal.why-nothing" : in.choices.isEmpty() ? "terminal.why-no-docks"
                    : "terminal.why-pick"))));
            inv.setItem(CONFIRM, no);
        }
    }

    /** Seals the load for the chosen dock, checked again against the load as it is now (same bed, in the bay, still). */
    private void seal(Player p, Inspect in) {
        // whoever still has its bed (or 지게) open loses the view first, what they did stored: they cannot take anything out
        // of the sealed load through it, and the load checked below is the one sealed (its version moved on if they did)
        if (core.vehicles() != null) core.vehicles().closeLoad(in.vehicle);
        Hauled h = again(p, in.vehicle);
        if (h == null || h.version() != in.version || !mayUse(p, h) || terminalOf(h) != in.terminal || h.moving() || sealed.containsKey(h.id())
                || sealing.containsKey(h.id())) {
            p.sendMessage(Lang.msg("dock.changed"));
            return;
        }
        if (overloaded(p, h)) return;
        List<DockGoods.Slot> bed = bed(h);
        DockGoods.Plan plan = goods.plan(bed);
        Dock to = in.chosen == null ? null : dock(in.chosen.dock().name());   // the dock as it is now (its price too)
        if (plan.empty() || !CargoTrip.manifest(plan.lines()).equals(CargoTrip.manifest(in.plan.lines())) || to == null) {
            p.sendMessage(Lang.msg("dock.changed"));
            return;
        }
        // the value at the dock's ratio now, fixed from here on: a later price change does not touch this trip
        CargoTrip draft = CargoTrip.seal(h.id(), h.owner(), in.terminal.name(), to, goods, bed, h.trip().changed(), h.trip().odometer(),
                straight(in.terminal, to), now(), boostAt(to));
        if (draft.total() != in.chosen.total()) {   // its price was set while the menu was open: never seal another value than shown
            p.sendMessage(Lang.msg("terminal.price-changed", "dock", to.name(), "price", priceWords(to), "total", EconomyModule.format(draft.total())));
            return;
        }
        // stored off the main thread; meanwhile the load is locked as if sealed (seal, broken), so nothing changes under it
        long id = h.id();
        String vehicleName = h.name();
        Sealing on = new Sealing(draft);
        sealing.put(id, on);
        trips.openAsync(draft).whenComplete((t, err) -> sync(() -> {
            sealing.remove(id, on);
            if (err != null || t == null) {
                eco.getLogger().log(java.util.logging.Level.WARNING, "[출발 터미널] 봉인 저장 실패: " + draft, err);
                if (p.isOnline()) p.sendMessage(Lang.msg("dock.changed"));   // not sealed: inspect it again
                return;
            }
            sealed.put(id, t);
            if (!on.broken) sealedHook(null, t);
            eco.getLogger().info("[출발 터미널] " + in.terminal.name() + ": " + p.getName() + " 님이 " + vehicleName + " #" + Math.abs(id) + " 검사, "
                    + to.name() + " 하역장으로 봉인 (" + t.total() + " G, 매입가 " + Dock.percent(t.ratio()) + "%): " + CargoTrip.words(t.manifest()));
            if (on.broken) {   // its 지게's wearer teleported while it was being stored
                voidTrip(t, p.isOnline() ? p : null, "terminal.voided-teleport", "순간이동");
                return;
            }
            if (!p.isOnline()) return;
            p.sendMessage(Lang.msg("terminal.sealed-now", "dock", t.dock(), "far", Math.round(t.straight()), "needed", Math.round(t.needed()),
                    "total", EconomyModule.format(t.total()), "pct", Dock.percent(t.ratio())));
            p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.8f, 1.2f);
        }));
    }

    /** A sealed load away from its dock: where it goes, how far it has come, and (its owner) calling the trip off. */
    final class SealedView implements InventoryHolder {
        final CargoTrip trip;
        final long vehicle;
        /** 운송 취소 takes two clicks (the seal cannot be put back) */
        final dev.stsv.economy.util.Arm<Long> arm = new dev.stsv.economy.util.Arm<>();
        Inventory inventory;

        SealedView(CargoTrip trip, long vehicle) {
            this.trip = trip;
            this.vehicle = vehicle;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    static final int S_INFO = 11, S_DRIVER = 13, S_CANCEL = 15, S_FREIGHT = 22;

    private void sealedMenu(Player p, Hauled h, CargoTrip t) {
        SealedView v = new SealedView(t, h.id());
        Inventory inv = Bukkit.createInventory(v, 27, Lang.mm("terminal.sealed-title"));
        v.inventory = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
        ItemStack info = pane(Material.WRITABLE_BOOK, Lang.raw("terminal.sealed-info", "terminal", t.terminal(), "dock", t.dock()));
        info.editMeta(m -> m.lore(List.of(
                Lang.item("terminal.sealed-goods", "goods", CargoTrip.words(t.manifest())),
                Lang.item("terminal.sealed-total", "total", EconomyModule.format(t.total())),
                t.ratio() > 0 ? Lang.item("terminal.sealed-promise", "pct", Dock.percent(t.ratio())) : Lang.item("terminal.sealed-promise-old"),
                Lang.item("dock.info-driven", "driven", Math.round(t.driven(h.trip().odometer())), "needed", Math.round(t.needed())))));
        List<Component> extra = hook.lore(t);
        if (!extra.isEmpty()) info.editMeta(m -> {
            List<Component> lore = new ArrayList<>(m.lore());
            lore.addAll(extra);
            m.lore(lore);
        });
        inv.setItem(S_INFO, info);
        inv.setItem(S_CANCEL, cancelButton(false));
        if (eco.consign() != null) inv.setItem(S_FREIGHT, freightButton());
        // 기사 사무소: a load sealed here, standing in the bay, can be handed to a driver (README "직원")
        if (eco.drivers() != null && h.id() > 0 && t.owner().equals(p.getUniqueId())) {
            ItemStack driver = pane(Material.LEAD, Lang.raw("terminal.driver"));
            driver.editMeta(m -> m.lore(List.of(Lang.item("terminal.driver-lore"))));
            inv.setItem(S_DRIVER, driver);
        }
        p.openInventory(inv);
    }

    /** The 운송 취소 button; armed: "한 번 더 클릭" (the first click only arms it). */
    private static ItemStack cancelButton(boolean armed) {
        ItemStack cancel = pane(Material.SHEARS, Lang.raw(armed ? "terminal.cancel-confirm" : "terminal.cancel"));
        cancel.editMeta(m -> {
            m.lore(armed ? Lang.items("terminal.cancel-confirm-lore") : List.of(Lang.item("terminal.cancel-lore")));
            m.setEnchantmentGlintOverride(armed);
        });
        return cancel;
    }

    // ------------------------------------------------------------------------------------------
    // The terminal's desk: asked with nothing in the bay (how a run goes; the 화물 · 계약 boards, the 기사)
    // ------------------------------------------------------------------------------------------

    static final int D_HOW = 10, D_FREIGHT = 12, D_CONTRACT = 14, D_DRIVER = 16;

    final class Desk implements InventoryHolder {
        Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private void desk(Player p, Dock t) {
        Desk d = new Desk();
        Inventory inv = Bukkit.createInventory(d, 27, Lang.mm("terminal.desk-title", "terminal", t.name()));
        d.inventory = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
        inv.setItem(D_HOW, deskButton(Material.WRITABLE_BOOK, "terminal.desk-how"));
        if (eco.consign() != null) inv.setItem(D_FREIGHT, deskButton(Material.BARREL, "terminal.desk-freight"));
        if (eco.contracts() != null) inv.setItem(D_CONTRACT, deskButton(Material.FILLED_MAP, "terminal.desk-contract"));
        if (eco.drivers() != null) inv.setItem(D_DRIVER, deskButton(Material.LEAD, "terminal.desk-driver"));
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.5f, 1.1f);
        HudModule.flash(p, Lang.mm("terminal.bay-nothing"));
    }

    private static ItemStack deskButton(Material m, String key) {
        ItemStack it = pane(m, Lang.raw(key));
        it.editMeta(x -> x.lore(Lang.items(key + "-lore")));
        return it;
    }

    @EventHandler
    public void onDeskClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Desk)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        Runnable go = switch (e.getSlot()) {
            case D_FREIGHT -> eco.consign() == null ? null : () -> eco.consign().openBoard(p);
            case D_CONTRACT -> eco.contracts() == null ? null : () -> eco.contracts().open(p);
            case D_DRIVER -> eco.drivers() == null ? null : () -> eco.drivers().open(p);
            default -> null;
        };
        if (go == null) return;
        p.closeInventory();
        Bukkit.getScheduler().runTask(eco, go);
    }

    @EventHandler
    public void onTerminalClick(InventoryClickEvent e) {
        Object holder = e.getView().getTopInventory().getHolder(false);
        if (!(holder instanceof Inspect) && !(holder instanceof SealedView)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        if (holder instanceof Inspect in) {
            int slot = e.getSlot();
            if (slot >= I_DOCKS && slot < I_DOCKS + Math.min(9, in.choices.size())) {
                in.chosen = in.choices.get(slot - I_DOCKS);
                Hauled h = again(p, in.vehicle);
                if (h != null) draw(in, h);
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
                return;
            }
            switch (slot) {
                case CANCEL -> p.closeInventory();
                case BED -> {
                    p.closeInventory();
                    Bukkit.getScheduler().runTask(eco, () -> {
                        if (in.vehicle < 0) {
                            JigeModule j = jigeModule();
                            if (j != null) j.openFor(p);
                        } else if (core.vehicles() != null) core.vehicles().openBed(p, in.vehicle);
                    });
                }
                case CONFIRM -> {
                    if (in.chosen == null || in.plan.empty()) return;
                    p.closeInventory();
                    Bukkit.getScheduler().runTask(eco, () -> seal(p, in));
                }
                case I_CONTRACT -> {
                    if (eco.contracts() == null || e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.GRAY_STAINED_GLASS_PANE) return;
                    p.closeInventory();
                    Bukkit.getScheduler().runTask(eco, () -> eco.contracts().open(p));
                }
                default -> { }
            }
        } else if (holder instanceof SealedView && e.getSlot() == S_FREIGHT) {
            if (eco.consign() == null) return;
            p.closeInventory();
            Bukkit.getScheduler().runTask(eco, () -> eco.consign().openBoard(p));
        } else if (holder instanceof SealedView v && e.getSlot() == S_DRIVER) {
            if (eco.drivers() == null || v.vehicle <= 0) return;
            p.closeInventory();
            Bukkit.getScheduler().runTask(eco, () -> eco.drivers().openDispatch(p, v.vehicle));
        } else if (holder instanceof SealedView v && e.getSlot() == S_CANCEL) {
            CargoTrip t = sealed.get(v.vehicle);
            if (t == null || t.id() != v.trip.id()) {
                p.closeInventory();
                return;
            }
            if (!t.owner().equals(p.getUniqueId()) && !p.hasPermission("stsv.admin")) {
                p.closeInventory();
                p.sendMessage(Lang.msg("terminal.cancel-owner"));
                return;
            }
            // two clicks: the first only arms it (the seal cannot be put back)
            if (!v.arm.click(v.vehicle, now())) {
                v.inventory.setItem(S_CANCEL, cancelButton(true));
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
                return;
            }
            p.closeInventory();
            p.playSound(p.getLocation(), Sound.BLOCK_CHAIN_BREAK, 0.8f, 0.9f);
            CargoTrip c = t.end(CargoTrip.Status.CANCELLED, now());
            sealed.remove(v.vehicle);
            trips.end(c);
            eco.getLogger().info("[출발 터미널] 운송 #" + t.id() + " 취소: " + p.getName());
            ended(c, CargoTrip.Status.CANCELLED);
            p.sendMessage(Lang.msg("terminal.cancelled", "dock", t.dock()));
        }
    }

    @EventHandler
    public void onTerminalDrag(InventoryDragEvent e) {
        Object holder = e.getView().getTopInventory().getHolder(false);
        if (holder instanceof Inspect || holder instanceof SealedView) e.setCancelled(true);
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 출발지
    // ------------------------------------------------------------------------------------------

    private void terminalCommand(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "목록" : a[0];
        String name = a.length > 1 ? a[1] : null;
        switch (sub) {
            case "설치" -> installTerminal(s, name);
            case "제거" -> {
                Dock t = name == null ? null : terminals.get(key(name));
                if (t == null) {
                    s.sendMessage(Lang.msg("terminal.unknown", "name", name == null ? "" : name));
                    return;
                }
                terminals.remove(key(t.name()));
                cover = null;
                store.deleteTerminal(t.name());
                int land = eco.land().releaseServerChunks(t.world(), t.claimed());
                World w = Bukkit.getWorld(t.world());
                int gone = w == null ? 0 : DockBuilder.removeEntities(w, t.name(), t);
                s.sendMessage(Lang.msg("terminal.removed", "name", t.name(), "land", land, "entities", gone));
            }
            case "다시꾸미기" -> {
                Dock t = name == null ? null : terminals.get(key(name));
                if (t == null) {
                    s.sendMessage(Lang.msg("terminal.unknown", "name", name == null ? "" : name));
                    return;
                }
                rebuild(s, t, true);
            }
            default -> {
                s.sendMessage(Lang.msg("terminal.list", "count", terminals.size()));
                for (Dock t : terminals.values()) s.sendMessage(Lang.mm("terminal.list-line", "name", t.name(), "world", t.world(), "x", t.x(), "y", t.y(),
                        "z", t.z()));
            }
        }
    }

    private void installTerminal(CommandSender s, String name) {
        if (!(s instanceof Player p)) {
            s.sendMessage(Lang.msg("common.players-only"));
            return;
        }
        if (name == null || !Dock.validName(name)) {
            s.sendMessage(Lang.msg("terminal.usage"));
            return;
        }
        if (terminals.containsKey(key(name)) || docks.containsKey(key(name)) || tuningShops.containsKey(key(name))) {   // one name, one place (their displays carry it)
            s.sendMessage(Lang.msg("terminal.exists", "name", name));
            return;
        }
        if (building != null) {
            s.sendMessage(Lang.msg("dock.busy"));
            return;
        }
        Location at = p.getLocation();
        Dock draft = new Dock(name, DockLayout.Kind.TERMINAL, at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ(),
                Dock.facing(at.getYaw()), "", now());
        List<long[]> claimed = eco.land().claimServerChunks(draft.world(), draft.chunksTouched());
        if (claimed == null) {
            s.sendMessage(Lang.msg("dock.player-land"));
            return;
        }
        Dock t = new Dock(draft.name(), draft.kind(), draft.world(), draft.x(), draft.y(), draft.z(), draft.facing(), Dock.chunkText(claimed), draft.created());
        terminals.put(key(t.name()), t);
        cover = null;
        store.saveTerminal(t);
        // the 국도 start from its exit, straight out first
        if (eco.roads() != null) {
            int[] g = t.gate(), f = Dock.forward(t.facing());
            eco.roads().origin(new RoadOrigin(t.world(), g[0] + 0.5, g[1], g[2] + 0.5, -f[0], -f[1]));
        }
        s.sendMessage(Lang.msg("terminal.building", "name", t.name(), "chunks", t.chunksTouched().size(), "claimed", claimed.size()));
        for (Dock d : docks.values()) {
            double far = straight(t, d);
            if (far < rules.minDistance()) s.sendMessage(Lang.msg("terminal.too-close", "terminal", t.name(), "dock", d.name(), "far", Math.round(far),
                    "min", Math.round(rules.minDistance())));
        }
        rebuild(s, t, false);
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 튜닝샵 설치: a tuning shop as a building (the core's command hands it on: TuningShops)
    // ------------------------------------------------------------------------------------------

    /** What the core's tuning shop asks of whoever builds the shops. */
    private final class TuningShopBuilder implements dev.stsv.core.vehicle.TuningShops {
        @Override
        public java.util.Map<String, Location> places() {
            // where each shop was built from (its door side): the way a player is pointed to the nearest one
            java.util.Map<String, Location> out = new java.util.LinkedHashMap<>();
            for (Dock t : tuningShops.values()) {
                World w = Bukkit.getWorld(t.world());
                if (w != null) out.put(t.name(), new Location(w, t.x() + 0.5, t.y(), t.z() + 0.5));
            }
            return out;
        }

        @Override
        public boolean inside(Location at) {
            if (tuningShops.isEmpty() || !covers(at.getWorld().getName(), at.getBlockX() >> 4, at.getBlockZ() >> 4)) return false;
            for (Dock t : tuningShops.values()) if (t.inZone(at.getWorld().getName(), at.getX(), at.getY(), at.getZ())) return true;
            return false;
        }

        @Override
        public void install(CommandSender s, String name) {
            if (!(s instanceof Player p)) {
                s.sendMessage(Lang.msg("common.players-only"));
                return;
            }
            if (name == null || !Dock.validName(name)) {
                s.sendMessage(Lang.msg("tuningshop.usage"));
                return;
            }
            if (terminals.containsKey(key(name)) || docks.containsKey(key(name)) || tuningShops.containsKey(key(name))) {
                s.sendMessage(Lang.msg("tuningshop.exists", "name", name));
                return;
            }
            if (building != null) {
                s.sendMessage(Lang.msg("dock.busy"));
                return;
            }
            Location at = p.getLocation();
            Dock draft = new Dock(name, DockLayout.Kind.TUNING, at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ(),
                    Dock.facing(at.getYaw()), "", now());
            List<long[]> claimed = eco.land().claimServerChunks(draft.world(), draft.chunksTouched());
            if (claimed == null) {
                s.sendMessage(Lang.msg("dock.player-land"));
                return;
            }
            Dock t = new Dock(draft.name(), draft.kind(), draft.world(), draft.x(), draft.y(), draft.z(), draft.facing(), Dock.chunkText(claimed), draft.created());
            tuningShops.put(key(t.name()), t);
            cover = null;
            store.saveTuningShop(t);
            s.sendMessage(Lang.msg("tuningshop.building", "name", t.name(), "chunks", t.chunksTouched().size(), "claimed", claimed.size()));
            rebuild(s, t, false);
        }

        @Override
        public boolean remove(CommandSender s, String name) {
            Dock t = name == null ? null : tuningShops.get(key(name));
            if (t == null) return false;
            tuningShops.remove(key(t.name()));
            cover = null;
            store.deleteTuningShop(t.name());
            int land = eco.land().releaseServerChunks(t.world(), t.claimed());
            World w = Bukkit.getWorld(t.world());
            int gone = w == null ? 0 : DockBuilder.removeEntities(w, t.name(), t);
            s.sendMessage(Lang.msg("tuningshop.removed", "name", t.name(), "land", land, "entities", gone));
            return true;
        }

        @Override
        public boolean redecorate(CommandSender s, String name) {
            Dock t = name == null ? null : tuningShops.get(key(name));
            if (t == null) return false;
            rebuild(s, t, true);
            return true;
        }

        @Override
        public List<String> names() {
            return tuningShops.values().stream().map(Dock::name).toList();
        }

        @Override
        public void list(CommandSender s) {
            for (Dock t : tuningShops.values()) s.sendMessage(Lang.mm("tuningshop.list-line", "name", t.name(), "world", t.world(), "x", t.x(), "y", t.y(), "z", t.z()));
        }
    }

    /** Builds a terminal or a tuning shop (all of it, or only its decorations again). */
    private void rebuild(CommandSender s, Dock t, boolean decorOnly) {
        if (building != null) {
            s.sendMessage(Lang.msg("dock.busy"));
            return;
        }
        World w = Bukkit.getWorld(t.world());
        if (w == null) return;
        UUID who = s instanceof Player p ? p.getUniqueId() : null;
        building = new DockBuilder(eco, t, w, rules.buildBlocks(), rules.gate(), pct -> {
            Player q = who == null ? null : Bukkit.getPlayer(who);
            if (q != null) q.sendActionBar(Lang.mm("dock.progress", "name", t.name(), "pct", pct));
        }, () -> {
            building = null;
            Player q = who == null ? null : Bukkit.getPlayer(who);
            boolean shop = t.kind() == DockLayout.Kind.TUNING;
            (q != null ? q : Bukkit.getConsoleSender()).sendMessage(Lang.msg(shop ? "tuningshop.built" : "terminal.built", "name", t.name()));
            eco.getLogger().info((shop ? "[튜닝샵] " : "[출발 터미널] ") + t.name() + " 지음: " + t.world() + " " + t.x() + ", " + t.y() + ", " + t.z());
        });
        if (decorOnly) building.decorOnly();
        building.start();
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 하역장 후보 <거리>: 8 directions from the build world's spawn
    // ------------------------------------------------------------------------------------------

    private static final String[] DIRS = {"남", "남서", "서", "북서", "북", "북동", "동", "남동"};

    /** One scan: the samples it wants, by chunk, and what they found. */
    private final class Scout {
        final CommandSender to;
        final World world;
        final int distance, step;
        final String from;
        final ChunkQueue queue;
        /** per direction: samples along the way, over the site, ahead of it: x, z -> {ground, water, surface} */
        final List<List<int[]>> route = new ArrayList<>(), site = new ArrayList<>(), ahead = new ArrayList<>();
        final Map<Long, int[]> sampled = new HashMap<>();
        final Map<Long, List<int[]>> byChunk = new HashMap<>();
        long lastNote;

        Scout(CommandSender to, World world, double cx, double cz, String from, int distance) {
            this.to = to;
            this.world = world;
            this.distance = distance;
            this.from = from;
            this.step = rules.scoutStep();
            this.queue = new ChunkQueue(world, rules.gate().most(), c -> {
                List<int[]> want = byChunk.remove(dev.stsv.economy.road.RoadJob.key(c.getX(), c.getZ()));
                if (want == null) return;
                for (int[] xz : want) sampled.put(dev.stsv.economy.road.RoadJob.key(xz[0], xz[1]), sampleColumn(world, xz[0], xz[1]));
            });
            Location spawn = new Location(world, cx, 0, cz);
            for (int d = 0; d < 8; d++) {
                double yaw = Math.toRadians(d * 45);
                double fx = -Math.sin(yaw), fz = Math.cos(yaw);
                List<int[]> r = new ArrayList<>(), si = new ArrayList<>(), ah = new ArrayList<>();
                for (int k = 0; k <= distance; k += step) r.add(new int[]{(int) Math.floor(spawn.getX() + fx * k), (int) Math.floor(spawn.getZ() + fz * k)});
                int ex = (int) Math.floor(spawn.getX() + fx * distance), ez = (int) Math.floor(spawn.getZ() + fz * distance);
                for (int i = -20; i <= 20; i += 10) for (int j = -20; j <= 20; j += 10) si.add(new int[]{ex + i, ez + j});
                for (int k = 16; k <= 64; k += 16) ah.add(new int[]{(int) Math.floor(ex + fx * k), (int) Math.floor(ez + fz * k)});
                route.add(r);
                site.add(si);
                ahead.add(ah);
                for (List<int[]> l : List.of(r, si, ah)) for (int[] xz : l) want(xz);
            }
            for (long k : byChunk.keySet()) queue.add(dev.stsv.economy.road.RoadJob.cx(k), dev.stsv.economy.road.RoadJob.cz(k));
        }

        void want(int[] xz) {
            byChunk.computeIfAbsent(dev.stsv.economy.road.RoadJob.key(xz[0] >> 4, xz[1] >> 4), k -> new ArrayList<>()).add(xz);
        }

        void tick() {
            queue.pump(LoadGate.now(rules.gate()).concurrent());   // the server busy: none, or one at a time
            long t = now();
            if (t - lastNote > 5000 && !queue.finished()) {
                lastNote = t;
                to.sendMessage(Lang.msg("dock.scout-progress", "done", queue.done(), "left", queue.left()));
            }
            if (queue.finished()) {
                scout = null;
                report();
            }
        }

        int[] at(int[] xz) {
            int[] s = sampled.get(dev.stsv.economy.road.RoadJob.key(xz[0], xz[1]));
            return s == null ? new int[]{0, 0, 0} : s;
        }

        void report() {
            record Row(int dir, RouteStats stats, int x, int z) {}
            List<Row> rows = new ArrayList<>();
            for (int d = 0; d < 8; d++) {
                List<int[]> r = route.get(d), si = site.get(d), ah = ahead.get(d);
                int[] h = new int[r.size()];
                boolean[] w = new boolean[r.size()];
                for (int i = 0; i < r.size(); i++) {
                    int[] s = at(r.get(i));
                    h[i] = s[0];
                    w[i] = s[1] == 1;
                }
                int[] sh = new int[si.size()];
                boolean[] sw = new boolean[si.size()];
                for (int i = 0; i < si.size(); i++) {
                    int[] s = at(si.get(i));
                    sh[i] = s[0];
                    sw[i] = s[1] == 1;
                }
                boolean[] aw = new boolean[ah.size()];
                for (int i = 0; i < ah.size(); i++) aw[i] = at(ah.get(i))[1] == 1;
                int[] end = r.getLast();
                rows.add(new Row(d, RouteStats.of(h, w, step, sh, sw, aw), end[0], end[1]));
            }
            rows.sort(Comparator.comparingDouble(r -> r.stats().score()));
            to.sendMessage(Lang.msg("dock.scout-head", "distance", distance, "from", from));
            int rank = 1;
            for (Row r : rows) {
                RouteStats st = r.stats();
                to.sendMessage(Lang.mm("dock.scout-line", "rank", rank++, "dir", DIRS[r.dir()], "x", r.x(), "z", r.z(),
                        "crossings", st.crossings(), "water", st.water(), "longest", st.longestWater(),
                        "steep", Math.round(st.steepShare() * 100), "climb", st.climb(), "site", st.siteRange(),
                        "kind", Lang.raw(st.siteWater() ? "dock.scout-site-water" : st.shore() ? "dock.scout-site-port" : "dock.scout-site-land")));
            }
            to.sendMessage(Lang.msg("dock.scout-foot"));
        }
    }

    /** A column's ground (ocean floor height map), whether its surface is water, and the surface's top. */
    public static int[] sampleColumn(World w, int x, int z) {
        int top = w.getHighestBlockYAt(x, z, HeightMap.WORLD_SURFACE);
        int floor = w.getHighestBlockYAt(x, z, HeightMap.OCEAN_FLOOR);
        Material m = w.getBlockAt(x, top, z).getType();
        boolean water = m == Material.WATER || m == Material.ICE || m == Material.KELP || m == Material.KELP_PLANT || m == Material.SEAGRASS
                || m == Material.TALL_SEAGRASS || m == Material.BUBBLE_COLUMN;
        int ground = water ? floor : w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (!water && spike(w, x, ground, z)) {
            int cx = x >> 4, cz = z >> 4;
            ground = besideSpike(x, z, ground, (bx, bz) -> {
                // only chunks already loaded: a road's sample never loads another chunk
                if (((bx >> 4) != cx || (bz >> 4) != cz) && !w.isChunkLoaded(bx >> 4, bz >> 4)) return Integer.MIN_VALUE;
                int g = w.getHighestBlockYAt(bx, bz, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                return spike(w, bx, g, bz) ? Integer.MIN_VALUE : g;
            });
        }
        return new int[]{ground, water ? 1 : 0, top};
    }

    /** Whether the column's top is an ice spike (packed ice in the ice spikes biome): not the ground a road follows. */
    private static boolean spike(World w, int x, int y, int z) {
        return w.getBlockAt(x, y, z).getType() == Material.PACKED_ICE && w.getBiome(x, y, z) == org.bukkit.block.Biome.ICE_SPIKES;
    }

    /** How far round an ice spike {@link #besideSpike} looks for the ground (a big spike's foot is about 7 across). */
    static final int SPIKE_REACH = 8;

    /**
     * The ground under an ice spike: the highest ground of the nearest ring of columns round it (out to
     * {@link #SPIKE_REACH}) that are not spikes (ground(x, z): their ground, MIN_VALUE for a spike or a column not read),
     * else the spike's own top as it was. Pure (unit-tested): a road over an ice spikes field follows the snow, not the
     * spikes (README "국도": they read as hills, and the road went up and down through them in a tunnel).
     */
    public static int besideSpike(int x, int z, int top, java.util.function.IntBinaryOperator ground) {
        for (int r = 1; r <= SPIKE_REACH; r++) {
            int best = Integer.MIN_VALUE;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    best = Math.max(best, ground.applyAsInt(x + dx, z + dz));
                }
            }
            if (best != Integer.MIN_VALUE) return Math.min(best, top);
        }
        return top;
    }

    private void scout(CommandSender s, String distanceText) {
        int distance;
        try {
            distance = Integer.parseInt(distanceText == null ? "" : distanceText.replace(",", ""));
        } catch (NumberFormatException e) {
            distance = -1;
        }
        if (distance < 500 || distance > 30000) {
            s.sendMessage(Lang.msg("dock.scout-usage"));
            return;
        }
        if (scout != null) {
            s.sendMessage(Lang.msg("dock.busy"));
            return;
        }
        World fallback = core.worlds() != null && core.worlds().buildWorld() != null ? core.worlds().buildWorld()
                : s instanceof Player p ? p.getWorld() : Bukkit.getWorlds().getFirst();
        // from the network's reference point (/관리자 국도 기준점), else the build world's spawn
        RoadOrigin.Use u = eco.roads() != null ? eco.roads().from(fallback)
                : new RoadOrigin.Use(fallback.getName(), fallback.getSpawnLocation().getX(), 0, fallback.getSpawnLocation().getZ(), false);
        World w = Bukkit.getWorld(u.world());
        if (w == null) w = fallback;
        String from = eco.roads() != null ? RoadModule.fromWords(u) : Lang.raw("road.from-spawn", "world", w.getName(), "x", (long) u.x(), "y", 0, "z", (long) u.z());
        scout = new Scout(s, w, u.x(), u.z(), from, distance);
        s.sendMessage(Lang.msg("dock.scout-start", "chunks", scout.queue.left(), "distance", distance, "from", from));
    }

    public Rules rules() {
        return rules;
    }
}
