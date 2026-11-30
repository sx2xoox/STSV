package dev.stsv.core.util;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A set bought in the donation shop celebrates once: its pieces' own celebrations are held back while it is handed over. */
class CelebrationsTest {

    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test
    void aHeldPlayersPiecesAreCountedNotCelebrated() {
        Celebrations c = new Celebrations();
        c.hold(A);
        int celebrated = 0;
        for (int i = 0; i < 9; i++) if (!c.absorb(A, "stsv:piece_" + i)) celebrated++;   // the grant command's own check
        assertEquals(0, celebrated, "nine pieces of a set: no title of their own");
        List<String> noted = c.release(A);
        assertEquals(9, noted.size(), "the buyer celebrates once, knowing there were nine");
        assertEquals("stsv:piece_0", noted.getFirst());
        assertFalse(c.holding(A));
    }

    @Test
    void outsideAPurchaseEveryGrantCelebratesAsBefore() {
        Celebrations c = new Celebrations();
        assertFalse(c.absorb(A, "stsv:wings"), "an admin's grant, a reward: celebrated where it happens");
        c.hold(A);
        assertFalse(c.absorb(B, "stsv:wings"), "another player is not held");
        c.release(A);
        assertFalse(c.absorb(A, "stsv:wings"), "released: celebrated again");
        assertTrue(c.release(A).isEmpty(), "releasing twice is harmless");
    }

    @Test
    void holdingTwiceKeepsWhatWasNoted() {
        Celebrations c = new Celebrations();
        c.hold(A);
        c.absorb(A, "x");
        c.hold(A);
        assertEquals(List.of("x"), c.release(A));
    }
}
