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
 * The ball drawn on the lane: an item display with the bowler's ball (bowling_ball_&lt;colour&gt;: 0.84 block across, its
 * pivot its middle; a coloured block when the model is not in the pack), never saved. It waits at the foul line in
 * front of the bowler, then rolls: moved a tick at a time and turned by the way it went.
 */
final class BallView {

    static final String[] COLOURS = {"red", "blue", "green", "purple"};
    private static final Material[] STAND_INS = {Material.RED_CONCRETE, Material.BLUE_CONCRETE, Material.LIME_CONCRETE, Material.PURPLE_CONCRETE};

    private final World world;
    private final AlleyLayout layout;
    private final int lane;
    private final int smoothing;
    private ItemDisplay display;
    private final Quaternionf spin = new Quaternionf();
    private double lastX, lastZ;
    private boolean standIn;

    BallView(World world, AlleyLayout layout, int lane, int smoothing) {
        this.world = world;
        this.layout = layout;
        this.lane = lane;
        this.smoothing = smoothing;
    }

    private Location where(double x, double z, boolean gutter) {
        return new Location(world, layout.worldX(lane, x), (gutter ? layout.gutterFloor() : layout.surface()) + Lane.BALL_R, layout.worldZ(z), 0, 0);
    }

    private Transformation shape() {
        return new Transformation(new Vector3f(), new Quaternionf(spin), standIn ? new Vector3f(0.62f) : new Vector3f(1f), new Quaternionf());
    }

    /** The ball of this colour (0..3) appears at lane (x, z); model: its model, or null. */
    void show(int colour, NamespacedKey model, double x, double z) {
        remove();
        standIn = model == null;
        spin.identity();
        lastX = x;
        lastZ = z;
        display = world.spawn(where(x, z, false), ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTeleportDuration(smoothing);
            d.setInterpolationDuration(1);
            d.setShadowRadius(0.4f);
            d.setShadowStrength(0.7f);
            d.setViewRange(2.5f);
            d.setBrightness(new Display.Brightness(15, 15));
            ItemStack it = new ItemStack(model == null ? STAND_INS[colour % STAND_INS.length] : Material.PAPER);
            if (model != null) it.editMeta(m -> m.setItemModel(model));
            d.setItemStack(it);
            d.setTransformation(shape());
            d.getPersistentDataContainer().set(PinView.TAG, PersistentDataType.BYTE, (byte) 2);
        });
    }

    boolean shown() {
        return display != null && display.isValid();
    }

    /** To lane (x, z), rolling there (it turns by how far it went). */
    void move(double x, double z, boolean gutter, boolean roll) {
        if (!shown()) return;
        double dx = x - lastX, dz = z - lastZ, dist = Math.hypot(dx, dz);
        if (dist < 1e-4) return;
        lastX = x;
        lastZ = z;
        display.teleport(where(x, z, gutter));
        if (!roll) return;
        // the world's way it went (the lane's z runs to −z), the turn about the flat axis across it
        double wx = dx / dist, wz = -dz / dist;
        Quaternionf step = new Quaternionf().rotateAxis((float) (dist / Lane.BALL_R), (float) wz, 0, (float) -wx);
        spin.set(step.mul(spin)).normalize();
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(1);
        display.setTransformation(shape());
    }

    void remove() {
        if (display != null) display.remove();
        display = null;
    }
}
