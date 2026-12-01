package dev.stsv.core.vehicle;

import dev.stsv.core.content.CustomItem;
import dev.stsv.core.furniture.DisplayView;
import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Look-alike copies of vehicles that are only drawn (the economy server's 기사 driving a vehicle that is away on a job along
 * the 국도): the body, wheels and load of an item's vehicle as item displays, nothing else. No physics, no click boxes,
 * nothing to ride, pick up or bump into, never saved (not persistent), not in the vehicle list. Moved by the caller (a
 * glide over a few ticks), the wheels turning with the way gone. One guest (a mannequin) may sit at its wheel.
 */
final class VehicleGhosts {

    /** On every entity of a ghost: never a vehicle part (VehicleModule#isVehiclePart is false), gone if ever left behind. */
    static final NamespacedKey GHOST = NamespacedKey.fromString("stsv:vehicle_ghost");

    private static final class Ghost {
        final long id;
        final World world;
        final VehicleSpec spec;
        final ItemDisplay body;
        final ItemDisplay load;
        final List<ItemDisplay> wheels = new ArrayList<>();
        ItemDisplay carrier;
        ArmorStand chair;
        double x, y, z, roll;
        float yaw;

        Ghost(long id, World world, VehicleSpec spec, ItemDisplay body, ItemDisplay load) {
            this.id = id;
            this.world = world;
            this.spec = spec;
            this.body = body;
            this.load = load;
        }

        List<Entity> parts() {
            List<Entity> out = new ArrayList<>();
            if (chair != null) out.add(chair);
            if (carrier != null) out.add(carrier);
            out.add(body);
            if (load != null) out.add(load);
            out.addAll(wheels);
            return out;
        }

        boolean valid() {
            return body.isValid();
        }
    }

    private final VehicleModule module;
    private final Map<Long, Ghost> ghosts = new HashMap<>();
    private long next = 1;

    VehicleGhosts(VehicleModule module) {
        this.module = module;
    }

