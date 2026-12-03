package dev.stsv.economy.stats;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 관리자 성적: the real date of each economy day when the calendar has been moved ahead (calendar.offset). */
class RealDatesTest {

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final LocalDate NOV5 = LocalDate.of(2026, 11, 5), NOV6 = LocalDate.of(2026, 11, 6), DEC3 = LocalDate.of(2026, 12, 3);

    @Test
    void realDateTurnsAtTheResetHour() {
        long before = ZonedDateTime.of(2026, 12, 3, 4, 59, 0, 0, SEOUL).toInstant().toEpochMilli();
        long after = ZonedDateTime.of(2026, 12, 3, 5, 0, 0, 0, SEOUL).toInstant().toEpochMilli();
        assertEquals(LocalDate.of(2026, 12, 2), RealDates.realDate(before, SEOUL, 5));
        assertEquals(DEC3, RealDates.realDate(after, SEOUL, 5));
    }

    @Test
    void labels() {
        assertEquals("12.03", RealDates.date(DEC3));
        assertEquals("?", RealDates.date(null));
        assertEquals("43일차 · 실제 12.03", RealDates.label(43, DEC3));
        assertEquals("5일차 · 실제 ?", RealDates.label(5, null));
        assertNull(RealDates.note(0));
        assertEquals("서버 달력이 실제보다 14일 앞서 있음 (테스트용 날짜 넘기기)", RealDates.note(14));
        Scores.Board b = new Scores.Board(41, 43, 1, 0, List.of("12.01", "?", "12.03"), List.of(), List.of(), Map.of(), 1).withOffset(14);
        assertEquals("41일차 · 실제 12.01", b.label(41));
        assertEquals("42일차 · 실제 ?", b.label(42));
        assertEquals("44일차 · 실제 ?", b.label(44));
        assertEquals(14, b.calendarOffset());
        String json = Scores.json(b);
        assertTrue(json.contains("\"calendarOffset\":14"), json);
        assertTrue(json.contains("\"calendarNote\":\"서버 달력이 실제보다 14일 앞서 있음 (테스트용 날짜 넘기기)\""), json);
        assertTrue(Scores.json(b.withOffset(0)).contains("\"calendarNote\":null"));
    }

    /**
     * The live server's history (2026-12-03): the economy started 11.05 (day 1), 14 skips were done on 11.06 evening (days 2..16
     * all on 11.06), then one day per real day up to day 43 = 12.03. The offset calendar shows day 43 as 12.17 and "today minus
     * days" would put day 1 on 10.22: both wrong.
     */
    @Test
    void theLiveServersDays() {
        Map<Integer, Set<LocalDate>> exact = new HashMap<>();
        // request rewards paired with their deliveries: days 16.. 42 (none on 32 and 43)
        for (int d = 16; d <= 42; d++) if (d != 32) exact.put(d, Set.of(NOV6.plusDays(d - 16)));
        // a player who first joined on 11.06 has rows on days 2..16
        Map<String, LocalDate> joined = Map.of("a", NOV5, "b", NOV6);
        List<Map.Entry<Integer, String>> seen = new ArrayList<>();
        seen.add(Map.entry(1, "a"));
        for (int d = 2; d <= 43; d++) {
            seen.add(Map.entry(d, "a"));
            seen.add(Map.entry(d, "b"));
        }
        Map<Integer, LocalDate> m = RealDates.resolve(43, NOV5, DEC3, Map.of(), exact, RealDates.notBefore(seen, joined));
        assertEquals(43, m.size(), m.toString());
        assertEquals(NOV5, m.get(1));
        for (int d = 2; d <= 16; d++) assertEquals(NOV6, m.get(d), "day " + d);
        for (int d = 17; d <= 43; d++) assertEquals(NOV6.plusDays(d - 16), m.get(d), "day " + d);
        assertEquals(LocalDate.of(2026, 11, 22), m.get(32));
    }

    /** Without the first-join bound, days 2..15 could be 11.05 or 11.06: they are "?", not guessed. */
    @Test
    void unknownStaysUnknown() {
        Map<Integer, Set<LocalDate>> exact = new HashMap<>();
        for (int d = 16; d <= 42; d++) exact.put(d, Set.of(NOV6.plusDays(d - 16)));
        Map<Integer, LocalDate> m = RealDates.resolve(43, NOV5, DEC3, Map.of(), exact, Map.of());
        assertEquals(NOV5, m.get(1));
        for (int d = 2; d <= 15; d++) assertNull(m.get(d), "day " + d);
        assertEquals(NOV6, m.get(16));
        assertEquals("?", RealDates.date(m.get(7)));
    }

