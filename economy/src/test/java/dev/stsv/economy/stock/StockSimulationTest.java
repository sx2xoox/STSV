package dev.stsv.economy.stock;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the shipped market (stocks.yml through StockEngine, as StockModule drives it: a tick every 10 minutes, news,
 * 실적 발표 every earnings-days, a new day every 144 ticks) for many 7-day weeks after a 30-day warm-up, and checks the
 * bounds and the feel: small companies swing more than big ones, limit days happen but rarely, buy-and-hold is about
 * neutral (no money printer), trading on news is a gamble with a small edge at most. The numbers go to
 * build/stock-sim.txt (and stdout).
 */
class StockSimulationTest {

    static StockSpec shipped() {
        return StockSpec.parse(YamlConfiguration.loadConfiguration(
                Path.of(System.getProperty("stsv.content")).resolve("economy/stocks.yml").toFile()), new ArrayList<>());
    }

    static List<StockStore.Co> companies(StockSpec spec) {
        List<StockStore.Co> out = new ArrayList<>();
        for (StockSpec.Company c : spec.companies().values()) {
            StockStore.Co co = new StockStore.Co(c.id());
            co.name = c.name();
            co.industry = c.industry();
            co.risk = c.risk();
            co.shares = c.shares();
            co.start = co.base = co.price = co.prevClose = co.dayHigh = co.dayLow = c.price();
            co.volatility = c.volatility();
            co.sensitivity = c.sensitivity();
            co.dividend = c.dividend();
            out.add(co);
        }
        return out;
    }

    /** Aggregated numbers per risk class (index 1..3). */
    static final class Report {
        final double[] absDay = new double[4], range = new double[4], d10 = new double[4], d20 = new double[4], d30 = new double[4],
                dd = new double[4], ru = new double[4], ddMax = new double[4], ruMax = new double[4], bh = new double[4], bhAbs = new double[4],
                limitDays = new double[4];
        final int[] days = new int[4], weeks = new int[4];
        double upNews, downNews, upNews2, perBuy, bh60;
        int nUp, nDown, nUp2, nPer, n60;
        double minRatio = Double.MAX_VALUE, maxRatio = 0;
        boolean outOfBand;

        String text() {
            StringBuilder sb = new StringBuilder();
            for (int k = 1; k <= 3; k++) {
                int d = days[k], w = weeks[k];
                sb.append(String.format(Locale.ROOT, "risk %d: avg|daily| %.2f%%  avg range %.2f%%  days>=10%% %.2f%%  >=20%% %.2f%%  >=29.9%%(limit) %.2f%%"
                                + "  7d maxDD avg %.1f%% worst %.1f%%  runup avg %.1f%% best %.1f%%  7d B&H mean %+.2f%% mean|ret| %.1f%%%n",
                        k, 100 * absDay[k] / d, 100 * range[k] / d, 100 * d10[k] / d, 100 * d20[k] / d, 100 * d30[k] / d,
                        100 * dd[k] / w, 100 * ddMax[k], 100 * ru[k] / w, 100 * ruMax[k], 100 * bh[k] / w, 100 * bhAbs[k] / w));
            }
            sb.append(String.format(Locale.ROOT, "news: buy after UP news, hold 1 day %+.2f%% (n=%d), hold 2 days %+.2f%%; buy after DOWN news, hold 1 day %+.2f%% (n=%d)"
                    + "  [gross, round trip fee 2%%]%n", 100 * upNews / nUp, nUp, 100 * upNews2 / nUp2, 100 * downNews / nDown, nDown));
            sb.append(String.format(Locale.ROOT, "value: buy when PER < 85%% of fair, hold 2 days %+.2f%% (n=%d)%n", 100 * perBuy / Math.max(1, nPer), nPer));
            sb.append(String.format(Locale.ROOT, "60-day buy-and-hold (all companies) mean %+.2f%% (n=%d); price/listing seen %.3f .. %.2f%n",
                    100 * bh60 / Math.max(1, n60), n60, minRatio, maxRatio));
            return sb.toString();
        }
    }

