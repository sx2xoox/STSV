package dev.stsv.core.minigame.parkour;

import dev.stsv.core.data.DatabaseModule;
import dev.stsv.core.data.Db;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A run's state machine, falls and checkpoints, gadget timing, the day's course and its seed, records, course files. */
class ParkourLogicTest {

    /** A small course: start, three checkpoints, finish; a timed section from checkpoint 1 (20 s). */
    static Course small(boolean timed) {
        Draft d = new Draft();
        Course.Stand a = d.pad("a", 0, 100, 0, 2, 2, "stone");
        d.start(a, 1, 1, -90);
        for (int i = 0; i < 3; i++) {
            d.go(d.pad("c" + i, 5 + 5 * i, 100, 0, 7 + 5 * i, 2, "stone"));
            d.checkpoint(6 + 5 * i, 1, -90);
        }
        d.go(d.pad("f", 20, 100, 0, 22, 2, "stone"));
        d.finish(21, 1, -90);
        if (timed) d.gadget(new Gadget.Timed("t", 1, 20));
        return d.course("small", "작은 코스", "", 1, 0, 0, 90, 6000);
    }

    @Test
    void theClockRunsFromLeavingTheStartPad() {
        RunState s = new RunState(small(false));
        assertEquals(RunState.Phase.READY, s.phase());
        assertEquals(0, s.elapsed(500));
        assertEquals(RunState.Event.STARTED, s.leftStart(100));
        assertEquals(40, s.elapsed(140));
        // back on the pad before any checkpoint: the clock stops, leaving again restarts it
        assertEquals(RunState.Event.RESET, s.onStart(150));
        assertEquals(RunState.Phase.READY, s.phase());
        s.leftStart(200);
        assertEquals(10, s.elapsed(210));
    }

    @Test
    void checkpointsCountInOrderAndTheFinishNeedsThemAll() {
        RunState s = new RunState(small(false));
        s.leftStart(0);
        assertEquals(RunState.Event.MISSED, s.checkpoint(1, 10), "the second before the first");
        assertEquals(RunState.Event.MISSED, s.finish(12));
        assertEquals(RunState.Event.CHECKPOINT, s.checkpoint(0, 20));
        assertEquals(RunState.Event.NONE, s.checkpoint(0, 25), "again: nothing");
        assertEquals(RunState.Event.CHECKPOINT, s.checkpoint(1, 40));
        assertEquals(RunState.Event.NONE, s.onStart(45), "back on the start pad later changes nothing");
        assertEquals(RunState.Event.CHECKPOINT, s.checkpoint(2, 60));
        assertEquals(RunState.Event.FINISHED, s.finish(90));
        assertEquals(90, s.finishTicks());
        assertEquals(90, s.elapsed(1000), "the clock stops at the finish");
        assertArrayEquals(new long[]{20, 40, 60}, s.splits());
        assertEquals(RunState.Event.NONE, s.finish(95));
    }

    @Test
    void fallsGoBackToTheLastCheckpointAndCount() {
        Course c = small(false);
        RunState s = new RunState(c);
        s.leftStart(0);
        assertEquals(-1, s.fall(5));
        assertEquals(c.start(), c.respawn(-1));
        s.checkpoint(0, 10);
        assertEquals(0, s.fall(20));
        assertEquals(c.checkpoints().getFirst().spot(), c.respawn(0));
        assertEquals(2, s.deaths());
        assertTrue(c.fallen(1, 89, 1));
        assertFalse(c.fallen(1, 101, 1));
        s.reset();
        assertEquals(0, s.deaths());
        assertEquals(-1, s.lastCheckpoint());
    }

    @Test
    void togetherTheClockStartsAtTheGoAndStaysRunning() {
        RunState s = new RunState(small(false));
        s.startTogether(100);
        assertEquals(RunState.Event.NONE, s.leftStart(120));
        assertEquals(RunState.Event.NONE, s.onStart(130));
        assertEquals(50, s.elapsed(150));
    }

