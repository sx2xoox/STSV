package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 보통 · 공사장 비계: a high-rise going up at golden hour, climbed from the site office to the tip of the tower crane.
 *
 * <pre>
 *   start   the site office (a container) in the south-west, the crane's jib against the sky
 *   1       brick pallets up to the scaffolding; along its boards (planks missing), up its ladder        CP1, CP2
 *   2       into the second floor: round a formwork wall (a neo), along the floor's edge over the holes CP3
 *   3       the hoist up the building's side to the fourth floor                                         CP4
 *   4       the shutter: out along the girders to the lever, back before the core's door shuts again    CP5
 *   5       up through the core, over the fifth floor's girders onto the crane's pallet, ferried across  CP6
 *   6       the springboard on the next roof throws you up to the crane's mast; up its ladder           CP7, CP8
 *   finish  along the jib, past the trolley, to its tip 50 blocks over the site                          CP9
 * </pre>
 * Pure.
 */
final class CourseScaffold {

    static final String ID = "scaffold";
    static final String BEAM = "polished_deepslate", CONC = "light_gray_concrete", BOARD = "spruce_slab[type=top]";

    private CourseScaffold() {}

    static Course build() {
        Draft d = new Draft();
        Blocks b = d.b;
        Random r = new Random(2026);
        site(b, r);

        // ---- start: the site office ------------------------------------------------------------------------
        container(b, -14, 24, -10, 29, "blue_concrete");
        Course.Stand office = d.pad("현장 사무소", -14, 68, 24, -10, 29, "light_blue_concrete");
        Kit.railing(b, -14, 24, -10, 29, 69, "iron_bars", concat(row(-13, -11, 24), col(-10, 25, 28)));
        b.set(-14, 70, 29, "lantern[hanging=false]");
        d.label(-12, 72.2, 24.2, 180, "<#ffb347><b>공사장 비계</b>", 1.6f);
        d.start(office, -12, 27, -135);

        // ---- 1: pallets, the scaffolding's two levels -------------------------------------------------------
        d.go(pallet(d, b, -8, 22, 70));
        d.go(pallet(d, b, -5, 20, 71));
        d.go(pallet(d, b, -2, 18, 72));
        // the scaffolding along the building's south face: columns of scaffolding, boards at 72 and 78
        for (int x = -1; x <= 15; x += 4) for (int z = 15; z <= 16; z++) Kit.post(b, x, z, 65, 70, "scaffolding[bottom=false,distance=0,waterlogged=false]");
        List<Course.Stand> l1 = boards(d, b, 71, -1, 15, new int[][]{{4, 5}, {10, 11}}, "비계 1층");
        for (Course.Stand s : l1) {
            d.go(s);
            if (s == l1.getFirst()) d.checkpoint(0, 16, -90);
        }
        for (int x = -1; x <= 15; x += 4) for (int z = 15; z <= 16; z++) if (b.get(x, 71, z) == null) Kit.post(b, x, z, 71, 71, "scaffolding[bottom=false,distance=0,waterlogged=false]");
        // the ladder up against the building's corner column
        for (int y = 72; y <= 77; y++) b.set(14, y, 15, "ladder[facing=south]");
        List<Course.Stand> l2 = boards(d, b, 77, -1, 15, new int[][]{{8, 9}, {2, 3}}, "비계 2층");
        b.set(14, 77, 15, "ladder[facing=south]");
        List<Course.Stand> l2w = new ArrayList<>();
        for (int i = l2.size() - 1; i >= 0; i--) l2w.add(l2.get(i));
        Course.Stand first2 = CourseHanok.minus(d, l2w.getFirst(), List.of(new Cell(14, 77, 15)));
        d.go(first2, new double[]{14.5, 16.4}, new double[]{14.5, 78.1, 14.6});
        d.checkpoint(12, 16, 90);
        for (int i = 1; i < l2w.size(); i++) d.go(l2w.get(i));
        for (int x = -1; x <= 15; x += 4) for (int z = 15; z <= 16; z++) {
            if (b.get(x, 77, z) == null) b.set(x, 77, z, "scaffolding[bottom=false,distance=0,waterlogged=false]");
            Kit.post(b, x, z, 72, 76, "scaffolding[bottom=false,distance=0,waterlogged=false]");
        }
        Kit.fenceLine(b, -1, 17, 15, 17, 78, "spruce_fence");

        // ---- 2: the building: columns, the second floor's edges, the formwork wall ------------------------
        building(b, r);
        // the second floor (76): only its west and north edges and its east side are poured
        Course.Stand west = d.pad("2층 서쪽", 0, 76, 1, 1, 14, "smooth_stone");
        Course.Stand north = d.pad("2층 북쪽", 2, 76, 0, 12, 1, "smooth_stone");
        Course.Stand east = d.pad("2층 동쪽", 13, 76, 0, 14, 9, "smooth_stone");
        // the formwork wall across the west edge: round its outer end (a neo)
        for (int x = -1; x <= 2; x++) for (int y = 77; y <= 79; y++) b.set(x, y, 7, x == 0 ? CONC : "spruce_planks");
        List<Cell> westS = new ArrayList<>(), westN = new ArrayList<>();
        for (Cell c : west.cells()) (c.z() > 7 ? westS : westN).add(c);
        Course.Stand ws = d.stand("2층 서쪽 남", westS), wn = d.stand("2층 서쪽 북", westN);
        d.go(ws);
        d.go(wn, new double[]{-1.75, 7.5});
        // the north edge: holes over the shaft for the hoist, rebar sticking up
        Course.Stand n1 = d.stand("2층 북쪽 1", cells(north, 2, 5)), n2 = d.stand("2층 북쪽 2", cells(north, 8, 12));
        for (int x = 6; x <= 7; x++) for (int z = 0; z <= 1; z++) b.remove(x, 76, z);
        b.set(4, 77, 1, "iron_bars[north=false,south=false,east=false,west=false,waterlogged=false]");
        b.set(10, 77, 0, "iron_bars[north=false,south=false,east=false,west=false,waterlogged=false]");
        d.go(n1);
        d.go(CourseHanok.minus(d, n2, List.of(new Cell(10, 76, 0))));
        d.go(east);
        d.checkpoint(13, 7, -90);

        // ---- 3: the hoist up the east face ------------------------------------------------------------------
        Gadget.Mover hoist = d.gadget(new Gadget.Mover("hoist", new Cell(15, 76, 5), List.of(new Cell(0, 0, 0), new Cell(1, 0, 0), new Cell(0, 0, 1),
                new Cell(1, 0, 1)), List.of(new Cell(0, 0, 0), new Cell(0, 12, 0)), "yellow_concrete", 4, 40));
        // the hoist's tower: a cage of bars round its shaft
        for (int y = 65; y <= 92; y++) {
            for (int x = 15; x <= 17; x++) for (int z = 4; z <= 7; z++) {
                if (!(x == 17 || z == 4 || z == 7)) continue;
                boolean post = (x == 17) && (z == 4 || z == 7);
                if (y >= 76 && y <= 92 && x == 17 && (z == 5 || z == 6)) b.set(x, y, z, "iron_bars[north=true,south=true,east=false,west=false,waterlogged=false]");
                else if (post) b.set(x, y, z, "yellow_concrete");
                else if (y % 4 == 0) b.set(x, y, z, "yellow_concrete");
            }
        }
        // the fourth floor (88): its east half poured
        Course.Stand f4 = d.pad("4층", 8, 88, 0, 14, 14, "smooth_stone");
        f4 = CourseHanok.minus(d, f4, coreCells(88));
        d.ride(f4, hoist.id());
        d.checkpoint(12, 11, 90);

        // ---- 4: the shutter: out to the lever along the girders, back to the core's door -------------------
        Course.Stand g1 = beam(d, b, 88, 7, 7, 3, 7, "z", "보 1");
        Course.Stand g2 = beam(d, b, 88, 1, 7, 0, 7, "x", "보 2");
        Course.Stand lever = d.pad("레버 발판", -3, 88, 6, -2, 9, "yellow_concrete");
        b.set(-3, 89, 9, "lever[face=floor,facing=north,powered=false]");
        b.set(-2, 89, 9, "yellow_concrete");
        b.set(-2, 90, 9, "redstone_lamp[lit=false]");
        Course.Stand g3 = beam(d, b, 88, 0, 11, 6, 11, "x", "보 3");
        d.go(g1);
        d.go(g2);
        d.go(lever);
        d.go(g3);
        // the core's door (west face, 2 high): shut until 2 s after the lever, open 9 s
        List<Cell> door = List.of(new Cell(8, 89, 4), new Cell(8, 90, 4), new Cell(8, 89, 5), new Cell(8, 90, 5));
        d.gadget(new Gadget.Gate("shutter", door, "iron_bars[north=true,south=true,east=false,west=false,waterlogged=false]",
                new Box(-3, 89, 6, -1, 91, 10), 40, 180));
        // the core: walls round x 8..13, z 3..6; inside, a floor at 88 and a ladder up to its cap (94)
        Course.Stand inside = d.stand("코어 안", List.of(new Cell(9, 88, 4), new Cell(9, 88, 5), new Cell(10, 88, 4), new Cell(10, 88, 5),
                new Cell(11, 88, 4), new Cell(11, 88, 5)));
        for (Cell c : inside.cells()) b.set(c.x(), c.y(), c.z(), "smooth_stone");
        Course.Stand f4w = d.pad("4층 서쪽", 6, 88, 3, 7, 6, "smooth_stone");
        d.go(f4w);
        d.go(inside, new double[]{7.6, 4.9});
        for (int y = 89; y <= 94; y++) b.set(12, y, 4, "ladder[facing=west]");
        Course.Stand cap = d.stand("코어 위", capCells());
        d.go(cap, new double[]{11.6, 4.5}, new double[]{12.2, 95.2, 4.5});
        d.checkpoint(10, 6, 180);

        // ---- 5: the fifth floor's girders, the crane's pallet -----------------------------------------------
        Course.Stand gA = beam(d, b, 94, 10, 2, 10, 0, "z", "5층 보 1");
        Course.Stand gB = beam(d, b, 94, 7, 0, 3, 0, "x", "5층 보 2");
        b.remove(8, 94, 0);
        b.remove(9, 94, 0);
        d.go(gA);
        d.go(CourseHanok.minus(d, gB, List.of()));
        Gadget.Mover pallet = d.gadget(new Gadget.Mover("pallet", new Cell(5, 94, -2), List.of(new Cell(0, 0, 0), new Cell(1, 0, 0), new Cell(2, 0, 0),
                new Cell(0, 0, -1), new Cell(1, 0, -1), new Cell(2, 0, -1)), List.of(new Cell(0, 0, 0), new Cell(0, 0, -12)), "spruce_planks", 6, 40));
        buildingB(b, r);
        Course.Stand roofB = d.stand("옆 건물 옥상", roofBCells(b));
        d.ride(roofB, pallet.id());
        d.checkpoint(7, -20, 90);

        // ---- 6: the springboard, the mast ---------------------------------------------------------------
        Gadget.Launch spring = d.gadget(new Gadget.Launch("spring", new Box(11, 95, -13, 12, 96, -11), 0.95, 1.25, 0.0));
        b.set(11, 94, -13, "slime_block");
        b.set(11, 94, -12, "slime_block");
        Course.Stand mastDeck = mast(d, b);
        d.ride(mastDeck, spring.id());
        d.checkpoint(18, -12, 90);
        Course.Stand slew = d.stand("선회 데크", slewCells(b));
        d.go(slew, new double[]{16.5, -9.5}, new double[]{16.1, 113.1, -9.5});
        d.checkpoint(20, -8, 90);

        // ---- finish: along the jib -------------------------------------------------------------------------
        jib(d, b);
        return d.course(ID, "공사장 비계", "비계와 철골을 타고 크레인 끝까지", 3, 400, 8192, 66.0, 12300);
    }

