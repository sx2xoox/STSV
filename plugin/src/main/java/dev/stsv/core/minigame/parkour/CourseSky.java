package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 어려움 · 하늘 정원: floating islands round a great cherry tree, climbed in a square spiral, every gadget on the way.
 *
 * <pre>
 *   start   the gate island, the great tree straight ahead across the void
 *   east    cloud steps, the frozen pond's ice run and its 3-gap, ice pillars                        CP1 CP2 CP3
 *   south   down onto the slime mushrooms and up, stone pillars, the cloud bridge that fades under
 *           your feet, the portal rings up to the next level                                         CP4 CP5 CP6
 *   west    the starlit low-gravity gaps; then 35 seconds for the fading stones and the long jumps   CP7 CP8 CP9
 *           (a timed section), the geyser that throws you up                                         CP10
 *   north   the garden gate (run before it shuts), the spiral round the old pillar, round the wall    CP11 CP12
 *           the top garden under the cherry blossom
 *   outer   {@link SkyRings}: round the outside, higher and wider: the waterfall island, the ruined temple, the
 *           ice cavern, the storm clouds                                                               CP14..CP51
 *   finish  the last garden's portal into the great tree's crown
 * </pre>
 * Pure.
 */
final class CourseSky {

    static final String ID = "sky";
    static final Segments.Theme SKY = new Segments.Theme("sky", "하늘 정원", "moss_block", "mossy_stone_bricks", "mossy_cobblestone", "white_wool",
            "amethyst_block", "dirt", "pink_petals[facing=north,flower_amount=3]", 4500);

    private CourseSky() {}

