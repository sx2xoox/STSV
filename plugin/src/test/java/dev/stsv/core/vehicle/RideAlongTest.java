package dev.stsv.core.vehicle;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Riding along with a 기사 (the economy): where a passenger getting off a car that drives itself is put when nothing beside
 * the seat is safe (VehicleSeats#around · firstSafe), and the 레이서 조수석's launch assist (VehicleModule#launchFactor).
 */
class RideAlongTest {

    @Test
    void widerExitsAreRingsNearestFirstNeverTheCarItself() {
        List<double[]> tries = VehicleSeats.around(10.3, 64, -5.7, 4);
        // rings 2, 3, 4: (5² - 3²) + (7² - 5²) + (9² - 7²) cells, three heights each
        assertEquals((16 + 24 + 32) * 3, tries.size());
        double last = 0;
        for (double[] c : tries) {
            double d = Math.max(Math.abs(Math.floor(c[0]) - 10), Math.abs(Math.floor(c[2]) - -6));
            assertTrue(d >= 2, "never within the car's own cell or next to it");
            assertTrue(d >= last - 1e-9, "rings go outwards");
            last = d;
            assertEquals(0.5, c[0] - Math.floor(c[0]), 1e-9);   // a block's centre
        }
        // the first one tried is at the car's height
        assertEquals(64, tries.getFirst()[1], 1e-9);
    }

    @Test
    void theFirstSafeSpotWinsAndNoneIsNull() {
        List<double[]> tries = VehicleSeats.around(0, 70, 0, 3);
        double[] pick = VehicleSeats.firstSafe(tries, c -> c[0] > 2 && c[1] == 70);
        assertEquals(2.5, pick[0], 1e-9);
        assertEquals(70, pick[1], 1e-9);
        assertNull(VehicleSeats.firstSafe(tries, c -> false), "over the void: nowhere, the caller keeps its fallback");
    }

    @Test
    void theLaunchAssistOnlyPullingAwayAndOutOfBends() {
        double top = 20;
        assertEquals(1.15, VehicleModule.launchFactor(0.15, 0, top, 1000), 1e-9);   // from a standstill
        assertEquals(1.15, VehicleModule.launchFactor(0.15, 7.9, top, 1000), 1e-9);  // still pulling away
        assertEquals(1.0, VehicleModule.launchFactor(0.15, 12, top, 1000), 1e-9);    // cruising: nothing
        assertEquals(1.15, VehicleModule.launchFactor(0.15, 12, top, 10), 1e-9);     // just out of a bend
        assertEquals(1.0, VehicleModule.launchFactor(0.15, 18, top, 10), 1e-9);      // near the top: the top speed is the same
        assertEquals(1.0, VehicleModule.launchFactor(0.15, -2, top, 0), 1e-9);       // backing up
        assertEquals(1.0, VehicleModule.launchFactor(0, 0, top, 0), 1e-9);           // no assist
    }

    @Test
    void theAssistIsAnAccelerationOnlyTheTopSpeedStays() {
        VehicleSpec s = VehiclePhysicsTest.car();
        double v = 0, w = 0;
        for (int i = 0; i < 400; i++) {
            v = VehiclePhysics.nextSpeed(v, true, false, s, 1, 1000, 1);
            w = VehiclePhysics.nextSpeed(w, true, false, s, 1, 1000, VehicleModule.launchFactor(0.15, w, s.speed(), 1000));
            if (i == 10) assertTrue(w > v, "quicker off the line");
        }
        assertEquals(v, w, 1e-9);
        assertEquals(s.speed(), w, 1e-9);
    }
}
