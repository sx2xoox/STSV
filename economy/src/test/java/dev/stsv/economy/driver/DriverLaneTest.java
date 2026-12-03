package dev.stsv.economy.driver;

import dev.stsv.core.vehicle.VehicleModule;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The 기사's line along the road and his pace (README "직원"): curves, the right-hand lane, the clock's time, a person's pedals. */
class DriverLaneTest {

    /** A road east along z = 10 from x = 0 to 100, a bay west of it and a dock east of it. */
    private static DriverPath straight() {
        List<double[]> road = new ArrayList<>();
        double[] ys = new double[101];
        for (int i = 0; i <= 100; i++) {
            road.add(new double[]{i, 10});
            ys[i] = 64;
        }
        return DriverPath.of(new double[]{-10, 64, 10}, road, ys, new double[]{110, 64, 10});
    }

    /** A road east 60 blocks, then a right angle south 60: points a block apart, turning at a point. */
    private static DriverPath corner() {
        List<double[]> road = new ArrayList<>();
        for (int i = 0; i <= 60; i++) road.add(new double[]{i, 0});
        for (int i = 1; i <= 60; i++) road.add(new double[]{60, i});
        double[] ys = new double[road.size()];
        java.util.Arrays.fill(ys, 64);
        return DriverPath.of(new double[]{-10, 64, 0}, road, ys, new double[]{60, 64, 70});
    }

    private static double yawStep(float a, float b) {
        return Math.abs(Math.IEEEremainder(b - a, 360));
    }

    @Test
    void aRightAngleIsDrivenAsACurve() {
        DriverPath p = corner();
        for (boolean back : new boolean[]{false, true}) {
            DriverLane lane = DriverLane.of(p, back);
            double most = 0;
            for (double s = 0; s + DriverLane.STEP <= lane.length; s += DriverLane.STEP)
                most = Math.max(most, yawStep(lane.yaw(s), lane.yaw(s + DriverLane.STEP)));
            assertTrue(most < 10, "no jerk of the nose round the corner: at most " + most + " degrees a half block");
            // (wide in, wide out: the turn begins well before the corner; the ends lie straight along the roads)
            assertEquals(90, yawStep(lane.yaw(2), lane.yaw(lane.length - 2)), 2, "but it does turn the corner");
            // its curvature: a right turn going out (south from east), a left one coming back
            double k = lane.curvature(lane.nearest(60, 0, Double.NaN));
            assertTrue(back ? k > 0.05 : k < -0.05, "turning " + (back ? "left" : "right") + ": " + k);
        }
        // the old line snapped at every road point: never more than this either side of the corner now
        DriverLane out = DriverLane.of(p, false);
        double s = out.nearest(60, 0, Double.NaN);
        double[] q = out.point(s);
        assertTrue(Math.hypot(q[0] - 60, q[1]) < 4, "near the road's corner: " + q[0] + ", " + q[1]);
    }

    @Test
    void outAndBackEachKeepToTheRight() {
        DriverPath p = straight();
        DriverLane out = DriverLane.of(p, false), back = DriverLane.of(p, true);
        // heading east the right is south (+z); heading west it is north
        double[] o = out.point(out.nearest(50, 10, Double.NaN)), b = back.point(back.nearest(50, 10, Double.NaN));
        assertEquals(10 + DriverLane.LANE, o[1], 0.15, "out: in the lane right of the centre line");
        assertEquals(10 - DriverLane.LANE, b[1], 0.15, "back: in the other lane");
        assertEquals(2 * DriverLane.LANE, o[1] - b[1], 0.3);
        // off the road (the bay, the dock's yard) it drives the middle, and moves over gently
        assertEquals(10, out.point(0)[1], 1e-9);
        double most = 0;
        for (double s = 0; s + 1 <= out.length; s += 1) most = Math.max(most, Math.abs(out.point(s + 1)[1] - out.point(s)[1]));
        assertTrue(most < 0.35, "moving over: at most " + most + " sideways a block");
    }

    @Test
    void theWaysMeetWhereThePhasesChange() {
        for (DriverPath p : new DriverPath[]{straight(), corner(), DriverPath.of(new double[]{0, 64, 0}, null, null, new double[]{0, 64, 300})}) {
            DriverLane out = DriverLane.of(p, false), back = DriverLane.of(p, true);
            double[] start = p.point(0), end = p.point(p.length());
            // DEPART (standing in the bay) -> OUT; OUT -> ARRIVE (standing at the dock) -> BACK; BACK -> PARK (the bay)
            assertEquals(0, Math.hypot(out.point(0)[0] - start[0], out.point(0)[1] - start[2]), 1e-6);
            assertEquals(0, Math.hypot(out.point(out.length)[0] - end[0], out.point(out.length)[1] - end[2]), 1e-6);
            assertEquals(0, Math.hypot(back.point(0)[0] - end[0], back.point(0)[1] - end[2]), 1e-6);
            assertEquals(0, Math.hypot(back.point(back.length)[0] - start[0], back.point(back.length)[1] - start[2]), 1e-6);
            // and the clock's place along one: from the start at its start to the end at its end, never going back
            DriverLane.Profile pace = out.profile(120, 7, 0, 0);
            assertEquals(0, pace.along(0), 1e-9);
            assertEquals(out.length, pace.along(120), 1e-6);
            double was = 0;
            for (double t = 0; t <= 120; t += 0.05) {
                double s = pace.along(t);
                assertTrue(s >= was - 1e-9, "never backwards at " + t);
                assertTrue(s - was < 1, "never a jump at " + t);
                was = s;
            }
        }
    }

