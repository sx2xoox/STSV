package dev.stsv.economy.factory;

import dev.stsv.core.util.Lang;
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

    /**
     * 대기: where the workers the boss has not put at a place stand (two rows by the office's glass, facing the hall);
     * they do not work, a click picks them up like any other.
     */
    static final List<Post> WAITING = waiting();

    private static List<Post> waiting() {
        List<Post> out = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            double x = i % 2 == 0 ? 22.5 : 23.5, z = FactoryLayout.BZ0 + 1.5 + i / 2;
            out.add(new Post("wait", 0, x, z, x - 4, z, Material.AIR));
        }
        return List.copyOf(out);
    }

    private static final double NEAR = 48;

    private final FactoryModule m;
    /** a company's key: its workers now, the places they stand at, and what they show */
    private final Map<UUID, List<Mannequin>> shown = new HashMap<>();
    private final Map<UUID, List<Post>> at = new HashMap<>();
    private final Map<UUID, String> who = new HashMap<>();

    FactoryStaff(FactoryModule m) {
        this.m = m;
    }

    /** Company more "post.<worker id>" = "line:role": the place the boss put this worker at. */
    static String postKey(long worker) {
        return "post." + worker;
    }

    static String postValue(Post p) {
        return p.line() + ":" + p.role();
    }

    /**
     * Who works where: each place of the stage's lines (posts(c)) the boss put a worker at (EM 2026-12-09: by hand only,
     * nobody is placed by themselves). A place nobody fills is not in it.
     */
    Map<Post, Worker> crew(Company c) {
        Map<Post, Worker> out = new java.util.LinkedHashMap<>();
        if (m.eco().staff() == null || m.spec().stage(c.stage).awayHours() <= 0) return out;
        List<Post> posts = posts(c);
        for (Worker w : m.eco().staff().of(c.boss)) {
            String v = c.more.get(postKey(w.id()));
            if (v == null) continue;
            for (Post p : posts)
                if (postValue(p).equals(v) && !out.containsKey(p)) {
                    out.put(p, w);
                    break;
                }
        }
        return out;
    }

    /** Everyone shown: the crew at their places, the rest at 대기. */
    private Map<Post, Worker> everyone(Company c) {
        Map<Post, Worker> out = crew(c);
        java.util.Set<Long> placed = new java.util.HashSet<>();
        for (Worker w : out.values()) placed.add(w.id());
        int i = 0;
        for (Worker w : m.eco().staff().of(c.boss)) {
            if (placed.contains(w.id()) || i >= WAITING.size()) continue;
            out.put(WAITING.get(i++), w);
        }
        return out;
    }

    /** The 속도 · 꼼꼼함 · 행운 of the worker at this line's place of this role ("input" · "process" · "pack" · "load"), 0s if empty. */
    double[] stats(Company c, int line, String role) {
        for (Map.Entry<Post, Worker> e : crew(c).entrySet())
            if (e.getKey().line() == line && e.getKey().role().equals(role)) return e.getValue().stats();
        return new double[3];
    }

    /** The worker at that place, or null. */
    Worker at(Company c, int line, String role) {
        for (Map.Entry<Post, Worker> e : crew(c).entrySet())
            if (e.getKey().line() == line && e.getKey().role().equals(role)) return e.getValue();
        return null;
    }

    /** A place's name ("투입" · "가공" · "포장" · "적재"). */
    static String roleName(String role) {
        return Lang.raw(switch (role) {
            case "input" -> "factory.staff-input";
            case "process" -> "factory.staff-process";
            case "pack" -> "factory.staff-pack";
            default -> "factory.staff-load";
        });
    }

    /** A station's role as a place's: ① input, ② process, ③ pack, ④ load (null: no place there). */
    static String role(FactoryLayout.Role r) {
        return switch (r) {
            case INPUT -> "input";
            case PROCESS -> "process";
            case PACK -> "pack";
            case PALLET -> "load";
            default -> null;
        };
    }

    /** Once a second: each company's workers there when they should be, gone when not; idle ones work a little. */
    void tick(Iterable<Company> companies) {
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (Company c : companies) {
            seen.add(c.owner);
            Map<Post, Worker> crew = want(c);
            String sig = sig(crew) + "@" + c.stage;
            List<Mannequin> now = shown.get(c.owner);
            boolean ok = now != null && now.stream().allMatch(Mannequin::isValid) && sig.equals(who.get(c.owner));
            if (!ok) {
                clear(c.owner);
                if (!crew.isEmpty()) spawn(c, crew, sig);
                away(c);
            } else if (away(c)) {
                // someone got on or off the forklift
            } else if (ThreadLocalRandom.current().nextInt(4) == 0 && !now.isEmpty()) {
                Mannequin w = now.get(ThreadLocalRandom.current().nextInt(now.size()));
                w.swingMainHand();
            }
        }
        for (UUID u : new ArrayList<>(shown.keySet())) if (!seen.contains(u)) clear(u);
    }

    /** The worker driving the forklift is not at their place meanwhile (FactoryHaul); true when someone came or went. */
    private boolean away(Company c) {
        List<Mannequin> now = shown.get(c.owner);
        if (now == null) return false;
        java.util.Set<Long> driving = m.haul.drivers(c);
        List<Post> posts = at.get(c.owner);
        boolean changed = false;
        for (int i = 0; i < now.size(); i++) {
            Mannequin x = now.get(i);
            String tag = x.getPersistentDataContainer().get(STAFF_KEY, org.bukkit.persistence.PersistentDataType.STRING);
            String[] t = tag == null ? new String[0] : tag.split(";", 3);
            boolean gone = t.length >= 2 && driving.stream().anyMatch(d -> t[1].equals(Long.toString(d)));
            if (x.isInvisible() == gone) continue;
            x.setInvisible(gone);
            x.setCustomNameVisible(!gone);
            // what they hold goes with them (an invisible body still shows its tool in the air)
            Material hand = gone || posts == null || i >= posts.size() ? Material.AIR : posts.get(i).hand();
            x.getEquipment().setItem(EquipmentSlot.HAND, hand == Material.AIR ? null : new ItemStack(hand));
            changed = true;
        }
        return changed;
    }

    /** The station of this role did something (on this line): its worker swings (and a ship: everyone cheers a little). */
    void worked(Company c, String role) {
        worked(c, role, 1);
    }

    void worked(Company c, String role, int line) {
        List<Mannequin> now = shown.get(c.owner);
        List<Post> posts = at.get(c.owner);
        if (now == null || posts == null) return;
        for (int i = 0; i < now.size() && i < posts.size(); i++) {
            Mannequin w = now.get(i);
            if (!w.isValid()) continue;
            if (role.equals("ship")) {
                w.swingMainHand();
                if (i == now.size() - 1) w.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, w.getLocation().add(0, 2.1, 0), 6, 0.3, 0.2, 0.3);
            } else if (posts.get(i).role().equals(role) && posts.get(i).line() == line) w.swingMainHand();
        }
    }

    /** Who should stand at this company's line now (none: no staff, no one near, not loaded). */
    private Map<Post, Worker> want(Company c) {
        if (c.site == null || m.eco().staff() == null || m.spec().stage(c.stage).awayHours() <= 0 || m.eco().staff().of(c.boss).isEmpty()
                || m.isBuilding(c) || !m.standing(c)) return Map.of();
        World w = Bukkit.getWorld(c.site.world());
        if (w == null) return Map.of();
        double[] mid = c.site.at(FactoryLayout.LINE_X[1], 0, (FactoryLayout.INPUT_Z + FactoryLayout.PALLET_Z) / 2.0);
        if (!w.isChunkLoaded((int) Math.floor(mid[0]) >> 4, (int) Math.floor(mid[2]) >> 4)) return Map.of();
        boolean near = false;
        for (Player p : w.getPlayers()) {
            double dx = p.getX() - mid[0], dz = p.getZ() - mid[2];
            if (dx * dx + dz * dz < NEAR * NEAR) {
                near = true;
                break;
            }
        }
        if (!near) return Map.of();
        return everyone(c);
    }

    private static String sig(Map<Post, Worker> crew) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<Post, Worker> e : crew.entrySet()) b.append(e.getValue().id()).append('@').append(postValue(e.getKey())).append(',');
        return b.toString();
    }

    private void spawn(Company c, Map<Post, Worker> crew, String sig) {
        World w = Bukkit.getWorld(c.site.world());
        List<Mannequin> out = new ArrayList<>();
        List<Post> places = new ArrayList<>();
        for (Map.Entry<Post, Worker> e : crew.entrySet()) {
            Worker d = e.getValue();
            Post post = e.getKey();
            double[] at = c.site.at(post.x(), 0, post.z()), look = c.site.at(post.lookX(), 0, post.lookZ());
            float yaw = (float) Math.toDegrees(Math.atan2(-(look[0] - at[0]), look[2] - at[2]));   // facing their station
            Location l = new Location(w, at[0], at[1], at[2], yaw, 0);
            String label = post.line() == 0 ? "<white>" + d.name() + " <gray>· " + Lang.raw("factory.staff-wait") : "<white>" + d.name() + " <gray>· " + post.line() + "번 " + Lang.raw(switch (post.role()) {
                case "input" -> "factory.staff-input";
                case "process" -> "factory.staff-process";
                case "pack" -> "factory.staff-pack";
                default -> "factory.staff-load";
            });
            Mannequin mq = StaffModule.mannequin(l, m.eco().staff().skinOf(d), label, m.eco().getLogger());
            mq.getPersistentDataContainer().set(STAFF_KEY, org.bukkit.persistence.PersistentDataType.STRING, c.owner + ";" + d.id() + ";" + d.name());
            if (post.hand() != Material.AIR) mq.getEquipment().setItem(EquipmentSlot.HAND, new ItemStack(post.hand()));
            out.add(mq);
            places.add(post);
        }
        shown.put(c.owner, out);
        at.put(c.owner, places);
        who.put(c.owner, sig);
        Location hi = out.isEmpty() ? null : out.getFirst().getLocation();
        if (hi != null) hi.getWorld().playSound(hi, Sound.BLOCK_IRON_DOOR_OPEN, 0.3f, 1.4f);
    }

    /** A worker's mannequin: "company key;worker id;name" (FactoryModule: click it to move them). */
    static final org.bukkit.NamespacedKey STAFF_KEY = new org.bukkit.NamespacedKey("economy", "factory_staff");

    void clear(UUID key) {
        at.remove(key);
        List<Mannequin> l = shown.remove(key);
        who.remove(key);
        if (l != null) for (Mannequin x : l) if (x.isValid()) x.remove();
    }

    void clearAll() {
        for (UUID u : new ArrayList<>(shown.keySet())) clear(u);
    }
}
