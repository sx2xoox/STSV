package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * A player's body moving through blocks, tick by tick, the way the game moves it (1.21: a 0.6 x 1.8 box; walking and
 * sprinting speed and the ground's slipperiness, jumping (0.42 up, a sprint jump's push forward), steering in the air,
 * gravity and drag, collision axis by axis with the step up of 0.6, ladders, slime bounces, slow falling and jump boost).
 * Close enough that a jump it makes is a jump a player makes; it never strafes at 45 degrees or uses tricks a good
 * player does, so it errs on the side of "too hard" ({@link JumpCheck}). Pure.
 */
public final class JumpSim {

    /** What is at a block (null for air). */
    public interface Terrain {
        String at(int x, int y, int z);
    }

    public static final double HALF = 0.3, HEIGHT = 1.8, STEP = 0.6;
    static final double EPS = 1e-7;

    private final Terrain terrain;
    public double x, y, z, vx, vy, vz;
    public boolean onGround, sprint = true, horizontalCollision;
    public boolean slowFall;
    public int jumpBoost;
    private int noJump;
    /** the block the body stood on after the last tick (when on the ground), else null */
    public Cell support;
    /** the boxes under the feet were slime and bounced */
    public boolean bounced;

    public JumpSim(Terrain terrain, double x, double y, double z) {
        this.terrain = terrain;
        this.x = x;
        this.y = y;
        this.z = z;
        this.onGround = true;
        this.vy = -0.0784;
    }

    private final java.util.HashMap<Long, BlockShape> shapes = new java.util.HashMap<>();

    BlockShape shape(int bx, int by, int bz) {
        long k = Blocks.key(bx, by, bz);
        BlockShape s = shapes.get(k);
        if (s == null) {
            s = BlockShape.of(terrain.at(bx, by, bz));
            shapes.put(k, s);
        }
        return s;
    }

    /** Every collision box touching this region (world coordinates). */
    private List<double[]> boxes(double x1, double y1, double z1, double x2, double y2, double z2) {
        List<double[]> out = new ArrayList<>();
        for (int bx = (int) Math.floor(x1) - 1; bx <= (int) Math.floor(x2) + 1; bx++)
            for (int by = (int) Math.floor(y1) - 1; by <= (int) Math.floor(y2) + 1; by++)
                for (int bz = (int) Math.floor(z1) - 1; bz <= (int) Math.floor(z2) + 1; bz++) {
                    BlockShape s = shape(bx, by, bz);
                    for (double[] b : s.boxes()) {
                        double[] w = {bx + b[0], by + b[1], bz + b[2], bx + b[3], by + b[4], bz + b[5], bx, by, bz};
                        if (w[3] > x1 && w[0] < x2 && w[4] > y1 && w[1] < y2 && w[5] > z1 && w[2] < z2) out.add(w);
                    }
                }
        return out;
    }

    private static double clipY(List<double[]> bs, double[] p, double dy) {
        for (double[] b : bs) {
            if (b[3] <= p[0] + EPS || b[0] >= p[3] - EPS || b[5] <= p[2] + EPS || b[2] >= p[5] - EPS) continue;
            if (dy > 0 && p[4] <= b[1] + EPS) dy = Math.min(dy, b[1] - p[4]);
            else if (dy < 0 && p[1] >= b[4] - EPS) dy = Math.max(dy, b[4] - p[1]);
        }
        return dy;
    }

    private static double clipX(List<double[]> bs, double[] p, double dx) {
        for (double[] b : bs) {
            if (b[4] <= p[1] + EPS || b[1] >= p[4] - EPS || b[5] <= p[2] + EPS || b[2] >= p[5] - EPS) continue;
            if (dx > 0 && p[3] <= b[0] + EPS) dx = Math.min(dx, b[0] - p[3]);
            else if (dx < 0 && p[0] >= b[3] - EPS) dx = Math.max(dx, b[3] - p[0]);
        }
        return dx;
    }

    private static double clipZ(List<double[]> bs, double[] p, double dz) {
        for (double[] b : bs) {
            if (b[4] <= p[1] + EPS || b[1] >= p[4] - EPS || b[3] <= p[0] + EPS || b[0] >= p[3] - EPS) continue;
            if (dz > 0 && p[5] <= b[2] + EPS) dz = Math.min(dz, b[2] - p[5]);
            else if (dz < 0 && p[2] >= b[5] - EPS) dz = Math.max(dz, b[5] - p[2]);
        }
        return dz;
    }

