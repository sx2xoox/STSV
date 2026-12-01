package dev.stsv.economy.driver;

import java.util.UUID;

/**
 * One run a driver makes with an owner's vehicle (stsv_eco_driver_run): kind "dock" = a sealed load to its dock (later:
 * consignments, server freight). It sells at {@code sell} (half way) and is back at {@code eta}; both by the wall clock,
 * so a run goes on while its owner is away and over a restart.
 *
 * @param trip    the sealed trip (stsv_eco_cargo_trip id) it sells
 * @param ratio   the driver's share when it left (what the owner gets of the dock's pay, before a lucky bonus)
 * @param time    the time multiplier of this run (against driving it yourself)
 * @param paid    what the owner got (0 until sold)
 * @param books   the 교본 the driver brought back
 */
public record DriverRun(long id, UUID owner, long driver, long vehicle, String item, int generation, String kind, String terminal, String dock,
                        long trip, double straight, long started, long sell, long eta, double ratio, double time, Status status, long paid,
                        int books) {

    public enum Status {
        /** on its way out: sells at {@code sell} */
        RUNNING,
        /** sold, driving back: home at {@code eta} */
        ARRIVED,
        /** back at the terminal, done */
        RETURNED,
        /** nothing sold (the dock or the load was gone): the vehicle put back with its load */
        FAILED;

        public boolean open() {
            return this == RUNNING || this == ARRIVED;
        }
    }

    public DriverRun withId(long newId) {
        return new DriverRun(newId, owner, driver, vehicle, item, generation, kind, terminal, dock, trip, straight, started, sell, eta, ratio, time,
                status, paid, books);
    }

    public DriverRun sold(long paidNow, int booksNow) {
        return new DriverRun(id, owner, driver, vehicle, item, generation, kind, terminal, dock, trip, straight, started, sell, eta, ratio, time,
                Status.ARRIVED, paidNow, booksNow);
    }

    public DriverRun ended(Status s) {
        return new DriverRun(id, owner, driver, vehicle, item, generation, kind, terminal, dock, trip, straight, started, sell, eta, ratio, time,
                s, paid, books);
    }

    /** The same run due now (an admin's 끝내기): it sells and comes back on the next look. */
    public DriverRun dueNow(long now) {
        return new DriverRun(id, owner, driver, vehicle, item, generation, kind, terminal, dock, trip, straight, started, Math.min(sell, now),
                Math.min(eta, now), ratio, time, status, paid, books);
    }

    /** What is next and when: the sale while running, the return after. */
    public long nextAt() {
        return status == Status.RUNNING ? sell : eta;
    }

    /** The sale time of a run: half of its length. */
    public static long sellAt(long started, long eta) {
        return started + (eta - started) / 2;
    }
}
