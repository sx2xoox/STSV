package dev.stsv.core.vehicle;

/**
 * How a towed unit is drawn ({@link TrainView}), apart from where it is: pure numbers (unit-tested).
 *
 * <ul>
 *   <li><b>Pitch</b> ({@link #pitch}): a trailer rests on its own wheels at the back and on its hitch at the front, so it
 *       tips about its axle until its tongue's end is at the hitch's height: when the unit in front has driven up a
 *       step or a slope and it has not yet, its front is up there with it (they never come apart at the joint).</li>
 *   <li><b>Step-up lag</b> ({@link #lag}): a step up a whole block is made in one tick; drawn, it is eased in over a few
 *       ({@link #EASE} of what is left a tick) so the trailer climbs instead of jumping.</li>
 *   <li><b>Wheel roll</b>: a wheel turned by half a turn or more between two updates seems to spin backwards (the client
 *       turns it the short way): the shown roll changes by at most {@link #MAX_ROLL} an update.</li>
 * </ul>
 */
public final class TrainPose {

    /** The share of a step-up still being shown that is kept each tick, and below this much (blocks) it is gone. */
    public static final double EASE = 0.45, DONE = 0.03;
    /** A rise this big (blocks) in a tick is a step up, shown eased in; less (a slab, a slope) is followed as it is. */
    public static final double STEP = 0.3;
    /** The most a pitch may be (degrees): a hitch higher or lower than a tongue's length can hold is shown at that. */
    public static final double MAX_PITCH = 40;
    /** The most (radians) a wheel's shown roll changes in one update (below half a turn). */
    public static final double MAX_ROLL = Math.PI * 0.8;

    private TrainPose() {}

    /**
     * The step-up lag after a tick in which the unit rose by dy (blocks): how far below its place it is drawn (0 or less).
     * A step up adds to it, then it eases away; going down (it already follows the ground) cancels what is left.
     */
    public static double lag(double lag, double dy) {
        if (dy > STEP) lag -= dy;
        else if (dy < -1e-6) lag = Math.min(0, lag - dy);   // going down: catch up
        lag *= EASE;
        return Math.abs(lag) < DONE ? 0 : lag;
    }

    /**
     * The pitch (degrees, + = its front up) of a towed unit whose tongue's end, level, would be at height own while the
     * hitch it hangs on is at hitchY; tongue: from its axle to that end.
     */
    public static double pitch(double hitchY, double own, double tongue) {
        double s = Math.clamp((hitchY - own) / Math.max(0.1, tongue), -1, 1);
        return Math.clamp(Math.toDegrees(Math.asin(s)), -MAX_PITCH, MAX_PITCH);
    }

    /**
     * The height of a point p (its frame: up, forward) on a unit standing at y and pitched by pitch degrees (+ = its
     * front up) about its axle at (axleForward, axleUp).
     */
    public static double pitchedUp(double y, VehicleSpec.Vec p, double axleForward, double axleUp, double pitch) {
        double r = Math.toRadians(pitch);
        return y + axleUp + (p.up() - axleUp) * Math.cos(r) + (p.forward() - axleForward) * Math.sin(r);
    }
}
