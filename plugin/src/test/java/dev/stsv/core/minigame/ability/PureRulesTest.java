package dev.stsv.core.minigame.ability;

import dev.stsv.core.minigame.ability.kit.Diminishing;
import dev.stsv.core.minigame.ability.kit.Shapes;
import dev.stsv.core.minigame.ability.kit.UltGauge;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The match's pure rules: the phases, the zone, diminishing returns, the gauge, kill credit, the shapes. */
class PureRulesTest {

    @Test
    void phasesRunInOrderAndWaitForPlayers() {
        MatchClock c = new MatchClock(100, 20, 30, 200, 10, 2);
        for (int i = 0; i < 500; i++) assertEquals(MatchClock.Phase.LOBBY, c.tick(1, false), "one player: the room waits");
        int t = 0;
        while (c.phase() == MatchClock.Phase.LOBBY) {
            c.tick(3, false);
            t++;
        }
        assertEquals(100, t);
        assertEquals(MatchClock.Phase.REVEAL, c.phase());
        for (int i = 0; i < 20; i++) c.tick(3, false);
        assertEquals(MatchClock.Phase.PREP, c.phase());
        for (int i = 0; i < 30; i++) c.tick(3, false);
        assertEquals(MatchClock.Phase.FIGHT, c.phase());
        c.tick(3, false);
        assertEquals(MatchClock.Phase.FIGHT, c.phase());
        c.tick(1, false);
        assertEquals(MatchClock.Phase.RESULTS, c.phase(), "one left: the end");
        for (int i = 0; i < 10; i++) c.tick(1, false);
        assertEquals(MatchClock.Phase.CLOSED, c.phase());
    }

    @Test
    void readyShortensTheRoomAndTheTimeLimitEndsTheFight() {
        MatchClock c = new MatchClock(900, 1, 1, 50, 1, 2);
        c.tick(2, true);
        assertTrue(c.left() <= MatchClock.READY_TICKS);
        while (c.phase() != MatchClock.Phase.FIGHT) c.tick(4, false);
        int t = 0;
        while (c.phase() == MatchClock.Phase.FIGHT) {
            c.tick(4, false);
            t++;
        }
        assertEquals(50, t, "the time limit");
        assertEquals("1:05", MatchClock.clock(65 * 20));
        assertEquals("0:00", MatchClock.clock(0));
    }

    @Test
    void zoneWaitsShrinksAndHurtsOutside() {
        Zone z = new Zone(0, 0, 60, 8, 10, -5, 2400, 3600, 1);
        assertEquals(60, z.radius(0), 1e-9);
        assertEquals(60, z.radius(2400), 1e-9);
        assertTrue(z.radius(4200) < 60 && z.radius(4200) > 8);
        assertEquals(8, z.radius(6000), 1e-9);
        assertEquals(10, z.centerX(9999), 1e-9);
        assertFalse(z.outside(30, 0, 0));
        assertTrue(z.outside(30, 0, 6000));
        assertFalse(z.outside(12, -5, 6000));
        assertEquals(2400, z.untilShrink(0));
        assertEquals(0, z.untilClosed(6000));
        assertEquals(2, z.damagePerSecond(6000), 1e-9, "twice once closed");
        double[] fc = Zone.finalCenter(0, 0, 58, 8, 16, 0.3, 1);
        assertTrue(Math.hypot(fc[0], fc[1]) <= 16 + 1e-9, "the final circle stays inside");
        double prev = 61;
        for (int t = 0; t <= 6000; t += 100) {
            assertTrue(z.radius(t) <= prev + 1e-9, "never grows");
            prev = z.radius(t);
        }
    }

    @Test
    void hardCrowdControlDiminishesAndIsCapped() {
        Diminishing d = new Diminishing();
        assertEquals(60, d.apply(0, 200), "capped at 3 s");
        assertTrue(d.active(30));
        assertEquals(100, d.apply(80, 40), "soon after: half");
        long e2 = d.apply(150, 40);
        assertEquals(150 + 10, e2, "the third: a quarter");
        long e3 = d.apply(200, 40);
        assertEquals(200, e3, "then immune");
        assertEquals(0.0, d.factor(205), 1e-9);
        assertEquals(1.0, d.factor(160 + Diminishing.WINDOW + 1), 1e-9, "a quiet while resets it");
        assertEquals(400 + 40, d.apply(400, 40));
    }

    @Test
    void gaugeFillsFromFightingButNotFromUltimates() {
        UltGauge g = new UltGauge(4, 2, 0.5, 200);
        g.dealt(5, false, 0);
        assertEquals(20, g.value(), 1e-9);
        g.dealt(5, true, 0);
        assertEquals(20, g.value(), 1e-9, "an ultimate's damage fills nothing");
        g.taken(5, 0);
        g.second(0);
        assertEquals(30.5, g.value(), 1e-9);
        g.add(500);
        assertTrue(g.full());
        assertEquals(100, g.percent());
        g.spend(1000);
        assertEquals(0, g.value(), 1e-9);
        g.dealt(5, false, 1100);
        assertEquals(0, g.value(), 1e-9, "locked after an ultimate");
        g.dealt(5, false, 1201);
        assertEquals(20, g.value(), 1e-9);
    }

