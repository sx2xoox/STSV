package dev.stsv.economy.stats;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 관리자 성적 only: the REAL calendar date of each economy day. The server calendar can run ahead of real time (calendar.offset:
 * the testing skip-day), so the date the calendar shows for a day is not the day it really was. Players keep seeing the
 * calendar; the admin dashboard labels a day "N일차 · 실제 MM.dd" with what is worked out here.
 *
 * <p>The real date of a day is the real date (before 05:00 = the date before) of any moment that belongs to it. Known for sure:
 * <ul>
 *   <li>stored: the date written when the day was live (eco_day_real, first write wins), from this version on;</li>
 *   <li>day 1 = the date of calendar.epoch (the calendar starts with no offset) and today = today;</li>
 *   <li>exact: a request delivered on day d (eco_request_done) paired with its reward in the ledger (its time).</li>
 * </ul>
 * And bounds: a player with a row on day d (eco_activity: written while they were online that day) was online after their
 * first ever join, so that day is no earlier than that join's date.
 *
 * <p>Between two days the real date moves by 0 (a skip) or 1 (a real day turned, or a day the server was off): the calendar
 * only ever adds one day at a time. With that, the known days and bounds narrow every other day to a range; a day whose range is
 * one date is resolved, any other is unknown ("?"), never guessed. Evidence that contradicts itself resolves nothing beyond the
 * stored dates. Pure: unit-tested.
 */
public final class RealDates {

    private RealDates() {}

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");

    /** The real calendar date of a moment (before resetHour = the date before), as the calendar has it without the offset. */
    public static LocalDate realDate(long t, ZoneId zone, int resetHour) {
        return Instant.ofEpochMilli(t).atZone(zone).minusHours(resetHour).toLocalDate();
    }

    /**
     * Day -> real date for the days 1..lastDay the evidence fixes (absent: unknown).
     *
     * @param first      the real date of day 1 (the epoch's), null if not known
     * @param today      the real date of lastDay (today)
     * @param stored     dates written live (always kept)
     * @param exact      dates seen for a day (a day with two different dates is ignored: one of them is wrong)
     * @param notBefore  the earliest each day can be
     */
    public static Map<Integer, LocalDate> resolve(int lastDay, LocalDate first, LocalDate today, Map<Integer, LocalDate> stored,
                                                  Map<Integer, Set<LocalDate>> exact, Map<Integer, LocalDate> notBefore) {
        Map<Integer, LocalDate> out = solve(lastDay, first, today, stored, exact, notBefore);
        if (out != null) return out;
        out = solve(lastDay, first, today, stored, Map.of(), Map.of());
        if (out != null) return out;
        Map<Integer, LocalDate> only = new HashMap<>();
        stored.forEach((d, x) -> { if (d >= 1 && d <= lastDay && x != null) only.put(d, x); });
        return only;
    }

