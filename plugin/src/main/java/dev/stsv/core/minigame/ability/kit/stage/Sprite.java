package dev.stsv.core.minigame.ability.kit.stage;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;

/**
 * One display entity of an effect over its whole short life, as data: what it shows (a block, an item model, a text),
 * its colours, when it appears, and its KEYFRAMES. The player ({@link StagePlayer}) spawns it at its first pose and
 * then sends each keyframe once with the keyframe's ticks as the client's interpolation time, so a six-tick sweep is
 * one packet that the client draws perfectly smoothly; it is removed after the last one.
 *
 * <pre>
 * Sprite.fx("ring").tint(Tint.of(pal)).rank(0)
 *       .from(Pose.of(0, 0.1, 0, Turn.floor(), 0.4))      // appears small
 *       .to(Pose.of(0, 0.1, 0, Turn.floor(), 5.0), 6)     // one packet: rushes out over 6 ticks
 *       .recolor(Tint.cool(pal)).gone(3);                 // darker, shrinks away, removed
 * </pre>
 *
 * Timing: the first pose shows for one tick (the client needs the display to exist before it can be moved), then the
 * keyframes follow one after another; {@link #life()} is 1 + the sum of their ticks. Between two keyframes the client
 * moves straight and turns the short way round, so keep a single turn under 180 degrees (split a spin into steps).
 * Poses are in the effect's local frame (x left, y up, z forward); the {@link Place} it is played at puts it in the
 * world. A sprite is a builder while a shape makes it; do not change one after it was played.
 */
public final class Sprite {

    public enum Kind { BLOCK, ITEM, TEXT }

    /** How the display faces: as posed, or turned to the camera by the client (glows, puffs, shells). */
    public enum Facing { FIXED, CAMERA, UPRIGHT }

    /** A keyframe: reach pose in ticks (the same pose as before: stay), switching to model / tint as it starts (null: keep). */
    public record Key(Pose pose, int ticks, String model, Tint tint) {}

    /** The prefix of the tinted sprite models (stsv:ability_fx_sp_&lt;name&gt;). */
    public static final String FX = "ability_fx_sp_";

    final Kind kind;
    String model;
    final Material block;
    final String text;
    Tint tint = Tint.WHITE;
    Facing facing = Facing.FIXED;
    int start, rank = 1;
    float lift;
    Pose first;
    final List<Key> keys = new ArrayList<>();
    private String nextModel;
    private Tint nextTint;

    private Sprite(Kind kind, String model, Material block, String text) {
        this.kind = kind;
        this.model = model;
        this.block = block;
        this.text = text;
    }

    /** One of the tinted sprite models by its short name: crescent, ring, shock, flare, glow, beam ... */
    public static Sprite fx(String name) {
        return new Sprite(Kind.ITEM, FX + name, null, null);
    }

    /** Any item model of the pack by its id (stsv:&lt;id&gt;): an ability's weapon, an ability_fx_* model. */
    public static Sprite model(String id) {
        return new Sprite(Kind.ITEM, id, null, null);
    }

    /** A vanilla block (chunky solids: glass, concrete, amethyst, magma ...). */
    public static Sprite block(Material block) {
        return new Sprite(Kind.BLOCK, null, block, null);
    }

    /** A short camera-facing text in the tint's body colour. */
    public static Sprite text(String text) {
        Sprite s = new Sprite(Kind.TEXT, null, null, text);
        s.facing = Facing.CAMERA;
        return s;
    }

    public Sprite tint(Tint t) {
        this.tint = t;
        return this;
    }

    public Sprite facing(Facing f) {
        this.facing = f;
        return this;
    }

    /** Turned to the camera by the client (only its centre and size then matter, and a roll about the view axis). */
    public Sprite camera() {
        return facing(Facing.CAMERA);
    }

    /**
     * A camera-facing (or upright) sprite drawn this many blocks nearer the viewer than its centre (negative: farther).
     * Layers at one point need it: a glow behind a face (lift -0.2), a core over a glow (0.1). Without it two
     * camera-facing sprites at one centre fight for the same depth. Nothing for a fixed sprite.
     */
    public Sprite lift(double blocks) {
        this.lift = (float) blocks;
        return this;
    }

    public float lift() {
        return lift;
    }

    /** Appears this many ticks after the effect starts. */
    public Sprite at(int start) {
        this.start = Math.max(0, start);
        return this;
    }

    /** 0: the effect's heart (never dropped first), 1: its body, 2: garnish (the first to go when a budget is short). */
    public Sprite rank(int rank) {
        this.rank = rank;
        return this;
    }

    public Sprite from(Pose p) {
        this.first = p;
        return this;
    }

