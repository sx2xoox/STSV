package dev.stsv.economy.driver;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.util.Text;
import dev.stsv.core.util.Lang;
import dev.stsv.core.vehicle.VehicleModule;
import dev.stsv.core.vehicle.VehiclePhysics;
import dev.stsv.core.vehicle.VehicleSpec;
import dev.stsv.core.vehicle.VehicleStore;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.dock.Dock;
import dev.stsv.economy.road.RoadNetwork;
import dev.stsv.economy.road.RoadSection;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 기사 seen driving (README "직원", docs/plans/5세대_최종안.md 1.1): a run's vehicle, away from the world, is seen on the 국도
 * from its terminal to its dock and back, but only where a player already has the chunk loaded and is within {@link #NEAR}
 * blocks (never loads a chunk; nothing is spawned when nobody is around). A real copy of the vehicle that drives itself
 * (VehicleModule#spawnDriven: the players' physics, so it climbs steps, slabs and slopes and never sinks into them, its
 * springs, wheels and dust; nothing to click, board or pick up, never saved), in the vehicle's own look, with the driver
 * (a mannequin of their face) at the wheel and their name above. {@link DriverPilot} drives it like a person along its
 * right-hand lane ({@link DriverLane}), at the pace the clock asks ({@link DriverLane.Profile}): the clock decides where a
 * run is; the vehicle keeps up with it. The scenes: the driver walks over and gets in at the terminal, the vehicle stands
 * in the dock's zone a few seconds, it parks again. Fallen far behind (stuck, a chunk's edge) it is put where the clock
 * has it, only while no player is near enough to see it jump.
 */
public final class DriverScenes {

    /** How near a player must be for a run to be drawn (blocks). */
    static final double NEAR = 96;
    /** How often runs nobody sees are looked at again (ticks). */
    private static final int LOOK = 10;
    /** Further than this (blocks) from where the clock has it: put there (when nobody is within {@link #UNSEEN}). */
    static final double ASTRAY = 40;
    static final double UNSEEN = 24;
    /** Ticks pressing on without moving before it backs up a little (a kerb, a wall), and how many ticks it backs up. */
    private static final int STUCK = 30, BACK_UP = 18;
    /**
     * With someone riding along (동승) a car is never put elsewhere unseen; only as a last resort, with them: astray (stuck,
     * off its lane, or far behind the clock: {@link #RIDER_BEHIND}) for this many ticks in a row while it keeps trying.
     */
    static final int RIDER_PATIENCE = 200;
    static final double RIDER_BEHIND = ASTRAY * 3;

    private final DriverModule module;
    private final EcoPlugin eco;
    private final Map<Long, Ways> ways = new HashMap<>();
    private final Map<Long, Scene> scenes = new HashMap<>();
    private long ticks;

    /** A run's way (worked out once): the path, its two lanes, the pace along each (once its time is known). */
    private static final class Ways {
        DriverPath path;
        DriverLane out, back;
        DriverLane.Profile outPace, backPace;
    }

    private static final class Scene {
        long car;
        Mannequin guest;
        boolean seated;
        boolean loaded;
        boolean back;
        String label;
        /** where it is along its lane (blocks; NaN: not known yet), its wheel (-1 .. 1), the driver's head turned (degrees) */
        double along = Double.NaN, steer;
        float head = Float.NaN;
        int stuck, backing, tries;
        /** ticks astray in a row with a rider aboard; a move with them on its way (the chunk there loading) */
        int astray;
        boolean carrying;
    }

    DriverScenes(DriverModule module, EcoPlugin eco) {
        this.module = module;
        this.eco = eco;
    }

    private STSVPlugin core() {
        return STSVPlugin.get();
    }

