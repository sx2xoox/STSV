package dev.stsv.economy.store;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The clock-out receipt: the next ★ step and the gap to it, today's best. */
class ReceiptBonusTest {

    @Test
    void nextStepAndGap() {
        StoreSpec s = StoreSpecTest.spec();   // rating: 4.5 → 15%, 4.0 → 10%, 3.0 → 5%
        assertEquals(4.5, s.nextRating(4.4).at(), 1e-9);
        assertEquals(0.1, StoreSpec.ratingGap(4.4, s.nextRating(4.4)), 1e-9);
        assertEquals(0.1, StoreSpec.ratingGap(4.46, s.nextRating(4.46)), 1e-9);
        assertEquals(4.0, s.nextRating(3.2).at(), 1e-9);
        assertEquals(0.8, StoreSpec.ratingGap(3.2, s.nextRating(3.2)), 1e-9);
        assertEquals(3.0, s.nextRating(1.0).at(), 1e-9);
        assertEquals(4.5, s.nextRating(4.0).at(), 1e-9);   // 4.0 reached: the next is 4.5
        assertNull(s.nextRating(4.6));
        assertNull(s.nextRating(4.5));
    }

    @Test
    void todayBest() {
        TodayBest b = new TodayBest();
        UUID u = UUID.randomUUID();
        assertEquals(-1, b.record(u, 10, 30_000));
        assertEquals(30_000, b.record(u, 10, 20_000));
        assertEquals(30_000, b.record(u, 10, 40_000));
        assertEquals(40_000, b.record(u, 10, 1));
        assertEquals(-1, b.record(u, 11, 5_000));   // a new day
    }
}