    // ------------------------------------------------------------------------------------------
    // The site
    // ------------------------------------------------------------------------------------------

    private static void site(Blocks b, Random r) {
        for (int x = -34; x <= 40; x++)
            for (int z = -34; z <= 36; z++) {
                b.set(x, 63, z, "dirt");
                double n = Math.sin(x * 0.3) * Math.cos(z * 0.25) + r.nextDouble() * 0.7;
                b.set(x, 64, z, n > 0.9 ? "gravel" : n > 0.3 ? "coarse_dirt" : n > -0.2 ? "packed_mud" : "dirt");
            }
        // the poured slab under the building and the road in
        for (int x = -3; x <= 18; x++) for (int z = -3; z <= 18; z++) b.set(x, 64, z, "smooth_stone");
        for (int x = -34; x <= -16; x++) for (int z = 20; z <= 32; z++) b.set(x, 64, z, x % 6 == 0 && z == 26 ? "yellow_concrete" : "gray_concrete");
        // the hoarding round the site: white panels with a stripe
        for (int x = -34; x <= 40; x++) for (int z : new int[]{-34, 36}) hoard(b, x, z);
        for (int z = -34; z <= 36; z++) for (int x : new int[]{-34, 40}) if (z < 20 || z > 32 || x == 40) hoard(b, x, z);
        // sand and gravel heaps, pipe stacks, cones
        heap(b, r, 28, 24, 4, "sand");
        heap(b, r, 22, 30, 3, "gravel");
        heap(b, r, -24, -20, 4, "sand");
        // a stack of pipes
        for (int z = 6; z <= 10; z++) for (int y = 65; y <= 66; y++) b.set(-24 + (y - 65), y, z, "polished_basalt[axis=z]");
        int[][] cones = {{-18, 18}, {-16, 18}, {-14, 18}, {20, 20}, {24, 14}, {-6, 30}};
        for (int[] c : cones) {
            b.set(c[0], 65, c[1], "orange_concrete");
            b.set(c[0], 66, c[1], "white_carpet");
        }
        // a cement mixer
        b.fill(26, 65, -4, 29, 65, -2, "gray_concrete");
        b.fill(27, 66, -4, 28, 68, -2, "orange_concrete");
        b.set(27, 69, -3, "light_gray_concrete");
        b.set(28, 69, -3, "hopper[facing=down,enabled=true]");
        // another tower going up in the background: a bare core with rebar
        for (int y = 65; y <= 96; y++) for (int x = 30; x <= 35; x++) for (int z = 26; z <= 31; z++)
            if (x == 30 || x == 35 || z == 26 || z == 31) b.set(x, y, z, y % 6 == 0 ? "gray_concrete" : CONC);
        for (int x = 30; x <= 35; x += 5) for (int z = 26; z <= 31; z += 5) Kit.post(b, x, z, 97, 99, "iron_bars[north=false,south=false,east=false,west=false,waterlogged=false]");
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

    private static void container(Blocks b, int x1, int z1, int x2, int z2, String colour) {
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++)
                for (int y = 65; y <= 67; y++) {
                    boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                    if (!edge) continue;
                    b.set(x, y, z, (x + z) % 2 == 0 ? colour : colour.replace("_concrete", "_terracotta"));
                }
        b.set(x2, 66, (z1 + z2) / 2, "iron_door[facing=east,half=lower,hinge=left,open=false,powered=false]");
        b.set(x2, 67, (z1 + z2) / 2, "iron_door[facing=east,half=upper,hinge=left,open=false,powered=false]");
    }