    @Test
    void aTimedSectionRunsOutIntoAFall() {
        RunState s = new RunState(small(true));
        s.leftStart(0);
        s.checkpoint(0, 10);
        assertEquals(-1, s.timeLeft(20));
        s.checkpoint(1, 100);
        assertEquals(400, s.timeLeft(100));
        assertEquals(RunState.Event.NONE, s.tick(499));
        assertEquals(RunState.Event.TIMEOUT, s.tick(500));
        assertEquals(1, s.deaths());
        assertEquals(1, s.lastCheckpoint());
        assertEquals(400, s.timeLeft(500), "back at its checkpoint: the time again");
        assertEquals(RunState.Event.CHECKPOINT, s.checkpoint(2, 600));
        assertEquals(-1, s.timeLeft(600), "reached in time: no clock");
    }

    @Test
    void vanishingBlocksCrackThenGoUntilAReset() {
        Cell c = new Cell(1, 2, 3);
        Gadget.Vanish v = new Gadget.Vanish("v", List.of(c), "white_wool", 20);
        GadgetState g = new GadgetState();
        assertTrue(g.solid(v, c, 0));
        assertEquals(-1, g.crack(v, c, 0));
        assertTrue(g.stepOn(v, c, 100));
        assertFalse(g.stepOn(v, c, 105), "only the first step starts it");
        assertTrue(g.solid(v, c, 119));
        assertEquals(0.5f, g.crack(v, c, 110), 1e-6);
        assertFalse(g.solid(v, c, 120));
        assertNull(g.block(v, c, 130, 130));
        int ver = g.version();
        g.reset();
        assertNotEquals(ver, g.version());
        assertTrue(g.solid(v, c, 200));
        assertEquals("white_wool", g.block(v, c, 200, 200));
    }

    @Test
    void gatesOpenAfterTheirDelayAndShutAgain() {
        Gadget.Gate gate = new Gadget.Gate("g", List.of(new Cell(0, 0, 0)), "iron_bars", new Box(0, 0, 0, 1, 1, 1), 40, 100);
        GadgetState g = new GadgetState();
        assertFalse(g.open(gate, 0));
        assertEquals(-1, g.untilOpen(gate, 0));
        assertTrue(g.call(gate, 10));
        assertFalse(g.call(gate, 20), "called already");
        assertEquals(30, g.untilOpen(gate, 20));
        assertFalse(g.open(gate, 49));
        assertTrue(g.open(gate, 50));
        assertEquals(60, g.openLeft(gate, 90));
        assertTrue(g.open(gate, 149));
        assertFalse(g.open(gate, 150));
        assertEquals("iron_bars", g.block(gate, new Cell(0, 0, 0), 150, 150));
        assertTrue(g.call(gate, 160), "shut again: it can be called again");
    }

    @Test
    void launchPadsDoNotThrowTwiceAtOnce() {
        Gadget.Launch l = new Gadget.Launch("l", new Box(0, 0, 0, 1, 1, 1), 0, 1, 0);
        GadgetState g = new GadgetState();
        assertTrue(g.launch(l, 0));
        assertFalse(g.launch(l, 5));
        assertTrue(g.launch(l, 10));
    }

    @Test
    void moversGoThereAndBackOnTheServersClock() {
        Gadget.Mover m = new Gadget.Mover("m", new Cell(10, 50, 0), List.of(new Cell(0, 0, 0), new Cell(1, 0, 0)),
                List.of(new Cell(0, 0, 0), new Cell(0, 0, 4)), "stone", 5, 10);
        assertEquals(5, m.positions().size());
        assertEquals(2 * 4 * 5 + 2 * 10, m.period());
        assertEquals(new Cell(10, 50, 0), m.at(0));
        assertEquals(new Cell(10, 50, 0), m.at(14));
        assertEquals(new Cell(10, 50, 1), m.at(15));
        assertEquals(new Cell(10, 50, 4), m.at(30));
        assertEquals(new Cell(10, 50, 4), m.at(39));
        assertEquals(new Cell(10, 50, 3), m.at(45));
        assertEquals(m.at(7), m.at(7 + m.period()));
        assertEquals(10, m.cells().size(), "every cell the 2-wide shape covers along 5 places");
        GadgetState g = new GadgetState();
        assertEquals("stone", g.block(m, new Cell(11, 50, 4), 0, 30));
        assertNull(g.block(m, new Cell(11, 50, 4), 0, 0));
    }

