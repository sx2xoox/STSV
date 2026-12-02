package dev.stsv.core.minigame.bowling;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * One pin drawn on the deck: an item display with the pin's model (bowling_pin: 1 block tall, its pivot the middle of
 * its base; a white post when the model is not in the pack), never saved. It stands on its spot, tips over the way it
 * was knocked and slides with its disc (a teleport a tick, the client gliding in between), and is taken away by the
 * sweep.
 */
final class PinView {

    static final NamespacedKey TAG = new NamespacedKey("stsv", "bowling_piece");
    /** how far a lying pin's middle is over the floor (half its belly) */
    static final float LIE_LIFT = 0.2f;

    private final World world;
    private final AlleyLayout layout;
    private final int lane;
    private final NamespacedKey model;
    private final int smoothing;
    private ItemDisplay display;
    private boolean down;
    private double lastX = Double.NaN, lastZ = Double.NaN;
    /** ticks until a pin that left the deck is taken away */
    private int goneIn = -1;

    PinView(World world, AlleyLayout layout, int lane, NamespacedKey model, int smoothing) {
        this.world = world;
        this.layout = layout;
        this.lane = lane;
        this.model = model;
        this.smoothing = smoothing;
    }

    private Location where(double x, double z) {
        return new Location(world, layout.worldX(lane, x), layout.surface(), layout.worldZ(z), 0, 0);
    }

    /** Standing (the model's pivot is its base), or lying along a direction of the world (dx, dz). */
    private Transformation shape(boolean lying, double dx, double dz) {
        Quaternionf rot = new Quaternionf();
        Vector3f move = new Vector3f();
        if (lying) {
            double len = Math.hypot(dx, dz);
            if (len < 1e-6) {
                dx = 0;
                dz = -1;
                len = 1;
            }
            dx /= len;
            dz /= len;
            // tipped a quarter turn about the flat axis across its way, its middle left where its base was
            rot.rotateAxis((float) (Math.PI / 2), (float) dz, 0, (float) -dx);
            move.set((float) (-dx * 0.5), LIE_LIFT, (float) (-dz * 0.5));
        }
        if (model == null) {
            // a block item's middle is the display's position: lifted half its height along its own axis
            move.add(rot.transform(new Vector3f(0, 0.5f, 0)));
            return new Transformation(move, rot, new Vector3f(0.4f, 1f, 0.4f), new Quaternionf());
        }
        return new Transformation(move, rot, new Vector3f(1f), new Quaternionf());
    }

    /** The pin stands (again) at lane (x, z). */
    void stand(double x, double z) {
        down = false;
        goneIn = -1;
        lastX = x;
        lastZ = z;
        if (display != null && display.isValid()) {
            display.setTeleportDuration(0);
            display.teleport(where(x, z));
            display.setInterpolationDelay(0);
            display.setInterpolationDuration(0);
            display.setTransformation(shape(false, 0, 0));
            return;
        }
        display = world.spawn(where(x, z), ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setShadowRadius(0.2f);
            d.setShadowStrength(0.6f);
            d.setViewRange(2.5f);
            d.setBrightness(new Display.Brightness(15, 15));
            ItemStack it = new ItemStack(model == null ? Material.WHITE_CONCRETE : Material.PAPER);
            if (model != null) it.editMeta(m -> m.setItemModel(model));
            d.setItemStack(it);
            d.setTransformation(shape(false, 0, 0));
            d.getPersistentDataContainer().set(TAG, PersistentDataType.BYTE, (byte) 1);
        });
    }

    boolean shown() {
        return display != null && display.isValid();
    }

    /** Knocked over, going this way on the lane (vx, vz). */
    void topple(double vx, double vz) {
        if (down || !shown()) return;
        down = true;
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(4);
        // the lane's z runs to the world's north (−z)
        display.setTransformation(shape(true, vx, -vz));
    }

    /** To where its disc is now (only when it moved). */
    void move(double x, double z) {
        if (!shown()) return;
        if (Math.abs(x - lastX) < 1e-3 && Math.abs(z - lastZ) < 1e-3) return;
        lastX = x;
        lastZ = z;
        display.setTeleportDuration(smoothing);
        display.teleport(where(x, z));
    }

    /** It left the deck: gone in a moment. */
    void off() {
        if (goneIn < 0) goneIn = 3;
    }

    void tick() {
        if (goneIn > 0 && --goneIn == 0) remove();
    }

    void remove() {
        if (display != null) display.remove();
        display = null;
        goneIn = -1;
    }
}
