package dev.stsv.economy.assets;

import java.util.ArrayDeque;
import java.util.function.LongSupplier;

/**
 * The main-thread work of 관리자 자산 (copying a container's items, an online player's inventory), run a little each tick:
 * steps are taken from the queues until the tick's budget is spent (the step that crosses it finishes; none is cut). Urgent
 * steps (an admin waiting, a container just closed) go before background ones (chunks that loaded, the slow pass). A step
 * may queue more steps (a chunk queues its containers). Pure: the clock is passed in (unit-tested with a fake one).
 *
 * <p>Counts what it did: the most time any tick took, the most any step took, the total, for /관리자 자산 상태 and the log.
 */
public final class TickBudget {

    private final ArrayDeque<Runnable> urgent = new ArrayDeque<>();
    private final ArrayDeque<Runnable> background = new ArrayDeque<>();
    private final LongSupplier clock;
    private final int maxBackground;

    private long ticks, busyTicks, steps, totalNanos, maxTickNanos, maxStepNanos, dropped;

    public TickBudget(LongSupplier clock, int maxBackground) {
        this.clock = clock;
        this.maxBackground = maxBackground;
    }

    public void urgent(Runnable r) {
        urgent.add(r);
    }

    /** false when the background queue is full (the step is dropped: the next pass or chunk load sees it again). */
    public boolean background(Runnable r) {
        if (background.size() >= maxBackground) {
            dropped++;
            return false;
        }
        background.add(r);
        return true;
    }

    public int pending() {
        return urgent.size() + background.size();
    }

    public int pendingBackground() {
        return background.size();
    }

    /**
     * One tick: runs steps until budgetNanos is spent or nothing is left. Background steps run only when backgroundOk.
     * Returns the nanoseconds used. A step that throws is counted and dropped (the error goes to the caller's handler).
     */
    public long tick(long budgetNanos, boolean backgroundOk, java.util.function.Consumer<RuntimeException> onError) {
        ticks++;
        if (urgent.isEmpty() && (!backgroundOk || background.isEmpty())) return 0;
        busyTicks++;
        long start = clock.getAsLong();
        long used = 0;
        while (used < budgetNanos) {
            Runnable r = urgent.poll();
            if (r == null && backgroundOk) r = background.poll();
            if (r == null) break;
            long s = clock.getAsLong();
            try {
                r.run();
            } catch (RuntimeException e) {
                if (onError != null) onError.accept(e);
            }
            long took = clock.getAsLong() - s;
            steps++;
            maxStepNanos = Math.max(maxStepNanos, took);
            used = clock.getAsLong() - start;
        }
        totalNanos += used;
        maxTickNanos = Math.max(maxTickNanos, used);
        return used;
    }

    public void clear() {
        urgent.clear();
        background.clear();
    }

    public record Stats(long ticks, long busyTicks, long steps, long totalNanos, long maxTickNanos, long maxStepNanos, long dropped) {
        /** Average per busy tick, in microseconds. */
        public double avgBusyMicros() {
            return busyTicks == 0 ? 0 : totalNanos / 1000.0 / busyTicks;
        }
    }

    public Stats stats() {
        return new Stats(ticks, busyTicks, steps, totalNanos, maxTickNanos, maxStepNanos, dropped);
    }

    public void resetStats() {
        ticks = busyTicks = steps = totalNanos = maxTickNanos = maxStepNanos = dropped = 0;
    }
}
