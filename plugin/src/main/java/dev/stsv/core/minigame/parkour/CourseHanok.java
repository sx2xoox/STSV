package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 쉬움 · 한옥 지붕: a hanok village at noon, run over its roofs to the top of the four-roofed pagoda in its middle.
 *
 * <pre>
 *   start   {@link HanokSouth}: the ferry landing at the far end of the fields, the country up to the wall,
 *           along the wall to the 문루 (gate tower) in the south-west corner, the pagoda over the roofs ahead
 *   1       along the village wall's tiled top (gaps where the little gates are) to the 장독대 terrace     CP1
 *   2       up the haystack onto the 안채 roof, over to the 사랑채 and along it to the 누마루 deck           CP2
 *   3       the lotus pond: stepping stones, the 정자's roof in the middle, lily pads to the far bank       CP3
 *   4       a woodpile up to the ridge highway: three gabled roofs in a row, each ridge a step higher      CP4 (watch deck)
 *   5       the market: down the stalls' awnings, zig-zag, to the inn's roof deck, on to the square       CP5, CP6
 *   6       the thatched cottages (초가집) westwards to the washing place                                  CP7
 *   7       the 솟대 poles to the pagoda's first eaves, round them and up the corner pillars' ladders      CP8, CP9
 *   finish  the pagoda's top deck round its spire, the whole village below
 * </pre>
 * Wide landings, gaps of one or two, nothing higher than one block up. Pure.
 */
final class CourseHanok {

    static final String ID = "hanok";
    static final String TILE = "deepslate_tile", RIDGE = "deepslate_tiles";
    static final int G = 64;   // the ground's top block; feet on the ground at 65

    private CourseHanok() {}

