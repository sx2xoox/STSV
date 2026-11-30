package dev.stsv.economy.mission;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A reroll asks twice only when it spends a 다시 뽑기권: the free ones used up and a ticket there. */
class PaidRerollTest {

    @Test
    void onlyWhenATicketIsSpent() {
        assertFalse(MissionSpec.paidReroll(0, 1, 5));   // a free one left
        assertTrue(MissionSpec.paidReroll(1, 1, 5));
        assertFalse(MissionSpec.paidReroll(1, 1, 0));   // no ticket: refused, nothing to confirm
        assertTrue(MissionSpec.paidReroll(3, 0, 1));
    }
}
