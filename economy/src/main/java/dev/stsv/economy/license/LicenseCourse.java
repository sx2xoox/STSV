package dev.stsv.economy.license;

import java.util.ArrayList;
import java.util.List;

/**
 * The 면허 시험장 course (README "운전면허"): where the 시험 차 stands (start, facing yaw) and the gates to drive through in
 * order. Kept in the economy kv as one line: world;x;y;z;yaw|x,y,z|x,y,z ... Pure data (unit-tested).
 */
public record LicenseCourse(String world, double x, double y, double z, float yaw, List<double[]> gates) {

    /** How near (blocks, flat) the car must come to a gate's middle; how far up or down it may be. */
    public static final double GATE_RADIUS = 4.5, GATE_HEIGHT = 4;

    public LicenseCourse withGate(double gx, double gy, double gz) {
        List<double[]> g = new ArrayList<>(gates);
        g.add(new double[]{gx, gy, gz});
        return new LicenseCourse(world, x, y, z, yaw, List.copyOf(g));
    }

    /** Does a car at (px, py, pz) pass gate i? */
    public boolean passes(int i, double px, double py, double pz) {
        if (i < 0 || i >= gates.size()) return false;
        double[] g = gates.get(i);
        double dx = px - g[0], dz = pz - g[2];
        return dx * dx + dz * dz <= GATE_RADIUS * GATE_RADIUS && Math.abs(py - g[1]) <= GATE_HEIGHT;
    }

    /** Ready for a test: at least two gates. */
    public boolean ready() {
        return gates.size() >= 2;
    }

    public String encode() {
        StringBuilder b = new StringBuilder(world).append(';').append(r(x)).append(';').append(r(y)).append(';').append(r(z)).append(';').append(r(yaw));
        for (double[] g : gates) b.append('|').append(r(g[0])).append(',').append(r(g[1])).append(',').append(r(g[2]));
        return b.toString();
    }

    private static String r(double v) {
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    /** null when it does not read. */
    public static LicenseCourse decode(String s) {
        if (s == null || s.isBlank()) return null;
        String[] parts = s.split("\\|");
        String[] st = parts[0].split(";");
        if (st.length != 5) return null;
        try {
            List<double[]> gates = new ArrayList<>();
            for (int i = 1; i < parts.length; i++) {
                String[] g = parts[i].split(",");
                if (g.length != 3) return null;
                gates.add(new double[]{Double.parseDouble(g[0]), Double.parseDouble(g[1]), Double.parseDouble(g[2])});
            }
            return new LicenseCourse(st[0], Double.parseDouble(st[1]), Double.parseDouble(st[2]), Double.parseDouble(st[3]),
                    Float.parseFloat(st[4]), List.copyOf(gates));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
