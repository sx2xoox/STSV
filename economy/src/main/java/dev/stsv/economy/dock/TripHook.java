package dev.stsv.economy.dock;

import net.kyori.adventure.text.Component;

import java.util.List;
import java.util.function.LongUnaryOperator;

/**
 * What else a sealed trip may carry beside its owner's own goods (위탁 운송's consigned goods, 서버 화물's crates: README),
 * as the docks ask about it. Set by {@code ConsignModule}; {@link #NONE} without it.
 */
public interface TripHook {

    TripHook NONE = new TripHook() {};

    /** Whether the trip carries anything of this kind: it sells even when its manifest is empty (only crates). */
    default boolean attached(CargoTrip t) {
        return false;
    }

    /**
     * The trip was sold (its goods out of the bed, the trip DONE): paid is what the sale paid in all, dockPay what it pays
     * without the seller's 장신구, share the driver's share (identity: driven by the seller). Pays what is not the trip
     * owner's (the consigned part, the freight) itself and returns how much of paid is not theirs (taken off their pay).
     */
    default long sold(CargoTrip t, long paid, long dockPay, LongUnaryOperator share, String who) {
        return 0;
    }

    /** The trip ended unsold (VOID, CANCELLED): whatever it carried comes back out of the bed. */
    default void ended(CargoTrip t, CargoTrip.Status how) {}

    /** Why a load's bed stays shut although nothing is sealed on it now (things still to come out of it), or null. */
    default Component hold(long vehicle) {
        return null;
    }

    /** Lines for the sale menu about what else the trip carries. */
    default List<Component> lore(CargoTrip t) {
        return List.of();
    }
}
