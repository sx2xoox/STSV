package dev.stsv.core.minigame.parkour;

/** A box in course coordinates (a trigger, a zone): from the lower corner to the upper, in blocks. */
public record Box(double x1, double y1, double z1, double x2, double y2, double z2) {

    public Box {
        if (x2 < x1) { double t = x1; x1 = x2; x2 = t; }
        if (y2 < y1) { double t = y1; y1 = y2; y2 = t; }
        if (z2 < z1) { double t = z1; z1 = z2; z2 = t; }
    }

    /** The blocks from a to b, both included. */
    public static Box of(Cell a, Cell b) {
        return new Box(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z()), Math.max(a.x(), b.x()) + 1,
                Math.max(a.y(), b.y()) + 1, Math.max(a.z(), b.z()) + 1);
    }

    /** The space standing on a block's top (the player's feet there): two blocks high from its top. */
    public static Box above(Cell c, double top) {
        return new Box(c.x(), c.y() + top, c.z(), c.x() + 1, c.y() + top + 2, c.z() + 1);
    }

    public boolean contains(double x, double y, double z) {
        return x >= x1 && x < x2 && y >= y1 && y < y2 && z >= z1 && z < z2;
    }

    /** Does a player standing with their feet at (x, y, z) touch it (their 0.6 x 1.8 box)? */
    public boolean touches(double x, double y, double z) {
        return x + 0.3 > x1 && x - 0.3 < x2 && y + 1.8 > y1 && y < y2 && z + 0.3 > z1 && z - 0.3 < z2;
    }

    public double cx() {
        return (x1 + x2) / 2;
    }

    public double cz() {
        return (z1 + z2) / 2;
    }

    public Box grow(double d) {
        return new Box(x1 - d, y1 - d, z1 - d, x2 + d, y2 + d, z2 + d);
    }
}
