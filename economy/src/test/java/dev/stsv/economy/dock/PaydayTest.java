package dev.stsv.economy.dock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 하역 sale breakdown: promise × road, then × (1 + 장신구), each step rounded as the payment is. */
class PaydayTest {

    @Test
    void breakdownAddsUp() {
        Payday p = Payday.of(120_000, 1.10, 0.05);
        assertEquals(12_000, p.road());
        assertEquals(6_600, p.bonus());
        assertEquals(138_600, p.total());
        assertTrue(p.extra());
        assertEquals("+10%", Payday.percent(p.roadRate()));
        assertEquals("+5%", Payday.percent(p.bonusRate()));
        assertEquals("+12,000", Payday.signed(p.road()));
    }

    @Test
    void sameAsTheOldTwoStepRounding() {
        long promised = 33_333;
        double road = 1.07, bonus = 0.033;
        long old = Math.round(Math.round(promised * road) * (1 + bonus));
        assertEquals(old, Payday.of(promised, road, bonus).total());
    }

    @Test
    void nothingExtra() {
        Payday p = Payday.of(50_000, 1, 0);
        assertFalse(p.extra());
        assertEquals(50_000, p.total());
    }

    @Test
    void lowerRoad() {
        Payday p = Payday.of(10_000, 0.9, 0);
        assertEquals(-1_000, p.road());
        assertEquals("-10%", Payday.percent(p.roadRate()));
        assertEquals("-1,000", Payday.signed(p.road()));
        assertEquals(9_000, p.total());
    }
}
