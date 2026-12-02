package dev.stsv.core.minigame.bowling;

/**
 * One ball: where across the lane it is let go (x), where it is aimed (radians off straight, + = to the right), how
 * fast (blocks/s) and its spin.
 */
public record Throw(double x, double angle, double speed, Spin spin) {

    /** The curl of the ball near the pins: 왼쪽 휨 bends to the bowler's left, 오른쪽 휨 to their right. */
    public enum Spin {
        LEFT("left", -1), STRAIGHT("straight", 0), RIGHT("right", 1);

        public final String id;
        public final int side;

        Spin(String id, int side) {
            this.id = id;
            this.side = side;
        }
    }

    /** The same ball kept inside what a bowler can do (on the lane, within the aim's limits, a real speed). */
    public Throw legal() {
        return new Throw(Lane.releaseX(x), Lane.clampAim(angle), Math.clamp(speed, Lane.MIN_SPEED, Lane.MAX_SPEED), spin);
    }
}
