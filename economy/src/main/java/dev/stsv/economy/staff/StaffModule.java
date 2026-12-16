package dev.stsv.economy.staff;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.gui.menu.MenuHandler;
import dev.stsv.core.gui.menu.MenuSpec;
import dev.stsv.core.gui.menu.MenuView;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.core.vehicle.VehicleStore;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.util.Players;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 직원 (README "회사 · 공장" 직원): the workers of a 3단계 공장 or more. /직원 lists them: 고용 공고 (a worker with three
 * stats rolled: 속도 · 꼼꼼함 · 행운), 숙소 (how many one keeps), 쉬프트 + 우클릭 twice on one fires them. The best of each stat among
 * the shift (the best {@link #SHIFT}) works at the owner's line: FactoryModule reads {@link #best} and {@link #shift}.
 * <p>
 * Until 3.173.0 these were 기사 who also drove: their rows are read as workers (their 교육 and level folded into the stats
 * once), and the vehicles still out on a run are brought back where they left from.
 */
public final class StaffModule extends EcoModule {

    public static final String MENU = "economy:staff";
    /** The factory stage from which players keep 직원 (3단계 자동화). */
    public static final int FACTORY_STAGE = 3;
    /** How many of an owner's staff work a line at most (투입 · 가공 · 포장 · 적재). */
    public static final int SHIFT = 12;
    static final String HIRE = "staff_hire", DORM = "staff_dorm";

    private StaffSpec spec = StaffSpec.NONE;
    private WorkerStore store;
    private final Map<Long, Worker> workers = new LinkedHashMap<>();
    private final Map<UUID, Integer> dorms = new HashMap<>();
    private final Set<UUID> hiring = new HashSet<>();

    public StaffModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "economy-staff";
    }

    @Override
    protected void start() {
        load();
        store = new WorkerStore(core.db());
        store.init();
        int folded = 0;
        for (WorkerStore.Row r : store.all()) {
            Worker w = r.worker();
            if (r.old()) {
                double[] st = StaffSpec.fold(w.speed, w.care, w.luck, r.edu(), r.xp());
                w.speed = st[0];
                w.care = st[1];
                w.luck = st[2];
                store.save(w);
                folded++;
            }
            String named = renamed(w.name, spec.title(w.stats()));
            if (named != null && !named.equals(w.name)) {
                w.name = named;   // the title follows the stats (3.184.0)
                store.save(w);
            }
            workers.put(w.id, w);
        }
        dorms.putAll(store.dorms());
        if (folded > 0) eco.getLogger().info("[직원] 예전 기사 " + folded + "명을 공장 직원으로 바꿈 (교육 · 레벨은 능력치에 더함)");
        // the vehicles still out on an old run: home again where they left from
        Bukkit.getScheduler().runTaskLater(eco, this::bringHome, 100L);
        admin();
        eco.onReset(() -> {
            workers.clear();
            dorms.clear();
            store.reset();
        });
        eco.getLogger().info("직원 " + workers.size() + "명");
    }

    @Override
    public void reload() {
        load();
    }

    private void load() {
        List<String> problems = new ArrayList<>();
        spec = StaffSpec.parse(eco.data("factory.yml").getConfigurationSection("staff"), problems);
        problems.forEach(p -> eco.getLogger().warning("[factory.yml] " + p));
    }

    /** A worker's skin as their face looks now (factory.yml staff.faces; the one saved with them if the face is gone). */
    public String skinOf(Worker w) {
        StaffSpec.Face f = spec.faces().get(w.type());
        return f != null && f.skin() != null ? f.skin() : w.skin();
    }

    public StaffSpec spec() {
        return spec;
    }

    /** "운송 담당 김씨" → "숙련공 김씨": the title their stats earn before the surname (the last word). */
    static String renamed(String name, String title) {
        if (name == null || title == null) return name;
        String last = name.contains(" ") ? name.substring(name.lastIndexOf(' ') + 1) : name;
        return title + " " + last;
    }

    private void bringHome() {
        if (core.vehicles() == null) return;
        for (WorkerStore.OldRun r : store.oldRuns()) {
            if (!core.vehicles().isAway(r.vehicle())) {
                store.endOldRun(r.id());
                continue;
            }
            VehicleStore.Row row = core.vehicles().awayRow(r.vehicle());
            World w = row == null || row.pos() == null ? null : Bukkit.getWorld(row.pos().world());
            if (w == null) {
                eco.getLogger().warning("[직원] 예전 운송 #" + r.id() + ": 차 #" + r.vehicle() + " 을(를) 세울 곳을 몰라 그대로 둠");
                continue;
            }
            Location at = new Location(w, row.pos().x(), row.pos().y(), row.pos().z(), row.pos().yaw(), 0);
            core.vehicles().returnFromAway(r.vehicle(), at, at.getYaw(), ok -> {
                if (Boolean.TRUE.equals(ok)) {
                    store.endOldRun(r.id());
                    eco.getLogger().info("[직원] 예전 운송 #" + r.id() + ": 차 #" + r.vehicle() + " 을(를) 떠난 자리로 돌려놓음");
                }
            });
        }
    }

    // ------------------------------------------------------------------------------------------ reading

    /** An owner's workers, oldest first. */
    public List<Worker> of(UUID owner) {
        List<Worker> out = new ArrayList<>();
        for (Worker w : workers.values()) if (w.owner.equals(owner)) out.add(w);
        return out;
    }

    /** The workers on shift at this owner's lines (one at each place: ① ~ ④ of each line), best first, at most {@link #SHIFT}. */
    public List<Worker> shift(UUID owner) {
        List<Worker> out = of(owner);
        out.sort(Comparator.comparingDouble((Worker w) -> -w.sum()).thenComparingLong(w -> w.id));
        return out.size() > SHIFT ? List.copyOf(out.subList(0, SHIFT)) : out;
    }

    /** The best of each stat on this owner's shift: {속도, 꼼꼼함, 행운} (0 with nobody). */
    public double[] best(UUID owner) {
        double[] best = new double[3];
        for (Worker w : shift(owner)) {
            double[] st = w.stats();
            for (int i = 0; i < 3; i++) best[i] = Math.max(best[i], st[i]);
        }
        return best;
    }

    /** How many workers an owner may keep. */
    public int dorm(UUID owner) {
        return Math.min(spec.dormMax(), dorms.getOrDefault(owner, spec.dormBase()));
    }

    /** May this player keep 직원: an admin, or the owner of a 3단계 공장 or more. */
    public boolean mayManage(Player p) {
        if (p.hasPermission("stsv.economy.admin")) return true;
        var f = eco.factory();
        var c = f == null ? null : f.company(p.getUniqueId());
        return c != null && c.stage >= FACTORY_STAGE;
    }

    // ------------------------------------------------------------------------------------------ hiring · dorm · firing

    /** A new worker drawn (not stored): a face, a name and three stats. */
    Worker draw(UUID owner, double[] stats) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        List<StaffSpec.Face> faces = new ArrayList<>(spec.faces().values());
        StaffSpec.Face face = faces.get(r.nextInt(faces.size()));
        String surname = spec.surnames().get(r.nextInt(spec.surnames().size()));
        double[] st = stats != null ? stats : new double[]{spec.roll(r.nextDouble()), spec.roll(r.nextDouble()), spec.roll(r.nextDouble())};
        return new Worker(0, owner, spec.title(st) + " " + surname + "씨", face.id(), face.skin(), st[0], st[1], st[2], now());
    }

    /** 고용 공고: null = hired (the result comes in a message), else why not (a message key). */
    private String hire(Player p, MenuView v) {
        UUID u = p.getUniqueId();
        if (hiring.contains(u)) return "staff.busy";
        if (of(u).size() >= dorm(u)) return "staff.dorm-full";
        if (!core.economy().withdraw(u, spec.hire(), HIRE)) return "staff.no-money";
        Worker w = draw(u, null);
        hiring.add(u);
        store.add(w).whenComplete((saved, err) -> sync(() -> {
            hiring.remove(u);
            if (err != null || saved == null) {
                core.economy().deposit(u, spec.hire(), HIRE + "_refund");
                eco.getLogger().log(java.util.logging.Level.WARNING, "[직원] 고용 저장 실패", err);
                if (p.isOnline()) p.sendMessage(Lang.msg("staff.error"));
                return;
            }
            workers.put(saved.id, saved);
            eco.getLogger().info("[직원] " + p.getName() + " 님이 " + saved.name + " 고용 (" + two(saved.speed) + " " + two(saved.care) + " "
                    + two(saved.luck) + ")");
            if (p.isOnline()) {
                p.sendMessage(Lang.msg("staff.hired", "name", saved.name, "speed", two(saved.speed), "care", two(saved.care), "luck", two(saved.luck)));
                boolean great = Math.max(saved.speed, Math.max(saved.care, saved.luck)) >= 0.9;
                p.playSound(p.getLocation(), great ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_VILLAGER_YES, 0.7f, 1.2f);
            }
            if (v != null && p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() == v) v.refresh();
        }));
        return null;
    }

    private String growDorm(Player p) {
        UUID u = p.getUniqueId();
        int now = dorm(u);
        if (now >= spec.dormMax()) return "staff.dorm-max";
        if (!core.economy().withdraw(u, spec.dormPrice(), DORM)) return "staff.no-money";
        dorms.put(u, now + 1);
        store.dorm(u, now + 1);
        p.sendMessage(Lang.msg("staff.dorm-grown", "slots", now + 1));
        p.playSound(p.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.8f, 1.0f);
        return null;
    }

    private void fire(Player p, Worker w) {
        workers.remove(w.id);
        store.delete(w.id);
        eco.getLogger().info("[직원] " + p.getName() + " 님이 " + w.name + " 해고");
        p.sendMessage(Lang.msg("staff.fired", "name", w.name));
    }

    // ------------------------------------------------------------------------------------------ text

    static String two(double v) {
        return String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    /** One decimal, or two under 1 ("0.35", "2.5"). */
    static String pct(double fraction) {
        double v = fraction * 100;
        return v < 1 ? String.format(java.util.Locale.ROOT, "%.2f", v) : DOT.format(v);
    }

    private static final java.text.DecimalFormat DOT = new java.text.DecimalFormat("0.#");

    static String bar(double v) {
        int n = (int) Math.clamp(Math.round(v * 10), 0, 10);
        return "<green>" + "■".repeat(n) + "<dark_gray>" + "■".repeat(10 - n);
    }

    /** A head with a worker's face (its skin: a texture key, " slim" after it for the slim model); none: a plain head. */
    static ItemStack head(String skin) {
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        if (skin == null || skin.isBlank()) return it;
        boolean slim = skin.endsWith(" slim");
        String key = slim ? skin.substring(0, skin.length() - 5).trim() : skin.trim();
        try {
            it.setData(io.papermc.paper.datacomponent.DataComponentTypes.PROFILE, io.papermc.paper.datacomponent.item.ResolvableProfile
                    .resolvableProfile().skinPatch(sp -> sp.body(net.kyori.adventure.key.Key.key(key))
                            .model(slim ? org.bukkit.profile.PlayerTextures.SkinModel.SLIM : org.bukkit.profile.PlayerTextures.SkinModel.CLASSIC)).build());
        } catch (RuntimeException e) {
            // (a bad key in factory.yml: the mannequin warns when it is drawn)
        }
        return it;
    }

    /** A worker standing at a line: a still, unhittable mannequin with its face and a name over it (not saved). */
    public static Mannequin mannequin(Location at, String skin, String label, java.util.logging.Logger log) {
        return mannequin(at, skin, label, log, null);
    }

    /** As above; `more` sets it up further before it is sent to anyone (a pose, a hidden name). */
    public static Mannequin mannequin(Location at, String skin, String label, java.util.logging.Logger log,
                                      java.util.function.Consumer<Mannequin> more) {
        return at.getWorld().spawn(at, Mannequin.class, x -> {
            x.setPersistent(false);
            x.setInvulnerable(true);
            x.setGravity(false);
            x.setSilent(true);
            x.setImmovable(true);
            x.setCollidable(false);
            x.setRemoveWhenFarAway(false);
            x.customName(Text.mm(label));
            x.setCustomNameVisible(true);
            x.setDescription(net.kyori.adventure.text.Component.empty());   // no "NPC" line under the name
            if (skin == null) {
                if (more != null) more.accept(x);
                return;
            }
            boolean slim = skin.endsWith(" slim");
            String key = slim ? skin.substring(0, skin.length() - 5).trim() : skin.trim();
            try {
                x.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile().name("stsv_driver")
                        .skinPatch(sp -> sp.body(net.kyori.adventure.key.Key.key(key))
                                .model(slim ? org.bukkit.profile.PlayerTextures.SkinModel.SLIM : org.bukkit.profile.PlayerTextures.SkinModel.CLASSIC)).build());
            } catch (RuntimeException e) {
                log.warning("[factory.yml] 직원 스킨 키가 잘못됨: " + skin);
            }
            if (more != null) more.accept(x);
        });
    }

    /** A worker as a card: the three stats as bars, what it does at a line, whether it is on the shift. */
    ItemStack card(Worker w) {
        ItemStack it = head(skinOf(w));
        double[] fx = spec.effects(w.stats());
        List<Component> lore = new ArrayList<>();
        lore.add(Lang.item("staff.card-stat", "stat", Lang.raw("staff.stat-speed"), "bar", bar(w.speed), "v", two(w.speed)));
        lore.add(Lang.item("staff.card-stat", "stat", Lang.raw("staff.stat-care"), "bar", bar(w.care), "v", two(w.care)));
        lore.add(Lang.item("staff.card-stat", "stat", Lang.raw("staff.stat-luck"), "bar", bar(w.luck), "v", two(w.luck)));
        lore.add(Lang.item("staff.card-effect", "speed", pct(fx[0]), "green", pct(fx[1]), "luxury", pct(fx[2])));
        var f = eco.factory();
        String[] place = f == null ? null : f.placeOf(w);
        lore.add(place == null ? Lang.item("staff.state-dorm") : Lang.item("staff.state-line", "line", place[0], "role", place[1]));
        it.editMeta(m -> {
            m.itemName(Lang.item("staff.card-name", "name", w.name));
            m.lore(lore);
            m.setMaxStackSize(1);
        });
        return it;
    }

    // ------------------------------------------------------------------------------------------ /직원

    public void open(Player p) {
        if (!mayManage(p)) {
            p.sendMessage(Lang.msg("staff.factory-only", "stage", FACTORY_STAGE));
            return;
        }
        core.menus().open(p, MENU, new ListMenu());
    }

    /** Two clicks: the first only arms a button (for 5 s). */
    private static final class Armed {
        String action;
        long at;

        boolean on(String a, long now) {
            return a.equals(action) && now - at < 5000;
        }

        boolean click(String a, long now) {
            if (on(a, now)) {
                action = null;
                return true;
            }
            action = a;
            at = now;
            return false;
        }
    }

    private final class ListMenu implements MenuHandler {
        private final Armed armed = new Armed();
        private List<Long> shown = List.of();

        @Override
        public Map<String, String> placeholders(MenuView v) {
            UUID u = v.player().getUniqueId();
            return Map.of("have", String.valueOf(of(u).size()), "all", String.valueOf(dorm(u)));
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            List<Long> ids = new ArrayList<>();
            List<ItemStack> out = new ArrayList<>();
            for (Worker w : of(v.player().getUniqueId())) {
                ids.add(w.id);
                ItemStack card = card(w);
                boolean armedNow = armed.on("fire:" + w.id, now());
                card.editMeta(m -> {
                    List<Component> lore = new ArrayList<>(m.lore() == null ? List.of() : m.lore());
                    lore.add(Lang.item(armedNow ? "staff.card-fire-armed" : "staff.card-fire"));
                    m.lore(lore);
                });
                out.add(card);
            }
            shown = ids;
            if (out.isEmpty()) {
                ItemStack note = new ItemStack(Material.PAPER);
                note.editMeta(m -> m.itemName(Lang.item("staff.list-empty")));
                out.add(note);
            }
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            if (index < 0 || index >= shown.size() || click != ClickType.SHIFT_RIGHT) return;
            long id = shown.get(index);
            Player p = v.player();
            Worker w = workers.get(id);
            if (w == null || !w.owner.equals(p.getUniqueId())) return;
            if (!armed.click("fire:" + id, now())) {
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
                v.refresh();
                return;
            }
            fire(p, w);
            p.playSound(p.getLocation(), Sound.BLOCK_WOODEN_DOOR_CLOSE, 0.7f, 1.0f);
            v.refresh();
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            if (base == null) return null;
            UUID u = v.player().getUniqueId();
            List<Component> lore = new ArrayList<>();
            switch (b.action()) {
                case "staff:hire" -> {
                    lore.add(Lang.item("staff.hire-price", "price", EconomyModule.format(spec.hire())));
                    lore.add(Lang.item("staff.hire-odds", "nine", pct(spec.atLeast(0.9)), "seven", pct(spec.atLeast(0.7))));
                    lore.add(Lang.item("staff.hire-room", "have", of(u).size(), "all", dorm(u)));
                    if (armed.on("staff:hire", now())) lore.add(Lang.item("staff.confirm"));
                    if (of(u).isEmpty()) base.editMeta(m -> m.setEnchantmentGlintOverride(true));
                }
                case "staff:dorm" -> {
                    int now = dorm(u);
                    if (now >= spec.dormMax()) lore.add(Lang.item("staff.dorm-max-lore", "all", now));
                    else lore.add(Lang.item("staff.dorm-lore", "all", now, "price", EconomyModule.format(spec.dormPrice()), "max", spec.dormMax()));
                    if (armed.on("staff:dorm", now())) lore.add(Lang.item("staff.confirm"));
                }
                case "staff:office" -> lore.add(Lang.item("staff.office-lore"));
                case "staff:unplace" -> {
                    lore.add(Lang.item("staff.unplace-lore"));
                    if (armed.on("staff:unplace", now())) lore.add(Lang.item("staff.confirm"));
                }
                case "staff:info" -> {
                    double[] fx = spec.effects(best(u));
                    lore.addAll(Lang.items("staff.info-lore", "shift", SHIFT));
                    lore.add(Lang.item("staff.info-now", "speed", pct(fx[0]), "green", pct(fx[1]), "luxury", pct(fx[2])));
                }
                default -> {
                    return base;
                }
            }
            base.editMeta(m -> m.lore(lore));
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            if (action.equals("staff:office")) {
                if (eco.factory() != null) Bukkit.getScheduler().runTask(eco, () -> eco.factory().openOffice(p));
                return;
            }
            if (action.equals("staff:unplace")) {
                if (!armed.click(action, now())) {
                    p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
                    v.refresh();
                    return;
                }
                if (eco.factory() != null) eco.factory().unplaceAll(p.getUniqueId());
                p.sendMessage(Lang.msg("staff.unplaced"));
                v.refresh();
                return;
            }
            if (!action.equals("staff:hire") && !action.equals("staff:dorm")) return;
            if (!armed.click(action, now())) {
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
                v.refresh();
                return;
            }
            String no = action.equals("staff:hire") ? hire(p, v) : growDorm(p);
            if (no != null) {
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.2f);
                v.refresh();
                v.fail(Lang.mm(no));
                return;
            }
            v.refresh();
        }
    }

    // ------------------------------------------------------------------------------------------ /관리자 직원

    private void admin() {
        dev.stsv.core.command.AdminRegistry.Completer complete = (s, a) -> a.length == 1 ? List.of("지급", "목록")
                : a.length == 2 ? Players.complete(s, a[1]) : a.length <= 5 && a[0].equals("지급") ? List.of("0.5", "0.9", "1") : List.of();
        String usage = "지급 <플레이어> [속도 꼼꼼함 행운] | 목록 <플레이어>";
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, "직원", usage,
                "직원: 직원 주기 (숙소 무시, 능력치를 안 쓰면 고용 공고처럼 굴림) / 그 사람의 직원", this::command, complete);
    }

    private void command(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "" : a[0];
        if (a.length < 2 || !List.of("지급", "목록").contains(sub)) {
            s.sendMessage(Text.msg("<red>/관리자 직원 지급 <플레이어> [속도 꼼꼼함 행운] | 목록 <플레이어>"));
            return;
        }
        double[] stats = null;
        if (sub.equals("지급") && a.length >= 5) {
            try {
                stats = new double[]{Math.clamp(Double.parseDouble(a[2]), 0, 1), Math.clamp(Double.parseDouble(a[3]), 0, 1),
                        Math.clamp(Double.parseDouble(a[4]), 0, 1)};
            } catch (NumberFormatException e) {
                s.sendMessage(Text.msg("<red>능력치는 0 ~ 1 숫자 셋 (속도 꼼꼼함 행운)"));
                return;
            }
        }
        double[] given = stats;
        Players.find(a[1], found -> {
            if (found.isEmpty()) {
                s.sendMessage(Lang.msg("staff.admin-no-player", "player", a[1]));
                return;
            }
            UUID u = found.get();
            if (sub.equals("목록")) {
                List<Worker> list = of(u);
                s.sendMessage(Lang.msg("staff.admin-list", "player", Players.name(u), "count", list.size(), "all", dorm(u)));
                for (Worker w : list) {
                    s.sendMessage(Lang.mm("staff.admin-line", "id", w.id, "name", w.name, "speed", two(w.speed), "care", two(w.care),
                            "luck", two(w.luck)));
                }
                return;
            }
            Worker w = draw(u, given);
            store.add(w).whenComplete((saved, err) -> sync(() -> {
                if (err != null || saved == null) {
                    s.sendMessage(Lang.msg("staff.error"));
                    return;
                }
                workers.put(saved.id, saved);
                s.sendMessage(Lang.msg("staff.admin-given", "player", Players.name(u), "name", saved.name, "speed", two(saved.speed),
                        "care", two(saved.care), "luck", two(saved.luck)));
                eco.getLogger().info("[직원] " + s.getName() + " 님이 " + Players.accountName(u) + " 에게 " + saved.name + " 지급");
                Player t = Bukkit.getPlayer(u);
                if (t != null) t.sendMessage(Lang.msg("staff.hired", "name", saved.name, "speed", two(saved.speed), "care", two(saved.care),
                        "luck", two(saved.luck)));
            }));
        });
    }
}
