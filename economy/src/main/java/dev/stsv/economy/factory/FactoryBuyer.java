package dev.stsv.economy.factory;

import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.economy.staff.StaffModule;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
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
 * buyer drives their own 대형 카고 트럭 in at the gate (its engine heard), parks by the 출하 물품 yard, gets out and looks the
 * pallets over (factory.yml contracts.inspect seconds) like a person would: walking up to a few spots and slowing down
 * there, reading a label, crouching to look under the wrap, nodding, glancing at whoever is watching, saying a word or
 * two in their own language (a voice of their own, stsv:npc.*). Then the pallets go up onto the truck one by one (each paid
 * its contract price as it goes, ContractDesk.deliverOne) while the buyer watches beside the bed; they say thank you, walk
 * back to the cab, start up and back out of the gate with the reverse beeper going. With nobody near (FactoryYard's
 * distance) none of it is drawn: the pallets are taken when the buyer is due. One buyer at a time a factory; who is coming
 * is kept in the company (more "buyer"), so a restart keeps them.
 */
final class FactoryBuyer {

    /** the truck: blocks a second forwards and backwards, degrees a second of turning, speed change a frame */
    static final double DRIVE = 5.0, REVERSE = 2.6, TURN = 80, SPEED_UP = 0.25, SLOW_DOWN = 0.5;
    /** the buyer on foot: blocks a second, speed change a frame, degrees a frame the body turns */
    static final double WALK = 1.35, STEP_UP = 0.18;
    static final float BODY_TURN = 22f;
    /** pallets drawn on the bed (two across, six along, two high); more are taken but not drawn */
    static final int BED_SHOWN = 24;
    /** lot points: the road's middle, where the truck stands by the yard, the gate, the line the buyer walks along the yard */
    static final double ROAD_MID = (FactoryLayout.ROAD_X0 + FactoryLayout.ROAD_X1 + 1) / 2.0, PARK_X = FactoryLayout.ROAD_X0 + 2.4,
            PARK_Z = (FactoryLayout.YARD_Z0 + FactoryLayout.YARD_Z1 + 1) / 2.0, GATE_Z = 2.5, OUT_Z = -2.5,
            WALK_X = FactoryLayout.ROAD_X0 + 0.4, PALLETS_X = FactoryLayout.LEFT_X1 - 1.0,
            DOOR_Z = PARK_Z + 3.0, WATCH_Z = PARK_Z - 3.6;
    /** frames (0.1 s): the engine sound's length at pitch 1, between reverse beeps, from the engine start to moving */
    static final int ENGINE_FRAMES = 5, BEEP_FRAMES = 7, START_FRAMES = 16;

    /** A line said: as said, and what it means (smaller, under it: "(… 라는 뜻)"). */
    record Talk(String said, String means) {
        static Talk of(String s) {
            if (s == null || s.isBlank()) return null;
            int i = s.indexOf('|');
            return i < 0 ? new Talk(s.trim(), "") : new Talk(s.substring(0, i).trim(), s.substring(i + 1).trim());
        }
    }

    /** A country's buyer (factory.yml contracts.visit.<나라 사람>): voice = low | high (stsv:npc.<voice>.*). */
    record Look(String skin, String truck, String voice, List<Talk> check, List<Talk> thanks, Talk none) {
        static final Look NONE = new Look(null, FactoryModule.CARGO_TRUCK, "low", List.of(new Talk("…", "")),
                List.of(new Talk("Thank you!", "고맙다는 뜻")), new Talk("?", "물건이 어디 있냐는 뜻"));
    }

    enum Phase { WAIT, IN, INSPECT, TO_TRUCK, LOAD, THANKS, TO_CAB, LEAVE }

    /** What the buyer does standing at a stop. */
    enum Act { NONE, LOOK, TAP, CROUCH, NOD, WATCH, WAVE }

