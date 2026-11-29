package dev.stsv.core.minigame.alkkagi;

import java.util.ArrayList;
import java.util.List;

/**
 * The board's physics: discs sliding on a flat board, seen from above (x, z in blocks, seconds). Pure Java, deterministic
 * (the same shot gives the same result every time, in the same order), so the bot can try shots on a copy and the
 * tests can check it.
 *
 * <ul>
 *   <li><b>Time</b>: one game tick (1/20 s) is {@link #SUBSTEPS} fixed sub-steps; the fastest disc moves less than a
 *   third of the smallest radius in one, so nothing passes through anything.</li>
 *   <li><b>Friction</b>: sliding friction, the same slowing for every disc whatever its weight ({@link #FRICTION} blocks/s²,
 *   like μg): a disc at v stops after v² / 2F blocks.</li>
 *   <li><b>Collisions</b>: two discs that touch and close in on each other exchange an impulse along the line of their
 *   centres, by their masses, with {@link #RESTITUTION} of the closing speed coming back (a little is lost as click).
 *   Overlaps are pushed apart by inverse mass. Each sub-step runs over the touching pairs several times, so a chain (a
 *   hit on a row of touching discs) passes the push down the row the way a Newton's cradle does.</li>
 *   <li><b>Falling</b>: a disc whose centre leaves the board's rectangle is off: it collides with nothing any more.</li>
 * </ul>
 */
public final class Physics {

    public static final int TICKS_PER_SECOND = 20;
    public static final int SUBSTEPS = 8;
    public static final double DT = 1.0 / TICKS_PER_SECOND / SUBSTEPS;
    /** Sliding friction, blocks/s² (a disc at 12 blocks/s slides 12 blocks). */
    public static final double FRICTION = 6.0;
    /** Share of the closing speed that comes back after a hit. */
    public static final double RESTITUTION = 0.7;
    /** Passes over the touching pairs per sub-step (chains of touching discs). */
    static final int ITERATIONS = 6;
    /** Slower than this (blocks/s) is stopped. */
    static final double STOP = 0.03;
    /** The longest a shot may run (ticks) before everything is stopped by force. */
    public static final int MAX_TICKS = 20 * 20;

    /** One disc: where it is, how it moves, its size and weight, and whether it is still on the board. */
    public static final class Body {
        public final int id;
        public final double r, m;
        public double x, z, vx, vz;
        public boolean on = true;
        /** the tick of the shot it fell in (or -1) */
        public int fellAt = -1;

        public Body(int id, double x, double z, double r, double m) {
            this.id = id;
            this.x = x;
            this.z = z;
            this.r = r;
            this.m = m;
        }

        Body copy() {
            Body b = new Body(id, x, z, r, m);
            b.vx = vx;
            b.vz = vz;
            b.on = on;
            b.fellAt = fellAt;
            return b;
        }

        public double speed() {
            return Math.hypot(vx, vz);
        }

        public boolean moving() {
            return vx != 0 || vz != 0;
        }
    }

    /** Two discs met this tick, with this impulse (for the click's loudness). */
    public record Hit(int a, int b, double impulse, double x, double z) {}

    /** What one tick did: the hits and the discs that went off the board. */
    public record Step(List<Hit> hits, List<Body> fell) {}

    private final List<Body> bodies;
    public final double minX, maxX, minZ, maxZ;
    private int ticks;

    /** A board whose surface is the rectangle [minX, maxX] × [minZ, maxZ]. */
    public Physics(double minX, double maxX, double minZ, double maxZ) {
        this(new ArrayList<>(), minX, maxX, minZ, maxZ);
    }

    private Physics(List<Body> bodies, double minX, double maxX, double minZ, double maxZ) {
        this.bodies = bodies;
        this.minX = minX;
        this.maxX = maxX;
        this.minZ = minZ;
        this.maxZ = maxZ;
    }

    public Body add(double x, double z, double r, double m) {
        Body b = new Body(bodies.size(), x, z, r, m);
        bodies.add(b);
        return b;
    }

    public List<Body> bodies() {
        return bodies;
    }

    public Body body(int id) {
        return bodies.get(id);
    }

    /** A copy to try things on (the bot). */
    public Physics copy() {
        List<Body> c = new ArrayList<>(bodies.size());
        for (Body b : bodies) c.add(b.copy());
        Physics p = new Physics(c, minX, maxX, minZ, maxZ);
        p.ticks = ticks;
        return p;
    }

    /** A flick: the disc starts at this velocity (blocks/s). The shot's clock starts again. */
    public void flick(int id, double vx, double vz) {
        Body b = bodies.get(id);
        b.vx = vx;
        b.vz = vz;
        ticks = 0;
    }

