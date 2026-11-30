package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.minigame.ability.kit.Vfx.Frame;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.joml.Quaternionf;

/**
 * Where an effect is played: the world point its local origin sits on and the turn of its local frame (x left, y up,
 * z forward) in the world. Shapes are built in the local frame; a Place puts them in front of whoever cast them.
 */
public record Place(V o, Quaternionf turn) {

    public Place {
        turn = new Quaternionf(turn).normalize();
    }

    /** At o, the frame level with the world: z south, x east, y up. */
    public static Place at(V o) {
        return new Place(o, new Quaternionf());
    }

    /** At a frame's origin, z along its forward, y its up (a player's aim, with any roll the frame carries). */
    public static Place of(Frame f) {
        return new Place(f.o(), Turn.basis(f.r().mul(-1), f.u(), f.f()));
    }

    /** At o looking along dir, level (no roll). */
    public static Place look(V o, V dir) {
        return of(Frame.look(o, dir));
    }

    /** At o facing dir's flat heading, upright (y stays the world's up): effects that stand on the floor. */
    public static Place facing(V o, V dir) {
        V f = dir.flat();
        return of(Frame.look(o, f.len() < 1e-6 ? new V(0, 0, 1) : f));
    }

    /** A local point in the world. */
    public V world(double x, double y, double z) {
        return o.add(Turn.apply(turn, new V(x, y, z)));
    }

    public Place moved(V to) {
        return new Place(to, turn);
    }
}
