package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 공사장 비계's second half: from the first crane's jib tip out over the rest of the site. Down the concrete pump's
 * boom, through the second building's bare frame, along the pipe rack, up and over the formwork yard, up the second
 * tower crane and along its jib (the trolley carries you over its middle), to the helipad on the tallest roof. Pieces
 * in the {@link Segments} way (a frame each, a pad at each end), high over the site; their last pads stand on posts
 * down to the ground. Pure.
 */
final class ScaffoldWest {

    static final String BARS = CourseScaffold.BARS, CRANE = CourseScaffold.CRANE, BEAM = CourseScaffold.BEAM;
    static final Segments.Theme THEME = new Segments.Theme("site", "공사장", "light_gray_concrete", BEAM, "gray_concrete", "white_concrete",
            "yellow_concrete", BARS, "white_carpet", 12300);
    static final String POST = "polished_deepslate_wall[up=true]";

    private ScaffoldWest() {}

    /** A run of blocks along f (f1..f2) at (dy, r), a stand. */
    private static Course.Stand run(Segments.Ctx c, String name, int f1, int f2, int dy, int r, String block) {
        List<Cell> cells = new ArrayList<>();
        for (int a = f1; a <= f2; a++) {
            c.set(a, dy, r, block);
            cells.add(c.at(a, dy, r));
        }
        return c.d.stand(c.tag + " " + name, cells);
    }

    /** A column from the ground (65) up to dy (both included). */
    private static void column(Segments.Ctx c, int fw, int dy, int r, String block) {
        Cell t = c.at(fw, dy, r);
        for (int y = 65; y <= t.y(); y++) c.d.b.set(t.x(), y, t.z(), block);
    }

    // ------------------------------------------------------------------------------------------
    // The pieces
    // ------------------------------------------------------------------------------------------

    /** 펌프카 붐: down the folded boom of a concrete pump, section by section, the truck parked under its knuckle. */
    static final Segments.Builder PUMP = c -> {
        int[][] runs = {{1, 5, -2}, {7, 10, -4}, {12, 15, -6}, {17, 20, -8}, {22, 24, -10}};
        int k = 0;
        for (int[] q : runs) {
            Course.Stand s = run(c, "붐 " + (++k), q[0], q[1], q[2], 0, "orange_concrete");
            for (int a = q[0]; a <= q[1]; a++) c.set(a, q[2] - 1, 0, "orange_terracotta");
            // the hydraulic ram at each joint
            c.set(q[1], q[2] - 1, 1, "light_gray_concrete");
            c.set(q[1], q[2] - 2, 1, "light_gray_concrete");
            c.go(s);
        }
        // the lower boom down to the truck's turret, the truck under it
        for (int dy = -13; ; dy--) {
            Cell p = c.at(28, dy, 3);
            if (p.y() < 69) break;
            c.set(28, dy, 3, "orange_concrete");
        }
        Cell t0 = c.at(24, 0, 0);
        for (int a = 23; a <= 35; a++)
            for (int r = 1; r <= 5; r++) {
                Cell p = c.at(a, 0, r);
                boolean wheel = (a == 24 || a == 27 || a == 32) && (r == 1 || r == 5);
                c.d.b.set(p.x(), 65, p.z(), wheel ? "black_concrete" : "gray_concrete");
                c.d.b.set(p.x(), 66, p.z(), a >= 33 ? "white_concrete" : "orange_concrete");
                if (a >= 33) c.d.b.set(p.x(), 67, p.z(), a == 35 ? "light_blue_stained_glass" : "white_concrete");
                if (a >= 26 && a <= 30 && r >= 2 && r <= 4) c.d.b.set(p.x(), 67, p.z(), "orange_terracotta");
            }
        c.set(28, 68 - t0.y(), 3, "light_gray_concrete");
        return c.exit(26, -12);
    };

