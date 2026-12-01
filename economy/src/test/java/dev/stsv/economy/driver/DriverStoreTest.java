package dev.stsv.economy.driver;

import dev.stsv.core.data.DatabaseModule;
import dev.stsv.core.data.Db;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Drivers, dorms and runs are kept over a restart; only open runs are read back. */
class DriverStoreTest {

    @TempDir
    Path dir;

    private static final UUID OWNER = UUID.randomUUID();

    @Test
    void driversDormsAndRunsComeBackAfterARestart() throws Exception {
        Db db = DatabaseModule.sqlite(dir.resolve("d.db"), Logger.getLogger("test"));
        try {
            DriverStore s = new DriverStore(db);
            s.init();
            Driver d = s.add(new Driver(0, OWNER, "회사원 김씨", "office", "economy:entity/bus/office_1", "A", 0.41, 0.65, 0.47,
                    Driver.traits("vault,~haggler"), 0, 0, 0, 0, 0, 1000, 0)).join();
            assertTrue(d.id() > 0);
            d.xp = 812.5;
            d.edu = 4;
            d.refines = 1;
            d.retrains = 2;
            d.books = 33;
            d.care = 0.6;
            s.save(d).join();
            s.dorm(OWNER, 4).join();
            s.dorm(OWNER, 5).join();
            DriverRun a = s.start(new DriverRun(0, OWNER, d.id(), 42, "stsv:light_truck", 4, "dock", "본사", "서해", 7, 7012.5, 1000, 2000, 3000,
                    0.556, 1.21, DriverRun.Status.RUNNING, 0, 0)).join();
            DriverRun b = s.start(new DriverRun(0, OWNER, d.id(), 43, "stsv:cargo_van", 4, "dock", "본사", "동해", 8, 6000, 1000, 2000, 3000,
                    0.5, 1.3, DriverRun.Status.RUNNING, 0, 0)).join();
            s.update(a.sold(312_000, 2)).join();
            s.update(b.ended(DriverRun.Status.FAILED)).join();
            d.run = a.id();
            s.save(d).join();

            DriverStore again = new DriverStore(db);
            again.init();
            List<Driver> all = again.all();
            assertEquals(1, all.size());
            Driver x = all.getFirst();
            assertEquals("회사원 김씨", x.name());
            assertEquals("office", x.type());
            assertEquals("economy:entity/bus/office_1", x.skin());
            assertEquals("A", x.grade());
            assertEquals(0.41, x.driving(), 1e-9);
            assertEquals(0.6, x.care(), 1e-9);
            assertEquals(0.47, x.luck(), 1e-9);
            assertEquals("vault,~haggler", x.traitCodes());
            assertEquals(812.5, x.xp(), 1e-9);
            assertEquals(4, x.edu());
            assertEquals(1, x.refines());
            assertEquals(2, x.retrains());
            assertEquals(33, x.books());
            assertEquals(a.id(), x.run());
            assertEquals(5, again.dorms().get(OWNER));
            List<DriverRun> open = again.open();
            assertEquals(1, open.size(), "the failed one is over");
            DriverRun r = open.getFirst();
            assertEquals(a.id(), r.id());
            assertEquals(DriverRun.Status.ARRIVED, r.status());
            assertEquals(312_000, r.paid());
            assertEquals(2, r.books());
            assertEquals(42, r.vehicle());
            assertEquals("서해", r.dock());
            assertEquals(7012.5, r.straight(), 1e-9);
            assertEquals(1.21, r.time(), 1e-9);
            assertEquals(2, again.latest(OWNER, 10).join().size());
            again.delete(x.id()).join();
            assertTrue(again.all().isEmpty());
        } finally {
            db.close();
        }
    }
}
