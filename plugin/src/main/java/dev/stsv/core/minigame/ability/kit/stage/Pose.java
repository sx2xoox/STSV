package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Where a sprite is at one moment, in its effect's local frame (x left, y up, z forward, blocks): its centre, how it
 * is turned about that centre, and its size along its own three axes (a flat sprite's picture is its x-y plane; a
 * long one, a beam or a bolt, runs along its y). Treat the vectors as values: never change one after building a pose.
 */
public record Pose(Vector3f at, Quaternionf turn, Vector3f size) {

    /** The size of something shrunk away (a display at scale 0 does odd things; this is as good as nothing). */
    public static final float NOTHING = 0.002f;

    public Pose {
        at = new Vector3f(at);
        turn = new Quaternionf(turn).normalize();
        size = new Vector3f(size);
    }

    public static Pose of(double x, double y, double z, Quaternionf turn, double size) {
        return new Pose(new Vector3f((float) x, (float) y, (float) z), turn, new Vector3f((float) size));
    }

    public static Pose of(double x, double y, double z, Quaternionf turn, double sx, double sy, double sz) {
        return new Pose(new Vector3f((float) x, (float) y, (float) z), turn, new Vector3f((float) sx, (float) sy, (float) sz));
    }

    public static Pose of(V at, Quaternionf turn, double size) {
        return of(at.x(), at.y(), at.z(), turn, size);
    }

    public static Pose of(V at, Quaternionf turn, double sx, double sy, double sz) {
        return of(at.x(), at.y(), at.z(), turn, sx, sy, sz);
    }

    public Pose at(double x, double y, double z) {
        return new Pose(new Vector3f((float) x, (float) y, (float) z), turn, size);
    }

    public Pose at(V p) {
        return at(p.x(), p.y(), p.z());
    }

    public Pose moved(double dx, double dy, double dz) {
        return new Pose(new Vector3f(at).add((float) dx, (float) dy, (float) dz), turn, size);
    }

    public Pose turn(Quaternionf q) {
        return new Pose(at, q, size);
    }

    /** Turned further by q, about its own axes (q applied first). */
    public Pose turned(Quaternionf q) {
        return new Pose(at, new Quaternionf(turn).mul(q), size);
    }

    public Pose size(double s) {
        return new Pose(at, turn, new Vector3f((float) s));
    }

    public Pose size(double sx, double sy, double sz) {
        return new Pose(at, turn, new Vector3f((float) sx, (float) sy, (float) sz));
    }

    public Pose scaled(double k) {
        return new Pose(at, turn, new Vector3f(size).mul((float) k));
    }

    public Pose scaled(double kx, double ky, double kz) {
        return new Pose(at, turn, new Vector3f(size).mul((float) kx, (float) ky, (float) kz));
    }

    /** Shrunk to nothing where it is. */
    public Pose gone() {
        return new Pose(at, turn, new Vector3f(NOTHING));
    }

    /** Between this (t = 0) and to (t = 1), as the client moves a display: straight, the turn the short way round. */
    public Pose mix(Pose to, float t) {
        return new Pose(new Vector3f(at).lerp(to.at, t), new Quaternionf(turn).slerp(to.turn, t), new Vector3f(size).lerp(to.size, t));
    }
}
