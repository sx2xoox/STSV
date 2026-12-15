package dev.stsv.core.crop;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.furniture.FurnitureBreakEvent;
import dev.stsv.core.furniture.FurniturePlaceEvent;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Furnace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.Lightable;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.FurnaceSmeltEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.BlastingRecipe;
import org.bukkit.inventory.CookingRecipe;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ItemType;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.SmokingRecipe;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.logging.Level;

/**
 * 허수아비 (stsv:scarecrow, a 상점 item): crops in its chunk grow and its furnaces (furnace, blast furnace, smoker) cook
 * with nobody near, as if a player stood there.
 * Nothing is kept loaded: custom crops (CropModule) grow in the plugin's own state while their chunk is unloaded; vanilla
 * crops (real blocks) and furnaces catch up when the chunk loads again, for all the time it was away (no limit; the time
 * away is clock time, kept across restarts). A furnace cooks only what it holds (its input, with its fuel): hoppers feeding
 * it wait for the chunk to tick again. A chunk that is loaded but not ticking (beyond the simulation distance) goes on the
 * same way every {@link #IDLE_TICKS}.
 * One a chunk. Where it may stand (its owner's land) is the content plugin's rule ({@link #rule}); the economy plugin
 * puts it there. Kept in data/scarecrows.yml (furniture lives in loaded chunks only, so the list is its own).
 */
public final class Scarecrows implements Listener {

    public static final String ITEM = "stsv:scarecrow";
    /** blocks above and below the scarecrow searched for vanilla crops to catch up */
    private static final int REACH_Y = 6;
    /** how often a loaded chunk that does not tick goes on (game ticks) */
    static final long IDLE_TICKS = 100;
    /** how long the cooking recipes are kept before they are read again (a reload may change them) */
    private static final long RECIPES_MS = 30_000;

    /** A scarecrow: where it stands and whose it is. */
    public record Scarecrow(String world, int x, int y, int z, UUID owner) {
        public int cx() { return x >> 4; }
        public int cz() { return z >> 4; }
    }

    private final STSVPlugin plugin;
    private final File file;
    private final Map<String, Scarecrow> byChunk = new HashMap<>();
    /** chunk key -> when it went away (epoch millis); saved, so a restart does not lose it */
    private final Map<String, Long> awaySince = new HashMap<>();
    private volatile Predicate<Scarecrow> rule = s -> true;
    private BukkitTask idle;
    /** the cooking recipes of each furnace kind, read when needed (cleared every {@link #RECIPES_MS}) */
    private final Map<Material, List<CookingRecipe<?>>> recipes = new EnumMap<>(Material.class);
    private long recipesRead;

    Scarecrows(STSVPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data/scarecrows.yml");
        load();
    }

    static String key(String world, int cx, int cz) {
        return world + ";" + cx + ";" + cz;
    }

    /** Where a scarecrow may work (the economy: its owner's land). One that breaks the rule stands idle. */
    public void rule(Predicate<Scarecrow> rule) {
        this.rule = rule == null ? s -> true : rule;
    }

    /** The working scarecrow of a chunk, or null. */
    public Scarecrow at(String world, int cx, int cz) {
        Scarecrow s = byChunk.get(key(world, cx, cz));
        return s != null && rule.test(s) ? s : null;
    }

    public Collection<Scarecrow> all() {
        return List.copyOf(byChunk.values());
    }

    /**
     * A piece of another plugin that works as a scarecrow (the economy's 농장 관리소 has one built in): this chunk's scarecrow
     * stands at that block from now on, unless the chunk has one already. True if it was added.
     */
    public boolean add(String world, int x, int y, int z, UUID owner) {
        String k = key(world, x >> 4, z >> 4);
        if (byChunk.containsKey(k)) return false;
        byChunk.put(k, new Scarecrow(world, x, y, z, owner));
        save();
        return true;
    }

