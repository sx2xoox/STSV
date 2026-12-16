package dev.stsv.core.furniture;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * Logic attached to furniture through "furniture.behavior" in items.yml.
 * Registered by modules: {@code plugin.furniture().registerBehavior("stsv:smelter", new SmelterBehavior())}.
 */
public interface FurnitureBehavior {

    default void onPlace(Player player, Furniture furniture) {}

    /**
     * Placed from this stack (still in the player's hand: it is used up after this returns), for state
     * the item carries, e.g. an upgrade level kept when the furniture was picked up.
     */
    default void onPlace(Player player, Furniture furniture, ItemStack from) {
        onPlace(player, furniture);
    }

    /**
     * The item that drops when the furniture is broken (called before {@link #onBreak}); null drops nothing.
     * Default: the plain item.
     */
    default ItemStack drop(Furniture furniture, ItemStack item) {
        return item;
    }

    default void onInteract(Player player, Furniture furniture) {}

    /**
     * A left-click on the piece. True = the behavior used the hit (e.g. a hammer strike on the 강화대): it then neither counts
     * towards breaking the piece nor makes the hit sound and crumbs. False (default) = the usual hit, and a second hit breaks.
     */
    default boolean onHit(Player player, Furniture furniture) {
        return false;
    }

    default void onBreak(Player player, Furniture furniture) {}

    /**
     * The item's footprint grew (its cells were redrawn bigger) and a piece placed before is about to take these new
     * cells (all empty or replaceable, no other furniture). False keeps it on its old cells (e.g. the new ones are not
     * its owner's land); it is asked again the next time the piece loads.
     */
    default boolean mayGrow(Furniture furniture, List<Block> cells) {
        return true;
    }
}
