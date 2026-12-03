package dev.stsv.economy.stats;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * 관리자 성적: the per-player and per-job tables of a range of days, from what eco_activity (online time, income),
 * eco_activity_detail (active / AFK, work, counts) and eco_activity_job (sale income per producing job) hold. Pure.
 *
 * <p>Days before activity tracking started ({@code trackedSince}) have online time and income but no active time:
 * they are marked untracked, and the per-active-hour numbers use the tracked days only (income of tracked days /
 * active time).
 */
public final class Scores {

    private Scores() {}

    /** Players with less active time than this are left out of a job's median and top (a few minutes say nothing). */
    public static final long MIN_ACTIVE = 600;

    public record Act(int day, UUID player, long seconds, long income) {}

    /** What a player has now: their name, job (id and line), machines, worn accessories. */
    public record Info(String name, String job, List<String> jobs, List<String> machines, List<String> accessories) {
        public static Info of(String name) {
            return new Info(name, null, List.of(), List.of(), List.of());
        }
    }

    /**
     * 생산액 inputs of a board: since = the first day with production records (days before it: 기록 없음), rows = production per
     * player, job and day, dayCap per job (dayDefault for any other: above it a day is 의심), assets = each player's total assets
     * recorded at a day's 05:00 (eco_asset_daily), by day.
     */
    public record ProdData(int since, List<DetailStore.ProdRow> rows, Map<String, Long> dayCaps, long dayDefault,
                           Map<UUID, Map<Integer, Long>> assets) {
        public static final ProdData NONE = new ProdData(Integer.MAX_VALUE, List.of(), Map.of(), 0, Map.of());

        public long cap(String job) {
            return dayCaps.getOrDefault(job, dayDefault);
        }
    }

    /** One day's 생산액 of one player: G gathered, G added by machines, by job, and 의심 (a job above its day cap). */
    public record DayProd(long gathered, long added, Map<String, Long> jobs, boolean suspect, long clamped) {
        public long total() {
            return Production.add(gathered, added);
        }
    }

    /**
     * One day of one player. v = the detail row (DetailStore layout), null when the day is untracked. prod = the day's 생산액, null
     * before production was recorded; asset = how much their total assets changed over the day (the next day's 05:00 record minus
     * this day's), null when either record is missing.
     */
    public record Day(int day, long online, long income, long[] v, Map<String, Long> jobs, DayProd prod, Long asset) {
        public Day(int day, long online, long income, long[] v, Map<String, Long> jobs) {
            this(day, online, income, v, jobs, null, null);
        }

        public boolean tracked() {
            return v != null;
        }

        /** Sale income (shop, urgent orders, docks, fish auction) split by producing job: what was sold that day. */
        public long sales() {
            long n = 0;
            for (long x : jobs.values()) n = Production.add(n, x);
            return n;
        }
    }

    /**
     * A player's 생산액 over the days with production records in the range: G gathered and added, their active time and sales on
     * those days, by job, the main job by production, how many days, how many of them 의심, how many events were clamped.
     */
    public record Prod(long gathered, long added, long active, long sales, Map<String, Long> jobs, String mainJob, int days,
                       int suspectDays, long clamped) {
        public long total() {
            return Production.add(gathered, added);
        }

        public Double perActiveHour() {
            return active <= 0 ? null : total() * 3600.0 / active;
        }

        /** Sales / production: under 1 = keeping (or still holding) what they make, over 1 = selling stock made before. */
        public Double salesRatio() {
            return total() <= 0 ? null : (double) sales / total();
        }
    }

    public record PlayerScore(UUID id, String name, String mainJob, long online, long trackedOnline, long income, long trackedIncome,
                              long[] v, Map<String, Long> jobs, int trackedDays, List<Day> days, Info info, Prod prod) {
        public long active() {
            return v[DetailStore.ACTIVE];
        }

        public long afk() {
            return v[DetailStore.AFK];
        }

        /** AFK share of the tracked time (null: nothing tracked). */
        public Double afkPct() {
            long t = active() + afk();
            return trackedDays == 0 || t <= 0 ? null : afk() * 100.0 / t;
        }

        public Double perOnlineHour() {
            return online <= 0 ? null : income * 3600.0 / online;
        }

        public Double perActiveHour() {
            return trackedDays == 0 || active() <= 0 ? null : trackedIncome * 3600.0 / active();
        }
    }

