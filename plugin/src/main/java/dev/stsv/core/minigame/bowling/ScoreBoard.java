package dev.stsv.core.minigame.bowling;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The score sheet over a lane's pins, as an alley shows it: a row a bowler, a box a frame with the frame's marks
 * (X · / · - · counts) over the running total. The game's font is not fixed-width, so nothing is lined up with spaces:
 * every box is a text display of its own, centred on its column (never saved; only its text changes after a ball).
 */
final class ScoreBoard {

    static final int MAX_ROWS = 4;
    /** the columns' widths (blocks): the name, frames 1 to 9, the tenth */
    static final double NAME_W = 1.3, FRAME_W = 0.72, LAST_W = 1.22;
    static final double ROW_H = 1.0;
    static final float MARK_SCALE = 1.7f, TOTAL_SCALE = 1.4f, NAME_SCALE = 0.8f, HEAD_SCALE = 1.0f;
    /** the name column's room in the font's pixels (a text display draws 40 a block at scale 1); a long name runs on to a second line */
    static final int NAME_PX = (int) (NAME_W * 40 / NAME_SCALE) - 4, TURN_PX = 8;
    static final TextColor[] COLOURS = {TextColor.color(0xff6b5c), TextColor.color(0x6aa8ff), TextColor.color(0x6fdc7a), TextColor.color(0xc58bff)};
    private static final TextColor GOLD = TextColor.color(0xffd36b), DIM = TextColor.color(0x9a9a9a);

    /** A row to show: the bowler's name, their ball's colour (0..3), their sheet, and whether it is their turn. */
    record Row(String name, int colour, Score score, boolean turn, boolean left) {}

    private final World world;
    private final AlleyLayout layout;
    private final int lane;
    private final List<TextDisplay> all = new ArrayList<>();
    private TextDisplay[] names;
    private TextDisplay[][] marks, totals;
    private String[] nameText;
    private String[][] markText, totalText;

    ScoreBoard(World world, AlleyLayout layout, int lane) {
        this.world = world;
        this.layout = layout;
        this.lane = lane;
    }

    /** The middle of a column across the lane (lane x): -1 the name, 0..9 the frames. */
    static double columnX(int column) {
        double left = Lane.WIDTH / 2 - (NAME_W + 9 * FRAME_W + LAST_W) / 2;
        if (column < 0) return left + NAME_W / 2;
        if (column < 9) return left + NAME_W + FRAME_W * column + FRAME_W / 2;
        return left + NAME_W + FRAME_W * 9 + LAST_W / 2;
    }

    /** The top of the board (world y): just under the ceiling. */
    private double top() {
        return layout.surface() + AlleyLayout.HEIGHT - 0.15;
    }

    private TextDisplay spawn(double x, double y, float scale) {
        return spawn(x, y, scale, 400);
    }

    private TextDisplay spawn(double x, double y, float scale, int lineWidth) {
        // just in front of the dark wall over the pins, facing the bowlers (south)
        Location at = new Location(world, layout.worldX(lane, x), y, layout.worldZ(AlleyLayout.LANE - 0.04), 0, 0);
        TextDisplay t = world.spawn(at, TextDisplay.class, d -> {
            d.setPersistent(false);
            d.setBillboard(Display.Billboard.FIXED);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            d.setLineWidth(lineWidth);
            d.setViewRange(3f);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale), new Quaternionf()));
            d.text(Component.empty());
            d.getPersistentDataContainer().set(PinView.TAG, PersistentDataType.BYTE, (byte) 3);
        });
        all.add(t);
        return t;
    }

    /** Puts the board up for this many bowlers. */
    void open(int rows) {
        close();
        int n = Math.clamp(rows, 1, MAX_ROWS);
        double top = top();
        for (int f = 0; f < Score.FRAMES; f++) spawn(columnX(f), top - 0.36, HEAD_SCALE).text(Component.text(String.valueOf(f + 1), DIM));
        names = new TextDisplay[n];
        marks = new TextDisplay[n][Score.FRAMES];
        totals = new TextDisplay[n][Score.FRAMES];
        nameText = new String[n];
        markText = new String[n][Score.FRAMES];
        totalText = new String[n][Score.FRAMES];
        for (int r = 0; r < n; r++) {
            double rowTop = top - 0.42 - r * ROW_H;
            names[r] = spawn(columnX(-1), rowTop - 0.8, NAME_SCALE, NAME_PX);
            for (int f = 0; f < Score.FRAMES; f++) {
                marks[r][f] = spawn(columnX(f), rowTop - 0.58, MARK_SCALE);
                totals[r][f] = spawn(columnX(f), rowTop - 0.97, TOTAL_SCALE);
            }
        }
    }

    /** The sheets as they stand now. */
    void update(List<Row> rows) {
        if (names == null) return;
        for (int r = 0; r < names.length && r < rows.size(); r++) {
            Row row = rows.get(r);
            // the bowler whose turn it is: an arrow before the name
            String shown = fit(row.name(), 2 * NAME_PX - TURN_PX - 6);
            String name = (row.turn() ? "▶" : "") + shown + (row.left() ? "x" : "");
            if (!name.equals(nameText[r]) && names[r].isValid()) {
                nameText[r] = name;
                Component c = Component.text(shown, row.left() ? DIM : COLOURS[row.colour() % COLOURS.length]);
                if (row.left()) c = c.decorate(TextDecoration.STRIKETHROUGH);
                names[r].text(row.turn() ? Component.text("▶", GOLD).append(c) : c);
            }
            for (int f = 0; f < Score.FRAMES; f++) {
                String m = row.score().marks(f);
                if (!m.equals(markText[r][f]) && marks[r][f].isValid()) {
                    markText[r][f] = m;
                    marks[r][f].text(markLine(m));
                }
                int run = row.score().running(f);
                String t = run < 0 ? "" : String.valueOf(run);
                if (!t.equals(totalText[r][f]) && totals[r][f].isValid()) {
                    totalText[r][f] = t;
                    totals[r][f].text(Component.text(t, NamedTextColor.WHITE));
                }
            }
        }
    }

    /** A frame's marks: strikes gold, spares blue, the rest white, a space between the balls (so 8 then 1 does not read as 81). */
    static Component markLine(String marks) {
        Component out = Component.empty();
        for (int i = 0; i < marks.length(); i++) {
            char ch = marks.charAt(i);
            if (i > 0) out = out.append(Component.space());
            out = out.append(Component.text(String.valueOf(ch), ch == 'X' ? GOLD : ch == '/' ? TextColor.color(0x7fd4ff) : ch == '-' ? DIM : NamedTextColor.WHITE));
        }
        return out;
    }

    /** The name cut to fit this many of the font's pixels (a letter of the alphabet is about 6 wide, Hangul 9). */
    static String fit(String name, int px) {
        int used = 0;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            int w = ch < 0x80 ? 6 : 9;
            if (used + w > px) {
                while (sb.length() > 0 && used + 6 > px) {
                    char last = sb.charAt(sb.length() - 1);
                    used -= last < 0x80 ? 6 : 9;
                    sb.setLength(sb.length() - 1);
                }
                return sb + "…";
            }
            used += w;
            sb.append(ch);
        }
        return sb.toString();
    }

    void close() {
        for (TextDisplay t : all) t.remove();
        all.clear();
        names = null;
        marks = null;
        totals = null;
    }

    /** Every text on the board now, row by row (for the admin's look and the tests on a live server). */
    List<TextDisplay> displays() {
        return all;
    }
}
