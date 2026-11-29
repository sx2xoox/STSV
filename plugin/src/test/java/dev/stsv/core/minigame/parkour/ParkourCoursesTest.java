package dev.stsv.core.minigame.parkour;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The courses built by code: every move of every route can be made (the jump checker), and the preview data. */
class ParkourCoursesTest {

    static void report(Course c, List<JumpCheck.Result> rs) {
        System.out.println("== " + c.id() + " " + c.name() + ": blocks " + c.blocks().size() + ", checkpoints " + c.checkpoints().size()
                + ", moves " + rs.size() + ", par " + Math.round(JumpCheck.par(rs)) + " s, longest stretch " + Math.round(longest(c, rs)) + " s");
        for (JumpCheck.Result r : rs) System.out.println("   " + r);
    }

    /** The longest perfect-run time between two checkpoints (what a fall can cost at most, give or take). */
    static double longest(Course c, List<JumpCheck.Result> rs) {
        double best = 0, run = 0;
        int cp = -1;
        for (JumpCheck.Result r : rs) {
            run += JumpCheck.par(List.of(r));
            if (cp + 1 < c.checkpoints().size()) {
                Spot next = c.checkpoints().get(cp + 1).spot();
                for (Cell x : r.step().to().cells())
                    if (x.x() == (int) Math.floor(next.x()) && x.z() == (int) Math.floor(next.z()) && Math.abs(x.y() + 1 - next.y()) <= 1) {
                        cp++;
                        best = Math.max(best, run);
                        run = 0;
                        break;
                    }
            }
        }
        return Math.max(best, run);
    }

    static void checkAll(Course c) throws Exception {
        List<JumpCheck.Result> rs = JumpCheck.check(c);
        report(c, rs);
        CourseJson.write(c, rs, c.daily() ? "daily" : c.id());
        for (JumpCheck.Result r : rs) assertTrue(r.ok(), c.id() + " " + r);
    }

    /** Blocks without an item of their own (the item list does not have them). */
    static final java.util.Set<String> BLOCK_ONLY = java.util.Set.of("water", "lava", "air", "wall_torch", "redstone_wire", "fire", "bubble_column");

    @Test
    void everyBlockOfEveryCourseExists() throws Exception {
        java.util.Set<String> items = new java.util.HashSet<>();
        try (var in = getClass().getResourceAsStream("/vanilla-items-26.3.txt")) {
            items.addAll(List.of(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")));
        }
        List<Course> all = new java.util.ArrayList<>(List.of(CourseHanok.build(), CourseScaffold.build(), CourseSky.build()));
        for (int k = 0; k < 10; k++) all.add(DailyCourse.build(java.time.LocalDate.of(2026, 11, 28).plusDays(k)));
        java.util.Set<String> unknown = new java.util.TreeSet<>();
        for (Course c : all) {
            c.blocks().forEach((x, y, z, d) -> {
                String n = BlockShape.name(d);
                if (!items.contains(n) && !BLOCK_ONLY.contains(n)) unknown.add(c.id() + ": " + n);
            });
            for (Gadget g : c.gadgets()) {
                String b = switch (g) {
                    case Gadget.Vanish v -> v.block();
                    case Gadget.Mover m -> m.block();
                    case Gadget.Gate t -> t.block();
                    default -> null;
                };
                if (b != null && !items.contains(BlockShape.name(b))) unknown.add(c.id() + ": " + b);
            }
        }
        assertTrue(unknown.isEmpty(), unknown.toString());
    }

    /** Courses that count a long drop as a fall: no stand of the route lies that far below the checkpoint before it. */
    @Test
    void noStandIsBelowTheFallLine() {
        List<Course> all = new java.util.ArrayList<>(List.of(CourseHanok.build(), CourseScaffold.build(), CourseSky.build()));
        for (int k = 0; k < 7; k++) all.add(DailyCourse.build(java.time.LocalDate.of(2026, 11, 28).plusDays(k)));
        for (Course c : all) {
            if (c.fallDrop() <= 0) continue;
            int cp = -1;
            for (Course.Step s : c.route()) {
                if (cp + 1 < c.checkpoints().size()) {
                    Spot next = c.checkpoints().get(cp + 1).spot();
                    for (Cell x : s.to().cells())
                        if (x.x() == (int) Math.floor(next.x()) && x.z() == (int) Math.floor(next.z()) && Math.abs(x.y() + 1 - next.y()) <= 1) {
                            cp++;
                            break;
                        }
                }
                double line = c.respawn(cp).y() - c.fallDrop();
                for (Cell x : s.to().cells()) assertTrue(x.y() + 1 > line, c.id() + " " + s.to().name() + " is below the fall line of checkpoint " + cp);
            }
        }
    }

    /** The courses' plots keep apart, and away from the boards and tracks near z = 0 and z = -8189. */
    @Test
    void plotsKeepApart() {
        List<Course> all = new java.util.ArrayList<>(List.of(CourseHanok.build(), CourseScaffold.build(), CourseSky.build()));
        for (int k = 0; k < 7; k++) all.add(DailyCourse.build(java.time.LocalDate.of(2026, 11, 28).plusDays(k)));
        List<Construction.Area> areas = new java.util.ArrayList<>();
        for (Course c : all) {
            Construction.Area a = Construction.areaOf(c.blocks(), c.ox(), c.oz());
            System.out.println("== plot " + c.id() + ": x " + a.minX() + ".." + a.maxX() + ", y " + a.minY() + ".." + a.maxY() + ", z " + a.minZ() + ".." + a.maxZ());
            assertTrue(a.minZ() > 2000, c.id() + " too near the boards and tracks");
            assertTrue(a.minY() >= -64 && a.maxY() < 320, c.id() + " out of the world's height");
            if (!c.daily()) {
                for (Construction.Area o : areas)
                    assertTrue(a.maxX() < o.minX() || o.maxX() < a.minX() || a.maxZ() < o.minZ() || o.maxZ() < a.minZ(), c.id() + " overlaps another course");
                areas.add(a);
            } else for (Construction.Area o : areas.subList(0, 3))
                assertTrue(a.maxX() < o.minX() || o.maxX() < a.minX() || a.maxZ() < o.minZ() || o.maxZ() < a.minZ(), c.id() + " overlaps a fixed course");
        }
    }

    @Test
    void hanok() throws Exception {
        checkAll(CourseHanok.build());
    }

    @Test
    void scaffold() throws Exception {
        checkAll(CourseScaffold.build());
    }

    @Test
    void sky() throws Exception {
        checkAll(CourseSky.build());
    }

    @Test
    void daily() throws Exception {
        checkAll(DailyCourse.build(java.time.LocalDate.of(2026, 11, 28)));
    }
}
