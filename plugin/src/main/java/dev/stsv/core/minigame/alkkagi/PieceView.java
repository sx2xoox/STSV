package dev.stsv.core.minigame.alkkagi;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * One piece drawn on the board: an item display with its model (janggi_&lt;side&gt;_&lt;kind&gt;, or a flat coloured tile
 * when the model is not in the pack), never saved. It moves only while its disc moves: a teleport a tick with the
 * client's own glide over {@code smoothing} ticks (as the circuit's karts and ghosts), nothing while it rests. Off the
 * board it falls: it keeps going over the edge, drops into the gutter tipping over, lies there a moment, and goes.
 */
final class PieceView {

    static final NamespacedKey TAG = new NamespacedKey("stsv", "alkkagi_piece");
    /** gravity of the fall (blocks/tick²) and how long a fallen piece lies in the gutter (ticks) */
    static final double FALL_G = 0.06;
    static final int LIE_TICKS = 30;

    final int id;
    final Piece.Side side;
    final Piece.Kind kind;
    private final World world;
    private final BoardLayout layout;
    private final float scale, yaw;
    private ItemDisplay display;
    private double lastX = Double.NaN, lastZ = Double.NaN;
    // the fall
    private boolean falling;
    private int fallTicks;
    private double fx, fy, fz, fvx, fvz, fvy;
    private float tilt;
    private boolean landed;
    private int punchTicks;

