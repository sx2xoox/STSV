package dev.stsv.core.vehicle;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * How an articulated vehicle feels to drive (TrainPhysics, TrainSpec, TrainPose): the driven unit turning about its rear
 * axle (no wrong-way swing of the trailer), the jack-knife limit eased in, backing up stopping at its limit, a semi
 * trailer on a fifth wheel against the kinematic formulas, the trailers' turned collision box and how they are drawn.
 */
class TrainFeelTest {

    static final DriveInput NONE = DriveInput.NONE;
    static final DriveInput A = new DriveInput(false, false, true, false, false, false);
    static final DriveInput WA = new DriveInput(true, false, true, false, false, false);
    static final DriveInput SA = new DriveInput(false, true, true, false, false, false);
    static final DriveInput SD = new DriveInput(false, true, false, true, false, false);

    /** Fifth wheel ahead of the head's rear axle, kingpin to the trailer's tandem axles (blocks). */
    static final double FIFTH = 0.3, KINGPIN = 7.5, WHEELBASE = 4;

    /**
     * A synthetic semi (no such vehicle ships: it exercises the general fifth-wheel physics): a 6-block head (front axle +2, rear axle -2: wheelbase 4) with its fifth wheel 0.3
     * ahead of the rear axle, and a 10.5-block semi-trailer whose kingpin is 7.5 ahead of its tandem axles (+-0.65), its
     * body 8.5 ahead of them and 2 behind.
     */
    static VehicleSpec semi() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("v.body-scale", 2);
        y.set("v.speed", 3);
        y.set("v.reverse-speed", 2);
        y.set("v.acceleration", 3);
        y.set("v.brake", 8);
        y.set("v.turn-rate", 15);
        y.set("v.turn-speed", 3);
        y.set("v.size", List.of(6.0, 2.4, 3.0));
        y.set("v.wheel", "w");
        y.set("v.wheel-radius", 0.5);
        y.set("v.wheels", List.of(
                Map.of("at", List.of(-1.0, 0.5, WHEELBASE / 2), "steer", true), Map.of("at", List.of(1.0, 0.5, WHEELBASE / 2), "steer", true),
                Map.of("at", List.of(-1.0, 0.5, -WHEELBASE / 2)), Map.of("at", List.of(1.0, 0.5, -WHEELBASE / 2))));
        y.set("v.seats", List.of(Map.of("at", List.of(-0.6, 1.6, 2.2))));
        y.set("v.train.jackknife", 75);
        y.set("v.train.slow-from", 0.8);
        y.set("v.train.reverse-limit", 35);
        Map<String, Object> trailer = new java.util.HashMap<>(Map.of("model", "t", "tongue", KINGPIN, "size", List.of(10.5, 2.5, 3.2), "wheel", "w",
                "wheel-radius", 0.5, "overhang", List.of(8.5, 2.0), "step-height", 0.6,
                "wheels", List.of(Map.of("at", List.of(-1.0, 0.5, -0.65)), Map.of("at", List.of(1.0, 0.5, -0.65)),
                        Map.of("at", List.of(-1.0, 0.5, 0.65)), Map.of("at", List.of(1.0, 0.5, 0.65))),
                "cargo", Map.of("slots", 540, "at", List.of(0.0, 1.3, 3.0), "stages", List.of("s1"))));
        trailer.put("fifth-wheel", List.of(0.0, 1.2, FIFTH));
        y.set("v.train.trailers", List.of(trailer));
        return VehicleSpec.parse(y.getConfigurationSection("v"), "t", m -> true);
    }

    static VehiclePhysics.Terrain field() {
        return new VehiclePhysicsTest.Grid().floor(63, -120, 120, -120, 120);
    }

    /** The head's rear axle point (its turning point) {x, z}. */
    static double[] rear(VehiclePhysics.State h, VehicleSpec s) {
        double[] f = VehiclePhysics.forward(h.yaw);
        return new double[]{h.x + f[0] * s.train().rearAxle(), h.z + f[1] * s.train().rearAxle()};
    }

    @Test
    void theSemiSpecReads() {
        VehicleSpec s = semi();
        TrainSpec t = s.train();
        TrainSpec.Trailer tr = t.trailers().getFirst();
        assertEquals(-WHEELBASE / 2, t.rearAxle(), 1e-9, "the head turns about its wheels that do not steer");
        assertEquals(-WHEELBASE / 2 + FIFTH, tr.hitch().forward(), 1e-9, "the fifth wheel, from the rear axle");
        assertEquals(10.5, tr.unit().length(), 1e-9, "its length from its overhangs");
        assertEquals((2.0 - 8.5) / 2, tr.axle(), 1e-9, "its tandem's middle behind its centre");
        assertEquals(tr.axle(), tr.origin(), 1e-9, "its wheels were given from the axle");
        assertEquals(4, tr.unit().wheels().size(), "two axles");
        assertEquals(0.6, tr.unit().stepHeight(), 1e-9, "a semi steps up half blocks only");
        assertEquals(35, t.reverseLimit(), 1e-9);
        assertTrue(t.reverseLimit() < TrainPhysics.steadyAngle(t, TrainPhysics.tightest(s)), "below its full-lock angle: it can steer out backing up");
        assertTrue(tr.unit().extras().oriented(), "a turned collision box");
        assertTrue(t.reach() > KINGPIN + 2 + 1.7, "reaches past its rear");
        // laid out straight: the axle a kingpin's length behind the fifth wheel
        VehiclePhysics.State head = VehiclePhysicsTest.onGround(0.5, 0.5, 0);
        VehiclePhysics.State u = TrainPhysics.straight(head, t).getFirst();
        double[] a = TrainPhysics.axle(u, tr);
        assertEquals(0.5 + tr.hitch().forward() - KINGPIN, a[1], 1e-9);
        assertEquals(a[1] - tr.axle(), u.z, 1e-9, "its centre ahead of its axle");
    }

    @Test
    void theSemiNeverSwingsTheWrongWayAndSettlesAsTheFormulaSays() {
        VehicleSpec s = semi();
        TrainSpec.Trailer tr = s.train().trailers().getFirst();
        var t = field();
        VehiclePhysics.State head = VehiclePhysicsTest.onGround(0.5, 0.5, 0);
        List<VehiclePhysics.State> units = TrainPhysics.straight(head, s.train());
        float wrong = 0;
        for (int i = 0; i < 1200; i++) {
            assertTrue(TrainPhysics.step(head, units, WA, s, t, TrainPhysics.Ground.NONE, 10));
            if (i < 120) wrong = Math.max(wrong, VehicleSeats.signed(units.getFirst().yaw));   // a left turn makes yaws smaller
        }
        assertTrue(wrong <= 1, "the trailer never swings out the wrong way first (" + wrong + ")");
        assertEquals(3, head.speed, 1e-6, "at its top speed");

        // the steady circle: the head's rear axle on R1 = v / yaw rate; the trailer at the kinematic angle and off-tracking
        double omega = Math.toRadians(s.turnRate());
        double r1 = head.speed / omega, rk = Math.hypot(r1, FIFTH);
        double expected = Math.toDegrees(Math.asin(KINGPIN / rk) - Math.atan(FIFTH / r1));
        assertEquals(expected, TrainPhysics.steadyAngle(s.train(), r1), 1e-9);
        float angle = Math.abs(TrainPhysics.angle(head, units.getFirst()));
        assertEquals(expected, angle, 1.0, "the articulation of a steady turn");
        assertTrue(angle < s.train().slowFrom() * s.train().jackknife(), "well within its limit: not eased");

        double[] p = rear(head, s), f = VehiclePhysics.forward(head.yaw);
        double[] left = {f[1], -f[0]};   // left of the way it faces (a left turn's centre is there): (fz, -fx)
        double[] o = {p[0] + left[0] * r1, p[1] + left[1] * r1};
        assertEquals(r1, Math.hypot(p[0] - o[0], p[1] - o[1]), 1e-9);
        double[] a = TrainPhysics.axle(units.getFirst(), tr);
        double r2 = Math.hypot(a[0] - o[0], a[1] - o[1]);
        double offTracking = r1 - Math.sqrt(r1 * r1 + FIFTH * FIFTH - KINGPIN * KINGPIN);
        assertEquals(offTracking, r1 - r2, 0.1, "the trailer's axles run inside the head's: R1 - sqrt(R1^2 + c^2 - L2^2)");
        // after a full circle more, it is still on that circle (no drift)
        for (int i = 0; i < 500; i++) TrainPhysics.step(head, units, WA, s, t, TrainPhysics.Ground.NONE, 10);
        assertEquals(expected, Math.abs(TrainPhysics.angle(head, units.getFirst())), 1.0);
    }

    @Test
    void theSemiBackingUpStopsAtItsLimit() {
        VehicleSpec s = semi();
        TrainSpec.Trailer tr = s.train().trailers().getFirst();
        var t = field();
        VehiclePhysics.State head = VehiclePhysicsTest.onGround(0.5, 0.5, 0);
        List<VehiclePhysics.State> units = TrainPhysics.straight(head, s.train());
        float most = 0;
        boolean jolted = false;
        double x = 0, z = 0;
        int still = 0;
        for (int i = 0; i < 1500; i++) {
            TrainPhysics.step(head, units, SA, s, t, TrainPhysics.Ground.NONE, 10);
            most = Math.max(most, Math.abs(TrainPhysics.angle(head, units.getFirst())));
            jolted |= head.jackknifed;
            // never dragged sideways: the trailer always faces its kingpin
            double[] h = TrainPhysics.hitch(head, tr), a = TrainPhysics.axle(units.getFirst(), tr);
            assertEquals(KINGPIN, Math.hypot(h[0] - a[0], h[2] - a[1]), 0.03);
            assertEquals(0, TrainPhysics.wanted(head, units.getFirst(), tr) - TrainPhysics.angle(head, units.getFirst()), 0.05, "facing its kingpin");
            if (head.jackknifed) {
                assertEquals(0, head.speed, 1e-9, "stopped there");
                if (Math.abs(head.x - x) + Math.abs(head.z - z) < 1e-9) still++;
            }
            x = head.x;
            z = head.z;
        }
        assertTrue(jolted, "it reached the limit backing up and stopped with a jolt");
        assertTrue(most > 34 && most <= 35 + 0.5, "folded to its reverse limit and no further (" + most + ")");
        assertTrue(still > 100, "it stays stopped while the keys say so");
        // steering the other way while backing up straightens it again
        float bent = Math.abs(TrainPhysics.angle(head, units.getFirst()));
        for (int i = 0; i < 200; i++) TrainPhysics.step(head, units, SD, s, t, TrainPhysics.Ground.NONE, 10);
        assertTrue(Math.abs(TrainPhysics.angle(head, units.getFirst())) < bent - 5, "steered out of it backing up");
    }

    /** The shipped 경운기 (power tiller): its driver sits on the trailer. */
    static VehicleSpec tiller() {
        return VehicleFarmContentTest.shipped().get("power_tiller");
    }

    @Test
    void theTillersDriverIsNotSwungTheWrongWay() {
        VehicleSpec s = tiller();
        var t = field();
        for (double v : new double[]{1, 2, 5}) {
            VehiclePhysics.State head = VehiclePhysicsTest.onGround(0.5, 0.5, 0);
            List<VehiclePhysics.State> units = TrainPhysics.straight(head, s.train());
            float wrong = 0, turned = 0;
            for (int i = 0; i < 40; i++) {
                head.speed = v;
                TrainPhysics.step(head, units, A, s, t, TrainPhysics.Ground.NONE, 10);
                wrong = Math.max(wrong, VehicleSeats.signed(units.getFirst().yaw));
                turned = Math.min(turned, VehicleSeats.signed(units.getFirst().yaw));
            }
            assertTrue(wrong <= 1, v + " b/s: the bed (and its driver) swings at most a degree the wrong way (" + wrong + ", was 4.7)");
            assertTrue(turned < -5, v + " b/s: and then the right way");
        }
    }

    @Test
    void theTillersFullLockIsNotThrottledUntilNearItsLimit() {
        VehicleSpec s = tiller();
        TrainSpec train = s.train();
        assertEquals(60, train.jackknife(), 1e-9);
        var t = field();
        VehiclePhysics.State head = VehiclePhysicsTest.onGround(0.5, 0.5, 0);
        List<VehiclePhysics.State> units = TrainPhysics.straight(head, train);
        float most = 0;
        for (int i = 0; i < 300; i++) {
            head.speed = 2;
            VehiclePhysics.State probe = TrainPhysics.copy(head);
            probe.speed = VehiclePhysics.nextSpeed(head.speed, false, false, s, 1, 10);
            float turn = VehiclePhysics.trainTurn(probe, A, s);
            float scale = TrainPhysics.turnScale(probe, units.getFirst(), s, turn);
            float angle = Math.abs(TrainPhysics.angle(head, units.getFirst()));
            if (angle < train.jackknife() - 4) assertTrue(scale >= 0.8, "full lock at " + angle + " degrees: " + scale);
            TrainPhysics.step(head, units, A, s, t, TrainPhysics.Ground.NONE, 10);
            float after = Math.abs(TrainPhysics.angle(head, units.getFirst()));
            assertTrue(after <= train.jackknife() + 0.05, "never past the limit (" + after + ")");
            assertTrue(after - angle < 4, "no snap");
            most = Math.max(most, after);
        }
        assertTrue(most > train.jackknife() - 1, "it bends all the way to its new limit (" + most + ", the old limiter settled at 33)");
    }

    @Test
    void theTillerBacksUpToItsLimitAndStops() {
        VehicleSpec s = tiller();
        var t = field();
        VehiclePhysics.State head = VehiclePhysicsTest.onGround(0.5, 0.5, 0);
        List<VehiclePhysics.State> units = TrainPhysics.straight(head, s.train());
        int jolts = 0;
        for (int i = 0; i < 200; i++) {
            TrainPhysics.step(head, units, SA, s, t, TrainPhysics.Ground.NONE, 10);
            if (head.jackknifed) jolts++;
            assertTrue(Math.abs(TrainPhysics.angle(head, units.getFirst())) <= s.train().reverseLimit() + 0.5);
        }
        assertTrue(jolts > 0, "stopped at the limit");
        assertEquals(0, head.speed, 1e-9);
        // driving off forward straightens it
        for (int i = 0; i < 100; i++) TrainPhysics.step(head, units, new DriveInput(true, false, false, false, false, false), s, t,
                TrainPhysics.Ground.NONE, 10);
        assertTrue(Math.abs(TrainPhysics.angle(head, units.getFirst())) < 10);
        assertFalse(head.jackknifed);
    }

    @Test
    void everyShippedTrainCanSteerOutBackingUpAndDoesNotSwingWildly() {
        var pack = java.nio.file.Path.of(System.getProperty("stsv.content")).resolve("stsv");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(pack.resolve("items/vehicles_farm.yml").toFile());
        int trains = 0;
        for (String id : y.getKeys(false)) {
            if (!y.isConfigurationSection(id + ".vehicle.train")) continue;
            VehicleSpec s = VehicleSpec.parse(y.getConfigurationSection(id + ".vehicle"), "stsv", m -> true);
            TrainSpec t = s.train();
            trains++;
            assertTrue(t.reverseLimit() < TrainPhysics.steadyAngle(t, TrainPhysics.tightest(s)), id + ": its reverse limit below its full-lock angle");
            // pulling off into a full-lock turn at walking pace: the first trailer swings the wrong way by little
            var g = field();
            VehiclePhysics.State head = VehiclePhysicsTest.onGround(0.5, 0.5, 0);
            List<VehiclePhysics.State> units = TrainPhysics.straight(head, t);
            float wrong = 0;
            for (int i = 0; i < 60; i++) {
                head.speed = 2;
                TrainPhysics.step(head, units, A, s, g, TrainPhysics.Ground.NONE, 10);
                wrong = Math.max(wrong, VehicleSeats.signed(units.getFirst().yaw));
            }
            assertTrue(wrong < 8, id + ": swings the wrong way " + wrong);
        }
        assertEquals(4, trains, "the ox cart, the tiller, the combine, the tractor");
    }

    @Test
    void aTrailerInWaterSlowsTheTrain() {
        VehicleSpec s = tiller();
        var g = new VehiclePhysicsTest.Grid().floor(63, -20, 20, -20, 20);
        VehiclePhysics.State head = VehiclePhysicsTest.onGround(0.5, 0.5, 0);
        List<VehiclePhysics.State> units = TrainPhysics.straight(head, s.train());
        // water under the bed only: the whole train goes at the water's pace
        VehiclePhysics.Terrain wet = new VehiclePhysics.Terrain() {
            @Override
            public void boxes(double a, double b, double c, double d, double e, double f, List<double[]> out) {
                g.boxes(a, b, c, d, e, f, out);
            }

            @Override
            public VehiclePhysics.Medium medium(int x, int y, int z) {
                return z < -1 && y == 64 ? VehiclePhysics.Medium.WATER : VehiclePhysics.Medium.AIR;
            }
        };
        assertEquals(0.4, TrainPhysics.towedSlowdown(s, units, wet), 1e-9);
        assertEquals(1, TrainPhysics.towedSlowdown(s, units, g), 1e-9);
    }

    // ------------------------------------------------------------------------------------------
    // The turned collision box
    // ------------------------------------------------------------------------------------------

    @Test
    void aTrailerOnTheSlantClearsAPostItsBoxClears() {
        VehicleSpec s = tiller();
        VehicleSpec u = s.train().trailers().getFirst().unit();
        var t = VehiclePhysicsTest.flat();
        t.block(2, 64, 0);   // a post x 2..3, z 0..1: its corner (2, 0) is the nearest point to a bed on its -x -z side
        float yaw = 45;
        double[] f = VehiclePhysics.forward(yaw);
        double[] left = {f[1], -f[0]};   // (+x +z here)
        double hw = u.squareSize() / 2;
        // the bed turned 45 degrees, its left side 0.1 short of the post's corner
        double cx = 2 - left[0] * (hw + 0.1), cz = 0 - left[1] * (hw + 0.1);
        assertFalse(VehiclePhysics.collides(cx, 64, cz, yaw, u, t), "the turned box clears it");
        // an axis-aligned square of the same size (the old footprint) would have stood in it
        assertTrue(cx + hw > 2 && cz + hw > 0, "a square would have reached it");
        // moved 0.2 towards it, it is in it
        assertTrue(VehiclePhysics.collides(cx + left[0] * 0.2, 64, cz + left[1] * 0.2, yaw, u, t), "its side in the post");
        // and a move towards it stops at its side
        List<double[]> box = VehiclePhysics.footprint(cx, 64, cz, yaw, u);
        double[] m = VehiclePhysics.collide(box, 0.5, 0, 0, t);
        assertTrue(m[0] < 0.5 - 1e-6 && m[0] > 0.05, "clipped at its side (" + m[0] + ")");
        List<double[]> moved = VehiclePhysics.footprint(cx + m[0], 64, cz, yaw, u);
        List<double[]> obs = new java.util.ArrayList<>();
        t.boxes(0, 64, -2, 4, 65, 3, obs);
        for (double[] o : obs) assertFalse(VehiclePhysics.overlaps(moved.getFirst(), o), "never into the post");
        assertFalse(VehiclePhysics.collides(cx + m[0], 64, cz, yaw, u, t));
        // and it may slide along it (a move along its side is not stopped)
        double[] along = VehiclePhysics.collide(moved, f[0] * 0.3, 0, 0, t);
        assertEquals(f[0] * 0.3, along[0], 1e-9, "sliding back along its side");
    }

    // ------------------------------------------------------------------------------------------
    // How a trailer is drawn
    // ------------------------------------------------------------------------------------------

    @Test
    void aTrailersFrontStaysOnItsHitchAndAStepUpIsEasedIn() {
        // the hitch a block above the bed's tongue (the head drove up a step): its front tipped up to it
        double tongue = 1.78;
        double p = TrainPose.pitch(65.47, 64.47, tongue);
        assertEquals(Math.toDegrees(Math.asin(1 / tongue)), p, 1e-9);
        assertEquals(65.47, TrainPose.pitchedUp(64, new VehicleSpec.Vec(0, 0.47, tongue), 0, 0.47, p), 1e-6, "the tongue's end at the hitch");
        assertEquals(0, TrainPose.pitch(64.47, 64.47, tongue), 1e-9, "level ground: level");
        assertEquals(TrainPose.MAX_PITCH, TrainPose.pitch(70, 64, tongue), 1e-9, "never past what it can show");
        // a block's step up in one tick is drawn over a few, never above where it is
        double lag = TrainPose.lag(0, 1.0);
        assertTrue(lag < -0.3 && lag > -1, "first tick: still well below (" + lag + ")");
        int ticks = 1;
        while (lag != 0) {
            double next = TrainPose.lag(lag, 0);
            assertTrue(next > lag && next <= 0, "it rises, never above");
            lag = next;
            ticks++;
        }
        assertTrue(ticks >= 3 && ticks <= 6, "over a few ticks (" + ticks + ")");
        assertEquals(0, TrainPose.lag(0, 0.25), 1e-9, "a slope or a slab's half step is followed as it is");
        assertEquals(0, TrainPose.lag(-0.6, -1), 1e-9, "going down again catches up at once");
    }

    @Test
    void theNewKeysAreChecked() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("v.speed", 3);
        y.set("v.reverse-speed", 2);
        y.set("v.acceleration", 3);
        y.set("v.brake", 8);
        y.set("v.turn-rate", 20);
        y.set("v.turn-speed", 3);
        y.set("v.size", List.of(6.0, 2.4, 3.0));
        y.set("v.wheel", "w");
        y.set("v.wheel-radius", 0.5);
        y.set("v.seats", List.of(Map.of("at", List.of(0.0, 1.6, 2.0))));
        Map<String, Object> trailer = new java.util.HashMap<>(Map.of("model", "t", "tongue", 13.0, "size", List.of(10.5, 2.5, 3.2), "wheel", "w",
                "wheel-radius", 0.5, "hitch", List.of(0.0, 1.0, -1.7), "wheels", List.of(Map.of("at", List.of(0.0, 0.5, 0.0)))));
        y.set("v.train.trailers", List.of(trailer));
        assertThrows(IllegalArgumentException.class, () -> VehicleSpec.parse(y.getConfigurationSection("v"), "t", m -> true), "tongue over 12");
        trailer.put("tongue", 12.0);
        y.set("v.train.trailers", List.of(trailer));
        VehicleSpec ok = VehicleSpec.parse(y.getConfigurationSection("v"), "t", m -> true);
        assertEquals(0, ok.train().rearAxle(), 1e-9, "no wheels that do not steer: its centre");
        assertEquals(ok.train().jackknife(), ok.train().reverseLimit(), 1e-9, "backing up to the same limit by default");
        y.set("v.train.reverse-limit", 80);
        assertThrows(IllegalArgumentException.class, () -> VehicleSpec.parse(y.getConfigurationSection("v"), "t", m -> true), "reverse limit over the limit");
        y.set("v.train.reverse-limit", null);
        y.set("v.train.rear-axle", -3.5);
        assertThrows(IllegalArgumentException.class, () -> VehicleSpec.parse(y.getConfigurationSection("v"), "t", m -> true), "rear axle off the head");
        y.set("v.train.rear-axle", null);
        trailer.put("fifth-wheel", List.of(0.0, 1.0, 0.3));
        y.set("v.train.trailers", List.of(trailer));
        assertThrows(IllegalArgumentException.class, () -> VehicleSpec.parse(y.getConfigurationSection("v"), "t", m -> true), "hitch and fifth wheel both");
        trailer.remove("hitch");
        trailer.put("overhang", List.of(1.0, 0.2));
        trailer.put("wheels", List.of(Map.of("at", List.of(0.0, 0.5, -3.0))));
        y.set("v.train.trailers", List.of(trailer));
        assertThrows(IllegalArgumentException.class, () -> VehicleSpec.parse(y.getConfigurationSection("v"), "t", m -> true), "an axle off its body");
    }
}
