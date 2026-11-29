package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;

/**
 * A run of pieces strung one after another on a drawing board: each piece starts where the last one ended
 * ({@link Segments}' contract: a 3 x 3 pad behind the frame), may turn, and keeps out of everything placed before
 * (footprints in x, z and height: a piece may pass over another when they are far enough apart in height).
 * {@link #stones} lays stepping stones from wherever the trail is to a given place, to join a trail to a fixed part
 * of a course. Pure.
 */
final class Trail {

    /** A placed piece's footprint: x, z rectangle and its height range. */
    record Rect(int x1, int z1, int x2, int z2, int y1, int y2, String what) {
        boolean hits(Rect o) {
            return x1 <= o.x2 && o.x1 <= x2 && z1 <= o.z2 && o.z1 <= z2 && y1 <= o.y2 + 10 && o.y1 <= y2 + 10;
        }
    }

    final Draft d;
    Segments.Theme theme;
    Frame f;
    /** Room kept to each side of a piece beyond its own width (for what a course hangs on its pads). */
    int margin;
    private final List<Rect> rects = new ArrayList<>();
    private final String prefix;
    private int count;
    private Segments.Out last;

    Trail(Draft d, Segments.Theme theme, Frame start, String prefix) {
        this.d = d;
        this.theme = theme;
        this.f = start;
        this.prefix = prefix;
    }

    /** Something fixed the trail must keep out of. */
    void avoid(int x1, int z1, int x2, int z2, int y1, int y2, String what) {
        rects.add(new Rect(Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2), y1, y2, what));
    }

    private Rect footprint(Frame g, int length, int width, int rise, String what) {
        Cell a = g.at(-3, 0, -width - 1 - margin), b = g.at(length + 1, 0, width + 1 + margin);
        return new Rect(Math.min(a.x(), b.x()), Math.min(a.z(), b.z()), Math.max(a.x(), b.x()), Math.max(a.z(), b.z()),
                g.oy() + Math.min(0, rise) - 4, g.oy() + Math.max(0, rise) + 4, what);
    }

    /** The next piece from the library, in the trail's palette. */
    Segments.Out piece(String id) {
        Segments.Seg s = Segments.byId(id);
        return piece(s.builder(), s.length(), s.width(), 12, s.name());
    }

    /**
     * The next piece: built along the trail's frame, its footprint checked against everything before (but the piece
     * just before it, which it starts from). rise: how far up or down it may go (for the check).
     */
    Segments.Out piece(Segments.Builder b, int length, int width, int rise, String what) {
        Rect r = footprint(f, length, width, rise, what);
        for (int k = 0; k < rects.size() - 1; k++)
            if (rects.get(k).hits(r)) throw new IllegalStateException(prefix + ": '" + what + "' runs into '" + rects.get(k).what() + "' at " + f);
        rects.add(r);
        count++;
        last = b.build(new Segments.Ctx(d, f, theme, prefix + count));
        f = last.next();
        return last;
    }

    /** A checkpoint on the last piece's last pad, facing on. */
    void checkpoint() {
        Cell c = last.exit().cells().get(4);
        d.checkpoint(c.x(), c.z(), f.yaw());
    }

    /** Turns at the last pad: quarter 1 = right, -1 = left. */
    void turn(int quarter) {
        f = f.move(-2, 0, 0).turn(quarter).move(2, 0, 0);
    }

    Segments.Out last() {
        return last;
    }

    /**
     * Stepping stones (2 x 2, two apart, never more than a block up a step) from the trail's pad to just before `to`
     * (a block whose top the runner should reach next), each a stand of the route. Leaves the trail's frame at the
     * last stone, heading for `to`.
     */
    Course.Stand stones(Cell to, String block, String under) {
        Frame g = f.move(-2, 0, 0);
        double sx = g.ox() + 0.5, sz = g.oz() + 0.5, sy = g.oy();
        double dx = to.x() + 0.5 - sx, dz = to.z() + 0.5 - sz;
        double len = Math.hypot(dx, dz);
        int n = Math.max((int) Math.ceil((len - 2.5) / 3.6), (int) Math.ceil(Math.abs(to.y() - sy)));
        Course.Stand at = null;
        for (int i = 1; i <= n; i++) {
            double t = i / (double) (n + 1);
            int x = (int) Math.floor(sx + dx * t), z = (int) Math.floor(sz + dz * t);
            int y = (int) Math.round(sy + (to.y() - sy) * t);
            List<Cell> cells = new ArrayList<>();
            for (int a = 0; a <= 1; a++)
                for (int c = 0; c <= 1; c++) {
                    d.b.set(x + a, y, z + c, block);
                    cells.add(new Cell(x + a, y, z + c));
                    if (under != null) for (int k = 1; k <= 1 + ((x + a + z + c) & 1); k++) d.b.add(x + a, y - k, z + c, under);
                }
            at = d.stand(prefix + " 디딤 " + i, cells);
            d.go(at);
        }
        return at;
    }
}
