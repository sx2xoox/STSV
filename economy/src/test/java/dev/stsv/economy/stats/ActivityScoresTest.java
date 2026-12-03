package dev.stsv.economy.stats;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 관리자 성적: AFK rules, work attribution, job income, the tables, the JSON and the web page's door. */
class ActivityScoresTest {

    // ------------------------------------------------------------------------------------------
    // AFK classification
    // ------------------------------------------------------------------------------------------

    private static ActivityTrack.Sample at(double x, float yaw, boolean riding, boolean input, boolean water, boolean strict) {
        return new ActivityTrack.Sample("world", x, 64, 0, yaw, 0, riding, input, water, strict, false);
    }

    /** Four samples (a minute) at these x positions with these flags, then the minute's verdicts. */
    private static List<ActivityTrack.Minute> minute(ActivityTrack t, double[] xs, float[] yaws, boolean riding, boolean input, boolean water, boolean strict) {
        for (int i = 0; i < xs.length; i++) t.sample(at(xs[i], yaws[i], riding, input, water, strict));
        return t.endMinute(60);
    }

    private static final float[] STILL = {0, 0, 0, 0};

    @Test
    void standingStillIsAfk() {
        ActivityTrack t = new ActivityTrack();
        List<ActivityTrack.Minute> m = minute(t, new double[]{0, 0, 0, 0}, STILL, false, false, false, true);
        assertEquals(1, m.size());
        assertFalse(m.getFirst().active());
        assertEquals(60, m.getFirst().seconds());
    }

    @Test
    void walkingWithInputIsActive() {
        ActivityTrack t = new ActivityTrack();
        List<ActivityTrack.Minute> m = minute(t, new double[]{0, 3, 6, 9}, STILL, false, true, false, true);
        assertTrue(m.getFirst().active());
        assertEquals(Work.OTHER, m.getFirst().work());
    }

    @Test
    void smallMovesDoNotCount() {
        ActivityTrack t = new ActivityTrack();
        assertFalse(minute(t, new double[]{0, 1, 0.5, 1.5}, STILL, false, true, false, true).getFirst().active());
    }

    @Test
    void pushedWithoutInputIsAfk() {
        // a modern client (strict) carried along without pressing anything (a water current, a piston, an ice stream)
        ActivityTrack t = new ActivityTrack();
        assertFalse(minute(t, new double[]{0, 3, 6, 9}, STILL, false, false, false, true).getFirst().active());
        // an old client (no input packets on foot): moving on land counts, carried in water does not
        ActivityTrack old = new ActivityTrack();
        assertTrue(minute(old, new double[]{0, 3, 6, 9}, STILL, false, false, false, false).getFirst().active());
        ActivityTrack inWater = new ActivityTrack();
        assertFalse(minute(inWater, new double[]{0, 3, 6, 9}, STILL, false, false, true, false).getFirst().active());
    }

    @Test
    void vehicleDriftIsAfkDrivingIsActive() {
        // a boat drifting on water / a minecart rolling: the vehicle moves, the rider presses nothing
        ActivityTrack drift = new ActivityTrack();
        assertFalse(minute(drift, new double[]{0, 5, 10, 15}, STILL, true, false, true, false).getFirst().active());
        // driving: the vehicle moved under the rider's own input
        ActivityTrack drive = new ActivityTrack();
        assertTrue(minute(drive, new double[]{0, 40, 80, 120}, STILL, true, true, false, true).getFirst().active());
        // pressing keys in a vehicle that does not move (stuck, parked): no movement
        ActivityTrack stuck = new ActivityTrack();
        assertFalse(minute(stuck, new double[]{0, 0, 0, 0}, STILL, true, true, false, true).getFirst().active());
    }

