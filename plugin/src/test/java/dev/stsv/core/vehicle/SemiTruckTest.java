package dev.stsv.core.vehicle;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 5th-generation semi trucks (content/stsv/items/vehicles_truck5.yml; docs/plans/5세대_최종안.md 4장, docs/admin/truck5_models.md):
 * every head reads with its eight trailer kinds on its fifth wheel, a vehicle's trailer is swapped without touching the
 * head (its payload stays), each brand drives like a semi (turns without a wrong-way swing, backs up to its limit and
 * steers out of it), and the 울렁임 springs ({@link SemiSway}) sway what is drawn as the plan says.
 */
class SemiTruckTest {

    static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("stsv");
    static final List<String> BRANDS = List.of("hangang", "baekdu", "eunha", "taeyang", "baram");
    static final List<String> KINDS = List.of("cargo_flat", "cargo_container", "cold_box", "cold_wing", "vault_armor", "vault_cash", "tank_round", "tank_iso");

    static Map<String, VehicleSpec> shipped() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(PACK.resolve("items/vehicles_truck5.yml").toFile());
        Map<String, VehicleSpec> out = new LinkedHashMap<>();
        for (String b : BRANDS) {
            ConfigurationSection s = y.getConfigurationSection("truck5_" + b + ".vehicle");
            assertNotNull(s, b);
            out.put(b, VehicleSpec.parse(s, "stsv", m -> Files.exists(PACK.resolve("models/" + m + ".bbmodel"))));
        }
        return out;
    }

    @Test
    void everyHeadReadsWithItsEightTrailers() {
        Map<String, double[]> want = Map.of(   // speed, payload, rear axle, fifth wheel from it
                "hangang", new double[]{9, 1100, -1.25, 0.1875}, "baekdu", new double[]{8.5, 1300, -1.5, 0.1875},
                "eunha", new double[]{9, 1250, -1.5625, 0.1875}, "taeyang", new double[]{9.5, 1150, -1.5625, 0.0625},
                "baram", new double[]{9.5, 1050, -1.5, 0.1875});
        for (Map.Entry<String, VehicleSpec> e : shipped().entrySet()) {
            VehicleSpec s = e.getValue();
            double[] w = want.get(e.getKey());
            String b = e.getKey();
            assertEquals(5, s.generation(), b);
            assertEquals(w[0], s.speed(), 1e-9, b + " speed");
            assertEquals(w[0] / 2, s.reverseSpeed(), 1e-9, b + " backs up at half its speed");
            assertEquals(w[1], s.cargo().payload(), 1e-9, b + " payload");
            assertEquals(2, s.seats().size(), b + " two seats");
            assertEquals(1.0, s.stepHeight(), 1e-9, b + " climbs the roads' kerbs like every road vehicle");
            assertTrue(s.height() <= 3.0 + 1e-9, b + " under the roads' tunnels (RoadClearance.HEIGHT)");
            assertTrue(s.width() <= 2.7 && s.length() <= 8.5, b + " within the roads' widest and longest");
            TrainSpec t = s.train();
            SemiSpec semi = s.semi();
            assertNotNull(semi, b);
            assertEquals(KINDS, List.copyOf(semi.kinds().keySet()), b + " the eight trailers");
            assertEquals("cargo_flat", semi.kind(), b + " starts with the flat bed");
            assertEquals(1, t.trailers().size());
            assertEquals(w[2], t.rearAxle(), 1e-9, b + " rear axle");
            assertEquals(4, s.extras().spinners().size(), b + " its rear duals turn with the wheels");
            assertNotNull(semi.cab(), b + " a cab of its own");
            assertTrue(semi.cab().getKey().endsWith("truck5_" + b + "_cab"));
            for (SemiSpec.Kind k : semi.kinds().values()) {
                TrainSpec.Trailer tr = k.trailer();
                assertEquals(w[2] + w[3], tr.hitch().forward(), 1e-9, b + " " + k.id() + " on the fifth wheel");
                assertEquals(1.1875, tr.hitch().up(), 1e-9);
                assertEquals(7.5, tr.tongue(), 1e-9);
                assertEquals(4.5, tr.front(), 1e-9, "the kingpin 4.5 ahead of the trailer's middle");
                assertEquals(-3.0, tr.axle(), 1e-9, "turns about its middle axle");
                assertEquals(11, tr.unit().length(), 1e-9);
                assertEquals(6, tr.unit().wheels().size(), "three axles");
                assertEquals(1.0, tr.unit().stepHeight(), 1e-9, "its inner wheels ride over a bend's kerb");
                assertEquals(540, tr.cargo().slots(), "a bed of 540 slots");
                assertTrue(tr.unit().height() <= 3.0 + 1e-9);
                assertTrue(SemiSpec.GROUPS.contains(k.group()));
            }
            assertEquals(2, semi.ofGroup("general").size());
            assertEquals(2, semi.ofGroup("cold").size());
            assertEquals(2, semi.ofGroup("vault").size());
            assertEquals(2, semi.ofGroup("hazard").size());
            assertTrue(semi.kinds().get("cold_wing").has(SemiSpec.Role.WING));
            assertTrue(semi.kinds().get("vault_cash").has(SemiSpec.Role.BEACON));
            assertEquals(2, semi.kinds().get("vault_cash").parts().size(), "two beacons");
            assertTrue(semi.kinds().get("tank_round").has(SemiSpec.Role.TANK));
            assertTrue(semi.kinds().get("cold_box").has(SemiSpec.Role.STEAM));
            // the whole rig is about 14 - 16 blocks: the head's front to the trailer's rear, laid out straight
            VehiclePhysics.State head = VehiclePhysicsTest.onGround(0.5, 0.5, 0);
            VehiclePhysics.State u = TrainPhysics.straight(head, t).getFirst();
            double rear = u.z - 5.5, front = head.z + s.length() / 2;
            assertTrue(front - rear > 13.5 && front - rear < 17.5, b + " overall " + (front - rear));
            // the models it shows are all in the pack
            for (org.bukkit.NamespacedKey m : s.partModels())
                assertTrue(Files.exists(PACK.resolve("models/" + m.getKey().substring("model/".length()) + ".bbmodel")), b + ": " + m);
        }
    }

    @Test
    void aTrailerIsSwappedWithoutTouchingTheHead() {
        VehicleSpec s = shipped().get("eunha");
        VehicleSpec cold = s.withTrailer("cold_wing");
        assertNotSame(s, cold);
        assertEquals("cold_wing", cold.semi().kind());
        assertEquals("cold_wing", cold.semi().current().id());
        assertTrue(cold.train().trailers().getFirst().model().getKey().endsWith("truck5_box_cold_wing"));
        assertEquals(s.cargo().payload(), cold.cargo().payload(), 1e-9, "the payload is the head's");
        assertEquals(s.cargo().slots(), cold.cargo().slots());
        assertEquals(s.train().reach(), cold.train().reach(), 1e-9, "the chunks it needs do not change");
        assertEquals(s.speed(), cold.speed(), 1e-9);
        assertSame(s, s.withTrailer("no_such_trailer"), "an unknown kind: as it was");
        assertSame(s, s.withTrailer("cargo_flat"), "the same kind: as it was");
        assertEquals("cargo_flat", cold.withTrailer("cargo_flat").semi().kind(), "and back");
        // a vehicle that is no semi takes no trailer
        VehicleSpec tiller = TrainFeelTest.tiller();
        assertSame(tiller, tiller.withTrailer("cold_wing"));
        assertEquals(null, tiller.semi());
    }

    @Test
    void theSemiKeysAreChecked() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(PACK.resolve("items/vehicles_truck5.yml").toFile());
        ConfigurationSection s = y.getConfigurationSection("truck5_hangang.vehicle");
        s.set("semi.default", "nope");
        assertThrows(IllegalArgumentException.class, () -> VehicleSpec.parse(s, "stsv", m -> true), "an unknown default");
        s.set("semi.default", "cargo_flat");
        s.set("semi.trailers.cold_box.group", "frozen");
        assertThrows(IllegalArgumentException.class, () -> VehicleSpec.parse(s, "stsv", m -> true), "an unknown group");
        s.set("semi.trailers.cold_box.group", "cold");
        s.set("semi.trailers.cold_box.hitch", List.of(0.0, 1.0, -1.0));
        assertThrows(IllegalArgumentException.class, () -> VehicleSpec.parse(s, "stsv", m -> true), "a hitch of its own");
        s.set("semi.trailers.cold_box.hitch", null);
        s.set("semi.fifth-wheel", null);
        assertThrows(IllegalArgumentException.class, () -> VehicleSpec.parse(s, "stsv", m -> true), "no fifth wheel");
    }

    // ------------------------------------------------------------------------------------------
    // Driving
    // ------------------------------------------------------------------------------------------

    static final DriveInput WA = new DriveInput(true, false, true, false, false, false);
    static final DriveInput SA = new DriveInput(false, true, true, false, false, false);
    static final DriveInput SD = new DriveInput(false, true, false, true, false, false);

    @Test
    void everyBrandTurnsBacksUpToItsLimitAndSteersOut() {
        for (Map.Entry<String, VehicleSpec> e : shipped().entrySet()) {
            String b = e.getKey();
            VehicleSpec s = e.getValue();
            TrainSpec t = s.train();
            assertTrue(t.reverseLimit() < TrainPhysics.steadyAngle(t, TrainPhysics.tightest(s)), b + ": its reverse limit below its full-lock angle");
            var field = TrainFeelTest.field();
            // full lock forward: never a wrong-way swing, never past its limit, it settles on a circle
            VehiclePhysics.State head = VehiclePhysicsTest.onGround(0.5, 0.5, 0);
            List<VehiclePhysics.State> units = TrainPhysics.straight(head, t);
            float wrong = 0, most = 0;
            for (int i = 0; i < 900; i++) {
                assertTrue(TrainPhysics.step(head, units, WA, s, field, TrainPhysics.Ground.NONE, 10));
                if (i < 120) wrong = Math.max(wrong, VehicleSeats.signed(units.getFirst().yaw));
                most = Math.max(most, Math.abs(TrainPhysics.angle(head, units.getFirst())));
            }
            assertTrue(wrong <= 1, b + ": the trailer swings the wrong way " + wrong);
            assertTrue(most <= t.jackknife() + 0.05, b + ": past its limit " + most);
            assertEquals(s.speed(), head.speed, 0.6, b + ": at about its top speed round the circle");
            // backing up with the wheel turned: it folds to its reverse limit and stops there with a jolt
            head = VehiclePhysicsTest.onGround(0.5, 0.5, 0);
            units = TrainPhysics.straight(head, t);
            boolean jolted = false;
            float folded = 0;
            for (int i = 0; i < 1500; i++) {
                TrainPhysics.step(head, units, SA, s, field, TrainPhysics.Ground.NONE, 10);
                jolted |= head.jackknifed;
                folded = Math.max(folded, Math.abs(TrainPhysics.angle(head, units.getFirst())));
                double[] h = TrainPhysics.hitch(head, t.trailers().getFirst()), a = TrainPhysics.axle(units.getFirst(), t.trailers().getFirst());
                assertEquals(7.5, Math.hypot(h[0] - a[0], h[2] - a[1]), 0.05, b + ": never dragged sideways");
            }
            assertTrue(jolted, b + ": stopped at its limit");
            assertTrue(folded > t.reverseLimit() - 1 && folded <= t.reverseLimit() + 0.5, b + ": folded to " + folded);
            float bent = Math.abs(TrainPhysics.angle(head, units.getFirst())), least = bent;
            for (int i = 0; i < 300; i++) {
                TrainPhysics.step(head, units, SD, s, field, TrainPhysics.Ground.NONE, 10);
                least = Math.min(least, Math.abs(TrainPhysics.angle(head, units.getFirst())));
            }
            assertTrue(least < bent - 5, b + ": steered out backing up (" + bent + " -> " + least + ")");
        }
    }

    @Test
    void turningFeelFollowsTheBrands() {
        Map<String, VehicleSpec> s = shipped();
        // 한강 · 바람 turn best, 은하 in between, 백두 · 태양 worst (the tightest circle at full lock)
        double good = TrainPhysics.tightest(s.get("hangang")), mid = TrainPhysics.tightest(s.get("eunha")), bad = TrainPhysics.tightest(s.get("baekdu"));
        assertTrue(good < mid && mid < bad, good + " " + mid + " " + bad);
        assertEquals(TrainPhysics.tightest(s.get("taeyang")), bad, 0.5);
        assertEquals(TrainPhysics.tightest(s.get("baram")), good, 0.5);
    }

    // ------------------------------------------------------------------------------------------
    // 울렁임 (SemiSway)
    // ------------------------------------------------------------------------------------------

    /** Drives the springs: speed per tick, turns per tick. */
    static SemiSway run(SemiSway w, double[] speeds, double turn, double load, boolean tank, double[] maxCab, double[] maxBody) {
        for (double v : speeds) {
            w.drive(v, turn, 0, load, tank, 1, 1);
            w.step(load);
            maxCab[0] = Math.max(maxCab[0], w.cabPitch());
            maxCab[1] = Math.min(maxCab[1], w.cabPitch());
            maxBody[0] = Math.max(maxBody[0], Math.abs(w.bodyRoll()));
            maxBody[1] = Math.max(maxBody[1], Math.abs(w.bodyPitch()));
        }
        return w;
    }

    @Test
    void theCabDipsOnBrakesTipsBackOnStartsAndLeansOutOfTurns() {
        double[] up = new double[40];
        for (int i = 0; i < up.length; i++) up[i] = Math.min(9, i * 0.075 * 4);   // a hard start
        double[] cab = {0, 0}, body = {0, 0};
        run(new SemiSway(), up, 0, 0, false, cab, body);
        assertTrue(cab[1] < -0.3, "a start tips the cab back (" + cab[1] + ")");
        double[] down = new double[40];
        for (int i = 0; i < down.length; i++) down[i] = Math.max(0, 9 - i * 0.35);   // a hard brake
        SemiSway w = new SemiSway();
        w.drive(9, 0, 0, 0, false, 1, 1);
        cab = new double[]{0, 0};
        run(w, down, 0, 0, false, cab, body);
        assertTrue(cab[0] > 0.3, "a brake dips its nose (" + cab[0] + ")");
        assertTrue(cab[0] <= SemiSway.MAX_CAB);
        // a right turn going forward leans it to the left (+)
        SemiSway turn = new SemiSway();
        double[] steady = new double[30];
        java.util.Arrays.fill(steady, 8);
        turn.drive(8, 0, 0, 0, false, 1, 1);
        double roll = 0;
        for (double v : steady) {
            turn.drive(v, 2.0, 0, 0, false, 1, 1);
            turn.step(0);
            roll = Math.max(roll, turn.cabRoll());
        }
        assertTrue(roll > 0.2, "out of a right turn: to the left (" + roll + ")");
        // it settles once left alone
        for (int i = 0; i < 400 && !turn.settled(); i++) {
            turn.drive(8, 0, 0, 0, false, 1, 1);
            turn.step(0);
        }
        assertTrue(turn.settled(), "still again");
    }

    @Test
    void aFullTrailerSwaysDeeperAndSlowerAndATankSloshesOn() {
        assertTrue(SemiSway.stiffness(1) < SemiSway.stiffness(0), "heavier: softer, slower");
        assertTrue(SemiSway.depth(1) > SemiSway.depth(0), "heavier: deeper");
        double[] speeds = new double[60];
        for (int i = 0; i < speeds.length; i++) speeds[i] = 8;
        double[] cab = {0, 0}, empty = {0, 0}, full = {0, 0};
        SemiSway a = new SemiSway(), b = new SemiSway();
        a.drive(8, 0, 0, 0, false, 1, 1);
        b.drive(8, 0, 0, 1, false, 1, 1);
        run(a, speeds, 2.0, 0, false, cab, empty);
        run(b, speeds, 2.0, 1, false, cab, full);
        assertTrue(full[0] > empty[0], "a full trailer rolls deeper out of a turn: " + full[0] + " > " + empty[0]);
        // the tank: after a hard brake its liquid rocks on after the body has settled
        SemiSway tank = new SemiSway();
        tank.drive(9, 0, 0, 0.5, true, 1, 1);
        for (int i = 0; i < 12; i++) {
            tank.drive(Math.max(0, 9 - (i + 1) * 0.75), 0, 0, 0.5, true, 1, 1);
            tank.step(0.5);
        }
        assertTrue(Math.abs(tank.slosh()) > 0.2, "sloshing after the brake (" + tank.slosh() + ")");
        SemiSway noTank = new SemiSway();
        noTank.drive(9, 0, 0, 0.5, false, 1, 1);
        for (int i = 0; i < 12; i++) {
            noTank.drive(Math.max(0, 9 - (i + 1) * 0.75), 0, 0, 0.5, false, 1, 1);
            noTank.step(0.5);
        }
        assertEquals(0, noTank.slosh(), 1e-12, "nothing sloshes in a box");
        int cabStill = -1, sloshStill = -1;
        for (int i = 0; i < 400; i++) {
            tank.drive(0, 0, 0, 0.5, true, 1, 1);
            tank.step(0.5);
            if (cabStill < 0 && Math.abs(tank.cabPitch()) < 0.02 && Math.abs(tank.bodyPitch()) < 0.02) cabStill = i;
            if (sloshStill < 0 && Math.abs(tank.slosh()) < 0.02) sloshStill = i;
        }
        assertTrue(sloshStill > cabStill, "the liquid rocks on longer than the body (" + sloshStill + " > " + cabStill + ")");
    }

    @Test
    void theAirBrakeHissesOnlyStoppingFromSpeed() {
        SemiSway w = new SemiSway();
        boolean hissed = false;
        for (double v = 0; v <= 6; v += 0.5) hissed |= w.drive(v, 0, 0, 0, false, 1, 1);
        assertFalse(hissed, "not pulling away");
        for (double v = 6; v >= 0; v -= 0.5) hissed |= w.drive(Math.max(0, v), 0, 0, 0, false, 1, 1);
        assertTrue(hissed, "칙: stopped from 6 blocks/s");
        SemiSway slow = new SemiSway();
        boolean h2 = false;
        for (double v = 0; v <= 1.5; v += 0.5) h2 |= slow.drive(v, 0, 0, 0, false, 1, 1);
        for (double v = 1.5; v >= 0; v -= 0.5) h2 |= slow.drive(Math.max(0, v), 0, 0, 0, false, 1, 1);
        assertFalse(h2, "creeping to a stop: no hiss");
    }
}