    /** 2동 골조: the second building's bare frame, along its girders and down a floor over the rebar. */
    static final Segments.Builder FRAMES = c -> {
        for (int a = 2; a <= 26; a += 8)
            for (int r = -6; r <= 6; r += 12) {
                column(c, a, 5, r, CourseScaffold.CONC);
                for (int k = 6; k <= 7; k++) c.set(a, k, r, BARS);
            }
        // ring beams over the walkway and two floors down
        for (int a = 2; a <= 26; a++)
            for (int r = -6; r <= 6; r += 12) {
                c.set(a, 5, r, BEAM);
                c.set(a, -12, r, BEAM);
            }
        for (int r = -6; r <= 6; r++)
            for (int a = 2; a <= 26; a += 24) {
                c.set(a, 5, r, BEAM);
                c.set(a, -12, r, BEAM);
            }
        c.go(run(c, "보 1", 1, 8, 0, 0, BEAM));
        c.go(run(c, "보 2", 10, 16, 0, 3, BEAM));
        for (int a = 1; a <= 16; a += 5) c.set(a, -1, a < 9 ? 0 : 3, "iron_chain[axis=y]");
        List<Cell> mat = new ArrayList<>();
        for (int a = 18; a <= 20; a++)
            for (int r = 1; r <= 4; r++) {
                c.set(a, -3, r, "smooth_stone_slab[type=double]");
                mat.add(c.at(a, -3, r));
            }
        c.go(c.d.stand(c.tag + " 철근 망", mat));
        c.go(c.pad("거푸집", 22, -2, 23, 0, -5, "spruce_planks"));
        // the floor's slab poured at its far end only
        for (int a = 25; a <= 26; a++) for (int r = -6; r <= 6; r++) if (Math.abs(r) > 1) c.set(a, -6, r, "smooth_stone");
        return c.exit(26, -6);
    };

    /** 배관 랙: the pipe rack, from one broken pipe to the next, the trestles under it. */
    static final Segments.Builder RACK = c -> {
        String ax = c.f.dir() % 2 == 0 ? "x" : "z";
        for (int a = 3; a <= 30; a += 9) {
            for (int r = -4; r <= 4; r += 8) column(c, a, -2, r, BEAM);
            for (int r = -4; r <= 4; r++) c.set(a, -1, r, BEAM);
        }
        c.go(run(c, "관 1", 1, 7, 0, -3, "polished_basalt[axis=" + ax + "]"));
        c.go(run(c, "관 2", 9, 14, 0, 0, "waxed_cut_copper"));
        c.go(run(c, "관 3", 16, 21, 0, 3, "polished_basalt[axis=" + ax + "]"));
        c.go(run(c, "관 4", 23, 28, 1, 0, "waxed_cut_copper"));
        // the elbows where the pipes go down into the ground, a valve wheel on one
        for (int[] q : new int[][]{{8, -3}, {15, 0}, {22, 3}}) for (int dy = -1; dy >= -2; dy--) c.set(q[0], dy, q[1], q[1] == 0 ? "waxed_cut_copper" : "polished_basalt[axis=y]");
        c.set(23, 0, 0, "waxed_cut_copper");
        // a high pipe over it all
        for (int a = 0; a <= 30; a++) c.set(a, 6, -1, "polished_basalt[axis=" + ax + "]");
        return c.exit(30, 1);
    };

    /** 2호 크레인: up the second crane's mast by its ladder, out along the jib; the trolley takes you over its middle. */
    static final Segments.Builder CRANE2 = c -> {
        for (int a = 3; a <= 4; a++)
            for (int r = -1; r <= 1; r++) {
                Cell t = c.at(a, 11, r);
                for (int y = 65; y <= t.y(); y++) c.d.b.set(t.x(), y, t.z(), (y + a + r) % 2 == 0 ? CRANE : "yellow_terracotta");
            }
        c.go(c.pad("마스트 앞", 1, -1, 1, 1, 0, c.t.pad()));
        for (int dy = 1; dy <= 12; dy++) c.set(2, dy, 0, "ladder[facing=" + c.side(-1) + "]");
        List<Cell> deck = new ArrayList<>();
        for (int a = 3; a <= 6; a++)
            for (int r = -2; r <= 2; r++) {
                c.set(a, 12, r, CRANE);
                if (!(a == 4 && Math.abs(r) == 2)) deck.add(c.at(a, 12, r));
            }
        for (int r = -2; r <= 2; r += 4) for (int dy = 13; dy <= 17; dy++) c.set(4, dy, r, CRANE);
        for (int r = -2; r <= 2; r++) c.set(4, 18, r, CRANE);
        c.go(c.d.stand(c.tag + " 선회 데크", deck), c.ladder(2, 0, c.f.oy() + 13));
        // the counter-jib back over the way you came, its weights
        for (int a = -8; a <= 1; a++) c.set(a, 12, 0, "yellow_terracotta");
        for (int a = -8; a <= -6; a++) for (int r = -1; r <= 1; r++) for (int dy = 9; dy <= 11; dy++) c.set(a, dy, r, "gray_concrete");
        // the jib: a lattice under each walkway run, nothing under the gaps
        int[][] runs = {{7, 11}, {13, 15}, {26, 28}};
        int k = 0;
        for (int[] q : runs) {
            Course.Stand s = run(c, "지브 " + (++k), q[0], q[1], 12, 0, "iron_trapdoor[facing=north,half=top,open=false]");
            for (int a = q[0]; a <= q[1]; a++) for (int r = -1; r <= 1; r += 2) c.set(a, 11, r, a % 2 == 0 ? CRANE : "yellow_terracotta");
            if (k < 3) c.go(s);
            else {
                List<Cell> shape = List.of(c.offset(0, 0, 0), c.offset(1, 0, 0), c.offset(0, 0, 1), c.offset(1, 0, 1), c.offset(0, 0, -1), c.offset(1, 0, -1));
                Gadget.Mover m = c.d.gadget(new Gadget.Mover(c.gadgetId("trolley"), c.at(16, 12, 0), shape, List.of(new Cell(0, 0, 0), c.offset(8, 0, 0)),
                        "iron_block", 5, 30));
                c.ride(s, m.id());
            }
        }
        // the hook hanging from the trolley's rest
        for (int dy = 4; dy <= 10; dy++) c.set(20, dy, 2, "iron_chain[axis=y]");
        c.set(20, 3, 2, "iron_block");
        return c.exit(30, 12);
    };

