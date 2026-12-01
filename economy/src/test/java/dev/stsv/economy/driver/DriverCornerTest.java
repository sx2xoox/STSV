package dev.stsv.economy.driver;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Round a bend a 기사 cuts the corner on the paved road rather than keeping to its lane: a wider turn, a faster one. */
class DriverCornerTest {

    @Test
    void aRightAngleIsCutWideAndStaysOnTheRoad() {
        for (boolean back : new boolean[]{false, true}) {
            DriverLane lane = DriverLane.of(SemiRoadTest.bend(90), back);
            double r = SemiRoadTest.radius(lane);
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
