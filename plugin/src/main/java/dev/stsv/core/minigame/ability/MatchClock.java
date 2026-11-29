package dev.stsv.core.minigame.ability;

/**
 * The phases of a 능력자 대전 match and when each ends, as plain numbers (unit-tested). The match ({@link Match}) calls
 * {@link #tick} once a game tick and acts on the phase it returns when it changes.
 *
 * <pre>
 * LOBBY    the waiting room: players join (nothing of theirs changes yet). It counts down while at least
 *          {@code min} are in; full or everyone ready shortens it to {@link #READY_TICKS}. Below min it waits.
 * REVEAL   everyone is in the arena; the slot machine picks each player's ability.
 * PREP     look around, one reroll; nobody can be hurt.
 * FIGHT    until one is left, or the time limit.
 * RESULTS  the winner, the MVP; then everyone goes home.
 * CLOSED   done.
 * </pre>
 */
public final class MatchClock {

    public enum Phase { LOBBY, REVEAL, PREP, FIGHT, RESULTS, CLOSED }

    /** The countdown once everyone is ready or the room is full. */
    public static final int READY_TICKS = 100;

    private final int lobbyTicks, revealTicks, prepTicks, fightTicks, resultTicks, min;
    private Phase phase = Phase.LOBBY;
    private int left;
    private long inPhase;

    public MatchClock(int lobbyTicks, int revealTicks, int prepTicks, int fightTicks, int resultTicks, int min) {
        this.lobbyTicks = lobbyTicks;
        this.revealTicks = revealTicks;
        this.prepTicks = prepTicks;
        this.fightTicks = fightTicks;
        this.resultTicks = resultTicks;
        this.min = Math.max(1, min);
        this.left = lobbyTicks;
    }

    public Phase phase() {
        return phase;
    }

    /** Ticks left in this phase (for FIGHT: until the time limit). */
    public int left() {
        return left;
    }

    /** Ticks spent in this phase. */
    public long inPhase() {
        return inPhase;
    }

    /**
     * One tick. players: how many are in (waiting, or alive while fighting); ready: whether all of them pressed ready
     * (or the room is full). Returns the phase after the tick.
     */
    public Phase tick(int players, boolean ready) {
        inPhase++;
        switch (phase) {
            case LOBBY -> {
                if (players < min) {
                    left = lobbyTicks;
                    return phase;
                }
                if (ready && left > READY_TICKS) left = READY_TICKS;
                if (--left <= 0) go(Phase.REVEAL, revealTicks);
            }
            case REVEAL -> {
                if (players < 2) go(Phase.RESULTS, resultTicks);
                else if (--left <= 0) go(Phase.PREP, prepTicks);
            }
            case PREP -> {
                if (players < 2) go(Phase.RESULTS, resultTicks);
                else if (--left <= 0) go(Phase.FIGHT, fightTicks);
            }
            case FIGHT -> {
                if (players < 2 || --left <= 0) go(Phase.RESULTS, resultTicks);
            }
            case RESULTS -> {
                if (--left <= 0) go(Phase.CLOSED, 0);
            }
            case CLOSED -> { }
        }
        return phase;
    }

    /** Straight to the results (an admin's stop, the match falling apart). */
    public void end() {
        if (phase != Phase.CLOSED && phase != Phase.RESULTS) go(Phase.RESULTS, resultTicks);
    }

    /** Skips the rest of the waiting room (an admin's start): the next tick starts the reveal if enough are in. */
    public void startNow() {
        if (phase == Phase.LOBBY) left = 1;
    }

    private void go(Phase p, int ticks) {
        phase = p;
        left = ticks;
        inPhase = 0;
    }

    /** "m:ss" for a number of ticks. */
    public static String clock(long ticks) {
        long s = Math.max(0, (ticks + 19) / 20);
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }
}