    static Course build() {
        Draft d = new Draft();
        Blocks b = d.b;
        Random r = new Random(7);
        int y0 = 120;
        // ---- start: the gate island ---------------------------------------------------------------------------
        Frame f = new Frame(0, y0, 0, 0);
        List<Cell> isle = Kit.island(b, r, -5, y0, 0, 5.2, 7, "moss_block", "stone");
        Course.Stand start = d.stand("출발 섬", isle);
        for (int z = -2; z <= 2; z += 4) Kit.post(b, -6, z, y0 + 1, y0 + 4, "cherry_log[axis=y]");
        for (int z = -3; z <= 3; z++) b.set(-6, y0 + 5, z, Math.abs(z) == 3 ? Kit.slab("dark_oak", false) : "red_terracotta");
        b.set(-9, y0 + 1, -3, "lantern[hanging=false]");
        b.set(-9, y0 + 1, 3, "lantern[hanging=false]");
        flowers(b, r, isle, 0.3);
        start = d.stand("출발 섬", clear(b, isle));
        d.label(-6.5, y0 + 7.2, 0.5, -90, "<#ffc0e0><b>하늘 정원</b>", 1.7f);
        d.start(start, -3, 0, -90);

        // ---- east ----------------------------------------------------------------------------------------------
        f = piece(d, f, "steps", 1, true, true, r);
        f = piece(d, f, "ice", 2, true, true, r);
        f = piece(d, f, "icepillars", 3, true, false, r);
        f = f.move(-2, 0, 0).turn(1).move(2, 0, 0);

        // ---- south ---------------------------------------------------------------------------------------------
        f = piece(d, f, "slime", 4, true, true, r);
        f = piece(d, f, "pillars", -1, true, true, r);
        f = piece(d, f, "fading", 5, true, true, r);
        f = piece(d, f, "portals", 6, true, false, r);
        f = f.move(-2, 0, 0).turn(1).move(2, 0, 0);

        // ---- west ----------------------------------------------------------------------------------------------
        f = piece(d, f, "lowgrav", 7, true, true, r);
        f = piece(d, f, "around", 8, true, true, r);
        int timedFrom = d.checkpointCount() - 1;
        f = piece(d, f, "checker", -1, true, true, r);
        f = piece(d, f, "long", 9, true, true, r);
        d.gadget(new Gadget.Timed("timed", timedFrom, 35));
        f = piece(d, f, "launch", 10, true, false, r);
        f = f.move(-2, 0, 0).turn(1).move(2, 0, 0);

        // ---- north ---------------------------------------------------------------------------------------------
        f = piece(d, f, "gate", 11, true, true, r);
        f = piece(d, f, "spiral", 12, true, true, r);
        Segments.Out last = Segments.byId("neo").builder().build(new Segments.Ctx(d, f, SKY, "13"));
        Course.Stand top = garden(d, b, r, last);
        d.retarget(top);
        Cell c = last.exit().cells().get(4);
        d.checkpoint(c.x(), c.z(), last.next().yaw());
        int cx = (b.minX() + b.maxX()) / 2, cz = (b.minZ() + b.maxZ()) / 2;

        // ---- the outer rings: out of the garden and round the outside, up into the storm ------------------------
        List<int[]> keepOut = new ArrayList<>();
        Frame out = last.next().move(5, 0, 0);
        for (Course.Step s : d.route()) {
            Cell k = s.to().cells().getFirst();
            if (Math.abs(k.x() - out.ox()) + Math.abs(k.z() - out.oz()) < 40) continue;
            int x1 = Integer.MAX_VALUE, z1 = Integer.MAX_VALUE, x2 = Integer.MIN_VALUE, z2 = Integer.MIN_VALUE, y = k.y();
            for (Cell q : s.to().cells()) {
                x1 = Math.min(x1, q.x());
                z1 = Math.min(z1, q.z());
                x2 = Math.max(x2, q.x());
                z2 = Math.max(z2, q.z());
            }
            keepOut.add(new int[]{x1 - 3, z1 - 3, x2 + 3, z2 + 3, y - 6, y + 6});
        }
        keepOut.add(new int[]{cx - 14, cz - 14, cx + 15, cz + 15, 100, 260});
        Segments.Out end = SkyRings.build(d, r, out, keepOut);
        Course.Stand top2 = garden(d, b, r, end);
        d.retarget(top2);
        c = end.exit().cells().get(4);
        d.checkpoint(c.x(), c.z(), end.next().yaw());
        last = end;

        // ---- finish: the portal in the last garden into the great tree's crown ------------------------------
        int crown = Math.max(CROWN, end.next().oy() + 12);
        greatTree(b, r, cx, cz, crown);
        Course.Stand deck = crownDeck(d, b, cx, cz, crown);
        int[] centre = {cx, cz};
        Frame g = last.next().move(-2, 0, 0);
        Segments.Ctx ctx = new Segments.Ctx(d, g, SKY, "꼭대기");
        Segments.portalRing(ctx, 5, 0);
        Spot onDeck = new Spot(centre[0] + 0.5, crown + 1, centre[1] + 3.5, 180);
        Gadget.Portal into = d.gadget(new Gadget.Portal("crown", g.box(5, 1, 0, 5, 2, 0), onDeck, false));
        d.ride(deck, into.id());
        d.finish(centre[0], centre[1] + 3, 180);
        d.fallDrop(20);
        return d.course(ID, "하늘 정원", "구름 위 섬들을 건너 큰 벚나무 꼭대기로", 5, 1300, 8192, 100, SKY.time());
    }

    /**
     * One piece of the library in the sky's palette, its last pad grown into a little island with wings to the sides
     * (left / right: which wings: none on the side the course turns to next), a checkpoint on it (cp > 0).
     */
    private static Frame piece(Draft d, Frame f, String id, int cp, boolean left, boolean right, Random r) {
        Segments.Out o = Segments.byId(id).builder().build(new Segments.Ctx(d, f, SKY, cp > 0 ? cp + "" : id));
        Course.Stand hub = wings(d, o, left, right, r);
        d.retarget(hub);
        if (cp > 0) {
            Cell c = o.exit().cells().get(4);
            d.checkpoint(c.x(), c.z(), o.next().yaw());
        }
        return o.next();
    }

