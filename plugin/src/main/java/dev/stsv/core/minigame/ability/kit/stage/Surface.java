package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * Where {@link StagePlayer} puts its displays: the match's world ({@link StageWorld}), or a recorder in a test (from
 * which the preview is drawn). It is told exactly what a client is told: an entity at a position with a transformation,
 * then new transformations with an interpolation time, moves with a teleport time, and the removal.
 */
public interface Surface {

    /** A display's transformation as sent: translation, (left) rotation, scale. */
    record Xf(Vector3f translation, Quaternionf rotation, Vector3f scale) {}

    /** Spawns sprite's display at pos with xf, for owner; it will be removed after life ticks at the latest. */
    Object spawn(UUID owner, Sprite sprite, V pos, Xf xf, int life);

    /** The display goes to xf over ticks (client interpolation). */
    void transform(Object handle, Xf xf, int ticks);

    /** The display's entity moves to pos over ticks (client teleport interpolation). */
    void move(Object handle, V pos, int ticks);

    /** The display now shows this model / these colours (null: as before). */
    void look(Object handle, Sprite sprite, String model, Tint tint);

    void remove(Object handle);
}
