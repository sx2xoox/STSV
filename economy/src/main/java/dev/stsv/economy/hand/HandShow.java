package dev.stsv.economy.hand;

import dev.stsv.core.furniture.Furniture;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.economy.staff.StaffModule;
import dev.stsv.economy.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The 일꾼 as players near them see them (nothing is shown, nothing moves, where nobody is near; all of it is never saved).
 *
 * <p>A worker comes out of its 숙소's door when its 휴게시간 ends and walks to its work: the farmer to the nearest ripe plant of
 * its filter (and takes it for real, at its pace: {@link HandModule#harvestLive}), the fisher to its bank (a folding chair, two
 * rods in their rests, a cooler, a float on the water, the lines hanging from the rod tips; a bite pulls the float under, splashes
 * and the fish flies into its pail), the miner into its
 * 갱도 입구 (picks and dust at the mouth; about every minute it comes out with a sack of ore for the 광차). When it tires it goes
 * to its 창고, then in over the porch to its own bunk and lies down on it (the 숙소 is open at the front: it can be seen there),
 * the chimney smokes, "휴게시간 0:42" stands over the roof. When its rest ends it gets up and walks out to work again.
 */
final class HandShow {

    /** a player this near sees the workers (blocks) */
    static final double SHOW = 48;
    /** blocks a step (a step every other tick: a walk of about 4.3 blocks a second) */
    static final double STEP = 0.43;
    /** a miner stays in the shaft so long between sacks (show ticks: 10 a second) */
    static final int SHAFT = 520;
    /**
     * Each job's bunk in the 숙소 (drawn px, see hand_gear.DORM_BEDS: local u - 32): its middle across. The feet lie at
     * {@link #BED_FEET}, the body on the mattress (top {@code DORM_MATTRESS} 19) at {@link #BED_Y}, the head toward the back wall.
     */
    private static final Map<String, Double> BEDS = Map.of(HandModule.MINE, -11.0, HandModule.FISH, 16.0, HandModule.FARM, 43.0);
    private static final double BED_FEET = 20, BED_Y = 21.5, DECK = 7;

    // The fishing lines (EM: "낚시꾼 낚시줄이 없는데"). The held rod's tip from the seated fisher's feet (blocks, along its
    // facing): tools/assetgen/models/bus_hold.py's hand chain (seated, the arm 36 degrees forward) with hand_rod's
    // thirdperson_righthand transform, the tip (8, 32, 8); a slim arm's shoulder sits half a pixel lower.
    private static final double TIP_RIGHT = 0.352, TIP_UP = 2.001, TIP_UP_SLIM = 1.972, TIP_FWD = 1.373;
    /** a rested rod's tip from its rest's spot (hand_rod_stand: the rod lies at 45 degrees, its tip at (8, 31.5, 8)) */
    private static final double REST_TIP_UP = 1.543, REST_TIP_FWD = 1.028;
    /** the float's top from its display's place (hand_bobber's tip 6 px over its floor, the floor half a block down) */
    private static final double FLOAT_TOP = 0.375 - 0.5;
    /** the seat display carries the fisher this high, a rider hangs 0.6 under it (a player's vehicle attachment) */
    private static final double SEAT_UP = 0.42, RIDER = 0.6;
    /** the water's top block can be these too */
    private static final java.util.Set<Material> WATERS = java.util.EnumSet.of(Material.WATER, Material.SEAGRASS,
            Material.TALL_SEAGRASS, Material.KELP, Material.KELP_PLANT, Material.BUBBLE_COLUMN);
    /** strands in a line: the held rod's to its float, a rested rod's into the water */
    private static final int LINE_PIECES = 4, REST_PIECES = 3;

    enum Mode { HOME, OUT, WORK, SHAFT, CARRY, DUMP, BACK, IN, IDLE }

    /** A fish (or a sack's ore) flying in an arc. */
    private static final class Flight {
        ItemDisplay item;
        Location from, to;
        int step, steps;
        double height;
        boolean splash;
    }

    /** A worker seen: its body, its seat and props, where it walks. */
    private final class Actor {
        final long id;
        Mannequin body;
        ItemDisplay seat;
        final List<Entity> props = new ArrayList<>();
        ItemDisplay bobber;
        Location bob;
        /** the held rod's line: its strands are placed from lineAt by their transformations; the ends it hangs from now */
        final List<ItemDisplay> line = new ArrayList<>();
        Location lineAt;
        Vector lineHigh, lineLow;
        /** a slim-armed skin: the rod is held half a pixel lower */
        boolean slim;
        Mode mode = Mode.HOME;
        Location pos, goal;
        Runnable arrive;
        HandFarm.Target target;
        int wait, timer, look;
        boolean carrying;
        /** lying in its bunk */
        boolean asleep;
        /** walks on the 숙소's deck: its height is the goal's, not the ground's */
        boolean flat;
        final ArrayDeque<Object[]> catches = new ArrayDeque<>();
        final Map<String, Long> sack = new LinkedHashMap<>();

        Actor(long id) {
            this.id = id;
        }
    }

    private final HandModule m;
    private final Map<Long, Actor> actors = new HashMap<>();
    private final Map<UUID, TextDisplay> labels = new HashMap<>();
    private final Map<UUID, String> labelText = new HashMap<>();
    private final List<Flight> flights = new ArrayList<>();
    private int ticks;

    HandShow(HandModule m) {
        this.m = m;
    }

    // ------------------------------------------------------------------------------------------ the module's calls

    /** The first corner of a 범위 being marked: a column of light over the block (to that player, a few seconds). */
    void corner(Player p, Block b) {
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(0xffc247), 1.2f);
        int[] left = {12};
        Bukkit.getScheduler().runTaskTimer(m.eco(), task -> {
            if (!p.isOnline() || left[0]-- <= 0) {
                task.cancel();
                return;
            }
            for (double y = 1.05; y < 3.2; y += 0.25) p.spawnParticle(Particle.DUST, b.getX() + 0.5, b.getY() + y, b.getZ() + 0.5, 1, 0, 0, 0, 0, dust);
        }, 0, 10);
    }

    /** The edges of 범위 drawn with light on the ground of their first corner (to that player, so many seconds). */
    void border(Player p, List<HandStore.Zone> zones, int seconds) {
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(0x7ec85c), 1.0f);
        List<HandStore.Zone> list = List.copyOf(zones);
        int[] left = {seconds * 2};
        Bukkit.getScheduler().runTaskTimer(m.eco(), task -> {
            if (!p.isOnline() || left[0]-- <= 0) {
                task.cancel();
                return;
            }
            int budget = 900;
            for (HandStore.Zone z : list) {
                if (!z.world.equals(p.getWorld().getName())) continue;
                double x1 = z.x1, x2 = z.x2 + 1, z1 = z.z1, z2 = z.z2 + 1, y = z.y1 + 2.1;
                double edge = 2 * ((x2 - x1) + (z2 - z1));
                double step = Math.max(0.5, edge / Math.max(40, budget / Math.max(1, list.size())));
                for (double t = x1; t <= x2; t += step) {
                    p.spawnParticle(Particle.DUST, t, y, z1, 1, 0, 0, 0, 0, dust);
                    p.spawnParticle(Particle.DUST, t, y, z2, 1, 0, 0, 0, 0, dust);
                }
                for (double t = z1; t <= z2; t += step) {
                    p.spawnParticle(Particle.DUST, x1, y, t, 1, 0, 0, 0, 0, dust);
                    p.spawnParticle(Particle.DUST, x2, y, t, 1, 0, 0, 0, 0, dust);
                }
                for (double[] c : new double[][]{{x1, z1}, {x1, z2}, {x2, z1}, {x2, z2}}) {
                    for (double dy = 0; dy < 1.6; dy += 0.3) p.spawnParticle(Particle.DUST, c[0], y + dy, c[1], 1, 0, 0, 0, 0, dust);
                }
            }
        }, 0, 10);
    }

    /** Is this farm worker's actor at work (it takes the loaded plants then, not the clock)? */
    boolean farming(HandStore.Worker w) {
        Actor a = actors.get(w.id);
        return a != null && a.body != null && a.body.isValid() && (a.mode == Mode.WORK || a.mode == Mode.OUT);
    }

    /** A fish caught (index: its rarity; -1 let go): shown if the fisher is seen. */
    void caught(HandStore.Worker w, ItemStack fish, int index) {
        Actor a = actors.get(w.id);
        if (a == null || a.mode != Mode.WORK || a.catches.size() >= 4) return;
        a.catches.add(new Object[]{fish.clone(), index});
    }

    /** Ores put in the 광차: the next sack carries them. */
    void mined(HandStore.Worker w, Map<String, Long> got) {
        Actor a = actors.get(w.id);
        if (a == null) return;
        got.forEach((k, v) -> a.sack.merge(k, v, Long::sum));
    }

    /** Its label shows a new level. */
    void relabel(HandStore.Worker w) {
        Actor a = actors.get(w.id);
        if (a != null && a.body != null && a.body.isValid()) a.body.customName(Text.mm(label(w)));
    }

    /** Takes a worker's actor away (it comes again as it should be). */
    void forget(HandStore.Worker w) {
        Actor a = actors.remove(w.id);
        if (a != null) clear(a);
    }

    void dormGone(UUID dorm) {
        TextDisplay t = labels.remove(dorm);
        if (t != null && t.isValid()) t.remove();
        labelText.remove(dorm);
    }

    void hideAll() {
        for (Actor a : actors.values()) clear(a);
        actors.clear();
        for (TextDisplay t : labels.values()) if (t.isValid()) t.remove();
        labels.clear();
        labelText.clear();
        for (Flight f : flights) if (f.item != null && f.item.isValid()) f.item.remove();
        flights.clear();
    }

    private void clear(Actor a) {
        if (a.body != null && a.body.isValid()) a.body.remove();
        if (a.seat != null && a.seat.isValid()) a.seat.remove();
        for (Entity e : a.props) if (e.isValid()) e.remove();
        a.props.clear();
        a.body = null;
        a.seat = null;
        a.bobber = null;
        a.line.clear();
        a.lineAt = null;
        a.asleep = false;
        a.flat = false;
    }

    // ------------------------------------------------------------------------------------------ every other tick

    void tick(long now) {
        ticks++;
        Map<UUID, List<HandStore.Worker>> byDorm = new HashMap<>();
        for (HandStore.Worker w : m.store().workers()) {
            HandStore.Dorm d = m.store().dorm(w.dorm);
            if (d != null) byDorm.computeIfAbsent(d.id(), k -> new ArrayList<>()).add(w);
            Actor a = actors.get(w.id);
            if (d == null || !seen(w, d)) {
                if (a != null) {
                    clear(a);
                    actors.remove(w.id);
                }
                continue;
            }
            if (a == null) actors.put(w.id, a = new Actor(w.id));
            try {
                step(w, d, a, now);
            } catch (RuntimeException e) {
                m.eco().getLogger().warning("[일꾼] 모습 " + w.id + ": " + e);
                clear(a);
                actors.remove(w.id);
            }
        }
        actors.keySet().removeIf(id -> {
            if (m.store().worker(id) != null) return false;
            clear(actors.get(id));
            return true;
        });
        for (HandStore.Dorm d : m.store().dorms()) dorm(d, byDorm.getOrDefault(d.id(), List.of()), now);
        flights();
    }

    /** A player near the 숙소 or the worker's work, the 숙소's chunk loaded. */
    private boolean seen(HandStore.Worker w, HandStore.Dorm d) {
        World world = Bukkit.getWorld(d.world());
        if (world == null || !world.isChunkLoaded(d.x() >> 4, d.z() >> 4)) return false;
        double r2 = SHOW * SHOW;
        for (Player p : world.getPlayers()) {
            Location l = p.getLocation();
            if (sq(l.getX() - d.x()) + sq(l.getZ() - d.z()) <= r2) return true;
            if (w.water != null && sq(l.getX() - w.water.sx()) + sq(l.getZ() - w.water.sz()) <= r2) return true;
            for (HandStore.Zone z : w.zones) {
                if (z.world.equals(world.getName()) && l.getX() >= z.x1 - SHOW && l.getX() <= z.x2 + SHOW && l.getZ() >= z.z1 - SHOW
                        && l.getZ() <= z.z2 + SHOW) return true;
            }
        }
        return false;
    }

    private static double sq(double v) {
        return v * v;
    }

    // ------------------------------------------------------------------------------------------ the 숙소

    /** A point of the 숙소's model (pixels, its front to the north) in the world: as the furniture's own (yaw 0 faces south). */
    static Location point(World w, HandStore.Dorm d, double px, double py, double pz) {
        double x = (px - 8) / 16.0, y = (py - 8) / 16.0, z = (pz - 8) / 16.0;
        double r = Math.toRadians(d.yaw());
        double mx = -x, mz = -z;
        Location at = new Location(w, d.x() + 0.5 + mx * Math.cos(r) - mz * Math.sin(r), d.y() + 0.5 + y, d.z() + 0.5 + mx * Math.sin(r) + mz * Math.cos(r));
        at.setYaw(d.yaw());
        return at;
    }

    /** Outside, before the step up to the porch, facing out. */
    private static Location door(World w, HandStore.Dorm d) {
        Location at = point(w, d, 16, 0, -40);
        at.setY(d.y());
        return at;
    }

    /** On the porch, just inside. */
    private static Location porch(World w, HandStore.Dorm d) {
        return point(w, d, 16, DECK, -20);
    }

    /** On the deck at the foot of its bunk, facing out. */
    private static Location bedside(World w, HandStore.Dorm d, HandStore.Worker x) {
        return point(w, d, BEDS.getOrDefault(x.job, 16.0), DECK, 10);
    }

    private void dorm(HandStore.Dorm d, List<HandStore.Worker> in, long now) {
        World w = Bukkit.getWorld(d.world());
        boolean near = false;
        if (w != null && w.isChunkLoaded(d.x() >> 4, d.z() >> 4)) {
            for (Player p : w.getPlayers()) {
                Location l = p.getLocation();
                if (sq(l.getX() - d.x()) + sq(l.getZ() - d.z()) <= SHOW * SHOW) {
                    near = true;
                    break;
                }
            }
        }
        List<HandStore.Worker> resting = new ArrayList<>();
        for (HandStore.Worker x : in) {
            Actor a = actors.get(x.id);
            if (x.resting && (a == null || a.mode == Mode.HOME)) resting.add(x);
        }
        if (!near || resting.isEmpty()) {
            dormGoneLabel(d.id());
            return;
        }
        if (ticks % 8 == 0) {
            Location chimney = point(w, d, -34, 81, 36);
            w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, chimney, 0, 0.02, 0.07, 0.01, 1.0);
        }
        StringBuilder text = new StringBuilder();
        for (HandStore.Worker x : resting) {
            if (!text.isEmpty()) text.append('\n');
            String time = HandModule.clock(x.restUntil - now);
            text.append(resting.size() == 1 ? Lang.raw("hand.dorm-label", "time", time) : Lang.raw("hand.dorm-label-many", "name", x.name, "time", time));
        }
        TextDisplay t = labels.get(d.id());
        if (t == null || !t.isValid()) {
            Location at = point(w, d, 16, 88, 16);
            t = w.spawn(at, TextDisplay.class, x -> {
                x.setPersistent(false);
                x.setBillboard(Display.Billboard.CENTER);
                x.setShadowed(true);
                x.setLineWidth(300);
                x.setBrightness(new Display.Brightness(15, 15));
                x.setBackgroundColor(Color.fromARGB(100, 0, 0, 0));
                x.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.7f), new Quaternionf()));
            });
            labels.put(d.id(), t);
            labelText.remove(d.id());
        }
        String s = text.toString();
        if (!s.equals(labelText.get(d.id()))) {
            t.text(Text.mm(s));
            labelText.put(d.id(), s);
        }
    }

    private void dormGoneLabel(UUID id) {
        TextDisplay t = labels.remove(id);
        if (t != null && t.isValid()) t.remove();
        labelText.remove(id);
    }

    // ------------------------------------------------------------------------------------------ a worker's steps

    private String label(HandStore.Worker w) {
        return Lang.raw("hand.label", "name", w.name, "job", m.jobName(w), "level", w.level);
    }

    static ItemStack gear(String id) {
        if (id == null || id.isBlank()) return null;
        ItemStack it = new ItemStack(Material.PAPER);
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        it.editMeta(x -> x.setItemModel(new NamespacedKey("economy", "model/" + path)));
        return it;
    }

    private void spawnBody(HandStore.Worker w, HandSpec.Job j, Actor a, Location at) {
        a.body = StaffModule.mannequin(at, j.look(w.look), label(w), m.eco().getLogger());
        a.slim = j.look(w.look) != null && j.look(w.look).endsWith(" slim");
        dress(a, j, false);
        a.pos = at.clone();
    }

    private void dress(Actor a, HandSpec.Job j, boolean sack) {
        if (a.body == null) return;
        var eq = a.body.getEquipment();
        eq.setHelmet(gear(j.gear().hat()));
        eq.setItemInMainHand(gear(sack && !j.gear().carry().isBlank() ? j.gear().carry() : j.gear().tool()));
        eq.setItemInOffHand(gear(j.gear().off()));
        a.carrying = sack;
    }

    private void step(HandStore.Worker w, HandStore.Dorm d, Actor a, long now) {
        HandSpec.Job j = m.job(w.job);
        World world = Bukkit.getWorld(d.world());
        if (j == null || world == null) return;
        if (a.body != null && !a.body.isValid()) clear(a);
        if (a.body == null && a.mode != Mode.HOME && a.mode != Mode.SHAFT) a.mode = Mode.HOME;
        String state = m.state(w);
        boolean working = !w.resting && "work".equals(state) || "wait-crop".equals(state);
        // going home: whatever it does, it packs up, takes its things to the 창고 and goes in
        if (w.resting || !working) {
            if (a.mode == Mode.HOME) {
                home(w, j, d, a, world);
                return;
            }
            if (a.mode == Mode.SHAFT) {
                emerge(w, j, a, world);
                return;
            }
            if (a.mode != Mode.CARRY && a.mode != Mode.DUMP && a.mode != Mode.BACK && a.mode != Mode.IN) {
                packUp(a, world);
                toBin(w, j, d, a, world, () -> goIn(w, a, world, d));
            }
            walk(a, world);
            return;
        }
        if (a.mode == Mode.HOME) {
            if (a.body == null) {   // just seen: it comes out of the 숙소
                spawnBody(w, j, a, door(world, d));
                a.mode = Mode.OUT;
                start(w, j, d, a, world);
                return;
            }
            // up from its bunk (or from the porch), out over the step
            Location side = bedside(world, d, w);
            if (a.asleep) world.playSound(side, Sound.BLOCK_WOOL_BREAK, 0.5f, 0.8f);
            dropBody(a);
            spawnBody(w, j, a, side);
            a.flat = true;
            a.mode = Mode.OUT;
            go(a, porch(world, d), () -> go(a, door(world, d), () -> {
                a.flat = false;
                world.playSound(door(world, d), Sound.BLOCK_WOOD_STEP, 0.6f, 1.0f);
                start(w, j, d, a, world);
            }));
            return;
        }
        switch (w.job) {
            case HandModule.FARM -> farm(w, a, world);
            case HandModule.FISH -> fish(w, j, a, world);
            case HandModule.MINE -> mine(w, j, d, a, world);
            default -> { }
        }
        walk(a, world);
    }

    /** Just out of the door (or just seen): off to its work. */
    private void start(HandStore.Worker w, HandSpec.Job j, HandStore.Dorm d, Actor a, World world) {
        switch (w.job) {
            case HandModule.FISH -> {
                if (w.water == null) return;
                Location seat = new Location(world, w.water.sx(), w.water.sy(), w.water.sz(), w.water.yaw(), 0);
                go(a, seat, () -> sitDown(w, a, world));
            }
            case HandModule.MINE -> {
                Location[] e = entrance(w, d, world);
                if (e == null) return;
                go(a, e[0], () -> go(a, e[1], () -> intoShaft(a, world, e[2])));
            }
            default -> a.mode = Mode.WORK;
        }
    }

    // ------------------------------------------------------------------------------------------ walking

    private void go(Actor a, Location to, Runnable then) {
        a.goal = to.clone();
        a.arrive = then;
        if (a.mode == Mode.HOME || a.mode == Mode.WORK || a.mode == Mode.IDLE) a.mode = Mode.OUT;
    }

    /** A step toward the goal, on the ground; at the goal its arrival runs. */
    private void walk(Actor a, World world) {
        if (a.body == null || a.goal == null) return;
        Location at = a.pos == null ? a.body.getLocation() : a.pos;
        Vector to = a.goal.toVector().subtract(at.toVector());
        to.setY(0);
        double d = to.length();
        if (d <= STEP) {
            Location end = a.goal.clone();
            if (!end.getWorld().equals(world)) return;
            a.pos = end;
            a.body.teleport(end);
            a.goal = null;
            Runnable then = a.arrive;
            a.arrive = null;
            if (then != null) then.run();
            return;
        }
        to.multiply(STEP / d);
        Location next = at.clone().add(to);
        next.setY(a.flat ? a.goal.getY() : ground(world, next.getX(), at.getY(), next.getZ()));
        next.setYaw((float) Math.toDegrees(Math.atan2(-to.getX(), to.getZ())));
        next.setPitch(0);
        a.pos = next;
        a.body.teleport(next);
    }

    /** The ground's height under x, z near y (a step up or a few down), or y. */
    static double ground(World w, double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), top = (int) Math.floor(y + 1.25);
        if (!w.isChunkLoaded(bx >> 4, bz >> 4)) return y;
        for (int fy = top; fy >= top - 5; fy--) {
            Block feet = w.getBlockAt(bx, fy, bz), below = feet.getRelative(0, -1, 0);
            if (!feet.isPassable() || below.isPassable() && !below.isLiquid()) continue;
            if (below.isLiquid()) return below.getY() + 0.85;
            double surface = below.getBoundingBox().getMaxY();
            return surface > below.getY() ? surface : below.getY() + 1;
        }
        return y;
    }

    // ------------------------------------------------------------------------------------------ going home

    private void packUp(Actor a, World world) {
        if (a.seat != null && a.seat.isValid()) {
            a.seat.eject();
            a.seat.remove();
        }
        a.seat = null;
        if (!a.props.isEmpty()) {
            if (a.body != null) world.playSound(a.body.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.6f, 0.9f);
            for (Entity e : a.props) if (e.isValid()) e.remove();
            a.props.clear();
        }
        a.bobber = null;
        a.line.clear();
        a.lineAt = null;
        a.catches.clear();
        if (a.body != null && a.pos != null) a.body.teleport(a.pos);
    }

    /** To the 창고 (its things go in), then `then`. */
    private void toBin(HandStore.Worker w, HandSpec.Job j, HandStore.Dorm d, Actor a, World world, Runnable then) {
        a.mode = Mode.CARRY;
        HandStore.Bin b = m.binNear(d, w.owner, j.id());
        Location spot = b == null ? null : beside(world, b);
        if (spot == null) {
            then.run();
            return;
        }
        a.goal = spot;
        a.arrive = () -> {
            a.mode = Mode.DUMP;
            Location in = new Location(world, b.x + 0.5, b.y + 1.0, b.z + 0.5);
            face(a, in);
            if (a.body != null) a.body.swingMainHand();
            world.playSound(in, HandModule.MINE.equals(j.id()) ? Sound.BLOCK_GRAVEL_FALL : Sound.BLOCK_BARREL_OPEN, 0.7f, 1.0f);
            if (HandModule.MINE.equals(j.id())) pour(a, world, in);
            else world.spawnParticle(Particle.HAPPY_VILLAGER, in, 6, 0.3, 0.2, 0.3, 0);
            dress(a, j, false);
            then.run();
        };
    }

    /** Where to stand at a 창고: the side of it nearest the actor. */
    private Location beside(World world, HandStore.Bin b) {
        Location c = new Location(world, b.x + 0.5, b.y, b.z + 0.5);
        Furniture f = m.furniture(b.id);
        if (f != null) c = m.core().furniture().modelPoint(f, new Vector3f(16, 0, -12));
        c.setY(ground(world, c.getX(), b.y + 0.5, c.getZ()));
        return c;
    }

    /** Over the step onto the porch, to the foot of its bunk: at home (it lies down there if it rests). */
    private void goIn(HandStore.Worker w, Actor a, World world, HandStore.Dorm d) {
        a.mode = Mode.IN;
        a.goal = door(world, d);
        a.arrive = () -> {
            world.playSound(door(world, d), Sound.BLOCK_WOOD_STEP, 0.6f, 1.0f);
            a.flat = true;
            a.goal = porch(world, d);
            a.arrive = () -> {
                a.goal = bedside(world, d, w);
                a.arrive = () -> {
                    a.flat = false;
                    a.mode = Mode.HOME;
                };
            };
        };
    }

    /**
     * At home: resting, it lies in its bunk; else (its 창고 full, nothing to do) it stands at the foot of it. Seen first at
     * home, it is shown there at once.
     */
    private void home(HandStore.Worker w, HandSpec.Job j, HandStore.Dorm d, Actor a, World world) {
        if (w.resting) {
            if (a.body != null && a.asleep) return;
            boolean was = a.body != null;
            dropBody(a);
            Location feet = point(world, d, BEDS.getOrDefault(w.job, 16.0), BED_Y, BED_FEET);
            // lying with no bed, the head toward the back wall (the 숙소's yaw + 180), along the bunk. 3.201.0 gave
            // 90 - that yaw (the client's sleeping formula read from its code), but in the game (주인's screenshot,
            // 3.205.1) the body then lay a quarter turn off, across the bunk, head out to one side; this is that
            // value + 90, which lays it along the bunk with the head on the pillow
            float yaw = (float) (180 - (d.yaw() + 180.0));
            feet.setYaw(yaw);
            feet.setPitch(0);
            a.body = StaffModule.mannequin(feet, j.look(w.look), label(w), m.eco().getLogger(), x -> {
                x.setCustomNameVisible(false);
                x.setRotation(yaw, 0);
                x.setBodyYaw(yaw);
                x.setPose(Pose.SLEEPING, true);
            });
            a.pos = feet.clone();
            a.asleep = true;
            a.carrying = false;
            if (was) world.playSound(feet, Sound.BLOCK_WOOL_PLACE, 0.5f, 0.8f);
            return;
        }
        if (a.body != null && !a.asleep) return;
        if (a.asleep) world.playSound(a.body.getLocation(), Sound.BLOCK_WOOL_BREAK, 0.5f, 0.8f);
        dropBody(a);
        spawnBody(w, j, a, bedside(world, d, w));
    }

    /** Takes only its body away (it is shown again another way). */
    private static void dropBody(Actor a) {
        if (a.body != null && a.body.isValid()) a.body.remove();
        a.body = null;
        a.asleep = false;
    }

    private void face(Actor a, Location look) {
        if (a.body == null || a.pos == null) return;
        Location at = a.pos.clone();
        at.setDirection(look.toVector().subtract(at.toVector().add(new Vector(0, 1.5, 0))));
        a.pos = at;
        a.body.teleport(at);
    }

    // ------------------------------------------------------------------------------------------ 농사

    private void farm(HandStore.Worker w, Actor a, World world) {
        if (a.mode != Mode.WORK && a.mode != Mode.IDLE) return;
        if (a.goal != null) return;
        if (a.wait > 0) {
            a.wait--;
            return;
        }
        HandFarm.Field f = m.farm().field(w);
        HandFarm.Target t = m.farm().nearest(f, a.pos == null ? a.body.getLocation() : a.pos);
        if (t == null) {
            // nothing ripe: it waits by the field
            a.mode = Mode.IDLE;
            a.wait = 20;
            if (!w.zones.isEmpty() && ticks % 6 == 0 && a.pos != null) {
                HandStore.Zone z = w.zones.getFirst();
                Location mid = new Location(world, z.cx(), a.pos.getY(), z.cz());
                if (z.world.equals(world.getName()) && mid.distanceSquared(a.pos) > 9) {
                    mid.setY(ground(world, mid.getX(), z.y1 + 2, mid.getZ()));
                    a.goal = mid;
                    a.arrive = () -> a.mode = Mode.IDLE;
                }
            }
            return;
        }
        a.mode = Mode.WORK;
        Location crop = t.at(world).add(0, 0.2, 0);
        Location from = a.pos == null ? a.body.getLocation() : a.pos;
        Vector back = from.toVector().subtract(crop.toVector()).setY(0);
        if (back.lengthSquared() < 1e-4) back = new Vector(1, 0, 0);
        Location stand = crop.clone().add(back.normalize().multiply(0.75));
        stand.setY(ground(world, stand.getX(), t.y() + 0.5, stand.getZ()));
        a.target = t;
        a.goal = stand;
        a.arrive = () -> {
            face(a, crop);
            if (a.body != null) {
                a.pos.setPitch(40);
                a.body.teleport(a.pos);
            }
            a.timer = 0;
            reap(w, a);
        };
    }

    /** At the plant: takes it when its pace allows (it swings), else waits there a moment and tries again. */
    private void reap(HandStore.Worker w, Actor a) {
        HandFarm.Target t = a.target;
        if (t == null) return;
        if (!m.mayHarvest(w)) {
            if (a.timer++ > 60) {
                a.target = null;
                return;
            }
            a.goal = a.pos.clone();
            a.arrive = () -> reap(w, a);
            return;
        }
        a.target = null;
        if (m.harvestLive(w, t) && a.body != null) a.body.swingMainHand();
        a.wait = 2;
    }

    // ------------------------------------------------------------------------------------------ 낚시

    private void sitDown(HandStore.Worker w, Actor a, World world) {
        if (a.body == null || w.water == null) return;
        Location seat = new Location(world, w.water.sx(), w.water.sy(), w.water.sz(), w.water.yaw(), 0);
        double yaw = Math.toRadians(w.water.yaw());
        Vector fwd = new Vector(-Math.sin(yaw), 0, Math.cos(yaw)), right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        world.playSound(seat, Sound.ITEM_ARMOR_EQUIP_CHAIN, 0.5f, 1.3f);
        a.props.add(prop(world, seat.clone(), w.water.yaw(), "hand_chair", 1f));
        for (int side = 1; side >= -1; side -= 2) {
            Location rest = seat.clone().add(fwd.clone().multiply(0.6)).add(right.clone().multiply(0.75 * side));
            a.props.add(prop(world, rest, w.water.yaw(), "hand_rod_stand", 1f));
            // its line goes into the water a little out from the tip (none where there is no water under it)
            Location tip = rest.clone().add(fwd.clone().multiply(REST_TIP_FWD)).add(0, REST_TIP_UP, 0);
            Vector in = waterOut(world, tip, fwd);
            if (in != null) a.props.addAll(strands(world, tip, tip.toVector(), in, REST_PIECES));
        }
        a.props.add(prop(world, seat.clone().add(right.clone().multiply(-0.95)).add(fwd.clone().multiply(-0.1)), w.water.yaw() + 90, "hand_icebox", 1f));
        Block water = world.getBlockAt(w.water.x(), w.water.y(), w.water.z());
        Location bob = water.getLocation().add(0.5, 0, 0.5);
        for (int i = 1; i <= 2; i++) {
            Block further = water.getRelative((int) Math.round(fwd.getX() * i), 0, (int) Math.round(fwd.getZ() * i));
            if (further.getType() == Material.WATER) bob = further.getLocation().add(0.5, 0, 0.5);
        }
        bob.setY(water.getY() + 0.9);
        a.bob = bob.clone();
        a.bobber = prop(world, bob.clone(), w.water.yaw(), "hand_bobber", 1f);
        a.props.add(a.bobber);
        a.seat = world.spawn(seat.clone().add(0, SEAT_UP, 0), ItemDisplay.class, x -> x.setPersistent(false));
        if (!a.seat.addPassenger(a.body)) {
            a.seat.remove();
            a.seat = null;
        }
        // the held rod's line, rod tip to float (fish() keeps it on both as the float bobs and dips)
        Vector high = rodTip(a, w, seat), low = bob.toVector().add(new Vector(0, 0.5 + FLOAT_TOP, 0));
        a.lineAt = high.toLocation(world);
        a.line.addAll(strands(world, a.lineAt, high, low, LINE_PIECES));
        a.props.addAll(a.line);
        a.lineHigh = high;
        a.lineLow = low;
        a.body.setRotation(w.water.yaw(), 10);
        a.mode = Mode.WORK;
        a.timer = 0;
        world.playSound(bob, Sound.ENTITY_FISHING_BOBBER_THROW, 0.6f, 1.0f);
    }

    /**
     * Where the held rod's tip is: from where the fisher sits (its own place once it rides the seat, else the seat's),
     * facing the water. Null while it neither rides nor has a seat to go by.
     */
    private Vector rodTip(Actor a, HandStore.Worker w, Location seat) {
        Location feet;
        if (a.body != null && a.body.isInsideVehicle()) feet = a.body.getLocation();
        else if (seat != null) feet = seat.clone().add(0, SEAT_UP - RIDER, 0);
        else if (a.seat != null && a.seat.isValid()) feet = a.seat.getLocation().add(0, -RIDER, 0);
        else return null;
        double yaw = Math.toRadians(w.water.yaw());
        Vector fwd = new Vector(-Math.sin(yaw), 0, Math.cos(yaw)), right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        return feet.toVector().add(right.multiply(TIP_RIGHT)).add(fwd.multiply(TIP_FWD)).add(new Vector(0, a.slim ? TIP_UP_SLIM : TIP_UP, 0));
    }

    /** Where a rested rod's line goes into the water: a block or half a block out from its tip, on the water's top. */
    private static Vector waterOut(World world, Location tip, Vector fwd) {
        for (double out : new double[]{1.2, 0.6}) {
            Location at = tip.clone().add(fwd.clone().multiply(out));
            for (int y = at.getBlockY(); y >= at.getBlockY() - 5; y--) {
                Block b = world.getBlockAt(at.getBlockX(), y, at.getBlockZ());
                if (WATERS.contains(b.getType())) return new Vector(at.getX(), y + 8.0 / 9, at.getZ());
                if (!b.isPassable()) break;
            }
        }
        return null;
    }

    /**
     * The game's own fishing-line curve (its FishingHookRenderer): from the float (low) up to the rod tip (high), straight
     * across, and (t^2 + t) / 2 of the rise up at t of the way: it hangs below the straight line, steepest at the tip.
     * pieces + 1 points, low first.
     */
    static List<Vector> sag(Vector low, Vector high, int pieces) {
        Vector d = high.clone().subtract(low);
        List<Vector> out = new ArrayList<>(pieces + 1);
        for (int k = 0; k <= pieces; k++) {
            double t = (double) k / pieces;
            out.add(low.clone().add(new Vector(d.getX() * t, d.getY() * (t * t + t) / 2, d.getZ() * t)));
        }
        return out;
    }

    /** One strand from a to b, its display at `at`: hand_line (a block along z, its middle on the model's centre) moved to
     *  the strand's middle, its z turned along the strand and stretched to its length. */
    static Transformation strand(Location at, Vector a, Vector b) {
        Vector d = b.clone().subtract(a);
        double len = d.length();
        Vector mid = a.clone().add(b).multiply(0.5).subtract(at.toVector());
        Quaternionf turn = len < 1e-6 ? new Quaternionf()
                : new Quaternionf().rotationTo(0f, 0f, 1f, (float) (d.getX() / len), (float) (d.getY() / len), (float) (d.getZ() / len));
        return new Transformation(new Vector3f((float) mid.getX(), (float) mid.getY(), (float) mid.getZ()), turn,
                new Vector3f(1f, 1f, (float) Math.max(len, 1e-3)), new Quaternionf());
    }

    /** A sagging line of `pieces` strands from high (the rod tip) down to low, its displays at `at`. */
    private static List<ItemDisplay> strands(World world, Location at, Vector high, Vector low, int pieces) {
        List<Vector> pts = sag(low, high, pieces);
        Location l = at.clone();
        l.setYaw(0);
        l.setPitch(0);
        List<ItemDisplay> out = new ArrayList<>(pieces);
        for (int k = 0; k < pieces; k++) {
            Transformation t = strand(l, pts.get(k), pts.get(k + 1));
            out.add(world.spawn(l, ItemDisplay.class, x -> {
                x.setPersistent(false);
                x.setItemStack(gear("hand_line"));
                x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                x.setTransformation(t);
            }));
        }
        return out;
    }

    /** A prop on the ground (its model's floor at `at`'s y), facing yaw. */
    private static ItemDisplay prop(World world, Location at, float yaw, String model, float scale) {
        Location l = at.clone();
        l.setYaw(yaw);
        l.setPitch(0);
        l.add(0, 0.5 * scale, 0);
        return world.spawn(l, ItemDisplay.class, x -> {
            x.setPersistent(false);
            ItemStack it = new ItemStack(Material.PAPER);
            it.editMeta(mm -> mm.setItemModel(new NamespacedKey("economy", "model/" + model)));
            x.setItemStack(it);
            x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            x.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale), new Quaternionf()));
            x.setTeleportDuration(2);
        });
    }

    private void fish(HandStore.Worker w, HandSpec.Job j, Actor a, World world) {
        if (a.mode != Mode.WORK || a.bobber == null || !a.bobber.isValid()) return;
        a.timer++;
        // the float bobs on the water
        Location bob = a.bob.clone().add(0, 0.5 + Math.sin(a.timer * 0.35) * 0.03 + (a.look > 0 ? -0.18 : 0), 0);
        a.bobber.teleport(bob);
        if (!a.line.isEmpty() && a.lineAt != null) {
            Vector high = rodTip(a, w, null), low = bob.toVector().add(new Vector(0, FLOAT_TOP, 0));
            if (high != null && (high.distanceSquared(a.lineHigh) > 4e-4 || low.distanceSquared(a.lineLow) > 4e-4)) {
                List<Vector> pts = sag(low, high, a.line.size());
                for (int k = 0; k < a.line.size(); k++) {
                    ItemDisplay s = a.line.get(k);
                    if (!s.isValid()) continue;
                    s.setInterpolationDelay(0);
                    s.setInterpolationDuration(2);
                    s.setTransformation(strand(a.lineAt, pts.get(k), pts.get(k + 1)));
                }
                a.lineHigh = high;
                a.lineLow = low;
            }
        }
        if (a.look > 0) a.look--;
        if (a.wait > 0) {
            a.wait--;
            return;
        }
        Object[] next = a.catches.poll();
        if (next == null) return;
        ItemStack fish = (ItemStack) next[0];
        int index = (Integer) next[1];
        a.look = 4;
        a.wait = 12;
        world.playSound(a.bob, Sound.ENTITY_FISHING_BOBBER_SPLASH, 0.6f, 1.0f);
        world.spawnParticle(Particle.SPLASH, a.bob.clone().add(0, 0.1, 0), 14, 0.25, 0.05, 0.25, 0.1);
        if (index >= 2) world.spawnParticle(Particle.HAPPY_VILLAGER, a.bob.clone().add(0, 0.5, 0), 8, 0.3, 0.3, 0.3, 0);
        if (a.body != null) a.body.swingMainHand();
        Location from = a.bob.clone().add(0, 0.2, 0);
        Location to;
        if (index < 0) {   // let go: back into the water
            double yaw = Math.toRadians(w.water.yaw());
            to = a.bob.clone().add(-Math.sin(yaw) * 1.2, -0.2, Math.cos(yaw) * 1.2);
        } else {
            to = pail(a);
        }
        fly(world, fish, from, to, 1.4, 14, index < 0);
    }

    /** Where the pail in the sitting fisher's left hand is. */
    private Location pail(Actor a) {
        Location at = a.body == null ? a.bob : a.body.getLocation();
        double yaw = Math.toRadians(at.getYaw());
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw)), fwd = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        return at.clone().add(right.multiply(-0.45)).add(fwd.multiply(0.25)).add(0, 0.55, 0);
    }

    private void fly(World world, ItemStack item, Location from, Location to, double height, int steps, boolean splash) {
        Flight f = new Flight();
        f.from = from;
        f.to = to;
        f.steps = steps;
        f.height = height;
        f.splash = splash;
        ItemStack shown = item.clone();
        shown.setAmount(1);
        f.item = world.spawn(from, ItemDisplay.class, x -> {
            x.setPersistent(false);
            x.setItemStack(shown);
            x.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.45f), new Quaternionf()));
            x.setTeleportDuration(2);
            x.setBillboard(Display.Billboard.VERTICAL);
        });
        flights.add(f);
    }

    private void flights() {
        for (Iterator<Flight> it = flights.iterator(); it.hasNext(); ) {
            Flight f = it.next();
            if (f.item == null || !f.item.isValid()) {
                it.remove();
                continue;
            }
            f.step++;
            double t = Math.min(1, f.step / (double) f.steps);
            Location at = f.from.clone().add(f.to.clone().subtract(f.from).toVector().multiply(t));
            at.add(0, Math.sin(Math.PI * t) * f.height, 0);
            f.item.teleport(at);
            if (t >= 1) {
                World w = at.getWorld();
                if (f.splash) {
                    w.spawnParticle(Particle.SPLASH, at, 8, 0.15, 0.05, 0.15, 0.1);
                    w.playSound(at, Sound.ENTITY_FISH_SWIM, 0.5f, 1.2f);
                } else {
                    w.playSound(at, Sound.ENTITY_ITEM_PICKUP, 0.4f, 1.4f);
                }
                f.item.remove();
                it.remove();
            }
        }
    }

    // ------------------------------------------------------------------------------------------ 채광

    /** The 갱도 입구's points: in front of it, its mouth (feet), the dust at the mouth. Null if it is not here. */
    private Location[] entrance(HandStore.Worker w, HandStore.Dorm d, World world) {
        HandStore.Entrance e = m.entranceNear(d, w.owner);
        Furniture f = e == null ? null : m.furniture(e.id());
        if (f == null) return null;
        // drawn px of the 4x4 entrance (hands.mine_entrance, drawn at twice its old size)
        Location front = m.core().furniture().modelPoint(f, new Vector3f(16, 0, -40));
        Location mouth = m.core().furniture().modelPoint(f, new Vector3f(16, 0, -4));
        Location dust = m.core().furniture().modelPoint(f, new Vector3f(16, 17.5f, -8));
        front.setY(ground(world, front.getX(), e.y() + 0.5, front.getZ()));
        mouth.setY(front.getY());
        return new Location[]{front, mouth, dust};
    }

    private void intoShaft(Actor a, World world, Location dust) {
        if (a.body != null && a.body.isValid()) a.body.remove();
        a.body = null;
        a.mode = Mode.SHAFT;
        a.timer = 0;
        a.wait = 0;
        a.goal = null;
        world.playSound(dust, Sound.BLOCK_LANTERN_PLACE, 0.4f, 0.8f);
    }

    private void mine(HandStore.Worker w, HandSpec.Job j, HandStore.Dorm d, Actor a, World world) {
        if (a.mode == Mode.WORK && a.body != null && a.goal == null) {   // just seen at work: into the shaft
            start(w, j, d, a, world);
            return;
        }
        if (a.mode != Mode.SHAFT) return;
        Location[] e = entrance(w, d, world);
        if (e == null) return;
        a.timer++;
        if (a.timer % 28 == 0 || a.timer % 28 == 7) {
            world.playSound(e[2], a.timer % 56 == 0 ? Sound.BLOCK_DEEPSLATE_BREAK : Sound.BLOCK_STONE_HIT, 0.55f, 0.8f + (a.timer % 5) * 0.06f);
            world.spawnParticle(Particle.BLOCK, e[2], 10, 0.35, 0.35, 0.2, 0.05, Material.STONE.createBlockData());
        }
        if (a.timer % 40 == 0) world.spawnParticle(Particle.SMOKE, e[2], 3, 0.3, 0.3, 0.2, 0.01);
        if (a.timer < SHAFT) return;
        // out with a sack for the 광차, and back in
        spawnBody(w, j, a, e[1]);
        dress(a, j, true);
        world.playSound(e[1], Sound.BLOCK_GRAVEL_STEP, 0.6f, 0.8f);
        toBin(w, j, d, a, world, () -> {
            a.mode = Mode.BACK;
            go(a, e[0], () -> go(a, e[1], () -> intoShaft(a, world, e[2])));
            a.mode = Mode.BACK;
        });
    }

    /** Out of the shaft at the end of its work: the sack goes to the 광차, then home. */
    private void emerge(HandStore.Worker w, HandSpec.Job j, Actor a, World world) {
        HandStore.Dorm d = m.store().dorm(w.dorm);
        Location[] e = d == null ? null : entrance(w, d, world);
        if (d == null || e == null) {
            a.mode = Mode.HOME;
            return;
        }
        spawnBody(w, j, a, e[1]);
        dress(a, j, true);
        toBin(w, j, d, a, world, () -> goIn(w, a, world, d));
    }

    /** The sack's ores pour into the 광차. */
    private void pour(Actor a, World world, Location in) {
        List<String> kinds = new ArrayList<>(a.sack.keySet());
        if (kinds.isEmpty()) kinds.add("minecraft:cobblestone");
        Location from = a.body == null ? in.clone().add(0, 1, 0) : a.body.getLocation().add(0, 1.3, 0);
        for (int i = 0; i < 6; i++) {
            ItemStack it = Items.create(kinds.get(i % kinds.size()), 1).orElse(new ItemStack(Material.COBBLESTONE));
            Location to = in.clone().add((i % 3 - 1) * 0.25, -0.3, (i / 3 - 0.5) * 0.3);
            fly(world, it, from, to, 0.6, 8 + i, false);
        }
        a.sack.clear();
    }
}
