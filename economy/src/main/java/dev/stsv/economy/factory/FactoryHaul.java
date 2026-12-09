package dev.stsv.economy.factory;

import dev.stsv.economy.hwatu.hall.HallLayout;
import dev.stsv.economy.staff.StaffModule;
import dev.stsv.economy.staff.Worker;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The 직원 on the forklift (README "회사 · 공장"): a pallet they finish at ④ is driven over to the 적재 임시 보관, and
 * whenever the forklift is free they take what waits there (up to {@link #FORKS} at a time) out through the back door to
 * the 출하장, the pallets stacked on the forks. Seen only while someone is near (FactoryYard's distance); with nobody
 * near the same work is done without the drive (a load every {@link #UNSEEN_SECONDS} s). The pallets stay in the
 * company's 적재 임시 보관 until they are set down at the 출하장, so a restart never loses one. The boss's own forklift
 * comes first: while someone drives it the 직원 wait, and getting on it ends their drive at once.
 */
final class FactoryHaul {

    /** pallets on the forks at once (the boss's forklift too) */
    static final int FORKS = 3;
    /** how far the forklift goes in a second, and turns (degrees) */
    static final double SPEED = 3.6, TURN = 200;
    /** with nobody near: one load from the 적재 임시 보관 to the 출하장 this often */
    static final int UNSEEN_SECONDS = 30;
    /** after a drive, the 직원 wait this long before the next */
    static final int REST_SECONDS = 3;

    /** A point of the drive (lot space): backing up to it; lifting or setting down the pallets there. */
    record Leg(double x, double z, boolean back, boolean pick, boolean drop) {
        static Leg go(double x, double z) {
            return new Leg(x, z, false, false, false);
        }

        static Leg back(double x, double z) {
            return new Leg(x, z, true, false, false);
        }
    }

    /** A pallet finished at a line's ④, waiting there to be driven to the 적재 임시 보관. */
    private static final class Waiting {
        final int line;
        final String id;
        Display shown;

        Waiting(int line, String id) {
            this.line = line;
            this.id = id;
        }
    }

    private final class Trip {
        final Company c;
        final List<Leg> legs;
        /** the pallets this drive is about (still counted in the 적재 임시 보관 until set down) */
        final List<String> ids;
        /** to the 적재 임시 보관 (from a line's ④), else out of it to the 출하장 */
        final boolean in;
        final Waiting from;
        long vehicle;
        Mannequin driver;
        long worker = -1;
        int next;
        double x, y, z;
        float yaw;
        int pause;
        boolean onForks, done;
        final List<Display> load = new ArrayList<>();

        Trip(Company c, List<Leg> legs, List<String> ids, boolean in, Waiting from) {
            this.c = c;
            this.legs = legs;
            this.ids = ids;
            this.in = in;
            this.from = from;
        }
    }

    private final FactoryModule m;
    private final Map<UUID, Trip> trips = new HashMap<>();
    private final Map<UUID, Deque<Waiting>> waiting = new HashMap<>();
    private final Map<UUID, Integer> rest = new HashMap<>();

    FactoryHaul(FactoryModule m) {
        this.m = m;
    }

    // ------------------------------------------------------------------------------------------ what the rest asks

    /** Are the 직원 driving this company's forklift now? */
    boolean busy(Company c) {
        return trips.containsKey(c.owner);
    }

    /** The worker at the wheel now (their place at the line stands empty meanwhile), or -1. */
    long driver(Company c) {
        Trip t = trips.get(c.owner);
        return t == null ? -1 : t.worker;
    }

    /**
     * Pallets of the 적재 임시 보관 that are not there to see or take: waiting at a ④ or on the 직원's forks (by id).
     * The 적재 임시 보관 shows and gives out only the rest.
     */
    Map<String, Integer> away(Company c) {
        Map<String, Integer> out = new HashMap<>();
        Deque<Waiting> q = waiting.get(c.owner);
        if (q != null) for (Waiting w : q) out.merge(w.id, 1, Integer::sum);
        Trip t = trips.get(c.owner);
        if (t != null && (t.in || t.onForks)) for (String id : t.ids) out.merge(id, 1, Integer::sum);
        return out;
    }

    /** A 직원 put a finished pallet of this line into the 적재 임시 보관 (already counted there): drive it over, if seen. */
    void finished(Company c, int line, String id) {
        World w = world(c);
        if (w == null || !m.yardNear(c, w)) return;
        Waiting x = new Waiting(line, id);
        HallLayout.Point pt = FactoryLayout.palletPoint(line);
        x.shown = m.forkDisplays(w, loc(w, c, pt.x(), pt.z(), c.site.yaw(0)), List.of(FactoryHaul.model(id)), false).getFirst();
        Deque<Waiting> q = waiting.computeIfAbsent(c.owner, k -> new ArrayDeque<>());
        q.add(x);
        while (q.size() > 3) drop(q.removeFirst());   // more than the forklift keeps up with: the oldest is just there
        m.yardRefresh(c);
    }

    /**
     * The boss gets on the forklift: the 직원 stop where they are (what they carried is set down where it belongs).
     * Where their forklift stood (x, y, z, yaw), or null when they were not driving.
     */
    double[] yield(Company c) {
        Trip t = trips.get(c.owner);
        double[] at = t == null ? null : new double[]{t.x, t.y, t.z, t.yaw};
        if (t != null) finish(t, true);
        Deque<Waiting> q = waiting.remove(c.owner);
        if (q != null) q.forEach(FactoryHaul::drop);
        m.yardRefresh(c);
        return at;
    }

    void reset(UUID owner) {
        Trip t = trips.get(owner);
        if (t != null) finish(t, true);
        Deque<Waiting> q = waiting.remove(owner);
        if (q != null) q.forEach(FactoryHaul::drop);
    }

    void clearAll() {
        for (UUID u : new ArrayList<>(trips.keySet())) reset(u);
        for (UUID u : new ArrayList<>(waiting.keySet())) reset(u);
    }

    // ------------------------------------------------------------------------------------------ once a second

    void second(Iterable<Company> companies) {
        for (Company c : companies) {
            World w = world(c);
            boolean able = w != null && m.staffed(c) && m.standing(c) && !m.isBuilding(c) && m.runningNow(c) && !m.carriedNow(c);
            if (!able) {
                if (busy(c) || waiting.containsKey(c.owner)) reset(c.owner);
                continue;
            }
            boolean seen = m.yardNear(c, w) && m.vehicles() != null;
            if (!seen) {
                if (busy(c) || waiting.containsKey(c.owner)) reset(c.owner);
                // nobody near: a load out to the 출하장 now and then, not driven
                int t = rest.merge(c.owner, 1, Integer::sum);
                if (t < UNSEEN_SECONDS || c.hold.isEmpty()) continue;
                rest.put(c.owner, 0);
                List<String> ids = free(c, FORKS);
                if (!ids.isEmpty()) toRack(c, ids);
                continue;
            }
            if (busy(c)) continue;
            int t = rest.merge(c.owner, 1, Integer::sum);
            if (t < REST_SECONDS) continue;
            Deque<Waiting> q = waiting.get(c.owner);
            if (q != null && !q.isEmpty()) {
                Waiting x = q.removeFirst();
                if (q.isEmpty()) waiting.remove(c.owner);
                start(c, w, inLegs(x.line), new ArrayList<>(List.of(x.id)), true, x);
                continue;
            }
            List<String> ids = free(c, FORKS);
            if (!ids.isEmpty()) start(c, w, outLegs(), ids, false, null);
        }
    }

    /** Up to n pallets of the 적재 임시 보관 nobody is moving (ids, one an entry). */
    List<String> free(Company c, int n) {
        Map<String, Integer> away = away(c);
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : c.hold.entrySet()) {
            int left = e.getValue() - away.getOrDefault(e.getKey(), 0);
            for (int i = 0; i < left && out.size() < n; i++) out.add(e.getKey());
        }
        return out;
    }

    private void toRack(Company c, List<String> ids) {
        for (String id : ids) {
            Integer n = c.hold.get(id);
            if (n == null) continue;
            if (n <= 1) c.hold.remove(id);
            else c.hold.put(id, n - 1);
            c.work.rack.merge(id, 1, Integer::sum);
        }
        m.changed(c);
        m.yardRefresh(c);
    }

    // ------------------------------------------------------------------------------------------ the drive

    /** The bay, the lane behind the lines, the 적재 임시 보관's front, the back door's way, the 출하장 (lot x, z). */
    static final double BAY_X = (FactoryLayout.FORK_X0 + FactoryLayout.FORK_X1 + 1) / 2.0,
            AISLE_Z = (FactoryLayout.AISLE_Z0 + FactoryLayout.AISLE_Z1 + 1) / 2.0,
            HOLD_X = 29.5,   // the walk between the 적재 임시 보관's middle rows
            HOLD_FRONT = FactoryLayout.HOLD_Z1 + 2.2,
            DOOR_X = (FactoryLayout.BACK_X0 + FactoryLayout.BACK_X1 + 1) / 2.0,
            LANE_Z = (FactoryLayout.LANE_Z0 + FactoryLayout.LANE_Z1 + 1) / 2.0,
            ROAD_X = (FactoryLayout.ROAD_X0 + FactoryLayout.ROAD_X1 + 1) / 2.0,
            SHIP_Z = (FactoryLayout.SHIP_Z0 + FactoryLayout.SHIP_Z1 + 1) / 2.0 - 1,
            SHIP_X = FactoryLayout.LEFT_X1 - 0.6;

    /** From the bay to a line's ④, the pallet up, over to the 적재 임시 보관, down, back to the bay. */
    static List<Leg> inLegs(int line) {
        double lx = FactoryLayout.LINE_X[Math.clamp(line, 1, 3) - 1] + 0.5;
        double at = FactoryLayout.palletPoint(line).z() + 2.0;
        return List.of(Leg.go(lx, AISLE_Z), new Leg(lx, at, false, true, false), Leg.back(lx, AISLE_Z),
                Leg.go(HOLD_X, AISLE_Z), new Leg(HOLD_X, HOLD_FRONT, false, false, true), Leg.back(HOLD_X, AISLE_Z), Leg.go(BAY_X, AISLE_Z));
    }

    /** From the bay to the 적재 임시 보관, the pallets up, out the back door, down the lane to the 출하장, down, home. */
    static List<Leg> outLegs() {
        return List.of(Leg.go(HOLD_X, AISLE_Z), new Leg(HOLD_X, HOLD_FRONT, false, true, false), Leg.back(DOOR_X, AISLE_Z + 1),
                Leg.go(DOOR_X, LANE_Z), Leg.go(ROAD_X, LANE_Z), Leg.go(ROAD_X, SHIP_Z), new Leg(SHIP_X, SHIP_Z, false, false, true),
                Leg.back(ROAD_X, SHIP_Z), Leg.go(ROAD_X, LANE_Z), Leg.go(DOOR_X, LANE_Z), Leg.go(DOOR_X, AISLE_Z), Leg.go(BAY_X, AISLE_Z));
    }

    private void start(Company c, World w, List<Leg> legs, List<String> ids, boolean in, Waiting from) {
        var vm = m.vehicles();
        double[] bay = c.site.at(BAY_X, 0, AISLE_Z);
        double[] first = c.site.at(legs.getFirst().x(), 0, legs.getFirst().z());
        float yaw = heading(bay[0], bay[2], first[0], first[2]);
        long id = vm.spawnDriven("economy:factory_forklift", new Location(w, bay[0], bay[1], bay[2], yaw, 0), false, 0);
        if (id == 0) {
            if (from != null) drop(from);
            if (!in) toRack(c, ids);
            return;
        }
        Trip t = new Trip(c, legs, ids, in, from);
        t.vehicle = id;
        t.x = bay[0];
        t.y = bay[1];
        t.z = bay[2];
        t.yaw = yaw;
        // at the wheel: the line's ④ worker (whoever is on otherwise)
        Worker who = m.staffAt(c, in ? from.line : 1, "load");
        if (who == null) for (Worker x : m.staffCrew(c)) {
            who = x;
            break;
        }
        if (who != null) {
            Mannequin mq = StaffModule.mannequin(new Location(w, bay[0], bay[1], bay[2], yaw, 0), m.eco().staff().skinOf(who), "<white>" + who.name(),
                    m.eco().getLogger());
            // right-clicked: the boss takes over (FactoryModule.onForklift)
            mq.getPersistentDataContainer().set(FactoryModule.FORK_KEY, org.bukkit.persistence.PersistentDataType.STRING, c.owner.toString());
            if (vm.seatAtWheel(id, mq)) {
                t.driver = mq;
                t.worker = who.id();
            } else mq.remove();
        }
        trips.put(c.owner, t);
        rest.put(c.owner, 0);
        w.playSound(new Location(w, bay[0], bay[1], bay[2]), Sound.BLOCK_PISTON_EXTEND, 0.7f, 0.5f);
        m.yardRefresh(c);
    }

    /** Every 2 ticks. */
    void frame() {
        for (Trip t : new ArrayList<>(trips.values())) {
            var vm = m.vehicles();
            if (vm == null || !vm.temporaryAlive(t.vehicle)) {
                finish(t, true);
                continue;
            }
            step(t, 0.1);
            if (t.done) {
                finish(t, false);
                continue;
            }
            vm.placeTemporary(t.vehicle, t.x, t.y, t.z, t.yaw);
            Location front = fork(t);
            for (Display d : t.load) d.teleport(front);
        }
    }

    /** dt seconds of the drive: turn towards the next point (on the spot when far off), then go. */
    private void step(Trip t, double dt) {
        if (t.pause > 0) {
            t.pause--;
            return;
        }
        if (t.next >= t.legs.size()) {
            t.done = true;
            return;
        }
        Leg leg = t.legs.get(t.next);
        double[] to = t.c.site.at(leg.x(), 0, leg.z());
        double dx = to[0] - t.x, dz = to[2] - t.z, dist = Math.hypot(dx, dz);
        if (dist < 0.05) {
            arrive(t, leg);
            t.next++;
            return;
        }
        float want = heading(t.x, t.z, to[0], to[2]) + (leg.back() ? 180 : 0);
        float off = wrap(want - t.yaw);
        float turn = (float) (TURN * dt);
        if (Math.abs(off) > 2) t.yaw = wrap(t.yaw + Math.clamp(off, -turn, turn));
        if (Math.abs(off) > 40) return;   // turning on the spot first
        double go = Math.min(dist, SPEED * dt * (leg.back() ? 0.6 : 1));
        t.x += dx / dist * go;
        t.z += dz / dist * go;
        t.y = to[1];
    }

    private void arrive(Trip t, Leg leg) {
        World w = world(t.c);
        if (w == null) return;
        Location front = fork(t);
        if (leg.pick()) {
            if (t.from != null) drop(t.from);
            List<String> models = new ArrayList<>();
            for (String id : t.ids) models.add(model(id));
            t.load.addAll(m.forkDisplays(w, front, models, true));
            t.onForks = true;
            t.pause = 6;
            w.playSound(front, Sound.BLOCK_PISTON_EXTEND, 0.8f, 0.6f);
            w.playSound(front, Sound.BLOCK_CHAIN_PLACE, 0.8f, 0.8f);
            m.yardRefresh(t.c);
        } else if (leg.drop()) {
            setDown(t);
            t.pause = 6;
            w.playSound(front, Sound.BLOCK_PISTON_CONTRACT, 0.8f, 0.6f);
            w.playSound(front, Sound.BLOCK_WOOD_PLACE, 0.9f, 0.8f);
        }
    }

    /** The pallets on the forks are set down where they go: the 적재 임시 보관 (already counted there) or the 출하장. */
    private void setDown(Trip t) {
        t.load.forEach(Entity::remove);
        t.load.clear();
        if (!t.onForks) return;
        t.onForks = false;
        if (!t.in && m.companyLive(t.c)) toRack(t.c, t.ids);
        t.ids.clear();
        m.yardRefresh(t.c);
    }

    /** The drive ends: done, or cut short (now: what it was carrying goes where it was going). */
    private void finish(Trip t, boolean now) {
        trips.remove(t.c.owner);
        if (now && !t.in && !t.ids.isEmpty() && m.companyLive(t.c)) {
            t.onForks = true;
            setDown(t);
        }
        if (t.from != null) drop(t.from);
        t.load.forEach(Entity::remove);
        t.load.clear();
        if (t.driver != null && t.driver.isValid()) t.driver.remove();
        var vm = m.vehicles();
        if (vm != null && t.vehicle != 0) vm.removeTemporary(t.vehicle);
        rest.put(t.c.owner, 0);
        m.yardRefresh(t.c);
    }

    private static void drop(Waiting w) {
        if (w.shown != null && w.shown.isValid()) w.shown.remove();
        w.shown = null;
    }

    // ------------------------------------------------------------------------------------------ helpers

    private Location fork(Trip t) {
        double rad = Math.toRadians(t.yaw);
        return new Location(Bukkit.getWorld(t.c.site.world()), t.x - Math.sin(rad) * 1.6, t.y + 0.05, t.z + Math.cos(rad) * 1.6, t.yaw, 0);
    }

    private static World world(Company c) {
        return c.site == null ? null : Bukkit.getWorld(c.site.world());
    }

    private static Location loc(World w, Company c, double x, double z, float yaw) {
        double[] q = c.site.at(x, 0, z);
        return new Location(w, q[0], q[1], q[2], yaw, 0);
    }

    /** The yaw (Minecraft degrees) of going from one world point to another. */
    static float heading(double x0, double z0, double x1, double z1) {
        double dx = x1 - x0, dz = z1 - z0;
        if (dx * dx + dz * dz < 1e-9) return 0;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    static float wrap(float a) {
        a %= 360;
        if (a > 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }

    /** A pallet id's 3D model (one per job and size, whatever the quality). */
    static String model(String palletId) {
        FactorySpec.Pallet pl = FactorySpec.pallet(palletId);
        String id = pl == null ? palletId : FactorySpec.palletId(pl.job(), pl.size(), 1);
        return id.substring(id.indexOf(':') + 1, id.length() - 2);
    }
}
