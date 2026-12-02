package dev.stsv.core.minigame.bowling;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The lane: the rack, the gutters, the hook, what a pocket hit and a dead-centre ball do, and that it is repeatable. */
class PhysicsTest {

    /** hooks across the whole range, for random balls */
    private static double hook(Random r) {
        return (r.nextDouble() * 2 - 1) * Throw.MAX_HOOK;
    }

    @Test
    void theRackIsTheUsualTriangleAndFitsTheDeck() {
        Physics p = new Physics();
        assertEquals(10, p.standing());
        assertEquals(Lane.WIDTH / 2, Lane.pinX(0), 1e-9);
        assertEquals(Lane.HEAD_Z, Lane.pinZ(0), 1e-9);
        // 7 and 10 are the corners of the back row, 5 sits behind the head pin
        assertEquals(Lane.pinX(0), Lane.pinX(4), 1e-9);
        assertEquals(Lane.pinX(6), Lane.WIDTH - Lane.pinX(9), 1e-9);
        assertEquals(Lane.pinZ(6), Lane.pinZ(9), 1e-9);
        for (int i = 0; i < Lane.PINS; i++) {
            assertTrue(Lane.pinX(i) - Lane.PIN_R > 0.5 && Lane.pinX(i) + Lane.PIN_R < Lane.WIDTH - 0.5, "pin " + (i + 1) + " on the deck");
            assertTrue(Lane.pinZ(i) + Lane.PIN_R < Lane.LENGTH);
            for (int j = i + 1; j < Lane.PINS; j++) {
                double d = Math.hypot(Lane.pinX(i) - Lane.pinX(j), Lane.pinZ(i) - Lane.pinZ(j));
                assertTrue(d > Lane.GAP - 1e-9, "neighbours are a gap apart");
                // a ball does not pass between two neighbours without touching one
                if (d < Lane.GAP + 1e-9) assertTrue(d - 2 * Lane.PIN_R < 2 * Lane.BALL_R);
            }
        }
    }

    @Test
    void theSameBallAlwaysEndsTheSame() {
        Random r = new Random(11);
        for (int k = 0; k < 40; k++) {
            Throw t = new Throw(0.5 + r.nextDouble() * 4, (r.nextDouble() - 0.5) * 0.2, 9 + r.nextDouble() * 7, hook(r));
            Physics a = new Physics(), b = new Physics();
            int na = a.play(t), nb = b.play(t);
            assertEquals(na, nb);
            assertEquals(a.ticks(), b.ticks());
            for (int i = 0; i < Lane.PINS; i++) {
                assertEquals(a.up(i), b.up(i));
                assertEquals(a.pin(i).x, b.pin(i).x, 0.0);
                assertEquals(a.pin(i).z, b.pin(i).z, 0.0);
            }
            // and the second ball of the frame, at what the first left (through a copy too)
            a.sweep();
            b.sweep();
            Physics c = a.copy();
            Throw t2 = new Throw(0.5 + r.nextDouble() * 4, 0, 12, 0);
            assertEquals(a.play(t2), b.play(t2));
            assertEquals(a.standing(), c.copy().standing() - c.play(t2));
        }
    }

    @Test
    void aDeadCentreStraightBallLeavesPinsUp() {
        for (double v : new double[]{10, 12, 14, 16}) {
            Physics p = new Physics();
            int n = p.play(new Throw(Lane.WIDTH / 2, 0, v, 0));
            assertTrue(n >= 4 && n <= 9, "took " + n + " at " + v);
            // what is left is on both sides of the lane: a split
            boolean left = false, right = false;
            for (int i = 0; i < Lane.PINS; i++) if (p.up(i)) {
                left |= p.pin(i).x < Lane.WIDTH / 2 - 0.3;
                right |= p.pin(i).x > Lane.WIDTH / 2 + 0.3;
            }
            assertTrue(left && right, "a split at " + v);
            assertTrue(p.ticks() <= Physics.MAX_TICKS);
        }
    }

    @Test
    void theEdgeOfTheRackTakesFewAndTheGutterNone() {
        for (double v : new double[]{10, 13, 16}) {
            Physics p = new Physics();
            int n = p.play(new Throw(Lane.pinX(6) - 0.45, 0, v, 0));
            assertTrue(n >= 1 && n <= 3, "the 7 pin's outside: " + n);
            assertFalse(p.gutter());
            // aimed far off: into the gutter before the pins, nothing falls, and the roll ends well in time
            p = new Physics();
            assertEquals(0, p.play(new Throw(1.0, Math.toRadians(-12), v, 0)));
            assertTrue(p.gutter() && p.missed());
            assertEquals(10, p.standing());
            assertTrue(p.ticks() < Physics.MAX_TICKS);
        }
        // every wild ball (the far end of the aim) ends in a gutter
        Random r = new Random(5);
        int gutters = 0, n = 400;
        for (int k = 0; k < n; k++) {
            double side = r.nextBoolean() ? 1 : -1;
            Physics p = new Physics();
            p.play(new Throw(Lane.WIDTH / 2 + side * r.nextDouble() * 1.5, side * Math.toRadians(11 + r.nextDouble() * 4), 9 + r.nextDouble() * 7, hook(r)));
            if (p.gutter() && p.missed()) gutters++;
        }
        assertTrue(gutters >= n * 0.97, "wild balls in the gutter: " + gutters + "/" + n);
    }