    private static void shift(double[] p, double dx, double dy, double dz) {
        p[0] += dx;
        p[3] += dx;
        p[1] += dy;
        p[4] += dy;
        p[2] += dz;
        p[5] += dz;
    }

    /** The movement left after collision, axis by axis (y, then the larger of x and z first). */
    private double[] collide(double[] start, double dx, double dy, double dz) {
        double[] p = start.clone();
        List<double[]> bs = boxes(Math.min(p[0], p[0] + dx), Math.min(p[1], p[1] + dy), Math.min(p[2], p[2] + dz),
                Math.max(p[3], p[3] + dx), Math.max(p[4], p[4] + dy), Math.max(p[5], p[5] + dz));
        double ry = clipY(bs, p, dy);
        shift(p, 0, ry, 0);
        double rx, rz;
        if (Math.abs(dx) < Math.abs(dz)) {
            rz = clipZ(bs, p, dz);
            shift(p, 0, 0, rz);
            rx = clipX(bs, p, dx);
            shift(p, rx, 0, 0);
        } else {
            rx = clipX(bs, p, dx);
            shift(p, rx, 0, 0);
            rz = clipZ(bs, p, dz);
            shift(p, 0, 0, rz);
        }
        return new double[]{rx, ry, rz};
    }

    private double[] aabb() {
        return new double[]{x - HALF, y, z - HALF, x + HALF, y + HEIGHT, z + HALF};
    }

    /** Moves by (dx, dy, dz) through the blocks; sets the collision flags, the ground and what is under the feet. */
    void move(double dx, double dy, double dz) {
        double[] p = aabb();
        double[] r = collide(p, dx, dy, dz);
        boolean hx = Math.abs(r[0] - dx) > EPS, hz = Math.abs(r[2] - dz) > EPS, vert = Math.abs(r[1] - dy) > EPS;
        boolean groundNow = vert && dy < 0;
        if ((onGround || groundNow) && (hx || hz)) {
            // the step up (0.6): up, across, back down; kept when it goes farther
            double[] q = p.clone();
            double sy = collideOnly(q, STEP);
            double[] across = collide(q, dx, 0, dz);
            shift(q, across[0], 0, across[2]);
            double down = collideOnly(q, -sy + (dy < 0 ? dy : 0));
            double stepped = across[0] * across[0] + across[2] * across[2];
            if (stepped > r[0] * r[0] + r[2] * r[2] + EPS) {
                r = new double[]{across[0], sy + down, across[2]};
                hx = Math.abs(r[0] - dx) > EPS;
                hz = Math.abs(r[2] - dz) > EPS;
                vert = true;
                groundNow = true;
            }
        }
        x += r[0];
        y += r[1];
        z += r[2];
        horizontalCollision = hx || hz;
        boolean landed = vert && dy < 0;
        onGround = landed || (groundNow && vert);
        if (hx) vx = 0;
        if (hz) vz = 0;
        support = onGround ? findSupport(0, 0) : null;
        if (onGround && support == null) support = findSupport(-r[0], -r[2]);
        bounced = false;
        if (vert) {
            BlockShape under = support == null ? null : shape(support.x(), support.y(), support.z());
            if (under != null && under.bounce() && dy < 0 && !sneak) {
                vy = -dy;
                bounced = true;
            } else vy = 0;
        }
    }

    public boolean sneak;

    private double collideOnly(double[] p, double dy) {
        List<double[]> bs = boxes(p[0], Math.min(p[1], p[1] + dy), p[2], p[3], Math.max(p[4], p[4] + dy), p[5]);
        double r = clipY(bs, p, dy);
        shift(p, 0, r, 0);
        return r;
    }

