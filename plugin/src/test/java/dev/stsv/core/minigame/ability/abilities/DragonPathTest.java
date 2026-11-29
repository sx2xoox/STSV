package dev.stsv.core.minigame.ability.abilities;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 용소환사's great dragon flies edge to edge: how far the arena goes on from the aimed point, each way. */
class DragonPathTest {

    @Test
    void reachStopsAtTheEdgeOrTheCap() {
        assertEquals(12, Dragon.reach(t -> t <= 12.5, 60, 1), 1e-9, "stops at the last step inside");
        assertEquals(60, Dragon.reach(t -> true, 60, 1), 1e-9, "never past the cap");
        assertEquals(0, Dragon.reach(t -> false, 60, 1), 1e-9, "already at the edge");
        assertEquals(3, Dragon.reach(t -> t < 3.5 || t > 6, 60, 1), 1e-9, "a gap ends it (never through a wall and out the other side)");
    }
}
