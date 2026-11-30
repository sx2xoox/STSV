package dev.stsv.economy.util;

/**
 * Two clicks to do something that cannot be taken back (a purchase, a cancel, a paid reroll): the first click arms it (the
 * menu shows "한 번 더 클릭"), a second click on the same thing within {@link #WINDOW} ms does it. Clicking something else
 * arms that instead. Pure (unit-tested); one per open menu.
 */
public final class Arm<K> {

    public static final long WINDOW = 5000;

    private K key;
    private long at;

    /** Whether this is armed now (show it as "한 번 더 클릭"). */
    public boolean armed(K k, long now) {
        return key != null && key.equals(k) && now - at < WINDOW;
    }

    /** A click: true = the confirming second click (disarmed again), false = armed by this click (do nothing yet). */
    public boolean click(K k, long now) {
        if (armed(k, now)) {
            key = null;
            return true;
        }
        key = k;
        at = now;
        return false;
    }

    public void clear() {
        key = null;
    }
}
