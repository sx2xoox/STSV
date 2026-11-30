package dev.stsv.core.cosmetic;

import dev.stsv.core.content.CustomItem;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Pets (cosmetic slot PET): an item display with the pet's model (feet on model y 0, so the display
 * stands half a block above the ground) that trots after its owner. Unlike the worn models it is meant
 * to follow, not to be attached: each tick it moves part of the way to a spot behind the owner's right
 * side, turns the way it walks (or the owner's way when standing), hops while walking, and floating
 * pets hover and bob. Far behind (a teleport) or another world: it appears at the spot. A pet with a
 * particle (cosmetic.particle) lets one go every half second.
 * <p>
 * Walking pets stand on the ground under them (a ray down at their spot, stepping up and dropping smoothly) and take
 * the owner's left or straight behind when the right side is in a wall. While the owner rides, glides, swims or is
 * high above any ground the pet shrinks away (parked) and pops back in beside them afterwards.
 */
final class CosmeticPets {

    /** Behind the owner's right: blocks to the right, behind. */
    static final double SIDE = 0.85, BEHIND = 0.75;
    /** Share of the way to the spot each tick; distance to give up following and appear there. */
    static final double FOLLOW = 0.16, SNAP = 10;
    /** Highest step up and deepest drop (blocks) a walking pet takes to its owner's level; rise and fall per tick. */
    static final double STEP_UP = 1.25, DROP = 3.5, RISE = 0.3, FALL = 0.45;
    /** A height change this big is not walked: the pet just appears there. */
    static final double SNAP_Y = 2.5;
    /** Ticks in a row the owner must be away (riding, gliding, swimming, no ground) to park, and back to return. */
    static final int PARK_AFTER = 2, RETURN_AFTER = 6;
    /** Ticks the pet takes to shrink away or grow back. */
    private static final int POP = 5;

    private static final class Pet {
        final ItemDisplay display;
        final CustomItem item;
        /** its whole set is worn: the pet shows its awakened model (cosmetic.awakened) */
        boolean awake;
        Vector pos;
        float yaw;
        long t;
        /** shrunk away while the owner rides, glides or swims */
        boolean parked;
        /** the owner was away last tick (riding, gliding, swimming, no ground), and for how many ticks in a row (or back) */
        boolean away;
        int streak;
        /** ticks until a pet that came back grows to full size (-1: nothing pending) */
        int grow = -1;
        /** the owner's position last tick (their speed) */
        Vector ownerLast;

        Pet(ItemDisplay display, CustomItem item, Vector pos, float yaw) {
            this.display = display;
            this.item = item;
            this.pos = pos;
            this.yaw = yaw;
        }
    }

    private final Plugin plugin;
    private final NamespacedKey tag;
    private final Map<UUID, Pet> pets = new HashMap<>();
    private long ticks;
    /** Display#setViewRange of pets: not drawn beyond cosmetics.lod.far (CosmeticLod) */
    private float viewRange = 1f;

    /** The view range of pets from now on, and of those out now. */
    void viewRange(float range) {
        viewRange = range;
        pets.values().forEach(x -> x.display.setViewRange(range));
    }

    /** The display of the player's pet, or null. */
    ItemDisplay display(Player p) {
        Pet cur = pets.get(p.getUniqueId());
        return cur == null || !cur.display.isValid() ? null : cur.display;
    }

    /** null: no packet rewriting (no light models for far viewers) */
    private final CosmeticPackets packets;

    CosmeticPets(Plugin plugin, NamespacedKey tag, CosmeticPackets packets) {
        this.plugin = plugin;
        this.tag = tag;
        this.packets = packets;
    }

    /** Removes a pet's display (and forgets it in the packet layer). */
    private void drop(Pet pet) {
        if (packets != null) packets.pet(pet.display.getEntityId(), -1);
        pet.display.remove();
    }

    /** The spot a pet heads for: behind the owner's right, at their feet. */
    static Vector spot(Location owner) {
        return spots(owner).getFirst();
    }

    /**
     * Where a pet may stand, best first: behind the owner's right, behind their left, straight behind, at their feet
     * (all at the owner's height; walking pets are then put on the ground).
     */
    static List<Vector> spots(Location owner) {
        double yaw = Math.toRadians(owner.getYaw());
        // Minecraft yaw: 0 = south (+z); the right of someone facing (fx, fz) is (-fz, fx)
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double rx = -fz, rz = fx;
        double x = owner.getX(), y = owner.getY(), z = owner.getZ();
        return List.of(
                new Vector(x + rx * SIDE - fx * BEHIND, y, z + rz * SIDE - fz * BEHIND),
                new Vector(x - rx * SIDE - fx * BEHIND, y, z - rz * SIDE - fz * BEHIND),
                new Vector(x - fx * (BEHIND + 0.3), y, z - fz * (BEHIND + 0.3)),
                new Vector(x, y, z));
    }

    /** Ground this far from the owner's feet is walkable for their pet (a step up, or a drop it can follow). */
    static boolean standable(double ownerY, double groundY) {
        double d = groundY - ownerY;
        return d <= STEP_UP && d >= -DROP;
    }

    /** The pet's height next tick, standing at y over ground at groundY: steps up and drops a little each tick. */
    static double settle(double y, double groundY) {
        double d = groundY - y;
        if (Math.abs(d) > SNAP_Y) return groundY;
        return d > 0 ? y + Math.min(d, RISE) : y - Math.min(-d, FALL);
    }

    /**
     * How far a pet moves toward its spot this tick: part of the way, plus the owner's own speed so it keeps up with
     * a sprinting or riding owner instead of trailing far behind and snapping back (the jitter beside fast mounts).
     */
    static double followStep(double dist, double ownerSpeed) {
        return Math.min(dist, dist * FOLLOW + ownerSpeed);
    }

    /** Whether the pet is parked after this tick; streak: ticks in a row the owner has been in the state `away`. */
    static boolean parked(boolean parked, boolean away, int streak) {
        return away ? parked || streak >= PARK_AFTER : parked && streak < RETURN_AFTER;
    }

    /** The ground (top of the first solid block) under x, z, looked for from `from` down to DROP + 1 below the owner, or NaN. */
    private static double groundAt(World w, double x, double fromY, double z, double ownerY) {
        Location start = new Location(w, x, fromY, z);
        if (!start.getBlock().isPassable()) return Double.NaN;   // in a wall
        double depth = fromY - (ownerY - DROP - 1);
        RayTraceResult hit = w.rayTraceBlocks(start, new Vector(0, -1, 0), depth, FluidCollisionMode.NEVER, true);
        return hit == null ? Double.NaN : hit.getHitPosition().getY();
    }

    /** Nothing solid between the owner's middle and a spot (a pet does not stand on the far side of a wall). */
    private static boolean clear(World w, Location owner, Vector spot) {
        Vector from = owner.toVector().add(new Vector(0, 0.6, 0));
        Vector dir = spot.clone().setY(spot.getY() + 0.6).subtract(from);
        double len = dir.length();
        if (len < 1e-3) return true;
        return w.rayTraceBlocks(from.toLocation(w), dir.multiply(1 / len), len, FluidCollisionMode.NEVER, true) == null;
    }

    /** The first free spot around the owner with walkable ground (its y on that ground), or null: none. */
    private static Vector groundSpot(World w, Location owner) {
        for (Vector s : spots(owner)) {
            if (!clear(w, owner, s)) continue;
            double g = groundAt(w, s.getX(), owner.getY() + STEP_UP + 0.2, s.getZ(), owner.getY());
            if (!Double.isNaN(g) && standable(owner.getY(), g)) return s.setY(g);
        }
        return null;
    }

    /** Shrinks the pet away (scale 0) or grows it back, over a few ticks. */
    private static void scale(ItemDisplay d, float s) {
        Transformation t = d.getTransformation();
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(POP);
        d.setTransformation(new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(s, s, s), t.getRightRotation()));
        d.setShadowStrength(s > 0 ? 0.6f : 0f);
    }

    /** The pet the player has out now (null: none). Spawns, swaps or removes. */
    void set(Player p, CustomItem pet) {
        set(p, pet, false);
    }

    /**
     * The pet the player has out now (null: none); awake: its whole set is worn, so it shows its awakened model if it
     * has one. Spawns, swaps or removes; the same pet waking up or settling down only changes its look.
     */
    void set(Player p, CustomItem pet, boolean awake) {
        Pet cur = pets.get(p.getUniqueId());
        if (cur != null && pet != null && cur.item.key().equals(pet.key()) && cur.display.isValid() && cur.display.getWorld() == p.getWorld()) {
            if (cur.awake != awake) {
                cur.awake = awake;
                cur.display.setItemStack(CosmeticAttachments.look(pet, awake));
            }
            return;
        }
        remove(p);
        if (pet == null) return;
        Vector at = spot(p.getLocation());
        float yaw = p.getLocation().getYaw();
        ItemDisplay d = p.getWorld().spawn(location(p.getWorld(), at, yaw, pet, 0), ItemDisplay.class, e -> {
            e.setVisibleByDefault(false);
            e.setPersistent(false);
            e.getPersistentDataContainer().set(tag, PersistentDataType.BYTE, (byte) 1);
            e.setItemStack(CosmeticAttachments.look(pet, awake));
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            e.setTeleportDuration(2);
            e.setShadowRadius(0.25f);
            e.setShadowStrength(0.6f);
            e.setViewRange(viewRange);
        });
        // the packet layer knows whose pet this is (the owner always sees the full model) before it is shown
        if (packets != null) packets.pet(d.getEntityId(), p.getEntityId());
        for (Player v : p.getWorld().getPlayers()) if (v == p || v.canSee(p)) v.showEntity(plugin, d);
        Pet made = new Pet(d, pet, at, yaw);
        made.awake = awake;
        pets.put(p.getUniqueId(), made);
    }

    void remove(Player p) {
        Pet cur = pets.remove(p.getUniqueId());
        if (cur != null) drop(cur);
    }

    void removeAll() {
        pets.values().forEach(this::drop);
        pets.clear();
    }

    private static boolean floating(CustomItem pet) {
        return pet.cosmetic() != null && pet.cosmetic().fx() != null && pet.cosmetic().fx().floating();
    }

    /** Where the display stands for a pet whose feet are at `feet`. */
    private static Location location(World w, Vector feet, float yaw, CustomItem pet, long t) {
        double y = feet.getY() + 0.5;
        if (floating(pet)) y += 0.9 + Math.sin(t * 0.12) * 0.08;
        return new Location(w, feet.getX(), y, feet.getZ(), yaw, 0);
    }

    void tick() {
        ticks++;
        boolean sweep = ticks % 5 == 0;
        for (Map.Entry<UUID, Pet> e : new ArrayList<>(pets.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            Pet pet = e.getValue();
            if (p == null || !pet.display.isValid()) {
                drop(pet);
                pets.remove(e.getKey());
                continue;
            }
            if (pet.display.getWorld() != p.getWorld()) {
                set(p, null);
                set(p, pet.item);
                continue;
            }
            pet.t++;
            Location owner = p.getLocation();
            World w = p.getWorld();
            boolean walks = !floating(pet.item);
            Vector ownerNow = owner.toVector();
            double ownerSpeed = pet.ownerLast == null ? 0 : Math.hypot(ownerNow.getX() - pet.ownerLast.getX(), ownerNow.getZ() - pet.ownerLast.getZ());
            pet.ownerLast = ownerNow;
            Vector target = walks ? groundSpot(w, owner) : spots(owner).stream().filter(x -> clear(w, owner, x)).findFirst().orElse(null);
            boolean away = p.isInsideVehicle() || p.isGliding() || p.isSwimming() || p.isRiptiding() || target == null;
            boolean was = pet.parked;
            pet.streak = away == pet.away ? pet.streak + 1 : 1;
            pet.away = away;
            pet.parked = parked(was, away, pet.streak);
            if (pet.parked) {
                if (!was) scale(pet.display, 0f);
                pet.grow = -1;
                continue;   // stays where it shrank, unseen, until the owner is back on their feet
            }
            if (target == null) target = pet.pos.clone();   // no ground yet, not parked yet: wait where it is
            if (was) {
                // back: appears at its spot (still shrunk, no glide across the map) and grows in a moment later
                pet.pos = target.clone();
                pet.yaw = owner.getYaw();
                pet.display.setTeleportDuration(0);
                pet.display.teleport(location(w, pet.pos, pet.yaw, pet.item, pet.t));
                pet.grow = 2;
                continue;
            }
            if (pet.grow > 0 && --pet.grow == 0) {
                pet.display.setTeleportDuration(2);
                scale(pet.display, 1f);
                pet.grow = -1;
            }
            Vector before = pet.pos.clone();
            if (pet.pos.distanceSquared(target) > SNAP * SNAP) pet.pos = target.clone();
            else {
                Vector flat = target.clone().subtract(pet.pos).setY(0);
                double dist = flat.length();
                if (dist > 1e-4) pet.pos.add(flat.multiply(followStep(dist, ownerSpeed) / dist));
                if (!walks) pet.pos.setY(pet.pos.getY() + (target.getY() - pet.pos.getY()) * FOLLOW * 2);
                else {
                    // the ground under where it now stands (stairs, slabs, a ledge between it and its spot)
                    double g = groundAt(w, pet.pos.getX(), Math.max(pet.pos.getY(), owner.getY()) + STEP_UP + 0.2, pet.pos.getZ(), owner.getY());
                    pet.pos.setY(settle(pet.pos.getY(), Double.isNaN(g) || !standable(owner.getY(), g) ? target.getY() : g));
                }
            }
            Vector step = pet.pos.clone().subtract(before);
            double moved = Math.hypot(step.getX(), step.getZ());
            if (moved > 0.02) pet.yaw = (float) Math.toDegrees(Math.atan2(-step.getX(), step.getZ()));
            else pet.yaw = turnToward(pet.yaw, owner.getYaw(), 6);
            Location at = location(p.getWorld(), pet.pos, pet.yaw, pet.item, pet.t);
            if (!floating(pet.item) && moved > 0.03) at.add(0, Math.abs(Math.sin(pet.t * 0.55)) * 0.12, 0);   // hop
            // a pet that has caught up stands still: no move sent until it walks, turns or bobs again
            if (moved(pet.display.getLocation(), at)) pet.display.teleport(at);
            // a pet with a particle (the legendary ones) lets one go every half second, for whoever sees the pet
            CustomItem.Fx fx = pet.item.cosmetic() == null ? null : pet.item.cosmetic().fx();
            if (fx != null && fx.particle() != null && pet.t % 10 == 0) {
                List<Player> viewers = new ArrayList<>();
                for (Player v : p.getWorld().getPlayers()) {
                    if (v.canSee(pet.display) && v.getLocation().distanceSquared(at) < 48 * 48) viewers.add(v);
                }
                CosmeticEffects.play(viewers, at.clone().add(0, 0.4, 0), fx, pet.t, false);
            }
            if (sweep) {
                for (Player v : p.getWorld().getPlayers()) {
                    boolean want = v == p || v.canSee(p);
                    if (want != v.canSee(pet.display)) {
                        if (want) v.showEntity(plugin, pet.display);
                        else v.hideEntity(plugin, pet.display);
                    }
                }
            }
        }
    }

    /** Far enough apart (or turned enough) to be worth a move packet: 1/4096 block is the protocol's own step. */
    static boolean moved(Location now, Location to) {
        double dx = now.getX() - to.getX(), dy = now.getY() - to.getY(), dz = now.getZ() - to.getZ();
        if (dx * dx + dy * dy + dz * dz > 1e-8) return true;
        float d = Math.abs(now.getYaw() - to.getYaw()) % 360f;
        return Math.min(d, 360f - d) > 0.05f;
    }

    private static float turnToward(float from, float to, float maxStep) {
        float d = to - from;
        while (d >= 180) d -= 360;
        while (d < -180) d += 360;
        return from + Math.max(-maxStep, Math.min(maxStep, d));
    }

    /** A pet for the wardrobe mannequin (visible to nobody until shown). */
    ItemDisplay spawnPreview(Location mannequin, CustomItem pet) {
        Vector at = spot(mannequin);
        return mannequin.getWorld().spawn(location(mannequin.getWorld(), at, mannequin.getYaw(), pet, 0), ItemDisplay.class, e -> {
            e.setVisibleByDefault(false);
            e.setPersistent(false);
            e.getPersistentDataContainer().set(tag, PersistentDataType.BYTE, (byte) 1);
            e.setItemStack(pet.create(1));
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            e.setShadowRadius(0.25f);
        });
    }
}
