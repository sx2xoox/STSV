package dev.stsv.economy.store;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 편의점 마무리 (docs/plans/편의점_점검.md §10): the door leaves, what a customer carries (the basket), the group waiting
 * outside, the walk out after a shift, the inspector's route.
 */
class StoreFinishTest {

    @Test
    void theLeavesHangFromTheDoorwaysEdgesMeetInItsMiddleAndSwingOutOverThePavement() {
        double[] lShut = StoreFront.freeEnd(true, StoreFront.leafYaw(true, false));
        double[] rShut = StoreFront.freeEnd(false, StoreFront.leafYaw(false, false));
        double mid = (StoreLayout.DOOR0 + StoreLayout.DOOR1 + 1) / 2.0;
        assertEquals(mid, lShut[0], 1e-9, "the left leaf reaches the middle");
        assertEquals(mid, rShut[0], 1e-9, "so does the right one");
        assertEquals(StoreFront.DOOR_Z, lShut[1], 1e-9);
        assertEquals(StoreFront.DOOR_Z, rShut[1], 1e-9);
        for (boolean left : new boolean[]{true, false}) {
            double[] open = StoreFront.freeEnd(left, StoreFront.leafYaw(left, true));
            assertTrue(open[1] < StoreLayout.FRONT - 0.4, "out over the pavement, not into the store: " + open[1]);
            // the walk in (x 5.0) stays clear of both open leaves
            assertTrue(Math.abs(open[0] - 5.0) > 0.8, "clear of the walk: " + open[0]);
        }
    }

    @Test
    void theDoorOpensForWhoeverComesToItOnly() {
        assertTrue(StoreFront.atDoor(5.0, 1.8), "on the pavement in front");
        assertTrue(StoreFront.atDoor(5.0, 4.5), "just inside");
        assertFalse(StoreFront.atDoor(0.5, 7.5), "at the shelves");
        assertFalse(StoreFront.atDoor(-4.5, 1.5), "at the left parasol");
        assertFalse(StoreFront.atDoor(5.0, 7.0), "deep in the store");
        // walking from the pavement's corner (out) to the door node opens it on the way in
        StoreLayout.Node out = StoreLayout.of().nodes().get("out"), door = StoreLayout.of().nodes().get("door");
        assertTrue(StoreFront.atDoor(out.x(), (out.z() + door.z()) / 2));
    }

    @Test
    void oneThingInAHandTwoInBothThreeInTheBasket() {
        assertArrayEquals(new String[]{"jelly", null}, StoreMotion.carry(List.of("jelly"), false, false, true));
        assertArrayEquals(new String[]{"water", "jelly"}, StoreMotion.carry(List.of("jelly", "water"), false, false, true));
        assertArrayEquals(new String[]{StoreMotion.BASKET, ""}, StoreMotion.carry(List.of("jelly", "water", "chips"), false, false, true));
        // without the basket model: the last thing (and the one before) as before
        assertArrayEquals(new String[]{"chips", "water"}, StoreMotion.carry(List.of("jelly", "water", "chips"), false, false, false));
        // the customer's own thing (a cane, a hen) stays in its hand
        assertArrayEquals(new String[]{null, StoreMotion.BASKET}, StoreMotion.carry(List.of("a", "b", "c"), true, false, true));
        assertArrayEquals(new String[]{"b", null}, StoreMotion.carry(List.of("a", "b"), false, true, true));
        assertArrayEquals(new String[]{null, null}, StoreMotion.carry(List.of("a"), true, true, true));
        assertArrayEquals(new String[]{null, null}, StoreMotion.carry(List.of(), false, false, true));
    }