    /** 헬기장: over the outdoor units to the helipad on the tallest roof. Returns the pad's stand (the finish). */
    static Course.Stand heli(Segments.Ctx c) {
        // the tower under it all
        for (int a = 0; a <= 22; a++)
            for (int r = -7; r <= 7; r++) {
                boolean wall = a == 0 || a == 22 || Math.abs(r) == 7;
                if (!wall) continue;
                Cell t = c.at(a, -1, r);
                for (int y = 65; y <= t.y(); y++) {
                    boolean corner = (a == 0 || a == 22) && Math.abs(r) == 7;
                    c.d.b.set(t.x(), y, t.z(), corner || y % 4 == 1 ? "white_concrete" : "light_blue_stained_glass");
                }
            }
        for (int a = 0; a <= 22; a++) for (int r = -7; r <= 7; r++) c.set(a, 0, r, "smooth_stone");
        c.go(c.pad("실외기 1", 2, -2, 3, -1, 1, "light_gray_concrete"));
        c.go(c.pad("실외기 2", 6, 0, 7, 1, 2, "light_gray_concrete"));
        c.go(c.pad("실외기 3", 10, -2, 11, -1, 3, "light_gray_concrete"));
        for (int[] q : new int[][]{{2, -2}, {6, 0}, {10, -2}}) {
            for (int dy = 1; dy < (q[0] == 2 ? 1 : q[0] == 6 ? 2 : 3); dy++) for (int a = q[0]; a <= q[0] + 1; a++) for (int r = q[1]; r <= q[1] + 1; r++) c.set(a, dy, r, "iron_block");
        }
        // the pad: raised on its frame, yellow ring, the H
        List<Cell> pad = new ArrayList<>();
        for (int a = 13; a <= 21; a++)
            for (int r = -4; r <= 4; r++) {
                int da = a - 17;
                double dist = Math.hypot(da, r);
                boolean h = (Math.abs(r) == 2 && Math.abs(da) <= 2) || (r == 0 || Math.abs(r) == 1) && da == 0 && Math.abs(r) <= 2;
                String block = h ? "white_concrete" : dist >= 3.5 && dist < 4.6 ? "yellow_concrete" : "green_concrete";
                c.set(a, 4, r, block);
                for (int dy = 1; dy <= 3; dy++) if ((a == 13 || a == 21) && Math.abs(r) == 4) c.set(a, dy, r, BEAM);
                pad.add(c.at(a, 4, r));
            }
        for (int a = 13; a <= 21; a += 8) for (int r = -4; r <= 4; r += 8) c.set(a, 5, r, "redstone_lamp[lit=true]");
        pad.removeIf(p -> !(c.d.b.get(p.x(), p.y() + 1, p.z()) == null));
        // a windsock on the roof's corner
        Cell w = c.at(21, 1, 6);
        Kit.post(c.d.b, w.x(), w.z(), w.y(), w.y() + 3, "iron_bars[north=false,south=false,east=false,west=false,waterlogged=false]");
        Cell s = c.at(21, 4, 5);
        c.d.b.set(s.x(), s.y(), s.z(), "orange_wool");
        return c.d.stand(c.tag + " 헬기장", pad);
    }

    // ------------------------------------------------------------------------------------------

