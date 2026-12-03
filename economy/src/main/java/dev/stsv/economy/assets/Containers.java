package dev.stsv.economy.assets;

import dev.stsv.economy.land.ChunkPos;
import dev.stsv.economy.land.Land;
import dev.stsv.economy.land.LandIndex;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.zip.CRC32;

/**
 * 관리자 자산, the containers in the world (chests, barrels, shulker boxes, hoppers, furnaces, dispensers...): whose they are
 * and what they held when last seen. Never loads a chunk: a container is looked at only when it is already loaded:
 * <ul>
 *   <li>when someone closes it (urgent: the next tick),</li>
 *   <li>when its chunk loads (that chunk queued for a later tick, background),</li>
 *   <li>by the slow pass over the loaded chunks of player lands and of placed containers (background, the quiet hours).</li>
 * </ul>
 * Each look is one step of the {@link TickBudget} (copy the items, on the main thread); the value, the bytes and the database
 * write are made on the assets thread, and only a change is written (the same contents: only the time seen, at most hourly).
 *
 * <p>Whose: the player who placed it (recorded from now on, eco_asset_placed), else the owner of the player land it stands
 * on. A container placed outside any land before this was recorded belongs to nobody we know (left out).
 */
public final class Containers implements Listener {

    public record Pos(String world, int x, int y, int z) {
        long chunk() {
            return chunkKey(x >> 4, z >> 4);
        }
    }

    /** seen = last looked at (memory), stored = the time seen as written to the database */
    record Meta(UUID owner, long hash, long seen, long stored, long value, int count, String kind, boolean wild) {}

    /** A container read on the main thread, for the assets thread. */
    record Copy(Pos pos, UUID owner, boolean wild, String kind, ItemStack[] items, long at) {}