    long spawn(CustomItem item, Location at, boolean loaded) {
        if (item == null || !item.isVehicle() || at.getWorld() == null) return 0;
        World w = at.getWorld();
        if (!w.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return 0;   // never loads a chunk
        VehicleSpec s = item.vehicle();
        long id = next++;
        float yaw = VehiclePhysics.wrap(at.getYaw());
        Location base = new Location(w, at.getX(), at.getY(), at.getZ(), (float) (yaw + module.yawOffset()), 0);
        ItemDisplay body = display(base, s, item.create(1), new Transformation(new Vector3f(), new Quaternionf(),
                new Vector3f(s.bodyScale(), s.bodyScale(), s.bodyScale()), new Quaternionf()));
        ItemDisplay load = null;
        if (loaded && s.cargo() != null && !s.cargo().stages().isEmpty()) {
            load = display(base, s, VehicleModule.model(s.cargo().stages().getLast()), part(s.cargo().at()));
        }
        Ghost g = new Ghost(id, w, s, body, load);
        g.x = at.getX();
        g.y = at.getY();
        g.z = at.getZ();
        g.yaw = yaw;
        for (VehicleSpec.Wheel wh : s.wheels()) g.wheels.add(display(base, s, VehicleModule.model(s.wheelModel()), wheel(s, wh, 0)));
        ghosts.put(id, g);
        return id;
    }

    private ItemDisplay display(Location at, VehicleSpec s, ItemStack shown, Transformation t) {
        return at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(shown);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTransformation(t);
            d.setTeleportDuration(module.smoothing());
            d.setInterpolationDuration(module.smoothing());
            DisplayView.apply(d, module.viewRange(), new float[]{(float) (Math.hypot(s.length(), s.width()) + 1), (float) (s.height() + 1)},
                    module.culling());
            d.getPersistentDataContainer().set(GHOST, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private static Vector3f local(VehicleSpec.Vec p) {
        return new Vector3f((float) -p.right(), (float) p.up(), (float) p.forward());
    }

    private static Transformation part(VehicleSpec.Vec at) {
        return new Transformation(local(at), new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf());
    }

    private static Transformation wheel(VehicleSpec s, VehicleSpec.Wheel w, double roll) {
        Quaternionf spin = s.floats() ? new Quaternionf().rotateZ((float) roll) : new Quaternionf().rotateX((float) roll);
        return new Transformation(local(w.at()), new Quaternionf(), new Vector3f(1, 1, 1), spin);
    }

    /**
     * Moves a ghost to (x, y, z) facing yaw, gliding there over `ticks`; its wheels turn by the way gone. false = no such
     * ghost (or its entities went with an unloaded chunk: it is removed).
     */
    boolean move(long id, double x, double y, double z, float yaw, int ticks) {
        Ghost g = ghosts.get(id);
        if (g == null) return false;
        if (!g.valid() || !g.world.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) {
            remove(id);
            return false;
        }
        double way = Math.hypot(x - g.x, z - g.z);
        if (way > 64) ticks = 0;   // a jump (a long gap between looks): no glide across the map
        g.x = x;
        g.y = y;
        g.z = z;
        g.yaw = VehiclePhysics.wrap(yaw);
        int glide = Math.clamp(ticks, 0, 59);
        Location to = new Location(g.world, x, y, z, (float) (g.yaw + module.yawOffset()), 0);
        teleport(g.body, to, glide);
        if (g.load != null) teleport(g.load, to, glide);
        double radius = Math.max(0.1, g.spec.wheelRadius());
        g.roll = (g.roll + way / radius) % (Math.PI * 4);   // a quaternion repeats every 4 pi: the glide never jumps
        for (int i = 0; i < g.wheels.size(); i++) {
            ItemDisplay d = g.wheels.get(i);
            teleport(d, to, glide);
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(Math.max(1, glide));
            d.setTransformation(wheel(g.spec, g.spec.wheels().get(i), g.roll));
        }
        if (g.carrier != null && g.carrier.isValid()) {
            Location seat = seat(g, 0);
            g.carrier.setTeleportDuration(glide);
            g.carrier.teleport(seat, TeleportFlag.EntityState.RETAIN_PASSENGERS);
            if (g.chair != null && g.chair.isValid()) {
                g.chair.setRotation(seat.getYaw(), 0);
                g.chair.setBodyYaw(seat.getYaw());
            }
        }
        return true;
    }

    private static void teleport(Entity e, Location to, int glide) {
        if (e instanceof ItemDisplay d) d.setTeleportDuration(glide);
        e.teleport(to);
    }

    /** Where a seat of a ghost is now (its world place, facing the ghost's way), or null. */
    Location seat(long id, int seat) {
        Ghost g = ghosts.get(id);
        return g == null ? null : seat(g, seat);
    }

    private static Location seat(Ghost g, int seat) {
        List<VehicleSpec.Vec> seats = g.spec.seats();
        VehicleSpec.Vec at = seats.isEmpty() ? new VehicleSpec.Vec(0, 0.5, 0) : seats.get(Math.clamp(seat, 0, seats.size() - 1));
        double[] c = VehiclePhysics.world(g.x, g.y, g.z, g.yaw, at);
        return new Location(g.world, c[0], c[1], c[2], g.yaw, 0);
    }

    /** Sits a guest (never a player) at the ghost's wheel; false when it is gone or the guest cannot sit. */
    boolean seat(long id, Entity guest) {
        Ghost g = ghosts.get(id);
        if (g == null || guest == null || !guest.isValid() || guest instanceof org.bukkit.entity.Player) return false;
        unseat(g);
        Location at = seat(g, 0);
        g.carrier = g.world.spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setTeleportDuration(module.smoothing());
            d.getPersistentDataContainer().set(GHOST, PersistentDataType.BYTE, (byte) 1);
        });
        g.chair = g.world.spawn(at, ArmorStand.class, a -> {
            a.setPersistent(false);
            a.setMarker(true);
            a.setInvisible(true);
            a.setGravity(false);
            a.setInvulnerable(true);
            a.setSilent(true);
            a.setBasePlate(false);
            a.setRotation(at.getYaw(), 0);
            a.setBodyYaw(at.getYaw());
            a.getPersistentDataContainer().set(GHOST, PersistentDataType.BYTE, (byte) 1);
        });
        if (guest.isInsideVehicle()) guest.leaveVehicle();
        guest.teleport(at);
        if (!g.carrier.addPassenger(g.chair) || !g.chair.addPassenger(guest)) {
            unseat(g);
            return false;
        }
        return true;
    }

    /** Takes the guest off the ghost's wheel (it stays where it is); the seat goes. */
    void unseat(long id) {
        Ghost g = ghosts.get(id);
        if (g != null) unseat(g);
    }

    private static void unseat(Ghost g) {
        if (g.chair != null) {
            g.chair.eject();
            g.chair.remove();
        }
        if (g.carrier != null) {
            g.carrier.eject();
            g.carrier.remove();
        }
        g.chair = null;
        g.carrier = null;
    }

    boolean alive(long id) {
        Ghost g = ghosts.get(id);
        return g != null && g.valid();
    }

    /** Takes a ghost away (a guest at its wheel is let off where it is, not removed: it is the caller's). */
    void remove(long id) {
        Ghost g = ghosts.remove(id);
        if (g == null) return;
        unseat(g);
        for (Entity e : g.parts()) if (e.isValid()) e.remove();
    }

    void removeAll() {
        for (long id : List.copyOf(ghosts.keySet())) remove(id);
    }
}
