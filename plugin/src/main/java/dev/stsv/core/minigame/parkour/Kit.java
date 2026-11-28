package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The building pieces the courses are drawn with: roofs (hipped and gabled, tiled, with lifted corners), hanok walls,
 * pillars, trees, lanterns, railings, scaffolding frames, floating islands. Each piece that can be stood on gives back
 * its top blocks as a stand. Pure.
 */
final class Kit {

    private Kit() {}

    static String stairs(String mat, String facing, boolean top) {
        return mat + "_stairs[facing=" + facing + ",half=" + (top ? "top" : "bottom") + ",shape=straight]";
    }

    static String slab(String mat, boolean top) {
        return mat + "_slab[type=" + (top ? "top" : "bottom") + "]";
    }

    static String log(String wood, char axis) {
        return wood + "[axis=" + axis + "]";
    }

    static String leaves(String kind) {
        return kind + "_leaves[persistent=true]";
    }

    /** Facing that rises towards (dx, dz) (one of them 0). */
    static String face(int dx, int dz) {
        if (dx > 0) return "east";
        if (dx < 0) return "west";
        if (dz > 0) return "south";
        return "north";
    }

    static String opposite(String f) {
        return switch (f) {
            case "east" -> "west";
            case "west" -> "east";
            case "south" -> "north";
            default -> "south";
        };
    }

    /** The highest block of each column among these cells (a roof's walking surface). */
    static List<Cell> tops(Blocks b, List<Cell> cells) {
        java.util.Map<Long, Cell> top = new java.util.LinkedHashMap<>();
        for (Cell c : cells) {
            long k = ((long) c.x() << 32) ^ (c.z() & 0xffffffffL);
            Cell o = top.get(k);
            if (o == null || c.y() > o.y()) top.put(k, c);
        }
        List<Cell> out = new ArrayList<>();
        for (Cell c : top.values()) if (b.get(c.x(), c.y() + 1, c.z()) == null || !BlockShape.of(b.get(c.x(), c.y() + 1, c.z())).solid()) out.add(c);
        return out;
    }

    /**
     * A hipped tiled roof over the rectangle (x1..x2, z1..z2): its eaves at height y round the rectangle, each ring one
     * in and one up, to a ridge (or a point); the ridge one block higher in full tiles; the four outer corners lifted
     * a half block (처마). Returns every block of it that can be stood on.
     */
    static List<Cell> hipRoof(Blocks b, int x1, int z1, int x2, int z2, int y, String tile, String ridge, boolean lift) {
        List<Cell> out = new ArrayList<>();
        int k = 0;
        while (x1 + k <= x2 - k && z1 + k <= z2 - k) {
            int ax = x1 + k, bx = x2 - k, az = z1 + k, bz = z2 - k, yy = y + k;
            boolean line = ax == bx || az == bz;
            for (int x = ax; x <= bx; x++)
                for (int z = az; z <= bz; z++) {
                    boolean edge = x == ax || x == bx || z == az || z == bz;
                    if (!edge) continue;
                    String data;
                    if (line) data = ridge;
                    else if (z == az && x > ax && x < bx) data = stairs(tile, "south", false);
                    else if (z == bz && x > ax && x < bx) data = stairs(tile, "north", false);
                    else if (x == ax) data = stairs(tile, "east", false);
                    else data = stairs(tile, "west", false);
                    b.set(x, yy, z, data);
                    out.add(new Cell(x, yy, z));
                }
            if (line) break;
            k++;
        }
        if (lift) for (int[] c : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) {
            b.set(c[0], y + 1, c[1], slab(tile, false));
            out.add(new Cell(c[0], y + 1, c[1]));
        }
        return tops(b, out);
    }

