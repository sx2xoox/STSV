package dev.stsv.core.minigame.alkkagi;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The discs: friction stops them, hits trade speed by mass, the edge drops them, chains pass the push on, and it is repeatable. */
class PhysicsTest {

    private static Physics big() {
        return new Physics(-50, 50, -50, 50);
    }

    @Test
    void frictionStopsWhereItShould() {
        Physics p = big();
        Physics.Body b = p.add(0, 0, 0.4, 1.5);
        p.flick(b.id, 6, 0);
        int ticks = p.run();
        assertTrue(p.stopped());
        // v² / 2F = 36 / 12 = 3 blocks, in v / F = 1 s
        assertEquals(3.0, b.x, 0.08);
        assertEquals(0, b.z, 1e-9);
        assertEquals(20, ticks, 2);
    }

    @Test
    void heavyAndLightSlowTheSame() {
        Physics p = big();
        Physics.Body light = p.add(0, 0, 0.33, 1.0), heavy = p.add(0, 5, 0.5, 2.4);
        p.flick(light.id, 8, 0);
        p.flick(heavy.id, 8, 0);
        p.run();
        assertEquals(light.x, heavy.x, 1e-9);
    }

    @Test
    void headOnEqualMassesSwap() {
        Physics p = big();
        Physics.Body a = p.add(0, 0, 0.41, 1.55), b = p.add(1.5, 0, 0.41, 1.55);
        p.flick(a.id, 8, 0);
        // until the hit
        while (b.vx == 0) p.tick();
        // nearly all of a's speed went to b (restitution 0.7: a keeps some)
        assertTrue(b.vx > 6.0, "b " + b.vx);
        assertTrue(Math.abs(a.vx) < b.vx * 0.25, "a " + a.vx);
        assertEquals(0, b.vz, 1e-9);
        p.run();
        assertTrue(b.x > a.x + 0.82);
    }

    @Test
    void heavyBarelyMovesForLightAndSendsLightFlying() {
        // light into heavy: the light one bounces back, the heavy one creeps
        Physics p = big();
        Physics.Body light = p.add(0, 0, 0.33, 1.0), heavy = p.add(2, 0, 0.5, 2.4);
        p.flick(light.id, 9, 0);
        while (heavy.vx == 0) p.tick();
        assertTrue(light.vx < 0, "bounced " + light.vx);
        assertTrue(heavy.vx < 9 * 0.6, "heavy " + heavy.vx);
        // heavy into light: the light one goes faster than the heavy came
        Physics q = big();
        Physics.Body h = q.add(0, 0, 0.5, 2.4), l = q.add(2, 0, 0.33, 1.0);
        q.flick(h.id, 8, 0);
        while (l.vx == 0) q.tick();
        assertTrue(l.vx > 8, "light " + l.vx);
        assertTrue(h.vx > 0, "heavy keeps going " + h.vx);
    }

    @Test
    void momentumIsKeptInAHit() {
        Physics p = big();
        Physics.Body a = p.add(0, 0, 0.5, 2.4), b = p.add(1.6, 0.3, 0.33, 1.0);
        p.flick(a.id, 7, 0);
        double before = 0;
        while (b.vx == 0 && b.vz == 0) {
            before = a.m * a.vx;
            p.tick();
        }
        // friction on both for at most one tick is all that is lost
        double afterX = a.m * a.vx + b.m * b.vx, afterZ = a.m * a.vz + b.m * b.vz;
        assertEquals(before, afterX, (a.m + b.m) * Physics.FRICTION / Physics.TICKS_PER_SECOND + 1e-6);
        assertEquals(0, afterZ, 0.2);
        assertTrue(b.vz > 0, "a glancing hit sends it sideways");
    }

    @Test
    void offTheEdgeFalls() {
        Physics p = new Physics(-1, 9, -1, 10);
        Physics.Body b = p.add(8, 4, 0.41, 1.55), stay = p.add(4, 4, 0.41, 1.55);
        p.flick(b.id, 4, 0);
        boolean fell = false;
        for (int t = 0; t < 100 && !p.stopped(); t++) for (Physics.Body f : p.tick().fell()) fell |= f == b;
        assertTrue(fell);
        assertFalse(b.on);
        assertTrue(stay.on);
        // a slow one stops before its centre leaves
        Physics q = new Physics(-1, 9, -1, 10);
        Physics.Body s = q.add(8, 4, 0.41, 1.55);
        q.flick(s.id, Math.sqrt(2 * Physics.FRICTION * 0.9), 0);
        q.run();
        assertTrue(s.on);
        assertTrue(s.x > 8.8 && s.x < 9, "x " + s.x);
    }

    @Test
    void aFallenPieceHitsNothing() {
        Physics p = new Physics(0, 2, -5, 5);
        Physics.Body a = p.add(1, 0, 0.33, 1.0);
        Physics.Body out = p.add(4, 0, 0.33, 1.0);
        out.on = false;
        p.flick(a.id, 10, 0);
        p.run();
        assertFalse(a.on);
        assertEquals(0, out.vx, 1e-12);
    }

