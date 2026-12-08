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
 * The line seen working (README "회사 · 공장"): the goods on the belt show where the pallet's work is, step by step. A
 * batch waits under ① 투입구, goes into ② 가공기 while it is processed (the 가공기 shows its working model, smokes and
 * hums), comes out finished and waits at ③ 포장대; packed, it is a box that rides to ④ and onto the pallet. The belt
 * runs only while something rides it. Displays only, never saved, only while someone is near.
 */
final class FactoryBelt {

    private static final double NEAR = 40;
    /** How far the goods ride a second: the belt's cleats' speed (1 texel a 2 ticks at the line's scale). */
    static final double SPEED = 10 / 16.0 * FactoryLayout.LINE_SCALE / FactoryLayout.PROP_SCALE;
    /** How many finished batches stand in line before the 포장대 (the shelf may hold more). */
    private static final int QUEUE = 3;
    private static final NamespacedKey BELT = new NamespacedKey("economy", "model/factory_conveyor"),
            BELT_RUN = new NamespacedKey("economy", "model/factory_conveyor_run"),
            KILN = new NamespacedKey("economy", "model/factory_processor"),
            KILN_RUN = new NamespacedKey("economy", "model/factory_processor_run"),
            ARM = new NamespacedKey("economy", "model/factory_robot_arm");

    /** Where the goods stop (lot x, on the belt): under ①, in ②, out of ②, in line before ③, under ③, on ④. */
    static final double WAIT_X = FactoryLayout.INPUT_X - 0.9, IN_X = FactoryLayout.PROCESS_X + 0.5,
            QUEUE_X = FactoryLayout.PACK_X + 1.9, QUEUE_STEP = 0.55, PACK_AT = FactoryLayout.PACK_X + 0.5,
            END_X = FactoryLayout.PALLET_X + 1.2;

    private final FactoryModule m;
    private final Map<UUID, Run> runs = new HashMap<>();

    /** One piece on the belt: its display, where it stands, when it may go (the tick its ride ends). */
    private static final class Piece {
        final ItemDisplay d;
        /** where it is and where it rides to (lot x); past boxAt it turns into a box (NaN: never) */
        double x, target, boxAt = Double.NaN;
        boolean leaving;

        Piece(ItemDisplay d, double x) {
            this.d = d;
            this.x = x;
            this.target = x;
        }

        boolean there() {
            return Math.abs(target - x) < 1e-6;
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
        /** the 자동화동's robot arms (3단계): they swing while its second line works */
        List<ItemDisplay> arms;
        boolean armsOn;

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
            Run r = runs.computeIfAbsent(c.owner, k -> new Run());
            World w = c.site == null ? null : Bukkit.getWorld(c.site.world());
            if (w == null || m.isBuilding(c) || !near(c, w)) {
                clear(r);
                r.belt = r.kiln = null;   // looked at again when someone comes
                continue;
            }
            r.clock++;
            step(c, w, r);
        }
        for (UUID u : new ArrayList<>(runs.keySet())) {
            if (!seen.contains(u)) clear(runs.remove(u));
        }
    }

    /** Everything off (the plugin stops). */
    void clearAll() {
        for (Run r : runs.values()) clear(r);
        runs.clear();
    }

    /** A company's goods off (its factory is rebuilt or gone); its belt is looked at again. */
    void reset(UUID owner) {
        Run r = runs.remove(owner);
        if (r != null) clear(r);
    }

    private static void clear(Run r) {
        for (Piece p : r.all()) p.d.remove();
        r.queue.clear();
        r.leaving.clear();
        r.waiting = r.inside = null;
        r.processed = -1;
        r.shelf = 0;
        r.load = 0;
        r.arms = null;
        r.armsOn = false;
    }

    private boolean near(Company c, World w) {
        double[] mid = c.site.at((FactoryLayout.BELT_X0 + FactoryLayout.BELT_X1) / 2.0, 0, FactoryLayout.LINE_Z);
        if (!w.isChunkLoaded((int) Math.floor(mid[0]) >> 4, (int) Math.floor(mid[2]) >> 4)) return false;
        for (Player p : w.getPlayers()) {
            double dx = p.getX() - mid[0], dz = p.getZ() - mid[2];
            if (dx * dx + dz * dz < NEAR * NEAR) return true;
        }
        return false;
    }

