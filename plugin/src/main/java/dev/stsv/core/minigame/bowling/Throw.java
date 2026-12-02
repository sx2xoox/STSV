package dev.stsv.core.minigame.bowling;

/**
 * One ball: where across the lane it is let go (x), where it is aimed (radians off straight, + = to the right), how
 * fast (blocks/s) and its spin.
 */
public record Throw(double x, double angle, double speed, Spin spin) {

    /**
     * The curl of the ball near the pins: 왼쪽 휨 bends to the bowler's left, 오른쪽 휨 to their right, each 약 · 중 · 강
     * (level 1 · 2 · 3: that many times the pull of {@link Physics#HOOK}).
     */
    public enum Spin {
        LEFT_STRONG(-1, 3), LEFT_MEDIUM(-1, 2), LEFT_WEAK(-1, 1), STRAIGHT(0, 0), RIGHT_WEAK(1, 1), RIGHT_MEDIUM(1, 2), RIGHT_STRONG(1, 3);

        /** -1 left, 0 straight, 1 right */
        public final int side;
        /** 0 (straight), 1 약, 2 중, 3 강 */
        public final int level;

        Spin(int side, int level) {
            this.side = side;
            this.level = level;
        }

        /** The sideways pull in units of {@link Physics#HOOK}, signed (+ = right). */
        public int pull() {
            return side * level;
        }

        /** "left" · "straight" · "right": the hotbar item and the name's first half. */
        public String sideId() {
            return side < 0 ? "left" : side > 0 ? "right" : "straight";
        }

        public static Spin of(int side, int level) {
            if (side == 0) return STRAIGHT;
            for (Spin s : values()) if (s.side == Integer.signum(side) && s.level == Math.clamp(level, 1, 3)) return s;
            return STRAIGHT;
        }

        /**
         * The spin after a click on a side's item: another side's item picks that side at 약 (the straight one 직구);
         * the same side's again goes 약 → 중 → 강 → 약.
         */
        public Spin click(int clickedSide) {
            if (clickedSide == 0) return STRAIGHT;
            if (Integer.signum(clickedSide) != side) return of(clickedSide, 1);
            return of(side, level % 3 + 1);
        }
    }

    /** The same ball kept inside what a bowler can do (on the lane, within the aim's limits, a real speed). */
    public Throw legal() {
        return new Throw(Lane.releaseX(x), Lane.clampAim(angle), Math.clamp(speed, Lane.MIN_SPEED, Lane.MAX_SPEED), spin);
    }
}
