package dev.stsv.economy.consign;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.economy.EconomyStore;
import dev.stsv.core.gui.menu.MenuHandler;
import dev.stsv.core.gui.menu.MenuSpec;
import dev.stsv.core.gui.menu.MenuView;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.core.vehicle.Hauled;
import dev.stsv.core.vehicle.VehicleSpec;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.dock.CargoTrip;
import dev.stsv.economy.dock.Dock;
import dev.stsv.economy.dock.DockGoods;
import dev.stsv.economy.dock.DockModule;
import dev.stsv.economy.dock.TripHook;
import dev.stsv.economy.driver.DriverModule;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongUnaryOperator;

/**
 * 위탁 운송 and 서버 화물 (/화물, README; docs/plans/5세대_최종안.md 2 · 3장).
 *
 * <ul>
 *   <li><b>위탁 운송</b>: goods the docks buy left at a terminal's 화물 창고 (2만 ~ 60만 at base price), held in escrow
 *       (stsv_eco_consign) with how they may go ([수동] by hand only, [자동] a driver too with a minimum 받는 비율), a fee
 *       (0 ~ 100% of the sale) and a dock (any, or one). Someone with a 4th/5th-generation vehicle standing in a terminal's
 *       bay takes them: they go into its bed and the load is sealed at once with them in it (their own goods may ride
 *       along). Sold at the dock (by hand, or by a driver: DockModule#settleAway), the consigned part of the sale goes to the
 *       owner less the fee, the fee to the hauler (both x the driver's share when a driver sold it). Not delivered in 3 hours
 *       (or the trip voided, cancelled): the goods come back out of the bed to the board. Untaken in 24 hours, or cancelled:
 *       back to the owner's mailbox.</li>
 *   <li><b>서버 화물</b>: four jobs a day (at the economy's day turn), terminal to dock, 운임 5만 ~ 10만 by distance; one a
 *       player a day; the server's 화물 상자 ride in the sealed bed and go on delivery, which pays the fare (x the driver's share).</li>
 * </ul>
 */
public final class ConsignModule extends EcoModule {

    public static final String BOARD = "economy:freight", SETUP = "economy:consign";
    /** Where messages about consignments go when their owner is away (자리 비운 사이). */
    public static final String DIGEST = "consign";
    /** The ledger reasons (money); goods only: consign_in, consign_return (the log). */
    static final String PAY = "consign_pay", FEE = "consign_fee", FREIGHT_PAY = "freight_pay";
    /** On a 화물 상자: the freight job it belongs to. */
    static final NamespacedKey JOB = new NamespacedKey("economy", "freight_job");

    /** consign.yml */
    public record Spec(long minBase, long maxBase, long openMillis, long deadlineMillis, int defaultMin, int defaultFee, int count, long fareMin,
                       long fareMax, String crate, double crateWeight, int crates, List<String> cargo, double speed) {

        static Spec parse(ConfigurationSection c) {
            List<String> cargo = c.getStringList("freight.cargo");
            return new Spec(c.getLong("consign.min-base", 20000), c.getLong("consign.max-base", 600000),
                    Math.round(c.getDouble("consign.open-hours", 24) * 3_600_000L), Math.round(c.getDouble("consign.deadline-hours", 3) * 3_600_000L),
                    Math.clamp(c.getInt("consign.default-min-ratio", 80), 0, 300), Math.clamp(c.getInt("consign.default-fee", 10), 0, 100),
                    Math.max(0, c.getInt("freight.count", 4)), c.getLong("freight.fare-min", 50000), c.getLong("freight.fare-max", 100000),
                    c.getString("freight.crate", "economy:freight_crate"), c.getDouble("freight.crate-weight", 25), Math.clamp(c.getInt("freight.crates", 12), 1, 64),
                    cargo.isEmpty() ? List.of("화물") : List.copyOf(cargo), Math.max(1, c.getDouble("estimate-speed", 9)));
        }
    }

    private Spec spec;
    private ConsignStore store;
    private final Map<Long, Consignment> consigns = new LinkedHashMap<>();
    private final Map<Long, FreightJob> freight = new LinkedHashMap<>();
    /** who took a freight job today (one a day) */
    private final Set<UUID> takers = new HashSet<>();
    private int today;
    /** vehicles with a take on its way (the row taken, the goods going in, the seal stored) */
    private final Set<Long> pending = new HashSet<>();
    /** consignments and jobs an admin took off: when their goods are out of the bed, they end instead of going back */
    private final Set<Long> dropConsign = new HashSet<>(), dropFreight = new HashSet<>();
    /** each player's 화물 맡기기 settings while they fill them in */
    private final Map<UUID, Setup> setups = new HashMap<>();

