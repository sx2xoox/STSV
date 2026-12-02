package dev.stsv.core.minigame.bowling;

import dev.stsv.core.minigame.ability.ArenaPlan;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The hall: its own plot, every lane's blocks where the game's numbers say, nobody able to walk onto a lane. */
class AlleyLayoutTest {

    private static Map<String, String> index(AlleyLayout a) {
        Map<String, String> m = new HashMap<>();
        for (AlleyLayout.Block b : a.blocks()) assertEquals(null, m.put(b.x() + "," + b.y() + "," + b.z(), b.data()), "one block a place: " + b);
        return m;
    }

    @Test
    void theHallIsClearOfTheOtherGames() {
        AlleyLayout.Area mine = new AlleyLayout(AlleyLayout.MAX_LANES).area();
        List<AlleyLayout.Area> others = new ArrayList<>();
        // 장기알까기: from x -8188 every 48 blocks along x (up to 8 tables), z -8189
        others.add(new AlleyLayout.Area(-8188 - 40, -8188 + 8 * 48 + 40, -8189 - 40, -8189 + 40));
        // 서킷: a track a slot, centred on x = slot * 1024, z = 0 (16 slots, half a slot either way)
        for (int slot = 0; slot < 16; slot++) others.add(new AlleyLayout.Area(slot * 1024 - 512, slot * 1024 + 512, -700, 700));
        // the old 점프맵 plots near z 8192
        others.add(new AlleyLayout.Area(-16384, 16384, 8192 - 1024, 8192 + 1024));
        // 능력자 대전: the arena and its practice yards
        for (ArenaPlan.Area p : ArenaPlan.plots()) others.add(new AlleyLayout.Area(p.minX(), p.maxX(), p.minZ(), p.maxZ()));
        for (AlleyLayout.Area o : others) assertFalse(mine.overlaps(o), mine + " overlaps " + o);
        assertTrue(new AlleyLayout.Area(0, 10, 0, 10).overlaps(new AlleyLayout.Area(10, 20, 5, 6)), "the overlap test itself");
        // well clear, not just by a block
        for (AlleyLayout.Area o : others) {
            AlleyLayout.Area wide = new AlleyLayout.Area(o.minX() - 200, o.maxX() + 200, o.minZ() - 200, o.maxZ() + 200);
            assertFalse(mine.overlaps(wide), mine + " is near " + o);
        }
        assertEquals(-8160, AlleyLayout.ORIGIN_X);
        assertEquals(-4096, AlleyLayout.ORIGIN_Z);
    }

