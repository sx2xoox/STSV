package dev.stsv.core.minigame.parkour;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The piece library: enough pieces of every tier, each one passes the jump checker on its own, facing every way. */
class SegmentsTest {

    static Course alone(Segments.Seg seg, int dir) {
        Draft d = new Draft();
        Frame f = new Frame(0, 100, 0, dir);
        List<Cell> cells = new java.util.ArrayList<>();
        for (int a = -3; a <= -1; a++) for (int r = -1; r <= 1; r++) {
            Cell c = f.at(a, 0, r);
            d.b.set(c.x(), c.y(), c.z(), "stone");
            cells.add(c);
        }
        Course.Stand s = d.stand("시작", cells);
        Cell mid = f.at(-2, 0, 0);
        d.start(s, mid.x(), mid.z(), f.yaw());
        Segments.Out o = seg.builder().build(new Segments.Ctx(d, f, Segments.THEMES.get(dir % Segments.THEMES.size()), seg.id()));
        Cell e = o.exit().cells().get(4);
        d.finish(e.x(), e.z(), f.yaw());
        return d.course("seg-" + seg.id(), seg.name(), "", seg.tier(), 0, 0, 80, 6000);
    }

    @Test
    void enoughPiecesOfEveryTier() {
        Set<String> ids = new HashSet<>();
        int[] tiers = new int[4];
        for (Segments.Seg s : Segments.ALL) {
            assertTrue(ids.add(s.id()), "ids differ: " + s.id());
            tiers[s.tier()]++;
        }
        assertTrue(Segments.ALL.size() >= 20, "at least 20 pieces: " + Segments.ALL.size());
        for (int t = 1; t <= 3; t++) assertTrue(tiers[t] >= 6, "tier " + t + ": " + tiers[t]);
    }

    @Test
    void everyPieceCanBeRunEveryWay() {
        for (Segments.Seg seg : Segments.ALL)
            for (int dir = 0; dir < 4; dir++) {
                Course c = alone(seg, dir);
                for (JumpCheck.Result r : JumpCheck.check(c)) assertTrue(r.ok(), seg.id() + " facing " + dir + ": " + r);
            }
    }

    @Test
    void piecesStayInTheirDeclaredFootprint() {
        for (Segments.Seg seg : Segments.ALL) {
            Course c = alone(seg, 0);
            int[] bad = {0};
            c.blocks().forEach((x, y, z, data) -> {
                if (x > seg.length() + 1 || x < -3 || Math.abs(z) > seg.width() + 1) bad[0]++;
            });
            assertEquals(0, bad[0], seg.id() + ": blocks outside its footprint");
        }
    }
}