    @Test
    void theDayTurnsAtFiveInSeoul() {
        // 2026-11-28 04:59 KST is still the 27th's day; 05:00 is the 28th's
        assertEquals(LocalDate.of(2026, 11, 27), DailyCourse.dayOf(Instant.parse("2026-11-27T19:59:00Z")));
        assertEquals(LocalDate.of(2026, 11, 28), DailyCourse.dayOf(Instant.parse("2026-11-27T20:00:00Z")));
        assertEquals(Instant.parse("2026-11-28T20:00:00Z"), DailyCourse.nextReset(LocalDate.of(2026, 11, 28)));
        assertEquals("daily-20261128", DailyCourse.id(LocalDate.of(2026, 11, 28)));
        assertEquals(LocalDate.of(2026, 11, 28), DailyCourse.dayOf("daily-20261128"));
        assertNull(DailyCourse.dayOf("hanok"));
    }

    @Test
    void theDaysCourseIsTheSameAllDayAndDiffersDayToDay() {
        LocalDate day = LocalDate.of(2026, 11, 28);
        Course a = DailyCourse.build(day), b = DailyCourse.build(day);
        assertEquals(a.blocks().hash(), b.blocks().hash());
        assertEquals(DailyCourse.plan(day), DailyCourse.plan(day));
        List<String> plan = DailyCourse.plan(day);
        assertEquals(DailyCourse.PIECES, plan.size());
        assertEquals(plan.size(), plan.stream().distinct().count(), "no piece twice");
        int differ = 0;
        for (int k = 1; k <= 7; k++) if (!DailyCourse.plan(day.plusDays(k)).equals(plan)) differ++;
        assertEquals(7, differ, "every day of the next week has another plan");
        assertNotEquals(a.blocks().hash(), DailyCourse.build(day.plusDays(1)).blocks().hash());
    }

    @Test
    void everyDayOfThreeWeeksCanBeRun() {
        LocalDate day = LocalDate.of(2026, 12, 1);
        for (int k = 0; k < 21; k++) {
            Course c = DailyCourse.build(day.plusDays(k));
            assertEquals(DailyCourse.PIECES - 1, c.checkpoints().size());
            List<JumpCheck.Result> rs = JumpCheck.check(c);
            for (JumpCheck.Result r : rs) assertTrue(r.ok(), c.id() + " " + r);
            System.out.println("== " + c.id() + ": moves " + rs.size() + ", par " + Math.round(JumpCheck.par(rs)) + " s");
            assertTrue(JumpCheck.par(rs) >= 110, c.id() + " par " + JumpCheck.par(rs));
            // no two pieces built over each other: every stand's blocks are where that stand put them
            for (Course.Step s : c.route()) for (Cell x : s.to().cells()) assertNotNull(c.blocks().get(x.x(), x.y(), x.z()), c.id() + " " + s.to().name());
        }
    }