    @Test
    void chainPassesThePushDownTheRow() {
        // a Newton's cradle: four touching equal discs, the first hit from behind: the last one goes, the middle stay
        Physics p = big();
        Physics.Body shooter = p.add(-2, 0, 0.33, 1.0);
        Physics.Body[] row = new Physics.Body[4];
        for (int i = 0; i < 4; i++) row[i] = p.add(i * 0.66, 0, 0.33, 1.0);
        p.flick(shooter.id, 8, 0);
        p.run();
        Physics.Body last = row[3];
        assertTrue(last.x > 1.98 + 0.8, "last went " + last.x);
        for (int i = 0; i < 3; i++) assertTrue(row[i].x < last.x - 1.5, "middle " + i + " at " + row[i].x);
        // nothing overlaps at the end
        for (Physics.Body a : p.bodies()) for (Physics.Body b : p.bodies())
            if (a.id < b.id) assertTrue(Math.hypot(a.x - b.x, a.z - b.z) >= a.r + b.r - 1e-3, a.id + "/" + b.id);
    }

    @Test
    void oneShotScattersThreeAndEverythingStops() {
        Physics p = big();
        Physics.Body a = p.add(0, 0, 0.5, 2.4);
        p.add(2, 0, 0.41, 1.55);
        p.add(2.8, 0.5, 0.33, 1.0);
        p.add(2.8, -0.5, 0.33, 1.0);
        p.flick(a.id, 11, 0);
        int t = p.run();
        assertTrue(t < Physics.MAX_TICKS, "stopped by itself");
        assertTrue(p.stopped());
        int moved = 0;
        for (Physics.Body b : p.bodies()) if (b.id != a.id && Math.hypot(b.x - 2, b.z) > 0.9) moved++;
        assertTrue(moved >= 2, "moved " + moved);
    }

    @Test
    void sameShotSameResult() {
        Match m1 = new Match(80), m2 = new Match(80);
        int cha = 0;
        for (int i = 0; i < m1.size(); i++) if (m1.side(i) == Piece.Side.CHO && m1.kind(i) == Piece.Kind.CHA) cha = i;
        assertTrue(m1.shoot(Piece.Side.CHO, cha, Math.PI / 2 + 0.03, 1.0));
        assertTrue(m2.copy().shoot(Piece.Side.CHO, cha, Math.PI / 2 + 0.03, 1.0) && m2.shoot(Piece.Side.CHO, cha, Math.PI / 2 + 0.03, 1.0));
        m1.physics().run();
        m2.physics().run();
        for (int i = 0; i < m1.size(); i++) {
            Physics.Body a = m1.physics().body(i), b = m2.physics().body(i);
            assertEquals(a.x, b.x, 0);
            assertEquals(a.z, b.z, 0);
            assertEquals(a.on, b.on);
        }
    }

    @Test
    void aCopyDoesNotTouchTheOriginal() {
        Match m = new Match(80);
        Match c = m.copy();
        int jol = -1;
        for (int i = 0; i < m.size(); i++) if (m.side(i) == Piece.Side.CHO && m.kind(i) == Piece.Kind.JOL) jol = i;
        c.shoot(Piece.Side.CHO, jol, Math.PI / 2, 1);
        c.physics().run();
        assertEquals(0, m.physics().body(jol).vz, 0);
        assertEquals(3, m.physics().body(jol).z, 0);
    }

    @Test
    void lighterPiecesFlyFaster() {
        assertTrue(Physics.flickSpeed(1, Piece.Kind.JOL.mass) > Physics.flickSpeed(1, Piece.Kind.CHA.mass));
        assertTrue(Physics.flickSpeed(1, Piece.Kind.CHA.mass) > Physics.flickSpeed(1, Piece.Kind.KING.mass));
        assertEquals(Physics.MAX_SPEED, Physics.flickSpeed(1, Piece.Kind.CHA.mass), 1e-9);
        assertEquals(0, Physics.flickSpeed(0, 1), 0);
        // no flick crosses the whole board, and the 궁 goes about half of it
        for (Piece.Kind k : Piece.Kind.values()) {
            double v = Physics.flickSpeed(1, k.mass), far = v * v / (2 * Physics.FRICTION);
            assertTrue(far < 8.5 && far > 4.5, k + " " + far);
        }
    }

    @Test
    void firstContactSeesThePieceInTheWayOrTheEdge() {
        Physics p = new Physics(-1, 9, -1, 10);
        Physics.Body a = p.add(0, 0, 0.33, 1.0);
        Physics.Body b = p.add(4, 0, 0.41, 1.55);
        double[] hit = p.firstContact(a.id, 1, 0, 40);
        assertEquals(b.id, (int) hit[1]);
        assertEquals(4 - 0.74, hit[0], 1e-9);
        double[] edge = p.firstContact(a.id, 0, -1, 40);
        assertEquals(-1, (int) edge[1]);
        assertEquals(1.0, edge[0], 1e-9);
    }
}