    static Course build() {
        Draft d = new Draft();
        Blocks b = d.b;
        Random r = new Random(1950);
        ground(b, r);

        // ---- start: the 문루 ------------------------------------------------------------------------------
        b.fill(2, 65, 80, 8, 69, 86, "stone_bricks");
        b.fill(4, 65, 80, 6, 67, 86, "air");   // the gate's passage
        b.fill(4, 68, 80, 6, 68, 80, "stone_brick_slab[type=top]");
        b.fill(4, 68, 86, 6, 68, 86, "stone_brick_slab[type=top]");
        for (int x = 4; x <= 6; x++) for (int z = 81; z <= 85; z++) b.remove(x, 68, z);
        b.fill(4, 68, 81, 6, 68, 85, "stone_bricks");
        for (int x = 2; x <= 8; x += 6) for (int z = 80; z <= 86; z += 6) b.set(x, 69, z, "chiseled_stone_bricks");
        Course.Stand deck = d.pad("문루", 2, 70, 80, 8, 86, "spruce_planks");
        Kit.railing(b, 2, 80, 8, 86, 71, "dark_oak_fence", concat(gapsRow(4, 6, 80), gapsRow(4, 6, 86)));
        for (int[] c : new int[][]{{2, 80}, {8, 80}, {2, 86}, {8, 86}}) Kit.post(b, c[0], c[1], 71, 74, "stripped_spruce_log[axis=y]");
        Kit.hipRoof(b, 1, 79, 9, 87, 75, TILE, RIDGE, true);
        b.set(5, 79, 83, "gold_block");
        b.set(3, 74, 81, "lantern[hanging=true]");
        b.set(7, 74, 81, "lantern[hanging=true]");
        // the country south of the village first; its fortress wall ends on this deck
        HanokSouth.build(d, r, deck);
        d.checkpoint(5, 84, 180);

        // ---- 1: the village wall's top, to the 장독대 ------------------------------------------------------
        int[][] wallParts = {{72, 78}, {63, 69}, {57, 61}, {48, 54}};
        Course.Stand prev = null;
        for (int[] w : wallParts) {
            for (int z = w[0]; z <= w[1]; z++)
                for (int x = 4; x <= 5; x++) {
                    b.set(x, 65, z, "stone_bricks");
                    b.set(x, 66, z, "mud_bricks");
                    b.set(x, 67, z, z % 4 == 0 ? "bricks" : "mud_bricks");
                }
            Course.Stand s = d.pad("담장 " + w[0], 4, 68, w[0], 5, w[1], Kit.slab(TILE, false));
            d.go(s);
            prev = s;
            // a little gate's posts beside each gap
            Kit.lanternPost(b, 3, 65, w[0] - 1, 4, "east");
        }
        // the terrace with its jars
        b.fill(1, 65, 40, 9, 66, 47, "stone_bricks");
        Course.Stand terrace = d.pad("장독대", 1, 67, 40, 9, 47, "smooth_stone");
        int[][] jars = {{1, 40}, {2, 40}, {1, 41}, {8, 40}, {9, 40}, {9, 41}, {1, 46}, {9, 47}, {9, 46}, {8, 47}, {3, 40}};
        List<Cell> jarCells = new ArrayList<>();
        for (int[] j : jars) {
            b.set(j[0], 68, j[1], "decorated_pot[facing=south]");
            jarCells.add(new Cell(j[0], 67, j[1]));
        }
        terrace = minus(d, terrace, jarCells);
        d.go(terrace);
        d.checkpoint(5, 44, 180);

        // ---- 2: the haystack, the 안채, the 사랑채, the 누마루 ---------------------------------------------
        Course.Stand hay1 = d.pad("볏단 1", 4, 68, 38, 6, 38, "hay_block[axis=y]");
        b.fill(4, 65, 38, 6, 67, 38, "hay_block[axis=y]");
        d.go(hay1);
        Course.Stand hay2 = d.pad("볏단 2", 4, 69, 37, 6, 37, "hay_block[axis=x]");
        b.fill(4, 65, 37, 6, 68, 37, "hay_block[axis=y]");
        d.go(hay2);
        b.fill(3, 65, 36, 7, 69, 36, "hay_block[axis=y]");
        Course.Stand hay3 = d.pad("볏단 3", 3, 70, 36, 7, 36, "hay_block[axis=z]");
        d.go(hay3);
        // 안채: walls x 2..10, z 22..34
        int beamA = Kit.hanokBody(b, r, 2, 22, 10, 34, 65, 4);
        Course.Stand anchae = d.stand("안채", Kit.hipRoof(b, 1, 21, 11, 35, beamA + 1, TILE, RIDGE, true));
        d.go(anchae);
        // 사랑채: walls x 9..27, z 10..18, its south eaves one gap from the 안채's north eaves
        int beamB = Kit.hanokBody(b, r, 9, 10, 27, 18, 65, 4);
        Course.Stand sarang = d.stand("사랑채", Kit.hipRoof(b, 8, 9, 28, 19, beamB + 1, TILE, RIDGE, true));
        d.go(sarang);
        // 누마루: a deck on posts off its east end, with a railing
        for (int x = 29; x <= 33; x += 4) for (int z = 11; z <= 17; z += 3) Kit.post(b, x, z, 65, 70, "stripped_spruce_log[axis=y]");
        Course.Stand numaru = d.pad("누마루", 29, 71, 11, 33, 17, "spruce_planks");
        Kit.railing(b, 29, 11, 33, 17, 72, "spruce_fence", concat(gapsCol(29, 12, 16), gapsCol(33, 12, 15)));
        b.set(31, 72, 11, "lantern[hanging=false]");
        d.go(numaru);
        d.checkpoint(31, 14, -90);

        // ---- 3: the lotus pond, the 정자, the far bank -----------------------------------------------------
        pond(d, b, r);
        Course.Stand s1 = stone(d, 35, 70, 13, 2, 2);
        d.go(s1);
        Course.Stand s2 = stone(d, 38, 69, 11, 2, 2);
        d.go(s2);
        Course.Stand s3 = stone(d, 41, 69, 13, 2, 2);
        d.go(s3);
        // the 정자 over the water: a floor on stone feet, six posts, a hipped roof with a finial
        b.fill(46, 64, 9, 52, 65, 15, "stone_bricks");
        b.fill(46, 66, 9, 52, 66, 15, "spruce_planks");
        for (int x = 46; x <= 52; x += 3) for (int z = 9; z <= 15; z += 6) Kit.post(b, x, z, 67, 69, "stripped_spruce_log[axis=y]");
        Kit.railing(b, 46, 9, 52, 15, 67, "spruce_fence", gapsRow(48, 50, 15));
        Course.Stand jeongja = d.stand("정자", Kit.hipRoof(b, 45, 8, 53, 16, 70, TILE, RIDGE, true));
        b.set(49, 75, 12, "stone_brick_wall[up=true]");
        b.set(49, 76, 12, "gold_block");
        jeongja = minus(d, jeongja, List.of(new Cell(49, 74, 12)));
        d.go(jeongja);
        // lily pads to the east bank (the water's surface at 65)
        int[][] pads = {{55, 12}, {57, 14}, {59, 12}, {61, 13}};
        for (int[] p : pads) d.go(d.one("연잎 " + p[0], p[0], 67, p[1], "lily_pad"));
        b.fill(63, 65, 9, 68, 65, 17, "stone_bricks");
        Course.Stand bank = d.pad("동쪽 둑", 63, 66, 9, 68, 17, "polished_andesite");
        Kit.stoneLantern(b, 68, 67, 9);
        Kit.stoneLantern(b, 68, 67, 17);
        d.go(minus(d, bank, List.of(new Cell(68, 66, 9), new Cell(68, 66, 17))));
        d.checkpoint(65, 13, -90);

        // ---- 4: the ridge highway (three gabled roofs in a row, ridges along x) ----------------------------
        // woodpile steps up to the first eaves
        b.fill(69, 65, 14, 69, 67, 16, "spruce_log[axis=x]");
        d.go(d.pad("장작 1", 69, 67, 14, 69, 16, "spruce_log[axis=x]"));
        b.fill(70, 65, 14, 70, 68, 16, "spruce_log[axis=z]");
        d.go(d.pad("장작 2", 70, 68, 14, 70, 16, "spruce_log[axis=z]"));
        b.fill(71, 65, 14, 72, 69, 17, "spruce_log[axis=x]");
        d.go(d.pad("장작 3", 71, 69, 14, 72, 17, "spruce_log[axis=x]"));
        Course.Stand rc = house(d, b, r, 74, 11, 80, 15, 65, 3, "지붕 1");
        d.go(rc);
        Course.Stand rd = house(d, b, r, 85, 11, 91, 15, 66, 3, "지붕 2");
        d.go(rd);
        Course.Stand re = house(d, b, r, 96, 11, 102, 15, 67, 3, "지붕 3");
        d.go(re);
        // the watch deck
        for (int x = 106; x <= 110; x += 4) for (int z = 10; z <= 16; z += 6) Kit.post(b, x, z, 65, 74, "stripped_spruce_log[axis=y]");
        b.fill(106, 70, 10, 110, 70, 16, "spruce_planks");
        Course.Stand watch = d.pad("망루", 106, 75, 10, 110, 16, "spruce_planks");
        Kit.railing(b, 106, 10, 110, 16, 76, "spruce_fence", concat(gapsCol(106, 12, 14), gapsRow(106, 108, 16)));
        d.go(watch);
        d.checkpoint(108, 13, 0);

        // ---- 5, 6: the market's awnings, zig-zag down to the square -----------------------------------------
        String[] cloth = {"red_wool", "blue_wool", "yellow_wool", "white_wool", "red_wool", "blue_wool", "yellow_wool"};
        int[][] stalls = {{105, 20, 75}, {101, 24, 74}, {105, 28, 73}, {101, 32, 72}};
        int k = 0;
        for (int[] s : stalls) d.go(stall(d, b, s[0], s[1], s[2], cloth[k++]));
        // the inn (객주): a two-storey house with a flat roof deck
        int beamI = Kit.hanokBody(b, r, 99, 37, 107, 43, 65, 5);
        b.fill(98, beamI + 1, 36, 108, beamI + 1, 44, "dark_oak_planks");
        Course.Stand inn = d.pad("객주 옥상", 98, beamI + 1, 36, 108, 44, "spruce_planks");
        Kit.railing(b, 98, 36, 108, 44, beamI + 2, "dark_oak_fence", concat(gapsRow(101, 104, 36), gapsRow(99, 103, 44)));
        d.go(inn);
        d.checkpoint(103, 40, 0);
        int[][] stalls2 = {{101, 46, 71}, {97, 50, 70}, {93, 53, 69}};
        for (int[] s : stalls2) d.go(stall(d, b, s[0], s[1], s[2], cloth[k++]));
        b.fill(84, 65, 56, 91, 67, 62, "stone_bricks");
        Course.Stand square = d.pad("장터 마당", 84, 68, 56, 91, 62, "polished_andesite");
        Kit.stoneLantern(b, 91, 69, 62);
        d.go(minus(d, square, List.of(new Cell(91, 68, 62))));
        d.checkpoint(87, 59, 90);

        // ---- 7: the thatched cottages (초가집) westwards, to the washing place ----------------------------
        b.fill(86, 65, 64, 88, 67, 66, "hay_block[axis=y]");
        d.go(d.pad("달구지 볏단", 86, 68, 64, 88, 66, "hay_block[axis=x]"));
        Kit.post(b, 85, 64, 65, 66, "spruce_fence");
        b.set(89, 65, 65, "dark_oak_trapdoor[facing=east,half=bottom,open=true]");
        int[][] cottages = {{82, 65}, {72, 66}, {62, 65}, {52, 66}, {42, 65}};
        for (int[] c : cottages) d.go(cottage(d, b, c[0], c[1]));
        b.fill(34, 65, 70, 40, 68, 78, "stone_bricks");
        Course.Stand wash = d.pad("빨래터", 34, 69, 70, 40, 78, "polished_andesite");
        // the stream through it and the drying line beside it
        for (int z = 71; z <= 77; z++) b.set(36, 69, z, "water[level=0]");
        List<Cell> wet = new ArrayList<>();
        for (int z = 71; z <= 77; z++) wet.add(new Cell(36, 69, z));
        Kit.post(b, 33, 70, 65, 72, "spruce_fence");
        Kit.post(b, 33, 78, 65, 72, "spruce_fence");
        Kit.fenceLine(b, 33, 70, 33, 78, 72, "spruce_fence");
        for (int z = 72; z <= 76; z += 2) b.set(33, 71, z, z % 4 == 0 ? "white_wool" : "light_blue_wool");
        b.set(35, 70, 77, "cauldron");
        d.go(minus(d, wash, wet));
        d.checkpoint(38, 74, 180);

        // ---- 8: the 솟대 poles and the big lanterns, the pagoda ------------------------------------------
        int[][] poles = {{41, 68, 70}, {43, 65, 70}, {45, 62, 71}};
        for (int[] p : poles) d.go(sotdae(d, b, p[0], p[1], p[2]));
        pagoda(d, b, r);
        return d.course(ID, "한옥 지붕", "기와 지붕 위를 달려 탑 꼭대기까지", 1, 0, 8192, 67.0, 6000);
    }

