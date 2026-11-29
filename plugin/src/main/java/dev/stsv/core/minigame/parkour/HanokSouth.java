package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 한옥 지붕's first half: the country south of the walled village, walked from the far end of the rice fields to the
 * village's gate tower. Rice paddy dikes, a stone bridge by a water mill, the lower market's roofs, a bamboo grove, a
 * bell pavilion, a mountain path of rock ledges, a rope bridge over the gorge, the hermitage, then the fortress wall
 * that runs up to the gate. Pieces in the {@link Segments} way (a frame each, a pad at each end), on the ground (the
 * ground's top block at 64; the trail's height 66 = feet at 67, just above a fall). Pure.
 */
final class HanokSouth {

    static final Segments.Theme THEME = new Segments.Theme("hanok", "한옥", "spruce_planks", "stripped_spruce_log[axis=y]", "stone_bricks",
            "white_wool", "red_terracotta", "stone_bricks", "azure_bluet", 6000);
    static final int Y = 66;
    static final String TILE = CourseHanok.TILE, RIDGE = CourseHanok.RIDGE;

    private HanokSouth() {}

    /** A block column from the ground (65) up to dy - 1, then `top` at dy: something to stand on that stands on the ground. */
    static Course.Stand column(Segments.Ctx c, String name, int f1, int r1, int f2, int r2, int dy, String top, String body) {
        List<Cell> cells = new ArrayList<>();
        for (int a = Math.min(f1, f2); a <= Math.max(f1, f2); a++)
            for (int r = Math.min(r1, r2); r <= Math.max(r1, r2); r++) {
                Cell t = c.at(a, dy, r);
                for (int y = 65; y < t.y(); y++) c.d.b.set(t.x(), y, t.z(), body);
                c.d.b.set(t.x(), t.y(), t.z(), top);
                cells.add(t);
            }
        return c.d.stand(c.tag + " " + name, cells);
    }

    /** The world rectangle of (f1, r1)..(f2, r2): {x1, z1, x2, z2}. */
    static int[] rect(Segments.Ctx c, int f1, int r1, int f2, int r2) {
        Cell a = c.at(f1, 0, r1), b = c.at(f2, 0, r2);
        return new int[]{Math.min(a.x(), b.x()), Math.min(a.z(), b.z()), Math.max(a.x(), b.x()), Math.max(a.z(), b.z())};
    }

    /** The last pad on a stone footing down to the ground. */
    static Segments.Out exit(Segments.Ctx c, int f1, int dy) {
        Segments.Out o = c.exit(f1, dy);
        for (Cell k : o.exit().cells()) for (int y = 65; y < k.y(); y++) c.d.b.add(k.x(), y, k.z(), "stone_bricks");
        return o;
    }

    // ------------------------------------------------------------------------------------------
    // The pieces
    // ------------------------------------------------------------------------------------------

    /** 논두렁: water fields, the dikes between them in short grassy runs, a scarecrow. */
    static final Segments.Builder PADDIES = c -> {
        int[] w = rect(c, 0, -7, 21, 7);
        for (int x = w[0]; x <= w[2]; x++)
            for (int z = w[1]; z <= w[3]; z++) {
                c.d.b.set(x, 64, z, "mud");
                c.d.b.set(x, 65, z, "water[level=0]");
                if (((x * 7 + z * 13) & 7) == 0) c.d.b.set(x, 66, z, "lily_pad");
            }
        c.d.kill(new Box(w[0], 64, w[1], w[2] + 1, 66.5, w[3] + 1));
        int[][] dikes = {{2, -4}, {6, -2}, {10, 0}, {14, 2}, {18, 0}};
        for (int[] q : dikes) c.go(column(c, "논두렁 " + q[0], q[0], q[1], q[0] + 2, q[1] + 1, 0, "grass_block[snowy=false]", "dirt"));
        Cell s = c.at(12, 1, -5);
        Kit.post(c.d.b, s.x(), s.z(), 65, 67, "spruce_fence");
        c.d.b.set(s.x(), 68, s.z(), "hay_block[axis=y]");
        c.d.b.set(s.x(), 69, s.z(), "carved_pumpkin[facing=" + c.side(-1) + "]");
        return exit(c, 22, 0);
    };

