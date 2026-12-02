package dev.stsv.core.minigame.bowling;

import dev.stsv.core.hud.HudModule;
import dev.stsv.core.minigame.ReturnPoint;
import dev.stsv.core.util.Lang;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * One 볼링 lane: its waiting room (one to four bowlers, ready, a bot if wanted), then the game on the lane, run every
 * tick by {@link Bowling}. README "미니게임 · 볼링" has the rules as players see them; {@link Score} has them as code.
 *
 * <h2>Safe in and out</h2> As 장기알까기's table: a player's state is written onto them ({@link ReturnPoint}) before
 * anything of theirs changes, and every way out (the end, leaving, quitting, an admin's stop, the server stopping) goes
 * through {@link #out} or {@link #close}, which put them back.
 *
 * <h2>A turn</h2> The bowlers take a frame each in turn. The one whose turn it is stands on the approach: the ball
 * waits on the foul line in front of them (where they stand across the lane is where it starts) and a line only they
 * see shows where it will go: straight where they look (at most 15° off), or along the line they drew with the 궤적
 * 그리기 item (held while the eyes sweep down the lane, then fitted to a path the ball can take: {@link PathFit}). Holding
 * right click with the 던지기 item fills and empties the power gauge; letting go throws. Nothing is timed to the tick: a late
 * packet only changes the power a little. Then the lane runs ({@link Physics}, a tick at a time) until all is still,
 * the fallen pins are swept, and the next ball or bowler is up.
 */
final class LaneGame {

    enum State { FREE, LOBBY, PLAYING, ENDING }

    /** What the lane is doing in a game. */
    enum Phase { STARTING, AIM, ROLLING, SWEEP }

    static final int MAX_SEATS = 4;
    /** Ticks of one sweep of the power gauge (up and down), as 장기알까기's. */
    static final int GAUGE_PERIOD = 36;
    static final int START_DELAY = 40, SWEEP_TICKS = 30, END_TICKS = 100;
    /** the power of a ball nobody aimed (time ran out) and of the aim line before the gauge is held */
    static final double MEDIUM = 0.5;

    /** A bowler: a player, or the bot. */
    final class Seat {
        final UUID id;
        final String name;
        final boolean bot;
        Bot.Level level = Bot.Level.NORMAL;
        /** the ball's colour, 0..3 */
        int colour;
        boolean ready, in, left;
        final Score score = new Score();
        /** the line being drawn (while the 궤적 그리기 item is held), and the ball fitted to the last line drawn */
        PathFit.Stroke stroke;
        PathFit.Fit path;
        boolean drawing;
        int drawStart;
        BossBar power;
        boolean charging;
        int chargeStart;
        int turns;

        Seat(UUID id, String name, boolean bot) {
            this.id = id;
            this.name = name;
            this.bot = bot;
        }

        Player player() {
            return bot ? null : Bukkit.getPlayer(id);
        }

        String label() {
            return bot ? Lang.raw("bowling.bot-name", "level", level.label) : name;
        }
    }

    final Bowling game;
    final int index;
    State state = State.FREE;
    final List<Seat> seats = new ArrayList<>();
    UUID host;
    int lobbyTicks;
    private int tick;
    private World world;
    private Phase phase = Phase.STARTING;
    private Physics physics;
    private PinView[] pins;
    private BallView ball;
    private ScoreBoard board;
    private org.bukkit.entity.ItemDisplay sweep;
    private Seat bowler;
    private int turnTicks, phaseTicks, endTicks;
    private int standingBefore, toppledThisRoll;
    private Throw lastThrow;
    /** the frame and ball being bowled (1-based), as the bar shows them until the next ball is up */
    private int shownFrame = 1, shownBall = 1;
    private boolean rollSound;
    private Seat winner;
    private final BossBar lobbyBar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_20);
    private final BossBar gameBar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
    private final Set<Chunk> held = new HashSet<>();
    // the bot's turn
    private CompletableFuture<Throw> thinking;
    private int botWait;
    private Throw botThrow;
    private double ballX;
    private final Random rnd = new Random();

    LaneGame(Bowling game, int index) {
        this.game = game;
        this.index = index;
    }

    String name() {
        return Lang.raw("bowling.lane-name", "number", index + 1);
    }

    private AlleyLayout layout() {
        return game.layout();
    }

    // ------------------------------------------------------------------------------------------
    // The waiting room
    // ------------------------------------------------------------------------------------------

    boolean free() {
        return state == State.FREE;
    }

    boolean lobby() {
        return state == State.LOBBY;
    }

    boolean playing() {
        return state == State.PLAYING || state == State.ENDING;
    }

    Seat seat(UUID u) {
        for (Seat s : seats) if (s.id.equals(u)) return s;
        return null;
    }

    int humans() {
        int n = 0;
        for (Seat s : seats) if (!s.bot && !s.left) n++;
        return n;
    }

    Seat botSeat() {
        for (Seat s : seats) if (s.bot) return s;
        return null;
    }

    void open() {
        state = State.LOBBY;
        lobbyTicks = game.lobbySeconds() * 20;
        tick = 0;
    }

    Seat join(Player p) {
        Seat s = new Seat(p.getUniqueId(), p.getName(), false);
        // people before the bot
        Seat b = botSeat();
        if (b != null) seats.add(seats.indexOf(b), s);
        else seats.add(s);
        if (host == null) host = s.id;
        p.showBossBar(lobbyBar);
        drawLobby();
        return s;
    }

    void leaveLobby(Player p) {
        seats.removeIf(s -> s.id.equals(p.getUniqueId()));
        p.hideBossBar(lobbyBar);
        if (humans() == 0) {
            close(false);
            return;
        }
        if (p.getUniqueId().equals(host)) host = seats.getFirst().id;
        drawLobby();
    }

    void toggleReady(Player p) {
        Seat s = seat(p.getUniqueId());
        if (s == null) return;
        s.ready = !s.ready;
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.5f, s.ready ? 1.8f : 1.0f);
        for (Seat o : seats) {
            Player op = o.player();
            if (op != null) op.sendMessage(Lang.msg(s.ready ? "bowling.ready-on" : "bowling.ready-off", "player", s.name));
        }
        boolean all = true;
        for (Seat o : seats) all &= o.bot || o.ready;
        if (all && lobbyTicks > 60) lobbyTicks = 60;
        drawLobby();
    }

    /** A bot joins the waiting room (or the one there changes its level). False when there is no room. */
    boolean setBot(Bot.Level level) {
        Seat b = botSeat();
        if (b == null) {
            if (seats.size() >= MAX_SEATS) return false;
            b = new Seat(new UUID(0, index + 1L), "bot", true);
            seats.add(b);
        }
        b.level = level;
        drawLobby();
        return true;
    }

    void removeBot() {
        seats.removeIf(s -> s.bot);
        drawLobby();
    }

    /** The waiting room ends now: the game starts with who is there. */
    void startNow() {
        if (state == State.LOBBY) begin();
    }

    int lobbySeconds() {
        return (lobbyTicks + 19) / 20;
    }

    private void drawLobby() {
        int ready = 0, people = 0;
        for (Seat s : seats) {
            if (s.bot) continue;
            people++;
            if (s.ready) ready++;
        }
        lobbyBar.name(Lang.mm("bowling.lobby-bar", "lane", index + 1, "seconds", lobbySeconds(), "count", seats.size(), "ready", ready, "people", people));
        lobbyBar.progress(Math.clamp(lobbyTicks / (float) (game.lobbySeconds() * 20), 0f, 1f));
    }

    // ------------------------------------------------------------------------------------------
    // Every tick
    // ------------------------------------------------------------------------------------------

    void tick() {
        tick++;
        switch (state) {
            case LOBBY -> {
                lobbyTicks--;
                if (tick % 5 == 0) drawLobby();
                if (tick % 20 == 0 && lobbySeconds() <= 5 && lobbySeconds() > 0) for (Seat s : seats) {
                    Player p = s.player();
                    if (p != null) p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, SoundCategory.MASTER, 0.6f, 1.4f);
                }
                if (lobbyTicks <= 0) begin();
            }
            case PLAYING -> playTick();
            case ENDING -> {
                pinTicks();
                if (--endTicks <= 0) close(true);
                else if (endTicks % 25 == 0) fireworks();
            }
            default -> { }
        }
        if ((state == State.PLAYING || state == State.ENDING) && tick % 10 == 0) keepOnApproach();
    }

    // ------------------------------------------------------------------------------------------
    // The start
    // ------------------------------------------------------------------------------------------

    private void begin() {
        world = game.world();
        for (Seat s : seats) {
            Player p = s.player();
            if (p != null) {
                p.hideBossBar(lobbyBar);
                p.closeInventory();
            }
        }
        if (world == null) {
            close(false);
            return;
        }
        // nobody who cannot play now (dead, in the wardrobe ...) is taken in
        for (Seat s : List.copyOf(seats)) {
            if (s.bot) continue;
            Player p = s.player();
            String why = p == null ? "offline" : game.cannotPlay(p);
            if (why != null) {
                seats.remove(s);
                if (p != null) p.sendMessage(Lang.msg(why));
            }
        }
        if (humans() == 0) {
            close(false);
            return;
        }
        state = State.PLAYING;
        phase = Phase.STARTING;
        phaseTicks = START_DELAY;
        tick = 0;
        winner = null;
        for (int[] c : layout().chunks(index)) {
            Chunk ch = world.getChunkAt(c[0], c[1]);
            ch.addPluginChunkTicket(game.plugin());
            held.add(ch);
        }
        game.ensureDecor(this);
        for (int k = 0; k < seats.size(); k++) seats.get(k).colour = k;
        for (Seat s : seats) {
            if (s.bot) continue;
            Player p = s.player();
            p.closeInventory();
            if (p.isInsideVehicle()) p.leaveVehicle();
            ReturnPoint.save(p);
            s.in = true;
            p.getInventory().clear();
            p.setGameMode(GameMode.ADVENTURE);
            for (var e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
            var max = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
            p.setHealth(max == null ? 20 : max.getValue());
            p.setFoodLevel(20);
            p.setSaturation(20);
            p.setFireTicks(0);
            p.setFallDistance(0);
            p.setAllowFlight(false);
            p.setFlying(false);
            p.setPlayerTime(6000, false);
            p.setPlayerWeather(WeatherType.CLEAR);
            game.giveItems(p);
            if (!game.teleport(p, spot(AlleyLayout.start(s.colour)))) {
                out(s, "bowling.left-error");
                continue;
            }
            p.showBossBar(gameBar);
            s.power = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.GREEN, BossBar.Overlay.NOTCHED_10);
        }
        if (humans() == 0) {
            close(false);
            return;
        }
        physics = new Physics();
        pins = new PinView[Lane.PINS];
        for (int i = 0; i < pins.length; i++) {
            pins[i] = new PinView(world, layout(), index, game.model("bowling_pin"), game.smoothing());
            pins[i].stand(physics.pin(i).x, physics.pin(i).z);
        }
        ball = new BallView(world, layout(), index, game.smoothing());
        board = new ScoreBoard(world, layout(), index);
        board.open(seats.size());
        if (seats.size() > 1) {
            StringBuilder order = new StringBuilder();
            for (Seat s : seats) order.append(order.isEmpty() ? "" : " → ").append(s.label());
            for (Player p : audience()) p.sendMessage(Lang.msg("bowling.order", "players", order.toString()));
        }
        for (Player p : audience()) p.playSound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.MASTER, 0.6f, 0.8f);
        bowler = null;
        drawBoard();
        drawBar();
    }

    /** A place on this lane (lane x, lane z) as a location, looking down the lane. */
    Location spot(double[] at) {
        return new Location(world, layout().worldX(index, at[0]), layout().surface(), layout().worldZ(at[1]), AlleyLayout.DOWN_LANE_YAW, 8);
    }

    // ------------------------------------------------------------------------------------------
    // The game
    // ------------------------------------------------------------------------------------------

    private void playTick() {
        pinTicks();
        if (humans() == 0) {
            close(false);
            return;
        }
        switch (phase) {
            case STARTING -> {
                if (--phaseTicks <= 0) nextBowler();
            }
            case AIM -> aimTick();
            case ROLLING -> rollTick();
            case SWEEP -> {
                sweepTick();
                if (--phaseTicks <= 0) afterSweep();
            }
        }
        if (tick % 4 == 0) drawBar();
    }

    private void pinTicks() {
        if (pins != null) for (PinView v : pins) v.tick();
    }

    /** The next bowler with frames left takes the lane; nobody left: the game is over. */
    private void nextBowler() {
        int from = bowler == null ? -1 : seats.indexOf(bowler);
        Seat next = null;
        for (int k = 1; k <= seats.size(); k++) {
            Seat s = seats.get(Math.floorMod(from + k, seats.size()));
            if (!s.score.done()) {
                next = s;
                break;
            }
        }
        if (next == null) {
            end();
            return;
        }
        startTurn(next);
    }

    /** A ball for this bowler: all ten pins if their sheet says so, the ball on the foul line, the clock. */
    private void startTurn(Seat s) {
        bowler = s;
        phase = Phase.AIM;
        turnTicks = game.turnSeconds() * 20;
        s.charging = false;
        stopDraw(s);
        s.path = null;
        shownFrame = s.score.frame() + 1;
        shownBall = s.score.ball() + 1;
        if (s.score.fresh()) {
            // a new frame (or the tenth's bonus ball): all ten on their spots again
            boolean missing = physics.standing() < Lane.PINS;
            physics.rack();
            for (int i = 0; i < pins.length; i++) pins[i].stand(physics.pin(i).x, physics.pin(i).z);
            if (missing) world.playSound(pinsAt(), Sound.BLOCK_WOOD_PLACE, SoundCategory.PLAYERS, 0.8f, 0.8f);
        }
        ballX = Lane.WIDTH / 2;
        thinking = null;
        botThrow = null;
        if (s.bot) {
            botWait = 25 + rnd.nextInt(20);
            Physics copy = physics.copy();
            Bot.Level level = s.level;
            long seed = rnd.nextLong();
            thinking = CompletableFuture.supplyAsync(() -> Bot.choose(copy, level, new Random(seed)));
        } else {
            Player p = s.player();
            if (p != null) {
                // the first time up: onto the middle of the approach, looking down the lane
                if (s.turns == 0) game.teleport(p, spot(AlleyLayout.mark()));
                ballX = Lane.releaseX(layout().laneX(index, p.getLocation().getX()));
                HudModule.flash(p, Lang.mm(s.turns < 2 ? "bowling.your-turn-hint" : "bowling.your-turn"), s.turns < 2 ? 5000 : 1500);
                p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.7f, 1.4f);
            }
        }
        s.turns++;
        ball.show(s.colour, game.model("bowling_ball_" + BallView.COLOURS[s.colour % BallView.COLOURS.length]), ballX, Lane.RELEASE_Z);
        drawBoard();
        drawBar();
    }

    private Location pinsAt() {
        return new Location(world, layout().worldX(index, Lane.WIDTH / 2), layout().surface() + 0.5, layout().worldZ(Lane.HEAD_Z + 1.3));
    }

    // ------------------------------------------------------------------------------------------
    // Aiming: stand, look, hold right click, let go
    // ------------------------------------------------------------------------------------------

    /** The power of a gauge held this many ticks: up and down, 0.05 .. 1. */
    static double gauge(int held) {
        double ph = Math.floorMod(held, GAUGE_PERIOD) / (double) GAUGE_PERIOD;
        double up = ph < 0.5 ? ph * 2 : 2 - ph * 2;
        return 0.05 + 0.95 * up;
    }

    /** The ball a bowler standing and looking like this would throw at this power. */
    Throw aimOf(Player p, Seat s, double power) {
        Location l = p.getLocation();
        double x = layout().laneX(index, l.getX());
        // the line they drew, from where they stand now; none: straight where they look
        if (s.path != null) return s.path.ball(x, Lane.speed(power));
        return Throw.straight(x, AlleyLayout.aim(l.getYaw()), Lane.speed(power)).legal();
    }

    private void aimTick() {
        Seat s = bowler;
        if (s.bot) {
            botTick(s);
            return;
        }
        Player p = s.player();
        if (p == null || s.left) {
            nextBowler();
            return;
        }
        double x = Lane.releaseX(layout().laneX(index, p.getLocation().getX()));
        if (Math.abs(x - ballX) > 1e-3) {
            ballX = x;
            ball.move(x, Lane.RELEASE_Z, false, false);
        }
        double power = MEDIUM;
        if (s.drawing) {
            drawTick(s, p);
            if (--turnTicks <= 0) timeUp(s, p);
            return;
        }
        if (s.charging) {
            int heldTicks = tick - s.chargeStart;
            if (p.isSneaking()) {
                stopCharge(s);
                p.clearActiveItem();
                HudModule.flash(p, Lang.mm("bowling.aim-cancelled"), 1200);
            } else if (heldTicks > 3 && !p.isHandRaised()) {
                release(p);
                return;
            } else {
                power = gauge(heldTicks);
                s.power.progress((float) Math.clamp(power, 0, 1));
                s.power.color(power < 0.4 ? BossBar.Color.GREEN : power < 0.75 ? BossBar.Color.YELLOW : BossBar.Color.RED);
                s.power.name(Lang.mm("bowling.power-bar", "pct", Math.round(power * 100)));
                if (heldTicks % GAUGE_PERIOD == GAUGE_PERIOD / 2) p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, SoundCategory.MASTER, 0.25f, 1.9f);
            }
        }
        if (tick % 3 == 0) drawLine(p, aimOf(p, s, power), s.colour);
        if (--turnTicks <= 0) timeUp(s, p);
    }

    /** Nobody threw in time: the ball rolls straight at medium power from where the bowler stands. */
    private void timeUp(Seat s, Player p) {
        stopCharge(s);
        stopDraw(s);
        if (p.isHandRaised()) p.clearActiveItem();
        for (Player o : audience()) o.sendMessage(Lang.msg("bowling.time-up", "player", s.label()));
        throwBall(s, Throw.straight(layout().laneX(index, p.getLocation().getX()), 0, Lane.speed(MEDIUM)));
    }

    /**
     * The player pressed right click with the 던지기 item. Returns true when the use may go on (the gauge runs), false
     * when it should not start.
     */
    boolean press(Player p) {
        Seat s = seat(p.getUniqueId());
        if (s == null || state != State.PLAYING) return false;
        if (p.isSneaking()) {
            if (s.charging) {
                stopCharge(s);
                HudModule.flash(p, Lang.mm("bowling.aim-cancelled"), 1200);
            }
            return false;
        }
        if (bowler != s) {
            if (bowler != null && phase != Phase.STARTING) HudModule.flash(p, Lang.mm("bowling.not-your-turn", "player", bowler.label()), 1200);
            return false;
        }
        if (phase != Phase.AIM) {
            HudModule.flash(p, Lang.mm("bowling.wait-rolling"), 1000);
            return false;
        }
        if (s.charging) return true;
        stopDraw(s);
        s.charging = true;
        s.chargeStart = tick;
        p.playSound(p, Sound.BLOCK_WOOD_STEP, SoundCategory.MASTER, 0.6f, 1.2f);
        p.showBossBar(s.power);
        return true;
    }

    // ------------------------------------------------------------------------------------------
    // 궤적 그리기: hold right click and sweep the eyes down the lane; the line is fitted to a ball the lane can roll
    // ------------------------------------------------------------------------------------------

    /** The raw line's colour, and how high over the lane it and the fitted path are drawn. */
    static final Color STROKE_COLOUR = Color.fromRGB(0xFFFFFF);
    static final double STROKE_Y = 0.14, PATH_Y = 0.08;

    /** The player pressed right click with the 궤적 그리기 item. Returns true when the use may go on (the line is being drawn). */
    boolean pressDraw(Player p) {
        Seat s = seat(p.getUniqueId());
        if (s == null || state != State.PLAYING) return false;
        if (p.isSneaking()) {
            if (s.drawing) {
                stopDraw(s);
                HudModule.flash(p, Lang.mm("bowling.aim-cancelled"), 1200);
            }
            return false;
        }
        if (bowler != s) {
            if (bowler != null && phase != Phase.STARTING) HudModule.flash(p, Lang.mm("bowling.not-your-turn", "player", bowler.label()), 1200);
            return false;
        }
        if (phase != Phase.AIM) {
            HudModule.flash(p, Lang.mm("bowling.wait-rolling"), 1000);
            return false;
        }
        if (s.drawing) return true;
        stopCharge(s);
        s.drawing = true;
        s.drawStart = tick;
        s.stroke = new PathFit.Stroke();
        p.playSound(p, Sound.ITEM_BRUSH_BRUSHING_GENERIC, SoundCategory.MASTER, 0.5f, 1.4f);
        return true;
    }

    /** Where on the lane's surface the player looks (lane x, lane z), or null when they look up or far away. */
    double[] lookAt(Player p) {
        Location eye = p.getEyeLocation();
        org.bukkit.util.Vector d = eye.getDirection();
        if (d.getY() > -0.02) return null;
        double t = (layout().surface() - eye.getY()) / d.getY();
        if (t <= 0 || t > 64) return null;
        return new double[]{layout().laneX(index, eye.getX() + d.getX() * t), layout().laneZ(eye.getZ() + d.getZ() * t)};
    }

    private void drawTick(Seat s, Player p) {
        int heldTicks = tick - s.drawStart;
        if (p.isSneaking()) {
            stopDraw(s);
            p.clearActiveItem();
            HudModule.flash(p, Lang.mm("bowling.aim-cancelled"), 1200);
            return;
        }
        if (heldTicks > 3 && !p.isHandRaised()) {
            releaseDraw(p);
            return;
        }
        double[] at = lookAt(p);
        if (at != null && s.stroke.add(at[0], at[1])) {
            double[] q = s.stroke.points().getLast();
            p.spawnParticle(Particle.DUST, layout().worldX(index, q[0]), layout().surface() + STROKE_Y, layout().worldZ(q[1]), 1, 0, 0, 0, 0,
                    new Particle.DustOptions(STROKE_COLOUR, 0.8f));
        }
        // the whole line again now and then, so its first points do not fade while the rest is drawn
        if (heldTicks % 8 == 7) drawStroke(p, s.stroke);
    }

    private void drawStroke(Player p, PathFit.Stroke stroke) {
        List<double[]> pts = stroke.points();
        int every = Math.max(1, pts.size() / 40);
        Particle.DustOptions dust = new Particle.DustOptions(STROKE_COLOUR, 0.8f);
        for (int i = 0; i < pts.size(); i += every) {
            double[] q = pts.get(i);
            p.spawnParticle(Particle.DUST, layout().worldX(index, q[0]), layout().surface() + STROKE_Y, layout().worldZ(q[1]), 1, 0, 0, 0, 0, dust);
        }
    }

    /** The player let go of right click with the 궤적 그리기 item: the line is fitted (a line too short is not taken). */
    void releaseDraw(Player p) {
        Seat s = seat(p.getUniqueId());
        if (s == null || !s.drawing) return;
        PathFit.Stroke stroke = s.stroke;
        stopDraw(s);
        if (state != State.PLAYING || phase != Phase.AIM || bowler != s || stroke == null) return;
        if (!stroke.longEnough()) {
            HudModule.flash(p, Lang.mm("bowling.draw-short"), 2000);
            p.playSound(p, Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.MASTER, 0.4f, 0.8f);
            return;
        }
        long t0 = System.nanoTime();
        PathFit.Fit fit = PathFit.fit(stroke, layout().laneX(index, p.getLocation().getX()));
        game.fitted(System.nanoTime() - t0, stroke.size(), fit);
        s.path = fit;
        HudModule.flash(p, Lang.mm("bowling.draw-done"), 2500);
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.MASTER, 0.5f, 1.6f);
        drawStroke(p, stroke);
        drawLine(p, aimOf(p, s, MEDIUM), s.colour);
        drawBar();
    }

    void stopDraw(Seat s) {
        s.drawing = false;
        s.stroke = null;
    }

    /** The player let go of right click: the throw. */
    void release(Player p) {
        Seat s = seat(p.getUniqueId());
        if (s == null || !s.charging || state != State.PLAYING || phase != Phase.AIM || bowler != s) {
            if (s != null) stopCharge(s);
            return;
        }
        int heldTicks = tick - s.chargeStart;
        stopCharge(s);
        if (heldTicks < 2) return;      // a tap is not a throw
        throwBall(s, aimOf(p, s, gauge(heldTicks)));
    }

    void stopCharge(Seat s) {
        s.charging = false;
        Player p = s.player();
        if (p != null && s.power != null) p.hideBossBar(s.power);
    }

    /** The way the ball will go, to the bowler alone: a dotted line in their ball's colour, a bright dot where it ends. */
    private void drawLine(Player p, Throw t, int colour) {
        List<double[]> path = physics.path(t);
        Color c = Color.fromRGB(ScoreBoard.COLOURS[colour % ScoreBoard.COLOURS.length].value());
        double y = layout().surface() + PATH_Y;
        Particle.DustOptions dust = new Particle.DustOptions(c, 0.6f);
        double carried = 0.3;
        for (int i = 1; i < path.size(); i++) {
            double[] a = path.get(i - 1), b = path.get(i);
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
            while (carried < len) {
                double k = carried / len;
                p.spawnParticle(Particle.DUST, layout().worldX(index, a[0] + (b[0] - a[0]) * k), y, layout().worldZ(a[1] + (b[1] - a[1]) * k), 1, 0, 0, 0, 0, dust);
                carried += 0.6;
            }
            carried -= len;
        }
        double[] end = path.getLast();
        p.spawnParticle(Particle.DUST, layout().worldX(index, end[0]), y + 0.05, layout().worldZ(end[1]), 2, 0.03, 0, 0.03, 0, new Particle.DustOptions(Color.WHITE, 1.2f));
    }

    // ------------------------------------------------------------------------------------------
    // The bot's turn
    // ------------------------------------------------------------------------------------------

    private void botTick(Seat s) {
        if (botWait > 0) botWait--;
        if (botThrow == null) {
            if (thinking == null || !thinking.isDone()) return;
            try {
                botThrow = thinking.getNow(null);
            } catch (RuntimeException e) {
                botThrow = null;
            }
            thinking = null;
            if (botThrow == null) botThrow = Throw.straight(Lane.WIDTH / 2, 0, Lane.speed(MEDIUM));
            botThrow = botThrow.legal();
        }
        // the ball slides to where the bot lets go, then it throws
        double want = botThrow.x();
        if (Math.abs(want - ballX) > 0.02) {
            ballX += Math.clamp(want - ballX, -0.15, 0.15);
            ball.move(ballX, Lane.RELEASE_Z, false, false);
            return;
        }
        if (botWait <= 0) throwBall(s, botThrow);
    }

    // ------------------------------------------------------------------------------------------
    // The ball rolling
    // ------------------------------------------------------------------------------------------

    private void throwBall(Seat s, Throw t) {
        Throw l = t.legal();
        // the drawn line is for this ball only (the pins will differ)
        stopDraw(s);
        s.path = null;
        lastThrow = l;
        standingBefore = physics.standing();
        toppledThisRoll = 0;
        physics.release(l);
        phase = Phase.ROLLING;
        botThrow = null;
        ballX = l.x();
        ball.move(l.x(), Lane.RELEASE_Z, false, false);
        Location from = new Location(world, layout().worldX(index, l.x()), layout().surface() + 0.3, layout().worldZ(Lane.RELEASE_Z));
        float k = (float) ((l.speed() - Lane.MIN_SPEED) / (Lane.MAX_SPEED - Lane.MIN_SPEED));
        world.playSound(from, Sound.BLOCK_WOOD_HIT, SoundCategory.PLAYERS, 0.7f, 0.7f);
        world.playSound(from, Sound.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.3f + 0.3f * k, 0.8f);
        // the rumble of the ball on the wood, cut short when it gets there
        for (Player p : audience()) p.playSound(p, Sound.ENTITY_MINECART_RIDING, SoundCategory.PLAYERS, 0.35f, 0.6f + 0.3f * k);
        rollSound = true;
        drawBar();
    }

    private void stopRollSound() {
        if (!rollSound) return;
        rollSound = false;
        for (Seat s : seats) {
            Player p = s.player();
            if (p != null) p.stopSound(Sound.ENTITY_MINECART_RIDING, SoundCategory.PLAYERS);
        }
    }

    private void rollTick() {
        Physics.Step step = physics.tick();
        Physics.Body b = physics.ball();
        if (b.on) ball.move(b.x, b.z, physics.gutter(), true);
        else {
            ball.remove();
            stopRollSound();
        }
        for (int i = 0; i < pins.length; i++) {
            Physics.Body pin = physics.pin(i);
            if (pin.on && pin.moving()) pins[i].move(pin.x, pin.z);
        }
        for (int i : step.toppled()) {
            Physics.Body pin = physics.pin(i);
            pins[i].topple(pin.vx, pin.vz);
        }
        for (int i : step.off()) pins[i].off();
        if (step.gutter()) {
            Location at = new Location(world, layout().worldX(index, b.x), layout().gutterFloor() + 0.3, layout().worldZ(b.z));
            stopRollSound();
            world.playSound(at, Sound.BLOCK_WOOD_FALL, SoundCategory.PLAYERS, 1f, 0.5f);
            world.playSound(at, Sound.ENTITY_ITEM_FRAME_REMOVE_ITEM, SoundCategory.PLAYERS, 0.8f, 0.5f);
        }
        if (!step.toppled().isEmpty()) {
            stopRollSound();
            crash(step.toppled().size());
            toppledThisRoll += step.toppled().size();
        }
        if (physics.stopped()) finishRoll();
    }

    /** Pins going over: wood and bone clattering, louder the more of them. */
    private void crash(int count) {
        Location at = pinsAt();
        float vol = Math.min(1f, 0.45f + 0.12f * count);
        world.playSound(at, Sound.BLOCK_BAMBOO_WOOD_BREAK, SoundCategory.PLAYERS, vol, 0.9f + rnd.nextFloat() * 0.3f);
        world.playSound(at, Sound.BLOCK_BONE_BLOCK_BREAK, SoundCategory.PLAYERS, vol * 0.8f, 1.1f + rnd.nextFloat() * 0.3f);
        if (count >= 3) world.playSound(at, Sound.BLOCK_WOOD_BREAK, SoundCategory.PLAYERS, vol, 0.7f);
        world.spawnParticle(Particle.CRIT, at, 4 + 3 * count, 0.5, 0.3, 0.5, 0.2);
    }

    /** Everything is still: the ball is counted and cheered, the sweep comes down. */
    private void finishRoll() {
        stopRollSound();
        ball.remove();
        Seat s = bowler;
        int count = standingBefore - physics.standing();
        phase = Phase.SWEEP;
        phaseTicks = SWEEP_TICKS;
        if (s.left || s.score.done()) return;
        boolean gutter = physics.gutter() && physics.missed();
        Score.Mark mark = s.score.roll(count);
        Component line;
        Component title = null, sub = Component.empty();
        if (mark == Score.Mark.STRIKE) {
            line = Lang.mm("bowling.roll-strike");
            title = Lang.mm(s.score.streak() == 3 ? "bowling.title-turkey" : "bowling.title-strike");
            if (s.score.streak() >= 2 && s.score.streak() != 3) sub = Lang.mm("bowling.title-streak", "count", s.score.streak());
        } else if (mark == Score.Mark.SPARE) {
            line = Lang.mm("bowling.roll-spare");
            title = Lang.mm("bowling.title-spare");
        } else if (gutter) {
            line = Lang.mm("bowling.roll-gutter");
            title = Lang.mm("bowling.title-gutter");
        } else line = count == 0 ? Lang.mm("bowling.roll-none") : Lang.mm("bowling.roll", "count", count);
        boolean perfect = s.score.perfect();
        if (perfect) title = Lang.mm("bowling.title-perfect");
        Location deck = pinsAt();
        for (Player p : audience()) {
            HudModule.flash(p, line, 2500);
            if (title != null) p.showTitle(Title.title(title, sub, times(3, 22, 8)));
        }
        if (mark == Score.Mark.STRIKE) {
            world.playSound(deck, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 1f, 1.2f);
            world.playSound(deck, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, SoundCategory.PLAYERS, 1f, 1f);
            world.spawnParticle(Particle.FIREWORK, deck.clone().add(0, 1.2, 0), 60, 1.2, 0.6, 1.0, 0.12);
            if (s.score.streak() >= 3) world.playSound(deck, Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 0.8f, 1.2f);
        } else if (mark == Score.Mark.SPARE) {
            world.playSound(deck, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 1f, 1.0f);
            world.playSound(deck, Sound.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.PLAYERS, 1f, 1.4f);
            world.spawnParticle(Particle.HAPPY_VILLAGER, deck.clone().add(0, 0.8, 0), 20, 1.0, 0.4, 0.8, 0);
        } else if (gutter) {
            world.playSound(deck, Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 0.8f, 0.6f);
        }
        drawBoard();
        drawBar();
    }

    /** where the sweep bar comes down (lane z, before the head pin) and how high it hangs when up (over the pins) */
    static final double SWEEP_FROM = Lane.HEAD_Z - 0.7, SWEEP_UP = 1.25;
    static final int SWEEP_WAIT = 6, SWEEP_DOWN = 6, SWEEP_BACK = 12;

    /**
     * The sweep (bowling_sweep; nothing is drawn without the model): after a beat the bar comes down in front of the
     * pins, slides back over the deck taking the fallen pins as it passes them, and lifts away.
     */
    private void sweepTick() {
        int t = SWEEP_TICKS - phaseTicks;
        if (t < SWEEP_WAIT) return;
        t -= SWEEP_WAIT;
        double z, y;
        if (t < SWEEP_DOWN) {
            z = SWEEP_FROM;
            y = SWEEP_UP * (1 - (t + 1) / (double) SWEEP_DOWN);
        } else if (t < SWEEP_DOWN + SWEEP_BACK) {
            z = SWEEP_FROM + (Lane.LENGTH - 0.2 - SWEEP_FROM) * (t - SWEEP_DOWN + 1) / (double) SWEEP_BACK;
            y = 0;
        } else {
            z = Lane.LENGTH - 0.2;
            y = SWEEP_UP * Math.min(1, (t - SWEEP_DOWN - SWEEP_BACK + 1) / 5.0);
        }
        // the fallen pins the bar has reached go with it
        if (y == 0) for (int i = 0; i < pins.length; i++) {
            Physics.Body b = physics.pin(i);
            if (b.on && b.down && b.z <= z + 0.3) pins[i].remove();
        }
        org.bukkit.NamespacedKey model = game.model("bowling_sweep");
        if (model == null) return;
        Location at = new Location(world, layout().worldX(index, Lane.WIDTH / 2), layout().surface() + 0.02 + y, layout().worldZ(z), 0, 0);
        if (sweep == null || !sweep.isValid()) {
            if (t == 0) world.playSound(pinsAt(), Sound.BLOCK_PISTON_EXTEND, SoundCategory.PLAYERS, 0.5f, 0.7f);
            sweep = world.spawn(at, org.bukkit.entity.ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.FIXED);
                d.setTeleportDuration(1);
                d.setViewRange(2.5f);
                d.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
                org.bukkit.inventory.ItemStack it = new org.bukkit.inventory.ItemStack(org.bukkit.Material.PAPER);
                it.editMeta(m -> m.setItemModel(model));
                d.setItemStack(it);
                d.getPersistentDataContainer().set(PinView.TAG, PersistentDataType.BYTE, (byte) 4);
            });
        } else sweep.teleport(at);
    }

    private void dropSweep() {
        if (sweep != null) sweep.remove();
        sweep = null;
    }

    /** The sweep took the fallen pins: the same bowler's next ball, or the next bowler. */
    private void afterSweep() {
        dropSweep();
        physics.sweep();
        for (int i = 0; i < pins.length; i++) if (!physics.pin(i).on) pins[i].remove();
        world.playSound(pinsAt(), Sound.BLOCK_PISTON_CONTRACT, SoundCategory.PLAYERS, 0.5f, 0.7f);
        Seat s = bowler;
        if (s != null && !s.left && !s.score.done() && !s.score.frameOver()) startTurn(s);
        else nextBowler();
    }

    // ------------------------------------------------------------------------------------------
    // The boss bar and the board
    // ------------------------------------------------------------------------------------------

    private void drawBoard() {
        if (board == null) return;
        List<ScoreBoard.Row> rows = new ArrayList<>();
        for (Seat s : seats) rows.add(new ScoreBoard.Row(s.label(), s.colour, s.score, s == bowler && state == State.PLAYING, s.left));
        board.update(rows);
    }

    private void drawBar() {
        if (state == State.ENDING) {
            gameBar.name(Lang.mm("bowling.bar-over"));
            gameBar.progress(1f);
            return;
        }
        Seat s = bowler;
        if (s == null || phase == Phase.STARTING) {
            gameBar.name(Lang.mm("bowling.bar-starting"));
            gameBar.progress(1f);
            return;
        }
        boolean aiming = phase == Phase.AIM;
        String turn = Lang.raw(!aiming ? "bowling.bar-rolling" : s.bot ? "bowling.bar-turn-bot" : "bowling.bar-turn", "player", s.label(),
                "seconds", Math.max(0, (turnTicks + 19) / 20), "aim", Lang.raw(s.path != null ? "bowling.bar-path" : "bowling.bar-straight"));
        gameBar.name(Lang.mm("bowling.bar", "turn", turn, "frame", shownFrame, "ball", shownBall, "score", s.score.total(),
                "aim", ""));
        gameBar.color(BAR_COLOURS[s.colour % BAR_COLOURS.length]);
        gameBar.progress(aiming && !s.bot ? Math.clamp(turnTicks / (float) (game.turnSeconds() * 20), 0f, 1f) : 1f);
    }

    private static final BossBar.Color[] BAR_COLOURS = {BossBar.Color.RED, BossBar.Color.BLUE, BossBar.Color.GREEN, BossBar.Color.PURPLE};

    // ------------------------------------------------------------------------------------------
    // The end
    // ------------------------------------------------------------------------------------------

    /** Everyone bowled their ten frames: results, records, fireworks; everyone goes back in a few seconds. */
    void end() {
        if (state != State.PLAYING) return;
        state = State.ENDING;
        endTicks = END_TICKS;
        stopRollSound();
        for (Seat s : seats) stopCharge(s);
        thinking = null;
        bowler = null;
        if (ball != null) ball.remove();
        List<Seat> ranked = new ArrayList<>(seats);
        ranked.sort(Comparator.comparingInt((Seat s) -> s.score.total()).reversed());
        List<Component> lines = new ArrayList<>();
        lines.add(Lang.mm("bowling.results-head", "lane", index + 1));
        int place = 0, shown = 0, last = -1;
        int[] places = new int[ranked.size()];
        for (int k = 0; k < ranked.size(); k++) {
            Seat s = ranked.get(k);
            shown++;
            if (s.score.total() != last) place = shown;
            last = s.score.total();
            places[k] = place;
            lines.add(Lang.mm(s.left ? "bowling.results-line-left" : "bowling.results-line", "rank", place, "player", s.label(), "score", s.score.total(),
                    "strikes", s.score.strikes(), "spares", s.score.spares()));
        }
        for (Player p : audience()) for (Component c : lines) p.sendMessage(c);
        Seat top = ranked.getFirst();
        winner = !top.bot && !top.left && top.in ? top : null;
        long now = System.currentTimeMillis();
        int people = 0;
        for (Seat s : seats) if (!s.bot) people++;
        BowlingStore.With with = people > 1 ? BowlingStore.With.PEOPLE : botSeat() != null ? BowlingStore.With.BOT : BowlingStore.With.ALONE;
        for (int k = 0; k < ranked.size(); k++) {
            Seat s = ranked.get(k);
            if (s.bot || s.left || !s.score.complete()) continue;
            int total = s.score.total();
            BowlingStore.Row before = game.store().get(s.id);
            BowlingStore.Row row = game.store().record(s.id, s.name, total, s.score.strikes(), s.score.spares(), with, now);
            Player p = s.player();
            if (p != null) {
                p.showTitle(Title.title(Lang.mm("bowling.title-end", "score", total),
                        seats.size() > 1 ? Lang.mm("bowling.title-end-rank", "rank", places[k]) : Component.empty(), times(5, 50, 15)));
                p.playSound(p, places[k] == 1 ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 0.8f, 1f);
                if (before != null && total > before.best()) p.sendMessage(Lang.msg("bowling.new-best", "score", total));
                p.sendMessage(Lang.msg("bowling.my-record", "best", row.best(), "average", row.average(), "games", row.games()));
            }
            game.honour(s.id, s.name, total);
        }
        fireworks();
        drawBoard();
        drawBar();
    }

    private void fireworks() {
        Seat s = winner;
        Player p = s == null ? null : s.player();
        if (p == null || !s.in || s.left || !p.getWorld().equals(world)) return;
        Color c = Color.fromRGB(ScoreBoard.COLOURS[s.colour % ScoreBoard.COLOURS.length].value());
        Firework f = world.spawn(p.getLocation().add(0, 1.5, 0), Firework.class, fw -> {
            FireworkMeta m = fw.getFireworkMeta();
            m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(c, Color.WHITE).withFade(Color.fromRGB(0xffd36b)).build());
            m.setPower(1);
            fw.setFireworkMeta(m);
            fw.setPersistent(false);
        });
        f.getPersistentDataContainer().set(dev.stsv.core.minigame.circuit.Circuit.SAFE_FIREWORK, PersistentDataType.BYTE, (byte) 1);
    }

    /** A player leaves (why: a message key for them, or null): put back as they were. Their frames left stay empty. */
    void out(Seat s, String why) {
        if (s.left) return;
        s.left = true;
        stopCharge(s);
        s.score.leave();
        Player p = s.player();
        if (state == State.PLAYING) {
            for (Player o : audience()) if (!o.getUniqueId().equals(s.id)) o.sendMessage(Lang.msg("bowling.player-left", "player", s.name));
            // their ball not thrown yet: the next bowler is up (a ball already rolling is let roll, and counts for nothing)
            if (bowler == s && phase == Phase.AIM && humans() > 0) {
                if (ball != null) ball.remove();
                nextBowler();
            }
            drawBoard();
        }
        if (p != null) {
            p.hideBossBar(gameBar);
            if (s.power != null) p.hideBossBar(s.power);
            p.stopSound(Sound.ENTITY_MINECART_RIDING, SoundCategory.PLAYERS);
            if (s.in) game.putBack(p);
            if (why != null) p.sendMessage(Lang.msg(why));
        }
        s.in = false;
    }

    /** Ends the lane's game: everyone still in it is put back, the lane cleared (normal: it ended as a game does). */
    void close(boolean normal) {
        State was = state;
        state = State.FREE;
        stopRollSound();
        for (Seat s : List.copyOf(seats)) {
            Player p = s.player();
            if (p != null) p.hideBossBar(lobbyBar);
            if (s.in) {
                stopCharge(s);
                s.left = true;
                if (p != null) {
                    p.hideBossBar(gameBar);
                    if (s.power != null) p.hideBossBar(s.power);
                    game.putBack(p);
                    if (!normal) p.sendMessage(Lang.msg("bowling.stopped"));
                }
                s.in = false;
            } else if (p != null && !normal && was == State.LOBBY) p.sendMessage(Lang.msg("bowling.stopped"));
        }
        if (pins != null) for (PinView v : pins) v.remove();
        pins = null;
        if (ball != null) ball.remove();
        ball = null;
        if (board != null) board.close();
        board = null;
        dropSweep();
        for (Chunk c : held) c.removePluginChunkTicket(game.plugin());
        held.clear();
        seats.clear();
        host = null;
        physics = null;
        thinking = null;
        botThrow = null;
        bowler = null;
        winner = null;
        lastThrow = null;
        phase = Phase.STARTING;
    }

    /** Everyone who sees the game: the players in it. */
    List<Player> audience() {
        List<Player> out = new ArrayList<>();
        for (Seat s : seats) {
            Player p = s.player();
            if (p != null && s.in && !s.left) out.add(p);
        }
        return out;
    }

    /** Bowlers stay on their approach and the seats behind it: anyone off it is put back on their mat. */
    private void keepOnApproach() {
        for (Seat s : seats) {
            Player p = s.player();
            if (p == null || !s.in || s.left) continue;
            Location l = p.getLocation();
            boolean ok = p.getWorld().equals(world) && AlleyLayout.walkable(layout().laneX(index, l.getX()), layout().laneZ(l.getZ()))
                    && l.getY() >= layout().surface() - 0.6 && l.getY() < layout().surface() + 4;
            if (!ok) game.teleport(p, spot(s == bowler ? AlleyLayout.mark() : AlleyLayout.start(s.colour)));
        }
    }

    static Title.Times times(int in, int stay, int out) {
        return Title.Times.times(Duration.ofMillis(in * 50L), Duration.ofMillis(stay * 50L), Duration.ofMillis(out * 50L));
    }

    // ------------------------------------------------------------------------------------------

    World world() {
        return world;
    }

    Seat bowler() {
        return bowler;
    }

    /** The last ball thrown on this lane (for the admin's list). */
    Throw lastThrow() {
        return lastThrow;
    }

    Phase phase() {
        return phase;
    }

    ScoreBoard board() {
        return board;
    }
}
