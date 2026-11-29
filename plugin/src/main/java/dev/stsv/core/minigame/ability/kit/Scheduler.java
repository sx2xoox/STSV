package dev.stsv.core.minigame.ability.kit;

import org.bukkit.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The match's own clock for everything abilities schedule and spawn, each tied to an owner (a player's id): run by the
 * match once a tick (no Bukkit task per effect), so when an owner is out ({@link #release}) or the match ends
 * ({@link #releaseAll}) every task stops and every entity goes, whatever the ability forgot. A task that throws is
 * stopped and logged with its owner's ability; the rest go on.
 */
public final class Scheduler {

    /** A running task: cancel it to stop it early. */
    public static final class Task {
        final UUID owner;
        final String label;
        long next;
        final int period;
        int runs;
        final int maxRuns;
        final BiConsumer<Task, Integer> body;
        Runnable onEnd;
        boolean cancelled;

        Task(UUID owner, String label, long next, int period, int maxRuns, BiConsumer<Task, Integer> body) {
            this.owner = owner;
            this.label = label;
            this.next = next;
            this.period = period;
            this.maxRuns = maxRuns;
            this.body = body;
        }

        public void cancel() {
            cancelled = true;
        }

        public boolean cancelled() {
            return cancelled;
        }

        /** How many times it has run. */
        public int runs() {
            return runs;
        }

        /** Runs once when it stops (its last run, a cancel, its owner's release). */
        public Task then(Runnable r) {
            onEnd = r;
            return this;
        }
    }

    private record Tracked(UUID owner, Entity entity, long until) {}

    private final Logger log;
    private final List<Task> tasks = new ArrayList<>();
    private final List<Task> added = new ArrayList<>();
    private final List<Tracked> entities = new ArrayList<>();
    private final Map<UUID, Integer> errors = new HashMap<>();
    private long now;
    private boolean ticking;

    public Scheduler(Logger log) {
        this.log = log;
    }

    public long now() {
        return now;
    }

    /** Runs body once after delay ticks. */
    public Task later(UUID owner, String label, int delay, Runnable body) {
        return add(new Task(owner, label, now + Math.max(1, delay), 1, 1, (t, i) -> body.run()));
    }

    /**
     * Runs body every period ticks, first after delay, at most times times (0 = until cancelled). body gets the task
     * and the run index (0, 1, 2 ...).
     */
    public Task every(UUID owner, String label, int delay, int period, int times, BiConsumer<Task, Integer> body) {
        return add(new Task(owner, label, now + Math.max(0, delay), Math.max(1, period), times, body));
    }

    private Task add(Task t) {
        if (ticking) added.add(t);
        else tasks.add(t);
        return t;
    }

    /** An entity removed after ticks (0 = when its owner is released). */
    public <E extends Entity> E track(UUID owner, E entity, int ticks) {
        entities.add(new Tracked(owner, entity, ticks <= 0 ? Long.MAX_VALUE : now + ticks));
        return entity;
    }

    public void tick() {
        now++;
        ticking = true;
        try {
            Iterator<Task> it = tasks.iterator();
            while (it.hasNext()) {
                Task t = it.next();
                if (t.cancelled) {
                    it.remove();
                    finish(t);
                    continue;
                }
                if (now < t.next) continue;
                try {
                    t.body.accept(t, t.runs);
                } catch (RuntimeException e) {
                    errors.merge(t.owner == null ? new UUID(0, 0) : t.owner, 1, Integer::sum);
                    log.log(Level.WARNING, "[능력자 대전] 작업 오류 (" + t.label + "): 그 작업만 멈춤", e);
                    t.cancelled = true;
                }
                t.runs++;
                t.next = now + t.period;
                if (t.cancelled || (t.maxRuns > 0 && t.runs >= t.maxRuns)) {
                    it.remove();
                    finish(t);
                }
            }
        } finally {
            ticking = false;
            tasks.addAll(added);
            added.clear();
        }
        Iterator<Tracked> e = entities.iterator();
        while (e.hasNext()) {
            Tracked x = e.next();
            if (!x.entity.isValid() || now >= x.until) {
                if (x.entity.isValid()) x.entity.remove();
                e.remove();
            }
        }
    }

    private void finish(Task t) {
        Runnable r = t.onEnd;
        t.onEnd = null;
        if (r == null) return;
        try {
            r.run();
        } catch (RuntimeException ex) {
            log.log(Level.WARNING, "[능력자 대전] 작업 마무리 오류 (" + t.label + ")", ex);
        }
    }

    /** Stops everything of an owner and removes their entities. */
    public void release(UUID owner) {
        List<Task> gone = new ArrayList<>();
        for (List<Task> l : List.of(tasks, added)) {
            for (Iterator<Task> it = l.iterator(); it.hasNext(); ) {
                Task t = it.next();
                if (owner.equals(t.owner)) {
                    it.remove();
                    t.cancelled = true;
                    gone.add(t);
                }
            }
        }
        for (Task t : gone) finish(t);
        for (Iterator<Tracked> it = entities.iterator(); it.hasNext(); ) {
            Tracked x = it.next();
            if (owner.equals(x.owner)) {
                if (x.entity.isValid()) x.entity.remove();
                it.remove();
            }
        }
    }

    public void releaseAll() {
        List<Task> gone = new ArrayList<>(tasks);
        gone.addAll(added);
        tasks.clear();
        added.clear();
        for (Task t : gone) {
            t.cancelled = true;
            finish(t);
        }
        for (Tracked x : entities) if (x.entity.isValid()) x.entity.remove();
        entities.clear();
    }

    public int size() {
        return tasks.size() + added.size();
    }

    public int entityCount() {
        return entities.size();
    }

    public int errors(UUID owner) {
        return errors.getOrDefault(owner, 0);
    }
}