    public boolean inside(double x, double z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    /** Is everything on the board at rest? */
    public boolean stopped() {
        for (Body b : bodies) if (b.on && b.moving()) return false;
        return true;
    }

    /** Ticks since the last flick. */
    public int ticks() {
        return ticks;
    }

    /** Stops everything at once (a shot that ran too long). */
    public void halt() {
        for (Body b : bodies) if (b.on) {
            b.vx = 0;
            b.vz = 0;
        }
    }

    /** One game tick. */
    public Step tick() {
        List<Hit> hits = new ArrayList<>();
        List<Body> fell = new ArrayList<>();
        int n = bodies.size();
        boolean[] awake = new boolean[n];
        java.util.Map<Integer, Integer> hitAt = new java.util.HashMap<>();
        for (int s = 0; s < SUBSTEPS; s++) {
            // move and slow down
            for (Body b : bodies) {
                if (!b.on) continue;
                awake[b.id] = b.moving();
                if (!awake[b.id]) continue;
                b.x += b.vx * DT;
                b.z += b.vz * DT;
                double v = b.speed(), slow = FRICTION * DT;
                if (v <= slow || v - slow < STOP) {
                    b.vx = 0;
                    b.vz = 0;
                } else {
                    double k = (v - slow) / v;
                    b.vx *= k;
                    b.vz *= k;
                }
                if (!inside(b.x, b.z)) {
                    b.on = false;
                    b.fellAt = ticks;
                    fell.add(b);
                }
            }
            // touching pairs, a few passes (chains); only pairs with a moving (or just pushed) disc can touch
            for (int it = 0; it < ITERATIONS; it++) {
                boolean any = false;
                for (int i = 0; i < n; i++) {
                    Body a = bodies.get(i);
                    if (!a.on) continue;
                    for (int j = i + 1; j < n; j++) {
                        Body b = bodies.get(j);
                        if (!b.on || !(awake[i] || awake[j])) continue;
                        double dx = b.x - a.x, dz = b.z - a.z, rr = a.r + b.r;
                        double d2 = dx * dx + dz * dz;
                        if (d2 >= rr * rr) continue;
                        double d = Math.sqrt(d2);
                        double nx, nz;
                        if (d < 1e-9) {
                            nx = 1;
                            nz = 0;
                        } else {
                            nx = dx / d;
                            nz = dz / d;
                        }
                        double ia = 1 / a.m, ib = 1 / b.m;
                        // apart by inverse mass
                        double over = rr - d;
                        if (over > 1e-6) {
                            double pa = over * ia / (ia + ib), pb = over * ib / (ia + ib);
                            a.x -= nx * pa;
                            a.z -= nz * pa;
                            b.x += nx * pb;
                            b.z += nz * pb;
                        }
                        double vn = (b.vx - a.vx) * nx + (b.vz - a.vz) * nz;
                        if (vn >= 0) continue;
                        double j2 = -(1 + RESTITUTION) * vn / (ia + ib);
                        a.vx -= j2 * ia * nx;
                        a.vz -= j2 * ia * nz;
                        b.vx += j2 * ib * nx;
                        b.vz += j2 * ib * nz;
                        awake[i] = true;
                        awake[j] = true;
                        any = true;
                        Integer at = hitAt.get(i * n + j);
                        if (at == null) {
                            hitAt.put(i * n + j, hits.size());
                            hits.add(new Hit(i, j, j2, a.x + nx * a.r, a.z + nz * a.r));
                        } else if (j2 > hits.get(at).impulse()) {
                            Hit o = hits.get(at);
                            hits.set(at, new Hit(i, j, j2, o.x(), o.z()));
                        }
                    }
                }
                if (!any) break;
            }
        }
        ticks++;
        return new Step(hits, fell);
    }

    /** Runs the shot to its end (everything stopped, or {@link #MAX_TICKS}); returns the ticks it took. */
    public int run() {
        int t = 0;
        while (!stopped()) {
            tick();
            if (++t >= MAX_TICKS) {
                halt();
                break;
            }
        }
        return t;
    }

    /** The speed of a flick at this power (0..1) for a disc of this mass: the light ones go faster. */
    public static double flickSpeed(double power, double mass) {
        return MAX_SPEED * Math.clamp(power, 0, 1) * Math.pow(REFERENCE_MASS / mass, MASS_POWER);
    }

    /**
     * A middle piece at full power: 8.7 blocks/s, about 6 blocks before it stops (the 궁 about 5, a 졸 about 8): no flick
     * sends a piece the length of the board, and one relayed through a piece in between arrives nearly spent.
     */
    public static final double MAX_SPEED = 8.7;
    static final double MASS_POWER = 0.27;
    static final double REFERENCE_MASS = Piece.Kind.CHA.mass;

    /**
     * Where a disc sent from (x, z) along the unit direction (dx, dz) first touches something: the distance it goes
     * until it touches another disc on the board, or reaches the board's edge (its centre). For the aim line.
     * Returns {distance, id of the disc it touches or -1}.
     */
    public double[] firstContact(int id, double dx, double dz, double max) {
        Body me = bodies.get(id);
        double bestT = max;
        int who = -1;
        for (Body o : bodies) {
            if (o == me || !o.on) continue;
            // |p + t d - o| = r1 + r2
            double px = me.x - o.x, pz = me.z - o.z, rr = me.r + o.r;
            double b = px * dx + pz * dz, c = px * px + pz * pz - rr * rr;
            double disc = b * b - c;
            if (disc < 0) continue;
            double t = -b - Math.sqrt(disc);
            if (t < 0) {
                if (c < 0 && b < 0) t = 0;      // touching already and moving into it
                else continue;
            }
            if (t < bestT) {
                bestT = t;
                who = o.id;
            }
        }
        // the edge (its centre leaves)
        double edge = max;
        if (dx > 1e-9) edge = Math.min(edge, (maxX - me.x) / dx);
        if (dx < -1e-9) edge = Math.min(edge, (minX - me.x) / dx);
        if (dz > 1e-9) edge = Math.min(edge, (maxZ - me.z) / dz);
        if (dz < -1e-9) edge = Math.min(edge, (minZ - me.z) / dz);
        if (edge < bestT) return new double[]{Math.max(0, edge), -1};
        return new double[]{bestT, who};
    }
}