    /** 물레방아 다리: a stream, the stone bridge's broken arch over it, the mill wheel turning beside. */
    static final Segments.Builder BRIDGE = c -> {
        int[] w = rect(c, 0, -8, 11, 8);
        for (int x = w[0]; x <= w[2]; x++)
            for (int z = w[1]; z <= w[3]; z++) {
                c.d.b.set(x, 63, z, "gravel");
                c.d.b.set(x, 64, z, "water[level=0]");
                c.d.b.set(x, 65, z, "water[level=0]");
            }
        c.d.kill(new Box(w[0], 63, w[1], w[2] + 1, 66.5, w[3] + 1));
        c.go(column(c, "다리 1", 2, -1, 3, 1, 1, "stone_brick_slab[type=double]", "stone_bricks"));
        c.go(column(c, "다리 2", 5, -1, 6, 1, 2, "mossy_stone_bricks", "stone_bricks"));
        c.go(column(c, "다리 3", 9, -1, 10, 1, 1, "stone_bricks", "stone_bricks"));
        // the mill: a wheel of planks on its axle at the side of the stream
        Cell hub = c.at(6, 2, 6);
        for (int k = 0; k < 12; k++) {
            double a = Math.PI * 2 * k / 12;
            Cell p = c.at(6 + (int) Math.round(Math.cos(a) * 3), 2 + (int) Math.round(Math.sin(a) * 3), 6);
            c.d.b.set(p.x(), p.y(), p.z(), "stripped_spruce_wood[axis=y]");
        }
        c.d.b.set(hub.x(), hub.y(), hub.z(), "spruce_log[axis=y]");
        int[] m = rect(c, 3, 8, 9, 12);
        for (int x = m[0]; x <= m[2]; x++) for (int z = m[1]; z <= m[3]; z++) for (int y = 65; y <= 69; y++)
            if (x == m[0] || x == m[2] || z == m[1] || z == m[3]) c.d.b.set(x, y, z, y == 69 ? "stripped_spruce_log[axis=y]" : "packed_mud");
        Kit.hipRoof(c.d.b, m[0] - 1, m[1] - 1, m[2] + 1, m[3] + 1, c.f.oy() + 4, TILE, RIDGE, true);
        return exit(c, 12, 0);
    };

    /** 아랫장터: three shops in a row, hop roof to roof up their barrel stacks. */
    static final Segments.Builder SHOPS = c -> {
        c.go(column(c, "통", 1, -1, 2, 0, 1, "barrel[facing=up]", "barrel[facing=up]"));
        c.go(column(c, "짐", 3, -1, 4, 0, 2, "hay_block[axis=y]", "hay_block[axis=y]"));
        Random r = new Random(c.f.ox() * 31L + c.f.oz());
        String[] awn = {"red_wool", "blue_wool", "yellow_wool"};
        for (int k = 0; k < 3; k++) {
            int[] body = rect(c, 6 + 8 * k, -2, 10 + 8 * k, 2), roof = rect(c, 5 + 8 * k, -3, 11 + 8 * k, 3);
            int beam = Kit.hanokBody(c.d.b, r, body[0], body[1], body[2], body[3], c.f.oy() - 1, 2);
            List<Cell> top = Kit.hipRoof(c.d.b, roof[0], roof[1], roof[2], roof[3], beam + 1, TILE, RIDGE, true);
            c.go(c.d.stand(c.tag + " 가게 " + (k + 1), top));
            // an awning and goods out front
            Cell a = c.at(8 + 8 * k, -1, -4);
            c.d.b.set(a.x(), 67, a.z(), awn[k]);
            c.d.b.set(a.x(), 65, a.z(), "barrel[facing=up]");
        }
        return exit(c, 30, 2);
    };

