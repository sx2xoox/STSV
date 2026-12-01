package dev.stsv.economy.driver;

import java.util.ArrayList;
import java.util.List;

/**
 * The way a driver's run is drawn along (README "기사": seen driving the 국도): from where the vehicle stood in the terminal's
 * bay, along the built road to its dock (or straight there when there is none), to the dock's zone. Points with their
 * height when known (a road's surface; NaN: the ground there, read when shown), the way gone to each. Pure (unit-tested).
 */
public record DriverPath(double[] xs, double[] ys, double[] zs, double[] at, double length) {

    /** A place on the way: where, which way it faces (yaw, Minecraft degrees), how far along (blocks). */
    public record Pose(double x, double y, double z, float yaw, double done) {}

    /**
     * The way from start {x, y, z} to end {x, y, z}: through these road points {x, z} with their surface heights (NaN:
     * unknown) when given (from the one nearest the start), else straight. Points closer than half a block are merged.
     */
    public static DriverPath of(double[] start, List<double[]> road, double[] roadY, double[] end) {
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{start[0], start[1], start[2]});
        if (road != null && !road.isEmpty()) {
            boolean reverse = dist2(road.getLast(), start) < dist2(road.getFirst(), start);
            for (int i = 0; i < road.size(); i++) {
                int k = reverse ? road.size() - 1 - i : i;
                double[] p = road.get(k);
                double y = roadY == null || k >= roadY.length ? Double.NaN : roadY[k];
                pts.add(new double[]{p[0], y, p[1]});
            }
        }
        pts.add(new double[]{end[0], end[1], end[2]});
        List<double[]> kept = new ArrayList<>();
        for (double[] p : pts) {
            if (!kept.isEmpty() && Math.hypot(p[0] - kept.getLast()[0], p[2] - kept.getLast()[2]) < 0.5) continue;
            kept.add(p);
        }
        if (kept.size() == 1) kept.add(kept.getFirst().clone());
        int n = kept.size();
        double[] xs = new double[n], ys = new double[n], zs = new double[n], at = new double[n];
        for (int i = 0; i < n; i++) {
            xs[i] = kept.get(i)[0];
            ys[i] = kept.get(i)[1];
            zs[i] = kept.get(i)[2];
            if (i > 0) at[i] = at[i - 1] + Math.hypot(xs[i] - xs[i - 1], zs[i] - zs[i - 1]);
        }
        return new DriverPath(xs, ys, zs, at, at[n - 1]);
    }

    private static double dist2(double[] roadPoint, double[] start) {
        double dx = roadPoint[0] - start[0], dz = roadPoint[1] - start[2];
        return dx * dx + dz * dz;
    }

    /** The place `done` blocks along (clamped), facing the way it goes (backwards: facing the start). y NaN = unknown here. */
    public Pose at(double done, boolean backwards) {
        double s = Math.clamp(done, 0, length);
        double[] p = point(s);
        double[] a = point(Math.max(0, s - 1.5)), b = point(Math.min(length, s + 1.5));
        double dx = b[0] - a[0], dz = b[2] - a[2];
        if (backwards) {
            dx = -dx;
            dz = -dz;
        }
        float yaw = dx == 0 && dz == 0 ? 0 : (float) Math.toDegrees(Math.atan2(-dx, dz));
        return new Pose(p[0], p[1], p[2], yaw, s);
    }

    /** {x, y, z} at s blocks along (y NaN when either end of its stretch has no height). */
    double[] point(double s) {
        int lo = 0, hi = at.length - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (at[mid] <= s) lo = mid;
            else hi = mid;
        }
        double span = at[hi] - at[lo], t = span <= 1e-9 ? 0 : (s - at[lo]) / span;
        double y = Double.isNaN(ys[lo]) || Double.isNaN(ys[hi]) ? Double.NaN : ys[lo] + (ys[hi] - ys[lo]) * t;
        return new double[]{xs[lo] + (xs[hi] - xs[lo]) * t, y, zs[lo] + (zs[hi] - zs[lo]) * t};
    }

    /** The parts of a run by the clock: the phase, how far along (0 = the terminal, 1 = the dock), and whether loaded. */
    public enum Phase { DEPART, OUT, ARRIVE, BACK, PARK }

    public record Moment(Phase phase, double fraction, boolean loaded, double sinceStart, double phaseLength) {}

    /**
     * Where a run is at a time: out from started to sell (a short departure at the terminal first: the driver walks over
     * and gets in; a short stand at the dock last), back from sell to eta (a short parking at the end).
     */
    public static Moment moment(long started, long sell, long eta, long now) {
        long out = Math.max(1, sell - started), back = Math.max(1, eta - sell);
        double depart = Math.min(8000, out * 0.15), arrive = Math.min(5000, out * 0.1), park = Math.min(5000, back * 0.1);
        if (now < sell) {
            double t = now - started;
            if (t < depart) return new Moment(Phase.DEPART, 0, true, Math.max(0, t), depart);
            if (t >= out - arrive) return new Moment(Phase.ARRIVE, 1, true, t - (out - arrive), arrive);
            return new Moment(Phase.OUT, (t - depart) / Math.max(1, out - depart - arrive), true, t - depart, out - depart - arrive);
        }
        double t = now - sell;
        if (t >= back - park) return new Moment(Phase.PARK, 0, false, t - (back - park), park);
        return new Moment(Phase.BACK, 1 - t / Math.max(1, back - park), false, t, back - park);
    }
}
