package dev.stsv.economy.consign;

import java.util.UUID;

/**
 * One consignment (stsv_eco_consign, README "위탁 운송"): goods its owner left at a terminal's 화물 창고 (held there, in
 * escrow) for someone else to haul to a dock and sell. Mutable: the module changes it and saves it.
 *
 * @see Status
 */
public final class Consignment {

    public enum Mode {
        /** only someone driving it themselves */
        MANUAL,
        /** a driver too, when their 받는 비율 is at least the owner's minimum */
        AUTO
    }

    public enum Status {
        /** on the board, waiting */
        OPEN,
        /** taken: in a carrier's sealed bed, on its way */
        TAKEN,
        /** sold, paid */
        DONE,
        /** back to its owner (cancelled, nobody took it in time) */
        RETURNED;

        public boolean open() {
            return this == OPEN || this == TAKEN;
        }
    }

    long id;
    final UUID owner;
    final String ownerName;
    /** the goods (Paper's item bytes of the stacks) */
    final byte[] items;
    final String summary;
    /** their base value (the shop's base price: what the 2만 ~ 60만 bound is about) */
    final long base;
    final Mode mode;
    final int minRatio;
    final int fee;
    /** the dock it must go to; null = any */
    final String dock;
    final String terminal;
    final long created;
    /** a hash of the owner's address when they left it (not the address): the same address may not take it */
    final String ip;
    Status status;
    UUID carrier;
    long takenAt;
    long trip;
    long vehicle;
    long paid;

    public Consignment(long id, UUID owner, String ownerName, byte[] items, String summary, long base, Mode mode, int minRatio, int fee, String dock,
                       String terminal, long created, String ip, Status status, UUID carrier, long takenAt, long trip, long vehicle, long paid) {
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName;
        this.items = items;
        this.summary = summary;
        this.base = base;
        this.mode = mode;
        this.minRatio = minRatio;
        this.fee = fee;
        this.dock = dock;
        this.terminal = terminal;
        this.created = created;
        this.ip = ip;
        this.status = status;
        this.carrier = carrier;
        this.takenAt = takenAt;
        this.trip = trip;
        this.vehicle = vehicle;
        this.paid = paid;
    }

    public long id() { return id; }
    public UUID owner() { return owner; }
    public String ownerName() { return ownerName; }
    public byte[] items() { return items; }
    public String summary() { return summary; }
    public long base() { return base; }
    public Mode mode() { return mode; }
    public int minRatio() { return minRatio; }
    public int fee() { return fee; }
    public String dock() { return dock; }
    public String terminal() { return terminal; }
    public long created() { return created; }
    public String ip() { return ip; }
    public Status status() { return status; }
    public UUID carrier() { return carrier; }
    public long takenAt() { return takenAt; }
    public long trip() { return trip; }
    public long vehicle() { return vehicle; }
    public long paid() { return paid; }

    public boolean auto() {
        return mode == Mode.AUTO;
    }
}
