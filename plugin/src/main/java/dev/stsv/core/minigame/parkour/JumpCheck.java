package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The jump checker: walks a course's route stand by stand with {@link JumpSim} and tells whether every move can be
 * made, how forgiving it is and how long it takes. A move is tried from many places on the stand it starts from (the
 * far side for the longest run-up, the near edge for a standing jump), at a few angles either side of straight,
 * walking off and jumping at the last ticks before the edge; in the air the body steers at the next via point, then at
 * the landing (the nearest point of the stand, a little inside its edge), like a player looking where they land. It
 * counts as landed only on the stand it aims at, and only when braking after it keeps the body there (ice). Gadgets:
 * vanishing blocks stand (they are there until stepped on), gates are open, a moving platform is tried at both ends
 * of its path, a launch pad throws, a portal is checked to put the runner on the next stand. Pure.
 */
public final class JumpCheck {

    /**
     * One move checked: whether it can be made, the share of tries that made it (0..1: how forgiving), the ticks of
     * the fastest (from leaving the stand to landing) and the walk to its take-off, why it failed.
     */
    public record Result(int index, Course.Step step, boolean ok, double leniency, int airTicks, double walk, String why) {
        @Override
        public String toString() {
            return "#" + index + " " + step.from().name() + " -> " + step.to().name() + (ok ? String.format(" ok %.2f %dt", leniency, airTicks)
                    : " FAIL " + why);
        }
    }

    private static final double[] YAWS = {0, -9, 9, -22, 22};
    private static final int[] EDGE = {-1, 0, 1, 2, 4};

    private JumpCheck() {}

    /** Every move of the course's route, in order. */
    public static List<Result> check(Course c) {
        Map<Cell, String> over = new HashMap<>();
        for (Gadget g : c.gadgets()) {
            if (g instanceof Gadget.Vanish v) for (Cell x : v.blocks()) over.put(x, v.block());
        }
        List<Result> out = new ArrayList<>();
        int i = 0;
        for (Course.Step s : c.route()) out.add(step(c, over, s, i++));
        return out;
    }

    /** A rough time for a good run: the fastest air time of every move plus the walks between, in seconds. */
    public static double par(List<Result> rs) {
        double ticks = 0;
        for (Result r : rs) ticks += r.airTicks() + r.walk() / 0.27;
        return ticks / 20.0;
    }

    private static JumpSim.Terrain terrain(Course c, Map<Cell, String> over, Map<Cell, String> extra) {
        Blocks b = c.blocks();
        Map<Long, String> o = new HashMap<>();
        for (Map.Entry<Cell, String> e : over.entrySet()) o.put(Blocks.key(e.getKey().x(), e.getKey().y(), e.getKey().z()), e.getValue());
        if (extra != null) for (Map.Entry<Cell, String> e : extra.entrySet()) o.put(Blocks.key(e.getKey().x(), e.getKey().y(), e.getKey().z()), e.getValue());
        return (x, y, z) -> {
            if (!o.isEmpty()) {
                String v = o.get(Blocks.key(x, y, z));
                if (v != null) return v;
            }
            return b.get(x, y, z);
        };
    }

