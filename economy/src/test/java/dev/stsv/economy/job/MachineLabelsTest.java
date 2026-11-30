package dev.stsv.economy.job;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Where machine status labels go when machines are stacked (2층), without a server. */
class MachineLabelsTest {

    /** A machine of w x d cells and h high with its lowest block at (x, y, z). */
    private static MachineLabels.Footprint box(String name, int x, int y, int z, int w, int d, int h) {
        StringBuilder sb = new StringBuilder();
        for (int dx = 0; dx < w; dx++)
            for (int dy = 0; dy < h; dy++)
                for (int dz = 0; dz < d; dz++) sb.append(x + dx).append(',').append(y + dy).append(',').append(z + dz).append(';');
        return MachineLabels.Footprint.parse(UUID.nameUUIDFromBytes(name.getBytes()), sb.toString());
    }

    private static List<List<MachineLabels.Footprint>> sorted(List<List<MachineLabels.Footprint>> cols) {
        return cols.stream().sorted(java.util.Comparator.comparingInt(c -> -c.size())).toList();
    }

    @Test
    void readsTheStoredCells() {
        MachineLabels.Footprint f = MachineLabels.Footprint.parse(UUID.randomUUID(), "-3,64,-7;-2,64,-7;-3,65,-7;-2,65,-7;");
        assertEquals(2, f.xz().size());
        assertEquals(64, f.minY());
        assertEquals(65, f.maxY());
        assertEquals(-2.0, f.cx(), 1e-9);
        assertEquals(-6.5, f.cz(), 1e-9);
        assertEquals(66.15, f.anchor()[1], 1e-9, "just over the top block");
        assertNull(MachineLabels.Footprint.parse(UUID.randomUUID(), ""));
        assertNull(MachineLabels.Footprint.parse(UUID.randomUUID(), "x;1,2;"));
    }

    @Test
    void aMachineOnAnotherSharesOneLabelOverTheTop() {
        var lower = box("lower", 0, 64, 0, 2, 1, 2);
        var upper = box("upper", 0, 66, 0, 2, 1, 2);
        var cols = MachineLabels.columns(List.of(lower, upper));
        assertEquals(1, cols.size());
        assertEquals(List.of(upper, lower), cols.getFirst(), "top machine first, its line on top");
        assertEquals(68.15, cols.getFirst().getFirst().anchor()[1], 1e-9, "over the upper machine");
    }

    @Test
    void threeFloorsAndAnOffsetUpperStillOneColumn() {
        var a = box("a", 0, 64, 0, 2, 2, 1);
        var b = box("b", 1, 65, 1, 2, 2, 1);     // shifted one block: its bottom is where a's label would float
        var c = box("c", 2, 67, 2, 1, 1, 1);     // one block of air between: still in the label's way
        var cols = MachineLabels.columns(List.of(c, a, b));
        assertEquals(1, cols.size());
        assertEquals(List.of(c, b, a), cols.getFirst());
    }

    @Test
    void sideBySideOrFarAboveStayApart() {
        var a = box("a", 0, 64, 0, 2, 1, 2);
        var nextTo = box("next", 2, 64, 0, 2, 1, 2);         // same floor, touching
        var highUp = box("high", 0, 69, 0, 2, 1, 2);         // three blocks of air over a: room for a's label
        var aside = box("aside", 5, 66, 0, 1, 1, 1);         // on the next floor but not over a
        var cols = MachineLabels.columns(List.of(a, nextTo, highUp, aside));
        assertEquals(4, cols.size());
        assertFalse(MachineLabels.stacked(a, nextTo));
        assertFalse(MachineLabels.stacked(a, highUp));
        assertFalse(MachineLabels.stacked(a, aside));
        assertFalse(MachineLabels.stacked(highUp, a), "only upwards");
    }

    @Test
    void aMachineInTheLabelsWidthCounts() {
        var a = box("a", 0, 64, 0, 1, 1, 1);
        var diagonal = box("diag", 1, 65, 1, 1, 1, 1);   // touches a's label space corner-wise
        var twoAway = box("two", 2, 65, 0, 1, 1, 1);
        assertTrue(MachineLabels.stacked(a, diagonal));
        assertFalse(MachineLabels.stacked(a, twoAway));
    }

    @Test
    void twoStacksSideBySideAreTwoColumns() {
        var a1 = box("a1", 0, 64, 0, 2, 1, 2);
        var a2 = box("a2", 0, 66, 0, 2, 1, 2);
        var b1 = box("b1", 4, 64, 0, 2, 1, 2);
        var b2 = box("b2", 4, 66, 0, 2, 1, 2);
        var cols = sorted(MachineLabels.columns(List.of(a1, b1, a2, b2)));
        assertEquals(2, cols.size());
        assertTrue(cols.contains(List.of(a2, a1)));
        assertTrue(cols.contains(List.of(b2, b1)));
    }

    @Test
    void negativeCoordinatesWork() {
        var lower = box("l", -5, -10, -5, 2, 2, 1);
        var upper = box("u", -5, -9, -5, 2, 2, 1);
        assertEquals(1, MachineLabels.columns(List.of(lower, upper)).size());
    }

    @Test
    void aFullOutputShowsFirst() {
        assertEquals(MachineLabels.State.FULL, MachineLabels.state(2, 1, true));
        assertEquals(MachineLabels.State.WORKING, MachineLabels.state(2, 0, true));
        assertEquals(MachineLabels.State.SHORT, MachineLabels.state(0, 0, true));
        assertEquals(MachineLabels.State.IDLE, MachineLabels.state(0, 0, false));
    }
}
