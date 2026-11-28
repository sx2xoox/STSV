package dev.stsv.core.minigame.parkour;

/**
 * A direction to build along: an origin block and a heading (0 = +x, 1 = +z, 2 = -x, 3 = -z). Course pieces are drawn
 * in (forward, up, right) and placed through it, so the same piece can face any way. Pure.
 */
public record Frame(int ox, int oy, int oz, int dir) {

    /** The block at f forward, dy up, r to the right. */
    public Cell at(int f, int dy, int r) {
        int[] v = vec(f, r);
        return new Cell(ox + v[0], oy + dy, oz + v[1]);
    }

    /** (f, r) turned into (x, z). */
    int[] vec(int f, int r) {
        return switch (Math.floorMod(dir, 4)) {
            case 0 -> new int[]{f, r};
            case 1 -> new int[]{-r, f};
            case 2 -> new int[]{-f, -r};
            default -> new int[]{r, -f};
        };
    }

    /** The middle of the block at (f, r), as a point (x, z). */
    public double[] point(double f, double r) {
        double cx = ox + 0.5, cz = oz + 0.5;
        return switch (Math.floorMod(dir, 4)) {
            case 0 -> new double[]{cx + f, cz + r};
            case 1 -> new double[]{cx - r, cz + f};
            case 2 -> new double[]{cx - f, cz - r};
            default -> new double[]{cx + r, cz - f};
        };
    }

    /** The way forward as a game yaw (0 = +z, 90 = -x). */
    public float yaw() {
        return switch (Math.floorMod(dir, 4)) {
            case 0 -> -90;
            case 1 -> 0;
            case 2 -> 90;
            default -> 180;
        };
    }

    /** The same heading, moved to (f, dy, r). */
    public Frame move(int f, int dy, int r) {
        Cell c = at(f, dy, r);
        return new Frame(c.x(), c.y(), c.z(), dir);
    }

    public Frame turn(int quarter) {
        return new Frame(ox, oy, oz, Math.floorMod(dir + quarter, 4));
    }

    /** A box between two (f, dy, r) corners, both blocks included. */
    public Box box(int f1, int dy1, int r1, int f2, int dy2, int r2) {
        return Box.of(at(f1, dy1, r1), at(f2, dy2, r2));
    }
}