    private Pose last() {
        if (first == null) throw new IllegalStateException("from(pose) first");
        return keys.isEmpty() ? first : keys.getLast().pose();
    }

    /** Reaches p over ticks (one packet, the client interpolates). */
    public Sprite to(Pose p, int ticks) {
        last();
        keys.add(new Key(p, Math.max(1, ticks), nextModel, nextTint));
        nextModel = null;
        nextTint = null;
        return this;
    }

    /** Fast, then settling: most of the way in a third of the time (two packets). */
    public Sprite ease(Pose p, int ticks) {
        if (ticks < 3) return to(p, ticks);
        int quick = Math.max(1, ticks / 3);
        return to(last().mix(p, 0.72f), quick).to(p, ticks - quick);
    }

    /**
     * A curve: steps keyframes over ticks, the pose at each taken from f (0 just after the start .. 1 at the end). The
     * client moves straight between keyframes, so an arc needs a few (a quarter turn of a circle: two or three; a
     * thrown thing's rise and fall: four or five). One packet a keyframe.
     */
    public Sprite path(int ticks, int steps, java.util.function.DoubleFunction<Pose> f) {
        ticks = Math.max(1, ticks);
        steps = Math.clamp(steps, 1, ticks);
        int done = 0;
        for (int i = 1; i <= steps; i++) {
            int t = Math.round(ticks * i / (float) steps);
            to(f.apply(i / (double) steps), Math.max(1, t - done));
            done = Math.max(t, done + 1);
        }
        return this;
    }

    /** Stays as it is for ticks (no packet, unless a recolor / swap is waiting). */
    public Sprite hold(int ticks) {
        return ticks <= 0 ? this : to(last(), ticks);
    }

    /** Shrinks to nothing where it is over ticks (the usual end). */
    public Sprite gone(int ticks) {
        return to(last().gone(), ticks);
    }

    /** The next keyframe starts in these colours (a flash cooling, a slash darkening as it dies). */
    public Sprite recolor(Tint t) {
        this.nextTint = t;
        return this;
    }

    /** The next keyframe starts as another sprite model (short name, as {@link #fx}): a thinner, torn frame of the same shape. */
    public Sprite swap(String name) {
        this.nextModel = FX + name;
        return this;
    }

    public Kind kind() {
        return kind;
    }

    public String model() {
        return model;
    }

    public Material block() {
        return block;
    }

    public String text() {
        return text;
    }

    public Tint tint() {
        return tint;
    }

    public Facing facing() {
        return facing;
    }

    public int start() {
        return start;
    }

    public int rank() {
        return rank;
    }

    public Pose first() {
        return first;
    }

    public List<Key> keys() {
        return List.copyOf(keys);
    }

    /** Ticks from appearing to being removed. */
    public int life() {
        int n = 1;
        for (Key k : keys) n += k.ticks();
        return n;
    }

    /** The tick after its last (counted from the effect's start). */
    public int end() {
        return start + life();
    }

    /** Its pose age ticks after it appeared, as the client shows it at the end of that tick. */
    public Pose poseAt(int age) {
        Pose p = first;
        int t = 1;
        for (Key k : keys) {
            if (age < t) return p;
            if (age < t + k.ticks()) return p.mix(k.pose(), (age - t + 1) / (float) k.ticks());
            p = k.pose();
            t += k.ticks();
        }
        return p;
    }

    /** Everything k times as big and as far from the origin (a whole shape resized). */
    public Sprite grown(double k) {
        float f = (float) k;
        lift *= f;
        first = new Pose(new org.joml.Vector3f(first.at()).mul(f), first.turn(), new org.joml.Vector3f(first.size()).mul(f));
        keys.replaceAll(key -> new Key(new Pose(new org.joml.Vector3f(key.pose().at()).mul(f), key.pose().turn(), new org.joml.Vector3f(key.pose().size()).mul(f)),
                key.ticks(), key.model(), key.tint()));
        return this;
    }

    /** A copy appearing ticks later. */
    public Sprite delayed(int ticks) {
        Sprite s = new Sprite(kind, model, block, text);
        s.tint = tint;
        s.facing = facing;
        s.start = start + ticks;
        s.rank = rank;
        s.lift = lift;
        s.first = first;
        s.keys.addAll(keys);
        return s;
    }

    /** The whole list ticks later. */
    public static List<Sprite> delayed(List<Sprite> sprites, int ticks) {
        List<Sprite> out = new ArrayList<>(sprites.size());
        for (Sprite s : sprites) out.add(s.delayed(ticks));
        return out;
    }

    /** The tick after the last sprite of a list ends. */
    public static int end(List<Sprite> sprites) {
        int end = 0;
        for (Sprite s : sprites) end = Math.max(end, s.end());
        return end;
    }
}