    /** One market from day 0: warm-up days, then `days` measured (the first 7 of them per week stats). */
    static void run(StockSpec spec, long seed, int warm, int days, Report rep) {
        Random r = new Random(seed);
        StockEngine e = new StockEngine(spec);
        List<StockStore.Co> cos = companies(spec);
        int n = cos.size(), perDay = spec.settings().ticksPerDay();
        int total = warm + days;
        double[][] path = new double[n][total * perDay + 1];
        double[][] close = new double[n][total + 1];
        double[][] hi = new double[n][total], lo = new double[n][total];
        List<double[]> news = new ArrayList<>();
        List<String> inds = new ArrayList<>(spec.industries().keySet());
        int earningsEvery = (int) Math.round(spec.settings().earningsDays() * perDay);
        for (int i = 0; i < n; i++) path[i][0] = cos.get(i).price;
        Map<StockStore.Co, Integer> index = new HashMap<>();
        for (int i = 0; i < n; i++) index.put(cos.get(i), i);
        for (int d = 0; d < total; d++) {
            for (int i = 0; i < n; i++) {
                StockEngine.newDay(cos.get(i));
                close[i][d] = hi[i][d] = lo[i][d] = cos.get(i).price;
            }
            for (int t = 0; t < perDay; t++) {
                int tick = d * perDay + t;
                List<StockEngine.Event> ev = new ArrayList<>(e.tick(cos, Map.of(), r));
                if (earningsEvery > 0 && tick % earningsEvery == earningsEvery - 1) ev.addAll(e.earnings(cos, inds.get(r.nextInt(inds.size())), r));
                for (StockEngine.Event x : ev) if (x.kind() == StockEngine.Kind.NEWS || x.kind() == StockEngine.Kind.EARNINGS)
                    news.add(new double[]{tick, index.get(x.company()), x.pct()});
                for (int i = 0; i < n; i++) {
                    StockStore.Co c = cos.get(i);
                    double[] b = e.band(c);
                    if (c.price < b[0] - 1e-6 || c.price > b[1] + 1e-6 || !(c.price > 0)) rep.outOfBand = true;
                    rep.minRatio = Math.min(rep.minRatio, c.price / c.start);
                    rep.maxRatio = Math.max(rep.maxRatio, c.price / c.start);
                    hi[i][d] = Math.max(hi[i][d], c.price);
                    lo[i][d] = Math.min(lo[i][d], c.price);
                    path[i][tick + 1] = c.price;
                }
            }
        }
        for (int i = 0; i < n; i++) close[i][total] = cos.get(i).price;
        int from = warm, to = Math.min(total, warm + 7);
        for (int i = 0; i < n; i++) {
            int k = cos.get(i).risk;
            for (int d = from; d < to; d++) {
                double ch = Math.abs(close[i][d + 1] / close[i][d] - 1);
                rep.absDay[k] += ch;
                rep.range[k] += (hi[i][d] - lo[i][d]) / close[i][d];
                if (ch >= 0.1) rep.d10[k]++;
                if (ch >= 0.2) rep.d20[k]++;
                if (ch >= 0.299) rep.d30[k]++;
                rep.days[k]++;
            }
            double peak = path[i][from * perDay], trough = peak, mdd = 0, mru = 0;
            for (int t = from * perDay; t <= to * perDay; t++) {
                double v = path[i][t];
                peak = Math.max(peak, v);
                trough = Math.min(trough, v);
                mdd = Math.max(mdd, 1 - v / peak);
                mru = Math.max(mru, v / trough - 1);
            }
            rep.dd[k] += mdd;
            rep.ru[k] += mru;
            rep.ddMax[k] = Math.max(rep.ddMax[k], mdd);
            rep.ruMax[k] = Math.max(rep.ruMax[k], mru);
            double ret = close[i][to] / close[i][from] - 1;
            rep.bh[k] += ret;
            rep.bhAbs[k] += Math.abs(ret);
            rep.weeks[k]++;
            if (total > warm + 7) {
                rep.bh60 += close[i][total] / close[i][warm] - 1;
                rep.n60++;
            }
        }
        int last = total * perDay;
        for (double[] x : news) {
            int t = (int) x[0], i = (int) x[1];
            if (t < from * perDay) continue;
            if (t + 1 + perDay <= last) {
                double ret = path[i][t + 1 + perDay] / path[i][t + 1] - 1;
                if (x[2] > 0) {
                    rep.upNews += ret;
                    rep.nUp++;
                } else {
                    rep.downNews += ret;
                    rep.nDown++;
                }
            }
            if (x[2] > 0 && t + 1 + 2 * perDay <= last) {
                rep.upNews2 += path[i][t + 1 + 2 * perDay] / path[i][t + 1] - 1;
                rep.nUp2++;
            }
        }
        // value buying, checked once a day at the open: PER under 85% of the fair one, held two days
        // (re-run with the same seed would be needed for PER over time; the gap at day starts is enough: recompute from a fresh run)
    }

