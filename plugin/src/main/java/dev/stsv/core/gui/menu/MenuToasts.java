package dev.stsv.core.gui.menu;

import java.util.HashMap;
import java.util.Map;

/**
 * The bookkeeping of a menu's toasts ({@link MenuView#toast}): which slots show a message now and what each slot
 * held before, so the slot gets its own item back when the message's time is up. Pure: the item type is open, so
 * a test can use strings.
 *
 * <p>A slot toasted again while it shows a message keeps the first original (never the message item itself) and only
 * the latest toast's restore counts. Redrawing the menu ({@link #clear}) drops every pending restore: the redraw has
 * put the real items back already.
 */
final class MenuToasts<T> {

    /** A toast's ticket: given back when its time is up, it says whether to restore and what. */
    record Ticket(int slot, long token) {}

    private record Shown<T>(long token, T original) {}

    private final Map<Integer, Shown<T>> shown = new HashMap<>();
    private long next;

    /** A message goes on slot, which held original until now. */
    Ticket show(int slot, T original) {
        Shown<T> before = shown.get(slot);
        Shown<T> now = new Shown<>(++next, before == null ? original : before.original());
        shown.put(slot, now);
        return new Ticket(slot, now.token());
    }

    /**
     * A toast's time is up: what the slot gets back, or null when nothing is to be done (the slot was toasted again
     * since, or the menu redrawn). Asked once per ticket.
     */
    Restore<T> due(Ticket t) {
        Shown<T> s = shown.get(t.slot());
        if (s == null || s.token() != t.token()) return null;
        shown.remove(t.slot());
        return new Restore<>(s.original());
    }

    /** What a slot gets back (the item may itself be null: an empty slot). */
    record Restore<T>(T item) {}

    boolean showing(int slot) {
        return shown.containsKey(slot);
    }

    /** The menu was drawn again: no toast is left to undo. */
    void clear() {
        shown.clear();
    }
}
