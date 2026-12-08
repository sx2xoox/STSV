package dev.stsv.economy.factory;

import dev.stsv.economy.hwatu.hall.HallLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A 공장 (README "회사 · 공장", docs: 5세대 공장 디자인 1 · 2장): the blue-roofed sandwich-panel factory of a Korean 공단 on
 * its owner's land, a lot of exactly 3 x 2 chunks. Pure (unit-tested; FactoryTest writes it as JSON for
 * tools/assetgen/factory_preview.py). {@link FactoryBuilder} puts it into the world.
 *
 * <p>Coordinates are the lot's own, as the 도박장's ({@link HallLayout}): x to the right of someone standing at the gate
 * looking in, z forward (into the lot), y up from the yard (y = -1 is the yard's floor block). Block states are written
 * for a lot facing south; {@link HallLayout.Site} turns them. The lot is x {@value #X0} .. {@value #X1} (48), z 0 ..
 * {@value #Z1} (32): the gate is on its front edge (z 0), the building at the back, its shutter facing the yard.
 *
 * <pre>
 *  z=31 ┌──────────────────────── 철창 울타리 ─────────────────────────────┐
 *  z=27 │        ┌───────── 1동 (x -12..11, z 12..27, 파란 박공지붕) ─────────┐  │
 *       │        │ [입고장 랙] z 26                      사무실 (책상 z 24) │  │
 *       │        │ ① 투입구 z 23                                            │  │
 *       │        │ ② 가공기 z 20 (레버)                                      │  │
 *       │        │ ③ 포장대 z 17                                            │  │
 *       │        │ ④ 팔레트 자리 z 14                                        │  │
 *  z=12 │        └────────── 셔터 (x -3..2) ─────────────────────────────────┘  │
 *       │                   [출하장 x -4..3, z 3..9]       [출하 랙 x 5..6, z 10] │
 *  z=0  └───────────── 정문 (x -5..4) ────────────────────────────────────────┘
 * </pre>
 */
public final class FactoryLayout {

    public static final int X0 = -24, X1 = 23, Z1 = 31;
    /** The building (1동). */
    public static final int BX0 = -12, BX1 = 11, BZ0 = 12, BZ1 = 27, WALL = 5;
    /** How high over the yard the lot is cleared. */
    public static final int CLEAR_TOP = 15;
    /** The shutter in 1동's front wall. */
    public static final int SHUTTER_X0 = -4, SHUTTER_X1 = 3;
    /** How deep under the yard its foundations go (at most). */
    public static final int FOUNDATION = 8;
    /**
     * The line (one at 1단계) runs across the hall at z {@value #LINE_Z}, from ① at x {@value #INPUT_X} to ④ at x
     * {@value #PALLET_X}; its pieces are drawn along z and turned a quarter (LINE_YAW: the drawing's back = the lot's right).
     */
    public static final int LINE_Z = 22, INPUT_X = 7, PROCESS_X = 2, PACK_X = -3, PALLET_X = -8, BELT_X0 = -6, BELT_X1 = 7, RACK_X = 6;
    public static final float LINE_YAW = 90;
    /** The office: the desk's middle block, the glass wall at its back (front right of the hall). */
    public static final int OFFICE_X = 7, OFFICE_Z = 15, OFFICE_WALL = 19;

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
        /** 출하 랙: the finished pallets, taken out as items */
        RACK("출하 랙"),
        /** 사장 책상: /회사 (order, vault, books) */
        DESK("사무실");

        public final String word;

        Role(String word) {
            this.word = word;
        }
    }

    /** A block that does something (lot coordinates). */
    public record Station(Role role, int x, int y, int z) {}

    /**
     * Printed text: a banner, a station's sign.
     *
     * @param billboard true: always turned to whoever looks (a station's sign); false: fixed, facing yaw (a banner on a wall)
     */
    public record Label(double x, double y, double z, float yaw, String text, float scale, int background, boolean billboard) {}

    /**
     * A 3D piece of the line (tools/assetgen/models/factory_line.py): an item display of {@code economy:model/<model>} standing
     * on the floor at (x, y, z) of the lot, turned yaw degrees from the lot's own (its drawing is in the lot's frame, so 0
     * for most). The block under it is a barrier: the clicks and the bumps.
     */
    public record Prop(double x, double y, double z, String model, float yaw, float scale) {}

    /** How much a prop's display is scaled (the models are drawn at a quarter: factory_line.py S): real size. */
    public static final float PROP_SCALE = 4f;
    /** The line's machines and belt are shown half as big again: big machines in a big hall. */
    public static final float LINE_SCALE = 6f;
    /** The machines over the belt (투입구 · 가공기 · 포장대) a little smaller than the belt's scale: room to stand between them. */
    public static final float MACHINE_SCALE = 5f;

    /** Everything built: what is cleared, the foundations, the blocks, the labels, the stations, the zones, the props. */
    public record Layout(List<HallLayout.Box> clear, List<HallLayout.Column> columns, List<HallLayout.Block> blocks, List<Label> labels,
                         List<Station> stations, HallLayout.Box ship, HallLayout.Box inside, HallLayout.Box bounds, HallLayout.Point pallet,
                         List<Prop> props) {

        public Station station(Role r) {
            for (Station s : stations) if (s.role() == r) return s;
            return null;
        }
    }

    private FactoryLayout() {}

    private static final Map<Integer, Layout> CACHE = new HashMap<>();

    /** The 1단계 factory (가내 공장), its banner reading name (MiniMessage, already escaped) in colour. */
    public static synchronized Layout of(int stage, String name, String color) {
        return of(stage, name, color, false);
    }

    /** A stage's factory, on the grown lot (big: 4 x 3 chunks, from 4단계) or the first one (3 x 2). */
    public static synchronized Layout of(int stage, String name, String color, boolean big) {
        return build(stage, name == null ? "" : name, color, big && stage >= BIG_STAGE);
    }

    /** The blocks of a stage (no banner text): the same object every time. */
    public static synchronized Layout of(int stage) {
        return of(stage, false);
    }

    /** The blocks of a stage on the first or the grown lot (no banner text): the same object every time. */
    public static synchronized Layout of(int stage, boolean big) {
        boolean b = big && stage >= BIG_STAGE;
        return CACHE.computeIfAbsent(stage * 2 + (b ? 1 : 0), k -> build(stage, "", "#3d7be0", b));
    }

    /** From this stage the lot grows to 4 x 3 chunks (the 물류 창고 and the truck yard: {@link #grounds}). */
    public static final int BIG_STAGE = 4;
    /** The grown lot's right and back edges: one chunk more on the right (x 24 .. 39), one more at the back (z 32 .. 47). */
    public static final int XB1 = 39, ZB1 = 47;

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

        void fill(int x0, int y0, int z0, int x1, int y1, int z1, String data) {
            for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
                for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                    for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) set(x, y, z, data);
        }

        static long key(int x, int y, int z) {
            return ((long) (x + 512) << 32) | ((long) (y + 512) << 16) | (z + 512);
        }
    }

    /** A machine of the line: barriers over x0 .. x1, z0 .. z1, up to y top, each one of its stations. */
    private static void machine(B b, List<Station> st, Role r, int x0, int x1, int z0, int z1, int top) {
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++)
                for (int y = 0; y <= top; y++) {
                    b.set(x, y, z, "minecraft:barrier");
                    st.add(new Station(r, x, y, z));
                }
    }

    /** The roof's height over the building at a column x (a low gable, its ridge along z). */
    public static int roof(int x) {
        int edge = Math.min(x - (BX0 - 1), (BX1 + 1) - x);
        return WALL + 1 + Math.max(0, edge) / 3;
    }

    private static Layout build(int stage, String name, String color, boolean big) {
        B b = new B();
        int x1 = big ? XB1 : X1, z1 = big ? ZB1 : Z1;
        // the yard: grey concrete, white parking lines, a yellow 출하장 box
        b.fill(X0, -1, 0, x1, -1, z1, "minecraft:gray_concrete");
        for (int x = X0 + 2; x <= -8; x += 4) b.fill(x, -1, 2, x, -1, 8, "minecraft:white_concrete");
        for (int x = 8; x <= X1 - 2; x += 4) b.fill(x, -1, 2, x, -1, 8, "minecraft:white_concrete");
        HallLayout.Box ship = new HallLayout.Box(-4, 0, 3, 3, 3, 9);
        for (int x = ship.minX(); x <= ship.maxX(); x++) {
            b.set(x, -1, ship.minZ(), "minecraft:yellow_concrete");
            b.set(x, -1, ship.maxZ(), "minecraft:yellow_concrete");
        }
        for (int z = ship.minZ(); z <= ship.maxZ(); z++) {
            b.set(ship.minX(), -1, z, "minecraft:yellow_concrete");
            b.set(ship.maxX(), -1, z, "minecraft:yellow_concrete");
        }
        // the fence: iron bars, a stone-brick post every 4, the gate open (x -5 .. 4)
        for (int x = X0; x <= x1; x++) {
            for (int z : new int[]{0, z1}) {
                if (z == 0 && x >= -5 && x <= 4) continue;
                if (big && z == 0 && x >= TG0 && x <= TG1) continue;
                b.set(x, 0, z, (x - X0) % 4 == 0 || x == x1 ? "minecraft:stone_brick_wall" : "minecraft:iron_bars[east=true,west=true]");
            }
        }
        for (int z = 1; z < z1; z++) {
            for (int x : new int[]{X0, x1}) b.set(x, 0, z, z % 4 == 0 ? "minecraft:stone_brick_wall" : "minecraft:iron_bars[north=true,south=true]");
        }
        b.set(-6, 0, 0, "minecraft:stone_brick_wall");
        b.set(5, 0, 0, "minecraft:stone_brick_wall");
        b.set(-6, 1, 0, "minecraft:yellow_concrete");
        b.set(5, 1, 0, "minecraft:yellow_concrete");
        b.set(-6, 2, 0, "minecraft:black_concrete");
        b.set(5, 2, 0, "minecraft:black_concrete");

        // 1동: floor, walls (white panels, a light grey seam every 2, grey footing), a band of windows, the gable roof
        b.fill(BX0, -1, BZ0, BX1, -1, BZ1, "minecraft:smooth_stone");
        for (int y = 0; y <= WALL; y++) {
            for (int x = BX0; x <= BX1; x++) {
                for (int z : new int[]{BZ0, BZ1}) b.set(x, y, z, wall(mirror(x), y));
            }
            for (int z = BZ0 + 1; z < BZ1; z++) {
                for (int x : new int[]{BX0, BX1}) b.set(x, y, z, wall(z, y));
            }
        }
        // the hazard stripe along the front footing
        for (int x = BX0; x <= BX1; x++) b.set(x, 0, BZ0, mirror(x) % 2 == 0 ? "minecraft:yellow_concrete" : "minecraft:black_concrete");
        // windows: a high band on the sides and back
        for (int z = BZ0 + 2; z <= BZ1 - 2; z++) {
            if (z % 4 == 0) continue;
            for (int x : new int[]{BX0, BX1}) b.set(x, 3, z, "minecraft:light_gray_stained_glass_pane[north=true,south=true]");
        }
        for (int x = BX0 + 2; x <= BX1 - 2; x++) {
            if (x % 4 == 0) continue;
            b.set(x, 3, BZ1, "minecraft:light_gray_stained_glass_pane[east=true,west=true]");
        }
        // the shutter (x -4 .. 3, open 4 high: a forklift with a pallet goes through) with the rolled-up drum over it,
        // and a side door on the right
        for (int x = SHUTTER_X0; x <= SHUTTER_X1; x++) {
            for (int y = 0; y <= 3; y++) b.blocks.remove(B.key(x, y, BZ0));
            b.set(x, 4, BZ0, "minecraft:iron_block");
            b.set(x, -1, BZ0, "minecraft:smooth_stone");
        }
        b.set(SHUTTER_X0 - 1, 4, BZ0 - 1, "minecraft:iron_trapdoor[facing=north,half=top,open=false]");
        b.set(SHUTTER_X1 + 1, 4, BZ0 - 1, "minecraft:iron_trapdoor[facing=north,half=top,open=false]");
        for (int y = 0; y <= 1; y++) b.blocks.remove(B.key(BX1, y, BZ1 - 3));
        // the roof: blue concrete in steps (a ridge along z), the gables filled, an iron trim at the eaves
        for (int x = BX0 - 1; x <= BX1 + 1; x++) {
            int y = roof(x);
            for (int z = BZ0 - 1; z <= BZ1 + 1; z++) b.set(x, y, z, "minecraft:blue_concrete");
            for (int yy = WALL + 1; yy < y; yy++) {
                if (x < BX0 || x > BX1) continue;
                b.set(x, yy, BZ0, "minecraft:white_concrete");
                b.set(x, yy, BZ1, "minecraft:white_concrete");
            }
        }
        // lights in the roof: two rows over the hall
        for (int z : new int[]{16, 22}) for (int x : new int[]{-8, -1, 0, 7}) b.set(x, roof(x), z, "minecraft:sea_lantern");
        // a small fan on the roof
        b.set(0, roof(0) + 1, 22, "minecraft:iron_bars");

        List<Station> st = new ArrayList<>();
        // the line runs across the hall (x), from the 입고장 at the back right to the 적재 칸 at the left: 3D pieces
        // (factory_line.py, turned a quarter: LINE_YAW) over barriers that take the clicks and the bumps
        String hit = "minecraft:barrier";
        // 입고장 랙: blue pallet racking along the back wall, behind ①, two levels of goods
        for (int x = RACK_X - 3; x <= RACK_X + 3; x++) {
            for (int y = 0; y <= 1; y++) {
                b.set(x, y, BZ1 - 1, hit);
                st.add(new Station(Role.STOCK, x, y, BZ1 - 1));
            }
        }
        b.prop(RACK_X + 0.5, BZ1 - 0.55, "factory_stock_rack", 0);
        // the line's lane on the floor: yellow lines either side, a dark strip under the belt
        for (int x = PALLET_X - 1; x <= INPUT_X + 2; x++) {
            if (x < 3) b.set(x, -1, LINE_Z - 3, "minecraft:yellow_concrete");   // (the office's glass wall on the right)
            b.set(x, -1, LINE_Z + 3, "minecraft:yellow_concrete");
            b.set(x, -1, LINE_Z, "minecraft:polished_blackstone");
            b.set(x, -1, LINE_Z + 1, "minecraft:polished_blackstone");
        }
        // the belt: one long conveyor from ① to ④ (barriers under it: nobody walks through the belt)
        b.fill(BELT_X0, 0, LINE_Z, BELT_X1, 0, LINE_Z, hit);   // only the belt itself: between the machines, room to stand on both sides
        b.prop((BELT_X0 + BELT_X1 + 1) / 2.0, LINE_Z + 0.5, "factory_conveyor", LINE_YAW, LINE_SCALE);
        // ① 투입구: the feed hopper over the belt's start
        machine(b, st, Role.INPUT, INPUT_X, INPUT_X, LINE_Z - 2, LINE_Z + 1, 1);
        b.prop(INPUT_X + 0.5, LINE_Z + 0.5, "factory_hopper", LINE_YAW, MACHINE_SCALE);
        // ② 가공기: the process cabinet over the belt, its operator panel and lever on the hall's side
        machine(b, st, Role.PROCESS, PROCESS_X, PROCESS_X, LINE_Z - 1, LINE_Z + 1, 2);
        b.prop(PROCESS_X + 0.5, LINE_Z + 0.5, "factory_processor", LINE_YAW, MACHINE_SCALE);
        // ③ 포장대: the stainless table across the belt
        machine(b, st, Role.PACK, PACK_X, PACK_X, LINE_Z - 2, LINE_Z + 2, 0);
        b.prop(PACK_X + 0.5, LINE_Z + 0.5, "factory_pack_table", LINE_YAW, MACHINE_SCALE);
        // ④ 적재: the floor scale at the belt's end (a yellow square under it), the hall open in front of it for the
        // forklift; the boxes stack on it as displays
        b.fill(PALLET_X - 1, -1, LINE_Z - 1, PALLET_X + 1, -1, LINE_Z + 1, "minecraft:yellow_concrete");
        machine(b, st, Role.PALLET, PALLET_X - 1, PALLET_X + 1, LINE_Z - 1, LINE_Z + 2, 0);
        st.add(new Station(Role.PALLET, PALLET_X, -1, LINE_Z));
        b.prop(PALLET_X + 0.5, LINE_Z + 0.5, "factory_pallet_bay", LINE_YAW, LINE_SCALE);
        // the forklift's lane to the shutter: yellow arrows on the floor
        for (int z = BZ0 + 2; z <= LINE_Z - 3; z += 2) b.set(PALLET_X, -1, z, "minecraft:yellow_concrete");
        for (int x = PALLET_X + 2; x <= -5; x += 2) b.set(x, -1, BZ0 + 2, "minecraft:yellow_concrete");
        // the office (front right, glass towards the line): one piece (desk, monitor, chair, cabinet, whiteboard, safe,
        // cooler, plant), turned to face the hall
        for (int x = OFFICE_X - 1; x <= OFFICE_X + 1; x++) {
            b.set(x, 0, OFFICE_Z, hit);
            st.add(new Station(Role.DESK, x, 0, OFFICE_Z));
        }
        b.prop(OFFICE_X + 0.5, OFFICE_Z + 0.5, "factory_office", 180);
        b.fill(3, 0, BZ0 + 1, 3, 2, OFFICE_WALL, "minecraft:white_concrete");      // its glass walls
        b.fill(3, 0, OFFICE_WALL, BX1 - 1, 2, OFFICE_WALL, "minecraft:white_concrete");
        for (int z = BZ0 + 2; z < OFFICE_WALL; z++) b.set(3, 1, z, "minecraft:glass_pane[north=true,south=true]");
        for (int x = 4; x < BX1 - 1; x++) b.set(x, 1, OFFICE_WALL, "minecraft:glass_pane[east=true,west=true]");
        for (int y = 0; y <= 1; y++) b.blocks.remove(B.key(3, y, OFFICE_WALL - 2));    // its door
        b.fill(4, -1, BZ0 + 1, BX1 - 1, -1, OFFICE_WALL - 1, "minecraft:spruce_planks");
        // 출하 랙: an orange rack by the shutter, outside
        for (int x = 5; x <= 6; x++) {
            for (int y = 0; y <= 1; y++) {
                b.set(x, y, 10, hit);
                st.add(new Station(Role.RACK, x, y, 10));
            }
        }
        b.prop(6.0, 10.5, "factory_ship_rack", 0);
        // the yard's clutter: drums, a stack of empty pallets
        b.set(-10, 0, 9, "minecraft:cauldron");
        b.set(-11, 0, 9, "minecraft:cauldron");
        b.set(-10, 0, 10, "minecraft:oak_slab[type=bottom]");
        b.set(-11, 0, 10, "minecraft:oak_slab[type=bottom]");

        if (stage >= 2) annex(b);
        if (stage >= 3) automation(b);
        if (stage >= 4) bigYard(b, st);
        if (stage >= 5) headOffice(b);
        if (big) grounds(b, st);

        List<Label> labels = new ArrayList<>();
        String c = color == null ? "#3d7be0" : color;
        // the banner over the shutter: white cloth, the company's name in its colour; from 2단계 a steel sign (white
        // letters on the company colour)
        // the company's name big on the front gable (over the shutter), readable from the gate
        if (!name.isEmpty()) {
            if (stage >= 2) labels.add(new Label(0.0, WALL + 1.1, BZ0 - 0.06, 180, "<white><b>" + name + "</b>", 5.0f, 0xFF000000 | rgb(c), false));
            else labels.add(new Label(0.0, WALL + 1.1, BZ0 - 0.06, 180, "<" + c + "><b>" + name + "</b>", 4.6f, 0xF2FFFFFF, false));
        }
        if (stage >= 2) labels.add(new Label(-18, 3.2, 13.9, 180, "<white>포장동", 1.0f, 0x99000000, false));
        if (stage >= 3) labels.add(new Label((CX0 + CX1) / 2.0 + 0.5, 3.2, CZ0 - 0.1, 180, "<white>자동화동", 1.0f, 0x99000000, false));
        if (stage >= 4) {
            labels.add(new Label(-18.5, 10.6, 4.5, 0, "<white>원료 사일로", 1.0f, 0x99000000, true));
            labels.add(new Label(SILO_IN_X + 0.5, 2.2, SILO_IN_Z + 0.5, 0, "<white>입고장", 0.8f, 0x66000000, true));
            labels.add(new Label(CRANE_X + 0.5, 2.2, CRANE_Z + 0.5, 0, "<white>" + Role.RACK.word, 0.8f, 0x66000000, true));
        }
        if (big) {
            labels.add(new Label((WX0 + WX1) / 2.0 + 0.5, WWALL + 0.2, WZ0 - 0.1, 180, "<white><b>물류 창고</b>", 2.0f, 0xFF000000 | rgb(c), false));
            labels.add(new Label((TG0 + TG1) / 2.0 + 0.5, 3.4, 0.5, 0, "<white>화물 출입구", 1.2f, 0xCC1F2A44, true));
            for (int cx : new int[]{-12, 6, 27}) labels.add(new Label(cx + 0.5, 3.6, WZ1 - 1.5, 0, "<white>입고장", 0.8f, 0x66000000, true));
            labels.add(new Label(33.0, 2.9, WZ0 + 2.5, 0, "<white>" + Role.RACK.word, 0.8f, 0x66000000, true));
            labels.add(new Label(TG1 + 2.5, 3.4, 3.5, 0, "<white>경비실", 0.8f, 0x66000000, true));
        }
        if (stage >= 5 && !name.isEmpty())
            labels.add(new Label((HX0 + HX1) / 2.0 + 0.5, HTOP + 1.2, HZ0 - 0.1, 180, "<white><b>" + name + "</b> <gray>본사", 1.6f, 0xFF000000 | rgb(c), false));
        for (Role r : List.of(Role.STOCK, Role.INPUT, Role.PROCESS, Role.PACK, Role.PALLET, Role.RACK, Role.DESK)) {
            double y = switch (r) {
                case STOCK, RACK, DESK -> 2.9;
                case PROCESS -> 3.4;
                case INPUT -> 2.6;
                default -> 2.2;
            };
            double[] at = switch (r) {
                case STOCK -> new double[]{RACK_X + 0.5, BZ1 - 0.5};
                case INPUT -> new double[]{INPUT_X + 0.5, LINE_Z + 0.5};
                case PROCESS -> new double[]{PROCESS_X + 0.5, LINE_Z + 0.5};
                case PACK -> new double[]{PACK_X + 0.5, LINE_Z + 0.5};
                case PALLET -> new double[]{PALLET_X + 0.5, LINE_Z + 0.5};
                case RACK -> new double[]{6.0, 10.5};
                default -> new double[]{OFFICE_X + 0.5, OFFICE_Z + 0.5};
            };
            labels.add(new Label(at[0], y, at[1], 0, "<white>" + r.word, 0.8f, 0x66000000, true));
        }
        List<HallLayout.Column> cols = new ArrayList<>();
        for (int x = X0; x <= x1; x++) for (int z = 0; z <= z1; z++) cols.add(new HallLayout.Column(x, z, -2, FOUNDATION, "minecraft:dirt"));
        HallLayout.Box bounds = new HallLayout.Box(X0, -1 - FOUNDATION, 0, x1, CLEAR_TOP, z1);
        return new Layout(List.of(new HallLayout.Box(X0, 0, 0, x1, CLEAR_TOP, z1)), List.copyOf(cols), List.copyOf(b.blocks.values()),
                List.copyOf(labels), List.copyOf(st), ship, new HallLayout.Box(BX0 + 1, 0, BZ0 + 1, BX1 - 1, WALL, BZ1 - 1), bounds,
                new HallLayout.Point(PALLET_X + 0.5, 0.25, LINE_Z + 0.5, 0), List.copyOf(b.props));
    }

    /** Which look of the line a factory standing in the world has (Company more "decor"): 3 = the line across the hall. */
    public static final String DECOR = "7";

    /**
     * What turns a factory built before today's line into today's, without building the whole lot again: 1동 (walls,
     * roof, everything in it) and from 3단계 the belt over to the 자동화동 and its inside, each block as the layout has it
     * and air where it has none. The yard, the other buildings and whatever stands outside them are left alone.
     */
    public static List<HallLayout.Block> refit(int stage, boolean big) {
        Layout l = of(stage, big);
        Map<Long, HallLayout.Block> now = new LinkedHashMap<>();
        for (HallLayout.Block b : l.blocks()) now.put(B.key(b.x(), b.y(), b.z()), b);
        List<int[]> boxes = new ArrayList<>();
        boxes.add(new int[]{BX0 - 1, -1, BZ0 - 1, BX1 + 1, CLEAR_TOP, BZ1 + 1});
        if (stage >= 2) boxes.add(new int[]{-5, 4, 2, 4, 5, 10});   // the 출하장 canopy's roof (glass since DECOR 5)
        if (stage >= 4) {   // the silos' intake and the crane's stand (since DECOR 5)
            boxes.add(new int[]{SILO_IN_X, 0, SILO_IN_Z, SILO_IN_X, 0, SILO_IN_Z});
            boxes.add(new int[]{CRANE_X, 0, CRANE_Z, CRANE_X, 0, CRANE_Z});
        }
        if (stage >= 3) {
            boxes.add(new int[]{BX1 + 2, -1, CZ0, CX0 - 1, CWALL, CZ1});
            boxes.add(new int[]{CX0 + 1, -1, CZ0 + 1, CX1 - 1, CWALL, CZ1 - 1});
        }
        List<HallLayout.Block> out = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (int[] bx : boxes) {
            for (int x = bx[0]; x <= bx[3]; x++)
                for (int y = bx[1]; y <= bx[4]; y++)
                    for (int z = bx[2]; z <= bx[5]; z++) {
                        long k = B.key(x, y, z);
                        if (!seen.add(k)) continue;
                        HallLayout.Block b = now.get(k);
                        out.add(b != null ? b : new HallLayout.Block(x, y, z, "minecraft:air"));
                    }
        }
        return out;
    }

    /** The 자동화동 (3단계, right of 1동): x {@value #CX0} .. {@value #CX1}, z {@value #CZ0} .. {@value #CZ1}. */
    public static final int CX0 = 14, CX1 = 21, CZ0 = 13, CZ1 = 25, CWALL = 4;

    /**
     * 3단계 자동화: the 자동화동 on the right, joined to 1동 by a covered belt (z 15 .. 16): robot arms (grindstones on end rods)
     * over a belt, a 직원 휴게실 corner (a table, a coffee machine), a stack (brick chimney) at the back.
     */
    private static void automation(B b) {
        b.fill(CX0, -1, CZ0, CX1, -1, CZ1, "minecraft:smooth_stone");
        for (int y = 0; y <= CWALL; y++) {
            for (int x = CX0; x <= CX1; x++) for (int z : new int[]{CZ0, CZ1}) b.set(x, y, z, wall(x, y));
            for (int z = CZ0 + 1; z < CZ1; z++) for (int x : new int[]{CX0, CX1}) b.set(x, y, z, wall(z, y));
        }
        for (int x = CX0; x <= CX1; x++) b.set(x, 0, CZ0, Math.floorMod(x, 2) == 0 ? "minecraft:yellow_concrete" : "minecraft:black_concrete");
        for (int z = CZ0 + 2; z <= CZ1 - 2; z++) if (z % 3 != 0) b.set(CX1, 2, z, "minecraft:light_gray_stained_glass_pane[north=true,south=true]");
        b.fill(CX0 - 1, CWALL + 1, CZ0 - 1, CX1 + 1, CWALL + 1, CZ1 + 1, "minecraft:blue_concrete");
        for (int z = CZ0 + 2; z <= CZ1 - 2; z += 4) b.set((CX0 + CX1) / 2, CWALL + 1, z, "minecraft:sea_lantern");
        // the covered belt from 1동's right wall, beside the line's start
        for (int z = LINE_Z; z <= LINE_Z + 1; z++) {
            for (int y = 0; y <= 2; y++) {
                b.blocks.remove(B.key(BX1, y, z));
                b.blocks.remove(B.key(CX0, y, z));
            }
            for (int x = BX1; x <= CX0; x++) b.set(x, -1, z, "minecraft:polished_blackstone");
        }
        for (int x = BX1 + 1; x < CX0; x++) {
            for (int y = 0; y <= 2; y++) {
                b.set(x, y, LINE_Z - 1, "minecraft:light_gray_stained_glass_pane[east=true,west=true]");
                b.set(x, y, LINE_Z + 2, "minecraft:light_gray_stained_glass_pane[east=true,west=true]");
            }
            b.fill(x, 3, LINE_Z - 1, x, 3, LINE_Z + 2, "minecraft:blue_concrete");
        }
        // inside: the belt in, down past the arms, on to the packing robot
        for (int z = 17; z <= LINE_Z; z++) b.set(CX0 + 1, -1, z, "minecraft:polished_blackstone");
        for (int x = CX0 + 1; x < CX1; x++) b.set(x, -1, 16, "minecraft:polished_blackstone");
        for (int x : new int[]{CX0 + 2, CX0 + 5}) {
            b.set(x, 0, 18, "minecraft:barrier");
            b.prop(x + 0.5, 18.5, "factory_robot_arm", 180);
        }
        b.fill(CX1 - 2, 0, 14, CX1 - 1, 0, 15, "minecraft:barrier");
        b.prop(CX1 - 1.2, 14.75, "factory_packer", 0);
        // the 직원 휴게실: a table with stools, a coffee machine
        b.set(CX0 + 2, 0, CZ1 - 2, "minecraft:spruce_slab[type=top]");
        b.set(CX0 + 3, 0, CZ1 - 2, "minecraft:spruce_slab[type=top]");
        b.set(CX0 + 2, 0, CZ1 - 3, "minecraft:oak_trapdoor[half=top,open=false]");
        b.set(CX0 + 3, 0, CZ1 - 3, "minecraft:oak_trapdoor[half=top,open=false]");
        b.set(CX1 - 1, 0, CZ1 - 1, "minecraft:smoker[facing=north]");
        // the stack: brick, up past the roofs, a lantern-lit top
        b.fill(CX1 - 1, 0, CZ1 + 2, CX1, 11, CZ1 + 3, "minecraft:bricks");
        b.set(CX1 - 1, 12, CZ1 + 2, "minecraft:campfire[lit=true]");
    }

    /**
     * 4단계 대형 공장: two raw-material silos at the front left (white towers, a ladder, a cone of a top), a gantry over the
     * 출하장 canopy (yellow beams), a second truck bay marked on the yard.
     */
    private static void bigYard(B b, List<Station> st) {
        for (int[] at : new int[][]{{-21, 4}, {-17, 4}}) {
            int cx = at[0], cz = at[1];
            for (int y = 0; y <= 8; y++) {
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    b.set(cx + dx, y, cz + dz, y == 0 ? "minecraft:gray_concrete" : "minecraft:white_concrete");
                }
            }
            b.set(cx, 9, cz, "minecraft:white_concrete");
            b.set(cx, 10, cz, "minecraft:lightning_rod[facing=up]");
            for (int y = 1; y <= 8; y++) b.set(cx, y, cz - 2, "minecraft:ladder[facing=north]");
        }
        b.fill(-20, 9, 4, -18, 9, 4, "minecraft:iron_bars[east=true,west=true]");
        // between the silos their intake: another 입고장 (what goes in fills the silos)
        b.set(SILO_IN_X, 0, SILO_IN_Z, "minecraft:barrier");
        st.add(new Station(Role.STOCK, SILO_IN_X, 0, SILO_IN_Z));
        b.prop(SILO_IN_X + 0.5, SILO_IN_Z + 0.5, "factory_hopper", 0, 2.5f);
        // the gantry: yellow posts by the canopy, a beam over it, a hook
        for (int x : new int[]{-7, 6}) b.fill(x, 0, 6, x, 7, 6, "minecraft:yellow_concrete");
        b.fill(-7, 8, 6, 6, 8, 6, "minecraft:yellow_concrete");
        b.set(0, 7, 6, "minecraft:chain[axis=y]");
        b.set(0, 6, 6, "minecraft:lightning_rod[facing=down]");
        // by the gantry's right post the crane's pallet stand: another 출하 랙 (what the crane lifts onto the trucks)
        b.set(CRANE_X, 0, CRANE_Z, "minecraft:barrier");
        st.add(new Station(Role.RACK, CRANE_X, 0, CRANE_Z));
        b.prop(CRANE_X + 0.5, CRANE_Z + 0.5, "factory_ship_rack", 90, 2.5f);
        // a second truck bay on the right of the yard (yellow lines)
        for (int z = 3; z <= 9; z++) {
            b.set(8, -1, z, "minecraft:yellow_concrete");
            b.set(12, -1, z, "minecraft:yellow_concrete");
        }
    }

    /** 4단계 yard: the silos' intake (a 입고장) between the silos, the crane's pallet stand (a 출하 랙) by the gantry. */
    public static final int SILO_IN_X = -19, SILO_IN_Z = 4, CRANE_X = 7, CRANE_Z = 6;

    /** The 본사 (5단계): a glass office tower at the front right, x {@value #HX0} .. {@value #HX1}, z {@value #HZ0} .. {@value #HZ1}. */
    public static final int HX0 = 15, HX1 = 21, HZ0 = 2, HZ1 = 9, HTOP = 13;

    private static void headOffice(B b) {
        b.fill(HX0, -1, HZ0, HX1, -1, HZ1, "minecraft:polished_andesite");
        for (int y = 0; y <= HTOP; y++) {
            boolean floor = y % 4 == 0;
            for (int x = HX0; x <= HX1; x++) for (int z : new int[]{HZ0, HZ1}) {
                boolean post = x == HX0 || x == HX1;
                b.set(x, y, z, floor || post ? "minecraft:light_gray_concrete" : "minecraft:light_blue_stained_glass");
            }
            for (int z = HZ0 + 1; z < HZ1; z++) for (int x : new int[]{HX0, HX1}) {
                b.set(x, y, z, floor ? "minecraft:light_gray_concrete" : "minecraft:light_blue_stained_glass");
            }
        }
        for (int y = 4; y < HTOP; y += 4) b.fill(HX0 + 1, y, HZ0 + 1, HX1 - 1, y, HZ1 - 1, "minecraft:smooth_quartz");
        b.fill(HX0, HTOP + 1, HZ0, HX1, HTOP + 1, HZ1, "minecraft:light_gray_concrete");
        b.set((HX0 + HX1) / 2, HTOP + 1, (HZ0 + HZ1) / 2, "minecraft:sea_lantern");
        // the entrance: a glass door in the front, a lobby floor
        for (int y = 0; y <= 1; y++) b.blocks.remove(B.key((HX0 + HX1) / 2, y, HZ0));
        b.fill(HX0 + 1, -1, HZ0 + 1, HX1 - 1, -1, HZ1 - 1, "minecraft:polished_diorite");
        b.set(HX0 + 2, 0, HZ1 - 2, "minecraft:spruce_slab[type=top]");
        b.set(HX0 + 3, 0, HZ1 - 2, "minecraft:spruce_slab[type=top]");
    }

    /** The truck gate in the grown lot's front fence (x {@value #TG0} .. {@value #TG1}), the road from it up the right. */
    public static final int TG0 = 28, TG1 = 35;
    /** The 물류 창고 (4단계 grown lot, at the back): x {@value #WX0} .. {@value #WX1}, z {@value #WZ0} .. {@value #WZ1}. */
    public static final int WX0 = -20, WX1 = 36, WZ0 = 35, WZ1 = 45, WWALL = 7;
    /** Its three loading docks (shutters in the front wall): x from .. to. */
    static final int[][] DOCKS = {{-14, -10}, {4, 8}, {24, 30}};

    /**
     * The grown lot (4 x 3 chunks): a second gate for trucks on the right, a road up to the back, and the 물류 창고: a long
     * panel warehouse with three dock shutters, three racks of goods along its back wall (more 입고장: drop goods there),
     * a second 출하 랙 inside its right dock, a guard booth by the truck gate, lamp posts along the road.
     */
    private static void grounds(B b, List<Station> st) {
        // the truck gate: posts like the main gate's
        b.set(TG0 - 1, 0, 0, "minecraft:stone_brick_wall");
        b.set(TG1 + 1, 0, 0, "minecraft:stone_brick_wall");
        b.set(TG0 - 1, 1, 0, "minecraft:yellow_concrete");
        b.set(TG1 + 1, 1, 0, "minecraft:yellow_concrete");
        b.set(TG0 - 1, 2, 0, "minecraft:black_concrete");
        b.set(TG1 + 1, 2, 0, "minecraft:black_concrete");
        // the road: asphalt from the gate to the apron, white edges, a dashed yellow middle
        for (int z = 0; z <= 33; z++) {
            for (int x = TG0; x <= TG1; x++) b.set(x, -1, z, "minecraft:black_concrete");
            if (z >= 1) {
                b.set(TG0, -1, z, "minecraft:white_concrete");
                b.set(TG1, -1, z, "minecraft:white_concrete");
            }
            if (z % 4 < 2) b.set((TG0 + TG1) / 2, -1, z, "minecraft:yellow_concrete");
        }
        // the apron in front of the warehouse, the docks' bays marked
        for (int x = WX0; x <= WX1; x++) for (int z = 29; z <= 33; z++) b.set(x, -1, z, "minecraft:black_concrete");
        for (int[] d : DOCKS) {
            for (int z = 29; z <= 34; z++) {
                b.set(d[0] - 1, -1, z, "minecraft:white_concrete");
                b.set(d[1] + 1, -1, z, "minecraft:white_concrete");
            }
        }
        // the guard booth by the gate: white walls, glass on three sides, a blue roof
        int gx0 = TG1 + 1, gx1 = TG1 + 3, gz0 = 2, gz1 = 5;
        b.fill(gx0, -1, gz0, gx1, -1, gz1, "minecraft:smooth_stone");
        for (int y = 0; y <= 2; y++) {
            for (int x = gx0; x <= gx1; x++) for (int z : new int[]{gz0, gz1}) b.set(x, y, z, y == 1 ? "minecraft:glass" : "minecraft:white_concrete");
            for (int z = gz0 + 1; z < gz1; z++) b.set(gx0, y, z, y == 1 ? "minecraft:glass" : "minecraft:white_concrete");
            for (int z = gz0 + 1; z < gz1; z++) b.set(gx1, y, z, "minecraft:white_concrete");
        }
        b.blocks.remove(B.key(gx1, 0, gz0 + 1));
        b.blocks.remove(B.key(gx1, 1, gz0 + 1));
        b.fill(gx0, 3, gz0, gx1, 3, gz1, "minecraft:blue_concrete");
        b.set(gx0 + 1, 0, gz0 + 1, "minecraft:spruce_slab[type=top]");
        // lamp posts along the road
        for (int z = 8; z <= 26; z += 9) {
            b.fill(TG1 + 2, 0, z, TG1 + 2, 2, z, "minecraft:stone_brick_wall");
            b.set(TG1 + 2, 3, z, "minecraft:lantern[hanging=false]");
        }

        // the 물류 창고: floor, panel walls (a hazard stripe along the front), a high window band, a flat blue roof, lamps
        b.fill(WX0, -1, WZ0, WX1, -1, WZ1, "minecraft:smooth_stone");
        for (int y = 0; y <= WWALL; y++) {
            for (int x = WX0; x <= WX1; x++) for (int z : new int[]{WZ0, WZ1}) b.set(x, y, z, wall(x, y));
            for (int z = WZ0 + 1; z < WZ1; z++) for (int x : new int[]{WX0, WX1}) b.set(x, y, z, wall(z, y));
        }
        for (int x = WX0; x <= WX1; x++) b.set(x, 0, WZ0, Math.floorMod(x, 2) == 0 ? "minecraft:yellow_concrete" : "minecraft:black_concrete");
        for (int x = WX0 + 2; x <= WX1 - 2; x++) if (x % 4 != 0) b.set(x, 5, WZ1, "minecraft:light_gray_stained_glass_pane[east=true,west=true]");
        for (int z = WZ0 + 2; z <= WZ1 - 2; z++) {
            if (z % 4 == 0) continue;
            for (int x : new int[]{WX0, WX1}) b.set(x, 5, z, "minecraft:light_gray_stained_glass_pane[north=true,south=true]");
        }
        b.fill(WX0 - 1, WWALL + 1, WZ0 - 1, WX1 + 1, WWALL + 1, WZ1 + 1, "minecraft:blue_concrete");
        for (int x = WX0 + 4; x <= WX1 - 4; x += 8) for (int z : new int[]{WZ0 + 3, WZ1 - 3}) b.set(x, WWALL + 1, z, "minecraft:sea_lantern");
        // the docks: open shutters (4 high), the rolled drum over each, black bumpers either side, a number on the floor
        for (int[] d : DOCKS) {
            for (int x = d[0]; x <= d[1]; x++) {
                for (int y = 0; y <= 4; y++) b.blocks.remove(B.key(x, y, WZ0));
                b.set(x, 5, WZ0, "minecraft:iron_block");
                b.set(x, -1, WZ0, "minecraft:smooth_stone");
            }
            for (int x : new int[]{d[0] - 1, d[1] + 1}) b.set(x, 1, WZ0 - 1, "minecraft:black_concrete");
        }
        // inside: a yellow walkway, the racks along the back wall (more 입고장: barriers under 3D racks)
        for (int x = WX0 + 1; x < WX1; x++) b.set(x, -1, WZ0 + 5, "minecraft:yellow_concrete");
        for (int cx : new int[]{-12, 6, 27}) {
            for (int x = cx - 3; x <= cx + 3; x++) {
                for (int y = 0; y <= 1; y++) {
                    b.set(x, y, WZ1 - 2, "minecraft:barrier");
                    st.add(new Station(Role.STOCK, x, y, WZ1 - 2));
                }
            }
            b.prop(cx + 0.5, WZ1 - 1.55, "factory_stock_rack", 0);
        }
        // a second 출하 랙 inside the right dock (the trucks back up to it)
        for (int x = 32; x <= 33; x++) {
            for (int y = 0; y <= 1; y++) {
                b.set(x, y, WZ0 + 2, "minecraft:barrier");
                st.add(new Station(Role.RACK, x, y, WZ0 + 2));
            }
        }
        b.prop(33.0, WZ0 + 2.5, "factory_ship_rack", 0);
        // the clutter: empty pallets, drums, a forklift charging point
        b.set(WX0 + 2, 0, WZ0 + 2, "minecraft:oak_slab[type=bottom]");
        b.set(WX0 + 3, 0, WZ0 + 2, "minecraft:oak_slab[type=bottom]");
        b.set(WX0 + 2, 0, WZ0 + 3, "minecraft:cauldron");
        b.set(WX1 - 1, 0, WZ1 - 1, "minecraft:lightning_rod[facing=up]");
        b.set(WX1 - 1, 1, WZ1 - 1, "minecraft:redstone_lamp[lit=true]");
    }

    /** #rrggbb as 0xrrggbb (white when it is not one). */
    static int rgb(String hex) {
        try {
            return Integer.parseInt(hex.startsWith("#") ? hex.substring(1) : hex, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return 0xFFFFFF;
        }
    }

    /** The 2동 (포장동) of the 증축 (left of 1동, x {@value #AX0} .. {@value #AX1}), the covered belt between them, the 출하장 canopy. */
    public static final int AX0 = -22, AX1 = -15, AZ0 = 14, AZ1 = 25, AWALL = 4;

    private static void annex(B b) {
        b.fill(AX0, -1, AZ0, AX1, -1, AZ1, "minecraft:smooth_stone");
        for (int y = 0; y <= AWALL; y++) {
            for (int x = AX0; x <= AX1; x++) for (int z : new int[]{AZ0, AZ1}) b.set(x, y, z, wall(x, y));
            for (int z = AZ0 + 1; z < AZ1; z++) for (int x : new int[]{AX0, AX1}) b.set(x, y, z, wall(z, y));
        }
        for (int x = AX0; x <= AX1; x++) b.set(x, 0, AZ0, Math.floorMod(x, 2) == 0 ? "minecraft:yellow_concrete" : "minecraft:black_concrete");
        for (int z = AZ0 + 2; z <= AZ1 - 2; z++) if (z % 3 != 0) b.set(AX0, 2, z, "minecraft:light_gray_stained_glass_pane[north=true,south=true]");
        // a flat blue roof with an iron trim, lamps under it
        b.fill(AX0 - 1, AWALL + 1, AZ0 - 1, AX1 + 1, AWALL + 1, AZ1 + 1, "minecraft:blue_concrete");
        for (int z = AZ0 + 2; z <= AZ1 - 2; z += 4) b.set((AX0 + AX1) / 2, AWALL + 1, z, "minecraft:sea_lantern");
        // the belt from 1동: openings in both walls, a covered passage (glass sides, a slab roof), the belt on the floor
        for (int z = 18; z <= 20; z++) {
            for (int y = 0; y <= 2; y++) {
                b.blocks.remove(B.key(AX1, y, z));
                b.blocks.remove(B.key(BX0, y, z));
            }
            for (int x = AX1; x <= BX0; x++) b.set(x, -1, z, z == 19 ? "minecraft:polished_blackstone" : "minecraft:smooth_stone");
        }
        for (int x = AX1 + 1; x < BX0; x++) {
            for (int y = 0; y <= 2; y++) {
                b.set(x, y, 17, "minecraft:light_gray_stained_glass_pane[east=true,west=true]");
                b.set(x, y, 21, "minecraft:light_gray_stained_glass_pane[east=true,west=true]");
            }
            b.fill(x, 3, 17, x, 3, 21, "minecraft:blue_concrete");
        }
        // inside: the belt runs on to a 대기 선반 (shelves of crates) and a second packing table
        for (int x = AX0 + 2; x < AX1; x++) b.set(x, -1, 19, "minecraft:polished_blackstone");
        for (int x = AX0 + 1; x <= AX0 + 5; x++) {
            b.set(x, 0, AZ1 - 1, "minecraft:spruce_slab[type=top]");
            b.set(x, 1, AZ1 - 1, "minecraft:barrel[facing=up]");
            b.set(x, 2, AZ1 - 1, "minecraft:spruce_slab[type=bottom]");
        }
        for (int x = AX0 + 2; x <= AX0 + 4; x++) b.set(x, 0, AZ0 + 2, "minecraft:barrier");
        b.prop(AX0 + 3.5, AZ0 + 2.5, "factory_pack_table", 0);
        // the 출하장 canopy: four posts, a glass roof over the yellow box (a truck stands under it; the company's sign
        // on the gable shows through it), a blue trim on its sides, two lanterns hung from it
        for (int x : new int[]{-5, 4}) for (int z : new int[]{2, 10}) b.fill(x, 0, z, x, 4, z, "minecraft:polished_andesite_wall");
        b.fill(-5, 5, 2, 4, 5, 10, "minecraft:light_blue_stained_glass");
        b.fill(-5, 5, 2, -5, 5, 10, "minecraft:blue_concrete");
        b.fill(4, 5, 2, 4, 5, 10, "minecraft:blue_concrete");
        b.set(-4, 4, 6, "minecraft:lantern[hanging=true]");
        b.set(3, 4, 6, "minecraft:lantern[hanging=true]");
    }

    private static Station first(List<Station> st, Role r) {
        for (Station s : st) if (s.role() == r) return s;
        throw new IllegalStateException(r.name());
    }

    /** A wall panel: grey footing, white panels with a light grey seam every 2. */
    /**
     * How far a block of the front (or back) wall is from its nearer corner: the seams and the hazard stripe go by it, so
     * the two halves mirror each other about the shutter (DECOR 7; before, the left corner was white and the right grey).
     */
    static int mirror(int x) {
        return Math.min(x - BX0, BX1 - x);
    }

    private static String wall(int along, int y) {
        if (y == 0) return "minecraft:gray_concrete";
        return Math.floorMod(along, 2) == 0 ? "minecraft:white_concrete" : "minecraft:light_gray_concrete";
    }

    // ------------------------------------------------------------------------------------------ the lot on the chunk grid

    /** How the lot lies: 3 chunks across its front, 2 deep. */
    public static final int CHUNKS_WIDE = 3, CHUNKS_DEEP = 2;

    /**
     * The chunks a lot takes when its gate is in the chunk (cx, cz), facing that way (0 south .. 3 east: the way someone
     * at the gate looks in): the gate's chunk is the middle of the front row.
     */
    public static List<long[]> lotChunks(int cx, int cz, int facing) {
        List<long[]> out = new ArrayList<>();
        int f = Math.floorMod(facing, 4);
        for (int across = -1; across <= 1; across++) {
            for (int deep = 0; deep < CHUNKS_DEEP; deep++) {
                long x, z;
                switch (f) {
                    case 0 -> { x = cx + across; z = cz + deep; }
                    case 1 -> { x = cx - deep; z = cz + across; }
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
