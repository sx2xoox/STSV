package dev.stsv.economy.stock;

import dev.stsv.core.data.DatabaseModule;
import dev.stsv.core.data.Db;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The details the stock windows show, and that a market saved before them keeps working. */
class StockInfoTest {

    private static StockStore.Co co(String id, double price, double prevClose, long shares) {
        StockStore.Co c = new StockStore.Co(id);
        c.name = id;
        c.industry = "steel";
        c.risk = 2;
        c.shares = shares;
        c.start = c.base = c.dayHigh = c.dayLow = price;
        c.price = price;
        c.prevClose = prevClose;
        return c;
    }

    @Test
    void companyAndHoldingNumbers() {
        StockStore.Co c = co("a", 2000, 1800, 10000);
        assertEquals(20_000_000, StockInfo.marketCap(c), 1e-6);
        assertEquals("2,000만", StockInfo.korean(20_000_000));
        assertEquals("1.5억", StockInfo.korean(150_000_000));
        assertEquals("9,999", StockInfo.korean(9_999));
        assertEquals("cheap", StockInfo.perLabel(8, 12));
        assertEquals("fair", StockInfo.perLabel(12, 12));
        assertEquals("dear", StockInfo.perLabel(15, 12));
        // the period's range: only day candles inside it, and the price now
        List<StockStore.Candle> daily = List.of(new StockStore.Candle(1, 100, 400, 50, 120), new StockStore.Candle(50, 1500, 2600, 1400, 1900),
                new StockStore.Candle(59, 1900, 2100, 1700, 1800));
        double[] r = StockInfo.periodRange(daily, 60, 60, 2000);
        assertEquals(1400, r[0], 1e-9, "day 1 is out of the last 60 days");
        assertEquals(2600, r[1], 1e-9);
        // 평균 단가 and 수익률
        StockStore.Hold h = new StockStore.Hold(UUID.randomUUID(), "a");
        h.shares = 40;
        h.cost = 60_000;
        assertEquals(1500, StockInfo.average(h), 1e-9);
        assertEquals(33.333, StockInfo.returnPct(40 * 2000, h.cost), 1e-3);
        assertEquals(0, StockInfo.average(null), 1e-9);
        assertEquals(0, StockInfo.returnPct(100, 0), 1e-9);
        // since a news; an old news without its price says nothing
        assertEquals(10, StockInfo.sinceNews(new StockStore.News(1, "a", "x", 1818.18, 5), 2000), 0.01);
        assertTrue(Double.isNaN(StockInfo.sinceNews(new StockStore.News(1, "a", "x"), 2000)));
        assertEquals(5.2, StockInfo.yieldPct(2, 2000), 1e-9);
    }

    @Test
    void topListsByTodaysChangeAndVolume() {
        StockStore.Co up = co("up", 130, 100, 1000), up2 = co("up2", 105, 100, 1000), flat = co("flat", 100, 100, 1000),
                down = co("down", 80, 100, 1000), gone = co("gone", 300, 100, 1000);
        gone.delisted = true;
        flat.traded = 500;
        down.traded = 20;
        up2.tradedPrev = 900;
        List<StockStore.Co> all = List.of(flat, down, up2, up, gone);
        assertEquals(List.of(up, up2), StockInfo.top(all, "up", 10), "risers only, biggest first, no delisted");
        assertEquals(List.of(down), StockInfo.top(all, "down", 10));
        assertEquals(List.of(flat, down), StockInfo.top(all, "volume", 2), "today first, then yesterday");
        assertEquals(1, StockInfo.top(all, "up", 1).size());
    }