    /** How far across the lane this ball has gone just before the head pin's row. */
    private static double bend(Throw t) {
        return Physics.trace(t.legal(), new double[]{Lane.HEAD_Z - 0.7})[0] - t.legal().x();
    }

    @Test
    void theHookBendsLateTowardItsSideMoreForMoreHookAndForSlowerBalls() {
        Physics p = new Physics();
        for (double h : new double[]{-3, -1.5, 0, 0.7, 2, 3}) {
            List<double[]> path = p.path(new Throw(Lane.WIDTH / 2, 0, 12.5, h));
            double[] mid = null, end = path.getLast();
            for (double[] q : path) if (q[1] <= Physics.HOOK_FROM) mid = q;
            assertEquals(Lane.WIDTH / 2, mid[0], 1e-9, "straight for the first two thirds");
            double bend = end[0] - Lane.WIDTH / 2;
            if (h == 0) assertEquals(0, bend, 1e-9);
            else assertTrue(bend * h > 0 && Math.abs(bend) < 1.3, h + " bends " + bend);
            assertTrue(end[1] > Lane.HEAD_Z - 1 && end[1] < Lane.LENGTH, "the line ends at the pins");
        }
        // the bend grows with the hook all the way, at every speed; left mirrors right
        for (double v : new double[]{9, 12.5, 16}) {
            double last = 0;
            for (double h = 0.25; h <= Throw.MAX_HOOK + 1e-9; h += 0.25) {
                double bend = bend(new Throw(2.5, 0, v, h));
                assertTrue(bend > last + 0.01, "hook " + h + " at " + v + ": " + bend + " after " + last);
                assertEquals(-bend, bend(new Throw(2.5, 0, v, -h)), 1e-9);
                last = bend;
            }
            assertTrue(bend(new Throw(2.5, 0, v, 1)) > 0.1 && bend(new Throw(2.5, 0, v, 3)) > bend(new Throw(2.5, 0, v, 1)) + 0.2);
        }
        // the same hook: a slow ball bends more than a fast one
        for (double h : new double[]{0.5, 1, 2, 3}) {
            double slow = bend(new Throw(1.5, 0, 9, h)), mid = bend(new Throw(1.5, 0, 12.5, h)), fast = bend(new Throw(1.5, 0, 16, h));
            assertTrue(slow > mid + 0.02 && mid > fast + 0.01, h + ": " + slow + " " + mid + " " + fast);
        }
        double slow = Bot.carry(9, Lane.HEAD_Z), fast = Bot.carry(16, Lane.HEAD_Z);
        assertTrue(slow > fast && slow < fast * 2.6, slow + " / " + fast);
        // more hook than a bowler can give is cut to the most
        assertEquals(bend(new Throw(2.5, 0, 12, 3)), bend(new Throw(2.5, 0, 12, 9)), 1e-9);
        // the path is what the ball then does: its end is where the first pin is met
        Throw t = new Throw(3.4, Math.toRadians(-2), 13, -2);
        double[] end = p.path(t).getLast();
        Physics q = new Physics();
        q.release(t);
        while (q.missed() && !q.stopped()) q.tick();
        assertEquals(end[0], q.ball().x, 0.25);
        assertEquals(10, p.standing(), "drawing the line touches nothing");
        // and the bare trace (no pins, no edges) is that same path
        List<double[]> path = p.path(t);
        double[] zs = new double[path.size() - 2];
        for (int i = 0; i < zs.length; i++) zs[i] = path.get(i + 1)[1];
        double[] xs = Physics.trace(t.legal(), zs);
        for (int i = 0; i < zs.length; i++) assertEquals(path.get(i + 1)[0], xs[i], 1e-6, "at z " + zs[i]);
    }

    /** Where the ball is (across the lane, from the head pin) when it first meets a pin, or NaN when it meets none. */
    private static double entry(Throw t) {
        List<double[]> path = new Physics().path(t);
        double[] end = path.getLast();
        return end[1] > Lane.HEAD_Z - 0.8 && end[1] < Lane.HEAD_Z + 0.1 ? end[0] - Lane.WIDTH / 2 : Double.NaN;
    }

