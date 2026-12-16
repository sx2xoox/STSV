package dev.stsv.economy.mythic;

import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.furniture.Furniture;
import dev.stsv.core.furniture.FurnitureBehavior;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * 신화 강화 (mythic.yml): the 강화대 (furniture economy:enhance_bench) where a 신화의 주괴 (once 신화의 원석) is put up and struck with the 망치, one step
 * at a time from +0 to +25; the 메아리 결계석 guards the next try against a drop.
 *
 * <p>State lives on the bench's display (PDC): the stone that is up (its bytes), who put it up, a 결계 or not. The stone keeps its own
 * step and 기운 (PDC on the item, {@link #LEVEL}, {@link #GAUGE}). A try is decided and saved when the hammer is swung, the swing
 * (about one to two seconds) only shows it: a bench that goes away mid-swing, or a restart, loses nothing.</p>
 *
 * <p>What is seen (only while a player is near, never saved): the stone floating and turning over the anvil, the 결계 dome round it,
 * the info text above (step, chance, 기운, drop, price) and, on a try, the big hammer swinging down with sparks, a shockwave and the
 * result popping up.</p>
 */
public final class MythicModule extends EcoModule {

    public static final String BENCH = "economy:enhance_bench", HAMMER = "economy:mythic_hammer", STONE = "economy:mythic_stone",
            WARD = "economy:echo_ward";
    /** on a stone: its step, its 기운 (%) */
    public static final NamespacedKey LEVEL = new NamespacedKey("economy", "mythic_level"), GAUGE = new NamespacedKey("economy", "mythic_gauge");
    /** on a bench: the stone that is up, who put it up, a 결계 */
    static final NamespacedKey HELD = new NamespacedKey("economy", "mythic_held"), OWNER = new NamespacedKey("economy", "mythic_owner"),
            WARDED = new NamespacedKey("economy", "mythic_ward");
    /** marks the shown entities (not saved; a crash's leftovers are removed when their chunk loads) */
    static final NamespacedKey SHOWN = new NamespacedKey("economy", "mythic_shown");
    static final String TRY = "mythic_try";
    /** a player this near sees the stone, the dome and the text */
    static final double SHOW = 24;
    /** model points on the bench (16 = a block): the stone's centre over the anvil's ring, the text, the hammer's pivot */
    static final Vector3f STONE_AT = new Vector3f(16, 24, 8), TEXT_AT = new Vector3f(16, 33, 8), DOME_AT = new Vector3f(16, 25.25f, 8);
    static final float STONE_SCALE = 0.5f;
    /** the stone's top (model y), where the hammer's face lands */
    static final float STONE_TOP = 28;

    private MythicSpec spec = MythicSpec.NONE;
    private final MythicShop shop;
    private final Map<UUID, Bench> benches = new HashMap<>();
    private final Random rnd = new Random();
    private long ticks;

    /** A bench in a loaded chunk, and what is shown over it. */
    final class Bench {
        final UUID id;
        ItemDisplay stone, dome, hammer;
        TextDisplay text;
        String shownText = "";
        boolean busy;
        int turn;

        Bench(UUID id) {
            this.id = id;
        }

        Furniture furniture() {
            return Bukkit.getEntity(id) instanceof ItemDisplay d ? core.furniture().fromDisplay(d).orElse(null) : null;
        }
    }

    public MythicModule(EcoPlugin eco) {
        super(eco);
        shop = new MythicShop(eco, this);
    }

    @Override
    public String id() {
        return "economy-mythic";
    }

    public MythicSpec spec() {
        return spec;
    }

    /** /신화: the 신화 상점. */
    public void openShop(org.bukkit.entity.Player p) {
        shop.open(p);
    }

    @Override
    protected void start() {
        List<String> problems = new ArrayList<>();
        spec = MythicSpec.parse(eco.data("mythic.yml"), problems);
        shop.load(eco.data("mythic.yml"), problems);
        problems.forEach(p -> eco.getLogger().warning("[mythic.yml] " + p));
        core.furniture().registerBehavior(BENCH, new BenchBehavior());
        every(10, this::tick);
        admin();
        // benches already loaded (a reload)
        Bukkit.getScheduler().runTaskLater(eco, () -> {
            for (World w : Bukkit.getWorlds()) for (ItemDisplay d : w.getEntitiesByClass(ItemDisplay.class)) seen(d);
        }, 20L);
    }

    @Override
    protected void stop() {
        for (Bench b : benches.values()) hide(b);
        benches.clear();
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 신화 주괴 <플레이어> <단계> [기운]: a stone at a step (tests, making good a loss)
    // ------------------------------------------------------------------------------------------

    private void admin() {
        dev.stsv.core.command.AdminRegistry.Completer complete = (s, a) -> a.length == 1 ? List.of("주괴")
                : a.length == 2 ? Players.complete(s, a[1]) : a.length == 3 ? List.of("0", "10", "15", "20", "24") : List.of();
        dev.stsv.core.STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "신화", "주괴 <플레이어> <단계> [기운%]",
                "신화의 주괴를 그 단계 · 기운으로 주기 (우편)", this::command, complete);
    }

    private void command(org.bukkit.command.CommandSender s, String[] a) {
        if (a.length < 3 || !(a[0].equals("주괴") || a[0].equals("원석"))) {   // 원석: 예전 이름
            s.sendMessage(Text.msg("<red>/관리자 신화 주괴 <플레이어> <단계> [기운%]"));
            return;
        }
        int level, gauge;
        try {
            level = Math.clamp(Integer.parseInt(a[2]), 0, spec.max());
            gauge = a.length > 3 ? Math.clamp(Integer.parseInt(a[3]) / 10 * 10, 0, 100) : 0;
        } catch (NumberFormatException e) {
            s.sendMessage(Text.msg("<red>단계 · 기운은 숫자"));
            return;
        }
        Players.find(a[1], found -> {
            if (found.isEmpty()) {
                s.sendMessage(Text.msg("<red>그런 플레이어가 없어요: " + a[1]));
                return;
            }
            Items.create(STONE, 1).ifPresent(base -> {
                eco.mail().deliver(found.get(), stone(base, level, gauge), "admin_mythic");
                s.sendMessage(Text.msg("<gold>" + Players.name(found.get()) + "</gold><gray> 님에게 신화의 주괴 +" + level + " (기운 " + gauge + "%)"));
            });
        });
    }

    // ------------------------------------------------------------------------------------------
    // The stone item: step, 기운, name, lore, look
    // ------------------------------------------------------------------------------------------

    public static int level(ItemStack stone) {
        if (stone == null || !stone.hasItemMeta()) return 0;
        return stone.getItemMeta().getPersistentDataContainer().getOrDefault(LEVEL, PersistentDataType.INTEGER, 0);
    }

    public static int gauge(ItemStack stone) {
        if (stone == null || !stone.hasItemMeta()) return 0;
        return stone.getItemMeta().getPersistentDataContainer().getOrDefault(GAUGE, PersistentDataType.INTEGER, 0);
    }

    public static boolean isStone(ItemStack item) {
        return item != null && !item.isEmpty() && STONE.equals(Items.key(item));
    }

    /** The stone with this step and 기운: its name (+N in the step's colour), the 기운 bar in its lore, the step's model. */
    public ItemStack stone(ItemStack base, int level, int gauge) {
        ItemStack it = base.clone();
        MythicSpec.Look look = spec.look(level);
        it.editMeta(meta -> {
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(LEVEL, PersistentDataType.INTEGER, level);
            pdc.set(GAUGE, PersistentDataType.INTEGER, gauge);
            meta.itemName(Lang.item("mythic.stone-name", "color", look.color(), "level", level));
            List<Component> lore = new ArrayList<>();
            if (!spec.top(level)) lore.add(Lang.item("mythic.stone-gauge", "bar", bar(gauge), "gauge", gauge));
            lore.addAll(Lang.items(spec.top(level) ? "mythic.stone-lore-top" : "mythic.stone-lore"));
            meta.lore(lore);
            meta.setItemModel(new NamespacedKey("economy", "mythic/ingot_" + look.model()));
        });
        return it;
    }

    /** 기운 bar: ten cells. */
    static String bar(int gauge) {
        int full = Math.clamp(gauge / 10, 0, 10);
        return "<yellow>" + "▰".repeat(full) + "</yellow><dark_gray>" + "▱".repeat(10 - full) + "</dark_gray>";
    }

    // ------------------------------------------------------------------------------------------
    // The bench: what is on it
    // ------------------------------------------------------------------------------------------

    private static ItemStack held(Furniture f) {
        byte[] b = f.data().get(HELD, PersistentDataType.BYTE_ARRAY);
        return b == null ? null : Items.fromBytes(b);
    }

    private static UUID owner(Furniture f) {
        String s = f.data().get(OWNER, PersistentDataType.STRING);
        return s == null ? null : UUID.fromString(s);
    }

    private static boolean warded(Furniture f) {
        return f.data().getOrDefault(WARDED, PersistentDataType.BYTE, (byte) 0) == 1;
    }

    private static void put(Furniture f, ItemStack stone, UUID owner) {
        f.data().set(HELD, PersistentDataType.BYTE_ARRAY, Items.bytes(stone));
        f.data().set(OWNER, PersistentDataType.STRING, owner.toString());
    }

    private static void clear(Furniture f) {
        f.data().remove(HELD);
        f.data().remove(OWNER);
        f.data().remove(WARDED);
    }

    private final class BenchBehavior implements FurnitureBehavior {
        @Override
        public void onPlace(Player player, Furniture f) {
            track(f.display().getUniqueId());
        }

        @Override
        public void onInteract(Player player, Furniture f) {
            rightClick(player, f);
        }

        @Override
        public boolean onHit(Player player, Furniture f) {
            if (!HAMMER.equals(Items.key(player.getInventory().getItemInMainHand()))) return false;
            strike(player, f);
            return true;
        }

        @Override
        public void onBreak(Player player, Furniture f) {
            Bench b = benches.remove(f.display().getUniqueId());
            if (b != null) hide(b);
            ItemStack stone = held(f);
            UUID owner = owner(f);
            if (stone == null || owner == null) return;
            eco.mail().deliver(owner, stone, "mythic_bench");
            if (warded(f)) Items.create(WARD, 1).ifPresent(w -> eco.mail().deliver(owner, w, "mythic_bench"));
            clear(f);
        }
    }

    private void rightClick(Player p, Furniture f) {
        Bench b = track(f.display().getUniqueId());
        if (b.busy) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        String key = hand.isEmpty() ? "" : Items.key(hand);
        ItemStack held = held(f);
        if (held == null) {
            if (!STONE.equals(key)) return;
            ItemStack one = stone(hand.asOne(), level(hand), gauge(hand));
            hand.subtract(1);
            put(f, one, p.getUniqueId());
            Location at = point(f, STONE_AT);
            at.getWorld().playSound(at, Sound.BLOCK_AMETHYST_BLOCK_PLACE, SoundCategory.BLOCKS, 1f, 0.8f);
            at.getWorld().playSound(at, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.BLOCKS, 0.4f, 1.6f);
            at.getWorld().spawnParticle(Particle.END_ROD, at, 12, 0.15, 0.2, 0.15, 0.03);
            refresh(b, f);
            return;
        }
        UUID owner = owner(f);
        if (owner != null && !owner.equals(p.getUniqueId()) && !p.hasPermission("stsv.economy.admin")) {
            HudModule.flash(p, Lang.mm("mythic.not-yours", "owner", Players.name(owner)));
            return;
        }
        if (HAMMER.equals(key)) return;
        if (WARD.equals(key)) {
            if (warded(f)) {
                HudModule.flash(p, Lang.mm("mythic.ward-already"));
                return;
            }
            if (spec.top(level(held))) return;
            hand.subtract(1);
            f.data().set(WARDED, PersistentDataType.BYTE, (byte) 1);
            Location at = point(f, STONE_AT);
            at.getWorld().playSound(at, Sound.BLOCK_SCULK_SHRIEKER_SHRIEK, SoundCategory.BLOCKS, 0.25f, 1.8f);
            at.getWorld().playSound(at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS, 1f, 0.7f);
            at.getWorld().spawnParticle(Particle.SCULK_CHARGE_POP, at, 20, 0.35, 0.3, 0.35, 0.02);
            HudModule.flash(p, Lang.mm("mythic.ward-on"));
            refresh(b, f);
            return;
        }
        if (STONE.equals(key)) {
            HudModule.flash(p, Lang.mm("mythic.one-stone"));
            return;
        }
        // anything else (or nothing) in the hand: take the stone back, and the 결계석 if one is set
        List<ItemStack> back = new ArrayList<>(List.of(held));
        if (warded(f)) Items.create(WARD, 1).ifPresent(back::add);
        clear(f);
        for (ItemStack it : back) for (ItemStack left : Items.give(p, it)) p.getWorld().dropItemNaturally(p.getLocation(), left);
        Location at = point(f, STONE_AT);
        at.getWorld().playSound(at, Sound.BLOCK_AMETHYST_BLOCK_BREAK, SoundCategory.BLOCKS, 0.8f, 1.2f);
        hide(b);
    }

    // ------------------------------------------------------------------------------------------
    // A try
    // ------------------------------------------------------------------------------------------

    private void strike(Player p, Furniture f) {
        Bench b = track(f.display().getUniqueId());
        if (b.busy) return;
        ItemStack held = held(f);
        Location at = point(f, STONE_AT);
        if (held == null) {
            at.getWorld().playSound(at, Sound.BLOCK_ANVIL_LAND, SoundCategory.BLOCKS, 0.25f, 1.6f);
            return;
        }
        UUID owner = owner(f);
        if (owner != null && !owner.equals(p.getUniqueId())) {
            HudModule.flash(p, Lang.mm("mythic.not-yours", "owner", Players.name(owner)));
            return;
        }
        int level = level(held), gauge = gauge(held);
        if (spec.top(level)) {
            HudModule.flash(p, Lang.mm("mythic.top"));
            return;
        }
        long cost = spec.cost(level);
        if (!core.economy().withdraw(p.getUniqueId(), cost, TRY)) {
            HudModule.flash(p, Lang.mm("mythic.no-money", "cost", EconomyModule.format(cost)));
            return;
        }
        if (core.profiles() != null) {
            core.profiles().add(p.getUniqueId(), "mythic_tries", 1);
            core.profiles().add(p.getUniqueId(), "mythic_gold", cost);
        }
        boolean guarded = warded(f);
        MythicSpec.Outcome o = spec.roll(level, gauge, guarded, rnd::nextDouble);
        // decided and saved now: the swing only shows it
        put(f, stone(held, o.level(), o.gauge()), owner == null ? p.getUniqueId() : owner);
        f.data().remove(WARDED);
        if (o.result() == MythicSpec.Result.SUCCESS && o.level() >= spec.broadcastFrom() && core.profiles() != null) {
            core.profiles().add(p.getUniqueId(), "mythic_best_" + o.level(), 1);
        }
        b.busy = true;
        show(b, f);
        new Strike(b, p, level, o, guarded).runTaskTimer(eco, 1L, 1L);
    }

    /** The swing of one try, tick by tick (the outcome is already saved). */
    private final class Strike extends BukkitRunnable {
        final Bench b;
        final Player p;
        final int from;
        final MythicSpec.Outcome o;
        final boolean guarded;
        final int wind, pause, slam = 3, hit;
        int t;

        Strike(Bench b, Player p, int from, MythicSpec.Outcome o, boolean guarded) {
            this.b = b;
            this.p = p;
            this.from = from;
            this.o = o;
            this.guarded = guarded;
            int total = spec.strikeTicks(from);
            wind = Math.min(10, total / 2);
            pause = Math.max(0, total - wind - slam);
            hit = 1 + wind + pause + slam;
        }

        @Override
        public void run() {
            Furniture f = b.furniture();
            if (f == null || benches.get(b.id) != b) {
                end();
                return;
            }
            Location pivot = pivot(f);
            Vector3f back = back(f);
            Location stoneAt = point(f, STONE_AT);
            World w = stoneAt.getWorld();
            if (t == 0) {
                b.hammer = w.spawn(pivot, ItemDisplay.class, d -> {
                    d.setPersistent(false);
                    d.getPersistentDataContainer().set(SHOWN, PersistentDataType.BYTE, (byte) 1);
                    Items.create(HAMMER, 1).ifPresent(d::setItemStack);
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    d.setBrightness(new Display.Brightness(15, 15));
                    d.setTransformation(transform(Swing.pose(Swing.dir(back, -15), back)));
                    if (o.boosted()) {
                        d.setGlowing(true);
                        d.setGlowColorOverride(Color.fromRGB(0xFFC247));
                    }
                });
                w.playSound(stoneAt, Sound.ITEM_TRIDENT_RETURN, SoundCategory.PLAYERS, 0.8f, 0.7f);
                if (o.boosted()) w.playSound(stoneAt, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 0.35f, 1.6f);
            } else if (t == 1) {
                move(b.hammer, Swing.pose(Swing.dir(back, 35), back), wind);
                w.playSound(stoneAt, Sound.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.6f, 0.6f);
            } else if (t > 1 + wind && t < hit - slam) {
                // the wait before the blow: the stone trembles, and from +15 a heartbeat
                if ((t - wind) % 3 == 0 && b.stone != null) {
                    float j = 0.012f + 0.004f * Math.min(10, (t - wind) / 3);
                    b.stone.setInterpolationDelay(0);
                    b.stone.setInterpolationDuration(2);
                    b.stone.setTransformation(stoneTransform(b.turn, rnd.nextFloat() * 2 * j - j, rnd.nextFloat() * 2 * j - j));
                    w.spawnParticle(Particle.ENCHANT, stoneAt, 6, 0.25, 0.25, 0.25, 0.6);
                }
                if (from >= 15 && (t - wind) % 8 == 0) {
                    w.playSound(stoneAt, Sound.BLOCK_NOTE_BLOCK_BASEDRUM, SoundCategory.PLAYERS, 0.9f, 0.5f + 0.06f * ((t - wind) / 8f));
                }
            } else if (t == hit - slam) {
                move(b.hammer, Swing.pose(Swing.dir(back, -90), back), slam);
                w.playSound(stoneAt, Sound.ENTITY_PLAYER_ATTACK_STRONG, SoundCategory.PLAYERS, 0.8f, 0.6f);
            } else if (t == hit) {
                impact(f, stoneAt);
            } else if (t == hit + 2) {
                result(f, stoneAt);
            } else if (t == hit + 5) {
                move(b.hammer, Swing.pose(Swing.dir(back, -62), back), 5);
            } else if (t >= hit + 14) {
                end();
                return;
            }
            t++;
        }

        private void end() {
            cancel();
            if (b.hammer != null) b.hammer.remove();
            b.hammer = null;
            b.busy = false;
            Furniture f = b.furniture();
            if (f != null && benches.get(b.id) == b) refresh(b, f);
            else clean(b);   // the bench went (broken, unloaded) mid-swing
        }

        /** 쾅: the anvil sound, sparks, stone dust and a ring of shock over the anvil. */
        private void impact(Furniture f, Location stoneAt) {
            World w = stoneAt.getWorld();
            boolean big = o.result() == MythicSpec.Result.SUCCESS && spec.milestone(o.level());
            int n = big ? 2 : 1;
            w.playSound(stoneAt, Sound.BLOCK_ANVIL_LAND, SoundCategory.PLAYERS, 1f, 0.75f);
            w.playSound(stoneAt, Sound.BLOCK_ANVIL_USE, SoundCategory.PLAYERS, 0.7f, 0.6f);
            w.playSound(stoneAt, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 0.25f, 1.8f);
            w.spawnParticle(Particle.CRIT, stoneAt, 30 * n, 0.2, 0.15, 0.2, 0.6);
            w.spawnParticle(Particle.ELECTRIC_SPARK, stoneAt, 18 * n, 0.25, 0.2, 0.25, 0.35);
            w.spawnParticle(Particle.LAVA, stoneAt, 4 * n, 0.15, 0.1, 0.15, 0);
            w.spawnParticle(Particle.BLOCK, stoneAt, 16, 0.2, 0.1, 0.2, 0.1, Material.DEEPSLATE.createBlockData());
            Location ring = point(f, new Vector3f(STONE_AT.x, 17.5f, STONE_AT.z));
            for (int k = 0; k < 24; k++) {
                double a = Math.PI * 2 * k / 24;
                w.spawnParticle(Particle.CLOUD, ring.clone().add(Math.cos(a) * 0.35, 0, Math.sin(a) * 0.35), 0, Math.cos(a), 0, Math.sin(a), 0.18);
            }
            if (b.stone != null) {
                b.stone.setInterpolationDelay(0);
                b.stone.setInterpolationDuration(2);
                b.stone.setTransformation(stoneTransform(b.turn, 0, -0.04f, 0.42f));
            }
        }

        /** What the try came to: the stone's new look, the sounds and particles, a popup over it, the action bar, news. */
        private void result(Furniture f, Location stoneAt) {
            World w = stoneAt.getWorld();
            ItemStack held = held(f);
            if (b.stone != null && held != null) b.stone.setItemStack(held);
            if (guarded && b.dome != null) {
                b.dome.remove();
                b.dome = null;
                if (o.result() != MythicSpec.Result.GUARDED) {
                    w.playSound(stoneAt, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.PLAYERS, 0.8f, 1.4f);
                    w.spawnParticle(Particle.END_ROD, stoneAt, 10, 0.4, 0.3, 0.4, 0.02);
                }
            }
            String popup;
            switch (o.result()) {
                case SUCCESS -> {
                    boolean big = spec.milestone(o.level());
                    int n = big ? 2 : 1;
                    w.playSound(stoneAt, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 1f, 1.1f);
                    w.playSound(stoneAt, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1f, 1.4f);
                    w.playSound(stoneAt, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, SoundCategory.PLAYERS, 0.8f, 1f);
                    w.spawnParticle(Particle.FIREWORK, stoneAt, 40 * n, 0.2, 0.2, 0.2, 0.18);
                    w.spawnParticle(Particle.END_ROD, stoneAt, 14 * n, 0.15, 0.25, 0.15, 0.12);
                    w.spawnParticle(Particle.TOTEM_OF_UNDYING, stoneAt, 25 * n, 0.3, 0.4, 0.3, 0.35);
                    if (big) w.playSound(stoneAt, Sound.BLOCK_BELL_USE, SoundCategory.PLAYERS, 1.2f, 1.2f);
                    if (b.stone != null) {
                        b.turn += 2;
                        b.stone.setInterpolationDelay(0);
                        b.stone.setInterpolationDuration(10);
                        b.stone.setTransformation(stoneTransform(b.turn, 0, 0.08f, STONE_SCALE * 1.25f));
                    }
                    popup = Lang.raw("mythic.popup-success", "level", o.level());
                    p.sendActionBar(Lang.mm("mythic.bar-success", "level", o.level()));
                    if (o.level() >= spec.broadcastFrom()) {
                        Bukkit.broadcast(Lang.msg(spec.top(o.level()) ? "mythic.news-top" : "mythic.news", "player", p.getName(), "level", o.level()));
                    }
                    if (spec.top(o.level())) top(f, stoneAt);
                }
                case FAIL -> {
                    w.playSound(stoneAt, Sound.BLOCK_FIRE_EXTINGUISH, SoundCategory.PLAYERS, 0.6f, 1.3f);
                    w.spawnParticle(Particle.LARGE_SMOKE, stoneAt, 10, 0.2, 0.15, 0.2, 0.02);
                    popup = Lang.raw("mythic.popup-fail");
                    p.sendActionBar(Lang.mm("mythic.bar-fail", "level", o.level()));
                }
                case DROP -> {
                    w.playSound(stoneAt, Sound.ENTITY_ITEM_BREAK, SoundCategory.PLAYERS, 1f, 0.6f);
                    w.playSound(stoneAt, Sound.BLOCK_DEEPSLATE_BREAK, SoundCategory.PLAYERS, 1f, 0.7f);
                    w.spawnParticle(Particle.DUST, stoneAt, 24, 0.25, 0.2, 0.25, 0, new Particle.DustOptions(Color.fromRGB(0xE03A3A), 1.2f));
                    w.spawnParticle(Particle.LARGE_SMOKE, stoneAt, 8, 0.2, 0.15, 0.2, 0.02);
                    popup = Lang.raw("mythic.popup-drop");
                    p.sendActionBar(Lang.mm("mythic.bar-drop", "level", o.level()));
                }
                default -> {   // GUARDED: the dome takes the blow and shatters
                    w.playSound(stoneAt, Sound.BLOCK_GLASS_BREAK, SoundCategory.PLAYERS, 1f, 1.2f);
                    w.playSound(stoneAt, Sound.BLOCK_SCULK_SHRIEKER_BREAK, SoundCategory.PLAYERS, 0.8f, 1.4f);
                    w.spawnParticle(Particle.BLOCK, stoneAt, 40, 0.45, 0.35, 0.45, 0.2, Material.LIGHT_BLUE_STAINED_GLASS.createBlockData());
                    w.spawnParticle(Particle.END_ROD, stoneAt, 16, 0.4, 0.3, 0.4, 0.06);
                    popup = Lang.raw("mythic.popup-guarded");
                    p.sendActionBar(Lang.mm("mythic.bar-guarded", "level", o.level()));
                }
            }
            popup(stoneAt.clone().add(0, 0.35, 0), popup);
        }

        /** +25: lightning (no fire, no harm), a beam of light and a title. */
        private void top(Furniture f, Location stoneAt) {
            World w = stoneAt.getWorld();
            w.strikeLightningEffect(f.display().getLocation());
            new BukkitRunnable() {
                int k;

                @Override
                public void run() {
                    if (k++ > 40) {
                        cancel();
                        return;
                    }
                    for (int y = 0; y < 12; y++) w.spawnParticle(Particle.END_ROD, stoneAt.clone().add(0, y * 0.7, 0), 1, 0.05, 0.1, 0.05, 0);
                }
            }.runTaskTimer(eco, 0L, 2L);
            p.showTitle(Title.title(Lang.mm("mythic.top-title"), Lang.mm("mythic.top-sub"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(3000), Duration.ofMillis(800))));
        }
    }

    /** A word that pops up over the stone, rises and goes. */
    private void popup(Location at, String mm) {
        TextDisplay t = at.getWorld().spawn(at, TextDisplay.class, d -> {
            d.setPersistent(false);
            d.getPersistentDataContainer().set(SHOWN, PersistentDataType.BYTE, (byte) 1);
            d.setBillboard(Display.Billboard.CENTER);
            d.text(Text.mm(mm));
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(1.2f), new Quaternionf()));
        });
        Bukkit.getScheduler().runTaskLater(eco, () -> {
            if (!t.isValid()) return;
            t.setInterpolationDelay(0);
            t.setInterpolationDuration(22);
            t.setTransformation(new Transformation(new Vector3f(0, 0.7f, 0), new Quaternionf(), new Vector3f(1.0f), new Quaternionf()));
        }, 2L);
        Bukkit.getScheduler().runTaskLater(eco, t::remove, 26L);
    }

    // ------------------------------------------------------------------------------------------
    // What is shown over a bench: only near players, rebuilt when it comes back
    // ------------------------------------------------------------------------------------------

    private Bench track(UUID id) {
        return benches.computeIfAbsent(id, Bench::new);
    }

    /** A display that came into the world: a bench is tracked, a leftover shown thing (a crash) is removed. */
    private void seen(Entity e) {
        if (!(e instanceof ItemDisplay || e instanceof TextDisplay)) return;
        if (e.getPersistentDataContainer().has(SHOWN, PersistentDataType.BYTE)) {
            e.remove();
            return;
        }
        if (e instanceof ItemDisplay d) {
            core.furniture().fromDisplay(d).filter(f -> BENCH.equals(f.item().key().asString())).ifPresent(f -> track(d.getUniqueId()));
        }
    }

    @EventHandler
    public void onLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) seen(en);
    }

    @EventHandler
    public void onUnload(EntitiesUnloadEvent e) {
        for (Entity en : e.getEntities()) {
            Bench b = benches.remove(en.getUniqueId());
            if (b != null) hide(b);
        }
    }

    private void tick() {
        ticks += 10;
        for (Bench b : new ArrayList<>(benches.values())) {
            Furniture f = b.furniture();
            if (f == null) {
                hide(b);
                benches.remove(b.id);
                continue;
            }
            if (near(f.display().getLocation())) {
                show(b, f);
                if (!b.busy && b.stone != null && ticks % 20 == 0) {
                    b.turn++;
                    b.stone.setInterpolationDelay(0);
                    b.stone.setInterpolationDuration(20);
                    b.stone.setTransformation(stoneTransform(b.turn, 0, (b.turn % 2 == 0 ? 1 : -1) * 0.025f));
                }
            } else if (!b.busy) {
                hide(b);
            }
        }
    }

    private boolean near(Location at) {
        for (Player p : at.getWorld().getPlayers()) if (p.getLocation().distanceSquared(at) <= SHOW * SHOW) return true;
        return false;
    }

    /** Builds what is missing over a bench and brings its text up to date. */
    private void refresh(Bench b, Furniture f) {
        ItemStack held = held(f);
        if (!b.busy && b.stone != null && b.stone.isValid() && held != null) b.stone.setItemStack(held);
        if (b.dome != null && !warded(f)) {
            b.dome.remove();
            b.dome = null;
        }
        show(b, f);
    }

    private void show(Bench b, Furniture f) {
        ItemStack held = held(f);
        if (held == null) {
            hide(b);
            return;
        }
        if (b.stone == null || !b.stone.isValid()) {
            b.stone = f.display().getWorld().spawn(point(f, STONE_AT), ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.getPersistentDataContainer().set(SHOWN, PersistentDataType.BYTE, (byte) 1);
                d.setItemStack(held);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setTransformation(stoneTransform(b.turn, 0, 0));
            });
        }
        if (warded(f) && (b.dome == null || !b.dome.isValid())) {
            b.dome = f.display().getWorld().spawn(point(f, DOME_AT), ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.getPersistentDataContainer().set(SHOWN, PersistentDataType.BYTE, (byte) 1);
                ItemStack it = new ItemStack(Material.PAPER);
                it.editMeta(m -> m.setItemModel(new NamespacedKey("economy", "model/ward_dome")));
                d.setItemStack(it);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(1f), new Quaternionf()));
            });
        }
        if (b.busy && b.text != null && b.text.isValid()) return;   // the swing shows the try first: the text waits
        String text = text(f, held);
        if (b.text == null || !b.text.isValid()) {
            b.text = f.display().getWorld().spawn(point(f, TEXT_AT), TextDisplay.class, t -> {
                t.setPersistent(false);
                t.getPersistentDataContainer().set(SHOWN, PersistentDataType.BYTE, (byte) 1);
                t.setBillboard(Display.Billboard.CENTER);
                t.setLineWidth(400);
                t.setShadowed(true);
                t.setBrightness(new Display.Brightness(15, 15));
                t.setBackgroundColor(Color.fromARGB(110, 0, 0, 0));
                t.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.6f), new Quaternionf()));
            });
            b.shownText = "";
        }
        if (!text.equals(b.shownText)) {
            b.text.text(Text.mm(text));
            b.shownText = text;
        }
    }

    private void hide(Bench b) {
        if (!b.busy) clean(b);
    }

    /** Removes everything shown over a bench, mid-swing too. */
    private void clean(Bench b) {
        if (b.stone != null) b.stone.remove();
        if (b.dome != null) b.dome.remove();
        if (b.text != null) b.text.remove();
        if (b.hammer != null) b.hammer.remove();
        b.stone = b.dome = b.hammer = null;
        b.text = null;
        b.shownText = "";
    }

    /** The text over a bench with a stone on it (machine-label style). */
    String text(Furniture f, ItemStack held) {
        int level = level(held), gauge = gauge(held);
        MythicSpec.Look look = spec.look(level);
        if (spec.top(level)) return Lang.raw("mythic.label-top", "color", look.color(), "level", level);
        StringBuilder s = new StringBuilder(Lang.raw("mythic.label-head", "color", look.color(), "level", level, "next", level + 1));
        s.append('\n');
        if (spec.full(gauge)) s.append(Lang.raw("mythic.label-chance-full", "chance", pct(spec.boosted(level)), "bar", bar(gauge)));
        else s.append(Lang.raw("mythic.label-chance", "chance", pct(spec.chance(level)), "bar", bar(gauge), "gauge", gauge));
        double drop = spec.dropChance(level);
        if (drop > 0) {
            s.append('\n');
            if (warded(f)) s.append(Lang.raw("mythic.label-guarded"));
            else if (drop >= 100) s.append(Lang.raw("mythic.label-drop-sure"));
            else s.append(Lang.raw("mythic.label-drop", "pct", pct(drop)));
        }
        s.append('\n').append(Lang.raw("mythic.label-cost", "cost", EconomyModule.format(spec.cost(level))));
        return s.toString();
    }

    static String pct(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.1f", v);
    }

    // ------------------------------------------------------------------------------------------
    // Geometry
    // ------------------------------------------------------------------------------------------

    private Location point(Furniture f, Vector3f model) {
        return core.furniture().modelPoint(f, model);
    }

    /** The bench's front-to-back axis in the world (model +z), flat. */
    private Vector3f back(Furniture f) {
        Location a = point(f, new Vector3f(16, 0, 0)), z = point(f, new Vector3f(16, 0, 16));
        return new Vector3f((float) (z.getX() - a.getX()), 0, (float) (z.getZ() - a.getZ())).normalize();
    }

    /**
     * The hammer's pivot: behind the stone, as high as the head's centre is when its face lands on the stone, so the handle lies
     * flat at the blow.
     */
    private Location pivot(Furniture f) {
        float y = STONE_TOP + Swing.headHalf() * 16;
        return point(f, new Vector3f(STONE_AT.x, y, STONE_AT.z + Swing.reach() * 16));
    }

    private static void move(ItemDisplay d, Swing.Pose pose, int ticks) {
        if (d == null || !d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(transform(pose));
    }

    private static Transformation transform(Swing.Pose p) {
        return new Transformation(p.translation(), p.rotation(), new Vector3f(p.scale()), new Quaternionf());
    }

    /** The stone turned by a quarter for each turn, moved aside by dx and lifted by bob (blocks), at its usual size. */
    private static Transformation stoneTransform(int turn, float dx, float bob) {
        return stoneTransform(turn, dx, bob, STONE_SCALE);
    }

    private static Transformation stoneTransform(int turn, float dx, float bob, float scale) {
        return new Transformation(new Vector3f(dx, bob, 0), new Quaternionf().rotationY((float) (Math.PI / 2 * turn)),
                new Vector3f(scale), new Quaternionf());
    }
}
