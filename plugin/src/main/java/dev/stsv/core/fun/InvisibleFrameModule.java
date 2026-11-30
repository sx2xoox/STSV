package dev.stsv.core.fun;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import dev.stsv.core.STSVPlugin;
import dev.stsv.core.content.CustomItem;
import dev.stsv.core.module.StsvModule;
import dev.stsv.core.util.Lang;
import io.papermc.paper.event.player.PlayerItemFrameChangeEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDropItemEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The invisible item frame (투명 액자 · 투명 발광 액자): custom items on the vanilla frame items (content/stsv/items/frames.yml,
 * crafted from a frame and a glass pane: recipes/frames.yml). A frame hung from one is tagged ({@link #TAG}); while it holds
 * something its frame is hidden ({@link ItemFrame#setVisible}), while empty it shows so it can be found and taken down.
 * Broken, it drops the same custom item again (the vanilla drop is swapped, so creative mode, doEntityDrops and the held
 * item's own drop stay vanilla). Optional: sneak-right-click a filled normal frame with a glass pane to make it one.
 * Land protection runs before all of this (LOW priority cancels; everything here ignores cancelled events).
 */
public final class InvisibleFrameModule implements StsvModule, Listener {

    public static final String FRAME_ITEM = "stsv:invisible_frame";
    public static final String GLOW_FRAME_ITEM = "stsv:invisible_glow_frame";
    /** Marks a hung frame as an invisible one (on the entity). */
    public static final NamespacedKey TAG = new NamespacedKey("stsv", "invisible_frame");

    private STSVPlugin plugin;
    /** Frames breaking this tick: their first plain frame drop is swapped for ours. */
    private final Set<UUID> breaking = new HashSet<>();

    @Override
    public String id() {
        return "invisible-frame";
    }

    @Override
    public void enable(STSVPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (World w : Bukkit.getWorlds()) for (ItemFrame f : w.getEntitiesByClass(ItemFrame.class)) refresh(f);
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(this);
        breaking.clear();
    }

    // ------------------------------------------------------------------------------------------
    // Pure rules
    // ------------------------------------------------------------------------------------------

    /** An invisible frame shows only while empty (so it can be found and taken down). */
    static boolean visible(boolean holdsItem) {
        return !holdsItem;
    }

    /** The custom item a (glow) frame is made from and drops. */
    static String itemId(boolean glow) {
        return glow ? GLOW_FRAME_ITEM : FRAME_ITEM;
    }

    /** Whether a drop of a breaking invisible frame is the frame itself (vanilla's plain frame item), not what it held. */
    static boolean isFrameDrop(Material drop, boolean glow, boolean customItem) {
        return !customItem && drop == (glow ? Material.GLOW_ITEM_FRAME : Material.ITEM_FRAME);
    }

    // ------------------------------------------------------------------------------------------

    public static boolean tagged(Entity en) {
        return en instanceof ItemFrame f && f.getPersistentDataContainer().has(TAG);
    }

    /** The item an invisible frame is taken down as (for land logs and undo), or null for any other entity. */
    public static ItemStack itemOf(Entity en) {
        if (!tagged(en)) return null;
        STSVPlugin core = STSVPlugin.get();
        if (core == null || core.content() == null) return null;
        return core.content().item(itemId(en instanceof GlowItemFrame)).map(i -> i.create(1)).orElse(null);
    }

    private Optional<String> customId(ItemStack stack) {
        return plugin.content().itemOf(stack).map(CustomItem::key).map(NamespacedKey::asString);
    }

    private static boolean holds(ItemFrame f) {
        ItemStack it = f.getItem();
        return it != null && !it.isEmpty();
    }

    private static void refresh(ItemFrame f) {
        if (!f.isValid() || !tagged(f)) return;
        boolean v = visible(holds(f));
        if (f.isVisible() != v) f.setVisible(v);
    }

    /** After the event has run its course (the item is in or out by then). */
    private void refreshLater(Entity en) {
        if (en instanceof ItemFrame f && tagged(f)) Bukkit.getScheduler().runTask(plugin, () -> refresh(f));
    }

    // ------------------------------------------------------------------------------------------
    // Hanging one up, putting things in and taking them out
    // ------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(HangingPlaceEvent e) {
        if (!(e.getEntity() instanceof ItemFrame f)) return;
        Optional<String> id = customId(e.getItemStack());
        if (id.isEmpty() || !id.get().equals(itemId(f instanceof GlowItemFrame))) return;
        f.getPersistentDataContainer().set(TAG, PersistentDataType.BYTE, (byte) 1);
        refresh(f);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFrameChange(PlayerItemFrameChangeEvent e) {
        refreshLater(e.getItemFrame());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent e) {
        refreshLater(e.getRightClicked());
    }

    /** Hits (players, arrows, explosions) knock the item out. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        refreshLater(e.getEntity());
    }

    /** Chunk loads and spawns: set right whatever changed it meanwhile (commands, other plugins). */
    @EventHandler
    public void onAdd(EntityAddToWorldEvent e) {
        refreshLater(e.getEntity());
    }

    // ------------------------------------------------------------------------------------------
    // Taking it down: it drops as itself
    // ------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(HangingBreakEvent e) {
        if (!tagged(e.getEntity())) return;
        UUID id = e.getEntity().getUniqueId();
        breaking.add(id);
        Bukkit.getScheduler().runTask(plugin, () -> breaking.remove(id));   // no drop came (creative, doEntityDrops off)
    }

    /** Vanilla drops the frame first (a plain frame item), then what it held: only the first is swapped. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(EntityDropItemEvent e) {
        Entity en = e.getEntity();
        if (!breaking.contains(en.getUniqueId())) return;
        Item drop = e.getItemDrop();
        ItemStack stack = drop.getItemStack();
        boolean glow = en instanceof GlowItemFrame;
        if (!isFrameDrop(stack.getType(), glow, plugin.content().itemOf(stack).isPresent())) return;
        breaking.remove(en.getUniqueId());
        plugin.content().item(itemId(glow)).ifPresent(i -> drop.setItemStack(i.create(stack.getAmount())));
    }

    // ------------------------------------------------------------------------------------------
    // Making a hung normal frame invisible: sneak + right-click it with a glass pane
    // ------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onConvert(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !(e.getRightClicked() instanceof ItemFrame f)) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!p.isSneaking() || hand.getType() != Material.GLASS_PANE || plugin.content().itemOf(hand).isPresent()) return;
        // only a plain frame of nobody's: not ours already, not fixed or hidden, no other module's tag (easels, ...)
        if (!holds(f) || f.isFixed() || !f.isVisible() || !f.getPersistentDataContainer().isEmpty()) return;
        if (!plugin.getConfig().getBoolean("invisible-frame.convert-with-pane")) return;
        e.setCancelled(true);                                   // no turning the item this click
        if (p.getGameMode() != GameMode.CREATIVE) hand.setAmount(hand.getAmount() - 1);
        f.getPersistentDataContainer().set(TAG, PersistentDataType.BYTE, (byte) 1);
        refresh(f);
        f.getWorld().playSound(f.getLocation(), Sound.BLOCK_GLASS_PLACE, 0.7f, 1.3f);
        p.sendActionBar(Lang.mm("invisible-frame.converted"));
    }
}
