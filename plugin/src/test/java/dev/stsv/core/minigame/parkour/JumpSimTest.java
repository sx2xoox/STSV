package dev.stsv.core.minigame.parkour;

import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The body's physics against what the game is known to allow: gaps, heights, head hitters, ladders, slime, ice. */
class JumpSimTest {

    /** A runway of 6 blocks, a gap, a 2 x 3 landing dy higher; checks the one move. */
    static JumpCheck.Result gap(int gap, int dy, String land, String ceiling) {
        Draft d = new Draft();
        Course.Stand a = d.pad("a", 0, 64, 0, 5, 2, "stone");
        Course.Stand b = d.pad("b", 6 + gap, 64 + dy, 0, 7 + gap, 2, land);
        if (ceiling != null) d.b.fill(6, 67, 0, 5 + gap, 67, 2, ceiling);
        d.start(a, 0, 1, -90);
        d.go(b);
        d.finish(7 + gap, 1, -90);
        Course c = d.course("t", "t", "", 1, 0, 0, 50, 6000);
        return JumpCheck.check(c).getFirst();
    }

    @Test
    void flatGapsUpToThreeNotFive() {
        for (int g = 1; g <= 3; g++) assertTrue(gap(g, 0, "stone", null).ok(), "gap " + g + ": " + gap(g, 0, "stone", null));
        assertFalse(gap(5, 0, "stone", null).ok(), "a 5 block gap is out of reach");
        assertTrue(gap(1, 0, "stone", null).leniency() > gap(3, 0, "stone", null).leniency(), "a short gap is more forgiving");
    }

    @Test
    void upOneNotTwo() {
        assertTrue(gap(2, 1, "stone", null).ok());
        assertTrue(gap(3, 1, "stone", null).ok());
        assertFalse(gap(1, 2, "stone", null).ok(), "two up is out of reach");
        assertTrue(gap(4, -3, "stone", null).ok(), "dropping makes long gaps");
    }

    @Test
    void headHittersShortenTheJump() {
        assertTrue(gap(3, 0, "stone", null).ok());
        // a ceiling over the gap, 2 above the runway's top: the jump is cut at once
        assertFalse(gap(3, 0, "stone", "stone").ok(), "a 3 gap under a head hitter is out of reach");
        assertTrue(gap(1, 0, "stone", "stone").ok(), "a 1 gap under one is not");
    }

    @Test
    void ladderClimbs() {
        Draft d = new Draft();
        Course.Stand a = d.pad("a", 0, 64, 0, 3, 2, "stone");
        d.b.fill(5, 64, 0, 5, 70, 2, "stone");
        for (int y = 65; y <= 70; y++) d.b.set(4, y, 1, "ladder[facing=west]");
        Course.Stand b = d.pad("b", 5, 70, 0, 7, 2, "oak_planks");
        d.start(a, 0, 1, -90);
        d.go(b, new double[]{4.9, 71, 1.5});
        d.finish(6, 1, -90);
        JumpCheck.Result r = JumpCheck.check(d.course("t", "t", "", 1, 0, 0, 50, 6000)).getFirst();
        assertTrue(r.ok(), r.toString());
    }

    @Test
    void slimeBouncesHigh() {
        Draft d = new Draft();
        Course.Stand a = d.pad("a", 0, 70, 0, 3, 2, "stone");
        d.pad("slime", 6, 64, 0, 8, 2, "slime_block");
        Course.Stand b = d.pad("b", 12, 67, 0, 13, 2, "stone");
        d.start(a, 0, 1, -90);
        d.go(b, new double[]{7.5, 1.5});
        d.finish(13, 1, -90);
        JumpCheck.Result r = JumpCheck.check(d.course("t", "t", "", 1, 0, 0, 50, 6000)).getFirst();
        assertTrue(r.ok(), r.toString());
    }

    @Test
    void iceCarriesTheRunUpFarther() {
        // from a long ice runway a 4 block gap is in reach; from stone it is not (without tricks)
        Draft d = new Draft();
        Course.Stand a = d.pad("a", -6, 64, 0, 5, 2, "blue_ice");
        Course.Stand b = d.pad("b", 10, 64, 0, 11, 2, "stone");
        d.start(a, -6, 1, -90);
        d.go(b);
        d.finish(11, 1, -90);
        JumpCheck.Result onIce = JumpCheck.check(d.course("t", "t", "", 1, 0, 0, 50, 6000)).getFirst();
        assertTrue(onIce.ok(), onIce.toString());
        assertFalse(gap(4, 0, "stone", null).leniency() > onIce.leniency(), "ice is the easier take-off");
    }
}
