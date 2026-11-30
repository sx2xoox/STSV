package dev.stsv.economy.store;

import java.util.ArrayList;
import java.util.List;

/**
 * What needs doing in a store now, most urgent first (편의점 할 일, 주인 "내가 뭘 해야 할지는 알아야"): the worker's list (the
 * first one on the action line, all of them on the board) and the owner's (what only the owner does). Pure (unit-tested);
 * {@link StoreModule} fills the state from the shift and draws the words (messages.yml store.todo-* / store.owner-*).
 */
public final class StoreTodo {

    private StoreTodo() {}

    /** A worker's task, in the order they come first: a customer waiting on the worker before anything on the floor. */
    public enum Task { ANSWER, USUAL, DING, TILL, OUTAGE, WARM, CARRY, EMPTY, WASTE_CARRY, WASTE, WATER, MESS, ORDER, BOXES }

    /** A task, what it is about (a shelf, a box kind) and how many. */
    public record Hint(Task task, String arg, int n) {}

    /**
     * The shift now.
     *
     * @param asking      a customer waits for an answer (a speech bubble to pick)
     * @param usual       the customer at the till wants their usual
     * @param ovenDone    the microwave rang (it burns if left)
     * @param tillOpen    a customer stands at the till, not yet paid
     * @param outage      the power is out (the breaker)
     * @param warmWaiting food waits to go into the microwave
     * @param carrying    the box a worker took up and nobody holds (null: none)
     * @param empty       the empty shelves (places)
     * @param boxes       delivery boxes waiting by the back door
     * @param carriedWaste 폐기 picked up, not yet in the basket
     * @param expired     expired things on the shelf
     * @param waterEmpty  the kettle is dry
     * @param messes      spills and cups
     * @param orderDue    no 발주 for tomorrow yet, and this worker may order
     */
    public record State(boolean asking, boolean usual, boolean ovenDone, boolean tillOpen, boolean outage, boolean warmWaiting,
                        String carrying, List<String> empty, int boxes, int carriedWaste, int expired, boolean waterEmpty, int messes,
                        boolean orderDue) {}

    /** Everything to do, most urgent first (nothing: an empty list). */
    public static List<Hint> list(State s) {
        List<Hint> out = new ArrayList<>();
        if (s.asking()) out.add(new Hint(Task.ANSWER, null, 1));
        if (s.usual()) out.add(new Hint(Task.USUAL, null, 1));
        if (s.ovenDone()) out.add(new Hint(Task.DING, null, 1));
        if (s.tillOpen() && !s.asking() && !s.usual()) out.add(new Hint(Task.TILL, null, 1));
        if (s.outage()) out.add(new Hint(Task.OUTAGE, null, 1));
        if (s.warmWaiting() && !s.ovenDone()) out.add(new Hint(Task.WARM, null, 1));
        if (s.carrying() != null) out.add(new Hint(Task.CARRY, s.carrying(), 1));
        for (String place : s.empty()) out.add(new Hint(Task.EMPTY, place, 1));
        if (s.carriedWaste() > 0) out.add(new Hint(Task.WASTE_CARRY, null, s.carriedWaste()));
        else if (s.expired() > 0) out.add(new Hint(Task.WASTE, null, s.expired()));
        if (s.waterEmpty()) out.add(new Hint(Task.WATER, null, 1));
        if (s.messes() > 0) out.add(new Hint(Task.MESS, null, s.messes()));
        // tomorrow's 발주 (every worker may: no rank first) before tidying the boxes away
        if (s.orderDue()) out.add(new Hint(Task.ORDER, null, 1));
        // boxes left about matter once the shelves are filled (an empty shelf already says "take a box")
        if (s.boxes() > 0 && s.empty().isEmpty() && s.carrying() == null) out.add(new Hint(Task.BOXES, null, s.boxes()));
        return out;
    }

    /** The one to show on the action line, or null. */
    public static Hint top(State s) {
        List<Hint> l = list(s);
        return l.isEmpty() ? null : l.getFirst();
    }

    // ------------------------------------------------------------------------------------------ the owner

    /** What only the owner of a 내 가게 does. */
    public enum Owner { BUILDING, APPLICANTS, ORDER }

    public record OwnerHint(Owner what, int n) {}

    /**
     * The owner's list: their store being built (its percent; -1: not), people who asked to work there, tomorrow's 발주 not
     * placed (`emptyShelves` > 0 makes it the more pressing: the next delivery is all there is).
     */
    public static List<OwnerHint> owner(int buildPct, int applicants, boolean orderDue, int emptyShelves) {
        List<OwnerHint> out = new ArrayList<>();
        if (buildPct >= 0) {
            out.add(new OwnerHint(Owner.BUILDING, Math.clamp(buildPct, 0, 100)));
            return out;   // nothing else can be done meanwhile
        }
        if (orderDue && emptyShelves > 0) out.add(new OwnerHint(Owner.ORDER, emptyShelves));
        if (applicants > 0) out.add(new OwnerHint(Owner.APPLICANTS, applicants));
        if (orderDue && emptyShelves <= 0) out.add(new OwnerHint(Owner.ORDER, 0));
        return out;
    }
}
