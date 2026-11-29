package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 보통 · 공사장 비계: a building site at golden hour, climbed from the site office over two cranes to a helipad.
 *
 * <pre>
 *   start   the site office (stacked containers) in the south-west, the crane's jib against the sky
 *   1       the yard: a pipe stack, the stacked containers, formwork panels, the girder rack               CP1
 *   2       the scaffolding: its boards (planks missing), up its ladder, back along the upper boards        CP2, CP3
 *   3       into the second floor: round a formwork wall (a neo), along its edges over the holes            CP4, CP5
 *   4       the hoist up the building's north face to the fourth floor                                       CP6
 *   5       the shutter: out along a girder to the lever, back along another before the core's door shuts  CP7
 *   6       up through the core; the fifth floor's girders round the building; formwork boxes up            CP8
 *   7       the crane's pallet ferries you across to the next roof                                           CP9
 *   8       its springboard throws you onto the crane's mast; up the mast's ladder                           CP10, CP11
 *   9       along the jib, over the trolley, to its tip 55 blocks over the site                             CP12
 *   then    {@link ScaffoldWest}: the pump boom, the second building's frame, the pipe rack, gadgets over the
 *           yard, the second crane, the helipad on the tallest roof (the finish)                     CP13..CP39
 * </pre>
 * Pure.
 */
final class CourseScaffold {

    static final String ID = "scaffold";
    static final String BEAM = "polished_deepslate", CONC = "light_gray_concrete", BOARD = "spruce_slab[type=top]";
    static final String SCAF = "scaffolding[bottom=false,distance=0,waterlogged=false]";
    static final String BARS = "iron_bars[north=false,south=false,east=false,west=false,waterlogged=false]";
    static final String CRANE = "yellow_concrete";

    private CourseScaffold() {}

