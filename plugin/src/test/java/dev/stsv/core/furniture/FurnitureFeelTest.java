package dev.stsv.core.furniture;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FurnitureFeelTest {

    /** Sounds and crumbs follow what a piece is made of, from its id and name; anything else is wood. */
    @Test
    void kindFollowsTheMaterial() {
        assertEquals(FurnitureFeel.Kind.STONE, FurnitureFeel.kindOf("stone_lantern", "<#aaa>석등"));
        assertEquals(FurnitureFeel.Kind.METAL, FurnitureFeel.kindOf("fridge", "2도어 냉장고"));
        assertEquals(FurnitureFeel.Kind.METAL, FurnitureFeel.kindOf("ramen_pot", "양은 냄비 라면"));
        assertEquals(FurnitureFeel.Kind.METAL, FurnitureFeel.kindOf("kerosene_stove", "석유곤로"));
        assertEquals(FurnitureFeel.Kind.CLOTH, FurnitureFeel.kindOf("zabuton", "방석"));
        assertEquals(FurnitureFeel.Kind.CLOTH, FurnitureFeel.kindOf("retro_sofa", "꽃무늬 소파"));
        assertEquals(FurnitureFeel.Kind.GLASS, FurnitureFeel.kindOf("glass_cupboard", "찬장"));
        assertEquals(FurnitureFeel.Kind.GLASS, FurnitureFeel.kindOf("store_fridge_full", "냉장 쇼케이스 (가득)"));
        assertEquals(FurnitureFeel.Kind.STONE, FurnitureFeel.kindOf("sakura_pot", "벚꽃 화분"));
        assertEquals(FurnitureFeel.Kind.WOOD, FurnitureFeel.kindOf("chabudai", "좌식 탁자"));
        assertEquals(FurnitureFeel.Kind.WOOD, FurnitureFeel.kindOf("gamble_table_round", "도박장 원탁"));
        assertEquals(FurnitureFeel.Kind.WOOD, FurnitureFeel.kindOf(null, null));
        assertEquals("minecraft:block.wool.break", FurnitureFeel.Kind.CLOTH.broken);
        for (FurnitureFeel.Kind k : FurnitureFeel.Kind.values()) assertTrue(k.crumbs != null && k.hit.endsWith(".hit") && k.place.endsWith(".place"), k.name());
    }

    /** One stray hit only cracks a piece: a second hit on it within about a second, or a sneak-hit, breaks it. */
    @Test
    void aPieceBreaksOnASecondHitOrASneakHit() {
        FurnitureFeel.BreakGuard g = new FurnitureFeel.BreakGuard();
        UUID p = UUID.randomUUID(), q = UUID.randomUUID(), chair = UUID.randomUUID(), table = UUID.randomUUID();
        assertFalse(g.hit(p, chair, 100, false));
        assertTrue(g.hit(p, chair, 110, false));                       // again in time
        assertFalse(g.hit(p, chair, 120, false));                      // a fresh start after breaking
        assertFalse(g.hit(p, chair, 120 + FurnitureFeel.BREAK_WINDOW + 1, false));   // too slow: cracks again
        assertFalse(g.hit(p, table, 200, false));
        assertFalse(g.hit(p, chair, 205, false));                      // another piece: starts over
        assertTrue(g.hit(p, chair, 206, false));
        assertTrue(g.hit(p, table, 300, true));                        // sneak + hit: at once
        assertFalse(g.hit(q, table, 400, false));
        assertFalse(g.hit(p, table, 401, false));                      // another player's hit does not count
        g.forget(q);
        assertFalse(g.hit(q, table, 402, false));
    }

    /** The reason told is the most telling one; the land is only asked about when the piece fits. */
    @Test
    void placementReasons() {
        assertNull(FurnitureFeel.refusal(false, false, false, true));
        assertEquals(FurnitureFeel.Refusal.HEIGHT, FurnitureFeel.refusal(true, true, false, false));
        assertEquals(FurnitureFeel.Refusal.NO_ROOM, FurnitureFeel.refusal(false, true, true, false));
        assertEquals(FurnitureFeel.Refusal.ENTITY, FurnitureFeel.refusal(false, false, true, false));
        assertEquals(FurnitureFeel.Refusal.PROTECTED, FurnitureFeel.refusal(false, false, false, false));
        for (FurnitureFeel.Refusal r : FurnitureFeel.Refusal.values()) assertTrue(r.message.startsWith("furniture.refuse-"));
    }
}
