package dev.stsv.core.minigame.bowling;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.content.ContentPack;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.minigame.MinigameModule;
import dev.stsv.core.minigame.ReturnPoint;
import dev.stsv.core.nickname.Names;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 볼링 (/볼링): ten-pin bowling in the minigame world's 볼링장, one to four bowlers a lane, with a bot if wanted. Holds
 * the lanes (each a game of its own, {@link LaneGame}), the hall's build ({@link AlleyBuilder}), the records
 * ({@link BowlingStore}) and the command; {@link MinigameModule} owns the world and its protection. Built the way
 * 장기알까기 is. README "미니게임 · 볼링".
 */
public final class Bowling implements Listener, TabExecutor {

    public static final String ADMIN_OWNER = "STSV 볼링";
    public static final NamespacedKey ITEM = new NamespacedKey("stsv", "bowling_item");
    static final NamespacedKey DECOR = new NamespacedKey("stsv", "bowling_decor");
    /** The titles for a game of 200, 250 and 300 (content/stsv/titles/minigame_bowling.yml). */
    public static final String TITLE_200 = "stsv:bowling_200", TITLE_250 = "stsv:bowling_250", TITLE_300 = "stsv:bowling_300";
    /** Commands a bowler may still use. */
    private static final Set<String> ALLOWED = Set.of("볼링", "bowling", "stsv:볼링", "미니게임", "minigame", "msg", "tell", "w", "r", "귓", "귓속말", "답장");

    private final STSVPlugin plugin;
    private final MinigameModule module;
    private final BowlingStore store;
    private final List<LaneGame> lanes = new ArrayList<>();
    private final Set<UUID> teleporting = new HashSet<>();
    private final Map<UUID, Long> leaveAsk = new HashMap<>(), spinClick = new HashMap<>();
    private final Map<Integer, List<Entity>> decor = new HashMap<>();
    private Set<String> modelNames = Set.of(), iconNames = Set.of();
    private AlleyLayout layout = new AlleyLayout(1);
    private AlleyBuilder builder;
    private org.bukkit.scheduler.BukkitTask task;
    private boolean built;
    private int lobbySeconds, turnSeconds, announceScore, smoothing, blocksPerTick;
    private boolean announce;
    private float yawOffset;

    public Bowling(STSVPlugin plugin, MinigameModule module) {
        this.plugin = plugin;
        this.module = module;
        this.store = new BowlingStore(plugin.db());
    }

    // ------------------------------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------------------------------

