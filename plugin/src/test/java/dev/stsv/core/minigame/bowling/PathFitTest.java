package dev.stsv.core.minigame.bowling;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 궤적 그리기: a drawn line becomes the ball that follows it; short lines are refused, wild ones still give a ball, quickly. */
class PathFitTest {

    /** A line drawn along this ball's own path, a point every `step` blocks from z0 to z1, each off by up to `noise`. */
    private static PathFit.Stroke along(Throw t, double z0, double z1, double step, double noise, Random r) {
        int n = (int) Math.floor((z1 - z0) / step) + 1;
        double[] zs = new double[n];
        for (int i = 0; i < n; i++) zs[i] = z0 + i * step;
        double[] xs = Physics.trace(t, zs);
        PathFit.Stroke s = new PathFit.Stroke();
        for (int i = 0; i < n; i++) assertTrue(s.add(xs[i] + (r == null ? 0 : (r.nextDouble() * 2 - 1) * noise), zs[i]));
        return s;
    }

    /** The widest gap between two balls' paths from the foul line to the head pin. */
    private static double gap(Throw a, Throw b) {
        double[] zs = new double[41];
        for (int i = 0; i < zs.length; i++) zs[i] = 0.5 + i * (Lane.HEAD_Z - 0.5) / 40;
        double[] xa = Physics.trace(a, zs), xb = Physics.trace(b, zs);
        double worst = 0;
        for (int i = 0; i < zs.length; i++) worst = Math.max(worst, Math.abs(xa[i] - xb[i]));
        return worst;
    }

    @Test
    void aLineAlongARealPathGivesThatBallBack() {
        Random r = new Random(4);
        double[][] balls = {{2.5, 0, 0}, {3.4, -2.5, -2.2}, {1.2, 3, 1.4}, {4.2, -5, 3}, {0.8, 1, -0.6}, {2.9, -1, -3}, {2.0, 2.2, 2.6}};
        for (double[] b : balls) {
            Throw truth = new Throw(b[0], Math.toRadians(b[1]), PathFit.SPEED, b[2]);
            // exactly on the path
            PathFit.Fit clean = PathFit.fit(along(truth, 1, 20, 0.5, 0, null), truth.x());
            assertEquals(b[1], Math.toDegrees(clean.angle()), 0.15, "aim of " + truth);
            assertEquals(b[2], clean.hook(), 0.15, "hook of " + truth);
            assertTrue(clean.error() < 0.02, "error " + clean.error());
            // a shaky hand: every point up to 0.08 off
            PathFit.Fit shaky = PathFit.fit(along(truth, 1, 20, 0.4, 0.08, r), truth.x());
            assertEquals(b[1], Math.toDegrees(shaky.angle()), 0.6, "aim of " + truth);
            assertEquals(b[2], shaky.hook(), 0.6, "hook of " + truth);
            assertTrue(gap(truth, shaky.ball(truth.x(), PathFit.SPEED)) < 0.12, "the fitted path stays on the drawn one: " + gap(truth, shaky.ball(truth.x(), PathFit.SPEED)));
        }
    }

    @Test
    void aStraightLineIsAStraightBall() {
        PathFit.Stroke s = new PathFit.Stroke();
        for (double z = 0.5; z <= 21; z += 0.5) s.add(2.5 + (z - 0.3) * Math.tan(Math.toRadians(2)), z);
        PathFit.Fit f = PathFit.fit(s, 2.5);
        assertEquals(0, f.hook(), 0.1);
        assertEquals(2, Math.toDegrees(f.angle()), 0.15);
        // straight down the middle from the middle
        s = new PathFit.Stroke();
        for (double z = 2; z <= 20; z += 1) s.add(2.5, z);
        f = PathFit.fit(s, 2.5);
        assertEquals(0, f.hook(), 0.05);
        assertEquals(0, f.angle(), 0.002);
        assertTrue(f.error() < 0.01);
    }