    /**
     * A gabled tiled roof (맞배): rows of tiles rising from the long sides to a ridge along x (alongX) or z, overhanging
     * one block at the gable ends, which are boarded. Returns the stand.
     */
    static List<Cell> gableRoof(Blocks b, int x1, int z1, int x2, int z2, int y, boolean alongX, String tile, String ridge, String board) {
        List<Cell> out = new ArrayList<>();
        int a1 = alongX ? z1 : x1, a2 = alongX ? z2 : x2, l1 = alongX ? x1 : z1, l2 = alongX ? x2 : z2;
        int mid = (a1 + a2) / 2;
        for (int a = a1; a <= a2; a++) {
            int dist = Math.min(a - a1, a2 - a);
            int yy = y + dist;
            boolean top = a == mid && (a2 - a1) % 2 == 0;
            for (int l = l1; l <= l2; l++) {
                int x = alongX ? l : a, z = alongX ? a : l;
                String data;
                if (top) data = ridge;
                else {
                    int dir = a < mid || (a == mid && (a2 - a1) % 2 == 1 && a - a1 < a2 - a) ? 1 : -1;
                    data = stairs(tile, alongX ? face(0, dir) : face(dir, 0), false);
                }
                b.set(x, yy, z, data);
                out.add(new Cell(x, yy, z));
                // the gable's boards under the roof at both ends (one in from the overhang)
                if ((l == l1 + 1 || l == l2 - 1) && board != null)
                    for (int yb = y; yb < yy; yb++) {
                        int bxx = alongX ? l : a, bzz = alongX ? a : l;
                        b.add(bxx, yb, bzz, board);
                    }
            }
        }
        return tops(b, out);
    }

    /** A post from y1 to y2 (inclusive). */
    static void post(Blocks b, int x, int z, int y1, int y2, String data) {
        for (int y = y1; y <= y2; y++) b.set(x, y, z, data);
    }

