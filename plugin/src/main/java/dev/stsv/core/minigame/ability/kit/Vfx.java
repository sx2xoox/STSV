package dev.stsv.core.minigame.ability.kit;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The look of a hit and of a skill: shapes drawn with particles, each in an ability's {@link Palette}. It knows nothing
 * of Bukkit: it draws through a {@link Sink}, so the match draws into the world ({@link VfxWorld}) and a test draws into
 * a recorder (and a picture of it). Positions are {@link V}s, directions are taken from a {@link Frame}.
 *
 * <p>How a shape is built, so it reads in a fight: a bright core (the palette's core, almost white) on the leading or
 * outer edge, the ability's colour behind it, and its dark edge innermost and in what is left behind. Dust that
 * changes colour as it fades (core to body, body to edge) makes a shape's tail darken by itself. Vanilla particles
 * (crit sparks, a sweep, a flash) are accents: a few, never the body of a shape.
 *
 * <h2>Using it for a skill (right click, F)</h2>
 * <pre>
 * Palette pal = ctx.spec().palette();
 * Sink s = VfxWorld.ult(ctx);                 // or VfxWorld.active(ctx): the world, capped at 120 (80) a tick
 * V at = VfxWorld.v(Ctx.middle(target));      // Location -&gt; V; VfxWorld.v(loc.getDirection()) for a direction
 * Vfx.gather(s, VfxWorld.v(me.getEyeLocation()).add(look, 1), pal, 1.4, 6);
 * s.later(6, () -&gt; { Vfx.explosion(s, at, pal, 3); Vfx.shockwave(s, feet, pal, 7, 8); });
 * Fx.sound(loc, "pyro.ult", 1f, 1f);          // sounds stay the ability's own (stsv:ability.&lt;id&gt;.*)
 * </pre>
 * <ul>
 *   <li>Every shape schedules its own later ticks through {@link Sink#later} (tied to the fighter's ctx: gone when they
 *   are), and every one ends by itself; {@link #aura} and {@link #orbit} follow a body through a Supplier and stop when
 *   it returns null.</li>
 *   <li>Budget: one ultimate at most {@link #ULT_BUDGET} particles a tick for all its shapes, one active
 *   {@link #ACTIVE_BUDGET}. Draw a whole skill use through one {@link #capped} sink (VfxWorld.ult/active do it) and the
 *   shapes share it. Each shape's javadoc gives its own peak; every one alone stays under 80.</li>
 *   <li>Motion is cheap with {@link Sink#trail} (a mote the client flies from a to b in n ticks, then gone): crests,
 *   debris, sparks, motes drawn in. Dust lingers 8-40 ticks times its size, so big dust is for flashes and hearts.</li>
 *   <li>Rules: nothing on the caster's own screen, no decal lying on the floor (a wave travels and is gone), an
 *   ultimate lands at once (a thin 0.5 s ring cue at most before it). Fx models (Models.show) still fit on top: a
 *   meteor's rock over {@link #fall}, a shield's shell inside {@link #dome}.</li>
 *   <li>Preview: record a scene in a test with SkillScene (plugin/src/test/.../kit/SkillScene.java, see
 *   SkillFxToolkitTest) to build/skillfx/&lt;name&gt;.json, then
 *   {@code python3 -I tools/abilityfx/skill_preview.py plugin/build/skillfx <out> --only <prefix>} for GIFs and a
 *   contact sheet.</li>
 * </ul>
 *
 * <p>Skill shapes: {@link #explosion}, {@link #shockwave}, {@link #beam}, {@link #lightning}, {@link #pillar},
 * {@link #vortex}, {@link #dome}, {@link #aura}, {@link #dash}, {@link #fall}, {@link #rain}, {@link #breath},
 * {@link #orbit}, {@link #sparkle}, {@link #strike}, {@link #gather}, {@link #pulse}; helpers {@link #shell},
 * {@link #ring}, {@link #trace}, {@link #jagged}, {@link #sphereDir}, {@link #capped}.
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
        REVERSE_PORTAL, WITCH, GUST, WAX_OFF, FIREWORK, LAVA, DRAGON_BREATH, GLOW, SCRAPE, NOTE,
        /** a big dark puff that rises */ LARGE_SMOKE,
        /** the puffy grey-white blast sprite (about a block) */ EXPLOSION,
        /** the warden's ring blast: use one, at most */ SONIC_BOOM,
        /** a pale blue soul that drifts up */ SOUL,
        /** gold-green totem confetti */ TOTEM,
        /** a tall smoke plume that keeps rising for seconds */ CAMPFIRE_SMOKE,
        /** a white puff that rises */ WHITE_SMOKE,
        /** a dust puff off the floor */ DUST_PLUME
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

        /**
         * One mote of rgb that flies in a straight line from at to to in exactly ticks ticks, then is gone (the client
         * moves it smoothly, so one call is a whole moving spark; vanilla's trail particle). Cheap motion: use it for
         * debris, sparks thrown off, motes drawn in, rain.
         */
        default void trail(V at, V to, int rgb, int ticks) {
            dust(to, rgb, rgb, 1f);
        }

        /** One vanilla particle of kind thrown from at with velocity vel (blocks a tick; the client slows it as usual). */
        default void fling(Kind kind, V at, V vel, int rgb) {
            spawn(kind, at, 1, 0, vel.len(), rgb);
        }

        /** The tick this sink is at (what {@link #capped} counts against). */
        default long now() {
            return 0;
        }
    }

    /** Particles a tick one ultimate may spawn (all its shapes together), and one active. */
    public static final int ULT_BUDGET = 120, ACTIVE_BUDGET = 80;

    /**
     * s, but spawning at most perTick particles in any one tick (counted with their counts; a trail or a fling is one):
     * what goes over is left out. Wrap the world's sink once per skill use and draw every shape of it through the
     * wrapper, so the shapes share the budget.
     */
    public static Sink capped(Sink s, int perTick) {
        return new Capped(s, perTick);
    }

    private static final class Capped implements Sink {
        private final Sink s;
        private final int cap;
        private long at = Long.MIN_VALUE;
        private int used;

        Capped(Sink s, int cap) {
            this.s = s;
            this.cap = cap;
        }

        /** How many of n may go this tick. */
        private int take(int n) {
            long now = s.now();
            if (now != at) {
                at = now;
                used = 0;
            }
            int k = Math.max(0, Math.min(n, cap - used));
            used += k;
            return k;
        }

        @Override
        public void dust(V p, int from, int to, float size) {
            if (take(1) > 0) s.dust(p, from, to, size);
        }

        @Override
        public void spawn(Kind kind, V p, int count, double spread, double speed, int rgb) {
            int k = take(count);
            if (k > 0) s.spawn(kind, p, k, spread, speed, rgb);
        }

        @Override
        public void crumbs(V p, int count, double spread, int rgb) {
            int k = take(count);
            if (k > 0) s.crumbs(p, k, spread, rgb);
        }

        @Override
        public void sound(V p, String key, float volume, float pitch) {
            s.sound(p, key, volume, pitch);
        }

        @Override
        public void later(int ticks, Runnable r) {
            s.later(ticks, r);
        }

        @Override
        public void trail(V p, V to, int rgb, int ticks) {
            if (take(1) > 0) s.trail(p, to, rgb, ticks);
        }

        @Override
        public void fling(Kind kind, V p, V vel, int rgb) {
            if (take(1) > 0) s.fling(kind, p, vel, rgb);
        }

        @Override
        public long now() {
            return s.now();
        }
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

    // ------------------------------------------------------------------------------------------
    // Skill shapes (actives and ultimates)
    // ------------------------------------------------------------------------------------------

    private static ThreadLocalRandom rnd() {
        return ThreadLocalRandom.current();
    }

    private static double rand(double a, double b) {
        return a + (b - a) * rnd().nextDouble();
    }

    /** The i-th of n directions spread evenly over a sphere (a Fibonacci lattice), turned by spin. */
    public static V sphereDir(int i, int n, double spin) {
        double y = 1 - 2 * (i + 0.5) / n, rr = Math.sqrt(Math.max(0, 1 - y * y));
        double a = i * 2.399963229728653 + spin;
        return new V(Math.cos(a) * rr, y, Math.sin(a) * rr);
    }

    /** A direction on the floor at angle a. */
    private static V flatDir(double a) {
        return new V(Math.cos(a), 0, Math.sin(a));
    }

    /** n motes on a sphere of radius r round c (each a little off it, so it reads as a shell, not a lattice). */
    public static void shell(Sink s, V c, double r, int n, int from, int to, float size) {
        double spin = rnd().nextDouble(Math.PI * 2);
        for (int i = 0; i < n; i++) fade(s, c.add(sphereDir(i, n, spin), r * rand(0.88, 1.08)), from, to, size);
    }

    /**
     * A jagged line from a to b (midpoint displacement: each half bent sideways by rough times its length), depth
     * times halved: 2^depth + 1 points. What lightning and cracks are drawn along.
     */
    public static List<V> jagged(V a, V b, double rough, int depth) {
        List<V> pts = new java.util.ArrayList<>(List.of(a, b));
        double k = rough;
        for (int d = 0; d < depth; d++) {
            List<V> next = new java.util.ArrayList<>(pts.size() * 2);
            for (int i = 0; i + 1 < pts.size(); i++) {
                V p0 = pts.get(i), p1 = pts.get(i + 1);
                double len = p1.sub(p0).len();
                Frame fr = Frame.look(p0, p1.sub(p0));
                double ang = rnd().nextDouble(Math.PI * 2), off = rnd().nextGaussian() * k * len * 0.5;
                next.add(p0);
                next.add(p0.lerp(p1, 0.5).add(fr.r, Math.cos(ang) * off).add(fr.u, Math.sin(ang) * off));
            }
            next.add(pts.getLast());
            pts = next;
            k *= 0.92;
        }
        return pts;
    }

    /** Points every step along a polyline. */
    private static List<V> resample(List<V> pts, double step) {
        List<V> out = new java.util.ArrayList<>();
        double carry = 0;
        for (int i = 0; i + 1 < pts.size(); i++) {
            V a = pts.get(i), d = pts.get(i + 1).sub(a);
            double len = d.len();
            for (double t = carry; t < len; t += step) out.add(a.add(d, t / Math.max(len, 1e-9)));
            carry = (carry - len) % step;
            if (carry < 0) carry += step;
        }
        out.add(pts.getLast());
        return out;
    }

    /** Every k-th point of pts, at least n... at most n of them, spread evenly. */
    private static List<V> thin(List<V> pts, int n) {
        if (pts.size() <= n) return pts;
        List<V> out = new java.util.ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(pts.get((int) ((long) i * (pts.size() - 1) / Math.max(1, n - 1))));
        return out;
    }

    /**
     * An explosion at c of radius r (1 small .. 4 huge): a white flash and a hot core, a fireball shell swelling out
     * over 4 ticks from core to the ability's colour to its dark edge, a thin shock ring flying out level with it,
     * debris (sparks on trails, falling) and dark smoke rolling up for half a second. Peak ~75 a tick. The caller
     * plays the sound.
     */
    public static void explosion(Sink s, V c, Palette p, double r) {
        s.spawn(Kind.FLASH, c, 1, 0, 0, p.body);
        s.spawn(Kind.EXPLOSION, c, r >= 2 ? 2 : 1, 0.2 * r, 0, 0xFFFFFF);
        for (int i = 0; i < 10; i++) fade(s, c.add(V.random(), rand(0, 0.28 * r)), p.core, p.body, (float) (1.6 + 0.35 * r));
        shell(s, c, 0.38 * r, 22, p.core, p.body, 1.7f);
        // debris: sparks thrown out and up, falling as they go
        for (int i = 0; i < 12; i++) {
            V d = V.random();
            d = new V(d.x(), Math.abs(d.y()) * 0.8 + 0.15, d.z()).norm();
            double far = r * rand(1.3, 2.1);
            V end = c.add(d, far).up(-far * 0.35);
            s.trail(c.add(d, 0.3 * r), end, i % 3 == 0 ? p.core : p.body, rnd().nextInt(8, 14));
        }
        for (int i = 0; i < 5; i++) s.fling(Kind.FIREWORK, c, V.random().mul(0.25 + 0.1 * r), 0xFFFFFF);
        double[] rad = {0.68, 0.9, 1.02};
        int[] n = {30, 28, 22};
        for (int k = 0; k < 3; k++) {
            int kk = k;
            s.later(k + 1, () -> {
                int from = kk == 0 ? p.core : kk == 1 ? p.at(0.35) : p.at(0.6);
                shell(s, c, rad[kk] * r, n[kk], from, kk == 0 ? p.body : p.edge, (float) (1.7 - 0.2 * kk));
                // the shock ring, level, thin, out ahead of the fireball
                ring(s, c.up(-0.1 * r), V.UP, r * (1.15 + 0.55 * kk), 30, kk == 0 ? p.core : p.body, p.edge, 0.85f - 0.1f * kk, jitter(1));
            });
        }
        for (int k = 3; k <= 11; k += 2) {
            int kk = k;
            s.later(k, () -> {
                int smoke = mix(p.edge, 0x3a3a3a, 0.4);
                for (int i = 0; i < 5; i++) {
                    V d = V.random();
                    fade(s, c.add(d, r * rand(0.4, 0.9)).up(0.25 * r + 0.12 * (kk - 3)), p.edge, smoke, (float) (1.8 + 0.25 * r));
                }
                s.fling(Kind.LARGE_SMOKE, c.add(V.random(), 0.5 * r), new V(jitter(0.04), 0.06, jitter(0.04)), 0);
            });
        }
        s.crumbs(c.up(-0.2 * r), (int) (6 + 4 * r), 0.4 * r, p.edge);
    }

    /**
     * A wave along the floor from c out to radius r over ticks ticks (fast first, slowing): a bright crest that moves
     * smoothly (one trail per point), a lip of colour thrown up behind it, the floor's crumbs kicked up at the front,
     * cracks at the middle. It travels and is gone: no mark is left lying on the floor. Peak ~70 a tick.
     */
    public static void shockwave(Sink s, V c, Palette p, double r, int ticks) {
        V at = c.up(0.1);
        double a0 = rnd().nextDouble(Math.PI * 2);
        // the crest: each point a trail straight out to the full radius, so the client moves the ring itself
        for (int i = 0; i < 40; i++) {
            V d = flatDir(a0 + Math.PI * 2 * i / 40);
            s.trail(at.add(d, 0.4), at.add(d, r), i % 2 == 0 ? p.core : p.body, ticks);
        }
        s.crumbs(at, 10, 0.5, p.edge);
        fade(s, at.up(0.15), p.core, p.body, 2f);
        for (int i = 0; i < 4; i++) {
            V d = flatDir(a0 + Math.PI * 2 * i / 4 + jitter(0.4));
            for (double x = 0.4; x < Math.min(r * 0.45, 2.4); x += 0.4) dot(s, at.add(d, x).add(V.random(), 0.05).up(-0.05), p.edge, 0.9f);
        }
        // a second, darker crest a step behind (it never quite catches up)
        s.later(1, () -> {
            for (int i = 0; i < 28; i++) {
                V d = flatDir(a0 + Math.PI * 2 * (i + 0.5) / 28);
                s.trail(at.add(d, 0.4).up(0.25), at.add(d, r * 0.92).up(0.1), i % 2 == 0 ? p.body : p.at(0.75), Math.max(1, ticks - 1));
            }
        });
        double step = (r - 0.4) / ticks;
        for (int k = 1; k < ticks; k++) {
            double rr = 0.4 + step * k;
            int kk = k;
            s.later(k, () -> {
                // the lip thrown up behind the crest: motes that ride out with it for two ticks, rising, and are gone
                int n = (int) Math.clamp(rr * 2 * Math.PI / 0.5, 10, kk == 1 ? 22 : 34);
                double ph = jitter(1), lift = 0.5 * (1 - 0.6 * kk / ticks);
                for (int i = 0; i < n; i++) {
                    V d = flatDir(ph + Math.PI * 2 * i / n);
                    s.trail(at.add(d, rr - 0.35).up(lift * 0.3), at.add(d, rr - 0.3 + 2 * step).up(lift * rand(0.6, 1.1)), i % 3 == 0 ? p.body : p.at(0.7), 2);
                }
                for (int i = 0; i < 6; i++) s.crumbs(at.add(flatDir(rnd().nextDouble(Math.PI * 2)), rr), 2, 0.15, p.edge);
                if (kk % 2 == 1) s.fling(Kind.DUST_PLUME, at.add(flatDir(rnd().nextDouble(Math.PI * 2)), rr), V.UP.mul(0.05), 0);
            });
        }
    }

    /**
     * A beam from from to to held for ticks ticks: it shoots out over the first two, then a bright core with two
     * strands of the ability's colour twisting round it, a flare where it leaves and where it lands, sparks thrown
     * off; at the end it breaks into motes that drift off. width ~0.3 thin .. 1 thick. Peak ~75 a tick.
     */
    public static void beam(Sink s, V from, V to, Palette p, double width, int ticks) {
        V d = to.sub(from);
        double len = d.len();
        Frame fr = Frame.look(from, d);
        int n = (int) Math.clamp(len / 0.22, 8, 26);
        double ph0 = rnd().nextDouble(Math.PI * 2);
        for (int k = 0; k < ticks; k++) {
            int kk = k;
            s.later(k, () -> {
                double reach = kk == 0 ? 0.5 : 1;
                double w = width * (kk == 0 ? 0.6 : 1) * (1 + 0.12 * Math.sin(kk * 1.7));
                int nc = (int) (n * reach);
                for (int i = 0; i < nc; i++) {
                    double t = (i + rnd().nextDouble()) / nc * reach;
                    fade(s, from.add(d, t), p.core, p.body, (float) (0.6 + 0.5 * width));
                }
                int m = (int) (n * 0.65 * reach);
                for (int j = 0; j < 2; j++)
                    for (int i = 0; i < m; i++) {
                        double t = (i + 0.5) / m * reach;
                        double a = ph0 + j * Math.PI + kk * 0.9 + t * len * 2.2;
                        V off = fr.r.mul(Math.cos(a)).add(fr.u, Math.sin(a));
                        fade(s, from.add(d, t).add(off, w * 0.5), j == 0 ? p.body : p.at(0.35), p.edge, (float) (0.8 + 0.4 * width));
                    }
                V end = from.add(d, reach);
                for (int i = 0; i < 3; i++) fade(s, end.add(V.random(), 0.12 * width), p.core, p.body, (float) (1.4 + width));
                fade(s, from.add(V.random(), 0.06), p.core, p.body, 1.2f);
                if (kk % 2 == 0)
                    for (int i = 0; i < 4; i++) {
                        V o = end.add(V.random(), 0.1);
                        s.trail(o, o.add(V.random(), rand(0.6, 1.4)).add(fr.f, -0.4), p.core, 5);
                    }
                if (kk == ticks - 1) {
                    for (int i = 0; i < 10; i++) {
                        V a = from.add(d, rnd().nextDouble());
                        s.trail(a, a.add(V.random(), rand(0.4, 1.0)).up(0.3), i % 2 == 0 ? p.body : p.edge, rnd().nextInt(8, 14));
                    }
                    s.spawn(Kind.FLASH, to, 1, 0, 0, p.body);
                }
            });
        }
        ring(s, from.add(fr.f, 0.3), d, 0.3 + 0.3 * width, 12, p.core, p.body, 0.8f, 0);
    }

    /**
     * Lightning from the sky onto target: a jagged bolt from height above (leaning a little), a hot core with a glow
     * round it, forks off it a tick later, a flicker, a flash and sparks where it strikes and a ring of sparks along
     * the floor. Peak ~75 a tick (plus whatever the caller adds at the strike).
     */
    public static void lightning(Sink s, V target, Palette p, double height, int forks) {
        V top = target.add(new V(jitter(0.25), 1, jitter(0.25)).norm(), height);
        List<V> path = jagged(top, target, 0.55, 5);
        List<V> core = thin(resample(path, 0.2), 40);
        // the core: motes that stay exactly 3 ticks (a bolt flashes and is gone), a glow round it that darkens
        for (V v : core) s.trail(v, v, p.core, 3);
        for (int i = 0; i < core.size(); i += 2) fade(s, core.get(i).add(V.random(), 0.1), p.body, p.edge, 1.4f);
        s.spawn(Kind.FLASH, target, 1, 0, 0, p.body);
        s.spawn(Kind.SPARK, target, 5, 0.3, 0.3, 0xFFFFFF);
        s.crumbs(target, 8, 0.4, p.edge);
        s.later(1, () -> {
            for (int f = 0; f < forks; f++) {
                V from = path.get(rnd().nextInt(path.size() / 5, path.size() * 4 / 5));
                V away = new V(jitter(1), -rand(0.2, 0.8), jitter(1)).norm();
                List<V> fork = thin(resample(jagged(from, from.add(away, height * rand(0.15, 0.3)), 0.5, 3), 0.25), 12);
                for (int i = 0; i < fork.size(); i++) {
                    if (i < fork.size() / 2) s.trail(fork.get(i), fork.get(i), p.core, 3);
                    else fade(s, fork.get(i), p.body, p.edge, 0.8f);
                }
            }
            for (int i = 0; i < core.size(); i += 2) fade(s, core.get(i), p.core, p.body, 0.9f);
            V ground = target.up(0.1);
            for (int i = 0; i < 16; i++) {
                V d = flatDir(Math.PI * 2 * i / 16 + jitter(0.2));
                s.trail(ground.add(d, 0.3), ground.add(d, rand(1.6, 2.6)), i % 2 == 0 ? p.core : p.body, 5);
            }
        });
        // the flicker: half the bolt again, then it is gone
        s.later(3, () -> {
            for (int i = 1; i < core.size(); i += 2) s.trail(core.get(i), core.get(i), p.core, 2);
            s.spawn(Kind.SPARK, target.up(0.4), 4, 0.4, 0.2, 0xFFFFFF);
        });
    }

    /**
     * A column erupting from the floor at base: its front rising to height h over ticks ticks (rings twisting round
     * it, bright at the front), splashing out at the top, then two strands spiralling up it for a few ticks as it
     * falls apart. r its radius (0.6 thin .. 2 wide). Peak ~75 a tick.
     */
    public static void pillar(Sink s, V base, Palette p, double r, double h, int ticks) {
        double ph = rnd().nextDouble(Math.PI * 2);
        s.crumbs(base.up(0.1), 10, 0.4 * r + 0.2, p.edge);
        for (int i = 0; i < 14; i++) {
            V d = flatDir(Math.PI * 2 * i / 14);
            s.trail(base.add(d, r * 0.8).up(0.1), base.add(d, r * 2.2).up(0.25), i % 2 == 0 ? p.body : p.at(0.7), 6);
        }
        int rings = Math.max(ticks, (int) Math.round(h / 0.4));
        for (int k = 0; k < ticks; k++) {
            int i0 = rings * k / ticks, i1 = rings * (k + 1) / ticks;
            boolean last = k == ticks - 1;
            s.later(k, () -> {
                int n = (int) Math.clamp(2 * Math.PI * r / 0.32, 8, 12);
                for (int i = i0; i < i1; i++) {
                    double y = (i + 0.5) / rings * h, front = (double) (i - i0) / Math.max(1, i1 - i0);
                    double rr = r * (1 + 0.12 * Math.sin(y * 2.1)) * (1 - 0.25 * y / h);
                    for (int j = 0; j < n; j++) {
                        double a = ph + Math.PI * 2 * j / n + y * 0.9;
                        fade(s, base.add(flatDir(a), rr).up(y), front > 0.6 ? p.core : p.body, p.edge, (float) (1.0 + 0.25 * r));
                    }
                }
                V top = base.up((double) i1 / rings * h);
                for (int i = 0; i < 3; i++) fade(s, top.add(V.random(), 0.3 * r), p.core, p.body, 1.6f);
                if (last) {
                    for (int i = 0; i < 16; i++) {
                        V d = flatDir(Math.PI * 2 * i / 16 + jitter(0.2));
                        s.trail(top, top.add(d, r * rand(1.4, 2.4)).up(rand(-0.6, 0.6)), i % 2 == 0 ? p.core : p.body, 7);
                    }
                    s.spawn(Kind.FLASH, top, 1, 0, 0, p.body);
                }
            });
        }
        for (int k = ticks; k < ticks + 8; k++) {
            int kk = k - ticks;
            s.later(k, () -> {
                for (int j = 0; j < 2; j++)
                    for (int i = 0; i < 10; i++) {
                        double y = (i + 0.5) / 10 * h * (1 - 0.06 * kk);
                        double a = ph + j * Math.PI + y * 1.6 + kk * 0.7;
                        fade(s, base.add(flatDir(a), r * 0.75).up(y), p.at(0.3 + 0.07 * kk), p.edge, 0.9f);
                    }
            });
        }
    }

    /**
     * A whirlwind at base: three arms spiralling up a funnel (narrow at the floor, r wide at h), turning each tick, bits
     * of floor and motes swept round and up it, held for ticks ticks. Peak ~60 a tick.
     */
    public static void vortex(Sink s, V base, Palette p, double r, double h, int ticks) {
        double ph = rnd().nextDouble(Math.PI * 2);
        for (int k = 0; k < ticks; k++) {
            int kk = k;
            s.later(k, () -> {
                double grow = Math.min(1, (kk + 1) / 4.0), fadeOut = kk > ticks - 4 ? (ticks - kk) / 4.0 : 1;
                // the arms: motes that each ride the turn for two ticks and are gone, so the spiral stays crisp
                for (int arm = 0; arm < 3; arm++)
                    for (int i = 0; i < 16; i++) {
                        double t = (i + 0.5) / 16, y = t * h * grow;
                        double rr = r * (0.18 + 0.82 * Math.pow(t, 0.8)) * fadeOut;
                        double a = ph + kk * 0.6 + arm * Math.PI * 2 / 3 + t * 4.2;
                        int col = arm == 0 ? p.core : t > 0.5 ? p.body : p.at(0.7);
                        s.trail(base.add(flatDir(a), rr).up(y), base.add(flatDir(a + 1.2), rr).up(y + 0.15), col, 2);
                    }
                // haze in the funnel
                for (int i = 0; i < 6; i++) {
                    double t = rnd().nextDouble(), a = rnd().nextDouble(Math.PI * 2);
                    fade(s, base.add(flatDir(a), r * (0.18 + 0.82 * Math.pow(t, 0.8)) * fadeOut * rand(0.7, 1)).up(t * h * grow), p.at(0.6), p.edge, (float) (0.7 + 0.6 * t));
                }
                for (int i = 0; i < 4; i++) {
                    double t = rnd().nextDouble(), a = rnd().nextDouble(Math.PI * 2);
                    V o = base.add(flatDir(a), r * (0.3 + 0.7 * t)).up(t * h * 0.7);
                    s.trail(o, base.add(flatDir(a + 1.4), r * (0.5 + 0.6 * t)).up(t * h * 0.7 + 1.2), i % 2 == 0 ? p.core : p.edge, 6);
                }
                if (kk % 2 == 0) s.crumbs(base.add(flatDir(rnd().nextDouble(Math.PI * 2)), r * 0.25).up(0.1), 3, 0.2, p.edge);
                if (kk % 4 == 0) s.fling(Kind.CLOUD, base.up(0.2), new V(jitter(0.1), 0.05, jitter(0.1)), 0);
            });
        }
    }

    /**
     * A shield bubble round c (radius r): it draws itself from the top down over three ticks (a bright band leading),
     * pulses with a glinting band climbing it every few ticks while it holds (ticks), then breaks into motes. full:
     * a whole sphere (round a body's middle); else a dome on the floor at c. Peak ~65 a tick.
     */
    public static void dome(Sink s, V c, Palette p, double r, int ticks, boolean full) {
        double lowest = full ? -0.92 : 0.04;
        double spin = rnd().nextDouble(Math.PI * 2);
        // the lattice: rings of latitude and arcs of longitude (unit directions)
        List<V> pts = new java.util.ArrayList<>();
        int lats = full ? 7 : 4;
        for (int i = 0; i < lats; i++) {
            double y = lowest + (0.94 - lowest) * i / Math.max(1, lats - 1), rr = Math.sqrt(1 - y * y);
            int n = Math.max(6, (int) Math.round(rr * 2 * Math.PI * r / 0.45));
            for (int j = 0; j < n; j++) {
                double a = spin + Math.PI * 2 * j / n + i * 0.3;
                pts.add(new V(Math.cos(a) * rr, y, Math.sin(a) * rr));
            }
        }
        int mer = 8;
        int along = Math.max(4, (int) Math.round(r * (1 - lowest) * 1.6 / 0.45));
        for (int m = 0; m < mer; m++)
            for (int i = 1; i < along; i++) {
                double y = 1 - (1 - lowest) * i / along, rr = Math.sqrt(Math.max(0, 1 - y * y)), a = spin + Math.PI * 2 * m / mer;
                pts.add(new V(Math.cos(a) * rr, y, Math.sin(a) * rr));
            }
        // it draws itself from the top down, a bright band leading
        for (int k = 0; k < 3; k++) {
            double hi = 1.01 - (1.01 - lowest) * k / 3, lo = 1.01 - (1.01 - lowest) * (k + 1) / 3 - 0.01;
            s.later(k, () -> {
                int drawn = 0;
                for (V d : pts)
                    if (d.y() <= hi && d.y() > lo && drawn++ < 52) fade(s, c.add(d, r), p.at(0.3), p.edge, 0.8f);
                ring(s, c.up(lo * r), V.UP, r * Math.sqrt(Math.max(0, 1 - lo * lo)), 22, p.core, p.body, 1.1f, jitter(1));
            });
        }
        // while it holds: a glinting band climbs it every few ticks
        for (int k = 4; k < ticks; k += 4) {
            int kk = k;
            s.later(k, () -> {
                double y = lowest + (1 - lowest) * ((kk / 4) % 4 + 0.5) / 4;
                ring(s, c.up(y * r), V.UP, r * Math.sqrt(1 - y * y) * 1.01, 20, p.core, p.body, 0.8f, jitter(3));
                for (int i = 0; i < 14; i++) fade(s, c.add(pts.get(rnd().nextInt(pts.size())), r * 1.01), p.body, p.edge, 0.7f);
                s.spawn(Kind.END_ROD, c.add(pts.get(rnd().nextInt(pts.size())), r), 1, 0.05, 0.01, 0);
            });
        }
        // and breaks into motes
        s.later(Math.max(3, ticks), () -> {
            for (int i = 0; i < 26; i++) {
                V d = pts.get(rnd().nextInt(pts.size()));
                s.trail(c.add(d, r), c.add(d, r * rand(1.2, 1.5)).up(0.2), i % 2 == 0 ? p.body : p.edge, rnd().nextInt(6, 11));
            }
            ring(s, c.up(full ? 0 : 0.1), V.UP, r * 1.05, 24, p.core, p.edge, 0.9f, 0);
        });
    }

    /**
     * An aura round a body for ticks ticks, following it: where(…) gives its feet each tick (null: it is gone, the aura
     * stops). Two motes spiralling up it, wisps rising off it, flecks of the dark edge, a thin ring round the waist
     * every few ticks. h the body's height. Light: ~12 a tick (it is for a buff that lasts).
     */
    public static void aura(Sink s, java.util.function.Supplier<V> where, Palette p, double h, int ticks) {
        double ph = rnd().nextDouble(Math.PI * 2);
        for (int k = 0; k < ticks; k++) {
            int kk = k;
            s.later(k, () -> {
                V feet = where.get();
                if (feet == null) return;
                for (int i = 0; i < 2; i++) {
                    double y = ((kk * 0.13 + i * 0.5) % 1) * h * 1.05, a = ph + kk * 0.45 + i * Math.PI;
                    fade(s, feet.add(flatDir(a), 0.55 - 0.15 * y / h).up(y), p.core, p.body, 0.9f);
                }
                for (int i = 0; i < 2; i++) {
                    V o = feet.add(flatDir(rnd().nextDouble(Math.PI * 2)), rand(0.35, 0.55)).up(rnd().nextDouble(h * 0.8));
                    s.trail(o, o.up(rand(0.5, 0.9)), i == 0 ? p.body : p.at(0.3), 6);
                }
                fade(s, feet.add(flatDir(rnd().nextDouble(Math.PI * 2)), 0.5).up(rnd().nextDouble(h)), p.at(0.7), p.edge, 1.1f);
                if (kk % 6 == 0) ring(s, feet.up(h * 0.45), V.UP, 0.7, 12, p.body, p.edge, 0.7f, ph + kk * 0.3);
            });
        }
    }

    /**
     * A dash from from to to (feet), already made: afterimages of the body (h tall) along the way fading from the
     * edge colour at the start to the colour near the end, streaks of air along it, motes zipping after the body,
     * a puff where it left. Drawn over two ticks. Peak ~75 a tick.
     */
    public static void dash(Sink s, V from, V to, Palette p, double h) {
        V d = to.sub(from);
        double len = d.len();
        Frame fr = Frame.look(from, d.flat().len() < 1e-3 ? new V(0, 0, 1) : d.flat());
        int ghosts = (int) Math.clamp(len / 1.6, 2, 5);
        s.spawn(Kind.CLOUD, from.up(0.3), 2, 0.2, 0.03, 0);
        s.crumbs(from.up(0.1), 8, 0.3, p.edge);
        // afterimages: the oldest (nearest the start) darkest and first gone
        for (int g = 0; g < ghosts; g++) {
            double t = (g + 1.0) / (ghosts + 1);
            V at = from.add(d, t);
            int col = p.at(0.8 - 0.6 * t);
            int life = 4 + 2 * g;
            s.later(g, () -> ghost(s, at, fr, h, col, life));
        }
        for (int j = 0; j < 2; j++) {
            int jj = j;
            s.later(j, () -> {
                for (int l = 0; l < 3; l++) {
                    double a = rnd().nextDouble(Math.PI * 2);
                    V off = fr.r.mul(Math.cos(a) * 0.55).add(fr.u, Math.sin(a) * 0.6).up(h * 0.5);
                    V a0 = from.add(d, rand(0, 0.3) + 0.5 * jj).add(off), a1 = a0.add(d, rand(0.3, 0.5));
                    trace(s, a0, a1, p, 0.32, 0.8f);
                }
                for (int i = 0; i < 6; i++) {
                    V o = from.add(d, rand(0, 0.4)).up(rand(0.2, h)).add(fr.r, jitter(0.5));
                    s.trail(o, o.add(d, rand(0.55, 0.9)), i % 2 == 0 ? p.core : p.body, 4);
                }
            });
        }
    }

    /** A body's outline at feet facing fr.f (head, shoulders, flanks, legs; ~24 motes), each lasting life ticks. */
    private static void ghost(Sink s, V feet, Frame fr, double h, int rgb, int life) {
        double k = h / 1.8;
        List<V> pts = new java.util.ArrayList<>();
        V head = feet.up(1.6 * k);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            pts.add(head.add(fr.r, Math.cos(a) * 0.24 * k).up(Math.sin(a) * 0.24 * k));
        }
        for (int i = 0; i < 5; i++) {
            double y = (1.32 - 0.6 * i / 4) * k;
            pts.add(feet.up(y).add(fr.r, 0.32 * k));
            pts.add(feet.up(y).add(fr.r, -0.32 * k));
        }
        for (int i = 0; i < 3; i++) {
            double y = 0.65 * k * (1 - i / 2.5);
            pts.add(feet.up(y).add(fr.r, 0.13 * k));
            pts.add(feet.up(y).add(fr.r, -0.13 * k));
        }
        for (V v : pts) s.trail(v, v.add(fr.f, 0.12), rgb, life);
    }

    /**
     * Something falling from from onto to in ticks ticks (a meteor, a spear from the sky): a hot head (r its radius)
     * with a tail of colour and dark smoke streaming behind, sparks peeling off; landed runs (if not null) the tick it
     * lands, which is where the caller sets off its explosion. Peak ~45 a tick.
     */
    public static void fall(Sink s, V from, V to, Palette p, double r, int ticks, Runnable landed) {
        V d = to.sub(from);
        Frame fr = Frame.look(from, d);
        for (int k = 0; k < ticks; k++) {
            double t0 = (double) k / ticks, t1 = (k + 1.0) / ticks;
            s.later(k, () -> {
                V a = from.add(d, t0), b = from.add(d, t1);
                for (int i = 0; i < 6; i++) fade(s, b.add(V.random(), r * rand(0.1, 0.5)), p.core, p.body, (float) (1.0 + r));
                for (int i = 0; i < 6; i++) {
                    V o = b.add(V.random(), r * rand(0, 0.45));
                    s.trail(o, o.add(d, 1.0 / ticks), p.core, 1);
                }
                int m = 14;
                for (int i = 0; i < m; i++) {
                    double t = (double) i / m;
                    V on = a.lerp(b, t);
                    double a1 = rnd().nextDouble(Math.PI * 2), w = r * (0.25 + 0.5 * (1 - t));
                    V off = fr.r.mul(Math.cos(a1)).add(fr.u, Math.sin(a1));
                    fade(s, on.add(off, w * rnd().nextDouble()), t > 0.5 ? p.at(0.4) : p.at(0.7), p.edge, (float) (0.7 + 0.6 * r));
                }
                for (int i = 0; i < 3; i++) {
                    V o = b.add(V.random(), r * 0.4);
                    s.trail(o, o.add(d.norm(), -rand(1.5, 3)).add(V.random(), 0.8), i == 0 ? p.core : p.body, 6);
                }
                s.fling(Kind.LARGE_SMOKE, a, d.norm().mul(-0.05), 0);
            });
        }
        if (landed != null) s.later(ticks, landed);
    }

    /**
     * Rain over a disc round c (radius r, its floor at c.y): drops streaks falling from fall high, each a column of
     * three motes, a splash where it lands, spread over ticks ticks. Light: one call is about drops * 5 particles in
     * all.
     */
    public static void rain(Sink s, V c, Palette p, double r, double fall, int drops, int ticks) {
        for (int i = 0; i < drops; i++) {
            int when = ticks <= 1 ? 0 : rnd().nextInt(ticks);
            s.later(when, () -> {
                double a = rnd().nextDouble(Math.PI * 2), rr = r * Math.sqrt(rnd().nextDouble());
                V ground = c.add(flatDir(a), rr).up(0.1);
                V slant = new V(0.15, 0, 0.1);
                int dur = (int) Math.max(3, fall / 1.4);
                for (int j = 0; j < 3; j++) {
                    V top = ground.up(fall + 0.45 * j).add(slant, fall);
                    s.trail(top, ground.up(0.45 * j), j == 0 ? p.core : p.body, dur);
                }
                s.later(dur, () -> {
                    for (int j = 0; j < 4; j++) fade(s, ground.add(flatDir(Math.PI * j / 2 + a), 0.22).up(0.1), p.body, p.edge, 0.7f);
                    s.crumbs(ground, 1, 0.1, p.edge);
                });
            });
        }
    }

    /**
     * A cone of breath (fire, frost, poison) out of from along dir, len long, half-angle angle (radians), for ticks
     * ticks: streams of motes flowing out, puffs swelling as they go (core at the mouth, the colour, then the edge and
     * smoke at its end). Peak ~40 a tick.
     */
    public static void breath(Sink s, V from, V dir, Palette p, double len, double angle, int ticks) {
        Frame fr = Frame.look(from, dir);
        for (int k = 0; k < ticks; k++) {
            int kk = k;
            s.later(k, () -> {
                for (int i = 0; i < 14; i++) {
                    double a = rnd().nextDouble(Math.PI * 2), sp = Math.tan(angle) * Math.sqrt(rnd().nextDouble());
                    V d = fr.f.add(fr.r, Math.cos(a) * sp).add(fr.u, Math.sin(a) * sp).norm();
                    s.trail(from.add(d, 0.3), from.add(d, len * rand(0.75, 1.05)), i % 3 == 0 ? p.core : p.body, rnd().nextInt(6, 9));
                }
                for (int i = 0; i < 14; i++) {
                    double t = Math.pow(rnd().nextDouble(), 0.8), a = rnd().nextDouble(Math.PI * 2);
                    double sp = Math.tan(angle) * Math.sqrt(rnd().nextDouble()) * t * len;
                    V at = from.add(fr.f, t * len).add(fr.r, Math.cos(a) * sp).add(fr.u, Math.sin(a) * sp);
                    fade(s, at, p.at(t * 0.8), p.at(Math.min(1, t * 0.8 + 0.4)), (float) (0.8 + 1.6 * t));
                }
                fade(s, from.add(V.random(), 0.06), p.core, p.body, 1.2f);
                if (kk % 2 == 0) s.fling(Kind.LARGE_SMOKE, from.add(fr.f, len * 0.9), fr.f.mul(0.06).up(0.03), 0);
            });
        }
    }

    /**
     * motes motes orbiting round what where(…) gives (a body's middle; null: stop) at radius r for ticks ticks, each on
     * its own tilted orbit, a short dark tail behind it. ~3 a mote a tick.
     */
    public static void orbit(Sink s, java.util.function.Supplier<V> where, Palette p, double r, int motes, int ticks) {
        double ph = rnd().nextDouble(Math.PI * 2);
        for (int k = 0; k < ticks; k++) {
            int kk = k;
            s.later(k, () -> {
                V c = where.get();
                if (c == null) return;
                for (int m = 0; m < motes; m++) {
                    double tilt = 0.5 * Math.sin(m * 2.1 + ph), base = ph + m * Math.PI * 2 / motes;
                    for (int j = 0; j < 3; j++) {
                        double a = base + (kk - j * 0.35) * 0.4;
                        V at = c.add(new V(Math.cos(a) * r, Math.sin(a) * r * tilt, Math.sin(a) * r));
                        if (j == 0) fade(s, at, p.core, p.body, 1.0f);
                        else fade(s, at, j == 1 ? p.body : p.at(0.75), p.edge, 0.7f - 0.15f * j);
                    }
                }
            });
        }
    }

    /**
     * n glints in a ball of radius r round c, twinkling one after another over 6 ticks: each a bright centre and a
     * four-pointed star of thin rays (in the plane facing from, e.g. the caster's eyes). ~25 a tick for n 8.
     */
    public static void sparkle(Sink s, V c, V from, Palette p, double r, int n) {
        Frame fr = Frame.look(c, c.sub(from));
        for (int i = 0; i < n; i++) {
            V at = c.add(V.random(), r * Math.cbrt(rnd().nextDouble()));
            double size = rand(0.18, 0.32);
            s.later(i * 6 / Math.max(1, n), () -> {
                fade(s, at, 0xFFFFFF, p.core, 1.5f);
                for (int q = 0; q < 4; q++) {
                    double a = Math.PI / 2 * q + 0.3;
                    V d = fr.r.mul(Math.cos(a)).add(fr.u, Math.sin(a));
                    fade(s, at.add(d, size * 0.5), p.core, p.body, 0.8f);
                    fade(s, at.add(d, size), p.body, p.edge, 0.55f);
                }
                if (rnd().nextInt(3) == 0) s.spawn(Kind.END_ROD, at, 1, 0, 0.01, 0);
            });
        }
    }

    /**
     * A skill landing on a body (its middle c) from toward (where it came from): a flash and a hot heart, spikes of
     * light shot out the far side and round, a ring square to the blow and a wider one after, sparks. power 1 an
     * active's hit, 2 an ultimate's. Peak ~55 a tick.
     */
    public static void strike(Sink s, V c, V toward, Palette p, double power) {
        V n = c.sub(toward).norm();
        Frame fr = Frame.look(c, n);
        s.spawn(Kind.FLASH, c, 1, 0, 0, p.body);
        for (int i = 0; i < 6; i++) fade(s, c.add(V.random(), 0.12 * power), p.core, p.body, (float) (1.5 + 0.4 * power));
        int spikes = (int) (6 + 4 * power);
        for (int i = 0; i < spikes; i++) {
            double a = Math.PI * 2 * i / spikes + jitter(0.25);
            V d = fr.f.mul(rand(0.3, 1.2)).add(fr.r, Math.cos(a)).add(fr.u, Math.sin(a)).norm();
            double far = power * rand(0.9, 1.5);
            s.trail(c.add(d, 0.3 * far), c.add(d, far * 1.3), p.core, 4);
            // the spike itself: bright near the body, the colour, then dark at its point
            fade(s, c.add(d, 0.3 * far), p.core, p.body, 1.0f);
            fade(s, c.add(d, 0.6 * far), p.body, p.edge, 0.75f);
        }
        V front = c.add(n, 0.25);
        ring(s, front, n, 0.45 * power, 16, p.core, p.body, 0.9f, jitter(1));
        s.fling(Kind.CRIT, c, n.mul(0.4), 0xFFFFFF);
        s.spawn(Kind.CRIT, c, (int) (4 + 2 * power), 0.2, 0.45, 0xFFFFFF);
        s.later(1, () -> {
            ring(s, front.add(n, 0.15), n, 0.95 * power, 26, p.body, p.edge, 0.8f, jitter(1));
            for (int i = 0; i < 5; i++) fade(s, c.add(V.random(), 0.3 * power), p.at(0.6), p.edge, 1.2f);
        });
    }

    /**
     * Gathering power at c over ticks ticks (a wind-up): motes drawn in from a ball of radius r to the middle, the
     * middle swelling brighter, a thin ring closing in on the last tick. Peak ~30 a tick.
     */
    public static void gather(Sink s, V c, Palette p, double r, int ticks) {
        for (int k = 0; k < ticks; k++) {
            int kk = k;
            s.later(k, () -> {
                double grow = (kk + 1.0) / ticks;
                for (int i = 0; i < 10; i++) {
                    V d = V.random();
                    s.trail(c.add(d, r * rand(0.8, 1.1)), c.add(d, 0.08), i % 3 == 0 ? p.core : p.body, rnd().nextInt(5, 9));
                }
                for (int i = 0; i < 2 + (int) (4 * grow); i++) fade(s, c.add(V.random(), 0.1 * grow), p.core, p.body, (float) (0.8 + 1.2 * grow));
                if (kk == ticks - 1) {
                    for (int i = 0; i < 20; i++) {
                        V d = flatDir(Math.PI * 2 * i / 20);
                        s.trail(c.add(d, r), c.add(d, 0.15), p.core, 4);
                    }
                }
            });
        }
    }

    /**
     * A thin ring of air flying out from c square to normal, from radius 0.3 to r in ticks ticks, moving smoothly (one
     * trail a point) with a second fainter one a tick behind. Use it at a cast, a burst, a landing. ~40 a call.
     */
    public static void pulse(Sink s, V c, V normal, Palette p, double r, int ticks) {
        Frame fr = Frame.look(c, normal);
        double ph = rnd().nextDouble(Math.PI * 2);
        for (int j = 0; j < 2; j++) {
            int jj = j;
            s.later(j, () -> {
                int n = jj == 0 ? 26 : 16;
                for (int i = 0; i < n; i++) {
                    double a = ph + Math.PI * 2 * i / n;
                    V d = fr.r.mul(Math.cos(a)).add(fr.u, Math.sin(a));
                    s.trail(c.add(d, 0.3), c.add(d, r * (jj == 0 ? 1 : 0.85)), jj == 0 ? (i % 2 == 0 ? p.core : p.body) : p.edge, ticks);
                }
            });
        }
    }
}
