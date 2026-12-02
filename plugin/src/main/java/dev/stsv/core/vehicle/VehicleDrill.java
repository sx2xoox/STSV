package dev.stsv.core.vehicle;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.content.CustomItem;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * 굴착 차량 (README "작업기 · 굴착"; the rules in {@link DrillRules}): a 작업기 of kind drill ({@link VehicleToolSpec.Drill}).
 *
 * <ul>
 *   <li><b>Drilling</b>: while the driver holds forward, the face of the next layer ahead ({@link DrillRules#plan}: the
 *       vehicle's heading snapped to a compass point; the driver's look up or down makes it a ramp) is mined block by
 *       block, each taking its share of the tool's layer-ticks (harder blocks longer), within the tools' blocks-per-tick
 *       budget. The vehicle then drives into the room made (its top speed while there is something to mine is the
 *       drill's pace). A 광맥 추적기 also takes the ore connected to an ore it mined ({@link DrillRules#vein}).</li>
 *   <li><b>As the driver</b> ({@link #breakAs}): every block is a real {@link BlockBreakEvent} of the driver (protection
 *       plugins and the land rules refuse it, the economy's job rewards and 장신구 see it), then the block's drops for
 *       a plain netherite pickaxe go through a real {@link BlockDropItemEvent} of the driver (the 광부's extra ore), and
 *       every item anything drops at that moment ({@link #onItemSpawn}: a 보석 원석, a special find, a torch that fell
 *       off) is taken too. All of it goes into the hold; nothing lies on the ground. Nothing is put in the driver's
 *       hand.</li>
 *   <li><b>Stops</b> ({@link DrillRules#check}): before lava or water, a block it never breaks (bedrock, a chest), a
 *       drop, a place the driver may not dig, or a hold that cannot take the next block: it does not open that layer and
 *       says why once.</li>
 *   <li><b>부품</b> ({@link VehicleToolSpec.Module}, kept by {@link VehiclePartStore}): installed by right-clicking the
 *       vehicle with the 부품 in hand, switched in the driver's menu (F): 선별기 throws kinds away, 압축기 presses nine into
 *       a block, 용광로 smelts ore.</li>
 * </ul>
 */
final class VehicleDrill {

    private final VehicleModule module;
    private final STSVPlugin plugin;
    private final VehicleTools tools;
    private final VehiclePartStore store;
    /** vehicle id -> 부품 id -> the installed 부품 */
    private final Map<Long, Map<String, VehiclePartStore.Part>> parts = new HashMap<>();
    /** what counts as ore for a 광맥 추적기 (the economy server: what its 광부 is paid for); null = the vanilla ores */
    private Predicate<Block> oreHook;
    /** items spawned while a block is being broken (null = not breaking) */
    private List<ItemStack> capturing;
    /** the drill's bit: a plain netherite pickaxe, never in anyone's hand */
    private final ItemStack pick = new ItemStack(Material.NETHERITE_PICKAXE);
    private long soundTick = -1;

    VehicleDrill(VehicleModule module, STSVPlugin plugin, VehicleTools tools) {
        this.module = module;
        this.plugin = plugin;
        this.tools = tools;
        this.store = new VehiclePartStore(plugin.db());
        store.init();
        parts.putAll(store.all());
        station = store.station(STATION);
    }

    private static final String STATION = "mine";
    /** the 광산 화물역 (null: none set) */
    private VehicleStore.Pos station;

    /** The 광산 화물역: where a 굴착 차량 sent to the build world arrives; null when none is set or its world is not loaded. */
    Location station() {
        VehicleStore.Pos s = station;
        World w = s == null ? null : Bukkit.getWorld(s.world());
        return w == null ? null : new Location(w, s.x(), s.y(), s.z(), s.yaw(), 0);
    }

    void station(Location at) {
        station = at == null ? null : new VehicleStore.Pos(at.getWorld().getUID(), at.getWorld().getName(), at.getX(), at.getY(), at.getZ(), at.getYaw());
        store.station(STATION, station);
    }

    void ore(Predicate<Block> ore) {
        this.oreHook = ore;
    }

    /** What one drilling vehicle is doing. */
    static final class State {
        DrillRules.Heading heading;
        DrillRules.Slope slope = DrillRules.Slope.LEVEL;
        /** ticks of drilling not yet spent on a block */
        double progress;
        /** ore of a vein still to take */
        final ArrayDeque<int[]> vein = new ArrayDeque<>();
        /** the layer the protection was asked for, what it said, and when */
        String asked;
        DrillRules.Stop askedStop = DrillRules.Stop.NONE;
        long askedAt;
        /** what it last told the driver it stopped for (not said again while it lasts) */
        String said;
        long saidAt = -1000, statusAt = -1000, furnaceAt, pressAt;
        boolean working;
        String status;
    }

    private static State state(VehicleTools.State ts) {
        if (ts.drill == null) ts.drill = new State();
        return ts.drill;
    }

    // ------------------------------------------------------------------------------------------
    // Every tick
    // ------------------------------------------------------------------------------------------

    /** After the vehicle moved: its 부품 work, and with a drill on and forward held, it drills. */
    void tick(LiveVehicle v, VehicleTools.State ts, Player driver) {
        State d = state(ts);
        VehicleToolSpec.Tool t = ts.tool();
        d.working = false;
        ts.drillCap = Double.MAX_VALUE;
        if (driver == null) {
            d.vein.clear();
            d.progress = 0;
            return;
        }
        long now = module.ticks();
        if (v.cargoViewer == null) modules(v, ts, d, now);
        if (t == null || t.kind() != VehicleToolSpec.Kind.DRILL) {
            d.vein.clear();
            status(v, ts, d, driver, now, false);
            return;
        }
        VehicleToolSpec.Drill drill = t.drill();
        d.heading = DrillRules.heading(d.heading, v.st.yaw);
        DrillRules.Slope slope = DrillRules.slope(d.slope, driver.getLocation().getPitch());
        boolean turned = slope != d.slope;
        if (turned) {
            d.slope = slope;
            driver.playSound(driver.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.PLAYERS, 0.5f,
                    slope == DrillRules.Slope.UP ? 1.7f : slope == DrillRules.Slope.DOWN ? 0.7f : 1.2f);
        }
        WorldCells cells = new WorldCells(v.world);
        int n = v.spec.squares();
        double half = v.spec.squareOffset(n - 1) + v.spec.squareSize() / 2;
        DrillRules.Plan plan = DrillRules.plan(v.st.x, v.st.y, v.st.z, d.heading, slope, half, drill.width(), drill.height(),
                DrillRules.ahead(half, drill.reach()), cells);
        boolean forward = DriveInput.of(driver.getCurrentInput()).forward();
        DrillRules.Stop stop = DrillRules.Stop.NONE;
        boolean engaged = plan != null && !plan.empty();
        if (engaged) {
            stop = DrillRules.check(plan, cells);
            if (stop == DrillRules.Stop.NONE) stop = asked(v, d, driver, plan, cells, now);
            ts.drillCap = drill.pace();
        }
        if (forward && v.cargoViewer == null && (engaged || !d.vein.isEmpty())) {
            d.progress = Math.min(d.progress + 1, drill.layerTicks() * 4.0);
            if (!d.vein.isEmpty()) {
                DrillRules.Stop full = mineVein(v, d, driver, drill, cells);
                if (full != DrillRules.Stop.NONE) stop = full;
            } else if (stop == DrillRules.Stop.NONE) {
                stop = mineFace(v, d, driver, drill, plan, cells, now);
            }
        } else {
            d.progress = 0;
        }
        if (stop != DrillRules.Stop.NONE && stop != DrillRules.Stop.UNLOADED && forward) say(d, driver, stop, plan, now);
        else if (stop == DrillRules.Stop.NONE) d.said = null;
        if (plan != null && (now + v.id) % 5 == 0) outline(driver, plan, stop == DrillRules.Stop.NONE);
        status(v, ts, d, driver, now, turned);
    }

    /** The driver was just told something else on the action bar (a tool switched): the status waits two seconds. */
    static void hush(VehicleTools.State ts, long now) {
        if (ts.drill != null) ts.drill.saidAt = now - 20;
    }

    /** Is the drill turning now (its cone spins)? */
    static boolean working(VehicleTools.State ts) {
        return ts.drill != null && ts.drill.working;
    }

    /**
     * Mines what the drill's time allows of the layer ({@link DrillRules#work}: block by block, its middle column last and
     * at once). Returns why it stopped (FULL, DENIED), or NONE.
     */
    private DrillRules.Stop mineFace(LiveVehicle v, State d, Player driver, VehicleToolSpec.Drill drill, DrillRules.Plan plan, WorldCells cells,
                                     long now) {
        DrillRules.Work work = DrillRules.work(plan, cells);
        if (work.done()) return DrillRules.Stop.NONE;
        d.working = true;
        DrillRules.Stop s = DrillRules.Stop.NONE;
        for (int[] c : work.first()) {
            Block b = v.world.getBlockAt(c[0], c[1], c[2]);
            double need = DrillRules.blockTicks(drill.layerTicks(), drill.width(), drill.height(), b.getType().getHardness());
            if (d.progress < need || !tools.budget(1)) return DrillRules.Stop.NONE;
            d.progress -= need;
            s = mine(v, d, driver, drill, b);
            if (s != DrillRules.Stop.NONE) break;
        }
        if (s == DrillRules.Stop.NONE && !work.last().isEmpty()) {
            double need = 0;
            List<Block> blocks = new ArrayList<>();
            List<ItemStack> expected = new ArrayList<>();
            Set<String> thrown = thrown(v);
            for (int[] c : work.last()) {
                Block b = v.world.getBlockAt(c[0], c[1], c[2]);
                blocks.add(b);
                need += DrillRules.blockTicks(drill.layerTicks(), drill.width(), drill.height(), b.getType().getHardness());
                for (ItemStack it : b.getDrops(pick, driver)) if (!thrown.contains(kind(it)) && module.cargoAccepts(v.spec, it)) expected.add(it);
            }
            if (d.progress < need) return DrillRules.Stop.NONE;
            if (v.cargo == null) v.cargo = new ItemStack[v.spec.cargo().slots()];
            if (!DrillRules.fits(v.cargo, expected, it -> module.weightOf(it.asOne()), module.loadWeight(v), module.payload(v), VehicleTools.STACKS)) {
                s = DrillRules.Stop.FULL;
            } else {
                if (!tools.budget(blocks.size())) return DrillRules.Stop.NONE;
                d.progress -= need;
                for (Block b : blocks) {
                    s = mine(v, d, driver, drill, b);
                    if (s != DrillRules.Stop.NONE) break;
                }
            }
        }
        if (s != DrillRules.Stop.NONE) {
            d.progress = 0;
            if (s == DrillRules.Stop.DENIED) {   // a protection plugin said no to the break itself: this layer stays shut
                d.askedStop = DrillRules.Stop.DENIED;
                d.askedAt = now;
            }
        }
        return s;
    }

    /** Takes what the drill's time allows of the vein it follows. Returns FULL when the hold cannot take the next one. */
    private DrillRules.Stop mineVein(LiveVehicle v, State d, Player driver, VehicleToolSpec.Drill drill, WorldCells cells) {
        while (!d.vein.isEmpty()) {
            int[] c = d.vein.peek();
            Block b = v.world.getBlockAt(c[0], c[1], c[2]);
            if (cells.at(c[0], c[1], c[2]) != DrillRules.Cell.SOLID || !ore(b) || wet(cells, c)
                    || tools.mayChange(driver, b) != ToolRules.Verdict.OK) {
                d.vein.poll();   // gone meanwhile, against lava or water, or not the driver's to take
                continue;
            }
            d.working = true;
            double need = DrillRules.blockTicks(drill.layerTicks(), drill.width(), drill.height(), b.getType().getHardness());
            if (d.progress < need || !tools.budget(1)) return DrillRules.Stop.NONE;
            d.progress -= need;
            DrillRules.Stop s = mine(v, d, driver, null, b);
            if (s == DrillRules.Stop.FULL) return s;
            d.vein.poll();
        }
        return DrillRules.Stop.NONE;
    }

    private static boolean wet(WorldCells cells, int[] c) {
        int[][] around = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] a : around) {
            DrillRules.Cell n = cells.at(c[0] + a[0], c[1] + a[1], c[2] + a[2]);
            if (n == DrillRules.Cell.LAVA || n == DrillRules.Cell.WATER) return true;
        }
        return false;
    }

    private boolean ore(Block b) {
        Predicate<Block> hook = oreHook;
        if (hook != null) {
            try {
                return hook.test(b);
            } catch (RuntimeException e) {
                return false;
            }
        }
        Material m = b.getType();
        return Tag.COAL_ORES.isTagged(m) || Tag.IRON_ORES.isTagged(m) || Tag.COPPER_ORES.isTagged(m) || Tag.GOLD_ORES.isTagged(m)
                || Tag.REDSTONE_ORES.isTagged(m) || Tag.LAPIS_ORES.isTagged(m) || Tag.DIAMOND_ORES.isTagged(m) || Tag.EMERALD_ORES.isTagged(m)
                || m == Material.NETHER_QUARTZ_ORE || m == Material.ANCIENT_DEBRIS;
    }

    /**
     * Mines one block into the hold. FULL: the hold cannot take what it drops (nothing is broken). DENIED: the driver may
     * not break it. With `drill` given and its vein on, an ore's vein is queued.
     */
    private DrillRules.Stop mine(LiveVehicle v, State d, Player driver, VehicleToolSpec.Drill drill, Block b) {
        if (v.cargo == null) v.cargo = new ItemStack[v.spec.cargo().slots()];
        Set<String> thrown = thrown(v);
        // what it will drop (as far as can be known before the break) must fit: else nothing is broken
        List<ItemStack> expected = new ArrayList<>();
        for (ItemStack it : b.getDrops(pick, driver)) if (!thrown.contains(kind(it)) && module.cargoAccepts(v.spec, it)) expected.add(it);
        if (!DrillRules.fits(v.cargo, expected, it -> module.weightOf(it.asOne()), module.loadWeight(v), module.payload(v), VehicleTools.STACKS)) {
            return DrillRules.Stop.FULL;
        }
        boolean isOre = drill != null && drill.vein() && ore(b);
        Material type = b.getType();
        BlockData data = b.getBlockData();
        Location mid = b.getLocation().add(0.5, 0.5, 0.5);
        List<ItemStack> got = breakAs(driver, b);
        if (got == null) return DrillRules.Stop.DENIED;
        v.world.spawnParticle(Particle.BLOCK, mid, 10, 0.3, 0.3, 0.3, 0, data);
        if (soundTick != module.ticks()) {   // one break sound a tick is plenty
            soundTick = module.ticks();
            v.world.playSound(mid, data.getSoundGroup().getBreakSound(), SoundCategory.BLOCKS, 0.8f, 0.8f);
        }
        boolean changed = false;
        for (ItemStack it : got) {
            if (it == null || it.isEmpty() || thrown.contains(kind(it))) continue;   // 선별기: gone
            if (!module.cargoAccepts(v.spec, it)) {   // not something a hold of ore takes: beside the vehicle
                v.world.dropItemNaturally(new Location(v.world, v.st.x, v.st.y + 0.5, v.st.z), it);
                continue;
            }
            int in = ToolRules.insert(v.cargo, it, module.weightOf(it.asOne()), module.loadWeight(v), module.payload(v), VehicleTools.STACKS);
            changed |= in > 0;
            if (in < it.getAmount()) {
                // a bonus beyond what was known before the break (a 광부's extra ore, a find) and no room for it: to the
                // driver, and only past a full inventory to their feet
                ItemStack rest = it.clone();
                rest.setAmount(it.getAmount() - in);
                for (ItemStack left : driver.getInventory().addItem(rest).values()) driver.getWorld().dropItem(driver.getLocation(), left);
            }
        }
        if (changed) module.toolCargo(v);
        if (isOre) {
            int vx = (int) Math.floor(v.st.x), vy = (int) Math.floor(v.st.y), vz = (int) Math.floor(v.st.z);
            World w = v.world;
            Set<Long> queued = new java.util.HashSet<>();
            for (int[] q : d.vein) queued.add(DrillRules.key(q[0], q[1], q[2]));
            List<int[]> more = DrillRules.vein(new int[]{b.getX(), b.getY(), b.getZ()}, c -> c[1] >= w.getMinHeight() && c[1] < w.getMaxHeight()
                            && w.isChunkLoaded(c[0] >> 4, c[2] >> 4) && w.getBlockAt(c[0], c[1], c[2]).getType() == type
                            && !queued.contains(DrillRules.key(c[0], c[1], c[2])),
                    Math.max(0, drill.veinCap() - d.vein.size()), drill.veinRange(), vx, vy, vz);
            d.vein.addAll(more);
        }
        return DrillRules.Stop.NONE;
    }

    /**
     * Breaks a block as this player does by hand, with the drill's bit instead of what they hold: the break event (null
     * when it is refused: nothing happened), the block gone, the drop event with what a plain netherite pickaxe gets
     * from it, and everything dropped meanwhile. Returns all of it; nothing is left in the world.
     */
    private List<ItemStack> breakAs(Player driver, Block b) {
        if (capturing != null) return null;   // (never nested)
        List<ItemStack> base = new ArrayList<>(b.getDrops(pick, driver));
        BlockState before = b.getState();
        Material type = b.getType();
        List<ItemStack> out = new ArrayList<>();
        capturing = out;
        try {
            BlockBreakEvent ev = new BlockBreakEvent(b, driver);
            Bukkit.getPluginManager().callEvent(ev);
            if (ev.isCancelled()) return null;
            b.setType(Material.AIR, true);
            if (ev.isDropItems() && !base.isEmpty()) {
                Location at = b.getLocation().add(0.5, 0.5, 0.5);
                List<Item> items = new ArrayList<>();
                for (ItemStack it : base) {
                    Item e = b.getWorld().createEntity(at, Item.class);   // never added to the world
                    e.setItemStack(it);
                    items.add(e);
                }
                BlockDropItemEvent drops = new BlockDropItemEvent(b, before, driver, items);
                Bukkit.getPluginManager().callEvent(drops);
                if (!drops.isCancelled()) for (Item e : drops.getItems()) out.add(e.getItemStack());
            }
            int xp = oreXp(type) + Math.max(0, ev.getExpToDrop());
            if (xp > 0) driver.giveExp(xp, true);
            return out;
        } finally {
            capturing = null;
        }
    }

    /** An item spawned while the drill breaks a block (a find a plugin drops there, something that fell off): into the hold instead. */
    void onItemSpawn(ItemSpawnEvent e) {
        if (capturing == null) return;
        capturing.add(e.getEntity().getItemStack());
        e.setCancelled(true);
    }

    /** The experience a block gives a pickaxe without silk touch (vanilla's ranges). */
    private static int oreXp(Material m) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (Tag.COAL_ORES.isTagged(m)) return r.nextInt(0, 3);
        if (Tag.DIAMOND_ORES.isTagged(m) || Tag.EMERALD_ORES.isTagged(m)) return r.nextInt(3, 8);
        if (Tag.LAPIS_ORES.isTagged(m) || m == Material.NETHER_QUARTZ_ORE) return r.nextInt(2, 6);
        if (Tag.REDSTONE_ORES.isTagged(m)) return r.nextInt(1, 6);
        if (m == Material.NETHER_GOLD_ORE) return r.nextInt(0, 2);
        return 0;
    }

    /** May the driver dig this layer (the costly question: asked once for a layer, again every two seconds)? */
    private DrillRules.Stop asked(LiveVehicle v, State d, Player driver, DrillRules.Plan plan, WorldCells cells, long now) {
        String key = plan.heading() + ":" + plan.layer() + ":" + plan.across() + ":" + plan.floor() + ":" + plan.slope();
        if (key.equals(d.asked) && now - d.askedAt < 40) return d.askedStop;
        d.asked = key;
        d.askedAt = now;
        d.askedStop = DrillRules.Stop.NONE;
        for (int[] c : plan.face()) {
            if (cells.at(c[0], c[1], c[2]) != DrillRules.Cell.SOLID) continue;
            if (tools.mayChange(driver, v.world.getBlockAt(c[0], c[1], c[2])) != ToolRules.Verdict.OK) {
                d.askedStop = DrillRules.Stop.DENIED;
                break;
            }
        }
        return d.askedStop;
    }

    private void say(State d, Player p, DrillRules.Stop stop, DrillRules.Plan plan, long now) {
        String key = stop + (plan == null ? "" : ":" + plan.heading() + ":" + plan.layer() + ":" + plan.across());
        if (key.equals(d.said) && now - d.saidAt < 20 * 30) return;
        d.said = key;
        d.saidAt = now;
        String why = "vehicle-drill.stop-" + stop.name().toLowerCase(java.util.Locale.ROOT);
        HudModule.flash(p, Lang.mm(why));
        p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 0.6f, 1.5f);
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 0.5f, 0.7f);
    }

    /** "터널 드릴 · ↗ 오르막 · 짐칸 62%" on the driver's action bar, while nothing else was just said. */
    private void status(LiveVehicle v, VehicleTools.State ts, State d, Player p, long now, boolean changedNow) {
        if (now - d.saidAt < 60) return;
        if (v.seatSince != null && v.seatSince.length > 0 && now - v.seatSince[0] < 100) return;   // (the keys shown on getting in stay a while)
        VehicleToolSpec.Tool t = ts.tool();
        int used = v.cargoUsed(), slots = v.spec.cargo().slots();
        int fill = DrillRules.fill(used, slots, module.loadWeight(v), module.payload(v));
        String text = t == null || t.kind() != VehicleToolSpec.Kind.DRILL
                ? Lang.raw("vehicle-drill.status-off", "tool", t == null ? ts.spec.base() : t.name(), "fill", fill)
                : Lang.raw("vehicle-drill.status", "tool", t.name(), "dir", Lang.raw(dirKey(d.slope)), "fill", fill);
        if (!changedNow && text.equals(d.status) && now - d.statusAt < 20) return;
        d.status = text;
        d.statusAt = now;
        HudModule.flash(p, Text.mm(text), 1600);
    }

    private static String dirKey(DrillRules.Slope slope) {
        return "vehicle-drill.dir-" + slope.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The frame of the layer's face, drawn for the driver only: green when it will be mined, red when the drill stops before it. */
    private void outline(Player p, DrillRules.Plan plan, boolean ok) {
        int minA = Integer.MAX_VALUE, maxA = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        boolean x = plan.heading().alongX();
        for (int[] c : plan.face()) {
            int a = x ? c[2] : c[0];
            minA = Math.min(minA, a);
            maxA = Math.max(maxA, a + 1);
            minY = Math.min(minY, c[1]);
            maxY = Math.max(maxY, c[1] + 1);
        }
        double at = plan.heading().sign() > 0 ? plan.layer() - 0.06 : plan.layer() + 1.06;
        Particle.DustOptions dust = new Particle.DustOptions(ok ? Color.fromRGB(0x55ff66) : Color.fromRGB(0xff4040), 0.8f);
        for (double a = minA; a <= maxA + 1e-6; a += 0.5) {
            dot(p, x, at, a, minY, dust);
            dot(p, x, at, a, maxY, dust);
        }
        for (double y = minY + 0.5; y <= maxY - 0.5 + 1e-6; y += 0.5) {
            dot(p, x, at, minA, y, dust);
            dot(p, x, at, maxA, y, dust);
        }
    }

    private static void dot(Player p, boolean alongX, double layer, double across, double y, Particle.DustOptions dust) {
        p.spawnParticle(Particle.DUST, alongX ? layer : across, y, alongX ? across : layer, 1, 0, 0, 0, 0, dust);
    }

    /** The world for {@link DrillRules}: this tick's blocks. */
    static final class WorldCells implements DrillRules.Cells {
        private final World world;
        private final Map<Long, DrillRules.Cell> seen = new HashMap<>();

        WorldCells(World world) {
            this.world = world;
        }

        @Override
        public DrillRules.Cell at(int x, int y, int z) {
            if (y >= world.getMaxHeight()) return DrillRules.Cell.AIR;
            if (y < world.getMinHeight()) return DrillRules.Cell.FIXED;
            if (!world.isChunkLoaded(x >> 4, z >> 4)) return DrillRules.Cell.UNLOADED;
            Block b = world.getBlockAt(x, y, z);
            Material m = b.getType();   // (not cached: the drill changes blocks as it reads them)
            if (m.isAir()) return DrillRules.Cell.AIR;
            if (m == Material.LAVA) return DrillRules.Cell.LAVA;
            if (m == Material.WATER || m == Material.BUBBLE_COLUMN || m == Material.KELP || m == Material.KELP_PLANT || m == Material.SEAGRASS
                    || m == Material.TALL_SEAGRASS || (b.getBlockData() instanceof Waterlogged w && w.isWaterlogged())) return DrillRules.Cell.WATER;
            if (m.getHardness() < 0 || b.getState(false) instanceof TileState) return DrillRules.Cell.FIXED;
            return DrillRules.Cell.SOLID;
        }

        @Override
        public boolean floor(int x, int y, int z) {
            if (y >= world.getMaxHeight()) return false;
            if (y < world.getMinHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) return true;
            return !world.getBlockAt(x, y, z).isPassable();
        }
    }

    // ------------------------------------------------------------------------------------------
    // 부품
    // ------------------------------------------------------------------------------------------

    /** An item's kind for the 선별기: a custom item's id, else its material ("minecraft:cobblestone"). */
    static String kind(ItemStack it) {
        if (it.hasItemMeta()) {
            String id = it.getPersistentDataContainer().get(CustomItem.idKey(), PersistentDataType.STRING);
            if (id != null) return id;
        }
        return it.getType().getKey().toString();
    }

    /** An untouched vanilla item's kind, or null (a custom, renamed or marked item: the 압축기 and the 용광로 leave it). */
    static String plain(ItemStack it) {
        return it.hasItemMeta() ? null : it.getType().getKey().toString();
    }

    private static ItemStack make(String kind) {
        Material m = Material.matchMaterial(kind);
        return m == null ? null : new ItemStack(m);
    }

    private VehiclePartStore.Part active(long vehicle, VehicleToolSpec spec, VehicleToolSpec.ModuleKind kind) {
        Map<String, VehiclePartStore.Part> mine = parts.get(vehicle);
        if (mine == null) return null;
        for (VehicleToolSpec.Module m : spec.modules()) {
            VehiclePartStore.Part p = mine.get(m.id());
            if (m.kind() == kind && p != null && p.active()) return p;
        }
        return null;
    }

    private static VehicleToolSpec.Module module(VehicleToolSpec spec, VehicleToolSpec.ModuleKind kind) {
        for (VehicleToolSpec.Module m : spec.modules()) if (m.kind() == kind) return m;
        return null;
    }

    /** The kinds the vehicle's 선별기 throws away now (none without one, or while it is off). */
    private Set<String> thrown(LiveVehicle v) {
        VehiclePartStore.Part p = v.tool == null ? null : active(v.id, v.tool.spec, VehicleToolSpec.ModuleKind.FILTER);
        return p == null ? Set.of() : list(p.settings());
    }

    private static Set<String> list(String settings) {
        Set<String> out = new LinkedHashSet<>();
        if (settings != null) for (String s : settings.split(",")) if (!s.isBlank()) out.add(s.trim());
        return out;
    }

    /** The 용광로 smelts one item every so often, the 압축기 presses what the hold has nine of (once a second). */
    private void modules(LiveVehicle v, VehicleTools.State ts, State d, long now) {
        if (v.cargo == null || ts.spec.modules().isEmpty() || !parts.containsKey(v.id)) return;
        boolean changed = false;
        VehiclePartStore.Part furnace = active(v.id, ts.spec, VehicleToolSpec.ModuleKind.FURNACE);
        if (furnace != null && now - d.furnaceAt >= module(ts.spec, VehicleToolSpec.ModuleKind.FURNACE).ticks()) {
            d.furnaceAt = now;
            if (DrillRules.smelt(v.cargo, VehicleDrill::plain, DrillRules.SMELT, VehicleDrill::make, VehicleTools.STACKS)) {
                changed = true;
                v.world.spawnParticle(Particle.SMOKE, v.st.x, v.st.y + v.spec.height() + 0.6, v.st.z, 3, 0.1, 0.1, 0.1, 0.01);
            }
        }
        if (now - d.pressAt >= 20 && active(v.id, ts.spec, VehicleToolSpec.ModuleKind.PRESS) != null) {
            d.pressAt = now;
            changed |= DrillRules.press(v.cargo, VehicleDrill::plain, DrillRules.PRESS, furnace != null ? DrillRules.SMELT.keySet() : Set.of(),
                    VehicleDrill::make, VehicleTools.STACKS);
        }
        if (changed) module.toolCargo(v);
    }

    /**
     * A right-click on the vehicle with one of its 부품 in hand (by someone who may drive it): installed, the item used
     * up. True when the click was this (installed or refused with a message).
     */
    boolean install(LiveVehicle v, Player p, ItemStack hand) {
        if (v.tool == null || v.tool.spec.modules().isEmpty() || hand == null || hand.isEmpty()) return false;
        CustomItem item = plugin.content().itemOf(hand).orElse(null);
        if (item == null) return false;
        VehicleToolSpec.Module m = null;
        for (VehicleToolSpec.Module x : v.tool.spec.modules()) if (x.item().equals(item.key())) m = x;
        if (m == null) return false;
        Map<String, VehiclePartStore.Part> mine = parts.computeIfAbsent(v.id, k -> new LinkedHashMap<>());
        if (mine.containsKey(m.id())) {
            HudModule.flash(p, Lang.mm("vehicle-drill.part-have", "part", VehicleModule.label(item)));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.7f);
            return true;
        }
        hand.setAmount(hand.getAmount() - 1);
        VehiclePartStore.Part part = new VehiclePartStore.Part(m.id(), 1, true, "");
        mine.put(m.id(), part);
        store.save(v.id, part, System.currentTimeMillis());
        HudModule.flash(p, Lang.mm("vehicle-drill.part-installed", "part", VehicleModule.label(item)));
        v.world.playSound(new Location(v.world, v.st.x, v.st.y + 1, v.st.z), Sound.BLOCK_ANVIL_USE, SoundCategory.NEUTRAL, 0.5f, 1.3f);
        return true;
    }

    /** The vehicle went back into an item in its owner's hands: its 부품 come out as items too (kept in it if they are away). */
    void pickedUp(long vehicle, VehicleToolSpec spec, Player owner) {
        Map<String, VehiclePartStore.Part> mine = parts.get(vehicle);
        if (mine == null || spec == null || owner == null || !owner.isOnline()) return;
        for (String id : List.copyOf(mine.keySet())) giveBack(vehicle, spec, id, owner);
    }

    private void giveBack(long vehicle, VehicleToolSpec spec, String id, Player to) {
        Map<String, VehiclePartStore.Part> mine = parts.get(vehicle);
        if (mine == null || mine.remove(id) == null) return;
        if (mine.isEmpty()) parts.remove(vehicle);
        store.delete(vehicle, id);
        VehicleToolSpec.Module m = spec.module(id);
        CustomItem item = m == null ? null : plugin.content().item(m.item()).orElse(null);
        if (item == null) return;
        for (ItemStack left : to.getInventory().addItem(item.create(1)).values()) to.getWorld().dropItem(to.getLocation(), left);
    }

    /** The vehicle's spec for its tools, or null. */
    private static VehicleToolSpec spec(LiveVehicle v) {
        return v.tool == null ? null : v.tool.spec;
    }

    // ------------------------------------------------------------------------------------------
    // The driver's menu (F)
    // ------------------------------------------------------------------------------------------

    static final class Menu implements InventoryHolder {
        final long vehicle;
        Inventory inventory;

        Menu(long vehicle) {
            this.vehicle = vehicle;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private static final int[] TILES = {2, 4, 6};
    private static final int LIST = 9, HELP = 22;

    /** The driver pressed F: the 부품 menu, if this vehicle takes any. True when it opened. */
    boolean open(LiveVehicle v, Player p) {
        VehicleToolSpec spec = spec(v);
        if (spec == null || spec.modules().isEmpty()) return false;
        Menu menu = new Menu(v.id);
        menu.inventory = Bukkit.createInventory(menu, 27, Lang.mm("vehicle-drill.menu-title"));
        draw(v, menu.inventory);
        p.openInventory(menu.inventory);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.2f);
        return true;
    }

    private void draw(LiveVehicle v, Inventory inv) {
        VehicleToolSpec spec = spec(v);
        inv.clear();
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        pane.editMeta(m -> m.setHideTooltip(true));
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);
        Map<String, VehiclePartStore.Part> mine = parts.getOrDefault(v.id, Map.of());
        for (int i = 0; i < spec.modules().size() && i < TILES.length; i++) {
            VehicleToolSpec.Module m = spec.modules().get(i);
            CustomItem item = plugin.content().item(m.item()).orElse(null);
            VehiclePartStore.Part part = mine.get(m.id());
            String name = item == null ? m.id() : VehicleModule.label(item);
            ItemStack tile;
            if (part == null) {
                tile = new ItemStack(Material.LIGHT_GRAY_STAINED_GLASS_PANE);
                tile.editMeta(meta -> {
                    meta.itemName(Lang.item("vehicle-drill.menu-none", "part", name));
                    meta.lore(Lang.items("vehicle-drill.menu-none-lore"));
                });
            } else {
                tile = item == null ? new ItemStack(Material.PAPER) : item.create(1);
                tile.editMeta(meta -> {
                    meta.itemName(Lang.item(part.active() ? "vehicle-drill.menu-running" : "vehicle-drill.menu-stopped", "part", name));
                    meta.lore(Lang.items("vehicle-drill.menu-part-lore"));
                    meta.setEnchantmentGlintOverride(part.active());
                });
            }
            inv.setItem(TILES[i], tile);
        }
        VehicleToolSpec.Module filter = module(spec, VehicleToolSpec.ModuleKind.FILTER);
        VehiclePartStore.Part fp = filter == null ? null : mine.get(filter.id());
        if (fp != null) {
            List<String> kinds = List.copyOf(list(fp.settings()));
            for (int i = 0; i < filter.slots(); i++) {
                ItemStack slot;
                if (i < kinds.size()) {
                    slot = shown(kinds.get(i));
                    slot.editMeta(meta -> meta.lore(Lang.items("vehicle-drill.menu-thrown-lore")));
                } else {
                    slot = new ItemStack(Material.WHITE_STAINED_GLASS_PANE);
                    slot.editMeta(meta -> {
                        meta.itemName(Lang.item("vehicle-drill.menu-thrown-empty"));
                        meta.lore(Lang.items("vehicle-drill.menu-thrown-empty-lore"));
                    });
                }
                inv.setItem(LIST + i, slot);
            }
        }
        ItemStack help = new ItemStack(Material.BOOK);
        help.editMeta(meta -> {
            meta.itemName(Lang.item("vehicle-drill.menu-help"));
            meta.lore(Lang.items("vehicle-drill.menu-help-lore"));
        });
        inv.setItem(HELP, help);
    }

    private ItemStack shown(String kind) {
        Material m = Material.matchMaterial(kind);
        if (m != null && m.isItem()) return new ItemStack(m);
        ItemStack custom = plugin.content().item(kind).map(c -> c.create(1)).orElse(null);
        if (custom != null) return custom;
        ItemStack unknown = new ItemStack(Material.BARRIER);
        unknown.editMeta(meta -> meta.itemName(Text.item("<gray>" + kind)));
        return unknown;
    }

    /** A click with the 부품 menu open (always cancelled: nothing is ever taken out of or put into it). */
    void click(InventoryClickEvent e, Menu menu) {
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        LiveVehicle v = module.liveVehicle(menu.vehicle);
        VehicleToolSpec spec = v == null ? null : spec(v);
        if (spec == null || v.rider(0) != p) {
            p.closeInventory();
            return;
        }
        Map<String, VehiclePartStore.Part> mine = parts.getOrDefault(v.id, Map.of());
        VehicleToolSpec.Module filter = module(spec, VehicleToolSpec.ModuleKind.FILTER);
        VehiclePartStore.Part fp = filter == null ? null : mine.get(filter.id());
        long now = System.currentTimeMillis();
        if (e.getClickedInventory() == menu.inventory) {
            int slot = e.getSlot();
            for (int i = 0; i < spec.modules().size() && i < TILES.length; i++) {
                if (slot != TILES[i]) continue;
                VehicleToolSpec.Module m = spec.modules().get(i);
                VehiclePartStore.Part part = mine.get(m.id());
                if (part == null) return;
                if (e.getClick() == ClickType.SHIFT_RIGHT) {
                    giveBack(v.id, spec, m.id(), p);
                    p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_OPEN, 0.5f, 1.1f);
                } else {
                    VehiclePartStore.Part next = part.withActive(!part.active());
                    parts.get(v.id).put(m.id(), next);
                    store.save(v.id, next, now);
                    p.playSound(p.getLocation(), Sound.BLOCK_LEVER_CLICK, 0.5f, next.active() ? 1.3f : 0.9f);
                }
                draw(v, menu.inventory);
                return;
            }
            if (fp != null && slot >= LIST && slot < LIST + filter.slots()) {
                List<String> kinds = new ArrayList<>(list(fp.settings()));
                if (slot - LIST >= kinds.size()) return;
                kinds.remove(slot - LIST);
                saveList(v.id, fp, kinds, now);
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 0.9f);
                draw(v, menu.inventory);
            }
            return;
        }
        // their own inventory: this kind onto the 선별기's list
        ItemStack it = e.getCurrentItem();
        if (fp == null || it == null || it.isEmpty()) return;
        List<String> kinds = new ArrayList<>(list(fp.settings()));
        String kind = kind(it);
        if (kinds.contains(kind)) return;
        if (kinds.size() >= filter.slots()) {
            HudModule.flash(p, Lang.mm("vehicle-drill.filter-full", "count", filter.slots()));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.7f);
            return;
        }
        kinds.add(kind);
        saveList(v.id, fp, kinds, now);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.3f);
        draw(v, menu.inventory);
    }

    private void saveList(long vehicle, VehiclePartStore.Part part, List<String> kinds, long now) {
        VehiclePartStore.Part next = part.withSettings(String.join(",", kinds));
        parts.get(vehicle).put(part.id(), next);
        store.save(vehicle, next, now);
    }
}