    @Test
    void teleportIsNotMovement() {
        ActivityTrack t = new ActivityTrack();
        t.sample(at(0, 0, false, true, false, true));
        assertFalse(t.sample(new ActivityTrack.Sample("world", 500, 64, 0, 0, 0, false, true, false, true, true)));
        assertFalse(t.sample(new ActivityTrack.Sample("world_nether", 0, 64, 0, 0, 0, false, true, false, true, false)));
        assertFalse(t.endMinute(60).getFirst().active());
    }

    @Test
    void lookingAroundIsActiveUntilTheCap() {
        float[] turning = {0, 40, 80, 120};
        // 9 look-only minutes, then an action: all 10 active
        ActivityTrack t = new ActivityTrack();
        List<ActivityTrack.Minute> out = new ArrayList<>();
        for (int i = 0; i < 9; i++) out.addAll(minute(t, new double[]{0, 0, 0, 0}, turning, false, false, false, true));
        assertTrue(out.isEmpty(), "look-only minutes are held until the run is decided");
        t.signal(Work.MINING, 3);
        out.addAll(t.endMinute(60));
        assertEquals(10, out.size());
        assertTrue(out.stream().allMatch(ActivityTrack.Minute::active));
        assertEquals(Work.MINING, out.getLast().work());

        // 12 look-only minutes (an anti-AFK view rotator): all AFK
        ActivityTrack bot = new ActivityTrack();
        List<ActivityTrack.Minute> b = new ArrayList<>();
        for (int i = 0; i < 12; i++) b.addAll(minute(bot, new double[]{0, 0, 0, 0}, turning, false, false, false, true));
        b.addAll(bot.flush());
        assertEquals(12, b.size());
        assertTrue(b.stream().noneMatch(ActivityTrack.Minute::active));

        // look, idle, look, idle ... a quiet run of 10 still reaches the cap
        ActivityTrack mix = new ActivityTrack();
        List<ActivityTrack.Minute> c = new ArrayList<>();
        for (int i = 0; i < 10; i++) c.addAll(minute(mix, new double[]{0, 0, 0, 0}, i % 2 == 0 ? turning : STILL, false, false, false, true));
        c.addAll(mix.flush());
        assertEquals(10, c.size());
        assertTrue(c.stream().noneMatch(ActivityTrack.Minute::active));

        // leaving after 3 look-only minutes: they count as active (the run never reached the cap)
        ActivityTrack quit = new ActivityTrack();
        for (int i = 0; i < 3; i++) minute(quit, new double[]{0, 0, 0, 0}, turning, false, false, false, true);
        List<ActivityTrack.Minute> f = quit.flush();
        assertEquals(3, f.size());
        assertTrue(f.stream().allMatch(ActivityTrack.Minute::active));
    }

    @Test
    void turningMeasuresTheShortWay() {
        assertEquals(20, ActivityTrack.turn(170, -170), 1e-6);
        assertEquals(5, ActivityTrack.turn(0, 365), 1e-6);
    }

    @Test
    void dominantWork() {
        ActivityTrack t = new ActivityTrack();
        t.signal(Work.BUILDING, 1);
        t.signal(Work.MINING, 3);
        t.signal(Work.BUILDING, 1);
        assertEquals(Work.MINING, t.endMinute(60).getFirst().work());
        t.signal(Work.FISHING, 2);
        t.signal(Work.FARMING, 2);   // a tie: the earlier kind
        assertEquals(Work.FARMING, t.endMinute(60).getFirst().work());
        t.action();   // chat only
        assertEquals(Work.OTHER, t.endMinute(60).getFirst().work());
        t.signal(Work.HAULING, 2);
        ActivityTrack.Minute part = t.endMinute(30).getFirst();
        assertEquals(30, part.seconds());
        assertEquals(Work.HAULING, part.work());
    }

    // ------------------------------------------------------------------------------------------
    // Income per producing job
    // ------------------------------------------------------------------------------------------

