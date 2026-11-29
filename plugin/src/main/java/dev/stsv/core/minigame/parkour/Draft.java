package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;

/**
 * The drawing board a course is designed on in code: blocks, the stands a runner lands on (in the order of the route),
 * checkpoints, gadgets, signs and props. A course reads like a walk through it: each {@link #go} is the next move from
 * where the runner stands now. {@link #course} hands the finished course over. Pure.
 */
public final class Draft {

    public final Blocks b = new Blocks();
    private final List<Course.Step> route = new ArrayList<>();
    private final List<Course.Checkpoint> checkpoints = new ArrayList<>();
    private final List<Gadget> gadgets = new ArrayList<>();
    private final List<Course.Label> labels = new ArrayList<>();
    private final List<Course.Prop> props = new ArrayList<>();
    private final List<Box> kills = new ArrayList<>();
    private Course.Stand at;
    private Spot start, finishSpot;
    private Box startPad, finish;
    private int names;
    private double fallDrop;

    /** Dropping this far below the last checkpoint counts as a fall (see {@link Course#fallDrop()}). */
    public void fallDrop(double d) {
        fallDrop = d;
    }

    // ------------------------------------------------------------------------------------------
    // Stands
    // ------------------------------------------------------------------------------------------

    /** A stand of these blocks (already placed). */
    public Course.Stand stand(String name, List<Cell> cells) {
        return new Course.Stand(name == null ? "s" + (++names) : name, List.copyOf(cells));
    }

    /** A flat pad of block at height y from (x1, z1) to (x2, z2), as a stand. */
    public Course.Stand pad(String name, int x1, int y, int z1, int x2, int z2, String block) {
        List<Cell> cells = new ArrayList<>();
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                b.set(x, y, z, block);
                cells.add(new Cell(x, y, z));
            }
        return stand(name, cells);
    }

    /** One block as a stand. */
    public Course.Stand one(String name, int x, int y, int z, String block) {
        b.set(x, y, z, block);
        return stand(name, List.of(new Cell(x, y, z)));
    }

    /** Several stands as one (a roof and its ridge: land anywhere on it). */
    public Course.Stand join(String name, Course.Stand... parts) {
        List<Cell> cells = new ArrayList<>();
        for (Course.Stand s : parts) for (Cell c : s.cells()) if (!cells.contains(c)) cells.add(c);
        return stand(name, cells);
    }

    // ------------------------------------------------------------------------------------------
    // The route
    // ------------------------------------------------------------------------------------------

    /** The runner starts on this stand, at (x, z) of it, facing yaw. */
    public void start(Course.Stand s, int x, int z, float yaw) {
        Cell c = cell(s, x, z);
        double top = BlockShape.of(b.get(c.x(), c.y(), c.z())).top();
        start = Spot.on(c, top, yaw);
        startPad = Box.above(c, top).grow(0.05);
        // the whole stand counts as the start pad (a runner may stroll on it before going)
        double x1 = Double.MAX_VALUE, z1 = Double.MAX_VALUE, x2 = -Double.MAX_VALUE, z2 = -Double.MAX_VALUE;
        for (Cell k : s.cells()) {
            x1 = Math.min(x1, k.x());
            z1 = Math.min(z1, k.z());
            x2 = Math.max(x2, k.x() + 1);
            z2 = Math.max(z2, k.z() + 1);
        }
        startPad = new Box(x1, c.y() + top - 0.2, z1, x2, c.y() + top + 2.5, z2);
        at = s;
    }

    /** The next move: from where the runner stands to this stand (straight, steering at the via points first). */
    public Course.Stand go(Course.Stand next, double[]... via) {
        route.add(new Course.Step(at, next, List.of(via), null));
        at = next;
        return next;
    }

    /** The next move by a gadget (a launch pad, a portal, a moving platform). */
    public Course.Stand ride(Course.Stand next, String gadget, double[]... via) {
        route.add(new Course.Step(at, next, List.of(via), gadget));
        at = next;
        return next;
    }

    /** The last move lands on a bigger stand than it was drawn with (a pad grown into an island round it). */
    public void retarget(Course.Stand bigger) {
        Course.Step last = route.removeLast();
        route.add(new Course.Step(last.from(), bigger, last.via(), last.gadget()));
        at = bigger;
    }

    /** The moves drawn so far. */
    public List<Course.Step> route() {
        return route;
    }

    /** Where the runner stands now. */
    public Course.Stand here() {
        return at;
    }

    /** Jumps back to an earlier stand as the route's place (after a branch drawn elsewhere). */
    public void standOn(Course.Stand s) {
        at = s;
    }

    /** A checkpoint on the stand the runner is on: its flag at (x, z), the runner coming back facing yaw. */
    public int checkpoint(int x, int z, float yaw) {
        Cell c = cell(at, x, z);
        double top = BlockShape.of(b.get(c.x(), c.y(), c.z())).top();
        Spot s = Spot.on(c, top, yaw);
        Box trig = new Box(c.x() - 1, c.y() + top - 0.3, c.z() - 1, c.x() + 2, c.y() + top + 2.5, c.z() + 2);
        checkpoints.add(new Course.Checkpoint(s, trig));
        return checkpoints.size() - 1;
    }

    /** The finish on the stand the runner is on, at (x, z): a 3 x 3 box round it. */
    public void finish(int x, int z, float yaw) {
        Cell c = cell(at, x, z);
        double top = BlockShape.of(b.get(c.x(), c.y(), c.z())).top();
        finishSpot = Spot.on(c, top, yaw);
        finish = new Box(c.x() - 1, c.y() + top - 0.3, c.z() - 1, c.x() + 2, c.y() + top + 3, c.z() + 2);
    }

    private static Cell cell(Course.Stand s, int x, int z) {
        Cell best = null;
        for (Cell c : s.cells()) if (c.x() == x && c.z() == z && (best == null || c.y() > best.y())) best = c;
        if (best == null) throw new IllegalArgumentException(s.name() + ": no block at " + x + ", " + z);
        return best;
    }

    // ------------------------------------------------------------------------------------------
    // Gadgets, words, props, falls
    // ------------------------------------------------------------------------------------------

    public <G extends Gadget> G gadget(G g) {
        gadgets.add(g);
        // its blocks are light blocks in the world: invisible, nothing to collide with, not air
        for (Cell c : g.cells()) b.set(c.x(), c.y(), c.z(), "light[level=0]");
        return g;
    }

    public void label(double x, double y, double z, float yaw, String text, float scale) {
        labels.add(new Course.Label(x, y, z, yaw, text, scale));
    }

    public void prop(double x, double y, double z, float yaw, String model, String fallback, float scale) {
        props.add(new Course.Prop(x, y, z, yaw, model, fallback, scale));
    }

    public void kill(Box box) {
        kills.add(box);
    }

    public int checkpointCount() {
        return checkpoints.size();
    }

    public List<Gadget> gadgets() {
        return gadgets;
    }

    public Course course(String id, String name, String subtitle, int stars, int ox, int oz, double killY, long time) {
        if (start == null || finish == null) throw new IllegalStateException(id + ": no start or finish");
        return new Course(id, name, subtitle, stars, ox, oz, start, startPad, List.copyOf(checkpoints), finish, finishSpot, killY, List.copyOf(kills),
                List.copyOf(gadgets), b, List.copyOf(labels), List.copyOf(props), List.copyOf(route), time, fallDrop);
    }
}
