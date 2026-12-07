package dev.stsv.economy.droplog;

import dev.stsv.core.data.DatabaseModule;
import dev.stsv.core.data.Db;
import dev.stsv.economy.droplog.DropLogStore.Kind;
import dev.stsv.economy.droplog.DropLogStore.Row;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** 떨군 아이템 기록: the admin command's words and the store. */
class DropLogTest {

    private static final Logger LOG = Logger.getLogger("test");

    @Test
    void wordsAreTimesPagesAndARadius() {
        DropQuery q = DropQuery.parse(new String[]{"철수", "6h", "3"}, 1, false);
        assertEquals(6 * 3_600_000L, q.ms());
        assertEquals(3, q.page());
        assertNull(q.bad());
        assertEquals("360m", q.words(false));

        q = DropQuery.parse(new String[]{"철수"}, 1, false);
        assertEquals(-1, q.ms());
        assertEquals(1, q.page());
        assertEquals("", q.words(false));

        // 여기: the first number is the radius, the second the page
        q = DropQuery.parse(new String[]{"여기", "20", "2d", "4"}, 1, true);
        assertEquals(20, q.radius());
        assertEquals(4, q.page());
        assertEquals(2 * 86_400_000L, q.ms());
        assertEquals("20 2880m", q.words(true));
        assertEquals(DropQuery.MAX_RADIUS, DropQuery.parse(new String[]{"여기", "999"}, 1, true).radius());
        assertEquals(DropQuery.DEFAULT_RADIUS, DropQuery.parse(new String[]{"여기"}, 1, true).radius());

        assertEquals("어제", DropQuery.parse(new String[]{"철수", "어제"}, 1, false).bad());
        assertEquals(1, DropQuery.parse(new String[]{"철수", "0"}, 1, false).page());
    }

    private static Row row(long at, Kind k, UUID actor, UUID owner, int x, String note, UUID entity) {
        return new Row(0, at, k, actor, actor == null ? null : "a", owner, "o", "world", x, 64, 0, new byte[]{1}, "다이아몬드", 3, note, entity);
    }

    @Test
    void theStore(@TempDir Path dir) throws Exception {
        Db db = DatabaseModule.sqlite(dir.resolve("stsv.db"), LOG);
        DropLogStore s = new DropLogStore(db);
        s.init();
        s.init();   // twice: the migration runs once
        UUID owner = UUID.randomUUID(), thief = UUID.randomUUID(), other = UUID.randomUUID(), item = UUID.randomUUID();
        s.write(List.of(
                row(1_000, Kind.DROP, owner, owner, 0, null, item),
                row(2_000, Kind.PICKUP, thief, owner, 1, null, item),
                row(3_000, Kind.LOST, null, owner, 2, "despawn", UUID.randomUUID()),
                row(4_000, Kind.DROP, other, other, 500, null, UUID.randomUUID()))).get();

        // the owner sees their drop, who picked it up, and what was lost; the thief sees their pickup
        List<Row> mine = s.of(owner, 0, 0, 10).get();
        assertEquals(List.of(Kind.LOST, Kind.PICKUP, Kind.DROP), mine.stream().map(Row::kind).toList());
        assertNull(mine.getFirst().actor());
        assertEquals("despawn", mine.getFirst().note());
        assertEquals(List.of(Kind.PICKUP), s.of(thief, 0, 0, 10).get().stream().map(Row::kind).toList());
        assertEquals(thief, s.of(thief, 0, 0, 10).get().getFirst().actor());
        assertEquals(1, s.of(owner, 0, 1, 1).get().size());   // a page
        assertEquals(1, s.of(owner, 2_500, 0, 10).get().size());   // since

        // near a spot: the other drop is 500 blocks away
        assertEquals(3, s.near("world", 0, 64, 0, 8, 0, 0, 10).get().size());
        assertEquals(0, s.near("world_nether", 0, 64, 0, 8, 0, 0, 10).get().size());

        // one item's trail, oldest first
        assertEquals(List.of(Kind.DROP, Kind.PICKUP), s.trail(item).get().stream().map(Row::kind).toList());

        assertEquals(2, s.prune(2_500).get());
        assertEquals(2, s.near("world", 0, 64, 0, 1000, 0, 0, 10).get().size());
        db.close();
    }
}