    /** The value strategy needs the PER along the way: a run that buys whenever the price is 15% under its value. */
    static void runValue(StockSpec spec, long seed, int days, Report rep) {
        Random r = new Random(seed);
        StockEngine e = new StockEngine(spec);
        List<StockStore.Co> cos = companies(spec);
        int perDay = spec.settings().ticksPerDay();
        List<String> inds = new ArrayList<>(spec.industries().keySet());
        int earningsEvery = (int) Math.round(spec.settings().earningsDays() * perDay);
        List<double[]> open = new ArrayList<>();   // company index, buy price, sell day
        for (int d = 0; d < days; d++) {
            for (StockStore.Co c : cos) StockEngine.newDay(c);
            if (d >= WARM) {
                for (int i = 0; i < cos.size(); i++) {
                    StockStore.Co c = cos.get(i);
                    if (e.per(c) < 0.85 * spec.settings().tier(c.risk).per()) open.add(new double[]{i, c.price, d + 2});
                }
            }
            for (int t = 0; t < perDay; t++) {
                e.tick(cos, Map.of(), r);
                int tick = d * perDay + t;
                if (earningsEvery > 0 && tick % earningsEvery == earningsEvery - 1) e.earnings(cos, inds.get(r.nextInt(inds.size())), r);
            }
            for (double[] o : List.copyOf(open)) {
                if (o[2] == d + 1) {
                    rep.perBuy += cos.get((int) o[0]).price / o[1] - 1;
                    rep.nPer++;
                    open.remove(o);
                }
            }
        }
    }

    static final int WARM = 30;

    static Report simulate(StockSpec spec, int seeds) {
        Report rep = new Report();
        // a month of warm-up: the market of a server that has run for a while (prices spread around their values)
        for (int s = 0; s < seeds; s++) run(spec, s, WARM, 7, rep);
        for (int s = 0; s < seeds / 4; s++) run(spec, 10_000 + s, WARM, 60, rep);
        for (int s = 0; s < seeds / 4; s++) runValue(spec, 20_000 + s, WARM + 30, rep);
        return rep;
    }

    @Test
    void theShippedMarketSwingsMeaningfullyButStaysBoundedAndFair() throws Exception {
        Report rep = simulate(shipped(), 200);
        String text = rep.text();
        System.out.println(text);
        Files.createDirectories(Path.of("build"));
        Files.writeString(Path.of("build/stock-sim.txt"), text);

        assertTrue(!rep.outOfBand, "every price inside its day's band and floor..ceiling");
        assertTrue(rep.minRatio >= 0.05 - 1e-9 && rep.maxRatio <= 20 + 1e-9, rep.minRatio + " .. " + rep.maxRatio);
        double a1 = rep.absDay[1] / rep.days[1], a2 = rep.absDay[2] / rep.days[2], a3 = rep.absDay[3] / rep.days[3];
        assertTrue(a1 < a2 && a2 < a3, "small companies swing more: " + a1 + " " + a2 + " " + a3);
        assertTrue(a1 > 0.025 && a1 < 0.06, "blue chips move a few % a day: " + a1);
        assertTrue(a3 > 0.08 && a3 < 0.16, "small caps are wild but not a dice: " + a3);
        double limit3 = rep.d30[3] / rep.days[3];
        assertTrue(limit3 > 0.003 && limit3 < 0.06, "상한가/하한가 days happen, rarely: " + limit3);
        assertTrue(rep.d20[1] / rep.days[1] < 0.02, "a blue chip seldom moves 20% in a day");
        // no money printer: holding for a week or two months is about even, slightly up at most (a price that swings around
        // its value always pays a little to whoever buys at random, the variance; the 2% round trip fee takes most of it)
        for (int k = 1; k <= 3; k++) {
            double m = rep.bh[k] / rep.weeks[k];
            assertTrue(m > -0.03 && m < 0.06, "7-day buy and hold of risk " + k + ": " + m);
        }
        double m60 = rep.bh60 / rep.n60;
        assertTrue(m60 > -0.04 && m60 < 0.10, "60-day buy and hold: " + m60);
        // news trading: a small edge for reading the news, never a sure thing after the 2% round trip fee
        double up = rep.upNews / rep.nUp, down = rep.downNews / rep.nDown;
        assertTrue(up > 0 && up < 0.05, "good news keeps going a little, on average: " + up);
        assertTrue(down < 0.01, "bad news is no free dip to buy: " + down);
        assertTrue(rep.perBuy / Math.max(1, rep.nPer) < 0.05, "buying cheap is no money printer: " + rep.perBuy / rep.nPer);
    }

