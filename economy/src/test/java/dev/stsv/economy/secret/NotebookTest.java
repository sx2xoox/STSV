package dev.stsv.economy.secret;

import dev.stsv.economy.secret.SequelState.State;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 수첩 (/수첩): only what this player solved is listed, the empty page names nothing, each mission state reads right, and every
 * secret's file has its title and story line (and none of them talks like an admin note).
 */
class NotebookTest {

    static final YamlConfiguration COMMON = YamlConfiguration.loadConfiguration(SequelRewardTest.SECRETS.resolve("common.yml").toFile());
    static final UnaryOperator<String> WORDS = k -> COMMON.getString("journal." + k, "");

    static NotebookPage.Mission mission(State st) {
        return new NotebookPage.Mission(st, "편지를 읽기", "우편함으로 온다.", 2, "70,000 G", 2 * 86_400_000L + 3_600_000L, false);
    }

    @Test
    void onlySolvedOnesAreListed() {
        List<NotebookPage.Source> all = new ArrayList<>();
        all.add(new NotebookPage.Source("letter", true, "내일의 나", "1초 뒤에서 걷는다.", "minecraft:paper", mission(State.ACTIVE)));
        all.add(new NotebookPage.Source("fish", false, "눈 없는 물고기", "비밀스러운 줄", "minecraft:paper", mission(State.NONE)));
        all.add(new NotebookPage.Source("dawn", true, "새벽 단골", "병을 건넸다.", "minecraft:paper", null));
        all.add(new NotebookPage.Source("bus", false, "???", "가방", "minecraft:paper", mission(State.NONE)));
        List<NotebookPage.Entry> e = NotebookPage.entries(all, WORDS);
        assertEquals(List.of("letter", "dawn"), e.stream().map(NotebookPage.Entry::id).toList());
        String text = e.toString();
        assertFalse(text.contains("물고기") || text.contains("비밀스러운") || text.contains("가방"), "nothing of an unsolved one: " + text);
        assertEquals(NotebookPage.summary(2, WORDS), WORDS.apply("count").replace("{n}", "2"));
    }

    @Test
    void anEmptyNotebookNamesNothing() {
        List<NotebookPage.Source> none = new ArrayList<>();
        for (File f : files()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
            none.add(new NotebookPage.Source(f.getName(), false, y.getString("journal.title"), y.getString("journal.story"), "minecraft:paper", mission(State.ACTIVE)));
        }
        assertTrue(NotebookPage.entries(none, WORDS).isEmpty());
        String empty = NotebookPage.summary(0, WORDS);
        assertFalse(empty.isBlank());
        for (File f : files()) {
            String title = YamlConfiguration.loadConfiguration(f).getString("journal.title", "");
            assertFalse(empty.contains(title), "the empty page says nothing of " + title);
        }
        assertFalse(empty.contains("비밀"), empty);
    }

    @Test
    void eachStateReads() {
        List<String> live = NotebookPage.mission(mission(State.ACTIVE), WORDS);
        assertTrue(live.stream().anyMatch(l -> l.contains("편지를 읽기")), live.toString());
        assertTrue(live.stream().anyMatch(l -> l.contains("2일 1시간")), "when it ends: " + live);
        List<String> done = NotebookPage.mission(mission(State.DONE), WORDS);
        assertTrue(done.stream().anyMatch(l -> l.contains("70,000 G")), done.toString());
        assertFalse(done.stream().anyMatch(l -> l.contains("편지를 읽기")), "no next step once done");
        List<String> none = NotebookPage.mission(mission(State.NONE), WORDS);
        assertTrue(none.stream().anyMatch(l -> l.contains("우편함으로 온다.")), none.toString());
        assertEquals(List.of(WORDS.apply("failed"), WORDS.apply("times").replace("{count}", "2")), NotebookPage.mission(mission(State.FAILED), WORDS));
        assertEquals(List.of(WORDS.apply("over")), NotebookPage.mission(null, WORDS));
        for (String k : List.of("empty", "count", "none", "live", "next", "ends", "ends-test", "done", "got", "failed", "again", "times", "over", "tip"))
            assertFalse(WORDS.apply(k).isBlank(), "common.yml journal." + k);
    }

    @Test
    void timeLeftReads() {
        assertEquals("1분", NotebookPage.left(0));
        assertEquals("40분", NotebookPage.left(40 * 60_000L));
        assertEquals("3시간 10분", NotebookPage.left(190 * 60_000L));
        assertEquals("2일", NotebookPage.left(2 * 86_400_000L));
        assertEquals("2일 5시간", NotebookPage.left(2 * 86_400_000L + 5 * 3_600_000L));
    }

    @Test
    void theWeekEndsOnMondayMidnightKoreanTime() {
        long now = ZonedDateTime.of(2026, 11, 30, 15, 0, 0, 0, SecretModule.KST).toInstant().toEpochMilli();   // a Monday
        long end = SequelState.weekEnds(now, SecretModule.KST, false, 0);
        assertEquals(ZonedDateTime.of(2026, 12, 7, 0, 0, 0, 0, SecretModule.KST).toInstant().toEpochMilli(), end);
        long sunday = ZonedDateTime.of(2026, 12, 6, 23, 59, 0, 0, SecretModule.KST).toInstant().toEpochMilli();
        assertEquals(end, SequelState.weekEnds(sunday, SecretModule.KST, false, 0));
        assertEquals(240_000, SequelState.weekEnds(130_000, SecretModule.KST, true, 120_000));
        // the week a mission is offered in is the one that ends then
        assertEquals(SequelState.week(now, SecretModule.KST), SequelState.week(end - 1, SecretModule.KST));
        assertFalse(SequelState.week(now, SecretModule.KST).equals(SequelState.week(end, SecretModule.KST)));
    }

    static List<File> files() {
        File[] fs = SequelRewardTest.SECRETS.toFile().listFiles((d, n) -> n.endsWith(".yml") && !n.equals("common.yml"));
        return fs == null ? List.of() : List.of(fs);
    }

    @Test
    void everySecretHasItsPage() {
        for (File f : files()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
            assertFalse(y.getString("journal.title", "").isBlank(), f.getName() + " journal.title");
            assertFalse(y.getString("journal.story", "").isBlank(), f.getName() + " journal.story");
            assertTrue(y.getString("journal.icon", "").contains(":"), f.getName() + " journal.icon");
            if (y.isConfigurationSection("sequel")) {
                assertFalse(y.getString("journal.waiting", "").isBlank(), f.getName() + " journal.waiting");
                assertTrue(y.isString("journal.active") || y.isString("journal.offered"), f.getName() + " what to do");
            }
            for (String k : y.getConfigurationSection("journal").getKeys(false)) {
                String v = y.getString("journal." + k, "");
                assertFalse(v.contains("관리자") || v.contains("sequel") || v.contains("후속"), f.getName() + " journal." + k + " reads like a note: " + v);
                assertTrue(v.length() <= 90, f.getName() + " journal." + k + " is short");
            }
        }
        for (String k : List.of("title", "story", "waiting", "next")) assertFalse(COMMON.getString("journal.bus." + k, "").isBlank(), "journal.bus." + k);
    }
}
