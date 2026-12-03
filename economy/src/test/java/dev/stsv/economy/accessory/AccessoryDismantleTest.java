package dev.stsv.economy.accessory;

import dev.stsv.core.data.DatabaseModule;
import dev.stsv.core.data.Db;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** 장신구 분해: fragments by grade, half the enhance stones back, the confirm rule, 잠금, 자동 분해 and the log table. */
class AccessoryDismantleTest {

    @TempDir
    Path dir;

    private static Accessory acc(String grade, int enhance) {
        Accessory a = new Accessory(UUID.randomUUID(), "mining_speed", grade, 0.5);
        a.enhance = enhance;
        return a;
    }

    @Test
    void fragmentsByGrade() {
        AccessorySpec s = AccessorySpecTest.spec();
        assertEquals(3, s.dismantleFragments(s.grades().get("common")));
        assertEquals(6, s.dismantleFragments(s.grades().get("fine")));
        assertEquals(15, s.dismantleFragments(s.grades().get("masterwork")));
        assertEquals(30, s.dismantleFragments(s.grades().get("treasure")));
        // sub-options change nothing
        Accessory a = acc("fine", 0);
        Accessory b = acc("fine", 0);
        b.subs.add(new Accessory.Sub("magnet", 1));
        assertEquals(Dismantle.of(s, a), Dismantle.of(s, b));
        assertEquals(new Dismantle.Yield(6, 0), Dismantle.of(s, a));
    }

    @Test
    void halfTheEnhanceStonesComeBackRoundedDown() {
        AccessorySpec s = AccessorySpecTest.spec();
        // the stones the enhance screen asks for, step by step (ceil(stones x the grade's multiplier)), summed up to the level
        int[][] totals = {
                {0, 1, 2, 3, 4, 6, 8, 11, 14, 18, 24},          // C x0.2
                {0, 1, 2, 4, 6, 9, 13, 18, 24, 32, 43},         // B x0.4
                {0, 1, 3, 6, 10, 16, 24, 35, 50, 70, 97},       // A x1
                {0, 3, 9, 18, 30, 48, 72, 105, 150, 210, 291}}; // S x3
        String[] ids = {"common", "fine", "masterwork", "treasure"};
        for (int k = 0; k < ids.length; k++) {
            AccessorySpec.Grade g = s.grades().get(ids[k]);
            int sum = 0;
            for (int lv = 0; lv <= 10; lv++) {
                if (lv > 0) sum += s.enhanceStones(g, lv);   // the same function the enhance screen uses
                assertEquals(totals[k][lv], s.enhanceStonesTotal(g, lv), ids[k] + " +" + lv);
                assertEquals(sum, s.enhanceStonesTotal(g, lv));
                assertEquals(totals[k][lv] / 2, s.dismantleStones(g, lv), ids[k] + " +" + lv + " back");
            }
        }
        assertEquals(0, s.dismantleStones(s.grades().get("common"), 1), "1 stone -> half rounds down to 0");
        assertEquals(145, s.dismantleStones(s.grades().get("treasure"), 10));
        assertEquals(36, s.dismantleStones(s.grades().get("treasure"), 6));
        assertEquals(12, s.dismantleStones(s.grades().get("common"), 10));
        // the summary adds them up
        Dismantle.Yield y = Dismantle.total(s, List.of(acc("common", 0), acc("common", 3), acc("fine", 5), acc("treasure", 10)));
        assertEquals(3 + 3 + 6 + 30, y.fragments());
        assertEquals(0 + 1 + 4 + 145, y.stones());
        assertEquals(Dismantle.Yield.NONE, Dismantle.total(s, List.of()));
    }

    @Test
    void aOrSOrPlusSixNeedsTheSecondClick() {
        AccessorySpec s = AccessorySpecTest.spec();
        assertFalse(Dismantle.needsConfirm(s, List.of(acc("common", 5), acc("fine", 5))));
        assertTrue(Dismantle.needsConfirm(s, List.of(acc("common", 0), acc("fine", 6))));
        assertTrue(Dismantle.needsConfirm(s, List.of(acc("masterwork", 0))));
        assertTrue(Dismantle.needsConfirm(s, List.of(acc("treasure", 0))));
        assertFalse(Dismantle.needsConfirm(s, List.of()));
    }

    @Test
    void theLockIsKeptWithTheAccessory() {
        Accessory a = acc("treasure", 7);
        String open = a.encode();
        assertFalse(open.endsWith(";L"), "an unlocked one is written as before");
        Accessory back = Accessory.decode(open);
        assertFalse(back.locked);
        a.locked = true;
        Accessory locked = Accessory.decode(a.encode());
        assertTrue(locked.locked);
        assertEquals(7, locked.enhance);
        assertEquals(a.serial, locked.serial);
        locked.subs.add(new Accessory.Sub("magnet", 0.5));
        Accessory again = Accessory.decode(locked.encode());
        assertTrue(again.locked);
        assertEquals(1, again.subs.size());
        again.locked = false;
        assertFalse(Accessory.decode(again.encode()).locked);
        // an item written before the lock existed reads as unlocked
        assertFalse(Accessory.decode("v1;" + UUID.randomUUID() + ";bag;fine;0.500000;0;0;0;0.00;").locked);
    }