    static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
    }

    /** A sighting less than this old is not repeated by a chunk load or the pass (a close always looks again). */
    static final long RESEE_MS = 10 * 60_000L;
    /** Unchanged contents: the time seen is written at most this often. */
    static final long SEEN_WRITE_MS = 60 * 60_000L;

    private final AssetStore store;
    private final TickBudget budget;
    private final Executor worker;
    private final Supplier<LandIndex> lands;
    private final Consumer<Copy> valuer;
    private final java.util.logging.Logger log;
    private final java.util.function.LongConsumer timing;

    final Map<Pos, UUID> placed = new ConcurrentHashMap<>();
    private final Map<String, Map<Long, Set<Pos>>> placedByChunk = new HashMap<>();   // main thread
    final Map<Pos, Meta> known = new ConcurrentHashMap<>();
    private final Set<String> queuedChunks = new HashSet<>();   // main thread: world|key
    private final Set<Pos> queuedBlocks = new HashSet<>();      // main thread
    /** where a container went away, and when: a copy made before that is not recorded (the assets thread runs behind) */
    private final Map<Pos, Long> broken = new ConcurrentHashMap<>();

    private long looked, written, skipped;

    Containers(AssetStore store, TickBudget budget, Executor worker, Supplier<LandIndex> lands, Consumer<Copy> valuer, java.util.logging.Logger log,
               java.util.function.LongConsumer timing) {
        this.timing = timing;
        this.store = store;
        this.budget = budget;
        this.worker = worker;
        this.lands = lands;
        this.valuer = valuer;
        this.log = log;
    }

    void load() {
        placed.clear();
        placedByChunk.clear();
        known.clear();
        for (AssetStore.Placed p : store.loadPlaced()) addPlaced(new Pos(p.world(), p.x(), p.y(), p.z()), p.player());
        for (AssetStore.Snap s : store.loadIndex()) {
            known.put(new Pos(s.world(), s.x(), s.y(), s.z()), new Meta(s.owner(), s.hash(), s.seen(), s.seen(), s.value(), s.count(), s.kind(), s.wild()));
        }
    }

    private void addPlaced(Pos p, UUID who) {
        placed.put(p, who);
        placedByChunk.computeIfAbsent(p.world(), k -> new HashMap<>()).computeIfAbsent(p.chunk(), k -> new HashSet<>()).add(p);
    }

    private void removePlaced(Pos p) {
        if (placed.remove(p) == null) return;
        Map<Long, Set<Pos>> w = placedByChunk.get(p.world());
        if (w == null) return;
        Set<Pos> s = w.get(p.chunk());
        if (s != null && s.remove(p) && s.isEmpty()) w.remove(p.chunk());
    }

    long looked() {
        return looked;
    }

    long written() {
        return written;
    }

    long skipped() {
        return skipped;
    }

    // ------------------------------------------------------------------------------------------
    // Events
    // ------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Block b = e.getBlockPlaced();
        if (!(b.getState(false) instanceof Container)) return;
        Pos p = pos(b);
        long now = System.currentTimeMillis();
        addPlaced(p, e.getPlayer().getUniqueId());
        store.placed(new AssetStore.Placed(p.world(), p.x(), p.y(), p.z(), e.getPlayer().getUniqueId(), now));
        // a shulker box placed full: its contents are now here, not in the inventory
        queueBlock(p, true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        for (Pos p : positions(e.getInventory())) queueBlock(p, true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        gone(e.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        gone(e.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent e) {
        for (Block b : e.blockList()) gone(b);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        for (Block b : e.blockList()) gone(b);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent e) {
        if (e.isNewChunk()) return;
        Chunk c = e.getChunk();
        if (tracked(c.getWorld().getName(), c.getX(), c.getZ())) queueChunk(c.getWorld(), c.getX(), c.getZ());
    }

    /** A chunk worth looking at: in a player land, or with a placed container in it. */
    boolean tracked(String world, int cx, int cz) {
        Map<Long, Set<Pos>> w = placedByChunk.get(world);
        if (w != null && w.containsKey(chunkKey(cx, cz))) return true;
        Land l = lands.get() == null ? null : lands.get().at(new ChunkPos(world, cx, cz));
        return l != null && !l.server();
    }

    private void gone(Block b) {
        Pos p = pos(b);
        if (placed.containsKey(p)) {
            removePlaced(p);
            store.unplaced(p.world(), p.x(), p.y(), p.z());
        }
        if (known.remove(p) != null) store.unsnap(p.world(), p.x(), p.y(), p.z());
        long now = System.currentTimeMillis();
        broken.put(p, now);
        if (broken.size() > 4096) broken.values().removeIf(t -> now - t > 60_000);
    }

    static Pos pos(Block b) {
        return new Pos(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
    }

    /** The block(s) behind an inventory (both halves of a double chest), or none. */
    static List<Pos> positions(Inventory inv) {
        InventoryHolder h = inv.getHolder(false);
        List<Pos> out = new ArrayList<>(2);
        if (h instanceof DoubleChest dc) {
            if (dc.getLeftSide(false) instanceof BlockState l) out.add(pos(l.getBlock()));
            if (dc.getRightSide(false) instanceof BlockState r) out.add(pos(r.getBlock()));
        } else if (h instanceof Container c) out.add(pos(c.getBlock()));
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Queuing (main thread)
    // ------------------------------------------------------------------------------------------

    void queueBlock(Pos p, boolean urgent) {
        if (!queuedBlocks.add(p)) return;
        Runnable step = () -> {
            queuedBlocks.remove(p);
            look(p, urgent);
        };
        if (urgent) budget.urgent(step);
        else if (!budget.background(step)) queuedBlocks.remove(p);
    }

    void queueChunk(World w, int cx, int cz) {
        String k = w.getName() + "|" + chunkKey(cx, cz);
        if (!queuedChunks.add(k)) return;
        if (!budget.background(() -> {
            queuedChunks.remove(k);
            scanChunk(w, cx, cz);
        })) queuedChunks.remove(k);
    }

    /** One loaded chunk: each container in it becomes a step of its own. Never loads it. */
    void scanChunk(World w, int cx, int cz) {
        if (!w.isChunkLoaded(cx, cz)) return;
        long now = System.currentTimeMillis();
        for (BlockState s : w.getChunkAt(cx, cz).getTileEntities(false)) {
            if (!(s instanceof Container)) continue;
            Pos p = new Pos(w.getName(), s.getX(), s.getY(), s.getZ());
            Meta m = known.get(p);
            if (m != null && now - m.seen() < RESEE_MS) continue;
            queueBlock(p, false);
        }
    }

    /** Everything to look at in the slow pass: the loaded chunks of player lands and of placed containers. */
    List<Runnable> passSteps() {
        Set<String> seen = new HashSet<>();
        List<Runnable> out = new ArrayList<>();
        LandIndex idx = lands.get();
        if (idx != null) {
            for (Land l : idx.players()) {
                for (ChunkPos c : l.chunks()) addPass(c.world(), c.x(), c.z(), seen, out);
            }
        }
        for (Map.Entry<String, Map<Long, Set<Pos>>> e : placedByChunk.entrySet()) {
            for (Set<Pos> ps : e.getValue().values()) {
                Pos p = ps.iterator().next();
                addPass(e.getKey(), p.x() >> 4, p.z() >> 4, seen, out);
            }
        }
        return out;
    }

    private void addPass(String world, int cx, int cz, Set<String> seen, List<Runnable> out) {
        if (!seen.add(world + "|" + cx + "|" + cz)) return;
        out.add(() -> {
            World w = Bukkit.getWorld(world);
            if (w != null && w.isChunkLoaded(cx, cz)) queueChunk(w, cx, cz);
        });
    }

    // ------------------------------------------------------------------------------------------
    // Looking (main thread, one budget step)
    // ------------------------------------------------------------------------------------------

    /** Copies a loaded container's items for the assets thread; forgets it when it is no container any more. */
    void look(Pos p, boolean urgent) {
        long t0 = System.nanoTime();
        try {
            lookNow(p, urgent);
        } finally {
            timing.accept(System.nanoTime() - t0);
        }
    }

    private void lookNow(Pos p, boolean urgent) {
        World w = Bukkit.getWorld(p.world());
        if (w == null || !w.isChunkLoaded(p.x() >> 4, p.z() >> 4)) return;
        long now = System.currentTimeMillis();
        Meta m = known.get(p);
        if (!urgent && m != null && now - m.seen() < RESEE_MS) return;
        Block b = w.getBlockAt(p.x(), p.y(), p.z());
        BlockState s = b.getState(false);
        if (!(s instanceof Container c)) {
            gone(b);
            return;
        }
        UUID placer = placed.get(p);
        Land land = lands.get() == null ? null : lands.get().at(p.world(), p.x(), p.z());
        UUID owner = placer != null ? placer : land != null && !land.server() ? land.owner : null;
        if (owner == null) return;
        boolean wild = land == null || land.server() || !land.allows(owner);
        Inventory inv = s instanceof Chest ch ? ch.getBlockInventory() : c.getInventory();
        ItemStack[] live = inv.getContents();
        ItemStack[] copy = new ItemStack[live.length];
        boolean any = false;
        for (int i = 0; i < live.length; i++) {
            ItemStack it = live[i];
            if (it != null && !it.isEmpty()) {
                copy[i] = it.clone();
                any = true;
            }
        }
        looked++;
        if (!any && m == null) return;   // an empty container nobody had recorded: nothing to keep
        String kind = b.getType().getKey().getKey();
        Copy cp = new Copy(p, owner, wild, kind, any ? copy : new ItemStack[0], now);
        worker.execute(() -> {
            try {
                valuer.accept(cp);
            } catch (RuntimeException e) {
                log.log(java.util.logging.Level.WARNING, "[관리자 자산] 보관함 계산 실패 " + p, e);
            }
        });
    }

    // ------------------------------------------------------------------------------------------
    // Recording (assets thread)
    // ------------------------------------------------------------------------------------------

    static long hash(byte[] b) {
        CRC32 c = new CRC32();
        c.update(b);
        return (c.getValue() << 32) ^ Arrays.hashCode(b);
    }

    /** What the assets thread made of a copy: writes it if it changed (or its sighting is old), forgets an emptied one. */
    void record(Copy c, byte[] bytes, long value, int count, int unpriced) {
        Pos p = c.pos();
        Long gone = broken.get(p);
        if (gone != null && gone >= c.at()) return;
        Meta m = known.get(p);
        if (count == 0) {
            if (m != null) {
                known.remove(p);
                store.unsnap(p.world(), p.x(), p.y(), p.z());
                written++;
            }
            return;
        }
        long h = hash(bytes);
        boolean sameOwner = m != null && m.owner().equals(c.owner()) && m.wild() == c.wild();
        if (sameOwner && m.hash() == h) {
            skipped++;
            long stored = m.stored();
            if (c.at() - stored >= SEEN_WRITE_MS) {
                store.seen(p.world(), p.x(), p.y(), p.z(), c.at());
                stored = c.at();
            }
            known.put(p, new Meta(m.owner(), h, c.at(), stored, m.value(), m.count(), m.kind(), m.wild()));
            return;
        }
        known.put(p, new Meta(c.owner(), h, c.at(), c.at(), value, count, c.kind(), c.wild()));
        store.snap(new AssetStore.Snap(p.world(), p.x(), p.y(), p.z(), c.owner(), c.kind(), c.wild(), bytes, count, value, unpriced, h, c.at(), c.at()));
        written++;
    }

    int placedCount() {
        return placed.size();
    }

    int knownCount() {
        return known.size();
    }
}