    /** 대나무 숲: bamboo poles to hop along, the grove standing thick to both sides, lanterns on strings. */
    static final Segments.Builder BAMBOO = c -> {
        int[][] poles = {{2, 0, 1}, {4, 1, 2}, {6, -1, 2}, {8, 0, 3}, {10, 2, 3}, {12, 0, 4}, {14, -2, 4}, {16, 0, 4}, {18, 2, 5}, {20, 0, 5}, {22, -2, 4}, {24, 0, 4}};
        for (int[] q : poles) c.go(column(c, "대나무 " + q[0], q[0], q[1], q[0], q[1], q[2], "bamboo_block[axis=y]", "bamboo_block[axis=y]"));
        Random r = new Random(c.f.ox() + c.f.oz() * 7L);
        for (int a = 0; a <= 26; a++)
            for (int rr = -7; rr <= 7; rr++) {
                if (Math.abs(rr) < 4) continue;
                if (r.nextInt(3) != 0) continue;
                Cell g = c.at(a, -1, rr);
                int h = 6 + r.nextInt(6);
                for (int y = 65; y < 65 + h; y++) c.d.b.add(g.x(), y, g.z(), "bamboo[age=1,leaves=" + (y > 65 + h - 3 ? "large" : "none") + ",stage=0]");
            }
        int[] w = rect(c, 0, -7, 26, 7);
        for (int x = w[0]; x <= w[2]; x++) for (int z = w[1]; z <= w[3]; z++) c.d.b.set(x, 64, z, (x + z) % 3 == 0 ? "podzol[snowy=false]" : "moss_block");
        for (int a = 3; a <= 21; a += 6) {
            Cell l = c.at(a, 7, 3);
            c.d.b.set(l.x(), l.y(), l.z(), "lantern[hanging=true]");
            c.d.b.set(l.x(), l.y() + 1, l.z(), "iron_chain[axis=y]");
        }
        return exit(c, 27, 4);
    };

    /** 종각: a terrace, the bell pavilion's low eaves, its bell; over the roof and down the far side. */
    static final Segments.Builder BELL = c -> {
        c.go(column(c, "돌계단", 1, -1, 2, 1, 1, "stone_bricks", "stone_bricks"));
        Course.Stand terrace = column(c, "종각 마당", 3, -4, 11, 4, 2, "smooth_stone", "stone_bricks");
        c.go(terrace);
        c.go(column(c, "석등", 3, 4, 3, 4, 3, "stone_brick_slab[type=double]", "stone_bricks"));
        c.go(column(c, "북 받침", 3, 3, 3, 3, 4, "barrel[facing=up]", "stone_bricks"));
        for (int[] q : new int[][]{{5, -2}, {5, 2}, {9, -2}, {9, 2}}) for (int dy = 3; dy <= 4; dy++) c.set(q[0], dy, q[1], "stripped_spruce_log[axis=y]");
        int[] roof = rect(c, 4, -3, 10, 3);
        List<Cell> top = Kit.hipRoof(c.d.b, roof[0], roof[1], roof[2], roof[3], c.f.oy() + 5, TILE, RIDGE, true);
        Cell bell = c.at(7, 4, 0);
        c.d.b.set(bell.x(), bell.y(), bell.z(), "bell[attachment=ceiling,facing=north]");
        c.go(c.d.stand(c.tag + " 종각 지붕", top));
        return exit(c, 13, 3);
    };

    /** 산길: rock ledges up the mountainside, pines leaning out of the cliff beside them. */
    static final Segments.Builder LEDGES = c -> {
        int[][] ledges = {{2, -1, 1}, {5, 0, 2}, {8, -1, 3}, {11, 1, 4}, {14, 0, 5}, {17, -1, 6}, {20, 0, 7}};
        String[] rock = {"andesite", "granite", "stone", "tuff"};
        int k = 0;
        for (int[] q : ledges) c.go(column(c, "바위 " + q[0], q[0], q[1], q[0] + 1, q[1] + 1, q[2], "mossy_cobblestone", rock[k++ % rock.length]));
        // the cliff on the right, rising with the path
        Random r = new Random(c.f.ox() * 3L + c.f.oz());
        for (int a = 0; a <= 25; a++)
            for (int rr = 4; rr <= 9; rr++) {
                int h = 2 + a / 3 + (9 - rr) + r.nextInt(2);
                Cell g = c.at(a, 0, rr);
                for (int y = 65; y < Y + h - 1; y++) c.d.b.add(g.x(), y, g.z(), y > Y + h - 3 ? "moss_block" : rock[(a + rr + y) % rock.length]);
            }
        Cell p = c.at(10, 0, 8);
        Kit.pine(c.d.b, r, p.x(), c.f.oy() + 2 + 10 / 3 + 1, p.z(), 6);
        return exit(c, 23, 7);
    };

