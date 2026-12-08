package dev.stsv.economy.factory;

import dev.stsv.core.util.Lang;
import dev.stsv.economy.driver.Driver;
import dev.stsv.economy.driver.DriverScenes;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 공장 직원 seen at work (README "회사 · 공장" 3단계): the staff on shift stand at the line as mannequins of their faces,
 * one at a station (① 투입 · ② 가공 · ③ 포장 · ④ 적재), with what that station needs in hand, and they work: a swing when
 * their station does something, now and then by themselves. Only while someone is near and the chunk is loaded; never
 * saved (spawned again as needed).
 */
final class FactoryStaff {

    /**
     * Where each shift place stands (lot space, 0.5 = a block's middle), the point of the line they look at, what is in
     * hand: in front of their station, on the hall's side, facing it.
     */
    record Post(String role, double x, double z, double lookX, double lookZ, Material hand) {}

    static final List<Post> POSTS = List.of(
            new Post("input", FactoryLayout.INPUT_X + 2.7, FactoryLayout.LINE_Z + 0.5, FactoryLayout.INPUT_X + 0.5, FactoryLayout.LINE_Z + 0.5, Material.BUNDLE),
            new Post("process", FactoryLayout.PROCESS_X + 0.5, FactoryLayout.LINE_Z - 1.9, FactoryLayout.PROCESS_X + 0.5, FactoryLayout.LINE_Z, Material.AIR),
            new Post("pack", FactoryLayout.PACK_X + 0.5, FactoryLayout.LINE_Z - 2.6, FactoryLayout.PACK_X + 0.5, FactoryLayout.LINE_Z, Material.PAPER),
            new Post("load", FactoryLayout.PALLET_X - 2.4, FactoryLayout.LINE_Z + 0.5, FactoryLayout.PALLET_X + 0.5, FactoryLayout.LINE_Z + 0.5, Material.WRITABLE_BOOK));

    private static final double NEAR = 48;

    private final FactoryModule m;
    /** a company's key: its workers now, and the driver ids they show */
    private final Map<UUID, List<Mannequin>> shown = new HashMap<>();
    private final Map<UUID, String> who = new HashMap<>();

    FactoryStaff(FactoryModule m) {
        this.m = m;
    }

    /** Once a second: each company's workers there when they should be, gone when not; idle ones work a little. */
    void tick(Iterable<Company> companies) {
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (Company c : companies) {
            seen.add(c.owner);
            List<Driver> crew = want(c);
            String sig = sig(crew);
            List<Mannequin> now = shown.get(c.owner);
            boolean ok = now != null && now.stream().allMatch(Mannequin::isValid) && sig.equals(who.get(c.owner));
            if (!ok) {
                clear(c.owner);
                if (!crew.isEmpty()) spawn(c, crew, sig);
            } else if (ThreadLocalRandom.current().nextInt(4) == 0 && !now.isEmpty()) {
                Mannequin w = now.get(ThreadLocalRandom.current().nextInt(now.size()));
                w.swingMainHand();
            }
        }
        for (UUID u : new ArrayList<>(shown.keySet())) if (!seen.contains(u)) clear(u);
    }

    /** The station of this role did something: its worker swings (and a ship: everyone cheers a little). */
    void worked(Company c, String role) {
        List<Mannequin> now = shown.get(c.owner);
        if (now == null) return;
        for (int i = 0; i < now.size() && i < POSTS.size(); i++) {
            Mannequin w = now.get(i);
            if (!w.isValid()) continue;
            if (role.equals("ship")) {
                w.swingMainHand();
                if (i == now.size() - 1) w.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, w.getLocation().add(0, 2.1, 0), 6, 0.3, 0.2, 0.3);
            } else if (POSTS.get(i).role().equals(role)) w.swingMainHand();
        }
    }

    /** Who should stand at this company's line now (none: no staff, no one near, not loaded). */
    private List<Driver> want(Company c) {
        if (c.site == null || !m.staffed(c) || m.isBuilding(c)) return List.of();
        World w = Bukkit.getWorld(c.site.world());
        if (w == null) return List.of();
        double[] mid = c.site.at((FactoryLayout.PALLET_X + FactoryLayout.INPUT_X) / 2.0, 0, FactoryLayout.LINE_Z);
        if (!w.isChunkLoaded((int) Math.floor(mid[0]) >> 4, (int) Math.floor(mid[2]) >> 4)) return List.of();
        boolean near = false;
        for (Player p : w.getPlayers()) {
            double dx = p.getX() - mid[0], dz = p.getZ() - mid[2];
            if (dx * dx + dz * dz < NEAR * NEAR) {
                near = true;
                break;
            }
        }
        if (!near) return List.of();
        List<Driver> crew = m.eco().drivers().shift(c.boss);
        return crew.size() > POSTS.size() ? crew.subList(0, POSTS.size()) : crew;
    }

    private static String sig(List<Driver> crew) {
        StringBuilder b = new StringBuilder();
        for (Driver d : crew) b.append(d.id()).append(',');
        return b.toString();
    }

    private void spawn(Company c, List<Driver> crew, String sig) {
        World w = Bukkit.getWorld(c.site.world());
        List<Mannequin> out = new ArrayList<>();
        for (int i = 0; i < crew.size(); i++) {
            Driver d = crew.get(i);
            Post post = POSTS.get(i);
            double[] at = c.site.at(post.x(), 0, post.z()), look = c.site.at(post.lookX(), 0, post.lookZ());
            float yaw = (float) Math.toDegrees(Math.atan2(-(look[0] - at[0]), look[2] - at[2]));   // facing their station
            Location l = new Location(w, at[0], at[1], at[2], yaw, 0);
            String label = "<white>" + d.name() + " <gray>· " + Lang.raw(switch (post.role()) {
                case "input" -> "factory.staff-input";
                case "process" -> "factory.staff-process";
                case "pack" -> "factory.staff-pack";
                default -> "factory.staff-load";
            });
            Mannequin mq = DriverScenes.mannequin(l, d.skin(), label, m.eco().getLogger());
            if (post.hand() != Material.AIR) mq.getEquipment().setItem(EquipmentSlot.HAND, new ItemStack(post.hand()));
            out.add(mq);
        }
        shown.put(c.owner, out);
        who.put(c.owner, sig);
        Location hi = out.isEmpty() ? null : out.getFirst().getLocation();
        if (hi != null) hi.getWorld().playSound(hi, Sound.BLOCK_IRON_DOOR_OPEN, 0.3f, 1.4f);
    }

    void clear(UUID key) {
        List<Mannequin> l = shown.remove(key);
        who.remove(key);
        if (l != null) for (Mannequin x : l) if (x.isValid()) x.remove();
    }

    void clearAll() {
        for (UUID u : new ArrayList<>(shown.keySet())) clear(u);
    }
}