    @Test
    void aMarketSavedBeforeTheNewColumnsKeepsItsPricesAndHoldings(@TempDir Path dir) throws Exception {
        Db db = DatabaseModule.sqlite(dir.resolve("stsv.db"), Logger.getLogger("test"));
        // the schema as it was (eco_stock v1) with a company, a holding and a news
        db.migrate("eco_stock", List.of(List.of(
                "CREATE TABLE IF NOT EXISTS eco_stock_co (id VARCHAR(64) NOT NULL PRIMARY KEY, name VARCHAR(64) NOT NULL, industry VARCHAR(32) NOT NULL, "
                        + "risk INT NOT NULL, shares BIGINT NOT NULL, start DOUBLE NOT NULL, base DOUBLE NOT NULL, price DOUBLE NOT NULL, "
                        + "prev_close DOUBLE NOT NULL, day_high DOUBLE NOT NULL, day_low DOUBLE NOT NULL, volatility DOUBLE NOT NULL, "
                        + "sensitivity DOUBLE NOT NULL, dividend DOUBLE NOT NULL, halted INT NOT NULL, delisted INT NOT NULL, listed INT NOT NULL, "
                        + "overrides VARCHAR(255) NOT NULL, limit_shown INT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS eco_stock_hold (player CHAR(36) NOT NULL, company VARCHAR(64) NOT NULL, shares BIGINT NOT NULL, "
                        + "cost DOUBLE NOT NULL, locked BIGINT NOT NULL, lock_until BIGINT NOT NULL, band INT NOT NULL, PRIMARY KEY (player, company))",
                "CREATE TABLE IF NOT EXISTS eco_stock_candle (company VARCHAR(64) NOT NULL, kind CHAR(1) NOT NULL, t BIGINT NOT NULL, "
                        + "o DOUBLE NOT NULL, h DOUBLE NOT NULL, l DOUBLE NOT NULL, c DOUBLE NOT NULL, PRIMARY KEY (company, kind, t))",
                "CREATE TABLE IF NOT EXISTS eco_stock_news (at BIGINT NOT NULL, company VARCHAR(64) NOT NULL, line VARCHAR(512) NOT NULL)",
                "CREATE TABLE IF NOT EXISTS eco_stock_activity (day INT NOT NULL, industry VARCHAR(32) NOT NULL, value DOUBLE NOT NULL, "
                        + "PRIMARY KEY (day, industry))",
                "CREATE TABLE IF NOT EXISTS eco_stock_week (player CHAR(36) NOT NULL PRIMARY KEY, week INT NOT NULL, start_value DOUBLE NOT NULL, "
                        + "flow DOUBLE NOT NULL, invested DOUBLE NOT NULL)")));
        UUID p = UUID.randomUUID();
        db.sync(x -> {
            Db.update(x, "INSERT INTO eco_stock_co VALUES ('hanseong', '한성제철', 'steel', 1, 10000, 2000, 2100, 2234.5, 2200, 2250, 2190, 0.0017, 0.8, 1, 0, 0, 0, '', 0)");
            Db.update(x, "INSERT INTO eco_stock_hold VALUES (?, 'hanseong', 30, 60000, 0, 0, 1)", p.toString());
            Db.update(x, "INSERT INTO eco_stock_news VALUES (10, 'hanseong', '[속보] 한성제철…')");
            return null;
        });

        StockStore st = new StockStore(db);
        st.init();
        StockStore.Co c = st.company("hanseong");
        assertEquals(2234.5, c.price, 1e-9, "the price is kept");
        assertEquals(2100, c.base, 1e-9);
        assertEquals(0, c.trend, 1e-9, "no momentum yet");
        assertEquals(0, c.traded);
        assertEquals(30, st.holdings(p).get("hanseong").shares);
        assertEquals(60000, st.holdings(p).get("hanseong").cost, 1e-9);
        StockStore.News n = st.news().getFirst();
        assertEquals(0, n.price(), 1e-9, "an old news has no price: no reaction shown");
        assertTrue(Double.isNaN(StockInfo.sinceNews(n, c.price)));

        // the new fields are saved and read back
        c.trend = 0.012;
        c.traded = 77;
        c.tradedPrev = 5;
        st.save(c);
        st.addNews(20, "hanseong", "[단독] 한성제철…", 2300, 6.5);
        db.sync(x -> null);
        StockStore st2 = new StockStore(db);
        st2.init();
        StockStore.Co c2 = st2.company("hanseong");
        assertEquals(0.012, c2.trend, 1e-12);
        assertEquals(77, c2.traded);
        assertEquals(5, c2.tradedPrev);
        assertEquals(2300, st2.news().getLast().price(), 1e-9);
        assertEquals(6.5, st2.news().getLast().pct(), 1e-9);
        // and a stored price far beyond the new limits is walked back by the day's band, never thrown to the floor
        StockEngine e = new StockEngine(StockSimulationTest.shipped());
        c2.prevClose = c2.price;
        double[] b = e.band(c2);
        assertTrue(b[0] <= c2.price && c2.price <= b[1]);
        db.close();
        assertTrue(Files.exists(dir.resolve("stsv.db")));
    }
}