    /** The last pad's wings: ragged ledges of moss out to the sides, rock and roots under, a bush or a lantern on them. */
    static Course.Stand wings(Draft d, Segments.Out o, boolean left, boolean right, Random r) {
        Blocks b = d.b;
        Frame g = o.next().move(-2, 0, 0);   // the pad's middle
        List<Cell> cells = new ArrayList<>(o.exit().cells());
        for (int side : new int[]{-1, 1}) {
            if (side < 0 && !left || side > 0 && !right) continue;
            int reach = 4 + r.nextInt(3);
            for (int k = 2; k <= reach; k++)
                for (int a = -1; a <= 1; a++) {
                    if (k == reach && a != 0) continue;
                    Cell c = g.at(a, 0, side * k);
                    if (b.has(c.x(), c.y(), c.z())) continue;
                    b.set(c.x(), c.y(), c.z(), "moss_block");
                    cells.add(c);
                    int depth = Math.max(1, reach - k + 1 + r.nextInt(2));
                    for (int dd = 1; dd <= depth; dd++) b.add(c.x(), c.y() - dd, c.z(), dd == 1 ? "dirt" : "stone");
                }
            Cell deco = g.at(0, 1, side * (reach - 1));
            if (r.nextBoolean()) b.set(deco.x(), deco.y(), deco.z(), "flowering_azalea");
            else b.set(deco.x(), deco.y(), deco.z(), "lantern[hanging=false]");
        }
        flowers(b, r, cells, 0.25);
        return d.stand(o.exit().name(), clear(b, cells));
    }

    /** The top garden round the last pad: a wide island, the finish arch's place, a blossoming tree to one side. */
    private static Course.Stand garden(Draft d, Blocks b, Random r, Segments.Out o) {
        Frame g = o.next().move(-2, 0, 0);
        List<Cell> cells = new ArrayList<>(o.exit().cells());
        for (int a = -1; a <= 7; a++)
            for (int rr = -6; rr <= 6; rr++) {
                if (a <= 1 && Math.abs(rr) <= 1) continue;
                double e = Math.pow((a - 3) / 5.0, 2) + Math.pow(rr / 6.5, 2);
                if (e > 1 || a < -1) continue;
                Cell c = g.at(a, 0, rr);
                b.set(c.x(), c.y(), c.z(), "moss_block");
                cells.add(c);
                int depth = (int) Math.round(6 * (1 - e)) + 1;
                for (int k = 1; k <= depth; k++) b.add(c.x(), c.y() - k, c.z(), k == 1 ? "dirt" : "stone");
            }
        Cell t = g.at(3, 1, 4);
        Kit.roundTree(b, r, t.x(), t.y(), t.z(), 5, 3, "cherry_log", Kit.leaves("cherry"));
        Cell l = g.at(5, 1, -4);
        Kit.stoneLantern(b, l.x(), l.y(), l.z());
        flowers(b, r, cells, 0.3);
        return d.stand("꼭대기 정원", clear(b, cells));
    }

    /** The cells with nothing solid on them (a stand never counts a block a tree stands on). */
    private static List<Cell> clear(Blocks b, List<Cell> cells) {
        List<Cell> out = new ArrayList<>();
        for (Cell c : cells) {
            String up = b.get(c.x(), c.y() + 1, c.z()), up2 = b.get(c.x(), c.y() + 2, c.z());
            if ((up == null || !BlockShape.of(up).solid()) && (up2 == null || !BlockShape.of(up2).solid())) out.add(c);
        }
        return out;
    }

    private static void flowers(Blocks b, Random r, List<Cell> cells, double p) {
        String[] kinds = {"pink_petals[facing=north,flower_amount=3]", "short_grass", "allium", "azure_bluet", "short_grass", "lily_of_the_valley"};
        for (Cell c : cells) if (r.nextDouble() < p && !b.has(c.x(), c.y() + 1, c.z())) b.set(c.x(), c.y() + 1, c.z(), kinds[r.nextInt(kinds.length)]);
    }

