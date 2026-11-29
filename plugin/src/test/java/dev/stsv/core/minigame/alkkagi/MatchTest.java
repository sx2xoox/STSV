package dev.stsv.core.minigame.alkkagi;

import dev.stsv.core.data.DatabaseModule;
import dev.stsv.core.data.Db;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The opening, turns, the win rules, the bot, the board's build and the records. */
class MatchTest {

    private static int find(Match m, Piece.Side s, Piece.Kind k) {
        for (int i = 0; i < m.size(); i++) if (m.side(i) == s && m.kind(i) == k) return i;
        return -1;
    }

    // ------------------------------------------------------------------------------------------
    // The opening
    // ------------------------------------------------------------------------------------------

    @Test
    void theRealJanggiOpening() {
        List<Piece.Start> l = Piece.layout();
        assertEquals(32, l.size());
        for (Piece.Side s : Piece.Side.values()) {
            List<Piece.Start> mine = l.stream().filter(p -> p.side() == s).toList();
            assertEquals(16, mine.size());
            int back = s == Piece.Side.CHO ? 0 : 9, k = s == Piece.Side.CHO ? 1 : 8, po = s == Piece.Side.CHO ? 2 : 7, jol = s == Piece.Side.CHO ? 3 : 6;
            Piece.Kind[] row = {Piece.Kind.CHA, Piece.Kind.MA, Piece.Kind.SANG, Piece.Kind.SA, null, Piece.Kind.SA, Piece.Kind.SANG, Piece.Kind.MA, Piece.Kind.CHA};
            for (int f = 0; f < 9; f++) {
                int ff = f;
                var at = mine.stream().filter(p -> p.file() == ff && p.rank() == back).findFirst();
                if (row[f] == null) assertTrue(at.isEmpty());
                else assertEquals(row[f], at.orElseThrow().kind());
            }
            assertTrue(mine.contains(new Piece.Start(s, Piece.Kind.KING, 4, k)));
            assertTrue(mine.contains(new Piece.Start(s, Piece.Kind.PO, 1, po)));
            assertTrue(mine.contains(new Piece.Start(s, Piece.Kind.PO, 7, po)));
            assertEquals(5, mine.stream().filter(p -> p.kind() == Piece.Kind.JOL && p.rank() == jol && p.file() % 2 == 0).count());
        }
        // no two pieces overlap at the start
        Match m = new Match(80);
        for (int a = 0; a < m.size(); a++) for (int b = a + 1; b < m.size(); b++) {
            var pa = m.physics().body(a);
            var pb = m.physics().body(b);
            assertTrue(Math.hypot(pa.x - pb.x, pa.z - pb.z) > pa.r + pb.r, a + "/" + b);
        }
    }

    @Test
    void sizesAndWeights() {
        assertEquals(1.0, Piece.Kind.KING.diameter);
        assertEquals(0.82, Piece.Kind.MA.diameter);
        assertEquals(0.66, Piece.Kind.JOL.diameter);
        for (Piece.Kind k : Piece.Kind.values()) if (k != Piece.Kind.KING) assertTrue(Piece.Kind.KING.mass > k.mass);
        assertTrue(Piece.Kind.CHA.mass > Piece.Kind.SA.mass);
        assertEquals("janggi_cho_king", Piece.model(Piece.Side.CHO, Piece.Kind.KING));
        assertEquals("janggi_han_jol", Piece.model(Piece.Side.HAN, Piece.Kind.JOL));
        assertEquals("병", Piece.Kind.JOL.label(Piece.Side.HAN));
        assertEquals("졸", Piece.Kind.JOL.label(Piece.Side.CHO));
    }

    // ------------------------------------------------------------------------------------------
    // Turns
    // ------------------------------------------------------------------------------------------

