package dev.stsv.core.banner;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BannerLayoutTest {

    static final BannerCatalog C = BannerCatalog.get();
    static final List<String[]> WORDS = List.of(new String[]{"", "a"}, new String[]{"단골", "홍길동"}, new String[]{"명장 대장장이", "Steve_2024"},
            new String[]{"최고 부자", "xozne"}, new String[]{"아주 아주 아주 긴 칭호 이름입니다", "Long_Name_12345"});

    @Test
    void shipsTheThemes() {
        assertEquals(List.of("fire", "lightning", "neon", "bloodmoon", "prism", "royal", "frost", "void", "toxic", "blossom", "money", "duck", "stonks",
                        "construction", "ramen", "potato", "wanted", "secret_agent"),
                List.copyOf(C.themes().keySet()));
        // every one of them has a chat banner of its own (the banner shown in chat, the tab list and over the head)
        for (BannerCatalog.Theme t : C.themes().values()) assertTrue(t.chat() != null && t.chat().height() == 18, t.id());
        assertEquals(16, C.frames());
    }

    @Test
    void slicesMakeAnyRemainder() {
        for (int P : new int[]{16, 32}) {
            for (int r = 0; r < P; r++) {
                int o = 0;
                for (int[] s : BannerLayout.prefix(r)) {
                    assertEquals(o, s[0], "prefix pieces follow each other");
                    assertEquals(Integer.bitCount(s[1]), 1);
                    o += s[1];
                }
                assertEquals(r, o);
                int end = P - r;
                for (int[] s : BannerLayout.suffix(r, P)) {
                    assertEquals(end, s[0], "suffix pieces follow each other");
                    end += s[1];
                }
                assertEquals(P, end, "a suffix ends at the tile end");
            }
        }
    }

    /** The parts of the plate follow each other without gaps or overlaps, and the text sits on the plate. */
    @Test
    void platePartsTileExactlyAndTextFits() {
        for (BannerCatalog.Theme t : plates()) {
            for (String[] w : WORDS) {
                BannerLayout l = BannerLayout.of(C, t, w[0], w[1]);
                int x = 0;
                for (BannerLayout.Piece p : l.pieces()) {
                    if (p.glyph().equals("G")) continue;
                    assertEquals(x, p.x(), t.id() + " " + p.glyph() + " starts where the last part ended");
                    x += partWidth(t, p.glyph());
                }
                assertEquals(l.width(), x, t.id() + ": the parts make the banner's width");
                BannerCatalog.Metrics m = t.metrics();
                int tw = BannerLayout.width(m.titleWidths(), m.space(), w[0]);
                int nw = BannerLayout.width(m.nickWidths(), m.space(), w[1]);
                int content = tw > 0 ? tw + m.gap() + nw : nw;
                int want = Math.max(t.minPlate(), content + 2 * m.pad() + t.textRight());
                int step = Math.max(t.flow(), t.grow());
                if (step > 0) want = t.minPlate() + Math.ceilDiv(want - t.minPlate(), step) * step;
                assertEquals(want, l.plateWidth());
                assertTrue(l.textStart() >= t.plateLeft() + m.pad() || l.plateWidth() == t.minPlate(), "padding");
                assertTrue(l.textStart() + content <= t.plateLeft() + l.plateWidth() - t.textRight(), t.id() + ": text ends before the theme's own columns");
                assertEquals(w[0].isEmpty(), l.pieces().stream().noneMatch(p -> p.glyph().equals("G")), "a gem only between title and name");
                assertEquals(w[1].replace(" ", "").length(), l.nick().size(), "every letter of the name has a glyph");
            }
        }
    }

    /** Every theme and every chat banner (a theme's art drawn again for chat: cut and laid out the same way). */
    static List<BannerCatalog.Theme> plates() {
        List<BannerCatalog.Theme> out = new java.util.ArrayList<>();
        for (BannerCatalog.Theme t : C.themes().values()) {
            out.add(t);
            if (t.chat() != null) out.add(t.chat());
        }
        return out;
    }

    /** The theme a size draws: the theme itself, or its chat banner (null when it has none). */
    static BannerCatalog.Theme of(BannerCatalog.Theme t, BannerText.Size size) {
        return size == BannerText.Size.CHAT ? t.chat() : t;
    }

    @Test
    void fireHasAChatBanner() {
        BannerCatalog.Theme fire = C.theme("fire");
        assertTrue(fire.chat() != null && fire.chat().id().equals("fire") && fire.chat().chat() == null);
        // one chat line at twice the resolution: 18 rows of half pixels, and its own text measures (14-row letters)
        assertEquals(18, fire.chat().height());
        assertTrue(fire.chat().metrics() != fire.metrics());
        assertTrue(fire.chat().metrics().titleWidths().get((int) '가') > fire.metrics().titleWidths().get((int) '가'));
        assertEquals(fire.metrics().nickWidths().keySet(), fire.chat().metrics().nickWidths().keySet(), "every name can be written");
        // something runs along three of them (the shader plays their frames that way): fire a gust of flame,
        // lightning a discharge, the blood moon a flight of bats; their full banners loop
        for (String id : new String[]{"fire", "lightning", "bloodmoon", "royal", "blossom"}) {
            BannerCatalog.Theme t = C.theme(id);
            assertTrue(t.chat() != null && t.chat().flow() > 0 && t.flow() == 0, id);
            // every part starts on a step of the run: the left end at 0, the tile and the right end whole steps later
            BannerLayout l = BannerLayout.of(C, t.chat(), "명장 대장장이", "Steve_2024");
            int last = -1;
            for (BannerLayout.Piece p : l.pieces()) {
                if (p.glyph().equals("G")) continue;
                String[] slice = p.glyph().split(":");
                int origin = p.glyph().equals("L") ? t.chat().flowOrigin() : slice.length == 3 ? p.x() - Integer.parseInt(slice[1]) : p.x();
                assertEquals(0, Math.floorMod(origin - t.chat().flowOrigin(), t.chat().flow()), id + " " + p.glyph() + " at " + p.x());
                int d = BannerText.delay(t.chat(), p);
                assertTrue(d >= last, id + ": later parts are not earlier");
                last = d;
            }
            assertTrue(last > 0, id);
            assertEquals(0, t.chat().centreWidth(), id + ": no centre part (the blood moon stands in its left end)");
        }
        // the neon sign and the crystal loop, and grow in whole cells of 16 columns
        for (String id : new String[]{"neon", "prism", "frost", "void", "toxic"}) {
            BannerCatalog.Theme t = C.theme(id).chat();
            assertTrue(t != null && t.flow() == 0 && t.grow() > 0, id);
            assertEquals(0, (BannerLayout.of(C, t, "명장 대장장이", "Steve_2024").plateWidth() - t.minPlate()) % t.grow(), id);
        }
        assertTrue(fire.chat().outline() == null, "its letters are the full banner's: no outline");
    }

    @Test
    void longerTextMakesALongerPlate() {
        for (BannerCatalog.Theme t : plates()) {
            int a = BannerLayout.of(C, t, "단골", "Steve").width();
            int b = BannerLayout.of(C, t, "단골", "Steve_the_Builder").width();
            assertTrue(b > a, t.id());
        }
    }

    @Test
    void lettersTheFontLacksAreLeftOut() {
        BannerCatalog.Theme t = C.theme("fire");
        BannerLayout l = BannerLayout.of(C, t, "", "ab☃c");
        assertEquals(3, l.nick().size());
        assertFalse(C.nickWidths().containsKey(0x2603));
    }

    static int partWidth(BannerCatalog.Theme t, String g) {
        return switch (g) {
            case "L" -> t.left();
            case "TL", "TR" -> t.tile();
            case "C" -> t.centreWidth();
            case "R" -> t.width() - t.right() - t.tile();
            default -> Integer.parseInt(g.substring(g.lastIndexOf(':') + 1));
        };
    }
}