    @Test
    void everyLaneIsFiveWideTwentyFourLongWithGuttersAndAPit() {
        Pattern ok = Pattern.compile("minecraft:[a-z_]+(\\[[a-z_]+=[a-z0-9_]+(,[a-z_]+=[a-z0-9_]+)*])?");
        for (int lanes : new int[]{1, 4, AlleyLayout.MAX_LANES}) {
            AlleyLayout a = new AlleyLayout(lanes);
            Map<String, String> m = index(a);
            for (String data : new HashSet<>(m.values())) assertTrue(ok.matcher(data).matches(), data);
            for (int lane = 0; lane < lanes; lane++) {
                int ox = lane * AlleyLayout.PITCH;
                for (int bz = 0; bz < AlleyLayout.LANE; bz++) {
                    for (int bx = ox; bx < ox + 5; bx++) {
                        String floor = m.get(bx + ",0," + bz);
                        assertTrue(AlleyLayout.LANE_WOOD.equals(floor) || AlleyLayout.DECK_WOOD.equals(floor), "lane floor at " + bx + "," + bz + ": " + floor);
                        // nothing stands on the lane itself (but the foul line's barriers)
                        if (bz > 0) for (int y = 1; y <= 2; y++) assertEquals(null, m.get(bx + "," + y + "," + bz));
                    }
                    assertEquals(AlleyLayout.GUTTER, m.get((ox - 1) + ",0," + bz));
                    assertEquals(AlleyLayout.GUTTER, m.get((ox + 5) + ",0," + bz));
                }
                // the pins stand on the deck's own wood
                for (int i = 0; i < Lane.PINS; i++) {
                    int[] at = AlleyLayout.blockOf(lane, Lane.pinX(i), Lane.pinZ(i));
                    assertEquals(AlleyLayout.DECK_WOOD, m.get(at[0] + ",0," + at[1]), "pin " + (i + 1));
                }
                // the approach: six long, five wide, the same height as the lane
                for (int bz = -AlleyLayout.APPROACH; bz < 0; bz++)
                    for (int bx = ox; bx < ox + 5; bx++) assertEquals(AlleyLayout.APPROACH_WOOD, m.get(bx + ",0," + bz));
                // the pit behind the deck: open, a floor a block down, the dark wall over it
                for (int bz = AlleyLayout.LANE; bz < AlleyLayout.LANE + AlleyLayout.PIT; bz++) {
                    assertEquals(null, m.get((ox + 2) + ",0," + bz));
                    assertEquals(AlleyLayout.PIT_FLOOR, m.get((ox + 2) + ",-1," + bz));
                    assertEquals(null, m.get((ox + 2) + ",1," + bz));
                    assertEquals(AlleyLayout.MASK, m.get((ox + 2) + "," + AlleyLayout.MASK_FROM + "," + bz));
                }
                // the ball return's place is closed off
                int[] rack = AlleyLayout.blockOf(lane, AlleyLayout.rack()[0], AlleyLayout.rack()[1]);
                assertEquals(AlleyLayout.BARRIER, m.get(rack[0] + ",1," + rack[1]));
            }
            assertTrue(m.containsValue(AlleyLayout.LIGHT) && m.containsValue(AlleyLayout.LANTERN) && m.containsValue(AlleyLayout.BENCH));
        }
    }

    @Test
    void nobodyWalksOntoALaneOrOutOfTheHall() {
        AlleyLayout a = new AlleyLayout(4);
        Map<String, String> m = index(a);
        // the foul line: something solid in every place from side wall to side wall, floor to ceiling
        for (int bx = a.minBx(); bx <= a.maxBx(); bx++)
            for (int y = 1; y <= AlleyLayout.HEIGHT; y++) assertNotNull(m.get(bx + "," + y + ",0"), "open at the foul line: " + bx + "," + y);
        // walls all round, a floor under and a ceiling over everything
        for (int bx = a.minBx(); bx <= a.maxBx(); bx++) {
            for (int bz = a.minBz(); bz <= a.maxBz(); bz++) {
                assertNotNull(m.get(bx + ",-1," + bz));
                assertNotNull(m.get(bx + "," + (AlleyLayout.HEIGHT + 1) + "," + bz));
                boolean edge = bx == a.minBx() || bx == a.maxBx() || bz == a.minBz() || bz == a.maxBz();
                if (edge) for (int y = 0; y <= AlleyLayout.HEIGHT; y++) assertNotNull(m.get(bx + "," + y + "," + bz), "a hole in the wall");
            }
        }
        // where bowlers start and step up is open (two blocks of air over a floor) and inside their own lane's ground
        List<double[]> spots = new ArrayList<>();
        for (int k = 0; k < LaneGame.MAX_SEATS; k++) spots.add(AlleyLayout.start(k));
        spots.add(AlleyLayout.mark());
        for (int lane = 0; lane < 4; lane++) {
            for (double[] s : spots) {
                assertTrue(AlleyLayout.walkable(s[0], s[1]));
                int[] at = AlleyLayout.blockOf(lane, s[0], s[1]);
                assertNotNull(m.get(at[0] + ",0," + at[1]));
                for (int y = 1; y <= 2; y++) {
                    String data = m.get(at[0] + "," + y + "," + at[1]);
                    assertTrue(data == null || data.endsWith("_carpet"), "something stands at " + at[0] + "," + y + "," + at[1] + ": " + data);
                }
            }
        }
        assertFalse(AlleyLayout.walkable(2.5, 0.2), "the lane is not for walking");
        assertFalse(AlleyLayout.walkable(-1.5, -3), "nor the ball return");
        assertFalse(AlleyLayout.walkable(2.5, -9.9), "nor the back wall");
        assertTrue(AlleyLayout.walkable(2.5, -8), "the seats are");
        Set<Integer> xs = new HashSet<>();
        for (int k = 0; k < LaneGame.MAX_SEATS; k++) assertTrue(xs.add((int) Math.floor(AlleyLayout.start(k)[0])), "a mat each");
    }

