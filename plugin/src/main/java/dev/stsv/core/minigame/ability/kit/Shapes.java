package dev.stsv.core.minigame.ability.kit;

/**
 * The shapes an ability hits with, as plain numbers (no Bukkit types, unit-tested): a circle, a ring, a cone and a line
 * (a thick segment), all judged on the ground plane (x, z) with a height band, so a target on a step or in a small jump
 * is still in. Every area, telegraph and projectile of the kit asks these.
 */
public final class Shapes {

    /** How far above or below the shape's centre a target's feet may be and still count. */
    public static final double HEIGHT = 2.6;

    private Shapes() {}

    public static boolean inHeight(double cy, double y) {
        return y >= cy - HEIGHT && y <= cy + HEIGHT;
    }

    /** Inside a circle of radius r round (cx, cz) (r widened by the target's own half width). */
    public static boolean inCircle(double cx, double cz, double r, double x, double z, double halfWidth) {
        double dx = x - cx, dz = z - cz, rr = r + halfWidth;
        return dx * dx + dz * dz <= rr * rr;
    }

    /** Inside a ring: at least inner and at most outer from the centre (a wall of fire, a shock wave's front). */
    public static boolean inRing(double cx, double cz, double inner, double outer, double x, double z, double halfWidth) {
        double d = Math.hypot(x - cx, z - cz);
        return d >= inner - halfWidth && d <= outer + halfWidth;
    }

    /**
     * Inside a cone from (ox, oz) facing (dx, dz) (need not be unit), half angle in degrees, length len. A target
     * standing on the apex counts.
     */
    public static boolean inCone(double ox, double oz, double dx, double dz, double halfAngle, double len, double x, double z, double halfWidth) {
        double vx = x - ox, vz = z - oz, d = Math.hypot(vx, vz);
        if (d > len + halfWidth) return false;
        if (d < 1e-6) return true;
        double n = Math.hypot(dx, dz);
        if (n < 1e-9) return false;
        double cos = (vx * dx + vz * dz) / (d * n);
        double widen = Math.toDegrees(Math.atan2(halfWidth, d));
        return Math.toDegrees(Math.acos(Math.clamp(cos, -1, 1))) <= halfAngle + widen;
    }

    /** Distance from (x, z) to the segment from (ax, az) to (bx, bz). */
    public static double toSegment(double ax, double az, double bx, double bz, double x, double z) {
        double vx = bx - ax, vz = bz - az, len2 = vx * vx + vz * vz;
        double t = len2 < 1e-12 ? 0 : Math.clamp(((x - ax) * vx + (z - az) * vz) / len2, 0, 1);
        return Math.hypot(x - (ax + t * vx), z - (az + t * vz));
    }

    /** On a line of half width w from a to b. */
    public static boolean onLine(double ax, double az, double bx, double bz, double w, double x, double z, double halfWidth) {
        return toSegment(ax, az, bx, bz, x, z) <= w + halfWidth;
    }

    /** Distance in 3D from p to the segment a..b (a projectile's step against a target's middle). */
    public static double toSegment3(double ax, double ay, double az, double bx, double by, double bz, double px, double py, double pz) {
        double vx = bx - ax, vy = by - ay, vz = bz - az, len2 = vx * vx + vy * vy + vz * vz;
        double t = len2 < 1e-12 ? 0 : Math.clamp(((px - ax) * vx + (py - ay) * vy + (pz - az) * vz) / len2, 0, 1);
        double cx = ax + t * vx - px, cy = ay + t * vy - py, cz = az + t * vz - pz;
        return Math.sqrt(cx * cx + cy * cy + cz * cz);
    }

    /** Is the point behind a target facing yaw (degrees, the game's: 0 = +z)? Within half angle of its back. */
    public static boolean behind(double tx, double tz, float yaw, double x, double z, double halfAngle) {
        double fx = -Math.sin(Math.toRadians(yaw)), fz = Math.cos(Math.toRadians(yaw));
        return inCone(tx, tz, -fx, -fz, halfAngle, 1e9, x, z, 0);
    }
}
