package dev.stsv.economy.land;

import dev.stsv.core.data.Db;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The /땅 map (cells round the player, who owns what), coordinates typed to the [확인] buttons, and the release notices. */
class LandMenuLogicTest {

    private final UUID owner = UUID.randomUUID(), member = UUID.randomUUID(), stranger = UUID.randomUUID();

    @Test
    void theMapIsSevenByFiveRoundThePlayerNorthUp() {
        assertEquals(35, LandMap.COLUMNS * LandMap.ROWS);
        assertEquals(17, LandMap.center());
        assertEquals(new ChunkPos("w", 10, -4), LandMap.at("w", 10, -4, LandMap.center()));
        assertEquals(new ChunkPos("w", 7, -6), LandMap.at("w", 10, -4, 0), "top left = north-west corner");
        assertEquals(new ChunkPos("w", 13, -2), LandMap.at("w", 10, -4, 34), "bottom right = south-east corner");
        for (int i = 0; i < 35; i++) {
            ChunkPos c = LandMap.at("w", 0, 0, i);
            assertEquals(i, LandMap.index(c.x(), c.z()));
        }
        assertEquals(-1, LandMap.index(4, 0));
        assertEquals(-1, LandMap.index(0, 3));
    }

    @Test
    void cellsShowWhoseItIs() {
        Land mine = new Land(1, owner, 0), town = new Land(2, null, 0);
        mine.members.put(member, 0L);
        assertEquals(LandMap.Cell.MINE, LandMap.cell(mine, owner, true));
        assertEquals(LandMap.Cell.HOME, LandMap.cell(mine, member, true), "a member sees the land they live in");
        assertEquals(LandMap.Cell.OTHERS, LandMap.cell(mine, stranger, true));
        assertEquals(LandMap.Cell.SERVER, LandMap.cell(town, owner, true));
        assertEquals(LandMap.Cell.FREE, LandMap.cell(null, owner, true));
        assertEquals(LandMap.Cell.CLOSED, LandMap.cell(null, owner, false), "not the 건축월드");
    }

    @Test
    void typedCoordinatesReachOnlyNearChunks() {
        ChunkPos here = new ChunkPos("build", 0, 0);
        assertTrue(LandMap.near(here, new ChunkPos("build", LandMap.REACH, -LandMap.REACH)));
        assertFalse(LandMap.near(here, new ChunkPos("build", LandMap.REACH + 1, 0)));
        assertFalse(LandMap.near(here, new ChunkPos("other", 0, 0)));
    }

    @Test
    void taxForecastInWholeDays() {
        assertEquals(3, LandMap.daysCovered(350, 100));
        assertEquals(0, LandMap.daysCovered(99, 100));
        assertEquals(0, LandMap.daysCovered(-5, 100));
        assertEquals(-1, LandMap.daysCovered(1000, 0), "no tax: nothing to count");
    }

    @Test
    void releasedChunksAreWrittenDownAndReadBack() throws Exception {
        List<ChunkPos> gone = List.of(new ChunkPos("build", -3, 12), new ChunkPos("build", 4, -1), new ChunkPos("odd,world", 0, 0));
        assertEquals(gone, LandNotices.decode(LandNotices.encode(gone)));
        assertEquals(List.of(), LandNotices.decode(""));
        assertEquals(List.of(new ChunkPos("w", 1, 2)), LandNotices.decode("1,2,w;x,y,w;3"), "a damaged entry is skipped");
        // block coordinates of the chunk middles, as F3 shows them
        assertEquals("(-40, 200), (72, -8) +1", LandNotices.places(gone, 2));
        assertEquals("(-40, 200)", LandNotices.places(gone.subList(0, 1), 12));

        Path file = Files.createTempFile("land-notice", ".db");
        Db db = new Db(() -> java.sql.DriverManager.getConnection("jdbc:sqlite:" + file), Db.Dialect.SQLITE, 1,
                java.util.logging.Logger.getAnonymousLogger(), null);
        try {
            LandNotices store = new LandNotices(db);
            store.init();
            store.add(owner, gone.subList(0, 2), 5, 1, false).get();
            store.add(member, gone.subList(0, 2), 5, 1, true).get();
            LandNotices again = new LandNotices(db);   // a restart
            again.init();
            List<LandNotices.Notice> waiting = again.list(owner).get();
            assertEquals(1, waiting.size());
            assertEquals(gone.subList(0, 2), waiting.getFirst().chunks());
            assertEquals(5, waiting.getFirst().size());
            assertFalse(waiting.getFirst().empty());
            again.clear(owner, waiting.getLast().id()).get();
            assertTrue(again.list(owner).get().isEmpty());
            assertEquals(1, again.list(member).get().size(), "each person sees it once on their own join");
            assertTrue(again.list(member).get().getFirst().empty(), "released because nobody came: told so");
        } finally {
            db.close();
            Files.deleteIfExists(file);
        }
    }
}
