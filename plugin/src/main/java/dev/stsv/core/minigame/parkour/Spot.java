package dev.stsv.core.minigame.parkour;

/** A place to stand and the way to face (course coordinates). */
public record Spot(double x, double y, double z, float yaw) {

    /** Standing on top of a block (its top at y + top), in the middle, facing yaw. */
    public static Spot on(Cell c, double top, float yaw) {
        return new Spot(c.x() + 0.5, c.y() + top, c.z() + 0.5, yaw);
    }
}
