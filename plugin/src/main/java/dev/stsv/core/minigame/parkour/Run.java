package dev.stsv.core.minigame.parkour;

import dev.stsv.core.hud.HudModule;
import dev.stsv.core.minigame.circuit.CircuitHud;
import dev.stsv.core.minigame.circuit.Ghost;
import dev.stsv.core.minigame.circuit.GhostRecorder;
import dev.stsv.core.util.Lang;
import io.papermc.paper.entity.TeleportFlag;
import io.papermc.paper.math.Position;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * One runner on a course: their {@link RunState} and {@link GadgetState}, everything they see of it (the gadgets'
 * blocks sent to their client alone, the cracks, the claimed flags), their boss bar, their ghost and the recording of
 * this run for the next one. {@link Parkour} ticks it; everything in course coordinates is turned into the world's by
 * the course's origin. Main thread only.
 */
final class Run {

    final Parkour game;
    final UUID id;
    final String name;
    final Course course;
    final World world;
    final RunState state;
    final GadgetState gadgets = new GadgetState();
    final BossBar bar = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
    final Set<UUID> watchers = new LinkedHashSet<>();
    Group group;
    /** while a group counts down: kept on the start pad */
    boolean frozen;
    long startTick = -1;
    long finishedAt = -1;
    Ghost.Choice ghostChoice;
    private Ghost ghost;
    private String ghostHolder;
    private UUID ghostHolderId;
    private boolean ghostRecord;
    private CompletableFuture<Ghost> ghostLoad;
    private GhostFigure figure;
    private GhostRecorder rec;
    private final Map<Cell, String> sent = new HashMap<>();
    private final List<ItemDisplay> claimed = new ArrayList<>();
    private boolean lowGrav;
    private long lastMissed, lastGateMsg;
    private final Map<String, Boolean> gateWasOpen = new HashMap<>();
    long leaveAsk;

    Run(Parkour game, Player p, Course course, World world, Ghost.Choice ghostChoice) {
        this.game = game;
        this.id = p.getUniqueId();
        this.name = p.getName();
        this.course = course;
        this.world = world;
        this.state = new RunState(course);
        this.ghostChoice = ghostChoice;
        this.rec = new GhostRecorder(game.ghostStep());
        loadGhost();
    }

    Player player() {
        return Bukkit.getPlayer(id);
    }

    // ------------------------------------------------------------------------------------------
    // Coordinates
    // ------------------------------------------------------------------------------------------

    Location world(Spot s) {
        return new Location(world, s.x() + course.ox(), s.y(), s.z() + course.oz(), s.yaw(), 0);
    }

    Location world(Cell c) {
        return new Location(world, c.x() + course.ox(), c.y(), c.z() + course.oz());
    }

    // ------------------------------------------------------------------------------------------
    // The tick
    // ------------------------------------------------------------------------------------------