    /** 구름다리: a rope bridge over the gorge, planks missing, posts and ropes either side. */
    static final Segments.Builder ROPE = c -> {
        int[][] runs = {{1, 4}, {6, 8}, {10, 13}, {15, 17}, {19, 21}, {23, 25}};
        for (int[] q : runs) {
            List<Cell> cells = new ArrayList<>();
            for (int a = q[0]; a <= q[1]; a++) {
                c.set(a, 0, 0, "spruce_slab[type=top]");
                cells.add(c.at(a, 0, 0));
            }
            c.go(c.d.stand(c.tag + " 다리 " + q[0], cells));
        }
        for (int a = 0; a <= 27; a += 3) for (int rr = -1; rr <= 1; rr += 2) c.set(a, 1, rr, "spruce_fence");
        for (int a = 0; a <= 27; a++) for (int rr = -1; rr <= 1; rr += 2) if (a % 3 != 0) c.set(a, 1, rr, "iron_chain[axis=" + (c.f.dir() % 2 == 0 ? "x" : "z") + "]");
        return exit(c, 27, 0);
    };

    /** 암자: the hermitage on its rock: up its stone steps, over its gabled roof, down to the stone pagoda. */
    static final Segments.Builder HERMITAGE = c -> {
        Random r = new Random(c.f.oz());
        int[] base = rect(c, 1, -5, 15, 5);
        for (int x = base[0]; x <= base[2]; x++) for (int z = base[1]; z <= base[3]; z++) for (int y = 65; y < c.f.oy(); y++)
            c.d.b.set(x, y, z, (x + z + y) % 4 == 0 ? "mossy_cobblestone" : "stone");
        int[] floor = rect(c, 1, -5, 15, 5);
        List<Cell> yard = new ArrayList<>();
        for (int x = floor[0]; x <= floor[2]; x++) for (int z = floor[1]; z <= floor[3]; z++) {
            c.d.b.set(x, c.f.oy(), z, "gravel");
            yard.add(new Cell(x, c.f.oy(), z));
        }
        int[] body = rect(c, 5, -3, 11, 3);
        int beam = Kit.hanokBody(c.d.b, r, body[0], body[1], body[2], body[3], c.f.oy(), 2);
        boolean alongX = c.f.dir() % 2 == 0;
        List<Cell> roof = Kit.gableRoof(c.d.b, body[0] - 1, body[1] - 1, body[2] + 1, body[3] + 1, beam + 1, alongX, TILE, RIDGE, "spruce_planks");
        // the yard up to the eaves: a stone lantern and a woodpile to climb
        List<Cell> free = new ArrayList<>();
        for (Cell k : yard) if (!c.d.b.has(k.x(), k.y() + 1, k.z())) free.add(k);
        c.go(c.d.stand(c.tag + " 암자 마당", free));
        c.go(column(c, "장작 1", 1, 5, 1, 6, 1, "spruce_log[axis=y]", "spruce_log[axis=y]"));
        c.go(column(c, "장작 2", 3, 5, 3, 6, 2, "spruce_log[axis=y]", "spruce_log[axis=y]"));
        c.go(column(c, "장작 3", 5, 5, 5, 5, 3, "spruce_log[axis=y]", "spruce_log[axis=y]"));
        c.go(c.d.stand(c.tag + " 암자 지붕", roof));
        Cell t = c.at(16, 1, 0);
        for (int k = 0; k < 3; k++) c.d.b.set(t.x(), t.y() + k, t.z(), "chiseled_stone_bricks");
        Course.Stand pag = c.pillar("석탑", 16, 4, 0, "stone_brick_slab[type=double]", 0);
        c.go(pag);
        return exit(c, 19, 2);
    };


    /** 장독대 언덕: stone terraces stepping up a slope, crowded with jars to weave between. */
    static final Segments.Builder JARS = c -> {
        int[][] t = {{1, -2, 1}, {5, 0, 2}, {9, -2, 3}, {13, 0, 4}};
        int k = 0;
        for (int[] q : t) {
            Course.Stand s = column(c, "장독대 " + (++k), q[0], q[1], q[0] + 2, q[1] + 2, q[2], "smooth_stone", "stone_bricks");
            List<Cell> free = new ArrayList<>();
            for (Cell x : s.cells()) {
                int h = Math.floorMod(x.x() * 5 + x.z() * 3, 5);
                if (h == 0) c.d.b.set(x.x(), x.y() + 1, x.z(), "decorated_pot[facing=north]");
                else free.add(x);
            }
            c.go(c.d.stand(s.name(), free));
        }
        return exit(c, 17, 4);
    };

