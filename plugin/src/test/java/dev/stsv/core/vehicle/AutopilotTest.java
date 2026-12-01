package dev.stsv.core.vehicle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A driven look-alike's controls (VehicleModule#spawnDriven: the economy's 기사): keys as a player's, the wheel analog. */
class AutopilotTest {

    @Test
    void itsControlsAreKeys() {
        VehicleModule.Autopilot go = new VehicleModule.Autopilot(0.5, false, 0.4, false);
        assertTrue(go.input(3).forward());
        assertTrue(go.input(3).left());
        assertEquals(0.4f, go.turnScale(), 1e-6);
        assertEquals(0.5, go.accelScale(), 1e-9);
        // braking stops at a standstill: S held then would back it up
        assertTrue(VehicleModule.Autopilot.STOP.input(2).backward());
        assertFalse(VehicleModule.Autopilot.STOP.input(0).backward());
        assertTrue(new VehicleModule.Autopilot(0, false, 1, true).input(0).backward(), "backing up when asked");
        // out of range or not a number: nothing wild
        VehicleModule.Autopilot odd = new VehicleModule.Autopilot(Double.NaN, false, 7, false);
        assertEquals(0, odd.throttle(), 1e-9);
        assertEquals(1, odd.steer(), 1e-9);
        // the front wheels turn to the analog angle a few degrees a tick
        assertEquals(VehiclePhysics.STEER_SPEED, go.wheels(0), 1e-9);
        assertEquals(0.4 * VehiclePhysics.MAX_STEER, go.wheels(0.4 * VehiclePhysics.MAX_STEER + 1), 1e-9);
    }

    @Test
    void aHalfWheelTurnsHalfAsFast() {
        VehiclePhysicsTest.Grid g = new VehiclePhysicsTest.Grid().floor(63, -40, 40, -40, 40);
        VehicleSpec car = VehiclePhysicsTest.car();
        float[] turned = new float[2];
        double[] steers = {1, 0.5};
        for (int k = 0; k < 2; k++) {
            VehiclePhysics.State st = new VehiclePhysics.State(0.5, 64, 0.5, 0);
            st.onGround = true;
            st.speed = 6;
            VehicleModule.Autopilot a = new VehicleModule.Autopilot(0.3, false, steers[k], false);
            for (int t = 0; t < 10; t++)
                VehiclePhysics.step(st, a.input(st.speed), car, g, 20, a.turnScale(), 1, 20, 1, a.accelScale());
            turned[k] = VehicleSeats.signed(st.yaw);
            assertEquals(64, st.y, 1e-6, "on the ground");
        }
        assertTrue(turned[0] < 0 && turned[1] < 0, "left: a smaller yaw");
        assertEquals(turned[0] / 2, turned[1], 0.5);
    }
}
