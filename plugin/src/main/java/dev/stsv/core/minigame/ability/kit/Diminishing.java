package dev.stsv.core.minigame.ability.kit;

/**
 * Diminishing returns on hard crowd control (stun, root, knock-up, freeze) for one target, as plain numbers (unit-tested).
 * <p>
 * The first hard CC lasts as asked (capped at {@link #MAX_TICKS}); one that starts within {@link #WINDOW} ticks of the
 * last one ending lasts half, the next a quarter, and after that the target is immune until the window has passed
 * with no hard CC on them. A hard CC that lands while another is running only extends it to the longer end (never
 * adds), and counts as one more step. So nobody can be chained for longer than about 3 + 1.5 + 0.75 seconds.
 */
public final class Diminishing {

    /** The longest one hard CC can be (3 s). */
    public static final int MAX_TICKS = 60;
    /** How long after a hard CC ends the next one is still diminished (5 s). */
    public static final int WINDOW = 100;
    private static final double[] FACTORS = {1.0, 0.5, 0.25, 0.0};

    private int steps;
    private long until = Long.MIN_VALUE;

    /**
     * A hard CC of the given length lands at tick now: returns the tick it ends (now when it is fully resisted). Call
     * only for hard CC.
     */
    public long apply(long now, int ticks) {
        if (now > until + WINDOW) steps = 0;
        double f = FACTORS[Math.min(steps, FACTORS.length - 1)];
        int len = (int) Math.round(Math.min(ticks, MAX_TICKS) * f);
        steps++;
        if (len <= 0) return Math.max(now, until);
        long end = now + len;
        until = Math.max(until, end);
        return until;
    }

    /** Is a hard CC on this target now? */
    public boolean active(long now) {
        return now < until;
    }

    /** How much of a new hard CC would land now (1, 0.5, 0.25 or 0). */
    public double factor(long now) {
        if (now > until + WINDOW) return 1.0;
        return FACTORS[Math.min(steps, FACTORS.length - 1)];
    }

    public long until() {
        return until;
    }

    /** Ends any running hard CC (a cleanse, the match's end). The diminishing count stays. */
    public void clear(long now) {
        if (until > now) until = now;
    }
}
