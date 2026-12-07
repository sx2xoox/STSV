package dev.stsv.economy.license;

import dev.stsv.core.data.Db;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.nickname.Names;
import dev.stsv.core.util.Lang;
import dev.stsv.core.vehicle.VehicleModule;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerJoinEvent;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 운전면허 (README "운전면허", licenses.yml). Without the licence a vehicle's 세대 asks for, a player cannot take its driver's
 * seat (the core asks {@link #check} first; they sit beside the driver instead). Licences are given the moment their
 * conditions are met (checked every half minute for who is online, and right after a sale at a dock); /면허 shows them.
 * The first time this runs, every player who has played gets the 새싹 면허 and whoever owns a vehicle the licence it needs.
 */
public final class LicenseModule extends EcoModule {

    static final String KV = "license.";
    static final String SEEDED = "license.seeded";
    /** the 시험장 course (LicenseCourse); who has been told a test waits (license.ready.<uuid> = rung) */
    static final String COURSE = "license.course", READY = "license.ready.";
    /** ticks between test checks */
    private static final int TEST_TICKS = 4;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy.MM.dd").withZone(ZoneId.of("Asia/Seoul"));

    private LicenseSpec spec = LicenseSpec.NONE;
    private LicenseCourse course;
    /** the tests being driven now */
    private final Map<UUID, Exam> exams = new HashMap<>();

    /** One 도로주행 시험: the rung tried, the lent car, the next gate, the ticks left, the walls hit. */
    private static final class Exam {
        int rung;
        long car;
        int gate;
        int ticksLeft;
        int bumps;
        int away;
        boolean wasBumped;
        org.bukkit.Location back;
    }

    public LicenseModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "license";
    }

    @Override
    protected void start() {
        reload();
        if (!eco.kv().has(SEEDED)) seed();
        VehicleModule vm = core.vehicles();
        if (vm != null) vm.license(this::check);
        course = LicenseCourse.decode(eco.kv().get(COURSE));
        every(20 * 30, this::tick);
        every(TEST_TICKS, this::examTick);
    }

    @Override
    protected void stop() {
        for (UUID u : List.copyOf(exams.keySet())) endExam(u, null);
        VehicleModule vm = core.vehicles();
        if (vm != null) vm.license(null);
    }

    @Override
    public void reload() {
        List<String> problems = new ArrayList<>();
        spec = LicenseSpec.parse(eco.data("licenses.yml"), problems);
        problems.forEach(p -> eco.getLogger().warning("[licenses.yml] " + p));
    }

    public LicenseSpec spec() {
        return spec;
    }

    public LicenseSpec.Held held(UUID u) {
        return LicenseSpec.Held.decode(eco.kv().get(KV + u));
    }

    /** The core's question: may this player drive this vehicle? null = yes, else why not. */
    private Component check(Player p, String itemKey) {
        if (spec.size() == 0 || p.hasPermission("stsv.economy.admin")) return null;
        VehicleModule vm = core.vehicles();
        int need = spec.needed(itemKey, vm == null ? 0 : vm.generation(itemKey));
        if (need == 0 || held(p.getUniqueId()).rung() >= need) return null;
        return Lang.mm("license.need", "license", spec.rung(need).tag());
    }

    /** What a player has done so far (online, with their stats loaded). */
    LicenseSpec.Progress progress(Player p, LicenseSpec.Need n) {
        UUID u = p.getUniqueId();
        double dock = 0;
        for (int g : n.dockWith()) dock += core.profiles().stat(u, LicenseSpec.dockStat(g));
        boolean guide = n.guide() == null || (eco.guide() != null && eco.guide().done(u).contains(n.guide()));
        int level = eco.jobs() == null ? 0 : eco.jobs().topLevel(u);
        return new LicenseSpec.Progress(guide, dock, level, core.profiles().stat(u, "bus_riders"), core.profiles().stat(u, "fish_caught"));
    }

    private void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) promote(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(eco, () -> { if (p.isOnline()) promote(p); }, 20 * 5);
    }

    /** A sale at a dock: counts it for the licences (a 지게 = 1세대; 세대 0 counts nothing), then looks whether one is earned. */
    public void sold(Player seller, int generation) {
        if (generation <= 0 || core.profiles() == null) return;
        core.profiles().add(seller.getUniqueId(), LicenseSpec.dockStat(generation), 1);
        promote(seller);
    }

    /** Gives every licence this player has now earned, one rung after another. */
    void promote(Player p) {
        if (spec.size() == 0 || core.profiles() == null || !core.profiles().statsLoaded(p.getUniqueId())) return;
        LicenseSpec.Held h = held(p.getUniqueId());
        int to = h.rung();
        while (to < spec.size() && LicenseSpec.met(spec.rung(to + 1).need(), progress(p, spec.rung(to + 1).need()))) {
            if (testNeeded(to + 1)) {   // the conditions are met: now the 도로주행 시험 (told once)
                String key = READY + p.getUniqueId();
                if (!String.valueOf(to + 1).equals(eco.kv().get(key))) {
                    eco.kv().set(key, to + 1);
                    LicenseSpec.License l = spec.rung(to + 1);
                    p.sendMessage(Lang.msg("license.test-ready", "license", l.tag(), "fee", dev.stsv.core.economy.EconomyModule.format(l.test().fee())));
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.2f);
                }
                break;
            }
            to++;
        }
        if (to > h.rung()) give(p, h, to);
    }

    /** Does this rung wait for a 도로주행 시험 (it has one and the 시험장 is set up)? */
    boolean testNeeded(int rung) {
        return rung >= 1 && rung <= spec.size() && spec.rung(rung).test() != null && course != null && course.ready();
    }

    private void give(Player p, LicenseSpec.Held h, int to) {
        eco.kv().set(KV + p.getUniqueId(), h.upTo(to, now()).encode());
        LicenseSpec.License l = spec.rung(to);
        p.sendMessage(Lang.msg("license.got", "license", l.tag()));
        HudModule.flash(p, Lang.mm("license.got-flash", "license", l.tag()));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
        if (to >= 3) Bukkit.broadcast(Lang.msg("license.got-broadcast", "player", Names.mini(p), "license", l.tag()));
    }

    /**
     * The first start: everyone who has played gets the 새싹 면허 and the owner of a vehicle the licence it needs (they were
     * driving it before licences), so nobody loses a vehicle they had. Runs once (license.seeded).
     */
    private void seed() {
        Db db = core.db();
        Map<UUID, Integer> to = new HashMap<>();
        try {
            for (String u : db.sync(c -> Db.query(c, "SELECT player FROM profile", rs -> rs.getString(1)))) {
                to.merge(UUID.fromString(u), 1, Math::max);
            }
            VehicleModule vm = core.vehicles();
            for (String[] r : db.sync(c -> Db.query(c, "SELECT owner, item FROM stsv_vehicle", rs -> new String[]{rs.getString(1), rs.getString(2)}))) {
                int need = spec.needed(r[1], vm == null ? 0 : vm.generation(r[1]));
                if (need > 0) to.merge(UUID.fromString(r[0]), need, Math::max);
            }
        } catch (RuntimeException e) {
            eco.getLogger().warning("[면허] 기존 플레이어 면허를 주지 못함 (다음 시작 때 다시): " + e);
            return;
        }
        long now = now();
        int given = 0;
        for (var e : to.entrySet()) {
            LicenseSpec.Held h = held(e.getKey());
            if (e.getValue() <= h.rung()) continue;
            eco.kv().set(KV + e.getKey(), h.upTo(e.getValue(), now).encode());
            given++;
        }
        eco.kv().set(SEEDED, now);
        eco.getLogger().info("[면허] 기존 플레이어 " + given + "명에게 면허를 줌");
    }

    // ------------------------------------------------------------------------------------------
    // /면허
    // ------------------------------------------------------------------------------------------

    public void command(Player p, String[] a) {
        if (a.length >= 3 && a[0].equals("주기") && p.hasPermission("stsv.economy.admin")) {
            adminSet(p, a[1], a[2]);
            return;
        }
        if (a.length >= 1 && a[0].equals("시험장") && p.hasPermission("stsv.economy.admin")) {
            adminCourse(p, a.length > 1 ? a[1] : "");
            return;
        }
        if (a.length >= 1 && a[0].equals("시험")) {
            startExam(p, a.length > 1 && a[1].equals("확인"));
            return;
        }
        if (a.length >= 1 && a[0].equals("포기")) {
            if (exams.containsKey(p.getUniqueId())) endExam(p.getUniqueId(), "license.test-gave-up");
            return;
        }
        show(p);
    }

    public List<String> complete(String[] a) {
        return a.length == 1 ? List.of("시험", "포기") : List.of();
    }

    // ------------------------------------------------------------------------------------------
    // 도로주행 시험
    // ------------------------------------------------------------------------------------------

    /** The rung this player may take the test for now (0 = none). */
    private int examRung(Player p) {
        if (core.profiles() == null || !core.profiles().statsLoaded(p.getUniqueId())) return 0;
        int next = held(p.getUniqueId()).rung() + 1;
        if (!testNeeded(next)) return 0;
        return LicenseSpec.met(spec.rung(next).need(), progress(p, spec.rung(next).need())) ? next : 0;
    }

    private void startExam(Player p, boolean sure) {
        if (exams.containsKey(p.getUniqueId())) {
            p.sendMessage(Lang.msg("license.test-busy"));
            return;
        }
        if (course == null || !course.ready()) {
            p.sendMessage(Lang.msg("license.test-no-course"));
            return;
        }
        int rung = examRung(p);
        if (rung == 0) {
            p.sendMessage(Lang.msg("license.test-not-yet"));
            return;
        }
        LicenseSpec.License l = spec.rung(rung);
        LicenseSpec.Test t = l.test();
        org.bukkit.World w = Bukkit.getWorld(course.world());
        if (w == null || !w.equals(p.getWorld()) || p.getLocation().distance(new org.bukkit.Location(w, course.x(), course.y(), course.z())) > 40) {
            p.sendMessage(Lang.msg("license.test-far", "where", (int) course.x() + ", " + (int) course.y() + ", " + (int) course.z()));
            return;
        }
        if (p.isInsideVehicle()) {
            p.sendMessage(Lang.msg("license.test-get-out"));
            return;
        }
        VehicleModule vm = core.vehicles();
        var item = vm == null ? java.util.Optional.<dev.stsv.core.content.CustomItem>empty() : core.content().item(t.vehicle());
        if (item.isEmpty()) {
            p.sendMessage(Lang.msg("license.test-no-course"));
            return;
        }
        String fee = dev.stsv.core.economy.EconomyModule.format(t.fee());
        if (!sure) {
            Component go = Lang.mm("license.test-go").clickEvent(net.kyori.adventure.text.event.ClickEvent.callback(x -> {
                if (x instanceof Player q) startExam(q, true);
            }, o -> o.uses(1).lifetime(java.time.Duration.ofMinutes(2))));
            p.sendMessage(Lang.msg("license.test-ask", "license", l.tag(), "fee", fee, "gates", course.gates().size(), "seconds", t.seconds(),
                    "bumps", t.bumps(), "car", dev.stsv.core.util.Text.plain(item.get().name())).append(Component.space()).append(go));
            return;
        }
        if (t.fee() > 0 && !core.economy().move(p.getUniqueId(), null, t.fee(), dev.stsv.core.economy.EconomyStore.Kind.SINK, "license_test", l.name())) {
            p.sendMessage(Lang.msg("license.test-money", "fee", fee));
            return;
        }
        org.bukkit.Location back = p.getLocation().clone();
        long car = vm.spawnTemporary(item.get(), w, course.x(), course.y(), course.z(), course.yaw(), null, p);
        if (car == 0) {
            if (t.fee() > 0) core.economy().move(null, p.getUniqueId(), t.fee(), dev.stsv.core.economy.EconomyStore.Kind.FAUCET, "license_test_refund", l.name());
            p.sendMessage(Lang.msg("license.test-blocked"));
            return;
        }
        Exam e = new Exam();
        e.rung = rung;
        e.car = car;
        e.ticksLeft = t.seconds() * 20;
        e.back = back;
        exams.put(p.getUniqueId(), e);
        p.sendMessage(Lang.msg("license.test-start", "license", l.tag(), "gates", course.gates().size(), "seconds", t.seconds()));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.0f);
    }

    private void examTick() {
        if (exams.isEmpty()) return;
        VehicleModule vm = core.vehicles();
        for (UUID u : List.copyOf(exams.keySet())) {
            Exam e = exams.get(u);
            Player p = Bukkit.getPlayer(u);
            if (p == null || vm == null || !vm.temporaryAlive(e.car)) {
                endExam(u, "license.test-fail-car");
                continue;
            }
            LicenseSpec.Test t = spec.rung(e.rung).test();
            e.ticksLeft -= TEST_TICKS;
            VehicleModule.Driven d = vm.drivenBy(p);
            if (d == null) {
                e.away += TEST_TICKS;
                if (e.away >= 60) {
                    endExam(u, "license.test-fail-out");
                    continue;
                }
            } else {
                e.away = 0;
                if (d.bumped() && !e.wasBumped) {
                    e.bumps++;
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.9f, 0.6f);
                    if (e.bumps > t.bumps()) {
                        endExam(u, "license.test-fail-bump");
                        continue;
                    }
                }
                e.wasBumped = d.bumped();
                if (course.passes(e.gate, d.x(), d.y(), d.z())) {
                    e.gate++;
                    p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.0f + 0.05f * e.gate);
                    if (e.gate >= course.gates().size()) {
                        pass(p, e);
                        continue;
                    }
                }
            }
            if (e.ticksLeft <= 0) {
                endExam(u, "license.test-fail-time");
                continue;
            }
            showGate(p, e.gate);
            HudModule.flash(p, Lang.mm("license.test-hud", "gate", e.gate + 1, "gates", course.gates().size(), "seconds", (e.ticksLeft + 19) / 20,
                    "bumps", e.bumps, "max", t.bumps()), 400);
        }
    }

    /** The next gate as a ring of sparks only this player sees, and the one after it fainter. */
    private void showGate(Player p, int i) {
        for (int k = 0; k < 2 && i + k < course.gates().size(); k++) {
            double[] g = course.gates().get(i + k);
            org.bukkit.Particle part = k == 0 ? org.bukkit.Particle.HAPPY_VILLAGER : org.bukkit.Particle.END_ROD;
            int n = k == 0 ? 16 : 8;
            for (int j = 0; j < n; j++) {
                double a = Math.PI * 2 * j / n;
                p.spawnParticle(part, g[0] + Math.cos(a) * LicenseCourse.GATE_RADIUS, g[1] + 0.3, g[2] + Math.sin(a) * LicenseCourse.GATE_RADIUS, 1, 0, 0, 0, 0);
            }
            if (k == 0) p.spawnParticle(org.bukkit.Particle.END_ROD, g[0], g[1] + 2.5, g[2], 2, 0.1, 0.4, 0.1, 0);
        }
    }

    private void pass(Player p, Exam e) {
        LicenseSpec.Held h = held(p.getUniqueId());
        endExam(p.getUniqueId(), null);
        if (h.rung() < e.rung) give(p, h, e.rung);
        eco.kv().remove(READY + p.getUniqueId());
        p.sendMessage(Lang.msg("license.test-pass", "license", spec.rung(e.rung).tag(), "bumps", e.bumps));
        Bukkit.getScheduler().runTaskLater(eco, () -> { if (p.isOnline()) promote(p); }, 40);
    }

    /** Ends a test: the car goes, the player stands where they began; why = the fail message (null: passed or quietly). */
    private void endExam(UUID u, String why) {
        Exam e = exams.remove(u);
        if (e == null) return;
        VehicleModule vm = core.vehicles();
        if (vm != null) vm.removeTemporary(e.car);
        Player p = Bukkit.getPlayer(u);
        if (p == null || !p.isOnline()) return;
        if (!p.isDead() && e.back.getWorld() != null) p.teleport(e.back);
        p.setFallDistance(0);
        if (why != null) {
            p.sendMessage(Lang.msg(why, "gate", e.gate, "gates", course == null ? 0 : course.gates().size()));
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
        }
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        endExam(e.getPlayer().getUniqueId(), null);
    }

    /** /면허 시험장 출발 · 점 · 빼기 · 보기 · 지우기 (admin): the start where the car stands, then the gates in order. */
    private void adminCourse(Player p, String what) {
        org.bukkit.Location l = p.getLocation();
        switch (what) {
            case "출발" -> {
                course = new LicenseCourse(l.getWorld().getName(), l.getBlockX() + 0.5, l.getY(), l.getBlockZ() + 0.5, l.getYaw(), List.of());
                save();
                p.sendMessage(Lang.msg("license.course-start"));
            }
            case "점" -> {
                if (course == null || !course.world().equals(l.getWorld().getName())) {
                    p.sendMessage(Lang.msg("license.course-usage"));
                    return;
                }
                course = course.withGate(l.getX(), l.getY(), l.getZ());
                save();
                p.sendMessage(Lang.msg("license.course-gate", "n", course.gates().size()));
            }
            case "빼기" -> {
                if (course == null || course.gates().isEmpty()) return;
                course = new LicenseCourse(course.world(), course.x(), course.y(), course.z(), course.yaw(),
                        List.copyOf(course.gates().subList(0, course.gates().size() - 1)));
                save();
                p.sendMessage(Lang.msg("license.course-gate", "n", course.gates().size()));
            }
            case "보기" -> {
                if (course == null) {
                    p.sendMessage(Lang.msg("license.course-none"));
                    return;
                }
                p.sendMessage(Lang.msg("license.course-info", "where", (int) course.x() + ", " + (int) course.y() + ", " + (int) course.z(),
                        "n", course.gates().size()));
                for (int i = 0; i < course.gates().size(); i++) showGate(p, i);
            }
            case "지우기" -> {
                course = null;
                eco.kv().remove(COURSE);
                p.sendMessage(Lang.msg("license.course-cleared"));
            }
            default -> p.sendMessage(Lang.msg("license.course-usage"));
        }
    }

    private void save() {
        eco.kv().set(COURSE, course.encode());
    }

    private void show(Player p) {
        LicenseSpec.Held h = held(p.getUniqueId());
        p.sendMessage(Lang.msg("license.title"));
        for (int i = 1; i <= spec.size(); i++) {
            LicenseSpec.License l = spec.rung(i);
            String drives = drives(l);
            if (i <= h.rung()) {
                long t = i - 1 < h.since().size() ? h.since().get(i - 1) : 0;
                p.sendMessage(Lang.mm("license.line-have", "license", l.tag(), "drives", drives, "day", t == 0 ? "-" : DAY.format(Instant.ofEpochMilli(t))));
            } else if (i == h.rung() + 1) {
                p.sendMessage(Lang.mm("license.line-next", "license", l.tag(), "drives", drives));
                p.sendMessage(Lang.mm("license.line-need", "need", needText(p, l.need())));
                if (testNeeded(i)) p.sendMessage(Lang.mm(examRung(p) == i ? "license.line-test-ready" : "license.line-test",
                        "fee", dev.stsv.core.economy.EconomyModule.format(l.test().fee())));
            } else {
                p.sendMessage(Lang.mm("license.line-locked", "license", l.tag(), "drives", drives));
            }
        }
    }

    private String drives(LicenseSpec.License l) {
        List<String> gens = new ArrayList<>();
        for (int g : l.generations()) gens.add(String.valueOf(g));
        StringBuilder b = new StringBuilder(gens.isEmpty() ? "" : String.join("·", gens) + "세대");
        for (String v : l.vehicles()) {
            String name = core.content().item(v).map(ci -> dev.stsv.core.util.Text.plain(ci.name())).orElse(null);
            if (name != null) b.append(b.isEmpty() ? "" : ", ").append(name);
        }
        return b.toString();
    }

    private String needText(Player p, LicenseSpec.Need n) {
        LicenseSpec.Progress pr = core.profiles() != null && core.profiles().statsLoaded(p.getUniqueId()) ? progress(p, n)
                : new LicenseSpec.Progress(false, 0, 0, 0, 0);
        List<String> parts = new ArrayList<>();
        if (n.guide() != null) parts.add(Lang.raw(pr.guide() ? "license.need-guide-done" : "license.need-guide"));
        if (n.level() > 0) parts.add(Lang.raw("license.need-level", "now", Math.min(pr.level(), n.level()), "need", n.level()));
        List<String> ways = new ArrayList<>();
        if (n.dock() > 0) {
            List<String> gens = new ArrayList<>();
            for (int g : n.dockWith()) gens.add(String.valueOf(g));
            ways.add(Lang.raw("license.need-dock", "gens", String.join("·", gens), "now", (long) Math.min(pr.dock(), n.dock()), "need", n.dock()));
        }
        if (n.bus() > 0) ways.add(Lang.raw("license.need-bus", "now", (long) Math.min(pr.bus(), n.bus()), "need", n.bus()));
        if (n.fish() > 0) ways.add(Lang.raw("license.need-fish", "now", (long) Math.min(pr.fish(), n.fish()), "need", n.fish()));
        if (!ways.isEmpty()) parts.add(String.join(Lang.raw("license.need-or"), ways));
        return String.join(Lang.raw("license.need-and"), parts);
    }

    private void adminSet(Player p, String name, String rungText) {
        org.bukkit.OfflinePlayer t = Bukkit.getOfflinePlayerIfCached(name);
        int rung;
        try {
            rung = Integer.parseInt(rungText);
        } catch (NumberFormatException e) {
            rung = -1;
        }
        if (t == null || rung < 0 || rung > spec.size()) {
            p.sendMessage(Lang.msg("license.admin-usage", "max", spec.size()));
            return;
        }
        LicenseSpec.Held h = held(t.getUniqueId());
        LicenseSpec.Held next = rung <= h.rung() ? new LicenseSpec.Held(rung, h.since().subList(0, Math.min(rung, h.since().size())))
                : h.upTo(rung, now());
        eco.kv().set(KV + t.getUniqueId(), next.encode());
        p.sendMessage(Lang.msg("license.admin-set", "player", name, "license", rung == 0 ? Lang.raw("license.none") : spec.rung(rung).tag()));
    }
}