    /** A pallet of bricks: a wooden pallet with bricks stacked to a top at y (the stand, 2 x 2). */
    private static Course.Stand pallet(Draft d, Blocks b, int x, int z, int top) {
        b.fill(x, 65, z, x + 1, 65, z + 1, "spruce_slab[type=bottom]");
        b.fill(x, 66, z, x + 1, top - 2, z + 1, "bricks");
        return d.pad("팔레트 " + x, x, top - 1, z, x + 1, z + 1, "bricks");
    }

    /** The boards of a scaffolding level at y (slabs, tops at y + 1), x1..x2 two wide (z 15, 16), with the gaps left out. */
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

    /** The building's frame: columns, the core, the first floor with its net, the third floor's beams. */
    private static void building(Blocks b, Random r) {
        for (int x = 0; x <= 14; x += 7)
            for (int z = 0; z <= 14; z += 7) {
                int h = x == 0 && z == 0 ? 99 : 93;
                Kit.post(b, x, z, 65, h, CONC);
            }
        // the first floor (70) with a safety net over its middle
        for (int x = 0; x <= 14; x++) for (int z = 0; z <= 14; z++) b.set(x, 70, z, x == 0 || z == 0 || x == 14 || z == 14 ? CONC : "smooth_stone");
        for (int x = 1; x <= 13; x++) for (int z = 1; z <= 13; z++) if ((x + z) % 2 == 0) b.set(x, 71, z, "white_carpet");
        // the third floor (82): only its beams round the edge
        for (int x = 0; x <= 14; x++) for (int z = 0; z <= 14; z += 14) b.set(x, 82, z, BEAM);
        for (int z = 0; z <= 14; z++) for (int x = 0; x <= 14; x += 14) b.set(x, 82, z, BEAM);
        // the core (lift shaft): walls x 8..13, z 3..6 from the ground to 93, a door gap on the west at 89..90
        for (int y = 65; y <= 93; y++)
            for (int x = 8; x <= 13; x++)
                for (int z = 3; z <= 6; z++) {
                    boolean wall = x == 8 || x == 13 || z == 3 || z == 6;
                    if (!wall) continue;
                    if (x == 8 && (z == 4 || z == 5) && (y == 89 || y == 90)) continue;
                    b.set(x, y, z, y == 88 || y == 76 || y == 82 ? "gray_concrete" : CONC);
                }
        // rebar out of the tallest column, a warning sign
        for (int k = 0; k < 3; k++) b.set(0, 100 + k, 0, "iron_bars[north=false,south=false,east=false,west=false,waterlogged=false]");
        b.set(1, 66, 15, "yellow_concrete");
        b.set(1, 67, 15, "black_concrete");
    }

