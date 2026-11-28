package dev.stsv.core.minigame.alkkagi;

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
 * 장기알까기 (/알까기): janggi pieces flicked off a janggi board, 1:1 or against the bot. Holds the tables (each one board
 * in the minigame world, {@link Table}), their build ({@link BoardBuilder}), the records ({@link AlkkagiStore}) and the
 * command; {@link MinigameModule} owns the world and its protection. README "미니게임 · 장기알까기".
 */
public final class Alkkagi implements Listener, TabExecutor {

    public static final String ADMIN_OWNER = "STSV 장기알까기";
    public static final NamespacedKey ITEM = new NamespacedKey("stsv", "alkkagi_item");
    static final NamespacedKey DECOR = new NamespacedKey("stsv", "alkkagi_decor");
    /** The title for ten wins in a row (content/stsv/titles/minigame_alkkagi.yml). */
    public static final String STREAK_TITLE = "stsv:alkkagi_streak10";
    /** Where the tables stand: far from the circuit's tracks (x ≥ 0, z near 0); each 48 blocks further along x. */
    static final int ORIGIN_X = -8188, ORIGIN_Z = -8189, BASE_Y = 100, SPACING = 48;
    /** Commands a player at a table (or watching one) may still use. */
    private static final Set<String> ALLOWED = Set.of("알까기", "alkkagi", "장기알까기", "stsv:알까기", "미니게임", "minigame", "msg", "tell", "w", "r",
            "귓", "귓속말", "답장");
    /** Are the piece models drawn at the piece's own size (§6: king 1.0 · middle 0.82 · small 0.66)? Else scaled here. */
    static final boolean MODELS_SIZED = true;

    private final STSVPlugin plugin;
    private final MinigameModule module;
    private final AlkkagiStore store;
    private final List<Table> tables = new ArrayList<>();
    private final Set<UUID> teleporting = new HashSet<>();
    private final Map<UUID, Long> leaveAsk = new HashMap<>();
    private final Map<Integer, List<Entity>> decor = new HashMap<>();
    private Set<String> modelNames = Set.of();
    private BoardBuilder builder;
    private org.bukkit.scheduler.BukkitTask task;
    private boolean built;
    private int lobbySeconds, turnSeconds, maxTurns, maxWatchers, smoothing, blocksPerTick;
    private boolean announce, watchOn;
    private float yawOffset;

    public Alkkagi(STSVPlugin plugin, MinigameModule module) {
        this.plugin = plugin;
        this.module = module;
        this.store = new AlkkagiStore(plugin.db());
    }

    // ------------------------------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------------------------------

