package dev.stsv.economy.consign;

import dev.stsv.core.data.DatabaseModule;
import dev.stsv.core.data.Db;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Consignments (their goods in escrow), freight jobs, the day's takes and the trip links are kept over a restart. */
class ConsignStoreTest {

    @TempDir
    Path dir;

    private static final UUID OWNER = UUID.randomUUID(), CARRIER = UUID.randomUUID(), OTHER = UUID.randomUUID();

    @Test
    void consignmentsFreightAndLinksComeBackAfterARestart() throws Exception {
        Db db = DatabaseModule.sqlite(dir.resolve("c.db"), Logger.getLogger("test"));
        try {
            ConsignStore s = new ConsignStore(db);
            s.init();
            byte[] goods = {1, 2, 3, 4, 5};
            Consignment a = s.add(new Consignment(0, OWNER, "주인", goods, "철강 공구 외 3종", 240_000, Consignment.Mode.AUTO, 85, 15, "서해", "본사",
                    1000, "abc", Consignment.Status.OPEN, null, 0, 0, 0, 0)).join();
            Consignment b = s.add(new Consignment(0, OWNER, "주인", new byte[]{9}, "김치", 30_000, Consignment.Mode.MANUAL, 0, 0, null, "본사",
                    2000, "abc", Consignment.Status.OPEN, null, 0, 0, 0, 0)).join();
            assertTrue(a.id() > 0 && b.id() > a.id());
            // taking is first come: a second take of the same one fails
            assertTrue(s.take(a.id(), CARRIER, 5000, 42).join());
            assertFalse(s.take(a.id(), OTHER, 5001, 43).join());
            a.status = Consignment.Status.TAKEN;
            a.carrier = CARRIER;
            a.takenAt = 5000;
            a.vehicle = 42;
            a.trip = 7;
            s.save(a).join();
            s.link(ConsignStore.CONSIGN, a.id(), 7).join();
            // the owner cancels b; cancelling again (or taking it) fails
            assertTrue(s.close(b.id(), Consignment.Status.RETURNED).join());
            assertFalse(s.close(b.id(), Consignment.Status.RETURNED).join());
            assertFalse(s.take(b.id(), CARRIER, 6000, 42).join());

            FreightJob f = s.add(new FreightJob(0, 12, "제재소 목재", "본사", "서해", 80_000, 7012.5, FreightJob.Status.OPEN, null, 0, 0, 0, 0)).join();
            FreightJob g = s.add(new FreightJob(0, 12, "농협 비료", "본사", "동해", 60_000, 4000, FreightJob.Status.OPEN, null, 0, 0, 0, 0)).join();
            assertTrue(s.take(f.id(), CARRIER, 12, 7000, 42).join());
            assertFalse(s.take(g.id(), CARRIER, 12, 7001, 42).join(), "one a day");
            assertTrue(s.take(g.id(), OTHER, 12, 7002, 50).join());
            s.link(ConsignStore.FREIGHT, f.id(), 7).join();
            // sealed again with more on it: everything on trip 7 moves to trip 9
            s.relink(7, 9).join();

            ConsignStore again = new ConsignStore(db);
            again.init();
            List<Consignment> open = again.open();
            assertEquals(1, open.size());
            Consignment x = open.getFirst();
            assertEquals(a.id(), x.id());
            assertEquals(OWNER, x.owner());
            assertEquals("주인", x.ownerName());
            assertArrayEquals(goods, x.items());
            assertEquals("철강 공구 외 3종", x.summary());
            assertEquals(240_000, x.base());
            assertEquals(Consignment.Mode.AUTO, x.mode());
            assertEquals(85, x.minRatio());
            assertEquals(15, x.fee());
            assertEquals("서해", x.dock());
            assertEquals("본사", x.terminal());
            assertEquals(1000, x.created());
            assertEquals("abc", x.ip());
            assertEquals(Consignment.Status.TAKEN, x.status());
            assertEquals(CARRIER, x.carrier());
            assertEquals(5000, x.takenAt());
            assertEquals(42, x.vehicle());
            assertEquals(7, x.trip());
            Consignment back = again.get(b.id()).join();
            assertEquals(Consignment.Status.RETURNED, back.status());
            assertNull(back.dock());
            assertEquals(Consignment.Mode.MANUAL, back.mode());

            List<FreightJob> jobs = again.openFreight();
            assertEquals(2, jobs.size());
            assertEquals(FreightJob.Status.TAKEN, jobs.getFirst().status());
            assertEquals(CARRIER, jobs.getFirst().carrier());
            assertEquals(7012.5, jobs.getFirst().straight(), 1e-9);
            assertEquals(80_000, jobs.getFirst().fare());
            assertEquals(2, again.day(12).size());
            assertEquals(2, again.takers(12).size());
            assertTrue(again.takers(13).isEmpty());
            again.untake(OTHER, 12).join();
            assertEquals(List.of(CARRIER), again.takers(12));

            assertTrue(again.links(7).isEmpty());
            List<ConsignStore.Link> links = again.links(9);
            assertEquals(2, links.size());
            assertTrue(links.contains(new ConsignStore.Link(ConsignStore.CONSIGN, a.id(), 9)));
            assertTrue(links.contains(new ConsignStore.Link(ConsignStore.FREIGHT, f.id(), 9)));
            // linked again (one trip per thing)
            again.link(ConsignStore.CONSIGN, a.id(), 11).join();
            assertEquals(1, again.links(9).size());
            assertEquals(1, again.links(11).size());
            again.unlink(ConsignStore.CONSIGN, a.id()).join();
            assertTrue(again.links(11).isEmpty());
        } finally {
            db.close();
        }
    }
}
