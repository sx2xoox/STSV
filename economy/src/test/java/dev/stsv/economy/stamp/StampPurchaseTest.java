package dev.stsv.economy.stamp;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** 도장 가게: the reward is given first, the stamps taken only once it was; a failed grant keeps every stamp. */
class StampPurchaseTest {

    private static final StampSpec.ShopItem HAT = new StampSpec.ShopItem("hat", null, null, 30,
            new StampSpec.Reward(List.of(), null, "stsv:hat", 0));

    @Test
    void grantsThenSpends() {
        AtomicInteger balance = new AtomicInteger(50);
        StringBuilder order = new StringBuilder();
        String r = StampSpec.purchase(HAT, balance.get(), false, () -> {
            order.append("grant;");
            return true;
        }, n -> {
            order.append("spend;");
            balance.addAndGet(-n);
            return true;
        });
        assertNull(r);
        assertEquals("grant;spend;", order.toString());
        assertEquals(20, balance.get());
    }

    @Test
    void failedGrantKeepsStamps() {
        AtomicInteger balance = new AtomicInteger(50);
        String r = StampSpec.purchase(HAT, balance.get(), false, () -> false, n -> {
            balance.addAndGet(-n);
            return true;
        });
        assertEquals("stamp.shop-grant-failed", r);
        assertEquals(50, balance.get());
    }

    @Test
    void refusedBeforeGranting() {
        AtomicInteger grants = new AtomicInteger();
        assertEquals("stamp.shop-short", StampSpec.purchase(HAT, 10, false, () -> grants.incrementAndGet() > 0, n -> true));
        assertEquals("stamp.shop-owned", StampSpec.purchase(HAT, 99, true, () -> grants.incrementAndGet() > 0, n -> true));
        assertEquals(0, grants.get());
    }

    @Test
    void spendFailureIsReported() {
        assertEquals("stamp.shop-spend-failed", StampSpec.purchase(HAT, 50, false, () -> true, n -> false));
    }
}
