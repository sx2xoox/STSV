package dev.stsv.core.minigame.ability.kit;

import dev.stsv.core.minigame.ability.kit.Vfx.Frame;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Run;
import dev.stsv.core.minigame.ability.kit.stage.Strikes;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * The look and sound of a left click (the basic attack), the same for every ability and chosen by its weapon's fx
 * (weapon.fx in its file): a melee weapon's swing in a three-hit combo and what a landed hit leaves on the victim, a
 * staff's bolt (its flare, its head and tail, its end). The ability's own swing()/bolt() hooks add their signature on
 * top. One instance per fighter (it keeps the combo).
 *
 * <p>The shapes are display entities ({@link Strikes}, played through the match's stage: a {@link Cast} made for each
 * attack from the supplier the caller passes, so one attack's swing and hit share one budget); a {@link Sink} gets the
 * sounds and a few particles as garnish (sparks off a hit, crumbs off the floor, embers off a bolt).
 *
 * <p>Combo: a swing at (near) full charge is a combo step; three of them, each less than {@link #COMBO_GAP} ticks after
 * the last, and the third is the finisher (wider, heavier, louder). A swing before the weapon has charged is only a
 * faint thin arc, so clicking fast does not fill the screen.
 */
public final class BasicFx {

    /** How a weapon's basic attack looks. The first four are melee, the rest a bolt's look. */
    public enum Style {
        /** swords, sickles, daggers, discs: a crescent sweep */
        SLASH,
        /** spears, a rapier, a needle, a harpoon: a needle of light straight out */
        THRUST,
        /** hammers, a mace, a pickaxe: overhead and down, the floor answering */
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

        Strikes.Bolt bolt() {
            return Strikes.Bolt.valueOf(name());
        }

        Strikes.Blow blow() {
            return melee() ? Strikes.Blow.valueOf(name()) : Strikes.Blow.BOLT;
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
    private final Palette pal;
    private final double reach;
    private final String weapon;
    private Swing cur;
    /** the displays of the attack of this tick (the swing and its hit share them) */
    private Cast cast;
    private long lastFull = Long.MIN_VALUE / 2, drawn = Long.MIN_VALUE / 2, hitAt = Long.MIN_VALUE / 2;
    private int step;
    /** a bolt's hit was just drawn (its end, which comes right after, then leaves out what the hit drew) */
    private boolean struck;

    /** weapon: the weapon's item model (shown sweeping as a ghost), or null for none. */
    public BasicFx(Style style, Palette pal, double reach, String weapon) {
        this.style = style;
        this.pal = pal;
        this.reach = Math.clamp(reach, 2.4, 4);
        this.weapon = weapon;
    }

    public BasicFx(AbilitySpec spec) {
        this(spec.weapon().fx(), spec.palette(), spec.weapon().reach(), spec.weapon().model());
    }

    public Style style() {
        return style;
    }

    public Palette palette() {
        return pal;
    }

    /** The swing of this tick (made once a tick, by whichever of the swing and its hit comes first). */
    Swing begin(Supplier<Cast> stage, Pose pose, double charge, long now) {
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
            case 1 -> 0.5;
            case 2 -> -0.45;
            case 3 -> 0.14;
            default -> ThreadLocalRandom.current().nextBoolean() ? 0.3 : -0.3;
        };
        cur = new Swing(now, st, Frame.look(o, look).roll(roll), st == 2 ? -1 : 1, roll);
        cast = stage.get();
        return cur;
    }

    private static long seed() {
        return ThreadLocalRandom.current().nextLong();
    }

    // ------------------------------------------------------------------------------------------
    // The swing
    // ------------------------------------------------------------------------------------------

    /** A left click with a melee weapon, charge 0..1 of the weapon's full attack. */
    public Swing swing(Sink s, Supplier<Cast> stage, Pose pose, double charge, long now) {
        Swing w = begin(stage, pose, charge, now);
        if (drawn == now || !style.melee()) return w;
        // a click before the weapon has charged shows and sounds nothing: spam-clicking must not spray small effects
        if (!w.full()) return w;
        drawn = now;
        Frame fr = w.frame(), level = fr.roll(-w.roll());
        V ear = fr.o();
        boolean fin = w.finisher();
        switch (style) {
            case THRUST -> {
                cast.play(Place.of(level), Strikes.thrust(pal, weapon, reach, w.step(), w.step() == 1 ? 0.14 : w.step() == 2 ? -0.14 : 0));
                if (!w.full()) Vfx.sound(s, ear, "item.trident.throw", 0.15f, 1.8f);
                else {
                    Vfx.sound(s, ear, "item.trident.throw", fin ? 0.45f : 0.38f, fin ? 1.05f : w.step() == 1 ? 1.4f : 1.55f);
                    if (fin) Vfx.sound(s, ear, "entity.player.attack.sweep", 0.3f, 1.5f);
                }
            }
            case SMASH -> {
                V feet = new V(pose.eye().x(), pose.feet(), pose.eye().z());
                Place stand = Place.facing(feet, pose.look());
                double lean = w.step() == 1 ? 16 : w.step() == 2 ? -16 : 0;
                cast.play(stand, Strikes.smash(pal, weapon, reach, w.step(), lean, seed()));
                if (!w.full()) {
                    Vfx.sound(s, ear, "entity.player.attack.sweep", 0.15f, 1.2f);
                    break;
                }
                V ground = stand.world(0, 0, fin ? 2.0 : 1.75);
                s.later(Strikes.SMASH_LANDS, () -> {
                    s.crumbs(ground, fin ? 10 : 6, 0.5, pal.edge());
                    Vfx.sound(s, ground, fin ? "item.mace.smash_ground_heavy" : "item.mace.smash_ground", fin ? 0.45f : 0.4f, fin ? 0.95f : 1.15f);
                });
                Vfx.sound(s, ear, "entity.player.attack.sweep", 0.4f, fin ? 0.5f : 0.68f);
                if (fin) Vfx.sound(s, ear, "entity.player.attack.strong", 0.35f, 0.7f);
            }
            case FIST -> {
                cast.play(Place.of(level), Strikes.fist(pal, reach, w.step(), w.step() == 2 ? -1 : 1));
                if (fin) {
                    // the finisher shakes the floor under where it lands
                    V feet = new V(pose.eye().x(), pose.feet(), pose.eye().z());
                    Place stand = Place.facing(feet, pose.look());
                    cast.play(stand, Strikes.quake(pal, reach * 0.85, seed()));
                    V ground = stand.world(0, 0, reach * 0.85);
                    s.later(Strikes.QUAKE_LANDS, () -> s.crumbs(ground, 6, 0.5, pal.edge()));
                }
                if (!w.full()) Vfx.sound(s, ear, "entity.player.attack.sweep", 0.12f, 1.9f);
                else if (fin) {
                    Vfx.sound(s, ear, "entity.breeze.shoot", 0.35f, 0.8f);
                    Vfx.sound(s, ear, "entity.player.attack.sweep", 0.3f, 1.3f);
                } else {
                    Vfx.sound(s, ear, "entity.player.attack.sweep", 0.25f, 1.75f);
                    Vfx.sound(s, ear, "item.trident.throw", 0.18f, 1.9f);
                }
            }
            default -> {
                cast.play(Place.of(fr), Strikes.slash(pal, weapon, reach, w.step(), w.dir()));
                if (!w.full()) Vfx.sound(s, ear, "entity.player.attack.sweep", 0.15f, 1.7f);
                else if (fin) {
                    Vfx.sound(s, ear, "entity.player.attack.sweep", 0.5f, 0.8f);
                    Vfx.sound(s, ear, "entity.player.attack.strong", 0.35f, 0.9f);
                } else Vfx.sound(s, ear, "entity.player.attack.sweep", 0.42f, w.step() == 1 ? 1.15f : 1.3f);
            }
        }
        return w;
    }

    // ------------------------------------------------------------------------------------------
    // A landed hit
    // ------------------------------------------------------------------------------------------

    /**
     * A basic hit landed on a body whose middle is mid (bolt: by this weapon's bolt). charge: the swing's, as for
     * {@link #swing}; the swing of this tick is used when it was already made.
     */
    public void hit(Sink s, Supplier<Cast> stage, Pose attacker, V mid, double charge, long now, boolean bolt) {
        V toward = attacker.eye().sub(mid);
        toward = new V(toward.x(), toward.y() * 0.4, toward.z()).norm();
        Place on = Place.look(mid, toward);
        if (bolt) {
            struck = true;
            stage.get().play(on, Strikes.burst(pal, style.bolt(), true, seed()));
            boltHitSound(s, mid);
            return;
        }
        Swing w = begin(stage, attacker, charge, now);
        if (!w.full()) return;      // an uncharged poke: the damage number says enough
        boolean first = hitAt != now;
        hitAt = now;
        double power = !w.full() ? 0.55 : w.finisher() ? 1.6 : 1.0;
        if (!first) power = Math.min(power, 0.6);
        boolean fin = w.finisher() && power > 1;
        // a tick after the click: the swing has reached the body by then
        cast.play(on, Sprite.delayed(Strikes.impact(pal, style.blow(), power, w.roll() * w.dir(), seed()), 1));
        if (power < 0.7) {
            Vfx.sound(s, mid, "entity.player.attack.weak", 0.3f, 1.2f);
            return;
        }
        s.later(1, () -> s.spawn(Kind.CRIT, mid, fin ? 6 : 3, 0.2, 0.25, 0));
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

    // ------------------------------------------------------------------------------------------
    // Bolts
    // ------------------------------------------------------------------------------------------

    /** A staff fired: the flare at its tip and the shot's look (call fly every tick it moves, end once). life: its longest flight in ticks. */
    public Shot shot(Sink s, Supplier<Cast> stage, Pose pose, int life) {
        Frame fr = Frame.look(pose.eye(), pose.look());
        V tip = fr.at(0.85, 0.28, -0.22);
        Cast c = stage.get();
        c.play(Place.look(tip, fr.f()), Strikes.muzzle(pal));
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
        return new Shot(c, pose.eye().add(pose.look().norm(), 0.4).up(-0.15), pose.look().norm(), life);
    }

    private Kind accent() {
        return switch (style) {
            case FLAME, DRAGON -> Kind.SMALL_FLAME;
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

    /** One bolt in flight: its head and tail ride on it (two to five displays for the whole flight). */
    public final class Shot {
        private final Cast cast;
        private final Run run;
        private V at, dir;
        private int age;
        private boolean over;

        Shot(Cast cast, V from, V dir, int life) {
            this.cast = cast;
            this.at = from;
            this.dir = dir;
            this.run = cast.follow(() -> over ? null : Place.look(at, this.dir), true, Strikes.bolt(pal, style.bolt(), Math.max(4, life) + 4));
        }

        /** It is at at, flying along dir (every tick). */
        public void fly(Sink s, V at, V dir) {
            this.at = at;
            if (dir.len() > 1e-6) this.dir = dir.norm();
            Kind k = accent();
            if (k != null && age++ % 2 == 0) s.spawn(k, at, 1, 0.05, k == Kind.CLOUD ? 0.0 : 0.01, pal.body());
        }

        /** It ended at at (a wall, a body, its range). */
        public void end(Sink s, V at, V dir) {
            over = true;
            run.fade(1);
            boolean hit = struck;
            struck = false;
            if (!hit) cast.play(Place.look(at, dir.mul(-1)), Strikes.burst(pal, style.bolt(), false, seed()));
            Kind k = accent();
            if (k != null) s.spawn(k, at, 4, 0.1, 0.05, pal.body());
        }
    }

    private void boltHitSound(Sink s, V mid) {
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