    /**
     * A hanok house's body: a stone base one block beyond the walls, wooden pillars at the corners and every third
     * block, white walls with lattice windows between, a beam round the top. Walls from y + 1 up to y + h; returns the
     * height of the beam (where a roof's eaves sit one above).
     */
    static int hanokBody(Blocks b, Random r, int x1, int z1, int x2, int z2, int y, int h) {
        for (int x = x1 - 1; x <= x2 + 1; x++)
            for (int z = z1 - 1; z <= z2 + 1; z++) b.set(x, y, z, (x == x1 - 1 || x == x2 + 1 || z == z1 - 1 || z == z2 + 1) ? "stone_bricks" : "smooth_stone");
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                boolean wall = x == x1 || x == x2 || z == z1 || z == z2;
                if (!wall) continue;
                boolean pillar = (x == x1 || x == x2) && (z == z1 || z == z2) || (z == z1 || z == z2) && (x - x1) % 3 == 0 || (x == x1 || x == x2) && (z - z1) % 3 == 0;
                for (int yy = y + 1; yy <= y + h; yy++) {
                    String d;
                    if (pillar) d = "stripped_spruce_log[axis=y]";
                    else if (yy == y + 1) d = "packed_mud";
                    else if (yy == y + h) d = "white_terracotta";
                    else {
                        String f = (z == z1) ? "north" : (z == z2) ? "south" : (x == x1) ? "west" : "east";
                        d = r.nextInt(3) == 0 ? "white_terracotta" : "birch_trapdoor[facing=" + opposite(f) + ",half=bottom,open=true]";
                        if (d.startsWith("birch")) {
                            // the paper behind the lattice
                            int ix = x == x1 ? x + 1 : x == x2 ? x - 1 : x, iz = z == z1 ? z + 1 : z == z2 ? z - 1 : z;
                            b.add(ix, yy, iz, "white_wool");
                        }
                    }
                    b.set(x, yy, z, d);
                }
            }
        int beam = y + h + 1;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                b.set(x, beam, z, edge ? (x == x1 || x == x2) && (z == z1 || z == z2) ? "stripped_dark_oak_log[axis=y]"
                        : (z == z1 || z == z2) ? "stripped_dark_oak_log[axis=x]" : "stripped_dark_oak_log[axis=z]" : "dark_oak_planks");
            }
        // the 단청: a green band just under the eaves at the pillars' heads
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                boolean pillar = (x == x1 || x == x2) && (z == z1 || z == z2) || (z == z1 || z == z2) && (x - x1) % 3 == 0 || (x == x1 || x == x2) && (z - z1) % 3 == 0;
                if (edge && pillar) b.set(x, y + h, z, "green_terracotta");
            }
        return beam;
    }

    /** A pine (소나무): a leaning trunk and flat layered crowns. */
    static void pine(Blocks b, Random r, int x, int y, int z, int h) {
        int lx = r.nextInt(3) - 1, lz = r.nextInt(3) - 1;
        int cx = x, cz = z;
        for (int k = 0; k < h; k++) {
            if (k == h / 2) {
                cx += lx;
                cz += lz;
            }
            b.set(cx, y + k, cz, "spruce_log[axis=y]");
        }
        for (int layer = 0; layer < 3; layer++) {
            int ly = y + h - 3 + layer * 2;
            int rad = 3 - layer;
            int ox = cx + (layer == 1 ? -lx : 0), oz = cz + (layer == 1 ? -lz : 0);
            for (int dx = -rad; dx <= rad; dx++)
                for (int dz = -rad; dz <= rad; dz++) {
                    if (dx * dx + dz * dz > rad * rad + 1) continue;
                    if (r.nextInt(7) == 0) continue;
                    b.add(ox + dx, ly, oz + dz, leaves("spruce"));
                    if (dx * dx + dz * dz <= (rad - 1) * (rad - 1)) b.add(ox + dx, ly + 1, oz + dz, leaves("spruce"));
                }
        }
    }

    /** A round tree: a trunk and a lumpy ball of leaves (cherry, oak, azalea ...). */
    static void roundTree(Blocks b, Random r, int x, int y, int z, int h, int rad, String log, String leaf) {
        for (int k = 0; k < h; k++) b.set(x, y + k, z, log + "[axis=y]");
        int cy = y + h;
        for (int dx = -rad; dx <= rad; dx++)
            for (int dy = -rad + 1; dy <= rad; dy++)
                for (int dz = -rad; dz <= rad; dz++) {
                    double d = dx * dx + dy * dy * 1.6 + dz * dz;
                    if (d > rad * rad + 0.5 || (d > (rad - 1) * (rad - 1) && r.nextInt(4) == 0)) continue;
                    b.add(x + dx, cy + dy, z + dz, leaf);
                }
        // a few branches showing
        b.set(x + 1, cy - 1, z, log + "[axis=x]");
        b.set(x, cy - 1, z - 1, log + "[axis=z]");
    }

    /** A stone lantern (석등): base, post, the light box with its four openings, a small hipped cap. */
    static void stoneLantern(Blocks b, int x, int y, int z) {
        b.set(x, y, z, "chiseled_stone_bricks");
        b.set(x, y + 1, z, "stone_brick_wall[up=true]");
        b.set(x, y + 2, z, "lantern[hanging=false]");
        b.set(x, y + 3, z, slab("stone_brick", false));
    }

    /** A 청사초롱 on a post: a fence post with a lantern hanging from an arm. */
    static void lanternPost(Blocks b, int x, int y, int z, int h, String dx) {
        post(b, x, z, y, y + h - 1, "dark_oak_fence");
        int ax = x + (dx.equals("east") ? 1 : dx.equals("west") ? -1 : 0), az = z + (dx.equals("south") ? 1 : dx.equals("north") ? -1 : 0);
        b.set(ax, y + h - 1, az, "dark_oak_fence");
        b.set(ax, y + h - 2, az, "lantern[hanging=true]");
    }

    /** Flowers and grass scattered over a ground rectangle at height y (the ground's top block at y - 1). */
    static void meadow(Blocks b, Random r, int x1, int z1, int x2, int z2, int y, double density, String... kinds) {
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                if (r.nextDouble() > density) continue;
                if (b.get(x, y, z) != null || b.get(x, y - 1, z) == null || !b.get(x, y - 1, z).endsWith("grass_block")) continue;
                b.set(x, y, z, kinds[r.nextInt(kinds.length)]);
            }
    }

    /** A railing of fences round the edge of a rectangle at height y, leaving out the cells listed as gaps. */
    static void railing(Blocks b, int x1, int z1, int x2, int z2, int y, String fence, List<int[]> gaps) {
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                if (!(x == x1 || x == x2 || z == z1 || z == z2)) continue;
                boolean gap = false;
                for (int[] g : gaps) if (g[0] == x && g[1] == z) gap = true;
                if (gap) continue;
                boolean n = (x == x1 || x == x2) && z > z1, s = (x == x1 || x == x2) && z < z2, w = (z == z1 || z == z2) && x > x1,
                        e = (z == z1 || z == z2) && x < x2;
                // joined towards the railing's neighbours that are not gaps
                n &= !isGap(gaps, x, z - 1);
                s &= !isGap(gaps, x, z + 1);
                w &= !isGap(gaps, x - 1, z);
                e &= !isGap(gaps, x + 1, z);
                b.set(x, y, z, fence + "[north=" + n + ",south=" + s + ",west=" + w + ",east=" + e + ",waterlogged=false]");
            }
    }

    private static boolean isGap(List<int[]> gaps, int x, int z) {
        for (int[] g : gaps) if (g[0] == x && g[1] == z) return true;
        return false;
    }

    /** A fence line from (x1, z) to (x2, z) or (x, z1) to (x, z2), joined along its length. */
    static void fenceLine(Blocks b, int x1, int z1, int x2, int z2, int y, String fence) {
        boolean alongX = z1 == z2;
        int a = alongX ? Math.min(x1, x2) : Math.min(z1, z2), c = alongX ? Math.max(x1, x2) : Math.max(z1, z2);
        for (int i = a; i <= c; i++) {
            int x = alongX ? i : x1, z = alongX ? z1 : i;
            boolean lo = i > a, hi = i < c;
            b.set(x, y, z, fence + (alongX ? "[west=" + lo + ",east=" + hi + ",north=false,south=false,waterlogged=false]"
                    : "[north=" + lo + ",south=" + hi + ",west=false,east=false,waterlogged=false]"));
        }
    }

    /** A wall line joined along its length (stone walls: up posts at the ends). */
    static void wallLine(Blocks b, int x1, int z1, int x2, int z2, int y, String wall) {
        boolean alongX = z1 == z2;
        int a = alongX ? Math.min(x1, x2) : Math.min(z1, z2), c = alongX ? Math.max(x1, x2) : Math.max(z1, z2);
        for (int i = a; i <= c; i++) {
            int x = alongX ? i : x1, z = alongX ? z1 : i;
            String lo = i > a ? "low" : "none", hi = i < c ? "low" : "none";
            boolean up = i == a || i == c;
            b.set(x, y, z, wall + (alongX ? "[west=" + lo + ",east=" + hi + ",north=none,south=none,up=" + up + ",waterlogged=false]"
                    : "[north=" + lo + ",south=" + hi + ",west=none,east=none,up=" + up + ",waterlogged=false]"));
        }
    }

    /**
     * A floating island: a flat top of grass (radius r, a little ragged) at height y, tapering rock under it to a point
     * depth blocks down, with moss and roots. Returns its top cells (the grass) as a stand.
     */
    static List<Cell> island(Blocks b, Random rnd, int cx, int y, int cz, double r, int depth, String top, String rock) {
        List<Cell> out = new ArrayList<>();
        int R = (int) Math.ceil(r) + 1;
        for (int dx = -R; dx <= R; dx++)
            for (int dz = -R; dz <= R; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz) + rnd.nextDouble() * 0.6 - 0.3;
                if (d > r) continue;
                b.set(cx + dx, y, cz + dz, top);
                out.add(new Cell(cx + dx, y, cz + dz));
                int down = (int) Math.round(depth * (1 - d / (r + 0.5)) + rnd.nextInt(2));
                for (int k = 1; k <= down; k++) b.set(cx + dx, y - k, cz + dz, k == 1 ? "dirt" : k < down - 1 || rnd.nextInt(3) > 0 ? rock : "tuff");
            }
        return out;
    }
}
