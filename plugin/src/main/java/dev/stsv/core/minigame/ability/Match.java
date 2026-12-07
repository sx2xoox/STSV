package dev.stsv.core.minigame.ability;

import dev.stsv.core.hud.HudModule;
import dev.stsv.core.minigame.ReturnPoint;
import dev.stsv.core.minigame.ability.kit.Abilities;
import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.AbilitySpec;
import dev.stsv.core.minigame.ability.kit.BasicFx;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Decoys;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Host;
import dev.stsv.core.minigame.ability.kit.Illusions;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Scheduler;
import dev.stsv.core.minigame.ability.kit.Status;
import dev.stsv.core.minigame.ability.kit.TempBlocks;
import dev.stsv.core.minigame.ability.kit.UltGauge;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/**
 * One 능력자 대전 match (or one player's practice yard, {@link #practice}): the waiting room, the reveal, the
 * preparation, the fight and the results ({@link MatchClock}), and the {@link Host} its abilities run in.
 *
 * <h2>Safe in and out</h2> A player's state is written onto them ({@link ReturnPoint}) before anything of theirs changes
 * (in the waiting room nothing does: they stay where they are); then their things are put away, other systems' modifiers
 * are taken off ({@link Suspend}) and they go to their spawn. Every way out (the end, /나가기, a quit, an admin's stop,
 * the server stopping) goes through {@link #out}: the match's modifiers and hidings off, then {@link ReturnPoint} back.
 *
 * <h2>Damage</h2> Everything that hurts someone in the match comes through {@link #damageEvent} (vanilla hits and the
 * kit's {@link #damage}): the hooks in their order, the ledger, the gauge, and a lethal hit never kills: it is cancelled
 * and the player is out ({@link #eliminate}), so nothing of the server's death handling runs.
 */
final class Match implements Host {

    enum Mode { BATTLE, PRACTICE }

    private static final NamespacedKey HEALTH = new NamespacedKey("stsv", "ability_health");
    private static final NamespacedKey HOLD = new NamespacedKey("stsv", "ability_hold");
    private static final UUID NOBODY = new UUID(0, 0);