    static Result step(Course c, Map<Cell, String> over, Course.Step s, int index) {
        Gadget g = s.gadget() == null ? null : c.gadget(s.gadget());
        if (s.gadget() != null && g == null) return new Result(index, s, false, 0, 0, 0, "no gadget " + s.gadget());
        if (g instanceof Gadget.Mover m) {
            List<Cell> pos = m.positions();
            Cell a = pos.getFirst(), b = pos.getLast();
            double[] ca = centre(s.from()), cb = centre(s.to());
            if (dist2(a, ca) > dist2(b, ca)) {
                Cell t = a;
                a = b;
                b = t;
            }
            Map<Cell, String> ea = new HashMap<>(), eb = new HashMap<>();
            for (Cell x : m.blocksAt(a)) ea.put(x, m.block());
            for (Cell x : m.blocksAt(b)) eb.put(x, m.block());
            Course.Stand pa = new Course.Stand(m.id() + "@a", m.blocksAt(a)), pb = new Course.Stand(m.id() + "@b", m.blocksAt(b));
            Result r1 = jump(c, terrain(c, over, ea), new Course.Step(s.from(), pa, s.via(), null), index);
            Result r2 = jump(c, terrain(c, over, eb), new Course.Step(pb, s.to(), List.of(), null), index);
            boolean ok = r1.ok() && r2.ok();
            int ride = m.stepTicks() * Math.max(0, pos.size() - 1);
            return new Result(index, s, ok, Math.min(r1.leniency(), r2.leniency()), r1.airTicks() + r2.airTicks() + ride, r1.walk() + r2.walk(),
                    ok ? null : "ferry: " + (r1.ok() ? "" : "on (" + r1.why() + ") ") + (r2.ok() ? "" : "off (" + r2.why() + ")"));
        }
        if (g instanceof Gadget.Portal p) {
            Cell under = new Cell((int) Math.floor(p.target().x()), (int) Math.floor(p.target().y() - 0.01), (int) Math.floor(p.target().z()));
            boolean onTo = s.to().cells().contains(under);
            boolean near = false;
            for (Cell x : s.from().cells()) {
                double top = x.y() + BlockShape.of(terrain(c, over, null).at(x.x(), x.y(), x.z())).top();
                if (p.trigger().touches(Math.clamp(x.x() + 0.5, p.trigger().x1() - 0.29, p.trigger().x2() + 0.29), top,
                        Math.clamp(x.z() + 0.5, p.trigger().z1() - 0.29, p.trigger().z2() + 0.29))
                        && Math.abs(x.x() + 0.5 - p.trigger().cx()) < 3 && Math.abs(x.z() + 0.5 - p.trigger().cz()) < 3) near = true;
            }
            return new Result(index, s, onTo && near, onTo && near ? 1 : 0, 10, 1, !onTo ? "portal lands off the next stand" : !near ? "portal out of reach" : null);
        }
        if (g instanceof Gadget.Launch l) return launch(c, terrain(c, over, null), s, l, index);
        return jump(c, terrain(c, over, null), s, index);
    }

    private static double dist2(Cell a, double[] c) {
        double dx = a.x() + 0.5 - c[0], dz = a.z() + 0.5 - c[1];
        return dx * dx + dz * dz;
    }

    private static double[] centre(Course.Stand s) {
        double x = 0, z = 0;
        for (Cell c : s.cells()) {
            x += c.x() + 0.5;
            z += c.z() + 0.5;
        }
        return new double[]{x / s.cells().size(), z / s.cells().size()};
    }

    /** The start cells tried: all of a small stand, else the farthest from the target, the nearest and some between. */
    private static List<Cell> starts(Course.Stand from, double[] aim) {
        List<Cell> cells = new ArrayList<>(from.cells());
        cells.sort((a, b) -> Double.compare(dist2(b, aim), dist2(a, aim)));
        if (cells.size() <= 10) return cells;
        List<Cell> out = new ArrayList<>();
        for (int k = 0; k < 10; k++) out.add(cells.get((int) Math.round(k * (cells.size() - 1) / 9.0)));
        return out;
    }

    private static double top(JumpSim.Terrain t, Cell c) {
        return c.y() + BlockShape.of(t.at(c.x(), c.y(), c.z())).top();
    }

    /** The point to aim at: the nearest point of the stand's tops, kept `inset` inside their edges. */
    private static double[] aimAt(JumpSim.Terrain t, Course.Stand to, double x, double z) {
        double best = Double.MAX_VALUE;
        double[] out = null;
        for (Cell c : to.cells()) {
            double inset = 0.38;
            double ax = Math.clamp(x, c.x() + inset, c.x() + 1 - inset), az = Math.clamp(z, c.z() + inset, c.z() + 1 - inset);
            double d = (ax - x) * (ax - x) + (az - z) * (az - z);
            if (d < best) {
                best = d;
                out = new double[]{ax, top(t, c), az};
            }
        }
        return out;
    }

    private record Attempt(boolean ok, int air, double walk, String why, int leftAt) {}

