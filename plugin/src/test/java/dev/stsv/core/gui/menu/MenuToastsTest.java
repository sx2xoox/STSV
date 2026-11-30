package dev.stsv.core.gui.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A menu's toasts (MenuView#toast): the slot gets its own item back, once, and a redraw or a newer toast wins. */
class MenuToastsTest {

    @Test
    void aToastGivesTheSlotBackWhenItsTimeIsUp() {
        MenuToasts<String> t = new MenuToasts<>();
        MenuToasts.Ticket ticket = t.show(13, "reward");
        assertTrue(t.showing(13));
        MenuToasts.Restore<String> back = t.due(ticket);
        assertNotNull(back);
        assertEquals("reward", back.item());
        assertFalse(t.showing(13));
        assertNull(t.due(ticket), "only once");
    }

    @Test
    void anEmptySlotComesBackEmpty() {
        MenuToasts<String> t = new MenuToasts<>();
        MenuToasts.Restore<String> back = t.due(t.show(4, null));
        assertNotNull(back, "a restore is due");
        assertNull(back.item(), "of nothing");
    }

    @Test
    void aSecondToastOnTheSameSlotKeepsTheRealItemAndOnlyItsOwnTimeCounts() {
        MenuToasts<String> t = new MenuToasts<>();
        MenuToasts.Ticket first = t.show(13, "reward");
        // the slot now shows the first toast's pane: that must never come back as the slot's item
        MenuToasts.Ticket second = t.show(13, "red pane");
        assertNull(t.due(first), "the first toast's time is up while the second shows: nothing yet");
        assertTrue(t.showing(13));
        assertEquals("reward", t.due(second).item());
    }

    @Test
    void aRedrawDropsEveryPendingRestore() {
        MenuToasts<String> t = new MenuToasts<>();
        MenuToasts.Ticket a = t.show(1, "a"), b = t.show(2, "b");
        t.clear();
        assertNull(t.due(a), "the redraw put the real item back already");
        assertNull(t.due(b));
        // a toast after the redraw works as usual
        assertEquals("c", t.due(t.show(1, "c")).item());
    }

    @Test
    void toastsOnOtherSlotsAreApart() {
        MenuToasts<String> t = new MenuToasts<>();
        MenuToasts.Ticket a = t.show(1, "a"), b = t.show(2, "b");
        assertEquals("b", t.due(b).item());
        assertTrue(t.showing(1));
        assertEquals("a", t.due(a).item());
    }
}