    /** Every tick: the runs drawn drive on; every {@link #LOOK} ticks, whether each run is to be drawn is looked at again. */
    void tick(Collection<DriverRun> runs, long now) {
        ticks++;
        if (core().vehicles() == null) return;
        Set<Long> open = new HashSet<>();
        for (DriverRun r : runs) {
            open.add(r.id());
            Scene s = scenes.get(r.id());
            if (s == null && (ticks + r.id()) % LOOK != 0) continue;
            try {
                step(r, s, now, (ticks + r.id()) % LOOK == 0);
            } catch (RuntimeException e) {
                remove(r.id());
                eco.getLogger().log(java.util.logging.Level.WARNING, "[직원] 운송 #" + r.id() + " 모습 그리기 실패", e);
            }
        }
        for (long id : List.copyOf(scenes.keySet())) if (!open.contains(id)) remove(id);
        ways.keySet().retainAll(open);
    }

    /** Where the clock has a run now on its lane: {blocks along, the pace there (blocks/s)}. */
    private double[] clock(Ways ws, DriverRun r, DriverPath.Moment m, DriverLane lane, boolean back) {
        return switch (m.phase()) {
            case DEPART -> new double[]{0, 0};
            case ARRIVE, PARK -> new double[]{lane.length, 0};
            case OUT, BACK -> {
                DriverLane.Profile pace = pace(ws, r, back, m.phaseLength() / 1000.0);
                double sec = m.sinceStart() / 1000.0;
                yield new double[]{pace.along(sec), pace.speed(sec)};
            }
        };
    }

    private DriverLane.Profile pace(Ways ws, DriverRun r, boolean back, double seconds) {
        DriverLane.Profile p = back ? ws.backPace : ws.outPace;
        if (p != null && Math.abs(p.seconds() - seconds) < 0.5) return p;
        VehicleSpec spec = core().vehicles().specOf(r.item());
        double turn = spec == null ? 0 : Math.toRadians(spec.turnRate()), top = spec == null ? 0 : spec.speed();
        p = (back ? ws.back : ws.out).profile(seconds, r.id() * 31 + (back ? 7 : 0), turn, top);
        if (back) ws.backPace = p;
        else ws.outPace = p;
        return p;
    }

