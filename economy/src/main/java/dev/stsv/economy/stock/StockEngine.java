package dev.stsv.economy.stock;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * How prices move, tick by tick (pure: StockModule drives it, the simulation test runs it for weeks). A company's move
 * per tick (log return) is the sum of
 * <ul>
 *   <li>its own wobble: volatility x N(0,1), now and then three times as big (fat tails),</li>
 *   <li>the whole market's and its industry's shared moves (the industry's swing x its sensitivity), plus the
 *       industry's daily drift from server activity,</li>
 *   <li>its trend (momentum): a daily drift that wanders and lasts trend-days on average, so runs go on for a while;
 *       news push it (or, sometimes, against: 재료 소멸),</li>
 *   <li>a pull back towards its value (base), which itself goes back to the listing price over weeks.</li>
 * </ul>
 * Far above its value a crash gets likely (거품 붕괴), far below a rebound. Every price stays inside the day's band
 * (yesterday's close ± limit: 상한가/하한가) and inside floor..ceiling times its listing price, so it never reaches 0
 * and never runs away.
 */
public final class StockEngine {

    public enum Kind { NEWS, EARNINGS, CRASH, REBOUND }

    /** Something that happened to a company: how it moved (in %, as it really moved after the limits). */
    public record Event(StockStore.Co company, Kind kind, double pct) {}

    /** The shared draws of one tick: the market's and each industry's (N(0,1)). */
    public record Tick(double market, Map<String, Double> industry) {}

    /** A tick moves 3x this often: the odd sharp move. */
    static final double FAT_TAIL = 0.02;

    private final StockSpec.Settings s;
    private final Map<String, StockSpec.Industry> industries;

    public StockEngine(StockSpec spec) {
        this(spec.settings(), spec.industries());
    }

    public StockEngine(StockSpec.Settings s, Map<String, StockSpec.Industry> industries) {
        this.s = s;
        this.industries = industries;
    }

    public StockSpec.Settings settings() {
        return s;
    }

    public Tick draw(Random r) {
        Map<String, Double> ind = new HashMap<>();
        for (String id : industries.keySet()) ind.put(id, r.nextGaussian());
        return new Tick(r.nextGaussian(), ind);
    }

    /** The lowest and highest price a company may have now: the day's band, inside floor..ceiling x its listing price. */
    public double[] band(StockStore.Co c) {
        double prev = c.prevClose > 0 ? c.prevClose : c.price;
        double lo = prev * (1 - s.limit()), hi = prev * (1 + s.limit());
        double start = c.start > 0 ? c.start : prev;
        double absLo = Math.max(1, start * s.floor()), absHi = Math.max(absLo * 2, start * s.ceiling());
        double l = Math.max(lo, absLo), h = Math.min(hi, absHi);
        // an admin price far outside: the day's band alone, so it walks back
        return l <= h ? new double[]{l, h} : new double[]{lo, hi};
    }

    public double bound(StockStore.Co c, double price) {
        double[] b = band(c);
        if (!Double.isFinite(price)) return c.price;
        return Math.clamp(price, b[0], b[1]);
    }

    /**
     * One tick of one company (drift: its industry's daily move from activity). Returns a crash or rebound when one
     * happened, else null.
     */
    public Event step(StockStore.Co c, Tick t, double drift, Random r) {
        int perDay = s.ticksPerDay();
        StockSpec.Tier tier = s.tier(c.risk);
        double ind = drift / perDay;
        if (c.base <= 0) c.base = c.price;
        if (c.start <= 0) c.start = c.base;
        c.base *= Math.exp(ind * c.sensitivity + s.baseKappa() * Math.log(c.start / c.base));
        // momentum: an AR(1) daily drift, mean life trend-days, spread tier.trend
        double a = Math.min(1, 1.0 / (s.trendDays() * perDay));
        c.trend = c.trend * (1 - a) + tier.trend() * Math.sqrt(a * (2 - a)) * r.nextGaussian();
        c.trend = Math.clamp(c.trend, -tier.trend() * 6, tier.trend() * 6);
        double z = r.nextGaussian();
        if (r.nextDouble() < FAT_TAIL) z *= 3;
        StockSpec.Industry i = industries.get(c.industry);
        double swing = i == null ? 1 : i.swing();
        double shared = s.industryVolatility() * swing * t.industry().getOrDefault(c.industry, 0.0) + ind;
        // minus half the variance (Ito): the price's mean, not only its log, stays put, so holding is no free lunch
        double ind2 = c.sensitivity * s.industryVolatility() * swing;
        double variance = c.volatility * c.volatility * (1 + 8 * FAT_TAIL) + ind2 * ind2 + s.marketVolatility() * s.marketVolatility();
        double ret = c.volatility * z + c.sensitivity * shared + s.marketVolatility() * t.market() + c.trend / perDay
                + s.kappa() * Math.log(c.base / c.price) - variance / 2
                // the same for the trend: over days it adds 2 x spread^2 x trend-days of variance a day
                - tier.trend() * tier.trend() * s.trendDays() / perDay;
        c.price = bound(c, c.price * Math.exp(ret));
        // far from its value: a crash (bubble) or a rebound gets likely, up to 3 a day
        double gap = Math.log(c.price / c.base);
        double over = Math.abs(gap) - s.bubble();
        // (a crash comes harder and sooner than a rebound: cheap is not a sure win)
        boolean crash = gap > 0;
        if (over > 0 && r.nextDouble() < Math.min(3, (crash ? 2 : 0.5) * over / s.bubble()) / perDay) {
            double size = crash ? 12 + r.nextDouble() * (tier.newsMax() - tier.newsMin() + 8) : 5 + r.nextDouble() * (tier.newsMax() - tier.newsMin());
            double moved = jump(c, crash ? -size : size, 0);
            c.trend = (crash ? -1 : 1) * tier.trend() * 1.5;
            return new Event(c, crash ? Kind.CRASH : Kind.REBOUND, moved);
        }
        return null;
    }

    /** A tick of the whole market: every company moves, then maybe a company news. Returns what happened. */
    public List<Event> tick(Collection<StockStore.Co> companies, Map<String, Double> drift, Random r) {
        List<Event> out = new ArrayList<>();
        Tick t = draw(r);
        List<StockStore.Co> open = new ArrayList<>();
        for (StockStore.Co c : companies) {
            if (c.halted || c.delisted) continue;
            open.add(c);
            Event e = step(c, t, drift.getOrDefault(c.industry, 0.0), r);
            if (e != null) out.add(e);
        }
        if (!open.isEmpty() && r.nextDouble() < s.newsPerDay() / s.ticksPerDay()) {
            StockStore.Co c = pick(open, r);
            out.add(new Event(c, Kind.NEWS, news(c, newsSize(c.risk, false, r), r)));
        }
        return out;
    }

    /** A company for the news: small companies are in it more often (tier weight). */
    public StockStore.Co pick(List<StockStore.Co> l, Random r) {
        double total = 0;
        for (StockStore.Co c : l) total += Math.max(0, s.tier(c.risk).weight());
        double x = r.nextDouble() * total;
        for (StockStore.Co c : l) {
            x -= Math.max(0, s.tier(c.risk).weight());
            if (x < 0) return c;
        }
        return l.get(r.nextInt(l.size()));
    }

    /** A news move in % (signed): the tier's range, now and then a big one up to the limit; earnings a bit bigger. */
    public double newsSize(int risk, boolean earnings, Random r) {
        StockSpec.Tier tier = s.tier(risk);
        double min = tier.newsMin(), max = tier.newsMax();
        if (earnings) {
            min *= 1.2;
            max *= 1.2;
        }
        double size = min + r.nextDouble() * Math.max(0, max - min);
        if (r.nextDouble() < tier.big() * (earnings ? 1.5 : 1)) {
            double top = s.limit() * 100;
            double from = Math.min(top, Math.max(max, 15));
            size = from + r.nextDouble() * Math.max(0, top - from);
        }
        return (r.nextBoolean() ? 1 : -1) * size;
    }

    /**
     * A news (or earnings) move: the price jumps, part of it stays in the value (news-base-share), and the trend
     * follows it (news-follow) or turns against it (재료 소멸). Returns the move as it really went, in %.
     */
    public double news(StockStore.Co c, double pct, Random r) {
        double moved = jump(c, pct, s.newsBaseShare());
        double push = Math.log(1 + moved / 100);
        if (r.nextDouble() < s.newsFollow()) c.trend += push * 0.5;
        else c.trend -= push * 0.6;
        StockSpec.Tier tier = s.tier(c.risk);
        c.trend = Math.clamp(c.trend, -tier.trend() * 6, tier.trend() * 6);
        return moved;
    }

    /** Moves a company by pct now; baseShare of the move stays in its value. Returns the real move in %. */
    public double jump(StockStore.Co c, double pct, double baseShare) {
        double before = c.price;
        c.price = bound(c, c.price * Math.max(0.01, 1 + pct / 100));
        double f = c.price / before;
        c.base *= Math.pow(f, baseShare);
        return (f - 1) * 100;
    }

    /** 실적 발표 of an industry: each company on its own, a bit bigger than news. */
    public List<Event> earnings(Collection<StockStore.Co> companies, String industry, Random r) {
        List<Event> out = new ArrayList<>();
        for (StockStore.Co c : companies) {
            if (!c.industry.equals(industry) || c.halted || c.delisted) continue;
            out.add(new Event(c, Kind.EARNINGS, news(c, newsSize(c.risk, true, r), r)));
        }
        return out;
    }

    /** The day closes: today's price is tomorrow's reference, the range starts again. */
    public static void newDay(StockStore.Co c) {
        c.prevClose = c.price;
        c.dayHigh = c.dayLow = c.price;
        c.limitShown = 0;
        c.tradedPrev = c.traded;
        c.traded = 0;
        c.boughtToday = 0;
    }

    /**
     * PER-like: the fair PER of its class times how far the price is from its listing price (earnings per share are
     * counted from that). Above the fair one = 비쌈, below = 쌈; it says where the price stands, not where it goes next.
     */
    public double per(StockStore.Co c) {
        double start = c.start > 0 ? c.start : c.price;
        return s.tier(c.risk).per() * c.price / start;
    }
}
