package dev.stsv.economy.secret;

import dev.stsv.core.util.Text;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.util.Items;
import dev.stsv.economy.util.Players;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

/**
 * 숨은 비밀 (docs/admin/숨은_비밀.md; contents/economy/secrets/*.yml; never in the README). Holds the secrets, their
 * saved stages (eco.kv "secret.<id>.<uuid>.*"), on/off switches, who solved each (one per server), test mode, the
 * player's own records ({@link Memory}) and the things only one player sees ({@link Haunt}).
 * <p>
 * Test mode (/관리자 비밀 테스트): for that player a "day" lasts {@code test-day-seconds}, every chance is 1, hour windows are
 * ignored, and solving neither closes the secret nor tells the server (money is not paid either).
 */
public final class SecretModule extends EcoModule {

    public static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private final Map<String, Secret> secrets = new LinkedHashMap<>();
    private Memory memory;
    private Haunt haunt;
    private Monument monument;
    private Rumors rumors;
    private final Notebook notebook = new Notebook(this);
    private java.util.Set<String> secretItems = java.util.Set.of();
    private String noListing = "";
    private long testDay = 60_000L;
    private boolean sequelOn = true;
    private long sequelTestWeek = 120_000L;
    private long sequelRound = 1000L;
    private org.bukkit.configuration.ConfigurationSection sequelCommon;

