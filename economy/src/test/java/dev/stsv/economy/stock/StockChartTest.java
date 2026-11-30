package dev.stsv.economy.stock;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The detailed chart in the company window: every glyph it writes is in the stockgraph font, laid out with the font's
 * own advances it stays inside the window and ends back where the title starts, and it shows what it should
 * (moving averages, my average price and return, news, limit days, the high and low).
 */
class StockChartTest {

    private static final Path ASSETS = Path.of(System.getProperty("stsv.content")).resolve("economy/assets/economy");

    /** char -> advance, as the client counts it: a space's own, a bitmap glyph's width (last lit column + 1) + 1. */
    static Map<Character, Integer> advances() throws Exception {
        Map<Character, Integer> out = new HashMap<>();
        JsonObject font = JsonParser.parseString(Files.readString(ASSETS.resolve("font/stockgraph.json"))).getAsJsonObject();
        Map<String, BufferedImage> images = new HashMap<>();
        for (JsonElement e : font.getAsJsonArray("providers")) {
            JsonObject p = e.getAsJsonObject();
            if (p.get("type").getAsString().equals("space")) {
                for (var a : p.getAsJsonObject("advances").entrySet()) out.put(a.getKey().charAt(0), a.getValue().getAsInt());
                continue;
            }
            String file = p.get("file").getAsString().split(":")[1];
            BufferedImage im = images.computeIfAbsent(file, f -> {
                try {
                    return ImageIO.read(ASSETS.resolve("textures/" + f).toFile());
                } catch (Exception x) {
                    throw new RuntimeException(x);
                }
            });
            assertEquals(im.getHeight(), p.get("height").getAsInt(), file + ": drawn at its own size");
            JsonArray rows = p.getAsJsonArray("chars");
            String row = rows.get(0).getAsString();
            int cw = im.getWidth() / row.length();
            for (int i = 0; i < row.length(); i++) {
                int w = 0;
                for (int x = 0; x < cw; x++) for (int y = 0; y < im.getHeight(); y++) if ((im.getRGB(i * cw + x, y) >>> 24) != 0) w = x + 1;
                out.put(row.charAt(i), w + 1);
            }
        }
        return out;
    }

    static List<StockGraph.Candle> series(int n, double start, long seed) {
        java.util.Random r = new java.util.Random(seed);
        List<StockGraph.Candle> out = new ArrayList<>();
        double p = start;
        for (int i = 0; i < n; i++) {
            double o = p, h = p, l = p;
            for (int k = 0; k < 6; k++) {
                p *= Math.exp(r.nextGaussian() * 0.02);
                h = Math.max(h, p);
                l = Math.min(l, p);
            }
            out.add(new StockGraph.Candle(o, h, l, p));
        }
        return out;
    }

    @Test
    void theDetailedChartFitsTheWindowAndShowsItsMarks() throws Exception {
        Map<Character, Integer> adv = advances();
        List<StockGraph.Candle> all = series(35, 1500, 4);
        List<StockGraph.Candle> before = all.subList(0, 19), shown = all.subList(19, 35);
        String title = StockGraph.title(shown, 16, new StockGraph.Marks(before, 1550.0, "+12.4%", Set.of(3, 9), Map.of(9, 1, 12, -1)));
        String glyphs = title.replaceAll("<[^>]*>", "");
        int pen = StockGraph.ORIGIN, min = Integer.MAX_VALUE, max = 0;
        Map<Integer, Integer> count = new HashMap<>();
        for (char c : glyphs.toCharArray()) {
            Integer a = adv.get(c);
            assertTrue(a != null, "in the font: " + Integer.toHexString(c));
            if (c > StockGraph.SPACE && c < StockGraph.SPACE + 0x20) {
                pen += a;
                continue;
            }
            min = Math.min(min, pen);
            max = Math.max(max, pen + a - 1);
            if (c >= StockGraph.MARKS) count.merge((c - StockGraph.MARKS) / 0x20, 1, Integer::sum);
            pen += a;
        }
        assertEquals(StockGraph.ORIGIN, pen, "the title goes on where it started");
        assertTrue(min >= StockGraph.ORIGIN && max <= StockGraph.TAG_RIGHT, min + " .. " + max);
        assertTrue(count.getOrDefault(0, 0) > 50, "the 5-candle average is a line");
        assertTrue(count.getOrDefault(1, 0) > 50, "the 20-candle average too (19 candles before the view)");
        assertTrue(count.getOrDefault(3, 0) > 5, "my average price is a dashed line");
        assertTrue(count.getOrDefault(4, 0) > 10, "with my return on a tag");
        assertEquals(2, count.getOrDefault(5, 0), "two news markers");
        assertEquals(1, count.getOrDefault(6, 0), "a 상한가 bar");
        assertEquals(1, count.getOrDefault(7, 0), "a 하한가 bar");
        assertTrue(count.keySet().stream().anyMatch(k -> k >= 8), "the high and low labels");

        // without marks it is the plain chart (other windows use it): none of the new glyphs
        String plain = StockGraph.title(shown, 16);
        assertFalse(plain.chars().anyMatch(c -> c >= StockGraph.MARKS && c < StockGraph.MARKS + 0x300));
        // a short history: no 20-candle line, nothing breaks; an average far away pins its tag to an edge
        String fresh = StockGraph.title(all.subList(0, 3), 7, new StockGraph.Marks(List.of(), 9000.0, "-80.0%", Set.of(), Map.of()));
        assertFalse(fresh.chars().anyMatch(c -> c >= StockGraph.MA_LONG && c < StockGraph.MA_LONG + 0x20));
        assertTrue(fresh.chars().anyMatch(c -> c >= StockGraph.AVG_TAG && c < StockGraph.AVG_TAG + 0x20));
        assertEquals("", StockGraph.title(List.of(), 7, StockGraph.Marks.NONE));
    }

    @Test
    void movingAverages() {
        List<StockGraph.Candle> l = new ArrayList<>();
        for (int i = 1; i <= 6; i++) l.add(new StockGraph.Candle(i, i, i, i));
        double[] ma = StockGraph.movingAverage(l, 5);
        assertTrue(Double.isNaN(ma[3]));
        assertEquals(3, ma[4], 1e-9);
        assertEquals(4, ma[5], 1e-9);
    }
}