    @Test
    void thePaceTakesTheClocksTimeFromAStandstillToOne() {
        DriverLane lane = DriverLane.of(straight(), false);
        for (double seconds : new double[]{15, 40, 300}) {
            DriverLane.Profile pace = lane.profile(seconds, 42, 0, 0);
            // the speeds integrated over the time: the whole way
            double s = 0, dt = 0.01;
            for (double t = 0; t < seconds; t += dt) s += pace.speed(t + dt / 2) * dt;
            assertEquals(lane.length, s, lane.length * 0.01, "the whole way in " + seconds + " s");
            assertEquals(0, pace.speed(0), 1e-9);
            if (seconds >= 40) {   // (a clock in a hurry eases every limit: the run must take its time)
                assertTrue(pace.speed(0.5) < 1.5, "pulling away gently: " + pace.speed(0.5));
                assertTrue(pace.speed(seconds - 0.5) < 1.5, "stopping gently: " + pace.speed(seconds - 0.5));
            }
            assertEquals(0, pace.speed(seconds), 1e-9);
        }
        // a cruise of its own, the same each time for a run
        DriverLane.Profile a = lane.profile(40, 1, 0, 0), b = lane.profile(40, 1, 0, 0), c = lane.profile(40, 2, 0, 0);
        assertEquals(a.along(20), b.along(20), 1e-12);
        assertTrue(Math.abs(a.along(20) - c.along(20)) > 1e-3);
    }

    @Test
    void itSlowsForTheBend() {
        DriverLane lane = DriverLane.of(corner(), false);
        DriverLane.Profile pace = lane.profile(40, 3, Math.toRadians(38), 0);   // (a slow-turning truck: 38 degrees a second)
        double bend = lane.nearest(60, 0, Double.NaN);
        double inBend = Double.MAX_VALUE;
        for (double d = -8; d <= 8; d += 0.5) inBend = Math.min(inBend, pace.speedAt(bend + d));   // (its tightest: about the corner)
        double before = pace.speedAt(bend - 45), after = pace.speedAt(bend + 45);
        assertTrue(inBend < before * 0.9 && inBend < after * 0.9, before + " -> " + inBend + " -> " + after);
        double k = Math.abs(lane.curvature(bend));
        assertTrue(inBend <= Math.sqrt(DriverLane.LATERAL / k) * 1.05, "v <= sqrt(a r)");
    }

    @Test
    void thePilotSteersForItsLaneAndKeepsThePace() {
        DriverLane lane = DriverLane.of(straight(), false);
        double s = lane.nearest(50, 11.3, Double.NaN);
        // heading east (yaw -90) a block left (north) of its lane: steers right (-); a block right: left (+)
        VehicleModule.Autopilot north = DriverPilot.drive(lane, new DriverPilot.Car(50, 10.3, -90, 6, 90, 4), s, s, 6, 0);
        VehicleModule.Autopilot south = DriverPilot.drive(lane, new DriverPilot.Car(50, 12.3, -90, 6, 90, 4), s, s, 6, 0);
        assertTrue(north.steer() < 0 && south.steer() > 0, north.steer() + " / " + south.steer());
        assertTrue(Math.abs(north.steer()) <= DriverPilot.STEER_STEP + 1e-9, "the wheel eased, not snapped");
        // the point ahead behind it (facing back into the dock): a U-turn
        assertEquals(1, Math.abs(DriverPilot.steering(lane, new DriverPilot.Car(50, 11.3, 90, 0, 90, 4), s)), 1e-9);
        // slower than the clock: the throttle; much faster: the brake; behind the clock: a little faster than its pace
        assertTrue(DriverPilot.drive(lane, new DriverPilot.Car(50, 11.3, -90, 2, 90, 4), s, s, 6, 0).throttle() > 0);
        assertTrue(DriverPilot.drive(lane, new DriverPilot.Car(50, 11.3, -90, 12, 90, 4), s, s, 6, 0).brake());
        assertTrue(DriverPilot.target(lane, s, s + 10, 6, 6, 0) > 6);
        assertTrue(DriverPilot.target(lane, s, s - 10, 6, 6, 0) < 6);
        // at the end: stopped
        VehicleModule.Autopilot there = DriverPilot.drive(lane, new DriverPilot.Car(110, 10, -90, 0, 90, 4), lane.length, lane.length, 0, 0);
        assertEquals(0, there.throttle(), 1e-9);
        // the stop ahead braked for in time: a few blocks from the end it is slow
        assertTrue(DriverPilot.target(lane, lane.length - 2, lane.length, 8, 8, 0) < 3);
    }
}
