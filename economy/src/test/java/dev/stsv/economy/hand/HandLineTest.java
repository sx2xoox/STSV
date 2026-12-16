package dev.stsv.economy.hand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.bukkit.Location;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** The fisher's line (HandShow.sag / strand): it hangs from the rod tip to the float and its strands meet end to end. */
class HandLineTest {

    @Test
    void theLineRunsFromTheFloatToTheTipAndHangsBelowTheStraightLine() {
        Vector low = new Vector(0.5, 1.275, -2.5), high = new Vector(0.85, 2.82, -0.87);
        List<Vector> pts = HandShow.sag(low, high, 4);
        assertEquals(5, pts.size());
        assertTrue(pts.getFirst().distance(low) < 1e-9);
        assertTrue(pts.getLast().distance(high) < 1e-9);
        for (int k = 1; k < 4; k++) {
            double t = k / 4.0;
            double straight = low.getY() + (high.getY() - low.getY()) * t;
            assertTrue(pts.get(k).getY() < straight, "point " + k + " hangs");
        }
        // steepest at the tip
        double first = pts.get(1).getY() - pts.get(0).getY(), last = pts.get(4).getY() - pts.get(3).getY();
        assertTrue(last > first);
    }

    @Test
    void eachStrandReachesFromOnePointToTheNext() {
        Location at = new Location(null, 0.85, 2.82, -0.87);
        List<Vector> pts = HandShow.sag(new Vector(0.5, 1.275, -2.5), at.toVector(), 4);
        for (int k = 0; k < 4; k++) {
            Transformation t = HandShow.strand(at, pts.get(k), pts.get(k + 1));
            // hand_line runs z -0.5 .. 0.5 about the display (symmetric, so the item display's half turn does not matter)
            for (int end = -1; end <= 1; end += 2) {
                Vector3f p = new Vector3f(0, 0, 0.5f * end).mul(t.getScale());
                t.getLeftRotation().transform(p);
                p.add(t.getTranslation());
                Vector want = pts.get(end < 0 ? k : k + 1).clone().subtract(at.toVector());
                assertEquals(want.getX(), p.x, 1e-4);
                assertEquals(want.getY(), p.y, 1e-4);
                assertEquals(want.getZ(), p.z, 1e-4);
            }
            assertEquals(1f, t.getScale().x, 1e-6);
            assertEquals(1f, t.getScale().y, 1e-6);
        }
    }
}
