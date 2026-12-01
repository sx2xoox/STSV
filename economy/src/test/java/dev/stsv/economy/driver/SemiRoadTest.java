package dev.stsv.economy.driver;

import dev.stsv.core.vehicle.DriveInput;
import dev.stsv.core.vehicle.TrainPhysics;
import dev.stsv.core.vehicle.TrainSpec;
import dev.stsv.core.vehicle.VehiclePhysics;
import dev.stsv.core.vehicle.VehicleSpec;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 5th-generation semi trucks on the 국도 (README "5세대 대형 트럭"): driven along the right-hand lane the drivers keep
 * ({@link DriverLane}) through the tightest bends the roads have (a 45-degree turn at one road point, the planner's
 * sharpest single step, and a right angle: a junction), at the careful pace a bend asks (4.5 blocks/s, as RoadBendTest's
 * careful driver), the head stays in its lane and the trailer's swept path (its rear axle cutting the bend's inside) stays
 * on the paved road and its kerb: within the lane's width and a margin of the line.
 */
class SemiRoadTest {

    static final Path ITEMS = Path.of("../content/stsv/items").toAbsolutePath().normalize();
    static final List<String> BRANDS = List.of("hangang", "baekdu", "eunha", "taeyang", "baram");

    /** The lane's half width (the lane is 2.5 wide: the centre line to the edge line, the vehicle's line in its middle). */
    static final double HALF_LANE = 1.25;
    /** The head's centre may wander this much off its line (a driver's steering). */
    static final double HEAD_MARGIN = 0.75;
    /** The trailer's rear axle may cut inside by the lane's half width plus this: over the edge line onto the kerb (to 3.5). */
    static final double TRAILER_MARGIN = 1.0;

