package dev.stsv.economy.driver;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.util.Text;
import dev.stsv.core.util.Lang;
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

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 기사 seen driving (README "기사", docs/plans/5세대_최종안.md 1.1): a run's vehicle, away from the world, is drawn along the
 * 국도 from its terminal to its dock and back, by the clock, but only where a player already has the chunk loaded and is
 * within {@link #NEAR} blocks (never loads a chunk; nothing is spawned when nobody is around). A copy that is only drawn
 * (VehicleModule#spawnGhost) with the driver (a mannequin of their face) at the wheel and their name above. The scenes: the
 * driver walks over and gets in at the terminal, the vehicle stands in the dock's zone a few seconds, it parks again.
 */
final class DriverScenes {

    /** How near a player must be for a run to be drawn (blocks). */
    static final double NEAR = 96;
    /** How often runs nobody sees are looked at again (ticks). */
    private static final int LOOK = 10;

    private final DriverModule module;
    private final EcoPlugin eco;
    private final Map<Long, DriverPath> paths = new HashMap<>();
    private final Map<Long, Scene> scenes = new HashMap<>();
    private long ticks;

    private static final class Scene {
        long ghost;
        Mannequin guest;
        boolean seated;
        boolean loaded;
        String label;
    }

    DriverScenes(DriverModule module, EcoPlugin eco) {
        this.module = module;
        this.eco = eco;
    }

    private STSVPlugin core() {
        return STSVPlugin.get();
    }

    /** Every tick: the runs drawn move on; every {@link #LOOK} ticks, whether each run is to be drawn is looked at again. */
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
                eco.getLogger().log(java.util.logging.Level.WARNING, "[기사] 운송 #" + r.id() + " 모습 그리기 실패", e);
            }
        }
        for (long id : List.copyOf(scenes.keySet())) if (!open.contains(id)) remove(id);
        paths.keySet().retainAll(open);
    }

    private void step(DriverRun r, Scene s, long now, boolean look) {
        DriverPath path = path(r);
        if (path == null) return;
        DriverPath.Moment m = DriverPath.moment(r.started(), r.sell(), r.eta(), now);
        World w = world(r);
        if (w == null) return;
        boolean back = m.phase() == DriverPath.Phase.BACK || m.phase() == DriverPath.Phase.PARK;
        DriverPath.Pose pose = path.at(m.fraction() * path.length(), back && m.phase() == DriverPath.Phase.BACK);
        if (m.phase() == DriverPath.Phase.PARK || m.phase() == DriverPath.Phase.DEPART) {
            VehicleStore.Row row = core().vehicles().awayRow(r.vehicle());
            float yaw = row != null && row.pos() != null ? row.pos().yaw() : pose.yaw();
            pose = new DriverPath.Pose(pose.x(), pose.y(), pose.z(), yaw, pose.done());
        }
        int cx = (int) Math.floor(pose.x()) >> 4, cz = (int) Math.floor(pose.z()) >> 4;
        boolean loadedChunk = w.isChunkLoaded(cx, cz);
        if (look) {
            boolean seen = loadedChunk && someoneNear(w, pose.x(), pose.z());
            if (!seen) {
                if (s != null) remove(r.id());
                return;
            }
        } else if (s == null) return;
        if (!loadedChunk) {
            remove(r.id());
            return;
        }
        double y = surface(w, pose.x(), pose.y(), pose.z());
        if (Double.isNaN(y)) y = pose.y();
        if (Double.isNaN(y)) {
            remove(r.id());
            return;
        }
        boolean loadedNow = m.loaded();
        if (s != null && s.loaded != loadedNow) {   // sold: drawn again empty
            remove(r.id());
            s = null;
        }
        if (s == null) {
            s = new Scene();
            s.loaded = loadedNow;
            s.ghost = core().vehicles().spawnGhost(r.item(), new Location(w, pose.x(), y, pose.z(), pose.yaw(), 0), loadedNow);
            if (s.ghost == 0) return;
            scenes.put(r.id(), s);
        } else if (!core().vehicles().moveGhost(s.ghost, pose.x(), y, pose.z(), pose.yaw(), 2)) {
            remove(r.id());
            return;
        }
        driver(r, s, m, w);
    }

    /** The driver: beside the door walking over while departing, then at the wheel; its name above. */
    private void driver(DriverRun r, Scene s, DriverPath.Moment m, World w) {
        Driver d = module.driverOf(r.driver());
        if (d == null) return;
        String label = Lang.raw("driver.scene-name", "name", d.name(), "dock", m.phase() == DriverPath.Phase.BACK || m.phase() == DriverPath.Phase.PARK
                ? Lang.raw("driver.scene-home", "terminal", r.terminal()) : r.dock());
        boolean walking = m.phase() == DriverPath.Phase.DEPART && m.sinceStart() < m.phaseLength() * 0.6;
        Location seat = core().vehicles().ghostSeat(s.ghost, 0);
        if (seat == null) return;
        if (s.guest == null || !s.guest.isValid()) {
            Location at = walking ? beside(r, seat, m) : seat;
            s.guest = mannequin(at, d.skin(), label);
            s.label = label;
            s.seated = false;
        }
        if (!label.equals(s.label)) {
            s.guest.customName(Text.mm(label));
            s.label = label;
        }
        if (walking) {
            if (s.seated) {
                core().vehicles().unseatGhost(s.ghost);
                s.seated = false;
            }
            s.guest.teleport(beside(r, seat, m));
        } else if (!s.seated) {
            s.seated = core().vehicles().seatInGhost(s.ghost, s.guest);
        }
    }

    /**
     * The driver as a mannequin of their face (drivers.yml faces: " slim" after the key = the slim model): not saved,
     * not hurt, not pushed, silent; their name above.
     */
    private Mannequin mannequin(Location at, String skin, String label) {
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
                eco.getLogger().warning("[drivers.yml] 스킨 키가 잘못됨: " + skin);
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

    private boolean someoneNear(World w, double x, double z) {
        double r2 = NEAR * NEAR;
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
        Dock t = eco.docks().terminal(r.terminal());
        if (t != null) return Bukkit.getWorld(t.world());
        Dock d = eco.docks().dock(r.dock());
        return d == null ? null : Bukkit.getWorld(d.world());
    }

    /** The way of a run (worked out once): from where its vehicle stood, along the road built to its dock, to the dock's zone. */
    DriverPath path(DriverRun r) {
        DriverPath p = paths.get(r.id());
        if (p != null) return p;
        Dock dock = eco.docks().dock(r.dock()), term = eco.docks().terminal(r.terminal());
        if (dock == null) return null;
        double[] start = null;
        VehicleStore.Row row = core().vehicles() == null ? null : core().vehicles().awayRow(r.vehicle());
        if (row != null && row.pos() != null) start = new double[]{row.pos().x(), row.pos().y(), row.pos().z()};
        else if (term != null) start = term.centre();
        if (start == null) return null;
        double[] end = dock.centre();
        end = new double[]{end[0], end[1] + 1, end[2]};
        RoadNetwork.Road best = null;
        double bestD = Double.MAX_VALUE;
        if (eco.roads() != null) {
            for (RoadNetwork.Road road : eco.roads().builtRoads(dock.world())) {
                if (!road.dock().equalsIgnoreCase(dock.name()) || road.points().isEmpty()) continue;
                double[] a = road.points().getFirst();
                double dd = Math.hypot(a[0] - start[0], a[1] - start[2]);
                if (dd < bestD) {
                    bestD = dd;
                    best = road;
                }
            }
        }
        double[] ys = null;
        if (best != null && best.halves() != null) {
            ys = new double[best.halves().length];
            for (int i = 0; i < ys.length; i++) ys[i] = RoadSection.top(best.halves()[i]);
        }
        p = DriverPath.of(start, best == null ? null : best.points(), ys, end);
        paths.put(r.id(), p);
        return p;
    }

    /** How far a run has come and its whole way (blocks): out to the dock, then back. */
    double[] progress(DriverRun r, long now) {
        DriverPath p = path(r);
        if (p == null) return null;
        DriverPath.Moment m = DriverPath.moment(r.started(), r.sell(), r.eta(), now);
        double along = m.fraction() * p.length();
        boolean back = m.phase() == DriverPath.Phase.BACK || m.phase() == DriverPath.Phase.PARK;
        return new double[]{back ? p.length() - along : along, p.length()};
    }

    private void remove(long run) {
        Scene s = scenes.remove(run);
        if (s == null) return;
        if (core().vehicles() != null && s.ghost != 0) core().vehicles().removeGhost(s.ghost);
        if (s.guest != null && s.guest.isValid()) s.guest.remove();
    }

    void removeAll() {
        for (long id : List.copyOf(scenes.keySet())) remove(id);
    }
}