    final AbilityBattle battle;
    final Mode mode;
    final int yard;
    final World world;
    final int ox, oy, oz;
    final MatchClock clock;
    final Map<UUID, Fighter> fighters = new LinkedHashMap<>();
    final Set<UUID> watchers = new HashSet<>();
    private final Scheduler scheduler;
    private final dev.stsv.core.minigame.ability.kit.stage.StageWorld stageWorld;
    private final dev.stsv.core.minigame.ability.kit.stage.StagePlayer stage;
    private final Status status = new Status();
    private final TempBlocks temp;
    private final Decoys decoys = new Decoys();
    private final Illusions illusions;
    final Ledger ledger = new Ledger();
    Zone zone;
    long now, fightTick = -1;
    final Deque<Component> feed = new ArrayDeque<>();
    final List<String> lastResults = new ArrayList<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, WorldBorder> borders = new HashMap<>();
    private final BossBar lobbyBar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.PURPLE, BossBar.Overlay.NOTCHED_20);
    private final Deque<Pending> pending = new ArrayDeque<>();
    private final List<Freeze> freezes = new ArrayList<>();
    private final Map<UUID, List<ItemDisplay>> reels = new HashMap<>();
    private final List<Mannequin> dummies = new ArrayList<>();
    private final Map<UUID, Long> dummyHit = new HashMap<>();
    private final Set<String> teams = new HashSet<>();
    private List<ArenaPlan.Spot> spawns;
    private boolean closed;
    UUID winner;

    private record Pending(LivingEntity by, Hit.Kind kind, String skill, boolean projectile) {}

    private record Freeze(UUID owner, Location center, double radius, long until) {}

    Match(AbilityBattle battle, Mode mode, int yard, World world) {
        this.battle = battle;
        this.mode = mode;
        this.yard = yard;
        this.world = world;
        this.ox = mode == Mode.PRACTICE ? ArenaPlan.yardX(yard) : ArenaPlan.ORIGIN_X;
        this.oy = ArenaPlan.BASE_Y;
        this.oz = ArenaPlan.ORIGIN_Z;
        AbilityBattle.Settings s = battle.settings();
        this.clock = mode == Mode.PRACTICE ? new MatchClock(1, 1, 1, Integer.MAX_VALUE / 2, 1, 1)
                : new MatchClock(s.lobbyTicks(), s.revealTicks(), s.prepTicks(), s.fightTicks(), s.resultTicks(), s.minPlayers());
        this.scheduler = new Scheduler(battle.plugin().getLogger());
        // every effect display is also tracked by the scheduler for its owner (a hard lifetime: nothing outlives a match)
        this.stageWorld = new dev.stsv.core.minigame.ability.kit.stage.StageWorld(world, s.fx().viewRange(), (owner, e) -> scheduler.track(owner, e, 20 * 30));
        this.stage = new dev.stsv.core.minigame.ability.kit.stage.StagePlayer(stageWorld, s.fx());
        this.temp = new TempBlocks(battle.journal(mode == Mode.PRACTICE ? "yard" + yard : "battle"), battle.plugin().getLogger());
        this.illusions = new Illusions(battle.plugin());
        this.spawns = mode == Mode.PRACTICE ? List.of(ArenaPlan.yardStart()) : battle.spawns();
    }

    // ------------------------------------------------------------------------------------------
    // Asked from outside
    // ------------------------------------------------------------------------------------------

    MatchClock.Phase phase() {
        return clock.phase();
    }

    boolean lobby() {
        return clock.phase() == MatchClock.Phase.LOBBY;
    }

    boolean fighting() {
        return clock.phase() == MatchClock.Phase.FIGHT;
    }

    boolean closed() {
        return closed;
    }

    Fighter fighter(UUID id) {
        return fighters.get(id);
    }

    /** In this match's arena right now (a fighter who entered, alive or watching, or a watcher). */
    boolean present(UUID id) {
        Fighter f = fighters.get(id);
        return (f != null && f.entered && !f.gone) || watchers.contains(id);
    }

    boolean aliveFighter(Entity e) {
        Fighter f = e instanceof Player ? fighters.get(e.getUniqueId()) : null;
        return f != null && f.entered && f.alive && !f.gone;
    }

    List<Fighter> alive() {
        List<Fighter> out = new ArrayList<>();
        for (Fighter f : fighters.values()) if (f.entered && f.alive && !f.gone) out.add(f);
        return out;
    }

    int waiting() {
        int n = 0;
        for (Fighter f : fighters.values()) if (!f.gone) n++;
        return n;
    }

    boolean ownsEntity(Entity e) {
        return dummies.contains(e) || decoys.decoy(e) != null || decoys.real(e) != null;
    }

    Location center() {
        return new Location(world, ox + 0.5, oy + 1, oz + 0.5);
    }

    // ------------------------------------------------------------------------------------------
    // The waiting room
    // ------------------------------------------------------------------------------------------

    void join(Player p) {
        Fighter f = new Fighter(p);
        fighters.put(p.getUniqueId(), f);
        p.showBossBar(lobbyBar);
        drawLobby();
    }

    void leaveLobby(Player p) {
        fighters.remove(p.getUniqueId());
        p.hideBossBar(lobbyBar);
        drawLobby();
    }

    void toggleReady(Player p) {
        Fighter f = fighters.get(p.getUniqueId());
        if (f == null) return;
        f.ready = !f.ready;
        p.sendMessage(Lang.msg(f.ready ? "ability.ready-on" : "ability.ready-off"));
        drawLobby();
    }

    private boolean allReady() {
        if (fighters.size() >= battle.settings().maxPlayers()) return true;
        for (Fighter f : fighters.values()) if (!f.ready) return false;
        return !fighters.isEmpty();
    }

    private void drawLobby() {
        int ready = 0;
        for (Fighter f : fighters.values()) if (f.ready) ready++;
        int need = battle.settings().minPlayers();
        lobbyBar.name(fighters.size() < need ? Lang.mm("ability.lobby-bar-wait", "count", fighters.size(), "need", need)
                : Lang.mm("ability.lobby-bar", "seconds", (clock.left() + 19) / 20, "count", fighters.size(), "max", battle.settings().maxPlayers(),
                "ready", ready));
        lobbyBar.progress(fighters.size() < need ? 1f : Math.clamp(clock.left() / (float) battle.settings().lobbyTicks(), 0f, 1f));
    }

    // ------------------------------------------------------------------------------------------
    // Every tick
    // ------------------------------------------------------------------------------------------

    void tick() {
        if (closed) return;
        now++;
        MatchClock.Phase before = clock.phase();
        int players = before == MatchClock.Phase.LOBBY ? fighters.size() : alive().size();
        if (mode == Mode.PRACTICE) players = Math.max(2, players);
        MatchClock.Phase after = clock.tick(players, before == MatchClock.Phase.LOBBY && allReady());
        if (after != before) changed(before, after);
        switch (clock.phase()) {
            case LOBBY -> {
                if (now % 5 == 0) drawLobby();
                if (now % 20 == 0) {
                    int s = (clock.left() + 19) / 20;
                    if (s <= 5 && s > 0 && fighters.size() >= battle.settings().minPlayers()) for (Fighter f : fighters.values()) {
                        Player p = f.player();
                        if (p != null) p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, SoundCategory.MASTER, 0.7f, 1.2f + (5 - s) * 0.1f);
                    }
                }
            }
            case REVEAL -> revealTick();
            case PREP -> prepTick();
            case FIGHT -> fightTick();
            case RESULTS -> resultsTick();
            default -> { }
        }
        if (closed) return;
        scheduler.tick();
        stage.tick();
        status.tick(now);
        temp.tick(now);
        illusions.tick(now);
        freezes.removeIf(f -> f.until <= now);
        if (now % 5 == 0) battle.hud().drawAll(this);
    }

    private void changed(MatchClock.Phase from, MatchClock.Phase to) {
        try {
            if (mode == Mode.PRACTICE) {
                if (to == MatchClock.Phase.FIGHT) beginFight();
                else if (to == MatchClock.Phase.RESULTS || to == MatchClock.Phase.CLOSED) close(true);
                return;
            }
            switch (to) {
                case REVEAL -> enterAll();
                case PREP -> beginPrep();
                case FIGHT -> beginFight();
                case RESULTS -> finish(from == MatchClock.Phase.LOBBY || from == MatchClock.Phase.REVEAL);
                case CLOSED -> close(true);
                default -> { }
            }
        } catch (RuntimeException e) {
            battle.plugin().getLogger().log(Level.SEVERE, "[능력자 대전] 경기 진행 오류: 경기를 끝냄", e);
            close(false);
        }
    }

    // ------------------------------------------------------------------------------------------
    // In: state written, things away, to the spawns, the reveal
    // ------------------------------------------------------------------------------------------

    private void enterAll() {
        for (Fighter f : fighters.values()) {
            Player p = f.player();
            if (p != null) p.hideBossBar(lobbyBar);
        }
        List<Fighter> list = new ArrayList<>(fighters.values());
        java.util.Collections.shuffle(list);
        int slot = 0;
        for (Fighter f : list) {
            Player p = f.player();
            String why = p == null ? "ability.not-now" : battle.cannotPlay(p, this);
            if (why != null) {
                fighters.remove(f.id);
                if (p != null) p.sendMessage(Lang.msg(why));
                continue;
            }
            f.spawn = slot++ % spawns.size();
            if (!enter(f, p)) fighters.remove(f.id);
        }
        if (mode == Mode.BATTLE && fighters.size() < 2) {
            for (Fighter f : fighters.values()) {
                Player p = f.player();
                if (p != null) p.sendMessage(Lang.msg("ability.too-few"));
            }
            close(false);
            return;
        }
        // the abilities: different for everyone while the pool allows
        List<String> pool = battle.catalog().ids();
        List<String> picks = Catalog.assign(pool, fighters.size(), () -> ThreadLocalRandom.current().nextDouble());
        int i = 0;
        for (Fighter f : fighters.values()) {
            f.spec = battle.catalog().get(picks.get(i++));
            f.rerolls = battle.settings().rerolls();
            f.gauge = battle.settings().gauge();
        }
        if (mode == Mode.BATTLE) for (Fighter f : fighters.values()) startReel(f);
    }

    /** One player into the arena. False if the trip failed (they are put back). */
    private boolean enter(Fighter f, Player p) {
        p.closeInventory();
        if (p.isInsideVehicle()) p.leaveVehicle();
        ReturnPoint.save(p);
        f.entered = true;
        p.getInventory().clear();
        p.setGameMode(GameMode.ADVENTURE);
        for (var e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
        battle.suspend().strip(p);
        setHealth(p);
        p.setFoodLevel(20);
        p.setSaturation(5);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setAllowFlight(false);
        p.setFlying(false);
        p.setLevel(0);
        p.setExp(0);
        p.setPlayerTime(battle.settings().time(), false);
        p.setPlayerWeather(org.bukkit.WeatherType.CLEAR);
        ArenaPlan.Spot s = spawns.get(f.spawn);
        Location to = new Location(world, ox + s.x(), oy + s.y(), oz + s.z(), s.yaw(), 0);
        if (!battle.teleport(p, to)) {
            out(f, "ability.left-error");
            return false;
        }
        hold(p, mode == Mode.BATTLE);
        return true;
    }

    private void setHealth(Player p) {
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max != null) {
            max.removeModifier(HEALTH);
            double extra = battle.settings().maxHealth() - max.getValue();
            if (Math.abs(extra) > 0.01) max.addTransientModifier(new AttributeModifier(HEALTH, extra, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
            p.setHealth(max.getValue());
        }
    }

    /** Held in place (the reveal): no walking, no jumping. */
    private static void hold(Player p, boolean on) {
        for (Attribute a : new Attribute[]{Attribute.MOVEMENT_SPEED, Attribute.JUMP_STRENGTH}) {
            AttributeInstance in = p.getAttribute(a);
            if (in == null) continue;
            in.removeModifier(HOLD);
            if (on) in.addTransientModifier(new AttributeModifier(HOLD, -1, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        }
    }

    // ------------------------------------------------------------------------------------------
    // The reveal: a reel of ability cards spinning round each head, slowing down onto theirs
    // ------------------------------------------------------------------------------------------

    private static final int REEL = 8, SPIN_TICKS = 64;

    private void startReel(Fighter f) {
        Player p = f.player();
        if (p == null) return;
        List<String> pool = new ArrayList<>(battle.catalog().ids());
        java.util.Collections.shuffle(pool);
        List<String> faces = new ArrayList<>();
        for (int i = 0; i < REEL; i++) faces.add(pool.get(i % pool.size()));
        int chosen = ThreadLocalRandom.current().nextInt(REEL);
        faces.set(chosen, f.spec.id());
        List<ItemDisplay> list = new ArrayList<>();
        Location head = p.getLocation().add(0, 2.4, 0);
        for (int i = 0; i < REEL; i++) {
            String id = faces.get(i);
            ItemDisplay d = world.spawn(head, ItemDisplay.class, x -> {
                x.setPersistent(false);
                ItemStack it = new ItemStack(Material.PAPER);
                it.editMeta(m -> m.setItemModel(BattleArt.iconModel(id)));
                x.setItemStack(it);
                x.setBillboard(Display.Billboard.VERTICAL);
                x.setTeleportDuration(1);
                x.setBrightness(new Display.Brightness(15, 15));
                x.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.7f), new Quaternionf()));
            });
            scheduler.track(NOBODY, d, battle.settings().revealTicks() + battle.settings().prepTicks() + 20);
            list.add(d);
        }
        reels.put(f.id, list);
        // the turn that ends with the chosen card in front of their face
        double front = Math.toRadians(p.getLocation().getYaw() + 90);
        double base = 2 * Math.PI * chosen / REEL;
        double turn = front - base;
        turn = turn - Math.floor(turn / (2 * Math.PI)) * 2 * Math.PI + 2 * Math.PI * (4 + ThreadLocalRandom.current().nextInt(2));
        f.reelTurn = turn;
        f.reelChosen = chosen;
        f.reelFaces = faces;
    }

    private void revealTick() {
        long t = clock.inPhase();
        for (Fighter f : fighters.values()) {
            Player p = f.player();
            List<ItemDisplay> reel = reels.get(f.id);
            if (p == null || reel == null) continue;
            double k = Math.min(1, t / (double) SPIN_TICKS);
            double eased = 1 - Math.pow(1 - k, 3);
            double turn = f.reelTurn * eased;
            Location head = p.getLocation().add(0, 1.6, 0);
            int front = -1;
            double best = 9;
            for (int i = 0; i < reel.size(); i++) {
                double a = 2 * Math.PI * i / REEL + turn;
                ItemDisplay d = reel.get(i);
                if (!d.isValid()) continue;
                d.teleport(head.clone().add(Math.cos(a) * 1.5, Math.sin(t * 0.25 + i) * 0.06, Math.sin(a) * 1.5));
                double toFront = Math.abs(Math.atan2(Math.sin(a - Math.toRadians(p.getLocation().getYaw() + 90)), Math.cos(a - Math.toRadians(p.getLocation().getYaw() + 90))));
                if (toFront < best) {
                    best = toFront;
                    front = i;
                }
            }
            if (t <= SPIN_TICKS && front >= 0 && front != f.reelShown) {
                f.reelShown = front;
                AbilitySpec s = battle.catalog().get(f.reelFaces.get(front));
                if (s != null) {
                    p.showTitle(BattleArt.title(BattleArt.badge(s), Component.empty(), 0, 10, 0));
                    p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, SoundCategory.MASTER, 0.8f, 0.8f + (float) k);
                    p.playSound(p, Sound.UI_BUTTON_CLICK, SoundCategory.MASTER, 0.25f, 1.8f);
                }
            }
            if (t == SPIN_TICKS) landReel(f, p, reel);
            if (t > SPIN_TICKS) floatCard(f, p, reel);
        }
    }

    private void landReel(Fighter f, Player p, List<ItemDisplay> reel) {
        AbilitySpec s = f.spec;
        p.showTitle(BattleArt.title(BattleArt.badge(s), BattleArt.weaponLine(s), 0, 50, 10));
        p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.MASTER, 0.7f, 1.3f);
        p.playSound(p, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.MASTER, 1f, 1.2f);
        int rgb = Integer.parseInt(s.color().substring(1), 16);
        Location head = p.getLocation().add(0, 2.6, 0);
        Fx.burst(head, rgb, 30, 0.12);
        world.spawnParticle(Particle.END_ROD, head, 20, 0.2, 0.3, 0.2, 0.08);
        for (int i = 0; i < reel.size(); i++) {
            ItemDisplay d = reel.get(i);
            if (i == f.reelChosen) {
                Fx.grow(d, new Vector3f(), 1.3f, 8);
                continue;
            }
            Fx.grow(d, new Vector3f(0, -0.3f, 0), 0.01f, 6);
            scheduler.later(NOBODY, "reel", 7, d::remove);
        }
        for (Player o : audience()) if (!o.equals(p)) o.sendMessage(Lang.msg("ability.revealed-other", "player", f.name, "ability", "<" + s.color() + ">" + s.name()));
        p.sendMessage(Lang.msg("ability.revealed", "ability", "<" + s.color() + ">" + s.name()));
        for (String line : s.lore()) p.sendMessage(Text.mm("  " + line));
    }

    private void floatCard(Fighter f, Player p, List<ItemDisplay> reel) {
        if (f.reelChosen < 0 || f.reelChosen >= reel.size()) return;
        ItemDisplay d = reel.get(f.reelChosen);
        if (d.isValid()) d.teleport(p.getLocation().add(0, 2.7 + Math.sin(now * 0.12) * 0.08, 0));
    }

    private void clearReel(Fighter f) {
        List<ItemDisplay> r = reels.remove(f.id);
        if (r != null) for (ItemDisplay d : r) if (d.isValid()) d.remove();
    }

    // ------------------------------------------------------------------------------------------
    // Preparation and the fight's start
    // ------------------------------------------------------------------------------------------

    private void beginPrep() {
        for (Fighter f : fighters.values()) {
            Player p = f.player();
            if (p == null || !f.entered) continue;
            hold(p, false);
            giveWeapon(f, p, true);
            p.sendMessage(Lang.msg(f.rerolls > 0 ? "ability.prep-reroll" : "ability.prep", "seconds", battle.settings().prepTicks() / 20));
        }
    }

    private void giveWeapon(Fighter f, Player p, boolean prep) {
        p.getInventory().clear();
        p.getInventory().setItem(0, Weapons.weapon(f.spec, prep));
        p.getInventory().setHeldItemSlot(0);
        if (mode == Mode.PRACTICE) battle.practiceTools(p);
    }

    private void prepTick() {
        long left = clock.left();
        for (Fighter f : fighters.values()) {
            Player p = f.player();
            if (p == null || !f.entered) continue;
            List<ItemDisplay> reel = reels.get(f.id);
            if (reel != null) floatCard(f, p, reel);
            if (left <= 60 && left % 20 == 0 && left > 0) {
                p.showTitle(BattleArt.title(Component.text(String.valueOf(left / 20), NamedTextColor.GOLD), Component.empty(), 0, 18, 2));
                p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 1f, 0.9f);
            }
        }
    }

    /** Sneak + right click in the preparation: another ability (once by default). */
    void reroll(Player p) {
        Fighter f = fighters.get(p.getUniqueId());
        if (f == null || clock.phase() != MatchClock.Phase.PREP) {
            p.sendMessage(Lang.msg("ability.reroll-not-now"));
            return;
        }
        if (f.rerolls <= 0) {
            HudModule.flash(p, Lang.mm("ability.reroll-none"), 1500);
            return;
        }
        List<String> taken = new ArrayList<>();
        for (Fighter o : fighters.values()) if (o != f && o.spec != null) taken.add(o.spec.id());
        String next = Catalog.reroll(battle.catalog().ids(), f.spec.id(), taken, () -> ThreadLocalRandom.current().nextDouble());
        f.rerolls--;
        f.spec = battle.catalog().get(next);
        giveWeapon(f, p, f.rerolls > 0);
        p.showTitle(BattleArt.title(BattleArt.badge(f.spec), BattleArt.weaponLine(f.spec), 0, 40, 10));
        p.playSound(p, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 0.7f, 1.4f);
        List<ItemDisplay> reel = reels.get(f.id);
        if (reel != null && f.reelChosen >= 0 && f.reelChosen < reel.size()) {
            ItemStack it = new ItemStack(Material.PAPER);
            it.editMeta(m -> m.setItemModel(BattleArt.iconModel(f.spec.id())));
            reel.get(f.reelChosen).setItemStack(it);
        }
        p.sendMessage(Lang.msg("ability.rerolled", "ability", "<" + f.spec.color() + ">" + f.spec.name()));
        for (String line : f.spec.lore()) p.sendMessage(Text.mm("  " + line));
    }

    private void beginFight() {
        fightTick = 0;
        AbilityBattle.Settings s = battle.settings();
        if (mode == Mode.BATTLE) {
            double[] fc = Zone.finalCenter(ox + 0.5, oz + 0.5, ArenaPlan.PLAY_R, s.zoneEnd(), s.zoneOffset(),
                    ThreadLocalRandom.current().nextDouble(), ThreadLocalRandom.current().nextDouble());
            zone = new Zone(ox + 0.5, oz + 0.5, ArenaPlan.PLAY_R + 2, s.zoneEnd(), fc[0], fc[1], s.zoneDelayTicks(), s.zoneShrinkTicks(), s.zoneDamage());
        }
        for (Fighter f : fighters.values()) {
            Player p = f.player();
            if (p == null || !f.entered) continue;
            clearReel(f);
            startAbility(f, p);
            if (mode == Mode.BATTLE) {
                p.showTitle(BattleArt.title(BattleArt.banner(BattleArt.FIGHT), Lang.mm("ability.fight-sub"), 0, 30, 8));
                p.playSound(p, Sound.EVENT_RAID_HORN, SoundCategory.MASTER, 0.9f, 1.1f);
                BossBar bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
                bars.put(f.id, bar);
                p.showBossBar(bar);
                WorldBorder b = Bukkit.createWorldBorder();
                b.setCenter(ox + 0.5, oz + 0.5);
                b.setSize((ArenaPlan.BARRIER_R + 60) * 2);
                b.setWarningDistance(0);
                borders.put(f.id, b);
                p.setWorldBorder(b);
            }
        }
        for (UUID w : watchers) {
            Player p = Bukkit.getPlayer(w);
            if (p != null) p.showTitle(BattleArt.title(BattleArt.banner(BattleArt.FIGHT), Component.empty(), 0, 30, 8));
        }
    }

    private void startAbility(Fighter f, Player p) {
        Ability a = Abilities.create(f.spec.id());
        f.ability = a;
        f.ctx = new Ctx(this, p, f.spec);
        f.cooldownUntil = 0;
        f.started = true;
        f.ultReadyTold = false;
        giveWeapon(f, p, false);
        if (a == null) return;
        guard(f, "bind", () -> a.bind(f.ctx));
        guard(f, "start", a::start);
    }

    /** Practice: another ability now. */
    void practicePick(Player p, AbilitySpec spec) {
        Fighter f = fighters.get(p.getUniqueId());
        if (f == null) return;
        stopAbility(f);
        f.spec = spec;
        startAbility(f, p);
        f.gauge.fill();
        p.showTitle(BattleArt.title(BattleArt.badge(spec), BattleArt.weaponLine(spec), 0, 30, 8));
        p.playSound(p, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 0.6f, 1.5f);
        for (String line : spec.lore()) p.sendMessage(Text.mm("  " + line));
    }

    void practiceReady(Player p) {
        Fighter f = fighters.get(p.getUniqueId());
        if (f == null) return;
        f.cooldownUntil = 0;
        f.gauge.fill();
        p.setCooldown(Weapons.COOLDOWN, 0);
        HudModule.flash(p, Lang.mm("ability.practice-ready"), 1200);
        p.playSound(p, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.MASTER, 0.6f, 1.6f);
    }

    private void stopAbility(Fighter f) {
        if (f.ability != null) guard(f, "end", f.ability::end);
        f.ability = null;
        f.started = false;
        scheduler.release(f.id);
        stage.release(f.id);
        temp.release(f.id);
        illusions.release(f.id);
        Player p = f.player();
        if (p != null) status.cleanse(p);
    }

    /** Runs an ability's hook; an exception is logged with the ability and swallowed. */
    void guard(Fighter f, String hook, Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            battle.plugin().getLogger().log(Level.WARNING, "[능력자 대전] 능력 '" + (f.spec == null ? "?" : f.spec.id()) + "' " + hook + " 오류 (경기는 계속)", e);
        }
    }

    // ------------------------------------------------------------------------------------------
    // The fight's tick
    // ------------------------------------------------------------------------------------------

    private void fightTick() {
        fightTick++;
        for (Fighter f : fighters.values()) {
            if (!f.entered || !f.alive || f.gone) continue;
            Player p = f.player();
            if (p == null) continue;
            if (f.ability != null) {
                Ability a = f.ability;
                guard(f, "tick", () -> a.tick(now));
            }
            gaugeDisplay(f, p);
            if (now % 10 == 0) bounds(f, p);
            if (fightTick % 20 == 0) second(f, p);
        }
        if (zone != null && now % 4 == 0) drawZone();
        if (mode == Mode.PRACTICE) dummyTick();
    }

    private void gaugeDisplay(Fighter f, Player p) {
        int pct = f.gauge.percent();
        if (p.getLevel() != pct) p.setLevel(pct);
        float exp = (float) Math.clamp(f.gauge.value() / UltGauge.FULL, 0, 0.999);
        if (Math.abs(p.getExp() - exp) > 0.004) p.setExp(exp);
        if (f.gauge.full() && !f.ultReadyTold) {
            f.ultReadyTold = true;
            HudModule.flash(p, Lang.mm("ability.ult-ready", "ult", f.spec.ultimate().name()), 2500);
            p.playSound(p, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.MASTER, 0.8f, 1.6f);
        }
        if (!f.gauge.full()) f.ultReadyTold = false;
        if (f.gauge.full() && now % 10 == 0) Fx.dust(p.getLocation().add(0, 0.2, 0), Integer.parseInt(f.spec.color().substring(1), 16), 1f, 2, 0.3);
    }

    /** Kept inside: anyone past the wall or under the island goes back to their spawn. */
    private void bounds(Fighter f, Player p) {
        Location l = p.getLocation();
        boolean out = l.getY() < oy - 10 || (mode == Mode.BATTLE ? Math.hypot(l.getX() - ox - 0.5, l.getZ() - oz - 0.5) > ArenaPlan.BARRIER_R + 1
                : Math.abs(l.getX() - ox) > ArenaPlan.YARD_HALF + 2 || Math.abs(l.getZ() - oz) > ArenaPlan.YARD_HALF + 2);
        if (!out) return;
        ArenaPlan.Spot s = spawns.get(f.spawn % spawns.size());
        teleport(p, new Location(world, ox + s.x(), oy + s.y(), oz + s.z(), s.yaw(), 0));
        p.setFallDistance(0);
    }

    private void second(Fighter f, Player p) {
        AbilityBattle.Settings s = battle.settings();
        f.gauge.second(now);
        // out of combat a while: a slow heal
        if (now - f.lastHurt > s.regenAfterTicks() && p.getHealth() < maxHealth(p)) heal(p, s.regenPerSecond());
        if (zone != null) {
            Location l = p.getLocation();
            boolean outside = zone.outside(l.getX(), l.getZ(), fightTick);
            WorldBorder b = borders.get(f.id);
            if (b != null) b.setWarningDistance(outside ? (int) b.getSize() : 0);
            if (outside) {
                damage(null, p, zone.damagePerSecond(fightTick), Hit.Kind.ZONE, Lang.raw("ability.zone-name"), false);
                HudModule.flash(p, Lang.mm("ability.zone-outside"), 1100);
            }
        }
        if (zone != null && fightTick == zone.delay() - 200) tellAll("ability.zone-soon");
        if (zone != null && fightTick == zone.delay()) {
            tellAll("ability.zone-start");
            for (Player a : audience()) a.playSound(a, Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.MASTER, 0.8f, 0.6f);
        }
        if (mode == Mode.BATTLE && clock.left() == 60 * 20) tellAll("ability.time-left-minute");
    }

    private void drawZone() {
        double r = zone.radius(fightTick), cx = zone.centerX(fightTick), cz = zone.centerZ(fightTick);
        Particle.DustOptions edge = Fx.dust(0xB45CFF, 1.6f), core = Fx.dust(0xE8D0FF, 0.9f);
        for (Player p : audience()) {
            Location l = p.getLocation();
            double d = Math.hypot(l.getX() - cx, l.getZ() - cz);
            if (Math.abs(d - r) > 24) continue;
            double a0 = Math.atan2(l.getZ() - cz, l.getX() - cx), span = 24 / Math.max(4, r);
            int n = (int) Math.max(8, span * r / 0.8);
            for (int i = 0; i <= n; i++) {
                double a = a0 - span + 2 * span * i / n;
                double x = cx + Math.cos(a) * r, z = cz + Math.sin(a) * r;
                for (int k = 0; k < 4; k++) {
                    double y = l.getY() - 1 + k * 1.3 + ((now / 4 + i) % 3) * 0.4;
                    p.spawnParticle(Particle.DUST, x, y, z, 1, 0, 0, 0, 0, k == 0 ? core : edge);
                }
            }
        }
    }

    private void tellAll(String key) {
        for (Player p : audience()) p.sendMessage(Lang.msg(key));
    }

    // ------------------------------------------------------------------------------------------
    // Input: left click, right click, F
    // ------------------------------------------------------------------------------------------

    /** A left-click swing with the weapon (an attack or into the air). */
    void swing(Player p) {
        Fighter f = fighters.get(p.getUniqueId());
        if (f == null || !f.alive || f.spec == null || !fighting() || f.ability == null) return;
        if (!status.canAct(p)) return;
        if (now - f.lastRightClick <= 2) return;      // the swing a right click on a block sends
        AbilitySpec.Weapon w = f.spec.weapon();
        double charge = charge(f);
        f.lastSwing = now;
        Ability a = f.ability;
        if (w.attack() == AbilitySpec.Attack.MELEE)
            guard(f, "basicFx", () -> basicFx(f).swing(new VfxWorld(f.ctx), () -> basicCast(f), pose(p), charge, now));
        if (w.attack() == AbilitySpec.Attack.MELEE && charge >= 0.9) sweep(f, p, w);
        // the ability's own swing extras only with a charged swing (a staff's click is gated by its bolt interval below)
        if (w.attack() != AbilitySpec.Attack.MELEE || charge >= 0.9) guard(f, "swing", a::swing);
        if (w.attack() != AbilitySpec.Attack.BOLT || now - f.lastBolt < w.interval()) return;
        f.lastBolt = now;
        Location eye = p.getEyeLocation();
        Projectile shot = f.ctx.projectile(eye.clone().add(eye.getDirection().multiply(0.4)).add(0, -0.15, 0), eye.getDirection())
                .speed(w.boltSpeed()).range(w.range()).radius(0.35)
                .onHit((t, at) -> damage(p, t, w.damage(), Hit.Kind.BASIC, w.name(), true));
        // the weapon's own look under the ability's (BasicFx): its flare now, its head and tail riding on it, its end
        guard(f, "basicFx", () -> {
            VfxWorld sink = new VfxWorld(f.ctx);
            BasicFx.Shot look = basicFx(f).shot(sink, () -> basicCast(f), pose(p), (int) Math.ceil(w.range() / Math.max(0.1, w.boltSpeed())));
            shot.under(at -> look.fly(sink, VfxWorld.v(at), VfxWorld.v(at.getDirection())),
                    at -> look.end(sink, VfxWorld.v(at), VfxWorld.v(at.getDirection())));
        });
        guard(f, "bolt", () -> a.bolt(shot));
        shot.launch();
    }

    /** Secondary targets of a sweep take this share of the weapon's damage. */
    private static final double SWEEP_SHARE = 0.7;

    /**
     * A charged melee swing hits what its effect covers, not only the body under the crosshair: a slash everyone in
     * the arc, a thrust everyone on the line, a smash everyone round where it lands. Whoever the vanilla hit landed
     * on (this same tick, before the swing arrives) took the full blow already; without one the nearest takes it.
     * The others take {@link #SWEEP_SHARE}. Nothing through walls.
     */
    private void sweep(Fighter f, Player p, AbilitySpec.Weapon w) {
        Location feet = p.getLocation();
        Vector look = feet.getDirection().setY(0);
        if (look.lengthSquared() < 1e-6) return;
        look.normalize();
        double reach = w.reach();
        Shape shape;
        Location centre = feet;
        switch (w.fx()) {
            case THRUST -> shape = Shape.line(look, reach + 1.0, 0.7);
            case SMASH -> {
                shape = Shape.circle(2.0);
                centre = feet.clone().add(look.clone().multiply(Math.max(1.2, reach * 0.65)));
            }
            case FIST -> shape = Shape.cone(look, Math.toRadians(35), reach + 0.3);
            default -> shape = Shape.cone(look, Math.toRadians(60), reach + 0.5);
        }
        boolean hadVictim = f.basicVictimAt == now && f.basicVictim != null;
        List<LivingEntity> in = new ArrayList<>();
        for (LivingEntity t : targetsOf(f.id)) {
            if (!t.isValid() || !t.getWorld().equals(feet.getWorld())) continue;
            if (hadVictim && t.getUniqueId().equals(f.basicVictim)) continue;
            if (Math.abs(t.getLocation().getY() - feet.getY()) > 2.5) continue;
            if (shape.contains(centre, t) && p.hasLineOfSight(t)) in.add(t);
        }
        if (in.isEmpty()) return;
        in.sort(java.util.Comparator.comparingDouble(t -> t.getLocation().distanceSquared(feet)));
        boolean first = !hadVictim;
        for (LivingEntity t : in) {
            damage(p, t, first ? w.damage() : w.damage() * SWEEP_SHARE, Hit.Kind.BASIC, w.name(), false);
            first = false;
        }
    }

    /** How charged the weapon was at this swing (0..1): ticks since the last swing against its attacks a second. */
    private double charge(Fighter f) {
        return Math.min(1, (now - f.lastSwing) * f.spec.weapon().speed() / 20.0);
    }

    /** The displays one basic attack of f may use. */
    private dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast basicCast(Fighter f) {
        return stage.cast(f.id, dev.stsv.core.minigame.ability.kit.stage.Limits.Tier.BASIC);
    }

    private BasicFx basicFx(Fighter f) {
        if (f.basic == null || f.basic.style() != f.spec.weapon().fx() || !f.basic.palette().equals(f.spec.palette())) f.basic = new BasicFx(f.spec);
        return f.basic;
    }

    private static BasicFx.Pose pose(Player p) {
        Location eye = p.getEyeLocation();
        return new BasicFx.Pose(VfxWorld.v(eye), VfxWorld.v(eye.getDirection()), p.getLocation().getY());
    }

    /** A landed basic hit's look on the victim (the burst, the slash mark, the sound). */
    private void basicHit(Fighter af, Player by, LivingEntity victim, boolean projectile) {
        if (af.ctx == null || af.spec == null) return;
        guard(af, "basicFx", () -> basicFx(af).hit(new VfxWorld(af.ctx), () -> basicCast(af), pose(by), VfxWorld.v(Ctx.middle(victim)), charge(af), now, projectile));
    }

    /** A right click with the weapon. */
    void rightClick(Player p) {
        Fighter f = fighters.get(p.getUniqueId());
        if (f == null || !f.alive) return;
        f.lastRightClick = now;
        if (clock.phase() == MatchClock.Phase.PREP && p.isSneaking()) {
            reroll(p);
            return;
        }
        if (!fighting() || f.ability == null) return;
        if (!status.canCast(p)) {
            HudModule.flash(p, Lang.mm("ability.cannot-cast"), 900);
            return;
        }
        int left = f.cooldownLeft(now);
        if (left > 0) {
            HudModule.flash(p, Lang.mm("ability.cooldown", "seconds", String.format(java.util.Locale.ROOT, "%.1f", left / 20.0)), 800);
            p.playSound(p, Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.MASTER, 0.4f, 0.6f);
            return;
        }
        Ability a = f.ability;
        Result[] r = {null};
        guard(f, "active", () -> r[0] = a.active());
        if (r[0] == null) return;
        if (!r[0].success()) {
            if (r[0].reason() != null) HudModule.flash(p, Text.mm("<gray>" + r[0].reason()), 1200);
            return;
        }
        f.cooldownUntil = now + f.spec.cooldownTicks();
        p.setCooldown(Weapons.COOLDOWN, f.spec.cooldownTicks());
    }

    /** F. */
    void ultimate(Player p) {
        Fighter f = fighters.get(p.getUniqueId());
        if (f == null || !f.alive || !fighting() || f.ability == null) return;
        if (!f.gauge.full()) {
            HudModule.flash(p, Lang.mm("ability.ult-not-ready", "percent", f.gauge.percent()), 900);
            return;
        }
        if (!status.canCast(p)) {
            HudModule.flash(p, Lang.mm("ability.cannot-cast"), 900);
            return;
        }
        Ability a = f.ability;
        Result[] r = {null};
        guard(f, "ultimate", () -> r[0] = a.ultimate());
        if (r[0] == null) return;
        if (!r[0].success()) {
            if (r[0].reason() != null) HudModule.flash(p, Text.mm("<gray>" + r[0].reason()), 1200);
            return;
        }
        f.gauge.spend(now);
        announceUlt(f, p);
    }

    private void announceUlt(Fighter f, Player p) {
        String c = f.spec.color();
        p.showTitle(BattleArt.title(BattleArt.banner(BattleArt.ULT), Text.mm("<" + c + "><b>" + f.spec.ultimate().name()), 0, 22, 6));
        Component line = Lang.msg("ability.ult-announce", "player", f.name, "ability", "<" + c + ">" + f.spec.name(), "ult", "<" + c + ">" + f.spec.ultimate().name());
        for (Player o : audience()) {
            o.sendMessage(line);
            if (!o.equals(p)) {
                HudModule.flash(o, Lang.mm("ability.ult-flash", "player", f.name, "ult", "<" + c + ">" + f.spec.ultimate().name()), 1800);
                o.playSound(p.getLocation(), Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, SoundCategory.PLAYERS, 1.2f, 0.8f);
            }
        }
        p.playSound(p, Sound.ENTITY_ILLUSIONER_CAST_SPELL, SoundCategory.MASTER, 1f, 0.9f);
        Fx.burst(p.getLocation().add(0, 1.2, 0), Integer.parseInt(c.substring(1), 16), 24, 0.15);
    }

    // ------------------------------------------------------------------------------------------
    // Damage
    // ------------------------------------------------------------------------------------------

    /** Resolves who is behind a vanilla hit (a fighter swinging, a shooter), or null. */
    private static LivingEntity attacker(EntityDamageEvent e) {
        if (!(e instanceof EntityDamageByEntityEvent by)) return null;
        Entity d = by.getDamager();
        if (d instanceof LivingEntity l) return l;
        if (d instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof LivingEntity l) return l;
        return null;
    }

    /** Every damage event on someone of this match (at the highest priority: this match has the last word). */
    void damageEvent(EntityDamageEvent e) {
        Entity victimE = e.getEntity();
        Pending pend = pending.peek();
        LivingEntity by = pend != null ? pend.by : attacker(e);
        // a stand-in (an illusion of someone): the hit goes to who it shows
        LivingEntity real = decoys.real(victimE);
        if (real != null) {
            e.setCancelled(true);
            if (by != null && pend == null && real.isValid()) damage(by, real, e.getDamage(), Hit.Kind.BASIC, weaponName(by), false);
            return;
        }
        Decoys.Decoy decoy = decoys.decoy(victimE);
        if (decoy != null) {
            e.setCancelled(true);
            if (by != null && isEnemy(decoy.owner(), by) && fighting()) {
                Fighter of = fighters.get(decoy.owner());
                Hit.Kind kind = pend != null ? pend.kind : Hit.Kind.BASIC;
                if (by instanceof Player bp && pend == null && boltWeapon(bp)) return;     // a staff's swing hits by its bolt
                if (of != null) guard(of, "clone", () -> decoy.onHit().accept(by, kind));
            }
            return;
        }
        if (!(victimE instanceof LivingEntity victim)) return;
        boolean dummy = dummies.contains(victim);
        Fighter vf = victim instanceof Player ? fighters.get(victim.getUniqueId()) : null;
        if (!dummy && (vf == null || !vf.entered || vf.gone)) return;
        if (!fighting() || (vf != null && !vf.alive)) {
            e.setCancelled(true);
            if (vf != null && e.getCause() == EntityDamageEvent.DamageCause.VOID) bounds(vf, (Player) victim);
            return;
        }
        EntityDamageEvent.DamageCause cause = e.getCause();
        if (cause == EntityDamageEvent.DamageCause.VOID || cause == EntityDamageEvent.DamageCause.FALL || cause == EntityDamageEvent.DamageCause.SUFFOCATION
                || cause == EntityDamageEvent.DamageCause.CRAMMING) {
            e.setCancelled(true);
            return;
        }
        Hit.Kind kind;
        String skill;
        boolean projectile;
        if (pend != null) {
            kind = pend.kind;
            skill = pend.skill;
            projectile = pend.projectile;
        } else if (by != null) {
            kind = Hit.Kind.BASIC;
            skill = weaponName(by);
            projectile = e instanceof EntityDamageByEntityEvent x && x.getDamager() instanceof org.bukkit.entity.Projectile;
            if (by instanceof Player bp) {
                Fighter af = fighters.get(bp.getUniqueId());
                if (af == null || !af.alive || !status.canAct(bp) || boltWeapon(bp)) {
                    e.setCancelled(true);
                    return;
                }
            }
        } else {
            kind = Hit.Kind.OTHER;
            skill = "";
            projectile = false;
        }
        if (by != null && by.equals(victim)) {
            e.setCancelled(true);
            return;
        }
        if (by instanceof Player bp && !isEnemy(bp.getUniqueId(), victim)) {
            e.setCancelled(true);
            return;
        }
        Hit hit = new Hit(by, victim, e.getDamage(), kind, projectile, skill);
        Fighter af = by instanceof Player ? fighters.get(by.getUniqueId()) : null;
        boolean deep = pending.size() > 3;
        if (af != null && af.ability != null && !deep) guard(af, "beforeDeal", () -> af.ability.beforeDeal(hit));
        if (vf != null && vf.ability != null && !deep) guard(vf, "beforeTake", () -> vf.ability.beforeTake(hit));
        if (hit.cancelled() || hit.amount() <= 0) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(false);
        e.setDamage(hit.amount());
        double finalDamage = e.getFinalDamage();
        double health = victim.getHealth();
        double landed = Math.min(finalDamage, health);
        UUID byId = by == null ? null : by.getUniqueId();
        // the books
        if (vf != null) {
            ledger.hit(vf.id, byId, landed, hit.skill(), now);
            vf.taken += landed;
            vf.lastHurt = now;
            vf.gauge.taken(landed, now);
        }
        if (af != null) {
            af.dealt += landed;
            af.gauge.dealt(landed, kind == Hit.Kind.ULTIMATE, now);
        }
        if (by instanceof Player bp && landed > 0 && anyCtx() != null) Fx.number(af != null && af.ctx != null ? af.ctx : anyCtx(), Ctx.middle(victim).add(0, 0.5, 0), landed,
                kind == Hit.Kind.BASIC ? 0xFFFFFF : af != null && af.ctx != null ? af.ctx.rgb() : 0xFFFFFF, landed >= 6, viewersOf(bp));
        if (kind == Hit.Kind.BASIC && pend == null && af != null) {
            af.basicVictim = victim.getUniqueId();
            af.basicVictimAt = now;
        }
        if (kind == Hit.Kind.BASIC && by instanceof Player bp && af != null && landed > 0) basicHit(af, bp, victim, projectile);
        // vanilla drops the sprint of whoever lands a sprinting hit; in a fight that is every other swing, so give it back
        if (kind == Hit.Kind.BASIC && !projectile && by instanceof Player sp && sp.isSprinting())
            scheduler.later(NOBODY, "sprint", 2, () -> {
                if (sp.isValid() && !sp.isSprinting() && sp.getFoodLevel() > 6 && !sp.isSneaking()) sp.setSprinting(true);
            });
        if (dummy) {
            dummyHit.put(victim.getUniqueId(), now);
            if (finalDamage >= health) {
                e.setCancelled(true);
                dummyDown((Mannequin) victim, by);
            } else {
                scheduler.later(NOBODY, "dummy", 1, () -> nameDummy((Mannequin) victim));
            }
        } else if (finalDamage >= health) {
            e.setCancelled(true);
            if (victim instanceof Player vp) vp.playHurtAnimation(0);
            Fighter victimF = vf;
            eliminate(victimF, byId, hit.skill(), cause == EntityDamageEvent.DamageCause.VOID ? "void" : null);
            return;
        }
        if (!deep) {
            if (af != null && af.ability != null) guard(af, "dealt", () -> af.ability.dealt(hit));
            if (vf != null && vf.ability != null) guard(vf, "taken", () -> vf.ability.taken(hit));
        }
    }

    private Ctx anyCtx() {
        for (Fighter f : fighters.values()) if (f.ctx != null) return f.ctx;
        return null;
    }

    private Collection<Player> viewersOf(Player attacker) {
        List<Player> out = new ArrayList<>();
        out.add(attacker);
        for (UUID w : watchers) {
            Player p = Bukkit.getPlayer(w);
            if (p != null) out.add(p);
        }
        for (Fighter f : fighters.values()) if (!f.alive && f.entered && !f.gone) {
            Player p = f.player();
            if (p != null) out.add(p);
        }
        return out;
    }

    private boolean boltWeapon(Player p) {
        Fighter f = fighters.get(p.getUniqueId());
        return f != null && f.spec != null && f.spec.weapon().attack() == AbilitySpec.Attack.BOLT;
    }

    private String weaponName(LivingEntity by) {
        Fighter f = by instanceof Player ? fighters.get(by.getUniqueId()) : null;
        return f == null || f.spec == null ? "" : f.spec.weapon().name();
    }

    @Override
    public void damage(LivingEntity by, LivingEntity target, double amount, Hit.Kind kind, String skill, boolean projectile) {
        if (target == null || !target.isValid() || amount <= 0 || closed) return;
        if (pending.size() > 6) return;
        Decoys.Decoy decoy = decoys.decoy(target);
        if (decoy != null) {
            if (by != null && isEnemy(decoy.owner(), by)) {
                Fighter of = fighters.get(decoy.owner());
                if (of != null) guard(of, "clone", () -> decoy.onHit().accept(by, kind));
            }
            return;
        }
        LivingEntity real = decoys.real(target);
        if (real != null) target = real;
        int iframes = target.getNoDamageTicks();
        Vector v = target.getVelocity();
        pending.push(new Pending(by, kind, skill, projectile));
        try {
            target.setNoDamageTicks(0);
            DamageSource.Builder src = DamageSource.builder(DamageType.MAGIC);
            if (by != null) src.withCausingEntity(by).withDirectEntity(by);
            target.damage(amount, src.build());
        } finally {
            pending.pop();
            if (target.isValid()) {
                target.setVelocity(v);
                target.setNoDamageTicks(Math.min(iframes, 10));
            }
        }
    }

    @Override
    public void heal(LivingEntity who, double amount) {
        if (who == null || !who.isValid() || who.isDead()) return;
        if (who instanceof Player p) {
            Fighter f = fighters.get(p.getUniqueId());
            if (f == null || !f.alive) return;
        }
        double max = maxHealth(who);
        who.setHealth(Math.min(max, who.getHealth() + amount));
    }

    private static double maxHealth(LivingEntity e) {
        AttributeInstance a = e.getAttribute(Attribute.MAX_HEALTH);
        return a == null ? 20 : a.getValue();
    }

    // ------------------------------------------------------------------------------------------
    // Out of the fight
    // ------------------------------------------------------------------------------------------

    /** A fighter is out: the kill's credit, the feed, then they watch from where they fell. */
    void eliminate(Fighter f, UUID finalBy, String finalSkill, String how) {
        if (f == null || !f.alive || closed) return;
        if (mode == Mode.PRACTICE) {
            Player p = f.player();
            if (p != null) {
                p.setHealth(maxHealth(p));
                status.cleanse(p);
                HudModule.flash(p, Lang.mm("ability.practice-down"), 1500);
                ArenaPlan.Spot s = ArenaPlan.yardStart();
                teleport(p, new Location(world, ox + s.x(), oy + s.y(), oz + s.z(), s.yaw(), 0));
            }
            return;
        }
        int place = alive().size();
        f.alive = false;
        f.place = place;
        Ledger.Credit credit = ledger.credit(f.id, finalBy, finalSkill, fightTick < 0 ? now : now);
        Fighter killer = credit.killer() == null ? null : fighters.get(credit.killer());
        Player victim = f.player();
        if (killer != null) {
            killer.kills++;
            Player kp = killer.player();
            if (kp != null && killer.alive) {
                killer.gauge.add(battle.settings().killGauge());
                heal(kp, battle.settings().killHeal());
                kp.playSound(kp, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 0.6f, 1.8f);
                HudModule.flash(kp, Lang.mm("ability.you-killed", "player", f.name), 1800);
                if (killer.ability != null && victim != null) guard(killer, "killed", () -> killer.ability.killed(victim));
            }
        }
        for (UUID a : credit.assists()) {
            Fighter af = fighters.get(a);
            if (af != null) af.assists++;
        }
        feedLine(f, killer, credit);
        stopAbility(f);
        if (victim != null) {
            Location at = victim.getLocation();
            corpse(f, victim, at);
            victim.getInventory().clear();
            victim.setFireTicks(0);
            victim.setHealth(maxHealth(victim));
            status.forget(victim);
            victim.setLevel(0);
            victim.setExp(0);
            victim.setGameMode(GameMode.SPECTATOR);
            teleport(victim, at.clone().add(0, 2.5, 0));
            victim.showTitle(BattleArt.title(BattleArt.banner(BattleArt.OUT), Lang.mm("ability.out-sub", "place", place,
                    "killer", killer == null ? Lang.raw("ability.nobody") : killer.name), 4, 50, 12));
            victim.playSound(victim, Sound.ENTITY_WITHER_SPAWN, SoundCategory.MASTER, 0.35f, 1.6f);
            victim.sendMessage(Lang.msg("ability.out-hint"));
        }
    }

    private void corpse(Fighter f, Player p, Location at) {
        Location c = at.clone();
        world.spawnParticle(Particle.SOUL, c.clone().add(0, 1, 0), 16, 0.3, 0.5, 0.3, 0.04);
        world.spawnParticle(Particle.DUST, c.clone().add(0, 1, 0), 30, 0.4, 0.6, 0.4, 0, Fx.dust(0x8E1B1B, 1.6f));
        world.playSound(c, Sound.ENTITY_PLAYER_DEATH, SoundCategory.PLAYERS, 1f, 1f);
        world.playSound(c, Sound.BLOCK_BELL_RESONATE, SoundCategory.PLAYERS, 0.6f, 0.7f);
        if (f.ctx == null) return;
        try {
            var body = f.ctx.clone(p, c).body().life(80).spawn();
            scheduler.track(NOBODY, body.entity(), 80);
        } catch (RuntimeException ex) {
            battle.plugin().getLogger().fine("corpse: " + ex.getMessage());
        }
    }

    private void feedLine(Fighter victim, Fighter killer, Ledger.Credit credit) {
        String vAb = "<" + victim.spec.color() + ">" + victim.spec.name();
        Component line;
        if (killer == null) {
            line = Lang.mm("ability.feed-self", "victim", victim.name, "victim_ability", vAb);
        } else {
            String kAb = "<" + killer.spec.color() + ">" + killer.spec.name();
            String skill = credit.skill().isEmpty() ? killer.spec.weapon().name() : credit.skill();
            line = Lang.mm("ability.feed", "killer", killer.name, "killer_ability", kAb, "skill", "<" + killer.spec.color() + ">" + skill,
                    "victim", victim.name, "victim_ability", vAb);
        }
        if (!credit.assists().isEmpty()) {
            List<String> names = new ArrayList<>();
            for (UUID a : credit.assists()) {
                Fighter af = fighters.get(a);
                if (af != null) names.add(af.name);
            }
            line = line.append(Lang.mm("ability.feed-assist", "players", String.join(", ", names)));
        }
        feed.addFirst(line);
        while (feed.size() > 5) feed.removeLast();
        Component chat = Text.mm(Lang.prefix()).append(line).append(Lang.mm("ability.feed-left", "count", alive().size()));
        for (Player p : audience()) p.sendMessage(chat);
        battle.hud().refreshBoard();
    }

    /** A fighter leaves for good (/나가기, a quit): out of the fight (a loss), then home. */
    void leave(Player p, boolean quit) {
        Fighter f = fighters.get(p.getUniqueId());
        if (watchers.remove(p.getUniqueId())) {
            outWatcher(p);
            return;
        }
        if (f == null) return;
        if (!f.entered) {
            leaveLobby(p);
            return;
        }
        if (f.alive && fighting() && mode == Mode.BATTLE) eliminate(f, null, "", "left");
        out(f, quit ? null : "ability.left");
    }

    /** Puts a fighter back home (every way out comes here). */
    void out(Fighter f, String messageKey) {
        if (f.gone) return;
        f.gone = true;
        clearReel(f);
        stopAbility(f);
        Player p = f.player();
        if (p == null) return;
        p.hideBossBar(lobbyBar);
        BossBar bar = bars.remove(f.id);
        if (bar != null) p.hideBossBar(bar);
        if (borders.remove(f.id) != null) p.setWorldBorder(null);
        illusions.releaseViewer(p);
        status.forget(p);
        hold(p, false);
        p.setCooldown(Weapons.COOLDOWN, 0);
        battle.suspend().restore(p);
        HudModule.clearFlash(p);
        if (f.entered) {
            AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) max.removeModifier(HEALTH);
            battle.putBack(p);
        }
        if (messageKey != null) p.sendMessage(Lang.msg(messageKey));
    }

    // ------------------------------------------------------------------------------------------
    // Watching
    // ------------------------------------------------------------------------------------------

    void watch(Player p) {
        p.closeInventory();
        if (p.isInsideVehicle()) p.leaveVehicle();
        ReturnPoint.save(p);
        watchers.add(p.getUniqueId());
        p.getInventory().clear();
        battle.suspend().strip(p);
        p.setGameMode(GameMode.SPECTATOR);
        p.setPlayerTime(battle.settings().time(), false);
        battle.teleport(p, center().add(0, 18, 24).setDirection(new Vector(0, -0.6, -1)));
        p.sendMessage(Lang.msg("ability.watch-hint"));
    }

    private void outWatcher(Player p) {
        illusions.releaseViewer(p);
        battle.suspend().restore(p);
        battle.putBack(p);
    }

    /** Watchers and the fallen stay over the arena. */
    void keepWatchers() {
        for (Player p : audience()) {
            if (p.getGameMode() != GameMode.SPECTATOR) continue;
            Location l = p.getLocation();
            double r = mode == Mode.BATTLE ? ArenaPlan.BARRIER_R + 24 : ArenaPlan.YARD_HALF + 20;
            if (!l.getWorld().equals(world) || Math.hypot(l.getX() - ox, l.getZ() - oz) > r || l.getY() < oy - 20 || l.getY() > oy + 70)
                teleport(p, center().add(0, 18, 0));
        }
    }

    // ------------------------------------------------------------------------------------------
    // The end
    // ------------------------------------------------------------------------------------------

    private void finish(boolean fellApart) {
        if (mode == Mode.PRACTICE) {
            close(true);
            return;
        }
        for (Fighter f : fighters.values()) {
            if (f.ability != null) stopAbility(f);
            Player p = f.player();
            if (p != null && f.entered && !f.gone) status.forget(p);
        }
        if (fellApart || fightTick < 0) {
            for (Player p : audience()) p.sendMessage(Lang.msg("ability.cancelled"));
            return;
        }
        // places: the last one standing first; at the time limit kills, then health
        List<Fighter> standing = alive();
        standing.sort(Comparator.comparingInt((Fighter f) -> f.kills).reversed()
                .thenComparing(Comparator.comparingDouble((Fighter f) -> {
                    Player p = f.player();
                    return p == null ? 0 : p.getHealth();
                }).reversed()));
        for (int i = 0; i < standing.size(); i++) standing.get(i).place = i + 1;
        Fighter win = standing.isEmpty() ? null : standing.getFirst();
        winner = win == null ? null : win.id;
        List<Fighter> ranked = new ArrayList<>(fighters.values());
        ranked.removeIf(f -> !f.entered);
        ranked.sort(Comparator.comparingInt(f -> f.place == 0 ? 99 : f.place));
        Fighter mvp = null;
        for (Fighter f : ranked) if (mvp == null || f.score() > mvp.score()) mvp = f;
        // the screen
        for (Player p : audience()) {
            boolean won = win != null && p.getUniqueId().equals(win.id);
            Component sub = win == null ? Lang.mm("ability.draw") : Lang.mm("ability.winner-sub", "player", win.name,
                    "ability", "<" + win.spec.color() + ">" + win.spec.name());
            p.showTitle(BattleArt.title(won ? BattleArt.banner(BattleArt.VICTORY) : Text.mm("<gold><b>" + (win == null ? "무승부" : win.name)), sub, 5, 80, 20));
            p.playSound(p, won ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, SoundCategory.MASTER, 0.9f, 1f);
            p.sendMessage(Lang.msg("ability.result-head", "time", MatchClock.clock(fightTick)));
            for (Fighter f : ranked) {
                p.sendMessage(Lang.mm("ability.result-line", "place", f.place, "player", f.name, "ability", "<" + f.spec.color() + ">" + f.spec.name(),
                        "kills", f.kills, "assists", f.assists, "damage", Math.round(f.dealt)));
            }
            if (mvp != null) p.sendMessage(Lang.mm("ability.result-mvp", "player", mvp.name, "kills", mvp.kills, "damage", Math.round(mvp.dealt)));
        }
        lastResults.clear();
        for (Fighter f : ranked) lastResults.add(f.place + ". " + f.name + " (" + f.spec.name() + ") " + f.kills + "킬");
        if (win != null) {
            Player wp = win.player();
            if (wp != null) {
                hold(wp, false);
                for (int i = 0; i < 6; i++) {
                    int k = i;
                    scheduler.later(NOBODY, "victory", 1 + i * 12, () -> {
                        if (!wp.isOnline()) return;
                        Location l = wp.getLocation().add(Math.cos(k) * 2, 3 + k % 2, Math.sin(k) * 2);
                        Fx.burst(l, Integer.parseInt(win.spec.color().substring(1), 16), 40, 0.2);
                        world.spawnParticle(Particle.TOTEM_OF_UNDYING, l, 40, 0.4, 0.4, 0.4, 0.4);
                        world.playSound(l, Sound.ENTITY_FIREWORK_ROCKET_BLAST, SoundCategory.PLAYERS, 1f, 1f);
                    });
                }
            }
        }
        battle.recordGame(this, ranked, win);
    }

    private void resultsTick() {
        if (now % 20 == 0) keepWatchers();
    }

    /** Everyone home, everything gone. */
    void close(boolean normal) {
        if (closed) return;
        for (Fighter f : fighters.values()) {
            Player p = f.player();
            if (p != null) p.hideBossBar(lobbyBar);
            clearReel(f);
            if (f.entered && !f.gone) out(f, null);
        }
        for (UUID w : new ArrayList<>(watchers)) {
            Player p = Bukkit.getPlayer(w);
            if (p != null) outWatcher(p);
        }
        watchers.clear();
        closed = true;
        stage.releaseAll();
        stageWorld.clear();
        scheduler.releaseAll();
        temp.releaseAll();
        status.forgetAll();
        illusions.releaseAll();
        decoys.clear();
        for (Mannequin m : dummies) if (m.isValid()) m.remove();
        dummies.clear();
        var sb = Bukkit.getScoreboardManager().getMainScoreboard();
        for (String t : teams) {
            Team team = sb.getTeam(t);
            if (team != null) for (String e : new ArrayList<>(team.getEntries())) if (e.contains("-")) team.removeEntry(e);
        }
        battle.closed(this, normal);
    }

    // ------------------------------------------------------------------------------------------
    // Practice
    // ------------------------------------------------------------------------------------------

    /** Practice: one player straight into the yard with an ability of their choice and the dummies. */
    boolean startPractice(Player p, AbilitySpec spec) {
        Fighter f = new Fighter(p);
        fighters.put(p.getUniqueId(), f);
        f.spawn = 0;
        if (!enter(f, p)) {
            fighters.remove(p.getUniqueId());
            close(false);
            return false;
        }
        hold(p, false);
        f.spec = spec;
        f.gauge = battle.settings().gauge();
        f.gauge.fill();
        // the clock goes LOBBY -> REVEAL -> PREP -> FIGHT in three ticks; nothing of those is shown in practice
        clock.startNow();
        for (ArenaPlan.Spot s : ArenaPlan.dummySpots()) spawnDummy(s);
        p.sendMessage(Lang.msg("ability.practice-hint"));
        return true;
    }

    private void spawnDummy(ArenaPlan.Spot s) {
        Location at = new Location(world, ox + s.x(), oy + s.y(), oz + s.z(), s.yaw(), 0);
        Mannequin m = world.spawn(at, Mannequin.class, x -> {
            x.setPersistent(false);
            x.setImmovable(false);
            x.setRemoveWhenFarAway(false);
            x.setSilent(true);
            AttributeInstance max = x.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) max.setBaseValue(40);
            x.setHealth(40);
            x.setCustomNameVisible(true);
        });
        dummies.add(m);
        nameDummy(m);
    }

    private void nameDummy(Mannequin m) {
        if (!m.isValid()) return;
        m.customName(Lang.mm("ability.dummy-name", "health", Math.round(m.getHealth()), "max", Math.round(maxHealth(m))));
    }

    private void dummyDown(Mannequin m, LivingEntity by) {
        Location at = m.getLocation().add(0, 1, 0);
        world.spawnParticle(Particle.CLOUD, at, 20, 0.3, 0.6, 0.3, 0.05);
        world.playSound(at, Sound.ENTITY_ARMOR_STAND_BREAK, SoundCategory.PLAYERS, 1f, 0.8f);
        m.setHealth(maxHealth(m));
        nameDummy(m);
        if (by instanceof Player p) {
            Fighter f = fighters.get(p.getUniqueId());
            if (f != null && f.ability != null) guard(f, "killed", () -> f.ability.killed(m));
            HudModule.flash(p, Lang.mm("ability.dummy-down"), 1200);
        }
    }

    private void dummyTick() {
        for (int i = 0; i < dummies.size(); i++) {
            Mannequin m = dummies.get(i);
            if (!m.isValid()) continue;
            ArenaPlan.Spot s = ArenaPlan.dummySpots().get(i);
            // one walks side to side, one hops; all heal after 3 s without a hit
            if (i == 1 && status.canMove(m)) {
                Location to = new Location(world, ox + s.x() + Math.sin(now * 0.05) * 3, m.getLocation().getY(), oz + s.z(), 0, 0);
                m.teleport(to);
            }
            if (i == 2 && now % 30 == 0 && m.isOnGround() && status.canMove(m)) m.setVelocity(new Vector(0, 0.5, 0));
            Long last = dummyHit.get(m.getUniqueId());
            if ((last == null || now - last > 60) && m.getHealth() < maxHealth(m) && now % 10 == 0) {
                m.setHealth(maxHealth(m));
                nameDummy(m);
            }
            if (m.getLocation().distanceSquared(new Location(world, ox + s.x(), oy + s.y(), oz + s.z())) > 20 * 20 || m.getLocation().getY() < oy - 5)
                m.teleport(new Location(world, ox + s.x(), oy + s.y(), oz + s.z(), s.yaw(), 0));
        }
    }

    // ------------------------------------------------------------------------------------------
    // Host
    // ------------------------------------------------------------------------------------------

    @Override
    public Plugin plugin() {
        return battle.plugin();
    }

    @Override
    public World world() {
        return world;
    }

    @Override
    public long now() {
        return now;
    }

    @Override
    public List<LivingEntity> targetsOf(UUID owner) {
        List<LivingEntity> out = new ArrayList<>();
        if (!fighting()) return out;
        for (Fighter f : fighters.values()) {
            if (f.id.equals(owner) || !f.alive || !f.entered || f.gone) continue;
            Player p = f.player();
            if (p != null && p.isValid()) out.add(p);
        }
        for (Mannequin m : dummies) if (m.isValid()) out.add(m);
        out.addAll(decoys.others(owner));
        return out;
    }

    @Override
    public boolean isEnemy(UUID owner, Entity e) {
        if (e == null || owner.equals(e.getUniqueId())) return false;
        if (e instanceof Player p) {
            Fighter f = fighters.get(p.getUniqueId());
            return f != null && f.alive && f.entered && !f.gone;
        }
        if (dummies.contains(e)) return true;
        Decoys.Decoy d = decoys.decoy(e);
        if (d != null) return !d.owner().equals(owner);
        LivingEntity real = decoys.real(e);
        return real != null && isEnemy(owner, real);
    }

    @Override
    public Scheduler scheduler() {
        return scheduler;
    }

    @Override
    public dev.stsv.core.minigame.ability.kit.stage.StagePlayer stage() {
        return stage;
    }

    @Override
    public Status status() {
        return status;
    }

    @Override
    public TempBlocks tempBlocks() {
        return temp;
    }

    @Override
    public Decoys decoys() {
        return decoys;
    }

    @Override
    public Illusions illusions() {
        return illusions;
    }

    @Override
    public boolean frozen(Location at, UUID owner) {
        for (Freeze f : freezes)
            if (!f.owner.equals(owner) && f.center.getWorld().equals(at.getWorld()) && f.center.distanceSquared(at) <= f.radius * f.radius) return true;
        return false;
    }

    @Override
    public void freezeField(UUID owner, Location center, double radius, int ticks) {
        freezes.add(new Freeze(owner, center.clone(), radius, now + ticks));
    }

    @Override
    public boolean teleport(Entity e, Location to) {
        if (e instanceof Player p) return battle.teleport(p, to);
        return e.teleport(to);
    }

    @Override
    public boolean inArena(Location at) {
        if (!at.getWorld().equals(world)) return false;
        double dy = at.getY() - oy;
        if (dy < -6 || dy > ArenaPlan.BARRIER_TOP) return false;
        if (mode == Mode.PRACTICE) return Math.abs(at.getX() - ox - 0.5) <= ArenaPlan.YARD_HALF + 0.5 && Math.abs(at.getZ() - oz - 0.5) <= ArenaPlan.YARD_HALF + 0.5;
        return Math.hypot(at.getX() - ox - 0.5, at.getZ() - oz - 0.5) <= ArenaPlan.PLAY_R + 0.5;
    }

    @Override
    public Collection<Player> audience() {
        List<Player> out = new ArrayList<>();
        for (Fighter f : fighters.values()) {
            if (!f.entered || f.gone) continue;
            Player p = f.player();
            if (p != null) out.add(p);
        }
        for (UUID w : watchers) {
            Player p = Bukkit.getPlayer(w);
            if (p != null) out.add(p);
        }
        return out;
    }

    @Override
    public Ability abilityOf(UUID player) {
        Fighter f = fighters.get(player);
        return f == null ? null : f.ability;
    }

    @Override
    public int cooldown(UUID owner) {
        Fighter f = fighters.get(owner);
        return f == null ? 0 : f.cooldownLeft(now);
    }

    @Override
    public void cooldown(UUID owner, int ticks) {
        Fighter f = fighters.get(owner);
        if (f == null) return;
        f.cooldownUntil = now + Math.max(0, ticks);
        Player p = f.player();
        if (p != null) p.setCooldown(Weapons.COOLDOWN, Math.max(0, ticks));
    }

    @Override
    public void gauge(UUID owner, double amount) {
        Fighter f = fighters.get(owner);
        if (f != null && f.gauge != null) f.gauge.add(amount);
    }

    @Override
    public void glow(Entity e, Color c) {
        NamedTextColor nc = NamedTextColor.nearestTo(net.kyori.adventure.text.format.TextColor.color(c.asRGB()));
        String name = "stsv_ab_" + nc.toString();
        var sb = Bukkit.getScoreboardManager().getMainScoreboard();
        Team t = sb.getTeam(name);
        if (t == null) {
            t = sb.registerNewTeam(name);
            t.color(nc);
        }
        teams.add(name);
        t.addEntity(e);
        e.setGlowing(true);
    }

    @Override
    public void flash(Player p, String miniMessage, int millis) {
        HudModule.flash(p, Text.mm(miniMessage), millis);
    }

    /** Sets every fighter's own zone bar. */
    void zoneBars(Component title, float progress, BossBar.Color colour) {
        for (BossBar b : bars.values()) b.name(title).progress(progress).color(colour);
    }

    /** Keeps a fighter's foreign modifiers off (other systems may put theirs back). */
    void restrip() {
        for (Player p : audience()) battle.suspend().strip(p);
    }

    /** For the admin's list and the hub. */
    String describe() {
        return mode + " " + clock.phase() + " · " + fighters.size() + "명" + (watchers.isEmpty() ? "" : " · 관전 " + watchers.size());
    }

    Iterator<Fighter> iterator() {
        return fighters.values().iterator();
    }
}
