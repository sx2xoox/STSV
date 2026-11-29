package dev.stsv.core.minigame.ability.kit;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A warning on the ground before a big hit, seen by everyone: the shape's edge in red dots and a red fill that grows
 * until the moment it lands (a circle: the pack's warning decal, stsv:ability_fx_warn, lying flat; a line: a flat red
 * strip; a cone: dots), with a rising tick sound. Then the hit's code runs. Every ultimate that hits an area should
 * warn first: that is the counterplay.
 *
 * <pre>
 * ctx.telegraph(Shape.circle(4), where, 24).then(() -> land(where));
 * </pre>
 */
public final class Telegraph {

    public static final NamespacedKey DECAL = new NamespacedKey("stsv", "ability_fx_warn");
    public static final int RED = 0xFF3B30;

    private final Ctx ctx;
    private final Shape shape;
    private final Location center;
    private final int ticks;
    private Runnable then;
    private int edge = RED;
    private boolean quiet;

    Telegraph(Ctx ctx, Shape shape, Location center, int ticks) {
        this.ctx = ctx;
        this.shape = shape;
        this.center = center.clone();
        this.ticks = Math.max(4, ticks);
    }

    /** The edge's colour (default red; the ability's own for its friendly zones). */
    public Telegraph color(int rgb) {
        edge = rgb;
        return this;
    }

    /** No warning sound (many small warnings at once). */
    public Telegraph quiet() {
        quiet = true;
        return this;
    }

    public Telegraph then(Runnable r) {
        then = r;
        start();
        return this;
    }

    private void start() {
        Location ground = center.clone();
        Display fill = switch (shape) {
            case Shape.Circle c -> decal(ground, c.r());
            case Shape.Ring r -> decal(ground, r.outer());
            case Shape.Line l -> strip(ground, l);
            default -> null;
        };
        if (fill != null) ctx.track(fill, ticks + 2);
        if (!quiet) Fx.sound(center, Sound.BLOCK_NOTE_BLOCK_BIT, 0.8f, 0.6f);
        ctx.every(0, 1, (t, i) -> {
            if (i % 3 == 0) shape.outline(ground.clone().add(0, 0.12, 0), 0.6, p -> Fx.dust(p, edge, 1.1f, 1, 0));
            if (!quiet && i > 0 && i % 8 == 0) Fx.sound(center, Sound.BLOCK_NOTE_BLOCK_BIT, 0.5f, 0.6f + 1.2f * i / ticks);
            if (i == 1 && fill != null) grow(fill, ticks - 1);
            if (i >= ticks) {
                t.cancel();
                if (fill != null && fill.isValid()) fill.remove();
                if (then != null) then.run();
            }
        });
    }

    private Display decal(Location at, double r) {
        float d = (float) (r * 2);
        ItemDisplay x = Fx.item(at.clone().add(0, 0.06, 0), DECAL, Material.RED_STAINED_GLASS_PANE, 0.01f, Display.Billboard.FIXED, true);
        x.setTransformation(new Transformation(new Vector3f(), Fx.flat(), new Vector3f(0.01f, 0.01f, 0.01f), new Quaternionf()));
        x.setGlowColorOverride(org.bukkit.Color.fromRGB(edge));
        x.getPersistentDataContainer().set(new NamespacedKey("stsv", "ability_decal_size"), org.bukkit.persistence.PersistentDataType.FLOAT, d);
        return x;
    }

    private Display strip(Location at, Shape.Line l) {
        Vector u = l.unit();
        float w = (float) l.w();
        Quaternionf rot = new Quaternionf().rotateY((float) Math.atan2(u.getX(), u.getZ()));
        BlockDisplay b = Fx.block(at.clone().add(0, 0.05, 0), Material.RED_STAINED_GLASS.createBlockData(), 1, true);
        Vector3f shift = rot.transform(new Vector3f(-w, 0, 0));
        b.setTransformation(new Transformation(shift, rot, new Vector3f(w * 2, 0.02f, 0.01f), new Quaternionf()));
        b.getPersistentDataContainer().set(new NamespacedKey("stsv", "ability_decal_size"), org.bukkit.persistence.PersistentDataType.FLOAT,
                (float) l.length());
        return b;
    }

    private static void grow(Display d, int ticks) {
        if (!d.isValid()) return;
        Float size = d.getPersistentDataContainer().get(new NamespacedKey("stsv", "ability_decal_size"), org.bukkit.persistence.PersistentDataType.FLOAT);
        if (size == null) return;
        Transformation t = d.getTransformation();
        Vector3f scale = d instanceof BlockDisplay ? new Vector3f(t.getScale().x, t.getScale().y, size) : new Vector3f(size, size, size);
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(t.getTranslation(), t.getLeftRotation(), scale, t.getRightRotation()));
    }
}
