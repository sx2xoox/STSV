package dev.stsv.core.minigame.bowling;

import java.util.ArrayList;
import java.util.List;

/**
 * A lane's physics, seen from above (x, z in blocks as {@link Lane}, seconds): the ball and the ten pins as discs. Pure
 * Java and deterministic (the same ball at the same pins always ends the same), so the bot can try balls on a copy,
 * the aim line can be drawn from it, and the tests can check it.
 *
 * <ul>
 *   <li><b>Time</b>: one game tick (1/20 s) is {@link #SUBSTEPS} fixed sub-steps, as 장기알까기's board.</li>
 *   <li><b>The ball</b> rolls with a little friction. Its spin pulls it sideways, more and more over the last third of
 *   the way to the head pin (the hook), and much less once it has met a pin. When its middle crosses the lane's edge it
 *   drops into the gutter: it rolls on to the pit there and touches nothing.</li>
 *   <li><b>The pins</b> stand until something gives one more than {@link #TOPPLE} of speed at once: then it is down, a
 *   longer disc ({@link Lane#PIN_DOWN_R}) that slides and knocks others. A lighter push only moves a standing pin a
 *   little; it stays up where it stops. A pin whose middle leaves the deck (the sides, the back) is gone.</li>
 *   <li><b>Collisions</b>: an impulse along the line of the two middles by their masses (the ball is much heavier),
 *   {@link #RESTITUTION} of the closing speed coming back.</li>
 * </ul>
 */
public final class Physics {

    public static final int TICKS_PER_SECOND = 20;
    public static final int SUBSTEPS = 8;
    public static final double DT = 1.0 / TICKS_PER_SECOND / SUBSTEPS;
    public static final double BALL_M = 1.0, PIN_M = 0.22;
    /** slowing (blocks/s²): the rolling ball, a pin sliding on its side, a standing pin pushed along */
    public static final double BALL_FRICTION = 0.5, PIN_FRICTION = 5.0, STAND_FRICTION = 12.0;
    public static final double RESTITUTION = 0.6;
    /** the change of speed at once (blocks/s) that knocks a standing pin over */
    public static final double TOPPLE = 1.2;
    /** the sideways pull at its strongest of a ball whose hook is 1 (blocks/s²; a throw's hook multiplies it), and what is left of it after the first pin */
    public static final double HOOK = 5.0, HOOK_AFTER = 0.25;
    /** the ball's speed the hook is measured at: a faster ball is pulled harder, so its path bends only a little less than a slow one's */
    public static final double HOOK_SPEED = 12.5;
    /** where the hook starts to pull: the last third of the way to the head pin */
    public static final double HOOK_FROM = Lane.HEAD_Z * 2 / 3;
    static final int ITERATIONS = 4;
    static final double STOP = 0.05;
    /** the longest a ball may take (ticks): 6 seconds */
    public static final int MAX_TICKS = 6 * TICKS_PER_SECOND;
    /** the ball's id among the bodies (the pins are 0..9) */
    public static final int BALL = Lane.PINS;

    /** One disc: a pin (id 0..9) or the ball. */
    public static final class Body {
        public final int id;
        public double x, z, vx, vz, r;
        public final double m;
        /** still in play: a pin on the deck, the ball on its way */
        public boolean on;
        /** a pin knocked over */
        public boolean down;

        Body(int id, double m) {
            this.id = id;
            this.m = m;
        }

        void set(Body o) {
            x = o.x;
            z = o.z;
            vx = o.vx;
            vz = o.vz;
            r = o.r;
            on = o.on;
            down = o.down;
        }

        public double speed() {
            return Math.hypot(vx, vz);
        }

        public boolean moving() {
            return vx != 0 || vz != 0;
        }
    }

    /** Two discs met this tick (a = the lower id; the ball is {@link #BALL}), with this impulse, here. */
    public record Hit(int a, int b, double impulse, double x, double z) {}

    /** What one tick did: the hits, the pins that went down, the pins that left the deck, and whether the ball dropped into the gutter. */
    public record Step(List<Hit> hits, List<Integer> toppled, List<Integer> off, boolean gutter) {}

    private final Body[] pins = new Body[Lane.PINS];
    private final Body ball = new Body(BALL, BALL_M);
    private double spin;
    private boolean inGutter, touched, rolling;
    private int ticks;

    public Physics() {
        for (int i = 0; i < pins.length; i++) pins[i] = new Body(i, PIN_M);
        rack();
    }

    /** A copy to try balls on. */
    public Physics copy() {
        Physics p = new Physics();
        for (int i = 0; i < pins.length; i++) p.pins[i].set(pins[i]);
        p.ball.set(ball);
        p.spin = spin;
        p.inGutter = inGutter;
        p.touched = touched;
        p.rolling = rolling;
        p.ticks = ticks;
        return p;
    }