    @Test
    void killCreditGoesToTheLastEnemyAndAssistsToTheRest() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), v = UUID.randomUUID();
        Ledger l = new Ledger();
        l.hit(v, a, 4, "화염구", 10);
        l.hit(v, b, 3, "", 50);
        l.hit(v, null, 1, "자기장", 60);
        Ledger.Credit zone = l.credit(v, null, "자기장", 70);
        assertEquals(b, zone.killer(), "the zone finishes them: the last enemy gets it");
        assertEquals(List.of(a), zone.assists());
        Ledger.Credit direct = l.credit(v, c, "점멸", 70);
        assertEquals(c, direct.killer());
        assertEquals("점멸", direct.skill());
        assertEquals(2, direct.assists().size());
        Ledger.Credit late = l.credit(v, null, "", 60 + Ledger.CREDIT_TICKS + 1);
        assertNull(late.killer(), "too long ago: nobody's");
        assertEquals(4, l.dealt(a), 1e-9);
        assertEquals(8, l.received(v), 1e-9);
        l.hit(v, v, 5, "", 80);
        assertEquals(0, l.dealt(v), 1e-9, "hurting oneself is not dealing");
    }

    @Test
    void shapes() {
        assertTrue(Shapes.inCircle(0, 0, 3, 2, 2, 0));
        assertFalse(Shapes.inCircle(0, 0, 3, 3, 3, 0));
        assertTrue(Shapes.inCircle(0, 0, 3, 3, 3, 1.3), "a body's half width counts");
        assertTrue(Shapes.inRing(0, 0, 4, 6, 5, 0, 0));
        assertFalse(Shapes.inRing(0, 0, 4, 6, 2, 0, 0));
        assertTrue(Shapes.inCone(0, 0, 1, 0, 30, 10, 5, 2, 0));
        assertFalse(Shapes.inCone(0, 0, 1, 0, 30, 10, 5, 5, 0));
        assertFalse(Shapes.inCone(0, 0, 1, 0, 30, 10, -5, 0, 0), "behind");
        assertTrue(Shapes.onLine(0, 0, 10, 0, 1, 5, 0.8, 0));
        assertFalse(Shapes.onLine(0, 0, 10, 0, 1, 12, 0, 0), "past its end");
        assertEquals(1.0, Shapes.toSegment3(0, 0, 0, 10, 0, 0, 5, 1, 0), 1e-9);
        assertTrue(Shapes.behind(0, 0, 0f, 0, -2, 45), "yaw 0 faces +z: -z is behind");
        assertFalse(Shapes.behind(0, 0, 0f, 0, 2, 45));
    }

    @Test
    void abilitiesAreDealtOutWithoutRepeatsWhileThePoolAllows() {
        List<String> pool = List.of("a", "b", "c", "d");
        double[] seq = {0.9, 0.1, 0.5, 0.2, 0.7, 0.3, 0.99, 0.0};
        int[] i = {0};
        List<String> got = Catalog.assign(pool, 4, () -> seq[i[0]++ % seq.length]);
        assertEquals(4, got.stream().distinct().count());
        i[0] = 0;
        List<String> six = Catalog.assign(pool, 6, () -> seq[i[0]++ % seq.length]);
        assertEquals(6, six.size());
        assertTrue(six.subList(0, 4).stream().distinct().count() == 4, "the first four all different");
        assertEquals("c", Catalog.reroll(pool, "a", List.of("b", "d"), () -> 0.5), "one nobody holds");
        assertFalse(Catalog.reroll(pool, "a", List.of("b", "c", "d"), () -> 0.5).equals("a"), "never the same again");
    }

    @Test
    void recordsAddUp() {
        UUID p = UUID.randomUUID();
        BattleStore.Row r = new BattleStore.Row(p, "x", 0, 0, 0, 0, 0, 0, 0);
        r = BattleStore.apply(r, new BattleStore.Game(p, "y", "pyro", true, 3, 1, 40.6), 5);
        r = BattleStore.apply(r, new BattleStore.Game(p, "y", "pyro", false, 1, 0, 10), 6);
        assertEquals(2, r.games());
        assertEquals(1, r.wins());
        assertEquals(4, r.kills());
        assertEquals(3, r.bestKills());
        assertEquals(51, r.damage());
        assertEquals("y", r.name());
        BattleStore.Pick k = BattleStore.apply(new BattleStore.Pick("pyro", 0, 0, 0, 0, 0), new BattleStore.Game(p, "y", "pyro", true, 2, 0, 9.4), 1);
        assertEquals(1, k.picks());
        assertEquals(1, k.wins());
        assertEquals(9, k.damage());
    }
}