    @Test
    void onlyYourOwnPieceOnYourTurnWhenAllIsStill() {
        Match m = new Match(80);
        int cho = find(m, Piece.Side.CHO, Piece.Kind.CHA), han = find(m, Piece.Side.HAN, Piece.Kind.CHA);
        assertEquals(Piece.Side.CHO, m.turn());
        assertFalse(m.shoot(Piece.Side.HAN, han, 0, 1), "not 한's turn");
        assertFalse(m.shoot(Piece.Side.CHO, han, 0, 1), "not 초's piece");
        assertTrue(m.shoot(Piece.Side.CHO, cho, Math.PI / 2, 0.3));
        assertFalse(m.shoot(Piece.Side.CHO, cho, Math.PI / 2, 0.3), "still moving");
        m.physics().run();
        assertEquals(Match.Result.NONE, m.judge(Piece.Side.CHO));
        assertEquals(Match.Result.NONE, m.next());
        assertEquals(Piece.Side.HAN, m.turn());
        assertEquals(2, m.turnNo());
        assertTrue(m.shoot(Piece.Side.HAN, han, -Math.PI / 2, 0.3));
    }

    @Test
    void aFallenPieceCannotBeFlicked() {
        Match m = new Match(80);
        int cho = find(m, Piece.Side.CHO, Piece.Kind.CHA);
        m.physics().body(cho).on = false;
        assertFalse(m.canShoot(Piece.Side.CHO, cho));
        assertEquals(15, m.left(Piece.Side.CHO));
    }

    @Test
    void timeoutsSkipThenForfeit() {
        Match m = new Match(80);
        assertEquals(Match.Result.NONE, m.timeout());
        assertEquals(Piece.Side.HAN, m.turn());
        assertEquals(1, m.skipped(Piece.Side.CHO));
        int han = find(m, Piece.Side.HAN, Piece.Kind.JOL);
        assertTrue(m.shoot(Piece.Side.HAN, han, -Math.PI / 2, 0.1));
        m.physics().run();
        m.next();
        assertEquals(Match.Result.NONE, m.timeout());
        m.timeout();       // 한 skips once
        assertEquals(Match.Result.HAN_WINS, m.timeout(), "초's third skip in a row");
    }

    @Test
    void aShotResetsTheSkips() {
        Match m = new Match(80);
        m.timeout();
        m.timeout();
        m.timeout();
        m.timeout();
        assertEquals(2, m.skipped(Piece.Side.CHO));
        int cho = find(m, Piece.Side.CHO, Piece.Kind.JOL);
        m.shoot(Piece.Side.CHO, cho, Math.PI / 2, 0.1);
        assertEquals(0, m.skipped(Piece.Side.CHO));
    }

    @Test
    void theTurnLimitCountsPieces() {
        Match m = new Match(4);
        m.next();
        m.next();
        m.next();
        assertEquals(Match.Result.DRAW, m.next());
        Match n = new Match(2);
        n.physics().body(find(n, Piece.Side.HAN, Piece.Kind.JOL)).on = false;
        assertEquals(Match.Result.NONE, n.next());
        assertEquals(Match.Result.CHO_WINS, n.next());
    }

    // ------------------------------------------------------------------------------------------
    // Winning
    // ------------------------------------------------------------------------------------------

    @Test
    void theKingRules() {
        assertEquals(Match.Result.NONE, Match.judge(Piece.Side.CHO, false, false));
        assertEquals(Match.Result.CHO_WINS, Match.judge(Piece.Side.CHO, false, true), "their last off: a win");
        assertEquals(Match.Result.HAN_WINS, Match.judge(Piece.Side.CHO, true, false), "my own last off: a loss");
        assertEquals(Match.Result.HAN_WINS, Match.judge(Piece.Side.CHO, true, true), "both at once: the shooter loses");
        assertEquals(Match.Result.CHO_WINS, Match.judge(Piece.Side.HAN, true, true));
        assertEquals(Piece.Side.CHO, Match.winner(Match.Result.CHO_WINS));
        assertNull(Match.winner(Match.Result.DRAW));
    }