    /** 초가 마을: three thatched cottages in a row, run over their round straw roofs. */
    static final Segments.Builder THATCH = c -> {
        c.go(column(c, "볏가리", 1, -1, 2, 0, 1, "hay_block[axis=y]", "hay_block[axis=y]"));
        for (int k = 0; k < 3; k++) {
            int f0 = 4 + 9 * k;
            int[] body = rect(c, f0 + 1, -2, f0 + 6, 2);
            for (int x = body[0]; x <= body[2]; x++) for (int z = body[1]; z <= body[3]; z++) for (int y = 65; y <= c.f.oy() + (k % 2); y++)
                if (x == body[0] || x == body[2] || z == body[1] || z == body[3]) c.d.b.set(x, y, z, (x + z) % 3 == 0 ? "stripped_oak_log[axis=y]" : "packed_mud");
            List<Cell> top = new ArrayList<>();
            for (int lv = 0; lv < 3; lv++) {
                int[] rr = rect(c, f0 + lv, -3 + lv, f0 + 7 - lv, 3 - lv);
                int y = c.f.oy() + 1 + (k % 2) + lv;
                for (int x = rr[0]; x <= rr[2]; x++) for (int z = rr[1]; z <= rr[3]; z++) {
                    boolean corner = (x == rr[0] || x == rr[2]) && (z == rr[1] || z == rr[3]);
                    if (corner && lv < 2) continue;
                    c.d.b.set(x, y, z, "hay_block[axis=y]");
                    top.add(new Cell(x, y, z));
                }
            }
            c.go(c.d.stand(c.tag + " 초가 " + (k + 1), Kit.tops(c.d.b, top)));
        }
        return exit(c, 31, 1);
    };

    // ------------------------------------------------------------------------------------------

    /**
     * Draws the south country from its start to the fortress wall and up the wall to the gate tower's deck, whose
     * stand it is handed (the route then goes on from the deck). Returns nothing: the route stands on the deck.
     */
    static void build(Draft d, Random r, Course.Stand deck) {
        Blocks b = d.b;
        // the ground south of the village wall
        for (int x = -30; x <= 225; x++)
            for (int z = 97; z <= 532; z++) {
                b.set(x, 63, z, "dirt");
                double n = Math.sin(x * 0.13) + Math.cos(z * 0.11) + r.nextDouble() * 0.7;
                b.set(x, 64, z, n > 1.5 ? "moss_block" : n < -1.4 ? "coarse_dirt" : "grass_block[snowy=false]");
            }
        // the start: a ferry landing at the far end of the fields
        Frame f0 = new Frame(190, Y, 520, 3);
        List<Cell> landing = new ArrayList<>();
        for (int a = -5; a <= -1; a++) for (int rr = -2; rr <= 2; rr++) {
            Cell k = f0.at(a, 0, rr);
            for (int y = 65; y < Y; y++) b.set(k.x(), y, k.z(), "stone_bricks");
            b.set(k.x(), Y, k.z(), "spruce_planks");
            landing.add(k);
        }
        for (int rr = -2; rr <= 2; rr += 4) {
            Cell k = f0.at(-5, 1, rr);
            Kit.lanternPost(b, k.x(), k.y(), k.z(), 3, "north");
        }
        Course.Stand start = d.stand("나루터", landing);
        Cell sc = f0.at(-3, 0, 0);
        d.label(sc.x() + 0.5, Y + 4.2, sc.z() + 0.5, 0, "<#ffd36b><b>한옥 지붕</b>", 1.6f);
        d.start(start, sc.x(), sc.z(), f0.yaw());

        Trail t = new Trail(d, THEME, f0, "남");
        t.avoid(-8, -8, 120, 98, 40, 120, "마을");
        t.avoid(-2, 85, 12, 150, 40, 120, "성곽");
        t.piece(PADDIES, 26, 8, 2, "논두렁");
        t.checkpoint();
        t.piece("wall");
        t.checkpoint();
        t.piece("ceiling");
        t.piece("steps");
        t.piece(BRIDGE, 15, 8, 3, "물레방아 다리");
        t.checkpoint();
        t.piece("hops");
        t.checkpoint();
        t.piece("around");
        t.piece(JARS, 21, 3, 6, "장독대 언덕");
        t.checkpoint();
        t.piece("zigzag");
        t.piece(SHOPS, 33, 4, 8, "아랫장터");
        t.checkpoint();
        t.turn(-1);
        t.piece("ladder");
        t.checkpoint();
        t.piece(THATCH, 34, 4, 5, "초가 마을");
        t.checkpoint();
        t.piece(BAMBOO, 30, 7, 6, "대나무 숲");
        t.checkpoint();
        t.piece("descent");
        t.piece("zigzag");
        t.checkpoint();
        t.turn(1);
        t.piece(BELL, 16, 5, 9, "종각");
        t.checkpoint();
        t.piece("around");
        t.piece(LEDGES, 26, 9, 8, "산길");
        t.checkpoint();
        t.piece("pillars");
        t.piece(ROPE, 30, 2, 2, "구름다리");
        t.checkpoint();
        t.piece("plank");
        t.piece(HERMITAGE, 22, 6, 9, "암자");
        t.checkpoint();
        t.turn(-1);
        t.piece("descent");
        t.checkpoint();
        // the library pieces' pads stand on stone feet down to the ground (not hanging in the air as in the sky)
        for (Course.Step st : d.route())
            if (!st.to().name().contains("다리")) for (Cell k : st.to().cells()) if (k.z() > 98) for (int y = 65; y < k.y(); y++) b.add(k.x(), y, k.z(), "stone_bricks");
        // stepping stones to the foot of the fortress wall, then the wall itself up to the gate tower
        int h = Math.max(72, t.f.oy());
        Course.Stand foot = fortress(d, b, h);
        t.stones(new Cell(8, h, 143), "mossy_stone_bricks", "stone_bricks");
        d.go(foot);
        d.checkpoint(5, 143, 180);
        wallWalk(d, b, deck, h);
        scenery(b, r);
    }

