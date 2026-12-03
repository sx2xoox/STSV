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

    /** One day of one player. v = the detail row (DetailStore layout), null when the day is untracked. */
    public record Day(int day, long online, long income, long[] v, Map<String, Long> jobs) {
        public boolean tracked() {
            return v != null;
        }
    }

    public record PlayerScore(UUID id, String name, String mainJob, long online, long trackedOnline, long income, long trackedIncome,
                              long[] v, Map<String, Long> jobs, int trackedDays, List<Day> days, Info info) {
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
                           long ores, long crops, long fish, long[] work) {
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

    public record Board(int from, int to, int trackedSince, long generated, List<String> dates, List<PlayerScore> players,
                        List<JobScore> jobs, Map<String, String> jobNames) {
        public int days() {
            return to - from + 1;
        }
    }

    /**
     * The board of days from..to. dates = a label per day (from first), jobNames = job id to its name (the order of the
     * per-job table), infos by player (missing: the uuid as name).
     */
    public static Board build(int from, int to, int trackedSince, List<Act> act, List<DetailStore.Row> rows, List<DetailStore.JobRow> income,
                              Map<UUID, Info> infos, Map<String, String> jobNames, List<String> dates, long now) {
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

        List<PlayerScore> players = new ArrayList<>();
        for (UUID u : everyone) {
            Map<Integer, long[]> on = online.getOrDefault(u, Map.of());
            Map<Integer, long[]> det = detail.getOrDefault(u, Map.of());
            Map<Integer, Map<String, Long>> jb = jobs.getOrDefault(u, Map.of());
            long[] v = new long[DetailStore.SIZE];
            long sec = 0, inc = 0, tSec = 0, tInc = 0;
            int tracked = 0;
            Map<String, Long> jobSum = new TreeMap<>();
            List<Day> days = new ArrayList<>();
            for (int d = from; d <= to; d++) {
                long[] o = on.get(d);
                long[] dv = det.get(d);
                Map<String, Long> dj = jb.getOrDefault(d, Map.of());
                boolean isTracked = d >= trackedSince;
                if (o == null && dv == null && dj.isEmpty()) continue;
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
                days.add(new Day(d, s, i, row, new TreeMap<>(dj)));
            }
            Info info = infos.getOrDefault(u, Info.of(u.toString().substring(0, 8)));
            players.add(new PlayerScore(u, info.name(), mainJob(jobSum, info.job()), sec, tSec, inc, tInc, v, jobSum, tracked, days, info));
        }
        players.sort(Comparator.comparingLong(PlayerScore::income).reversed().thenComparing(PlayerScore::name));
        return new Board(from, to, trackedSince, now, dates, players, jobs(players, jobNames), jobNames);
    }

    /** The job that brought the most sale income (not OTHER); none: the job they have now; null if neither. */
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
        for (PlayerScore p : players) {
            by.computeIfAbsent(p.mainJob() == null ? "" : p.mainJob(), k -> new ArrayList<>()).add(p);
            p.jobs().forEach((k, n) -> attributed.merge(k, n, Long::sum));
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
            if (e.getValue().isEmpty() && attributed.getOrDefault(e.getKey(), 0L) == 0) {
                out.add(new JobScore(e.getKey(), 0, 0, 0, 0, 0, null, null, 0, 0, 0, work));
                continue;
            }
            out.add(new JobScore(e.getKey(), e.getValue().size(), active, onl, inc, attributed.getOrDefault(e.getKey(), 0L),
                    median(rates), top(rates), ores, crops, fish, work));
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
        j.put("from", b.from()).put("to", b.to()).put("days", b.days()).put("trackedSince", b.trackedSince()).put("generated", b.generated());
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
                    .longs("work", s.work()).close();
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
            j.close();
        }
        j.close();
        j.close();
    }
}