    /** Walk to (x, z) (lot space), then stand `stand` frames doing act toward (lx, lz), saying line (or humming: hum). */
    record Step(double x, double z, double lx, double lz, int stand, Act act, Talk line, boolean hum) {}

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
        Talk thanked;
        float voicePitch = 1f;
        // the truck
        List<double[]> legs = List.of();
        boolean backwards;
        int next, engineAt, beepAt, frame;
        double x, y, z, speed;
        float yaw;
        final List<Display> bed = new ArrayList<>();
        // the buyer on foot (lot space), body and head (world yaw), how fast, a pause and a glance while walking
        double bx, bz, walk;
        float body, head, pitch, glance;
        int pause;
        List<Step> plan = List.of();
        int step, stood;
        boolean standing, crouched;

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
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.2f);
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
            Talk t = v.thanked != null ? v.thanked : look.thanks().get(ThreadLocalRandom.current().nextInt(look.thanks().size()));
            if (m.desk != null) m.desk.visited(v.c, v.key, v.buyer, v.loaded, v.paid, line(t));
        } else if (p != null) {
            p.sendMessage(Lang.msg("factory.buyer-none", "buyer", v.buyer, "line", line(look.none()).replace("<", "‹")));
        }
        clear(v);
        visits.remove(v.c.owner);
        v.c.more.remove("buyer");
        m.changed(v.c);
    }

    /** A line for chat: what was said and, in brackets, what it means. */
    static String line(Talk t) {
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
        v.voicePitch = 0.93f + Math.floorMod(v.buyer.hashCode(), 15) / 100f;   // everyone sounds a little their own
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
        v.speed = DRIVE * 0.6;   // already rolling in off the street
        Mannequin mq = StaffModule.mannequin(new Location(w, gate[0], gate[1], gate[2], yaw, 0), v.look.skin(), "<gold>" + v.buyer, m.eco().getLogger());
        if (vm.seatAtWheel(id, mq)) v.man = mq;
        else mq.remove();
        v.legs = List.of(new double[]{ROAD_MID, 12}, new double[]{PARK_X, PARK_Z - 7}, new double[]{PARK_X, PARK_Z});
        v.backwards = false;
        v.next = 0;
        v.phase = Phase.IN;
        Player p = Bukkit.getPlayer(v.c.boss);
        if (p != null) p.sendMessage(Lang.msg("factory.buyer-here", "buyer", v.buyer));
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
            v.frame++;
            switch (v.phase) {
                case IN -> {
                    if (drive(v, 0.1)) {
                        sound(v, "stsv:vehicle.cargo_truck.engine_stop", 0.7f, 1f);
                        outOfCab(v);
                        v.phase = Phase.INSPECT;
                        v.plan = inspectPlan(v);
                        v.step = 0;
                        v.standing = false;
                    }
                }
                case INSPECT -> {
                    if (walk(v)) {
                        v.phase = Phase.TO_TRUCK;
                        v.plan = List.of(new Step(WALK_X, WATCH_Z, PALLETS_X, WATCH_Z + 2, 6, Act.NONE, null, false));
                        v.step = 0;
                        v.standing = false;
                    }
                }
                case TO_TRUCK -> {
                    if (walk(v)) {
                        if (v.want <= 0) {
                            say(v, v.look.none(), 60, "talk_" + (1 + ThreadLocalRandom.current().nextInt(4)));
                            thanks(v, false);
                        } else {
                            v.phase = Phase.LOAD;
                            v.timer = 4;
                            v.plan = List.of(new Step(WALK_X, WATCH_Z, PALLETS_X, WATCH_Z + 2, 100_000, Act.WATCH, null, false));
                            v.step = 0;
                            v.standing = false;
                        }
                    }
                }
                case LOAD -> {
                    walk(v);
                    load(v);
                }
                case THANKS -> {
                    walk(v);
                    if (--v.timer > 0) break;
                    v.phase = Phase.TO_CAB;
                    v.plan = List.of(new Step(WALK_X, DOOR_Z, PARK_X, DOOR_Z, 4, Act.NONE, null, false));
                    v.step = 0;
                    v.standing = false;
                }
                case TO_CAB -> {
                    if (walk(v)) {
                        backIn(v);
                        v.legs = List.of(new double[]{PARK_X, PARK_Z - 7}, new double[]{ROAD_MID, 12}, new double[]{ROAD_MID, OUT_Z});
                        v.backwards = true;
                        v.next = 0;
                        v.speed = 0;
                        v.timer = START_FRAMES;
                        v.phase = Phase.LEAVE;
                        sound(v, "stsv:vehicle.cargo_truck.engine_start", 0.85f, 1f);
                    }
                }
                case LEAVE -> {
                    if (v.timer > 0) v.timer--;
                    else if (drive(v, 0.1)) done(v);
                }
                default -> { }
            }
            if (v.vehicle != 0 && (v.phase == Phase.IN || v.phase == Phase.LEAVE)) {
                vm.placeTemporary(v.vehicle, v.x, v.y, v.z, v.yaw);
                follow(v);
                engine(v);
            }
            bubbleTick(v);
        }
    }

    /** One step along the legs, easing in and out; true at the last point. */
    private boolean drive(Visit v, double dt) {
        if (v.next >= v.legs.size()) return true;
        double[] leg = v.legs.get(v.next);
        double[] to = v.c.site.at(leg[0], 0, leg[1]);
        double dx = to[0] - v.x, dz = to[2] - v.z, dist = Math.hypot(dx, dz);
        if (dist < 0.08) {
            v.next++;
            if (v.next >= v.legs.size()) {
                v.speed = 0;
                return true;
            }
            return false;
        }
        float want = FactoryHaul.heading(v.x, v.z, to[0], to[2]) + (v.backwards ? 180 : 0);
        float off = FactoryHaul.wrap(want - v.yaw);
        float turn = (float) (TURN * dt);
        if (Math.abs(off) > 1) v.yaw = FactoryHaul.wrap(v.yaw + Math.clamp(off, -turn, turn));
        double top = (v.backwards ? REVERSE : DRIVE) * (Math.abs(off) > 30 ? 0.4 : 1);
        if (v.next == v.legs.size() - 1) top = Math.min(top, 0.6 + dist * 1.1);   // braking into the last point
        v.speed += Math.clamp(top - v.speed, -SLOW_DOWN, SPEED_UP);
        double go = Math.min(dist, Math.max(0.05, v.speed) * dt);
        v.x += dx / dist * go;
        v.z += dz / dist * go;
        v.y = to[1];
        return false;
    }

    /** The truck heard: the engine (higher as it speeds up), and the beeper while it backs up. */
    private void engine(Visit v) {
        boolean moving = v.phase == Phase.IN || v.timer <= 0;
        if (v.frame >= v.engineAt) {
            float pitch = (float) (0.78 + 0.5 * Math.min(1, Math.abs(v.speed) / DRIVE));
            sound(v, "stsv:vehicle.cargo_truck.engine", moving ? 1.1f : 0.8f, pitch);
            v.engineAt = v.frame + Math.max(2, Math.round(ENGINE_FRAMES / pitch));
        }
        if (v.backwards && moving && v.frame >= v.beepAt) {
            sound(v, "stsv:vehicle.common.reverse_beep", 0.6f, 1f);
            v.beepAt = v.frame + BEEP_FRAMES;
        }
    }

    private void sound(Visit v, String key, float volume, float pitch) {
        World w = world(v);
        if (w != null) w.playSound(new Location(w, v.x, v.y + 1, v.z), key, SoundCategory.NEUTRAL, volume, pitch);
    }

    // ------------------------------------------------------------------------------------------ on foot

    /** Parked: the buyer gets out on the yard's side, by the cab. */
    private void outOfCab(Visit v) {
        World w = world(v);
        if (v.man != null && v.man.isValid()) v.man.remove();
        v.bx = WALK_X;
        v.bz = DOOR_Z;
        double[] q = v.c.site.at(v.bx, 0, v.bz), look = v.c.site.at(PALLETS_X, 0, DOOR_Z - 2);
        v.body = v.head = FactoryHaul.heading(q[0], q[2], look[0], look[2]);
        v.pitch = 0;
        v.walk = 0;
        v.man = StaffModule.mannequin(new Location(w, q[0], q[1], q[2], v.head, 0), v.look.skin(), "<gold>" + v.buyer, m.eco().getLogger());
        v.man.setBodyYaw(v.body);
        w.playSound(v.man.getLocation(), Sound.BLOCK_IRON_DOOR_CLOSE, 0.7f, 1.2f);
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

    /**
     * The look-over: three or four spots along the yard (the far end first, then down it, then back to the middle), each
     * a different thing done there, and the lines said at them. Stands scale with contracts.inspect (30 s ≈ the plan).
     */
    private List<Step> inspectPlan(Visit v) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double z0 = FactoryLayout.YARD_Z0 + 0.8, z1 = FactoryLayout.YARD_Z1 + 0.2, span = z1 - z0;
        double[] at = {z1 - r.nextDouble(0, span * 0.15), z0 + span * r.nextDouble(0.5, 0.7), z0 + r.nextDouble(0, span * 0.15),
                z0 + span * r.nextDouble(0.3, 0.45)};
        List<Act> acts = new ArrayList<>(List.of(Act.CROUCH, Act.LOOK));
        Collections.shuffle(acts);
        acts.addFirst(Act.TAP);   // the labels first
        acts.add(Act.NOD);        // then satisfied
        List<Talk> lines = new ArrayList<>(v.look.check());
        Collections.shuffle(lines);
        double scale = inspectSeconds() / 30.0;
        int[] stands = {55, 50, 55, 38};
        List<Step> plan = new ArrayList<>();
        for (int i = 0; i < at.length; i++) {
            Talk t = i < 3 && i < lines.size() ? lines.get(i) : null;
            if (i == 2 && r.nextBoolean()) t = null;   // not a word at every stop
            int stand = (int) Math.round(stands[i] * scale * r.nextDouble(0.85, 1.15));
            double lz = at[i] + r.nextDouble(-1.2, 1.2);
            plan.add(new Step(WALK_X, at[i], PALLETS_X, lz, Math.max(12, stand), acts.get(i), t, t == null));
        }
        return plan;
    }

    /** The buyer along the plan (one frame): true once the last step's standing is over. */
    private boolean walk(Visit v) {
        if (v.man == null || !v.man.isValid() || v.step >= v.plan.size()) return true;
        Step s = v.plan.get(v.step);
        double[] here = v.c.site.at(v.bx, 0, v.bz);
        if (!v.standing) {
            double dx = s.x() - v.bx, dz = s.z() - v.bz, dist = Math.hypot(dx, dz);
            if (dist < 0.04) {
                arrive(v, s);
            } else {
                ThreadLocalRandom r = ThreadLocalRandom.current();
                // now and then a step's hesitation, a glance to the side (or at someone watching)
                if (v.pause <= 0 && dist > 2.5 && r.nextDouble() < 0.012) {
                    v.pause = r.nextInt(4, 9);
                    v.glance = r.nextBoolean() ? r.nextFloat(-55, -25) : r.nextFloat(25, 55);
                }
                double top = v.pause > 0 ? 0 : Math.min(WALK, 0.25 + dist * 1.6);
                if (v.pause > 0) v.pause--;
                v.walk += Math.clamp(top - v.walk, -STEP_UP * 1.5, STEP_UP);
                double go = Math.min(dist, Math.max(0, v.walk) * 0.1);
                v.bx += dx / dist * go;
                v.bz += dz / dist * go;
                double[] to = v.c.site.at(s.x(), 0, s.z());
                if (go > 0.001) v.body = turn(v.body, FactoryHaul.heading(here[0], here[2], to[0], to[2]), BODY_TURN);
                v.glance *= v.pause > 0 ? 1f : 0.82f;
                Player watcher = v.pause > 0 ? watcher(v, 8) : null;
                float headWant = watcher != null ? headingTo(v, watcher.getLocation()) : v.body + v.glance;
                v.head = turn(v.head, headWant, 18f);
                v.pitch += (8 - v.pitch) * 0.3f;   // watching their step
            }
        } else {
            v.stood++;
            act(v, s);
            if (v.stood >= s.stand()) {
                if (v.crouched) {
                    v.man.setPose(Pose.STANDING, false);
                    v.crouched = false;
                }
                v.standing = false;
                v.step++;
                if (v.step >= v.plan.size()) {
                    place(v);
                    return true;
                }
            }
        }
        place(v);
        return false;
    }

    /** Arrived at a stop: the line said (or a thinking hum), turned toward what is looked at. */
    private void arrive(Visit v, Step s) {
        v.standing = true;
        v.stood = 0;
        v.walk = 0;
        if (s.line() != null) say(v, s.line(), 70, "talk_" + (1 + ThreadLocalRandom.current().nextInt(4)));
        else if (s.hum()) voice(v, "hmm");
    }

    /** What the buyer does standing (one frame). */
    private void act(Visit v, Step s) {
        double[] look = v.c.site.at(s.lx(), 0, s.lz());
        double[] here = v.c.site.at(v.bx, 0, v.bz);
        float face = FactoryHaul.heading(here[0], here[2], look[0], look[2]);
        int f = v.stood;
        v.body = turn(v.body, face, 14f);
        float headWant = face, pitchWant = 0;
        switch (s.act()) {
            case LOOK -> {   // eyes along the stack, up and down it
                headWant = face + (float) (28 * Math.sin(f * 0.11));
                pitchWant = 18 + (float) (10 * Math.sin(f * 0.07));
            }
            case TAP -> {    // reading a label close up, a finger on it
                headWant = face + (f < 20 ? -10 : 12);
                pitchWant = 22;
                if (f == 8 || f == 14 || f == 30) v.man.swingMainHand();
            }
            case CROUCH -> { // down on a knee to look under the wrap
                pitchWant = 48;
                headWant = face + (float) (15 * Math.sin(f * 0.15));
                if (f == 4) {
                    v.man.setPose(Pose.SNEAKING, true);
                    v.crouched = true;
                }
                if (f == 18) v.man.swingMainHand();
                if (f == s.stand() - 6 && v.crouched) {
                    v.man.setPose(Pose.STANDING, false);
                    v.crouched = false;
                }
            }
            case NOD -> {    // looked it over: a nod or two
                pitchWant = f < 24 ? 12 + (float) (14 * Math.max(0, Math.sin(f * 0.55))) : 4;
                Player w = f > 20 ? watcher(v, 10) : null;
                if (w != null) {
                    headWant = headingTo(v, w.getLocation());
                    pitchWant = 0;
                }
            }
            case WATCH -> {  // beside the bed while it is loaded: the truck, the yard, whoever is there
                int beat = (f / 28) % 3;
                Player w = beat == 2 ? watcher(v, 10) : null;
                double[] truck = v.c.site.at(PARK_X, 0, PARK_Z - 2);
                headWant = w != null ? headingTo(v, w.getLocation()) : beat == 0 ? face : FactoryHaul.heading(here[0], here[2], truck[0], truck[2]);
                pitchWant = beat == 0 ? 15 : 0;
                if (f % 45 == 20 && ThreadLocalRandom.current().nextBoolean()) v.man.swingMainHand();
            }
            case WAVE -> {   // thank you: to the person there, a wave
                Player w = watcher(v, 12);
                if (w != null) headWant = headingTo(v, w.getLocation());
                pitchWant = -4;
                if (f == 3 || f == 8 || f == 13) v.man.swingMainHand();
            }
            default -> { }
        }
        if (s.act() != Act.WATCH && s.act() != Act.WAVE && f < 18 && s.line() != null) {
            // speaking: a look at whoever is listening first
            Player w = watcher(v, 8);
            if (w != null) {
                headWant = headingTo(v, w.getLocation());
                pitchWant = 0;
            }
        }
        if (s.act() == Act.WAVE || s.act() == Act.NOD || s.act() == Act.WATCH) {
            float lim = 70;
            headWant = v.body + Math.clamp(FactoryHaul.wrap(headWant - v.body), -lim, lim);
        }
        v.head = turn(v.head, headWant, 12f);
        v.pitch += (pitchWant - v.pitch) * 0.25f;
    }

    private void place(Visit v) {
        if (v.man == null || !v.man.isValid()) return;
        double[] q = v.c.site.at(v.bx, 0, v.bz);
        v.man.teleport(new Location(v.man.getWorld(), q[0], q[1], q[2], v.head, v.pitch));
        v.man.setBodyYaw(v.body);
    }

    /** The nearest player within r blocks of the buyer, or null. */
    private static Player watcher(Visit v, double r) {
        if (v.man == null) return null;
        Player best = null;
        double bestD = r * r;
        for (Player p : v.man.getWorld().getPlayers()) {
            double d = p.getLocation().distanceSquared(v.man.getLocation());
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    private static float headingTo(Visit v, Location at) {
        Location me = v.man.getLocation();
        return FactoryHaul.heading(me.getX(), me.getZ(), at.getX(), at.getZ());
    }

    /** From yaw toward want by at most max degrees. */
    static float turn(float from, float want, float max) {
        float off = FactoryHaul.wrap(want - from);
        return FactoryHaul.wrap(from + Math.clamp(off, -max, max));
    }

    // ------------------------------------------------------------------------------------------ loading

    /** A pallet off the yard onto the bed every 0.6 s. */
    private void load(Visit v) {
        if (v.timer-- > 0) return;
        v.timer = 6;
        ContractDesk desk = m.desk;
        Contracts.Deal d = desk == null ? null : desk.deal(v.c, v.key);
        String id = d == null || v.loaded >= v.want ? null : desk.nextPallet(v.c, d);
        long pay = id == null ? 0 : desk.deliverOne(v.c, v.key, id);
        if (pay <= 0) {
            if (v.loaded > 0) {
                v.thanked = v.look.thanks().get(ThreadLocalRandom.current().nextInt(v.look.thanks().size()));
                say(v, v.thanked, 60, "laugh");
            } else say(v, v.look.none(), 60, "talk_1");
            thanks(v, v.loaded > 0);
            return;
        }
        v.paid += pay;
        if (v.loaded < BED_SHOWN) v.bed.add(onBed(v, id, v.loaded));
        v.loaded++;
        World w = world(v);
        Location at = bedAt(v, Math.min(v.loaded - 1, BED_SHOWN - 1));
        w.playSound(at, Sound.BLOCK_WOOD_PLACE, 0.9f, 0.8f);
        w.playSound(at, Sound.BLOCK_PISTON_EXTEND, 0.4f, 0.7f);
    }

    /** Thank you (or "nothing here"): a wave to whoever is there, then back to the cab. */
    private void thanks(Visit v, boolean pleased) {
        v.phase = Phase.THANKS;
        v.timer = 45;
        v.plan = List.of(new Step(v.bx, v.bz, PALLETS_X, v.bz, 45, pleased ? Act.WAVE : Act.NONE, null, false));
        v.step = 0;
        v.standing = false;
    }

    /** A pallet drawn on the bed: two across, six along from behind the cab, then a second layer. */
    private Display onBed(Visit v, String id, int i) {
        World w = world(v);
        String model = FactoryHaul.model(id);
        ItemStack shown = new ItemStack(Material.PAPER);
        shown.editMeta(meta -> meta.setItemModel(new NamespacedKey("economy", "model/" + model)));
        float lift = 1.125f + (i / 12) * 0.85f;
        return w.spawn(bedAt(v, i), ItemDisplay.class, x -> {
            x.setPersistent(false);
            x.setItemStack(shown);
            x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            x.setTransformation(new Transformation(new Vector3f(0, 0.5f + lift, 0), new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf()));
            x.setTeleportDuration(2);
            x.setViewRange(0.6f);
        });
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

    // ------------------------------------------------------------------------------------------ talking

    /** A speech bubble over the buyer's head for a while: what they said, and under it "(… 라는 뜻)"; their voice with it. */
    private void say(Visit v, Talk t, int frames, String voice) {
        if (t == null || v.man == null || !v.man.isValid()) return;
        if (v.bubble != null && v.bubble.isValid()) v.bubble.remove();
        String text = "<#1e1e24>" + esc(t.said()) + (t.means().isEmpty() ? "" : "\n<#6a6a74><i>(" + esc(t.means()) + ")");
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
        voice(v, voice);
    }

    /** The buyer's own voice: stsv:npc.<low|high>.<kind>, a little pitched per person. */
    private void voice(Visit v, String kind) {
        if (v.man == null || !v.man.isValid()) return;
        v.man.getWorld().playSound(v.man.getLocation(), "stsv:npc." + v.look.voice() + "." + kind, SoundCategory.NEUTRAL, 0.9f, v.voicePitch);
    }

    private void bubbleTick(Visit v) {
        if (v.bubble == null) return;
        if (--v.bubbleLeft <= 0 || v.man == null || !v.man.isValid()) {
            if (v.bubble.isValid()) v.bubble.remove();
            v.bubble = null;
            return;
        }
        v.bubble.teleport(v.man.getLocation().add(0, v.crouched ? 2.0 : 2.35, 0));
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
        String voice = "high".equals(s.getString("voice")) ? "high" : "low";
        List<Talk> check = talks(s.getStringList("check")), thanks = talks(s.getStringList("thanks"));
        Talk none = Talk.of(s.getString("none"));
        return new Look(s.getString("skin"), truck, voice, check.isEmpty() ? Look.NONE.check() : check,
                thanks.isEmpty() ? Look.NONE.thanks() : thanks, none == null ? Look.NONE.none() : none);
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
