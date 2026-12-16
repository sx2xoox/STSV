package dev.stsv.economy.hand;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.crop.CropModule;
import dev.stsv.economy.land.Land;
import dev.stsv.economy.land.LandModule;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.Directional;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * A farm worker's 범위 as it was last looked at: the chunk columns of its zones, the plants of each kind in them and the ripe
 * ones its filter takes. Loaded columns are read block by block a little every tick ({@link #scan}); the plugin's own crops come
 * from their state, loaded or not. What grows in a column nobody is near (vanilla plants do not grow there) is counted, not
 * taken: {@link #growth}.
 *
 * <p>The kinds: the plugin's crops by id ("economy:tomato": they replant or regrow as their spec says), the four vanilla crops on
 * farmland (core takes them: replanted), and nether wart (replanted), melons and pumpkins (the fruit, not the stem), sugar cane
 * and bamboo (all but the bottom block).
 */
final class HandFarm {

    static final String WHEAT = "minecraft:wheat", CARROTS = "minecraft:carrots", POTATOES = "minecraft:potatoes",
            BEETROOTS = "minecraft:beetroots", WART = "minecraft:nether_wart", MELON = "minecraft:melon", PUMPKIN = "minecraft:pumpkin",
            CANE = "minecraft:sugar_cane", BAMBOO = "minecraft:bamboo";
    /** the vanilla kinds a worker farms, in the filter's order */
    static final List<String> VANILLA = List.of(WHEAT, CARROTS, POTATOES, BEETROOTS, WART, MELON, PUMPKIN, CANE, BAMBOO);
    /** blocks read a tick by all the workers together */
    static final int BUDGET = 16_384;
    /** a pass over a field starts again no sooner than this after the last (ms) */
    static final long PASS_GAP = 3_000;
    /** the tallest sugar cane or bamboo cut (blocks above the bottom) */
    static final int TALL = 24;

    /** A ripe plant to take: the plugin's own (by state) or a vanilla block. */
    record Target(String world, int x, int y, int z, String kind, boolean ours) {
        Location at(World w) {
            return new Location(w, x + 0.5, y, z + 0.5);
        }
    }

    /** One chunk column of a field: the parts of the zones in it, what it held when last read. */
    static final class Col {
        final String world;
        final int cx, cz;
        final List<int[]> boxes = new ArrayList<>();   // x1, y1, z1, x2, y2, z2 (world blocks, inside the column)
        final Map<String, Integer> plants = new TreeMap<>(), ripe = new TreeMap<>();
        final List<Target> targets = new ArrayList<>();
        boolean land = true, seen;

        Col(String world, int cx, int cz) {
            this.world = world;
            this.cx = cx;
            this.cz = cz;
        }

        boolean loaded() {
            World w = Bukkit.getWorld(world);
            return w != null && w.isChunkLoaded(cx, cz);
        }
    }

    /** A worker's field (not saved: read again after a restart; the zones' census stands in until then). */
    static final class Field {
        final List<Col> cols = new ArrayList<>();
        String key = "";
        int next;
        long lastPass;
        /** the time the worker's harvest budget was counted up to (ms) */
        long at;
        double virt, budget;
        /** the zones' census when the field was made, for columns not read since */
        final Map<String, Integer> census = new TreeMap<>();
    }

    private final HandModule m;
    private final Map<Long, Field> fields = new HashMap<>();
    private int turn;

    HandFarm(HandModule m) {
        this.m = m;
    }

    private static CropModule crops() {
        return STSVPlugin.get().crops();
    }

    void forget(long worker) {
        fields.remove(worker);
    }

    void clear() {
        fields.clear();
    }

    /** The field of a worker, made again when its zones changed. */
    Field field(HandStore.Worker w) {
        StringBuilder k = new StringBuilder();
        for (HandStore.Zone z : w.zones) k.append(z.world).append(z.x1).append(',').append(z.y1).append(',').append(z.z1).append(',')
                .append(z.x2).append(',').append(z.y2).append(',').append(z.z2).append('|');
        Field f = fields.get(w.id);
        if (f != null && f.key.contentEquals(k)) return f;
        Field made = new Field();
        made.key = k.toString();
        if (f != null) {
            made.virt = f.virt;
            made.budget = f.budget;
            made.at = f.at;
        }
        Map<String, Col> byKey = new LinkedHashMap<>();
        for (HandStore.Zone z : w.zones) {
            z.census.forEach((kind, n) -> made.census.merge(kind, n, Integer::sum));
            for (int cx = z.x1 >> 4; cx <= z.x2 >> 4; cx++) {
                for (int cz = z.z1 >> 4; cz <= z.z2 >> 4; cz++) {
                    String key = z.world + ";" + cx + ";" + cz;
                    Col c = byKey.get(key);
                    if (c == null) byKey.put(key, c = new Col(z.world, cx, cz));
                    c.boxes.add(new int[]{Math.max(z.x1, cx << 4), z.y1, Math.max(z.z1, cz << 4), Math.min(z.x2, (cx << 4) + 15), z.y2,
                            Math.min(z.z2, (cz << 4) + 15)});
                }
            }
        }
        made.cols.addAll(byKey.values());
        fields.put(w.id, made);
        return made;
    }

    // ------------------------------------------------------------------------------------------ reading the field

    /** Every tick: the working farm workers' columns, read in turn as far as the budget goes. */
    void scan(List<HandStore.Worker> farmers, long now) {
        if (farmers.isEmpty()) return;
        int budget = BUDGET;
        for (int i = 0; i < farmers.size() && budget > 0; i++) {
            HandStore.Worker w = farmers.get((turn + i) % farmers.size());
            Field f = field(w);
            if (f.cols.isEmpty() || f.next == 0 && now - f.lastPass < PASS_GAP) continue;
            while (budget > 0 && f.next < f.cols.size()) budget -= read(w, f.cols.get(f.next++));
            if (f.next >= f.cols.size()) {
                f.next = 0;
                f.lastPass = now;
                census(w, f);
            }
        }
        turn = (turn + 1) % Math.max(1, farmers.size());
    }

    /** Reads a column: the plugin's crops from their state; vanilla plants from the blocks if it is loaded. Blocks read. */
    private int read(HandStore.Worker w, Col c) {
        World world = Bukkit.getWorld(c.world);
        if (world == null) return 1;
        LandModule lands = m.eco().land();
        Land land = lands.at(new Location(world, (c.cx << 4) + 8, c.boxes.getFirst()[1], (c.cz << 4) + 8));
        c.land = land != null && land.allows(w.owner);
        c.targets.clear();
        Map<String, Integer> plants = new TreeMap<>(), ripe = new TreeMap<>();
        Set<Long> seenAt = new HashSet<>();
        int cost = 1;
        CropModule crops = crops();
        if (crops != null) {
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int[] b : c.boxes) {
                lo = Math.min(lo, b[1]);
                hi = Math.max(hi, b[4]);
            }
            for (CropModule.Planted p : crops.plantedIn(c.world, c.cx, c.cz, lo, hi)) {
                if (!inside(c, p.x(), p.y(), p.z())) continue;
                plants.merge(p.crop(), 1, Integer::sum);
                if (!p.ripe()) continue;
                ripe.merge(p.crop(), 1, Integer::sum);
                if (c.land && !w.off.contains(p.crop()) && seenAt.add(pos(p.x(), p.y(), p.z()))) {
                    c.targets.add(new Target(c.world, p.x(), p.y(), p.z(), p.crop(), true));
                }
            }
        }
        if (world.isChunkLoaded(c.cx, c.cz)) {
            Chunk chunk = world.getChunkAt(c.cx, c.cz);
            int min = world.getMinHeight(), max = world.getMaxHeight() - 1;
            for (int[] b : c.boxes) {
                for (int x = b[0]; x <= b[3]; x++) {
                    for (int z = b[2]; z <= b[5]; z++) {
                        for (int y = Math.max(min, b[1]); y <= Math.min(max, b[4]); y++) {
                            cost++;
                            Block bl = chunk.getBlock(x & 15, y, z & 15);
                            String kind = kindOf(bl);
                            if (kind == null) continue;
                            plants.merge(kind, 1, Integer::sum);
                            if (!ripe(bl, kind)) continue;
                            ripe.merge(kind, 1, Integer::sum);
                            if (c.land && !w.off.contains(kind) && seenAt.add(pos(x, y, z))) {
                                c.targets.add(new Target(c.world, x, y, z, kind, false));
                            }
                        }
                    }
                }
            }
            c.seen = true;
        } else {
            // not loaded: the vanilla plants stand as they were last read
            for (Map.Entry<String, Integer> e : c.plants.entrySet()) if (VANILLA.contains(e.getKey())) plants.put(e.getKey(), e.getValue());
        }
        c.plants.clear();
        c.plants.putAll(plants);
        c.ripe.clear();
        c.ripe.putAll(ripe);
        return cost;
    }

    private static long pos(int x, int y, int z) {
        return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (y & 0xFFF);
    }

    private static boolean inside(Col c, int x, int y, int z) {
        for (int[] b : c.boxes) if (x >= b[0] && x <= b[3] && y >= b[1] && y <= b[4] && z >= b[2] && z <= b[5]) return true;
        return false;
    }

    /** After a whole pass: each zone's census of vanilla plants (kept, for after a restart) from the columns read. */
    private void census(HandStore.Worker w, Field f) {
        boolean changed = false;
        for (HandStore.Zone z : w.zones) {
            Map<String, Integer> now = new TreeMap<>();
            boolean all = true;
            for (Col c : f.cols) {
                if (!c.world.equals(z.world) || c.cx < z.x1 >> 4 || c.cx > z.x2 >> 4 || c.cz < z.z1 >> 4 || c.cz > z.z2 >> 4) continue;
                if (!c.seen) all = false;
                c.plants.forEach((k, n) -> {
                    if (VANILLA.contains(k)) now.merge(k, n, Integer::sum);
                });
            }
            if (all && !now.equals(z.census)) {
                z.census.clear();
                z.census.putAll(now);
                changed = true;
            }
        }
        if (changed) m.dirty(w);
    }

    /** The kind of plant whose base this block is, or null. */
    static String kindOf(Block b) {
        Material t = b.getType();
        return switch (t) {
            case WHEAT, CARROTS, POTATOES, BEETROOTS -> b.getRelative(BlockFace.DOWN).getType() == Material.FARMLAND ? t.getKey().asString() : null;
            case NETHER_WART -> WART;
            case MELON_STEM, ATTACHED_MELON_STEM -> MELON;
            case PUMPKIN_STEM, ATTACHED_PUMPKIN_STEM -> PUMPKIN;
            case SUGAR_CANE -> b.getRelative(BlockFace.DOWN).getType() == Material.SUGAR_CANE ? null : CANE;
            case BAMBOO -> b.getRelative(BlockFace.DOWN).getType() == Material.BAMBOO ? null : BAMBOO;
            default -> null;
        };
    }

    /** Ripe: a vanilla crop at its last age; a stem's fruit beside it; cane or bamboo grown over the bottom (bamboo 3 high). */
    static boolean ripe(Block b, String kind) {
        return switch (kind) {
            case WHEAT, CARROTS, POTATOES, BEETROOTS, WART -> b.getBlockData() instanceof Ageable a && a.getAge() >= a.getMaximumAge();
            case MELON, PUMPKIN -> fruitOf(b) != null;
            case CANE -> b.getRelative(BlockFace.UP).getType() == Material.SUGAR_CANE;
            case BAMBOO -> b.getRelative(BlockFace.UP).getType() == Material.BAMBOO && b.getRelative(0, 2, 0).getType() == Material.BAMBOO;
            default -> false;
        };
    }

    /** The fruit an attached stem grew (the block its face points at), or null. */
    static Block fruitOf(Block stem) {
        Material t = stem.getType();
        if (t != Material.ATTACHED_MELON_STEM && t != Material.ATTACHED_PUMPKIN_STEM) return null;
        if (!(stem.getBlockData() instanceof Directional d)) return null;
        Block fruit = stem.getRelative(d.getFacing());
        Material want = t == Material.ATTACHED_MELON_STEM ? Material.MELON : Material.PUMPKIN;
        return fruit.getType() == want ? fruit : null;
    }

    // ------------------------------------------------------------------------------------------ what can be taken

    /** The ripe targets of loaded columns (the actor's or the engine's to take). */
    List<Target> loadedTargets(Field f) {
        List<Target> out = new ArrayList<>();
        for (Col c : f.cols) if (c.land && c.loaded()) out.addAll(c.targets);
        return out;
    }

    /** The plugin's ripe crops in columns that are not loaded (taken by their state). */
    List<Target> awayTargets(Field f) {
        List<Target> out = new ArrayList<>();
        for (Col c : f.cols) {
            if (!c.land || c.loaded()) continue;
            for (Target t : c.targets) if (t.ours()) out.add(t);
        }
        return out;
    }

    /** The nearest loaded target to a spot, or null. */
    Target nearest(Field f, Location from) {
        Target best = null;
        double bestD = Double.MAX_VALUE;
        for (Col c : f.cols) {
            if (!c.land || !c.world.equals(from.getWorld().getName()) || !c.loaded()) continue;
            for (Target t : c.targets) {
                double dx = t.x() + 0.5 - from.getX(), dy = t.y() - from.getY(), dz = t.z() + 0.5 - from.getZ();
                double d = dx * dx + dz * dz + dy * dy * 4;
                if (d < bestD) {
                    bestD = d;
                    best = t;
                }
            }
        }
        return best;
    }

    /** Takes a target out of its column's list (it was taken or is gone). */
    void drop(Field f, Target t) {
        for (Col c : f.cols) {
            if (c.cx == t.x() >> 4 && c.cz == t.z() >> 4 && c.world.equals(t.world())) {
                c.targets.remove(t);
                c.ripe.computeIfPresent(t.kind(), (k, n) -> n > 1 ? n - 1 : null);
                return;
            }
        }
    }

    /**
     * Harvests an hour of vanilla plants make in the columns that are not loaded (where they do not grow for real): plants ×
     * the times a plant is ready in an hour (a crop by its ages, the rest by hands.yml jobs.farm.away), the filter's kinds.
     * Columns never read since a restart count with the zones' census, in step with how many of them are away.
     */
    double growth(HandStore.Worker w, HandSpec.Job j, Field f) {
        double per = 0;
        int unseen = 0, away = 0;
        for (Col c : f.cols) {
            if (!c.land || c.loaded()) continue;
            away++;
            if (!c.seen) {
                unseen++;
                continue;
            }
            for (Map.Entry<String, Integer> e : c.plants.entrySet()) per += e.getValue() * perPlant(j, e.getKey(), w);
        }
        if (unseen > 0 && !f.cols.isEmpty()) {
            double share = unseen / (double) f.cols.size();
            for (Map.Entry<String, Integer> e : f.census.entrySet()) per += e.getValue() * share * perPlant(j, e.getKey(), w);
        }
        return away == 0 ? 0 : per;
    }

    /** The vanilla plants in the columns that are not loaded (the most the counted growth may stand for). */
    int awayPlants(Field f) {
        int n = 0, unseen = 0;
        for (Col c : f.cols) {
            if (!c.land || c.loaded()) continue;
            if (!c.seen) unseen++;
            else for (Map.Entry<String, Integer> e : c.plants.entrySet()) if (VANILLA.contains(e.getKey())) n += e.getValue();
        }
        if (unseen > 0 && !f.cols.isEmpty()) {
            int all = 0;
            for (int v : f.census.values()) all += v;
            n += (int) Math.round(all * unseen / (double) f.cols.size());
        }
        return n;
    }

    private double perPlant(HandSpec.Job j, String kind, HandStore.Worker w) {
        if (!VANILLA.contains(kind) || w.off.contains(kind)) return 0;
        Double away = j.away().get(kind);
        if (away != null) return away;
        CropModule crops = crops();
        int ages = crops == null ? 0 : crops.cycleAges(kind);
        return ages <= 0 ? 0 : j.agesPerHour() / ages;
    }

    /** A kind's share of the counted growth, to pick which plant a counted harvest was. */
    Map<String, Double> growthByKind(HandStore.Worker w, HandSpec.Job j, Field f) {
        Map<String, Double> out = new LinkedHashMap<>();
        int unseen = 0;
        for (Col c : f.cols) {
            if (!c.land || c.loaded()) continue;
            if (!c.seen) {
                unseen++;
                continue;
            }
            for (Map.Entry<String, Integer> e : c.plants.entrySet()) {
                double v = e.getValue() * perPlant(j, e.getKey(), w);
                if (v > 0) out.merge(e.getKey(), v, Double::sum);
            }
        }
        if (unseen > 0 && !f.cols.isEmpty()) {
            double share = unseen / (double) f.cols.size();
            for (Map.Entry<String, Integer> e : f.census.entrySet()) {
                double v = e.getValue() * share * perPlant(j, e.getKey(), w);
                if (v > 0) out.merge(e.getKey(), v, Double::sum);
            }
        }
        return out;
    }

    /** Plants and ripe ones of each kind in the whole field (for the screen), as last read. */
    Map<String, int[]> tally(HandStore.Worker w) {
        Field f = field(w);
        Map<String, int[]> out = new TreeMap<>();
        boolean any = false;
        for (Col c : f.cols) {
            if (c.seen) any = true;
            c.plants.forEach((k, n) -> out.computeIfAbsent(k, x -> new int[2])[0] += n);
            c.ripe.forEach((k, n) -> out.computeIfAbsent(k, x -> new int[2])[1] += n);
        }
        if (!any) f.census.forEach((k, n) -> out.computeIfAbsent(k, x -> new int[2])[0] += n);
        return out;
    }

    // ------------------------------------------------------------------------------------------ taking

    /**
     * Takes a target: the plugin's crop by its state (loaded or not); a vanilla one only in a loaded chunk, if it is still ripe.
     * The drops go to `into` (less the seed that replants it). False if there was nothing to take.
     */
    boolean take(Target t, Consumer<ItemStack> into) {
        CropModule crops = crops();
        if (t.ours()) return crops != null && crops.harvestPlanted(t.world(), t.x(), t.y(), t.z(), into);
        World w = Bukkit.getWorld(t.world());
        if (w == null || !w.isChunkLoaded(t.x() >> 4, t.z() >> 4)) return false;
        Block b = w.getBlockAt(t.x(), t.y(), t.z());
        if (!t.kind().equals(kindOf(b)) || !ripe(b, t.kind())) return false;
        Random r = java.util.concurrent.ThreadLocalRandom.current();
        Location fx = b.getLocation().add(0.5, 0.5, 0.5);
        switch (t.kind()) {
            case WHEAT, CARROTS, POTATOES, BEETROOTS -> {
                return crops != null && crops.harvestBy(b, into);
            }
            case WART -> {
                into.accept(new ItemStack(Material.NETHER_WART, 1 + r.nextInt(3)));   // 2 ~ 4, one planted again
                if (b.getBlockData() instanceof Ageable a) {
                    a.setAge(0);
                    b.setBlockData(a, false);
                }
                w.playSound(fx, Sound.BLOCK_NETHER_WART_BREAK, 0.8f, 1f);
            }
            case MELON, PUMPKIN -> {
                Block fruit = fruitOf(b);
                if (fruit == null) return false;
                boolean melon = fruit.getType() == Material.MELON;
                into.accept(melon ? new ItemStack(Material.MELON_SLICE, 3 + r.nextInt(5)) : new ItemStack(Material.PUMPKIN));
                w.spawnParticle(Particle.BLOCK, fruit.getLocation().add(0.5, 0.5, 0.5), 14, 0.3, 0.3, 0.3, 0, fruit.getBlockData());
                fruit.setType(Material.AIR, true);
                w.playSound(fx, Sound.BLOCK_WOOD_BREAK, 0.8f, melon ? 1.1f : 0.9f);
            }
            case CANE, BAMBOO -> {
                Material type = CANE.equals(t.kind()) ? Material.SUGAR_CANE : Material.BAMBOO;
                int top = 0;
                while (top < TALL && b.getRelative(0, top + 1, 0).getType() == type) top++;
                if (top <= 0) return false;
                for (int dy = top; dy >= 1; dy--) {
                    Block cut = b.getRelative(0, dy, 0);
                    cut.setType(Material.AIR, false);
                }
                into.accept(new ItemStack(type, top));
                w.spawnParticle(Particle.BLOCK, b.getLocation().add(0.5, 1.5, 0.5), 10, 0.2, 0.5, 0.2, 0, type.createBlockData());
                w.playSound(fx, type == Material.BAMBOO ? Sound.BLOCK_BAMBOO_BREAK : Sound.BLOCK_GRASS_BREAK, 0.8f, 1f);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** A counted harvest of a vanilla kind (nobody near: no block changes): its drops, less the seed that replants it. */
    static List<ItemStack> counted(String kind, Random r) {
        List<ItemStack> out = new ArrayList<>();
        switch (kind) {
            case WHEAT, CARROTS, POTATOES, BEETROOTS -> {
                CropModule crops = crops();
                if (crops != null) out.addAll(crops.rollHarvest(kind, r));
            }
            case WART -> out.add(new ItemStack(Material.NETHER_WART, 1 + r.nextInt(3)));
            case MELON -> out.add(new ItemStack(Material.MELON_SLICE, 3 + r.nextInt(5)));
            case PUMPKIN -> out.add(new ItemStack(Material.PUMPKIN));
            case CANE -> out.add(new ItemStack(Material.SUGAR_CANE));
            case BAMBOO -> out.add(new ItemStack(Material.BAMBOO));
            default -> { }
        }
        return out;
    }
}