    // ------------------------------------------------------------------------------------------
    // Pieces
    // ------------------------------------------------------------------------------------------

    /** The village's ground: grass with paths and courtyards of gravel, and the outer wall all round. */
    private static void ground(Blocks b, Random r) {
        for (int x = -6; x <= 118; x++)
            for (int z = -6; z <= 96; z++) {
                b.set(x, G - 1, z, "dirt");
                double n = Math.sin(x * 0.21) + Math.cos(z * 0.17) + r.nextDouble() * 0.8;
                String top = n > 1.6 ? "moss_block" : n < -1.3 ? "coarse_dirt" : "grass_block[snowy=false]";
                b.set(x, G, z, top);
            }
        // paths: from the gate north and east, and round the pagoda
        for (int z = 20; z <= 92; z++) for (int x = 12; x <= 14; x++) b.set(x, G, z, "dirt_path");
        for (int x = 12; x <= 112; x++) for (int z = 72; z <= 74; z++) b.set(x, G, z, "dirt_path");
        for (int x = 40; x <= 70; x++) for (int z = 42; z <= 72; z++) {
            double dx = x - 55, dz = z - 57;
            if (dx * dx + dz * dz < 15 * 15) b.set(x, G, z, (x * 3 + z) % 5 == 0 ? "coarse_dirt" : "gravel");
        }
        for (int x = 80; x <= 112; x++) for (int z = 20; z <= 66; z++) if ((x * 7 + z * 3) % 5 != 0) b.set(x, G, z, "packed_mud");
        // the outer wall: north, east and south (the west one is the course's own)
        for (int x = -4; x <= 116; x++) for (int z : new int[]{-4, 94}) wallPiece(b, x, z);
        for (int z = -4; z <= 94; z++) wallPiece(b, 116, z);
        for (int z = -4; z <= 30; z++) wallPiece(b, -4, z);
        // trees: pines along the walls, cherries in the courtyards
        int[][] pines = {{-1, 5}, {-1, 14}, {20, 2}, {33, 30}, {70, 32}, {112, 3}, {112, 78}, {40, 90}, {75, 90}, {20, 60}, {26, 76}, {64, 89}, {100, 90}, {12, 91}};
        for (int[] p : pines) Kit.pine(b, r, p[0], G + 1, p[1], 7 + r.nextInt(3));
        int[][] cherries = {{22, 40}, {30, 52}, {26, 64}, {76, 42}, {70, 88}, {96, 84}, {50, 86}, {24, 86}, {88, 88}, {108, 70}};
        for (int[] c : cherries) Kit.roundTree(b, r, c[0], G + 1, c[1], 4, 3, "cherry_log", Kit.leaves("cherry"));
        Kit.meadow(b, r, -5, -5, 117, 95, G + 1, 0.12, "short_grass", "short_grass", "dandelion", "poppy", "azure_bluet", "oxeye_daisy", "pink_petals[facing=north,flower_amount=3]");
        // a well and a few jars in the yards
        b.fill(20, 65, 24, 22, 65, 26, "stone_bricks");
        b.set(21, 65, 25, "water[level=0]");
        Kit.post(b, 20, 24, 66, 67, "dark_oak_fence");
        Kit.post(b, 22, 26, 66, 67, "dark_oak_fence");
        b.set(21, 68, 25, Kit.slab("dark_oak", false));
        for (int[] j : new int[][]{{26, 30}, {27, 30}, {26, 31}, {60, 36}, {61, 36}}) b.set(j[0], 65, j[1], "decorated_pot[facing=north]");
    }

