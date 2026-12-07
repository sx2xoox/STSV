package dev.stsv.economy.droplog;

import dev.stsv.core.util.Lang;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.droplog.DropLogStore.Kind;
import dev.stsv.economy.droplog.DropLogStore.Row;
import dev.stsv.economy.land.log.Durations;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Level;

/**
 * 떨군 아이템 기록 (README "떨군 아이템 기록").
 *
 * <p>Every item a player throws (Q, or out of an inventory screen) or spills by dying is written down, and its item
 * entity is marked with whose it is (a persistent tag, so it holds across a restart). Whatever then happens to a marked
 * item is written too: a player picks it up (the owner or someone else, and how many), a hopper or a mob takes it, or
 * it is lost (despawned after 5 minutes, burned, blown up, fallen out of the world). Two marked items of different
 * owners never merge on the ground, so a pickup always names the right owner. Unmarked items (block and mob drops) are
 * not written: the log is about what players let go of.
 *
 * <p>Death drops: the death event lists the stacks, the items appear right after it (same tick). Each spawned item is
 * matched to a stack of the death (same world, near, same item and amount) and marked; stacks no spawn matched are
 * written without an item entity.
 *
 * <p>Administrators read it with /관리자 드롭기록 <플레이어|여기> (README).
 */
public final class DropLogModule extends EcoModule {

    static final NamespacedKey OWNER = new NamespacedKey("economy", "drop_owner");
    private static final int PER_PAGE = 10;

    /** A death whose drops are about to appear (this tick). */
    private static final class Death {
        final Player player;
        final Location at;
        final List<ItemStack> left;

        Death(Player player, Location at, List<ItemStack> left) {
            this.player = player;
            this.at = at;
            this.left = left;
        }
    }

    private DropLogStore store;
    private final ConcurrentLinkedQueue<Row> queue = new ConcurrentLinkedQueue<>();
    private final List<Death> deaths = new ArrayList<>();

