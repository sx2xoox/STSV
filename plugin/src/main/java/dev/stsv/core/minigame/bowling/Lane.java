package dev.stsv.core.minigame.bowling;

/**
 * One bowling lane's measures, in blocks, seen from above. x runs across the lane from the bowler's left (0) to their
 * right ({@link #WIDTH}), z down the lane from the foul line (0) to the end of the pin deck ({@link #LENGTH}). The
 * gutters lie just outside x = 0 and x = WIDTH, the pit behind z = LENGTH. No Bukkit types.
 *
 * <pre>
 *        7   8   9   10      row 3
 *          4   5   6         row 2
 *            2   3           row 1
 *              1             row 0   (z = HEAD_Z)
 * </pre>
 * Pins are numbered as at any alley (index = number − 1); rows are {@link #ROW} apart, neighbours {@link #GAP}.
 */
public final class Lane {

    public static final double WIDTH = 5, LENGTH = 24;
    public static final double BALL_R = 0.42;
    /** a pin standing, and lying (it is long: it sweeps a wider path as it slides) */
    public static final double PIN_R = 0.19, PIN_DOWN_R = 0.30;
    public static final int PINS = 10;
    public static final double HEAD_Z = 20.6, ROW = 0.9, GAP = ROW / Math.sin(Math.PI / 3);
    /** where the ball leaves the hand: just past the foul line */
    public static final double RELEASE_Z = 0.3;
    /** how far in from the lane's edges the ball's middle may start */
    public static final double RELEASE_MARGIN = BALL_R + 0.05;
    public static final double MIN_SPEED = 9, MAX_SPEED = 16;
    /** how far off straight the bowler may aim (radians) */
    public static final double MAX_AIM = Math.toRadians(15);

    private Lane() {}

    /** The row (0 = the head pin's) of pin i (0..9). */
    public static int row(int i) {
        return i == 0 ? 0 : i < 3 ? 1 : i < 6 ? 2 : 3;
    }

    public static double pinX(int i) {
        int r = row(i), k = i - r * (r + 1) / 2;
        return WIDTH / 2 + (k - r / 2.0) * GAP;
    }

    public static double pinZ(int i) {
        return HEAD_Z + row(i) * ROW;
    }

    /** The release point across the lane for someone standing at x: kept on the lane. */
    public static double releaseX(double x) {
        return Math.clamp(x, RELEASE_MARGIN, WIDTH - RELEASE_MARGIN);
    }

    public static double clampAim(double angle) {
        return Math.clamp(angle, -MAX_AIM, MAX_AIM);
    }

    /** The ball's speed (blocks/s) for a power 0..1. */
    public static double speed(double power) {
        return MIN_SPEED + (MAX_SPEED - MIN_SPEED) * Math.clamp(power, 0, 1);
    }
}