    public ConsignModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "economy-consign";
    }

    @Override
    protected void start() {
        load();
        store = new ConsignStore(core.db());
        store.init();
        for (Consignment c : store.open()) consigns.put(c.id, c);
        for (FreightJob f : store.openFreight()) freight.put(f.id, f);
        today = eco.calendar().day();
        takers.addAll(store.takers(today));
        eco.docks().hook(new Hook());
        every(400L, this::tick);   // every 20 s
        eco.calendar().onDaily((day, start) -> newDay(day));
        if (store.day(today).isEmpty()) generate(today, spec.count(), 0);
        admin();
        eco.onReset(() -> {
            consigns.clear();
            freight.clear();
            takers.clear();
            pending.clear();
            store.reset();
        });
        eco.getLogger().info("위탁 " + consigns.size() + "건, 서버 화물 " + freight.size() + "건");
    }

    @Override
    public void reload() {
        load();
    }

    @Override
    protected void stop() {
        if (eco.docks() != null) eco.docks().hook(null);
    }

    private void load() {
        spec = Spec.parse(eco.data("consign.yml"));
    }

    public Spec spec() {
        return spec;
    }

    /** A 화물 상자's weight (consign.yml freight.crate-weight), or -1 when the item is not one. */
    public double crateWeight(String itemId) {
        return spec != null && spec.crate().equals(itemId) ? spec.crateWeight() : -1;
    }

    // ------------------------------------------------------------------------------------------
    // Goods as stacks
    // ------------------------------------------------------------------------------------------

    static ItemStack[] stacks(byte[] bytes) {
        try {
            return ItemStack.deserializeItemsFromBytes(bytes);
        } catch (RuntimeException e) {
            return new ItemStack[0];
        }
    }

    static byte[] bytes(List<ItemStack> stacks) {
        return ItemStack.serializeItemsAsBytes(stacks);
    }

    /** These stacks put into a bed (merged onto like stacks, then empty slots), or null when they do not all fit. */
    static ItemStack[] fit(ItemStack[] bed, List<ItemStack> add) {
        ItemStack[] out = bed.clone();
        for (ItemStack in : add) {
            if (in == null || in.isEmpty()) continue;
            int left = in.getAmount();
            for (int i = 0; i < out.length && left > 0; i++) {
                ItemStack s = out[i];
                if (s == null || !s.isSimilar(in)) continue;
                int room = s.getMaxStackSize() - s.getAmount();
                if (room <= 0) continue;
                int n = Math.min(room, left);
                ItemStack grown = s.clone();
                grown.setAmount(s.getAmount() + n);
                out[i] = grown;
                left -= n;
            }
            for (int i = 0; i < out.length && left > 0; i++) {
                if (out[i] != null && !out[i].isEmpty()) continue;
                int n = Math.min(in.getMaxStackSize(), left);
                ItemStack put = in.clone();
                put.setAmount(n);
                out[i] = put;
                left -= n;
            }
            if (left > 0) return null;
        }
        return out;
    }

    /** These stacks taken out of a bed (from like stacks, as many as there are), what was missing in missing[0]. */
    static ItemStack[] takeOut(ItemStack[] bed, List<ItemStack> goods, int[] missing) {
        ItemStack[] out = bed.clone();
        int miss = 0;
        for (ItemStack g : goods) {
            if (g == null || g.isEmpty()) continue;
            int left = g.getAmount();
            for (int i = out.length - 1; i >= 0 && left > 0; i--) {
                ItemStack s = out[i];
                if (s == null || !s.isSimilar(g)) continue;
                int n = Math.min(s.getAmount(), left);
                if (n == s.getAmount()) out[i] = null;
                else {
                    ItemStack less = s.clone();
                    less.setAmount(s.getAmount() - n);
                    out[i] = less;
                }
                left -= n;
            }
            miss += left;
        }
        if (missing != null && missing.length > 0) missing[0] = miss;
        return out;
    }

    private ItemStack[] crates(long job) {
        ItemStack it = Items.create(spec.crate(), spec.crates()).orElse(null);
        if (it == null) return new ItemStack[0];
        it.editMeta(m -> m.getPersistentDataContainer().set(JOB, PersistentDataType.LONG, job));
        return new ItemStack[]{it};
    }

    private static boolean crateOf(ItemStack it, long job) {
        if (it == null || it.isEmpty() || !it.hasItemMeta()) return false;
        Long j = it.getPersistentDataContainer().get(JOB, PersistentDataType.LONG);
        return j != null && j == job;
    }

    /** A hash of a player's address now (never the address itself), or "". */
    public static String ipHash(Player p) {
        if (p == null || p.getAddress() == null || p.getAddress().getAddress() == null) return "";
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(("stsv-consign:" + p.getAddress().getAddress().getHostAddress()).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return "";
        }
    }

    // ------------------------------------------------------------------------------------------
    // Text
    // ------------------------------------------------------------------------------------------

    /** 240000 -> "24만", 25000 -> "2.5만", 9000 -> "9,000". */
    static String man(long g) {
        if (g < 10000) return String.format("%,d", g);
        double m = g / 10000.0;
        return (Math.abs(m - Math.rint(m)) < 0.05 ? String.valueOf(Math.round(m)) : String.format(java.util.Locale.ROOT, "%.1f", m)) + "만";
    }

    static String minutes(long ms) {
        long m = Math.max(1, Math.round(ms / 60000.0));
        return m >= 60 ? m / 60 + "시간" + (m % 60 == 0 ? "" : " " + m % 60 + "분") : m + "분";
    }

    private static String g(long amount) {
        return String.format("%,d", amount);
    }

    private String modeWords(Consignment c) {
        return c.auto() ? Lang.raw("consign.mode-auto-tag", "min", c.minRatio) : Lang.raw("consign.mode-manual-tag");
    }

    private String dockWords(String dock) {
        return dock == null ? Lang.raw("consign.dock-any") : Lang.raw("consign.dock-one", "dock", dock);
    }

    // ------------------------------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------------------------------

    public List<Consignment> consignments() {
        return List.copyOf(consigns.values());
    }

    public List<FreightJob> jobs() {
        return List.copyOf(freight.values());
    }

    private List<Consignment> on(long trip) {
        List<Consignment> out = new ArrayList<>();
        if (trip <= 0) return out;
        for (Consignment c : consigns.values()) if (c.status == Consignment.Status.TAKEN && c.trip == trip) out.add(c);
        return out;
    }

    private List<FreightJob> jobsOn(long trip) {
        List<FreightJob> out = new ArrayList<>();
        if (trip <= 0) return out;
        for (FreightJob f : freight.values()) if (f.status == FreightJob.Status.TAKEN && f.trip == trip) out.add(f);
        return out;
    }

    /**
     * Why a driver may not take a trip with consigned goods (a message key), or null: [수동] goods only go by hand, [자동]
     * ones only with a driver whose 받는 비율 meets their owner's minimum.
     */
    public String driverRefusal(CargoTrip t, double ratio) {
        for (Consignment c : on(t.id())) {
            if (!c.auto()) return "driver.why-consign-manual";
            if (!ConsignMath.meets(ratio, c.minRatio)) return "driver.why-consign-ratio";
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------
    // The docks' side (TripHook)
    // ------------------------------------------------------------------------------------------

    private final class Hook implements TripHook {
        @Override
        public boolean attached(CargoTrip t) {
            return !on(t.id()).isEmpty() || !jobsOn(t.id()).isEmpty();
        }

        @Override
        public long sold(CargoTrip t, long paid, long dockPay, LongUnaryOperator share, String who) {
            return ConsignModule.this.sold(t, paid, dockPay, share, who);
        }

        @Override
        public long fare(CargoTrip t) {
            long sum = 0;
            for (FreightJob f : jobsOn(t.id())) sum += Math.max(0, f.fare);
            return sum;
        }

        @Override
        public int crates(CargoTrip t) {
            return jobsOn(t.id()).size();
        }

        @Override
        public void ended(CargoTrip t, CargoTrip.Status how) {
            for (Consignment c : on(t.id())) rescue(c);
            for (FreightJob f : jobsOn(t.id())) rescue(f);
        }

        @Override
        public Component hold(long vehicle) {
            if (pending.contains(vehicle)) return Lang.mm("consign.held");
            for (Consignment c : consigns.values()) if (c.status == Consignment.Status.TAKEN && c.vehicle == vehicle) return Lang.mm("consign.held");
            for (FreightJob f : freight.values()) if (f.status == FreightJob.Status.TAKEN && f.vehicle == vehicle) return Lang.mm("consign.held");
            return null;
        }

        @Override
        public List<Component> lore(CargoTrip t) {
            List<Component> out = new ArrayList<>();
            for (Consignment c : on(t.id())) out.add(Lang.item("consign.sale-line", "goods", c.summary, "owner", c.ownerName, "fee", c.fee));
            for (FreightJob f : jobsOn(t.id())) out.add(Lang.item("consign.sale-freight", "cargo", f.cargo, "fare", g(f.fare)));
            return out;
        }
    }

    /** A trip sold: each consignment's part to its owner and the fee to the hauler, each job's fare; the consigned total back. */
    private long sold(CargoTrip t, long paid, long dockPay, LongUnaryOperator share, String who) {
        List<Consignment> cs = on(t.id());
        List<FreightJob> fs = jobsOn(t.id());
        List<ConsignMath.Part> parts = new ArrayList<>();
        for (Consignment c : cs) parts.add(new ConsignMath.Part(c.id, eco.docks().promised(t, stacks(c.items)), c.fee));
        ConsignMath.TripSplit sp = ConsignMath.trip(paid, dockPay, t.total(), parts, share);
        long cut = 0;
        UUID carrier = t.owner();
        for (int i = 0; i < cs.size(); i++) {
            Consignment c = cs.get(i);
            ConsignMath.Split s = sp.parts().get(i);
            cut += s.gross();
            String note = t.dock() + " #" + c.id + " (" + who + "): " + c.summary;
            if (s.owner() > 0) core.economy().move(null, c.owner, s.owner(), EconomyStore.Kind.FAUCET, PAY, note);
            if (s.carrier() > 0) core.economy().move(null, carrier, s.carrier(), EconomyStore.Kind.FAUCET, FEE, note);
            c.status = Consignment.Status.DONE;
            c.paid = s.gross();
            store.save(c);
            consigns.remove(c.id);
            eco.getLogger().info("[위탁] #" + c.id + " " + t.dock() + " 에서 팔림 (" + who + "): " + s.gross() + " G → 주인 " + c.ownerName + " " + s.owner()
                    + ", 운송 " + Players.accountName(carrier) + " " + s.carrier());
            eco.digest().tell(c.owner, DIGEST, Lang.raw("consign.sold-owner", "goods", c.summary, "dock", t.dock(), "amount", EconomyModule.format(s.owner())));
            eco.digest().tell(carrier, DIGEST, Lang.raw("consign.sold-carrier", "goods", c.summary, "owner", c.ownerName, "amount", EconomyModule.format(s.carrier())));
        }
        for (FreightJob f : fs) {
            long fare = Math.max(0, share.applyAsLong(f.fare));
            if (fare > 0) core.economy().move(null, carrier, fare, EconomyStore.Kind.FAUCET, FREIGHT_PAY, t.dock() + " 서버 화물 #" + f.id + " (" + who + "): " + f.cargo);
            f.status = FreightJob.Status.DONE;
            f.paid = fare;
            store.save(f);
            freight.remove(f.id);
            long job = f.id;
            core.vehicles().rewriteBed(t.vehicle(), -1, bed -> {   // the 화물 상자 are delivered: gone from the bed
                ItemStack[] out = bed.clone();
                for (int i = 0; i < out.length; i++) if (crateOf(out[i], job)) out[i] = null;
                return out;
            });
            eco.getLogger().info("[서버 화물] #" + f.id + " " + t.dock() + " 도착 (" + who + "): 운임 " + fare + " G → " + Players.accountName(carrier));
            eco.digest().tell(carrier, DIGEST, Lang.raw("consign.freight-paid", "cargo", f.cargo, "dock", t.dock(), "amount", EconomyModule.format(fare)));
        }
        return cut;
    }

    // ------------------------------------------------------------------------------------------
    // Taking back out of a bed (a trip ended unsold, too late, an admin)
    // ------------------------------------------------------------------------------------------

    /** Whether a trip is still carrying this (sealed, its id). */
    private boolean carried(long vehicle, long trip) {
        CargoTrip t = eco.docks().trip(vehicle);
        return t != null && trip > 0 && t.id() == trip;
    }

    /**
     * The consigned goods come out of the bed (shown or away; else later): back on the board, or to their owner's
     * mailbox when their 24 hours are up. false = not now (the vehicle is neither shown nor away, or a take is on its way).
     */
    private boolean rescue(Consignment c) {
        if (c.status != Consignment.Status.TAKEN) return true;
        if (pending.contains(c.vehicle) || eco.docks().sealingNow(c.vehicle) || carried(c.vehicle, c.trip)) return false;
        List<ItemStack> goods = Arrays.asList(stacks(c.items));
        int[] missing = new int[1];
        // its bed not in reach now (neither shown nor away): later, the bed staying shut meanwhile (TripHook#hold)
        if (c.vehicle > 0 && !core.vehicles().rewriteBed(c.vehicle, -1, bed -> takeOut(bed, goods, missing))) return false;
        if (missing[0] > 0) eco.getLogger().warning("[위탁] #" + c.id + ": 짐칸에서 " + missing[0] + "개를 찾지 못함 (#" + c.vehicle + ")");
        UUID carrier = c.carrier;
        c.carrier = null;
        c.takenAt = 0;
        c.trip = 0;
        c.vehicle = 0;
        boolean late = now() - c.created >= spec.openMillis() || dropConsign.remove(c.id);
        store.unlink(ConsignStore.CONSIGN, c.id);
        if (late) giveBack(c, "consign.returned-late");
        else {
            c.status = Consignment.Status.OPEN;
            store.save(c);
            eco.getLogger().info("[위탁] #" + c.id + " 창고로 돌아옴 (운송 " + Players.accountName(carrier) + ")");
            eco.digest().tell(c.owner, DIGEST, Lang.raw("consign.back-to-board", "goods", c.summary));
        }
        if (carrier != null) eco.digest().tell(carrier, DIGEST, Lang.raw("consign.carrier-lost", "goods", c.summary));
        return true;
    }

    private boolean rescue(FreightJob f) {
        if (f.status != FreightJob.Status.TAKEN) return true;
        if (pending.contains(f.vehicle) || eco.docks().sealingNow(f.vehicle) || carried(f.vehicle, f.trip)) return false;
        long job = f.id;
        if (f.vehicle > 0 && !core.vehicles().rewriteBed(f.vehicle, -1, bed -> {
            ItemStack[] out = bed.clone();
            for (int i = 0; i < out.length; i++) if (crateOf(out[i], job)) out[i] = null;
            return out;
        })) return false;
        UUID carrier = f.carrier;
        f.carrier = null;
        f.takenAt = 0;
        f.trip = 0;
        f.vehicle = 0;
        // the carrier keeps today's take used; the job goes back on the board for someone else (its day only)
        f.status = f.day == today && !dropFreight.remove(f.id) ? FreightJob.Status.OPEN : FreightJob.Status.EXPIRED;
        store.save(f);
        store.unlink(ConsignStore.FREIGHT, f.id);
        if (f.status != FreightJob.Status.OPEN) freight.remove(f.id);
        eco.getLogger().info("[서버 화물] #" + f.id + " 돌아옴 (" + Players.accountName(carrier) + "): " + f.status);
        if (carrier != null) eco.digest().tell(carrier, DIGEST, Lang.raw("consign.freight-lost", "cargo", f.cargo));
        return true;
    }

    /** A consignment's goods back to its owner (the mailbox), the consignment over. */
    private void giveBack(Consignment c, String why) {
        c.status = Consignment.Status.RETURNED;
        store.save(c);
        consigns.remove(c.id);
        for (ItemStack it : stacks(c.items)) if (it != null && !it.isEmpty()) eco.mail().deliver(c.owner, it, "consign");
        eco.getLogger().info("[위탁] #" + c.id + " consign_return → " + c.ownerName + " (" + why + "): " + c.summary);
        eco.digest().tell(c.owner, DIGEST, Lang.raw(why, "goods", c.summary));
    }

    // ------------------------------------------------------------------------------------------
    // The clock
    // ------------------------------------------------------------------------------------------

    private void tick() {
        if (core.vehicles() == null) return;
        long now = now();
        for (Consignment c : List.copyOf(consigns.values())) {
            switch (c.status) {
                case OPEN -> {
                    if (now - c.created < spec.openMillis()) continue;
                    c.status = Consignment.Status.RETURNED;   // nobody takes it meanwhile
                    store.close(c.id, Consignment.Status.RETURNED).whenComplete((ok, err) -> sync(() -> {
                        c.status = Consignment.Status.OPEN;
                        if (Boolean.TRUE.equals(ok)) giveBack(c, "consign.returned-late");
                        else if (err == null) consigns.remove(c.id);   // not OPEN in the database any more: read again at next start
                    }));
                }
                case TAKEN -> late(c.vehicle, c.trip, c.takenAt, () -> rescue(c));
                default -> { }
            }
        }
        for (FreightJob f : List.copyOf(freight.values())) {
            if (f.status == FreightJob.Status.TAKEN) late(f.vehicle, f.trip, f.takenAt, () -> rescue(f));
        }
    }

    /**
     * A taken thing: past its 3 hours (and not out with a driver), its trip is voided (the hook takes it back out); its trip
     * gone some other way, it is taken back out now.
     */
    private void late(long vehicle, long trip, long takenAt, Runnable rescue) {
        if (pending.contains(vehicle) || eco.docks().sealingNow(vehicle)) return;
        boolean over = now() - takenAt >= spec.deadlineMillis();
        if (carried(vehicle, trip)) {
            if (!over || core.vehicles().isAway(vehicle)) return;   // a driver is on the way with it: it counts
            eco.docks().voidSealed(vehicle, trip, "consign.voided-late", "위탁 · 서버 화물 기한 지남");
            if (!carried(vehicle, trip)) rescue.run();
            return;
        }
        rescue.run();
    }

    // ------------------------------------------------------------------------------------------
    // 서버 화물: four a day
    // ------------------------------------------------------------------------------------------

    private void newDay(int day) {
        today = day;
        takers.clear();
        takers.addAll(store.takers(day));
        for (FreightJob f : List.copyOf(freight.values())) {
            if (f.status != FreightJob.Status.OPEN || f.day >= day) continue;
            f.status = FreightJob.Status.EXPIRED;
            store.save(f);
            freight.remove(f.id);
        }
        if (store.day(day).isEmpty()) generate(day, spec.count(), 0);
    }

    /** Draws this many jobs for a day (salt: another draw of the same day) and stores them. */
    void generate(int day, int count, int salt) {
        List<ConsignMath.Place> ts = new ArrayList<>(), ds = new ArrayList<>();
        for (Dock t : eco.docks().terminals()) {
            double[] c = DockModule.bayCentre(t);
            ts.add(new ConsignMath.Place(t.name(), t.world(), c[0], c[2]));
        }
        for (Dock d : eco.docks().docks()) {
            double[] c = d.centre();
            ds.add(new ConsignMath.Place(d.name(), d.world(), c[0], c[2]));
        }
        List<ConsignMath.Job> jobs = ConsignMath.freight(day + 100_000 * salt, ts, ds, spec.cargo(), count, spec.fareMin(), spec.fareMax(),
                eco.docks().minDistance());
        if (jobs.isEmpty()) {
            eco.getLogger().info("[서버 화물] " + day + "일차: 터미널 · 하역장이 없어 화물이 없음");
            return;
        }
        for (ConsignMath.Job j : jobs) {
            FreightJob f = new FreightJob(0, day, j.cargo(), j.terminal(), j.dock(), j.fare(), j.straight(), FreightJob.Status.OPEN, null, 0, 0, 0, 0);
            store.add(f).thenAccept(saved -> sync(() -> freight.put(saved.id, saved)));
        }
        eco.getLogger().info("[서버 화물] " + day + "일차 " + jobs.size() + "건: " + jobs);
    }

    // ------------------------------------------------------------------------------------------
    // Taking: into a sealed bed at a terminal
    // ------------------------------------------------------------------------------------------

    /** A vehicle to load: standing in a terminal's bay, where its load goes. */
    private record Pick(Hauled h, Dock terminal, Dock to) {}

    /**
     * The player's 4th/5th-generation vehicle standing still in a terminal's bay with room for this weight and these
     * stacks, whose load (if sealed already) goes to this dock (null: any) from that terminal: the nearest to them. A
     * message key in why[0] when there is none.
     */
    private Pick pick(Player p, double weight, int stacks, String dock, String terminalOnly, String[] why) {
        why[0] = "consign.why-no-vehicle";
        Pick best = null;
        double bestD = Double.MAX_VALUE;
        for (Dock t : eco.docks().terminals()) {
            if (terminalOnly != null && !t.name().equalsIgnoreCase(terminalOnly)) continue;
            World w = Bukkit.getWorld(t.world());
            if (w == null) continue;
            double[] c = DockModule.bayCentre(t);
            for (Hauled h : core.vehicles().hauledNear(new Location(w, c[0], c[1], c[2]), 48)) {
                if (h.id() <= 0 || !p.getUniqueId().equals(h.owner()) || eco.docks().terminalOf(h) != t) continue;
                VehicleSpec vs = core.vehicles().specOf(h.item());
                if (vs == null || vs.cargo() == null || vs.water() != null || vs.generation() < 4 || vs.work()) {   // (a 굴착 차량 hauls for nobody)
                    why[0] = "consign.why-generation";
                    continue;
                }
                if (h.moving()) {
                    why[0] = "consign.why-moving";
                    continue;
                }
                if (pending.contains(h.id()) || eco.docks().sealingNow(h.id()) || core.vehicles().isAway(h.id())) {
                    why[0] = "consign.why-busy";
                    continue;
                }
                CargoTrip tr = eco.docks().trip(h.id());
                if (tr != null) {
                    String no = eco.docks().driverRefusal(h);
                    if (no != null && !no.equals("driver.why-heavy")) {
                        why[0] = "consign.why-sealed-bad";
                        continue;
                    }
                    if (dock != null && !tr.dock().equalsIgnoreCase(dock)) {
                        why[0] = "consign.why-other-dock";
                        continue;
                    }
                } else if (new Hook().hold(h.id()) != null) {
                    why[0] = "consign.why-busy";
                    continue;
                }
                if (h.payload() > 0 && h.weight() + weight > h.payload() + 1e-6) {
                    why[0] = "consign.why-heavy";
                    continue;
                }
                int empty = 0;
                for (ItemStack it : h.contents()) if (it == null || it.isEmpty()) empty++;
                if (empty < stacks) {
                    why[0] = "consign.why-full";
                    continue;
                }
                Dock to = tr != null ? eco.docks().dock(tr.dock()) : dock != null ? eco.docks().dock(dock) : eco.docks().bestDock(t);
                if (to == null) {
                    why[0] = "consign.why-no-dock";
                    continue;
                }
                double far = DockModule.straight(t, to);
                if (!Double.isFinite(far) || far < eco.docks().minDistance()) {
                    why[0] = "consign.why-near";
                    continue;
                }
                double[] hc = h.centre();
                double d = p.getWorld().equals(w) ? Math.hypot(hc[0] - p.getX(), hc[2] - p.getZ()) : 1e9;
                if (best == null || d < bestD) {
                    best = new Pick(h, t, to);
                    bestD = d;
                }
            }
        }
        return best;
    }

    private void refuse(Player p, String key, Object... pairs) {
        p.sendMessage(Lang.msg(key, pairs));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
    }

    /** Takes a consignment into the player's vehicle in a terminal's bay (sealed at once). */
    void take(Player p, Consignment c) {
        UUID u = p.getUniqueId();
        if (c.status != Consignment.Status.OPEN) {
            refuse(p, "consign.why-gone");
            return;
        }
        if (c.owner.equals(u)) {
            refuse(p, "consign.why-own");
            return;
        }
        String mine = ipHash(p);
        Player owner = Bukkit.getPlayer(c.owner);
        if (!mine.isEmpty() && (mine.equals(c.ip) || mine.equals(ipHash(owner)))) {
            refuse(p, "consign.why-ip");
            return;
        }
        if (c.dock != null && eco.docks().dock(c.dock) == null) {
            refuse(p, "consign.why-no-dock");
            return;
        }
        List<ItemStack> goods = Arrays.asList(stacks(c.items));
        double weight = 0;
        for (ItemStack it : goods) weight += core.vehicles().weightOf(it);
        String[] why = new String[1];
        Pick pick = pick(p, weight, goods.size(), c.dock, null, why);
        if (pick == null) {
            refuse(p, why[0]);
            return;
        }
        long vehicle = pick.h().id();
        c.status = Consignment.Status.TAKEN;   // nobody else takes it meanwhile
        c.vehicle = vehicle;
        c.carrier = u;
        pending.add(vehicle);
        long at = now();
        store.take(c.id, u, at, vehicle).whenComplete((ok, err) -> sync(() -> {
            if (err != null || !Boolean.TRUE.equals(ok)) {
                pending.remove(vehicle);
                c.status = Consignment.Status.OPEN;
                c.vehicle = 0;
                c.carrier = null;
                if (err != null) eco.getLogger().log(java.util.logging.Level.WARNING, "[위탁] 받기 저장 실패", err);
                else consigns.remove(c.id);   // someone else (or its owner) got there first: read again at next start
                if (p.isOnline()) refuse(p, "consign.why-gone");
                return;
            }
            c.takenAt = at;
            load(p, vehicle, pick.terminal(), pick.to(), goods, t -> {
                c.trip = t.id();
                store.save(c);
                store.link(ConsignStore.CONSIGN, c.id, t.id());
                eco.getLogger().info("[위탁] #" + c.id + " " + p.getName() + " 님이 받음 (#" + vehicle + ", " + t.terminal() + " → " + t.dock() + ", "
                        + c.summary + ", 운송료 " + c.fee + "%)");
                p.sendMessage(Lang.msg("consign.taken", "goods", c.summary, "dock", t.dock(), "time", minutes(spec.deadlineMillis()), "fee", c.fee));
                p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.8f, 1.2f);
                eco.digest().tell(c.owner, DIGEST, Lang.raw("consign.taken-owner", "goods", c.summary, "player", p.getName(), "dock", t.dock()));
            }, () -> {
                c.status = Consignment.Status.OPEN;
                c.carrier = null;
                c.takenAt = 0;
                c.vehicle = 0;
                store.save(c);
                if (p.isOnline()) refuse(p, "consign.load-failed");
            });
        }));
    }

    /** Takes a server freight job: its crates into the player's vehicle in a terminal's bay (sealed at once). */
    void take(Player p, FreightJob f) {
        UUID u = p.getUniqueId();
        if (f.status != FreightJob.Status.OPEN || f.day != today) {
            refuse(p, "consign.why-gone");
            return;
        }
        if (takers.contains(u)) {
            refuse(p, "consign.why-freight-today");
            return;
        }
        Dock dock = eco.docks().dock(f.dock), term = eco.docks().terminal(f.terminal);
        if (dock == null || term == null) {
            refuse(p, "consign.why-no-dock");
            return;
        }
        double weight = spec.crateWeight() * spec.crates();
        String[] why = new String[1];
        Pick pick = pick(p, weight, 1, f.dock, f.terminal, why);
        if (pick == null) {
            if ("consign.why-no-vehicle".equals(why[0])) why[0] = "consign.why-freight-terminal";
            refuse(p, why[0], "terminal", f.terminal);
            return;
        }
        long vehicle = pick.h().id();
        Dock from = pick.terminal(), to = pick.to();
        f.status = FreightJob.Status.TAKEN;
        f.carrier = u;
        f.vehicle = vehicle;
        takers.add(u);
        pending.add(vehicle);
        long at = now();
        int day = today;
        store.take(f.id, u, day, at, vehicle).whenComplete((ok, err) -> sync(() -> {
            if (err != null || !Boolean.TRUE.equals(ok)) {
                pending.remove(vehicle);
                f.status = FreightJob.Status.OPEN;
                f.carrier = null;
                f.vehicle = 0;
                if (err != null) {
                    takers.remove(u);
                    eco.getLogger().log(java.util.logging.Level.WARNING, "[서버 화물] 받기 저장 실패", err);
                }
                if (p.isOnline()) refuse(p, "consign.why-freight-gone");
                return;
            }
            f.takenAt = at;
            load(p, vehicle, from, to, Arrays.asList(crates(f.id)), t -> {
                f.trip = t.id();
                store.save(f);
                store.link(ConsignStore.FREIGHT, f.id, t.id());
                eco.getLogger().info("[서버 화물] #" + f.id + " " + p.getName() + " 님이 받음 (#" + vehicle + ", " + t.terminal() + " → " + t.dock() + ", 운임 " + f.fare + ")");
                p.sendMessage(Lang.msg("consign.freight-taken", "cargo", f.cargo, "dock", t.dock(), "fare", g(f.fare), "time", minutes(spec.deadlineMillis())));
                p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.8f, 1.2f);
            }, () -> {
                f.status = FreightJob.Status.OPEN;
                f.carrier = null;
                f.takenAt = 0;
                f.vehicle = 0;
                store.save(f);
                takers.remove(u);
                store.untake(u, day);
                if (p.isOnline()) refuse(p, "consign.load-failed");
            });
        }));
    }

    /**
     * Puts these stacks into the vehicle's bed (it must still stand in the terminal's bay as picked) and seals its load
     * for the dock at once (a sealed one again, with everything now in it). done gets the new trip; failed runs when
     * nothing went in, or the goods came out again (the seal could not be stored).
     */
    private void load(Player p, long vehicle, Dock terminal, Dock to, List<ItemStack> add, java.util.function.Consumer<CargoTrip> done, Runnable failed) {
        Hauled h = core.vehicles().hauled(vehicle);
        CargoTrip before = eco.docks().trip(vehicle);
        boolean ok = h != null && !h.moving() && eco.docks().terminalOf(h) == terminal
                && (before == null || eco.docks().driverRefusal(h) == null || "driver.why-heavy".equals(eco.docks().driverRefusal(h)))
                && core.vehicles().rewriteBed(vehicle, h.version(), bed -> fit(bed, add));
        if (!ok) {
            pending.remove(vehicle);
            failed.run();
            return;
        }
        eco.docks().sealNow(vehicle, terminal, to).thenAccept(pair -> {
            pending.remove(vehicle);
            if (pair == null) {
                // not sealed: the goods come straight back out (the vehicle stands right here)
                core.vehicles().rewriteBed(vehicle, -1, bed -> takeOut(bed, add, null));
                failed.run();
                return;
            }
            CargoTrip old = pair[0], t = pair[1];
            if (old != null) relink(old.id(), t.id());
            done.accept(t);
        });
    }

    /** What an old trip carried, carried on by its new one (a load sealed again with more on it). */
    private void relink(long from, long to) {
        for (Consignment c : consigns.values()) {
            if (c.status == Consignment.Status.TAKEN && c.trip == from) {
                c.trip = to;
                store.save(c);
            }
        }
        for (FreightJob f : freight.values()) {
            if (f.status == FreightJob.Status.TAKEN && f.trip == from) {
                f.trip = to;
                store.save(f);
            }
        }
        store.relink(from, to);
    }

    // ------------------------------------------------------------------------------------------
    // 화물 맡기기: the settings, then the goods
    // ------------------------------------------------------------------------------------------

    /** What a player fills in before leaving goods. */
    static final class Setup {
        Consignment.Mode mode = Consignment.Mode.AUTO;
        int min, fee;
        String dock;
        String terminal;
    }

    /** The terminal whose grounds the player stands on (within 64 blocks of its bay), or null. */
    private Dock terminalNear(Player p) {
        Dock best = null;
        double bestD = 64 * 64;
        for (Dock t : eco.docks().terminals()) {
            if (!t.world().equals(p.getWorld().getName())) continue;
            double[] c = DockModule.bayCentre(t);
            double dx = c[0] - p.getX(), dz = c[2] - p.getZ(), d = dx * dx + dz * dz;
            if (d <= bestD) {
                best = t;
                bestD = d;
            }
        }
        return best;
    }

    /** 화물 맡기기 (a terminal's 화물 창고): the settings screen. Only on a terminal's grounds. */
    public void openSetup(Player p) {
        Dock t = terminalNear(p);
        if (t == null) {
            refuse(p, "consign.why-not-terminal");
            return;
        }
        Setup s = setups.computeIfAbsent(p.getUniqueId(), k -> {
            Setup n = new Setup();
            n.min = spec.defaultMin();
            n.fee = spec.defaultFee();
            return n;
        });
        s.terminal = t.name();
        if (s.dock != null && eco.docks().dock(s.dock) == null) s.dock = null;
        core.menus().open(p, SETUP, new SetupMenu(s));
    }

    /** The docks a setup may pick from: those in the terminal's world, nearest first. */
    private List<String> dockChoices(Setup s) {
        Dock t = eco.docks().terminal(s.terminal);
        List<Dock> ds = new ArrayList<>();
        for (Dock d : eco.docks().docks()) if (t == null || d.world().equals(t.world())) ds.add(d);
        if (t != null) ds.sort(java.util.Comparator.comparingDouble(d -> DockModule.straight(t, d)));
        List<String> out = new ArrayList<>();
        for (Dock d : ds) out.add(d.name());
        return out;
    }

    private final class SetupMenu implements MenuHandler {
        private final Setup s;

        SetupMenu(Setup s) {
            this.s = s;
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            return Map.of("terminal", s.terminal == null ? "-" : s.terminal);
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            List<Component> lore = new ArrayList<>();
            switch (b.action()) {
                case "consign:mode" -> {
                    lore.add(Lang.item(s.mode == Consignment.Mode.AUTO ? "consign.setup-mode-auto" : "consign.setup-mode-manual"));
                    lore.addAll(Lang.items("consign.setup-mode-lore"));
                }
                case "consign:min" -> {
                    if (s.mode == Consignment.Mode.AUTO) lore.add(Lang.item("consign.setup-min-now", "min", s.min));
                    else lore.add(Lang.item("consign.setup-min-manual"));
                    lore.addAll(Lang.items("consign.setup-min-lore"));
                }
                case "consign:fee" -> {
                    lore.add(Lang.item("consign.setup-fee-now", "fee", s.fee));
                    lore.addAll(Lang.items("consign.setup-fee-lore"));
                }
                case "consign:dock" -> {
                    lore.add(Lang.item("consign.setup-dock-now", "dock", dockWords(s.dock)));
                    lore.addAll(Lang.items("consign.setup-dock-lore"));
                }
                case "consign:goods" -> lore.addAll(Lang.items("consign.setup-goods-lore", "min", man(spec.minBase()), "max", man(spec.maxBase())));
                default -> {
                    if (b.key() != 'S') return base;
                    lore.add(Lang.item("consign.setup-summary", "mode", s.mode == Consignment.Mode.AUTO
                            ? Lang.raw("consign.mode-auto-tag", "min", s.min) : Lang.raw("consign.mode-manual-tag"), "fee", s.fee, "dock", dockWords(s.dock)));
                    lore.add(Lang.item("consign.setup-terminal", "terminal", s.terminal));
                }
            }
            base.editMeta(m -> m.lore(lore));
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            switch (action) {
                case "consign:mode" -> {
                    s.mode = s.mode == Consignment.Mode.AUTO ? Consignment.Mode.MANUAL : Consignment.Mode.AUTO;
                    p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.3f);
                    v.refresh();
                }
                case "consign:min" -> {
                    if (s.mode != Consignment.Mode.AUTO) {
                        v.fail(Lang.mm("consign.setup-min-manual"));
                        return;
                    }
                    core.menus().prompt(p, Lang.msg("consign.ask-min", "min", s.min), text -> {
                        if (text != null) {
                            int n = ConsignMath.percent(text, 0, 300);
                            if (n < 0) p.sendMessage(Lang.msg("consign.bad-percent", "max", 300));
                            else s.min = n;
                        }
                        openSetup(p);
                    });
                }
                case "consign:fee" -> core.menus().prompt(p, Lang.msg("consign.ask-fee", "fee", s.fee), text -> {
                    if (text != null) {
                        int n = ConsignMath.percent(text, 0, 100);
                        if (n < 0) p.sendMessage(Lang.msg("consign.bad-percent", "max", 100));
                        else s.fee = n;
                    }
                    openSetup(p);
                });
                case "consign:dock" -> {
                    List<String> all = new ArrayList<>();
                    all.add(null);
                    all.addAll(dockChoices(s));
                    int i = Math.max(0, all.indexOf(s.dock));
                    s.dock = all.get(Math.floorMod(i + (click.isRightClick() ? -1 : 1), all.size()));
                    p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
                    v.refresh();
                }
                case "consign:goods" -> Bukkit.getScheduler().runTask(eco, () -> openDeposit(p, s));
                case "freight:board" -> Bukkit.getScheduler().runTask(eco, () -> openBoard(p));
                default -> { }
            }
        }
    }

    static final int G_INFO = 45, G_BACK = 47, G_CONFIRM = 53, G_GOODS = 45;

    /** The 화물 창고's chest: goods put in the top five rows, the bottom row its buttons. */
    final class Deposit implements InventoryHolder {
        final Setup setup;
        Inventory inventory;
        boolean done;

        Deposit(Setup setup) {
            this.setup = setup;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    void openDeposit(Player p, Setup s) {
        Deposit d = new Deposit(s);
        d.inventory = Bukkit.createInventory(d, 54, Lang.mm("consign.deposit-title"));
        drawDeposit(d);
        p.openInventory(d.inventory);
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.6f, 1.0f);
    }

    private static ItemStack pane(Material m, String name) {
        ItemStack s = new ItemStack(m);
        s.editMeta(meta -> {
            meta.itemName(Text.item(name));
            meta.setMaxStackSize(1);
        });
        return s;
    }

    private List<ItemStack> goods(Deposit d) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < G_GOODS; i++) {
            ItemStack it = d.inventory.getItem(i);
            if (it != null && !it.isEmpty()) out.add(it.clone());
        }
        return out;
    }

    private void drawDeposit(Deposit d) {
        for (int i = G_GOODS; i < 54; i++) d.inventory.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
        List<ItemStack> goods = goods(d);
        DockGoods.Plan plan = eco.docks().basePlan(goods.toArray(new ItemStack[0]));
        ItemStack info = pane(Material.WRITABLE_BOOK, Lang.raw("consign.deposit-info"));
        List<Component> lore = new ArrayList<>();
        lore.add(Lang.item("consign.deposit-value", "value", g(plan.total()), "min", man(spec.minBase()), "max", man(spec.maxBase())));
        if (plan.kept() > 0) lore.add(Lang.item("consign.deposit-kept", "kept", plan.kept()));
        lore.add(Lang.item("consign.setup-summary", "mode", d.setup.mode == Consignment.Mode.AUTO
                ? Lang.raw("consign.mode-auto-tag", "min", d.setup.min) : Lang.raw("consign.mode-manual-tag"), "fee", d.setup.fee, "dock", dockWords(d.setup.dock)));
        info.editMeta(m -> m.lore(lore));
        d.inventory.setItem(G_INFO, info);
        d.inventory.setItem(G_BACK, pane(Material.ARROW, Lang.raw("consign.deposit-back")));
        boolean ok = !goods.isEmpty() && plan.kept() == 0 && ConsignMath.allowed(plan.total(), spec.minBase(), spec.maxBase());
        ItemStack confirm = pane(ok ? Material.EMERALD_BLOCK : Material.GRAY_DYE, Lang.raw(ok ? "consign.deposit-confirm" : "consign.deposit-cannot"));
        confirm.editMeta(m -> m.lore(List.of(Lang.item(ok ? "consign.deposit-confirm-lore" : goods.isEmpty() ? "consign.deposit-empty"
                : plan.kept() > 0 ? "consign.deposit-why-kept" : "consign.deposit-why-value", "min", man(spec.minBase()), "max", man(spec.maxBase())))));
        d.inventory.setItem(G_CONFIRM, confirm);
    }

    @EventHandler
    public void onDepositClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Deposit d)) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() == e.getView().getTopInventory() && e.getSlot() >= G_GOODS) {
            e.setCancelled(true);
            if (e.getSlot() == G_BACK) {
                p.closeInventory();   // the goods go back (onDepositClose)
                Bukkit.getScheduler().runTask(eco, () -> openSetup(p));
            } else if (e.getSlot() == G_CONFIRM) confirm(p, d);
            return;
        }
        if (e.getClick() == ClickType.DOUBLE_CLICK) {   // would gather like stacks from the chest's buttons row too
            e.setCancelled(true);
            return;
        }
        Bukkit.getScheduler().runTask(eco, () -> {
            if (p.getOpenInventory().getTopInventory().getHolder(false) == d && !d.done) drawDeposit(d);
        });
    }

    @EventHandler
    public void onDepositDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Deposit d)) return;
        for (int raw : e.getRawSlots()) {
            if (raw >= G_GOODS && raw < 54) {
                e.setCancelled(true);
                return;
            }
        }
        if (e.getWhoClicked() instanceof Player p) Bukkit.getScheduler().runTask(eco, () -> {
            if (p.getOpenInventory().getTopInventory().getHolder(false) == d && !d.done) drawDeposit(d);
        });
    }

    @EventHandler
    public void onDepositClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Deposit d) || d.done) return;
        d.done = true;
        List<ItemStack> back = goods(d);
        for (int i = 0; i < G_GOODS; i++) d.inventory.setItem(i, null);
        if (e.getPlayer() instanceof Player p) for (ItemStack it : back) eco.mail().deliver(p.getUniqueId(), it, "consign");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        setups.remove(e.getPlayer().getUniqueId());
    }

    /** The goods into escrow: checked (what the docks buy, plain, 2만 ~ 60만), taken out of the chest, stored. */
    private void confirm(Player p, Deposit d) {
        List<ItemStack> goods = goods(d);
        ItemStack[] arr = goods.toArray(new ItemStack[0]);
        DockGoods.Plan plan = eco.docks().basePlan(arr);
        if (goods.isEmpty()) {
            refuse(p, "consign.deposit-empty");
            return;
        }
        if (plan.kept() > 0) {
            refuse(p, "consign.deposit-why-kept");
            return;
        }
        if (!ConsignMath.allowed(plan.total(), spec.minBase(), spec.maxBase())) {
            refuse(p, "consign.deposit-why-value", "min", man(spec.minBase()), "max", man(spec.maxBase()));
            return;
        }
        Setup s = d.setup;
        if (s.dock != null && eco.docks().dock(s.dock) == null) {
            refuse(p, "consign.why-no-dock");
            return;
        }
        d.done = true;
        for (int i = 0; i < G_GOODS; i++) d.inventory.setItem(i, null);
        p.closeInventory();
        String first = Items.plainName(goods.getFirst());
        int kinds = plan.lines().size();
        String summary = kinds > 1 ? Lang.raw("consign.summary-more", "first", first, "more", kinds - 1) : first;
        Consignment c = new Consignment(0, p.getUniqueId(), p.getName(), bytes(goods), summary, plan.total(), s.mode, s.min, s.fee, s.dock, s.terminal,
                now(), ipHash(p), Consignment.Status.OPEN, null, 0, 0, 0, 0);
        store.add(c).whenComplete((saved, err) -> sync(() -> {
            if (err != null || saved == null) {
                eco.getLogger().log(java.util.logging.Level.WARNING, "[위탁] 맡기기 저장 실패", err);
                for (ItemStack it : goods) eco.mail().deliver(p.getUniqueId(), it, "consign");
                if (p.isOnline()) refuse(p, "consign.error");
                return;
            }
            consigns.put(saved.id, saved);
            eco.getLogger().info("[위탁] #" + saved.id + " consign_in: " + p.getName() + " (" + s.terminal + ") " + summary + " · 기준가 " + plan.total()
                    + " · " + saved.mode + " " + saved.minRatio + "% · 운송료 " + saved.fee + "% · " + (saved.dock == null ? "아무 하역장" : saved.dock));
            if (!p.isOnline()) return;
            p.sendMessage(Lang.msg("consign.deposited", "goods", summary, "value", man(plan.total()), "fee", saved.fee, "hours",
                    Math.round(spec.openMillis() / 3_600_000.0)));
            p.playSound(p.getLocation(), Sound.BLOCK_CHEST_CLOSE, 0.7f, 1.1f);
        }));
    }

    /** The owner calls an untaken consignment off: the goods back by mail. */
    private void cancel(Player p, Consignment c) {
        if (!c.owner.equals(p.getUniqueId()) || c.status != Consignment.Status.OPEN) {
            refuse(p, "consign.why-gone");
            return;
        }
        c.status = Consignment.Status.RETURNED;   // nobody takes it meanwhile
        store.close(c.id, Consignment.Status.RETURNED).whenComplete((ok, err) -> sync(() -> {
            if (err != null || !Boolean.TRUE.equals(ok)) {
                c.status = Consignment.Status.OPEN;
                if (p.isOnline()) refuse(p, "consign.why-gone");
                return;
            }
            c.status = Consignment.Status.OPEN;
            giveBack(c, "consign.cancelled");
        }));
    }

    // ------------------------------------------------------------------------------------------
    // /화물: the board
    // ------------------------------------------------------------------------------------------

    public void openBoard(Player p) {
        core.menus().open(p, BOARD, new BoardMenu());
    }

    /** The terminal reckoned from for a viewer: the one they stand at, else the consignment's own, else the first. */
    private Dock fromFor(Player p, String terminal) {
        Dock t = terminalNear(p);
        if (t == null && terminal != null) t = eco.docks().terminal(terminal);
        if (t == null && !eco.docks().terminals().isEmpty()) t = eco.docks().terminals().iterator().next();
        return t;
    }

    /** One consignment as a board row for this viewer: what it is, its terms, and what each way of hauling it pays. */
    ItemStack row(Player p, Consignment c, boolean armed) {
        ItemStack[] goods = stacks(c.items);
        ItemStack icon = goods.length > 0 && goods[0] != null ? goods[0].clone() : new ItemStack(Material.CHEST);
        icon.setAmount(1);
        Dock from = fromFor(p, c.terminal);
        Dock to = c.dock != null ? eco.docks().dock(c.dock) : from == null ? null : eco.docks().bestDock(from);
        List<Component> lore = new ArrayList<>();
        lore.add(Lang.item("consign.row-terms", "value", man(c.base), "fee", c.fee, "dock", c.dock == null
                ? Lang.raw("consign.dock-any-now", "dock", to == null ? "-" : to.name()) : Lang.raw("consign.dock-one", "dock", c.dock)));
        UUID u = p.getUniqueId();
        if (to != null) {
            long sale = Math.round(c.base * eco.docks().priceRatio(to) * eco.docks().roadOf(to.name()));
            ConsignMath.Estimate direct = ConsignMath.direct(sale, c.fee);
            lore.add(Lang.item("consign.row-direct", "mine", g(direct.mine()), "owner", g(direct.owner())));
            DriverModule dm = eco.drivers();
            if (dm != null && from != null) {
                double far = DockModule.straight(from, to);
                int shown = 0;
                for (DriverModule.Offer o : dm.offers(u, dm.generationOf(u), Double.isFinite(far) ? far : 0, spec.speed())) {
                    if (shown++ >= 4) break;
                    String tag = o.edu() > 0 ? o.grade() + " +" + o.edu() : o.grade();
                    ConsignMath.Estimate e = ConsignMath.driver(sale, o.factor(), o.ratio(), c.auto(), c.minRatio, c.fee);
                    if (e.ok()) lore.add(Lang.item("consign.row-driver", "color", o.color(), "name", o.name(), "grade", tag, "ratio",
                            Math.round(o.ratio() * 100), "mine", g(e.mine()), "owner", g(e.owner()), "time", minutes(o.millis())));
                    else lore.add(Lang.item(c.auto() ? "consign.row-driver-no" : "consign.row-driver-manual", "color", o.color(), "name", o.name(),
                            "grade", tag, "ratio", Math.round(o.ratio() * 100), "min", c.minRatio));
                }
            }
        }
        lore.add(Lang.item("consign.row-owner", "owner", c.ownerName, "left", minutes(Math.max(0, c.created + spec.openMillis() - now()))));
        if (c.status == Consignment.Status.TAKEN) {
            lore.add(Lang.item(u.equals(c.carrier) ? "consign.row-mine-taken" : "consign.row-taken",
                    "left", minutes(Math.max(0, c.takenAt + spec.deadlineMillis() - now()))));
        } else if (c.owner.equals(u)) lore.add(Lang.item(armed ? "consign.row-cancel-armed" : "consign.row-cancel"));
        else lore.add(Lang.item(armed ? "consign.row-take-armed" : "consign.row-take"));
        icon.editMeta(m -> {
            m.itemName(Lang.item("consign.row-name", "mode", modeWords(c), "goods", c.summary));
            m.lore(lore);
            m.setMaxStackSize(1);
            if (armed) m.setEnchantmentGlintOverride(true);
        });
        return icon;
    }

    ItemStack row(Player p, FreightJob f, boolean armed) {
        ItemStack icon = Items.create(spec.crate(), 1).orElse(new ItemStack(Material.BARREL));
        UUID u = p.getUniqueId();
        List<Component> lore = new ArrayList<>();
        lore.add(Lang.item("consign.freight-route", "terminal", f.terminal, "dock", f.dock, "far", g(Math.round(f.straight))));
        lore.add(Lang.item("consign.freight-fare", "fare", g(f.fare)));
        lore.add(Lang.item("consign.freight-load", "count", spec.crates(), "weight", Math.round(spec.crateWeight() * spec.crates())));
        if (f.status == FreightJob.Status.TAKEN) lore.add(Lang.item(u.equals(f.carrier) ? "consign.row-mine-taken" : "consign.row-taken",
                "left", minutes(Math.max(0, f.takenAt + spec.deadlineMillis() - now()))));
        else if (takers.contains(u)) lore.add(Lang.item("consign.freight-done-today"));
        else lore.add(Lang.item(armed ? "consign.row-take-armed" : "consign.freight-take", "terminal", f.terminal));
        icon.editMeta(m -> {
            m.itemName(Lang.item("consign.freight-name", "cargo", f.cargo, "dock", f.dock));
            m.lore(lore);
            m.setMaxStackSize(1);
            if (armed) m.setEnchantmentGlintOverride(true);
        });
        return icon;
    }

    private final class BoardMenu implements MenuHandler {
        /** the rows as listed: a FreightJob or a Consignment */
        private List<Object> shown = List.of();
        private Object armed;
        private long armedAt;

        private boolean armedOn(Object o) {
            return o != null && o == armed && now() - armedAt < 5000;
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            int n = 0;
            for (Consignment c : consigns.values()) if (c.status == Consignment.Status.OPEN) n++;
            for (FreightJob f : freight.values()) if (f.status == FreightJob.Status.OPEN) n++;
            return Map.of("count", String.valueOf(n));
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            Player p = v.player();
            UUID u = p.getUniqueId();
            List<Object> rows = new ArrayList<>();
            for (FreightJob f : freight.values()) {
                if (f.status == FreightJob.Status.OPEN && f.day == today || f.status == FreightJob.Status.TAKEN && u.equals(f.carrier)) rows.add(f);
            }
            for (Consignment c : consigns.values()) {
                if (c.status == Consignment.Status.OPEN || u.equals(c.carrier) || c.owner.equals(u)) rows.add(c);
            }
            List<ItemStack> out = new ArrayList<>();
            for (Object o : rows) out.add(o instanceof FreightJob f ? row(p, f, armedOn(o)) : row(p, (Consignment) o, armedOn(o)));
            shown = rows;
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            if (index < 0 || index >= shown.size()) return;
            Object o = shown.get(index);
            Player p = v.player();
            boolean open = o instanceof FreightJob f ? f.status == FreightJob.Status.OPEN : ((Consignment) o).status == Consignment.Status.OPEN;
            if (!open) return;
            if (!armedOn(o)) {   // two clicks: the first only arms it
                armed = o;
                armedAt = now();
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
                v.refresh();
                return;
            }
            armed = null;
            p.closeInventory();
            Bukkit.getScheduler().runTask(eco, () -> {
                if (o instanceof FreightJob f) take(p, f);
                else if (((Consignment) o).owner.equals(p.getUniqueId())) cancel(p, (Consignment) o);
                else take(p, (Consignment) o);
            });
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            if (!b.action().equals("freight:refresh")) return base;
            List<Component> lore = new ArrayList<>(Lang.items("consign.board-info", "count", spec.count(), "hours", Math.round(spec.deadlineMillis() / 3_600_000.0)));
            base.editMeta(m -> m.lore(lore));
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            switch (action) {
                case "freight:refresh" -> {
                    p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
                    v.refresh();
                }
                case "freight:consign" -> Bukkit.getScheduler().runTask(eco, () -> openSetup(p));
                default -> { }
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 화물
    // ------------------------------------------------------------------------------------------

    private void admin() {
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "화물", "목록 | 생성 | 삭제 <번호|f번호> | 서버화물 다시",
                "위탁 운송 · 서버 화물: 진행 중인 것 / 오늘 서버 화물 한 건 더 / 위탁(번호: 짐은 주인에게) · 서버 화물(f번호) 내리기 / 오늘 서버 화물 다시 뽑기",
                this::command,
                (s, a) -> a.length == 1 ? List.of("목록", "생성", "삭제", "서버화물")
                        : a.length == 2 && a[0].equals("서버화물") ? List.of("다시")
                        : a.length == 2 && a[0].equals("삭제") ? ids() : List.of());
    }

    private List<String> ids() {
        List<String> out = new ArrayList<>();
        for (long id : consigns.keySet()) out.add(String.valueOf(id));
        for (long id : freight.keySet()) out.add("f" + id);
        return out;
    }

    private void command(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "목록" : a[0];
        switch (sub) {
            case "목록" -> {
                s.sendMessage(Lang.msg("consign.admin-list", "consign", consigns.size(), "freight", freight.size()));
                for (Consignment c : consigns.values()) {
                    s.sendMessage(Lang.mm("consign.admin-consign", "id", c.id, "status", c.status.name(), "owner", c.ownerName, "goods", c.summary,
                            "value", man(c.base), "mode", modeWords(c), "fee", c.fee, "dock", dockWords(c.dock),
                            "carrier", c.carrier == null ? "-" : Players.accountName(c.carrier), "trip", c.trip));
                }
                for (FreightJob f : freight.values()) {
                    s.sendMessage(Lang.mm("consign.admin-freight", "id", f.id, "day", f.day, "status", f.status.name(), "cargo", f.cargo,
                            "terminal", f.terminal, "dock", f.dock, "fare", g(f.fare), "carrier", f.carrier == null ? "-" : Players.accountName(f.carrier)));
                }
            }
            case "생성" -> {
                generate(today, 1, (int) (now() % 997) + 1);
                s.sendMessage(Lang.msg("consign.admin-generated", "count", 1));
            }
            case "서버화물" -> {
                if (a.length < 2 || !a[1].equals("다시")) {
                    s.sendMessage(Text.msg("<red>/관리자 화물 서버화물 다시"));
                    return;
                }
                for (FreightJob f : List.copyOf(freight.values())) {
                    if (f.status != FreightJob.Status.OPEN) continue;
                    f.status = FreightJob.Status.EXPIRED;
                    store.save(f);
                    freight.remove(f.id);
                }
                generate(today, spec.count(), (int) (now() % 997) + 1);
                s.sendMessage(Lang.msg("consign.admin-generated", "count", spec.count()));
            }
            case "삭제" -> {
                String id = a.length > 1 ? a[1] : "";
                try {
                    if (id.startsWith("f")) dropFreight(s, Long.parseLong(id.substring(1)));
                    else dropConsign(s, Long.parseLong(id));
                } catch (NumberFormatException e) {
                    s.sendMessage(Text.msg("<red>/관리자 화물 삭제 <번호|f번호>"));
                }
            }
            default -> s.sendMessage(Text.msg("<red>/관리자 화물 목록 | 생성 | 삭제 <번호|f번호> | 서버화물 다시"));
        }
    }

    private void dropConsign(CommandSender s, long id) {
        Consignment c = consigns.get(id);
        if (c == null) {
            s.sendMessage(Lang.msg("consign.admin-none", "id", id));
            return;
        }
        if (c.status == Consignment.Status.OPEN) {
            c.status = Consignment.Status.RETURNED;
            store.close(c.id, Consignment.Status.RETURNED).thenAccept(ok -> sync(() -> {
                c.status = Consignment.Status.OPEN;
                if (Boolean.TRUE.equals(ok)) giveBack(c, "consign.returned-admin");
            }));
        } else {
            dropConsign.add(c.id);
            if (carried(c.vehicle, c.trip) && !core.vehicles().isAway(c.vehicle)) eco.docks().voidSealed(c.vehicle, c.trip, "consign.voided-admin", "관리자");
            else if (!carried(c.vehicle, c.trip) && !rescue(c) && !pending.contains(c.vehicle)) {
                // its bed is out of reach (the vehicle neither shown nor away): back to the owner all the same, said so
                eco.getLogger().warning("[위탁] #" + c.id + " 관리자 강제 반환: 짐칸(#" + c.vehicle + ")에서 꺼내지 못함");
                s.sendMessage(Lang.msg("consign.admin-forced", "id", id, "vehicle", c.vehicle));
                dropConsign.remove(c.id);
                giveBack(c, "consign.returned-admin");
            }
        }
        s.sendMessage(Lang.msg("consign.admin-dropped", "id", id));
    }

    private void dropFreight(CommandSender s, long id) {
        FreightJob f = freight.get(id);
        if (f == null) {
            s.sendMessage(Lang.msg("consign.admin-none", "id", "f" + id));
            return;
        }
        if (f.status == FreightJob.Status.OPEN) {
            f.status = FreightJob.Status.EXPIRED;
            store.save(f);
            freight.remove(f.id);
        } else {
            dropFreight.add(f.id);
            if (carried(f.vehicle, f.trip) && !core.vehicles().isAway(f.vehicle)) eco.docks().voidSealed(f.vehicle, f.trip, "consign.voided-admin", "관리자");
            else if (!carried(f.vehicle, f.trip)) rescue(f);
        }
        s.sendMessage(Lang.msg("consign.admin-dropped", "id", "f" + id));
    }
}