    static final int CROWN = 158;

    /** The deck in the crown: cherry planks round the trunk, a railing, lanterns, petals; the finish on it. */
    private static Course.Stand crownDeck(Draft d, Blocks b, int cx, int cz, int top) {
        List<Cell> cells = new ArrayList<>();
        for (int dx = -4; dx <= 5; dx++)
            for (int dz = -4; dz <= 5; dz++) {
                double e = Math.pow(dx - 0.5, 2) + Math.pow(dz - 0.5, 2);
                if (e > 24) continue;
                for (int y = top + 1; y <= top + 3; y++) b.remove(cx + dx, y, cz + dz);
                b.set(cx + dx, top, cz + dz, "cherry_planks");
                boolean trunk = dx >= -1 && dx <= 2 && dz >= -1 && dz <= 2;
                if (!trunk) cells.add(new Cell(cx + dx, top, cz + dz));
                else b.set(cx + dx, top + 1, cz + dz, "cherry_wood[axis=y]");
            }
        for (int[] q : new int[][]{{-3, -3}, {4, -3}, {-3, 4}, {4, 4}}) b.set(cx + q[0], top + 1, cz + q[1], "lantern[hanging=false]");
        List<Cell> keep = new ArrayList<>();
        for (Cell c : cells) if (!b.has(c.x(), c.y() + 1, c.z())) keep.add(c);
        for (Cell c : keep) if ((c.x() * 7 + c.z() * 3) % 5 == 0) b.set(c.x(), c.y() + 1, c.z(), "pink_petals[facing=north,flower_amount=4]");
        d.label(cx + 0.5, top + 4.5, cz + 0.5, 0, "<#ffc0e0><b>하늘 정원 꼭대기</b>", 1.4f);
        return d.stand("큰 벚나무 꼭대기", keep);
    }

    /** The great cherry tree in the middle of the square the course runs round: an island of roots, a trunk, a crown. */
    private static void greatTree(Blocks b, Random r, int cx, int cz, int crown) {
        int up = crown - CROWN;
        Kit.island(b, r, cx, 104, cz, 9, 12, "moss_block", "stone");
        for (int y = 105; y <= 150 + up; y++)
            for (int dx = -1; dx <= 2; dx++)
                for (int dz = -1; dz <= 2; dz++) {
                    boolean edge = dx == -1 || dx == 2 || dz == -1 || dz == 2;
                    if (y > 140 + up && edge && r.nextInt(3) == 0) continue;
                    b.set(cx + dx, y, cz + dz, "cherry_wood[axis=y]");
                }
        // big boughs and the crown
        int[][] boughs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}};
        for (int[] bo : boughs) {
            for (int k = 1; k <= 8; k++) b.set(cx + bo[0] * k, 140 + up + k / 2, cz + bo[1] * k, "cherry_wood[axis=y]");
            int ex = cx + bo[0] * 9, ez = cz + bo[1] * 9;
            for (int dx = -4; dx <= 4; dx++)
                for (int dy = -2; dy <= 3; dy++)
                    for (int dz = -4; dz <= 4; dz++) {
                        double dd = dx * dx + dy * dy * 2.2 + dz * dz;
                        if (dd > 18 || dd > 12 && r.nextInt(3) == 0) continue;
                        b.add(ex + dx, 145 + up + dy, ez + dz, Kit.leaves("cherry"));
                    }
        }
        for (int dx = -7; dx <= 7; dx++)
            for (int dy = -3; dy <= 5; dy++)
                for (int dz = -7; dz <= 7; dz++) {
                    double dd = dx * dx + dy * dy * 2.4 + dz * dz;
                    if (dd > 49 || dd > 36 && r.nextInt(3) == 0) continue;
                    b.add(cx + dx, 152 + up + dy, cz + dz, Kit.leaves("cherry"));
                }
        // a waterfall falling off the root island
        for (int y = 80; y <= 104; y++) b.set(cx + 8, y, cz, "water[level=0]");
    }
}
