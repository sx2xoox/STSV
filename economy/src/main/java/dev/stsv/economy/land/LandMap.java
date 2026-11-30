package dev.stsv.economy.land;

import java.util.UUID;

/**
 * The /땅 menu's chunk map: 7 x 5 chunks round the player (north up), each cell coloured by whose it is. Pure (unit-tested).
 */
public final class LandMap {

    public static final int COLUMNS = 7, ROWS = 5;
    /** How far (in chunks, each way) a chunk named by coordinates may be from the player for /땅 구매 · 포기 x z. */
    public static final int REACH = 8;

    /** What a cell shows: the viewer's own land, the land they live in as a member, someone else's, the server's, free, or not for sale. */
    public enum Cell { MINE, HOME, OTHERS, SERVER, FREE, CLOSED }

    private LandMap() {}

    /** The chunk at a list position: row 0 is the north edge (-z), column 0 the west edge (-x), the player in the middle. */
    public static ChunkPos at(String world, int cx, int cz, int index) {
        int row = index / COLUMNS, col = index % COLUMNS;
        return new ChunkPos(world, cx + col - COLUMNS / 2, cz + row - ROWS / 2);
    }

    /** The list position of a chunk offset (dx, dz) from the player, or -1 off the map. */
    public static int index(int dx, int dz) {
        int col = dx + COLUMNS / 2, row = dz + ROWS / 2;
        if (col < 0 || col >= COLUMNS || row < 0 || row >= ROWS) return -1;
        return row * COLUMNS + col;
    }

    public static int center() {
        return index(0, 0);
    }

    /** land: who owns the chunk (null = nobody); claimable: land may be bought in this world. */
    public static Cell cell(Land land, UUID viewer, boolean claimable) {
        if (land == null) return claimable ? Cell.FREE : Cell.CLOSED;
        if (land.server()) return Cell.SERVER;
        if (land.isOwner(viewer)) return Cell.MINE;
        if (land.allows(viewer)) return Cell.HOME;
        return Cell.OTHERS;
    }

    /** Is the chunk close enough to the player to be bought or given up by its coordinates? */
    public static boolean near(ChunkPos player, ChunkPos target) {
        return player.world().equals(target.world()) && Math.abs(player.x() - target.x()) <= REACH && Math.abs(player.z() - target.z()) <= REACH;
    }

    /** Whole days money lasts at a daily tax (-1: no tax). */
    public static long daysCovered(long money, long tax) {
        return tax <= 0 ? -1 : Math.max(0, money) / tax;
    }
}
