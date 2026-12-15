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
 * 일꾼 (hands.yml; /직원 → [일꾼]): people who work on their owner's land with nobody there. One stands at an 일터 (농장 관리소:
 * harvests the ripe crops of its chunk and plants again; 낚시 자리: fishes the water beside it), what it makes goes into the 창고 of
 * that chunk (곳간 · 어창), and it stops when that is full. Apart from the factory's 직원 in every way (hire, dorm, storage, table).
 *
 * <p>A worker has no rolled stats: a 숙련 level of each kind of work (Lv1 .. 10, from the hours it worked at it), and that alone
 * makes it faster. Nothing ticks while nobody is near: a post whose chunk is not loaded is worked out when it loads again (the
 * harvests its crops gave in that time, the fish caught), a loaded one every few seconds (real crops taken, a mannequin at work
 * while a player is within {@link #SHOW} blocks). The 농장 관리소 is its chunk's 허수아비 as well.
 */
public final class HandModule extends EcoModule {

    public static final String CHOOSE = "economy:staff_choose", LIST = "economy:hands", POST = "economy:hand_post",
            GRANARY = "economy:hand_granary", TANK = "economy:hand_tank";
    public static final String FARM = "farm", FISH = "fish";
    /** a 창고 item's tier (kept when it is picked up) */
    public static final NamespacedKey TIER = new NamespacedKey("economy", "hand_bin_tier");
    static final String HIRE = "hand_hire", DORM = "hand_dorm", SET = "hand_set", UPGRADE = "hand_bin_upgrade";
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
    /** at most this many real crops a pass (as the 작업기's per-tick limit) */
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

    // ------------------------------------------------------------------------------------------ reading

    /** How many workers an owner may keep. */
    public int dorm(UUID owner) {
        return Math.min(spec.dormMax(), store.dorm(owner, spec.dormBase()));
    }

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

    /** The owner's bonus on a work: their job is the work's job (in step with their level up to Lv30). */
    private double ownerFactor(UUID owner, HandSpec.Job j) {
        boolean same = j.job() != null && j.job().equals(eco.jobs().job(owner));
        return spec.owner(same, same ? eco.jobs().level(owner) : 0);
    }

    /** Harvests or catches an hour of this worker at this work. */
    double rate(HandStore.Hand h, HandSpec.Job j) {
        return spec.perHour(j, spec.level(h.hours(j.id())), ownerFactor(h.owner, j));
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

    // ------------------------------------------------------------------------------------------ the 창고

    /** Can this go in the 창고 (a 곳간's seeds always can: kept apart, one stack of each, the rest thrown away)? Adds it if so. */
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
        int size = j.size(b.tier);
        if (FISH.equals(j.id())) {
            if (b.count() + it.getAmount() > size) return false;
            stack(b.items, it, Integer.MAX_VALUE);
            return true;
        }
        int left = stack(b.items, it, size);
        if (left <= 0) return true;
        it.setAmount(left);
        return false;
    }

    /** Puts a stack into a list of stacks (filling ones like it first), at most `slots` stacks; returns how many did not fit. */
    static int stack(List<ItemStack> into, ItemStack it, int slots) {
        int left = it.getAmount();
        for (ItemStack have : into) {
            if (left <= 0) break;
            if (!have.isSimilar(it)) continue;
            int n = Math.min(left, have.getMaxStackSize() - have.getAmount());
            if (n <= 0) continue;
            have.setAmount(have.getAmount() + n);
            left -= n;
        }
        while (left > 0 && into.size() < slots) {
            ItemStack one = it.clone();
            int n = Math.min(left, one.getMaxStackSize());
            one.setAmount(n);
            into.add(one);
            left -= n;
        }
        return left;
    }

    /**
     * No room left: an 어창 with its count of fish, a 곳간 with every slot taken (a part stack in the last slots is let be: a
     * harvest of another crop would not fit, and the worker must stop before it takes crops it cannot keep).
     */
    boolean full(HandStore.Bin b, HandSpec.Job j) {
        if (FISH.equals(j.id())) return b.count() >= j.size(b.tier);
        return b.items.size() >= j.size(b.tier);
    }

    /** How full, 0..1. */
    double fill(HandStore.Bin b, HandSpec.Job j) {
        int size = Math.max(1, j.size(b.tier));
        return FISH.equals(j.id()) ? Math.min(1, b.count() / (double) size) : Math.min(1, b.items.size() / (double) size);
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
     * Works a post out up to now: nothing without a worker, a 창고 or while its land rests; a farm's real crops while its chunk is
     * loaded and was a moment ago, else (its chunk was away) the harvests its crops gave in that time by count; a fishing spot's
     * catches by the time.
     */
    void settle(HandStore.Post p) {
        long now = now();
        long dt = now - p.last;
        if (dt <= 0) return;
        HandSpec.Job j = job(p.job);
        HandStore.Hand h = store.at(p.id);
        HandStore.Bin b = binOf(p);
        if (j == null || h == null || b == null || resting(p) || full(b, j)) {
            p.last = now;
            p.carry = 0;
            dirty.put(p.id, now);
            return;
        }
        double rate = rate(h, j);
        int before = spec.level(h.hours(j.id()));
        Map<String, Long> made = new LinkedHashMap<>();
        int done;
        if (FISH.equals(j.id())) done = fish(p, h, j, b, rate, dt, made);
        else if (dt > AWAY_MS) done = farmAway(p, j, b, rate, dt, made);
        else done = farmHere(p, j, b, rate, dt, made);
        p.last = now;
        dirty.put(p.id, now);
        if (done <= 0) return;
        h.hours.merge(j.id(), done / rate, Double::sum);
        store.save(h);
        store.save(b);
        if (eco.work() != null && !made.isEmpty()) eco.work().automated(p.owner, made);
        int after = spec.level(h.hours(j.id()));
        if (after > before) {
            Player o = Bukkit.getPlayer(p.owner);
            if (o != null) o.sendMessage(Lang.msg("hand.level-up", "name", h.name, "job", j.name(), "level", after));
        }
    }

    private void count(Map<String, Long> made, ItemStack it) {
        made.merge(Items.key(it), (long) it.getAmount(), Long::sum);
    }

    /** A fishing spot: catches by the time (the worker's rate), each of the water's fish at a plain player's odds. */
    private int fish(HandStore.Post p, HandStore.Hand h, HandSpec.Job j, HandStore.Bin b, double rate, long dt, Map<String, Long> made) {
        FishSpec fs = eco.fishing() == null ? null : eco.fishing().spec();
        if (fs == null || p.habitat == null) return 0;
        p.carry += rate * dt / 3_600_000.0;
        int n = (int) Math.floor(p.carry);
        if (n <= 0) return 0;
        p.carry -= n;
        double rare = outsider();
        List<FishSpec.Rarity> rarities = new ArrayList<>(fs.rarities().values());
        int done = 0;
        for (int i = 0; i < n; i++) {
            FishSpec.Rarity tier = fs.tier(rare, rnd);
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

    /** A farm whose chunk was away: the harvests its crops gave in that time (each crop by its own growth), up to the worker's. */
    private int farmAway(HandStore.Post p, HandSpec.Job j, HandStore.Bin b, double rate, long dt, Map<String, Long> made) {
        World w = world(p);
        if (w == null || core.crops() == null) return 0;
        double hours = dt / 3_600_000.0;
        Map<String, Integer> census = core.crops().census(w, p.cx(), p.cz(), p.y - REACH_Y, p.y + REACH_Y);
        Map<String, Double> per = new LinkedHashMap<>();
        double crops = 0;
        for (Map.Entry<String, Integer> e : census.entrySet()) {
            int ages = core.crops().cycleAges(e.getKey());
            if (ages <= 0) continue;
            double h = e.getValue() * AGES_PER_HOUR / ages;
            per.put(e.getKey(), h);
            crops += h;
        }
        double work = rate * hours + p.carry;
        // the crops that stand ripe now (the scarecrow's catch-up) are that time's growth too: taken for real, not counted twice
        int ripeNow = w.isChunkLoaded(p.cx(), p.cz())
                ? core.crops().ripeIn(w.getChunkAt(p.cx(), p.cz()), p.y - REACH_Y, p.y + REACH_Y).size() : 0;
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

    /** A loaded farm: the ripe crops of its chunk, as many as the worker gets to (a few a pass, real blocks). */
    private int farmHere(HandStore.Post p, HandSpec.Job j, HandStore.Bin b, double rate, long dt, Map<String, Long> made) {
        World w = world(p);
        if (w == null || core.crops() == null) return 0;
        p.carry = Math.min(3, p.carry + rate * dt / 3_600_000.0);
        if (p.carry < 1) return 0;
        Chunk c = w.getChunkAt(p.cx(), p.cz());
        List<Block> ripe = core.crops().ripeIn(c, p.y - REACH_Y, p.y + REACH_Y);
        if (ripe.isEmpty()) {
            p.carry = Math.min(p.carry, 1);   // nothing ripe: it waits (no saving up)
            return 0;
        }
        java.util.Collections.shuffle(ripe, rnd);
        int done = 0;
        boolean[] room = {true};
        for (Block crop : ripe) {
            if (done >= PER_PASS || p.carry < 1 || !room[0]) break;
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
        Location at = core.furniture().modelPoint(f, new org.joml.Vector3f(8, 0, FISH.equals(p.job) ? 8 : -10));
        if (FISH.equals(p.job)) {
            org.bukkit.util.Vector to = new org.bukkit.util.Vector(p.wx + 0.5, p.wy + 0.5, p.wz + 0.5).subtract(at.toVector());
            at.setDirection(to);
            at.setPitch(10);
        } else {
            Location front = core.furniture().modelPoint(f, new org.joml.Vector3f(8, 0, -40));
            at.setDirection(front.toVector().subtract(at.toVector()));
            at.setPitch(0);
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

    /** Shows the worker of a post while a player is near (one mannequin a post, never saved), else takes it away. */
    private void show(HandStore.Post p) {
        World w = world(p);
        HandStore.Hand h = store.at(p.id);
        HandSpec.Job j = job(p.job);
        if (w == null || h == null || j == null || !someoneNear(p, w)) {
            hide(p.id);
            return;
        }
        Mannequin m = shown.get(p.id);
        if (m != null && m.isValid()) return;
        Location at = stand(p);
        if (at == null) return;
        String label = Lang.raw("hand.label").replace("{name}", h.name).replace("{job}", j.name())
                .replace("{level}", String.valueOf(spec.level(h.hours(j.id()))));
        Mannequin made = StaffModule.mannequin(at, j.look(h.look), label, eco.getLogger());
        made.getEquipment().setItemInMainHand(new ItemStack(FISH.equals(p.job) ? Material.FISHING_ROD : Material.WOODEN_HOE));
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
            player.sendMessage(Lang.msg(FISH.equals(job.id()) ? "hand.post-placed-fish" : "hand.post-placed-farm", "water", water,
                    "bin", Lang.raw("hand.bin." + job.id())));
            if (bin == null) player.sendMessage(Lang.msg("hand.post-no-bin", "bin", Lang.raw("hand.bin." + job.id())));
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
                    "size", sizeText(job, bin.tier)));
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
                lore.add(Lang.item("hand.bin-tier-lore", "tier", tierName(tier), "size", sizeText(job, tier)));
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
            for (ItemStack it : b.items) at.getWorld().dropItemNaturally(at, it);   // (a full one cannot be broken: onBreak above)
            for (ItemStack it : b.seeds) at.getWorld().dropItemNaturally(at, it);
        }
    }

    // ------------------------------------------------------------------------------------------ text

    String tierName(int tier) {
        return Lang.raw("hand.tier." + Math.clamp(tier, 0, HandSpec.MAX_TIER));
    }

    /** "27칸" or "180마리". */
    String sizeText(HandSpec.Job j, int tier) {
        return Lang.raw(FISH.equals(j.id()) ? "hand.size-fish" : "hand.size-farm").replace("{n}", String.valueOf(j.size(tier)));
    }

    static String one(double v) {
        return String.format(java.util.Locale.ROOT, "%.1f", v);
    }

    /** Hours of work until a 창고 is full at this rate (what one harvest or catch fills, on average). */
    String untilFull(HandStore.Bin b, HandSpec.Job j, double rate) {
        if (rate <= 0) return "-";
        double left;
        if (FISH.equals(j.id())) left = Math.max(0, j.size(b.tier) - b.count()) / rate;
        else left = Math.max(0, j.size(b.tier) - b.items.size()) * 64 / 2.7 / rate;   // about 2.7 crops a harvest (hands.yml note)
        return one(left);
    }

    /** A worker as a card: its face at its work, its 숙련 at each work, where it works. */
    ItemStack card(HandStore.Hand h) {
        HandStore.Post at = store.post(h.post);
        HandSpec.Job shownJob = job(at == null ? FARM : at.job);
        if (shownJob == null && !spec.jobs().isEmpty()) shownJob = spec.jobs().values().iterator().next();
        ItemStack it = head(shownJob == null ? null : shownJob.look(h.look));
        List<Component> lore = new ArrayList<>();
        for (HandSpec.Job j : spec.jobs().values()) {
            double worked = h.hours(j.id());
            int lv = spec.level(worked);
            lore.add(lv >= HandSpec.MAX_LEVEL ? Lang.item("hand.card-skill-max", "job", j.name(), "level", lv)
                    : Lang.item("hand.card-skill", "job", j.name(), "level", lv, "hours", one(worked), "next", one(worked + spec.toNext(worked))));
        }
        if (at == null) lore.add(Lang.item("hand.card-dorm"));
        else {
            HandSpec.Job j = job(at.job);
            lore.add(Lang.item("hand.card-post", "job", j == null ? at.job : j.name(), "x", at.x, "y", at.y, "z", at.z,
                    "rate", j == null ? "-" : one(rate(h, j))));
        }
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
        core.menus().open(p, FISH.equals(b.job) ? TANK : GRANARY, new BinMenu(b.id));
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
                case "hand:hands" -> lore.addAll(Lang.items("hand.choose-hands", "have", store.of(v.player().getUniqueId()).size(),
                        "all", dorm(v.player().getUniqueId())));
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
            else if (action.equals("hand:hands")) Bukkit.getScheduler().runTask(eco, () -> openList(p));
        }
    }

    private String hire(Player p) {
        UUID u = p.getUniqueId();
        if (store.of(u).size() >= dorm(u)) return "hand.dorm-full";
        if (!core.economy().withdraw(u, spec.hire(), HIRE)) return "hand.no-money";
        HandStore.Hand h = draw(u);
        eco.getLogger().info("[일꾼] " + p.getName() + " 님이 " + h.name + " 고용");
        p.sendMessage(Lang.msg("hand.hired", "name", h.name));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.7f, 1.2f);
        return null;
    }

    private HandStore.Hand draw(UUID owner) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        String surname = spec.surnames().get(r.nextInt(spec.surnames().size()));
        return store.add(owner, Lang.raw("hand.name").replace("{surname}", surname), r.nextInt(2), now());
    }

    private String growDorm(Player p) {
        UUID u = p.getUniqueId();
        int now = dorm(u);
        if (now >= spec.dormMax()) return "hand.dorm-max";
        if (!core.economy().withdraw(u, spec.dormPrice(), DORM)) return "hand.no-money";
        store.setDorm(u, now + 1);
        p.sendMessage(Lang.msg("hand.dorm-grown", "slots", now + 1));
        p.playSound(p.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.8f, 1.0f);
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
        eco.getLogger().info("[일꾼] " + p.getName() + " 님이 " + h.name + " 내보냄");
        p.sendMessage(Lang.msg("hand.fired", "name", h.name));
    }

    private HandSpec.Job jobOf(String action) {
        return job(action.substring(action.lastIndexOf(':') + 1));
    }

    private final class ListMenu implements MenuHandler {
        private final Armed armed = new Armed();
        private List<Long> shownIds = List.of();

        @Override
        public Map<String, String> placeholders(MenuView v) {
            UUID u = v.player().getUniqueId();
            return Map.of("have", String.valueOf(store.of(u).size()), "all", String.valueOf(dorm(u)));
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            List<Long> ids = new ArrayList<>();
            List<ItemStack> out = new ArrayList<>();
            for (HandStore.Hand h : store.of(v.player().getUniqueId())) {
                ids.add(h.id);
                ItemStack card = card(h);
                boolean armedNow = armed.on("fire:" + h.id, now());
                card.editMeta(m -> {
                    List<Component> lore = new ArrayList<>(m.lore() == null ? List.of() : m.lore());
                    lore.add(Lang.item(armedNow ? "hand.card-fire-armed" : "hand.card-fire"));
                    m.lore(lore);
                });
                out.add(card);
            }
            shownIds = ids;
            if (out.isEmpty()) {
                ItemStack note = new ItemStack(Material.PAPER);
                note.editMeta(m -> m.itemName(Lang.item("hand.list-empty")));
                out.add(note);
            }
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            if (index < 0 || index >= shownIds.size() || click != ClickType.SHIFT_RIGHT) return;
            long id = shownIds.get(index);
            Player p = v.player();
            HandStore.Hand h = store.hand(id);
            if (h == null || !h.owner.equals(p.getUniqueId())) return;
            if (!armed.click("fire:" + id, now())) {
                tick(p);
                v.refresh();
                return;
            }
            fire(p, h);
            p.playSound(p.getLocation(), Sound.BLOCK_WOODEN_DOOR_CLOSE, 0.7f, 1.0f);
            v.refresh();
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            UUID u = v.player().getUniqueId();
            List<Component> lore = new ArrayList<>();
            String a = b.action();
            if (a.equals("hand:info")) {
                lore.addAll(Lang.items("hand.info-lore"));
            } else if (a.equals("hand:hire")) {
                lore.add(Lang.item("hand.hire-price", "price", EconomyModule.format(spec.hire())));
                lore.add(Lang.item("hand.hire-room", "have", store.of(u).size(), "all", dorm(u)));
                if (armed.on(a, now())) lore.add(Lang.item("hand.confirm"));
                if (store.of(u).isEmpty()) base.editMeta(m -> m.setEnchantmentGlintOverride(true));
            } else if (a.equals("hand:dorm")) {
                int now = dorm(u);
                if (now >= spec.dormMax()) lore.add(Lang.item("hand.dorm-max-lore", "all", now));
                else lore.add(Lang.item("hand.dorm-lore", "all", now, "price", EconomyModule.format(spec.dormPrice()), "max", spec.dormMax()));
                if (armed.on(a, now())) lore.add(Lang.item("hand.confirm"));
            } else if (a.startsWith("hand:set:")) {
                HandSpec.Job j = jobOf(a);
                if (j == null) return base;
                lore.addAll(Lang.items("hand.set-lore." + j.id(), "price", EconomyModule.format(j.price()), "size", sizeText(j, 0),
                        "per", one(j.perHour() * spec.speed(1)), "top", one(j.perHour())));
                if (armed.on(a, now())) lore.add(Lang.item("hand.confirm"));
            } else if (a.equals("hand:back")) {
                lore.add(Lang.item("hand.back-lore"));
            } else {
                return base;
            }
            base.editMeta(m -> m.lore(lore));
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            if (action.equals("hand:back")) {
                Bukkit.getScheduler().runTask(eco, () -> choose(p));
                return;
            }
            boolean money = action.equals("hand:hire") || action.equals("hand:dorm") || action.startsWith("hand:set:");
            if (!money) return;
            if (!armed.click(action, now())) {
                tick(p);
                v.refresh();
                return;
            }
            String no;
            if (action.equals("hand:hire")) no = hire(p);
            else if (action.equals("hand:dorm")) no = growDorm(p);
            else {
                HandSpec.Job j = jobOf(action);
                no = j == null ? "hand.set-missing" : buySet(p, j);
            }
            if (no != null) {
                no(p);
                v.refresh();
                v.fail(Lang.mm(no));
                return;
            }
            v.refresh();
        }
    }

    /** A post's screen: what it does, who works here, the idle workers to put here, its 창고. */
    private final class PostMenu implements MenuHandler {
        private final UUID id;
        private final Armed armed = new Armed();
        private List<Long> idle = List.of();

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
        public List<ItemStack> list(MenuView v) {
            HandStore.Post p = post();
            List<Long> ids = new ArrayList<>();
            List<ItemStack> out = new ArrayList<>();
            if (p != null && p.owner.equals(v.player().getUniqueId())) {
                for (HandStore.Hand h : store.of(p.owner)) {
                    if (h.post != null && store.post(h.post) != null) continue;
                    ids.add(h.id);
                    ItemStack card = card(h);
                    card.editMeta(m -> {
                        List<Component> lore = new ArrayList<>(m.lore() == null ? List.of() : m.lore());
                        lore.add(Lang.item("hand.card-assign"));
                        m.lore(lore);
                    });
                    out.add(card);
                }
            }
            idle = ids;
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            HandStore.Post p = post();
            Player pl = v.player();
            if (p == null || index < 0 || index >= idle.size() || !p.owner.equals(pl.getUniqueId())) return;
            HandStore.Hand h = store.hand(idle.get(index));
            if (h == null || !h.owner.equals(pl.getUniqueId())) return;
            settle(p);   // the one before stops here
            HandStore.Hand was = store.at(p.id);
            if (was != null) {
                was.post = null;
                store.save(was);
            }
            hide(p.id);
            h.post = p.id;
            store.save(h);
            p.last = now();
            p.carry = 0;
            store.save(p);
            HandSpec.Job j = job(p.job);
            pl.sendMessage(Lang.msg("hand.assigned", "name", h.name, "job", j == null ? p.job : j.name(),
                    "level", j == null ? 1 : spec.level(h.hours(j.id()))));
            pl.playSound(pl.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.7f, 1.1f);
            show(p);
            v.refresh();
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            HandStore.Post p = post();
            if (p == null) return base;
            HandSpec.Job j = job(p.job);
            HandStore.Hand h = store.at(p.id);
            HandStore.Bin bin = binOf(p);
            List<Component> lore = new ArrayList<>();
            switch (b.action()) {
                case "hand:post-info" -> {
                    lore.addAll(Lang.items("hand.post-info." + p.job, "water", p.habitat == null ? "" : habitatName(p.habitat)));
                    if (bin == null) lore.add(Lang.item("hand.post-info-no-bin", "bin", Lang.raw("hand.bin." + p.job)));
                    if (resting(p)) lore.add(Lang.item("hand.post-info-resting"));
                    if (p.scarecrow) lore.add(Lang.item("hand.post-info-scarecrow"));
                }
                case "hand:worker" -> {
                    if (h == null) {
                        ItemStack empty = new ItemStack(Material.ARMOR_STAND);
                        empty.editMeta(m -> {
                            m.itemName(Lang.item("hand.worker-none"));
                            m.lore(Lang.items("hand.worker-none-lore"));
                        });
                        return empty;
                    }
                    ItemStack c = card(h);
                    double rate = j == null ? 0 : rate(h, j);
                    boolean armedNow = armed.on("hand:worker", now());
                    c.editMeta(m -> {
                        List<Component> l = new ArrayList<>(m.lore() == null ? List.of() : m.lore());
                        if (bin != null && j != null) {
                            l.add(Lang.item(full(bin, j) ? "hand.worker-full" : "hand.worker-left", "hours", untilFull(bin, j, rate)));
                        }
                        if (p.owner.equals(v.player().getUniqueId())) l.add(Lang.item(armedNow ? "hand.worker-off-armed" : "hand.worker-off"));
                        m.lore(l);
                    });
                    return c;
                }
                case "hand:open-bin" -> {
                    if (bin == null || j == null) lore.add(Lang.item("hand.post-info-no-bin", "bin", Lang.raw("hand.bin." + p.job)));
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
            if (action.equals("hand:open-bin")) {
                HandStore.Bin bin = binOf(p);
                if (bin == null) {
                    no(pl);
                    v.fail(Lang.mm("hand.post-info-no-bin", "bin", Lang.raw("hand.bin." + p.job)));
                    return;
                }
                Bukkit.getScheduler().runTask(eco, () -> openBin(pl, bin));
                return;
            }
            if (action.equals("hand:worker")) {
                HandStore.Hand h = store.at(p.id);
                if (h == null || !p.owner.equals(pl.getUniqueId())) return;
                if (!armed.click(action, now())) {
                    tick(pl);
                    v.refresh();
                    return;
                }
                settle(p);
                h.post = null;
                store.save(h);
                hide(p.id);
                pl.sendMessage(Lang.msg("hand.unassigned", "name", h.name));
                v.refresh();
            }
        }
    }

    /** A 창고's screen: what it holds (a click takes a stack), take all, the seeds or the 놓아주기 switch, the upgrade. */
    private final class BinMenu implements MenuHandler {
        private final UUID id;
        private final Armed armed = new Armed();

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
            String fill = FISH.equals(j.id()) ? b.count() + "/" + j.size(b.tier) : b.items.size() + "/" + j.size(b.tier);
            return Map.of("tier", tierName(b.tier), "fill", fill);
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            HandStore.Bin b = bin();
            if (b == null) return List.of();
            List<ItemStack> out = new ArrayList<>();
            for (ItemStack it : b.items) out.add(it.clone());
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            HandStore.Bin b = bin();
            if (b == null || index < 0 || index >= b.items.size()) return;
            take(v.player(), b, List.of(b.items.get(index)), b.items);
            v.refresh();
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button btn, ItemStack base) {
            if (base == null) return null;
            HandStore.Bin b = bin();
            HandSpec.Job j = b == null ? null : job(b.job);
            if (b == null || j == null) return base;
            HandStore.Post p = postOf(b);
            HandStore.Hand h = p == null ? null : store.at(p.id);
            List<Component> lore = new ArrayList<>();
            switch (btn.action()) {
                case "hand:bin-info" -> {
                    lore.add(Lang.item("hand.bin-info-size", "tier", tierName(b.tier), "size", sizeText(j, b.tier),
                            "fill", Math.round(fill(b, j) * 100)));
                    if (h == null) lore.add(Lang.item("hand.bin-info-idle"));
                    else lore.add(Lang.item(full(b, j) ? "hand.bin-info-full" : "hand.bin-info-left", "name", h.name,
                            "hours", untilFull(b, j, rate(h, j))));
                    lore.addAll(Lang.items("hand.bin-info." + j.id()));
                }
                case "hand:upgrade" -> {
                    int next = b.tier + 1;
                    if (next > HandSpec.MAX_TIER) lore.add(Lang.item("hand.upgrade-max"));
                    else {
                        lore.add(Lang.item("hand.upgrade-lore", "tier", tierName(next), "size", sizeText(j, next),
                                "price", EconomyModule.format(spec.upgradeCost(next))));
                        if (!b.owner.equals(v.player().getUniqueId())) lore.add(Lang.item("hand.upgrade-owner"));
                        if (armed.on("hand:upgrade", now())) lore.add(Lang.item("hand.confirm"));
                    }
                }
                case "hand:take-all" -> lore.add(Lang.item("hand.take-all-lore", "count", b.count()));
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
                case "hand:take-all" -> take(pl, b, List.copyOf(b.items), b.items);
                case "hand:seeds" -> take(pl, b, List.copyOf(b.seeds), b.seeds);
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
                            "size", sizeText(j, next)));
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

    /** Moves stacks out of a 창고 into the player's bag (what does not fit stays). */
    private void take(Player p, HandStore.Bin b, List<ItemStack> which, List<ItemStack> from) {
        int took = 0;
        for (ItemStack it : which) {
            int want = it.getAmount();
            int left = 0;
            for (ItemStack l : p.getInventory().addItem(it.clone()).values()) left += l.getAmount();
            took += want - left;
            if (left <= 0) from.remove(it);
            else it.setAmount(left);
        }
        store.save(b);
        if (took > 0) p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.0f);
        else if (!which.isEmpty()) {
            no(p);
            HudModule.flash(p, Lang.mm("mail.no-room"));
        }
    }

    // ------------------------------------------------------------------------------------------ /관리자 일꾼

    private void admin() {
        dev.stsv.core.command.AdminRegistry.Completer complete = (s, a) -> a.length == 1 ? List.of("지급", "목록", "숙련")
                : a.length == 2 ? Players.complete(s, a[1]) : a.length == 4 && a[0].equals("숙련") ? List.copyOf(spec.jobs().keySet()) : List.of();
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "일꾼", "지급 <플레이어> | 목록 <플레이어> | 숙련 <플레이어> <번호> <일> <시간>",
                "일꾼: 주기 (숙소 무시) / 그 사람의 일꾼 / 숙련 시간 정하기", this::command, complete);
    }

    private void command(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "" : a[0];
        if (a.length < 2 || !List.of("지급", "목록", "숙련").contains(sub) || (sub.equals("숙련") && a.length < 5)) {
            s.sendMessage(Text.msg("<red>/관리자 일꾼 지급 <플레이어> | 목록 <플레이어> | 숙련 <플레이어> <번호> <일> <시간>"));
            return;
        }
        Players.find(a[1], found -> {
            if (found.isEmpty()) {
                s.sendMessage(Lang.msg("staff.admin-no-player", "player", a[1]));
                return;
            }
            UUID u = found.get();
            switch (sub) {
                case "목록" -> {
                    List<HandStore.Hand> list = store.of(u);
                    s.sendMessage(Text.msg("<gold>" + Players.name(u) + "</gold><gray> 님의 일꾼 " + list.size() + "/" + dorm(u)));
                    for (HandStore.Hand h : list) {
                        HandStore.Post p = store.post(h.post);
                        s.sendMessage(Text.msg("<gray>#" + h.id + " <white>" + h.name + "</white> " + HandStore.hours(h.hours)
                                + (p == null ? " <dark_gray>숙소" : " <green>" + p.job + " " + p.world + " " + p.x + "," + p.y + "," + p.z)));
                    }
                }
                case "지급" -> {
                    HandStore.Hand h = draw(u);
                    s.sendMessage(Text.msg("<green>" + Players.name(u) + " 님에게 " + h.name + " (#" + h.id + ") 지급"));
                    eco.getLogger().info("[일꾼] " + s.getName() + " 님이 " + Players.accountName(u) + " 에게 " + h.name + " 지급");
                }
                default -> {
                    try {
                        HandStore.Hand h = store.hand(Long.parseLong(a[2]));
                        double hours = Double.parseDouble(a[4]);
                        if (h == null || !h.owner.equals(u) || !spec.jobs().containsKey(a[3])) {
                            s.sendMessage(Text.msg("<red>그 사람의 일꾼 번호 · 일(" + String.join(", ", spec.jobs().keySet()) + ")을 확인하세요."));
                            return;
                        }
                        h.hours.put(a[3], Math.max(0, hours));
                        store.save(h);
                        s.sendMessage(Text.msg("<green>" + h.name + " " + a[3] + " " + hours + "시간 (Lv" + spec.level(hours) + ")"));
                    } catch (NumberFormatException e) {
                        s.sendMessage(Text.msg("<red>번호와 시간은 숫자"));
                    }
                }
            }
        });
    }
}
