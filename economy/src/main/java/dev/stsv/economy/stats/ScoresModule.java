package dev.stsv.economy.stats;

import dev.stsv.core.data.Db;
import dev.stsv.core.nickname.Names;
import dev.stsv.core.util.Text;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.job.JobSpec;
import dev.stsv.economy.util.Days;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * 관리자 성적, the reading half: {@code /관리자 성적 [일수] [플레이어|직업|웹]} in chat, the optional web page
 * (config admin-web, {@link AdminWeb}) and the page exported as a file every few minutes
 * (plugins/STSV-Economy/report/index.html). The tables come from the database on demand, off the main thread, cached
 * for a minute; only the names, jobs, machines and worn accessories are read on the main thread (from memory).
 */
public final class ScoresModule extends EcoModule {

    static final long CACHE_MS = 60_000;
    static final String TOKEN_KEY = "admin-web.token";
    static final String PLACEHOLDER = "/*STSV_DATA*/";

    private record Cached(long at, CompletableFuture<Scores.Board> board) {}

    private final Map<Integer, Cached> cache = new ConcurrentHashMap<>();
    private AdminWeb web;
    private String pageTemplate;

    public ScoresModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "eco-scores";
    }

    @Override
    protected void start() {
        pageTemplate = loadPage();
        core.admin().add(EcoPlugin.ADMIN_OWNER, "성적", "[기간 일수=7] [플레이어|직업|웹 [새토큰]]",
                "관리자 성적: 플레이어별 접속·활동(AFK 제외)·수입·시간당 수입·일의 종류, 직업별 활동 시간당 수입. 웹 = 웹 페이지 주소와 토큰",
                this::command, this::complete);
        if (eco.getConfig().getBoolean("admin-web.enabled")) startWeb();
        if (eco.getConfig().getBoolean("admin-web.export-file")) {
            long every = Math.max(1, eco.getConfig().getLong("admin-web.export-minutes")) * 1200L;
            tasksLater(1200L, this::export);
            every(every, this::export);
        }
    }

    @Override
    protected void stop() {
        if (web != null) web.stop();
        web = null;
        cache.clear();
    }

    private void tasksLater(long ticks, Runnable r) {
        Bukkit.getScheduler().runTaskLater(eco, () -> {
            if (eco.isEnabled()) r.run();
        }, ticks);
    }

    // ------------------------------------------------------------------------------------------
    // The data
    // ------------------------------------------------------------------------------------------

    /** The board of the last `days` days (today included), cached for a minute. */
    public CompletableFuture<Scores.Board> board(int days) {
        long now = System.currentTimeMillis();
        Cached c = cache.get(days);
        if (c != null && now - c.at() < CACHE_MS && !c.board().isCompletedExceptionally()) return c.board();
        CompletableFuture<Scores.Board> f = onMain(() -> snapshot(days)).thenCompose(this::load);
        cache.put(days, new Cached(now, f));
        return f;
    }

    /** What is read on the main thread first: the day numbers, and today's rows as they are in memory. */
    private record Snap(int from, int to, int since, long now, long todayStart, List<Scores.Act> todayAct, List<DetailStore.Row> todayRows,
                        List<DetailStore.JobRow> todayIncome, Map<String, String> jobNames, List<String> dates, int prodSince,
                        List<DetailStore.ProdRow> todayProd, Map<String, Long> dayCaps, long dayDefault, int calendarOffset) {}

    private Snap snapshot(int days) {
        long now = System.currentTimeMillis();
        int today = eco.calendar().day();
        int from = Math.max(1, today - days + 1);
        Days d = eco.calendar().days();
        List<Scores.Act> act = new ArrayList<>();
        eco.activity().store().todayRows().forEach((u, r) -> act.add(new Scores.Act(today, u, r.seconds(), r.income())));
        Map<String, String> jobNames = new LinkedHashMap<>();
        eco.jobs().spec().jobs().forEach((id, j) -> jobNames.put(id, j.name()));
        jobNames.put(WorkModule.AUTO, "자동");   // 일꾼이 만든 것 (WorkModule.automated)
        WorkModule w = eco.work();
        // the REAL date of each day (the calendar can run ahead of it: calendar.offset), "?" when it cannot be told
        List<String> dates = new ArrayList<>();
        for (int i = from; i <= today; i++) dates.add(RealDates.date(w == null ? null : w.realDate(i)));
        Map<String, Long> dayCaps = new HashMap<>();
        long dayDefault = 0;
        if (w != null) {
            ProductionCaps caps = w.caps();
            for (String j : jobNames.keySet()) dayCaps.put(j, caps.day(j));
            dayDefault = caps.dayDefault();
        }
        return new Snap(from, today, w == null ? today + 1 : w.trackedSince(), now, d.dayStart(now), act,
                w == null ? List.of() : w.store().todayRows(), w == null ? List.of() : w.store().todayIncome(), jobNames, dates,
                w == null ? today + 1 : w.productionSince(), w == null ? List.of() : w.store().todayProduction(), dayCaps, dayDefault,
                (int) eco.kv().getLong("calendar.offset", 0));
    }

    private record Loaded(List<Scores.Act> act, List<DetailStore.Row> rows, List<DetailStore.JobRow> income, List<DetailStore.ProdRow> prod,
                          Map<UUID, Map<Integer, Long>> assets) {}

    private CompletableFuture<Scores.Board> load(Snap s) {
        Db db = core.db();
        Days days = eco.calendar().days();
        CompletableFuture<Loaded> rows = db.async(c -> {
            List<Scores.Act> act = new ArrayList<>(Db.query(c, "SELECT day, player, seconds, income FROM eco_activity WHERE day >= ? AND day < ?",
                    rs -> new Scores.Act(rs.getInt(1), UUID.fromString(rs.getString(2)), rs.getLong(3), rs.getLong(4)), s.from(), s.to()));
            act.addAll(s.todayAct());
            List<DetailStore.Row> det = new ArrayList<>();
            List<DetailStore.JobRow> inc = new ArrayList<>();
            int trackedFrom = Math.max(s.from(), s.since());
            if (trackedFrom < s.to()) {
                det.addAll(Db.query(c, "SELECT day, player, active_s, afk_s, mining_s, farming_s, fishing_s, machines_s, hauling_s, building_s, "
                        + "other_s, ores, crops, fish FROM eco_activity_detail WHERE day >= ? AND day < ?", rs -> {
                    long[] v = new long[DetailStore.SIZE];
                    for (int i = 0; i < DetailStore.SIZE; i++) v[i] = rs.getLong(3 + i);
                    return new DetailStore.Row(rs.getInt(1), UUID.fromString(rs.getString(2)), v);
                }, trackedFrom, s.to()));
                inc.addAll(Db.query(c, "SELECT day, player, job, income FROM eco_activity_job WHERE day >= ? AND day < ?",
                        rs -> new DetailStore.JobRow(rs.getInt(1), UUID.fromString(rs.getString(2)), rs.getString(3), rs.getLong(4)), trackedFrom, s.to()));
            }
            det.addAll(s.todayRows());
            inc.addAll(s.todayIncome());
            // before tracking: the sales' producing jobs from the ledger notes (the same split as live)
            if (s.from() < s.since()) {
                long fromTs = s.todayStart() - (long) (s.to() - s.from()) * Days.DAY;
                long toTs = s.todayStart() - (long) (s.to() - s.since()) * Days.DAY;
                String in = String.join(", ", JobIncome.REASONS.stream().map(r -> "'" + r + "'").toList());
                List<Object[]> ledger = Db.query(c, "SELECT at, to_player, amount, reason, note FROM ledger WHERE at >= ? AND at < ? AND reverted = 0 "
                                + "AND to_player IS NOT NULL AND reason IN (" + in + ")",
                        rs -> new Object[]{rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getString(4), rs.getString(5)}, fromTs, toTs);
                Map<String, long[]> sum = new HashMap<>();
                WorkModule w = eco.work();
                for (Object[] r : ledger) {
                    int day = days.day((Long) r[0]);
                    String player = (String) r[1];
                    Map<String, Long> split = JobIncome.split(JobIncome.parse((String) r[3], (String) r[4]), (Long) r[2],
                            w == null ? x -> null : w::jobOf, this::unitValue);
                    split.forEach((job, n) -> sum.computeIfAbsent(day + "|" + player + "|" + job, k -> new long[1])[0] += n);
                }
                sum.forEach((k, v) -> {
                    String[] p = k.split("\\|", 3);
                    inc.add(new DetailStore.JobRow(Integer.parseInt(p[0]), UUID.fromString(p[1]), p[2], v[0]));
                });
            }
            // 생산액 (production value): the days since it was recorded, today's from memory
            List<DetailStore.ProdRow> prod = new ArrayList<>();
            int prodFrom = Math.max(s.from(), s.prodSince());
            if (prodFrom < s.to()) prod.addAll(Db.query(c, DetailStore.PROD_SELECT + " WHERE day >= ? AND day < ?", DetailStore::prodRow, prodFrom, s.to()));
            prod.addAll(s.todayProd());
            // total assets at each day's 05:00 (관리자 자산), for the change over a day: this day's record and the next one's
            Map<UUID, Map<Integer, Long>> assets = new HashMap<>();
            try {
                for (Object[] r : Db.query(c, "SELECT day, player, SUM(value) FROM eco_asset_daily WHERE day >= ? AND day <= ? GROUP BY day, player",
                        rs -> new Object[]{rs.getInt(1), rs.getString(2), rs.getLong(3)}, s.from(), s.to() + 1)) {
                    assets.computeIfAbsent(UUID.fromString((String) r[1]), k -> new HashMap<>()).put((Integer) r[0], (Long) r[2]);
                }
            } catch (java.sql.SQLException | RuntimeException e) {
                // no asset records (관리자 자산 off): the column says 기록 없음
            }
            return new Loaded(act, det, inc, prod, assets);
        });
        return rows.thenCompose(l -> {
            Set<UUID> who = new HashSet<>();
            l.act().forEach(a -> who.add(a.player()));
            l.rows().forEach(r -> who.add(r.player()));
            l.income().forEach(r -> who.add(r.player()));
            l.prod().forEach(r -> who.add(r.player()));
            Scores.ProdData pd = new Scores.ProdData(s.prodSince(), l.prod(), s.dayCaps(), s.dayDefault(), l.assets());
            return onMain(() -> infos(who)).thenApplyAsync(infos -> Scores.build(s.from(), s.to(), s.since(), l.act(), l.rows(), l.income(),
                    infos, s.jobNames(), s.dates(), s.now(), pd).withOffset(s.calendarOffset()));
        });
    }

    private double unitValue(String item) {
        var e = eco.shop() == null ? null : eco.shop().catalog().sell().get(item);
        return e == null ? 1 : e.base();
    }

    /** Main thread: names, jobs (levels, 승급), machines by tier, worn accessories. */
    private Map<UUID, Scores.Info> infos(Set<UUID> who) {
        Map<UUID, Scores.Info> out = new HashMap<>();
        Map<UUID, List<String>> machines = eco.machines() == null ? Map.of() : eco.machines().ownedSummary();
        JobSpec spec = eco.jobs().spec();
        for (UUID u : who) {
            String job = eco.jobs().job(u);
            List<String> jobs = new ArrayList<>();
            for (Map.Entry<String, JobSpec.Job> e : spec.jobs().entrySet()) {
                double xp = eco.jobs().store().xp(u, e.getKey());
                if (xp <= 0 && !e.getKey().equals(job)) continue;
                int gates = eco.jobs().promoted(u, e.getKey());
                jobs.add(e.getValue().name() + " Lv" + spec.levelFor(xp) + (gates > 0 ? " · 승급 " + gates + "회" : "")
                        + (eco.jobs().gated(u, e.getKey()) ? " · 승급 대기" : "") + (e.getKey().equals(job) ? " (지금 직업)" : ""));
            }
            List<String> acc = eco.accessories() == null ? List.of() : eco.accessories().wornSummary(u);
            out.put(u, new Scores.Info(Names.real(u), job, jobs, machines.getOrDefault(u, List.of()), acc));
        }
        return out;
    }

    private <T> CompletableFuture<T> onMain(Supplier<T> s) {
        CompletableFuture<T> f = new CompletableFuture<>();
        Runnable r = () -> {
            try {
                f.complete(s.get());
            } catch (Throwable t) {
                f.completeExceptionally(t);
            }
        };
        if (Bukkit.isPrimaryThread()) r.run();
        else if (!eco.isEnabled()) f.completeExceptionally(new IllegalStateException("plugin disabled"));
        else Bukkit.getScheduler().runTask(eco, r);
        return f;
    }

    // ------------------------------------------------------------------------------------------
    // The page: the web server, the exported file
    // ------------------------------------------------------------------------------------------

    private String loadPage() {
        try (InputStream in = eco.getResource("admin/dashboard.html")) {
            return in == null ? "<!doctype html><p>dashboard.html 없음</p>" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "<!doctype html><p>dashboard.html 읽기 실패</p>";
        }
    }

    /** The page served over the web: fetches its data. */
    String livePage() {
        return pageTemplate.replace(PLACEHOLDER, "");
    }

    /** The token: config admin-web.token, else the one generated and kept in the database. */
    private String token(boolean announce) {
        String t = eco.getConfig().getString("admin-web.token");
        if (t != null && !t.isBlank()) return t.trim();
        String kept = eco.kv().get(TOKEN_KEY);
        if (kept != null && !kept.isBlank()) return kept;
        String made = WebAuth.newToken();
        eco.kv().set(TOKEN_KEY, made);
        if (announce) {
            eco.getLogger().warning("[관리자 웹] 새 토큰을 만들었습니다 (한 번만 보여 줌, 다시 보기: /관리자 성적 웹): " + made);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.hasPermission("stsv.economy.admin")) p.sendMessage(Text.msg("<yellow>[관리자 웹] 새 토큰: <white>" + made));
            }
        }
        return made;
    }

    String url(boolean withToken) {
        String base = eco.getConfig().getString("admin-web.public-url");
        if (base == null || base.isBlank()) {
            String ip = Bukkit.getIp();
            // server-ip is usually blank or 0.0.0.0 on hosting panels: no usable address, so say what to set instead of a dead link
            boolean none = ip == null || ip.isBlank() || ip.equals("0.0.0.0") || ip.equals("::");
            base = "http://" + (none ? "<서버 주소>" : ip) + ":" + eco.getConfig().getInt("admin-web.port");
        }
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + "/" + (withToken ? "?token=" + token(true) : "");
    }

    private void startWeb() {
        String bind = eco.getConfig().getString("admin-web.bind");
        int port = eco.getConfig().getInt("admin-web.port");
        AdminWeb w = new AdminWeb(bind, port, new WebAuth(token(true)), days -> board(days).thenApply(Scores::json), this::livePage, eco.getLogger());
        if (eco.assets() != null) {
            // 관리자 자산 (the 자산 tab): the ranking and history, and one player looked at now
            w.route("/assets.json", q -> eco.assets().listJson());
            w.route("/asset.json", q -> {
                String id = WebAuth.param(q, "id");
                try {
                    return id == null ? null : eco.assets().playerJson(java.util.UUID.fromString(id));
                } catch (IllegalArgumentException e) {
                    return null;
                }
            });
        }
        try {
            w.start();
            web = w;
            eco.getLogger().info("[관리자 웹] 켜짐: " + url(false) + " (" + bind + ":" + port + " 에서 기다림, 토큰 필요. 주소와 토큰: /관리자 성적 웹)");
        } catch (IOException | RuntimeException | LinkageError e) {
            eco.getLogger().log(Level.WARNING, "[관리자 웹] 켜지 못했습니다 (" + bind + ":" + port + "). 파일 내보내기는 그대로: "
                    + exportPath(), e);
        }
    }

    Path exportPath() {
        return eco.getDataFolder().toPath().resolve("report").resolve("index.html");
    }

    /** Writes the page with the data of 7, 14 and 30 days inside (opens without the server). */
    private void export() {
        CompletableFuture<Scores.Board> a = board(7), b = board(14), c = board(30);
        CompletableFuture<String> assets = eco.assets() == null ? CompletableFuture.completedFuture("")
                : eco.assets().exportScript().exceptionally(t -> {
                    eco.getLogger().log(Level.WARNING, "[관리자 자산] 내보내기 자료 실패", t);
                    return "";
                });
        CompletableFuture.allOf(a, b, c, assets).thenAcceptAsync(x -> {
            String data = "window.STSV_DATA={\"7\":" + Scores.json(a.join()) + ",\"14\":" + Scores.json(b.join()) + ",\"30\":" + Scores.json(c.join()) + "};"
                    + assets.join();
            try {
                Path out = exportPath();
                Files.createDirectories(out.getParent());
                Path tmp = out.resolveSibling("index.html.tmp");
                Files.writeString(tmp, pageTemplate.replace(PLACEHOLDER, data), StandardCharsets.UTF_8);
                Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                eco.getLogger().warning("[관리자 성적] 파일 내보내기 실패: " + e);
            }
        }).exceptionally(t -> {
            eco.getLogger().log(Level.WARNING, "[관리자 성적] 자료 만들기 실패", t);
            return null;
        });
    }

    // ------------------------------------------------------------------------------------------
    // /관리자 성적
    // ------------------------------------------------------------------------------------------

    private List<String> complete(CommandSender s, String[] args) {
        List<String> out = new ArrayList<>(List.of("7", "14", "30", "웹"));
        out.addAll(eco.jobs().spec().jobs().values().stream().map(JobSpec.Job::name).toList());
        for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        String last = args.length == 0 ? "" : args[args.length - 1];
        return out.stream().filter(x -> x.startsWith(last)).toList();
    }

    private void command(CommandSender s, String[] args) {
        int days = 7;
        String target = null;
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (a.equals("웹")) {
                web(s, i + 1 < args.length ? args[i + 1] : null);
                return;
            }
            if (a.matches("\\d{1,3}")) days = Math.clamp(Integer.parseInt(a), 1, 90);
            else target = a;
        }
        int d = days;
        String t = target;
        s.sendMessage(Text.msg("<gray>성적을 모으는 중..."));
        board(days).whenComplete((b, err) -> sync(() -> {
            if (err != null || b == null) {
                s.sendMessage(Text.msg("<red>성적을 만들지 못했습니다: " + (err == null ? "?" : err.getMessage())));
                eco.getLogger().log(Level.WARNING, "[관리자 성적]", err);
                return;
            }
            if (t == null) ScoresChat.overview(s, b, d);
            else ScoresChat.target(s, b, d, t);
        }));
    }

    private void web(CommandSender s, String arg) {
        if ("새토큰".equals(arg)) {
            String cfg = eco.getConfig().getString("admin-web.token");
            if (cfg != null && !cfg.isBlank()) {
                s.sendMessage(Text.msg("<red>config.yml 의 admin-web.token 을 쓰는 중입니다. 그 값을 바꾸고 서버를 다시 켜세요."));
                return;
            }
            eco.kv().remove(TOKEN_KEY);
            token(false);
            if (web != null) {
                web.stop();
                web = null;
                startWeb();
            }
            s.sendMessage(Text.msg("<green>새 토큰을 만들었습니다. 예전 주소·로그인은 더 이상 열리지 않습니다."));
        }
        boolean on = web != null;
        s.sendMessage(Text.msg("<white>관리자 웹 페이지: " + (on ? "<green>켜짐" : eco.getConfig().getBoolean("admin-web.enabled") ? "<red>켜지 못함 (콘솔 확인)" : "<gray>꺼짐 (config.yml admin-web.enabled)")));
        if (on) {
            String u = url(true);
            String esc = MiniMessage.miniMessage().escapeTags(u);
            s.sendMessage(Text.mm(" <aqua><click:open_url:'" + u + "'><hover:show_text:'열기'>" + esc + "</hover></click></aqua> "
                    + "<gray><click:copy_to_clipboard:'" + u + "'>[복사]</click>"));
            if (u.contains("<서버 주소>")) s.sendMessage(Text.mm(" <yellow>서버 주소를 몰라 링크가 열리지 않습니다. config.yml admin-web.public-url 에 "
                    + "접속 주소를 적어 주세요 (예: http://123.45.67.89:" + eco.getConfig().getInt("admin-web.port") + "). 지금은 [복사] 후 앞부분만 바꿔 열면 됩니다."));
            s.sendMessage(Text.mm(" <dark_gray>주소의 토큰은 비밀번호입니다. 다른 사람에게 보이지 않게. 새로 만들기: /관리자 성적 웹 새토큰"));
        }
        if (eco.getConfig().getBoolean("admin-web.export-file")) s.sendMessage(Text.mm(" <gray>파일: " + MiniMessage.miniMessage().escapeTags(exportPath().toString())
                + " (" + Math.max(1, eco.getConfig().getLong("admin-web.export-minutes")) + "분마다)"));
    }
}
