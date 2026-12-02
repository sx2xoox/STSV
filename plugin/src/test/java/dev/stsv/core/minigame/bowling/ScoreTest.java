package dev.stsv.core.minigame.bowling;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ten-pin scoring: the classic games, the tenth frame, what the lane is told (the next ball, the pins to set), the marks. */
class ScoreTest {

    private static Score bowl(int... pins) {
        Score s = new Score();
        for (int p : pins) s.roll(p);
        return s;
    }

    @Test
    void perfectGameIs300() {
        Score s = bowl(10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10);
        assertTrue(s.done() && s.complete() && s.perfect());
        assertEquals(300, s.total());
        assertEquals(12, s.strikes());
        assertEquals(0, s.spares());
        assertEquals(12, s.bestStreak());
        for (int f = 0; f < 10; f++) assertEquals(30 * (f + 1), s.running(f));
        assertEquals("X", s.marks(0));
        assertEquals("XXX", s.marks(9));
    }

    @Test
    void gutterGameIsZero() {
        Score s = new Score();
        for (int i = 0; i < 20; i++) assertEquals(Score.Mark.OPEN, s.roll(0));
        assertTrue(s.done());
        assertEquals(0, s.total());
        assertEquals("--", s.marks(4));
        assertEquals("--", s.marks(9));
        assertEquals(0, s.running(9));
    }

    @Test
    void allSparesOfFiveIs150() {
        Score s = new Score();
        for (int i = 0; i < 21; i++) s.roll(5);
        assertTrue(s.done());
        assertEquals(150, s.total());
        assertEquals(10, s.spares());
        assertEquals(0, s.strikes());
        assertEquals("5/", s.marks(0));
        assertEquals("5/5", s.marks(9));
    }

    @Test
    void ninesAndMissesIs90() {
        Score s = new Score();
        for (int i = 0; i < 10; i++) {
            s.roll(9);
            s.roll(0);
        }
        assertTrue(s.done());
        assertEquals(90, s.total());
        assertEquals("9-", s.marks(3));
    }

    @Test
    void aStrikeCountsTheNextTwoBallsASpareTheNextOne() {
        Score s = bowl(10, 3, 4);
        assertEquals(17, s.frameScore(0));
        assertEquals(7, s.frameScore(1));
        assertEquals(24, s.running(1));
        assertEquals(24, s.total());
        s = bowl(6, 4, 7);
        assertEquals(17, s.frameScore(0), "the spare is settled by the next ball");
        assertEquals(-1, s.frameScore(1), "the second frame is still open");
        assertEquals(24, s.total(), "17 and the 7 so far");
        // a strike's bonus is not known until two more balls
        s = bowl(10);
        assertEquals(-1, s.frameScore(0));
        assertEquals(-1, s.running(0));
        assertEquals(10, s.total());
        s = bowl(10, 10);
        assertEquals(-1, s.frameScore(0));
        assertEquals(30, s.total(), "10 + 10 and the second strike's own 10");
    }

    @Test
    void aWellKnownGame() {
        // X 7/ 9- X -8 8/ -6 X X X81 = 167
        Score s = bowl(10, 7, 3, 9, 0, 10, 0, 8, 8, 2, 0, 6, 10, 10, 10, 8, 1);
        assertTrue(s.done());
        assertEquals(167, s.total());
        int[] running = {20, 39, 48, 66, 74, 84, 90, 120, 148, 167};
        for (int f = 0; f < 10; f++) assertEquals(running[f], s.running(f), "frame " + (f + 1));
        assertEquals("X", s.marks(0));
        assertEquals("7/", s.marks(1));
        assertEquals("9-", s.marks(2));
        assertEquals("-8", s.marks(4));
        assertEquals("8/", s.marks(5));
        assertEquals("X81", s.marks(9));
        assertEquals(5, s.strikes());
        assertEquals(2, s.spares());
        assertEquals(3, s.bestStreak());
    }

