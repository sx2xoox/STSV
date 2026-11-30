package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Plays {@link Sprite} timelines (one player a match): spawns each display when it is due, sends each keyframe once
 * with its ticks as the interpolation time, removes it at its end. Everything is counted against the {@link Limits}
 * and belongs to an owner: {@link #release} removes an owner's displays at once (their ability revoked, their death),
 * {@link #releaseAll} everything (the match ends, the plugin stops).
 *
 * <pre>
 * Cast c = stage.cast(owner, Tier.ACTIVE);            // one skill use: its budget
 * c.play(Place.look(eye, dir), Looks.beam(pal, 12));  // stays where it was cast
 * c.follow(() -&gt; me.isValid() ? Place.at(feet(me)) : null, Looks.aura(pal, 60));   // rides along; null ends it
 * </pre>
 */
public final class StagePlayer {

    /** One skill use (or one basic attack): the displays it may still spawn. */
    public final class Cast {
        private final UUID owner;
        private int left;

        private Cast(UUID owner, int left) {
            this.owner = owner;
            this.left = left;
        }

        public int left() {
            return left;
        }

        /** Plays sprites at place, which stays where it is. */
        public Run play(Place place, List<Sprite> sprites) {
            return start(this, place, null, false, sprites);
        }

        /**
         * Plays sprites on an anchor asked every tick: the displays ride along with it (positions; with turning also
         * its rotation). The anchor returning null ends the run (what is showing shrinks away).
         */
        public Run follow(Supplier<Place> anchor, boolean turning, List<Sprite> sprites) {
            Place p = anchor.get();
            if (p == null) return new Run(owner, null, null, false);
            return start(this, p, anchor, turning, sprites);
        }

        public Run follow(Supplier<Place> anchor, List<Sprite> sprites) {
            return follow(anchor, false, sprites);
        }
    }

    /** Sprites played together at one place: stop them early, or let them end by themselves. */
    public final class Run {
        private final UUID owner;
        private Place place;
        private Supplier<Place> anchor;
        private final boolean turning;
        private final List<Actor> actors = new ArrayList<>();

        private Run(UUID owner, Place place, Supplier<Place> anchor, boolean turning) {
            this.owner = owner;
            this.place = place;
            this.anchor = anchor;
            this.turning = turning;
        }

        /** Removes everything of this run now. */
        public void stop() {
            for (Actor a : actors) a.end();
            actors.clear();
        }

        /** What is showing shrinks to nothing over ticks and is removed; what has not appeared yet never does. */
        public void fade(int ticks) {
            anchor = null;
            for (Iterator<Actor> it = actors.iterator(); it.hasNext(); ) {
                Actor a = it.next();
                if (a.handle == null) {
                    a.end();
                    it.remove();
                } else if (!a.fading) a.fade(Math.max(1, ticks));
            }
        }

        public boolean done() {
            return actors.isEmpty();
        }

        /** Displays of this run showing or still to come. */
        public int size() {
            return actors.size();
        }
    }

    private final class Actor {
        final Run run;
        final Sprite sprite;
        final List<Sprite.Key> keys;
        final long startAt;
        Object handle;
        int next;
        long nextAt, spawnedAt;
        Pose from, target;
        long targetFrom, targetAt;
        boolean fading, ended;
        V lastPos;
        String model;
        Tint tint;

        Actor(Run run, Sprite sprite, long startAt) {
            this.run = run;
            this.sprite = sprite;
            this.keys = sprite.keys();
            this.startAt = startAt;
            this.model = sprite.model();
            this.tint = sprite.tint();
        }

        boolean billboard() {
            return sprite.facing() != Sprite.Facing.FIXED;
        }

        void spawn() {
            from = target = sprite.first();
            targetFrom = targetAt = now;
            lastPos = pos(sprite, run.place, target);
            handle = surface.spawn(run.owner, sprite, lastPos, xf(sprite, run.place, target), sprite.life() + 2);
            spawnedAt = now;
            nextAt = now + 1;
        }

        /** Where its centre is now (the client's interpolation, at the end of this tick). */
        Pose current() {
            if (now >= targetAt || targetAt == targetFrom) return target;
            return from.mix(target, (now - targetFrom) / (float) (targetAt - targetFrom));
        }

        void aim(Pose to, int ticks) {
            from = current();
            target = to;
            targetFrom = now;
            targetAt = now + ticks;
            surface.transform(handle, xf(sprite, run.place, to), ticks);
            if (billboard() && run.anchor == null) {
                V p = pos(sprite, run.place, to);
                if (dist(p, lastPos) > 1e-4) surface.move(handle, p, ticks);
                lastPos = p;
            }
        }

        void fade(int ticks) {
            fading = true;
            next = keys.size();
            aim(current().gone(), ticks);
            nextAt = now + ticks;
        }

        /** One tick. False: it is over. */
        boolean step() {
            if (ended) return false;
            if (handle == null) {
                if (now < startAt) return true;
                spawn();
                return true;
            }
            if (now >= nextAt) {
                if (next >= keys.size()) {
                    end();
                    return false;
                }
                Sprite.Key k = keys.get(next++);
                if (k.model() != null || k.tint() != null) {
                    if (k.model() != null) model = k.model();
                    if (k.tint() != null) tint = k.tint();
                    surface.look(handle, sprite, model, tint);
                }
                if (!same(k.pose(), target)) aim(k.pose(), k.ticks());
                nextAt = now + k.ticks();
            }
            return true;
        }

        /** The anchor moved (or turned): ride along. */
        void ride(Place to, boolean moved, boolean turned) {
            if (handle == null) return;
            if (moved || billboard()) {
                // one tick ahead for a camera-facing sprite in flight: the move arrives as the client reaches it
                V p = pos(sprite, to, billboard() ? ahead() : target);
                if (dist(p, lastPos) > 1e-4) surface.move(handle, p, 1);
                lastPos = p;
            }
            if (turned && !billboard()) surface.transform(handle, xf(sprite, to, target), (int) Math.max(1, targetAt - now));
        }

        private Pose ahead() {
            if (now + 1 >= targetAt || targetAt == targetFrom) return target;
            return from.mix(target, (now + 1 - targetFrom) / (float) (targetAt - targetFrom));
        }

        void end() {
            if (ended) return;
            ended = true;
            if (handle != null) surface.remove(handle);
            handle = null;
            live.merge(run.owner, -1, Integer::sum);
            total--;
        }
    }

    private final Surface surface;
    private Limits limits;
    private final List<Run> runs = new ArrayList<>();
    private final List<Run> added = new ArrayList<>();
    private final Map<UUID, Integer> live = new HashMap<>();
    private int total;
    private long now;
    private boolean ticking;

    public StagePlayer(Surface surface, Limits limits) {
        this.surface = surface;
        this.limits = limits;
    }

    public Limits limits() {
        return limits;
    }

    public void limits(Limits limits) {
        this.limits = limits;
    }

    /** The budget of a new cast of owner. */
    public Cast cast(UUID owner, Limits.Tier tier) {
        return new Cast(owner, limits.of(tier));
    }

    /** Displays of owner showing or still to come. */
    public int live(UUID owner) {
        return live.getOrDefault(owner, 0);
    }

    public int liveTotal() {
        return total;
    }

    private Run start(Cast cast, Place place, Supplier<Place> anchor, boolean turning, List<Sprite> sprites) {
        Run run = new Run(cast.owner, place, anchor, turning);
        List<Sprite> order = new ArrayList<>(sprites);
        order.sort(Comparator.comparingInt(Sprite::rank));           // stable: a shape's own order within a rank
        for (Sprite s : order) {
            if (s.first() == null) throw new IllegalArgumentException("a sprite without a first pose");
            if (cast.left <= 0 || live(cast.owner) >= limits.perPlayer() || total >= limits.global()) break;
            cast.left--;
            live.merge(cast.owner, 1, Integer::sum);
            total++;
            Actor a = new Actor(run, s, now + s.start());
            run.actors.add(a);
            if (s.start() == 0) a.spawn();
        }
        if (!run.actors.isEmpty()) (ticking ? added : runs).add(run);
        return run;
    }

    /** One game tick: what is due appears, moves on, or goes. */
    public void tick() {
        ticking = true;
        try {
            for (Iterator<Run> it = runs.iterator(); it.hasNext(); ) {
                Run run = it.next();
                Place to = null;
                boolean moved = false, turned = false;
                if (run.anchor != null) {
                    to = run.anchor.get();
                    if (to == null) run.fade(2);
                    else {
                        moved = dist(to.o(), run.place.o()) > 1e-4;
                        turned = run.turning && Math.abs(to.turn().dot(run.place.turn())) < 0.9995f;
                        run.place = turned ? to : run.place.moved(to.o());
                    }
                }
                for (Iterator<Actor> ia = run.actors.iterator(); ia.hasNext(); ) {
                    Actor a = ia.next();
                    boolean was = a.handle != null;
                    if (!a.step()) {
                        ia.remove();
                        continue;
                    }
                    if (to != null && was) a.ride(run.place, moved, turned);
                }
                if (run.actors.isEmpty()) it.remove();
            }
        } finally {
            ticking = false;
            runs.addAll(added);
            added.clear();
            // counted up last: whatever is played before the next tick() spawns now and gets its first keyframe a tick
            // later at the earliest (a display must exist on the client before it can be moved smoothly)
            now++;
        }
    }

    /** Removes everything of owner now. */
    public void release(UUID owner) {
        for (List<Run> l : List.of(runs, added))
            for (Iterator<Run> it = l.iterator(); it.hasNext(); ) {
                Run run = it.next();
                if (!run.owner.equals(owner)) continue;
                run.stop();
                it.remove();
            }
    }

    public void releaseAll() {
        for (List<Run> l : List.of(runs, added)) {
            for (Run run : l) run.stop();
            l.clear();
        }
    }

    // ------------------------------------------------------------------------------------------
    // What the client is told for a pose
    // ------------------------------------------------------------------------------------------

    /** The client turns an item display's model half round about y; this takes it back, so a model is shown as modelled. */
    private static final Quaternionf ITEM_FIX = new Quaternionf().rotateY((float) Math.PI);

    /** Where the display's entity is for a pose: the place itself, or (camera-facing) the sprite's centre. */
    public static V pos(Sprite s, Place place, Pose pose) {
        if (s.facing() == Sprite.Facing.FIXED) return place.o();
        return place.world(pose.at().x, pose.at().y, pose.at().z);
    }

    /** The transformation that shows a sprite at pose in place. */
    public static Surface.Xf xf(Sprite s, Place place, Pose pose) {
        boolean fixed = s.facing() == Sprite.Facing.FIXED;
        Quaternionf rot = fixed ? new Quaternionf(place.turn()).mul(pose.turn()) : new Quaternionf(pose.turn());
        Vector3f size = new Vector3f(pose.size());
        Vector3f t = fixed ? place.turn().transform(new Vector3f(pose.at())) : new Vector3f(0, 0, s.lift());
        if (s.kind() == Sprite.Kind.BLOCK) t.sub(rot.transform(new Vector3f(size).mul(0.5f)));   // a block's origin is its corner
        else if (s.kind() == Sprite.Kind.ITEM) rot.mul(ITEM_FIX);
        return new Surface.Xf(t, rot, size);
    }

    private static boolean same(Pose a, Pose b) {
        return a.at().equals(b.at(), 1e-5f) && a.size().equals(b.size(), 1e-5f) && Math.abs(a.turn().dot(b.turn())) > 0.999999f;
    }

    private static double dist(V a, V b) {
        return a.sub(b).len();
    }
}
