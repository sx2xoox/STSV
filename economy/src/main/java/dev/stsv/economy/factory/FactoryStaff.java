package dev.stsv.economy.factory;

import dev.stsv.core.util.Lang;
import dev.stsv.economy.hwatu.hall.HallLayout;
import dev.stsv.economy.staff.StaffModule;
import dev.stsv.economy.staff.Worker;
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
    record Post(String role, int line, double x, double z, double lookX, double lookZ, Material hand) {}

    /** A line's four places: by ①, beside ②, beside ③, behind ④. */
    static List<Post> posts(int line) {
        double lx = FactoryLayout.LINE_X[line - 1];
        return List.of(
                new Post("process", line, lx - 1.9, FactoryLayout.PROCESS_Z + 0.5, lx + 0.5, FactoryLayout.PROCESS_Z + 0.5, Material.AIR),
                new Post("pack", line, lx - 2.6, FactoryLayout.PACK_Z + 0.5, lx + 0.5, FactoryLayout.PACK_Z + 0.5, Material.PAPER),
                new Post("input", line, lx + 0.5, FactoryLayout.INPUT_Z - 1.7, lx + 0.5, FactoryLayout.INPUT_Z + 0.5, Material.BUNDLE),
                new Post("load", line, lx + 0.5, FactoryLayout.PALLET_Z + 3.4, lx + 0.5, FactoryLayout.PALLET_Z + 0.5, Material.WRITABLE_BOOK));
    }

    /** The places of a stage's lines, the lines taken in turn (② of each first, then ③, ① and ④). */
    static List<Post> posts(Company c) {
        List<Post> out = new ArrayList<>();
        int lines = FactoryLayout.lines(c.stage);
        for (int k = 0; k < 4; k++) for (int line = 1; line <= lines; line++) out.add(posts(line).get(k));
        return out;
    }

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
            List<Worker> crew = want(c);
            String sig = sig(crew) + "@" + c.stage + spots(c);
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
        List<Post> posts = posts(c);
        for (int i = 0; i < now.size() && i < posts.size(); i++) {
            Mannequin w = now.get(i);
            if (!w.isValid()) continue;
            if (role.equals("ship")) {
                w.swingMainHand();
                if (i == now.size() - 1) w.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, w.getLocation().add(0, 2.1, 0), 6, 0.3, 0.2, 0.3);
            } else if (posts.get(i).role().equals(role) && posts.get(i).line() == 1) w.swingMainHand();
        }
    }

    /** Who should stand at this company's line now (none: no staff, no one near, not loaded). */
    private List<Worker> want(Company c) {
        if (c.site == null || !m.staffed(c) || m.isBuilding(c) || !m.standing(c)) return List.of();
        World w = Bukkit.getWorld(c.site.world());
        if (w == null) return List.of();
        double[] mid = c.site.at(FactoryLayout.LINE_X[1], 0, (FactoryLayout.INPUT_Z + FactoryLayout.PALLET_Z) / 2.0);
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
        List<Worker> crew = m.eco().staff().shift(c.boss);
        int places = posts(c).size();
        return crew.size() > places ? crew.subList(0, places) : crew;
    }

    private static String sig(List<Worker> crew) {
        StringBuilder b = new StringBuilder();
        for (Worker d : crew) b.append(d.id()).append(',');
        return b.toString();
    }

    private void spawn(Company c, List<Worker> crew, String sig) {
        World w = Bukkit.getWorld(c.site.world());
        List<Mannequin> out = new ArrayList<>();
        List<Post> posts = posts(c);
        for (int i = 0; i < crew.size(); i++) {
            Worker d = crew.get(i);
            Post post = posts.get(i);
            double[] at = c.site.at(post.x(), 0, post.z()), look = c.site.at(post.lookX(), 0, post.lookZ());
            float yaw = (float) Math.toDegrees(Math.atan2(-(look[0] - at[0]), look[2] - at[2]));   // facing their station
            double[] spot = spot(c, d.id());
            if (spot != null) {
                // the boss put them here (lot space, its own yaw)
                at = c.site.at(spot[0], 0, spot[1]);
                yaw = c.site.yaw((float) spot[2]);
            }
            Location l = new Location(w, at[0], at[1], at[2], yaw, 0);
            String label = "<white>" + d.name() + " <gray>· " + (post.line() > 1 ? post.line() + "번 " : "") + Lang.raw(switch (post.role()) {
                case "input" -> "factory.staff-input";
                case "process" -> "factory.staff-process";
                case "pack" -> "factory.staff-pack";
                default -> "factory.staff-load";
            });
            Mannequin mq = StaffModule.mannequin(l, m.eco().staff().skinOf(d), label, m.eco().getLogger());
            mq.getPersistentDataContainer().set(STAFF_KEY, org.bukkit.persistence.PersistentDataType.STRING, c.owner + ";" + d.id() + ";" + d.name());
            if (post.hand() != Material.AIR) mq.getEquipment().setItem(EquipmentSlot.HAND, new ItemStack(post.hand()));
            out.add(mq);
        }
        shown.put(c.owner, out);
        who.put(c.owner, sig);
        Location hi = out.isEmpty() ? null : out.getFirst().getLocation();
        if (hi != null) hi.getWorld().playSound(hi, Sound.BLOCK_IRON_DOOR_OPEN, 0.3f, 1.4f);
    }

    /** A worker's mannequin: "company key;worker id;name" (FactoryModule: click it to move them). */
    static final org.bukkit.NamespacedKey STAFF_KEY = new org.bukkit.NamespacedKey("economy", "factory_staff");

    /** Company more "spot.<worker id>" = "x;z;yaw" in lot space: where the boss put this worker, or null (their post). */
    static double[] spot(Company c, long worker) {
        String v = c.more.get("spot." + worker);
        if (v == null) return null;
        String[] p = v.split(";");
        if (p.length != 3) return null;
        try {
            double x = Double.parseDouble(p[0]), z = Double.parseDouble(p[1]);
            if (!inHall(x, z)) return null;
            return new double[]{x, z, Double.parseDouble(p[2])};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Inside the hall, off its walls (where a worker may be put). */
    static boolean inHall(double x, double z) {
        return x >= FactoryLayout.BX0 + 1 && x < FactoryLayout.BX1 && z >= FactoryLayout.BZ0 + 1 && z < FactoryLayout.BZ1;
    }

    private static String spots(Company c) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : new java.util.TreeMap<>(c.more).entrySet())
            if (e.getKey().startsWith("spot.")) b.append('|').append(e.getKey()).append('=').append(e.getValue());
        return b.toString();
    }

    /** A world point in the lot's space {right, forward} (block space, as Site.at takes it). */
    static double[] local(HallLayout.Site s, double wx, double wz) {
        double[] o = s.at(0, 0, 0), r = s.at(1, 0, 0), f = s.at(0, 0, 1);
        double dx = wx - o[0], dz = wz - o[2];
        return new double[]{dx * (r[0] - o[0]) + dz * (r[2] - o[2]), dx * (f[0] - o[0]) + dz * (f[2] - o[2])};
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