    private static void wallPiece(Blocks b, int x, int z) {
        b.set(x, 65, z, "stone_bricks");
        b.set(x, 66, z, "mud_bricks");
        b.set(x, 67, z, Kit.slab(TILE, false));
    }

    /** The pond (water at 65 in a stone bank), with lotus leaves here and there. */
    private static void pond(Draft d, Blocks b, Random r) {
        int x1 = 34, x2 = 62, z1 = 4, z2 = 22;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                double ex = (x - (x1 + x2) / 2.0) / ((x2 - x1) / 2.0), ez = (z - (z1 + z2) / 2.0) / ((z2 - z1) / 2.0);
                double e = ex * ex + ez * ez;
                if (e > 1.05) continue;
                for (int y = 65; y <= 67; y++) if (b.get(x, y, z) != null && !b.get(x, y, z).contains("lantern")) b.remove(x, y, z);
                if (e > 0.85) {
                    b.set(x, 64, z, "stone");
                    b.set(x, 65, z, "stone");
                    b.set(x, 66, z, (x + z) % 3 == 0 ? "mossy_cobblestone" : "cobblestone");
                } else {
                    b.set(x, 63, z, "clay");
                    b.set(x, 64, z, "mud");
                    b.set(x, 65, z, "water[level=0]");
                    b.set(x, 66, z, "water[level=0]");
                    if (r.nextInt(14) == 0) b.set(x, 67, z, "lily_pad");
                }
            }
        d.kill(new Box(x1, 64, z1, x2 + 1, 67.0, z2 + 1));
    }

    /** A stepping stone standing in the pond, w x l, its top at y. */
    private static Course.Stand stone(Draft d, int x, int y, int z, int w, int l) {
        Blocks b = d.b;
        b.fill(x, 63, z, x + w - 1, y - 1, z + l - 1, "stone");
        b.fill(x, 63, z, x + w - 1, 64, z + l - 1, "mossy_cobblestone");
        return d.pad("디딤돌 " + x, x, y, z, x + w - 1, z + l - 1, "mossy_stone_bricks");
    }

    /** A small house (a gabled roof with its ridge along x) on a base raised `lift` above the ground. */
    private static Course.Stand house(Draft d, Blocks b, Random r, int x1, int z1, int x2, int z2, int base, int h, String name) {
        if (base > 65) b.fill(x1 - 1, 65, z1 - 1, x2 + 1, base - 1, z2 + 1, "stone_bricks");
        int beam = Kit.hanokBody(b, r, x1, z1, x2, z2, base, h);
        return d.stand(name, Kit.gableRoof(b, x1 - 1, z1 - 1, x2 + 1, z2 + 1, beam + 1, true, TILE, RIDGE, "spruce_planks"));
    }

    /** A market stall: four posts and an awning of cloth (3 x 3, its top at y + 1), goods under it. */
    private static Course.Stand stall(Draft d, Blocks b, int x, int z, int y, String cloth) {
        for (int[] c : new int[][]{{x, z}, {x + 2, z}, {x, z + 2}, {x + 2, z + 2}}) Kit.post(b, c[0], c[1], 65, y - 1, "spruce_fence");
        b.set(x + 1, 65, z + 1, "barrel[facing=up]");
        b.set(x, 65, z + 1, "composter");
        b.set(x + 1, 66, z + 1, cloth.startsWith("blue") ? "melon" : cloth.startsWith("yellow") ? "hay_block[axis=y]" : "pumpkin");
        b.set(x + 1, y - 1, z, "lantern[hanging=true]");
        return d.pad("차양 " + x + "," + z, x, y, z, x + 2, z + 2, cloth);
    }

    /** A thatched cottage on the south row (z 70 .. 78): mud walls on a base `lift` high, a rounded roof of straw (the stand). */
    private static Course.Stand cottage(Draft d, Blocks b, int x, int lift) {
        int x1 = x + 1, x2 = x + 7;
        int zz = 71;
        if (lift > 65) b.fill(x, 65, zz - 1, x + 8, lift - 1, zz + 7, "cobblestone");
        int base = lift;
        for (int xx = x1; xx <= x2; xx++)
            for (int z = zz; z <= zz + 6; z++) {
                if (!(xx == x1 || xx == x2 || z == zz || z == zz + 6)) continue;
                boolean pillar = (xx - x1) % 3 == 0 && (z == zz || z == zz + 6) || (xx == x1 || xx == x2) && (z - zz) % 3 == 0;
                for (int yy = base; yy < base + 3; yy++) b.set(xx, yy, z, pillar ? "stripped_oak_log[axis=y]" : yy == base + 1 && z == zz + 6 && xx % 2 == 0 ? "oak_trapdoor[facing=south,half=bottom,open=true]" : "packed_mud");
            }
        int ey = base + 3;
        List<Cell> top = new ArrayList<>();
        for (int k = 0; k < 4; k++) {
            int ax = x + k, bx = x + 8 - k, az = zz - 1 + k, bz = zz + 7 - k;
            for (int xx = ax; xx <= bx; xx++)
                for (int z = az; z <= bz; z++) {
                    boolean corner = (xx == ax || xx == bx) && (z == az || z == bz);
                    if (corner && k < 3) continue;   // rounded corners
                    b.set(xx, ey + k, z, k == 3 ? "hay_block[axis=x]" : "hay_block[axis=y]");
                    top.add(new Cell(xx, ey + k, z));
                }
        }
        // the straw rope over the top
        for (int xx = x + 3; xx <= x + 5; xx++) b.set(xx, ey + 4, zz + 3, "brown_carpet");
        Kit.post(b, x + 7, zz + 1, ey + 2, ey + 4, "cobblestone_wall[up=true]");   // a chimney
        return d.stand("초가집 " + x, Kit.tops(b, top));
    }

    /** A 솟대: a tall pole with a wooden bird; its top (1 x 1, at y + 1) is the stand. */
    private static Course.Stand sotdae(Draft d, Blocks b, int x, int z, int y) {
        Kit.post(b, x, z, 65, y - 1, "stripped_spruce_log[axis=y]");
        b.set(x, y, z, "stripped_spruce_wood[axis=y]");
        b.set(x - 1, y, z, "spruce_trapdoor[facing=west,half=bottom,open=false]");
        return d.stand("솟대 " + x, List.of(new Cell(x, y, z)));
    }

    /** A big stone lantern (2 x 2): its broad cap is the stand (top at y + 1). */
    private static Course.Stand bigLantern(Draft d, Blocks b, int x, int y, int z) {
        b.fill(x, 65, z, x + 1, 65, z + 1, "chiseled_stone_bricks");
        b.fill(x, 66, z, x + 1, y - 2, z + 1, "stone_bricks");
        b.fill(x, y - 1, z, x + 1, y - 1, z + 1, "shroomlight");
        return d.pad("석등 " + x, x, y, z, x + 1, z + 1, "smooth_stone");
    }

    /**
     * The pagoda: four storeys tapering (half sizes 5, 4, 3, 2) round (cx, cz), each with its eaves as a ring to walk
     * on; a ladder on a corner pillar (활주) from each ring to the next; a deck and a spire on top.
     */
    private static void pagoda(Draft d, Blocks b, Random r) {
        int cx = 55, cz = 59;
        int[] half = {5, 4, 3, 2};
        b.fill(cx - 8, 65, cz - 8, cx + 8, 65, cz + 8, "stone_bricks");
        b.fill(cx - 7, 65, cz - 7, cx + 7, 65, cz + 7, "smooth_stone");
        b.fill(cx - 5, 66, cz - 5, cx + 5, 66, cz + 5, "stone_bricks");
        int y = 67;
        int[][] corners = {{-1, -1}, {1, -1}, {1, 1}};
        List<List<Cell>> rings = new ArrayList<>();
        for (int s = 0; s < half.length; s++) {
            int h = half[s];
            for (int x = cx - h; x <= cx + h; x++)
                for (int z = cz - h; z <= cz + h; z++) {
                    boolean edge = Math.max(Math.abs(x - cx), Math.abs(z - cz)) == h;
                    if (!edge) continue;
                    boolean corner = Math.abs(x - cx) == h && Math.abs(z - cz) == h;
                    for (int yy = y; yy < y + 4; yy++) {
                        String data = corner || (x - cx) % 2 == 0 && Math.abs(z - cz) == h || (z - cz) % 2 == 0 && Math.abs(x - cx) == h ? "red_terracotta"
                                : yy == y + 3 ? "green_terracotta" : "dark_oak_planks";
                        b.set(x, yy, z, data);
                    }
                }
            // the roof ring: tiles over the storey, two rows out, a flat top inside
            int ry = y + 4;
            List<Cell> ring = new ArrayList<>();
            int inner = s + 1 < half.length ? half[s + 1] : -1;
            for (int x = cx - h - 2; x <= cx + h + 2; x++)
                for (int z = cz - h - 2; z <= cz + h + 2; z++) {
                    int dd = Math.max(Math.abs(x - cx), Math.abs(z - cz));
                    if (dd <= inner) continue;
                    if (dd <= h) {
                        b.set(x, ry, z, RIDGE);
                        ring.add(new Cell(x, ry, z));
                        continue;
                    }
                    int yy = dd == h + 1 ? ry : ry - 1;
                    String f = Math.abs(x - cx) >= Math.abs(z - cz) ? (x > cx ? "west" : "east") : (z > cz ? "north" : "south");
                    boolean corner = Math.abs(x - cx) == Math.abs(z - cz);
                    boolean ladder = s > 0 && Integer.signum(x - cx) == corners[s - 1][0] && Integer.signum(z - cz) == corners[s - 1][1];
                    if (corner && dd == h + 2 && !ladder) {
                        b.set(x, yy, z, Kit.stairs(TILE, f, false));
                        b.set(x, yy + 1, z, Kit.slab(TILE, false));
                        ring.add(new Cell(x, yy + 1, z));
                        // a wind bell under the lowest eaves' lifted corners
                        if (s == 0) {
                            b.set(x, yy - 1, z, "iron_chain[axis=y]");
                            b.set(x, yy - 2, z, "bell[attachment=ceiling,facing=north]");
                        }
                        continue;
                    }
                    b.set(x, yy, z, Kit.stairs(TILE, f, false));
                    ring.add(new Cell(x, yy, z));
                    // the eaves' green underside
                    if (dd == h + 1) b.set(x, yy - 1, z, "green_terracotta");
                }
            rings.add(Kit.tops(b, ring));
            y = ry + 1;
        }
        // the stand per ring, the ladders between them on corner pillars (SE, NE, NW in turn)
        Course.Stand ring0 = d.stand("탑 1층 처마", rings.get(0));
        d.go(ring0);
        for (int s = 0; s < half.length - 1; s++) {
            int hn = half[s + 1];
            int sx = corners[s][0], sz = corners[s][1];
            int px = cx + sx * (hn + 2), pz = cz + sz * (hn + 2);
            int bottom = 67 + 5 * s + 4 + 1;           // above ring s's inner row
            int topY = 67 + 5 * (s + 1) + 4 - 1;        // ring s+1's outer row
            Kit.post(b, px, pz, bottom, topY - 1, "stripped_dark_oak_log[axis=y]");
            int lx = px + sx;
            String facing = sx > 0 ? "east" : "west";
            for (int yy = bottom - 1; yy <= topY; yy++) b.set(lx, yy, pz, "ladder[facing=" + facing + "]");
            Course.Stand next = d.stand("탑 " + (s + 2) + "층 처마", rings.get(s + 1));
            d.go(next, new double[]{lx + 0.5, pz + 0.5}, new double[]{lx + 0.5 - sx * 0.7, topY + 1, pz + 0.5});
            if (s == 0) d.checkpoint(cx - 4, cz - 5, -90);
            if (s == 2) d.checkpoint(cx + 3, cz + 2, 90);
        }
        // the top deck round the spire
        int top = 67 + 5 * half.length - 1;
        for (int k = 1; k <= 3; k++) b.set(cx, top + k, cz, "stripped_dark_oak_log[axis=y]");
        b.set(cx, top + 4, cz, "gold_block");
        b.set(cx, top + 5, cz, "lightning_rod[facing=up]");
        b.set(cx, top + 6, cz, "lightning_rod[facing=up]");
        for (int[] c : new int[][]{{1, 1}, {-1, 1}, {1, -1}, {-1, -1}}) b.set(cx + c[0], top + 1, cz + c[1], "lantern[hanging=false]");
        d.finish(cx, cz + 2, 0);
    }

    // ------------------------------------------------------------------------------------------
    // Small helpers
    // ------------------------------------------------------------------------------------------

    /** A stand without these cells (jars on a terrace, a finial on a roof). */
    static Course.Stand minus(Draft d, Course.Stand s, List<Cell> out) {
        List<Cell> keep = new ArrayList<>(s.cells());
        keep.removeAll(out);
        return d.stand(s.name(), keep);
    }

    static List<int[]> gapsRow(int x1, int x2, int z) {
        List<int[]> out = new ArrayList<>();
        for (int x = x1; x <= x2; x++) out.add(new int[]{x, z});
        return out;
    }

    static List<int[]> gapsCol(int x, int z1, int z2) {
        List<int[]> out = new ArrayList<>();
        for (int z = z1; z <= z2; z++) out.add(new int[]{x, z});
        return out;
    }

    @SafeVarargs
    static List<int[]> concat(List<int[]>... ls) {
        List<int[]> out = new ArrayList<>();
        for (List<int[]> l : ls) out.addAll(l);
        return out;
    }
}
