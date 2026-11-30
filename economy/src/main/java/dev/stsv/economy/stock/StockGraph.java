package dev.stsv.economy.stock;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The candle chart in the /주식 company window, drawn into the window title with the resource pack font
 * "economy:stockgraph" (tools/assetgen/economy_stockgraph.py makes it): bars 1..H pixels tall for every
 * top row, as a 5 px body and a 1 px wick, red (up) or blue (down), the Korean way; a dashed line at the
 * last price with a tag showing it at the right end; spaces that move the pen by powers of two. No client
 * mod: it is text. Pure (unit-tested).
 */
public final class StockGraph {

    /** Chart height in pixels, its top row in the window, the title's starting x. */
    public static final int H = 32, TOP = 20, ORIGIN = 8;
    /** Candles: set s (0 up body, 1 up wick, 2 down body, 3 down wick), top t, height h -> BASE + (s*H + t)*H + h-1 */
    public static final int BASE = 0xE000, SPACE = 0xF000;
    /** The last price: dash EXTRA + (up ? 0 : 32) + row, tag column EXTRA + 64 + (up ? 0 : 32) + top, digit EXTRA + 0x100 + top*16 + d */
    public static final int EXTRA = 0xF100;
    public static final String FONT = "economy:stockgraph";

    /** Candles from LEFT to RIGHT (exclusive); the price tag ends at TAG_RIGHT (exclusive), inside the screen. */
    public static final int LEFT = 12, RIGHT = 140, TAG_RIGHT = 167;
    /** Body width, tag height. */
    public static final int BODY = 5, TAG_H = 7;

    private StockGraph() {}

    public record Candle(double open, double high, double low, double close) {}

    public static char glyph(boolean up, boolean wick, int top, int height) {
        int s = (up ? 0 : 2) + (wick ? 1 : 0);
        int t = Math.clamp(top, 0, H - 1);
        int h = Math.clamp(height, 1, H - t);
        return (char) (BASE + (s * H + t) * H + h - 1);
    }

    /** Glyph advance: width + 1 (a body is 5 px, a wick 1 px). */
    static int advance(boolean wick) {
        return wick ? 2 : BODY + 1;
    }

    static char dash(boolean up, int row) {
        return (char) (EXTRA + (up ? 0 : 32) + Math.clamp(row, 0, H - 1));
    }

    static char tagColumn(boolean up, int top) {
        return (char) (EXTRA + 64 + (up ? 0 : 32) + Math.clamp(top, 0, H - TAG_H));
    }

    static char digit(char ch, int top) {
        return (char) (EXTRA + 0x100 + Math.clamp(top, 0, H - 5) * 16 + digitIndex(ch));
    }

    /** 0..9, then , % + - . (the font's DIGIT order). */
    static int digitIndex(char ch) {
        return switch (ch) {
            case ',' -> 10;
            case '%' -> 11;
            case '+' -> 12;
            case '-' -> 13;
            case '.' -> 14;
            default -> ch - '0';
        };
    }

    /** Advance of a tag character: a digit is 3 px, the comma and the point 1 px, plus 1. */
    static int digitAdvance(char ch) {
        return ch == ',' || ch == '.' ? 2 : 4;
    }

    // ------------------------------------------------------------------------------------------
    // The marks of the detailed chart (from MARKS): moving averages, grid, my average price, news, limits, labels
    // ------------------------------------------------------------------------------------------

    /** Glyphs from MARKS: 1 px dots (MA 5 gold, MA 20 violet, grid grey), my average's dash and tag column (gold),
     *  the news marker (3 x 3), the limit bars (5 x 2, up / down), grey label digits (as the tag's, 16 per top row). */
    public static final int MARKS = 0xF400;
    static final int MA_SHORT = MARKS, MA_LONG = MARKS + 0x20, GRID = MARKS + 0x40, AVG_DASH = MARKS + 0x60, AVG_TAG = MARKS + 0x80,
            NEWS = MARKS + 0xA0, LIMIT_UP = MARKS + 0xC0, LIMIT_DOWN = MARKS + 0xE0, LABEL = MARKS + 0x100;
    /** The news marker's and the limit bar's size. */
    static final int NEWS_H = 3, LIMIT_H = 2;
    /** The moving averages, in candles. */
    public static final int MA_SHORT_N = 5, MA_LONG_N = 20;

    static char mark(int base, int top, int height) {
        return (char) (base + Math.clamp(top, 0, H - height));
    }

