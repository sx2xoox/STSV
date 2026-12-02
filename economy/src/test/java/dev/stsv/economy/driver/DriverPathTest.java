package dev.stsv.economy.driver;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The way a driver is drawn along (README "직원"): along the road from the bay to the dock, by the clock. */
class DriverPathTest {

    @Test
    void itFollowsTheRoadFromItsNearEnd() {
        List<double[]> road = new ArrayList<>();
        double[] ys = new double[101];
        for (int i = 0; i <= 100; i++) {
            road.add(new double[]{100 - i, 10});   // given from the dock's end: walked from the start's end
            ys[i] = 64;
        }
        DriverPath p = DriverPath.of(new double[]{100, 70, 0}, road, ys, new double[]{0, 64, 20});
        assertEquals(10 + 100 + 10, p.length(), 1e-6);
        DriverPath.Pose start = p.at(0, false);
        assertEquals(100, start.x(), 1e-9);
        DriverPath.Pose mid = p.at(60, false);
        assertEquals(50, mid.x(), 1e-9);
        assertEquals(10, mid.z(), 1e-9);
        assertEquals(64, mid.y(), 1e-9);
        assertEquals(90, mid.yaw(), 1e-3, "heading -x: yaw 90");
        assertEquals(-90, p.at(60, true).yaw(), 1e-3, "coming back: the other way");
        assertEquals(67, p.at(5, false).y(), 1e-6, "bay to road: between the bay floor and the road's surface (never the roof)");
        assertTrue(Double.isNaN(DriverPath.of(new double[]{0, 64, 0}, null, null, new double[]{0, 90, 300}).at(150, false).y()),
                "no road: the land's height, read when shown (never a floating line)");
        // a road that runs on past both ends is joined and left where it passes nearest
        List<double[]> longRoad = new ArrayList<>();
        double[] ly = new double[401];
        for (int i = 0; i <= 400; i++) {
            longRoad.add(new double[]{i - 100, 10});
            ly[i] = 64;
        }
        DriverPath joined = DriverPath.of(new double[]{100, 70, 0}, longRoad, ly, new double[]{0, 64, 20});
        assertEquals(10 + 100 + 10, joined.length(), 1e-6, "not driven along the road's far stretches");
        // without a road: straight
        DriverPath straight = DriverPath.of(new double[]{0, 64, 0}, null, null, new double[]{0, 64, 300});
        assertEquals(300, straight.length(), 1e-9);
        assertEquals(0, straight.at(150, false).yaw(), 1e-3);
    }

    @Test
    void theClockMakesThePhases() {
        long started = 0, sell = 600_000, eta = 1_200_000;
        assertEquals(DriverPath.Phase.DEPART, DriverPath.moment(started, sell, eta, 1000).phase());
        DriverPath.Moment out = DriverPath.moment(started, sell, eta, 300_000);
        assertEquals(DriverPath.Phase.OUT, out.phase());
        assertTrue(out.fraction() > 0.4 && out.fraction() < 0.6, String.valueOf(out.fraction()));
        assertTrue(out.loaded());
        assertEquals(DriverPath.Phase.ARRIVE, DriverPath.moment(started, sell, eta, 598_000).phase());
        DriverPath.Moment back = DriverPath.moment(started, sell, eta, 900_000);
        assertEquals(DriverPath.Phase.BACK, back.phase());
        assertTrue(back.fraction() > 0.4 && back.fraction() < 0.6);
        assertTrue(!back.loaded());
        assertEquals(DriverPath.Phase.PARK, DriverPath.moment(started, sell, eta, 1_199_000).phase());
        assertEquals(0, DriverPath.moment(started, sell, eta, 2_000_000).fraction(), 1e-9);
    }
}
