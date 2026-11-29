package dev.stsv.economy.store;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * A store's front (편의점 점검 §10): the two glass door leaves in the doorway (x {@link StoreLayout#DOOR0} ..
 * {@link StoreLayout#DOOR1}) that swing out over the pavement when someone comes to them and shut behind them, and the 24시
 * sticker on the glass beside the door. Both are displays nobody saves (shown while the store's chunk is loaded, put back
 * when it loads again), so a store built before them gets them without being built again; the old 24시 text label a build
 * left is taken away the first time.
 */
final class StoreFront {

    static final String DOOR = "economy:store_door", STICKER = "economy:store_sticker_24";

    private final StoreModule m;
    private final Map<String, Front> fronts = new HashMap<>();

    /** One store's front: its leaves (left, right), its sticker, how open it is, when someone was last near. */
    private static final class Front {
        ItemDisplay left, right, sticker;
        boolean open, oldLabelGone;
        long lastNear = Long.MIN_VALUE;
    }

    StoreFront(StoreModule m) {
        this.m = m;
    }

    // ------------------------------------------------------------------------------------------ pure (unit-tested)

    /** Where the leaves hang: their hinges (local x), the doorway's plane (z, through the wall's middle), half way up. */
    static final double HINGE_L = StoreLayout.DOOR0, HINGE_R = StoreLayout.DOOR1 + 1, DOOR_Z = StoreLayout.FRONT + 0.5, DOOR_Y = 1.0;
    /** How far the leaves swing out (degrees) and how long it takes (ticks); how long they stay open with nobody near. */
    static final float SWING = 85;
    static final int OPEN_TICKS = 6, SHUT_TICKS = 9, HOLD = 16;
    /** The sticker on the outside of the glass left of the door. */
    static final double STICKER_X = StoreLayout.DOOR0 - 0.5, STICKER_Y = 1.35, STICKER_Z = StoreLayout.FRONT - 0.02;

    /**
     * The local yaw a leaf is shown at (store_door's front = its north, the leaf running model +x from its hinge): the left
     * leaf faces in (0), the right one out (180), so both run from their hinge to the doorway's middle; opening turns each
     * so its free end swings out over the pavement (-z).
     */
    static float leafYaw(boolean left, boolean open) {
        if (left) return open ? SWING : 0;
        return open ? 180 - SWING : 180;
    }

    /** Whether someone at local (x, z) is at the door (outside on the pavement in front of it, or just inside it). */
    static boolean atDoor(double x, double z) {
        return x > StoreLayout.DOOR0 - 0.9 && x < StoreLayout.DOOR1 + 1.9 && z > StoreLayout.FRONT - 1.9 && z < StoreLayout.FRONT + 2.3;
    }

    /** Where the free end of a leaf is (local x, z) at a local yaw (heading of the leaf = yaw + 90). */
    static double[] freeEnd(boolean left, float yaw) {
        double h = Math.toRadians(yaw + 90);
        double hx = left ? HINGE_L : HINGE_R;
        return new double[]{hx + Math.sin(h), DOOR_Z + Math.cos(h)};
    }

    // ------------------------------------------------------------------------------------------ in the world

    /** Every few ticks: each loaded store has its front, its door opens for whoever comes to it and shuts after them. */
    void tick(Collection<StoreModule.Shop> shops, long tick) {
        fronts.keySet().removeIf(name -> {
            boolean gone = shops.stream().noneMatch(s -> s.name.equals(name));
            if (gone) clear(fronts.get(name));
            return gone;
        });
        for (StoreModule.Shop shop : shops) {
            Front f = fronts.computeIfAbsent(shop.name, k -> new Front());
            if (!shop.loaded() || m.building(shop.name)) {
                clear(f);
                continue;
            }
            ensure(shop, f);
            boolean near = someoneAtDoor(shop);
            if (near) f.lastNear = tick;
            boolean want = near || tick - f.lastNear < HOLD;
            if (want != f.open) swing(shop, f, want);
        }
    }

    /** Everything taken away (the module stops). */
    void clear() {
        for (Front f : fronts.values()) clear(f);
        fronts.clear();
    }

    private static void clear(Front f) {
        if (f == null) return;
        for (Entity e : new Entity[]{f.left, f.right, f.sticker}) if (e != null && e.isValid()) e.remove();
        f.left = f.right = f.sticker = null;
        f.open = false;
    }

    private boolean someoneAtDoor(StoreModule.Shop shop) {
        for (StoreModule.Guest g : m.guestsAt(shop)) if (atDoor(g.s.x(), g.s.z())) return true;
        World w = shop.world();
        if (w == null) return false;
        double[] c = shop.site.at((HINGE_L + HINGE_R) / 2, 0, DOOR_Z);
        for (Player p : w.getNearbyPlayers(new Location(w, c[0], c[1] + 1, c[2]), 3.5, 2.5)) {
            double[] l = local(shop, p.getLocation());
            if (atDoor(l[0], l[1])) return true;
        }
        return false;
    }

    /** A world location in the store's own frame (x right, z forward). */
    static double[] local(StoreModule.Shop shop, Location at) {
        double[] o = shop.site.at(0, 0, 0), ex = shop.site.at(1, 0, 0), ez = shop.site.at(0, 0, 1);
        double dx = at.getX() - o[0], dz = at.getZ() - o[2];
        double rx = ex[0] - o[0], rz = ex[2] - o[2], fx = ez[0] - o[0], fz = ez[2] - o[2];
        return new double[]{dx * rx + dz * rz, dx * fx + dz * fz};
    }

    private void ensure(StoreModule.Shop shop, Front f) {
        if (!f.oldLabelGone) {   // a store built before the sticker: its 24시 text label goes
            f.oldLabelGone = true;
            World w = shop.world();
            if (w != null) for (Entity e : StoreBuilder.tagged(w, shop.name, shop.site)) {
                if (e instanceof TextDisplay t && net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(t.text()).contains("24시")) t.remove();
            }
        }
        if (!m.has(DOOR)) return;
        if (f.left == null || !f.left.isValid()) {
            f.left = leaf(shop, true, f.open);
        }
        if (f.right == null || !f.right.isValid()) {
            f.right = leaf(shop, false, f.open);
        }
        if (m.has(STICKER) && (f.sticker == null || !f.sticker.isValid())) {
            f.sticker = m.display(shop.at(STICKER_X, STICKER_Y, STICKER_Z, 180), STICKER, 1f);
            f.sticker.setViewRange(1.0f);
            f.sticker.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
        }
    }

    private ItemDisplay leaf(StoreModule.Shop shop, boolean left, boolean open) {
        ItemDisplay d = m.display(shop.at(left ? HINGE_L : HINGE_R, DOOR_Y, DOOR_Z, 0), DOOR, 1f);
        d.setTransformation(turned(shop, left, open));
        d.setViewRange(1.0f);
        d.setDisplayWidth(2.5f);
        d.setDisplayHeight(2.5f);
        return d;
    }

    private static Transformation turned(StoreModule.Shop shop, boolean left, boolean open) {
        float yaw = shop.site.yaw(leafYaw(left, open));
        return new Transformation(new Vector3f(), new Quaternionf().rotationY((float) Math.toRadians(-yaw)), new Vector3f(1, 1, 1), new Quaternionf());
    }

    private void swing(StoreModule.Shop shop, Front f, boolean open) {
        f.open = open;
        for (boolean left : new boolean[]{true, false}) {
            ItemDisplay d = left ? f.left : f.right;
            if (d == null || !d.isValid()) continue;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(open ? OPEN_TICKS : SHUT_TICKS);
            d.setTransformation(turned(shop, left, open));
        }
        World w = shop.world();
        if (w == null || f.left == null) return;
        Location at = shop.at((HINGE_L + HINGE_R) / 2, 1, DOOR_Z, 0);
        w.playSound(at, open ? Sound.BLOCK_COPPER_DOOR_OPEN : Sound.BLOCK_COPPER_DOOR_CLOSE, 0.35f, open ? 1.35f : 1.2f);
    }
}