    /** Takes away a scarecrow added by {@link #add}: only the one standing at that very block. */
    public void removeAt(String world, int x, int y, int z) {
        String k = key(world, x >> 4, z >> 4);
        Scarecrow s = byChunk.get(k);
        if (s == null || s.x() != x || s.y() != y || s.z() != z) return;
        byChunk.remove(k);
        awaySince.remove(k);
        save();
    }

    private void load() {
        if (!file.isFile()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String line : y.getStringList("scarecrows")) {
            String[] p = line.split(";");
            try {
                Scarecrow s = new Scarecrow(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), UUID.fromString(p[4]));
                byChunk.put(key(s.world(), s.cx(), s.cz()), s);
            } catch (RuntimeException e) {
                plugin.getLogger().warning("[허수아비] 읽지 못한 줄: " + line);
            }
        }
        for (String line : y.getStringList("away")) {
            int i = line.lastIndexOf(';');
            try {
                if (i > 0) awaySince.put(line.substring(0, i), Long.parseLong(line.substring(i + 1)));
            } catch (NumberFormatException ignored) { }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> lines = new ArrayList<>();
        for (Scarecrow s : byChunk.values()) lines.add(String.join(";", s.world(), "" + s.x(), "" + s.y(), "" + s.z(), s.owner().toString()));
        y.set("scarecrows", lines);
        List<String> away = new ArrayList<>();
        awaySince.forEach((k, t) -> { if (byChunk.containsKey(k)) away.add(k + ";" + t); });
        y.set("away", away);
        try {
            file.getParentFile().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "[허수아비] 저장 실패", e);
        }
    }

    private static boolean isScarecrow(dev.stsv.core.furniture.Furniture f) {
        return f.item().key().asString().equals(ITEM);
    }

    /** One a chunk. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceCheck(FurniturePlaceEvent e) {
        if (!isScarecrow(e.getFurniture())) return;
        Location l = e.getFurniture().location();
        if (byChunk.containsKey(key(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4))) {
            e.setCancelled(true);
            HudModule.flash(e.getPlayer(), Lang.mm("crop.scarecrow-one"));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(FurniturePlaceEvent e) {
        if (!isScarecrow(e.getFurniture())) return;
        Location l = e.getFurniture().location();
        Scarecrow s = new Scarecrow(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ(), e.getPlayer().getUniqueId());
        byChunk.put(key(s.world(), s.cx(), s.cz()), s);
        save();
        HudModule.flash(e.getPlayer(), Lang.mm("crop.scarecrow-placed"));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(FurnitureBreakEvent e) {
        if (!isScarecrow(e.getFurniture())) return;
        Location l = e.getFurniture().location();
        String k = key(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4);
        awaySince.remove(k);
        if (byChunk.remove(k) != null) save();
    }

    @EventHandler
    public void onUnload(ChunkUnloadEvent e) {
        String k = key(e.getWorld().getName(), e.getChunk().getX(), e.getChunk().getZ());
        if (!byChunk.containsKey(k)) return;
        awaySince.put(k, System.currentTimeMillis());
        save();
    }

    /** Starts the pass over loaded chunks that do not tick. */
    void start() {
        if (idle == null) idle = Bukkit.getScheduler().runTaskTimer(plugin, this::idle, IDLE_TICKS, IDLE_TICKS);
    }

    /**
     * A working scarecrow's chunk that is loaded but not ticking (a player beyond the simulation distance): what would go on
     * there goes on. Vanilla crops grow only in entity-ticking chunks, furnaces in ticking ones (Chunk.LoadLevel).
     */
    private void idle() {
        for (Scarecrow s : all()) {
            World w = Bukkit.getWorld(s.world());
            if (w == null || !w.isChunkLoaded(s.cx(), s.cz()) || !rule.test(s)) continue;
            Chunk c = w.getChunkAt(s.cx(), s.cz());
            Chunk.LoadLevel level = c.getLoadLevel();
            if (level == Chunk.LoadLevel.UNLOADED || level == Chunk.LoadLevel.INACCESSIBLE) continue;
            if (level != Chunk.LoadLevel.ENTITY_TICKING) catchUpCrops(c, s, IDLE_TICKS);
            if (level == Chunk.LoadLevel.BORDER) catchUpFurnaces(c, IDLE_TICKS);
        }
    }

    /** Server stop: every scarecrow chunk still open goes away now, so the next start catches up for the downtime. */
    void shutdown() {
        if (idle != null) idle.cancel();
        idle = null;
        HandlerList.unregisterAll(this);
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Scarecrow> en : byChunk.entrySet()) {
            Scarecrow s = en.getValue();
            World w = Bukkit.getWorld(s.world());
            if (w != null && w.isChunkLoaded(s.cx(), s.cz())) awaySince.putIfAbsent(en.getKey(), now);
        }
        save();
    }

    /** Vanilla crops near the scarecrow and the chunk's furnaces catch up for the time it was away (after the load, a tick later). */
    @EventHandler
    public void onLoad(ChunkLoadEvent e) {
        String k = key(e.getWorld().getName(), e.getChunk().getX(), e.getChunk().getZ());
        Long since = awaySince.remove(k);
        if (since != null) save();
        Scarecrow s = since == null ? null : at(e.getWorld().getName(), e.getChunk().getX(), e.getChunk().getZ());
        if (s == null) return;
        long ticks = (System.currentTimeMillis() - since) / 50;   // clock time, as game ticks
        if (ticks <= 0) return;
        Chunk c = e.getChunk();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!c.isLoaded()) return;
            catchUpCrops(c, s, ticks);
            catchUpFurnaces(c, ticks);
        });
    }

    private void catchUpCrops(Chunk c, Scarecrow s, long ticks) {
        World w = c.getWorld();
        int speed = randomTickSpeed(w);
        Random r = ThreadLocalRandom.current();
        int minY = Math.max(w.getMinHeight(), s.y() - REACH_Y), maxY = Math.min(w.getMaxHeight() - 1, s.y() + REACH_Y);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = minY; y <= maxY; y++) {
                    Block b = c.getBlock(x, y, z);
                    if (!Tag.CROPS.isTagged(b.getType()) || !(b.getBlockData() instanceof Ageable age) || age.getAge() >= age.getMaximumAge()) continue;
                    if (b.getLightLevel() < 9 && b.getLightFromSky() < 9) continue;
                    int n = CropGrowth.randomTicks(ticks, speed, r);
                    if (n == 0) continue;
                    int grown = CropGrowth.grow(age.getAge(), age.getMaximumAge(), n, CropGrowth.chance(speed(b)), r);
                    if (grown == age.getAge()) continue;
                    age.setAge(grown);
                    b.setBlockData(age, false);
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // furnaces
    // ------------------------------------------------------------------------------------------

    static boolean isFurnace(Material m) {
        return m == Material.FURNACE || m == Material.BLAST_FURNACE || m == Material.SMOKER;
    }

    /**
     * Blast furnace and smoker (vanilla predicate block/fast_cooking): a fuel burns half as long there and cooks twice as fast
     * (context providers cooking/time_* and cooking/speed_default; their recipes say 200 ticks like the furnace's).
     */
    static boolean fastCooking(Material m) {
        return m == Material.BLAST_FURNACE || m == Material.SMOKER;
    }

    /** Ticks to cook one item: the recipe's time over the kind's speed, then over Paper's cook speed multiplier (as vanilla). */
    static int cookTicks(int recipeTicks, Material kind, double paperMultiplier) {
        int vanilla = (int) Math.ceil(recipeTicks / (fastCooking(kind) ? 2.0 : 1.0));
        int ticks = paperMultiplier > 0 && paperMultiplier != 1.0 ? (int) Math.ceil(vanilla / paperMultiplier) : vanilla;
        return Math.max(1, ticks);
    }

    /** The chunk's furnaces, blast furnaces and smokers cook for this many ticks (what they hold, with their fuel). */
    private void catchUpFurnaces(Chunk c, long ticks) {
        if (ticks <= 0) return;
        for (BlockState st : c.getTileEntities(b -> isFurnace(b.getType()), true)) {
            if (!(st instanceof Furnace f)) continue;
            try {
                cookAway(f, ticks);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "[허수아비] 화로를 돌리지 못함 " + f.getX() + "," + f.getY() + "," + f.getZ(), e);
            }
        }
    }

    private void cookAway(Furnace f, long ticks) {
        FurnaceInventory inv = f.getSnapshotInventory();
        if (empty(inv.getSmelting()) && f.getBurnTime() <= 0 && f.getCookTime() <= 0) return;
        Slots slots = new Slots(f, inv);
        // the item under way, timed by what the furnace had (a fuel lit at another speed): the same share of ours
        int cook = f.getCookTime(), had = f.getCookTimeTotal(), total = slots.cookTime();
        if (cook > 0 && had > 0 && total > 0 && had != total) cook = Math.min(total - 1, (int) Math.ceil((double) cook / had * total));
        FurnaceCatchUp.Result r = FurnaceCatchUp.run(ticks, f.getBurnTime(), cook, slots);
        if (!slots.changed && r.burn() == f.getBurnTime() && r.cook() == f.getCookTime()) return;
        f.setBurnTime((short) Math.min(Short.MAX_VALUE, r.burn()));
        f.setCookTime((short) Math.min(Short.MAX_VALUE, r.cook()));
        total = slots.cookTime();
        if (total > 0) f.setCookTimeTotal(total);
        if (f.getBlockData() instanceof Lightable lit && lit.isLit() != r.burn() > 0) {
            lit.setLit(r.burn() > 0);
            f.setBlockData(lit);
        }
        f.update(true, false);
    }

    private static boolean empty(ItemStack it) {
        return it == null || it.isEmpty();
    }

    /** The cooking recipes of a furnace kind (furnace: smelting, blast furnace: blasting, smoker: smoking). */
    private List<CookingRecipe<?>> recipes(Material kind) {
        long now = System.currentTimeMillis();
        if (now - recipesRead > RECIPES_MS) {
            recipes.clear();
            recipesRead = now;
        }
        return recipes.computeIfAbsent(kind, k -> {
            List<CookingRecipe<?>> out = new ArrayList<>();
            for (Iterator<Recipe> it = Bukkit.recipeIterator(); it.hasNext(); ) {
                Recipe r = it.next();
                boolean fits = switch (k) {
                    case BLAST_FURNACE -> r instanceof BlastingRecipe;
                    case SMOKER -> r instanceof SmokingRecipe;
                    default -> r instanceof FurnaceRecipe;
                };
                if (fits && ((CookingRecipe<?>) r).getInputChoice() != null) out.add((CookingRecipe<?>) r);
            }
            return out;
        });
    }

    /** One furnace's slots for {@link FurnaceCatchUp}: the same events as a ticking furnace (custom fuels, refused inputs). */
    private final class Slots implements FurnaceCatchUp.Slots {
        private final Furnace f;
        private final FurnaceInventory inv;
        private final Block block;
        private final Material kind;
        private ItemStack recipeFor;
        private CookingRecipe<?> recipe;
        boolean changed;

        Slots(Furnace f, FurnaceInventory inv) {
            this.f = f;
            this.inv = inv;
            this.block = f.getBlock();
            this.kind = f.getType();
        }

        private CookingRecipe<?> recipeOf(ItemStack in) {
            if (recipeFor != null && recipeFor.isSimilar(in)) return recipe;
            recipeFor = in.asOne();
            recipe = null;
            for (CookingRecipe<?> r : recipes(kind)) {
                if (r.getInputChoice().test(in)) {
                    recipe = r;
                    break;
                }
            }
            return recipe;
        }

        @Override
        public int cookTime() {
            ItemStack in = inv.getSmelting();
            if (empty(in)) return -1;
            CookingRecipe<?> r = recipeOf(in);
            if (r == null) return -1;
            ItemStack out = inv.getResult(), made = r.getResult();
            if (!empty(out) && (!out.isSimilar(made)
                    || out.getAmount() + made.getAmount() > Math.min(out.getMaxStackSize(), inv.getMaxStackSize()))) return -1;
            return cookTicks(r.getCookingTime(), kind, f.getCookSpeedMultiplier());
        }

        @Override
        public int lightFuel() {
            ItemStack fuel = inv.getFuel();
            if (empty(fuel)) return 0;
            ItemType type = fuel.getType().asItemType();
            int base = type == null ? 0 : type.getBurnDuration();
            if (fastCooking(kind)) base /= 2;   // cooking/time_*: divided by the fast_cooking reduction factor 2
            FurnaceBurnEvent e = new FurnaceBurnEvent(block, fuel.clone(), base);
            Bukkit.getPluginManager().callEvent(e);
            if (e.isCancelled() || e.getBurnTime() <= 0) return 0;
            if (e.isBurning() && e.willConsumeFuel()) {
                Material rest = fuel.getType().getCraftingRemainingItem();
                if (fuel.getAmount() > 1) {
                    fuel.setAmount(fuel.getAmount() - 1);
                    inv.setFuel(fuel);
                } else {
                    inv.setFuel(rest == null ? null : new ItemStack(rest));
                }
                changed = true;
            }
            return e.getBurnTime();
        }

        @Override
        public boolean cook() {
            ItemStack in = inv.getSmelting();
            CookingRecipe<?> r = empty(in) ? null : recipeOf(in);
            if (r == null) return false;
            FurnaceSmeltEvent e = new FurnaceSmeltEvent(block, in.asOne(), r.getResult().clone(), r);
            Bukkit.getPluginManager().callEvent(e);
            if (e.isCancelled()) return false;
            ItemStack made = e.getResult(), out = inv.getResult();
            if (!empty(made)) {
                if (empty(out)) inv.setResult(made.clone());
                else if (out.isSimilar(made)) {
                    out.setAmount(out.getAmount() + made.getAmount());
                    inv.setResult(out);
                } else return false;
            }
            // vanilla: a wet sponge dried over an empty bucket fills it
            ItemStack fuel = inv.getFuel();
            if (in.getType() == Material.WET_SPONGE && !empty(fuel) && fuel.getType() == Material.BUCKET) {
                inv.setFuel(new ItemStack(Material.WATER_BUCKET));
            }
            in.setAmount(in.getAmount() - 1);
            inv.setSmelting(in.getAmount() > 0 ? in : null);
            f.setRecipeUsedCount(r, f.getRecipeUsedCount(r.getKey()) + 1);   // the experience, paid when the output is taken
            changed = true;
            return true;
        }
    }

    /** The vanilla growth speed of a crop block (CropGrowth.speed: the farmland under it, the same crop beside it). */
    private static double speed(Block b) {
        int[][] soil = new int[3][3];
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Block under = b.getRelative(dx, -1, dz);
            soil[dx + 1][dz + 1] = under.getBlockData() instanceof Farmland f ? (f.getMoisture() > 0 ? 2 : 1) : 0;
        }
        Material m = b.getType();
        boolean ns = b.getRelative(0, 0, -1).getType() == m || b.getRelative(0, 0, 1).getType() == m;
        boolean we = b.getRelative(-1, 0, 0).getType() == m || b.getRelative(1, 0, 0).getType() == m;
        boolean diag = b.getRelative(-1, 0, -1).getType() == m || b.getRelative(1, 0, -1).getType() == m
                || b.getRelative(1, 0, 1).getType() == m || b.getRelative(-1, 0, 1).getType() == m;
        return CropGrowth.speed(soil, ns, we, diag);
    }

    private static int randomTickSpeed(World w) {
        try {
            Integer v = w.getGameRuleValue(org.bukkit.GameRules.RANDOM_TICK_SPEED);
            return v == null ? 3 : v;
        } catch (RuntimeException e) {
            return 3;
        }
    }
}
