package dev.stsv.core.crop;

/**
 * A furnace's time away (a 허수아비's chunk that was not ticking), done at once, the way the vanilla furnace ticks
 * (AbstractFurnaceBlockEntity.serverTick): while it can cook (input with a recipe, room for the result) and burns, the
 * cook timer runs; at the total one item is cooked; when the flame is out a fuel is lit, only if it can cook. One item or one
 * fuel at a time, so days away cost no more than what the furnace holds. Pure (unit-tested): the slots are behind
 * {@link Slots}.
 */
public final class FurnaceCatchUp {

    private FurnaceCatchUp() {}

    /** A furnace's slots and rules. */
    public interface Slots {
        /** Ticks to cook the input (its recipe's time), or -1: no input, nothing cooks from it, or the result does not fit. */
        int cookTime();

        /** Lights the next fuel (uses it up): its burn ticks, 0 = no fuel (or it does not burn). */
        int lightFuel();

        /** Cooks one input into the result; false = refused (stop: the furnace goes on from here when it ticks again). */
        boolean cook();
    }

    /** What is left: the flame's ticks, the cook timer, and how many items were cooked. */
    public record Result(int burn, int cook, int cooked) {}

    /** a bound well past any furnace's slots (a stack of fuel and a stack of input): never loop on a broken {@link Slots} */
    private static final int MAX_STEPS = 10_000;

    public static Result run(long ticks, int burn, int cook, Slots slots) {
        long left = Math.max(0, ticks);
        int cooked = 0;
        burn = Math.max(0, burn);
        cook = Math.max(0, cook);
        for (int step = 0; left > 0 && step < MAX_STEPS; step++) {
            int total = slots.cookTime();
            if (total < 0) {
                // nothing to cook: a lit flame burns out, the timer is lost (lit: at once; out: 2 a tick)
                if (burn > 0) {
                    burn = (int) Math.max(0, burn - left);
                    cook = 0;
                } else {
                    cook = (int) Math.max(0, cook - 2 * left);
                }
                break;
            }
            if (burn <= 0) {
                int fuel = slots.lightFuel();
                if (fuel <= 0) {
                    cook = (int) Math.max(0, cook - 2 * left);
                    break;
                }
                burn = fuel;
            }
            long run = Math.min(left, Math.min(burn, Math.max(1, total - cook)));
            left -= run;
            burn -= (int) run;
            cook += (int) run;
            if (cook >= Math.max(1, total)) {
                cook = 0;
                if (!slots.cook()) break;
                cooked++;
            }
        }
        return new Result(burn, cook, cooked);
    }
}
