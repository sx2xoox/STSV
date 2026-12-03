package dev.stsv.economy.assets;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 관리자 자산: the main-thread work is spread over ticks within a budget. */
class TickBudgetTest {

    /** A clock that moves only when a step "works". */
    static final class Clock {
        long t;
    }

    @Test
    void stopsWhenTheBudgetIsSpent() {
        Clock c = new Clock();
        TickBudget b = new TickBudget(() -> c.t, 100);
        List<Integer> done = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            int n = i;
            b.background(() -> {
                c.t += 200_000;   // 0.2 ms each
                done.add(n);
            });
        }
        long used = b.tick(500_000, true, null);
        assertEquals(3, done.size(), "0.2 + 0.2 + 0.2: the step crossing 0.5 ms finishes, then it stops");
        assertEquals(600_000, used);
        b.tick(500_000, true, null);
        assertEquals(6, done.size());
        while (b.pending() > 0) b.tick(500_000, true, null);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), done, "in order");
        TickBudget.Stats s = b.stats();
        assertEquals(10, s.steps());
        assertEquals(600_000, s.maxTickNanos());
        assertEquals(200_000, s.maxStepNanos());
        assertEquals(4, s.busyTicks());
    }

    @Test
    void urgentFirstAndBackgroundCanWait() {
        Clock c = new Clock();
        TickBudget b = new TickBudget(() -> c.t, 100);
        List<String> done = new ArrayList<>();
        b.background(() -> done.add("bg"));
        b.urgent(() -> done.add("admin"));
        b.tick(1_000_000, false, null);
        assertEquals(List.of("admin"), done, "background held back");
        b.tick(1_000_000, true, null);
        assertEquals(List.of("admin", "bg"), done);
        assertEquals(0, b.tick(1_000_000, true, null), "an idle tick costs nothing");
    }

    @Test
    void stepsMayQueueStepsAndAFullQueueDrops() {
        Clock c = new Clock();
        TickBudget b = new TickBudget(() -> c.t, 3);
        int[] containers = {0};
        // a chunk that finds three containers queues them as steps of their own
        b.background(() -> {
            for (int i = 0; i < 3; i++) b.background(() -> containers[0]++);
        });
        b.tick(1_000_000, true, null);
        assertEquals(3, containers[0]);
        for (int i = 0; i < 3; i++) assertTrue(b.background(() -> {}));
        assertFalse(b.background(() -> {}), "the fourth is dropped");
        assertEquals(1, b.stats().dropped());
    }

    @Test
    void aFailingStepDoesNotStopTheRest() {
        Clock c = new Clock();
        TickBudget b = new TickBudget(() -> c.t, 10);
        List<RuntimeException> errors = new ArrayList<>();
        int[] ran = {0};
        b.urgent(() -> { throw new IllegalStateException("boom"); });
        b.urgent(() -> ran[0]++);
        b.tick(1_000_000, true, errors::add);
        assertEquals(1, ran[0]);
        assertEquals(1, errors.size());
    }
}