    static Course build() {
        Draft d = new Draft();
        Blocks b = d.b;
        Random r = new Random(2026);
        site(b, r);
        building(b);

        // ---- start: the site office ------------------------------------------------------------------------
        container(b, -15, 24, -10, 29, 65, "blue");
        container(b, -15, 25, -11, 28, 68, "orange");
        Course.Stand office = d.pad("현장 사무소", -15, 71, 25, -11, 28, "white_concrete");
        Kit.railing(b, -15, 25, -11, 28, 72, "iron_bars", concat(row(-14, -12, 25), col(-15, 26, 27)));
        b.set(-15, 73, 28, "lantern[hanging=false]");
        d.label(-13, 74.6, 25.1, 180, "<#ffb347><b>공사장 비계</b>", 1.6f);
        d.start(office, -13, 27, 90);

        // ---- 1: the yard: a pipe stack, the stacked containers, formwork panels, the girder rack ------------
        b.fill(-19, 65, 26, -17, 71, 27, "polished_basalt[axis=x]");
        d.go(d.pad("파이프 더미", -19, 72, 26, -17, 27, "polished_basalt[axis=x]"));
        container(b, -26, 24, -22, 29, 65, "green");
        container(b, -26, 24, -22, 29, 68, "white");
        Course.Stand stack = d.pad("컨테이너 위", -26, 71, 24, -22, 29, "light_gray_concrete");
        d.go(stack);
        d.checkpoint(-24, 26, 180);
        int[][] panels = {{-24, 21, 72}, {-21, 18, 73}, {-24, 15, 72}};
        for (int[] q : panels) {
            b.fill(q[0], 65, q[1], q[0] + 1, q[2] - 1, q[1], "spruce_planks");
            d.go(d.pad("거푸집 " + q[1], q[0], q[2], q[1], q[0] + 1, q[1], "stripped_spruce_wood[axis=y]"));
        }
        int[][] rack = {{-21, -17}, {-14, -11}, {-8, -3}};
        for (int x = -21; x <= -3; x += 6) Kit.post(b, x, 12, 65, 70, "polished_deepslate_wall[up=true]");
        for (int[] q : rack) d.go(beam(d, b, 71, q[0], 12, q[1], 12, "철골 받침 " + q[0]));
        // pallets of bricks about the yard (to look at)
        pallet(d, b, -9, 22, 70);
        pallet(d, b, -6, 20, 68);
        List<Course.Stand> l1 = boards(d, b, 71, -1, 15, new int[][]{{4, 5}, {10, 11}}, "비계 1층");
        for (Course.Stand s : l1) {
            d.go(s);
            if (s == l1.getFirst()) d.checkpoint(0, 16, -90);
        }
        // the ladder up the building's corner column (14, 14) to the second level
        for (int y = 72; y <= 77; y++) b.set(14, y, 15, "ladder[facing=south]");
        List<Course.Stand> l2 = boards(d, b, 77, -1, 15, new int[][]{{8, 9}, {2, 3}}, "비계 2층");
        b.set(14, 77, 15, "ladder[facing=south]");
        List<Course.Stand> l2w = new ArrayList<>();
        for (int i = l2.size() - 1; i >= 0; i--) l2w.add(l2.get(i));
        d.go(CourseHanok.minus(d, l2w.getFirst(), List.of(new Cell(14, 77, 15))), ladder(14, 15, "south", 78));
        d.checkpoint(12, 16, 90);
        for (int i = 1; i < l2w.size(); i++) d.go(l2w.get(i));
        scaffoldFrame(b);

        // ---- 2: the second floor's edges, round the formwork wall ------------------------------------------
        Course.Stand west = d.pad("2층 서쪽", 1, 76, 1, 2, 14, "smooth_stone");
        Course.Stand north = d.pad("2층 북쪽", 3, 76, 1, 13, 2, "smooth_stone");
        for (int x = 1; x <= 3; x++) for (int y = 77; y <= 79; y++) b.set(x, y, 10, "spruce_planks");
        b.set(3, 80, 10, "spruce_planks");
        // a foothold outside the wall's end: round it in two short hops rather than one blind neo
        b.set(0, 76, 10, "spruce_planks");
        List<Cell> ws = new ArrayList<>(), wn = new ArrayList<>();
        for (Cell c : west.cells()) {
            if (c.z() > 10) ws.add(c);
            else if (c.z() < 10) wn.add(c);
        }
        d.go(d.stand("2층 서쪽 남", ws));
        d.checkpoint(2, 13, 180);
        d.go(d.stand("벽 끝 발판", List.of(new Cell(0, 76, 10))));
        d.go(d.stand("2층 서쪽 북", wn));
        List<Cell> n1 = new ArrayList<>(), n2 = new ArrayList<>();
        for (Cell c : north.cells()) {
            if (c.x() >= 6 && c.x() <= 7) b.remove(c.x(), c.y(), c.z());
            else (c.x() < 6 ? n1 : n2).add(c);
        }
        b.set(10, 77, 1, BARS);
        n2.remove(new Cell(10, 76, 1));
        d.go(d.stand("2층 북쪽 1", n1));
        d.go(d.stand("2층 북쪽 2", n2));
        d.checkpoint(12, 2, 180);

        // ---- 3: the hoist up the north face --------------------------------------------------------------
        Gadget.Mover hoist = d.gadget(new Gadget.Mover("hoist", new Cell(11, 76, -2), List.of(new Cell(0, 0, 0), new Cell(1, 0, 0), new Cell(0, 0, 1),
                new Cell(1, 0, 1)), List.of(new Cell(0, 0, 0), new Cell(0, 12, 0)), "yellow_concrete", 4, 40));
        for (int y = 65; y <= 92; y++)
            for (int x = 10; x <= 13; x++)
                for (int z = -3; z <= -1; z++) {
                    if (!(z == -3 || x == 10 || x == 13)) continue;
                    boolean post = z == -3 && (x == 10 || x == 13);
                    if (post || y % 4 == 0) b.set(x, y, z, CRANE);
                    else if (z == -3) b.set(x, y, z, "iron_bars[north=false,south=false,east=true,west=true,waterlogged=false]");
                }
        Course.Stand f4 = d.pad("4층", 8, 88, 0, 14, 14, "smooth_stone");
        List<Cell> f4cells = new ArrayList<>();
        for (Cell c : f4.cells()) if (!(c.x() >= 8 && c.x() <= 13 && c.z() >= 3 && c.z() <= 6) && !(c.x() % 7 == 0 && c.z() % 7 == 0)) f4cells.add(c);
        d.ride(d.stand("4층", f4cells), hoist.id());
        d.checkpoint(11, 10, 90);

        // ---- 4: the shutter: a girder out to the lever, another back to the core's door --------------------
        Course.Stand out = beam(d, b, 88, 1, 10, 6, 10, "보 바깥");
        b.fill(-4, 87, 3, -1, 87, 11, "gray_concrete");
        Course.Stand lever = d.pad("레버 발판", -4, 88, 3, -1, 11, "yellow_concrete");
        b.set(-4, 89, 11, "lever[face=floor,facing=north,powered=false]");
        b.set(-4, 89, 3, "redstone_lamp[lit=false]");
        Kit.post(b, -4, 7, 89, 91, "black_concrete");
        b.set(-4, 92, 7, "redstone_lamp[lit=true]");
        Course.Stand back = beam(d, b, 88, 1, 4, 4, 4, "보 안쪽");
        Course.Stand landing = d.pad("문 앞", 6, 88, 3, 7, 6, "smooth_stone");
        d.go(out);
        d.go(CourseHanok.minus(d, lever, List.of(new Cell(-4, 88, 11), new Cell(-4, 88, 3), new Cell(-4, 88, 7))));
        d.gadget(new Gadget.Gate("shutter", List.of(new Cell(8, 89, 4), new Cell(8, 90, 4), new Cell(8, 89, 5), new Cell(8, 90, 5)),
                "iron_bars[north=true,south=true,east=false,west=false,waterlogged=false]", new Box(-4, 88.5, 3, 0, 91, 12), 40, 200));
        d.go(back);
        d.go(landing);
        List<Cell> inside = new ArrayList<>();
        for (int x = 8; x <= 12; x++) for (int z = 4; z <= 5; z++) inside.add(new Cell(x, 88, z));
        d.go(d.stand("코어 안", inside));
        for (int y = 89; y <= 94; y++) b.set(12, y, 4, "ladder[facing=west]");
        List<Cell> cap = new ArrayList<>();
        for (int x = 8; x <= 13; x++) for (int z = 3; z <= 6; z++) if (!(x == 12 && z == 4)) {
            b.set(x, 94, z, "gray_concrete");
            cap.add(new Cell(x, 94, z));
        }
        d.go(d.stand("코어 위", cap), ladder(12, 4, "west", 95));
        d.checkpoint(10, 5, 180);

        // ---- 5: the fifth floor's girders round the building, formwork boxes up to the sixth --------------
        Course.Stand gS = beam(d, b, 94, 10, 8, 10, 13, "5층 보 동");
        beam(d, b, 94, 1, 14, 8, 14, "5층 보 남");
        b.remove(4, 94, 14);
        b.remove(5, 94, 14);
        List<Cell> wa = new ArrayList<>(), wb = new ArrayList<>();
        for (int x = 1; x <= 8; x++) if (x < 4) wb.add(new Cell(x, 94, 14)); else if (x > 5) wa.add(new Cell(x, 94, 14));
        beam(d, b, 94, 0, 2, 0, 12, "5층 보 서");
        b.remove(0, 94, 7);
        List<Cell> na = new ArrayList<>(), nb = new ArrayList<>();
        for (int z = 2; z <= 12; z++) if (z > 7) na.add(new Cell(0, 94, z)); else if (z < 7) nb.add(new Cell(0, 94, z));
        beam(d, b, 94, 1, 0, 9, 0, "5층 보 북");
        d.go(gS);
        d.go(d.stand("5층 보 남 1", wa));
        d.go(d.stand("5층 보 남 2", wb));
        d.go(d.stand("5층 보 서 1", na));
        d.go(d.stand("5층 보 서 2", nb));
        // formwork boxes on the north girder, each a block higher, up to the sixth floor's slab
        for (int k = 0; k < 4; k++) d.go(box(d, b, 2 + 2 * k, 95 + k, 0, "거푸집 " + (k + 1)));
        Course.Stand f6 = d.pad("6층", 10, 99, -1, 14, 3, "smooth_stone");
        d.go(f6);
        d.checkpoint(12, 1, 180);

        // ---- 6: the crane's pallet across to the next roof -------------------------------------------------
        Gadget.Mover pallet = d.gadget(new Gadget.Mover("pallet", new Cell(10, 99, -3), List.of(new Cell(0, 0, 0), new Cell(1, 0, 0), new Cell(2, 0, 0),
                new Cell(0, 0, -1), new Cell(1, 0, -1), new Cell(2, 0, -1)), List.of(new Cell(0, 0, 0), new Cell(0, 0, -11)), "spruce_planks", 6, 40));
        buildingB(b);
        for (int x = 15; x <= 16; x++) for (int z = -23; z <= -22; z++) b.set(x, 99, z, "slime_block");
        Course.Stand roofB = d.stand("옆 건물 옥상", roofCells(b, 4, 16, -27, -16, 99));
        d.ride(roofB, pallet.id());
        d.checkpoint(10, -19, 90);

        // ---- 7: the springboard, the mast -----------------------------------------------------------------
        Gadget.Launch spring = d.gadget(new Gadget.Launch("spring", new Box(15, 100, -23, 17, 101, -21), 0.9, 1.3, 0.0));
        Course.Stand mastDeck = mast(d, b);
        d.ride(mastDeck, spring.id());
        d.checkpoint(23, -22, 180);
        Course.Stand slew = d.stand("선회 데크", slewCells(b));
        d.go(slew, ladder(20, -23, "west", 119));
        d.checkpoint(23, -21, 90);

        // ---- finish: along the jib ---------------------------------------------------------------------------
        jib(d, b);
        ScaffoldWest.build(d, r, new Frame(-18, 118, -23, 2));
        d.fallDrop(20);
        return d.course(ID, "공사장 비계", "비계와 크레인을 넘어 옥상 헬기장까지", 3, 600, 8192, 66.0, 12300);
    }

