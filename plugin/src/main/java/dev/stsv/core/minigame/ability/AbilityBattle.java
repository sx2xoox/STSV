package dev.stsv.core.minigame.ability;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.content.ContentPack;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.minigame.MinigameModule;
import dev.stsv.core.minigame.ReturnPoint;
import dev.stsv.core.minigame.ability.kit.AbilitySpec;
import dev.stsv.core.minigame.ability.kit.TempBlocks;
import dev.stsv.core.minigame.ability.kit.UltGauge;
import dev.stsv.core.nickname.Names;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Occupied;
import dev.stsv.core.util.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 능력자 대전 (/능력자대전): a free-for-all of 2 to 8 players, each with a random ability (a passive, a right-click active
 * and an F ultimate on their own weapon), in the arena 폐사지 ({@link ArenaPlan}), last one standing wins. Holds the arena
 * and its build, the abilities ({@link Catalog}), the match (one at a time) and the practice yards, the records
 * ({@link BattleStore}), the command and the listeners; {@link MinigameModule} owns the world and its protection (this
 * game only lets damage through for its own fighters, from its own handler at the highest priority).
 *
 * <p>What the rest of the server does to a fighter is kept off: cosmetics are not drawn and emotes do not start
 * ({@link Occupied}), other systems' attribute modifiers (장신구, the 지게, vehicles) come off ({@link Suspend}), their
 * inventory (and with it every item effect and skin) is put away, no money moves, PvP rules of the economy plugin never
 * see a hit (the minigame world's guard cancels it first; this game decides last), the HUD's sidebar shows the match.
 */
public final class AbilityBattle implements Listener, TabExecutor {

    public static final String ADMIN_OWNER = "STSV 능력자 대전";
    public static final String TITLE_FIRST_WIN = "stsv:ability_first_win", TITLE_WINS = "stsv:ability_wins10", TITLE_ACE = "stsv:ability_ace";
    private static final Set<String> ALLOWED = Set.of("능력자대전", "능력자", "능대", "ability", "stsv:능력자대전", "msg", "tell", "w", "r", "귓", "귓속말",
            "답장");

    /** The game's settings (config.yml minigames.ability). */
    record Settings(int minPlayers, int maxPlayers, int lobbyTicks, int revealTicks, int prepTicks, int fightTicks, int resultTicks,
                    double maxHealth, int rerolls, int zoneDelayTicks, int zoneShrinkTicks, double zoneEnd, double zoneDamage, double zoneOffset,
                    double perDealt, double perTaken, double perSecond, int lockTicks, int regenAfterTicks, double regenPerSecond,
                    double killHeal, double killGauge, long time, boolean announce, int maxWatchers, boolean practice,
                    dev.stsv.core.minigame.ability.kit.stage.Limits fx) {

        UltGauge gauge() {
            return new UltGauge(perDealt, perTaken, perSecond, lockTicks);
        }

        static Settings of(FileConfiguration c) {
            String b = "minigames.ability.";
            return new Settings(Math.clamp(c.getInt(b + "min-players"), 2, 8), Math.clamp(c.getInt(b + "max-players"), 2, 8),
                    Math.clamp(c.getInt(b + "lobby-seconds"), 5, 300) * 20, Math.clamp(c.getInt(b + "reveal-seconds"), 4, 15) * 20,
                    Math.clamp(c.getInt(b + "prep-seconds"), 3, 60) * 20, Math.clamp(c.getInt(b + "time-limit-minutes"), 2, 30) * 1200,
                    Math.clamp(c.getInt(b + "result-seconds"), 3, 60) * 20, Math.clamp(c.getDouble(b + "max-health"), 10, 100),
                    Math.clamp(c.getInt(b + "rerolls"), 0, 5), Math.clamp(c.getInt(b + "zone.start-seconds"), 10, 1200) * 20,
                    Math.clamp(c.getInt(b + "zone.shrink-seconds"), 10, 1200) * 20, Math.clamp(c.getDouble(b + "zone.end-radius"), 3, 40),
                    Math.clamp(c.getDouble(b + "zone.damage-per-second"), 0, 20), Math.clamp(c.getDouble(b + "zone.final-centre-offset"), 0, 40),
                    c.getDouble(b + "gauge.per-damage-dealt"), c.getDouble(b + "gauge.per-damage-taken"), c.getDouble(b + "gauge.per-second"),
                    Math.max(0, c.getInt(b + "gauge.lock-seconds")) * 20, Math.max(1, c.getInt(b + "regen.after-seconds")) * 20,
                    Math.max(0, c.getDouble(b + "regen.per-second")), Math.max(0, c.getDouble(b + "kill.heal")), Math.max(0, c.getDouble(b + "kill.gauge")),
                    c.getLong(b + "time-of-day"), c.getBoolean(b + "announce"), Math.clamp(c.getInt(b + "max-watchers"), 0, 64),
                    c.getBoolean(b + "practice"), fx(c, b + "fx."));
        }

        /** The effects' display budgets (minigames.ability.fx), the defaults for what a file leaves out. */
        static dev.stsv.core.minigame.ability.kit.stage.Limits fx(FileConfiguration c, String b) {
            dev.stsv.core.minigame.ability.kit.stage.Limits d = dev.stsv.core.minigame.ability.kit.stage.Limits.DEFAULT;
            return new dev.stsv.core.minigame.ability.kit.stage.Limits(c.getInt(b + "basic-sprites", d.basic()), c.getInt(b + "active-sprites", d.active()),
                    c.getInt(b + "ultimate-sprites", d.ultimate()), c.getInt(b + "per-player", d.perPlayer()), c.getInt(b + "global", d.global()),
                    (float) (c.getDouble(b + "view-distance", d.viewRange() * 64) / 64));
        }
    }

    private final STSVPlugin plugin;
    private final MinigameModule module;
    private final BattleStore store;
    private final Suspend suspend = new Suspend();
    private final Set<UUID> teleporting = new HashSet<>();
    private final Map<UUID, Long> leaveAsk = new HashMap<>();
    private Settings settings;
    private Catalog catalog = Catalog.load(List.of(), s -> { });
    private BattleHud hud;
    private Match match;
    private final Match[] yards = new Match[ArenaPlan.YARDS];
    private ArenaBuilder builder;
    private boolean built;
    private boolean enabled;
    private BukkitTask task;
    private List<ArenaPlan.Spot> spawns;

    public AbilityBattle(STSVPlugin plugin, MinigameModule module) {
        this.plugin = plugin;
        this.module = module;
        this.store = new BattleStore(plugin.db());
    }

    // ------------------------------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------------------------------

    public void enable() {
        store.init();
        load();
        PluginCommand c = plugin.getCommand("능력자대전");
        if (c != null) {
            c.setExecutor(this);
            c.setTabCompleter(this);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        hud = new BattleHud(this, plugin.hud());
        hud.enable();
        Occupied.register(ADMIN_OWNER, p -> matchOf(p) != null && present(p));
        plugin.admin().add(ADMIN_OWNER, "능력자대전", "목록 | 건설 | 시작 | 중지 | 이동 [연습 1-4] | 통계 | 기록초기화 <플레이어|전체> 확인",
                "능력자 대전 경기장 · 경기 · 기록 관리", this::admin, (s, a) -> adminComplete(a));
        plugin.admin().report(ADMIN_OWNER, (s, a) -> report(s));
        if (plugin.hub() != null) plugin.hub().provide("ability_battle", this::hubValues);
        spawns = ArenaPlan.spawns(ArenaPlan.surfaceOf(false));
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            World w = module.world();
            if (w != null) worldReady(w);
        }, 4L);
    }

    public void load() {
        settings = Settings.of(plugin.getConfig());
        enabled = plugin.getConfig().getBoolean("minigames.ability.enabled");
        List<Path> dirs = new ArrayList<>();
        for (ContentPack pack : plugin.content().packs()) dirs.add(pack.dir().resolve("abilities"));
        catalog = Catalog.load(dirs, s -> plugin.getLogger().warning("[능력자 대전] " + s));
        plugin.getLogger().info("[능력자 대전] 능력 " + catalog.all().size() + "개" + (enabled ? "" : " (꺼짐: minigames.ability.enabled)"));
    }

    private void worldReady(World w) {
        int n = TempBlocks.recover(legacyJournal(), plugin.getLogger());
        File[] journals = journalDir().listFiles((d, name) -> name.endsWith(".yml"));
        if (journals != null) for (File f : journals) n += TempBlocks.recover(f, plugin.getLogger());
        if (n > 0) plugin.getLogger().info("[능력자 대전] 지난번에 남은 임시 블록 " + n + "개를 되돌림");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(builtPath());
        built = y.getInt("version") == ArenaPlan.VERSION;
        if (!built) build(w, null);
    }

    void build(World w, CommandSender who) {
        if (builder != null && builder.running()) {
            if (who != null) who.sendMessage(Lang.msg("ability.admin-building"));
            return;
        }
        stopAll();
        built = false;
        plugin.getLogger().info("[능력자 대전] 경기장 짓는 중");
        builder = new ArenaBuilder(plugin, w, plugin.getConfig().getInt("minigames.build-blocks-per-tick"), () -> {
            YamlConfiguration y = new YamlConfiguration();
            y.set("version", ArenaPlan.VERSION);
            y.set("built", System.currentTimeMillis());
            try {
                builtPath().getParentFile().mkdirs();
                y.save(builtPath());
            } catch (IOException e) {
                plugin.getLogger().warning("[능력자 대전] 건설 기록 저장 실패: " + e.getMessage());
            }
            built = true;
            builder = null;
            plugin.getLogger().info("[능력자 대전] 경기장 완성");
            for (Player p : Bukkit.getOnlinePlayers()) if (p.hasPermission("stsv.admin")) p.sendMessage(Lang.msg("ability.admin-built"));
            if (who != null && !(who instanceof Player)) who.sendMessage(Lang.msg("ability.admin-built"));
        });
        builder.start();
    }

    private File builtPath() {
        return new File(plugin.getDataFolder(), "data/ability_arena_built.yml");
    }

    /** One journal per match (the battle and each practice yard run at once; a shared file lost the others' blocks). */
    File journal(String match) {
        return new File(journalDir(), match + ".yml");
    }

    private File journalDir() {
        return new File(plugin.getDataFolder(), "data/ability_tempblocks");
    }

    /** The single shared file of earlier versions: still recovered once. */
    private File legacyJournal() {
        return new File(plugin.getDataFolder(), "data/ability_tempblocks.yml");
    }

    public void disable() {
        stopAll();
        if (builder != null) builder.cancel();
        builder = null;
        if (task != null) task.cancel();
        task = null;
        if (hud != null) hud.disable();
        Occupied.unregister(ADMIN_OWNER);
        if (plugin.hub() != null) plugin.hub().unprovide("ability_battle");
        plugin.admin().removeAll(ADMIN_OWNER);
        HandlerList.unregisterAll(this);
    }

    private void stopAll() {
        if (match != null) match.close(false);
        match = null;
        for (int i = 0; i < yards.length; i++) {
            if (yards[i] != null) yards[i].close(false);
            yards[i] = null;
        }
    }

    private void tick() {
        List<Match> all = all();
        for (Match m : all) {
            try {
                m.tick();
                if (m.now % 20 == 0) {
                    m.restrip();
                    m.keepWatchers();
                }
            } catch (RuntimeException e) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "[능력자 대전] 오류: 경기를 끝냄", e);
                m.close(false);
            }
        }
    }

    private List<Match> all() {
        List<Match> out = new ArrayList<>();
        if (match != null) out.add(match);
        for (Match y : yards) if (y != null) out.add(y);
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // What the match asks
    // ------------------------------------------------------------------------------------------

    STSVPlugin plugin() {
        return plugin;
    }

    Settings settings() {
        return settings;
    }

    Catalog catalog() {
        return catalog;
    }

    Suspend suspend() {
        return suspend;
    }

    BattleHud hud() {
        return hud;
    }

    List<ArenaPlan.Spot> spawns() {
        return spawns;
    }

    void closed(Match m, boolean normal) {
        if (match == m) match = null;
        for (int i = 0; i < yards.length; i++) if (yards[i] == m) yards[i] = null;
        if (hud != null) hud.refreshBoard();
    }

    /** The match a player is in (waiting, fighting, fallen or watching), or null. */
    Match matchOf(Player p) {
        for (Match m : all()) {
            if (m.closed()) continue;
            Fighter f = m.fighter(p.getUniqueId());
            if ((f != null && !f.gone) || m.watchers.contains(p.getUniqueId())) return m;
        }
        return null;
    }

    /** In an arena now (not only in a waiting room). */
    boolean present(Player p) {
        Match m = matchOf(p);
        return m != null && m.present(p.getUniqueId());
    }

    /** Why a player cannot play or watch now (a message key), or null. */
    String cannotPlay(Player p, Match except) {
        if (!p.isOnline() || p.isDead()) return "ability.not-now";
        if (plugin.cosmetics() != null && plugin.cosmetics().inWardrobe(p)) return "ability.not-now";
        if (plugin.emotes() != null && plugin.emotes().emoting(p)) return "ability.not-now";
        if (p.getGameMode() == GameMode.SPECTATOR || p.isInsideVehicle()) return "ability.not-now";
        if (ReturnPoint.has(p)) return "ability.not-now";
        if (module.circuit() != null && module.circuit().inGame(p)) return "ability.not-now";
        if (module.alkkagi() != null && module.alkkagi().inGame(p)) return "ability.not-now";
        Match m = matchOf(p);
        if (m != null && m != except) return "ability.already";
        return null;
    }

    /** A teleport of the game's own: through the world's guards. */
    boolean teleport(Player p, Location to) {
        teleporting.add(p.getUniqueId());
        if (module.circuit() != null) module.circuit().teleporting(p, true);
        try {
            return p.teleport(to, PlayerTeleportEvent.TeleportCause.PLUGIN);
        } finally {
            teleporting.remove(p.getUniqueId());
            if (module.circuit() != null) module.circuit().teleporting(p, false);
        }
    }

    /** Home with everything (ReturnPoint). */
    void putBack(Player p) {
        teleporting.add(p.getUniqueId());
        if (module.circuit() != null) module.circuit().teleporting(p, true);
        try {
            ReturnPoint.restore(p, module.fallback());
        } finally {
            teleporting.remove(p.getUniqueId());
            if (module.circuit() != null) module.circuit().teleporting(p, false);
        }
    }

    /** The practice yard's tools beside the weapon. */
    void practiceTools(Player p) {
        p.getInventory().setItem(6, Weapons.tool(Material.BOOK, "<gold><b>능력 바꾸기", "<gray>우클릭: 능력 고르기", "pick"));
        p.getInventory().setItem(7, Weapons.tool(Material.CLOCK, "<aqua><b>준비 완료", "<gray>우클릭: 쿨타임 초기화 · 궁극기 가득", "ready"));
        p.getInventory().setItem(8, Weapons.tool(Material.BARRIER, "<red><b>나가기", "<gray>우클릭 두 번: 연습장에서 나가기", "leave"));
    }

    /** A finished match into the records, titles for the milestones. */
    void recordGame(Match m, List<Fighter> ranked, Fighter win) {
        List<BattleStore.Game> games = new ArrayList<>();
        for (Fighter f : ranked) {
            if (f.spec == null) continue;
            games.add(new BattleStore.Game(f.id, f.name, f.spec.id(), win == f, f.kills, f.assists, f.dealt));
        }
        List<BattleStore.Row> rows = store.record(games, System.currentTimeMillis());
        if (plugin.profiles() == null) return;
        for (BattleStore.Row r : rows) {
            if (r.wins() >= 1) plugin.profiles().grantTitle(r.player(), TITLE_FIRST_WIN);
            if (r.wins() >= 10) plugin.profiles().grantTitle(r.player(), TITLE_WINS);
        }
        for (Fighter f : ranked) if (f.kills >= 5) plugin.profiles().grantTitle(f.id, TITLE_ACE);
        if (win != null && settings.announce() && m.fighters.size() >= 3) {
            Component line = Lang.msg("ability.announce-win", "player", Names.mini(win.id), "ability", "<" + win.spec.color() + ">" + win.spec.name(),
                    "kills", win.kills);
            for (Player o : Bukkit.getOnlinePlayers()) if (matchOf(o) == null) o.sendMessage(line);
        }
    }

    // ------------------------------------------------------------------------------------------
    // /능력자대전
    // ------------------------------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("기록") || sub.equals("순위")) {
            showRecords(sender, args.length > 1 ? args[1] : null);
            return true;
        }
        if (sub.equals("능력") || sub.equals("목록")) {
            showAbilities(sender, args.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)) : null);
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Lang.msg("common.players-only"));
            return true;
        }
        switch (sub) {
            case "", "참가", "join" -> join(p);
            case "준비", "ready" -> {
                Match m = matchOf(p);
                if (m == null || !m.lobby()) p.sendMessage(Lang.msg("ability.not-in"));
                else m.toggleReady(p);
            }
            case "나가기", "leave" -> leave(p);
            case "관전", "watch" -> watch(p);
            case "연습", "practice" -> practice(p, args.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)) : null);
            case "리롤", "다시뽑기" -> {
                Match m = matchOf(p);
                if (m == null) p.sendMessage(Lang.msg("ability.not-in"));
                else m.reroll(p);
            }
            case "도움", "규칙", "help" -> {
                for (String line : Lang.raw("ability.rules").split("\n")) p.sendMessage(Text.mm(line));
            }
            default -> p.sendMessage(Lang.msg("ability.usage"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("참가", "준비", "나가기", "관전", "연습", "리롤", "능력", "기록", "도움");
        if (args.length == 2 && (args[0].equals("연습") || args[0].equals("능력"))) {
            List<String> out = new ArrayList<>();
            for (AbilitySpec s : catalog.all().values()) out.add(s.name().replace(" ", ""));
            return out;
        }
        if (args.length == 2 && args[0].equals("기록")) return Names.complete(sender, args[1]);
        return List.of();
    }

    /** /능력자대전 참가: into the waiting room (opened if there is none). The hub's card runs this. */
    public void join(Player p) {
        if (!enabled) {
            p.sendMessage(Lang.msg("ability.disabled"));
            return;
        }
        Match mine = matchOf(p);
        if (mine != null) {
            if (mine.lobby()) lobbyMessage(p, mine);
            else p.sendMessage(Lang.msg("ability.already"));
            return;
        }
        if (!built || module.world() == null) {
            p.sendMessage(Lang.msg("ability.building"));
            return;
        }
        if (catalog.all().size() < 2) {
            p.sendMessage(Lang.msg("ability.no-abilities"));
            return;
        }
        String why = cannotPlay(p, null);
        if (why != null) {
            p.sendMessage(Lang.msg(why));
            return;
        }
        if (match != null && !match.lobby()) {
            p.sendMessage(Lang.msg("ability.busy", "phase", match.phase().name()));
            p.sendMessage(button("ability.button-watch", "/능력자대전 관전", "ability.button-watch-hover"));
            return;
        }
        boolean opened = false;
        if (match == null) {
            match = new Match(this, Match.Mode.BATTLE, -1, module.world());
            opened = true;
        }
        if (match.waiting() >= settings.maxPlayers()) {
            p.sendMessage(Lang.msg("ability.full"));
            return;
        }
        match.join(p);
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.6f, 1.6f);
        if (opened && settings.announce()) {
            Component line = Lang.msg("ability.announce", "player", Names.mini(p)).append(Component.space())
                    .append(button("ability.button-join", "/능력자대전 참가", "ability.button-join-hover"));
            for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p) && matchOf(o) == null) o.sendMessage(line);
        } else {
            for (Fighter f : match.fighters.values()) {
                Player o = f.player();
                if (o != null && !o.equals(p)) o.sendMessage(Lang.msg("ability.joined-other", "player", Names.mini(p), "count", match.fighters.size()));
            }
        }
        lobbyMessage(p, match);
    }

    private void lobbyMessage(Player p, Match m) {
        p.sendMessage(Lang.msg("ability.lobby", "count", m.fighters.size(), "need", settings.minPlayers(), "max", settings.maxPlayers()));
        p.sendMessage(Component.empty().append(button("ability.button-ready", "/능력자대전 준비", "ability.button-ready-hover")).append(Component.space())
                .append(button("ability.button-practice", "/능력자대전 연습", "ability.button-practice-hover")).append(Component.space())
                .append(button("ability.button-leave", "/능력자대전 나가기", "ability.button-leave-hover")));
    }

    private static Component button(String key, String command, String hover) {
        return Lang.mm(key).clickEvent(ClickEvent.runCommand(command)).hoverEvent(HoverEvent.showText(Lang.mm(hover)));
    }

    public void leave(Player p) {
        Match m = matchOf(p);
        if (m == null) {
            p.sendMessage(Lang.msg("ability.not-in"));
            return;
        }
        if (m.lobby()) {
            m.leaveLobby(p);
            p.sendMessage(Lang.msg("ability.left-lobby"));
            if (m.fighters.isEmpty()) m.close(false);
            return;
        }
        m.leave(p, false);
    }

    void watch(Player p) {
        if (matchOf(p) != null) {
            p.sendMessage(Lang.msg("ability.already"));
            return;
        }
        if (match == null || match.lobby() || match.closed()) {
            p.sendMessage(Lang.msg("ability.watch-none"));
            return;
        }
        if (match.watchers.size() >= settings.maxWatchers()) {
            p.sendMessage(Lang.msg("ability.watch-full"));
            return;
        }
        String why = cannotPlay(p, null);
        if (why != null) {
            p.sendMessage(Lang.msg(why));
            return;
        }
        match.watch(p);
    }

    /** /능력자대전 연습 [능력]: a yard of one's own with dummies. */
    void practice(Player p, String ability) {
        if (!enabled || !settings.practice()) {
            p.sendMessage(Lang.msg("ability.disabled"));
            return;
        }
        Match mine = matchOf(p);
        if (mine != null && mine.mode == Match.Mode.PRACTICE) {
            AbilitySpec s = catalog.find(ability);
            if (s != null) mine.practicePick(p, s);
            else openPicker(p);
            return;
        }
        if (mine != null && mine.lobby()) {
            mine.leaveLobby(p);
            if (mine.fighters.isEmpty()) mine.close(false);
        }
        if (!built || module.world() == null) {
            p.sendMessage(Lang.msg("ability.building"));
            return;
        }
        String why = cannotPlay(p, null);
        if (why != null) {
            p.sendMessage(Lang.msg(why));
            return;
        }
        if (catalog.isEmpty()) {
            p.sendMessage(Lang.msg("ability.no-abilities"));
            return;
        }
        int free = -1;
        for (int i = 0; i < yards.length; i++) if (yards[i] == null) {
            free = i;
            break;
        }
        if (free < 0) {
            p.sendMessage(Lang.msg("ability.practice-full"));
            return;
        }
        AbilitySpec s = catalog.find(ability);
        if (s == null) s = catalog.all().values().iterator().next();
        Match m = new Match(this, Match.Mode.PRACTICE, free, module.world());
        yards[free] = m;
        if (!m.startPractice(p, s)) yards[free] = null;
    }

    // ------------------------------------------------------------------------------------------
    // The practice picker (a chest of ability icons)
    // ------------------------------------------------------------------------------------------

    private static final class Picker implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void openPicker(Player p) {
        Picker h = new Picker();
        int size = Math.max(9, Math.min(54, (catalog.all().size() + 8) / 9 * 9));
        h.inv = Bukkit.createInventory(h, size, Lang.mm("ability.picker-title"));
        for (AbilitySpec s : catalog.all().values()) h.inv.addItem(Weapons.icon(s));
        p.openInventory(h.inv);
    }

    // ------------------------------------------------------------------------------------------
    // Records and the list of abilities
    // ------------------------------------------------------------------------------------------

    void showRecords(CommandSender s, String name) {
        if (name != null) {
            BattleStore.Row r = store.byName(name);
            if (r == null) s.sendMessage(Lang.msg("ability.records-unknown", "player", name));
            else recordLine(s, r);
            return;
        }
        s.sendMessage(Lang.mm("ability.records-head"));
        List<BattleStore.Row> top = store.top(10);
        if (top.isEmpty()) s.sendMessage(Lang.mm("ability.records-none"));
        int k = 0;
        for (BattleStore.Row r : top) s.sendMessage(Lang.mm("ability.records-line", "rank", ++k, "player", Names.mini(r.player()), "wins", r.wins(),
                "kills", r.kills(), "games", r.games()));
        if (s instanceof Player p) {
            BattleStore.Row mine = store.get(p.getUniqueId());
            if (mine != null) recordLine(s, mine);
        }
    }

    private void recordLine(CommandSender s, BattleStore.Row r) {
        s.sendMessage(Lang.mm("ability.records-mine", "player", Names.mini(r.player()), "games", r.games(), "wins", r.wins(), "kills", r.kills(),
                "assists", r.assists(), "best", r.bestKills(), "damage", r.damage()));
    }

    void showAbilities(CommandSender s, String which) {
        AbilitySpec one = catalog.find(which);
        if (one != null) {
            s.sendMessage(Text.mm("<" + one.color() + "><b>" + one.name() + "</b> <gray>· " + one.weapon().name()));
            for (String line : one.lore()) s.sendMessage(Text.mm("  " + line));
            return;
        }
        s.sendMessage(Lang.mm("ability.list-head", "count", catalog.all().size()));
        Component line = Component.empty();
        for (AbilitySpec x : catalog.all().values())
            line = line.append(Text.mm("<" + x.color() + ">[" + x.name() + "]").clickEvent(ClickEvent.runCommand("/능력자대전 능력 " + x.name().replace(" ", "")))
                    .hoverEvent(HoverEvent.showText(Text.mm(String.join("\n", x.lore()))))).append(Component.space());
        s.sendMessage(line);
    }

    /** For the hub's card: {ability_status} (the waiting room, a match running, or quiet) and {ability_mine}. */
    public Map<String, String> hubValues(Player p) {
        Map<String, String> m = new HashMap<>();
        String status;
        if (!enabled) status = Lang.raw("ability.hub-off");
        else if (!built) status = Lang.raw("ability.hub-building");
        else if (match == null) status = Lang.raw("ability.hub-quiet");
        else if (match.lobby()) status = Lang.raw("ability.hub-lobby", "count", match.fighters.size(), "max", settings.maxPlayers());
        else status = Lang.raw("ability.hub-playing", "alive", match.alive().size(), "count", match.fighters.size());
        m.put("ability_status", status);
        BattleStore.Row r = store.get(p.getUniqueId());
        m.put("ability_mine", r == null ? Lang.raw("ability.hub-mine-none") : Lang.raw("ability.hub-mine", "wins", r.wins(), "kills", r.kills(),
                "games", r.games()));
        m.put("ability_join", "/능력자대전 참가");
        return m;
    }

    // ------------------------------------------------------------------------------------------
    // Listeners
    // ------------------------------------------------------------------------------------------

    /** The last word on damage to anyone of a match (after the minigame world's blanket cancel at LOWEST). */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        Entity v = e.getEntity();
        for (Match m : all()) {
            if (m.closed()) continue;
            if ((v instanceof Player p && m.present(p.getUniqueId())) || m.ownsEntity(v)) {
                m.damageEvent(e);
                return;
            }
        }
    }

    /** Nobody gets hungry in a match: a long fight would otherwise run the food bar down to where sprinting stops. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFood(org.bukkit.event.entity.FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player p) || !present(p)) return;
        e.setCancelled(true);
        if (p.getFoodLevel() < 20) p.setFoodLevel(20);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRegain(EntityRegainHealthEvent e) {
        if (!(e.getEntity() instanceof Player p) || !present(p)) return;
        var r = e.getRegainReason();
        if (r == EntityRegainHealthEvent.RegainReason.SATIATED || r == EntityRegainHealthEvent.RegainReason.REGEN) e.setCancelled(true);
    }

    /** Left click: the swing (a melee weapon's whoosh, a staff's bolt). */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(io.papermc.paper.event.player.PlayerArmSwingEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        if (!Weapons.isWeapon(p.getInventory().getItemInMainHand())) return;
        Match m = matchOf(p);
        if (m != null) m.swing(p);
    }

    /** Right click: the active (with the weapon), the practice tools; the vanilla use never. */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Match m = matchOf(p);
        if (m == null || !m.present(p.getUniqueId())) return;
        if (e.getAction() == Action.PHYSICAL) {
            e.setCancelled(true);
            return;
        }
        e.setUseInteractedBlock(Event.Result.DENY);
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        e.setUseItemInHand(Event.Result.DENY);
        if (e.getHand() != EquipmentSlot.HAND) return;
        String kind = Weapons.kind(e.getItem());
        if (kind == null) return;
        if (kind.startsWith("weapon:")) m.rightClick(p);
        else tool(p, m, kind);
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onUseEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        if (e.getHand() != EquipmentSlot.HAND) return;
        Match m = matchOf(p);
        if (m == null || !m.present(p.getUniqueId())) return;
        e.setCancelled(true);
        if (Weapons.isWeapon(p.getInventory().getItemInMainHand())) m.rightClick(p);
    }

    private void tool(Player p, Match m, String kind) {
        switch (kind) {
            case "pick" -> openPicker(p);
            case "ready" -> m.practiceReady(p);
            case "leave" -> {
                long now = System.currentTimeMillis();
                Long asked = leaveAsk.get(p.getUniqueId());
                if (asked != null && now - asked < 3000) {
                    leaveAsk.remove(p.getUniqueId());
                    m.leave(p, false);
                } else {
                    leaveAsk.put(p.getUniqueId(), now);
                    HudModule.flash(p, Lang.mm("ability.leave-confirm"), 3000);
                }
            }
            default -> { }
        }
    }

    /** F: the ultimate (never a swap of hands). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        Match m = matchOf(p);
        if (m == null || !m.present(p.getUniqueId())) return;
        e.setCancelled(true);
        m.ultimate(p);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getInventory().getHolder() instanceof Picker) {
            e.setCancelled(true);
            String kind = Weapons.kind(e.getCurrentItem());
            Match m = matchOf(p);
            if (kind != null && kind.startsWith("pick:") && m != null && m.mode == Match.Mode.PRACTICE) {
                AbilitySpec s = catalog.get(kind.substring(5));
                p.closeInventory();
                if (s != null) m.practicePick(p, s);
            }
            return;
        }
        if (present(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrag(InventoryDragEvent e) {
        if (e.getWhoClicked() instanceof Player p && (present(p) || e.getInventory().getHolder() instanceof Picker)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!present(p) || p.hasPermission("stsv.admin")) return;
        String word = e.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (!ALLOWED.contains(word)) {
            e.setCancelled(true);
            p.sendMessage(Lang.msg("ability.no-command"));
        }
    }

    /** Nobody in an arena is taken away but by the game; a spectator's own trips inside it are fine. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        if (teleporting.contains(p.getUniqueId()) || e.getTo() == null || !present(p)) return;
        Match m = matchOf(p);
        boolean away = !e.getTo().getWorld().equals(e.getFrom().getWorld())
                || Math.hypot(e.getTo().getX() - m.ox, e.getTo().getZ() - m.oz) > ArenaPlan.BARRIER_R + 30;
        if (away) {
            e.setCancelled(true);
            p.sendMessage(Lang.msg("ability.no-teleport"));
        }
    }

    /** /관리자 능력자대전 진단: who wants a line each time their sprint stops (to find what stops it). */
    private final java.util.Set<java.util.UUID> sprintDiag = new java.util.HashSet<>();

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSprint(org.bukkit.event.player.PlayerToggleSprintEvent e) {
        Player p = e.getPlayer();
        if (e.isSprinting() || !sprintDiag.contains(p.getUniqueId())) return;
        StringBuilder mods = new StringBuilder();
        var speed = p.getAttribute(org.bukkit.attribute.Attribute.MOVEMENT_SPEED);
        if (speed != null) for (var m : speed.getModifiers()) mods.append(m.getKey().getKey()).append('=').append(String.format(java.util.Locale.ROOT, "%.2f", m.getAmount())).append(' ');
        StringBuilder fx = new StringBuilder();
        for (var pe : p.getActivePotionEffects()) fx.append(pe.getType().getKey().getKey()).append(' ');
        org.bukkit.util.Vector v = p.getVelocity();
        p.sendMessage(Text.mm("<dark_gray>[달리기 꺼짐] 허기 " + p.getFoodLevel() + " · 포화 " + String.format(java.util.Locale.ROOT, "%.1f", p.getSaturation())
                + " · 속도 " + String.format(java.util.Locale.ROOT, "%.3f", Math.hypot(v.getX(), v.getZ())) + " · 땅 " + p.isOnGround() + " · 물 " + p.isInWater()
                + " · 웅크림 " + p.isSneaking() + " · 손 " + p.isHandRaised() + " · 막기 " + p.isBlocking() + " · 비행허용 " + p.getAllowFlight()
                + " · 효과 [" + fx.toString().trim() + "] · 이속 [" + mods.toString().trim() + "] · 캔슬 " + e.isCancelled()));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        leaveAsk.remove(e.getPlayer().getUniqueId());
        Match m = matchOf(e.getPlayer());
        if (m == null) return;
        if (m.lobby()) {
            m.leaveLobby(e.getPlayer());
            if (m.fighters.isEmpty()) m.close(false);
        } else m.leave(e.getPlayer(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Match m = matchOf(e.getPlayer());
        if (m != null && !m.lobby()) m.leave(e.getPlayer(), false);
    }

    // ------------------------------------------------------------------------------------------
    // Admin: /관리자 능력자대전
    // ------------------------------------------------------------------------------------------

    void admin(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "목록" : a[0];
        World w = module.world();
        switch (sub) {
            case "목록" -> {
                s.sendMessage(Text.mm("<gray>능력자 대전: 경기장 " + (builder != null ? "짓는 중 " + Math.round(builder.progress() * 100) + "%" : built ? "지어 둠" : "안 지음")
                        + " · 능력 <white>" + catalog.all().size() + "</white> · " + (enabled ? "켜짐" : "꺼짐")));
                for (Match m : all()) s.sendMessage(Text.mm("<gray> - " + m.describe()));
                if (match != null && !match.lastResults.isEmpty()) for (String l : match.lastResults) s.sendMessage(Text.mm("<gray>   " + l));
            }
            case "건설" -> {
                if (w == null) return;
                build(w, s);
                s.sendMessage(Lang.msg("ability.admin-build"));
            }
            case "시작" -> {
                if (match == null || !match.lobby()) s.sendMessage(Text.mm("<gray>대기실이 없음"));
                else {
                    match.clock.startNow();
                    s.sendMessage(Text.mm("<gray>곧 시작함 (2명 이상일 때)"));
                }
            }
            case "중지" -> {
                int n = all().size();
                stopAll();
                s.sendMessage(Text.mm("<gray>경기 " + n + "개를 끝냄"));
            }
            case "이동" -> {
                if (!(s instanceof Player p) || w == null) return;
                if (a.length >= 3 && a[1].equals("연습")) {
                    int i;
                    try {
                        i = Integer.parseInt(a[2]) - 1;
                    } catch (NumberFormatException ex) {
                        i = 0;
                    }
                    i = Math.clamp(i, 0, ArenaPlan.YARDS - 1);
                    teleport(p, new Location(w, ArenaPlan.yardX(i) + 0.5, ArenaPlan.BASE_Y + 2, ArenaPlan.ORIGIN_Z + 0.5));
                } else teleport(p, new Location(w, ArenaPlan.ORIGIN_X + 0.5, ArenaPlan.BASE_Y + 12, ArenaPlan.ORIGIN_Z + 0.5));
            }
            case "진단" -> {
                if (!(s instanceof Player p)) return;
                boolean on = !sprintDiag.remove(p.getUniqueId());
                if (on) sprintDiag.add(p.getUniqueId());
                s.sendMessage(Text.mm("<gray>달리기 진단 " + (on ? "켬: 달리기가 꺼질 때마다 그때 상태가 채팅에 찍힘" : "끔")));
            }
            case "통계" -> {
                s.sendMessage(Text.mm("<gold>능력별 기록 <gray>(판 · 승 · 처치 · 판당 피해)"));
                for (BattleStore.Pick pk : store.picks()) {
                    AbilitySpec sp = catalog.get(pk.ability());
                    s.sendMessage(Text.mm("<gray> " + (sp == null ? pk.ability() : sp.name()) + " <white>" + pk.picks() + "</white> · " + pk.wins() + "승 ("
                            + (pk.picks() == 0 ? 0 : Math.round(pk.wins() * 100.0 / pk.picks())) + "%) · " + pk.kills() + " · "
                            + (pk.picks() == 0 ? 0 : pk.damage() / pk.picks())));
                }
            }
            case "기록초기화" -> {
                if (a.length < 2) {
                    s.sendMessage(Text.mm("<gray>/관리자 능력자대전 기록초기화 <플레이어|전체> 확인"));
                    return;
                }
                UUID who = null;
                if (!a[1].equals("전체")) {
                    BattleStore.Row r = store.byName(a[1]);
                    if (r == null) {
                        s.sendMessage(Lang.msg("ability.records-unknown", "player", a[1]));
                        return;
                    }
                    who = r.player();
                }
                if (!a[a.length - 1].equals("확인")) {
                    s.sendMessage(Text.mm("<yellow>정말 지우려면 끝에 '확인' 을 붙여 다시: /관리자 능력자대전 기록초기화 " + a[1] + " 확인"));
                    return;
                }
                store.reset(who).thenAccept(n -> Bukkit.getScheduler().runTask(plugin, () -> s.sendMessage(Text.mm("<gray>기록 " + n + "개를 지움"))));
            }
            default -> s.sendMessage(Text.mm("<gray>/관리자 능력자대전 목록 | 건설 | 시작 | 중지 | 이동 [연습 1-4] | 통계 | 기록초기화 <플레이어|전체> 확인"));
        }
    }

    List<String> adminComplete(String[] a) {
        if (a.length == 1) return List.of("목록", "건설", "시작", "중지", "이동", "통계", "진단", "기록초기화");
        if (a.length == 2 && a[0].equals("이동")) return List.of("연습");
        if (a.length == 2 && a[0].equals("기록초기화")) return List.of("전체");
        return List.of();
    }

    void report(CommandSender s) {
        s.sendMessage(Text.mm("<gray>능력자 대전: 능력 <white>" + catalog.all().size() + "</white> · " + (match == null ? "경기 없음" : match.describe())));
    }

    // ------------------------------------------------------------------------------------------
    // Reload
    // ------------------------------------------------------------------------------------------

    public void reload() {
        load();
    }

    /** Does an item belong to this game (so other systems leave it alone)? */
    public static boolean isGameItem(ItemStack it) {
        return Weapons.kind(it) != null;
    }
}