    static char label(char ch, int top) {
        return (char) (LABEL + Math.clamp(top, 0, H - 5) * 16 + digitIndex(ch));
    }

    /**
     * What the detailed chart adds to the candles: `before` = earlier candles (only for the moving averages), my
     * average buy price (null when I hold none) and its text ("+12.3%"), the shown candles with news, and those that
     * closed at the day's limit (+1 상한가, -1 하한가).
     */
    public record Marks(List<Candle> before, Double average, String averageText, Set<Integer> news, Map<Integer, Integer> limits) {
        public static final Marks NONE = new Marks(List.of(), null, null, Set.of(), Map.of());
    }

    /** The moving average of n candles' closes ending at each candle of `all` (NaN until there are n). */
    static double[] movingAverage(List<Candle> all, int n) {
        double[] out = new double[all.size()];
        double sum = 0;
        for (int i = 0; i < all.size(); i++) {
            sum += all.get(i).close();
            if (i >= n) sum -= all.get(i - n).close();
            out[i] = i >= n - 1 ? sum / n : Double.NaN;
        }
        return out;
    }

    /** A pen that only moves right or left by spaces between glyphs. */
    private static final class Pen {
        final StringBuilder sb;
        int at = ORIGIN;

        Pen(StringBuilder sb) {
            this.sb = sb;
        }

        void put(int x, char glyph, int advance) {
            sb.append(space(x - at)).append(glyph);
            at = x + advance;
        }

        void text(int x, String text, int top, boolean grey) {
            for (char ch : text.toCharArray()) {
                put(x, grey ? label(ch, top) : digit(ch, top), digitAdvance(ch));
                x = at;
            }
        }
    }

    static int textWidth(String text) {
        int w = -1;
        for (char ch : text.toCharArray()) w += digitAdvance(ch);
        return w;
    }

