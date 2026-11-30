package dev.stsv.core.minigame.ability.kit;

import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * An ability's only door to the world (one per player per match). Everything made through it (tasks, displays, clones,
 * temporary blocks, hidings, projectiles, areas) belongs to its owner and is taken away when the owner is out or the
 * match ends; everything it hurts goes through the match's damage pipeline (hooks, kill credit, the kill feed); every
 * crowd control goes through {@link Status} (diminishing returns). See docs/admin/능력자_대전_능력_만들기.md.
 */
public final class Ctx {

    private final Host host;
    private final Player player;
    private final AbilitySpec spec;
    private final int rgb;

    public Ctx(Host host, Player player, AbilitySpec spec) {
        this.host = host;
        this.player = player;
        this.spec = spec;
        this.rgb = Integer.parseInt(spec.color().substring(1), 16);
    }

    // ------------------------------------------------------------------------------------------
    // Who and where
    // ------------------------------------------------------------------------------------------

    public Host host() {
        return host;
    }

    public UUID owner() {
        return player.getUniqueId();
    }

    public Player player() {
        return player;
    }

    public AbilitySpec spec() {
        return spec;
    }

    public Params params() {
        return spec.params();
    }

    public World world() {
        return host.world();
    }

    public long now() {
        return host.now();
    }

    /** The ability's colour as 0xRRGGBB. */
    public int rgb() {
        return rgb;
    }

    public TextColor color() {
        return TextColor.color(rgb);
    }

    /** Middle of a body (where projectiles aim, where effects burst). */
    public static Location middle(LivingEntity e) {
        return e.getLocation().add(0, e.getHeight() * 0.55, 0);
    }

    // ------------------------------------------------------------------------------------------
    // Targets
    // ------------------------------------------------------------------------------------------

    public boolean isEnemy(Entity e) {
        return host.isEnemy(owner(), e);
    }

    /** Every target of the owner (enemies alive, dummies, enemies' clones). */
    public List<LivingEntity> enemies() {
        return host.targetsOf(owner());
    }

