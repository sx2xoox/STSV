package dev.stsv.core.minigame.bowling;

import dev.stsv.core.data.DatabaseModule;
import dev.stsv.core.data.Db;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The records: the best game and how it was bowled, the average, the counts, the ranking, and that they survive a restart. */
class BowlingStoreTest {

    @Test
    void aGameAddsUp() {
        UUID u = UUID.randomUUID();
        BowlingStore.Row r = new BowlingStore.Row(u, "a", 0, 0, 0, BowlingStore.With.PEOPLE, 0, 0, 0, 0, 0);
        r = BowlingStore.apply(r, "a", 120, 2, 3, BowlingStore.With.ALONE, 10);
        assertEquals(120, r.best());
        assertEquals(BowlingStore.With.ALONE, r.bestWith());
        assertEquals(120, r.average());
        r = BowlingStore.apply(r, "b", 181, 5, 4, BowlingStore.With.BOT, 20);
        assertEquals("b", r.name());
        assertEquals(181, r.best());
        assertEquals(BowlingStore.With.BOT, r.bestWith());
        assertEquals(20, r.bestAt());
        assertEquals(151, r.average(), "150.5 rounds up");
        // a worse game keeps the best and who it was with
        r = BowlingStore.apply(r, "b", 90, 0, 1, BowlingStore.With.PEOPLE, 30);
        assertEquals(181, r.best());
        assertEquals(BowlingStore.With.BOT, r.bestWith());
        assertEquals(20, r.bestAt());
        assertEquals(3, r.games());
        assertEquals(7, r.strikes());
        assertEquals(8, r.spares());
        assertEquals(0, r.perfects());
        assertEquals(30, r.updated());
        r = BowlingStore.apply(r, "b", 300, 12, 0, BowlingStore.With.PEOPLE, 40);
        assertEquals(1, r.perfects());
        assertEquals(300, r.best());
        assertEquals(BowlingStore.With.PEOPLE, r.bestWith());
        // a first game of nothing is still a best
        BowlingStore.Row z = BowlingStore.apply(new BowlingStore.Row(u, "a", 0, 0, 0, BowlingStore.With.PEOPLE, 0, 0, 0, 0, 0), "a", 0, 0, 0, BowlingStore.With.ALONE, 5);
        assertEquals(BowlingStore.With.ALONE, z.bestWith());
        assertEquals(1, z.games());
    }

    @Test
    void recordsRankAndSurviveARestart(@TempDir Path dir) throws Exception {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        Db db = DatabaseModule.sqlite(dir.resolve("stsv.db"), Logger.getLogger("test"));
        BowlingStore s = new BowlingStore(db);
        s.init();
        assertNull(s.get(a));
        assertEquals(0, s.rank(a));
        s.record(a, "Ann", 150, 3, 4, BowlingStore.With.BOT, 1);
        s.record(b, "Bob", 210, 7, 2, BowlingStore.With.PEOPLE, 2);
        s.record(c, "Cy", 150, 2, 6, BowlingStore.With.ALONE, 3);
        s.record(a, "Ann", 100, 1, 1, BowlingStore.With.PEOPLE, 4);
        assertEquals(List.of("Bob", "Ann", "Cy"), s.top(10).stream().map(BowlingStore.Row::name).toList(), "the best first; a tie to who got there first");
        assertEquals(2, s.top(2).size());
        assertEquals(1, s.rank(b));
        assertEquals(3, s.rank(c));
        assertEquals("Ann", s.byName("ann").name());
        assertNull(s.byName("nobody"));
        db.async(x -> 0).get();
        db.close();

        Db again = DatabaseModule.sqlite(dir.resolve("stsv.db"), Logger.getLogger("test"));
        BowlingStore r = new BowlingStore(again);
        r.init();
        BowlingStore.Row ann = r.get(a);
        assertEquals(2, ann.games());
        assertEquals(150, ann.best());
        assertEquals(BowlingStore.With.BOT, ann.bestWith());
        assertEquals(125, ann.average());
        assertEquals(4, ann.strikes());
        assertEquals(5, ann.spares());
        assertEquals(1, r.reset(a).get());
        assertNull(r.get(a));
        assertEquals(2, r.reset(null).get());
        assertEquals(0, r.top(10).size());
        again.close();
    }
}