    @Test
    void theTenthFrame() {
        // open: two balls, no third
        Score s = new Score();
        for (int i = 0; i < 18; i++) s.roll(0);
        assertEquals(9, s.frame());
        s.roll(3);
        assertFalse(s.done());
        assertEquals(7, s.pinsUp());
        s.roll(4);
        assertTrue(s.done() && s.frameOver());
        assertEquals(7, s.total());
        assertEquals("34", s.marks(9));
        // a spare: a third ball at ten pins
        s = new Score();
        for (int i = 0; i < 18; i++) s.roll(0);
        s.roll(3);
        assertEquals(Score.Mark.SPARE, s.roll(7));
        assertFalse(s.done());
        assertTrue(s.fresh());
        assertEquals(2, s.ball());
        assertEquals(Score.Mark.STRIKE, s.roll(10));
        assertTrue(s.done());
        assertEquals(20, s.total());
        assertEquals("3/X", s.marks(9));
        assertEquals(1, s.spares());
        assertEquals(1, s.strikes());
        // a strike and a count: the third ball is at what is left, and can make a spare
        s = new Score();
        for (int i = 0; i < 18; i++) s.roll(0);
        assertEquals(Score.Mark.STRIKE, s.roll(10));
        assertTrue(s.fresh());
        assertEquals(Score.Mark.OPEN, s.roll(6));
        assertFalse(s.fresh(), "the same rack");
        assertEquals(4, s.pinsUp());
        assertThrows(IllegalArgumentException.class, () -> bowlInto(10, 6).roll(5));
        assertEquals(Score.Mark.SPARE, s.roll(4));
        assertTrue(s.done());
        assertEquals(20, s.total());
        assertEquals("X6/", s.marks(9));
        assertEquals(1, s.strikes());
        assertEquals(1, s.spares());
        // a strike and a miss, then all ten that were left: a spare, not a strike
        s = bowlInto(10, 0);
        assertEquals(10, s.pinsUp());
        assertFalse(s.fresh(), "all ten stand, but nothing is set again");
        assertEquals(Score.Mark.SPARE, s.roll(10));
        assertEquals("X-/", s.marks(9));
        // two strikes: the third at ten again
        s = bowlInto(10, 10);
        assertTrue(s.fresh());
        s.roll(7);
        assertTrue(s.done());
        assertEquals(27, s.total());
        assertEquals("XX7", s.marks(9));
    }

    /** Nine empty frames, then these balls in the tenth. */
    private static Score bowlInto(int... tenth) {
        Score s = new Score();
        for (int i = 0; i < 18; i++) s.roll(0);
        for (int p : tenth) s.roll(p);
        return s;
    }

    @Test
    void whatTheLaneIsTold() {
        Score s = new Score();
        assertEquals(0, s.frame());
        assertEquals(0, s.ball());
        assertTrue(s.fresh());
        assertEquals(Score.Mark.OPEN, s.roll(7));
        assertFalse(s.frameOver());
        assertEquals(1, s.ball());
        assertEquals(3, s.pinsUp());
        assertThrows(IllegalArgumentException.class, () -> bowl(7).roll(4));
        assertEquals(Score.Mark.SPARE, s.roll(3));
        assertTrue(s.frameOver());
        assertEquals(1, s.frame());
        assertTrue(s.fresh());
        assertEquals(Score.Mark.STRIKE, s.roll(10));
        assertTrue(s.frameOver());
        assertEquals(2, s.frame());
        assertEquals(1, s.streak());
        s.roll(10);
        s.roll(10);
        assertEquals(3, s.streak(), "a turkey");
        s.roll(1);
        assertEquals(0, s.streak());
        assertEquals(3, s.bestStreak());
        assertThrows(IllegalStateException.class, () -> bowl(10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10).roll(1));
    }

    @Test
    void leavingKeepsWhatWasBowledAndIsNotAWholeGame() {
        Score s = bowl(10, 7, 3, 4);
        s.leave();
        assertTrue(s.done() && s.left());
        assertFalse(s.complete());
        assertFalse(s.perfect());
        assertEquals(20 + 14 + 4, s.total());
        assertEquals(20, s.running(0));
        assertEquals(38, s.running(2), "the open third frame counts what it has");
        assertEquals(-1, s.running(3), "a frame never bowled stays empty");
        assertEquals("", s.marks(5));
        // a copy is its own sheet
        Score c = bowl(3, 4).copy();
        c.roll(10);
        assertEquals(17, c.total());
    }
}
