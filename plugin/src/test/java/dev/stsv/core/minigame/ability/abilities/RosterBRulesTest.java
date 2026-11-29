package dev.stsv.core.minigame.ability.abilities;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pure rules of worker B's abilities: the shadow's back quarter, the builder's wall and cell layout. */
class RosterBRulesTest {

    @Test
    void behindIsTheBackQuarter() {
        // facing +z: an attacker at -z is behind, at +z in front, at the side not behind
        assertTrue(Shadow.behind(0, 1, 0, -2));
        assertTrue(Shadow.behind(0, 1, 0.5, -2), "a little off straight behind");
        assertFalse(Shadow.behind(0, 1, 0, 2));
        assertFalse(Shadow.behind(0, 1, 2, 0), "the side is not the back");
        assertFalse(Shadow.behind(0, 1, 2, -1.9), "just outside the 90 degrees");
        assertTrue(Shadow.behind(0, 1, 1.9, -2));
        assertFalse(Shadow.behind(0, 0, 0, -2), "looking straight down: no facing");
    }

    @Test
    void wallsAreTheirWidthAcrossTheLookAndHaveNoGaps() {
        List<int[]> straight = Builder.wallColumns(10.5, 20.5, 0, 1, 5);
        assertEquals(5, straight.size());
        for (int[] c : straight) assertEquals(20, c[1], "across a look along z: one row of z");
        Set<Integer> xs = new HashSet<>();
        for (int[] c : straight) xs.add(c[0]);
        assertEquals(Set.of(8, 9, 10, 11, 12), xs);
        List<int[]> diagonal = Builder.wallColumns(0.5, 0.5, 1, 1, 5);
        assertTrue(diagonal.size() >= 4);
        for (int i = 1; i < diagonal.size(); i++) {
            int[] a = diagonal.get(i - 1), b = diagonal.get(i);
            assertTrue(Math.abs(a[0] - b[0]) <= 1 && Math.abs(a[1] - b[1]) <= 1, "touching, at least corner to corner");
        }
    }

    @Test
    void theCellHoldsTheBodyWellInsideAndTheRingClosesIt() {
        assertArrayEquals(new int[]{9, 5}, Builder.cellCorner(10.3, 5.8));
        assertArrayEquals(new int[]{10, 4}, Builder.cellCorner(10.7, 5.2));
        for (double x : new double[]{0.01, 0.49, 0.5, 0.99}) {
            int[] c = Builder.cellCorner(3 + x, -7 + x);
            assertTrue(3 + x - c[0] >= 0.5 && c[0] + 2 - (3 + x) >= 0.5, "x well inside the floor");
            assertTrue(-7 + x - c[1] >= 0.5 && c[1] + 2 - (-7 + x) >= 0.5, "z well inside the floor");
        }
        List<int[]> ring = Builder.cellRing(0, 0);
        assertEquals(12, ring.size());
        Set<String> cells = new HashSet<>();
        for (int[] c : ring) {
            assertTrue(cells.add(c[0] + "," + c[1]), "no column twice");
            assertFalse(c[0] >= 0 && c[0] <= 1 && c[1] >= 0 && c[1] <= 1, "never on the floor inside");
            assertTrue(c[0] >= -1 && c[0] <= 2 && c[1] >= -1 && c[1] <= 2);
        }
    }
}
