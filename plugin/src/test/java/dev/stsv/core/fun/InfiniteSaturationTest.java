package dev.stsv.core.fun;

import dev.stsv.core.data.DatabaseModule;
import dev.stsv.core.data.Db;
import dev.stsv.core.donation.DonationShop;
import dev.stsv.core.unlock.UnlockModule;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 무한 포화: its kind of unlock, the shop's product, the on/off kept, and where it never works. */
class InfiniteSaturationTest {

    private static final Path PACK = Path.of("..", "content", "stsv");

    @Test
    void itsKindOfUnlock() {
        UnlockModule unlocks = new UnlockModule();
        List<UUID> told = new ArrayList<>();
        unlocks.register(InfiniteSaturationModule.kind(told::add));
        UnlockModule.Kind k = unlocks.kind("saturation");
        assertEquals("포화", k.word(), "its word in /관리자 해금");
        assertEquals(Set.of("infinite"), Set.copyOf(k.ids().get()));
        assertEquals("무한 포화", unlocks.name("saturation:infinite"));
        assertTrue(unlocks.exists("saturation:infinite"));
        assertFalse(unlocks.exists("saturation:half"));
        UUID u = UUID.randomUUID();
        k.changed().accept(u, "infinite");
        assertEquals(List.of(u), told, "a grant or a refund is passed on");
    }

    @Test
    void theShopSellsIt() {
        DonationShop shop = DonationShop.parse(YamlConfiguration.loadConfiguration(PACK.resolve("donation_shop.yml").toFile()), id -> true, p -> { });
        DonationShop.Product p = shop.products().get("infinite_saturation");
        assertEquals("무한 포화", p.name());
        assertEquals(List.of("saturation:infinite"), p.unlocks());
        assertTrue(p.once(), "owned for good: bought once");
        assertTrue(p.price() > 0);
        assertEquals("golden_carrot", p.icon());
        assertTrue(shop.categories().get("fun").products().contains("infinite_saturation"));
        assertTrue(p.description().contains("미니게임 제외"));
    }

    @Test
    void onAndOffAreKept(@TempDir Path dir) throws Exception {
        Db db = DatabaseModule.sqlite(dir.resolve("stsv.db"), Logger.getLogger("test"));
        SaturationStore s = new SaturationStore(db);
        s.init();
        s.init();           // again: nothing breaks
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertFalse(s.off(a).get(), "on unless turned off");
        s.set(a, false, 1000).get();
        assertTrue(s.off(a).get());
        s.set(a, false, 2000).get();          // twice: still one row
        assertTrue(s.off(a).get());
        assertFalse(s.off(b).get(), "nobody else's");
        db.close();
        // read again after a restart
        Db again = DatabaseModule.sqlite(dir.resolve("stsv.db"), Logger.getLogger("test"));
        SaturationStore s2 = new SaturationStore(again);
        s2.init();
        assertTrue(s2.off(a).get(), "kept over a restart");
        s2.set(a, true, 3000).get();
        assertFalse(s2.off(a).get());
        again.close();
    }

    @Test
    void theCommandsWords() {
        assertEquals(Boolean.TRUE, InfiniteSaturationModule.turnOn("켜기", false));
        assertEquals(Boolean.FALSE, InfiniteSaturationModule.turnOn("끄기", false));
        assertEquals(Boolean.TRUE, InfiniteSaturationModule.turnOn("", true), "no word: the other way round");
        assertEquals(Boolean.FALSE, InfiniteSaturationModule.turnOn("", false));
        assertNull(InfiniteSaturationModule.turnOn("아무거나", false));
        assertTrue(InfiniteSaturationModule.wanted(true, false));
        assertFalse(InfiniteSaturationModule.wanted(true, true), "turned off");
        assertFalse(InfiniteSaturationModule.wanted(true, null), "not read yet");
        assertFalse(InfiniteSaturationModule.wanted(false, false), "not owned (a refund)");
    }

    @Test
    void notInGames() {
        assertFalse(InfiniteSaturationModule.excluded(false, false, false, "world", "stsv_minigame"), "the usual worlds");
        assertTrue(InfiniteSaturationModule.excluded(true, false, false, "world", "stsv_minigame"), "a game holds the player (능력자 대전)");
        assertTrue(InfiniteSaturationModule.excluded(false, true, false, "world", "stsv_minigame"), "a minigame's return point (서킷 · 알까기 · 볼링)");
        assertTrue(InfiniteSaturationModule.excluded(false, false, true, "world", "stsv_minigame"), "the tutorial (길라잡이)");
        assertTrue(InfiniteSaturationModule.excluded(false, false, false, "stsv_minigame", "stsv_minigame"), "the minigame world");
        assertEquals("guide_return", InfiniteSaturationModule.GUIDE_RETURN.getKey(), "the economy tutorial's tag");
        assertEquals("economy", InfiniteSaturationModule.GUIDE_RETURN.getNamespace());
    }

    @Test
    void itsWords() {
        var messages = YamlConfiguration.loadConfiguration(new InputStreamReader(getClass().getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8));
        for (String key : List.of("enabled", "disabled", "not-owned", "loading", "usage", "not-here")) assertTrue(messages.isString("saturation." + key), key);
        var plugin = YamlConfiguration.loadConfiguration(new InputStreamReader(getClass().getResourceAsStream("/plugin.yml"), StandardCharsets.UTF_8));
        assertTrue(plugin.contains("commands.포화"));
    }
}
