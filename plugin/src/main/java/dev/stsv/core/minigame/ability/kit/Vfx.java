package dev.stsv.core.minigame.ability.kit;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The look of a hit: shapes drawn with particles (a sweeping crescent, a thrust's streak, a ring on the floor, a burst
 * off a body, a slash mark), each in an ability's {@link Palette}. It knows nothing of Bukkit: it draws through a
 * {@link Sink}, so the match draws into the world ({@link VfxWorld}) and a test draws into a recorder (and a picture of
 * it). Positions are {@link V}s, directions are taken from a {@link Frame}.
 *
 * <p>How a shape is built, so it reads in a fight: a bright core (the palette's core, almost white) on the leading or
 * outer edge, the ability's colour behind it, and its dark edge innermost and in what is left behind. Dust that
 * changes colour as it fades (core to body, body to edge) makes a shape's tail darken by itself. Vanilla particles
 * (crit sparks, a sweep, a flash) are accents: a few, never the body of a shape.
 */
public final class Vfx {

    private Vfx() {}

    // ------------------------------------------------------------------------------------------
    // Values
    // ------------------------------------------------------------------------------------------

    /** A point or a direction. */
    public record V(double x, double y, double z) {
        public static final V UP = new V(0, 1, 0);

        public V add(V o) {
            return new V(x + o.x, y + o.y, z + o.z);
        }

        public V sub(V o) {
            return new V(x - o.x, y - o.y, z - o.z);
        }

        public V mul(double k) {
            return new V(x * k, y * k, z * k);
        }

        public V add(V dir, double k) {
            return new V(x + dir.x * k, y + dir.y * k, z + dir.z * k);
        }

        public V up(double k) {
            return new V(x, y + k, z);
        }

        public double dot(V o) {
            return x * o.x + y * o.y + z * o.z;
        }

        public V cross(V o) {
            return new V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
        }

        public double len() {
            return Math.sqrt(dot(this));
        }

        public V norm() {
            double l = len();
            return l < 1e-9 ? new V(0, 0, 1) : mul(1 / l);
        }

        public V flat() {
            return new V(x, 0, z);
        }

        public V lerp(V o, double t) {
            return new V(x + (o.x - x) * t, y + (o.y - y) * t, z + (o.z - z) * t);
        }

        /** A random direction (unit). */
        public static V random() {
            ThreadLocalRandom r = ThreadLocalRandom.current();
            return new V(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).norm();
        }
    }

    /**
     * Axes at a point: f forward, r right, u up (unit, at right angles). A shape is laid out in these, so the same code
     * draws it whichever way someone faces; {@link #roll} tilts a frame about its forward axis (a diagonal slash).
     */
    public record Frame(V o, V f, V r, V u) {

        /** Facing dir from o, level right axis (the way a player's right hand is). */
        public static Frame look(V o, V dir) {
            V f = dir.norm();
            V r = f.cross(V.UP);
            if (r.len() < 1e-4) r = new V(1, 0, 0);
            r = r.norm();
            return new Frame(o, f, r, r.cross(f).norm());
        }

        public V at(double fw, double rt, double up) {
            return o.add(f, fw).add(r, rt).add(u, up);
        }

        /** Turned about f by a radians (r towards u). */
        public Frame roll(double a) {
            double c = Math.cos(a), s = Math.sin(a);
            return new Frame(o, f, r.mul(c).add(u, s), u.mul(c).add(r, -s));
        }

        public Frame moved(V to) {
            return new Frame(to, f, r, u);
        }
    }

    /**
     * An ability's three colours for effects: core (bright, nearly white: what catches the eye), body (the ability's
     * own colour) and edge (dark: the rim, what is left behind). By default derived from the ability's colour; a file
     * can set its own with palette: ["#core", "#body", "#edge"].
     */
    public record Palette(int core, int body, int edge) {

        /** Derived from one colour: body is it made vivid, core it washed to white, edge it darkened. */
        public static Palette of(int rgb) {
            float[] h = hsv(rgb);
            boolean grey = h[1] < 0.15f;
            float s = grey ? h[1] : Math.max(h[1], 0.6f), v = Math.max(h[2], 0.88f);
            int body = rgb(h[0], s, v);
            int core = mix(body, 0xFFFFFF, grey ? 0.8 : 0.68);
            float eh = (h[0] + (grey ? 0 : 0.03f)) % 1f;
            int edge = rgb(eh, grey ? s : Math.min(1f, s * 1.1f), Math.min(v * 0.34f, 0.38f));
            return new Palette(core, body, edge);
        }

        /** The palette a file names (three #rrggbb), or the one derived from color when it names none. */
        public static Palette parse(List<String> hex, String color, String id) {
            if (hex == null || hex.isEmpty()) return of(Integer.parseInt(color.substring(1), 16));
            if (hex.size() != 3 || !hex.stream().allMatch(h -> h != null && h.matches("#[0-9a-fA-F]{6}")))
                throw new IllegalArgumentException(id + ": palette 는 [\"#core\", \"#body\", \"#edge\"] 세 색");
            return new Palette(Integer.parseInt(hex.get(0).substring(1), 16), Integer.parseInt(hex.get(1).substring(1), 16),
                    Integer.parseInt(hex.get(2).substring(1), 16));
        }

        /** Along core (0) - body (0.5) - edge (1). */
        public int at(double t) {
            t = Math.clamp(t, 0, 1);
            return t < 0.5 ? mix(core, body, t * 2) : mix(body, edge, (t - 0.5) * 2);
        }
    }

    public static int mix(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    static float[] hsv(int rgb) {
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min, h;
        if (d == 0) h = 0;
        else if (max == r) h = ((g - b) / d) / 6f;
        else if (max == g) h = ((b - r) / d + 2) / 6f;
        else h = ((r - g) / d + 4) / 6f;
        if (h < 0) h += 1;
        return new float[]{h, max == 0 ? 0 : d / max, max};
    }

    static int rgb(float h, float s, float v) {
        float c = v * s, x = c * (1 - Math.abs((h * 6) % 2 - 1)), m = v - c, r, g, b;
        int seg = (int) (h * 6) % 6;
        switch (seg) {
            case 0 -> { r = c; g = x; b = 0; }
            case 1 -> { r = x; g = c; b = 0; }
            case 2 -> { r = 0; g = c; b = x; }
            case 3 -> { r = 0; g = x; b = c; }
            case 4 -> { r = x; g = 0; b = c; }
            default -> { r = c; g = 0; b = x; }
        }
        return (Math.round((r + m) * 255) << 16) | (Math.round((g + m) * 255) << 8) | Math.round((b + m) * 255);
    }

    // ------------------------------------------------------------------------------------------
    // Where it draws
    // ------------------------------------------------------------------------------------------

    /** Vanilla particles used as accents (the world maps each to its Particle). */
    public enum Kind {
        SWEEP, CRIT, MAGIC_CRIT, FLASH, END_ROD, FLAME, SMALL_FLAME, SOUL_FLAME, SNOWFLAKE, SPARK, CLOUD, POOF, SMOKE, PORTAL,
        REVERSE_PORTAL, WITCH, GUST, WAX_OFF, FIREWORK, LAVA, DRAGON_BREATH, GLOW, SCRAPE, NOTE
    }

    /** What the shapes draw into: the world, or a recorder. */
    public interface Sink {

        /** One dust mote of size, colour from changing to to as it fades (from == to: one colour). */
        void dust(V at, int from, int to, float size);

        /** count vanilla particles of kind, spread about at, flying at speed (rgb for those that take a colour). */
        void spawn(Kind kind, V at, int count, double spread, double speed, int rgb);

        /** count crumbs of the floor under at (of rgb where there is no floor). */
        void crumbs(V at, int count, double spread, int rgb);

        void sound(V at, String key, float volume, float pitch);

        /** Runs r ticks from now (now when ticks &lt;= 0). */
        void later(int ticks, Runnable r);
    }

    static void dot(Sink s, V at, int rgb, float size) {
        s.dust(at, rgb, rgb, size);
    }

    static void fade(Sink s, V at, int from, int to, float size) {
        s.dust(at, from, to, size);
    }

    static void sound(Sink s, V at, String key, float volume, float pitch) {
        s.sound(at, key, volume, pitch + (float) ThreadLocalRandom.current().nextDouble(-0.05, 0.05));
    }

    private static double jitter(double k) {
        return ThreadLocalRandom.current().nextDouble(-k, k);
    }

    // ------------------------------------------------------------------------------------------
    // Shapes
    // ------------------------------------------------------------------------------------------

    /**
     * A blade's crescent swept round fr.o in the plane of fr.f and fr.r: from the +r side to the -r side (dir 1) or back
     * (dir -1), centred mid radians off forward, over ticks ticks. Its outer edge is the core colour, the colour inside
     * it, the dark edge innermost; it is thin at the start, thickest past the middle, pointed at its tip, so it reads
     * as a moving blade. Returns the point where the tip ends.
     */
    public static V arc(Sink s, Frame fr, Palette p, double radius, double span, double mid, int dir, int ticks, double width, float size) {
        double len = radius * span;
        int cols = Math.max(6, (int) Math.round(len / 0.2));
        for (int k = 0; k < ticks; k++) {
            int c0 = cols * k / ticks, c1 = cols * (k + 1) / ticks;
            boolean last = k == ticks - 1;
            s.later(k, () -> {
                for (int c = c0; c < c1; c++) column(s, fr, p, radius, span, mid, dir, (c + 0.5) / cols, width, size);
                // the leading point glints
                V tip = arcPoint(fr, radius * 1.02, span, mid, dir, (double) c1 / cols);
                s.spawn(Kind.CRIT, tip, last ? 2 : 1, 0.05, 0.08, 0xFFFFFF);
            });
        }
        return arcPoint(fr, radius, span, mid, dir, 1);
    }

    private static V arcPoint(Frame fr, double rad, double span, double mid, int dir, double t) {
        double th = mid + dir * (span / 2 - span * t);
        return fr.o.add(fr.f, Math.cos(th) * rad).add(fr.r, Math.sin(th) * rad);
    }

    private static void column(Sink s, Frame fr, Palette p, double radius, double span, double mid, int dir, double t, double width, float size) {
        double w = width * Math.pow(Math.sin(Math.PI * Math.min(1, t * 1.04)), 0.6) * Math.min(1, 0.35 + t * 1.3);
        V out = arcPoint(fr, radius + jitter(0.025), span, mid, dir, t);
        V in = fr.o;
        // the blade's body runs in from the edge and a little off the plane, so it has thickness seen edge-on (as the
        // swinger sees it) as well as from above
        V inward = out.sub(in).norm().mul(-0.75).add(fr.u, -0.62);
        float sz = (float) (size * (0.75 + 0.45 * w / Math.max(0.01, width)));
        fade(s, out, p.core, p.body, sz);
        if (w > 0.1) fade(s, out.add(inward, w * 0.45), p.body, p.edge, sz * 0.92f);
        if (w > 0.28) fade(s, out.add(inward, w * 0.9), p.at(0.75), p.edge, sz * 0.7f);
    }

    /**
     * A thrust: a streak from from to to, drawn out over ticks, thickest two thirds along and pointed at the tip, with a
     * thread of colour twisting round its bright core and a ring of air bursting off the point.
     */
    public static void streak(Sink s, V from, V to, Palette p, int ticks, double girth, float size) {
        V d = to.sub(from);
        double len = d.len();
        Frame fr = Frame.look(from, d);
        int n = Math.max(4, (int) (len / (girth < 0.1 ? 0.22 : 0.16)));
        double turn = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
        for (int k = 0; k < ticks; k++) {
            int i0 = n * k / ticks, i1 = n * (k + 1) / ticks;
            boolean last = k == ticks - 1;
            s.later(k, () -> {
                for (int i = i0; i < i1; i++) {
                    double t = (i + 0.5) / n;
                    double w = girth * Math.pow(Math.sin(Math.PI * Math.pow(t, 1.6)), 0.8);
                    V at = from.add(d, t);
                    fade(s, at, p.core, p.body, (float) (size * (0.7 + 0.5 * w / girth)));
                    if (w > 0.03) {
                        double a = turn + i * 1.1;
                        V off = fr.r.mul(Math.cos(a)).add(fr.u, Math.sin(a));
                        fade(s, at.add(off, w), p.body, p.edge, size * 0.8f);
                        if (w > girth * 0.6) fade(s, at.add(off, -w), p.at(0.6), p.edge, size * 0.65f);
                    }
                }
                if (last) {
                    ring(s, to, d, 0.22 + girth, 10, p.core, p.body, size * 0.75f, turn);
                    s.spawn(Kind.CRIT, to, 3, 0.08, 0.2, 0xFFFFFF);
                }
            });
        }
    }

    /** A thin line of light from a to b (a glint, an echo of a blade): bright at b, fading towards a. */
    public static void trace(Sink s, V a, V b, Palette p, double step, float size) {
        V d = b.sub(a);
        int n = Math.max(2, (int) (d.len() / step));
        for (int i = 1; i <= n; i++) {
            double t = (double) i / n;
            fade(s, a.add(d, t), t > 0.7 ? p.core : p.body, p.edge, (float) (size * (0.5 + 0.5 * t)));
        }
    }

    /** A ring of n motes round c, square to normal. */
    public static void ring(Sink s, V c, V normal, double r, int n, int from, int to, float size, double phase) {
        Frame fr = Frame.look(c, normal);
        for (int i = 0; i < n; i++) {
            double a = phase + Math.PI * 2 * i / n;
            fade(s, c.add(fr.r, Math.cos(a) * r).add(fr.u, Math.sin(a) * r), from, to, size);
        }
    }

    /** A ring on the floor at c spreading out over the ticks to radius r, the floor's crumbs and cracks thrown up. */
    public static void groundWave(Sink s, V c, Palette p, double r, int ticks, int crumbs) {
        V at = c.up(0.12);
        s.crumbs(at, crumbs, 0.35 * r / 1.5, p.edge);
        s.spawn(Kind.CLOUD, at.up(0.1), 2 + (int) r, 0.25 * r, 0.03, 0xFFFFFF);
        for (int k = 0; k < ticks; k++) {
            double t = (k + 1.0) / ticks, rr = r * (0.3 + 0.7 * t);
            int n = Math.max(10, (int) (rr * 2 * Math.PI / 0.4));
            int kk = k;
            s.later(k, () -> {
                ring(s, at, V.UP, rr, n, kk == 0 ? p.core : p.body, p.edge, kk == 0 ? 1.1f : 0.9f, jitter(1));
                if (kk == 0) {
                    // the cracks: dark lines out from the middle
                    double a0 = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
                    int rays = r > 2 ? 6 : 5;
                    for (int i = 0; i < rays; i++) {
                        double a = a0 + Math.PI * 2 * i / rays + jitter(0.25);
                        V dir = new V(Math.cos(a), 0, Math.sin(a));
                        for (double d = 0.3; d < r * 0.6; d += 0.36) dot(s, at.add(dir, d).up(-0.06), p.edge, 0.85f);
                    }
                    fade(s, at.up(0.1), p.core, p.body, 1.6f);
                }
            });
        }
    }

    /**
     * A burst off a body at c, struck from the side toward: a bright heart, sparks thrown back out towards the striker
     * and to the sides (core to edge along each), a ring square to the blow spreading, crit sparks. power 1 for a
     * plain hit, more for a finisher.
     */
    public static void impact(Sink s, V c, V toward, Palette p, double power) {
        V n = toward.norm();
        Frame fr = Frame.look(c, n);
        float big = (float) Math.min(1.6, power);
        for (int i = 0; i < 3; i++) fade(s, c.add(V.random(), 0.06 * power), p.core, p.body, 1.3f * big);
        int rays = (int) Math.round(5 + 2 * power);
        double a0 = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
        for (int i = 0; i < rays; i++) {
            double a = a0 + Math.PI * 2 * i / rays + jitter(0.3);
            double out = 0.35 + ThreadLocalRandom.current().nextDouble(0.5);
            V dir = fr.f.mul(out).add(fr.r, Math.cos(a)).add(fr.u, Math.sin(a)).norm();
            double reach = (0.5 + ThreadLocalRandom.current().nextDouble(0.25)) * power;
            fade(s, c.add(dir, reach * 0.3), p.core, p.body, 1.0f * big);
            fade(s, c.add(dir, reach * 0.62), p.body, p.edge, 0.8f * big);
            dot(s, c.add(dir, reach), p.at(0.7), 0.55f * big);
        }
        V front = c.add(n, 0.3);
        ring(s, front, n, 0.32 * power, 10, p.core, p.body, 0.8f, jitter(1));
        s.later(1, () -> ring(s, front.add(n, 0.1), n, 0.62 * power, power > 1.2 ? 16 : 12, p.body, p.edge, 0.7f, jitter(1)));
        s.spawn(Kind.CRIT, front, (int) Math.round(3 + 2 * power), 0.15, 0.35, 0xFFFFFF);
    }

    /** A light hit (a swing before the weapon charged): a spark and a few motes off the body, no rings. */
    public static void tap(Sink s, V c, V toward, Palette p) {
        V front = c.add(toward.norm(), 0.35);
        fade(s, front, p.core, p.body, 0.9f);
        spikes(s, front, toward, p, 4, 0.3);
        s.spawn(Kind.CRIT, front, 2, 0.1, 0.2, 0xFFFFFF);
    }

    /**
     * A slash mark across a body at c (seen from toward): a bright line along the blade's way, thick in the middle and
     * thin at its ends, a second crossing it when cross.
     */
    public static void mark(Sink s, V c, V toward, V along, Palette p, double len, boolean cross) {
        V n = toward.norm();
        V a = along.sub(n.mul(along.dot(n)));
        if (a.len() < 1e-3) a = Frame.look(c, n).r;
        a = a.norm();
        V b = n.cross(a).norm();
        V front = c.add(n, 0.4);
        if (!cross) {
            line(s, front, a.add(b, 0.15).norm(), p, len);
            return;
        }
        V first = a.mul(0.8).add(b, 0.6), second = a.mul(0.8).add(b, -0.6);
        line(s, front, first, p, len);
        s.later(1, () -> line(s, front.add(n, 0.04), second, p, len * 0.95));
    }

    private static void line(Sink s, V mid, V dir, Palette p, double len) {
        int n = Math.max(6, (int) (len / 0.09));
        for (int i = 0; i <= n; i++) {
            double t = -1 + 2.0 * i / n;
            double w = 1 - t * t;
            fade(s, mid.add(dir, t * len / 2), w > 0.5 ? p.core : p.body, p.edge, (float) (0.45 + 0.85 * w));
        }
    }

    /** A star of sparks: n short spikes round c square to normal, core to edge. */
    public static void spikes(Sink s, V c, V normal, Palette p, int n, double r) {
        Frame fr = Frame.look(c, normal);
        double a0 = jitter(Math.PI);
        for (int i = 0; i < n; i++) {
            double a = a0 + Math.PI * 2 * i / n;
            V d = fr.r.mul(Math.cos(a)).add(fr.u, Math.sin(a));
            fade(s, c.add(d, r * 0.45), p.core, p.body, 0.9f);
            fade(s, c.add(d, r), p.body, p.edge, 0.6f);
        }
    }

    /** A flare at a weapon's tip as a shot leaves: a bright heart, a cone of sparks forward, a little ring. */
    public static void muzzle(Sink s, V at, V dir, Palette p) {
        Frame fr = Frame.look(at, dir);
        for (int i = 0; i < 3; i++) fade(s, at.add(V.random(), 0.05), p.core, p.body, 1.3f);
        for (int i = 0; i < 7; i++) {
            double a = Math.PI * 2 * i / 7 + jitter(0.3);
            V d = fr.f.mul(1.3).add(fr.r, Math.cos(a) * 0.6).add(fr.u, Math.sin(a) * 0.6).norm();
            fade(s, at.add(d, 0.18), p.core, p.body, 0.9f);
            fade(s, at.add(d, 0.36), p.body, p.edge, 0.6f);
        }
        ring(s, at.add(fr.f, 0.12), dir, 0.2, 8, p.core, p.edge, 0.6f, 0);
    }
}