    public record JobScore(String job, int players, long active, long online, long income, long attributed, Double median, Double top,
                           long ores, long crops, long fish, long[] work, int prodPlayers, long production, Double prodMedian, Double prodTop) {
        public JobScore(String job, int players, long active, long online, long income, long attributed, Double median, Double top,
                        long ores, long crops, long fish, long[] work) {
            this(job, players, active, online, income, attributed, median, top, ores, crops, fish, work, 0, 0, null, null);
        }

        private Double perHour(long n) {
            return active <= 0 ? null : n * 3600.0 / active;
        }

        public Double oresPerHour() {
            return perHour(ores);
        }

        public Double cropsPerHour() {
            return perHour(crops);
        }

        public Double fishPerHour() {
            return perHour(fish);
        }
    }

    /**
     * dates = the REAL date of each day ("MM.dd", "?" = unknown, {@link RealDates}); calendarOffset = how many days the server
     * calendar runs ahead of real time (0 = none).
     */
    public record Board(int from, int to, int trackedSince, long generated, List<String> dates, List<PlayerScore> players,
                        List<JobScore> jobs, Map<String, String> jobNames, int prodSince, int calendarOffset) {
        public Board(int from, int to, int trackedSince, long generated, List<String> dates, List<PlayerScore> players,
                     List<JobScore> jobs, Map<String, String> jobNames, int prodSince) {
            this(from, to, trackedSince, generated, dates, players, jobs, jobNames, prodSince, 0);
        }

        public int days() {
            return to - from + 1;
        }

        /** "N일차 · 실제 MM.dd" for a day of this board ("?" outside it or unknown). */
        public String label(int day) {
            int i = day - from;
            return day + "일차 · 실제 " + (i >= 0 && i < dates.size() ? dates.get(i) : "?");
        }

        public Board withOffset(int offset) {
            return new Board(from, to, trackedSince, generated, dates, players, jobs, jobNames, prodSince, offset);
        }
    }

    /**
     * The board of days from..to. dates = a label per day (from first), jobNames = job id to its name (the order of the
     * per-job table), infos by player (missing: the uuid as name).
     */
    public static Board build(int from, int to, int trackedSince, List<Act> act, List<DetailStore.Row> rows, List<DetailStore.JobRow> income,
                              Map<UUID, Info> infos, Map<String, String> jobNames, List<String> dates, long now) {
        return build(from, to, trackedSince, act, rows, income, infos, jobNames, dates, now, ProdData.NONE);
    }

