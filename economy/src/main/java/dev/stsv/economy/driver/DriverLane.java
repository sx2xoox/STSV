package dev.stsv.economy.driver;

import java.util.Random;

/**
 * The line a 기사 drives along one way of a run (README "직원"), as a person would: the road's centre line (a point a
 * block, its bends turning at a point) smoothed into curves, kept to the right-hand lane (Korea drives on the right; out
 * and back each in its own lane), into and out of it gently at the terminal's bay and the dock's yard, which are driven
 * along the middle. Points every {@link #STEP} blocks with their heading and curvature. And when it is where by the clock
 * ({@link Profile}): pulling away gently, slower round bends, braking to a stop at the end, a cruise that wanders a little,
 * the whole way in exactly the time the run gives it. Pure (unit-tested).
 */
public final class DriverLane {

    /** Blocks between two points of the line. */
    static final double STEP = 0.5;
    /**
     * How far right of the centre line the middle of the vehicle runs (RoadSection: the dashed centre line ±0.5, the lane
     * to ±1.5, the edge line to ±2.5; RoadClearance#LANE_EDGE 2.0 the furthest out): the middle of the lane.
     */
    static final double LANE = 1.3;
    /** Over how many blocks after joining the road (and before leaving it) the vehicle moves over into its lane. */
    static final double BLEND = 8;
    /** How much the centre line is smoothed (a gaussian, blocks): a bend turning at a point is driven as a curve. */
    static final double SMOOTH = 3;
    /** How far either side of the centre line the vehicle's middle may run (the edge line at 2.5, less half a car). */
    static final double ROOM = 1.6;
    /** And the lane's line once moved over. */
    static final double SMOOTH_LANE = 2;

    final double[] xs, zs, at, curve, hint, road;
    final double length;

    private DriverLane(double[] xs, double[] zs, double[] at, double[] curve, double[] hint, double[] road) {
        this.xs = xs;
        this.zs = zs;
        this.at = at;
        this.curve = curve;
        this.hint = hint;
        this.road = road;
        this.length = at[at.length - 1];
    }