    void tick(long t) {
        Player p = player();
        if (p == null || !p.isOnline()) return;
        Location l = p.getLocation();
        double x = l.getX() - course.ox(), y = l.getY(), z = l.getZ() - course.oz();
        if (finishedAt >= 0) {
            if (t - finishedAt >= 60) game.end(this, null);
            return;
        }
        if (frozen) {
            if (!course.startPad().grow(0.5).contains(x, y + 0.1, z)) game.teleport(p, world(course.start()), false);
            return;
        }
        if (course.fallen(x, y, z, state.lastCheckpoint()) || p.isInLava()) {
            respawn(p, t, true);
            return;
        }
        // the start pad and the clock
        boolean onPad = course.startPad().contains(x, y + 0.1, z);
        if (onPad) {
            if (state.onStart(t) == RunState.Event.RESET) {
                restartQuietly(t);
                HudModule.flash(p, Lang.mm("parkour.clock-reset"), 1500);
            }
        } else if (state.phase() == RunState.Phase.READY && state.leftStart(t) == RunState.Event.STARTED) {
            clockStarted(p, t);
        }
        if (state.phase() == RunState.Phase.RUNNING) {
            List<Course.Checkpoint> cps = course.checkpoints();
            for (int i = state.lastCheckpoint() + 1; i < cps.size(); i++) {
                if (!cps.get(i).trigger().touches(x, y, z)) continue;
                RunState.Event e = state.checkpoint(i, t);
                if (e == RunState.Event.CHECKPOINT) checkpoint(p, i, t);
                else if (e == RunState.Event.MISSED && t - lastMissed > 60) {
                    lastMissed = t;
                    HudModule.flash(p, Lang.mm("parkour.missed", "n", state.lastCheckpoint() + 2), 2000);
                }
                break;
            }
            if (course.finish().touches(x, y, z)) {
                RunState.Event e = state.finish(t);
                if (e == RunState.Event.FINISHED) {
                    game.finished(this, p, t);
                    return;
                }
                if (e == RunState.Event.MISSED && t - lastMissed > 60) {
                    lastMissed = t;
                    HudModule.flash(p, Lang.mm("parkour.finish-missed", "n", course.checkpoints().size() - state.lastCheckpoint() - 1), 2000);
                }
            }
            if (state.tick(t) == RunState.Event.TIMEOUT) {
                p.showTitle(Title.title(Component.empty(), Lang.mm("parkour.timeout"), Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(300))));
                back(p, t);
                return;
            }
        }
        gadgets(p, x, y, z, t);
        if (state.phase() == RunState.Phase.RUNNING) rec.sample((int) (t - startTick), x, y, z, l.getYaw(), p.isSneaking());
        ghostTick(p, t);
        if (t % 2 == 0) hud(p, t);
    }

    /** The clock started (the runner left the start pad, or a group's GO). */
    void clockStarted(Player p, long t) {
        startTick = t;
        rec = new GhostRecorder(game.ghostStep());
        rec.sample(0, p.getLocation().getX() - course.ox(), p.getLocation().getY(), p.getLocation().getZ() - course.oz(), p.getLocation().getYaw(), false);
        rec.lapStarted(0);
        game.store().started(course.id(), id, name, System.currentTimeMillis());
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.6f, 1.6f);
    }

    private void checkpoint(Player p, int i, long t) {
        gadgets.reset();
        long ms = state.split(i) * 50;
        ParkourStore.Row best = game.store().get(course.id(), id);
        Component diff = Component.empty();
        if (best != null && best.splits().length > i && best.splits()[i] > 0) diff = gap(ms - best.splits()[i]);
        p.showTitle(Title.title(Component.empty(), Lang.mm("parkour.checkpoint", "n", i + 1, "of", course.checkpoints().size(), "time", ParkourTime.format(ms))
                .append(Component.space()).append(diff), Title.Times.times(Duration.ZERO, Duration.ofMillis(1300), Duration.ofMillis(300))));
        p.playSound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 1f, 1.2f);
        p.playSound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.MASTER, 0.5f, 1.4f);
        claim(p, i);
        Gadget.Timed timed = course.timedFrom(i);
        if (timed != null) HudModule.flash(p, Lang.mm("parkour.timed-start", "seconds", timed.seconds()), 2500);
        for (UUID w : watchers) {
            Player wp = Bukkit.getPlayer(w);
            if (wp != null) wp.sendActionBar(Lang.mm("parkour.watch-checkpoint", "player", name, "n", i + 1));
        }
    }

    /** The claimed flag at checkpoint i: the runner sees the green one, the global one hidden from them. */
    private void claim(Player p, int i) {
        Course.Checkpoint cp = course.checkpoints().get(i);
        ItemDisplay global = game.flag(course, i);
        if (global != null) p.hideEntity(game.plugin(), global);
        ItemDisplay d = game.spawnProp(world(cp.spot()), "parkour_checkpoint_done", "lime_banner", false);
        if (d != null) {
            p.showEntity(game.plugin(), d);
            claimed.add(d);
        }
        world.spawnParticle(Particle.HAPPY_VILLAGER, world(cp.spot()).add(0, 1, 0), 0);
        p.spawnParticle(Particle.TOTEM_OF_UNDYING, world(cp.spot()).add(0, 1.5, 0), 25, 0.4, 0.6, 0.4, 0.15);
    }

    private void unclaimAll(Player p) {
        for (ItemDisplay d : claimed) d.remove();
        claimed.clear();
        if (p != null) for (int i = 0; i < course.checkpoints().size(); i++) {
            ItemDisplay global = game.flag(course, i);
            if (global != null) p.showEntity(game.plugin(), global);
        }
    }

    /** A fall (or the timed section ran out, already counted: counted = false): back to the last checkpoint. */
    void respawn(Player p, long t, boolean counted) {
        if (counted) state.fall(t);
        back(p, t);
        p.playSound(p, Sound.ENTITY_PLAYER_SMALL_FALL, SoundCategory.MASTER, 0.8f, 0.8f);
        if (counted && state.phase() == RunState.Phase.RUNNING) HudModule.flash(p, Lang.mm("parkour.fell", "count", state.deaths()), 1200);
    }

    /** Back to the last checkpoint (not counted as a fall): the gadgets as they were. */
    void back(Player p, long t) {
        gadgets.reset();
        Spot s = course.respawn(state.lastCheckpoint());
        game.teleport(p, world(s), true);
        p.setFallDistance(0);
        p.setVelocity(new Vector());
        send(p, t, true);
    }

    /** Back to the very start: the clock stopped, everything as new. */
    void restart(Player p, long t) {
        restartQuietly(t);
        game.teleport(p, world(course.start()), true);
        p.setVelocity(new Vector());
        send(p, t, true);
        HudModule.flash(p, Lang.mm("parkour.restarted"), 1500);
    }

    private void restartQuietly(long t) {
        if (state.phase() == RunState.Phase.RUNNING && state.deaths() > 0) game.store().gaveUp(course.id(), id, name, state.deaths(), System.currentTimeMillis());
        state.reset();
        gadgets.reset();
        startTick = -1;
        rec = new GhostRecorder(game.ghostStep());
        unclaimAll(player());
    }

    // ------------------------------------------------------------------------------------------
    // Gadgets
    // ------------------------------------------------------------------------------------------

    /** Is the body standing on top of this block? */
    private static boolean on(Cell c, double x, double y, double z) {
        return y >= c.y() + 0.95 && y <= c.y() + 1.15 && x + 0.3 > c.x() && x - 0.3 < c.x() + 1 && z + 0.3 > c.z() && z - 0.3 < c.z() + 1;
    }

    private void gadgets(Player p, double x, double y, double z, long t) {
        boolean inLow = false;
        int boost = 0;
        for (Gadget g : course.gadgets()) {
            switch (g) {
                case Gadget.Vanish v -> {
                    for (Cell c : v.blocks()) {
                        if (gadgets.solid(v, c, t) && on(c, x, y, z) && gadgets.stepOn(v, c, t))
                            p.playSound(world(c), Sound.BLOCK_POWDER_SNOW_STEP, SoundCategory.MASTER, 0.8f, 0.7f);
                        float crack = gadgets.crack(v, c, t);
                        if (crack >= 0 && t % 2 == 0) for (Player v2 : viewers(p)) v2.sendBlockDamage(world(c), Math.min(0.99f, crack + 0.1f));
                        else if (crack < 0 && !gadgets.solid(v, c, t) && t % 20 == 0) for (Player v2 : viewers(p)) v2.sendBlockDamage(world(c), 0f);
                    }
                }
                case Gadget.Gate gate -> {
                    if (gate.trigger().touches(x, y, z) && gadgets.call(gate, t)) {
                        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_BELL, SoundCategory.MASTER, 0.8f, 1.4f);
                        HudModule.flash(p, Lang.mm("parkour.gate-called", "seconds", ParkourTime.seconds(gate.delayTicks() * 50L),
                                "open", ParkourTime.seconds(gate.openTicks() * 50L)), 2500);
                    }
                    boolean open = gadgets.open(gate, t);
                    Boolean was = gateWasOpen.put(gate.id(), open);
                    if (was != null && was != open) {
                        Location at = world(gate.blocks().getFirst());
                        p.playSound(at, open ? Sound.BLOCK_IRON_DOOR_OPEN : Sound.BLOCK_IRON_DOOR_CLOSE, SoundCategory.MASTER, 1f, 1f);
                    }
                    long left = gadgets.openLeft(gate, t);
                    if (open && left <= 60 && t % 20 == 0 && t - lastGateMsg > 15) {
                        lastGateMsg = t;
                        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, SoundCategory.MASTER, 0.7f, 1.8f);
                    }
                    // through the bars while they stand (a client that ignores them): back to the checkpoint
                    if (!open) for (Cell c : gate.blocks())
                        if (x + 0.3 > c.x() && x - 0.3 < c.x() + 1 && z + 0.3 > c.z() && z - 0.3 < c.z() + 1 && y < c.y() + 1 && y + 1.8 > c.y()) {
                            back(p, t);
                            return;
                        }
                }
                case Gadget.Launch l -> {
                    if (l.trigger().touches(x, y, z) && gadgets.launch(l, t)) {
                        p.setVelocity(new Vector(l.vx(), l.vy(), l.vz()));
                        p.playSound(p, Sound.ENTITY_BREEZE_JUMP, SoundCategory.MASTER, 1f, 1.1f);
                        world.spawnParticle(Particle.CLOUD, p.getLocation(), 12, 0.3, 0.1, 0.3, 0.05);
                    }
                }
                case Gadget.Portal q -> {
                    if (q.trigger().touches(x, y, z)) {
                        Vector v = p.getVelocity();
                        double speed = Math.hypot(v.getX(), v.getZ());
                        Location to = world(q.target());
                        game.teleport(p, to, false);
                        if (q.keepSpeed()) {
                            double r = Math.toRadians(q.target().yaw());
                            p.setVelocity(new Vector(-Math.sin(r) * speed, Math.max(0, v.getY()), Math.cos(r) * speed));
                        }
                        p.playSound(to, Sound.BLOCK_PORTAL_TRAVEL, SoundCategory.MASTER, 0.25f, 1.8f);
                        world.spawnParticle(Particle.PORTAL, to.clone().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0.3);
                        return;
                    }
                }
                case Gadget.LowGravity z2 -> {
                    if (z2.zone().contains(x, y + 0.1, z)) {
                        inLow = true;
                        boost = Math.max(boost, z2.jumpBoost());
                    }
                }
                case Gadget.Mover m -> {
                    Cell before = m.at(t - 1), now = m.at(t);
                    if (!before.equals(now)) {
                        boolean riding = false;
                        for (Cell c : m.blocksAt(before)) if (on(c, x, y, z)) riding = true;
                        if (riding) carry(p, now.x() - before.x(), now.y() - before.y(), now.z() - before.z());
                    }
                }
                case Gadget.Timed ignored -> {
                }
            }
        }
        if (inLow) {
            if (!lowGrav || t % 5 == 0) {
                game.effect(p, new PotionEffect(PotionEffectType.SLOW_FALLING, 12, 0, false, false, true));
                game.effect(p, new PotionEffect(PotionEffectType.JUMP_BOOST, 12, Math.max(0, boost - 1), false, false, true));
            }
            if (!lowGrav) p.playSound(p, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.MASTER, 0.7f, 1.6f);
            if (t % 3 == 0) p.spawnParticle(Particle.END_ROD, p.getLocation().add(0, 0.2, 0), 1, 0.3, 0.1, 0.3, 0.01);
        } else if (lowGrav) {
            game.effect(p, null);
        }
        lowGrav = inLow;
        send(p, t, t % 20 == 0);
    }

    /** Carried by a moving platform: moved by the same step, relatively (the client keeps its own motion and look). */
    private void carry(Player p, int dx, int dy, int dz) {
        Location to = p.getLocation().add(dx, dy + (dy > 0 ? 0.01 : 0), dz);
        game.teleportRelative(p, to);
    }

    /** Who sees this runner's gadgets: the runner and their watchers. */
    List<Player> viewers(Player p) {
        List<Player> out = new ArrayList<>();
        out.add(p);
        for (UUID w : watchers) {
            Player wp = Bukkit.getPlayer(w);
            if (wp != null && wp.getWorld().equals(world)) out.add(wp);
        }
        return out;
    }

    /** Sends the gadgets' blocks as they are for this runner: what changed (full: all near them, to be sure). */
    void send(Player p, long t, boolean full) {
        Map<Position, BlockData> changes = new HashMap<>();
        Location l = p.getLocation();
        double range = game.viewDistance();
        for (Gadget g : course.gadgets()) {
            if (g.cells().isEmpty()) continue;
            for (Cell c : g.cells()) {
                double dx = c.x() + course.ox() - l.getX(), dz = c.z() + course.oz() - l.getZ();
                if (dx * dx + dz * dz > range * range) continue;
                String want = gadgets.block(g, c, t, t);
                String key = want == null ? Parkour.LIGHT : want;
                if (!full && Objects.equals(sent.get(c), key)) continue;
                sent.put(c, key);
                changes.put(Position.block(c.x() + course.ox(), c.y(), c.z() + course.oz()), want == null ? game.data(Parkour.LIGHT) : game.data(want));
            }
        }
        if (changes.isEmpty()) return;
        for (Player v : viewers(p)) v.sendMultiBlockChange(changes);
    }

    // ------------------------------------------------------------------------------------------
    // The ghost
    // ------------------------------------------------------------------------------------------

    void loadGhost() {
        ghost = null;
        ghostLoad = null;
        if (!game.ghostsOn() || ghostChoice == Ghost.Choice.NONE) return;
        var store = game.ghosts();
        var meta = ghostChoice == Ghost.Choice.MINE ? store.mine(course.id(), id) : store.fastest(course.id());
        if (meta == null) return;
        ghostHolder = meta.name();
        ghostHolderId = meta.player();
        ghostRecord = ghostChoice == Ghost.Choice.RECORD;
        ghostLoad = store.load(course.id(), meta.player());
    }

    private void ghostTick(Player p, long t) {
        if (ghost == null && ghostLoad != null && ghostLoad.isDone()) {
            ghost = ghostLoad.getNow(null);
            ghostLoad = null;
        }
        boolean show = ghost != null && state.phase() == RunState.Phase.RUNNING && startTick >= 0;
        if (!show) {
            if (figure != null) {
                figure.remove();
                figure = null;
            }
            return;
        }
        double secs = (t - startTick) / 20.0;
        Ghost.Pose pose = ghost.at(secs);
        if (figure == null || !figure.valid()) {
            String label = Lang.raw(ghostRecord ? "parkour.ghost-label-record" : "parkour.ghost-label", "player", ghostHolder,
                    "time", ParkourTime.format(ghost.lapMs()));
            figure = new GhostFigure(game.plugin(), world, p, ghostHolderId, ghostHolder, label,
                    new Location(world, pose.x() + course.ox(), pose.y(), pose.z() + course.oz(), pose.yaw(), 0));
            for (UUID w : watchers) {
                Player wp = Bukkit.getPlayer(w);
                if (wp != null) figure.showTo(wp);
            }
        }
        if (t % 40 == 0) figure.see(p);
        figure.move(pose.x() + course.ox(), pose.y(), pose.z() + course.oz(), pose.yaw(), pose.boost());
    }

    /** The ghost to run with now (the hotbar's ghost item): loads it, takes the old one away. */
    void ghostChanged(Ghost.Choice c) {
        ghostChoice = c;
        if (figure != null) {
            figure.remove();
            figure = null;
        }
        loadGhost();
    }

    /** This run as a ghost (null when it cannot be one). */
    Ghost recorded() {
        double end = state.finishTicks() / 20.0;
        long[] s = state.splits();
        double[] gates = new double[s.length];
        for (int i = 0; i < s.length; i++) gates[i] = s[i] < 0 ? Double.NaN : s[i] / 20.0;
        try {
            return rec.lap(0, end, gates);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------------------------------
    // The boss bar
    // ------------------------------------------------------------------------------------------

    static Component gap(long ms) {
        boolean ahead = ms < 0;
        return Component.text((ahead ? "-" : "+") + ParkourTime.format(Math.abs(ms)), ahead ? TextColor.color(0x7dff8a) : TextColor.color(0xff7a6b));
    }

    void hud(Player p, long t) {
        long ms = state.elapsed(t) * 50;
        int n = course.checkpoints().size();
        Component sep = Component.text("   ");
        Component out = Component.empty().append(CircuitHud.icon(CircuitHud.FLAG)).append(Component.text(" " + Math.max(0, state.lastCheckpoint() + 1) + "/" + n,
                NamedTextColor.WHITE).decoration(TextDecoration.BOLD, true));
        out = out.append(sep).append(CircuitHud.icon(CircuitHud.CLOCK)).append(Component.text(" " + ParkourTime.format(ms),
                state.phase() == RunState.Phase.READY ? NamedTextColor.GRAY : NamedTextColor.WHITE));
        ParkourStore.Row best = game.store().get(course.id(), id);
        if (best != null && best.bestMs() > 0) {
            out = out.append(sep).append(Component.text(Lang.raw("parkour.bar-best") + " ", NamedTextColor.GRAY));
            int last = state.lastCheckpoint();
            if (state.phase() == RunState.Phase.RUNNING && last >= 0 && best.splits().length > last && best.splits()[last] > 0)
                out = out.append(gap(state.split(last) * 50 - best.splits()[last]));
            else out = out.append(Component.text(ParkourTime.format(best.bestMs()), NamedTextColor.WHITE));
        }
        if (state.deaths() > 0) out = out.append(sep).append(Component.text(Lang.raw("parkour.bar-falls", "count", state.deaths()), NamedTextColor.GRAY));
        long left = state.timeLeft(t);
        if (left >= 0) {
            out = out.append(sep).append(Component.text("⌛ " + ParkourTime.seconds(left * 50), left < 100 ? TextColor.color(0xff5a4a) : TextColor.color(0xffd36b))
                    .decoration(TextDecoration.BOLD, true));
            Gadget.Timed timed = course.timedFrom(state.lastCheckpoint());
            bar.progress(timed == null ? 1f : Math.clamp(left / (timed.seconds() * 20f), 0f, 1f));
            bar.color(left < 100 ? BossBar.Color.RED : BossBar.Color.YELLOW);
        } else {
            bar.progress(n == 0 ? 0f : Math.clamp((state.lastCheckpoint() + 1) / (float) (n + 1), 0f, 1f));
            bar.color(BossBar.Color.BLUE);
        }
        if (state.phase() == RunState.Phase.READY) out = out.append(sep).append(Lang.mm("parkour.bar-ready"));
        bar.name(out);
        for (Player v : viewers(p)) v.showBossBar(bar);
    }

    // ------------------------------------------------------------------------------------------

    /** Everything of this run taken out of the world (the runner and their watchers see the world as it is again). */
    void close() {
        Player p = player();
        if (figure != null) figure.remove();
        figure = null;
        unclaimAll(p);
        for (Player v : p == null ? List.<Player>of() : viewers(p)) {
            v.hideBossBar(bar);
            // the real blocks again (light where the gadgets are)
            Map<Position, BlockData> back = new HashMap<>();
            for (Cell c : sent.keySet()) back.put(Position.block(c.x() + course.ox(), c.y(), c.z() + course.oz()), game.defaultBlock(course, c));
            if (!back.isEmpty()) v.sendMultiBlockChange(back);
        }
        sent.clear();
        if (p != null && lowGrav) game.effect(p, null);
    }

    void showWatcher(Player w) {
        if (figure != null) figure.showTo(w);
        w.showBossBar(bar);
        Player p = player();
        if (p != null) send(p, game.now(), true);
    }

    void hideWatcher(Player w) {
        if (figure != null) figure.hideFrom(w);
        w.hideBossBar(bar);
    }
}
