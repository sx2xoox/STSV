package dev.stsv.core.minigame.bowling;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * The bot bowler: tries balls on a copy of the lane with the real {@link Physics} and takes the one that takes the
 * most pins on average when thrown with its own unsteady hand, then throws it with that hand.
 *
 * <p>Candidates: from a few places across the approach, at every standing pin (its middle and a little to either
 * side; with all ten up, round the head pin: the pockets), with each of nine hooks from hard left to hard right (the aim moved over by how
 * far the hook carries the ball), at two speeds. Each is rolled once as aimed; the best few are rolled again several
 * times with the level's miss, and the best on average wins. The levels differ only in the miss: where they let go,
 * the aim and the speed.</p>
 *
 * <p>Pure Java (the lane runs it off the main thread on a copy).</p>
 */
public final class Bot {

    public enum Level {
        EASY("easy", "쉬움", 0.55, Math.toRadians(2.3), 1.8),
        NORMAL("normal", "보통", 0.21, Math.toRadians(0.85), 0.9),
        HARD("hard", "어려움", 0.065, Math.toRadians(0.28), 0.4);

        public final String id;
        public final String label;
        /** its miss, one standard deviation: where it lets go (blocks), the aim (radians), the speed (blocks/s) */
        public final double xNoise, aimNoise, speedNoise;

        Level(String id, String label, double xNoise, double aimNoise, double speedNoise) {
            this.id = id;
            this.label = label;
            this.xNoise = xNoise;
            this.aimNoise = aimNoise;
            this.speedNoise = speedNoise;
        }

        public static Level of(String s) {
            if (s == null) return null;
            for (Level l : values()) if (l.id.equalsIgnoreCase(s) || l.label.equals(s)) return l;
            return null;
        }
    }

    static final double[] PLACES = {1.0, 2.5, 4.0};
    static final double[] SPEEDS = {11.5, 13.5};
    /** the hooks it tries: nine from the hardest left to the hardest right */
    static final double[] HOOKS = {-3, -2.25, -1.5, -0.75, 0, 0.75, 1.5, 2.25, 3};
    static final double[] POCKETS = {-0.42, -0.34, -0.26, 0.26, 0.34, 0.42};
    static final double[] SIDES = {-0.22, 0, 0.22};
    /** how many of the best balls are tried again with the miss, and how often each */
    static final int KEEP = 6, TRIES = 7;

    private record Scored(Throw ball, double pins) {}

    private Bot() {}

    /** The ball this level throws at these pins (its miss already in it). */
    public static Throw choose(Physics lane, Level level, Random rnd) {
        return miss(plan(lane, level, rnd), level, rnd);
    }

    /** The ball this level means to throw: the best on average under its own miss. */
    public static Throw plan(Physics lane, Level level, Random rnd) {
        List<Scored> ranked = new ArrayList<>();
        for (Throw t : candidates(lane)) ranked.add(new Scored(t, lane.copy().play(t)));
        ranked.sort(Comparator.comparingDouble(Scored::pins).reversed());
        Throw best = ranked.getFirst().ball();
        double bestMean = -1;
        // the same misses for every candidate, so they are compared fairly
        long seed = rnd.nextLong();
        for (int k = 0; k < Math.min(KEEP, ranked.size()); k++) {
            Throw t = ranked.get(k).ball();
            Random r = new Random(seed);
            double sum = ranked.get(k).pins();
            for (int i = 0; i < TRIES; i++) sum += lane.copy().play(miss(t, level, r));
            double mean = sum / (TRIES + 1);
            if (mean > bestMean) {
                bestMean = mean;
                best = t;
            }
        }
        return best;
    }

    /** The ball with this level's miss on it. */
    static Throw miss(Throw t, Level level, Random rnd) {
        return new Throw(t.x() + rnd.nextGaussian() * level.xNoise, t.angle() + rnd.nextGaussian() * level.aimNoise,
                t.speed() + rnd.nextGaussian() * level.speedNoise, t.hook()).legal();
    }

    /** How far sideways a ball with a hook of 1 thrown straight down the lane at this speed has gone when it reaches z. */
    static double carry(double speed, double z) {
        double x = 0, vx = 0, vz = speed, at = Lane.RELEASE_Z;
        while (at < z && vz > 1) {
            vx += Physics.HOOK * Physics.hook(at) * Math.min(1.5, vz / Physics.HOOK_SPEED) * Physics.DT;
            vz -= Physics.BALL_FRICTION * Physics.DT;
            x += vx * Physics.DT;
            at += vz * Physics.DT;
        }
        return x;
    }

    /** Every ball worth a try at the pins that stand. */
    static List<Throw> candidates(Physics lane) {
        List<double[]> targets = new ArrayList<>();
        if (lane.standing() == Lane.PINS) {
            for (double d : POCKETS) targets.add(new double[]{Lane.pinX(0) + d, Lane.pinZ(0)});
        } else {
            for (int i = 0; i < Lane.PINS; i++) {
                if (!lane.up(i)) continue;
                Physics.Body p = lane.pin(i);
                for (double d : SIDES) targets.add(new double[]{p.x + d, p.z});
            }
        }
        List<Throw> out = new ArrayList<>();
        for (double[] t : targets) {
            for (double x : PLACES) {
                for (double v : SPEEDS) {
                    for (double hook : HOOKS) {
                        double tx = t[0] - hook * carry(v, t[1] - Lane.BALL_R);
                        double angle = Math.atan2(tx - x, t[1] - Lane.RELEASE_Z);
                        if (Math.abs(angle) > Lane.MAX_AIM) continue;
                        out.add(new Throw(x, angle, v, hook));
                    }
                }
            }
        }
        if (out.isEmpty()) out.add(Throw.straight(Lane.WIDTH / 2, 0, 12.5));
        return out;
    }

    /** A whole game bowled by this level alone (for the tests' averages). */
    public static Score game(Level level, Random rnd) {
        Score score = new Score();
        Physics lane = new Physics();
        while (!score.done()) {
            if (score.fresh()) lane.rack();
            int pins = lane.play(choose(lane, level, rnd));
            lane.sweep();
            score.roll(pins);
        }
        return score;
    }
}