    @Test
    void theWorldAndTheLaneAgree() {
        AlleyLayout a = new AlleyLayout(4);
        // lane x runs east, lane z north; a lane every PITCH blocks
        assertEquals(AlleyLayout.ORIGIN_X + 9 + 2.5, a.worldX(1, 2.5), 1e-9);
        assertEquals(AlleyLayout.ORIGIN_Z - 20.6, a.worldZ(20.6), 1e-9);
        assertEquals(2.5, a.laneX(1, a.worldX(1, 2.5)), 1e-9);
        assertEquals(-3.25, a.laneZ(a.worldZ(-3.25)), 1e-9);
        // the block a lane point lies in holds that point in the world
        int[] at = AlleyLayout.blockOf(2, 3.7, 12.2);
        double wx = a.worldX(2, 3.7), wz = a.worldZ(12.2);
        assertEquals(a.blockX(at[0]), (int) Math.floor(wx));
        assertEquals(a.blockZ(at[1]), (int) Math.floor(wz));
        // looking north is straight down the lane; turning right (yaw up) aims right
        assertEquals(0, AlleyLayout.aim(180f), 1e-9);
        assertEquals(Math.toRadians(10), AlleyLayout.aim(190f), 1e-6);
        assertEquals(Math.toRadians(-10), AlleyLayout.aim(-190f), 1e-6);
        assertEquals(Math.toRadians(-170), AlleyLayout.aim(10f), 1e-6);
        assertEquals(185f, AlleyLayout.yaw(Math.toRadians(5)), 1e-4);
        // the chunks of a lane's strip are among the hall's
        Set<String> all = new HashSet<>();
        for (int[] c : a.chunks()) all.add(c[0] + "," + c[1]);
        for (int lane = 0; lane < 4; lane++) for (int[] c : a.chunks(lane)) assertTrue(all.contains(c[0] + "," + c[1]));
        // the score sheet's columns sit over the lane, inside the lane's own strip of the hall
        assertEquals(Lane.WIDTH / 2, (ScoreBoard.columnX(-1) - ScoreBoard.NAME_W / 2 + ScoreBoard.columnX(9) + ScoreBoard.LAST_W / 2) / 2, 1e-9);
        assertTrue(ScoreBoard.columnX(-1) - ScoreBoard.NAME_W / 2 >= -2.0 - 1e-9 && ScoreBoard.columnX(9) + ScoreBoard.LAST_W / 2 <= 7.0 + 1e-9);
        assertEquals("abcdefg…", ScoreBoard.fit("abcdefghijklmnop", 48));
        assertEquals("가나다", ScoreBoard.fit("가나다", 48));
    }

    @Test
    void theGaugeGoesUpAndDown() {
        assertEquals(0.05, LaneGame.gauge(0), 1e-9);
        assertEquals(1.0, LaneGame.gauge(LaneGame.GAUGE_PERIOD / 2), 1e-9);
        assertEquals(0.05, LaneGame.gauge(LaneGame.GAUGE_PERIOD), 1e-9);
        assertTrue(LaneGame.gauge(5) > LaneGame.gauge(3) && LaneGame.gauge(30) < LaneGame.gauge(25));
    }
}
