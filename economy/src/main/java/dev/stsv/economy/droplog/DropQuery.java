package dev.stsv.economy.droplog;

import dev.stsv.economy.land.log.Durations;

/**
 * The words after /관리자 드롭기록 <플레이어|여기>: a time with a unit (30m, 6h, 2d) and plain numbers (여기: the radius,
 * then the page; a player: the page). Pure.
 *
 * @param ms     how far back (-1: the whole kept period)
 * @param radius 여기 only
 * @param page   from 1
 * @param bad    a word that is neither (null: all fine)
 */
public record DropQuery(long ms, int radius, int page, String bad) {

    public static final int DEFAULT_RADIUS = 8;
    public static final int MAX_RADIUS = 64;

    public static DropQuery parse(String[] words, int from, boolean here) {
        long ms = -1;
        int radius = DEFAULT_RADIUS, page = 1;
        boolean radiusSet = false;
        for (int i = from; i < words.length; i++) {
            String w = words[i].trim();
            if (w.isEmpty()) continue;
            if (w.chars().allMatch(Character::isDigit) && w.length() <= 6) {
                int n = Integer.parseInt(w);
                if (here && !radiusSet) {
                    radius = Math.clamp(n, 1, MAX_RADIUS);
                    radiusSet = true;
                } else page = Math.max(1, n);
                continue;
            }
            long t = Durations.parse(w);
            if (t < 0) return new DropQuery(ms, radius, page, w);
            ms = t;
        }
        return new DropQuery(ms, radius, page, null);
    }

    /** The words that give this query back, for the next page's button (without the page). */
    public String words(boolean here) {
        StringBuilder b = new StringBuilder();
        if (here) b.append(radius);
        if (ms > 0) {
            if (!b.isEmpty()) b.append(' ');
            b.append(ms / 60_000L).append('m');
        }
        return b.toString();
    }
}
