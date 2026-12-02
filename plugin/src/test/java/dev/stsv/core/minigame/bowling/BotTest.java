package dev.stsv.core.minigame.bowling;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The bot: legal balls, a sensible plan, and each level's average over many games in its band. */
class BotTest {

    private static double average(Bot.Level level, int games, long seed) {
        Random r = new Random(seed);
        double sum = 0;
        for (int i = 0; i < games; i++) {
            Score s = Bot.game(level, r);
            assertTrue(s.complete());
            assertTrue(s.total() >= 0 && s.total() <= Score.PERFECT);
            sum += s.total();
        }
        return sum / games;
    }

    @Test
    void easyAveragesAboutAHundred() {
        double avg = average(Bot.Level.EASY, 40, 21);
        assertTrue(avg >= 90 && avg <= 110, "쉬움 " + avg);
    }

    @Test
    void normalAveragesAboutOneFifty() {
        double avg = average(Bot.Level.NORMAL, 40, 22);
        assertTrue(avg >= 140 && avg <= 160, "보통 " + avg);
    }

    @Test
    void hardAveragesAboutTwoHundred() {
        double avg = average(Bot.Level.HARD, 40, 23);
        assertTrue(avg >= 190 && avg <= 220, "어려움 " + avg);
    }

    @Test
    void itsBallsAreLegalAndItGoesForWhatStands() {
        Random r = new Random(1);
        Physics lane = new Physics();
        for (Bot.Level level : Bot.Level.values()) {
            Throw t = Bot.choose(lane, level, r);
            assertEquals(t, t.legal());
        }
        assertEquals(10, lane.standing(), "choosing rolls nothing on the real lane");
        // with all ten up the plan is a pocket ball that takes most of them
        Throw plan = Bot.plan(lane, Bot.Level.HARD, new Random(2));
        assertTrue(lane.copy().play(plan) >= 9, "the plan as aimed");
        // one pin left in a corner: the plan picks it up
        for (int corner : new int[]{6, 9, 0}) {
            Physics one = new Physics();
            for (int i = 0; i < Lane.PINS; i++) if (i != corner) one.pin(i).on = false;
            assertEquals(1, one.copy().play(Bot.plan(one, Bot.Level.HARD, new Random(3))), "pin " + (corner + 1));
        }
        assertEquals(Bot.Level.HARD, Bot.Level.of("어려움"));
        assertEquals(Bot.Level.EASY, Bot.Level.of("easy"));
        assertEquals(null, Bot.Level.of("x"));
        assertTrue(Bot.Level.EASY.aimNoise > Bot.Level.NORMAL.aimNoise && Bot.Level.NORMAL.aimNoise > Bot.Level.HARD.aimNoise);
    }
}
