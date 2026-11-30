package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Rotations for {@link Pose}s, in degrees, in the local frame (x left, y up, z forward). */
public final class Turn {

    private Turn() {}

    public static Quaternionf none() {
        return new Quaternionf();
    }

    public static Quaternionf x(double deg) {
        return new Quaternionf().rotateX((float) Math.toRadians(deg));
    }

    public static Quaternionf y(double deg) {
        return new Quaternionf().rotateY((float) Math.toRadians(deg));
    }

    public static Quaternionf z(double deg) {
        return new Quaternionf().rotateZ((float) Math.toRadians(deg));
    }

    /** a, then b about a's turned axes, then c ... (the last is applied to the sprite first). */
    public static Quaternionf of(Quaternionf... qs) {
        Quaternionf out = new Quaternionf();
        for (Quaternionf q : qs) out.mul(q);
        return out;
    }

    /** A flat sprite laid on the floor, its picture's top pointing forward (+z), seen from above. */
    public static Quaternionf floor() {
        return x(90);
    }

    /**
     * A long sprite (a beam, a spear, a streak) laid along +z, and rolled an eighth turn about its length: its two
     * crossed planes then show as an X, so from above, beside and behind one of them catches the light (laid flat, the
     * upright plane is in shade from the side and the level one is dark from below).
     */
    public static Quaternionf forward() {
        return of(x(90), y(45));
    }

    /** As {@link #forward()}, pointing back along -z. */
    public static Quaternionf backward() {
        return of(x(-90), y(45));
    }

    /** As {@link #yTo(V)}, rolled an eighth turn about dir (see {@link #forward()}). */
    public static Quaternionf along(V dir) {
        return yTo(dir).mul(y(45));
    }

    /** Takes a long sprite's own +y to dir (a beam, a shard, a streak pointed some way). */
    public static Quaternionf yTo(V dir) {
        Vector3f to = new Vector3f((float) dir.x(), (float) dir.y(), (float) dir.z());
        if (to.lengthSquared() < 1e-9f) return new Quaternionf();
        return new Quaternionf().rotationTo(new Vector3f(0, 1, 0), to.normalize());
    }

    /** Takes a flat sprite's facing (its own z) to dir: a ring thrown along dir. */
    public static Quaternionf zTo(V dir) {
        Vector3f to = new Vector3f((float) dir.x(), (float) dir.y(), (float) dir.z());
        if (to.lengthSquared() < 1e-9f) return new Quaternionf();
        return new Quaternionf().rotationTo(new Vector3f(0, 0, 1), to.normalize());
    }

    /** The turn whose x, y, z axes are these (unit, at right angles, right-handed). */
    public static Quaternionf basis(V x, V y, V z) {
        return new Quaternionf().setFromNormalized(new Matrix3f((float) x.x(), (float) x.y(), (float) x.z(), (float) y.x(), (float) y.y(),
                (float) y.z(), (float) z.x(), (float) z.y(), (float) z.z()));
    }

    public static V apply(Quaternionf q, V v) {
        Vector3f o = q.transform(new Vector3f((float) v.x(), (float) v.y(), (float) v.z()));
        return new V(o.x, o.y, o.z);
    }
}
