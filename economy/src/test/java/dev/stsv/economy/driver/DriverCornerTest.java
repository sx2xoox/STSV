package dev.stsv.economy.driver;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Round a bend a 기사 cuts the corner on the paved road rather than keeping to its lane: a wider turn, a faster one. */
class DriverCornerTest {

    /** A road east 80 blocks, then turning by `degrees` at one point and on 80 more: points a block apart. */
    static DriverPath bend(double degrees) {
        List<double[]> road = new ArrayList<>();
        for (int i = 0; i <= 80; i++) road.add(new double[]{i, 0});
        double a = Math.toRadians(degrees);
        for (int i = 1; i <= 80; i++) road.add(new double[]{80 + i * Math.cos(a), i * Math.sin(a)});
        double[] ys = new double[road.size()];
        java.util.Arrays.fill(ys, 64);
        double[] end = road.getLast();
        return DriverPath.of(new double[]{-10, 64, 0}, road, ys, new double[]{end[0] + 10 * Math.cos(a), 64, end[1] + 10 * Math.sin(a)});
    }

    /** The tightest radius of the lane round the bend (1 / its largest curvature). */
    static double radius(DriverLane lane) {
        double k = 0;
        for (double s = 20; s < lane.length - 20; s += DriverLane.STEP) k = Math.max(k, Math.abs(lane.curvature(s)));
        return 1 / k;
    }

    @Test
    void aRightAngleIsCutWideAndStaysOnTheRoad() {
        for (boolean back : new boolean[]{false, true}) {
            DriverLane lane = DriverLane.of(bend(90), back);
            double r = radius(lane);
            assertTrue(r >= 5.5, "a wide turn (" + r + ")");
            // never off the road: the centre line runs along x (z 0) then along z (x 80)
            for (double s = 15; s < lane.length - 15; s += 0.5) {
                double[] p = lane.point(s);
                double off = Math.min(Math.abs(p[1]) + Math.max(0, p[0] - 80), Math.abs(p[0] - 80) + Math.max(0, -p[1]));
                assertTrue(off <= DriverLane.ROOM + 0.25, "on the road at " + s + " (" + off + ")");
            }
        }
    }
}
