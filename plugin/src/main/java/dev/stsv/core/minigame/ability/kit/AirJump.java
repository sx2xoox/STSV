package dev.stsv.core.minigame.ability.kit;

import org.bukkit.entity.Player;

/**
 * A second jump in the air, read from the player's own keys ({@link Player#getCurrentInput()}: no listener, no flight
 * toggle): a fresh press of jump while airborne fires once, landing charges it again. Holding jump through the take-off
 * never counts as the second press; only letting go and pressing again does.
 *
 * <pre>
 * private final AirJump air = new AirJump();
 * public void tick(long now) { if (air.poll(ctx.player())) leap(); }
 * </pre>
 */
public final class AirJump {

    /** Airborne ticks before a press counts (the take-off's own press is still held then, but a tap can be quick). */
    static final int MIN_AIR = 2;

    private boolean held, used;
    private int air;

    /** One tick of input: true when the second jump should happen now. */
    public boolean update(boolean jumpHeld, boolean onGround) {
        boolean fresh = jumpHeld && !held;
        held = jumpHeld;
        if (onGround) {
            used = false;
            air = 0;
            return false;
        }
        air++;
        if (!fresh || used || air < MIN_AIR) return false;
        used = true;
        return true;
    }

    /** Reads the player this tick (flying, gliding or riding never counts). */
    public boolean poll(Player p) {
        boolean ground = ((org.bukkit.entity.Entity) p).isOnGround() || p.isFlying() || p.isGliding() || p.isInsideVehicle() || p.isInWater();
        return update(p.getCurrentInput().isJump(), ground);
    }

    /** Gives the second jump back (a skill that throws its owner up can allow one more). */
    public void recharge() {
        used = false;
    }

    /** Is the second jump there to use? */
    public boolean ready() {
        return !used;
    }
}
