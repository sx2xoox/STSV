package dev.stsv.core.vehicle;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A bed of N pages of 45 (the box truck's 720 = 16 pages, the hand cart's 135 = 3, the bicycle's 27 = one short page):
 * paging, locked slots past the end, the view's size, putting back, resizing. */
class CargoPagesTest {

    @Test
    void pagesOf45() {
        assertEquals(6, CargoPages.pages(270), "the hand cart");
        assertEquals(2, CargoPages.pages(90), "the truck");
        assertEquals(1, CargoPages.pages(1));
        assertEquals(1, CargoPages.pages(0));
        assertEquals(3, CargoPages.pages(91), "a leftover slot gets its own page");
        assertEquals(0, CargoPages.clamp(-1, 6));
        assertEquals(5, CargoPages.clamp(9, 6), "past the last page: the last");
        assertEquals(3, CargoPages.clamp(3, 6));
        assertEquals(0, CargoPages.clamp(2, 0));
        assertEquals(269, CargoPages.index(5, 44), "the last slot of the sixth page");
        assertEquals(45, CargoPages.index(1, 0));
    }

    @Test
    void everyPageOf270ShowsItsOwnSlotsAndPutsThemBack() {
        String[] bed = new String[270];
        for (int i = 0; i < bed.length; i += 7) bed[i] = "item" + i;
        for (int page = 0; page < 6; page++) {
            List<String> shown = CargoPages.page(bed, page);
            assertEquals(45, shown.size());
            for (int i = 0; i < 45; i++) assertEquals(bed[page * 45 + i], shown.get(i), "page " + page + " slot " + i);
        }
        // a viewer changes page 4: only its 45 slots change, the rest stays
        String[] before = bed.clone();
        int page = 4;
        assertTrue(CargoPages.store(bed, page, i -> i == 0 ? "new" : i == 7 ? null : CargoPages.page(before, page).get(i)));
        assertEquals("new", bed[180]);
        assertNull(bed[180 + 7], "taken out");
        for (int i = 0; i < 270; i++) if (i != 180 && i != 187) assertEquals(before[i], bed[i], "slot " + i + " untouched");
        // the same view again: nothing changed, nothing to save
        String[] now = bed.clone();
        assertFalse(CargoPages.store(bed, page, i -> CargoPages.page(now, page).get(i)));
        assertEquals(CargoPages.used(now), CargoPages.used(bed));
    }

    @Test
    void aFullBedOf270() {
        String[] bed = new String[270];
        for (int p = 0; p < 6; p++) {
            int page = p;
            CargoPages.store(bed, page, i -> "p" + page + "s" + i);
        }
        assertEquals(270, CargoPages.used(bed), "all six pages hold 45 each");
        assertEquals("p5s44", bed[269]);
        assertEquals("p0s0", bed[0]);
        assertEquals(1.0, CargoStages.stage(CargoPages.used(bed), 270, 4) / 4.0, 1e-9, "the full, tarped load shows");
        assertEquals(1, CargoStages.stage(30, 270, 4), "a few stacks: the first stage");
    }

    @Test
    void theBedIsSizedForItsVehicleWithoutLosingALoad() {
        assertEquals(270, CargoPages.resized(null, 270, String[]::new).length, "a new cart: 270 empty slots");
        assertNull(CargoPages.resized(null, 0, String[]::new), "no bed, nothing in it");
        String[] old = new String[90];
        old[89] = "x";
        String[] grown = CargoPages.resized(old, 270, String[]::new);
        assertEquals(270, grown.length, "raised in the file: more pages");
        assertEquals("x", grown[89]);
        String[] big = new String[270];
        big[200] = "kept";
        String[] shrunk = CargoPages.resized(big, 90, String[]::new);
        assertEquals(201, shrunk.length, "lowered in the file: it keeps up to its last filled slot (reachable on extra pages)");
        assertEquals("kept", shrunk[200]);
        assertEquals(5, CargoPages.pages(shrunk.length));
        String[] same = new String[270];
        same[3] = "a";
        assertArrayEquals(same, CargoPages.resized(same, 270, String[]::new));
        assertSame(null, CargoPages.resized(new String[45], 0, String[]::new), "an empty bed on a vehicle without one: gone");
    }

    /** Beds of whole rows of 9: the last page may be part full, its missing slots locked; up to 810 slots (18 pages). */
    @Test
    void partPagesAndTheBiggestBed() {
        assertEquals(18, CargoPages.pages(810), "the most a bed may hold");
        assertEquals(16, CargoPages.pages(720), "the box truck");
        assertEquals(10, CargoPages.pages(450), "the 1-ton truck");
        assertEquals(3, CargoPages.pages(135), "the hand cart");
        assertEquals(2, CargoPages.pages(54), "45 + 9");
        assertEquals(1, CargoPages.pages(27));
        // the bicycle's 27: one chest of 3 rows + the button row; nothing past slot 26
        assertEquals(36, CargoPages.viewSize(27));
        assertTrue(CargoPages.inBed(27, 0, 26));
        assertFalse(CargoPages.inBed(27, 0, 27));
        assertEquals(18, CargoPages.viewSize(9), "one row + the buttons");
        assertEquals(54, CargoPages.viewSize(45), "a full page");
        assertEquals(54, CargoPages.viewSize(54), "several pages: always the double chest");
        // the scooter's 54: page 2 shows 9 slots, the rest locked
        assertTrue(CargoPages.inBed(54, 1, 8));
        assertFalse(CargoPages.inBed(54, 1, 9));
        assertFalse(CargoPages.inBed(54, 0, 45), "the button row is never the bed");
        assertFalse(CargoPages.inBed(54, 0, -1));
        // the box truck's 720: the last slot of page 16
        assertTrue(CargoPages.inBed(720, 15, 44));
        assertEquals(719, CargoPages.index(15, 44));
        // a full 810 bed pages through and back without losing a slot
        String[] bed = new String[810];
        for (int i = 0; i < bed.length; i++) bed[i] = "s" + i;
        for (int page = 0; page < 18; page++) {
            List<String> shown = CargoPages.page(bed, page);
            assertEquals("s" + (page * 45), shown.getFirst());
            assertFalse(CargoPages.store(bed, page, shown::get), "unchanged");
        }
        assertEquals(810, CargoPages.used(bed));
        // a short last page puts back only what is in the bed
        String[] small = new String[54];
        assertTrue(CargoPages.store(small, 1, i -> "x"));
        assertEquals(9, CargoPages.used(small), "only the 9 slots of page 2");
    }

    @Test
    void aBedCutDownKeepsItsLoadAndShrinksOnceEmptied() {
        // a 1톤 트럭 of 450 slots made 45: what is past 45 moves into the free slots, the rest stays to take out
        String[] bed = new String[450];
        for (int i = 0; i < 40; i++) bed[i] = "a" + i;
        bed[100] = "x";
        bed[200] = "y";
        bed[449] = "z";
        bed[3] = null;
        String[] out = CargoPages.settle(bed, 45, String[]::new);
        assertEquals(45, out.length, "all fitted: cut to 45");
        assertEquals("x", out[3]);
        assertEquals(List.of("y", "z"), List.of(out[40], out[41]));
        assertEquals(42, CargoPages.used(out));
        // a full bed: nothing lost, the bed stays long until taken out
        String[] full = new String[90];
        for (int i = 0; i < 90; i++) full[i] = "b" + i;
        String[] kept = CargoPages.settle(full, 45, String[]::new);
        assertEquals(90, kept.length);
        assertEquals(90, CargoPages.used(kept));
        // already its size: the same bed
        String[] small = new String[45];
        assertSame(small, CargoPages.settle(small, 45, String[]::new));
    }
}