    /** Draws the second half from the first crane's jib tip (its stand reached; frame `f0` heading on), to the finish. */
    static void build(Draft d, Random rnd, Frame f0) {
        Blocks b = d.b;
        Trail t = new Trail(d, THEME, f0, "현장");
        t.avoid(-36, -40, 44, 38, 64, 118, "첫 현장");
        t.piece(PUMP, 29, 5, -12, "펌프카 붐");
        t.checkpoint();
        t.piece("plank");
        t.checkpoint();
        t.piece("pillars");
        t.checkpoint();
        t.piece("transfer");
        t.checkpoint();
        t.piece(FRAMES, 29, 6, -6, "2동 골조");
        t.checkpoint();
        t.turn(1);
        t.piece("transfer");
        t.checkpoint();
        t.piece("gate");
        t.checkpoint();
        t.piece("fading");
        t.piece("ceiling");
        t.checkpoint();
        t.piece("descent");
        t.checkpoint();
        t.turn(1);
        t.piece(RACK, 33, 4, 2, "배관 랙");
        t.checkpoint();
        t.piece("lift");
        t.checkpoint();
        t.piece("gate");
        t.checkpoint();
        t.piece("pipes");
        t.piece("zigzag");
        t.checkpoint();
        t.piece("sidestep");
        t.piece("long");
        t.checkpoint();
        t.piece("ferry");
        t.checkpoint();
        t.piece("slime");
        t.turn(-1);
        t.piece("fadestairs");
        t.checkpoint();
        t.piece("upthrow");
        t.checkpoint();
        t.piece("spiral");
        t.checkpoint();
        t.piece("neo");
        t.checkpoint();
        t.turn(-1);
        t.piece("ferry");
        t.checkpoint();
        t.piece(CRANE2, 33, 2, 12, "2호 크레인");
        t.checkpoint();
        t.piece("checker");
        t.checkpoint();
        t.piece("hops");
        t.piece("descent");
        t.checkpoint();
        t.piece("steps");
        t.piece("around");
        t.checkpoint();
        t.piece("pipes");
        t.checkpoint();
        t.piece("launch");
        t.checkpoint();
        Frame hf = t.f;
        d.go(heliPiece(t));
        Cell mid = hf.at(17, 4, 0);
        d.finish(mid.x(), mid.z(), hf.yaw());
        ground(d, b, rnd);
    }

    /** The helipad piece at the trail's end (its own footprint checked like any other). */
    private static Course.Stand heliPiece(Trail t) {
        Course.Stand[] out = new Course.Stand[1];
        Frame start = t.f;
        t.piece(c -> {
            out[0] = heli(c);
            return new Segments.Out(out[0], c.f.move(22, 4, 0));
        }, 23, 7, 4, "헬기장");
        t.f = start;
        return out[0];
    }

    /** The rest of the site under the second half: ground, hoarding round it, posts under the pieces' last pads, cones. */
    private static void ground(Draft d, Blocks b, Random r) {
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Course.Step s : d.route())
            for (Cell k : s.to().cells()) {
                box[0] = Math.min(box[0], k.x());
                box[1] = Math.min(box[1], k.z());
                box[2] = Math.max(box[2], k.x());
                box[3] = Math.max(box[3], k.z());
            }
        int x1 = Math.min(-36, box[0] - 12), z1 = Math.min(-40, box[1] - 12), x2 = 44, z2 = 38;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                if (b.get(x, 64, z) != null) continue;
                b.set(x, 63, z, "dirt");
                double n = Math.sin(x * 0.21) * Math.cos(z * 0.17) + r.nextDouble() * 0.7;
                b.set(x, 64, z, n > 0.9 ? "gravel" : n > 0.3 ? "coarse_dirt" : n > -0.2 ? "packed_mud" : "dirt");
            }
        for (int x = x1; x <= x2; x++) hoard(b, x, z1);
        for (int z = z1; z <= z2; z++) hoard(b, x1, z);
        for (int x = x1; x <= -36; x++) hoard(b, x, z2);
        for (int z = z1; z <= -40; z++) hoard(b, x2, z);
        // the trail's last pads on posts (their lamp under the middle)
        for (Course.Step s : d.route()) {
            if (!s.to().name().endsWith(" 끝") || !s.to().name().startsWith("현장")) continue;
            Cell m = s.to().cells().get(4);
            for (int y = 65; y < m.y() - 1; y++) b.add(m.x(), y, m.z(), POST);
        }
        for (int k = 0; k < 40; k++) {
            int x = x1 + 3 + r.nextInt(x2 - x1 - 6), z = z1 + 3 + r.nextInt(z2 - z1 - 6);
            if (b.get(x, 65, z) != null || b.get(x, 66, z) != null) continue;
            if (x > -36 && z > -40) continue;
            b.set(x, 65, z, "orange_concrete");
            b.set(x, 66, z, "white_carpet");
        }
    }

    private static void hoard(Blocks b, int x, int z) {
        if (b.get(x, 65, z) != null) return;
        b.set(x, 65, z, "white_concrete");
        b.set(x, 66, z, Math.floorMod(x + z, 6) < 3 ? "blue_concrete" : "white_concrete");
        b.set(x, 67, z, "white_concrete");
    }
}
