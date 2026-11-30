package dev.stsv.core.minigame.ability.kit;

import dev.stsv.core.minigame.ability.kit.Vfx.Frame;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The look and sound of a left click (the basic attack), the same for every ability and chosen by its weapon's fx
 * (weapon.fx in its file): a melee weapon's swing in a three-hit combo and what a landed hit leaves on the victim, a
 * staff's bolt (its flare, its glowing head and trail, its end). The ability's own swing()/bolt() hooks add their
 * signature on top. One instance per fighter (it keeps the combo); it draws through a {@link Sink}.
 *
 * <p>Combo: a swing at (near) full charge is a combo step; three of them, each less than {@link #COMBO_GAP} ticks after
 * the last, and the third is the finisher (wider, heavier, louder). A swing before the weapon has charged is only a
 * faint short arc, so clicking fast does not fill the screen.
 */
public final class BasicFx {

    /** How a weapon's basic attack looks. The first four are melee, the rest a bolt's look. */
    public enum Style {
        /** swords, sickles, daggers, discs: a crescent sweep */
        SLASH,
        /** spears, a rapier, a needle, a harpoon: a streak straight out */
        THRUST,
        /** hammers, a mace, a pickaxe: overhead and down, a ring on the floor */
        SMASH,
        /** gloves: a quick jab, rings of air off the fist */
        FIST,
        ORB, FLAME, SHARD, ARROW, CARD, GUST, STAR, VOID, SPIRIT, MASK, DRAGON;

        public boolean melee() {
            return ordinal() <= FIST.ordinal();
        }

        /** weapon.fx of a file: empty for the attack's default (slash, orb). */
        public static Style parse(String name, boolean melee, String id) {
            if (name == null || name.isBlank()) return melee ? SLASH : ORB;
            Style s;
            try {
                s = valueOf(name.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(id + ": weapon.fx 는 " + java.util.Arrays.toString(values()).toLowerCase(Locale.ROOT) + " 중 하나");
            }
            if (s.melee() != melee) throw new IllegalArgumentException(id + ": weapon.fx " + name + " 는 " + (melee ? "bolt" : "melee") + " 용");
            return s;
        }
    }

    /** Where the attacker is: eyes, where they look, the floor under them. */
    public record Pose(V eye, V look, double feet) {}

    /** One swing: its tick, its step in the combo (0: not charged), its frame, which way it goes. */
    public record Swing(long tick, int step, Frame frame, int dir, double roll) {
        public boolean full() {
            return step > 0;
        }

        public boolean finisher() {
            return step == 3;
        }
    }

    /** Ticks after a full swing within which the next one carries the combo on. */
    public static final int COMBO_GAP = 30;

    private final Style style;
    private final Palette pal, dim;
    private final double reach;
    private Swing cur;
    private long lastFull = Long.MIN_VALUE / 2, drawn = Long.MIN_VALUE / 2, hitAt = Long.MIN_VALUE / 2;
    private int step;
    /** a bolt's hit was just drawn (its end, which comes right after, then leaves out what the hit drew) */
    private boolean struck;

    public BasicFx(Style style, Palette pal, double reach) {
        this.style = style;
        this.pal = pal;
        this.dim = new Palette(pal.body(), pal.at(0.7), pal.edge());
        this.reach = Math.clamp(reach, 2.4, 4);
    }

    public BasicFx(AbilitySpec spec) {
        this(spec.weapon().fx(), spec.palette(), spec.weapon().reach());
    }

    public Style style() {
        return style;
    }

    public Palette palette() {
        return pal;
    }

    /** The swing of this tick (made once a tick, by whichever of the swing and its hit comes first). */
    Swing begin(Pose pose, double charge, long now) {
        if (cur != null && cur.tick() == now) return cur;
        boolean full = charge >= 0.9;
        if (full) {
            step = now - lastFull > COMBO_GAP ? 1 : step % 3 + 1;
            lastFull = now;
        }
        int st = full ? step : 0;
        V f = pose.look().norm();
        double y = Math.clamp(f.y(), -0.6, 0.6);
        V flat = f.flat().len() < 1e-3 ? new V(0, 0, 1) : f.flat().norm().mul(Math.sqrt(1 - y * y));
        V look = new V(flat.x(), y, flat.z());
        V o = pose.eye().up(-0.45);
        double roll = switch (st) {
            case 1 -> 0.55;
            case 2 -> -0.5;
            case 3 -> 0.18;
            default -> ThreadLocalRandom.current().nextBoolean() ? 0.3 : -0.3;
        };
        cur = new Swing(now, st, Frame.look(o, look).roll(roll), st == 2 ? -1 : 1, roll);
        return cur;
    }

    // ------------------------------------------------------------------------------------------
    // The swing
    // ------------------------------------------------------------------------------------------

    /** A left click with a melee weapon, charge 0..1 of the weapon's full attack. */
    public Swing swing(Sink s, Pose pose, double charge, long now) {
        Swing w = begin(pose, charge, now);
        if (drawn == now || !style.melee()) return w;
        drawn = now;
        switch (style) {
            case THRUST -> thrust(s, w);
            case SMASH -> smash(s, w, pose);
            case FIST -> fist(s, w);
            default -> slash(s, w);
        }
        return w;
    }

    private void slash(Sink s, Swing w) {
        Frame fr = w.frame();
        V ear = fr.o();
        if (!w.full()) {
            Vfx.arc(s, fr.moved(fr.o().add(fr.f(), 0.3)), dim, 1.7, 1.3, 0, w.dir(), 2, 0.2, 0.6f);
            Vfx.sound(s, ear, "entity.player.attack.sweep", 0.15f, 1.7f);
            return;
        }
        double r = Math.clamp(reach * 0.7, 2.0, 2.5);
        if (w.finisher()) {
            Vfx.arc(s, fr, pal, r + 0.3, 3.5, 0, w.dir(), 4, 0.9, 1.2f);
            s.later(1, () -> s.spawn(Kind.SWEEP, fr.at(r * 0.85, 0, 0), 1, 0, 0, 0xFFFFFF));
            Vfx.sound(s, ear, "entity.player.attack.sweep", 0.5f, 0.8f);
            Vfx.sound(s, ear, "entity.player.attack.strong", 0.35f, 0.9f);
        } else {
            Vfx.arc(s, fr, pal, r, 2.45, 0, w.dir(), 3, 0.62, 1.05f);
            Vfx.sound(s, ear, "entity.player.attack.sweep", 0.42f, w.step() == 1 ? 1.15f : 1.3f);
        }
    }

    private void thrust(Sink s, Swing w) {
        Frame fr = w.frame().roll(-w.roll() * 0.5);
        double off = w.step() == 1 ? 0.16 : w.step() == 2 ? -0.16 : 0;
        V from = fr.at(0.45, 0.28 + off * 0.5, -0.02), to = fr.at(reach * 0.95 + (w.finisher() ? 0.5 : 0), off, w.step() == 2 ? -0.08 : 0.04);
        if (!w.full()) {
            Vfx.streak(s, from, from.lerp(to, 0.8), dim, 1, 0.06, 0.6f);
            Vfx.sound(s, fr.o(), "item.trident.throw", 0.15f, 1.8f);
            return;
        }
        if (w.finisher()) {
            Vfx.streak(s, from, to, pal, 2, 0.24, 1.15f);
            for (int side = -1; side <= 1; side += 2) {
                V t = to.add(fr.r(), side * 0.45).add(fr.f(), -0.5);
                s.later(1, () -> Vfx.trace(s, from.lerp(t, 0.25), t, dim, 0.2, 0.8f));
            }
            s.later(2, () -> Vfx.ring(s, to.add(fr.f(), 0.35), fr.f(), 0.55, 16, pal.body(), pal.edge(), 0.75f, 0));
            Vfx.sound(s, fr.o(), "item.trident.throw", 0.45f, 1.05f);
            Vfx.sound(s, fr.o(), "entity.player.attack.sweep", 0.3f, 1.5f);
        } else {
            Vfx.streak(s, from, to, pal, 2, 0.15, 1.0f);
            Vfx.sound(s, fr.o(), "item.trident.throw", 0.38f, w.step() == 1 ? 1.4f : 1.55f);
        }
    }

    private void smash(Sink s, Swing w, Pose pose) {
        Frame base = w.frame().roll(-w.roll());     // level again, then stood on its end
        double lean = w.step() == 1 ? 0.3 : w.step() == 2 ? -0.3 : 0;
        Frame fr = base.roll(Math.PI / 2 + lean).moved(base.o().up(0.15));
        if (!w.full()) {
            Vfx.arc(s, fr, dim, 1.5, 1.6, 0.5, 1, 2, 0.2, 0.6f);
            Vfx.sound(s, fr.o(), "entity.player.attack.sweep", 0.15f, 1.2f);
            return;
        }
        boolean fin = w.finisher();
        double r = fin ? 2.25 : 1.95;
        V end = Vfx.arc(s, fr, pal, r, 2.35, 0.45, 1, 3, fin ? 0.85 : 0.6, fin ? 1.2f : 1.05f);
        V ground = new V(end.x(), pose.feet(), end.z());
        s.later(3, () -> {
            Vfx.groundWave(s, ground, pal, fin ? 2.8 : 1.6, fin ? 4 : 3, fin ? 12 : 8);
            Vfx.sound(s, ground, fin ? "item.mace.smash_ground_heavy" : "item.mace.smash_ground", fin ? 0.45f : 0.4f, fin ? 0.95f : 1.15f);
        });
        Vfx.sound(s, fr.o(), "entity.player.attack.sweep", 0.4f, fin ? 0.5f : 0.68f);
        if (fin) Vfx.sound(s, fr.o(), "entity.player.attack.strong", 0.35f, 0.7f);
    }

    private void fist(Sink s, Swing w) {
        Frame fr = w.frame().roll(-w.roll());
        int hand = w.step() == 2 ? -1 : 1;
        V from = fr.at(0.35, 0.32 * hand, -0.1), to = fr.at(reach * 0.85, 0.06 * hand, 0);
        if (!w.full()) {
            Vfx.streak(s, from, from.lerp(to, 0.7), dim, 1, 0.05, 0.6f);
            Vfx.sound(s, fr.o(), "entity.player.attack.sweep", 0.12f, 1.9f);
            return;
        }
        V f = fr.f();
        if (w.finisher()) {
            Vfx.streak(s, from, to, pal, 2, 0.22, 1.15f);
            for (int i = 0; i < 3; i++) {
                int k = i;
                s.later(2 + i, () -> Vfx.ring(s, to.add(f, 0.45 * k), f, 0.35 + 0.3 * k, 12 + 4 * k, k == 0 ? pal.core() : pal.body(), pal.edge(),
                        0.85f - 0.1f * k, k));
            }
            s.later(2, () -> s.spawn(Kind.GUST, to.add(f, 0.4), 1, 0, 0, 0xFFFFFF));
            Vfx.sound(s, fr.o(), "entity.breeze.shoot", 0.35f, 0.8f);
            Vfx.sound(s, fr.o(), "entity.player.attack.sweep", 0.3f, 1.3f);
        } else {
            Vfx.streak(s, from, to, pal, 1, 0.13, 0.95f);
            s.later(1, () -> Vfx.ring(s, to, f, 0.28, 10, pal.core(), pal.body(), 0.8f, 0));
            s.later(2, () -> Vfx.ring(s, to.add(f, 0.25), f, 0.52, 14, pal.body(), pal.edge(), 0.65f, 0.3));
            Vfx.sound(s, fr.o(), "entity.player.attack.sweep", 0.25f, 1.75f);
            Vfx.sound(s, fr.o(), "item.trident.throw", 0.18f, 1.9f);
        }
    }

    // ------------------------------------------------------------------------------------------
    // A landed hit
    // ------------------------------------------------------------------------------------------

    /**
     * A basic hit landed on a body whose middle is mid (bolt: by this weapon's bolt). charge: the swing's, as for
     * {@link #swing}; the swing of this tick is used when it was already made.
     */
    public void hit(Sink s, Pose attacker, V mid, double charge, long now, boolean bolt) {
        V toward = attacker.eye().sub(mid);
        toward = new V(toward.x(), toward.y() * 0.4, toward.z()).norm();
        if (bolt) {
            boltHit(s, mid, toward);
            return;
        }
        Swing w = begin(attacker, charge, now);
        boolean first = hitAt != now;
        hitAt = now;
        double power = !w.full() ? 0.55 : w.finisher() ? 1.6 : 1.0;
        if (!first) power = Math.min(power, 0.6);
        double pw = power;
        V n = toward;
        s.later(style == Style.THRUST && w.full() ? 2 : 1, () -> landed(s, w, mid, n, pw));
    }

    private void landed(Sink s, Swing w, V mid, V n, double power) {
        boolean fin = w.finisher() && power > 1;
        if (!w.full() || power < 0.7) {
            Vfx.tap(s, mid, n, pal);
            Vfx.sound(s, mid, "entity.player.attack.weak", 0.3f, 1.2f);
            return;
        }
        Vfx.impact(s, mid, n, pal, power);
        if (fin) s.spawn(Kind.FLASH, mid.add(n, 0.3), 1, 0, 0, pal.core());
        if (w.full()) s.later(1, () -> mark(s, w, mid, n, fin));
        float pitch = 1f + (w.step() - 2) * 0.08f;
        switch (style) {
            case THRUST -> {
                Vfx.sound(s, mid, "item.trident.hit", 0.45f, 1.3f * pitch);
                Vfx.sound(s, mid, "entity.player.attack.crit", 0.35f, 1.35f);
            }
            case SMASH -> {
                Vfx.sound(s, mid, "entity.player.attack.strong", 0.5f, 0.7f * pitch);
                Vfx.sound(s, mid, "entity.iron_golem.attack", 0.3f, 0.95f);
            }
            case FIST -> {
                Vfx.sound(s, mid, "entity.player.attack.knockback", 0.5f, 1.0f * pitch);
                Vfx.sound(s, mid, "entity.zombie.attack_wooden_door", 0.18f, 1.6f);
            }
            default -> {
                Vfx.sound(s, mid, "entity.player.attack.crit", 0.45f, 1.1f * pitch);
                Vfx.sound(s, mid, "entity.player.attack.strong", 0.32f, 1.25f);
            }
        }
        if (fin) {
            Vfx.sound(s, mid, "entity.player.attack.knockback", 0.5f, 0.8f);
            if (style == Style.FIST) Vfx.sound(s, mid, "entity.wind_charge.wind_burst", 0.35f, 1.2f);
            if (style == Style.SMASH) Vfx.sound(s, mid, "item.mace.smash_ground_heavy", 0.3f, 1.1f);
        }
    }

    private void mark(Sink s, Swing w, V mid, V n, boolean fin) {
        switch (style) {
            case THRUST -> {
                Vfx.spikes(s, mid.add(n, 0.42), n, pal, fin ? 10 : 6, fin ? 0.6 : 0.4);
                if (fin) {
                    V back = mid.add(n, -0.45);
                    Vfx.spikes(s, back, n.mul(-1), pal, 7, 0.55);
                    for (int i = 1; i <= 5; i++) Vfx.fade(s, back.add(n, -0.2 * i), pal.body(), pal.edge(), 1.0f - i * 0.12f);
                }
            }
            case SMASH -> {
                Vfx.mark(s, mid, n, V.UP, pal, fin ? 1.4 : 1.0, false);
                if (fin) s.crumbs(new V(mid.x(), mid.y() - 0.9, mid.z()), 5, 0.3, pal.edge());
            }
            case FIST -> {
                Vfx.ring(s, mid.add(n, 0.45), n, 0.3, 10, pal.core(), pal.body(), 0.8f, 0);
                s.later(1, () -> Vfx.ring(s, mid.add(n, 0.5), n, 0.58, 14, pal.body(), pal.edge(), 0.65f, 0.2));
                if (fin) {
                    s.later(2, () -> Vfx.ring(s, mid.add(n, 0.55), n, 0.85, 18, pal.at(0.6), pal.edge(), 0.6f, 0.1));
                    s.spawn(Kind.GUST, mid, 1, 0, 0, 0xFFFFFF);
                }
            }
            default -> Vfx.mark(s, mid, n, w.frame().r().mul(w.dir()), pal, fin ? 1.5 : 1.1, fin);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Bolts
    // ------------------------------------------------------------------------------------------

    /** A staff fired: the flare at its tip and the shot's look (call fly every tick it moves, end once). */
    public Shot shot(Sink s, Pose pose) {
        Frame fr = Frame.look(pose.eye(), pose.look());
        V tip = fr.at(0.85, 0.28, -0.22);
        Vfx.muzzle(s, tip, fr.f(), pal);
        Kind k = accent();
        if (k != null) s.spawn(k, tip, 2, 0.05, 0.02, pal.body());
        switch (style) {
            case FLAME -> Vfx.sound(s, tip, "entity.blaze.shoot", 0.3f, 1.5f);
            case SHARD -> Vfx.sound(s, tip, "block.amethyst_block.hit", 0.5f, 1.6f);
            case ARROW -> Vfx.sound(s, tip, "entity.arrow.shoot", 0.25f, 1.3f);
            case CARD -> Vfx.sound(s, tip, "item.book.page_turn", 0.4f, 1.7f);
            case GUST -> Vfx.sound(s, tip, "entity.breeze.shoot", 0.3f, 1.4f);
            case STAR -> Vfx.sound(s, tip, "block.amethyst_block.chime", 0.5f, 1.5f);
            case VOID -> Vfx.sound(s, tip, "entity.shulker.shoot", 0.3f, 0.7f);
            case SPIRIT -> Vfx.sound(s, tip, "entity.allay.item_thrown", 0.4f, 1.4f);
            case MASK -> Vfx.sound(s, tip, "entity.evoker.cast_spell", 0.25f, 1.7f);
            case DRAGON -> Vfx.sound(s, tip, "entity.ender_dragon.shoot", 0.2f, 1.6f);
            default -> Vfx.sound(s, tip, "entity.illusioner.cast_spell", 0.3f, 1.6f);
        }
        return new Shot(tip);
    }

    private Kind accent() {
        return switch (style) {
            case FLAME, DRAGON -> Kind.FLAME;
            case SHARD -> Kind.SNOWFLAKE;
            case ARROW, CARD -> Kind.CRIT;
            case GUST -> Kind.CLOUD;
            case STAR -> Kind.END_ROD;
            case VOID -> Kind.REVERSE_PORTAL;
            case SPIRIT -> Kind.WITCH;
            case MASK -> Kind.POOF;
            case ORB -> Kind.MAGIC_CRIT;
            default -> null;
        };
    }

    /** One bolt in flight. */
    public final class Shot {
        private V prev;
        private int age;
        private final double turn0 = ThreadLocalRandom.current().nextDouble(Math.PI * 2);

        Shot(V from) {
            this.prev = from;
        }

        /** It is at at, flying along dir (every tick). */
        public void fly(Sink s, V at, V dir) {
            Frame fr = Frame.look(at, dir).roll(turn0 + age * 0.7);
            trail(s, prev, at, fr);
            head(s, fr);
            prev = at;
            age++;
        }

        private void trail(Sink s, V a, V b, Frame fr) {
            V d = b.sub(a);
            double len = d.len();
            if (len < 0.05) return;
            boolean helix = style == Style.GUST || style == Style.DRAGON || style == Style.VOID;
            double step = style == Style.ARROW ? 0.16 : helix ? 0.2 : 0.13;
            int n = Math.min(18, Math.max(2, (int) (len / step)));
            for (int i = 0; i < n; i++) {
                double t = (double) i / n;
                V at = a.add(d, t);
                float sz = (float) (0.5 + 0.4 * t);
                if (style == Style.ARROW) {
                    Vfx.fade(s, at, pal.core(), pal.at(0.6), 0.45f);
                    continue;
                }
                if (helix) {
                    double ang = (age + t) * 2.4;
                    V off = fr.r().mul(Math.cos(ang)).add(fr.u(), Math.sin(ang));
                    double rad = style == Style.GUST ? 0.22 : 0.15;
                    Vfx.fade(s, at.add(off, rad), style == Style.VOID ? pal.core() : pal.body(), pal.edge(), sz);
                    Vfx.fade(s, at.add(off, -rad), style == Style.DRAGON ? 0xFFB347 : pal.at(0.3), pal.edge(), sz * 0.85f);
                    if (i % 2 == 0) Vfx.fade(s, at, pal.at(0.4), pal.edge(), sz * 0.7f);
                    continue;
                }
                V wob = switch (style) {
                    case CARD -> fr.r().mul(Math.sin((age + t) * Math.PI) * 0.12);
                    case SPIRIT -> fr.u().mul(Math.sin((age + t) * 2.1) * 0.14);
                    default -> new V(0, 0, 0);
                };
                Vfx.fade(s, at.add(wob), pal.at(0.15), pal.edge(), sz);
                // a thread of the colour turning round the core: the trail has a body, not just a line
                if (i % 2 == 1) {
                    double ang = (age + t) * 3.1;
                    Vfx.fade(s, at.add(wob).add(fr.r().mul(Math.cos(ang)).add(fr.u(), Math.sin(ang)), 0.09), pal.body(), pal.edge(), sz * 0.75f);
                }
            }
            if (style == Style.SPIRIT) {
                V ghost = b.lerp(a, 0.5);
                s.later(2, () -> Vfx.fade(s, ghost, pal.body(), pal.edge(), 0.8f));
            }
        }

        private void head(Sink s, Frame fr) {
            V c = fr.o();
            Kind k = accent();
            switch (style) {
                case SHARD -> {
                    V tip = fr.at(0.34, 0, 0), back = fr.at(-0.3, 0, 0);
                    for (int i = 0; i < 4; i++) {
                        double a = Math.PI / 2 * i;
                        V side = fr.at(0, Math.cos(a) * 0.1, Math.sin(a) * 0.1);
                        Vfx.fade(s, side.lerp(tip, 0.5), pal.core(), pal.body(), 0.6f);
                        Vfx.fade(s, side, pal.body(), pal.edge(), 0.6f);
                        Vfx.fade(s, side.lerp(back, 0.5), pal.at(0.6), pal.edge(), 0.5f);
                    }
                    Vfx.dot(s, tip, pal.core(), 0.9f);
                    Vfx.fade(s, c, pal.core(), pal.body(), 1.2f);
                }
                case ARROW -> {
                    for (double x = -0.55; x <= 0.15; x += 0.1) Vfx.fade(s, fr.at(x, 0, 0), pal.at(0.55), pal.edge(), 0.5f);
                    Vfx.dot(s, fr.at(0.25, 0, 0), pal.core(), 1.1f);
                    for (int sd = -1; sd <= 1; sd += 2) {
                        Vfx.fade(s, fr.at(0.12, sd * 0.08, 0), pal.core(), pal.body(), 0.6f);
                        Vfx.dot(s, fr.at(-0.5, sd * 0.09, 0.05), pal.body(), 0.55f);
                    }
                }
                case CARD -> {
                    double w = 0.13, h = 0.19;
                    for (int i = 0; i < 12; i++) {
                        double t = i / 12.0 * 4;
                        int side = (int) t;
                        double u = t - side;
                        double x = switch (side) { case 0 -> -w + 2 * w * u; case 1 -> w; case 2 -> w - 2 * w * u; default -> -w; };
                        double y = switch (side) { case 0 -> -h; case 1 -> -h + 2 * h * u; case 2 -> h; default -> h - 2 * h * u; };
                        Vfx.fade(s, fr.at(0, x, y), i % 3 == 0 ? pal.core() : pal.body(), pal.edge(), 0.6f);
                    }
                    Vfx.fade(s, c, pal.core(), pal.body(), 1.0f);
                }
                case GUST -> {
                    Vfx.ring(s, c, fr.f(), 0.26, 8, pal.core(), pal.body(), 0.7f, age * 0.9);
                    Vfx.ring(s, fr.at(-0.25, 0, 0), fr.f(), 0.16, 5, pal.body(), pal.edge(), 0.55f, -age * 0.9);
                    Vfx.fade(s, c, pal.core(), pal.body(), 0.9f);
                }
                case STAR -> {
                    for (int i = 0; i < 10; i++) {
                        double a = age * 0.5 + Math.PI * 2 * i / 10, r = i % 2 == 0 ? 0.32 : 0.13;
                        double a2 = age * 0.5 + Math.PI * 2 * (i + 1) / 10, r2 = (i + 1) % 2 == 0 ? 0.32 : 0.13;
                        V p1 = fr.at(0, Math.cos(a) * r, Math.sin(a) * r), p2 = fr.at(0, Math.cos(a2) * r2, Math.sin(a2) * r2);
                        Vfx.fade(s, p1, i % 2 == 0 ? pal.core() : pal.body(), pal.edge(), i % 2 == 0 ? 0.75f : 0.6f);
                        Vfx.fade(s, p1.lerp(p2, 0.5), pal.body(), pal.edge(), 0.5f);
                    }
                    Vfx.fade(s, c, pal.core(), pal.body(), 1.3f);
                }
                case VOID -> {
                    for (int i = 0; i < 3; i++) Vfx.dot(s, c.add(V.random(), 0.05), pal.edge(), 1.6f);
                    Vfx.ring(s, c, fr.f(), 0.24, 9, pal.core(), pal.body(), 0.65f, age * 0.6);
                    for (int i = 0; i < 2; i++) {
                        double a = age * 1.3 + i * Math.PI;
                        Vfx.fade(s, fr.at(0.05, Math.cos(a) * 0.42, Math.sin(a) * 0.42), pal.body(), pal.edge(), 0.6f);
                    }
                }
                case SPIRIT -> {
                    for (int i = 0; i < 3; i++) Vfx.fade(s, c.add(V.random(), 0.06), pal.core(), pal.body(), 1.1f);
                    for (int g = 1; g <= 2; g++) {
                        V ghost = fr.at(-0.35 * g, Math.sin(age * 0.8 + g) * 0.18, Math.cos(age * 0.8 + g) * 0.12);
                        Vfx.fade(s, ghost, pal.body(), pal.edge(), 1.0f - 0.2f * g);
                    }
                }
                case MASK -> {
                    Frame face = Frame.look(c, fr.f());
                    for (int i = 0; i < 10; i++) {
                        double a = Math.PI * 2 * i / 10;
                        Vfx.fade(s, face.at(0, Math.cos(a) * 0.22, Math.sin(a) * 0.25), pal.body(), pal.edge(), 0.65f);
                    }
                    for (int sd = -1; sd <= 1; sd += 2) Vfx.dot(s, face.at(0.02, sd * 0.08, 0.06), pal.core(), 0.75f);
                    for (int i = -1; i <= 1; i++) Vfx.fade(s, face.at(0.02, i * 0.07, -0.09 + Math.abs(i) * 0.03), pal.core(), pal.body(), 0.55f);
                }
                case DRAGON -> {
                    for (int i = 0; i < 3; i++) Vfx.fade(s, c.add(V.random(), 0.06), pal.core(), 0xFFB347, 1.3f);
                    for (int sd = -1; sd <= 1; sd += 2) {
                        Vfx.fade(s, fr.at(0.12, sd * 0.1, 0), pal.body(), pal.edge(), 0.7f);
                        Vfx.fade(s, fr.at(0.26, sd * 0.15, 0.02), pal.at(0.3), pal.edge(), 0.6f);
                    }
                    s.spawn(Kind.SMALL_FLAME, c, 1, 0.05, 0.01, 0);
                }
                default -> {     // ORB, FLAME
                    for (int i = 0; i < 4; i++) Vfx.fade(s, c.add(V.random(), 0.05), pal.core(), pal.body(), 1.35f);
                    Vfx.ring(s, c, fr.f(), 0.17, 6, pal.body(), pal.edge(), 0.7f, age * 0.8);
                    if (style == Style.FLAME) for (int i = 0; i < 3; i++) Vfx.fade(s, c.add(V.random(), 0.16).up(0.05), pal.body(), pal.edge(), 0.9f);
                }
            }
            if (k != null && age % (k == Kind.FLAME || k == Kind.REVERSE_PORTAL ? 1 : 2) == 0)
                s.spawn(k, c, k == Kind.REVERSE_PORTAL ? 2 : 1, 0.05, k == Kind.CLOUD ? 0.0 : 0.01, pal.body());
        }

        /** It ended at at (a wall, a body, its range). */
        public void end(Sink s, V at, V dir) {
            V n = dir.mul(-1);
            boolean hit = struck;
            struck = false;
            if (!hit) {
                Vfx.fade(s, at, pal.core(), pal.body(), 1.4f);
                Vfx.ring(s, at, n, 0.32, 10, pal.core(), pal.body(), 0.75f, 0);
                Vfx.spikes(s, at, n, pal, 6, 0.5);
            }
            s.later(1, () -> Vfx.ring(s, at, n, 0.62, 12, pal.body(), pal.edge(), 0.6f, 0.3));
            switch (style) {
                case FLAME -> {
                    s.spawn(Kind.SMALL_FLAME, at, 5, 0.12, 0.04, 0);
                    s.spawn(Kind.LAVA, at, 1, 0.05, 0, 0);
                }
                case SHARD -> s.spawn(Kind.SNOWFLAKE, at, 5, 0.1, 0.06, 0);
                case ARROW -> s.spawn(Kind.CRIT, at, 5, 0.1, 0.2, 0);
                case CARD -> {
                    s.spawn(Kind.CRIT, at, 3, 0.1, 0.2, 0);
                    s.spawn(Kind.MAGIC_CRIT, at, 3, 0.1, 0.2, 0);
                }
                case GUST -> s.spawn(Kind.GUST, at, 1, 0, 0, 0);
                case STAR -> {
                    s.spawn(Kind.FIREWORK, at, 4, 0.05, 0.08, 0);
                    s.spawn(Kind.END_ROD, at, 2, 0.05, 0.05, 0);
                }
                case VOID -> s.spawn(Kind.PORTAL, at, 10, 0.1, 0.6, 0);
                case SPIRIT -> s.spawn(Kind.WITCH, at, 4, 0.12, 0.02, 0);
                case MASK -> s.spawn(Kind.POOF, at, 4, 0.08, 0.03, 0);
                case DRAGON -> {
                    s.spawn(Kind.FLAME, at, 4, 0.1, 0.04, 0);
                    s.spawn(Kind.SMOKE, at, 2, 0.08, 0.02, 0);
                }
                default -> s.spawn(Kind.MAGIC_CRIT, at, 4, 0.1, 0.2, 0);
            }
        }
    }

    private void boltHit(Sink s, V mid, V toward) {
        struck = true;
        Vfx.impact(s, mid, toward, pal, 0.85);
        String key = switch (style) {
            case FLAME -> "entity.generic.burn";
            case SHARD -> "block.glass.break";
            case ARROW -> "entity.arrow.hit";
            case CARD -> "entity.player.attack.crit";
            case GUST -> "entity.wind_charge.wind_burst";
            case STAR -> "entity.firework_rocket.blast";
            case VOID -> "entity.enderman.teleport";
            case SPIRIT -> "entity.vex.hurt";
            case MASK -> "block.note_block.bit";
            case DRAGON -> "entity.dragon_fireball.explode";
            default -> "block.amethyst_block.hit";
        };
        Vfx.sound(s, mid, key, style == Style.DRAGON || style == Style.SHARD ? 0.25f : 0.4f, style == Style.ARROW ? 1.1f : 1.5f);
        Vfx.sound(s, mid, "entity.player.attack.strong", 0.25f, 1.4f);
    }
}