    public void enable() {
        store.init();
        load();
        PluginCommand c = plugin.getCommand("볼링");
        if (c != null) {
            c.setExecutor(this);
            c.setTabCompleter(this);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.admin().add(ADMIN_OWNER, "볼링", "목록 | 건설 | 중지 [레인|전체] | 이동 [레인] | 기록초기화 <플레이어|전체> 확인",
                "볼링 레인 · 게임 · 기록 관리", this::admin, (s, a) -> adminComplete(a));
        plugin.admin().report(ADMIN_OWNER, (s, a) -> report(s));
        if (plugin.hub() != null) plugin.hub().provide("bowling", this::hubValues);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        // once the minigame module has made the world (its task on the first tick)
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            World w = module.world();
            if (w != null) worldReady(w);
        }, 3L);
    }

    public void load() {
        var c = plugin.getConfig();
        int count = Math.clamp(c.getInt("minigames.bowling.lanes"), 1, AlleyLayout.MAX_LANES);
        lobbySeconds = Math.clamp(c.getInt("minigames.bowling.lobby-seconds"), 5, 300);
        turnSeconds = Math.clamp(c.getInt("minigames.bowling.turn-seconds"), 5, 120);
        announce = c.getBoolean("minigames.bowling.announce");
        announceScore = Math.clamp(c.getInt("minigames.bowling.announce-score"), 0, Score.PERFECT);
        blocksPerTick = Math.clamp(c.getInt("minigames.build-blocks-per-tick"), 500, 50_000);
        smoothing = Math.clamp(c.getInt("vehicles.smoothing-ticks"), 1, 5);
        yawOffset = (float) c.getDouble("furniture.display-yaw-offset");
        Set<String> models = new HashSet<>(), icons = new HashSet<>();
        for (ContentPack pack : plugin.content().packs()) {
            if (!pack.namespace().equals("stsv")) continue;
            names(pack.models(), ".bbmodel", models);
            names(pack.textures(), ".png", icons);
        }
        modelNames = models;
        iconNames = icons;
        // more lanes: the new ones are added (and the hall built again); fewer: the extra ones go once they are free
        while (lanes.size() < count) lanes.add(new LaneGame(this, lanes.size()));
        while (lanes.size() > count && lanes.getLast().free()) lanes.removeLast();
        if (layout.lanes() != lanes.size()) layout = new AlleyLayout(lanes.size());
        long have = models.stream().filter(n -> n.startsWith("bowling_")).count();
        plugin.getLogger().info("[볼링] 레인 " + lanes.size() + "개, 볼링 모델 " + have + "개" + (model("bowling_pin") == null ? " (핀 · 공은 블록으로 대신)" : ""));
    }

    private void names(java.nio.file.Path dir, String ext, Set<String> into) {
        if (!Files.isDirectory(dir)) return;
        try (var s = Files.list(dir)) {
            s.map(f -> f.getFileName().toString()).filter(n -> n.startsWith("bowling_") && n.endsWith(ext))
                    .forEach(n -> into.add(n.substring(0, n.length() - ext.length())));
        } catch (IOException e) {
            plugin.getLogger().warning("[볼링] " + dir + ": " + e.getMessage());
        }
    }

    /** The minigame world is there: builds the hall when it was never built here (or by an older version, or smaller). */
    public void worldReady(World w) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(builtPath());
        built = y.getInt("version") == AlleyLayout.VERSION && y.getInt("lanes") == lanes.size();
        if (!built) build(w, null);
        else for (LaneGame l : lanes) ensureDecor(l);
    }

    /** Builds the hall again (an admin, or a first start); who to tell when it is done. */
    void build(World w, CommandSender who) {
        if (builder != null && builder.running()) {
            if (who != null) who.sendMessage(Lang.msg("bowling.admin-building"));
            return;
        }
        for (LaneGame l : lanes) if (!l.free()) l.close(false);
        built = false;
        for (LaneGame l : lanes) removeDecor(l);
        int count = lanes.size();
        AlleyLayout plan = layout;
        // a hall built wider before: its far end is cleared away too
        YamlConfiguration old = YamlConfiguration.loadConfiguration(builtPath());
        AlleyLayout clear = new AlleyLayout(Math.max(count, old.getInt("lanes")));
        plugin.getLogger().info("[볼링] 볼링장 짓는 중 (레인 " + count + "개)");
        builder = new AlleyBuilder(plugin, w, plan, clear, blocksPerTick, () -> {
            YamlConfiguration y = new YamlConfiguration();
            y.set("version", AlleyLayout.VERSION);
            y.set("lanes", count);
            y.set("built", System.currentTimeMillis());
            try {
                builtPath().getParentFile().mkdirs();
                y.save(builtPath());
            } catch (IOException e) {
                plugin.getLogger().warning("[볼링] 건설 기록 저장 실패: " + e.getMessage());
            }
            built = true;
            builder = null;
            for (LaneGame l : lanes) ensureDecor(l);
            plugin.getLogger().info("[볼링] 볼링장 완성");
            for (Player p : Bukkit.getOnlinePlayers()) if (p.hasPermission("stsv.admin")) p.sendMessage(Lang.msg("bowling.built"));
            if (who != null && !(who instanceof Player)) who.sendMessage(Lang.msg("bowling.built"));
        });
        builder.start();
    }

    private File builtPath() {
        return new File(plugin.getDataFolder(), "data/bowling_built.yml");
    }

    public void disable() {
        for (LaneGame l : lanes) {
            if (!l.free()) l.close(false);
            removeDecor(l);
        }
        if (builder != null) builder.cancel();
        builder = null;
        if (task != null) task.cancel();
        task = null;
        if (plugin.hub() != null) plugin.hub().unprovide("bowling");
        plugin.admin().removeAll(ADMIN_OWNER);
        HandlerList.unregisterAll(this);
    }

    public void tick() {
        for (LaneGame l : lanes) {
            if (l.free()) continue;
            try {
                l.tick();
            } catch (RuntimeException e) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "[볼링] 오류 (" + l.name() + "): 게임을 끝냄", e);
                l.close(false);
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Models and the lanes' fittings (display entities, never saved: drawn again when their chunk loads)
    // ------------------------------------------------------------------------------------------

    /** The item model of a model of the pack, or null when it is not there. */
    NamespacedKey model(String name) {
        return modelNames.contains(name) ? new NamespacedKey("stsv", "model/" + name) : null;
    }

    /** The item model of a flat icon of the pack (an item of the same name as its texture), or null. */
    NamespacedKey icon(String name) {
        return iconNames.contains(name) ? new NamespacedKey("stsv", name) : null;
    }

    /**
     * A lane's fittings stand (those whose chunk is loaded): the foul line, the ball return beside the approach, the
     * machine over the pins and the lane's number on it.
     */
    void ensureDecor(LaneGame l) {
        World w = module.world();
        if (w == null || !built) return;
        List<Entity> have = decor.get(l.index);
        if (have != null && !have.isEmpty() && have.stream().allMatch(Entity::isValid)) return;
        AlleyLayout a = layout;
        int i = l.index;
        // every chunk of the lane's strip must be there, or half of it would be drawn
        for (int[] c : a.chunks(i)) if (!w.isChunkLoaded(c[0], c[1])) return;
        removeDecor(l);
        List<Entity> out = new ArrayList<>();
        double y = a.surface();
        // the foul line: a thin dark strip across the lane and its gutters
        out.add(w.spawn(new Location(w, a.worldX(i, -1), y + 0.002, a.worldZ(0) - 0.04), BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(Material.BLACK_CONCRETE.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f((float) Lane.WIDTH + 2, 0.01f, 0.08f), new Quaternionf()));
            d.setViewRange(1.5f);
            d.setBrightness(new Display.Brightness(12, 15));
            d.getPersistentDataContainer().set(DECOR, PersistentDataType.BYTE, (byte) 1);
        }));
        // the ball return: its hood (the model's north) toward the foul line
        double[] rack = AlleyLayout.rack();
        NamespacedKey rackModel = model("bowling_ball_return");
        if (rackModel != null) out.add(itemDecor(w, rackModel, a.worldX(i, rack[0]), y, a.worldZ(rack[1]), 180));
        else out.add(w.spawn(new Location(w, a.worldX(i, rack[0]) - 0.4, y, a.worldZ(rack[1]) - 1.3), BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(Material.POLISHED_BLACKSTONE.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.8f, 0.7f, 2.6f), new Quaternionf()));
            d.setViewRange(1.5f);
            d.getPersistentDataContainer().set(DECOR, PersistentDataType.BYTE, (byte) 1);
        }));
        // the machine over the pins, facing the bowlers (south)
        NamespacedKey setter = model("bowling_pinsetter");
        if (setter != null) out.add(itemDecor(w, setter, a.worldX(i, Lane.WIDTH / 2), y + PINSETTER_LIFT, a.worldZ(Lane.LENGTH - 0.5), 0));
        // the lane's number, low on the dark wall beside the score sheet
        out.add(w.spawn(new Location(w, a.worldX(i, Lane.WIDTH + 1.45), y + 2.15, a.worldZ(AlleyLayout.LANE - 0.04), 0, 0), TextDisplay.class, d -> {
            d.setPersistent(false);
            d.setBillboard(Display.Billboard.FIXED);
            d.setBackgroundColor(org.bukkit.Color.fromARGB(0, 0, 0, 0));
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(3f), new Quaternionf()));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(3f);
            d.text(Component.text(String.valueOf(i + 1), net.kyori.adventure.text.format.TextColor.color(0xffb347)));
            d.getPersistentDataContainer().set(DECOR, PersistentDataType.BYTE, (byte) 1);
        }));
        decor.put(i, out);
    }

    /** How far over the lane the machine's underside hangs: the pins (1 block) stand clear under it. */
    static final double PINSETTER_LIFT = 1.25;

    private Entity itemDecor(World w, NamespacedKey model, double x, double y, double z, float yaw) {
        return w.spawn(new Location(w, x, y, z, yaw + yawOffset, 0), ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            ItemStack it = new ItemStack(Material.PAPER);
            it.editMeta(m -> m.setItemModel(model));
            d.setItemStack(it);
            d.setViewRange(2.5f);
            d.getPersistentDataContainer().set(DECOR, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private void removeDecor(LaneGame l) {
        List<Entity> have = decor.remove(l.index);
        if (have != null) for (Entity e : have) e.remove();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunk(ChunkLoadEvent e) {
        World w = module.world();
        if (w == null || !built || !e.getWorld().equals(w)) return;
        int cx = e.getChunk().getX(), cz = e.getChunk().getZ();
        for (LaneGame l : lanes) {
            for (int[] c : layout.chunks(l.index)) {
                if (c[0] != cx || c[1] != cz) continue;
                Bukkit.getScheduler().runTask(plugin, () -> ensureDecor(l));
                break;
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Players in and out
    // ------------------------------------------------------------------------------------------

    World world() {
        return module.world();
    }

    STSVPlugin plugin() {
        return plugin;
    }

    BowlingStore store() {
        return store;
    }

    AlleyLayout layout() {
        return layout;
    }

    int lobbySeconds() {
        return lobbySeconds;
    }

    int turnSeconds() {
        return turnSeconds;
    }

    int smoothing() {
        return smoothing;
    }

    /** The lane a player bowls on (waiting or playing), or null. */
    LaneGame laneOf(Player p) {
        for (LaneGame l : lanes) {
            LaneGame.Seat s = l.seat(p.getUniqueId());
            if (s != null && !s.left) return l;
        }
        return null;
    }

    /** Out on a lane in the minigame world. */
    public boolean inGame(Player p) {
        LaneGame l = laneOf(p);
        if (l == null || !l.playing()) return false;
        LaneGame.Seat s = l.seat(p.getUniqueId());
        return s != null && s.in;
    }

    /** Why a player cannot bowl now (a message key), or null. */
    String cannotPlay(Player p) {
        if (!p.isOnline() || p.isDead()) return "bowling.not-now";
        if (plugin.cosmetics() != null && plugin.cosmetics().inWardrobe(p)) return "bowling.not-now";
        if (plugin.emotes() != null && plugin.emotes().emoting(p)) return "bowling.not-now";
        if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR) return "bowling.not-now";
        if (ReturnPoint.has(p)) return "bowling.not-now";
        if (module.circuit() != null && module.circuit().raceOf(p) != null) return "bowling.not-now";
        return null;
    }

    /** A teleport of the game's own (in, out, back onto the approach): through the world's guard. */
    boolean teleport(Player p, Location to) {
        teleporting.add(p.getUniqueId());
        if (module.circuit() != null) module.circuit().teleporting(p, true);
        try {
            return p.teleport(to);
        } finally {
            teleporting.remove(p.getUniqueId());
            if (module.circuit() != null) module.circuit().teleporting(p, false);
        }
    }

    /** Back where they were, with everything. */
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

    /** The bowler's hotbar: 던지기 (hold right click) first, the three spins next to it, 나가기 on the right. */
    @SuppressWarnings("UnstableApiUsage")
    void giveItems(Player p, Throw.Spin picked) {
        ItemStack ball = new ItemStack(Material.FIREWORK_STAR);
        NamespacedKey ballIcon = icon("bowling_icon");
        ball.editMeta(m -> {
            m.itemName(Lang.item("bowling.item-throw"));
            m.lore(Lang.items("bowling.item-throw-lore"));
            m.setMaxStackSize(1);
            if (ballIcon != null) m.setItemModel(ballIcon);
            m.getPersistentDataContainer().set(ITEM, PersistentDataType.STRING, "throw");
        });
        // held like a bow without ever finishing: the hold is the gauge
        ball.setData(DataComponentTypes.CONSUMABLE, Consumable.consumable().consumeSeconds(3600).animation(ItemUseAnimation.NONE)
                .sound(Key.key("minecraft:intentionally_empty")).hasConsumeParticles(false).build());
        ItemStack leave = new ItemStack(Material.BARRIER);
        leave.editMeta(m -> {
            m.itemName(Lang.item("bowling.item-leave"));
            m.lore(Lang.items("bowling.item-leave-lore"));
            m.getPersistentDataContainer().set(ITEM, PersistentDataType.STRING, "leave");
        });
        p.getInventory().setItem(0, ball);
        p.getInventory().setItem(8, leave);
        markSpin(p, picked);
        p.getInventory().setHeldItemSlot(0);
    }

    /** The three spin items; the picked one is marked (a glint and a tick) and a hook's name says how strong it is. */
    void markSpin(Player p, Throw.Spin picked) {
        for (int side = -1; side <= 1; side++) {
            ItemStack it = new ItemStack(Material.PAPER);
            String id = side < 0 ? "left" : side > 0 ? "right" : "straight";
            NamespacedKey model = icon("bowling_spin_" + id + "_icon");
            boolean on = picked.side == side;
            String key = "bowling.item-spin-" + id, lore = side == 0 ? "bowling.item-spin-straight-lore" : "bowling.item-spin-lore";
            it.editMeta(m -> {
                m.itemName(on ? Lang.item("bowling.item-spin-picked", "spin", LaneGame.spinName(picked)) : Lang.item(key));
                m.lore(Lang.items(lore));
                m.setMaxStackSize(1);
                if (model != null) m.setItemModel(model);
                if (on) m.setEnchantmentGlintOverride(true);
                m.getPersistentDataContainer().set(ITEM, PersistentDataType.STRING, "spin-" + id);
            });
            p.getInventory().setItem(2 + side, it);
        }
    }

    /** A game of 200 or more: the titles, and the whole server hears of it. */
    void honour(UUID player, String name, int score) {
        if (plugin.profiles() != null) {
            if (score >= 200) plugin.profiles().grantTitle(player, TITLE_200);
            if (score >= 250) plugin.profiles().grantTitle(player, TITLE_250);
            if (score >= Score.PERFECT) plugin.profiles().grantTitle(player, TITLE_300);
        }
        if (score >= Score.PERFECT) Bukkit.broadcast(Lang.msg("bowling.perfect", "player", name));
        else if (announceScore > 0 && score >= announceScore) Bukkit.broadcast(Lang.msg("bowling.high-score", "player", name, "score", score));
    }

    // ------------------------------------------------------------------------------------------
    // /볼링
    // ------------------------------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("기록") || sub.equals("순위") || sub.equals("records")) {
            showRecords(sender, args.length > 1 ? args[1] : null);
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Lang.msg("common.players-only"));
            return true;
        }
        switch (sub) {
            case "", "참가", "join" -> join(p);
            case "준비", "ready" -> {
                LaneGame l = laneOf(p);
                if (l == null || !l.lobby()) p.sendMessage(Lang.msg("bowling.not-in"));
                else l.toggleReady(p);
            }
            case "혼자", "연습", "solo" -> solo(p);
            case "봇", "bot" -> bot(p, args.length > 1 ? args[1] : null);
            case "나가기", "leave" -> leave(p);
            case "규칙", "도움", "help" -> {
                for (String line : Lang.raw("bowling.rules", "seconds", turnSeconds).split("\n")) p.sendMessage(Text.mm(line));
            }
            default -> p.sendMessage(Lang.msg("bowling.usage"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("참가", "준비", "혼자", "봇", "나가기", "기록", "규칙");
        if (args.length == 2 && args[0].equals("봇")) return List.of("쉬움", "보통", "어려움", "빼기");
        if (args.length == 2 && args[0].equals("기록")) return Names.complete(sender, args[1]);
        return List.of();
    }

    /** /볼링 참가: a waiting room with room in it, else a free lane (announced). */
    public void join(Player p) {
        LaneGame mine = laneOf(p);
        if (mine != null) {
            if (mine.lobby()) lobbyMessage(p, mine);
            else p.sendMessage(Lang.msg("bowling.already"));
            return;
        }
        if (!built || module.world() == null) {
            p.sendMessage(Lang.msg("bowling.building"));
            return;
        }
        String why = cannotPlay(p);
        if (why != null) {
            p.sendMessage(Lang.msg(why));
            return;
        }
        LaneGame lane = null;
        for (LaneGame l : lanes) if (l.lobby() && l.seats.size() < LaneGame.MAX_SEATS) {
            lane = l;
            break;
        }
        boolean opened = false;
        if (lane == null) {
            for (LaneGame l : lanes) if (l.free()) {
                lane = l;
                break;
            }
            if (lane == null) {
                p.sendMessage(Lang.msg("bowling.no-free"));
                return;
            }
            lane.open();
            opened = true;
        }
        lane.join(p);
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.6f, 1.6f);
        if (opened) {
            p.sendMessage(Lang.msg("bowling.opened", "lane", lane.index + 1, "seconds", lobbySeconds));
            if (announce) {
                Component line = Lang.msg("bowling.announce", "player", Names.mini(p)).append(Component.space())
                        .append(Lang.mm("bowling.join-button").clickEvent(ClickEvent.runCommand("/볼링 참가"))
                                .hoverEvent(HoverEvent.showText(Lang.mm("bowling.join-hover"))));
                for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p) && laneOf(o) == null && !ReturnPoint.has(o)) o.sendMessage(line);
            }
        } else {
            for (LaneGame.Seat s : lane.seats) {
                Player o = s.player();
                if (o != null && !o.equals(p)) {
                    o.sendMessage(Lang.msg("bowling.joined-other", "player", Names.mini(p)));
                    o.playSound(o, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.6f, 1.8f);
                }
            }
        }
        lobbyMessage(p, lane);
    }

    /** The waiting room's lines: the lane and who is on it, and the buttons. */
    private void lobbyMessage(Player p, LaneGame l) {
        p.sendMessage(Lang.msg("bowling.lobby", "lane", l.index + 1, "count", l.seats.size()));
        boolean alone = l.humans() == 1, host = p.getUniqueId().equals(l.host);
        Component buttons = Component.empty().append(button("bowling.button-ready", "/볼링 준비", "bowling.button-ready-hover"));
        if (alone) buttons = buttons.append(Component.space()).append(button("bowling.button-solo", "/볼링 혼자", "bowling.button-solo-hover"));
        if (host) {
            buttons = buttons.append(Component.space()).append(Lang.mm("bowling.button-bot"));
            for (Bot.Level lv : Bot.Level.values())
                buttons = buttons.append(Component.space()).append(button("bowling.button-level-" + lv.id, "/볼링 봇 " + lv.label,
                        alone ? "bowling.button-bot-hover" : "bowling.button-bot-add-hover"));
        }
        buttons = buttons.append(Component.space()).append(button("bowling.button-leave", "/볼링 나가기", "bowling.button-leave-hover"));
        p.sendMessage(buttons);
    }

    private static Component button(String key, String command, String hover) {
        return Lang.mm(key).clickEvent(ClickEvent.runCommand(command)).hoverEvent(HoverEvent.showText(Lang.mm(hover)));
    }

    /** The waiting room a command acts on: the player's own, or one opened for them now. */
    private LaneGame lobbyFor(Player p) {
        LaneGame l = laneOf(p);
        if (l == null) {
            join(p);
            l = laneOf(p);
            if (l == null) return null;
        }
        if (!l.lobby()) {
            p.sendMessage(Lang.msg("bowling.already"));
            return null;
        }
        return l;
    }

    /** /볼링 혼자: alone on the lane, now. */
    void solo(Player p) {
        LaneGame l = lobbyFor(p);
        if (l == null) return;
        if (l.humans() > 1) {
            p.sendMessage(Lang.msg("bowling.solo-not-alone"));
            return;
        }
        l.removeBot();
        l.startNow();
    }

    /** /볼링 봇 &lt;level|빼기&gt;: alone, the game starts now with the bot; with others, the bot joins the waiting room. */
    void bot(Player p, String word) {
        Bot.Level level = Bot.Level.of(word);
        boolean remove = "빼기".equals(word) || "없음".equals(word);
        if (level == null && !remove) {
            p.sendMessage(Lang.msg("bowling.bot-levels"));
            return;
        }
        LaneGame l = lobbyFor(p);
        if (l == null) return;
        if (!p.getUniqueId().equals(l.host)) {
            p.sendMessage(Lang.msg("bowling.bot-host"));
            return;
        }
        if (remove) {
            if (l.botSeat() != null) {
                l.removeBot();
                for (LaneGame.Seat s : l.seats) if (s.player() != null) s.player().sendMessage(Lang.msg("bowling.bot-removed"));
            }
            return;
        }
        if (!l.setBot(level)) {
            p.sendMessage(Lang.msg("bowling.lane-full"));
            return;
        }
        if (l.humans() == 1) l.startNow();
        else for (LaneGame.Seat s : l.seats) if (s.player() != null) s.player().sendMessage(Lang.msg("bowling.bot-added", "level", level.label));
    }

    /** /볼링 나가기: out of the waiting room or the game (the frames left stay empty). */
    public void leave(Player p) {
        LaneGame l = laneOf(p);
        if (l == null) {
            p.sendMessage(Lang.msg("bowling.not-in"));
            return;
        }
        if (l.lobby()) {
            l.leaveLobby(p);
            p.sendMessage(Lang.msg("bowling.left-lobby"));
            return;
        }
        LaneGame.Seat s = l.seat(p.getUniqueId());
        if (s != null) l.out(s, "bowling.left");
    }

    /** A player quits: out of their waiting room or game, put back now. */
    public void quit(Player p) {
        LaneGame l = laneOf(p);
        if (l == null) return;
        if (l.lobby()) l.leaveLobby(p);
        else {
            LaneGame.Seat s = l.seat(p.getUniqueId());
            if (s != null) l.out(s, null);
        }
    }

    // ------------------------------------------------------------------------------------------
    // The bowlers' hands, commands and teleports
    // ------------------------------------------------------------------------------------------

    private static String itemOf(ItemStack it) {
        return it == null || !it.hasItemMeta() ? null : it.getItemMeta().getPersistentDataContainer().get(ITEM, PersistentDataType.STRING);
    }

    /** The side of a spin item (-1 왼쪽 휨, 0 직구, 1 오른쪽 휨), or null for anything else. */
    private static Integer spinSide(String item) {
        if (item == null) return null;
        return switch (item) {
            case "spin-left" -> -1;
            case "spin-straight" -> 0;
            case "spin-right" -> 1;
            default -> null;
        };
    }

    /** Right click with the lane's items (after the world's guard, which refuses using blocks there: the item still may). */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!inGame(p)) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            if (e.getAction() == Action.PHYSICAL) e.setCancelled(true);
            return;
        }
        e.setUseInteractedBlock(Event.Result.DENY);
        if (e.getHand() != EquipmentSlot.HAND) {
            e.setUseItemInHand(Event.Result.DENY);
            return;
        }
        String what = itemOf(e.getItem());
        if ("leave".equals(what)) {
            e.setUseItemInHand(Event.Result.DENY);
            long now = System.currentTimeMillis();
            Long asked = leaveAsk.get(p.getUniqueId());
            if (asked != null && now - asked < 3000) {
                leaveAsk.remove(p.getUniqueId());
                leave(p);
            } else {
                leaveAsk.put(p.getUniqueId(), now);
                HudModule.flash(p, Lang.mm("bowling.leave-confirm"), 3000);
            }
            return;
        }
        LaneGame l = laneOf(p);
        Integer side = spinSide(what);
        if (side != null) {
            // a click picks the spin (the same hook again: stronger); a held button repeats the click, which is not another one
            e.setUseItemInHand(Event.Result.DENY);
            long now = System.currentTimeMillis();
            Long last = spinClick.put(p.getUniqueId(), now);
            if (l != null && (last == null || now - last > 300)) l.clickSpin(p, side);
            return;
        }
        if (!"throw".equals(what)) {
            e.setUseItemInHand(Event.Result.DENY);
            return;
        }
        if (p.isHandRaised()) return;       // the hold goes on (a repeated click while held)
        e.setUseItemInHand(l != null && l.press(p) ? Event.Result.ALLOW : Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRelease(PlayerStopUsingItemEvent e) {
        if (!"throw".equals(itemOf(e.getItem()))) return;
        Player p = e.getPlayer();
        LaneGame l = laneOf(p);
        if (l == null || !l.playing()) return;
        LaneGame.Seat s = l.seat(p.getUniqueId());
        if (s == null) return;
        // the hand moved to another slot: not a throw, the gauge is let go
        if (!"throw".equals(itemOf(p.getInventory().getItemInMainHand()))) {
            l.stopCharge(s);
            return;
        }
        l.release(p);
    }

    /** The hand leaves the ball while the gauge runs: not a throw. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent e) {
        Player p = e.getPlayer();
        LaneGame l = laneOf(p);
        if (l == null || !l.playing()) return;
        LaneGame.Seat s = l.seat(p.getUniqueId());
        if (s != null && s.charging && e.getNewSlot() != e.getPreviousSlot()) l.stopCharge(s);
    }

    /** The hold never finishes (an hour), but just in case. */
    @EventHandler(ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        if ("throw".equals(itemOf(e.getItem()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (inGame(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && inGame(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrag(InventoryDragEvent e) {
        if (e.getWhoClicked() instanceof Player p && inGame(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!inGame(p) || p.hasPermission("stsv.admin")) return;
        String word = e.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (!ALLOWED.contains(word)) {
            e.setCancelled(true);
            p.sendMessage(Lang.msg("bowling.no-command"));
        }
    }

    /** Nobody on a lane is taken away but by the game; a step along the approach is fine. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        if (teleporting.contains(p.getUniqueId()) || !inGame(p) || e.getTo() == null) return;
        boolean away = e.getTo().getWorld() != e.getFrom().getWorld() || e.getTo().distanceSquared(e.getFrom()) > 12 * 12;
        if (away) {
            e.setCancelled(true);
            p.sendMessage(Lang.msg("bowling.no-teleport"));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        leaveAsk.remove(e.getPlayer().getUniqueId());
        spinClick.remove(e.getPlayer().getUniqueId());
        quit(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        if (inGame(e.getPlayer())) leave(e.getPlayer());
    }

    // ------------------------------------------------------------------------------------------
    // Records
    // ------------------------------------------------------------------------------------------

    public void showRecords(CommandSender s, String name) {
        if (name != null) {
            BowlingStore.Row r = store.byName(name);
            if (r == null) {
                s.sendMessage(Lang.msg("bowling.records-unknown", "player", name));
                return;
            }
            recordLine(s, r);
            return;
        }
        s.sendMessage(Lang.mm("bowling.records-head"));
        List<BowlingStore.Row> top = store.top(10);
        if (top.isEmpty()) s.sendMessage(Lang.mm("bowling.records-none"));
        int k = 0;
        for (BowlingStore.Row r : top) s.sendMessage(Lang.mm("bowling.records-line", "rank", ++k, "player", Names.mini(r.player()), "best", r.best(),
                "with", with(r), "average", r.average(), "games", r.games()));
        if (s instanceof Player p) {
            BowlingStore.Row mine = store.get(p.getUniqueId());
            if (mine != null) recordLine(s, mine);
        }
    }

    /** How the best game was bowled, as the records mark it (nothing for a game with people). */
    private static String with(BowlingStore.Row r) {
        return switch (r.bestWith()) {
            case BOT -> Lang.raw("bowling.record-with-bot");
            case ALONE -> Lang.raw("bowling.record-alone");
            default -> "";
        };
    }

    private void recordLine(CommandSender s, BowlingStore.Row r) {
        int rank = store.rank(r.player());
        s.sendMessage(Lang.mm("bowling.records-mine", "player", Names.mini(r.player()), "best", r.best(), "with", with(r), "average", r.average(),
                "games", r.games(), "strikes", r.strikes(), "spares", r.spares(), "perfects", r.perfects(), "rank", rank == 0 ? "-" : String.valueOf(rank)));
    }

    /** For the hub: {bowling_status} (who waits, how many lanes play), {bowling_mine} (my best and average). */
    public Map<String, String> hubValues(Player p) {
        Map<String, String> m = new HashMap<>();
        int waiting = 0, games = 0;
        for (LaneGame l : lanes) {
            if (l.lobby()) waiting += l.humans();
            else if (l.playing()) games++;
        }
        m.put("bowling_status", waiting + games == 0 ? Lang.raw("bowling.hub-quiet") : Lang.raw("bowling.hub-busy", "waiting", waiting, "games", games));
        BowlingStore.Row r = store.get(p.getUniqueId());
        m.put("bowling_mine", r == null ? Lang.raw("bowling.hub-mine-none") : Lang.raw("bowling.hub-mine", "best", r.best(), "average", r.average(),
                "games", r.games()));
        return m;
    }

    // ------------------------------------------------------------------------------------------
    // Admin: /관리자 볼링
    // ------------------------------------------------------------------------------------------

    void admin(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "목록" : a[0];
        World w = module.world();
        switch (sub) {
            case "목록" -> {
                s.sendMessage(Text.mm("<gray>볼링: 레인 <white>" + lanes.size() + "</white> · " + (builder != null ? "짓는 중" : built ? "지어 둠" : "안 지음")));
                for (LaneGame l : lanes) {
                    StringBuilder who = new StringBuilder();
                    for (LaneGame.Seat x : l.seats) who.append(x.label()).append(l.playing() ? "(" + x.score.total() + ")" : "").append(' ');
                    s.sendMessage(Text.mm("<gray> " + (l.index + 1) + "번 <white>" + l.state.name() + "</white> " + Text.plain(who.toString().trim())));
                }
            }
            case "건설" -> {
                if (w == null) {
                    s.sendMessage(Lang.msg("bowling.admin-no-world"));
                    return;
                }
                build(w, s);
                s.sendMessage(Lang.msg("bowling.admin-build", "count", lanes.size()));
            }
            case "중지" -> {
                int n = 0;
                for (LaneGame l : lanes) {
                    if (l.free()) continue;
                    if (a.length >= 2 && !a[1].equals("전체") && !a[1].equals(String.valueOf(l.index + 1))) continue;
                    l.close(false);
                    n++;
                }
                s.sendMessage(Lang.msg("bowling.admin-stopped", "count", n));
            }
            case "이동" -> {
                if (!(s instanceof Player p) || w == null) return;
                int i = 0;
                if (a.length >= 2) {
                    try {
                        i = Integer.parseInt(a[1]) - 1;
                    } catch (NumberFormatException ex) {
                        i = -1;
                    }
                }
                if (i < 0 || i >= lanes.size()) {
                    s.sendMessage(Text.mm("<gray>/관리자 볼링 이동 <1-" + lanes.size() + ">"));
                    return;
                }
                double[] at = AlleyLayout.mark();
                int lane = i;
                teleport(p, new Location(w, layout.worldX(i, at[0]), layout.surface(), layout.worldZ(at[1] - 2), AlleyLayout.DOWN_LANE_YAW, 5));
                Bukkit.getScheduler().runTaskLater(plugin, () -> ensureDecor(lanes.get(lane)), 5L);
            }
            case "기록초기화" -> {
                if (a.length < 2) {
                    s.sendMessage(Text.mm("<gray>/관리자 볼링 기록초기화 <플레이어|전체> 확인"));
                    return;
                }
                UUID who = null;
                if (!a[1].equals("전체")) {
                    BowlingStore.Row r = store.byName(a[1]);
                    if (r == null) {
                        s.sendMessage(Lang.msg("bowling.records-unknown", "player", a[1]));
                        return;
                    }
                    who = r.player();
                }
                if (!a[a.length - 1].equals("확인")) {
                    s.sendMessage(Text.mm("<yellow>정말 지우려면 끝에 '확인' 을 붙여 다시: /관리자 볼링 기록초기화 " + a[1] + " 확인"));
                    return;
                }
                store.reset(who).thenAccept(n -> Bukkit.getScheduler().runTask(plugin, () -> s.sendMessage(Lang.msg("bowling.admin-reset", "count", n))));
            }
            default -> s.sendMessage(Text.mm("<gray>/관리자 볼링 목록 | 건설 | 중지 [레인|전체] | 이동 [레인] | 기록초기화 <플레이어|전체> 확인"));
        }
    }

    List<String> adminComplete(String[] a) {
        if (a.length == 1) return List.of("목록", "건설", "중지", "이동", "기록초기화");
        if (a.length == 2 && (a[0].equals("중지") || a[0].equals("이동"))) {
            List<String> out = new ArrayList<>();
            for (LaneGame l : lanes) out.add(String.valueOf(l.index + 1));
            if (a[0].equals("중지")) out.add("전체");
            return out;
        }
        if (a.length == 2 && a[0].equals("기록초기화")) return List.of("전체");
        return List.of();
    }

    void report(CommandSender s) {
        int playing = 0, waiting = 0;
        for (LaneGame l : lanes) {
            if (l.playing()) playing++;
            if (l.lobby()) waiting += l.humans();
        }
        s.sendMessage(Text.mm("<gray>볼링: 레인 <white>" + lanes.size() + "</white> · 게임 <white>" + playing + "</white> · 대기 <white>" + waiting + "</white>"));
    }
}