    static Result jump(Course c, JumpSim.Terrain t, Course.Step s, int index) {
        Set<Cell> from = new HashSet<>(s.from().cells()), to = new HashSet<>(s.to().cells());
        double[] tc = centre(s.to());
        int tries = 0, wins = 0, bestAir = Integer.MAX_VALUE;
        double bestWalk = 0;
        String why = "no try";
        for (Cell start : starts(s.from(), tc)) for (double jit : new double[]{0, 0.14}) {
            double[] f0 = s.via().isEmpty() ? aimAt(t, s.to(), start.x() + 0.5, start.z() + 0.5) : s.via().getFirst();
            double jr = Math.atan2(f0[f0.length == 3 ? 2 : 1] - (start.z() + 0.5), f0[0] - (start.x() + 0.5));
            double sx = start.x() + 0.5 - Math.cos(jr) * jit, sz = start.z() + 0.5 - Math.sin(jr) * jit, sy = top(t, start);
            if (BlockShape.of(t.at(start.x(), start.y() + 1, start.z())).solid() || BlockShape.of(t.at(start.x(), start.y() + 2, start.z())).solid()) continue;
            double[] first = s.via().isEmpty() ? aimAt(t, s.to(), sx, sz) : s.via().getFirst();
            // run-ups: towards the first point to pass; with a via, also straight at the landing (a neo: run along the
            // ledge, swing round the wall in the air)
            double[] land = aimAt(t, s.to(), sx, sz);
            int runs = s.via().isEmpty() ? YAWS.length : YAWS.length * 2;
            for (int ri = 0; ri < runs; ri++) {
                double off = YAWS[ri % YAWS.length];
                double[] dir = ri < YAWS.length ? first : land;
                float yaw0 = JumpSim.yawTo(sx, sz, dir[0], dir[dir.length == 3 ? 2 : 1]) + (float) off;
                // walking off first: when it leaves the stand tells when to jump
                int leave = -1;
                for (int mode : EDGE) {
                    // a walk that never leaves the stand (a step up ahead): jumps at a few fixed moments instead
                    int jumpAt = mode < 0 ? -1 : leave >= 0 ? leave - 1 - mode : new int[]{0, 2, 5, 9, 14}[mode];
                    if (mode >= 0 && jumpAt < 0) continue;
                    Attempt a = attempt(c, t, s, from, to, sx, sy, sz, yaw0, jumpAt);
                    if (mode < 0) {
                        leave = a.leftAt;
                        if (!a.ok) why = a.why;
                        if (a.ok) {
                            tries++;
                            wins++;
                            if (a.air < bestAir) {
                                bestAir = a.air;
                                bestWalk = a.walk;
                            }
                        }
                        continue;
                    }
                    tries++;
                    if (a.ok) {
                        wins++;
                        if (a.air < bestAir) {
                            bestAir = a.air;
                            bestWalk = a.walk;
                        }
                    } else why = a.why;
                }
            }
        }
        boolean ok = wins > 0;
        return new Result(index, s, ok, tries == 0 ? 0 : wins / (double) tries, ok ? bestAir : 0, ok ? bestWalk : 0, ok ? null : why);
    }

    /**
     * One try: from (sx, sy, sz) running at yaw0, jumping at tick jumpAt (-1 = never), steering in the air. For a
     * walk-off (jumpAt -1) that fails, air is the tick it left the stand (-1 when it never did).
     */
    private static Attempt attempt(Course c, JumpSim.Terrain t, Course.Step s, Set<Cell> from, Set<Cell> to, double sx, double sy, double sz,
                                   float yaw0, int jumpAt) {
        JumpSim sim = new JumpSim(t, sx, sy, sz);
        boolean left = false;
        int leftAt = -1;
        int via = 0;
        double lowest = Math.min(sy, centreTop(t, s.to())) - 6;
        double walked = 0, px = sx, pz = sz;
        int limit = s.via().isEmpty() ? 140 : 260;
        double sx0 = sx, sy0 = sy, sz0 = sz;
        for (int tick = 0; tick < limit; tick++) {
            if (tick % 12 == 11) {
                // stuck against something (not climbing): give up
                if (Math.abs(sim.x - sx0) + Math.abs(sim.z - sz0) + Math.abs(sim.y - sy0) < 0.05) return new Attempt(false, 0, 0, "stuck", leftAt);
                sx0 = sim.x;
                sy0 = sim.y;
                sz0 = sim.z;
            }
            double[] aim = via < s.via().size() ? s.via().get(via) : aimAt(t, s.to(), sim.x, sim.z);
            double ax = aim[0], az = aim.length == 3 ? aim[2] : aim[1];
            float yaw = left || tick > jumpAt && jumpAt >= 0 ? JumpSim.yawTo(sim.x, sim.z, ax, az) : yaw0;
            if (!left && jumpAt < 0 && !s.via().isEmpty()) yaw = JumpSim.yawTo(sim.x, sim.z, ax, az);
            zones(c, sim);
            sim.tick(yaw, 1, tick == jumpAt);
            if (!left) {
                walked += Math.hypot(sim.x - px, sim.z - pz);
                px = sim.x;
                pz = sim.z;
            }
            if (sim.inKill() || sim.y < lowest || c.fallen(sim.x, sim.y, sim.z)) return new Attempt(false, 0, 0, "fell", leftAt);
            if (via < s.via().size()) {
                double[] v = s.via().get(via);
                double vy = v.length == 3 ? v[1] : Double.NEGATIVE_INFINITY;
                if (Math.hypot(sim.x - ax, sim.z - az) < 0.75 && sim.y >= vy - 0.25) via++;
            }
            if (sim.onGround && !sim.bounced) {
                Cell under = sim.support;
                if (under != null && BlockShape.of(t.at(under.x(), under.y(), under.z())).climb() && !to.contains(under)) continue;
                if (under != null && to.contains(under) && !from.contains(under)) {
                    if (!left) leftAt = tick;
                    if (!brake(sim, to)) return new Attempt(false, 0, 0, "slides off", leftAt);
                    return new Attempt(true, tick - Math.max(0, leftAt), walked, null, leftAt);
                }
                if (under != null && from.contains(under)) {
                    if (left) return new Attempt(false, 0, 0, "back where it started", leftAt);
                    continue;
                }
                if (under != null && to.contains(under)) return new Attempt(true, tick - Math.max(0, leftAt), walked, null, leftAt);
                return new Attempt(false, 0, 0, "lands elsewhere (" + under + ")", leftAt);
            }
            if (!sim.onGround && !left && !sim.climbing()) {
                left = true;
                leftAt = tick;
            }
            if (sim.climbing() && !left) {
                left = true;
                leftAt = tick;
            }
        }
        return new Attempt(false, 0, 0, "never lands", leftAt);
    }

