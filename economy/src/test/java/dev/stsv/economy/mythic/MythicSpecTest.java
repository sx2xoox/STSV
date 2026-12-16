package dev.stsv.economy.mythic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import org.bukkit.configuration.file.YamlConfiguration;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * 신화 강화 (mythic.yml): the numbers the owner of the server agreed to (2026-12-16): chances 90% → 5% (3.202.0: +1~2 points
 * from +15), tries 7,000 → 90,000 G in steps of 500 on a gentle curve (each step dearer than the last by 500 → 5,500 G,
 * never by less than the step before), drops from +10 (50% / 75% / 100%), the 기운 doubling the 11th try, and what +25 costs on
 * average (about 829만 G when every try from +15 is guarded; the owner's rule: the total stays there).
 */
class MythicSpecTest {

    static MythicSpec spec() {
        Path file = Path.of(System.getProperty("stsv.content")).resolve("economy/mythic.yml");
        List<String> problems = new ArrayList<>();
        MythicSpec s = MythicSpec.parse(YamlConfiguration.loadConfiguration(file.toFile()), problems);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
        return s;
    }

    @Test
    void theRealFileParses() {
        MythicSpec s = spec();
        assertEquals(25, s.max());
        assertEquals(90, s.chance(0));
        assertEquals(5, s.chance(24));
        assertEquals(7000, s.cost(0));
        assertEquals(90_000, s.cost(24));
        for (int k = 0; k < 25; k++) {
            assertEquals(0, s.cost(k) % 500, "+" + k + " costs " + s.cost(k));
            if (k > 0) assertTrue(s.chance(k) < s.chance(k - 1) && s.cost(k) > s.cost(k - 1), "+" + k);
            // the curve: what a step adds never shrinks
            if (k > 1) assertTrue(s.cost(k) - s.cost(k - 1) >= s.cost(k - 1) - s.cost(k - 2), "+" + k + " rises less than +" + (k - 1));
        }
        assertEquals(0, s.dropChance(9));
        assertEquals(50, s.dropChance(10));
        assertEquals(75, s.dropChance(15));
        assertEquals(100, s.dropChance(20));
        assertEquals(100, s.dropChance(24));
        assertEquals(20, s.strikeTicks(0));
        assertEquals(30, s.strikeTicks(15));
        assertEquals(40, s.strikeTicks(24));
        assertEquals(0, s.look(4).model());
        assertEquals(1, s.look(5).model());
        assertEquals(4, s.look(24).model());
        assertEquals(5, s.look(25).model());
        assertTrue(s.milestone(10) && s.milestone(15) && s.milestone(20) && !s.milestone(11));
        assertEquals(20, s.broadcastFrom());
    }

    @Test
    void theGaugeFillsInTenTriesAndDoublesTheEleventh() {
        MythicSpec s = spec();
        // a "random" that always fails (and never drops: below +10)
        int gauge = 0;
        for (int i = 0; i < 10; i++) {
            MythicSpec.Outcome o = s.roll(9, gauge, false, () -> 0.999);
            assertEquals(MythicSpec.Result.FAIL, o.result());
            assertTrue(!o.boosted());
            gauge = o.gauge();
        }
        assertEquals(100, gauge);
        MythicSpec.Outcome o = s.roll(9, gauge, false, () -> 0.999);
        assertTrue(o.boosted());
        assertEquals(90, o.chance(), 1e-9);   // 45% x 2
        assertEquals(0, o.gauge());
        assertEquals(100, s.boosted(0), 1e-9);   // at most 100
    }

    @Test
    void aGuardStopsTheDropButNotTheTry() {
        MythicSpec s = spec();
        // fail (0.999 >= chance) then drop (0.0 < 100)
        double[] seq = {0.999, 0.0};
        int[] i = {0};
        MythicSpec.Outcome dropped = s.roll(20, 0, false, () -> seq[i[0]++ % 2]);
        assertEquals(MythicSpec.Result.DROP, dropped.result());
        assertEquals(19, dropped.level());
        i[0] = 0;
        MythicSpec.Outcome guarded = s.roll(20, 0, true, () -> seq[i[0]++ % 2]);
        assertEquals(MythicSpec.Result.GUARDED, guarded.result());
        assertEquals(20, guarded.level());
        assertEquals(10, guarded.gauge());
        MythicSpec.Outcome won = s.roll(20, 0, true, () -> 0.0);
        assertEquals(MythicSpec.Result.SUCCESS, won.result());
        assertEquals(21, won.level());
    }

    /** Average gold to +25 guarding from +15 (a 결계 is used on every try from +15): about 829만 (800만 ~ 860만), about 87 결계석. */
    @Test
    void plusTwentyFiveCostsAboutWhatWasAgreed() {
        MythicSpec s = spec();
        SplittableRandom r = new SplittableRandom(7);
        int runs = 3000;
        double gold = 0, wards = 0;
        for (int n = 0; n < runs; n++) {
            int level = 0, gauge = 0;
            while (level < 25) {
                gold += s.cost(level);
                boolean guard = level >= 15;
                if (guard) wards++;
                MythicSpec.Outcome o = s.roll(level, gauge, guard, r::nextDouble);
                level = o.level();
                gauge = o.gauge();
            }
        }
        double avg = gold / runs;
        assertTrue(avg > 800_0000 && avg < 860_0000, "average " + Math.round(avg));
        assertTrue(wards / runs > 78 && wards / runs < 97, "wards " + wards / runs);
    }

    /** The hammer's face lands on the stone's top at the blow, the handle flat behind it (any bench facing). */
    @Test
    void theHammerLandsOnTheStone() {
        for (Vector3f back : List.of(new Vector3f(0, 0, 1), new Vector3f(1, 0, 0), new Vector3f(0, 0, -1), new Vector3f(-1, 0, 0))) {
            Swing.Pose blow = Swing.pose(Swing.dir(back, -90), back);
            Vector3f head = Swing.head(blow);
            // from the pivot the head is reach() in front (against back), level with it
            assertEquals(0, head.y, 1e-4, "head y " + back);
            assertEquals(-Swing.reach(), head.dot(back), 1e-4, "head reach " + back);
            // its long side stands upright: one end straight below the head's centre by half its length
            Vector3f a = Swing.face(blow, true), b = Swing.face(blow, false);
            float low = Math.min(a.y, b.y);
            assertEquals(-Swing.headHalf(), low, 1e-4, "face " + back);
            assertEquals(head.x, a.x, 1e-4);
            assertEquals(head.z, a.z, 1e-4);
            // upright before the swing: the grip stays at the pivot
            Swing.Pose up = Swing.pose(Swing.dir(back, 0), back);
            assertEquals(Swing.reach(), Swing.head(up).y, 1e-4);
        }
    }
}