    /**
     * The detailed chart of the company window: the candles (as {@link #title(List, int)}), plus faint grid lines at
     * the quarters, the 5- and 20-candle moving averages as dotted lines, my average buy price as a gold dashed line
     * with my return on a gold tag at the left, a gold marker over candles with news, a bar on candles that closed at
     * the limit, and the highest and lowest price of the view in grey next to their candles.
     */
    public static String title(List<Candle> candles, int slots, Marks marks) {
        if (candles.isEmpty()) return "";
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        int hiAt = 0, loAt = 0;
        for (int i = 0; i < candles.size(); i++) {
            Candle c = candles.get(i);
            if (c.low() < lo) {
                lo = c.low();
                loAt = i;
            }
            if (c.high() > hi) {
                hi = c.high();
                hiAt = i;
            }
        }
        double realLo = lo, realHi = hi;
        // my average price joins the view when it is near (within half the view's height), else it shows at an edge
        Double avg = marks.average();
        if (avg != null && avg > 0) {
            double band = Math.max(hi - lo, hi * MIN_BAND);
            if (avg > hi && avg - hi < band / 2) hi = avg;
            if (avg < lo && lo - avg < band / 2) lo = avg;
        }
        if (hi - lo < hi * MIN_BAND) {
            double mid = (hi + lo) / 2;
            lo = mid * (1 - MIN_BAND / 2);
            hi = mid * (1 + MIN_BAND / 2);
        }
        // a little room above and below for the labels and markers
        double pad = (hi - lo) * 0.16;
        lo -= pad;
        hi += pad;
        Candle last = candles.getLast();
        boolean lastUp = last.close() >= last.open();
        int lastRow = row(last.close(), lo, hi);
        String text = label(last.close());
        int tagLeft = TAG_RIGHT - tagWidth(text);
        int tagTop = Math.clamp(lastRow - TAG_H / 2, 0, H - TAG_H);
        int n = Math.max(slots, candles.size());
        int step = Math.max(BODY + 1, (RIGHT - LEFT) / n);
        int start = RIGHT - step * candles.size() + (step - BODY) / 2;

        StringBuilder sb = new StringBuilder("<white><font:" + FONT + ">");
        Pen pen = new Pen(sb);
        // (the window's picture draws the grid)
        // the last price's dashed line
        for (int x = LEFT; x + 3 <= tagLeft - 2; x += 5) pen.put(x, dash(lastUp, lastRow), 4);
        // my average price: gold dashes (none when it is off the view)
        int avgRow = -1;
        if (avg != null && avg > 0) {
            avgRow = row(avg, lo, hi);
            if (avg >= lo && avg <= hi) for (int x = LEFT + 2; x + 3 <= RIGHT; x += 6) pen.put(x, mark(AVG_DASH, avgRow, 1), 4);
            avgRow = Math.clamp(avgRow, 0, H - 1);
        }
        // moving averages: a dot in every pixel column between candle centres
        List<Candle> all = new ArrayList<>(marks.before());
        all.addAll(candles);
        int offset = marks.before().size();
        for (int[] ma : new int[][]{{MA_LONG_N, MA_LONG}, {MA_SHORT_N, MA_SHORT}}) {
            double[] v = movingAverage(all, ma[0]);
            for (int i = 1; i < candles.size(); i++) {
                double a = v[offset + i - 1], b = v[offset + i];
                if (Double.isNaN(a) || Double.isNaN(b)) continue;
                int x0 = start + (i - 1) * step + BODY / 2, x1 = start + i * step + BODY / 2;
                for (int x = x0; x < x1; x++) {
                    double p = a + (b - a) * (x - x0) / (double) (x1 - x0);
                    int r = row(p, lo, hi);
                    if (r < 0 || r >= H) continue;
                    pen.put(x, mark(ma[1], r, 1), 2);
                }
            }
        }
        // candles, with their news and limit marks
        for (int i = 0; i < candles.size(); i++) {
            Candle c = candles.get(i);
            boolean up = c.close() >= c.open();
            int x = start + i * step;
            int wTop = row(c.high(), lo, hi), wBottom = row(c.low(), lo, hi);
            pen.put(x + BODY / 2, glyph(up, true, wTop, wBottom - wTop + 1), advance(true));
            int bTop = row(Math.max(c.open(), c.close()), lo, hi), bBottom = row(Math.min(c.open(), c.close()), lo, hi);
            pen.put(x, glyph(up, false, bTop, bBottom - bTop + 1), advance(false));
            Integer limit = marks.limits().get(i);
            if (limit != null && limit != 0) {
                pen.put(x, mark(limit > 0 ? LIMIT_UP : LIMIT_DOWN, limit > 0 ? bTop - LIMIT_H - 1 : bBottom + 2, LIMIT_H), BODY + 1);
            }
            if (marks.news().contains(i)) {
                int top = Math.min(wTop, limit != null && limit > 0 ? bTop - LIMIT_H - 1 : wTop) - NEWS_H - 1;
                if (top < 0) top = wBottom + 2 + (limit != null && limit < 0 ? LIMIT_H + 1 : 0);
                pen.put(x + 1, mark(NEWS, top, NEWS_H), 4);
            }
        }
        // the view's highest and lowest price, grey, just above / below their candles (in the chart's margin)
        for (int k = 0; k < 2; k++) {
            boolean high = k == 0;
            int at = high ? hiAt : loAt;
            String t = label(high ? realHi : realLo);
            int w = textWidth(t);
            int cx = start + at * step + BODY / 2;
            int x = Math.clamp(cx - w / 2, LEFT, tagLeft - 3 - w);
            int r = row(high ? realHi : realLo, lo, hi);
            boolean marked = marks.news().contains(at) || marks.limits().containsKey(at);
            int top = high ? r - 6 - (marked ? NEWS_H + 1 : 0) : r + 2 + (marked ? NEWS_H + 1 : 0);
            if (top < 0 || top > H - 5) top = Math.clamp(top, 0, H - 5);
            if (Math.abs(top - tagTop) < 6 && x + w >= tagLeft - 2) continue;   // never over the price tag
            pen.text(x, t, top, true);
        }
        // my return on a gold tag at the left, at my average's row
        if (avgRow >= 0 && marks.averageText() != null && !marks.averageText().isEmpty()) {
            String t = marks.averageText();
            int w = textWidth(t) + 4, top = Math.clamp(avgRow - TAG_H / 2, 0, H - TAG_H);
            int left = ORIGIN;
            for (int x = left; x < left + w; x++) pen.put(x, mark(AVG_TAG, top, TAG_H), 2);
            pen.text(left + 2, t, top + 1, false);
        }
        // the price tag
        for (int x = tagLeft; x < TAG_RIGHT; x++) pen.put(x, tagColumn(lastUp, tagTop), 2);
        pen.text(tagLeft + 2, text, tagTop + 1, false);
        sb.append(space(ORIGIN - pen.at)).append("</font></white>");
        return sb.toString();
    }

