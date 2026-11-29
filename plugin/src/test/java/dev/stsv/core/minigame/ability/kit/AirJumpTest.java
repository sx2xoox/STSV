package dev.stsv.core.minigame.ability.kit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The second jump: a fresh press in the air fires once; the take-off's held press never does; landing charges it. */
class AirJumpTest {

    @Test
    void aFreshPressInTheAirFiresOnce() {
        AirJump a = new AirJump();
        assertFalse(a.update(true, true), "the take-off itself");
        assertFalse(a.update(true, false), "still holding the take-off's press");
        assertFalse(a.update(true, false));
        assertFalse(a.update(false, false), "let go");
        assertTrue(a.update(true, false), "pressed again in the air");
        assertFalse(a.ready());
        assertFalse(a.update(false, false));
        assertFalse(a.update(true, false), "only one");
    }

    @Test
    void landingChargesItAgainAndAQuickTapNeedsAMomentInTheAir() {
        AirJump a = new AirJump();
        a.update(false, true);
        assertFalse(a.update(true, false), "one tick off the ground is too soon (a stair, a step)");
        a.update(false, false);
        assertTrue(a.update(true, false));
        a.update(false, true);
        assertTrue(a.ready(), "landed");
        a.update(false, false);
        a.update(false, false);
        assertTrue(a.update(true, false));
        a.recharge();
        a.update(false, false);
        assertTrue(a.update(true, false), "a skill gave it back");
    }
}
