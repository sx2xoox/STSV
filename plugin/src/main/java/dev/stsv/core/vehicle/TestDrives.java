package dev.stsv.core.vehicle;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.content.CustomItem;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 시승: a shop's preview of a vehicle (the donation shop's cars). A temporary vehicle of the item
 * ({@link VehicleModule#spawnTemporary}) appears in front of the player with them at the wheel, free to drive and to
 * get out of, for a few seconds; then it goes, the player stands where they started, and the shop comes back. Nothing
 * of it is kept: it is no one's, cannot be picked up, and is gone when its time is up, when the driver has been out
 * of it a while, when they leave, or when the plugin goes down.
 */
final class TestDrives {

    /** Ticks between checks; seconds out of the car before the drive ends; the warning this many seconds before the end. */
    private static final int AWAY_SECONDS = 6, WARN_SECONDS = 5;

    private static final class Drive {
        long vehicle;
        Location origin;
        int left, away;
        Runnable after;
        BukkitTask task;
    }

    private final VehicleModule m;
    private STSVPlugin plugin;
    private final Map<UUID, Drive> drives = new HashMap<>();

    TestDrives(VehicleModule m) {
        this.m = m;
    }

    void enable(STSVPlugin plugin) {
        this.plugin = plugin;
    }

    boolean driving(Player p) {
        return drives.containsKey(p.getUniqueId());
    }

    /** Starts a drive: null, or why it cannot start here and now (a message key; the player was told nothing). */
    String start(Player p, CustomItem item, int seconds, Runnable after) {
        if (item == null || !item.isVehicle()) return "vehicle.test-drive-unavailable";
        if (driving(p)) {
            return "vehicle.test-drive-busy";
        }
        @SuppressWarnings("deprecation") boolean ground = p.isOnGround();
        if (p.isInsideVehicle() || p.getGameMode() == GameMode.SPECTATOR || !ground || p.isGliding() || p.isSwimming() || p.isInWater()) {
            return "vehicle.test-drive-not-now";
        }
        VehicleSpec spec = item.vehicle();
        if (spec.floats() || spec.train() != null || spec.pulled()) {
            return "vehicle.test-drive-unavailable";
        }
        double[] spot = m.spotAhead(p, spec);
        if (spot == null) {
            return "vehicle.test-drive-no-room";
        }
        Location origin = p.getLocation().clone();
        long id = m.spawnTemporary(item, p.getWorld(), spot[0], spot[1], spot[2], (float) spot[3], null, p);
        if (id == 0) {
            return "vehicle.test-drive-no-room";
        }
        m.letOutOfTemporary(id);   // they may get out (not a race's kart)
        Drive d = new Drive();
        d.vehicle = id;
        d.origin = origin;
        d.left = Math.max(5, seconds);
        d.after = after;
        UUID u = p.getUniqueId();
        drives.put(u, d);
        d.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> second(u, d), 20L, 20L);
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 1.3f);
        HudModule.flash(p, Lang.mm("vehicle.test-drive-start", "seconds", d.left), 3000);
        return null;
    }

    private void second(UUID u, Drive d) {
        if (drives.get(u) != d) {
            d.task.cancel();
            return;
        }
        Player p = Bukkit.getPlayer(u);
        if (p == null || !m.temporaryAlive(d.vehicle)) {
            end(u, true);
            return;
        }
        d.left--;
        d.away = p.equals(m.temporaryDriver(d.vehicle)) ? 0 : d.away + 1;
        if (d.left <= 0 || d.away >= AWAY_SECONDS) {
            end(u, true);
            return;
        }
        if (d.left == WARN_SECONDS) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.6f);
        HudModule.flash(p, Lang.mm(d.left <= WARN_SECONDS ? "vehicle.test-drive-ending" : "vehicle.test-drive-left", "seconds", d.left), 1200);
    }

    /** Ends a player's drive: the car goes, they stand where they began; after: the shop comes back (if they are still here). */
    void end(UUID u, boolean after) {
        Drive d = drives.remove(u);
        if (d == null) return;
        if (d.task != null) d.task.cancel();
        m.removeTemporary(d.vehicle);
        Player p = Bukkit.getPlayer(u);
        if (p == null || !p.isOnline()) return;
        if (!p.isDead() && d.origin.getWorld() != null && d.origin.getWorld().equals(p.getWorld())) p.teleport(d.origin);
        p.setFallDistance(0);
        if (!after) return;
        HudModule.flash(p, Lang.mm("vehicle.test-drive-over"), 2000);
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 1.2f);
        if (d.after != null && plugin.isEnabled()) Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) d.after.run();
        }, 10L);
    }

    void quit(Player p) {
        end(p.getUniqueId(), false);
    }

    void disable() {
        for (UUID u : List.copyOf(drives.keySet())) end(u, false);
    }
}
