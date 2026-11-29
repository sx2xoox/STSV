package dev.stsv.core.minigame.ability;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Draws the arena from above and from the side at an angle (build/ability_arena.png; with -Dstsv.previews=../docs/previews
 * also docs/previews/ability_arena.png): a picture to check the layout without a server. Block colours are rough.
 */
class ArenaPreviewTest {

    private static final Map<String, Color> COLOURS = new LinkedHashMap<>();

    static {
        c("water", 0x3f76e4);
        c("lily_pad", 0x208030);
        c("cherry_leaves", 0xf4b6cf);
        c("cherry_log", 0x5a2e2a);
        c("bamboo", 0x6e9a2c);
        c("deepslate_tile", 0x3a3a44);
        c("mangrove", 0xa0412d);
        c("warped", 0x2b8a7a);
        c("dark_oak", 0x4a3020);
        c("spruce", 0x7a5a38);
        c("mossy", 0x6f7d55);
        c("cracked", 0x848484);
        c("stone_brick", 0x8f8f8f);
        c("smooth_stone", 0xb0b0b0);
        c("andesite", 0x9a9a98);
        c("cobblestone", 0x7a7a7a);
        c("lantern", 0xffc94a);
        c("lightning_rod", 0xc87b4a);
        c("decorated_pot", 0x9a5a3a);
        c("hay", 0xd9b23a);
        c("barrel", 0x8a6438);
        c("grass_block", 0x6fa64a);
        c("short_grass", 0x7fb85a);
        c("fern", 0x5f9a46);
        c("petals", 0xf6a8c8);
        c("moss", 0x5a7c34);
        c("podzol", 0x6a4a2a);
        c("coarse_dirt", 0x80603e);
        c("dirt_path", 0x9a7a48);
        c("gravel", 0x8a8480);
        c("mud", 0x3c3236);
        c("clay", 0x9aa0b0);
        c("dirt", 0x7a5838);
        c("tuff", 0x6c6c64);
        c("stone", 0x7e7e7e);
    }

    private static void c(String k, int rgb) {
        COLOURS.put(k, new Color(rgb));
    }

    private static Color colour(String data) {
        String n = data.replace("minecraft:", "");
        for (Map.Entry<String, Color> e : COLOURS.entrySet()) if (n.contains(e.getKey())) return e.getValue();
        return new Color(0xaaaaaa);
    }

    @Test
    void drawsTheArena() throws Exception {
        List<ArenaPlan.Block> blocks = new ArrayList<>();
        for (ArenaPlan.Block b : ArenaPlan.arena()) if (!b.data().contains("barrier") && b.y() >= -2) blocks.add(b);
        int R = ArenaPlan.ISLAND_R + 2;
        // the top view: the highest block of each column
        int s = 7, top = 2 * R + 1;
        Map<Long, ArenaPlan.Block> highest = new HashMap<>();
        for (ArenaPlan.Block b : blocks) {
            long k = ArenaPlan.col(b.x(), b.z());
            ArenaPlan.Block h = highest.get(k);
            if (h == null || b.y() > h.y()) highest.put(k, b);
        }
        int iw = 1500;
        BufferedImage img = new BufferedImage(top * s + 40 + iw, Math.max(top * s + 80, 1100), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x1b1d22));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        for (ArenaPlan.Block b : highest.values()) {
            Color c = colour(b.data());
            float shade = Math.clamp(0.75f + b.y() * 0.035f, 0.55f, 1.25f);
            g.setColor(new Color(Math.min(255, (int) (c.getRed() * shade)), Math.min(255, (int) (c.getGreen() * shade)), Math.min(255, (int) (c.getBlue() * shade))));
            g.fillRect(20 + (b.x() + R) * s, 60 + (b.z() + R) * s, s, s);
        }
        // the spawns and the zone's last circle at most this far off
        g.setColor(Color.WHITE);
        for (ArenaPlan.Spot sp : ArenaPlan.spawns(ArenaPlan.surfaceOf(false))) g.fillOval(20 + (int) ((sp.x() + R) * s) - 5, 60 + (int) ((sp.z() + R) * s) - 5, 10, 10);
        g.setStroke(new BasicStroke(2));
        g.setColor(new Color(0xb45cff));
        int pr = ArenaPlan.PLAY_R * s;
        g.drawOval(20 + R * s - pr, 60 + R * s - pr, pr * 2, pr * 2);
        // the side view: an isometric drawing, back to front
        int cx = top * s + 40 + iw / 2, cy = 560;
        double k = 5.2;
        blocks.sort(Comparator.comparingInt((ArenaPlan.Block b) -> b.x() + b.z()).thenComparingInt(ArenaPlan.Block::y));
        for (ArenaPlan.Block b : blocks) {
            Color c = colour(b.data());
            double sx = (b.x() - b.z()) * k, sy = (b.x() + b.z()) * k * 0.5 - b.y() * k * 1.05;
            int x0 = (int) (cx + sx), y0 = (int) (cy + sy);
            int w = (int) Math.ceil(k), h = (int) Math.ceil(k * 0.5), v = (int) Math.ceil(k * 1.05);
            Polygon topFace = new Polygon(new int[]{x0, x0 + w, x0, x0 - w}, new int[]{y0 - h, y0, y0 + h, y0}, 4);
            Polygon left = new Polygon(new int[]{x0 - w, x0, x0, x0 - w}, new int[]{y0, y0 + h, y0 + h + v, y0 + v}, 4);
            Polygon right = new Polygon(new int[]{x0, x0 + w, x0 + w, x0}, new int[]{y0 + h, y0, y0 + v, y0 + h + v}, 4);
            g.setColor(c.darker());
            g.fillPolygon(left);
            g.setColor(c.darker().darker());
            g.fillPolygon(right);
            g.setColor(c);
            g.fillPolygon(topFace);
        }
        g.setColor(new Color(0xf0ece0));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
        g.drawString("Ability Battle arena (r " + ArenaPlan.PLAY_R + ") - top: spawns, play edge; right: iso", 20, 36);
        g.dispose();
        File out = new File("build/ability_arena.png");
        out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
        String docs = System.getProperty("stsv.previews");
        if (docs != null) ImageIO.write(img, "png", new File(docs, "ability_arena.png"));
        assertTrue(out.length() > 10_000);
    }
}