    /** As above, with 생산액 (production value). */
    public static Board build(int from, int to, int trackedSince, List<Act> act, List<DetailStore.Row> rows, List<DetailStore.JobRow> income,
                              Map<UUID, Info> infos, Map<String, String> jobNames, List<String> dates, long now, ProdData pd) {
        Map<UUID, Map<Integer, Map<String, long[]>>> prod = new HashMap<>();   // [gathered, added, clamped]
        for (DetailStore.ProdRow r : pd.rows()) {
            if (r.day() < from || r.day() > to || r.day() < pd.since()) continue;
            long[] c = prod.computeIfAbsent(r.player(), k -> new HashMap<>()).computeIfAbsent(r.day(), k -> new TreeMap<>())
                    .computeIfAbsent(r.job(), k -> new long[3]);
            c[0] = Production.add(c[0], r.gathered());
            c[1] = Production.add(c[1], r.added());
            c[2] = Production.add(c[2], r.clamped());
        }
        Map<UUID, Map<Integer, long[]>> online = new HashMap<>();   // [seconds, income]
        Map<UUID, Map<Integer, long[]>> detail = new HashMap<>();
        Map<UUID, Map<Integer, Map<String, Long>>> jobs = new HashMap<>();
        for (Act a : act) {
            if (a.day() < from || a.day() > to) continue;
            online.computeIfAbsent(a.player(), k -> new HashMap<>()).put(a.day(), new long[]{a.seconds(), a.income()});
        }
        for (DetailStore.Row r : rows) {
            if (r.day() < from || r.day() > to) continue;
            detail.computeIfAbsent(r.player(), k -> new HashMap<>()).put(r.day(), r.v());
        }
        for (DetailStore.JobRow r : income) {
            if (r.day() < from || r.day() > to || r.income() <= 0) continue;
            jobs.computeIfAbsent(r.player(), k -> new HashMap<>()).computeIfAbsent(r.day(), k -> new TreeMap<>()).merge(r.job(), r.income(), Long::sum);
        }
        java.util.Set<UUID> everyone = new java.util.LinkedHashSet<>(online.keySet());
        everyone.addAll(detail.keySet());
        everyone.addAll(jobs.keySet());
        everyone.addAll(prod.keySet());

        List<PlayerScore> players = new ArrayList<>();
        for (UUID u : everyone) {
            Map<Integer, long[]> on = online.getOrDefault(u, Map.of());
            Map<Integer, long[]> det = detail.getOrDefault(u, Map.of());
            Map<Integer, Map<String, Long>> jb = jobs.getOrDefault(u, Map.of());
            Map<Integer, Map<String, long[]>> pr = prod.getOrDefault(u, Map.of());
            Map<Integer, Long> assets = pd.assets().getOrDefault(u, Map.of());
            long pGathered = 0, pAdded = 0, pActive = 0, pSales = 0, pClamped = 0;
            int pDays = 0, pSuspect = 0;
            Map<String, Long> pJobs = new TreeMap<>();
            long[] v = new long[DetailStore.SIZE];
            long sec = 0, inc = 0, tSec = 0, tInc = 0;
            int tracked = 0;
            Map<String, Long> jobSum = new TreeMap<>();
            List<Day> days = new ArrayList<>();
            for (int d = from; d <= to; d++) {
                long[] o = on.get(d);
                long[] dv = det.get(d);
                Map<String, Long> dj = jb.getOrDefault(d, Map.of());
                Map<String, long[]> dp = pr.getOrDefault(d, Map.of());
                boolean isTracked = d >= trackedSince;
                if (o == null && dv == null && dj.isEmpty() && dp.isEmpty()) continue;
                long s = o == null ? 0 : o[0], i = o == null ? 0 : o[1];
                sec += s;
                inc += i;
                dj.forEach((k, n) -> jobSum.merge(k, n, Long::sum));
                long[] row = null;
                if (isTracked) {
                    row = dv == null ? new long[DetailStore.SIZE] : dv.clone();
                    for (int k = 0; k < DetailStore.SIZE; k++) v[k] += row[k];
                    tSec += s;
                    tInc += i;
                    tracked++;
                }
                DayProd dayProd = null;
                if (d >= pd.since()) {
                    long g = 0, a = 0, cl = 0;
                    boolean sus = false;
                    Map<String, Long> byJob = new TreeMap<>();
                    for (Map.Entry<String, long[]> e : dp.entrySet()) {
                        long[] c = e.getValue();
                        g = Production.add(g, c[0]);
                        a = Production.add(a, c[1]);
                        cl = Production.add(cl, c[2]);
                        long t = Production.add(c[0], c[1]);
                        if (t > 0) byJob.put(e.getKey(), t);
                        if (Production.suspect(t, pd.cap(e.getKey()))) sus = true;
                    }
                    dayProd = new DayProd(g, a, byJob, sus, cl);
                    pGathered = Production.add(pGathered, g);
                    pAdded = Production.add(pAdded, a);
                    pClamped = Production.add(pClamped, cl);
                    byJob.forEach((k, n) -> pJobs.merge(k, n, Production::add));
                    if (row != null) pActive += row[DetailStore.ACTIVE];
                    for (long x : dj.values()) pSales = Production.add(pSales, x);
                    pDays++;
                    if (sus) pSuspect++;
                }
                Long before = assets.get(d), after = assets.get(d + 1);
                days.add(new Day(d, s, i, row, new TreeMap<>(dj), dayProd, before != null && after != null ? after - before : null));
            }
            Info info = infos.getOrDefault(u, Info.of(u.toString().substring(0, 8)));
            Prod p = pDays == 0 ? null : new Prod(pGathered, pAdded, pActive, pSales, pJobs, mainJob(pJobs, null), pDays, pSuspect, pClamped);
            players.add(new PlayerScore(u, info.name(), mainJob(jobSum, info.job()), sec, tSec, inc, tInc, v, jobSum, tracked, days, info, p));
        }
        players.sort(Comparator.comparingLong(PlayerScore::income).reversed().thenComparing(PlayerScore::name));
        return new Board(from, to, trackedSince, now, dates, players, jobs(players, jobNames), jobNames, pd.since());
    }

