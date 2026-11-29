package dev.stsv.core.minigame.ability.kit;

/**
 * The ultimate gauge, 0 .. 100 (shown on the experience bar), as plain numbers (unit-tested). It fills from damage dealt
 * and taken and with time; damage that belongs to an ultimate never fills it (no ultimate pays for the next), and for a
 * while after an ultimate it does not fill at all, so two ultimates are never back to back.
 */
public final class UltGauge {

    public static final double FULL = 100;

    private final double perDealt, perTaken, perSecond;
    private final int lockTicks;
    private double value;
    private long lockedUntil = Long.MIN_VALUE;

    /**
     * @param perDealt  gauge per health point dealt
     * @param perTaken  gauge per health point taken
     * @param perSecond gauge per second of fighting
     * @param lockTicks ticks after an ultimate in which nothing fills it
     */
    public UltGauge(double perDealt, double perTaken, double perSecond, int lockTicks) {
        this.perDealt = perDealt;
        this.perTaken = perTaken;
        this.perSecond = perSecond;
        this.lockTicks = lockTicks;
    }

    public double value() {
        return value;
    }

    public boolean full() {
        return value >= FULL;
    }

    public int percent() {
        return (int) Math.floor(Math.clamp(value, 0, FULL));
    }

    private boolean locked(long now) {
        return now < lockedUntil;
    }

    public void dealt(double health, boolean fromUltimate, long now) {
        if (!fromUltimate && !locked(now)) add(health * perDealt);
    }

    public void taken(double health, long now) {
        if (!locked(now)) add(health * perTaken);
    }

    /** Called once a second while fighting. */
    public void second(long now) {
        if (!locked(now)) add(perSecond);
    }

    public void add(double v) {
        value = Math.clamp(value + v, 0, FULL);
    }

    /** Fills it (practice, admins). */
    public void fill() {
        value = FULL;
    }

    /** The ultimate went off: empty, and nothing fills it for the lock time. */
    public void spend(long now) {
        value = 0;
        lockedUntil = now + lockTicks;
    }
}
