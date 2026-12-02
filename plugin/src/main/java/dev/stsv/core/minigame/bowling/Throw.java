package dev.stsv.core.minigame.bowling;

/**
 * One ball: where across the lane it is let go (x), where it is aimed (radians off straight, + = to the right), how
 * fast (blocks/s) and its hook: how hard it is pulled sideways near the pins, in units of {@link Physics#HOOK}
 * (− = to the bowler's left, + = to their right, 0 = a straight ball; at most {@link #MAX_HOOK} either way).
 */
public record Throw(double x, double angle, double speed, double hook) {

    public static final double MAX_HOOK = 3.0;

    /** A straight ball. */
    public static Throw straight(double x, double angle, double speed) {
        return new Throw(x, angle, speed, 0);
    }

    /** The same ball kept inside what a bowler can do (on the lane, within the aim's and the hook's limits, a real speed). */
    public Throw legal() {
        return new Throw(Lane.releaseX(x), Lane.clampAim(angle), Math.clamp(speed, Lane.MIN_SPEED, Lane.MAX_SPEED), Math.clamp(hook, -MAX_HOOK, MAX_HOOK));
    }
}