    /** The block whose top the feet stand on (the one under the middle when several). */
    private Cell findSupport(double ox, double oz) {
        double[] p = aabb();
        shift(p, ox, 0, oz);
        double x = this.x + ox, z = this.z + oz;
        List<double[]> bs = boxes(p[0], p[1] - 0.01, p[2], p[3], p[1] + 0.01, p[5]);
        Cell best = null;
        double bestD = Double.MAX_VALUE;
        for (double[] b : bs) {
            if (Math.abs(b[4] - y) > 1e-4) continue;
            if (b[3] <= p[0] + EPS || b[0] >= p[3] - EPS || b[5] <= p[2] + EPS || b[2] >= p[5] - EPS) continue;
            double cx = Math.clamp(x, b[0], b[3]) - x, cz = Math.clamp(z, b[2], b[5]) - z;
            double d = cx * cx + cz * cz;
            if (d < bestD) {
                bestD = d;
                best = new Cell((int) b[6], (int) b[7], (int) b[8]);
            }
        }
        return best;
    }

    /** Is the body in a ladder or a vine? */
    public boolean climbing() {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        return shape(bx, by, bz).climb();
    }

    /** Does the body touch water or lava? */
    public boolean inKill() {
        double[] p = aabb();
        for (int bx = (int) Math.floor(p[0]); bx <= (int) Math.floor(p[3]); bx++)
            for (int by = (int) Math.floor(p[1]); by <= (int) Math.floor(p[4]); by++)
                for (int bz = (int) Math.floor(p[2]); bz <= (int) Math.floor(p[5]); bz++) if (shape(bx, by, bz).kill()) return true;
        return false;
    }

    /**
     * One tick: facing yaw (degrees, the game's: 0 = +z, 90 = -x), holding forward (or backward when forward is
     * negative), jump held or not.
     */
    public void tick(float yaw, double forward, boolean jump) {
        if (Math.abs(vx) < 0.003) vx = 0;
        if (Math.abs(vy) < 0.003) vy = 0;
        if (Math.abs(vz) < 0.003) vz = 0;
        double r = Math.toRadians(yaw);
        if (!jump) noJump = 0;
        else if (noJump > 0) noJump--;
        if (jump && onGround && noJump == 0) {
            vy = 0.42 + 0.1 * jumpBoost;
            if (sprint) {
                vx += -Math.sin(r) * 0.2;
                vz += Math.cos(r) * 0.2;
            }
            noJump = 10;
        }
        double bf = 1.0;
        if (onGround) {
            int bx = (int) Math.floor(x), by = (int) Math.floor(y - 0.500001), bz = (int) Math.floor(z);
            bf = shape(bx, by, bz).friction();
        }
        double f1 = onGround ? bf * 0.91 : 0.91;
        double speed = onGround ? (sprint ? 0.13 : 0.1) * (0.21600002 / (bf * bf * bf)) : (sprint ? 0.026 : 0.02);
        double in = Math.clamp(forward, -1, 1) * 0.98;
        vx += -Math.sin(r) * in * speed;
        vz += Math.cos(r) * in * speed;
        boolean climb = climbing();
        if (climb) {
            vx = Math.clamp(vx, -0.15, 0.15);
            vz = Math.clamp(vz, -0.15, 0.15);
            vy = Math.max(vy, -0.15);
        }
        move(vx, vy, vz);
        if (support != null && shape(support.x(), support.y(), support.z()).bounce() && Math.abs(vy) < 0.1 && !sneak) {
            double k = 0.4 + Math.abs(vy) * 0.2;
            vx *= k;
            vz *= k;
        }
        if ((horizontalCollision || jump) && climbing()) vy = 0.2;
        if (horizontalCollision && !onGround) sprint = false;
        double g = slowFall && vy <= 0 ? 0.01 : 0.08;
        vy = (vy - g) * 0.98;
        vx *= f1;
        vz *= f1;
    }

    /** Facing from (x, z) towards (tx, tz), in the game's degrees. */
    public static float yawTo(double fx, double fz, double tx, double tz) {
        return (float) Math.toDegrees(Math.atan2(-(tx - fx), tz - fz));
    }

    /** Runs until the predicate holds or ticks run out; true when it held. */
    public boolean until(int ticks, java.util.function.IntFunction<float[]> control, Predicate<JumpSim> stop) {
        for (int t = 0; t < ticks; t++) {
            float[] c = control.apply(t);
            tick(c[0], c[1], c[2] > 0);
            if (stop.test(this)) return true;
        }
        return false;
    }
}
