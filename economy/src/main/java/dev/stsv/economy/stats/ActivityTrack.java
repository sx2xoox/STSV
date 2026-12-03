package dev.stsv.economy.stats;

import java.util.ArrayList;
import java.util.List;

/**
 * One online player's minutes, active or AFK (관리자 성적). Pure: the tracker feeds it position samples (every 15 s) and
 * signals (actions as they happen), and asks for the minute's verdict once a minute.
 *
 * <p>A minute is ACTIVE when it had a real signal: own movement (see {@link #sample}), or an action (breaking/placing
 * a block, harvesting, fishing, a machine or container, a shop, chat, a command, an attack). Turning the view alone is
 * a weak signal: such minutes count as active only while the run of minutes without any real signal stays under
 * {@link #LOOK_CAP} minutes; once that run reaches the cap, every look-only minute of it is AFK (anti-AFK view
 * rotators). A minute with nothing at all is AFK.
 *
 * <p>An active minute goes to the {@link Work} with the most points in it (actions give points; ties: enum order),
 * {@link Work#OTHER} when no action named one (walking, chatting, looking around).
 */
public final class ActivityTrack {

    /** Blocks between two samples that count as having moved. */
    public static final double MOVE = 2.0;
    /** Degrees (yaw + pitch change) between two samples that count as having turned the view. */
    public static final double TURN = 10.0;
    /** Minutes in a row without a real signal after which looking around counts as AFK. */
    public static final int LOOK_CAP = 10;

    /**
     * Where the player (or, riding, the vehicle under them) was. input = movement keys held or pressed since the last
     * sample; strict = this client is known to send its input (modern client): on foot, movement then needs input too.
     * teleported = since the last sample (the distance is not walked).
     */
    public record Sample(String world, double x, double y, double z, float yaw, float pitch, boolean riding, boolean input,
                         boolean inWater, boolean strict, boolean teleported) {}

    /** One resolved minute (or part of one: seconds). */
    public record Minute(int seconds, boolean active, Work work) {}

    private Sample last;
    private boolean real, looked;
    private final double[] points = new double[Work.values().length];
    /** Minutes in a row without a real signal (idle or look-only). */
    private int quiet;
    /** Look-only minutes of the current quiet run, held until it is known whether the run reaches the cap. */
    private final List<Integer> held = new ArrayList<>();

    /**
     * Compares a sample with the last one. Moving counts only as the player's own movement:
     * <ul>
     *   <li>riding (boat, minecart, vehicle, horse): the vehicle moved AND the player pressed movement keys (a boat
     *   drifting on water or a minecart rolling with an idle rider is not active);</li>
     *   <li>on foot in or out of water: with movement keys (a modern client sends them);</li>
     *   <li>on foot from a client that sends no input (old versions through ViaVersion): moved and was not in water at
     *   either sample (water currents carry AFK players).</li>
     * </ul>
     * A teleport or a change of world is never movement. Returns whether it counted as movement.
     */
    public boolean sample(Sample s) {
        boolean moved = false;
        if (last != null && !s.teleported() && last.world().equals(s.world())) {
            double dx = s.x() - last.x(), dy = s.y() - last.y(), dz = s.z() - last.z();
            if (dx * dx + dy * dy + dz * dz >= MOVE * MOVE) {
                boolean own = s.riding() ? s.input()
                        : s.input() || !s.strict() && !s.inWater() && !last.inWater();
                if (own) {
                    moved = true;
                    real = true;
                }
            }
            if (turn(last.yaw(), s.yaw()) + Math.abs(s.pitch() - last.pitch()) >= TURN) looked = true;
        }
        last = s;
        return moved;
    }

    /** The smallest angle between two yaws (degrees). */
    static double turn(float a, float b) {
        double d = Math.abs(a - b) % 360;
        return d > 180 ? 360 - d : d;
    }

    /** An action of a kind (points toward the minute's work); null or 0 points: an action of no particular kind. */
    public void signal(Work w, double pts) {
        real = true;
        if (w != null && pts > 0) points[w.ordinal()] += pts;
    }

    /** An action of no particular kind (chat, a command, a click, an attack). */
    public void action() {
        real = true;
    }

    public boolean hadSignal() {
        return real;
    }

    /** Ends the current minute (seconds long) and returns the minutes now resolved (it, and held ones). */
    public List<Minute> endMinute(int seconds) {
        List<Minute> out = new ArrayList<>();
        if (seconds <= 0) {
            reset();
            return out;
        }
        if (real) {
            for (int h : held) out.add(new Minute(h, true, Work.OTHER));
            held.clear();
            quiet = 0;
            out.add(new Minute(seconds, true, dominant()));
        } else {
            quiet++;
            if (looked && quiet < LOOK_CAP) {
                held.add(seconds);
            } else {
                out.add(new Minute(seconds, false, null));
            }
            if (quiet >= LOOK_CAP && !held.isEmpty()) {
                for (int h : held) out.add(new Minute(h, false, null));
                held.clear();
            }
        }
        reset();
        return out;
    }

    /** Leaving (quit, a new day): the held look-only minutes of a run that stayed under the cap count as active. */
    public List<Minute> flush() {
        List<Minute> out = new ArrayList<>();
        for (int h : held) out.add(new Minute(h, true, Work.OTHER));
        held.clear();
        return out;
    }

    /** Forget the position (a new session: the first sample after it is not compared). */
    public void forgetPosition() {
        last = null;
    }

    private Work dominant() {
        Work best = Work.OTHER;
        double top = 0;
        for (Work w : Work.values()) {
            if (points[w.ordinal()] > top) {
                top = points[w.ordinal()];
                best = w;
            }
        }
        return best;
    }

    private void reset() {
        real = false;
        looked = false;
        java.util.Arrays.fill(points, 0);
    }
}
