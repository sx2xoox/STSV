package dev.stsv.core.vehicle;

/**
 * The 5th-generation truck's 울렁임 (docs/plans/5세대_최종안.md 4.0.1): springs that only move what is drawn ({@link SemiView}:
 * the cab on its chassis, the trailer's body over its wheels, a tank's liquid), never the physics, the collision boxes, the
 * seats or the driver's view. Pure (unit-tested), one tick at a time.
 *
 * <ul>
 *   <li><b>cab pitch</b> (degrees, + = nose down): a brake dips it (harder brakes more), a start tips it back; a step nods it.</li>
 *   <li><b>cab roll</b> (degrees, + = to the left): out of a turn (speed² × curvature), slowly back.</li>
 *   <li><b>cab bob</b> (blocks, + = up): a step drops it onto its own springs (a cab-over's bounce).</li>
 *   <li><b>trailer pitch / roll</b>: half a beat behind the head (a lag of kicks), out of turns the same way.</li>
 *   <li><b>slosh</b> (degrees): a tank's liquid after a brake (rocks on, longer than the body).</li>
 * </ul>
 * The heavier the load (its share of the payload, 0 .. 1) the deeper and slower the trailer's swing: an empty trailer
 * bounces quickly and a little, a full one rolls slowly and deep ({@link #stiffness}, {@link #depth}). Each spring settles
 * within a second or two; once all are still it reports {@link #settled} and costs nothing.
 */
public final class SemiSway {

    /** A damped spring: where it is and how fast it goes (per tick). */
    static final class Spring {
        double x, v;

        void kick(double dv) {
            v += dv;
        }

        void step(double k, double keep, double max) {
            v = (v - k * x) * keep;
            x = Math.clamp(x + v, -max, max);
        }

        boolean still(double rest) {
            return Math.abs(x) < rest && Math.abs(v) < rest;
        }

        void reset() {
            x = v = 0;
        }
    }

    /** The most each swings (degrees; the bob in blocks). */
    public static final double MAX_CAB = 6, MAX_ROLL = 5, MAX_BODY = 4, MAX_SLOSH = 7, MAX_BOB = 0.15;
    /** Below this it is still. */
    static final double REST = 0.01;
    /** A rise or fall in one tick bigger than this is a step (blocks). */
    static final double STEP = 0.2;
    /** A drop in speed (blocks/s²) at least this hard sets a tank's liquid sloshing. */
    public static final double SLOSH_BRAKE = 3;
    /** The air brake hisses when it comes to a stop from at least this fast (blocks/s). */
    public static final double HISS_FROM = 2.5;

    final Spring cabPitch = new Spring(), cabRoll = new Spring(), cabBob = new Spring(), bodyPitch = new Spring(), bodyRoll = new Spring(),
            slosh = new Spring();
    /** the speed last tick, the fastest since it last stood still */
    private double before, fastest;
    /** kicks for the trailer, given a few ticks late (its lag behind the head) */
    private final double[] lagPitch = new double[LAG], lagRoll = new double[LAG];
    private int lagAt;
    static final int LAG = 4;

    /** How stiff the trailer's springs are for this load share: heavier is slower. */
    public static double stiffness(double load) {
        return 0.24 - 0.12 * Math.clamp(load, 0, 1);
    }

    /** How deep the trailer swings for this load share: heavier is deeper. */
    public static double depth(double load) {
        return 0.6 + 0.8 * Math.clamp(load, 0, 1);
    }

