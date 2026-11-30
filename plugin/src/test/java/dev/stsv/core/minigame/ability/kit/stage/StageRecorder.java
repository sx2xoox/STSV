package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.minigame.ability.kit.Vfx.V;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** A {@link Surface} that keeps what a client would be told, with its tick: for counting, and for the preview's JSON. */
public final class StageRecorder implements Surface {

    public final List<String> events = new ArrayList<>();
    public final Set<String> models = new TreeSet<>();
    private final Map<Object, Integer> spawnedAt = new HashMap<>();
    private int tick, next, live, peak, spawned, packets;
    /** packets (spawns, transformations, moves, looks) in each tick */
    public final Map<Integer, Integer> perTick = new HashMap<>();

    public void advance() {
        tick++;
    }

    public int tick() {
        return tick;
    }

    public int live() {
        return live;
    }

    public int peak() {
        return peak;
    }

    public int spawned() {
        return spawned;
    }

    public int packets() {
        return packets;
    }

    public int worstTick() {
        return perTick.values().stream().mapToInt(Integer::intValue).max().orElse(0);
    }

    private void count() {
        packets++;
        perTick.merge(tick, 1, Integer::sum);
    }

    private static String xf(Xf x) {
        return String.format(Locale.ROOT, "\"tr\":[%.4f,%.4f,%.4f],\"rot\":[%.5f,%.5f,%.5f,%.5f],\"scale\":[%.4f,%.4f,%.4f]", x.translation().x,
                x.translation().y, x.translation().z, x.rotation().x, x.rotation().y, x.rotation().z, x.rotation().w, x.scale().x, x.scale().y, x.scale().z);
    }

    private static String tint(Tint t) {
        return "[" + (t.core() & 0xFFFFFF) + "," + (t.body() & 0xFFFFFF) + "," + (t.edge() & 0xFFFFFF) + "]";
    }

    @Override
    public Object spawn(UUID owner, Sprite s, V pos, Xf x, int life) {
        Integer id = next++;
        spawnedAt.put(id, tick);
        live++;
        spawned++;
        peak = Math.max(peak, live);
        count();
        if (s.kind() == Sprite.Kind.ITEM) models.add(s.model());
        for (Sprite.Key k : s.keys()) if (k.model() != null) models.add(k.model());
        String what = switch (s.kind()) {
            case BLOCK -> "\"kind\":\"block\",\"block\":\"" + s.block().name().toLowerCase(Locale.ROOT) + "\"";
            case ITEM -> "\"kind\":\"item\",\"model\":\"" + s.model() + "\",\"tint\":" + tint(s.tint());
            case TEXT -> "\"kind\":\"text\",\"text\":\"" + s.text() + "\",\"tint\":" + tint(s.tint());
        };
        events.add(String.format(Locale.ROOT, "{\"t\":%d,\"op\":\"spawn\",\"id\":%d,%s,\"facing\":\"%s\",\"pos\":[%.4f,%.4f,%.4f],%s}", tick, id, what,
                s.facing().name().toLowerCase(Locale.ROOT), pos.x(), pos.y(), pos.z(), xf(x)));
        return id;
    }

    @Override
    public void transform(Object h, Xf x, int ticks) {
        count();
        if (spawnedAt.get(h) == tick) throw new IllegalStateException("a keyframe in the tick the display was spawned in: the client would not interpolate it");
        events.add(String.format(Locale.ROOT, "{\"t\":%d,\"op\":\"xf\",\"id\":%d,%s,\"ticks\":%d}", tick, h, xf(x), ticks));
    }

    @Override
    public void move(Object h, V pos, int ticks) {
        count();
        events.add(String.format(Locale.ROOT, "{\"t\":%d,\"op\":\"move\",\"id\":%d,\"pos\":[%.4f,%.4f,%.4f],\"ticks\":%d}", tick, h, pos.x(), pos.y(), pos.z(), ticks));
    }

    @Override
    public void look(Object h, Sprite s, String model, Tint tint) {
        count();
        events.add(String.format(Locale.ROOT, "{\"t\":%d,\"op\":\"look\",\"id\":%d,\"model\":\"%s\",\"tint\":%s}", tick, h, model, tint(tint)));
    }

    @Override
    public void remove(Object h) {
        if (spawnedAt.remove(h) == null) throw new IllegalStateException("removed twice");
        live--;
        events.add(String.format(Locale.ROOT, "{\"t\":%d,\"op\":\"remove\",\"id\":%d}", tick, h));
    }
}
