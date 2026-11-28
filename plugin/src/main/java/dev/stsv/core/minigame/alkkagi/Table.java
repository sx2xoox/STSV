package dev.stsv.core.minigame.alkkagi;

import dev.stsv.core.hud.HudModule;
import dev.stsv.core.minigame.ReturnPoint;
import dev.stsv.core.minigame.circuit.WatchRules;
import dev.stsv.core.util.Lang;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.CustomModelData;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.WeatherType;
import org.bukkit.entity.Display;
import org.bukkit.entity.Firework;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

/**
 * One 장기알까기 table: its waiting room (two seats, ready, or the bot when one waits alone), then the game on its board,
 * run every tick by {@link Alkkagi}. README "미니게임 · 장기알까기" has the rules as players see them; {@link Match} has
 * them as code.
 *
 * <h2>Safe in and out</h2> As a circuit race: a player's state is written onto them ({@link ReturnPoint}) before anything
 * of theirs changes, and every way out (the end, leaving, quitting, an admin's stop, the server stopping) goes through
 * {@link #out}, which puts them back.
 *
 * <h2>A turn</h2> The player whose turn it is looks at one of their pieces and holds right click with the 튕기기 item (a
 * use that never finishes): the power ring around the piece and the power bar swell and shrink; the line the piece will
 * take shows to them alone up to the first thing it meets; letting go flicks it toward where they look (flat on the
 * board). Sneaking lets go of it. Then the board runs ({@link Physics}, a tick at a time) until all is still, and the
 * rules say who won, if anyone ({@link Match#judge}).
 */
final class Table {

    enum State { FREE, LOBBY, PLAYING, ENDING }

    /** Ticks of one sweep of the power gauge (up and down). */
    static final int GAUGE_PERIOD = 36;
    /** Ticks between the board's appearing and the first turn. */
    static final int START_DELAY = 40;
    static final int END_TICKS = 100;

    /** One of the two seats: a player, or the bot. */
    final class Seat {
        final UUID id;
        final String name;
        final boolean bot;
        boolean ready;
        boolean in;
        Piece.Side side;
        Bot.Level level = Bot.Level.NORMAL;
        BossBar power;
        // aiming
        int aim = -1;
        int chargeStart;
        int turnsTaken;
        boolean left;

        Seat(UUID id, String name, boolean bot) {
            this.id = id;
            this.name = name;
            this.bot = bot;
        }

        Player player() {
            return bot ? null : Bukkit.getPlayer(id);
        }

        String label() {
            return bot ? Lang.raw("alkkagi.bot-name", "level", level.label) : name;
        }
    }

    /** A watcher: flying over the board in spectator mode. */
    final class Watcher {
        final UUID id;
        int age, sneakAt = -1;
        boolean sneak;

        Watcher(UUID id) {
            this.id = id;
        }
    }

