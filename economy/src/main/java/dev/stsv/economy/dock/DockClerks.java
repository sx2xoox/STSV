package dev.stsv.economy.dock;

import dev.stsv.core.util.Text;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.core.util.Lang;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The people at the counters (README "하역장" · "출발 터미널"): a 터미널 직원 beside every terminal's inspection bay and a
 * 하역장 직원 at every dock's unloading zone, standing next to the old counter block. A right-click on them is what the
 * counter block did (which still works: old habits, and a dock whose clerk cannot stand). They are mannequins that are
 * never saved: there only while someone is near ({@link #NEAR}), so docks built before them have them too and nothing is
 * left behind. The floating name of a dock built before them is rewritten to tell of the clerk.
 */
public final class DockClerks implements Listener {

    /** A clerk's mark: "t:name" (a terminal's) or "d:name" (a dock's). */
    static final NamespacedKey KEY = new NamespacedKey("economy", "dock_clerk");
    /** How near someone must be for a clerk to stand there (blocks). */
    static final double NEAR = 56;
    /** Where they stand, in the dock's own coordinates (block right, forward): between the counter and the bay / zone. */
    static final int[] TERMINAL_AT = {-5, 11}, DOCK_AT = {-8, 4};
    static final String TERMINAL_SKIN = "economy:entity/bus/clerk_terminal", DOCK_SKIN = "economy:entity/bus/clerk_dock";

    private final EcoPlugin eco;
    private final DockModule docks;
    private final Map<String, Mannequin> shown = new HashMap<>();
    private final Set<String> relabelled = new HashSet<>();

    DockClerks(EcoPlugin eco, DockModule docks) {
        this.eco = eco;
        this.docks = docks;
    }

    /** Every second: a clerk wherever someone is near, none elsewhere. */
    void tick(Collection<Dock> terminals, Collection<Dock> all) {
        Set<String> open = new HashSet<>();
        for (Dock t : terminals) look("t:" + t.name(), t, TERMINAL_AT, TERMINAL_SKIN, "terminal.clerk-name", open);
        for (Dock d : all) look("d:" + d.name(), d, DOCK_AT, DOCK_SKIN, "dock.clerk-name", open);
        shown.entrySet().removeIf(e -> {
            if (open.contains(e.getKey()) && e.getValue().isValid()) return false;
            if (e.getValue().isValid()) e.getValue().remove();
            return true;
        });
    }

    private void look(String id, Dock d, int[] at, String skin, String nameKey, Set<String> open) {
        World w = Bukkit.getWorld(d.world());
        if (w == null) return;
        double[] p = d.at(at[0] + 0.5, 0, at[1] + 0.5);
        if (!w.isChunkLoaded((int) Math.floor(p[0]) >> 4, (int) Math.floor(p[2]) >> 4)) return;
        boolean near = false;
        for (Player pl : w.getPlayers()) {
            Location l = pl.getLocation();
            double dx = l.getX() - p[0], dz = l.getZ() - p[2];
            if (dx * dx + dz * dz <= NEAR * NEAR) {
                near = true;
                break;
            }
        }
        if (!near) return;
        open.add(id);
        Mannequin m = shown.get(id);
        if (m != null && m.isValid()) return;
        // on the ground there (something put in the way: on top of it, a few blocks at most)
        int bx = (int) Math.floor(p[0]), bz = (int) Math.floor(p[2]), by = (int) Math.floor(p[1]);
        int up = 0;
        while (up < 3 && !w.getBlockAt(bx, by + up, bz).isPassable()) up++;
        if (!w.getBlockAt(bx, by + up, bz).isPassable()) return;
        // facing the bay (the dock's right: a quarter turn from the way it looks)
        Location loc = new Location(w, p[0], by + up, p[2], Dock.yaw(d.facing()) + 90, 0);
        Mannequin made = w.spawn(loc, Mannequin.class, x -> {
            x.setPersistent(false);
            x.setInvulnerable(true);
            x.setGravity(false);
            x.setSilent(true);
            x.setImmovable(true);
            x.setCollidable(false);
            x.setRemoveWhenFarAway(false);
            x.customName(Text.mm(Lang.raw(nameKey)));
            x.setCustomNameVisible(true);
            x.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, id);
            try {
                x.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile().name("stsv_clerk")
                        .skinPatch(sp -> sp.body(net.kyori.adventure.key.Key.key(skin))
                                .model(org.bukkit.profile.PlayerTextures.SkinModel.CLASSIC)).build());
            } catch (RuntimeException e) {
                eco.getLogger().warning("[하역장] 직원 스킨 키가 잘못됨: " + skin);
            }
        });
        shown.put(id, made);
        if (relabelled.add(id)) relabel(w, d);
    }

    /** The floating name of a dock built before the clerks ("창구 우클릭"): told of the clerk now. */
    private void relabel(World w, Dock d) {
        String text = d.kind() == DockLayout.Kind.TERMINAL
                ? Lang.raw("terminal.clerk-label", "title", DockLayout.terminalTitle(d.name()))
                : Lang.raw("dock.clerk-label", "title", d.kind() == DockLayout.Kind.EXPORT ? DockLayout.exportTitle(d.name()) : DockLayout.title(d.name()));
        for (long[] c : d.chunksTouched()) {
            if (!w.isChunkLoaded((int) c[0], (int) c[1])) continue;
            for (Entity e : w.getChunkAt((int) c[0], (int) c[1]).getEntities()) {
                if (e instanceof TextDisplay t && d.name().equals(e.getPersistentDataContainer().get(DockBuilder.TAG, PersistentDataType.STRING)))
                    t.text(Text.mm(text));
            }
        }
    }

    /**
     * One of our clerks (by its mark, {@link #KEY}): what land protection lets anyone talk to on anyone's land, the
     * server's (터미널 · 하역장) included. Nothing else is let through by this.
     */
    public static boolean isClerk(Entity e) {
        return e != null && isClerk(e.getPersistentDataContainer());
    }

    static boolean isClerk(PersistentDataContainer pdc) {
        return clerkId(pdc.get(KEY, PersistentDataType.STRING)) != null;
    }

    /** A clerk's mark when it is one ("t:name" / "d:name"), else null. */
    static String clerkId(String id) {
        return id != null && id.length() > 2 && (id.startsWith("t:") || id.startsWith("d:")) ? id : null;
    }

    void clear() {
        for (Mannequin m : shown.values()) if (m.isValid()) m.remove();
        shown.clear();
        relabelled.clear();
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(PlayerInteractEntityEvent e) {
        String id = clerkId(e.getRightClicked().getPersistentDataContainer().get(KEY, PersistentDataType.STRING));
        if (id == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        docks.clerk(e.getPlayer(), id.startsWith("t:"), id.substring(2));
    }

    /** A punch is a word too (someone who does not know to right-click). */
    @EventHandler(ignoreCancelled = true)
    public void onHit(io.papermc.paper.event.player.PrePlayerAttackEntityEvent e) {
        String id = clerkId(e.getAttacked().getPersistentDataContainer().get(KEY, PersistentDataType.STRING));
        if (id == null) return;
        e.setCancelled(true);
        docks.clerk(e.getPlayer(), id.startsWith("t:"), id.substring(2));
    }
}
