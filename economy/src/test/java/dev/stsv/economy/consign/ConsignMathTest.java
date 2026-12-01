package dev.stsv.economy.consign;

import dev.stsv.economy.dock.Payday;
import dev.stsv.economy.driver.DriverSpec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 위탁 운송 · 서버 화물 (README; docs/plans/5세대_최종안.md 2 · 3장): who gets what, who may haul, the day's freight. */
class ConsignMathTest {

    @Test
    void theFeeSplitsTheSale() {
        assertEquals(new ConsignMath.Split(100_000, 100_000, 0), ConsignMath.split(100_000, 0));
        assertEquals(new ConsignMath.Split(100_000, 88_000, 12_000), ConsignMath.split(100_000, 12));
        assertEquals(new ConsignMath.Split(100_000, 0, 100_000), ConsignMath.split(100_000, 100));
        // rounds the fee, the owner gets the rest: never a gold lost or made
        ConsignMath.Split odd = ConsignMath.split(12_345, 15);
        assertEquals(1_852, odd.carrier());
        assertEquals(12_345, odd.owner() + odd.carrier());
        // out of range is clamped
        assertEquals(0, ConsignMath.split(5_000, -5).carrier());
        assertEquals(5_000, ConsignMath.split(5_000, 150).carrier());
    }

    @Test
    void directAndDriverEstimatesFollowTheTable() {
        // the plan's example: 기준가 24만 at a dock paying 72% = 172,800; 운송료 15%
        long sale = 172_800;
        ConsignMath.Estimate direct = ConsignMath.direct(sale, 15);
        assertEquals(25_920, direct.mine());
        assertEquals(146_880, direct.owner());
        assertTrue(direct.ok());
        // a driver at 87%: both x 87%
        ConsignMath.Estimate a = ConsignMath.driver(sale, 0.87, 0.87, true, 85, 15);
        assertEquals(Math.round(150_336 * 0.15), a.mine());
        assertEquals(150_336 - a.mine(), a.owner());
        assertTrue(a.ok());
        // a 145% S driver: the owner gets more than driving it themselves would
        ConsignMath.Estimate s = ConsignMath.driver(sale, 1.45, 1.45, true, 85, 15);
        assertTrue(s.owner() > direct.owner());
        // 60% < 85%: 조건 미달; a manual one never goes with a driver
        assertFalse(ConsignMath.driver(sale, 0.60, 0.60, true, 85, 15).ok());
        assertFalse(ConsignMath.driver(sale, 1.45, 1.45, false, 0, 15).ok());
        // fee 0 and 100
        assertEquals(0, ConsignMath.driver(sale, 0.8, 0.8, true, 0, 0).mine());
        assertEquals(0, ConsignMath.driver(sale, 0.8, 0.8, true, 0, 100).owner());
    }

    @Test
    void theMinimumRatioFilter() {
        assertTrue(ConsignMath.meets(0.85, 85));
        assertTrue(ConsignMath.meets(0.8500000001, 85));
        assertFalse(ConsignMath.meets(0.849, 85));
        assertTrue(ConsignMath.meets(1.45, 120));
        assertTrue(ConsignMath.meets(0.4, 0));
    }

    @Test
    void aConsignmentIsTwentyToSixHundredThousand() {
        assertFalse(ConsignMath.allowed(19_999, 20_000, 600_000));
        assertTrue(ConsignMath.allowed(20_000, 20_000, 600_000));
        assertTrue(ConsignMath.allowed(600_000, 20_000, 600_000));
        assertFalse(ConsignMath.allowed(600_001, 20_000, 600_000));
        assertEquals(15, ConsignMath.percent(" 15% ", 0, 100));
        assertEquals(-1, ConsignMath.percent("101", 0, 100));
        assertEquals(-1, ConsignMath.percent("abc", 0, 100));
        assertEquals(120, ConsignMath.percent("120", 0, 300));
    }

