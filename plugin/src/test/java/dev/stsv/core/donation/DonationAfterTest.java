package dev.stsv.core.donation;

import dev.stsv.core.content.CustomItem.Rarity;
import dev.stsv.core.donation.DonationShop.After;
import dev.stsv.core.donation.DonationShop.Product;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** After a purchase: what the 구매 완료 screen offers next, and the one celebration's colour. */
class DonationAfterTest {

    private static Product product(long price, String item, List<String> items, List<String> commands, List<String> unlocks) {
        return new Product("p", "상품", "", price, false, item, items, commands, unlocks, null);
    }

    @Test
    void whatToDoNextFollowsWhatWasBought() {
        List<String> set = List.of("관리자 치장 지급 {player} stsv:azure_dragon_wings", "관리자 치장 지급 {player} stsv:azure_dragon_tail");
        assertEquals(After.COSMETIC, DonationShop.after(product(100, null, List.of(), set, List.of()), id -> false));
        assertEquals(After.BANNER, DonationShop.after(product(30, null, List.of(), List.of(), List.of("banner:fire")), id -> false));
        assertEquals(After.EMOTE, DonationShop.after(product(30, null, List.of(), List.of(), List.of("emote:twerk")), id -> false));
        assertEquals(After.VEHICLE, DonationShop.after(product(120, "stsv:hyper_car", List.of("stsv:hyper_car"), List.of(), List.of()),
                id -> id.equals("stsv:hyper_car")));
        assertEquals(After.OTHER, DonationShop.after(product(100, null, List.of("stsv:toy_sword_skin"), List.of(), List.of()), id -> false));
    }

    @Test
    void aPurchaseIsCelebratedInItsBestPiecesRarityElseByItsPrice() {
        assertEquals(Rarity.LEGENDARY, DonationShop.rarity(List.of(Rarity.RARE, Rarity.LEGENDARY, Rarity.EPIC), 15));
        assertEquals(Rarity.EPIC, DonationShop.rarity(List.of(Rarity.EPIC), 200), "the piece's own rarity, not the price");
        assertEquals(Rarity.LEGENDARY, DonationShop.rarity(List.of(), 120), "a car");
        assertEquals(Rarity.EPIC, DonationShop.rarity(List.of(), 60));
        assertEquals(Rarity.RARE, DonationShop.rarity(List.of(), 25), "never grey");
    }
}
