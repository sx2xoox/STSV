package dev.stsv.economy.driver;

import dev.stsv.core.vehicle.VehicleModule;

/**
 * The 기사 at the wheel of the vehicle seen on the 국도 (README "직원"): it is a real vehicle there (VehicleModule#spawnDriven:
 * the players' physics, so it climbs steps and slabs, rolls down slopes, rocks on its springs), driven like a person
 * drives: it steers for a point a little ahead on its lane (pure pursuit), keeps the pace the clock asks
 * ({@link DriverLane.Profile}), a little faster when it is behind, slower when ahead, never faster than a bend or the stop
 * ahead lets it brake for; it eases the wheel and the pedal rather than snapping them. Pure (unit-tested).
 */
public final class DriverPilot {

    /** How the wheel is turned at most a tick (a share of full lock): a person's hands, not a switch. */
    static final double STEER_STEP = 0.12;
    /** How much faster (blocks/s) a block behind the clock makes it go (and slower ahead), and at most. */
    static final double CATCH_UP = 0.5, CATCH_MAX = 7;
    /** Within this of the end (blocks) it has arrived: it stops. */
    static final double THERE = 0.6;

    private DriverPilot() {}

    /**
     * Where the vehicle is and how it is going: (x, z) facing yaw (Minecraft degrees), speed (blocks/s); turnRate: its
     * turn rate at speed (degrees/s), turnSpeed: the speed from which it turns that fast (slower: less).
     */
    public record Car(double x, double z, float yaw, double speed, double turnRate, double turnSpeed) {}

    /**
     * The controls this tick: along the lane, s blocks along it now (DriverLane#nearest), clock: where the clock has it
     * (blocks along) and plan its pace there (blocks/s); steer: the wheel last tick (-1 .. 1, + = left).
     */
    public static VehicleModule.Autopilot drive(DriverLane lane, Car car, double s, double clock, double plan, double steer) {
        double left = lane.length - s;
        if (left <= THERE && clock >= lane.length - THERE) return new VehicleModule.Autopilot(0, car.speed() > 0.05, ease(steer, 0), false);
        double target = target(lane, s, clock, plan, car.speed(), Math.toRadians(car.turnRate()));
        double want = steering(lane, car, s);
        return pedal(target, car.speed(), ease(steer, want));
    }

    /** The speed to go now: the clock's pace, caught up or held back, under what the bends and the stop ahead allow. */
    static double target(DriverLane lane, double s, double clock, double plan, double speed, double yawRate) {
        double behind = clock - s;
        double v = plan + Math.clamp(behind * CATCH_UP, -plan, CATCH_MAX);
        // behind and standing (the clock's pace 0 at an end): creep on to where the clock is
        if (behind > THERE && v < 1.5) v = Math.max(v, Math.min(3, 0.8 + behind * 0.3));
        if (behind <= 0 && plan <= 0) v = 0;
        // whatever is ahead (a bend, the end), braked for in time
        double reach = Math.max(8, speed * speed / (2 * DriverLane.BRAKE) + 6);
        int from = lane.index(s), to = lane.index(Math.min(lane.length, s + reach));
        for (int i = from; i <= to; i++) {
            double k = Math.abs(lane.curve[i]), lim = lane.road[i] > 0 ? Double.POSITIVE_INFINITY : DriverLane.YARD * 1.5;
            if (k > 1e-4) {
                lim = Math.min(lim, Math.sqrt(DriverLane.LATERAL / k));
                if (yawRate > 0) lim = Math.min(lim, 0.8 * yawRate / k);   // never faster than it can turn
            }
            if (lim == Double.POSITIVE_INFINITY) continue;
            double d = Math.max(0, lane.at[i] - s);
            v = Math.min(v, Math.sqrt(lim * lim + 2 * DriverLane.BRAKE * d));
        }
        v = Math.min(v, Math.sqrt(2 * DriverLane.BRAKE * Math.max(0, lane.length - s)));
        return Math.max(0, v);
    }

    /**
     * The wheel (-1 .. 1, + = left) that takes it to a point on its lane a little ahead (further the faster it goes): the
     * turn of a circle through that point (pure pursuit), as a share of the turn it can make at this speed.
     */
    static double steering(DriverLane lane, Car car, double s) {
        double ahead = Math.clamp(3 + 0.4 * Math.abs(car.speed()), 4, 11);   // further ahead: no weaving
        double[] p = lane.point(s + ahead);
        double r = Math.toRadians(car.yaw()), fx = -Math.sin(r), fz = Math.cos(r);
        double dx = p[0] - car.x(), dz = p[1] - car.z();
        double fwd = dx * fx + dz * fz, right = dx * -fz + dz * fx;
        double alpha = Math.atan2(-right, fwd);   // + = the point is to the left
        if (fwd <= 0) return alpha >= 0 ? 1 : -1;   // behind it (turning round in the dock's yard): full lock, a U-turn
        double dist = Math.max(1, Math.hypot(dx, dz));
        double v = Math.max(0.5, Math.abs(car.speed()));
        double wantRate = Math.toDegrees(2 * v * Math.sin(alpha) / dist);   // degrees/s
        double canRate = car.turnRate() * Math.min(1, v / Math.max(0.1, car.turnSpeed()));
        if (canRate < 1e-6) return Math.signum(alpha);
        return Math.clamp(wantRate / canRate, -1, 1);
    }

    /** The wheel turned towards want by at most {@link #STEER_STEP}. */
    static double ease(double now, double want) {
        return now + Math.clamp(want - now, -STEER_STEP, STEER_STEP);
    }

    /** The pedals for a speed: the throttle by how far below it is, the brake well above it, else rolling on. */
    static VehicleModule.Autopilot pedal(double target, double speed, double steer) {
        double gap = target - speed;
        if (gap > 0.05) return new VehicleModule.Autopilot(Math.clamp(0.2 + gap * 0.45, 0.1, 1), false, steer, false);
        if (gap < -0.7 || (target < 0.05 && speed > 0.05)) return new VehicleModule.Autopilot(0, true, steer, false);
        return new VehicleModule.Autopilot(0, false, steer, false);
    }

    /** Backing up out of where it got stuck: the wheel the other way (backing, a car turns the other way), slowly. */
    static VehicleModule.Autopilot backUp(double steer) {
        return new VehicleModule.Autopilot(0, false, -Math.signum(steer == 0 ? 1 : steer), true);
    }
}
