package dev.stsv.economy.job;

import dev.stsv.core.data.Db;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.furniture.Furniture;
import dev.stsv.core.furniture.FurnitureBehavior;
import dev.stsv.core.gui.menu.MenuHandler;
import dev.stsv.core.gui.menu.MenuView;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.mail.MailStore;
import dev.stsv.economy.shop.ShopCatalog;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import net.kyori.adventure.text.Component;
import dev.stsv.core.gui.menu.MenuSpec;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;

/**
 * Job machines (세공대, 가공대, 손질대, 대장간, 조리대, 증류기): multi-block furniture that turns inputs into
 * job goods over time. Anyone can use one; a person of the machine's job works it faster and gets XP and
 * the job's machine bonuses. Up to four lanes (재료 3칸 + 결과 1칸 each) work side by side, each for
 * whoever last filled it (the operator). The one who placed it upgrades it (job level + gold): more lanes,
 * more speed, new recipes and a new look; picked up, it keeps its tier. Wheels turn and it smokes, steams
 * or sparks only while something is being made. Machines keep working while nobody looks.
 */
public final class MachineModule extends EcoModule {

    static final int SIZE = 54, LANES = 5;
    static final int BOOK = 0, INFO = 4, UPGRADE = 8, COLLECT = 2, CLOSE = 6;   // lanes take rows 1..5 (4강: 5 lanes)
    public static final NamespacedKey TIER = new NamespacedKey("economy", "machine_tier");
    /** On a picked-up machine: upgraded at today's prices or already refunded (Behavior.onPlace pays an unmarked one once). */
    public static final NamespacedKey REFUNDED = new NamespacedKey("economy", "machine_refunded");
    public static final NamespacedKey MAKER = new NamespacedKey("economy", "maker");

    static int input(int lane, int i) {
        return 9 * (lane + 1) + 1 + i;
    }

    static int status(int lane) {
        return 9 * (lane + 1) + 5;
    }

    static int output(int lane) {
        return 9 * (lane + 1) + 7;
    }

    /** Lane of an input slot, or -1. */
    static int inputLane(int slot) {
        int row = slot / 9, col = slot % 9;
        return row >= 1 && row <= LANES && col >= 1 && col <= 3 ? row - 1 : -1;
    }

    static int outputLane(int slot) {
        int row = slot / 9;
        return row >= 1 && row <= LANES && slot % 9 == 7 ? row - 1 : -1;
    }

    static int statusLane(int slot) {
        int row = slot / 9;
        return row >= 1 && row <= LANES && slot % 9 == 5 ? row - 1 : -1;
    }

    /** "#tag" inputs: a machines.yml group (fish kinds) or a vanilla item tag */
    private final BiPredicate<String, String> TAGGED = this::tagged;
    private Map<String, MachineSpec.Group> groups = Map.of();

    private Map<String, MachineSpec> specs = Map.of();
    private MachineSpec.Settings settings = new MachineSpec.Settings(List.of(), List.of(), List.of(1), List.of(0.0), 0.2);
    /** machines.yml upgrade.repeat: each upgrade of the same kind and tier a player bought before adds this share of the cost */
    private double repeat;
    private Map<String, String> madeOn = Map.of();
    private final Map<UUID, Machine> machines = new ConcurrentHashMap<>();
    private Db db;
    private long ticks;

