package dev.stsv.economy.factory;

import dev.stsv.economy.hwatu.hall.HallLayout;
import dev.stsv.economy.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The line seen working (README "회사 · 공장"): while a pallet is on the line and the line runs, its conveyor is the
 * running model (factory_conveyor_run: the cleats slide) and the goods ride it from ① to ④: the job's goods to the
 * 가공기 and on to the 포장대, boxes after it, onto the 적재 칸. Displays only, never saved, only while someone is near.
 */
final class FactoryBelt {

    /** How far the goods ride a second (blocks), how often a new one comes (seconds), how near someone must be. */
    private static final double STEP = 1.0, NEAR = 40;
    private static final int EVERY = 2;
    private static final NamespacedKey BELT = new NamespacedKey("economy", "model/factory_conveyor"),
            BELT_RUN = new NamespacedKey("economy", "model/factory_conveyor_run");

    private final FactoryModule m;
    /** a company's key: the goods on its belt (lot x of each), whether its belt shows running, its clock */
    private final Map<UUID, Run> runs = new HashMap<>();

    private static final class Run {
        final List<ItemDisplay> goods = new ArrayList<>();
        final List<Double> at = new ArrayList<>();
        Boolean belt;
        int clock;
        String look;
    }

    FactoryBelt(FactoryModule m) {
        this.m = m;
    }

    /** Once a second. */
    void tick(Iterable<Company> companies) {
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (Company c : companies) {
            seen.add(c.owner);
            Run r = runs.computeIfAbsent(c.owner, k -> new Run());
            World w = c.site == null ? null : Bukkit.getWorld(c.site.world());
            if (w == null || m.isBuilding(c) || !near(c, w)) {
                clearGoods(r);
                r.belt = null;   // looked at again when someone comes
                continue;
            }
            boolean on = m.lineRuns(c);
            if (r.belt == null || r.belt != on) {
                belt(c, w, on);
                r.belt = on;
            }
            if (!on) {
                clearGoods(r);
                continue;
            }
            ride(c, w, r);
        }
        for (UUID u : new ArrayList<>(runs.keySet())) {
            if (!seen.contains(u)) clearGoods(runs.remove(u));
        }
    }

    /** Everything off (the plugin stops). */
    void clearAll() {
        for (Run r : runs.values()) clearGoods(r);
        runs.clear();
    }

    /** A company's goods off (its factory is rebuilt or gone); its belt is looked at again. */
    void reset(UUID owner) {
        Run r = runs.remove(owner);
        if (r != null) clearGoods(r);
    }

    private static void clearGoods(Run r) {
        r.goods.forEach(Entity::remove);
        r.goods.clear();
        r.at.clear();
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

    /** The conveyor pieces show the running model (on) or the still one. */
    private void belt(Company c, World w, boolean on) {
        NamespacedKey want = on ? BELT_RUN : BELT;
        for (Entity e : FactoryBuilder.tagged(w, c.owner, c.site)) {
            if (!(e instanceof ItemDisplay d)) continue;
            ItemStack it = d.getItemStack();
            if (it == null || !it.hasItemMeta() || !it.getItemMeta().hasItemModel()) continue;
            NamespacedKey k = it.getItemMeta().getItemModel();
            if (!BELT.equals(k) && !BELT_RUN.equals(k) || want.equals(k)) continue;
            ItemStack shown = it.clone();
            shown.editMeta(meta -> meta.setItemModel(want));
            d.setItemStack(shown);
        }
    }

    /** The goods ride on a block; one comes on at ① every few seconds; at ④ they go into the pallet. */
    private void ride(Company c, World w, Run r) {
        HallLayout.Site s = c.site;
        double end = FactoryLayout.PALLET_X + 0.9, start = FactoryLayout.INPUT_X + 0.5;
        for (int i = r.goods.size() - 1; i >= 0; i--) {
            ItemDisplay d = r.goods.get(i);
            double x = r.at.get(i) - STEP;
            if (!d.isValid() || x < end) {
                d.remove();
                r.goods.remove(i);
                r.at.remove(i);
                continue;
            }
            r.at.set(i, x);
            boolean boxed = x < FactoryLayout.PACK_X + 0.5;
            if (boxed && d.getItemStack().getType() != Material.BARREL) d.setItemStack(new ItemStack(Material.BARREL));
            d.teleport(spot(w, s, x));
        }
        if (r.clock++ % EVERY != 0) return;
        ItemStack goods = goods(c);
        Location at = spot(w, s, start);
        ItemDisplay d = w.spawn(at, ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setItemStack(goods);
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            e.setTransformation(new Transformation(new Vector3f(0, 0.22f, 0), new Quaternionf(), new Vector3f(0.45f, 0.45f, 0.45f), new Quaternionf()));
            e.setTeleportDuration(20);
            e.setViewRange(0.5f);
        });
        r.goods.add(d);
        r.at.add(start);
    }

    /** A place on the belt (lot x), its top, turned along the line. */
    private static Location spot(World w, HallLayout.Site s, double x) {
        double[] q = s.at(x, BELT_TOP, FactoryLayout.LINE_Z + 0.5);
        return new Location(w, q[0], q[1], q[2], s.yaw(FactoryLayout.LINE_YAW), 0);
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