    @Test
    void parsesSaleNotes() {
        assertEquals(List.of(new JobIncome.Line("economy:rough_ruby", 12)), JobIncome.parse("shop_sell", "economy:rough_ruby x12"));
        assertEquals(List.of(new JobIncome.Line("economy:bread", 64), new JobIncome.Line("economy:jam", 3)),
                JobIncome.parse("dock_sell", "서해 하역장: economy:bread x64, economy:jam x3"));
        assertTrue(JobIncome.parse("dock_sell", null).isEmpty());
        assertTrue(JobIncome.parse("shop_sell", "nonsense").isEmpty());
    }

    @Test
    void splitsByValueAndAddsUp() {
        Map<String, String> jobs = Map.of("bread", "cook", "ingot", "smith", "rock", "miner");
        Map<String, Double> value = Map.of("bread", 10.0, "ingot", 30.0);
        Map<String, Long> s = JobIncome.split(List.of(new JobIncome.Line("bread", 3), new JobIncome.Line("ingot", 1), new JobIncome.Line("mystery", 30)),
                1001, jobs::get, i -> value.getOrDefault(i, 0.0));
        // weights: cook 30, smith 30, other 30 (unknown value = 1 per unit)
        assertEquals(1001, s.values().stream().mapToLong(Long::longValue).sum());
        assertEquals(333, s.get("smith"));
        assertTrue(s.get("cook") >= 333);
        assertEquals(333, s.get(JobIncome.OTHER));
        assertEquals(335, s.get("cook"), "the remainder goes to the largest (first) part");
        assertEquals(Map.of(JobIncome.OTHER, 50L), JobIncome.split(List.of(), 50, jobs::get, i -> 1));
        assertTrue(JobIncome.split(List.of(new JobIncome.Line("bread", 1)), 0, jobs::get, i -> 1).isEmpty());
    }

    // ------------------------------------------------------------------------------------------
    // The tables
    // ------------------------------------------------------------------------------------------

    private static long[] row(long active, long afk, Work w, long ores, long crops, long fish) {
        long[] v = new long[DetailStore.SIZE];
        v[DetailStore.ACTIVE] = active;
        v[DetailStore.AFK] = afk;
        v[DetailStore.WORK + w.ordinal()] = active;
        v[DetailStore.ORES] = ores;
        v[DetailStore.CROPS] = crops;
        v[DetailStore.FISH] = fish;
        return v;
    }

    @Test
    void medianAndTop() {
        assertNull(Scores.median(List.of()));
        assertEquals(2.0, Scores.median(List.of(3.0, 1.0, 2.0)));
        assertEquals(2.5, Scores.median(List.of(4.0, 1.0, 3.0, 2.0)));
        assertEquals(4.0, Scores.top(List.of(4.0, 1.0, 3.0)));
    }

