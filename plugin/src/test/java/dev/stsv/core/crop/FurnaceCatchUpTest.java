package dev.stsv.core.crop;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A 허수아비's furnaces cook their time away at once, by the vanilla furnace's numbers. */
class FurnaceCatchUpTest {

    /** A furnace as counts: input items, fuel items (each burning {@code burn} ticks), the result slot. */
    private static final class Fake implements FurnaceCatchUp.Slots {
        int input, fuel, result, cap = 64, cooks = 200, burn = 1600;
        boolean refuse;
        int lit;

        Fake(int input, int fuel) {
            this.input = input;
            this.fuel = fuel;
        }

        @Override
        public int cookTime() {
            return input > 0 && result < cap ? cooks : -1;
        }

        @Override
        public int lightFuel() {
            if (fuel <= 0) return 0;
            fuel--;
            lit++;
            return burn;
        }

        @Override
        public boolean cook() {
            if (refuse) return false;
            input--;
            result++;
            return true;
        }
    }

    @Test
    void oneCoalCooksEightInAFurnace() {
        Fake f = new Fake(10, 1);
        FurnaceCatchUp.Result r = FurnaceCatchUp.run(72_000, 0, 0, f);   // an hour away
        assertEquals(8, r.cooked());
        assertEquals(8, f.result);
        assertEquals(2, f.input);
        assertEquals(0, f.fuel);
        assertEquals(0, r.burn());
        assertEquals(0, r.cook(), "out of fuel: the timer runs back down");
    }

    @Test
    void blastFurnaceIsTwiceAsFastOnHalfTheFuel() {
        Fake f = new Fake(10, 1);
        f.cooks = 100;
        f.burn = 800;   // coal in a blast furnace
        assertEquals(8, FurnaceCatchUp.run(72_000, 0, 0, f).cooked());
        Fake g = new Fake(10, 1);
        g.cooks = 100;
        g.burn = 800;
        assertEquals(4, FurnaceCatchUp.run(400, 0, 0, g).cooked(), "20 seconds: 4 items");
    }

    @Test
    void onlyAsMuchAsTheTimeAway() {
        Fake f = new Fake(10, 2);
        FurnaceCatchUp.Result r = FurnaceCatchUp.run(2_100, 0, 0, f);
        assertEquals(10, r.cooked());
        assertEquals(2, f.lit);
        assertEquals(1_100, r.burn(), "the second coal burns on with nothing to cook");
        assertEquals(0, r.cook());

        Fake g = new Fake(10, 1);
        FurnaceCatchUp.Result half = FurnaceCatchUp.run(150, 0, 0, g);
        assertEquals(0, half.cooked());
        assertEquals(150, half.cook(), "the item is three quarters done");
        assertEquals(1_450, half.burn());
    }

    @Test
    void goesOnFromWhereItWas() {
        Fake f = new Fake(5, 0);
        // 150 of 200 cooked, 60 ticks of flame left, no fuel
        FurnaceCatchUp.Result r = FurnaceCatchUp.run(100, 60, 150, f);
        assertEquals(1, r.cooked());
        assertEquals(0, r.burn());
        assertEquals(0, r.cook(), "10 ticks into the next item, then 2 a tick back down");
    }

    @Test
    void aFullResultStopsItAndKeepsTheFuel() {
        Fake f = new Fake(64, 10);
        f.result = 60;
        FurnaceCatchUp.Result r = FurnaceCatchUp.run(1_000_000, 0, 0, f);
        assertEquals(4, r.cooked());
        assertEquals(64, f.result);
        assertEquals(1, f.lit, "no coal lit once the output is full");
        assertEquals(9, f.fuel);
    }

    @Test
    void aRefusedInputStops() {
        Fake f = new Fake(64, 10);
        f.refuse = true;   // a custom item the recipes do not cook
        FurnaceCatchUp.Result r = FurnaceCatchUp.run(1_000_000, 0, 0, f);
        assertEquals(0, r.cooked());
        assertEquals(1, f.lit, "the furnace does not eat its fuel for nothing");
    }

    @Test
    void aWeekAwayCooksAStackAndNoMore() {
        Fake f = new Fake(64, 64);
        FurnaceCatchUp.Result r = FurnaceCatchUp.run(7L * 24 * 72_000, 0, 0, f);
        assertEquals(64, r.cooked());
        assertEquals(8, f.lit, "eight coal for a stack");
        assertEquals(56, f.fuel);
        assertEquals(0, r.burn());
    }

    @Test
    void anEmptyFurnaceStaysAsItWas() {
        Fake f = new Fake(0, 5);
        FurnaceCatchUp.Result r = FurnaceCatchUp.run(72_000, 0, 0, f);
        assertEquals(0, r.cooked());
        assertEquals(0, f.lit, "no input: no fuel lit");
        assertEquals(new FurnaceCatchUp.Result(0, 0, 0), FurnaceCatchUp.run(0, 0, 0, new Fake(3, 3)));
    }

    @Test
    void blastFurnaceAndSmokerCookTwiceAsFastAsTheirRecipesSay() {
        // 26.x: blasting and smoking recipes say 200 ticks like smelting; fast_cooking blocks get speed 2
        assertEquals(200, Scarecrows.cookTicks(200, Material.FURNACE, 1.0));
        assertEquals(100, Scarecrows.cookTicks(200, Material.BLAST_FURNACE, 1.0));
        assertEquals(100, Scarecrows.cookTicks(200, Material.SMOKER, 1.0));
        assertEquals(50, Scarecrows.cookTicks(200, Material.BLAST_FURNACE, 2.0), "Paper's cook speed multiplier on top");
        assertEquals(67, Scarecrows.cookTicks(200, Material.FURNACE, 3.0), "rounded up like vanilla");
        assertEquals(1, Scarecrows.cookTicks(0, Material.SMOKER, 1.0));
    }
}
