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

    /** 서버 화물: the fare its carrier gets when the trip is delivered, on top of the sale (driven by themselves). */
    default long fare(CargoTrip t) {
        return 0;
    }

    /** 서버 화물: how many of the bed's slots are its crates (the dock does not buy them, but they do not stay: taken on delivery). */
    default int crates(CargoTrip t) {
        return 0;
    }

    /** 계약: a card of its own in the sale menu (apart from the dock's own lines) for what goes with the trip, or null. */
    default org.bukkit.inventory.ItemStack card(CargoTrip t) {
        return null;
    }

    /** Lines for the sale menu's info (the dock's own business: 위탁 짐 · 화물 상자); a hook with a {@link #card} has none. */
    default List<Component> saleLore(CargoTrip t) {
        return lore(t);
    }

    /**
     * A load was sealed (now: its trip, stored); old: the trip it carries on (sealed again with more in it: 위탁 운송 ·
     * 서버 화물), else null. 계약: a contract of its owner's for its dock goes with it.
     */
    default void sealed(CargoTrip old, CargoTrip now) {}

    /** Both hooks: the first's answers, then the second's (what they take off a sale added up). */
    static TripHook both(TripHook a, TripHook b) {
        if (a == null || a == NONE) return b == null ? NONE : b;
        if (b == null || b == NONE) return a;
        return new TripHook() {
            @Override
            public boolean attached(CargoTrip t) {
                return a.attached(t) || b.attached(t);
            }

            @Override
            public long sold(CargoTrip t, long paid, long dockPay, LongUnaryOperator share, String who) {
                long x = Math.max(0, a.sold(t, paid, dockPay, share, who));
                return x + Math.max(0, b.sold(t, paid, dockPay, share, who));
            }

            @Override
            public void ended(CargoTrip t, CargoTrip.Status how) {
                a.ended(t, how);
                b.ended(t, how);
            }

            @Override
            public Component hold(long vehicle) {
                Component h = a.hold(vehicle);
                return h != null ? h : b.hold(vehicle);
            }

            @Override
            public List<Component> lore(CargoTrip t) {
                List<Component> out = new java.util.ArrayList<>(a.lore(t));
                out.addAll(b.lore(t));
                return out;
            }

            @Override
            public long fare(CargoTrip t) {
                return a.fare(t) + b.fare(t);
            }

            @Override
            public int crates(CargoTrip t) {
                return a.crates(t) + b.crates(t);
            }

            @Override
            public org.bukkit.inventory.ItemStack card(CargoTrip t) {
                org.bukkit.inventory.ItemStack c = a.card(t);
                return c != null ? c : b.card(t);
            }

            @Override
            public List<Component> saleLore(CargoTrip t) {
                List<Component> out = new java.util.ArrayList<>(a.saleLore(t));
                out.addAll(b.saleLore(t));
                return out;
            }

            @Override
            public void sealed(CargoTrip old, CargoTrip now) {
                a.sealed(old, now);
                b.sealed(old, now);
            }
        };
    }
}
