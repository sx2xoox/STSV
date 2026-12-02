package dev.stsv.core.minigame.bowling;

import java.util.ArrayList;
import java.util.List;

/**
 * 궤적 그리기: the line a bowler drew over the lane ({@link Stroke}) turned into a ball the lane's physics can really
 * roll. Pure Java, deterministic, quick enough for the server's main thread (well under a millisecond).
 *
 * <p>The ball leaves from where the bowler stands (that is fixed); what is searched is where it is aimed and how much it
 * hooks. Of all the paths {@link Physics#trace} makes from there at the reference speed, the one whose distance from the
 * drawn points is least (the sum of the squares of the sideways gaps at the points' own distances down the lane): a
 * coarse grid over the whole range of aim and hook, then three finer grids round the best so far. A wild line still
 * gets the nearest path there is.</p>
 */
public final class PathFit {

    /** the least a line must run down the lane to count (blocks) */
    public static final double MIN_LENGTH = 6.0;
    /** a new point must be this much further down the lane than the last */
    public static final double STEP = 0.05;
    /** how far outside the lane's edges a point may lie (the gutters) */
    public static final double SIDE = 1.0;
    /** the speed the line is fitted at: a ball thrown at medium power */
    public static final double SPEED = Lane.speed(0.5);
    /** at most this many of the line's points are used (evenly picked) */
    static final int SAMPLES = 24;
    static final int GRID = 13, FINE = 5, ROUNDS = 3;

    /** The ball that fits: its aim (radians), its hook, and how far off the drawn line it is (root mean square, blocks). */
    public record Fit(double angle, double hook, double error) {
        /** That ball let go at x with this speed. */
        public Throw ball(double x, double speed) {
            return new Throw(x, angle, speed, hook).legal();
        }
    }

    /** The line being drawn: points on the lane (x across, z down it), each further down the lane than the last. */
    public static final class Stroke {
        private final List<double[]> points = new ArrayList<>();

        /**
         * A point the bowler looks at. Taken when it is past the foul line, on the lane or its gutters (kept inside
         * them otherwise) and further down the lane than the last one. Returns whether it was taken.
         */
        public boolean add(double x, double z) {
            if (!(z >= 0) || z > Lane.LENGTH || Double.isNaN(x)) return false;
            if (!points.isEmpty() && z < points.getLast()[1] + STEP) return false;
            points.add(new double[]{Math.clamp(x, -SIDE, Lane.WIDTH + SIDE), z});
            return true;
        }

        public List<double[]> points() {
            return points;
        }

        public int size() {
            return points.size();
        }

        /** How far down the lane the line runs. */
        public double length() {
            return points.size() < 2 ? 0 : points.getLast()[1] - points.getFirst()[1];
        }

        public boolean longEnough() {
            return length() >= MIN_LENGTH;
        }
    }

    private PathFit() {}

    /** The ball let go at x that follows this line best, or null when the line is too short. */
    public static Fit fit(Stroke stroke, double x) {
        if (!stroke.longEnough()) return null;
        List<double[]> pts = stroke.points();
        int n = Math.min(SAMPLES, pts.size());
        double[] zs = new double[n], xs = new double[n];
        for (int i = 0; i < n; i++) {
            double[] p = pts.get(n == 1 ? 0 : (int) Math.round(i * (pts.size() - 1) / (double) (n - 1)));
            xs[i] = p[0];
            zs[i] = p[1];
        }
        double x0 = Lane.releaseX(x);
        double bestA = 0, bestH = 0, best = Double.MAX_VALUE;
        double spanA = Lane.MAX_AIM, spanH = Throw.MAX_HOOK;
        int grid = GRID;
        for (int round = 0; round <= ROUNDS; round++) {
            double midA = bestA, midH = bestH;
            for (int i = 0; i < grid; i++) {
                double a = Math.clamp(midA + spanA * (2.0 * i / (grid - 1) - 1), -Lane.MAX_AIM, Lane.MAX_AIM);
                for (int j = 0; j < grid; j++) {
                    double h = Math.clamp(midH + spanH * (2.0 * j / (grid - 1) - 1), -Throw.MAX_HOOK, Throw.MAX_HOOK);
                    double e = error(x0, a, h, zs, xs);
                    if (e < best) {
                        best = e;
                        bestA = a;
                        bestH = h;
                    }
                }
            }
            // the next grid: as wide as two cells of this one
            spanA = spanA * 2 / (grid - 1);
            spanH = spanH * 2 / (grid - 1);
            grid = FINE;
        }
        return new Fit(bestA, bestH, Math.sqrt(best / n));
    }

    private static double error(double x0, double angle, double hook, double[] zs, double[] xs) {
        double[] at = Physics.trace(new Throw(x0, angle, SPEED, hook), zs);
        double sum = 0;
        for (int i = 0; i < zs.length; i++) {
            double d = at[i] - xs[i];
            sum += d * d;
        }
        return sum;
    }
}
