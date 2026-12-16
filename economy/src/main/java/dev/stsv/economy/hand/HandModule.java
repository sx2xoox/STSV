package dev.stsv.economy.hand;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.content.CustomItem;
import dev.stsv.core.furniture.Furniture;
import dev.stsv.core.furniture.FurnitureBehavior;
import dev.stsv.core.furniture.FurnitureBreakEvent;
import dev.stsv.core.furniture.FurniturePlaceEvent;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.core.world.WorldRules;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.fishing.FishSpec;
import dev.stsv.economy.land.Land;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 일꾼 (hands.yml, 3.200.0): workers made from 계약서 of the 신화 상점 (/신화). A worker lives in a 일꾼 숙소 of its owner's; it
 * works at the speed of a vanilla player with good tools (채광: stone dug for ores; 낚시: three rods at the nearest water; 농사: the
 * ripe plants of its 범위), tires after its 에너지's hours and rests in the 숙소 for a 휴게시간, and fills the 창고 of its work
 * standing around the 숙소 (곳간 · 어창 · 광차; it waits while that is full). Its level comes from the hours it worked; each level
 * of two brings a stat point (손놀림 · 수완 · 에너지). One worker of each work an owner.
 *
 * <p>Everything is worked out by the clock every few seconds whether anyone is near or not ({@link #settle}): ores and fish by
 * the time; a farm takes its real ripe plants where they are loaded, the plugin's own crops by their state anywhere, and counts
 * what the vanilla plants of columns nobody is near would have given. Where a player is near, {@link HandShow} shows it.
 */
public final class HandModule extends EcoModule {

    public static final String CHOOSE = "economy:staff_choose", DORM_MENU = "economy:hand_dorm", WORKER_MENU = "economy:hand_worker",
            FILTER_MENU = "economy:hand_filter", ZONES_MENU = "economy:hand_zones", GRANARY = "economy:hand_granary",
            TANK = "economy:hand_tank", CART = "economy:hand_ore_cart";
    public static final String FARM = HandSpec.FARM, FISH = HandSpec.FISH, MINE = HandSpec.MINE;
    /** a 창고 item's tier (kept when it is picked up) */
    public static final NamespacedKey TIER = new NamespacedKey("economy", "hand_bin_tier");
    /** a 범위 말뚝's worker (its id) */
    public static final NamespacedKey STAKE_FOR = new NamespacedKey("economy", "hand_stake_for");
    static final String DORM_BEHAVIOR = "economy:hand_dorm", ENTRANCE_BEHAVIOR = "economy:hand_entrance";
    static final String UPGRADE = "hand_bin_upgrade", RESPEC = "hand_respec";
    static final List<String> ADMIN = List.of("계약서", "목록", "레벨", "깨우기", "재우기", "지우기");
    /** every worker is worked out this often (ticks) */
    static final long TICK = 100;
    /** a long time is worked out in steps of at most this (ms): a rest begins at most a step late */
    static final long STEP = 600_000;
    /** a fisher with no water looks again this often (ms) */
    static final long WATER_AGAIN = 30_000;

    private HandSpec spec = HandSpec.NONE;
    private HandStore store;
    private HandFarm farm;
    private HandShow show;
    private HandMenus menus;
    private final Set<Long> dirty = new HashSet<>();
    private final Map<Long, String> states = new HashMap<>();
    private final Map<Long, Long> waterTry = new HashMap<>();
    private final Map<UUID, Corner> corners = new HashMap<>();
    private final Random rnd = new Random();

    /** The first corner of a 범위 being marked. */
    private record Corner(long worker, String world, int x, int y, int z) {
    }

    public HandModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "economy-hands";
    }

    @Override
    protected void start() {
        load();
        store = new HandStore(core.db());
        store.init();
        farm = new HandFarm(this);
        show = new HandShow(this);
        menus = new HandMenus(this);
        register();
        long now = now();
        for (HandStore.Worker w : store.workers()) if (w.last <= 0) w.last = now;
        every(TICK, this::tick);
        every(2, this::fast);
        every(20, () -> menus.live());
        every(1200, this::flush);
        admin();
        eco.onReset(() -> {
            show.hideAll();
            farm.clear();
            store.reset();
        });
        eco.getLogger().info("일꾼 " + store.workers().size() + "명 · 숙소 " + store.dorms().size() + "채 · 창고 " + store.bins().size() + "개");
    }

    @Override
    protected void stop() {
        if (store == null) return;
        long now = now();
        for (HandStore.Worker w : store.workers()) settle(w, now);
        for (HandStore.Worker w : store.workers()) store.save(w);
        dirty.clear();
        show.hideAll();
    }

    @Override
    public void reload() {
        load();
        register();
    }

    private void load() {
        List<String> problems = new ArrayList<>();
        spec = HandSpec.parse(eco.data("hands.yml"), problems);
        problems.forEach(p -> eco.getLogger().warning("[hands.yml] " + p));
    }

    private void register() {
        core.furniture().registerBehavior(DORM_BEHAVIOR, new DormBehavior());
        core.furniture().registerBehavior(ENTRANCE_BEHAVIOR, new EntranceBehavior());
        for (HandSpec.Job j : spec.jobs().values()) core.furniture().registerBehavior(binBehavior(j), new BinBehavior(j));
    }

    static String binBehavior(HandSpec.Job j) {
        return "economy:hand_bin_" + j.id();
    }

    public HandSpec spec() {
        return spec;
    }

    public HandStore store() {
        return store;
    }

    EcoPlugin eco() {
        return eco;
    }

    STSVPlugin core() {
        return core;
    }

    HandFarm farm() {
        return farm;
    }

    HandShow show() {
        return show;
    }

    HandMenus menus() {
        return menus;
    }

    long clock() {
        return now();
    }

    HandSpec.Job job(String id) {
        return spec.job(id);
    }

    void dirty(HandStore.Worker w) {
        dirty.add(w.id);
    }

    /** /직원: first the choice between the company's staff and the workers. */
    public void choose(Player p) {
        menus.choose(p);
    }

    // ------------------------------------------------------------------------------------------ where a worker works

    /** A worker's 숙소, the world it is in, the 창고 and 갱도 입구 around it, and why it cannot work now (null: it can). */
    static final class Place {
        HandStore.Dorm dorm;
        World world;
        HandStore.Bin bin;
        HandStore.Entrance entrance;
        String blocker;
        boolean full;
    }

    Place place(HandStore.Worker w, HandSpec.Job j) {
        Place p = new Place();
        p.dorm = store.dorm(w.dorm);
        if (p.dorm == null) {
            p.blocker = "no-dorm";
            return p;
        }
        World world = Bukkit.getWorld(p.dorm.world());
        if (world == null || !world.getUID().equals(p.dorm.worldId())) {
            p.blocker = "no-dorm";
            return p;
        }
        p.world = world;
        Land land = eco.land().at(new Location(world, p.dorm.x(), p.dorm.y(), p.dorm.z()));
        if (land == null || !land.allows(w.owner) || eco.land().empty(land)) {
            p.blocker = "land";
            return p;
        }
        p.bin = binNear(p.dorm, w.owner, j.id());
        if (p.bin == null) {
            p.blocker = "no-bin";
            return p;
        }
        if (MINE.equals(j.id())) {
            p.entrance = entranceNear(p.dorm, w.owner);
            if (p.entrance == null) {
                p.blocker = "no-entrance";
                return p;
            }
        }
        if (FISH.equals(j.id()) && w.water == null) {
            p.blocker = "no-water";
            return p;
        }
        if (FARM.equals(j.id()) && w.zones.isEmpty()) {
            p.blocker = "no-zone";
            return p;
        }
        if (full(p.bin, j, w)) {
            p.blocker = "full";
            p.full = true;
        }
        return p;
    }

    private boolean near(HandStore.Dorm d, String world, int x, int y, int z) {
        int r = spec.near();
        return d.world().equals(world) && Math.abs(x - d.x()) <= r && Math.abs(z - d.z()) <= r && Math.abs(y - d.y()) <= r;
    }

    /** The owner's 창고 of a work nearest a 숙소 (within `near`), or null. */
    HandStore.Bin binNear(HandStore.Dorm d, UUID owner, String job) {
        HandStore.Bin best = null;
        double bestD = Double.MAX_VALUE;
        for (HandStore.Bin b : store.bins()) {
            if (!b.job.equals(job) || !b.owner.equals(owner) || !near(d, b.world, b.x, b.y, b.z)) continue;
            double dd = sq(b.x - d.x()) + sq(b.y - d.y()) + sq(b.z - d.z());
            if (dd < bestD) {
                bestD = dd;
                best = b;
            }
        }
        return best;
    }

    HandStore.Entrance entranceNear(HandStore.Dorm d, UUID owner) {
        HandStore.Entrance best = null;
        double bestD = Double.MAX_VALUE;
        for (HandStore.Entrance e : store.entrances()) {
            if (!e.owner().equals(owner) || !near(d, e.world(), e.x(), e.y(), e.z())) continue;
            double dd = sq(e.x() - d.x()) + sq(e.y() - d.y()) + sq(e.z() - d.z());
            if (dd < bestD) {
                bestD = dd;
                best = e;
            }
        }
        return best;
    }

    private static double sq(double v) {
        return v * v;
    }

    /** The worker a 창고 fills for: its owner's worker of that work living near it, or null. */
    HandStore.Worker workerOf(HandStore.Bin b) {
        HandStore.Worker w = store.of(b.owner, b.job);
        if (w == null) return null;
        HandStore.Dorm d = store.dorm(w.dorm);
        return d != null && near(d, b.world, b.x, b.y, b.z) ? w : null;
    }

    // ------------------------------------------------------------------------------------------ the 창고

    /** What a 창고 holds: its tier's hours of its owner's worker of that work (stat points counted; a plain worker without one). */
    long capacity(HandStore.Bin b, HandSpec.Job j) {
        return capacity(b, j, store.of(b.owner, j.id()));
    }

    long capacity(HandStore.Bin b, HandSpec.Job j, HandStore.Worker w) {
        return spec.capacity(j, b.tier, w == null ? 0 : w.speed, w == null ? 0 : w.luck);
    }

    boolean full(HandStore.Bin b, HandSpec.Job j, HandStore.Worker w) {
        return b.count() >= capacity(b, j, w);
    }

    double fill(HandStore.Bin b, HandSpec.Job j) {
        return Math.min(1, b.count() / (double) Math.max(1, capacity(b, j)));
    }

    /**
     * Puts into a 창고 what fits (a 곳간's seeds always: kept apart, a stack of each, the rest thrown away). If not all of it
     * fits, `it` keeps the rest and the answer is false.
     */
    boolean put(HandStore.Bin b, HandSpec.Job j, HandStore.Worker w, ItemStack it) {
        if (it == null || it.isEmpty()) return true;
        if (FARM.equals(j.id()) && core.crops() != null && core.crops().seedOnly(it)) {
            for (ItemStack have : b.seeds) {
                if (have.isSimilar(it)) {
                    have.setAmount(Math.min(have.getMaxStackSize(), have.getAmount() + it.getAmount()));
                    return true;
                }
            }
            ItemStack one = it.clone();
            one.setAmount(Math.min(one.getMaxStackSize(), one.getAmount()));
            b.seeds.add(one);
            return true;
        }
        long room = capacity(b, j, w) - b.count();
        if (room <= 0) return false;
        int n = (int) Math.min(room, it.getAmount());
        b.stock.merge(Items.key(it), (long) n, Long::sum);
        if (n >= it.getAmount()) return true;
        it.setAmount(it.getAmount() - n);
        return false;
    }

    /** Puts a count of an item id (ores): what fits; the answer is how many went in. */
    long put(HandStore.Bin b, HandSpec.Job j, HandStore.Worker w, String id, long n) {
        long room = capacity(b, j, w) - b.count();
        long in = Math.max(0, Math.min(room, n));
        if (in > 0) b.stock.merge(id, in, Long::sum);
        return in;
    }

    // ------------------------------------------------------------------------------------------ the clock

    private void tick() {
        long now = now();
        for (HandStore.Worker w : store.workers()) {
            if (FISH.equals(w.job)) water(w, now);
            settle(w, now);
        }
    }

    /** Every other tick: the farms are read a little, the workers near players move. */
    private void fast() {
        long now = now();
        List<HandStore.Worker> farmers = new ArrayList<>();
        for (HandStore.Worker w : store.workers()) {
            if (FARM.equals(w.job) && !w.resting && !w.zones.isEmpty() && store.dorm(w.dorm) != null) farmers.add(w);
        }
        farm.scan(farmers, now);
        show.tick(now);
    }

    private void flush() {
        if (store == null) return;
        for (Long id : List.copyOf(dirty)) {
            HandStore.Worker w = store.worker(id);
            if (w != null) store.save(w);
        }
        dirty.clear();
    }

    long workMs(HandStore.Worker w) {
        return (long) (spec.energy().workMinutes(w.energy) * 60_000);
    }

    long restMs(HandStore.Worker w) {
        return (long) (spec.energy().restMinutes(w.energy) * 60_000);
    }

    /** Works a worker out up to now: its rests, its work (by the clock, or the farm's plants), its level. */
    void settle(HandStore.Worker w, long now) {
        HandSpec.Job j = job(w.job);
        if (w.last <= 0 || w.last > now || j == null) {
            w.last = now;
            return;
        }
        long t = w.last;
        Place p = null;
        boolean changed = false;
        String state = "work";
        HandFarm.Field f = FARM.equals(j.id()) ? farm.field(w) : null;
        Map<String, Long> made = new LinkedHashMap<>();
        int farmDone = 0;
        for (int guard = 0; t < now && guard < 2000; guard++) {
            if (w.resting) {
                state = "rest";
                if (w.restUntil <= t) {
                    w.resting = false;
                    w.workLeft = workMs(w);
                    changed = true;
                    continue;
                }
                t = Math.min(now, w.restUntil);
                if (f != null) f.at = t;
                continue;
            }
            if (w.workLeft <= 0) {
                rest(w, t);
                changed = true;
                continue;
            }
            if (p == null) p = place(w, j);
            if (p.blocker != null) {
                state = p.blocker;
                if (f != null) f.at = now;
                break;
            }
            state = "work";
            long span = Math.min(now - t, STEP);
            if (!FARM.equals(j.id())) span = (long) Math.max(1, Math.min(span, Math.ceil(w.workLeft)));
            double used;
            if (MINE.equals(j.id())) used = mine(w, j, p, span, made);
            else if (FISH.equals(j.id())) used = fish(w, j, p, span, made);
            else {
                int before = farmDone;
                farmDone += farmWork(w, j, p, f, t, t + span, made);
                used = (farmDone - before) / Math.max(1e-9, spec.perHour(j, w.speed)) * 3_600_000.0;
            }
            spend(w, j, used);
            t += span;
            if (p.full) {
                state = "full";
                break;
            }
        }
        if (f != null && "work".equals(state) && farmDone == 0 && f.budget >= Math.max(3, spec.perHour(j, w.speed) / 60.0) - 1e-6) {
            state = "wait-crop";
        }
        w.last = now;
        states.put(w.id, state);
        if (!made.isEmpty()) {
            if (p != null && p.bin != null) store.save(p.bin);
            if (eco.work() != null) eco.work().automated(w.owner, made);
        }
        if (changed) store.save(w);
        else dirty.add(w.id);
    }

    /** Begins a 휴게시간 at this time. */
    void rest(HandStore.Worker w, long at) {
        w.resting = true;
        w.workLeft = 0;
        w.restUntil = at + restMs(w);
    }

    /** What a worker shows: work, rest, or why it waits (hand.state.<key>). */
    String state(HandStore.Worker w) {
        if (w.resting) return "rest";
        return states.getOrDefault(w.id, "work");
    }

    /** Uses up work time (ms): the 에너지 left goes down, the hours worked and the level go up. */
    void spend(HandStore.Worker w, HandSpec.Job j, double ms) {
        if (ms <= 0) return;
        w.workLeft -= ms;
        w.worked += ms / 3_600_000.0;
        double[] lv = spec.levelFor(w.worked);
        int level = (int) lv[0];
        w.xp = lv[1];
        if (level > w.level) {
            int before = spec.points(w.level);
            w.level = level;
            store.save(w);
            Player o = Bukkit.getPlayer(w.owner);
            if (o != null) {
                boolean point = spec.points(level) > before;
                o.sendMessage(Lang.msg(point ? "hand.level-up-point" : "hand.level-up", "name", w.name, "job", j.name(), "level", level));
                o.playSound(o.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.3f);
            }
            show.relabel(w);
        }
    }

    /** Free stat points. */
    int free(HandStore.Worker w) {
        return Math.max(0, spec.points(w.level) - w.spent());
    }

    // ------------------------------------------------------------------------------------------ 채광

    private double mine(HandStore.Worker w, HandSpec.Job j, Place p, long span, Map<String, Long> made) {
        double blocks = spec.perHour(j, w.speed) * span / 3_600_000.0 + w.carry;
        long n = (long) Math.floor(blocks);
        w.carry = blocks - n;
        if (n <= 0) return span;
        List<HandSpec.Ore> ores = new ArrayList<>(j.ores());
        Collections.shuffle(ores, rnd);
        double twice = spec.twice(w.luck);
        Map<String, Long> got = new LinkedHashMap<>();
        for (HandSpec.Ore o : ores) {
            long hits = binomial(n, o.perBlock(), rnd);
            String id = Items.normalize(o.item());
            if (hits <= 0 || filtered(w.off, o.item())) continue;   // a kind filtered out: dug and left
            long amount = drops(hits, o.min(), o.max(), rnd);
            long again = binomial(hits, twice, rnd);
            if (again > 0) amount += drops(again, o.min(), o.max(), rnd);
            long in = put(p.bin, j, w, id, amount);
            if (in > 0) {
                made.merge(id, in, Long::sum);
                got.merge(id, in, Long::sum);
            }
            if (in < amount) {
                p.full = true;
                break;
            }
        }
        if (!got.isEmpty()) show.mined(w, got);
        return span;
    }

    /**
     * Whether a worker's filter turned a kind off. The filter screen keeps a kind as hands.yml writes it ("coal"), what is
     * made is keyed by item id ("minecraft:coal"): either spelling counts (3.202.0 and before compared only the item id,
     * so an ore turned off was still brought in).
     */
    static boolean filtered(Set<String> off, String kind) {
        if (off.isEmpty()) return false;
        if (off.contains(kind) || off.contains(Items.normalize(kind))) return true;
        return kind.startsWith("minecraft:") && off.contains(kind.substring("minecraft:".length()));
    }

    /** Successes in n tries of chance p. */
    static long binomial(long n, double p, Random r) {
        if (n <= 0 || p <= 0) return 0;
        if (p >= 1) return n;
        if (n < 64) {
            long k = 0;
            for (long i = 0; i < n; i++) if (r.nextDouble() < p) k++;
            return k;
        }
        double mean = n * p;
        if (mean < 24) {
            double l = Math.exp(-mean), prod = r.nextDouble();
            long k = 0;
            while (prod > l && k < n) {
                k++;
                prod *= r.nextDouble();
            }
            return k;
        }
        long k = Math.round(mean + Math.sqrt(mean * (1 - p)) * r.nextGaussian());
        return Math.clamp(k, 0, n);
    }

    /** The drops of so many ores, each min..max. */
    static long drops(long hits, int min, int max, Random r) {
        if (hits <= 0) return 0;
        if (max <= min) return hits * min;
        if (hits < 256) {
            long n = 0;
            for (long i = 0; i < hits; i++) n += min + r.nextInt(max - min + 1);
            return n;
        }
        double width = max - min + 1;
        double mean = hits * (min + max) / 2.0, sd = Math.sqrt(hits * (width * width - 1) / 12.0);
        return Math.clamp(Math.round(mean + sd * r.nextGaussian()), hits * min, hits * max);
    }

    // ------------------------------------------------------------------------------------------ 낚시

    /** The moment a worker's fish is caught at: any (no fish of a time of day, as a 통발's). */
    static final FishSpec.Moment ANY_TIME = new FishSpec.Moment(6000, false, false, 4);

    private double fish(HandStore.Worker w, HandSpec.Job j, Place p, long span, Map<String, Long> made) {
        FishSpec fs = eco.fishing() == null ? null : eco.fishing().spec();
        if (fs == null || fs.rarities().size() < 4) return span;
        double catches = spec.perHour(j, w.speed) * span / 3_600_000.0 + w.carry;
        int n = (int) Math.floor(catches);
        w.carry = catches - n;
        double rare = outsider(), twice = spec.twice(w.luck);
        List<FishSpec.Rarity> rarities = new ArrayList<>(fs.rarities().values());
        for (int i = 0; i < n; i++) {
            FishSpec.Rarity tier = fs.tier(rare, rnd);
            ItemStack it;
            FishSpec.Species s = null;
            if (tier.index() == 2 && rnd.nextDouble() < fs.pearlChance(w.water.habitat())) {
                it = Items.create("economy:pearl", 1).orElse(null);
            } else {
                s = fs.pick(w.water.habitat(), ANY_TIME, tier, rnd);
                it = s == null ? null : Items.create(s.item(), 1).orElse(null);
            }
            if (it == null) continue;
            int index = s == null ? tier.index() : rarities.indexOf(fs.rarities().get(s.rarity()));
            if (p.bin.release && index == 0) {
                show.caught(w, it, -1);   // let go
                continue;
            }
            if (rnd.nextDouble() < twice) it.setAmount(2);
            ItemStack shown = it.clone();
            int amount = it.getAmount();
            boolean all = put(p.bin, j, w, it);
            int in = all ? amount : amount - it.getAmount();
            if (in > 0) made.merge(Items.key(shown), (long) in, Long::sum);
            show.caught(w, shown, index);
            if (index >= 3 && s != null) legend(w, s);
            if (!all) {
                p.full = true;
                return span * (i + 1) / (double) Math.max(1, n);
            }
        }
        return span;
    }

    /** A plain player's chance of a rare or legend bite (jobs.yml fisher finds.outsider). */
    private double outsider() {
        var fisher = eco.jobs().spec().jobs().get("fisher");
        return fisher == null || fisher.finds() == null ? 0.01 : fisher.finds().outsider();
    }

    private void legend(HandStore.Worker w, FishSpec.Species s) {
        eco.getLogger().info("[일꾼] " + Players.accountName(w.owner) + " 님의 " + w.name + " 이(가) 전설 " + s.name() + " 낚음");
        Player o = Bukkit.getPlayer(w.owner);
        if (o != null) {
            o.sendMessage(Lang.msg("hand.legend", "name", w.name, "fish", s.name()));
            o.playSound(o.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.2f);
        }
    }

    /** A fisher's water: looked for while it has none (its 숙소's chunk loaded), and let go when it is no water any more. */
    private void water(HandStore.Worker w, long now) {
        HandStore.Dorm d = store.dorm(w.dorm);
        if (d == null) return;
        World world = Bukkit.getWorld(d.world());
        if (world == null) return;
        if (w.water != null) {
            if (world.getName().equals(w.water.world()) && world.isChunkLoaded(w.water.x() >> 4, w.water.z() >> 4)
                    && world.getBlockAt(w.water.x(), w.water.y(), w.water.z()).getType() != Material.WATER) {
                w.water = null;
                store.save(w);
                show.forget(w);
            }
            return;
        }
        if (!world.isChunkLoaded(d.x() >> 4, d.z() >> 4) || now - waterTry.getOrDefault(w.id, 0L) < WATER_AGAIN) return;
        waterTry.put(w.id, now);
        HandSpec.Job j = job(w.job);
        if (j == null) return;
        HandStore.Water found = HandWater.find(world, d.x(), d.y(), d.z(), j.reach(), j.waterMin(), w.owner, eco.land());
        if (found == null) return;
        w.water = found;
        store.save(w);
        Player o = Bukkit.getPlayer(w.owner);
        if (o != null) o.sendMessage(Lang.msg("hand.water-found", "name", w.name, "water", habitatName(found.habitat()),
                "x", found.x(), "y", found.y(), "z", found.z()));
    }

    /** Looks for a fisher's water again (the screen's button). */
    void waterAgain(HandStore.Worker w) {
        w.water = null;
        waterTry.remove(w.id);
        show.forget(w);
        store.save(w);
        water(w, now());
    }

    /** The water at this block (fish.yml habitat), as a 통발's: underground where its surface sees no sky. */
    static String habitatAt(Block b) {
        Block top = b;
        for (int i = 0; i < 64 && top.getRelative(org.bukkit.block.BlockFace.UP).getType() == Material.WATER; i++) {
            top = top.getRelative(org.bukkit.block.BlockFace.UP);
        }
        World w = b.getWorld();
        boolean underground = top.getLightFromSky() == 0 && top.getY() < w.getSeaLevel() - 8;
        return FishSpec.habitat(b.getBiome().getKey().asString(), underground);
    }

    String habitatName(String habitat) {
        FishSpec.Group g = eco.fishing() == null ? null : eco.fishing().spec().groups().get(habitat);
        return g == null ? habitat : g.name();
    }

    // ------------------------------------------------------------------------------------------ 농사

    /**
     * A farm's work from `from` to `to`: its harvests made as the time allows (a second a plant at 0 points): the plugin's crops
     * by their state where nobody is near, the real ripe plants of loaded columns (when no actor takes them), and the counted
     * growth of the vanilla plants of columns nobody is near. Harvests made.
     */
    private int farmWork(HandStore.Worker w, HandSpec.Job j, Place p, HandFarm.Field f, long from, long to, Map<String, Long> made) {
        double rate = spec.perHour(j, w.speed);
        accrue(f, rate, to);
        int done = 0;
        List<HandFarm.Target> list = new ArrayList<>(farm.awayTargets(f));
        if (!show.farming(w)) list.addAll(farm.loadedTargets(f));
        for (HandFarm.Target t : list) {
            if (f.budget < 1 || p.full) break;
            if (harvest(w, j, p, f, t, made)) done++;
        }
        int cap = farm.awayPlants(f);
        f.virt = Math.min(cap, f.virt + farm.growth(w, j, f) * Math.max(0, to - from) / 3_600_000.0);
        if (f.virt >= 1 && f.budget >= 1 && !p.full) {
            Map<String, Double> kinds = farm.growthByKind(w, j, f);
            double total = 0;
            for (double v : kinds.values()) total += v;
            while (f.virt >= 1 && f.budget >= 1 && !p.full && total > 0) {
                String kind = pick(kinds, total);
                f.virt -= 1;
                f.budget -= 1;
                done++;
                boolean twice = rnd.nextDouble() < spec.twice(w.luck);
                for (ItemStack it : HandFarm.counted(kind, rnd)) {
                    if (twice) it.setAmount(it.getAmount() * 2);
                    if (!keep(w, j, p, it, made)) break;
                }
            }
        }
        return done;
    }

    private static void accrue(HandFarm.Field f, double rate, long to) {
        if (to <= f.at) return;
        double cap = Math.max(3, rate / 60.0);
        if (f.at > 0) f.budget = Math.min(cap, f.budget + rate * (to - f.at) / 3_600_000.0);
        f.at = to;
    }

    private String pick(Map<String, Double> weights, double total) {
        double x = rnd.nextDouble() * total;
        String last = null;
        for (Map.Entry<String, Double> e : weights.entrySet()) {
            last = e.getKey();
            x -= e.getValue();
            if (x <= 0) return last;
        }
        return last;
    }

    /** Takes a ripe target into the 창고 (수완 may double it; never the seeds). */
    private boolean harvest(HandStore.Worker w, HandSpec.Job j, Place p, HandFarm.Field f, HandFarm.Target t, Map<String, Long> made) {
        List<ItemStack> got = new ArrayList<>();
        boolean took = farm.take(t, got::add);
        farm.drop(f, t);
        if (!took) return false;
        f.budget -= 1;
        boolean twice = rnd.nextDouble() < spec.twice(w.luck);
        for (ItemStack it : got) {
            if (twice && !(core.crops() != null && core.crops().seedOnly(it))) it.setAmount(it.getAmount() * 2);
            if (!keep(w, j, p, it, made)) break;
        }
        return true;
    }

    private boolean keep(HandStore.Worker w, HandSpec.Job j, Place p, ItemStack it, Map<String, Long> made) {
        // the job's yield (농사 0.85): each thing kept at that chance; the seeds kept apart are never cut
        if (j.yield() < 1 && !(core.crops() != null && core.crops().seedOnly(it))) {
            long kept = binomial(it.getAmount(), j.yield(), rnd);
            if (kept <= 0) return true;
            it.setAmount((int) kept);
        }
        ItemStack copy = it.clone();
        int amount = it.getAmount();
        boolean all = put(p.bin, j, w, it);
        int in = all ? amount : amount - it.getAmount();
        if (in > 0) made.merge(Items.key(copy), (long) in, Long::sum);
        if (!all) p.full = true;
        return all;
    }

    /**
     * The actor's harvest (a player is near and sees it): the target it walked to, if the worker may take one now (its time
     * allows: the same pace as when nobody looks). False if not.
     */
    boolean harvestLive(HandStore.Worker w, HandFarm.Target t) {
        HandSpec.Job j = job(w.job);
        if (j == null || w.resting || w.workLeft <= 0) return false;
        Place p = place(w, j);
        if (p.blocker != null) return false;
        HandFarm.Field f = farm.field(w);
        double rate = spec.perHour(j, w.speed);
        accrue(f, rate, now());
        if (f.budget < 1) return false;
        Map<String, Long> made = new LinkedHashMap<>();
        if (!harvest(w, j, p, f, t, made)) return false;
        spend(w, j, 3_600_000.0 / Math.max(1e-9, rate));
        if (w.workLeft <= 0) {
            rest(w, now());
            store.save(w);
        }
        dirty.add(w.id);
        if (!made.isEmpty()) {
            store.save(p.bin);
            if (eco.work() != null) eco.work().automated(w.owner, made);
        }
        return true;
    }

    /** May the actor take a harvest now (its pace)? */
    boolean mayHarvest(HandStore.Worker w) {
        HandSpec.Job j = job(w.job);
        if (j == null || w.resting || w.workLeft <= 0) return false;
        HandFarm.Field f = farm.field(w);
        accrue(f, spec.perHour(j, w.speed), now());
        return f.budget >= 1;
    }

    // ------------------------------------------------------------------------------------------ a new worker

    /** A contract used on a 숙소: the work's worker comes to live there. Null, or a message key why not. */
    private String contract(Player p, HandStore.Dorm d, HandSpec.Job j, ItemStack hand) {
        if (!spec.open()) return "hand.soon";
        if (!d.owner().equals(p.getUniqueId())) return "hand.contract-own-dorm";
        if (store.of(d.owner(), j.id()) != null) return "hand.contract-have";
        hand.setAmount(hand.getAmount() - 1);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        String surname = spec.surnames().get(r.nextInt(spec.surnames().size()));
        String name = Lang.raw("hand.name").replace("{surname}", surname);
        HandStore.Worker w = store.add(d.owner(), j.id(), name, r.nextInt(Math.max(1, j.looks().size())), now());
        w.dorm = d.id();
        w.workLeft = workMs(w);
        w.last = now();
        store.save(w);
        eco.getLogger().info("[일꾼] " + p.getName() + " 님이 " + j.name() + " 계약서로 " + w.name + " (#" + w.id + ")");
        p.sendMessage(Lang.msg("hand.hired." + j.id(), "name", w.name, "job", j.name(), "bin", Lang.raw("hand.bin." + j.id()),
                "near", spec.near()));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_CELEBRATE, 0.8f, 1.1f);
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.5f, 1.4f);
        Location at = new Location(p.getWorld(), d.x() + 0.5, d.y() + 1.5, d.z() + 0.5);
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at, 24, 1.0, 0.8, 1.0, 0);
        if (FISH.equals(j.id())) water(w, now());
        return null;
    }

    /** The owner's workers with no 숙소 move into this one. */
    private List<HandStore.Worker> homeless(HandStore.Dorm d) {
        List<HandStore.Worker> moved = new ArrayList<>();
        for (HandStore.Worker w : store.of(d.owner())) {
            if (store.dorm(w.dorm) != null) continue;
            settle(w, now());
            w.dorm = d.id();
            w.water = null;
            waterTry.remove(w.id);
            store.save(w);
            moved.add(w);
        }
        return moved;
    }

    /** Moves a worker into another 숙소 of its owner's. */
    void moveTo(HandStore.Worker w, HandStore.Dorm d) {
        settle(w, now());
        show.forget(w);
        w.dorm = d.id();
        w.water = null;
        waterTry.remove(w.id);
        store.save(w);
    }

    // ------------------------------------------------------------------------------------------ 범위 말뚝

    ItemStack stake(HandStore.Worker w) {
        ItemStack it = Items.create(spec.stake(), 1).orElse(new ItemStack(Material.STICK));
        it.editMeta(m -> {
            m.getPersistentDataContainer().set(STAKE_FOR, PersistentDataType.LONG, w.id);
            List<Component> lore = new ArrayList<>(m.hasLore() && m.lore() != null ? m.lore() : List.of());
            lore.add(Lang.item("hand.stake-for", "name", w.name));
            m.lore(lore);
        });
        return it;
    }

    private static Long stakeOf(ItemStack it) {
        if (it == null || it.isEmpty() || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(STAKE_FOR, PersistentDataType.LONG);
    }

    /** Gives the 범위 말뚝 of a worker (one at a time). */
    void giveStake(Player p, HandStore.Worker w) {
        for (ItemStack it : p.getInventory().getContents()) {
            Long id = stakeOf(it);
            if (id != null && id == w.id) {
                HudModule.flash(p, Lang.mm("hand.stake-have"));
                return;
            }
        }
        for (ItemStack left : Items.give(p, stake(w))) p.getWorld().dropItemNaturally(p.getLocation(), left);
        p.sendMessage(Lang.msg("hand.stake-given", "name", w.name));
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.2f);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onStake(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        Long id = stakeOf(hand);
        if (id == null) {
            contractHint(e, p, hand);
            return;
        }
        e.setCancelled(true);
        HandStore.Worker w = store.worker(id);
        if (w == null || !w.owner.equals(p.getUniqueId()) || !FARM.equals(w.job)) {
            hand.setAmount(0);
            HudModule.flash(p, Lang.mm("hand.stake-dead"));
            return;
        }
        Action a = e.getAction();
        if ((a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK) && p.isSneaking()) {
            hand.setAmount(0);
            corners.remove(p.getUniqueId());
            p.sendMessage(Lang.msg("hand.stake-away"));
            p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.6f, 1.2f);
            return;
        }
        Block b = e.getClickedBlock();
        if (b == null || (a != Action.LEFT_CLICK_BLOCK && a != Action.RIGHT_CLICK_BLOCK)) return;
        Corner first = corners.get(p.getUniqueId());
        if (first == null || first.worker() != w.id || !first.world().equals(b.getWorld().getName())) {
            corners.put(p.getUniqueId(), new Corner(w.id, b.getWorld().getName(), b.getX(), b.getY(), b.getZ()));
            p.playSound(b.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.8f, 1.3f);
            show.corner(p, b);
            HudModule.flash(p, Lang.mm("hand.stake-first", "x", b.getX(), "y", b.getY(), "z", b.getZ()));
            return;
        }
        if (first.x() == b.getX() && first.y() == b.getY() && first.z() == b.getZ()) return;   // the same block again
        corners.remove(p.getUniqueId());
        HandStore.Zone z = new HandStore.Zone(b.getWorld().getName(), first.x(), Math.min(first.y(), b.getY()) - 1, first.z(), b.getX(),
                Math.max(first.y(), b.getY()) + 2, b.getZ());
        String no = zoneProblem(p, w, z, b.getWorld());
        if (no != null) {
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.2f);
            p.sendMessage(Lang.msg(no));
            return;
        }
        w.zones.add(z);
        store.save(w);
        farm.forget(w.id);
        show.border(p, List.of(z), 10);
        p.playSound(b.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.8f, 0.9f);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.1f);
        p.sendMessage(Lang.msg("hand.zone-set", "name", w.name, "w", z.x2 - z.x1 + 1, "d", z.z2 - z.z1 + 1, "n", w.zones.size()));
    }

    /** A 범위 must lie in the build world on land its owner may use (every chunk of it). */
    private String zoneProblem(Player p, HandStore.Worker w, HandStore.Zone z, World world) {
        if (bypass(p)) return null;
        WorldRules.Kind kind = core.worlds() == null ? WorldRules.Kind.OTHER : core.worlds().kind(world);
        if (kind != WorldRules.Kind.BUILD) return "hand.zone-build";
        for (int cx = z.x1 >> 4; cx <= z.x2 >> 4; cx++) {
            for (int cz = z.z1 >> 4; cz <= z.z2 >> 4; cz++) {
                int x = Math.clamp((cx << 4) + 8, z.x1, z.x2), zz = Math.clamp((cz << 4) + 8, z.z1, z.z2);
                Land land = eco.land().at(new Location(world, x, z.y1, zz));
                if (land == null || !land.allows(w.owner)) return "hand.zone-land";
            }
        }
        return null;
    }

    /** A 계약서 used anywhere but on a 숙소: where to use it. */
    private void contractHint(PlayerInteractEvent e, Player p, ItemStack hand) {
        if (hand == null || hand.isEmpty()) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (spec.byContract(Items.key(hand)) == null) return;
        HudModule.flash(p, Lang.mm("hand.contract-where"));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        corners.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------------------------------ placing · breaking

    private static String behaviorOf(CustomItem item) {
        return item.furniture() == null ? null : item.furniture().behavior();
    }

    private HandSpec.Job binJob(String behavior) {
        for (HandSpec.Job j : spec.jobs().values()) if (binBehavior(j).equals(behavior)) return j;
        return null;
    }

    private boolean ours(String behavior) {
        return DORM_BEHAVIOR.equals(behavior) || ENTRANCE_BEHAVIOR.equals(behavior) || binJob(behavior) != null;
    }

    static boolean bypass(Player p) {
        return p.hasPermission("stsv.economy.land.bypass");
    }

    /** Its owner, the people of the land it stands on, an operator. */
    boolean mayUse(Player p, UUID owner, Location at) {
        if (p.getUniqueId().equals(owner) || bypass(p)) return true;
        Land land = eco.land().at(at);
        return land != null && land.allows(p.getUniqueId());
    }

    /** The build world, on land of the player's own (owner or member). */
    private String whereProblem(Player p, Block anchor) {
        if (bypass(p)) return null;
        WorldRules.Kind kind = core.worlds() == null ? WorldRules.Kind.OTHER : core.worlds().kind(anchor.getWorld());
        if (kind != WorldRules.Kind.BUILD) return "hand.place-build";
        Land land = eco.land().at(anchor.getLocation());
        if (land == null || !land.allows(p.getUniqueId())) return "hand.place-land";
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(FurniturePlaceEvent e) {
        if (!ours(behaviorOf(e.getFurniture().item()))) return;
        String no = whereProblem(e.getPlayer(), e.getFurniture().location().getBlock());
        if (no != null) {
            e.setCancelled(true);
            HudModule.flash(e.getPlayer(), Lang.mm(no));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(FurnitureBreakEvent e) {
        String behavior = behaviorOf(e.getFurniture().item());
        if (!ours(behavior)) return;
        UUID id = e.getFurniture().display().getUniqueId();
        Player p = e.getPlayer();
        UUID owner = DORM_BEHAVIOR.equals(behavior) ? (store.dorm(id) == null ? null : store.dorm(id).owner())
                : ENTRANCE_BEHAVIOR.equals(behavior) ? (store.entrance(id) == null ? null : store.entrance(id).owner())
                : store.bin(id) == null ? null : store.bin(id).owner;
        if (owner != null && !mayUse(p, owner, e.getFurniture().location())) {
            e.setCancelled(true);
            HudModule.flash(p, Lang.mm("hand.not-yours", "owner", Players.name(owner)));
            return;
        }
        HandStore.Bin b = store.bin(id);
        if (b != null) {
            HandStore.Worker w = workerOf(b);
            if (w != null) settle(w, now());
            if (!b.empty()) {
                e.setCancelled(true);
                HudModule.flash(p, Lang.mm("hand.bin-not-empty"));
            }
        }
    }

    /** Every one of these blocks on land its owner may build on (owner or member). */
    private boolean ownLand(UUID owner, List<Block> cells) {
        for (Block b : cells) {
            Land land = eco.land().at(b.getLocation());
            if (land == null || !land.allows(owner)) return false;
        }
        return true;
    }

    /**
     * A 숙소 · 갱도 입구 placed before it was drawn bigger: on a click it takes its new cells if it can now (and says so), else
     * the player hears why it stays small. It works either way.
     */
    private void grow(Player player, Furniture furniture, String what) {
        if (!core.furniture().cramped(furniture)) return;
        boolean grown = core.furniture().grow(furniture);
        player.sendMessage(Lang.msg(grown ? "hand.grown" : "hand.cramped", "what", Lang.raw(what)));
    }

    Furniture furniture(UUID id) {
        Entity e = Bukkit.getEntity(id);
        return e instanceof ItemDisplay d ? core.furniture().fromDisplay(d).orElse(null) : null;
    }

    private final class DormBehavior implements FurnitureBehavior {
        @Override
        public void onPlace(Player player, Furniture furniture, ItemStack from) {
            Block b = furniture.location().getBlock();
            HandStore.Dorm d = new HandStore.Dorm(furniture.display().getUniqueId(), player.getUniqueId(), b.getWorld().getName(),
                    b.getWorld().getUID(), b.getX(), b.getY(), b.getZ(), furniture.display().getYaw());
            store.save(d);
            player.playSound(furniture.location(), Sound.BLOCK_WOOD_PLACE, 0.8f, 0.9f);
            List<HandStore.Worker> moved = homeless(d);
            if (moved.isEmpty()) player.sendMessage(Lang.msg("hand.dorm-placed", "near", spec.near()));
            else for (HandStore.Worker w : moved) player.sendMessage(Lang.msg("hand.dorm-moved-in", "name", w.name, "job", jobName(w)));
        }

        @Override
        public void onInteract(Player player, Furniture furniture) {
            HandStore.Dorm d = store.dorm(furniture.display().getUniqueId());
            if (d == null) {
                HudModule.flash(player, Lang.mm("hand.lost"));
                return;
            }
            if (!mayUse(player, d.owner(), furniture.location())) {
                HudModule.flash(player, Lang.mm("hand.not-yours", "owner", Players.name(d.owner())));
                return;
            }
            grow(player, furniture, "hand.what-dorm");
            ItemStack hand = player.getInventory().getItemInMainHand();
            HandSpec.Job j = hand.isEmpty() ? null : spec.byContract(Items.key(hand));
            if (j != null) {
                String no = contract(player, d, j, hand);
                if (no != null) {
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.2f);
                    HudModule.flash(player, Lang.mm(no, "job", j.name()));
                }
                return;
            }
            if (!spec.open()) {
                HudModule.flash(player, Lang.mm("hand.soon"));
                return;
            }
            for (HandStore.Worker w : store.in(d.id())) settle(w, now());
            menus.openDorm(player, d);
        }

        @Override
        public boolean mayGrow(Furniture furniture, List<Block> cells) {
            HandStore.Dorm d = store.dorm(furniture.display().getUniqueId());
            return d == null || ownLand(d.owner(), cells);
        }

        @Override
        public void onBreak(Player player, Furniture furniture) {
            HandStore.Dorm d = store.removeDorm(furniture.display().getUniqueId());
            if (d == null) return;
            List<String> names = new ArrayList<>();
            for (HandStore.Worker w : store.in(d.id())) {
                settle(w, now());
                show.forget(w);
                w.dorm = null;
                store.save(w);
                names.add(w.name);
            }
            show.dormGone(d.id());
            if (!names.isEmpty()) player.sendMessage(Lang.msg("hand.dorm-broken", "names", String.join(", ", names)));
        }
    }

    private final class EntranceBehavior implements FurnitureBehavior {
        @Override
        public void onPlace(Player player, Furniture furniture, ItemStack from) {
            Block b = furniture.location().getBlock();
            store.save(new HandStore.Entrance(furniture.display().getUniqueId(), player.getUniqueId(), b.getWorld().getName(),
                    b.getWorld().getUID(), b.getX(), b.getY(), b.getZ()));
            player.playSound(furniture.location(), Sound.BLOCK_STONE_PLACE, 0.8f, 0.8f);
            player.sendMessage(Lang.msg("hand.entrance-placed", "near", spec.near()));
        }

        @Override
        public void onInteract(Player player, Furniture furniture) {
            HandStore.Entrance e = store.entrance(furniture.display().getUniqueId());
            if (e == null) {
                HudModule.flash(player, Lang.mm("hand.lost"));
                return;
            }
            if (!mayUse(player, e.owner(), furniture.location())) {
                HudModule.flash(player, Lang.mm("hand.not-yours", "owner", Players.name(e.owner())));
                return;
            }
            grow(player, furniture, "hand.what-entrance");
            HandStore.Worker w = store.of(e.owner(), MINE);
            if (w == null) {
                HudModule.flash(player, Lang.mm("hand.entrance-nobody"));
                return;
            }
            settle(w, now());
            menus.openWorker(player, w);
        }

        @Override
        public boolean mayGrow(Furniture furniture, List<Block> cells) {
            HandStore.Entrance e = store.entrance(furniture.display().getUniqueId());
            return e == null || ownLand(e.owner(), cells);
        }

        @Override
        public void onBreak(Player player, Furniture furniture) {
            HandStore.Entrance e = store.removeEntrance(furniture.display().getUniqueId());
            if (e == null) return;
            HandStore.Worker w = store.of(e.owner(), MINE);
            if (w != null) show.forget(w);
        }
    }

    NamespacedKey binModel(HandSpec.Job j, int tier) {
        String base = j.bin().contains(":") ? j.bin().substring(j.bin().indexOf(':') + 1) : j.bin();
        return new NamespacedKey("economy", "model/" + base + "_" + Math.clamp(tier, 0, HandSpec.MAX_TIER));
    }

    void binLooks(HandStore.Bin b, HandSpec.Job j) {
        Furniture f = furniture(b.id);
        if (f != null) core.furniture().setModel(f, binModel(j, b.tier));
    }

    private final class BinBehavior implements FurnitureBehavior {
        private final HandSpec.Job job;

        BinBehavior(HandSpec.Job job) {
            this.job = job;
        }

        @Override
        public void onPlace(Player player, Furniture furniture, ItemStack from) {
            Integer tier = from == null || !from.hasItemMeta() ? null
                    : from.getItemMeta().getPersistentDataContainer().get(TIER, PersistentDataType.INTEGER);
            Block b = furniture.location().getBlock();
            HandStore.Bin bin = new HandStore.Bin(furniture.display().getUniqueId(), job.id(), player.getUniqueId(), b.getWorld().getName(),
                    b.getWorld().getUID(), b.getX(), b.getY(), b.getZ(), tier == null ? 0 : Math.clamp(tier, 0, HandSpec.MAX_TIER));
            store.save(bin);
            core.furniture().setModel(furniture, binModel(job, bin.tier));
            player.playSound(furniture.location(), Sound.BLOCK_BARREL_CLOSE, 0.8f, 1.0f);
            player.sendMessage(Lang.msg("hand.bin-placed", "bin", Lang.raw("hand.bin." + job.id()), "tier", tierName(bin.tier),
                    "hours", one(spec.keepHours(bin.tier)), "near", spec.near()));
        }

        @Override
        public void onInteract(Player player, Furniture furniture) {
            HandStore.Bin b = store.bin(furniture.display().getUniqueId());
            if (b == null) {
                HudModule.flash(player, Lang.mm("hand.lost"));
                return;
            }
            if (!mayUse(player, b.owner, furniture.location())) {
                HudModule.flash(player, Lang.mm("hand.not-yours", "owner", Players.name(b.owner)));
                return;
            }
            HandStore.Worker w = workerOf(b);
            if (w != null) settle(w, now());
            menus.openBin(player, b);
        }

        @Override
        public ItemStack drop(Furniture furniture, ItemStack item) {
            HandStore.Bin b = store.bin(furniture.display().getUniqueId());
            if (b == null || b.tier <= 0 || item == null) return item;
            int tier = b.tier;
            item.editMeta(meta -> {
                meta.getPersistentDataContainer().set(TIER, PersistentDataType.INTEGER, tier);
                List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Lang.item("hand.bin-tier-lore", "tier", tierName(tier), "hours", one(spec.keepHours(tier))));
                meta.lore(lore);
                meta.setItemModel(binModel(job, tier));
            });
            return item;
        }

        @Override
        public void onBreak(Player player, Furniture furniture) {
            HandStore.Bin b = store.removeBin(furniture.display().getUniqueId());
            if (b == null) return;
            Location at = furniture.location();
            for (ItemStack it : b.seeds) at.getWorld().dropItemNaturally(at, it);   // (one with things in it cannot be broken: above)
        }
    }

    // ------------------------------------------------------------------------------------------ text

    String tierName(int tier) {
        return Lang.raw("hand.tier." + Math.clamp(tier, 0, HandSpec.MAX_TIER));
    }

    String jobName(HandStore.Worker w) {
        HandSpec.Job j = job(w.job);
        return j == null ? w.job : j.name();
    }

    static String one(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.1f", v);
    }

    static String count(long n) {
        return String.format(java.util.Locale.ROOT, "%,d", n);
    }

    /** "1:05" (hours and minutes) of a time in ms. */
    static String clock(long ms) {
        long m = (Math.max(0, ms) + 59_999) / 60_000;
        return m / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", m % 60);
    }

    // ------------------------------------------------------------------------------------------ /관리자 일꾼

    private static final String USAGE = "<red>/관리자 일꾼 계약서 <플레이어> <일> | 목록 <플레이어> | 레벨 <플레이어> <일> <레벨> | 깨우기 · 재우기 · 지우기 <플레이어> <일>";

    private void admin() {
        dev.stsv.core.command.AdminRegistry.Completer complete = (s, a) -> a.length == 1 ? ADMIN
                : a.length == 2 ? Players.complete(s, a[1]) : a.length == 3 && !a[0].equals("목록") ? List.copyOf(spec.jobs().keySet()) : List.of();
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "일꾼",
                "계약서 <플레이어> <일> | 목록 <플레이어> | 레벨 <플레이어> <일> <레벨> | 깨우기 · 재우기 · 지우기 <플레이어> <일>",
                "일꾼: 계약서 우편 / 그 사람의 일꾼 / 레벨 정하기 / 휴게시간 끝내기 · 시작 / 일꾼 지우기", this::command, complete);
    }

    private void command(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "" : a[0];
        if (a.length < 2 || !ADMIN.contains(sub) || (!sub.equals("목록") && a.length < 3) || (sub.equals("레벨") && a.length < 4)) {
            s.sendMessage(Text.msg(USAGE));
            return;
        }
        Players.find(a[1], found -> {
            if (found.isEmpty()) {
                s.sendMessage(Lang.msg("staff.admin-no-player", "player", a[1]));
                return;
            }
            UUID u = found.get();
            if (sub.equals("목록")) {
                List<HandStore.Worker> list = store.of(u);
                s.sendMessage(Text.msg("<gold>" + Players.name(u) + "</gold><gray> 님의 일꾼 " + list.size() + "/" + spec.jobs().size()));
                for (HandStore.Worker w : list) {
                    HandStore.Dorm d = store.dorm(w.dorm);
                    s.sendMessage(Text.msg("<gray>#" + w.id + " <white>" + w.name + "</white> " + w.job + " Lv" + w.level + " ("
                            + one(Math.floor(w.worked * 10) / 10) + "시간) 손" + w.speed + " 수" + w.luck + " 에" + w.energy + " <dark_gray>"
                            + state(w) + "</dark_gray> " + (d == null ? "<red>숙소 없음" : "<green>" + d.world() + " " + d.x() + "," + d.y() + "," + d.z())));
                }
                return;
            }
            HandSpec.Job j = job(a[2]);
            if (j == null) {
                s.sendMessage(Text.msg("<red>일은 " + String.join(", ", spec.jobs().keySet())));
                return;
            }
            if (sub.equals("계약서")) {
                ItemStack it = Items.create(j.contract(), 1).orElse(null);
                if (it == null) {
                    s.sendMessage(Text.msg("<red>계약서 아이템이 없어요: " + j.contract()));
                    return;
                }
                eco.mail().deliver(u, it, "admin_hand");
                s.sendMessage(Text.msg("<green>" + Players.name(u) + " 님 우편함에 " + j.name() + " 계약서"));
                eco.getLogger().info("[일꾼] " + s.getName() + " 님이 " + Players.accountName(u) + " 에게 " + j.name() + " 계약서");
                return;
            }
            HandStore.Worker w = store.of(u, j.id());
            if (w == null) {
                s.sendMessage(Text.msg("<red>그 사람의 " + j.name() + " 일꾼이 없어요."));
                return;
            }
            settle(w, now());
            switch (sub) {
                case "레벨" -> {
                    int lv;
                    try {
                        lv = Math.clamp(Integer.parseInt(a[3]), 1, spec.maxLevel());
                    } catch (NumberFormatException e) {
                        s.sendMessage(Text.msg("<red>레벨은 숫자"));
                        return;
                    }
                    w.level = lv;
                    w.worked = spec.hoursTo(lv);
                    w.xp = 0;
                    if (w.spent() > spec.points(lv)) w.speed = w.luck = w.energy = 0;
                    s.sendMessage(Text.msg("<green>" + w.name + " " + j.name() + " Lv" + w.level));
                }
                case "깨우기" -> {
                    w.resting = false;
                    w.workLeft = workMs(w);
                    s.sendMessage(Text.msg("<green>" + w.name + " 일 시작"));
                }
                case "재우기" -> {
                    rest(w, now());
                    s.sendMessage(Text.msg("<green>" + w.name + " 휴게시간 " + clock(restMs(w))));
                }
                case "지우기" -> {
                    show.forget(w);
                    farm.forget(w.id);
                    store.delete(w);
                    s.sendMessage(Text.msg("<yellow>" + w.name + " (" + j.name() + ") 지움"));
                    eco.getLogger().info("[일꾼] " + s.getName() + " 님이 " + Players.accountName(u) + " 의 " + j.name() + " " + w.name + " 지움");
                    return;
                }
                default -> {
                    return;
                }
            }
            w.last = now();
            store.save(w);
            show.relabel(w);
        });
    }
}
