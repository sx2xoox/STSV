package dev.stsv.economy.dock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Where the 터미널 직원 · 하역장 직원 stand: free floor right beside the counter, outside the bay / the zone (no car runs them over). */
class DockClerksTest {

    private static void standsFree(DockLayout.Layout l, int[] at) {
        boolean floor = false;
        for (DockLayout.Block b : l.blocks()) {
            if (b.x() != at[0] || b.z() != at[1]) continue;
            if (b.y() == -1 && !b.data().contains("air")) floor = true;
            if (b.y() == 0 || b.y() == 1) assertTrue(b.data().contains("air"), l.kind() + ": nothing where the clerk stands, but " + b.data() + " at y " + b.y());
        }
        assertTrue(floor, l.kind() + ": a floor under the clerk");
        DockLayout.Block c = l.counter();
        assertEquals(1, Math.abs(c.x() - at[0]) + Math.abs(c.z() - at[1]), l.kind() + ": right beside the counter");
        for (DockLayout.Box z : l.zones()) assertTrue(!z.contains(at[0] + 0.5, 0.5, at[1] + 0.5), l.kind() + ": outside the zone");
    }

    @Test
    void theClerksStandBesideTheirCounters() {
        standsFree(DockLayout.of(DockLayout.Kind.TERMINAL, "t"), DockClerks.TERMINAL_AT);
        assertTrue(!DockLayout.BAY.contains(DockClerks.TERMINAL_AT[0] + 0.5, 0.5, DockClerks.TERMINAL_AT[1] + 0.5), "outside the bay");
        standsFree(DockLayout.of(DockLayout.Kind.LAND, "d"), DockClerks.DOCK_AT);
        standsFree(DockLayout.of(DockLayout.Kind.PORT, "d"), DockClerks.DOCK_AT);
    }
}
