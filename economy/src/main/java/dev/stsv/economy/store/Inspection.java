package dev.stsv.economy.store;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The 본사 점검원's walk (편의점 점검 4-12): every shelf of the store once, and besides them the places where something is
 * wrong when they come in — a spill, a cup left on the eat bar, an empty kettle, boxes piled by the back door — each a stop
 * where they stop and look (StoreDay nods at what is fine and shakes the head at what is not). Pure (unit-tested).
 */
final class Inspection {

    private Inspection() {}

    /** A stop's place for a spill (+ its node), a cup (+ its seat), the kettle, the boxes. */
    static final String MESS = "mess:", CUP = "cup:", KETTLE = "kettle", BOXES = "boxes";
    /** Where the kettle and the boxes are looked at from. */
    static final String KETTLE_NODE = "eat_0", BOXES_NODE = "br";

    /**
     * The walk from the door: the stops, the nearest next each time. `places`: the store's shelf places (a product of each
     * to look at); `spills` the aisle nodes with a spill, `cups` the eat bar seats with a cup.
     */
    static List<Shopper.Stop> route(StoreLayout.Layout l, Function<String, String> productOf, List<String> spills, List<Integer> cups,
                                    boolean dryKettle, boolean boxes) {
        List<Shopper.Stop> todo = new ArrayList<>();
        for (String place : l.spots().keySet()) {
            String product = productOf.apply(place);
            if (product == null) continue;
            todo.addAll(Shopper.plan(l, List.of(product), id -> place, "door"));
        }
        for (String n : spills) if (l.nodes().containsKey(n)) todo.add(new Shopper.Stop(n, MESS + n, List.of()));
        for (int seat : cups) {
            String n = StoreLayout.EAT.get(Math.clamp(seat, 0, StoreLayout.EAT.size() - 1));
            todo.add(new Shopper.Stop(n, CUP + seat, List.of()));
        }
        if (dryKettle) todo.add(new Shopper.Stop(KETTLE_NODE, KETTLE, List.of()));
        if (boxes) todo.add(new Shopper.Stop(BOXES_NODE, BOXES, List.of()));
        // nearest first from the door
        List<Shopper.Stop> out = new ArrayList<>();
        StoreLayout.Node at = l.nodes().get("door");
        while (!todo.isEmpty()) {
            Shopper.Stop best = null;
            double d = Double.MAX_VALUE;
            for (Shopper.Stop s : todo) {
                double x = StoreLayout.len(at, l.nodes().get(s.node()));
                if (x < d) {
                    d = x;
                    best = s;
                }
            }
            todo.remove(best);
            out.add(best);
            at = l.nodes().get(best.node());
        }
        return out;
    }

    /** The head shaken (no) or a nod (fine): the looks one after another, each {yaw offset, pitch, ticks}. */
    static int[][] gesture(boolean bad) {
        return bad ? new int[][]{{32, 18, 3}, {-32, 18, 3}, {28, 18, 3}, {-28, 18, 3}, {0, 18, 4}}
                : new int[][]{{0, 30, 4}, {0, 8, 3}, {0, 28, 4}};
    }
}
