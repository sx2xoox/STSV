package dev.stsv.economy.contract;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.economy.EconomyStore;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.core.vehicle.SemiSpec;
import dev.stsv.core.vehicle.VehicleModule;
import dev.stsv.core.vehicle.VehicleStore;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.dock.CargoTrip;
import dev.stsv.economy.dock.Dock;
import dev.stsv.economy.dock.DockBoost;
import dev.stsv.economy.dock.DockGoods;
import dev.stsv.economy.dock.DockModule;
import dev.stsv.economy.dock.TripHook;
import dev.stsv.economy.driver.DriverLane;
import dev.stsv.economy.driver.DriverModule;
import dev.stsv.economy.driver.DriverPath;
import dev.stsv.economy.road.RoadNetwork;
import dev.stsv.economy.road.RoadSection;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongUnaryOperator;

/**
 * 계약 (/계약, README "계약"; docs/plans/5세대_최종안.md 4.3 · 4.4): every economy day the terminal's board draws contracts of
 * three classes (냉장 10 · 금고 4 · 위험물 4); a player takes one at a time (3 a day); a load of theirs sealed for its dock in
 * a trailer of its class carries it (its trip: with their own goods and consigned ones, 위탁 운송); on its way its cargo
 * number falls (신선 by the minute, 안정 by the driving, 보안 at the checkpoints on the road); at the dock its class's goods,
 * up to 120% of the target, are paid at the contract price × what their number makes of it. Drivers (A · S) carry them
 * with numbers of their own. The precious-metal price, escorts, night runs and the vault streak's titles too.
 */
public final class ContractModule extends EcoModule {

    static final String BONUS = "contract_bonus", ESCORT = "contract_escort";
    /** message key prefixes completed at run time (contract.cp-state-wait ..., truck.group-cold ...) */
    static final String CP_STATE = "contract.cp-state-", GROUP = TruckModule.GROUP;

    private ContractSpec spec;
    private ContractStore store;
    private final Map<Long, Contract> contracts = new LinkedHashMap<>();
    /** the live side of contracts on their way (RUNNING, carried by their taker), by contract id */
    private final Map<Long, Run> runs = new HashMap<>();
    private int today;
    /** how many contracts each player took today (read once a day from the store, then counted here) */
    private final Map<UUID, Integer> takenToday = new HashMap<>();
    private double metal = 1;
    private long ticks;

