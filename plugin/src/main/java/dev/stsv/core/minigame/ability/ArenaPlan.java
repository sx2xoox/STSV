package dev.stsv.core.minigame.ability;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The 능력자 대전 arena, 폐사지 (a ruined temple fortress), and the practice yards beside it, as blocks (no Bukkit types,
 * unit-tested; drawn into docs/previews/ability_arena.png by ArenaPreviewTest). Built by {@link ArenaBuilder} into the
 * minigame world: the plot centred on ({@link #ORIGIN_X}, {@link #ORIGIN_Z}) is the arena's alone (ArenaPlotTest: far from
 * the 장기알까기 tables, the 서킷 tracks and the old 점프맵 plots).
 *
 * <h2>The ground (radius 58 to play in)</h2>
 * <ul>
 *   <li>the middle: a raised stone court (월대) with stairs on four sides and a pavilion (정자) on a wooden floor, red
 *       pillars, green-and-red beams and a dark tiled roof whose corners turn up; four stone lanterns</li>
 *   <li>north-east: a terraced hill (4 high) behind a stone retaining wall, stairs up from the court's side, a ruined
 *       watch tower on top</li>
 *   <li>south-west: a lotus pond with a stone bridge across it and a five-tier stone pagoda beside it (the landmark)</li>
 *   <li>north-west: a bamboo grove, dense enough to hide in, with a few clearings</li>
 *   <li>south-east: the ruins of a hall: broken walls and pillar stumps, fallen roof tiles, a jar terrace (장독대)</li>
 *   <li>cherry trees here and there, low broken walls for cover in the open, paths from the four gates to the court</li>
 *   <li>the fortress wall round it all (5 high, battlements, sections fallen to rubble), a gatehouse at each gate, an
 *       invisible barrier just outside it up to 32 blocks so nobody leaves</li>
 * </ul>
 */
public final class ArenaPlan {

    /** Bumped whenever the plan changes: the arena is built again on the next start. */
    public static final int VERSION = 1;
    /** The arena's centre in the minigame world, and its ground level. */
    public static final int ORIGIN_X = 4096, ORIGIN_Z = -4096, BASE_Y = 80;
    /** Play radius (inside the wall), the wall, the barrier, the island under it all. */
    public static final int PLAY_R = 58, WALL_IN = 59, WALL_OUT = 61, BARRIER_R = 62, ISLAND_R = 66, BARRIER_TOP = 32;
    /** The practice yards: count, their centres' distance east of the arena and their spacing; half size. */
    public static final int YARDS = 4, YARD_EAST = 140, YARD_SPACING = 48, YARD_HALF = 15;
    /** The spawn ring's radius (8 places, facing the middle). */
    public static final int SPAWN_R = 42;

    /** One block: relative to the origin (x, z) and to the ground level (y). */
    public record Block(int x, int y, int z, String data) {}

    /** A place to stand (relative, feet), facing yaw. */
    public record Spot(double x, double y, double z, float yaw) {}

    /** An area of the world (inclusive, absolute block coordinates). */
    public record Area(int minX, int maxX, int minZ, int maxZ) {
        public boolean overlaps(Area o) {
            return minX <= o.maxX && o.minX <= maxX && minZ <= o.maxZ && o.minZ <= maxZ;
        }
    }

    private final Map<Long, String> blocks = new HashMap<>();
    private final Map<Long, Integer> surface = new HashMap<>();

    private ArenaPlan() {}

    // ------------------------------------------------------------------------------------------
    // What others ask
    // ------------------------------------------------------------------------------------------

    /** The arena's plot (absolute), with a margin. */
    public static Area plot() {
        int r = ISLAND_R + 4;
        return new Area(ORIGIN_X - r, ORIGIN_X + r, ORIGIN_Z - r, ORIGIN_Z + r);
    }

    /** A practice yard's plot (absolute). */
    public static Area yardPlot(int i) {
        int cx = yardX(i), r = YARD_HALF + 3;
        return new Area(cx - r, cx + r, ORIGIN_Z - r, ORIGIN_Z + r);
    }

    public static int yardX(int i) {
        return ORIGIN_X + YARD_EAST + i * YARD_SPACING;
    }

    /** Everything the plan builds, the arena and the yards. */
    public static List<Area> plots() {
        List<Area> out = new ArrayList<>();
        out.add(plot());
        for (int i = 0; i < YARDS; i++) out.add(yardPlot(i));
        return out;
    }

    /** The arena's blocks, bottom up. */
    public static List<Block> arena() {
        ArenaPlan p = new ArenaPlan();
        p.buildArena();
        return p.list();
    }

    /** A practice yard's blocks (relative to its own centre), bottom up. */
    public static List<Block> yard() {
        ArenaPlan p = new ArenaPlan();
        p.buildYard();
        return p.list();
    }

    /** The arena's top solid block (relative y) at x, z: from a fresh plan (cached by the caller). */
    public static Map<Long, Integer> surfaceOf(boolean yard) {
        ArenaPlan p = new ArenaPlan();
        if (yard) p.buildYard();
        else p.buildArena();
        return p.surface;
    }

    public static long col(int x, int z) {
        return ((long) (x + 512) << 16) | (z + 512);
    }

    /** The 8 spawns (relative), on the ring, facing the middle, standing on the surface. */
    public static List<Spot> spawns(Map<Long, Integer> surface) {
        List<Spot> out = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8 + Math.PI / 8;
            int x = (int) Math.round(Math.cos(a) * SPAWN_R), z = (int) Math.round(Math.sin(a) * SPAWN_R);
            int y = surface.getOrDefault(col(x, z), 0) + 1;
            float yaw = (float) Math.toDegrees(Math.atan2(x, -z));   // face the middle (yaw 0 = +z)
            out.add(new Spot(x + 0.5, y, z + 0.5, yaw));
        }
        return out;
    }

    /** Where a dummy stands in a yard (relative to it), and where the player starts. */
    public static List<Spot> dummySpots() {
        return List.of(new Spot(0.5, 1, -6.5, 0), new Spot(-5.5, 1, -9.5, 0), new Spot(6.5, 1, -9.5, 0), new Spot(0.5, 1, -12.5, 0));
    }

    public static Spot yardStart() {
        return new Spot(0.5, 1, 8.5, 180);
    }

    // ------------------------------------------------------------------------------------------
    // The canvas
    // ------------------------------------------------------------------------------------------

    private static long key(int x, int y, int z) {
        return ((long) (x + 512) << 32) | ((long) (y + 512) << 16) | (z + 512);
    }

    private void set(int x, int y, int z, String data) {
        String d = data.startsWith("minecraft:") ? data : "minecraft:" + data;
        if (d.equals("minecraft:air")) blocks.remove(key(x, y, z));
        else blocks.put(key(x, y, z), d);
        if (!d.equals("minecraft:air") && !d.contains("barrier") && !d.contains("bamboo") && !d.contains("lantern") && !d.contains("petals")
                && !d.contains("short_grass") && !d.contains("fern") && !d.contains("lily_pad") && !d.contains("leaves")
                && !d.contains("water")) {
            surface.merge(col(x, z), y, Math::max);
        }
    }

    private boolean has(int x, int y, int z) {
        return blocks.containsKey(key(x, y, z));
    }

    private void box(int x0, int y0, int z0, int x1, int y1, int z1, String data) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
            for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) set(x, y, z, data);
    }

    private List<Block> list() {
        List<Block> out = new ArrayList<>();
        for (Map.Entry<Long, String> e : blocks.entrySet()) {
            long k = e.getKey();
            int x = (int) ((k >> 32) & 0xFFFF) - 512, y = (int) ((k >> 16) & 0xFFFF) - 512, z = (int) (k & 0xFFFF) - 512;
            out.add(new Block(x, y, z, e.getValue()));
        }
        out.sort(Comparator.comparingInt(Block::y).thenComparingInt(Block::x).thenComparingInt(Block::z));
        return out;
    }

    /** A steady pseudo-random number 0..1 for a spot (the same every build). */
    static double rnd(int x, int z, int salt) {
        long h = x * 73856093L ^ z * 19349663L ^ salt * 83492791L;
        h ^= (h >>> 13);
        h *= 0x5bd1e995L;
        h ^= (h >>> 15);
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    private static String pick(int x, int z, int salt, String... options) {
        return options[(int) (rnd(x, z, salt) * options.length) % options.length];
    }

    private static double dist(double x, double z, double cx, double cz) {
        return Math.hypot(x - cx, z - cz);
    }

    // ------------------------------------------------------------------------------------------
    // The arena
    // ------------------------------------------------------------------------------------------

    static final int HILL_X = 30, HILL_Z = -28, HILL_R = 13, HILL_H = 4;
    static final int POND_X = -27, POND_Z = 27, POND_R = 10;
    static final int GROVE_X = -29, GROVE_Z = -27, GROVE_R = 15;
    static final int RUIN_X = 29, RUIN_Z = 28;
    static final int COURT = 9;

    /** The ground height (relative) before anything stands on it. */
    static int ground(int x, int z) {
        double dh = dist(x, z, HILL_X, HILL_Z);
        if (dh <= HILL_R) return HILL_H;
        if (dh <= HILL_R + 2) return 1;
        double n = Math.sin(x * 0.11) * Math.cos(z * 0.09) + Math.sin((x + z) * 0.05) * 0.6;
        if (Math.abs(x) <= COURT + 4 && Math.abs(z) <= COURT + 4) return 0;
        if (dist(x, z, POND_X, POND_Z) <= POND_R + 3) return 0;
        return n > 0.9 ? 1 : 0;
    }

    private boolean pond(int x, int z) {
        // a rounded pond with a little bay
        return dist(x, z, POND_X, POND_Z) <= POND_R || dist(x, z, POND_X + 7, POND_Z - 6) <= 4.5;
    }

    private boolean path(int x, int z) {
        double d = Math.hypot(x, z);
        if (d < COURT + 1 || d > PLAY_R) return false;
        return Math.abs(x) <= 1 || Math.abs(z) <= 1;
    }

    private void buildArena() {
        // 1. the island and its ground
        for (int x = -ISLAND_R; x <= ISLAND_R; x++) {
            for (int z = -ISLAND_R; z <= ISLAND_R; z++) {
                double d = Math.hypot(x, z);
                if (d > ISLAND_R) continue;
                int h = ground(x, z);
                int depth = 3 + (int) Math.round((ISLAND_R - d) * 0.35 + rnd(x, z, 1) * 2);
                for (int y = -depth; y < h; y++) set(x, y, z, y < -2 ? pick(x, z + y, 2, "stone", "stone", "andesite", "tuff") : "dirt");
                String top;
                if (d > WALL_OUT) top = pick(x, z, 3, "grass_block", "coarse_dirt", "moss_block");
                else if (path(x, z)) top = pick(x, z, 4, "dirt_path", "dirt_path", "gravel", "coarse_dirt");
                else if (dist(x, z, GROVE_X, GROVE_Z) <= GROVE_R) top = pick(x, z, 5, "podzol", "coarse_dirt", "moss_block", "grass_block");
                else if (dist(x, z, RUIN_X, RUIN_Z) <= 13) top = pick(x, z, 6, "coarse_dirt", "gravel", "grass_block", "cobblestone", "mossy_cobblestone");
                else top = rnd(x, z, 7) < 0.1 ? "coarse_dirt" : rnd(x, z, 8) < 0.06 ? "moss_block" : "grass_block";
                set(x, h, z, top);
                if (top.equals("grass_block") && d < PLAY_R) {
                    double r = rnd(x, z, 9);
                    if (r < 0.16) set(x, h + 1, z, "short_grass");
                    else if (r < 0.19) set(x, h + 1, z, "fern");
                    else if (r < 0.23) set(x, h + 1, z, "pink_petals[facing=" + pick(x, z, 10, "north", "east", "south", "west") + ",flower_amount="
                            + (1 + (int) (rnd(x, z, 11) * 4)) + "]");
                }
            }
        }
        court();
        pavilion(0, 2, 0);
        hill();
        pondAndPagoda();
        grove();
        ruins();
        cover();
        for (int[] t : new int[][]{{-14, 6}, {16, -9}, {-8, -40}, {40, 6}, {6, 44}, {-44, -4}, {-38, 38}, {38, -40}}) cherry(t[0], t[1]);
        wall();
    }

    /** The raised court in the middle: paving, a rim, stairs on four sides, lanterns at the corners. */
    private void court() {
        for (int x = -COURT; x <= COURT; x++)
            for (int z = -COURT; z <= COURT; z++) {
                boolean rim = Math.abs(x) == COURT || Math.abs(z) == COURT;
                set(x, 1, z, rim ? "stone_bricks" : pick(x, z, 12, "smooth_stone", "polished_andesite", "andesite", "smooth_stone", "stone"));
                set(x, 0, z, "stone");
            }
        for (int k = -2; k <= 2; k++) {
            set(k, 1, -COURT - 1, "stone_brick_stairs[facing=south,half=bottom,shape=straight]");
            set(k, 1, COURT + 1, "stone_brick_stairs[facing=north,half=bottom,shape=straight]");
            set(-COURT - 1, 1, k, "stone_brick_stairs[facing=east,half=bottom,shape=straight]");
            set(COURT + 1, 1, k, "stone_brick_stairs[facing=west,half=bottom,shape=straight]");
        }
        for (int[] c : new int[][]{{-COURT + 1, -COURT + 1}, {COURT - 1, -COURT + 1}, {-COURT + 1, COURT - 1}, {COURT - 1, COURT - 1}}) lantern(c[0], 2, c[1]);
    }

    /** A stone lantern (석등) standing on y. */
    private void lantern(int x, int y, int z) {
        set(x, y, z, "polished_andesite");
        set(x, y + 1, z, "andesite_wall[up=true]");
        set(x, y + 2, z, "lantern[hanging=false]");
        set(x, y + 3, z, "stone_brick_slab[type=bottom]");
    }

    /** The pavilion: a wooden floor on y, red pillars, coloured beams, a tiled roof with turned-up corners. */
    private void pavilion(int cx, int y, int cz) {
        int h = 3;
        for (int x = -h - 1; x <= h + 1; x++) for (int z = -h - 1; z <= h + 1; z++) set(cx + x, y, cz + z, "spruce_planks");
        for (int x = -h - 1; x <= h + 1; x++) for (int z = -h - 1; z <= h + 1; z++) if (Math.abs(x) == h + 1 || Math.abs(z) == h + 1)
            set(cx + x, y, cz + z, "stripped_spruce_wood[axis=y]");
        int top = y + 4;
        for (int[] p : new int[][]{{-h, -h}, {h, -h}, {-h, h}, {h, h}, {0, -h}, {0, h}, {-h, 0}, {h, 0}}) {
            for (int k = y + 1; k <= top; k++) set(cx + p[0], k, cz + p[1], "stripped_mangrove_log[axis=y]");
        }
        // the beams: green inside, red outside
        for (int x = -h; x <= h; x++) for (int z = -h; z <= h; z++) {
            if (Math.abs(x) != h && Math.abs(z) != h) continue;
            set(cx + x, top + 1, cz + z, (x + z) % 2 == 0 ? "dark_oak_planks" : "warped_planks");
        }
        roof(cx, top + 2, cz, h + 2);
    }

    /** A hipped tiled roof from y up, its eave half size s, its corners turned up. */
    private void roof(int cx, int y, int cz, int s) {
        int layer = 0;
        for (int r = s; r >= 1; r--, layer++) {
            int yy = y + layer;
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                boolean edge = Math.abs(x) == r || Math.abs(z) == r;
                if (!edge) {
                    if (r == 1 || layer == s - 1) set(cx + x, yy, cz + z, "deepslate_tiles");
                    continue;
                }
                boolean corner = Math.abs(x) == r && Math.abs(z) == r;
                String facing = Math.abs(x) == r && !corner ? (x > 0 ? "west" : "east") : (z > 0 ? "north" : "south");
                if (corner) {
                    set(cx + x, yy, cz + z, "deepslate_tile_slab[type=bottom]");
                    if (layer == 0) set(cx + x, yy + 1, cz + z, "deepslate_tile_wall[up=true]");
                } else {
                    set(cx + x, yy, cz + z, "deepslate_tile_stairs[facing=" + facing + ",half=bottom,shape=straight]");
                }
            }
            // under the eaves, so the roof reads as a solid shell from below
            if (layer == 0) for (int x = -r + 1; x <= r - 1; x++) for (int z = -r + 1; z <= r - 1; z++)
                if (Math.abs(x) == r - 1 || Math.abs(z) == r - 1) set(cx + x, yy, cz + z, "dark_oak_slab[type=top]");
        }
        for (int x = -1; x <= 1; x++) set(cx + x, y + s, cz, "deepslate_tile_slab[type=bottom]");
    }

    /** The terraced hill: a retaining wall round it, stairs up from the south-west, a ruined watch tower on top. */
    private void hill() {
        for (int x = HILL_X - HILL_R - 1; x <= HILL_X + HILL_R + 1; x++)
            for (int z = HILL_Z - HILL_R - 1; z <= HILL_Z + HILL_R + 1; z++) {
                double d = dist(x, z, HILL_X, HILL_Z);
                if (d > HILL_R + 0.5 || d < HILL_R - 0.7) continue;
                for (int y = 1; y <= HILL_H; y++) set(x, y, z, pick(x, z + y, 13, "stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks", "stone_bricks"));
                if (rnd(x, z, 14) < 0.5) set(x, HILL_H + 1, z, "mossy_stone_brick_wall[up=true]");
            }
        // stairs from the court's side (south-west of the hill)
        double a = Math.atan2(-HILL_Z, -HILL_X);
        for (int step = 0; step < HILL_H + 2; step++) {
            double r = HILL_R + 1 - step;
            for (int w = -2; w <= 2; w++) {
                int x = (int) Math.round(HILL_X + Math.cos(a) * r - Math.sin(a) * w), z = (int) Math.round(HILL_Z + Math.sin(a) * r + Math.cos(a) * w);
                int y = Math.min(step + 1, HILL_H);
                for (int k = 1; k < y; k++) set(x, k, z, "stone_bricks");
                set(x, y, z, "stone_bricks");
                for (int k = y + 1; k <= HILL_H + 2; k++) set(x, k, z, "air");
            }
        }
        // the watch tower: a stone base, a broken upper floor, posts
        int tx = HILL_X + 3, tz = HILL_Z - 3;
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            boolean edge = Math.abs(x) == 3 || Math.abs(z) == 3;
            if (edge) {
                int hh = 3 + (int) (rnd(x, z, 15) * 3);
                if (x == 0 && z == 3) continue;            // the door
                for (int y = HILL_H + 1; y <= HILL_H + hh; y++) set(tx + x, y, tz + z, pick(x, y, 16, "stone_bricks", "cracked_stone_bricks", "mossy_stone_bricks"));
            }
        }
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (rnd(x, z, 17) < 0.7) set(tx + x, HILL_H + 5, tz + z, "spruce_slab[type=bottom]");
        for (int y = HILL_H + 1; y <= HILL_H + 5; y++) set(tx - 2, y, tz + 2, "spruce_planks");
        for (int k = 0; k < 4; k++) set(tx - 1 - (k == 3 ? 0 : 0), HILL_H + 1 + k, tz + 1 - k + 3 - 3, "air");
        // inside stairs up to the broken floor
        set(tx - 1, HILL_H + 1, tz + 2, "spruce_stairs[facing=north,half=bottom,shape=straight]");
        set(tx - 1, HILL_H + 2, tz + 1, "spruce_stairs[facing=north,half=bottom,shape=straight]");
        set(tx - 1, HILL_H + 3, tz, "spruce_stairs[facing=north,half=bottom,shape=straight]");
        set(tx - 1, HILL_H + 4, tz - 1, "spruce_stairs[facing=north,half=bottom,shape=straight]");
        lantern(HILL_X - 6, HILL_H + 1, HILL_Z + 4);
    }

    /** The lotus pond, its stone rim, the bridge across it and the pagoda beside it. */
    private void pondAndPagoda() {
        for (int x = POND_X - POND_R - 2; x <= POND_X + POND_R + 12; x++)
            for (int z = POND_Z - POND_R - 12; z <= POND_Z + POND_R + 2; z++) {
                if (!pond(x, z)) {
                    boolean rim = pond(x + 1, z) || pond(x - 1, z) || pond(x, z + 1) || pond(x, z - 1);
                    if (rim) {
                        set(x, 0, z, pick(x, z, 18, "mossy_cobblestone", "cobblestone", "mossy_stone_bricks", "moss_block"));
                        set(x, 1, z, "air");
                    }
                    continue;
                }
                double d = dist(x, z, POND_X, POND_Z);
                int depth = d < POND_R - 4 ? 3 : 2;
                for (int y = -depth; y <= 1; y++) set(x, y, z, "air");
                set(x, -depth - 1, z, pick(x, z, 19, "mud", "clay", "gravel"));
                for (int y = -depth; y <= 0; y++) set(x, y, z, "water[level=0]");
                if (rnd(x, z, 20) < 0.12) set(x, 1, z, "lily_pad");
            }
        // the bridge: a low stone arch along x through the pond's middle
        for (int x = POND_X - POND_R - 1; x <= POND_X + POND_R + 1; x++) {
            int off = Math.abs(x - POND_X);
            int y = off <= 3 ? 2 : off <= 7 ? 1 : 0;
            for (int w = -1; w <= 1; w++) {
                set(x, y, POND_Z + w, "stone_bricks");
                for (int k = y + 1; k <= y + 3; k++) set(x, k, POND_Z + w, "air");
            }
            set(x, y + 1, POND_Z - 2, "stone_brick_wall[up=true]");
            set(x, y + 1, POND_Z + 2, "stone_brick_wall[up=true]");
            set(x, y, POND_Z - 2, "stone_bricks");
            set(x, y, POND_Z + 2, "stone_bricks");
            for (int k = Math.max(-3, y - 4); k < y; k++) if (off > 8 || k >= 0) set(x, k, POND_Z, k < 0 ? "stone_bricks" : has(x, k, POND_Z) ? "stone_bricks" : "air");
        }
        // the pagoda: five tiers on the pond's east bank
        int px = POND_X + 15, pz = POND_Z + 7;
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) set(px + x, 1, pz + z, "stone_bricks");
        int y = 2;
        for (int tier = 0; tier < 5; tier++) {
            int body = tier < 2 ? 1 : tier < 4 ? 1 : 0;
            int hh = tier == 0 ? 3 : 2;
            for (int k = 0; k < hh; k++) for (int x = -body - 1 + (tier >= 4 ? 1 : 0); x <= body + 1 - (tier >= 4 ? 1 : 0); x++)
                for (int z = -body - 1 + (tier >= 4 ? 1 : 0); z <= body + 1 - (tier >= 4 ? 1 : 0); z++)
                    set(px + x, y + k, pz + z, Math.abs(x) == body + 1 && Math.abs(z) == body + 1 ? "polished_andesite" : "smooth_stone");
            y += hh;
            int cap = tier < 3 ? 3 : 2;
            for (int x = -cap; x <= cap; x++) for (int z = -cap; z <= cap; z++) set(px + x, y, pz + z, "smooth_stone_slab[type=bottom]");
            for (int[] c : new int[][]{{-cap, -cap}, {cap, -cap}, {-cap, cap}, {cap, cap}}) set(px + c[0], y, pz + c[1], "stone_brick_slab[type=top]");
            y++;
        }
        set(px, y, pz, "andesite_wall[up=true]");
        set(px, y + 1, pz, "andesite_wall[up=true]");
        set(px, y + 2, pz, "lightning_rod[facing=up]");
    }

    /** The bamboo grove: dense stalks with clearings, a few fallen ones. */
    private void grove() {
        for (int x = GROVE_X - GROVE_R; x <= GROVE_X + GROVE_R; x++)
            for (int z = GROVE_Z - GROVE_R; z <= GROVE_Z + GROVE_R; z++) {
                double d = dist(x, z, GROVE_X, GROVE_Z);
                if (d > GROVE_R || path(x, z) || Math.hypot(x, z) > PLAY_R - 2) continue;
                if (dist(x, z, GROVE_X + 3, GROVE_Z + 2) < 3.5 || dist(x, z, GROVE_X - 6, GROVE_Z - 5) < 2.5) continue;   // clearings
                double density = d > GROVE_R - 2 ? 0.12 : 0.34;
                if (rnd(x, z, 21) >= density) continue;
                int g = ground(x, z);
                int hh = 6 + (int) (rnd(x, z, 22) * 6);
                for (int k = 1; k <= hh; k++) {
                    String leaves = k >= hh - 1 ? "large" : k >= hh - 3 ? "small" : "none";
                    set(x, g + k, z, "bamboo[age=1,leaves=" + leaves + ",stage=0]");
                }
            }
    }

    /** The ruined hall: broken walls, pillar stumps, fallen roof tiles, a jar terrace. */
    private void ruins() {
        int cx = RUIN_X, cz = RUIN_Z, hx = 7, hz = 5;
        for (int x = -hx; x <= hx; x++) for (int z = -hz; z <= hz; z++) {
            boolean edge = Math.abs(x) == hx || Math.abs(z) == hz;
            set(cx + x, 0, cz + z, pick(x, z, 23, "stone_bricks", "cracked_stone_bricks", "mossy_stone_bricks", "gravel"));
            if (!edge) continue;
            double r = rnd(x, z, 24);
            int hh = r < 0.25 ? 0 : r < 0.55 ? 1 : r < 0.8 ? 2 : 3;
            if ((x == 0 && Math.abs(z) == hz) || (z == 0 && Math.abs(x) == hx)) hh = 0;   // doorways
            for (int y = 1; y <= hh; y++) set(cx + x, y, cz + z, pick(x, z + y, 25, "stone_bricks", "cracked_stone_bricks", "mossy_stone_bricks", "cobblestone"));
        }
        for (int[] p : new int[][]{{-4, -2}, {0, -2}, {4, -2}, {-4, 2}, {0, 2}, {4, 2}}) {
            int hh = 1 + (int) (rnd(p[0], p[1], 26) * 4);
            for (int y = 1; y <= hh; y++) set(cx + p[0], y, cz + p[1], "stripped_mangrove_log[axis=y]");
        }
        // a slab of fallen roof leaning on the east wall
        for (int z = -3; z <= 1; z++) {
            set(cx + hx - 1, 1, cz + z, "deepslate_tile_stairs[facing=west,half=bottom,shape=straight]");
            set(cx + hx - 2, 1, cz + z, "deepslate_tile_slab[type=bottom]");
        }
        // the jar terrace south of the hall
        for (int x = -3; x <= 3; x++) for (int z = 7; z <= 9; z++) set(cx + x, 1, cz + z, "stone_brick_slab[type=bottom]");
        for (int x = -3; x <= 3; x += 2) for (int z = 7; z <= 9; z += 2) set(cx + x, 2, cz + z, "decorated_pot[facing=" + pick(x, z, 27, "north", "south", "east", "west") + "]");
        set(cx - 2, 2, cz + 8, "decorated_pot[facing=north]");
        set(cx + 2, 2, cz + 8, "decorated_pot[facing=south]");
    }

    /** Low broken walls and stacks in the open, so no long line of sight is ever free. */
    private void cover() {
        int[][] walls = {{-18, -6, 1, 0, 5}, {18, 8, 1, 0, 4}, {-6, 20, 0, 1, 5}, {8, -20, 0, 1, 5}, {-36, 12, 1, 0, 4}, {36, -8, 0, 1, 4},
                {14, 38, 1, 0, 5}, {-12, -38, 1, 0, 5}, {-46, 22, 0, 1, 4}, {46, 20, 0, 1, 5}, {22, -44, 1, 0, 4}, {-24, 46, 1, 0, 4}};
        for (int[] w : walls) {
            for (int i = 0; i < w[4]; i++) {
                int x = w[0] + w[2] * i, z = w[1] + w[3] * i;
                int g = ground(x, z);
                int hh = 1 + (rnd(x, z, 28) < 0.6 ? 1 : 0);
                for (int y = 1; y <= hh; y++) set(x, g + y, z, pick(x, z + y, 29, "stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks"));
            }
        }
        int[][] stacks = {{-20, 18}, {22, -14}, {-34, -2}, {2, 30}, {32, 10}, {-2, -28}};
        for (int[] s : stacks) {
            int g = ground(s[0], s[1]);
            set(s[0], g + 1, s[1], "hay_block[axis=y]");
            set(s[0] + 1, g + 1, s[1], "barrel[facing=up,open=false]");
            set(s[0], g + 2, s[1], "hay_block[axis=x]");
            set(s[0], g + 1, s[1] + 1, "spruce_planks");
        }
        for (int[] l : new int[][]{{-4, -30}, {4, 30}, {-30, 4}, {30, -4}, {-4, 30}, {4, -30}}) lantern(l[0], ground(l[0], l[1]) + 1, l[1]);
    }

    /** A cherry tree on the ground at x, z. */
    private void cherry(int x, int z) {
        int g = ground(x, z);
        int hh = 5 + (int) (rnd(x, z, 30) * 2);
        for (int y = 1; y <= hh; y++) set(x, g + y, z, "cherry_log[axis=y]");
        int bx = rnd(x, z, 31) < 0.5 ? 1 : -1;
        set(x + bx, g + hh - 1, z, "cherry_log[axis=x]");
        set(x + 2 * bx, g + hh, z, "cherry_log[axis=y]");
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = -1; dy <= 2; dy++) {
            double d = Math.sqrt(dx * dx + dz * dz + dy * dy * 2.2);
            if (d > 3.2 || rnd(x + dx, z + dz, 32 + dy) < 0.12) continue;
            if (!has(x + dx, g + hh + dy, z + dz)) set(x + dx, g + hh + dy, z + dz, "cherry_leaves[distance=1,persistent=true,waterlogged=false]");
        }
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            if (dx * dx + dz * dz > 9 || rnd(x + dx, z + dz, 33) < 0.45) continue;
            int gy = ground(x + dx, z + dz);
            if (!has(x + dx, gy + 1, z + dz)) set(x + dx, gy + 1, z + dz, "pink_petals[facing=north,flower_amount=" + (1 + (int) (rnd(dx, dz, 34) * 4)) + "]");
        }
    }

    /** The fortress wall, its fallen sections, the four gatehouses and the barrier outside. */
    private void wall() {
        for (int x = -BARRIER_R - 1; x <= BARRIER_R + 1; x++)
            for (int z = -BARRIER_R - 1; z <= BARRIER_R + 1; z++) {
                double d = Math.hypot(x, z);
                if (d >= WALL_IN - 0.5 && d < WALL_OUT + 0.5) {
                    double ang = Math.toDegrees(Math.atan2(z, x));
                    ang = (ang + 360) % 360;
                    boolean gate = false;
                    for (int g = 0; g < 360; g += 90) if (Math.abs(((ang - g + 540) % 360) - 180) < 3.2) gate = true;
                    boolean fallen = (ang > 30 && ang < 46) || (ang > 200 && ang < 214) || (ang > 118 && ang < 128) || (ang > 300 && ang < 309);
                    int hh = gate ? 0 : fallen ? (int) (rnd(x, z, 35) * 3) : 5;
                    for (int y = 1; y <= hh; y++) set(x, y, z, pick(x, z + y, 36, "stone_bricks", "stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks"));
                    if (fallen && rnd(x, z, 37) < 0.4) set(x, hh + 1, z, pick(x, z, 38, "cobblestone", "mossy_cobblestone", "stone_brick_slab[type=bottom]"));
                    if (!gate && !fallen && d >= WALL_OUT - 0.6 && ((x + z) & 1) == 0) set(x, 6, z, "stone_brick_wall[up=true]");
                    if (!gate && !fallen && d < WALL_OUT - 0.6 && d >= WALL_IN + 0.4) set(x, 5, z, "stone_brick_slab[type=top]");
                }
                if (d >= BARRIER_R - 0.5 && d < BARRIER_R + 0.6) for (int y = 1; y <= BARRIER_TOP; y++) set(x, y, z, "barrier");
            }
        for (int g = 0; g < 4; g++) gatehouse(g);
    }

    /** A gatehouse over a gate (0 east, 1 south, 2 west, 3 north): two stone piers, a closed wooden door, a small roof. */
    private void gatehouse(int g) {
        int dx = g == 0 ? 1 : g == 2 ? -1 : 0, dz = g == 1 ? 1 : g == 3 ? -1 : 0;
        int sx = -dz, sz = dx;   // along the wall
        int r = (WALL_IN + WALL_OUT) / 2;
        int cx = dx * r, cz = dz * r;
        for (int s = -4; s <= 4; s++) for (int t = -2; t <= 2; t++) {
            int x = cx + sx * s + dx * t, z = cz + sz * s + dz * t;
            boolean pier = Math.abs(s) >= 3;
            for (int y = 1; y <= 5; y++) set(x, y, z, pier ? "stone_bricks" : "air");
            if (!pier && t == 1) for (int y = 1; y <= 4; y++) set(x, y, z, "spruce_planks");
            if (!pier && t == 0) set(x, 0, z, "stone_bricks");
            set(x, 6, z, Math.abs(s) == 4 || Math.abs(t) == 2 ? "dark_oak_planks" : "stripped_mangrove_wood[axis=y]");
        }
        // a little roof: two tiers of tiles over the gate
        for (int s = -5; s <= 5; s++) for (int t = -3; t <= 3; t++) {
            int x = cx + sx * s + dx * t, z = cz + sz * s + dz * t;
            boolean edge = Math.abs(t) == 3 || Math.abs(s) == 5;
            set(x, 7, z, edge ? "deepslate_tile_slab[type=bottom]" : "deepslate_tiles");
            if (Math.abs(t) <= 1 && Math.abs(s) <= 4) set(x, 8, z, Math.abs(t) == 1 ? "deepslate_tile_slab[type=bottom]" : "deepslate_tiles");
        }
        for (int s : new int[]{-5, 5}) for (int t : new int[]{-3, 3}) set(cx + sx * s + dx * t, 8, cz + sz * s + dz * t, "deepslate_tile_wall[up=true]");
    }

    // ------------------------------------------------------------------------------------------
    // A practice yard
    // ------------------------------------------------------------------------------------------

    private void buildYard() {
        int h = YARD_HALF;
        for (int x = -h - 2; x <= h + 2; x++) for (int z = -h - 2; z <= h + 2; z++) {
            for (int y = -3; y < 0; y++) set(x, y, z, "stone");
            boolean in = Math.abs(x) <= h && Math.abs(z) <= h;
            set(x, 0, z, in ? pick(x, z, 40, "smooth_stone", "polished_andesite", "stone", "smooth_stone") : "grass_block");
            if (Math.abs(x) == h + 1 || Math.abs(z) == h + 1) {
                for (int y = 1; y <= 2; y++) set(x, y, z, pick(x, z + y, 41, "stone_bricks", "mossy_stone_bricks"));
                set(x, 3, z, ((x + z) & 1) == 0 ? "stone_brick_wall[up=true]" : "air");
            }
            if (Math.abs(x) == h + 2 || Math.abs(z) == h + 2) for (int y = 1; y <= 16; y++) set(x, y, z, "barrier");
        }
        for (int[] c : new int[][]{{-h + 1, -h + 1}, {h - 1, -h + 1}, {-h + 1, h - 1}, {h - 1, h - 1}}) lantern(c[0], 1, c[1]);
        // a low wall and a step to practise around
        for (int x = -9; x <= -5; x++) {
            set(x, 1, 2, "stone_bricks");
            set(x, 2, 2, x == -7 ? "air" : "stone_bricks");
        }
        for (int x = 5; x <= 9; x++) for (int z = 0; z <= 3; z++) set(x, 1, z, "stone_bricks");
        set(7, 2, 1, "stone_brick_slab[type=bottom]");
    }
}