    /** All ten pins set on their spots. */
    public void rack() {
        for (int i = 0; i < pins.length; i++) {
            Body b = pins[i];
            b.x = Lane.pinX(i);
            b.z = Lane.pinZ(i);
            b.vx = b.vz = 0;
            b.r = Lane.PIN_R;
            b.on = true;
            b.down = false;
        }
        ball.on = false;
        ball.vx = ball.vz = 0;
        rolling = false;
    }

    /** After a ball: the fallen pins are swept away, the standing ones stay where they stopped. */
    public void sweep() {
        for (Body b : pins) {
            if (b.down) b.on = false;
            b.vx = b.vz = 0;
        }
        ball.on = false;
        ball.vx = ball.vz = 0;
        rolling = false;
    }

    public Body pin(int i) {
        return pins[i];
    }

    public Body ball() {
        return ball;
    }

    /** Is this pin still up on the deck? */
    public boolean up(int i) {
        return pins[i].on && !pins[i].down;
    }

    public int standing() {
        int n = 0;
        for (int i = 0; i < pins.length; i++) if (up(i)) n++;
        return n;
    }

    /** The ball is in the gutter. */
    public boolean gutter() {
        return inGutter;
    }

    /** The ball went by without ever touching a pin. */
    public boolean missed() {
        return !touched;
    }

    public int ticks() {
        return ticks;
    }

    /** The ball leaves the hand. */
    public void release(Throw t) {
        Throw l = t.legal();
        ball.x = l.x();
        ball.z = Lane.RELEASE_Z;
        ball.vx = Math.sin(l.angle()) * l.speed();
        ball.vz = Math.cos(l.angle()) * l.speed();
        ball.r = Lane.BALL_R;
        ball.on = true;
        ball.down = false;
        spin = l.hook();
        inGutter = false;
        touched = false;
        rolling = true;
        ticks = 0;
    }

    /** One game tick. */
    public Step tick() {
        List<Hit> hits = new ArrayList<>();
        List<Integer> toppled = new ArrayList<>(), off = new ArrayList<>();
        boolean was = inGutter;
        for (int s = 0; s < SUBSTEPS; s++) step(hits, toppled, off);
        ticks++;
        if (ticks >= MAX_TICKS) halt();
        return new Step(hits, toppled, off, inGutter && !was);
    }

    /** Everything stops where it is (the roll took too long). */
    public void halt() {
        for (Body b : pins) b.vx = b.vz = 0;
        ball.vx = ball.vz = 0;
        ball.on = false;
    }

    /** Nothing moves any more: the ball is gone (or still) and every pin is at rest. */
    public boolean stopped() {
        if (ball.on && ball.moving()) return false;
        for (Body b : pins) if (b.on && b.moving()) return false;
        return true;
    }

    /** Runs the ball to the end; returns how many pins it took. */
    public int run() {
        int before = standing();
        while (!stopped()) tick();
        return before - standing();
    }

    /** Throws this ball and runs it to the end; returns how many pins it took. */
    public int play(Throw t) {
        release(t);
        return run();
    }

    /** How strongly the hook pulls at z (0..1). */
    static double hook(double z) {
        return Math.clamp((z - HOOK_FROM) / (Lane.HEAD_Z - HOOK_FROM), 0, 1);
    }

    private void step(List<Hit> hits, List<Integer> toppled, List<Integer> off) {
        // the ball: the hook, a little friction
        if (ball.on) {
            if (inGutter) {
                ball.vx = 0;
                slow(ball, BALL_FRICTION * 3);
                // a ball that crept into the gutter still reaches the pit
                if (ball.vz < 2) ball.vz = 2;
                ball.z += ball.vz * DT;
            } else roll(ball, touched ? spin * HOOK_AFTER : spin);
        }
        for (Body b : pins) {
            if (!b.on || !b.moving()) continue;
            slow(b, b.down ? PIN_FRICTION : STAND_FRICTION);
            b.x += b.vx * DT;
            b.z += b.vz * DT;
        }
        for (int it = 0; it < ITERATIONS; it++) {
            boolean any = false;
            if (ball.on && !inGutter) for (Body p : pins) if (p.on) any |= collide(p, ball, hits, toppled);
            for (int i = 0; i < pins.length; i++) {
                if (!pins[i].on) continue;
                for (int j = i + 1; j < pins.length; j++) if (pins[j].on) any |= collide(pins[i], pins[j], hits, toppled);
            }
            if (!any) break;
        }
        // off the deck, into the gutter, into the pit
        for (Body b : pins) {
            if (b.on && (b.x < 0 || b.x > Lane.WIDTH || b.z > Lane.LENGTH)) {
                b.on = false;
                b.down = true;
                b.vx = b.vz = 0;
                off.add(b.id);
            }
        }
        if (ball.on) {
            if (!inGutter && ball.z < Lane.LENGTH && (ball.x < 0 || ball.x > Lane.WIDTH)) {
                inGutter = true;
                ball.x = ball.x < 0 ? -0.5 : Lane.WIDTH + 0.5;
                ball.vz = Math.max(ball.vz, 2);
                ball.vx = 0;
            }
            if (ball.z > Lane.LENGTH + 0.8 || ball.z < -1) {
                ball.on = false;
                ball.vx = ball.vz = 0;
            } else if (!ball.moving()) ball.on = false;
        }
    }