    /** The way out (back = false: from the bay to the dock) or back (from the dock to the bay) along this path, in its lane. */
    public static DriverLane of(DriverPath p, boolean back) {
        double raw = p.length();
        int n = Math.max(2, (int) Math.ceil(raw / STEP) + 1);
        double[] x = new double[n], z = new double[n], w = new double[n], y = new double[n], on = new double[n];
        for (int i = 0; i < n; i++) {
            double s = Math.min(raw, i * STEP * (raw / Math.max(1e-9, (n - 1) * STEP)));
            double r = back ? raw - s : s;
            double[] q = p.point(r);
            x[i] = q[0];
            y[i] = q[1];
            z[i] = q[2];
            w[i] = onRoad(p, r);
            on[i] = !Double.isNaN(p.roadFrom()) && r >= p.roadFrom() - 1e-9 && r <= p.roadTo() + 1e-9 ? 1 : 0;
        }
        double[] sx = smooth(x, SMOOTH / STEP), sz = smooth(z, SMOOTH / STEP);
        // over to the right of the way it goes: (-dz, dx) is right of (dx, dz) (x east, z south)
        double[] ox = new double[n], oz = new double[n];
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
            double dx = sx[b] - sx[a], dz = sz[b] - sz[a], l = Math.hypot(dx, dz);
            double off = l < 1e-9 ? 0 : LANE * w[i] / l;
            ox[i] = sx[i] - dz * off;
            oz[i] = sz[i] + dx * off;
        }
        // round a bend it does not keep to its lane: it uses the whole paved road (ROOM either side of the centre line), wide
        // in, the inside at the bend, wide out, as a person drives an empty road: the line bent least (FAIR)
        double[][] c = fair(ox, oz, x, z, w);
        double[] cx = c[0], cz = c[1];
        // its points evened out along it again (the inside of a bend bunches them) and smoothed once more
        DriverLane even = resample(cx, cz, y, on);
        double[] fx = smooth(even.xs, SMOOTH_LANE / STEP), fz = smooth(even.zs, SMOOTH_LANE / STEP);
        return resample(fx, fz, even.hint, even.road);
    }

    /** Every how many points the line is bent least (coarse: a bend's swing takes few rounds), and how many rounds. */
    static final int FAIR_EVERY = 8, FAIR_ROUNDS = 6000;
    /** How strongly the line is drawn back to its lane (a share a round). */
    static final double KEEP_RIGHT = 0.0005;

    /**
     * The line (x, z every STEP) made to bend as little as it can (its fourth differences eased away, a thin rod's shape)
     * while staying within ROOM × w of the road's centre line (rx, rz as laid); where w is 0 (the yards) it stays put.
     */
    static double[][] fair(double[] x, double[] z, double[] rx, double[] rz, double[] w) {
        // coarse first (a bend's whole swing), then finer (the inside of the bend, a point at its tightest)
        double[][] c = fair(x, z, x, z, rx, rz, w, FAIR_EVERY, FAIR_ROUNDS);
        return fair(c[0], c[1], x, z, rx, rz, w, 2, FAIR_ROUNDS / 3);
    }

    private static double[][] fair(double[] x, double[] z, double[] lxs, double[] lzs, double[] rx, double[] rz, double[] w, int every, int rounds) {
        int n = x.length;
        int m = (n - 1) / every + 1;
        if (m < 5) return new double[][]{x, z};
        int[] idx = new int[m];
        for (int i = 0; i < m; i++) idx[i] = Math.min(n - 1, i * every);
        idx[m - 1] = n - 1;
        double[] cx = new double[m], cz = new double[m], room = new double[m], lx = new double[m], lz = new double[m];
        for (int i = 0; i < m; i++) {
            cx[i] = x[idx[i]];
            cz[i] = z[idx[i]];
            lx[i] = lxs[idx[i]];
            lz[i] = lzs[idx[i]];
            room[i] = (ROOM - 0.4) * w[idx[i]];   // (the smoothing after cuts in a little more)
        }
        double[] nx = new double[m], nz = new double[m];
        // (the rod's stiffness grows as the fourth power of how close its points are: the pull back to the lane with it)
        double keep = KEEP_RIGHT * Math.pow((double) every / FAIR_EVERY, 4);
        for (int round = 0; round < rounds; round++) {
            for (int i = 0; i < m; i++) {
                nx[i] = cx[i];
                nz[i] = cz[i];
                if (i < 2 || i > m - 3 || room[i] <= 1e-6) continue;
                // (and drawn back to its lane a little: on a long straight it keeps right)
                nx[i] += -0.1 * (cx[i - 2] - 4 * cx[i - 1] + 6 * cx[i] - 4 * cx[i + 1] + cx[i + 2]) + keep * (lx[i] - cx[i]);
                nz[i] += -0.1 * (cz[i - 2] - 4 * cz[i - 1] + 6 * cz[i] - 4 * cz[i + 1] + cz[i + 2]) + keep * (lz[i] - cz[i]);
            }
            double[] t = cx;
            cx = nx;
            nx = t;
            t = cz;
            cz = nz;
            nz = t;
            if (round % 10 == 9 || round == rounds - 1) {
                for (int i = 0; i < m; i++) {
                    double[] q = hold(cx[i], cz[i], rx, rz, idx[i], room[i]);
                    cx[i] = q[0];
                    cz[i] = q[1];
                }
            }
        }
        // back to every STEP (straight between the coarse points; smoothed after)
        double[] ox = new double[n], oz = new double[n];
        for (int k = 0; k < m - 1; k++) {
            int a = idx[k], b = idx[k + 1];
            for (int i = a; i <= b; i++) {
                double f = b == a ? 0 : (double) (i - a) / (b - a);
                ox[i] = cx[k] + (cx[k + 1] - cx[k]) * f;
                oz[i] = cz[k] + (cz[k + 1] - cz[k]) * f;
            }
        }
        return new double[][]{ox, oz};
    }

    /** (x, z) pulled back to within room of the centre line (rx, rz) near point near, if it is further. */
    static double[] hold(double x, double z, double[] rx, double[] rz, int near, double room) {
        int n = rx.length;
        double best = Double.MAX_VALUE, bx = x, bz = z;
        for (int j = Math.max(0, near - 36); j < Math.min(n - 1, near + 36); j++) {
            double ax = rx[j], az = rz[j], dx = rx[j + 1] - ax, dz = rz[j + 1] - az, l2 = dx * dx + dz * dz;
            double f = l2 < 1e-12 ? 0 : Math.clamp(((x - ax) * dx + (z - az) * dz) / l2, 0, 1);
            double px = ax + dx * f, pz = az + dz * f, d = Math.hypot(x - px, z - pz);
            if (d < best) {
                best = d;
                bx = px;
                bz = pz;
            }
        }
        if (best <= room) return new double[]{x, z};
        double k = best < 1e-9 ? 0 : room / best;
        return new double[]{bx + (x - bx) * k, bz + (z - bz) * k};
    }

    /** How far over into its lane the vehicle is at r blocks along the path (0 off the road, 1 on it, eased between). */
    static double onRoad(DriverPath p, double r) {
        if (Double.isNaN(p.roadFrom())) return 0;
        double in = (r - p.roadFrom()) / BLEND, out = (p.roadTo() - r) / BLEND;
        return ease(Math.clamp(Math.min(in, out), 0, 1));
    }

    private static double ease(double t) {
        return t * t * (3 - 2 * t);
    }

    /** A gaussian of sigma points over the line, its ends kept where they are (mirrored through them: a straight end stays straight). */
    static double[] smooth(double[] v, double sigma) {
        int n = v.length;
        if (n < 3 || sigma <= 0) return v.clone();
        int k = (int) Math.ceil(sigma * 3);
        double[] g = new double[k + 1];
        double sum = 0;
        for (int j = 0; j <= k; j++) {
            g[j] = Math.exp(-j * j / (2 * sigma * sigma));
            sum += j == 0 ? g[j] : 2 * g[j];
        }
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double acc = 0;
            for (int j = -k; j <= k; j++) acc += g[Math.abs(j)] * mirrored(v, i + j);
            out[i] = acc / sum;
        }
        out[0] = v[0];
        out[n - 1] = v[n - 1];
        return out;
    }

    private static double mirrored(double[] v, int i) {
        int n = v.length;
        if (i < 0) return 2 * v[0] - v[Math.min(n - 1, -i)];
        if (i >= n) return 2 * v[n - 1] - v[Math.max(0, 2 * (n - 1) - i)];
        return v[i];
    }

    /** The line again with its points every STEP blocks along it, their curvature (1 / radius, + = turning left). */
    private static DriverLane resample(double[] x, double[] z, double[] y, double[] on) {
        int n = x.length;
        double[] s = new double[n];
        for (int i = 1; i < n; i++) s[i] = s[i - 1] + Math.hypot(x[i] - x[i - 1], z[i] - z[i - 1]);
        double len = s[n - 1];
        int m = Math.max(2, (int) Math.ceil(len / STEP) + 1);
        double[] rx = new double[m], rz = new double[m], ra = new double[m], ry = new double[m], ro = new double[m];
        int j = 0;
        for (int i = 0; i < m; i++) {
            double t = Math.min(len, len * i / (m - 1));
            while (j < n - 2 && s[j + 1] < t) j++;
            double span = s[j + 1] - s[j], f = span < 1e-9 ? 0 : (t - s[j]) / span;
            rx[i] = x[j] + (x[j + 1] - x[j]) * f;
            rz[i] = z[j] + (z[j + 1] - z[j]) * f;
            ry[i] = Double.isNaN(y[j]) || Double.isNaN(y[j + 1]) ? (Double.isNaN(y[j]) ? y[j + 1] : y[j]) : y[j] + (y[j + 1] - y[j]) * f;
            ra[i] = t;
            ro[i] = f < 0.5 ? on[j] : on[j + 1];
        }
        double[] k = new double[m];
        for (int i = 1; i < m - 1; i++) {
            double h0 = Math.atan2(rz[i] - rz[i - 1], rx[i] - rx[i - 1]), h1 = Math.atan2(rz[i + 1] - rz[i], rx[i + 1] - rx[i]);
            double turn = Math.IEEEremainder(h1 - h0, Math.PI * 2), d = (ra[i + 1] - ra[i - 1]) / 2;
            // atan2(z, x) grows turning from east towards south: clockwise seen from above, a right turn; left is +
            k[i] = d < 1e-9 ? 0 : -turn / d;
        }
        if (m > 2) {
            k[0] = k[1];
            k[m - 1] = k[m - 2];
        }
        return new DriverLane(rx, rz, ra, k, ry, ro);
    }

    /** {x, z} at s blocks along (clamped). */
    public double[] point(double s) {
        double t = Math.clamp(s, 0, length);
        int i = index(t);
        int j = Math.min(xs.length - 1, i + 1);
        double span = at[j] - at[i], f = span < 1e-9 ? 0 : (t - at[i]) / span;
        return new double[]{xs[i] + (xs[j] - xs[i]) * f, zs[i] + (zs[j] - zs[i]) * f};
    }

    /** The road's surface height near s (NaN: off the road, the ground there): where to look for the surface. */
    public double hint(double s) {
        return hint[index(Math.clamp(s, 0, length))];
    }

    /** The point at or before s. */
    int index(double s) {
        int lo = 0, hi = at.length - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (at[mid] <= s) lo = mid;
            else hi = mid;
        }
        return at[hi] <= s ? hi : lo;
    }

    /** The heading at s as Minecraft's yaw (degrees: 0 south, 90 west), from the line a little either side. */
    public float yaw(double s) {
        double[] a = point(s - 0.75), b = point(s + 0.75);
        double dx = b[0] - a[0], dz = b[1] - a[1];
        return dx == 0 && dz == 0 ? 0 : (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** The curvature at s (1 / radius, + = left). */
    public double curvature(double s) {
        return curve[index(Math.clamp(s, 0, length))];
    }

    /**
     * How far along the line (blocks) the point nearest (x, z) is, looking from hint (blocks along) back a few blocks and
     * ahead further (a vehicle is never far from where it was a tick ago); hint NaN: the whole line.
     */
    public double nearest(double x, double z, double hint) {
        int from = 0, to = xs.length - 2;
        if (!Double.isNaN(hint)) {
            from = Math.max(0, index(Math.max(0, hint - 6)));
            to = Math.min(xs.length - 2, index(Math.min(length, hint + 30)));
        }
        double best = Double.MAX_VALUE, bestS = 0;
        for (int i = from; i <= Math.max(from, to); i++) {
            int j = Math.min(xs.length - 1, i + 1);
            double ax = xs[i], az = zs[i], dx = xs[j] - ax, dz = zs[j] - az, l2 = dx * dx + dz * dz;
            double f = l2 < 1e-12 ? 0 : Math.clamp(((x - ax) * dx + (z - az) * dz) / l2, 0, 1);
            double px = ax + dx * f - x, pz = az + dz * f - z, d = px * px + pz * pz;
            if (d < best) {
                best = d;
                bestS = at[i] + (at[j] - at[i]) * f;
            }
        }
        return bestS;
    }

    // ------------------------------------------------------------------------------------------
    // Pace
    // ------------------------------------------------------------------------------------------

    /** Pulling away and speeding up (blocks/s²): gently. */
    static final double ACCEL = 1.2;
    /** Slowing down (blocks/s²): for a bend, the dock, the bay. */
    static final double BRAKE = 1.6;
    /** Round a bend no faster than this sideways (blocks/s²): v ≤ √(a·r). */
    static final double LATERAL = 3.5;
    /** In the bay and the dock's yard (off the road) no faster than this (blocks/s). */
    static final double YARD = 4;
    /** How much the cruise wanders (each way, a share of it), and over how far (blocks). */
    static final double WANDER = 0.07, WANDER_SHORT = 0.04;

    /** The fastest a vehicle may go at each point for the line's shape (bends, the yards); ∞ = no limit. */
    double[] limits(double yawRate, double top) {
        int n = xs.length;
        double[] lim = new double[n];
        for (int i = 0; i < n; i++) {
            double k = Math.abs(curve[i]), v = Double.POSITIVE_INFINITY;
            if (k > 1e-4) {
                v = Math.sqrt(LATERAL / k);
                if (yawRate > 0) v = Math.min(v, 0.8 * yawRate / k);   // never faster than it can turn
            }
            if (top > 0) v = Math.min(v, top);
            lim[i] = v;
        }
        return lim;
    }

    /**
     * The pace of a drive along this line taking seconds (the run's clock), seed: the run (a cruise of its own, the same
     * each time it is worked out). yawRate: how fast the vehicle can turn at speed (radians/s; 0: no limit); top: its top
     * speed (blocks/s; 0: none).
     */
    public Profile profile(double seconds, long seed, double yawRate, double top) {
        return Profile.of(this, Math.max(0.05, seconds), seed, yawRate, top);
    }

    /** A drive's speed at each point (blocks/s) and when it passes it (seconds from the start): from a standstill to one. */
    public static final class Profile {
        final double[] v, t;
        final double seconds, length;
        final double[] at;

        private Profile(double[] v, double[] t, double[] at, double seconds) {
            this.v = v;
            this.t = t;
            this.at = at;
            this.seconds = seconds;
            this.length = at[at.length - 1];
        }

        static Profile of(DriverLane lane, double seconds, long seed, double yawRate, double top) {
            int n = lane.at.length;
            double[] wander = new double[n];
            Random r = new Random(seed * 0x9E3779B97F4A7C15L + 17);
            double l1 = 60 + 60 * r.nextDouble(), l2 = 22 + 20 * r.nextDouble(), p1 = r.nextDouble() * 7, p2 = r.nextDouble() * 7;
            for (int i = 0; i < n; i++) {
                double s = lane.at[i];
                wander[i] = 1 + WANDER * Math.sin(Math.PI * 2 * s / l1 + p1) + WANDER_SHORT * Math.sin(Math.PI * 2 * s / l2 + p2);
            }
            double[] shape = lane.limits(yawRate, top);
            double[] yard = new double[n];
            for (int i = 0; i < n; i++) yard[i] = lane.road[i] > 0 ? Double.POSITIVE_INFINITY : YARD;   // the bay, the dock's yard
            double grow = 1;
            double[] v = null;
            // a clock that wants it faster than the limits allow: they are all eased (the run must take its time)
            for (int tries = 0; tries < 30; tries++) {
                v = speeds(lane, shape, yard, wander, 200, grow);
                if (time(lane.at, v) <= seconds) break;
                grow *= 1.5;
            }
            double lo = 1e-4, hi = 200;
            for (int it = 0; it < 60; it++) {
                double mid = (lo + hi) / 2;
                if (time(lane.at, speeds(lane, shape, yard, wander, mid, grow)) > seconds) lo = mid;
                else hi = mid;
            }
            v = speeds(lane, shape, yard, wander, hi, grow);
            double[] t = new double[n];
            for (int i = 1; i < n; i++) t[i] = t[i - 1] + segment(lane.at[i] - lane.at[i - 1], v[i - 1], v[i]);
            // exactly the clock's time: the last bit of the search scaled away
            double total = t[n - 1];
            if (total > 1e-9 && Double.isFinite(total)) {
                double f = seconds / total;
                for (int i = 0; i < n; i++) {
                    t[i] *= f;
                    v[i] /= f;
                }
            }
            return new Profile(v, t, lane.at, seconds);
        }

        /** Speeds for a cruise: under every limit (grown by grow), from a standstill and to one, never faster or slower than ACCEL / BRAKE allow. */
        private static double[] speeds(DriverLane lane, double[] shape, double[] yard, double[] wander, double cruise, double grow) {
            int n = lane.at.length;
            double[] v = new double[n];
            for (int i = 0; i < n; i++) v[i] = Math.min(cruise * wander[i], Math.min(shape[i], yard[i]) * grow);
            v[0] = 0;
            v[n - 1] = 0;
            double a = ACCEL * grow * grow, b = BRAKE * grow * grow;
            for (int i = 1; i < n; i++) v[i] = Math.min(v[i], Math.sqrt(v[i - 1] * v[i - 1] + 2 * a * (lane.at[i] - lane.at[i - 1])));
            for (int i = n - 2; i >= 0; i--) v[i] = Math.min(v[i], Math.sqrt(v[i + 1] * v[i + 1] + 2 * b * (lane.at[i + 1] - lane.at[i])));
            return v;
        }

        private static double segment(double ds, double v0, double v1) {
            if (ds <= 0) return 0;
            double avg = (v0 + v1) / 2;
            return avg < 1e-9 ? 1e9 : ds / avg;
        }

        private static double time(double[] at, double[] v) {
            double t = 0;
            for (int i = 1; i < at.length; i++) t += segment(at[i] - at[i - 1], v[i - 1], v[i]);
            return t;
        }

        /** How far along (blocks) at this many seconds from the start (the speed changing evenly between two points). */
        public double along(double sec) {
            if (sec <= 0) return 0;
            if (sec >= seconds) return length;
            int i = find(sec);
            double dt = t[i + 1] - t[i], tau = sec - t[i];
            if (dt <= 1e-12) return at[i];
            if (v[i] + v[i + 1] < 1e-12) return at[i] + (at[i + 1] - at[i]) * tau / dt;   // (a line too short to have a pace)
            double s = v[i] * tau + (v[i + 1] - v[i]) * tau * tau / (2 * dt);
            return Math.min(at[i + 1], at[i] + s);
        }

        /** The speed (blocks/s) at this many seconds from the start. */
        public double speed(double sec) {
            if (sec <= 0 || sec >= seconds) return 0;
            int i = find(sec);
            double dt = t[i + 1] - t[i];
            return dt <= 1e-12 ? v[i] : v[i] + (v[i + 1] - v[i]) * (sec - t[i]) / dt;
        }

        /** The speed (blocks/s) planned at s blocks along. */
        public double speedAt(double s) {
            if (s <= 0 || s >= length) return 0;
            int lo = 0, hi = at.length - 1;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (at[mid] <= s) lo = mid;
                else hi = mid;
            }
            double span = at[hi] - at[lo];
            return span < 1e-12 ? v[lo] : v[lo] + (v[hi] - v[lo]) * (s - at[lo]) / span;
        }

        private int find(double sec) {
            int lo = 0, hi = t.length - 1;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (t[mid] <= sec) lo = mid;
                else hi = mid;
            }
            return lo;
        }

        public double seconds() {
            return seconds;
        }

        public double length() {
            return length;
        }
    }
}
