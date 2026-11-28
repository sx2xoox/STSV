package dev.stsv.core.minigame.alkkagi;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * The bot (혼자 하는 사람의 상대): tries shots on a copy of the board and takes the best, then misses a little by its level.
 *
 * <p>Candidates: each of its pieces at each of the other side's pieces it can reach in a straight line (the first thing
 * in the way is theirs), straight at the middle and a little to either side (a cut, to send the hit piece sideways),
 * at a few powers. Each is played out with {@link Physics} to the end and scored: their 궁 off wins outright, its own 궁
 * off loses outright (also both at once), their pieces off count by janggi's piece values, its own lost pieces count
 * a bit more, and what is left near the edge afterwards counts too (their 궁 near the edge is good, its own is bad).
 * The levels differ in how many targets they look at, how much they miss (aim and power) and how often they take a
 * worse shot than their best. 어려움 also replays its best few with its own miss and keeps the one that holds up.</p>
 *
 * <p>Pure Java (the game runs it off the main thread on a copy).</p>
 */
public final class Bot {

    public enum Level {
        EASY("easy", "쉬움", 10, Math.toRadians(6.0), 0.14, 0.35),
        NORMAL("normal", "보통", 28, Math.toRadians(2.4), 0.07, 0.10),
        HARD("hard", "어려움", 64, Math.toRadians(0.8), 0.03, 0.0);

        public final String id;
        public final String label;
        /** how many (piece, target) pairs it looks at, the nearest first */
        final int pairs;
        /** its miss: aim (radians) and power, one standard deviation */
        public final double aimNoise, powerNoise;
        /** how often it takes one of its top five instead of the best */
        final double sloppy;

        Level(String id, String label, int pairs, double aimNoise, double powerNoise, double sloppy) {
            this.id = id;
            this.label = label;
            this.pairs = pairs;
            this.aimNoise = aimNoise;
            this.powerNoise = powerNoise;
            this.sloppy = sloppy;
        }

        public static Level of(String s) {
            if (s == null) return null;
            for (Level l : values()) if (l.id.equalsIgnoreCase(s) || l.label.equals(s)) return l;
            return null;
        }
    }

    /** A flick: the piece, the angle (radians, 0 = +x, π/2 = +z), the power 0..1; and what the bot thought of it. */
    public record Shot(int piece, double angle, double power, double score) {}

    static final double[] POWERS = {0.5, 0.72, 0.95};
    /** the cuts: how far off the middle the line passes, as a share of the two radii */
    static final double[] CUTS = {0, -0.55, 0.55};

    private Bot() {}

    /** The shot this level plays for side me on this board (its miss already in it). */
    public static Shot choose(Match match, Piece.Side me, Level level, Random rnd) {
        List<Shot> ranked = rank(match, me, level.pairs);
        if (ranked.isEmpty()) return fallback(match, me, rnd);
        Shot pick = ranked.getFirst();
        if (level == Level.HARD) pick = steady(match, me, ranked.subList(0, Math.min(5, ranked.size())), level, rnd);
        else if (ranked.size() > 1 && rnd.nextDouble() < level.sloppy) pick = ranked.get(1 + rnd.nextInt(Math.min(4, ranked.size() - 1)));
        return miss(pick, level, rnd);
    }

    /** The shot with this level's miss on it. */
    static Shot miss(Shot s, Level level, Random rnd) {
        double angle = s.angle() + rnd.nextGaussian() * level.aimNoise;
        double power = Math.clamp(s.power() + rnd.nextGaussian() * level.powerNoise, 0.15, 1.0);
        return new Shot(s.piece(), angle, power, s.score());
    }