    public SecretModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "eco-secret";
    }

    EcoPlugin eco() {
        return eco;
    }

    public dev.stsv.core.STSVPlugin core() {
        return core;
    }

    @Override
    protected void start() {
        memory = new Memory(this);
        haunt = new Haunt(this);
        secrets.clear();
        for (Function<SecretModule, Secret> f : List.<Function<SecretModule, Secret>>of(
                dev.stsv.economy.secret.dongbang.Dongbang::new,
                dev.stsv.economy.secret.letter.Letters::new,
                dev.stsv.economy.secret.designer.Designer::new,
                dev.stsv.economy.secret.usher.Usher::new,
                dev.stsv.economy.secret.fish.EyelessFish::new,
                dev.stsv.economy.secret.lostkey.LostKey::new,
                dev.stsv.economy.secret.doll.Doll::new,
                dev.stsv.economy.secret.scarecrow.Scarecrow::new,
                dev.stsv.economy.secret.jesa.Jesa::new,
                dev.stsv.economy.secret.garage.Garage::new,
                dev.stsv.economy.secret.pager.Pager::new,
                dev.stsv.economy.secret.newcomer.Newcomer::new,
                dev.stsv.economy.secret.dawn.DawnRegular::new)) {
            Secret s = f.apply(this);
            secrets.put(s.id(), s);
        }
        var common = eco.data("secrets/common.yml");
        testDay = Math.max(10, common.getLong("test-day-seconds", 60)) * 1000L;
        sequelCommon = common.getConfigurationSection("sequel");
        sequelOn = common.getBoolean("sequel.enabled", true);
        sequelTestWeek = Math.max(10, common.getLong("sequel.test-week-seconds", 120)) * 1000L;
        sequelRound = Math.max(1, common.getLong("sequel.round", 1000));
        for (Secret s : secrets.values()) {
            try {
                s.load(eco.data("secrets/" + s.id() + ".yml"));
            } catch (RuntimeException e) {
                eco.getLogger().warning("[비밀] " + s.id() + " 설정 오류: " + e);
            }
            Bukkit.getPluginManager().registerEvents(s, eco);
            if (s.sequel() != null) Bukkit.getPluginManager().registerEvents(s.sequel(), eco);
        }
        Bukkit.getPluginManager().registerEvents(memory, eco);
        memory.start();
        every(1200L, memory::sample);   // a module task, so a reload does not leave the old one running
        monument = new Monument(this);
        rumors = new Rumors(this);
        secretItems = new java.util.HashSet<>();
        for (String k : eco.data("items/secrets.yml").getKeys(false)) secretItems.add("economy:" + k);
        noListing = common.getString("no-listing", "<dark_gray>…그건 내놓을 수 없는 물건이다.");
        org.bukkit.configuration.file.YamlConfiguration lang = new org.bukkit.configuration.file.YamlConfiguration();
        lang.set("secret.no-listing", noListing);
        dev.stsv.core.util.Lang.useExtra("STSV-Economy-secrets", lang);
        every(1200L, () -> monument.build());
        every(200L, () -> rumors.tick());
        every(20L, () -> {
            for (Secret s : secrets.values()) {
                if (!enabled(s)) continue;
                try {
                    s.tick();
                } catch (RuntimeException e) {
                    eco.getLogger().log(java.util.logging.Level.WARNING, "[비밀] " + s.id() + " 오류", e);
                }
                // 후속 임무: goes on after the secret is solved (a solved secret is still switched on), for its solver only
                Sequel q = s.sequel();
                if (q == null) continue;
                try {
                    q.tick();
                } catch (RuntimeException e) {
                    eco.getLogger().log(java.util.logging.Level.WARNING, "[비밀] 후속 " + s.id() + " 오류", e);
                }
            }
        });
    }

    @Override
    protected void stop() {
        for (Secret s : secrets.values()) {
            HandlerList.unregisterAll(s);
            for (Player p : Bukkit.getOnlinePlayers()) s.cleanup(p.getUniqueId());
            try {
                s.shutdown();
            } catch (RuntimeException e) {
                eco.getLogger().log(java.util.logging.Level.WARNING, "[비밀] " + s.id() + " 멈춤 정리 오류", e);
            }
            Sequel q = s.sequel();
            if (q == null) continue;
            HandlerList.unregisterAll(q);
            for (Player p : Bukkit.getOnlinePlayers()) q.quiet(p.getUniqueId());
        }
        if (memory != null) {
            memory.save();
            HandlerList.unregisterAll(memory);
        }
        if (haunt != null) haunt.clearAll();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        for (Secret s : secrets.values()) {
            s.cleanup(e.getPlayer().getUniqueId());
            if (s.sequel() != null) s.sequel().quiet(e.getPlayer().getUniqueId());
        }
        haunt.clear(e.getPlayer().getUniqueId());
    }

    /** Stones left behind where the monument used to stand (moved or removed while that chunk was not loaded) go when it loads. */
    @EventHandler
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        if (monument != null) monument.orphans(e.getEntities());
    }

    // ------------------------------------------------------------------------------------------
    // state
    // ------------------------------------------------------------------------------------------

    /** Draws the monument's stones anew now (a stone's text changed), instead of at the next minute. */
    public void redraw() {
        if (monument != null) monument.build();
    }

    /** 수첩 (/수첩): what this player solved and where they are in it. */
    public Notebook notebook() {
        return notebook;
    }

    public Memory memory() {
        return memory;
    }

    public Haunt haunt() {
        return haunt;
    }

    public java.util.Collection<Secret> all() {
        return secrets.values();
    }

    public Optional<Secret> find(String word) {
        if (word == null) return Optional.empty();
        for (Secret s : secrets.values()) if (s.id().equalsIgnoreCase(word) || s.name().replace(" ", "").equals(word.replace(" ", ""))) return Optional.of(s);
        return Optional.empty();
    }

    private static String key(Secret s, UUID u, String k) {
        return "secret." + s.id() + "." + u + "." + k;
    }

    public String get(Secret s, UUID u, String k) {
        return eco.kv().get(key(s, u, k));
    }

    public String get(Secret s, UUID u, String k, String def) {
        return eco.kv().get(key(s, u, k), def);
    }

    public long getLong(Secret s, UUID u, String k, long def) {
        return eco.kv().getLong(key(s, u, k), def);
    }

    public void set(Secret s, UUID u, String k, Object v) {
        eco.kv().set(key(s, u, k), v);
    }

    public void remove(Secret s, UUID u, String k) {
        eco.kv().remove(key(s, u, k));
    }

    public int stage(Secret s, UUID u) {
        return (int) getLong(s, u, "stage", 0);
    }

    public void stage(Secret s, UUID u, int stage) {
        if (stage <= 0) remove(s, u, "stage");
        else set(s, u, "stage", stage);
        set(s, u, "since", System.currentTimeMillis());
    }

    /** When the current stage began (ms). */
    public long since(Secret s, UUID u) {
        return getLong(s, u, "since", 0);
    }

    /** Forgets everything saved for this player in this secret (its 후속 임무 too: the keys share the prefix). */
    public void reset(Secret s, UUID u) {
        s.cleanup(u);
        if (s.sequel() != null) s.sequel().stop(u);   // a going mission gives back what it holds before its notes are deleted
        try {
            s.resetting(u);
        } catch (RuntimeException e) {
            eco.getLogger().log(java.util.logging.Level.WARNING, "[비밀] " + s.id() + " 초기화 전 정리 오류", e);
        }
        eco.kv().removePrefix("secret." + s.id() + "." + u + ".");
    }

    /** Players with a stage in this secret (online only). */
    public List<Player> active(Secret s) {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (stage(s, p.getUniqueId()) > 0) out.add(p);
        return out;
    }

    /**
     * A secret's item (items/secrets.yml) can't go on the 거래소 or the auction: a message key to show, else null. The 낡은 인형
     * has its own refusal in the auction (its ghost); this covers everything else.
     */
    public String refuseListing(org.bukkit.inventory.ItemStack it) {
        if (it == null || it.isEmpty()) return null;
        return secretItems.contains(dev.stsv.economy.util.Items.key(it)) ? "secret.no-listing" : null;
    }

    public boolean enabled(Secret s) {
        String sw = eco.kv().get("secret." + s.id() + ".switch");
        if (sw != null) return sw.equals("on");
        return s.cfg.getBoolean("enabled", true);
    }

    // ---- 후속 임무 (Sequel): common.yml "sequel"

    boolean sequelOn() {
        return sequelOn;
    }

    /** A tester's "week" (ms). */
    long sequelTestWeek() {
        return sequelTestWeek;
    }

    /** Reward money is rounded down to this (a secret's sequel.reward.round wins). */
    long sequelRound() {
        return sequelRound;
    }

    /** The one reward of every 후속 임무: common.yml {@code sequel.reward} (null when the file has none). */
    ConfigurationSection sequelReward() {
        return sequelCommon == null ? null : sequelCommon.getConfigurationSection("reward");
    }

    /** A common line (common.yml sequel.&lt;key&gt;) with a Java default. */
    String sequelLine(String key, String def) {
        return sequelCommon == null ? def : sequelCommon.getString(key, def);
    }

    public boolean closed(Secret s) {
        return eco.kv().has("secret." + s.id() + ".first");
    }

    public Optional<UUID> solver(Secret s) {
        String v = eco.kv().get("secret." + s.id() + ".first");
        try {
            return v == null ? Optional.empty() : Optional.of(UUID.fromString(v));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    // ------------------------------------------------------------------------------------------
    // test mode and time
    // ------------------------------------------------------------------------------------------

    public boolean test(UUID u) {
        return eco.kv().has("secret.test." + u);
    }

    /** A "day" for this player: a real day, or test-day-seconds in test mode. */
    public long day(UUID u) {
        return test(u) ? testDay : 86_400_000L;
    }

    /** A chance (0..1) for this player: 1 in test mode. */
    public boolean roll(UUID u, double chance) {
        return test(u) || ThreadLocalRandom.current().nextDouble() < chance;
    }

    /** Whether now (Korean time) is within [from, to) hours (wrapping past midnight); always true in test mode. */
    public boolean hours(UUID u, int from, int to) {
        if (test(u)) return true;
        int h = ZonedDateTime.now(KST).getHour();
        return from <= to ? h >= from && h < to : h >= from || h < to;
    }

    /** Today's date (Korean time) as a key; in test mode, the test "day" number. */
    public String today(UUID u) {
        return test(u) ? "t" + System.currentTimeMillis() / testDay : LocalDate.now(KST).toString();
    }

    // ------------------------------------------------------------------------------------------
    // the end
    // ------------------------------------------------------------------------------------------

    /**
     * Solved: the rewards in the secret's {@code rewards} section, the anonymous line to everyone, and the secret closes for
     * everyone else. A tester gets the rewards (not the money) and nothing closes.
     */
    public void solve(Secret s, Player p) {
        UUID u = p.getUniqueId();
        boolean test = test(u);
        if (!test && closed(s)) {
            p.sendMessage(Text.msg(s.cfg.getString("too-late", "<dark_gray>…누군가 먼저였다.")));
            return;
        }
        rewards(p, s.cfg.getConfigurationSection("rewards"), test);
        stage(s, u, s.stages() + 1);
        set(s, u, "done", System.currentTimeMillis());
        notebook.tip(p);
        if (test) {
            p.sendMessage(Text.msg("<yellow>[테스트] " + s.name() + " 완료 (서버는 닫히지 않고 공지도 없음, 돈은 안 줌)"));
            return;
        }
        eco.kv().set("secret." + s.id() + ".first", u.toString());
        eco.kv().set("secret." + s.id() + ".first-at", System.currentTimeMillis());
        Bukkit.getScheduler().runTaskLater(eco, () -> monument.build(), 80L);
        String line = s.solvedLine();
        if (line != null && !line.isBlank()) Bukkit.getScheduler().runTaskLater(eco, () -> Bukkit.broadcast(Text.msg(line)), 60L);
        eco.getLogger().info("[비밀] " + s.name() + " 을(를) " + p.getName() + " 이(가) 처음 풀었습니다");
    }

    /**
     * Solved by someone who is not online any more (a sequence that had passed its point of no return when they left, or a
     * restart in the middle of it): the money and the title by account, the stage, and the secret closes. Cosmetics and
     * items need the player and are not given (logged). Not for testers.
     */
    public void solveOffline(Secret s, UUID u, String name) {
        if (closed(s)) return;
        ConfigurationSection r = s.cfg.getConfigurationSection("rewards");
        if (r != null) {
            long money = r.getLong("money", 0);
            if (money > 0) core.economy().deposit(u, money, "secret");
            String title = r.getString("title", "");
            if (!title.isEmpty() && core.profiles() != null) core.profiles().grantTitle(u, title);
            if (!r.getStringList("cosmetics").isEmpty() || !r.getStringList("items").isEmpty()) {
                eco.getLogger().warning("[비밀] " + s.name() + ": " + name + " 이(가) 접속해 있지 않아 치장 · 아이템 보상은 주지 못했습니다 (수동으로 주세요)");
            }
        }
        stage(s, u, s.stages() + 1);
        set(s, u, "done", System.currentTimeMillis());
        eco.kv().set("secret." + s.id() + ".first", u.toString());
        eco.kv().set("secret." + s.id() + ".first-at", System.currentTimeMillis());
        Bukkit.getScheduler().runTaskLater(eco, () -> monument.build(), 80L);
        eco.getLogger().info("[비밀] " + s.name() + " 을(를) " + name + " 이(가) 처음 풀었습니다 (접속해 있지 않은 채로 마무리)");
    }

    /** money, title, cosmetics: [ids], items: ["id amount"] */
    public void rewards(Player p, ConfigurationSection r, boolean test) {
        if (r == null) return;
        UUID u = p.getUniqueId();
        List<String> got = new ArrayList<>();
        long money = r.getLong("money", 0);
        if (money > 0 && !test) {
            core.economy().deposit(u, money, "secret");
            got.add(String.format("%,d G", money));
        }
        String title = r.getString("title", "");
        if (!title.isEmpty() && core.profiles() != null) {
            core.profiles().grantTitle(u, title);
            got.add(core.profiles().title(title).map(t -> t.name()).orElse(title));
        }
        for (String id : r.getStringList("cosmetics")) {
            var c = core.content().item(id).filter(i -> i.cosmetic() != null);
            if (c.isEmpty() || core.cosmetics() == null) {
                eco.getLogger().warning("[비밀] 없는 치장: " + id);
                continue;
            }
            core.cosmetics().grant(p, c.get(), true);
            core.cosmetics().celebrate(p, c.get());
            got.add(c.get().name() == null ? id : c.get().name());
        }
        for (String line : r.getStringList("items")) {
            String[] w = line.trim().split("\\s+");
            if (w[0].isEmpty()) continue;
            int n;
            try {
                n = w.length > 1 ? Integer.parseInt(w[1]) : 1;
            } catch (NumberFormatException e) {
                eco.getLogger().warning("[비밀] 보상 아이템 수량이 잘못됨: " + line);
                n = 1;
            }
            Items.create(w[0], n).ifPresentOrElse(it -> {
                for (ItemStack left : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), left);
                got.add(Items.mmName(it));
            }, () -> eco.getLogger().warning("[비밀] 없는 아이템: " + w[0]));
        }
        if (!got.isEmpty()) {
            p.sendMessage(Text.msg("<gray>받은 것: " + String.join("<gray>, </gray>", got)));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 0.7f);
        }
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 비밀
    // ------------------------------------------------------------------------------------------

    public static final String USAGE = "목록 | 켜기·끄기 <비밀> | 시작 <비밀> [플레이어] | 단계 <비밀> <플레이어> <n> | 연출 <비밀> <장면> [플레이어] | "
            + "상태 <플레이어> | 초기화 <비밀> <플레이어> | 서버초기화 <비밀> | 테스트 [켜기|끄기] [플레이어] | 비석 <세우기|지우기|다시> | 소문 <비밀> [플레이어] | "
            + "후속 <비밀> <시작|상태|초기화|연출 <장면>> [플레이어]";

    public void admin(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "목록" : a[0];
        switch (sub) {
            case "목록" -> {
                s.sendMessage(Text.msg("<gold>숨은 비밀 <gray>(/관리자 비밀 " + USAGE + ")"));
                for (Secret x : secrets.values()) {
                    String who = solver(x).map(u -> Optional.ofNullable(Bukkit.getOfflinePlayer(u).getName()).orElse(u.toString())).orElse("-");
                    s.sendMessage(Text.msg(" <white>" + x.name() + " <dark_gray>(" + x.id() + ") " + (enabled(x) ? "<green>켜짐" : "<red>꺼짐")
                            + " <gray>· 푼 사람 <white>" + who + " <gray>· 진행 중(접속) <white>" + active(x).size() + sequelBrief(x)));
                }
                var bus = eco.bus() == null ? null : eco.bus().secretAgent();
                if (bus != null) {
                    String who = Optional.ofNullable(eco.kv().get("bus.secret.first")).map(v -> {
                        try {
                            return Optional.ofNullable(Bukkit.getOfflinePlayer(UUID.fromString(v)).getName()).orElse(v);
                        } catch (IllegalArgumentException e) {
                            return v;
                        }
                    }).orElse("-");
                    s.sendMessage(Text.msg(" <white>버스 <dark_gray>(bus, 자세히: /관리자 버스 비밀) " + (bus.on() ? "<green>켜짐" : "<red>꺼짐")
                            + " <gray>· 푼 사람 <white>" + who));
                }
            }
            case "켜기", "끄기" -> {
                if (a.length > 1 && (a[1].equals("버스") || a[1].equalsIgnoreCase("bus"))) {
                    eco.kv().set("secret.bus.switch", sub.equals("켜기") ? "on" : "off");
                    s.sendMessage(Text.msg("<green>버스 비밀: " + (sub.equals("켜기") ? "켰어요" : "껐어요 (??? 가 더는 나오지 않음, 기록은 그대로)")));
                    return;
                }
                withSecret(s, a, 1, x -> {
                eco.kv().set("secret." + x.id() + ".switch", sub.equals("켜기") ? "on" : "off");
                if (sub.equals("끄기")) for (Player p : Bukkit.getOnlinePlayers()) {
                    x.cleanup(p.getUniqueId());
                    if (x.sequel() != null) x.sequel().quiet(p.getUniqueId());
                }
                s.sendMessage(Text.msg("<green>" + x.name() + ": " + (sub.equals("켜기") ? "켰어요" : "껐어요 (진행 기록은 그대로, 다시 켜면 이어서)")));
                });
            }
            case "시작" -> withSecret(s, a, 1, x -> online(s, a.length > 2 ? a[2] : null, p -> {
                x.cleanup(p.getUniqueId());
                x.start(p);
                String note = x.startNote(p);
                s.sendMessage(Text.msg("<green>" + p.getName() + ": " + x.name() + (note != null ? " " + note
                        : " 시작 (단계 " + stage(x, p.getUniqueId()) + "/" + x.stages() + ")")));
            }));
            case "단계" -> withSecret(s, a, 1, x -> {
                if (a.length < 4) {
                    s.sendMessage(Text.msg("<red>/관리자 비밀 단계 <비밀> <플레이어> <n>"));
                    return;
                }
                int n;
                try {
                    n = Integer.parseInt(a[3]);
                } catch (NumberFormatException e) {
                    s.sendMessage(Text.msg("<red>숫자로"));
                    return;
                }
                online(s, a[2], p -> {
                    x.cleanup(p.getUniqueId());
                    x.jump(p, Math.max(0, Math.min(x.stages(), n)));
                    s.sendMessage(Text.msg("<green>" + p.getName() + ": " + x.name() + " 단계 " + stage(x, p.getUniqueId()) + "/" + x.stages()));
                });
            });
            case "연출" -> withSecret(s, a, 1, x -> {
                if (a.length < 3) {
                    s.sendMessage(Text.msg("<gray>" + x.name() + " 장면: <white>" + String.join(", ", x.scenes())));
                    return;
                }
                online(s, a.length > 3 ? a[3] : null, p -> {
                    if (!x.scene(s, p, a[2])) s.sendMessage(Text.msg("<red>없는 장면. 있는 것: " + String.join(", ", x.scenes())));
                });
            });
            case "상태" -> {
                if (a.length < 2) {
                    s.sendMessage(Text.msg("<red>/관리자 비밀 상태 <플레이어>"));
                    return;
                }
                findPlayer(s, a[1], found -> {
                    if (found.isEmpty()) {
                        s.sendMessage(Text.msg("<red>없는 플레이어"));
                        return;
                    }
                    UUID u = found.get();
                    s.sendMessage(Text.msg("<gold>" + a[1] + " <gray>테스트 모드 " + (test(u) ? "<yellow>켜짐" : "<white>꺼짐")));
                    for (Secret x : secrets.values()) {
                        int st = stage(x, u);
                        String extra = x.status(u);
                        s.sendMessage(Text.msg(" <white>" + x.name() + " <gray>단계 <white>" + (st > x.stages() ? "완료" : st + "/" + x.stages())
                                + (extra.isEmpty() ? "" : " <gray>· " + extra)));
                    }
                });
            }
            case "초기화" -> withSecret(s, a, 1, x -> {
                if (a.length < 3) {
                    s.sendMessage(Text.msg("<red>/관리자 비밀 초기화 <비밀> <플레이어>"));
                    return;
                }
                findPlayer(s, a[2], found -> {
                    if (found.isEmpty()) {
                        s.sendMessage(Text.msg("<red>없는 플레이어"));
                        return;
                    }
                    reset(x, found.get());
                    s.sendMessage(Text.msg("<green>" + a[2] + ": " + x.name() + " 기록을 지웠어요 (처음부터)"));
                });
            });
            case "서버초기화" -> withSecret(s, a, 1, x -> {
                // nobody is the solver any more: their 후속 임무 stops (what it holds goes back; the count stays)
                if (x.sequel() != null) solver(x).ifPresent(old -> x.sequel().stop(old));
                eco.kv().remove("secret." + x.id() + ".first");
                eco.kv().remove("secret." + x.id() + ".first-at");
                try {
                    x.serverReset();
                } catch (RuntimeException e) {
                    eco.getLogger().log(java.util.logging.Level.WARNING, "[비밀] " + x.id() + " 서버초기화 정리 오류", e);
                }
                monument.build();
                s.sendMessage(Text.msg("<green>" + x.name() + ": 다시 열었어요 (푼 사람 기록만 지움, 각자의 진행은 그대로)"));
            });
            case "비석" -> {
                String what = a.length > 1 ? a[1] : "";
                switch (what) {
                    case "세우기" -> online(s, null, p -> {
                        monument.set(p.getLocation());
                        s.sendMessage(Text.msg("<green>숨은 비밀 기념비를 세웠어요 (비석 " + monument.stones().size() + "개, 바라보는 쪽 앞 " + (int) Monument.RADIUS + "칸에 반원으로). 다시 세우면 옮겨져요"));
                    });
                    case "지우기" -> {
                        monument.remove();
                        s.sendMessage(Text.msg("<green>기념비를 치웠어요"));
                    }
                    case "다시" -> {
                        if (monument.place().isEmpty()) {
                            s.sendMessage(Text.msg("<red>세워 둔 기념비가 없어요 (그 월드가 없거나). /관리자 비밀 비석 세우기"));
                            return;
                        }
                        monument.build();
                        s.sendMessage(Text.msg("<green>기념비를 다시 그렸어요"));
                    }
                    default -> s.sendMessage(Text.msg("<red>/관리자 비밀 비석 <세우기|지우기|다시> <gray>(세우기: 내가 선 자리 · 보는 방향)"));
                }
            }
            case "소문" -> online(s, a.length > 2 ? a[2] : null, p -> {
                if (a.length < 2 || !rumors.tell(p, a[1])) s.sendMessage(Text.msg("<red>/관리자 비밀 소문 <" + String.join("|", rumorIds()) + "> [플레이어]"));
            });
            case "테스트" -> {
                String mode = a.length > 1 && (a[1].equals("켜기") || a[1].equals("끄기")) ? a[1] : null;
                String who = mode == null ? (a.length > 1 ? a[1] : null) : (a.length > 2 ? a[2] : null);
                online(s, who, p -> {
                    boolean on = mode == null ? !test(p.getUniqueId()) : mode.equals("켜기");
                    if (on) eco.kv().set("secret.test." + p.getUniqueId(), 1);
                    else eco.kv().remove("secret.test." + p.getUniqueId());
                    s.sendMessage(Text.msg("<green>" + p.getName() + ": 비밀 테스트 모드 " + (on ? "<yellow>켜짐</yellow> (하루 = " + testDay / 1000
                            + "초, 확률 100%, 시간 조건 없음, 풀어도 서버에 안 닫힘)" : "꺼짐")));
                });
            }
            case "후속" -> sequelAdmin(s, a);
            default -> s.sendMessage(Text.msg("<red>/관리자 비밀 " + USAGE));
        }
    }

    /** 목록: " · 후속 <이름> <이번 주 상태>" for a secret that has one (the solver's state this week). */
    private String sequelBrief(Secret x) {
        Sequel q = x.sequel();
        if (q == null) return "";
        String state = !q.on() ? "<red>꺼짐" : solver(x).map(u -> "<white>" + SequelState.shown(q.store(u), q.week(u)).word()
                + " <gray>(" + q.count(u) + "번 완료)").orElse("<dark_gray>푼 사람 없음");
        return " <gray>· 후속 <white>" + q.id() + " " + state;
    }

    private static final String SEQUEL_USAGE = "/관리자 비밀 후속 <비밀> <시작|상태|초기화|연출 <장면>> [플레이어]";

    /** /관리자 비밀 후속 <비밀> <시작|상태|초기화|연출 <장면>> [플레이어] (no player = the admin, or for 상태 · 초기화 the solver). */
    private void sequelAdmin(CommandSender s, String[] a) {
        if (a.length < 2) {
            s.sendMessage(Text.msg("<red>" + SEQUEL_USAGE));
            List<String> have = secrets.values().stream().filter(x -> x.sequel() != null).map(x -> x.name().replace(" ", "") + " (" + x.sequel().id() + ")").toList();
            s.sendMessage(Text.msg("<gray>후속 임무가 있는 비밀: <white>" + (have.isEmpty() ? "아직 없음" : String.join("<gray>, <white>", have))));
            return;
        }
        withSecret(s, a, 1, x -> {
            Sequel q = x.sequel();
            if (q == null) {
                s.sendMessage(Text.msg("<red>" + x.name() + " 에는 후속 임무가 없어요"));
                return;
            }
            String what = a.length > 2 ? a[2] : "상태";
            switch (what) {
                case "시작" -> online(s, a.length > 3 ? a[3] : null, p -> {
                    String no = q.begin(p);
                    if (no != null) s.sendMessage(Text.msg("<red>" + x.name() + " 후속: " + no));
                    else s.sendMessage(Text.msg("<green>" + p.getName() + ": " + x.name() + " 후속 「" + q.id() + "」 시작"
                            + (test(p.getUniqueId()) ? " <yellow>(테스트: 한 주 = " + sequelTestWeek / 1000 + "초, 돈은 안 줌)" : "")));
                });
                case "상태" -> sequelTarget(s, x, a.length > 3 ? a[3] : null, (u, name) ->
                        s.sendMessage(Text.msg("<gold>" + x.name() + " 후속 <gray>" + name + (q.on() ? "" : " <red>(꺼짐)") + " <gray>· " + q.describe(u))));
                case "초기화" -> sequelTarget(s, x, a.length > 3 ? a[3] : null, (u, name) -> {
                    q.reset(u);
                    s.sendMessage(Text.msg("<green>" + name + ": " + x.name() + " 후속 기록을 지웠어요 (이번 주에 다시 받을 수 있음, 완료 횟수도 0)"));
                });
                case "연출" -> {
                    if (a.length < 4) {
                        s.sendMessage(Text.msg("<gray>" + x.name() + " 후속 장면: <white>" + String.join(", ", q.scenes())));
                        return;
                    }
                    online(s, a.length > 4 ? a[4] : null, p -> {
                        if (!q.scene(s, p, a[3])) s.sendMessage(Text.msg("<red>없는 장면. 있는 것: " + String.join(", ", q.scenes())));
                    });
                }
                default -> s.sendMessage(Text.msg("<red>" + SEQUEL_USAGE));
            }
        });
    }

    /** The named player (online or not); without a name the secret's solver, else the admin. */
    private void sequelTarget(CommandSender s, Secret x, String name, java.util.function.BiConsumer<UUID, String> then) {
        if (name == null) {
            Optional<UUID> u = solver(x).or(() -> s instanceof Player me ? Optional.of(me.getUniqueId()) : Optional.empty());
            if (u.isEmpty()) s.sendMessage(Text.msg("<red>푼 사람이 없어요. 플레이어 이름을 쓰세요"));
            else then.accept(u.get(), Optional.ofNullable(Bukkit.getOfflinePlayer(u.get()).getName()).orElse(u.get().toString()));
            return;
        }
        findPlayer(s, name, found -> {
            if (found.isEmpty()) s.sendMessage(Text.msg("<red>없는 플레이어"));
            else then.accept(found.get(), name);
        });
    }

    public List<String> adminComplete(CommandSender s, String[] a) {
        List<String> names = secrets.values().stream().map(Secret::name).map(n -> n.replace(" ", "")).toList();
        if (a.length == 1) return List.of("목록", "켜기", "끄기", "시작", "단계", "연출", "상태", "초기화", "서버초기화", "테스트", "비석", "소문", "후속");
        String sub = a[0];
        if (sub.equals("후속")) {
            if (a.length == 2) return secrets.values().stream().filter(x -> x.sequel() != null).map(x -> x.name().replace(" ", "")).toList();
            if (a.length == 3) return List.of("시작", "상태", "초기화", "연출");
            boolean scene = a[2].equals("연출");
            if (a.length == 4) return scene ? find(a[1]).map(Secret::sequel).map(Sequel::scenes).orElse(List.of()) : Players.complete(s, a[3]);
            return a.length == 5 && scene ? Players.complete(s, a[4]) : List.of();
        }
        if (a.length == 2) return switch (sub) {
            case "상태" -> Players.complete(s, a[1]);
            case "테스트" -> java.util.stream.Stream.concat(java.util.stream.Stream.of("켜기", "끄기"), Players.complete(s, a[1]).stream()).toList();
            case "목록" -> List.of();
            case "비석" -> List.of("세우기", "지우기", "다시");
            case "소문" -> rumorIds();
            case "켜기", "끄기" -> java.util.stream.Stream.concat(names.stream(), java.util.stream.Stream.of("버스")).toList();
            default -> names;
        };
        if (a.length == 3) {
            if (sub.equals("연출")) return find(a[1]).map(Secret::scenes).orElse(List.of());
            return Players.complete(s, a[2]);
        }
        if (a.length == 4 && sub.equals("연출")) return Players.complete(s, a[3]);
        if (a.length == 4 && sub.equals("단계")) return find(a[1]).map(x -> {
            List<String> n = new ArrayList<>();
            for (int i = 0; i <= x.stages(); i++) n.add(String.valueOf(i));
            return n;
        }).orElse(List.of());
        return List.of();
    }

    /** Ids a rumor can be about: the bus secret and every secret here. */
    private List<String> rumorIds() {
        List<String> out = new ArrayList<>();
        out.add("bus");
        out.addAll(secrets.keySet());
        return out;
    }

    private void withSecret(CommandSender s, String[] a, int at, java.util.function.Consumer<Secret> then) {
        Optional<Secret> x = a.length > at ? find(a[at]) : Optional.empty();
        if (x.isEmpty()) {
            s.sendMessage(Text.msg("<red>비밀 이름: " + String.join(", ", secrets.values().stream().map(Secret::name).toList())));
            return;
        }
        then.accept(x.get());
    }

    /** "나" (the docs' own example: 초기화 &lt;비밀&gt; 나) is the admin themselves. */
    private static boolean me(CommandSender s, String name) {
        return name == null || (name.equals("나") && s instanceof Player);
    }

    private static void findPlayer(CommandSender s, String name, java.util.function.Consumer<Optional<UUID>> then) {
        if (s instanceof Player me && me(s, name)) then.accept(Optional.of(me.getUniqueId()));
        else Players.find(name, then);
    }

    private static void online(CommandSender s, String name, java.util.function.Consumer<Player> then) {
        // nickname-aware, like the tab completion (Players.complete offers nicknames too)
        Player p = me(s, name) ? (s instanceof Player me ? me : null) : Players.online(name);
        if (p == null) {
            s.sendMessage(Text.msg("<red>" + (name == null ? "플레이어 이름을 쓰세요" : "접속 중인 플레이어가 아니에요")));
            return;
        }
        then.accept(p);
    }
}
