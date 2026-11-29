package dev.stsv.core.minigame.ability.abilities;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pure rules of the mind-game abilities: the gambler's die, the curse's back and bans, the mirror, the drain. */
class MindGameRulesTest {

    @Test
    void theDieIsFairAndLuckTakesTheWorstFacesOff() {
        for (int luck = 0; luck <= 2; luck++) {
            Map<Integer, Integer> seen = new HashMap<>();
            int n = 6000;
            for (int i = 0; i < n; i++) seen.merge(Gambler.face(i / (double) n, luck), 1, Integer::sum);
            assertEquals(6 - luck, seen.size(), "faces left with luck " + luck);
            for (int f = 1; f <= luck; f++) assertFalse(seen.containsKey(f), "face " + f + " is off with luck " + luck);
            for (int c : seen.values()) assertEquals(n / (6.0 - luck), c, 2, "equally likely");
        }
        assertEquals(6, Gambler.face(0.999999, 0));
        assertEquals(6, Gambler.face(1.0, 0), "r = 1 stays on the die");
        assertEquals(1, Gambler.face(0, 0));
        assertEquals(6, Gambler.face(0.3, 9), "luck never takes the last face");
        assertTrue(Gambler.bad(1) && Gambler.bad(2) && !Gambler.bad(3));
        assertEquals(7, Gambler.FACE.length);
    }

    @Test
    void theCurseKnowsABackFromAFace() {
        // curser due north (+z ahead): looking north faces them, south is a back
        assertFalse(Curse.turnedAway(0, 1, 0, 5, 120));
        assertTrue(Curse.turnedAway(0, -1, 0, 5, 120));
        // 50 degrees off is still facing (inside the 120 cone), 70 off is a back
        double a = Math.toRadians(50), b = Math.toRadians(70);
        assertFalse(Curse.turnedAway(Math.sin(a), Math.cos(a), 0, 5, 120));
        assertTrue(Curse.turnedAway(Math.sin(b), Math.cos(b), 0, 5, 120));
        assertFalse(Curse.turnedAway(0, 0, 0, 5, 120), "no direction: no punishment");
        assertFalse(Curse.turnedAway(0, 1, 0, 0, 120), "on top of each other: no punishment");
    }

    @Test
    void everyBanCanComeUp() {
        Set<Curse.Ban> seen = EnumSet.noneOf(Curse.Ban.class);
        for (int i = 0; i <= 100; i++) seen.add(Curse.Ban.pick(i / 100.0));
        assertEquals(EnumSet.allOf(Curse.Ban.class), seen);
        assertEquals(Curse.Ban.SKILL, Curse.Ban.pick(1.0));
    }

    @Test
    void paybackAndDrainAreBounded() {
        assertEquals(8, Mirror.payback(4, 2, 10), 1e-9);
        assertEquals(10, Mirror.payback(8, 2, 10), 1e-9, "never more than the cap (no one-shots)");
        assertEquals(0, Mirror.payback(-3, 2, 10), 1e-9);
        assertEquals(0.54, Vampire.drain(3.6, 15), 1e-9);
        assertEquals(0, Vampire.drain(-1, 15), 1e-9);
    }

    @Test
    void aDisguiseSwaysButDoesNotWalk() {
        assertFalse(Disguise.moved(0.05, 0, 0.05, 0.15));
        assertTrue(Disguise.moved(0.2, 0, 0, 0.15));
        assertTrue(Disguise.moved(0, 0.5, 0, 0.15), "a jump");
        assertFalse(Disguise.moved(0, -0.1, 0, 0.15));
    }
}
