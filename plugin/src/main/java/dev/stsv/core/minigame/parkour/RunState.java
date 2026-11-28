package dev.stsv.core.minigame.parkour;

import java.util.Arrays;

/**
 * One runner's run on a course, by server ticks: waiting on the start pad, running (the clock from leaving the pad),
 * finished. Checkpoints count only in order (a later one before an earlier is "missed"); a fall sends the runner back
 * to the last checkpoint and counts; before the first checkpoint, stepping back on the start pad stops the clock
 * (leave it again to start afresh). A timed section (a {@link Gadget.Timed}) gives its seconds from reaching its
 * checkpoint, again from each return there; running out is a fall. Pure (unit-tested).
 */
public final class RunState {

    public enum Phase { READY, RUNNING, FINISHED }

    /** What a call did. */
    public enum Event { NONE, STARTED, RESET, CHECKPOINT, MISSED, FINISHED, FELL, TIMEOUT }

    private final Course course;
    private Phase phase = Phase.READY;
    private long startTick;
    private int last = -1;
    private final long[] splits;
    private int deaths;
    private long finishTicks;
    private long deadline = -1;
    private int timedFrom = Integer.MIN_VALUE;
    /** set when the clock was started together with others (같이 출발): leaving the pad does not restart it */
    private boolean group;

    public RunState(Course course) {
        this.course = course;
        this.splits = new long[course.checkpoints().size()];
        Arrays.fill(splits, -1);
    }

    public Phase phase() {
        return phase;
    }

    public int lastCheckpoint() {
        return last;
    }

    public int deaths() {
        return deaths;
    }

    /** Ticks since the clock started (frozen once finished), 0 before. */
    public long elapsed(long tick) {
        return switch (phase) {
            case READY -> 0;
            case RUNNING -> Math.max(0, tick - startTick);
            case FINISHED -> finishTicks;
        };
    }

    /** The ticks at which checkpoint i was reached (since the start), or -1. */
    public long split(int i) {
        return i >= 0 && i < splits.length ? splits[i] : -1;
    }

    public long[] splits() {
        return splits.clone();
    }

    public long finishTicks() {
        return finishTicks;
    }

    /** Ticks left of a timed section, or -1 when none runs. */
    public long timeLeft(long tick) {
        return deadline < 0 ? -1 : Math.max(0, deadline - tick);
    }

    /** Starts the clock for everyone at once (같이 출발): leaving the pad then changes nothing. */
    public Event startTogether(long tick) {
        phase = Phase.RUNNING;
        startTick = tick;
        group = true;
        armTimed(-1, tick);
        return Event.STARTED;
    }

    /** The runner stepped off the start pad. */
    public Event leftStart(long tick) {
        if (phase != Phase.READY || group) return Event.NONE;
        phase = Phase.RUNNING;
        startTick = tick;
        armTimed(-1, tick);
        return Event.STARTED;
    }

    /** The runner stands on the start pad: before the first checkpoint, the clock stops (and starts again on leaving). */
    public Event onStart(long tick) {
        if (phase == Phase.RUNNING && last < 0 && !group) {
            reset();
            return Event.RESET;
        }
        return Event.NONE;
    }

    /** The runner stepped into checkpoint i's box. */
    public Event checkpoint(int i, long tick) {
        if (phase != Phase.RUNNING || i <= last) return Event.NONE;
        if (i != last + 1) return Event.MISSED;
        last = i;
        splits[i] = tick - startTick;
        if (timedFrom != Integer.MIN_VALUE && i > timedFrom) {
            deadline = -1;
            timedFrom = Integer.MIN_VALUE;
        }
        armTimed(i, tick);
        return Event.CHECKPOINT;
    }

    /** The runner stepped into the finish. */
    public Event finish(long tick) {
        if (phase != Phase.RUNNING) return Event.NONE;
        if (last != splits.length - 1) return Event.MISSED;
        phase = Phase.FINISHED;
        finishTicks = tick - startTick;
        deadline = -1;
        return Event.FINISHED;
    }

    /** The runner fell: counted, back to the last checkpoint (the returned index, -1 = the start). */
    public int fall(long tick) {
        if (phase == Phase.RUNNING) deaths++;
        if (timedFrom != Integer.MIN_VALUE) {
            if (last == timedFrom) deadline = tick + timedTicks(timedFrom);
            else {
                deadline = -1;
                timedFrom = Integer.MIN_VALUE;
            }
        }
        return last;
    }

    /** Every tick: a timed section running out is a fall (TIMEOUT; the caller sends them back as for a fall). */
    public Event tick(long tick) {
        if (phase == Phase.RUNNING && deadline >= 0 && tick >= deadline) {
            fall(tick);
            return Event.TIMEOUT;
        }
        return Event.NONE;
    }

    /** Back to the very start: the clock stopped, nothing reached. */
    public void reset() {
        phase = Phase.READY;
        last = -1;
        Arrays.fill(splits, -1);
        deaths = 0;
        finishTicks = 0;
        deadline = -1;
        timedFrom = Integer.MIN_VALUE;
        group = false;
    }

    private long timedTicks(int from) {
        Gadget.Timed t = course.timedFrom(from);
        return t == null ? 0 : t.seconds() * 20L;
    }

    private void armTimed(int from, long tick) {
        Gadget.Timed t = course.timedFrom(from);
        if (t == null) return;
        timedFrom = from;
        deadline = tick + t.seconds() * 20L;
    }
}