    @Test
    void aLineBesideTheBowlerStartsAtTheBowlerAndBendsToIt() {
        // drawn down the right side, the bowler standing left of the middle
        PathFit.Stroke s = new PathFit.Stroke();
        for (double z = 1; z <= 20; z += 0.5) s.add(4.0, z);
        PathFit.Fit f = PathFit.fit(s, 1.5);
        Throw ball = f.ball(1.5, PathFit.SPEED);
        assertEquals(1.5, ball.x(), 1e-9, "from where the bowler stands");
        assertTrue(f.angle() > 0, "toward the line");
        double[] at = Physics.trace(ball, new double[]{18});
        assertTrue(at[0] > 3.0, "near the line by the pins: " + at[0]);
    }

    @Test
    void aWildLineStillGivesABallTheLaneCanRoll() {
        PathFit.Stroke s = new PathFit.Stroke();
        for (int i = 0; i <= 40; i++) s.add(i % 2 == 0 ? -4 : 9, 0.5 + i * 0.5);
        assertEquals(41, s.size());
        for (double[] p : s.points()) assertTrue(p[0] >= -PathFit.SIDE && p[0] <= Lane.WIDTH + PathFit.SIDE, "kept on the lane and its gutters");
        PathFit.Fit f = PathFit.fit(s, 2.5);
        assertNotNull(f);
        assertTrue(Math.abs(f.angle()) <= Lane.MAX_AIM + 1e-12 && Math.abs(f.hook()) <= Throw.MAX_HOOK + 1e-12);
        Throw ball = f.ball(2.5, 13);
        assertEquals(ball, ball.legal());
        int took = new Physics().play(ball);
        assertTrue(took >= 0 && took <= 10);
        // a line bent harder than any ball can go: the most hook there is
        s = new PathFit.Stroke();
        for (double z = 1; z <= 20; z += 0.5) s.add(2.5 + (z > 14 ? (z - 14) * 0.6 : 0), z);
        assertEquals(Throw.MAX_HOOK, PathFit.fit(s, 2.5).hook(), 0.3);
    }

    @Test
    void theLineMustRunDownTheLaneAndBeLongEnough() {
        PathFit.Stroke s = new PathFit.Stroke();
        assertFalse(s.add(2, -0.5), "behind the foul line");
        assertFalse(s.add(2, Lane.LENGTH + 1), "past the deck");
        assertFalse(s.add(Double.NaN, 3));
        assertTrue(s.add(2, 3));
        assertFalse(s.add(2.5, 3.01), "not far enough on");
        assertFalse(s.add(2.5, 2), "back toward the bowler");
        assertTrue(s.add(2.2, 3.1));
        assertTrue(s.add(2.4, 8.9));
        assertEquals(5.9, s.length(), 1e-9);
        assertFalse(s.longEnough());
        assertNull(PathFit.fit(s, 2.5), "too short: no ball");
        assertTrue(s.add(2.4, 9.05));
        assertTrue(s.longEnough());
        assertNotNull(PathFit.fit(s, 2.5));
        assertNull(PathFit.fit(new PathFit.Stroke(), 2.5));
        assertEquals(6.0, PathFit.MIN_LENGTH, 1e-9);
    }

    @Test
    void theSameLineAlwaysGivesTheSameBallAndQuickly() {
        Random r = new Random(8);
        Throw truth = new Throw(3.1, Math.toRadians(-2), PathFit.SPEED, -1.7);
        PathFit.Stroke s = along(truth, 0.5, 21, 0.1, 0.05, r);
        assertTrue(s.size() > 150, "a long hold: " + s.size() + " points");
        PathFit.Fit a = PathFit.fit(s, 3.1), b = PathFit.fit(s, 3.1);
        assertEquals(a, b);
        for (int i = 0; i < 200; i++) PathFit.fit(s, 3.1);
        long best = Long.MAX_VALUE, sum = 0;
        int n = 200;
        for (int i = 0; i < n; i++) {
            long t0 = System.nanoTime();
            PathFit.fit(s, 3.1);
            long dt = System.nanoTime() - t0;
            best = Math.min(best, dt);
            sum += dt;
        }
        System.out.printf("PathFit: %d points, best %.3f ms, mean %.3f ms%n", s.size(), best / 1e6, sum / 1e6 / n);
        assertTrue(sum / n < 20_000_000L, "a fit takes " + sum / 1e6 / n + " ms");
    }
}
