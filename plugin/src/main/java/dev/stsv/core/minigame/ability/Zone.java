package dev.stsv.core.minigame.ability;

/**
 * The shrinking zone (자기장) of one match, as plain numbers (unit-tested). It covers the whole arena for {@code delay}
 * ticks of fighting, then over {@code shrink} ticks its radius goes from {@code start} to {@code end} while its centre
 * slides from the arena's centre to the final centre (picked at the match's start, inside the arena, so the last
 * fight is not always in the same spot), and stays there. Outside it hurts: {@code damage} a second at first, twice
 * that once it has closed.
 */
public record Zone(double cx, double cz, double start, double end, double fx, double fz, int delay, int shrink, double damage) {

    public Zone {
        if (shrink < 1) shrink = 1;
        if (end > start) end = start;
    }

    /** 0 before the shrink, 1 once closed (smoothstep in between: slow at both ends). */
    public double progress(long t) {
        if (t <= delay) return 0;
        double p = Math.min(1, (t - delay) / (double) shrink);
        return p * p * (3 - 2 * p);
    }

    public double radius(long t) {
        return start + (end - start) * progress(t);
    }

    public double centerX(long t) {
        return cx + (fx - cx) * progress(t);
    }

    public double centerZ(long t) {
        return cz + (fz - cz) * progress(t);
    }

    public boolean outside(double x, double z, long t) {
        return Math.hypot(x - centerX(t), z - centerZ(t)) > radius(t);
    }

    /** How far outside (0 inside). */
    public double outsideBy(double x, double z, long t) {
        return Math.max(0, Math.hypot(x - centerX(t), z - centerZ(t)) - radius(t));
    }

    public boolean shrinking(long t) {
        return t > delay && t < delay + shrink;
    }

    public boolean closed(long t) {
        return t >= delay + shrink;
    }

    /** Ticks until the shrink starts (0 once it has). */
    public long untilShrink(long t) {
        return Math.max(0, delay - t);
    }

    /** Ticks until it has closed (0 once it has). */
    public long untilClosed(long t) {
        return Math.max(0, delay + shrink - t);
    }

    public double damagePerSecond(long t) {
        return closed(t) ? damage * 2 : damage;
    }

    /**
     * A final centre for an arena of radius arenaR round (cx, cz): a point at most maxOffset from the centre (random
     * angle and distance from the two numbers 0..1), kept so the final circle stays inside the arena.
     */
    public static double[] finalCenter(double cx, double cz, double arenaR, double end, double maxOffset, double angle01, double dist01) {
        double room = Math.max(0, Math.min(maxOffset, arenaR - end - 2));
        double a = angle01 * Math.PI * 2, d = Math.sqrt(dist01) * room;
        return new double[]{cx + Math.cos(a) * d, cz + Math.sin(a) * d};
    }
}
