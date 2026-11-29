package dev.stsv.core.minigame.parkour;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 오늘의 코스: a course strung together from the piece library ({@link Segments}), the same for everyone all day and new
 * every day at 05:00 KST. The day (KST, less five hours) seeds everything: the palette, which pieces in which order
 * (twenty-five of them, easy first, hard last, none twice), which way each turns (never back over an earlier piece). A
 * checkpoint on every piece's last pad. Pure.
 */
public final class DailyCourse {

    public static final String PREFIX = "daily-";
    public static final ZoneId KST = ZoneId.of("Asia/Seoul");
    public static final int RESET_HOUR = 5;
    /** Where the day's course is built (x, z of its start). */
    public static final int OX = 2400, OZ = 8192;
    static final int BASE_Y = 110;
    static final int PIECES = 25;
    private static final int[] TIERS = {1, 1, 1, 2, 1, 2, 2, 1, 2, 2, 1, 2, 3, 2, 2, 3, 2, 3, 3, 2, 3, 3, 3, 3, 3};

    private DailyCourse() {}

    /** The course day it is at this moment (KST, a day running from 05:00 to 05:00). */
    public static LocalDate dayOf(Instant now) {
        return LocalDateTime.ofInstant(now, KST).minusHours(RESET_HOUR).toLocalDate();
    }

    /** When the day after this one starts (05:00 KST). */
    public static Instant nextReset(LocalDate day) {
        return day.plusDays(1).atTime(RESET_HOUR, 0).atZone(KST).toInstant();
    }

