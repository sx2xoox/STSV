package dev.stsv.core.minigame.parkour;

/** Times as the game shows them: 45.20, 2:05.35 (minutes when there are any), and seconds as 3 or 2.5. Pure. */
public final class ParkourTime {

    private ParkourTime() {}

    public static String format(long ms) {
        if (ms < 0) ms = 0;
        long cs = ms / 10;
        long m = cs / 6000, s = cs / 100 % 60, c = cs % 100;
        return m > 0 ? String.format("%d:%02d.%02d", m, s, c) : String.format("%d.%02d", s, c);
    }

    public static String seconds(long ms) {
        double s = Math.max(0, ms) / 1000.0;
        return s == Math.rint(s) ? String.valueOf((long) s) : String.format("%.1f", s);
    }
}
