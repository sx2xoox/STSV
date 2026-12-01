package dev.stsv.economy.driver;

import dev.stsv.core.vehicle.TrainPhysics;
import dev.stsv.core.vehicle.VehicleModule;
import dev.stsv.core.vehicle.VehiclePhysics;
import dev.stsv.core.vehicle.VehicleSpec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A 기사 at the wheel of a semi (README "기사"): with its analog wheel and pedal (TrainPhysics with the pilot's steer) it
 * keeps to its lane without weaving and keeps the clock's pace, so someone riding along is never moved to catch up.
 */
class SemiPilotTest {

    @Test
    void aSemiKeepsItsLaneAndTheClock() {
        for (var e : SemiRoadTest.semis().entrySet()) {
            VehicleSpec s = e.getValue();
            DriverLane lane = DriverLane.of(SemiRoadTest.bend(45), false);
            // the clock: a run at about two thirds of its top speed
            double seconds = lane.length / (s.speed() * 0.6);
            DriverLane.Profile pace = lane.profile(seconds, 3, Math.toRadians(s.turnRate()), s.speed());
            double[] p0 = lane.point(0);
            VehiclePhysics.State head = new VehiclePhysics.State(p0[0], 64, p0[1], lane.yaw(0));
            head.onGround = true;
            List<VehiclePhysics.State> units = TrainPhysics.straight(head, s.train());
            double along = 0, steer = 0, worstBehind = 0, worstSide = 0;
            int flips = 0;
            double lastSign = 0;
            int ticks = (int) Math.ceil(seconds * 20) + 200;
            for (int tick = 0; tick < ticks; tick++) {
                double sec = tick / 20.0;
                along = lane.nearest(head.x, head.z, along);
                double clock = pace.along(sec), plan = pace.speed(sec);
                DriverPilot.Car car = new DriverPilot.Car(head.x, head.z, head.yaw, head.speed, s.turnRate(), s.turnSpeed());
                VehicleModule.Autopilot a = DriverPilot.drive(lane, car, along, clock, plan, steer);
                steer = a.steer();
                double wheels = head.steer;
                head.steer = Math.signum(a.steer()) * VehiclePhysics.MAX_STEER;
                TrainPhysics.step(head, units, a.input(head.speed), s, SemiRoadTest.FLAT, TrainPhysics.Ground.NONE, 20, 1, 1,
                        Math.max(0.05, a.throttle()), (float) Math.abs(a.steer()));
                head.steer = wheels;
                if (sec < 3 || sec > seconds) continue;
                worstBehind = Math.max(worstBehind, clock - along);
                if (along > 20 && along < lane.length - 20) worstSide = Math.max(worstSide, Math.abs(SemiRoadTest.side(lane, head.x, head.z, along)));
                // weaving: the wheel swinging from one side to the other on the straights
                double k = Math.abs(lane.curvature(along));
                if (k < 0.01 && Math.abs(steer) > 0.15) {
                    double sign = Math.signum(steer);
                    if (lastSign != 0 && sign != lastSign) flips++;
                    lastSign = sign;
                }
            }
            String name = e.getKey();
            assertTrue(worstBehind < 25, name + ": kept the clock (worst " + worstBehind + " blocks behind)");
            assertTrue(worstSide < 1.6, name + ": kept its lane (worst " + worstSide + ")");
            assertTrue(flips <= 4, name + ": no weaving (" + flips + " swings)");
            assertTrue(along > lane.length - 3, name + ": arrived (" + along + " of " + lane.length + ")");
        }
    }
}
