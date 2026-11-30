package dev.stsv.economy.stock;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The numbers the windows show about a company and a holding (pure, unit-tested): 시가총액, PER and whether that is
 * cheap or dear, the period's high and low, 거래량, 평균 단가 and 수익률, how a price went since a news, the 상승 /
 * 하락 / 거래량 TOP lists.
 */
public final class StockInfo {

    private StockInfo() {}

    /** 시가총액: price x shares issued. */
    public static double marketCap(StockStore.Co c) {
        return c.price * c.shares;
    }

    /** A big amount the Korean way: 2,000만, 1.2억, 3,500 (no unit). */
    public static String korean(double v) {
        double a = Math.abs(v);
        String sign = v < 0 ? "-" : "";
        if (a >= 1e8) return sign + String.format(Locale.ROOT, a >= 1e10 ? "%,.0f억" : "%,.1f억", a / 1e8);
        if (a >= 1e4) return sign + String.format(Locale.ROOT, "%,.0f만", a / 1e4);
        return sign + String.format(Locale.ROOT, "%,.0f", a);
    }

    /** "cheap" under 85% of the fair PER, "dear" over 120%, else "fair". */
    public static String perLabel(double per, double fair) {
        if (fair <= 0) return "fair";
        double r = per / fair;
        return r < 0.85 ? "cheap" : r > 1.2 ? "dear" : "fair";
    }

    /** Lowest and highest of the last `days` day candles (day numbers > today - days) and the price now. */
    public static double[] periodRange(List<StockStore.Candle> daily, int today, int days, double price) {
        double lo = price, hi = price;
        for (StockStore.Candle k : daily) {
            if (k.t() <= today - days) continue;
            lo = Math.min(lo, k.low());
            hi = Math.max(hi, k.high());
        }
        return new double[]{lo, hi};
    }

    /** Average price paid per share (평균 단가); 0 without shares. */
    public static double average(StockStore.Hold h) {
        return h == null || h.shares <= 0 ? 0 : h.cost / h.shares;
    }

    /** Return in % of value over cost (수익률); 0 without cost. */
    public static double returnPct(double value, double cost) {
        return cost <= 0 ? 0 : (value / cost - 1) * 100;
    }

    /** How the price went since a news (in %), or NaN for an old news that did not keep its price. */
    public static double sinceNews(StockStore.News n, double priceNow) {
        return n.price() <= 0 ? Double.NaN : (priceNow / n.price() - 1) * 100;
    }

    /** "up": today's biggest risers, "down": fallers, "volume": most traded today (then yesterday). At most n. */
    public static List<StockStore.Co> top(Collection<StockStore.Co> companies, String kind, int n) {
        List<StockStore.Co> l = new ArrayList<>();
        for (StockStore.Co c : companies) if (!c.delisted) l.add(c);
        Comparator<StockStore.Co> by = switch (kind) {
            case "down" -> Comparator.comparingDouble(StockStore.Co::dayChange);
            case "volume" -> Comparator.comparingLong((StockStore.Co c) -> c.traded).reversed()
                    .thenComparing(Comparator.comparingLong((StockStore.Co c) -> c.tradedPrev).reversed());
            default -> Comparator.comparingDouble(StockStore.Co::dayChange).reversed();
        };
        l.sort(by.thenComparing(c -> c.id));
        if (kind.equals("up")) l.removeIf(c -> c.dayChange() <= 0);
        if (kind.equals("down")) l.removeIf(c -> c.dayChange() >= 0);
        return l.subList(0, Math.min(n, l.size()));
    }

    /** Dividend yield a year (%): last week's dividend per share x 52 over the price. */
    public static double yieldPct(double perShareWeek, double price) {
        return price <= 0 ? 0 : perShareWeek * 52 / price * 100;
    }
}
