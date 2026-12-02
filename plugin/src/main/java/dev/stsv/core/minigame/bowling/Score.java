package dev.stsv.core.minigame.bowling;

import java.util.ArrayList;
import java.util.List;

/**
 * One bowler's score sheet: ten frames by the usual ten-pin rules. A strike counts ten plus the next two balls, a spare
 * ten plus the next one; the tenth frame gives a third ball after a strike or a spare; 300 is the most. Pure Java.
 *
 * <p>The sheet also says what the lane must do: which frame and ball is next ({@link #frame()}, {@link #ball()}) and
 * whether all ten pins are set for it ({@link #fresh()}).</p>
 */
public final class Score {

    public static final int FRAMES = 10, PERFECT = 300;

    /** What a ball was, for the lane's cheer. */
    public enum Mark { STRIKE, SPARE, OPEN }

    /** the pins of every ball thrown, frame by frame (frame 10 up to three) */
    private final int[][] balls = new int[FRAMES][3];
    private final int[] thrown = new int[FRAMES];
    private int frame;
    private boolean left;
    private int streak, bestStreak;

    public Score copy() {
        Score s = new Score();
        for (int f = 0; f < FRAMES; f++) {
            System.arraycopy(balls[f], 0, s.balls[f], 0, 3);
            s.thrown[f] = thrown[f];
        }
        s.frame = frame;
        s.left = left;
        s.streak = streak;
        s.bestStreak = bestStreak;
        return s;
    }

    /** All ten frames are bowled (or the bowler left). */
    public boolean done() {
        return left || frame >= FRAMES;
    }

    /** All ten frames really bowled: only such a game counts for the records. */
    public boolean complete() {
        return frame >= FRAMES;
    }

    /** The bowler left: the frames not bowled stay empty (0). */
    public void leave() {
        left = true;
    }

    public boolean left() {
        return left;
    }

    /** The frame being bowled, 0..9 (10 when done). */
    public int frame() {
        return frame;
    }

    /** The ball of the frame that is next: 0, 1, or 2 (the tenth frame's third). */
    public int ball() {
        return frame >= FRAMES ? 0 : thrown[frame];
    }

    /** How many pins stand for the next ball. */
    public int pinsUp() {
        if (frame >= FRAMES) return 0;
        int n = thrown[frame];
        if (n == 0) return 10;
        int[] b = balls[frame];
        if (frame < FRAMES - 1) return 10 - b[0];
        if (n == 1) return b[0] == 10 ? 10 : 10 - b[0];
        // the tenth's third ball: after two strikes or a spare all ten, after a strike and a count the rest
        if (b[0] == 10) return b[1] == 10 ? 10 : 10 - b[1];
        return 10;
    }

    /**
     * Is the next ball at a new rack: a frame's first ball, or a bonus ball of the tenth after a strike (or two) or a
     * spare? (After a strike and a miss in the tenth all ten still stand, but it is the same rack: taking them then is a spare.)
     */
    public boolean fresh() {
        if (frame >= FRAMES) return false;
        int n = thrown[frame];
        if (n == 0) return true;
        if (frame < FRAMES - 1) return false;
        int[] b = balls[frame];
        if (n == 1) return b[0] == 10;
        return (b[0] == 10 && b[1] == 10) || (b[0] < 10 && b[0] + b[1] == 10);
    }

    /**
     * A ball that took this many pins. Returns what it was (a strike, a spare, neither). After it {@link #frame()} and
     * {@link #ball()} say what comes next; {@link #frameOver} whether the bowler's turn ended with it.
     */
    public Mark roll(int pins) {
        if (done()) throw new IllegalStateException("the game is over");
        int up = pinsUp();
        if (pins < 0 || pins > up) throw new IllegalArgumentException(pins + " of " + up);
        int n = thrown[frame];
        Mark mark;
        if (fresh()) mark = pins == 10 ? Mark.STRIKE : Mark.OPEN;
        else mark = pins == up ? Mark.SPARE : Mark.OPEN;
        balls[frame][n] = pins;
        thrown[frame] = n + 1;
        if (mark == Mark.STRIKE) bestStreak = Math.max(bestStreak, ++streak);
        else streak = 0;
        lastOver = false;
        if (frame < FRAMES - 1) {
            if (mark == Mark.STRIKE || n == 1) next();
        } else {
            int[] b = balls[frame];
            boolean third = b[0] == 10 || (n >= 1 && b[0] + b[1] == 10);
            if (n == 2 || (n == 1 && !third)) next();
        }
        return mark;
    }

    private boolean lastOver;

    private void next() {
        frame++;
        lastOver = true;
    }

    /** Did the last ball end the bowler's frame (the next bowler is up)? */
    public boolean frameOver() {
        return lastOver;
    }