    public ContractModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "economy-contracts";
    }

    @Override
    protected void start() {
        load();
        store = new ContractStore(core.db());
        store.init();
        for (Contract c : store.open()) contracts.put(c.id, c);
        today = eco.calendar().day();
        metal = Math.clamp(Double.parseDouble(eco.kv().get("contract.metal", String.valueOf(spec.metal().start()))), spec.metal().min(), spec.metal().max());
        if (eco.docks() != null) eco.docks().contractHook(new Hook());
        eco.calendar().onDaily((day, at) -> newDay(day));
        if (!store.drawn(today)) draw(today);
        every(1L, this::tick);
        admin();
        eco.onReset(() -> {
            takenToday.clear();
            for (Run r : runs.values()) r.props.remove();
            runs.clear();
            contracts.clear();
            store.reset();
        });
        eco.getLogger().info("계약 " + contracts.size() + "건 (귀금속 시세 " + pct(metal) + ")");
    }

    @Override
    public void reload() {
        load();
    }

    @Override
    protected void stop() {
        if (eco.docks() != null) eco.docks().contractHook(null);
        for (Run r : runs.values()) r.props.remove();
        for (Contract c : contracts.values()) if (c.status == Contract.Status.RUNNING) store.save(c);
    }

    private void load() {
        List<String> problems = new ArrayList<>();
        spec = ContractSpec.parse(eco.data("contracts.yml"), problems);
        problems.forEach(p -> eco.getLogger().warning("[contracts.yml] " + p));
    }

    public ContractSpec spec() {
        return spec;
    }

    /** The precious-metal price today (금고 계약). */
    public double metal() {
        return metal;
    }

    // ------------------------------------------------------------------------------------------
    // The day: the precious-metal price, the board
    // ------------------------------------------------------------------------------------------

    private void newDay(int day) {
        today = day;
        takenToday.clear();
        // the price follows the mining and steel companies' mean price since the last day turn (at most a step a day)
        double index = industryIndex();
        double before = Double.parseDouble(eco.kv().get("contract.metal.index", "0"));
        metal = ContractMath.nextMetal(spec.metal(), metal, ContractMath.change(before, index));
        eco.kv().set("contract.metal", String.format(Locale.ROOT, "%.4f", metal));
        eco.kv().set("contract.metal.index", String.format(Locale.ROOT, "%.4f", index));
        // yesterday's board goes: what nobody took expires
        for (Contract c : List.copyOf(contracts.values())) {
            if (!c.open() || c.day >= day) continue;
            c.status = Contract.Status.EXPIRED;
            c.ended = now();
            contracts.remove(c.id);
            store.save(c);
        }
        draw(day);
        eco.getLogger().info("[계약] " + day + "일차: 새 계약 게시판 · 귀금속 시세 " + pct(metal));
    }

    /** The mean price of the companies of the metal's industries now. */
    private double industryIndex() {
        if (eco.stocks() == null) return 0;
        double sum = 0;
        int n = 0;
        for (var c : eco.stocks().listed()) {
            if (!spec.metal().industries().contains(c.industry)) continue;
            sum += c.price;
            n++;
        }
        return n == 0 ? 0 : sum / n;
    }

    /** The day's board: each class's count of contracts, a random dock, target and wanted goods. */
    private void draw(int day) {
        if (eco.docks() == null) return;
        List<Dock> docks = new ArrayList<>(eco.docks().docks());
        if (docks.isEmpty()) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (String kind : ContractSpec.KINDS) {
            ContractSpec.Board b = spec.boards().get(kind);
            List<String> goods = goodsOf(kind);
            for (int i = 0; i < b.count(); i++) add(day, kind, docks.get(r.nextInt(docks.size())).name(), ContractMath.target(b, r.nextDouble()), goods, r);
        }
    }

    /** The dock goods of a class. */
    List<String> goodsOf(String kind) {
        List<String> out = new ArrayList<>();
        DockGoods g = eco.docks().goods();
        for (String id : g.finished()) if (kind.equals(ContractMath.classOf(spec, g, id))) out.add(id);
        return out;
    }

    private void add(int day, String kind, String dock, long target, List<String> goods, ThreadLocalRandom r) {
        List<String> wanted = new ArrayList<>();
        int n = 1 + r.nextInt(spec.wanted());
        List<String> pool = new ArrayList<>(goods);
        java.util.Collections.shuffle(pool, r);
        for (int i = 0; i < Math.min(n, pool.size()); i++) wanted.add(pool.get(i));
        Contract c = new Contract(0, day, kind, target, dock, spec.boards().get(kind).minutes(), wanted, Contract.Status.OPEN);
        store.add(c).thenAccept(saved -> sync(() -> contracts.put(saved.id, saved)));
    }

    // ------------------------------------------------------------------------------------------
    // Taking one
    // ------------------------------------------------------------------------------------------

    /** The contract a player holds now (TAKEN or RUNNING), or null. */
    public Contract held(UUID u) {
        for (Contract c : contracts.values()) if (c.held() && u.equals(c.taker)) return c;
        return null;
    }

    /** The contract on a trip (RUNNING), or null. */
    public Contract onTrip(long trip) {
        if (trip <= 0) return null;
        for (Contract c : contracts.values()) if (c.status == Contract.Status.RUNNING && c.trip == trip) return c;
        return null;
    }

    /** Takes a contract: null = taken, else why not (a message key). */
    String take(Player p, Contract c) {
        UUID u = p.getUniqueId();
        if (!c.open()) return "contract.why-gone";
        long holding = contracts.values().stream().filter(x -> x.held() && u.equals(x.taker)).count();
        if (holding >= spec.atOnce()) return "contract.why-one";
        if (takenToday(u) >= spec.perDay()) return "contract.why-day";
        takenToday.merge(u, 1, Integer::sum);
        c.status = Contract.Status.TAKEN;
        c.taker = u;
        c.takerName = p.getName();
        c.takenAt = now();
        c.deadline = c.takenAt + c.minutes * 60_000L;
        store.save(c);
        p.sendMessage(Lang.msg("contract.taken", "kind", className(c.kind), "target", man(c.target), "dock", c.dock, "time", minutes(c.minutes * 60_000L),
                "trailer", trailerWords(c.kind)));
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.0f);
        eco.getLogger().info("[계약] " + p.getName() + " 님이 #" + c.id + " (" + c.kind + " " + c.target + " → " + c.dock + ") 받음");
        return null;
    }

    private int takenToday(UUID u) {
        return takenToday.computeIfAbsent(u, k -> store.taken(k, today));
    }

    /** Gives a contract up: it is over (it still counts as one of the day's). */
    private void giveUp(Player p, Contract c) {
        Run r = runs.remove(c.id);
        if (r != null) r.props.remove();
        end(c, Contract.Status.CANCELLED);
        p.sendMessage(Lang.msg("contract.given-up"));
    }

    private void end(Contract c, Contract.Status s) {
        c.status = s;
        c.ended = now();
        contracts.remove(c.id);
        Run r = runs.remove(c.id);
        if (r != null) r.props.remove();
        store.save(c);
    }

    // ------------------------------------------------------------------------------------------
    // The board (/계약)
    // ------------------------------------------------------------------------------------------

    final class Board implements InventoryHolder {
        final List<Long> shown = new ArrayList<>();
        final dev.stsv.economy.util.Arm<Long> arm = new dev.stsv.economy.util.Arm<>();
        Inventory inventory;

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    static final int B_LIST = 36, B_MINE = 49, B_INFO = 45, B_CLOSE = 53;

    public void open(Player p) {
        Board b = new Board();
        Inventory inv = Bukkit.createInventory(b, 54, Lang.mm("contract.title"));
        b.inventory = inv;
        draw(p, b);
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.6f, 1.2f);
    }

    private void draw(Player p, Board b) {
        Inventory inv = b.inventory;
        inv.clear();
        b.shown.clear();
        int slot = 0;
        for (Contract c : contracts.values()) {
            if (!c.open() || slot >= B_LIST) continue;
            b.shown.add(c.id);
            inv.setItem(slot++, card(c, false));
        }
        for (int i = B_LIST; i < 54; i++) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
        ItemStack info = pane(Material.GOLD_NUGGET, Lang.raw("contract.info-title"));
        int done = takenToday(p.getUniqueId());
        info.editMeta(m -> m.lore(List.of(Lang.item("contract.info-metal", "pct", pct(metal)), Lang.item("contract.info-day", "done", done, "max", spec.perDay()),
                Lang.item("contract.info-how"), Lang.item("contract.info-apart"))));
        inv.setItem(B_INFO, info);
        Contract mine = held(p.getUniqueId());
        if (mine != null) {
            ItemStack card = card(mine, true);
            card.editMeta(m -> {
                List<Component> lore = new ArrayList<>(m.lore() == null ? List.of() : m.lore());
                lore.add(Lang.item("contract.give-up"));
                m.lore(lore);
            });
            inv.setItem(B_MINE, card);
        }
        inv.setItem(B_CLOSE, pane(Material.BARRIER, Lang.raw("dock.cancel")));
    }

    private ItemStack card(Contract c, boolean mine) {
        Material m = switch (c.kind) {
            case "cold" -> Material.BLUE_ICE;
            case "vault" -> Material.GOLD_BLOCK;
            default -> Material.ORANGE_CONCRETE;
        };
        ItemStack it = pane(m, Lang.raw("contract.card", "kind", className(c.kind), "target", man(c.target), "dock", c.dock));
        List<Component> lore = new ArrayList<>();
        lore.add(Lang.item("contract.card-goal", "kind", className(c.kind), "target", man(c.target)));
        long best = bestBonus(c);
        lore.add(best > 0 ? Lang.item("contract.card-price", "bonus", EconomyModule.format(best)) : Lang.item("contract.card-price-none"));
        lore.add(Lang.item("contract.card-risk", "pct", pct(spec.condition().poor())));
        lore.add(Lang.item("contract.card-time", "time", minutes(c.minutes * 60_000L)));
        lore.add(Lang.item("contract.card-trailer", "trailer", trailerWords(c.kind)));
        if (!c.wanted.isEmpty()) lore.add(Lang.item("contract.card-wanted", "goods", wantedWords(c), "pct", Math.round(spec.wantedBonus() * 100)));
        lore.add(Lang.item("contract.card-number", "number", numberName(c.kind)));
        if (mine) {
            lore.add(Lang.item(c.status == Contract.Status.RUNNING ? "contract.card-running" : "contract.card-held", "left", minutes(Math.max(0, c.deadline - now())),
                    "bar", CargoMeter.bar(c.kind, condition(c))));
        } else {
            lore.add(Lang.item("contract.card-take"));
        }
        it.editMeta(x -> x.lore(lore));
        return it;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Board b)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        int slot = e.getSlot();
        if (slot == B_CLOSE) {
            p.closeInventory();
            return;
        }
        if (slot == B_MINE) {
            Contract mine = held(p.getUniqueId());
            if (mine == null) return;
            if (b.arm.click(mine.id, now())) giveUp(p, mine);
            else p.sendMessage(Lang.msg("contract.give-up-again"));
            draw(p, b);
            return;
        }
        if (slot < b.shown.size()) {
            Contract c = contracts.get(b.shown.get(slot));
            String why = c == null ? "contract.why-gone" : take(p, c);
            if (why != null) {
                p.sendMessage(Lang.msg(why, "max", spec.perDay()));
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
            }
            draw(p, b);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Board) e.setCancelled(true);
    }

    // ------------------------------------------------------------------------------------------
    // The trip (TripHook): the contract goes with a sealed load, and pays at the dock
    // ------------------------------------------------------------------------------------------

    /** The trailer group a vehicle has now (its semi kind's), or null. */
    private String trailerGroup(long vehicle) {
        if (core.vehicles() == null) return null;
        String kind = core.vehicles().trailerOf(vehicle);
        if (kind == null) return null;
        var h = core.vehicles().hauled(vehicle);
        String item = h != null ? h.item() : null;
        if (item == null) {
            VehicleStore.Row row = core.vehicles().awayRow(vehicle);
            item = row == null ? null : row.item();
        }
        if (item == null) return null;
        for (SemiSpec.Kind k : core.vehicles().trailerKinds(item)) if (k.id().equals(kind)) return k.group();
        return null;
    }

    private final class Hook implements TripHook {
        @Override
        public void sealed(CargoTrip old, CargoTrip now) {
            Contract on = old == null ? null : onTrip(old.id());
            if (on != null) {   // sealed again with more in it: the contract carries on with the new trip
                on.trip = now.id();
                store.save(on);
                return;
            }
            Contract c = held(now.owner());
            if (c == null || c.status != Contract.Status.TAKEN) return;
            Player p = Bukkit.getPlayer(now.owner());
            if (!c.dock.equalsIgnoreCase(now.dock())) {
                // (only said to someone hauling with that contract's trailer: any other load is plainly not it)
                if (p != null && spec.cls(c.kind).trailer().equals(trailerGroup(now.vehicle()))) p.sendMessage(Lang.msg("contract.other-dock", "dock", c.dock));
                return;
            }
            String want = spec.cls(c.kind).trailer();
            if (!want.equals(trailerGroup(now.vehicle()))) {
                if (p != null) p.sendMessage(Lang.msg("contract.wrong-trailer", "trailer", trailerWords(c.kind)));
                return;
            }
            if (now() > c.deadline) return;
            attach(c, now, p);
        }

        @Override
        public long sold(CargoTrip t, long paid, long dockPay, LongUnaryOperator share, String who) {
            Contract c = onTrip(t.id());
            return c == null ? 0 : ContractModule.this.sold(c, t, share);
        }

        @Override
        public void ended(CargoTrip t, CargoTrip.Status how) {
            Contract c = onTrip(t.id());
            if (c == null) return;
            // the load changed or the trip was called off: the contract waits for another load (its time runs on)
            Run r = runs.remove(c.id);
            if (r != null) r.props.remove();
            c.status = Contract.Status.TAKEN;
            c.trip = c.vehicle = 0;
            c.condition = Math.min(1, r != null ? r.meter.value() : c.condition);
            c.driver = false;
            c.checkpoints = "";
            store.save(c);
            Player p = c.taker == null ? null : Bukkit.getPlayer(c.taker);
            if (p != null) p.sendMessage(Lang.msg("contract.detached"));
        }

        @Override
        public List<Component> saleLore(CargoTrip t) {
            return List.of();   // (its own card)
        }

        @Override
        public ItemStack card(CargoTrip t) {
            Contract c = onTrip(t.id());
            return c == null ? null : saleCard(c, t);
        }

        @Override
        public List<Component> lore(CargoTrip t) {
            Contract c = onTrip(t.id());
            if (c == null) return List.of();
            List<Component> out = new ArrayList<>();
            out.add(Lang.item("contract.trip-line", "kind", className(c.kind), "target", man(c.target), "bar", CargoMeter.bar(c.kind, condition(c)),
                    "left", minutes(Math.max(0, c.deadline - now()))));
            if ("vault".equals(c.kind)) {
                int i = 1;
                for (Contract.Checkpoint cp : c.checkpoints()) out.add(Lang.item("contract.trip-cp", "n", i++, "along", Math.round(cp.along()),
                        "state", Lang.raw(CP_STATE + cp.state().name().toLowerCase(Locale.ROOT))));
                if (c.night) out.add(Lang.item("contract.trip-night", "pct", Math.round(spec.night().bonus() * 100)));
            }
            return out;
        }
    }

    /** A contract goes with a load sealed for its dock: on its way now (its number, its checkpoints). */
    private void attach(Contract c, CargoTrip t, Player p) {
        c.status = Contract.Status.RUNNING;
        c.trip = t.id();
        c.vehicle = t.vehicle();
        c.condition = 1;
        c.metal = metal;
        Dock term = eco.docks().terminal(t.terminal());
        World w = term == null ? null : Bukkit.getWorld(term.world());
        c.night = "vault".equals(c.kind) && w != null && spec.night().at(w.getTime());
        if ("vault".equals(c.kind)) {
            Run r = run(c);
            int n = ContractMath.checkpoints(spec.security(), c.id, c.night);
            double[] at = r.lane == null ? new double[0] : ContractMath.place(spec.security(), c.id, n, r.roadFrom, r.roadTo);
            List<Contract.Checkpoint> cps = new ArrayList<>();
            for (int i = 0; i < at.length; i++) cps.add(new Contract.Checkpoint(at[i], ContractMath.inspects(spec.security(), c.id, i), Contract.Cp.WAIT));
            c.checkpoints(cps);
        }
        store.save(c);
        runs.remove(c.id);
        if (p != null) {
            p.sendMessage(Lang.msg("contract.attached", "kind", className(c.kind), "dock", c.dock, "number", numberName(c.kind)));
            if ("vault".equals(c.kind)) p.sendMessage(Lang.msg("contract.checkpoints", "count", c.checkpoints().size(),
                    "night", c.night ? Lang.raw("contract.night-on", "pct", Math.round(spec.night().bonus() * 100)) : ""));
        }
        eco.getLogger().info("[계약] #" + c.id + " 이(가) 운송 #" + t.id() + " (#" + t.vehicle() + ") 과 함께 출발" + (c.night ? " (밤)" : ""));
    }

    /** A driver took the load of a trip: its contract's number is the driver's (A · S). */
    public void driverTook(long trip, DriverModule.Hauler d) {
        Contract c = onTrip(trip);
        if (c == null) return;
        boolean has = false;
        double strength = 0;
        String trait = switch (c.kind) {
            case "cold" -> "cold";
            case "vault" -> "vault";
            default -> "hazard";
        };
        for (var pick : d.traits()) {
            if (!pick.id().equals(trait)) continue;
            has = true;
            strength = Math.max(strength, pick.weak() ? 0.5 : 1);
        }
        double n = ContractMath.driverNumber(spec.drivers(), c.kind, d.care(), "vault".equals(c.kind) && has && strength >= 1);
        if (has && "cold".equals(c.kind)) n = ContractMath.cut(n, spec.drivers().coldCut() * strength);
        if (has && "hazard".equals(c.kind)) n = ContractMath.cut(n, spec.drivers().hazardCut() * strength);
        c.driver = true;
        c.condition = n;
        Run r = runs.remove(c.id);
        if (r != null) r.props.remove();
        store.save(c);
    }

    /** Whether a driver of this grade may take a trip's load (a contract on it: A · S only). */
    public boolean driverMay(long trip, String grade) {
        return onTrip(trip) == null || spec.drivers().grades().contains(grade);
    }

    /** The number now: its run's meter while it goes, else what was kept. */
    double condition(Contract c) {
        Run r = runs.get(c.id);
        return r != null ? r.meter.value() : c.condition;
    }

    /** What a contract on a trip would come to sold now (no escorts counted): {its goods' dock value, the settlement}. */
    private Object[] preview(Contract c, CargoTrip t) {
        DockGoods goods = eco.docks().goods();
        Map<String, DockBoost.Hit> hits = t.hits();
        double ratio = t.ratio() > 0 ? t.ratio() : goods.ratio();
        double value = 0, base = 0, wanted = 0;
        for (Map.Entry<String, Integer> e : CargoTrip.lines(t.manifest()).entrySet()) {
            if (!c.kind.equals(ContractMath.classOf(spec, goods, e.getKey()))) continue;
            double v = goods.unit(e.getKey(), ratio) * hits.getOrDefault(e.getKey(), DockBoost.Hit.NONE).factor() * e.getValue();
            value += v;
            base += goods.unit(e.getKey(), 1.0) * e.getValue();
            if (c.wanted.contains(e.getKey())) wanted += v;
        }
        var character = eco.roads() == null ? null : eco.roads().characterOf(c.dock);
        boolean hard = character != null && "hard".equals(character.id);
        double factor = ContractMath.priceFactor(c.kind, spec, c.metal, hard, c.night, 0, ContractMath.wantedMet(spec, c.target, Math.round(wanted)));
        boolean late = now() > c.deadline;
        ContractMath.Settle s = late ? new ContractMath.Settle(ContractMath.Outcome.MISSED, Math.round(value), 0, 0)
                : ContractMath.settle(spec, c.target, Math.round(value), Math.round(base), factor, condition(c));
        return new Object[]{Math.round(value), s, late};
    }

    /** The most a contract adds to the dock's price (its target filled, its cargo whole, nothing else counted). */
    private long bestBonus(Contract c) {
        var character = eco.roads() == null ? null : eco.roads().characterOf(c.dock);
        boolean hard = character != null && "hard".equals(character.id);
        double factor = ContractMath.priceFactor(c.kind, spec, c.status == Contract.Status.RUNNING ? c.metal : metal, hard, false, 0, false);
        return ContractMath.settle(spec, c.target, c.target, c.target, factor, 1.0).delta();
    }

    /**
     * The contract corner of the terminal's inspection menu (the 하역 and the 계약 seen in one place, each in its own
     * card): the player's contract against this load at the dock chosen (null: none yet), lines: the load priced there;
     * no contract but a contract trailer on the vehicle: the way to the board; else null (a plain load: nothing of it).
     */
    public ItemStack inspectCard(Player p, long vehicle, String dock, List<DockGoods.Line> lines) {
        Contract c = held(p.getUniqueId());
        String group = trailerGroup(vehicle);
        if (c == null || c.status != Contract.Status.TAKEN) {
            if (group == null || "general".equals(group)) return null;
            ItemStack it = pane(Material.FILLED_MAP, Lang.raw("contract.inspect-board"));
            it.editMeta(m -> m.lore(List.of(Lang.item("contract.inspect-board-lore", "trailer", trailerWords(group)), Lang.item("contract.inspect-open"))));
            return it;
        }
        DockGoods goods = eco.docks().goods();
        double value = 0;
        for (DockGoods.Line l : lines) if (c.kind.equals(ContractMath.classOf(spec, goods, l.id()))) value += l.total();
        long worth = Math.round(value);
        ItemStack it = pane(Material.WRITABLE_BOOK, Lang.raw("contract.sale-title", "kind", className(c.kind)));
        List<Component> lore = new ArrayList<>();
        boolean late = now() > c.deadline;
        if (late) lore.add(Lang.item("contract.sale-late"));
        else if (!spec.cls(c.kind).trailer().equals(group)) lore.add(Lang.item("contract.inspect-trailer", "trailer", trailerWords(c.kind)));
        else if (dock == null || !c.dock.equalsIgnoreCase(dock)) lore.add(Lang.item("contract.inspect-dock", "dock", c.dock));
        else lore.add(Lang.item(worth >= c.target ? "contract.inspect-ready" : "contract.inspect-short"));
        lore.add(Lang.item(worth >= c.target ? "contract.sale-goods-ok" : "contract.sale-goods-short", "value", EconomyModule.format(worth),
                "target", EconomyModule.format(c.target)));
        if (!late) lore.add(Lang.item("contract.sale-left", "left", minutes(Math.max(0, c.deadline - now()))));
        lore.add(Lang.item("contract.inspect-open"));
        it.editMeta(m -> m.lore(lore));
        return it;
    }

    /** The contract's own card in the dock's sale menu: its goods against its target, its cargo, what it adds sold now. */
    private ItemStack saleCard(Contract c, CargoTrip t) {
        Object[] pv = preview(c, t);
        long value = (Long) pv[0];
        ContractMath.Settle s = (ContractMath.Settle) pv[1];
        boolean late = (Boolean) pv[2];
        ItemStack it = pane(Material.WRITABLE_BOOK, Lang.raw("contract.sale-title", "kind", className(c.kind)));
        List<Component> lore = new ArrayList<>();
        lore.add(Lang.item(value >= c.target ? "contract.sale-goods-ok" : "contract.sale-goods-short", "value", EconomyModule.format(value),
                "target", EconomyModule.format(c.target)));
        lore.add(Lang.item("contract.sale-cargo", "bar", CargoMeter.bar(c.kind, condition(c))));
        if (!late) lore.add(Lang.item("contract.sale-left", "left", minutes(Math.max(0, c.deadline - now()))));
        String key = late ? "contract.sale-late" : switch (s.outcome()) {
            case DONE -> s.delta() < 0 ? "contract.sale-loss" : "contract.sale-bonus";
            case MISSED -> "contract.sale-missed";
            case FAILED -> "contract.sale-failed";
        };
        lore.add(Lang.item(key, "amount", EconomyModule.format(Math.abs(s.delta()))));
        lore.add(Lang.item("contract.sale-apart"));
        it.editMeta(m -> m.lore(lore));
        return it;
    }

    /** A sale of a trip with a contract on it: the contract settled (its goods' bonus or cut), streaks, escorts. */
    private long sold(Contract c, CargoTrip t, LongUnaryOperator share) {
        DockGoods goods = eco.docks().goods();
        Map<String, DockBoost.Hit> hits = t.hits();
        double ratio = t.ratio() > 0 ? t.ratio() : goods.ratio();
        double value = 0, base = 0, wanted = 0;
        for (Map.Entry<String, Integer> e : CargoTrip.lines(t.manifest()).entrySet()) {
            if (!c.kind.equals(ContractMath.classOf(spec, goods, e.getKey()))) continue;
            DockBoost.Hit hit = hits.getOrDefault(e.getKey(), DockBoost.Hit.NONE);
            double v = goods.unit(e.getKey(), ratio) * hit.factor() * e.getValue();
            value += v;
            base += goods.unit(e.getKey(), 1.0) * e.getValue();
            if (c.wanted.contains(e.getKey())) wanted += v;
        }
        double cond = condition(c);
        c.condition = cond;
        Run run = runs.get(c.id);
        List<UUID> escorts = run == null || !"vault".equals(c.kind) ? List.of() : escortsOf(c, run);
        var character = eco.roads() == null ? null : eco.roads().characterOf(c.dock);
        boolean hard = character != null && "hard".equals(character.id);
        boolean late = now() > c.deadline;
        double factor = ContractMath.priceFactor(c.kind, spec, c.metal, hard, c.night, escorts.size(), ContractMath.wantedMet(spec, c.target, Math.round(wanted)));
        ContractMath.Settle s = late ? new ContractMath.Settle(ContractMath.Outcome.MISSED, Math.round(value), 0, 0)
                : ContractMath.settle(spec, c.target, Math.round(value), Math.round(base), factor, cond);
        long delta = share.applyAsLong(Math.abs(s.delta())) * Long.signum(s.delta());
        c.escorts = escorts.size();
        c.delta = delta;
        Contract.Status status = late ? Contract.Status.EXPIRED : switch (s.outcome()) {
            case DONE -> Contract.Status.DONE;
            case MISSED -> Contract.Status.MISSED;
            case FAILED -> Contract.Status.FAILED;
        };
        end(c, status);
        if (delta > 0) core.economy().move(null, t.owner(), delta, EconomyStore.Kind.FAUCET, BONUS, "계약 #" + c.id + " " + c.kind + " → " + c.dock);
        // escorts: the server pays each a share of the contract price (a few a day each)
        if (s.outcome() == ContractMath.Outcome.DONE && !late) payEscorts(c, escorts, s.pay());
        if ("vault".equals(c.kind)) streak(c, s.outcome() == ContractMath.Outcome.DONE && !late && cond >= 1 - 1e-9);
        tell(c, s, late, cond, delta, Math.round(value));
        eco.getLogger().info("[계약] #" + c.id + " " + status + ": " + c.kind + " 값 " + Math.round(value) + " / 목표 " + c.target + ", 숫자 "
                + pct(cond) + ", 배수 " + String.format(Locale.ROOT, "%.3f", factor) + ", 웃돈 " + delta + (escorts.isEmpty() ? "" : ", 호송 " + escorts.size()));
        return delta < 0 ? -delta : 0;
    }

    private void tell(Contract c, ContractMath.Settle s, boolean late, double cond, long delta, long value) {
        if (c.taker == null) return;
        String key = late ? "contract.done-late" : switch (s.outcome()) {
            case DONE -> delta < 0 ? "contract.done-loss" : "contract.done";
            case MISSED -> "contract.done-missed";
            case FAILED -> "contract.done-failed";
        };
        String text = Lang.raw(key, "kind", className(c.kind), "bar", CargoMeter.bar(c.kind, cond), "amount", EconomyModule.format(Math.abs(delta)),
                "target", man(c.target), "value", EconomyModule.format(value), "total", EconomyModule.format(value + Math.max(0, delta)));
        Player p = Bukkit.getPlayer(c.taker);
        if (p != null) p.sendMessage(Text.msg(text));
        else eco.digest().tell(c.taker, "contract", text);
    }

    private void payEscorts(Contract c, List<UUID> escorts, long contractPay) {
        for (UUID u : escorts) {
            String key = "contract.escort." + today + "." + u;
            int paidToday = (int) eco.kv().getLong(key, 0);
            long pay = ContractMath.escortPay(spec.escort(), contractPay, paidToday);
            if (pay <= 0) continue;
            eco.kv().set(key, paidToday + 1);
            core.economy().move(null, u, pay, EconomyStore.Kind.FAUCET, ESCORT, "계약 #" + c.id + " 호송");
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.sendMessage(Lang.msg("contract.escort-paid", "player", c.takerName == null ? "?" : c.takerName, "amount", EconomyModule.format(pay)));
        }
    }

    /** The vault streak: flawless deliveries in a row; titles at 10 · 30 · 100 (achievements read the best). */
    private void streak(Contract c, boolean flawless) {
        String key = "contract.streak." + c.taker, best = "contract.streak.best." + c.taker;
        long n = flawless ? eco.kv().getLong(key, 0) + 1 : 0;
        eco.kv().set(key, n);
        if (n > eco.kv().getLong(best, 0)) eco.kv().set(best, n);
        String title = spec.streak().get((int) n);
        Player p = Bukkit.getPlayer(c.taker);
        if (flawless && p != null) p.sendMessage(Lang.msg("contract.streak", "n", n));
        if (title != null && p != null) p.sendMessage(Lang.msg("contract.streak-title", "n", n));
    }

    /** A player's best vault streak (업적: economy:vault_streak). */
    public long bestStreak(UUID u) {
        return eco.kv().getLong("contract.streak.best." + u, 0);
    }

    private List<UUID> escortsOf(Contract c, Run r) {
        Player owner = c.taker == null ? null : Bukkit.getPlayer(c.taker);
        String ip = owner == null ? "" : dev.stsv.economy.consign.ConsignModule.ipHash(owner);
        List<UUID> out = new ArrayList<>();
        for (UUID u : ContractMath.escorts(r.near, r.samples, spec.escort())) {
            Player e = Bukkit.getPlayer(u);
            if (e != null && !ip.isEmpty() && ip.equals(dev.stsv.economy.consign.ConsignModule.ipHash(e))) continue;   // same address
            out.add(u);
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // On its way (the taker driving it): the number, the checkpoints, escorts
    // ------------------------------------------------------------------------------------------

    /** A loss cut from a driver in the taker's 조수석 (DriverModule#coCut), 0 = none. */
    private double coCut(Contract c, String kind) {
        return eco.drivers() == null ? 0 : eco.drivers().coCut(c.vehicle, kind);
    }

    /** The live side of a contract on its way. */
    private final class Run {
        final CargoMeter meter;
        DriverLane lane;
        double roadFrom, roadTo, along = Double.NaN, side;
        boolean offRoad;
        /** the checkpoint being done: its index (-1: none), its phase and since when (ms) */
        int cp = -1;
        Phase phase = Phase.NONE;
        long phaseAt;
        /** the cargo check being taken by the 금고 전문 in the 조수석 (the taker stays at the wheel) */
        boolean byCo;
        /** escorts: samples taken while it was driven, and per player how many found them near */
        int samples;
        final Map<UUID, Integer> near = new HashMap<>();
        final Props props = new Props();

        Run(double condition) {
            meter = new CargoMeter(condition);
        }
    }

    enum Phase { NONE, WALK, DOOR, OPEN, CLOSE }

    private Run run(Contract c) {
        Run r = runs.get(c.id);
        if (r != null) return r;
        r = new Run(c.condition);
        DriverPath path = path(c);
        if (path != null && !Double.isNaN(path.roadFrom())) {
            r.lane = DriverLane.of(path, false);
            r.roadFrom = path.roadFrom();
            r.roadTo = path.roadTo();
        }
        runs.put(c.id, r);
        return r;
    }

    /** The way from the trip's terminal along the road built to the contract's dock (as the drivers drive it). */
    private DriverPath path(Contract c) {
        CargoTrip t = eco.docks().sealedTrip(c.vehicle);
        Dock dock = eco.docks().dock(c.dock), term = t == null ? null : eco.docks().terminal(t.terminal());
        if (dock == null || term == null) return null;
        double[] start = DockModule.bayCentre(term), end = dock.centre();
        RoadNetwork.Road best = null;
        double bestD = Double.MAX_VALUE;
        if (eco.roads() != null) {
            for (RoadNetwork.Road road : eco.roads().builtRoads(dock.world())) {
                if (!road.dock().equalsIgnoreCase(dock.name()) || road.points().isEmpty()) continue;
                double[] a = road.points().getFirst();
                double d = Math.hypot(a[0] - start[0], a[1] - start[2]);
                if (d < bestD) {
                    bestD = d;
                    best = road;
                }
            }
        }
        double[] ys = null;
        if (best != null && best.halves() != null) {
            ys = new double[best.halves().length];
            for (int i = 0; i < ys.length; i++) ys[i] = RoadSection.top(best.halves()[i]);
        }
        return DriverPath.of(start, best == null ? null : best.points(), ys, end);
    }

    private void tick() {
        ticks++;
        long now = now();
        for (Contract c : List.copyOf(contracts.values())) {
            if (c.status == Contract.Status.TAKEN && now > c.deadline) {
                end(c, Contract.Status.EXPIRED);
                Player p = c.taker == null ? null : Bukkit.getPlayer(c.taker);
                if (p != null) p.sendMessage(Lang.msg("contract.expired", "kind", className(c.kind)));
                continue;
            }
            if (c.status != Contract.Status.RUNNING || c.driver) continue;
            if (core.vehicles() != null && core.vehicles().isAway(c.vehicle)) continue;   // a driver has it (its number is theirs)
            Run r = run(c);
            VehicleModule.Motion m = core.vehicles() == null ? null : core.vehicles().motion(c.vehicle);
            try {
                switch (c.kind) {
                    case "cold" -> {
                        if (ticks % 20 == 0) {
                            double biome = m == null ? 1 : CargoMeter.biome(spec.fresh(), m.world().getBiome((int) Math.floor(m.x()), (int) Math.floor(m.y()),
                                    (int) Math.floor(m.z())).getKey().getKey());
                            // (냉장 전문 in the taker's 조수석: a share off every loss)
                            r.meter.fresh(spec.fresh(), 1, m != null && Math.abs(m.speed()) > 0.5, biome, coCut(c, "cold"));
                        }
                    }
                    case "hazard" -> {
                        if (m != null) {
                            double lost = r.meter.stable(spec.stable(), m.speed(), m.bumped(), m.onGround(), m.y(), coCut(c, "hazard"));
                            if (lost > 0 && m.driver() != null) {
                                Player d = Bukkit.getPlayer(m.driver());
                                if (d != null) d.playSound(d.getLocation(), Sound.BLOCK_BREWING_STAND_BREW, 0.7f, 0.6f);
                            }
                        }
                    }
                    default -> vault(c, r, m);
                }
            } catch (RuntimeException ex) {
                eco.getLogger().log(java.util.logging.Level.WARNING, "[계약] #" + c.id + " 짐 살피기 실패", ex);
            }
            if (ticks % 20 == 0 && m != null && m.driver() != null) {
                Player d = Bukkit.getPlayer(m.driver());
                if (d != null) d.sendActionBar(Text.mm(bar(c, r)));
            }
            if (ticks % 600 == 0) {
                c.condition = r.meter.value();
                store.save(c);
            }
        }
    }

    /** The actionbar: the number, and for a vault run what the next checkpoint wants. */
    private String bar(Contract c, Run r) {
        String b = CargoMeter.bar(c.kind, r.meter.value());
        if (!"vault".equals(c.kind)) return "<white>" + b;
        List<Contract.Checkpoint> cps = c.checkpoints();
        int next = -1;
        for (int i = 0; i < cps.size(); i++) if (cps.get(i).state() == Contract.Cp.WAIT) {
            next = i;
            break;
        }
        String what = switch (r.phase) {
            case WALK -> Lang.raw("contract.bar-walk");
            case DOOR -> Lang.raw("contract.bar-door");
            case OPEN -> Lang.raw("contract.bar-open");
            case CLOSE -> Lang.raw("contract.bar-close");
            default -> next < 0 ? "" : Double.isNaN(r.along) ? Lang.raw("contract.bar-next-far") : nextHint(cps.get(next), r);
        };
        return "<white>" + b + " <gray>" + what;
    }

    /** What the next checkpoint wants, said plainly as it comes up: how far, then where to stop, then why a stop doesn't count. */
    private String nextHint(Contract.Checkpoint cp, Run r) {
        ContractSpec.Security s = spec.security();
        double ahead = cp.along() - r.along;
        if (ahead > 40) return Lang.raw("contract.bar-next", "far", Math.round(ahead));
        if (r.along > cp.along() + s.boxAhead()) return Lang.raw("contract.bar-back");          // over the line: back up a little
        if (r.side > s.boxSide()) return Lang.raw("contract.bar-lane");                         // beside the lane: into it
        if (ahead > s.boxLength()) return Lang.raw("contract.bar-near", "far", Math.round(ahead - s.boxLength() / 2));
        return Lang.raw("contract.bar-stop");                                                    // in the box: stop
    }

    /** A vault run: off the road, the checkpoints, the escorts. */
    private void vault(Contract c, Run r, VehicleModule.Motion m) {
        ContractSpec.Security s = spec.security();
        if (m == null || r.lane == null) {
            r.props.remove();
            return;
        }
        r.along = r.lane.nearest(m.x(), m.z(), r.along);
        double[] on = r.lane.point(r.along);
        double side = Math.hypot(m.x() - on[0], m.z() - on[1]);
        r.side = side;
        Player taker = c.taker == null ? null : Bukkit.getPlayer(c.taker);
        if (!r.offRoad && side > s.offRoadBlocks()) {
            r.offRoad = true;
            r.meter.hit(s.offRoad());
            if (taker != null) taker.sendMessage(Lang.msg("contract.off-road", "pct", Math.round(s.offRoad() * 100)));
        }
        List<Contract.Checkpoint> cps = new ArrayList<>(c.checkpoints());
        int i = -1;
        for (int k = 0; k < cps.size(); k++) if (cps.get(k).state() == Contract.Cp.WAIT) {
            i = k;
            break;
        }
        if (ticks % 20 == 0) escorts(c, r, m);
        if (i < 0) {
            r.props.remove();
            return;
        }
        Contract.Checkpoint cp = cps.get(i);
        boolean still = Math.abs(m.speed()) < 0.05, inBox = ContractMath.inBox(s, r.along, side, cp.along());
        long now = now();
        switch (r.phase) {
            case NONE -> {
                if (r.along > cp.along() + s.skipAfter()) {   // driven well past without stopping (a short overrun can still back up)
                    cps.set(i, cp.with(Contract.Cp.SKIPPED));
                    r.meter.hit(s.skip());
                    if (taker != null) taker.sendMessage(Lang.msg("contract.cp-skipped", "pct", Math.round(s.skip() * 100)));
                } else if (inBox && still) {
                    r.cp = i;
                    r.phase = Phase.WALK;
                    r.phaseAt = now;
                    if (taker != null) taker.sendMessage(Lang.msg("contract.cp-walk", "seconds", Math.round(s.walkSeconds())));
                }
            }
            case WALK -> {
                if (!still) {
                    if (inBox) {
                        r.phaseAt = now;   // moved: the officer starts again
                        if (ticks % 20 == 0 && taker != null) HudModule.flash(taker, Lang.mm("contract.cp-again"));
                    } else left(c, r, cps, i, taker);
                } else if (now - r.phaseAt >= s.walkSeconds() * 1000) {
                    String co = cp.inspect() && eco.drivers() != null ? eco.drivers().coInspector(c.vehicle) : null;
                    if (co != null) {   // 금고 전문 beside them: the door opened and shut for them, they wait at the wheel
                        r.phase = Phase.OPEN;
                        r.phaseAt = now;
                        r.byCo = true;
                        if (taker != null) taker.sendMessage(Lang.msg("contract.cp-co-check", "name", co));
                    } else if (cp.inspect()) {
                        r.phase = Phase.DOOR;
                        r.phaseAt = now;
                        if (taker != null) taker.sendMessage(Lang.msg("contract.cp-door"));
                    } else passed(c, r, cps, i, taker, m);
                }
            }
            case DOOR, OPEN, CLOSE -> {
                if (!still && !inBox) left(c, r, cps, i, taker);
                else if (r.byCo && r.phase == Phase.OPEN && now - r.phaseAt >= s.doorSeconds() * 1000) {
                    passed(c, r, cps, i, taker, m);
                } else if (r.phase == Phase.OPEN && now - r.phaseAt >= s.doorSeconds() * 1000) {
                    r.phase = Phase.CLOSE;
                    if (taker != null) taker.sendMessage(Lang.msg("contract.cp-close"));
                }
            }
        }
        if (!cps.equals(c.checkpoints())) c.checkpoints(cps);
        if (ticks % 10 == 0) r.props.show(c, r, cps, i, m, s);
        else r.props.walk(r, m, s);
    }

    private void left(Contract c, Run r, List<Contract.Checkpoint> cps, int i, Player taker) {
        r.byCo = false;
        cps.set(i, cps.get(i).with(Contract.Cp.LEFT));
        r.meter.hit(spec.security().leave());
        r.phase = Phase.NONE;
        r.cp = -1;
        if (taker != null) taker.sendMessage(Lang.msg("contract.cp-left", "pct", Math.round(spec.security().leave() * 100)));
    }

    private void passed(Contract c, Run r, List<Contract.Checkpoint> cps, int i, Player taker, VehicleModule.Motion m) {
        r.byCo = false;
        cps.set(i, cps.get(i).with(Contract.Cp.PASSED));
        r.phase = Phase.NONE;
        r.cp = -1;
        if (taker != null) taker.sendMessage(Lang.msg("contract.cp-passed"));
        m.world().playSound(new Location(m.world(), m.x(), m.y(), m.z()), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.4f);
        m.world().playSound(new Location(m.world(), m.x(), m.y(), m.z()), Sound.BLOCK_WOODEN_TRAPDOOR_OPEN, 0.7f, 0.8f);   // the barrier lifts
    }

    /** Every second while the vault truck is driven: who drives a vehicle of theirs near it (호송). */
    private void escorts(Contract c, Run r, VehicleModule.Motion m) {
        if (Math.abs(m.speed()) < 0.5) return;
        r.samples++;
        double r2 = spec.escort().radius() * spec.escort().radius();
        for (Player p : m.world().getPlayers()) {
            if (p.getUniqueId().equals(c.taker) || p.getLocation().distanceSquared(new Location(m.world(), m.x(), m.y(), m.z())) > r2) continue;
            if (core.vehicles().drivenBy(p) == null) continue;
            r.near.merge(p.getUniqueId(), 1, Integer::sum);
        }
    }

    /** The taker's right-click on their truck's trailer by its rear doors: the cargo check's door (open, then close). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDoor(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Long id = e.getRightClicked().getPersistentDataContainer().get(VehicleModule.PART, PersistentDataType.LONG);
        if (id == null) return;
        for (Contract c : contracts.values()) {
            if (c.vehicle != id || c.status != Contract.Status.RUNNING || !e.getPlayer().getUniqueId().equals(c.taker)) continue;
            Run r = runs.get(c.id);
            if (r == null || (r.phase != Phase.DOOR && r.phase != Phase.CLOSE)) return;
            double[] rear = core.vehicles().trailerRear(c.vehicle);
            Location at = e.getPlayer().getLocation();
            if (rear == null || Math.hypot(at.getX() - rear[0], at.getZ() - rear[2]) > 3.5) {
                HudModule.flash(e.getPlayer(), Lang.mm("contract.cp-door-where"));
                return;
            }
            e.setCancelled(true);
            if (r.phase == Phase.DOOR) {
                r.phase = Phase.OPEN;
                r.phaseAt = now();
                e.getPlayer().sendMessage(Lang.msg("contract.cp-open", "seconds", Math.round(spec.security().doorSeconds())));
                at.getWorld().playSound(at, Sound.BLOCK_IRON_DOOR_OPEN, 0.8f, 0.8f);
            } else {
                List<Contract.Checkpoint> cps = new ArrayList<>(c.checkpoints());
                at.getWorld().playSound(at, Sound.BLOCK_IRON_DOOR_CLOSE, 0.8f, 0.8f);
                VehicleModule.Motion m = core.vehicles().motion(c.vehicle);
                if (r.cp >= 0 && r.cp < cps.size() && m != null) {
                    passed(c, r, cps, r.cp, e.getPlayer(), m);
                    c.checkpoints(cps);
                }
            }
            return;
        }
    }

    // ------------------------------------------------------------------------------------------
    // The checkpoint's props: a barrier, cones, a stop line, an officer (only with someone near)
    // ------------------------------------------------------------------------------------------

    private final class Props {
        final List<Entity> shown = new ArrayList<>();
        Mannequin officer;
        int at = -1;

        void remove() {
            for (Entity e : shown) if (e.isValid()) e.remove();
            shown.clear();
            if (officer != null && officer.isValid()) officer.remove();
            officer = null;
            at = -1;
        }

        /** Shows the next checkpoint's props while anyone is near it (and only then). */
        void show(Contract c, Run r, List<Contract.Checkpoint> cps, int i, VehicleModule.Motion m, ContractSpec.Security s) {
            double[] p = r.lane.point(cps.get(i).along());
            World w = m.world();
            boolean near = false;
            for (Player pl : w.getPlayers()) if (Math.hypot(pl.getLocation().getX() - p[0], pl.getLocation().getZ() - p[1]) < s.show()) near = true;
            if (!near || !w.isChunkLoaded((int) Math.floor(p[0]) >> 4, (int) Math.floor(p[1]) >> 4)) {
                remove();
                return;
            }
            if (at == i && !shown.isEmpty() && shown.stream().allMatch(Entity::isValid)) return;
            remove();
            at = i;
            float yaw = r.lane.yaw(cps.get(i).along());
            double y = ground(w, p[0], p[1], m.y());
            double[] f = {-Math.sin(Math.toRadians(yaw)), Math.cos(Math.toRadians(yaw))}, right = {-f[1], f[0]};
            // the stop line across the lane, the barrier arm beside it (raised), two cones before it
            shown.add(block(w, p[0], y + 0.01, p[1], yaw, Material.WHITE_CONCRETE, 3.4f, 0.05f, 0.3f));
            double bx = p[0] + right[0] * 2.6 + f[0] * 0.6, bz = p[1] + right[1] * 2.6 + f[1] * 0.6;
            shown.add(block(w, bx, y, bz, yaw, Material.POLISHED_ANDESITE, 0.4f, 1.1f, 0.4f));
            shown.add(block(w, bx, y + 1.1, bz, yaw, Material.RED_CONCRETE, 3.6f, 0.15f, 0.15f));
            for (double back : new double[]{4, 9}) {
                double cx = p[0] + right[0] * 2.4 - f[0] * back, cz = p[1] + right[1] * 2.4 - f[1] * back;
                shown.add(block(w, cx, y, cz, yaw, Material.ORANGE_TERRACOTTA, 0.3f, 0.55f, 0.3f));
            }
            officer = mannequin(new Location(w, bx + f[0] * 1.2, y, bz + f[1] * 1.2, yaw + 180, 0), s.skin());
        }

        /** The officer walks round the truck while it is being checked. */
        void walk(Run r, VehicleModule.Motion m, ContractSpec.Security s) {
            if (officer == null || !officer.isValid() || r.phase != Phase.WALK) return;
            double t = Math.clamp((now() - r.phaseAt) / (s.walkSeconds() * 1000), 0, 1);
            double yaw = Math.toRadians(m.yaw());
            double[] f = {-Math.sin(yaw), Math.cos(yaw)}, right = {-f[1], f[0]};
            // a loop round the rig: down its right side, round the trailer's rear, up its left side, round its front
            double len = 16, wide = 2.4, perim = 2 * (len + 2 * wide), d = t * perim, along, across;
            if (d < len) {
                along = 3 - d;
                across = wide;
            } else if (d < len + 2 * wide) {
                along = 3 - len;
                across = wide - (d - len);
            } else if (d < 2 * len + 2 * wide) {
                along = 3 - len + (d - len - 2 * wide);
                across = -wide;
            } else {
                along = 3;
                across = -wide + (d - 2 * len - 2 * wide);
            }
            double x = m.x() + f[0] * along + right[0] * across, z = m.z() + f[1] * along + right[1] * across;
            officer.teleport(new Location(m.world(), x, ground(m.world(), x, z, m.y()), z, (float) Math.toDegrees(Math.atan2(-f[0], f[1])), 0));
        }
    }

    private static double ground(World w, double x, double z, double near) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int y = (int) Math.floor(near) + 3; y > (int) Math.floor(near) - 6; y--) {
            if (w.getBlockAt(bx, y, bz).getType().isSolid()) return y + 1;
        }
        return near;
    }

    private BlockDisplay block(World w, double x, double y, double z, float yaw, Material m, float sx, float sy, float sz) {
        return w.spawn(new Location(w, x, y, z, yaw, 0), BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(m.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(-sx / 2, 0, -sz / 2), new Quaternionf(), new Vector3f(sx, sy, sz), new Quaternionf()));
        });
    }

    private Mannequin mannequin(Location at, String skin) {
        return at.getWorld().spawn(at, Mannequin.class, x -> {
            x.setPersistent(false);
            x.setInvulnerable(true);
            x.setGravity(false);
            x.setSilent(true);
            x.setImmovable(true);
            x.setCollidable(false);
            x.setRemoveWhenFarAway(false);
            x.customName(Text.mm(Lang.raw("contract.officer")));
            x.setCustomNameVisible(true);
            if (skin == null) return;
            try {
                x.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile().name("stsv_officer")
                        .skinPatch(sp -> sp.body(net.kyori.adventure.key.Key.key(skin.trim()))
                                .model(org.bukkit.profile.PlayerTextures.SkinModel.CLASSIC)).build());
            } catch (RuntimeException e) {
                eco.getLogger().warning("[contracts.yml] security.skin 이 잘못됨: " + skin);
            }
        });
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 계약 목록 | 생성 <분류> | 삭제 <id> | 시세 <값>
    // ------------------------------------------------------------------------------------------

    private void admin() {
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "계약", "목록 | 생성 <분류> | 삭제 <번호> | 시세 <값>",
                "계약 게시판: 열린 · 진행 중인 계약 / 그 분류(냉장 · 금고 · 위험물) 계약 하나 더 / 계약 하나 지우기 / 귀금속 시세 (0.85 ~ 1.30)",
                this::adminCommand, (s, a) -> a.length == 1 ? List.of("목록", "생성", "삭제", "시세")
                        : a.length == 2 && a[0].equals("생성") ? List.of("냉장", "금고", "위험물")
                        : a.length == 2 && a[0].equals("삭제") ? contracts.keySet().stream().map(String::valueOf).toList()
                        : a.length == 2 && a[0].equals("시세") ? List.of("1.0", "1.15") : List.of());
    }

    static String kindOf(String word) {
        return switch (word) {
            case "냉장", "cold" -> "cold";
            case "금고", "vault" -> "vault";
            case "위험물", "hazard" -> "hazard";
            default -> null;
        };
    }

    private void adminCommand(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "목록" : a[0];
        switch (sub) {
            case "목록" -> {
                s.sendMessage(Lang.msg("contract.admin-head", "metal", pct(metal), "count", contracts.size()));
                for (Contract c : contracts.values()) s.sendMessage(Lang.msg("contract.admin-line", "id", c.id, "kind", className(c.kind), "target", man(c.target),
                        "dock", c.dock, "status", c.status.name(), "taker", c.takerName == null ? "-" : c.takerName, "bar", CargoMeter.bar(c.kind, condition(c))));
            }
            case "생성" -> {
                String kind = a.length > 1 ? kindOf(a[1]) : null;
                List<Dock> docks = eco.docks() == null ? List.of() : new ArrayList<>(eco.docks().docks());
                if (kind == null || docks.isEmpty()) {
                    s.sendMessage(Lang.msg("contract.admin-usage"));
                    return;
                }
                ThreadLocalRandom r = ThreadLocalRandom.current();
                add(today, kind, docks.get(r.nextInt(docks.size())).name(), ContractMath.target(spec.boards().get(kind), r.nextDouble()), goodsOf(kind), r);
                s.sendMessage(Lang.msg("contract.admin-made", "kind", className(kind)));
            }
            case "삭제" -> {
                Contract c = null;
                try {
                    c = a.length > 1 ? contracts.get(Long.parseLong(a[1])) : null;
                } catch (NumberFormatException ignored) {
                    // not a number
                }
                if (c == null) {
                    s.sendMessage(Lang.msg("contract.admin-none"));
                    return;
                }
                end(c, Contract.Status.CANCELLED);
                s.sendMessage(Lang.msg("contract.admin-deleted", "id", c.id));
            }
            case "시세" -> {
                double v;
                try {
                    v = a.length > 1 ? Double.parseDouble(a[1]) : Double.NaN;
                } catch (NumberFormatException e) {
                    v = Double.NaN;
                }
                if (!(v >= spec.metal().min() && v <= spec.metal().max())) {
                    s.sendMessage(Lang.msg("contract.admin-metal-range", "min", spec.metal().min(), "max", spec.metal().max()));
                    return;
                }
                metal = v;
                eco.kv().set("contract.metal", String.format(Locale.ROOT, "%.4f", metal));
                s.sendMessage(Lang.msg("contract.admin-metal", "pct", pct(metal)));
            }
            default -> s.sendMessage(Lang.msg("contract.admin-usage"));
        }
    }

    // ------------------------------------------------------------------------------------------
    // Text
    // ------------------------------------------------------------------------------------------

    String className(String kind) {
        ContractSpec.GoodsClass c = spec.cls(kind);
        return c == null ? kind : c.name();
    }

    static String numberName(String kind) {
        return switch (kind) {
            case "cold" -> Lang.raw("contract.number-fresh");
            case "vault" -> Lang.raw("contract.number-secure");
            default -> Lang.raw("contract.number-stable");
        };
    }

    static String trailerWords(String kind) {
        return Lang.raw(TruckModule.TRAILER + kind);
    }

    private String wantedWords(Contract c) {
        List<String> out = new ArrayList<>();
        for (String id : c.wanted) out.add(Items.mmName(id));
        return String.join(", ", out);
    }

    static String pct(double f) {
        return Math.round(f * 100) + "%";
    }

    static String man(long g) {
        if (g < 10000) return String.format("%,d", g);
        double m = g / 10000.0;
        return (Math.abs(m - Math.rint(m)) < 0.05 ? String.valueOf(Math.round(m)) : String.format(Locale.ROOT, "%.1f", m)) + "만";
    }

    static String minutes(long ms) {
        long m = Math.max(1, Math.round(ms / 60000.0));
        return m >= 60 ? m / 60 + "시간" + (m % 60 == 0 ? "" : " " + m % 60 + "분") : m + "분";
    }

    private static ItemStack pane(Material m, String name) {
        ItemStack s = new ItemStack(m);
        s.editMeta(meta -> {
            meta.itemName(Text.item(name));
            meta.setMaxStackSize(1);
        });
        return s;
    }

    /** Every open contract (for tests and the admin). */
    public List<Contract> all() {
        return List.copyOf(contracts.values());
    }

    /** For /관리자: whose name. */
    static String who(UUID u) {
        return u == null ? "-" : Players.accountName(u);
    }
}