    @Test
    void autoDismantleTakesOnlyNewDropsAndBoxesOfTheChosenGrades() {
        Set<String> c = Set.of("common");
        assertTrue(Dismantle.auto(Dismantle.Source.DROP, acc("common", 0), c));
        assertTrue(Dismantle.auto(Dismantle.Source.BOX, acc("common", 0), c));
        assertFalse(Dismantle.auto(Dismantle.Source.OTHER, acc("common", 0), c), "anything else (admin, trade, mail, ground) never");
        assertFalse(Dismantle.auto(Dismantle.Source.BOX, acc("fine", 0), c), "B off");
        assertTrue(Dismantle.auto(Dismantle.Source.BOX, acc("fine", 0), Set.of("common", "fine")));
        assertFalse(Dismantle.auto(Dismantle.Source.DROP, acc("masterwork", 0), Set.of("common", "fine")));
        assertFalse(Dismantle.auto(Dismantle.Source.DROP, acc("common", 0), Set.of()), "off by default");
        Accessory locked = acc("common", 0);
        locked.locked = true;
        assertFalse(Dismantle.auto(Dismantle.Source.DROP, locked, c), "never a locked one");
        // the stored setting
        assertEquals(Set.of(), Dismantle.parse(null));
        assertEquals(Set.of("common", "fine"), Dismantle.parse("common,fine"));
        assertEquals("fine", Dismantle.encode(new java.util.LinkedHashSet<>(List.of("fine"))));
        assertEquals(Dismantle.parse("fine,common"), Dismantle.parse(Dismantle.encode(Dismantle.parse("fine,common"))));
    }

    @Test
    void theLogComesBackNewestFirst() throws Exception {
        Db db = DatabaseModule.sqlite(dir.resolve("a.db"), Logger.getLogger("test"));
        try {
            AccessoryStore s = new AccessoryStore(db);
            s.init();
            UUID me = UUID.randomUUID(), other = UUID.randomUUID(), serial = UUID.randomUUID();
            s.logDismantle(new AccessoryStore.DismantleLog(1000, me, UUID.randomUUID(), "bag", "common", 0, 3, 0, true)).join();
            s.logDismantle(new AccessoryStore.DismantleLog(2000, other, UUID.randomUUID(), "magnet", "fine", 1, 6, 0, false)).join();
            s.logDismantle(new AccessoryStore.DismantleLog(3000, me, serial, "vein_burst", "treasure", 7, 30, 52, false)).join();
            AccessoryStore again = new AccessoryStore(db);
            again.init();
            List<AccessoryStore.DismantleLog> mine = again.dismantles(me, 10).join();
            assertEquals(2, mine.size());
            assertEquals(new AccessoryStore.DismantleLog(3000, me, serial, "vein_burst", "treasure", 7, 30, 52, false), mine.getFirst());
            assertTrue(mine.get(1).auto());
            assertEquals(1, again.dismantles(me, 1).join().size());
            assertEquals(1, again.dismantles(other, 10).join().size());
        } finally {
            db.close();
        }
    }

    @Test
    void everyNewTextExists() throws Exception {
        YamlConfiguration m;
        try (var in = getClass().getResourceAsStream("/messages.yml")) {
            m = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        for (String k : List.of("locked-lore", "lock-hint", "locked-now", "unlocked-now", "dismantle-empty", "dismantle-summary", "dismantle-count",
                "dismantle-help", "dismantle-item", "dismantle-take-back", "dismantle-go-empty", "dismantle-go-click", "dismantle-go-twice",
                "dismantle-valuable", "dismantle-more", "dismantle-confirm", "dismantle-empty-flash", "dismantled", "dismantled-toast",
                "dismantle-locked", "dismantle-worn", "dismantle-bag", "dismantle-trial", "dismantle-filled", "dismantle-fill-none",
                "dismantle-auto-on", "dismantle-auto-off", "auto-dismantled")) {
            assertTrue(m.contains("accessory." + k), "accessory." + k);
        }
        assertTrue(m.contains("mail.reason.accessory"));
        assertTrue(m.contains("mail.reason.accessory_dismantle"));
        assertEquals("장신구 조각 {fragments}개 · 단련석 {stones}개", m.getString("accessory.dismantle-summary").replaceAll("<[^>]+>", "").replace("받을 것: ", ""));
    }
}
