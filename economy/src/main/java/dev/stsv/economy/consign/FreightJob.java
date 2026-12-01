package dev.stsv.economy.consign;

import java.util.UUID;

/**
 * One server freight job (stsv_eco_freight, README "서버 화물"): the server's own 화물 상자 from a terminal to a dock for a
 * fare. Four a day; one a player a day. Mutable: the module changes it and saves it.
 */
public final class FreightJob {

    public enum Status {
        /** on the board */
        OPEN,
        /** in a carrier's sealed bed */
        TAKEN,
        /** delivered, paid */
        DONE,
        /** its day went by untaken (or an admin took it off) */
        EXPIRED
    }

    long id;
    final int day;
    final String cargo;
    final String terminal;
    final String dock;
    final long fare;
    final double straight;
    Status status;
    UUID carrier;
    long takenAt;
    long trip;
    long vehicle;
    long paid;

    public FreightJob(long id, int day, String cargo, String terminal, String dock, long fare, double straight, Status status, UUID carrier,
                      long takenAt, long trip, long vehicle, long paid) {
        this.id = id;
        this.day = day;
        this.cargo = cargo;
        this.terminal = terminal;
        this.dock = dock;
        this.fare = fare;
        this.straight = straight;
        this.status = status;
        this.carrier = carrier;
        this.takenAt = takenAt;
        this.trip = trip;
        this.vehicle = vehicle;
        this.paid = paid;
    }

    public long id() { return id; }
    public int day() { return day; }
    public String cargo() { return cargo; }
    public String terminal() { return terminal; }
    public String dock() { return dock; }
    public long fare() { return fare; }
    public double straight() { return straight; }
    public Status status() { return status; }
    public UUID carrier() { return carrier; }
    public long takenAt() { return takenAt; }
    public long trip() { return trip; }
    public long vehicle() { return vehicle; }
    public long paid() { return paid; }
}