    @Test
    void theKingOffDoesNotEndIt() {
        // 초's 차 right behind 한's 궁 at the edge, flicked hard into it
        List<Piece.Start> l = List.of(new Piece.Start(Piece.Side.CHO, Piece.Kind.KING, 4, 0), new Piece.Start(Piece.Side.CHO, Piece.Kind.CHA, 4, 6),
                new Piece.Start(Piece.Side.HAN, Piece.Kind.KING, 4, 8), new Piece.Start(Piece.Side.HAN, Piece.Kind.JOL, 0, 9));
        Match m = new Match(l, 80);
        assertTrue(m.shoot(Piece.Side.CHO, 1, Math.PI / 2, 1.0));
        m.physics().run();
        assertFalse(m.kingOn(Piece.Side.HAN));
        assertEquals(Match.Result.NONE, m.judge(Piece.Side.CHO), "한 still has a 졸: the game goes on");
        m.physics().body(3).on = false;
        assertEquals(Match.Result.CHO_WINS, m.judge(Piece.Side.CHO));
    }

    @Test
    void noOpeningFlickTakesTheirKing() {
        // from the first position, any piece flicked up the board at full power: 한's 궁, behind its 졸, stays on
        Match start = new Match(80);
        for (int i = 0; i < start.size(); i++) {
            if (start.side(i) != Piece.Side.CHO) continue;
            for (double a = Math.PI / 2 - 0.8; a <= Math.PI / 2 + 0.8; a += 0.02) {
                Match m = start.copy();
                assertTrue(m.shoot(Piece.Side.CHO, i, a, 1.0));
                m.physics().run();
                assertTrue(m.kingOn(Piece.Side.HAN), start.kind(i) + " at " + a);
                assertTrue(m.left(Piece.Side.HAN) >= 15, start.kind(i) + " at " + a);
            }
        }
    }

    @Test
    void allTheirPiecesOffWins() {
        List<Piece.Start> l = List.of(new Piece.Start(Piece.Side.CHO, Piece.Kind.KING, 4, 0), new Piece.Start(Piece.Side.HAN, Piece.Kind.KING, 4, 9));
        Match m = new Match(l, 80);
        m.physics().body(1).on = false;
        assertEquals(0, m.left(Piece.Side.HAN));
        assertEquals(Match.Result.CHO_WINS, m.judge(Piece.Side.CHO));
    }

    @Test
    void flickingYourOwnKingOffLoses() {
        List<Piece.Start> l = List.of(new Piece.Start(Piece.Side.CHO, Piece.Kind.KING, 4, 0), new Piece.Start(Piece.Side.HAN, Piece.Kind.KING, 4, 9));
        Match m = new Match(l, 80);
        assertTrue(m.shoot(Piece.Side.CHO, 0, -Math.PI / 2, 1.0));
        m.physics().run();
        assertEquals(Match.Result.HAN_WINS, m.judge(Piece.Side.CHO));
    }

    @Test
    void pickFindsThePieceLookedAt() {
        Match m = new Match(80);
        int cha = find(m, Piece.Side.CHO, Piece.Kind.CHA);       // (0, 0)
        // standing behind 초 at (0, -4.5), eyes 2.6 above the board, looking at (0, 0)
        double ex = 0, ey = 2.6, ez = -4.5, dx = 0, dy = -2.6 - -0.2, dz = 4.5;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        assertEquals(cha, m.pick(Piece.Side.CHO, ex, ey, ez, dx / len, dy / len, dz / len, 0.4, 0.15));
        // 한 cannot pick it
        assertEquals(-1, m.pick(Piece.Side.HAN, ex, ey, ez, dx / len, dy / len, dz / len, 0.4, 0.15));
        // looking away
        assertEquals(-1, m.pick(Piece.Side.CHO, ex, ey, ez, 0, 0, -1, 0.4, 0.15));
    }

    // ------------------------------------------------------------------------------------------
    // The bot
    // ------------------------------------------------------------------------------------------

