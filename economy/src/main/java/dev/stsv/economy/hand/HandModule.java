package dev.stsv.economy.hand;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.content.CustomItem;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.furniture.Furniture;
import dev.stsv.core.furniture.FurnitureBehavior;
import dev.stsv.core.furniture.FurnitureBreakEvent;
import dev.stsv.core.furniture.FurniturePlaceEvent;
import dev.stsv.core.gui.menu.MenuHandler;
import dev.stsv.core.gui.menu.MenuSpec;
import dev.stsv.core.gui.menu.MenuView;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.core.world.WorldRules;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.fishing.FishSpec;
import dev.stsv.economy.land.Land;
import dev.stsv.economy.staff.StaffModule;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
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
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 일꾼 (hands.yml; /직원 → [일꾼]): people who work on their owner's land with nobody there. An owner keeps one worker of each
 * kind of work (농사 · 낚시 · 채광), chosen at the hire. It stands at an 일터 of its work (농장 관리소: harvests the ripe crops of its
 * chunk, from a level the 3×3 around it, and plants again; 낚시 자리: fishes the water beside it; 갱도 입구: goes down and comes back
 * with ores of the depth chosen), what it makes goes into the 창고 of that chunk (곳간 · 어창 · 광차), and it stops when that is
 * full. Apart from the factory's 직원 in every way (hire, levels, storage, table).
 *
 * <p>A worker has no rolled stats: a level (Lv1 .. 30). The hours it works fill a bar; then its owner pays for the 교육 to the next
 * level. Nothing ticks while nobody is near: a post whose chunk is not loaded is worked out when it loads again (the harvests its
 * crops gave in that time, the fish caught, the ores), a loaded one every few seconds (real crops taken, a mannequin at work while
 * a player is within {@link #SHOW} blocks). The 농장 관리소 is its chunk's 허수아비 as well.
 */
public final class HandModule extends EcoModule {

    public static final String CHOOSE = "economy:staff_choose", LIST = "economy:hands", POST = "economy:hand_post",
            GRANARY = "economy:hand_granary", TANK = "economy:hand_tank", CART = "economy:hand_ore_cart";
    public static final String FARM = "farm", FISH = "fish", MINE = "mine";
    /** a 창고 item's tier (kept when it is picked up) */
    public static final NamespacedKey TIER = new NamespacedKey("economy", "hand_bin_tier");
    static final String HIRE = "hand_hire", TRAIN = "hand_train", SET = "hand_set", UPGRADE = "hand_bin_upgrade", REFUND = "hand_refund";
    /** what a worker and a dorm room cost before 3.198.0 (paid back when the dorms went) */
    static final long OLD_HIRE = 50_000, OLD_ROOM = 200_000;
    static final int OLD_ROOMS = 2;
    /** blocks above and below a 농장 관리소 its worker farms (as the scarecrow's reach) */
    static final int REACH_Y = 6;
    /** a player this near sees the worker at work */
    static final double SHOW = 32;
    /** ages a crop grows in an hour on wet farmland (7 ages a 24 minutes, vanilla's random ticks: tools/parity) */
    static final double AGES_PER_HOUR = 17.5;
    /** a loaded post goes on this often (ticks) */
    static final long TICK = 100;
    /** a post not worked out for longer than this (its chunk was away) is worked out by count, not by its real crops */
    static final long AWAY_MS = 60_000;
    /** at least this many real crops a pass (as the 작업기's per-tick limit; more for a quick worker) */
    static final int PER_PASS = 4;

    private HandSpec spec = HandSpec.NONE;
    private HandStore store;
    private final Map<UUID, Mannequin> shown = new HashMap<>();
    private final Map<UUID, Long> dirty = new HashMap<>();
    private final Random rnd = new Random();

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
        fold();
        register();
        every(TICK, this::tick);
        every(1200, this::flush);
        admin();
        eco.onReset(() -> {
            hideAll();
            store.reset();
        });
        // posts whose chunk is already loaded (a reload): worked out a moment from now
        Bukkit.getScheduler().runTaskLater(eco, () -> {
            for (HandStore.Post p : store.posts()) if (loaded(p)) settle(p);
        }, 40L);
        eco.getLogger().info("일꾼 " + store.hands().size() + "명 · 일터 " + store.posts().size() + "곳 · 창고 " + store.bins().size() + "개");
    }

    @Override
    protected void stop() {
        if (store == null) return;
        for (HandStore.Post p : store.posts()) if (loaded(p)) settle(p);
        flush();
        hideAll();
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
        for (HandSpec.Job j : spec.jobs().values()) {
            core.furniture().registerBehavior(postBehavior(j), new PostBehavior(j));
            core.furniture().registerBehavior(binBehavior(j), new BinBehavior(j));
        }
    }

    static String postBehavior(HandSpec.Job j) {
        return "economy:hand_post_" + j.id();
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

    // ------------------------------------------------------------------------------------------ before 3.198.0

    /**
     * The workers, dorms and 창고 of before one-worker-a-work (economy 3.197.0), set right once: an owner keeps, of each work,
     * the worker who worked it most (its hours become levels as if every 교육 were given); the others go, and their hire and the
     * dorm rooms bought are paid back. A 창고's stacks become counts.
     */
    private void fold() {
        Map<UUID, Long> back = new LinkedHashMap<>();
        Map<UUID, List<HandStore.Hand>> old = new LinkedHashMap<>();
        for (HandStore.Hand h : store.hands()) if (h.job == null) old.computeIfAbsent(h.owner, k -> new ArrayList<>()).add(h);
        for (Map.Entry<UUID, List<HandStore.Hand>> e : old.entrySet()) {
            UUID owner = e.getKey();
            List<HandStore.Hand> left = new ArrayList<>(e.getValue());
            for (HandSpec.Job j : spec.jobs().values()) {
                if (store.of(owner, j.id()) != null) continue;
                HandStore.Hand best = null;
                for (HandStore.Hand h : left) {
                    HandStore.Post at = store.post(h.post);
                    boolean here = at != null && at.job.equals(j.id());
                    if (h.hours(j.id()) <= 0 && !here) continue;
                    if (best == null || h.hours(j.id()) > best.hours(j.id())) best = h;
                }
                if (best == null) continue;
                left.remove(best);
                double[] lv = spec.levelFor(best.hours(j.id()));
                best.job = j.id();
                best.level = (int) lv[0];
                best.xp = lv[1];
                best.hours.clear();
                HandStore.Post at = store.post(best.post);
                if (at != null && !at.job.equals(j.id())) best.post = null;
                store.save(best);
            }
            for (HandStore.Hand h : left) {
                store.delete(h);
                back.merge(owner, OLD_HIRE, Long::sum);
            }
        }
        for (Map.Entry<UUID, Integer> d : store.dorms().entrySet()) {
            int bought = Math.max(0, d.getValue() - OLD_ROOMS);
            if (bought > 0) back.merge(d.getKey(), bought * OLD_ROOM, Long::sum);
            store.dropDorm(d.getKey());
        }
        back.forEach((owner, g) -> {
            core.economy().deposit(owner, g, REFUND);
            eco.getLogger().info("[일꾼] " + Players.accountName(owner) + " 님에게 일꾼 · 숙소 정리로 " + g + " G 돌려줌");
        });
        for (HandStore.Bin b : store.bins()) {
            if (b.old.isEmpty()) continue;
            for (ItemStack it : b.old) b.stock.merge(Items.key(it), (long) it.getAmount(), Long::sum);
            b.old.clear();
            store.save(b);
        }
    }

    // ------------------------------------------------------------------------------------------ reading

    private HandSpec.Job job(String id) {
        return id == null ? null : spec.jobs().get(id);
    }

    private HandStore.Bin binOf(HandStore.Post p) {
        HandStore.Bin b = store.binIn(p.world, p.cx(), p.cz());
        return b != null && b.job.equals(p.job) && b.owner.equals(p.owner) ? b : null;
    }

    private HandStore.Post postOf(HandStore.Bin b) {
        HandStore.Post p = store.postIn(b.world, b.cx(), b.cz());
        return p != null && p.job.equals(b.job) && p.owner.equals(b.owner) ? p : null;
    }

    /** The worker at a post: the owner's worker of that work, if that is where it stands. */
    private HandStore.Hand handAt(HandStore.Post p) {
        HandStore.Hand h = store.at(p.id);
        return h != null && p.job.equals(h.job) ? h : null;
    }

    /** The owner's bonus on a work: their job is the work's job (in step with their level up to Lv30). */
    private double ownerFactor(UUID owner, HandSpec.Job j) {
        boolean same = j.job() != null && j.job().equals(eco.jobs().job(owner));
        return spec.owner(same, same ? eco.jobs().level(owner) : 0);
    }

    /** Harvests, catches or picks an hour of this worker. */
    double rate(HandStore.Hand h, HandSpec.Job j) {
        return spec.perHour(j, h.level, ownerFactor(h.owner, j));
    }

    /** The level a 창고 is sized for: its owner's worker of that work (Lv1 without one). */
    private int levelFor(UUID owner, HandSpec.Job j) {
        HandStore.Hand h = store.of(owner, j.id());
        return h == null ? 1 : h.level;
    }

    long capacity(HandStore.Bin b, HandSpec.Job j) {
        return spec.capacity(j, b.tier, levelFor(b.owner, j));
    }

    private World world(HandStore.Post p) {
        World w = Bukkit.getWorld(p.world);
        return w == null || !w.getUID().equals(p.worldId) ? null : w;
    }

    private boolean loaded(HandStore.Post p) {
        World w = world(p);
        return w != null && w.isChunkLoaded(p.cx(), p.cz());
    }

    /** The land under a post is left empty (nobody of it came for the land's absent days): its workers rest. */
    private boolean resting(HandStore.Post p) {
        World w = world(p);
        if (w == null) return true;
        Land land = eco.land().at(new Location(w, p.x, p.y, p.z));
        return land == null || !land.allows(p.owner) || eco.land().empty(land);
    }

    /** A 갱도 입구's depth: the chosen one if it is open at the worker's level, else the deepest open one. */
    HandSpec.Depth depth(HandStore.Post p, HandSpec.Job j, int level) {
        List<HandSpec.Depth> open = spec.open(j, level);
        if (open.isEmpty()) return j.depths().isEmpty() ? null : j.depths().getFirst();
        HandSpec.Depth chosen = p.depth == null ? null : j.depth(p.depth);
        return chosen != null && open.contains(chosen) ? chosen : open.getLast();
    }

    /** The chunks a farm worker farms: its 관리소's, and from its wide level the 3×3 around it that its owner may use. */
    private List<int[]> farmChunks(HandStore.Post p, int reach) {
        List<int[]> out = new ArrayList<>();
        World w = world(p);
        if (w == null) return out;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                int cx = p.cx() + dx, cz = p.cz() + dz;
                if (dx != 0 || dz != 0) {
                    Land land = eco.land().at(new Location(w, (cx << 4) + 8, p.y, (cz << 4) + 8));
                    if (land == null || !land.allows(p.owner)) continue;
                }
                out.add(new int[]{cx, cz});
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------ the 창고

    /**
     * Can this go in the 창고 (a 곳간's seeds always can: kept apart, one stack of each, the rest thrown away)? Adds what fits; if
     * not all of it does, `it` keeps the rest and the answer is false.
     */
    boolean put(HandStore.Bin b, HandSpec.Job j, ItemStack it) {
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
        long room = capacity(b, j) - b.count();
        if (room <= 0) return false;
        int n = (int) Math.min(room, it.getAmount());
        b.stock.merge(Items.key(it), (long) n, Long::sum);
        if (n >= it.getAmount()) return true;
        it.setAmount(it.getAmount() - n);
        return false;
    }

    /** No room left. */
    boolean full(HandStore.Bin b, HandSpec.Job j) {
        return b.count() >= capacity(b, j);
    }

    /** How full, 0..1. */
    double fill(HandStore.Bin b, HandSpec.Job j) {
        return Math.min(1, b.count() / (double) Math.max(1, capacity(b, j)));
    }

    // ------------------------------------------------------------------------------------------ work

    /** Every few seconds: the posts of loaded chunks go on, and the workers show where someone is near. */
    private void tick() {
        for (HandStore.Post p : store.posts()) {
            if (!loaded(p)) {
                hide(p.id);
                continue;
            }
            settle(p);
            show(p);
        }
    }

    /** Writes the posts' running numbers (last, carry) that changed. */
    private void flush() {
        if (store == null) return;
        for (UUID id : List.copyOf(dirty.keySet())) {
            HandStore.Post p = store.post(id);
            if (p != null) store.save(p);
        }
        dirty.clear();
    }

    /**
     * Works a post out up to now: nothing without its worker, a 창고 or while its land rests; a farm's real crops while its chunk is
     * loaded and was a moment ago, else (its chunk was away) the harvests its crops gave in that time by count; a fishing spot's
     * catches and a mine's ores by the time.
     */
    void settle(HandStore.Post p) {
        long now = now();
        long dt = now - p.last;
        if (dt <= 0) return;
        HandSpec.Job j = job(p.job);
        HandStore.Hand h = handAt(p);
        HandStore.Bin b = binOf(p);
        if (j == null || h == null || b == null || resting(p) || full(b, j)) {
            p.last = now;
            p.carry = 0;
            dirty.put(p.id, now);
            return;
        }
        double rate = rate(h, j);
        Map<String, Long> made = new LinkedHashMap<>();
        int done;
        if (FISH.equals(j.id())) done = fish(p, h, j, b, rate, dt, made);
        else if (MINE.equals(j.id())) done = mine(p, h, j, b, rate, dt, made);
        else if (dt > AWAY_MS) done = farmAway(p, h, j, b, rate, dt, made);
        else done = farmHere(p, h, j, b, rate, dt, made);
        p.last = now;
        dirty.put(p.id, now);
        if (done <= 0) return;
        double need = spec.need(h.level);
        boolean before = need > 0 && h.xp + 1e-9 >= need;
        h.xp += done / rate;
        store.save(h);
        store.save(b);
        if (eco.work() != null && !made.isEmpty()) eco.work().automated(p.owner, made);
        if (need > 0 && !before && h.xp + 1e-9 >= need) {
            Player o = Bukkit.getPlayer(p.owner);
            if (o != null) o.sendMessage(Lang.msg("hand.train-ready", "name", h.name, "job", j.name(), "level", h.level + 1,
                    "price", EconomyModule.format(spec.fee(h.level))));
        }
    }

    private void count(Map<String, Long> made, ItemStack it) {
        made.merge(Items.key(it), (long) it.getAmount(), Long::sum);
    }

    /** Whole pieces of work due in this time (the part left over carried on). */
    private int due(HandStore.Post p, double rate, long dt) {
        p.carry += rate * dt / 3_600_000.0;
        int n = (int) Math.floor(p.carry);
        if (n > 0) p.carry -= n;
        return Math.max(0, n);
    }

    /**
     * A fishing spot: catches by the time (the worker's rate), each of the water's fish. A rare bite as likely as the worker's level
     * makes it; a legend at a plain player's odds whatever the level.
     */
    private int fish(HandStore.Post p, HandStore.Hand h, HandSpec.Job j, HandStore.Bin b, double rate, long dt, Map<String, Long> made) {
        FishSpec fs = eco.fishing() == null ? null : eco.fishing().spec();
        if (fs == null || p.habitat == null) return 0;
        int n = due(p, rate, dt);
        if (n <= 0) return 0;
        List<FishSpec.Rarity> rarities = new ArrayList<>(fs.rarities().values());
        if (rarities.size() < 4) return 0;
        double legend = outsider() * fs.legendShare();
        double rare = Math.max(legend, spec.rare(j, h.level));
        int done = 0;
        for (int i = 0; i < n; i++) {
            double x = rnd.nextDouble();
            FishSpec.Rarity tier = x < legend ? rarities.get(3) : x < rare ? rarities.get(2) : fs.tier(0, rnd);
            ItemStack it;
            FishSpec.Species s = null;
            if (tier.index() == 2 && rnd.nextDouble() < fs.pearlChance(p.habitat)) {
                it = Items.create("economy:pearl", 1).orElse(null);
            } else {
                s = fs.pick(p.habitat, ANY_TIME, tier, rnd);
                it = s == null ? null : Items.create(s.item(), 1).orElse(null);
            }
            done++;
            if (it == null) continue;
            int index = s == null ? tier.index() : rarities.indexOf(fs.rarities().get(s.rarity()));
            if (b.release && index == 0) {
                splash(p, false);
                continue;   // a common fish let go: work done, nothing kept
            }
            if (!put(b, j, it)) {
                p.carry = 0;
                break;
            }
            count(made, it);
            splash(p, index >= 2);
            if (index >= 3 && s != null) legend(p, h, s);
        }
        return done;
    }

    /** The moment a worker's fish is caught at: any time (no fish of a moment, as a 통발). */
    static final FishSpec.Moment ANY_TIME = new FishSpec.Moment(6000, false, false, 4);

    /** A plain player's chance of a rare or legend bite (jobs.yml fisher finds.outsider). */
    private double outsider() {
        var fisher = eco.jobs().spec().jobs().get("fisher");
        return fisher == null || fisher.finds() == null ? 0.01 : fisher.finds().outsider();
    }

    private void legend(HandStore.Post p, HandStore.Hand h, FishSpec.Species s) {
        eco.getLogger().info("[일꾼] " + Players.accountName(p.owner) + " 님의 " + h.name + " 이(가) 전설 " + s.name() + " 낚음 ("
                + p.world + " " + p.x + "," + p.y + "," + p.z + ")");
        Player o = Bukkit.getPlayer(p.owner);
        if (o != null) {
            o.sendMessage(Lang.msg("hand.legend", "name", h.name, "fish", s.name()));
            o.playSound(o.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.2f);
        }
    }

    /** A 갱도 입구: ores by the time (the worker's rate), each picked by the weights of the depth it works. */
    private int mine(HandStore.Post p, HandStore.Hand h, HandSpec.Job j, HandStore.Bin b, double rate, long dt, Map<String, Long> made) {
        HandSpec.Depth d = depth(p, j, h.level);
        if (d == null) return 0;
        int n = due(p, rate, dt);
        if (n <= 0) return 0;
        int done = 0;
        boolean shine = false;
        for (int i = 0; i < n; i++) {
            String ore = d.pick(rnd.nextDouble());
            ItemStack it = ore == null ? null : Items.create(ore, 1).orElse(null);
            done++;
            if (it == null) continue;
            ItemStack copy = it.clone();
            if (!put(b, j, it)) {
                p.carry = 0;
                break;
            }
            count(made, copy);
            shine |= copy.getType() == Material.DIAMOND || copy.getType() == Material.EMERALD;
        }
        dig(p, shine);
        return done;
    }

    /** A farm whose chunk was away: the harvests its crops gave in that time (each crop by its own growth), up to the worker's. */
    private int farmAway(HandStore.Post p, HandStore.Hand h, HandSpec.Job j, HandStore.Bin b, double rate, long dt, Map<String, Long> made) {
        World w = world(p);
        if (w == null || core.crops() == null) return 0;
        double hours = dt / 3_600_000.0;
        Map<String, Integer> census = new LinkedHashMap<>();
        int ripeNow = 0;
        for (int[] c : farmChunks(p, spec.reach(j, h.level))) {
            core.crops().census(w, c[0], c[1], p.y - REACH_Y, p.y + REACH_Y).forEach((k, v) -> census.merge(k, v, Integer::sum));
            // the crops that stand ripe now (the scarecrow's catch-up) are that time's growth too: taken for real, not counted twice
            if (w.isChunkLoaded(c[0], c[1])) ripeNow += core.crops().ripeIn(w.getChunkAt(c[0], c[1]), p.y - REACH_Y, p.y + REACH_Y).size();
        }
        Map<String, Double> per = new LinkedHashMap<>();
        double crops = 0;
        for (Map.Entry<String, Integer> e : census.entrySet()) {
            int ages = core.crops().cycleAges(e.getKey());
            if (ages <= 0) continue;
            double perHour = e.getValue() * AGES_PER_HOUR / ages;
            per.put(e.getKey(), perHour);
            crops += perHour;
        }
        double work = rate * hours + p.carry;
        int n = (int) Math.floor(Math.min(work, Math.max(0, crops * hours - ripeNow)));
        p.carry = 0;
        if (n <= 0 || crops <= 0) return 0;
        int done = 0;
        outer:
        for (int i = 0; i < n; i++) {
            String crop = pick(per, crops);
            done++;
            for (ItemStack it : core.crops().rollHarvest(crop, rnd)) {
                ItemStack copy = it.clone();
                if (!put(b, j, it)) {
                    if (copy.getAmount() > it.getAmount()) {
                        copy.setAmount(copy.getAmount() - it.getAmount());
                        count(made, copy);
                    }
                    break outer;
                }
                count(made, copy);
            }
        }
        return done;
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

    /** A loaded farm: the ripe crops of its chunks that are loaded, as many as the worker gets to (a few a pass, real blocks). */
    private int farmHere(HandStore.Post p, HandStore.Hand h, HandSpec.Job j, HandStore.Bin b, double rate, long dt, Map<String, Long> made) {
        World w = world(p);
        if (w == null || core.crops() == null) return 0;
        int perPass = Math.max(PER_PASS, (int) Math.ceil(rate * TICK / 20.0 / 3600 * 2));
        p.carry = Math.min(Math.max(3, perPass), p.carry + rate * dt / 3_600_000.0);
        if (p.carry < 1) return 0;
        List<Block> ripe = new ArrayList<>();
        for (int[] c : farmChunks(p, spec.reach(j, h.level))) {
            if (!w.isChunkLoaded(c[0], c[1])) continue;
            Chunk chunk = w.getChunkAt(c[0], c[1]);
            ripe.addAll(core.crops().ripeIn(chunk, p.y - REACH_Y, p.y + REACH_Y));
        }
        if (ripe.isEmpty()) {
            p.carry = Math.min(p.carry, 1);   // nothing ripe: it waits (no saving up)
            return 0;
        }
        java.util.Collections.shuffle(ripe, rnd);
        int done = 0;
        boolean[] room = {true};
        for (Block crop : ripe) {
            if (done >= perPass || p.carry < 1 || !room[0]) break;
            boolean took = core.crops().harvestBy(crop, it -> {
                ItemStack copy = it.clone();
                if (!room[0] || !put(b, j, it)) {
                    room[0] = false;
                    return;
                }
                count(made, copy);
            });
            if (!took) continue;
            done++;
            p.carry -= 1;
            walkTo(p, crop);
        }
        return done;
    }

    // ------------------------------------------------------------------------------------------ the worker at work (seen)

    private Furniture furniture(UUID id) {
        Entity e = Bukkit.getEntity(id);
        return e instanceof ItemDisplay d ? core.furniture().fromDisplay(d).orElse(null) : null;
    }

    /** Where the worker stands: a step in front of the post (its front faces the player who placed it). */
    private Location stand(HandStore.Post p) {
        Furniture f = furniture(p.id);
        World w = world(p);
        if (f == null || w == null) return null;
        float x = MINE.equals(p.job) ? 16 : 8;
        Location at = core.furniture().modelPoint(f, new org.joml.Vector3f(x, 0, FISH.equals(p.job) ? 8 : -10));
        if (FISH.equals(p.job)) {
            org.bukkit.util.Vector to = new org.bukkit.util.Vector(p.wx + 0.5, p.wy + 0.5, p.wz + 0.5).subtract(at.toVector());
            at.setDirection(to);
            at.setPitch(10);
        } else {
            Location front = core.furniture().modelPoint(f, new org.joml.Vector3f(x, 0, MINE.equals(p.job) ? 40 : -40));
            at.setDirection(front.toVector().subtract(at.toVector()));
            at.setPitch(MINE.equals(p.job) ? 10 : 0);
        }
        at.setY(Math.floor(at.getY() + 0.01));
        return at;
    }

    private boolean someoneNear(HandStore.Post p, World w) {
        double r2 = SHOW * SHOW;
        for (Player pl : w.getPlayers()) {
            Location l = pl.getLocation();
            double dx = l.getX() - p.x, dz = l.getZ() - p.z;
            if (dx * dx + dz * dz <= r2) return true;
        }
        return false;
    }

    private static Material tool(String job) {
        return FISH.equals(job) ? Material.FISHING_ROD : MINE.equals(job) ? Material.IRON_PICKAXE : Material.WOODEN_HOE;
    }

    /** Shows the worker of a post while a player is near (one mannequin a post, never saved), else takes it away. */
    private void show(HandStore.Post p) {
        World w = world(p);
        HandStore.Hand h = handAt(p);
        HandSpec.Job j = job(p.job);
        if (w == null || h == null || j == null || !someoneNear(p, w)) {
            hide(p.id);
            return;
        }
        Mannequin m = shown.get(p.id);
        if (m != null && m.isValid()) return;
        Location at = stand(p);
        if (at == null) return;
        String label = Lang.raw("hand.label").replace("{name}", h.name).replace("{job}", j.name()).replace("{level}", String.valueOf(h.level));
        Mannequin made = StaffModule.mannequin(at, j.look(h.look), label, eco.getLogger());
        made.getEquipment().setItemInMainHand(new ItemStack(tool(p.job)));
        shown.put(p.id, made);
    }

    private void hide(UUID post) {
        Mannequin m = shown.remove(post);
        if (m != null && m.isValid()) m.remove();
    }

    private void hideAll() {
        for (UUID id : List.copyOf(shown.keySet())) hide(id);
    }

    /** The farm worker steps beside the crop it just took and swings. */
    private void walkTo(HandStore.Post p, Block crop) {
        Mannequin m = shown.get(p.id);
        if (m == null || !m.isValid()) return;
        Location at = crop.getLocation().add(0.5, 0, 0.5);
        Location from = m.getLocation();
        org.bukkit.util.Vector step = from.toVector().subtract(at.toVector()).setY(0);
        if (step.lengthSquared() < 1e-4) step = new org.bukkit.util.Vector(1, 0, 0);
        at.add(step.normalize().multiply(0.9));
        at.setDirection(crop.getLocation().add(0.5, 0, 0.5).toVector().subtract(at.toVector()));
        at.setPitch(35);
        m.teleport(at);
        m.swingMainHand();
    }

    /** The fishing worker's catch: a splash at its float and a swing (a rare one sparkles). */
    private void splash(HandStore.Post p, boolean rare) {
        Mannequin m = shown.get(p.id);
        World w = world(p);
        if (m == null || !m.isValid() || w == null) return;
        Location water = new Location(w, p.wx + 0.5, p.wy + 0.9, p.wz + 0.5);
        m.swingMainHand();
        w.spawnParticle(Particle.SPLASH, water, 12, 0.3, 0.05, 0.3, 0.1);
        w.playSound(water, Sound.ENTITY_FISHING_BOBBER_SPLASH, 0.5f, 1.0f);
        if (rare) w.spawnParticle(Particle.HAPPY_VILLAGER, water.add(0, 0.4, 0), 8, 0.3, 0.3, 0.3, 0);
    }

    /** The mining worker comes up with its ores: a swing at the mouth of the shaft, stone dust, a gem's sparkle. */
    private void dig(HandStore.Post p, boolean gem) {
        Mannequin m = shown.get(p.id);
        World w = world(p);
        Furniture f = furniture(p.id);
        if (m == null || !m.isValid() || w == null || f == null) return;
        Location mouth = core.furniture().modelPoint(f, new org.joml.Vector3f(16, 8, 6));
        m.swingMainHand();
        w.spawnParticle(Particle.BLOCK, mouth, 14, 0.4, 0.4, 0.2, 0.1, Material.STONE.createBlockData());
        w.playSound(mouth, Sound.BLOCK_STONE_BREAK, 0.5f, 0.9f);
        if (gem) w.spawnParticle(Particle.HAPPY_VILLAGER, mouth, 8, 0.4, 0.4, 0.3, 0);
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        String w = e.getWorld().getName();
        int cx = e.getChunk().getX(), cz = e.getChunk().getZ();
        HandStore.Post p = store.postIn(w, cx, cz);
        if (p == null) return;
        // after the scarecrow's catch-up (a tick after the load): the crops show what grew
        Bukkit.getScheduler().runTaskLater(eco, () -> {
            if (loaded(p) && store.post(p.id) != null) settle(p);
        }, 2L);
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent e) {
        HandStore.Post p = store.postIn(e.getWorld().getName(), e.getChunk().getX(), e.getChunk().getZ());
        if (p == null) return;
        settle(p);
        hide(p.id);
        store.save(p);
        dirty.remove(p.id);
    }

    // ------------------------------------------------------------------------------------------ placing · breaking

    private static String behaviorOf(CustomItem item) {
        return item.furniture() == null ? null : item.furniture().behavior();
    }

    private HandSpec.Job postJob(String behavior) {
        for (HandSpec.Job j : spec.jobs().values()) if (postBehavior(j).equals(behavior)) return j;
        return null;
    }

    private HandSpec.Job binJob(String behavior) {
        for (HandSpec.Job j : spec.jobs().values()) if (binBehavior(j).equals(behavior)) return j;
        return null;
    }

    private static boolean bypass(Player p) {
        return p.hasPermission("stsv.economy.land.bypass");
    }

    /** Its owner, the people of the land it stands on, an operator. */
    private boolean mayUse(Player p, UUID owner, Location at) {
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

    /** The water a fishing spot fishes: the nearest water block around it (a step out and one down), or null. */
    static Block waterNear(Block anchor) {
        Block best = null;
        double bestD = Double.MAX_VALUE;
        for (int dy = -2; dy <= 0; dy++) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            Block b = anchor.getRelative(dx, dy, dz);
            if (b.getType() != Material.WATER) continue;
            double d = dx * dx + dz * dz + dy * dy * 0.5;
            if (d < bestD) {
                bestD = d;
                best = b;
            }
        }
        return best;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(FurniturePlaceEvent e) {
        String behavior = behaviorOf(e.getFurniture().item());
        HandSpec.Job post = postJob(behavior), bin = binJob(behavior);
        if (post == null && bin == null) return;
        Player p = e.getPlayer();
        Block anchor = e.getFurniture().location().getBlock();
        String no = whereProblem(p, anchor);
        if (no == null && post != null && store.postIn(anchor.getWorld().getName(), anchor.getX() >> 4, anchor.getZ() >> 4) != null) {
            no = "hand.post-chunk";
        }
        if (no == null && bin != null && store.binIn(anchor.getWorld().getName(), anchor.getX() >> 4, anchor.getZ() >> 4) != null) {
            no = "hand.bin-chunk";
        }
        if (no == null && post != null && FISH.equals(post.id()) && waterNear(anchor) == null) no = "hand.post-water";
        if (no != null) {
            e.setCancelled(true);
            HudModule.flash(p, Lang.mm(no));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(FurnitureBreakEvent e) {
        String behavior = behaviorOf(e.getFurniture().item());
        HandSpec.Job post = postJob(behavior), bin = binJob(behavior);
        if (post == null && bin == null) return;
        UUID id = e.getFurniture().display().getUniqueId();
        Player p = e.getPlayer();
        UUID owner = post != null ? (store.post(id) == null ? null : store.post(id).owner) : (store.bin(id) == null ? null : store.bin(id).owner);
        if (owner != null && !mayUse(p, owner, e.getFurniture().location())) {
            e.setCancelled(true);
            HudModule.flash(p, Lang.mm("hand.not-yours", "owner", Players.name(owner)));
            return;
        }
        if (bin != null) {
            HandStore.Bin b = store.bin(id);
            if (b == null) return;
            HandStore.Post at = postOf(b);
            if (at != null && loaded(at)) settle(at);
            if (!b.empty()) {
                e.setCancelled(true);
                HudModule.flash(p, Lang.mm("hand.bin-not-empty"));
            }
        }
    }

    /** Puts the owner's worker of this work at a post (it leaves the post it was at). */
    private void assign(HandStore.Hand h, HandStore.Post p) {
        HandStore.Post was = store.post(h.post);
        if (was != null) {
            settle(was);
            hide(was.id);
        }
        settle(p);
        HandStore.Hand other = store.at(p.id);
        if (other != null && other != h) {
            other.post = null;
            store.save(other);
        }
        hide(p.id);
        h.post = p.id;
        store.save(h);
        p.last = now();
        p.carry = 0;
        store.save(p);
        show(p);
    }

    private final class PostBehavior implements FurnitureBehavior {
        private final HandSpec.Job job;

        PostBehavior(HandSpec.Job job) {
            this.job = job;
        }

        @Override
        public void onPlace(Player player, Furniture furniture, ItemStack from) {
            Block b = furniture.location().getBlock();
            String habitat = null;
            int wx = b.getX(), wy = b.getY(), wz = b.getZ();
            if (FISH.equals(job.id())) {
                Block water = waterNear(b);
                if (water != null) {
                    wx = water.getX();
                    wy = water.getY();
                    wz = water.getZ();
                    habitat = habitatAt(water);
                }
            }
            HandStore.Post p = new HandStore.Post(furniture.display().getUniqueId(), job.id(), player.getUniqueId(), b.getWorld().getName(),
                    b.getWorld().getUID(), b.getX(), b.getY(), b.getZ(), habitat, wx, wy, wz, now());
            if (FARM.equals(job.id()) && core.crops() != null && core.crops().scarecrows() != null) {
                p.scarecrow = core.crops().scarecrows().add(p.world, p.x, p.y, p.z, p.owner);
            }
            store.save(p);
            player.playSound(furniture.location(), Sound.BLOCK_WOOD_PLACE, 0.8f, 1.0f);
            HandStore.Bin bin = binOf(p);
            String water = habitat == null ? "" : habitatName(habitat);
            player.sendMessage(Lang.msg("hand.post-placed." + job.id(), "water", water, "bin", Lang.raw("hand.bin." + job.id())));
            if (bin == null) player.sendMessage(Lang.msg("hand.post-no-bin", "bin", Lang.raw("hand.bin." + job.id())));
            // the owner's worker of this work with nowhere to work starts here
            HandStore.Hand h = store.of(player.getUniqueId(), job.id());
            if (h != null && store.post(h.post) == null) {
                assign(h, p);
                player.sendMessage(Lang.msg("hand.assigned", "name", h.name, "job", job.name(), "level", h.level));
            }
        }

        @Override
        public void onInteract(Player player, Furniture furniture) {
            HandStore.Post p = store.post(furniture.display().getUniqueId());
            if (p == null) {
                HudModule.flash(player, Lang.mm("hand.post-lost"));
                return;
            }
            if (!mayUse(player, p.owner, furniture.location())) {
                HudModule.flash(player, Lang.mm("hand.not-yours", "owner", Players.name(p.owner)));
                return;
            }
            settle(p);
            openPost(player, p);
        }

        @Override
        public void onBreak(Player player, Furniture furniture) {
            HandStore.Post p = store.post(furniture.display().getUniqueId());
            if (p == null) return;
            if (loaded(p)) settle(p);
            HandStore.Hand h = store.at(p.id);
            if (h != null) {
                h.post = null;
                store.save(h);
            }
            if (p.scarecrow && core.crops() != null && core.crops().scarecrows() != null) {
                core.crops().scarecrows().removeAt(p.world, p.x, p.y, p.z);
            }
            hide(p.id);
            store.removePost(p.id);
            dirty.remove(p.id);
        }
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

    private String habitatName(String habitat) {
        FishSpec.Group g = eco.fishing() == null ? null : eco.fishing().spec().groups().get(habitat);
        return g == null ? habitat : g.name();
    }

    private NamespacedKey model(HandSpec.Job j, int tier) {
        String base = j.bin().contains(":") ? j.bin().substring(j.bin().indexOf(':') + 1) : j.bin();
        return new NamespacedKey("economy", "model/" + base + "_" + Math.clamp(tier, 0, HandSpec.MAX_TIER));
    }

    private void looks(HandStore.Bin b, HandSpec.Job j) {
        Furniture f = furniture(b.id);
        if (f != null) core.furniture().setModel(f, model(j, b.tier));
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
            core.furniture().setModel(furniture, model(job, bin.tier));
            player.playSound(furniture.location(), Sound.BLOCK_BARREL_CLOSE, 0.8f, 1.0f);
            player.sendMessage(Lang.msg("hand.bin-placed", "bin", Lang.raw("hand.bin." + job.id()), "tier", tierName(bin.tier),
                    "hours", one(spec.keepHours(bin.tier))));
        }

        @Override
        public void onInteract(Player player, Furniture furniture) {
            HandStore.Bin b = store.bin(furniture.display().getUniqueId());
            if (b == null) {
                HudModule.flash(player, Lang.mm("hand.post-lost"));
                return;
            }
            if (!mayUse(player, b.owner, furniture.location())) {
                HudModule.flash(player, Lang.mm("hand.not-yours", "owner", Players.name(b.owner)));
                return;
            }
            HandStore.Post p = postOf(b);
            if (p != null) settle(p);
            openBin(player, b);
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
                meta.setItemModel(model(job, tier));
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

    static String one(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.1f", v);
    }

    static String count(long n) {
        return String.format(java.util.Locale.ROOT, "%,d", n);
    }

    /** Hours of work until a 창고 is full at this rate. */
    String untilFull(HandStore.Bin b, HandSpec.Job j, double rate) {
        if (rate <= 0) return "-";
        return one(Math.round(Math.max(0, capacity(b, j) - b.count()) / Math.max(0.01, j.unit()) / rate * 10) / 10.0);
    }

    /** "시간당 약 1,200번 수확" of a work at a rate. */
    private String rateText(HandSpec.Job j, double rate) {
        return Lang.raw("hand.rate." + j.id()).replace("{n}", count(Math.round(rate)));
    }

    /** What a level adds at a work: the 3×3 chunks, the rare bites, the depths. */
    private List<Component> perk(HandSpec.Job j, int level) {
        List<Component> out = new ArrayList<>();
        switch (j.id()) {
            case FARM -> out.add(Lang.item(spec.reach(j, level) > 0 ? "hand.perk-farm-wide" : "hand.perk-farm-one",
                    "level", j.wideLevel()));
            case FISH -> out.add(Lang.item("hand.perk-fish", "rare", one(Math.round(spec.rare(j, level) * 1000) / 10.0)));
            case MINE -> {
                StringBuilder open = new StringBuilder();
                for (HandSpec.Depth d : spec.open(j, level)) {
                    if (!open.isEmpty()) open.append(" · ");
                    open.append(d.name());
                }
                out.add(Lang.item("hand.perk-mine", "depths", open.toString()));
            }
            default -> { }
        }
        return out;
    }

    /** A worker as a card: its face at its work, its level and the bar to the next, where it works. */
    ItemStack card(HandStore.Hand h, HandSpec.Job j) {
        ItemStack it = head(j.look(h.look));
        List<Component> lore = new ArrayList<>();
        double need = spec.need(h.level);
        if (need <= 0) lore.add(Lang.item("hand.card-level-max", "job", j.name(), "level", h.level));
        else lore.add(Lang.item("hand.card-level", "job", j.name(), "level", h.level, "xp", one(Math.min(need, Math.floor(h.xp * 10) / 10)),
                "need", one(need)));
        lore.add(Lang.item("hand.card-rate", "rate", rateText(j, rate(h, j))));
        lore.addAll(perk(j, h.level));
        HandStore.Post at = store.post(h.post);
        if (at == null) lore.add(Lang.item("hand.card-idle", "post", Lang.raw("hand.post." + j.id())));
        else lore.add(Lang.item("hand.card-post", "post", Lang.raw("hand.post." + j.id()), "x", at.x, "y", at.y, "z", at.z));
        it.editMeta(m -> {
            m.itemName(Lang.item("hand.card-name", "name", h.name));
            m.lore(lore);
            m.setMaxStackSize(1);
        });
        return it;
    }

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
            // a bad key in hands.yml: a plain head
        }
        return it;
    }

    // ------------------------------------------------------------------------------------------ /직원

    /** /직원: first the choice between the company's staff and the workers. */
    public void choose(Player p) {
        core.menus().open(p, CHOOSE, new ChooseMenu());
    }

    public void openList(Player p) {
        core.menus().open(p, LIST, new ListMenu());
    }

    void openPost(Player p, HandStore.Post post) {
        core.menus().open(p, POST, new PostMenu(post.id));
    }

    void openBin(Player p, HandStore.Bin b) {
        core.menus().open(p, FISH.equals(b.job) ? TANK : MINE.equals(b.job) ? CART : GRANARY, new BinMenu(b.id));
    }

    /** Two clicks: the first only arms a button (for 5 s). */
    private static final class Armed {
        String action;
        long at;

        boolean on(String a, long now) {
            return a.equals(action) && now - at < 5000;
        }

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

    private static void tick(Player p) {
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
    }

    private static void no(Player p) {
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
    }

    private final class ChooseMenu implements MenuHandler {
        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            List<Component> lore = new ArrayList<>();
            switch (b.action()) {
                case "hand:company" -> {
                    boolean may = eco.staff() != null && eco.staff().mayManage(v.player());
                    lore.addAll(Lang.items(may ? "hand.choose-company" : "hand.choose-company-locked", "stage", StaffModule.FACTORY_STAGE));
                }
                case "hand:hands" -> lore.addAll(!spec.open() ? Lang.items("hand.choose-hands-soon") : Lang.items("hand.choose-hands", "have", store.of(v.player().getUniqueId()).size(),
                        "all", spec.jobs().size()));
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
            if (action.equals("hand:company")) Bukkit.getScheduler().runTask(eco, () -> {
                if (eco.staff() != null && eco.staff().mayManage(p)) eco.staff().open(p);
                else {
                    no(p);
                    v.fail(Lang.mm("staff.factory-only", "stage", StaffModule.FACTORY_STAGE));
                }
            });
            else if (action.equals("hand:hands") && !spec.open()) {
                no(p);
                v.fail(Lang.mm("hand.soon"));
            } else if (action.equals("hand:hands")) Bukkit.getScheduler().runTask(eco, () -> openList(p));
        }
    }

    private String hire(Player p, HandSpec.Job j) {
        UUID u = p.getUniqueId();
        if (store.of(u, j.id()) != null) return "hand.hire-have";
        if (!core.economy().withdraw(u, spec.hire(), HIRE)) return "hand.no-money";
        HandStore.Hand h = draw(u, j);
        eco.getLogger().info("[일꾼] " + p.getName() + " 님이 " + j.name() + " " + h.name + " 고용");
        p.sendMessage(Lang.msg("hand.hired", "name", h.name, "job", j.name(), "post", Lang.raw("hand.post." + j.id())));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.7f, 1.2f);
        // a post of this work of the owner's with nobody at it: the new worker starts there
        for (HandStore.Post post : store.posts()) {
            if (post.owner.equals(u) && post.job.equals(j.id()) && store.at(post.id) == null) {
                assign(h, post);
                break;
            }
        }
        return null;
    }

    private HandStore.Hand draw(UUID owner, HandSpec.Job j) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        String surname = spec.surnames().get(r.nextInt(spec.surnames().size()));
        return store.add(owner, Lang.raw("hand.name").replace("{surname}", surname), r.nextInt(2), now(), j.id());
    }

    /** The 교육: the bar is full, the owner pays, the worker goes up a level (the hours over run on). */
    private String train(Player p, HandStore.Hand h, HandSpec.Job j) {
        double need = spec.need(h.level);
        if (need <= 0) return "hand.train-max";
        if (h.xp + 1e-9 < need) return "hand.train-not-yet";
        long fee = spec.fee(h.level);
        if (!core.economy().withdraw(p.getUniqueId(), fee, TRAIN)) return "hand.no-money";
        h.xp = Math.max(0, h.xp - need);
        h.level++;
        store.save(h);
        eco.getLogger().info("[일꾼] " + p.getName() + " 님의 " + j.name() + " " + h.name + " Lv" + h.level + " (" + fee + " G)");
        p.sendMessage(Lang.msg("hand.trained", "name", h.name, "job", j.name(), "level", h.level, "rate", rateText(j, rate(h, j))));
        if (FARM.equals(j.id()) && h.level == j.wideLevel()) p.sendMessage(Lang.msg("hand.trained-wide"));
        if (MINE.equals(j.id())) {
            for (HandSpec.Depth d : j.depths()) if (d.level() == h.level) p.sendMessage(Lang.msg("hand.trained-depth", "depth", d.name()));
        }
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.1f);
        HandStore.Post at = store.post(h.post);
        if (at != null) {
            hide(at.id);   // its label shows the new level
            show(at);
        }
        return null;
    }

    /** The 일터 set of a work: its 일터 and a plain 창고, for its price. */
    private String buySet(Player p, HandSpec.Job j) {
        ItemStack post = Items.create(j.post(), 1).orElse(null), bin = Items.create(j.bin(), 1).orElse(null);
        if (post == null || bin == null) return "hand.set-missing";
        if (!core.economy().withdraw(p.getUniqueId(), j.price(), SET + "_" + j.id())) return "hand.no-money";
        for (ItemStack it : List.of(post, bin)) {
            for (ItemStack left : Items.give(p, it)) p.getWorld().dropItemNaturally(p.getLocation(), left);
        }
        p.sendMessage(Lang.msg("hand.set-bought", "job", j.name(), "post", Items.plainName(post), "bin", Items.plainName(bin)));
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        return null;
    }

    private void fire(Player p, HandStore.Hand h) {
        HandStore.Post at = store.post(h.post);
        if (at != null) {
            settle(at);
            hide(at.id);
        }
        store.delete(h);
        eco.getLogger().info("[일꾼] " + p.getName() + " 님이 " + h.name + " (" + h.job + " Lv" + h.level + ") 내보냄");
        p.sendMessage(Lang.msg("hand.fired", "name", h.name));
    }

    private HandSpec.Job jobOf(String action) {
        return job(action.substring(action.lastIndexOf(':') + 1));
    }

    /** /직원 → 일꾼: a column for each work: the worker (or the hire), its 교육, the 일터 set. */
    private final class ListMenu implements MenuHandler {
        private final Armed armed = new Armed();

        @Override
        public Map<String, String> placeholders(MenuView v) {
            return Map.of("have", String.valueOf(store.of(v.player().getUniqueId()).size()), "all", String.valueOf(spec.jobs().size()));
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            UUID u = v.player().getUniqueId();
            List<Component> lore = new ArrayList<>();
            String a = b.action();
            if (a.equals("hand:info")) {
                lore.addAll(Lang.items("hand.info-lore"));
            } else if (a.equals("hand:back")) {
                lore.add(Lang.item("hand.back-lore"));
            } else if (a.startsWith("hand:worker:")) {
                HandSpec.Job j = jobOf(a);
                if (j == null) return base;
                HandStore.Hand h = store.of(u, j.id());
                if (h != null) {
                    ItemStack c = card(h, j);
                    boolean armedNow = armed.on(a, now());
                    c.editMeta(m -> {
                        List<Component> l = new ArrayList<>(m.lore() == null ? List.of() : m.lore());
                        l.add(Lang.item(armedNow ? "hand.card-fire-armed" : "hand.card-fire"));
                        m.lore(l);
                    });
                    return c;
                }
                base.editMeta(m -> m.itemName(Lang.item("hand.hire-name", "job", j.name())));
                lore.addAll(Lang.items("hand.hire-lore." + j.id(), "price", EconomyModule.format(spec.hire()),
                        "low", rateText(j, spec.perHour(j, 1, 1)), "high", rateText(j, spec.perHour(j, spec.maxLevel(), 1)),
                        "max", spec.maxLevel()));
                if (armed.on(a, now())) lore.add(Lang.item("hand.confirm"));
                if (store.of(u).isEmpty()) base.editMeta(m -> m.setEnchantmentGlintOverride(true));
            } else if (a.startsWith("hand:train:")) {
                HandSpec.Job j = jobOf(a);
                if (j == null) return base;
                HandStore.Hand h = store.of(u, j.id());
                if (h == null) lore.add(Lang.item("hand.train-none", "job", j.name()));
                else {
                    double need = spec.need(h.level);
                    if (need <= 0) lore.add(Lang.item("hand.train-max-lore", "level", h.level));
                    else {
                        boolean ready = h.xp + 1e-9 >= need;
                        HandSpec.Job jj = j;
                        int next = h.level + 1;
                        lore.add(Lang.item("hand.train-next", "level", next, "rate", rateText(jj, spec.perHour(jj, next, ownerFactor(u, jj)))));
                        lore.addAll(perkChange(jj, h.level, next));
                        lore.add(Lang.item(ready ? "hand.train-ready-lore" : "hand.train-wait-lore", "xp",
                                one(Math.min(need, Math.floor(h.xp * 10) / 10)), "need", one(need), "price", EconomyModule.format(spec.fee(h.level))));
                        if (ready && armed.on(a, now())) lore.add(Lang.item("hand.confirm"));
                        if (ready) base.editMeta(m -> m.setEnchantmentGlintOverride(true));
                    }
                }
            } else if (a.startsWith("hand:set:")) {
                HandSpec.Job j = jobOf(a);
                if (j == null) return base;
                lore.addAll(Lang.items("hand.set-lore." + j.id(), "price", EconomyModule.format(j.price()), "hours", one(spec.keepHours(0))));
                if (armed.on(a, now())) lore.add(Lang.item("hand.confirm"));
            } else {
                return base;
            }
            base.editMeta(m -> m.lore(lore));
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            UUID u = p.getUniqueId();
            if (action.equals("hand:back")) {
                Bukkit.getScheduler().runTask(eco, () -> choose(p));
                return;
            }
            HandSpec.Job j = action.startsWith("hand:worker:") || action.startsWith("hand:train:") || action.startsWith("hand:set:")
                    ? jobOf(action) : null;
            if (j == null) return;
            HandStore.Hand h = store.of(u, j.id());
            String no;
            if (action.startsWith("hand:worker:")) {
                if (h != null) {
                    if (click != ClickType.SHIFT_RIGHT) return;
                    if (!armed.click(action, now())) {
                        tick(p);
                        v.refresh();
                        return;
                    }
                    fire(p, h);
                    p.playSound(p.getLocation(), Sound.BLOCK_WOODEN_DOOR_CLOSE, 0.7f, 1.0f);
                    v.refresh();
                    return;
                }
                if (!armed.click(action, now())) {
                    tick(p);
                    v.refresh();
                    return;
                }
                no = hire(p, j);
            } else if (action.startsWith("hand:train:")) {
                if (h == null) {
                    no(p);
                    v.fail(Lang.mm("hand.train-none", "job", j.name()));
                    return;
                }
                if (spec.need(h.level) > 0 && h.xp + 1e-9 >= spec.need(h.level) && !armed.click(action, now())) {
                    tick(p);
                    v.refresh();
                    return;
                }
                no = train(p, h, j);
            } else {
                if (!armed.click(action, now())) {
                    tick(p);
                    v.refresh();
                    return;
                }
                no = buySet(p, j);
            }
            v.refresh();
            if (no != null) {
                no(p);
                v.fail(Lang.mm(no));
            }
        }
    }

    /** What the next level opens, if anything. */
    private List<Component> perkChange(HandSpec.Job j, int from, int to) {
        List<Component> out = new ArrayList<>();
        if (FARM.equals(j.id()) && spec.reach(j, from) == 0 && spec.reach(j, to) > 0) out.add(Lang.item("hand.train-opens-wide"));
        if (FISH.equals(j.id())) out.add(Lang.item("hand.train-rare", "from", one(Math.round(spec.rare(j, from) * 1000) / 10.0),
                "to", one(Math.round(spec.rare(j, to) * 1000) / 10.0)));
        if (MINE.equals(j.id())) {
            for (HandSpec.Depth d : j.depths()) if (d.level() == to) out.add(Lang.item("hand.train-opens-depth", "depth", d.name()));
        }
        return out;
    }

    /** A post's screen: what it does, its worker (here, elsewhere or resting), what its level gives here, its 창고. */
    private final class PostMenu implements MenuHandler {
        private final UUID id;
        private final Armed armed = new Armed();

        PostMenu(UUID id) {
            this.id = id;
        }

        private HandStore.Post post() {
            return store.post(id);
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            HandStore.Post p = post();
            HandSpec.Job j = p == null ? null : job(p.job);
            return Map.of("job", j == null ? "" : j.name(), "post", Lang.raw("hand.post." + (p == null ? FARM : p.job)));
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            HandStore.Post p = post();
            if (p == null) return base;
            HandSpec.Job j = job(p.job);
            if (j == null) return base;
            HandStore.Hand here = handAt(p);
            HandStore.Hand mine = store.of(p.owner, p.job);
            HandStore.Bin bin = binOf(p);
            boolean owner = p.owner.equals(v.player().getUniqueId());
            List<Component> lore = new ArrayList<>();
            switch (b.action()) {
                case "hand:post-info" -> {
                    lore.addAll(Lang.items("hand.post-info." + p.job, "water", p.habitat == null ? "" : habitatName(p.habitat)));
                    if (bin == null) lore.add(Lang.item("hand.post-info-no-bin", "bin", Lang.raw("hand.bin." + p.job)));
                    if (resting(p)) lore.add(Lang.item("hand.post-info-resting"));
                    if (p.scarecrow) lore.add(Lang.item("hand.post-info-scarecrow"));
                }
                case "hand:worker" -> {
                    if (mine == null) {
                        ItemStack empty = new ItemStack(Material.ARMOR_STAND);
                        empty.editMeta(m -> {
                            m.itemName(Lang.item("hand.worker-none"));
                            m.lore(Lang.items("hand.worker-none-lore", "job", j.name()));
                        });
                        return empty;
                    }
                    ItemStack c = card(mine, j);
                    boolean armedNow = armed.on("hand:worker", now());
                    c.editMeta(m -> {
                        List<Component> l = new ArrayList<>(m.lore() == null ? List.of() : m.lore());
                        if (here != null && bin != null) {
                            l.add(Lang.item(full(bin, j) ? "hand.worker-full" : "hand.worker-left", "hours", untilFull(bin, j, rate(here, j))));
                        }
                        if (owner) l.add(Lang.item(here != null ? (armedNow ? "hand.worker-off-armed" : "hand.worker-off")
                                : (armedNow ? "hand.worker-come-armed" : "hand.worker-come")));
                        m.lore(l);
                    });
                    return c;
                }
                case "hand:skill" -> {
                    int lv = mine == null ? 1 : mine.level;
                    switch (j.id()) {
                        case FARM -> {
                            base.editMeta(m -> m.itemName(Lang.item("hand.skill-farm")));
                            lore.add(Lang.item(spec.reach(j, lv) > 0 ? "hand.skill-farm-wide" : "hand.skill-farm-one", "level", j.wideLevel()));
                            if (spec.reach(j, lv) > 0) lore.add(Lang.item("hand.skill-farm-chunks", "n", farmChunks(p, 1).size()));
                        }
                        case FISH -> {
                            base.editMeta(m -> m.itemName(Lang.item("hand.skill-fish")));
                            lore.add(Lang.item("hand.perk-fish", "rare", one(Math.round(spec.rare(j, lv) * 1000) / 10.0)));
                            lore.add(Lang.item("hand.skill-fish-legend"));
                        }
                        case MINE -> {
                            HandSpec.Depth now = depth(p, j, lv);
                            base.editMeta(m -> m.itemName(Lang.item("hand.skill-mine", "depth", now == null ? "-" : now.name())));
                            for (HandSpec.Depth d : j.depths()) {
                                boolean open = lv >= d.level();
                                lore.add(Lang.item(d == now ? "hand.depth-now" : open ? "hand.depth-open" : "hand.depth-locked",
                                        "depth", d.name(), "ores", oreNames(d), "level", d.level()));
                            }
                            if (owner && spec.open(j, lv).size() > 1) lore.add(Lang.item("hand.depth-click"));
                        }
                        default -> {
                            return base;
                        }
                    }
                }
                case "hand:open-bin" -> {
                    if (bin == null) lore.add(Lang.item("hand.post-info-no-bin", "bin", Lang.raw("hand.bin." + p.job)));
                    else lore.add(Lang.item("hand.open-bin-lore", "tier", tierName(bin.tier), "fill", Math.round(fill(bin, j) * 100)));
                }
                default -> {
                    return base;
                }
            }
            base.editMeta(m -> m.lore(lore));
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player pl = v.player();
            HandStore.Post p = post();
            if (p == null) return;
            HandSpec.Job j = job(p.job);
            if (j == null) return;
            switch (action) {
                case "hand:open-bin" -> {
                    HandStore.Bin bin = binOf(p);
                    if (bin == null) {
                        no(pl);
                        v.fail(Lang.mm("hand.post-info-no-bin", "bin", Lang.raw("hand.bin." + p.job)));
                        return;
                    }
                    Bukkit.getScheduler().runTask(eco, () -> openBin(pl, bin));
                }
                case "hand:worker" -> {
                    HandStore.Hand mine = store.of(p.owner, p.job);
                    if (mine == null || !p.owner.equals(pl.getUniqueId())) return;
                    if (!armed.click(action, now())) {
                        tick(pl);
                        v.refresh();
                        return;
                    }
                    if (handAt(p) == mine) {
                        settle(p);
                        mine.post = null;
                        store.save(mine);
                        hide(p.id);
                        pl.sendMessage(Lang.msg("hand.unassigned", "name", mine.name));
                    } else {
                        assign(mine, p);
                        pl.sendMessage(Lang.msg("hand.assigned", "name", mine.name, "job", j.name(), "level", mine.level));
                        pl.playSound(pl.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.7f, 1.1f);
                    }
                    v.refresh();
                }
                case "hand:skill" -> {
                    if (!MINE.equals(j.id()) || !p.owner.equals(pl.getUniqueId())) return;
                    HandStore.Hand mine = store.of(p.owner, p.job);
                    List<HandSpec.Depth> open = spec.open(j, mine == null ? 1 : mine.level);
                    if (open.size() <= 1) return;
                    settle(p);
                    HandSpec.Depth now = depth(p, j, mine == null ? 1 : mine.level);
                    int at = Math.max(0, open.indexOf(now));
                    HandSpec.Depth next = open.get((at + 1) % open.size());
                    p.depth = next.id();
                    store.save(p);
                    tick(pl);
                    pl.sendMessage(Lang.msg("hand.depth-set", "depth", next.name()));
                    v.refresh();
                }
                default -> { }
            }
        }
    }

    private String oreNames(HandSpec.Depth d) {
        StringBuilder sb = new StringBuilder();
        for (String ore : d.ores().keySet()) {
            ItemStack it = Items.create(ore, 1).orElse(null);
            if (it == null) continue;
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append(Items.plainName(it));
        }
        return sb.toString();
    }

    /** A 창고's screen: what it holds by kind (a click takes as much as fits), take all, the seeds or the 놓아주기 switch, the upgrade. */
    private final class BinMenu implements MenuHandler {
        private final UUID id;
        private final Armed armed = new Armed();
        private List<String> keys = List.of();

        BinMenu(UUID id) {
            this.id = id;
        }

        private HandStore.Bin bin() {
            return store.bin(id);
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            HandStore.Bin b = bin();
            HandSpec.Job j = b == null ? null : job(b.job);
            if (b == null || j == null) return Map.of("tier", "", "fill", "");
            return Map.of("tier", tierName(b.tier), "fill", Math.round(fill(b, j) * 100) + "%");
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            HandStore.Bin b = bin();
            if (b == null) return List.of();
            List<String> ks = new ArrayList<>();
            List<ItemStack> out = new ArrayList<>();
            for (Map.Entry<String, Long> e : b.stock.entrySet()) {
                ItemStack it = Items.create(e.getKey(), 1).orElse(null);
                if (it == null) continue;
                long n = e.getValue();
                it.setAmount((int) Math.clamp(n, 1, it.getMaxStackSize()));
                it.editMeta(m -> {
                    List<Component> lore = new ArrayList<>(m.hasLore() && m.lore() != null ? m.lore() : List.of());
                    lore.add(Lang.item("hand.stock-count", "n", count(n)));
                    lore.add(Lang.item("hand.stock-take"));
                    m.lore(lore);
                });
                ks.add(e.getKey());
                out.add(it);
            }
            keys = ks;
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            HandStore.Bin b = bin();
            if (b == null || index < 0 || index >= keys.size()) return;
            take(v.player(), b, List.of(keys.get(index)));
            v.refresh();
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button btn, ItemStack base) {
            if (base == null) return null;
            HandStore.Bin b = bin();
            HandSpec.Job j = b == null ? null : job(b.job);
            if (b == null || j == null) return base;
            HandStore.Post p = postOf(b);
            HandStore.Hand h = p == null ? null : handAt(p);
            List<Component> lore = new ArrayList<>();
            switch (btn.action()) {
                case "hand:bin-info" -> {
                    lore.add(Lang.item("hand.bin-info-size", "tier", tierName(b.tier), "hours", one(spec.keepHours(b.tier)),
                            "have", count(b.count()), "all", count(capacity(b, j))));
                    if (h == null) lore.add(Lang.item("hand.bin-info-idle"));
                    else lore.add(Lang.item(full(b, j) ? "hand.bin-info-full" : "hand.bin-info-left", "name", h.name,
                            "hours", untilFull(b, j, rate(h, j))));
                    lore.addAll(Lang.items("hand.bin-info." + j.id()));
                }
                case "hand:upgrade" -> {
                    int next = b.tier + 1;
                    if (next > HandSpec.MAX_TIER) lore.add(Lang.item("hand.upgrade-max"));
                    else {
                        lore.add(Lang.item("hand.upgrade-lore", "tier", tierName(next), "hours", one(spec.keepHours(next)),
                                "price", EconomyModule.format(spec.upgradeCost(next))));
                        if (!b.owner.equals(v.player().getUniqueId())) lore.add(Lang.item("hand.upgrade-owner"));
                        if (armed.on("hand:upgrade", now())) lore.add(Lang.item("hand.confirm"));
                    }
                }
                case "hand:take-all" -> lore.add(Lang.item("hand.take-all-lore", "count", count(b.count())));
                case "hand:seeds" -> {
                    int n = 0;
                    for (ItemStack it : b.seeds) n += it.getAmount();
                    lore.addAll(Lang.items("hand.seeds-lore", "count", n));
                }
                case "hand:release" -> lore.addAll(Lang.items(b.release ? "hand.release-on" : "hand.release-off"));
                default -> {
                    return base;
                }
            }
            base.editMeta(m -> m.lore(lore));
            if (btn.action().equals("hand:release") && b.release) base.editMeta(m -> m.setEnchantmentGlintOverride(true));
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player pl = v.player();
            HandStore.Bin b = bin();
            HandSpec.Job j = b == null ? null : job(b.job);
            if (b == null || j == null) return;
            switch (action) {
                case "hand:take-all" -> take(pl, b, List.copyOf(b.stock.keySet()));
                case "hand:seeds" -> takeSeeds(pl, b);
                case "hand:release" -> {
                    b.release = !b.release;
                    store.save(b);
                    tick(pl);
                }
                case "hand:upgrade" -> {
                    int next = b.tier + 1;
                    if (next > HandSpec.MAX_TIER || !b.owner.equals(pl.getUniqueId())) {
                        no(pl);
                        return;
                    }
                    if (!armed.click(action, now())) {
                        tick(pl);
                        v.refresh();
                        return;
                    }
                    long cost = spec.upgradeCost(next);
                    if (!core.economy().withdraw(pl.getUniqueId(), cost, UPGRADE)) {
                        no(pl);
                        v.refresh();
                        v.fail(Lang.mm("hand.no-money"));
                        return;
                    }
                    b.tier = next;
                    store.save(b);
                    looks(b, j);
                    pl.sendMessage(Lang.msg("hand.upgraded", "bin", Lang.raw("hand.bin." + j.id()), "tier", tierName(next),
                            "hours", one(spec.keepHours(next))));
                    pl.playSound(pl.getLocation(), Sound.BLOCK_ANVIL_USE, 0.6f, 1.2f);
                    eco.getLogger().info("[일꾼] " + pl.getName() + " 님의 " + Lang.raw("hand.bin." + j.id()) + " " + next + "강 (" + cost + " G)");
                }
                default -> {
                    return;
                }
            }
            v.refresh();
        }
    }

    /** Moves the counts of these kinds out of a 창고 into the player's bag, a stack at a time, as much as fits. */
    private void take(Player p, HandStore.Bin b, List<String> which) {
        long took = 0;
        boolean blocked = false;
        outer:
        for (String key : which) {
            long have = b.stock.getOrDefault(key, 0L);
            while (have > 0) {
                ItemStack one = Items.create(key, 1).orElse(null);
                if (one == null) break;
                int n = (int) Math.min(have, one.getMaxStackSize());
                one.setAmount(n);
                int left = 0;
                for (ItemStack l : p.getInventory().addItem(one).values()) left += l.getAmount();
                int put = n - left;
                have -= put;
                took += put;
                if (left > 0) {
                    blocked = true;
                    if (have > 0) b.stock.put(key, have);
                    else b.stock.remove(key);
                    break outer;
                }
            }
            if (have > 0) b.stock.put(key, have);
            else b.stock.remove(key);
        }
        store.save(b);
        if (took > 0) p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.0f);
        if (blocked && took == 0) {
            no(p);
            HudModule.flash(p, Lang.mm("mail.no-room"));
        }
    }

    private void takeSeeds(Player p, HandStore.Bin b) {
        int took = 0;
        for (ItemStack it : List.copyOf(b.seeds)) {
            int want = it.getAmount();
            int left = 0;
            for (ItemStack l : p.getInventory().addItem(it.clone()).values()) left += l.getAmount();
            took += want - left;
            if (left <= 0) b.seeds.remove(it);
            else it.setAmount(left);
        }
        store.save(b);
        if (took > 0) p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.0f);
        else if (!b.seeds.isEmpty()) {
            no(p);
            HudModule.flash(p, Lang.mm("mail.no-room"));
        }
    }

    // ------------------------------------------------------------------------------------------ /관리자 일꾼

    private void admin() {
        dev.stsv.core.command.AdminRegistry.Completer complete = (s, a) -> a.length == 1 ? List.of("지급", "목록", "레벨")
                : a.length == 2 ? Players.complete(s, a[1]) : a.length == 3 && !a[0].equals("목록") ? List.copyOf(spec.jobs().keySet()) : List.of();
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "일꾼", "지급 <플레이어> <일> | 목록 <플레이어> | 레벨 <플레이어> <일> <레벨>",
                "일꾼: 주기 (그 일의 일꾼이 없을 때) / 그 사람의 일꾼 / 레벨 정하기 (경험치 0)", this::command, complete);
    }

    private void command(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "" : a[0];
        if (a.length < 2 || !List.of("지급", "목록", "레벨").contains(sub) || (sub.equals("지급") && a.length < 3)
                || (sub.equals("레벨") && a.length < 4)) {
            s.sendMessage(Text.msg("<red>/관리자 일꾼 지급 <플레이어> <일> | 목록 <플레이어> | 레벨 <플레이어> <일> <레벨>"));
            return;
        }
        Players.find(a[1], found -> {
            if (found.isEmpty()) {
                s.sendMessage(Lang.msg("staff.admin-no-player", "player", a[1]));
                return;
            }
            UUID u = found.get();
            if (sub.equals("목록")) {
                List<HandStore.Hand> list = store.of(u);
                s.sendMessage(Text.msg("<gold>" + Players.name(u) + "</gold><gray> 님의 일꾼 " + list.size() + "/" + spec.jobs().size()));
                for (HandStore.Hand h : list) {
                    HandStore.Post p = store.post(h.post);
                    s.sendMessage(Text.msg("<gray>#" + h.id + " <white>" + h.name + "</white> " + h.job + " Lv" + h.level + " (" + one(h.xp) + "/"
                            + one(spec.need(h.level)) + "시간)"
                            + (p == null ? " <dark_gray>쉬는 중" : " <green>" + p.world + " " + p.x + "," + p.y + "," + p.z)));
                }
                return;
            }
            HandSpec.Job j = job(a[2]);
            if (j == null) {
                s.sendMessage(Text.msg("<red>일은 " + String.join(", ", spec.jobs().keySet())));
                return;
            }
            if (sub.equals("지급")) {
                if (store.of(u, j.id()) != null) {
                    s.sendMessage(Text.msg("<red>그 사람은 벌써 " + j.name() + " 일꾼이 있어요."));
                    return;
                }
                HandStore.Hand h = draw(u, j);
                s.sendMessage(Text.msg("<green>" + Players.name(u) + " 님에게 " + j.name() + " " + h.name + " (#" + h.id + ") 지급"));
                eco.getLogger().info("[일꾼] " + s.getName() + " 님이 " + Players.accountName(u) + " 에게 " + j.name() + " " + h.name + " 지급");
                return;
            }
            HandStore.Hand h = store.of(u, j.id());
            if (h == null) {
                s.sendMessage(Text.msg("<red>그 사람의 " + j.name() + " 일꾼이 없어요."));
                return;
            }
            try {
                h.level = Math.clamp(Integer.parseInt(a[3]), 1, spec.maxLevel());
                h.xp = 0;
                store.save(h);
                s.sendMessage(Text.msg("<green>" + h.name + " " + j.name() + " Lv" + h.level));
            } catch (NumberFormatException e) {
                s.sendMessage(Text.msg("<red>레벨은 숫자"));
            }
        });
    }
}
