package dev.stsv.core.minigame.alkkagi;

import java.util.ArrayList;
import java.util.List;

/**
 * Where one 장기알까기 table stands in the minigame world and what it is made of. No Bukkit types (block data as strings).
 *
 * <pre>
 *   rim · walkway (3, a block above the board) · gutter (2, a block below it: where pieces fall) · board · ...
 * </pre>
 * Board coordinates: the intersection (file, rank) is at (x, z) = (file, rank), the middle of the block (file, rank)
 * from the table's origin; the board is 9 × 10 blocks, its surface the rectangle [-0.5, 8.5] × [-0.5, 9.5] (half a
 * block past the outer lines). On its blocks lie the tiles (a quarter block thick, one per intersection, its lines
 * crossing in the tile's middle: janggi_board_tile inside, janggi_board_edge / _corner round the rim), so the pieces
 * stand at {@link #surface()}; the palaces carry their crosses (janggi_palace_x). Barriers stand over the gutter
 * (players cannot step down to the board), and over the rim. 초 stands on the walkway behind rank 0 (−z), 한 behind
 * rank 9 (+z). Block coordinates (x, z of {@link Block}) count from the origin block.
 */
public final class BoardLayout {

    /** Bump when the build changes: every table is built again on the next start. */
    public static final int VERSION = 1;
    public static final int GUTTER = 2, WALK = 3;
    /** the board's block bounds (inclusive) */
    public static final int MIN_X = 0, MAX_X = Piece.FILES - 1, MIN_Z = 0, MAX_Z = Piece.RANKS - 1;
    /** the tiles' thickness: the pieces stand this far over the board's blocks */
    public static final double TILE = 0.25;
    public static final int OUT_MIN_X = MIN_X - GUTTER - WALK - 1, OUT_MAX_X = MAX_X + GUTTER + WALK + 1;
    public static final int OUT_MIN_Z = MIN_Z - GUTTER - WALK - 1, OUT_MAX_Z = MAX_Z + GUTTER + WALK + 1;
    /** how high the barriers over the gutter and the rim reach (blocks above the board's block) */
    static final int WALL = 5;

    static final String BOARD = "minecraft:stripped_birch_wood[axis=y]";
    static final String GUTTER_FLOOR = "minecraft:dark_oak_planks";
    static final String WALKWAY = "minecraft:spruce_planks";
    static final String SKIRT = "minecraft:stripped_spruce_wood[axis=y]";
    static final String RIM = "minecraft:stripped_dark_oak_wood[axis=y]";
    static final String LANTERN = "minecraft:lantern[hanging=false]";
    static final String BARRIER = "minecraft:barrier";
    static final String CHO_MAT = "minecraft:green_carpet", HAN_MAT = "minecraft:red_carpet";

    /** One block: (x, y, z) from the origin (y from the board's block), its data. */
    public record Block(int x, int y, int z, String data) {}

    /** A spot to stand: board coordinates, the y of the feet from the board's block, where it looks. */
    public record Spot(double x, double y, double z, float yaw, float pitch) {}

    private final int originX, baseY, originZ;

    public BoardLayout(int originX, int baseY, int originZ) {
        this.originX = originX;
        this.baseY = baseY;
        this.originZ = originZ;
    }

    public int originX() {
        return originX;
    }

    /** The y of the board's blocks (their top is the surface). */
    public int baseY() {
        return baseY;
    }

    public int originZ() {
        return originZ;
    }

    /** The world height the pieces stand at: the tiles' top. */
    public double surface() {
        return baseY + 1 + TILE;
    }

    /** The world height of the board's blocks' top (the tiles lie on it). */
    public double blockTop() {
        return baseY + 1;
    }

    /** The world height of the gutter's floor (where a piece lands). */
    public double gutter() {
        return baseY;
    }

    public double worldX(double x) {
        return originX + 0.5 + x;
    }

    public double worldZ(double z) {
        return originZ + 0.5 + z;
    }

    public double localX(double wx) {
        return wx - originX - 0.5;
    }

    public double localZ(double wz) {
        return wz - originZ - 0.5;
    }

    static boolean board(int x, int z) {
        return x >= MIN_X && x <= MAX_X && z >= MIN_Z && z <= MAX_Z;
    }

    static boolean gutter(int x, int z) {
        return !board(x, z) && x >= MIN_X - GUTTER && x <= MAX_X + GUTTER && z >= MIN_Z - GUTTER && z <= MAX_Z + GUTTER;
    }

    static boolean walkway(int x, int z) {
        return !board(x, z) && !gutter(x, z) && x > OUT_MIN_X && x < OUT_MAX_X && z > OUT_MIN_Z && z < OUT_MAX_Z;
    }

    static boolean rim(int x, int z) {
        return x == OUT_MIN_X || x == OUT_MAX_X || z == OUT_MIN_Z || z == OUT_MAX_Z;
    }

