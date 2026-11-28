package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 구간 조각: short pieces of course, each drawn by hand in code, that 오늘의 코스 ({@link DailyCourse}) strings together
 * (and the sky garden borrows). Every piece starts with the runner on a 3 x 3 pad behind its frame's origin (forward
 * cells -3..-1, right -1..1, its top block at the frame's height), puts its moves ahead of it and ends on a 3 x 3 pad
 * of its own, giving back the frame to carry on from. Tier 1 is easy, 2 medium, 3 hard. Pure.
 */
final class Segments {

    private Segments() {}

    /** A palette (block data) for a day's course. */
    record Theme(String id, String name, String pad, String edge, String pillar, String cloud, String accent, String under,
                 String flower, long time) {}

    static final List<Theme> THEMES = List.of(
            new Theme("cherry", "벚꽃", "moss_block", "stripped_cherry_log[axis=y]", "cherry_log[axis=y]", "white_wool", "pink_wool", "dirt",
                    "pink_petals[facing=north,flower_amount=4]", 6000),
            new Theme("autumn", "단풍", "packed_mud", "stripped_spruce_log[axis=y]", "spruce_log[axis=y]", "white_wool", "orange_terracotta", "coarse_dirt",
                    "short_grass", 7500),
            new Theme("snow", "설원", "snow_block", "packed_ice", "stripped_spruce_log[axis=y]", "white_concrete_powder", "light_blue_concrete", "packed_ice",
                    "snow[layers=1]", 1000),
            new Theme("desert", "사막", "smooth_sandstone", "cut_sandstone", "chiseled_sandstone", "white_wool", "orange_glazed_terracotta[facing=north]",
                    "sandstone", "dead_bush", 7000),
            new Theme("night", "밤하늘", "purpur_block", "end_stone_bricks", "purpur_pillar[axis=y]", "white_stained_glass", "amethyst_block", "end_stone",
                    "short_grass", 18000));

    /** What a piece leaves behind: its last pad and the frame to go on from (just past that pad, at its height). */
    record Out(Course.Stand exit, Frame next) {}

    interface Builder {
        Out build(Ctx c);
    }

    /** A piece: its id, name, tier, how far it reaches forward (its last pad included) and to each side. */
    record Seg(String id, String name, int tier, int length, int width, Builder builder) {}

    /** The drawing tools for a piece, in its frame. */
    static final class Ctx {
        final Draft d;
        final Frame f;
        final Theme t;
        final String tag;

        Ctx(Draft d, Frame f, Theme t, String tag) {
            this.d = d;
            this.f = f;
            this.t = t;
            this.tag = tag;
        }

        Cell at(int fw, int dy, int r) {
            return f.at(fw, dy, r);
        }

        void set(int fw, int dy, int r, String data) {
            Cell c = at(fw, dy, r);
            d.b.set(c.x(), c.y(), c.z(), data);
        }

        /** A pad f1..f2 x r1..r2 at dy, with some rock hanging under it. */
        Course.Stand pad(String name, int f1, int r1, int f2, int r2, int dy, String block) {
            List<Cell> cells = new ArrayList<>();
            for (int a = Math.min(f1, f2); a <= Math.max(f1, f2); a++)
                for (int r = Math.min(r1, r2); r <= Math.max(r1, r2); r++) {
                    set(a, dy, r, block);
                    cells.add(at(a, dy, r));
                    int hang = 1 + Math.floorMod(a * 7 + r * 3 + dy, 3);
                    for (int k = 1; k <= hang; k++) d.b.add(at(a, dy - k, r).x(), at(a, dy - k, r).y(), at(a, dy - k, r).z(), t.under());
                }
            return d.stand(tag + " " + name, cells);
        }

        /** A single block to stand on, a column of `depth` blocks under it. */
        Course.Stand pillar(String name, int fw, int dy, int r, String top, int depth) {
            for (int k = 1; k <= depth; k++) set(fw, dy - k, r, t.pillar());
            set(fw, dy, r, top);
            return d.stand(tag + " " + name, List.of(at(fw, dy, r)));
        }

        void go(Course.Stand s, double[]... via) {
            d.go(s, via);
        }

        void ride(Course.Stand s, String gadget, double[]... via) {
            d.ride(s, gadget, via);
        }

        /** A via point at (f, r) (the middle of that block), any height. */
        double[] via(double fw, double r) {
            return f.point(fw, r);
        }