    @Test
    void botTakesTheLastPieceWhenItCan() {
        // 한's last piece at the edge in front of 초's 차
        List<Piece.Start> l = List.of(new Piece.Start(Piece.Side.CHO, Piece.Kind.KING, 4, 0), new Piece.Start(Piece.Side.CHO, Piece.Kind.CHA, 4, 5),
                new Piece.Start(Piece.Side.HAN, Piece.Kind.KING, 4, 9));
        Match m = new Match(l, 80);
        Bot.Shot s = Bot.rank(m, Piece.Side.CHO, 64).getFirst();
        assertEquals(1, s.piece());
        assertTrue(s.score() >= 100_000, "a winning shot: " + s.score());
        // and it plays it (noise and all) well enough on 어려움
        int wins = 0;
        for (int seed = 0; seed < 5; seed++) {
            Match c = m.copy();
            Bot.Shot played = Bot.choose(c, Piece.Side.CHO, Bot.Level.HARD, new Random(seed));
            c.shoot(Piece.Side.CHO, played.piece(), played.angle(), played.power());
            c.physics().run();
            if (c.judge(Piece.Side.CHO) == Match.Result.CHO_WINS) wins++;
        }
        assertTrue(wins >= 4, "hard won " + wins + "/5");
    }

    @Test
    void botDoesNotThrowItsOwnKingAway() {
        // its 궁 right at the edge, a 한 piece beyond its own: hitting that sends nothing of 한's off but risks nothing;
        // flicking the 궁 at 한's 졸 near the edge would follow it off
        List<Piece.Start> l = List.of(new Piece.Start(Piece.Side.CHO, Piece.Kind.KING, 4, 4), new Piece.Start(Piece.Side.CHO, Piece.Kind.JOL, 1, 1),
                new Piece.Start(Piece.Side.HAN, Piece.Kind.KING, 4, 9), new Piece.Start(Piece.Side.HAN, Piece.Kind.JOL, 1, 3));
        Match m = new Match(l, 80);
        for (Bot.Shot s : Bot.rank(m, Piece.Side.CHO, 64).subList(0, 3)) {
            Match c = m.copy();
            c.shoot(Piece.Side.CHO, s.piece(), s.angle(), s.power());
            c.physics().run();
            assertTrue(c.kingOn(Piece.Side.CHO), "top shot loses its own 궁: " + s);
        }
    }

    @Test
    void botKnocksSomethingOffInTheOpeningOften() {
        Match m = new Match(80);
        List<Bot.Shot> ranked = Bot.rank(m, Piece.Side.CHO, 28);
        assertFalse(ranked.isEmpty());
        Bot.Shot best = ranked.getFirst();
        assertEquals(Piece.Side.CHO, m.side(best.piece()));
        Match c = m.copy();
        c.shoot(Piece.Side.CHO, best.piece(), best.angle(), best.power());
        c.physics().run();
        assertTrue(c.kingOn(Piece.Side.CHO));
        assertTrue(best.score() >= Bot.evaluate(m, m, Piece.Side.CHO) - 1e-9, "the best opening shot leaves it no worse off: " + best.score());
    }

    @Test
    void twoBotsPlayAGameToTheEnd() {
        Match m = new Match(120);
        Random r = new Random(3);
        Match.Result result = Match.Result.NONE;
        long slowest = 0;
        while (result == Match.Result.NONE) {
            Piece.Side side = m.turn();
            long t0 = System.nanoTime();
            Bot.Shot s = Bot.choose(m, side, side == Piece.Side.CHO ? Bot.Level.HARD : Bot.Level.EASY, r);
            slowest = Math.max(slowest, System.nanoTime() - t0);
            assertTrue(m.shoot(side, s.piece(), s.angle(), s.power()), "the bot's shot is legal");
            assertTrue(m.physics().run() < Physics.MAX_TICKS, "the shot stops by itself");
            result = m.judge(side);
            if (result == Match.Result.NONE) result = m.next();
        }
        assertTrue(m.turnNo() <= 120);
        assertTrue(slowest < 3_000_000_000L, "a hard bot thinks " + slowest / 1_000_000 + " ms");
    }

