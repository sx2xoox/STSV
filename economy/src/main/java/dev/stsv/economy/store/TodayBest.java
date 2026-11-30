package dev.stsv.economy.store;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Each worker's best shift pay today (the clock-out receipt's "오늘 최고"): kept in memory for the calendar day (a restart
 * forgets it, so the first shift after one is not compared). Pure (unit-tested).
 */
final class TodayBest {

    private record Best(int day, long pay) {}

    private final Map<UUID, Best> best = new HashMap<>();

    /** Records a shift's pay; returns today's best before it (-1: none yet today). */
    long record(UUID worker, int day, long pay) {
        Best b = best.get(worker);
        long before = b != null && b.day() == day ? b.pay() : -1;
        if (pay > before) best.put(worker, new Best(day, pay));
        return before;
    }
}
