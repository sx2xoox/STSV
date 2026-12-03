package dev.stsv.economy.assets;

import dev.stsv.economy.accessory.Accessory;
import dev.stsv.economy.accessory.AccessoryModule;
import dev.stsv.economy.accessory.AccessorySpec;
import dev.stsv.economy.util.Items;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BundleContents;
import io.papermc.paper.datacomponent.item.ItemContainerContents;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;

/**
 * Turns items into {@link Assets.Line}s with their value. Works on copies the module owns (cloned on the main thread, or
 * just read from bytes), so it runs on the assets thread. What it finds on the way is collected: the cheques (their face
 * value comes from the database afterwards, {@link #resolveCheques}) and the accessory bags (their contents are read by
 * serial).
 *
 * <p>Accessories (no shop price) are estimated: the gold their enhance steps cost (accessories.yml enhance.steps × the grade's
 * enhance factor, every step up to the current +N, failures not counted) + their 재련 count × the grade's refine cost + what
 * dismantling would give (장신구 조각, 단련석) at those items' shop price. A lower bound of what was put in, not a market price.
 */
public final class ItemLines {

    public static final String CHEQUE = "stsv:cheque";
    static final NamespacedKey CHEQUE_ID = new NamespacedKey("stsv", "cheque");
    static final NamespacedKey STORE_KEPT = new NamespacedKey("economy", "store_own_chest");

    private final ToDoubleFunction<String> unit;
    private final AccessorySpec spec;
    /** cheque ids seen */
    public final Set<String> cheques = new java.util.LinkedHashSet<>();
    /** accessory bag serials seen (worn or carried) */
    public final Set<UUID> bags = new java.util.LinkedHashSet<>();

    public ItemLines(ToDoubleFunction<String> unit, AccessorySpec spec) {
        this.unit = unit;
        this.spec = spec;
    }

    public List<Assets.Line> lines(Collection<ItemStack> items) {
        List<Assets.Line> out = new ArrayList<>();
        for (ItemStack it : items) {
            Assets.Line l = line(it, 0);
            if (l != null) out.add(l);
        }
        return out;
    }

    public List<Assets.Line> lines(ItemStack[] items) {
        return lines(items == null ? List.of() : java.util.Arrays.asList(items));
    }

    /** One stack (null for nothing). depth 0: what it holds counts too; depth 1: only the stack itself. */
    public Assets.Line line(ItemStack it, int depth) {
        if (it == null || it.isEmpty()) return null;
        String key;
        try {
            key = Items.key(it);
        } catch (RuntimeException e) {
            key = it.getType().getKey().asString();
        }
        String name = name(it, key);
        int n = it.getAmount();
        if (Items.trial(it)) return new Assets.Line(key, name + " (체험용)", n, 0, 0, List.of(), it);
        String cheque = it.hasItemMeta() ? it.getItemMeta().getPersistentDataContainer().get(CHEQUE_ID, PersistentDataType.STRING) : null;
        if (cheque != null) {
            cheques.add(cheque);
            return new Assets.Line(CHEQUE, "수표", n, 0, 0, List.of(), it);
        }
        Accessory acc = AccessoryModule.read(it);
        if (acc != null) {
            if ("bag".equals(acc.effect)) bags.add(acc.serial);
            return new Assets.Line(key, name, n, 0, accessoryValue(acc) * n, List.of(), it);
        }
        List<Assets.Line> inside = depth == 0 ? inside(it) : List.of();
        return new Assets.Line(key, name, n, Math.max(0, unit.applyAsDouble(key)), 0, inside, it);
    }

    private List<Assets.Line> inside(ItemStack it) {
        List<ItemStack> in = new ArrayList<>();
        try {
            ItemContainerContents c = it.getData(DataComponentTypes.CONTAINER);
            if (c != null) in.addAll(c.contents());
            BundleContents b = it.getData(DataComponentTypes.BUNDLE_CONTENTS);
            if (b != null) in.addAll(b.contents());
            if (it.hasItemMeta()) {
                byte[] kept = it.getItemMeta().getPersistentDataContainer().get(STORE_KEPT, PersistentDataType.BYTE_ARRAY);
                if (kept != null) in.add(ItemStack.deserializeBytes(kept));   // 편의점 조끼: the chest piece it stands in for
            }
        } catch (RuntimeException e) {
            return List.of();
        }
        List<Assets.Line> out = new ArrayList<>();
        for (ItemStack x : in) {
            Assets.Line l = line(x, 1);
            if (l != null) out.add(l);
        }
        return out;
    }

    /** The estimate of one accessory (see the class comment). 0 when its grade is unknown. */
    public long accessoryValue(Accessory a) {
        if (spec == null) return 0;
        AccessorySpec.Grade g = spec.grades().get(a.grade);
        if (g == null) return 0;
        long v = 0;
        for (int to = 1; to <= Math.min(a.enhance, spec.steps().size()); to++) v += spec.enhanceCost(g, to);
        v += (long) a.refines * g.refine();
        v += Math.round(spec.dismantleFragments(g) * Math.max(0, unit.applyAsDouble(spec.fragmentItem())));
        v += Math.round(spec.dismantleStones(g, a.enhance) * Math.max(0, unit.applyAsDouble(spec.stone())));
        return v;
    }

    static String name(ItemStack it, String key) {
        try {
            if (key.startsWith("minecraft:") && !(it.hasItemMeta() && it.getItemMeta().hasCustomName())) {
                String ko = Items.koName(key.substring("minecraft:".length()));
                if (ko != null) return ko;
            }
            return Items.plainName(it);
        } catch (RuntimeException e) {
            return key;
        }
    }

    /** The cheque lines with their face value (uncashed only; a cashed or unknown cheque is worth 0). */
    public static List<Assets.Line> resolveCheques(List<Assets.Line> lines, Map<String, Long> faces) {
        List<Assets.Line> out = new ArrayList<>(lines.size());
        for (Assets.Line l : lines) {
            List<Assets.Line> in = l.inside().isEmpty() ? l.inside() : resolveCheques(l.inside(), faces);
            long extra = l.extra();
            if (CHEQUE.equals(l.key()) && l.item() instanceof ItemStack it && it.hasItemMeta()) {
                String id = it.getItemMeta().getPersistentDataContainer().get(CHEQUE_ID, PersistentDataType.STRING);
                extra = id == null ? 0 : faces.getOrDefault(id, 0L) * l.count();
            }
            out.add(new Assets.Line(l.key(), l.name(), l.count(), l.unit(), extra, in, l.item()));
        }
        return out;
    }
}