    @Test
    void buildsPlayersAndJobs() {
        UUID a = new UUID(0, 1), b = new UUID(0, 2), c = new UUID(0, 3), idle = new UUID(0, 4);
        // days 1..3, tracking since day 2
        List<Scores.Act> act = List.of(
                new Scores.Act(1, a, 7200, 50_000),               // before tracking: online and income only
                new Scores.Act(2, a, 7200, 40_000), new Scores.Act(3, a, 3600, 20_000),
                new Scores.Act(2, b, 3600, 30_000),
                new Scores.Act(3, c, 3600, 9_000),
                new Scores.Act(3, idle, 7200, 0));
        List<DetailStore.Row> rows = List.of(
                new DetailStore.Row(2, a, row(3600, 3600, Work.MINING, 300, 0, 0)), new DetailStore.Row(3, a, row(3600, 0, Work.MINING, 200, 0, 0)),
                new DetailStore.Row(2, b, row(1800, 1800, Work.MINING, 100, 0, 0)),
                new DetailStore.Row(3, c, row(3600, 0, Work.FARMING, 0, 500, 0)),
                new DetailStore.Row(3, idle, row(0, 7200, Work.OTHER, 0, 0, 0)));
        List<DetailStore.JobRow> income = List.of(
                new DetailStore.JobRow(1, a, "miner", 30_000),
                new DetailStore.JobRow(2, a, "miner", 40_000), new DetailStore.JobRow(3, a, "smith", 5_000),
                new DetailStore.JobRow(2, b, "miner", 30_000),
                new DetailStore.JobRow(3, c, "farmer", 9_000), new DetailStore.JobRow(3, c, JobIncome.OTHER, 100));
        Map<UUID, Scores.Info> infos = Map.of(a, Scores.Info.of("Alice"), b, Scores.Info.of("Bob"), c, Scores.Info.of("Cara"),
                idle, new Scores.Info("Idle", "fisher", List.of(), List.of(), List.of()));
        Map<String, String> jobNames = new java.util.LinkedHashMap<>();
        jobNames.put("miner", "광부");
        jobNames.put("farmer", "농부");
        jobNames.put("fisher", "어부");
        jobNames.put("smith", "대장장이");
        Scores.Board board = Scores.build(1, 3, 2, act, rows, income, infos, jobNames, List.of("12.01", "12.02", "12.03"), 0);

        Scores.PlayerScore alice = board.players().getFirst();
        assertEquals("Alice", alice.name());
        assertEquals(18000, alice.online());
        assertEquals(110_000, alice.income());
        assertEquals(60_000, alice.trackedIncome());
        assertEquals(2, alice.trackedDays());
        assertEquals(7200, alice.active());
        assertEquals(100.0 / 3, alice.afkPct(), 1e-9);
        assertEquals(30_000, alice.perActiveHour(), 1e-9);   // tracked days only: 60,000 G / 2 h
        assertEquals(22_000, alice.perOnlineHour(), 1e-9);   // all days: 110,000 G / 5 h
        assertEquals("miner", alice.mainJob());
        assertFalse(alice.days().getFirst().tracked(), "day 1 is before tracking");

        Scores.PlayerScore idler = board.players().stream().filter(p -> p.name().equals("Idle")).findFirst().orElseThrow();
        assertEquals("fisher", idler.mainJob(), "no sales: the job they have now");
        assertEquals(100.0, idler.afkPct());
        assertNull(idler.perActiveHour());

        Scores.JobScore miner = board.jobs().get(0), farmer = board.jobs().get(1);
        assertEquals("miner", miner.job());
        assertEquals(2, miner.players());
        assertEquals(9000, miner.active());
        assertEquals(60_000, miner.top(), 1e-9);      // Alice 60,000 G / 2 h = 30,000; Bob 30,000 G / 0.5 h = 60,000
        assertEquals(45_000, miner.median(), 1e-9);
        assertEquals(70_000 + 30_000, miner.attributed());   // all players' miner sales in range (day 1 included)
        assertEquals(240.0, miner.oresPerHour(), 1e-9);    // 600 ores / 2.5 h
        assertEquals(1, farmer.players());
        assertEquals(500.0, farmer.cropsPerHour(), 1e-9);

        JsonObject json = JsonParser.parseString(Scores.json(board)).getAsJsonObject();
        assertEquals(2, json.get("trackedSince").getAsInt());
        assertEquals(4, json.getAsJsonArray("players").size());
        JsonObject first = json.getAsJsonArray("players").get(0).getAsJsonObject();
        assertEquals("Alice", first.get("name").getAsString());
        assertEquals("광부", first.get("mainJobName").getAsString());
        assertFalse(first.getAsJsonArray("daily").get(0).getAsJsonObject().get("tracked").getAsBoolean());
        assertTrue(first.getAsJsonArray("daily").get(0).getAsJsonObject().get("active") == null);
        assertEquals(7, first.getAsJsonArray("work").size());
    }

