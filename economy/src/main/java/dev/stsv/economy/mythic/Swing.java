package dev.stsv.economy.mythic;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The big hammer's poses over the 강화대 (pure math, unit-tested). The hammer is an item display standing at the pivot (behind the
 * stone, above it); each pose turns the model about its grip so that the head points along a direction in the swing plane (up and
 * the bench's front-back axis), the head's long side in that plane too, so at the strike its face comes straight down on the stone.
 *
 * <p>Model numbers (models/mythic.py mythic_hammer, 16 = a block, the display draws the model round its centre 8, 8, 8): the grip
 * is 6 below the centre, the head's centre 15.5 above it, the head 19 long.</p>
 */
public final class Swing {

    /** grip and head centre in the model, blocks from its centre */
    static final Vector3f GRIP = new Vector3f(0, -6 / 16f, 0), HEAD = new Vector3f(0, 15.5f / 16f, 0);
    /** half the head's length (blocks, model) */
    static final float HEAD_HALF = 9.5f / 16f;
    /** the display's size */
    public static final float SCALE = 0.75f;

    private Swing() {}

    /** One pose: the display's transformation (translation, rotation, uniform scale). */
    public record Pose(Vector3f translation, Quaternionf rotation, float scale) {}

    /** Grip-to-head-centre distance at SCALE (blocks). */
    public static float reach() {
        return (HEAD.y - GRIP.y) * SCALE;
    }

    /** Half the head's length at SCALE (blocks): how far its face is from the head's centre. */
    public static float headHalf() {
        return HEAD_HALF * SCALE;
    }

    /**
     * The pose whose head points along dir (world, from the pivot), the head's long side along back (world, the bench's front-back
     * axis, horizontal).
     */
    public static Pose pose(Vector3f dir, Vector3f back) {
        Vector3f d = new Vector3f(dir).normalize();
        Vector3f b = new Vector3f(back.x, 0, back.z).normalize();
        // first lay the head (model x) along the bench's front-back axis (a turn about up), then tip the handle from up to dir
        Quaternionf lay = b.dot(1, 0, 0) < -0.999f ? new Quaternionf() : new Quaternionf().rotationTo(new Vector3f(1, 0, 0), b);
        Quaternionf tip = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), d);
        Quaternionf q = tip.mul(lay, new Quaternionf());
        Vector3f t = q.transform(new Vector3f(GRIP).mul(SCALE)).negate();
        return new Pose(t, q, SCALE);
    }

    /** Where the head's centre is, from the pivot, in a pose. */
    public static Vector3f head(Pose p) {
        return p.rotation().transform(new Vector3f(HEAD).mul(p.scale())).add(p.translation());
    }

    /** Where the end of the head's long side is (the side that points towards +x before the turn), from the pivot, in a pose. */
    public static Vector3f face(Pose p, boolean plus) {
        Vector3f end = new Vector3f(HEAD).add(plus ? HEAD_HALF : -HEAD_HALF, 0, 0);
        return p.rotation().transform(end.mul(p.scale())).add(p.translation());
    }

    /** A direction in the swing plane: angle 0 = straight up, positive towards back, negative towards the front (degrees). */
    public static Vector3f dir(Vector3f back, double degrees) {
        Vector3f b = new Vector3f(back.x, 0, back.z).normalize();
        double r = Math.toRadians(degrees);
        return new Vector3f(b).mul((float) Math.sin(r)).add(0, (float) Math.cos(r), 0).normalize();
    }
}