    /**
     * A sealed trip carrying the hauler's own goods and two consignments, sold as DockModule#settleAway sells it: what
     * driving it there pays (the promise x the road, no 장신구), the driver's share of it in all; each consignment's part of
     * that by its promised value, x the share, split by its fee; the rest the hauler's own.
     */
    @Test
    void aSealedTripWithConsignedGoodsSplitsThroughADriversSale() {
        long total = 400_000;   // promised at sealing: own 200,000 + A 120,000 + B 80,000
        long dockPay = Payday.of(total, 1.1, 0).total();   // a road paying +10%
        assertEquals(440_000, dockPay);
        double factor = 0.8;
        java.util.function.LongUnaryOperator share = pay -> DriverSpec.share(pay, factor);
        long paid = share.applyAsLong(dockPay);
        assertEquals(352_000, paid);
        ConsignMath.TripSplit sp = ConsignMath.trip(paid, dockPay, total,
                List.of(new ConsignMath.Part(1, 120_000, 15), new ConsignMath.Part(2, 80_000, 0)), share);
        // A: 440,000 x 120/400 = 132,000 -> x 0.8 = 105,600 -> owner 89,760 · fee 15,840
        assertEquals(new ConsignMath.Split(105_600, 89_760, 15_840), sp.parts().get(0));
        // B: 88,000 -> 70,400, fee 0
        assertEquals(new ConsignMath.Split(70_400, 70_400, 0), sp.parts().get(1));
        // the hauler's own goods: the rest, the same share as their own goods would get
        assertEquals(176_000, sp.own());
        assertEquals(paid, sp.own() + sp.parts().get(0).gross() + sp.parts().get(1).gross());
        // the hauler gets own + fees, the owners their part: nothing made or lost
        long hauler = sp.own() + sp.parts().get(0).carrier() + sp.parts().get(1).carrier();
        assertEquals(paid, hauler + sp.parts().get(0).owner() + sp.parts().get(1).owner());
    }

    @Test
    void driveItYourselfTheSellerKeepsTheirOwnBonus() {
        long total = 300_000;
        long dockPay = Payday.of(total, 1.0, 0).total();
        long paid = Payday.of(total, 1.0, 0.05).total();   // their 장신구 하역 웃돈 +5%
        ConsignMath.TripSplit sp = ConsignMath.trip(paid, dockPay, total, List.of(new ConsignMath.Part(7, 300_000, 100)), x -> x);
        // the whole load is consigned: the owner's sale is the dock's pay, all of it the fee; the 장신구 extra stays the seller's
        assertEquals(new ConsignMath.Split(300_000, 0, 300_000), sp.parts().getFirst());
        assertEquals(15_000, sp.own());
        // only crates (nothing promised): nothing to split
        ConsignMath.TripSplit none = ConsignMath.trip(0, 0, 0, List.of(), x -> x);
        assertEquals(0, none.own());
        assertEquals(0, ConsignMath.gross(0, 10, 0, x -> x));
    }

    @Test
    void theDaysFreightIsTheSameForTheSameDayAndWithinBounds() {
        List<ConsignMath.Place> ts = List.of(new ConsignMath.Place("본사", "world", 0, 0), new ConsignMath.Place("항구", "world", 3000, 0));
        List<ConsignMath.Place> ds = List.of(new ConsignMath.Place("서해", "world", -6000, 0), new ConsignMath.Place("동해", "world", 9000, 0),
                new ConsignMath.Place("가까운", "world", 200, 0), new ConsignMath.Place("딴 세상", "nether", 9000, 0));
        List<String> cargo = List.of("제재소 목재", "철공소 강재");
        List<ConsignMath.Job> a = ConsignMath.freight(12, ts, ds, cargo, 4, 50_000, 100_000, 1000);
        assertEquals(4, a.size());
        assertEquals(a, ConsignMath.freight(12, ts, ds, cargo, 4, 50_000, 100_000, 1000));
        boolean differs = false;
        for (int d = 13; d < 20 && !differs; d++) differs = !a.equals(ConsignMath.freight(d, ts, ds, cargo, 4, 50_000, 100_000, 1000));
        assertTrue(differs, "another day draws other jobs");
        for (int d = 1; d < 50; d++) {
            for (ConsignMath.Job j : ConsignMath.freight(d, ts, ds, cargo, 4, 50_000, 100_000, 1000)) {
                assertTrue(j.fare() >= 50_000 && j.fare() <= 100_000, j.toString());
                assertEquals(0, j.fare() % 1000);
                assertTrue(j.straight() >= 1000, "never a dock too near: " + j);
                assertFalse(j.dock().equals("딴 세상"), "never into another world: " + j);
                assertFalse(j.terminal().equals("본사") && j.dock().equals("가까운"), "never a dock nearer than the minimum: " + j);
                assertTrue(cargo.contains(j.cargo()));
            }
        }
        // the nearest pair pays the least, the farthest the most
        assertEquals(50_000, ConsignMath.fare(3000, 3000, 9000, 50_000, 100_000));
        assertEquals(100_000, ConsignMath.fare(9000, 3000, 9000, 50_000, 100_000));
        assertEquals(75_000, ConsignMath.fare(6000, 3000, 9000, 50_000, 100_000));
        // nothing to draw from: none
        assertTrue(ConsignMath.freight(1, List.of(), ds, cargo, 4, 50_000, 100_000, 1000).isEmpty());
        assertTrue(ConsignMath.freight(1, ts, ds, cargo, 0, 50_000, 100_000, 1000).isEmpty());
    }
}
