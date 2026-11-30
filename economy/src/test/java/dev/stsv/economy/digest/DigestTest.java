package dev.stsv.economy.digest;

import dev.stsv.core.data.Db;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 자리 비운 사이: notices fold into one short block, and wait in the database until shown (a restart keeps them). */
class DigestTest {

    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    private static Digest.Entry e(long id, String kind, String text) {
        return new Digest.Entry(id, A, kind, text, id);
    }

    @Test
    void sameNoticesFoldAndTheRestIsCounted() {
        List<Digest.Entry> in = List.of(e(1, "auction", "#1 sold"), e(2, "land", "released"), e(3, "auction", "#1 sold"),
                e(4, "rank", "2nd"), e(5, "auction", "#1 sold"), e(6, "request", "paid"));
        Digest.Summary s = Digest.compact(in, 3);
        assertEquals(6, s.total());
        assertEquals(List.of(new Digest.Line("auction", "#1 sold", 3), new Digest.Line("land", "released", 1), new Digest.Line("rank", "2nd", 1)),
                s.lines(), "first-seen order, repeats folded");
        assertEquals(1, s.more(), "the request line did not fit");
        assertEquals(6, Digest.lastId(in));
        // the same text of another kind is another line
        assertEquals(2, Digest.compact(List.of(e(1, "auction", "x"), e(2, "stock", "x")), 8).lines().size());
        assertTrue(Digest.compact(List.of(), 8).empty());
        assertEquals(0, Digest.compact(List.of(e(1, "land", "x")), 0).lines().size());
        assertEquals(1, Digest.compact(List.of(e(1, "land", "x")), 0).more());
    }

    private static Db db(Path file) {
        return new Db(() -> java.sql.DriverManager.getConnection("jdbc:sqlite:" + file), Db.Dialect.SQLITE, 1,
                java.util.logging.Logger.getAnonymousLogger(), null);
    }

    @Test
    void noticesSurviveARestartAndOnlyWhatWasShownIsCleared() throws Exception {
        Path file = Files.createTempFile("digest", ".db");
        Db db = db(file);
        try {
            DigestStore store = new DigestStore(db);
            store.init();
            store.add(A, "auction", "#3 sold", 1).get();
            store.add(A, "land", "2 chunks released", 2).get();
            store.add(B, "rank", "3rd", 3).get();
            // a restart: a new store on the same database
            DigestStore again = new DigestStore(db);
            again.init();
            List<Digest.Entry> shown = again.list(A).get();
            assertEquals(List.of("#3 sold", "2 chunks released"), shown.stream().map(Digest.Entry::text).toList());
            // posted after the list was read (while it was being shown): kept for the next join
            again.add(A, "stock", "dividend", 4).get();
            again.clear(A, Digest.lastId(shown)).get();
            assertEquals(List.of("dividend"), again.list(A).get().stream().map(Digest.Entry::text).toList());
            assertEquals(1, again.list(B).get().size(), "someone else's stay");
        } finally {
            db.close();
            Files.deleteIfExists(file);
        }
    }

    @Test
    void aLongAbsenceKeepsOnlyTheNewest() throws Exception {
        Path file = Files.createTempFile("digest-cap", ".db");
        Db db = db(file);
        try {
            DigestStore store = new DigestStore(db);
            store.init();
            for (int i = 0; i < DigestStore.KEEP + 5; i++) store.add(A, "auction", "n" + i, i);
            List<Digest.Entry> all = store.list(A).get();
            assertEquals(DigestStore.KEEP, all.size());
            List<String> texts = new ArrayList<>(all.stream().map(Digest.Entry::text).toList());
            assertEquals("n5", texts.getFirst(), "the oldest went first");
            assertEquals("n" + (DigestStore.KEEP + 4), texts.getLast());
        } finally {
            db.close();
            Files.deleteIfExists(file);
        }
    }
}