    public void enable() {
        store.init();
        load();
        PluginCommand c = plugin.getCommand("알까기");
        if (c != null) {
            c.setExecutor(this);
            c.setTabCompleter(this);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.admin().add(ADMIN_OWNER, "알까기", "목록 | 건설 | 중지 [판|전체] | 이동 [판] | 기록초기화 <플레이어|전체> 확인",
                "장기알까기 판 · 게임 · 기록 관리", this::admin, (s, a) -> adminComplete(a));
        plugin.admin().report(ADMIN_OWNER, (s, a) -> report(s));
        if (plugin.hub() != null) plugin.hub().provide("alkkagi", this::hubValues);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        // once the minigame module has made the world (its task on the first tick)
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            World w = module.world();
            if (w != null) worldReady(w);
        }, 3L);
    }

    public void load() {
        var c = plugin.getConfig();
        int count = Math.clamp(c.getInt("minigames.alkkagi.tables"), 1, 8);
        lobbySeconds = Math.clamp(c.getInt("minigames.alkkagi.lobby-seconds"), 5, 300);
        turnSeconds = Math.clamp(c.getInt("minigames.alkkagi.turn-seconds"), 5, 120);
        maxTurns = Math.clamp(c.getInt("minigames.alkkagi.max-turns"), 10, 1000);
        announce = c.getBoolean("minigames.alkkagi.announce");
        watchOn = c.getBoolean("minigames.alkkagi.spectate.enabled");
        maxWatchers = Math.clamp(c.getInt("minigames.alkkagi.spectate.max-per-table"), 0, 100);
        blocksPerTick = Math.clamp(c.getInt("minigames.build-blocks-per-tick"), 500, 50_000);
        smoothing = Math.clamp(c.getInt("vehicles.smoothing-ticks"), 1, 5);
        yawOffset = (float) c.getDouble("furniture.display-yaw-offset");
        Set<String> names = new HashSet<>();
        for (ContentPack pack : plugin.content().packs()) {
            if (!Files.isDirectory(pack.models())) continue;
            try (var s = Files.list(pack.models())) {
                s.map(f -> f.getFileName().toString()).filter(n -> n.endsWith(".bbmodel")).forEach(n -> names.add(n.substring(0, n.length() - 8)));
            } catch (IOException e) {
                plugin.getLogger().warning("[알까기] " + pack.id() + "/models: " + e.getMessage());
            }
        }
        modelNames = names;
        // more tables: the new ones are added (and built); fewer: the extra ones stay built, unused
        while (tables.size() < count) {
            int i = tables.size();
            tables.add(new Table(this, i, new BoardLayout(ORIGIN_X + i * SPACING, BASE_Y, ORIGIN_Z)));
        }
        while (tables.size() > count && tables.getLast().free()) tables.removeLast();
        long have = names.stream().filter(n -> n.startsWith("janggi_")).count();
        plugin.getLogger().info("[알까기] 판 " + tables.size() + "개, 장기알 모델 " + have + "개" + (have < 14 ? " (없는 것은 색 판으로)" : ""));
    }

    /** The minigame world is there: builds the tables never built here (or built by an older version). */
    public void worldReady(World w) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(builtPath());
        built = y.getInt("version") == BoardLayout.VERSION && y.getInt("tables") >= tables.size();
        if (!built) build(w, null);
        else for (Table t : tables) ensureDecor(t);
    }

    /** Builds every table again (an admin, or a first start); who to tell when it is done. */
    void build(World w, CommandSender who) {
        if (builder != null && builder.running()) {
            if (who != null) who.sendMessage(Lang.msg("alkkagi.admin-building"));
            return;
        }
        for (Table t : tables) if (!t.free()) t.close(false);
        built = false;
        List<BoardLayout> ls = new ArrayList<>();
        for (Table t : tables) {
            removeDecor(t);
            ls.add(t.layout);
        }
        plugin.getLogger().info("[알까기] 판 " + ls.size() + "개 짓는 중");
        builder = new BoardBuilder(plugin, w, ls, blocksPerTick, () -> {
            YamlConfiguration y = new YamlConfiguration();
            y.set("version", BoardLayout.VERSION);
            y.set("tables", ls.size());
            y.set("built", System.currentTimeMillis());
            try {
                builtPath().getParentFile().mkdirs();
                y.save(builtPath());
            } catch (IOException e) {
                plugin.getLogger().warning("[알까기] 건설 기록 저장 실패: " + e.getMessage());
            }
            built = true;
            builder = null;
            for (Table t : tables) ensureDecor(t);
            plugin.getLogger().info("[알까기] 판 완성");
            for (Player p : Bukkit.getOnlinePlayers()) if (p.hasPermission("stsv.admin")) p.sendMessage(Lang.msg("alkkagi.built"));
            if (who != null && !(who instanceof Player)) who.sendMessage(Lang.msg("alkkagi.built"));
        });
        builder.start();
    }

    private File builtPath() {
        return new File(plugin.getDataFolder(), "data/alkkagi_built.yml");
    }

    public void disable() {
        for (Table t : tables) {
            if (!t.free()) t.close(false);
            removeDecor(t);
        }
        if (builder != null) builder.cancel();
        builder = null;
        if (task != null) task.cancel();
        task = null;
        if (plugin.hub() != null) plugin.hub().unprovide("alkkagi");
        plugin.admin().removeAll(ADMIN_OWNER);
        HandlerList.unregisterAll(this);
    }

    public void tick() {
        for (Table t : tables) {
            if (t.free()) continue;
            try {
                t.tick();
            } catch (RuntimeException e) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "[알까기] 오류 (" + t.name() + "): 게임을 끝냄", e);
                t.close(false);
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Models and the board's lines (display entities, never saved: drawn again when the board's chunk loads)
    // ------------------------------------------------------------------------------------------

    /** The item model of a model of the packs, or null when it is not there. */
    NamespacedKey model(String name) {
        return modelNames.contains(name) ? new NamespacedKey("stsv", "model/" + name) : null;
    }

    boolean modelsSized() {
        return MODELS_SIZED;
    }

    /** The table's tiles and palace crosses stand (when its board's chunk is loaded). */
    void ensureDecor(Table t) {
        World w = module.world();
        if (w == null || !built) return;
        int cx = Math.floorDiv(t.layout.originX() + 4, 16), cz = Math.floorDiv(t.layout.originZ() + 4, 16);
        if (!w.isChunkLoaded(cx, cz)) return;
        List<Entity> have = decor.get(t.index);
        if (have != null && !have.isEmpty() && have.stream().allMatch(Entity::isValid)) return;
        removeDecor(t);
        BoardLayout l = t.layout;
        // strays of an earlier drawing
        Location mid = new Location(w, l.worldX(4), l.surface(), l.worldZ(4.5));
        for (Entity e : w.getNearbyEntities(mid, 7, 3, 7)) if (e.getPersistentDataContainer().has(DECOR)) e.remove();
        List<Entity> out = new ArrayList<>();
        NamespacedKey palace = model("janggi_palace_x");
        List<BoardLayout.Tile> tiles = BoardLayout.tiles();
        boolean tileModels = tiles.stream().allMatch(x -> model(x.model()) != null);
        if (tileModels) {
            // the tiles: their top (the model's pivot) is where the pieces stand
            for (BoardLayout.Tile x : tiles) out.add(itemDecor(w, model(x.model()), l.worldX(x.file()), l.surface(), l.worldZ(x.rank()), x.yaw()));
        } else {
            // no tile models: one wooden slab over the blocks, the lines as thin dark strips
            out.add(w.spawn(new Location(w, l.worldX(-0.5), l.blockTop(), l.worldZ(-0.5)), BlockDisplay.class, d -> {
                d.setPersistent(false);
                d.setBlock(Material.BIRCH_PLANKS.createBlockData());
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(Piece.FILES, (float) BoardLayout.TILE, Piece.RANKS),
                        new Quaternionf()));
                d.setViewRange(1.2f);
                d.getPersistentDataContainer().set(DECOR, PersistentDataType.BYTE, (byte) 1);
            }));
            for (int r = 0; r < Piece.RANKS; r++) out.add(line(w, l.worldX(0), l.surface(), l.worldZ(r), Piece.FILES - 1, 0));
            for (int f = 0; f < Piece.FILES; f++) out.add(line(w, l.worldX(f), l.surface(), l.worldZ(0), Piece.RANKS - 1, -Math.PI / 2));
        }
        for (int[] p : BoardLayout.palaces()) {
            if (palace != null && tileModels) out.add(itemDecor(w, palace, l.worldX(p[0]), l.surface() + 0.001, l.worldZ(p[1]), 0));
            else {
                double len = 2 * Math.sqrt(2);
                out.add(line(w, l.worldX(p[0] - 1), l.surface(), l.worldZ(p[1] - 1), len, -Math.PI / 4));
                out.add(line(w, l.worldX(p[0] + 1), l.surface(), l.worldZ(p[1] - 1), len, -3 * Math.PI / 4));
            }
        }
        decor.put(t.index, out);
    }

    private Entity itemDecor(World w, NamespacedKey model, double x, double y, double z, float yaw) {
        return w.spawn(new Location(w, x, y, z, yaw + yawOffset, 0), ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            ItemStack it = new ItemStack(Material.PAPER);
            it.editMeta(m -> m.setItemModel(model));
            d.setItemStack(it);
            d.setViewRange(1.2f);
            d.getPersistentDataContainer().set(DECOR, PersistentDataType.BYTE, (byte) 1);
        });
    }

    /** A line from (x, z) this long, turned by angle (0 = along +x, −π/2 = along +z) about its start. */
    private Entity line(World w, double x, double y, double z, double length, double angle) {
        float width = 0.05f;
        return w.spawn(new Location(w, x, y + 0.002, z), BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(Material.BLACK_CONCRETE.createBlockData());
            Quaternionf rot = new Quaternionf().rotateY((float) angle);
            Vector3f shift = rot.transform(new Vector3f(0, 0, -width / 2));
            d.setTransformation(new Transformation(shift, rot, new Vector3f((float) length, 0.01f, width), new Quaternionf()));
            d.setViewRange(1.2f);
            d.setBrightness(new Display.Brightness(10, 15));
            d.getPersistentDataContainer().set(DECOR, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private void removeDecor(Table t) {
        List<Entity> have = decor.remove(t.index);
        if (have != null) for (Entity e : have) e.remove();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunk(ChunkLoadEvent e) {
        World w = module.world();
        if (w == null || !e.getWorld().equals(w)) return;
        for (Table t : tables) {
            int cx = Math.floorDiv(t.layout.originX() + 4, 16), cz = Math.floorDiv(t.layout.originZ() + 4, 16);
            if (e.getChunk().getX() == cx && e.getChunk().getZ() == cz) Bukkit.getScheduler().runTask(plugin, () -> ensureDecor(t));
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

    AlkkagiStore store() {
        return store;
    }

    int lobbySeconds() {
        return lobbySeconds;
    }

    int turnSeconds() {
        return turnSeconds;
    }

    int maxTurns() {
        return maxTurns;
    }

    int smoothing() {
        return smoothing;
    }

    float yawOffset() {
        return yawOffset;
    }

    /** The table a player sits at (waiting or playing), or null. */
    Table tableOf(Player p) {
        for (Table t : tables) {
            Table.Seat s = t.seat(p.getUniqueId());
            if (s != null && !s.left) return t;
        }
        return null;
    }

    Table watchTable(Player p) {
        for (Table t : tables) if (t.watchers.containsKey(p.getUniqueId())) return t;
        return null;
    }

    /** Out at a table in the minigame world, or watching one. */
    public boolean inGame(Player p) {
        Table t = tableOf(p);
        if (t != null && t.playing()) {
            Table.Seat s = t.seat(p.getUniqueId());
            if (s != null && s.in) return true;
        }
        return watchTable(p) != null;
    }

    private boolean seated(Player p) {
        Table t = tableOf(p);
        Table.Seat s = t == null ? null : t.seat(p.getUniqueId());
        return s != null && s.in && t.playing();
    }

    /** Why a player cannot sit down now (a message key), or null. */
    String cannotPlay(Player p) {
        if (!p.isOnline() || p.isDead()) return "alkkagi.not-now";
        if (plugin.cosmetics() != null && plugin.cosmetics().inWardrobe(p)) return "alkkagi.not-now";
        if (plugin.emotes() != null && plugin.emotes().emoting(p)) return "alkkagi.not-now";
        if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR) return "alkkagi.not-now";
        if (ReturnPoint.has(p)) return "alkkagi.not-now";
        if (module.circuit() != null && module.circuit().raceOf(p) != null) return "alkkagi.not-now";
        return null;
    }

    /** A teleport of the game's own (in, out, back onto the walkway): through the world's guard. */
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

    /** The two items at the table: 튕기기 (hold right click) in the middle, 나가기 on the right. */
    @SuppressWarnings("UnstableApiUsage")
    void giveItems(Player p) {
        ItemStack flick = new ItemStack(Material.STICK);
        flick.editMeta(m -> {
            m.itemName(Lang.item("alkkagi.item-flick"));
            m.lore(Lang.items("alkkagi.item-flick-lore"));
            m.setMaxStackSize(1);
            m.getPersistentDataContainer().set(ITEM, PersistentDataType.STRING, "flick");
        });
        // held like a bow without ever finishing: the hold is the gauge
        flick.setData(DataComponentTypes.CONSUMABLE, Consumable.consumable().consumeSeconds(3600).animation(ItemUseAnimation.NONE)
                .sound(Key.key("minecraft:intentionally_empty")).hasConsumeParticles(false).build());
        ItemStack leave = new ItemStack(Material.BARRIER);
        leave.editMeta(m -> {
            m.itemName(Lang.item("alkkagi.item-leave"));
            m.lore(Lang.items("alkkagi.item-leave-lore"));
            m.getPersistentDataContainer().set(ITEM, PersistentDataType.STRING, "leave");
        });
        p.getInventory().setItem(4, flick);
        p.getInventory().setItem(8, leave);
        p.getInventory().setHeldItemSlot(4);
    }

    void streakTitle(UUID player) {
        if (plugin.profiles() != null) plugin.profiles().grantTitle(player, STREAK_TITLE);
    }

    // ------------------------------------------------------------------------------------------
    // /알까기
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
                Table t = tableOf(p);
                if (t == null || !t.lobby()) p.sendMessage(Lang.msg("alkkagi.not-in"));
                else t.toggleReady(p);
            }
            case "봇", "bot" -> bot(p, args.length > 1 ? Bot.Level.of(args[1]) : null, args.length > 1);
            case "나가기", "leave" -> leave(p);
            case "관전", "구경", "watch" -> watch(p, args.length > 1 ? args[1] : null);
            case "규칙", "도움", "help" -> {
                for (String line : Lang.raw("alkkagi.rules", "seconds", turnSeconds).split("\n")) p.sendMessage(Text.mm(line));
            }
            default -> p.sendMessage(Lang.msg("alkkagi.usage"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("참가", "준비", "봇", "나가기", "관전", "기록", "규칙");
        if (args.length == 2 && args[0].equals("봇")) return List.of("쉬움", "보통", "어려움");
        if (args.length == 2 && args[0].equals("관전")) {
            List<String> out = new ArrayList<>();
            for (Table t : tables) if (t.playing()) for (Table.Seat s : t.seats) if (!s.bot) out.add(s.name);
            return out;
        }
        if (args.length == 2 && args[0].equals("기록")) return Names.complete(sender, args[1]);
        return List.of();
    }

    /** /알까기 참가: a waiting room with one in it, else a free table (announced). */
    public void join(Player p) {
        Table mine = tableOf(p);
        if (mine != null) {
            if (mine.lobby()) lobbyMessage(p, mine);
            else p.sendMessage(Lang.msg("alkkagi.already"));
            return;
        }
        if (watchTable(p) != null) {
            p.sendMessage(Lang.msg("alkkagi.watching-now"));
            return;
        }
        if (!built || module.world() == null) {
            p.sendMessage(Lang.msg("alkkagi.building"));
            return;
        }
        String why = cannotPlay(p);
        if (why != null) {
            p.sendMessage(Lang.msg(why));
            return;
        }
        Table table = null;
        for (Table t : tables) if (t.lobby() && t.seats.size() == 1) {
            table = t;
            break;
        }
        boolean opened = false;
        if (table == null) {
            for (Table t : tables) if (t.free()) {
                table = t;
                break;
            }
            if (table == null) {
                p.sendMessage(Lang.msg("alkkagi.no-free"));
                return;
            }
            table.open();
            opened = true;
        }
        table.join(p);
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.6f, 1.6f);
        if (opened) {
            p.sendMessage(Lang.msg("alkkagi.opened", "seconds", lobbySeconds));
            if (announce) {
                Component line = Lang.msg("alkkagi.announce", "player", Names.mini(p)).append(Component.space())
                        .append(Lang.mm("alkkagi.join-button").clickEvent(ClickEvent.runCommand("/알까기 참가"))
                                .hoverEvent(HoverEvent.showText(Lang.mm("alkkagi.join-hover"))));
                for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p) && tableOf(o) == null && !inGame(o)) o.sendMessage(line);
            }
        } else {
            for (Table.Seat s : table.seats) {
                Player o = s.player();
                if (o != null && !o.equals(p)) {
                    o.sendMessage(Lang.msg("alkkagi.joined-other", "player", Names.mini(p)));
                    o.playSound(o, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.6f, 1.8f);
                }
            }
        }
        lobbyMessage(p, table);
    }

    /** The waiting room's line: who is here, and the buttons ([준비], the bot's three levels when alone, [나가기]). */
    private void lobbyMessage(Player p, Table t) {
        Table.Seat other = null;
        for (Table.Seat s : t.seats) if (!s.id.equals(p.getUniqueId())) other = s;
        p.sendMessage(other == null ? Lang.msg("alkkagi.lobby-alone", "seconds", t.lobbySeconds())
                : Lang.msg("alkkagi.lobby-pair", "player", other.name));
        Component buttons = Component.empty().append(button("alkkagi.button-ready", "/알까기 준비", "alkkagi.button-ready-hover"));
        if (other == null) {
            buttons = buttons.append(Component.space()).append(Lang.mm("alkkagi.button-bot"));
            for (Bot.Level l : Bot.Level.values())
                buttons = buttons.append(Component.space()).append(button("alkkagi.button-level-" + l.id, "/알까기 봇 " + l.label, "alkkagi.button-bot-hover"));
        }
        buttons = buttons.append(Component.space()).append(button("alkkagi.button-leave", "/알까기 나가기", "alkkagi.button-leave-hover"));
        p.sendMessage(buttons);
    }

    private static Component button(String key, String command, String hover) {
        return Lang.mm(key).clickEvent(ClickEvent.runCommand(command)).hoverEvent(HoverEvent.showText(Lang.mm(hover)));
    }

    /** /알까기 봇 [level]: against the bot now (from the waiting room alone, or straight from outside). */
    void bot(Player p, Bot.Level level, boolean named) {
        if (named && level == null) {
            p.sendMessage(Lang.msg("alkkagi.bot-levels"));
            return;
        }
        Table t = tableOf(p);
        if (t == null) {
            join(p);
            t = tableOf(p);
            if (t == null) return;
        }
        if (!t.lobby()) {
            p.sendMessage(Lang.msg("alkkagi.already"));
            return;
        }
        if (t.seats.size() > 1) {
            p.sendMessage(Lang.msg("alkkagi.bot-pair"));
            return;
        }
        t.startBot(level == null ? t.seats.getFirst().level : level);
    }

    /** /알까기 나가기: out of the waiting room, the game (a loss) or watching. */
    public void leave(Player p) {
        Table w = watchTable(p);
        if (w != null) {
            Table.Watcher x = w.watchers.get(p.getUniqueId());
            if (x != null) w.unwatch(x, "alkkagi.watch-left", true);
            return;
        }
        Table t = tableOf(p);
        if (t == null) {
            p.sendMessage(Lang.msg("alkkagi.not-in"));
            return;
        }
        if (t.lobby()) {
            t.leaveLobby(p);
            p.sendMessage(Lang.msg("alkkagi.left-lobby"));
            return;
        }
        Table.Seat s = t.seat(p.getUniqueId());
        if (s != null) t.out(s, "alkkagi.left");
    }

    /** /알까기 관전 [플레이어]: the game that player plays, or the only one there is. */
    void watch(Player p, String name) {
        if (!watchOn) {
            p.sendMessage(Lang.msg("alkkagi.watch-off"));
            return;
        }
        if (tableOf(p) != null || watchTable(p) != null) {
            p.sendMessage(Lang.msg(watchTable(p) != null ? "alkkagi.watching-now" : "alkkagi.already"));
            return;
        }
        Table target = null;
        for (Table t : tables) {
            if (t.state != Table.State.PLAYING) continue;
            if (name == null) {
                target = t;
                break;
            }
            for (Table.Seat s : t.seats) if (!s.bot && s.name.equalsIgnoreCase(name)) target = t;
        }
        if (target == null) {
            p.sendMessage(Lang.msg(name == null ? "alkkagi.watch-none" : "alkkagi.watch-not-playing", "player", name == null ? "" : name));
            return;
        }
        if (target.watchers.size() >= maxWatchers) {
            p.sendMessage(Lang.msg("alkkagi.watch-full"));
            return;
        }
        String why = cannotPlay(p);
        if (why != null) {
            p.sendMessage(Lang.msg(why));
            return;
        }
        target.watch(p);
    }

    /** A player quits: out of their waiting room or game (a loss mid-game), out of watching (put back now). */
    public void quit(Player p) {
        Table w = watchTable(p);
        if (w != null) {
            Table.Watcher x = w.watchers.get(p.getUniqueId());
            if (x != null) w.unwatch(x, null, true);
        }
        Table t = tableOf(p);
        if (t == null) return;
        if (t.lobby()) t.leaveLobby(p);
        else {
            Table.Seat s = t.seat(p.getUniqueId());
            if (s != null) t.out(s, null);
        }
    }

    // ------------------------------------------------------------------------------------------
    // The players' hands, commands and teleports
    // ------------------------------------------------------------------------------------------

    private static String itemOf(ItemStack it) {
        return it == null || !it.hasItemMeta() ? null : it.getItemMeta().getPersistentDataContainer().get(ITEM, PersistentDataType.STRING);
    }

    /** Right click with the table's items (after the world's guard, which refuses using blocks there: the item still may). */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!seated(p)) return;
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
                HudModule.flash(p, Lang.mm("alkkagi.leave-confirm"), 3000);
            }
            return;
        }
        if (!"flick".equals(what)) {
            e.setUseItemInHand(Event.Result.DENY);
            return;
        }
        if (p.isHandRaised()) return;       // the hold goes on (a repeated click while held)
        Table t = tableOf(p);
        e.setUseItemInHand(t != null && t.press(p, p.isSneaking()) ? Event.Result.ALLOW : Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRelease(PlayerStopUsingItemEvent e) {
        if (!"flick".equals(itemOf(e.getItem()))) return;
        Player p = e.getPlayer();
        Table t = tableOf(p);
        if (t == null || !t.playing()) return;
        // the hand moved to another slot: not a flick, the piece is let go
        if (!"flick".equals(itemOf(p.getInventory().getItemInMainHand()))) {
            Table.Seat s = t.seat(p.getUniqueId());
            if (s != null) t.stopAim(s);
            return;
        }
        t.release(p);
    }

    /** The hold never finishes (an hour), but just in case. */
    @EventHandler(ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        if ("flick".equals(itemOf(e.getItem()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (seated(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && seated(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrag(InventoryDragEvent e) {
        if (e.getWhoClicked() instanceof Player p && seated(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!inGame(p) || p.hasPermission("stsv.admin")) return;
        String word = e.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (!ALLOWED.contains(word)) {
            e.setCancelled(true);
            p.sendMessage(Lang.msg("alkkagi.no-command"));
        }
    }

    /** Nobody at a table (or watching one) is taken away but by the game; a step along the walkway is fine. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        if (teleporting.contains(p.getUniqueId()) || !inGame(p) || e.getTo() == null) return;
        boolean away = e.getTo().getWorld() != e.getFrom().getWorld() || e.getTo().distanceSquared(e.getFrom()) > 12 * 12;
        if (away) {
            e.setCancelled(true);
            p.sendMessage(Lang.msg("alkkagi.no-teleport"));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        leaveAsk.remove(e.getPlayer().getUniqueId());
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
            AlkkagiStore.Row r = store.byName(name);
            if (r == null) {
                s.sendMessage(Lang.msg("alkkagi.records-unknown", "player", name));
                return;
            }
            recordLine(s, r);
            return;
        }
        s.sendMessage(Lang.mm("alkkagi.records-head"));
        List<AlkkagiStore.Row> top = store.top(10);
        if (top.isEmpty()) s.sendMessage(Lang.mm("alkkagi.records-none"));
        int k = 0;
        for (AlkkagiStore.Row r : top) s.sendMessage(Lang.mm("alkkagi.records-line", "rank", ++k, "player", Names.mini(r.player()), "wins", r.wins(),
                "losses", r.losses(), "best", r.bestStreak()));
        if (s instanceof Player p) {
            AlkkagiStore.Row mine = store.get(p.getUniqueId());
            if (mine != null) recordLine(s, mine);
        }
    }

    private void recordLine(CommandSender s, AlkkagiStore.Row r) {
        int rank = store.rank(r.player());
        s.sendMessage(Lang.mm("alkkagi.records-mine", "player", Names.mini(r.player()), "wins", r.wins(), "losses", r.losses(), "draws", r.draws(),
                "streak", r.streak(), "best", r.bestStreak(), "rank", rank == 0 ? "-" : String.valueOf(rank), "bot_wins", r.botWins(),
                "bot_games", r.botGames()));
    }

    /** For the hub: {alkkagi_status} (who waits, how many games), {alkkagi_mine} (my wins and losses). */
    public Map<String, String> hubValues(Player p) {
        Map<String, String> m = new HashMap<>();
        int waiting = 0, games = 0;
        for (Table t : tables) {
            if (t.lobby()) waiting += t.seats.size();
            else if (t.playing()) games++;
        }
        m.put("alkkagi_status", waiting + games == 0 ? Lang.raw("alkkagi.hub-quiet") : Lang.raw("alkkagi.hub-busy", "waiting", waiting, "games", games));
        AlkkagiStore.Row r = store.get(p.getUniqueId());
        m.put("alkkagi_mine", r == null ? Lang.raw("alkkagi.hub-mine-none") : Lang.raw("alkkagi.hub-mine", "wins", r.wins(), "losses", r.losses(),
                "best", r.bestStreak()));
        return m;
    }

    // ------------------------------------------------------------------------------------------
    // Admin: /관리자 알까기
    // ------------------------------------------------------------------------------------------

    void admin(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "목록" : a[0];
        World w = module.world();
        switch (sub) {
            case "목록" -> {
                s.sendMessage(Text.mm("<gray>장기알까기: 판 <white>" + tables.size() + "</white> · " + (builder != null ? "짓는 중" : built ? "지어 둠" : "안 지음")));
                for (Table t : tables) {
                    StringBuilder who = new StringBuilder();
                    for (Table.Seat x : t.seats) who.append(x.label()).append(x.side == null ? "" : "(" + x.side.label + ")").append(' ');
                    s.sendMessage(Text.mm("<gray> " + (t.index + 1) + "번 <white>" + t.state.name() + "</white> " + Text.plain(who.toString().trim())
                            + (t.watchers.isEmpty() ? "" : " · 관전 " + t.watchers.size())));
                }
            }
            case "건설" -> {
                if (w == null) {
                    s.sendMessage(Lang.msg("alkkagi.admin-no-world"));
                    return;
                }
                build(w, s);
                s.sendMessage(Lang.msg("alkkagi.admin-build", "count", tables.size()));
            }
            case "중지" -> {
                int n = 0;
                for (Table t : tables) {
                    if (t.free()) continue;
                    if (a.length >= 2 && !a[1].equals("전체") && !a[1].equals(String.valueOf(t.index + 1))) continue;
                    t.close(false);
                    n++;
                }
                s.sendMessage(Lang.msg("alkkagi.admin-stopped", "count", n));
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
                if (i < 0 || i >= tables.size()) {
                    s.sendMessage(Text.mm("<gray>/관리자 알까기 이동 <1-" + tables.size() + ">"));
                    return;
                }
                BoardLayout l = tables.get(i).layout;
                BoardLayout.Spot sp = l.start(Piece.Side.CHO);
                teleport(p, new Location(w, l.worldX(sp.x()), l.baseY() + sp.y(), l.worldZ(sp.z()), sp.yaw(), sp.pitch()));
            }
            case "기록초기화" -> {
                if (a.length < 2) {
                    s.sendMessage(Text.mm("<gray>/관리자 알까기 기록초기화 <플레이어|전체> 확인"));
                    return;
                }
                UUID who = null;
                if (!a[1].equals("전체")) {
                    AlkkagiStore.Row r = store.byName(a[1]);
                    if (r == null) {
                        s.sendMessage(Lang.msg("alkkagi.records-unknown", "player", a[1]));
                        return;
                    }
                    who = r.player();
                }
                if (!a[a.length - 1].equals("확인")) {
                    s.sendMessage(Text.mm("<yellow>정말 지우려면 끝에 '확인' 을 붙여 다시: /관리자 알까기 기록초기화 " + a[1] + " 확인"));
                    return;
                }
                store.reset(who).thenAccept(n -> Bukkit.getScheduler().runTask(plugin, () -> s.sendMessage(Lang.msg("alkkagi.admin-reset", "count", n))));
            }
            default -> s.sendMessage(Text.mm("<gray>/관리자 알까기 목록 | 건설 | 중지 [판|전체] | 이동 [판] | 기록초기화 <플레이어|전체> 확인"));
        }
    }

    List<String> adminComplete(String[] a) {
        if (a.length == 1) return List.of("목록", "건설", "중지", "이동", "기록초기화");
        if (a.length == 2 && (a[0].equals("중지") || a[0].equals("이동"))) {
            List<String> out = new ArrayList<>();
            for (Table t : tables) out.add(String.valueOf(t.index + 1));
            if (a[0].equals("중지")) out.add("전체");
            return out;
        }
        if (a.length == 2 && a[0].equals("기록초기화")) return List.of("전체");
        return List.of();
    }

    void report(CommandSender s) {
        int playing = 0, waiting = 0, watching = 0;
        for (Table t : tables) {
            if (t.playing()) playing++;
            if (t.lobby()) waiting += t.seats.size();
            watching += t.watchers.size();
        }
        s.sendMessage(Text.mm("<gray>장기알까기: 판 <white>" + tables.size() + "</white> · 게임 <white>" + playing + "</white> · 대기 <white>" + waiting
                + "</white> · 관전 <white>" + watching + "</white>"));
    }
}