        /** A via point at (f, r) to be passed at or above height y (feet). */
        double[] via(double fw, double y, double r) {
            double[] p = f.point(fw, r);
            return new double[]{p[0], y, p[1]};
        }

        /** The last pad (3 x 3 at f1..f1 + 2, height dy), stepped onto; a little lamp hangs under its corner. */
        Out exit(int f1, int dy) {
            Course.Stand s = lastPad(f1, dy);
            d.go(s);
            return new Out(s, f.move(f1 + 3, dy, 0));
        }

        /** The last pad, reached by a gadget (a portal's far end). */
        Out exitRide(int f1, int dy, String gadget) {
            Course.Stand s = lastPad(f1, dy);
            d.ride(s, gadget);
            return new Out(s, f.move(f1 + 3, dy, 0));
        }

        private Course.Stand lastPad(int f1, int dy) {
            Course.Stand s = pad("끝", f1, -1, f1 + 2, 1, dy, t.pad());
            for (int a = f1; a <= f1 + 2; a += 2) for (int r = -1; r <= 1; r += 2) set(a, dy, r, t.edge());
            set(f1 + 1, dy - 1, 0, "shroomlight");
            // a tuft of the palette's flowers on two corners (nothing to trip on)
            for (int[] q : new int[][]{{f1, -1}, {f1 + 2, 1}}) {
                Cell c = at(q[0], dy + 1, q[1]);
                d.b.add(c.x(), c.y(), c.z(), t.flower());
            }
            return s;
        }

        String gadgetId(String what) {
            return tag + "-" + what;
        }

        /** The world side (north, east, south, west) of +f (way = 1) or -f (way = -1) or +r (way = 2) or -r (way = -2). */
        String side(int way) {
            int dir = Math.floorMod(f.dir() + (way == -1 ? 2 : way == 2 ? 1 : way == -2 ? 3 : 0), 4);
            return switch (dir) {
                case 0 -> "east";
                case 1 -> "south";
                case 2 -> "west";
                default -> "north";
            };
        }

        /** A block offset (f, dy, r) as a world offset. */
        Cell offset(int fw, int dy, int r) {
            int[] v = f.vec(fw, r);
            return new Cell(v[0], dy, v[1]);
        }

        /** The ladder's via points: into the cell (f, r), then pushing into the wall at +f up to top (feet). */
        double[][] ladder(int fw, int r, double top) {
            return new double[][]{via(fw, r), via(fw + 0.75, top + 0.1, r)};
        }
    }

    // ------------------------------------------------------------------------------------------
    // The pieces
    // ------------------------------------------------------------------------------------------