    public static String id(LocalDate day) {
        return PREFIX + day.format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    /** The day a course id names, or null. */
    public static LocalDate dayOf(String id) {
        if (id == null || !id.startsWith(PREFIX)) return null;
        try {
            return LocalDate.parse(id.substring(PREFIX.length()), DateTimeFormatter.BASIC_ISO_DATE);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static long seed(LocalDate day) {
        long s = day.toEpochDay() * 0x9E3779B97F4A7C15L;
        return s ^ (s >>> 29) ^ 0x5354_5356_504BL;
    }

    /** The pieces of the day, in order (their ids). */
    public static List<String> plan(LocalDate day) {
        List<String> out = new ArrayList<>();
        for (Placed p : layout(day)) out.add(p.seg().id());
        return out;
    }

    /** A piece placed: which, along which frame. */
    record Placed(Segments.Seg seg, Frame frame) {}

    /** The day's tiers, a little shuffled: a neighbouring pair may swap (never the last three). */
    static int[] tiers(Random r) {
        int[] t = TIERS.clone();
        for (int i = 1; i < t.length - 3; i++) if (r.nextInt(3) == 0) {
            int x = t[i];
            t[i] = t[i + 1];
            t[i + 1] = x;
        }
        return t;
    }

    private static List<Placed> layout(LocalDate day) {
        Random r = new Random(seed(day));
        r.nextInt(Segments.THEMES.size());
        return place(r, null, null);
    }

    /**
     * Chooses (and with a draft, builds) the pieces: each from its tier, unused so far; then the turns (straight, left
     * or right, each piece's order drawn from the day's seed) found by trying them in turn and going back when the
     * course would run into itself, so every piece keeps clear of every other.
     */
    private static List<Placed> place(Random r, Draft d, Segments.Theme theme) {
        int[] tiers = tiers(r);
        List<Segments.Seg> seq = new ArrayList<>();
        for (int i = 0; i < PIECES; i++) {
            List<Segments.Seg> pool = new ArrayList<>();
            for (Segments.Seg s : Segments.ALL) if (s.tier() == tiers[i] && !seq.contains(s)) pool.add(s);
            seq.add(pool.get(r.nextInt(pool.size())));
        }
        int[][] orders = new int[PIECES][];
        for (int i = 0; i < PIECES; i++) {
            int side = r.nextBoolean() ? 1 : -1;
            orders[i] = r.nextInt(3) == 0 ? new int[]{side, 0, -side} : new int[]{0, side, -side};
        }
        List<int[]> rects = new ArrayList<>();
        rects.add(new int[]{-5, -3, 1, 3, BASE_Y - 6, BASE_Y + 12});
        List<Frame> frames = new ArrayList<>();
        Segments.Theme th = theme == null ? Segments.THEMES.getFirst() : theme;
        if (!search(0, new Frame(0, BASE_Y, 0, 0), seq, orders, rects, frames, th, new int[]{0}))
            throw new IllegalStateException("no layout");
        List<Placed> out = new ArrayList<>();
        for (int i = 0; i < PIECES; i++) {
            out.add(new Placed(seq.get(i), frames.get(i)));
            if (d != null) {
                Segments.Out o = seq.get(i).builder().build(new Segments.Ctx(d, frames.get(i), theme, (i + 1) + "구간"));
                Cell mid = o.exit().cells().get(4);
                if (i < PIECES - 1) d.checkpoint(mid.x(), mid.z(), o.next().yaw());
                else d.finish(mid.x(), mid.z(), o.next().yaw());
            }
        }
        return out;
    }

    private static boolean search(int i, Frame f, List<Segments.Seg> seq, int[][] orders, List<int[]> rects, List<Frame> frames, Segments.Theme th,
                                  int[] budget) {
        if (i == seq.size()) return true;
        if (++budget[0] > 4000) return false;
        Segments.Seg seg = seq.get(i);
        for (int q : orders[i]) {
            Frame g = q == 0 ? f : f.move(-2, 0, 0).turn(q).move(2, 0, 0);
            int[] fr = footprint(g, seg);
            boolean clear = true;
            for (int k = 0; k < rects.size() - 1 && clear; k++) if (overlap(rects.get(k), fr)) clear = false;
            if (!clear) continue;
            Draft scratch = new Draft();
            Segments.Out o = seg.builder().build(new Segments.Ctx(scratch, g, th, "x"));
            rects.add(fr);
            frames.add(g);
            if (search(i + 1, o.next(), seq, orders, rects, frames, th, budget)) return true;
            rects.removeLast();
            frames.removeLast();
        }
        return false;
    }

    /** The world rectangle {x1, z1, x2, z2} a piece covers, with a margin. */
    private static int[] footprint(Frame g, Segments.Seg seg) {
        Cell a = g.at(-3, 0, -seg.width() - 2), b = g.at(seg.length() + 1, 0, seg.width() + 2);
        return new int[]{Math.min(a.x(), b.x()), Math.min(a.z(), b.z()), Math.max(a.x(), b.x()), Math.max(a.z(), b.z()), g.oy() - 6, g.oy() + 12};
    }

    /** Overlapping in x and z, and less than ten blocks apart in height. */
    private static boolean overlap(int[] a, int[] b) {
        return a[0] <= b[2] && b[0] <= a[2] && a[1] <= b[3] && b[1] <= a[3] && a[4] <= b[5] + 10 && b[4] <= a[5] + 10;
    }

    /** The day's course. */
    public static Course build(LocalDate day) {
        Random r = new Random(seed(day));
        Segments.Theme theme = Segments.THEMES.get(r.nextInt(Segments.THEMES.size()));
        Draft d = new Draft();
        Blocks b = d.b;
        // the start: a round island with the day's sign
        Course.Stand start = d.pad("출발", -5, BASE_Y, -2, -1, 2, theme.pad());
        for (int x = -5; x <= -1; x++) for (int z = -2; z <= 2; z++) for (int k = 1; k <= 3 - Math.abs(z) / 2; k++) b.add(x, BASE_Y - k, z, theme.under());
        for (int z = -2; z <= 2; z += 4) b.set(-5, BASE_Y + 1, z, "lantern[hanging=false]");
        d.label(-5.4, BASE_Y + 3.3, 0.5, 90, "<#7fd4ff><b>오늘의 코스</b>\n<gray>" + day.getMonthValue() + "월 " + day.getDayOfMonth() + "일 · "
                + theme.name(), 1.4f);
        d.start(start, -3, 0, -90);
        place(r, d, theme);
        double low = Double.MAX_VALUE;
        for (Course.Step s : d.course("x", "", "", 1, 0, 0, 0, 0).route()) for (Cell c : s.to().cells()) low = Math.min(low, c.y());
        d.fallDrop(20);
        return d.course(id(day), "오늘의 코스", day.getMonthValue() + "월 " + day.getDayOfMonth() + "일 · " + theme.name(), 3, OX, OZ, low - 6,
                theme.time());
    }
}
