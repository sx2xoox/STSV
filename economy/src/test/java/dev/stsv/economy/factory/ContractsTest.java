package dev.stsv.economy.factory;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 주간 수출 계약 (Contracts) against the real factory.yml. */
class ContractsTest {

    static long raw(FactorySpec s, String id) {
        FactorySpec.Pallet p = FactorySpec.pallet(id);
        return p.size() == FactorySpec.Size.BASIC ? 45_000 : s.mixed().get(p.size());
    }

    @Test
    void aWeeksBoardIsTheSameAfterARestartAndHasEveryFactory() {
        FactorySpec s = FactoryTest.spec();
        List<Contracts.Offer> a = Contracts.board(s.contracts(), s, 42, 7, Map.of(), id -> raw(s, id));
        List<Contracts.Offer> b = Contracts.board(s.contracts(), s, 42, 7, Map.of(), id -> raw(s, id));
        assertEquals(a, b);
        assertEquals(s.contracts().perWeek(), a.size());
        for (String job : s.kinds().keySet()) assertTrue(a.stream().anyMatch(o -> o.job().equals(job)), job + " has a contract");
        assertTrue(a.getLast().big(), "the last is a 대형 contract");
        assertNotEquals(a, Contracts.board(s.contracts(), s, 42, 8, Map.of(), id -> raw(s, id)), "a new week, a new board");
        for (Contracts.Offer o : a) {
            assertTrue(o.pallets() >= 2 && o.pallets() <= 60, o.toString());
            assertTrue(o.ratio() >= s.contracts().minRatio() - 1e-9, o.toString());
            assertTrue(o.minQuality() >= 1 && o.minQuality() <= 3);
        }
    }

    @Test
    void aContractPaysMoreThanTheSpotPriceAndMoreAtLaterStages() {
        FactorySpec s = FactoryTest.spec();
        Contracts.Spec cs = s.contracts();
        Contracts.Offer o = new Contracts.Offer(0, "일본", "farmer", FactorySpec.Size.BASIC, 20, 1.1, 1, false, false);
        long raw = 45_000;
        long spot = Math.round(raw * s.export().quality(1) * s.export().ratio());
        long one = Contracts.unitPay(s, cs, o, 1, 1, raw), two = Contracts.unitPay(s, cs, o, 2, 1, raw);
        assertTrue(one > spot, "a contract beats the spot price");
        assertTrue(two > one, "2단계 is paid more");
        assertTrue(Contracts.unitPay(s, cs, o, 1, 3, raw) > one, "최상 is paid more");
        assertEquals(Math.round(cs.deposit() * raw * 20), Contracts.deposit(cs, o, raw));
    }

    @Test
    void whatSoldALotLastWeekIsOfferedLower() {
        FactorySpec s = FactoryTest.spec();
        List<Contracts.Offer> plain = Contracts.board(s.contracts(), s, 5, 3, Map.of(), id -> raw(s, id));
        Map<String, Integer> sold = new HashMap<>();
        for (Contracts.Offer o : plain) sold.put(o.product(), 1000);
        List<Contracts.Offer> after = Contracts.board(s.contracts(), s, 5, 3, sold, id -> raw(s, id));
        for (int i = 0; i < plain.size(); i++) {
            assertTrue(after.get(i).ratio() < plain.get(i).ratio(), "the 곡선 lowers " + plain.get(i));
            assertTrue(after.get(i).ratio() >= plain.get(i).ratio() * s.contracts().curveFloor() - 0.01, "but not under the floor");
        }
    }

    @Test
    void dealsKeepTheirProgressAndLoseOnlyTheUndeliveredShare() {
        Contracts.Offer o = new Contracts.Offer(3, "미국", "cook", FactorySpec.Size.M, 10, 1.15, 2, true, false);
        Contracts.Deal d = new Contracts.Deal(9, o, 123_456L, 0, 100_000);
        assertEquals(100_000, d.forfeit());
        d = d.delivered(4);
        assertEquals(6, d.left());
        assertEquals(60_000, d.forfeit());
        assertFalse(d.full());
        assertTrue(d.delivered(6).full());
        assertEquals(0, d.delivered(6).forfeit());
        assertTrue(o.takes("cook", FactorySpec.Size.M, 2));
        assertFalse(o.takes("cook", FactorySpec.Size.M, 1), "below its quality");
        assertFalse(o.takes("cook", FactorySpec.Size.L, 3), "another product");
        // stored and read back
        List<Contracts.Deal> back = Contracts.decodeDeals(Contracts.encodeDeals(List.of(d)));
        assertEquals(List.of(d), back);
        assertEquals(List.of(o), Contracts.decodeOffers(Contracts.encodeOffers(List.of(o))));
        assertEquals(Map.of("cook_m", 5, "farmer_basic", 2), Contracts.decodeCounts(Contracts.encodeCounts(Map.of("cook_m", 5, "farmer_basic", 2))));
        // a company's extra column
        Company c = new Company(java.util.UUID.randomUUID(), "금빛", "cook", "#ffffff", 0);
        c.deals.add(d);
        c.more.put("autoin", "1");
        Company r = new Company(c.owner, "금빛", "cook", "#ffffff", 0);
        r.readExtra(c.extraText());
        assertEquals(c.deals, r.deals);
        assertEquals("1", r.more.get("autoin"));
    }
}