    @Test
    void jsonEscapes() {
        Json j = new Json().o().put("name", "a\"b\\c</script>\n").put("n", (Number) null).put("d", 1.5).put("ok", true);
        j.key("list").a().val("x").val(2L).close();
        String s = j.close().toString();
        assertFalse(s.contains("</script>"));
        JsonObject o = JsonParser.parseString(s).getAsJsonObject();
        assertEquals("a\"b\\c</script>\n", o.get("name").getAsString());
        assertTrue(o.get("n").isJsonNull());
        assertEquals(1.5, o.get("d").getAsDouble());
        assertEquals(2, o.getAsJsonArray("list").size());
    }

    // ------------------------------------------------------------------------------------------
    // The web page's door
    // ------------------------------------------------------------------------------------------

    @Test
    void tokenCheck() {
        WebAuth auth = new WebAuth("s3cret-token");
        assertTrue(auth.ok("s3cret-token"));
        assertFalse(auth.ok("s3cret-tokeN"));
        assertFalse(auth.ok(""));
        assertFalse(auth.ok(null));
        assertFalse(new WebAuth("").ok(""), "no token configured: nothing opens");
        assertEquals("abc", WebAuth.given("days=7&token=abc", null));
        assertEquals("ck", WebAuth.given("days=7", "theme=dark; " + WebAuth.COOKIE + "=ck"));
        assertNull(WebAuth.given(null, "theme=dark"));
        assertEquals(32, WebAuth.newToken().length());
        assertEquals(7, AdminWeb.days("9"));
        assertEquals(30, AdminWeb.days("30"));
    }

    @Test
    void rateLimits() {
        WebAuth auth = new WebAuth("t");
        for (int i = 0; i < WebAuth.PER_MINUTE; i++) assertTrue(auth.allow("1.2.3.4", 1000));
        assertFalse(auth.allow("1.2.3.4", 1000));
        assertTrue(auth.allow("5.6.7.8", 1000), "per address");
        assertTrue(auth.allow("1.2.3.4", 61_000), "a new minute");
        for (int i = 0; i < WebAuth.FAILS; i++) auth.failed("9.9.9.9", 0);
        assertFalse(auth.allow("9.9.9.9", 1000), "too many wrong tokens");
        assertTrue(auth.allow("9.9.9.9", 601_000));
    }

    @Test
    void webServerNeedsTheToken() throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }
        AdminWeb web = new AdminWeb("127.0.0.1", port, new WebAuth("tok"), days -> CompletableFuture.completedFuture("{\"days\":" + days + "}"),
                () -> "<html>page</html>", Logger.getAnonymousLogger());
        web.start();
        try {
            HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
            String base = "http://127.0.0.1:" + port;
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(base + "/data.json")).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(401, r.statusCode());
            assertFalse(r.body().contains("{\"days\""));
            r = http.send(HttpRequest.newBuilder(URI.create(base + "/data.json?token=wrong")).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(401, r.statusCode());
            r = http.send(HttpRequest.newBuilder(URI.create(base + "/?token=tok")).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(303, r.statusCode());
            String cookie = r.headers().firstValue("Set-Cookie").orElseThrow();
            assertTrue(cookie.contains("HttpOnly") && cookie.contains("SameSite=Strict"));
            String c = cookie.substring(0, cookie.indexOf(';'));
            r = http.send(HttpRequest.newBuilder(URI.create(base + "/")).header("Cookie", c).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, r.statusCode());
            assertEquals("<html>page</html>", r.body());
            assertEquals("no-referrer", r.headers().firstValue("Referrer-Policy").orElse(""));
            r = http.send(HttpRequest.newBuilder(URI.create(base + "/data.json?days=14")).header("Cookie", c).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals("{\"days\":14}", r.body());
            r = http.send(HttpRequest.newBuilder(URI.create(base + "/data.json")).header("Cookie", c).POST(HttpRequest.BodyPublishers.ofString("x")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(405, r.statusCode());
        } finally {
            web.stop();
        }
    }
}
