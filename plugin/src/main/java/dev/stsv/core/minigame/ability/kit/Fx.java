package dev.stsv.core.minigame.ability.kit;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Effects: particles in shapes, layered sounds, display entities (blocks, sprites, text) that grow, spin and fade, a
 * camera kick, a hit-stop, floating damage numbers. Everything here only shows things; the {@link Ctx} versions of the
 * display helpers also tie the entity to its owner so it never outlives the match.
 *
 * <p>Every ability has a colour (its file's color) and should keep to it plus white and one accent: that is how a
 * player reads, in the middle of a fight, whose fireball is coming.
 */
public final class Fx {

    private Fx() {}

    // ------------------------------------------------------------------------------------------
    // Sounds
    // ------------------------------------------------------------------------------------------

    public static void sound(Location at, Sound s, float volume, float pitch) {
        at.getWorld().playSound(at, s, SoundCategory.PLAYERS, volume, pitch);
    }

    /** A sound with a little random pitch, so repeated ones do not drone. */
    /**
     * One of 능력자 대전's own pack sounds (tools/assetgen/sounds_ability_*.py): "<id>.<kind>" plays
     * stsv:ability.<id>.<kind>; a player without the pack hears nothing, so pair it with a vanilla layer where it matters.
     */
    public static void sound(Location at, String ability, float volume, float pitch) {
        if (at.getWorld() == null) return;
        at.getWorld().playSound(at, "stsv:ability." + ability, org.bukkit.SoundCategory.PLAYERS, volume, pitch);
    }

    public static void soundVaried(Location at, Sound s, float volume, float pitch) {
        sound(at, s, volume, pitch + (float) ThreadLocalRandom.current().nextDouble(-0.06, 0.06));
    }

    // ------------------------------------------------------------------------------------------
    // Particles
    // ------------------------------------------------------------------------------------------

    public static Particle.DustOptions dust(int rgb, float size) {
        return new Particle.DustOptions(Color.fromRGB(rgb & 0xFFFFFF), size);
    }

    public static void dust(Location at, int rgb, float size, int count, double spread) {
        at.getWorld().spawnParticle(Particle.DUST, at, count, spread, spread, spread, 0, dust(rgb, size));
    }

    /** A particle with whatever data it needs (a colour for those that take one), never throwing on a wrong guess. */
    public static void particle(Location at, Particle p, int count, double spread, double speed, int rgb) {
        Class<?> type = p.getDataType();
        World w = at.getWorld();
        if (type == Color.class) w.spawnParticle(p, at, count, spread, spread, spread, speed, Color.fromRGB(rgb & 0xFFFFFF));
        else if (type == Particle.DustOptions.class) w.spawnParticle(p, at, count, spread, spread, spread, speed, dust(rgb, 1.2f));
        else if (type == Void.class) w.spawnParticle(p, at, count, spread, spread, spread, speed);
        else if (type == Float.class) w.spawnParticle(p, at, count, spread, spread, spread, speed, 1f);
    }

    public static void particle(Location at, Particle p, int count, double spread, double speed) {
        particle(at, p, count, spread, speed, 0xFFFFFF);
    }

    /** A flat ring of radius r at y, points around it. */
    public static void ring(Location center, double r, int points, int rgb, float size) {
        World w = center.getWorld();
        Particle.DustOptions d = dust(rgb, size);
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            w.spawnParticle(Particle.DUST, center.getX() + Math.cos(a) * r, center.getY(), center.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0, d);
        }
    }

    /** A flat ring of another particle. */
    public static void ring(Location center, double r, int points, Particle p, double speed) {
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            Location at = center.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r);
            particle(at, p, 1, 0, speed);
        }
    }

    /** A dotted line from a to b. */
    public static void line(Location a, Location b, double step, int rgb, float size) {
        Vector d = b.toVector().subtract(a.toVector());
        double len = d.length();
        if (len < 1e-6) return;
        d.multiply(1 / len);
        Particle.DustOptions o = dust(rgb, size);
        for (double t = 0; t <= len; t += step)
            a.getWorld().spawnParticle(Particle.DUST, a.getX() + d.getX() * t, a.getY() + d.getY() * t, a.getZ() + d.getZ() * t, 1, 0, 0, 0, 0, o);
    }

    /** A burst: sparks of the colour flying out, a flash in the middle. */
    public static void burst(Location at, int rgb, int count, double speed) {
        World w = at.getWorld();
        w.spawnParticle(Particle.DUST, at, count, 0.25, 0.25, 0.25, 0, dust(rgb, 1.6f));
        particle(at, Particle.FLASH, 1, 0, 0, rgb);
        w.spawnParticle(Particle.FIREWORK, at, Math.max(2, count / 3), 0.05, 0.05, 0.05, speed);
    }

    /** A shock wave on the ground: a ring of the colour and dust from the floor. */
    public static void shockwave(Location at, double r, int rgb) {
        ring(at.clone().add(0, 0.15, 0), r, Math.max(12, (int) (r * 10)), rgb, 1.5f);
        ring(at.clone().add(0, 0.1, 0), r * 0.7, Math.max(8, (int) (r * 7)), Particle.CLOUD, 0.02);
    }

    /** A swept arc in front of a player (a slash), right to left, at chest height. */
    public static void slash(Player p, int rgb, double reach, boolean wide) {
        Location eye = p.getEyeLocation();
        Vector f = eye.getDirection().setY(0);
        if (f.lengthSquared() < 1e-6) f = new Vector(0, 0, 1);
        f.normalize();
        Vector right = new Vector(-f.getZ(), 0, f.getX());
        int n = wide ? 11 : 7;
        double span = wide ? 1.4 : 0.9;
        Particle.DustOptions o = dust(rgb, 1.1f), w = dust(0xFFFFFF, 0.7f);
        for (int i = 0; i < n; i++) {
            double t = -span + 2 * span * i / (n - 1);
            double fwd = reach * Math.cos(t * 0.8), side = reach * 0.6 * Math.sin(t);
            Location at = eye.clone().add(f.clone().multiply(fwd)).add(right.clone().multiply(side)).add(0, -0.35 - t * 0.12, 0);
            p.getWorld().spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, i % 3 == 0 ? w : o);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Feel: a camera kick, a hit-stop, damage numbers
    // ------------------------------------------------------------------------------------------

    /** The hurt camera tilt (no damage): a short screen shake. */
    public static void shake(Player p) {
        p.sendHurtAnimation(ThreadLocalRandom.current().nextFloat() * 360f);
    }

    /** Everyone within r of at gets a shake, weaker (none) farther out. */
    public static void shakeAround(Location at, double r, Collection<? extends Player> who) {
        for (Player p : who) if (p.getWorld().equals(at.getWorld()) && p.getLocation().distanceSquared(at) <= r * r) shake(p);
    }

    /** A damage number popping up from at, seen by viewers only. */
    public static TextDisplay number(Ctx ctx, Location at, double amount, int rgb, boolean big, Collection<Player> viewers) {
        String s = Params.format(Math.round(amount * 2) / 2.0);
        Location from = at.clone().add(ThreadLocalRandom.current().nextDouble(-0.3, 0.3), 0, ThreadLocalRandom.current().nextDouble(-0.3, 0.3));
        TextDisplay d = from.getWorld().spawn(from, TextDisplay.class, t -> {
            t.setPersistent(false);
            t.setVisibleByDefault(false);
            t.text(Component.text(s, TextColor.color(rgb)).decoration(TextDecoration.BOLD, big));
            t.setBillboard(Display.Billboard.CENTER);
            t.setShadowed(true);
            t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            t.setSeeThrough(true);
            t.setBrightness(new Display.Brightness(15, 15));
            float sc = big ? 1.5f : 1.0f;
            t.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(sc * 0.4f), new Quaternionf()));
        });
        for (Player v : viewers) v.showEntity(ctx.host().plugin(), d);
        ctx.track(d, 18);
        ctx.later(1, () -> grow(d, new Vector3f(0, 0.7f, 0), big ? 1.5f : 1.0f, 8));
        ctx.later(10, () -> grow(d, new Vector3f(0, 1.1f, 0), 0.01f, 8));
        return d;
    }

    /** Moves (translation) and scales a display smoothly over ticks (call at least a tick after it was spawned). */
    public static void grow(Display d, Vector3f translation, float scale, int ticks) {
        if (!d.isValid()) return;
        Transformation t = d.getTransformation();
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(translation, t.getLeftRotation(), new Vector3f(scale), t.getRightRotation()));
    }

    /** The same with a turn about y (degrees) added. */
    public static void spin(Display d, float degreesY, float scale, int ticks) {
        if (!d.isValid()) return;
        Transformation t = d.getTransformation();
        Quaternionf r = new Quaternionf(t.getLeftRotation()).rotateY((float) Math.toRadians(degreesY));
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(t.getTranslation(), r, new Vector3f(scale), t.getRightRotation()));
    }

    /** A hit that lands hard: the victim stops dead for ticks (its knock-back comes after), a camera kick for both. */
    public static void hitStop(Ctx ctx, LivingEntity victim, int ticks, Vector knock) {
        victim.setVelocity(new Vector());
        if (victim instanceof Player p) shake(p);
        ctx.later(Math.max(1, ticks), () -> {
            if (victim.isValid() && knock != null) {
                double keep = 1 - Ctx.steady(victim);
                victim.setVelocity(new Vector(knock.getX() * keep, knock.getY(), knock.getZ() * keep));
            }
        });
    }

    // ------------------------------------------------------------------------------------------
    // Displays (spawned here; use Ctx's versions so they are cleaned up with their owner)
    // ------------------------------------------------------------------------------------------

    static BlockDisplay block(Location at, BlockData data, float scale, boolean bright) {
        return at.getWorld().spawn(at, BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(data);
            d.setTeleportDuration(1);
            if (bright) d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(-scale / 2, -scale / 2, -scale / 2), new Quaternionf(), new Vector3f(scale),
                    new Quaternionf()));
        });
    }

    /** An item display of item model key (stsv:&lt;name&gt;), or of the material if key is null. */
    static ItemDisplay item(Location at, NamespacedKey model, Material fallback, float scale, Display.Billboard billboard, boolean bright) {
        ItemStack it = new ItemStack(fallback == null ? Material.PAPER : fallback);
        if (model != null) it.editMeta(m -> m.setItemModel(model));
        return at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(it);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setBillboard(billboard);
            d.setTeleportDuration(1);
            if (bright) d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale), new Quaternionf()));
        });
    }

    /** A rotation lying flat on the ground (an item display's picture facing up). */
    public static Quaternionf flat() {
        return new Quaternionf(new AxisAngle4f((float) (-Math.PI / 2), 1, 0, 0));
    }
}
