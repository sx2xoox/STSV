package dev.stsv.economy.assets;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 관리자 자산: day-to-day changes, sudden jumps, moves involving a known alt. */
class JumpsTest {

    static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID();

    @Test
    void suddenJumpsAreFlaggedSteadyGrowthIsNot() {
        List<Jumps.Row> rows = List.of(
                new Jumps.Row(10, A, "balance", 100_000), new Jumps.Row(10, A, "inventory", 50_000),
                new Jumps.Row(11, A, "balance", 110_000), new Jumps.Row(11, A, "inventory", 52_000),     // +12k: steady
                new Jumps.Row(12, A, "balance", 110_000), new Jumps.Row(12, A, "land_box", 400_000), new Jumps.Row(12, A, "inventory", 52_000), // +400k
                new Jumps.Row(10, B, "balance", 2_000_000),
                new Jumps.Row(11, B, "balance", 2_300_000),       // +300k but only +15%
                new Jumps.Row(12, B, "balance", 500_000),         // -1.8M, -78%: money left fast
                new Jumps.Row(12, C, "balance", 900_000));        // C had nothing on day 11 (the day was recorded): new wealth
        List<Jumps.Jump> j = Jumps.jumps(rows, 100_000, 0.5);
        assertEquals(3, j.size(), j.toString());
        Jumps.Jump c = j.stream().filter(x -> x.player().equals(C)).findFirst().orElseThrow();
        assertNull(c.pct());
        assertEquals(900_000, c.delta());
        assertTrue(Jumps.jumps(rows.subList(0, 7), 100_000, 0.5).stream().noneMatch(x -> x.day() == 11), "+12k and +15% are not flagged");
        Jumps.Jump b = j.stream().filter(x -> x.player().equals(B)).findFirst().orElseThrow();
        assertEquals(12, b.day());
        assertEquals(-1_800_000, b.delta());
        assertEquals("balance", b.biggest());
        Jumps.Jump a = j.stream().filter(x -> x.player().equals(A)).findFirst().orElseThrow();
        assertEquals(400_000, a.delta());
        assertEquals("land_box", a.biggest());
        assertEquals(400_000, a.biggestDelta());
        assertEquals(400_000.0 / 162_000, a.pct(), 1e-9);
        // newest first, the largest first within a day
        assertEquals(B, j.getFirst().player());
    }

    @Test
    void aDayNotRecordedIsNoChange() {
        // nothing recorded on day 2 at all (the server was off): day 3 is not compared with anything
        List<Jumps.Row> rows = List.of(new Jumps.Row(1, A, "balance", 10), new Jumps.Row(3, A, "balance", 9_000_000));
        assertTrue(Jumps.jumps(rows, 100_000, 0.5).isEmpty());
    }

    @Test
    void fromNothingCountsAsNew() {
        List<Jumps.Row> rows = List.of(new Jumps.Row(1, C, "balance", 0), new Jumps.Row(2, C, "ender", 250_000));
        List<Jumps.Jump> j = Jumps.jumps(rows, 100_000, 0.5);
        assertEquals(1, j.size());
        assertNull(j.getFirst().pct());
        assertTrue(Jumps.jumps(rows, 300_000, 0.5).isEmpty(), "under the gold floor");
    }

    @Test
    void movesSummedPerDayAndPairOnlyWithAnAlt() {
        List<Jumps.Move> lines = List.of(
                new Jumps.Move(5, A, B, 60_000, 1), new Jumps.Move(5, A, B, 70_000, 1),   // 130k in two
                new Jumps.Move(5, B, A, 10_000, 1),
                new Jumps.Move(6, A, B, 50_000, 1),
                new Jumps.Move(6, A, C, 500_000, 1),
                new Jumps.Move(6, A, A, 999_999, 1));                                      // to oneself: nothing
        List<Jumps.Move> moves = Jumps.moves(lines);
        assertEquals(4, moves.size());
        List<Jumps.Flagged> f = Jumps.flagged(moves, Set.of(B), 100_000);
        assertEquals(1, f.size());
        assertEquals(130_000, f.getFirst().move().amount());
        assertEquals(2, f.getFirst().move().times());
        assertTrue(f.getFirst().toAlt());
        assertFalse(f.getFirst().fromAlt());
        assertTrue(Jumps.flagged(moves, Set.of(), 1).isEmpty(), "no alt known: nothing flagged (no addresses are used)");
    }
}
