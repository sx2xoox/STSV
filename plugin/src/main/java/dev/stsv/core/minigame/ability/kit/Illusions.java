package dev.stsv.core.minigame.ability.kit;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * What only some players see: an entity hidden from a viewer for a while (the real you, while that viewer sees a copy),
 * and entities shown only to some (spawned hidden: {@link Clone.Builder#onlyFor}, {@link Fx#number}). Every hiding is
 * undone when its time is up, its owner is out or the match ends; nobody leaves a match unable to see someone.
 * Hit boxes never change: a hidden player can still be hit where they really are.
 */
public final class Illusions {

    private record Hidden(UUID owner, UUID viewer, UUID target, long until) {}

    private final Plugin plugin;
    private final List<Hidden> hidden = new ArrayList<>();
    private long now;

    public Illusions(Plugin plugin) {
        this.plugin = plugin;
    }

    /** viewer stops seeing target for ticks. */
    public void hide(UUID owner, Player viewer, Entity target, int ticks) {
        if (viewer.equals(target)) return;
        viewer.hideEntity(plugin, target);
        hidden.add(new Hidden(owner, viewer.getUniqueId(), target.getUniqueId(), now + ticks));
    }

    public void tick(long tick) {
        now = tick;
        for (Iterator<Hidden> it = hidden.iterator(); it.hasNext(); ) {
            Hidden h = it.next();
            if (h.until <= now) {
                it.remove();
                show(h);
            }
        }
    }

    private void show(Hidden h) {
        Player v = Bukkit.getPlayer(h.viewer);
        Entity t = Bukkit.getEntity(h.target);
        if (v == null || t == null) return;
        for (Hidden o : hidden) if (o.viewer.equals(h.viewer) && o.target.equals(h.target)) return;   // another hiding still runs
        v.showEntity(plugin, t);
    }

    public void release(UUID owner) {
        List<Hidden> gone = new ArrayList<>();
        hidden.removeIf(h -> {
            if (h.owner.equals(owner)) {
                gone.add(h);
                return true;
            }
            return false;
        });
        for (Hidden h : gone) show(h);
    }

    /** Everything a viewer does not see because of the match comes back (they leave it). */
    public void releaseViewer(Player viewer) {
        List<Hidden> gone = new ArrayList<>();
        hidden.removeIf(h -> {
            if (h.viewer.equals(viewer.getUniqueId())) {
                gone.add(h);
                return true;
            }
            return false;
        });
        for (Hidden h : gone) {
            Entity t = Bukkit.getEntity(h.target);
            if (t != null) viewer.showEntity(plugin, t);
        }
    }

    public void releaseAll() {
        List<Hidden> gone = new ArrayList<>(hidden);
        hidden.clear();
        for (Hidden h : gone) show(h);
    }

    public Plugin plugin() {
        return plugin;
    }
}
