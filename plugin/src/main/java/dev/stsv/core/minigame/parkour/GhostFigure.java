package dev.stsv.core.minigame.parkour;

import dev.stsv.core.minigame.circuit.Ghost;
import dev.stsv.core.util.Text;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.UUID;

/**
 * A ghost runner: a mannequin wearing the record holder's skin, run along a recorded {@link Ghost} (positions, heading,
 * crouching), shown only to the runner (and whoever watches them). See-through: it is invisible, and on the runner's
 * own scoreboard it joins the runner's team with "see friendly invisibles" on, which the game draws as a pale
 * translucent body (only that runner's client sees the team setting). When the runner has no team there, it glows
 * instead (an outline). Its name and time float over it. Never saved, never solid. Main thread only.
 */
final class GhostFigure {

    static final NamespacedKey TAG = new NamespacedKey("stsv", "parkour_ghost");

    private final Plugin plugin;
    private final World world;
    private final Mannequin body;
    private final TextDisplay label;
    private final UUID runner;
    private Team joined;
    private boolean turnedOn;
    private int ticks;
    private boolean crouching;
    private double lastX = Double.NaN, lastY, lastZ;

    GhostFigure(Plugin plugin, World world, Player runner, UUID holder, String holderName, String text, Location at) {
        this.plugin = plugin;
        this.world = world;
        this.runner = runner.getUniqueId();
        body = world.spawn(at, Mannequin.class, m -> {
            m.setPersistent(false);
            m.setVisibleByDefault(false);
            m.setInvisible(true);
            m.setAI(false);
            m.setGravity(false);
            m.setInvulnerable(true);
            m.setSilent(true);
            m.setCollidable(false);
            m.setImmovable(true);
            m.setProfile(ResolvableProfile.resolvableProfile().uuid(holder).name(holderName).build());
            m.setDescription(net.kyori.adventure.text.Component.empty());
            m.getPersistentDataContainer().set(TAG, PersistentDataType.BYTE, (byte) 1);
        });
        this.label = world.spawn(at.clone().add(0, 2.2, 0), TextDisplay.class, t -> {
            t.setPersistent(false);
            t.setVisibleByDefault(false);
            t.text(Text.mm(text));
            t.setBillboard(Display.Billboard.CENTER);
            t.setShadowed(true);
            t.setBackgroundColor(Color.fromARGB(80, 10, 20, 40));
            t.setBrightness(new Display.Brightness(15, 15));
            t.setTeleportDuration(2);
            t.setViewRange(0.5f);
            t.getPersistentDataContainer().set(TAG, PersistentDataType.BYTE, (byte) 1);
        });
        runner.showEntity(plugin, body);
        runner.showEntity(plugin, this.label);
        see(runner);
    }

    /** The runner's scoreboard: the ghost on their team, friendly invisibles seen (else a glow outline). */
    void see(Player p) {
        if (!p.getUniqueId().equals(runner)) return;
        Scoreboard sb = p.getScoreboard();
        Team t = sb.getEntryTeam(p.getName());
        String entry = body.getUniqueId().toString();
        if (t == null) {
            if (joined != null) unjoin();
            body.setGlowing(true);
            return;
        }
        if (joined != t) {
            unjoin();
            joined = t;
            turnedOn = !t.canSeeFriendlyInvisibles();
            if (turnedOn) t.setCanSeeFriendlyInvisibles(true);
        }
        if (!t.hasEntry(entry)) t.addEntry(entry);
        body.setGlowing(false);
    }

    private void unjoin() {
        if (joined == null) return;
        try {
            joined.removeEntry(body.getUniqueId().toString());
            if (turnedOn) joined.setCanSeeFriendlyInvisibles(false);
        } catch (IllegalStateException ignored) {
            // the team is gone already
        }
        joined = null;
        turnedOn = false;
    }

    void showTo(Player p) {
        p.showEntity(plugin, body);
        p.showEntity(plugin, label);
    }

    void hideFrom(Player p) {
        p.hideEntity(plugin, body);
        p.hideEntity(plugin, label);
    }

    boolean valid() {
        return body.isValid() && label.isValid();
    }

    /** To where the ghost is now (world coordinates), crouching or not. */
    void move(double x, double y, double z, float yaw, boolean crouch) {
        ticks++;
        boolean jump = !Double.isNaN(lastX) && (Math.abs(x - lastX) + Math.abs(y - lastY) + Math.abs(z - lastZ)) > 6;
        Location l = new Location(world, x, y, z, yaw, 0);
        body.teleport(l);
        body.setBodyYaw(yaw);
        label.teleport(l.clone().add(0, crouch ? 1.9 : 2.2, 0));
        if (jump) label.setTeleportDuration(0);
        else if (ticks % 20 == 0) label.setTeleportDuration(2);
        if (crouch != crouching) {
            crouching = crouch;
            body.setPose(crouch ? Pose.SNEAKING : Pose.STANDING, true);
        }
        lastX = x;
        lastY = y;
        lastZ = z;
    }

    void remove() {
        unjoin();
        body.remove();
        label.remove();
    }
}