    private static double centreTop(JumpSim.Terrain t, Course.Stand s) {
        double m = Double.MAX_VALUE;
        for (Cell c : s.cells()) m = Math.min(m, top(t, c));
        return m;
    }

    /** After landing: brakes (pulls back against its way) and must stay on the stand. */
    private static boolean brake(JumpSim sim, Set<Cell> to) {
        for (int k = 0; k < 30; k++) {
            double sp = Math.hypot(sim.vx, sim.vz);
            if (sp < 0.01) return true;
            float yaw = JumpSim.yawTo(0, 0, sim.vx, sim.vz);
            sim.sprint = false;
            sim.tick(yaw, -1, false);
            if (!sim.onGround || sim.support == null || !to.contains(sim.support)) return false;
        }
        return true;
    }

    /** The gadgets' zones where the body is now (low gravity). */
    private static void zones(Course c, JumpSim sim) {
        sim.slowFall = false;
        sim.jumpBoost = 0;
        for (Gadget g : c.gadgets()) {
            if (g instanceof Gadget.LowGravity z && z.zone().contains(sim.x, sim.y + 0.1, sim.z)) {
                sim.slowFall = true;
                sim.jumpBoost = z.jumpBoost();
            }
        }
    }

    /** A launch: standing on the pad the body is thrown (arriving at a walk or a run), then steers at the next stand. */
    private static Result launch(Course c, JumpSim.Terrain t, Course.Step s, Gadget.Launch l, int index) {
        Set<Cell> to = new HashSet<>(s.to().cells());
        int tries = 0, wins = 0, best = Integer.MAX_VALUE;
        String why = "";
        double cx = l.trigger().cx(), cz = l.trigger().cz();
        double ly = l.trigger().y1();
        for (double run : new double[]{0, 0.12, 0.25}) {
            for (double off : new double[]{0, -0.3, 0.3}) {
                tries++;
                JumpSim sim = new JumpSim(t, cx + off * 0.5, ly, cz + off * 0.5);
                double h = Math.hypot(l.vx(), l.vz());
                sim.vx = l.vx() + (h > 0 ? l.vx() / h * run : 0);
                sim.vy = l.vy();
                sim.vz = l.vz() + (h > 0 ? l.vz() / h * run : 0);
                sim.onGround = false;
                boolean ok = false;
                int via = 0;
                for (int tick = 0; tick < 200; tick++) {
                    double[] aim = via < s.via().size() ? s.via().get(via) : aimAt(t, s.to(), sim.x, sim.z);
                    double ax = aim[0], az = aim.length == 3 ? aim[2] : aim[1];
                    zones(c, sim);
                    sim.tick(JumpSim.yawTo(sim.x, sim.z, ax, az), tick < 3 ? 0 : 1, false);
                    if (via < s.via().size() && Math.hypot(sim.x - ax, sim.z - az) < 1.2) via++;
                    if (sim.inKill() || c.fallen(sim.x, sim.y, sim.z)) {
                        why = "fell";
                        break;
                    }
                    if (sim.onGround && !sim.bounced && tick > 2) {
                        if (sim.support != null && to.contains(sim.support) && brake(sim, to)) {
                            ok = true;
                            best = Math.min(best, tick);
                        } else why = "lands elsewhere (" + sim.support + ")";
                        break;
                    }
                }
                if (ok) wins++;
            }
        }
        boolean ok = wins > 0;
        return new Result(index, s, ok, wins / (double) tries, ok ? best : 0, 1, ok ? null : why);
    }
}
