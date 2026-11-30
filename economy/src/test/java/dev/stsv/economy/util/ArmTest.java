package dev.stsv.economy.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Two-click confirm: arm, then confirm on the same thing within the window. */
class ArmTest {

    @Test
    void firstClickArmsSecondConfirms() {
        Arm<String> a = new Arm<>();
        assertFalse(a.armed("x", 0));
        assertFalse(a.click("x", 0));
        assertTrue(a.armed("x", 100));
        assertTrue(a.click("x", 100));
        assertFalse(a.armed("x", 100));   // disarmed after confirming
        assertFalse(a.click("x", 200));   // a third click arms again
    }

    @Test
    void expiresAndSwitches() {
        Arm<Integer> a = new Arm<>();
        a.click(1, 0);
        assertFalse(a.click(1, Arm.WINDOW));   // too late: armed afresh
        assertFalse(a.click(2, Arm.WINDOW + 10));   // another one: armed instead
        assertFalse(a.armed(1, Arm.WINDOW + 20));
        assertTrue(a.click(2, Arm.WINDOW + 20));
        a.click(3, 0);
        a.clear();
        assertFalse(a.armed(3, 1));
    }
}