    private void step(DriverRun r, Scene s, long now, boolean look) {
        Ways ws = ways(r);
        if (ws == null) return;
        DriverPath.Moment m = DriverPath.moment(r.started(), r.sell(), r.eta(), now);
        World w = world(r);
        if (w == null) return;
        boolean back = m.phase() == DriverPath.Phase.BACK || m.phase() == DriverPath.Phase.PARK;
        DriverLane lane = back ? ws.back : ws.out;
        double[] clock = clock(ws, r, m, lane, back);
        double[] at = lane.point(clock[0]);
        if (s != null && !core().vehicles().temporaryAlive(s.car)) {   // its chunk went, or it fell out of the world
            remove(r.id());
            s = null;
            if (!look) return;
        }
        VehiclePhysics.State st = s == null ? null : core().vehicles().temporaryState(s.car);
        double x = st == null ? at[0] : st.x, z = st == null ? at[1] : st.z;
        // (someone riding along: the car stays the whole trip; they are near by definition and chunks load around them)
        boolean ridden = s != null && module.riders().riderIn(r.id(), s.car) != null;
        if (look && !ridden) {
            if (!w.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4) || !someoneNear(w, x, z, NEAR)) {
                if (s != null) remove(r.id());
                return;
            }
        } else if (s == null) return;
        boolean loadedNow = m.loaded();
        if (s == null) {
            s = spawn(r, w, lane, clock, m, back, loadedNow);
            if (s == null) return;
            st = core().vehicles().temporaryState(s.car);
            if (st == null) return;
        }
        if (s.loaded != loadedNow) {   // sold: its bed empty now
            core().vehicles().loadDriven(s.car, loadedNow);
            s.loaded = loadedNow;
        }
        if (s.back != back) {   // turned for home: its other lane
            s.back = back;
            s.along = Double.NaN;
            s.tries = 0;
        }
        drive(r, s, st, w, lane, clock, m);
        driver(r, s, m, st);
    }

    /** The vehicle appears where the clock has it, going at the clock's pace; null when it cannot be made there. */
    private Scene spawn(DriverRun r, World w, DriverLane lane, double[] clock, DriverPath.Moment m, boolean back, boolean loaded) {
        double[] at = lane.point(clock[0]);
        if (!w.isChunkLoaded((int) Math.floor(at[0]) >> 4, (int) Math.floor(at[1]) >> 4)) return null;
        double y = surface(w, at[0], lane.hint(clock[0]), at[1]);
        if (Double.isNaN(y)) return null;
        float yaw = lane.yaw(clock[0]);
        if (m.phase() == DriverPath.Phase.DEPART || m.phase() == DriverPath.Phase.PARK) {
            VehicleStore.Row row = core().vehicles().awayRow(r.vehicle());
            if (row != null && row.pos() != null) yaw = row.pos().yaw();   // as it stood in the bay
        }
        long car = core().vehicles().spawnDriven(r.item(), new Location(w, at[0], y, at[1], yaw, 0), loaded, r.vehicle());
        if (car == 0) return null;
        VehiclePhysics.State st = core().vehicles().temporaryState(car);
        if (st != null) st.speed = clock[1];   // already on its way
        Scene s = new Scene();
        s.car = car;
        s.loaded = loaded;
        s.back = back;
        s.along = clock[0];
        scenes.put(r.id(), s);
        return s;
    }

    /** One tick at the wheel: the pilot's controls; backing up when stuck; put where the clock has it when far astray, unseen. */
    private void drive(DriverRun r, Scene s, VehiclePhysics.State st, World w, DriverLane lane, double[] clock, DriverPath.Moment m) {
        VehicleSpec spec = core().vehicles().temporarySpec(s.car);
        if (spec == null) return;
        s.along = lane.nearest(st.x, st.z, s.along);
        boolean waiting = m.phase() == DriverPath.Phase.DEPART && (!s.seated || m.sinceStart() < m.phaseLength() * 0.75);
        VehicleModule.Autopilot a;
        if (waiting) {
            a = VehicleModule.Autopilot.STOP;   // the driver walks over, gets in, starts up
        } else if (s.backing > 0) {
            s.backing--;
            a = DriverPilot.backUp(s.steer);
        } else {
            DriverPilot.Car car = new DriverPilot.Car(st.x, st.z, st.yaw, st.speed, spec.turnRate(), spec.turnSpeed());
            a = DriverPilot.drive(lane, car, s.along, clock[0], clock[1], s.steer);
            s.steer = a.steer();
            if (a.throttle() > 0 && Math.abs(st.speed) < 0.2) s.stuck++;
            else s.stuck = Math.max(0, s.stuck - 2);
            if (s.stuck > STUCK) {   // against a kerb or a wall: back up a little, the wheel the other way, and try again
                s.stuck = 0;
                s.backing = BACK_UP;
                s.tries++;
            }
        }
        core().vehicles().pilot(s.car, a);
        if (m.phase() == DriverPath.Phase.DEPART) return;
        boolean offLane = Math.hypot(lane.point(s.along)[0] - st.x, lane.point(s.along)[1] - st.z) > 12;
        Player rider = module.riders().riderIn(r.id(), s.car);
        if (rider != null) {
            // with a rider: the normal ways out first (backing up, trying again); a move with them only when that fails for long
            // (behind the clock but on its way: it catches up; only behind and crawling counts)
            boolean lost = s.tries >= 4 || offLane || (clock[0] - s.along > RIDER_BEHIND && Math.abs(st.speed) < 2);
            s.astray = lost ? s.astray + 1 : 0;
            if (s.astray >= RIDER_PATIENCE && !s.carrying) carry(r, s, w, lane, clock, rider);
            return;
        }
        s.astray = 0;
        boolean astray = Math.abs(clock[0] - s.along) > ASTRAY || s.tries >= 4 || offLane;
        if (!astray) return;
        double[] at = lane.point(clock[0]);
        if (someoneNear(w, st.x, st.z, UNSEEN) || someoneNear(w, at[0], at[1], UNSEEN)) return;   // never a jump anyone sees
        if (!w.isChunkLoaded((int) Math.floor(at[0]) >> 4, (int) Math.floor(at[1]) >> 4)) return;
        double y = surface(w, at[0], lane.hint(clock[0]), at[1]);
        if (Double.isNaN(y)) return;
        core().vehicles().placeTemporary(s.car, at[0], y, at[1], lane.yaw(clock[0]));
        st.speed = clock[1];
        s.along = clock[0];
        s.tries = 0;
        s.stuck = 0;
        s.backing = 0;
        s.steer = 0;
    }

    /**
     * The last resort with someone riding along: the car (driver and rider in their seats) put where the clock has it, behind
     * a short blindness (a fade), once the chunk there is loaded (they are going there anyway).
     */
    private void carry(DriverRun r, Scene s, World w, DriverLane lane, double[] clock, Player rider) {
        double along = clock[0], speed = clock[1];
        double[] at = lane.point(along);
        double hint = lane.hint(along);
        float yaw = lane.yaw(along);
        long car = s.car;
        s.carrying = true;
        s.astray = 0;
        rider.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 10, 0, false, false, false));
        w.getChunkAtAsync((int) Math.floor(at[0]) >> 4, (int) Math.floor(at[1]) >> 4).whenComplete((c, err) -> Bukkit.getScheduler().runTask(eco, () -> {
            s.carrying = false;
            if (err != null || scenes.get(r.id()) != s || !core().vehicles().temporaryAlive(car)) return;
            double y = surface(w, at[0], hint, at[1]);
            if (Double.isNaN(y) || !core().vehicles().relocateDriven(car, at[0], y, at[1], yaw)) return;
            VehiclePhysics.State st = core().vehicles().temporaryState(car);
            if (st != null) st.speed = speed;
            s.along = along;
            s.tries = 0;
            s.stuck = 0;
            s.backing = 0;
            s.steer = 0;
            s.head = Float.NaN;
            if (rider.isOnline()) rider.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 10, 0, false, false, false));
            eco.getLogger().info("[직원] 운송 #" + r.id() + ": 막혀서 타고 있는 " + rider.getName() + " 님과 함께 옮김");
        }));
    }

    /** The car of a run drawn now (its temporary vehicle's id, below 0), or 0. */
    long car(long run) {
        Scene s = scenes.get(run);
        return s == null || core().vehicles() == null || !core().vehicles().temporaryAlive(s.car) ? 0 : s.car;
    }

    /** Where a run's car is now, or null. */
    Location carAt(long run) {
        Scene s = scenes.get(run);
        VehiclePhysics.State st = s == null || core().vehicles() == null ? null : core().vehicles().temporaryState(s.car);
        World w = st == null ? null : world(module.run(run));
        return st == null || w == null ? null : new Location(w, st.x, st.y, st.z, st.yaw, 0);
    }

    /** The driver: beside the door walking over while departing, then at the wheel, looking a little into the bends; its name above. */
    private void driver(DriverRun r, Scene s, DriverPath.Moment m, VehiclePhysics.State st) {
        Driver d = module.driverOf(r.driver());
        if (d == null) return;
        String label = Lang.raw("driver.scene-name", "name", d.name(), "dock", m.phase() == DriverPath.Phase.BACK || m.phase() == DriverPath.Phase.PARK
                ? Lang.raw("driver.scene-home", "terminal", r.terminal()) : r.dock());
        boolean walking = m.phase() == DriverPath.Phase.DEPART && m.sinceStart() < m.phaseLength() * 0.6;
        Location seat = core().vehicles().temporarySeat(s.car, 0);
        if (seat == null) return;
        if (s.guest == null || !s.guest.isValid()) {
            Location at = walking ? beside(r, seat, m) : seat;
            s.guest = mannequin(at, d.skin(), label, eco.getLogger());
            s.label = label;
            s.seated = false;
        }
        if (!label.equals(s.label)) {
            s.guest.customName(Text.mm(label));
            s.label = label;
        }
        if (walking) {
            if (s.seated) {
                s.guest.leaveVehicle();
                s.seated = false;
            }
            s.guest.teleport(beside(r, seat, m));
            return;
        }
        if (!s.seated || !s.guest.isInsideVehicle()) {
            s.seated = core().vehicles().seatAtWheel(s.car, s.guest);
            s.head = Float.NaN;
        }
        if (!s.seated) return;
        // the head into the bend (A, + = left: a smaller yaw), the eyes a little down the road
        float head = (float) (st.yaw - s.steer * 22);
        if (Float.isNaN(s.head) || Math.abs(Math.IEEEremainder(head - s.head, 360)) > 1.5) {
            s.guest.setRotation(head, 6);
            s.head = head;
        }
    }

    /**
     * The driver as a mannequin of their face (drivers.yml faces: " slim" after the key = the slim model): not saved,
     * not hurt, not pushed, silent; their name above.
     */
    public static Mannequin mannequin(Location at, String skin, String label, java.util.logging.Logger log) {
        return at.getWorld().spawn(at, Mannequin.class, x -> {
            x.setPersistent(false);
            x.setInvulnerable(true);
            x.setGravity(false);
            x.setSilent(true);
            x.setImmovable(true);
            x.setCollidable(false);
            x.setRemoveWhenFarAway(false);
            x.customName(Text.mm(label));
            x.setCustomNameVisible(true);
            if (skin == null) return;
            boolean slim = skin.endsWith(" slim");
            String key = slim ? skin.substring(0, skin.length() - 5).trim() : skin.trim();
            try {
                x.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile().name("stsv_driver")
                        .skinPatch(sp -> sp.body(net.kyori.adventure.key.Key.key(key))
                                .model(slim ? org.bukkit.profile.PlayerTextures.SkinModel.SLIM : org.bukkit.profile.PlayerTextures.SkinModel.CLASSIC)).build());
            } catch (RuntimeException e) {
                log.warning("[drivers.yml] 스킨 키가 잘못됨: " + skin);
            }
        });
    }

    /** Where the driver walks while departing: from a few blocks out to beside the driver's door. */
    private Location beside(DriverRun r, Location seat, DriverPath.Moment m) {
        VehicleSpec spec = core().vehicles().specOf(r.item());
        double side = 1;
        if (spec != null && !spec.seats().isEmpty()) side = spec.seats().getFirst().right() >= 0 ? 1 : -1;
        double walked = Math.clamp(m.sinceStart() / Math.max(1, m.phaseLength() * 0.6), 0, 1);
        double out = 1.4 + 3.0 * (1 - walked);
        double[] p = VehiclePhysics.world(seat.getX(), seat.getY(), seat.getZ(), seat.getYaw(), new VehicleSpec.Vec(side * out, 0, -1.5 * (1 - walked)));
        float face = seat.getYaw() + (side > 0 ? 90 : -90);
        World w = seat.getWorld();
        double y = ground(w, p[0], p[2]);
        return new Location(w, p[0], Double.isNaN(y) ? seat.getY() : y, p[2], face, 0);
    }

    private static boolean someoneNear(World w, double x, double z, double range) {
        double r2 = range * range;
        for (Player p : w.getPlayers()) {
            double dx = p.getX() - x, dz = p.getZ() - z;
            if (dx * dx + dz * dz <= r2) return true;
        }
        return false;
    }

    /**
     * Where the wheels stand at x, z: the road's surface when it is there (a solid block just under it, so tunnels and
     * bridges keep their height), else the nearest standable top within a few blocks of it, else the ground (the highest
     * block). NaN when the chunk is not loaded.
     */
    private static double surface(World w, double x, double hint, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!w.isChunkLoaded(bx >> 4, bz >> 4)) return Double.NaN;
        if (!Double.isNaN(hint)) {
            int base = (int) Math.floor(hint + 1e-6);
            for (int d = 0; d <= 3; d++) {
                for (int sgn : d == 0 ? new int[]{1} : new int[]{1, -1}) {
                    int y = base + sgn * d;
                    if (standable(w, bx, y, bz)) return y + (d == 0 ? hint - base : 0);
                }
            }
        }
        return ground(w, x, z);
    }

    private static boolean standable(World w, int x, int y, int z) {
        if (y <= w.getMinHeight() || y >= w.getMaxHeight()) return false;
        org.bukkit.block.Block under = w.getBlockAt(x, y - 1, z), at = w.getBlockAt(x, y, z);
        return under.getType().isSolid() && !at.getType().isSolid();
    }

    private static double ground(World w, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!w.isChunkLoaded(bx >> 4, bz >> 4)) return Double.NaN;
        return w.getHighestBlockYAt(bx, bz, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1;
    }

    private World world(DriverRun r) {
        if (r == null) return null;
        Dock t = eco.docks().terminal(r.terminal());
        if (t != null) return Bukkit.getWorld(t.world());
        Dock d = eco.docks().dock(r.dock());
        return d == null ? null : Bukkit.getWorld(d.world());
    }

    /** The way of a run and its lanes (worked out once): from where its vehicle stood, along the road built to its dock, to the dock's zone. */
    private Ways ways(DriverRun r) {
        Ways ws = ways.get(r.id());
        if (ws != null) return ws;
        DriverPath p = path(r);
        if (p == null) return null;
        ws = new Ways();
        ws.path = p;
        ws.out = DriverLane.of(p, false);
        ws.back = DriverLane.of(p, true);
        ways.put(r.id(), ws);
        return ws;
    }

    /** The way of a run: from where its vehicle stood, along the road built to its dock, to the dock's zone. */
    DriverPath path(DriverRun r) {
        Ways known = ways.get(r.id());
        if (known != null) return known.path;
        DriverPath p;
        Dock dock = eco.docks().dock(r.dock()), term = eco.docks().terminal(r.terminal());
        if (dock == null) return null;
        double[] start = null;
        VehicleStore.Row row = core().vehicles() == null ? null : core().vehicles().awayRow(r.vehicle());
        if (row != null && row.pos() != null) start = new double[]{row.pos().x(), row.pos().y(), row.pos().z()};
        else if (term != null) start = term.centre();
        if (start == null) return null;
        double[] end = dock.centre();
        end = new double[]{end[0], end[1] + 1, end[2]};
        // the way over the whole road network (a dock on a branch: along the trunk to the fork, then the branch), the same
        // graph the bus navigates by; a dock whose own road starts at a fork would otherwise be reached straight over the land
        List<double[]> way = null;
        double[] ys = null;
        if (eco.roads() != null) {
            List<RoadNetwork.Road> roads = eco.roads().builtRoads(dock.world());
            if (!roads.isEmpty()) {
                dev.stsv.economy.bus.BusRoutes g = new dev.stsv.economy.bus.BusRoutes(roads);
                int from = nearestNode(g, start[0], start[2]), to = nearestNode(g, end[0], end[2]);
                int[] nodes = from < 0 || to < 0 ? new int[0] : g.tree(from).path(to);
                if (nodes.length >= 2) {
                    way = new java.util.ArrayList<>(nodes.length);
                    ys = new double[nodes.length];
                    for (int i = 0; i < nodes.length; i++) {
                        way.add(g.xz(nodes[i]));
                        ys[i] = RoadSection.top(g.half(nodes[i]));
                    }
                }
            }
        }
        p = DriverPath.of(start, way, ys, end);
        return p;
    }

    private static int nearestNode(dev.stsv.economy.bus.BusRoutes g, double x, double z) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int k = 0; k < g.nodes(); k++) {
            double[] p = g.xz(k);
            double d = (p[0] - x) * (p[0] - x) + (p[1] - z) * (p[1] - z);
            if (d < bd) {
                bd = d;
                best = k;
            }
        }
        return best;
    }

    /** How far a run has come and its whole way (blocks): out to the dock, then back. */
    double[] progress(DriverRun r, long now) {
        Ways ws = ways(r);
        if (ws == null) return null;
        DriverPath p = ws.path;
        DriverPath.Moment m = DriverPath.moment(r.started(), r.sell(), r.eta(), now);
        double along = m.fraction() * p.length();
        boolean back = m.phase() == DriverPath.Phase.BACK || m.phase() == DriverPath.Phase.PARK;
        return new double[]{back ? p.length() - along : along, p.length()};
    }

    private void remove(long run) {
        Scene s = scenes.remove(run);
        if (s == null) return;
        if (core().vehicles() != null && s.car != 0) core().vehicles().removeTemporary(s.car);
        if (s.guest != null && s.guest.isValid()) s.guest.remove();
    }

    void removeAll() {
        for (long id : List.copyOf(scenes.keySet())) remove(id);
    }
}