    /** Every candidate shot, played out and scored, the best first. */
    public static List<Shot> rank(Match match, Piece.Side me, int maxPairs) {
        Physics ph = match.physics();
        record Pair(int a, int b, double d) {}
        List<Pair> pairs = new ArrayList<>();
        for (int a = 0; a < match.size(); a++) {
            if (match.side(a) != me || !match.on(a)) continue;
            Physics.Body pa = ph.body(a);
            for (int b = 0; b < match.size(); b++) {
                if (match.side(b) == me || !match.on(b)) continue;
                Physics.Body pb = ph.body(b);
                double dx = pb.x - pa.x, dz = pb.z - pa.z, d = Math.hypot(dx, dz);
                if (d < 1e-6) continue;
                double[] hit = ph.firstContact(a, dx / d, dz / d, 40);
                if ((int) hit[1] < 0 || match.side((int) hit[1]) == me) continue;
                // the 궁 first among equals: it is the game
                double rank = d - (match.kind(b) == Piece.Kind.KING ? 3 : 0) - match.kind(b).value * 0.05;
                pairs.add(new Pair(a, b, rank));
            }
        }
        pairs.sort(Comparator.comparingDouble(Pair::d));
        List<Shot> out = new ArrayList<>();
        for (Pair p : pairs.subList(0, Math.min(maxPairs, pairs.size()))) {
            Physics.Body pa = ph.body(p.a()), pb = ph.body(p.b());
            double dx = pb.x - pa.x, dz = pb.z - pa.z, d = Math.hypot(dx, dz);
            double base = Math.atan2(dz, dx);
            for (double cut : CUTS) {
                double off = Math.asin(Math.clamp(cut * (pa.r + pb.r) / d, -1, 1));
                for (double power : POWERS) {
                    double angle = base + off;
                    out.add(new Shot(p.a(), angle, power, score(match, me, p.a(), angle, power)));
                }
            }
        }
        out.sort(Comparator.comparingDouble(Shot::score).reversed());
        return out;
    }

    /** Plays the shot out on a copy and scores where it leaves the board. */
    public static double score(Match match, Piece.Side me, int piece, double angle, double power) {
        Match m = match.copy();
        if (!m.shoot(me, piece, angle, power)) return -1e9;
        m.physics().run();
        return evaluate(match, m, me);
    }

    /** How good the board after is for me, compared with before. */
    static double evaluate(Match before, Match after, Piece.Side me) {
        Piece.Side them = me.other();
        Match.Result r = Match.judge(me, !after.kingOn(me), !after.kingOn(them));
        if (r == Match.wins(them)) return -100_000;
        if (r == Match.wins(me)) return 100_000;
        double s = 0;
        Physics ph = after.physics();
        for (int i = 0; i < after.size(); i++) {
            boolean lost = before.on(i) && !after.on(i);
            Piece.Kind k = after.kind(i);
            if (after.side(i) == them) {
                if (lost) s += (k.value + 2) * 10;
                else if (k == Piece.Kind.KING) s += Math.max(0, 2.5 - edge(ph, i)) * 30;
            } else {
                if (lost) s -= (k.value + 2) * 12;
                else {
                    double e = edge(ph, i);
                    if (k == Piece.Kind.KING) s -= Math.max(0, 2.5 - e) * 60;
                    else s -= Math.max(0, 0.9 - e) * (k.value + 2) * 6;
                }
            }
        }
        return s;
    }

    /** How far the piece's centre is from the nearest edge (blocks). */
    static double edge(Physics ph, int id) {
        Physics.Body b = ph.body(id);
        return Math.min(Math.min(b.x - ph.minX, ph.maxX - b.x), Math.min(b.z - ph.minZ, ph.maxZ - b.z));
    }

    /** 어려움: of its best few, the one whose average over a few of its own misses is best. */
    private static Shot steady(Match match, Piece.Side me, List<Shot> top, Level level, Random rnd) {
        Shot best = top.getFirst();
        double bestAvg = -Double.MAX_VALUE;
        for (Shot s : top) {
            double sum = s.score();
            for (int k = 0; k < 3; k++) {
                Shot m = miss(s, level, rnd);
                sum += score(match, me, m.piece(), m.angle(), m.power());
            }
            double avg = sum / 4;
            if (avg > bestAvg) {
                bestAvg = avg;
                best = s;
            }
        }
        return best;
    }

    /** Nothing in a straight line: the piece nearest to one of theirs, gently toward it. */
    private static Shot fallback(Match match, Piece.Side me, Random rnd) {
        Physics ph = match.physics();
        int bestA = -1;
        double bestD = Double.MAX_VALUE, angle = rnd.nextDouble() * Math.PI * 2;
        for (int a = 0; a < match.size(); a++) {
            if (match.side(a) != me || !match.on(a)) continue;
            if (bestA < 0) bestA = a;
            for (int b = 0; b < match.size(); b++) {
                if (match.side(b) == me || !match.on(b)) continue;
                double dx = ph.body(b).x - ph.body(a).x, dz = ph.body(b).z - ph.body(a).z, d = Math.hypot(dx, dz);
                if (d < bestD) {
                    bestD = d;
                    bestA = a;
                    angle = Math.atan2(dz, dx);
                }
            }
        }
        return new Shot(bestA, angle, 0.45, 0);
    }
}