    /**
     * One tick of driving: the speed now (blocks/s, + forward), the degrees turned this tick (+ = to the right), how far it
     * rose this tick on the ground, its load share, whether its trailer is a tank, and how much the cab and the trailer sway
     * (the item's own factors). Returns whether the air brake hisses now (it came to a stop from speed).
     */
    public boolean drive(double speed, double turn, double dy, double load, boolean tank, double cabScale, double bodyScale) {
        double accel = (speed - before) / VehiclePhysics.DT;   // blocks/s²
        double deep = depth(load);
        // brakes dip the cab's nose, a start tips it back (only a real change, not the wobble of a steady speed)
        if (Math.abs(accel) > 1) cabPitch.kick(-Math.clamp(accel / 8, -1, 1) * 0.45 * cabScale);
        // out of a turn: a right turn going forward leans it to the left; speed² x curvature = speed x yaw rate
        double lateral = Math.toRadians(turn) / VehiclePhysics.DT * speed;
        if (Math.abs(lateral) > 0.4) cabRoll.kick(Math.clamp(lateral / 10, -1, 1) * 0.16 * cabScale);
        if (Math.abs(dy) > STEP) {
            double s = Math.signum(dy) * Math.min(1, Math.abs(dy));
            cabBob.kick(-s * 0.035 * cabScale);
            cabPitch.kick(-s * Math.signum(speed) * 0.5 * cabScale);
        }
        // the trailer: the same kicks, LAG ticks later, deeper with its load
        int i = lagAt;
        double latePitch = lagPitch[i], lateRoll = lagRoll[i];
        lagPitch[i] = Math.abs(accel) > 1 ? -Math.clamp(accel / 8, -1, 1) * 0.28 * deep * bodyScale : 0;
        lagRoll[i] = Math.abs(lateral) > 0.4 ? Math.clamp(lateral / 10, -1, 1) * 0.12 * deep * bodyScale : 0;
        if (Math.abs(dy) > STEP) lagPitch[i] += -Math.signum(dy) * Math.signum(speed) * 0.3 * deep * bodyScale;
        lagAt = (i + 1) % LAG;
        bodyPitch.kick(latePitch);
        bodyRoll.kick(lateRoll);
        if (tank && accel < -SLOSH_BRAKE) slosh.kick(Math.clamp(-accel / 10, 0, 1) * 0.5 * deep * bodyScale);
        // the air brake: stopped now from speed
        fastest = Math.abs(speed) < 0.05 ? fastest : Math.max(fastest, Math.abs(speed));
        boolean hiss = Math.abs(speed) < 0.05 && Math.abs(before) >= 0.05 && fastest >= HISS_FROM;
        if (Math.abs(speed) < 0.05) fastest = 0;
        before = speed;
        return hiss;
    }

    /** One tick of the springs (after {@link #drive}, or alone while it stands). Returns whether anything moved. */
    public boolean step(double load) {
        if (settled()) return false;
        double k = stiffness(load);
        cabPitch.step(0.22, 0.78, MAX_CAB);
        cabRoll.step(0.16, 0.82, MAX_ROLL);
        cabBob.step(0.30, 0.70, MAX_BOB);
        bodyPitch.step(k, 0.80, MAX_BODY);
        bodyRoll.step(k * 0.8, 0.84, MAX_BODY);
        slosh.step(0.12, 0.92, MAX_SLOSH);   // the liquid rocks on longer than the body
        if (cabPitch.still(REST) && cabRoll.still(REST) && cabBob.still(REST / 10) && bodyPitch.still(REST) && bodyRoll.still(REST) && slosh.still(REST)
                && lagEmpty()) reset();
        return true;
    }

    private boolean lagEmpty() {
        for (int i = 0; i < LAG; i++) if (lagPitch[i] != 0 || lagRoll[i] != 0) return false;
        return true;
    }

    public boolean settled() {
        return cabPitch.x == 0 && cabPitch.v == 0 && cabRoll.x == 0 && cabRoll.v == 0 && cabBob.x == 0 && cabBob.v == 0 && bodyPitch.x == 0
                && bodyPitch.v == 0 && bodyRoll.x == 0 && bodyRoll.v == 0 && slosh.x == 0 && slosh.v == 0 && lagEmpty();
    }

    public void reset() {
        cabPitch.reset();
        cabRoll.reset();
        cabBob.reset();
        bodyPitch.reset();
        bodyRoll.reset();
        slosh.reset();
        java.util.Arrays.fill(lagPitch, 0);
        java.util.Arrays.fill(lagRoll, 0);
    }

    public double cabPitch() {
        return cabPitch.x;
    }

    public double cabRoll() {
        return cabRoll.x;
    }

    public double cabBob() {
        return cabBob.x;
    }

    public double bodyPitch() {
        return bodyPitch.x;
    }

    public double bodyRoll() {
        return bodyRoll.x;
    }

    public double slosh() {
        return slosh.x;
    }
}
