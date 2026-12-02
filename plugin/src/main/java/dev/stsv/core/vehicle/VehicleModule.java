package dev.stsv.core.vehicle;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.content.CustomItem;
import dev.stsv.core.furniture.DisplayView;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.module.StsvModule;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import io.papermc.paper.entity.TeleportFlag;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.EulerAngle;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/**
 * 탈것: vehicles placed from an item, ridden and driven with the player's own keys, picked up again
 * (content/stsv/items/vehicles.yml: 경찰차, 1톤 트럭, 골프 카트, 리어카; vehicles_road.yml: 짐자전거, 배달 오토바이, 사륜 오토바이,
 * 소형 화물 밴, 탑차 (two-wheelers lean into turns, the bicycle's crank turns with its wheels: VehicleSpec.Extras); README "탈것").
 *
 * <h2>How it is shown and kept</h2>
 * The database ({@link VehicleStore}) holds every vehicle; nothing of it is saved with a chunk. While a vehicle's chunk is
 * loaded it is a {@link LiveVehicle}: an item display for the body, one per wheel (spun and, at the front, steered through
 * their display transformation), the light bar and the load, a few click boxes (interaction entities) along it and, for
 * each rider, a seat (a carrier display with a chair on it, see below). The chunk unloads (or the server stops): its position
 * is saved and the entities go. A crash leaves nothing behind and nothing doubled; the vehicle is where it was last saved.
 *
 * <h2>Moving smoothly</h2>
 * Every tick the driver's keys ({@link Player#getCurrentInput()}) go through {@link VehiclePhysics}; the body, wheels and
 * parts are then teleported to the new place and yaw, and the client glides between ticks (display teleport duration
 * and transformation interpolation: vehicles.smoothing-ticks). The seats are teleported with their riders on them
 * (Paper keeps passengers on a teleport, see {@link #carry}): a rider stays seated, their client places them on the
 * gliding seat, and their camera stays their own (neither seat entity steers or turns its passenger).
 *
 * <h2>Seats: body forward, head free</h2>
 * A seat is two entities ({@link LiveVehicle.Seat}): a carrier display, teleported with the vehicle (it glides like the
 * body), and on it a chair, an invisible marker armor stand facing the vehicle, which the rider sits on. Clients draw a
 * rider's body from their mount only when the mount is a living entity (LivingEntityRenderer.solveBodyRot, as on a horse
 * or a pig): body = the mount's facing, the head turning up to 85 degrees either way ({@link VehicleSeats#riderBodyYaw}).
 * On a display entity (no body of its own) the client turns the body after the head like someone standing, so looking
 * around turned the whole body. The chair is turned with the car every tick (its rotation is sent at once, see
 * {@link #face}), so the body turns with the car as it steers. The marker has no hitbox, physics, AI, drops or health bar
 * (max health 1: no vehicle hearts in place of the food bar); the camera is not clamped (only boats clamp their rider's
 * view, and a boat would be driven by its rider's client) and steering stays on the car's yaw.
 *
 * <h2>Sounds</h2> {@link VehicleSounds}: the horn sounds while space is held (the pack's clip, stopped on release, plus a
 * short tail) and the engine hums while someone drives (short segments re-played back to back, their pitch following
 * the speed). Both are bound to the body, so they move with the vehicle (tools/assetgen/sounds.py makes them).
 *
 * <h2>Pulled carts (리어카)</h2> A vehicle with {@code pull:} has no seats: right-clicking it takes its handles, and every
 * tick it follows the puller like a trailer ({@link CartPull}: turning about its wheels, gravity, steps, walls, hazards).
 * The puller walks normally but slower ({@link PullSpeed}: a transient movement-speed modifier, sprinting blocked) and
 * lets go by sneaking or right-clicking it again; they let go by themselves when it gets stuck and they walk on (more
 * than its release distance from the handles), and whenever they quit, die, change worlds, teleport, get into
 * something, or the cart is picked up or goes. Nobody holding it, it rests tipped onto its handles.
 *
 * <h2>Rules</h2> {@link VehicleAccess} (who drives, pulls, opens the bed, picks up), {@link VehicleSeats} (which seat, where
 * to step out). Owners allow other players for all their vehicles with /탈것 권한 ({@link VehicleCommand}, kept in
 * {@link VehicleStore}). Vehicles cannot be hurt and hurt nobody; mobs cannot get in.
 *
 * <h2>Owners</h2> {@link VehicleOwnership}: a vehicle (placed or an item) and a 지게 are bound to their owner (귀속): only
 * they (or an admin) place the item; /탈것 양도 gives one to someone else. Placing is allowed anywhere but another
 * player's land and the server's protected places (asked with a place event: the economy server's land module answers
 * vehicles with its own rule while {@link #placingVehicle()}). {@link VehicleLedger} keeps the lists to what is still
 * there: an item lost (lava, the void, /clear, deleted in creative) is hidden until it turns up again.
 */
public final class VehicleModule implements StsvModule, Listener {

    /** On every entity of a vehicle: its id. */
    public static final NamespacedKey PART = NamespacedKey.fromString("stsv:vehicle_part");
    /** On a seat entity: which seat. */
    static final NamespacedKey SEAT = NamespacedKey.fromString("stsv:vehicle_seat");
    /** On a vehicle's item: its id and token (VehicleStore). An item without them (made by an admin) is a new vehicle. */
    static final NamespacedKey ITEM_ID = NamespacedKey.fromString("stsv:vehicle_id");
    static final NamespacedKey ITEM_TOKEN = NamespacedKey.fromString("stsv:vehicle_token");
    /** On a vehicle or 지게 item: its owner (uuid; and their name, for messages): 귀속. None = an admin-made item, not bound yet. */
    static final NamespacedKey ITEM_OWNER = NamespacedKey.fromString("stsv:vehicle_owner");
    static final NamespacedKey ITEM_OWNER_NAME = NamespacedKey.fromString("stsv:vehicle_owner_name");
    /**
     * On a vehicle item that is not a vehicle yet ({@link #bindTuned}): the look it comes in ({@link VehicleTuning.Custom#encode}).
     * The vehicle made from it takes that look as its own (stsv_vehicle_tuning) the first time it is placed.
     */
    static final NamespacedKey ITEM_TUNED = NamespacedKey.fromString("stsv:vehicle_tuned");
    /** a new semi truck item's trailer kind (bindTrailer): the vehicle it becomes the first time it is placed has it on */
    static final NamespacedKey ITEM_TRAILER = NamespacedKey.fromString("stsv:vehicle_trailer");
    private static final NamespacedKey BUTTON = NamespacedKey.fromString("stsv:vehicle_button");
    private static final String ADMIN_OWNER = "STSV";
    private static final SecureRandom RANDOM = new SecureRandom();

    private STSVPlugin plugin;
    private VehicleStore store;
    /** the 지게's rows (for the lists and the ledger), where vehicle and 지게 items are, the 지게 module (null = off) */
    private JigeStore jigeStore;
    private VehicleLedger ledger;
    private JigeModule jige;
    /** true while placing asks the protection plugins (place events): see {@link #placingVehicle()} */
    private boolean placing;
    /** where the towed units of articulated vehicles stand (TrainStore), and those not shown now: id -> units */
    private TrainStore trains;
    private final Map<Long, List<VehiclePhysics.State>> trainSaved = new HashMap<>();
    /** 5th-generation semi trucks: the trailer kind each has (TrailerStore; none = its item's default), their specs by kind */
    private TrailerStore trailerStore;
    private final Map<Long, String> trailers = new HashMap<>();
    private final Map<String, VehicleSpec> semiSpecs = new HashMap<>();
    private Settings settings;
    /** vehicles in the world whose chunk is not loaded (shown when it loads) */
    private final Map<Long, VehicleStore.Row> parked = new HashMap<>();
    /** the bed of a vehicle hidden by this run, as it was (decoded): shown again from its row, it is not decoded again */
    private record ParkedLoad(VehicleStore.Row row, ItemStack[] cargo) {}
    private final Map<Long, ParkedLoad> parkedLoads = new HashMap<>();
    /**
     * vehicles away on a job (VehicleStore AWAY: the economy server's 기사 drives them): their row and bed (decoded), by id.
     * Never shown, picked up, recalled, given or deleted meanwhile; back in the world with {@link #returnFromAway}.
     */
    private final Map<Long, ParkedLoad> away = new HashMap<>();
    /** moves on whenever what stacks weigh may have changed (the hook set, weights.yml read again): beds are weighed again */
    private long weightEpoch;
    private final Map<Long, LiveVehicle> live = new HashMap<>();
    /** vehicles with a database step on the way (placing, picking up): nothing else may touch them meanwhile */
    private final Set<Long> busy = new HashSet<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();
    private final Map<UUID, DriveInput> inputs = new HashMap<>();
    private final Set<String> warned = new HashSet<>();
    /** seats this module empties itself (their dismount is handled where it happens, not in onDismount) */
    private final Set<UUID> ejecting = new HashSet<>();
    /** who pulls which cart (player -> vehicle id) */
    private final Map<UUID, Long> pulling = new HashMap<>();
    /** /탈것 권한: owner -> the players they allowed (-> name when allowed), oldest first */
    private final Map<UUID, Map<UUID, String>> grants = new HashMap<>();
    private BiPredicate<UUID, UUID> trust;
    private BiConsumer<UUID, ItemStack> mailbox;
    /** 하역장 · 적재 무게 · 국도 hooks of a content plugin (the economy server); null = none */
    private java.util.function.ToDoubleFunction<ItemStack> cargoWeight;
    private java.util.function.ToDoubleFunction<Block> surfaceBonus;
    private BiPredicate<Player, Hauled> cargoClick;
    /** the economy server's 출발 터미널: why a load (by Hauled id) is sealed now, or null */
    private java.util.function.LongFunction<net.kyori.adventure.text.Component> cargoSeal;
    private java.util.function.LongConsumer tripBroken;
    /** every vehicle's trip since its load last changed (VehicleTrip), by id */
    private VehicleTripStore tripStore;
    private final Map<Long, VehicleTrip> trips = new HashMap<>();
    /** 작업기: ploughs, rotaries, seed drills, harvesters, the net, the tarp, the roller door (VehicleTools) */
    private VehicleTools tools;
    /** less felt lag: seats without the teleport chain, a quicker glide for the riders (docs/plans/핑_완화_조사.md) */
    private VehicleNet net;
    /** player -> the vehicle whose parts they see with the riders' glide */
    private final Map<UUID, Long> glideOf = new HashMap<>();
    private BukkitTask task;
    private long ticks;
    private boolean spawnSoon;
    /** 탈것의 느낌: load and slope, dust, lamps, engine start / stop, springs, effort (vehicle_feel.yml) */
    final VehicleFeelView feel = new VehicleFeelView(this);
    final VehicleDress dress = new VehicleDress(this);
    final VehicleTuner tuner = new VehicleTuner(this);
    /** 시승 (the donation shop's car previews) */
    private final TestDrives testDrives = new TestDrives(this);
    /** look-alike copies only drawn (the economy server's 기사 on the 국도): {@link #spawnGhost} */
    private final VehicleGhosts ghosts = new VehicleGhosts(this);
    /** 특별 탈것: bouncing, hovering, bucking, ... (vehicles_fun.yml fun:) */
    final FunView funView = new FunView(this);

    /** config.yml vehicles.* */
    record Settings(double maxSpeed, int smoothing, float viewRange, boolean culling, int saveTicks, boolean sirenSound, String sirenKey,
                    float sirenVolume, float pitchHigh, float pitchLow, int sirenInterval, int flashTicks, boolean customHorn,
                    VehicleSounds.HornRules horn, boolean engine, double engineVolume, double yawOffset) {}

    /** The longest hold the horn clips cover (tools/assetgen/sounds.py HORN_HOLD), seconds. */
    static final double HORN_CLIP_SECONDS = 5.0;

    @Override
    public String id() {
        return "vehicles";
    }