    /**
     * @param model the piece's model, or null (a flat coloured tile instead)
     * @param sized whether the models are drawn at the piece's own size (else they are king-sized and scaled here)
     */
    PieceView(int id, Piece.Side side, Piece.Kind kind, World world, BoardLayout layout, NamespacedKey model, boolean sized, float yawOffset,
              int smoothing, double x, double z) {
        this.id = id;
        this.side = side;
        this.kind = kind;
        this.world = world;
        this.layout = layout;
        this.scale = model != null && sized ? 1f : (float) kind.diameter;
        // each side's characters read upright to its own player: a display with yaw Y shows the glyph upright to someone
        // looking toward Y (초 sits at −z looking +z: yaw 0, 한 the other way)
        this.yaw = (side == Piece.Side.CHO ? 0f : 180f) + yawOffset;
        Location at = where(x, z);
        display = world.spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTeleportDuration(smoothing);
            d.setInterpolationDuration(3);
            d.setShadowRadius((float) kind.radius);
            d.setShadowStrength(0.6f);
            d.setViewRange(1.5f);
            d.setItemStack(item(model));
            d.setTransformation(shape(model == null, 0));
            d.getPersistentDataContainer().set(TAG, PersistentDataType.BYTE, (byte) 1);
        });
        lastX = x;
        lastZ = z;
    }

    private ItemStack item(NamespacedKey model) {
        if (model != null) {
            ItemStack it = new ItemStack(Material.PAPER);
            it.editMeta(m -> m.setItemModel(model));
            return it;
        }
        boolean cho = side == Piece.Side.CHO;
        Material m = kind == Piece.Kind.KING ? (cho ? Material.GREEN_GLAZED_TERRACOTTA : Material.RED_GLAZED_TERRACOTTA)
                : (cho ? Material.GREEN_CONCRETE : Material.RED_CONCRETE);
        return new ItemStack(m);
    }

    /** The display's shape: the model (its pivot is the middle of its bottom), or the stand-in tile; tipped over by tilt. */
    private Transformation shape(boolean standIn, float tilt) {
        Quaternionf rot = new Quaternionf().rotateX(tilt);
        if (standIn) {
            float h = (float) (kind.diameter * 0.18);
            // a block item's middle is the display's position: lifted half its height
            return new Transformation(rot.transform(new Vector3f(0, h / 2, 0)), rot, new Vector3f(scale * 0.9f, h, scale * 0.9f), new Quaternionf());
        }
        return new Transformation(new Vector3f(), rot, new Vector3f(scale), new Quaternionf());
    }

    /** The display's place for a piece at (x, z) on the board: its bottom on the surface. */
    private Location where(double x, double z) {
        return new Location(world, layout.worldX(x), layout.surface(), layout.worldZ(z), yaw, 0);
    }

    boolean valid() {
        return display != null && display.isValid();
    }

    /** To where its disc is now (only when it moved). */
    void move(double x, double z) {
        if (falling || display == null) return;
        if (Math.abs(x - lastX) < 1e-3 && Math.abs(z - lastZ) < 1e-3) return;
        lastX = x;
        lastZ = z;
        display.teleport(where(x, z));
    }

    /** Its disc left the board at (x, z) going (vx, vz) blocks/s: the fall begins. */
    void fall(double x, double z, double vx, double vz) {
        if (falling) return;
        falling = true;
        fallTicks = 0;
        fx = layout.worldX(x);
        fz = layout.worldZ(z);
        fy = layout.surface();
        double v = Math.hypot(vx, vz);
        // at least a nudge over the edge, at most a quick slide
        double k = v < 1e-6 ? 0 : Math.clamp(v, 1.2, 9) / v;
        fvx = vx * k / 20;
        fvz = vz * k / 20;
        fvy = 0.02;
    }

    /** A knock (0..1): it flattens and hops for a beat, then springs back. */
    void punch(float strength) {
        if (falling || display == null || !display.isValid()) return;
        boolean standIn = display.getItemStack().getType() != Material.PAPER;
        Transformation rest = shape(standIn, 0);
        float wide = 1 + 0.22f * strength, flat = 1 - 0.35f * strength;
        Vector3f s = new Vector3f(rest.getScale()).mul(wide, flat, wide);
        Vector3f lift = new Vector3f(rest.getTranslation()).add(0, 0.06f * strength, 0);
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(1);
        display.setTransformation(new Transformation(lift, rest.getLeftRotation(), s, rest.getRightRotation()));
        punchTicks = 2;
    }

    /** A tick of its effects (the spring back from a knock). */
    void fx() {
        if (punchTicks <= 0 || --punchTicks > 0) return;
        if (falling || display == null || !display.isValid()) return;
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(3);
        display.setTransformation(shape(display.getItemStack().getType() != Material.PAPER, 0));
    }

    boolean falling() {
        return falling;
    }

    /** A tick of the fall; true when it is over (the display is gone). */
    boolean fallTick() {
        if (!falling) return false;
        fallTicks++;
        if (display == null || !display.isValid()) return true;
        double floor = layout.gutter() + 0.01;
        if (!landed) {
            fx += fvx;
            fz += fvz;
            fvy -= FALL_G;
            fy = Math.max(floor, fy + fvy);
            fvx *= 0.92;
            fvz *= 0.92;
            // it tips over the edge as it drops, and lands flat
            landed = fy <= floor;
            tilt = landed ? 0 : (float) Math.min(0.9, tilt + 0.18);
            display.teleport(new Location(world, fx, fy, fz, yawToward(), 0));
            display.setInterpolationDelay(0);
            display.setTransformation(shape(display.getItemStack().getType() != Material.PAPER, tilt));
            if (landed) world.playSound(new Location(world, fx, fy, fz), org.bukkit.Sound.BLOCK_WOOD_PLACE, org.bukkit.SoundCategory.PLAYERS, 0.7f, 1.3f);
            return false;
        }
        if (fallTicks > LIE_TICKS + 20) {
            remove();
            return true;
        }
        return false;
    }

    /** The way it slid off (it tips over that way). */
    private float yawToward() {
        if (Math.abs(fvx) + Math.abs(fvz) < 1e-6) return yaw;
        return (float) Math.toDegrees(Math.atan2(-fvx, fvz));
    }

    void remove() {
        if (display != null) display.remove();
        display = null;
    }

}