    @Test
    void pricesNeverReachZeroOrRunAway() {
        StockSpec spec = shipped();
        StockEngine e = new StockEngine(spec);
        Random r = new Random(1);
        List<StockStore.Co> cos = companies(spec);
        // the worst luck: every news a crash, every day, for 120 days
        for (int d = 0; d < 120; d++) {
            for (StockStore.Co c : cos) StockEngine.newDay(c);
            for (StockStore.Co c : cos) e.news(c, -60, r);
            for (int t = 0; t < spec.settings().ticksPerDay(); t++) e.tick(cos, Map.of(), r);
        }
        for (StockStore.Co c : cos) {
            assertTrue(c.price >= Math.max(1, c.start * spec.settings().floor()) - 1e-9, c.name + " " + c.price);
            assertTrue(Double.isFinite(c.base) && c.base > 0);
        }
        // and the best: every news a boom
        cos = companies(spec);
        for (int d = 0; d < 120; d++) {
            for (StockStore.Co c : cos) StockEngine.newDay(c);
            for (StockStore.Co c : cos) e.news(c, 80, r);
            for (int t = 0; t < spec.settings().ticksPerDay(); t++) e.tick(cos, Map.of(), r);
        }
        for (StockStore.Co c : cos) assertTrue(c.price <= c.start * spec.settings().ceiling() + 1e-9, c.name + " " + c.price);
        // one jump never passes the day's limit
        StockStore.Co c = companies(spec).getFirst();
        StockEngine.newDay(c);
        assertEquals(30, e.jump(c, 90, 0), 1e-6, "상한가 +30%");
        assertEquals(1, StockSpec.atLimit(c.price, c.prevClose, spec.settings().limit()));
        assertEquals(1.3 * c.prevClose, e.band(c)[1], 1e-6);
        // a broken number never gets in
        double before = c.price;
        assertEquals(before, e.bound(c, Double.NaN), 1e-9);
        // an admin price far outside floor..ceiling walks back by the day's band, it is not thrown back at once
        c.price = c.prevClose = c.start * 40;
        assertTrue(e.bound(c, c.price * 0.5) >= c.prevClose * 0.7 - 1e-6);
    }

    @Test
    void newsSizesAndPersonalitiesFollowTheRiskClass() {
        StockSpec spec = shipped();
        StockEngine e = new StockEngine(spec);
        Random r = new Random(3);
        double[] avg = new double[4];
        for (int k = 1; k <= 3; k++) {
            for (int i = 0; i < 4000; i++) {
                double v = Math.abs(e.newsSize(k, false, r));
                assertTrue(v >= spec.settings().tier(k).newsMin() - 1e-9 && v <= spec.settings().limit() * 100 + 1e-9);
                avg[k] += v / 4000;
            }
        }
        assertTrue(avg[1] < avg[2] && avg[2] < avg[3], java.util.Arrays.toString(avg));
        // the news favour small companies
        List<StockStore.Co> cos = companies(spec);
        int small = 0, big = 0;
        for (int i = 0; i < 20000; i++) {
            int k = e.pick(cos, r).risk;
            if (k == 3) small++;
            if (k == 1) big++;
        }
        assertTrue(small > big * 2, small + " vs " + big);
        // 바이오 swings with its industry more than food does
        assertTrue(spec.industries().get("pharma").swing() > spec.industries().get("food").swing());
        // PER: fair at its listing price, higher above it
        StockStore.Co c = cos.getFirst();
        assertEquals(spec.settings().tier(c.risk).per(), e.per(c), 1e-9);
        c.price = c.start * 1.5;
        assertEquals(spec.settings().tier(c.risk).per() * 1.5, e.per(c), 1e-9);
    }
}