    /** No skips at all: every day is the day before plus one, known from day 1 and today alone. */
    @Test
    void noOffset() {
        Map<Integer, LocalDate> m = RealDates.resolve(29, NOV5, DEC3, Map.of(), Map.of(), Map.of());
        for (int d = 1; d <= 29; d++) assertEquals(NOV5.plusDays(d - 1), m.get(d));
    }

    /** Stored (live) dates win and narrow the rest; first write wins is the store's job (INSERT IGNORE). */
    @Test
    void storedDates() {
        // 10 days, two skips at unknown times; days 4 and 8 were stored live
        Map<Integer, LocalDate> stored = Map.of(4, NOV5.plusDays(3), 8, NOV5.plusDays(5));
        Map<Integer, LocalDate> m = RealDates.resolve(10, NOV5, NOV5.plusDays(7), stored, Map.of(), Map.of());
        for (int d = 1; d <= 4; d++) assertEquals(NOV5.plusDays(d - 1), m.get(d));
        assertEquals(NOV5.plusDays(5), m.get(8));
        assertEquals(NOV5.plusDays(6), m.get(9));
        assertEquals(NOV5.plusDays(7), m.get(10));
        // days 5..7: 11.08 .. 11.10 with two skips somewhere: unknown
        assertNull(m.get(5));
        assertNull(m.get(6));
        assertNull(m.get(7));
    }

    /** Evidence that cannot all be true resolves nothing more than the stored dates and the ends. */
    @Test
    void contradictionsResolveNothingWrong() {
        Map<Integer, Set<LocalDate>> exact = Map.of(5, Set.of(NOV5.plusDays(20)));   // later than today: impossible
        Map<Integer, LocalDate> m = RealDates.resolve(10, NOV5, NOV5.plusDays(9), Map.of(), exact, Map.of());
        assertEquals(10, m.size());   // falls back to day 1 + today (no skips possible here: all known)
        for (int d = 1; d <= 10; d++) assertEquals(NOV5.plusDays(d - 1), m.get(d));
        // a day seen on two dates is ignored, not half-believed
        Map<Integer, LocalDate> two = RealDates.resolve(10, NOV5, NOV5.plusDays(8), Map.of(),
                Map.of(3, Set.of(NOV5.plusDays(1), NOV5.plusDays(2))), Map.of());
        assertNull(two.get(3));
        // stored dates that contradict day 1 and today: only they are kept
        Map<Integer, LocalDate> bad = RealDates.resolve(5, NOV5, NOV5.plusDays(4), Map.of(3, NOV5.plusDays(30)), Map.of(), Map.of());
        assertEquals(Map.of(3, NOV5.plusDays(30)), bad);
    }

    @Test
    void requestPairing() {
        Map<String, List<Integer>> delivered = Map.of("a", List.of(16, 16, 20), "b", List.of(18, 19));
        Map<String, List<LocalDate>> paid = Map.of("a", List.of(NOV6, NOV6, NOV6.plusDays(4)), "b", List.of(NOV6.plusDays(2)));
        Map<Integer, Set<LocalDate>> m = RealDates.pairRequests(delivered, paid);
        assertEquals(Set.of(NOV6), m.get(16));
        assertEquals(Set.of(NOV6.plusDays(4)), m.get(20));
        assertFalse(m.containsKey(18), "b's counts differ: not paired");
        assertFalse(m.containsKey(19));
    }

    @Test
    void firstJoinBounds() {
        Map<Integer, LocalDate> nb = RealDates.notBefore(List.of(Map.entry(2, "a"), Map.entry(2, "b"), Map.entry(3, "x")),
                Map.of("a", NOV5, "b", NOV6));
        assertEquals(NOV6, nb.get(2));
        assertNull(nb.get(3));
    }

    /** No day 1 date (epoch unknown): today is still known, the days before could have been skips: unknown. */
    @Test
    void noEpoch() {
        Map<Integer, LocalDate> m = RealDates.resolve(3, null, DEC3, Map.of(), Map.of(), Map.of());
        assertEquals(DEC3, m.get(3));
        assertNull(m.get(1));
        assertNull(m.get(2));
    }
}
