package dev.stsv.core.minigame.parkour;

import dev.stsv.core.minigame.circuit.CircuitHud;
import dev.stsv.core.nickname.Names;
import dev.stsv.core.util.Lang;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 같이 출발: a waiting room on a course (the members stay where they are, a boss bar counts down; the host may start at
 * once), then everyone onto the start pad, 3 · 2 · 1, and off together: each a runner of their own (their own gadgets:
 * nobody gets in anyone's way), one clock for all. Places by finishing order; the results go to everyone in it when the
 * last one finishes or leaves (or the time runs out). Main thread only.
 */
final class Group {

    enum State { LOBBY, COUNTDOWN, RUNNING, DONE }

    private static int next;

    final Parkour game;
    final Course course;
    final String key;
    UUID host;
    final Set<UUID> members = new LinkedHashSet<>();
    private final Map<UUID, Run> runs = new LinkedHashMap<>();
    private final Map<UUID, Long> finished = new LinkedHashMap<>();
    private final Map<UUID, String> names = new LinkedHashMap<>();
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.GREEN, BossBar.Overlay.NOTCHED_20);
    private State state = State.LOBBY;
    private int lobbyTicks;
    private final int lobbyTotal, maxTicks;
    private int countdown;
    private long goTick;

    Group(Parkour game, Course course, UUID host, int lobbyTicks, int maxTicks) {
        this.game = game;
        this.course = course;
        this.key = course.id() + "#" + (++next);
        this.host = host;
        this.lobbyTicks = lobbyTicks;
        this.lobbyTotal = lobbyTicks;
        this.maxTicks = maxTicks;
        join(host);
    }

    boolean lobby() {
        return state == State.LOBBY;
    }

    int secondsLeft() {
        return (lobbyTicks + 19) / 20;
    }

    void join(UUID u) {
        if (!lobby() || members.size() >= game.maxGroup()) return;
        if (!members.add(u)) return;
        Player p = Bukkit.getPlayer(u);
        if (p != null) {
            names.put(u, p.getName());
            p.showBossBar(bar);
            for (UUID o : members) {
                Player op = Bukkit.getPlayer(o);
                if (op != null && !op.equals(p)) op.sendMessage(Lang.msg("parkour.group-other", "player", Names.mini(p), "count", members.size()));
            }
        }
    }

    void leave(UUID u) {
        members.remove(u);
        Player p = Bukkit.getPlayer(u);
        if (p != null) p.hideBossBar(bar);
        if (members.isEmpty()) close(false);
        else if (u.equals(host)) host = members.iterator().next();
    }

    void startNow() {
        if (lobby()) lobbyTicks = 1;
    }

    void tick(long t) {
        switch (state) {
            case LOBBY -> {
                for (UUID u : List.copyOf(members)) {
                    Player p = Bukkit.getPlayer(u);
                    if (p == null || !p.isOnline()) leave(u);
                }
                if (state == State.DONE) return;
                bar.name(Lang.mm("parkour.group-bar", "course", course.name(), "seconds", secondsLeft(), "count", members.size(), "max", game.maxGroup()));
                bar.progress(Math.clamp(lobbyTicks / (float) Math.max(1, lobbyTotal), 0f, 1f));
                if (--lobbyTicks <= 0) begin(t);
            }
            case COUNTDOWN -> {
                if (countdown % 20 == 0) {
                    int n = countdown / 20;
                    for (Run r : runs.values()) {
                        Player p = r.player();
                        if (p == null) continue;
                        if (n > 0) {
                            char pic = n == 3 ? CircuitHud.THREE : n == 2 ? CircuitHud.TWO : CircuitHud.ONE;
                            p.showTitle(CircuitHud.title(pic, Lang.mm("parkour.group-countdown"), 0, 18, 2));
                            p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.7f, 1.0f);
                        } else {
                            p.showTitle(CircuitHud.title(CircuitHud.GO, Component.empty(), 0, 16, 6));
                            p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.9f, 2.0f);
                        }
                    }
                }
                if (countdown-- <= 0) {
                    state = State.RUNNING;
                    goTick = t;
                    for (Run r : runs.values()) {
                        r.frozen = false;
                        r.state.startTogether(t);
                        Player p = r.player();
                        if (p != null) r.clockStarted(p, t);
                    }
                }
            }
            case RUNNING -> {
                boolean anyone = false;
                for (Run r : runs.values()) if (game.runs().get(r.id) == r && r.finishedAt < 0) anyone = true;
                if (!anyone || t - goTick > maxTicks) {
                    for (Run r : List.copyOf(runs.values())) if (game.runs().get(r.id) == r && r.finishedAt < 0) game.end(r, "parkour.group-timeup");
                    results();
                    close(true);
                }
            }
            case DONE -> {
            }
        }
    }

    /** Off the lobby: everyone still here onto the start pad, held there for the count. */
    private void begin(long t) {
        for (UUID u : members) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.hideBossBar(bar);
        }
        if (!game.ready(course.id())) {
            for (UUID u : members) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) p.sendMessage(Lang.msg("parkour.unbuilt", "course", course.name()));
            }
            close(false);
            return;
        }
        for (UUID u : List.copyOf(members)) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            String why = game.cannotStart(p);
            if (why != null || game.running(p)) {
                p.sendMessage(Lang.msg(why == null ? "parkour.already" : why));
                continue;
            }
            Run r = game.startRun(p, course, this);
            if (r == null) continue;
            r.frozen = true;
            runs.put(u, r);
            names.put(u, p.getName());
            // side by side on the pad, not on one spot
            int k = runs.size() - 1;
            double[][] spread = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}, {2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 1}, {-2, 1}, {2, -1}};
            Spot s = course.start();
            double sx = s.x() + spread[k % spread.length][0], sz = s.z() + spread[k % spread.length][1];
            Box pad = course.startPad();
            if (pad.contains(sx, s.y() + 0.1, sz) && pad.contains(sx + 0.3, s.y() + 0.1, sz + 0.3) && pad.contains(sx - 0.3, s.y() + 0.1, sz - 0.3))
                game.teleport(p, r.world(new Spot(sx, s.y(), sz, s.yaw())), true);
        }
        if (runs.isEmpty()) {
            close(false);
            return;
        }
        state = State.COUNTDOWN;
        countdown = 60;
    }

    /** A member finished: their place. */
    void finished(Run r, long ms) {
        finished.put(r.id, ms);
        int place = finished.size();
        for (Run o : runs.values()) {
            Player op = o.player();
            if (op != null) op.sendMessage(Lang.msg("parkour.group-place", "place", place, "player", names.getOrDefault(r.id, r.name), "time", ParkourTime.format(ms)));
        }
    }

    /** A member's run ended (left, quit, fell out of the game). */
    void ended(Run r) {
        if (!finished.containsKey(r.id)) names.putIfAbsent(r.id, r.name);
    }

    private void results() {
        List<Component> lines = new ArrayList<>();
        lines.add(Lang.mm("parkour.group-results", "course", course.name()));
        int k = 0;
        for (Map.Entry<UUID, Long> e : finished.entrySet())
            lines.add(Lang.mm("parkour.group-result", "place", ++k, "player", names.getOrDefault(e.getKey(), "?"), "time", ParkourTime.format(e.getValue())));
        for (UUID u : runs.keySet()) if (!finished.containsKey(u)) lines.add(Lang.mm("parkour.group-dnf", "player", names.getOrDefault(u, "?")));
        for (UUID u : runs.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) for (Component c : lines) p.sendMessage(c);
        }
        if (finished.size() > 1) {
            UUID w = finished.keySet().iterator().next();
            Bukkit.broadcast(Lang.msg("parkour.group-winner", "player", names.getOrDefault(w, "?"), "course", course.name(), "count", runs.size()));
        }
    }

    void close(boolean normal) {
        if (state == State.DONE) return;
        State was = state;
        state = State.DONE;
        for (UUID u : members) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) {
                p.hideBossBar(bar);
                if (!normal && was == State.LOBBY) p.sendMessage(Lang.msg("parkour.group-closed"));
            }
        }
        if (!normal) for (Run r : List.copyOf(runs.values())) if (game.runs().get(r.id) == r) game.end(r, "parkour.stopped");
        game.groupClosed(this);
    }
}
