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
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy.MM.dd").withZone(ZoneId.of("Asia/Seoul"));

    private LicenseSpec spec = LicenseSpec.NONE;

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
        every(20 * 30, this::tick);
    }

    @Override
    protected void stop() {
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
        while (to < spec.size() && LicenseSpec.met(spec.rung(to + 1).need(), progress(p, spec.rung(to + 1).need()))) to++;
        if (to > h.rung()) give(p, h, to);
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
        show(p);
    }

    public List<String> complete(String[] a) {
        return List.of();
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
