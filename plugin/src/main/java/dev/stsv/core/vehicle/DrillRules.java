package dev.stsv.core.vehicle;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 굴착 차량 rules ({@link VehicleDrill}, README "작업기 · 굴착"), pure (unit-tested): which way the tunnel goes (the vehicle's
 * heading snapped to a compass point, the driver's look up or down), which blocks the next layer's face is, what stops
 * the drill before it (a block it cannot break, lava, water, a drop), what it takes of an accessory's chain, how long a block takes,
 * and what the 부품 do to the hold (선별기, 압축기, 용광로).
 *
 * <p>A tunnel is a row of <b>layers</b>: one block of depth across the heading, each with a floor. Going level the next
 * layer's floor is the last one's; going up it is one higher (the block under it is left: a step the vehicle climbs),
 * going down one lower. The face of a layer is the blocks mined to open it: {@code width} across, {@code height} up from
 * its floor. A vehicle whose collision box is under two blocks long and one high follows any such stairs
 * (VehiclePhysics steps a block up and down; the test drives it).
 */
public final class DrillRules {

    private DrillRules() {}

    // ------------------------------------------------------------------------------------------
    // Which way
    // ------------------------------------------------------------------------------------------

    /** The compass point a tunnel runs along (Minecraft's yaw: 0 = +z). */
    public enum Heading {
        SOUTH(0, 1), WEST(-1, 0), NORTH(0, -1), EAST(1, 0);

        public final int dx, dz;

        Heading(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
        }

        public float yaw() {
            return ordinal() * 90f;
        }

        /** +1 or -1: which way the layers count along its axis. */
        public int sign() {
            return dx + dz;
        }

        /** Does it run along x (else z)? */
        public boolean alongX() {
            return dx != 0;
        }

        public static Heading of(float yaw) {
            return values()[Math.floorMod(Math.round(VehiclePhysics.wrap(yaw) / 90f), 4)];
        }
    }

    /** How far past the diagonal (degrees) a vehicle turns before its tunnel turns with it. */
    public static final float HEADING_HOLD = 10;

    /** The heading for this yaw: the one it had while the yaw is within 45 + {@link #HEADING_HOLD} degrees of it, else the nearest. */
    public static Heading heading(Heading now, float yaw) {
        if (now != null && Math.abs(VehicleSeats.signed(yaw - now.yaw())) <= 45 + HEADING_HOLD) return now;
        return Heading.of(yaw);
    }

    /** Where the tunnel goes: up a block every block, level, or down a block every block. */
    public enum Slope {
        UP(1), LEVEL(0), DOWN(-1);

        public final int dy;

        Slope(int dy) {
            this.dy = dy;
        }
    }

    /** Looking this far up or down (degrees) starts a ramp ... */
    public static final float SLOPE_ON = 20;
    /** ... and it stays one until the look comes back within this. */
    public static final float SLOPE_OFF = 12;

    /**
     * The slope for where the driver looks. pitch is Minecraft's (negative = looking up). Up above {@link #SLOPE_ON}
     * degrees, down below minus that; once on a ramp it stays one until the look is back within {@link #SLOPE_OFF}, so a
     * look held near the edge does not flicker.
     */
    public static Slope slope(Slope now, float pitch) {
        float up = -pitch;
        Slope s = now == null ? Slope.LEVEL : now;
        if (s == Slope.UP && up >= SLOPE_OFF) return Slope.UP;
        if (s == Slope.DOWN && up <= -SLOPE_OFF) return Slope.DOWN;
        if (up > SLOPE_ON) return Slope.UP;
        if (up < -SLOPE_ON) return Slope.DOWN;
        return Slope.LEVEL;
    }

    // ------------------------------------------------------------------------------------------
    // The face
    // ------------------------------------------------------------------------------------------

    /** How near its front a layer may begin and still be the one ahead (blocks: a front touching a wall is not in it). */
    static final double EDGE = 0.05;

    /**
     * The first layer wholly ahead of a vehicle's front: its block index along the heading's axis. The front is `half`
     * blocks ahead of the centre (x, z).
     */
    public static int firstLayer(double x, double z, Heading h, double half) {
        double front = (h.alongX() ? x : z) + h.sign() * half;
        return h.sign() > 0 ? (int) Math.ceil(front - EDGE) : (int) Math.floor(front + EDGE) - 1;
    }

    /** The block column across the heading the vehicle's centre is in (the middle of its tunnel). */
    public static int lateral(double x, double z, Heading h) {
        return (int) Math.floor(h.alongX() ? z : x);
    }

    /** {x, z} of the column `across` in layer `layer`. */
    public static int[] column(Heading h, int layer, int across) {
        return h.alongX() ? new int[]{layer, across} : new int[]{across, layer};
    }

    /**
     * The blocks {x, y, z} mined to open a layer: `width` across (odd, centred on `across`), from its floor (the floor
     * before it, floorY: the first free block over the ground there, moved by the slope) up `height` blocks; from the
     * top row down. On a ramp it is opened higher, and the layer before it too: both up to `height` blocks over the
     * highest of the three floors the vehicle then stands across (this one, the one before: floorY, and the one before
     * that: floorBehind, or {@link #NO_FLOOR}). A vehicle's box lies level on the highest step under it, so its driver's
     * head needs that room over the lower steps. Going level that adds nothing: the face is width x height.
     */
    public static List<int[]> face(Heading h, int layer, int across, int floorY, int floorBehind, Slope slope, int width, int height) {
        List<int[]> out = new ArrayList<>(width * (height + 2));
        int bottom = floorY + slope.dy;
        int top = Math.max(Math.max(bottom, floorY), floorBehind == NO_FLOOR ? bottom : floorBehind) + height - 1;
        // (the room over the layer before it first: the vehicle moves on as soon as this layer's last block is gone)
        for (int y = top; y >= floorY + height; y--) row(out, h, layer - h.sign(), across, y, width);
        for (int y = top; y >= bottom; y--) row(out, h, layer, across, y, width);
        return out;
    }

    /** {@link #face} with nothing known of the floor two layers back. */
    public static List<int[]> face(Heading h, int layer, int across, int floorY, Slope slope, int width, int height) {
        return face(h, layer, across, floorY, NO_FLOOR, slope, width, height);
    }

    private static void row(List<int[]> out, Heading h, int layer, int across, int y, int width) {
        for (int k = -(width - 1) / 2; k <= (width - 1) / 2; k++) {
            int[] c = column(h, layer, across + k);
            out.add(new int[]{c[0], y, c[1]});
        }
    }

    /** What a block is to the drill. */
    public enum Cell {
        /** nothing to mine (air, or anything already gone) */
        AIR,
        /** mined */
        SOLID,
        /** never mined: unbreakable (bedrock), or a block that holds something (a chest, a furnace, a spawner) */
        FIXED,
        WATER, LAVA,
        /** in a chunk that is not loaded */
        UNLOADED
    }

    /** The world as the drill sees it. */
    public interface Cells {
        Cell at(int x, int y, int z);

        /** Does this block hold a vehicle up (has it a collision box)? */
        boolean floor(int x, int y, int z);
    }

    /** No floor found. */
    public static final int NO_FLOOR = Integer.MIN_VALUE;

    /**
     * The floor of a column next to one whose floor is `ref`: the first free block over ground there, found from ref: a
     * block in the way at ref is a step (up to 2 up), nothing under it a step down (up to `depth`). {@link #NO_FLOOR}:
     * a wall higher than that, or a hole deeper.
     */
    public static int floorOf(Cells c, int x, int z, int ref, int depth) {
        if (c.floor(x, ref, z)) {
            for (int y = ref + 1; y <= ref + 2; y++) if (!c.floor(x, y, z)) return y;
            return NO_FLOOR;
        }
        for (int y = ref; y >= ref - depth; y--) if (c.floor(x, y - 1, z)) return y;
        return NO_FLOOR;
    }

    /**
     * The next layer to open.
     *
     * @param layer  its block index along the heading
     * @param across the middle column across it
     * @param floor  the floor of the layer before it
     * @param face   the blocks to mine ({@link #face})
     * @param empty  nothing in it to mine (shown only: where the tunnel would go)
     */
    public record Plan(Heading heading, int layer, int across, int floor, Slope slope, List<int[]> face, boolean empty) {
        /** The floor the vehicle stands on once it is open. */
        public int floorAfter() {
            return floor + slope.dy;
        }
    }

    /**
     * How many layers ahead of its front a drill works: as many as its bit reaches over (`reach` blocks ahead of the
     * vehicle's centre: the cone's tip), at least 2 (the one it touches and the next, so it need not stop between them).
     */
    public static int ahead(double half, double reach) {
        return Math.max(2, (int) Math.floor(reach - half + EDGE) + 1);
    }

    /**
     * The layer a drill works on now: the nearest of the `ahead` layers before its front with anything left in its face
     * (each face from the floor of the layer before it, so stairs go on from the last step whether or not the vehicle
     * has climbed it yet). All of them open: the nearest, marked empty. No floor before the nearest (the vehicle hangs
     * over a hole): null.
     *
     * @param y    the vehicle's own height (its collision box's bottom)
     * @param half its front: this far ahead of its centre
     */
    public static Plan plan(double x, double y, double z, Heading h, Slope slope, double half, int width, int height, int ahead, Cells c) {
        int first = firstLayer(x, z, h, half), across = lateral(x, z, h);
        int ref = (int) Math.floor(y + 0.01);
        Plan nearest = null;
        int[] back = column(h, first - 2 * h.sign(), across);
        int behind = floorOf(c, back[0], back[1], ref, 3);
        for (int n = 0; n < ahead; n++) {
            int layer = first + h.sign() * n;
            int[] before = column(h, layer - h.sign(), across);
            int floor = floorOf(c, before[0], before[1], behind == NO_FLOOR ? ref : behind, 3);
            if (floor == NO_FLOOR) break;
            List<int[]> face = face(h, layer, across, floor, behind, slope, width, height);
            boolean empty = true;
            for (int[] b : face) empty &= c.at(b[0], b[1], b[2]) == Cell.AIR;
            Plan p = new Plan(h, layer, across, floor, slope, face, empty);
            if (!empty) return p;
            if (nearest == null) nearest = p;
            behind = floor;
        }
        return nearest;
    }

    /**
     * What is left to mine of a layer, in the order it is mined: `first` block by block, then `last` (the middle column
     * of the layer itself) all at once.
     *
     * <p>Why the middle column goes last and whole: until then it bars the vehicle from the layer. A layer mined from
     * the top down otherwise lets the vehicle step up onto its last row, one mined from the bottom up lets it drive in
     * under the rest (its collision box is one block high), and either way the driver's head is in rock.
     */
    public record Work(List<int[]> first, List<int[]> last) {
        public boolean done() {
            return first.isEmpty() && last.isEmpty();
        }
    }

    public static Work work(Plan p, Cells c) {
        List<int[]> first = new ArrayList<>(), last = new ArrayList<>();
        for (int[] b : p.face()) {
            if (c.at(b[0], b[1], b[2]) != Cell.SOLID) continue;
            boolean middle = (p.heading().alongX() ? b[0] : b[2]) == p.layer() && (p.heading().alongX() ? b[2] : b[0]) == p.across();
            (middle ? last : first).add(b);
        }
        return new Work(first, last);
    }

    // ------------------------------------------------------------------------------------------
    // What stops it
    // ------------------------------------------------------------------------------------------

    /** Why the drill does not open a layer, or NONE. */
    public enum Stop { NONE, UNLOADED, LAVA, WATER, FIXED, CLIFF, DENIED, FULL }

    /** A drop of more than this many blocks under the next layer's floor is a cliff. */
    public static final int MAX_DROP = 3;

    /**
     * May this layer be opened? In order: every block of it loaded; no lava and no water in it or against it (above,
     * beside, below and behind it: opening it would let it in); no block the drill never breaks; and ground within
     * {@link #MAX_DROP} blocks under where the vehicle would stand (under more than half of its columns). Protection
     * (DENIED) and the hold (FULL) are asked by the caller.
     */
    public static Stop check(Plan p, Cells c) {
        boolean water = false, fixed = false;
        int sx = p.heading().dx, sz = p.heading().dz;
        int[][] around = {{sx, 0, sz}, {0, 1, 0}, {0, -1, 0}, {-sz, 0, sx}, {sz, 0, -sx}};
        for (int[] b : p.face()) {
            Cell here = c.at(b[0], b[1], b[2]);
            if (here == Cell.UNLOADED) return Stop.UNLOADED;
            if (here == Cell.LAVA) return Stop.LAVA;
            water |= here == Cell.WATER;
            fixed |= here == Cell.FIXED;
            for (int[] d : around) {
                Cell next = c.at(b[0] + d[0], b[1] + d[1], b[2] + d[2]);
                if (next == Cell.LAVA) return Stop.LAVA;
                water |= next == Cell.WATER;
            }
        }
        if (water) return Stop.WATER;
        if (fixed) return Stop.FIXED;
        Set<Long> columns = new HashSet<>();
        int holes = 0;
        for (int[] b : p.face()) {
            if ((p.heading().alongX() ? b[0] : b[2]) != p.layer()) continue;   // (the room made over the layer before it: no new ground)
            if (!columns.add(((long) b[0] << 32) ^ (b[2] & 0xffffffffL))) continue;
            int drop = 0;
            while (drop <= MAX_DROP && !c.floor(b[0], p.floorAfter() - 1 - drop, b[2])) drop++;
            if (drop > MAX_DROP) holes++;
        }
        return holes * 2 > columns.size() ? Stop.CLIFF : Stop.NONE;
    }

    // ------------------------------------------------------------------------------------------
    // A chain (the economy's 장신구 광맥 폭발, at the wheel)
    // ------------------------------------------------------------------------------------------

    /** What the rig does with one block of a chain an accessory started: breaks it into its hold, or leaves it. */
    public enum Chain { BREAK, LEAVE }

    /**
     * One block of a chain (the ore connected to one the drill mined, which an accessory takes along): broken through
     * the drill like a block of its face, if it is one the drill mines at all (not air by now, not a block it never
     * breaks, loaded), no lava or water lies against it, the driver may dig there (the protection asked as for the
     * face), and the hold takes what it drops. Otherwise it is left where it is: nothing of a chain ever falls on the
     * ground, and a full hold simply ends it.
     *
     * @param wet     lava or water against it
     * @param allowed the driver may change it
     * @param fits    the hold takes its drops
     */
    public static Chain chain(Cell cell, boolean wet, boolean allowed, boolean fits) {
        return cell == Cell.SOLID && !wet && allowed && fits ? Chain.BREAK : Chain.LEAVE;
    }

    /** Does lava or water lie against this block (any of its six faces)? */
    public static boolean wet(Cells c, int x, int y, int z) {
        int[][] around = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] a : around) {
            Cell n = c.at(x + a[0], y + a[1], z + a[2]);
            if (n == Cell.LAVA || n == Cell.WATER) return true;
        }
        return false;
    }

    /** The block offsets {dx, dz} within r blocks each way, nearest first (where a vehicle sent somewhere may be set down instead). */
    public static List<int[]> ring(int r) {
        List<int[]> out = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) out.add(new int[]{dx, dz});
        out.sort(java.util.Comparator.comparingInt((int[] o) -> o[0] * o[0] + o[1] * o[1]));
        return out;
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    // ------------------------------------------------------------------------------------------
    // How long
    // ------------------------------------------------------------------------------------------

    /**
     * How much longer than plain stone a block takes, by its hardness: obsidian and its like (20 and over) four times,
     * deepslate, ores and other hard blocks (3 and over) one and a half, everything else once.
     */
    public static double cost(double hardness) {
        if (hardness >= 20) return 4;
        if (hardness >= 3) return 1.5;
        return 1;
    }

    /** Ticks one block takes: a layer of plain stone takes layerTicks. */
    public static double blockTicks(int layerTicks, int width, int height, double hardness) {
        return (double) layerTicks / (width * height) * cost(hardness);
    }

    /** How full a hold is, 0 .. 100: by its slots or its weight, whichever is fuller. */
    public static int fill(int usedSlots, int slots, double weight, double payload) {
        double a = slots <= 0 ? 0 : (double) usedSlots / slots, b = payload <= 0 ? 0 : weight / payload;
        return (int) Math.clamp(Math.round(Math.max(a, b) * 100), 0, 100);
    }

    // ------------------------------------------------------------------------------------------
    // The hold and the 부품
    // ------------------------------------------------------------------------------------------

    /** Puts as many of `item` into the bed as its slots take (similar stacks first), whatever it weighs. Returns how many went in. */
    public static <T> int put(T[] bed, T item, ToolRules.Stacks<T> s) {
        return ToolRules.insert(bed, item, 0, 0, Double.MAX_VALUE, s);
    }

    /**
     * Would all of these go into the hold (its slots and its payload)? The bed is not changed.
     *
     * @param weight what one of an item weighs
     */
    public static <T> boolean fits(T[] bed, List<T> items, java.util.function.ToDoubleFunction<T> weight, double used, double payload,
                                   ToolRules.Stacks<T> s) {
        if (items.isEmpty()) return true;
        if (bed == null) return false;
        T[] copy = bed.clone();
        for (T it : items) {
            double w = weight.applyAsDouble(it);
            int n = ToolRules.insert(copy, it, w, used, payload, s);
            if (n < s.amount(it)) return false;
            used += w * n;
        }
        return true;
    }

    private static final Set<String> MINERALS = Set.of("coal", "diamond", "emerald", "lapis_lazuli", "redstone", "quartz", "amethyst_shard",
            "ancient_debris", "netherite_scrap", "flint", "glowstone_dust");

    /**
     * Is a vanilla item a mineral: an ore, raw ore, an ingot or a nugget, a gem or what an ore gives (coal, diamond,
     * emerald, lapis, redstone, quartz, amethyst, netherite scrap, flint, glowstone dust)? key: "minecraft:raw_iron".
     */
    public static boolean mineral(String key) {
        String k = key.startsWith("minecraft:") ? key.substring(10) : key;
        return k.endsWith("_ore") || k.startsWith("raw_") || k.endsWith("_ingot") || k.endsWith("_nugget") || MINERALS.contains(k);
    }

    /**
     * What a hold of ore takes (vehicle.cargo.accepts: minerals), of the vanilla things: minerals, and blocks.
     *
     * @param block a full, solid block's item (the caller's test: a block that occludes; not a chest, a torch, a crop)
     */
    public static boolean holdTakes(String key, boolean block) {
        return block || mineral(key);
    }

    /** 선별기: the drops that are kept (those whose kind is not on the list). key: an item's kind, or null (never thrown away). */
    public static <T> List<T> kept(List<T> drops, Set<String> thrown, Function<T, String> key) {
        if (thrown.isEmpty()) return drops;
        List<T> out = new ArrayList<>(drops.size());
        for (T d : drops) {
            String k = key.apply(d);
            if (k == null || !thrown.contains(k)) out.add(d);
        }
        return out;
    }

    /** 압축기: nine of the first make one of the second (the vanilla storage blocks of what a mine gives). */
    public static final Map<String, String> PRESS = press();

    private static Map<String, String> press() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("minecraft:raw_iron", "minecraft:raw_iron_block");
        m.put("minecraft:raw_copper", "minecraft:raw_copper_block");
        m.put("minecraft:raw_gold", "minecraft:raw_gold_block");
        m.put("minecraft:coal", "minecraft:coal_block");
        m.put("minecraft:diamond", "minecraft:diamond_block");
        m.put("minecraft:emerald", "minecraft:emerald_block");
        m.put("minecraft:lapis_lazuli", "minecraft:lapis_block");
        m.put("minecraft:redstone", "minecraft:redstone_block");
        m.put("minecraft:iron_ingot", "minecraft:iron_block");
        m.put("minecraft:copper_ingot", "minecraft:copper_block");
        m.put("minecraft:gold_ingot", "minecraft:gold_block");
        return java.util.Collections.unmodifiableMap(m);
    }

    /** 용광로: one of the first becomes one of the second. */
    public static final Map<String, String> SMELT = smelt();

    private static Map<String, String> smelt() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("minecraft:raw_iron", "minecraft:iron_ingot");
        m.put("minecraft:raw_copper", "minecraft:copper_ingot");
        m.put("minecraft:raw_gold", "minecraft:gold_ingot");
        m.put("minecraft:ancient_debris", "minecraft:netherite_scrap");
        return java.util.Collections.unmodifiableMap(m);
    }

    /**
     * 압축기: every nine of a kind in the hold become one block of it, as long as the blocks find a place (a stack of
     * them, or a slot the nine left empty). Kinds in `leave` are left (the 용광로's ore, while it is on: it smelts them
     * first, and their ingots are pressed). True if anything changed.
     *
     * @param plain an untouched vanilla item's kind ("minecraft:raw_iron"), or null for anything else (a custom item, a
     *              renamed or marked one: never pressed)
     * @param make  one item of a kind
     */
    public static <T> boolean press(T[] bed, Function<T, String> plain, Map<String, String> recipes, Set<String> leave,
                                    Function<String, T> make, ToolRules.Stacks<T> s) {
        if (bed == null) return false;
        boolean changed = false;
        for (Map.Entry<String, String> r : recipes.entrySet()) {
            if (leave.contains(r.getKey())) continue;
            int total = 0;
            for (T t : bed) if (t != null && r.getKey().equals(plain.apply(t))) total += s.amount(t);
            int blocks = total / 9;
            if (blocks == 0) continue;
            T block = make.apply(r.getValue());
            if (block == null) continue;
            T[] copy = bed.clone();
            int take = blocks * 9;
            for (int i = copy.length - 1; i >= 0 && take > 0; i--) {
                T t = copy[i];
                if (t == null || !r.getKey().equals(plain.apply(t))) continue;
                int n = Math.min(take, s.amount(t));
                copy[i] = n == s.amount(t) ? null : s.withAmount(t, s.amount(t) - n);
                take -= n;
            }
            boolean placed = true;
            for (int left = blocks; left > 0 && placed; ) {
                int n = Math.min(left, s.max(block));
                placed = put(copy, s.withAmount(block, n), s) == n;
                left -= n;
            }
            if (!placed) continue;
            System.arraycopy(copy, 0, bed, 0, bed.length);
            changed = true;
        }
        return changed;
    }

    /**
     * 용광로: one item of the first kind in the hold that smelts becomes what it smelts to, if that finds a place. True
     * if one was smelted.
     */
    public static <T> boolean smelt(T[] bed, Function<T, String> plain, Map<String, String> recipes, Function<String, T> make,
                                    ToolRules.Stacks<T> s) {
        if (bed == null) return false;
        Set<String> tried = new HashSet<>();
        for (int i = 0; i < bed.length; i++) {
            T t = bed[i];
            String kind = t == null ? null : plain.apply(t);
            String to = kind == null ? null : recipes.get(kind);
            if (to == null || !tried.add(kind)) continue;
            T out = make.apply(to);
            if (out == null) continue;
            T[] copy = bed.clone();
            ToolRules.takeOne(copy, i, s);
            if (put(copy, s.withAmount(out, 1), s) != 1) continue;
            System.arraycopy(copy, 0, bed, 0, bed.length);
            return true;
        }
        return false;
    }
}