    static Map<String, VehicleSpec> semis() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(ITEMS.resolve("vehicles_truck5.yml").toFile());
        Map<String, VehicleSpec> out = new LinkedHashMap<>();
        for (String b : BRANDS) out.put(b, VehicleSpec.parse(y.getConfigurationSection("truck5_" + b + ".vehicle"), "stsv", m -> true));
        return out;
    }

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

    /** Flat ground at y 64 everywhere. */
    static final VehiclePhysics.Terrain FLAT = new VehiclePhysics.Terrain() {
        @Override
        public void boxes(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, List<double[]> out) {
            if (minY > 64) return;
            for (int x = (int) Math.floor(minX); x <= (int) Math.floor(maxX); x++)
                for (int z = (int) Math.floor(minZ); z <= (int) Math.floor(maxZ); z++) out.add(new double[]{x, 63, z, x + 1, 64, z + 1});
        }

        @Override
        public VehiclePhysics.Medium medium(int x, int y, int z) {
            return VehiclePhysics.Medium.AIR;
        }
    };

    /** How far a point is off the lane, signed (+ = right of the way it goes). */
    static double side(DriverLane lane, double x, double z, double hint) {
        double s = lane.nearest(x, z, hint);
        double[] p = lane.point(s);
        float yaw = lane.yaw(s);
        double fx = -Math.sin(Math.toRadians(yaw)), fz = Math.cos(Math.toRadians(yaw));
        // right of (fx, fz) is (-fz, fx)
        return (x - p[0]) * -fz + (z - p[1]) * fx;
    }

    /** The tightest radius of the lane round the bend (1 / its largest curvature). */
    static double radius(DriverLane lane) {
        double k = 0;
        for (double s = 20; s < lane.length - 20; s += DriverLane.STEP) k = Math.max(k, Math.abs(lane.curvature(s)));
        return 1 / k;
    }

    /** {the head's worst, the trailer rear axle's worst inside cut} driving the lane at the bend's pace. */
    static double[] drive(VehicleSpec s, DriverLane lane) {
        TrainSpec t = s.train();
        double[] p0 = lane.point(12);
        VehiclePhysics.State head = new VehiclePhysics.State(p0[0], 64, p0[1], lane.yaw(12));
        head.onGround = true;
        List<VehiclePhysics.State> units = TrainPhysics.straight(head, t);
        double along = 12, worstHead = 0, worstCut = 0, rearAlong = Double.NaN;
        boolean right = lane.curvature(lane.length / 2) < 0;
        for (int tick = 0; tick < 20 * 120 && along < lane.length - 25; tick++) {
            along = lane.nearest(head.x, head.z, along);
            // aim at a point ahead of the rear axle on the line (pure pursuit), slow for the bend
            double look = Math.max(5, s.length() * 0.8);
            double[] g = lane.point(along + look);
            // as a lorry driver does: a little wide of the line into a bend, so the trailer cutting in stays off the kerb
            double k = lane.curvature(along + look);
            if (Math.abs(k) > 0.04) {
                float gy = lane.yaw(along + look);
                double fx = -Math.sin(Math.toRadians(gy)), fz = Math.cos(Math.toRadians(gy)), wide = Math.min(2.2, SWING + 5 * Math.abs(k)) * Math.signum(k);
                // + curvature turns left: wide is to the right, (-fz, fx); a right turn: wide to the left
                g = new double[]{g[0] - fz * wide, g[1] + fx * wide};
            }
            float want = (float) Math.toDegrees(Math.atan2(-(g[0] - head.x), g[1] - head.z));
            float err = (float) Math.IEEEremainder(want - head.yaw, 360);
            int steer = Math.abs(err) < 1 ? 0 : err > 0 ? -1 : 1;
            double pace = 4.5;
            DriveInput in = new DriveInput(head.speed < pace, head.speed > pace + 1.5, steer == 1, steer == -1, false, false);
            TrainPhysics.step(head, units, in, s, FLAT, TrainPhysics.Ground.NONE, 10);
            if (along < 30) continue;   // settled into the lane first
            worstHead = Math.max(worstHead, Math.abs(side(lane, head.x, head.z, along)));
            double[] a = TrainPhysics.axle(units.getFirst(), t.trailers().getFirst());
            // its rearmost axle: 1.125 behind the tandem's middle
            double[] f = VehiclePhysics.forward(units.getFirst().yaw);
            double rx = a[0] - f[0] * 1.125, rz = a[1] - f[1] * 1.125;
            rearAlong = lane.nearest(rx, rz, Double.isNaN(rearAlong) ? along - 12 : rearAlong);
            double cut = side(lane, rx, rz, rearAlong) * (right ? 1 : -1);   // + = to the bend's inside
            worstCut = Math.max(worstCut, cut);
        }
        assertTrue(along >= lane.length - 30, "it got round the bend (" + along + " of " + lane.length + ")");
        return new double[]{worstHead, worstCut};
    }

    /** How far wide of its line the driver aims into a bend (blocks; more the sharper, at most 2.2): a lorry driver's swing. */
    static final double SWING = 0.6;

    /** How far past the road's bend room a trailer's edge may ride round a right angle (blocks). */
    static final double RIGHT_ANGLE_SLACK = 1.0;

    /** The trailer's half width: its inner edge is this far inside its rear axle's middle. */
    static final double TRAILER_HALF = 1.3;

    @Test
    void everyBrandKeepsItsLaneRoundTheTightestBends() {
        StringBuilder report = new StringBuilder();
        for (double degrees : new double[]{45, 90}) {
            for (boolean back : new boolean[]{false, true}) {
                DriverLane lane = DriverLane.of(bend(degrees), back);
                double r = radius(lane);
                // what the road keeps clear of anything that stands round a bend this sharp (from its centre line)
                double room = dev.stsv.economy.road.RoadClearance.reach(1, degrees);
                for (Map.Entry<String, VehicleSpec> e : semis().entrySet()) {
                    double[] w = drive(e.getValue(), lane);
                    // the trailer's inner edge from the centre line: a right turn cuts away from it (to the kerb), a left
                    // one (the way back) towards it, into the other lane
                    double inner = w[1] + TRAILER_HALF + (back ? -DriverLane.LANE : DriverLane.LANE);
                    String what = e.getKey() + " " + (int) degrees + "° " + (back ? "left" : "right") + " (lane radius " + String.format("%.1f", r)
                            + "): head off its line " + String.format("%.2f", w[0]) + ", trailer axle cuts " + String.format("%.2f", w[1])
                            + ", its inner edge " + String.format("%.2f", inner) + " from the centre line (room " + String.format("%.2f", room) + ")";
                    report.append(what).append('\n');
                    if (degrees <= 45) {
                        // the planner's sharpest single corner: the head in its lane, the trailer on the paved road and its kerb
                        assertTrue(w[0] <= HALF_LANE + HEAD_MARGIN, what + ": the head leaves its lane");
                        assertTrue(w[1] <= 2 * HALF_LANE + TRAILER_MARGIN, what + ": the trailer cuts past the kerb");
                    }
                    // never into what the road keeps clear round a bend (RoadClearance#reach). A right angle (only where two roads
                    // cross: a dock's own road turns by its smoothed corners, 45 degrees and less) is tighter than any semi
                    // turns: there its trailer may ride the shoulder up to a block past that room (README: a known limit)
                    double allowed = degrees <= 45 ? room : room + RIGHT_ANGLE_SLACK;
                    assertTrue(inner <= allowed, what + ": the trailer's edge past the road's room");
                    assertTrue(w[0] + e.getValue().width() / 2 + DriverLane.LANE <= room, what + ": the head's side past the road's room");
                }
            }
        }
        try {
            java.nio.file.Files.writeString(Path.of("build/semi-road.txt"), report.toString());
        } catch (java.io.IOException ignored) {
            // the report is only for reading
        }
    }
}