    public DropLogModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "eco-drop-log";
    }

    @Override
    protected void start() {
        store = new DropLogStore(core.db());
        store.init();
        every(20, this::flush);
        every(20 * 60 * 60, this::prune);
        Bukkit.getScheduler().runTaskLater(eco, this::prune, 20 * 90);
    }

    @Override
    protected void stop() {
        closeDeaths();
        List<Row> rest = drain();
        if (rest.isEmpty()) return;
        try {
            store.write(rest).get(10, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            eco.getLogger().log(Level.WARNING, "드롭 기록: 마지막 " + rest.size() + "줄을 쓰지 못함", e);
        }
    }

    public DropLogStore store() {
        return store;
    }

    private boolean on() {
        return eco.getConfig().getBoolean("drop-log.enabled");
    }

    // ------------------------------------------------------------------------------------------
    // Writing
    // ------------------------------------------------------------------------------------------

    private static UUID owner(Item it) {
        String s = it.getPersistentDataContainer().get(OWNER, PersistentDataType.STRING);
        if (s == null) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void mark(Item it, UUID owner) {
        it.getPersistentDataContainer().set(OWNER, PersistentDataType.STRING, owner.toString());
    }

    private static String name(ItemStack s) {
        String mm = Items.mmName(s);
        return mm.length() <= 300 ? mm : net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(Items.plainName(s));
    }

    private static byte[] bytes(ItemStack s) {
        try {
            return s.serializeAsBytes();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void log(Kind kind, Player actor, UUID owner, Location at, ItemStack stack, int amount, String note, UUID entity) {
        queue.add(new Row(0, now(), kind, actor == null ? null : actor.getUniqueId(), actor == null ? null : actor.getName(), owner, Players.accountName(owner),
                at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ(), bytes(stack), name(stack), amount, note, entity));
    }

    private List<Row> drain() {
        List<Row> out = new ArrayList<>();
        for (Row r; (r = queue.poll()) != null; ) out.add(r);
        return out;
    }

    private void flush() {
        List<Row> rows = drain();
        if (rows.isEmpty()) return;
        store.write(rows).exceptionally(err -> {
            eco.getLogger().log(Level.WARNING, "드롭 기록: " + rows.size() + "줄을 쓰지 못함", err);
            return null;
        });
    }

    private void prune() {
        int days = eco.getConfig().getInt("drop-log.keep-days");
        if (days <= 0) return;
        store.prune(now() - days * 86_400_000L).thenAccept(n -> {
            if (n > 0) eco.getLogger().info("드롭 기록: " + days + "일 지난 " + n + "줄을 지웠습니다.");
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (!on()) return;
        Item it = e.getItemDrop();
        Player p = e.getPlayer();
        mark(it, p.getUniqueId());
        ItemStack s = it.getItemStack();
        log(Kind.DROP, p, p.getUniqueId(), it.getLocation(), s, s.getAmount(), null, it.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        if (!on() || e.getKeepInventory()) return;
        List<ItemStack> left = new ArrayList<>();
        for (ItemStack s : e.getDrops()) if (s != null && !s.isEmpty()) left.add(s.clone());
        if (left.isEmpty()) return;
        boolean first = deaths.isEmpty();
        deaths.add(new Death(e.getPlayer(), e.getPlayer().getLocation(), left));
        // the drops appear in this tick; whatever no item matched is written without one
        if (first) Bukkit.getScheduler().runTask(eco, this::closeDeaths);
    }

    private void closeDeaths() {
        for (Death d : deaths) {
            for (ItemStack s : d.left) log(Kind.DEATH, d.player, d.player.getUniqueId(), d.at, s, s.getAmount(), null, null);
        }
        deaths.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(ItemSpawnEvent e) {
        if (deaths.isEmpty()) return;
        Item it = e.getEntity();
        if (owner(it) != null) return;
        ItemStack s = it.getItemStack();
        Location l = it.getLocation();
        for (Death d : deaths) {
            if (d.at.getWorld() != l.getWorld() || d.at.distanceSquared(l) > 9) continue;
            for (Iterator<ItemStack> i = d.left.iterator(); i.hasNext(); ) {
                ItemStack want = i.next();
                if (want.getAmount() != s.getAmount() || !want.isSimilar(s)) continue;
                i.remove();
                mark(it, d.player.getUniqueId());
                log(Kind.DEATH, d.player, d.player.getUniqueId(), d.at, s, s.getAmount(), null, it.getUniqueId());
                return;
            }
        }
    }

    /** Items of different owners (or a marked one and an unmarked one) stay apart, so a pickup names the right owner. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMerge(ItemMergeEvent e) {
        if (!Objects.equals(owner(e.getEntity()), owner(e.getTarget()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        Item it = e.getItem();
        UUID owner = owner(it);
        if (owner == null || !on()) return;
        ItemStack s = it.getItemStack();
        int amount = s.getAmount() - Math.max(0, e.getRemaining());
        if (amount <= 0) return;
        LivingEntity who = e.getEntity();
        if (who instanceof Player p) log(Kind.PICKUP, p, owner, it.getLocation(), s, amount, null, it.getUniqueId());
        else log(Kind.MOB, null, owner, it.getLocation(), s, amount, who.getType().getKey().getKey(), it.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHopper(InventoryPickupItemEvent e) {
        Item it = e.getItem();
        UUID owner = owner(it);
        if (owner == null || !on()) return;
        Location inv = e.getInventory().getLocation();
        Location at = inv != null && inv.getWorld() != null ? inv : it.getLocation();
        ItemStack s = it.getItemStack().clone();
        int before = s.getAmount();
        // a hopper may take only part of it: what it took is known once it has
        Bukkit.getScheduler().runTask(eco, () -> {
            int after = it.isValid() ? it.getItemStack().getAmount() : 0;
            if (before - after > 0) log(Kind.HOPPER, null, owner, at, s, before - after, null, it.getUniqueId());
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemove(EntityRemoveEvent e) {
        if (!(e.getEntity() instanceof Item it)) return;
        String why = switch (e.getCause()) {
            case DESPAWN -> "despawn";
            case DEATH, EXPLODE -> "destroyed";
            case OUT_OF_WORLD -> "void";
            case DISCARD, PLUGIN -> "removed";
            default -> null;   // picked up, merged, unloaded: written elsewhere or not gone
        };
        if (why == null) return;
        UUID owner = owner(it);
        if (owner == null || !on()) return;
        ItemStack s = it.getItemStack();
        if (s.isEmpty()) return;
        log(Kind.LOST, null, owner, it.getLocation(), s, s.getAmount(), why, it.getUniqueId());
    }

    // ------------------------------------------------------------------------------------------
    // Reading: /관리자 드롭기록
    // ------------------------------------------------------------------------------------------

    public static final String USAGE = "<플레이어|여기 [반경]|추적 <id>> [시간: 30m·6h·2d] [쪽]";

    private String when(long at) {
        return DateTimeFormatter.ofPattern("MM.dd HH:mm").withZone(ZoneId.of(eco.getConfig().getString("time.zone"))).format(Instant.ofEpochMilli(at));
    }

    private long keep() {
        return Math.max(1, eco.getConfig().getInt("drop-log.keep-days")) * 86_400_000L;
    }

    /** /관리자 드롭기록 <플레이어|여기 [반경]|추적 <id>> [시간] [쪽] */
    public void admin(CommandSender s, String[] a) {
        if (a.length < 1) {
            s.sendMessage(Lang.msg("drop-log.usage"));
            return;
        }
        if (a[0].equals("추적")) {
            trail(s, a);
            return;
        }
        boolean here = a[0].equals("여기");
        DropQuery q = DropQuery.parse(a, 1, here);
        if (q.bad() != null) {
            s.sendMessage(Lang.msg("drop-log.bad-word", "word", q.bad()));
            return;
        }
        long ms = q.ms() > 0 ? q.ms() : keep();
        long since = now() - ms;
        int offset = (q.page() - 1) * PER_PAGE;
        flush();
        if (here) {
            if (!(s instanceof Player p)) {
                s.sendMessage(Lang.msg("drop-log.players-only"));
                return;
            }
            Location l = p.getLocation();
            String head = Lang.raw("drop-log.head-here", "radius", q.radius(), "time", Durations.text(ms), "page", q.page());
            String next = "/관리자 드롭기록 여기 " + q.words(true) + " " + (q.page() + 1);
            later(() -> store.near(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ(), q.radius(), since, offset, PER_PAGE)
                    .thenAccept(rows -> sync(() -> show(s, head, rows, next))));
            return;
        }
        Players.find(a[0], found -> {
            if (found.isEmpty()) {
                s.sendMessage(Lang.msg("drop-log.no-player", "player", a[0]));
                return;
            }
            UUID who = found.get();
            String head = Lang.raw("drop-log.head-player", "player", Players.name(who), "time", Durations.text(ms), "page", q.page());
            String next = ("/관리자 드롭기록 " + a[0] + " " + q.words(false)).trim() + " " + (q.page() + 1);
            later(() -> store.of(who, since, offset, PER_PAGE).thenAccept(rows -> sync(() -> show(s, head, rows, next))));
        });
    }

    /** The lines just queued are written first (next tick), then read. */
    private void later(Runnable r) {
        Bukkit.getScheduler().runTaskLater(eco, r, 2);
    }

    private void trail(CommandSender s, String[] a) {
        UUID entity;
        try {
            entity = UUID.fromString(a.length > 1 ? a[1] : "");
        } catch (IllegalArgumentException e) {
            s.sendMessage(Lang.msg("drop-log.usage"));
            return;
        }
        flush();
        later(() -> store.trail(entity).thenAccept(rows -> sync(() -> {
            s.sendMessage(Lang.msg("drop-log.head-trail"));
            if (rows.isEmpty()) s.sendMessage(Lang.msg("drop-log.empty"));
            for (Row r : rows) s.sendMessage(line(r, false));
            // still on the ground?
            if (Bukkit.getEntity(entity) instanceof Item it && it.isValid()) {
                Location l = it.getLocation();
                s.sendMessage(Lang.mm("drop-log.still-there", "amount", it.getItemStack().getAmount(), "tp", tp(l.getWorld(), l.getBlockX(), l.getBlockY(), l.getBlockZ()),
                        "x", l.getBlockX(), "y", l.getBlockY(), "z", l.getBlockZ()));
            }
        })));
    }

    private void show(CommandSender s, String head, List<Row> rows, String next) {
        s.sendMessage(chat(head));
        if (rows.isEmpty()) {
            s.sendMessage(Lang.msg("drop-log.empty"));
            return;
        }
        for (Row r : rows) s.sendMessage(line(r, true));
        if (rows.size() == PER_PAGE) s.sendMessage(Lang.mm("drop-log.more", "command", next));
    }

    private static net.kyori.adventure.text.Component chat(String mm) {
        return dev.stsv.core.util.Text.mm(Lang.prefix() + mm);
    }

    private static String tp(World w, int x, int y, int z) {
        String dim = w == null ? "minecraft:overworld" : w.getKey().asString();
        return "/execute in " + dim + " run tp @s " + x + ".5 " + y + " " + z + ".5";
    }

    /** One line: time, what happened, the place (click: go there), and for a drop the [추적] button. */
    private net.kyori.adventure.text.Component line(Row r, boolean button) {
        // names as they are now (nickname and colour); the stored account names are for the database
        String actor = r.actor() == null ? "?" : Players.name(r.actor());
        String owner = Players.name(r.owner());
        boolean own = r.actor() != null && r.actor().equals(r.owner());
        String key = switch (r.kind()) {
            case DROP -> "drop";
            case DEATH -> "death";
            case PICKUP -> own ? "pickup-own" : "pickup";
            case HOPPER -> "hopper";
            case MOB -> "mob";
            case LOST -> "lost";
        };
        String note = r.note() == null ? "" : r.kind() == Kind.LOST ? Lang.raw("drop-log.why." + r.note()) : mobName(r.note());
        String what = Lang.raw("drop-log.kind." + key, "actor", actor, "owner", owner, "item", r.name(), "amount", r.amount(), "note", note);
        World w = Bukkit.getWorld(r.world());
        String place = (w == null ? r.world() + " " : "") + r.x() + " " + r.y() + " " + r.z();
        String trail = button && r.entity() != null && (r.kind() == Kind.DROP || r.kind() == Kind.DEATH)
                ? Lang.raw("drop-log.trail-button", "id", r.entity()) : "";
        return Lang.mm("drop-log.line", "when", when(r.at()), "what", what, "place", place, "tp", tp(w, r.x(), r.y(), r.z()), "trail", trail);
    }

    private static String mobName(String type) {
        return "<lang:entity.minecraft." + type.replaceAll("[^a-z0-9_]", "") + ">";
    }
}
