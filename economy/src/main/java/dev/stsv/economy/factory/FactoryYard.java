package dev.stsv.economy.factory;

import dev.stsv.core.util.Text;
import dev.stsv.economy.hwatu.hall.HallLayout;
import dev.stsv.economy.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What piles up in a factory, seen (README "회사 · 공장"): the 입고장's goods as piles (higher the more there is) with
 * their name and count over each, the 직원's pallets in the 적재 임시 보관, the finished pallets in the open 출하 물품
 * yard (each spot three high), the boxes on lines 2 and 3's pallet spots, and the forklift in its bay when nobody drives
 * it. Displays only, never saved, only while someone is near; drawn again when what they show changes.
 */
final class FactoryYard {

    private static final double NEAR = 56;

    private final FactoryModule m;
    private final Map<UUID, Map<String, List<Entity>>> shown = new HashMap<>();
    private final Map<UUID, Map<String, String>> sigs = new HashMap<>();

    FactoryYard(FactoryModule m) {
        this.m = m;
    }

    /** Once a second. */
    void tick(Iterable<Company> companies) {
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (Company c : companies) {
            seen.add(c.owner);
            World w = c.site == null ? null : Bukkit.getWorld(c.site.world());
            if (w == null || m.isBuilding(c) || !m.standing(c) || !near(c, w)) {
                reset(c.owner);
                continue;
            }
            Map<String, List<Entity>> parts = shown.computeIfAbsent(c.owner, k -> new HashMap<>());
            Map<String, String> was = sigs.computeIfAbsent(c.owner, k -> new HashMap<>());
            for (String part : PARTS) {
                String sig = sig(c, part);
                List<Entity> now = parts.get(part);
                if (now != null && sig.equals(was.get(part)) && now.stream().allMatch(Entity::isValid)) continue;
                if (now != null) for (Entity e : now) if (e.isValid()) e.remove();
                parts.put(part, draw(c, w, part));
                was.put(part, sig);
            }
        }
        for (UUID u : new ArrayList<>(shown.keySet())) if (!seen.contains(u)) reset(u);
    }

    /** Something it shows changed: nothing to do (each part sees its own change at the next tick and only it is drawn again). */
    void refresh(Company c) {}

    void reset(UUID owner) {
        Map<String, List<Entity>> l = shown.remove(owner);
        sigs.remove(owner);
        if (l != null) for (List<Entity> part : l.values()) for (Entity e : part) if (e.isValid()) e.remove();
    }

    void clearAll() {
        for (UUID u : new ArrayList<>(shown.keySet())) reset(u);
    }

    boolean near(Company c, World w) {
        double[] mid = c.site.at(8, 0, 24);
        if (!w.isChunkLoaded((int) Math.floor(mid[0]) >> 4, (int) Math.floor(mid[2]) >> 4)) return false;
        for (Player p : w.getPlayers()) {
            double dx = p.getX() - mid[0], dz = p.getZ() - mid[2];
            if (dx * dx + dz * dz < NEAR * NEAR) return true;
        }
        return false;
    }

