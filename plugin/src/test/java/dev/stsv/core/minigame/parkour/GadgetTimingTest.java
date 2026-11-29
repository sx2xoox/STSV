package dev.stsv.core.minigame.parkour;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The courses' timings leave room: a gate is still open when a good run gets there from its trigger (and not open
 * long before), a timed section can be run in well under its time, every course has its gadgets where it says.
 */
class GadgetTimingTest {

    /** Ticks a good run takes over route moves from..to (exclusive), from the jump checker's fastest tries. */
    static double ticks(List<JumpCheck.Result> rs, int from, int to) {
        double t = 0;
        for (int i = from; i < to; i++) t += rs.get(i).airTicks() + rs.get(i).walk() / 0.27;
        return t;
    }

    static int index(Course c, String toName) {
        for (int i = 0; i < c.route().size(); i++) if (c.route().get(i).to().name().contains(toName)) return i;
        throw new AssertionError(c.id() + ": no move to " + toName);
    }

    @Test
    void theShutterIsOpenWhenYouGetBackFromTheLever() {
        Course c = CourseScaffold.build();
        List<JumpCheck.Result> rs = JumpCheck.check(c);
        Gadget.Gate g = (Gadget.Gate) c.gadget("shutter");
        int lever = index(c, "레버 발판"), inside = index(c, "코어 안");
        double t = ticks(rs, lever + 1, inside + 1);
        assertTrue(t >= g.delayTicks(), "a good run is not there before it opens: " + t);
        assertTrue(t * 2 <= g.delayTicks() + g.openTicks(), "even at half the pace it is still open: " + t);
    }

    @Test
    void theGatePieceLeavesTime() {
        Course c = SegmentsTest.alone(Segments.byId("gate"), 0);
        List<JumpCheck.Result> rs = JumpCheck.check(c);
        Gadget.Gate g = null;
        for (Gadget x : c.gadgets()) if (x instanceof Gadget.Gate gg) g = gg;
        double t = ticks(rs, 1, rs.size());
        assertTrue(t >= g.delayTicks() * 0.8, "not long before it opens: " + t);
        assertTrue(t * 1.8 <= g.delayTicks() + g.openTicks(), "at a slower pace still open: " + t);
    }

    @Test
    void theTimedSectionCanBeRunInHalfItsTime() {
        Course c = CourseSky.build();
        List<JumpCheck.Result> rs = JumpCheck.check(c);
        Gadget.Timed timed = null;
        for (Gadget x : c.gadgets()) if (x instanceof Gadget.Timed t) timed = t;
        // the moves from the timed checkpoint's stand to the next checkpoint's
        Spot from = c.checkpoints().get(timed.from()).spot(), to = c.checkpoints().get(timed.from() + 1).spot();
        int a = -1, b = -1;
        for (int i = 0; i < c.route().size(); i++) {
            for (Cell k : c.route().get(i).from().cells()) if (k.x() == (int) Math.floor(from.x()) && k.z() == (int) Math.floor(from.z()) && a < 0) a = i;
            for (Cell k : c.route().get(i).to().cells()) if (k.x() == (int) Math.floor(to.x()) && k.z() == (int) Math.floor(to.z())) b = i;
        }
        assertTrue(a >= 0 && b > a, "found the section: " + a + ".." + b);
        double t = ticks(rs, a, b + 1);
        assertTrue(t * 2 <= timed.seconds() * 20, "a good run takes less than half the time: " + t / 20 + " s of " + timed.seconds());
    }

    @Test
    void theCoursesUseEveryKindOfGadget() {
        java.util.Set<String> kinds = new java.util.HashSet<>();
        for (Course c : List.of(CourseHanok.build(), CourseScaffold.build(), CourseSky.build()))
            for (Gadget g : c.gadgets()) kinds.add(g.getClass().getSimpleName());
        assertTrue(kinds.containsAll(List.of("Vanish", "Mover", "Launch", "Portal", "Gate", "LowGravity", "Timed")), kinds.toString());
        for (Course c : List.of(CourseHanok.build(), CourseScaffold.build(), CourseSky.build())) {
            int least = switch (c.id()) {
                case "hanok" -> 20;
                case "scaffold" -> 25;
                default -> 30;
            };
            assertTrue(c.checkpoints().size() >= least && c.checkpoints().size() <= 60, c.id() + " checkpoints " + c.checkpoints().size());
            // every gadget block is a light block in the world: the game draws it per runner
            for (Gadget g : c.gadgets()) for (Cell k : g.cells()) assertTrue(c.blocks().get(k.x(), k.y(), k.z()).startsWith("minecraft:light"), c.id() + " " + g.id());
        }
    }
}