    /** One sub-step of the ball rolling free on the lane: the hook's pull, the friction, the move. */
    private static void roll(Body ball, double hook) {
        if (hook != 0) ball.vx += hook * HOOK * hook(ball.z) * Math.min(1.5, ball.vz / HOOK_SPEED) * DT;
        slow(ball, BALL_FRICTION);
        ball.x += ball.vx * DT;
        ball.z += ball.vz * DT;
    }

    /**
     * Where across the lane this ball is when it passes each of these distances down the lane (zs rising), were the lane
     * empty and without edges: the very path the ball takes until it meets a pin or a gutter. For fitting a drawn line.
     */
    public static double[] trace(Throw t, double[] zs) {
        Body b = new Body(BALL, BALL_M);
        b.x = t.x();
        b.z = Lane.RELEASE_Z;
        b.vx = Math.sin(t.angle()) * t.speed();
        b.vz = Math.cos(t.angle()) * t.speed();
        double[] out = new double[zs.length];
        int k = 0;
        while (k < zs.length && zs[k] <= b.z) out[k++] = b.x;
        double px = b.x, pz = b.z;
        for (int step = 0; k < zs.length && step < MAX_TICKS * SUBSTEPS; step++) {
            roll(b, t.hook());
            if (b.vz <= 0) break;
            while (k < zs.length && zs[k] <= b.z) {
                out[k] = px + (b.x - px) * (zs[k] - pz) / (b.z - pz);
                k++;
            }
            px = b.x;
            pz = b.z;
        }
        while (k < zs.length) out[k++] = b.x;
        return out;
    }

    private static void slow(Body b, double friction) {
        double v = Math.sqrt(b.vx * b.vx + b.vz * b.vz);
        if (v <= STOP) {
            b.vx = b.vz = 0;
            return;
        }
        double k = Math.max(0, v - friction * DT) / v;
        b.vx *= k;
        b.vz *= k;
    }

    /** Two discs: pushed apart if they overlap, an impulse if they close in. a is a pin; b a pin or the ball. */
    private boolean collide(Body a, Body b, List<Hit> hits, List<Integer> toppled) {
        double dx = b.x - a.x, dz = b.z - a.z, min = a.r + b.r;
        double d2 = dx * dx + dz * dz;
        if (d2 >= min * min) return false;
        double d = Math.sqrt(d2), nx, nz;
        if (d < 1e-9) {
            nx = 0;
            nz = -1;
        } else {
            nx = dx / d;
            nz = dz / d;
        }
        double ia = 1 / a.m, ib = 1 / b.m;
        double push = (min - d) / (ia + ib);
        a.x -= nx * push * ia;
        a.z -= nz * push * ia;
        b.x += nx * push * ib;
        b.z += nz * push * ib;
        double vn = (b.vx - a.vx) * nx + (b.vz - a.vz) * nz;
        if (vn >= 0) return true;
        double j = -(1 + RESTITUTION) * vn / (ia + ib);
        a.vx -= nx * j * ia;
        a.vz -= nz * j * ia;
        b.vx += nx * j * ib;
        b.vz += nz * j * ib;
        if (b == ball) touched = true;
        topple(a, j, toppled);
        if (b != ball) topple(b, j, toppled);
        hits.add(new Hit(a.id, b.id, j, a.x + nx * a.r, a.z + nz * a.r));
        return true;
    }

    private static void topple(Body pin, double impulse, List<Integer> toppled) {
        if (pin.down || impulse / pin.m < TOPPLE) return;
        pin.down = true;
        pin.r = Lane.PIN_DOWN_R;
        toppled.add(pin.id);
    }

    /**
     * The way this ball would go, a point a tick ({x, z}), up to the first pin it meets, the gutter or the pit: for the
     * aim line. Nothing here changes.
     */
    public List<double[]> path(Throw t) {
        Physics p = copy();
        p.release(t);
        List<double[]> out = new ArrayList<>();
        out.add(new double[]{p.ball.x, p.ball.z});
        List<Hit> hits = new ArrayList<>();
        List<Integer> none = new ArrayList<>();
        for (int k = 0; k < MAX_TICKS; k++) {
            boolean end = false;
            for (int s = 0; s < SUBSTEPS && !end; s++) {
                p.step(hits, none, none);
                end = !hits.isEmpty() || p.inGutter || !p.ball.on;
            }
            if (p.ball.on || p.inGutter) out.add(new double[]{p.inGutter ? Math.clamp(p.ball.x, 0, Lane.WIDTH) : p.ball.x, Math.min(p.ball.z, Lane.LENGTH)});
            if (end) break;
        }
        return out;
    }
}
