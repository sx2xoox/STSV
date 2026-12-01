package dev.stsv.core.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * How an articulated vehicle moves ({@link TrainSpec}: a driven unit and towed units behind it), one tick at a time. Pure
 * (unit-tested against the same small block world as {@link VehiclePhysics}).
 *
 * <ul>
 *   <li><b>The driven unit</b> drives like any vehicle ({@link VehiclePhysics#step}: the driver's keys, gravity, steps,
 *       walls, hazards), its top speed lowered by the ground under the train ({@link #groundFactor}: farmland, mud...,
 *       and water, sticky blocks and rough ground under any unit). It turns about its rear axle
 *       ({@link TrainSpec#rearAxle}, the bicycle model: {@link VehiclePhysics#trainTurn}) with its front wheels' angle as
 *       they turn in, so the hitch behind it does not first swing the trailer (and whoever sits on it) the wrong way.</li>
 *   <li><b>Each towed unit</b> follows the hitch on the unit in front of it like the hand cart follows its puller
 *       ({@link CartPull#target}: it turns about its axle so its tongue points at the hitch, its axle a tongue's length
 *       behind it), with the same moves (gravity, a one-block step up, never into a block, not onto lava or into deep
 *       water). Reversing pushes it back the same way.</li>
 *   <li><b>Jack-knife limit</b>: driving never bends two units to more than {@link TrainSpec#jackknife} degrees: a
 *       towed unit is held at it about its hitch; steering that would bend the train past it next tick is eased in so
 *       it closes on the limit smoothly ({@link #turnScale}: by the angle the train would stand at, so full lock stays
 *       full lock until close to it). Only a block can push a unit further ({@link #OVER}).</li>
 *   <li><b>Backing up</b> past {@link TrainSpec#reverseLimit}: the train stops there with a jolt
 *       ({@link VehiclePhysics.State#jackknifed}) instead of the trailer being dragged sideways at the limit.</li>
 *   <li><b>Pushed aside</b>: a towed unit that meets a block on its way swings about its hitch to the nearest place it
 *       fits ({@link #followOne}): it slides along a post or a wall's corner instead of holding the train.</li>
 *   <li><b>Stuck</b>: when a towed unit cannot get to its hitch even so (a gap too narrow, a ledge too high, lava
 *       ahead), the train goes only as far as it can this tick (half, a quarter of the way: it slows against it) or
 *       stays where it was and stops: no unit ever goes into a block and the train never comes apart.</li>
 * </ul>
 */
public final class TrainPhysics {

    /** A towed unit further than this from where its hitch wants it (blocks) is held back (the train stops). */
    public static final double TOLERANCE = 0.02;

    private TrainPhysics() {}

    /** The ground under the train, for its speed (the real world: {@link WorldGround}). */
    public interface Ground {
        /** The kind of the block at (x, y, z). */
        TrainSpec.Surface surface(int x, int y, int z);

        Ground NONE = (x, y, z) -> TrainSpec.Surface.OTHER;
    }

    // ------------------------------------------------------------------------------------------
    // Geometry
    // ------------------------------------------------------------------------------------------

    /** Where a unit's hitch is in the world: the trailer's hitch point on the unit in front of it. */
    public static double[] hitch(VehiclePhysics.State front, TrainSpec.Trailer trailer) {
        return VehiclePhysics.world(front.x, front.y, front.z, front.yaw, trailer.hitch());
    }

    /** Where a towed unit's (effective) axle is in the world: {x, z}. */
    public static double[] axle(VehiclePhysics.State st, TrainSpec.Trailer tr) {
        double[] f = VehiclePhysics.forward(st.yaw);
        return new double[]{st.x + f[0] * tr.axle(), st.z + f[1] * tr.axle()};
    }

    /** Where a towed unit wants to be (its state's place, {x, z, yaw}) for its hitch at (hx, hz), at most cap degrees off frontYaw. */
    static double[] targetUnit(VehiclePhysics.State st, TrainSpec.Trailer tr, double hx, double hz, float frontYaw, double cap) {
        double[] a = axle(st, tr);
        double[] w = target(a[0], a[1], st.yaw, hx, hz, tr.tongue(), frontYaw, cap);
        return at(tr, hx, hz, (float) w[2]);
    }

    /** A towed unit's place {x, z, yaw} facing yaw with its tongue's end on the hitch (hx, hz). */
    static double[] at(TrainSpec.Trailer tr, double hx, double hz, float yaw) {
        double[] f = VehiclePhysics.forward(yaw);
        return new double[]{hx - f[0] * tr.front(), hz - f[1] * tr.front(), yaw};
    }

    /** How far (degrees) a towed unit would stand from the unit in front if it just followed its hitch (no limit). */
    static float wanted(VehiclePhysics.State front, VehiclePhysics.State st, TrainSpec.Trailer tr) {
        double[] h = hitch(front, tr), a = axle(st, tr);
        return VehicleSeats.signed(front.yaw - (float) CartPull.target(a[0], a[1], st.yaw, h[0], h[2], tr.tongue())[2]);
    }

    /** The angle between two units (degrees, -180 .. 180): + = the front one turned right of the one behind it. */
    public static float angle(VehiclePhysics.State front, VehiclePhysics.State back) {
        return VehicleSeats.signed(front.yaw - back.yaw);
    }

    /**
     * Where a towed unit wants to be for its hitch at (hx, hz): {x, z, yaw}. Facing the hitch from its axle (the trailer's
     * rule, as {@link CartPull#target}), but never at more than cap degrees from the unit in front (frontYaw): then it is
     * turned to the limit about the hitch.
     */
    public static double[] target(double x, double z, float yaw, double hx, double hz, double tongue, float frontYaw, double cap) {
        double[] want = CartPull.target(x, z, yaw, hx, hz, tongue);
        float rel = VehicleSeats.signed(frontYaw - (float) want[2]);
        if (Math.abs(rel) > cap) {
            float y = VehiclePhysics.wrap(frontYaw - (float) (Math.signum(rel) * cap));
            double[] f = VehiclePhysics.forward(y);
            return new double[]{hx - f[0] * tongue, hz - f[1] * tongue, y};
        }
        return want;
    }

    /**
     * The share of the remaining room to the jack-knife limit the angle may close in one tick ({@link #turnScale}): it
     * closes on the limit in smaller and smaller steps, never snapping onto it.
     */
    public static final double CLOSE = 0.35;

    /**
     * How much of a turn the driven unit makes (0 .. 1), by the angle the train would stand at after it: now (angle),
     * after the whole turn (full) and after no turn (none). All of it while that stays within slowFrom of the limit or
     * does not bend the train further; past that the angle may grow by {@link #CLOSE} of the room left to the limit a
     * tick, the turn cut to what fits that (nothing at the limit).
     */
    public static float turnScale(float angle, float full, float none, TrainSpec t) {
        double a = Math.abs(full), n = Math.abs(none);
        if (a <= n + 1e-6 || a <= t.slowFrom() * t.jackknife()) return 1f;
        double room = Math.max(n, Math.abs(angle) + Math.max(0, t.jackknife() - Math.abs(angle)) * CLOSE);
        if (a <= room) return 1f;
        return (float) Math.clamp((room - n) / (a - n), 0, 1);
    }

    /** {@link #turnScale(float, float, float, TrainSpec)} not counting the trailer's own swing this tick: yawDelta is the turn. */
    public static float turnScale(float angle, float yawDelta, TrainSpec t) {
        return turnScale(angle, angle + yawDelta, angle, t);
    }

    /**
     * How much of its turn (degrees, this tick) the driven unit makes: the angle to the first towed unit after the turn
     * and the move, the towed unit following its hitch (ignoring blocks), with and without it ({@link #turnScale}).
     */
    public static float turnScale(VehiclePhysics.State head, VehiclePhysics.State first, VehicleSpec s, float turn) {
        if (turn == 0) return 1f;
        TrainSpec t = s.train();
        TrainSpec.Trailer tr = t.trailers().getFirst();
        float now = angle(head, first);
        // a unit whose facing waits for room (it could not turn against a block) stands further round than its hitch
        // says: that much more on whatever it is about to do
        float lagging = VehicleSeats.signed(now - wanted(head, first, tr));
        return turnScale(now, predict(head, first, tr, t.rearAxle(), turn) + lagging, predict(head, first, tr, t.rearAxle(), 0) + lagging, t);
    }

    /** The angle between the driven unit and the first towed unit after turning by turn about its rear axle and moving a tick. */
    private static float predict(VehiclePhysics.State head, VehiclePhysics.State first, TrainSpec.Trailer tr, double rearAxle, float turn) {
        VehiclePhysics.State h = copy(head);
        float yaw = VehiclePhysics.wrap(h.yaw + turn);
        double[] f0 = VehiclePhysics.forward(h.yaw), f1 = VehiclePhysics.forward(yaw);
        h.x += (f0[0] - f1[0]) * rearAxle + f1[0] * h.speed * VehiclePhysics.DT;
        h.z += (f0[1] - f1[1]) * rearAxle + f1[1] * h.speed * VehiclePhysics.DT;
        h.yaw = yaw;
        return wanted(h, first, tr);
    }

    /** The towed units laid out straight behind the driven one (a new train, or one whose saved layout does not fit). */
    public static List<VehiclePhysics.State> straight(VehiclePhysics.State head, TrainSpec t) {
        List<VehiclePhysics.State> out = new ArrayList<>();
        VehiclePhysics.State front = head;
        for (TrainSpec.Trailer tr : t.trailers()) {
            VehiclePhysics.State st = new VehiclePhysics.State(0, head.y, 0, front.yaw);
            place(st, front, tr);
            st.onGround = head.onGround;
            out.add(st);
            front = st;
        }
        return out;
    }

    /**
     * The angle (degrees) the first towed unit settles at when the driven unit's rear axle runs round a circle of radius
     * r1 (the kinematic steady turn: asin(L / sqrt(r1^2 + c^2)) - atan(c / r1), c the hitch ahead of the rear axle, L the
     * tongue); 180 when it has none (the tongue longer than the hitch's radius: it folds on until its limit). Backing up
     * at full lock can straighten a train only from a smaller angle than this, so a reverse limit belongs below it.
     */
    public static double steadyAngle(TrainSpec t, double r1) {
        TrainSpec.Trailer tr = t.trailers().getFirst();
        double c = tr.hitch().forward() - t.rearAxle(), rk = Math.hypot(r1, c);
        if (tr.tongue() >= rk) return 180;
        return Math.toDegrees(Math.asin(tr.tongue() / rk) - Math.atan(c / r1));
    }

    /** The radius (blocks) the driven unit's rear axle runs round at full lock at low speed (at or below turn-speed). */
    public static double tightest(VehicleSpec s) {
        return s.turnSpeed() / Math.toRadians(s.turnRate());
    }

    /** Puts a towed unit on the line from its hitch along its own yaw (keeps its y), its axle a tongue behind the hitch. */
    public static void place(VehiclePhysics.State st, VehiclePhysics.State front, TrainSpec.Trailer tr) {
        double[] h = hitch(front, tr);
        double[] p = at(tr, h[0], h[2], st.yaw);
        st.x = p[0];
        st.z = p[1];
    }

    /**
     * The towed units of a saved train (their yaws and heights; their places follow from the hitches, so a train always
     * hangs together), or laid out straight when the saved ones do not fit the train any more (null, another count).
     */
    public static List<VehiclePhysics.State> restore(VehiclePhysics.State head, TrainSpec t, List<VehiclePhysics.State> saved) {
        if (saved == null || saved.size() != t.trailers().size()) return straight(head, t);
        List<VehiclePhysics.State> out = new ArrayList<>();
        VehiclePhysics.State front = head;
        for (int i = 0; i < saved.size(); i++) {
            VehiclePhysics.State s = saved.get(i);
            VehiclePhysics.State st = new VehiclePhysics.State(s.x, s.y, s.z, s.yaw);
            st.onGround = true;
            float rel = angle(front, st);
            double most = t.jackknife() + OVER;       // as far as a block may have pushed it (followOne)
            if (Math.abs(rel) > most) st.yaw = VehiclePhysics.wrap(front.yaw - (float) (Math.signum(rel) * most));
            place(st, front, t.trailers().get(i));
            out.add(st);
            front = st;
        }
        return out;
    }

    /** The top speed's share where the train is: the slowest ground under any of its units. */
    public static double groundFactor(VehiclePhysics.State head, VehicleSpec s, List<VehiclePhysics.State> units, Ground g) {
        TrainSpec t = s.train();
        double f = ground(head, s, t, g);
        for (int i = 0; i < units.size(); i++) f = Math.min(f, ground(units.get(i), t.trailers().get(i).unit(), t, g));
        return f;
    }

    /**
     * The top speed's share for what the towed units stand in (the driven unit's own is {@link VehiclePhysics#step}'s):
     * water, sticky blocks, soul sand and rough ground slow a trailer as they slow any vehicle, unless the train is
     * all-terrain (then only water and sticky blocks).
     */
    public static double towedSlowdown(VehicleSpec s, List<VehiclePhysics.State> units, VehiclePhysics.Terrain terrain) {
        double f = 1;
        for (int i = 0; i < units.size(); i++) {
            VehiclePhysics.State u = units.get(i);
            f = Math.min(f, VehiclePhysics.slowdown(u.x, u.y, u.z, u.yaw, s.train().trailers().get(i).unit(), terrain, s.extras().allTerrain()));
        }
        return f;
    }

    private static double ground(VehiclePhysics.State st, VehicleSpec unit, TrainSpec t, Ground g) {
        double f = 1;
        double[] fw = VehiclePhysics.forward(st.yaw);
        int y = VehiclePhysics.floor(st.y - 0.1);
        for (int i = 0; i < unit.squares(); i++) {
            double o = unit.squareOffset(i);
            f = Math.min(f, t.ground(g.surface(VehiclePhysics.floor(st.x + fw[0] * o), y, VehiclePhysics.floor(st.z + fw[1] * o))));
        }
        return f;
    }

    // ------------------------------------------------------------------------------------------
    // One tick
    // ------------------------------------------------------------------------------------------

    /**
     * One tick of the whole train: the driven unit drives (head, its keys), the towed units follow. Returns false when a
     * towed unit held it back: then every unit is where it was before this tick and the train has stopped.
     *
     * @param cap the server's top speed (blocks/s)
     */
    public static boolean step(VehiclePhysics.State head, List<VehiclePhysics.State> units, DriveInput in, VehicleSpec s,
                               VehiclePhysics.Terrain t, Ground g, double cap) {
        return step(head, units, in, s, t, g, cap, 1);
    }

    /** One tick with a road's speed bonus for the driven unit (국도: {@link VehiclePhysics#step(VehiclePhysics.State, DriveInput, VehicleSpec, VehiclePhysics.Terrain, double, float, double, double)}). */
    public static boolean step(VehiclePhysics.State head, List<VehiclePhysics.State> units, DriveInput in, VehicleSpec s,
                               VehiclePhysics.Terrain t, Ground g, double cap, double bonus) {
        return step(head, units, in, s, t, g, cap, bonus, 1, 1);
    }

    /** One tick with the train's feel ({@link VehicleFeel}: its load and the slope) on the driven unit's top speed and acceleration. */
    public static boolean step(VehiclePhysics.State head, List<VehiclePhysics.State> units, DriveInput in, VehicleSpec s,
                               VehiclePhysics.Terrain t, Ground g, double cap, double bonus, double topScale, double accelScale) {
        return step(head, units, in, s, t, g, cap, bonus, topScale, accelScale, 1f);
    }

    /** One tick with the wheel turned only steer (0 .. 1) as much as the keys would (a 기사's analog wheel). */
    public static boolean step(VehiclePhysics.State head, List<VehiclePhysics.State> units, DriveInput in, VehicleSpec s,
                               VehiclePhysics.Terrain t, Ground g, double cap, double bonus, double topScale, double accelScale, float steer) {
        TrainSpec train = s.train();
        List<VehiclePhysics.State> before = new ArrayList<>();
        before.add(copy(head));
        for (VehiclePhysics.State u : units) before.add(copy(u));

        double ground = Math.min(groundFactor(head, s, units, g), towedSlowdown(s, units, t));
        float scale = steer;
        if (!units.isEmpty()) {
            // (the turn is made at the speed it is about to have: from a standstill it still turns)
            VehiclePhysics.State probe = copy(head);
            probe.speed = VehiclePhysics.nextSpeed(head.speed, in.forward(), in.backward(), s, ground, cap, accelScale);
            scale = steer * turnScale(probe, units.getFirst(), s, VehiclePhysics.trainTurn(probe, in, s) * steer);
        }
        VehiclePhysics.step(head, in, s, t, Math.min(s.speed(), cap) * ground, scale, bonus, cap * ground, topScale, accelScale);
        head.jackknifed = false;
        boolean back = reversing(before.getFirst(), head);
        int r = follow(before.getFirst(), head, units, train, t, back);
        if (r == OK) return true;
        double speed = head.speed;
        VehiclePhysics.State full = copy(head);
        if (r == BLOCKED) {
            // a towed unit is against something: go as far as it lets the train (it slows against it, not dead at once)
            for (double part : new double[]{0.5, 0.25}) {
                VehiclePhysics.State h = between(before.getFirst(), full, part);
                if (VehiclePhysics.collides(h.x, h.y, h.z, h.yaw, s, t)) continue;
                for (int i = 0; i < units.size(); i++) set(units.get(i), before.get(i + 1));
                if (follow(before.getFirst(), h, units, train, t, back) == OK) {
                    set(head, h);
                    head.speed = speed * part;
                    if (Math.abs(head.speed) < 0.1) head.speed = 0;
                    return true;
                }
            }
        }
        set(head, before.getFirst());
        head.steer = full.steer;   // the driver still turns the wheel (to back out of it)
        for (int i = 0; i < units.size(); i++) set(units.get(i), before.get(i + 1));
        head.bumped = r == BLOCKED && Math.abs(speed) > 2;
        head.jackknifed = r == JACKKNIFE;
        head.speed = 0;
        return false;
    }

    /** Whether the driven unit went backwards this tick (from was to now, along its facing). */
    private static boolean reversing(VehiclePhysics.State was, VehiclePhysics.State now) {
        double[] f = VehiclePhysics.forward(was.yaw);
        return now.speed < 0 || (now.x - was.x) * f[0] + (now.z - was.z) * f[1] < -1e-6;
    }

    /** The driven unit part of the way from a to b (its place and facing; the rest as at b). */
    private static VehiclePhysics.State between(VehiclePhysics.State a, VehiclePhysics.State b, double part) {
        VehiclePhysics.State h = copy(b);
        h.x = a.x + (b.x - a.x) * part;
        h.y = a.y + (b.y - a.y) * part;
        h.z = a.z + (b.z - a.z) * part;
        h.yaw = VehiclePhysics.wrap(a.yaw + (float) (VehicleSeats.signed(b.yaw - a.yaw) * part));
        h.roll = a.roll + (b.roll - a.roll) * part;
        return h;
    }

    /** {@link #follow} results. */
    static final int OK = 0, BLOCKED = 1, JACKKNIFE = 2;

    /**
     * Every towed unit follows its hitch (front to back), was: the driven unit before it moved this tick. false = one
     * could not get there: every towed unit is where it was (the caller undoes the driven one).
     */
    public static boolean follow(VehiclePhysics.State was, VehiclePhysics.State head, List<VehiclePhysics.State> units, TrainSpec t,
                                 VehiclePhysics.Terrain terrain) {
        return follow(was, head, units, t, terrain, false) == OK;
    }

    /**
     * {@link #follow}: {@link #OK}, {@link #BLOCKED} (a unit cannot get to its hitch) or, backing up (reversing),
     * {@link #JACKKNIFE}: a unit would be pushed past {@link TrainSpec#reverseLimit} (further than it already was).
     */
    static int follow(VehiclePhysics.State was, VehiclePhysics.State head, List<VehiclePhysics.State> units, TrainSpec t,
                      VehiclePhysics.Terrain terrain, boolean reversing) {
        // the hitch did not move and every unit stands: nothing to follow (a train standing with its driver in it)
        if (was.x == head.x && was.y == head.y && was.z == head.z && was.yaw == head.yaw && resting(units, t, terrain)) {
            for (VehiclePhysics.State u : units) u.speed = 0;
            return OK;
        }
        // how far each unit was folded before this tick (by where it stood: its facing may have been waiting for room)
        double[] folded = new double[units.size()];
        boolean over = false;
        VehiclePhysics.State front = was;
        for (int i = 0; i < units.size(); i++) {
            VehiclePhysics.State u = units.get(i);
            folded[i] = Math.abs(wanted(front, u, t.trailers().get(i)));
            over |= folded[i] > t.jackknife() + 1e-3;
            front = copy(u);
        }
        int r = follow(head, units, t, terrain, folded, true, reversing);
        if (r != BLOCKED) return r;
        // a unit coming back to the limit swings the hitch of the one behind it, which may have no room for that: then
        // no unit comes back this tick
        return over ? follow(head, units, t, terrain, folded, false, reversing) : r;
    }

    /** Every towed unit on the ground, not falling, and something under it. */
    private static boolean resting(List<VehiclePhysics.State> units, TrainSpec t, VehiclePhysics.Terrain terrain) {
        for (int i = 0; i < units.size(); i++) {
            VehiclePhysics.State u = units.get(i);
            if (!u.onGround || u.vy < -VehiclePhysics.GRAVITY - 1e-9 || u.vy > 0) return false;
            if (!VehiclePhysics.supported(u, t.trailers().get(i).unit(), terrain)) return false;
        }
        return true;
    }

    /** Front to back; when a unit fails, all are put back where they were. */
    private static int follow(VehiclePhysics.State head, List<VehiclePhysics.State> units, TrainSpec t, VehiclePhysics.Terrain terrain,
                              double[] folded, boolean ease, boolean reversing) {
        List<VehiclePhysics.State> before = new ArrayList<>();
        for (VehiclePhysics.State u : units) before.add(copy(u));
        VehiclePhysics.State front = head;
        int r = OK;
        for (int i = 0; i < units.size(); i++) {
            TrainSpec.Trailer tr = t.trailers().get(i);
            VehiclePhysics.State u = units.get(i);
            if (reversing) {
                // backing up folds a train further on its own: at the limit it stops rather than drag the unit sideways
                double want = Math.abs(wanted(front, u, tr));
                if (want > t.reverseLimit() + 1e-3 && want > folded[i] + 1e-4) {
                    r = JACKKNIFE;
                    break;
                }
            }
            double cap = reversing ? Math.max(t.reverseLimit(), Math.min(folded[i], t.jackknife())) : t.jackknife();
            if (!followOne(front, u, tr, cap, terrain, folded[i], ease)) {
                r = BLOCKED;
                break;
            }
            front = u;
        }
        if (r != OK) for (int k = 0; k < units.size(); k++) set(units.get(k), before.get(k));
        return r;
    }

    /**
     * One towed unit after the unit in front of it moved: it goes where its hitch wants it ({@link #target}). When a
     * block is in the way there, the block pushes it aside: it swings about its hitch, a little at a time
     * ({@link #DEFLECT_STEP} degrees, to either side, the nearest first, at most {@link #DEFLECT_MAX} a tick - only when
     * nothing else gets it past, up to {@link #DEFLECT_HARD} - and never more than {@link #OVER} past the jack-knife
     * limit), to the nearest place it fits. So a trailer that brushes a post or a wall's corner
     * slides along it instead of holding the train, and a train that was held can always back out. false = no place
     * within that swing (a gap too narrow for it, a wall straight ahead): the caller undoes the tick.
     */
    static boolean followOne(VehiclePhysics.State front, VehiclePhysics.State st, TrainSpec.Trailer tr, double cap, VehiclePhysics.Terrain t,
                             double folded, boolean ease) {
        st.bumped = false;
        double[] h = hitch(front, tr);
        // held at the limit. A unit a block had pushed past it (folded: how far it was folded before this tick) is not
        // thrown back: it comes back EASE degrees a tick (ease), or stays as far out as it was
        double held = Math.max(cap, Math.min(folded, cap + OVER) - (ease ? EASE : 0));
        if (reach(st, tr, targetUnit(st, tr, h[0], h[2], front.yaw, held), t)) return true;
        // a block keeps it from the limit: just as its hitch pulls it, then swung aside from there
        double[] want = targetUnit(st, tr, h[0], h[2], front.yaw, cap + OVER);
        if (reach(st, tr, want, t)) return true;
        if (deflect(st, tr, front, h, want, cap, t, DEFLECT_STEP, DEFLECT_MAX)) return true;
        // squeezed between blocks, where it cannot swing at all: it goes where its hitch wants it facing as it does
        // (its way out of a gap it got into; it turns to its hitch again as soon as there is room)
        VehiclePhysics.State a = copy(st);
        if (reach(a, tr, want, t, 3)) {
            set(st, a);
            return true;
        }
        // not even that (its facing would lag too far): a harder push aside, rather than the train wedged for good
        return deflect(st, tr, front, h, want, cap, t, DEFLECT_MAX + DEFLECT_STEP, DEFLECT_HARD);
    }

    /** Swung aside from want about the hitch h by from .. to degrees (the nearest first) to the first place it fits. */
    private static boolean deflect(VehiclePhysics.State st, TrainSpec.Trailer tr, VehiclePhysics.State front, double[] h, double[] want, double cap,
                                   VehiclePhysics.Terrain t, float from, float to) {
        for (float d = from; d <= to + 1e-3; d += DEFLECT_STEP) {
            for (int side = -1; side <= 1; side += 2) {
                float yaw = VehiclePhysics.wrap((float) want[2] + side * d);
                if (Math.abs(VehicleSeats.signed(front.yaw - yaw)) > cap + OVER) continue;
                if (reach(st, tr, at(tr, h[0], h[2], yaw), t)) return true;
            }
        }
        return false;
    }

    /**
     * Degrees a towed unit swings about its hitch at a time, and at most in a tick, to get past a block (the nearest
     * first: a light brush swings it a little; more than a few degrees a tick read as a jump).
     */
    public static final float DEFLECT_STEP = 0.5f, DEFLECT_MAX = 3f;
    /** The most a towed unit is swung aside in a tick when nothing gentler gets it past (else the train would wedge). */
    public static final float DEFLECT_HARD = 12f;

    /**
     * Degrees past the jack-knife limit a block may push a towed unit (a train folded to its limit against a post
     * could move neither way: backing up, the post now folds it a little further, as it would a real one), and the
     * degrees a tick it comes back to the limit when it is free again.
     */
    public static final float OVER = 15f, EASE = 1.5f;

    /**
     * Brings a towed unit to a place {x, z, yaw}: turning where it stands and then moving, or (when the turn would push
     * it into a block there) moving first and turning at the end. With gravity, steps and walls as any vehicle; not onto
     * lava or into deep water. false = it cannot get there this tick: then it is left as it was.
     */
    private static boolean reach(VehiclePhysics.State st, TrainSpec.Trailer tr, double[] want, VehiclePhysics.Terrain t) {
        for (int how = 0; how < 3; how++) {
            VehiclePhysics.State a = copy(st);
            if (reach(a, tr, want, t, how)) {
                set(st, a);
                return true;
            }
        }
        return false;
    }

    /**
     * A towed unit standing against a block may leave a turn this small (degrees) for a later tick, and one squeezed
     * between blocks a turn up to TURN_LAG_MAX ({@link #reach}).
     */
    public static final float TURN_LAG = 0.5f, TURN_LAG_MAX = 45f;

    /**
     * how: 0 = turn, then move; 1 = move, then turn; 2 = move and leave the turn for later, when it is at most
     * {@link #TURN_LAG} (a unit touching a block cannot swing the least bit towards it, but once it has moved off it
     * can: its place always follows its hitch, only its facing waits); 3 = the same up to {@link #TURN_LAG_MAX}.
     */
    private static boolean reach(VehiclePhysics.State st, TrainSpec.Trailer tr, double[] want, VehiclePhysics.Terrain t, int how) {
        boolean turnFirst = how == 0;
        VehicleSpec u = tr.unit();
        float yaw = VehiclePhysics.wrap((float) want[2]);
        boolean turns = Math.abs(VehicleSeats.signed(yaw - st.yaw)) > 1e-4;
        if (how >= 2) {
            if (!turns || Math.abs(VehicleSeats.signed(yaw - st.yaw)) > (how == 2 ? TURN_LAG : TURN_LAG_MAX)) return false;
            turns = false;
        }
        // a unit that is in a block already (a block set into it, a train saved that way) may turn and move as its
        // hitch says: that is its way out
        boolean inside = VehiclePhysics.collides(st.x, st.y, st.z, st.yaw, u, t);
        if (turns && turnFirst) {
            if (!inside && VehiclePhysics.collides(st.x, st.y, st.z, yaw, u, t)) return false;   // the turn would push it into a block
            st.yaw = yaw;
        }
        double dx = want[0] - st.x, dz = want[1] - st.z;
        if (Math.hypot(dx, dz) < CartPull.DEAD) dx = dz = 0;

        st.vy = st.onGround ? -VehiclePhysics.GRAVITY : Math.max(-VehiclePhysics.MAX_FALL, (st.vy - VehiclePhysics.GRAVITY) * VehiclePhysics.DRAG);
        List<double[]> sq = VehiclePhysics.footprint(st.x, st.y, st.z, st.yaw, u);
        double[] m = VehiclePhysics.move(sq, dx, st.vy, dz, VehiclePhysics.canStep(st), u.stepHeight(), t);
        if ((m[0] != 0 || m[2] != 0) && VehiclePhysics.hazard(st.x + m[0], st.y + m[1], st.z + m[2], st.yaw, u, t)
                && !VehiclePhysics.hazard(st.x, st.y, st.z, st.yaw, u, t)) return false;   // not onto lava or into deep water
        VehiclePhysics.land(st, sq, m, t);
        st.x += m[0];
        st.y += m[1];
        st.z += m[2];
        if (turns && !turnFirst) {
            if (!inside && VehiclePhysics.collides(st.x, st.y, st.z, yaw, u, t)) return false;   // no room to turn there either
            st.yaw = yaw;
        }
        double[] f = VehiclePhysics.forward(st.yaw);
        double along = m[0] * f[0] + m[2] * f[1];
        st.speed = Math.abs(along) < 1e-6 && Math.hypot(m[0], m[2]) < 1e-6 ? 0 : along / VehiclePhysics.DT;
        st.roll = (st.roll + along / Math.max(0.05, u.wheelRadius())) % (Math.PI * 4);
        return Math.hypot(want[0] - st.x, want[1] - st.z) <= TOLERANCE;
    }

    /** Whether every towed unit stands on something (a parked train checks now and then: the ground may be gone). */
    public static boolean supported(List<VehiclePhysics.State> units, TrainSpec t, VehiclePhysics.Terrain terrain) {
        for (int i = 0; i < units.size(); i++) if (!VehiclePhysics.supported(units.get(i), t.trailers().get(i).unit(), terrain)) return false;
        return true;
    }

    /**
     * Whether a new train fits here: its towed units laid out straight behind the driven one (each set down on the ground
     * under it), none in a block or over lava / deep water. The units are settled onto the ground on the way.
     */
    public static boolean fits(List<VehiclePhysics.State> units, TrainSpec t, VehiclePhysics.Terrain terrain) {
        for (int i = 0; i < units.size(); i++) {
            VehiclePhysics.State st = units.get(i);
            VehicleSpec u = t.trailers().get(i).unit();
            st.y += VehiclePhysics.collide(VehiclePhysics.footprint(st.x, st.y + 1, st.z, st.yaw, u), 0, -2.5, 0, terrain)[1] + 1;
            if (VehiclePhysics.collides(st.x, st.y, st.z, st.yaw, u, terrain) || VehiclePhysics.hazard(st.x, st.y, st.z, st.yaw, u, terrain)) return false;
        }
        return true;
    }

    /** The collision squares of a towed unit (land checks when placing). */
    public static List<double[]> footprint(VehiclePhysics.State st, TrainSpec.Trailer tr) {
        return VehiclePhysics.footprint(st.x, st.y, st.z, st.yaw, tr.unit());
    }

    static VehiclePhysics.State copy(VehiclePhysics.State s) {
        VehiclePhysics.State c = new VehiclePhysics.State(s.x, s.y, s.z, s.yaw);
        set(c, s);
        return c;
    }

    static void set(VehiclePhysics.State to, VehiclePhysics.State from) {
        to.x = from.x;
        to.y = from.y;
        to.z = from.z;
        to.yaw = from.yaw;
        to.speed = from.speed;
        to.vy = from.vy;
        to.onGround = from.onGround;
        to.steer = from.steer;
        to.roll = from.roll;
        to.slip = from.slip;
        to.bumped = from.bumped;
        to.air = from.air;
    }
}
