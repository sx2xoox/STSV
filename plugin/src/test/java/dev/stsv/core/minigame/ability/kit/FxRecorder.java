package dev.stsv.core.minigame.ability.kit;

import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.V;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * A {@link Vfx.Sink} that keeps everything it is asked to draw, with its tick, as JSON lines for tools/abilityfx (and
 * counts particles a tick for the budget). {@link #advance} moves it on a tick and runs what was scheduled for then.
 */
public class FxRecorder implements Vfx.Sink {
    public int tick;
    public final List<String> events = new ArrayList<>();
    final TreeMap<Integer, List<Runnable>> queue = new TreeMap<>();
    public final Map<Integer, Integer> perTick = new TreeMap<>();

    private void count(int n) {
        perTick.merge(tick, n, Integer::sum);
    }

    private static String pos(V at) {
        return String.format(Locale.ROOT, "\"x\":%.3f,\"y\":%.3f,\"z\":%.3f", at.x(), at.y(), at.z());
    }

    @Override
    public void dust(V at, int from, int to, float size) {
        count(1);
        events.add(String.format(Locale.ROOT, "{\"t\":%d,\"k\":\"dust\",%s,\"c\":%d,\"c2\":%d,\"s\":%.2f}", tick, pos(at), from, to, size));
    }

    @Override
    public void spawn(Kind kind, V at, int count, double spread, double speed, int rgb) {
        count(count);
        events.add(String.format(Locale.ROOT, "{\"t\":%d,\"k\":\"%s\",%s,\"n\":%d,\"sp\":%.3f,\"v\":%.3f,\"c\":%d}", tick,
                kind.name().toLowerCase(Locale.ROOT), pos(at), count, spread, speed, rgb));
    }

    @Override
    public void crumbs(V at, int count, double spread, int rgb) {
        count(count);
        events.add(String.format(Locale.ROOT, "{\"t\":%d,\"k\":\"crumb\",%s,\"n\":%d,\"sp\":%.3f,\"c\":%d}", tick, pos(at), count, spread, rgb));
    }

    @Override
    public void sound(V at, String key, float volume, float pitch) {
        events.add(String.format(Locale.ROOT, "{\"t\":%d,\"k\":\"sound\",%s,\"key\":\"%s\",\"vol\":%.2f,\"pitch\":%.2f}", tick, pos(at), key, volume, pitch));
    }

    @Override
    public void trail(V at, V to, int rgb, int ticks) {
        count(1);
        events.add(String.format(Locale.ROOT, "{\"t\":%d,\"k\":\"trail\",%s,\"tx\":%.3f,\"ty\":%.3f,\"tz\":%.3f,\"c\":%d,\"d\":%d}", tick, pos(at),
                to.x(), to.y(), to.z(), rgb, ticks));
    }

    @Override
    public void fling(Kind kind, V at, V vel, int rgb) {
        count(1);
        events.add(String.format(Locale.ROOT, "{\"t\":%d,\"k\":\"%s\",%s,\"n\":1,\"vx\":%.3f,\"vy\":%.3f,\"vz\":%.3f,\"c\":%d}", tick,
                kind.name().toLowerCase(Locale.ROOT), pos(at), vel.x(), vel.y(), vel.z(), rgb));
    }

    @Override
    public long now() {
        return tick;
    }

    @Override
    public void later(int ticks, Runnable r) {
        if (ticks <= 0) r.run();
        else queue.computeIfAbsent(tick + ticks, k -> new ArrayList<>()).add(r);
    }

    public void advance() {
        tick++;
        List<Runnable> now = queue.remove(tick);
        if (now != null) for (Runnable r : now) r.run();
    }

    /** Nothing more is scheduled. */
    public boolean idle() {
        return queue.isEmpty();
    }

    public int worst() {
        return perTick.values().stream().mapToInt(Integer::intValue).max().orElse(0);
    }
}