    static final List<Seg> ALL = List.of(
            // ---- tier 1 ----
            new Seg("steps", "디딤돌", 1, 17, 2, c -> {
                c.go(c.pad("디딤 1", 2, -1, 3, 0, 0, c.t.pad()));
                c.go(c.pad("디딤 2", 6, 0, 7, 1, 1, c.t.pad()));
                c.go(c.pad("디딤 3", 10, -1, 11, 0, 0, c.t.pad()));
                return c.exit(14, 0);
            }),
            new Seg("stairs", "오르막", 1, 14, 2, c -> {
                for (int k = 0; k < 3; k++) c.go(c.pad("계단 " + k, 2 + 3 * k, -1, 3 + 3 * k, 1, k + 1, c.t.pad()));
                return c.exit(11, 3);
            }),
            new Seg("zigzag", "갈지자", 1, 17, 3, c -> {
                for (int k = 0; k < 4; k++) {
                    int r = k % 2 == 0 ? -3 : 1;
                    c.go(c.pad("갈지 " + k, 2 + 3 * k, r, 3 + 3 * k, r + 1, 0, k % 2 == 0 ? c.t.pad() : c.t.accent()));
                }
                return c.exit(14, 0);
            }),
            new Seg("plank", "외나무다리", 1, 18, 1, c -> {
                int[][] runs = {{1, 4}, {6, 9}, {11, 13}};
                for (int[] run : runs) c.go(c.pad("다리 " + run[0], run[0], 0, run[1], 0, 0, c.t.edge()));
                return c.exit(15, 0);
            }),
            new Seg("ladder", "사다리 탑", 1, 10, 2, c -> {
                for (int a = 3; a <= 4; a++) for (int r = -1; r <= 1; r++) for (int dy = -3; dy <= 4; dy++) c.set(a, dy, r, dy % 3 == 0 ? c.t.edge() : c.t.pillar());
                Course.Stand top = c.pad("탑 꼭대기", 3, -1, 4, 1, 5, c.t.pad());
                c.go(c.pad("탑 아래", 1, -1, 1, 1, 0, c.t.pad()));
                for (int dy = 1; dy <= 5; dy++) c.set(2, dy, 0, "ladder[facing=" + c.side(-1) + "]");
                c.go(top, c.ladder(2, 0, c.f.oy() + 6));
                return c.exit(7, 2);
            }),
            new Seg("descent", "내리막", 1, 18, 2, c -> {
                c.go(c.pad("내림 1", 2, -1, 3, 0, -1, c.t.pad()));
                c.go(c.pad("내림 2", 6, 0, 7, 1, -3, c.t.pad()));
                c.go(c.pad("내림 3", 11, -1, 12, 0, -4, c.t.pad()));
                return c.exit(15, -5);
            }),
            new Seg("wall", "담장 걷기", 1, 17, 1, c -> {
                String n = c.side(1), s = c.side(-1);
                for (int[] run : new int[][]{{1, 5}, {7, 12}}) {
                    List<Cell> cells = new ArrayList<>();
                    for (int a = run[0]; a <= run[1]; a++) {
                        String data = "mossy_stone_brick_wall[" + n + "=" + (a < run[1] ? "low" : "none") + "," + s + "=" + (a > run[0] ? "low" : "none") + ",up="
                                + (a == run[0] || a == run[1]) + "]";
                        c.set(a, 0, 0, data);
                        c.set(a, -1, 0, c.t.under());
                        cells.add(c.at(a, 0, 0));
                    }
                    c.go(c.d.stand(c.tag + " 담 " + run[0], cells));
                }
                return c.exit(14, 0);
            }),
            // ---- tier 2 ----
            new Seg("pillars", "기둥 점프", 2, 17, 1, c -> {
                int[][] p = {{2, 0, 0}, {5, 1, 0}, {8, 1, 1}, {11, 2, 0}};
                for (int[] q : p) c.go(c.pillar("기둥 " + q[0], q[0], q[1], q[2], c.t.edge(), 4));
                return c.exit(14, 2);
            }),
            new Seg("around", "기둥 돌아가기", 2, 16, 2, c -> {
                c.go(c.pad("앞", 2, -1, 4, 1, 0, c.t.pad()));
                for (int dy = -2; dy <= 4; dy++) c.set(6, dy, 0, c.t.pillar());
                c.go(c.pad("뒤", 8, -1, 10, 1, 0, c.t.pad()), c.via(6, 1.45));
                return c.exit(13, 0);
            }),
            new Seg("ice", "얼음 길", 2, 19, 1, c -> {
                c.go(c.pad("빙판", 1, -1, 8, 1, 0, "packed_ice"));
                c.go(c.pad("건너편", 12, -1, 13, 1, 0, c.t.pad()));
                return c.exit(16, 1);
            }),
            new Seg("slime", "통통 슬라임", 2, 16, 1, c -> {
                c.pad("아래 버섯", 3, -1, 5, 1, -6, "slime_block");
                c.go(c.pad("버섯 위", 9, -1, 10, 1, -3, c.t.pad()), c.via(4, 0));
                return c.exit(13, -3);
            }),
            new Seg("launch", "점프대", 2, 14, 1, c -> {
                c.go(c.pad("발판", 1, -1, 3, 1, 0, c.t.pad()));
                c.set(2, 0, 0, "slime_block");
                Cell to = c.offset(1, 0, 0);
                double vf = 0.8, vy = 0.95;
                Gadget.Launch l = c.d.gadget(new Gadget.Launch(c.gadgetId("launch"), c.f.box(2, 1, 0, 2, 1, 0), to.x() * vf, vy, to.z() * vf));
                return c.exitRide(11, 2, l.id());
            }),
            new Seg("ferry", "움직이는 발판", 2, 14, 1, c -> {
                List<Cell> shape = List.of(c.offset(0, 0, 0), c.offset(1, 0, 0), c.offset(0, 0, 1), c.offset(1, 0, 1), c.offset(0, 0, -1), c.offset(1, 0, -1));
                Gadget.Mover m = c.d.gadget(new Gadget.Mover(c.gadgetId("ferry"), c.at(1, 0, 0), shape, List.of(new Cell(0, 0, 0), c.offset(7, 0, 0)),
                        c.t.accent(), 5, 30));
                Course.Stand far = c.pad("부두", 11, -1, 11, 1, 0, c.t.pad());
                c.ride(far, m.id());
                return c.exit(12, 0);
            }),
            new Seg("ceiling", "머리 조심", 2, 20, 1, c -> {
                c.go(c.pad("처마 1", 2, -1, 4, 1, 0, c.t.pad()));
                for (int a = 4; a <= 7; a++) for (int r = -1; r <= 1; r++) c.set(a, 4, r, c.t.edge());
                c.go(c.pad("처마 2", 7, -1, 9, 1, 0, c.t.pad()));
                for (int a = 9; a <= 12; a++) for (int r = -1; r <= 1; r++) c.set(a, 4, r, c.t.edge());
                c.go(c.pad("처마 3", 12, -1, 14, 1, 0, c.t.pad()));
                return c.exit(17, 0);
            }),
            new Seg("fading", "사라지는 다리", 2, 14, 1, c -> {
                List<Cell> cells = new ArrayList<>();
                for (int a = 1; a <= 9; a++) cells.add(c.at(a, 0, 0));
                c.d.gadget(new Gadget.Vanish(c.gadgetId("fade"), cells, c.t.cloud(), 20));
                c.go(c.d.stand(c.tag + " 구름 다리", cells));
                return c.exit(11, 0);
            }),
            new Seg("vines", "덩굴 벽", 2, 11, 2, c -> {
                for (int a = 4; a <= 5; a++) for (int r = -1; r <= 1; r++) for (int dy = -2; dy <= 4; dy++) c.set(a, dy, r, c.t.pillar());
                Course.Stand top = c.pad("벽 위", 4, -1, 5, 1, 5, c.t.pad());
                c.go(c.pad("벽 앞", 1, -1, 2, 1, 0, c.t.pad()));
                for (int dy = 1; dy <= 5; dy++) c.set(3, dy, 0, "vine[" + c.side(1) + "=true]");
                c.go(top, c.ladder(3, 0, c.f.oy() + 6));
                return c.exit(8, 3);
            }),
            // ---- tier 3 ----
            new Seg("spiral", "나선 기둥", 3, 11, 3, c -> {
                for (int dy = -3; dy <= 11; dy++) c.set(4, dy, 0, c.t.pillar());
                int[][] ring = {{-2, 0}, {-2, 2}, {0, 2}, {2, 2}, {2, 0}, {2, -2}, {0, -2}, {-2, -2}};
                // a lap and a half round the pole, rising three blocks in four (a step and the one over it 6 apart)
                for (int i = 0; i < 12; i++) {
                    int[] q = ring[i % 8];
                    c.go(c.pillar("나선 " + i, 4 + q[0], 1 + (3 * i) / 4, q[1], c.t.edge(), 1));
                }
                return c.exit(8, 9);
            }),
            new Seg("icepillars", "얼음 기둥", 3, 17, 1, c -> {
                int[][] p = {{2, 0, 0}, {5, 0, 1}, {8, 1, 0}, {11, 1, -1}};
                for (int[] q : p) c.go(c.pillar("얼음 " + q[0], q[0], q[1], q[2], "blue_ice", 3));
                return c.exit(14, 1);
            }),
            new Seg("portals", "순간이동 문", 3, 21, 2, c -> {
                c.go(c.pad("문 앞", 1, -1, 3, 1, 0, c.t.pad()));
                portalRing(c, 3, 0);
                Course.Stand high = c.pad("높은 섬", 8, -1, 10, 1, 7, c.t.pad());
                Cell land = c.at(8, 7, 0);
                Gadget.Portal p1 = c.d.gadget(new Gadget.Portal(c.gadgetId("portal1"), c.f.box(3, 1, 0, 3, 2, 0), Spot.on(land, 1, c.f.yaw()), false));
                c.ride(high, p1.id());
                portalRing(c, 10, 7);
                Cell land2 = c.at(17, 3, 0);
                Gadget.Portal p2 = c.d.gadget(new Gadget.Portal(c.gadgetId("portal2"), c.f.box(10, 8, 0, 10, 9, 0), Spot.on(land2, 1, c.f.yaw()), true));
                return c.exitRide(16, 3, p2.id());
            }),
            new Seg("lowgrav", "낮은 중력", 3, 27, 3, c -> {
                c.d.gadget(new Gadget.LowGravity(c.gadgetId("lowgrav"), c.f.box(-3, -3, -3, 26, 9, 3), 2));
                c.go(c.pad("별 1", 2, -1, 3, 1, 0, c.t.accent()));
                c.go(c.pad("별 2", 9, -1, 10, 1, 1, c.t.accent()));
                c.go(c.pad("별 3", 16, -1, 17, 1, 2, c.t.accent()));
                for (int a = 4; a <= 22; a += 6) c.set(a, 4, a % 4 == 0 ? 2 : -2, "end_rod[facing=up]");
                return c.exit(23, 2);
            }),
            new Seg("gate", "시간 문", 3, 18, 1, c -> {
                Course.Stand start = c.pad("발판", 1, -1, 3, 1, 0, c.t.accent());
                c.go(start);
                int[][] p = {{6, 0, 0}, {9, 1, 0}, {12, 1, 0}};
                for (int[] q : p) c.go(c.pillar("기둥 " + q[0], q[0], q[1], q[2], c.t.edge(), 3));
                List<Cell> gate = new ArrayList<>();
                for (int r = -1; r <= 1; r++) for (int dy = 2; dy <= 3; dy++) gate.add(c.at(15, dy, r));
                for (int r = -2; r <= 2; r += 4) for (int dy = 2; dy <= 4; dy++) c.set(15, dy, r, c.t.pillar());
                for (int r = -2; r <= 2; r++) c.set(15, 4, r, c.t.edge());
                c.d.gadget(new Gadget.Gate(c.gadgetId("gate"), gate, "red_stained_glass", c.f.box(1, 1, -1, 3, 2, 1), 30, 110));
                return c.exit(15, 1);
            }),
            new Seg("neo", "벽 돌기", 3, 18, 2, c -> {
                c.go(c.pad("턱 1", 1, 0, 5, 0, 0, c.t.edge()));
                for (int r = 0; r <= 2; r++) for (int dy = 1; dy <= 3; dy++) c.set(6, dy, r, c.t.pillar());
                c.set(6, 0, 0, c.t.pillar());
                c.go(c.pad("턱 2", 7, 0, 11, 0, 0, c.t.edge()), c.via(6, -1.15));
                return c.exit(13, 0);
            }),
            new Seg("checker", "사라지는 징검돌", 3, 15, 2, c -> {
                int[][] p = {{2, 0}, {4, 1}, {6, 0}, {8, -1}, {10, 0}};
                for (int[] q : p) {
                    Cell cell = c.at(q[0], 0, q[1]);
                    c.d.gadget(new Gadget.Vanish(c.gadgetId("v" + q[0]), List.of(cell), c.t.cloud(), 14));
                    c.go(c.d.stand(c.tag + " 구름 " + q[0], List.of(cell)));
                }
                return c.exit(12, 0);
            }),
            new Seg("long", "멀리뛰기", 3, 22, 1, c -> {
                c.go(c.pad("멀리 1", 1, -1, 2, 1, 0, c.t.pad()));
                c.go(c.pad("멀리 2", 6, -1, 7, 1, 0, c.t.pad()));
                c.go(c.pad("멀리 3", 10, -1, 11, 1, 1, c.t.pad()));
                c.go(c.pad("멀리 4", 15, -1, 16, 1, 1, c.t.pad()));
                return c.exit(19, 1);
            }),
            new Seg("icedrop", "빙판 내리막", 3, 17, 1, c -> {
                int[][] p = {{2, -1, 0}, {5, -2, 0}, {8, -3, 1}, {11, -4, 0}};
                for (int[] q : p) c.go(c.pillar("빙판 " + q[0], q[0], q[1], q[2], "packed_ice", 2));
                return c.exit(14, -4);
            }));

    /** A ring of crying obsidian round the portal's opening at (f, r), its bottom at dy + 1. */
    static void portalRing(Ctx c, int fw, int dy) {
        for (int r = -1; r <= 1; r++) {
            c.set(fw, dy + 3, r, "crying_obsidian");
        }
        for (int h = 1; h <= 3; h++) {
            c.set(fw, dy + h, -1, "crying_obsidian");
            c.set(fw, dy + h, 1, "crying_obsidian");
        }
        c.set(fw, dy + 4, 0, "amethyst_cluster[facing=up]");
    }

    static Seg byId(String id) {
        for (Seg s : ALL) if (s.id().equals(id)) return s;
        throw new IllegalArgumentException(id);
    }
}