    @Test
    void levelsMissDifferently() {
        Bot.Shot s = new Bot.Shot(0, 1.0, 0.7, 0);
        double easy = 0, hard = 0;
        Random r = new Random(1);
        for (int i = 0; i < 400; i++) {
            easy += Math.abs(Bot.miss(s, Bot.Level.EASY, r).angle() - 1.0);
            hard += Math.abs(Bot.miss(s, Bot.Level.HARD, r).angle() - 1.0);
        }
        assertTrue(easy > hard * 4, easy + " vs " + hard);
        assertEquals(Bot.Level.NORMAL, Bot.Level.of("보통"));
        assertEquals(Bot.Level.HARD, Bot.Level.of("hard"));
        assertNull(Bot.Level.of("?"));
    }

    @Test
    void theBotIsDeterministicForASeed() {
        Match m = new Match(80);
        Bot.Shot a = Bot.choose(m, Piece.Side.CHO, Bot.Level.NORMAL, new Random(7));
        Bot.Shot b = Bot.choose(m, Piece.Side.CHO, Bot.Level.NORMAL, new Random(7));
        assertEquals(a, b);
    }

    // ------------------------------------------------------------------------------------------
    // The table's build
    // ------------------------------------------------------------------------------------------

    @Test
    void theTableKeepsPlayersOffTheBoard() {
        BoardLayout l = new BoardLayout(0, 100, 0);
        List<BoardLayout.Block> blocks = l.blocks();
        // the surface covers the physics' rectangle exactly
        Match m = new Match(80);
        assertEquals(BoardLayout.MIN_X - 0.5, m.physics().minX);
        assertEquals(BoardLayout.MAX_X + 0.5, m.physics().maxX);
        assertEquals(BoardLayout.MIN_Z - 0.5, m.physics().minZ);
        assertEquals(BoardLayout.MAX_Z + 0.5, m.physics().maxZ);
        // intersections are the middles of the board's blocks
        assertEquals(0.5, l.worldX(0), 0);
        assertEquals(4, l.localX(l.worldX(4)), 0);
        // every gutter column is walled with barriers to above head height on the walkway
        for (int x = BoardLayout.MIN_X - 2; x <= BoardLayout.MAX_X + 2; x++) {
            int xx = x;
            long bar = blocks.stream().filter(b -> b.x() == xx && b.z() == BoardLayout.MIN_Z - 1 && b.data().equals(BoardLayout.BARRIER)).count();
            assertEquals(BoardLayout.WALL + 1, bar, "x " + x);
        }
        // the start spots are on the walkway, facing the board
        for (Piece.Side s : Piece.Side.values()) {
            BoardLayout.Spot sp = l.start(s);
            assertTrue(BoardLayout.walkable(sp.x(), sp.z()), s.name());
            double look = Math.toRadians(sp.yaw());
            double fx = -Math.sin(look), fz = Math.cos(look);
            assertTrue((4 - sp.x()) * fx + (4.5 - sp.z()) * fz > 0, "faces the board");
        }
        assertFalse(BoardLayout.walkable(4, 4));
        assertFalse(BoardLayout.walkable(4, -1.5));
        assertTrue(BoardLayout.walkable(4, -3.4));
        assertEquals(90, BoardLayout.tiles().size());
        // no block twice
        assertEquals(blocks.size(), blocks.stream().map(b -> b.x() + "," + b.y() + "," + b.z()).distinct().count());
        assertFalse(l.chunks().isEmpty());
    }

    /** A display with yaw Y turns model north (the edge tile's margin) toward Y, model west toward Y - 90. */
    private static int[] facing(double yaw) {
        double r = Math.toRadians(yaw);
        return new int[]{(int) Math.round(-Math.sin(r)), (int) Math.round(Math.cos(r))};
    }