    @Override
    public void enable(STSVPlugin plugin) {
        this.plugin = plugin;
        settings = settings();
        feel.load(plugin);
        store = new VehicleStore(plugin.db());
        store.init();
        jigeStore = new JigeStore(plugin.db());
        jigeStore.init();
        ledger = new VehicleLedger(plugin, store, jigeStore);
        for (VehicleStore.Row r : store.placed()) if (r.pos() != null) parked.put(r.id(), r);
        away.clear();
        for (VehicleStore.Row r : store.awayRows()) away.put(r.id(), new ParkedLoad(r, decode(r.cargo())));
        trains = new TrainStore(plugin.db());
        trains.init();
        trainSaved.putAll(trains.all());
        trailerStore = new TrailerStore(plugin.db());
        trailerStore.init();
        trailers.clear();
        trailers.putAll(trailerStore.all());
        semiSpecs.clear();
        tripStore = new VehicleTripStore(plugin.db());
        tripStore.init();
        trips.putAll(tripStore.all());
        for (VehicleStore.Grant g : store.grants()) grants.computeIfAbsent(g.owner(), k -> new LinkedHashMap<>()).put(g.player(), g.playerName());
        tools = new VehicleTools(this, plugin);
        net = new VehicleNet(plugin.getLogger());
        tuner.enable(plugin);
        testDrives.enable(plugin);
        tuner.load();
        // a plugin reload while someone pulled: nobody pulls now
        for (Player p : Bukkit.getOnlinePlayers()) PullSpeed.remove(p.getAttribute(Attribute.MOVEMENT_SPEED));
        VehicleFeelView.viewOffAll();
        // a plugin reload: the last run's entities (never saved, so only ever after a reload in the same run)
        for (World w : Bukkit.getWorlds()) for (Entity e : w.getEntities()) if (isVehiclePart(e) || feel.marks.isMark(e)) e.remove();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        ledger.start();
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(), 1L, 1L);
        plugin.admin().add(ADMIN_OWNER, "탈것", "목록 [플레이어] | 숨김 [플레이어] | 회수 <번호> | 삭제 <번호> | 제거 [반경] | 정리",
                "탈것 목록 / 사라진 것으로 보이는 탈것 / 주인에게 아이템으로 돌려주기 / 한 대 지우기 / 주변 탈것 지우기 / 없어진 아이템 숨기기", this::command,
                (s, a) -> a.length == 1 ? List.of("목록", "숨김", "회수", "삭제", "제거", "정리")
                        : a.length == 2 && a[0].equals("제거") ? List.of("8", "16", "32")
                        : a.length == 2 && (a[0].equals("목록") || a[0].equals("숨김")) ? dev.stsv.core.nickname.Names.complete(s, a[1]) : List.of());
        plugin.admin().add(ADMIN_OWNER, "굴착", "화물역 [지우기]", "굴착 차량이 건축월드로 올 때 도착하는 광산 화물역을 지금 선 자리 · 보는 방향으로 정함 / 없앰 (없으면 건축월드 스폰)",
                this::drillCommand, (s, a) -> a.length == 1 ? List.of("화물역") : a.length == 2 ? List.of("지우기") : List.of());
        plugin.admin().report("STSV 탈것", (s, a) -> s.sendMessage(Lang.mm("vehicle.report", "live", live.size(), "parked", parked.size(),
                "seats", net.directSeats() ? "직접 " + net.directMoves.get() + " / 텔레포트 " + net.teleportMoves.get() : "텔레포트 (직접 이동 꺼짐)",
                "glide", net.riderGlide() ? "켬 (" + net.rewritten.get() + ")" : "꺼짐")));
        org.bukkit.command.PluginCommand command = plugin.getCommand("탈것");
        if (command != null) {
            VehicleCommand c = new VehicleCommand(this);
            command.setExecutor(c);
            command.setTabCompleter(c);
        }
        spawnSoon = true;
        // once every plugin has loaded its worlds (the first tick): vehicles left in a world that is no more go home
        Bukkit.getScheduler().runTask(plugin, this::returnStranded);
        plugin.getLogger().info("탈것 " + parked.size() + "대 (청크를 불러오면 보임)");
    }

    @Override
    public void reload() {
        settings = settings();
        feel.load(plugin);
        tuner.load();
        weightEpoch++;
        tools.load();
        // the item files may have changed: the shown vehicles take their new settings (parts again, riders stay)
        semiSpecs.clear();
        for (LiveVehicle v : List.copyOf(live.values())) {
            Optional<CustomItem> item = plugin.content().item(v.item.key().asString()).filter(CustomItem::isVehicle);
            if (item.isEmpty()) continue;
            quiet(v, false);   // its sounds stop under the keys they were started with
            syncCargo(v);
            ItemStack[] cargo = v.cargo;
            v.item = item.get();
            if (v.seats.length != v.item.vehicle().seats().size()) {
                for (int i = 0; i < v.seats.length; i++) leave(v, i);
                v.seats = new LiveVehicle.Seat[v.item.vehicle().seats().size()];
                v.seatSince = new long[v.seats.length];
            }
            if (v.puller != null && !v.item.vehicle().pulled()) release(v, null);
            v.spec = specFor(v.item, v.id);
            v.cargo = resized(cargo, v.spec);
            removeParts(v, false);
            v.train = v.spec.train() == null ? null
                    : new TrainView(v.spec.train(), TrainPhysics.restore(v.st, v.spec.train(), v.train == null ? null : v.train.units));
            weighed(v);
            v.stage = stageOf(v);
            tools.attach(v);
            spawnParts(v);
        }
    }

    @Override
    public void disable() {
        testDrives.disable();
        ghosts.removeAll();
        for (LiveVehicle v : List.copyOf(live.values())) {
            release(v, null);
            despawn(v, true);
        }
        if (task != null) task.cancel();
        if (net != null) net.forgetAll();
        glideOf.clear();
        feel.marks.clear();
        if (ledger != null) ledger.stop();
        tuner.disable();
        plugin.admin().removeAll("STSV 탈것");
        HandlerList.unregisterAll(this);
    }

    private Settings settings() {
        return new Settings(Math.max(1, plugin.getConfig().getDouble("vehicles.max-speed")),
                Math.clamp(plugin.getConfig().getInt("vehicles.smoothing-ticks"), 1, 5),
                (float) (Math.max(16, plugin.getConfig().getDouble("vehicles.view-distance")) / 64.0),
                plugin.getConfig().getBoolean("display.frustum-culling"),
                Math.max(20, (int) Math.round(plugin.getConfig().getDouble("vehicles.save-seconds") * 20)),
                plugin.getConfig().getBoolean("vehicles.siren.sound-enabled"), plugin.getConfig().getString("vehicles.siren.sound"),
                (float) plugin.getConfig().getDouble("vehicles.siren.volume"), (float) plugin.getConfig().getDouble("vehicles.siren.pitch-high"),
                (float) plugin.getConfig().getDouble("vehicles.siren.pitch-low"), Math.max(2, plugin.getConfig().getInt("vehicles.siren.interval")),
                Math.max(1, plugin.getConfig().getInt("vehicles.siren.flash-ticks")), plugin.getConfig().getBoolean("vehicles.horn.custom-sound"),
                new VehicleSounds.HornRules(Math.clamp(plugin.getConfig().getInt("vehicles.horn.min-ticks"), 1, 20),
                        (int) Math.round(Math.clamp(plugin.getConfig().getDouble("vehicles.horn.max-hold-seconds"), 0.5, HORN_CLIP_SECONDS) * 20),
                        Math.clamp(plugin.getConfig().getInt("vehicles.horn.cooldown"), 0, 200)),
                plugin.getConfig().getBoolean("vehicles.engine.enabled"),
                Math.clamp(plugin.getConfig().getDouble("vehicles.engine.volume"), 0, 2),
                plugin.getConfig().getDouble("furniture.display-yaw-offset"));
    }

    // ------------------------------------------------------------------------------------------
    // API for content plugins
    // ------------------------------------------------------------------------------------------

    /**
     * Who besides the owner (and admins) may drive a vehicle and open its bed: (owner, player) -> true. The economy server
     * says: the people of the owner's land. null = nobody.
     */
    public void trust(BiPredicate<UUID, UUID> trust) {
        this.trust = trust;
    }

    /**
     * Where a vehicle an admin sends back goes: (owner, item) -> into their inventory or a mailbox (the economy server's
     * 우편함). null = the core gives it to them when they are online with room (on their next join otherwise).
     */
    public void mailbox(BiConsumer<UUID, ItemStack> mailbox) {
        this.mailbox = mailbox;
    }

    /** The mailbox hook (the 지게's 회수 sends its new item there too: JigeModule), or null. */
    BiConsumer<UUID, ItemStack> mailboxHook() {
        return mailbox;
    }

    /**
     * 적재 무게: what an item (a whole stack) weighs (the economy server: weights.yml). With it, a bed takes no more than its
     * vehicle's payload ({@link VehicleSpec.Cargo#payload}, {@link CargoGuard}) and its view shows the weight. null = no limit.
     */
    public void cargoWeight(java.util.function.ToDoubleFunction<ItemStack> weight) {
        this.cargoWeight = weight;
        weightEpoch++;
        restage();
    }

    /** What stacks weigh changed (the content plugin read its weights again): every bed is weighed again when next asked. */
    public void weightsChanged() {
        weightEpoch++;
        restage();
    }

    /**
     * 탈것의 느낌 of a vehicle (or a 지게) by its item ("ns:id"): its power, effort and lamps (vehicle_feel.yml); without its
     * own, a plain one of this power.
     */
    public VehicleFeel.Spec feel(String itemKey, VehicleFeel.Power fallback) {
        return feel.spec(itemKey, fallback);
    }

    /** The share of its payload a vehicle carries now, 0..1 (by weight; with nothing weighed: by the slots used). */
    double loadShare(LiveVehicle v) {
        if (v.cargo == null || v.spec.cargo() == null) return 0;
        if (cargoWeight == null) return Math.min(1, (double) v.cargoUsed() / Math.max(1, v.spec.cargo().slots()));
        return VehicleFeel.share(v.weights.total(v.cargo, this::weightOf, weightEpoch), payload(v));
    }

    /** What a stack weighs (0 without a weight hook). */
    public double weightOf(ItemStack it) {
        java.util.function.ToDoubleFunction<ItemStack> w = cargoWeight;
        if (w == null || it == null || it.isEmpty()) return 0;
        try {
            return Math.max(0, w.applyAsDouble(it));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /**
     * 국도: a top-speed factor by the block under a driven vehicle's centre (1 = none; the economy server: 1.2 on its road
     * surface). Never over vehicles.max-speed. null = none.
     */
    public void surfaceBonus(java.util.function.ToDoubleFunction<Block> bonus) {
        this.surfaceBonus = bonus;
    }

    /**
     * 하역장: a sneak + right-click on a bed asks this first (player, the load); true = handled (the economy server opens its
     * dock sale menu at a dock), false = the bed opens as usual. null = beds always open.
     */
    public void cargoClick(BiPredicate<Player, Hauled> click) {
        this.cargoClick = click;
    }

    /**
     * 출발 터미널: an inspected load is sealed until it is sold at its dock or its trip is cancelled. Given a load's id
     * ({@link Hauled#id}: a vehicle's, a 지게's negated), this says why it cannot be opened now, or null (it can). null = no
     * seals.
     */
    public void cargoSeal(java.util.function.LongFunction<net.kyori.adventure.text.Component> seal) {
        this.cargoSeal = seal;
    }

    /**
     * 출발 터미널: told a load's id ({@link Hauled#id}) when its trip was broken off, not just started again by a change
     * (a 지게's wearer teleported or changed worlds: the load skipped the road). The economy server voids its seal at once.
     * null = nobody listens.
     */
    public void tripBroken(java.util.function.LongConsumer broken) {
        this.tripBroken = broken;
    }

    /** A load's trip was broken off ({@link #tripBroken}). */
    void broken(long id) {
        java.util.function.LongConsumer b = tripBroken;
        if (b == null) return;
        try {
            b.accept(id);
        } catch (RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "[탈것] 운송 무효 처리 실패", ex);
        }
    }

    /** Why this load is sealed now (a message), or null. */
    public net.kyori.adventure.text.Component sealed(long id) {
        java.util.function.LongFunction<net.kyori.adventure.text.Component> s = cargoSeal;
        if (s == null) return null;
        try {
            return s.apply(id);
        } catch (RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "[탈것] 봉인 확인 실패", ex);
            return null;
        }
    }

    /** The dock hook (the 지게 asks it too: JigeModule). */
    java.util.function.BiPredicate<Player, Hauled> cargoClickHook() {
        return cargoClick;
    }

    /** Are there weights (a content plugin set {@link #cargoWeight})? */
    public boolean weighs() {
        return cargoWeight != null;
    }

    /** A shown vehicle's load (null: not shown now, or no bed). */
    public Hauled hauled(long id) {
        LiveVehicle v = live.get(id);
        return v == null || v.spec.cargo() == null ? null : hauled(v);
    }

    /** The loads of the shown vehicles with a bed that have a unit within radius of a place (any unit of a train). */
    public List<Hauled> hauledNear(Location at, double radius) {
        List<Hauled> out = new ArrayList<>();
        double r2 = radius * radius;
        for (LiveVehicle v : live.values()) {
            if (v.spec.cargo() == null || v.driven || !v.world.equals(at.getWorld()) || busy.contains(v.id)) continue;
            // by where its units stand first: only those near are made into a Hauled (its bed copied, weighed)
            if (near(v.st, v.train == null ? null : v.train.units, at.getX(), at.getZ(), r2)) out.add(hauled(v));
        }
        return out;
    }

    /** Is any unit (the vehicle, then a train's towed units: {@link Hauled#points}) within r2 (squared, x and z) of (x, z)? */
    static boolean near(VehiclePhysics.State st, List<VehiclePhysics.State> units, double x, double z, double r2) {
        double dx = st.x - x, dz = st.z - z;
        if (dx * dx + dz * dz <= r2) return true;
        if (units != null) {
            for (VehiclePhysics.State u : units) {
                dx = u.x - x;
                dz = u.z - z;
                if (dx * dx + dz * dz <= r2) return true;
            }
        }
        return false;
    }

    private Hauled hauled(LiveVehicle v) {
        syncCargo(v);
        List<double[]> points = new ArrayList<>();
        points.add(new double[]{v.st.x, v.st.y, v.st.z});
        if (v.train != null) for (VehiclePhysics.State u : v.train.units) points.add(new double[]{u.x, u.y, u.z});
        ItemStack[] copy = new ItemStack[v.cargo == null ? 0 : v.cargo.length];
        for (int i = 0; i < copy.length; i++) copy[i] = v.cargo[i] == null || v.cargo[i].isEmpty() ? null : v.cargo[i].clone();
        return new Hauled(v.id, v.item.key().asString(), Text.plain(label(v.item)), v.owner, v.ownerName, v.world, List.copyOf(points),
                trip(v).snapshot(), copy, payload(v), v.weights.total(v.cargo, this::weightOf, weightEpoch), v.cargoVersion,
                v.st.speed != 0 || v.puller != null);
    }

    /** May this player use a vehicle's bed (owner, allowed with /탈것 권한, the owner's land, an admin)? */
    public boolean mayUse(Player p, long id) {
        LiveVehicle v = live.get(id);
        return v != null && mayDrive(v, p);
    }

    /** Opens a shown vehicle's bed for a player as a sneak + right-click would, without asking {@link #cargoClick}. */
    public void openBed(Player p, long id) {
        LiveVehicle v = live.get(id);
        if (v != null && v.spec.cargo() != null && !busy.contains(id)) openCargo(v, p, 0);
    }

    /**
     * Closes this load's open view (a vehicle's bed, whoever has it open; a 지게's, on its wearer), what was done in it
     * stored first. 출발 터미널: done before sealing, so nobody keeps taking things out of a sealed load through a view
     * opened before; the load's {@link Hauled#version} afterwards tells whether it changed meanwhile.
     */
    public void closeLoad(long id) {
        if (id < 0) {
            plugin.modules().get("jige", JigeModule.class).ifPresent(j -> j.closeView(-id));
            return;
        }
        LiveVehicle v = live.get(id);
        if (v != null) closeCargo(v);
    }

    /**
     * Takes things out of a shown vehicle's bed (a dock sale): the slots `take` picks, only if the bed is still as it was at
     * `version` (else null and nothing changes). An open bed view is closed first. The load changed: its trip starts again here.
     */
    public List<ItemStack> unload(long id, long version, java.util.function.IntPredicate take) {
        LiveVehicle v = live.get(id);
        if (v == null || v.cargo == null || busy.contains(id)) return null;
        closeCargo(v);
        if (v.cargoVersion != version) return null;
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < v.cargo.length; i++) {
            if (v.cargo[i] == null || !take.test(i)) continue;
            out.add(v.cargo[i]);
            v.cargo[i] = null;
        }
        if (!out.isEmpty()) {
            cargoChanged(v, true);
            flushCargo(v);   // a sale: what was sold is out of the bed in the database before it is paid (never both)
        }
        return out;
    }

    /**
     * The trip of a vehicle (one shown before trips were kept starts where it stands, now). A new one is saved at once: a
     * load inspected and sealed on it (출발 터미널) carries its start time, and a crash before the next save would make it
     * start again at another time (the seal void).
     */
    private VehicleTrip trip(LiveVehicle v) {
        VehicleTrip t = trips.get(v.id);
        if (t == null) {
            t = VehicleTrip.start(v.world.getName(), v.st.x, v.st.z, System.currentTimeMillis());
            trips.put(v.id, t);
            saveTrip(v.id);
        }
        return t;
    }

    private void saveTrip(long id) {
        if (id < 0) return;   // a temporary vehicle (spawnTemporary): nothing of it is kept
        VehicleTrip t = trips.get(id);
        if (t == null || !t.dirty) return;
        t.dirty = false;
        tripStore.save(id, t.snapshot());
    }

    /**
     * The bed changed: its version moves on, it is saved soon ({@link CargoSave}: on closing its view, within 2 s, when
     * hidden or put away), its load shows; contents = things came or went (the trip starts again).
     */
    private void cargoChanged(LiveVehicle v, boolean contents) {
        v.cargoVersion++;
        v.cargoSave.changed(ticks);
        if (contents) {
            trip(v).reset(v.world.getName(), v.st.x, v.st.z, System.currentTimeMillis());
            saveTrip(v.id);
        }
        int stage = stageOf(v);
        if (stage != v.stage) {
            v.stage = stage;
            if (v.load != null) v.load.setItemStack(model(stageModel(v)));
        }
        if (v.train != null) v.train.loads(v.cargo);
    }

    /** The bed into the database now if it changed since last saved (encoded once; never when it did not change). */
    private void flushCargo(LiveVehicle v) {
        if (v.temporary || !v.cargoSave.dirty(v.cargoVersion)) return;
        byte[] bytes = encode(v.cargo);
        v.cargoBytes = bytes;
        v.cargoSave.saved(v.cargoVersion);
        store.cargo(v.id, bytes, System.currentTimeMillis());
    }

    /**
     * What a bed weighs now, its open page as the view shows it (a click not yet stored): the other slots as remembered
     * ({@link WeightCache}, weighed again only when changed), summed in slot order as weighing every slot would.
     */
    private double weightNow(LiveVehicle v) {
        if (v.cargo == null) return 0;
        Inventory inv = v.cargoInv;
        double sum = 0;
        for (int i = 0; i < v.cargo.length; i++) {
            int slot = i - v.cargoPage * CargoPages.PAGE;
            if (inv != null && slot >= 0 && slot < CargoPages.PAGE) sum += weightOf(slot < prev(inv) ? inv.getItem(slot) : null);
            else sum += v.weights.weight(v.cargo, i, this::weightOf, weightEpoch);
        }
        return sum;
    }

    /** The bed's view: how full (slots) and, with weights, how heavy. */
    private ItemStack infoButton(LiveVehicle v) {
        String lore = cargoWeight == null ? null : Lang.raw("vehicle.cargo-weight", "weight", CargoWeights.format(weightNow(v)),
                "payload", CargoWeights.format(payload(v)));
        return button(Material.CHEST, Lang.raw("vehicle.cargo-info", "used", v.cargoUsed(), "slots", v.spec.cargo().slots()), lore);
    }

    /** Refuses what would carry the vehicle past its payload (a flash and a low note). */
    private void tooHeavy(LiveVehicle v, Player p, double now, double adding) {
        refuse(p, Lang.mm("vehicle.cargo-too-heavy", "weight", CargoWeights.format(now), "payload", CargoWeights.format(payload(v)),
                "adding", CargoWeights.format(adding), "left", CargoWeights.format(Math.max(0, payload(v) - now))));
    }

    /** 국도: the top-speed factor of the block under the vehicle (1 without a hook). */
    /**
     * A plugin's bonus for a player (the economy's 장신구: "speed" for the vehicle they drive, "payload" for the vehicles they own),
     * 0 for none. Fractions: 0.25 = +25%.
     */
    private java.util.function.BiFunction<java.util.UUID, String, Double> bonuses = (u, k) -> 0.0;

    public void bonuses(java.util.function.BiFunction<java.util.UUID, String, Double> f) {
        bonuses = f == null ? (u, k) -> 0.0 : f;
    }

    private double driverBonus(Player driver, String key) {
        if (driver == null) return 0;
        Double b = bonuses.apply(driver.getUniqueId(), key);
        return b == null ? 0 : Math.max(0, b);
    }

    /** A vehicle's payload: its own, plus its owner's bonus (장신구 짐 더 싣기). */
    public double payload(LiveVehicle v) {
        Double b = v.owner == null ? null : bonuses.apply(v.owner, "payload");
        return v.spec.cargo().payload() * (1 + (b == null ? 0 : Math.max(0, b)));
    }

    private double roadBonus(LiveVehicle v) {
        java.util.function.ToDoubleFunction<Block> b = surfaceBonus;
        if (b == null) return 1;
        int x = (int) Math.floor(v.st.x), y = (int) Math.floor(v.st.y - 0.1), z = (int) Math.floor(v.st.z);
        if (!v.world.isChunkLoaded(x >> 4, z >> 4)) return 1;
        try {
            return Math.clamp(b.applyAsDouble(v.world.getBlockAt(x, y, z)), 1, 2);
        } catch (RuntimeException e) {
            return 1;
        }
    }

    /** A sneak + right-click on a vehicle's bed: the content plugin's turn first (a dock), else the bed opens. */
    private void bedClick(LiveVehicle v, Player p, int page) {
        if (v.tool != null && mayDrive(v, p) && v.st.speed == 0) tools.bedOpened(v);   // 탑차: its roller door rolls up
        BiPredicate<Player, Hauled> c = cargoClick;
        if (c != null && v.spec.cargo() != null) {
            try {
                if (c.test(p, hauled(v))) return;
            } catch (RuntimeException ex) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "[탈것] 짐칸 클릭 처리 실패", ex);
            }
        }
        openCargo(v, p, page);
    }

    /** Is this entity part of a vehicle (body, wheel, click box, seat)? Land protection lets everyone touch these. */
    public static boolean isVehiclePart(Entity e) {
        return e != null && e.getPersistentDataContainer().has(PART, PersistentDataType.LONG);
    }

    private static Long partOf(Entity e) {
        return e == null ? null : e.getPersistentDataContainer().get(PART, PersistentDataType.LONG);
    }

    private boolean trusted(UUID owner, UUID player) {
        BiPredicate<UUID, UUID> t = trust;
        try {
            return t != null && t.test(owner, player);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean admin(Player p) {
        return p.hasPermission("stsv.admin");
    }

    /** The owner allowed this player (/탈것 권한). */
    boolean granted(UUID owner, UUID player) {
        Map<UUID, String> g = grants.get(owner);
        return g != null && g.containsKey(player);
    }

    /** Whether a player may drive this vehicle, pull it and open its bed (VehicleAccess). */
    private boolean mayDrive(LiveVehicle v, Player p) {
        UUID id = p.getUniqueId();
        return VehicleAccess.mayDrive(v.owner, id, admin(p), trusted(v.owner, id), granted(v.owner, id));
    }

    // ------------------------------------------------------------------------------------------
    // /탈것 권한 (VehicleCommand): who else may drive, pull and open the beds of an owner's vehicles
    // ------------------------------------------------------------------------------------------

    /** The most players one owner may allow. */
    static final int MAX_GRANTS = 45;

    /** The players an owner allowed (player -> their name when allowed), oldest first. */
    Map<UUID, String> grantsOf(UUID owner) {
        Map<UUID, String> g = grants.get(owner);
        return g == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(g));
    }

    /** Allows a player (saved first; then = true when newly allowed, on the main thread; null = the database failed). */
    void grant(UUID owner, UUID player, String name, java.util.function.Consumer<Boolean> then) {
        store.grant(owner, player, name, System.currentTimeMillis()).whenComplete((added, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (err != null) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "[탈것] 권한 저장 실패", err);
                then.accept(null);
                return;
            }
            grants.computeIfAbsent(owner, k -> new LinkedHashMap<>()).put(player, name);
            then.accept(added);
        }));
    }

    /**
     * Takes a permission back (then = true when it was there; null = the database failed). Whoever loses it right now is
     * let out of what they use: the handles of a cart, the driver's seat (they step out), an open bed.
     */
    void revoke(UUID owner, UUID player, java.util.function.Consumer<Boolean> then) {
        store.revoke(owner, player).whenComplete((removed, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (err != null) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "[탈것] 권한 취소 실패", err);
                then.accept(null);
                return;
            }
            Map<UUID, String> g = grants.get(owner);
            if (g != null) {
                g.remove(player);
                if (g.isEmpty()) grants.remove(owner);
            }
            Player p = Bukkit.getPlayer(player);
            if (p != null) {
                for (LiveVehicle v : List.copyOf(live.values())) {
                    if (!v.owner.equals(owner) || mayDrive(v, p)) continue;
                    if (player.equals(v.puller)) release(v, "vehicle.grant-lost");
                    if (v.seatOf(p) == 0) {
                        leave(v, 0);
                        p.sendMessage(Lang.msg("vehicle.grant-lost"));
                    }
                    if (player.equals(v.cargoViewer)) closeCargo(v);
                }
            }
            then.accept(removed);
        }));
    }

    // ------------------------------------------------------------------------------------------
    // Items
    // ------------------------------------------------------------------------------------------

    /** The item of a vehicle with its identity (id, token), its owner (귀속) and number in its lore. */
    ItemStack itemFor(CustomItem item, long id, long token, UUID owner, String ownerName) {
        ItemStack it = item.create(1);
        it.editMeta(m -> {
            m.getPersistentDataContainer().set(ITEM_ID, PersistentDataType.LONG, id);
            m.getPersistentDataContainer().set(ITEM_TOKEN, PersistentDataType.LONG, token);
            List<Component> lore = m.hasLore() ? new ArrayList<>(m.lore()) : new ArrayList<>();
            lore.add(Lang.item("vehicle.item-number", "id", id));
            m.lore(lore);
        });
        stampOwner(it, owner, ownerName);
        return it;
    }

    /** Binds an item to its owner (귀속): their uuid and name on it, and a line in its lore. */
    static void stampOwner(ItemStack it, UUID owner, String ownerName) {
        if (owner == null) return;
        String name = ownerName == null ? "?" : ownerName;
        it.editMeta(m -> {
            m.getPersistentDataContainer().set(ITEM_OWNER, PersistentDataType.STRING, owner.toString());
            m.getPersistentDataContainer().set(ITEM_OWNER_NAME, PersistentDataType.STRING, name);
            List<Component> lore = m.hasLore() ? new ArrayList<>(m.lore()) : new ArrayList<>();
            lore.add(Lang.item("vehicle.item-owner", "owner", name));
            m.lore(lore);
        });
    }

    /** The owner an item is bound to (null = not bound: an admin-made item, or an item from before items carried it). */
    static UUID boundOwner(ItemStack it) {
        if (it == null || it.isEmpty()) return null;
        String s = it.getPersistentDataContainer().get(ITEM_OWNER, PersistentDataType.STRING);
        try {
            return s == null ? null : UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static String boundOwnerName(ItemStack it) {
        if (it == null || it.isEmpty()) return null;
        return it.getPersistentDataContainer().get(ITEM_OWNER_NAME, PersistentDataType.STRING);
    }

    /** Is this a vehicle item or a 지게 item (both bound to their owner: never traded, only given with /탈것 양도)? */
    public boolean isVehicleItem(ItemStack it) {
        if (it == null || it.isEmpty()) return false;
        if (plugin.content().itemOf(it).filter(CustomItem::isVehicle).isPresent()) return true;
        JigeModule j = jige;
        return j != null && j.isJige(it);
    }

    /**
     * May this stack not change hands by trading (the market, auctions, a trade window)? A vehicle or 지게 item (bound to
     * its owner: given only with /탈것 양도), or a shulker box or bundle holding one.
     */
    public boolean noTrade(ItemStack it) {
        return isVehicleItem(it) || VehicleLedger.tracked(it);
    }

    /**
     * Binds a vehicle or 지게 item to a player (귀속): a shop sells it to the buyer, and from then on only they place (or
     * wear) it, whoever holds it; /탈것 양도 gives it to someone else. An item already bound, or already a vehicle with a
     * number (its owner is kept with it), stays as it is; anything else is left alone.
     */
    public void bind(ItemStack it, UUID owner, String ownerName) {
        if (owner == null || !isVehicleItem(it) || boundOwner(it) != null || idOf(it) > 0 || JigeModule.idOf(it) > 0) return;
        stampOwner(it, owner, ownerName);
    }

    /**
     * {@link #bind} for a vehicle item that comes already tuned (a reward): besides its owner, the item carries a paint, a
     * wheel design and an underglow of the tuning shop (each null: stock), and the vehicle it becomes the first time it is
     * placed has that look from the start, kept like a look bought in the shop (its owner may change it there). Ids the
     * tuning file does not offer this vehicle are ignored (the rest still applies). An item that already is a vehicle
     * with a number keeps the look it has; anything that is not a vehicle item is left alone.
     *
     * @return the look that was written on the item ("paint=wine;wheel=gold;underglow=cyan"; "" when none of it applied)
     */
    public String bindTuned(ItemStack it, UUID owner, String ownerName, String paint, String wheel, String underglow) {
        if (it == null || it.isEmpty() || idOf(it) > 0) return "";
        CustomItem item = plugin.content().itemOf(it).filter(CustomItem::isVehicle).orElse(null);
        if (item == null) return "";
        String look = tuner.preset(item, paint, wheel, underglow).encode();
        if (!look.isEmpty()) it.editMeta(m -> m.getPersistentDataContainer().set(ITEM_TUNED, PersistentDataType.STRING, look));
        bind(it, owner, ownerName);
        return look;
    }

    /** The look a not yet placed item comes in ({@link #bindTuned}); NONE without one. */
    static VehicleTuning.Custom tunedLook(ItemStack it) {
        if (it == null || it.isEmpty()) return VehicleTuning.Custom.NONE;
        return VehicleTuning.Custom.decode(it.getPersistentDataContainer().get(ITEM_TUNED, PersistentDataType.STRING));
    }

    /** The 지게 module tells it is there (null: it stops). */
    void jige(JigeModule j) {
        this.jige = j;
    }

    /** Where vehicle and 지게 items are (the 지게 module reads it too). */
    VehicleLedger ledger() {
        return ledger;
    }

    /**
     * True while a vehicle's placing asks the protection plugins with place events (one per cell it takes): a land
     * plugin may answer vehicles with its own rule (the economy server: anywhere but another's land and the server's).
     */
    public boolean placingVehicle() {
        return placing;
    }

    /** Whether a player may use (drive, pull, open, wear) something of this owner's: VehicleAccess. */
    boolean mayUse(UUID owner, Player p) {
        UUID id = p.getUniqueId();
        return VehicleAccess.mayDrive(owner, id, admin(p), trusted(owner, id), granted(owner, id));
    }

    private static long idOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return 0;
        Long v = it.getItemMeta().getPersistentDataContainer().get(ITEM_ID, PersistentDataType.LONG);
        return v == null ? 0 : v;
    }

    private static long tokenOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return 0;
        Long v = it.getItemMeta().getPersistentDataContainer().get(ITEM_TOKEN, PersistentDataType.LONG);
        return v == null ? 0 : v;
    }

    private static long newToken() {
        long t;
        do t = RANDOM.nextLong(); while (t == 0);
        return t;
    }

    /** The item's name as MiniMessage (content names are trusted text), for messages. */
    static String label(CustomItem item) {
        return item.name() == null ? item.key().getKey() : item.name();
    }

    private static boolean room(Player p) {
        return p.getInventory().firstEmpty() >= 0;
    }

    // ------------------------------------------------------------------------------------------
    // Placing
    // ------------------------------------------------------------------------------------------

    @SuppressWarnings("deprecation") // isInteractable is approximate but has no replacement; furniture uses it too
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() == Action.RIGHT_CLICK_AIR && e.getHand() != null) {
            // a boat is put on the water, which the client clicks through (in the air, or at the bottom under it)
            Player p = e.getPlayer();
            ItemStack hand = p.getInventory().getItem(e.getHand());
            Optional<CustomItem> duck = plugin.content().itemOf(hand)
                    .filter(i -> i.isVehicle() && i.vehicle().fun() != null && i.vehicle().fun().amphibious() != null);
            if (duck.isPresent()) {
                // 장난감 오리: put on the water looked at (the client clicks through it), like a boat
                e.setCancelled(true);
                org.bukkit.util.RayTraceResult hit = p.rayTraceBlocks(6, org.bukkit.FluidCollisionMode.ALWAYS);
                if (hit != null && hit.getHitBlock() != null && hit.getHitBlock().getType() == Material.WATER
                        && (e.getHand() == EquipmentSlot.HAND || e.getHand() == EquipmentSlot.OFF_HAND) && !p.isInsideVehicle() && click(p)
                        && mayPlaceItem(p, hand)) place(p, duck.get(), hand, e.getHand(), hit.getHitBlock(), BlockFace.UP);
                return;
            }
            Optional<CustomItem> boat = plugin.content().itemOf(hand).filter(i -> i.isVehicle() && i.vehicle().floats());
            if (boat.isEmpty()) return;
            e.setCancelled(true);
            if ((e.getHand() == EquipmentSlot.HAND || e.getHand() == EquipmentSlot.OFF_HAND) && !p.isInsideVehicle() && click(p)
                    && mayPlaceItem(p, hand)) {
                launch(p, boat.get(), hand, e.getHand());
            }
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() == null || e.getClickedBlock() == null) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItem(e.getHand());
        Optional<CustomItem> item = plugin.content().itemOf(hand).filter(CustomItem::isVehicle);
        if (item.isEmpty()) return;
        Block clicked = e.getClickedBlock();
        if (clicked.getType().asBlockType().isInteractable() && !p.isSneaking()) return;   // let doors and chests open
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND && e.getHand() != EquipmentSlot.OFF_HAND) return;
        if (p.isInsideVehicle() || !click(p) || !mayPlaceItem(p, hand)) return;
        if (item.get().vehicle().floats()) launch(p, item.get(), hand, e.getHand());
        else place(p, item.get(), hand, e.getHand(), clicked, e.getBlockFace());
    }

    /** Only its owner (or an admin) places a bound item (귀속); anyone else is told whose it is. */
    private boolean mayPlaceItem(Player p, ItemStack hand) {
        UUID owner = boundOwner(hand);
        if (VehicleOwnership.mayPlace(owner, p.getUniqueId(), admin(p))) return true;
        String name = boundOwnerName(hand);
        refuse(p, Lang.mm("vehicle.not-yours", "owner", name == null ? "?" : name));
        return false;
    }

    /** One action per 6 ticks (a right-click can arrive twice). */
    private boolean click(Player p) {
        long now = ticks;
        Long last = lastClick.get(p.getUniqueId());
        if (last != null && now - last < 6) return false;
        lastClick.put(p.getUniqueId(), now);
        return true;
    }

    private void place(Player p, CustomItem item, ItemStack hand, EquipmentSlot slot, Block clicked, BlockFace face) {
        VehicleSpec s = item.vehicle();
        World w = clicked.getWorld();
        Block base = clicked.isReplaceable() ? clicked : clicked.getRelative(face);
        // (a 특별 탈것 that floats over water or on it stands on the water's surface: FunView#terrain)
        VehiclePhysics.Terrain terrain = FunView.terrain(s, new WorldTerrain(w));
        // a car faces where the player looks; a cart turns its handles towards them (ready to take)
        float yaw = VehiclePhysics.wrap(p.getYaw() + (s.pulled() ? 180 : 0));
        VehiclePhysics.State st = new VehiclePhysics.State(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, yaw);
        // on the ground under the spot (a slab, a carpet, a step down); on the water for the duck
        if (s.fun() != null && s.fun().amphibious() != null && base.getType() == Material.WATER) st.y = base.getY() + 1;
        st.y += VehiclePhysics.collide(VehiclePhysics.footprint(st.x, st.y, st.z, st.yaw, s), 0, -1.5, 0, terrain)[1];
        if (VehiclePhysics.collides(st.x, st.y, st.z, st.yaw, s, terrain) || VehiclePhysics.hazard(st.x, st.y, st.z, st.yaw, s, terrain)
                || st.y < w.getMinHeight()) {
            refuse(p, Lang.mm("vehicle.no-room", "length", fmt(s.length()), "width", fmt(s.width())));
            return;
        }
        // an articulated vehicle: its towed units laid out straight behind it, each on the ground there (TrainPhysics)
        List<VehiclePhysics.State> units = s.train() == null ? List.of() : TrainPhysics.straight(st, s.train());
        if (s.train() != null && !TrainPhysics.fits(units, s.train(), terrain)) {
            refuse(p, Lang.mm("vehicle.no-room", "length", fmt(s.train().reach() + s.length() / 2), "width", fmt(s.width())));
            return;
        }
        // the land's and the build world's rules, as for a block in every cell it takes (asked like furniture asks)
        Set<Block> cells = new LinkedHashSet<>();
        List<double[]> squares = new ArrayList<>(VehiclePhysics.footprint(st.x, st.y, st.z, st.yaw, s));
        for (int i = 0; i < units.size(); i++) squares.addAll(TrainPhysics.footprint(units.get(i), s.train().trailers().get(i)));
        for (double[] b : squares) {
            int y = (int) Math.floor(st.y + 0.01);
            for (int x = (int) Math.floor(b[0]); x <= (int) Math.floor(b[3] - 1e-6); x++)
                for (int z = (int) Math.floor(b[2]); z <= (int) Math.floor(b[5] - 1e-6); z++) cells.add(w.getBlockAt(x, y, z));
        }
        if (!mayPlaceHere(p, cells, clicked, slot)) {
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.6f);
            return;
        }
        commit(p, item, hand, w, st, units);
    }

    /**
     * A boat goes on the water the player looks at (through the water: the first water block on their line of sight,
     * 6 blocks at most), facing where they look, floating at its draft (BoatPhysics). Only where every point of its hull
     * is over water and nothing is in the way; the land's rules as for blocks in the cells at the water's surface.
     */
    private void launch(Player p, CustomItem item, ItemStack hand, EquipmentSlot slot) {
        VehicleSpec s = item.vehicle();
        World w = p.getWorld();
        org.bukkit.util.RayTraceResult hit = p.rayTraceBlocks(6, org.bukkit.FluidCollisionMode.ALWAYS);
        Block water = hit == null ? null : hit.getHitBlock();
        WorldWater terrain = new WorldWater(w);
        if (water == null || terrain.cell(water.getX(), water.getY(), water.getZ()) != BoatPhysics.Cell.WATER) {
            refuse(p, Lang.mm("vehicle.boat-on-water"));
            return;
        }
        double x = hit.getHitPosition().getX(), z = hit.getHitPosition().getZ();
        float yaw = VehiclePhysics.wrap(p.getYaw());
        double y = BoatPhysics.launchHeight(x, water.getY(), z, s, terrain);
        if (Double.isNaN(y) || y < w.getMinHeight() || !BoatPhysics.canLaunch(x, y, z, yaw, s, terrain)) {
            refuse(p, Lang.mm("vehicle.boat-no-room", "length", fmt(s.length()), "width", fmt(s.width())));
            return;
        }
        VehiclePhysics.State st = new VehiclePhysics.State(x, y, z, yaw);
        Set<Block> cells = new LinkedHashSet<>();
        int wl = (int) Math.floor(y + s.water().draft());
        for (double[] b : VehiclePhysics.footprint(st.x, st.y, st.z, st.yaw, s)) {
            for (int bx = (int) Math.floor(b[0]); bx <= (int) Math.floor(b[3] - 1e-6); bx++)
                for (int bz = (int) Math.floor(b[2]); bz <= (int) Math.floor(b[5] - 1e-6); bz++) cells.add(w.getBlockAt(bx, wl, bz));
        }
        if (!mayPlaceHere(p, cells, water, slot)) {
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.6f);
            return;
        }
        commit(p, item, hand, w, st, List.of());
    }

    /** Asks the protection plugins about every cell, flagged as a vehicle's placing ({@link #placingVehicle()}). */
    private boolean mayPlaceHere(Player p, Set<Block> cells, Block against, EquipmentSlot slot) {
        placing = true;
        try {
            return plugin.furniture().mayBuild(p, cells, against, slot);
        } finally {
            placing = false;
        }
    }

    /**
     * The vehicle item in the hand becomes a vehicle in the world at st (a new row, or its row placed with its token);
     * units: an articulated vehicle's towed units where they were laid out (empty for the rest).
     */
    private void commit(Player p, CustomItem item, ItemStack hand, World w, VehiclePhysics.State st, List<VehiclePhysics.State> units) {
        long id = idOf(hand), token = tokenOf(hand);
        if (id > 0 && busy.contains(id)) return;
        UUID bound = boundOwner(hand);
        String boundName = boundOwnerName(hand);
        VehicleTuning.Custom tuned = id > 0 ? VehicleTuning.Custom.NONE : tunedLook(hand);   // a pre-tuned new item (bindTuned)
        String trailerKind = id > 0 ? null : trailerOnItem(hand);   // a new semi truck with the trailer it was bought with (bindTrailer)
        // the item goes now (it is the vehicle); a fresh admin item in creative stays, like furniture
        ItemStack taken = hand.asOne();
        boolean consume = id > 0 || p.getGameMode() != GameMode.CREATIVE;
        if (consume) hand.subtract(1);
        VehicleStore.Pos pos = new VehicleStore.Pos(w.getUID(), w.getName(), st.x, st.y, st.z, st.yaw);
        long newToken = newToken(), now = System.currentTimeMillis();
        if (id > 0) busy.add(id);
        // 귀속: the item's owner owns it (an admin may place it for them); an unbound item is the placer's
        UUID owner = VehicleOwnership.ownerOnPlacing(bound, p.getUniqueId());
        String ownerName = bound != null && boundName != null ? boundName : p.getName();
        java.util.concurrent.CompletableFuture<VehicleStore.Placed> done = id > 0 ? store.place(id, token, p.getUniqueId(), admin(p), pos, newToken, now)
                : store.create(item.key().asString(), owner, ownerName, pos, newToken, now)
                .thenApply(r -> new VehicleStore.Placed(VehicleStore.Placing.PLACED, r));
        done.whenComplete((placed, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (id > 0) busy.remove(id);
            if (err != null) {
                if (consume) give(p, taken);
                p.sendMessage(Lang.msg("vehicle.error"));
                return;
            }
            if (placed.outcome() == VehicleStore.Placing.NOT_OWNER) {
                // someone else's (an item from before items carried their owner): it stays theirs, the item stays as it was
                if (consume) give(p, taken);
                refuse(p, Lang.mm("vehicle.not-yours", "owner", placed.row().ownerName()));
                return;
            }
            VehicleStore.Row row = placed.row();
            if (row == null) {
                // a stale or copied item: the vehicle is already out, or was placed from another copy
                p.sendMessage(Lang.msg("vehicle.stale"));
                plugin.getLogger().warning("[탈것] " + p.getName() + " 님이 쓸 수 없는 탈것 아이템 #" + id + " 을 놓으려 함 (이미 세워졌거나 복사본). 아이템은 사라짐");
                return;
            }
            parked.put(row.id(), row);
            if (id <= 0) tuner.give(row.id(), item, tuned);   // before it is shown: it appears in the look it came in
            if (trailerKind != null && item.vehicle().semi() != null && item.vehicle().semi().kinds().containsKey(trailerKind)) {
                trailers.put(row.id(), trailerKind);
                trailerStore.save(row.id(), trailerKind, System.currentTimeMillis());
            }
            if (item.vehicle().train() != null) trainSaved.put(row.id(), units);
            // out of an item: whatever its bed holds starts its trip here (a load cannot skip the road in an item)
            VehicleTrip trip = VehicleTrip.start(w.getName(), st.x, st.z, System.currentTimeMillis());
            trips.put(row.id(), trip);
            saveTrip(row.id());
            LiveVehicle v = spawnIfLoaded(row);
            w.playSound(new Location(w, st.x, st.y, st.z), item.vehicle().floats() ? Sound.ENTITY_GENERIC_SPLASH : Sound.BLOCK_IRON_DOOR_CLOSE,
                    0.8f, 1.2f);
            p.sendMessage(Lang.msg("vehicle.placed", "vehicle", label(item), "id", row.id()));
            if (!row.owner().equals(p.getUniqueId())) p.sendMessage(Lang.msg("vehicle.placed-for", "owner", row.ownerName()));
        }));
    }

    private void refuse(Player p, Component why) {
        HudModule.flash(p, why);
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.6f);
    }

    private static String fmt(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.format(java.util.Locale.ROOT, "%.1f", d);
    }

    private void give(Player p, ItemStack it) {
        for (ItemStack left : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), left);
    }

    // ------------------------------------------------------------------------------------------
    // Showing: spawn, parts, despawn
    // ------------------------------------------------------------------------------------------

    private LiveVehicle spawnIfLoaded(VehicleStore.Row r) {
        if (live.containsKey(r.id()) || busy.contains(r.id())) return live.get(r.id());
        World w = Bukkit.getWorld(r.pos().world());
        if (w == null) return null;
        Optional<CustomItem> item = plugin.content().item(r.item()).filter(CustomItem::isVehicle);
        if (item.isPresent() && !areaLoaded(w, r.pos().x(), r.pos().z(), item.get().vehicle(), true)) return null;
        if (item.isEmpty()) {
            if (warned.add(r.item())) plugin.getLogger().warning("[탈것] 알 수 없는 탈것 아이템 " + r.item() + " (#" + r.id() + "): 보이지 않음");
            return null;
        }
        VehiclePhysics.State st = new VehiclePhysics.State(r.pos().x(), r.pos().y(), r.pos().z(), r.pos().yaw());
        st.onGround = true;
        LiveVehicle v = new LiveVehicle(r.id(), item.get(), r.owner(), r.ownerName(), w, st);
        v.spec = specFor(item.get(), r.id());   // a semi truck: with the trailer it has on
        if (v.spec.train() != null) v.train = new TrainView(v.spec.train(), TrainPhysics.restore(st, v.spec.train(), trainSaved.remove(r.id())));
        weighed(v);
        ParkedLoad kept = parkedLoads.remove(r.id());
        v.cargo = resized(kept != null && kept.row() == r ? kept.cargo() : decode(r.cargo()), v.spec);   // hidden by this run: as it was
        v.cargoBytes = r.cargo();
        v.stage = stageOf(v);
        tools.attach(v);
        parked.remove(r.id());
        live.put(r.id(), v);
        spawnParts(v);
        return v;
    }

    private void spawnLoaded() {
        for (VehicleStore.Row r : List.copyOf(parked.values())) spawnIfLoaded(r);
    }

    /** How far from its centre a vehicle's entities reach (click boxes, seats, a cart's handles), blocks. */
    private static double reach(VehicleSpec s) {
        double r = Math.hypot(s.length(), s.width()) / 2 + 1;
        if (s.train() != null) r = Math.max(r, s.train().reach() + s.length() / 2);
        return s.pulled() ? Math.max(r, s.pull().hitch() + 1) : r;
    }

    /**
     * Are the chunks under the whole vehicle loaded (and their entities, when spawning)? A vehicle is shown only then, so
     * none of its entities ever stands in an unloaded chunk (spawning one there would load it).
     */
    private static boolean areaLoaded(World w, double x, double z, VehicleSpec s, boolean entities) {
        double r = reach(s);
        for (int cx = (int) Math.floor(x - r) >> 4; cx <= (int) Math.floor(x + r) >> 4; cx++) {
            for (int cz = (int) Math.floor(z - r) >> 4; cz <= (int) Math.floor(z + r) >> 4; cz++) {
                if (!w.isChunkLoaded(cx, cz)) return false;
                if (entities && !w.getChunkAt(cx, cz).isEntitiesLoaded()) return false;
            }
        }
        return true;
    }

    /** Does the vehicle's area reach into this chunk? */
    private static boolean touches(LiveVehicle v, Chunk c) {
        if (!v.world.equals(c.getWorld())) return false;
        double r = reach(v.spec);
        int x0 = (int) Math.floor(v.st.x - r) >> 4, x1 = (int) Math.floor(v.st.x + r) >> 4;
        int z0 = (int) Math.floor(v.st.z - r) >> 4, z1 = (int) Math.floor(v.st.z + r) >> 4;
        return c.getX() >= x0 && c.getX() <= x1 && c.getZ() >= z0 && c.getZ() <= z1;
    }

    /** Ticks the client glides a part to its new place over (vehicles.smoothing-ticks). */
    int smoothing() {
        return settings.smoothing();
    }

    double yawOffset() {
        return settings.yawOffset();
    }

    float viewRange() {
        return settings.viewRange();
    }

    boolean culling() {
        return settings.culling();
    }

    Location at(LiveVehicle v) {
        return new Location(v.world, v.st.x, v.st.y, v.st.z, (float) (v.st.yaw + settings.yawOffset()), 0);
    }

    private float[] box(VehicleSpec s) {
        return new float[]{(float) (Math.hypot(s.length(), s.width()) + 1), (float) (s.height() + 1)};
    }

    ItemDisplay display(LiveVehicle v, ItemStack shown, Transformation t) {
        return v.world.spawn(at(v), ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(shown);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTransformation(t);
            d.setTeleportDuration(settings.smoothing());
            d.setInterpolationDuration(settings.smoothing());
            d.setBrightness(brightness(v.light));
            DisplayView.apply(d, settings.viewRange(), box(v.spec), settings.culling());
            d.getPersistentDataContainer().set(PART, PersistentDataType.LONG, v.id);
        });
    }

    /** The brightness a vehicle part is drawn with (null: none felt yet, the world's own light at its origin). */
    static Display.Brightness brightness(VehicleLight.Shown l) {
        return l.unset() ? null : new Display.Brightness(l.block(), l.sky());
    }

    /**
     * The light around the vehicle (and each towed unit): felt now and then, faded towards step by step, and given to
     * every drawn part ({@link VehicleLight}: its origin on the ground would light it by the block under it).
     */
    private void light(LiveVehicle v, boolean active) {
        boolean feel = VehicleLight.sampleDue(ticks, v.id, active), fade = VehicleLight.fadeDue(ticks, v.id);
        if (!feel && !fade) return;
        WorldLight world = new WorldLight(v.world);
        boolean changed = feel && v.light.felt(VehicleLight.sample(v.st.x, v.st.y, v.st.z, v.st.yaw, VehicleLight.probes(v.spec), world));
        if (fade) changed |= v.light.fade();
        if (changed) {
            Display.Brightness b = brightness(v.light);
            for (ItemDisplay d : drawn(v)) d.setBrightness(b);
            dress.brighten(v, b);
            if (v.train != null) v.train.brighten(b);
        }
        if (v.train != null) v.train.light(feel, fade, world);
    }

    /** The driven unit's drawn parts (not the seats' carriers: they show nothing). */
    private static List<ItemDisplay> drawn(LiveVehicle v) {
        List<ItemDisplay> out = new ArrayList<>(v.wheels);
        out.addAll(v.spinners);
        if (v.body != null) out.add(v.body);
        if (v.lights != null) out.add(v.lights);
        if (v.load != null) out.add(v.load);
        if (v.funPart != null) out.add(v.funPart);
        return out;
    }

    static ItemStack model(NamespacedKey key) {
        if (key == null) return ItemStack.empty();
        ItemStack it = new ItemStack(Material.PAPER);
        it.editMeta(m -> m.setItemModel(key));
        return it;
    }

    /** Display translation of a vehicle point: the display's own frame has +z forward and +x to the vehicle's left. */
    private static Vector3f local(VehicleSpec.Vec p) {
        return new Vector3f((float) -p.right(), (float) p.up(), (float) p.forward());
    }

    private void spawnParts(LiveVehicle v) {
        VehicleSpec s = v.spec;
        v.tiltShown = tilt(v);
        // lit as the world around it at once (no fade from dark when it appears)
        v.light.jump(VehicleLight.sample(v.st.x, v.st.y, v.st.z, v.st.yaw, VehicleLight.probes(s), new WorldLight(v.world)));
        tuner.adopt(v);   // the look it was given in the tuning shop: its paint, its wheels, ...
        v.body = display(v, tuner.body(v), body(v, v.tiltShown));
        for (int i = 0; i < s.wheels().size(); i++) v.wheels.add(display(v, model(tuner.wheel(v)), wheel(v, i)));
        for (int i = 0; i < s.extras().spinners().size(); i++) v.spinners.add(display(v, model(s.extras().spinners().get(i).model()), spinner(v, i)));
        if (s.lights() != null) {
            v.lightsShown = v.siren ? 0 : -1;
            v.lights = display(v, model(v.siren ? s.lights().flash().getFirst() : s.lights().dark()), part(s.lights().at()));
        }
        if (s.cargo() != null && !s.cargo().stages().isEmpty())
            v.load = display(v, model(stageModel(v)), load(v, v.tiltShown));
        for (int i = 0; !v.driven && i < s.squares(); i++) {   // (a driven look-alike has none: nothing to click)
            double[] c = VehiclePhysics.world(v.st.x, v.st.y, v.st.z, v.st.yaw, new VehicleSpec.Vec(0, 0, s.squareOffset(i)));
            v.hits.add(v.world.spawn(new Location(v.world, c[0], c[1], c[2]), Interaction.class, h -> {
                h.setPersistent(false);
                h.setInteractionWidth((float) s.width());
                h.setInteractionHeight((float) s.clickHeight());
                h.setResponsive(true);
                h.getPersistentDataContainer().set(PART, PersistentDataType.LONG, v.id);
            }));
        }
        for (int i = 0; i < v.seats.length; i++) hideBoxes(v, v.rider(i), true);
        if (s.pulled()) {
            double[] c = CartPull.hitch(v.st, s);
            v.handle = v.world.spawn(new Location(v.world, c[0], c[1], c[2]), Interaction.class, h -> {
                h.setPersistent(false);
                h.setInteractionWidth(HANDLE_WIDTH);
                h.setInteractionHeight(HANDLE_HEIGHT);   // below the puller's eyes: their own clicks pass over it
                h.setResponsive(true);
                h.getPersistentDataContainer().set(PART, PersistentDataType.LONG, v.id);
            });
        }
        if (v.train != null) v.train.spawn(v, settings, v.cargo);
        SemiView.spawn(this, v);
        tools.spawned(v);
        funView.spawn(v, ticks);
        feel.spawn(v);
        dress.spawn(v);
        tuner.spawn(v);
    }

    /** Draws a vehicle's parts again (its look changed: the tuning shop). Riders stay. */
    void redraw(LiveVehicle v) {
        removeParts(v, false);
        spawnParts(v);
    }

    java.util.Collection<LiveVehicle> shown() {
        return live.values();
    }

    LiveVehicle shownById(long id) {
        return live.get(id);
    }

    /** The tuning shop (/튜닝). */
    public void tune(Player p, String[] args) {
        tuner.command(p, args);
    }

    /** A content plugin that builds tuning shops as buildings (the economy server); null takes it away again. */
    public void tuningShops(TuningShops shops) {
        tuner.built(shops);
    }

    /** A cart's handle click box (it stands where the puller stands). */
    private static final float HANDLE_WIDTH = 0.7f, HANDLE_HEIGHT = 0.9f;

    /** How far a cart tips forward now: onto its handles when nobody holds them, level while pulled (degrees). */
    private static float tilt(LiveVehicle v) {
        return v.spec.pulled() && v.puller == null ? (float) v.spec.pull().restTilt() : 0f;
    }

    static Transformation body(LiveVehicle v, float tilt) {
        return FunView.posed(v, VehicleFeelView.posed(v, tilted(v.spec, new VehicleSpec.Vec(0, 0, 0), v.spec.bodyScale(), tilt, v.lean), null), false);
    }

    /** The load's transformation: tipped and leaned with the body, on its springs and swaying (VehicleFeelView#posed). */
    static Transformation load(LiveVehicle v, float tilt) {
        return FunView.posed(v, VehicleFeelView.posed(v, tilted(v.spec, v.spec.cargo().at(), 1, tilt, v.lean), v.spec.cargo().at()), false);
    }

    /**
     * A model at a vehicle point, scaled, tipped forward by tilt degrees about the vehicle's axle (a cart resting on its
     * handles): the display's rotation turns about the vehicle's ground centre, so the translation moves the turn onto
     * the axle (t = P + R (at - P)).
     */
    private static Transformation tilted(VehicleSpec s, VehicleSpec.Vec at, float scale, float tilt, float lean) {
        Vector3f t = local(at);
        Quaternionf r = new Quaternionf();
        if (tilt != 0) {
            r.rotateX((float) Math.toRadians(tilt));   // display +z is forward: +x rotation lowers the front
            Vector3f pivot = local(s.axle());
            t = new Vector3f(t).sub(pivot).rotate(r).add(pivot);
        }
        if (lean != 0) {
            Quaternionf l = lean(lean);
            t.rotate(l);
            r = l.mul(r);
        }
        return new Transformation(t, r, new Vector3f(scale, scale, scale), new Quaternionf());
    }

    /**
     * A lean to the vehicle's left by this many degrees, about its ground centre (the line under its wheels): the
     * display's +x is the vehicle's left, so its top goes towards +x.
     */
    private static Quaternionf lean(float degrees) {
        return new Quaternionf().rotateZ((float) -Math.toRadians(degrees));
    }

    private static Transformation part(VehicleSpec.Vec at) {
        return new Transformation(local(at), new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf());
    }

    private static Transformation wheel(LiveVehicle v, int i) {
        VehicleSpec.Wheel w = v.spec.wheels().get(i);
        Quaternionf steer = w.steer() ? new Quaternionf().rotateY((float) Math.toRadians(v.st.steer)) : new Quaternionf();
        Vector3f t = local(w.at());
        if (v.lean != 0) {
            Quaternionf l = lean(v.lean);
            t.rotate(l);
            steer = l.mul(steer);
        }
        // a boat's propeller spins about the boat's length, a wheel about its axle
        Quaternionf spin = v.spec.floats() ? new Quaternionf().rotateZ((float) v.st.roll) : new Quaternionf().rotateX((float) v.st.roll);
        return FunView.posed(v, new Transformation(t, steer, new Vector3f(1, 1, 1), spin), true);
    }

    /** A spinning part (a pedal crank): turned by its ratio of the wheels' roll, leaning with the body. */
    private static Transformation spinner(LiveVehicle v, int i) {
        VehicleSpec.Spinner sp = v.spec.extras().spinners().get(i);
        Vector3f t = local(sp.at());
        Quaternionf left = new Quaternionf();
        if (v.lean != 0) {
            left = lean(v.lean);
            t.rotate(left);
        }
        // kept within two turns (as the wheels' roll): a quaternion repeats every 4 pi, so the client's glide never jumps
        double angle = (v.spin * sp.ratio()) % (Math.PI * 4);
        return FunView.posed(v, new Transformation(t, left, new Vector3f(1, 1, 1), new Quaternionf().rotateX((float) angle)), false);
    }

    /** Glides every drawn part to the vehicle's pose now (a 특별 탈것's pose changed: FunView), over this many ticks. */
    void reglide(LiveVehicle v, int over) {
        Transformation b = body(v, v.tiltShown);
        glideOver(v.body, b, over);
        feel.glideLamps(v, b, over);
        if (v.load != null && v.spec.cargo() != null) glideOver(v.load, load(v, v.tiltShown), over);
        for (int i = 0; i < v.wheels.size(); i++) glideOver(v.wheels.get(i), wheel(v, i), over);
        for (int i = 0; i < v.spinners.size(); i++) glideOver(v.spinners.get(i), spinner(v, i), over);
    }

    private static void glideOver(ItemDisplay d, Transformation t, int over) {
        if (d == null || !d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(over);
        d.setTransformation(t);
    }

    /** Degrees a vehicle with a lean should lean now: into the turn, by how far its front wheel is turned and how fast it goes. */
    static float leanTarget(VehicleSpec s, double steer, double speed) {
        double lean = s.extras().lean();
        if (lean <= 0 || speed <= 0) return 0f;
        return (float) (lean * (steer / VehiclePhysics.MAX_STEER) * Math.min(1, speed / s.turnSpeed()));
    }

    /** How many degrees a tick the shown lean follows its target (it glides over the smoothing ticks too). */
    static final float LEAN_STEP = 1.5f;

    /** Removes the drawn parts (and the seats too when seats = true: riders step out first). */
    private void removeParts(LiveVehicle v, boolean seats) {
        quiet(v, false);
        if (seats) for (int i = 0; i < v.seats.length; i++) leave(v, i);
        if (v.body != null) v.body.remove();
        if (v.lights != null) v.lights.remove();
        if (v.load != null) v.load.remove();
        if (v.handle != null) v.handle.remove();
        if (v.train != null) v.train.remove();
        SemiView.remove(v);
        tools.removed(v);
        funView.remove(v);
        feel.remove(v);
        dress.remove(v);
        tuner.remove(v);
        v.wheels.forEach(Entity::remove);
        v.spinners.forEach(Entity::remove);
        v.hits.forEach(Entity::remove);
        v.body = v.lights = v.load = null;
        v.handle = null;
        v.wheels.clear();
        v.spinners.clear();
        v.hits.clear();
    }

    /**
     * Stops showing a vehicle: riders step out, an open bed is closed, entities go. save: it stays in the world (saved
     * where it is, shown again when its chunk loads); false: the caller takes it out of the world.
     */
    private void despawn(LiveVehicle v, boolean save) {
        if (v.temporary) {
            save = false;   // a temporary vehicle is gone for good (its owner, a race, notices: temporaryAlive)
            trips.remove(v.id);
        }
        tuner.gone(v);
        release(v, "vehicle.pull-lost");
        closeCargo(v);
        removeParts(v, true);
        live.remove(v.id);
        saveTrip(v.id);
        flushCargo(v);   // the bed, if it changed since last saved (encoded once)
        if (save) {
            long now = System.currentTimeMillis();
            store.move(v.id, v.pos(), now);
            VehicleStore.Row row = new VehicleStore.Row(v.id, v.item.key().asString(), v.owner, v.ownerName, VehicleStore.State.WORLD, 0, v.pos(),
                    v.cargoBytes, now, now);
            parked.put(v.id, row);
            if (v.cargo != null) parkedLoads.put(v.id, new ParkedLoad(row, v.cargo));
            if (v.train != null) {
                trains.save(v.id, v.train.units, now);
                trainSaved.put(v.id, v.train.units);
            }
        } else if (v.train != null) {
            trainSaved.remove(v.id);   // into an item (or gone): placed again, it stands straight
            trains.delete(v.id);
        }
        if (!save) tools.forget(v.id);   // ... and as it was made, without a tool on
    }

    private void save(LiveVehicle v) {
        if (v.temporary) {
            v.dirty = false;
            return;
        }
        saveTrip(v.id);
        v.dirty = false;
        v.savedAt = ticks;
        store.move(v.id, v.pos(), System.currentTimeMillis());
        if (v.train != null) trains.save(v.id, v.train.units, System.currentTimeMillis());
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        spawnSoon = true;
    }

    @EventHandler
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        spawnSoon = true;
    }

    /** The world is saved (autosave, /save-all): the beds with a change still waiting go with it (players' inventories too). */
    @EventHandler
    public void onWorldSave(org.bukkit.event.world.WorldSaveEvent e) {
        for (LiveVehicle v : live.values()) if (v.world.equals(e.getWorld())) flushCargo(v);
    }

    /** A chunk under a vehicle goes: the vehicle is saved and hidden first (its entities are never saved with chunks). */
    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent e) {
        for (LiveVehicle v : List.copyOf(live.values())) if (touches(v, e.getChunk())) despawn(v, true);
    }

    // ------------------------------------------------------------------------------------------
    // Every tick: drive, move, lights
    // ------------------------------------------------------------------------------------------

    private void tick() {
        ticks++;
        feel.marks.tick(ticks);
        tuner.tick(ticks);
        funView.sweep(ticks);
        if (spawnSoon || ticks % 40 == 0) {
            spawnSoon = false;
            spawnLoaded();
        }
        if (ticks % 10 == 0) riderGlides();
        for (LiveVehicle v : List.copyOf(live.values())) {
            try {
                tick(v);
            } catch (RuntimeException ex) {
                if (warned.add("tick" + v.id)) plugin.getLogger().log(java.util.logging.Level.WARNING, "[탈것] #" + v.id, ex);
            }
        }
    }

    private void tick(LiveVehicle v) {
        if (!areaLoaded(v.world, v.st.x, v.st.z, v.spec, false)) {
            despawn(v, true);
            return;
        }
        if (v.cargoSave.due(v.cargoVersion, ticks)) flushCargo(v);   // a change in its bed has waited long enough
        if (v.body == null || !v.body.isValid() || v.hits.stream().anyMatch(h -> !h.isValid()) || v.wheels.stream().anyMatch(w -> !w.isValid())
                || v.spinners.stream().anyMatch(w -> !w.isValid())
                || (v.spec.pulled() && (v.handle == null || !v.handle.isValid())) || (v.train != null && v.train.broken())
                || VehicleFeelView.broken(v) || VehicleDress.broken(v) || FunView.broken(v) || SemiView.broken(v)) {
            removeParts(v, false);
            spawnParts(v);
        }
        tuner.watchGlow(v, ticks);   // the underglow hidden over ice, water and glass (drawn before them, it hid them)
        Player driver = v.spec.pulled() ? null : v.rider(0);
        Player puller = puller(v);
        DriveInput in = driver != null && !v.frozen ? DriveInput.of(driver.getCurrentInput()) : DriveInput.NONE;
        // a driven look-alike (spawnDriven): its autopilot's controls (an analog steer: the turn scaled; a throttle: the
        // acceleration scaled), as a player's keys would be
        Autopilot pilot = driver == null && !v.frozen && v.driven ? v.autopilot : null;
        if (pilot != null) in = pilot.input(v.st.speed);
        WorldTerrain terrain = new WorldTerrain(v.world);
        // 특별 탈것: turning their own way, bouncing, an ollie, the hover height (the physics gets the keys left over)
        boolean wasOnGround = v.st.onGround;
        in = funView.before(v, driver, in, terrain, ticks);
        // a boat follows the water under it (it rises and falls with it, settles aground when it goes): every tick until it
        // has settled (left alone, not moving), then now and then (BoatMotion#steps)
        boolean active = driver != null || puller != null || v.st.speed != 0 || !v.st.onGround || v.st.steer != 0 || v.lean != 0
                || (v.spec.floats() && BoatMotion.steps(driver != null, v.st.speed, v.st.steer, v.boatStill, ticks, v.id))
                || funView.active(v) || (v.train != null && v.train.unsettled()) || (pilot != null && pilot.throttle() > 0);
        if (!active && !v.spec.floats() && (ticks + v.id) % 10 == 0 && !VehiclePhysics.supported(v.st, v.spec, terrain)) {
            v.st.onGround = false;   // the ground under it went: it falls
            active = true;
        }
        if (!active && v.train != null && (ticks + v.id) % 10 == 5 && !TrainPhysics.supported(v.train.units, v.spec.train(), terrain)) {
            for (VehiclePhysics.State u : v.train.units) u.onGround = false;   // under a towed unit
            active = true;
        }
        double along = 0;
        float turned = 0;
        double went = 0;
        if (active) {
            double x = v.st.x, y = v.st.y, z = v.st.z, steer = v.st.steer, roll = v.st.roll;
            double[] feltLoad = feel.factors(v, ticks, weightEpoch);   // the load and the slope: {top, accel}
            Double assist = driver == null || v.temporary || launchAssist.isEmpty() ? null : launchAssist.get(v.id);
            if (assist != null) {   // a 레이서 riding along: harder out of a standstill and out of bends (the top speed the same)
                if (Math.abs(v.st.steer) > VehiclePhysics.MAX_STEER * 0.4) v.bentAt = ticks;
                feltLoad = new double[]{feltLoad[0], feltLoad[1] * launchFactor(assist, v.st.speed, v.spec.speed(), ticks - v.bentAt)};
            }
            float yaw = v.st.yaw;
            double[] trainWas = v.train == null ? null : trainPlace(v);
            if (puller != null) {
                Location at = puller.getLocation();
                CartPull.step(v.st, at.getX(), at.getZ(), v.spec, terrain, cartPace(puller));
            } else if (v.spec.floats()) {
                v.boatMode = BoatPhysics.step(v.st, in, v.spec, new WorldWater(v.world), Math.min(settings.maxSpeed(), VehicleTools.speedCap(v)));
                v.boatTurn = VehicleSeats.signed(v.st.yaw - yaw);
            } else if (v.train != null) {
                // (a tool on: its working speed at most, VehicleTools#speedCap)
                // (a 기사's truck: its analog wheel and pedal, as a single vehicle's below; the wheels held at full lock for the
                // physics and the turn scaled, then drawn at the wheel's angle)
                double wheels = v.st.steer;
                if (pilot != null) v.st.steer = Math.signum(pilot.steer()) * VehiclePhysics.MAX_STEER;
                TrainPhysics.step(v.st, v.train.units, in, v.spec, terrain, new WorldGround(v.world), Math.min(settings.maxSpeed(), VehicleTools.speedCap(v)),
                        roadBonus(v) * (1 + driverBonus(driver, "speed")), feltLoad[0], feltLoad[1] * (pilot == null ? 1 : pilot.accelScale()),
                        pilot == null ? 1f : pilot.turnScale());
                if (pilot != null) v.st.steer = pilot.wheels(wheels);
            } else {
                // (the sports car goes over the server's top speed: VehicleSpec#cap)
                double cap = v.spec.cap(settings.maxSpeed());
                // (특별 탈것 that hover, float or slide go their own way: FunView#step)
                // (a temporary vehicle: a race's boost instead of the road's bonus, see spawnTemporary)
                // (the driver's own bonus: the economy's 장신구 탈것 가속, never in a race)
                // (a rented bus drives like an owned one: the road's bonus, no own bonus)
                boolean race = v.temporary && !v.rental;
                double own = v.temporary ? 0 : driverBonus(driver, "speed");
                double bonus = race ? v.boost : roadBonus(v) * (1 + own), bonusCap = race ? cap * Math.max(1, v.boost) : cap * (1 + own);
                if (pilot != null) {
                    double wheels = v.st.steer;
                    VehiclePhysics.step(v.st, in, v.spec, terrain, Math.min(cap, VehicleTools.speedCap(v)), pilot.turnScale(), bonus,
                            bonusCap, feltLoad[0], feltLoad[1] * pilot.accelScale());
                    v.st.steer = pilot.wheels(wheels);   // the front wheels drawn at the analog angle (not full lock)
                } else if (!funView.step(v, in, terrain, Math.min(cap, VehicleTools.speedCap(v)), bonus, feltLoad[0], feltLoad[1]))
                    VehiclePhysics.step(v.st, in, v.spec, terrain, Math.min(cap, VehicleTools.speedCap(v)), 1f, bonus,
                            bonusCap, feltLoad[0], feltLoad[1]);
            }
            if (v.st.bumped) {
                if (v.spec.floats()) v.world.playSound(at(v), Sound.BLOCK_WOOD_HIT, SoundCategory.NEUTRAL, 0.8f, 0.6f);
                else v.world.playSound(at(v), Sound.ENTITY_ZOMBIE_ATTACK_IRON_DOOR, SoundCategory.NEUTRAL, 0.35f, 1.4f);
            }
            boolean moved = Math.abs(v.st.x - x) + Math.abs(v.st.y - y) + Math.abs(v.st.z - z) > 1e-5 || v.st.yaw != yaw
                    || (trainWas != null && !java.util.Arrays.equals(trainWas, trainPlace(v)));
            if (v.spec.floats()) {
                boolean still = !moved && v.st.y == y && driver == null && v.st.speed == 0 && v.st.steer == 0;
                v.boatStill = still ? Math.min(v.boatStill + 1, BoatMotion.SETTLE) : 0;
            }
            double[] fw = VehiclePhysics.forward(v.st.yaw);
            along = (v.st.x - x) * fw[0] + (v.st.z - z) * fw[1];
            turned = VehicleSeats.signed(v.st.yaw - yaw);
            went = Math.hypot(v.st.x - x, v.st.z - z);
            if (moved) {
                trip(v).moved(Math.hypot(v.st.x - x, v.st.z - z));   // the odometer (a train: its towing unit)
                move(v);
                v.dirty = true;
                if (v.spec.pulled()) rolling(v, Math.hypot(v.st.x - x, v.st.z - z));
                feel.moved(v, x, y, z, VehicleSeats.signed(v.st.yaw - yaw), puller != null ? puller : driver, ticks);
            }
            // a two-wheeler leans into the turn (body, wheels, load and crank together)
            float lean = v.lean, target = leanTarget(v.spec, v.st.steer, v.st.speed);
            if (lean != target) v.lean = Math.abs(target - lean) <= LEAN_STEP ? target : lean + Math.copySign(LEAN_STEP, target - lean);
            boolean leaned = v.lean != lean;
            if (leaned) {
                Transformation b = body(v, v.tiltShown);
                glide(v.body, b);
                feel.glideLamps(v, b, settings.smoothing());
                if (v.load != null) glide(v.load, load(v, v.tiltShown));
            }
            if (v.st.roll != roll) {
                double d = v.st.roll - roll;   // the roll wraps at 4 pi: the turn made this tick
                if (d > Math.PI * 2) d -= Math.PI * 4;
                if (d < -Math.PI * 2) d += Math.PI * 4;
                v.spin += d;
            }
            // (a boat's parts rock with the waves instead: see boat)
            if (!v.spec.floats() && (moved || v.st.steer != steer || v.st.roll != roll || leaned)) {
                for (int i = 0; i < v.wheels.size(); i++) glide(v.wheels.get(i), wheel(v, i));
                for (int i = 0; i < v.spinners.size(); i++) glide(v.spinners.get(i), spinner(v, i));
            }
            if (v.st.y < v.world.getMinHeight() - 32) {
                if (v.temporary) {
                    despawn(v, false);
                    return;
                }
                plugin.getLogger().warning("[탈것] #" + v.id + " 이(가) 월드 밖으로 떨어짐: 주인에게 돌려보냄");
                recall(v.id, null);
                return;
            }
        }
        funView.after(v, driver, wasOnGround, turned, went, ticks);
        if (puller != null) pulled(v, puller);
        if (v.train != null) {
            v.train.animate(v, settings, along, driver != null, Math.min(v.spec.speed(), settings.maxSpeed()));
            v.train.tick(v, settings, ticks);
        }
        if (v.tool != null) tools.tick(v, driver);
        if (v.spec.pulled() && tilt(v) != v.tiltShown) tiltTo(v, tilt(v));
        if (v.spec.floats()) boat(v, driver);
        light(v, active);
        lights(v);
        horn(v, driver != null && in.jump());
        feel.tick(v, driver, puller != null ? puller : driver, in, ticks, settings.engine() && v.spec.engine() != null,
                Math.min(v.spec.speed(), v.spec.cap(settings.maxSpeed())));
        engine(v, driver);
        dress.tick(v, in, Math.min(v.spec.speed(), v.spec.cap(settings.maxSpeed())), v.feel.engineRunning, ticks);
        SemiView.tick(this, v, turned, v.feel.engineRunning, ticks);
        if (v.cargoViewer != null) watchCargo(v);
        if (v.dirty && (ticks - v.savedAt >= settings.saveTicks() || (v.st.speed == 0 && driver == null && v.puller == null))) save(v);
    }

    /** A new display transformation, glided to over the smoothing ticks. */
    private void glide(ItemDisplay d, Transformation t) {
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(settings.smoothing());
        d.setTransformation(t);
    }

    /** Every towed unit's place and yaw (to tell whether the train moved). */
    private static double[] trainPlace(LiveVehicle v) {
        double[] out = new double[v.train.units.size() * 4];
        for (int i = 0; i < v.train.units.size(); i++) {
            VehiclePhysics.State u = v.train.units.get(i);
            out[i * 4] = u.x;
            out[i * 4 + 1] = u.y;
            out[i * 4 + 2] = u.z;
            out[i * 4 + 3] = u.yaw;
        }
        return out;
    }

    /** Puts every entity of the vehicle where it is now (the client glides there over the smoothing ticks). */
    private void move(LiveVehicle v) {
        Location at = at(v);
        v.body.teleport(at);
        for (ItemDisplay w : v.wheels) w.teleport(at);
        for (ItemDisplay w : v.spinners) w.teleport(at);
        if (v.lights != null) v.lights.teleport(at);
        if (v.load != null) v.load.teleport(at);
        if (v.funPart != null) v.funPart.teleport(at);
        feel.teleport(v, at);
        dress.teleport(v, at);
        tuner.teleport(v, at);
        SemiView.teleport(v, at);
        if (v.handle != null) {
            double[] h = CartPull.hitch(v.st, v.spec);
            v.handle.teleport(new Location(v.world, h[0], h[1], h[2]));
        }
        for (int i = 0; i < v.hits.size(); i++) {
            double[] c = VehiclePhysics.world(v.st.x, v.st.y, v.st.z, v.st.yaw, new VehicleSpec.Vec(0, 0, v.spec.squareOffset(i)));
            v.hits.get(i).teleport(new Location(v.world, c[0], c[1], c[2]));
        }
        for (int i = 0; i < v.seats.length; i++) {
            LiveVehicle.Seat seat = v.seats[i];
            if (seat == null) continue;
            if (!seat.valid() || seat.chair().getPassengers().isEmpty()) {
                leave(v, i);   // something took the seat apart (or its guest got off): its rider steps out, what is left goes
                continue;
            }
            Location to = seatLocation(v, i);
            carry(seat.carrier(), to);
            face(seat.chair(), to.getYaw());
        }
        if (v.train != null) v.train.move(v, settings);
    }

    /** Carries the seats to where they are now (a bucking bull lifts its rider without moving: FunView). */
    void reseat(LiveVehicle v) {
        for (int i = 0; i < v.seats.length; i++) {
            LiveVehicle.Seat seat = v.seats[i];
            if (seat == null || !seat.valid()) continue;
            carry(seat.carrier(), seatLocation(v, i));
        }
    }

    /** A tiny head pose the chair switches to and back (it is invisible): see {@link #face}. */
    private static final EulerAngle NUDGE = new EulerAngle(0.001, 0, 0);

    /**
     * Turns a chair (and so its rider's body) to the vehicle's yaw. A passenger's rotation reaches clients only on the
     * armor stand's update interval (every 3rd tick) unless its entity data changed that tick, so the chair also switches
     * its (invisible) head pose: the turn is sent the same tick and the rider's body keeps up with the car's.
     */
    private static void face(ArmorStand chair, float yaw) {
        if (Math.abs(VehicleSeats.signed(chair.getYaw() - yaw)) < 0.05f) return;
        chair.setRotation(yaw, 0);
        chair.setBodyYaw(yaw);   // the server's own idea of it too (cosmetics read it), even where armor stands do not tick
        chair.setHeadPose(chair.getHeadPose().getX() == 0 ? NUDGE : EulerAngle.ZERO);
    }

    /**
     * Moves a seat with its rider on it. Paper 1.21.10+ keeps passengers on a teleport by itself (the old
     * RETAIN_PASSENGERS flag is deprecated: always on); a server that still refuses to move an entity with passengers
     * gets the flag.
     */
    @SuppressWarnings({"removal", "deprecation"})
    private void carry(Entity seat, Location to) {
        // set directly (no teleport of the riders every tick: VehicleNet), a teleport when that cannot be done
        if (net != null && net.place(seat, to)) return;
        if (net != null) net.teleportMoves.incrementAndGet();
        if (!seat.teleport(to)) seat.teleport(to, TeleportFlag.EntityState.RETAIN_PASSENGERS);
    }

    /**
     * Every half second: whoever rides a vehicle sees its parts glide over vehicles.rider-smoothing-ticks (their own
     * reaction a tick quicker), everyone else over smoothing-ticks. When that changes for someone, the parts' glide
     * lengths are sent again (to everyone: unchanged for them) so it applies at once.
     */
    private void riderGlides() {
        if (net == null || !net.riderGlide()) return;
        int normal = settings.smoothing();
        int rider = Math.clamp(plugin.getConfig().getInt("vehicles.rider-smoothing-ticks"), 0, 5);
        boolean on = rider > 0 && rider < normal;
        for (Player p : Bukkit.getOnlinePlayers()) {
            Long id = on ? partOf(p.getVehicle()) : null;
            LiveVehicle v = id == null ? null : live.get(id);
            if (v == null && !glideOf.containsKey(p.getUniqueId())) continue;
            Set<Integer> parts = v == null ? Set.of() : partIds(v);
            if (!net.riderParts(p, parts, normal, rider)) continue;
            Long was = v == null ? glideOf.remove(p.getUniqueId()) : glideOf.put(p.getUniqueId(), v.id);
            if (was != null && (v == null || was != v.id)) resendGlide(live.get(was));
            if (v != null) resendGlide(v);
        }
    }

    /** The entity ids of a vehicle's displays (its body, wheels, seats ... a train's units). */
    private Set<Integer> partIds(LiveVehicle v) {
        Set<Integer> out = new HashSet<>();
        double r = v.train != null ? 48 : 16;
        for (Entity e : v.world.getNearbyEntities(new Location(v.world, v.st.x, v.st.y, v.st.z), r, r, r)) {
            Long id = e instanceof org.bukkit.entity.Display ? partOf(e) : null;
            if (id != null && id == v.id) out.add(e.getEntityId());
        }
        return out;
    }

    /** Has the server send the glide lengths of a vehicle's displays again (set off and back: they go out once). */
    private void resendGlide(LiveVehicle v) {
        if (v == null) return;
        double r = v.train != null ? 48 : 16;
        for (Entity e : v.world.getNearbyEntities(new Location(v.world, v.st.x, v.st.y, v.st.z), r, r, r)) {
            if (!(e instanceof org.bukkit.entity.Display d)) continue;
            Long id = partOf(e);
            if (id == null || id != v.id) continue;
            int t = d.getTeleportDuration(), n = d.getInterpolationDuration();
            d.setTeleportDuration(t >= 59 ? t - 1 : t + 1);
            d.setTeleportDuration(t);
            d.setInterpolationDuration(n + 1);
            d.setInterpolationDuration(n);
        }
    }

    private Location seatLocation(LiveVehicle v, int i) {
        if (v.train != null) return v.train.seat(v, i);   // a seat may be on a towed unit
        double[] c = VehiclePhysics.world(v.st.x, v.st.y, v.st.z, v.st.yaw, FunView.swayed(v, i, v.spec.seats().get(i)));
        // a pedalling rider rises and sinks; so does one on a bucking bull or a waddling duck
        return new Location(v.world, c[0], c[1] + VehicleFeelView.seatLift(v, i) + FunView.seatLift(v, i), c[2], v.st.yaw, 0);
    }

    /** The light bar flashes while the siren is on (and the siren sounds, two tones in turn). */
    private void lights(LiveVehicle v) {
        VehicleSpec.Lights l = v.spec.lights();
        if (l == null || v.lights == null) return;
        int want = v.siren ? (int) ((ticks / settings.flashTicks()) % l.flash().size()) : -1;
        if (want != v.lightsShown) {
            v.lightsShown = want;
            v.lights.setItemStack(model(want < 0 ? l.dark() : l.flash().get(want)));
        }
        if (v.siren && settings.sirenSound() && ticks % settings.sirenInterval() == 0) {
            boolean high = (ticks / settings.sirenInterval()) % 2 == 0;
            v.world.playSound(at(v), settings.sirenKey(), SoundCategory.NEUTRAL, settings.sirenVolume(), high ? settings.pitchHigh() : settings.pitchLow());
        }
    }

    // ------------------------------------------------------------------------------------------
    // Boats (BoatPhysics, BoatMotion)
    // ------------------------------------------------------------------------------------------

    /**
     * A boat this tick: every few ticks its drawn parts rock on the waves (body, load and propeller about the
     * waterline's middle, the client gliding between); while driven, puffs of smoke from its stack in the engine's
     * rhythm ("통통통", faster with speed), and the bow splashes under way.
     */
    private void boat(LiveVehicle v, Player driver) {
        VehicleSpec.Water wa = v.spec.water();
        double top = Math.min(v.spec.speed(), v.spec.cap(settings.maxSpeed()));
        if ((ticks + v.id) % BoatMotion.TICKS == 0 && (driver != null || seen(v, BoatMotion.ROCK_SEEN))) {
            BoatMotion.Rock r = BoatMotion.rock(ticks, v.id, v.st.speed, top, v.boatTurn, wa.rock(), v.boatMode == BoatPhysics.Mode.FLOAT);
            Quaternionf q = BoatMotion.rotation(r);
            Vector3f pivot = new Vector3f(0, (float) wa.draft(), 0);
            rock(v.body, body(v, 0), q, pivot, r.bob());
            if (v.load != null && v.spec.cargo() != null) rock(v.load, tilted(v.spec, v.spec.cargo().at(), 1, 0, 0), q, pivot, r.bob());
            for (int i = 0; i < v.wheels.size(); i++) rock(v.wheels.get(i), wheel(v, i), q, pivot, r.bob());
            tools.rock(v, q, pivot, r.bob());
        }
        if (driver == null) return;
        if (wa.exhaust() != null && settings.engine()) {
            int every = (int) Math.max(3, Math.round(9 - 5 * Math.abs(v.st.speed) / Math.max(top, 1e-9)));
            if (ticks % every == 0) {
                double[] c = VehiclePhysics.world(v.st.x, v.st.y, v.st.z, v.st.yaw, wa.exhaust());
                v.world.spawnParticle(org.bukkit.Particle.SMOKE, c[0], c[1], c[2], 3, 0.03, 0.05, 0.03, 0.015);
            }
        }
        if (Math.abs(v.st.speed) > 1.5 && v.boatMode == BoatPhysics.Mode.FLOAT && ticks % 4 == 0) {
            for (double side : new double[]{-1, 1}) {
                double[] c = VehiclePhysics.world(v.st.x, v.st.y, v.st.z, v.st.yaw,
                        new VehicleSpec.Vec(side * v.spec.width() * 0.3, wa.draft() + 0.1, Math.signum(v.st.speed) * (v.spec.length() / 2 - 0.5)));
                v.world.spawnParticle(org.bukkit.Particle.SPLASH, c[0], c[1], c[2], 6, 0.15, 0.05, 0.15, 0.1);
            }
        }
    }

    /** Is a player within range (blocks) of the vehicle? */
    static boolean seen(LiveVehicle v, double range) {
        double r2 = range * range;
        for (Player p : v.world.getPlayers()) {
            Location l = p.getLocation();
            double dx = l.getX() - v.st.x, dy = l.getY() - v.st.y, dz = l.getZ() - v.st.z;
            if (dx * dx + dy * dy + dz * dz <= r2) return true;
        }
        return false;
    }

    static void rock(ItemDisplay d, Transformation t, Quaternionf q, Vector3f pivot, float bob) {
        if (d == null || !d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(BoatMotion.TICKS);
        d.setTransformation(new Transformation(BoatMotion.rocked(t.getTranslation(), pivot, q, bob), new Quaternionf(q).mul(t.getLeftRotation()),
                t.getScale(), t.getRightRotation()));
    }

    /** A boat's riders do not see its click boxes: they would catch a fishing rod's cast (nothing in it is clicked from inside). */
    private void hideBoxes(LiveVehicle v, Player rider, boolean hide) {
        if (!v.spec.floats() || rider == null) return;
        for (Interaction h : v.hits) {
            if (hide) rider.hideEntity(plugin, h);
            else rider.showEntity(plugin, h);
        }
    }

    /** A fishing hook passes through vehicles (a boat's riders fish over its side). */
    @EventHandler(ignoreCancelled = true)
    public void onHookHit(org.bukkit.event.entity.ProjectileHitEvent e) {
        if (e.getEntity() instanceof org.bukkit.entity.FishHook && isVehiclePart(e.getHitEntity())) {
            e.setCancelled(true);
            return;
        }
        // 풍선 의자: an arrow, a snowball ... hitting it or its rider pops its balloons
        Entity hit = e.getHitEntity();
        if (hit == null || e.getEntity() instanceof org.bukkit.entity.FishHook) return;
        Long id = partOf(hit);
        if (id == null && hit instanceof Player p) id = partOf(p.getVehicle());
        LiveVehicle v = id == null ? null : live.get(id);
        if (v != null && v.spec.fun() != null) funView.hit(v, e.getEntity().getShooter() instanceof Entity s ? s : null);
    }

    /** Getting off something that floats or bounces: no fall damage down to the ground that was under it (FunView). */
    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent e) {
        funView.onFall(e, ticks);
    }

    /** Where a boat's rider steps out when there is no shore beside it: into the water beside their seat. */
    private Location wetExit(LiveVehicle v, List<double[]> tries) {
        int wl = (int) Math.floor(v.st.y + v.spec.water().draft());
        for (double[] c : tries.subList(0, Math.min(4, tries.size()))) {
            int bx = (int) Math.floor(c[0]), bz = (int) Math.floor(c[2]);
            if (!v.world.isChunkLoaded(bx >> 4, bz >> 4)) continue;
            Block feet = v.world.getBlockAt(bx, wl, bz);
            if (feet.getType() == Material.WATER && feet.getRelative(BlockFace.UP).isPassable()) return new Location(v.world, bx + 0.5, wl + 0.2, bz + 0.5);
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------
    // Riding
    // ------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEntityEvent e) {
        Long id = partOf(e.getRightClicked());
        if (id == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        LiveVehicle v = live.get(id);
        Player p = e.getPlayer();
        if (v != null && v.rental && !p.isSneaking() && !p.isInsideVehicle() && p.getUniqueId().equals(v.owner) && click(p)) {
            seatTemporary(id, p);   // a rented bus: its renter gets back in at the wheel
            return;
        }
        if (v == null || v.temporary || busy.contains(id) || p.isInsideVehicle() || !click(p)) return;
        if (v.spec.pulled()) {
            cartClick(v, p, e.getRightClicked());
            return;
        }
        // 굴착 차량: one of its 부품 in hand goes into it
        if (v.tool != null && mayDrive(v, p) && tools.drill.install(v, p, p.getInventory().getItemInMainHand())) return;
        if (p.isSneaking()) {
            if (v.train != null) {
                // a trailer: its bed; the driven unit (the ox, the tiller, the tractor): the whole train back into an item
                int unit = v.train.unit(e.getRightClicked());
                int page = v.spec.train().firstPage(unit);
                if (page >= 0 && !VehicleTools.bedOpen(v, unit)) {
                    // 작업기: a tool in this trailer's place (its load stays in it)
                    refuse(p, Lang.mm("vehicle-tool.bed-shut", "tool", VehicleTools.tool(v).name()));
                } else if (page >= 0) bedClick(v, p, page);
                else pickUp(v, p);
            } else if (v.spec.cargo() != null && inBed(v, p)) bedClick(v, p, 0);
            else pickUp(v, p);
        } else {
            board(v, p);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractAt(org.bukkit.event.player.PlayerInteractAtEntityEvent e) {
        if (partOf(e.getRightClicked()) != null) e.setCancelled(true);
    }

    /** Is the player looking at the truck's bed (behind its front edge)? */
    private boolean inBed(LiveVehicle v, Player p) {
        Location eye = p.getEyeLocation();
        org.bukkit.util.Vector d = eye.getDirection();
        double f = VehiclePhysics.hitForward(v.st.x, v.st.y, v.st.z, v.st.yaw, v.spec, eye.getX(), eye.getY(), eye.getZ(), d.getX(), d.getY(), d.getZ());
        if (Double.isNaN(f)) {
            // missed the box (clicked its edge): where the player stands along it
            double[] fw = VehiclePhysics.forward(v.st.yaw);
            f = (eye.getX() - v.st.x) * fw[0] + (eye.getZ() - v.st.z) * fw[1];
        }
        return f <= v.spec.cargo().behind();
    }

    private void board(LiveVehicle v, Player p) {
        if (v.fun.tumble > 0) return;   // a 특별 탈것 lying tumbled over gets up first
        boolean mayDrive = mayDrive(v, p);
        boolean[] taken = v.taken();
        int seat = VehicleSeats.pick(taken, mayDrive);
        if (seat < 0) {
            refuse(p, Lang.mm("vehicle.full"));
            return;
        }
        if (!mount(v, seat, p)) return;
        funView.boarded(v, seat, p);
        dress.door(v, seat, ticks);
        hideBoxes(v, p, true);
        afterBoard(v, seat, p, mayDrive, taken);
    }

    /** Builds a seat's carrier and chair and sits this entity on it; false (nothing left behind) when it could not sit. */
    private boolean mount(LiveVehicle v, int seat, Entity who) {
        Location at = seatLocation(v, seat);
        ItemDisplay carrier = v.world.spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setTeleportDuration(settings.smoothing());
            d.getPersistentDataContainer().set(PART, PersistentDataType.LONG, v.id);
        });
        ArmorStand chair = v.world.spawn(at, ArmorStand.class, a -> {
            a.setPersistent(false);
            a.setMarker(true);          // no hitbox: not clicked, hit, pushed or collided with
            a.setInvisible(true);
            a.setGravity(false);
            a.setInvulnerable(true);
            a.setSilent(true);
            a.setBasePlate(false);
            AttributeInstance health = a.getAttribute(Attribute.MAX_HEALTH);
            if (health != null) health.setBaseValue(1);   // a mount with 0 hearts: the rider keeps their food bar
            a.setHealth(1);
            a.setRotation(at.getYaw(), 0);
            a.setBodyYaw(at.getYaw());
            a.getPersistentDataContainer().set(PART, PersistentDataType.LONG, v.id);
            a.getPersistentDataContainer().set(SEAT, PersistentDataType.INTEGER, seat);
        });
        who.setRotation(at.getYaw(), who.getLocation().getPitch());
        if (!carrier.addPassenger(chair) || !chair.addPassenger(who)) {
            ejecting.add(chair.getUniqueId());
            chair.eject();
            ejecting.remove(chair.getUniqueId());
            chair.remove();
            carrier.remove();
            return false;
        }
        v.seats[seat] = new LiveVehicle.Seat(carrier, chair);
        v.seatSince[seat] = ticks;
        return true;
    }

    private void afterBoard(LiveVehicle v, int seat, Player p, boolean mayDrive, boolean[] taken) {
        if (seat == 0) {
            // the engine starts (its start sound; the hum begins as it ends), unless it is running already
            int wait = feel.driverIn(v, settings.engine() && v.spec.engine() != null);
            if (wait > 0) {
                v.engineOn = true;
                v.engineAt = ticks + wait;
            }
            String fun = FunView.keys(v.spec);
            HudModule.flash(p, Lang.mm("vehicle.driving", "keys", Lang.raw(fun != null ? fun : v.spec.lights() != null ? "vehicle.keys-siren"
                    : v.spec.train() != null && v.spec.train().animal() != null ? "vehicle.keys-moo" : "vehicle.keys-horn") + tools.keysHint(v)));
        } else if (!mayDrive && !taken[0]) {
            HudModule.flash(p, Lang.mm("vehicle.passenger", "owner", v.ownerName));
        } else if (v.spec.fun() != null && v.spec.fun().toss() != null) {
            HudModule.flash(p, Lang.mm("vehicle.fun.banana-seat"));
        }
    }

    /** A rider leaves a seat (it goes; they step out beside the vehicle, see onDismount). */
    void leave(LiveVehicle v, int seat) {
        LiveVehicle.Seat s = seat < v.seats.length ? v.seats[seat] : null;
        if (s == null) return;
        Player p = v.rider(seat);
        funView.riderLeft(v, seat, p, ticks);
        v.seats[seat] = null;
        dress.door(v, seat, ticks);
        Location exit = exit(v, seat);
        ejecting.add(s.chair().getUniqueId());
        s.chair().eject();
        ejecting.remove(s.chair().getUniqueId());
        s.chair().remove();
        s.carrier().remove();
        if (p != null && p.isOnline()) hideBoxes(v, p, false);
        if (p != null && p.isOnline() && !p.isDead()) {
            exit.setYaw(p.getYaw());
            exit.setPitch(p.getPitch());
            p.teleport(exit);
        }
        if (seat == 0) driverLeft(v);
    }

    /**
     * The driver's seat emptied: the siren goes off, the horn stops; the engine stops too (its stop sound) unless riders
     * are left in a vehicle whose engine idles on for them (vehicle_feel.yml engine-start / engine-stop).
     */
    private void driverLeft(LiveVehicle v) {
        v.siren = false;
        if (feel.runsWithout(v)) {
            VehicleSpec.Horn h = v.spec.horn();
            v.horn.cut(ticks, settings.horn());
            if (h != null) hornOff(v, h, true);
            return;
        }
        quiet(v, true);
        feel.engineStop(v, settings.engine() && v.spec.engine() != null);
    }

    @EventHandler
    public void onDismount(EntityDismountEvent e) {
        // a rider leaving their chair (a chair leaving its carrier is noticed by move: Seat.valid)
        if (!(e.getDismounted() instanceof ArmorStand chair) || !(e.getEntity() instanceof Player)) return;
        Long id = partOf(chair);
        Integer index = chair.getPersistentDataContainer().get(SEAT, PersistentDataType.INTEGER);
        if (id == null || index == null || ejecting.contains(chair.getUniqueId())) return;
        LiveVehicle v = live.get(id);
        // (a driven look-alike's passenger seats: a player riding along with a 기사 gets off as from any car, by sneaking)
        if (v != null && v.temporary && !v.rental && !(v.driven && index > 0) && !e.getEntity().isDead() && e.isCancellable()) {
            e.setCancelled(true);   // a race's kart: its driver stays in (they leave by the race's own way out)
            return;
        }
        Entity rider = e.getEntity();
        Entity carrier = chair.getVehicle();
        if (v != null && rider instanceof Player rp) hideBoxes(v, rp, false);
        if (v != null && index < v.seats.length && v.seats[index] != null && v.seats[index].chair().equals(chair)) {
            if (rider instanceof Player rp) funView.riderLeft(v, index, rp, ticks);
            carrier = v.seats[index].carrier();
            v.seats[index] = null;
            if (index == 0) driverLeft(v);
        }
        Entity seatCarrier = carrier;
        Bukkit.getScheduler().runTask(plugin, () -> {
            Location exit = v != null && live.containsKey(v.id) ? exit(v, index) : chair.getLocation();
            chair.remove();
            if (seatCarrier != null && isVehiclePart(seatCarrier)) seatCarrier.remove();
            // not someone teleported away meanwhile (a command, a world change): only a rider still by the seat steps out
            if (rider instanceof Player p && p.isOnline() && !p.isDead() && !p.isInsideVehicle() && p.getWorld().equals(exit.getWorld())
                    && p.getLocation().distanceSquared(exit) < 64) {
                exit.setYaw(p.getYaw());
                exit.setPitch(p.getPitch());
                p.teleport(exit);
            }
        });
    }

    /** A safe spot beside the vehicle for a rider of this seat (VehicleSeats.exits, in order); on top of it if none. */
    private Location exit(LiveVehicle v, int seat) {
        // off something up in the air (a broom, a balloon chair, a pogo stick mid-bounce): beside the seat, at its height
        if (v.spec.fun() != null && v.spec.fun().airborne() && !v.st.onGround) {
            Location air = FunView.airExit(v, exitTries(v, seat).subList(0, Math.min(4, exitTries(v, seat).size())));
            if (air != null) return air;
        }
        Location safe = safeExit(v, seat);
        if (safe != null) return safe;
        if (v.driven) {
            // a vehicle that drives on by itself: never on its roof (it drives off from under them): a safe spot further out
            Location wide = safeNear(v.world, v.st.x, v.st.y, v.st.z, 5);
            if (wide != null) return wide;
        }
        double[] top = exitTries(v, seat).getLast();
        return new Location(v.world, top[0], top[1], top[2]);
    }

    /**
     * Is this player sitting in a boat (a vehicle that floats, e.g. the 통통배), in any seat? Content plugins use it for what
     * fishing from a boat changes (the economy's fisher bonus).
     */
    public boolean ridingBoat(Player p) {
        Long id = p == null ? null : partOf(p.getVehicle());
        LiveVehicle v = id == null ? null : live.get(id);
        return v != null && boatSeat(v.spec, v.seatOf(p));
    }

    /** A seat (index, -1 = not one of its riders) of a vehicle of this kind is a seat in a boat. */
    static boolean boatSeat(VehicleSpec spec, int seat) {
        return spec != null && spec.floats() && seat >= 0;
    }

    /**
     * Where someone may be brought to a player sitting in a vehicle (/tpa to a rider: their own spot is a seat above the
     * ground): the safe spot beside their seat a rider steps out to. null = they ride no vehicle, or there is none.
     */
    public Location besideRider(Player rider) {
        Long id = partOf(rider.getVehicle());
        LiveVehicle v = id == null ? null : live.get(id);
        int seat = v == null ? -1 : v.seatOf(rider);
        if (seat < 0) return null;
        Location at = safeExit(v, seat);
        if (at != null) at.setYaw(rider.getYaw());
        return at;
    }

    private List<double[]> exitTries(LiveVehicle v, int seat) {
        int at = Math.min(seat, v.spec.seats().size() - 1);
        List<double[]> tries = new ArrayList<>();
        if (v.train != null) tries.addAll(v.train.exits(v, at));   // beside the seat's own unit
        else for (VehicleSpec.Vec t : VehicleSeats.exits(v.spec, v.spec.seats().get(at))) tries.add(VehiclePhysics.world(v.st.x, v.st.y, v.st.z, v.st.yaw, t));
        return tries;
    }

    /** A safe spot beside the vehicle for a rider of this seat (in the water beside a boat with no shore), or null. */
    private Location safeExit(LiveVehicle v, int seat) {
        List<double[]> tries = exitTries(v, seat);
        for (double[] c : tries) {
            int bx = (int) Math.floor(c[0]), bz = (int) Math.floor(c[2]), by = (int) Math.floor(c[1] + 0.01);
            if (!v.world.isChunkLoaded(bx >> 4, bz >> 4)) continue;
            for (int dy : new int[]{0, 1, -1}) {
                Block feet = v.world.getBlockAt(bx, by + dy, bz);
                if (safe(feet)) return new Location(v.world, bx + 0.5, feet.getY() + floorHeight(feet.getRelative(BlockFace.DOWN)), bz + 0.5);
            }
        }
        return v.spec.floats() ? wetExit(v, tries) : null;
    }

    /**
     * A safe spot to stand (feet and head free, solid ground that does not burn under) on square rings 2 .. radius blocks
     * around (x, y, z), nearest first (VehicleSeats#around), in loaded chunks only; null when there is none.
     */
    public Location safeNear(World w, double x, double y, double z, int radius) {
        if (w == null) return null;
        double[] c = VehicleSeats.firstSafe(VehicleSeats.around(x, y, z, radius), t -> {
            int bx = (int) Math.floor(t[0]), bz = (int) Math.floor(t[2]);
            return w.isChunkLoaded(bx >> 4, bz >> 4) && t[1] > w.getMinHeight() && t[1] < w.getMaxHeight() - 1
                    && safe(w.getBlockAt(bx, (int) t[1], bz));
        });
        if (c == null) return null;
        Block feet = w.getBlockAt((int) Math.floor(c[0]), (int) c[1], (int) Math.floor(c[2]));
        return new Location(w, c[0], feet.getY() + floorHeight(feet.getRelative(BlockFace.DOWN)), c[2]);
    }

    /** Whether someone can stand where this location's feet are (feet and head free, solid ground under); false in an unloaded chunk. */
    public boolean safeAt(Location at) {
        if (at == null || at.getWorld() == null) return false;
        World w = at.getWorld();
        int bx = at.getBlockX(), bz = at.getBlockZ();
        if (!w.isChunkLoaded(bx >> 4, bz >> 4) || at.getY() <= w.getMinHeight() || at.getY() >= w.getMaxHeight() - 1) return false;
        return safe(w.getBlockAt(bx, (int) Math.floor(at.getY() + 0.01), bz));
    }

    private static boolean safe(Block feet) {
        Block below = feet.getRelative(BlockFace.DOWN);
        return feet.isPassable() && !feet.isLiquid() && feet.getRelative(BlockFace.UP).isPassable() && !below.isPassable()
                && below.getType() != Material.LAVA && below.getType() != Material.MAGMA_BLOCK && below.getType() != Material.CAMPFIRE;
    }

    /** How much of the block below sticks up into the feet block (a slab below a slab... is 0 here: full blocks). */
    private static double floorHeight(Block below) {
        double top = 0;
        for (var bb : below.getCollisionShape().getBoundingBoxes()) top = Math.max(top, bb.getMaxY());
        return Math.max(0, top - 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMount(EntityMountEvent e) {
        // only players get in (a vehicle's own chair sits on its carrier)
        if (isVehiclePart(e.getMount()) && !(e.getEntity() instanceof Player) && !isVehiclePart(e.getEntity())
                && !seatingGuest.contains(e.getEntity().getUniqueId())   // (a guest another plugin seats: seatGuest)
                && !dev.stsv.core.emote.RiderPuppet.isPuppet(e.getEntity())) e.setCancelled(true);   // (a standing rider's puppet may)
    }

    /** Ctrl = siren (patrol car), once per press (DriveInput.presses). Space (the horn) is read every tick: see horn. */
    @EventHandler
    public void onInput(PlayerInputEvent e) {
        Player p = e.getPlayer();
        DriveInput now = DriveInput.of(e.getInput());
        DriveInput before = inputs.put(p.getUniqueId(), now);
        Long id = partOf(p.getVehicle());
        LiveVehicle v = id == null ? null : live.get(id);
        if (v == null || v.seatOf(p) != 0) return;
        // 작업기: Ctrl on a vehicle with tools (and no siren) switches the tool
        if (v.spec.lights() == null && v.tool != null && DriveInput.pressed(before != null && before.sprint(), now.sprint())) tools.ctrl(v, p);
        for (DriveInput.Press press : DriveInput.presses(before, now, v.spec.lights() != null)) {
            if (press == DriveInput.Press.SIREN) {
                v.siren = !v.siren;
                HudModule.flash(p, Lang.mm(v.siren ? "vehicle.siren-on" : "vehicle.siren-off"));
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Pulling a hand cart (CartPull, PullSpeed)
    // ------------------------------------------------------------------------------------------

    /** The quiet "let go" message (a flash); every other reason to let go is a chat line. */
    private static final String LET_GO = "vehicle.pull-let-go";

    /** A right-click on a cart: its puller lets go; sneaking: the bed (the handles: pick up); else take the handles. */
    private void cartClick(LiveVehicle v, Player p, Entity clicked) {
        if (p.getUniqueId().equals(v.puller)) {
            release(v, LET_GO);
            return;
        }
        if (p.isSneaking()) {
            if (v.spec.cargo() == null || clicked.equals(v.handle)) pickUp(v, p);
            else bedClick(v, p, 0);
            return;
        }
        takeHandles(v, p);
    }

    private void takeHandles(LiveVehicle v, Player p) {
        if (p.getGameMode() == GameMode.SPECTATOR) return;
        Long other = pulling.get(p.getUniqueId());
        if (other != null && other != v.id) {
            refuse(p, Lang.mm("vehicle.pull-already"));
            return;
        }
        if (v.puller != null) {
            refuse(p, Lang.mm("vehicle.pull-taken"));
            return;
        }
        if (!mayDrive(v, p)) {
            refuse(p, Lang.mm("vehicle.pull-denied", "owner", v.ownerName));
            return;
        }
        if (v.cargoViewer != null) {
            refuse(p, Lang.mm("vehicle.cargo-busy"));
            return;
        }
        v.puller = p.getUniqueId();
        v.pullerSprinting = p.isSprinting();
        v.rolled = 0;
        pulling.put(p.getUniqueId(), v.id);
        PullSpeed.apply(p.getAttribute(Attribute.MOVEMENT_SPEED), feel.pullSlowdown(v, ticks, weightEpoch), v.pullerSprinting);
        if (v.pullerSprinting) noSprint(p);
        v.world.playSound(at(v), Sound.BLOCK_WOODEN_TRAPDOOR_CLOSE, SoundCategory.NEUTRAL, 0.5f, 0.8f);
        HudModule.flash(p, Lang.mm("vehicle.pulling", "percent", Math.round(v.spec.pull().slowdown() * 100)));
    }

    /**
     * Blocks a tick a cart moves at most behind this puller: their own walk as it is now, slowed by the cart
     * ({@link CartPull#maxMove}). Flying (creative) is not walking: the cart keeps up as it can.
     */
    private static double cartPace(Player p) {
        AttributeInstance speed = p.getAttribute(Attribute.MOVEMENT_SPEED);
        return p.isFlying() || speed == null ? CartPull.MAX_MOVE : CartPull.maxMove(speed.getValue());
    }

    /**
     * The cart's puller, or null; someone who can no longer pull it (gone, dead, elsewhere, riding) lets go, and so
     * does whoever takes to the air (an elytra, a riptide: the slowed walk does not hold them back there).
     */
    private Player puller(LiveVehicle v) {
        if (v.puller == null) return null;
        Player p = Bukkit.getPlayer(v.puller);
        if (p == null || !p.isValid() || p.isDead() || !p.getWorld().equals(v.world) || p.isInsideVehicle()
                || p.getGameMode() == GameMode.SPECTATOR || p.isGliding() || p.isRiptiding()) {
            release(v, p == null ? null : "vehicle.pull-lost");
            return null;
        }
        return p;
    }

    /** After the cart followed its puller this tick: too far from the handles (stuck) = let go; sprinting gains nothing. */
    private void pulled(LiveVehicle v, Player p) {
        Location at = p.getLocation();
        if (CartPull.tooFar(v.st, v.spec, at.getX(), at.getY(), at.getZ())) {
            release(v, "vehicle.pull-stuck");
            return;
        }
        boolean sprinting = p.isSprinting();
        if (sprinting) noSprint(p);
        // the speed modifier follows the sprint, and (now and then) the load and the slope (VehicleFeel)
        if (sprinting != v.pullerSprinting || Math.floorMod(ticks + v.id, 10) == 0) {
            v.pullerSprinting = sprinting;
            PullSpeed.apply(p.getAttribute(Attribute.MOVEMENT_SPEED), feel.pullSlowdown(v, ticks, weightEpoch), sprinting);
        }
    }

    /**
     * Stops a puller's sprint: the client sprints on its own, and only stops (and cannot start again) while it thinks
     * its food is 6 or less, so it is told that (the real food is unchanged, and the next health update or letting go
     * tells it the truth; the server's HUD shows the real one). Meanwhile the speed modifier takes the sprint's bonus away.
     */
    private static void noSprint(Player p) {
        if (p.getAllowFlight()) return;   // flying modes sprint whatever the food; the modifier is enough
        p.sendHealthUpdate(p.getHealth(), Math.min(6, p.getFoodLevel()), p.getSaturation());
    }

    /**
     * The puller lets go: their speed comes back (the modifier off, their real food re-sent) and the cart stops where
     * it is (it tips back onto its handles). key: what they are told (null = nothing; LET_GO = a flash, else chat).
     */
    void release(LiveVehicle v, String key) {
        if (v.puller == null) return;
        UUID id = v.puller;
        v.puller = null;
        v.pullerSprinting = false;
        v.st.speed = 0;
        v.dirty = true;
        pulling.remove(id, v.id);
        Player p = Bukkit.getPlayer(id);
        if (p == null) return;
        PullSpeed.remove(p.getAttribute(Attribute.MOVEMENT_SPEED));
        if (p.isOnline()) p.sendHealthUpdate();
        if (key == null || !p.isOnline()) return;
        if (key.equals(LET_GO)) {
            HudModule.flash(p, Lang.mm(key));
            v.world.playSound(at(v), Sound.BLOCK_WOODEN_TRAPDOOR_OPEN, SoundCategory.NEUTRAL, 0.4f, 0.7f);
        } else {
            p.sendMessage(Lang.msg(key));
        }
    }

    /** Whatever cart this player pulls, they let go of it. */
    private void releasePlayer(Player p, String key) {
        Long id = pulling.get(p.getUniqueId());
        if (id == null) return;
        LiveVehicle v = live.get(id);
        if (v != null && p.getUniqueId().equals(v.puller)) {
            release(v, key);
        } else {
            pulling.remove(p.getUniqueId());
            PullSpeed.remove(p.getAttribute(Attribute.MOVEMENT_SPEED));
        }
    }

    /** A cart rolling: now and then a quiet wooden roll (vehicles.yml pull.sound), by the distance it made. */
    private void rolling(LiveVehicle v, double moved) {
        VehicleSpec.Roll r = v.spec.pull().roll();
        if (r == null) return;
        v.rolled += moved;
        if (v.rolled < r.every()) return;
        v.rolled %= r.every();
        float pitch = r.pitch() * (0.94f + 0.12f * (float) Math.random());
        v.world.playSound(at(v), r.sound(), SoundCategory.NEUTRAL, r.volume(), Math.clamp(pitch, VehicleSounds.MIN_PITCH, VehicleSounds.MAX_PITCH));
    }

    /** Tips a cart onto its handles (let go) or levels it (pulled), turning smoothly over a few ticks. */
    private void tiltTo(LiveVehicle v, float tilt) {
        v.tiltShown = tilt;
        int ticks = 6;
        if (v.body != null) {
            v.body.setInterpolationDelay(0);
            v.body.setInterpolationDuration(ticks);
            v.body.setTransformation(body(v, tilt));
        }
        if (v.load != null && v.spec.cargo() != null) {
            v.load.setInterpolationDelay(0);
            v.load.setInterpolationDuration(ticks);
            v.load.setTransformation(load(v, tilt));
        }
    }

    @EventHandler
    public void onSneak(PlayerToggleSneakEvent e) {
        if (e.isSneaking() && pulling.containsKey(e.getPlayer().getUniqueId())) releasePlayer(e.getPlayer(), LET_GO);
    }

    @EventHandler
    public void onSprint(PlayerToggleSprintEvent e) {
        if (e.isSprinting() && pulling.containsKey(e.getPlayer().getUniqueId())) noSprint(e.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        releasePlayer(e.getPlayer(), null);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        releasePlayer(e.getPlayer(), "vehicle.pull-lost");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!pulling.containsKey(e.getPlayer().getUniqueId())) return;
        Location from = e.getFrom(), to = e.getTo();
        if (!from.getWorld().equals(to.getWorld()) || from.distanceSquared(to) > 1) releasePlayer(e.getPlayer(), "vehicle.pull-lost");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameMode(PlayerGameModeChangeEvent e) {
        if (e.getNewGameMode() == GameMode.SPECTATOR) releasePlayer(e.getPlayer(), "vehicle.pull-lost");
    }

    /** A puller getting into anything (a boat, a horse, a car's seat) lets go. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPullerMount(EntityMountEvent e) {
        if (e.getEntity() instanceof Player p && pulling.containsKey(p.getUniqueId())) releasePlayer(p, null);
    }

    // ------------------------------------------------------------------------------------------
    // Sounds: horn and engine (VehicleSounds)
    // ------------------------------------------------------------------------------------------

    /** Players near the vehicle who hear a sound of this volume (Minecraft: 16 blocks, or 16 x volume above 1). */
    private List<Player> listeners(LiveVehicle v, float volume) {
        double range = 16 * Math.max(1, volume) + 2;
        Location c = at(v);
        List<Player> out = new ArrayList<>();
        for (Player p : v.world.getPlayers()) if (p.getLocation().distanceSquared(c) <= range * range) out.add(p);
        return out;
    }

    /** Plays a sound bound to the body (it moves with the vehicle) to everyone in range; returns who was sent it. */
    List<Player> play(LiveVehicle v, String key, float volume, float pitch) {
        List<Player> to = listeners(v, volume);
        boolean bound = v.body != null && v.body.isValid();
        for (Player p : to) {
            if (bound) p.playSound(v.body, key, SoundCategory.NEUTRAL, volume, pitch);
            else p.playSound(at(v), key, SoundCategory.NEUTRAL, volume, pitch);
        }
        return to;
    }

    /** Stops a sound for everyone who was sent it. */
    private static void stop(Set<UUID> heard, String key) {
        for (UUID id : heard) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.stopSound(key, SoundCategory.NEUTRAL);
        }
        heard.clear();
    }

    /** The horn this tick: held = the driver holds space. */
    private void horn(LiveVehicle v, boolean held) {
        VehicleSpec.Horn h = v.spec.horn();
        if (h == null) return;
        switch (v.horn.tick(held, ticks, settings.horn())) {
            case START -> {
                if (settings.customHorn()) for (Player p : play(v, h.sound(), h.volume(), 1f)) v.hornHeard.add(p.getUniqueId());
                else honk(v, h);
            }
            case STOP -> hornOff(v, h, true);
            case NONE -> { }
        }
    }

    /** Stops the horn for everyone who was sent it and (tail) plays its short release. */
    private void hornOff(LiveVehicle v, VehicleSpec.Horn h, boolean tail) {
        if (v.hornHeard.isEmpty()) return;   // the vanilla horn: nothing to stop
        stop(v.hornHeard, h.sound());
        if (tail && h.release() != null) play(v, h.release(), h.volume(), 1f);
    }

    /**
     * Without the pack's sounds (vehicles.horn.custom-sound: false): the vanilla sound once or a few times (빵빵) per
     * press; holding does not make it longer.
     */
    /** The vehicle's own horn once (a celebration: tuning paid), if it has one. */
    void honkFor(LiveVehicle v) {
        VehicleSpec.Horn h = v.spec.horn();
        if (h != null) honk(v, h);
    }

    private void honk(LiveVehicle v, VehicleSpec.Horn h) {
        v.world.playSound(at(v), h.vanilla(), SoundCategory.NEUTRAL, h.volume(), h.pitch());
        for (int i = 1; i < h.times(); i++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (live.get(v.id) == v) v.world.playSound(at(v), h.vanilla(), SoundCategory.NEUTRAL, h.volume(), h.pitch());
            }, (long) i * h.gap());
        }
    }

    /** The engine while someone drives: the next segment as the last one starts fading, at the speed's pitch. */
    private void engine(LiveVehicle v, Player driver) {
        VehicleSpec.Engine e = v.spec.engine();
        // an engine with a start and a stop idles on while riders are left in (VehicleFeelView#runsWithout)
        if (e == null || (driver == null && !feel.runsWithout(v)) || !settings.engine()) {
            if (v.engineOn) engineOff(v);
            return;
        }
        if (v.engineOn && ticks < v.engineAt) return;
        double top = Math.min(v.spec.speed(), v.spec.cap(settings.maxSpeed()));
        float pitch = VehicleSounds.enginePitch(v.st.speed, top, e);
        float volume = VehicleSounds.engineVolume(v.st.speed, top, e, settings.engineVolume());
        v.engineOn = true;
        v.engineAt = ticks + VehicleSounds.engineGap(e.segmentTicks(), pitch);
        if (volume > 0.005f) for (Player p : play(v, e.sound(), volume, pitch)) v.engineHeard.add(p.getUniqueId());
    }

    private void engineOff(LiveVehicle v) {
        v.engineOn = false;
        VehicleSpec.Engine e = v.spec.engine();
        if (e != null) stop(v.engineHeard, e.sound());
        v.engineHeard.clear();
    }

    /** Every sound of the vehicle stops now (tail: a sounding horn plays its release). */
    private void quiet(LiveVehicle v, boolean tail) {
        VehicleSpec.Horn h = v.spec.horn();
        v.horn.cut(ticks, settings.horn());
        if (h != null) hornOff(v, h, tail);
        engineOff(v);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (net != null) net.forget(p);
        glideOf.remove(p.getUniqueId());
        releasePlayer(p, null);
        tuner.quit(p);
        testDrives.quit(p);
        lastClick.remove(p.getUniqueId());
        inputs.remove(p.getUniqueId());
        Long id = partOf(p.getVehicle());
        LiveVehicle v = id == null ? null : live.get(id);
        if (v != null) {
            int seat = v.seatOf(p);
            if (seat >= 0) leave(v, seat);   // they log in next time beside the vehicle, not inside it
        }
    }

    @EventHandler
    public void onAttack(PrePlayerAttackEntityEvent e) {
        if (isVehiclePart(e.getAttacked())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (isVehiclePart(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        PullSpeed.remove(e.getPlayer().getAttribute(Attribute.MOVEMENT_SPEED));   // transient, but never left on anyone
        deliverOwed(e.getPlayer());
    }

    // ------------------------------------------------------------------------------------------
    // Picking up, sending back
    // ------------------------------------------------------------------------------------------

    private void pickUp(LiveVehicle v, Player p) {
        boolean own = p.getUniqueId().equals(v.owner);
        boolean[] taken = v.taken();
        boolean passengers = false;
        for (int i = 1; i < taken.length; i++) passengers |= taken[i];
        if (VehicleAccess.ejectPassengers(v.owner, p.getUniqueId(), admin(p), taken.length > 0 && taken[0], passengers)
                && v.puller == null && v.cargoViewer == null && v.cargoEmpty() && (!own || room(p))) {
            // only passengers aboard: they step out beside it (VehicleSeats exits), then it is picked up
            for (int i = 1; i < taken.length; i++) {
                Player rider = v.rider(i);
                if (rider == null) continue;
                leave(v, i);
                rider.sendMessage(Lang.msg("vehicle.passenger-out", "owner", v.ownerName));
            }
        }
        VehicleAccess.PickUp r = VehicleAccess.pickUp(v.owner, p.getUniqueId(), admin(p), v.hasRiders(), v.puller != null, v.cargoEmpty(),
                v.cargoViewer != null);
        switch (r) {
            case NOT_OWNER -> refuse(p, Lang.mm("vehicle.not-owner", "owner", v.ownerName));
            case RIDERS -> refuse(p, Lang.mm("vehicle.riders"));
            case PULLED -> refuse(p, Lang.mm("vehicle.pull-taken"));
            case VIEWER -> refuse(p, Lang.mm("vehicle.cargo-busy"));
            case CARGO -> refuse(p, Lang.mm("vehicle.cargo-not-empty"));
            case OK -> {
                if (own && !room(p)) {
                    refuse(p, Lang.mm("vehicle.no-room-inventory"));
                    return;
                }
                if (!own) {
                    recall(v.id, p);   // an admin: back to its owner
                    return;
                }
                long token = newToken();
                CustomItem item = v.item;
                VehicleStore.Row back = new VehicleStore.Row(v.id, item.key().asString(), v.owner, v.ownerName, VehicleStore.State.WORLD, 0,
                        v.pos(), encode(v.cargo), 0, 0);
                store.move(v.id, v.pos(), System.currentTimeMillis());
                despawn(v, false);
                busy.add(v.id);
                store.takeIn(v.id, token, false, System.currentTimeMillis()).whenComplete((ok, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    busy.remove(back.id());
                    if (err != null || !Boolean.TRUE.equals(ok)) {
                        parked.put(back.id(), back);   // still in the world: show it again
                        spawnSoon = true;
                        p.sendMessage(Lang.msg("vehicle.error"));
                        return;
                    }
                    ItemStack it = itemFor(item, back.id(), token, back.owner(), back.ownerName());
                    tools.drill.pickedUp(back.id(), tools.specOf(item), p);   // 굴착 차량: its 부품 come out with it
                    if (p.isOnline() && room(p) && p.getInventory().addItem(it).isEmpty()) {
                        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 0.9f);
                        p.sendMessage(Lang.msg("vehicle.picked-up", "vehicle", label(item)));
                        return;
                    }
                    // they left (or filled their inventory) while it was stored: owed, so the item is handed over later
                    // (the mailbox, or their next join) and never lost; an ITEM row with no item would be gone for good
                    store.owe(back.id(), token, System.currentTimeMillis()).whenComplete((owed, err2) -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (err2 != null || !Boolean.TRUE.equals(owed)) {
                            plugin.getLogger().warning("[탈것] #" + back.id() + " 회수한 아이템을 주지 못했고 돌려줄 예정으로도 못 바꿈: /관리자 탈것 회수 " + back.id());
                            return;
                        }
                        deliver(back.owner(), back.id(), token, it, "vehicle.picked-up-later");
                    }));
                }));
            }
        }
    }

    /**
     * Sends a vehicle back to its owner as an item (/관리자 탈것 회수, an admin picking up someone's vehicle, one fallen out
     * of the world). Wherever it is: in the world (shown or not), or an item (a new token: the old item stops working).
     * Its bed's load stays with it.
     */
    void recall(long id, CommandSender by) {
        recall(id, by, "vehicle.returned");
    }

    /**
     * /관리자 야생초기화 (WorldsModule, before those worlds unload): every vehicle standing in them goes back to its owner as
     * an item (owed: the mailbox, or their next join), told why. Its bed's load stays with its number (a bed is never in
     * an item: it is there again when the vehicle is placed). The new worlds have the same names but new ids: left
     * standing, those vehicles would never be shown again.
     */
    public void worldsReset(java.util.Collection<World> worlds) {
        Set<UUID> uids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (World w : worlds) {
            uids.add(w.getUID());
            names.add(w.getName());
        }
        Set<Long> ids = new java.util.TreeSet<>();
        for (LiveVehicle v : live.values()) if (uids.contains(v.world.getUID()) || names.contains(v.world.getName())) ids.add(v.id);
        for (VehicleStore.Row r : parked.values()) {
            if (r.pos() != null && (uids.contains(r.pos().world()) || names.contains(r.pos().worldName()))) ids.add(r.id());
        }
        sendHome(ids, "야생월드 초기화");
    }

    /**
     * At start and after a wild reset: vehicles whose world is no more (VehicleStore#worldGone: a world of that name with
     * another id, or none and no folder of that name) go back to their owners as {@link #worldsReset} does. A world that
     * is only not loaded now (its folder is there) keeps its vehicles.
     */
    public void returnStranded() {
        Set<Long> ids = new java.util.TreeSet<>();
        for (VehicleStore.Row r : parked.values()) {
            if (r.pos() == null) continue;
            String name = r.pos().worldName();
            if (VehicleStore.worldGone(Bukkit.getWorld(r.pos().world()) != null, name != null && Bukkit.getWorld(name) != null,
                    name != null && new java.io.File(Bukkit.getWorldContainer(), name).isDirectory())) ids.add(r.id());
        }
        sendHome(ids, "월드가 없어짐");
    }

    private void sendHome(Set<Long> ids, String why) {
        if (ids.isEmpty()) return;
        plugin.getLogger().info("[탈것] " + why + ": 탈것 " + ids.size() + "대를 주인에게 아이템으로 돌려보냄 " + ids);
        for (long id : ids) recall(id, null, "vehicle.returned-world");
    }

    /** {@link #recall(long, CommandSender)}, telling the owner with this message (with {id}) when it is handed over. */
    private void recall(long id, CommandSender by, String tell) {
        if (busy.contains(id)) {
            if (by != null) by.sendMessage(Lang.msg("vehicle.admin-busy", "id", id));
            return;
        }
        if (away.containsKey(id)) {
            if (by != null) by.sendMessage(Lang.msg("vehicle.admin-away", "id", id));
            return;
        }
        LiveVehicle v = live.get(id);
        if (v != null) {
            syncCargo(v);
            store.move(id, v.pos(), System.currentTimeMillis());
            flushCargo(v);   // its bed as it is now (if it changed since last saved)
            despawn(v, false);
        }
        VehicleStore.Row parkedRow = parked.remove(id);
        parkedLoads.remove(id);
        busy.add(id);
        long token = newToken(), now = System.currentTimeMillis();
        boolean inWorld = v != null || parkedRow != null;
        var step = inWorld ? store.takeIn(id, token, true, now) : store.reissue(id, token, now);
        step.thenCompose(ok -> store.get(id).thenApply(row -> Boolean.TRUE.equals(ok) ? row : null))
                .whenComplete((row, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    busy.remove(id);
                    if (err != null || row == null) {
                        if (parkedRow != null) parked.put(id, parkedRow);
                        if (v != null) {
                            parked.put(id, new VehicleStore.Row(id, v.item.key().asString(), v.owner, v.ownerName, VehicleStore.State.WORLD, 0,
                                    v.pos(), v.cargoBytes, 0, 0));
                            spawnSoon = true;
                        }
                        if (by != null) by.sendMessage(Lang.msg("vehicle.admin-unknown", "id", id));
                        return;
                    }
                    if (trainSaved.remove(id) != null) trains.delete(id);   // an item now: placed again, it stands straight
                    Optional<CustomItem> item = plugin.content().item(row.item()).filter(CustomItem::isVehicle);
                    if (item.isEmpty()) {
                        if (by != null) by.sendMessage(Lang.msg("vehicle.admin-unknown", "id", id));
                        return;
                    }
                    deliver(row.owner(), id, token, itemFor(item.get(), id, token, row.owner(), row.ownerName()), tell);
                    if (by != null) by.sendMessage(Lang.msg("vehicle.returned-owner", "id", id, "owner", row.ownerName()));
                }));
    }

    /**
     * Hands an owed vehicle's item to its owner: the mailbox (economy server), else now if online with room, else on join.
     * tell: the message (with {id}) the owner gets when it is handed over while they are online (null = none).
     */
    private void deliver(UUID owner, long id, long token, ItemStack it, String tell) {
        BiConsumer<UUID, ItemStack> box = mailbox;
        Player o = Bukkit.getPlayer(owner);
        if (box == null && (o == null || !room(o))) {
            if (o != null) o.sendMessage(Lang.msg("vehicle.owed-waiting"));
            return;   // stays OWED: handed over when they join with room
        }
        String holder = box != null ? VehicleStore.ELSEWHERE : null;   // a mailbox: elsewhere (VehicleLedger); handed over: seen on them
        store.delivered(id, token, holder, System.currentTimeMillis()).whenComplete((ok, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (err != null || !Boolean.TRUE.equals(ok)) return;
            if (box != null) box.accept(owner, it);
            else {
                Player now = Bukkit.getPlayer(owner);
                if (now != null) give(now, it);
            }
            Player now = Bukkit.getPlayer(owner);
            if (now != null && tell != null) now.sendMessage(Lang.msg(tell, "id", id));
        }));
    }

    private void deliverOwed(Player p) {
        store.owed(p.getUniqueId()).thenAccept(rows -> Bukkit.getScheduler().runTask(plugin, () -> {
            for (VehicleStore.Row r : rows) {
                plugin.content().item(r.item()).filter(CustomItem::isVehicle)
                        .ifPresent(item -> deliver(r.owner(), r.id(), r.token(), itemFor(item, r.id(), r.token(), r.owner(), r.ownerName()),
                                "vehicle.owed-delivered"));
            }
        }));
    }

    // ------------------------------------------------------------------------------------------
    // The storage bed
    // ------------------------------------------------------------------------------------------

    /** The bed's chest view: one page (45 slots) and a row of buttons. */
    static final class CargoHolder implements InventoryHolder {
        final long vehicle;
        final int page;
        Inventory inventory;

        CargoHolder(long vehicle, int page) {
            this.vehicle = vehicle;
            this.page = page;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    /** The button row is the view's last row: previous page at its start, the info in its middle, next page at its end. */
    private static int prev(Inventory inv) {
        return inv.getSize() - 9;
    }

    private static int info(Inventory inv) {
        return inv.getSize() - 5;
    }

    private static int next(Inventory inv) {
        return inv.getSize() - 1;
    }

    /** Fills a view's slots past the bed's end (its last page part full). */
    private static ItemStack locked() {
        return button(Material.LIGHT_GRAY_STAINED_GLASS_PANE, " ", null);
    }

    private void openCargo(LiveVehicle v, Player p, int page) {
        net.kyori.adventure.text.Component seal = sealed(v.id);
        if (seal != null) {   // 출발 터미널: inspected and sealed until its dock
            refuse(p, seal);
            return;
        }
        VehicleSpec.Cargo c = v.spec.cargo();
        UUID id = p.getUniqueId();
        boolean other = v.cargoViewer != null && !v.cargoViewer.equals(id);
        switch (VehicleAccess.openCargo(v.owner, id, admin(p), trusted(v.owner, id), granted(v.owner, id), other, v.st.speed != 0, v.puller != null)) {
            case DENIED -> {
                refuse(p, Lang.mm("vehicle.cargo-denied", "owner", v.ownerName));
                return;
            }
            case BUSY -> {
                refuse(p, Lang.mm("vehicle.cargo-busy"));
                return;
            }
            case PULLED -> {
                refuse(p, Lang.mm("vehicle.cargo-pulled"));
                return;
            }
            case MOVING -> {
                refuse(p, Lang.mm("vehicle.cargo-moving"));
                return;
            }
            case OK -> { }
        }
        syncCargo(v);
        if (v.cargo == null) v.cargo = resized(null, v.spec);
        int pages = CargoPages.pages(v.cargo.length);   // a load left past a smaller bed (fewer slots in the file) stays reachable
        page = CargoPages.clamp(page, pages);
        CargoHolder h = new CargoHolder(v.id, page);
        String name = Text.plain(label(v.item));
        int shownPage = page + 1, shownPages = pages;
        if (v.train != null && v.spec.train().trailers().size() > 1) {
            // a train of several trailers: its pages in a group per trailer ("... · 트레일러 2 짐칸 (1/8)"), turned through in one go
            int[] g = v.train.group(page);
            name += " · " + Lang.raw("vehicle.train-trailer", "n", g[0]);
            shownPage = page - g[1] + 1;
            shownPages = g[2];
        }
        Inventory inv = Bukkit.createInventory(h, CargoPages.viewSize(v.cargo.length), Lang.mm("vehicle.cargo-title", "vehicle",
                name, "page", shownPage, "pages", shownPages));
        h.inventory = inv;
        List<ItemStack> shown = CargoPages.page(v.cargo, page);
        for (int i = 0; i < prev(inv); i++) inv.setItem(i, CargoPages.inBed(v.cargo.length, page, i) ? shown.get(i) : locked());
        for (int i = prev(inv); i <= next(inv); i++) inv.setItem(i, button(Material.GRAY_STAINED_GLASS_PANE, " ", null));
        if (page > 0) inv.setItem(prev(inv), button(Material.ARROW, Lang.raw("vehicle.cargo-prev"), null));
        if (page < pages - 1) inv.setItem(next(inv), button(Material.ARROW, Lang.raw("vehicle.cargo-next"), null));
        v.cargoInv = inv;
        v.cargoPage = page;
        inv.setItem(info(inv), infoButton(v));
        v.cargoViewer = p.getUniqueId();
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.6f, 1.0f);
    }

    private static ItemStack button(Material m, String name, String lore) {
        ItemStack s = new ItemStack(m);
        s.editMeta(meta -> {
            meta.itemName(Text.item(name));
            if (lore != null) meta.lore(List.of(Text.item(lore)));
            meta.getPersistentDataContainer().set(BUTTON, PersistentDataType.BYTE, (byte) 1);
            meta.setMaxStackSize(1);
        });
        return s;
    }

    /** What the open page holds goes into the bed (and the shown load follows). Saved when it changed. */
    private void syncCargo(LiveVehicle v) {
        if (v.cargo == null || v.cargoInv == null) return;
        Inventory inv = v.cargoInv;
        int view = prev(inv);
        ItemStack[] before = v.cargo.clone();   // the stacks are replaced by clones below, never changed in place
        boolean changed = CargoPages.store(v.cargo, v.cargoPage, i -> {
            if (i >= view) return null;   // a small view (one short page): only its rows, all of the bed
            ItemStack now = inv.getItem(i);
            return now == null || now.isEmpty() ? null : now.clone();
        });
        if (!changed) return;
        // things came or went (not just moved between slots): the load's trip starts again here
        cargoChanged(v, !CargoWeights.sameContents(before, v.cargo, VehicleModule::cargoKey, ItemStack::isSimilar, ItemStack::getAmount));
        ItemStack info = v.cargoInv.getItem(info(v.cargoInv));
        if (info != null && v.spec.cargo() != null) v.cargoInv.setItem(info(v.cargoInv), infoButton(v));
    }

    private void closeCargo(LiveVehicle v) {
        if (v.cargoViewer == null) return;
        syncCargo(v);
        flushCargo(v);
        Player p = Bukkit.getPlayer(v.cargoViewer);
        Inventory inv = v.cargoInv;
        v.cargoViewer = null;
        v.cargoInv = null;
        if (p != null && inv != null && p.getOpenInventory().getTopInventory() == inv) p.closeInventory();
    }

    /** The bed is closed for whoever has it open once they walk away or the vehicle moves. */
    private void watchCargo(LiveVehicle v) {
        Player p = Bukkit.getPlayer(v.cargoViewer);
        if (p == null || p.getOpenInventory().getTopInventory() != v.cargoInv) {
            syncCargo(v);
            flushCargo(v);
            v.cargoViewer = null;
            v.cargoInv = null;
            return;
        }
        if (v.st.speed != 0 || v.puller != null || !p.getWorld().equals(v.world)
                || (v.train != null ? v.train.distanceSquared(v, p.getLocation()) : p.getLocation().distanceSquared(at(v))) > 64) closeCargo(v);
    }

    private LiveVehicle cargoOf(Inventory top) {
        if (!(top.getHolder(false) instanceof CargoHolder h)) return null;
        LiveVehicle v = live.get(h.vehicle);
        return v != null && v.cargoInv == top ? v : null;
    }

    @EventHandler
    public void onCargoClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof CargoHolder h)) return;
        LiveVehicle v = cargoOf(top);
        if (v == null) {
            e.setCancelled(true);   // a page that is no longer the bed's (closed under it)
            return;
        }
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);   // could gather the buttons
            return;
        }
        if (e.getClickedInventory() == top && (e.getSlot() >= prev(top) || !CargoPages.inBed(v.cargo.length, h.page, e.getSlot()))) {
            e.setCancelled(true);   // the button row, or a locked slot past the bed's end
            int slot = e.getSlot();
            if (slot == prev(top) || slot == next(top)) {
                Player p = (Player) e.getWhoClicked();
                int to = h.page + (slot == next(top) ? 1 : -1);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (cargoOf(top) != v) return;
                    syncCargo(v);
                    v.cargoViewer = null;
                    openCargo(v, p, to);
                });
            }
            return;
        }
        if (v.spec.cargo() != null && v.spec.cargo().accepts() != null && e.getWhoClicked() instanceof Player p) {
            // a hold that takes only some things (the 굴착 차량: ore and blocks)
            CargoGuard.Move m = CargoGuard.click(e, top);
            if (m.refused() || (m.in() != null && m.inAmount() > 0 && !cargoAccepts(v.spec, m.in()))) {
                e.setCancelled(true);
                if (!m.refused()) refuse(p, Lang.mm(onlyKey(v.spec)));
                return;
            }
        }
        if (cargoWeight != null && e.getWhoClicked() instanceof Player p && !payloadAllows(v, p, e, top)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (cargoOf(top) == v) syncCargo(v);
        });
    }

    /** "vehicle.cargo-only-minerals": what a hold with a filter says when it refuses something. */
    private static String onlyKey(VehicleSpec s) {
        return "vehicle.cargo-only-" + s.cargo().accepts();
    }

    private final Map<String, java.util.function.Predicate<ItemStack>> cargoFilters = new HashMap<>();

    /**
     * What a content plugin adds to a named hold filter ({@code vehicle.cargo.accepts: minerals}): things of its own that
     * such a hold takes too (the economy server: its 광부's finds). The core's own rule ({@link DrillRules#mineral} and any
     * block, for "minerals") still holds; null takes the plugin's part away again.
     */
    public void cargoFilter(String name, java.util.function.Predicate<ItemStack> also) {
        if (also == null) cargoFilters.remove(name);
        else cargoFilters.put(name, also);
    }

    /** Does this vehicle's hold take this item (a hold without a filter: anything)? */
    public boolean cargoAccepts(VehicleSpec spec, ItemStack it) {
        String name = spec == null || spec.cargo() == null ? null : spec.cargo().accepts();
        if (name == null || it == null || it.isEmpty()) return true;
        java.util.function.Predicate<ItemStack> also = cargoFilters.get(name);
        try {
            if (also != null && also.test(it)) return true;
        } catch (RuntimeException ex) {
            // (the plugin's part failed: the core's rule alone)
        }
        if (!name.equals("minerals")) return also == null;   // a name nobody knows: no filter
        boolean custom = it.hasItemMeta() && it.getPersistentDataContainer().has(CustomItem.idKey(), PersistentDataType.STRING);
        return !custom && DrillRules.holdTakes(it.getType().getKey().toString(), it.getType().isBlock() && it.getType().isOccluding());
    }

    /**
     * 적재 무게: lets a click through only if the bed stays within the payload (else cancelled, with a message). A shift-click
     * of a stack that does not all fit moves what fits.
     */
    private boolean payloadAllows(LiveVehicle v, Player p, InventoryClickEvent e, Inventory top) {
        CargoGuard.Move m = CargoGuard.click(e, top);
        if (m.refused()) {
            e.setCancelled(true);
            return false;
        }
        if (m.in() == null || m.inAmount() <= 0) return true;
        double now = weightNow(v), unit = weightOf(m.in().asOne()), out = weightOf(m.out());
        double adding = unit * m.inAmount();
        if (CargoWeights.fits(now - out, adding, payload(v))) return true;
        e.setCancelled(true);
        if (e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY && e.getClickedInventory() != null) {
            int n = CargoWeights.fitting(now, unit, m.inAmount(), payload(v));
            if (n > 0) {
                ItemStack part = m.in().clone();
                part.setAmount(n);
                int left = 0;
                for (ItemStack l : top.addItem(part).values()) left += l.getAmount();
                int moved = n - left;
                ItemStack source = e.getClickedInventory().getItem(e.getSlot());
                if (source != null && moved > 0) source.setAmount(source.getAmount() - moved);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (cargoOf(top) == v) syncCargo(v);
                });
            }
        }
        tooHeavy(v, p, now, adding);
        return false;
    }

    @EventHandler
    public void onCargoDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof CargoHolder)) return;
        LiveVehicle v = cargoOf(top);
        for (int raw : e.getRawSlots()) {
            if (v == null || (raw < top.getSize() && (raw >= prev(top) || !CargoPages.inBed(v.cargo.length, ((CargoHolder) top.getHolder(false)).page, raw)))) {
                e.setCancelled(true);
                return;
            }
        }
        if (v.spec.cargo() != null && v.spec.cargo().accepts() != null && e.getWhoClicked() instanceof Player p
                && CargoGuard.dragged(e, top) > 0 && !cargoAccepts(v.spec, e.getOldCursor())) {
            e.setCancelled(true);
            refuse(p, Lang.mm(onlyKey(v.spec)));
            return;
        }
        if (cargoWeight != null && e.getWhoClicked() instanceof Player p) {
            int added = CargoGuard.dragged(e, top);
            double now = weightNow(v), adding = added * weightOf(e.getOldCursor().asOne());
            if (!CargoWeights.fits(now, adding, payload(v))) {
                e.setCancelled(true);
                tooHeavy(v, p, now, adding);
                return;
            }
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (cargoOf(top) == v) syncCargo(v);
        });
    }

    @EventHandler
    public void onCargoClose(InventoryCloseEvent e) {
        LiveVehicle v = cargoOf(e.getInventory());
        if (v == null) return;
        syncCargo(v);
        flushCargo(v);   // closed: what was done in it is saved now
        v.cargoViewer = null;
        v.cargoInv = null;
        if (e.getPlayer() instanceof Player p) p.playSound(p.getLocation(), Sound.BLOCK_BARREL_CLOSE, 0.6f, 1.0f);
    }

    /**
     * The load model a bed shows: by the fuller of its slots and its weight over its payload ({@link CargoStages}; without a
     * weight hook: the slots). The weight is the remembered one ({@link WeightCache}: only changed slots are weighed again).
     */
    private int stageOf(LiveVehicle v) {
        VehicleSpec.Cargo c = v.spec.cargo();
        if (c == null) return 0;
        if (cargoWeight == null || c.stages().isEmpty()) return CargoStages.stage(v.cargoUsed(), c.slots(), c.stages().size());
        return CargoStages.stage(v.cargoUsed(), c.slots(), v.weights.total(v.cargo, this::weightOf, weightEpoch), payload(v), c.stages().size());
    }

    /** A train's trailers weigh their own beds for their load models (nothing weighs without a weight hook). */
    private void weighed(LiveVehicle v) {
        if (v.train == null) return;
        v.train.slotWeight = i -> cargoWeight == null ? 0 : v.weights.weight(v.cargo, i, this::weightOf, weightEpoch);
        v.train.payload = () -> cargoWeight == null ? 0 : payload(v);
    }

    /** What things weigh changed: every shown bed's load model follows (each bed weighed once). */
    private void restage() {
        for (LiveVehicle v : live.values()) {
            if (v.spec.cargo() == null || v.cargo == null) continue;
            int stage = stageOf(v);
            if (stage != v.stage) {
                v.stage = stage;
                if (v.load != null) v.load.setItemStack(model(stageModel(v)));
            }
            if (v.train != null) v.train.loads(v.cargo);
        }
    }

    private static NamespacedKey stageModel(LiveVehicle v) {
        VehicleSpec.Cargo c = v.spec.cargo();
        return c == null || v.stage <= 0 || VehicleTools.loadHidden(v) ? null : c.stages().get(v.stage - 1);
    }

    // ------------------------------------------------------------------------------------------
    // 작업기 (VehicleTools)
    // ------------------------------------------------------------------------------------------

    /**
     * 작업기: places a vehicle's tools never change (the economy server: its roads, docks and terminals): (driver, block) ->
     * true = keep off. Spawn protection, the land's and the build world's rules are asked anyway. null = none.
     */
    public void toolGuard(BiPredicate<Player, Block> guard) {
        tools.guard(guard);
    }

    /**
     * 작업기 (the 통통배's net): one fish of the water at this block for the driver trawling there, or null (nothing this
     * time, not the sea). The economy server: a common or uncommon fish of that water. null = the net catches nothing.
     */
    public void netHaul(NetHaul haul) {
        tools.haul(haul);
    }

    /** The simple form of {@link #netHaul}: one fish of the water at this block for the driver (not told which boat). */
    public void netCatch(java.util.function.BiFunction<Player, Block, ItemStack> net) {
        tools.net(net);
    }

    /**
     * 굴착 차량: a block of a chain an accessory started for this player (the economy server's 광맥 폭발: the ore connected
     * to one just mined). True: the player is at the wheel of a vehicle whose drill is on, and the drill dealt with it
     * (broke it as the driver into its hold, or left it: protected ground, lava or water against it, a full hold);
     * the caller does nothing more. False: not drilling, the caller breaks it its own way.
     */
    public boolean drillBreak(Player p, Block b) {
        Long id = partOf(p.getVehicle());
        LiveVehicle v = id == null ? null : live.get(id);
        return v != null && !v.temporary && tools.drill.chainBreak(v, p, b);
    }

    /**
     * 굴착 차량: is its drill breaking a block for this player right now (inside the break and drop events it fires)? What
     * breaks the block then is the drill's bit (a plain netherite pickaxe), not what the player holds.
     */
    public boolean drillBreaking(Player p) {
        return tools.drill.breakingFor(p);
    }

    /** A working machine ({@code vehicle.work: true}: the 굴착 차량), never sent on a run with a 직원? */
    public boolean isWork(String itemKey) {
        VehicleSpec s = specOf(itemKey);
        return s != null && s.work();
    }

    LiveVehicle liveVehicle(long id) {
        return live.get(id);
    }

    /** 굴착 차량: whatever drops while its drill breaks a block goes into its hold (VehicleDrill#breakAs). */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDrillItem(org.bukkit.event.entity.ItemSpawnEvent e) {
        tools.drill.onItemSpawn(e);
    }

    /** F at the wheel of a vehicle that takes 부품: their menu (instead of swapping hands). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPartsKey(org.bukkit.event.player.PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        Long id = partOf(p.getVehicle());
        LiveVehicle v = id == null ? null : live.get(id);
        if (v == null || v.seatOf(p) != 0 || v.tool == null || v.tool.spec.modules().isEmpty()) return;
        e.setCancelled(true);
        tools.drill.open(v, p);
    }

    @EventHandler
    public void onPartsClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof VehicleDrill.Menu menu) tools.drill.click(e, menu);
    }

    @EventHandler
    public void onPartsDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof VehicleDrill.Menu) e.setCancelled(true);
    }

    // ------------------------------------------------------------------------------------------
    // 굴착 차량: between the worlds (vehicle.world-travel; asked by WorldsModule#travel)
    // ------------------------------------------------------------------------------------------

    /**
     * The vehicle that goes along when this player travels between the worlds now: one with {@code world-travel: true}
     * that is theirs and at whose wheel they sit. 0 = none (they travel alone, as ever).
     */
    public long worldTraveller(Player p) {
        Long id = partOf(p.getVehicle());
        LiveVehicle v = id == null ? null : live.get(id);
        if (v == null || v.temporary || v.seatOf(p) != 0 || !v.spec.extras().worldTravel() || !p.getUniqueId().equals(v.owner)) return 0;
        return v.id;
    }

    /** /관리자 굴착 화물역 [지우기] */
    private void drillCommand(CommandSender s, String[] a) {
        if (a.length == 0 || !a[0].equals("화물역")) {
            s.sendMessage(Lang.msg("vehicle-drill.station-usage"));
            return;
        }
        if (a.length > 1 && a[1].equals("지우기")) {
            tools.drill.station(null);
            s.sendMessage(Lang.msg("vehicle-drill.station-cleared"));
            return;
        }
        if (!(s instanceof Player p)) {
            s.sendMessage(Lang.msg("common.players-only"));
            return;
        }
        Location at = p.getLocation();
        tools.drill.station(new Location(at.getWorld(), at.getBlockX() + 0.5, at.getY(), at.getBlockZ() + 0.5, at.getYaw(), 0));
        s.sendMessage(Lang.msg("vehicle-drill.station-set", "world", at.getWorld().getName(), "x", at.getBlockX(), "y", at.getBlockY(), "z", at.getBlockZ()));
    }

    /** The 광산 화물역 (/관리자 굴착 화물역), or null: none set, or its world not loaded. */
    public Location travelStation() {
        return tools.drill.station();
    }

    /** How far from where it is sent a travelling vehicle may be set down (blocks, each way). */
    static final int ARRIVAL_REACH = 4;

    /**
     * Where a vehicle sent to `dest` can stand: there, or the nearest place within {@link #ARRIVAL_REACH} blocks where
     * its footprint is free, on ground, off lava and deep water, and no other vehicle stands. null = nowhere.
     */
    private VehiclePhysics.State arrivalSpot(VehicleSpec s, long id, Location dest) {
        World w = dest.getWorld();
        VehiclePhysics.Terrain terrain = new WorldTerrain(w);
        float yaw = VehiclePhysics.wrap(dest.getYaw());
        for (int[] o : DrillRules.ring(ARRIVAL_REACH)) {
            double x = dest.getX() + o[0], z = dest.getZ() + o[1], y = dest.getY() + 1;
            if (!w.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) continue;
            double fall = VehiclePhysics.collide(VehiclePhysics.footprint(x, y, z, yaw, s), 0, -4, 0, terrain)[1];
            if (fall <= -4 + 1e-6) continue;   // no ground under it
            y += fall;
            if (VehiclePhysics.collides(x, y, z, yaw, s, terrain) || VehiclePhysics.hazard(x, y, z, yaw, s, terrain)) continue;
            if (taken(w, id, x, z, reach(s))) continue;
            return new VehiclePhysics.State(x, y, z, yaw);
        }
        return null;
    }

    /** Does another vehicle stand within this reach of (x, z) in this world (shown or not)? */
    private boolean taken(World w, long but, double x, double z, double reach) {
        for (LiveVehicle o : live.values()) {
            if (o.id != but && o.world.equals(w) && Math.hypot(o.st.x - x, o.st.z - z) < reach + reach(o.spec)) return true;
        }
        for (VehicleStore.Row r : parked.values()) {
            if (r.id() != but && r.pos() != null && w.getUID().equals(r.pos().world()) && Math.hypot(r.pos().x() - x, r.pos().z() - z) < reach * 2) return true;
        }
        return false;
    }

    /**
     * Sends the vehicle this player drives ({@link #worldTraveller}) to `dest` (another world; its chunks loaded), its hold
     * as it is, and the player with it, seated again on arrival. The vehicle is taken out of the world it stands in and
     * its row moved ({@link VehicleStore#move}) before it is shown there: it is never in two places, and a restart in
     * between finds it at its new place. False (nothing moved): it is no longer theirs to take, or no room there.
     *
     * @param arrived told to the driver once seated again (a message key)
     */
    public boolean travelTo(Player p, long id, Location dest, String arrived) {
        LiveVehicle v = live.get(id);
        if (v == null || worldTraveller(p) != id || busy.contains(id) || dest.getWorld() == null) return false;
        VehiclePhysics.State st = arrivalSpot(v.spec, id, dest);
        if (st == null) return false;
        World w = dest.getWorld();
        leave(v, 0);
        despawn(v, true);   // saved where it stood, its hold flushed
        long now = System.currentTimeMillis();
        VehicleStore.Pos pos = new VehicleStore.Pos(w.getUID(), w.getName(), st.x, st.y, st.z, st.yaw);
        store.move(id, pos, now);
        VehicleStore.Row old = parked.get(id);
        if (old != null) {
            VehicleStore.Row row = new VehicleStore.Row(id, old.item(), old.owner(), old.ownerName(), VehicleStore.State.WORLD, 0, pos, old.cargo(), now, now);
            parked.put(id, row);
            ParkedLoad load = parkedLoads.get(id);
            if (load != null) parkedLoads.put(id, new ParkedLoad(row, load.cargo()));
        }
        // its load's trip starts again where it arrives (a dock pays by how far a load was driven)
        trips.put(id, VehicleTrip.start(w.getName(), st.x, st.z, now));
        saveTrip(id);
        spawnSoon = true;
        p.teleportAsync(new Location(w, st.x, st.y + 1.2, st.z, st.yaw, 0), PlayerTeleportEvent.TeleportCause.COMMAND)
                .thenAccept(ok -> seatAgain(p, id, arrived, 40));
        return true;
    }

    private void seatAgain(Player p, long id, String arrived, int tries) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || p.isInsideVehicle()) return;
            LiveVehicle v = live.get(id);
            if (v == null || !v.world.equals(p.getWorld())) {
                spawnSoon = true;
                if (tries > 0) seatAgain(p, id, arrived, tries - 1);
                return;
            }
            board(v, p);
            p.playSound(p.getLocation(), Sound.BLOCK_PISTON_CONTRACT, 0.7f, 0.7f);
            if (arrived != null) HudModule.flash(p, Lang.mm(arrived));
        }, 2L);
    }

    long ticks() {
        return ticks;
    }

    STSVPlugin plugin() {
        return plugin;
    }

    Settings shownSettings() {
        return settings;
    }

    /** The vehicle's own load model again (a cover went on or off). */
    void loadShown(LiveVehicle v) {
        if (v.load != null) v.load.setItemStack(model(stageModel(v)));
    }

    /** What the bed weighs now (0 without weights). */
    double loadWeight(LiveVehicle v) {
        return cargoWeight == null ? 0 : weightNow(v);
    }

    /** A tool put things into the bed or took seeds out of it (its load shows, it is saved soon, its trip starts again). */
    void toolCargo(LiveVehicle v) {
        cargoChanged(v, true);
    }

    /**
     * A cheap key that similar stacks share (CargoWeights#sameContents groups by it before asking isSimilar): the custom
     * item's id, else the material.
     */
    static Object cargoKey(ItemStack it) {
        if (!it.hasItemMeta()) return it.getType();
        String id = it.getPersistentDataContainer().get(CustomItem.idKey(), PersistentDataType.STRING);   // a view: no copy of its meta
        return id == null ? it.getType() : id;
    }

    /** The bed's contents for the database (null = empty). */
    static byte[] encode(ItemStack[] cargo) {
        if (cargo == null) return null;
        boolean any = false;
        ItemStack[] out = new ItemStack[cargo.length];
        for (int i = 0; i < cargo.length; i++) {
            out[i] = cargo[i] == null || cargo[i].isEmpty() ? ItemStack.empty() : cargo[i];
            any |= !out[i].isEmpty();
        }
        return any ? ItemStack.serializeItemsAsBytes(out) : null;
    }

    private static ItemStack[] decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return new ItemStack[0];
        ItemStack[] in = ItemStack.deserializeItemsFromBytes(bytes);
        for (int i = 0; i < in.length; i++) if (in[i] != null && in[i].isEmpty()) in[i] = null;
        return in;
    }

    /** The bed sized for the vehicle (never smaller than what it holds: fewer pages in the file must not lose a load). */
    private static ItemStack[] resized(ItemStack[] cargo, VehicleSpec s) {
        return CargoPages.resized(cargo, s.cargo() == null ? 0 : s.cargo().slots(), ItemStack[]::new);
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 탈것
    // ------------------------------------------------------------------------------------------

    private void command(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "목록" : a[0];
        switch (sub) {
            case "목록", "list" -> list(s, a.length > 1 ? a[1] : null);
            case "회수", "recall" -> {
                long id = a.length > 1 ? parseId(a[1]) : -1;
                if (id <= 0) s.sendMessage(Lang.msg("vehicle.admin-usage"));
                else recall(id, s);
            }
            case "제거", "remove" -> remove(s, a.length > 1 ? a[1] : null);
            case "숨김", "hidden" -> hidden(s, a.length > 1 ? a[1] : null);
            case "삭제", "delete" -> {
                long id = a.length > 1 ? parseId(a[1]) : -1;
                if (id <= 0) s.sendMessage(Lang.msg("vehicle.admin-usage"));
                else delete(s, id);
            }
            case "정리", "sweep", "cleanup" -> sweep(s);
            default -> s.sendMessage(Lang.msg("vehicle.admin-usage"));
        }
    }

    private static long parseId(String s) {
        try {
            return Long.parseLong(s.startsWith("#") ? s.substring(1) : s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void list(CommandSender s, String player) {
        if (player != null) {
            dev.stsv.core.nickname.Names.find(player, found -> {
                if (found.isEmpty()) s.sendMessage(Lang.msg("vehicle.admin-no-player", "player", player));
                else listRows(s, found.get());
            });
        } else listRows(s, null);
    }

    private void listRows(CommandSender s, UUID owner) {
        ledger.scanAll();   // what was just thrown away or deleted is hidden already (the list is read after these writes)
        store.list(owner, 100).thenCombine(store.goneCount(owner), (rows, gone) -> java.util.Map.entry(rows, gone))
                .thenAccept(r -> Bukkit.getScheduler().runTask(plugin, () -> {
                    List<VehicleStore.Row> rows = r.getKey();
                    s.sendMessage(Lang.msg("vehicle.admin-list", "count", rows.size()));
                    for (VehicleStore.Row row : rows) {
                        s.sendMessage(Text.mm(Lang.raw("vehicle.admin-line", "id", row.id(), "name", nameOf(row.item()), "owner", row.ownerName(),
                                "where", where(row, null))));
                    }
                    if (r.getValue() > 0) s.sendMessage(Lang.msg("vehicle.admin-hidden", "count", r.getValue()));
                }));
    }

    /** A vehicle's name as MiniMessage (content names are trusted), or its item key when that item is no more. */
    private String nameOf(String item) {
        return plugin.content().item(item).map(i -> i.name() == null ? item : i.name()).orElse(item);
    }

    /** Where a vehicle is, as MiniMessage: its place in the world, or its item and who was last seen with it. viewer: "mine" for them. */
    private String where(VehicleStore.Row r, UUID viewer) {
        return switch (r.state()) {
            case WORLD -> r.pos() == null ? Lang.raw("vehicle.admin-item") : Lang.raw("vehicle.admin-where", "world", r.pos().worldName(),
                    "x", (long) Math.floor(r.pos().x()), "y", (long) Math.floor(r.pos().y()), "z", (long) Math.floor(r.pos().z()))
                    + (live.containsKey(r.id()) ? Lang.raw("vehicle.admin-shown") : "");
            case OWED -> Lang.raw(viewer != null ? "vehicle.where-owed" : "vehicle.admin-owed");
            case GONE -> Lang.raw("vehicle.where-gone");
            case AWAY -> Lang.raw("vehicle.where-away");
            case ITEM -> heldWhere(r.holder(), viewer);
        };
    }

    /** An item's place by its holder (VehicleLedger): a player's inventory, elsewhere (a chest, the ground, a mailbox) or not seen yet. */
    String heldWhere(String holder, UUID viewer) {
        if (holder == null) return Lang.raw("vehicle.admin-item");
        if (VehicleStore.ELSEWHERE.equals(holder)) return Lang.raw("vehicle.where-stored");
        try {
            UUID u = UUID.fromString(holder);
            return u.equals(viewer) ? Lang.raw("vehicle.where-mine") : Lang.raw("vehicle.where-held", "player", dev.stsv.core.nickname.Names.mini(u));
        } catch (IllegalArgumentException e) {
            return Lang.raw("vehicle.admin-item");
        }
    }

    /** /관리자 탈것 숨김 [플레이어]: the vehicles whose item seems lost (hidden from the lists; 회수 makes a new item). */
    private void hidden(CommandSender s, String player) {
        java.util.function.Consumer<UUID> show = owner -> store.listGone(owner, 100).thenAccept(rows -> Bukkit.getScheduler().runTask(plugin, () -> {
            s.sendMessage(Lang.msg("vehicle.admin-hidden-list", "count", rows.size()));
            for (VehicleStore.Row row : rows) {
                s.sendMessage(Text.mm(Lang.raw("vehicle.admin-line", "id", row.id(), "name", nameOf(row.item()), "owner", row.ownerName(),
                        "where", Lang.raw("vehicle.where-gone"))));
            }
        }));
        if (player == null) show.accept(null);
        else dev.stsv.core.nickname.Names.find(player, found -> {
            if (found.isEmpty()) s.sendMessage(Lang.msg("vehicle.admin-no-player", "player", player));
            else show.accept(found.get());
        });
    }

    /**
     * /관리자 탈것 삭제 &lt;번호&gt;: one vehicle gone for good, wherever it is (a shown one's bed is dropped beside it; an
     * item of it stops working). For test vehicles and mistakes.
     */
    private void delete(CommandSender s, long id) {
        if (busy.contains(id)) {
            s.sendMessage(Lang.msg("vehicle.admin-busy", "id", id));
            return;
        }
        if (away.containsKey(id)) {
            s.sendMessage(Lang.msg("vehicle.admin-away", "id", id));
            return;
        }
        LiveVehicle v = live.get(id);
        if (v != null) {
            syncCargo(v);
            if (v.cargo != null) for (ItemStack it : v.cargo) if (it != null && !it.isEmpty()) v.world.dropItemNaturally(at(v), it);
            v.cargo = null;
            despawn(v, false);
        }
        parked.remove(id);
        parkedLoads.remove(id);
        busy.add(id);
        store.get(id).thenCompose(row -> store.delete(id).thenApply(ok -> Boolean.TRUE.equals(ok) ? row : null))
                .whenComplete((row, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    busy.remove(id);
                    if (err != null || row == null) {
                        s.sendMessage(Lang.msg("vehicle.admin-unknown", "id", id));
                        return;
                    }
                    trips.remove(id);
                    tripStore.delete(id);
                    trainSaved.remove(id);
                    trains.delete(id);
                    s.sendMessage(Lang.msg("vehicle.admin-deleted", "id", id, "owner", row.ownerName()));
                    plugin.getLogger().info("[탈것] " + s.getName() + " 님이 #" + id + " (" + row.item() + ", 주인 " + row.ownerName() + ", "
                            + row.state() + ") 를 지움");
                }));
    }

    /**
     * /관리자 탈것 정리: every vehicle and 지게 item the server cannot find now (online players, loaded chunks, the beds of
     * the vehicles, worn 지게) and that did not change in the last minute is hidden from the lists (VehicleLedger#sweep).
     * Nothing is deleted: one that turns up again is listed again and still works.
     */
    private void sweep(CommandSender s) {
        VehicleLedger.Found beds = new VehicleLedger.Found();
        for (LiveVehicle v : live.values()) {
            syncCargo(v);
            VehicleLedger.collect(v.cargo, beds);
        }
        for (VehicleStore.Row r : parked.values()) {
            ParkedLoad kept = parkedLoads.get(r.id());
            VehicleLedger.collect(kept != null ? kept.cargo() : decode(r.cargo()), beds);
        }
        for (ParkedLoad a : away.values()) VehicleLedger.collect(a.cargo(), beds);   // out on a job: its bed is still somewhere
        JigeModule j = jige;
        if (j != null) j.collectLoads(beds);
        ledger.sweep(beds).whenComplete((done, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (err != null) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "[탈것] 정리 실패", err);
                s.sendMessage(Lang.msg("vehicle.error"));
                return;
            }
            s.sendMessage(Lang.msg("vehicle.admin-swept", "found", done.foundVehicles() + done.foundJige(), "vehicles", done.goneVehicles().size(),
                    "jige", done.goneJige().size()));
            plugin.getLogger().info("[탈것] " + s.getName() + " 님의 정리: 없어진 탈것 아이템 " + done.goneVehicles() + ", 지게 " + done.goneJige()
                    + " 를 목록에서 숨김");
        }));
    }

    private void remove(CommandSender s, String radiusText) {
        if (!(s instanceof Player p)) {
            s.sendMessage(Lang.msg("common.players-only"));
            return;
        }
        int radius = 8;
        if (radiusText != null) {
            try {
                radius = Integer.parseInt(radiusText);
            } catch (NumberFormatException e) {
                radius = -1;
            }
        }
        if (radius < 1 || radius > 64) {
            s.sendMessage(Lang.msg("vehicle.admin-usage"));
            return;
        }
        Location here = p.getLocation();
        double r2 = (double) radius * radius;
        int removed = 0, strays = 0;
        for (LiveVehicle v : List.copyOf(live.values())) {
            if (!v.world.equals(here.getWorld()) || at(v).distanceSquared(here) > r2 || busy.contains(v.id)) continue;
            syncCargo(v);
            if (v.cargo != null) for (ItemStack it : v.cargo) if (it != null && !it.isEmpty()) v.world.dropItemNaturally(at(v), it);
            v.cargo = null;
            despawn(v, false);
            store.delete(v.id);
            trips.remove(v.id);
            tripStore.delete(v.id);
            plugin.getLogger().info("[탈것] " + p.getName() + " 님이 #" + v.id + " (" + v.item.key() + ", 주인 " + v.ownerName + ") 를 지움");
            removed++;
        }
        // entities of vehicles nobody shows any more (should not happen; a crash between ticks of a reload, a bug)
        for (Entity e : here.getWorld().getNearbyEntities(here, radius, radius, radius)) {
            Long id = partOf(e);
            if (id != null && !live.containsKey(id)) {
                e.eject();
                e.remove();
                strays++;
            }
        }
        s.sendMessage(Lang.msg("vehicle.admin-removed", "count", removed, "strays", strays, "radius", radius));
    }

    // ------------------------------------------------------------------------------------------
    // 귀속 · /탈것 목록 · /탈것 양도 (VehicleCommand, VehicleOwnership)
    // ------------------------------------------------------------------------------------------

    /**
     * What /탈것 양도 gives: the vehicle or 지게 item in the main hand (id 0: an admin-made or shop-bought one with no number
     * yet), else the vehicle ridden or pulled, else the one looked at. owner null = not bound (or not known from the item).
     */
    record Subject(Kind kind, long id, long token, String item, UUID owner, String ownerName, String label) {
        enum Kind { PLACED, ITEM, JIGE }

        /** The same vehicle, the same item (for the confirmation). */
        String key() {
            return kind + ":" + id + ":" + token + ":" + item;
        }
    }

    /** The vehicle a player would give now (null = none: nothing held, ridden, pulled or looked at). */
    Subject subject(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        Optional<CustomItem> held = plugin.content().itemOf(hand).filter(CustomItem::isVehicle);
        if (held.isPresent()) {
            return new Subject(Subject.Kind.ITEM, idOf(hand), tokenOf(hand), held.get().key().asString(), boundOwner(hand), boundOwnerName(hand),
                    label(held.get()));
        }
        JigeModule j = jige;
        if (j != null && j.isJige(hand)) return j.subject(hand);
        Long id = partOf(p.getVehicle());
        if (id == null) id = pulling.get(p.getUniqueId());
        if (id == null) id = partOf(p.getTargetEntity(6));
        LiveVehicle v = id == null ? null : live.get(id);
        if (v == null) return null;
        return new Subject(Subject.Kind.PLACED, v.id, 0, v.item.key().asString(), v.owner, v.ownerName, label(v.item));
    }

    /** Can an item be handed to this player now (a mailbox, or online with room)? Vehicles wait for them anyway (owed). */
    boolean canHandOver(UUID to) {
        Player o = Bukkit.getPlayer(to);
        return mailbox != null || (o != null && room(o));
    }

    /** Hands an item to a player: their mailbox, else their inventory now. false = neither (offline or full, no mailbox). */
    boolean handOver(UUID to, ItemStack it) {
        BiConsumer<UUID, ItemStack> box = mailbox;
        if (box != null) {
            box.accept(to, it);
            if (ledger != null) ledger.elsewhere(it);
            return true;
        }
        Player o = Bukkit.getPlayer(to);
        if (o == null || !room(o)) return false;
        give(o, it);
        return true;
    }

    /**
     * /탈것 양도, confirmed: gives the subject to `to`. A vehicle in the world stays where it is (its bed too) and is theirs;
     * an item leaves the hand at once and a new one (the old one stops working) goes to them: their mailbox, their
     * inventory, or on their next join. Both are told; the server log keeps a line.
     */
    void give(Player p, Subject s, UUID to, String toName) {
        UUID from = admin(p) ? null : p.getUniqueId();
        long now = System.currentTimeMillis();
        switch (s.kind()) {
            case PLACED -> {
                if (busy.contains(s.id())) {
                    p.sendMessage(Lang.msg("vehicle.admin-busy", "id", s.id()));
                    return;
                }
                busy.add(s.id());
                store.transfer(s.id(), from, to, toName, now).whenComplete((r, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    busy.remove(s.id());
                    if (err != null || r == null) {
                        p.sendMessage(Lang.msg("vehicle.error"));
                        return;
                    }
                    switch (r) {
                        case NOT_OWNER -> p.sendMessage(Lang.msg("vehicle.not-yours", "owner", s.ownerName() == null ? "?" : s.ownerName()));
                        case STALE -> p.sendMessage(Lang.msg("vehicle.give-nothing"));
                        case DONE -> {
                            ownerChanged(s.id(), to, toName);
                            given(p, s, s.id(), to, toName);
                        }
                    }
                }));
            }
            case ITEM -> {
                ItemStack hand = p.getInventory().getItemInMainHand();
                Optional<CustomItem> item = plugin.content().item(s.item()).filter(CustomItem::isVehicle);
                if (item.isEmpty() || plugin.content().itemOf(hand).filter(i -> i.key().equals(item.get().key())).isEmpty()
                        || idOf(hand) != s.id() || tokenOf(hand) != s.token()) {
                    p.sendMessage(Lang.msg("vehicle.give-nothing"));
                    return;
                }
                if (s.id() > 0 && busy.contains(s.id())) {
                    p.sendMessage(Lang.msg("vehicle.admin-busy", "id", s.id()));
                    return;
                }
                // the item leaves the hand now (back to them if it cannot be given)
                ItemStack taken = hand.asOne();
                hand.subtract(1);
                long token = newToken();
                java.util.concurrent.CompletableFuture<Long> step;
                if (s.id() > 0) {
                    busy.add(s.id());
                    step = store.transferItem(s.id(), s.token(), from, to, toName, token, now).thenApply(r -> switch (r) {
                        case DONE -> s.id();
                        case NOT_OWNER -> -1L;
                        case STALE -> -2L;
                    });
                } else {
                    step = store.createOwed(s.item(), to, toName, token, now).thenApply(VehicleStore.Row::id);
                }
                step.whenComplete((id, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (s.id() > 0) busy.remove(s.id());
                    if (err != null || id == null || id <= 0) {
                        give(p, taken);
                        p.sendMessage(err != null || id == null ? Lang.msg("vehicle.error")
                                : id == -1L ? Lang.msg("vehicle.not-yours", "owner", s.ownerName() == null ? "?" : s.ownerName())
                                : Lang.msg("vehicle.stale"));
                        return;
                    }
                    if (trainSaved.remove(id) != null) trains.delete(id);
                    deliver(to, id, token, itemFor(item.get(), id, token, to, toName), null);
                    given(p, s, id, to, toName);
                }));
            }
            case JIGE -> {
                JigeModule j = jige;
                if (j == null) p.sendMessage(Lang.msg("vehicle.give-nothing"));
                else j.give(p, s, from, to, toName);
            }
        }
    }

    /** A transfer done: the giver, the new owner (if online) and the old owner (an admin gave theirs) are told, and the log. */
    void given(Player p, Subject s, long id, UUID to, String toName) {
        String what = s.kind() == Subject.Kind.JIGE ? "지게" : "탈것";
        p.sendMessage(Lang.msg("vehicle.given", "vehicle", s.label(), "id", id, "player", dev.stsv.core.nickname.Names.mini(to)));
        Player o = Bukkit.getPlayer(to);
        if (o != null) {
            o.sendMessage(Lang.msg(s.kind() == Subject.Kind.PLACED ? "vehicle.given-you-placed" : "vehicle.given-you-item", "vehicle", s.label(),
                    "id", id, "from", dev.stsv.core.nickname.Names.mini(p.getUniqueId())));
        }
        UUID was = s.owner();
        if (was != null && !was.equals(p.getUniqueId())) {
            Player old = Bukkit.getPlayer(was);
            if (old != null) old.sendMessage(Lang.msg("vehicle.given-away", "vehicle", s.label(), "id", id, "player", dev.stsv.core.nickname.Names.mini(to)));
        }
        plugin.getLogger().info("[탈것] 양도: " + what + " #" + id + " (" + s.item() + ") " + (s.ownerName() == null ? p.getName() : s.ownerName())
                + " -> " + toName + " (" + p.getName() + " 님이 함)");
    }

    /** A vehicle in the world changed hands: shown or not, it is the new owner's; who may no longer use it lets go. */
    private void ownerChanged(long id, UUID to, String toName) {
        LiveVehicle v = live.get(id);
        if (v != null) {
            v.owner = to;
            v.ownerName = toName;
            Player driver = v.rider(0);
            if (driver != null && !mayDrive(v, driver)) {
                leave(v, 0);
                driver.sendMessage(Lang.msg("vehicle.give-lost"));
            }
            Player puller = v.puller == null ? null : Bukkit.getPlayer(v.puller);
            if (puller != null && !mayDrive(v, puller)) release(v, "vehicle.give-lost");
            Player viewer = v.cargoViewer == null ? null : Bukkit.getPlayer(v.cargoViewer);
            if (viewer != null && !mayDrive(v, viewer)) closeCargo(v);
        }
        VehicleStore.Row r = parked.get(id);
        if (r != null) {
            VehicleStore.Row now = new VehicleStore.Row(r.id(), r.item(), to, toName, r.state(), r.token(), r.pos(), r.cargo(), r.created(),
                    r.updated(), r.holder());
            parked.put(id, now);
            ParkedLoad kept = parkedLoads.get(id);
            if (kept != null && kept.row() == r) parkedLoads.put(id, new ParkedLoad(now, kept.cargo()));
        }
    }

    /**
     * /탈것 목록: the player's own vehicles that are still there (placed, as an item, owed to them) and 지게, each with where
     * it is. Their inventory is looked through first, so what they just threw away is not listed.
     */
    void listMine(Player p) {
        UUID u = p.getUniqueId();
        ledger.scan(p, null, true);
        store.list(u, 100).thenCombine(jigeStore.list(u, 100), java.util.Map::entry).whenComplete((r, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            if (err != null) {
                p.sendMessage(Lang.msg("vehicle.error"));
                return;
            }
            List<VehicleStore.Row> rows = r.getKey();
            List<JigeStore.Row> carriers = r.getValue();
            if (rows.isEmpty() && carriers.isEmpty()) {
                p.sendMessage(Lang.msg("vehicle.mine-none"));
                return;
            }
            p.sendMessage(Lang.msg("vehicle.mine-list", "count", rows.size() + carriers.size()));
            for (VehicleStore.Row row : rows) {
                p.sendMessage(Text.mm(Lang.raw("vehicle.mine-line", "id", row.id(), "name", nameOf(row.item()), "where", where(row, u))));
            }
            for (JigeStore.Row row : carriers) {
                p.sendMessage(Text.mm(Lang.raw("vehicle.mine-jige", "id", row.id(), "where", heldWhere(row.holder(), u))));
            }
        }));
    }

    // ------------------------------------------------------------------------------------------
    // Temporary vehicles: a minigame's karts (dev.stsv.core.minigame). Never in the database, never an item, never saved;
    // gone when the plugin stops. Ids are negative. Main thread only.
    // ------------------------------------------------------------------------------------------

    private long nextTemporary = -1;

    // ------------------------------------------------------------------------------------------
    // Guests: entities another plugin seats (a bus's passengers: mannequins)
    // ------------------------------------------------------------------------------------------

    /** A vehicle with a player at its wheel, as another plugin sees it (a copy: read it again each tick). */
    public record Driven(long id, String itemKey, World world, double x, double y, double z, float yaw, double speed, boolean bumped,
                         int seats) {
        public Location location() {
            return new Location(world, x, y, z, yaw, 0);
        }
    }

    /** The vehicle this player drives (sits at the wheel of), or null. */
    public Driven drivenBy(Player p) {
        if (p == null || !(p.getVehicle() instanceof ArmorStand chair)) return null;
        Long id = partOf(chair);
        LiveVehicle v = id == null ? null : live.get(id);
        if (v == null || !p.equals(v.rider(0))) return null;
        return new Driven(v.id, v.item.key().asString(), v.world, v.st.x, v.st.y, v.st.z, v.st.yaw, v.st.speed, v.st.bumped, v.seats.length);
    }

    /** Guests being seated right now (onMount lets them onto a chair: otherwise only players get in). */
    private final Set<UUID> seatingGuest = new HashSet<>();

    /** The free seats behind the wheel of this vehicle (none taken by a player or a guest), front first. */
    public List<Integer> freeSeats(long id) {
        LiveVehicle v = live.get(id);
        List<Integer> free = new ArrayList<>();
        if (v == null) return free;
        boolean[] taken = v.taken();
        for (int i = 1; i < taken.length; i++) if (!taken[i]) free.add(i);
        return free;
    }

    /** Seats a guest (not a player) in this seat behind the wheel; false when it is taken or the vehicle is gone. */
    public boolean seatGuest(long id, int seat, Entity guest) {
        LiveVehicle v = live.get(id);
        if (v == null || guest == null || guest instanceof Player || !guest.isValid() || seat < 1 || seat >= v.seats.length
                || v.occupant(seat) != null) return false;
        if (v.seats[seat] != null) leave(v, seat);   // an empty chair left over
        if (guest.isInsideVehicle()) guest.leaveVehicle();
        guest.teleport(seatLocation(v, seat));
        seatingGuest.add(guest.getUniqueId());
        boolean sat;
        try {
            sat = mount(v, seat, guest);
        } finally {
            seatingGuest.remove(guest.getUniqueId());
        }
        if (!sat) return false;
        dress.door(v, seat, ticks);
        return true;
    }

    /** The seat this guest sits in on this vehicle, or -1. */
    public int seatOfGuest(long id, Entity guest) {
        LiveVehicle v = live.get(id);
        if (v == null || guest == null) return -1;
        for (int i = 1; i < v.seats.length; i++) if (guest.equals(v.occupant(i))) return i;
        return -1;
    }

    /** Takes a guest off its seat and stands it beside the vehicle where a rider of that seat steps out; false when it was not on it. */
    public boolean unseatGuest(long id, Entity guest) {
        LiveVehicle v = live.get(id);
        int seat = seatOfGuest(id, guest);
        if (v == null || seat < 0) return false;
        Location exit = exit(v, seat);
        leave(v, seat);
        if (guest.isValid()) guest.teleport(exit);
        return true;
    }

    /**
     * A vehicle of this item standing at (x, y, z) facing yaw, in a paint of the tuning shop (null: its own colour), with
     * driver seated at the wheel. Its chunk must be loaded. Returns its id (below 0), or 0 when it could not be made.
     */
    public long spawnTemporary(CustomItem item, World w, double x, double y, double z, float yaw, String paint, Player driver) {
        return spawnTemporary(item, w, x, y, z, yaw, paint, null, null, driver);
    }

    /**
     * {@link #spawnTemporary(CustomItem, World, double, double, double, float, String, Player)} in a whole look of the
     * tuning shop: a paint, a wheel design and an underglow (each null: stock). Ids the tuning file does not offer this
     * vehicle are ignored.
     */
    public long spawnTemporary(CustomItem item, World w, double x, double y, double z, float yaw, String paint, String wheel,
                               String underglow, Player driver) {
        if (item == null || !item.isVehicle() || w == null || !w.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) return 0;
        VehiclePhysics.State st = new VehiclePhysics.State(x, y, z, VehiclePhysics.wrap(yaw));
        st.onGround = true;
        long id = nextTemporary--;
        LiveVehicle v = new LiveVehicle(id, item, driver == null ? new UUID(0, 0) : driver.getUniqueId(),
                driver == null ? "" : driver.getName(), w, st);
        v.temporary = true;
        v.custom = VehicleTuning.Custom.NONE.with(VehicleTuning.Kind.PAINT, paint).with(VehicleTuning.Kind.WHEEL, wheel)
                .with(VehicleTuning.Kind.UNDERGLOW, underglow);   // what it cannot take is dropped when it appears (VehicleTuner#adopt)
        if (v.spec.train() != null) v.train = new TrainView(v.spec.train(), TrainPhysics.straight(st, v.spec.train()));   // its trailers behind it
        live.put(id, v);
        spawnParts(v);
        if (driver != null && !seatTemporary(id, driver)) {
            removeTemporary(id);
            return 0;
        }
        return id;
    }

    /**
     * 시승 (a shop's preview): a temporary vehicle of this item in front of the player, them at the wheel, free to drive
     * for seconds; then it goes, they stand where they started, and after runs. Null when it started, else why it
     * cannot start here and now (a message key: the caller says it).
     */
    public String testDrive(Player p, CustomItem item, int seconds, Runnable after) {
        return testDrives.start(p, item, seconds, after);
    }

    /**
     * Where a vehicle could stand in front of a player, as placing it there would put it (on the ground, nothing in the
     * way, no lava or the like): {x, y, z, yaw}, or null when there is no room within a few blocks.
     */
    double[] spotAhead(Player p, VehicleSpec s) {
        World w = p.getWorld();
        VehiclePhysics.Terrain terrain = FunView.terrain(s, new WorldTerrain(w));
        float yaw = VehiclePhysics.wrap(p.getYaw());
        double rad = Math.toRadians(yaw), fx = -Math.sin(rad), fz = Math.cos(rad);
        for (double gap : new double[]{1.5, 2.5, 3.5, 5}) {
            double d = s.length() / 2 + gap;
            double x = p.getX() + fx * d, z = p.getZ() + fz * d;
            if (!w.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) continue;
            for (double up : new double[]{0, 1}) {
                double y = Math.floor(p.getY()) + up;
                y += VehiclePhysics.collide(VehiclePhysics.footprint(x, y, z, yaw, s), 0, -1.5, 0, terrain)[1];
                if (y < w.getMinHeight() || VehiclePhysics.collides(x, y, z, yaw, s, terrain) || VehiclePhysics.hazard(x, y, z, yaw, s, terrain)) continue;
                return new double[]{x, y, z, yaw};
            }
        }
        return null;
    }

    /** Puts this player (back) in the driver's seat of a temporary vehicle; false when it is gone or they could not sit. */
    public boolean seatTemporary(long id, Player driver) {
        LiveVehicle v = live.get(id);
        if (v == null || !v.temporary || driver == null || !driver.isOnline() || driver.isDead()) return false;
        if (driver.equals(v.rider(0))) return true;
        if (driver.isInsideVehicle()) driver.leaveVehicle();
        if (v.seats.length > 0 && v.seats[0] != null) leave(v, 0);
        v.owner = driver.getUniqueId();
        v.ownerName = driver.getName();
        board(v, driver);
        return driver.equals(v.rider(0));
    }

    /**
     * An autopilot's controls for a driven look-alike ({@link #spawnDriven}) this tick. throttle 0 .. 1: W held, the
     * vehicle's acceleration times that (0: no W); brake: S held (it brakes; it never reverses unless reverse); steer
     * -1 .. 1 (+ = left, as A): the turn the keys would make times |steer|; reverse: S held to back up (a stuck turn).
     */
    public record Autopilot(double throttle, boolean brake, double steer, boolean reverse) {

        public static final Autopilot STOP = new Autopilot(0, true, 0, false);

        public Autopilot {
            throttle = Double.isFinite(throttle) ? Math.clamp(throttle, 0, 1) : 0;
            steer = Double.isFinite(steer) ? Math.clamp(steer, -1, 1) : 0;
        }

        /** The keys it holds going at this speed (braking stops at a standstill: S held then would back it up). */
        public DriveInput input(double speed) {
            boolean fwd = throttle > 0 && !reverse, back = reverse || (brake && throttle <= 0 && speed > 0);
            return new DriveInput(fwd, back, steer > 1e-3, steer < -1e-3, false, false);
        }

        float turnScale() {
            return (float) Math.abs(steer);
        }

        double accelScale() {
            return reverse ? 1 : Math.max(0.05, throttle);
        }

        /** The front wheels' angle after one tick (degrees, + = left), turning towards this steer. */
        double wheels(double now) {
            double target = steer * VehiclePhysics.MAX_STEER;
            return now > target ? Math.max(target, now - VehiclePhysics.STEER_SPEED) : Math.min(target, now + VehiclePhysics.STEER_SPEED);
        }
    }

    /**
     * A temporary vehicle of this item that drives by itself (the economy's 기사 seen on the 국도): the same physics as a
     * player's (steps, slopes, gravity, its springs, its wheels), but no click boxes (nothing to click, board or pick
     * up), never saved; loaded: its bed drawn full; in the look of vehicle lookOf (0: stock). Its chunk must be loaded (never loads one). It stands still until
     * {@link #pilot} gives it controls. Its id (below 0), or 0.
     */
    public long spawnDriven(String itemKey, Location at, boolean loaded, long lookOf) {
        CustomItem item = plugin.content().item(itemKey).filter(CustomItem::isVehicle).orElse(null);
        if (item == null || at == null || at.getWorld() == null) return 0;
        World w = at.getWorld();
        if (!areaLoaded(w, at.getX(), at.getZ(), item.vehicle(), true)) return 0;
        VehiclePhysics.State st = new VehiclePhysics.State(at.getX(), at.getY(), at.getZ(), VehiclePhysics.wrap(at.getYaw()));
        st.onGround = false;   // it settles onto the ground under it
        long id = nextTemporary--;
        LiveVehicle v = new LiveVehicle(id, item, new UUID(0, 0), "", w, st);
        v.temporary = true;
        v.driven = true;
        if (lookOf > 0) v.custom = tuner.lookOf(lookOf, item);   // its paint, wheels, underglow (VehicleTuner#adopt keeps them)
        if (lookOf > 0) v.spec = specFor(item, lookOf);   // a semi truck: the trailer the vehicle it stands for has on
        if (v.spec.train() != null) v.train = new TrainView(v.spec.train(), TrainPhysics.straight(st, v.spec.train()));   // its trailers behind it
        VehicleSpec.Cargo c = item.vehicle().cargo();
        if (loaded && c != null) v.stage = c.stages().size();
        live.put(id, v);
        spawnParts(v);
        return id;
    }

    /** A driven look-alike's controls from now on (null: none, it coasts to a stop). */
    public void pilot(long id, Autopilot a) {
        LiveVehicle v = live.get(id);
        if (v != null && v.driven) v.autopilot = a;
    }

    /** A driven look-alike's bed drawn full (loaded) or empty. */
    public void loadDriven(long id, boolean loaded) {
        LiveVehicle v = live.get(id);
        VehicleSpec.Cargo c = v == null || !v.driven ? null : v.spec.cargo();
        if (c == null) return;
        int stage = loaded ? c.stages().size() : 0;
        if (v.stage == stage) return;
        v.stage = stage;
        if (v.load != null) v.load.setItemStack(model(stageModel(v)));
    }

    /** Sits a guest (a mannequin, never a player) at the wheel of a driven look-alike; false when it could not. */
    public boolean seatAtWheel(long id, Entity guest) {
        LiveVehicle v = live.get(id);
        if (v == null || !v.driven || guest == null || guest instanceof Player || !guest.isValid() || v.seats.length == 0) return false;
        if (guest.equals(v.occupant(0))) return true;
        if (v.seats[0] != null) leave(v, 0);
        if (guest.isInsideVehicle()) guest.leaveVehicle();
        guest.teleport(seatLocation(v, 0));
        seatingGuest.add(guest.getUniqueId());
        try {
            return mount(v, 0, guest);
        } finally {
            seatingGuest.remove(guest.getUniqueId());
        }
    }

    /**
     * Seats a player in the first free passenger seat (1 and up) of a driven look-alike (the economy's 기사: its owner
     * riding along). They ride as with a player at the wheel (the seat glides with the car, their camera their own) but
     * steer nothing: only seat 0 drives, and that is the autopilot's. They get off by sneaking (beside the car, at a safe
     * spot). Returns the seat, or -1 (gone, full, they could not sit).
     */
    public int seatRider(long id, Player p) {
        LiveVehicle v = live.get(id);
        if (v == null || !v.driven || p == null || !p.isOnline() || p.isDead() || !v.world.equals(p.getWorld())) return -1;
        int now = v.seatOf(p);
        if (now > 0) return now;
        boolean[] taken = v.taken();
        int seat = -1;
        for (int i = 1; i < taken.length; i++) if (!taken[i]) {
            seat = i;
            break;
        }
        if (seat < 0) return -1;
        if (p.isInsideVehicle()) p.leaveVehicle();
        if (v.seats[seat] != null) leave(v, seat);   // an empty chair left over
        p.teleport(seatLocation(v, seat));
        if (!mount(v, seat, p)) return -1;
        dress.door(v, seat, ticks);
        return seat;
    }

    /** Takes a player riding along off a driven look-alike: they step out beside it (a safe spot). */
    public void unseatRider(long id, Player p) {
        LiveVehicle v = live.get(id);
        int seat = v == null || p == null ? -1 : v.seatOf(p);
        if (seat > 0) leave(v, seat);
    }

    /** The driven look-alike (spawnDriven) this player rides along in (a passenger seat), or 0. */
    public long ridingDriven(Player p) {
        Long id = p == null ? null : partOf(p.getVehicle());
        LiveVehicle v = id == null ? null : live.get(id);
        return v != null && v.driven && v.seatOf(p) > 0 ? v.id : 0;
    }

    /**
     * Puts a driven look-alike somewhere else with whoever sits in it (its driver, a player riding along): they get off
     * without stepping out, are moved to their seats' new places and sit down again. The chunk there must be loaded. false
     * when it is gone.
     */
    public boolean relocateDriven(long id, double x, double y, double z, float yaw) {
        LiveVehicle v = live.get(id);
        if (v == null || !v.driven || !v.world.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) return false;
        Entity[] who = new Entity[v.seats.length];
        for (int i = 0; i < v.seats.length; i++) {
            LiveVehicle.Seat s = v.seats[i];
            if (s == null) continue;
            who[i] = v.occupant(i);
            v.seats[i] = null;
            ejecting.add(s.chair().getUniqueId());
            s.chair().eject();
            ejecting.remove(s.chair().getUniqueId());
            s.chair().remove();
            s.carrier().remove();
        }
        placeTemporary(id, x, y, z, yaw);
        for (int i = 0; i < who.length; i++) {
            Entity e = who[i];
            if (e == null || !e.isValid() || (e instanceof Player p && (!p.isOnline() || p.isDead()))) continue;
            e.teleport(seatLocation(v, i));
            boolean guest = !(e instanceof Player);
            if (guest) seatingGuest.add(e.getUniqueId());
            try {
                mount(v, i, e);
            } finally {
                if (guest) seatingGuest.remove(e.getUniqueId());
            }
        }
        return true;
    }

    /** extra acceleration a vehicle gets at launch and out of bends while someone helps (the economy's 레이서 조수석), by id */
    private final Map<Long, Double> launchAssist = new HashMap<>();

    /**
     * From now on this (real) vehicle accelerates (1 + extra) times as hard when pulling away and out of a bend
     * ({@link #launchFactor}); its top speed stays. 0 takes it off. (The economy: a 레이서 기사 in the passenger seat.)
     */
    public void launchAssist(long id, double extra) {
        if (extra > 0) launchAssist.put(id, Math.min(1, extra));
        else launchAssist.remove(id);
    }

    /** Ticks after the wheels were last turned hard that a vehicle counts as coming out of a bend. */
    static final int BEND_EXIT = 40;

    /**
     * The acceleration factor of a launch assist: 1 + extra while pulling away (under 40% of the top speed) or coming out
     * of a bend (the wheels turned hard within {@link #BEND_EXIT} ticks, under 85% of the top speed); 1 otherwise, and
     * never backing up.
     */
    static double launchFactor(double extra, double speed, double top, long sinceBend) {
        if (extra <= 0 || speed < 0 || top <= 0) return 1;
        if (speed < 0.4 * top) return 1 + extra;
        if (sinceBend <= BEND_EXIT && speed < 0.85 * top) return 1 + extra;
        return 1;
    }

    /** Whether the owner allowed this player to use their vehicles (/탈것 권한; not land trust, not admin). */
    public boolean allowedBy(UUID owner, UUID player) {
        return owner != null && player != null && (owner.equals(player) || granted(owner, player));
    }

    /** Where a seat of a temporary vehicle is now (the driver's: 0), or null. */
    public Location temporarySeat(long id, int seat) {
        LiveVehicle v = live.get(id);
        return v == null || !v.temporary || seat < 0 || seat >= v.seats.length ? null : seatLocation(v, seat);
    }

    /** Takes a temporary vehicle away (its riders step out beside it first). */
    public void removeTemporary(long id) {
        LiveVehicle v = live.get(id);
        if (v != null && v.temporary) despawn(v, false);
    }

    /** Is this temporary vehicle still in the world (its chunk may have unloaded, it may have fallen out of the world)? */
    public boolean temporaryAlive(long id) {
        LiveVehicle v = live.get(id);
        return v != null && v.temporary && v.body != null && v.body.isValid();
    }

    /** Its motion (live: read and changed on the main thread only), or null. */
    public VehiclePhysics.State temporaryState(long id) {
        LiveVehicle v = live.get(id);
        return v == null || !v.temporary ? null : v.st;
    }

    /** Its kind (the item's vehicle section), or null. */
    public VehicleSpec temporarySpec(long id) {
        LiveVehicle v = live.get(id);
        return v == null || !v.temporary ? null : v.spec;
    }

    /** The player at its wheel, or null. */
    public Player temporaryDriver(long id) {
        LiveVehicle v = live.get(id);
        return v == null || !v.temporary ? null : v.rider(0);
    }

    /** Lets the riders of a temporary vehicle get out as from any (a rented bus): a race's kart keeps its driver in. */
    public void letOutOfTemporary(long id) {
        LiveVehicle v = live.get(id);
        if (v != null && v.temporary) v.rental = true;
    }

    /** Whether this player sits at the wheel of this temporary vehicle. */
    public boolean drivesTemporary(long id, Player p) {
        LiveVehicle v = live.get(id);
        return v != null && v.temporary && p != null && p.equals(v.rider(0));
    }

    /** frozen: the driver's keys do nothing (it stands still). */
    public void freezeTemporary(long id, boolean frozen) {
        LiveVehicle v = live.get(id);
        if (v == null || !v.temporary) return;
        v.frozen = frozen;
        if (frozen) {
            v.st.speed = 0;
            v.st.slip = 0;
        }
    }

    /** Its top speed factor from now on (1 = its own; a boost 1.3 ...), 1 .. 2. */
    public void boostTemporary(long id, double factor) {
        LiveVehicle v = live.get(id);
        if (v != null && v.temporary) v.boost = Math.clamp(factor, 1, 2);
    }

    /** Moves it to (x, y, z) facing yaw at once, standing still (a respawn at a checkpoint); the riders go with it. */
    public void placeTemporary(long id, double x, double y, double z, float yaw) {
        LiveVehicle v = live.get(id);
        if (v == null || !v.temporary) return;
        v.st.x = x;
        v.st.y = y;
        v.st.z = z;
        v.st.yaw = VehiclePhysics.wrap(yaw);
        v.st.speed = 0;
        v.st.vy = 0;
        v.st.slip = 0;
        v.st.steer = 0;
        v.st.onGround = false;   // it settles onto the ground under it
        move(v);
    }

    /** Shoves it sideways by (dx, dz) if that does not put it into a block (karts bumping); true when it moved. */
    public boolean nudgeTemporary(long id, double dx, double dz) {
        LiveVehicle v = live.get(id);
        if (v == null || !v.temporary) return false;
        WorldTerrain t = new WorldTerrain(v.world);
        if (VehiclePhysics.collides(v.st.x + dx, v.st.y, v.st.z + dz, v.st.yaw, v.spec, t)) return false;
        v.st.x += dx;
        v.st.z += dz;
        move(v);
        return true;
    }

    // ------------------------------------------------------------------------------------------
    // Away on a job (the economy server's 기사: someone else drives it, nobody sees it meanwhile)
    // ------------------------------------------------------------------------------------------

    /** A vehicle's spec by its item key (null: no such vehicle item). */
    // ------------------------------------------------------------------------------------------
    // 5th-generation semi trucks (SemiSpec): the trailer each vehicle has on
    // ------------------------------------------------------------------------------------------

    /** The spec a vehicle of this item with this id is driven and drawn with: a semi truck with the trailer it has on. */
    VehicleSpec specFor(CustomItem item, long id) {
        VehicleSpec base = item.vehicle();
        if (base.semi() == null) return base;
        String kind = trailers.get(id);
        if (kind == null || !base.semi().kinds().containsKey(kind)) return base;
        return semiSpecs.computeIfAbsent(item.key().asString() + "#" + kind, k -> base.withTrailer(kind));
    }

    /** Is this item a semi truck (a head that takes the trailer kinds of {@code vehicle.semi})? */
    public boolean isSemi(String itemKey) {
        VehicleSpec s = specOf(itemKey);
        return s != null && s.semi() != null;
    }

    /** A semi truck item's trailer kinds (in the file's order: id, name, group), the first its default; empty for others. */
    public List<SemiSpec.Kind> trailerKinds(String itemKey) {
        VehicleSpec s = specOf(itemKey);
        return s == null || s.semi() == null ? List.of() : List.copyOf(s.semi().kinds().values());
    }

    /** A semi truck item's default trailer kind, or null. */
    public String defaultTrailer(String itemKey) {
        VehicleSpec s = specOf(itemKey);
        return s == null || s.semi() == null ? null : s.semi().fallback();
    }

    /** The item of a vehicle the plugin knows now (shown, parked in a world, or away), or null. */
    private String itemOf(long id) {
        LiveVehicle v = live.get(id);
        if (v != null) return v.item.key().asString();
        VehicleStore.Row r = parked.get(id);
        if (r != null) return r.item();
        ParkedLoad a = away.get(id);
        return a == null ? null : a.row().item();
    }

    /** The trailer kind a semi truck has on (its item's default without one set); null when it is no semi truck the plugin knows now. */
    public String trailerOf(long id) {
        String item = itemOf(id);
        if (item == null || !isSemi(item)) return null;
        String k = trailers.get(id);
        return k != null && specOf(item).semi().kinds().containsKey(k) ? k : defaultTrailer(item);
    }

    /**
     * Puts another kind of trailer on a semi truck (터미널 정비 칸): only one shown, standing still, nobody aboard or in its
     * bed, the bed empty. It is drawn again at once with it. null = done, else why not: not-semi, unknown, not-shown,
     * moving, busy, cargo, same.
     */
    public String setTrailer(long id, String kind) {
        String item = itemOf(id);
        if (item == null || !isSemi(item)) return "not-semi";
        if (!specOf(item).semi().kinds().containsKey(kind)) return "unknown";
        if (kind.equals(trailerOf(id))) return "same";
        LiveVehicle v = live.get(id);
        if (v == null || v.temporary || busy.contains(id) || away.containsKey(id)) return "not-shown";
        if (Math.abs(v.st.speed) > 1e-6) return "moving";
        if (v.hasRiders() || v.puller != null || v.cargoViewer != null) return "busy";
        if (!v.cargoEmpty()) return "cargo";
        trailers.put(id, kind);
        trailerStore.save(id, kind, System.currentTimeMillis());
        removeParts(v, false);
        v.spec = specFor(v.item, id);
        v.cargo = resized(v.cargo, v.spec);
        v.train = new TrainView(v.spec.train(), TrainPhysics.straight(v.st, v.spec.train()));
        trains.save(id, v.train.units, System.currentTimeMillis());
        weighed(v);
        v.stage = stageOf(v);
        tools.attach(v);
        spawnParts(v);
        v.world.playSound(at(v), Sound.BLOCK_ANVIL_PLACE, SoundCategory.NEUTRAL, 0.6f, 0.8f);
        return null;
    }

    /**
     * Marks a new (not yet placed) semi truck item with the trailer it comes with: the vehicle it becomes the first time it
     * is placed has it on. An item that already is a vehicle with a number, a kind its item does not take or anything else:
     * left alone (false).
     */
    public boolean bindTrailer(ItemStack it, String kind) {
        if (it == null || it.isEmpty() || idOf(it) > 0) return false;
        CustomItem item = plugin.content().itemOf(it).filter(CustomItem::isVehicle).orElse(null);
        if (item == null || item.vehicle().semi() == null || !item.vehicle().semi().kinds().containsKey(kind)) return false;
        it.editMeta(m -> m.getPersistentDataContainer().set(ITEM_TRAILER, PersistentDataType.STRING, kind));
        return true;
    }

    /** The trailer a not yet placed semi truck item comes with (bindTrailer), or null. */
    public static String trailerOnItem(ItemStack it) {
        if (it == null || it.isEmpty() || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(ITEM_TRAILER, PersistentDataType.STRING);
    }

    /** The ids of an owner's semi trucks (in the world, items, away; not those that look lost). */
    public java.util.concurrent.CompletableFuture<List<Long>> semisOf(UUID owner) {
        return store.list(owner, 1000).thenApply(rows -> {
            List<Long> out = new ArrayList<>();
            for (VehicleStore.Row r : rows) {
                VehicleSpec s = specOf(r.item());
                if (s != null && s.semi() != null) out.add(r.id());
            }
            return out;
        });
    }

    /** A wing body trailer opens its sides for this many ticks (a dock unloading it); false when it has none or is not shown. */
    public boolean openWings(long id, int ticks) {
        LiveVehicle v = live.get(id);
        return v != null && SemiView.openWings(v, ticks);
    }

    /**
     * How a shown vehicle moves now (for what watches a load on its way: the economy's 계약 짐): where it is, its speed
     * (blocks/s, + forward), on the ground, bumped into something this tick, how fast it falls, who drives it (null: nobody).
     */
    public record Motion(World world, double x, double y, double z, float yaw, double speed, boolean onGround, boolean bumped, double vy,
                         UUID driver, boolean riders) {}

    /** A shown vehicle's motion now, or null (not shown, or a temporary one). */
    public Motion motion(long id) {
        LiveVehicle v = live.get(id);
        if (v == null || v.temporary) return null;
        Player d = v.spec.pulled() ? null : v.rider(0);
        return new Motion(v.world, v.st.x, v.st.y, v.st.z, v.st.yaw, v.st.speed, v.st.onGround, v.st.bumped, v.st.vy,
                d == null ? null : d.getUniqueId(), v.hasRiders());
    }

    /** The points of a shown vehicle's units (its own centre first, then its towed units'), or empty. */
    public List<double[]> unitPoints(long id) {
        LiveVehicle v = live.get(id);
        if (v == null) return List.of();
        List<double[]> out = new ArrayList<>();
        out.add(new double[]{v.st.x, v.st.y, v.st.z, v.st.yaw});
        if (v.train != null) for (VehiclePhysics.State u : v.train.units) out.add(new double[]{u.x, u.y, u.z, u.yaw});
        return out;
    }

    /** The trailer's rear (world x, y, z) of a shown semi truck: where its doors are; null for anything else. */
    public double[] trailerRear(long id) {
        LiveVehicle v = live.get(id);
        if (v == null || v.train == null || v.spec.semi() == null || v.train.units.isEmpty()) return null;
        VehiclePhysics.State u = v.train.units.getFirst();
        TrainSpec.Trailer tr = v.spec.train().trailers().getFirst();
        return VehiclePhysics.world(u.x, u.y, u.z, u.yaw, new VehicleSpec.Vec(0, 1, -tr.unit().length() / 2 - 0.3));
    }

    /** The settings now (SemiView draws with them). */
    Settings settingsNow() {
        return settings;
    }

    public VehicleSpec specOf(String itemKey) {
        return plugin.content().item(itemKey).filter(CustomItem::isVehicle).map(CustomItem::vehicle).orElse(null);
    }

    /** A vehicle item's 세대 ({@link VehicleSpec#generation}: 0 = none, or not a vehicle). */
    public int generation(String itemKey) {
        VehicleSpec s = specOf(itemKey);
        return s == null ? 0 : s.generation();
    }

    /** Is this vehicle away on a job ({@link #sendAway})? */
    public boolean isAway(long id) {
        return away.containsKey(id);
    }

    /**
     * Sends a vehicle standing in the world away on a job: it stops being shown and stays out of the world (VehicleStore
     * AWAY, kept over a restart) with its bed until {@link #returnFromAway}. Meanwhile it cannot be picked up, recalled,
     * given or deleted. Only one standing still with nobody aboard, pulling it or in its bed, and no database step on its
     * way. false = refused now (done is not called); true = on its way, done tells (on the main thread) whether it went.
     */
    public boolean sendAway(long id, java.util.function.Consumer<Boolean> done) {
        if (id <= 0 || busy.contains(id) || away.containsKey(id)) return false;
        LiveVehicle v = live.get(id);
        if (v != null) {
            if (v.temporary || v.st.speed != 0 || v.puller != null || v.hasRiders() || v.cargoViewer != null) return false;
            syncCargo(v);
            despawn(v, true);   // saved where it stands, its bed with it: into parked, as a hidden vehicle
        }
        VehicleStore.Row row = parked.remove(id);
        if (row == null) return false;
        ParkedLoad kept = parkedLoads.remove(id);
        ItemStack[] cargo = kept != null && kept.row() == row ? kept.cargo() : decode(row.cargo());
        busy.add(id);
        store.away(id, System.currentTimeMillis()).whenComplete((ok, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            busy.remove(id);
            if (err != null || !Boolean.TRUE.equals(ok)) {
                parked.put(id, row);   // still in the world: shown again
                parkedLoads.put(id, new ParkedLoad(row, cargo));
                spawnSoon = true;
                if (done != null) done.accept(false);
                return;
            }
            away.put(id, new ParkedLoad(new VehicleStore.Row(row.id(), row.item(), row.owner(), row.ownerName(), VehicleStore.State.AWAY, row.token(),
                    row.pos(), row.cargo(), row.created(), System.currentTimeMillis(), row.holder()), cargo));
            plugin.getLogger().info("[탈것] #" + id + " (" + row.item() + ", 주인 " + row.ownerName() + ") 운송 나감");
            if (done != null) done.accept(true);
        }));
        return true;
    }

    /** An away vehicle's bed (copies, by slot; empty slots null), or null when it is not away. */
    public ItemStack[] awayContents(long id) {
        ParkedLoad a = away.get(id);
        if (a == null) return null;
        ItemStack[] c = a.cargo() == null ? new ItemStack[0] : a.cargo();
        ItemStack[] out = new ItemStack[c.length];
        for (int i = 0; i < c.length; i++) out[i] = c[i] == null || c[i].isEmpty() ? null : c[i].clone();
        return out;
    }

    /** An away vehicle's row as it was sent (item, owner, where it stood), or null. */
    public VehicleStore.Row awayRow(long id) {
        ParkedLoad a = away.get(id);
        return a == null ? null : a.row();
    }

    /** The ids of every vehicle away now. */
    public java.util.Set<Long> awayIds() {
        return java.util.Set.copyOf(away.keySet());
    }

    /**
     * Takes things out of an away vehicle's bed (a sale its driver made): the slots `take` picks. The bed is stored before
     * this returns the stacks taken (what was sold is out of the bed in the database before it is paid). null = not away.
     */
    public List<ItemStack> unloadAway(long id, java.util.function.IntPredicate take) {
        ParkedLoad a = away.get(id);
        if (a == null || busy.contains(id)) return null;
        ItemStack[] cargo = a.cargo() == null ? new ItemStack[0] : a.cargo();
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < cargo.length; i++) {
            if (cargo[i] == null || cargo[i].isEmpty() || !take.test(i)) continue;
            out.add(cargo[i]);
            cargo[i] = null;
        }
        if (!out.isEmpty()) {
            long now = System.currentTimeMillis();
            byte[] bytes = encode(cargo);
            VehicleStore.Row r = a.row();
            away.put(id, new ParkedLoad(new VehicleStore.Row(r.id(), r.item(), r.owner(), r.ownerName(), r.state(), r.token(), r.pos(), bytes,
                    r.created(), now, r.holder()), cargo));
            store.cargo(id, bytes, now);
        }
        return out;
    }

    /**
     * Brings an away vehicle back into the world here, standing straight, facing yaw, its bed as it is now; its trip starts
     * again there. false = not away (or busy, or no world); true = on its way, done tells (on the main thread) whether it is
     * back. It is shown as soon as its chunk is loaded.
     */
    public boolean returnFromAway(long id, Location at, float yaw, java.util.function.Consumer<Boolean> done) {
        ParkedLoad a = away.get(id);
        if (a == null || busy.contains(id) || at == null || at.getWorld() == null) return false;
        World w = at.getWorld();
        VehicleStore.Pos pos = new VehicleStore.Pos(w.getUID(), w.getName(), at.getX(), at.getY(), at.getZ(), yaw);
        busy.add(id);
        store.back(id, pos, System.currentTimeMillis()).whenComplete((ok, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            busy.remove(id);
            if (err != null || !Boolean.TRUE.equals(ok)) {
                if (done != null) done.accept(false);
                return;
            }
            ParkedLoad now = away.remove(id);
            if (now == null) now = a;
            long t = System.currentTimeMillis();
            VehicleStore.Row r = now.row();
            VehicleStore.Row back = new VehicleStore.Row(r.id(), r.item(), r.owner(), r.ownerName(), VehicleStore.State.WORLD, r.token(), pos, r.cargo(),
                    r.created(), t, r.holder());
            if (trainSaved.remove(id) != null) trains.delete(id);   // its towed units stand straight behind it at the new place
            parked.put(id, back);
            if (now.cargo() != null) parkedLoads.put(id, new ParkedLoad(back, now.cargo()));
            VehicleTrip trip = trips.get(id);
            if (trip != null) {
                trip.reset(w.getName(), pos.x(), pos.z(), t);
                saveTrip(id);
            }
            spawnSoon = true;
            plugin.getLogger().info("[탈것] #" + id + " (" + r.item() + ", 주인 " + r.ownerName() + ") 운송에서 돌아옴: " + w.getName() + " "
                    + Math.round(pos.x()) + " " + Math.round(pos.y()) + " " + Math.round(pos.z()));
            if (done != null) done.accept(true);
        }));
        return true;
    }

    /**
     * Whether a vehicle stands with its centre within radius (x, z) of a place: shown or not (a chunk not loaded), not
     * counting those away. For finding a free parking space.
     */
    public boolean occupied(World w, double x, double z, double radius) {
        double r2 = radius * radius;
        for (LiveVehicle v : live.values()) {
            if (!v.world.equals(w) || v.driven) continue;   // (a driven look-alike: a vehicle away, passing)
            double dx = v.st.x - x, dz = v.st.z - z;
            if (dx * dx + dz * dz <= r2) return true;
        }
        for (VehicleStore.Row r : parked.values()) {
            if (r.pos() == null || !r.pos().world().equals(w.getUID())) continue;
            double dx = r.pos().x() - x, dz = r.pos().z() - z;
            if (dx * dx + dz * dz <= r2) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------
    // A bed changed by a content plugin (the economy server's 위탁 운송 · 서버 화물)
    // ------------------------------------------------------------------------------------------

    /**
     * Rewrites the bed of a vehicle that is shown or away: `edit` gets a copy of it (by slot, empty slots null) and gives
     * back what it is to hold (the same length; null = leave it). A shown vehicle's open bed view is closed first, its
     * load changed (its trip starts again there) and stored at once; an away one's is stored at once. Only when a shown
     * bed is still at `version` (-1: any). false = not shown or away (or busy), not at that version, or nothing changed.
     */
    public boolean rewriteBed(long id, long version, java.util.function.UnaryOperator<ItemStack[]> edit) {
        if (id <= 0 || busy.contains(id)) return false;
        LiveVehicle v = live.get(id);
        if (v != null) {
            if (v.cargo == null || v.temporary) return false;
            closeCargo(v);
            if (version >= 0 && v.cargoVersion != version) return false;
            ItemStack[] copy = new ItemStack[v.cargo.length];
            for (int i = 0; i < copy.length; i++) copy[i] = v.cargo[i] == null || v.cargo[i].isEmpty() ? null : v.cargo[i].clone();
            ItemStack[] out = edit.apply(copy);
            if (out == null || out.length != v.cargo.length) return false;
            for (int i = 0; i < out.length; i++) v.cargo[i] = out[i] == null || out[i].isEmpty() ? null : out[i];
            cargoChanged(v, true);
            flushCargo(v);
            return true;
        }
        ParkedLoad a = away.get(id);
        if (a == null) return false;
        ItemStack[] cargo = a.cargo() == null ? new ItemStack[0] : a.cargo();
        ItemStack[] copy = new ItemStack[cargo.length];
        for (int i = 0; i < copy.length; i++) copy[i] = cargo[i] == null || cargo[i].isEmpty() ? null : cargo[i].clone();
        ItemStack[] out = edit.apply(copy);
        if (out == null || out.length != cargo.length) return false;
        for (int i = 0; i < out.length; i++) if (out[i] != null && out[i].isEmpty()) out[i] = null;
        long now = System.currentTimeMillis();
        byte[] bytes = encode(out);
        VehicleStore.Row r = a.row();
        away.put(id, new ParkedLoad(new VehicleStore.Row(r.id(), r.item(), r.owner(), r.ownerName(), r.state(), r.token(), r.pos(), bytes,
                r.created(), now, r.holder()), out));
        store.cargo(id, bytes, now);
        return true;
    }

    /** How many slots a shown vehicle's bed has (0: not shown, or no bed). */
    public int bedSlots(long id) {
        LiveVehicle v = live.get(id);
        return v == null || v.cargo == null ? 0 : v.cargo.length;
    }

    // ------------------------------------------------------------------------------------------
    // Look-alikes only drawn (VehicleGhosts): a vehicle away on a job seen driving the 국도
    // ------------------------------------------------------------------------------------------

    /**
     * A copy of this item's vehicle that is only drawn (its body, wheels and, loaded, its full load) at a place facing its
     * yaw: nothing to ride, click, pick up or bump into, never saved. Its chunk must be loaded (never loads one). Its id
     * (above 0), or 0 when it could not be made.
     */
    public long spawnGhost(String itemKey, Location at, boolean loaded) {
        CustomItem item = plugin.content().item(itemKey).filter(CustomItem::isVehicle).orElse(null);
        return item == null || at == null ? 0 : ghosts.spawn(item, at, loaded);
    }

    /**
     * Moves a ghost to (x, y, z) facing yaw, gliding over ticks (its wheels turning, its driver with it). false = gone (its
     * chunk unloaded: then it is removed).
     */
    public boolean moveGhost(long id, double x, double y, double z, float yaw, int ticks) {
        return ghosts.move(id, x, y, z, yaw, ticks);
    }

    /** Where a ghost's seat is now (the driver's: 0), or null. */
    public Location ghostSeat(long id, int seat) {
        return ghosts.seat(id, seat);
    }

    /** Sits a guest (a mannequin, never a player) at a ghost's wheel; false when it could not. */
    public boolean seatInGhost(long id, Entity guest) {
        return ghosts.seat(id, guest);
    }

    /** Lets the guest at a ghost's wheel off where it is. */
    public void unseatGhost(long id) {
        ghosts.unseat(id);
    }

    public boolean ghostAlive(long id) {
        return ghosts.alive(id);
    }

    /** Takes a ghost away (a guest at its wheel stays: it is the caller's to remove). */
    public void removeGhost(long id) {
        ghosts.remove(id);
    }
}
