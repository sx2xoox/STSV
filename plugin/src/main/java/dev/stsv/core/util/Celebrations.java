package dev.stsv.core.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One celebration for a grant made of many: while a player is {@link #hold held} (a set bought in the donation shop,
 * which hands over its pieces one admin command each), every piece that would celebrate on its own (a title, a toast
 * sound, particles: nine at once for a set) is only noted ({@link #absorb}); whoever held them celebrates once,
 * after {@link #release}. Main thread only. Pure: no server.
 */
public final class Celebrations {

    /** The server's one book (the grant commands and the shop that runs them meet here). */
    public static final Celebrations SHARED = new Celebrations();

    private final Map<UUID, List<String>> held = new HashMap<>();

    /** From now on this player's pieces are noted, not celebrated. Holding twice is holding once. */
    public void hold(UUID player) {
        held.putIfAbsent(player, new ArrayList<>());
    }

    public boolean holding(UUID player) {
        return held.containsKey(player);
    }

    /**
     * A piece would celebrate now: true when the player is held (the piece is noted, the caller shows nothing),
     * false when the caller celebrates as usual.
     */
    public boolean absorb(UUID player, String what) {
        List<String> list = held.get(player);
        if (list == null) return false;
        list.add(what);
        return true;
    }

    /** Stops holding the player; what was noted meanwhile, in order (empty when nothing, or not held). */
    public List<String> release(UUID player) {
        List<String> list = held.remove(player);
        return list == null ? List.of() : List.copyOf(list);
    }
}
