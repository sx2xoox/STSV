package dev.stsv.core.minigame.parkour;

import java.util.HashMap;
import java.util.Map;

/**
 * One runner's own state of a course's gadgets, by server ticks: the vanishing blocks they stood on (cracking, then
 * gone for them), the gates they called (shut, open after the delay, shut again), the launch pads that just threw them
 * (not twice in a row). Everything goes back as it was when they go back to a checkpoint. What blocks a runner sees
 * where ({@link #block}) follows from it; moving platforms run on the server's clock for everyone. Pure (unit-tested).
 */
public final class GadgetState {

    private final Map<Cell, Long> stepped = new HashMap<>();
    private final Map<String, Long> called = new HashMap<>();
    private final Map<String, Long> thrown = new HashMap<>();
    private int version;

    /** Changes each time something here changes (to know when to send blocks again). */
    public int version() {
        return version;
    }

    /** The runner stands on a vanishing block: it starts to crack (only the first time until a reset). */
    public boolean stepOn(Gadget.Vanish v, Cell c, long tick) {
        if (stepped.containsKey(c)) return false;
        stepped.put(c, tick);
        version++;
        return true;
    }

    /** Is a vanishing block still there for this runner? */
    public boolean solid(Gadget.Vanish v, Cell c, long tick) {
        Long t = stepped.get(c);
        return t == null || tick < t + v.delayTicks();
    }

    /** How far its crack has gone, 0 (whole) to 1 (about to go), or -1 when untouched or gone. */
    public float crack(Gadget.Vanish v, Cell c, long tick) {
        Long t = stepped.get(c);
        if (t == null || tick >= t + v.delayTicks()) return -1;
        return Math.clamp((tick - t) / (float) Math.max(1, v.delayTicks()), 0f, 1f);
    }

    /** The runner stepped into a gate's trigger: the gate opens after its delay (again only once it has shut). */
    public boolean call(Gadget.Gate g, long tick) {
        Long t = called.get(g.id());
        if (t != null && tick < t + g.delayTicks() + g.openTicks()) return false;
        called.put(g.id(), tick);
        version++;
        return true;
    }

    public boolean open(Gadget.Gate g, long tick) {
        Long t = called.get(g.id());
        return t != null && tick >= t + g.delayTicks() && tick < t + g.delayTicks() + g.openTicks();
    }

    /** Ticks until the gate opens (0 when open), or -1 when it is not called. */
    public long untilOpen(Gadget.Gate g, long tick) {
        Long t = called.get(g.id());
        if (t == null || tick >= t + g.delayTicks() + g.openTicks()) return -1;
        return Math.max(0, t + g.delayTicks() - tick);
    }

    /** Ticks the gate stays open, or -1 when shut. */
    public long openLeft(Gadget.Gate g, long tick) {
        return open(g, tick) ? called.get(g.id()) + g.delayTicks() + g.openTicks() - tick : -1;
    }

    /** May the launch pad throw now (not again within 10 ticks of the last throw)? Marks the throw. */
    public boolean launch(Gadget.Launch l, long tick) {
        Long t = thrown.get(l.id());
        if (t != null && tick - t < 10) return false;
        thrown.put(l.id(), tick);
        return true;
    }

    /** Back at a checkpoint: every block back, every gate shut. */
    public void reset() {
        if (stepped.isEmpty() && called.isEmpty()) return;
        stepped.clear();
        called.clear();
        version++;
    }

    /**
     * The block this runner sees at a gadget's cell now: a vanishing block's own until it has gone (null = air), a
     * gate's bars while shut, a moving platform's where it is (by the server's clock) else air.
     */
    public String block(Gadget g, Cell c, long tick, long serverTick) {
        return switch (g) {
            case Gadget.Vanish v -> solid(v, c, tick) ? v.block() : null;
            case Gadget.Gate t -> open(t, tick) ? null : t.block();
            case Gadget.Mover m -> m.blocksAt(m.at(serverTick)).contains(c) ? m.block() : null;
            default -> null;
        };
    }
}
