package dev.stsv.core.minigame.alkkagi;

import java.util.List;

/**
 * One game of 장기알까기 without the world: the 32 discs on the board ({@link Physics}), whose they are, whose turn it is,
 * and the rules. No Bukkit types.
 *
 * <h2>Rules</h2>
 * <ul>
 *   <li>초 moves first; turns alternate. A turn is one flick of one of your own pieces that is still on the board.</li>
 *   <li>A turn ends when everything has stopped. Then: if your last piece went off (even together with their last) you
 *   lose; else if their last went off you win. The 궁 is only the biggest, heaviest piece: losing it ends nothing.</li>
 *   <li>A turn not taken in time is skipped; {@link #FORFEIT_TIMEOUTS} skipped in a row lose the game (nobody there).</li>
 *   <li>After {@link #maxTurns} turns the side with more pieces left wins; the same number is a draw.</li>
 * </ul>
 */
public final class Match {

    public enum Result { NONE, CHO_WINS, HAN_WINS, DRAW }

    /** Skipped turns in a row that lose the game. */
    public static final int FORFEIT_TIMEOUTS = 3;
    /** The board's surface reaches this far past the outer lines (blocks): half a tile. */
    public static final double MARGIN = 0.5;

    private final Physics physics;
    private final Piece.Side[] sides;
    private final Piece.Kind[] kinds;
    private final int maxTurns;
    private Piece.Side turn = Piece.Side.CHO;
    private int turnNo = 1;
    private final int[] skipped = new int[2];

    /** The standard opening (intersection (file, rank) at (x, z) = (file, rank)). */
    public Match(int maxTurns) {
        this(Piece.layout(), maxTurns);
    }

    public Match(List<Piece.Start> layout, int maxTurns) {
        this.maxTurns = maxTurns;
        physics = new Physics(-MARGIN, Piece.FILES - 1 + MARGIN, -MARGIN, Piece.RANKS - 1 + MARGIN);
        sides = new Piece.Side[layout.size()];
        kinds = new Piece.Kind[layout.size()];
        for (Piece.Start s : layout) {
            Physics.Body b = physics.add(s.file(), s.rank(), s.kind().radius, s.kind().mass);
            sides[b.id] = s.side();
            kinds[b.id] = s.kind();
        }
    }

    private Match(Match o) {
        physics = o.physics.copy();
        sides = o.sides;
        kinds = o.kinds;
        maxTurns = o.maxTurns;
        turn = o.turn;
        turnNo = o.turnNo;
        skipped[0] = o.skipped[0];
        skipped[1] = o.skipped[1];
    }

    public Match copy() {
        return new Match(this);
    }

    public Physics physics() {
        return physics;
    }

    public int size() {
        return sides.length;
    }

    public Piece.Side side(int id) {
        return sides[id];
    }

    public Piece.Kind kind(int id) {
        return kinds[id];
    }

    public Piece.Side turn() {
        return turn;
    }

    public int turnNo() {
        return turnNo;
    }

    public int maxTurns() {
        return maxTurns;
    }

    public boolean on(int id) {
        return physics.body(id).on;
    }

    /** Can this side flick this piece now (theirs, still on the board, their turn, nothing moving)? */
    public boolean canShoot(Piece.Side who, int id) {
        return id >= 0 && id < size() && who == turn && sides[id] == who && on(id) && physics.stopped();
    }

    /** Pieces of a side still on the board. */
    public int left(Piece.Side s) {
        int n = 0;
        for (int i = 0; i < size(); i++) if (sides[i] == s && on(i)) n++;
        return n;
    }

    /** The side's 궁 is on the board. */
    public boolean kingOn(Piece.Side s) {
        int k = king(s);
        return k >= 0 && on(k);
    }

    public int king(Piece.Side s) {
        for (int i = 0; i < size(); i++) if (sides[i] == s && kinds[i] == Piece.Kind.KING) return i;
        return -1;
    }

    /**
     * Flicks a piece at power 0..1 toward the angle (radians; 0 = +x, π/2 = +z). Returns false (and does nothing) when
     * it is not this side's to flick now.
     */
    public boolean shoot(Piece.Side who, int id, double angle, double power) {
        if (!canShoot(who, id)) return false;
        double v = Physics.flickSpeed(power, kinds[id].mass);
        physics.flick(id, Math.cos(angle) * v, Math.sin(angle) * v);
        skipped[who.ordinal()] = 0;
        return true;
    }

    /** The shot is over (everything stopped): who won by it, if anyone. */
    public Result judge(Piece.Side shooter) {
        return judge(shooter, left(shooter) == 0, left(shooter.other()) == 0);
    }

    /** The rule itself: a side with nothing left loses (both emptied by one shot: the shooter loses). */
    public static Result judge(Piece.Side shooter, boolean ownAllOff, boolean theirAllOff) {
        if (ownAllOff) return wins(shooter.other());
        if (theirAllOff) return wins(shooter);
        return Result.NONE;
    }

    public static Result wins(Piece.Side s) {
        return s == Piece.Side.CHO ? Result.CHO_WINS : Result.HAN_WINS;
    }

    public static Piece.Side winner(Result r) {
        return r == Result.CHO_WINS ? Piece.Side.CHO : r == Result.HAN_WINS ? Piece.Side.HAN : null;
    }

    /** The next turn (after a shot with no winner). Returns the result when the turn limit ends the game. */
    public Result next() {
        turn = turn.other();
        turnNo++;
        if (turnNo > maxTurns) return byCount();
        return Result.NONE;
    }

    /** The turn ran out: skipped. Returns the result when that was one too many (the side that let it run out loses). */
    public Result timeout() {
        Piece.Side who = turn;
        if (++skipped[who.ordinal()] >= FORFEIT_TIMEOUTS) return wins(who.other());
        return next();
    }

    public int skipped(Piece.Side s) {
        return skipped[s.ordinal()];
    }

    /** More pieces left wins; the same is a draw. */
    public Result byCount() {
        int c = left(Piece.Side.CHO), h = left(Piece.Side.HAN);
        return c > h ? Result.CHO_WINS : h > c ? Result.HAN_WINS : Result.DRAW;
    }

    /**
     * The side's piece a ray points at: from the eye (ex, ey, ez) along the unit direction (dx, dy, dz), the board's top
     * at height 0, a piece as a short upright cylinder ({@code height} tall). The nearest piece the ray passes within its
     * radius plus {@code slack}; -1 for none.
     */
    public int pick(Piece.Side who, double ex, double ey, double ez, double dx, double dy, double dz, double height, double slack) {
        int best = -1;
        double bestT = Double.MAX_VALUE;
        for (int i = 0; i < size(); i++) {
            if (sides[i] != who || !on(i)) continue;
            Physics.Body b = physics.body(i);
            // where along the ray it passes closest to the piece's middle (half its height)
            double cx = b.x - ex, cy = height / 2 - ey, cz = b.z - ez;
            double t = cx * dx + cy * dy + cz * dz;
            if (t <= 0) continue;
            double px = ex + dx * t - b.x, py = ey + dy * t - height / 2, pz = ez + dz * t - b.z;
            double flat = Math.hypot(px, pz);
            if (flat > b.r + slack || Math.abs(py) > height / 2 + slack + 0.25) continue;
            if (t < bestT) {
                bestT = t;
                best = i;
            }
        }
        return best;
    }
}