    /** Chars that move the pen by px (positive right, negative left): +1 .. +128 = SPACE+1..+8, -1 .. -128 = SPACE+17..+24. */
    public static String space(int px) {
        StringBuilder sb = new StringBuilder();
        int left = Math.abs(px);
        for (int bit = 7; bit >= 0; bit--) {
            int v = 1 << bit;
            while (left >= v) {
                sb.append((char) (SPACE + (px > 0 ? 1 : 17) + bit));
                left -= v;
            }
        }
        return sb.toString();
    }

    /** The advance of a space char (for the font generator): SPACE+1+bit = +2^bit, SPACE+17+bit = -2^bit. */
    public static int spaceAdvance(char c) {
        int i = c - SPACE;
        return i >= 17 ? -(1 << (i - 17)) : 1 << (i - 1);
    }

    /** The smallest price range the chart shows, as a share of the price. */
    static final double MIN_BAND = 0.06;

    /** Pixel row (0 = top) of a price in a [lo, hi] chart. */
    static int row(double price, double lo, double hi) {
        if (hi - lo < 1e-9) return H / 2;
        return (int) Math.round((hi - price) / (hi - lo) * (H - 1));
    }

    /** The tag's text: the last price, whole, with thousands commas. */
    public static String label(double price) {
        return String.format(Locale.ROOT, "%,d", Math.round(price));
    }

    /** Tag width: 2 px either side of the text. */
    public static int tagWidth(String text) {
        int w = -1;
        for (char ch : text.toCharArray()) w += digitAdvance(ch);
        return w + 4;
    }

    /**
     * The chart as MiniMessage text for the start of a window title: candles right-aligned in `slots`
     * positions across the chart area, the last price as a dashed line and a tag; the pen ends back at
     * the title's start.
     */
    public static String title(List<Candle> candles, int slots) {
        if (candles.isEmpty()) return "";
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (Candle c : candles) {
            lo = Math.min(lo, c.low());
            hi = Math.max(hi, c.high());
        }
        if (hi - lo < hi * MIN_BAND) {      // a quiet chart: at least a 6% band, so a 1% wobble looks like one
            double mid = (hi + lo) / 2;
            lo = mid * (1 - MIN_BAND / 2);
            hi = mid * (1 + MIN_BAND / 2);
        }
        Candle last = candles.getLast();
        boolean lastUp = last.close() >= last.open();
        int lastRow = row(last.close(), lo, hi);
        String text = label(last.close());
        int tagLeft = TAG_RIGHT - tagWidth(text);
        int tagTop = Math.clamp(lastRow - TAG_H / 2, 0, H - TAG_H);

        StringBuilder sb = new StringBuilder("<white><font:" + FONT + ">");   // white: glyphs keep their own colours
        int pen = ORIGIN;
        // the last price's dashed line, under the candles: 3 px on, 2 off, up to the tag
        for (int x = LEFT; x + 3 <= tagLeft - 2; x += 5) {
            sb.append(space(x - pen)).append(dash(lastUp, lastRow));
            pen = x + 4;
        }
        int n = Math.max(slots, candles.size());
        int step = Math.max(BODY + 1, (RIGHT - LEFT) / n);
        int start = RIGHT - step * candles.size() + (step - BODY) / 2;
        for (int i = 0; i < candles.size(); i++) {
            Candle c = candles.get(i);
            boolean up = c.close() >= c.open();
            int x = start + i * step;
            int wTop = row(c.high(), lo, hi), wBottom = row(c.low(), lo, hi);
            sb.append(space(x + BODY / 2 - pen)).append(glyph(up, true, wTop, wBottom - wTop + 1));
            pen = x + BODY / 2 + advance(true);
            int bTop = row(Math.max(c.open(), c.close()), lo, hi), bBottom = row(Math.min(c.open(), c.close()), lo, hi);
            sb.append(space(x - pen)).append(glyph(up, false, bTop, bBottom - bTop + 1));
            pen = x + advance(false);
        }
        // the tag: a block of 1 px columns, then the digits on it
        for (int x = tagLeft; x < TAG_RIGHT; x++) {
            sb.append(space(x - pen)).append(tagColumn(lastUp, tagTop));
            pen = x + 2;
        }
        int x = tagLeft + 2;
        for (char ch : text.toCharArray()) {
            sb.append(space(x - pen)).append(digit(ch, tagTop + 1));
            pen = x + digitAdvance(ch);
            x = pen;
        }
        sb.append(space(ORIGIN - pen)).append("</font></white>");
        return sb.toString();
    }
}
