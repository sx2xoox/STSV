package dev.stsv.economy.store;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 편의점 할 일 (StoreTodo): the worker's list most urgent first, nothing when nothing is needed, the owner's list. */
class StoreTodoTest {

    static StoreTodo.State quiet() {
        return new StoreTodo.State(false, false, false, false, false, false, null, List.of(), 0, 0, 0, false, 0, false);
    }

    @Test
    void nothingToDoShowsNothing() {
        assertNull(StoreTodo.top(quiet()));
        assertTrue(StoreTodo.list(quiet()).isEmpty());
    }

    @Test
    void aCustomerWaitingComesBeforeTheFloor() {
        var s = new StoreTodo.State(false, false, false, true, false, false, "noodle", List.of("noodle"), 2, 0, 2, true, 1, true);
        List<StoreTodo.Task> l = StoreTodo.list(s).stream().map(StoreTodo.Hint::task).toList();
        assertEquals(List.of(StoreTodo.Task.TILL, StoreTodo.Task.CARRY, StoreTodo.Task.EMPTY, StoreTodo.Task.WASTE, StoreTodo.Task.WATER,
                StoreTodo.Task.MESS, StoreTodo.Task.ORDER), l, "boxes are not a task while a shelf is empty and a box is in hand");
        // an answer first; the till is not a separate task while a question is open
        var ask = new StoreTodo.State(true, false, true, true, false, false, null, List.of(), 0, 0, 0, false, 0, false);
        assertEquals(List.of(StoreTodo.Task.ANSWER, StoreTodo.Task.DING), StoreTodo.list(ask).stream().map(StoreTodo.Hint::task).toList());
    }

    @Test
    void theMicrowaveRingingBeatsPuttingFoodIn() {
        var s = new StoreTodo.State(false, false, true, false, false, true, null, List.of(), 0, 0, 0, false, 0, false);
        assertEquals(List.of(StoreTodo.Task.DING), StoreTodo.list(s).stream().map(StoreTodo.Hint::task).toList());
        var w = new StoreTodo.State(false, false, false, false, true, true, null, List.of(), 0, 0, 0, false, 0, false);
        assertEquals(StoreTodo.Task.OUTAGE, StoreTodo.top(w).task(), "the breaker before the microwave (it has no power)");
    }

    @Test
    void wasteInHandBeforeWasteOnTheShelfAndLeftoverBoxesLast() {
        var s = new StoreTodo.State(false, false, false, false, false, false, null, List.of(), 3, 2, 1, false, 0, false);
        List<StoreTodo.Hint> l = StoreTodo.list(s);
        assertEquals(StoreTodo.Task.WASTE_CARRY, l.getFirst().task());
        assertEquals(2, l.getFirst().n());
        assertEquals(StoreTodo.Task.BOXES, l.getLast().task());
        assertEquals(2, l.size(), "the shelf's waste waits for the bag already in hand");
        var e = new StoreTodo.State(false, false, false, false, false, false, null, List.of("snack", "meal"), 0, 0, 0, false, 0, false);
        assertEquals("snack", StoreTodo.top(e).arg());
    }

    @Test
    void tomorrowsOrderBeforeTheLeftoverBoxes() {
        // every worker may order from their first shift (no rank first): it comes before tidying the boxes away
        var s = new StoreTodo.State(false, false, false, false, false, false, null, List.of(), 3, 0, 0, false, 1, true);
        assertEquals(List.of(StoreTodo.Task.MESS, StoreTodo.Task.ORDER, StoreTodo.Task.BOXES),
                StoreTodo.list(s).stream().map(StoreTodo.Hint::task).toList());
        var only = new StoreTodo.State(false, false, false, false, false, false, null, List.of(), 0, 0, 0, false, 0, true);
        assertEquals(StoreTodo.Task.ORDER, StoreTodo.top(only).task(), "a quiet store: the action line says 발주");
    }

    @Test
    void theOwnersList() {
        assertEquals(List.of(new StoreTodo.OwnerHint(StoreTodo.Owner.BUILDING, 40)), StoreTodo.owner(40, 3, true, 2), "being built: only that");
        assertEquals(List.of(new StoreTodo.OwnerHint(StoreTodo.Owner.ORDER, 2), new StoreTodo.OwnerHint(StoreTodo.Owner.APPLICANTS, 1)),
                StoreTodo.owner(-1, 1, true, 2), "empty shelves make the order first");
        assertEquals(List.of(new StoreTodo.OwnerHint(StoreTodo.Owner.APPLICANTS, 1), new StoreTodo.OwnerHint(StoreTodo.Owner.ORDER, 0)),
                StoreTodo.owner(-1, 1, true, 0));
        assertTrue(StoreTodo.owner(-1, 0, false, 3).isEmpty());
    }
}