    /** The 입고장's piles: the goods there, most first (as many as there are places). */
    private static List<Map.Entry<String, Integer>> piles(Company c) {
        List<Map.Entry<String, Integer>> l = new ArrayList<>(c.work.stock.entrySet());
        l.sort(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()));
        return l.size() > FactoryLayout.STOCK_SLOTS.size() ? l.subList(0, FactoryLayout.STOCK_SLOTS.size()) : l;
    }

    /** The parts drawn, each again only when what it shows changed (a pallet moved redraws its pile, not the yard). */
    private static final String[] PARTS = {"stock", "hold", "pile", "rack", "lines", "forks"};

    private String sig(Company c, String part) {
        StringBuilder b = new StringBuilder();
        switch (part) {
            case "stock" -> {
                for (Map.Entry<String, Integer> e : piles(c)) b.append(e.getKey()).append('=').append(e.getValue()).append(',');
                b.append(c.work.stock.size());
            }
            case "hold" -> b.append(less(c.hold, m.haul.away(c)));
            case "pile" -> b.append(c.pile);
            case "rack" -> b.append(c.work.rack);
            case "lines" -> {
                for (int line = 2; line <= FactoryLayout.lines(c.stage); line++) {
                    FactoryWork w = c.line(line);
                    b.append('|').append(w.busy() ? w.levels(m.spec().work().boxesPerBatch()) + (w.full() ? "f" : "") + w.loaded : "-");
                }
            }
            default -> b.append(m.carriedNow(c)).append(m.haul.busy(c, 1)).append(m.haul.busy(c, 2)).append(m.haul.busy(c, 3)).append(c.stage);
        }
        return b.toString();
    }

    private List<Entity> draw(Company c, World w, String part) {
        return switch (part) {
            case "stock" -> drawStock(c, w);
            case "hold" -> drawHold(c, w);
            case "pile" -> drawPile(c, w);
            case "rack" -> drawRack(c, w);
            case "lines" -> drawLines(c, w);
            default -> drawForks(c, w);
        };
    }

    /** 입고장: a pile of crates as high as there is of it, the thing itself on top, its name and count over it. */
    private List<Entity> drawStock(Company c, World w) {
        List<Entity> out = new ArrayList<>();
        HallLayout.Site s = c.site;
        float yaw = s.yaw(0);
        // 입고장: a pile of crates as high as there is of it, the thing itself on top, its name and count over it
        List<Map.Entry<String, Integer>> piles = piles(c);
        BlockData crate = Bukkit.createBlockData(switch (c.job) {
            case "farmer" -> "minecraft:hay_block";
            case "miner", "blacksmith" -> "minecraft:barrel[facing=up]";
            default -> "minecraft:barrel[facing=up]";
        });
        for (int i = 0; i < piles.size(); i++) {
            double[] slot = FactoryLayout.STOCK_SLOTS.get(i);
            String id = piles.get(i).getKey();
            int n = piles.get(i).getValue();
            int levels = n <= 32 ? 1 : n <= 128 ? 2 : n <= 512 ? 3 : 4;
            Location base = loc(w, s, slot[0], 0, slot[1], yaw);
            for (int lv = 0; lv < levels; lv++) {
                float y = lv * 0.42f;
                float shrink = lv * 0.12f;
                out.add(block(w, base, crate, new Vector3f(-1.05f + shrink, y, -0.6f + shrink / 2), new Vector3f(2.1f - shrink * 2, 0.4f, 1.2f - shrink)));
            }
            ItemStack it = Items.create(id, 1).orElse(new ItemStack(Material.PAPER));
            Location top = loc(w, s, slot[0], levels * 0.42 + 0.3, slot[1], yaw);
            out.add(w.spawn(top, ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setItemStack(it);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                d.setBillboard(Display.Billboard.VERTICAL);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.9f, 0.9f, 0.9f), new Quaternionf()));
                d.setViewRange(0.5f);
            }));
            String text = Items.mmName(id) + " <white>×" + String.format("%,d", n);
            Location label = loc(w, s, slot[0], levels * 0.42 + 0.95, slot[1], yaw);
            out.add(w.spawn(label, TextDisplay.class, d -> {
                d.setPersistent(false);
                d.text(Text.mm(text));
                d.setBillboard(Display.Billboard.CENTER);
                d.setBackgroundColor(Color.fromARGB(0x88, 0, 0, 0));
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.55f, 0.55f, 0.55f), new Quaternionf()));
                d.setViewRange(0.3f);
            }));
        }
        if (c.work.stock.size() > piles.size()) {
            int more = c.work.stock.size() - piles.size();
            Location at = loc(w, s, (FactoryLayout.STOCK_X0 + FactoryLayout.STOCK_X1 + 1) / 2.0, 2.4, FactoryLayout.STOCK_Z0 - 0.6, yaw);
            out.add(w.spawn(at, TextDisplay.class, d -> {
                d.setPersistent(false);
                d.text(Text.mm("<gray>외 " + more + "종"));
                d.setBillboard(Display.Billboard.CENTER);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.6f, 0.6f, 0.6f), new Quaternionf()));
                d.setViewRange(0.3f);
            }));
        }
        return out;
    }

    /** 적재 임시 보관: its pallets stacked (not those a 직원 is moving). */
    private List<Entity> drawHold(Company c, World w) {
        List<Entity> out = new ArrayList<>();
        HallLayout.Site s = c.site;
        float yaw = s.yaw(0);
        stack(out, w, s, yaw, list(less(c.hold, m.haul.away(c))), FactoryLayout.HOLD_SLOTS, FactoryLayout.HOLD_HIGH);
        return out;
    }

    /** 1번 라인 ④: the finished pallets waiting either side of the scale. */
    private List<Entity> drawPile(Company c, World w) {
        List<Entity> out = new ArrayList<>();
        HallLayout.Site s = c.site;
        stack(out, w, s, s.yaw(0), list(c.pile), FactoryLayout.PILE_SLOTS, FactoryLayout.PILE_HIGH);
        return out;
    }

    /** 출하 물품: the finished pallets, stacked. */
    private List<Entity> drawRack(Company c, World w) {
        List<Entity> out = new ArrayList<>();
        HallLayout.Site s = c.site;
        float yaw = s.yaw(0);
        stack(out, w, s, yaw, list(c.work.rack), FactoryLayout.YARD_SLOTS, FactoryLayout.YARD_HIGH);
        return out;
    }

    /** Lines 2 and 3: the boxes packed so far on their pallet spots, or the finished pallet. */
    private List<Entity> drawLines(Company c, World w) {
        List<Entity> out = new ArrayList<>();
        HallLayout.Site s = c.site;
        float yaw = s.yaw(0);
        for (int line = 2; line <= FactoryLayout.lines(c.stage); line++) {
            FactoryWork lw = c.line(line);
            if (!lw.busy()) continue;
            HallLayout.Point pt = FactoryLayout.palletPoint(line);
            Location at = loc(w, s, pt.x(), pt.y(), pt.z(), yaw);
            if (lw.full() && lw.loaded != null) {
                out.add(pallet(w, at, model(FactorySpec.palletId(c.job, lw.loaded, 1)), 0));
                continue;
            }
            int levels = lw.levels(m.spec().work().boxesPerBatch());
            if (levels == 0) continue;
            out.add(block(w, at, Material.OAK_SLAB.createBlockData(), new Vector3f(-0.5f, 0, -0.5f), new Vector3f(1, 1, 1)));
            BlockData box = Bukkit.createBlockData("minecraft:barrel[facing=up]");
            for (int i = 0; i < levels; i++) {
                float y = 0.5f + i * 0.27f;
                out.add(block(w, at, box, new Vector3f(-0.42f, y, -0.42f), new Vector3f(0.84f, 0.26f, 0.84f)));
            }
        }
        return out;
    }

    /** The forklifts standing at their places. */
    private List<Entity> drawForks(Company c, World w) {
        List<Entity> out = new ArrayList<>();
        HallLayout.Site s = c.site;
        float yaw = s.yaw(0);
        // lines 2 and 3's forklifts beside their ④ (not while their 직원 drive them)
        for (int line = 2; line <= FactoryLayout.lines(c.stage); line++) {
            if (m.haul.busy(c, line)) continue;
            var fork = Items.create("economy:factory_forklift", 1);
            if (fork.isEmpty()) break;
            double[] p = FactoryHaul.park(line);
            Location at = loc(w, s, p[0], 0, p[1], s.yaw(180));
            out.add(w.spawn(at, ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setItemStack(fork.get());
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(2, 2, 2), new Quaternionf()));
                d.setViewRange(0.6f);
            }));
        }
        // the forklift in its bay (not while someone drives it, the boss or a 직원)
        if (!m.carriedNow(c) && !m.haul.busy(c, 1)) {
            var fork = Items.create("economy:factory_forklift", 1);
            if (fork.isPresent()) {
                Location at = loc(w, s, (FactoryLayout.FORK_X0 + FactoryLayout.FORK_X1 + 1) / 2.0, 0, (FactoryLayout.AISLE_Z0 + FactoryLayout.AISLE_Z1 + 1) / 2.0,
                        s.yaw(180));
                out.add(w.spawn(at, ItemDisplay.class, d -> {
                    d.setPersistent(false);
                    d.setItemStack(fork.get());
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                    d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(2, 2, 2), new Quaternionf()));
                    d.setViewRange(0.6f);
                }));
                // its seat: right-click to get on (FactoryModule.onForklift)
                out.add(w.spawn(at, org.bukkit.entity.Interaction.class, it -> {
                    it.setPersistent(false);
                    it.setInteractionWidth(2.2f);
                    it.setInteractionHeight(2.0f);
                    it.setResponsive(true);
                    it.getPersistentDataContainer().set(FactoryModule.FORK_KEY, org.bukkit.persistence.PersistentDataType.STRING, c.owner.toString());
                }));
            }
        }
        return out;
    }


    /**
     * Pallets (ids, one an entry) on places: the floor first, row by row, then a second layer on top of the first, and so
     * on up to high; each stands right on the one under it (its model's own height, HEIGHTS).
     */
    private void stack(List<Entity> out, World w, HallLayout.Site s, float yaw, List<String> ids, List<double[]> slots, int high) {
        int most = slots.size() * high;
        float[] top = new float[slots.size()];
        for (int i = 0; i < Math.min(most, ids.size()); i++) {
            int j = i % slots.size();
            double[] slot = slots.get(j);
            String model = model(ids.get(i));
            out.add(pallet(w, loc(w, s, slot[0], 0, slot[1], yaw), model, top[j]));
            top[j] += HEIGHTS.getOrDefault(model, 16f) / 16f;
        }
    }

    /** How high each pallet model stands (px, 16 a block: the top of its bbmodel; FactoryTest checks them). */
    static final Map<String, Float> HEIGHTS = heights(
            "pallet_alchemist_basic", 11.10, "pallet_alchemist_high", 10.40, "pallet_alchemist_l", 15.00, "pallet_alchemist_m", 11.00,
            "pallet_alchemist_mid", 9.80, "pallet_alchemist_s", 6.80, "pallet_blacksmith_basic", 15.60, "pallet_blacksmith_high", 13.51,
            "pallet_blacksmith_l", 16.24, "pallet_blacksmith_m", 12.24, "pallet_blacksmith_mid", 12.50, "pallet_blacksmith_s", 8.24,
            "pallet_cook_basic", 12.60, "pallet_cook_high", 10.90, "pallet_cook_l", 14.70, "pallet_cook_m", 10.70,
            "pallet_cook_mid", 10.70, "pallet_cook_s", 6.54, "pallet_farmer_basic", 11.10, "pallet_farmer_high", 15.90,
            "pallet_farmer_l", 16.38, "pallet_farmer_m", 11.82, "pallet_farmer_mid", 8.20, "pallet_farmer_s", 8.38,
            "pallet_fisher_basic", 12.90, "pallet_fisher_high", 7.70, "pallet_fisher_l", 14.90, "pallet_fisher_m", 10.90,
            "pallet_fisher_mid", 13.30, "pallet_fisher_s", 6.90, "pallet_miner_basic", 15.50, "pallet_miner_high", 14.50,
            "pallet_miner_l", 16.10, "pallet_miner_m", 12.10, "pallet_miner_mid", 10.40, "pallet_miner_s", 8.10);

    private static Map<String, Float> heights(Object... kv) {
        Map<String, Float> m = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).floatValue());
        return Map.copyOf(m);
    }

    /** counts less what is away (never below 0) */
    private static Map<String, Integer> less(Map<String, Integer> counts, Map<String, Integer> away) {
        if (away.isEmpty()) return counts;
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            int n = e.getValue() - away.getOrDefault(e.getKey(), 0);
            if (n > 0) out.put(e.getKey(), n);
        }
        return out;
    }

    private static List<String> list(Map<String, Integer> counts) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : counts.entrySet()) for (int i = 0; i < Math.min(e.getValue(), 64); i++) out.add(e.getKey());
        return out;
    }

    /** A pallet id's 3D model (models/factory_pallets.py: one per job and size, whatever the quality). */
    private static String model(String palletId) {
        FactorySpec.Pallet pl = FactorySpec.pallet(palletId);
        String id = pl == null ? palletId : FactorySpec.palletId(pl.job(), pl.size(), 1);
        return id.substring(id.indexOf(':') + 1, id.length() - 2);
    }

    private static ItemDisplay pallet(World w, Location at, String model, float lift) {
        ItemStack shown = new ItemStack(Material.PAPER);
        shown.editMeta(meta -> meta.setItemModel(new NamespacedKey("economy", "model/" + model)));
        return w.spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(shown);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTransformation(new Transformation(new Vector3f(0, 0.5f + lift, 0), new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf()));
            d.setViewRange(0.6f);
        });
    }

    private static BlockDisplay block(World w, Location at, BlockData data, Vector3f from, Vector3f size) {
        return w.spawn(at, BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(data);
            d.setTransformation(new Transformation(from, new Quaternionf(), size, new Quaternionf()));
            d.setViewRange(0.5f);
        });
    }

    private static Location loc(World w, HallLayout.Site s, double x, double y, double z, float yaw) {
        double[] q = s.at(x, y, z);
        return new Location(w, q[0], q[1], q[2], yaw, 0);
    }
}
