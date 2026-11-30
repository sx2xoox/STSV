package dev.stsv.economy.job;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Where the status labels over job machines go (pure, unit-tested; MachineModule spawns them).
 *
 * <p>A label floats just above a machine's top. Players stack machines (2층), and the lower one's label would then sit
 * inside the upper machine, or two labels would overlap. So machines are put into <b>columns</b>: a machine whose
 * footprint (widened by one block, for the label's own width) is under another machine whose bottom is at most
 * {@link #GAP} blocks above its top shares one label with it. The column's one label floats above its topmost machine and
 * has a line per machine, top line = top machine, in the order they stand. Machines side by side on one floor stay apart.
 */
final class MachineLabels {

    /** Blocks between a machine's top and the next machine's bottom that still count as stacked (the label needs ~1). */
    static final int GAP = 2;
    /** The label floats this far over the top block of its column's top machine. */
    static final double LIFT = 0.15;

    private MachineLabels() {}

    /** A machine's cells: the set of (x, z) columns it covers, its lowest and highest block, and its centre. */
    record Footprint(UUID id, Set<Long> xz, int minY, int maxY, double cx, double cz) {

        /** From the furniture's stored cell list ("x,y,z;x,y,z;"); null if there is none. */
        static Footprint parse(UUID id, String cells) {
            if (cells == null || cells.isBlank()) return null;
            Set<Long> xz = new HashSet<>();
            int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
            double sx = 0, sz = 0;
            int n = 0;
            for (String c : cells.split(";")) {
                String[] p = c.split(",");
                if (p.length != 3) continue;
                int x, y, z;
                try {
                    x = Integer.parseInt(p[0].trim());
                    y = Integer.parseInt(p[1].trim());
                    z = Integer.parseInt(p[2].trim());
                } catch (NumberFormatException e) {
                    continue;
                }
                if (xz.add(key(x, z))) {
                    sx += x + 0.5;
                    sz += z + 0.5;
                    n++;
                }
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
            return n == 0 ? null : new Footprint(id, Set.copyOf(xz), minY, maxY, sx / n, sz / n);
        }

        /** One block (a machine whose stored cells are missing): the display's own block. */
        static Footprint block(UUID id, int x, int y, int z) {
            return new Footprint(id, Set.of(key(x, z)), y, y, x + 0.5, z + 0.5);
        }

        /** Where this machine's label floats when it tops a column: over its centre, just above its top block. */
        double[] anchor() {
            return new double[]{cx, maxY + 1 + LIFT, cz};
        }
    }

    static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /** Does upper stand on (or just over) lower, so that lower's label would be in upper's way? */
    static boolean stacked(Footprint lower, Footprint upper) {
        int gap = upper.minY() - lower.maxY();
        if (gap < 1 || gap > GAP) return false;
        for (long k : lower.xz()) {
            int x = (int) (k >> 32), z = (int) k;
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) if (upper.xz().contains(key(x + dx, z + dz))) return true;
        }
        return false;
    }

    /**
     * The machines (of one world) in columns, each top machine first; columns in no set order. Machines are found through an
     * index of their (x, z) cells, so a big workshop is not every pair against every other.
     */
    static List<List<Footprint>> columns(Collection<Footprint> all) {
        List<Footprint> list = new ArrayList<>(all);
        Map<Long, List<Integer>> byXz = new HashMap<>();
        for (int i = 0; i < list.size(); i++) for (long k : list.get(i).xz()) byXz.computeIfAbsent(k, x -> new ArrayList<>()).add(i);
        int[] parent = new int[list.size()];
        for (int i = 0; i < parent.length; i++) parent[i] = i;
        for (int i = 0; i < list.size(); i++) {
            Footprint lower = list.get(i);
            Set<Integer> near = new HashSet<>();
            for (long k : lower.xz()) {
                int x = (int) (k >> 32), z = (int) k;
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++) near.addAll(byXz.getOrDefault(key(x + dx, z + dz), List.of()));
            }
            for (int j : near) if (j != i && stacked(lower, list.get(j))) union(parent, i, j);
        }
        Map<Integer, List<Footprint>> groups = new HashMap<>();
        for (int i = 0; i < list.size(); i++) groups.computeIfAbsent(find(parent, i), x -> new ArrayList<>()).add(list.get(i));
        List<List<Footprint>> out = new ArrayList<>();
        for (List<Footprint> g : groups.values()) {
            g.sort(Comparator.comparingInt(Footprint::maxY).reversed().thenComparing(f -> f.id().toString()));
            out.add(List.copyOf(g));
        }
        return out;
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a), rb = find(parent, b);
        if (ra != rb) parent[Math.max(ra, rb)] = Math.min(ra, rb);
    }

    /** What one machine's line says: a full output slot, working lanes, inputs that make nothing yet, or nothing in it. */
    enum State { FULL, WORKING, SHORT, IDLE }

    /** A lane that cannot hand over its product shows first (it is what needs a hand); then working lanes; else what is in. */
    static State state(int working, int blocked, boolean inputs) {
        if (blocked > 0) return State.FULL;
        if (working > 0) return State.WORKING;
        return inputs ? State.SHORT : State.IDLE;
    }
}