    @Test
    void theRimTilesTurnTheirMarginOutward() {
        int corners = 0, edges = 0;
        for (BoardLayout.Tile t : BoardLayout.tiles()) {
            int ox = t.file() == 0 ? -1 : t.file() == 8 ? 1 : 0, oz = t.rank() == 0 ? -1 : t.rank() == 9 ? 1 : 0;
            switch (t.model()) {
                case "janggi_board_tile" -> assertTrue(ox == 0 && oz == 0);
                case "janggi_board_edge" -> {
                    edges++;
                    int[] f = facing(t.yaw());
                    assertEquals(ox, f[0], t.toString());
                    assertEquals(oz, f[1], t.toString());
                }
                case "janggi_board_corner" -> {
                    corners++;
                    int[] n = facing(t.yaw()), w = facing(t.yaw() - 90);
                    assertEquals(ox, n[0] + w[0], t.toString());
                    assertEquals(oz, n[1] + w[1], t.toString());
                }
                default -> throw new AssertionError(t.model());
            }
        }
        assertEquals(4, corners);
        assertEquals(2 * 7 + 2 * 8, edges);
    }

    // ------------------------------------------------------------------------------------------
    // Records
    // ------------------------------------------------------------------------------------------

    @Test
    void streaksAndBotGames() {
        UUID u = UUID.randomUUID();
        AlkkagiStore.Row r = new AlkkagiStore.Row(u, "a", 0, 0, 0, 0, 0, 0, 0, 0);
        r = AlkkagiStore.apply(r, "a", AlkkagiStore.Outcome.WIN, true, false, 1);
        r = AlkkagiStore.apply(r, "a", AlkkagiStore.Outcome.WIN, true, false, 2);
        r = AlkkagiStore.apply(r, "a", AlkkagiStore.Outcome.DRAW, true, false, 3);
        assertEquals(2, r.streak());
        r = AlkkagiStore.apply(r, "a", AlkkagiStore.Outcome.WIN, false, true, 4);
        assertEquals(2, r.streak(), "an easy bot win does not count");
        assertEquals(1, r.botWins());
        r = AlkkagiStore.apply(r, "a", AlkkagiStore.Outcome.LOSS, true, false, 5);
        assertEquals(0, r.streak());
        assertEquals(2, r.bestStreak());
        assertEquals(4, r.games());
        assertTrue(AlkkagiStore.milestone(3));
        assertTrue(AlkkagiStore.milestone(10));
        assertTrue(AlkkagiStore.milestone(15));
        assertFalse(AlkkagiStore.milestone(4));
        assertFalse(AlkkagiStore.milestone(11));
    }

    @Test
    void recordsSurviveARestart(@TempDir Path dir) throws Exception {
        Db db = DatabaseModule.sqlite(dir.resolve("stsv.db"), Logger.getLogger("test"));
        AlkkagiStore s = new AlkkagiStore(db);
        s.init();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        for (int i = 0; i < 3; i++) s.record(a, "에이", AlkkagiStore.Outcome.WIN, true, false, i);
        s.record(b, "비", AlkkagiStore.Outcome.WIN, true, false, 9);
        s.record(b, "비", AlkkagiStore.Outcome.LOSS, true, false, 10);
        db.close();
        Db again = DatabaseModule.sqlite(dir.resolve("stsv.db"), Logger.getLogger("test"));
        AlkkagiStore t = new AlkkagiStore(again);
        t.init();
        assertEquals(3, t.get(a).streak());
        assertEquals(1, t.rank(a));
        assertEquals(2, t.rank(b));
        List<UUID> order = new ArrayList<>();
        for (AlkkagiStore.Row r : t.top(10)) order.add(r.player());
        assertEquals(List.of(a, b), order);
        assertNotEquals(null, t.byName("에이"));
        again.close();
    }
}