    /** The job that brought the most sale income (not OTHER); none: the job they have now; null if neither. (Also 생산액 by job.) */
    static String mainJob(Map<String, Long> income, String current) {
        String best = null;
        long top = 0;
        for (Map.Entry<String, Long> e : income.entrySet()) {
            if (e.getKey().equals(JobIncome.OTHER)) continue;
            if (e.getValue() > top) {
                top = e.getValue();
                best = e.getKey();
            }
        }
        return best != null ? best : current;
    }

    /** One row per job (in jobNames order, then any other main job, then "없음"), by the players whose main job it is. */
    static List<JobScore> jobs(List<PlayerScore> players, Map<String, String> jobNames) {
        Map<String, List<PlayerScore>> by = new LinkedHashMap<>();
        for (String j : jobNames.keySet()) by.put(j, new ArrayList<>());
        Map<String, Long> attributed = new HashMap<>();
        // 생산액 per job: by the players whose main job by production it is
        Map<String, List<PlayerScore>> prodBy = new HashMap<>();
        for (PlayerScore p : players) {
            by.computeIfAbsent(p.mainJob() == null ? "" : p.mainJob(), k -> new ArrayList<>()).add(p);
            p.jobs().forEach((k, n) -> attributed.merge(k, n, Long::sum));
            if (p.prod() != null && p.prod().mainJob() != null) {
                prodBy.computeIfAbsent(p.prod().mainJob(), k -> new ArrayList<>()).add(p);
                by.computeIfAbsent(p.prod().mainJob(), k -> new ArrayList<>());
            }
        }
        List<JobScore> out = new ArrayList<>();
        for (Map.Entry<String, List<PlayerScore>> e : by.entrySet()) {
            long active = 0, onl = 0, inc = 0, ores = 0, crops = 0, fish = 0;
            long[] work = new long[Work.values().length];
            List<Double> rates = new ArrayList<>();
            for (PlayerScore p : e.getValue()) {
                active += p.active();
                onl += p.online();
                inc += p.income();
                ores += p.v()[DetailStore.ORES];
                crops += p.v()[DetailStore.CROPS];
                fish += p.v()[DetailStore.FISH];
                for (int k = 0; k < work.length; k++) work[k] += p.v()[DetailStore.WORK + k];
                if (p.active() >= MIN_ACTIVE && p.perActiveHour() != null) rates.add(p.perActiveHour());
            }
            List<Double> prates = new ArrayList<>();
            int pp = 0;
            long production = 0;
            for (PlayerScore p : prodBy.getOrDefault(e.getKey(), List.of())) {
                pp++;
                production = Production.add(production, p.prod().total());
                if (p.prod().active() >= MIN_ACTIVE && p.prod().perActiveHour() != null) prates.add(p.prod().perActiveHour());
            }
            if (e.getValue().isEmpty() && attributed.getOrDefault(e.getKey(), 0L) == 0 && pp == 0) {
                out.add(new JobScore(e.getKey(), 0, 0, 0, 0, 0, null, null, 0, 0, 0, work));
                continue;
            }
            out.add(new JobScore(e.getKey(), e.getValue().size(), active, onl, inc, attributed.getOrDefault(e.getKey(), 0L),
                    median(rates), top(rates), ores, crops, fish, work, pp, production, median(prates), top(prates)));
        }
        return out;
    }

    public static Double median(List<Double> values) {
        if (values.isEmpty()) return null;
        List<Double> s = new ArrayList<>(values);
        s.sort(Double::compare);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2;
    }

    public static Double top(List<Double> values) {
        return values.isEmpty() ? null : values.stream().mapToDouble(Double::doubleValue).max().getAsDouble();
    }

    // ------------------------------------------------------------------------------------------
    // JSON (the dashboard)
    // ------------------------------------------------------------------------------------------

