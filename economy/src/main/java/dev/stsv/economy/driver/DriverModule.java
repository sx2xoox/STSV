package dev.stsv.economy.driver;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.gui.menu.MenuHandler;
import dev.stsv.core.gui.menu.MenuSpec;
import dev.stsv.core.gui.menu.MenuView;
import dev.stsv.core.nickname.Names;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.core.vehicle.Hauled;
import dev.stsv.core.vehicle.VehicleSpec;
import dev.stsv.core.vehicle.VehicleStore;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.dock.CargoTrip;
import dev.stsv.economy.dock.Dock;
import dev.stsv.economy.dock.DockModule;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 직원 (/직원 = /기사; 옛 이름 기사, README "직원"; docs/plans/5세대_최종안.md 1장): hired neighbourhood people who drive an owner's sealed 4th-generation
 * vehicle from its terminal to its dock, sell the load there and bring the empty vehicle back to the terminal's car park.
 *
 * <ul>
 *   <li><b>Hire</b> (고용 공고): a driver of a random grade (C 78% · B 18% · A 3.6% · S 0.4%), three stats rolled in its
 *       range, its traits, a face and name from the bus's passengers. The dorm holds 3 (up to 8, bought).</li>
 *   <li><b>Grow</b>: 교육 (+1 ~ +10, the accessory workshop's way: money + 운전 교본, a chance, a fall from +6 the 보호 부적
 *       stops), 연수 (one stat rolled again, the higher kept), 재교육 (a trait drawn again), levels by runs (Lv1 +3, Lv10
 *       +6, Lv20 +10).</li>
 *   <li><b>Runs</b>: a sealed load in its terminal's bay is handed over (기사 사무소: the terminal's counter, or /직원 배차);
 *       the vehicle goes away (VehicleModule#sendAway), sells at half its time (DockModule#settleAway: the owner gets the
 *       driver's share of what driving it there would pay), and is back in the terminal's car park at the end. By the
 *       clock: a run goes on while its owner is away and over a restart.</li>
 * </ul>
 */
public final class DriverModule extends EcoModule {

    public static final String MENU = "economy:drivers", DETAIL = "economy:driver";
    /** Where messages about runs go when the owner is away (자리 비운 사이). */
    public static final String DIGEST = "driver";
    /** The ledger reasons. */
    static final String HIRE = "driver_hire", EDU = "driver_edu", REFINE = "driver_refine", RETRAIN = "driver_retrain", DORM = "driver_dorm",
            DOCK = "driver_dock";

    private DriverSpec spec;
    /** drivers.yml ride-along (동승) · co-driver (조수석) */
    private DriverRide ride;
    private DriverStore store;
    private final Map<Long, Driver> drivers = new LinkedHashMap<>();
    private final Map<UUID, Integer> dorms = new HashMap<>();
    /** the runs out now (RUNNING, ARRIVED), by id */
    private final Map<Long, DriverRun> runs = new LinkedHashMap<>();
    /** runs with a step on its way (the vehicle coming back): the tick leaves them alone */
    private final Set<Long> stepping = new HashSet<>();
    /** drivers and vehicles of a dispatch on its way (the run being stored, the vehicle sent away) */
    private final Set<Long> pendingDrivers = new HashSet<>();
    /** by vehicle: the run being stored for it (whose it is, its generation: it takes a slot already) */
    private final Map<Long, DriverRun> pendingVehicles = new HashMap<>();
    /** owners hiring now (the driver being stored) */
    private final Set<UUID> hiring = new HashSet<>();
    /** the runs seen driving the 국도 where someone is near (README "직원") */
    private DriverScenes scenes;
    /** 동승: players riding along in their runs' cars; 조수석: drivers beside their owners driving themselves */
    private DriverRiders riders;
    private CoDrivers coDrivers;
    /** the HUD's status line: a rider's trip, the driver in the 조수석 */
    private static final String HUD_LINE = "eco-driver";
    /** runs back with every car park bay taken: since when they wait for one (then the first bay all the same) */
    private final Map<Long, Long> waitingBay = new HashMap<>();

    public DriverModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "economy-driver";
    }

    @Override
    protected void start() {
        load();
        store = new DriverStore(core.db());
        store.init();
        for (Driver d : store.all()) {
            // hired while they were called 기사: the name takes its face's label of today (README "직원")
            DriverSpec.Face face = spec.faces().get(d.type);
            String name = DriverSpec.renamed(d.name, face == null ? null : face.label());
            if (!name.equals(d.name)) {
                d.name = name;
                store.save(d);
            }
            drivers.put(d.id, d);
        }
        dorms.putAll(store.dorms());
        for (DriverRun r : store.open()) runs.put(r.id(), r);
        // a driver is on the run it says only while that run is out (a crash between the two writes)
        Map<Long, Long> onRun = new HashMap<>();
        for (DriverRun r : runs.values()) onRun.put(r.driver(), r.id());
        for (Driver d : drivers.values()) {
            long want = onRun.getOrDefault(d.id, 0L);
            if (d.run != want) {
                d.run = want;
                store.save(d);
            }
        }
        every(400L, this::tick);   // every 20 s
        // the semi trucks (5th-generation slots) of whoever has a run out or is here, counted before they ask
        for (DriverRun r : runs.values()) fifthGeneration(r.owner());
        for (Player p : Bukkit.getOnlinePlayers()) fifthGeneration(p.getUniqueId());
        scenes = new DriverScenes(this, eco);
        riders = new DriverRiders(this, eco);
        coDrivers = new CoDrivers(this, eco);
        every(1L, () -> {
            long now = now();
            scenes.tick(runs.values(), now);   // drawn only where someone is near
            riders.tick(now);
            coDrivers.tick(now);
        });
        if (core.hud() != null) core.hud().line(HUD_LINE, 40, p -> {
            Component c = riders.bar(p);
            return c != null ? c : coDrivers.bar(p);
        });
        admin();
        eco.onReset(() -> {
            // the vehicles out on a run come back to their terminals with their loads first (never left away)
            for (DriverRun r : runs.values()) {
                Location at = core.vehicles() == null ? null : parking(r);
                if (at != null) core.vehicles().returnFromAway(r.vehicle(), at, at.getYaw(), null);
            }
            drivers.clear();
            dorms.clear();
            runs.clear();
            fifthSeen.clear();
            store.reset();
        });
        eco.getLogger().info("직원 " + drivers.size() + "명, 운송 중 " + runs.size() + "건");
    }

    @Override
    public void reload() {
        load();
    }

    @Override
    protected void stop() {
        if (core != null && core.hud() != null) core.hud().removeLine(HUD_LINE);
        if (coDrivers != null) coDrivers.removeAll();
        if (scenes != null) scenes.removeAll();   // (riders step out beside their cars)
    }

    /** A driver by id (null: gone). */
    Driver driverOf(long id) {
        return drivers.get(id);
    }

    private void load() {
        List<String> problems = new ArrayList<>();
        spec = DriverSpec.parse(eco.data("drivers.yml"), problems);
        ride = DriverRide.parse(eco.data("drivers.yml"), problems);
        problems.forEach(p -> eco.getLogger().warning("[drivers.yml] " + p));
    }

    public DriverSpec spec() {
        return spec;
    }

    DriverRide ride() {
        return ride;
    }

    DriverScenes scenes() {
        return scenes;
    }

    DriverRiders riders() {
        return riders;
    }

    /** A run out now by id, or null. */
    DriverRun run(long id) {
        return runs.get(id);
    }

    /** The runs out now. */
    List<DriverRun> openRuns() {
        return List.copyOf(runs.values());
    }

    /** Whether a driver is being sent on a run right now (stored, not yet away). */
    boolean pending(long driver) {
        return pendingDrivers.contains(driver);
    }

    /** Busy for anything else: on a run, being sent, or in someone's 조수석. */
    private boolean occupied(Driver d) {
        return d.busy() || pendingDrivers.contains(d.id) || (coDrivers != null && coDrivers.seated(d.id));
    }

    // ------------------------------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------------------------------

    /** An owner's drivers, oldest first. */
    public List<Driver> of(UUID owner) {
        List<Driver> out = new ArrayList<>();
        for (Driver d : drivers.values()) if (d.owner.equals(owner)) out.add(d);
        return out;
    }

    /** How many drivers an owner may keep. */
    public int dorm(UUID owner) {
        return Math.min(spec.dormMax(), dorms.getOrDefault(owner, spec.dormBase()));
    }

    /** An owner's runs out now, soonest first. */
    public List<DriverRun> runsOf(UUID owner) {
        List<DriverRun> out = new ArrayList<>();
        for (DriverRun r : runs.values()) if (r.owner().equals(owner)) out.add(r);
        out.sort(Comparator.comparingLong(DriverRun::nextAt));
        return out;
    }

    private DriverSpec.Grade grade(Driver d) {
        DriverSpec.Grade g = spec.grades().get(d.grade);
        return g != null ? g : spec.grades().values().iterator().next();
    }

    /** A driver's stats as they work (traits added, at most 1): driving, care, luck. */
    double[] stats(Driver d) {
        return spec.effective(d.driving, d.care, d.luck, d.traits);
    }

    private int level(Driver d) {
        return spec.levelFor(d.xp);
    }

    // ------------------------------------------------------------------------------------------
    // Hiring
    // ------------------------------------------------------------------------------------------

    /** A new driver drawn (not stored): grade by the hire weights (or the one given), stats, traits, a face and a name. */
    Driver draw(UUID owner, String gradeId) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        DriverSpec.Grade g = gradeId != null && spec.grades().containsKey(gradeId) ? spec.grades().get(gradeId) : spec.draw(r.nextDouble());
        List<DriverSpec.Pick> traits = spec.drawTraits(g, r);
        // the face by a trait first (금고 전문 → 경비원 ...), else one of the plain ones; never a bus passenger's
        DriverSpec.Face face = spec.face(traits, r.nextDouble());
        String surname = spec.surnames().get(r.nextInt(spec.surnames().size()));
        return new Driver(0, owner, (face == null ? "직원" : face.label()) + " " + surname + "씨", face == null ? "driver" : face.id(),
                face == null ? null : face.skin(), g.id(), g.roll(r.nextDouble()), g.roll(r.nextDouble()), g.roll(r.nextDouble()), traits, 0, 0, 0, 0, 0,
                now(), 0);
    }


    /** 고용 공고: null = hired (the result comes in a message), else why not (a message key). */
    private String hire(Player p, MenuView v) {
        UUID u = p.getUniqueId();
        if (hiring.contains(u)) return "driver.busy";
        if (of(u).size() >= dorm(u)) return "driver.dorm-full";
        if (!core.economy().withdraw(u, spec.hirePrice(), HIRE)) return "driver.no-money";
        Driver d = draw(u, null);
        hiring.add(u);
        store.add(d).whenComplete((saved, err) -> sync(() -> {
            hiring.remove(u);
            if (err != null || saved == null) {
                core.economy().deposit(u, spec.hirePrice(), HIRE + "_refund");
                eco.getLogger().log(java.util.logging.Level.WARNING, "[직원] 고용 저장 실패", err);
                if (p.isOnline()) p.sendMessage(Lang.msg("driver.error"));
                return;
            }
            drivers.put(saved.id, saved);
            hired(p, saved);
            if (v != null && p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() == v) v.refresh();
        }));
        return null;
    }

    private void hired(Player p, Driver d) {
        DriverSpec.Grade g = grade(d);
        eco.getLogger().info("[직원] " + p.getName() + " 님이 " + g.name() + "급 " + d.name + " 고용 (" + d.traitCodes() + ")");
        if (!p.isOnline()) return;
        p.sendMessage(Lang.msg("driver.hired", "color", g.color(), "grade", g.name(), "name", d.name, "traits", traitWords(d)));
        p.playSound(p.getLocation(), g.announce() ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_VILLAGER_YES, 0.7f, 1.2f);
        if (g.announce()) Bukkit.broadcast(Lang.msg("driver.announce", "player", Names.mini(p), "color", g.color(), "grade", g.name(), "name", d.name));
    }

    // ------------------------------------------------------------------------------------------
    // Growing: 교육 · 연수 · 재교육 · 해고 · 숙소
    // ------------------------------------------------------------------------------------------

    private int books(Player p) {
        return Items.count(p.getInventory(), it -> spec.book().equals(Items.key(it)));
    }

    private int charms(Player p) {
        return Items.count(p.getInventory(), it -> spec.charm().equals(Items.key(it)));
    }

    /** 교육 one step: null = done (the outcome in `out`), else why not. */
    String educate(Player p, Driver d, boolean useCharm, String[] out) {
        if (d.edu >= spec.steps().size()) return "driver.edu-max";
        int to = d.edu + 1;
        if (to > spec.eduCap(level(d))) return "driver.edu-level";
        DriverSpec.Grade g = grade(d);
        long cost = spec.eduCost(g, to);
        int need = spec.eduBooks(to);
        if (books(p) < need) return "driver.no-books";
        if (!core.economy().withdraw(p.getUniqueId(), cost, EDU)) return "driver.no-money";
        Items.remove(p.getInventory(), it -> spec.book().equals(Items.key(it)), need);
        d.books += need;
        if (ThreadLocalRandom.current().nextDouble() < spec.eduChance(to)) {
            d.edu = to;
            out[0] = Lang.raw("driver.edu-ok", "to", to);
            p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.4f);
            if (to >= spec.steps().size()) Bukkit.broadcast(Lang.msg("driver.announce-max", "player", Names.mini(p), "name", d.name));
        } else {
            String r = "driver.edu-fail";
            if (to >= spec.dropFrom()) {
                if (useCharm && charms(p) > 0) {
                    Items.remove(p.getInventory(), it -> spec.charm().equals(Items.key(it)), 1);
                    r = "driver.edu-charmed";
                } else {
                    d.edu = Math.max(0, d.edu - 1);
                    r = "driver.edu-dropped";
                }
            }
            out[0] = Lang.raw(r, "to", to, "now", d.edu);
            p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.6f, 0.8f);
        }
        store.save(d);
        return null;
    }

    /** 연수: one stat rolled again in its grade's range, the higher kept. */
    String refine(Player p, Driver d, String stat, String[] out) {
        if (!DriverSpec.STATS.contains(stat)) return "driver.error";
        if (d.refines >= spec.refines()) return "driver.refine-none";
        DriverSpec.Grade g = grade(d);
        int need = spec.refineBooks(d.refines);
        if (books(p) < need) return "driver.no-books";
        if (!core.economy().withdraw(p.getUniqueId(), spec.refineCost(g), REFINE)) return "driver.no-money";
        Items.remove(p.getInventory(), it -> spec.book().equals(Items.key(it)), need);
        d.books += need;
        double before = d.stat(stat), roll = g.roll(ThreadLocalRandom.current().nextDouble());
        d.stat(stat, Math.max(before, roll));
        d.refines++;
        store.save(d);
        out[0] = Lang.raw(roll > before ? "driver.refined-up" : "driver.refined-same", "stat", statName(stat),
                "before", two(before), "after", two(d.stat(stat)));
        p.playSound(p.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.7f, 1.2f);
        return null;
    }

    /** 재교육: the trait at `pick` drawn again (a weak one stays weak), never one the driver has. */
    String retrain(Player p, Driver d, int pick, String[] out) {
        if (d.traits.isEmpty()) return "driver.retrain-none";
        int i = Math.floorMod(pick, d.traits.size());
        DriverSpec.Pick old = d.traits.get(i);
        List<DriverSpec.Pick> others = new ArrayList<>(d.traits);
        others.remove(i);
        others.add(old);   // never the same one again
        String id = spec.drawTrait(others, ThreadLocalRandom.current());
        if (id == null) return "driver.retrain-none";
        if (!core.economy().withdraw(p.getUniqueId(), spec.retrainCost(grade(d), d.retrains), RETRAIN)) return "driver.no-money";
        d.traits.set(i, new DriverSpec.Pick(id, old.weak()));
        d.retrains++;
        store.save(d);
        out[0] = Lang.raw("driver.retrained", "before", traitName(old), "after", traitName(d.traits.get(i)));
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.2f);
        return null;
    }

    /** 해고: gone, half the 교본 spent on it back (the inventory, the mailbox when it is full). */
    String fire(Player p, Driver d) {
        if (coDrivers != null && coDrivers.seated(d.id)) return "driver.fire-co";
        if (occupied(d)) return "driver.fire-busy";
        drivers.remove(d.id);
        store.delete(d.id);
        int back = (int) Math.floor(d.books * spec.fireRefund());
        if (back > 0) giveBooks(d.owner, back);
        eco.getLogger().info("[직원] " + p.getName() + " 님이 " + d.name + " (" + d.grade + ", +" + d.edu + ") 해고, 교본 " + back + "권 돌려줌");
        p.sendMessage(Lang.msg(back > 0 ? "driver.fired-books" : "driver.fired", "name", d.name, "books", back));
        return null;
    }

    /** 숙소 늘리기: one more slot. */
    private String growDorm(Player p) {
        UUID u = p.getUniqueId();
        int now = dorm(u);
        if (now >= spec.dormMax()) return "driver.dorm-max";
        if (!core.economy().withdraw(u, spec.dormPrice(), DORM)) return "driver.no-money";
        dorms.put(u, now + 1);
        store.dorm(u, now + 1);
        p.sendMessage(Lang.msg("driver.dorm-grown", "slots", now + 1));
        p.playSound(p.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.8f, 1.0f);
        return null;
    }

    private void giveBooks(UUID owner, int n) {
        while (n > 0) {
            int part = Math.min(64, n);
            n -= part;
            Items.create(spec.book(), part).ifPresent(it -> eco.mail().deliver(owner, it, "driver"));
        }
    }

    // ------------------------------------------------------------------------------------------
    // Dispatch
    // ------------------------------------------------------------------------------------------

    /** A vehicle a driver may take: a land vehicle with a bed of a generation the spec has (4; 5 later). */
    private VehicleSpec drivable(String item) {
        VehicleSpec s = core.vehicles() == null ? null : core.vehicles().specOf(item);
        if (s == null || s.water() != null || s.cargo() == null || !spec.drives(s.generation())) return null;
        return s;
    }

    /** each owner's semi trucks counted (README "5세대 대형 트럭"): {how many (-1: not counted yet), when asked} */
    private final Map<UUID, long[]> semis = new HashMap<>();
    /** owners seen with a 5th-generation vehicle that is no semi truck (탑차 · 트랙터: nothing lists them), since the start */
    private final Set<UUID> fifthSeen = new HashSet<>();

    /**
     * How many 5th-generation semi trucks an owner has: the last count, counted again in the background when it is older
     * than half a minute. Asked for at login and for whoever has a run out at the start, so it is there when a screen
     * opens; 0 until the first count is back.
     */
    int fifthGeneration(UUID owner) {
        return Math.max(0, semiCount(owner));
    }

    /** The same, -1 while the first count is not back yet. */
    private int semiCount(UUID owner) {
        long[] c = semis.get(owner);
        if ((c == null || now() - c[1] > 30_000) && core.vehicles() != null) {
            semis.put(owner, new long[]{c == null ? -1 : c[0], now()});
            core.vehicles().semisOf(owner).thenAccept(ids -> sync(() -> semis.put(owner, new long[]{ids.size(), now()})));
        }
        return c == null ? -1 : (int) c[0];
    }

    /** An owner's semi trucks changed (bought, given): counted again. */
    public void semisChanged(UUID owner) {
        long[] c = semis.remove(owner);
        if (c != null && c[0] >= 0) semis.put(owner, new long[]{c[0], 0});   // the old count until the new one is back
        fifthGeneration(owner);
    }

    /** An owner was seen with a vehicle of this generation (a sealed load listed, a run sent). */
    private void fifthSeen(UUID owner, int generation) {
        if (generation >= 5) fifthSeen.add(owner);
    }

    /** Whether an owner has a 5th-generation vehicle as far as known: a semi truck, a run out with one, one seen sealed. */
    private boolean hasFifth(UUID owner) {
        if (fifthGeneration(owner) > 0 || fifthSeen.contains(owner)) return true;
        for (DriverRun r : runs.values()) if (r.owner().equals(owner) && r.generation() >= 5) return true;
        return false;
    }

    /**
     * An owner's slots for runs of this generation's group. The semi trucks not counted yet (the moment after a login):
     * the most the spec gives, never a "no slot" that is not true.
     */
    int slotsOf(UUID owner, int generation) {
        int n = semiCount(owner);
        return spec.slots(DriverSpec.slotGroup(generation), n < 0 ? Integer.MAX_VALUE : n);
    }

    /** An owner's runs out or leaving now with vehicles of this generation's group. */
    int slotsUsed(UUID owner, int generation) {
        int group = DriverSpec.slotGroup(generation), used = 0;
        for (DriverRun r : runs.values()) if (r.owner().equals(owner) && DriverSpec.slotGroup(r.generation()) == group) used++;
        for (DriverRun r : pendingVehicles.values()) if (r.owner().equals(owner) && DriverSpec.slotGroup(r.generation()) == group) used++;
        return used;
    }

    /** How many more runs an owner may send now, over the generations they can use (배차 화면 "더 보낼 수 있는 차"). */
    int freeSlots(UUID owner) {
        int n = semiCount(owner);
        return spec.freeSlots(hasFifth(owner), n < 0 ? Integer.MAX_VALUE : n, slotsUsed(owner, 4), slotsUsed(owner, 5));
    }

    /** A driver's grade id, its care (as it works) and traits, for a contract (계약: A · S only). */
    public record Hauler(String grade, double care, List<DriverSpec.Pick> traits) {}

    /** Whether an owner has a free slot for a run with a vehicle of this generation. */
    boolean freeSlot(UUID owner, int generation) {
        return slotsUsed(owner, generation) < slotsOf(owner, generation);
    }

    /** A refusal in words: its message, with the numbers the ones about slots show. */
    String whyText(Player p, Hauled h, String why) {
        VehicleSpec vs = h == null ? null : drivable(h.item());
        int gen = vs == null ? 4 : vs.generation();
        return Lang.raw(why, "used", slotsUsed(p.getUniqueId(), gen), "all", slotsOf(p.getUniqueId(), gen));
    }

    /** Why this vehicle may not go with this driver now (a message key), or null. No driver given: the vehicle alone. */
    String refusal(Player p, Hauled h, Driver d) {
        String why = vehicleRefusal(p, h);
        if (why != null || d == null) return why;
        return crewRefusal(p, h, drivable(h.item()), d);
    }

    /** Why this vehicle may not go with any driver now (a message key), or null. */
    private String vehicleRefusal(Player p, Hauled h) {
        if (h == null) return "driver.why-gone";
        if (!h.owner().equals(p.getUniqueId())) return "driver.why-not-yours";
        if (drivable(h.item()) == null) return "driver.why-generation";
        if (pendingVehicles.containsKey(h.id()) || core.vehicles().isAway(h.id())) return "driver.busy";
        return eco.docks().driverRefusal(h);
    }

    /** Why this driver may not take a vehicle that may go (vs: its spec) now (a message key), or null. */
    private String crewRefusal(Player p, Hauled h, VehicleSpec vs, Driver d) {
        if (!d.owner.equals(p.getUniqueId())) return "driver.why-not-yours";
        if (d.busy() || pendingDrivers.contains(d.id)) return "driver.why-driver-busy";
        if (coDrivers != null && coDrivers.seated(d.id)) return "driver.why-co-seated";
        if (!freeSlot(p.getUniqueId(), vs.generation())) return "driver.why-no-slot";
        // 계약: only A · S drivers take a load with a contract on it
        CargoTrip t = eco.docks().trip(h.id());
        if (t != null && eco.contracts() != null && !eco.contracts().driverMay(t.id(), d.grade)) return "driver.why-contract-grade";
        // 위탁 운송: [수동] goods only by hand, [자동] ones only with a driver whose share meets their owner's minimum
        if (t != null && eco.consign() != null) {
            String no = eco.consign().driverRefusal(t, spec.ratio(vs.generation(), grade(d), stats(d)[1], d.edu));
            if (no != null) return no;
        }
        return null;
    }

    /** What one of an owner's drivers would make of a haul (위탁 운송 board): its share, pay factor, time and whether idle. */
    public record Offer(String name, String grade, String color, int edu, double ratio, double factor, long millis) {}

    /**
     * The owner's idle drivers, best share first, as they would haul something this far on a vehicle of this generation
     * (speed: its top speed, blocks/s): their 받는 비율, pay factor (흥정꾼, no luck) and the run's length.
     */
    public List<Offer> offers(UUID owner, int generation, double straight, double speed) {
        List<Offer> out = new ArrayList<>();
        if (!spec.drives(generation)) return out;
        for (Driver d : of(owner)) {
            if (occupied(d)) continue;
            DriverSpec.Grade g = grade(d);
            double[] st = stats(d);
            double ratio = spec.ratio(generation, g, st[1], d.edu);
            double time = spec.timeMultiplier(generation, g, st[0], d.edu, d.traits, straight, false, false);
            out.add(new Offer(d.name, g.name(), g.color(), d.edu, ratio, spec.payFactor(ratio, d.traits, false),
                    DriverSpec.runMillis(spec.roundTripMillis(straight, speed), time)));
        }
        out.sort(Comparator.comparingDouble(Offer::ratio).reversed());
        return out;
    }

    /**
     * The generation an owner's drivers are reckoned with on the boards and the cards: the highest the spec has with a
     * 5th-generation vehicle (a semi truck, or one seen sealed or on a run), else 4.
     */
    public int generationOf(UUID owner) {
        return hasFifth(owner) && spec.drives(5) ? 5 : 4;
    }

    /** What a run would be like: its share, its length (ms, before luck), what the owner would get, what selling it oneself pays. */
    record Estimate(double ratio, double time, long millis, long pay, long total) {}

    Estimate estimate(Hauled h, Driver d) {
        CargoTrip t = eco.docks().trip(h.id());
        VehicleSpec vs = drivable(h.item());
        if (t == null || vs == null) return null;
        DriverSpec.Grade g = grade(d);
        double[] st = stats(d);
        double ratio = spec.ratio(vs.generation(), g, st[1], d.edu);
        double time = spec.timeMultiplier(vs.generation(), g, st[0], d.edu, d.traits, t.straight(), night(t.terminal()), false);
        long ms = DriverSpec.runMillis(spec.roundTripMillis(t.straight(), vs.speed()), time);
        long total = dockPay(t);
        return new Estimate(ratio, time, ms, DriverSpec.share(total, spec.payFactor(ratio, d.traits, false)), total);
    }

    /** What driving it there yourself pays (the promise x the dock's road, no 장신구). */
    private long dockPay(CargoTrip t) {
        double road = eco.roads() != null ? dev.stsv.economy.road.RoadRewards.dock(eco.roads().characterOf(t.dock())) : 1;
        return Math.round(t.total() * road);
    }

    private boolean night(String terminal) {
        Dock t = eco.docks().terminal(terminal);
        World w = t == null ? null : Bukkit.getWorld(t.world());
        return w != null && spec.night(w.getTime());
    }

    /** Hands a sealed load to a driver: checked, the run stored, then the vehicle sent away. */
    void dispatch(Player p, long vehicle, long driverId, boolean together) {
        Driver d = drivers.get(driverId);
        Hauled h = core.vehicles() == null ? null : core.vehicles().hauled(vehicle);
        String why = d == null ? "driver.why-no-driver" : refusal(p, h, d);
        if (why != null) {
            p.sendMessage(Text.msg(whyText(p, h, why)));
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
            return;
        }
        CargoTrip t = eco.docks().trip(vehicle);
        Dock term = eco.docks().terminal(t.terminal());
        VehicleSpec vs = drivable(h.item());
        DriverSpec.Grade g = grade(d);
        double[] st = stats(d);
        boolean early = ThreadLocalRandom.current().nextDouble() < spec.luck().earlyChance(st[2]);
        double ratio = spec.ratio(vs.generation(), g, st[1], d.edu);
        double time = spec.timeMultiplier(vs.generation(), g, st[0], d.edu, d.traits, t.straight(), night(t.terminal()), early);
        long now = now(), eta = now + DriverSpec.runMillis(spec.roundTripMillis(t.straight(), vs.speed()), time);
        DriverRun draft = new DriverRun(0, p.getUniqueId(), d.id, vehicle, h.item(), vs.generation(), "dock", term == null ? t.terminal() : term.name(),
                t.dock(), t.id(), t.straight(), now, DriverRun.sellAt(now, eta), eta, ratio, time, DriverRun.Status.RUNNING, 0, 0);
        pendingDrivers.add(d.id);
        pendingVehicles.put(vehicle, draft);
        fifthSeen(p.getUniqueId(), vs.generation());
        String vehicleName = h.name();
        store.start(draft).whenComplete((run, err) -> sync(() -> {
            if (err != null || run == null) {
                pendingDrivers.remove(d.id);
                pendingVehicles.remove(vehicle);
                eco.getLogger().log(java.util.logging.Level.WARNING, "[직원] 운송 저장 실패", err);
                if (p.isOnline()) p.sendMessage(Lang.msg("driver.error"));
                return;
            }
            // checked again: the load may have changed or moved while the run was stored
            Hauled again = core.vehicles().hauled(vehicle);
            String no = again == null ? "driver.why-gone" : eco.docks().driverRefusal(again);
            boolean sent = no == null && core.vehicles().sendAway(vehicle, ok -> {
                pendingDrivers.remove(d.id);
                pendingVehicles.remove(vehicle);
                if (!Boolean.TRUE.equals(ok)) {
                    store.update(run.ended(DriverRun.Status.FAILED));
                    if (p.isOnline()) p.sendMessage(Lang.msg("driver.dispatch-failed"));
                    return;
                }
                runs.put(run.id(), run);
                d.run = run.id();
                store.save(d);
                if (eco.contracts() != null) eco.contracts().driverTook(t.id(), new Hauler(d.grade, stats(d)[1], d.traits));
                eco.getLogger().info("[직원] " + p.getName() + ": " + d.name + " 이(가) " + vehicleName + " #" + vehicle + " 을(를) 몰고 "
                        + run.terminal() + " → " + run.dock() + " (운송 #" + run.id() + ", 비율 " + pct(run.ratio()) + ", 시간 ×"
                        + String.format(Locale.ROOT, "%.2f", run.time()) + ", " + minutes(run.eta() - run.started()) + ")");
                if (p.isOnline()) {
                    p.sendMessage(Lang.msg("driver.dispatched", "name", d.name, "dock", run.dock(), "time", minutes(run.eta() - run.started()),
                            "sell", minutes(run.sell() - run.started())));
                    if (early) p.sendMessage(Lang.msg("driver.early"));
                    p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_CLOSE, 0.7f, 1.2f);
                    if (together) riders.expect(p, run.id());   // 같이 타기: seated as the car is made at the terminal
                }
            });
            if (!sent) {
                pendingDrivers.remove(d.id);
                pendingVehicles.remove(vehicle);
                store.update(run.ended(DriverRun.Status.FAILED));
                if (p.isOnline()) p.sendMessage(Lang.msg(no != null ? no : "driver.dispatch-failed"));
            }
        }));
    }

    // ------------------------------------------------------------------------------------------
    // The runs, by the clock
    // ------------------------------------------------------------------------------------------

    private void tick() {
        if (core.vehicles() == null) return;
        long now = now();
        for (DriverRun r : List.copyOf(runs.values())) {
            if (stepping.contains(r.id())) continue;
            if (!core.vehicles().isAway(r.vehicle())) {
                // never left (a crash between storing the run and sending the vehicle) or put back by hand: the run is over
                end(r, r.status() == DriverRun.Status.ARRIVED ? DriverRun.Status.RETURNED : DriverRun.Status.FAILED);
                continue;
            }
            if (r.status() == DriverRun.Status.RUNNING && now >= r.sell()) sell(r);
            else if (r.status() == DriverRun.Status.ARRIVED && now >= r.eta()) bringBack(r, false);
        }
    }

    /** Half way: the load sold at the dock, the owner paid, the driver's experience and 교본. */
    private void sell(DriverRun r) {
        Driver d = drivers.get(r.driver());
        List<DriverSpec.Pick> picks = d == null ? List.of() : d.traits;
        double luck = d == null ? 0 : stats(d)[2];
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        boolean lucky = rnd.nextDouble() < spec.luck().payChance(luck);
        double factor = spec.payFactor(r.ratio(), picks, lucky);
        String who = d == null ? "직원" : d.name;
        DockModule.Settled s = eco.docks().settleAway(r.vehicle(), r.trip(), pay -> DriverSpec.share(pay, factor), DOCK, "직원 " + who);
        if (s.outcome() != DockModule.Settle.SOLD) {
            fail(r, s.outcome());
            return;
        }
        int books = spec.books(luck, picks, rnd.nextDouble(), rnd.nextDouble(), rnd.nextDouble());
        DriverRun sold = r.sold(s.paid(), books);
        runs.put(r.id(), sold);
        store.update(sold);
        if (d != null) {
            int before = level(d);
            d.xp += spec.xpFor(r.straight(), picks);
            store.save(d);
            int after = level(d);
            if (after > before) eco.digest().tell(r.owner(), DIGEST, Lang.raw("driver.level-up", "name", d.name, "level", after,
                    "cap", spec.eduCap(after)));
        }
        if (books > 0) giveBooks(r.owner(), books);
        eco.digest().tell(r.owner(), DIGEST, Lang.raw(lucky ? "driver.sold-lucky" : "driver.sold", "name", who, "dock", s.dock(),
                "amount", EconomyModule.format(s.paid())) + (books > 0 ? Lang.raw("driver.sold-books", "books", books) : ""));
    }

    /** Nothing sold: the trip void where it can be, the vehicle back with its load, the owner told. */
    private void fail(DriverRun r, DockModule.Settle why) {
        Driver d = drivers.get(r.driver());
        String who = d == null ? "직원" : d.name;
        eco.getLogger().warning("[직원] 운송 #" + r.id() + " (" + who + ", #" + r.vehicle() + " → " + r.dock() + ") 팔지 못함: " + why);
        if (why == DockModule.Settle.NO_DOCK || why == DockModule.Settle.CHANGED) {
            eco.docks().voidSealed(r.vehicle(), r.trip(), "driver.voided", "직원 운송 실패: " + why);
        }
        eco.digest().tell(r.owner(), DIGEST, Lang.raw(why == DockModule.Settle.NO_DOCK ? "driver.failed-dock" : "driver.failed",
                "name", who, "dock", r.dock()));
        if (core.vehicles().isAway(r.vehicle())) bringBack(r, true);
        else end(r, DriverRun.Status.FAILED);
    }

    /** The end: the vehicle back in the terminal's car park (failed: the run marked FAILED). Tried again later if it cannot yet. */
    private void bringBack(DriverRun r, boolean failed) {
        Location at = parking(r);
        if (at == null) return;   // its world is not loaded: the next look
        stepping.add(r.id());
        boolean started = core.vehicles().returnFromAway(r.vehicle(), at, at.getYaw(), ok -> {
            stepping.remove(r.id());
            if (!Boolean.TRUE.equals(ok)) {
                eco.getLogger().warning("[직원] 운송 #" + r.id() + ": #" + r.vehicle() + " 을(를) 주차장에 세우지 못함 (다시 해 봄)");
                return;
            }
            end(r, failed ? DriverRun.Status.FAILED : DriverRun.Status.RETURNED);
            Driver d = drivers.get(r.driver());
            if (!failed) eco.digest().tell(r.owner(), DIGEST, Lang.raw("driver.back", "name", d == null ? "직원" : d.name, "terminal", r.terminal()));
        });
        if (!started) {
            stepping.remove(r.id());
            if (!core.vehicles().isAway(r.vehicle())) end(r, failed ? DriverRun.Status.FAILED : DriverRun.Status.RETURNED);
        }
    }

    /** A run over: stored, its driver free. */
    private void end(DriverRun r, DriverRun.Status s) {
        DriverRun done = (runs.containsKey(r.id()) ? runs.get(r.id()) : r).ended(s);
        if (riders != null) riders.finish(done, s != DriverRun.Status.RETURNED);   // whoever rides along gets off first
        runs.remove(r.id());
        waitingBay.remove(r.id());
        store.update(done);
        Driver d = drivers.get(r.driver());
        long ridden = riders == null ? 0 : riders.takeRidden(r.id());
        if (d != null && s == DriverRun.Status.RETURNED && ride != null) {
            // the owner rode along most of it: more 경력 (a source of its own: × on top of 성실's)
            double more = ride.rideBonus(spec.xpFor(r.straight(), d.traits), ridden, r.eta() - r.started());
            if (more > 0) {
                int before = level(d);
                d.xp += more;
                store.save(d);
                eco.digest().tell(r.owner(), DIGEST, Lang.raw("driver.ride-bonus", "name", d.name, "xp", Math.round(more)));
                int after = level(d);
                if (after > before) eco.digest().tell(r.owner(), DIGEST, Lang.raw("driver.level-up", "name", d.name, "level", after,
                        "cap", spec.eduCap(after)));
            }
        }
        if (d != null && d.run == r.id()) {
            d.run = 0;
            store.save(d);
        }
        eco.getLogger().info("[직원] 운송 #" + r.id() + " 끝: " + s + " (" + done.paid() + " G, 교본 " + done.books() + ")");
    }

    /**
     * Where a vehicle back from a run stands: the first free bay of its terminal's car park (the painted bays, nose in), the
     * first bay when all are taken; its terminal gone: where it was sent from. null while that world is not loaded.
     */
    private Location parking(DriverRun r) {
        Dock t = eco.docks().terminal(r.terminal());
        World w = t == null ? null : Bukkit.getWorld(t.world());
        if (t != null && w != null) {
            // a semi truck (5세대) parks across the back of the car park, in a bay of its length
            boolean semi = core.vehicles().isSemi(r.item());
            List<double[]> bays = semi ? semiBays(t) : parkingBays(t);
            double[] pick = null;
            for (double[] b : bays) {
                boolean free = !core.vehicles().occupied(w, b[0], b[2], 2.0);
                if (semi) for (double[] q : semiBayPoints(t, b)) free &= !core.vehicles().occupied(w, q[0], q[2], 2.0);
                if (free) {
                    pick = b;
                    break;
                }
            }
            if (pick == null) {
                // every bay taken: wait for one (looked at again every 20 s), never parked on top of another vehicle; after
                // a long wait the first bay all the same (a car park left full for good must not keep a run out forever)
                long since = waitingBay.computeIfAbsent(r.id(), k -> now());
                if (now() - since < BAY_WAIT) return null;
                pick = bays.getFirst();
            }
            waitingBay.remove(r.id());
            return new Location(w, pick[0], pick[1], pick[2], semi ? semiYaw(t) : Dock.yaw(t.facing()), 0);
        }
        VehicleStore.Row row = core.vehicles().awayRow(r.vehicle());
        if (row == null || row.pos() == null) return null;
        World from = Bukkit.getWorld(row.pos().world());
        return from == null ? null : new Location(from, row.pos().x(), row.pos().y(), row.pos().z(), row.pos().yaw(), 0);
    }

    /** How long a run back waits for a free car park bay before taking the first one all the same (ms). */
    static final long BAY_WAIT = 10 * 60_000L;

    /**
     * The semi trucks' bays of a terminal (world x, y, z of the head's centre): across the back of the car park (rows z 21.5
     * and 25.5, the head at x +4.5 facing the terminal's right), so a 14-block rig stands in the apron from x -10 to +7.5.
     */
    static List<double[]> semiBays(Dock t) {
        return List.of(t.world(4.5, 0, 21.5), t.world(4.5, 0, 25.5));
    }

    /** Points along a semi bay to find it free: the trailer's middle and its rear. */
    static List<double[]> semiBayPoints(Dock t, double[] bay) {
        double[] a = t.world(0, 0, 0), b = t.world(1, 0, 0);
        double dx = b[0] - a[0], dz = b[2] - a[2];
        return List.of(new double[]{bay[0] - dx * 5.6, bay[1], bay[2] - dz * 5.6}, new double[]{bay[0] - dx * 11, bay[1], bay[2] - dz * 11});
    }

    /** The way a semi parked in its bay faces: the terminal's right. */
    static float semiYaw(Dock t) {
        double[] a = t.world(0, 0, 0), b = t.world(1, 0, 0);
        return (float) Math.toDegrees(Math.atan2(-(b[0] - a[0]), b[2] - a[2]));
    }

    /** The car park's bays of a terminal (world x, y, z of each centre), left to right: between its painted lines. */
    static List<double[]> parkingBays(Dock t) {
        List<double[]> out = new ArrayList<>();
        for (int x = -10; x <= 10; x += 4) out.add(t.world(x, 0, 23));
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Text
    // ------------------------------------------------------------------------------------------

    static String statName(String stat) {
        return switch (stat) {
            case "driving" -> Lang.raw("driver.stat-driving");
            case "care" -> Lang.raw("driver.stat-care");
            default -> Lang.raw("driver.stat-luck");
        };
    }

    static String two(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    static String pct(double v) {
        return Math.round(v * 1000) / 10.0 + "%";
    }

    /** "12분", "1시간 5분" (at least 1분). */
    static String minutes(long ms) {
        long m = Math.max(1, Math.round(ms / 60000.0));
        return m >= 60 ? m / 60 + "시간" + (m % 60 == 0 ? "" : " " + m % 60 + "분") : m + "분";
    }

    /** "■■■■■□□□□□ 0.52". */
    static String bar(double v) {
        int n = (int) Math.round(Math.clamp(v, 0, 1) * 10);
        return "■".repeat(n) + "□".repeat(10 - n);
    }

    private String traitName(DriverSpec.Pick p) {
        DriverSpec.Trait t = spec.traits().get(p.id());
        String name = t == null ? p.id() : t.name();
        return p.weak() ? Lang.raw("driver.trait-weak", "name", name) : name;
    }

    String traitWords(Driver d) {
        if (d.traits.isEmpty()) return "-";
        List<String> out = new ArrayList<>();
        for (DriverSpec.Pick p : d.traits) out.add(traitName(p));
        return String.join(" · ", out);
    }

    private String status(Driver d) {
        if (coDrivers != null && coDrivers.seated(d.id)) return Lang.raw("driver.state-co");
        DriverRun r = runs.get(d.run);
        if (r == null) return pendingDrivers.contains(d.id) ? Lang.raw("driver.state-leaving") : Lang.raw("driver.state-idle");
        if (waitingBay.containsKey(r.id())) return Lang.raw("driver.state-bay", "terminal", r.terminal());
        boolean out = r.status() == DriverRun.Status.RUNNING;
        long left = (out ? r.sell() : r.eta()) - now();
        if (left <= 0) return Lang.raw(out ? "driver.state-out-soon" : "driver.state-back-soon", "dock", r.dock(), "terminal", r.terminal());
        return out ? Lang.raw("driver.state-out", "dock", r.dock(), "left", minutes(left))
                : Lang.raw("driver.state-back", "terminal", r.terminal(), "left", minutes(left));
    }

    /** A head with a driver's face (its skin: a texture key, " slim" after it for the slim model); none: a plain head. */
    static ItemStack head(String skin) {
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        if (skin == null || skin.isBlank()) return it;
        boolean slim = skin.endsWith(" slim");
        String key = slim ? skin.substring(0, skin.length() - 5).trim() : skin.trim();
        try {
            it.setData(io.papermc.paper.datacomponent.DataComponentTypes.PROFILE, io.papermc.paper.datacomponent.item.ResolvableProfile
                    .resolvableProfile().skinPatch(sp -> sp.body(net.kyori.adventure.key.Key.key(key))
                            .model(slim ? org.bukkit.profile.PlayerTextures.SkinModel.SLIM : org.bukkit.profile.PlayerTextures.SkinModel.CLASSIC)).build());
        } catch (RuntimeException e) {
            // (a bad key in drivers.yml: DriverScenes warns when it is drawn)
        }
        return it;
    }

    /** One decimal at most: "1.7", "2". */
    static String one(double v) {
        return DriverSpec.Trait.number(Math.round(v * 10) / 10.0);
    }

    /** "직접 팔 때의 44.8% 받음 · 시간은 1.7배": a driver with the highest generation its owner has. */
    private Component shareLine(Driver d) {
        DriverSpec.Grade g = grade(d);
        double[] st = stats(d);
        int gen = generationOf(d.owner);
        double time = Math.max(spec.timeFloor(), spec.baseTime(gen, g, st[0], d.edu) * (1 - spec.effect(d.traits, "time")));
        return Lang.item("driver.card-share", "pct", pct(spec.ratio(gen, g, st[1], d.edu)), "times", one(time));
    }

    ItemStack card(Driver d) {
        return card(d, null);
    }

    /**
     * A driver as a card: name in its grade's colour, the three stats as bars, traits, level and education, what it would
     * make of this load (배차: the vehicle picked) or its share with the owner's vehicles, what it is doing.
     */
    ItemStack card(Driver d, Hauled load) {
        DriverSpec.Grade g = grade(d);
        double[] st = stats(d);
        int lv = level(d);
        ItemStack it = head(d.skin());
        List<Component> lore = new ArrayList<>();
        lore.add(Lang.item("driver.card-stat", "stat", Lang.raw("driver.card-driving"), "bar", bar(st[0]), "v", two(st[0])));
        lore.add(Lang.item("driver.card-stat", "stat", Lang.raw("driver.card-care"), "bar", bar(st[1]), "v", two(st[1])));
        lore.add(Lang.item("driver.card-stat", "stat", Lang.raw("driver.card-luck"), "bar", bar(st[2]), "v", two(st[2])));
        lore.add(Lang.item("driver.card-traits", "traits", traitWords(d)));
        lore.add(Lang.item("driver.card-level", "level", lv, "edu", d.edu, "cap", spec.eduCap(lv)));
        Estimate e = load == null ? null : estimate(load, d);
        if (e != null) lore.add(Lang.item("driver.card-estimate", "amount", EconomyModule.format(e.pay()), "time", minutes(e.millis())));
        else lore.add(shareLine(d));
        lore.add(Text.item(status(d)));
        it.editMeta(m -> {
            m.itemName(Lang.item("driver.card-name", "color", g.color(), "grade", g.name(), "name", d.name));
            m.lore(lore);
            m.setMaxStackSize(1);
        });
        return it;
    }

    // ------------------------------------------------------------------------------------------
    // /직원: the list
    // ------------------------------------------------------------------------------------------

    public void open(Player p) {
        core.menus().open(p, MENU, new ListMenu());
    }

    /** Two clicks: the first only arms a button (for 5 s). */
    private static final class Armed {
        String action;
        long at;

        boolean on(String a, long now) {
            return a.equals(action) && now - at < 5000;
        }

        /** true = the second click (go); false = armed now. */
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

    private final class ListMenu implements MenuHandler {
        private final Armed armed = new Armed();
        private List<Long> shown = List.of();
        /** 조수석에 태우기: since when a click on a driver seats them (0: a click opens the driver) */
        long picking;

        private boolean picking() {
            return picking > 0 && now() - picking < 15_000;
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            UUID u = v.player().getUniqueId();
            return Map.of("have", String.valueOf(of(u).size()), "all", String.valueOf(dorm(u)));
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            List<Driver> mine = of(v.player().getUniqueId());
            List<Long> ids = new ArrayList<>();
            List<ItemStack> out = new ArrayList<>();
            // at the wheel of a vehicle: a right-click seats a driver beside them (조수석) or lets the one there out
            boolean driving = core.vehicles() != null && core.vehicles().drivenBy(v.player()) != null;
            for (Driver d : mine) {
                ids.add(d.id);
                ItemStack c = card(d);
                if (driving || picking()) {
                    String hint = coDrivers.seated(d.id) ? "driver.co-card-off" : picking() ? "driver.co-card-pick" : "driver.co-card-hint";
                    c.editMeta(m -> {
                        List<Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
                        lore.add(Lang.item(hint));
                        m.lore(lore);
                    });
                }
                out.add(c);
            }
            shown = ids;
            // nobody yet: a note in the first cell (a click on it does nothing: `shown` is empty)
            if (out.isEmpty()) out.add(pane(Material.PAPER, Lang.raw("driver.list-empty")));
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            if (index < 0 || index >= shown.size()) return;
            long id = shown.get(index);
            Player who = v.player();
            if (coDrivers.seated(id) && (picking() || click.isRightClick())) {
                picking = 0;
                coDrivers.leave(who.getUniqueId(), true);
                v.refresh();
                return;
            }
            if (picking() || (click.isRightClick() && core.vehicles() != null && core.vehicles().drivenBy(who) != null)) {
                picking = 0;
                Player p = who;
                String no = seatCo(p, id);
                if (no != null) {
                    p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
                    v.refresh();
                    v.fail(Lang.mm(no));
                    return;
                }
                Bukkit.getScheduler().runTask(eco, () -> p.closeInventory());
                return;
            }
            Bukkit.getScheduler().runTask(eco, () -> openDriver(v.player(), id));
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            Player p = v.player();
            UUID u = p.getUniqueId();
            List<Component> lore = new ArrayList<>();
            switch (b.action()) {
                case "driver:hire" -> {
                    lore.add(Lang.item("driver.hire-price", "price", EconomyModule.format(spec.hirePrice())));
                    lore.add(Lang.item("driver.hire-odds"));
                    lore.add(Lang.item("driver.hire-room", "have", of(u).size(), "all", dorm(u)));
                    lore.add(Lang.item("driver.hire-slots", "four", spec.slots(4, 0), "max", spec.slots(5, Integer.MAX_VALUE)));
                    if (armed.on("driver:hire", now())) lore.add(Lang.item("driver.confirm"));
                    if (of(u).isEmpty()) base.editMeta(m -> m.setEnchantmentGlintOverride(true));   // where to start
                }
                case "driver:dorm" -> {
                    int now = dorm(u);
                    if (now >= spec.dormMax()) lore.add(Lang.item("driver.dorm-max-lore", "all", now));
                    else lore.add(Lang.item("driver.dorm-lore", "all", now, "price", EconomyModule.format(spec.dormPrice()), "max", spec.dormMax()));
                    if (armed.on("driver:dorm", now())) lore.add(Lang.item("driver.confirm"));
                }
                case "driver:runs" -> {
                    List<DriverRun> mine = runsOf(u);
                    if (mine.isEmpty()) lore.add(Lang.item("driver.runs-none"));
                    for (DriverRun r : mine) lore.add(Text.item(runLine(r)));
                }
                case "driver:dispatch" -> lore.addAll(Lang.items("driver.dispatch-lore"));
                default -> {
                    return base;
                }
            }
            base.editMeta(m -> m.lore(lore));
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            switch (action) {
                case "driver:runs" -> {
                    // (the lines go to the chat: never behind the open menu)
                    Bukkit.getScheduler().runTask(eco, () -> {
                        p.closeInventory();
                        showRuns(p);
                    });
                    return;
                }
                case "driver:dispatch" -> {
                    Bukkit.getScheduler().runTask(eco, () -> openDispatch(p, 0, 0));
                    return;
                }
                case "driver:hire", "driver:dorm" -> {
                    if (!armed.click(action, now())) {
                        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
                        v.refresh();
                        return;
                    }
                    String no = action.equals("driver:hire") ? hire(p, v) : growDorm(p);
                    if (no != null) {
                        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
                        v.refresh();
                        v.fail(Lang.mm(no));
                        return;
                    }
                    v.refresh();
                }
                default -> { }
            }
        }
    }

    private String runLine(DriverRun r) {
        Driver d = drivers.get(r.driver());
        String who = d == null ? "직원" : d.name;
        double[] way = scenes == null ? null : scenes.progress(r, now());
        String done = way == null ? "-" : String.format("%,d", Math.round(way[0] / 100) * 100), all = way == null ? "-" : String.format("%,d", Math.round(way[1] / 100) * 100);
        return r.status() == DriverRun.Status.RUNNING
                ? Lang.raw("driver.run-out", "name", who, "dock", r.dock(), "left", minutes(r.sell() - now()), "done", done, "all", all)
                : Lang.raw(waitingBay.containsKey(r.id()) ? "driver.run-bay" : "driver.run-back", "name", who, "terminal", r.terminal(),
                "left", minutes(r.eta() - now()), "amount", EconomyModule.format(r.paid()), "done", done, "all", all);
    }

    /** A rider's bar: "구사장 · 서해행 · 3,200 / 7,000칸 · 7분 남음" (back: "… · 터미널행 …"). */
    String rideBar(DriverRun r) {
        Driver d = drivers.get(r.driver());
        String who = d == null ? "직원" : d.name;
        double[] way = scenes == null ? null : scenes.progress(r, now());
        String done = way == null ? "-" : String.format("%,d", Math.round(way[0] / 100) * 100), all = way == null ? "-" : String.format("%,d", Math.round(way[1] / 100) * 100);
        return r.status() == DriverRun.Status.RUNNING
                ? Lang.raw("driver.ride-bar", "name", who, "dock", r.dock(), "left", minutes(r.sell() - now()), "done", done, "all", all)
                : Lang.raw("driver.ride-bar-back", "name", who, "terminal", r.terminal(), "left", minutes(Math.max(0, r.eta() - now())), "done", done, "all", all);
    }

    // ------------------------------------------------------------------------------------------
    // 동승 · 조수석 (README "직원")
    // ------------------------------------------------------------------------------------------

    /** /직원 동승: into the passenger seat of my running driver's car nearby. */
    public void rideAlong(Player p) {
        riders.board(p);
    }

    /** /직원 조수석: the driver beside me gets out, or the list to pick one (sitting at the wheel of my own vehicle). */
    public void coDriverCommand(Player p) {
        if (coDrivers.of(p.getUniqueId()) != null) {
            coDrivers.leave(p.getUniqueId(), true);
            return;
        }
        if (core.vehicles() == null || core.vehicles().drivenBy(p) == null) {
            p.sendMessage(Lang.msg("driver.co-not-driving"));
            return;
        }
        ListMenu m = new ListMenu();
        m.picking = now();
        core.menus().open(p, MENU, m);
    }

    private String seatCo(Player p, long driver) {
        return coDrivers.seat(p, driver);
    }

    /** A contract load's loss cut from the 조수석 on this vehicle (cold: 냉장 전문, hazard: 위험물 전문); 0 = none. */
    public double coCut(long vehicle, String kind) {
        return coDrivers == null ? 0 : coDrivers.cut(vehicle, kind);
    }

    /** The 금고 전문 in this vehicle's 조수석 (they take the checkpoint's cargo check), or null. */
    public String coInspector(long vehicle) {
        return coDrivers == null ? null : coDrivers.inspector(vehicle);
    }

    /** 흥정꾼 in the 조수석: the share more the seller (its owner) gets at the dock for this vehicle's load; 0 = none. */
    public double coPay(long vehicle, UUID seller) {
        return coDrivers == null ? 0 : coDrivers.pay(vehicle, seller);
    }

    /** The owner sold this vehicle's load at a dock with a driver beside them: its share of a run's 경력. */
    public void coSold(long vehicle, UUID seller, double straight) {
        Driver d = coDrivers == null ? null : coDrivers.sold(vehicle, seller);
        if (d == null || !drivers.containsKey(d.id)) return;
        int before = level(d);
        double xp = ride.coXp(spec, straight, d.traits);
        d.xp += xp;
        store.save(d);
        Player p = Bukkit.getPlayer(seller);
        if (p != null) p.sendMessage(Lang.msg("driver.co-xp", "name", d.name, "xp", Math.round(xp)));
        int after = level(d);
        if (after > before) eco.digest().tell(d.owner, DIGEST, Lang.raw("driver.level-up", "name", d.name, "level", after, "cap", spec.eduCap(after)));
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        if (riders != null) riders.quit(e.getPlayer());
        if (coDrivers != null) coDrivers.leave(e.getPlayer().getUniqueId(), false);
    }

    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        if (riders != null) riders.join(e.getPlayer());
        fifthGeneration(e.getPlayer().getUniqueId());   // their semi trucks counted before they open a screen
    }

    public void showRuns(Player p) {
        List<DriverRun> mine = runsOf(p.getUniqueId());
        if (mine.isEmpty()) {
            p.sendMessage(Lang.msg("driver.runs-none"));
            return;
        }
        p.sendMessage(Lang.msg("driver.runs", "count", mine.size()));
        for (DriverRun r : mine) p.sendMessage(Text.mm(runLine(r)));
    }

    // ------------------------------------------------------------------------------------------
    // One driver
    // ------------------------------------------------------------------------------------------

    void openDriver(Player p, long id) {
        Driver d = drivers.get(id);
        if (d == null || !d.owner.equals(p.getUniqueId())) {
            open(p);
            return;
        }
        core.menus().open(p, DETAIL, new DetailMenu(id));
    }

    private final class DetailMenu implements MenuHandler {
        private final long id;
        private final Armed armed = new Armed();
        private boolean useCharm = true;
        private int traitPick;

        DetailMenu(long id) {
            this.id = id;
        }

        private Driver driver(Player p) {
            Driver d = drivers.get(id);
            return d != null && d.owner.equals(p.getUniqueId()) ? d : null;
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            Driver d = driver(v.player());
            return Map.of("name", d == null ? "-" : d.name, "charm", Lang.raw(!useCharm ? "driver.charm-off"
                    : charms(v.player()) > 0 ? "driver.charm-on" : "driver.charm-on-none"));
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            Player p = v.player();
            Driver d = driver(p);
            if (d == null) return base;
            DriverSpec.Grade g = grade(d);
            List<Component> lore = new ArrayList<>();
            String a = b.action();
            if (b.key() == 'S') return card(d);
            switch (a) {
                case "driver:edu" -> {
                    if (d.edu >= spec.steps().size()) lore.add(Lang.item("driver.edu-max-lore"));
                    else {
                        int to = d.edu + 1, gen = generationOf(d.owner);
                        double[] st = stats(d);
                        // what one more step is worth with the owner's own vehicles: of a load that sells for 100,000
                        lore.add(Lang.item("driver.edu-line", "to", to,
                                "now", EconomyModule.format(DriverSpec.share(100_000, spec.payFactor(gen, g, st[1], d.edu, d.traits, false))),
                                "next", EconomyModule.format(DriverSpec.share(100_000, spec.payFactor(gen, g, st[1], to, d.traits, false)))));
                        double faster = spec.eduTimeCut(gen, g, st[0], d.edu, to);
                        if (faster >= 0.0005) lore.add(Lang.item("driver.edu-time", "pct", one(faster * 100)));
                        lore.add(Lang.item("driver.cost-line", "cost", EconomyModule.format(spec.eduCost(g, to)), "books", spec.eduBooks(to),
                                "have", books(p)));
                        lore.add(Lang.item("driver.chance-line", "chance", Math.round(spec.eduChance(to) * 100),
                                "drop", Lang.raw(to >= spec.dropFrom() ? "driver.drop-yes" : "driver.drop-no")));
                        if (to > spec.eduCap(level(d))) lore.add(Lang.item("driver.edu-cap", "need", spec.levelForEdu(to), "level", level(d)));
                    }
                }
                case "driver:retrain" -> {
                    if (d.traits.isEmpty()) lore.add(Lang.item("driver.retrain-none-lore"));
                    else {
                        DriverSpec.Pick pick = d.traits.get(Math.floorMod(traitPick, d.traits.size()));
                        lore.add(Lang.item("driver.retrain-line", "trait", traitName(pick)));
                        lore.add(Lang.item("driver.cost-line2", "cost", EconomyModule.format(spec.retrainCost(g, d.retrains))));
                        if (d.traits.size() > 1) lore.add(Lang.item("driver.retrain-pick"));
                    }
                }
                case "driver:charm" -> lore.add(Lang.item("driver.charm-line", "have", charms(p)));
                case "driver:fire" -> {
                    int back = (int) Math.floor(d.books * spec.fireRefund());
                    if (back > 0) lore.add(Lang.item("driver.fire-line", "books", back));
                    if (coDrivers.seated(d.id)) lore.add(Lang.item("driver.fire-co"));
                    else if (occupied(d)) lore.add(Lang.item("driver.fire-busy-lore"));
                }
                case "driver:dispatch" -> {
                    lore.addAll(Lang.items("driver.dispatch-lore"));
                    if (d.busy() || pendingDrivers.contains(d.id)) lore.add(Lang.item("driver.dispatch-busy-lore"));
                }
                case "driver:codrive" -> {
                    if (coDrivers.seated(d.id)) lore.add(Lang.item("driver.co-off-lore"));
                    else {
                        String effects = coDrivers.effectWords(d);
                        lore.add(Lang.item("driver.co-lore"));
                        lore.add(Lang.item("driver.co-effects", "effects", effects.isEmpty() ? Lang.raw("driver.co-eff-none") : effects));
                        if (d.busy()) lore.add(Lang.item("driver.co-busy-lore"));
                    }
                }
                case "" -> {
                    switch (b.key()) {
                        case 'p' -> {
                            int lv = level(d);
                            lore.add(Lang.item("driver.xp-line", "level", lv, "max", spec.maxLevel()));
                            if (lv < spec.maxLevel()) lore.add(Lang.item("driver.xp-next", "xp", Math.round(d.xp), "next", Math.round(spec.xpFor(lv + 1))));
                            int[] next = spec.nextCap(lv);
                            if (next == null) lore.add(Lang.item("driver.xp-cap-last", "cap", spec.eduCap(lv)));
                            else lore.add(Lang.item("driver.xp-cap", "cap", spec.eduCap(lv), "next", next[0], "nextCap", next[1]));
                            // (받는 돈 · 시간 with the owner's vehicles: here since the 조수석 button took its cell)
                            lore.add(shareLine(d));
                        }
                        case 'q' -> {
                            for (DriverSpec.Pick pick : d.traits) {
                                DriverSpec.Trait t = spec.traits().get(pick.id());
                                lore.add(Lang.item("driver.trait-line", "name", traitName(pick), "desc", t == null ? "" : t.describe(pick.weak())));
                            }
                            if (d.traits.isEmpty()) lore.add(Lang.item("driver.trait-none"));
                        }
                        default -> {
                            return base;
                        }
                    }
                }
                default -> {
                    if (a.startsWith("driver:refine:")) {
                        String stat = a.substring("driver:refine:".length());
                        lore.add(Lang.item("driver.refine-line", "v", two(d.stat(stat)), "lo", two(g.lo()), "hi", two(g.hi())));
                        lore.add(Lang.item("driver.refine-left", "left", Math.max(0, spec.refines() - d.refines), "all", spec.refines()));
                        if (d.refines < spec.refines()) lore.add(Lang.item("driver.cost-line", "cost", EconomyModule.format(spec.refineCost(g)),
                                "books", spec.refineBooks(d.refines), "have", books(p)));
                    } else return base;
                }
            }
            if (armed.on(a, now())) lore.add(Lang.item("driver.confirm"));
            base.editMeta(m -> m.lore(lore));
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            Driver d = driver(p);
            if (action.equals("driver:back") || d == null) {
                Bukkit.getScheduler().runTask(eco, () -> open(p));
                return;
            }
            switch (action) {
                case "driver:charm" -> {
                    useCharm = !useCharm;
                    v.refresh();
                    return;
                }
                case "driver:dispatch" -> {
                    Bukkit.getScheduler().runTask(eco, () -> openDispatch(p, 0, id));
                    return;
                }
                case "driver:codrive" -> {
                    if (coDrivers.seated(d.id)) {
                        coDrivers.leave(p.getUniqueId(), true);
                        v.refresh();
                        return;
                    }
                    String no = seatCo(p, d.id);
                    if (no != null) {
                        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
                        v.refresh();
                        v.fail(Lang.mm(no));
                        return;
                    }
                    Bukkit.getScheduler().runTask(eco, () -> p.closeInventory());
                    return;
                }
                case "driver:retrain" -> {
                    if (click.isRightClick() && d.traits.size() > 1) {
                        traitPick = Math.floorMod(traitPick + 1, d.traits.size());
                        v.refresh();
                        return;
                    }
                }
                default -> { }
            }
            if (!action.equals("driver:edu") && !action.equals("driver:retrain") && !action.equals("driver:fire") && !action.startsWith("driver:refine:")) return;
            // what cannot be done is said at the first click: nothing to confirm
            String never = null;
            if (action.equals("driver:edu") && d.edu < spec.steps().size() && d.edu + 1 > spec.eduCap(level(d))) never = "driver.edu-level";
            else if (action.equals("driver:fire") && coDrivers.seated(d.id)) never = "driver.fire-co";
            else if (action.equals("driver:fire") && occupied(d)) never = "driver.fire-busy";
            if (never != null) {
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
                v.fail(Lang.mm(never, "need", spec.levelForEdu(d.edu + 1), "level", level(d)));
                return;
            }
            if (!armed.click(action, now())) {
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
                v.refresh();
                return;
            }
            String[] out = new String[1];
            String no;
            if (action.equals("driver:edu")) no = educate(p, d, useCharm, out);
            else if (action.equals("driver:retrain")) no = retrain(p, d, traitPick, out);
            else if (action.equals("driver:fire")) {
                no = fire(p, d);
                if (no == null) {
                    Bukkit.getScheduler().runTask(eco, () -> open(p));
                    return;
                }
            } else no = refine(p, d, action.substring("driver:refine:".length()), out);
            if (no != null) {
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
                v.refresh();
                v.fail(Lang.mm(no, "need", spec.levelForEdu(Math.min(d.edu + 1, spec.steps().size())), "level", level(d)));
                return;
            }
            v.refresh();
            if (out[0] != null) {
                p.sendMessage(Lang.msg("driver.result", "name", d.name, "text", out[0]));
                v.toast(true, Text.mm(out[0]));
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // 배차 (the terminal's 기사 사무소, /직원 배차)
    // ------------------------------------------------------------------------------------------

    static final int D_VEHICLES = 0, D_DRIVERS = 18, D_INFO = 45, D_TOGETHER = 47, D_CONFIRM = 49, D_BACK = 52, D_CANCEL = 53;

    /** The dispatch screen: the owner's sealed loads standing in a terminal's bay (top), their drivers (middle), confirm. */
    final class Dispatch implements InventoryHolder {
        final List<Long> vehicles = new ArrayList<>(), crew = new ArrayList<>();
        long vehicle, driver;
        /** the driver was picked by hand (or asked for): kept whichever vehicle is picked next, busy or not (the screen says why not) */
        boolean chosen;
        /** 같이 타기: the owner rides along in the passenger seat from the terminal */
        boolean together;
        Inventory inventory;

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    /** Opens the dispatch screen, with this vehicle and driver picked when given (0 = none). */
    public void openDispatch(Player p, long vehicle) {
        openDispatch(p, vehicle, 0);
    }

    void openDispatch(Player p, long vehicle, long driver) {
        Dispatch s = new Dispatch();
        for (Hauled h : eco.docks().sealedInBays(p.getUniqueId())) if (s.vehicles.size() < 18) s.vehicles.add(h.id());
        if (vehicle > 0 && !s.vehicles.contains(vehicle) && core.vehicles().hauled(vehicle) != null) s.vehicles.addFirst(vehicle);
        for (Driver d : of(p.getUniqueId())) s.crew.add(d.id);
        s.vehicle = vehicle > 0 ? vehicle : s.vehicles.size() == 1 ? s.vehicles.getFirst() : 0;
        Driver want = driver > 0 ? drivers.get(driver) : null;
        if (want != null && want.owner.equals(p.getUniqueId())) {
            s.driver = driver;
            s.chosen = true;
        } else autoPick(s, p);
        s.inventory = Bukkit.createInventory(s, 54, Lang.mm("driver.dispatch-title"));
        drawDispatch(s, p);
        p.openInventory(s.inventory);
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.6f, 1.1f);
    }

    /**
     * Picks the driver for the screen: of those who may take the picked vehicle now, the one who would bring the most for
     * it (the sooner back of two the same). No vehicle picked, or one that cannot go at all: the idle driver with the best
     * share. Nobody: none.
     */
    private void autoPick(Dispatch s, Player p) {
        Hauled h = s.vehicle > 0 ? core.vehicles().hauled(s.vehicle) : null;
        VehicleSpec vs = h == null ? null : drivable(h.item());
        boolean real = h != null && vehicleRefusal(p, h) == null;
        int gen = vs != null ? vs.generation() : generationOf(p.getUniqueId());
        Driver best = null;
        double bestPay = -1, bestTime = 0;
        for (long id : s.crew) {
            Driver d = drivers.get(id);
            if (d == null || occupied(d)) continue;
            double pay, time = 0;
            if (real) {
                if (crewRefusal(p, h, vs, d) != null) continue;
                Estimate e = estimate(h, d);
                pay = e == null ? 0 : e.pay();
                time = e == null ? 0 : e.millis();
            } else pay = spec.payFactor(gen, grade(d), stats(d)[1], d.edu, d.traits, false);
            if (best == null || pay > bestPay || (pay == bestPay && time < bestTime)) {
                best = d;
                bestPay = pay;
                bestTime = time;
            }
        }
        s.driver = best == null ? 0 : best.id;
    }

    private static ItemStack pane(Material m, String name) {
        return named(new ItemStack(m), name);
    }

    private static ItemStack named(ItemStack s, String name) {
        s.editMeta(meta -> {
            meta.itemName(Text.item(name));
            meta.setMaxStackSize(1);
        });
        return s;
    }

    /** Whether the player stands too far from this load to be picked up by its car as it leaves (같이 타기). */
    private static boolean tooFarToRide(Player p, Hauled h) {
        if (h == null || h.world() == null) return false;
        double[] c = h.centre();
        return !p.getWorld().equals(h.world()) || p.getLocation().distance(new Location(h.world(), c[0], c[1], c[2])) > DriverRiders.PICKUP;
    }

    private void drawDispatch(Dispatch s, Player p) {
        Inventory inv = s.inventory;
        inv.clear();
        for (int i = 36; i < 54; i++) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE, " "));
        if (s.vehicles.isEmpty()) inv.setItem(4, pane(Material.BARRIER, Lang.raw("driver.dispatch-no-vehicle")));
        for (int i = 0; i < s.vehicles.size(); i++) {
            long id = s.vehicles.get(i);
            Hauled h = core.vehicles().hauled(id);
            CargoTrip t = eco.docks().trip(id);
            boolean on = id == s.vehicle;
            VehicleSpec vs = h == null ? null : drivable(h.item());
            if (vs != null && p.getUniqueId().equals(h.owner())) fifthSeen(p.getUniqueId(), vs.generation());
            // the vehicle's own item as its icon (the picked one glints)
            ItemStack icon = named(h == null ? new ItemStack(Material.MINECART) : Items.create(h.item(), 1).orElseGet(() -> new ItemStack(Material.MINECART)),
                    Lang.raw(on ? "driver.vehicle-on" : "driver.vehicle", "vehicle", h == null ? "#" + id : h.name()));
            List<Component> lore = new ArrayList<>();
            if (t != null) {
                lore.add(Lang.item("driver.vehicle-trip", "terminal", t.terminal(), "dock", t.dock(), "far", String.format("%,d", Math.round(t.straight()))));
                lore.add(Lang.item("driver.vehicle-total", "total", EconomyModule.format(dockPay(t))));
            }
            String why = vehicleRefusal(p, h);
            if (why != null) lore.add(Lang.item("driver.vehicle-no", "why", whyText(p, h, why)));
            icon.editMeta(m -> {
                m.lore(lore);
                if (on) m.setEnchantmentGlintOverride(true);
            });
            inv.setItem(D_VEHICLES + i, icon);
        }
        Hauled h = s.vehicle > 0 ? core.vehicles().hauled(s.vehicle) : null;
        Driver d = s.driver > 0 ? drivers.get(s.driver) : null;
        VehicleSpec picked = h == null ? null : drivable(h.item());
        String vehicleNo = h == null ? "driver.why-pick-vehicle" : vehicleRefusal(p, h);
        if (s.crew.isEmpty()) inv.setItem(22, pane(Material.BARRIER, Lang.raw("driver.dispatch-no-driver")));
        for (int i = 0; i < Math.min(18, s.crew.size()); i++) {
            Driver c = drivers.get(s.crew.get(i));
            if (c == null) continue;
            // what each would make of the picked load, and why this one cannot take it
            ItemStack card = card(c, h);
            String no = vehicleNo == null ? crewRefusal(p, h, picked, c) : null;
            boolean on = c.id == s.driver;
            if (no != null || on) card.editMeta(m -> {
                if (no != null) {
                    List<Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
                    lore.add(Lang.item("driver.vehicle-no", "why", whyText(p, h, no)));
                    m.lore(lore);
                }
                if (on) m.setEnchantmentGlintOverride(true);
            });
            inv.setItem(D_DRIVERS + i, card);
        }
        ItemStack info = pane(Material.WRITABLE_BOOK, Lang.raw("driver.dispatch-info"));
        List<Component> infoLore = new ArrayList<>(Lang.items("driver.dispatch-info-lore", "free", freeSlots(p.getUniqueId())));
        info.editMeta(m -> m.lore(infoLore));
        inv.setItem(D_INFO, info);
        inv.setItem(D_BACK, pane(Material.ARROW, Lang.raw("driver.dispatch-back")));
        inv.setItem(D_CANCEL, pane(Material.BARRIER, Lang.raw("driver.dispatch-cancel")));
        // 같이 타기: only from the terminal (the car picks them up as it leaves)
        boolean far = tooFarToRide(p, h);
        if (far) s.together = false;
        ItemStack together = pane(s.together ? Material.SADDLE : Material.LEATHER, Lang.raw(s.together ? "driver.together-on" : "driver.together-off"));
        together.editMeta(m -> {
            List<Component> lore = new ArrayList<>(Lang.items("driver.together-lore"));
            if (far) lore.add(Lang.item("driver.together-far"));
            m.lore(lore);
            if (s.together) m.setEnchantmentGlintOverride(true);
        });
        inv.setItem(D_TOGETHER, together);
        String why = vehicleNo != null ? vehicleNo : d == null ? "driver.why-pick-driver" : crewRefusal(p, h, picked, d);
        if (why == null) {
            Estimate e = estimate(h, d);
            ItemStack ok = pane(Material.EMERALD_BLOCK, Lang.raw("driver.dispatch-confirm", "name", d.name));
            if (e != null) ok.editMeta(m -> m.lore(List.of(
                    Lang.item("driver.estimate-pay", "amount", EconomyModule.format(e.pay()), "total", EconomyModule.format(e.total())),
                    Lang.item("driver.estimate-time", "time", minutes(e.millis()), "sell", minutes(e.millis() / 2)),
                    Lang.item("driver.estimate-note"))));
            inv.setItem(D_CONFIRM, ok);
        } else {
            ItemStack no = pane(Material.GRAY_DYE, Lang.raw("driver.dispatch-cannot"));
            no.editMeta(m -> m.lore(List.of(Lang.item("driver.vehicle-no", "why", whyText(p, h, why)))));
            inv.setItem(D_CONFIRM, no);
        }
    }

    @EventHandler
    public void onDispatchClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Dispatch s)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        int slot = e.getSlot();
        if (slot >= D_VEHICLES && slot < D_VEHICLES + s.vehicles.size() && slot < D_DRIVERS) {
            s.vehicle = s.vehicles.get(slot - D_VEHICLES);
            if (!s.chosen) autoPick(s, p);   // the best driver for this one
        } else if (slot >= D_DRIVERS && slot < D_DRIVERS + Math.min(18, s.crew.size())) {
            s.driver = s.crew.get(slot - D_DRIVERS);
            s.chosen = true;
        } else if (slot == D_CANCEL) {
            p.closeInventory();
            return;
        } else if (slot == D_BACK) {
            Bukkit.getScheduler().runTask(eco, () -> open(p));
            return;
        } else if (slot == D_TOGETHER) {
            Hauled h = s.vehicle > 0 ? core.vehicles().hauled(s.vehicle) : null;
            if (!s.together && tooFarToRide(p, h)) {
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
                drawDispatch(s, p);
                return;
            }
            s.together = !s.together;
        } else if (slot == D_CONFIRM) {
            if (s.vehicle <= 0 || s.driver <= 0) return;
            long v = s.vehicle, d = s.driver;
            boolean together = s.together;
            p.closeInventory();
            Bukkit.getScheduler().runTask(eco, () -> dispatch(p, v, d, together));
            return;
        } else return;
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
        drawDispatch(s, p);
    }

    @EventHandler
    public void onDispatchDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Dispatch) e.setCancelled(true);
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 직원 (= /관리자 기사)
    // ------------------------------------------------------------------------------------------

    private void admin() {
        dev.stsv.core.command.AdminRegistry.Completer complete = (s, a) -> a.length == 1 ? List.of("지급", "목록", "운송", "끝내기", "교본")
                : a.length == 2 && !a[0].equals("끝내기") ? Players.complete(s, a[1])
                : a.length == 2 ? runs.keySet().stream().map(String::valueOf).toList()
                : a.length == 3 && a[0].equals("지급") ? new ArrayList<>(spec.grades().keySet())
                : a.length == 3 && a[0].equals("교본") ? List.of("10", "50", "100") : List.of();
        String usage = "지급 <플레이어> <등급> | 목록 <플레이어> | 운송 <플레이어> | 끝내기 <운송번호> | 교본 <플레이어> <개수>";
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "직원", usage,
                "직원: 등급(C·B·A·S)의 직원 주기 (숙소 무시) / 그 사람의 직원 / 운송 중 · 최근 운송 / 운송을 지금 끝내기 (팔고 바로 돌아옴) / 운전 교본 주기",
                this::command, complete);
        // the old name still works
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "기사", usage, "/관리자 직원 과 같음 (옛 이름)", this::command, complete);
    }

    private void command(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "" : a[0];
        if (sub.equals("끝내기")) {
            long id;
            try {
                id = a.length > 1 ? Long.parseLong(a[1]) : -1;
            } catch (NumberFormatException e) {
                id = -1;
            }
            DriverRun r = runs.get(id);
            if (r == null) {
                s.sendMessage(Lang.msg("driver.admin-no-run", "id", a.length > 1 ? a[1] : "?"));
                return;
            }
            runs.put(id, r.dueNow(now()));
            tick();
            DriverRun after = runs.get(id);
            if (after != null && after.status() == DriverRun.Status.ARRIVED && !stepping.contains(id)) tick();   // sold just now: back now too
            s.sendMessage(Lang.msg("driver.admin-ended", "id", id));
            return;
        }
        if (a.length < 2 || !List.of("지급", "목록", "운송", "교본").contains(sub)) {
            s.sendMessage(Text.msg("<red>/관리자 직원 지급 <플레이어> <등급> | 목록 <플레이어> | 운송 <플레이어> | 끝내기 <운송번호> | 교본 <플레이어> <개수>"));
            return;
        }
        Players.find(a[1], found -> {
            if (found.isEmpty()) {
                s.sendMessage(Lang.msg("driver.admin-no-player", "player", a[1]));
                return;
            }
            UUID u = found.get();
            switch (sub) {
                case "지급" -> {
                    String g = a.length > 2 ? a[2].toUpperCase(Locale.ROOT) : "";
                    if (!spec.grades().containsKey(g)) {
                        s.sendMessage(Lang.msg("driver.admin-grade", "grades", String.join(", ", spec.grades().keySet())));
                        return;
                    }
                    Driver d = draw(u, g);
                    store.add(d).whenComplete((saved, err) -> sync(() -> {
                        if (err != null || saved == null) {
                            s.sendMessage(Lang.msg("driver.error"));
                            return;
                        }
                        drivers.put(saved.id, saved);
                        s.sendMessage(Lang.msg("driver.admin-given", "player", Players.name(u), "grade", g, "name", saved.name,
                                "traits", traitWords(saved)));
                        eco.getLogger().info("[직원] " + s.getName() + " 님이 " + Players.accountName(u) + " 에게 " + g + "급 " + saved.name + " 지급");
                        Player t = Bukkit.getPlayer(u);
                        if (t != null) t.sendMessage(Lang.msg("driver.hired", "color", grade(saved).color(), "grade", g, "name", saved.name,
                                "traits", traitWords(saved)));
                    }));
                }
                case "목록" -> {
                    List<Driver> list = of(u);
                    s.sendMessage(Lang.msg("driver.admin-list", "player", Players.name(u), "count", list.size(), "all", dorm(u)));
                    for (Driver d : list) {
                        double[] st = stats(d);
                        s.sendMessage(Lang.mm("driver.admin-line", "id", d.id, "grade", d.grade, "name", d.name, "driving", two(st[0]),
                                "care", two(st[1]), "luck", two(st[2]), "traits", traitWords(d), "level", level(d), "edu", d.edu,
                                "run", d.run == 0 ? "-" : "#" + d.run));
                    }
                }
                case "운송" -> {
                    List<DriverRun> open = runsOf(u);
                    s.sendMessage(Lang.msg("driver.admin-runs", "player", Players.name(u), "count", open.size()));
                    for (DriverRun r : open) s.sendMessage(Text.mm("<gray>#" + r.id() + " " + runLine(r)));
                    store.latest(u, 10).thenAccept(rs -> sync(() -> {
                        for (DriverRun r : rs) {
                            if (r.status().open()) continue;
                            s.sendMessage(Lang.mm("driver.admin-run-done", "id", r.id(), "status", r.status().name(), "dock", r.dock(),
                                    "amount", EconomyModule.format(r.paid()), "books", r.books()));
                        }
                    }));
                }
                case "교본" -> {
                    int n;
                    try {
                        n = a.length > 2 ? Integer.parseInt(a[2]) : 0;
                    } catch (NumberFormatException e) {
                        n = 0;
                    }
                    if (n <= 0 || n > 10000) {
                        s.sendMessage(Text.msg("<red>/관리자 직원 교본 <플레이어> <개수 1~10000>"));
                        return;
                    }
                    giveBooks(u, n);
                    s.sendMessage(Lang.msg("driver.admin-books", "player", Players.name(u), "count", n));
                }
                default -> { }
            }
        });
    }
}
