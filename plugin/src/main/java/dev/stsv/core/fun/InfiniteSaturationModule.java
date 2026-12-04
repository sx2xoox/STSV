package dev.stsv.core.fun;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.module.StsvModule;
import dev.stsv.core.unlock.UnlockModule;
import dev.stsv.core.util.Lang;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 무한 포화: a donation unlock ({@link UnlockModule} kind {@link #KIND}, id {@link #ID}). While its owner has it on
 * (/포화 켜기|끄기, kept in {@link SaturationStore}), hunger never goes down: exhaustion is cancelled (so neither the
 * saturation nor the food bar drop), a fall of the food level is cancelled, and both are topped up when it turns on.
 * Eating still works as ever (only always-edible food can be eaten on a full bar: golden apples and the like keep their
 * effects).
 *
 * <p>Not in games that run hunger themselves ({@link #excluded}): a minigame (서킷 · 알까기 · 볼링 · 능력자 대전: they put a
 * return point on the player, and their world), whatever holds the player ({@link dev.stsv.core.util.Occupied}), and the
 * economy's tutorial (길라잡이: its return tag). There hunger is left to them.
 *
 * <p>Costs nothing for others: no timer, and the hunger events look up a set of the players who have it on first.
 */
public final class InfiniteSaturationModule implements StsvModule, Listener, TabExecutor {

    public static final String KIND = "saturation";
    public static final String ID = "infinite";
    /** The 길라잡이 (economy plugin) puts this on a player in the tutorial. */
    static final NamespacedKey GUIDE_RETURN = new NamespacedKey("economy", "guide_return");

    private STSVPlugin plugin;
    private SaturationStore store;
    private String minigameWorld;
    /** Players whose on/off was read (present) and whether they turned it off. */
    private final Map<UUID, Boolean> off = new ConcurrentHashMap<>();
    /** Owners with it on: the only ones the hunger events look further at. */
    private final Set<UUID> active = ConcurrentHashMap.newKeySet();

    @Override
    public String id() {
        return "infinite-saturation";
    }

    @Override
    public void enable(STSVPlugin plugin) {
        this.plugin = plugin;
        minigameWorld = plugin.getConfig().getString("minigames.world");
        store = new SaturationStore(plugin.db());
        store.init();
        if (plugin.unlocks() != null) {
            plugin.unlocks().register(kind(this::update));
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        PluginCommand c = plugin.getCommand("포화");
        if (c != null) {
            c.setExecutor(this);
            c.setTabCompleter(this);
        }
        for (Player p : Bukkit.getOnlinePlayers()) load(p);
    }

    @Override
    public void reload() {
        minigameWorld = plugin.getConfig().getString("minigames.world");
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(this);
        off.clear();
        active.clear();
    }

    /** Its kind in the book of what players own: "saturation:infinite", 포화 in /관리자 해금; told on a grant or a refund. */
    public static UnlockModule.Kind kind(java.util.function.Consumer<UUID> changed) {
        return new UnlockModule.Kind(KIND, "포화", id -> ID.equals(id) ? "무한 포화" : id, () -> Set.of(ID),
                id -> new ItemStack(Material.GOLDEN_CARROT), null, (player, id) -> changed.accept(player));
    }

    // ------------------------------------------------------------------------------------------
    // Who has it on
    // ------------------------------------------------------------------------------------------

    /** Whether a player owns it (online only). */
    public boolean owns(Player p) {
        return plugin.unlocks() != null && plugin.unlocks().has(p.getUniqueId(), KIND, ID);
    }

    /** Whether it works for the player now: owned and turned on (before the place is looked at). */
    public boolean on(Player p) {
        return active.contains(p.getUniqueId());
    }

    /** Whether it is on: owned, its on/off read, and not turned off. */
    static boolean wanted(boolean owned, Boolean turnedOff) {
        return owned && Boolean.FALSE.equals(turnedOff);
    }

    /**
     * Where hunger is someone else's business: a game holds the player, they are in a minigame (its return point, or its
     * world) or in the tutorial (its return tag).
     */
    static boolean excluded(boolean occupied, boolean minigameReturn, boolean guideReturn, String world, String minigameWorld) {
        return occupied || minigameReturn || guideReturn || (world != null && world.equals(minigameWorld));
    }

    private boolean excluded(Player p) {
        var pdc = p.getPersistentDataContainer();
        return excluded(dev.stsv.core.util.Occupied.test(p), pdc.has(dev.stsv.core.minigame.ReturnPoint.KEY), pdc.has(GUIDE_RETURN),
                p.getWorld().getName(), minigameWorld);
    }

    private void load(Player p) {
        UUID u = p.getUniqueId();
        store.off(u).thenAccept(o -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            off.put(u, o);
            update(u);
        })).exceptionally(err -> {
            plugin.getLogger().log(Level.WARNING, "[무한 포화] " + p.getName() + " 의 설정을 읽지 못함", err);
            return null;
        });
    }

    /** Works out again whether the player has it on (after a grant, a refund, a toggle or the join's reading). */
    private void update(UUID u) {
        Player p = Bukkit.getPlayer(u);
        if (p == null) return;
        if (wanted(owns(p), off.get(u))) {
            if (active.add(u)) topUp(p);
        } else {
            active.remove(u);
        }
    }

    private void topUp(Player p) {
        if (!on(p) || excluded(p) || p.isDead()) return;
        if (p.getFoodLevel() < 20) p.setFoodLevel(20);
        if (p.getSaturation() < 20) p.setSaturation(20);
        p.setExhaustion(0);
    }

    private void topUpSoon(Player p) {
        if (on(p)) Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) topUp(p); });
    }

    // ------------------------------------------------------------------------------------------
    // Hunger
    // ------------------------------------------------------------------------------------------

    /** Sprinting, jumping, fighting, mining, healing: none of it uses up saturation or food. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExhaustion(EntityExhaustionEvent e) {
        if (e.getEntity() instanceof Player p && active.contains(p.getUniqueId()) && !excluded(p)) e.setCancelled(true);
    }

    /** Whatever else would lower the food bar (another plugin, the hunger effect's leftovers): not while it is on. Eating goes through. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player p) || !active.contains(p.getUniqueId())) return;
        if (e.getFoodLevel() < p.getFoodLevel() && !excluded(p)) {
            e.setCancelled(true);
            topUpSoon(p);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        load(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        off.remove(e.getPlayer().getUniqueId());
        active.remove(e.getPlayer().getUniqueId());
    }

    /** Back from a game or the tutorial (they put the old bar back): full again. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        topUpSoon(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        topUpSoon(e.getPlayer());
    }

    // ------------------------------------------------------------------------------------------
    // /포화 [켜기|끄기]
    // ------------------------------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Lang.msg("common.players-only"));
            return true;
        }
        if (!owns(p)) {
            p.sendMessage(Lang.msg("saturation.not-owned"));
            return true;
        }
        UUID u = p.getUniqueId();
        Boolean was = off.get(u);
        if (was == null) {
            p.sendMessage(Lang.msg("saturation.loading"));
            return true;
        }
        Boolean turnOn = turnOn(args.length == 0 ? "" : args[0], was);
        if (turnOn == null) {
            p.sendMessage(Lang.msg("saturation.usage"));
            return true;
        }
        off.put(u, !turnOn);
        update(u);
        store.set(u, turnOn, System.currentTimeMillis()).exceptionally(err -> {
            plugin.getLogger().log(Level.WARNING, "[무한 포화] " + p.getName() + " 의 설정을 저장하지 못함", err);
            return null;
        });
        p.sendMessage(Lang.msg(turnOn ? "saturation.enabled" : "saturation.disabled"));
        if (turnOn && excluded(p)) p.sendMessage(Lang.msg("saturation.not-here"));
        return true;
    }

    /** What /포화 asks for: on (true), off (false), the other way round with no word, null for a word it does not know. */
    static Boolean turnOn(String word, boolean turnedOff) {
        return switch (word) {
            case "" -> turnedOff;
            case "켜기", "켬", "on" -> true;
            case "끄기", "끔", "off" -> false;
            default -> null;
        };
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? List.of("켜기", "끄기") : List.of();
    }
}
