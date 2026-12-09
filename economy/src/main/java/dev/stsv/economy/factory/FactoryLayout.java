package dev.stsv.economy.factory;

import dev.stsv.economy.hwatu.hall.HallLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A 공장 (README "회사 · 공장"): one lot of 4 x 3 chunks on its owner's land, from the first factory on (DECOR 8, the
 * owner's own drawing: /mnt 공장 설계도). Pure (unit-tested; FactoryTest writes it as JSON for
 * tools/assetgen/factory_preview.py). {@link FactoryBuilder} puts it into the world.
 *
 * <p>Coordinates are the lot's own, as the 도박장's ({@link HallLayout}): x to the right of someone standing at the gate
 * looking in, z forward (into the lot), y up from the yard (y = -1 is the yard's floor block). Block states are written
 * for a lot facing south; {@link HallLayout.Site} turns them. The lot is x {@value #X0} .. {@value #X1} (64), z 0 ..
 * {@value #Z1} (48).
 *
 * <pre>
 *  z=47 ┌────────────────────────────── 울타리 ──────────────────────────────────────────┐
 *       │ [출하장 z35..45] ║도║ ════ 뒤 통로 (z 41..45) ═══════════ 뒷문 (x 27..31) ══╗   │
 *       │                 ║로║ ┌──────────── 본관 (x -4..35, z 5..40) ───────────┐ │   │
 *       │ [출하 물품 마당] ║  ║ │ [지게차 주차]   지게차 통로 (z 35..39)            │ │   │
 *       │   z 21..33      ║  ║ │ ④  ④  ④  (z 31)              [적재 임시 보관]   │ │   │
 *       │                 ║  ║ │ ③  ③  ③  (z 26)               x 24..32         │ │   │
 *       │ [트럭 주차]      ║  ║ │ ②  ②  ②  (z 21)              ┌ 사무실 ────┐    │ │   │
 *       │   z 4..18       ║  ║ │ ①  ①  ①  (z 16)  라인 x 2 · 10 · 18          │    │ │   │
 *       │                 ║  ║ │ [입고장 x -1..9, z 9..11]     │            │    │ │   │
 *       │                 ║  ║ └──────────── 셔터 (x 11..20) ─────────────────┘ │   │
 *  z=0  └───── 정문 (x -17..-9) ───────────────────────────────────────────────────────┘
 * </pre>
 *
 * The lines: 1~2단계 one, 3~4단계 two, 5단계 three (lines 2 and 3 run by the 직원). What the stages add is looks: 1단계 a
 * run-down shed (rusty tin roof, patched brick, broken windows, a dirt yard with weeds), 2단계 the blue-roofed panel
 * factory, 3단계 asphalt, lamps, flower beds and safety signs, 4단계 trees, lawn, a guard booth, solar panels and a
 * crane rail, 5단계 a glass front, a fountain, flags, a sign tower and an epoxy floor.
 */
public final class FactoryLayout {

    public static final int X0 = -24, X1 = 39, Z1 = 47;
    /** 본관 (the hall). */
    public static final int BX0 = -4, BX1 = 35, BZ0 = 5, BZ1 = 40, WALL = 6;
    /** How high over the yard the lot is cleared. */
    public static final int CLEAR_TOP = 18;
    /** The shutter in the hall's front wall, the back door in its back wall (the forklift's way out). */
    public static final int SHUTTER_X0 = 11, SHUTTER_X1 = 20, BACK_X0 = 27, BACK_X1 = 31;
    /** How deep under the yard its foundations go (at most). */
    public static final int FOUNDATION = 8;
    /** The road from the gate to the back (x {@value #ROAD_X0} .. {@value #ROAD_X1}, its middle line at -13), the lane behind the hall. */
    public static final int ROAD_X0 = -17, ROAD_X1 = -9, LANE_Z0 = 41, LANE_Z1 = 45;
    /** The left column of the lot: 트럭 주차, 출하 물품 (an open yard), 출하장 (where the forklift brings a pallet). */
    public static final int LEFT_X0 = -23, LEFT_X1 = -18, PARK_Z0 = 4, PARK_Z1 = 18, YARD_Z0 = 21, YARD_Z1 = 33, SHIP_Z0 = 35, SHIP_Z1 = 45;
    /** 입고장: the goods' piles in front of the lines. */
    public static final int STOCK_X0 = -1, STOCK_X1 = 9, STOCK_Z0 = 9, STOCK_Z1 = 11;
    /** 적재 임시 보관: the 직원's finished pallets wait here for the forklift. */
    public static final int HOLD_X0 = 24, HOLD_X1 = 32, HOLD_Z0 = 24, HOLD_Z1 = 34;
    /** The forklift's lane (behind the lines, to the back door) and its parking bay. */
    public static final int AISLE_Z0 = 35, AISLE_Z1 = 39, FORK_X0 = -3, FORK_X1 = -1;

    /**
     * The lines run from the front (①, by the 입고장) to the back (④, by the forklift's lane), a line at each x of
     * {@link #LINE_X}: ① at z {@value #INPUT_Z}, ② {@value #PROCESS_Z}, ③ {@value #PACK_Z}, ④ {@value #PALLET_Z}. The
     * pieces (factory_line.py, drawn along z) are turned half round: the drawing's back is the lot's front.
     */
    public static final int[] LINE_X = {2, 10, 18};
    public static final int INPUT_Z = 16, PROCESS_Z = 21, PACK_Z = 26, PALLET_Z = 31, BELT_Z0 = 16, BELT_Z1 = 29;
    public static final float LINE_YAW = 180;
    /** The office (front right of the hall): its desk's middle block, its glass walls. */
    public static final int OFFICE_X = 29, OFFICE_Z = 13, OFFICE_WALL_X = 24, OFFICE_WALL_Z = 21;

    /** What a block of the factory does when right-clicked. */
    public enum Role {
        /** 입고장: put the job's goods in (the company's stock) */
        STOCK("입고장"),
        /** ① 투입구: load the next pallet's goods from the stock into the line */
        INPUT("① 투입구"),
        /** ② 가공기 (its body and lever): one batch, the timing gauge */
        PROCESS("② 가공기"),
        /** ③ 포장대: pack what waits on the shelf */
        PACK("③ 포장대"),
        /** ④ 팔레트 자리: a full pallet is taken by the forklift */
        PALLET("④ 적재"),
        /** 출하장 / 출하 물품: the finished pallets, taken out as items */
        RACK("출하장"),
        /** 사장 책상: /회사 (order, vault, books) */
        DESK("사무실"),
        /** 적재 임시 보관: a pallet the 직원 finished, taken to the 출하장 by forklift */
        HOLD("적재 임시 보관");

        public final String word;

        Role(String word) {
            this.word = word;
        }
    }

    /** A block that does something (lot coordinates); line: which line's (1 .. 3), 0 for the rest. */
    public record Station(Role role, int x, int y, int z, int line) {
        public Station(Role role, int x, int y, int z) {
            this(role, x, y, z, 0);
        }
    }

    /**
     * Printed text: a banner, a station's sign.
     *
     * @param billboard true: always turned to whoever looks (a station's sign); false: fixed, facing yaw (a banner on a wall)
     */
    public record Label(double x, double y, double z, float yaw, String text, float scale, int background, boolean billboard) {}

    /**
     * A 3D piece of the line (tools/assetgen/models/factory_line.py): an item display of {@code economy:model/<model>} standing
     * on the floor at (x, y, z) of the lot, turned yaw degrees from the lot's own. The block under it is a barrier.
     */
    public record Prop(double x, double y, double z, String model, float yaw, float scale) {}

    /** How much a prop's display is scaled (the models are drawn at a quarter: factory_line.py S): real size. */
    public static final float PROP_SCALE = 4f;
    /** The line's belt and pallet scale are shown half as big again: big machines in a big hall. */
    public static final float LINE_SCALE = 6f;
    /** The machines over the belt (투입구 · 가공기 · 포장대) a little smaller: room to stand between them. */
    public static final float MACHINE_SCALE = 5f;

    /** Everything built: what is cleared, the foundations, the blocks, the labels, the stations, the zones, the props. */
    public record Layout(List<HallLayout.Box> clear, List<HallLayout.Column> columns, List<HallLayout.Block> blocks, List<Label> labels,
                         List<Station> stations, HallLayout.Box ship, HallLayout.Box inside, HallLayout.Box bounds, HallLayout.Point pallet,
                         List<Prop> props) {

        /** The first station of a role (of line 1 where it is a line's). */
        public Station station(Role r) {
            for (Station s : stations) if (s.role() == r && s.line() <= 1) return s;
            return null;
        }

        /** The first station of a role on a line (1 .. 3). */
        public Station station(Role r, int line) {
            for (Station s : stations) if (s.role() == r && s.line() == line) return s;
            return null;
        }
    }

    private FactoryLayout() {}

    private static final Map<Integer, Layout> CACHE = new HashMap<>();

    /** A stage's factory, its banner reading name (MiniMessage, already escaped) in colour. */
    public static synchronized Layout of(int stage, String name, String color) {
        return build(stage, name == null ? "" : name, color);
    }

    /** The same (kept for callers that still say which lot: there is one lot now). */
    public static synchronized Layout of(int stage, String name, String color, boolean big) {
        return of(stage, name, color);
    }

    /** The blocks of a stage (no banner text): the same object every time. */
    public static synchronized Layout of(int stage) {
        return CACHE.computeIfAbsent(stage, k -> build(stage, "", "#3d7be0"));
    }

    /** The same (kept for callers that still say which lot). */
    public static synchronized Layout of(int stage, boolean big) {
        return of(stage);
    }

    /** The lot every factory stands on (4 x 3 chunks). */
    public static final HallLayout.Box BOUNDS = new HallLayout.Box(X0, -1 - FOUNDATION, 0, X1, CLEAR_TOP, Z1);
    /** The first lot before DECOR 8 (3 x 2 chunks): a factory still standing on it waits to grow (/회사 부지). */
    public static final HallLayout.Box OLD_BOUNDS = new HallLayout.Box(-24, -9, 0, 23, 15, 31);

    /** How many lines a stage runs: 1~2단계 1, 3~4단계 2, 5단계 3. */
    public static int lines(int stage) {
        return stage >= 5 ? 3 : stage >= 3 ? 2 : 1;
    }

    /** The stage a line comes with (line 1 .. 3). */
    public static int lineStage(int line) {
        return line >= 3 ? 5 : line == 2 ? 3 : 1;
    }

    /** Where a line's ④ pallet stands (its floor scale's middle). */
    public static HallLayout.Point palletPoint(int line) {
        return new HallLayout.Point(LINE_X[Math.clamp(line, 1, 3) - 1] + 0.5, 0.25, PALLET_Z + 0.5, 0);
    }

    /** 입고장 piles (their middles): 4 across, 2 deep. */
    public static final List<double[]> STOCK_SLOTS;
    /** 적재 임시 보관 places: rows two pallets wide with a walk between; the floor fills first, then layers on top (HOLD_HIGH). */
    public static final List<double[]> HOLD_SLOTS;
    /** 출하 물품 places: the same, in the yard. */
    public static final List<double[]> YARD_SLOTS;
    public static final int HOLD_HIGH = 3, YARD_HIGH = 3;

    static {
        List<double[]> s = new ArrayList<>();
        for (double z : new double[]{9.75, 11.3}) for (int i = 0; i < 4; i++) s.add(new double[]{STOCK_X0 + 1.375 + i * 2.75, z});
        STOCK_SLOTS = List.copyOf(s);
        List<double[]> h = new ArrayList<>();
        for (int z = HOLD_Z0; z <= HOLD_Z1 - 1; z++) for (int x : new int[]{24, 25, 27, 28, 30, 31}) h.add(new double[]{x + 0.5, z + 0.5});
        HOLD_SLOTS = List.copyOf(h);
        List<double[]> y = new ArrayList<>();
        for (int z = YARD_Z0 + 1; z <= YARD_Z1 - 1; z++) for (int x : new int[]{-23, -22, -20, -19}) y.add(new double[]{x + 0.5, z + 0.5});
        YARD_SLOTS = List.copyOf(y);
    }

    private static final class B {
        final Map<Long, HallLayout.Block> blocks = new LinkedHashMap<>();
        final List<Prop> props = new ArrayList<>();

        void prop(double x, double z, String model, float yaw) {
            prop(x, z, model, yaw, PROP_SCALE);
        }

        void prop(double x, double z, String model, float yaw, float scale) {
            props.add(new Prop(x, 0, z, model, yaw, scale));
        }

        void set(int x, int y, int z, String data) {
            blocks.put(key(x, y, z), new HallLayout.Block(x, y, z, data));
        }

        void air(int x, int y, int z) {
            blocks.remove(key(x, y, z));
        }

        String at(int x, int y, int z) {
            HallLayout.Block b = blocks.get(key(x, y, z));
            return b == null ? null : b.data();
        }

        void fill(int x0, int y0, int z0, int x1, int y1, int z1, String data) {
            for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
                for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                    for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) set(x, y, z, data);
        }

        static long key(int x, int y, int z) {
            return ((long) (x + 512) << 32) | ((long) (y + 512) << 16) | (z + 512);
        }
    }

    /** Barriers over x0 .. x1, z0 .. z1, up to y top, each a station of this role and line. */
    private static void machine(B b, List<Station> st, Role r, int line, int x0, int x1, int z0, int z1, int top) {
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++)
                for (int y = 0; y <= top; y++) {
                    b.set(x, y, z, "minecraft:barrier");
                    st.add(new Station(r, x, y, z, line));
                }
    }

    /** The roof's height over the hall at a column x (a low gable, its ridge along z). */
    public static int roof(int x) {
        int edge = Math.min(x - (BX0 - 1), (BX1 + 1) - x);
        return WALL + 1 + Math.max(0, edge) / 4;
    }

    /** A steady 0 .. 99 for a place: the patchwork of an old wall, where the weeds grow. */
    static int h(int x, int y, int z) {
        int k = x * 73856093 ^ y * 19349663 ^ z * 83492791;
        k ^= k >>> 13;
        k *= 0x5bd1e995;
        k ^= k >>> 15;
        return Math.floorMod(k, 100);
    }

    private static boolean inHall(int x, int z) {
        return x >= BX0 && x <= BX1 && z >= BZ0 && z <= BZ1;
    }

    private static Layout build(int stage, String name, String color) {
        B b = new B();
        List<Station> st = new ArrayList<>();
        List<Label> labels = new ArrayList<>();
        String c = color == null ? "#3d7be0" : color;
        ground(b, stage);
        fence(b, stage);
        road(b, stage);
        left(b, st, stage);
        hall(b, stage, c);
        inside(b, st, labels, stage);
        outside(b, labels, stage, name, c);
        lights(b);

        // the company's name big on the hall's front gable, readable from the gate; 1단계 a cloth banner, then a steel sign
        if (!name.isEmpty()) {
            double mx = (BX0 + BX1 + 1) / 2.0;
            if (stage >= 2) labels.add(new Label(mx, WALL + 1.6, BZ0 - 0.06, 180, "<white><b>" + name + "</b>", 5.0f, 0xFF000000 | rgb(c), false));
            else labels.add(new Label(mx, WALL + 1.6, BZ0 - 0.06, 180, "<" + c + "><b>" + name + "</b>", 4.6f, 0xE6EDE6D6, false));
        }
        List<HallLayout.Column> cols = new ArrayList<>();
        for (int x = X0; x <= X1; x++) for (int z = 0; z <= Z1; z++) cols.add(new HallLayout.Column(x, z, -2, FOUNDATION, "minecraft:dirt"));
        HallLayout.Box ship = new HallLayout.Box(LEFT_X0, 0, SHIP_Z0, LEFT_X1, 4, SHIP_Z1);
        return new Layout(List.of(new HallLayout.Box(X0, 0, 0, X1, CLEAR_TOP, Z1)), List.copyOf(cols), List.copyOf(b.blocks.values()),
                List.copyOf(labels), List.copyOf(st), ship, new HallLayout.Box(BX0 + 1, 0, BZ0 + 1, BX1 - 1, WALL, BZ1 - 1), BOUNDS,
                palletPoint(1), List.copyOf(b.props));
    }

    /**
     * Light blocks (unseen) where nothing else is: a grid under the hall's roof and over the lot, so no corner goes
     * dark enough for bats and mobs.
     */
    private static void lights(B b) {
        for (int x = BX0 + 3; x <= BX1 - 2; x += 6)
            for (int z = BZ0 + 3; z <= BZ1 - 2; z += 6) if (b.at(x, WALL - 1, z) == null) b.set(x, WALL - 1, z, LIGHT);
        for (int x = X0 + 3; x <= X1 - 1; x += 7)
            for (int z = 2; z <= Z1 - 1; z += 7) {
                if (inHall(x, z)) continue;
                int y = 5;
                while (y < 8 && b.at(x, y, z) != null) y++;
                if (b.at(x, y, z) == null) b.set(x, y, z, LIGHT);
            }
    }

    static final String LIGHT = "minecraft:light[level=15]";

    /** 5단계's floor: polished white tiles, a pale grey joint every 4, darker strips where the forklift runs. */
    private static String floor5(int x, int z) {
        if (z >= AISLE_Z0 && z <= AISLE_Z1) return "minecraft:polished_andesite";
        if (Math.floorMod(x - BX0, 4) == 0 || Math.floorMod(z - BZ0, 4) == 0) return "minecraft:light_gray_concrete";
        return "minecraft:smooth_quartz";
    }

    /** Which look of the factory one standing in the world has (Company more "decor"): 8 = the 4 x 3 lot of the owner's drawing, 9 = the same lit, with flat pallet rows (3.175.0), 10 = the office furnished (3.176.0). */
    public static final String DECOR = "10";

    // ------------------------------------------------------------------------------------------ the ground

    private static void ground(B b, int s) {
        for (int x = X0; x <= X1; x++) {
            for (int z = 0; z <= Z1; z++) {
                String g;
                if (s == 1) {
                    int k = h(x, -1, z);
                    g = k < 35 ? "minecraft:coarse_dirt" : k < 60 ? "minecraft:dirt" : k < 85 ? "minecraft:gravel" : "minecraft:grass_block";
                } else g = "minecraft:gray_concrete";
                b.set(x, -1, z, g);
            }
        }
        if (s == 1) {
            // weeds along the fences and in the yard's corners
            for (int x = X0 + 1; x < X1; x++) {
                for (int z = 1; z < Z1; z++) {
                    boolean edge = x <= X0 + 1 || x >= X1 - 2 || z <= 1 || z >= Z1 - 1;
                    if (inHall(x, z) || x >= ROAD_X0 && x <= ROAD_X1) continue;
                    if (x <= LEFT_X1 && z >= PARK_Z0 && z <= SHIP_Z1 || z >= LANE_Z0 && z <= LANE_Z1 && x <= BX1) continue;
                    if (!edge && h(x, 7, z) >= 4) continue;
                    if (h(x, 3, z) >= 55) continue;
                    b.set(x, -1, z, "minecraft:grass_block");
                    b.set(x, 0, z, switch (h(x, 5, z) % 5) {
                        case 0 -> "minecraft:tall_grass[half=lower]";
                        case 1 -> "minecraft:fern";
                        case 2 -> "minecraft:dead_bush";
                        default -> "minecraft:short_grass";
                    });
                    if (h(x, 5, z) % 5 == 0) b.set(x, 1, z, "minecraft:tall_grass[half=upper]");
                }
            }
        }
        if (s >= 4) {
            // lawn: the strip in front of the hall, the right side, along the back fence
            for (int x = -8; x <= X1 - 1; x++) for (int z = 1; z <= 3; z++) if (x < SHUTTER_X0 - 1 || x > SHUTTER_X1 + 1) b.set(x, -1, z, "minecraft:grass_block");
            for (int x = BX1 + 1; x <= X1 - 1; x++) for (int z = 1; z <= Z1 - 1; z++) b.set(x, -1, z, "minecraft:grass_block");
            for (int x = X0 + 1; x <= X1 - 1; x++) b.set(x, -1, Z1 - 1, "minecraft:grass_block");
            for (int z = BZ0 + 2; z <= BZ1 - 2; z++) for (int x = -7; x <= -5; x++) b.set(x, -1, z, "minecraft:grass_block");
        }
    }

    private static void fence(B b, int s) {
        for (int x = X0; x <= X1; x++) {
            for (int z : new int[]{0, Z1}) {
                if (z == 0 && x >= ROAD_X0 && x <= ROAD_X1) continue;
                boolean post = Math.floorMod(x - X0, 4) == 0 || x == X1;
                fencePiece(b, s, x, z, post, true);
            }
        }
        for (int z = 1; z < Z1; z++) for (int x : new int[]{X0, X1}) fencePiece(b, s, x, z, z % 4 == 0, false);
        // the gate's posts (a yellow and black band from 2단계)
        for (int x : new int[]{ROAD_X0 - 1, ROAD_X1 + 1}) {
            if (s == 1) {
                b.fill(x, 0, 0, x, 2, 0, "minecraft:stripped_oak_log");
                continue;
            }
            b.set(x, 0, 0, s >= 5 ? "minecraft:quartz_pillar" : "minecraft:stone_brick_wall");
            b.set(x, 1, 0, s >= 5 ? "minecraft:quartz_pillar" : "minecraft:yellow_concrete");
            b.set(x, 2, 0, s >= 5 ? "minecraft:sea_lantern" : "minecraft:black_concrete");
        }
    }

    /** One piece of the fence: 1단계 old oak (gaps, tilted posts), then iron bars on stone (5단계: white posts). */
    private static void fencePiece(B b, int s, int x, int z, boolean post, boolean alongX) {
        if (s == 1) {
            if (!post && h(x, 0, z) < 12) return;   // gone
            b.set(x, 0, z, post ? "minecraft:stripped_oak_log" : "minecraft:oak_fence" + (alongX ? "[east=true,west=true]" : "[north=true,south=true]"));
            if (post && h(x, 1, z) < 50) b.set(x, 1, z, "minecraft:oak_fence");
            return;
        }
        if (post) {
            b.set(x, 0, z, s >= 5 ? "minecraft:quartz_pillar" : "minecraft:stone_brick_wall");
            if (s >= 4) b.set(x, 1, z, s >= 5 ? "minecraft:sea_lantern" : "minecraft:stone_brick_wall");
        } else {
            b.set(x, 0, z, "minecraft:iron_bars" + (alongX ? "[east=true,west=true]" : "[north=true,south=true]"));
            if (s >= 4) b.set(x, 1, z, "minecraft:iron_bars" + (alongX ? "[east=true,west=true]" : "[north=true,south=true]"));
        }
    }

    /** The road from the gate to the back, the lane behind the hall to the back door. */
    private static void road(B b, int s) {
        int mid = (ROAD_X0 + ROAD_X1) / 2;
        for (int z = 0; z <= LANE_Z1; z++) for (int x = ROAD_X0; x <= ROAD_X1; x++) b.set(x, -1, z, surface(s, x, z));
        for (int z = LANE_Z0; z <= LANE_Z1; z++) for (int x = ROAD_X1 + 1; x <= BX1; x++) b.set(x, -1, z, surface(s, x, z));
        if (s >= 2) {
            // white edges; from 3단계 a dashed yellow middle line, the lane's too
            for (int z = 1; z <= LANE_Z1; z++) {
                b.set(ROAD_X0, -1, z, "minecraft:white_concrete");
                if (z < LANE_Z0) b.set(ROAD_X1, -1, z, "minecraft:white_concrete");
                if (s >= 3 && z % 4 < 2 && z < LANE_Z0 - 1) b.set(mid, -1, z, "minecraft:yellow_concrete");
            }
            for (int x = ROAD_X1 + 1; x <= BX1; x++) {
                b.set(x, -1, LANE_Z1, "minecraft:white_concrete");
                if (x < BACK_X0 || x > BACK_X1) b.set(x, -1, LANE_Z0, "minecraft:white_concrete");
                if (s >= 3 && x % 4 < 2) b.set(x, -1, (LANE_Z0 + LANE_Z1) / 2, "minecraft:yellow_concrete");
            }
        }
        if (s == 1) {
            // ruts and puddles of an unpaved road
            for (int z = 2; z <= LANE_Z1; z += 7) b.set(mid + (z % 2 == 0 ? -2 : 2), -1, z, "minecraft:mud");
        }
    }

    private static String surface(int s, int x, int z) {
        if (s == 1) return h(x, 2, z) < 70 ? "minecraft:gravel" : "minecraft:coarse_dirt";
        if (s == 2) return "minecraft:light_gray_concrete";
        return "minecraft:black_concrete";
    }

    // ------------------------------------------------------------------------------------------ 트럭 주차 · 출하 물품 · 출하장

    private static void left(B b, List<Station> st, int s) {
        String floor = s == 1 ? "minecraft:packed_mud" : "minecraft:smooth_stone";
        for (int x = LEFT_X0; x <= LEFT_X1; x++) for (int z = PARK_Z0; z <= SHIP_Z1; z++) b.set(x, -1, z, floor);
        // 트럭 주차: two bays, white lines
        for (int z = PARK_Z0; z <= PARK_Z1; z++) {
            b.set(LEFT_X0, -1, z, "minecraft:white_concrete");
            b.set(-21, -1, z, "minecraft:white_concrete");
        }
        for (int x = LEFT_X0; x <= LEFT_X1; x++) b.set(x, -1, PARK_Z0, "minecraft:white_concrete");
        // a kerb between the zones
        for (int x = LEFT_X0; x <= LEFT_X1; x++) {
            b.set(x, 0, YARD_Z0 - 1, s == 1 ? "minecraft:oak_fence[east=true,west=true]" : "minecraft:smooth_stone_slab[type=bottom]");
            b.set(x, 0, SHIP_Z0 - 1, s == 1 ? "minecraft:oak_fence[east=true,west=true]" : "minecraft:smooth_stone_slab[type=bottom]");
        }
        // 출하 물품: an open yard (the pallets stand on it as they are made), a yellow line round it
        for (int x = LEFT_X0; x <= LEFT_X1; x++) {
            b.set(x, -1, YARD_Z0, "minecraft:yellow_concrete");
            b.set(x, -1, YARD_Z1, "minecraft:yellow_concrete");
        }
        for (int z = YARD_Z0; z <= YARD_Z1; z++) b.set(LEFT_X1, -1, z, "minecraft:yellow_concrete");
        for (double[] at : YARD_SLOTS) {
            int x = (int) Math.floor(at[0]), z = (int) Math.floor(at[1]);
            b.set(x, -1, z, s == 1 ? "minecraft:oak_planks" : "minecraft:polished_andesite");
            for (int y = 0; y <= 1; y++) {
                b.set(x, y, z, "minecraft:barrier");
                st.add(new Station(Role.RACK, x, y, z));
            }
        }
        // 출하장: a yellow box (the forklift brings the pallet in here), the orange rack at its back
        for (int x = LEFT_X0; x <= LEFT_X1; x++) {
            b.set(x, -1, SHIP_Z0, "minecraft:yellow_concrete");
            b.set(x, -1, SHIP_Z1, "minecraft:yellow_concrete");
        }
        for (int z = SHIP_Z0; z <= SHIP_Z1; z++) b.set(LEFT_X0, -1, z, "minecraft:yellow_concrete");
        for (int x = -22; x <= -21; x++) {
            for (int y = 0; y <= 1; y++) {
                b.set(x, y, SHIP_Z1, "minecraft:barrier");
                st.add(new Station(Role.RACK, x, y, SHIP_Z1));
            }
        }
        b.prop(-21.0, SHIP_Z1 + 0.5, "factory_ship_rack", 0);
        if (s == 1) {
            // a tarp on four poles over the 출하장
            for (int x : new int[]{LEFT_X0, LEFT_X1}) for (int z : new int[]{SHIP_Z0, SHIP_Z1}) b.fill(x, 0, z, x, 3, z, "minecraft:oak_fence");
            for (int x = LEFT_X0; x <= LEFT_X1; x++) for (int z = SHIP_Z0; z <= SHIP_Z1; z++) if (h(x, 4, z) >= 15) b.set(x, 4, z, "minecraft:white_carpet");
            return;
        }
        // 2단계 the 출하장 canopy: posts, a glass roof, a blue trim, lanterns
        for (int x : new int[]{LEFT_X0, LEFT_X1}) for (int z : new int[]{SHIP_Z0, SHIP_Z1}) b.fill(x, 0, z, x, 4, z, "minecraft:polished_andesite_wall");
        for (int x = LEFT_X0; x <= LEFT_X1; x++) for (int z = SHIP_Z0; z <= SHIP_Z1; z++) {
            boolean rim = x == LEFT_X0 || x == LEFT_X1;
            b.set(x, 5, z, rim ? "minecraft:blue_concrete" : "minecraft:light_blue_stained_glass");
        }
        b.set(-21, 4, SHIP_Z0 + 3, "minecraft:lantern[hanging=true]");
        b.set(-21, 4, SHIP_Z1 - 4, "minecraft:lantern[hanging=true]");
        if (s >= 4) {
            // the yard gets a canopy too, and the truck bays numbered posts with lamps
            for (int x : new int[]{LEFT_X0, LEFT_X1}) for (int z : new int[]{YARD_Z0, YARD_Z1}) b.fill(x, 0, z, x, 4, z, "minecraft:polished_andesite_wall");
            for (int x = LEFT_X0; x <= LEFT_X1; x++) for (int z = YARD_Z0; z <= YARD_Z1; z++)
                b.set(x, 5, z, x == LEFT_X0 || x == LEFT_X1 ? "minecraft:blue_concrete" : "minecraft:light_blue_stained_glass");
            for (int z : new int[]{PARK_Z0 + 1, PARK_Z1}) {
                b.fill(LEFT_X1, 0, z, LEFT_X1, 2, z, "minecraft:polished_andesite_wall");
                b.set(LEFT_X1, 3, z, "minecraft:lantern[hanging=false]");
            }
        }
    }

    // ------------------------------------------------------------------------------------------ 본관

    /** The hall's shell: walls, windows, doors, the gable roof, its lights. */
    private static void hall(B b, int s, String color) {
        String band = s >= 4 ? concrete(color) : null;
        for (int y = 0; y <= WALL; y++) {
            for (int x = BX0; x <= BX1; x++) {
                b.set(x, y, BZ0, s >= 5 && y >= 1 ? curtain(x, y) : wall(s, mirror(x), y, x, BZ0, band));
                b.set(x, y, BZ1, wall(s, mirror(x), y, x, BZ1, band));
            }
            for (int z = BZ0 + 1; z < BZ1; z++) for (int x : new int[]{BX0, BX1}) b.set(x, y, z, wall(s, z, y, x, z, band));
        }
        if (s >= 2) for (int x = BX0; x <= BX1; x++) b.set(x, 0, BZ0, mirror(x) % 2 == 0 ? "minecraft:yellow_concrete" : "minecraft:black_concrete");
        // windows: a band high on the sides and the back (1단계: cracked, some gone, some boarded)
        for (int z = BZ0 + 2; z <= BZ1 - 2; z++) {
            if (z % 4 == 0) continue;
            for (int x : new int[]{BX0, BX1}) window(b, s, x, z, "[north=true,south=true]");
        }
        for (int x = BX0 + 2; x <= BX1 - 2; x++) {
            if (x % 4 == 0 || x >= BACK_X0 - 1 && x <= BACK_X1 + 1) continue;
            window(b, s, x, BZ1, "[east=true,west=true]");
        }
        // the shutter (open 5 high: a forklift with a pallet goes through), the drum over it; the back door the same
        for (int x = SHUTTER_X0; x <= SHUTTER_X1; x++) {
            for (int y = 0; y <= 4; y++) b.air(x, y, BZ0);
            b.set(x, 5, BZ0, s == 1 ? "minecraft:waxed_weathered_cut_copper" : "minecraft:iron_block");
        }
        for (int x = BACK_X0; x <= BACK_X1; x++) {
            for (int y = 0; y <= 4; y++) b.air(x, y, BZ1);
            b.set(x, 5, BZ1, s == 1 ? "minecraft:waxed_weathered_cut_copper" : "minecraft:iron_block");
        }
        // a side door on the left (to the road)
        for (int y = 0; y <= 1; y++) b.air(BX0, y, BZ0 + 3);
        // the roof: 1단계 rusty tin in patches (a few holes), then blue panels; the gables filled
        for (int x = BX0 - 1; x <= BX1 + 1; x++) {
            int y = roof(x);
            for (int z = BZ0 - 1; z <= BZ1 + 1; z++) {
                if (s == 1) {
                    // old tin sheets (2 wide, 4 long): mostly rust-brown, some gone green, a few holes
                    int k = h(Math.floorDiv(x - BX0, 2), 9, Math.floorDiv(z, 4));
                    if (h(x, y, z) < 2 && x > BX0 + 2 && x < BX1 - 2 && z > BZ0 + 2 && z < BZ1 - 2) continue;   // a hole
                    b.set(x, y, z, k < 62 ? "minecraft:waxed_exposed_cut_copper" : k < 86 ? "minecraft:waxed_weathered_cut_copper"
                            : k < 94 ? "minecraft:waxed_cut_copper" : "minecraft:waxed_oxidized_cut_copper");
                } else b.set(x, y, z, "minecraft:blue_concrete");
            }
            for (int yy = WALL + 1; yy < y; yy++) {
                if (x < BX0 || x > BX1) continue;
                String g = s == 1 ? (h(mirror(x), yy, BZ0) < 20 ? "minecraft:mud_bricks" : "minecraft:bricks") : "minecraft:white_concrete";
                b.set(x, yy, BZ0, s >= 5 ? curtain(x, yy) : g);
                b.set(x, yy, BZ1, g);
            }
        }
        // lights: 1단계 a few bare lanterns, 2단계 rows of panels in the roof, 4단계 more rows
        int every = s >= 4 ? 6 : 9;
        for (int z = BZ0 + 4; z <= BZ1 - 3; z += every) {
            for (int x = BX0 + 4; x <= BX1 - 3; x += s == 1 ? 12 : 7) {
                if (s == 1) b.set(x, roof(x) - 1, z, "minecraft:lantern[hanging=true]");
                else b.set(x, roof(x), z, "minecraft:sea_lantern");
            }
        }
        if (s >= 4) {
            // solar panels on the left slope, vents on the right
            for (int x = BX0; x <= 12; x++) for (int z = BZ0 + 2; z <= BZ1 - 2; z++) if (z % 3 != 0) b.set(x, roof(x) + 1, z, "minecraft:daylight_detector");
            for (int z = BZ0 + 4; z <= BZ1 - 4; z += 6) {
                b.set(26, roof(26) + 1, z, "minecraft:iron_bars");
                b.set(26, roof(26) + 2, z, "minecraft:smooth_stone_slab[type=bottom]");
            }
        } else if (s >= 2) {
            b.set(26, roof(26) + 1, BZ1 - 6, "minecraft:iron_bars");   // a small fan
        }
    }

    /** A wall block: 1단계 patched brick on a cobbled footing, then white panels with a light grey seam every 2 (4단계 a band of the company colour). */
    private static String wall(int s, int along, int y, int x, int z, String band) {
        if (s == 1) {
            // (by along: the front wall's halves mirror each other)
            if (y == 0) return h(along, y, z) < 30 ? "minecraft:mossy_cobblestone" : "minecraft:cobblestone";
            int k = h(along, y, z);
            return k < 10 ? "minecraft:mud_bricks" : k < 16 ? "minecraft:cracked_stone_bricks" : k < 20 ? "minecraft:cobblestone" : "minecraft:bricks";
        }
        if (y == 0) return "minecraft:gray_concrete";
        if (band != null && y == WALL - 1) return band;
        return Math.floorMod(along, 2) == 0 ? "minecraft:white_concrete" : "minecraft:light_gray_concrete";
    }

    /** 5단계 the hall's front is a glass curtain wall: white mullions every 4 (from its middle out), blue glass between. */
    private static String curtain(int x, int y) {
        if (mirror(x) % 4 == 0 || y == WALL) return "minecraft:white_concrete";
        return "minecraft:light_blue_stained_glass";
    }

    private static void window(B b, int s, int x, int z, String sides) {
        if (s == 1) {
            int k = h(x, 3, z);
            if (k < 25) b.air(x, 3, z);                                       // broken out
            else if (k < 40) b.set(x, 3, z, "minecraft:oak_planks");          // boarded up
            else if (k < 55) b.set(x, 3, z, "minecraft:iron_bars" + sides);
            else b.set(x, 3, z, "minecraft:glass_pane" + sides);
            return;
        }
        b.set(x, 3, z, "minecraft:light_gray_stained_glass_pane" + sides);
        if (s >= 3) b.set(x, 4, z, "minecraft:light_gray_stained_glass_pane" + sides);
    }

    /** Inside the hall: the floor, the 입고장, the lines, the 적재 임시 보관, the lane, the forklift's bay, the office. */
    private static void inside(B b, List<Station> st, List<Label> labels, int s) {
        for (int x = BX0 + 1; x < BX1; x++) {
            for (int z = BZ0 + 1; z < BZ1; z++) {
                String f;
                if (s == 1) {
                    int k = h(x, -1, z);
                    f = k < 55 ? "minecraft:stone" : k < 80 ? "minecraft:andesite" : k < 93 ? "minecraft:cobblestone" : "minecraft:gravel";
                } else if (s >= 5) f = floor5(x, z);
                else f = "minecraft:smooth_stone";
                b.set(x, -1, z, f);
            }
        }
        for (int x = SHUTTER_X0; x <= SHUTTER_X1; x++) b.set(x, -1, BZ0, s >= 5 ? "minecraft:smooth_quartz" : "minecraft:smooth_stone");
        for (int x = BACK_X0; x <= BACK_X1; x++) b.set(x, -1, BZ1, s >= 5 ? "minecraft:smooth_quartz" : "minecraft:smooth_stone");
        String mark = s == 1 ? "minecraft:yellow_terracotta" : "minecraft:yellow_concrete";

        // 입고장: the goods stand in piles here (FactoryYard shows them); a yellow box round it, barriers for the clicks
        for (int x = STOCK_X0 - 1; x <= STOCK_X1 + 1; x++) {
            b.set(x, -1, STOCK_Z0 - 1, mark);
            b.set(x, -1, STOCK_Z1 + 1, mark);
        }
        for (int z = STOCK_Z0 - 1; z <= STOCK_Z1 + 1; z++) {
            b.set(STOCK_X0 - 1, -1, z, mark);
            b.set(STOCK_X1 + 1, -1, z, mark);
        }
        for (int x = STOCK_X0; x <= STOCK_X1; x++) {
            for (int z = STOCK_Z0; z <= STOCK_Z1; z++) {
                b.set(x, -1, z, s == 1 ? "minecraft:oak_planks" : "minecraft:polished_andesite");
                machine(b, st, Role.STOCK, 0, x, x, z, z, 1);
            }
        }
        labels.add(new Label((STOCK_X0 + STOCK_X1 + 1) / 2.0, 3.0, STOCK_Z0 - 0.6, 0, "<white><b>" + Role.STOCK.word + "</b>", 1.0f, 0x88000000, true));

        // the lines: the stage's own, and floor space marked for the ones to come
        int built = lines(s);
        for (int i = 1; i <= 3; i++) {
            int lx = LINE_X[i - 1];
            if (i <= built) line(b, st, labels, i, lx, mark);
            else {
                for (int z = INPUT_Z - 1; z <= PALLET_Z + 1; z += 2) {
                    b.set(lx - 2, -1, z, mark);
                    b.set(lx + 3, -1, z, mark);
                }
                labels.add(new Label(lx + 0.5, 1.4, (INPUT_Z + PALLET_Z) / 2.0, 0,
                        "<yellow>" + i + "번 라인 자리\n<gray>" + lineStage(i) + "단계 증축하면 들어와요", 0.9f, 0x66000000, true));
            }
        }

        // the forklift's lane behind the lines, to the back door: yellow edges, arrows
        for (int x = FORK_X1 + 1; x <= BACK_X1; x++) {
            b.set(x, -1, AISLE_Z0, mark);
            if (x < BACK_X0) b.set(x, -1, AISLE_Z1, mark);
            if (x % 3 == 0) b.set(x, -1, (AISLE_Z0 + AISLE_Z1) / 2, s == 1 ? "minecraft:white_terracotta" : "minecraft:white_concrete");
        }
        // its parking bay (back left): a yellow box, a charger
        for (int z = AISLE_Z0; z <= AISLE_Z1; z++) {
            b.set(FORK_X0, -1, z, mark);
            b.set(FORK_X1, -1, z, mark);
        }
        b.set(FORK_X0, 0, AISLE_Z1, s == 1 ? "minecraft:barrel[facing=up]" : "minecraft:lightning_rod[facing=up]");
        if (s >= 2) b.set(FORK_X0, 1, AISLE_Z1, "minecraft:redstone_lamp[lit=true]");
        labels.add(new Label(FORK_X0 + 1.5, 2.4, AISLE_Z1 + 0.5, 0, "<white>지게차 주차", 0.7f, 0x66000000, true));

        // 적재 임시 보관: the 직원's pallets wait in rows (each spot two high), a yellow box round it
        for (int x = HOLD_X0 - 1; x <= HOLD_X1 + 1; x++) {
            b.set(x, -1, HOLD_Z0 - 1, mark);
            b.set(x, -1, HOLD_Z1, mark);
        }
        for (int z = HOLD_Z0 - 1; z <= HOLD_Z1; z++) {
            b.set(HOLD_X0 - 1, -1, z, mark);
            b.set(HOLD_X1 + 1, -1, z, mark);
        }
        for (double[] at : HOLD_SLOTS) {
            int x = (int) Math.floor(at[0]), z = (int) Math.floor(at[1]);
            b.set(x, -1, z, s == 1 ? "minecraft:oak_planks" : "minecraft:polished_andesite");
            machine(b, st, Role.HOLD, 0, x, x, z, z, 1);
        }
        labels.add(new Label((HOLD_X0 + HOLD_X1 + 1) / 2.0, 3.4, HOLD_Z0 - 0.5, 0, "<white><b>" + Role.HOLD.word + "</b>", 0.9f, 0x88000000, true));

        // the office (front right): glass walls to the hall, its own floor, the desk turned to the lines
        String post = s == 1 ? "minecraft:oak_planks" : "minecraft:white_concrete";
        String pane = "minecraft:glass_pane";
        b.fill(OFFICE_WALL_X, 0, BZ0 + 1, OFFICE_WALL_X, 2, OFFICE_WALL_Z, post);
        b.fill(OFFICE_WALL_X, 0, OFFICE_WALL_Z, BX1 - 1, 2, OFFICE_WALL_Z, post);
        for (int z = BZ0 + 2; z < OFFICE_WALL_Z; z++) if (z % 4 != 0) b.set(OFFICE_WALL_X, 1, z, pane + "[north=true,south=true]");
        for (int x = OFFICE_WALL_X + 1; x < BX1 - 1; x++) if (x % 4 != 0) b.set(x, 1, OFFICE_WALL_Z, pane + "[east=true,west=true]");
        for (int y = 0; y <= 1; y++) for (int z = 17; z <= 18; z++) b.air(OFFICE_WALL_X, y, z);   // its door
        b.fill(OFFICE_WALL_X + 1, -1, BZ0 + 1, BX1 - 1, -1, OFFICE_WALL_Z - 1, s == 1 ? "minecraft:oak_planks" : s >= 5 ? "minecraft:dark_oak_planks" : "minecraft:spruce_planks");
        machine(b, st, Role.DESK, 0, OFFICE_X, OFFICE_X, OFFICE_Z - 1, OFFICE_Z + 1, 0);
        b.prop(OFFICE_X + 0.5, OFFICE_Z + 0.5, "factory_office", 90);
        labels.add(new Label(OFFICE_X + 0.5, 2.9, OFFICE_Z + 0.5, 0, "<white>" + Role.DESK.word, 0.8f, 0x66000000, true));
        officeRoom(b, labels, s);

        // the clutter of the stage
        if (s == 1) {
            // drums, broken crates, cobwebs in the corners, a leaking pipe
            for (int[] d : new int[][]{{BX0 + 1, BZ0 + 1}, {BX0 + 2, BZ0 + 1}, {BX0 + 1, BZ0 + 2}, {33, BZ1 - 1}, {34, BZ1 - 1}}) b.set(d[0], 0, d[1], "minecraft:cauldron");
            for (int[] d : new int[][]{{BX0 + 1, 20}, {BX0 + 1, 21}, {BX0 + 2, 21}}) b.set(d[0], 0, d[1], "minecraft:oak_slab[type=bottom]");
            b.set(BX0 + 1, 1, 21, "minecraft:barrel[facing=up]");
            for (int[] d : new int[][]{{BX0 + 1, BZ0 + 1}, {BX1 - 1, BZ0 + 1}, {BX0 + 1, BZ1 - 1}, {BX1 - 1, BZ1 - 1}, {14, BZ1 - 1}, {6, BZ0 + 1}})
                b.set(d[0], WALL - 1, d[1], "minecraft:cobweb");
        } else {
            b.set(BX0 + 1, 0, BZ0 + 1, "minecraft:cauldron");
            b.set(BX0 + 2, 0, BZ0 + 1, "minecraft:cauldron");
        }
        if (s >= 3) {
            // walkways marked along the lines, safety signs, extinguishers by the doors
            for (int z = STOCK_Z1 + 2; z <= AISLE_Z0 - 1; z++) b.set(BX0 + 2, -1, z, "minecraft:lime_concrete");
            for (int[] e : new int[][]{{SHUTTER_X0 - 1, BZ0 + 1}, {SHUTTER_X1 + 1, BZ0 + 1}, {BACK_X1 + 2, BZ1 - 1}, {BX0 + 1, BZ0 + 5}}) {
                b.set(e[0], 0, e[1], "minecraft:barrier");
                b.prop(e[0] + 0.5, e[1] + 0.5, "factory_extinguisher", e[1] > BZ0 + 2 && e[0] == BX0 + 1 ? 270 : e[1] > 30 ? 180 : 0);
                labels.add(new Label(e[0] + 0.5, 1.7, e[1] + 0.5, 0, "<white><b>소화기", 0.45f, 0xCCB01E1E, true));
            }
            labels.add(new Label(BX0 + 0.1, 3.2, 16.0, 270, "<yellow><b>안전 제일</b>", 1.6f, 0xCC2A2A2A, false));
            labels.add(new Label(BX0 + 0.1, 3.2, 28.0, 270, "<white>정리 · 정돈 · 청결", 1.2f, 0xCC1E5E2E, false));
            labels.add(new Label(14.0, 3.6, BZ1 - 0.1, 180, "<white><b>무재해 목표 365일</b>", 1.4f, 0xCC1F3A8A, false));
        }
        if (s >= 4) {
            // the crane: runway beams along the walls, a bridge over the lines, its hook
            for (int z = BZ0 + 1; z <= BZ1 - 1; z++) {
                b.set(BX0 + 1, WALL, z, "minecraft:yellow_concrete");
                b.set(22, WALL, z, "minecraft:yellow_concrete");
            }
            for (int x = BX0 + 1; x <= 22; x++) b.set(x, WALL, 24, "minecraft:yellow_concrete");
            b.set(10, WALL - 1, 24, "minecraft:chain[axis=y]");
            b.set(10, WALL - 2, 24, "minecraft:lightning_rod[facing=down]");
        }
        if (s >= 5) {
            // the visitors' gallery along the left wall (up a stair), glass rail
            for (int x = BX0 + 1; x <= BX0 + 2; x++) {
                b.set(x, 0, 6, "minecraft:smooth_quartz_stairs[facing=south]");
                b.set(x, 0, 7, "minecraft:smooth_quartz");
                b.set(x, 1, 7, "minecraft:smooth_quartz_stairs[facing=south]");
                b.fill(x, 0, 8, x, 1, 8, "minecraft:smooth_quartz");
                b.set(x, 2, 8, "minecraft:smooth_quartz_stairs[facing=south]");
                for (int z = 9; z <= 30; z++) b.set(x, 2, z, "minecraft:smooth_quartz_slab[type=top]");
            }
            for (int z = 9; z <= 30; z++) b.set(BX0 + 3, 3, z, "minecraft:glass_pane[north=true,south=true]");
            labels.add(new Label(BX0 + 2.0, 4.6, 19.0, 0, "<aqua>견학로", 0.8f, 0x66000000, true));
            // frames on the office wall: awards
            labels.add(new Label(BX1 - 0.1, 2.0, 10.0, 90, "<gold><b>🏆 올해의 수출 기업</b>", 0.7f, 0xEE3B2A12, false));
            labels.add(new Label(BX1 - 0.1, 2.0, 12.5, 90, "<gold><b>품질 인증</b>\n<gray>KS · ISO 9001", 0.7f, 0xEE3B2A12, false));
        }
    }

    /**
     * The office round the desk (x 25 .. 34, z 6 .. 20; the desk's model stands in the middle): a sofa against the front
     * wall on a rug with a low table, bookshelves on the back wall, a counter with the coffee machine, plants, a floor
     * lamp, a board of the week's figures. 1단계 old and dusty, 5단계 smart.
     */
    private static void officeRoom(B b, List<Label> labels, int s) {
        boolean old = s == 1, smart = s >= 5;
        // the sofa (its back to the front wall), the rug, the low table
        String seat = old ? "minecraft:oak_stairs" : smart ? "minecraft:polished_blackstone_stairs" : "minecraft:dark_oak_stairs";
        for (int x = 25; x <= 28; x++) b.set(x, 0, BZ0 + 1, seat + "[facing=north]");
        String rug = old ? "minecraft:brown_carpet" : smart ? "minecraft:light_gray_carpet" : "minecraft:gray_carpet";
        for (int x = 25; x <= 28; x++) for (int z = BZ0 + 2; z <= BZ0 + 4; z++) b.set(x, 0, z, rug);
        String top = old ? "minecraft:oak_slab[type=bottom]" : smart ? "minecraft:smooth_quartz_slab[type=bottom]" : "minecraft:spruce_slab[type=bottom]";
        b.set(26, 0, BZ0 + 3, top);
        b.set(27, 0, BZ0 + 3, top);
        b.set(29, 0, BZ0 + 1, old ? "minecraft:potted_dead_bush" : "minecraft:potted_bamboo");
        // the back wall: bookshelves (1단계 one, the rest planks and cobwebs)
        for (int z = BZ0 + 1; z <= BZ0 + 4; z++)
            for (int y = 0; y <= 2; y++) {
                if (old && z > BZ0 + 1) {
                    if (y == 0) b.set(BX1 - 1, y, z, "minecraft:oak_planks");
                    continue;
                }
                b.set(BX1 - 1, y, z, "minecraft:bookshelf");
            }
        if (old) b.set(BX1 - 1, 1, BZ0 + 3, "minecraft:cobweb");
        // the counter by the door to the hall: the coffee machine, cups, a plant
        String counter = old ? "minecraft:oak_slab[type=top]" : smart ? "minecraft:smooth_quartz_slab[type=top]" : "minecraft:spruce_slab[type=top]";
        for (int z = 18; z <= 20; z++) b.set(BX1 - 1, 0, z, counter);
        b.set(BX1 - 1, 1, 18, "minecraft:lodestone");
        b.set(BX1 - 1, 1, 20, old ? "minecraft:potted_dead_bush" : "minecraft:potted_flowering_azalea_bush");
        labels.add(new Label(BX1 - 0.5, 2.3, 18.5, 0, "<white>☕", 0.6f, 0x00000000, true));
        // a plant in the corner by the desk, a floor lamp by the door
        b.set(BX1 - 1, 0, 11, old ? "minecraft:potted_dead_bush" : "minecraft:potted_fern");
        b.fill(25, 0, 20, 25, 1, 20, old ? "minecraft:oak_fence" : "minecraft:polished_blackstone_wall");
        b.set(25, 2, 20, "minecraft:lantern[hanging=false]");
        // the board of the week's figures on the back wall, a clock over the sofa
        if (!old) {
            labels.add(new Label(BX1 - 0.1, 2.2, 16.0, 90, "<white><b>생산 현황판</b>\n<gray>이번 주 목표 <green>▮▮▮▮▯\n<gray>무사고 <yellow>365일", 0.6f,
                    0xEE1E2A3A, false));
            labels.add(new Label(26.5, 2.6, BZ0 + 0.6, 0, "<white>🕒", 0.9f, 0x00000000, false));
        }
    }

    /** One line: the belt, ① 투입구, ② 가공기, ③ 포장대, ④ 적재 (3D pieces over barriers), its lane on the floor. */
    private static void line(B b, List<Station> st, List<Label> labels, int i, int lx, String mark) {
        // the lane on the floor: yellow lines either side, a dark strip under the belt
        for (int z = INPUT_Z - 2; z <= PALLET_Z + 1; z++) {
            b.set(lx - 3, -1, z, mark);
            b.set(lx + 3, -1, z, mark);
            b.set(lx, -1, z, "minecraft:polished_blackstone");
            b.set(lx + 1, -1, z, "minecraft:polished_blackstone");
        }
        String hit = "minecraft:barrier";
        b.fill(lx, 0, BELT_Z0, lx, 0, BELT_Z1, hit);   // only the belt itself: between the machines, room to stand on both sides
        b.prop(lx + 0.5, (BELT_Z0 + BELT_Z1 + 1) / 2.0, "factory_conveyor", LINE_YAW, LINE_SCALE);
        machine(b, st, Role.INPUT, i, lx - 1, lx + 1, INPUT_Z, INPUT_Z, 1);
        b.prop(lx + 0.5, INPUT_Z + 0.5, "factory_hopper", LINE_YAW, MACHINE_SCALE);
        machine(b, st, Role.PROCESS, i, lx - 1, lx + 1, PROCESS_Z, PROCESS_Z, 2);
        b.prop(lx + 0.5, PROCESS_Z + 0.5, "factory_processor", LINE_YAW, MACHINE_SCALE);
        machine(b, st, Role.PACK, i, lx - 2, lx + 2, PACK_Z, PACK_Z, 0);
        b.prop(lx + 0.5, PACK_Z + 0.5, "factory_pack_table", LINE_YAW, MACHINE_SCALE);
        b.fill(lx - 1, -1, PALLET_Z - 1, lx + 1, -1, PALLET_Z + 1, "minecraft:yellow_concrete");
        machine(b, st, Role.PALLET, i, lx - 1, lx + 2, PALLET_Z - 1, PALLET_Z + 1, 0);
        st.add(new Station(Role.PALLET, lx, -1, PALLET_Z, i));
        b.prop(lx + 0.5, PALLET_Z + 0.5, "factory_pallet_bay", LINE_YAW, LINE_SCALE);
        // signs: the line's number over ①; line 1's stations by name (the owner works them)
        labels.add(new Label(lx + 0.5, 4.2, INPUT_Z + 0.5, 0, "<white><b>" + i + "번 라인</b>" + (i > 1 ? " <gray>(직원)" : ""), 1.0f, 0x88000000, true));
        if (i == 1) {
            for (Role r : List.of(Role.INPUT, Role.PROCESS, Role.PACK, Role.PALLET)) {
                double y = switch (r) {
                    case PROCESS -> 3.4;
                    case INPUT -> 2.8;
                    default -> 2.2;
                };
                int z = switch (r) {
                    case INPUT -> INPUT_Z;
                    case PROCESS -> PROCESS_Z;
                    case PACK -> PACK_Z;
                    default -> PALLET_Z;
                };
                labels.add(new Label(lx + 0.5, y, z + 0.5, 0, "<white>" + r.word, 0.8f, 0x66000000, true));
            }
        }
    }

    // ------------------------------------------------------------------------------------------ outside: the stage's looks

    private static void outside(B b, List<Label> labels, int s, String name, String color) {
        labels.add(new Label((LEFT_X0 + LEFT_X1 + 1) / 2.0, 3.2, SHIP_Z0 + 2.5, 0, "<white><b>출하장</b>", 1.0f, 0x88000000, true));
        labels.add(new Label((LEFT_X0 + LEFT_X1 + 1) / 2.0, 3.6, (YARD_Z0 + YARD_Z1 + 1) / 2.0, 0, "<white><b>출하 물품</b>", 1.0f, 0x88000000, true));
        labels.add(new Label((LEFT_X0 + LEFT_X1 + 1) / 2.0, 2.6, (PARK_Z0 + PARK_Z1 + 1) / 2.0, 0, "<white>트럭 주차", 0.9f, 0x66000000, true));
        if (s == 1) {
            // the yard's junk: drums, a heap of old pallets, a broken cart
            for (int[] d : new int[][]{{-6, 12}, {-6, 13}, {-5, 12}, {-7, 30}, {37, 12}, {37, 13}}) b.set(d[0], 0, d[1], "minecraft:cauldron");
            for (int[] d : new int[][]{{-7, 18}, {-6, 18}, {-7, 19}}) b.set(d[0], 0, d[1], "minecraft:oak_slab[type=bottom]");
            b.set(-7, 1, 18, "minecraft:oak_slab[type=bottom]");
            b.set(37, 0, 30, "minecraft:composter");
            b.set(37, 0, 31, "minecraft:hay_block");
            b.set(-6, 0, 36, "minecraft:barrel[facing=up]");
            // wooden posts with a bare bulb along the road
            for (int z = 8; z <= 40; z += 16) {
                b.fill(ROAD_X1 + 1, 0, z, ROAD_X1 + 1, 2, z, "minecraft:oak_fence");
                b.set(ROAD_X1 + 1, 3, z, "minecraft:lantern[hanging=false]");
            }
            labels.add(new Label(ROAD_X1 + 1.5, 3.1, 0.5, 0, "<dark_gray>" + (name.isEmpty() ? "공장" : name), 0.7f, 0xCCC9B48A, true));
            return;
        }
        // 2단계: a neat yard: planters by the doors
        for (int x : new int[]{SHUTTER_X0 - 1, SHUTTER_X1 + 1}) {
            b.set(x, 0, BZ0 - 1, "minecraft:potted_azalea_bush");
        }
        if (s >= 3) {
            // street lamps along the road and the lane, flower beds in front and along the hall
            for (int z = 6; z <= LANE_Z0 - 2; z += 8) lamp(b, ROAD_X1 + 1, z, s);
            for (int x = ROAD_X1 + 6; x <= BX1; x += 10) lamp(b, x, LANE_Z1 + 1, s);
            for (int x = -7; x <= BX1 - 1; x++) {
                if (x >= SHUTTER_X0 - 1 && x <= SHUTTER_X1 + 1) continue;
                b.set(x, -1, 2, "minecraft:grass_block");
                b.set(x, -1, 3, "minecraft:grass_block");
                b.set(x, 0, 3, flower(x));
                if (Math.floorMod(x, 7) == 3) b.set(x, 0, 2, "minecraft:flowering_azalea");
                b.set(x, 0, 4, "minecraft:smooth_stone_slab[type=bottom]");
            }
            for (int z = BZ0 + 2; z <= BZ1 - 2; z++) {
                if (z == BZ0 + 3) continue;
                b.set(-6, -1, z, "minecraft:grass_block");
                if (z % 2 == 0) b.set(-6, 0, z, flower(z));
            }
            // the steel name sign by the gate
            b.fill(ROAD_X1 + 2, 0, 1, ROAD_X1 + 2, 2, 1, "minecraft:polished_andesite_wall");
            if (s < 5 && !name.isEmpty())
                labels.add(new Label(ROAD_X1 + 2.5, 3.2, 1.5, 180, "<white><b>" + name + "</b>", 1.2f, 0xFF000000 | rgb(color), false));
        }
        if (s >= 4) {
            // trees: a row along the right side, a few in front
            for (int z = 5; z <= Z1 - 4; z += 6) tree(b, 37, z);
            for (int x : new int[]{-2, 22}) tree(b, x, 2);
            // benches on the lawn
            for (int z : new int[]{14, 26}) {
                b.set(37, 0, z, "minecraft:spruce_stairs[facing=east]");
                b.set(37, 0, z + 1, "minecraft:spruce_stairs[facing=east]");
            }
            // the guard booth by the gate and its barrier arm (up)
            int gx0 = LEFT_X0, gx1 = LEFT_X0 + 3, gz0 = 1, gz1 = 3;
            b.fill(gx0, -1, gz0, gx1, -1, gz1, "minecraft:smooth_stone");
            for (int y = 0; y <= 2; y++) {
                for (int x = gx0; x <= gx1; x++) for (int z : new int[]{gz0, gz1}) b.set(x, y, z, y == 1 ? "minecraft:glass" : "minecraft:white_concrete");
                b.set(gx0, y, 2, y == 1 ? "minecraft:glass" : "minecraft:white_concrete");
                b.set(gx1, y, 2, y == 1 ? "minecraft:glass" : "minecraft:white_concrete");
            }
            b.air(gx1, 0, 2);
            b.air(gx1, 1, 2);
            b.fill(gx0, 3, gz0, gx1, 3, gz1, "minecraft:blue_concrete");
            b.set(gx0 + 1, 0, 2, "minecraft:spruce_slab[type=top]");
            for (int y = 0; y <= 5; y++) b.set(ROAD_X0 - 1, y, 1, y == 0 ? "minecraft:yellow_concrete" : y % 2 == 1 ? "minecraft:red_concrete" : "minecraft:white_concrete");
            labels.add(new Label(gx0 + 2.0, 3.8, 2.0, 0, "<white>경비실", 0.7f, 0x66000000, true));
        }
        if (s >= 5) {
            // the fountain in front of the hall
            for (int x = 3; x <= 7; x++) for (int z = 1; z <= 4; z++) {
                boolean rim = x == 3 || x == 7 || z == 1 || z == 4;
                if (rim) b.set(x, 0, z, "minecraft:smooth_quartz_slab[type=bottom]");
                else {
                    b.set(x, -1, z, "minecraft:water");
                    b.air(x, 0, z);
                }
            }
            b.set(5, -1, 2, "minecraft:quartz_pillar");
            b.set(5, 0, 2, "minecraft:quartz_pillar");
            b.set(5, 1, 2, "minecraft:sea_lantern");
            b.set(5, -2, 3, "minecraft:sea_lantern");
            // flags on three poles: the company's colour, white, blue
            String[] flags = {wool(color), "minecraft:white_wool", "minecraft:blue_wool"};
            for (int i = 0; i < 3; i++) {
                int x = 26 + i * 4;
                b.fill(x, 0, 2, x, 6, 2, "minecraft:end_rod[facing=up]");
                b.set(x + 1, 5, 2, flags[i]);
                b.set(x + 2, 5, 2, flags[i]);
                b.set(x + 1, 4, 2, flags[i]);
                b.set(x + 2, 4, 2, flags[i]);
            }
            // the sign tower by the gate: white stone and light, the name on it
            for (int y = 0; y <= 9; y++) for (int x = ROAD_X1 + 2; x <= ROAD_X1 + 3; x++) b.set(x, y, 1, y % 3 == 2 ? "minecraft:sea_lantern" : "minecraft:smooth_quartz");
            b.air(ROAD_X1 + 2, 0, 1);
            b.set(ROAD_X1 + 2, 0, 1, "minecraft:smooth_quartz");
            if (!name.isEmpty()) labels.add(new Label(ROAD_X1 + 3.0, 7.0, 0.94, 180, "<white><b>" + name + "</b>", 1.5f, 0xFF000000 | rgb(color), false));
            // stones and a flower path on the lawn
            for (int z = 2; z <= Z1 - 2; z += 2) {
                b.set(36, -1, z, "minecraft:polished_andesite");
                b.set(38, 0, z, flower(z + 1));
            }
            for (int[] r : new int[][]{{38, 9}, {36, 21}, {38, 33}, {-7, 24}}) {
                b.set(r[0], 0, r[1], "minecraft:mossy_cobblestone");
                b.set(r[0], 0, r[1] + 1, "minecraft:andesite_slab[type=bottom]");
            }
        }
    }

    private static void lamp(B b, int x, int z, int s) {
        b.fill(x, 0, z, x, 2, z, s >= 4 ? "minecraft:polished_blackstone_wall" : "minecraft:polished_andesite_wall");
        b.set(x, 3, z, s >= 4 ? "minecraft:sea_lantern" : "minecraft:lantern[hanging=false]");
    }

    private static void tree(B b, int x, int z) {
        b.set(x, -1, z, "minecraft:grass_block");
        for (int y = 0; y <= 2; y++) b.set(x, y, z, "minecraft:oak_log[axis=y]");
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (x + dx >= X1 || x + dx <= X0) continue;
            b.set(x + dx, 3, z + dz, "minecraft:oak_leaves[persistent=true]");
            if (dx == 0 || dz == 0) b.set(x + dx, 4, z + dz, "minecraft:oak_leaves[persistent=true]");
        }
        b.set(x, 3, z, "minecraft:oak_log[axis=y]");
    }

    private static String flower(int k) {
        return switch (Math.floorMod(k, 5)) {
            case 0 -> "minecraft:poppy";
            case 1 -> "minecraft:dandelion";
            case 2 -> "minecraft:azure_bluet";
            case 3 -> "minecraft:oxeye_daisy";
            default -> "minecraft:cornflower";
        };
    }

    // ------------------------------------------------------------------------------------------ colours

    private static final String[] DYES = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan",
            "purple", "blue", "brown", "green", "red", "black"};
    private static final int[] DYE_RGB = {0xCFD5D6, 0xE06100, 0xA9309F, 0x2389C6, 0xF0AF15, 0x5EA818, 0xD5658E, 0x36393D, 0x7D7D73, 0x157788,
            0x641F9C, 0x2C2E8F, 0x603B1F, 0x495B24, 0x8E2020, 0x080A0F};

    /** The dye nearest a colour (#rrggbb). */
    static String dye(String hex) {
        int c = rgb(hex), best = 0;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < DYES.length; i++) {
            int dr = ((c >> 16) & 0xFF) - ((DYE_RGB[i] >> 16) & 0xFF), dg = ((c >> 8) & 0xFF) - ((DYE_RGB[i] >> 8) & 0xFF), db = (c & 0xFF) - (DYE_RGB[i] & 0xFF);
            long d = (long) dr * dr + (long) dg * dg + (long) db * db;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return DYES[best];
    }

    static String concrete(String hex) {
        return "minecraft:" + dye(hex) + "_concrete";
    }

    static String wool(String hex) {
        return "minecraft:" + dye(hex) + "_wool";
    }

    /** #rrggbb as 0xrrggbb (white when it is not one). */
    static int rgb(String hex) {
        try {
            return Integer.parseInt(hex.startsWith("#") ? hex.substring(1) : hex, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return 0xFFFFFF;
        }
    }

    /**
     * How far a block of the front (or back) wall is from its nearer corner: the seams and the hazard stripe go by it, so
     * the two halves mirror each other about the shutter.
     */
    static int mirror(int x) {
        return Math.min(x - BX0, BX1 - x);
    }

    // ------------------------------------------------------------------------------------------ the lot on the chunk grid

    /** How the lot lies: 4 chunks across its front, 3 deep. */
    public static final int CHUNKS_WIDE = 4, CHUNKS_DEEP = 3;

    /**
     * The chunks a lot takes when its gate is in the chunk (cx, cz), facing that way (0 south .. 3 east: the way someone
     * at the gate looks in): the gate's chunk is the second of the front row.
     */
    public static List<long[]> lotChunks(int cx, int cz, int facing) {
        List<long[]> out = new ArrayList<>();
        int f = Math.floorMod(facing, 4);
        for (int across = -1; across <= 2; across++) {
            for (int deep = 0; deep < CHUNKS_DEEP; deep++) {
                long x, z;
                switch (f) {
                    // (the lot's right, as HallLayout.Site turns it: facing 0 = west, 1 = north, 2 = east, 3 = south)
                    case 0 -> { x = cx - across; z = cz + deep; }
                    case 1 -> { x = cx - deep; z = cz - across; }
                    case 2 -> { x = cx + across; z = cz - deep; }
                    default -> { x = cx + deep; z = cz + across; }
                }
                out.add(new long[]{x, z});
            }
        }
        return out;
    }

    /**
     * Where a lot stands (its site: the origin block and facing) so that it fills exactly the chunks {@link #lotChunks}
     * gives for the gate chunk (cx, cz), its yard floor at y - 1.
     */
    public static HallLayout.Site site(String world, int cx, int cz, int y, int facing) {
        HallLayout.Site o = new HallLayout.Site(world, 0, y, 0, facing);
        int[] box = o.box(new HallLayout.Box(X0, 0, 0, X1, 0, Z1));
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        for (long[] c : lotChunks(cx, cz, facing)) {
            minX = (int) Math.min(minX, c[0] * 16);
            minZ = (int) Math.min(minZ, c[1] * 16);
        }
        return new HallLayout.Site(world, minX - box[0], y, minZ - box[2], facing);
    }
}
