package dev.stsv.economy.store;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

/**
 * The work vest over whatever the worker wore in the chest slot (편의점 점검 3-8): what was there goes INSIDE the vest item
 * (its bytes in the vest's data) while the vest is on, and comes back when the vest is taken away — at clock-out, a quit, a
 * death (the drops get it instead of the vest), or the next join after a crash. It never sits anywhere else, so a server
 * stopping mid-shift cannot lose it, and a vest swapped for another (night, a new rank) carries it on.
 */
final class StoreVest {

    /** On a store vest: the chest piece it stands in for (ItemStack bytes). */
    static final NamespacedKey OWN = new NamespacedKey("economy", "store_own_chest");

    private StoreVest() {}

    /** The vest on: the chest piece worn now goes inside it (or, when a store vest is on already, what that one keeps). */
    static void wear(PlayerInventory inv, ItemStack vest) {
        ItemStack now = inv.getChestplate();
        byte[] keep = null;
        if (StoreModule.isTool(now)) keep = kept(now);
        else if (now != null && !now.getType().isAir()) keep = now.serializeAsBytes();
        if (keep != null) {
            byte[] k = keep;
            vest.editMeta(m -> m.getPersistentDataContainer().set(OWN, PersistentDataType.BYTE_ARRAY, k));
        }
        inv.setChestplate(vest);
    }

    /** The chest piece a store vest keeps, or null. */
    static ItemStack own(ItemStack vest) {
        byte[] b = kept(vest);
        if (b == null) return null;
        try {
            return ItemStack.deserializeBytes(b);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static byte[] kept(ItemStack it) {
        if (it == null || it.getType().isAir() || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(OWN, PersistentDataType.BYTE_ARRAY);
    }
}
