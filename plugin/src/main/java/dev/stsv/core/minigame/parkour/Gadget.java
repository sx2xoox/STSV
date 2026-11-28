package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.List;

/**
 * 장치: what a course puts in a runner's way besides blocks. Every gadget runs for each runner on their own: what one
 * runner does to it (a block stepped off, a gate called) nobody else sees. In the world a gadget's blocks are invisible
 * light blocks (no collision, but not air: standing on what the runner's client draws there never looks like flying to
 * the server); each runner's client is sent the blocks as they are for them ({@link Run}). Kept in the course data
 * (code-built courses and the admin's own alike: {@link CourseFile}), so an editor can place them. Pure.
 */
public sealed interface Gadget {

    String id();

    /** Cells whose blocks this gadget draws per runner (light blocks in the world). */
    default List<Cell> cells() {
        return List.of();
    }

    /**
     * 사라지는 발판: solid until the runner stands on it, then cracks and is gone for them delayTicks later, until they
     * go back to a checkpoint (a fall, the checkpoint item, a restart).
     */
    record Vanish(String id, List<Cell> blocks, String block, int delayTicks) implements Gadget {
        @Override
        public List<Cell> cells() {
            return blocks;
        }
    }

    /**
     * 움직이는 발판: a shape of blocks (offsets from origin) gliding along a path of waypoints (offsets, straight lines
     * between them, axis by axis), one block every stepTicks, waiting pauseTicks at each end, there and back. Its time
     * is the server's (the same for everyone: each runner still has their own copy). A runner standing on it is carried.
     */
    record Mover(String id, Cell origin, List<Cell> shape, List<Cell> path, String block, int stepTicks, int pauseTicks) implements Gadget {

        /** Every place the shape's origin passes, one block apart, from the first waypoint to the last. */
        public List<Cell> positions() {
            List<Cell> out = new ArrayList<>();
            Cell at = origin.plus(path.getFirst());
            out.add(at);
            for (int i = 1; i < path.size(); i++) {
                Cell to = origin.plus(path.get(i));
                while (!at.equals(to)) {
                    int dx = Integer.signum(to.x() - at.x()), dy = dx == 0 ? Integer.signum(to.y() - at.y()) : 0;
                    int dz = dx == 0 && dy == 0 ? Integer.signum(to.z() - at.z()) : 0;
                    at = new Cell(at.x() + dx, at.y() + dy, at.z() + dz);
                    out.add(at);
                }
            }
            return out;
        }

        /** Ticks of one round (there, a pause, back, a pause). */
        public int period() {
            int n = positions().size();
            return Math.max(1, 2 * (n - 1) * stepTicks + 2 * pauseTicks);
        }

        /** Where the shape's origin is at this tick (of the server's clock). */
        public Cell at(long tick) {
            List<Cell> pos = positions();
            int n = pos.size();
            if (n == 1) return pos.getFirst();
            long t = Math.floorMod(tick, (long) period());
            long leg = (long) (n - 1) * stepTicks;
            if (t < pauseTicks) return pos.getFirst();
            t -= pauseTicks;
            if (t < leg) return pos.get((int) (t / stepTicks));
            t -= leg;
            if (t < pauseTicks) return pos.getLast();
            t -= pauseTicks;
            return pos.get((int) Math.max(0, n - 1 - t / stepTicks));
        }

        /** The shape's blocks with its origin at o. */
        public List<Cell> blocksAt(Cell o) {
            List<Cell> out = new ArrayList<>(shape.size());
            for (Cell s : shape) out.add(o.plus(s));
            return out;
        }

        /** Every cell the shape ever covers (light blocks in the world). */
        @Override
        public List<Cell> cells() {
            java.util.LinkedHashSet<Cell> all = new java.util.LinkedHashSet<>();
            for (Cell p : positions()) all.addAll(blocksAt(p));
            return List.copyOf(all);
        }
    }

    /** 점프대: stepping into the box throws the runner (blocks a tick). */
    record Launch(String id, Box trigger, double vx, double vy, double vz) implements Gadget {}

    /** 순간이동 문: stepping into the box takes the runner to target, facing its way (keepSpeed: running on at the same speed). */
    record Portal(String id, Box trigger, Spot target, boolean keepSpeed) implements Gadget {}

    /**
     * 시간 문: the gate's blocks stand closed until delayTicks after the runner steps into the trigger box, stay open
     * openTicks, and close again (the trigger can be stepped on again then).
     */
    record Gate(String id, List<Cell> blocks, String block, Box trigger, int delayTicks, int openTicks) implements Gadget {
        @Override
        public List<Cell> cells() {
            return blocks;
        }
    }

    /** 낮은 중력: inside the box the runner falls slowly and jumps higher (jumpBoost: the effect's level, 1 = I). */
    record LowGravity(String id, Box zone, int jumpBoost) implements Gadget {}

    /** 시간 제한 구간: from checkpoint `from` the runner has `seconds` to reach checkpoint from + 1, or back to `from`. */
    record Timed(String id, int from, int seconds) implements Gadget {}
}
