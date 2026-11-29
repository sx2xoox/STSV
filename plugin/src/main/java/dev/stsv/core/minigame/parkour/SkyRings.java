package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 하늘 정원's outer rings: from the first ring's top garden on round the outside of it, higher and wider: the waterfall
 * island, the ruined temple, the ice cavern, then the storm clouds over everything. Pieces in the {@link Segments}
 * way, strung on a {@link Trail}; each last pad grows into a little island ({@link CourseSky#wings}). Pure.
 */
final class SkyRings {

    private SkyRings() {}

    // ------------------------------------------------------------------------------------------
    // The pieces
    // ------------------------------------------------------------------------------------------

    /** 폭포 섬: up the rocks beside a waterfall that pours off a crag into the clouds. */
    static final Segments.Builder WATERFALL = c -> {
        // the crag on the left, the water falling off its face
        for (int a = 4; a <= 13; a++)
            for (int r = 6; r <= 10; r++) {
                int top = 9 - Math.abs(a - 9) / 2 - (r - 6) / 2, bottom = -6 + Math.abs(a - 9) / 2 + (r == 6 || r == 10 ? 2 : 0);
                for (int dy = bottom; dy <= top; dy++) c.set(a, dy, -r, dy == top ? "moss_block" : (a + r + dy) % 4 == 0 ? "mossy_cobblestone" : "stone");
            }
        for (int a = 8; a <= 9; a++) {
            c.set(a, 9, -6, "water[level=0]");
            for (int dy = -22; dy <= 8; dy++) c.set(a, dy, -5, "water[level=0]");
        }
        c.go(c.pad("바위 1", 2, -1, 3, 0, 1, "mossy_cobblestone"));
        c.go(c.pad("바위 2", 5, 1, 6, 2, 2, "mossy_stone_bricks"));
        c.go(c.pad("바위 3", 8, -2, 9, -1, 3, "mossy_cobblestone"));
        c.go(c.pad("바위 4", 11, 0, 12, 1, 4, "moss_block"));
        c.go(c.pad("바위 5", 14, -2, 15, -1, 4, "mossy_cobblestone"));
        return c.exit(18, 5);
    };

    /** 무너진 사원: broken columns, a fallen one lying across the gap, the cracked stair up to the altar. */
    static final Segments.Builder TEMPLE = c -> {
        String ax = c.f.dir() % 2 == 0 ? "x" : "z";
        int[][] cols = {{2, 1, 0}, {5, 2, -1}, {8, 2, 1}};
        for (int[] q : cols) {
            for (int k = 1; k <= 5; k++) c.set(q[0], q[1] - k, q[2], k % 2 == 0 ? "cracked_stone_bricks" : "stone_bricks");
            c.go(c.pillar("기둥 " + q[0], q[0], q[1], q[2], "chiseled_stone_bricks", 0));
        }
        List<Cell> fallen = new ArrayList<>();
        for (int a = 10; a <= 15; a++) {
            c.set(a, 2, 0, "quartz_pillar[axis=" + ax + "]");
            fallen.add(c.at(a, 2, 0));
        }
        c.go(c.d.stand(c.tag + " 쓰러진 기둥", fallen));
        // the arch still standing over the stair, its lintel cracked
        for (int r = -3; r <= 3; r += 6) for (int dy = -2; dy <= 8; dy++) c.set(18, dy, r, dy % 3 == 0 ? "chiseled_stone_bricks" : "stone_bricks");
        for (int r = -3; r <= 3; r++) c.set(18, 9, r, Math.abs(r) == 1 ? "cracked_stone_bricks" : "stone_bricks");
        c.go(c.pad("계단 1", 17, -1, 18, 1, 3, "stone_bricks"));
        c.go(c.pad("계단 2", 21, 0, 22, 1, 4, "cracked_stone_bricks"));
        // standing ruins to the sides, a toppled drum below
        for (int[] q : new int[][]{{6, -5, 6}, {12, 5, 4}, {22, -5, 7}, {3, 5, 3}})
            for (int dy = -3; dy <= q[2]; dy++) c.set(q[0], dy, q[1], dy == q[2] ? "chiseled_stone_bricks" : (dy & 1) == 0 ? "stone_bricks" : "cracked_stone_bricks");
        Course.Stand alt = c.pad("제단 앞", 24, -1, 25, 1, 5, "chiseled_stone_bricks");
        c.go(alt);
        return c.exit(27, 5);
    };

    /** 얼음 동굴: a tunnel of ice open underneath, slick floors and blue ice pillars inside, icicles hanging. */
    static final Segments.Builder CAVERN = c -> {
        for (int a = 0; a <= 26; a++)
            for (int r = -5; r <= 5; r++)
                for (int dy = -3; dy <= 7; dy++) {
                    double e = Math.pow(r / 5.5, 2) + Math.pow((dy - 2) / 5.5, 2);
                    if (e < 0.72 || e > 1.15 || dy < 0 && Math.abs(r) < 4) continue;
                    if ((a == 0 || a == 26) && Math.abs(r) <= 2 && dy >= 0) continue;
                    c.set(a, dy, r, (a * 3 + r + dy) % 7 == 0 ? "blue_ice" : (a + dy) % 5 == 0 ? "sea_lantern" : "packed_ice");
                }
        for (int[] q : new int[][]{{4, 3}, {9, -3}, {14, 3}, {19, -3}, {23, 3}})
            for (int dy = 5; dy <= 6; dy++) c.set(q[0], dy, q[1], "ice");
        c.go(c.pad("빙판", 1, -1, 6, 1, 0, "packed_ice"));
        int[][] p = {{9, 1, -1}, {12, 1, 1}, {15, 2, 0}};
        for (int[] q : p) c.go(c.pillar("얼음 " + q[0], q[0], q[1], q[2], "blue_ice", 2));
        c.go(c.pad("빙판 2", 18, -1, 21, 1, 2, "packed_ice"));
        return c.exit(24, 2);
    };

    /** 폭풍 구름: dark clouds, stones of cloud that tear under you, the updraft at the end. */
    static final Segments.Builder STORM = c -> {
        c.go(c.pad("먹구름", 1, -1, 3, 1, 0, "gray_wool"));
        int[][] p = {{5, 0, -1}, {7, 0, 1}, {9, 1, 0}, {11, 1, -2}};
        for (int[] q : p) {
            Cell cell = c.at(q[0], q[1], q[2]);
            c.d.gadget(new Gadget.Vanish(c.gadgetId("s" + q[0]), List.of(cell), "light_gray_wool", 12));
            c.go(c.d.stand(c.tag + " 구름 " + q[0], List.of(cell)));
        }
        Course.Stand last = c.pad("먹구름 2", 13, -1, 15, 1, 1, "gray_wool");
        c.go(last);
        c.set(14, 1, 0, "white_stained_glass");
        Cell to = c.offset(1, 0, 0);
        Gadget.Launch l = c.d.gadget(new Gadget.Launch(c.gadgetId("updraft"), c.f.box(14, 2, 0, 14, 2, 0), to.x() * 0.45, 1.25, to.z() * 0.45));
        // the thunderheads round it, lightning rods on top
        Random r = new Random(c.f.ox() * 13L + c.f.oz());
        for (int[] q : new int[][]{{4, -5}, {10, 5}, {16, -6}, {20, 4}}) {
            for (int a = -2; a <= 2; a++)
                for (int rr = -2; rr <= 2; rr++)
                    for (int dy = -2; dy <= 2; dy++) {
                        if (a * a + rr * rr + dy * dy * 2 > 6 + r.nextInt(3)) continue;
                        c.set(q[0] + a, dy - 1, q[1] + rr, dy < 0 ? "gray_wool" : "light_gray_wool");
                    }
            c.set(q[0], 2, q[1], "lightning_rod[facing=up,powered=false,waterlogged=false]");
        }
        return c.exitRide(18, 7, l.id());
    };

    // ------------------------------------------------------------------------------------------

    /** One piece with its island and (cp) a checkpoint; `turn` the side the course turns to next (no wing there). */
    private static void step(Trail t, Random r, Segments.Out o, int turn, boolean cp) {
        Course.Stand hub = CourseSky.wings(t.d, o, turn >= 0, turn <= 0, r);
        t.d.retarget(hub);
        if (cp) t.checkpoint();
    }

    private static void step(Trail t, Random r, String id, int turn, boolean cp) {
        step(t, r, t.piece(id), turn, cp);
        if (turn != 0) t.turn(turn);
    }

    private static void step(Trail t, Random r, Segments.Builder b, int length, int width, int rise, String what, int turn) {
        step(t, r, t.piece(b, length, width, rise, what), turn, true);
        if (turn != 0) t.turn(turn);
    }

    /**
     * Strings the outer rings from frame `start` (heading out of the first ring's top garden), keeping out of the
     * first ring (`keepOut`: x1, z1, x2, z2, y1, y2 each); returns the last piece's Out (the course ends past it).
     */
    static Segments.Out build(Draft d, Random r, Frame start, List<int[]> keepOut) {
        Trail t = new Trail(d, CourseSky.SKY, start, "바깥");
        t.margin = 4;
        for (int[] k : keepOut) t.avoid(k[0], k[1], k[2], k[3], k[4], k[5], "첫 바퀴");
        // ring 2, north and round to the east
        step(t, r, WATERFALL, 21, 10, 5, "폭포 섬", 0);
        step(t, r, "vines", 0, true);
        step(t, r, "sidestep", 1, true);
        step(t, r, TEMPLE, 30, 5, 6, "무너진 사원", 0);
        step(t, r, "transfer", 0, true);
        step(t, r, "hops", 0, false);
        step(t, r, "long", 0, true);
        step(t, r, "around", 1, true);
        // south
        step(t, r, CAVERN, 27, 6, 3, "얼음 동굴", 0);
        step(t, r, "icepillars", 0, true);
        step(t, r, "icedrop", 0, true);
        step(t, r, "ice", 0, true);
        step(t, r, "fadestairs", 1, true);
        // west
        step(t, r, "neo", 0, true);
        step(t, r, "lift", 0, true);
        step(t, r, "gate", 0, true);
        step(t, r, "descent", 0, false);
        step(t, r, "checker", 0, true);
        step(t, r, "pillars", 0, true);
        step(t, r, "slime", 1, true);
        // north again, up into the storm
        step(t, r, STORM, 21, 6, 8, "폭풍 구름", 0);
        step(t, r, "starclimb", 0, true);
        step(t, r, "lowgrav", 0, true);
        step(t, r, "portals", 0, true);
        step(t, r, "checker", 0, true);
        step(t, r, "transfer", 1, true);
        // ring 3: east along the top of the storm
        step(t, r, "spiral", 0, true);
        step(t, r, "neo", 0, true);
        step(t, r, STORM, 21, 6, 8, "폭풍 구름 2", 0);
        step(t, r, "gate", 0, true);
        step(t, r, "ferry", 0, true);
        step(t, r, "long", 0, true);
        step(t, r, "icedrop", 0, true);
        step(t, r, "lowgrav", 0, true);
        step(t, r, "slime", 0, true);
        step(t, r, "zigzag", 0, true);
        step(t, r, "ice", 0, true);
        step(t, r, "descent", 0, true);
        step(t, r, "hops", 0, true);
        return t.piece("fading");
    }
}
