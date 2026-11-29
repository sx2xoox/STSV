package dev.stsv.core.minigame.parkour;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.content.ContentPack;
import dev.stsv.core.content.CustomItem;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.minigame.MinigameModule;
import dev.stsv.core.minigame.ReturnPoint;
import dev.stsv.core.minigame.circuit.Circuit;
import dev.stsv.core.minigame.circuit.Ghost;
import dev.stsv.core.minigame.circuit.GhostStore;
import dev.stsv.core.nickname.Names;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import io.papermc.paper.entity.TeleportFlag;
import io.papermc.paper.math.Position;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 점프맵: run a course from its start pad to its finish (/점프맵, the 미니게임 picker's 점프맵 page), alone or several
 * together (같이 출발: a waiting room, then everyone off at once). Three courses built by code (쉬움 한옥 지붕, 보통 공사장
 * 비계, 어려움 하늘 정원: {@link CourseHanok}, {@link CourseScaffold}, {@link CourseSky}), 오늘의 코스 built anew every
 * day ({@link DailyCourse}), and the courses admins built by hand and registered ({@link CourseFile}, {@link Editor}).
 *
 * <h2>A run</h2> The runner's state is written onto them first ({@link ReturnPoint}); they get the four hotbar items
 * (back to the checkpoint, start over, the ghost, leave) and nothing else. While running nothing else gets through:
 * other commands, flying, gliding, ender pearls, mounting, potions; nobody can teleport them but the game. Every runner's
 * gadgets are their own ({@link Run}, {@link GadgetState}): what the world holds at a gadget's blocks is an invisible
 * light block; each client is sent the blocks as they are for that runner. Finishing, leaving, quitting, dying or a
 * stop puts them back as they were.
 *
 * <h2>Records</h2> {@link ParkourStore}: best times (with falls and splits), runs, finishes. A course record and the
 * first finish of a course are announced to the server; finishing 어려움 and holding a course record give titles.
 */
public final class Parkour implements Listener {

    /** Bump when the courses are drawn differently: every built course is built again on the next start. */
    static final int LAYOUT_VERSION = 2;
    static final String LIGHT = "minecraft:light[level=0,waterlogged=false]";
    public static final NamespacedKey ITEM = new NamespacedKey("stsv", "parkour_item");
    public static final NamespacedKey GHOST_CHOICE = new NamespacedKey("stsv", "parkour_ghost");
    public static final NamespacedKey PROP = new NamespacedKey("stsv", "parkour_prop");
    static final String HUB_PAGE = "stsv:hub_parkour";
    /** The admin command's owner (its own: its report sits beside the circuit's). */
    static final String ADMIN_OWNER = "STSV 점프맵";
    static final String TITLE_HARD = "parkour_sky", TITLE_RECORD = "parkour_record";
    private static final Set<String> RUNNER_COMMANDS = Set.of("점프맵", "parkour", "파쿠르", "점프", "stsv:점프맵", "msg", "tell", "w", "r", "귓", "귓속말", "답장");

    private final STSVPlugin plugin;
    private final MinigameModule module;
    private final ParkourStore store;
    private final GhostStore ghosts;
    private final Map<String, Course> courses = new LinkedHashMap<>();
    private final Map<String, String> hashes = new HashMap<>();
    private final Map<UUID, Run> runs = new LinkedHashMap<>();
    private final Map<UUID, UUID> watching = new HashMap<>();
    private final Map<String, Group> groups = new LinkedHashMap<>();
    private final Map<String, Integer> building = new LinkedHashMap<>();
    private final Deque<String> buildQueue = new ArrayDeque<>();
    private final Set<UUID> teleporting = new HashSet<>();
    private final Map<String, BlockData> parsed = new HashMap<>();
    private final Map<String, ItemDisplay[]> flags = new HashMap<>();
    private final Map<UUID, Long> stopAsk = new HashMap<>();
    private final List<String> problems = new ArrayList<>();
    private final Set<String> builtNow = new HashSet<>();
    private final Editor editor;
    private Construction builder;
    private LocalDate dailyDay;
    private long now;
    private int blocksPerTick, lobbySeconds, maxGroup, maxMinutes, ghostStep, maxGhosts, maxWatchers;
    private double viewDistance;
    private boolean announce, ghostsOn, dailyOn, watchOn;

    public Parkour(STSVPlugin plugin, MinigameModule module) {
        this.plugin = plugin;
        this.module = module;
        this.store = new ParkourStore(plugin.db());
        this.ghosts = new GhostStore(plugin.db(), "stsv_parkour_ghosts", "parkour_ghosts");
        this.editor = new Editor(this);
    }

    // ------------------------------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------------------------------

    private org.bukkit.scheduler.BukkitTask task;

    /** Reads the records and courses, listens, ticks; /관리자 점프맵 and the hub's values. */
    public void enable() {
        store.init();
        ghosts.init();
        load();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(editor, plugin);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        plugin.admin().add(ADMIN_OWNER, "점프맵", "목록 | 건설 [코스|전체] | 철거 <코스> | 이동 <코스> | 오늘 | 기록초기화 <코스|전체> [플레이어] 확인 | "
                + "등록 <id> [이름] | 편집 <코스> | 도구 <도구> | 저장 | 취소 | 삭제 <코스> 확인", "점프맵 코스 · 건설 · 등록 · 기록 관리", (s, a) -> admin(s, a),
                (s, a) -> adminComplete(a));
        plugin.admin().report(ADMIN_OWNER, (s, a) -> report(s));
        if (plugin.hub() != null) plugin.hub().provide("parkour", this::hubValues);
    }

    public void load() {
        var c = plugin.getConfig();
        blocksPerTick = Math.clamp(c.getInt("minigames.build-blocks-per-tick"), 500, 50_000);
        lobbySeconds = Math.clamp(c.getInt("minigames.parkour.lobby-seconds"), 5, 120);
        maxGroup = Math.clamp(c.getInt("minigames.parkour.max-group"), 2, 16);
        maxMinutes = Math.clamp(c.getInt("minigames.parkour.max-group-minutes"), 3, 60);
        announce = c.getBoolean("minigames.parkour.announce");
        ghostsOn = c.getBoolean("minigames.parkour.ghost.enabled");
        ghostStep = Math.clamp(c.getInt("minigames.parkour.ghost.record-every-ticks"), 1, 4);
        maxGhosts = Math.clamp(c.getInt("minigames.parkour.ghost.max-stored-per-course"), 1, 10_000);
        dailyOn = c.getBoolean("minigames.parkour.daily.enabled");
        watchOn = c.getBoolean("minigames.parkour.spectate.enabled");
        maxWatchers = Math.clamp(c.getInt("minigames.parkour.spectate.max-per-runner"), 0, 64);
        viewDistance = Math.clamp(c.getDouble("minigames.parkour.gadget-view-distance"), 24, 160);
        problems.clear();
        Map<String, Course> read = new LinkedHashMap<>();
        Map<String, String> sums = new HashMap<>();
        for (Course k : List.of(CourseHanok.build(), CourseScaffold.build(), CourseSky.build())) {
            read.put(k.id(), k);
            sums.put(k.id(), LAYOUT_VERSION + ":" + k.blocks().hash());
        }
        if (dailyOn) {
            LocalDate day = DailyCourse.dayOf(Instant.now());
            Course d = courses.containsKey(DailyCourse.id(day)) ? courses.get(DailyCourse.id(day)) : DailyCourse.build(day);
            read.put(d.id(), d);
            sums.put(d.id(), LAYOUT_VERSION + ":" + d.blocks().hash());
            dailyDay = day;
        }
        for (ContentPack pack : plugin.content().packs()) {
            Path dir = pack.dir().resolve("parkour");
            if (!Files.isDirectory(dir)) continue;
            try (var files = Files.list(dir)) {
                for (Path f : files.filter(p -> p.toString().endsWith(".yml")).sorted().toList()) {
                    String id = f.getFileName().toString().replace(".yml", "");
                    try {
                        if (read.containsKey(id) || id.startsWith(DailyCourse.PREFIX)) throw new IllegalArgumentException("이 이름은 쓸 수 없음");
                        read.put(id, CourseFile.read(id, YamlConfiguration.loadConfiguration(f.toFile())));
                    } catch (RuntimeException e) {
                        problems.add(pack.id() + "/parkour/" + id + ".yml: " + e.getMessage());
                    }
                }
            } catch (IOException e) {
                problems.add(pack.id() + "/parkour: " + e.getMessage());
            }
        }
        problems.forEach(p -> plugin.getLogger().warning("[점프맵] " + p));
        courses.clear();
        courses.putAll(read);
        hashes.clear();
        hashes.putAll(sums);
        plugin.getLogger().info("[점프맵] 코스 " + courses.size() + "개");
    }

    public void disable() {
        if (task != null) task.cancel();
        if (plugin.hub() != null) plugin.hub().unprovide("parkour");
        plugin.admin().removeAll(ADMIN_OWNER);
        org.bukkit.event.HandlerList.unregisterAll(this);
        org.bukkit.event.HandlerList.unregisterAll(editor);
        for (Group g : List.copyOf(groups.values())) g.close(false);
        groups.clear();
        for (Run r : List.copyOf(runs.values())) end(r, "parkour.stopped");
        for (UUID w : List.copyOf(watching.keySet())) {
            Player p = Bukkit.getPlayer(w);
            if (p != null) unwatch(p, null);
        }
        editor.closeAll();
        if (builder != null) builder.cancel();
        builder = null;
        buildQueue.clear();
        building.clear();
        World w = module.world();
        if (w != null) removeProps(w, null);
    }

    // ------------------------------------------------------------------------------------------
    // Building
    // ------------------------------------------------------------------------------------------

    private File builtPath() {
        return new File(plugin.getDataFolder(), "data/parkour_built.yml");
    }

    /** the built file's hash per slot, kept in memory (read with the file) */
    private final Map<String, String> builtHash = new HashMap<>();

    private YamlConfiguration builtFile() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(builtPath());
        builtHash.clear();
        for (String id : y.getKeys(false)) if (y.contains(id + ".hash")) {
            builtNow.add(id);
            builtHash.put(id, y.getString(id + ".hash"));
        }
        return y;
    }

    private void saveBuilt(YamlConfiguration y) {
        builtHash.clear();
        for (String id : y.getKeys(false)) if (y.contains(id + ".hash")) builtHash.put(id, y.getString(id + ".hash"));
        try {
            builtPath().getParentFile().mkdirs();
            y.save(builtPath());
        } catch (IOException e) {
            plugin.getLogger().warning("[점프맵] 건설 기록 저장 실패: " + e.getMessage());
        }
    }

    /** Builds the code-built courses never built here, or changed since (one at a time, in the background). */
    public void buildChanged(World world) {
        YamlConfiguration built = builtFile();
        for (Course c : courses.values()) {
            if (!hashes.containsKey(c.id())) {
                decorate(world, c);
                continue;
            }
            if (!hashes.get(c.id()).equals(built.getString(c.id() + ".hash"))) queueBuild(c.id(), world);
            else decorate(world, c);
        }
    }

    void queueBuild(String id, World world) {
        if (!hashes.containsKey(id) || buildQueue.contains(id) || building.containsKey(id)) return;
        buildQueue.add(id);
        building.put(id, 0);
        nextBuild(world);
    }

    private static Construction.Area area(YamlConfiguration y, String path) {
        if (!y.contains(path + ".min-x")) return null;
        return new Construction.Area(y.getInt(path + ".min-x"), y.getInt(path + ".max-x"), y.getInt(path + ".min-y"), y.getInt(path + ".max-y"),
                y.getInt(path + ".min-z"), y.getInt(path + ".max-z"));
    }

    /** The built file's key for a course: the day's course is built in one slot whatever its day. */
    private static String slot(String id) {
        return id.startsWith(DailyCourse.PREFIX) ? "daily" : id;
    }

    private void nextBuild(World world) {
        if (builder != null && builder.running()) return;
        String id = buildQueue.poll();
        if (id == null) {
            builder = null;
            return;
        }
        Course c = courses.get(id);
        if (c == null) {
            building.remove(id);
            nextBuild(world);
            return;
        }
        // whoever runs there leaves first
        for (Run r : List.copyOf(runs.values())) if (r.course.id().equals(id)) end(r, "parkour.rebuilding");
        YamlConfiguration built = builtFile();
        String key = slot(id);
        Construction.Area old = area(built, key + ".area");
        Construction.Area area = Construction.areaOf(c.blocks(), c.ox(), c.oz());
        // a course that changed: its old times are no longer comparable, its records and ghosts go
        String was = built.getString(key + ".hash");
        if (was != null && !was.equals(hashes.get(id)) && !c.daily()) {
            store.reset(id, null);
            ghosts.reset(id, null);
            plugin.getLogger().info("[점프맵] '" + c.name() + "' 코스가 바뀌어 기록과 고스트를 지웠습니다");
        }
        removeProps(world, c);
        plugin.getLogger().info("[점프맵] '" + c.name() + "' 짓는 중 (" + c.blocks().size() + "블록)");
        long started = System.currentTimeMillis();
        builder = new Construction(plugin, world, id, c.blocks(), c.ox(), c.oz(), area, old, new File(plugin.getDataFolder(), "data/parkour/" + key + ".undo"),
                blocksPerTick, pct -> building.put(id, pct), () -> {
            building.remove(id);
            YamlConfiguration b = builtFile();
            b.set(key + ".hash", hashes.get(id));
            b.set(key + ".course", id);
            b.set(key + ".area.min-x", area.minX());
            b.set(key + ".area.max-x", area.maxX());
            b.set(key + ".area.min-y", area.minY());
            b.set(key + ".area.max-y", area.maxY());
            b.set(key + ".area.min-z", area.minZ());
            b.set(key + ".area.max-z", area.maxZ());
            b.set(key + ".built", System.currentTimeMillis());
            saveBuilt(b);
            builtNow.add(key);
            decorate(world, c);
            plugin.getLogger().info("[점프맵] '" + c.name() + "' 완성 (" + (System.currentTimeMillis() - started) / 1000 + "초)");
            for (Player p : Bukkit.getOnlinePlayers()) if (p.hasPermission("stsv.admin")) p.sendMessage(Lang.msg("parkour.built", "course", c.name()));
            builder = null;
            nextBuild(world);
        });
        builder.start();
    }

    /** Takes a built course down (its area cleared, what stood there before put back). */
    private void demolish(String id, World world, CommandSender s) {
        Course c = courses.get(id);
        if (c == null || !hashes.containsKey(id)) {
            s.sendMessage(Lang.msg("parkour.no-course", "course", id));
            return;
        }
        if (builder != null && builder.running()) {
            s.sendMessage(Lang.msg("parkour.busy-building"));
            return;
        }
        for (Run r : List.copyOf(runs.values())) if (r.course.id().equals(id)) end(r, "parkour.rebuilding");
        YamlConfiguration built = builtFile();
        String key = slot(id);
        Construction.Area area = area(built, key + ".area");
        if (area == null) {
            s.sendMessage(Lang.msg("parkour.not-built", "course", c.name()));
            return;
        }
        removeProps(world, c);
        building.put(id, 0);
        builder = new Construction(plugin, world, id, null, c.ox(), c.oz(), area, null, new File(plugin.getDataFolder(), "data/parkour/" + key + ".undo"),
                blocksPerTick, pct -> building.put(id, pct), () -> {
            building.remove(id);
            YamlConfiguration b = builtFile();
            b.set(key, null);
            saveBuilt(b);
            builtNow.remove(key);
            builder = null;
            s.sendMessage(Lang.msg("parkour.demolished", "course", c.name()));
            nextBuild(world);
        });
        builder.start();
    }

    /** Can the course be run now (built and not being built; a hand-built course always)? */
    public boolean ready(String id) {
        Course c = courses.get(id);
        if (c == null || building.containsKey(id)) return false;
        if (!hashes.containsKey(id)) return true;
        return hashes.get(id).equals(builtHash.get(slot(id)));
    }

    // ------------------------------------------------------------------------------------------
    // Props and signs (non-persistent: drawn again whenever their chunk loads)
    // ------------------------------------------------------------------------------------------

    /** A prop: a model as an item display (the vanilla item when the model is not there), seen by everyone or no one. */
    ItemDisplay spawnProp(Location at, String model, String fallback, boolean visible) {
        ItemStack it = plugin.content().item("stsv:" + model).map(i -> i.create(1)).orElse(null);
        if (it == null) {
            Material m = Material.matchMaterial(fallback);
            it = new ItemStack(m == null ? Material.STONE : m);
        }
        ItemStack item = it;
        return at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setVisibleByDefault(visible);
            d.setItemStack(item);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(2f);
            d.setRotation(at.getYaw(), 0);
            d.getPersistentDataContainer().set(PROP, PersistentDataType.STRING, "run");
        });
    }

    private boolean loaded(World w, double x, double z) {
        return w.isChunkLoaded(Math.floorDiv((int) Math.floor(x), 16), Math.floorDiv((int) Math.floor(z), 16));
    }

    /** The course's signs, flags, finish arch, start pad and gadget marks, where their chunks are loaded. */
    void decorate(World w, Course c) {
        removeProps(w, c);
        String tag = c.id();
        ItemDisplay[] fl = new ItemDisplay[c.checkpoints().size()];
        for (int i = 0; i < c.checkpoints().size(); i++) {
            Spot s = c.checkpoints().get(i).spot();
            Location at = new Location(w, s.x() + c.ox(), s.y(), s.z() + c.oz(), s.yaw() + 90, 0);
            if (!loaded(w, at.getX(), at.getZ())) continue;
            fl[i] = prop(w, at, "parkour_checkpoint", "light_blue_banner", tag);
            label(w, at.clone().add(0, 3.3, 0), Lang.raw("parkour.flag-label", "n", i + 1), tag, 0.9f, true);
        }
        flags.put(tag, fl);
        Spot f = c.finishSpot();
        Location fin = new Location(w, f.x() + c.ox(), f.y(), f.z() + c.oz(), f.yaw(), 0);
        if (loaded(w, fin.getX(), fin.getZ())) prop(w, fin, "parkour_finish", "gold_block", tag);
        Spot s = c.start();
        Location st = new Location(w, s.x() + c.ox(), s.y() + 0.02, s.z() + c.oz(), s.yaw(), 0);
        if (loaded(w, st.getX(), st.getZ())) prop(w, st, "parkour_start", "light_weighted_pressure_plate", tag);
        for (Gadget g : c.gadgets()) {
            switch (g) {
                case Gadget.Launch l -> {
                    float yaw = (float) Math.toDegrees(Math.atan2(-l.vx(), l.vz()));
                    Location at = new Location(w, l.trigger().cx() + c.ox(), l.trigger().y1() + 0.01, l.trigger().cz() + c.oz(), yaw, 0);
                    if (loaded(w, at.getX(), at.getZ())) prop(w, at, "parkour_pad_jump", "slime_block", tag);
                }
                case Gadget.Portal p -> {
                    Location at = new Location(w, p.trigger().cx() + c.ox(), p.trigger().y1(), p.trigger().cz() + c.oz(), 0, 0);
                    if (loaded(w, at.getX(), at.getZ())) prop(w, at, "parkour_portal", "ender_eye", tag);
                }
                case Gadget.LowGravity z -> {
                    Location at = new Location(w, z.zone().cx() + c.ox(), z.zone().y1() + 3, z.zone().cz() + c.oz(), 0, 0);
                    if (loaded(w, at.getX(), at.getZ())) prop(w, at, "parkour_lowgrav", "phantom_membrane", tag);
                }
                default -> {
                }
            }
        }
        for (Course.Label l : c.labels()) {
            Location at = new Location(w, l.x() + c.ox(), l.y(), l.z() + c.oz(), l.yaw(), 0);
            if (loaded(w, at.getX(), at.getZ())) label(w, at, l.text(), tag, l.scale(), false);
        }
    }

    private ItemDisplay prop(World w, Location at, String model, String fallback, String tag) {
        ItemDisplay d = spawnProp(at, model, fallback, true);
        d.getPersistentDataContainer().set(PROP, PersistentDataType.STRING, tag);
        return d;
    }

    private void label(World w, Location at, String text, String tag, float scale, boolean billboard) {
        w.spawn(at, TextDisplay.class, t -> {
            t.setPersistent(false);
            t.text(Text.mm(text));
            t.setBillboard(billboard ? Display.Billboard.CENTER : Display.Billboard.FIXED);
            t.setRotation(at.getYaw(), 0);
            t.setShadowed(true);
            t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            t.setBrightness(new Display.Brightness(15, 15));
            t.setViewRange(billboard ? 1f : 4f);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale), new AxisAngle4f()));
            t.getPersistentDataContainer().set(PROP, PersistentDataType.STRING, tag);
        });
    }

    /** Takes a course's props away (null: every course's, and every runner's own). */
    private void removeProps(World w, Course c) {
        for (Entity e : w.getEntitiesByClasses(ItemDisplay.class, TextDisplay.class)) {
            String tag = e.getPersistentDataContainer().get(PROP, PersistentDataType.STRING);
            if (tag != null && (c == null || tag.equals(c.id()))) e.remove();
        }
        if (c == null) flags.clear();
        else flags.remove(c.id());
    }

    /** The global flag of checkpoint i (to hide from a runner who claimed it), or null. */
    ItemDisplay flag(Course c, int i) {
        ItemDisplay[] fl = flags.get(c.id());
        return fl == null || i >= fl.length || fl[i] == null || !fl[i].isValid() ? null : fl[i];
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunk(ChunkLoadEvent e) {
        World w = module.world();
        if (w == null || !e.getWorld().equals(w)) return;
        Chunk ch = e.getChunk();
        for (Course c : courses.values()) {
            if (building.containsKey(c.id()) || hashes.containsKey(c.id()) && !ready(c.id())) continue;
            boolean mine = false;
            List<double[]> spots = new ArrayList<>();
            for (Course.Checkpoint k : c.checkpoints()) spots.add(new double[]{k.spot().x(), k.spot().z()});
            spots.add(new double[]{c.start().x(), c.start().z()});
            spots.add(new double[]{c.finishSpot().x(), c.finishSpot().z()});
            for (Course.Label l : c.labels()) spots.add(new double[]{l.x(), l.z()});
            for (double[] s : spots)
                if (Math.floorDiv((int) Math.floor(s[0]) + c.ox(), 16) == ch.getX() && Math.floorDiv((int) Math.floor(s[1]) + c.oz(), 16) == ch.getZ()) mine = true;
            if (mine) Bukkit.getScheduler().runTask(plugin, () -> decorate(w, c));
        }
    }

    // ------------------------------------------------------------------------------------------
    // The tick
    // ------------------------------------------------------------------------------------------

    public void tick() {
        now++;
        for (Run r : List.copyOf(runs.values())) {
            try {
                r.tick(now);
            } catch (RuntimeException e) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "[점프맵] 오류 (" + r.course.id() + ", " + r.name + "): 내보냄", e);
                end(r, "parkour.stopped");
            }
        }
        for (Group g : List.copyOf(groups.values())) g.tick(now);
        editor.tick(now);
        if (now % 2 == 0) defaultView();
        if (now % 200 == 0) dailyCheck();
        if (now % 20 == 0) for (Map.Entry<UUID, UUID> e : List.copyOf(watching.entrySet())) {
            Player w = Bukkit.getPlayer(e.getKey());
            Run r = runs.get(e.getValue());
            if (w == null) watching.remove(e.getKey());
            else if (r == null) unwatch(w, "parkour.watch-ended");
            else if (w.getSpectatorTarget() == null && r.player() != null) {
                teleporting.add(w.getUniqueId());
                try {
                    w.setSpectatorTarget(r.player());
                } finally {
                    teleporting.remove(w.getUniqueId());
                }
            }
        }
    }

    public long now() {
        return now;
    }

    /**
     * Players in the minigame world who do not run see every course's gadgets as they stand by default (vanishing
     * blocks there, gates shut, moving platforms where the server's clock has them): every two seconds in full, the
     * moving platforms as they move.
     */
    private void defaultView() {
        World w = module.world();
        if (w == null) return;
        boolean full = now % 40 == 0;
        for (Player p : w.getPlayers()) {
            if (runs.containsKey(p.getUniqueId()) || watching.containsKey(p.getUniqueId())) continue;
            Location l = p.getLocation();
            Map<Position, BlockData> changes = new HashMap<>();
            for (Course c : courses.values()) {
                for (Gadget g : c.gadgets()) {
                    if (g.cells().isEmpty()) continue;
                    boolean mover = g instanceof Gadget.Mover;
                    if (!full && !(mover && !((Gadget.Mover) g).at(now).equals(((Gadget.Mover) g).at(now - 2)))) continue;
                    for (Cell k : g.cells()) {
                        double dx = k.x() + c.ox() - l.getX(), dz = k.z() + c.oz() - l.getZ();
                        if (dx * dx + dz * dz > viewDistance * viewDistance) continue;
                        changes.put(Position.block(k.x() + c.ox(), k.y(), k.z() + c.oz()), defaultBlock(c, k));
                    }
                }
            }
            if (!changes.isEmpty()) p.sendMultiBlockChange(changes);
        }
    }

    /** What anyone not running sees at a gadget's cell now. */
    BlockData defaultBlock(Course c, Cell k) {
        for (Gadget g : c.gadgets()) {
            if (!g.cells().contains(k)) continue;
            String b = switch (g) {
                case Gadget.Vanish v -> v.block();
                case Gadget.Gate t -> t.block();
                case Gadget.Mover m -> m.blocksAt(m.at(now)).contains(k) ? m.block() : null;
                default -> null;
            };
            return data(b == null ? LIGHT : b);
        }
        return data(LIGHT);
    }

    BlockData data(String s) {
        return parsed.computeIfAbsent(s, k -> {
            try {
                return Bukkit.createBlockData(k.contains(":") ? k : "minecraft:" + k);
            } catch (IllegalArgumentException e) {
                return Bukkit.createBlockData(Material.WHITE_WOOL);
            }
        });
    }

    /** A new day: the day's course is built anew (whoever runs the old one is told and put back). */
    private void dailyCheck() {
        if (!dailyOn) return;
        LocalDate day = DailyCourse.dayOf(Instant.now());
        if (day.equals(dailyDay)) return;
        String old = dailyDay == null ? null : DailyCourse.id(dailyDay);
        for (Group g : List.copyOf(groups.values())) if (g.course.daily()) g.close(false);
        for (Run r : List.copyOf(runs.values())) if (r.course.daily()) end(r, "parkour.daily-changed");
        if (old != null) {
            courses.remove(old);
            hashes.remove(old);
        }
        Course d = DailyCourse.build(day);
        courses.put(d.id(), d);
        hashes.put(d.id(), LAYOUT_VERSION + ":" + d.blocks().hash());
        dailyDay = day;
        World w = module.world();
        if (w != null) queueBuild(d.id(), w);
        plugin.getLogger().info("[점프맵] 오늘의 코스: " + d.subtitle());
    }

    // ------------------------------------------------------------------------------------------
    // Joining and leaving
    // ------------------------------------------------------------------------------------------

    public boolean running(Player p) {
        return runs.containsKey(p.getUniqueId());
    }

    public boolean watching(Player p) {
        return watching.containsKey(p.getUniqueId());
    }

    /** Running, watching or waiting with a group: commands held back while running or watching. */
    public boolean inGame(Player p) {
        return running(p) || watching(p);
    }

    public boolean ownTeleport(Player p) {
        return teleporting.contains(p.getUniqueId());
    }

    /** Why a player cannot start now (a message key), or null. */
    String cannotStart(Player p) {
        if (!p.isOnline() || p.isDead() || p.getGameMode() == GameMode.SPECTATOR) return "parkour.not-now";
        if (ReturnPoint.has(p)) return "parkour.not-now";
        if (module.circuit() != null && module.circuit().inGame(p)) return "parkour.not-now";
        if (plugin.cosmetics() != null && plugin.cosmetics().inWardrobe(p)) return "parkour.not-now";
        if (plugin.emotes() != null && plugin.emotes().emoting(p)) return "parkour.not-now";
        return null;
    }

    /** A course by its id, a short name (쉬움, 보통, 어려움, 오늘) or its shown name. */
    Course find(String arg) {
        if (arg == null) return null;
        String a = arg.trim();
        String id = switch (a) {
            case "쉬움", "한옥", "easy" -> CourseHanok.ID;
            case "보통", "공사장", "normal" -> CourseScaffold.ID;
            case "어려움", "하늘", "hard" -> CourseSky.ID;
            case "오늘", "오늘의코스", "daily", "today" -> dailyDay == null ? null : DailyCourse.id(dailyDay);
            default -> a;
        };
        if (id != null && courses.containsKey(id)) return courses.get(id);
        for (Course c : courses.values()) if (c.name().replace(" ", "").equals(a.replace(" ", ""))) return c;
        return null;
    }

    /** Alone: straight onto the course's start. */
    void solo(Player p, String arg) {
        if (running(p)) {
            p.sendMessage(Lang.msg("parkour.already"));
            return;
        }
        Group g = groupOf(p);
        if (g != null) {
            p.sendMessage(Lang.msg("parkour.in-group"));
            return;
        }
        Course c = find(arg);
        if (c == null) {
            p.sendMessage(Lang.msg("parkour.no-course", "course", arg == null ? "-" : arg));
            return;
        }
        if (!ready(c.id())) {
            p.sendMessage(Lang.msg(building.containsKey(c.id()) ? "parkour.building" : "parkour.unbuilt", "course", c.name()));
            return;
        }
        String why = cannotStart(p);
        if (why != null) {
            p.sendMessage(Lang.msg(why));
            return;
        }
        Run r = startRun(p, c, null);
        if (r != null) p.sendMessage(Lang.msg("parkour.joined", "course", c.name(), "count", c.checkpoints().size()));
    }

    /** The player's state written down, their things put away, onto the start: a run. Null when the trip failed. */
    Run startRun(Player p, Course c, Group group) {
        World w = module.world();
        if (w == null) return null;
        p.closeInventory();
        if (p.isInsideVehicle()) p.leaveVehicle();
        ReturnPoint.save(p);
        p.getInventory().clear();
        p.setGameMode(GameMode.ADVENTURE);
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
        var max = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        p.setHealth(max == null ? 20 : max.getValue());
        p.setFoodLevel(20);
        p.setSaturation(20);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setAllowFlight(false);
        p.setFlying(false);
        p.setPlayerTime(c.time(), false);
        p.setPlayerWeather(WeatherType.CLEAR);
        Run r = new Run(this, p, c, w, ghostChoice(p));
        r.group = group;
        runs.put(p.getUniqueId(), r);
        giveItems(p, r);
        if (!teleport(p, r.world(c.start()), true)) {
            runs.remove(p.getUniqueId());
            putBack(p);
            p.sendMessage(Lang.msg("parkour.not-now"));
            return null;
        }
        r.send(p, now, true);
        r.hud(p, now);
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.6f, 1.2f);
        return r;
    }

    /** /점프맵 나가기: out of the run, the watching or the waiting room. */
    void leave(Player p) {
        if (watching(p)) {
            unwatch(p, "parkour.watch-left");
            return;
        }
        Run r = runs.get(p.getUniqueId());
        if (r != null) {
            end(r, "parkour.left");
            return;
        }
        Group g = groupOf(p);
        if (g != null && g.lobby()) {
            g.leave(p.getUniqueId());
            p.sendMessage(Lang.msg("parkour.left-lobby"));
            return;
        }
        p.sendMessage(Lang.msg("parkour.not-in"));
    }

    /** A run ends (why: a message key for them, or null): the runner is put back as they were, their watchers too. */
    void end(Run r, String why) {
        if (runs.remove(r.id) == null) return;
        r.close();
        if (r.state.phase() == RunState.Phase.RUNNING && r.state.deaths() > 0)
            store.gaveUp(r.course.id(), r.id, r.name, r.state.deaths(), System.currentTimeMillis());
        for (UUID w : List.copyOf(r.watchers)) {
            Player wp = Bukkit.getPlayer(w);
            if (wp != null) unwatch(wp, "parkour.watch-ended");
        }
        if (r.group != null) r.group.ended(r);
        Player p = r.player();
        if (p != null) {
            putBack(p);
            if (why != null) p.sendMessage(Lang.msg(why));
        }
    }

    public void quit(Player p) {
        stopAsk.remove(p.getUniqueId());
        editor.quit(p);
        if (watching(p)) unwatch(p, null);
        Run r = runs.get(p.getUniqueId());
        if (r != null) end(r, null);
        Group g = groupOf(p);
        if (g != null && g.lobby()) g.leave(p.getUniqueId());
    }

    /** Back where they were, with everything (the trip allowed through the world's guard). */
    public void putBack(Player p) {
        teleporting.add(p.getUniqueId());
        try {
            ReturnPoint.restore(p, module.fallback());
        } finally {
            teleporting.remove(p.getUniqueId());
        }
    }

    /** A teleport of the game's own (keep: the look and motion stay as they are). */
    boolean teleport(Player p, Location to, boolean resetLook) {
        teleporting.add(p.getUniqueId());
        try {
            if (resetLook) return p.teleport(to);
            return p.teleport(to, PlayerTeleportEvent.TeleportCause.PLUGIN, TeleportFlag.Relative.VELOCITY_X, TeleportFlag.Relative.VELOCITY_Y,
                    TeleportFlag.Relative.VELOCITY_Z, TeleportFlag.Relative.VELOCITY_ROTATION);
        } finally {
            teleporting.remove(p.getUniqueId());
        }
    }

    /**
     * A move by a small step (a moving platform carrying its rider): the look and the motion kept, so the rider can keep
     * running on it.
     */
    void teleportRelative(Player p, Location to) {
        teleporting.add(p.getUniqueId());
        try {
            Location at = to.clone();
            at.setYaw(p.getLocation().getYaw());
            at.setPitch(p.getLocation().getPitch());
            p.teleport(at, PlayerTeleportEvent.TeleportCause.PLUGIN, TeleportFlag.Relative.VELOCITY_X, TeleportFlag.Relative.VELOCITY_Y,
                    TeleportFlag.Relative.VELOCITY_Z, TeleportFlag.Relative.VELOCITY_ROTATION);
        } finally {
            teleporting.remove(p.getUniqueId());
        }
    }

    private final Set<UUID> effecting = new HashSet<>();

    /** The game's own effect on a runner (null: the low-gravity ones taken off). */
    void effect(Player p, PotionEffect e) {
        effecting.add(p.getUniqueId());
        try {
            if (e == null) {
                p.removePotionEffect(PotionEffectType.SLOW_FALLING);
                p.removePotionEffect(PotionEffectType.JUMP_BOOST);
            } else p.addPotionEffect(e);
        } finally {
            effecting.remove(p.getUniqueId());
        }
    }

    // ------------------------------------------------------------------------------------------
    // Finishing
    // ------------------------------------------------------------------------------------------

    void finished(Run r, Player p, long t) {
        long ms = r.state.finishTicks() * 50;
        long[] splitsMs = r.state.splits();
        for (int i = 0; i < splitsMs.length; i++) splitsMs[i] = splitsMs[i] < 0 ? -1 : splitsMs[i] * 50;
        long nowMs = System.currentTimeMillis();
        ParkourStore.Result res = store.finished(r.course.id(), r.id, r.name, ms, r.state.deaths(), splitsMs, nowMs);
        r.finishedAt = t;
        String name = Names.mini(p);
        String course = r.course.name() + (r.course.daily() ? " · " + r.course.subtitle() : "");
        p.showTitle(net.kyori.adventure.title.Title.title(dev.stsv.core.minigame.circuit.CircuitHud.big(dev.stsv.core.minigame.circuit.CircuitHud.FINISH),
                Lang.mm("parkour.finish-sub", "time", ParkourTime.format(ms), "falls", r.state.deaths())));
        p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.MASTER, 0.9f, 1.1f);
        p.sendMessage(Lang.msg("parkour.finished", "course", course, "time", ParkourTime.format(ms), "falls", r.state.deaths()));
        if (res.pb() && !res.firstClearMine()) p.sendMessage(Lang.msg("parkour.personal-best", "time", ParkourTime.format(ms)));
        if (announce) {
            if (res.firstClearEver()) Bukkit.broadcast(Lang.msg("parkour.first-clear", "player", name, "course", course, "time", ParkourTime.format(ms)));
            else if (res.record()) Bukkit.broadcast(Lang.msg("parkour.record", "player", name, "course", course, "time", ParkourTime.format(ms),
                    "old", ParkourTime.format(res.oldRecord())));
        }
        if (res.record()) p.showTitle(dev.stsv.core.minigame.circuit.CircuitHud.title(dev.stsv.core.minigame.circuit.CircuitHud.RECORD,
                Lang.mm("parkour.finish-sub", "time", ParkourTime.format(ms), "falls", r.state.deaths()), 4, 50, 10));
        if (plugin.profiles() != null) {
            if (r.course.id().equals(CourseSky.ID)) plugin.profiles().grantTitle(r.id, TITLE_HARD);
            if (res.record() && !r.course.daily()) plugin.profiles().grantTitle(r.id, TITLE_RECORD);
        }
        if (ghostsOn) {
            Ghost g = r.recorded();
            if (g != null) ghosts.offer(r.course.id(), r.id, r.name, "", "", g, nowMs, maxGhosts);
        }
        firework(p.getLocation(), res.record() ? Color.fromRGB(0xffd36b) : Color.fromRGB(0x7fd6ff));
        if (r.group != null) r.group.finished(r, ms);
        for (UUID w : r.watchers) {
            Player wp = Bukkit.getPlayer(w);
            if (wp != null) wp.sendMessage(Lang.msg("parkour.watch-finished", "player", name, "time", ParkourTime.format(ms)));
        }
    }

    private void firework(Location at, Color c) {
        Firework f = at.getWorld().spawn(at.clone().add(0, 1.5, 0), Firework.class, fw -> {
            FireworkMeta m = fw.getFireworkMeta();
            m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.STAR).withColor(c, Color.WHITE).withFade(Color.ORANGE).flicker(true).build());
            m.setPower(1);
            fw.setFireworkMeta(m);
            fw.setPersistent(false);
        });
        f.getPersistentDataContainer().set(Circuit.SAFE_FIREWORK, PersistentDataType.BYTE, (byte) 1);
    }

    // ------------------------------------------------------------------------------------------
    // The hotbar
    // ------------------------------------------------------------------------------------------

    private ItemStack item(Material m, String what, String nameKey, String loreKey) {
        ItemStack it = new ItemStack(m);
        it.editMeta(meta -> {
            meta.itemName(Lang.item(nameKey));
            meta.lore(Lang.items(loreKey));
            meta.getPersistentDataContainer().set(ITEM, PersistentDataType.STRING, what);
        });
        return it;
    }

    void giveItems(Player p, Run r) {
        p.getInventory().setItem(0, item(Material.RECOVERY_COMPASS, "back", "parkour.item-back", "parkour.item-back-lore"));
        p.getInventory().setItem(1, item(Material.CLOCK, "restart", "parkour.item-restart", "parkour.item-restart-lore"));
        p.getInventory().setItem(4, ghostItem(r));
        p.getInventory().setItem(8, item(Material.BARRIER, "leave", "parkour.item-leave", "parkour.item-leave-lore"));
        p.getInventory().setHeldItemSlot(4);
    }

    private ItemStack ghostItem(Run r) {
        ItemStack it = item(r.ghostChoice == Ghost.Choice.NONE ? Material.GRAY_DYE : r.ghostChoice == Ghost.Choice.MINE ? Material.LIGHT_BLUE_DYE
                : Material.YELLOW_DYE, "ghost", "parkour.item-ghost", "parkour.item-ghost-lore");
        it.editMeta(m -> m.itemName(Lang.item("parkour.item-ghost", "choice", Lang.raw("parkour.ghost-choice." + r.ghostChoice.id))));
        return it;
    }

    Ghost.Choice ghostChoice(Player p) {
        if (!ghostsOn) return Ghost.Choice.NONE;
        return Ghost.Choice.of(p.getPersistentDataContainer().getOrDefault(GHOST_CHOICE, PersistentDataType.STRING, Ghost.Choice.MINE.id));
    }

    void useItem(Player p, String what) {
        Run r = runs.get(p.getUniqueId());
        if (r == null || r.finishedAt >= 0 || r.frozen) return;
        switch (what) {
            case "back" -> {
                r.back(p, now);
                p.playSound(p, Sound.ITEM_CHORUS_FRUIT_TELEPORT, SoundCategory.MASTER, 0.5f, 1.4f);
            }
            case "restart" -> {
                if (r.group != null) {
                    HudModule.flash(p, Lang.mm("parkour.no-restart-group"), 2000);
                    return;
                }
                r.restart(p, now);
            }
            case "ghost" -> {
                if (!ghostsOn) {
                    HudModule.flash(p, Lang.mm("parkour.ghost-off"), 2000);
                    return;
                }
                Ghost.Choice c = r.ghostChoice.next();
                p.getPersistentDataContainer().set(GHOST_CHOICE, PersistentDataType.STRING, c.id);
                r.ghostChanged(c);
                p.getInventory().setItem(4, ghostItem(r));
                boolean has = c == Ghost.Choice.NONE || (c == Ghost.Choice.MINE ? ghosts.mine(r.course.id(), r.id) : ghosts.fastest(r.course.id())) != null;
                HudModule.flash(p, Lang.mm(has ? "parkour.ghost-now" : "parkour.ghost-none", "choice", Lang.raw("parkour.ghost-choice." + c.id)), 2000);
                p.playSound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 0.6f, c == Ghost.Choice.NONE ? 0.8f : 1.4f);
            }
            case "leave" -> {
                if (now - r.leaveAsk < 60) leave(p);
                else {
                    r.leaveAsk = now;
                    HudModule.flash(p, Lang.mm("parkour.leave-confirm"), 3000);
                }
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // 같이 출발
    // ------------------------------------------------------------------------------------------

    Group groupOf(Player p) {
        for (Group g : groups.values()) if (g.members.contains(p.getUniqueId())) return g;
        return null;
    }

    void together(Player p, String arg) {
        Group mine = groupOf(p);
        if (arg != null && (arg.equals("시작") || arg.equals("start"))) {
            if (mine == null || !mine.lobby()) {
                p.sendMessage(Lang.msg("parkour.not-in"));
                return;
            }
            if (!mine.host.equals(p.getUniqueId())) {
                p.sendMessage(Lang.msg("parkour.host-only"));
                return;
            }
            mine.startNow();
            return;
        }
        if (mine != null || running(p)) {
            p.sendMessage(Lang.msg(mine != null ? "parkour.in-group" : "parkour.already"));
            return;
        }
        String why = cannotStart(p);
        if (why != null) {
            p.sendMessage(Lang.msg(why));
            return;
        }
        Course c = arg == null ? null : find(arg);
        if (arg != null && c == null) {
            p.sendMessage(Lang.msg("parkour.no-course", "course", arg));
            return;
        }
        Group g = null;
        for (Group o : groups.values()) if (o.lobby() && (c == null || o.course.id().equals(c.id())) && o.members.size() < maxGroup) g = o;
        if (g == null) {
            if (c == null) c = courses.get(CourseHanok.ID);
            if (!ready(c.id())) {
                p.sendMessage(Lang.msg("parkour.unbuilt", "course", c.name()));
                return;
            }
            g = new Group(this, c, p.getUniqueId(), lobbySeconds * 20, maxMinutes * 60 * 20);
            groups.put(g.key, g);
            if (announce) {
                Component line = Lang.msg("parkour.group-opened", "player", Names.mini(p), "course", c.name(), "seconds", lobbySeconds)
                        .append(Component.space()).append(Lang.mm("parkour.join-button")
                                .clickEvent(ClickEvent.runCommand("/점프맵 같이 " + c.id()))
                                .hoverEvent(HoverEvent.showText(Lang.mm("parkour.join-hover"))));
                for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p) && !running(o)) o.sendMessage(line);
            }
        } else g.join(p.getUniqueId());
        p.sendMessage(Lang.msg("parkour.group-joined", "course", g.course.name(), "count", g.members.size(), "seconds", g.secondsLeft()));
    }

    void groupClosed(Group g) {
        groups.remove(g.key, g);
    }

    int maxGroup() {
        return maxGroup;
    }

    // ------------------------------------------------------------------------------------------
    // 관전
    // ------------------------------------------------------------------------------------------

    void watch(Player p, String who) {
        if (!watchOn) {
            p.sendMessage(Lang.msg("parkour.watch-off"));
            return;
        }
        Player target = who == null ? null : Bukkit.getPlayerExact(who);
        Run r = target == null ? null : runs.get(target.getUniqueId());
        if (r == null) {
            p.sendMessage(Lang.msg("parkour.watch-none", "player", who == null ? "-" : who));
            return;
        }
        if (target.equals(p) || running(p) || groupOf(p) != null) {
            p.sendMessage(Lang.msg("parkour.not-now"));
            return;
        }
        if (r.watchers.size() >= maxWatchers) {
            p.sendMessage(Lang.msg("parkour.watch-full"));
            return;
        }
        UUID now0 = watching.get(p.getUniqueId());
        if (now0 != null) {
            Run old = runs.get(now0);
            if (old != null) {
                old.watchers.remove(p.getUniqueId());
                old.hideWatcher(p);
            }
        } else {
            String why = cannotStart(p);
            if (why != null) {
                p.sendMessage(Lang.msg(why));
                return;
            }
            p.closeInventory();
            if (p.isInsideVehicle()) p.leaveVehicle();
            ReturnPoint.save(p);
            p.getInventory().clear();
            p.setGameMode(GameMode.SPECTATOR);
        }
        watching.put(p.getUniqueId(), r.id);
        r.watchers.add(p.getUniqueId());
        p.setPlayerTime(r.course.time(), false);
        teleport(p, target.getLocation().add(0, 2, 0), true);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || !watching.containsKey(p.getUniqueId())) return;
            teleporting.add(p.getUniqueId());
            try {
                p.setSpectatorTarget(target);
            } finally {
                teleporting.remove(p.getUniqueId());
            }
            r.showWatcher(p);
        }, 3L);
        p.sendMessage(Lang.msg("parkour.watching", "player", r.name, "course", r.course.name()));
    }

    void unwatch(Player p, String why) {
        UUID target = watching.remove(p.getUniqueId());
        if (target != null) {
            Run r = runs.get(target);
            if (r != null) {
                r.watchers.remove(p.getUniqueId());
                r.hideWatcher(p);
            }
        }
        teleporting.add(p.getUniqueId());
        try {
            p.setSpectatorTarget(null);
        } finally {
            teleporting.remove(p.getUniqueId());
        }
        putBack(p);
        if (why != null) p.sendMessage(Lang.msg(why));
    }

    // ------------------------------------------------------------------------------------------
    // Commands: /점프맵
    // ------------------------------------------------------------------------------------------

    public void command(Player p, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        String rest = args.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)) : null;
        switch (sub) {
            case "" -> {
                Run r = runs.get(p.getUniqueId());
                if (r != null) p.sendMessage(Lang.msg("parkour.status", "course", r.course.name(), "n", r.state.lastCheckpoint() + 1,
                        "of", r.course.checkpoints().size(), "time", ParkourTime.format(r.state.elapsed(now) * 50)));
                else if (watching(p)) p.sendMessage(Lang.msg("parkour.watch-hint"));
                else if (plugin.hub() != null) plugin.hub().openPage(p, HUB_PAGE);
                else showCourses(p);
            }
            case "시작", "참가", "도전", "start", "join" -> solo(p, rest);
            case "같이", "함께", "together", "race" -> together(p, rest);
            case "나가기", "leave" -> leave(p);
            case "기록", "순위", "records" -> showRecords(p, rest);
            case "관전", "구경", "watch" -> watch(p, rest);
            case "코스", "courses" -> showCourses(p);
            default -> {
                Course c = find(String.join(" ", args));
                if (c != null) solo(p, c.id());
                else p.sendMessage(Lang.msg("parkour.usage"));
            }
        }
    }

    public List<String> complete(String[] args) {
        if (args.length == 1) return List.of("시작", "같이", "나가기", "기록", "관전", "코스");
        if (args.length == 2 && List.of("시작", "같이", "기록", "참가").contains(args[0])) {
            List<String> out = new ArrayList<>(List.of("쉬움", "보통", "어려움", "오늘"));
            for (String id : courses.keySet()) if (!hashes.containsKey(id)) out.add(id);
            if (args[0].equals("같이")) out.add("시작");
            return out;
        }
        if (args.length == 2 && args[0].equals("관전")) {
            List<String> out = new ArrayList<>();
            for (Run r : runs.values()) out.add(r.name);
            return out;
        }
        return List.of();
    }

    void showCourses(CommandSender s) {
        s.sendMessage(Lang.mm("parkour.courses-head"));
        for (Course c : courses.values()) {
            int on = 0;
            for (Run r : runs.values()) if (r.course.id().equals(c.id())) on++;
            String state = building.containsKey(c.id()) ? Lang.raw("parkour.state-building", "pct", building.get(c.id()))
                    : !ready(c.id()) ? Lang.raw("parkour.state-unbuilt") : on == 0 ? Lang.raw("parkour.state-free") : Lang.raw("parkour.state-running", "count", on);
            long best = store.best(c.id());
            s.sendMessage(Lang.mm("parkour.courses-line", "course", c.name() + (c.daily() ? " · " + c.subtitle() : ""), "id", c.id(),
                    "stars", "★".repeat(c.stars()), "count", c.checkpoints().size(), "best", best == 0 ? "-" : ParkourTime.format(best), "state", state));
        }
    }

    void showRecords(CommandSender s, String arg) {
        List<Course> shown = new ArrayList<>();
        if (arg != null) {
            Course c = find(arg);
            if (c == null) {
                s.sendMessage(Lang.msg("parkour.no-course", "course", arg));
                return;
            }
            shown.add(c);
        } else shown.addAll(courses.values());
        UUID me = s instanceof Player p ? p.getUniqueId() : null;
        for (Course c : shown) {
            s.sendMessage(Lang.mm("parkour.records-head", "course", c.name() + (c.daily() ? " · " + c.subtitle() : ""), "stars", "★".repeat(c.stars()),
                    "finishers", store.finishers(c.id())));
            List<ParkourStore.Row> top = store.top(c.id(), arg != null ? 10 : 3);
            if (top.isEmpty()) s.sendMessage(Lang.mm("parkour.records-none"));
            int k = 0;
            for (ParkourStore.Row r : top) s.sendMessage(Lang.mm("parkour.records-line", "rank", ++k, "player", Names.mini(r.player()),
                    "time", ParkourTime.format(r.bestMs()), "falls", r.bestDeaths()));
            if (me != null) {
                ParkourStore.Row mine = store.get(c.id(), me);
                if (mine != null) s.sendMessage(Lang.mm("parkour.records-mine", "time", mine.bestMs() == 0 ? "-" : ParkourTime.format(mine.bestMs()),
                        "rank", store.rank(c.id(), me), "runs", mine.runs(), "clears", mine.clears(), "falls", mine.deaths()));
            }
        }
        if (arg == null) s.sendMessage(Lang.mm("parkour.records-more"));
    }

    /** For the hub: {parkour_status}, per course {pk_&lt;id&gt;_best}, {pk_&lt;id&gt;_mine}, {pk_&lt;id&gt;_state}; the day's as pk_daily_*. */
    public Map<String, String> hubValues(Player p) {
        Map<String, String> m = new HashMap<>();
        m.put("parkour_status", runs.isEmpty() ? Lang.raw("parkour.hub-quiet") : Lang.raw("parkour.hub-busy", "count", runs.size()));
        int lobbies = 0;
        for (Group g : groups.values()) if (g.lobby()) lobbies++;
        m.put("parkour_groups", lobbies == 0 ? Lang.raw("parkour.hub-no-group") : Lang.raw("parkour.hub-groups", "count", lobbies));
        for (Course c : courses.values()) {
            String key = c.daily() ? "daily" : c.id();
            long best = store.best(c.id());
            ParkourStore.Row mine = store.get(c.id(), p.getUniqueId());
            m.put("pk_" + key + "_best", best == 0 ? "-" : ParkourTime.format(best));
            m.put("pk_" + key + "_mine", mine == null || mine.bestMs() == 0 ? "-" : ParkourTime.format(mine.bestMs()));
            m.put("pk_" + key + "_state", building.containsKey(c.id()) ? Lang.raw("parkour.state-building", "pct", building.get(c.id()))
                    : ready(c.id()) ? Lang.raw("parkour.state-free") : Lang.raw("parkour.state-unbuilt"));
            if (c.daily()) m.put("pk_daily_name", c.subtitle());
        }
        return m;
    }

    // ------------------------------------------------------------------------------------------
    // Admin: /관리자 점프맵
    // ------------------------------------------------------------------------------------------

    public void admin(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "목록" : a[0];
        World w = module.world();
        switch (sub) {
            case "목록" -> {
                showCourses(s);
                for (Run r : runs.values()) s.sendMessage(Text.mm("<gray>· " + r.name + " <white>" + r.course.name() + "</white> " + r.state.phase()
                        + " cp " + (r.state.lastCheckpoint() + 1)));
                for (String p : problems) s.sendMessage(Text.mm("<red>" + net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(p)));
            }
            case "건설" -> {
                if (w == null) {
                    s.sendMessage(Lang.msg("parkour.no-world"));
                    return;
                }
                List<String> ids = new ArrayList<>();
                if (a.length < 2 || a[1].equals("전체")) {
                    for (String id : courses.keySet()) if (hashes.containsKey(id)) ids.add(id);
                } else {
                    Course c = find(a[1]);
                    if (c == null || !hashes.containsKey(c.id())) {
                        s.sendMessage(Lang.msg("parkour.no-course", "course", a[1]));
                        return;
                    }
                    ids.add(c.id());
                }
                for (String id : ids) queueBuild(id, w);
                s.sendMessage(Lang.msg("parkour.admin-build", "count", ids.size()));
            }
            case "철거" -> {
                if (w == null || a.length < 2) {
                    s.sendMessage(Text.mm("<gray>/관리자 점프맵 철거 <코스>"));
                    return;
                }
                Course c = find(a[1]);
                demolish(c == null ? a[1] : c.id(), w, s);
            }
            case "이동" -> {
                Course c = a.length < 2 ? null : find(a[1]);
                if (!(s instanceof Player p) || c == null || w == null) {
                    s.sendMessage(Text.mm("<gray>/관리자 점프맵 이동 <코스>"));
                    return;
                }
                if (running(p)) end(runs.get(p.getUniqueId()), null);
                Spot st = c.start();
                teleport(p, new Location(w, st.x() + c.ox(), st.y() + 0.2, st.z() + c.oz(), st.yaw(), 10), true);
            }
            case "오늘" -> {
                if (w == null || dailyDay == null) return;
                queueBuild(DailyCourse.id(dailyDay), w);
                s.sendMessage(Lang.msg("parkour.admin-build", "count", 1));
            }
            case "기록초기화" -> {
                if (a.length < 2) {
                    s.sendMessage(Text.mm("<gray>/관리자 점프맵 기록초기화 <코스|전체> [플레이어] 확인"));
                    return;
                }
                Course c = a[1].equals("전체") ? null : find(a[1]);
                if (!a[1].equals("전체") && c == null) {
                    s.sendMessage(Lang.msg("parkour.no-course", "course", a[1]));
                    return;
                }
                UUID who = null;
                boolean confirm = a[a.length - 1].equals("확인");
                if (a.length >= 3 && !a[2].equals("확인")) {
                    var off = Bukkit.getOfflinePlayerIfCached(a[2]);
                    if (off == null) {
                        s.sendMessage(Text.mm("<red>모르는 플레이어: " + net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(a[2])));
                        return;
                    }
                    who = off.getUniqueId();
                }
                if (!confirm) {
                    s.sendMessage(Text.mm("<yellow>정말 지우려면 끝에 '확인' 을 붙여 다시"));
                    return;
                }
                String course = c == null ? null : c.id();
                store.reset(course, who).thenAccept(n -> Bukkit.getScheduler().runTask(plugin, () -> s.sendMessage(Lang.msg("parkour.admin-reset", "count", n))));
                ghosts.reset(course, who);
            }
            case "등록", "편집", "도구", "저장", "취소", "삭제" -> editor.admin(s, a);
            default -> s.sendMessage(Text.mm("<gray>/관리자 점프맵 목록 | 건설 [코스|전체] | 철거 <코스> | 이동 <코스> | 오늘 | 기록초기화 <코스|전체> [플레이어] 확인 | "
                    + "등록 <id> [이름] | 편집 <코스> | 도구 <도구> | 저장 | 취소 | 삭제 <코스> 확인"));
        }
    }

    public List<String> adminComplete(String[] a) {
        if (a.length == 1) return List.of("목록", "건설", "철거", "이동", "오늘", "기록초기화", "등록", "편집", "도구", "저장", "취소", "삭제");
        if (a.length == 2 && List.of("건설", "철거", "이동", "기록초기화", "편집", "삭제").contains(a[0])) {
            List<String> out = new ArrayList<>(courses.keySet());
            if (a[0].equals("건설") || a[0].equals("기록초기화")) out.add("전체");
            return out;
        }
        if (a.length >= 2 && a[0].equals("도구")) return editor.complete(a);
        return List.of();
    }

    public void report(CommandSender s) {
        s.sendMessage(Text.mm("<gray>점프맵: 코스 <white>" + courses.size() + "</white> · 달리는 중 <white>" + runs.size() + "</white> · 같이 <white>"
                + groups.size() + "</white> · 관전 <white>" + watching.size() + "</white> · 짓는 중 <white>" + building.keySet() + "</white>"));
    }

    // ------------------------------------------------------------------------------------------
    // While running: what gets through
    // ------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        quit(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getPlayer();
        Run r = runs.remove(p.getUniqueId());
        if (r != null) {
            // nobody is hurt in the minigame world: only /kill and the like. The respawn puts them back (ReturnPoint)
            r.close();
            if (r.group != null) r.group.ended(r);
        }
        if (watching(p)) watching.remove(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!running(p)) return;
        e.setCancelled(true);
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getItem();
        String what = it == null || !it.hasItemMeta() ? null : it.getItemMeta().getPersistentDataContainer().get(ITEM, PersistentDataType.STRING);
        if (what != null) useItem(p, what);
        // a click on a block the game drew for them: the server sends the real (light) block back; draw theirs again
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK) Bukkit.getScheduler().runTask(plugin, () -> {
            Run r = runs.get(p.getUniqueId());
            if (r != null) r.send(p, now, true);
        });
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!inGame(p) || p.hasPermission("stsv.admin")) return;
        String word = e.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (!RUNNER_COMMANDS.contains(word)) {
            e.setCancelled(true);
            p.sendMessage(Lang.msg("parkour.no-command"));
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        if (ownTeleport(p)) return;
        if (running(p)) {
            e.setCancelled(true);
            HudModule.flash(p, Lang.mm("parkour.no-teleport"), 2000);
            return;
        }
        if (watching(p) && e.getCause() != PlayerTeleportEvent.TeleportCause.SPECTATE) {
            e.setCancelled(true);
            HudModule.flash(p, Lang.mm("parkour.no-teleport"), 2000);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onFlight(PlayerToggleFlightEvent e) {
        if (running(e.getPlayer()) && e.isFlying()) {
            e.setCancelled(true);
            e.getPlayer().setAllowFlight(false);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onGlide(EntityToggleGlideEvent e) {
        if (e.getEntity() instanceof Player p && running(p) && e.isGliding()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onMount(EntityMountEvent e) {
        if (e.getEntity() instanceof Player p && running(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPearl(ProjectileLaunchEvent e) {
        if (e.getEntity().getShooter() instanceof Player p && running(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPotion(EntityPotionEffectEvent e) {
        if (!(e.getEntity() instanceof Player p) || !running(p) || effecting.contains(p.getUniqueId())) return;
        if (e.getAction() == EntityPotionEffectEvent.Action.ADDED || e.getAction() == EntityPotionEffectEvent.Action.CHANGED) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onConsume(PlayerItemConsumeEvent e) {
        if (running(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (running(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrop(PlayerDropItemEvent e) {
        if (running(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && running(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrag(InventoryDragEvent e) {
        if (e.getWhoClicked() instanceof Player p && running(p)) e.setCancelled(true);
    }

    /** A watcher's camera lets go of the runner only through the game; sneaking twice leaves. */
    @EventHandler(priority = EventPriority.LOW)
    public void onStopSpectating(com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent e) {
        Player p = e.getPlayer();
        if (!watching(p) || ownTeleport(p)) return;
        e.setCancelled(true);
        long t = System.currentTimeMillis();
        Long asked = stopAsk.get(p.getUniqueId());
        if (asked != null && t - asked < 2500) {
            stopAsk.remove(p.getUniqueId());
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (watching(p)) unwatch(p, "parkour.watch-left");
            });
        } else {
            stopAsk.put(p.getUniqueId(), t);
            HudModule.flash(p, Lang.mm("parkour.watch-sneak"), 2500);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onStartSpectating(com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent e) {
        Player p = e.getPlayer();
        if (watching(p) && !ownTeleport(p)) e.setCancelled(true);
    }

    // ------------------------------------------------------------------------------------------

    STSVPlugin plugin() {
        return plugin;
    }

    MinigameModule module() {
        return module;
    }

    ParkourStore store() {
        return store;
    }

    GhostStore ghosts() {
        return ghosts;
    }

    boolean ghostsOn() {
        return ghostsOn;
    }

    int ghostStep() {
        return ghostStep;
    }

    double viewDistance() {
        return viewDistance;
    }

    Map<String, Course> courses() {
        return courses;
    }

    Map<UUID, Run> runs() {
        return runs;
    }

    /** A course registered or changed by the editor: read again (and its props drawn). */
    void reloadCourse(String id, Course c) {
        if (c == null) courses.remove(id);
        else courses.put(id, c);
        World w = module.world();
        if (w != null && c != null) decorate(w, c);
    }
}
