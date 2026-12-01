package dev.stsv.core.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * How a vehicle moves, one server tick at a time. Pure (unit-tested against a small block world): no Bukkit types, the
 * world comes in through {@link Terrain}.
 *
 * <ul>
 *   <li><b>Speed</b> ({@link #nextSpeed}): W speeds up (gently towards the top speed), S brakes and, once stopped,
 *       reverses; W while reversing brakes; both keys brake; no key coasts down. In water, on soul sand or on rough
 *       ground (sand, gravel, snow, mud) the top speed drops ({@link #slowdown}: an all-terrain vehicle only in water and
 *       on sticky blocks); over it the vehicle brakes down to it.</li>
 *   <li><b>Turning</b> ({@link #yawRate}): A / D turn by the turn rate times how fast it goes (up to turn-speed), so it
 *       never turns in place; reversing turns the other way, like a car.</li>
 *   <li><b>Collision</b>: the footprint is a row of axis-aligned squares along the length ({@link #footprint}) that turn
 *       with the vehicle. Moves are clipped against the blocks' collision boxes axis by axis (as vanilla entities move),
 *       so it never goes into a wall, leaves or a fence. A move that only just catches a corner (a post, a railing's end, a
 *       wall's step on a diagonal) glides round it ({@link #glide}); a turn that would push a square into a block is made
 *       about its end that touches it, or after sliding a little off it ({@link #turned}), else not at all.</li>
 *   <li><b>Steps</b>: blocked sideways while on the ground, landing, or only just off it ({@link #COYOTE} ticks: down a
 *       block and straight up the next one, as a road's grade makes them), it tries the same move lifted by its step
 *       height and set down again (a block, a slab, stairs). Going down, it follows the ground instead of falling: half a
 *       block at once (stairs and slabs stay smooth), up to a block {@link #DESCENT} a tick ({@link #land}); further
 *       down it falls with gravity (vanilla's 0.08 a tick, 2 % drag). Landing never costs it speed.</li>
 *   <li><b>Drift</b> (a vehicle with {@link VehicleSpec.Drift}: the sports car): Ctrl held while steering at speed swings
 *       the nose in faster than the car changes its way ({@link State#slip}), so it slides sideways with its nose
 *       turned in, losing a little speed; let go, it grips again within a moment.</li>
 *   <li><b>Hazards</b>: it does not drive onto or into lava, into water deeper than a block, or into unloaded
 *       chunks (the terrain says unloaded blocks are solid): it stops there.</li>
 * </ul>
 */
public final class VehiclePhysics {

    public static final double DT = 0.05;              // seconds a tick
    public static final double GRAVITY = 0.08;          // blocks/tick², as vanilla entities
    public static final double DRAG = 0.98;
    public static final double MAX_FALL = 2.0;           // blocks/tick
    public static final double SNAP = 0.55;              // follows the ground down this far at once
    public static final double STEP_DOWN = 1.05;         // follows the ground down this far without falling (a block)
    public static final double DESCENT = 0.5;            // ... going down at most this much a tick
    public static final int COYOTE = 6;                  // ticks off the ground it still steps up a ledge
    public static final double MAX_STEER = 30;           // degrees the front wheels turn
    public static final double STEER_SPEED = 6;          // degrees a tick they turn towards it
    static final double EPS = 1e-7;

    private VehiclePhysics() {}

    /**
     * What a block is, besides its collision boxes. SLOW: sticky (honey, cobweb, powder snow, berry bushes), slows
     * everything; SINK: soul sand; ROUGH: loose or soft ground (sand, gravel, snow, mud). An all-terrain vehicle
     * ({@link VehicleSpec.Extras#allTerrain}) is not slowed by the last two.
     */
    public enum Medium { AIR, WATER, LAVA, SLOW, SINK, ROUGH }

    /** The top-speed factor on rough ground (sand, gravel, snow, mud) for a vehicle that is not all-terrain. */
    public static final double ROUGH_FACTOR = 0.75;

    /** The world as the physics sees it. */
    public interface Terrain {
        /**
         * Adds the collision boxes {minX, minY, minZ, maxX, maxY, maxZ} of the blocks overlapping the region to out.
         * A block in an unloaded chunk counts as a full block.
         */
        void boxes(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, List<double[]> out);

        Medium medium(int x, int y, int z);

        /** What a block is to a sled ({@link FunPhysics#surfaceFactor}: snow, ice or anything else); only the sled asks. */
        default FunPhysics.Ground ground(int x, int y, int z) {
            return FunPhysics.Ground.OTHER;
        }
    }

    /** A vehicle's motion. speed in blocks per second (negative = reversing), yaw in degrees (Minecraft: 0 = +z). */
    public static final class State {
        public double x, y, z;
        public float yaw;
        public double speed;
        public double vy;
        public boolean onGround;
        /** front wheels' angle, degrees (+ = left) and the wheels' roll, radians */
        public double steer, roll;
        /** a drifting car: how far its nose points off the way it goes, degrees (0 = it goes where it points) */
        public double slip;
        /** hit something hard this tick (speed lost) */
        public boolean bumped;
        /**
         * a train's driven unit: backing up would have bent it past its limit this tick, so it stopped there (the
         * "덜컥" of {@link TrainPhysics#step}) instead of the trailer being dragged sideways
         */
        public boolean jackknifed;
        /** ticks since it was last on the ground (0 = on it) */
        public int air;

        public State(double x, double y, double z, float yaw) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
        }
    }

    // ------------------------------------------------------------------------------------------
    // Speed and turning
    // ------------------------------------------------------------------------------------------

    /**
     * The speed after one tick (blocks per second).
     *
     * @param slow 1, or less in water / on soul sand ({@link #slowdown})
     * @param cap  the server's top speed (vehicles.max-speed)
     */
    public static double nextSpeed(double v, boolean forward, boolean backward, VehicleSpec s, double slow, double cap) {
        return nextSpeed(v, forward, backward, s, slow, cap, 1);
    }

    /** The speed after one tick, accelerating at accel times the vehicle's own rate (a load, a slope: {@link VehicleFeel}). */
    public static double nextSpeed(double v, boolean forward, boolean backward, VehicleSpec s, double slow, double cap, double accel) {
        double max = Math.min(s.speed(), cap) * slow, rev = Math.min(s.reverseSpeed(), cap) * slow;
        double a = s.acceleration() * DT * accel, b = s.brake() * DT, c = s.coast() * DT;
        if (forward && backward) {
            v = toward(v, 0, b);
        } else if (forward) {
            if (v < 0) v = Math.min(0, v + b);
            else if (v < max) v = Math.min(max, v + a * Math.max(0.35, 1 - 0.6 * v / Math.max(max, 1e-9)));
        } else if (backward) {
            if (v > 0) v = Math.max(0, v - b);
            else if (v > -rev) v = Math.max(-rev, v - a * 0.7);
        } else {
            v = toward(v, 0, c);
        }
        // over the top speed (water, soul sand, a lower cap): brake down to it
        if (v > max) v = Math.max(max, v - b);
        if (v < -rev) v = Math.min(-rev, v + b);
        return v;
    }

    private static double toward(double v, double target, double step) {
        return v > target ? Math.max(target, v - step) : Math.min(target, v + step);
    }

    /**
     * Yaw change for one tick (degrees). steer: +1 = A (left), -1 = D (right). Minecraft's yaw grows clockwise seen from
     * above, so a left turn going forward makes it smaller.
     */
    public static float yawRate(double v, int steer, VehicleSpec s) {
        if (steer == 0 || v == 0) return 0f;
        double f = Math.min(1, Math.abs(v) / s.turnSpeed());
        return (float) (-steer * s.turnRate() * f * Math.signum(v) * DT);
    }

    /**
     * A train's driven unit's yaw change for one tick (degrees): the bicycle model, yaw rate = v / wheelbase * tan(front
     * wheels' angle), with the angle steer (degrees, + = left, as {@link State#steer}: it turns in over a few ticks) and the
     * wheelbase and full lock such that full lock at turn-speed turns at the vehicle's turn-rate; faster, the lock is
     * eased off to keep that rate (as {@link #yawRate}: the same feel at speed).
     */
    public static float trainTurn(double v, double steer, VehicleSpec s) {
        if (v == 0 || steer == 0) return 0f;
        double f = Math.min(1, Math.abs(v) / s.turnSpeed());
        return (float) (-(steer / MAX_STEER) * s.turnRate() * f * Math.signum(v) * DT);
    }

    /** The yaw change a train's driven unit is about to make this tick with these keys (before {@link #step}). */
    public static float trainTurn(State st, DriveInput in, VehicleSpec s) {
        return trainTurn(st.speed, nextSteer(st.steer, in.steer()), s);
    }

    /**
     * Where a vehicle turning about the point axle blocks forward of its centre (its rear axle) stands turned to yaw: that
     * point stays, its centre swings round it. When a block is in the way there: as {@link #turned}.
     */
    static double[] pivoted(State st, float yaw, double axle, VehicleSpec s, Terrain t) {
        if (axle == 0) return turned(st, yaw, s, t);
        double[] f0 = forward(st.yaw), f1 = forward(yaw);
        double x = st.x + (f0[0] - f1[0]) * axle, z = st.z + (f0[1] - f1[1]) * axle;
        if (!collides(x, st.y, z, yaw, s, t)) return new double[]{x, z};
        return turned(st, yaw, s, t);
    }

    /** The front wheels' angle after one tick, turning towards the steer input. */
    public static double nextSteer(double now, int steer) {
        return toward(now, steer * MAX_STEER, STEER_SPEED);
    }

    // ------------------------------------------------------------------------------------------
    // Footprint
    // ------------------------------------------------------------------------------------------

    /** Forward direction (x, z) of a yaw: Minecraft's (-sin, cos). */
    public static double[] forward(float yaw) {
        double r = Math.toRadians(yaw);
        return new double[]{-Math.sin(r), Math.cos(r)};
    }

    /** A point on the vehicle (right, up, forward) in the world, for a vehicle at (x, y, z) with this yaw. */
    public static double[] world(double x, double y, double z, float yaw, VehicleSpec.Vec p) {
        double[] f = forward(yaw);
        // right of the forward direction (x, z) is (-z, x)... seen from above with +z down: right = (-f.z, f.x)
        double rx = -f[1], rz = f[0];
        return new double[]{x + f[0] * p.forward() + rx * p.right(), y + p.up(), z + f[1] * p.forward() + rz * p.right()};
    }

    /**
     * The collision squares {minX, minY, minZ, maxX, maxY, maxZ} of a vehicle at (x, y, z) with this yaw. A towed unit
     * ({@link VehicleSpec.Extras#oriented}) has one box turned with it instead ({@link #oriented}): a row of axis-aligned
     * squares is up to 41 % wider than the body on a diagonal, which held trailers on posts they visibly clear.
     */
    public static List<double[]> footprint(double x, double y, double z, float yaw, VehicleSpec s) {
        if (s.extras().oriented()) return List.of(oriented(x, y, z, yaw, s.length() / 2, s.squareSize() / 2, s.height()));
        double[] f = forward(yaw);
        double h = s.squareSize() / 2;
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < s.squares(); i++) {
            double o = s.squareOffset(i);
            double cx = x + f[0] * o, cz = z + f[1] * o;
            out.add(new double[]{cx - h, y, cz - h, cx + h, y + s.height(), cz + h});
        }
        return out;
    }

    /** Does the vehicle at this place overlap a block? */
    public static boolean collides(double x, double y, double z, float yaw, VehicleSpec s, Terrain t) {
        List<double[]> sq = footprint(x, y, z, yaw, s);
        List<double[]> obs = obstacles(sq, 0, 0, 0, t);
        for (double[] a : sq) for (double[] b : obs) if (overlaps(a, b)) return true;
        return false;
    }

    /**
     * Whether two boxes overlap, touching not counted: by more than {@link #EPS} on every axis, the same measure
     * {@link #clip} moves by. (A looser one lets a turn beside a wall leave a square a hair inside it; clip then no
     * longer sees that wall as ahead, the next move goes on into it, and what is in a block can never turn again: a
     * towed unit, which must turn to follow, was wedged for good.)
     */
    static boolean overlaps(double[] a, double[] b) {
        double e = EPS;
        if (a.length > 6) return a[1] < b[4] - e && a[4] > b[1] + e && apart(a, b, 0, 0, -e) < 0;
        return a[0] < b[3] - e && a[3] > b[0] + e && a[1] < b[4] - e && a[4] > b[1] + e && a[2] < b[5] - e && a[5] > b[2] + e;
    }

    private static List<double[]> obstacles(List<double[]> squares, double dx, double dy, double dz, Terrain t) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (double[] b : squares) {
            minX = Math.min(minX, b[0] + Math.min(0, dx));
            minY = Math.min(minY, b[1] + Math.min(0, dy));
            minZ = Math.min(minZ, b[2] + Math.min(0, dz));
            maxX = Math.max(maxX, b[3] + Math.max(0, dx));
            maxY = Math.max(maxY, b[4] + Math.max(0, dy));
            maxZ = Math.max(maxZ, b[5] + Math.max(0, dz));
        }
        List<double[]> out = new ArrayList<>();
        t.boxes(minX - EPS, minY - EPS, minZ - EPS, maxX + EPS, maxY + EPS, maxZ + EPS, out);
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Moving with collision (vanilla style: Y, then the larger horizontal axis first)
    // ------------------------------------------------------------------------------------------

    /** The part of (dx, dy, dz) the squares can move before touching an obstacle. */
    static double[] collide(List<double[]> squares, double dx, double dy, double dz, Terrain t) {
        List<double[]> obs = obstacles(squares, dx, dy, dz, t);
        List<double[]> sq = new ArrayList<>();
        for (double[] b : squares) sq.add(b.clone());
        if (dy != 0) {
            for (double[] b : sq) for (double[] o : obs) dy = clip(b, o, dy, 1);
            shift(sq, 0, dy, 0);
        }
        boolean xFirst = Math.abs(dx) >= Math.abs(dz);
        for (int pass = 0; pass < 2; pass++) {
            boolean doX = (pass == 0) == xFirst;
            if (doX && dx != 0) {
                for (double[] b : sq) for (double[] o : obs) dx = clip(b, o, dx, 0);
                shift(sq, dx, 0, 0);
            } else if (!doX && dz != 0) {
                for (double[] b : sq) for (double[] o : obs) dz = clip(b, o, dz, 2);
                shift(sq, 0, 0, dz);
            }
        }
        return new double[]{dx, dy, dz};
    }

    // ------------------------------------------------------------------------------------------
    // A turned box (a towed unit's footprint): {minX, minY, minZ, maxX, maxY, maxZ, cx, cz, half length, half width, fx, fz}.
    // The first six are its axis-aligned bounds, so everything that only asks where it is (obstacles, hazards, cells)
    // treats it as any square; overlaps and clip test it by separating axes (the world's x and z, its length and width).
    // ------------------------------------------------------------------------------------------

    /** A box of half length hl and half width hw centred on (x, z), turned to yaw, from y up by height. */
    static double[] oriented(double x, double y, double z, float yaw, double hl, double hw, double height) {
        double[] f = forward(yaw);
        double ex = Math.abs(f[0]) * hl + Math.abs(f[1]) * hw, ez = Math.abs(f[1]) * hl + Math.abs(f[0]) * hw;
        return new double[]{x - ex, y, z - ez, x + ex, y + height, z + ez, x, z, hl, hw, f[0], f[1]};
    }

    /**
     * How far apart a turned box b (moved by (mx, mz)) and a block box o are on the axis that separates them best
     * (blocks; below 0 = they overlap there by that much), each box widened by grow.
     */
    private static double apart(double[] b, double[] o, double mx, double mz, double grow) {
        double ocx = (o[0] + o[3]) / 2, ocz = (o[2] + o[5]) / 2, ohx = (o[3] - o[0]) / 2, ohz = (o[5] - o[2]) / 2;
        double cx = b[6] + mx - ocx, cz = b[7] + mz - ocz;
        double hl = b[8], hw = b[9], fx = b[10], fz = b[11];
        double ex = Math.abs(fx) * hl + Math.abs(fz) * hw, ez = Math.abs(fz) * hl + Math.abs(fx) * hw;
        double best = Math.abs(cx) - (ex + ohx + grow);
        best = Math.max(best, Math.abs(cz) - (ez + ohz + grow));
        best = Math.max(best, Math.abs(cx * fx + cz * fz) - (hl + ohx * Math.abs(fx) + ohz * Math.abs(fz) + grow));
        best = Math.max(best, Math.abs(-cx * fz + cz * fx) - (hw + ohx * Math.abs(fz) + ohz * Math.abs(fx) + grow));
        return best;
    }

    /** {@link #clip} for a turned box: the separating axes swept along the move (exact for a move along one world axis). */
    private static double clipOriented(double[] b, double[] o, double d, int a) {
        if (a == 1) {
            if (apart(b, o, 0, 0, -EPS) >= 0) return d;   // not over it
            if (d > 0 && o[1] >= b[4] - EPS) return Math.min(d, o[1] - b[4]);
            if (d < 0 && o[4] <= b[1] + EPS) return Math.max(d, o[4] - b[1]);
            return d;
        }
        if (!(b[1] < o[4] - EPS && b[4] > o[1] + EPS)) return d;   // above or below it
        if (apart(b, o, 0, 0, -EPS) < 0) return d;                  // already in it: no wall to it (its way out)
        double mx = a == 0 ? 1 : 0, mz = a == 2 ? 1 : 0;
        double ocx = (o[0] + o[3]) / 2, ocz = (o[2] + o[5]) / 2, ohx = (o[3] - o[0]) / 2, ohz = (o[5] - o[2]) / 2;
        double cx = b[6] - ocx, cz = b[7] - ocz;
        double hl = b[8], hw = b[9], fx = b[10], fz = b[11];
        double ex = Math.abs(fx) * hl + Math.abs(fz) * hw, ez = Math.abs(fz) * hl + Math.abs(fx) * hw;
        // per axis n: the centres' distance c + s k along it, the reach r; they overlap where |c + s k| < r
        double[][] axes = {
                {cx, mx, ex + ohx},
                {cz, mz, ez + ohz},
                {cx * fx + cz * fz, mx * fx + mz * fz, hl + ohx * Math.abs(fx) + ohz * Math.abs(fz)},
                {-cx * fz + cz * fx, -mx * fz + mz * fx, hw + ohx * Math.abs(fz) + ohz * Math.abs(fx)}};
        double lo = -Double.MAX_VALUE, hi = Double.MAX_VALUE;
        for (double[] n : axes) {
            double c = n[0], k = n[1], r = n[2];
            if (Math.abs(k) < 1e-12) {
                if (Math.abs(c) >= r) return d;   // never meet on this axis
                continue;
            }
            double s1 = (-r - c) / k, s2 = (r - c) / k;
            lo = Math.max(lo, Math.min(s1, s2));
            hi = Math.min(hi, Math.max(s1, s2));
        }
        if (lo >= hi) return d;
        if (lo < 0 && hi > 0) {
            // touching it now (within EPS): it may slide along it, not go into it
            return apart(b, o, d * mx, d * mz, -EPS) < 0 ? 0 : d;
        }
        if (d > 0 && lo >= 0 && lo < d) return lo;
        if (d < 0 && hi <= 0 && hi > d) return hi;
        return d;
    }

    /** How far box b may move along axis a (0 x, 1 y, 2 z) by d before hitting o. */
    static double clip(double[] b, double[] o, double d, int a) {
        if (b.length > 6) return clipOriented(b, o, d, a);
        int p = (a + 1) % 3, q = (a + 2) % 3;
        // must overlap on the other two axes (touching does not count)
        if (!(b[p] < o[p + 3] - EPS && b[p + 3] > o[p] + EPS && b[q] < o[q + 3] - EPS && b[q + 3] > o[q] + EPS)) return d;
        if (d > 0 && o[a] >= b[a + 3] - EPS) return Math.min(d, o[a] - b[a + 3]);
        if (d < 0 && o[a + 3] <= b[a] + EPS) return Math.max(d, o[a + 3] - b[a]);
        return d;
    }

    private static void shift(List<double[]> sq, double dx, double dy, double dz) {
        for (double[] b : sq) {
            b[0] += dx;
            b[3] += dx;
            b[1] += dy;
            b[4] += dy;
            b[2] += dz;
            b[5] += dz;
            if (b.length > 6) {
                b[6] += dx;
                b[7] += dz;
            }
        }
    }

    private static List<double[]> moved(List<double[]> sq, double dx, double dy, double dz) {
        List<double[]> out = new ArrayList<>();
        for (double[] b : sq) out.add(b.clone());
        shift(out, dx, dy, dz);
        return out;
    }

    /** Whether it may step up a ledge this tick: on the ground, or only just off it (falling for at most {@link #COYOTE} ticks). */
    public static boolean canStep(State st) {
        return st.onGround || (st.air <= COYOTE && st.vy <= 0);
    }

    /**
     * Moves (dx, dy, dz) as far as the blocks allow, stepping up ledges up to stepHeight when blocked sideways while it
     * may step ({@link #canStep}) or as it lands. Returns the movement made {dx, dy, dz}.
     */
    static double[] move(List<double[]> sq, double dx, double dy, double dz, boolean canStep, double stepHeight, Terrain t) {
        double[] m = collide(sq, dx, dy, dz, t);
        boolean blockedSideways = Math.abs(m[0] - dx) > EPS || Math.abs(m[2] - dz) > EPS;
        boolean landing = dy < 0 && m[1] > dy + EPS;
        if (blockedSideways && (canStep || landing) && stepHeight > 0) {
            // lift, move sideways at that height, set down again: keep it if that got further
            double lift = collide(sq, 0, stepHeight, 0, t)[1];
            List<double[]> up = moved(sq, 0, lift, 0);
            double[] h = collide(up, dx, 0, dz, t);
            List<double[]> across = moved(up, h[0], 0, h[2]);
            double down = collide(across, 0, -lift - Math.max(0, -dy), 0, t)[1];
            if (h[0] * h[0] + h[2] * h[2] > m[0] * m[0] + m[2] * m[2] + EPS) return new double[]{h[0], lift + down, h[2]};
        }
        return m;
    }

    // ------------------------------------------------------------------------------------------
    // Hazards and slowdowns
    // ------------------------------------------------------------------------------------------

    /** Lava under or in the footprint, or water deeper than a block there. */
    public static boolean hazard(double x, double y, double z, float yaw, VehicleSpec s, Terrain t) {
        for (double[] b : footprint(x, y, z, yaw, s)) {
            for (int bx = floor(b[0] + 1e-6); bx <= floor(b[3] - 1e-6); bx++) {
                for (int bz = floor(b[2] + 1e-6); bz <= floor(b[5] - 1e-6); bz++) {
                    int feet = floor(y + 0.1);
                    for (int by = floor(y - 0.6); by <= feet; by++) if (t.medium(bx, by, bz) == Medium.LAVA) return true;
                    if (t.medium(bx, feet, bz) == Medium.WATER && t.medium(bx, feet + 1, bz) == Medium.WATER) return true;
                }
            }
        }
        return false;
    }

    /**
     * The top-speed factor where the vehicle is: 0.4 in water, 0.5 on honey / cobwebs / powder snow and on soul sand,
     * 0.75 on sand, gravel, snow or mud, else 1. An all-terrain vehicle ignores soul sand and rough ground.
     */
    public static double slowdown(double x, double y, double z, float yaw, VehicleSpec s, Terrain t) {
        return slowdown(x, y, z, yaw, s, t, s.extras().allTerrain());
    }

    /** {@link #slowdown} for a unit that is all-terrain or not as given (a towed unit: as the unit that tows it). */
    public static double slowdown(double x, double y, double z, float yaw, VehicleSpec s, Terrain t, boolean allTerrain) {
        double f = 1;
        double[] fw = forward(yaw);
        for (int i = 0; i < s.squares(); i++) {
            double o = s.squareOffset(i);
            int bx = floor(x + fw[0] * o), bz = floor(z + fw[1] * o);
            Medium in = t.medium(bx, floor(y + 0.1), bz), under = t.medium(bx, floor(y - 0.1), bz);
            if (in == Medium.WATER) f = Math.min(f, 0.4);
            if (under == Medium.SLOW || in == Medium.SLOW) f = Math.min(f, 0.5);
            if (allTerrain) continue;
            if (under == Medium.SINK || in == Medium.SINK) f = Math.min(f, 0.5);
            if (under == Medium.ROUGH || in == Medium.ROUGH) f = Math.min(f, ROUGH_FACTOR);
        }
        return f;
    }

    static int floor(double d) {
        return (int) Math.floor(d);
    }

    // ------------------------------------------------------------------------------------------
    // One tick
    // ------------------------------------------------------------------------------------------

    /**
     * One tick: speed, turning, gravity, the move with collisions and steps, the wheels.
     *
     * @param cap the server's top speed (blocks/s)
     */
    public static void step(State st, DriveInput in, VehicleSpec s, Terrain t, double cap) {
        step(st, in, s, t, cap, 1f);
    }

    /** One tick, turning only turnScale (0 .. 1) as much as usual (a train near its jack-knife limit: {@link TrainPhysics}). */
    public static void step(State st, DriveInput in, VehicleSpec s, Terrain t, double cap, float turnScale) {
        step(st, in, s, t, cap, turnScale, 1, cap);
    }

    /**
     * One tick on a road (국도): on good ground (nothing slows it) the top speed is bonus times as high (1.2), but never
     * over bonusCap (the server's top speed, vehicles.max-speed).
     */
    public static void step(State st, DriveInput in, VehicleSpec s, Terrain t, double cap, float turnScale, double bonus, double bonusCap) {
        step(st, in, s, t, cap, turnScale, bonus, bonusCap, 1, 1);
    }

    /**
     * One tick with the vehicle's feel ({@link VehicleFeel}: its load and the slope): the top speed topScale times as high
     * (never over bonusCap), the acceleration accelScale times.
     */
    public static void step(State st, DriveInput in, VehicleSpec s, Terrain t, double cap, float turnScale, double bonus, double bonusCap,
                            double topScale, double accelScale) {
        st.bumped = false;
        double slow = slowdown(st.x, st.y, st.z, st.yaw, s, t);
        double top = Math.min(s.speed(), cap);
        if (bonus > 1 && slow >= 1 && top > 0) slow = Math.max(1, Math.min(bonus, bonusCap / top));
        if (topScale != 1) {
            slow *= Math.max(0, topScale);
            if (topScale > 1 && top > 0) slow = Math.min(slow, Math.max(1, bonusCap / top));   // downhill: never past the server's top
        }
        st.speed = nextSpeed(st.speed, in.forward(), in.backward(), s, slow, cap, accelScale);

        // a drift (VehicleSpec.Drift: the sports car, Ctrl held while steering at speed): the nose swings in faster
        // than the car changes its way, so it slides with its nose turned in; let go, it grips again
        VehicleSpec.Drift drift = s.extras().drift();
        boolean drifting = drift != null && in.sprint() && in.steer() != 0 && st.onGround && st.speed >= drift.minSpeed();
        // a train's driven unit steers with its front wheels' angle as they turn (st.steer) about its rear axle, so its
        // hitch, behind that, does not swing out the wrong way first (TrainPhysics)
        boolean train = s.train() != null;
        float turn = (train ? trainTurn(st.speed, nextSteer(st.steer, in.steer()), s) : yawRate(st.speed, in.steer(), s))
                * turnScale * (drifting ? (float) drift.turn() : 1f);
        if (turn != 0) {
            float yaw = wrap(st.yaw + turn);
            double[] at = train ? pivoted(st, yaw, s.train().rearAxle(), s, t) : turned(st, yaw, s, t);
            if (at != null) {
                st.x = at[0];
                st.z = at[1];
                st.yaw = yaw;
            }
        }
        st.steer = nextSteer(st.steer, in.steer());
        if (drift != null) {
            // steering left makes the yaw smaller: the nose is then left of the way it goes (slip below 0)
            st.slip = drifting ? toward(st.slip, -in.steer() * drift.angle(), drift.build() * DT) : toward(st.slip, 0, drift.recover() * DT);
            if (st.slip != 0 && st.speed > 0) st.speed = Math.max(0, st.speed - drift.drag() * Math.abs(st.slip) / drift.angle() * DT);
        }

        // gravity: on the ground a small push down keeps it there (and finds out when the ground is gone)
        st.vy = st.onGround ? -GRAVITY : Math.max(-MAX_FALL, (st.vy - GRAVITY) * DRAG);
        double[] f = forward(st.slip == 0 ? st.yaw : wrap((float) (st.yaw - st.slip)));
        double dist = st.speed * DT;
        double dx = f[0] * dist, dz = f[1] * dist;

        List<double[]> sq = footprint(st.x, st.y, st.z, st.yaw, s);
        double[] m = glide(sq, move(sq, dx, st.vy, dz, canStep(st), s.stepHeight(), t), dx, st.vy, dz, canStep(st), s.stepHeight(), t);
        // not onto lava or into deep water (unless already in it: then it may drive out)
        if ((m[0] != 0 || m[2] != 0) && hazard(st.x + m[0], st.y + m[1], st.z + m[2], st.yaw, s, t)
                && !hazard(st.x, st.y, st.z, st.yaw, s, t)) {
            m = collide(sq, 0, st.vy, 0, t);
            st.bumped = Math.abs(st.speed) > 2;
            st.speed = 0;
        }
        land(st, sq, m, t);

        // speed lost against a wall (never by landing: only what the blocks took off the move sideways)
        double want = Math.hypot(dx, dz), got = Math.hypot(m[0], m[2]);
        if (want > 1e-4 && got < want * 0.5 && !st.bumped) {
            st.bumped = Math.abs(st.speed) > 2;
            st.speed = st.speed * got / want;
            if (Math.abs(st.speed) < 0.05) st.speed = 0;
        }
        st.x += m[0];
        st.y += m[1];
        st.z += m[2];
        st.roll = (st.roll + Math.signum(st.speed) * got / Math.max(0.05, s.wheelRadius())) % (Math.PI * 4);
    }

    /** How far sideways (blocks, at most the move's own length) a move may glide round a corner it only just caught ({@link #glide}). */
    public static final double GLIDE = 0.3;
    /** How far sideways (blocks) a vehicle may slide off a wall it touches to turn ({@link #turned}). */
    public static final double SLIDE = 0.2;

    /**
     * A move blocked by a corner it only just caught (a post, a railing's end, the step of a wall on a diagonal: the
     * collision squares are axis-aligned and do not turn with the vehicle, so on a slant their corners catch what its body
     * would pass): the same move nudged up to {@link #GLIDE} (and never more than its own length) sideways, when that gets
     * it further along its way; else m as it was. A wall met head-on or along its face is no corner: nothing changes.
     */
    static double[] glide(List<double[]> sq, double[] m, double dx, double dy, double dz, boolean canStep, double stepHeight, Terrain t) {
        double want = Math.hypot(dx, dz);
        if (want < 1e-4) return m;
        double ux = dx / want, uz = dz / want;
        double best = m[0] * ux + m[2] * uz;
        if (best >= want * 0.98) return m;
        double[] out = m;
        double most = Math.min(GLIDE, want);
        for (int side = -1; side <= 1; side += 2) {
            for (int k = 1; k <= 3; k++) {
                // sideways first (as far as the blocks let it), then the move from there
                double g = most * k / 3;
                double[] s1 = collide(sq, -uz * side * g, 0, ux * side * g, t);
                double[] s2 = move(moved(sq, s1[0], 0, s1[2]), dx, dy, dz, canStep, stepHeight, t);
                double[] c = {s1[0] + s2[0], s2[1], s1[2] + s2[2]};
                double along = c[0] * ux + c[2] * uz;
                if (along > best + 1e-6 && Math.abs(-c[0] * uz + c[2] * ux) <= g + 1e-6) {
                    best = along;
                    out = c;
                }
            }
        }
        return out;
    }

    /**
     * Where the vehicle may stand turned to yaw: where it is; else, its rearmost or foremost square kept where it is
     * (the end touching a wall stays, the other swings away from it, as a car pulls away from a kerb); else after sliding
     * up to {@link #SLIDE} sideways (as far as the blocks let it: never through one). {x, z}, or null: the turn is not
     * made. (Turning about its middle only, a long bus touching a wall with its rear could not steer away from it: the
     * rear swings in as the front swings out, and it scraped along the wall to its end.)
     */
    static double[] turned(State st, float yaw, VehicleSpec s, Terrain t) {
        if (!collides(st.x, st.y, st.z, yaw, s, t)) return new double[]{st.x, st.z};
        if (collides(st.x, st.y, st.z, st.yaw, s, t)) return null;   // already in a block: as before, no turn
        double[] f0 = forward(st.yaw), f1 = forward(yaw);
        int n = s.squares();
        if (n > 1) {
            for (int i : new int[]{0, n - 1}) {
                double o = s.squareOffset(i), x = st.x + (f0[0] - f1[0]) * o, z = st.z + (f0[1] - f1[1]) * o;
                if (!collides(x, st.y, z, yaw, s, t)) return new double[]{x, z};
            }
        }
        List<double[]> sq = footprint(st.x, st.y, st.z, st.yaw, s);
        double rx = -f0[1], rz = f0[0];
        for (int k = 1; k <= 2; k++) {
            for (int side = -1; side <= 1; side += 2) {
                double d = SLIDE * k / 2;
                double[] m = collide(sq, rx * side * d, 0, rz * side * d, t);
                double x = st.x + m[0], z = st.z + m[2];
                if (!collides(x, st.y, z, yaw, s, t)) return new double[]{x, z};
            }
        }
        return null;
    }

    /**
     * After the move m (changed here): whether it is on the ground now. Ground a little lower than it was on (a slab,
     * stairs, a block down) is followed instead of fallen to: up to {@link #SNAP} at once, else {@link #DESCENT} a tick,
     * as far as {@link #STEP_DOWN} (it counts as on the ground meanwhile, so it keeps stepping and steering). vy and the
     * time in the air follow.
     */
    static void land(State st, List<double[]> sq, double[] m, Terrain t) {
        boolean wasOnGround = st.onGround;
        st.onGround = st.vy < 0 && m[1] > st.vy + EPS;
        if (!st.onGround && wasOnGround && m[1] <= 0) {
            double[] below = collide(moved(sq, m[0], m[1], m[2]), 0, -STEP_DOWN, 0, t);
            if (below[1] > -STEP_DOWN + EPS) {
                double drop = -below[1];
                m[1] -= drop <= SNAP ? drop : Math.min(drop, Math.max(0, DESCENT + m[1]));
                st.onGround = true;
            }
        }
        if (st.onGround || (st.vy > 0 && m[1] < st.vy - EPS)) st.vy = 0;
        st.air = st.onGround ? 0 : st.air + 1;
    }

    /** Whether something holds it up (a parked vehicle checks now and then: the block under it may be gone). */
    public static boolean supported(State st, VehicleSpec s, Terrain t) {
        double[] m = collide(footprint(st.x, st.y, st.z, st.yaw, s), 0, -0.05, 0, t);
        return m[1] > -0.05 + EPS;
    }

    public static float wrap(float yaw) {
        float y = yaw % 360f;
        return y < 0 ? y + 360f : y;
    }

    /**
     * Where a ray (eye, direction) first meets the vehicle's box (length x width x height, turned with it), as the
     * forward offset (blocks) of that point on the vehicle; NaN if it misses. Tells a click on the truck's bed from one
     * on its cab.
     */
    public static double hitForward(double x, double y, double z, float yaw, VehicleSpec s,
                                    double ex, double ey, double ez, double vx, double vy, double vz) {
        double[] f = forward(yaw);
        double rx = -f[1], rz = f[0];
        // into the vehicle's frame: (right, up, forward)
        double px = (ex - x) * rx + (ez - z) * rz, py = ey - y, pz = (ex - x) * f[0] + (ez - z) * f[1];
        double dxr = vx * rx + vz * rz, dyr = vy, dzr = vx * f[0] + vz * f[1];
        double[] lo = {-s.width() / 2, 0, -s.length() / 2}, hi = {s.width() / 2, s.height(), s.length() / 2};
        double[] p = {px, py, pz}, d = {dxr, dyr, dzr};
        double tmin = 0, tmax = 64;
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-12) {
                if (p[a] < lo[a] || p[a] > hi[a]) return Double.NaN;
                continue;
            }
            double t1 = (lo[a] - p[a]) / d[a], t2 = (hi[a] - p[a]) / d[a];
            tmin = Math.max(tmin, Math.min(t1, t2));
            tmax = Math.min(tmax, Math.max(t1, t2));
            if (tmin > tmax) return Double.NaN;
        }
        return pz + dzr * tmin;
    }
}