    @Test
    void recordsKeepTheBestAndTellRecordsAndFirstClears(@TempDir Path dir) throws Exception {
        Db db = DatabaseModule.sqlite(dir.resolve("stsv.db"), Logger.getLogger("test"));
        ParkourStore s = new ParkourStore(db);
        s.init();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        s.started("hanok", a, "가", 1);
        ParkourStore.Result r1 = s.finished("hanok", a, "가", 150_000, 3, new long[]{10_000, 20_000}, 2);
        assertTrue(r1.pb() && r1.record() && r1.firstClearEver() && r1.firstClearMine());
        s.started("hanok", b, "나", 3);
        ParkourStore.Result r2 = s.finished("hanok", b, "나", 160_000, 0, new long[]{9_000, 21_000}, 4);
        assertTrue(r2.pb() && !r2.record() && !r2.firstClearEver() && r2.firstClearMine());
        ParkourStore.Result r3 = s.finished("hanok", b, "나", 140_000, 1, new long[]{8_000, 18_000}, 5);
        assertTrue(r3.pb() && r3.record());
        assertEquals(150_000, r3.oldRecord());
        ParkourStore.Result r4 = s.finished("hanok", b, "나", 145_000, 0, new long[]{8_500, 18_500}, 6);
        assertFalse(r4.pb());
        assertEquals(140_000, s.best("hanok"));
        assertEquals(List.of(b, a), s.top("hanok", 5).stream().map(ParkourStore.Row::player).toList());
        assertEquals(1, s.rank("hanok", b));
        assertEquals(2, s.rank("hanok", a));
        assertEquals(2, s.finishers("hanok"));
        s.gaveUp("hanok", a, "가", 4, 7);
        assertEquals(7, s.get("hanok", a).deaths());
        assertEquals(3, s.get("hanok", b).clears());
        // read back from the database
        Thread.sleep(200);
        Db again = DatabaseModule.sqlite(dir.resolve("stsv.db"), Logger.getLogger("test"));
        ParkourStore t = new ParkourStore(again);
        t.init();
        assertEquals(140_000, t.best("hanok"));
        assertArrayEquals(new long[]{8_000, 18_000}, t.get("hanok", b).splits());
        assertEquals(1, t.get("hanok", b).bestDeaths());
        assertEquals(1, t.reset("hanok", a).get());
        assertNull(t.get("hanok", a));
        db.close();
        again.close();
    }

    @Test
    void aCourseFileRoundTripsItsGadgets() {
        Draft d = new Draft();
        Course.Stand a = d.pad("a", 0, 100, 0, 2, 2, "stone");
        d.start(a, 1, 1, -90);
        d.go(d.pad("b", 5, 100, 0, 7, 2, "stone"));
        d.checkpoint(6, 1, -90);
        d.finish(6, 1, 90);
        d.gadget(new Gadget.Vanish("v", List.of(new Cell(3, 100, 1)), "white_wool", 20));
        d.gadget(new Gadget.Mover("m", new Cell(10, 100, 0), List.of(new Cell(0, 0, 0)), List.of(new Cell(0, 0, 0), new Cell(0, 5, 0)), "stone", 4, 20));
        d.gadget(new Gadget.Launch("l", new Box(1, 101, 1, 2, 102, 2), 0.5, 1.2, 0));
        d.gadget(new Gadget.Portal("p", new Box(1, 101, 1, 2, 103, 2), new Spot(50.5, 120, 3.5, 90), true));
        d.gadget(new Gadget.Gate("g", List.of(new Cell(4, 101, 1)), "iron_bars", new Box(0, 100, 0, 3, 103, 3), 40, 100));
        d.gadget(new Gadget.LowGravity("z", new Box(0, 90, 0, 30, 130, 10), 2));
        d.gadget(new Gadget.Timed("t", 0, 25));
        Course c = d.course("mine", "내 코스", "", 4, 0, 0, 80, 1000);
        YamlConfiguration y = CourseFile.write(c);
        YamlConfiguration back = new YamlConfiguration();
        assertNotNull(y.saveToString());
        try {
            back.loadFromString(y.saveToString());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        Course r = CourseFile.read("mine", back);
        assertEquals("내 코스", r.name());
        assertEquals(c.start(), r.start());
        assertEquals(1, r.checkpoints().size());
        assertEquals(c.checkpoints().getFirst().spot(), r.checkpoints().getFirst().spot());
        assertEquals(c.finishSpot(), r.finishSpot());
        assertEquals(80, r.killY());
        assertEquals(c.gadgets(), r.gadgets());
        assertThrows(IllegalArgumentException.class, () -> CourseFile.read("x", new YamlConfiguration()));
    }
}