    /** Strikes in a row up to the last ball. */
    public int streak() {
        return streak;
    }

    public int bestStreak() {
        return bestStreak;
    }

    /** Every ball in order. */
    private List<Integer> flat() {
        List<Integer> out = new ArrayList<>();
        for (int f = 0; f < FRAMES; f++) for (int k = 0; k < thrown[f]; k++) out.add(balls[f][k]);
        return out;
    }

    /**
     * A frame's own score (its pins and its bonus), or -1 while it is not settled (not bowled out, or its bonus balls
     * are still to come).
     */
    public int frameScore(int f) {
        if (f < 0 || f >= FRAMES) return -1;
        int[] b = balls[f];
        int n = thrown[f];
        if (f == FRAMES - 1) {
            if (frame < FRAMES) return left && n > 0 ? b[0] + b[1] + b[2] : -1;
            return b[0] + b[1] + b[2];
        }
        if (n == 0) return -1;
        boolean strike = b[0] == 10;
        if (!strike && n < 2) return left ? b[0] : -1;
        // the balls after this frame
        List<Integer> after = new ArrayList<>();
        for (int g = f + 1; g < FRAMES && after.size() < 2; g++) for (int k = 0; k < thrown[g] && after.size() < 2; k++) after.add(balls[g][k]);
        int need = strike ? 2 : b[0] + b[1] == 10 ? 1 : 0;
        if (after.size() < need && !left) return -1;
        int sum = strike ? 10 : b[0] + b[1];
        for (int k = 0; k < Math.min(need, after.size()); k++) sum += after.get(k);
        return sum;
    }

    /** The running total up to and with frame f, or -1 while a frame up to there is not settled. */
    public int running(int f) {
        int sum = 0;
        for (int g = 0; g <= f; g++) {
            int s = frameScore(g);
            if (s < 0) return -1;
            sum += s;
        }
        return sum;
    }

    /** The score so far: every ball's pins and every bonus already earned. At the end, the game's score. */
    public int total() {
        int sum = 0;
        List<Integer> all = flat();
        int at = 0;
        for (int f = 0; f < FRAMES; f++) {
            int n = thrown[f];
            int[] b = balls[f];
            if (n == 0) break;
            if (f == FRAMES - 1) {
                sum += b[0] + b[1] + b[2];
                break;
            }
            boolean strike = b[0] == 10;
            sum += b[0] + (n > 1 ? b[1] : 0);
            int need = strike ? 2 : (n == 2 && b[0] + b[1] == 10) ? 1 : 0;
            for (int k = 0; k < need && at + n + k < all.size(); k++) sum += all.get(at + n + k);
            at += n;
        }
        return sum;
    }

    public int strikes() {
        int s = 0;
        for (int f = 0; f < FRAMES; f++) {
            int[] b = balls[f];
            int n = thrown[f];
            if (f < FRAMES - 1) {
                if (n > 0 && b[0] == 10) s++;
            } else {
                if (n > 0 && b[0] == 10) s++;
                if (n > 1 && b[1] == 10 && b[0] == 10) s++;
                if (n > 2 && b[2] == 10 && ((b[0] == 10 && b[1] == 10) || (b[0] < 10 && b[0] + b[1] == 10))) s++;
            }
        }
        return s;
    }

    public int spares() {
        int s = 0;
        for (int f = 0; f < FRAMES; f++) {
            int[] b = balls[f];
            int n = thrown[f];
            if (n > 1 && b[0] < 10 && b[0] + b[1] == 10) s++;
            if (f == FRAMES - 1 && n > 2 && b[0] == 10 && b[1] < 10 && b[1] + b[2] == 10) s++;
        }
        return s;
    }

    public boolean perfect() {
        return complete() && total() == PERFECT;
    }

    /**
     * A frame's marks as an alley writes them, a sign a ball: X a strike, / a spare, - nothing, else the count. Balls
     * not thrown yet are left out ("" for a frame not begun).
     */
    public String marks(int f) {
        if (f < 0 || f >= FRAMES) return "";
        int[] b = balls[f];
        int n = thrown[f];
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < n; k++) {
            boolean freshRack;
            if (k == 0) freshRack = true;
            else if (f < FRAMES - 1) freshRack = false;
            else if (k == 1) freshRack = b[0] == 10;
            else freshRack = (b[0] == 10 && b[1] == 10) || (b[0] < 10 && b[0] + b[1] == 10);
            if (freshRack && b[k] == 10) sb.append('X');
            else if (!freshRack && b[k - 1] + b[k] == 10) sb.append('/');
            else if (b[k] == 0) sb.append('-');
            else sb.append(b[k]);
        }
        return sb.toString();
    }
}