    /** Is the point (board coordinates) over the walkway, where a player may stand? */
    public static boolean walkable(double x, double z) {
        return walkway((int) Math.floor(x + 0.5), (int) Math.floor(z + 0.5));
    }

    /** Every block of the table, bottom up. */
    public List<Block> blocks() {
        List<Block> out = new ArrayList<>();
        for (int x = OUT_MIN_X; x <= OUT_MAX_X; x++) {
            for (int z = OUT_MIN_Z; z <= OUT_MAX_Z; z++) {
                if (board(x, z)) {
                    out.add(new Block(x, -1, z, SKIRT));
                    out.add(new Block(x, 0, z, BOARD));
                } else if (gutter(x, z)) {
                    out.add(new Block(x, -1, z, GUTTER_FLOOR));
                    for (int y = 0; y <= WALL; y++) out.add(new Block(x, y, z, BARRIER));
                } else if (rim(x, z)) {
                    for (int y = -1; y <= 2; y++) out.add(new Block(x, y, z, RIM));
                    boolean corner = (x == OUT_MIN_X || x == OUT_MAX_X) && (z == OUT_MIN_Z || z == OUT_MAX_Z);
                    if (corner) out.add(new Block(x, 3, z, LANTERN));
                    else for (int y = 3; y <= WALL; y++) out.add(new Block(x, y, z, BARRIER));
                } else {
                    for (int y = -1; y <= 0; y++) out.add(new Block(x, y, z, SKIRT));
                    out.add(new Block(x, 1, z, WALKWAY));
                }
            }
        }
        // where each side starts: a mat on the walkway behind its own back rank
        for (int dx = -1; dx <= 1; dx++) {
            out.add(new Block(4 + dx, 2, MIN_Z - GUTTER - 2, CHO_MAT));
            out.add(new Block(4 + dx, 2, MAX_Z + GUTTER + 2, HAN_MAT));
        }
        out.sort((a, b) -> Integer.compare(a.y(), b.y()));
        return out;
    }

    /** Where a side's player starts: on the middle of the walkway behind its own pieces, looking at the board. */
    public Spot start(Piece.Side side) {
        double y = 2;
        return side == Piece.Side.CHO ? new Spot(4, y, MIN_Z - GUTTER - 2, 0, 35) : new Spot(4, y, MAX_Z + GUTTER + 2, 180, 35);
    }

    /** Where a watcher starts: high over the board, looking down at it. */
    public Spot above() {
        return new Spot(4, 13, -2.5, 0, 62);
    }

    /** Where watchers may fly (board coordinates and heights from the board's block): min x, max x, min y, max y, min z, max z. */
    public double[] watchBox() {
        return new double[]{OUT_MIN_X - 4, OUT_MAX_X + 4, -2, 26, OUT_MIN_Z - 4, OUT_MAX_Z + 4};
    }

    /** One tile: its intersection, its model (janggi_board_tile / _edge / _corner) and the yaw that turns its margin outward. */
    public record Tile(int file, int rank, String model, float yaw) {}

    /**
     * The 9 × 10 tiles. The edge model's margin half is its model north, the corner's its north-west quarter; a display
     * with yaw Y turns model north to face Y (yaw 0 = +z, 90 = −x, 180 = −z, 270 = +x), model west to Y − 90.
     */
    public static List<Tile> tiles() {
        List<Tile> out = new ArrayList<>();
        int lf = Piece.FILES - 1, lr = Piece.RANKS - 1;
        for (int f = 0; f <= lf; f++) {
            for (int r = 0; r <= lr; r++) {
                boolean ef = f == 0 || f == lf, er = r == 0 || r == lr;
                if (ef && er) {
                    float yaw = f == lf ? (r == lr ? 0 : 270) : (r == lr ? 90 : 180);
                    out.add(new Tile(f, r, "janggi_board_corner", yaw));
                } else if (ef) out.add(new Tile(f, r, "janggi_board_edge", f == 0 ? 90 : 270));
                else if (er) out.add(new Tile(f, r, "janggi_board_edge", r == 0 ? 180 : 0));
                else out.add(new Tile(f, r, "janggi_board_tile", 0));
            }
        }
        return out;
    }

    /** The palaces' middle intersections (their crosses are centred there). */
    public static List<int[]> palaces() {
        return List.of(new int[]{4, 1}, new int[]{4, Piece.RANKS - 2});
    }

    /** The chunks the table covers: {cx, cz}. */
    public List<int[]> chunks() {
        List<int[]> out = new ArrayList<>();
        for (int cx = Math.floorDiv(originX + OUT_MIN_X, 16); cx <= Math.floorDiv(originX + OUT_MAX_X, 16); cx++)
            for (int cz = Math.floorDiv(originZ + OUT_MIN_Z, 16); cz <= Math.floorDiv(originZ + OUT_MAX_Z, 16); cz++) out.add(new int[]{cx, cz});
        return out;
    }
}
