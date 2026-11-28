package dev.stsv.core.minigame.parkour;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The courses built by code: every move of every route can be made (the jump checker), and the preview data. */
class ParkourCoursesTest {

    static void report(Course c, List<JumpCheck.Result> rs) {
        System.out.println("== " + c.id() + " " + c.name() + ": blocks " + c.blocks().size() + ", checkpoints " + c.checkpoints().size()
                + ", moves " + rs.size() + ", par " + Math.round(JumpCheck.par(rs)) + " s");
        for (JumpCheck.Result r : rs) System.out.println("   " + r);
    }

    static void checkAll(Course c) throws Exception {
        List<JumpCheck.Result> rs = JumpCheck.check(c);
        report(c, rs);
        CourseJson.write(c, rs, c.id());
        for (JumpCheck.Result r : rs) assertTrue(r.ok(), c.id() + " " + r);
    }

    @Test
    void hanok() throws Exception {
        checkAll(CourseHanok.build());
    }

    @Test
    void scaffold() throws Exception {
        checkAll(CourseScaffold.build());
    }
}
