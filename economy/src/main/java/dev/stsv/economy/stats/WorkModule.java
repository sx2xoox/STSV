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
        for (Player p : Bukkit.getOnlinePlayers()) sessions.put(p.getUniqueId(), new Session());
        every(SAMPLE_TICKS, this::sampleAll);
        every(1200L, store::flush);
        eco.calendar().onDaily(this);
        eco.onReset(() -> {
            store.reset();
            sessions.replaceAll((k, v) -> new Session());
        });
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

    @Override
    public void newDay(int day, long dayStart) {
        // what is left of the old day (a part minute, held look-only minutes) goes to the old day
        for (Map.Entry<UUID, Session> e : sessions.entrySet()) {
            Session s = e.getValue();
            resolve(e.getKey(), s.track.endMinute(s.samples * 15));
            resolve(e.getKey(), s.track.flush());
            s.samples = 0;
        }
        store.newDay(day);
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
