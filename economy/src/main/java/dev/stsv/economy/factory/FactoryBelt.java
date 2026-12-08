package dev.stsv.economy.factory;

import dev.stsv.economy.hwatu.hall.HallLayout;
import dev.stsv.economy.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The lines seen working (README "회사 · 공장"): on each line's belt the pallet's work, step by step, as what is being
 * made. The raw goods of its recipe (one of each in turn) wait under ① 투입구 and go into ② 가공기 (it shows its working
 * model, smokes and hums); out of ② comes the product itself (a small one of the pallet's own), it waits at ③ 포장대 and,
 * packed, rides as a box to ④ and onto the pallet. A belt runs only while its line has a pallet. Displays only, never
 * saved, only while someone is near.
 */
final class FactoryBelt {

    private static final double NEAR = 48;
    /** How far the goods ride a second: the belt's cleats' speed (1 texel a 2 ticks at the line's scale). */
    static final double SPEED = 10 / 16.0 * FactoryLayout.LINE_SCALE / FactoryLayout.PROP_SCALE;
    /** How many finished batches stand in line before the 포장대 (the shelf may hold more). */
    private static final int QUEUE = 3;
    private static final NamespacedKey BELT = new NamespacedKey("economy", "model/factory_conveyor"),
            BELT_RUN = new NamespacedKey("economy", "model/factory_conveyor_run"),
            KILN = new NamespacedKey("economy", "model/factory_processor"),
            KILN_RUN = new NamespacedKey("economy", "model/factory_processor_run");

    /** Where the goods stop (lot z, along the belt, front to back): under ①, in ②, in line before ③, under ③, on ④. */
    static final double WAIT_Z = FactoryLayout.INPUT_Z + 1.9, IN_Z = FactoryLayout.PROCESS_Z + 0.5,
            QUEUE_Z = FactoryLayout.PACK_Z - 0.9, QUEUE_STEP = -0.55, PACK_AT = FactoryLayout.PACK_Z + 0.5,
            END_Z = FactoryLayout.PALLET_Z - 0.2;

    private final FactoryModule m;
    /** a company's lines (index 1 .. 3) */
    private final Map<UUID, Run[]> runs = new HashMap<>();

    /** One piece on the belt: its display, where it stands (lot z), where it rides to; past boxAt it is a box. */
    private static final class Piece {
        final ItemDisplay d;
        double z, target, boxAt = Double.NaN;

        Piece(ItemDisplay d, double z) {
            this.d = d;
            this.z = z;
            this.target = z;
        }

        boolean there() {
            return Math.abs(target - z) < 1e-6;
        }
    }

    private static final class Run {
        Piece waiting, inside;
        final List<Piece> queue = new ArrayList<>(), leaving = new ArrayList<>();
        /** the counts last seen: batches processed, on the shelf; the pallet they were for (its raw value) */
        int processed = -1, shelf;
        long load;
        Boolean belt, kiln;
        int clock;
        /** which of the recipe's goods comes next out of ① */
        int next;

        List<Piece> all() {
            List<Piece> l = new ArrayList<>(queue);
            l.addAll(leaving);
            if (waiting != null) l.add(waiting);
            if (inside != null) l.add(inside);
            return l;
        }
    }

    FactoryBelt(FactoryModule m) {
        this.m = m;
    }

    /** Once a second. */
    void tick(Iterable<Company> companies) {
        Set<UUID> seen = new HashSet<>();
        for (Company c : companies) {
            seen.add(c.owner);
            Run[] rs = runs.computeIfAbsent(c.owner, k -> new Run[]{null, new Run(), new Run(), new Run()});
            World w = c.site == null ? null : Bukkit.getWorld(c.site.world());
            if (w == null || m.isBuilding(c) || !m.standing(c) || !near(c, w)) {
                for (int i = 1; i <= 3; i++) {
                    clear(rs[i]);
                    rs[i].belt = rs[i].kiln = null;   // looked at again when someone comes
                }
                continue;
            }
            for (int i = 1; i <= 3; i++) {
                if (i > FactoryLayout.lines(c.stage)) {
                    clear(rs[i]);
                    continue;
                }
                rs[i].clock++;
                step(c, w, rs[i], i);
            }
        }
        for (UUID u : new ArrayList<>(runs.keySet())) {
            if (!seen.contains(u)) for (Run r : runs.remove(u)) if (r != null) clear(r);
        }
    }

    /** Everything off (the plugin stops). */
    void clearAll() {
        for (Run[] rs : runs.values()) for (Run r : rs) if (r != null) clear(r);
        runs.clear();
    }

    /** A company's goods off (its factory is rebuilt or gone); its belts are looked at again. */
    void reset(UUID owner) {
        Run[] rs = runs.remove(owner);
        if (rs != null) for (Run r : rs) if (r != null) clear(r);
    }

    private static void clear(Run r) {
        for (Piece p : r.all()) p.d.remove();
        r.queue.clear();
        r.leaving.clear();
        r.waiting = r.inside = null;
        r.processed = -1;
        r.shelf = 0;
        r.load = 0;
    }

    private boolean near(Company c, World w) {
        double[] mid = c.site.at(FactoryLayout.LINE_X[1], 0, (FactoryLayout.BELT_Z0 + FactoryLayout.BELT_Z1) / 2.0);
        if (!w.isChunkLoaded((int) Math.floor(mid[0]) >> 4, (int) Math.floor(mid[2]) >> 4)) return false;
        for (Player p : w.getPlayers()) {
            double dx = p.getX() - mid[0], dz = p.getZ() - mid[2];
            if (dx * dx + dz * dz < NEAR * NEAR) return true;
        }
        return false;
    }

    /** Brings a line's pieces to what its counts say, moving the ones there rather than making new ones. */
    private void step(Company c, World w, Run r, int line) {
        FactoryWork work = c.line(line);
        HallLayout.Site s = c.site;
        double lx = FactoryLayout.LINE_X[line - 1] + 0.5;
        // the boxes that reached the pallet go into it
        for (var it = r.leaving.iterator(); it.hasNext(); ) {
            Piece p = it.next();
            if (!p.there()) continue;
            p.d.remove();
            it.remove();
        }
        if (!work.busy() || r.processed > work.processed || r.load != work.value) {
            // no pallet on the line, or a new one: start over (what was on the belt went into the last pallet)
            for (Piece p : r.all()) if (!r.leaving.contains(p)) p.d.remove();
            r.queue.clear();
            r.waiting = r.inside = null;
            r.processed = work.busy() ? 0 : -1;
            r.shelf = 0;
            r.load = work.value;
            if (work.busy() && work.processed > 0) {
                // (seen first mid-way: show the finished batches already waiting, quietly)
                r.processed = work.processed;
                for (int i = 0; i < Math.min(QUEUE, work.shelf); i++) r.queue.add(spawn(w, s, lx, queueZ(i), product(c, work), true));
                r.shelf = work.shelf;
            }
        }
        boolean working = false;
        if (work.busy()) {
            // ② finished a batch: it comes out as the product and joins the line before ③
            while (r.processed < work.processed) {
                r.processed++;
                Piece p = r.inside != null ? r.inside : r.waiting != null ? r.waiting : spawn(w, s, lx, IN_Z, raw(c, work, r), false);
                if (p == r.inside) r.inside = null;
                else if (p == r.waiting) r.waiting = null;
                finished(p.d, product(c, work));
                if (r.queue.size() < QUEUE) {
                    r.queue.add(p);
                    p.target = queueZ(r.queue.size() - 1);
                } else {
                    // the line before ③ is full: this one joins its end and stops showing
                    p.target = queueZ(QUEUE - 1);
                    r.leaving.add(p);
                }
                Location out = at(w, s, lx, FactoryLayout.PROCESS_Z + 2.4, 0.6);
                w.spawnParticle(Particle.CLOUD, out, 6, 0.2, 0.15, 0.2, 0.01);
                w.playSound(out, Sound.BLOCK_PISTON_EXTEND, 0.35f, 1.4f);
            }
            // ③ packed the shelf: what stood before it are boxes now, they ride to ④
            if (work.shelf < r.shelf) {
                int packed = r.shelf - work.shelf;
                for (int i = 0; i < packed && !r.queue.isEmpty(); i++) {
                    Piece p = r.queue.removeFirst();
                    p.boxAt = PACK_AT;
                    p.target = END_Z;
                    r.leaving.add(p);
                }
                for (int i = 0; i < r.queue.size(); i++) r.queue.get(i).target = queueZ(i);
            } else if (work.shelf > r.shelf && r.queue.size() < Math.min(QUEUE, work.shelf)) {
                // (finished by a step this did not see)
                while (r.queue.size() < Math.min(QUEUE, work.shelf)) r.queue.add(spawn(w, s, lx, queueZ(r.queue.size()), product(c, work), true));
            }
            r.shelf = work.shelf;
            // ② working: the next batch goes in; it hums and smokes while it is in
            int left = work.batches - work.processed;
            working = left > 0 && m.processing(c, line);
            if (working && r.inside == null) {
                Piece p = r.waiting != null ? r.waiting : spawn(w, s, lx, WAIT_Z, raw(c, work, r), false);
                r.waiting = null;
                r.inside = p;
                p.target = IN_Z;
            }
            int waitingWanted = left - (r.inside != null ? 1 : 0);
            if (waitingWanted > 0 && r.waiting == null) {
                // the next of the recipe's goods drops out of ①
                Piece p = spawn(w, s, lx, FactoryLayout.INPUT_Z + 0.5, raw(c, work, r), false);
                r.waiting = p;
                p.target = WAIT_Z;
            } else if (waitingWanted <= 0 && r.waiting != null) {
                r.waiting.d.remove();
                r.waiting = null;
            }
            if (working) {
                Location stack = at(w, s, lx - 0.3, FactoryLayout.PROCESS_Z + 0.8, 3.4);
                w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, stack, 1, 0.05, 0.05, 0.05, 0.01);
                if (r.clock % 2 == 0) {
                    Location window = at(w, s, lx, IN_Z, 1.8);
                    w.spawnParticle(Particle.SMALL_FLAME, window, 2, 0.4, 0.2, 0.4, 0.0);
                    w.playSound(window, Sound.BLOCK_BLASTFURNACE_FIRE_CRACKLE, 0.4f, 1.0f);
                }
                if (r.inside != null) shake(r.inside.d, r.clock);
            }
        }
        if (r.kiln == null || r.kiln != working) {
            swap(c, w, line, KILN, KILN_RUN, working);
            r.kiln = working;
        }
        // everything rides at the belt's own speed: a steady flow, stopping only at the machines
        for (Piece p : r.all()) {
            if (p.there()) continue;
            double d = p.target - p.z;
            p.z += Math.max(-SPEED, Math.min(SPEED, d));
            if (Math.abs(p.target - p.z) < 1e-6) p.z = p.target;
            if (!Double.isNaN(p.boxAt) && p.z >= p.boxAt) {
                p.boxAt = Double.NaN;
                p.d.setItemStack(new ItemStack(Material.PACKED_MUD));
                look(p.d, 0.42f, false);
            }
            p.d.setTeleportDuration(20);
            p.d.teleport(spot(w, s, lx, p.z));
        }
        // the belt runs as long as a pallet is on the line (like a real line: the goods stop, the belt does not)
        boolean on = work.busy() && !c.paused && (line == 1 || m.lineRuns(c, line));
        if (r.belt == null || r.belt != on) {
            swap(c, w, line, BELT, BELT_RUN, on);
            r.belt = on;
        }
    }

    private static double queueZ(int i) {
        return QUEUE_Z + i * QUEUE_STEP;
    }

    /** This line's pieces of the factory (its belt, its 가공기) show their running model (on) or the still one. */
    private void swap(Company c, World w, int line, NamespacedKey still, NamespacedKey run, boolean on) {
        NamespacedKey want = on ? run : still;
        for (Entity e : FactoryBuilder.tagged(w, c.owner, c.site)) {
            if (!(e instanceof ItemDisplay d)) continue;
            ItemStack it = d.getItemStack();
            if (it == null || !it.hasItemMeta() || !it.getItemMeta().hasItemModel()) continue;
            NamespacedKey k = it.getItemMeta().getItemModel();
            if (!still.equals(k) && !run.equals(k) || want.equals(k)) continue;
            if (!sameLine(c.site, d.getLocation(), line)) continue;   // the line's own (the lines are 8 apart)
            ItemStack shown = it.clone();
            shown.editMeta(meta -> meta.setItemModel(want));
            d.setItemStack(shown);
        }
    }

    /** Is a display of the factory on this line (nearest to its x, in the lot's frame)? */
    private static boolean sameLine(HallLayout.Site s, Location l, int line) {
        double best = Double.MAX_VALUE;
        int at = 0;
        for (int i = 0; i < 3; i++) {
            double[] q = s.at(FactoryLayout.LINE_X[i] + 0.5, 0, FactoryLayout.PROCESS_Z);
            double[] q2 = s.at(FactoryLayout.LINE_X[i] + 0.5, 0, FactoryLayout.PALLET_Z);
            // distance from the line's axis (a segment in the world)
            double d = segment(l.getX(), l.getZ(), q[0], q[2], q2[0], q2[2]);
            if (d < best) {
                best = d;
                at = i + 1;
            }
        }
        return at == line;
    }

    private static double segment(double px, double pz, double ax, double az, double bx, double bz) {
        double vx = bx - ax, vz = bz - az, len = vx * vx + vz * vz;
        double t = len < 1e-9 ? 0 : ((px - ax) * vx + (pz - az) * vz) / len;
        double cx = ax + vx * t, cz = az + vz * t;   // the infinite line: the belt runs far past ②
        return Math.hypot(px - cx, pz - cz);
    }

    private static Piece spawn(World w, HallLayout.Site s, double lx, double z, ItemStack goods, boolean finished) {
        double[] q = s.at(lx, BELT_TOP, z);
        Location at = new Location(w, q[0], q[1], q[2], s.yaw(FactoryLayout.LINE_YAW), 0);
        ItemDisplay d = w.spawn(at, ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setItemStack(goods);
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            e.setViewRange(0.5f);
            look(e, 0.45f, false);
        });
        if (finished) finished(d, goods);
        return new Piece(d, z);
    }

    /** Out of ② the goods are the product: a small one of the pallet's own, shining. */
    private static void finished(ItemDisplay d, ItemStack product) {
        ItemStack it = product.clone();
        it.editMeta(meta -> meta.setEnchantmentGlintOverride(true));
        d.setItemStack(it);
        look(d, 0.32f, false);
    }

    private static void look(ItemDisplay d, float size, boolean flat) {
        Quaternionf turn = flat ? new Quaternionf().rotateX((float) Math.toRadians(90)) : new Quaternionf();
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(4);
        d.setTransformation(new Transformation(new Vector3f(0, flat ? 0.03f : 0.22f, 0), turn, new Vector3f(size, size, size), new Quaternionf()));
    }

    /** Inside ② the goods tremble (the 가공기 at work). */
    private static void shake(ItemDisplay d, int clock) {
        float a = (float) Math.toRadians(clock % 2 == 0 ? 12 : -12);
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(10);
        d.setTransformation(new Transformation(new Vector3f(0, 0.22f + (clock % 2) * 0.06f, 0), new Quaternionf().rotateY(a),
                new Vector3f(0.45f, 0.45f, 0.45f), new Quaternionf()));
    }

    /** A place on a line's belt (lot x of the line, z along it), its top, turned along the line. */
    private static Location spot(World w, HallLayout.Site s, double lx, double z) {
        double[] q = s.at(lx, BELT_TOP, z);
        return new Location(w, q[0], q[1], q[2], s.yaw(FactoryLayout.LINE_YAW), 0);
    }

    private static Location at(World w, HallLayout.Site s, double lx, double z, double y) {
        double[] q = s.at(lx, y, z);
        return new Location(w, q[0], q[1], q[2]);
    }

    /** How high the belt's top is over the floor (factory_conveyor at the line's scale). */
    static final double BELT_TOP = 8.75 / 16 * FactoryLayout.LINE_SCALE / FactoryLayout.PROP_SCALE;

    /**
     * The raw goods that go in, one after another: the recipe's inputs for a 특산 팔레트, else what the 입고장 holds that
     * the 모듬 팔레트 takes (else the job's own look).
     */
    private ItemStack raw(Company c, FactoryWork work, Run r) {
        List<String> ids = new ArrayList<>();
        FactorySpec.Kind k = m.spec().kinds().get(c.job);
        FactorySpec.Basic b = k == null || work.loaded == null ? null : k.product(work.loaded);
        if (b != null) ids.addAll(b.inputs().keySet());
        else for (String id : c.work.stock.keySet()) if (!FactoryWork.IMPORT.equals(id) && !FactoryWork.OLD_IMPORT.equals(id)) ids.add(id);
        for (int tries = 0; tries < ids.size(); tries++) {
            String id = ids.get(Math.floorMod(r.next++, ids.size()));
            var it = Items.create(id, 1);
            if (it.isPresent()) return it.get();
        }
        return new ItemStack(switch (c.job) {
            case "farmer" -> Material.WHEAT;
            case "fisher" -> Material.COD;
            case "miner" -> Material.RAW_IRON;
            case "blacksmith" -> Material.IRON_INGOT;
            case "cook" -> Material.BREAD;
            default -> Material.POTION;
        });
    }

    /** What comes out of ②: the pallet's product (its own 3D model, small). */
    private static ItemStack product(Company c, FactoryWork work) {
        ItemStack shown = new ItemStack(Material.PAPER);
        if (work.loaded == null) return shown;
        String id = FactorySpec.palletId(c.job, work.loaded, 1);
        String model = id.substring(id.indexOf(':') + 1, id.length() - 2);
        shown.editMeta(meta -> meta.setItemModel(new NamespacedKey("economy", "model/" + model)));
        return shown;
    }
}
