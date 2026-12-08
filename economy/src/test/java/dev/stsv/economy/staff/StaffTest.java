package dev.stsv.economy.staff;

import dev.stsv.core.data.DatabaseModule;
import dev.stsv.core.data.Db;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 직원 (3.173.0): three stats, no grades; the old 기사 rows read back as workers with what they had learned folded in. */
class StaffTest {

    @TempDir
    Path dir;

    private static final UUID OWNER = UUID.randomUUID();

    private static StaffSpec content() {
        List<String> problems = new ArrayList<>();
        StaffSpec s = StaffSpec.parse(YamlConfiguration.loadConfiguration(new File("content/economy/factory.yml")).getConfigurationSection("staff"),
                problems);
        assertEquals(List.of(), problems);
        return s;
    }

    @Test
    void factoryYmlSaysWhatEachStatDoes() {
        StaffSpec s = content();
        assertEquals(0.30, s.speed(), 1e-9);
        assertEquals(0.25, s.care(), 1e-9);
        assertEquals(0.01, s.luxury(), 1e-9, "명품 is rare: 1% a pallet with 행운 1");
        assertEquals(12, s.faces().size());
        for (StaffSpec.Face f : s.faces().values()) assertFalse(f.label().contains("운송"), "no driver words: " + f.label());
        double[] fx = s.effects(new double[]{1, 0.5, 0.4});
        assertEquals(0.30, fx[0], 1e-9);
        assertEquals(0.125, fx[1], 1e-9);
        assertEquals(0.004, fx[2], 1e-9);
    }

    @Test
    void highStatsAreRare() {
        StaffSpec s = content();
        assertEquals(0.1, s.roll(0), 1e-9);
        assertEquals(1.0, s.roll(1), 1e-9);
        assertTrue(s.roll(0.5) < 0.4, "the middle roll is low: " + s.roll(0.5));
        double nine = s.atLeast(0.9);
        assertTrue(nine > 0.03 && nine < 0.08, "0.9 or more: " + nine);
        assertEquals(1.0, s.atLeast(0.05), 1e-9);
        // the roll and the odds agree
        double r = 1 - nine;
        assertEquals(0.9, s.roll(r), 0.011);
    }

    @Test
    void anOldDriverKeepsWhatItLearnedAsStats() {
        // +4 교육 and Lv 10 (810 experience): 8%p + 2.7%p on each, at most 1
        double[] st = StaffSpec.fold(0.41, 0.65, 0.95, 4, 810);
        assertEquals(0.52, st[0], 1e-9);
        assertEquals(0.76, st[1], 1e-9);
        assertEquals(1.0, st[2], 1e-9);
        assertEquals(1, StaffSpec.level(0));
        assertEquals(10, StaffSpec.level(810));
        assertEquals(30, StaffSpec.level(1e9));
        assertEquals("생산직 김씨", StaffModule.renamed("운송 담당 김씨", new StaffSpec.Face("trucker_1", null, "생산직")));
        assertEquals("포장 담당 이씨", StaffModule.renamed("냉동창고 출신 이씨", new StaffSpec.Face("cold_1", null, "포장 담당")));
    }

    @Test
    void workersAndOldRowsComeBackAfterARestart() throws Exception {
        Db db = DatabaseModule.sqlite(dir.resolve("w.db"), Logger.getLogger("test"));
        try {
            WorkerStore s = new WorkerStore(db);
            s.init();
            // an old 기사 row (a grade, 교육, experience, on a run), as 3.172.0 left it
            db.execute("INSERT INTO stsv_eco_driver (owner, name, type, skin, grade, driving, care, luck, traits, xp, edu, refines, retrains, "
                    + "books, created, run) VALUES (?, '운송 담당 박씨', 'trucker_1', 'x', 'A', 0.5, 0.6, 0.7, 'racer', 810, 4, 1, 0, 30, 5, 9)",
                    OWNER.toString()).join();
            db.execute("INSERT INTO stsv_eco_driver_run (owner, driver, vehicle, item, generation, kind, terminal, dock, trip, straight, started, "
                    + "sell, eta, ratio, time_mult, status, paid, books) VALUES (?, 1, 42, 'stsv:light_truck', 4, 'dock', '본사', '서해', 7, 1, 1, 1, 1, "
                    + "0.5, 1, 'RUNNING', 0, 0)", OWNER.toString()).join();
            Worker w = s.add(new Worker(0, OWNER, "신입 김씨", "young_1", "y", 0.2, 0.3, 0.4, 10)).join();
            assertTrue(w.id() > 1);
            s.dorm(OWNER, 4).join();

            List<WorkerStore.Row> rows = s.all();
            assertEquals(2, rows.size());
            WorkerStore.Row old = rows.getFirst();
            assertTrue(old.old());
            assertEquals(4, old.edu());
            assertEquals(0.5, old.worker().speed(), 1e-9, "driving is 속도");
            assertFalse(rows.get(1).old());
            assertEquals(List.of(new WorkerStore.OldRun(1, 42)), s.oldRuns());

            // folded once: no grade, nothing learned left
            Worker o = old.worker();
            o.speed = 0.61;
            s.save(o).join();
            s.endOldRun(1).join();
            WorkerStore again = new WorkerStore(db);
            again.init();
            WorkerStore.Row back = again.all().getFirst();
            assertFalse(back.old());
            assertEquals(0, back.edu());
            assertEquals(0.61, back.worker().speed(), 1e-9);
            assertEquals(List.of(), again.oldRuns());
            assertEquals(4, again.dorms().get(OWNER));
        } finally {
            db.close();
        }
    }
}
