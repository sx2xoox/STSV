package dev.stsv.core.cosmetic;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import org.bukkit.util.Vector;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CosmeticPetsTest {

    /** A pet that caught up with its spot is not moved (no packet) every tick; walking, turning and bobbing still move it. */
    @Test
    void standingPetIsNotMovedEveryTick() {
        Location now = new Location(null, 10.5, 64.5, -3.25, 90f, 0f);
        assertFalse(CosmeticPets.moved(now, new Location(null, 10.500001, 64.5, -3.250001, 90.01f, 0f)));
        assertTrue(CosmeticPets.moved(now, new Location(null, 10.52, 64.5, -3.25, 90f, 0f)));      // a step
        assertTrue(CosmeticPets.moved(now, new Location(null, 10.5, 64.505, -3.25, 90f, 0f)));     // a bob
        assertTrue(CosmeticPets.moved(now, new Location(null, 10.5, 64.5, -3.25, 96f, 0f)));       // turning to the owner
        assertFalse(CosmeticPets.moved(new Location(null, 0, 0, 0, 179.99f, 0), new Location(null, 0, 0, 0, -179.99f, 0)));
    }

    /** The right side first, then the left, then straight behind, then the owner's own feet. */
    @Test
    void spotsTryTheRightThenTheLeftThenBehind() {
        Location owner = new Location(null, 0, 64, 0, 0f, 0f);   // facing south (+z): right is west (-x)
        List<Vector> s = CosmeticPets.spots(owner);
        assertEquals(4, s.size());
        assertTrue(s.get(0).getX() < 0 && s.get(0).getZ() < 0, "behind the right");
        assertTrue(s.get(1).getX() > 0 && s.get(1).getZ() < 0, "behind the left");
        assertEquals(0, s.get(2).getX(), 1e-9);
        assertTrue(s.get(2).getZ() < 0);
        assertEquals(new Vector(0, 64, 0), s.get(3));
        assertEquals(s.get(0), CosmeticPets.spot(owner));
        for (Vector v : s) assertEquals(64, v.getY(), 1e-9);
    }

    /** Ground a step up (slab, stair, a block) or a drop below is walkable; a wall top or a cliff is not. */
    @Test
    void groundWithinAStepOrADropIsStandable() {
        assertTrue(CosmeticPets.standable(64, 64));
        assertTrue(CosmeticPets.standable(64, 64.5));      // slab
        assertTrue(CosmeticPets.standable(64, 65));        // a block up
        assertFalse(CosmeticPets.standable(64, 65.5));     // a wall
        assertTrue(CosmeticPets.standable(64, 61));        // a drop it follows
        assertFalse(CosmeticPets.standable(64, 59));       // the owner flies high up
    }

    /** Walking pets step up and drop a little each tick (no teleporting up stairs), and jump to far ground at once. */
    @Test
    void petsStepUpAndDropSmoothly() {
        double y = 64;
        y = CosmeticPets.settle(y, 65);
        assertEquals(64 + CosmeticPets.RISE, y, 1e-9);
        for (int i = 0; i < 10; i++) y = CosmeticPets.settle(y, 65);
        assertEquals(65, y, 1e-9);                                  // arrives, does not overshoot
        assertEquals(65 - CosmeticPets.FALL, CosmeticPets.settle(65, 63), 1e-9);
        assertEquals(60, CosmeticPets.settle(64, 60), 1e-9);        // far: just there
        assertEquals(64.5, CosmeticPets.settle(64.5, 64.5), 1e-9);
        // the owner jumping does not move the ground under the pet: its height never follows the owner's
        assertEquals(64, CosmeticPets.settle(64, 64), 1e-9);
    }

    /** Beside a fast owner the pet keeps up close instead of trailing out to SNAP and jumping back (the jitter). */
    @Test
    void petsKeepUpWithFastOwnersWithoutSnapping() {
        for (double speed : new double[]{0.2, 0.6, 1.5, 3}) {
            double owner = 0, pet = 0, worst = 0;
            for (int t = 0; t < 200; t++) {
                double last = owner;
                owner += speed;
                double dist = owner - pet;
                pet += CosmeticPets.followStep(dist, owner - last);
                worst = Math.max(worst, owner - pet);
                assertTrue(pet <= owner + 1e-9, "never runs past its spot");
            }
            assertTrue(worst < CosmeticPets.SNAP, "speed " + speed + ": lag " + worst);
            assertTrue(owner - pet < 0.01, "speed " + speed + ": catches up, lag " + (owner - pet));
        }
        assertEquals(0.5, CosmeticPets.followStep(0.5, 2), 1e-9);    // never past the spot
        assertEquals(1 * CosmeticPets.FOLLOW, CosmeticPets.followStep(1, 0), 1e-9);
    }

    /** A pet parks after the owner has been riding / gliding / swimming a moment, and comes back once they stay off. */
    @Test
    void parkingHasAMomentOfGrace() {
        assertFalse(CosmeticPets.parked(false, true, 1));
        assertTrue(CosmeticPets.parked(false, true, CosmeticPets.PARK_AFTER));
        assertTrue(CosmeticPets.parked(true, true, 1));
        assertTrue(CosmeticPets.parked(true, false, 1));                          // a hop out of the water
        assertFalse(CosmeticPets.parked(true, false, CosmeticPets.RETURN_AFTER));
        assertFalse(CosmeticPets.parked(false, false, 50));
    }
}
