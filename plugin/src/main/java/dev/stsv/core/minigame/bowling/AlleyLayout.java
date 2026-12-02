package dev.stsv.core.minigame.bowling;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The 볼링장: one hall in the minigame world with the lanes side by side, and where everything in it is. No Bukkit
 * types (block data as strings).
 *
 * <pre>
 *   across (x, a lane every {@link #PITCH} blocks):   divider (2: the ball return) · gutter · lane (5) · gutter
 *   along (z, away from the bowler):   back wall · seats (3) · approach (6) · foul line · lane (24, the last
 *                                      blocks the pin deck) · pit (2) · wall
 * </pre>
 * A lane's own coordinates are {@link Lane}'s: x across from the bowler's left, z down the lane from the foul line.
 * In the world the bowler looks north: lane x runs east (world +x), lane z runs north (world −z). Block coordinates
 * here ({@link Block}) are the hall's: bx east from the first lane's left edge, bz down the lanes from the foul line,
 * by up from the lane's floor block (its top is the surface the ball rolls on).
 *
 * <p>Nobody walks onto a lane: a wall of barriers stands on the foul line from side to side.</p>
 */
public final class AlleyLayout {

    /** Bump when the build changes: the hall is built again on the next start. */
    public static final int VERSION = 1;
    /** Where the hall stands: far from 장기알까기 (x −8188.., z −8189), the 서킷 tracks (z near 0) and 능력자 대전 (x 4096, z −4096). */
    public static final int ORIGIN_X = -8160, ORIGIN_Z = -4096, BASE_Y = 100;
    public static final int MAX_LANES = 8;
    /** blocks from one lane to the next */
    public static final int PITCH = 9;
    public static final int APPROACH = 6, SEATS = 3, LANE = (int) Lane.LENGTH, PIT = 2;
    /** the hall's inside height (blocks above the floor block), and where the dark wall over the pins begins */
    public static final int HEIGHT = 8, MASK_FROM = 3;
    /** the first row of blocks of the pin deck */
    public static final int DECK_FROM = 19;

    static final String LANE_WOOD = "minecraft:birch_planks";
    static final String DECK_WOOD = "minecraft:stripped_birch_wood[axis=z]";
    static final String APPROACH_WOOD = "minecraft:stripped_oak_wood[axis=z]";
    static final String SEAT_FLOOR = "minecraft:spruce_planks";
    static final String GUTTER = "minecraft:polished_blackstone_slab[type=bottom]";
    static final String DIVIDER = "minecraft:dark_oak_planks";
    static final String DIVIDER_TOP = "minecraft:dark_oak_slab[type=bottom]";
    static final String FOUNDATION = "minecraft:stripped_dark_oak_wood[axis=y]";
    static final String PIT_FLOOR = "minecraft:black_concrete";
    static final String MASK = "minecraft:black_concrete";
    static final String CURTAIN = "minecraft:black_wool";
    static final String WALL_LOW = "minecraft:dark_oak_planks";
    static final String WALL_STRIPE = "minecraft:red_terracotta";
    static final String WALL = "minecraft:white_terracotta";
    static final String CEILING = "minecraft:spruce_planks";
    static final String LIGHT = "minecraft:ochre_froglight[axis=y]";
    static final String LANTERN = "minecraft:lantern[hanging=true]";
    static final String BENCH = "minecraft:spruce_stairs[facing=south,half=bottom,shape=straight]";
    static final String BARRIER = "minecraft:barrier";
    static final String[] MATS = {"minecraft:red_carpet", "minecraft:blue_carpet", "minecraft:green_carpet", "minecraft:purple_carpet"};

    /** One block: hall coordinates (see the class), its data. */
    public record Block(int x, int y, int z, String data) {}

    /** A rectangle of the world, in blocks (inclusive). */
    public record Area(int minX, int maxX, int minZ, int maxZ) {
        public boolean overlaps(Area o) {
            return minX <= o.maxX && maxX >= o.minX && minZ <= o.maxZ && maxZ >= o.minZ;
        }
    }

    private final int originX, baseY, originZ, lanes;

    public AlleyLayout(int lanes) {
        this(ORIGIN_X, BASE_Y, ORIGIN_Z, lanes);
    }

    public AlleyLayout(int originX, int baseY, int originZ, int lanes) {
        this.originX = originX;
        this.baseY = baseY;
        this.originZ = originZ;
        this.lanes = Math.clamp(lanes, 1, MAX_LANES);
    }

    public int lanes() {
        return lanes;
    }

    public int baseY() {
        return baseY;
    }

    // ------------------------------------------------------------------------------------------
    // The hall's bounds (hall block coordinates, inclusive)
    // ------------------------------------------------------------------------------------------

    public int minBx() {
        return -4;
    }

    public int maxBx() {
        return lanes * PITCH - 1;
    }

    public int minBz() {
        return -APPROACH - SEATS - 1;
    }

    public int maxBz() {
        return LANE + PIT;
    }

    /** The world y the balls roll on and the bowlers stand on. */
    public double surface() {
        return baseY + 1;
    }

    /** The world y of the gutters' floor. */
    public double gutterFloor() {
        return baseY + 0.5;
    }

    public int blockX(int bx) {
        return originX + bx;
    }

    public int blockZ(int bz) {
        return originZ - 1 - bz;
    }

    /** The world x of lane x on this lane. */
    public double worldX(int lane, double x) {
        return originX + lane * PITCH + x;
    }

    /** The world z of lane z. */
    public double worldZ(double z) {
        return originZ - z;
    }

    public double laneX(int lane, double worldX) {
        return worldX - originX - lane * PITCH;
    }

    public double laneZ(double worldZ) {
        return originZ - worldZ;
    }

    /** The yaw of someone looking straight down the lanes (north). */
    public static final float DOWN_LANE_YAW = 180f;

    /** The aim (radians off straight, + = right) of a bowler looking this way. */
    public static double aim(float yaw) {
        double d = ((yaw - DOWN_LANE_YAW) % 360 + 540) % 360 - 180;
        return Math.toRadians(d);
    }

    /** The yaw of a bowler aiming this way. */
    public static float yaw(double aim) {
        return (float) (DOWN_LANE_YAW + Math.toDegrees(aim));
    }

    /** The whole hall in the world (with its walls). */
    public Area area() {
        return new Area(blockX(minBx()), blockX(maxBx()), blockZ(maxBz()), blockZ(minBz()));
    }

    /** The chunks the hall covers: {cx, cz}. */
    public List<int[]> chunks() {
        Area a = area();
        List<int[]> out = new ArrayList<>();
        for (int cx = Math.floorDiv(a.minX(), 16); cx <= Math.floorDiv(a.maxX(), 16); cx++)
            for (int cz = Math.floorDiv(a.minZ(), 16); cz <= Math.floorDiv(a.maxZ(), 16); cz++) out.add(new int[]{cx, cz});
        return out;
    }

    /** The chunks one lane's game needs loaded (its strip of the hall). */
    public List<int[]> chunks(int lane) {
        List<int[]> out = new ArrayList<>();
        int x0 = blockX(lane * PITCH - 4), x1 = blockX(lane * PITCH + 7);
        Area a = area();
        for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++)
            for (int cz = Math.floorDiv(a.minZ(), 16); cz <= Math.floorDiv(a.maxZ(), 16); cz++) out.add(new int[]{cx, cz});
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Where bowlers stand
    // ------------------------------------------------------------------------------------------

    /** May a bowler of this lane stand at lane (x, z)? Their approach and the seats behind it. */
    public static boolean walkable(double x, double z) {
        return x >= -0.7 && x <= Lane.WIDTH + 0.7 && z <= -0.3 && z >= -APPROACH - SEATS + 0.3;
    }

    /** Where bowler k (0..3) of a lane starts: lane x, lane z. The one whose turn it is steps up to the middle. */
    public static double[] start(int k) {
        return new double[]{0.7 + 1.2 * k, -APPROACH + 0.5};
    }

    /** Where the bowler whose turn it is first stands: the middle of the approach, a step behind the foul line. */
    public static double[] mark() {
        return new double[]{Lane.WIDTH / 2, -1.5};
    }

    /** Where the ball return stands beside a lane's approach: lane x, lane z of the middle of its base. */
    public static double[] rack() {
        return new double[]{-2.0, -3.0};
    }

    // ------------------------------------------------------------------------------------------
    // The blocks
    // ------------------------------------------------------------------------------------------

    /** What column bx is across the hall: 'l' a lane, 'g' a gutter, 'd' a divider, 'w' a side wall. */
    char column(int bx) {
        if (bx <= minBx() || bx >= maxBx()) return 'w';
        int m = Math.floorMod(bx + 3, PITCH);       // 0, 1 the divider · 2 a gutter · 3..7 the lane · 8 a gutter
        if (bx >= lanes * PITCH - 3) return 'd';
        return m < 2 ? 'd' : m == 2 || m == 8 ? 'g' : 'l';
    }

    /** Every block of the hall, bottom up. */
    public List<Block> blocks() {
        Map<Long, Block> map = new LinkedHashMap<>();
        int x0 = minBx(), x1 = maxBx(), z0 = minBz(), z1 = maxBz(), top = HEIGHT + 1;
        for (int bx = x0; bx <= x1; bx++) {
            for (int bz = z0; bz <= z1; bz++) {
                char col = column(bx);
                boolean wall = col == 'w' || bz == z0 || bz == z1;
                put(map, bx, -1, bz, bz >= LANE && !wall ? PIT_FLOOR : FOUNDATION);
                put(map, bx, top, bz, CEILING);
                if (wall) {
                    // the far wall is a dark curtain; the others wood below, a red stripe, pale above
                    for (int y = 0; y < top; y++) put(map, bx, y, bz, bz == z1 ? CURTAIN : y <= 2 ? WALL_LOW : y == 3 ? WALL_STRIPE : WALL);
                    continue;
                }
                if (bz < -APPROACH) put(map, bx, 0, bz, SEAT_FLOOR);
                else if (bz < 0) put(map, bx, 0, bz, APPROACH_WOOD);
                else if (bz < LANE) {
                    switch (col) {
                        case 'l' -> put(map, bx, 0, bz, bz >= DECK_FROM ? DECK_WOOD : LANE_WOOD);
                        case 'g' -> put(map, bx, 0, bz, GUTTER);
                        default -> {
                            put(map, bx, 0, bz, DIVIDER);
                            // a low kerb between the lanes, a wall beside the pin decks
                            if (bz >= DECK_FROM) {
                                put(map, bx, 1, bz, DIVIDER);
                                put(map, bx, 2, bz, DIVIDER_TOP);
                            } else put(map, bx, 1, bz, DIVIDER_TOP);
                        }
                    }
                } else {
                    // the pit: open under the dark wall that hides the machines
                    for (int y = MASK_FROM; y < top; y++) put(map, bx, y, bz, MASK);
                }
                // lights: warm lamps in the ceiling, lanterns over the approach
                if (Math.floorMod(bx, 3) == 1 && Math.floorMod(bz, 4) == 1 && bz < LANE) put(map, bx, top, bz, LIGHT);
                if (bz == -3 && col == 'l' && Math.floorMod(bx + 3, PITCH) == 5) put(map, bx, top - 1, bz, LANTERN);
            }
        }
        // the foul line: barriers from side to side, floor to ceiling (over the kerbs too)
        for (int bx = x0 + 1; bx < x1; bx++)
            for (int y = 1; y < top; y++) if (!map.containsKey(key(bx, y, 0))) put(map, bx, y, 0, BARRIER);
        for (int lane = 0; lane < lanes; lane++) {
            int ox = lane * PITCH;
            // benches against the back wall, a mat for each bowler behind the approach
            for (int bx = ox; bx < ox + 5; bx++) put(map, bx, 1, z0 + 1, BENCH);
            for (int k = 0; k < MATS.length; k++) put(map, ox + (int) Math.floor(start(k)[0]), 1, (int) Math.floor(start(k)[1]), MATS[k]);
            // the ball return's place: nobody stands in it
            for (int bz = -5; bz <= -2; bz++) for (int bx = ox - 3; bx <= ox - 2; bx++) for (int y = 1; y <= 2; y++) put(map, bx, y, bz, BARRIER);
        }
        List<Block> out = new ArrayList<>(map.values());
        out.sort((a, b) -> Integer.compare(a.y(), b.y()));
        return out;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x + 512) << 40) | ((long) (y + 64) << 20) | (z + 512);
    }

    private static void put(Map<Long, Block> map, int x, int y, int z, String data) {
        map.put(key(x, y, z), new Block(x, y, z, data));
    }

    /** The block a lane coordinate lies in (hall block coordinates): {bx, bz}. */
    public static int[] blockOf(int lane, double x, double z) {
        return new int[]{lane * PITCH + (int) Math.floor(x), (int) Math.floor(z)};
    }
}