    /** The two via points up a ladder at (x, z) facing `facing`: into its cell, then up against the wall behind it to topY. */
    static double[][] ladder(int x, int z, String facing, double topY) {
        double px = switch (facing) {
            case "west" -> 0.75;
            case "east" -> -0.75;
            default -> 0;
        };
        double pz = switch (facing) {
            case "north" -> 0.75;
            case "south" -> -0.75;
            default -> 0;
        };
        return new double[][]{{x + 0.5, z + 0.5}, {x + 0.5 + px, topY + 0.1, z + 0.5 + pz}};
    }

    // ------------------------------------------------------------------------------------------
    // The site
    // ------------------------------------------------------------------------------------------

    private static void site(Blocks b, Random r) {
        for (int x = -36; x <= 44; x++)
            for (int z = -40; z <= 38; z++) {
                b.set(x, 63, z, "dirt");
                double n = Math.sin(x * 0.3) * Math.cos(z * 0.25) + r.nextDouble() * 0.7;
                b.set(x, 64, z, n > 0.9 ? "gravel" : n > 0.3 ? "coarse_dirt" : n > -0.2 ? "packed_mud" : "dirt");
            }
        for (int x = -3; x <= 18; x++) for (int z = -3; z <= 18; z++) b.set(x, 64, z, "smooth_stone");
        for (int x = -36; x <= -17; x++) for (int z = 20; z <= 32; z++) b.set(x, 64, z, x % 6 == 0 && z == 26 ? "yellow_concrete" : "gray_concrete");
        for (int x = -36; x <= 44; x++) for (int z : new int[]{-40, 38}) hoard(b, x, z);
        for (int z = -40; z <= 38; z++) for (int x : new int[]{-36, 44}) if (z < 20 || z > 32 || x == 44) hoard(b, x, z);
        heap(b, r, 30, 30, 4, "sand");
        heap(b, r, 22, 33, 3, "gravel");
        heap(b, r, -26, -22, 4, "sand");
        for (int z = 6; z <= 10; z++) for (int y = 65; y <= 66; y++) b.set(-24 + (y - 65), y, z, "polished_basalt[axis=z]");
        int[][] cones = {{-18, 18}, {-16, 18}, {-14, 18}, {20, 20}, {26, 14}, {-6, 30}, {22, 2}};
        for (int[] c : cones) {
            b.set(c[0], 65, c[1], "orange_concrete");
            b.set(c[0], 66, c[1], "white_carpet");
        }
        // a cement mixer, a portable toilet
        b.fill(27, 65, -4, 30, 65, -2, "gray_concrete");
        b.fill(28, 66, -4, 29, 68, -2, "orange_concrete");
        b.set(28, 69, -3, "light_gray_concrete");
        b.set(29, 69, -3, "hopper[facing=down,enabled=true]");
        b.fill(-30, 65, 4, -30, 67, 4, "blue_concrete");
        b.set(-30, 68, 4, "white_concrete");
        // another tower going up behind: a bare core with rebar
        for (int y = 65; y <= 102; y++) for (int x = 32; x <= 37; x++) for (int z = -34; z <= -29; z++)
            if (x == 32 || x == 37 || z == -34 || z == -29) b.set(x, y, z, y % 6 == 4 ? "gray_concrete" : CONC);
        for (int x = 32; x <= 37; x += 5) for (int z = -34; z <= -29; z += 5) Kit.post(b, x, z, 103, 105, BARS);
    }