    final Alkkagi game;
    final int index;
    final BoardLayout layout;
    State state = State.FREE;
    final List<Seat> seats = new ArrayList<>();
    final Map<UUID, Watcher> watchers = new LinkedHashMap<>();
    UUID host;
    int lobbyTicks;
    private int tick;
    private World world;
    private Match match;
    private PieceView[] views;
    private boolean vsBot;
    private Bot.Level botLevel;
    private int turnTicks, startIn, endTicks;
    private boolean shotRunning;
    /** ticks the shot stands still after a hard hit */
    private int hitStop;
    /** impulses that count as a real knock and as a heavy one; the speed a disc leaves a streak at; the stop when a king goes over */
    private static final double HIT_MEDIUM = 3.5, HIT_HEAVY = 10, STREAK_SPEED = 5;
    private static final int KING_STOP = 6;
    private static final org.bukkit.block.data.BlockData WOOD = org.bukkit.Material.STRIPPED_BIRCH_WOOD.createBlockData();
    private Piece.Side shooter;
    private final List<Integer> lostThisShot = new ArrayList<>();
    private Match.Result result = Match.Result.NONE;
    private final BossBar lobbyBar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_20);
    private final BossBar gameBar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.GREEN, BossBar.Overlay.PROGRESS);
    private ItemDisplay ring, dot;
    private Color ringColour;
    private UUID dotFor;
    private final Set<Chunk> held = new HashSet<>();
    // the bot's turn
    private CompletableFuture<Bot.Shot> thinking;
    private int botWait;
    private Bot.Shot botShot;
    private final Random rnd = new Random();

    Table(Alkkagi game, int index, BoardLayout layout) {
        this.game = game;
        this.index = index;
        this.layout = layout;
    }

    String name() {
        return Lang.raw("alkkagi.table-name", "number", index + 1);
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

    void open() {
        state = State.LOBBY;
        lobbyTicks = game.lobbySeconds() * 20;
        tick = 0;
    }

    Seat join(Player p) {
        Seat s = new Seat(p.getUniqueId(), p.getName(), false);
        seats.add(s);
        if (host == null) host = s.id;
        p.showBossBar(lobbyBar);
        drawLobby();
        return s;
    }

    void leaveLobby(Player p) {
        seats.removeIf(s -> s.id.equals(p.getUniqueId()));
        p.hideBossBar(lobbyBar);
        if (p.getUniqueId().equals(host)) host = seats.isEmpty() ? null : seats.getFirst().id;
        if (seats.isEmpty()) close(false);
        else drawLobby();
    }

    void toggleReady(Player p) {
        Seat s = seat(p.getUniqueId());
        if (s == null) return;
        s.ready = !s.ready;
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.5f, s.ready ? 1.8f : 1.0f);
        for (Seat o : seats) {
            Player op = o.player();
            if (op != null) op.sendMessage(Lang.msg(s.ready ? "alkkagi.ready-on" : "alkkagi.ready-off", "player", s.name));
        }
        boolean all = seats.size() == 2;
        for (Seat o : seats) all &= o.ready;
        if (all && lobbyTicks > 60) lobbyTicks = 60;
        drawLobby();
    }

    /** One waits alone: against the bot at this level, now. */
    void startBot(Bot.Level level) {
        if (state != State.LOBBY || seats.size() != 1) return;
        seats.getFirst().level = level;
        Seat b = new Seat(new UUID(0, index + 1L), "bot", true);
        b.level = level;
        seats.add(b);
        begin();
    }

    int lobbySeconds() {
        return (lobbyTicks + 19) / 20;
    }

    private void drawLobby() {
        int ready = 0;
        for (Seat s : seats) if (s.ready) ready++;
        lobbyBar.name(Lang.mm(seats.size() < 2 ? "alkkagi.lobby-bar-alone" : "alkkagi.lobby-bar", "seconds", lobbySeconds(), "count", seats.size(),
                "ready", ready, "level", seats.isEmpty() ? "" : seats.getFirst().level.label));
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
                if (lobbyTicks <= 0) {
                    if (seats.size() == 1) startBot(seats.getFirst().level);
                    else begin();
                }
            }
            case PLAYING -> playTick();
            case ENDING -> {
                fallTicks();
                if (--endTicks <= 0) close(true);
                else if (endTicks % 25 == 0) fireworks();
            }
            default -> { }
        }
        if (state == State.PLAYING || state == State.ENDING) {
            if (tick % 10 == 0) keepOnWalkway();
            if (!watchers.isEmpty()) watchTick();
        }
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
        if (seats.size() < 2) {
            // the other one dropped out at the last moment: the bot sits in
            Seat b = new Seat(new UUID(0, index + 1L), "bot", true);
            b.level = seats.getFirst().level;
            seats.add(b);
        }
        vsBot = seats.stream().anyMatch(s -> s.bot);
        botLevel = vsBot ? seats.stream().filter(s -> s.bot).findFirst().orElseThrow().level : null;
        // the coin: who is 초 (and moves first)
        boolean flip = ThreadLocalRandom.current().nextBoolean();
        seats.get(0).side = flip ? Piece.Side.CHO : Piece.Side.HAN;
        seats.get(1).side = seats.get(0).side.other();
        state = State.PLAYING;
        tick = 0;
        for (int[] c : layout.chunks()) {
            Chunk ch = world.getChunkAt(c[0], c[1]);
            ch.addPluginChunkTicket(game.plugin());
            held.add(ch);
        }
        game.ensureDecor(this);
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
            if (!game.teleport(p, spot(s.side))) {
                out(s, "alkkagi.left-error");
                continue;
            }
            p.showBossBar(gameBar);
            s.power = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.GREEN, BossBar.Overlay.NOTCHED_10);
        }
        if (humans() == 0) {
            close(false);
            return;
        }
        match = new Match(game.maxTurns());
        views = new PieceView[match.size()];
        for (int i = 0; i < match.size(); i++) {
            Physics.Body b = match.physics().body(i);
            views[i] = new PieceView(i, match.side(i), match.kind(i), world, layout, game.model(Piece.model(match.side(i), match.kind(i))),
                    game.modelsSized(), game.yawOffset(), game.smoothing(), b.x, b.z);
        }
        Seat cho = seatOf(Piece.Side.CHO);
        for (Seat s : seats) if (s.left) {
            // could not be taken to the board: the other side wins at once
            end(Match.wins(s.side.other()), "alkkagi.end-left");
            return;
        }
        for (Player p : audience()) {
            p.sendMessage(Lang.msg("alkkagi.coin", "cho", cho.label(), "han", seatOf(Piece.Side.HAN).label()));
            p.playSound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.MASTER, 0.6f, 0.8f);
        }
        for (Seat s : seats) {
            Player p = s.player();
            if (p != null) p.showTitle(Title.title(Lang.mm(s.side == Piece.Side.CHO ? "alkkagi.title-cho" : "alkkagi.title-han"),
                    Lang.mm(s.side == Piece.Side.CHO ? "alkkagi.title-first" : "alkkagi.title-second"), times(5, 50, 10)));
        }
        startIn = START_DELAY;
        drawBar();
    }

    Location spot(Piece.Side side) {
        BoardLayout.Spot s = layout.start(side);
        return new Location(world, layout.worldX(s.x()), layout.baseY() + s.y(), layout.worldZ(s.z()), s.yaw(), s.pitch());
    }

    Seat seatOf(Piece.Side side) {
        for (Seat s : seats) if (s.side == side) return s;
        return null;
    }

    // ------------------------------------------------------------------------------------------
    // The game
    // ------------------------------------------------------------------------------------------

    private void playTick() {
        fallTicks();
        if (humans() == 0) {
            close(false);
            return;
        }
        if (startIn > 0) {
            if (--startIn == 0) startTurn();
            return;
        }
        if (shotRunning) {
            shotTick();
            return;
        }
        Seat s = seatOf(match.turn());
        if (s.bot) {
            botTick(s);
        } else {
            Player p = s.player();
            if (p == null || s.left) {
                // gone: the turn runs out on its own (quitting already ended the game)
                turnTicks = Math.min(turnTicks, 1);
            } else if (s.aim >= 0) chargeTick(s, p);
        }
        if (!s.bot && !shotRunning && --turnTicks <= 0) {
            timeUp(s);
            return;
        }
        if (tick % 4 == 0) drawBar();
    }

    private void startTurn() {
        Seat s = seatOf(match.turn());
        turnTicks = game.turnSeconds() * 20;
        s.aim = -1;
        if (s.bot) {
            botWait = 25 + rnd.nextInt(25);
            botShot = null;
            Match copy = match.copy();
            Piece.Side side = s.side;
            Bot.Level level = s.level;
            long seed = rnd.nextLong();
            thinking = CompletableFuture.supplyAsync(() -> Bot.choose(copy, side, level, new Random(seed)));
        } else {
            Player p = s.player();
            if (p != null) {
                HudModule.flash(p, Lang.mm(s.turnsTaken < 2 ? "alkkagi.your-turn-hint" : "alkkagi.your-turn"), s.turnsTaken < 2 ? 4000 : 1500);
                p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.7f, 1.4f);
            }
        }
        drawBar();
    }

    private void timeUp(Seat s) {
        stopAim(s);
        Player sp = s.player();
        if (sp != null && sp.isHandRaised()) sp.clearActiveItem();
        for (Player p : audience()) p.sendMessage(Lang.msg("alkkagi.time-up", "player", s.label()));
        Match.Result r = match.timeout();
        if (r != Match.Result.NONE) {
            end(r, "alkkagi.end-afk");
            return;
        }
        startTurn();
    }

    // ------------------------------------------------------------------------------------------
    // Aiming: look at a piece, hold right click, let go
    // ------------------------------------------------------------------------------------------

    /**
     * The player pressed right click with the 튕기기 item. Returns true when the use may go on (a piece of theirs is
     * picked up and the gauge runs), false when it should not start at all.
     */
    boolean press(Player p, boolean sneaking) {
        Seat s = seat(p.getUniqueId());
        if (s == null || state != State.PLAYING || match == null) return false;
        if (sneaking) {
            if (s.aim >= 0) {
                stopAim(s);
                HudModule.flash(p, Lang.mm("alkkagi.aim-cancelled"), 1200);
                p.playSound(p, Sound.UI_BUTTON_CLICK, SoundCategory.MASTER, 0.5f, 0.8f);
            }
            return false;
        }
        if (startIn > 0 || shotRunning) {
            HudModule.flash(p, Lang.mm("alkkagi.wait-rolling"), 1000);
            return false;
        }
        if (match.turn() != s.side) {
            HudModule.flash(p, Lang.mm("alkkagi.not-your-turn"), 1200);
            return false;
        }
        if (s.aim >= 0) return true;
        Location eye = p.getEyeLocation();
        Vector d = eye.getDirection();
        int id = match.pick(s.side, layout.localX(eye.getX()), eye.getY() - layout.surface(), layout.localZ(eye.getZ()), d.getX(), d.getY(), d.getZ(),
                0.4, 0.18);
        if (id < 0) {
            HudModule.flash(p, Lang.mm("alkkagi.look-at-piece"), 1500);
            return false;
        }
        s.aim = id;
        s.chargeStart = tick;
        p.playSound(p, Sound.BLOCK_WOOD_STEP, SoundCategory.MASTER, 0.6f, 1.6f);
        p.showBossBar(s.power);
        return true;
    }

    /** The power of a gauge held this many ticks: up and down, 0.05 .. 1. */
    static double gauge(int held) {
        double phase = Math.floorMod(held, GAUGE_PERIOD) / (double) GAUGE_PERIOD;
        double up = phase < 0.5 ? phase * 2 : 2 - phase * 2;
        return 0.05 + 0.95 * up;
    }

    private void chargeTick(Seat s, Player p) {
        int held = tick - s.chargeStart;
        if (!match.on(s.aim)) {
            stopAim(s);
            return;
        }
        if (p.isSneaking()) {
            stopAim(s);
            p.clearActiveItem();
            HudModule.flash(p, Lang.mm("alkkagi.aim-cancelled"), 1200);
            return;
        }
        if (held > 3 && !p.isHandRaised()) {
            release(p);
            return;
        }
        double power = gauge(held);
        double[] dir = flat(p.getLocation().getYaw());
        drawRing(s.aim, power);
        if (held % 2 == 0) drawLine(p, s, dir);
        s.power.progress((float) Math.clamp(power, 0, 1));
        s.power.color(power < 0.4 ? BossBar.Color.GREEN : power < 0.75 ? BossBar.Color.YELLOW : BossBar.Color.RED);
        s.power.name(Lang.mm("alkkagi.power-bar", "pct", Math.round(power * 100)));
        if (held % GAUGE_PERIOD == GAUGE_PERIOD / 2) p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, SoundCategory.MASTER, 0.25f, 1.9f);
    }

    /** The board's flat direction a player looks (yaw), as (dx, dz). */
    static double[] flat(float yaw) {
        double r = Math.toRadians(yaw);
        return new double[]{-Math.sin(r), Math.cos(r)};
    }

    /** The player let go of right click: the flick. */
    void release(Player p) {
        Seat s = seat(p.getUniqueId());
        if (s == null || s.aim < 0 || state != State.PLAYING || shotRunning) return;
        int held = tick - s.chargeStart;
        int id = s.aim;
        double power = gauge(held);
        double[] dir = flat(p.getLocation().getYaw());
        stopAim(s);
        if (held < 2) return;      // a tap is not a flick
        flick(s, id, Math.atan2(dir[1], dir[0]), power);
    }

    private void flick(Seat s, int id, double angle, double power) {
        if (!match.shoot(s.side, id, angle, power)) return;
        shotRunning = true;
        shooter = s.side;
        lostThisShot.clear();
        s.turnsTaken++;
        Physics.Body b = match.physics().body(id);
        Location from = new Location(world, layout.worldX(b.x), layout.surface() + 0.1, layout.worldZ(b.z));
        world.playSound(from, Sound.BLOCK_WOOD_HIT, SoundCategory.PLAYERS, 0.6f + (float) power * 0.4f, 1.5f - (float) power * 0.4f);
        world.playSound(from, Sound.ENTITY_PLAYER_ATTACK_WEAK, SoundCategory.PLAYERS, 0.3f + (float) power * 0.5f, 1.6f - (float) power * 0.5f);
        if (power > 0.7) world.playSound(from, Sound.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.5f, 1.5f);
        // dust kicked back from the finger
        world.spawnParticle(Particle.CLOUD, from.getX() - Math.cos(angle) * b.r, from.getY(), from.getZ() - Math.sin(angle) * b.r, 2 + (int) (power * 6),
                0.04, 0.02, 0.04, 0.02);
        views[id].punch(0.3f + 0.5f * (float) power);
        hitStop = 0;
        drawBar();
    }

    void stopAim(Seat s) {
        s.aim = -1;
        if (ring != null) ring.remove();
        ring = null;
        dropDot();
        Player p = s.player();
        if (p != null && s.power != null) p.hideBossBar(s.power);
    }

    /** The power ring round the piece: as wide as the power, green to red (janggi_power_ring, tinted; dust without it). */
    private void drawRing(int id, double power) {
        Piece.Kind k = match.kind(id);
        Physics.Body b = match.physics().body(id);
        float size = (float) (k.diameter + 0.25 + power * 0.9);
        // the ring's pivot is the middle of its bottom, its outer edge 1 block across at scale 1
        Location at = new Location(world, layout.worldX(b.x), layout.surface() + 0.002, layout.worldZ(b.z));
        Color c = powerColour(power);
        if (game.model("janggi_power_ring") == null) {
            int n = 18;
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * i / n;
                world.spawnParticle(Particle.DUST, at.getX() + Math.cos(a) * size / 2, layout.surface() + 0.06, at.getZ() + Math.sin(a) * size / 2, 1, 0, 0, 0, 0,
                        new Particle.DustOptions(c, 0.7f));
            }
            return;
        }
        if (ring == null || !ring.isValid()) {
            ring = world.spawn(at, ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                d.setItemStack(ringItem(c));
                d.setInterpolationDuration(2);
                d.setBrightness(new Display.Brightness(15, 15));
                d.getPersistentDataContainer().set(PieceView.TAG, PersistentDataType.BYTE, (byte) 2);
            });
            ringColour = c;
        } else if (!c.equals(ringColour) && tick % 2 == 0) {
            ring.setItemStack(ringItem(c));
            ringColour = c;
        }
        ring.setInterpolationDelay(0);
        ring.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(size, 1, size), new Quaternionf()));
    }

    /** The ring tinted (the model's tinted item: custom model data colour 0). */
    @SuppressWarnings("UnstableApiUsage")
    private static ItemStack ringItem(Color c) {
        ItemStack it = ItemStack.of(org.bukkit.Material.PAPER);
        it.setData(DataComponentTypes.ITEM_MODEL, net.kyori.adventure.key.Key.key("stsv", "janggi_power_ring_tint"));
        it.setData(DataComponentTypes.CUSTOM_MODEL_DATA, CustomModelData.customModelData().addColor(c).build());
        return it;
    }

    static Color powerColour(double power) {
        double p = Math.clamp(power, 0, 1);
        int r, g;
        if (p < 0.5) {
            r = (int) (80 + 350 * p);
            g = 220;
        } else {
            r = 255;
            g = (int) (220 - 340 * (p - 0.5));
        }
        return Color.fromRGB(Math.clamp(r, 0, 255), Math.clamp(g, 0, 255), 60);
    }

    /** The path the piece will take, to the shooter alone, up to the first thing it meets (a dot there). */
    private void drawLine(Player p, Seat s, double[] dir) {
        Physics.Body b = match.physics().body(s.aim);
        double[] hit = match.physics().firstContact(s.aim, dir[0], dir[1], 14);
        double len = hit[0];
        Color c = Color.fromRGB(s.side.rgb);
        double y = layout.surface() + 0.07;
        for (double t = b.r + 0.15; t < len; t += 0.3) {
            p.spawnParticle(Particle.DUST, layout.worldX(b.x + dir[0] * t), y, layout.worldZ(b.z + dir[1] * t), 1, 0, 0, 0, 0,
                    new Particle.DustOptions(c, 0.55f));
        }
        double ex = layout.worldX(b.x + dir[0] * len), ez = layout.worldZ(b.z + dir[1] * len);
        NamespacedKey model = game.model("janggi_aim_dot");
        if (model == null) {
            p.spawnParticle(Particle.DUST, ex, y + 0.05, ez, 2, 0.03, 0, 0.03, 0, new Particle.DustOptions(Color.WHITE, 1.1f));
            return;
        }
        Location at = new Location(world, ex, layout.surface() + 0.004, ez);
        if (dot == null || !dot.isValid() || !p.getUniqueId().equals(dotFor)) {
            dropDot();
            dotFor = p.getUniqueId();
            dot = world.spawn(at, ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setVisibleByDefault(false);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                ItemStack it = new ItemStack(org.bukkit.Material.PAPER);
                it.editMeta(m -> m.setItemModel(model));
                d.setItemStack(it);
                d.setTeleportDuration(2);
                d.setBrightness(new Display.Brightness(15, 15));
                d.getPersistentDataContainer().set(PieceView.TAG, PersistentDataType.BYTE, (byte) 2);
            });
            p.showEntity(game.plugin(), dot);
        } else dot.teleport(at);
    }

    private void dropDot() {
        if (dot != null) dot.remove();
        dot = null;
        dotFor = null;
    }

    // ------------------------------------------------------------------------------------------
    // The bot's turn
    // ------------------------------------------------------------------------------------------

    private void botTick(Seat s) {
        if (botWait > 0) botWait--;
        if (botShot == null) {
            if (thinking == null || !thinking.isDone() || botWait > 0) return;
            try {
                botShot = thinking.getNow(null);
            } catch (RuntimeException e) {
                botShot = null;
            }
            thinking = null;
            if (botShot == null || !match.canShoot(s.side, botShot.piece())) {
                // nothing it could do: the turn passes
                Match.Result r = match.next();
                if (r != Match.Result.NONE) end(r, "alkkagi.end-turns");
                else startTurn();
                return;
            }
            s.aim = botShot.piece();
            s.chargeStart = tick;
            return;
        }
        // the gauge swells to its power, then the flick
        int held = tick - s.chargeStart;
        int need = (int) Math.round(botShot.power() * GAUGE_PERIOD / 2) + 4;
        drawRing(s.aim, Math.min(botShot.power(), gauge(held)));
        if (held >= need) {
            int id = s.aim;
            stopAim(s);
            flick(s, id, botShot.angle(), botShot.power());
            botShot = null;
        }
    }

    // ------------------------------------------------------------------------------------------
    // The shot running
    // ------------------------------------------------------------------------------------------

    /**
     * Two discs met: the click, and for a real knock the chips, the squash of both discs and a beat of stillness.
     * The impulse of a middle disc at full power head-on is about 19.
     */
    private void impact(Physics.Hit h) {
        double j = h.impulse();
        Location at = new Location(world, layout.worldX(h.x()), layout.surface() + 0.2, layout.worldZ(h.z()));
        float vol = (float) Math.clamp(j / 8, 0.25, 1.0);
        world.playSound(at, Sound.BLOCK_BAMBOO_WOOD_HIT, SoundCategory.PLAYERS, vol, 1.3f + (float) Math.min(0.5, j / 20));
        world.playSound(at, Sound.BLOCK_WOOD_HIT, SoundCategory.PLAYERS, vol * 0.6f, 1.8f);
        if (j < HIT_MEDIUM) return;
        float k = (float) Math.clamp((j - HIT_MEDIUM) / (HIT_HEAVY - HIT_MEDIUM), 0, 1);
        world.playSound(at, Sound.BLOCK_WOOD_BREAK, SoundCategory.PLAYERS, 0.4f + 0.4f * k, 1.7f - 0.5f * k);
        world.spawnParticle(Particle.BLOCK, at, 4 + (int) (10 * k), 0.08, 0.04, 0.08, 0, WOOD);
        world.spawnParticle(Particle.CRIT, at, 3 + (int) (9 * k), 0.05, 0.05, 0.05, 0.25 + 0.35 * k);
        views[h.a()].punch(0.35f + 0.65f * k);
        views[h.b()].punch(0.35f + 0.65f * k);
        if (j < HIT_HEAVY) return;
        world.playSound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, SoundCategory.PLAYERS, 0.9f, 0.9f);
        world.playSound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, SoundCategory.PLAYERS, 0.7f, 1.1f);
        world.spawnParticle(Particle.ENCHANTED_HIT, at, 10, 0.1, 0.1, 0.1, 0.3);
        hitStop = Math.max(hitStop, j >= HIT_HEAVY * 1.6 ? 3 : 2);
    }

    private void shotTick() {
        Physics ph = match.physics();
        // a hard hit freezes the board for a beat
        if (hitStop > 0) {
            hitStop--;
            return;
        }
        Physics.Step step = ph.tick();
        for (int i = 0; i < match.size(); i++) {
            Physics.Body b = ph.body(i);
            if (b.on) views[i].move(b.x, b.z);
        }
        // fast discs leave a thin streak on the board
        for (int i = 0; i < match.size(); i++) {
            Physics.Body b = ph.body(i);
            if (b.on && b.speed() > STREAK_SPEED) world.spawnParticle(Particle.DUST, layout.worldX(b.x), layout.surface() + 0.05, layout.worldZ(b.z), 1, 0, 0, 0, 0,
                    new Particle.DustOptions(Color.fromRGB(0xF2E6C8), 0.6f));
        }
        // the loudest few clicks
        List<Physics.Hit> hits = new ArrayList<>(step.hits());
        hits.sort((a, b) -> Double.compare(b.impulse(), a.impulse()));
        for (int k = 0; k < Math.min(3, hits.size()); k++) impact(hits.get(k));
        for (Physics.Body b : step.fell()) {
            views[b.id].fall(b.x, b.z, b.vx, b.vz);
            lostThisShot.add(b.id);
            boolean king = match.kind(b.id) == Piece.Kind.KING;
            Location edge = new Location(world, layout.worldX(b.x), layout.surface() + 0.1, layout.worldZ(b.z));
            world.playSound(edge, Sound.BLOCK_WOOD_FALL, SoundCategory.PLAYERS, 1f, 0.8f);
            world.playSound(edge, Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, SoundCategory.PLAYERS, 0.7f, king ? 0.7f : 1.2f);
            world.spawnParticle(Particle.BLOCK, edge, king ? 24 : 10, 0.15, 0.05, 0.15, 0, WOOD);
            if (king) {
                // the king going over: the board holds its breath
                hitStop = Math.max(hitStop, KING_STOP);
                world.playSound(edge, Sound.BLOCK_ANVIL_LAND, SoundCategory.PLAYERS, 0.5f, 0.6f);
                world.playSound(edge, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 0.45f, 1.4f);
                world.spawnParticle(Particle.ENCHANTED_HIT, edge, 30, 0.3, 0.2, 0.3, 0.4);
            }
            Component line = Lang.mm(king ? "alkkagi.king-off" : "alkkagi.piece-off",
                    "side", sideTag(match.side(b.id)), "piece", match.kind(b.id).label(match.side(b.id)));
            for (Player p : audience()) HudModule.flash(p, line, 1800);
        }
        if (tick % 4 == 0) drawBar();
        if (ph.ticks() >= Physics.MAX_TICKS) ph.halt();
        if (!ph.stopped()) return;
        shotRunning = false;
        Match.Result r = match.judge(shooter);
        if (r != Match.Result.NONE) {
            boolean both = !match.kingOn(Piece.Side.CHO) && !match.kingOn(Piece.Side.HAN);
            boolean own = !match.kingOn(shooter);
            end(r, both ? "alkkagi.end-both-kings" : own ? "alkkagi.end-own-king" : match.left(shooter.other()) == 0 ? "alkkagi.end-all" : "alkkagi.end-king");
            return;
        }
        if (!lostThisShot.isEmpty()) {
            int mine = 0, theirs = 0;
            for (int id : lostThisShot) if (match.side(id) == shooter) mine++;
            else theirs++;
            Seat s = seatOf(shooter);
            for (Player p : audience()) p.sendMessage(Lang.msg("alkkagi.shot-result", "player", s.label(), "theirs", theirs, "mine", mine));
        }
        r = match.next();
        if (r != Match.Result.NONE) {
            end(r, "alkkagi.end-turns");
            return;
        }
        startTurn();
    }

    private void fallTicks() {
        if (views == null) return;
        for (PieceView v : views) {
            if (v == null) continue;
            v.fx();
            if (v.falling()) v.fallTick();
        }
    }

    // ------------------------------------------------------------------------------------------
    // The boss bar
    // ------------------------------------------------------------------------------------------

    static String sideTag(Piece.Side s) {
        return Lang.raw(s == Piece.Side.CHO ? "alkkagi.side-cho" : "alkkagi.side-han");
    }

    private void drawBar() {
        if (match == null) return;
        Seat cho = seatOf(Piece.Side.CHO), han = seatOf(Piece.Side.HAN);
        String turnLine;
        if (state == State.ENDING) turnLine = Lang.raw("alkkagi.bar-over");
        else if (startIn > 0) turnLine = Lang.raw("alkkagi.bar-starting");
        else if (shotRunning) turnLine = Lang.raw("alkkagi.bar-rolling");
        else {
            Seat s = seatOf(match.turn());
            turnLine = Lang.raw(s.bot ? "alkkagi.bar-turn-bot" : "alkkagi.bar-turn", "side", sideTag(s.side), "player", s.label(),
                    "seconds", Math.max(0, (turnTicks + 19) / 20));
        }
        gameBar.name(Lang.mm("alkkagi.bar", "cho", cho.label(), "cho_left", match.left(Piece.Side.CHO), "han", han.label(),
                "han_left", match.left(Piece.Side.HAN), "turn", turnLine, "move", match.turnNo()));
        gameBar.color(match.turn() == Piece.Side.CHO ? BossBar.Color.GREEN : BossBar.Color.RED);
        gameBar.progress(shotRunning || startIn > 0 || state == State.ENDING || seatOf(match.turn()).bot ? 1f
                : Math.clamp(turnTicks / (float) (game.turnSeconds() * 20), 0f, 1f));
    }

    // ------------------------------------------------------------------------------------------
    // The end
    // ------------------------------------------------------------------------------------------

    /** The game is over: results, records, fireworks; everyone goes back in a few seconds. */
    void end(Match.Result r, String why) {
        if (state != State.PLAYING) return;
        state = State.ENDING;
        result = r;
        endTicks = END_TICKS;
        shotRunning = false;
        for (Seat s : seats) stopAim(s);
        thinking = null;
        Piece.Side win = Match.winner(r);
        Seat winner = win == null ? null : seatOf(win), loser = win == null ? null : seatOf(win.other());
        List<Component> lines = new ArrayList<>();
        lines.add(Lang.mm("alkkagi.results-head", "move", Math.min(match.turnNo(), match.maxTurns())));
        lines.add(winner == null ? Lang.mm("alkkagi.results-draw") : Lang.mm("alkkagi.results-win", "side", sideTag(win), "player", winner.label()));
        lines.add(Lang.mm(why, "player", loser == null ? "" : loser.label()));
        lines.add(Lang.mm("alkkagi.results-left", "cho", match.left(Piece.Side.CHO), "han", match.left(Piece.Side.HAN)));
        for (Player p : audience()) for (Component c : lines) p.sendMessage(c);
        long now = System.currentTimeMillis();
        boolean ranked = !vsBot || botLevel == Bot.Level.HARD;
        for (Seat s : seats) {
            if (s.bot) continue;
            AlkkagiStore.Outcome o = win == null ? AlkkagiStore.Outcome.DRAW : win == s.side ? AlkkagiStore.Outcome.WIN : AlkkagiStore.Outcome.LOSS;
            AlkkagiStore.Row row = game.store().record(s.id, s.name, o, ranked, vsBot, now);
            Player p = s.player();
            if (p != null && !s.left) {
                p.showTitle(Title.title(Lang.mm(o == AlkkagiStore.Outcome.WIN ? "alkkagi.title-win" : o == AlkkagiStore.Outcome.LOSS ? "alkkagi.title-lose" : "alkkagi.title-draw"),
                        Component.empty(), times(5, 50, 15)));
                p.playSound(p, o == AlkkagiStore.Outcome.WIN ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.MASTER, 0.8f, 1f);
                p.sendMessage(Lang.msg(ranked ? "alkkagi.my-record" : "alkkagi.my-record-bot", "wins", row.wins(), "losses", row.losses(), "streak", row.streak(),
                        "bot_wins", row.botWins(), "bot_games", row.botGames()));
            }
            if (ranked && o == AlkkagiStore.Outcome.WIN) {
                if (AlkkagiStore.milestone(row.streak())) Bukkit.broadcast(Lang.msg("alkkagi.streak", "player", s.name, "streak", row.streak()));
                if (row.streak() >= 10) game.streakTitle(s.id);
            }
        }
        fireworks();
        drawBar();
    }

    private void fireworks() {
        Piece.Side win = Match.winner(result);
        if (win == null) return;
        Seat s = seatOf(win);
        Player p = s == null ? null : s.player();
        if (p == null || !s.in || !p.getWorld().equals(world)) return;
        Firework f = world.spawn(p.getLocation().add(0, 1.5, 0), Firework.class, fw -> {
            FireworkMeta m = fw.getFireworkMeta();
            m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(Color.fromRGB(win.rgb), Color.WHITE)
                    .withFade(Color.fromRGB(0xffd36b)).build());
            m.setPower(1);
            fw.setFireworkMeta(m);
            fw.setPersistent(false);
        });
        f.getPersistentDataContainer().set(dev.stsv.core.minigame.circuit.Circuit.SAFE_FIREWORK, PersistentDataType.BYTE, (byte) 1);
    }

    /** A player leaves (why: a message key for them, or null): put back as they were. Mid-game, the other side wins. */
    void out(Seat s, String why) {
        if (s.left) return;
        s.left = true;
        stopAim(s);
        Player p = s.player();
        if (state == State.PLAYING && match != null && s.side != null) {
            for (Player o : audience()) if (!o.getUniqueId().equals(s.id)) o.sendMessage(Lang.msg("alkkagi.opponent-left", "player", s.name));
            end(Match.wins(s.side.other()), "alkkagi.end-left");
        }
        if (p != null) {
            p.hideBossBar(gameBar);
            if (s.power != null) p.hideBossBar(s.power);
            if (s.in) game.putBack(p);
            if (why != null) p.sendMessage(Lang.msg(why));
        }
        s.in = false;
    }

    /** Ends the table: everyone still in it is put back, the board cleared (normal: it ended as a game does). */
    void close(boolean normal) {
        State was = state;
        state = State.FREE;
        for (Seat s : List.copyOf(seats)) {
            Player p = s.player();
            if (p != null) p.hideBossBar(lobbyBar);
            if (s.in) {
                stopAim(s);
                s.left = true;
                if (p != null) {
                    p.hideBossBar(gameBar);
                    if (s.power != null) p.hideBossBar(s.power);
                    game.putBack(p);
                    if (!normal) p.sendMessage(Lang.msg("alkkagi.stopped"));
                }
                s.in = false;
            } else if (p != null && !normal && was == State.LOBBY) p.sendMessage(Lang.msg("alkkagi.stopped"));
        }
        for (Watcher w : List.copyOf(watchers.values())) unwatch(w, normal ? "alkkagi.watch-ended" : "alkkagi.stopped", true);
        if (views != null) for (PieceView v : views) if (v != null) v.remove();
        views = null;
        if (ring != null) ring.remove();
        ring = null;
        dropDot();
        for (Chunk c : held) c.removePluginChunkTicket(game.plugin());
        held.clear();
        seats.clear();
        host = null;
        match = null;
        thinking = null;
        botShot = null;
        shotRunning = false;
        startIn = 0;
        result = Match.Result.NONE;
    }

    /** Everyone who sees the game: the players in it and the watchers. */
    List<Player> audience() {
        List<Player> out = new ArrayList<>();
        for (Seat s : seats) {
            Player p = s.player();
            if (p != null && s.in && !s.left) out.add(p);
        }
        for (Watcher w : watchers.values()) {
            Player p = Bukkit.getPlayer(w.id);
            if (p != null) out.add(p);
        }
        return out;
    }

    /** Players stay on the walkway: anyone off it (over the gutter's walls, under the floor) is put back on their mat. */
    private void keepOnWalkway() {
        for (Seat s : seats) {
            Player p = s.player();
            if (p == null || !s.in || s.left || !p.getWorld().equals(world)) continue;
            Location l = p.getLocation();
            double x = layout.localX(l.getX()), z = layout.localZ(l.getZ());
            boolean ok = BoardLayout.walkable(x, z) && l.getY() >= layout.baseY() + 1.5 && l.getY() < layout.baseY() + 9;
            if (!ok) game.teleport(p, spot(s.side));
        }
    }

    static Title.Times times(int in, int stay, int out) {
        return Title.Times.times(Duration.ofMillis(in * 50L), Duration.ofMillis(stay * 50L), Duration.ofMillis(out * 50L));
    }

    // ------------------------------------------------------------------------------------------
    // 관전
    // ------------------------------------------------------------------------------------------

    boolean watch(Player p) {
        p.closeInventory();
        if (p.isInsideVehicle()) p.leaveVehicle();
        ReturnPoint.save(p);
        p.getInventory().clear();
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setGameMode(GameMode.SPECTATOR);
        if (p.getGameMode() != GameMode.SPECTATOR) {
            game.putBack(p);
            p.sendMessage(Lang.msg("alkkagi.watch-error"));
            return false;
        }
        p.setPlayerTime(6000, false);
        p.setPlayerWeather(WeatherType.CLEAR);
        BoardLayout.Spot a = layout.above();
        if (!game.teleport(p, new Location(world, layout.worldX(a.x()), layout.baseY() + a.y(), layout.worldZ(a.z()), a.yaw(), a.pitch()))) {
            game.putBack(p);
            p.sendMessage(Lang.msg("alkkagi.watch-error"));
            return false;
        }
        watchers.put(p.getUniqueId(), new Watcher(p.getUniqueId()));
        p.showBossBar(gameBar);
        p.sendMessage(Lang.msg("alkkagi.watch-start", "cho", seatOf(Piece.Side.CHO).label(), "han", seatOf(Piece.Side.HAN).label()));
        HudModule.flash(p, Lang.mm("alkkagi.watch-hint"), 4000);
        return true;
    }

    void unwatch(Watcher w, String why, boolean home) {
        if (watchers.remove(w.id) == null) return;
        Player p = Bukkit.getPlayer(w.id);
        if (p == null) return;
        p.hideBossBar(gameBar);
        if (home) {
            game.putBack(p);
            if (why != null) p.sendMessage(Lang.msg(why));
        }
    }

    private void watchTick() {
        double[] box = layout.watchBox();
        for (Watcher w : List.copyOf(watchers.values())) {
            Player p = Bukkit.getPlayer(w.id);
            if (p == null) {
                unwatch(w, null, false);
                continue;
            }
            if (p.getGameMode() != GameMode.SPECTATOR || !p.getWorld().equals(world)) {
                unwatch(w, "alkkagi.watch-lost", true);
                continue;
            }
            w.age++;
            boolean sneak = p.getCurrentInput().isSneak();
            if (sneak && !w.sneak) {
                if (WatchRules.leaves(w.sneakAt, w.age)) {
                    w.sneak = sneak;
                    unwatch(w, "alkkagi.watch-left", true);
                    continue;
                }
                w.sneakAt = w.age;
                HudModule.flash(p, Lang.mm("alkkagi.watch-leave-confirm"), 3000);
            }
            w.sneak = sneak;
            if (w.age % 10 == 0) {
                Location l = p.getLocation();
                double[] in = WatchRules.inside(l.getX(), l.getY(), l.getZ(), layout.worldX(box[0]), layout.worldX(box[1]), layout.baseY() + box[2],
                        layout.baseY() + box[3], layout.worldZ(box[4]), layout.worldZ(box[5]), 0);
                if (in != null) {
                    if (p.getSpectatorTarget() != null) p.setSpectatorTarget(null);
                    game.teleport(p, new Location(world, in[0], in[1], in[2], l.getYaw(), l.getPitch()));
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------

    World world() {
        return world;
    }

    Match match() {
        return match;
    }

    boolean vsBot() {
        return vsBot;
    }
}
