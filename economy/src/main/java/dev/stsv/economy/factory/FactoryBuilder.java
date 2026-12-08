package dev.stsv.economy.factory;

import dev.stsv.economy.hwatu.hall.HallBuilder;
import dev.stsv.economy.hwatu.hall.HallLayout;
import dev.stsv.economy.road.BlockBudget;
import dev.stsv.economy.road.ChunkQueue;
import dev.stsv.economy.road.LoadGate;
import dev.stsv.economy.road.RoadPreview;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Builds a factory ({@link FactoryLayout}) on its owner's land, or takes it away, the 편의점's way ({@code StoreBuilder}):
 * its chunks loaded and held, a share of blocks a tick, paused while the server is busy, every block it changes written
 * first to an undo file so {@link #remove} puts the ground back. What it clears that a player put there (chests and what is
 * in them, planks, glass, beds ... {@link RoadPreview#kind}) is handed back ({@link Built#returned}: the module mails it).
 * Its labels are text displays tagged {@link #TAG} = the owner's id.
 */
public final class FactoryBuilder {

    /** On every entity a factory spawned: its owner's id. */
    public static final NamespacedKey TAG = new NamespacedKey("economy", "factory");

    /** What it built and what it took away that was someone's. */
    public record Built(UUID owner, List<ItemStack> returned) {}

    private record Op(int kind, int x, int y, int z, int depth, String data) {}

    private static final int CLEAR = 0, COLUMN = 1, BLOCK = 2;

    private final Plugin plugin;
    private final UUID owner;
    private final HallLayout.Site site;
    private final World world;
    private final Path undo;
    private final HallBuilder.Settings settings;
    private final BlockBudget budget;
    private final IntConsumer progress;
    private final boolean removing;
    private FactoryLayout.Layout layout;
    /** the land this job works on (null: the layout's) */
    private HallLayout.Box lotBox;
    private Consumer<Built> built;
    private Consumer<Integer> removed;
    private final List<Op> ops = new ArrayList<>();
    private final List<String[]> restore = new ArrayList<>();
    private final Map<String, BlockData> parsed = new HashMap<>();
    private final Set<Long> recorded = new HashSet<>();
    private final Set<Chunk> held = new HashSet<>();
    private final List<ItemStack> returned = new ArrayList<>();
    /** hand back cleared builds (planks, glass ...): only for a new factory, never for 증축 (those are the factory's own) */
    private boolean returnBlocks = true;
    /** while growing onto new land: the old lot (world box); blocks outside it are given back */
    private int[] ownLot;
    private BufferedWriter out;
    private ChunkQueue loads;
    private BukkitTask task;
    private boolean entitiesCleared, finished;
    private int next, ticks;

    private FactoryBuilder(Plugin plugin, UUID owner, HallLayout.Site site, Path undo, HallBuilder.Settings settings, IntConsumer progress, boolean removing) {
        this.plugin = plugin;
        this.owner = owner;
        this.site = site;
        this.world = Bukkit.getWorld(site.world());
        if (world == null) throw new IllegalArgumentException("no world " + site.world());
        this.undo = undo;
        this.settings = settings;
        this.budget = new BlockBudget(Math.max(100, settings.blocksPerTick()));
        this.progress = progress == null ? p -> {} : progress;
        this.removing = removing;
    }

    /** Starts building (main thread). */
    public static FactoryBuilder build(Plugin plugin, UUID owner, HallLayout.Site site, FactoryLayout.Layout layout, Path undo,
                                       HallBuilder.Settings settings, IntConsumer progress, Consumer<Built> done) throws IOException {
        FactoryBuilder b = new FactoryBuilder(plugin, owner, site, undo, settings, progress, false);
        b.layout = layout;
        b.built = done;
        b.startBuild();
        return b;
    }

    /** 증축: builds the next stage over the old one; what it clears is the factory's own, so only chests' contents come back. */
    public static FactoryBuilder grow(Plugin plugin, UUID owner, HallLayout.Site site, FactoryLayout.Layout layout, Path undo,
                                      HallBuilder.Settings settings, IntConsumer progress, Consumer<Built> done) throws IOException {
        return grow(plugin, owner, site, layout, null, undo, settings, progress, done);
    }

    /**
     * 증축 onto more land (the lot grows: old = the lot as it was): the factory's own blocks are not given back, but what
     * stood on the new land (outside old) is, as when a factory is first built.
     */
    public static FactoryBuilder grow(Plugin plugin, UUID owner, HallLayout.Site site, FactoryLayout.Layout layout, HallLayout.Box old, Path undo,
                                      HallBuilder.Settings settings, IntConsumer progress, Consumer<Built> done) throws IOException {
        FactoryBuilder b = new FactoryBuilder(plugin, owner, site, undo, settings, progress, false);
        b.layout = layout;
        b.built = done;
        b.returnBlocks = false;
        b.ownLot = old == null ? null : site.box(old);
        b.startBuild();
        return b;
    }

    /** Starts taking it away (main thread): its entities, then the blocks back from the undo file (deleted after). */
    public static FactoryBuilder remove(Plugin plugin, UUID owner, HallLayout.Site site, Path undo, HallBuilder.Settings settings,
                                        IntConsumer progress, Consumer<Integer> done) throws IOException {
        return remove(plugin, owner, site, false, undo, settings, progress, done);
    }

    /** Takes a factory away from its first lot or the grown one (big). */
    public static FactoryBuilder remove(Plugin plugin, UUID owner, HallLayout.Site site, boolean big, Path undo, HallBuilder.Settings settings,
                                        IntConsumer progress, Consumer<Integer> done) throws IOException {
        FactoryBuilder b = new FactoryBuilder(plugin, owner, site, undo, settings, progress, true);
        b.layout = FactoryLayout.of(1);
        b.lotBox = big ? FactoryLayout.BOUNDS : FactoryLayout.OLD_BOUNDS;
        b.removed = done;
        if (undo != null && Files.exists(undo)) {
            List<String> lines = Files.readAllLines(undo, StandardCharsets.UTF_8);
            for (int i = lines.size() - 1; i >= 0; i--) {
                String[] p = lines.get(i).split(" ", 4);
                if (p.length == 4) b.restore.add(p);
            }
        }
        b.startLoads();
        return b;
    }

    public boolean running() {
        return !finished;
    }

    public UUID owner() {
        return owner;
    }

    public void cancel() {
        finished = true;
        stop();
    }

    private void stop() {
        if (task != null) task.cancel();
        if (loads != null) loads.stop();
        for (Chunk c : held) c.removePluginChunkTicket(plugin);
        held.clear();
        if (out != null) {
            try {
                out.close();
            } catch (IOException e) {
                plugin.getLogger().warning("[공장] 되돌리기 파일을 닫지 못함: " + e);
            }
            out = null;
        }
    }

    /** The chunks a factory's bounds touch. */
    public static List<long[]> chunks(HallLayout.Site site) {
        return chunks(site, true);
    }

    /** The chunks of a factory's lot: 4 x 3 (big), or the old 3 x 2 one a factory from before DECOR 8 may still stand on. */
    public static List<long[]> chunks(HallLayout.Site site, boolean big) {
        int[] b = site.box(big ? FactoryLayout.BOUNDS : FactoryLayout.OLD_BOUNDS);
        List<long[]> out = new ArrayList<>();
        for (int cx = b[0] >> 4; cx <= b[3] >> 4; cx++) for (int cz = b[2] >> 4; cz <= b[5] >> 4; cz++) out.add(new long[]{cx, cz});
        return out;
    }

    private void startBuild() throws IOException {
        if (undo != null) {
            Files.createDirectories(undo.toAbsolutePath().getParent());
            if (Files.exists(undo)) {
                for (String line : Files.readAllLines(undo, StandardCharsets.UTF_8)) {
                    String[] p = line.split(" ", 4);
                    if (p.length == 4) recorded.add(pack(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])));
                }
            }
            out = Files.newBufferedWriter(undo, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
        FactoryLayout.Layout l = layout;
        for (HallLayout.Box b : l.clear()) {
            for (int x = b.minX(); x <= b.maxX(); x++)
                for (int z = b.minZ(); z <= b.maxZ(); z++)
                    for (int y = b.maxY(); y >= b.minY(); y--) ops.add(new Op(CLEAR, x, y, z, 0, null));
        }
        for (HallLayout.Column c : l.columns()) ops.add(new Op(COLUMN, c.x(), c.fromY(), c.z(), c.depth(), site.state(c.data())));
        for (HallLayout.Block b : l.blocks()) ops.add(new Op(BLOCK, b.x(), b.y(), b.z(), 0, site.state(b.data())));
        startLoads();
    }

    /** The chunks this job works in: the layout's lot. */
    private List<long[]> lot() {
        int[] b = site.box(lotBox != null ? lotBox : layout.bounds());
        List<long[]> out = new ArrayList<>();
        for (int cx = b[0] >> 4; cx <= b[3] >> 4; cx++) for (int cz = b[2] >> 4; cz <= b[5] >> 4; cz++) out.add(new long[]{cx, cz});
        return out;
    }

    private void startLoads() {
        loads = new ChunkQueue(world, settings.gate().most(), c -> {
            c.addPluginChunkTicket(plugin);
            held.add(c);
        });
        for (long[] c : lot()) loads.add((int) c[0], (int) c[1]);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private void tick() {
        if (finished) return;
        LoadGate.Allow allow = LoadGate.now(settings.gate());
        if (!loads.finished()) {
            loads.pump(allow.concurrent());
            return;
        }
        if (!entitiesCleared) {
            if (!entitiesLoaded()) return;
            removeEntities(world, owner, site);
            entitiesCleared = true;
        }
        budget.tick(allow.share());
        int total = removing ? restore.size() : ops.size();
        try {
            while (budget.any() && next < total) budget.spend(removing ? restoreOne(restore.get(next++)) : apply(ops.get(next++)));
            if (out != null) out.flush();
        } catch (IOException e) {
            plugin.getLogger().severe("[공장] 되돌리기 파일을 쓰지 못해 짓기를 멈춤: " + e);
            cancel();
            return;
        }
        if (next < total) {
            if (++ticks % 5 == 0) progress.accept((int) (next * 100L / total));
            return;
        }
        if (removing) {
            try {
                if (undo != null) Files.deleteIfExists(undo);
            } catch (IOException e) {
                plugin.getLogger().warning("[공장] 되돌리기 파일을 지우지 못함: " + e);
            }
            finished = true;
            stop();
            if (removed != null) removed.accept(restore.size());
            return;
        }
        decorate();
        finished = true;
        stop();
        if (built != null) built.accept(new Built(owner, List.copyOf(returned)));
    }

    private boolean entitiesLoaded() {
        for (long[] c : lot()) {
            if (!world.isChunkLoaded((int) c[0], (int) c[1])) continue;
            if (!world.getChunkAt((int) c[0], (int) c[1]).isEntitiesLoaded()) return false;
        }
        return true;
    }

    private int apply(Op o) throws IOException {
        int[] w = site.block(o.x(), o.y(), o.z());
        if (w[1] < world.getMinHeight() || w[1] >= world.getMaxHeight()) return 1;
        int cost = 1;
        switch (o.kind()) {
            case CLEAR -> {
                Block b = world.getBlockAt(w[0], w[1], w[2]);
                if (!b.getType().isAir()) {
                    keep(b);
                    record(b);
                    b.setType(Material.AIR, false);
                }
            }
            case COLUMN -> {
                BlockData data = parsed.computeIfAbsent(o.data(), Bukkit::createBlockData);
                for (int k = 0; k < o.depth(); k++) {
                    if (w[1] - k < world.getMinHeight()) break;
                    Block at = world.getBlockAt(w[0], w[1] - k, w[2]);
                    cost = k + 1;
                    if (!fillable(at)) break;
                    keep(at);
                    record(at);
                    at.setBlockData(data, false);
                }
            }
            default -> {
                Block b = world.getBlockAt(w[0], w[1], w[2]);
                BlockData data = parsed.computeIfAbsent(o.data(), Bukkit::createBlockData);
                if (!b.getBlockData().equals(data)) {
                    keep(b);
                    record(b);
                    b.setBlockData(data, false);
                }
            }
        }
        return cost;
    }

    /** A cleared block someone put there: its contents (a chest's), and itself when it is a likely build. */
    private void keep(Block b) {
        BlockState s = b.getState(false);
        if (s instanceof Container c) {
            for (ItemStack it : c.getInventory().getContents()) if (it != null && !it.isEmpty()) returned.add(it.clone());
            c.getInventory().clear();
        }
        boolean theirs = returnBlocks || (ownLot != null && (b.getX() < ownLot[0] || b.getX() > ownLot[3] || b.getZ() < ownLot[2] || b.getZ() > ownLot[5]));
        if (theirs && RoadPreview.cached(b.getType()) != null && b.getType().isItem()) returned.add(new ItemStack(b.getType()));
    }

    private void record(Block b) throws IOException {
        if (out == null || !recorded.add(pack(b.getX(), b.getY(), b.getZ()))) return;
        out.write(b.getX() + " " + b.getY() + " " + b.getZ() + " " + b.getBlockData().getAsString());
        out.newLine();
    }

    private int restoreOne(String[] p) {
        try {
            world.getBlockAt(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])).setBlockData(Bukkit.createBlockData(p[3]), false);
        } catch (IllegalArgumentException ignored) {
            // a block this server no longer knows: left as built
        }
        return 1;
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    static boolean fillable(Block b) {
        Material m = b.getType();
        return m.isAir() || b.isLiquid() || b.isReplaceable() || !m.isSolid() || org.bukkit.Tag.LEAVES.isTagged(m) || org.bukkit.Tag.LOGS.isTagged(m);
    }

    // ------------------------------------------------------------------------------------------ labels

    private void decorate() {
        spawnLabels(world, owner, site, layout);
        plugin.getLogger().info("[공장] " + owner + " 지음: " + Company.siteText(site));
    }

    /** The factory's printed text (banner, station signs) and its 3D line pieces: displays tagged with the owner. */
    public static void spawnLabels(World world, UUID owner, HallLayout.Site site, FactoryLayout.Layout layout) {
        for (FactoryLayout.Prop pr : layout.props()) {
            float k = pr.scale();
            double[] at = site.at(pr.x(), pr.y(), pr.z());
            org.bukkit.inventory.ItemStack shown = new org.bukkit.inventory.ItemStack(org.bukkit.Material.PAPER);
            shown.editMeta(m -> m.setItemModel(new NamespacedKey("economy", "model/" + pr.model())));
            world.spawn(new Location(world, at[0], at[1], at[2], site.yaw(pr.yaw()), 0), org.bukkit.entity.ItemDisplay.class, d -> {
                d.setPersistent(true);
                d.setItemStack(shown);
                d.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.FIXED);
                // drawn at a quarter (factory_line.py): the floor of the drawing is 1 block under the entity at this scale
                d.setTransformation(new Transformation(new Vector3f(0, k / FactoryLayout.PROP_SCALE, 0), new Quaternionf(), new Vector3f(k, k, k), new Quaternionf()));
                d.setViewRange(0.6f);
                d.getPersistentDataContainer().set(TAG, PersistentDataType.STRING, owner.toString());
            });
        }
        for (FactoryLayout.Label t : layout.labels()) {
            double[] at = site.at(t.x(), t.y(), t.z());
            world.spawn(new Location(world, at[0], at[1], at[2], site.yaw(t.yaw()), 0), TextDisplay.class, d -> {
                d.setPersistent(true);
                d.text(dev.stsv.core.util.Text.mm(t.text()));
                d.setBillboard(t.billboard() ? Display.Billboard.CENTER : Display.Billboard.FIXED);
                d.setAlignment(TextDisplay.TextAlignment.CENTER);
                int a = t.background();
                d.setBackgroundColor(Color.fromARGB(a >>> 24, (a >> 16) & 0xFF, (a >> 8) & 0xFF, a & 0xFF));
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(t.scale(), t.scale(), t.scale()), new Quaternionf()));
                d.setViewRange(t.billboard() ? 0.35f : 1.0f);
                d.getPersistentDataContainer().set(TAG, PersistentDataType.STRING, owner.toString());
            });
        }
    }

    /**
     * Before changing blocks in place (a refit): what stood at each place, appended to the undo file unless it already
     * holds that place (its first state is the one to give back when the factory goes).
     */
    public static void recordBefore(Path undo, World world, List<int[]> places) throws IOException {
        if (undo == null) return;
        Files.createDirectories(undo.toAbsolutePath().getParent());
        java.util.Set<Long> had = new java.util.HashSet<>();
        if (Files.exists(undo)) {
            for (String line : Files.readAllLines(undo, StandardCharsets.UTF_8)) {
                String[] p = line.split(" ", 4);
                if (p.length == 4) had.add(pack(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])));
            }
        }
        try (var out = Files.newBufferedWriter(undo, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            for (int[] q : places) {
                if (!had.add(pack(q[0], q[1], q[2]))) continue;
                out.write(q[0] + " " + q[1] + " " + q[2] + " " + world.getBlockAt(q[0], q[1], q[2]).getBlockData().getAsString());
                out.newLine();
            }
        }
    }

    /** The entities tagged with a factory's owner in its loaded chunks. */
    public static List<Entity> tagged(World world, UUID owner, HallLayout.Site site) {
        List<Entity> out = new ArrayList<>();
        String id = owner.toString();
        for (long[] c : chunks(site, true)) {   // the grown lot holds the first one: a factory's tag is its own
            if (!world.isChunkLoaded((int) c[0], (int) c[1])) continue;
            for (Entity e : world.getChunkAt((int) c[0], (int) c[1]).getEntities()) {
                if (id.equals(e.getPersistentDataContainer().get(TAG, PersistentDataType.STRING))) out.add(e);
            }
        }
        return out;
    }

    /** Takes away a factory's entities in its loaded chunks; how many. */
    public static int removeEntities(World world, UUID owner, HallLayout.Site site) {
        int n = 0;
        for (Entity e : tagged(world, owner, site)) {
            if (!e.isValid()) continue;
            e.remove();
            n++;
        }
        return n;
    }
}
