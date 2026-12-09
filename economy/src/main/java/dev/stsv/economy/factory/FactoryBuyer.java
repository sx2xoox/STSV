package dev.stsv.economy.factory;

import dev.stsv.core.util.Text;
import dev.stsv.core.util.Lang;
import dev.stsv.economy.staff.StaffModule;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 수출 계약 납품 (README "회사 · 공장"): the boss calls a deal's buyer from the 계약 게시판 and, a minute or three later, the
 * buyer drives their own 대형 카고 트럭 in at the gate, parks by the 출하 물품 yard, gets out and looks the pallets over
 * (factory.yml contracts.inspect seconds) saying a word or two in their own language, then the pallets go up onto the
 * truck one by one (each paid its contract price as it goes, ContractDesk.deliverOne), they say thank you and back out
 * of the gate. With nobody near (FactoryYard's distance) none of it is drawn: the pallets are taken when the buyer is
 * due. One buyer at a time a factory; who is coming is kept in the company (more "buyer"), so a restart keeps them.
 */
final class FactoryBuyer {

    /** blocks a second forwards and backwards, degrees a second of turning */
    static final double DRIVE = 5.0, REVERSE = 2.6, TURN = 80;
    /** pallets drawn on the bed (two across, six along, two high); more are taken but not drawn */
    static final int BED_SHOWN = 24;
    /** lot points: the road's middle, where the truck stands by the yard, the gate, where the buyer walks */
    static final double ROAD_MID = (FactoryLayout.ROAD_X0 + FactoryLayout.ROAD_X1 + 1) / 2.0, PARK_X = FactoryLayout.ROAD_X0 + 2.0,
            PARK_Z = (FactoryLayout.YARD_Z0 + FactoryLayout.YARD_Z1 + 1) / 2.0, GATE_Z = 2.5, OUT_Z = -2.5,
            WALK_X = FactoryLayout.LEFT_X1 + 0.6;

    /** A line said: as said, and what it means (smaller, under it). */
    record Talk(String said, String means) {
        static Talk of(String s) {
            if (s == null || s.isBlank()) return null;
            int i = s.indexOf('|');
            return i < 0 ? new Talk(s.trim(), "") : new Talk(s.substring(0, i).trim(), s.substring(i + 1).trim());
        }
    }

    /** A country's buyer (factory.yml contracts.visit.<나라 사람>). */
    record Look(String skin, String truck, List<Talk> check, List<Talk> thanks, Talk none) {
        static final Look NONE = new Look(null, FactoryModule.CARGO_TRUCK, List.of(new Talk("…", "")), List.of(new Talk("Thank you!", "고마워요!")),
                new Talk("?", "물건이 없네요"));
    }

    enum Phase { WAIT, IN, INSPECT, LOAD, THANKS, LEAVE }

    /** One buyer coming or here. */
    private static final class Visit {
        final Company c;
        final String key, buyer;
        long due;
        Phase phase = Phase.WAIT;
        Look look = Look.NONE;
        long vehicle;
        Mannequin man;
        TextDisplay bubble;
        int bubbleLeft, timer, want, loaded;
        long paid;
        List<double[]> legs = List.of();
        boolean backwards;
        int next;
        double x, y, z;
        float yaw;
        final List<Display> bed = new ArrayList<>();
        List<Talk> lines = List.of();
        int said;

        Visit(Company c, String key, String buyer, long due) {
            this.c = c;
            this.key = key;
            this.buyer = buyer;
            this.due = due;
        }
    }

    private final FactoryModule m;
    private final Map<UUID, Visit> visits = new HashMap<>();

    FactoryBuyer(FactoryModule m) {
        this.m = m;
    }

    // ------------------------------------------------------------------------------------------ what the rest asks

    /** Is a buyer coming to (or at) this company now? */
    boolean busy(Company c) {
        return visits.containsKey(c.owner) || c.more.containsKey("buyer");
    }

    /** Is this deal's buyer the one coming? */
    boolean coming(Company c, String key) {
        Visit v = visits.get(c.owner);
        if (v != null) return v.key.equals(key);
        String s = c.more.get("buyer");
        return s != null && s.startsWith(key + ";");
    }

    /** The boss calls a deal's buyer (the 계약 게시판). */
    void call(Player p, Company c, Contracts.Deal d) {
        ContractDesk desk = m.desk;
        if (desk == null || d.full()) return;
        if (busy(c)) {
            p.sendMessage(Lang.msg("factory.buyer-busy"));
            return;
        }
        int n = desk.matching(c, d);
        if (n <= 0) {
            p.sendMessage(Lang.msg("factory.buyer-empty"));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.6f);
            return;
        }
        int[] arrive = arrive();
        long due = now() + ThreadLocalRandom.current().nextLong(arrive[0], arrive[1] + 1L) * 1000L;
        Visit v = new Visit(c, ContractDesk.key(d), d.offer().buyer(), due);
        visits.put(c.owner, v);
        remember(v);
        p.sendMessage(Lang.msg("factory.buyer-called", "buyer", v.buyer, "min", (arrive[1] + 59) / 60, "n", n));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.8f, 1.0f);
    }

    void clearAll() {
        for (Visit v : new ArrayList<>(visits.values())) clear(v);
        visits.clear();
    }

    // ------------------------------------------------------------------------------------------ once a second

    void second(Iterable<Company> companies) {
        long now = now();
        for (Company c : companies) {
            Visit v = visits.get(c.owner);
            if (v == null && c.more.containsKey("buyer")) v = restore(c);
            if (v == null) continue;
            World w = c.site == null ? null : Bukkit.getWorld(c.site.world());
            boolean seen = w != null && m.standing(c) && !m.isBuilding(c) && m.vehicles() != null && m.yardNear(c, w);
            if (v.phase == Phase.WAIT) {
                if (now < v.due) continue;
                if (seen && start(v, w)) continue;
                takeAll(v);
                done(v);
            } else if (!seen) {
                // everyone left (or the factory is being rebuilt): what is still to load is taken at once
                if (v.phase.ordinal() <= Phase.LOAD.ordinal()) takeAll(v);
                done(v);
            }
        }
    }

    /** A buyer who was coming when the server stopped: due at once if already late. */
    private Visit restore(Company c) {
        String[] p = c.more.get("buyer").split(";", 3);
        long due;
        try {
            due = Long.parseLong(p[1]);
        } catch (RuntimeException e) {
            c.more.remove("buyer");
            return null;
        }
        Visit v = new Visit(c, p[0], p.length > 2 ? p[2] : "", due);
        visits.put(c.owner, v);
        return v;
    }

    private void remember(Visit v) {
        v.c.more.put("buyer", v.key + ";" + v.due + ";" + v.buyer);
        m.changed(v.c);
    }

    /** Takes what the deal still takes off the 출하장, no drive drawn. */
    private void takeAll(Visit v) {
        ContractDesk desk = m.desk;
        Contracts.Deal d = desk == null ? null : desk.deal(v.c, v.key);
        if (d == null) return;
        if (v.phase == Phase.WAIT) v.want = desk.matching(v.c, d);
        while (v.loaded < v.want) {
            String id = desk.nextPallet(v.c, d);
            long pay = id == null ? 0 : desk.deliverOne(v.c, v.key, id);
            if (pay <= 0 && id == null) break;
            if (pay <= 0) break;
            v.paid += pay;
            v.loaded++;
            d = desk.deal(v.c, v.key);
            if (d == null) break;
        }
    }

    /** The visit is over: told, forgotten, nothing left standing. */
    private void done(Visit v) {
        Look look = look(v.buyer);
        Player p = Bukkit.getPlayer(v.c.boss);
        if (v.loaded > 0) {
            Talk t = look.thanks().get(ThreadLocalRandom.current().nextInt(look.thanks().size()));
            if (m.desk != null) m.desk.visited(v.c, v.key, v.buyer, v.loaded, v.paid, line(t));
        } else if (p != null) {
            p.sendMessage(Lang.msg("factory.buyer-none", "buyer", v.buyer, "line", line(look.none()).replace("<", "‹")));
        }
        clear(v);
        visits.remove(v.c.owner);
        v.c.more.remove("buyer");
        m.changed(v.c);
    }

    private static String line(Talk t) {
        return t.means().isEmpty() ? t.said() : t.said() + " (" + t.means() + ")";
    }

    private void clear(Visit v) {
        var vm = m.vehicles();
        if (vm != null && v.vehicle != 0) vm.removeTemporary(v.vehicle);
        v.vehicle = 0;
        if (v.man != null && v.man.isValid()) v.man.remove();
        v.man = null;
        if (v.bubble != null && v.bubble.isValid()) v.bubble.remove();
        v.bubble = null;
        v.bed.forEach(org.bukkit.entity.Entity::remove);
        v.bed.clear();
    }

    // ------------------------------------------------------------------------------------------ the drive

    /** The truck comes in at the gate with the buyer at the wheel; false when it could not be drawn. */
    private boolean start(Visit v, World w) {
        var vm = m.vehicles();
        ContractDesk desk = m.desk;
        Contracts.Deal d = desk == null ? null : desk.deal(v.c, v.key);
        v.want = d == null ? 0 : desk.matching(v.c, d);
        v.look = look(v.buyer);
        double[] gate = v.c.site.at(ROAD_MID, 0, GATE_Z);
        if (!w.isChunkLoaded((int) Math.floor(gate[0]) >> 4, (int) Math.floor(gate[2]) >> 4)) return false;
        double[] first = v.c.site.at(ROAD_MID, 0, GATE_Z + 4);
        float yaw = FactoryHaul.heading(gate[0], gate[2], first[0], first[2]);
        long id = vm.spawnDriven(v.look.truck(), new Location(w, gate[0], gate[1], gate[2], yaw, 0), false, 0);
        if (id == 0) return false;
        v.vehicle = id;
        v.x = gate[0];
        v.y = gate[1];
        v.z = gate[2];
        v.yaw = yaw;
        Mannequin mq = StaffModule.mannequin(new Location(w, gate[0], gate[1], gate[2], yaw, 0), v.look.skin(), "<gold>" + v.buyer, m.eco().getLogger());
        if (vm.seatAtWheel(id, mq)) v.man = mq;
        else mq.remove();
        v.legs = List.of(new double[]{ROAD_MID, 12}, new double[]{PARK_X, PARK_Z - 7}, new double[]{PARK_X, PARK_Z});
        v.backwards = false;
        v.next = 0;
        v.phase = Phase.IN;
        Player p = Bukkit.getPlayer(v.c.boss);
        if (p != null) p.sendMessage(Lang.msg("factory.buyer-here", "buyer", v.buyer));
        w.playSound(new Location(w, gate[0], gate[1], gate[2]), Sound.BLOCK_NOTE_BLOCK_BASS, 1.2f, 0.5f);
        return true;
    }

    /** Every 2 ticks. */
    void frame() {
        for (Visit v : new ArrayList<>(visits.values())) {
            if (v.phase == Phase.WAIT) continue;
            var vm = m.vehicles();
            if (vm == null || v.vehicle == 0 || !vm.temporaryAlive(v.vehicle)) {
                if (v.phase.ordinal() <= Phase.LOAD.ordinal()) takeAll(v);
                done(v);
                continue;
            }
            switch (v.phase) {
                case IN -> {
                    if (drive(v, 0.1)) {
                        outOfCab(v);
                        v.phase = Phase.INSPECT;
                        v.timer = inspectSeconds() * 10;
                        List<Talk> l = new ArrayList<>(v.look.check());
                        Collections.shuffle(l);
                        v.lines = l;
                        v.said = 0;
                    }
                }
                case INSPECT -> inspect(v);
                case LOAD -> load(v);
                case THANKS -> {
                    if (--v.timer > 0) break;
                    backIn(v);
                    v.legs = List.of(new double[]{PARK_X, PARK_Z - 7}, new double[]{ROAD_MID, 12}, new double[]{ROAD_MID, OUT_Z});
                    v.backwards = true;
                    v.next = 0;
                    v.phase = Phase.LEAVE;
                }
                case LEAVE -> {
                    if (drive(v, 0.1)) done(v);
                }
                default -> { }
            }
            if (v.phase == Phase.IN || v.phase == Phase.LEAVE) {
                vm.placeTemporary(v.vehicle, v.x, v.y, v.z, v.yaw);
                follow(v);
            }
            bubbleTick(v);
        }
    }

    /** One step along the legs; true at the last point. */
    private boolean drive(Visit v, double dt) {
        if (v.next >= v.legs.size()) return true;
        double[] leg = v.legs.get(v.next);
        double[] to = v.c.site.at(leg[0], 0, leg[1]);
        double dx = to[0] - v.x, dz = to[2] - v.z, dist = Math.hypot(dx, dz);
        if (dist < 0.08) {
            v.next++;
            return v.next >= v.legs.size();
        }
        float want = FactoryHaul.heading(v.x, v.z, to[0], to[2]) + (v.backwards ? 180 : 0);
        float off = FactoryHaul.wrap(want - v.yaw);
        float turn = (float) (TURN * dt);
        if (Math.abs(off) > 1) v.yaw = FactoryHaul.wrap(v.yaw + Math.clamp(off, -turn, turn));
        double speed = (v.backwards ? REVERSE : DRIVE) * (Math.abs(off) > 30 ? 0.4 : 1);
        double go = Math.min(dist, speed * dt);
        v.x += dx / dist * go;
        v.z += dz / dist * go;
        v.y = to[1];
        return false;
    }

    /** Parked: the buyer gets out beside the yard. */
    private void outOfCab(Visit v) {
        World w = world(v);
        if (v.man != null && v.man.isValid()) v.man.remove();
        Location at = walkAt(v, 0);
        v.man = StaffModule.mannequin(at, v.look.skin(), "<gold>" + v.buyer, m.eco().getLogger());
        w.playSound(at, Sound.BLOCK_IRON_DOOR_CLOSE, 0.7f, 1.2f);
    }

    /** Back in the cab for the drive out. */
    private void backIn(Visit v) {
        World w = world(v);
        var vm = m.vehicles();
        if (v.man != null && v.man.isValid()) v.man.remove();
        Mannequin mq = StaffModule.mannequin(new Location(w, v.x, v.y, v.z, v.yaw, 0), v.look.skin(), "<gold>" + v.buyer, m.eco().getLogger());
        if (vm != null && vm.seatAtWheel(v.vehicle, mq)) v.man = mq;
        else {
            mq.remove();
            v.man = null;
        }
        w.playSound(new Location(w, v.x, v.y, v.z), Sound.BLOCK_IRON_DOOR_CLOSE, 0.7f, 1.0f);
    }

    /** Where the buyer is at part f (0 .. 1) of the walk along the yard, facing the pallets. */
    private Location walkAt(Visit v, double f) {
        double z0 = FactoryLayout.YARD_Z1 - 0.5, z1 = FactoryLayout.YARD_Z0 + 0.5;
        double t = f < 0.5 ? f * 2 : 2 - f * 2;   // along, then back
        double z = z0 + (z1 - z0) * t;
        double[] q = v.c.site.at(WALK_X, 0, z);
        double[] look = v.c.site.at(WALK_X - 1, 0, z);
        return new Location(world(v), q[0], q[1], q[2], FactoryHaul.heading(q[0], q[2], look[0], look[2]), 0);
    }

    private void inspect(Visit v) {
        int all = inspectSeconds() * 10;
        int gone = all - v.timer;
        if (v.man != null && v.man.isValid()) v.man.teleport(walkAt(v, (double) gone / all));
        // a line every third of the time (the first after a second)
        int every = Math.max(30, all / 3);
        if (gone % every == 10 && v.said < v.lines.size() && v.said < 3) say(v, v.lines.get(v.said++), 70);
        if (--v.timer > 0) return;
        v.phase = Phase.LOAD;
        v.timer = 0;
        if (v.want <= 0) {
            say(v, v.look.none(), 50);
            v.phase = Phase.THANKS;
            v.timer = 50;
        }
    }

    /** A pallet off the yard onto the bed every 0.6 s. */
    private void load(Visit v) {
        if (v.timer-- > 0) return;
        v.timer = 6;
        ContractDesk desk = m.desk;
        Contracts.Deal d = desk == null ? null : desk.deal(v.c, v.key);
        String id = d == null || v.loaded >= v.want ? null : desk.nextPallet(v.c, d);
        long pay = id == null ? 0 : desk.deliverOne(v.c, v.key, id);
        if (pay <= 0) {
            Talk t = v.loaded > 0 ? v.look.thanks().get(ThreadLocalRandom.current().nextInt(v.look.thanks().size())) : v.look.none();
            say(v, t, 50);
            v.phase = Phase.THANKS;
            v.timer = 50;
            return;
        }
        v.paid += pay;
        if (v.loaded < BED_SHOWN) v.bed.add(onBed(v, id, v.loaded));
        v.loaded++;
        World w = world(v);
        Location at = new Location(w, v.x, v.y + 1, v.z);
        w.playSound(at, Sound.BLOCK_WOOD_PLACE, 0.9f, 0.8f);
        w.playSound(at, Sound.BLOCK_PISTON_EXTEND, 0.5f, 0.7f);
    }

    /** A pallet drawn on the bed: two across, six along from behind the cab, then a second layer. */
    private Display onBed(Visit v, String id, int i) {
        World w = world(v);
        String model = FactoryHaul.model(id);
        ItemStack shown = new ItemStack(Material.PAPER);
        shown.editMeta(meta -> meta.setItemModel(new NamespacedKey("economy", "model/" + model)));
        float lift = 1.125f + (i / 12) * 0.85f;
        ItemDisplay d = w.spawn(bedAt(v, i), ItemDisplay.class, x -> {
            x.setPersistent(false);
            x.setItemStack(shown);
            x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            x.setTransformation(new Transformation(new Vector3f(0, 0.5f + lift, 0), new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf()));
            x.setTeleportDuration(2);
            x.setViewRange(0.6f);
        });
        return d;
    }

    private Location bedAt(Visit v, int i) {
        double rad = Math.toRadians(v.yaw);
        double fx = -Math.sin(rad), fz = Math.cos(rad), rx = -Math.cos(rad), rz = -Math.sin(rad);
        double right = (i % 2 == 0 ? -0.55 : 0.55), forward = 1.6 - ((i / 2) % 6) * 1.1;
        return new Location(world(v), v.x + fx * forward + rx * right, v.y, v.z + fz * forward + rz * right, v.yaw, 0);
    }

    /** The bed's pallets go with the truck. */
    private void follow(Visit v) {
        for (int i = 0; i < v.bed.size(); i++) {
            Display d = v.bed.get(i);
            if (d.isValid()) d.teleport(bedAt(v, i));
        }
    }

    /** A speech bubble over the buyer's head for a while: what they said, and under it what it means. */
    private void say(Visit v, Talk t, int frames) {
        if (t == null || v.man == null || !v.man.isValid()) return;
        if (v.bubble != null && v.bubble.isValid()) v.bubble.remove();
        String text = "<#1e1e24>" + esc(t.said()) + (t.means().isEmpty() ? "" : "\n<#6a6a74><i>" + esc(t.means()));
        v.bubble = v.man.getWorld().spawn(v.man.getLocation().add(0, 2.35, 0), TextDisplay.class, d -> {
            d.setPersistent(false);
            d.text(Text.mm(text));
            d.setBillboard(Display.Billboard.CENTER);
            d.setBackgroundColor(Color.fromARGB(0xE6, 0xFF, 0xFF, 0xFF));
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.7f, 0.7f, 0.7f), new Quaternionf()));
            d.setTeleportDuration(2);
            d.setViewRange(0.4f);
        });
        v.bubbleLeft = frames;
        v.man.getWorld().playSound(v.man.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.6f, 1.15f);
    }

    private void bubbleTick(Visit v) {
        if (v.bubble == null) return;
        if (--v.bubbleLeft <= 0 || v.man == null || !v.man.isValid()) {
            if (v.bubble.isValid()) v.bubble.remove();
            v.bubble = null;
            return;
        }
        v.bubble.teleport(v.man.getLocation().add(0, 2.35, 0));
    }

    private static String esc(String s) {
        return s.replace("<", "‹");
    }

    // ------------------------------------------------------------------------------------------ content

    /** factory.yml contracts.visit.<the buyer name's first word> (the country's buyer). */
    Look look(String buyer) {
        String who = buyer.contains(" ") ? buyer.substring(0, buyer.indexOf(' ')) : buyer;
        ConfigurationSection s = m.eco().data("factory.yml").getConfigurationSection("contracts.visit." + who);
        if (s == null) return Look.NONE;
        String truck = s.getString("truck", FactoryModule.CARGO_TRUCK);
        if (!FactoryModule.isCargoTruck(truck)) truck = FactoryModule.CARGO_TRUCK;
        List<Talk> check = talks(s.getStringList("check")), thanks = talks(s.getStringList("thanks"));
        Talk none = Talk.of(s.getString("none"));
        return new Look(s.getString("skin"), truck, check.isEmpty() ? Look.NONE.check() : check, thanks.isEmpty() ? Look.NONE.thanks() : thanks,
                none == null ? Look.NONE.none() : none);
    }

    private static List<Talk> talks(List<String> l) {
        List<Talk> out = new ArrayList<>();
        for (String s : l) {
            Talk t = Talk.of(s);
            if (t != null) out.add(t);
        }
        return out;
    }

    private int[] arrive() {
        List<Integer> a = m.eco().data("factory.yml").getIntegerList("contracts.arrive");
        int lo = a.size() == 2 ? Math.max(5, a.get(0)) : 60, hi = a.size() == 2 ? Math.max(lo, a.get(1)) : 180;
        return new int[]{lo, hi};
    }

    private int inspectSeconds() {
        return Math.clamp(m.eco().data("factory.yml").getInt("contracts.inspect", 30), 3, 120);
    }

    private static World world(Visit v) {
        return v.c.site == null ? null : Bukkit.getWorld(v.c.site.world());
    }

    private static long now() {
        return System.currentTimeMillis();
    }
}