    private static void hoard(Blocks b, int x, int z) {
        b.set(x, 65, z, "white_concrete");
        b.set(x, 66, z, Math.floorMod(x + z, 6) < 3 ? "blue_concrete" : "white_concrete");
        b.set(x, 67, z, "white_concrete");
    }

    private static void heap(Blocks b, Random r, int cx, int cz, int h, String mat) {
        for (int dx = -h; dx <= h; dx++)
            for (int dz = -h; dz <= h; dz++) {
                int top = h - (int) Math.round(Math.sqrt(dx * dx + dz * dz)) + (r.nextInt(3) == 0 ? -1 : 0);
                for (int y = 0; y < top; y++) b.set(cx + dx, 65 + y, cz + dz, mat);
            }
    }

    /** A shipping container: ribbed walls in two shades of a colour, three high from y. */
    private static void container(Blocks b, int x1, int z1, int x2, int z2, int y, String colour) {
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++)
                for (int yy = y; yy <= y + 2; yy++) {
                    boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                    if (!edge && yy < y + 2) continue;
                    b.set(x, yy, z, (x + z) % 2 == 0 ? colour + "_concrete" : colour + "_terracotta");
                }
    }

    /** A pallet of bricks: a wooden pallet with bricks stacked to a top at `top` (the stand, 2 x 2). */
    private static Course.Stand pallet(Draft d, Blocks b, int x, int z, int top) {
        b.fill(x, 65, z, x + 1, 65, z + 1, "spruce_slab[type=bottom]");
        b.fill(x, 66, z, x + 1, top - 2, z + 1, "bricks");
        return d.pad("팔레트 " + x, x, top - 1, z, x + 1, z + 1, "bricks");
    }

    /** The boards of a scaffolding level at y (slabs, tops at y + 1), x1..x2 two wide (z 15, 16), the gaps left out. */
    private static List<Course.Stand> boards(Draft d, Blocks b, int y, int x1, int x2, int[][] gaps, String name) {
        List<Course.Stand> out = new ArrayList<>();
        List<Cell> run = new ArrayList<>();
        for (int x = x1; x <= x2 + 1; x++) {
            boolean gap = x > x2;
            for (int[] g : gaps) if (x >= g[0] && x <= g[1]) gap = true;
            if (gap) {
                if (!run.isEmpty()) {
                    out.add(d.stand(name + " " + out.size(), run));
                    run = new ArrayList<>();
                }
                continue;
            }
            for (int z = 15; z <= 16; z++) {
                b.set(x, y, z, BOARD);
                run.add(new Cell(x, y, z));
            }
        }
        return out;
    }

    /** The scaffolding's frame: posts on its outer side (z 17) every four blocks, rails above head height, legs under. */
    private static void scaffoldFrame(Blocks b) {
        for (int x = -1; x <= 15; x += 4) Kit.post(b, x, 17, 65, 83, SCAF);
        for (int x = -1; x <= 15; x++) {
            b.add(x, 78, 17, SCAF);
            b.add(x, 84, 17, SCAF);
        }
        for (int x = -1; x <= 15; x += 4) for (int z = 15; z <= 16; z++) Kit.post(b, x, z, 65, 70, SCAF);
    }

    /** The building's frame: columns, the core, the first floor with its net, the third floor's ring beam. */
    private static void building(Blocks b) {
        for (int x = 0; x <= 14; x += 7)
            for (int z = 0; z <= 14; z += 7) Kit.post(b, x, z, 65, x == 0 && z == 0 ? 100 : 93, CONC);
        for (int x = 0; x <= 14; x++) for (int z = 0; z <= 14; z++) b.set(x, 70, z, x == 0 || z == 0 || x == 14 || z == 14 ? CONC : "smooth_stone");
        for (int x = 1; x <= 13; x++) for (int z = 1; z <= 13; z++) if ((x + z) % 2 == 0) b.set(x, 71, z, "white_carpet");
        for (int x = 0; x <= 14; x++) for (int z = 0; z <= 14; z += 14) b.set(x, 82, z, BEAM);
        for (int z = 0; z <= 14; z++) for (int x = 0; x <= 14; x += 14) b.set(x, 82, z, BEAM);
        for (int y = 65; y <= 93; y++)
            for (int x = 8; x <= 13; x++)
                for (int z = 3; z <= 6; z++) {
                    boolean wall = x == 8 || x == 13 || z == 3 || z == 6;
                    if (!wall) continue;
                    if (x == 8 && (z == 4 || z == 5) && (y == 89 || y == 90)) continue;
                    b.set(x, y, z, y == 88 || y == 76 || y == 82 ? "gray_concrete" : CONC);
                }
        for (int k = 0; k < 4; k++) b.set(0, 101 + k, 0, BARS);
        for (int y = 65; y <= 68; y++) b.set(0, y, 14, y % 2 == 0 ? "yellow_concrete" : "black_concrete");
    }

    /** A girder (1 wide) at height y from (x1, z1) to (x2, z2). */
    private static Course.Stand beam(Draft d, Blocks b, int y, int x1, int z1, int x2, int z2, String name) {
        List<Cell> cells = new ArrayList<>();
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                b.set(x, y, z, BEAM);
                cells.add(new Cell(x, y, z));
            }
        return d.stand(name, cells);
    }

    /** A formwork box on the north girder: planks from the girder up, its top (1 x 1) at y + 1. */
    private static Course.Stand box(Draft d, Blocks b, int x, int y, int z, String name) {
        b.fill(x, 95, z, x, y - 1, z, "spruce_planks");
        return d.one(name, x, y, z, "gray_concrete_powder");
    }

    /** The finished building to the north: x 4..16, z -27..-16, roof at 99 with a water tank. */
    private static void buildingB(Blocks b) {
        for (int y = 65; y <= 98; y++)
            for (int x = 4; x <= 16; x++)
                for (int z = -27; z <= -16; z++) {
                    boolean wall = x == 4 || x == 16 || z == -27 || z == -16;
                    if (!wall) continue;
                    boolean corner = (x == 4 || x == 16) && (z == -27 || z == -16);
                    b.set(x, y, z, corner || y % 4 == 0 ? "white_concrete" : "light_blue_stained_glass");
                }
        for (int x = 4; x <= 16; x++) for (int z = -27; z <= -16; z++) b.set(x, 99, z, "smooth_stone");
        b.fill(5, 100, -26, 7, 102, -24, "cyan_terracotta");
        b.fill(12, 100, -26, 14, 100, -25, "light_gray_concrete");
        b.set(13, 101, -26, "iron_trapdoor[facing=north,half=bottom,open=false]");
    }

    private static List<Cell> roofCells(Blocks b, int x1, int x2, int z1, int z2, int y) {
        List<Cell> out = new ArrayList<>();
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                String above = b.get(x, y + 1, z);
                if (above == null || !BlockShape.of(above).solid()) out.add(new Cell(x, y, z));
            }
        return out;
    }

    /** The tower crane's mast (x 21..22, z -24..-23) with its landing deck at 106 and the ladder up its west face. */
    private static Course.Stand mast(Draft d, Blocks b) {
        for (int y = 65; y <= 117; y++)
            for (int x = 21; x <= 22; x++)
                for (int z = -24; z <= -23; z++) b.set(x, y, z, (y + x + z) % 2 == 0 ? CRANE : "yellow_terracotta");
        b.fill(19, 64, -26, 24, 65, -21, "gray_concrete");
        List<Cell> deck = new ArrayList<>();
        for (int x = 19; x <= 24; x++)
            for (int z = -26; z <= -21; z++) {
                if (x >= 21 && x <= 22 && z >= -24 && z <= -23) continue;
                b.set(x, 106, z, CRANE);
                deck.add(new Cell(x, 106, z));
            }
        Kit.railing(b, 19, -26, 24, -21, 107, "iron_bars", concat(col(19, -25, -21), row(19, 20, -21), col(24, -25, -22)));
        for (int y = 107; y <= 118; y++) b.set(20, y, -23, "ladder[facing=west]");
        List<Cell> keep = new ArrayList<>();
        for (Cell c : deck) {
            String above = b.get(c.x(), 107, c.z());
            if (above == null || above.contains("ladder")) keep.add(c);
        }
        return d.stand("마스트 데크", keep);
    }

    private static List<Cell> slewCells(Blocks b) {
        List<Cell> out = new ArrayList<>();
        for (int x = 18; x <= 25; x++)
            for (int z = -26; z <= -21; z++) {
                if (x == 20 && z == -23) continue;
                b.set(x, 118, z, CRANE);
                boolean cab = x >= 23 && z <= -24, frame = x == 21 && z == -24 || x == 22 && z == -23;
                if (!cab && !frame) out.add(new Cell(x, 118, z));
            }
        // the cab, the A-frame, the counter-jib with its weights
        b.fill(23, 119, -26, 25, 121, -24, "white_concrete");
        b.fill(24, 120, -26, 25, 120, -25, "light_blue_stained_glass");
        Kit.post(b, 21, -24, 119, 126, CRANE);
        Kit.post(b, 22, -23, 119, 126, CRANE);
        for (int x = 26; x <= 36; x++) for (int z = -24; z <= -23; z++) b.set(x, 118, z, "yellow_terracotta");
        b.fill(33, 115, -25, 36, 117, -22, "gray_concrete");
        return out;
    }

    /** The jib out west at 118: a walkway with gaps, the trolley hanging under it, its tip as the finish. */
    private static void jib(Draft d, Blocks b) {
        for (int x = -17; x <= 17; x++) {
            b.set(x, 117, -24, "yellow_terracotta");
            b.set(x, 117, -23, "yellow_terracotta");
            if (Math.floorMod(x, 3) == 0) {
                b.set(x, 116, -24, CRANE);
                b.set(x, 116, -23, CRANE);
            }
        }
        int[][] runs = {{13, 17}, {8, 10}, {2, 5}, {-4, -1}, {-10, -7}};
        int n = 0;
        for (int[] run : runs) {
            List<Cell> cells = new ArrayList<>();
            for (int x = run[0]; x <= run[1]; x++)
                for (int z = -24; z <= -23; z++) {
                    b.set(x, 118, z, "iron_trapdoor[facing=north,half=top,open=false]");
                    cells.add(new Cell(x, 118, z));
                }
            d.go(d.stand("지브 " + (++n), cells));
            if (n == 3) d.checkpoint(3, -23, 90);
        }
        // the trolley under the jib and its hook hanging down over the site
        b.fill(6, 116, -24, 7, 116, -23, CRANE);
        for (int y = 104; y <= 115; y++) b.set(6, y, -24, "iron_chain[axis=y]");
        b.set(6, 103, -24, "iron_block");
        List<Cell> tip = new ArrayList<>();
        for (int x = -17; x <= -12; x++)
            for (int z = -26; z <= -21; z++) {
                b.set(x, 118, z, CRANE);
                if (!(x == -17 && (z == -26 || z == -21))) tip.add(new Cell(x, 118, z));
            }
        b.set(-17, 119, -26, "redstone_lamp[lit=true]");
        b.set(-17, 119, -21, "redstone_lamp[lit=true]");
        d.go(d.stand("지브 끝", tip));
        d.checkpoint(-14, -23, 90);
    }

    static List<int[]> row(int x1, int x2, int z) {
        return CourseHanok.gapsRow(x1, x2, z);
    }

    static List<int[]> col(int x, int z1, int z2) {
        return CourseHanok.gapsCol(x, z1, z2);
    }

    @SafeVarargs
    static List<int[]> concat(List<int[]>... ls) {
        return CourseHanok.concat(ls);
    }
}