    public static String json(Board b) {
        Json j = new Json().o();
        j.put("from", b.from()).put("to", b.to()).put("days", b.days()).put("trackedSince", b.trackedSince()).put("generated", b.generated())
                .put("prodSince", b.prodSince()).put("calendarOffset", b.calendarOffset());
        j.key("calendarNote");
        String note = RealDates.note(b.calendarOffset());
        if (note == null) j.val((String) null);
        else j.val(note);
        j.strings("dates", b.dates());
        j.key("work").a();
        for (Work w : Work.values()) j.o().put("id", w.id).put("name", w.ko).close();
        j.close();
        j.key("jobNames").o();
        b.jobNames().forEach(j::put);
        j.put(JobIncome.OTHER, "기타 판매").close();
        j.key("players").a();
        for (PlayerScore p : b.players()) player(j, p, b);
        j.close();
        j.key("jobs").a();
        for (JobScore s : b.jobs()) {
            j.o().put("job", s.job()).put("name", jobName(b, s.job())).put("players", s.players()).put("active", s.active())
                    .put("online", s.online()).put("income", s.income()).put("attributed", s.attributed())
                    .put("median", s.median()).put("top", s.top()).put("ores", s.ores()).put("crops", s.crops()).put("fish", s.fish())
                    .put("oresH", s.oresPerHour()).put("cropsH", s.cropsPerHour()).put("fishH", s.fishPerHour())
                    .longs("work", s.work()).put("prodPlayers", s.prodPlayers()).put("production", s.production())
                    .put("prodMedian", s.prodMedian()).put("prodTop", s.prodTop()).close();
        }
        j.close();
        return j.close().toString();
    }

    static String jobName(Board b, String job) {
        if (job == null || job.isEmpty()) return "없음";
        if (job.equals(JobIncome.OTHER)) return "기타 판매";
        return b.jobNames().getOrDefault(job, job);
    }

    private static void player(Json j, PlayerScore p, Board b) {
        j.o().put("id", p.id().toString()).put("name", p.name()).put("mainJob", p.mainJob()).put("mainJobName", jobName(b, p.mainJob()))
                .put("online", p.online()).put("trackedOnline", p.trackedOnline()).put("income", p.income()).put("trackedIncome", p.trackedIncome())
                .put("trackedDays", p.trackedDays()).put("active", p.trackedDays() == 0 ? null : p.active())
                .put("afk", p.trackedDays() == 0 ? null : p.afk()).put("afkPct", p.afkPct())
                .put("perOnlineH", p.perOnlineHour()).put("perActiveH", p.perActiveHour())
                .put("ores", p.v()[DetailStore.ORES]).put("crops", p.v()[DetailStore.CROPS]).put("fish", p.v()[DetailStore.FISH]);
        j.longs("work", java.util.Arrays.copyOfRange(p.v(), DetailStore.WORK, DetailStore.WORK + Work.values().length));
        j.map("jobIncome", p.jobs());
        Prod pr = p.prod();
        if (pr == null) j.key("prod").val((String) null);
        else {
            j.key("prod").o().put("gathered", pr.gathered()).put("added", pr.added()).put("total", pr.total()).put("active", pr.active())
                    .put("sales", pr.sales()).put("perActiveH", pr.perActiveHour()).put("ratio", pr.salesRatio()).put("mainJob", pr.mainJob())
                    .put("mainJobName", pr.mainJob() == null ? "없음" : jobName(b, pr.mainJob())).put("days", pr.days())
                    .put("suspectDays", pr.suspectDays()).put("clamped", pr.clamped());
            j.map("jobs", pr.jobs());
            j.close();
        }
        Info i = p.info();
        j.strings("jobs", i.jobs()).strings("machines", i.machines()).strings("accessories", i.accessories());
        j.key("daily").a();
        for (Day d : p.days()) {
            j.o().put("day", d.day()).put("online", d.online()).put("income", d.income()).put("tracked", d.tracked());
            if (d.tracked()) {
                j.put("active", d.v()[DetailStore.ACTIVE]).put("afk", d.v()[DetailStore.AFK])
                        .put("ores", d.v()[DetailStore.ORES]).put("crops", d.v()[DetailStore.CROPS]).put("fish", d.v()[DetailStore.FISH]);
                j.longs("work", java.util.Arrays.copyOfRange(d.v(), DetailStore.WORK, DetailStore.WORK + Work.values().length));
            }
            j.map("jobIncome", d.jobs());
            j.put("sales", d.sales()).put("asset", d.asset());
            if (d.prod() == null) j.key("prod").val((String) null);
            else {
                j.key("prod").o().put("gathered", d.prod().gathered()).put("added", d.prod().added()).put("total", d.prod().total())
                        .put("suspect", d.prod().suspect()).put("clamped", d.prod().clamped());
                j.map("jobs", d.prod().jobs());
                j.close();
            }
            j.close();
        }
        j.close();
        j.close();
    }
}