    private static List<Cell> coreCells(int y) {
        List<Cell> out = new ArrayList<>();
        for (int x = 8; x <= 13; x++) for (int z = 3; z <= 6; z++) out.add(new Cell(x, y, z));
        return out;
    }

    /** The core's cap at 94, with the hatch the ladder comes up through. */
    private static List<Cell> capCells() {
        List<Cell> out = new ArrayList<>();
        for (int x = 8; x <= 13; x++) for (int z = 3; z <= 6; z++) if (!(x == 12 && z == 4)) out.add(new Cell(x, 94, z));
        return out;
    }

    /** A girder (1 wide) at height y from (x1, z1) to (x2, z2). */
    private static Course.Stand beam(Draft d, Blocks b, int y, int x1, int z1, int x2, int z2, String axis, String name) {
        List<Cell> cells = new ArrayList<>();
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                b.set(x, y, z, BEAM);
                cells.add(new Cell(x, y, z));
            }
        return d.stand(name, cells);
    }

    private static List<Cell> cells(Course.Stand s, int x1, int x2) {
        List<Cell> out = new ArrayList<>();
        for (Cell c : s.cells()) if (c.x() >= x1 && c.x() <= x2) out.add(c);
        return out;
    }

    /** The finished building to the north: x 2..12, z -26..-16, roof at 94 with its plant on top. */
    private static void buildingB(Blocks b, Random r) {
        for (int y = 65; y <= 93; y++)
            for (int x = 2; x <= 12; x++)
                for (int z = -26; z <= -16; z++) {
                    boolean wall = x == 2 || x == 12 || z == -26 || z == -16;
                    if (!wall) continue;
                    boolean corner = (x == 2 || x == 12) && (z == -26 || z == -16);
                    b.set(x, y, z, corner || y % 4 == 0 ? "white_concrete" : "light_blue_stained_glass");
                }
        for (int x = 2; x <= 12; x++) for (int z = -26; z <= -16; z++) b.set(x, 94, z, "smooth_stone");
        // a water tank and the air units
        b.fill(3, 95, -25, 5, 97, -23, "cyan_terracotta");
        b.fill(9, 95, -25, 11, 95, -24, "light_gray_concrete");
        b.set(10, 96, -25, "iron_trapdoor[facing=north,half=bottom,open=false]");
    }

    private static List<Cell> roofBCells(Blocks b) {
        List<Cell> out = new ArrayList<>();
        for (int x = 2; x <= 12; x++)
            for (int z = -26; z <= -16; z++) {
                String above = b.get(x, 95, z);
                if (above == null || !BlockShape.of(above).solid()) out.add(new Cell(x, 94, z));
            }
        return out;
    }

    /** The tower crane's mast (x 18..19, z -10..-9) with its landing deck at 101. */
    private static Course.Stand mast(Draft d, Blocks b) {
        for (int y = 65; y <= 111; y++)
            for (int x = 18; x <= 19; x++)
                for (int z = -10; z <= -9; z++) b.set(x, y, z, (y % 3 == 0) ? "yellow_concrete" : "yellow_terracotta");
        b.fill(16, 65, -12, 21, 65, -7, "gray_concrete");
        List<Cell> deck = new ArrayList<>();
        for (int x = 15; x <= 22; x++)
            for (int z = -12; z <= -7; z++) {
                if (x >= 18 && x <= 19 && z >= -10 && z <= -9) continue;
                b.set(x, 101, z, "yellow_concrete");
                deck.add(new Cell(x, 101, z));
            }
        // the ladder up the mast's west face, through a hatch in the slewing deck
        for (int y = 102; y <= 112; y++) b.set(17, y, -10, "ladder[facing=west]");
        deck.remove(new Cell(17, 101, -10));
        b.set(17, 101, -10, "yellow_concrete");
        deck.add(new Cell(17, 101, -10));
        return d.stand("마스트 데크", deck);
    }

    private static List<Cell> slewCells(Blocks b) {
        List<Cell> out = new ArrayList<>();
        for (int x = 15; x <= 22; x++)
            for (int z = -12; z <= -7; z++) {
                if (x == 17 && z == -10) continue;
                b.set(x, 112, z, "yellow_concrete");
                out.add(new Cell(x, 112, z));
            }
        // the cab on its side and the counterweights to the east
        b.fill(20, 113, -12, 22, 115, -10, "white_concrete");
        b.fill(21, 114, -12, 22, 114, -11, "light_blue_stained_glass");
        List<Cell> keep = new ArrayList<>();
        for (Cell c : out) if (!(c.x() >= 20 && c.z() <= -10)) keep.add(c);
        for (int x = 23; x <= 32; x++) for (int z = -10; z <= -9; z++) b.set(x, 112, z, "yellow_terracotta");
        b.fill(29, 109, -11, 32, 111, -8, "gray_concrete");
        // the A-frame and its ties
        Kit.post(b, 18, -10, 113, 118, "yellow_concrete");
        Kit.post(b, 19, -9, 113, 118, "yellow_concrete");
        return keep;
    }

    /** The jib out west at 112: a walkway with gaps, the trolley hanging under it, its tip as the finish. */
    private static void jib(Draft d, Blocks b) {
        // the lattice under the walkway (decoration) and the walkway runs
        for (int x = -27; x <= 14; x++) {
            b.set(x, 111, -10, "yellow_terracotta");
            b.set(x, 111, -9, "yellow_terracotta");
            if (x % 3 == 0) b.set(x, 110, -10, "yellow_concrete");
        }
        int[][] runs = {{10, 14}, {3, 7}, {-4, 0}, {-11, -7}, {-18, -14}};
        int k = 0;
        for (int[] run : runs) {
            List<Cell> cells = new ArrayList<>();
            for (int x = run[0]; x <= run[1]; x++)
                for (int z = -10; z <= -9; z++) {
                    b.set(x, 112, z, "iron_trapdoor[facing=north,half=top,open=false]");
                    cells.add(new Cell(x, 112, z));
                }
            Course.Stand s = d.stand("지브 " + (++k), cells);
            d.go(s);
            if (k == 3) d.checkpoint(-2, -10, 90);
        }
        // the trolley hanging on the jib (over the gap between runs 2 and 3) and its hook down to the pallet's path
        b.fill(1, 110, -10, 2, 110, -9, "yellow_concrete");
        for (int y = 100; y <= 109; y++) b.set(1, y, -10, "iron_chain[axis=y]");
        b.set(1, 99, -10, "iron_block");
        // the tip
        List<Cell> tip = new ArrayList<>();
        for (int x = -26; x <= -21; x++)
            for (int z = -12; z <= -7; z++) {
                b.set(x, 112, z, "yellow_concrete");
                tip.add(new Cell(x, 112, z));
            }
        b.set(-26, 113, -12, "redstone_lamp[lit=true]");
        b.set(-26, 113, -7, "redstone_lamp[lit=true]");
        tip.remove(new Cell(-26, 112, -12));
        tip.remove(new Cell(-26, 112, -7));
        d.go(d.stand("지브 끝", tip));
        d.finish(-23, -9, 90);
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