    @Test
    void thePocketWithAHookIsAStrikeMostOfTheTime() {
        int strikes = 0, n = 0;
        double pins = 0;
        for (double hook : new double[]{-3, -2.4, -1.8, -1.2, 1.2, 1.8, 2.4, 3}) {
            int side = hook < 0 ? -1 : 1;
            for (double x = 0.6; x <= 4.4; x += 0.1) {
                for (double deg = -6; deg <= 6; deg += 0.5) {
                    for (double v : new double[]{11.5, 12.5, 13.5, 14.5}) {
                        Throw t = new Throw(x, Math.toRadians(deg), v, hook);
                        double off = entry(t);
                        // the pocket: a third of a block off the head pin, on the side the ball comes from
                        if (Double.isNaN(off) || off * -side < 0.2 || off * -side > 0.42) continue;
                        int took = new Physics().play(t);
                        n++;
                        pins += took;
                        if (took == 10) strikes++;
                    }
                }
            }
        }
        assertTrue(n > 500, "pocket balls: " + n);
        assertTrue(strikes >= n * 0.6, "strikes in the pocket: " + strikes + "/" + n);
        assertTrue(pins / n > 9.0, "pins a pocket ball: " + pins / n);
    }

    @Test
    void ballsAtTheRackTakeFiveToEightOnAverage() {
        // anyone's ball: from anywhere on the approach, aimed anywhere across the rack, any speed and spin
        Random r = new Random(3);
        int n = 4000, strikes = 0, none = 0;
        double sum = 0;
        int[] seen = new int[11];
        for (int k = 0; k < n; k++) {
            double x = Lane.RELEASE_MARGIN + r.nextDouble() * (Lane.WIDTH - 2 * Lane.RELEASE_MARGIN);
            double target = Lane.pinX(6) + r.nextDouble() * (Lane.pinX(9) - Lane.pinX(6));
            Throw t = new Throw(x, Math.atan2(target - x, Lane.HEAD_Z), Lane.MIN_SPEED + r.nextDouble() * (Lane.MAX_SPEED - Lane.MIN_SPEED), hook(r));
            Physics p = new Physics();
            int took = p.play(t);
            assertTrue(took >= 0 && took <= 10);
            assertEquals(10 - took, p.standing());
            sum += took;
            seen[took]++;
            if (took == 10) strikes++;
            if (took == 0) none++;
        }
        double mean = sum / n;
        assertTrue(mean >= 5 && mean <= 8, "mean pinfall " + mean);
        assertTrue(strikes > n * 0.04 && strikes < n * 0.3, "strikes " + strikes);
        assertTrue(none < n * 0.3, "nothing at all " + none);
        for (int k = 1; k <= 10; k++) assertTrue(seen[k] > 0, "nobody ever took " + k);
    }

    @Test
    void aNudgedPinStaysUpWhereItStopsAndAFallenOneIsSwept() {
        // a slow pin sliding into a standing one only moves it
        Physics p = new Physics();
        Physics.Body one = p.pin(0), two = p.pin(1);
        for (int i = 2; i < Lane.PINS; i++) p.pin(i).on = false;
        one.down = true;
        one.r = Lane.PIN_DOWN_R;
        one.x = two.x;
        one.z = two.z - 0.55;
        one.vz = 1.2;
        double before = two.z;
        p.run();
        assertTrue(p.up(1), "still standing");
        assertTrue(two.z > before && two.z < before + 0.2, "moved a little: " + (two.z - before));
        p.sweep();
        assertFalse(p.pin(0).on, "the fallen pin is gone");
        assertTrue(p.pin(1).on);
        assertEquals(1, p.standing());
        // the nudged pin stands where it stopped for the next ball, and a ball at it takes it
        assertEquals(1, p.play(new Throw(two.x, 0, 12, 0)));
        p.rack();
        assertEquals(10, p.standing());
        assertEquals(Lane.pinZ(1), p.pin(1).z, 1e-9);
    }

    @Test
    void aRollEndsWithinSixSeconds() {
        Random r = new Random(9);
        for (int k = 0; k < 300; k++) {
            Physics p = new Physics();
            p.release(new Throw(0.5 + r.nextDouble() * 4, (r.nextDouble() - 0.5) * 0.5, 9 + r.nextDouble() * 7, hook(r)));
            int ticks = 0;
            while (!p.stopped()) {
                p.tick();
                ticks++;
                assertTrue(ticks <= Physics.MAX_TICKS);
            }
            assertFalse(p.ball().on, "the ball is gone at the end");
        }
    }

    @Test
    void theThrowIsKeptLegal() {
        Throw t = new Throw(-3, Math.toRadians(40), 99, 99).legal();
        assertEquals(Lane.RELEASE_MARGIN, t.x(), 1e-9);
        assertEquals(Lane.MAX_AIM, t.angle(), 1e-9);
        assertEquals(Lane.MAX_SPEED, t.speed(), 1e-9);
        assertEquals(Throw.MAX_HOOK, t.hook(), 1e-9);
        assertEquals(Lane.MIN_SPEED, Lane.speed(0), 1e-9);
        assertEquals(Lane.MAX_SPEED, Lane.speed(1), 1e-9);
        assertEquals(9, Lane.MIN_SPEED, 1e-9);
        assertEquals(16, Lane.MAX_SPEED, 1e-9);
    }
}