    @Test
    void aGroupWaitsOnThePavementClearOfTheWalkAndGoesHomeUpThePavement() {
        StoreLayout.Layout l = StoreLayout.of();
        for (int i = 0; i < StoreLayout.WAIT.length; i++) {
            StoreLayout.Node w = l.nodes().get(StoreLayout.WAIT_NODE + i);
            assertNotNull(w);
            assertTrue(w.z() < StoreLayout.FRONT && w.z() >= 0, "on the pavement");
            assertTrue(Math.abs(w.z() - 1.0) > 0.6, "off the walk along z 1.0");
            assertTrue(!(w.x() >= 7 && w.x() < 8 && w.z() >= 2), "not in the lantern");
            assertFalse(StoreFront.atDoor(w.x(), w.z()), "not holding the door open where they stand");
        }
        // one of them goes in from where they stood and, done, walks up the pavement (not back to their spot)
        StoreLayout.Node from = l.nodes().get(StoreLayout.WAIT_NODE + 0);
        Shopper s = new Shopper("student", false, List.of(), List.of("gum"), 70, 0.5, 1, 1, from, StoreLayout.STREET_R);
        Env env = new Env(l);
        s.begin(env);
        assertEquals(Shopper.State.QUEUE, s.state());
        s.leave(env, Shopper.Exit.PAID);
        for (int i = 0; i < 400 && s.state() != Shopper.State.GONE; i++) s.tick(env);
        assertEquals(Shopper.State.GONE, s.state());
        assertEquals(l.nodes().get(StoreLayout.STREET_R).x(), s.x(), 1e-9);
    }

    @Test
    void aCustomerLeftInAClosedStoreWalksOutToTheStreet() {
        StoreLayout.Layout l = StoreLayout.of();
        Env env = new Env(l);
        Shopper s = new Shopper("office", false, Shopper.plan(l, List.of("x"), id -> "meal", "door"), List.of(), 70, 0.3, 1, 40,
                l.nodes().get(StoreLayout.STREET_L));
        s.begin(env);
        for (int i = 0; i < 60; i++) s.tick(env);
        s.leave(env, Shopper.Exit.EMPTY);
        int n = 0;
        while (s.tick(env) != Shopper.Event.LEFT && n++ < StoreModule.WALK_OUT) { }
        assertTrue(n < StoreModule.WALK_OUT, "out within the walk's limit");
        assertEquals(l.nodes().get(StoreLayout.STREET_L).x(), s.x(), 1e-9, "back up the pavement they came by");
    }

    @Test
    void theInspectorLooksAtEveryShelfAndAtWhateverIsWrong() {
        StoreLayout.Layout l = StoreLayout.of();
        List<Shopper.Stop> clean = Inspection.route(l, p -> "p_" + p, List.of(), List.of(), false, false);
        assertEquals(l.spots().size(), clean.size(), "one stop a shelf place");
        List<Shopper.Stop> messy = Inspection.route(l, p -> "p_" + p, List.of("mm"), List.of(1), true, true);
        assertEquals(l.spots().size() + 4, messy.size());
        List<String> places = new ArrayList<>();
        for (Shopper.Stop s : messy) {
            places.add(s.place());
            assertNotNull(l.nodes().get(s.node()), s.node());
            assertFalse(StoreLayout.path(l, "door", s.node()).isEmpty(), "reachable: " + s.node());
        }
        assertTrue(places.contains(Inspection.MESS + "mm"));
        assertTrue(places.contains(Inspection.CUP + 1));
        assertTrue(places.contains(Inspection.KETTLE));
        assertTrue(places.contains(Inspection.BOXES));
        // nearest first: the first stop is the nearest to the door
        StoreLayout.Node door = l.nodes().get("door");
        double first = StoreLayout.len(door, l.nodes().get(messy.getFirst().node()));
        for (Shopper.Stop s : messy) assertTrue(first <= StoreLayout.len(door, l.nodes().get(s.node())) + 1e-9);
        assertTrue(Inspection.gesture(true).length > Inspection.gesture(false).length, "a shake takes longer than a nod");
    }

    @Test
    void theOld24LabelIsNoLongerBuilt() {
        for (var lab : StoreLayout.of().labels()) assertFalse(lab.text().contains("24시"), "the sticker (StoreFront) replaces it");
    }

    /** The store as a shopper sees it (no line: straight to the counter). */
    private record Env(StoreLayout.Layout l) implements Shopper.Env {
        @Override
        public List<StoreLayout.Node> path(String from, String to) {
            return StoreLayout.path(l, from, to);
        }

        @Override
        public boolean take(String place) {
            return true;
        }

        @Override
        public int line(Shopper s) {
            return 0;
        }

        @Override
        public StoreLayout.Node queueSpot(int i) {
            return l.queue().get(Math.min(i, l.queue().size() - 1));
        }
    }
}
