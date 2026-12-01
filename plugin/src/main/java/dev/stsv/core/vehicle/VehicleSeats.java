package dev.stsv.core.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * Which seat a player gets, and where they step out. Pure (unit-tested).
 */
public final class VehicleSeats {

    private VehicleSeats() {}

    /**
     * The driver's seat (0) if it is free and they may drive, otherwise the first free passenger seat; -1 = full.
     * Someone who may drive but finds the driver's seat taken rides along.
     */
    public static int pick(boolean[] taken, boolean mayDrive) {
        if (taken.length == 0) return -1;
        if (mayDrive && !taken[0]) return 0;
        for (int i = 1; i < taken.length; i++) if (!taken[i]) return i;
        return -1;
    }

    /** How far a seated rider's head turns from the vehicle's facing before the body twists along (the client's limit). */
    public static final float HEAD_TURN = 85f;
    /** Past this, the body twists along by {@link #TWIST} of the head's turn. */
    public static final float TWIST_FROM = 50f, TWIST = 0.2f;

    /**
     * Where a rider's body faces, seen by every client, when they sit on a living mount facing mountYaw and look
     * towards headYaw (the client's LivingEntityRenderer.solveBodyRot): the mount's facing while the head is turned up to
     * 85° either way; beyond that the body turns just enough to keep the head 85° off; and past 50° it twists a fifth of
     * the way along. Vehicle seats are such mounts (a marker armor stand facing the car), so a rider faces where the
     * car faces and only their head follows the camera. Degrees, Minecraft yaw.
     */
    public static float riderBodyYaw(float mountYaw, float headYaw) {
        float turn = Math.clamp(signed(headYaw - mountYaw), -HEAD_TURN, HEAD_TURN);
        float body = headYaw - turn;
        if (Math.abs(turn) > TWIST_FROM) body += turn * TWIST;
        return signed(body);
    }

    /** An angle as -180..180 degrees. */
    static float signed(float deg) {
        float d = deg % 360f;
        if (d >= 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    /**
     * Where a rider of this seat tries to step out, in order, as vehicle positions [right, up, forward]: beside their own
     * seat (on its side: left seats to the left), the other side, beside the middle on both sides, in front, behind, and
     * last on top of it.
     */
    public static List<VehicleSpec.Vec> exits(VehicleSpec s, VehicleSpec.Vec seat) {
        double side = s.width() / 2 + 0.6;
        double own = seat.right() <= 0 ? -side : side;
        List<VehicleSpec.Vec> out = new ArrayList<>();
        out.add(new VehicleSpec.Vec(own, 0, seat.forward()));
        out.add(new VehicleSpec.Vec(-own, 0, seat.forward()));
        out.add(new VehicleSpec.Vec(own, 0, 0));
        out.add(new VehicleSpec.Vec(-own, 0, 0));
        out.add(new VehicleSpec.Vec(0, 0, s.length() / 2 + 0.7));
        out.add(new VehicleSpec.Vec(0, 0, -s.length() / 2 - 0.7));
        out.add(new VehicleSpec.Vec(0, s.height(), 0));
        return out;
    }

    /**
     * Wider spots to step out to when none beside the seat is safe (a rider getting off a vehicle that drives by itself
     * must never be put inside blocks or on top of a moving roof): whole-block centres on square rings from 2 to radius
     * blocks around (x, z), at the vehicle's height and one up and one down, nearest first. World [x, y, z] each.
     */
    public static List<double[]> around(double x, double y, double z, int radius) {
        List<double[]> out = new ArrayList<>();
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), by = (int) Math.floor(y + 0.01);
        for (int r = 2; r <= radius; r++) {
            List<double[]> ring = new ArrayList<>();
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    for (int dy : new int[]{0, 1, -1}) ring.add(new double[]{bx + dx + 0.5, by + dy, bz + dz + 0.5});
                }
            }
            ring.sort(java.util.Comparator.comparingDouble((double[] c) -> Math.hypot(c[0] - x, c[2] - z)).thenComparingDouble(c -> Math.abs(c[1] - by)));
            out.addAll(ring);
        }
        return out;
    }

    /** The first of these spots that is safe (feet and head free, solid ground under), or null. */
    public static double[] firstSafe(List<double[]> tries, java.util.function.Predicate<double[]> safe) {
        for (double[] c : tries) if (safe.test(c)) return c;
        return null;
    }
}