    /** Trees, rocks, haystacks and flowers over the open country, well away from anything of the course. */
    private static void scenery(Blocks b, Random r) {
        java.util.Set<Long> used = new java.util.HashSet<>();
        b.forEach((x, y, z, data) -> {
            if (y >= 65 && z > 96) used.add(((long) x << 32) ^ (z & 0xffffffffL));
        });
        int[] box = {-30, 97, 225, 532};
        for (int k = 0; k < 900; k++) {
            int x = box[0] + r.nextInt(box[2] - box[0] + 1), z = box[1] + 4 + r.nextInt(box[3] - box[1] - 3);
            boolean clear = true;
            for (int dx = -7; dx <= 7 && clear; dx++) for (int dz = -7; dz <= 7 && clear; dz++) if (used.contains(((long) (x + dx) << 32) ^ ((z + dz) & 0xffffffffL))) clear = false;
            if (!clear) continue;
            int kind = r.nextInt(10);
            if (kind < 4) Kit.pine(b, r, x, 65, z, 6 + r.nextInt(4));
            else if (kind < 6) Kit.roundTree(b, r, x, 65, z, 4, 3, kind == 4 ? "cherry_log" : "oak_log", Kit.leaves(kind == 4 ? "cherry" : "oak"));
            else if (kind < 7) {
                b.set(x, 65, z, "hay_block[axis=y]");
                b.set(x, 66, z, "hay_block[axis=y]");
            } else if (kind < 8) Kit.stoneLantern(b, x, 65, z);
            else for (int q = 0; q < 6; q++) b.add(x + r.nextInt(5) - 2, 65, z + r.nextInt(5) - 2, q % 2 == 0 ? "poppy" : "short_grass");
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) used.add(((long) (x + dx) << 32) ^ ((z + dz) & 0xffffffffL));
        }
    }

    /** The fortress wall's southern tower (its stand: the tower's top at h), x 2..8, z 140..146. */
    private static Course.Stand fortress(Draft d, Blocks b, int h) {
        for (int x = 2; x <= 8; x++) for (int z = 140; z <= 146; z++) for (int y = 65; y <= h; y++) {
            boolean edge = x == 2 || x == 8 || z == 140 || z == 146;
            b.set(x, y, z, edge ? (y % 5 == 0 ? "chiseled_stone_bricks" : "stone_bricks") : y == h ? "smooth_stone" : "cobblestone");
        }
        List<Cell> top = new ArrayList<>();
        for (int x = 3; x <= 8; x++) for (int z = 141; z <= 145; z++) {
            b.set(x, h, z, "smooth_stone");
            top.add(new Cell(x, h, z));
        }
        for (int x = 2; x <= 8; x++) for (int z = 140; z <= 146; z++) if ((x == 2 || z == 140 || z == 146) && (x + z) % 2 == 0) b.set(x, h + 1, z, "stone_brick_slab[type=bottom]");
        Kit.hipRoof(b, 1, 139, 9, 147, h + 6, TILE, RIDGE, true);
        for (int[] q : new int[][]{{2, 140}, {8, 140}, {2, 146}, {8, 146}}) Kit.post(b, q[0], q[1], h + 1, h + 5, "stripped_spruce_log[axis=y]");
        top.removeIf(k -> k.x() == 8 && (k.z() == 140 || k.z() == 146));
        return d.stand("남문루", top);
    }

    /**
     * 성곽 길: the wall from the southern tower (top at h) north to the village: its walk with breaches to jump, up a
     * ladder onto the watch tower, down again stretch by stretch to the gate tower's deck (the old start).
     */
    private static void wallWalk(Draft d, Blocks b, Course.Stand deck, int h) {
        int s1 = h - 2, s2 = h - 4;
        wallRun(d, b, 139, 134, s1);
        wallRun(d, b, 131, 128, s2);
        int step = s2 + 1, top = step + 3;
        for (int x = 1; x <= 9; x++) for (int z = 116; z <= 124; z++) for (int y = 65; y <= top; y++) {
            boolean edge = x == 1 || x == 9 || z == 116 || z == 124;
            if (edge || y == top) b.set(x, y, z, y == top ? "smooth_stone" : y % 4 == 0 ? "chiseled_stone_bricks" : "stone_bricks");
        }
        List<Cell> deckTop = new ArrayList<>();
        for (int x = 1; x <= 9; x++) for (int z = 116; z <= 124; z++) deckTop.add(new Cell(x, top, z));
        for (int y = step + 1; y <= top; y++) b.set(5, y, 125, "ladder[facing=south]");
        for (int x = 1; x <= 9; x += 8) for (int z = 116; z <= 124; z += 8) Kit.post(b, x, z, top + 1, top + 4, "stripped_spruce_log[axis=y]");
        Kit.hipRoof(b, 0, 115, 10, 125, top + 5, TILE, RIDGE, true);
        deckTop.removeIf(k -> (k.x() == 1 || k.x() == 9) && (k.z() == 116 || k.z() == 124));
        for (int y = 65; y <= step; y++) b.set(5, y, 126, "stone_bricks");
        d.go(d.stand("망루 발판", List.of(new Cell(5, step, 126))));
        d.go(d.stand("망루 위", deckTop), new double[]{5.5, 125.5}, new double[]{5.5, top + 1.1, 124.75});
        d.checkpoint(5, 120, 180);
        int s3 = top - (top - 70) / 3, s4 = top - 2 * (top - 70) / 3;
        wallRun(d, b, 113, 107, s3);
        wallRun(d, b, 104, 100, s4);
        wallRun(d, b, 97, 88, 70);
        d.go(deck);
    }

    /** One stretch of the wall walk from z1 down to z2 (z1 > z2), its top at y (the walk 3 wide, crenels west). */
    private static void wallRun(Draft d, Blocks b, int z1, int z2, int y) {
        List<Cell> walk = new ArrayList<>();
        for (int z = z2; z <= z1; z++) {
            for (int x = 3; x <= 7; x++) for (int yy = 65; yy < y; yy++) b.set(x, yy, z, x == 3 || x == 7 ? "stone_bricks" : "cobblestone");
            for (int x = 4; x <= 6; x++) {
                b.set(x, y, z, "polished_andesite");
                walk.add(new Cell(x, y, z));
            }
            b.set(3, y, z, "stone_bricks");
            if (z % 2 == 0) b.set(3, y + 1, z, "stone_brick_wall[up=true]");
            b.set(7, y, z, "stone_bricks");
        }
        d.go(d.stand("성곽 " + z1, walk));
    }
}