    /** Brings the pieces to what the line's counts say, moving the ones there rather than making new ones. */
    private void step(Company c, World w, Run r) {
        FactoryWork work = c.work;
        HallLayout.Site s = c.site;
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
                for (int i = 0; i < Math.min(QUEUE, work.shelf); i++) r.queue.add(spawn(w, s, queueX(i), goods(c), true));
                r.shelf = work.shelf;
            }
        }
        if (work.busy()) {
            // ② finished a batch: it comes out finished and joins the line before ③
            while (r.processed < work.processed) {
                r.processed++;
                Piece p = r.inside != null ? r.inside : r.waiting != null ? r.waiting : spawn(w, s, IN_X, goods(c), false);
                if (p == r.inside) r.inside = null;
                else if (p == r.waiting) r.waiting = null;
                finished(p.d);
                if (r.queue.size() < QUEUE) {
                    r.queue.add(p);
                    move(w, s, p, queueX(r.queue.size() - 1), r.clock, 2);
                } else {
                    // the line before ③ is full: this one joins its end and stops showing
                    move(w, s, p, queueX(QUEUE - 1), r.clock, 2);
                    p.leaving = true;
                    r.leaving.add(p);
                }
                Location out = at(w, s, FactoryLayout.PROCESS_X - 1.4, 0.6);
                w.spawnParticle(Particle.CLOUD, out, 6, 0.2, 0.15, 0.2, 0.01);
                w.playSound(out, Sound.BLOCK_PISTON_EXTEND, 0.35f, 1.4f);
            }
            // ③ packed the shelf: what stood before it are boxes now, they ride to ④
            if (work.shelf < r.shelf) {
                int packed = r.shelf - work.shelf;
                for (int i = 0; i < packed && !r.queue.isEmpty(); i++) {
                    Piece p = r.queue.removeFirst();
                    p.boxAt = PACK_AT;
                    move(w, s, p, END_X, r.clock, 3);
                    p.leaving = true;
                    r.leaving.add(p);
                }
                for (int i = 0; i < r.queue.size(); i++) move(w, s, r.queue.get(i), queueX(i), r.clock, 1);
            } else if (work.shelf > r.shelf && r.queue.size() < Math.min(QUEUE, work.shelf)) {
                // (finished by a step this did not see)
                while (r.queue.size() < Math.min(QUEUE, work.shelf)) r.queue.add(spawn(w, s, queueX(r.queue.size()), goods(c), true));
            }
            r.shelf = work.shelf;
            // ② working: the next batch goes in; it hums and smokes while it is in
            int left = work.batches - work.processed;
            boolean working = left > 0 && m.processing(c);
            if (working && r.inside == null) {
                Piece p = r.waiting != null ? r.waiting : spawn(w, s, WAIT_X, goods(c), false);
                r.waiting = null;
                r.inside = p;
                move(w, s, p, IN_X, r.clock, 2);
            }
            int waitingWanted = left - (r.inside != null ? 1 : 0);
            if (waitingWanted > 0 && r.waiting == null) {
                // the next batch drops out of ①
                Piece p = spawn(w, s, FactoryLayout.INPUT_X + 0.5, goods(c), false);
                r.waiting = p;
                move(w, s, p, WAIT_X, r.clock, 1);
            } else if (waitingWanted <= 0 && r.waiting != null) {
                r.waiting.d.remove();
                r.waiting = null;
            }
            if (working) {
                Location stack = at(w, s, FactoryLayout.PROCESS_X + 0.2, 3.4);
                w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, stack, 1, 0.05, 0.05, 0.05, 0.01);
                if (r.clock % 2 == 0) {
                    Location window = at(w, s, FactoryLayout.PROCESS_X + 0.5, 1.8);
                    w.spawnParticle(Particle.SMALL_FLAME, window, 2, 0.4, 0.2, 0.4, 0.0);
                    w.playSound(window, Sound.BLOCK_BLASTFURNACE_FIRE_CRACKLE, 0.4f, 1.0f);
                }
                if (r.inside != null) shake(r.inside.d, r.clock);
            }
            kiln(c, w, r, working);
        } else {
            kiln(c, w, r, false);
        }
        if (c.stage >= 3) robots(c, w, r, m.line2Runs(c) && c.line2.busy());
        // everything rides at the belt's own speed (its cleats' speed): a steady flow, stopping only at the machines
        for (Piece p : r.all()) {
            if (p.there()) continue;
            double d = p.target - p.x;
            p.x += Math.max(-SPEED, Math.min(SPEED, d));
            if (Math.abs(p.target - p.x) < 1e-6) p.x = p.target;
            if (!Double.isNaN(p.boxAt) && p.x <= p.boxAt) {
                p.boxAt = Double.NaN;
                p.d.setItemStack(new ItemStack(Material.PACKED_MUD));
                look(p.d, 0.42f, false);
            }
            p.d.setTeleportDuration(20);
            p.d.teleport(spot(w, s, p.x));
        }
        // the belt runs as long as a pallet is on the line (like a real line: the goods stop, the belt does not)
        boolean on = work.busy() && !c.paused;
        if (r.belt == null || r.belt != on) {
            swap(c, w, BELT, BELT_RUN, on);
            r.belt = on;
        }
    }

    /** The robot arms swing to and fro (on) or rest at their drawn turn. */
    private void robots(Company c, World w, Run r, boolean on) {
        if (r.arms == null || r.arms.stream().anyMatch(d -> !d.isValid())) {
            r.arms = new ArrayList<>();
            for (Entity e : FactoryBuilder.tagged(w, c.owner, c.site)) {
                if (!(e instanceof ItemDisplay d)) continue;
                ItemStack it = d.getItemStack();
                if (it != null && it.hasItemMeta() && it.getItemMeta().hasItemModel() && ARM.equals(it.getItemMeta().getItemModel())) r.arms.add(d);
            }
            r.armsOn = true;   // set them right once
        }
        if (!on && !r.armsOn) return;
        float base = c.site.yaw(180);   // as FactoryLayout draws them
        for (int i = 0; i < r.arms.size(); i++) {
            ItemDisplay d = r.arms.get(i);
            float swing = on ? ((r.clock + i * 2) % 4 < 2 ? 45 : -45) : 0;
            d.setTeleportDuration(on ? 30 : 10);
            d.setRotation(base + swing, 0);
        }
        r.armsOn = on;
    }

    private void kiln(Company c, World w, Run r, boolean on) {
        if (r.kiln != null && r.kiln == on) return;
        swap(c, w, KILN, KILN_RUN, on);
        r.kiln = on;
    }

    private static double queueX(int i) {
        return QUEUE_X + i * QUEUE_STEP;
    }

    /** A piece rides to lot x (at the belt's speed, a step a second: see step). */
    private static void move(World w, HallLayout.Site s, Piece p, double x, int clock, int seconds) {
        p.target = x;
    }

    /** These pieces of the factory (the belt, the 가공기) show their running model (on) or the still one. */
    private void swap(Company c, World w, NamespacedKey still, NamespacedKey run, boolean on) {
        NamespacedKey want = on ? run : still;
        for (Entity e : FactoryBuilder.tagged(w, c.owner, c.site)) {
            if (!(e instanceof ItemDisplay d)) continue;
            ItemStack it = d.getItemStack();
            if (it == null || !it.hasItemMeta() || !it.getItemMeta().hasItemModel()) continue;
            NamespacedKey k = it.getItemMeta().getItemModel();
            if (!still.equals(k) && !run.equals(k) || want.equals(k)) continue;
            ItemStack shown = it.clone();
            shown.editMeta(meta -> meta.setItemModel(want));
            d.setItemStack(shown);
        }
    }

    private static Piece spawn(World w, HallLayout.Site s, double x, ItemStack goods, boolean finished) {
        return spawnAt(w, s, x, 0, goods, finished);
    }

    /** A piece at lot x, this high over the belt. */
    private static Piece spawnAt(World w, HallLayout.Site s, double x, double up, ItemStack goods, boolean finished) {
        double[] q = s.at(x, BELT_TOP + up, FactoryLayout.LINE_Z + 0.5);
        Location at = new Location(w, q[0], q[1], q[2], s.yaw(FactoryLayout.LINE_YAW), 0);
        ItemDisplay d = w.spawn(at, ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setItemStack(goods);
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            e.setViewRange(0.5f);
            look(e, 0.45f, false);
        });
        if (finished) finished(d);
        return new Piece(d, x);
    }

    /** Out of ② the goods look done: they shine and sit as a neat tray. */
    private static void finished(ItemDisplay d) {
        ItemStack it = d.getItemStack().clone();
        it.editMeta(meta -> meta.setEnchantmentGlintOverride(true));
        d.setItemStack(it);
        look(d, 0.5f, true);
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

    /** A place on the belt (lot x), its top, turned along the line. */
    private static Location spot(World w, HallLayout.Site s, double x) {
        double[] q = s.at(x, BELT_TOP, FactoryLayout.LINE_Z + 0.5);
        return new Location(w, q[0], q[1], q[2], s.yaw(FactoryLayout.LINE_YAW), 0);
    }

    private static Location at(World w, HallLayout.Site s, double x, double y) {
        double[] q = s.at(x, y, FactoryLayout.LINE_Z + 0.5);
        return new Location(w, q[0], q[1], q[2]);
    }

    /** How high the belt's top is over the floor (factory_conveyor at the line's scale). */
    static final double BELT_TOP = 8.75 / 16 * FactoryLayout.LINE_SCALE / FactoryLayout.PROP_SCALE;

    /** What rides: something from the 입고장 (what the line takes), else the job's own look. */
    private static ItemStack goods(Company c) {
        for (String id : c.work.stock.keySet()) {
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
}
