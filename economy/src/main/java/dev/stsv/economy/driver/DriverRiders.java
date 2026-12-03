package dev.stsv.economy.driver;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.core.vehicle.VehicleModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.dock.Dock;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 동승 (README "직원"): the owner of a run (or someone they let use their vehicles, /탈것 권한) rides in a passenger seat of
 * the run's car while the driver drives (DriverScenes: the car that drives itself). Boarded at dispatch ("같이 타기": seated
 * as the car is made at the terminal), with /직원 동승 within a few blocks of it, or from the "타기" line that comes up when it
 * passes. The rider steers nothing (only seat 0 drives: the autopilot's); sneaking gets them off beside it. At the car park
 * they are let out; when the run ends early, they log out or die, they are off too. While someone rides, the scene stays
 * (they are near by definition) and a car stuck for good is moved with them (DriverScenes#carry).
 *
 * <p>The owner riding along most of a run (drivers.yml ride-along.share) is worth more 경력 for the driver (DriverRide). A
 * place remembered on the player while they ride puts them somewhere safe on their next login if the server stopped meanwhile.
 */
final class DriverRiders {

    /** How near the car a dispatched "같이 타기" rider must be when it is made (blocks), and how long it waits for them (ms). */
    static final double PICKUP = 32;
    private static final long PICKUP_WAIT = 120_000;

    private final DriverModule module;
    private final EcoPlugin eco;
    private final NamespacedKey placeKey;
    private final Map<UUID, Ride> rides = new HashMap<>();
    private final Map<UUID, long[]> pending = new HashMap<>();   // {run, until}
    private final Map<Long, Long> ridden = new HashMap<>();      // run -> ms its owner rode
    private final Map<String, Long> offered = new HashMap<>();   // "run:player" -> when
    private long ticks;

    private static final class Ride {
        final long run;
        long car, at, nextLine;
        int lastLine = -1;
        Location place;

        Ride(long run, long car, long at) {
            this.run = run;
            this.car = car;
            this.at = at;
        }
    }

    DriverRiders(DriverModule module, EcoPlugin eco) {
        this.module = module;
        this.eco = eco;
        this.placeKey = new NamespacedKey(eco, "driver_ride");
    }

    private VehicleModule vm() {
        return STSVPlugin.get().vehicles();
    }

    /** May this player ride along in this run's car: its owner, or someone the owner lets use their vehicles. */
    boolean mayRide(Player p, DriverRun r) {
        if (!DriverModule.allowed(p)) return false;   // 직원 is admin-only for now: no [타기] offers, no boarding
        if (r.owner().equals(p.getUniqueId())) return true;
        VehicleModule vm = vm();
        return vm != null && vm.allowedBy(r.owner(), p.getUniqueId());
    }

    boolean riding(UUID u) {
        return rides.containsKey(u);
    }

    /** The player riding along in this car of this run now, or null. */
    Player riderIn(long run, long car) {
        VehicleModule vm = vm();
        if (vm == null || car == 0) return null;
        for (Map.Entry<UUID, Ride> e : rides.entrySet()) {
            if (e.getValue().run != run) continue;
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null && vm.ridingDriven(p) == car) return p;
        }
        return null;
    }

    /** "같이 타기" at dispatch: seated in the run's car once it is made at the terminal (within two minutes). */
    void expect(Player p, long run) {
        pending.put(p.getUniqueId(), new long[]{run, System.currentTimeMillis() + PICKUP_WAIT});
        p.sendMessage(Lang.msg("driver.ride-wait"));
    }

    /** /직원 동승: the nearest car of a run they may ride in within board-range. */
    void board(Player p) {
        if (riding(p.getUniqueId())) {
            p.sendMessage(Lang.msg("driver.ride-already"));
            return;
        }
        VehicleModule vm = vm();
        DriverRide spec = module.ride();
        DriverRun best = null;
        long bestCar = 0;
        double bestD = Double.MAX_VALUE;
        boolean any = false;
        long now = System.currentTimeMillis();
        for (DriverRun r : module.openRuns()) {
            if (!mayRide(p, r)) continue;
            any = true;
            if (DriverPath.moment(r.started(), r.sell(), r.eta(), now).phase() == DriverPath.Phase.PARK) continue;
            long car = module.scenes().car(r.id());
            Location at = car == 0 || vm == null ? null : module.scenes().carAt(r.id());
            if (at == null || !at.getWorld().equals(p.getWorld())) continue;
            double d = at.distance(p.getLocation());
            if (d <= spec.boardRange() && d < bestD) {
                bestD = d;
                best = r;
                bestCar = car;
            }
        }
        if (best == null) {
            p.sendMessage(Lang.msg(any ? "driver.ride-far" : "driver.ride-none", "range", Math.round(spec.boardRange())));
            return;
        }
        if (!seat(p, best, bestCar)) p.sendMessage(Lang.msg("driver.ride-full"));
    }

    private boolean seat(Player p, DriverRun r, long car) {
        VehicleModule vm = vm();
        if (vm == null || p.isDead() || vm.seatRider(car, p) <= 0) return false;
        long now = System.currentTimeMillis();
        Ride ride = new Ride(r.id(), car, now);
        ride.nextLine = DriverRide.nextLine(now, module.ride().chatMinutes(), ThreadLocalRandom.current().nextDouble());
        ride.place = module.scenes().carAt(r.id());
        rides.put(p.getUniqueId(), ride);
        pending.remove(p.getUniqueId());
        remember(p, ride.place, r.terminal());
        Driver d = module.driverOf(r.driver());
        p.sendMessage(Lang.msg("driver.ride-on", "name", d == null ? "직원" : d.name()));
        p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_CLOSE, 0.5f, 1.4f);
        return true;
    }

    /** Every tick (after the scenes): the waiting riders sit down, the riders ride (or got off), the cars passing call. */
    void tick(long now) {
        ticks++;
        VehicleModule vm = vm();
        if (vm == null) return;
        if (!pending.isEmpty() && ticks % 5 == 0) {
            for (Map.Entry<UUID, long[]> e : List.copyOf(pending.entrySet())) {
                Player p = Bukkit.getPlayer(e.getKey());
                DriverRun r = module.run(e.getValue()[0]);
                if (p == null || r == null || now > e.getValue()[1]) {
                    pending.remove(e.getKey());
                    if (p != null && r != null) p.sendMessage(Lang.msg("driver.ride-missed"));
                    continue;
                }
                long car = module.scenes().car(r.id());
                Location at = car == 0 ? null : module.scenes().carAt(r.id());
                if (at == null || !at.getWorld().equals(p.getWorld()) || at.distance(p.getLocation()) > PICKUP) continue;
                seat(p, r, car);
            }
        }
        for (Map.Entry<UUID, Ride> e : List.copyOf(rides.entrySet())) {
            UUID u = e.getKey();
            Ride ride = e.getValue();
            Player p = Bukkit.getPlayer(u);
            DriverRun r = module.run(ride.run);
            long car = r == null ? 0 : module.scenes().car(r.id());
            boolean seated = p != null && car != 0 && car == ride.car && vm.ridingDriven(p) == car;
            if (r != null && r.owner().equals(u)) ridden.merge(ride.run, Math.max(0, now - ride.at), Long::sum);
            ride.at = now;
            if (!seated) {
                off(u, p, ride, r, "driver.ride-off");
                continue;
            }
            if (DriverPath.moment(r.started(), r.sell(), r.eta(), now).phase() == DriverPath.Phase.PARK) {
                letOut(p, ride, r, "driver.ride-parked");
                continue;
            }
            if (ticks % 100 == 0) {   // where the car is (the next login after a crash: near here, never inside it)
                Location at = module.scenes().carAt(r.id());
                if (at != null) {
                    ride.place = at;
                    remember(p, at, r.terminal());
                }
            }
            if (now >= ride.nextLine) {
                List<String> lines = module.ride().lines();
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                int i = DriverRide.pick(lines.size(), ride.lastLine, rnd.nextDouble());
                Driver d = module.driverOf(r.driver());
                if (i >= 0 && d != null) {
                    ride.lastLine = i;
                    p.sendMessage(Lang.msg("driver.ride-says", "name", d.name(), "line", lines.get(i)));
                }
                ride.nextLine = DriverRide.nextLine(now, module.ride().chatMinutes(), rnd.nextDouble());
            }
        }
        if (ticks % 20 == 0) offers(now);
    }

    /** A car passing near someone who may ride in it: a "타기" line once in a while (never at the car park). */
    private void offers(long now) {
        DriverRide spec = module.ride();
        offered.values().removeIf(t -> now - t > spec.offerAgainMillis());
        for (DriverRun r : module.openRuns()) {
            long car = module.scenes().car(r.id());
            if (car == 0 || vm().freeSeats(car).isEmpty()) continue;
            DriverPath.Phase ph = DriverPath.moment(r.started(), r.sell(), r.eta(), now).phase();
            if (ph == DriverPath.Phase.PARK || ph == DriverPath.Phase.DEPART) continue;
            Location at = module.scenes().carAt(r.id());
            if (at == null) continue;
            for (Player p : at.getWorld().getPlayers()) {
                if (p.getLocation().distance(at) > spec.offerRange() || p.isInsideVehicle() || riding(p.getUniqueId()) || !mayRide(p, r)) continue;
                String key = r.id() + ":" + p.getUniqueId();
                if (offered.containsKey(key)) continue;
                offered.put(key, now);
                Driver d = module.driverOf(r.driver());
                p.sendMessage(Lang.msg("driver.ride-offer", "name", d == null ? "직원" : d.name(), "range", Math.round(spec.boardRange())));
            }
        }
    }

    /** Let out by the run (the car park, the run over): beside the car, then made sure it is a safe spot. */
    private void letOut(Player p, Ride ride, DriverRun r, String why) {
        rides.remove(p.getUniqueId());
        VehicleModule vm = vm();
        if (vm != null && ride.car != 0) vm.unseatRider(ride.car, p);
        p.sendMessage(Lang.msg(why));
        settleSoon(p, ride.place, r == null ? null : r.terminal());
    }

    /** They are no longer in the car (sneaked off, died, the car went). */
    private void off(UUID u, Player p, Ride ride, DriverRun r, String why) {
        rides.remove(u);
        if (p == null) return;   // logged out: the place on them is looked at when they come back
        if (p.isDead()) {
            forget(p);
            return;
        }
        p.sendMessage(Lang.msg(why));
        settleSoon(p, ride.place, r == null ? null : r.terminal());
    }

    /** A run over (sold and parked, failed, ended by hand): whoever rides it gets off; nobody waits for it. */
    void finish(DriverRun r, boolean early) {
        pending.values().removeIf(v -> v[0] == r.id());
        for (Map.Entry<UUID, Ride> e : List.copyOf(rides.entrySet())) {
            if (e.getValue().run != r.id()) continue;
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) rides.remove(e.getKey());
            else letOut(p, e.getValue(), r, early ? "driver.ride-ended" : "driver.ride-parked");
        }
    }

    /** How long the owner rode a run (ms), forgotten with it. */
    long takeRidden(long run) {
        Long ms = ridden.remove(run);
        offered.keySet().removeIf(k -> k.startsWith(run + ":"));
        return ms == null ? 0 : ms;
    }

    /** Logging out mid-ride: the core puts them beside the car; the place stays on them for their next login. */
    void quit(Player p) {
        Ride ride = rides.remove(p.getUniqueId());
        pending.remove(p.getUniqueId());
        if (ride != null) {
            DriverRun r = module.run(ride.run);
            if (r != null && r.owner().equals(p.getUniqueId())) ridden.merge(ride.run, Math.max(0, System.currentTimeMillis() - ride.at), Long::sum);
        }
    }

    /** Back after a ride that was cut off (a stop, a crash): somewhere safe near where the car was, else the terminal. */
    void join(Player p) {
        String place = p.getPersistentDataContainer().get(placeKey, PersistentDataType.STRING);
        if (place == null) return;
        Bukkit.getScheduler().runTaskLater(eco, () -> {
            if (!p.isOnline()) return;
            String[] f = place.split(";", 5);
            Location at = null;
            try {
                World w = Bukkit.getWorld(f[0]);
                if (w != null) at = new Location(w, Double.parseDouble(f[1]), Double.parseDouble(f[2]), Double.parseDouble(f[3]));
            } catch (RuntimeException ignored) {
                // an old or broken mark: the terminal (or nothing)
            }
            settle(p, at, f.length > 4 ? f[4] : null);
        }, 5L);
    }

    private void remember(Player p, Location at, String terminal) {
        if (at == null) return;
        p.getPersistentDataContainer().set(placeKey, PersistentDataType.STRING, at.getWorld().getName() + ";" + at.getX() + ";" + at.getY() + ";"
                + at.getZ() + ";" + (terminal == null ? "" : terminal));
    }

    private void forget(Player p) {
        p.getPersistentDataContainer().remove(placeKey);
    }

    private void settleSoon(Player p, Location car, String terminal) {
        Bukkit.getScheduler().runTaskLater(eco, () -> {
            if (p.isOnline()) settle(p, car, terminal);
        }, 3L);
    }

    /**
     * Where they stand is safe (feet and head free, ground under): left there. Otherwise (inside a block, over a drop, at
     * the seat's height where the car was): the nearest safe spot by the car's place, else the terminal.
     */
    private void settle(Player p, Location car, String terminal) {
        forget(p);
        VehicleModule vm = vm();
        if (vm == null || p.isDead() || p.isInsideVehicle()) return;
        Location now = p.getLocation();
        if (vm.safeAt(now)) return;   // (up where a seat was is not: nothing solid under the feet)
        Location to = null;
        Location from = car != null ? car : now;
        if (from.getWorld() != null && from.getWorld().isChunkLoaded(from.getBlockX() >> 4, from.getBlockZ() >> 4)) {
            to = vm.safeNear(from.getWorld(), from.getX(), from.getY(), from.getZ(), 6);
        }
        if (to == null) to = terminalSpot(terminal);
        if (to == null) return;
        to.setYaw(now.getYaw());
        to.setPitch(now.getPitch());
        p.teleport(to);
        p.sendMessage(Lang.msg("driver.ride-moved"));
    }

    private Location terminalSpot(String terminal) {
        Dock t = terminal == null || terminal.isEmpty() ? null : eco.docks().terminal(terminal);
        World w = t == null ? null : Bukkit.getWorld(t.world());
        if (w == null) return null;
        double[] c = t.centre();
        Location safe = vm().safeNear(w, c[0], c[1] + 1, c[2], 8);
        return safe != null ? safe : new Location(w, c[0], w.getHighestBlockYAt((int) Math.floor(c[0]), (int) Math.floor(c[2])) + 1, c[2]);
    }

    /** The rider's actionbar: "구사장 · 서해행 · 3,200 / 7,000칸 · 7분 남음" (null: not riding). */
    Component bar(Player p) {
        Ride ride = rides.get(p.getUniqueId());
        DriverRun r = ride == null ? null : module.run(ride.run);
        return r == null ? null : Text.mm(module.rideBar(r));
    }

    /** Everyone riding (for a reload: let out). */
    List<UUID> riders() {
        return new ArrayList<>(rides.keySet());
    }
}
