package dev.stsv.core.minigame.ability.kit;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A projectile of the kit: simulated (no Bukkit projectile), drawn with a display entity and/or a particle trail,
 * moved a tick at a time in small steps so nothing fast skips through a target or a wall. It hits the owner's
 * targets only (enemies, dummies, other players' clones), hangs still inside someone else's time-stop field, and is
 * gone with its owner.
 *
 * <pre>
 * ctx.projectile(from, direction)
 *     .speed(1.3).gravity(0.02).radius(0.5).range(28)
 *     .look(at -> ctx.block(at, Material.MAGMA_BLOCK.createBlockData(), 0.45f, true)).spin(18)
 *     .trail(at -> Fx.particle(at, Particle.FLAME, 2, 0.05, 0.01))
 *     .onHit((target, at) -> ctx.damage(target, 5, Hit.Kind.ACTIVE))
 *     .onEnd(at -> explode(at))
 *     .launch();
 * </pre>
 */
public final class Projectile {

    private final Ctx ctx;
    private Vector pos;
    private Vector vel;
    private double speed = 1.0, gravity, radius = 0.4, range = 30, travelled, spin, homing;
    private int pierce, maxTicks = 200, bounces;
    private double bounceKeep = 0.6;
    private Function<Location, Display> look;
    private Display display;
    private Consumer<Location> trail, onBlock, onEnd, baseTrail, baseEnd;
    private BiConsumer<LivingEntity, Location> onHit;
    private final Set<java.util.UUID> hitAlready = new HashSet<>();
    private Scheduler.Task task;
    private boolean ended, quiet;
    private float angle;
    private dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Run riders;

    Projectile(Ctx ctx, Location from, Vector direction) {
        this.ctx = ctx;
        this.pos = from.toVector();
        this.vel = direction.clone().normalize();
    }

    /** Blocks a tick (default 1). */
    public Projectile speed(double blocksPerTick) {
        speed = blocksPerTick;
        return this;
    }

    /** Blocks a tick taken off the upward speed every tick (0: straight). */
    public Projectile gravity(double g) {
        gravity = g;
        return this;
    }

    /** How close to a target's body it hits (blocks). */
    public Projectile radius(double r) {
        radius = r;
        return this;
    }

    /** Blocks before it ends by itself. */
    public Projectile range(double blocks) {
        range = blocks;
        return this;
    }

    /** Targets it goes through before it ends (0: ends at the first). */
    public Projectile pierce(int n) {
        pierce = n;
        return this;
    }

    /** Bounces off walls and floors this many times, keeping keep of its speed, before a block ends it. */
    public Projectile bounce(int times, double keep) {
        bounces = times;
        bounceKeep = keep;
        return this;
    }

    /** Turns towards the nearest target in front of it, at most turn (0..1) of the way a tick. */
    public Projectile homing(double turn) {
        homing = turn;
        return this;
    }

    public Projectile look(Function<Location, Display> look) {
        this.look = look;
        return this;
    }

    /** Degrees a tick its display turns about its flight. */
    public Projectile spin(double degreesPerTick) {
        spin = degreesPerTick;
        return this;
    }

    public Projectile trail(Consumer<Location> trail) {
        this.trail = trail;
        return this;
    }

    /**
     * The look every bolt of a weapon has under its own (the basic attack's, {@link BasicFx}): drawn every tick before
     * trail, run at the end before onEnd. An ability's trail and onEnd add to it; they do not replace it.
     */
    public Projectile under(Consumer<Location> trail, Consumer<Location> end) {
        this.baseTrail = trail;
        this.baseEnd = end;
        return this;
    }

    /**
     * Stage sprites that ride on it (built with +z along its flight: a glow, a tail), turning with it; they shrink away
     * the tick it ends. Give them a life at least as long as its flight.
     */
    public Projectile ride(dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast cast, java.util.List<dev.stsv.core.minigame.ability.kit.stage.Sprite> sprites) {
        riders = cast.follow(() -> ended ? null : dev.stsv.core.minigame.ability.kit.stage.Place.look(VfxWorld.v(pos.toLocation(ctx.world())), VfxWorld.v(vel)),
                true, sprites);
        return this;
    }

    public Projectile onHit(BiConsumer<LivingEntity, Location> onHit) {
        this.onHit = onHit;
        return this;
    }

    public Projectile onBlock(Consumer<Location> onBlock) {
        this.onBlock = onBlock;
        return this;
    }

    /** Runs once when it ends, however it ends (a hit, a wall, its range, its owner leaving). */
    public Projectile onEnd(Consumer<Location> onEnd) {
        this.onEnd = onEnd;
        return this;
    }

    public Projectile launch() {
        vel.multiply(speed);
        Location at = here();
        if (look != null) {
            display = look.apply(at);
            if (display != null) ctx.track(display, 0);
        }
        task = ctx.every(0, 1, (t, i) -> step()).then(() -> finish(here()));
        return this;
    }

    public Location here() {
        Location l = pos.toLocation(ctx.world());
        if (vel.lengthSquared() > 1e-9) l.setDirection(vel);
        return l;
    }

    public Vector velocity() {
        return vel.clone();
    }

    /** Ends it now (its onEnd runs). */
    public void end() {
        if (task != null) task.cancel();
    }

    public boolean ended() {
        return ended;
    }

    private void finish(Location at) {
        if (ended) return;
        ended = true;
        if (display != null && display.isValid()) display.remove();
        if (riders != null) riders.fade(1);
        if (baseEnd != null && !quiet) baseEnd.accept(at);
        if (onEnd != null && !quiet) onEnd.accept(at);
    }

    /** Whose it is (a mirror asks before it catches it). */
    public Ctx owner() {
        return ctx;
    }

    /** Swallowed (a mirror caught it): gone without its onEnd. */
    void absorb() {
        quiet = true;
        end();
    }

    private void step() {
        if (ctx.host().frozen(here(), ctx.owner())) {
            draw();
            return;
        }
        if (--maxTicks < 0 || travelled >= range) {
            end();
            return;
        }
        if (homing > 0) steer();
        if (gravity > 0) vel.setY(vel.getY() - gravity);
        double len = vel.length();
        int n = Math.max(1, (int) Math.ceil(len / 0.45));
        Vector stepV = vel.clone().multiply(1.0 / n);
        double stepLen = len / n;
        for (int k = 0; k < n; k++) {
            Location from = pos.toLocation(ctx.world());
            if (Mirrors.catches(this, from, stepV)) {
                absorb();
                return;
            }
            if (stepLen > 1e-6) {
                RayTraceResult block = ctx.world().rayTraceBlocks(from, stepV, stepLen, FluidCollisionMode.NEVER, true);
                if (hitTargets(from, stepV, stepLen)) return;
                if (block != null && block.getHitBlock() != null) {
                    Vector hitAt = block.getHitPosition();
                    if (bounces > 0 && block.getHitBlockFace() != null) {
                        bounces--;
                        BlockFace f = block.getHitBlockFace();
                        Vector nrm = new Vector(f.getModX(), f.getModY(), f.getModZ());
                        vel.subtract(nrm.clone().multiply(2 * vel.dot(nrm))).multiply(bounceKeep);
                        pos = hitAt.clone().add(nrm.multiply(0.05));
                        if (onBlock != null) onBlock.accept(pos.toLocation(ctx.world()));
                        draw();
                        return;
                    }
                    pos = hitAt.clone().subtract(stepV.clone().normalize().multiply(0.05));
                    if (onBlock != null) onBlock.accept(pos.toLocation(ctx.world()));
                    end();
                    return;
                }
            }
            pos.add(stepV);
            travelled += stepLen;
        }
        if (!ctx.host().inArena(here())) {
            end();
            return;
        }
        draw();
    }

    /** Checks the step from..from+step against the targets; true when it ended on one. */
    private boolean hitTargets(Location from, Vector stepV, double stepLen) {
        List<LivingEntity> targets = ctx.host().targetsOf(ctx.owner());
        for (LivingEntity t : targets) {
            if (hitAlready.contains(t.getUniqueId()) || !t.isValid()) continue;
            BoundingBox box = t.getBoundingBox().expand(radius);
            if (box.contains(from.toVector()) || box.rayTrace(from.toVector(), stepV, stepLen) != null) {
                hitAlready.add(t.getUniqueId());
                Location at = from.clone();
                if (onHit != null) onHit.accept(t, at);
                if (hitAlready.size() > pierce) {
                    pos = from.toVector();
                    end();
                    return true;
                }
            }
        }
        return false;
    }

    private void steer() {
        LivingEntity best = null;
        double bestD = 16 * 16;
        Vector dir = vel.clone().normalize();
        for (LivingEntity t : ctx.host().targetsOf(ctx.owner())) {
            if (hitAlready.contains(t.getUniqueId())) continue;
            Vector to = t.getLocation().add(0, t.getHeight() / 2, 0).toVector().subtract(pos);
            double d = to.lengthSquared();
            if (d < bestD && to.clone().normalize().dot(dir) > 0.2) {
                bestD = d;
                best = t;
            }
        }
        if (best == null) return;
        Vector want = best.getLocation().add(0, best.getHeight() / 2, 0).toVector().subtract(pos).normalize();
        double sp = vel.length();
        vel = dir.multiply(1 - homing).add(want.multiply(homing)).normalize().multiply(sp);
    }

    private void draw() {
        Location at = here();
        if (display != null && display.isValid()) {
            angle += (float) spin;
            Location to = at.clone();
            to.setYaw(at.getYaw() + angle);
            display.teleport(to);
        }
        if (baseTrail != null) baseTrail.accept(at);
        if (trail != null) trail.accept(at);
    }
}