    /** The propagation; null = the evidence contradicts itself. */
    private static Map<Integer, LocalDate> solve(int lastDay, LocalDate first, LocalDate today, Map<Integer, LocalDate> stored,
                                                 Map<Integer, Set<LocalDate>> exact, Map<Integer, LocalDate> notBefore) {
        Map<Integer, LocalDate> out = new HashMap<>();
        if (lastDay < 1 || today == null) return out;
        LocalDate[] lo = new LocalDate[lastDay + 1], hi = new LocalDate[lastDay + 1];
        LocalDate min = first != null ? first : today.minusDays(lastDay - 1L);
        for (LocalDate x : stored.values()) if (x != null && x.isBefore(min)) min = x;
        for (int d = 1; d <= lastDay; d++) {
            lo[d] = min;
            hi[d] = today;
        }
        if (!pin(lo, hi, lastDay, today)) return null;
        if (first != null && !pin(lo, hi, 1, first)) return null;
        for (Map.Entry<Integer, LocalDate> e : stored.entrySet()) {
            if (e.getValue() != null && e.getKey() >= 1 && e.getKey() <= lastDay && !pin(lo, hi, e.getKey(), e.getValue())) return null;
        }
        for (Map.Entry<Integer, Set<LocalDate>> e : exact.entrySet()) {
            int d = e.getKey();
            if (d < 1 || d > lastDay || e.getValue() == null || e.getValue().size() != 1) continue;
            if (!pin(lo, hi, d, e.getValue().iterator().next())) return null;
        }
        for (Map.Entry<Integer, LocalDate> e : notBefore.entrySet()) {
            int d = e.getKey();
            if (d < 1 || d > lastDay || e.getValue() == null) continue;
            if (e.getValue().isAfter(lo[d])) lo[d] = e.getValue();
        }
        // a day's real date is the day before's, or the date after: never earlier, never more than one later
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int d = 1; d < lastDay; d++) {
                if (lo[d].isAfter(lo[d + 1])) { lo[d + 1] = lo[d]; changed = true; }
                if (hi[d + 1].isBefore(hi[d])) { hi[d] = hi[d + 1]; changed = true; }
                if (lo[d + 1].minusDays(1).isAfter(lo[d])) { lo[d] = lo[d + 1].minusDays(1); changed = true; }
                if (hi[d].plusDays(1).isBefore(hi[d + 1])) { hi[d + 1] = hi[d].plusDays(1); changed = true; }
            }
        }
        for (int d = 1; d <= lastDay; d++) {
            if (lo[d].isAfter(hi[d])) return null;
            if (lo[d].equals(hi[d])) out.put(d, lo[d]);
        }
        return out;
    }

    private static boolean pin(LocalDate[] lo, LocalDate[] hi, int d, LocalDate x) {
        if (x.isBefore(lo[d]) || x.isAfter(hi[d])) return false;
        lo[d] = x;
        hi[d] = x;
        return true;
    }

    /**
     * Requests delivered (player -> the days of their deliveries, in order) paired with their rewards (player -> the real date of
     * each request reward in the ledger, in time order): the n-th delivery is the n-th reward. A player whose counts differ (a
     * row lost, an admin change) gives nothing: the pairing would be off.
     */
    public static Map<Integer, Set<LocalDate>> pairRequests(Map<String, List<Integer>> delivered, Map<String, List<LocalDate>> paid) {
        Map<Integer, Set<LocalDate>> out = new HashMap<>();
        for (Map.Entry<String, List<Integer>> e : delivered.entrySet()) {
            List<LocalDate> p = paid.get(e.getKey());
            if (p == null || p.size() != e.getValue().size()) continue;
            for (int i = 0; i < p.size(); i++) out.computeIfAbsent(e.getValue().get(i), k -> new TreeSet<>()).add(p.get(i));
        }
        return out;
    }

    /** day -> the latest first-join date of the players with a row that day (day, player pairs). */
    public static Map<Integer, LocalDate> notBefore(List<Map.Entry<Integer, String>> rows, Map<String, LocalDate> firstJoin) {
        Map<Integer, LocalDate> out = new HashMap<>();
        for (Map.Entry<Integer, String> r : rows) {
            LocalDate f = firstJoin.get(r.getValue());
            if (f != null) out.merge(r.getKey(), f, (a, b) -> a.isAfter(b) ? a : b);
        }
        return out;
    }

    /** "MM.dd", or "?" for unknown. */
    public static String date(LocalDate d) {
        return d == null ? "?" : MD.format(d);
    }

    /** "N일차 · 실제 MM.dd" ("?" for an unknown date). */
    public static String label(int day, LocalDate d) {
        return day + "일차 · 실제 " + date(d);
    }

    /** The note for the dashboard, null when the calendar is not moved. */
    public static String note(int offset) {
        if (offset == 0) return null;
        return offset > 0 ? "서버 달력이 실제보다 " + offset + "일 앞서 있음 (테스트용 날짜 넘기기)"
                : "서버 달력이 실제보다 " + (-offset) + "일 뒤처져 있음";
    }
}
