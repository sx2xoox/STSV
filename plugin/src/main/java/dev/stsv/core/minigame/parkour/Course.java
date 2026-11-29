package dev.stsv.core.minigame.parkour;

import java.util.List;

/**
 * 점프맵 코스: where it starts, its checkpoints in order, where it ends, how low counts as a fall, its gadgets, and (for a
 * course built by code) its blocks, signs and props, and the route the jump checker walks. Course coordinates: x and z
 * before {@link #ox()} / {@link #oz()} are added, y as in the world. Pure.
 *
 * @param id         the records' key (32 characters at most)
 * @param name       shown name
 * @param subtitle   a line under the name
 * @param stars      difficulty, 1 to 5
 * @param ox         added to x in the world
 * @param oz         added to z in the world
 * @param start      where a runner stands at the start (and comes back to before the first checkpoint)
 * @param startPad   standing in it is "at the start": the clock runs from leaving it
 * @param checkpoints in order (the finish is not one)
 * @param finish     stepping into it ends the run (every checkpoint must have been passed)
 * @param finishSpot where the finish's arch stands
 * @param killY      below this (feet) is a fall
 * @param killBoxes  touching one is a fall too (a courtyard floor, a pond)
 * @param gadgets    the course's gadgets
 * @param blocks     the course's blocks (empty for a course an admin built by hand)
 * @param labels     floating words (signs over checkpoints, the course's name board)
 * @param props      models standing about (checkpoint flags are added by the game, not listed here)
 * @param route      the stands from the start to the finish, for the jump checker (empty for a hand-built course)
 * @param time       the time of day the runner sees (6000 noon)
 * @param fallDrop   dropping this far below the last checkpoint (or the start) is a fall too (0 = only killY and the
 *                   boxes): a course in layers, where a slip would land on an earlier part
 */
public record Course(String id, String name, String subtitle, int stars, int ox, int oz, Spot start, Box startPad, List<Checkpoint> checkpoints,
                     Box finish, Spot finishSpot, double killY, List<Box> killBoxes, List<Gadget> gadgets, Blocks blocks, List<Label> labels,
                     List<Prop> props, List<Step> route, long time, double fallDrop) {

    /** A checkpoint: stepping into its box saves it; a runner who falls comes back to its spot. */
    public record Checkpoint(Spot spot, Box trigger) {}

    /** Words floating in the world (course coordinates, MiniMessage). */
    public record Label(double x, double y, double z, float yaw, String text, float scale) {}

    /** A model standing about: the pack's model id, or the vanilla item when the model is not there. */
    public record Prop(double x, double y, double z, float yaw, String model, String fallback, float scale) {}

    /** A landing place: the blocks whose tops a runner lands on. */
    public record Stand(String name, List<Cell> cells) {}

    /**
     * One move of the route: from one stand to the next (a jump, a drop, a climb, a walk), aiming at the via points on
     * the way (round a wall, up a ladder), or by a gadget (its id: a launch pad throws, a portal carries, a moving
     * platform ferries).
     */
    public record Step(Stand from, Stand to, List<double[]> via, String gadget) {}

    public Gadget gadget(String id) {
        for (Gadget g : gadgets) if (g.id().equals(id)) return g;
        return null;
    }

    /** The checkpoint number a timed section starts from, or -1 (0 = the first checkpoint; -1 also = the start). */
    public Gadget.Timed timedFrom(int checkpoint) {
        for (Gadget g : gadgets) if (g instanceof Gadget.Timed t && t.from() == checkpoint) return t;
        return null;
    }

    /** Is (x, y, z) (feet, course coordinates) a fall, with the last checkpoint reached (-1 = none)? */
    public boolean fallen(double x, double y, double z, int checkpoint) {
        if (fallDrop > 0 && y < respawn(checkpoint).y() - fallDrop) return true;
        return fallen(x, y, z);
    }

    /** Is (x, y, z) (feet, course coordinates) a fall? */
    public boolean fallen(double x, double y, double z) {
        if (y < killY) return true;
        for (Box b : killBoxes) if (b.touches(x, y, z)) return true;
        return false;
    }

    /** Where a runner comes back to: checkpoint i (-1 = the start). */
    public Spot respawn(int checkpoint) {
        return checkpoint < 0 ? start : checkpoints.get(Math.min(checkpoint, checkpoints.size() - 1)).spot();
    }

    /** Is this a course of the day (오늘의 코스)? */
    public boolean daily() {
        return id.startsWith(DailyCourse.PREFIX);
    }
}
