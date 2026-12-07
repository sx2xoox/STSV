package dev.stsv.economy.license;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 운전면허 (LicenseSpec) against the real licenses.yml and the vehicles. */
class LicenseTest {

    static final Path ECO = Path.of(System.getProperty("stsv.content")).resolve("economy");
    static final Path CORE = Path.of(System.getProperty("stsv.content")).toAbsolutePath().getParent().getParent().resolve("content/stsv");

    static LicenseSpec spec() {
        List<String> problems = new ArrayList<>();
        LicenseSpec s = LicenseSpec.parse(YamlConfiguration.loadConfiguration(ECO.resolve("licenses.yml").toFile()), problems);
        assertEquals(List.of(), problems);
        return s;
    }

    @Test
    void fourRungsCoverEveryGenerationOnce() {
        LicenseSpec s = spec();
        assertEquals(List.of("새싹 면허", "보통 면허", "1종 면허", "대형 면허"), s.ladder().stream().map(LicenseSpec.License::name).toList());
        for (int g = 1; g <= 5; g++) assertTrue(s.needed("stsv:x", g) > 0, g + "세대");
        assertEquals(1, s.needed("stsv:x", 1));
        assertEquals(2, s.needed("stsv:x", 2));
        assertEquals(2, s.needed("stsv:x", 3));
        assertEquals(3, s.needed("stsv:x", 4));
        assertEquals(4, s.needed("stsv:x", 5));
        assertEquals(0, s.needed("stsv:sports_car", 0), "fun and event vehicles need none");
        // the owner's table: buses and boats by name
        assertEquals(1, s.needed("stsv:mini_bus", 0));
        assertEquals(2, s.needed("stsv:village_bus", 0));
        assertEquals(3, s.needed("stsv:limousine_bus", 0));
        assertEquals(1, s.needed("stsv:rowboat", 2), "the 나룻배 is a 새싹 boat though it is 2세대");
        assertEquals(2, s.needed("stsv:fishing_boat", 3));
        assertEquals(3, s.needed("stsv:coastal_boat", 4));
        assertEquals(4, s.needed("economy:cargo_truck", 5));
    }

    @Test
    void everyNamedVehicleExists() throws Exception {
        StringBuilder all = new StringBuilder();
        try (var files = Files.list(CORE.resolve("items"))) {
            for (Path f : files.toList()) all.append(Files.readString(f));
        }
        for (LicenseSpec.License l : spec().ladder()) {
            for (String v : l.vehicles()) {
                assertTrue(v.startsWith("stsv:"), v);
                assertTrue(all.indexOf("\n" + v.substring(5) + ":\n") >= 0, v + " is a vehicle item");
            }
        }
    }

    @Test
    void eachRungAsksForWorkWithTheOneBelow() {
        LicenseSpec s = spec();
        LicenseSpec.Need sprout = s.rung(1).need(), normal = s.rung(2).need(), first = s.rung(3).need(), heavy = s.rung(4).need();
        assertEquals("dock", sprout.guide());
        assertFalse(LicenseSpec.met(sprout, new LicenseSpec.Progress(false, 99, 99, 999, 999)));
        assertTrue(LicenseSpec.met(sprout, new LicenseSpec.Progress(true, 0, 1, 0, 0)));
        // 보통: Lv10 and 3 sales with the 1세대, or 30 bus passengers, or 100 fish
        assertFalse(LicenseSpec.met(normal, new LicenseSpec.Progress(true, 3, 9, 0, 0)));
        assertTrue(LicenseSpec.met(normal, new LicenseSpec.Progress(true, 3, 10, 0, 0)));
        assertTrue(LicenseSpec.met(normal, new LicenseSpec.Progress(true, 0, 10, 30, 0)));
        assertTrue(LicenseSpec.met(normal, new LicenseSpec.Progress(true, 0, 10, 0, 100)));
        assertFalse(LicenseSpec.met(normal, new LicenseSpec.Progress(true, 2, 50, 29, 99)));
        assertEquals(java.util.Set.of(1), normal.dockWith());
        assertEquals(java.util.Set.of(2, 3), first.dockWith());
        assertEquals(java.util.Set.of(4), heavy.dockWith());
        assertTrue(first.level() > normal.level() && heavy.level() > first.level());
        assertTrue(LicenseSpec.met(heavy, new LicenseSpec.Progress(true, 20, 35, 0, 0)));
        assertFalse(LicenseSpec.met(heavy, new LicenseSpec.Progress(true, 19, 35, 9999, 9999)), "대형: only by driving the 4세대");
    }

    @Test
    void heldLicencesSurviveTheRoundTrip() {
        LicenseSpec.Held h = LicenseSpec.Held.NONE.upTo(2, 1000);
        assertEquals(2, h.rung());
        assertEquals(List.of(1000L, 1000L), h.since());
        LicenseSpec.Held h2 = LicenseSpec.Held.decode(h.upTo(4, 2000).encode());
        assertEquals(4, h2.rung());
        assertEquals(List.of(1000L, 1000L, 2000L, 2000L), h2.since());
        assertSame(h2, h2.upTo(3, 5000), "never down");
        assertEquals(LicenseSpec.Held.NONE, LicenseSpec.Held.decode("엉망"));
        assertEquals(0, LicenseSpec.Held.decode(null).rung());
    }

    @Test
    void theRoadTestLendsACarOfTheRungItselfAndCostsMoreUpTheLadder() throws Exception {
        LicenseSpec s = spec();
        assertNull(s.rung(1).test(), "the 새싹 면허 has no road test");
        StringBuilder core = new StringBuilder();
        try (var files = Files.list(CORE.resolve("items"))) {
            for (Path f : files.toList()) core.append(Files.readString(f));
        }
        String eco = Files.readString(ECO.resolve("items/factory.yml"));
        long fee = 0;
        for (int r = 2; r <= s.size(); r++) {
            LicenseSpec.Test t = s.rung(r).test();
            assertNotNull(t, s.rung(r).name());
            String id = t.vehicle().substring(t.vehicle().indexOf(':') + 1);
            String body = t.vehicle().startsWith("stsv:") ? core.toString() : eco;
            int at = body.indexOf("\n" + id + ":\n");
            assertTrue(at >= 0, t.vehicle() + " is a vehicle item");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("generation: (\\d+)").matcher(body.substring(at));
            assertTrue(m.find(), t.vehicle());
            assertEquals(r, s.needed("stsv:x", Integer.parseInt(m.group(1))), t.vehicle() + " is driven with this rung");
            assertTrue(t.fee() > fee, "fees climb");
            fee = t.fee();
        }
    }

    @Test
    void theCourseRoundTripsAndCountsAGateOnlyNearIt() {
        LicenseCourse c = new LicenseCourse("world", 10.5, 64, -3.5, 90f, List.of()).withGate(20, 64, 0).withGate(40.25, 65, 10);
        assertTrue(c.ready());
        LicenseCourse back = LicenseCourse.decode(c.encode());
        assertNotNull(back);
        assertEquals(c.encode(), back.encode());
        assertEquals(2, back.gates().size());
        assertTrue(back.passes(0, 22, 64, 2));
        assertFalse(back.passes(0, 26, 64, 0), "too far to the side");
        assertFalse(back.passes(0, 20, 72, 0), "too high above");
        assertFalse(back.passes(2, 20, 64, 0), "no third gate");
        assertNull(LicenseCourse.decode("world;1;2"));
        assertFalse(new LicenseCourse("world", 0, 0, 0, 0, List.of()).withGate(1, 1, 1).ready(), "one gate is not a course");
    }
}