    public MachineModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "eco-machines";
    }

    @Override
    protected void start() {
        db = core.db();
        db.migrate("eco_machines", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS eco_machines (id CHAR(36) NOT NULL PRIMARY KEY, type VARCHAR(64) NOT NULL, tier INT NOT NULL, "
                        + "owner CHAR(36), contents " + MailStore.blob(db) + ", state VARCHAR(1024), world VARCHAR(64), x INT, y INT, z INT)",
                // the old one-block machines are gone with their items
                "DROP TABLE IF EXISTS eco_machine")));
        load();
        for (Object[] r : db.sync(c -> Db.query(c, "SELECT id, type, tier, owner, contents, state FROM eco_machines",
                rs -> new Object[]{rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getBytes(5), rs.getString(6)}))) {
            MachineSpec spec = specs.get((String) r[1]);
            if (spec == null) continue;
            Machine m = new Machine(UUID.fromString((String) r[0]), spec);
            m.tier = Math.clamp((Integer) r[2], 0, 4);
            m.owner = r[3] == null ? null : UUID.fromString((String) r[3]);
            if (r[4] != null) {
                ItemStack[] items = ItemStack.deserializeItemsFromBytes((byte[]) r[4]);
                for (int k = 0; k < LANES; k++) {
                    for (int i = 0; i < 3; i++) m.inv.setItem(input(k, i), at(items, k * 4 + i));
                    m.inv.setItem(output(k), at(items, k * 4 + 3));
                }
            }
            m.readState((String) r[5]);
            machines.put(m.id, m);
        }
        refundPresses();
        register();
        // labels left in loaded worlds by an earlier run of the plugin (they are never saved)
        for (World w : Bukkit.getWorlds())
            for (TextDisplay t : w.getEntitiesByClass(TextDisplay.class)) if (t.getPersistentDataContainer().has(LABEL)) t.remove();
        every(20L, this::tick);
        every(600L, this::saveDirty);
        eco.onReset(() -> {
            machines.values().forEach(m -> m.inv.clear());
            machines.clear();
            db.execute("DELETE FROM eco_machines");
        });
    }

    /** Once: machines upgraded at the global price before they had their own table (the press) get the difference back. */
    private void refundPresses() {
        if (eco.kv().getLong("machines.press-refund-1", 0) != 0) return;
        eco.kv().set("machines.press-refund-1", 1);          // first: a crash after paying must not pay twice
        for (Machine m : machines.values()) {
            if (m.owner == null || m.tier <= 0) continue;
            long back = MachineSpec.Settings.refund(settings, settings(m), m.tier);
            if (back <= 0) continue;
            core.economy().deposit(m.owner, back, "press_refund");
            eco.getLogger().info("press refund: " + back + " G to " + m.owner + " (machine " + m.id + ", " + m.tier + "강)");
        }
    }

    private static ItemStack at(ItemStack[] items, int i) {
        return i < items.length && items[i] != null && !items[i].isEmpty() ? items[i] : null;
    }

    private void register() {
        for (MachineSpec s : specs.values()) core.furniture().registerBehavior("economy:machine/" + s.id(), new Behavior(s));
    }

    @Override
    public void reload() {
        load();
        register();
    }

    @Override
    protected void stop() {
        removeLabels();
        for (Machine m : machines.values()) {
            m.dirty = true;
            for (var v : List.copyOf(m.inv.getViewers())) v.closeInventory();
        }
        saveDirty();
    }

    private void load() {
        List<String> problems = new ArrayList<>();
        var data = eco.data("machines.yml");
        specs = MachineSpec.parse(data, problems);
        groups = MachineSpec.groups(data, problems);
        for (MachineSpec.Group g : groups.values()) {
            for (String id : g.items()) {
                boolean known = id.startsWith("#") ? tag(id.substring(1)) != null : Items.create(id, 1).isPresent();
                if (!known) problems.add("groups." + g.id() + ": 없는 아이템 " + id);
            }
        }
        settings = MachineSpec.Settings.parse(data);
        repeat = Math.max(0, data.getDouble("upgrade.repeat", 0));
        Map<String, String> made = new HashMap<>();
        for (MachineSpec s : specs.values()) {
            if (!s.fixed() && !s.lanes().isEmpty() && s.lanes().size() != settings.lanes().size())
                problems.add(s.id() + ".lanes: 단계 수가 다름 (" + s.lanes().size() + " / " + settings.lanes().size() + ")");
            if (!s.fixed() && !s.upgradeCost().isEmpty() && s.upgradeCost().size() != settings.level().size())
                problems.add(s.id() + ".upgrade.cost: 강화 단계 수가 다름 (" + s.upgradeCost().size() + " / " + settings.level().size() + ")");
            if (Items.create(s.item(), 1).isEmpty()) problems.add(s.id() + ": 없는 아이템 " + s.item());
            if (s.job() != null && !eco.jobs().spec().jobs().containsKey(s.job())) problems.add(s.id() + ": 없는 직업 " + s.job());
            for (MachineSpec.Recipe r : s.recipes()) {
                if (Items.create(r.output(), 1).isEmpty()) problems.add(s.id() + ": 없는 결과물 " + r.output());
                for (String in : r.inputs().keySet()) {
                    boolean known = in.startsWith("#") ? groups.containsKey(in.substring(1)) || tag(in.substring(1)) != null : Items.create(in, 1).isPresent();
                    if (!known) problems.add(s.id() + ": 없는 재료 " + in);
                }
                made.putIfAbsent(r.output(), s.id());
            }
        }
        madeOn = made;
        problems.forEach(p -> eco.getLogger().warning("[machines.yml] " + p));
        for (Machine m : machines.values()) {
            MachineSpec s = specs.get(m.spec.id());
            if (s != null) m.spec = s;
        }
    }

    /** 길라잡이: a trial machine works this many times faster (the tutorial does not wait a minute for a ruby). */
    static final int TRIAL_SPEED = 15;

    /** 길라잡이: a machine a player placed in the tutorial (its things are trial things, it is taken away afterwards). */
    private boolean trial(Machine m) {
        return eco.guide() != null && eco.guide().trialMachine(m.id);
    }

    /** 길라잡이: the window of the machine on this furniture (its display's id), or null. */
    public org.bukkit.inventory.Inventory inventory(UUID machine) {
        Machine m = machines.get(machine);
        return m == null ? null : m.inv;
    }

    /** 길라잡이: the machine (its furniture display's id) whose window this is, or null. */
    public UUID machineOf(org.bukkit.inventory.Inventory inv) {
        return inv != null && inv.getHolder(false) instanceof Machine m ? m.id : null;
    }

    /** 길라잡이: the kind of the machine on this furniture (machines.yml id), or null. */
    public String typeOf(UUID machine) {
        Machine m = machines.get(machine);
        return m == null ? null : m.spec.id();
    }

    public Map<String, MachineSpec> specs() {
        return specs;
    }

    public MachineSpec.Settings settings() {
        return settings;
    }

    /** The upgrade table of this machine: the global one, with the machine's own costs if it has them (the press). */
    private MachineSpec.Settings settings(Machine m) {
        return settings.forMachine(m.spec);
    }

    /**
     * 관리자 성적: the machines each owner has set up, as "세공대 3강 ×2" (by kind, highest tier first). Main thread.
     */
    public Map<UUID, List<String>> ownedSummary() {
        Map<UUID, Map<String, int[]>> by = new java.util.HashMap<>();
        for (Machine m : machines.values()) {
            if (m.owner == null) continue;
            by.computeIfAbsent(m.owner, k -> new java.util.TreeMap<>()).computeIfAbsent(m.spec.name(), k -> new int[5])[Math.clamp(m.tier, 0, 4)]++;
        }
        Map<UUID, List<String>> out = new java.util.HashMap<>();
        by.forEach((owner, kinds) -> {
            List<String> lines = new java.util.ArrayList<>();
            kinds.forEach((name, tiers) -> {
                for (int t = 4; t >= 0; t--) if (tiers[t] > 0) lines.add(name + " " + t + "강" + (tiers[t] > 1 ? " ×" + tiers[t] : ""));
            });
            out.put(owner, lines);
        });
        return out;
    }

    /** The machine an item is made on (its first recipe), or null. */
    public String madeOn(String item) {
        return madeOn.get(item);
    }

    private static Tag<Material> tag(String name) {
        NamespacedKey key = NamespacedKey.fromString(name.contains(":") ? name : "minecraft:" + name);
        return key == null ? null : Bukkit.getTag(Tag.REGISTRY_ITEMS, key, Material.class);
    }

    /**
     * A tag input's name: machine.tag.&lt;tag&gt; from the messages, else (a tag added to machines.yml
     * without a name) its first item and "등", never the raw key.
     */
    static String tagName(String tag) {
        String key = "machine.tag." + tag.replace(':', '.');
        String n = Lang.raw(key);
        if (!n.equals("<red>[" + key + "]")) return n;
        Tag<Material> t = tag(tag);
        if (t == null || t.getValues().isEmpty()) return tag;
        Material first = t.getValues().stream().min(java.util.Comparator.comparing(Material::name)).orElseThrow();
        return Lang.raw("machine.tag-other", "item", "<lang:" + first.translationKey() + ">");
    }

    private boolean tagged(String tag, String item) {
        MachineSpec.Group g = groups.get(tag);
        if (g != null) {
            // a group lists items, and may list vanilla tags too ("#saplings")
            return g.items().contains(item) || g.items().stream().anyMatch(e -> e.startsWith("#") && tagged(e.substring(1), item));
        }
        if (!item.startsWith("minecraft:")) return false;
        Material m = Material.matchMaterial(item);
        Tag<Material> t = tag(tag);
        return m != null && t != null && t.isTagged(m);
    }

    // ------------------------------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------------------------------

    static final class Lane {
        /** making of a lane saved before it was stored: whatever it makes on the first tick is what the progress was for */
        static final int UNKNOWN = Integer.MIN_VALUE;

        int recipe = -1;          // chosen recipe index, -1 = 자동
        UUID operator;
        double progress;          // seconds worked on the current batch
        int making = -1;          // recipe index being made (to notice a change)
        boolean blocked;          // the output slot is full
        boolean mixed;            // ... with something that does not stack with the product (another item, another maker's)
        boolean focused;          // 장신구 장인의 집중: the next batch takes half the time (not saved)
        boolean thrifted;         // 장신구 알뜰한 손 saved on the last batch: not twice in a row

        /** Now making recipe idx (-1: nothing); returns true if the progress was dropped because that is another recipe. */
        boolean make(int idx) {
            if (idx == making) return false;
            boolean carryOn = making == UNKNOWN && idx >= 0;
            making = idx;
            if (carryOn || progress == 0) return false;
            progress = 0;
            return true;
        }

        /** recipe,operator,progress,making for each lane; read back by {@link #read}. */
        static String state(Lane[] lanes) {
            StringBuilder sb = new StringBuilder();
            for (Lane l : lanes) {
                sb.append(l.recipe).append(',').append(l.operator == null ? "" : l.operator).append(',')
                        .append(String.format(Locale.ROOT, "%.1f", l.progress)).append(',').append(l.making).append(';');
            }
            return sb.toString();
        }

        /** Older states have no making: the progress is kept for whatever the lane makes first (UNKNOWN). */
        static void read(Lane[] lanes, String s) {
            if (s == null) return;
            String[] ls = s.split(";");
            for (int k = 0; k < lanes.length && k < ls.length; k++) {
                String[] f = ls[k].split(",", -1);
                if (f.length < 3) continue;
                try {
                    lanes[k].recipe = Integer.parseInt(f[0]);
                    lanes[k].operator = f[1].isEmpty() ? null : UUID.fromString(f[1]);
                    lanes[k].progress = Double.parseDouble(f[2]);
                    lanes[k].making = f.length > 3 && !f[3].isEmpty() ? Integer.parseInt(f[3]) : UNKNOWN;
                } catch (IllegalArgumentException ignored) {
                    // a broken lane starts over
                    lanes[k].progress = 0;
                    lanes[k].making = -1;
                }
            }
        }
    }

    final class Machine implements InventoryHolder {
        final UUID id;
        MachineSpec spec;
        int tier;
        UUID owner;
        final Inventory inv;
        final Lane[] lanes = new Lane[LANES];
        boolean dirty, working, shownWorking;
        /** worked out once a tick (a lane's blocked state from before is known: no heads-up for what was already full at start) */
        boolean ticked;
        long armedUpgrade;
        /** the cells it stands on (for its label), read from its furniture once it is loaded */
        MachineLabels.Footprint footprint;

        Machine(UUID id, MachineSpec spec) {
            this.id = id;
            this.spec = spec;
            for (int k = 0; k < LANES; k++) lanes[k] = new Lane();
            String title = core.menus().menu("economy:machine").map(m -> m.backgroundPrefix() + m.title()).orElse("<dark_gray>{machine}")
                    .replace("{machine}", spec.name());
            inv = Bukkit.createInventory(this, SIZE, Text.mm(title));
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }

        int open() {
            return Math.min(LANES, settings.forMachine(spec).lanes(tier));
        }

        String state() {
            return Lane.state(lanes);
        }

        void readState(String s) {
            Lane.read(lanes, s);
        }
    }

    private Map<String, Integer> have(Machine m, int lane) {
        Map<String, Integer> have = new LinkedHashMap<>();
        for (int i = 0; i < 3; i++) {
            ItemStack it = m.inv.getItem(input(lane, i));
            // goods bought from the admin shop never count (buying them and processing them would mint money)
            if (it != null && !it.isEmpty() && !Items.shopBought(it)) have.merge(Items.key(it), it.getAmount(), Integer::sum);
        }
        return have;
    }

    /** What a lane makes now: its chosen recipe if the inputs are there, else (자동) what the inputs make. */
    private MachineSpec.Recipe recipeFor(Machine m, int lane) {
        Map<String, Integer> have = have(m, lane);
        Lane l = m.lanes[lane];
        if (l.recipe >= 0 && l.recipe < m.spec.recipes().size()) {
            MachineSpec.Recipe r = m.spec.recipes().get(l.recipe);
            return r.tier() <= m.tier && MachineSpec.enough(r, have, TAGGED) ? r : null;
        }
        return m.spec.auto(have, m.tier, TAGGED);
    }

    private UUID operator(Machine m, int lane) {
        UUID op = m.lanes[lane].operator;
        return op != null ? op : m.owner;
    }

    /** Seconds one batch takes: the tier's speed, then the operator's job bonuses (if it is their job). */
    double seconds(Machine m, MachineSpec.Recipe r, UUID op) {
        String job = m.spec.job();
        double t = r.seconds() / (1 + settings(m).speed(m.tier));
        t *= Math.max(0.1, 1 - eco.jobs().bonus(op, job, "speed"));
        t *= eco.jobs().bonus(op, job, "fast");
        if (r.aging()) t *= eco.jobs().bonus(op, job, "aging");
        t *= eco.jobs().milestone(op, job, "time");   // 승급 Lv40
        if (eco.accessories() != null) t *= Math.max(0.2, 1 - eco.accessories().value(op, "machine_haste"));   // 장신구 기계 가속
        t /= eco.events().machineSpeed(job);   // 풍년 · 광산 호황: that job's machines, whoever runs them
        return Math.max(1, t);
    }

    private int maxAmount(Machine m, MachineSpec.Recipe r, UUID op) {
        String job = m.spec.job();
        return MachineSpec.maxBatch(r.amount(), eco.jobs().bonus(op, job, "double") > 0,
                eco.jobs().bonus(op, job, "extra") + eco.jobs().bonus(op, job, "yield") > 0);
    }

    /**
     * The product with its maker tag ("제작: 이름"). Only the name: a level in the tag changed with every
     * level up, and the same goods from the same maker then no longer stacked.
     */
    private ItemStack product(Machine m, MachineSpec.Recipe r, int amount, UUID op) {
        ItemStack it = Items.create(r.output(), amount).orElse(null);
        if (it != null && trial(m)) Items.markTrial(it);   // 길라잡이: what a trial machine makes is a trial thing too
        if (it == null || op == null) return it;
        // the account name: goods stack by this line, a nickname change must not split them
        String name = Players.accountName(op);
        // 숨은 비밀 설계자: the one who solved it gets "제작: 이름 · 설계자의 후계" (also on the stacking check's prototype)
        Component heir = !trial(m) && designer() != null ? designer().makerLine(op, name) : null;
        it.editMeta(meta -> {
            List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(heir != null ? heir : Lang.item("machine.maker", "player", name));
            meta.lore(lore);
            meta.getPersistentDataContainer().set(MAKER, PersistentDataType.STRING, op.toString());
        });
        return it;
    }

    private static final String MAKER_PREFIX = "제작: ";

    /**
     * Goods made before the tag lost its level ("제작: 이름 (광부 Lv12)") get the name-only tag, so they stack
     * with new ones. Returns true if the item was changed.
     */
    static boolean normalizeMaker(ItemStack it) {
        if (it == null || it.isEmpty() || !it.hasItemMeta()) return false;
        var meta = it.getItemMeta();
        if (!meta.getPersistentDataContainer().has(MAKER, PersistentDataType.STRING) || !meta.hasLore()) return false;
        List<Component> lore = new ArrayList<>(meta.lore());
        boolean changed = false;
        for (int i = 0; i < lore.size(); i++) {
            String plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(lore.get(i));
            if (!plain.startsWith(MAKER_PREFIX) || !plain.endsWith(")") || !plain.contains(" Lv")) continue;
            int cut = plain.lastIndexOf(" (");
            if (cut <= MAKER_PREFIX.length()) continue;
            lore.set(i, Lang.item("machine.maker", "player", plain.substring(MAKER_PREFIX.length(), cut)));
            changed = true;
        }
        if (!changed) return false;
        meta.lore(lore);
        it.setItemMeta(meta);
        return true;
    }

    private static void normalizeMakers(org.bukkit.inventory.Inventory inv) {
        for (ItemStack it : inv.getContents()) {
            normalizeMaker(it);
            refreshRefPrice(it);
        }
    }

    /** The lore line of a special or a 4세대 material that names its trade reference value ("거래 참고가 180G · 상점 안 삼"). */
    static final String REF_PREFIX = "거래 참고가";

    /** The index of the reference value line among an item's lore lines (plain text), or -1. */
    static int refLine(List<String> plainLore) {
        for (int i = 0; i < plainLore.size(); i++) if (plainLore.get(i).startsWith(REF_PREFIX)) return i;
        return -1;
    }

    /**
     * An item made before its reference value changed (jobs.yml specials / materials) still names the old one: its line is set to
     * the content's again, so it reads right and stacks with new ones. Returns true if the item was changed.
     */
    static boolean refreshRefPrice(ItemStack it) {
        if (it == null || it.isEmpty() || !it.hasItemMeta() || !it.getItemMeta().hasLore()) return false;
        var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        var meta = it.getItemMeta();
        List<Component> lore = new ArrayList<>(meta.lore());
        int i = refLine(lore.stream().map(plain::serialize).toList());
        if (i < 0) return false;
        ItemStack fresh = Items.create(Items.key(it), 1).orElse(null);
        if (fresh == null || !fresh.hasItemMeta() || !fresh.getItemMeta().hasLore()) return false;
        List<Component> now = fresh.getItemMeta().lore();
        int j = refLine(now.stream().map(plain::serialize).toList());
        if (j < 0 || plain.serialize(now.get(j)).equals(plain.serialize(lore.get(i)))) return false;
        lore.set(i, now.get(j));
        meta.lore(lore);
        it.setItemMeta(meta);
        return true;
    }

    @org.bukkit.event.EventHandler
    public void onJoinMakers(org.bukkit.event.player.PlayerJoinEvent e) {
        normalizeMakers(e.getPlayer().getInventory());
        normalizeMakers(e.getPlayer().getEnderChest());
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void onOpenMakers(org.bukkit.event.inventory.InventoryOpenEvent e) {
        normalizeMakers(e.getInventory());
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void onPickupMakers(org.bukkit.event.entity.EntityPickupItemEvent e) {
        ItemStack it = e.getItem().getItemStack();
        if (normalizeMaker(it) | refreshRefPrice(it)) e.getItem().setItemStack(it);
    }

    /** Shop base price of an item (0 if the shop does not buy it): what machine XP is counted from. */
    private double value(String item) {
        ShopCatalog.SellEntry e = eco.shop().catalog().sell().get(item);
        return e == null ? 0 : e.base();
    }

    // ------------------------------------------------------------------------------------------
    // Working
    // ------------------------------------------------------------------------------------------

    private void tick() {
        ticks++;
        for (Machine m : machines.values()) {
            if (held(m)) continue;   // 숨은 비밀 설계자: holding its breath for a moment
            boolean any = false;
            for (int k = 0; k < LANES; k++) {
                Lane l = m.lanes[k];
                if (k < m.open()) plainInputs(m, k);
                if (k < m.open() && designerLane(m, k)) {
                    l.blocked = l.mixed = false;
                    continue;
                }
                MachineSpec.Recipe r = k < m.open() ? recipeFor(m, k) : null;
                int idx = r == null ? -1 : r.index();
                if (l.make(idx)) m.dirty = true;
                if (r == null) {
                    l.blocked = l.mixed = false;
                    continue;
                }
                UUID op = operator(m, k);
                ItemStack proto = product(m, r, 1, op);
                if (proto == null) continue;
                ItemStack slot = m.inv.getItem(output(k));
                boolean was = l.blocked;
                l.mixed = slot != null && !slot.isEmpty() && !slot.isSimilar(proto);
                l.blocked = l.mixed || !(slot == null || slot.isEmpty() || slot.getAmount() + maxAmount(m, r, op) <= slot.getMaxStackSize());
                if (l.blocked && !was && m.ticked) blockedAlert(m, k, op);
                if (l.blocked) continue;
                any = true;
                l.progress += trial(m) ? TRIAL_SPEED : 1;
                m.dirty = true;
                if (l.progress >= seconds(m, r, op) * (l.focused ? 0.5 : 1)) {
                    l.progress = 0;
                    l.focused = false;
                    complete(m, k, r, op);
                    if (op != null && eco.accessories() != null && !trial(m)) {
                        eco.accessories().activity(op, "machine", 1);
                        if (eco.accessories().roll(op, "focus")) l.focused = true;   // 장인의 집중
                        Player opp = Bukkit.getPlayer(op);
                        if (opp != null) eco.accessories().drop(opp, "machine");
                    }
                }
            }
            m.working = any;
            m.ticked = true;
            if (!m.inv.getViewers().isEmpty()) draw(m);
            animate(m);
        }
        labels();
    }

    /** operator -> when they were last told a lane of theirs stopped (one heads-up, not one per lane and machine) */
    private final Map<UUID, Long> alerted = new ConcurrentHashMap<>();
    static final long ALERT_MS = 30_000;

    /**
     * A lane just stopped because its output slot is full (or holds something else): its operator hears it once, on the
     * action bar, unless they have the machine open (they see it there) or were told within {@link #ALERT_MS}.
     */
    private void blockedAlert(Machine m, int lane, UUID op) {
        Player p = op == null ? null : Bukkit.getPlayer(op);
        if (p == null || m.inv.getViewers().contains(p)) return;
        long now = System.currentTimeMillis();
        Long last = alerted.get(op);
        if (last != null && now - last < ALERT_MS) return;
        alerted.put(op, now);
        HudModule.flash(p, Lang.mm(m.lanes[lane].mixed ? "machine.alert-mixed" : "machine.alert-full", "machine", m.spec.name(), "n", lane + 1));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 0.7f);
    }

    /**
     * Sized fish that reached an input slot some other way (dragging) lose their size, and equal stacks merge; only fish this
     * machine has an open recipe for (one sitting in a lane from before keeps its size and can be taken back).
     */
    private void plainInputs(Machine m, int lane) {
        for (int i = 0; i < 3; i++) {
            ItemStack it = m.inv.getItem(input(lane, i));
            if (!Items.sized(it) || !m.spec.takes(Items.key(it), m.tier, TAGGED)) continue;
            ItemStack plain = Items.stripSize(it);
            for (int j = 0; j < i && !plain.isEmpty(); j++) {
                ItemStack o = m.inv.getItem(input(lane, j));
                if (o == null || !o.isSimilar(plain)) continue;
                int move = Math.min(plain.getAmount(), o.getMaxStackSize() - o.getAmount());
                o.setAmount(o.getAmount() + move);
                plain.setAmount(plain.getAmount() - move);
            }
            m.inv.setItem(input(lane, i), plain.isEmpty() ? null : plain);
            m.dirty = true;
        }
    }

    private void complete(Machine m, int lane, MachineSpec.Recipe r, UUID op) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        String job = m.spec.job();
        List<String> bonuses = new ArrayList<>();
        // 재료 절약: every input unit stays with the chance (machine-bonus only: the blacksmith's growing save is for tools and armour)
        double save = Math.clamp(eco.jobs().bonus(op, job, "save"), 0, 0.9);
        double resave = Math.clamp(eco.jobs().milestone(op, job, "resave"), 0, 0.9);   // 승급 Lv45: a second chance for what the first missed
        int kept = 0, thrift = 0;
        long used = 0;   // 관리자 성적 생산액: the inputs really used up (G at the shop's base)
        for (Map.Entry<String, Integer> in : r.inputs().entrySet()) {
            int keep = MachineSpec.binomial(in.getValue(), save, rnd);
            keep += MachineSpec.binomial(in.getValue() - keep, resave, rnd);
            // 장신구 알뜰한 손: one more chance for what is left (not on two batches of a lane in a row)
            if (!m.lanes[lane].thrifted && eco.accessories() != null) {
                int t = MachineSpec.binomial(in.getValue() - keep, Math.min(1, eco.accessories().value(op, "thrift")), rnd);
                keep += t;
                thrift += t;
            }
            kept += keep;
            used = dev.stsv.economy.stats.Production.add(used, take(m, lane, in.getKey(), in.getValue() - keep));
        }
        m.lanes[lane].thrifted = thrift > 0;
        if (kept > 0) bonuses.add(Lang.raw("machine.bonus-save", "count", kept));
        int amount = r.amount();
        if (rnd.nextDouble() < eco.jobs().bonus(op, job, "double")) {
            amount *= 2;
            bonuses.add(Lang.raw("machine.bonus-double"));
        }
        // 결과 +: every output unit gets its +1 with the chance; Lv30 'yield' adds to the chance (one roll a unit)
        double more = Math.min(1, eco.jobs().bonus(op, job, "extra") + eco.jobs().bonus(op, job, "yield"));
        int extra = MachineSpec.binomial(amount, more, rnd);
        // 장신구 장인의 손: every unit rolls +1 once more (apart from the job's chance)
        if (eco.accessories() != null) extra += MachineSpec.binomial(amount, Math.min(1, eco.accessories().value(op, "master_hand")), rnd);
        if (extra > 0) {
            amount += extra;
            bonuses.add(Lang.raw("machine.bonus-extra", "count", extra));
        }
        ItemStack product = product(m, r, amount, op);
        if (product == null) return;
        ItemStack slot = m.inv.getItem(output(lane));
        // 숨은 비밀 설계자: now and then (any hour), a fresh stack is signed by someone else
        // 숨은 비밀 설계자: rolled on every product (not only when the output slot is empty: outputs usually pile up, which
        // made the chance far rarer than its number); a signed stack can only start in an empty slot, so a win waits for one
        if (op != null && !trial(m) && designer() != null) designer().made(op, job, product, slot == null || slot.isEmpty());
        int before = slot == null || slot.isEmpty() ? 0 : slot.getAmount();
        if (slot == null || slot.isEmpty()) m.inv.setItem(output(lane), product);
        else slot.setAmount(Math.min(slot.getMaxStackSize(), slot.getAmount() + product.getAmount()));
        boolean counts = op != null && job != null && !trial(m);   // 길라잡이 trial machines give no XP and count for nothing
        // 관리자 성적 생산액: what this batch added (what really went into the output slot - the inputs it used up), for the
        // operator, at the moment it is made (taking it out later is moving it, not making it); trial machines never
        ItemStack now = m.inv.getItem(output(lane));
        int made = Math.max(0, (now == null || now.isEmpty() ? 0 : now.getAmount()) - before);
        // the 각인대 (fixed) makes things to use, not goods: not production
        if (op != null && !trial(m) && !m.spec.fixed() && eco.work() != null) eco.work().machineBatch(op, m.spec.id(), job, r.output(), made, used);
        // machine XP: the machine's own xp-per-gold if machines.yml gives one (gem_bench, forge 0.35), else the global 0.2
        if (counts) eco.jobs().addXp(op, job, settings(m).xp(value(r.output()), amount));
        // 미션·업적 '직업 기계로 만들기': the press (no job) does not count
        if (counts) core.profiles().add(op, "machine_made", amount);
        // 미션: what was made on each job's machine (made_miner = 세공대 ...)
        if (counts) core.profiles().add(op, "made_" + job, amount);
        m.dirty = true;
        for (var v : m.inv.getViewers()) if (v instanceof Player p) p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.5f, 1.2f);
        Player p = op == null ? null : Bukkit.getPlayer(op);
        if (p != null && !bonuses.isEmpty()) HudModule.flash(p, Lang.mm("machine.bonus", "item", Items.mmName(product), "what", String.join(", ", bonuses)));
    }

    /** Takes count of an input out of a lane; returns their worth (shop base G, 생산액's inputs). */
    private long take(Machine m, int lane, String key, int count) {
        int left = count;
        long worth = 0;
        for (int i = 0; i < 3 && left > 0; i++) {
            ItemStack it = m.inv.getItem(input(lane, i));
            if (it == null || it.isEmpty() || Items.shopBought(it) || !MachineSpec.fits(key, Items.key(it), TAGGED)) continue;
            int t = Math.min(left, it.getAmount());
            worth = dev.stsv.economy.stats.Production.add(worth, dev.stsv.economy.stats.Production.value(value(Items.key(it)), t));
            it.setAmount(it.getAmount() - t);
            m.inv.setItem(input(lane, i), it.getAmount() <= 0 ? null : it);
            left -= t;
        }
        return worth;
    }

    // ------------------------------------------------------------------------------------------
    // Looks: tier models, spinning parts, smoke and sound while working
    // ------------------------------------------------------------------------------------------

    private NamespacedKey model(String name, int tier) {
        return new NamespacedKey("economy", "model/" + name + "_" + tier);
    }

    private Furniture furniture(Machine m) {
        Entity e = Bukkit.getEntity(m.id);
        return e instanceof ItemDisplay d ? core.furniture().fromDisplay(d).orElse(null) : null;
    }

    /** Shows the machine's tier on the model and its parts (loaded machines only). */
    private void applyLooks(Machine m) {
        Furniture f = furniture(m);
        if (f == null) return;
        core.furniture().setModel(f, model(m.spec.model(), m.tier));
        List<ItemDisplay> parts = core.furniture().parts(f);
        for (int i = 0; i < parts.size() && i < m.spec.parts().size(); i++) {
            core.furniture().setPartModel(parts.get(i), model(m.spec.parts().get(i), m.tier));
        }
    }

    private void animate(Machine m) {
        boolean changed = m.working != m.shownWorking;
        boolean effect = m.working && m.spec.effect() != null && ticks % 2 == 0;
        if (!changed && !effect && ticks % 10 != 0) return;
        Furniture f = furniture(m);
        if (f == null) return;
        if (changed || ticks % 10 == 0) {
            for (ItemDisplay part : core.furniture().parts(f)) core.furniture().setSpinning(part, m.working);
            m.shownWorking = m.working;
        }
        if (!effect) return;
        MachineSpec.Effect fx = m.spec.effect();
        Location at = core.furniture().modelPoint(f, new Vector3f((float) fx.at()[0], (float) fx.at()[1], (float) fx.at()[2]));
        if (fx.particle() != null) {
            try {
                Particle particle = Particle.valueOf(fx.particle().toUpperCase(Locale.ROOT));
                at.getWorld().spawnParticle(particle, at, 3, 0.12, 0.08, 0.12, 0.01);
            } catch (IllegalArgumentException ignored) {
                // a particle that needs data or does not exist: no effect
            }
        }
        if (fx.sound() != null && ticks % 4 == 0) at.getWorld().playSound(at, fx.sound(), SoundCategory.BLOCKS, fx.volume(), fx.pitch());
    }

    // ------------------------------------------------------------------------------------------
    // Status labels over the machines: one per column of stacked machines (MachineLabels), only for players near it
    // ------------------------------------------------------------------------------------------

    /** A label is there, and shown, only to players this close (blocks) to it. */
    static final double LABEL_RANGE = 10;
    private static final NamespacedKey LABEL = new NamespacedKey("economy", "machine_label");
    /** The cells a placed piece of furniture stands on (written by the core's furniture module: "x,y,z;..."). */
    private static final NamespacedKey CELLS = new NamespacedKey("stsv", "furniture_cells");

    private static final class Label {
        TextDisplay display;
        String text = "";
        /** players it has been shown to (it is hidden from everyone else) */
        final Set<UUID> viewers = new HashSet<>();
    }

    /** column (its top machine's id) -> its label; labels are not saved (not persistent), so a restart leaves none behind */
    private final Map<UUID, Label> labels = new HashMap<>();

    private MachineLabels.Footprint footprint(Machine m, ItemDisplay d) {
        if (m.footprint == null) {
            MachineLabels.Footprint f = MachineLabels.Footprint.parse(m.id, d.getPersistentDataContainer().get(CELLS, PersistentDataType.STRING));
            Location at = d.getLocation();
            m.footprint = f != null ? f : MachineLabels.Footprint.block(m.id, at.getBlockX(), at.getBlockY(), at.getBlockZ());
        }
        return m.footprint;
    }

    /**
     * Once a second: the loaded machines of each world with players in it, in columns; a column with a player within
     * {@link #LABEL_RANGE} has its label (spawned if needed, its text set when it changed), shown to those players only.
     * Labels of columns that are gone (machine taken away, chunk unloaded, restacked) or that nobody is near are removed.
     */
    private void labels() {
        Map<World, List<Player>> players = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) players.computeIfAbsent(p.getWorld(), w -> new ArrayList<>()).add(p);
        Map<World, List<MachineLabels.Footprint>> byWorld = new HashMap<>();
        Map<UUID, Machine> loaded = new HashMap<>();
        if (!players.isEmpty()) {
            for (Machine m : machines.values()) {
                if (!(Bukkit.getEntity(m.id) instanceof ItemDisplay d) || !d.isValid() || !players.containsKey(d.getWorld())) continue;
                byWorld.computeIfAbsent(d.getWorld(), w -> new ArrayList<>()).add(footprint(m, d));
                loaded.put(m.id, m);
            }
        }
        Set<UUID> keep = new HashSet<>();
        double r2 = LABEL_RANGE * LABEL_RANGE;
        for (Map.Entry<World, List<MachineLabels.Footprint>> w : byWorld.entrySet()) {
            for (List<MachineLabels.Footprint> col : MachineLabels.columns(w.getValue())) {
                double[] a = col.getFirst().anchor();
                Location at = new Location(w.getKey(), a[0], a[1], a[2]);
                List<Player> near = new ArrayList<>();
                for (Player p : players.get(w.getKey())) if (p.getLocation().distanceSquared(at) <= r2) near.add(p);
                if (near.isEmpty()) continue;
                UUID key = col.getFirst().id();
                keep.add(key);
                List<String> lines = new ArrayList<>();
                for (MachineLabels.Footprint f : col) lines.add(labelLine(loaded.get(f.id())));
                showLabel(key, at, String.join("\n", lines), near);
            }
        }
        labels.entrySet().removeIf(e -> {
            if (keep.contains(e.getKey())) return false;
            if (e.getValue().display != null) e.getValue().display.remove();
            return true;
        });
    }

    private void showLabel(UUID key, Location at, String text, List<Player> near) {
        Label l = labels.computeIfAbsent(key, k -> new Label());
        if (l.display == null || !l.display.isValid()) {
            l.viewers.clear();
            l.text = text;
            l.display = at.getWorld().spawn(at, TextDisplay.class, t -> {
                t.setPersistent(false);
                t.setVisibleByDefault(false);
                t.text(Text.mm(text));
                t.setBillboard(Display.Billboard.CENTER);
                t.setViewRange((float) (LABEL_RANGE * 1.5 / 64));
                t.setLineWidth(400);
                t.setShadowed(true);
                t.setBrightness(new Display.Brightness(15, 15));
                t.setBackgroundColor(Color.fromARGB(110, 0, 0, 0));
                t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.5f, 0.5f, 0.5f), new AxisAngle4f()));
                t.getPersistentDataContainer().set(LABEL, PersistentDataType.BYTE, (byte) 1);
            });
        } else {
            if (l.display.getLocation().distanceSquared(at) > 0.0001) l.display.teleport(at);
            if (!text.equals(l.text)) {
                l.text = text;
                l.display.text(Text.mm(text));
            }
        }
        Set<UUID> now = new HashSet<>();
        for (Player p : near) {
            now.add(p.getUniqueId());
            if (l.viewers.add(p.getUniqueId())) p.showEntity(eco, l.display);
        }
        for (java.util.Iterator<UUID> it = l.viewers.iterator(); it.hasNext(); ) {
            UUID u = it.next();
            if (now.contains(u)) continue;
            it.remove();
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.hideEntity(eco, l.display);
        }
    }

    /** "세공대 · 2/4 작업 중 · 결과 48": one machine's line on its column's label. */
    private String labelLine(Machine m) {
        int open = m.open(), working = 0, blocked = 0, out = 0;
        boolean inputs = false;
        for (int k = 0; k < open; k++) {
            Lane l = m.lanes[k];
            if (l.blocked) blocked++;
            else if (l.making >= 0) working++;
            ItemStack o = m.inv.getItem(output(k));
            if (o != null && !o.isEmpty()) out += o.getAmount();
            for (int i = 0; i < 3; i++) {
                ItemStack in = m.inv.getItem(input(k, i));
                if (in != null && !in.isEmpty()) inputs = true;
            }
        }
        String state = switch (MachineLabels.state(working, blocked, inputs)) {
            case FULL -> Lang.raw("machine.label-full");
            case WORKING -> Lang.raw("machine.label-working", "working", working, "open", open);
            case SHORT -> Lang.raw("machine.label-short");
            case IDLE -> Lang.raw("machine.label-idle");
        };
        return Lang.raw("machine.label", "machine", m.spec.name(), "state", state,
                "output", out > 0 ? Lang.raw("machine.label-output", "count", out) : "");
    }

    private void removeLabels() {
        for (Label l : labels.values()) if (l.display != null) l.display.remove();
        labels.clear();
    }

    /** Labels are not saved; one that was (an older build, a crash mid-save) goes when its chunk loads. */
    @EventHandler
    public void onLabelsLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) if (en instanceof TextDisplay && en.getPersistentDataContainer().has(LABEL)) en.remove();
    }

    /** A player who leaves is shown the labels afresh when back (what the client was shown went with them). */
    @EventHandler
    public void onLabelsQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        for (Label l : labels.values()) l.viewers.remove(e.getPlayer().getUniqueId());
        alerted.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------------------------------
    // The window
    // ------------------------------------------------------------------------------------------

    private static ItemStack icon(Material material, String model, Component name, List<Component> lore) {
        ItemStack it = new ItemStack(material);
        it.editMeta(meta -> {
            meta.itemName(name);
            if (lore != null) meta.lore(lore);
            if (model != null) meta.setItemModel(NamespacedKey.fromString(model));
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.values());
        });
        return it;
    }

    private String tierName(int tier) {
        return Lang.raw("machine.tier." + tier);
    }

    private static String bar(int pct) {
        int full = Math.clamp(pct / 10, 0, 10);
        return "<green>" + "|".repeat(full) + "<dark_gray>" + "|".repeat(10 - full);
    }

    static String time(double seconds) {
        long s = Math.max(0, Math.round(seconds));
        if (s >= 3600) return String.format("%d시간 %d분", s / 3600, s % 3600 / 60);
        if (s >= 60) return s % 60 == 0 ? (s / 60) + "분" : String.format("%d분 %d초", s / 60, s % 60);
        return s + "초";
    }

    private String inputsText(MachineSpec.Recipe r) {
        List<String> ins = new ArrayList<>();
        for (Map.Entry<String, Integer> in : r.inputs().entrySet()) {
            String key = in.getKey();
            MachineSpec.Group g = key.startsWith("#") ? groups.get(key.substring(1)) : null;
            String name = g != null ? Lang.raw("machine.group", "group", g.name())
                    : key.startsWith("#") ? tagName(key.substring(1)) : Items.mmName(key);
            ins.add(name + "<gray> ×" + in.getValue());
        }
        return String.join("<gray> + ", ins);
    }

    /** For each group input of a recipe: which items count, a few names per line. */
    private List<Component> groupLines(MachineSpec.Recipe r) {
        List<Component> out = new ArrayList<>();
        for (String key : r.inputs().keySet()) {
            MachineSpec.Group g = key.startsWith("#") ? groups.get(key.substring(1)) : null;
            if (g == null) continue;
            List<String> names = g.items().stream().map(e -> e.startsWith("#") ? tagName(e.substring(1)) : Items.mmName(e)).toList();
            for (int i = 0; i < names.size(); i += 5) {
                String chunk = String.join("<dark_gray>, ", names.subList(i, Math.min(names.size(), i + 5)));
                out.add(Lang.item(i == 0 ? "machine.group-items" : "machine.group-items-more", "group", g.name(), "items", chunk));
            }
        }
        return out;
    }

    public Map<String, MachineSpec.Group> groups() {
        return groups;
    }

    /** How many upgrades of this kind of machine to this tier a player bought (job machines; the press has no repeat cost). */
    private String boughtKey(UUID player, Machine m, int tier) {
        return "machines.bought." + player + "." + m.spec.id() + "." + tier;
    }

    /** What upgrading this machine to tier costs this player: the table's price, more for every same upgrade bought before. */
    private long upgradeCost(UUID player, Machine m, int tier) {
        long base = settings(m).cost(tier);
        if (player == null || m.spec.job() == null) return base;
        return MachineSpec.Settings.repeatCost(base, eco.kv().getLong(boughtKey(player, m, tier), 0), repeat);
    }

    private JobSpec.Job jobOf(Machine m) {
        return m.spec.job() == null ? null : eco.jobs().spec().jobs().get(m.spec.job());
    }

    private void draw(Machine m) {
        JobSpec.Job j = jobOf(m);
        MachineSpec.Settings settings = settings(m);
        String jc = j == null ? "white" : j.color(), jn = j == null ? "-" : j.name();
        m.inv.setItem(BOOK, icon(Material.BOOK, "economy:gui/ledger", Lang.item("machine.book"), Lang.items("machine.book-lore")));
        List<Component> infoLore = new ArrayList<>(Lang.items(j == null ? "machine.info-lore-common" : "machine.info-lore", "owner",
                m.owner == null ? "-" : Players.name(m.owner), "lanes", m.open(), "speed", Math.round(settings.speed(m.tier) * 100), "color", jc, "job", jn));
        // 풍년 · 광산 호황: a band on the info icon of the machines it speeds up
        for (dev.stsv.economy.event.ActiveEvent e : eco.events().machineEvents(m.spec.job())) {
            infoLore.add(Lang.item("machine.event-band", "event", eco.events().name(e.type()), "pct", Math.round((e.number("machine-speed", 1) - 1) * 100),
                    "left", dev.stsv.economy.event.EventModule.hoursText(e.ends() - System.currentTimeMillis())));
        }
        m.inv.setItem(INFO, icon(Material.CRAFTING_TABLE, "stsv:gui/info",
                Lang.item("machine.info", "machine", m.spec.name(), "tier", tierName(m.tier)), infoLore));
        int next = m.tier + 1;
        if (next > settings.maxTier()) {
            m.inv.setItem(UPGRADE, icon(Material.NETHER_STAR, "economy:gui/crown", Lang.item(m.spec.fixed() ? "machine.upgrade-none" : "machine.upgrade-max"), null));
        } else {
            long recipes = m.spec.recipes().stream().filter(r -> r.tier() == next).count();
            List<Component> lore = new ArrayList<>(Lang.items(j == null ? "machine.upgrade-lore-common" : "machine.upgrade-lore", "cost", EconomyModule.format(upgradeCost(m.owner, m, next)),
                    "color", jc, "job", jn, "level", settings.level(next), "lanes", settings.lanes(next),
                    "speed", Math.round(settings.speed(next) * 100), "recipes", recipes));
            boolean armed = System.currentTimeMillis() - m.armedUpgrade < 5000;
            lore.addAll(Lang.items(armed ? "machine.upgrade-confirm" : "machine.upgrade-click"));
            ItemStack up = icon(Material.ANVIL, "economy:gui/hammer", Lang.item("machine.upgrade", "tier", tierName(next)), lore);
            if (armed) up.editMeta(meta -> meta.setEnchantmentGlintOverride(true));
            m.inv.setItem(UPGRADE, up);
        }
        m.inv.setItem(COLLECT, icon(Material.CHEST, "economy:gui/chest", Lang.item("machine.collect"), null));
        m.inv.setItem(CLOSE, icon(Material.OAK_DOOR, "stsv:gui/exit", Lang.item("machine.close"), null));
        for (int k = 0; k < LANES; k++) m.inv.setItem(status(k), laneIcon(m, k));
    }

    private ItemStack laneIcon(Machine m, int k) {
        if (k >= m.open()) {
            int need = 0;
            while (need < 3 && settings(m).lanes(need) <= k) need++;
            return icon(Material.BARRIER, null, Lang.item("machine.lane-locked", "n", k + 1, "tier", tierName(need)), null);
        }
        Lane l = m.lanes[k];
        UUID op = operator(m, k);
        List<Component> lore = new ArrayList<>();
        MachineSpec.Recipe chosen = l.recipe >= 0 && l.recipe < m.spec.recipes().size() ? m.spec.recipes().get(l.recipe) : null;
        lore.add(chosen == null ? Lang.item("machine.lane-auto")
                : Lang.item("machine.lane-fixed", "item", Items.mmName(chosen.output())));
        MachineSpec.Recipe r = l.making >= 0 && l.making < m.spec.recipes().size() ? m.spec.recipes().get(l.making) : null;
        ItemStack it;
        if (r != null) {
            double need = seconds(m, r, op);
            int pct = (int) Math.round(l.progress / need * 100);
            it = Items.create(r.output(), r.amount()).orElse(new ItemStack(Material.LIME_DYE));
            Component name = l.blocked ? Lang.item(l.mixed ? "machine.lane-mixed" : "machine.lane-blocked", "n", k + 1)
                    : Lang.item("machine.lane-working", "n", k + 1, "item", Items.mmName(r.output()), "bar", bar(pct), "pct", pct);
            lore.add(Lang.item("machine.lane-left", "time", time(need - l.progress), "total", time(need)));
            if (op != null) lore.add(Lang.item("machine.lane-operator", "player", Players.name(op)));
            lore.addAll(Lang.items("machine.lane-click"));
            it.editMeta(meta -> {
                meta.itemName(name);
                meta.lore(lore);
                meta.addItemFlags(org.bukkit.inventory.ItemFlag.values());
            });
            return it;
        }
        if (chosen != null) {
            lore.add(Lang.item("machine.lane-needs", "in", inputsText(chosen)));
            if (chosen.tier() > m.tier) lore.add(Lang.item("machine.recipe-locked", "tier", tierName(chosen.tier())));
        } else {
            lore.add(Lang.item("machine.lane-auto-help"));
        }
        lore.addAll(Lang.items("machine.lane-click"));
        return icon(Material.HOPPER, null, Lang.item("machine.lane-idle", "n", k + 1), lore);
    }

    private void open(Player p, Machine m) {
        draw(m);
        p.openInventory(m.inv);
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.6f, 1.2f);
        if (designer() != null) designer().opened(p);
    }

    private void collect(Player p, Machine m) {
        int moved = 0;
        for (int k = 0; k < m.open(); k++) {
            ItemStack out = m.inv.getItem(output(k));
            if (out == null || out.isEmpty()) continue;
            int before = out.getAmount();
            Map<Integer, ItemStack> left = p.getInventory().addItem(out.clone());
            int rest = left.values().stream().mapToInt(ItemStack::getAmount).sum();
            moved += before - rest;
            if (rest <= 0) m.inv.setItem(output(k), null);
            else out.setAmount(rest);
        }
        m.dirty = true;
        if (moved > 0) p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1f);
        HudModule.flash(p, Lang.mm(moved > 0 ? "machine.collected" : "machine.nothing", "count", moved));
    }

    private void upgrade(Player p, Machine m) {
        if (trial(m)) {
            HudModule.flash(p, Lang.mm("guide.no-trial-upgrade"));
            return;
        }
        MachineSpec.Settings settings = settings(m);
        // 풍년 · 광산 호황: a band on the info icon of the machines it speeds up
        List<dev.stsv.economy.event.ActiveEvent> fast = eco.events().machineEvents(m.spec.job());
        if (!fast.isEmpty()) {
            ItemStack info = m.inv.getItem(INFO);
            if (info != null) info.editMeta(meta -> {
                List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                for (dev.stsv.economy.event.ActiveEvent e : fast) {
                    lore.add(Lang.item("machine.event-band", "event", eco.events().name(e.type()),
                            "pct", Math.round((e.number("machine-speed", 1) - 1) * 100),
                            "left", dev.stsv.economy.event.EventModule.hoursText(e.ends() - System.currentTimeMillis())));
                }
                meta.lore(lore);
            });
        }
        int next = m.tier + 1;
        if (next > settings.maxTier()) {
            HudModule.flash(p, Lang.mm(m.spec.fixed() ? "machine.upgrade-none" : "machine.upgrade-max"));
            return;
        }
        boolean admin = p.hasPermission("stsv.economy.admin");
        if (!p.getUniqueId().equals(m.owner) && !admin) {
            HudModule.flash(p, Lang.mm("machine.owner-only", "player", m.owner == null ? "-" : Players.name(m.owner)));
            return;
        }
        JobSpec.Job j = jobOf(m);
        int need = settings.level(next);
        if (j != null && eco.jobs().level(p.getUniqueId(), j.id()) < need && !admin) {
            HudModule.flash(p, Lang.mm("machine.need-level", "color", j.color(), "job", j.name(), "level", need, "tier", tierName(next)));
            return;
        }
        long cost = upgradeCost(p.getUniqueId(), m, next);
        long nowMs = System.currentTimeMillis();
        if (nowMs - m.armedUpgrade > 5000) {
            m.armedUpgrade = nowMs;
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
            draw(m);
            return;
        }
        m.armedUpgrade = 0;
        if (!core.economy().withdraw(p.getUniqueId(), cost, "machine_upgrade")) {
            HudModule.flash(p, Lang.mm("machine.not-enough", "cost", EconomyModule.format(cost)));
            return;
        }
        if (m.spec.job() != null) {
            String k = boughtKey(p.getUniqueId(), m, next);
            eco.kv().set(k, eco.kv().getLong(k, 0) + 1);
        }
        m.tier = next;
        m.dirty = true;
        applyLooks(m);
        p.sendMessage(Lang.msg("machine.upgraded", "machine", m.spec.name(), "tier", tierName(next), "lanes", m.open(),
                "speed", Math.round(settings.speed(next) * 100)));
        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.1f);
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.2f);
        Furniture f = furniture(m);
        if (f != null) f.location().getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, f.location().add(0, 0.8, 0), 40, 0.6, 0.6, 0.6, 0.2);
        draw(m);
    }

    // ------------------------------------------------------------------------------------------
    // Recipe list (pick what a lane makes)
    // ------------------------------------------------------------------------------------------

    private void openRecipes(Player p, Machine m, int lane) {
        core.menus().open(p, "economy:machine_recipes", new RecipeMenu(m, lane));
    }

    /**
     * The recipe list, one upgrade tier per tab (기본·1강·2강·3강·4강: the recipes that tier opens), so a machine with many
     * recipes (the cook's 49) is not one long mixed list. The list positions map to recipe indexes ({@link #shown}):
     * machines.yml's order stays as it is, since a lane keeps its recipe by index.
     */
    private final class RecipeMenu implements MenuHandler {
        private final Machine m;
        private final int lane;
        private final int tab;
        /** The recipe index at each list position after the 자동 entry. */
        private final List<Integer> shown = new ArrayList<>();

        RecipeMenu(Machine m, int lane) {
            this.m = m;
            this.lane = lane;
            // open on the tier of the lane's recipe, else 기본
            int pinned = lane >= 0 ? m.lanes[lane].recipe : -1;
            tab = pinned >= 0 && pinned < m.spec.recipes().size() ? m.spec.recipes().get(pinned).tier() : 0;
        }

        RecipeMenu(Machine m, int lane, int tab) {
            this.m = m;
            this.lane = lane;
            this.tab = tab;
        }

        private int count(int tier) {
            int n = 0;
            for (MachineSpec.Recipe r : m.spec.recipes()) if (r.tier() == tier) n++;
            return n;
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            // the recipe book (lane < 0) only shows; a lane's picker pins what that lane makes
            return Map.of("machine", m.spec.name(), "lane", lane < 0 ? "-" : String.valueOf(lane + 1), "tier", tierName(m.tier),
                    "tab", tierName(tab),
                    "lane_text", lane < 0 ? "" : Lang.raw("machine.recipes-lane", "lane", lane + 1),
                    "pick_hint", Lang.raw(lane < 0 ? "machine.recipes-view" : "machine.recipes-pick"));
        }

        /** The open tab glows; each tab tells how many recipes it has and whether this machine has opened it. */
        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null || !b.action().startsWith("machine:tab:")) return base;
            int t;
            try {
                t = Integer.parseInt(b.action().substring("machine:tab:".length()));
            } catch (NumberFormatException e) {
                return base;
            }
            int n = count(t);
            List<Component> lore = new ArrayList<>();
            if (n == 0) lore.add(Lang.item("machine.recipes-tab-none"));
            else {
                lore.add(Lang.item("machine.recipes-tab-lore", "count", n));
                lore.add(t > m.tier ? Lang.item("machine.recipe-locked", "tier", tierName(t)) : Lang.item("machine.recipes-tab-open"));
            }
            base.editMeta(meta -> {
                meta.lore(lore);
                if (t == tab) meta.setEnchantmentGlintOverride(true);
            });
            return base;
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            List<ItemStack> out = new ArrayList<>();
            int current = lane >= 0 ? m.lanes[lane].recipe : -2;
            if (lane >= 0) {
                List<Component> lore = new ArrayList<>(Lang.items("machine.auto-lore"));
                if (current < 0) lore.add(Lang.item("machine.recipe-current"));
                ItemStack auto = icon(Material.HOPPER, null, Lang.item("machine.auto"), lore);
                if (current < 0) auto.editMeta(meta -> meta.setEnchantmentGlintOverride(true));
                out.add(auto);
            }
            UUID u = v.player().getUniqueId();
            shown.clear();
            for (MachineSpec.Recipe r : m.spec.recipes()) {
                if (r.tier() != tab) continue;
                shown.add(r.index());
                ItemStack it = Items.create(r.output(), r.amount()).orElse(new ItemStack(Material.PAPER));
                boolean locked = r.tier() > m.tier;
                List<Component> lore = new ArrayList<>();
                lore.add(Lang.item("machine.recipe-in", "in", inputsText(r)));
                lore.addAll(groupLines(r));
                lore.add(Lang.item(r.aging() ? "machine.recipe-time-aging" : "machine.recipe-time", "time", time(seconds(m, r, u))));
                double val = value(r.output());
                if (val > 0) lore.add(Lang.item("machine.recipe-value", "value", String.format("%,.0f", val)));
                if (locked) lore.add(Lang.item("machine.recipe-locked", "tier", tierName(r.tier())));
                else if (r.index() == current) lore.add(Lang.item("machine.recipe-current"));
                it.editMeta(meta -> {
                    meta.lore(lore);
                    meta.addItemFlags(org.bukkit.inventory.ItemFlag.values());
                    if (r.index() == current) meta.setEnchantmentGlintOverride(true);
                });
                out.add(it);
            }
            // 숨은 비밀 설계자: the book (not a lane's picker) has the designer's notes at the back, for that player only
            if (lane < 0 && designer() != null) out.addAll(designer().memos(v.player()));
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            Player p = v.player();
            if (lane < 0 && index >= shown.size() && designer() != null) designer().memoClick(p, index - shown.size());
            if (lane < 0 || !machines.containsKey(m.id) || lane >= m.open()) return;
            int at = index - 1;
            if (at >= shown.size()) return;
            int ri = at < 0 ? -1 : shown.get(at);
            if (ri >= 0 && m.spec.recipes().get(ri).tier() > m.tier) {
                HudModule.flash(p, Lang.mm("machine.recipe-locked", "tier", tierName(m.spec.recipes().get(ri).tier())));
                return;
            }
            m.lanes[lane].recipe = Math.max(-1, ri);
            m.lanes[lane].operator = p.getUniqueId();
            m.dirty = true;
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
            back(p);
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            if (action.equals("machine:back")) back(v.player());
            else if (action.startsWith("machine:tab:")) {
                int t;
                try {
                    t = Integer.parseInt(action.substring("machine:tab:".length()));
                } catch (NumberFormatException e) {
                    return;
                }
                if (t == tab) return;
                Player p = v.player();
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.4f);
                // a new menu (not a redraw): the title names the tab
                Bukkit.getScheduler().runTask(eco, () -> {
                    if (machines.containsKey(m.id) && p.isOnline())
                        core.menus().open(p, "economy:machine_recipes", new RecipeMenu(m, lane, t));
                });
            }
        }

        private void back(Player p) {
            Bukkit.getScheduler().runTask(eco, () -> {
                if (machines.containsKey(m.id) && p.isOnline()) open(p, m);
                else p.closeInventory();
            });
        }
    }

    // ------------------------------------------------------------------------------------------
    // Saving
    // ------------------------------------------------------------------------------------------

    private void saveDirty() {
        for (Machine m : machines.values()) {
            if (!m.dirty) continue;
            m.dirty = false;
            ItemStack[] items = new ItemStack[LANES * 4];
            for (int k = 0; k < LANES; k++) {
                for (int i = 0; i < 3; i++) items[k * 4 + i] = orAir(m.inv.getItem(input(k, i)));
                items[k * 4 + 3] = orAir(m.inv.getItem(output(k)));
            }
            db.execute(db.upsert("eco_machines", List.of("id"), List.of("type", "tier", "owner", "contents", "state")),
                    m.id.toString(), m.spec.id(), m.tier, m.owner == null ? null : m.owner.toString(),
                    ItemStack.serializeItemsAsBytes(items), m.state());
        }
    }

    private static ItemStack orAir(ItemStack it) {
        return it == null ? ItemStack.empty() : it;
    }

    // ------------------------------------------------------------------------------------------
    // Furniture hooks
    // ------------------------------------------------------------------------------------------

    private final class Behavior implements FurnitureBehavior {
        private final MachineSpec spec;

        Behavior(MachineSpec spec) {
            this.spec = spec;
        }

        private Machine of(Furniture furniture) {
            return machines.computeIfAbsent(furniture.display().getUniqueId(), id -> {
                Machine m = new Machine(id, specs.getOrDefault(spec.id(), spec));
                m.dirty = true;
                return m;
            });
        }

        @Override
        public void onPlace(Player player, Furniture furniture, ItemStack from) {
            Machine m = of(furniture);
            m.owner = player.getUniqueId();
            Integer tier = from == null || !from.hasItemMeta() ? null
                    : from.getItemMeta().getPersistentDataContainer().get(TIER, PersistentDataType.INTEGER);
            m.tier = tier == null ? 0 : Math.clamp(tier, 0, settings(m).maxTier());
            // a press picked up before this release (no REFUNDED mark) gets the old price difference once, when it is placed again
            // (not in creative: there the placed item stays in the hand, so it could be placed again and again)
            if (m.tier > 0 && from != null && from.hasItemMeta() && player.getGameMode() != org.bukkit.GameMode.CREATIVE
                    && !from.getItemMeta().getPersistentDataContainer().has(REFUNDED)) {
                long back = MachineSpec.Settings.refund(settings, settings(m), m.tier);
                if (back > 0) {
                    core.economy().deposit(player.getUniqueId(), back, "press_refund");
                    player.sendMessage(Lang.msg("machine.refund", "amount", EconomyModule.format(back)));
                }
            }
            m.dirty = true;
            applyLooks(m);
            for (ItemDisplay part : core.furniture().parts(furniture)) core.furniture().setSpinning(part, false);
            Bukkit.getScheduler().runTask(eco, MachineModule.this::labels);   // its cells are stored by now: joins a column at once
        }

        @Override
        public void onInteract(Player player, Furniture furniture) {
            open(player, of(furniture));
        }

        /** Picked up: the item keeps the tier (and shows its look). */
        @Override
        public ItemStack drop(Furniture furniture, ItemStack item) {
            Machine m = machines.get(furniture.display().getUniqueId());
            if (m == null || m.tier <= 0 || item == null) return item;
            int tier = m.tier;
            item.editMeta(meta -> {
                meta.getPersistentDataContainer().set(TIER, PersistentDataType.INTEGER, tier);
                // upgraded at today's prices or already refunded: onPlace never pays this one
                meta.getPersistentDataContainer().set(REFUNDED, PersistentDataType.BYTE, (byte) 1);
                List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Lang.item("machine.tier-lore", "tier", tierName(tier)));
                meta.lore(lore);
                meta.setItemModel(model(m.spec.model(), tier));
            });
            return item;
        }

        @Override
        public void onBreak(Player player, Furniture furniture) {
            Machine m = machines.remove(furniture.display().getUniqueId());
            if (m == null) return;
            for (var v : List.copyOf(m.inv.getViewers())) v.closeInventory();
            Location at = furniture.location();
            for (int k = 0; k < LANES; k++) {
                for (int i = 0; i < 3; i++) drop(at, m.inv.getItem(input(k, i)));
                drop(at, m.inv.getItem(output(k)));
            }
            m.inv.clear();
            db.execute("DELETE FROM eco_machines WHERE id = ?", m.id.toString());
            Bukkit.getScheduler().runTask(eco, MachineModule.this::labels);   // its column's label goes or shrinks now
        }

        private void drop(Location at, ItemStack it) {
            if (it != null && !it.isEmpty()) at.getWorld().dropItemNaturally(at, it);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Clicks: inputs of open lanes take anything, outputs only give, the rest are buttons
    // ------------------------------------------------------------------------------------------

    /** Machines go in the build world only: the wild world and its nether and end are reset now and then, and are free for all. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceInWild(dev.stsv.core.furniture.FurniturePlaceEvent e) {
        var item = e.getFurniture().item();
        String behavior = item.furniture() == null ? null : item.furniture().behavior();
        if (behavior == null || !behavior.startsWith("economy:machine/") || core.worlds() == null) return;
        if (!dev.stsv.core.world.WorldRules.wildSet(core.worlds().kind(e.getFurniture().location().getWorld()))) return;
        e.setCancelled(true);
        HudModule.flash(e.getPlayer(), Lang.mm("machine.wild-refused"));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Machine m) || !(e.getWhoClicked() instanceof Player p)) return;
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }
        m.dirty = true;
        if (e.getClickedInventory() != e.getInventory()) {
            if (e.isShiftClick()) {
                e.setCancelled(true);
                shiftIn(p, m, e);
            }
            return;
        }
        int slot = e.getSlot();
        int in = inputLane(slot);
        if (in >= 0) {
            int hand = swapSlot(e);
            ItemStack placing = hand >= 0 ? p.getInventory().getItem(hand) : e.getCursor();
            if (in >= m.open()) e.setCancelled(true);
            else if (Items.shopBought(placing)) refuseBought(p, e);
            else if (Items.sized(placing) && puts(e.getAction())) {
                if (!refuseFish(p, m, placing, e)) placePlain(p, m, in, slot, e);
            }
            else if (becomesOperator(e.getAction(), placing != null && !placing.isEmpty())) m.lanes[in].operator = p.getUniqueId();
            return;
        }
        int out = outputLane(slot);
        if (out >= 0) {
            InventoryAction a = e.getAction();
            int hand = swapSlot(e);
            boolean taking = a == InventoryAction.PICKUP_ALL || a == InventoryAction.PICKUP_HALF || a == InventoryAction.PICKUP_ONE
                    || a == InventoryAction.PICKUP_SOME || a == InventoryAction.MOVE_TO_OTHER_INVENTORY || a == InventoryAction.DROP_ALL_SLOT
                    || a == InventoryAction.DROP_ONE_SLOT || hand >= 0 && p.getInventory().getItem(hand) == null;
            if (!taking || out >= m.open()) e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        int st = statusLane(slot);
        if (st >= 0) {
            if (st >= m.open()) return;
            if (e.isRightClick()) {
                m.lanes[st].recipe = -1;
                HudModule.flash(p, Lang.mm("machine.set-auto", "n", st + 1));
                draw(m);
            } else {
                openRecipes(p, m, st);
            }
            return;
        }
        switch (slot) {
            case BOOK -> openRecipes(p, m, -1);
            case UPGRADE -> upgrade(p, m);
            case COLLECT -> collect(p, m);
            case CLOSE -> Bukkit.getScheduler().runTask(eco, () -> p.closeInventory());
            default -> { }
        }
    }

    /**
     * The player inventory slot a HOTBAR_SWAP click swaps the clicked slot with: the number key's hotbar slot, or 40 (the
     * offhand) for F, whose event carries no button (getHotbarButton() is -1 for any click but NUMBER_KEY). -1 for other clicks.
     */
    static int swapSlot(InventoryClickEvent e) {
        if (e.getAction() != InventoryAction.HOTBAR_SWAP) return -1;
        return e.getClick() == ClickType.SWAP_OFFHAND ? 40 : e.getHotbarButton();
    }

    /**
     * A click on an input slot makes the clicker the lane's operator only when it puts something in (a whole or part
     * stack, a swap with what the hand holds): taking inputs out, or a number key on an empty hotbar slot, does not.
     */
    static boolean becomesOperator(InventoryAction a, boolean handHolds) {
        return handHolds && puts(a);
    }

    /** Goods bought from the admin shop cannot go into a machine (they cannot be sold back either). */
    private void refuseBought(Player p, org.bukkit.event.Cancellable e) {
        e.setCancelled(true);
        HudModule.flash(p, Lang.mm("machine.shop-bought"));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f);
    }

    /** A sized fish this machine has no open recipe for keeps its size: it is not let in (it would be stripped for nothing). */
    private boolean refuseFish(Player p, Machine m, ItemStack it, org.bukkit.event.Cancellable e) {
        if (!Items.sized(it) || m.spec.takes(Items.key(it), m.tier, TAGGED)) return false;
        e.setCancelled(true);
        HudModule.flash(p, Lang.mm("machine.fish-not-used"));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f);
        return true;
    }

    /**
     * Click actions that put the cursor or the hotbar item into the clicked slot. The others (picking up, shift-click out,
     * dropping, bundles, a creative clone) leave the hand where it is, so a fish held on the cursor meanwhile is not touched.
     */
    private static boolean puts(InventoryAction a) {
        return a == InventoryAction.PLACE_ALL || a == InventoryAction.PLACE_SOME || a == InventoryAction.PLACE_ONE
                || a == InventoryAction.SWAP_WITH_CURSOR || a == InventoryAction.HOTBAR_SWAP;
    }

    /**
     * A sized fish (희귀·전설) put by hand into an input slot of a machine that uses it: it goes in without its size, so fish
     * of one kind stack (machines ignore the size; the recipe book says so). Done by hand on the next tick: the click itself
     * is cancelled, and only the units that go in lose their size.
     */
    private void placePlain(Player p, Machine m, int lane, int slot, InventoryClickEvent e) {
        e.setCancelled(true);
        int button = swapSlot(e);
        boolean hotbar = button >= 0;
        boolean one = !hotbar && e.isRightClick();
        Bukkit.getScheduler().runTask(eco, () -> {
            if (p.getOpenInventory().getTopInventory() != m.inv || lane >= m.open()) return;
            ItemStack src = hotbar ? p.getInventory().getItem(button) : p.getItemOnCursor();
            // the hand may hold another fish by now (a second click in the same tick): it must still be one this machine uses
            if (!Items.sized(src) || Items.shopBought(src) || !m.spec.takes(Items.key(src), m.tier, TAGGED)) return;
            ItemStack plain = Items.stripSize(src);
            ItemStack cur = m.inv.getItem(slot);
            int move;
            if (cur == null || cur.isEmpty()) {
                move = Math.min(one ? 1 : plain.getAmount(), plain.getMaxStackSize());
                m.inv.setItem(slot, plain.asQuantity(move));
            } else if (cur.isSimilar(plain)) {
                move = Math.min(one ? 1 : plain.getAmount(), cur.getMaxStackSize() - cur.getAmount());
                cur.setAmount(cur.getAmount() + move);
            } else {
                if (one) return;
                m.inv.setItem(slot, plain);                      // swap: what was in the slot goes back to the hand
                if (hotbar) p.getInventory().setItem(button, cur);
                else p.setItemOnCursor(cur);
                m.lanes[lane].operator = p.getUniqueId();
                m.dirty = true;
                return;
            }
            ItemStack rest = src.getAmount() - move <= 0 ? null : src.asQuantity(src.getAmount() - move);
            if (hotbar) p.getInventory().setItem(button, rest);
            else p.setItemOnCursor(rest);
            if (move > 0) m.lanes[lane].operator = p.getUniqueId();
            m.dirty = true;
        });
    }

    /**
     * How well a shift-clicked item fits a lane, lower first: 0 a lane fixed on a recipe that uses it; 1 a 자동 lane whose
     * inputs go into one recipe (open at this tier) together with it; 2 an empty 자동 lane; 3 a 자동 lane holding things it
     * does not go with; 4 a lane fixed on a recipe that does not use it (last: there it would only sit).
     */
    static int shiftRank(List<MachineSpec.Recipe> recipes, int tier, int fixed, Set<String> laneItems, String item,
                         BiPredicate<String, String> tagged) {
        if (fixed >= 0 && fixed < recipes.size()) {
            boolean uses = recipes.get(fixed).inputs().keySet().stream().anyMatch(in -> MachineSpec.fits(in, item, tagged));
            return uses ? 0 : 4;
        }
        if (laneItems.isEmpty()) return 2;
        Map<String, Integer> with = new LinkedHashMap<>();
        for (String k : laneItems) with.put(k, 1);
        with.put(item, 1);
        for (MachineSpec.Recipe r : recipes) {
            if (r.tier() > tier || !MachineSpec.only(r, with, tagged)) continue;
            return 1;
        }
        return 3;
    }

    /** The open lanes in the order a shift-click fills them: by {@link #shiftRank}, then top to bottom. */
    static List<Integer> shiftOrder(int[] ranks) {
        List<Integer> order = new ArrayList<>();
        for (int k = 0; k < ranks.length; k++) order.add(k);
        order.sort(java.util.Comparator.comparingInt(k -> ranks[k]));   // stable: equal ranks keep top to bottom
        return order;
    }

    /**
     * Shift-click from the player's inventory: onto the same item in an open lane, else into the first free input slot;
     * lanes whose recipe (fixed, or what 자동 makes of what is in it) uses the item first (see {@link #shiftRank}).
     */
    private void shiftIn(Player p, Machine m, InventoryClickEvent e) {
        ItemStack it = e.getCurrentItem();
        if (it == null || it.isEmpty()) return;
        if (Items.shopBought(it)) {
            refuseBought(p, e);
            return;
        }
        if (refuseFish(p, m, it, e)) return;
        ItemStack src = it;
        it = Items.stripSize(it);                               // a sized fish: the units that go in, plain (they stack with their kind)
        boolean sized = it != src;                              // (a fish that could not be stripped goes in as it is)
        int before = it.getAmount();
        String key = Items.key(it);
        int[] ranks = new int[m.open()];
        for (int k = 0; k < ranks.length; k++) ranks[k] = shiftRank(m.spec.recipes(), m.tier, m.lanes[k].recipe, have(m, k).keySet(), key, TAGGED);
        List<Integer> order = shiftOrder(ranks);
        for (int pass = 0; pass < 2 && !it.isEmpty(); pass++) {
            for (int k : order) {
                if (it.isEmpty()) break;
                for (int i = 0; i < 3 && !it.isEmpty(); i++) {
                    int slot = input(k, i);
                    ItemStack in = m.inv.getItem(slot);
                    if (pass == 0 && in != null && !in.isEmpty() && in.isSimilar(it) && in.getAmount() < in.getMaxStackSize()) {
                        int move = Math.min(it.getAmount(), in.getMaxStackSize() - in.getAmount());
                        in.setAmount(in.getAmount() + move);
                        it.setAmount(it.getAmount() - move);
                        m.lanes[k].operator = p.getUniqueId();
                    } else if (pass == 1 && (in == null || in.isEmpty())) {
                        m.inv.setItem(slot, it.clone());
                        it.setAmount(0);
                        m.lanes[k].operator = p.getUniqueId();
                    }
                }
            }
        }
        int moved = before - it.getAmount();
        if (sized) e.setCurrentItem(moved >= src.getAmount() ? null : src.asQuantity(src.getAmount() - moved));   // the rest keep their size
        else e.setCurrentItem(it.isEmpty() ? null : it);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Machine m)) return;
        if (Items.shopBought(e.getOldCursor()) && e.getRawSlots().stream().anyMatch(raw -> raw < SIZE)
                && e.getWhoClicked() instanceof Player p) {
            refuseBought(p, e);
            return;
        }
        if (e.getRawSlots().stream().anyMatch(raw -> raw < SIZE) && e.getWhoClicked() instanceof Player p
                && refuseFish(p, m, e.getOldCursor(), e)) return;
        for (int raw : e.getRawSlots()) {
            if (raw >= SIZE) continue;
            int lane = inputLane(raw);
            if (lane < 0 || lane >= m.open()) {
                e.setCancelled(true);
                return;
            }
        }
        for (int raw : e.getRawSlots()) {
            int lane = raw < SIZE ? inputLane(raw) : -1;
            if (lane >= 0) m.lanes[lane].operator = e.getWhoClicked().getUniqueId();
        }
        m.dirty = true;
    }

    /**
     * 장신구 원격 기계: the outputs of this player's own loaded machines in this world within range (blocks, < 0 = anywhere) into
     * the inventory, else into the bag (into), else they stay. Returns the stacks taken.
     */
    public int collectRemote(Player p, double range, java.util.function.Function<ItemStack, ItemStack> into) {
        int n = 0;
        for (Machine m : machines.values()) {
            if (!p.getUniqueId().equals(m.owner)) continue;
            Furniture f = furniture(m);
            if (f == null || f.location().getWorld() != p.getWorld()) continue;
            if (range >= 0 && f.location().distanceSquared(p.getLocation()) > range * range) continue;
            for (int k = 0; k < LANES; k++) {
                ItemStack out = m.inv.getItem(output(k));
                if (out == null || out.isEmpty()) continue;
                ItemStack left = Items.give(p, out.clone()).stream().findFirst().orElse(null);
                if (left != null) left = into.apply(left);
                m.inv.setItem(output(k), left);
                if (left == null || left.getAmount() != out.getAmount()) {
                    n++;
                    m.dirty = true;
                }
            }
            if (!m.inv.getViewers().isEmpty()) draw(m);
        }
        return n;
    }

    // ------------------------------------------------------------------------------------------
    // 숨은 비밀 설계자 (docs/admin/숨은_비밀/설계자.md): the few things it asks of the machines
    // ------------------------------------------------------------------------------------------

    /** machine -> until (ms): it does nothing and its parts stand still (a part that turns backwards is moved by the secret) */
    private final Map<UUID, Long> held = new ConcurrentHashMap<>();

    private dev.stsv.economy.secret.designer.Designer designer() {
        if (eco.secrets() == null) return null;
        return eco.secrets().find("designer").orElse(null) instanceof dev.stsv.economy.secret.designer.Designer d ? d : null;
    }

    private boolean held(Machine m) {
        Long until = held.get(m.id);
        if (until == null) return false;
        if (until > System.currentTimeMillis()) return true;
        held.remove(m.id);
        return false;
    }

    /** A lane the designer takes over (its parts): the machine works it, not a recipe. */
    private boolean designerLane(Machine m, int k) {
        if (trial(m) || designer() == null) return false;
        UUID op = operator(m, k);
        if (op == null) return false;
        boolean any = false;
        for (int i = 0; i < 3; i++) if (m.inv.getItem(input(k, i)) != null) any = true;
        if (!any) return false;
        return designer().lane(new dev.stsv.economy.secret.designer.Designer.Lane(m.id, m.spec.id(), op, m.inv,
                new int[]{input(k, 0), input(k, 1), input(k, 2)}, output(k)));
    }

    /** Stops a machine for a while (no work, parts still); the secret may turn its parts itself meanwhile. */
    public void hold(UUID machine, long ms) {
        Machine m = machines.get(machine);
        if (m == null) return;
        held.put(machine, System.currentTimeMillis() + ms);
        m.working = false;
        m.shownWorking = false;
        Furniture f = furniture(m);
        if (f != null) for (ItemDisplay part : core.furniture().parts(f)) core.furniture().setSpinning(part, false);
    }

    /** Where a loaded machine stands (its furniture), or null. */
    public Location machineAt(UUID machine) {
        Machine m = machines.get(machine);
        Furniture f = m == null ? null : furniture(m);
        return f == null ? null : f.location();
    }

    /** A loaded machine's moving parts (wheels). */
    public List<ItemDisplay> machineParts(UUID machine) {
        Machine m = machines.get(machine);
        Furniture f = m == null ? null : furniture(m);
        return f == null ? List.of() : core.furniture().parts(f);
    }

    /** The kind (machines.yml id) of a machine. */
    public String machineKind(UUID machine) {
        Machine m = machines.get(machine);
        return m == null ? null : m.spec.id();
    }

    /** Loaded machines within range of a spot, nearest first. */
    public List<UUID> machinesNear(Location at, double range) {
        List<UUID> out = new ArrayList<>();
        Map<UUID, Double> d = new HashMap<>();
        for (Machine m : machines.values()) {
            Furniture f = furniture(m);
            if (f == null || f.location().getWorld() != at.getWorld()) continue;
            double ds = f.location().distanceSquared(at);
            if (ds > range * range) continue;
            out.add(m.id);
            d.put(m.id, ds);
        }
        out.sort(java.util.Comparator.comparingDouble(d::get));
        return out;
    }

    /** A machine's window changed from outside: saved, and shown to who has it open. */
    public void touched(UUID machine) {
        Machine m = machines.get(machine);
        if (m == null) return;
        m.dirty = true;
        if (!m.inv.getViewers().isEmpty()) draw(m);
    }
}