    public List<LivingEntity> enemiesNear(Location at, double r) {
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity t : enemies()) if (t.getWorld().equals(at.getWorld()) && middle(t).distanceSquared(at) <= r * r) out.add(t);
        out.sort(Comparator.comparingDouble(t -> t.getLocation().distanceSquared(at)));
        return out;
    }

    public List<LivingEntity> enemiesIn(Shape shape, Location center) {
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity t : enemies()) if (shape.contains(center, t)) out.add(t);
        return out;
    }

    public LivingEntity nearestEnemy(Location at, double r) {
        List<LivingEntity> l = enemiesNear(at, r);
        return l.isEmpty() ? null : l.getFirst();
    }

    /**
     * The enemy the owner looks at (within range, a body within width of the crosshair line, nothing solid between),
     * or null. The nearest along the line wins.
     */
    public LivingEntity enemyInSight(double range, double width) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection();
        RayTraceResult wall = world().rayTraceBlocks(eye, dir, range, FluidCollisionMode.NEVER, true);
        double limit = wall == null ? range : wall.getHitPosition().distance(eye.toVector());
        LivingEntity best = null;
        double bestT = Double.MAX_VALUE;
        for (LivingEntity t : enemies()) {
            RayTraceResult r = t.getBoundingBox().expand(width).rayTrace(eye.toVector(), dir, limit);
            if (r == null) continue;
            double d = r.getHitPosition().distance(eye.toVector());
            if (d < bestT) {
                bestT = d;
                best = t;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------------------------------
    // Hurting and helping
    // ------------------------------------------------------------------------------------------

    /** The skill's name for a kind (the kill feed shows it). */
    public String skillName(Hit.Kind kind) {
        return switch (kind) {
            case PASSIVE -> spec.passive().name();
            case ACTIVE -> spec.active().name();
            case ULTIMATE -> spec.ultimate().name();
            case BASIC -> spec.weapon().name();
            default -> "";
        };
    }

    /** Damage from one of the owner's skills (ignores armour, no vanilla knock-back: use {@link #knock}). */
    public void damage(LivingEntity target, double amount, Hit.Kind kind) {
        host.damage(player, target, amount, kind, skillName(kind), false);
    }

    /** The same, as a projectile (abilities that guard against projectiles see it). */
    public void damageShot(LivingEntity target, double amount, Hit.Kind kind) {
        host.damage(player, target, amount, kind, skillName(kind), true);
    }

    public void heal(double amount) {
        host.heal(player, amount);
    }

    public void heal(LivingEntity who, double amount) {
        host.heal(who, amount);
    }

    // ------------------------------------------------------------------------------------------
    // Crowd control (diminishing returns on the hard kinds; ticks capped at 3 s)
    // ------------------------------------------------------------------------------------------

    public Status status() {
        return host.status();
    }

    public int stun(LivingEntity t, int ticks) {
        return host.status().stun(t, ticks);
    }

    public int freeze(LivingEntity t, int ticks) {
        return host.status().freeze(t, ticks);
    }

    public int root(LivingEntity t, int ticks) {
        return host.status().root(t, ticks);
    }

    public int knockUp(LivingEntity t, double power, int ticks) {
        return host.status().knockUp(t, power, ticks);
    }

    public void slow(LivingEntity t, int ticks, double fraction) {
        host.status().slow(t, ticks, fraction);
    }

    public void silence(LivingEntity t, int ticks) {
        host.status().silence(t, ticks);
    }

    public void mark(LivingEntity t, String key, int ticks) {
        host.status().mark(t, owner() + ":" + key, ticks);
    }

    public boolean marked(LivingEntity t, String key) {
        return host.status().marked(t, owner() + ":" + key);
    }

    public void unmark(LivingEntity t, String key) {
        host.status().unmark(t, owner() + ":" + key);
    }

    // ------------------------------------------------------------------------------------------
    // Time
    // ------------------------------------------------------------------------------------------

    public Scheduler.Task later(int delay, Runnable r) {
        return host.scheduler().later(owner(), spec.id(), delay, r);
    }

    /** body(task, run) every period ticks after delay, until cancelled. */
    public Scheduler.Task every(int delay, int period, BiConsumer<Scheduler.Task, Integer> body) {
        return host.scheduler().every(owner(), spec.id(), delay, period, 0, body);
    }

    /** body(task, run) times times, every period ticks (the first now). */
    public Scheduler.Task repeat(int times, int period, BiConsumer<Scheduler.Task, Integer> body) {
        return host.scheduler().every(owner(), spec.id(), 0, period, times, body);
    }

    // ------------------------------------------------------------------------------------------
    // Things in the world
    // ------------------------------------------------------------------------------------------

    /** Ties an entity to the owner: removed after ticks (0: when the owner is out). */
    public <E extends Entity> E track(E e, int ticks) {
        return host.scheduler().track(owner(), e, ticks);
    }

    /** A block display centred on at (scale: its side in blocks), bright if lit. Removed with the owner (or use track). */
    public BlockDisplay block(Location at, BlockData data, float scale, boolean lit) {
        return track(Fx.block(at, data, scale, lit), 0);
    }

    /** A picture or model of the pack (stsv:&lt;model&gt;, fallback material without the pack). */
    public ItemDisplay sprite(Location at, String model, Material fallback, float scale, Display.Billboard billboard, boolean lit) {
        return track(Fx.item(at, model == null ? null : new NamespacedKey("stsv", model), fallback, scale, billboard, lit), 0);
    }

    /**
     * The displays one use of a skill may spawn (its budget: minigames.ability.fx): play {@code Looks} shapes through it.
     * <pre>
     * Cast c = ctx.cast(Limits.Tier.ACTIVE);
     * c.play(Place.at(VfxWorld.v(at)), Looks.explosion(pal, 3, 0.5, seed));
     * </pre>
     */
    public dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast cast(dev.stsv.core.minigame.ability.kit.stage.Limits.Tier tier) {
        return host.stage().cast(owner(), tier);
    }

    public Projectile projectile(Location from, Vector direction) {
        return new Projectile(this, from, direction);
    }

    public Area area(Shape shape, Supplier<Location> center) {
        return new Area(this, shape, center);
    }

    public Area area(Shape shape, Location center) {
        Location c = center.clone();
        return new Area(this, shape, () -> c);
    }

    /** A ground warning before a hit: ctx.telegraph(shape, where, ticks).then(() -> ...). */
    public Telegraph telegraph(Shape shape, Location center, int ticks) {
        return new Telegraph(this, shape, center, ticks);
    }

    /** A block for a while, only where nothing solid stands (false otherwise). */
    public boolean tempBlock(Block b, BlockData data, int ticks) {
        return host.tempBlocks().place(owner(), b, data, ticks);
    }

    /** A copy of source (the owner, or anyone) at a place: ctx.clone(ctx.player(), at).mirror().life(100).spawn(). */
    public Clone.Builder clone(Player source, Location at) {
        return Clone.of(this, source, at);
    }

    /** viewer does not see target for ticks (an illusion). */
    public void hideFrom(Player viewer, Entity target, int ticks) {
        host.illusions().hide(owner(), viewer, target, ticks);
    }

    /** A time-stop field: everything but the owner's own holds still inside. */
    public void freezeField(Location center, double radius, int ticks) {
        host.freezeField(owner(), center, radius, ticks);
    }

    public void glow(Entity e, Color c) {
        host.glow(e, c);
    }

    // ------------------------------------------------------------------------------------------
    // Movement
    // ------------------------------------------------------------------------------------------

    /** A teleport (past the minigame world's guard). Keeps the look of the destination location. */
    public boolean teleport(Entity e, Location to) {
        return host.teleport(e, to);
    }

    /** A push: velocity set (not added) so pushes feel the same whatever the player was doing. */
    public void dash(Vector velocity) {
        player.setVelocity(velocity);
        player.setFallDistance(0);
    }

    /** Knocks t away from from (horizontal power, then up). */
    public void knock(LivingEntity t, Location from, double power, double up) {
        Vector d = t.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (d.lengthSquared() < 1e-6) d = from.getDirection().setY(0);
        if (d.lengthSquared() < 1e-6) d = new Vector(0, 0, 1);
        if (!host.status().canMove(t) && host.status().hardLeft(t) > 0) power *= 0.3;
        t.setVelocity(d.normalize().multiply(power * (1 - steady(t))).setY(up));
    }

    /**
     * How much of a push t shrugs off, 0..1: its knock-back resistance (대지술사's 뿌리내림 raises it). Vanilla hits
     * already honour it; {@link #knock} and {@link Fx#hitStop} scale their sideways push by 1 - this.
     */
    public static double steady(LivingEntity t) {
        org.bukkit.attribute.AttributeInstance a = t.getAttribute(org.bukkit.attribute.Attribute.KNOCKBACK_RESISTANCE);
        return a == null ? 0 : Math.clamp(a.getValue(), 0, 1);
    }

    /**
     * A safe spot up to max blocks from from along dir (only its x, z unless vertical is true): the farthest point
     * the owner fits at (two blocks of room, a floor within 3 below), short of walls, inside the arena. null: no room.
     */
    public Location blinkSpot(Location from, Vector dir, double max, boolean vertical) {
        Vector d = vertical ? dir.clone() : dir.clone().setY(0);
        if (d.lengthSquared() < 1e-9) return null;
        d.normalize();
        Location eye = from.clone().add(0, 1.2, 0);
        RayTraceResult wall = world().rayTraceBlocks(eye, d, max, FluidCollisionMode.NEVER, true);
        double reach = wall == null ? max : Math.max(0, wall.getHitPosition().distance(eye.toVector()) - 0.6);
        for (double t = reach; t >= 1.0; t -= 0.5) {
            Location p = from.clone().add(d.clone().multiply(t));
            Location stand = standAt(p);
            if (stand != null && host.inArena(stand)) {
                stand.setYaw(from.getYaw());
                stand.setPitch(from.getPitch());
                return stand;
            }
        }
        return null;
    }

    /** Where a player could stand at p (its column searched a little up and down), or null. */
    public Location standAt(Location p) {
        Block base = p.getBlock();
        for (int dy : new int[]{0, 1, -1, 2, -2, -3}) {
            Block feet = base.getRelative(0, dy, 0);
            if (feet.isPassable() && feet.getRelative(0, 1, 0).isPassable() && !feet.getRelative(0, -1, 0).isPassable()
                    && !feet.isLiquid()) {
                return new Location(world(), p.getX(), feet.getY(), p.getZ());
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------
    // The owner's own state
    // ------------------------------------------------------------------------------------------

    public int cooldown() {
        return host.cooldown(owner());
    }

    public void cooldown(int ticks) {
        host.cooldown(owner(), ticks);
    }

    public void gauge(double amount) {
        host.gauge(owner(), amount);
    }

    /** A short line on the owner's action bar. */
    public void flash(String miniMessage) {
        host.flash(player, miniMessage, 1500);
    }

    public Collection<Player> audience() {
        return host.audience();
    }

    /** Everyone watching but the caster: screen cues (shakes, flashes, skies) are for the people hit, never the one hitting. */
    public java.util.List<Player> others() {
        java.util.List<Player> out = new java.util.ArrayList<>();
        for (Player p : host.audience()) if (!p.equals(player)) out.add(p);
        return out;
    }
}
