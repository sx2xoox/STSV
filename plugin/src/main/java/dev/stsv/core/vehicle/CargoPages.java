package dev.stsv.core.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntFunction;

/**
 * A storage bed of any number of 45-slot pages (the 탑차's 16, the hand cart's 4; the last page may be part full: the
 * bicycle's 27, the scooter's 54 = 45 + 9): which slots a page shows, which of them are locked (past the bed's end), how big
 * its chest view is, what a page's view puts back, and the bed resized for its vehicle. Generic over the item type, so it is unit-tested without a
 * server; the module uses it with ItemStacks (null = an empty slot).
 */
public final class CargoPages {

    public static final int PAGE = VehicleSpec.Cargo.PAGE;

    private CargoPages() {}

    /** How many pages hold this many slots. */
    public static int pages(int slots) {
        return Math.max(1, (slots + PAGE - 1) / PAGE);
    }

    /** A page number kept inside the bed (0 .. pages - 1). */
    public static int clamp(int page, int pages) {
        return Math.clamp(page, 0, Math.max(0, pages - 1));
    }

    /** The bed slot that a page's slot shows. */
    public static int index(int page, int slot) {
        return page * PAGE + slot;
    }

    /** Is this slot of a page's view part of a bed of this many slots (else it shows locked)? */
    public static boolean inBed(int length, int page, int slot) {
        return slot >= 0 && slot < PAGE && index(page, slot) < length;
    }

    /**
     * The chest view's size for a bed this long: a bed of several pages opens as a double chest (45 slots + the button
     * row), a one-page bed as just its rows of 9 + the button row (27 slots: a 36-slot view).
     */
    public static int viewSize(int length) {
        if (pages(length) > 1) return PAGE + 9;
        int rows = Math.max(1, (Math.min(Math.max(length, 1), PAGE) + 8) / 9);
        return rows * 9 + 9;
    }

    /** The 45 items a page shows (null past the bed's end). */
    public static <T> List<T> page(T[] bed, int page) {
        List<T> out = new ArrayList<>(PAGE);
        for (int i = 0; i < PAGE; i++) {
            int at = index(page, i);
            out.add(bed != null && at < bed.length ? bed[at] : null);
        }
        return out;
    }

    /**
     * Puts what a page's view holds back into the bed: shown.apply(slot) for each of its 45 slots (null = empty).
     * Returns whether anything changed (then the bed is saved and its load model may change).
     */
    public static <T> boolean store(T[] bed, int page, IntFunction<T> shown) {
        if (bed == null) return false;
        boolean changed = false;
        for (int i = 0; i < PAGE; i++) {
            int at = index(page, i);
            if (at >= bed.length) break;
            T now = shown.apply(i);
            if (!Objects.equals(bed[at], now)) {
                bed[at] = now;
                changed = true;
            }
        }
        return changed;
    }

    /** How many slots hold something. */
    public static int used(Object[] bed) {
        if (bed == null) return 0;
        int n = 0;
        for (Object o : bed) if (o != null) n++;
        return n;
    }

    /**
     * The bed sized for a vehicle of this many slots, never smaller than its last filled slot (fewer slots in the item
     * file must not lose a load: it shows on extra pages until taken out). null when it has no bed and holds nothing.
     */
    public static <T> T[] resized(T[] bed, int slots, IntFunction<T[]> make) {
        int last = 0;
        if (bed != null) for (int i = 0; i < bed.length; i++) if (bed[i] != null) last = i + 1;
        if (slots <= 0 && last == 0) return null;
        T[] out = make.apply(Math.max(slots, last));
        if (bed != null) System.arraycopy(bed, 0, out, 0, Math.min(bed.length, out.length));
        return out;
    }

    /**
     * A bed left bigger than its vehicle's slots (the item file gave it fewer): what lies past the end moves into empty
     * slots inside it, in order, and the bed is cut back to its slots once nothing is left past them (what does not fit
     * stays where it is, to be taken out). The same array when nothing moved and nothing was cut.
     */
    public static <T> T[] settle(T[] bed, int slots, IntFunction<T[]> make) {
        if (bed == null || slots <= 0 || bed.length <= slots) return bed;
        int free = 0;
        for (int i = slots; i < bed.length; i++) {
            if (bed[i] == null) continue;
            while (free < slots && bed[free] != null) free++;
            if (free >= slots) break;
            bed[free] = bed[i];
            bed[i] = null;
        }
        int last = 0;
        for (int i = 0; i < bed.length; i++) if (bed[i] != null) last = i + 1;
        int size = Math.max(slots, last);
        if (size == bed.length) return bed;
        T[] out = make.apply(size);
        System.arraycopy(bed, 0, out, 0, size);
        return out;
    }
}
