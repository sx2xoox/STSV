package dev.stsv.economy.contract;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One 계약 (README "계약"): a class (냉장 · 금고 · 위험물), the dock it goes to, its time (from taking it) and what it pays.
 * {@link Type#GOODS}: the taker's own goods of that class, bought at {@link #rate} of their shop base price (the
 * {@link #wanted} ones a little more). {@link Type#SERVER}: the server's crates, for a fixed {@link #fare}. On the board
 * while OPEN; taken for one truck (TAKEN); on its way once that truck left the terminal with it (RUNNING, its sealed
 * trip); over when delivered (DONE on time, LATE after its time) or called off. Mutable on the main thread;
 * ContractStore keeps it (the log too).
 */
public final class Contract {

    public enum Type { GOODS, SERVER }

    /** (EXPIRED · MISSED · FAILED: only in rows written before the rework of 2026-12, never set now) */
    public enum Status { OPEN, TAKEN, RUNNING, DONE, LATE, CANCELLED, EXPIRED, MISSED, FAILED }

    public long id;
    /** the economy day it was put on the board */
    public final int day;
    public final String kind;
    public final Type type;
    public final String dock;
    public final int minutes;
    /** GOODS: the share of the shop base price it pays (0.84) */
    public final double rate;
    /** SERVER: what the delivery pays */
    public final long fare;
    /** GOODS: the wanted goods' ids (paid a little more) */
    public final List<String> wanted;
    /** the precious-metal price it was drawn at (금고: already in its rate) */
    public final double metal;
    public Status status;
    public UUID taker;
    public String takerName;
    public long takenAt, deadline;
    /** the truck it was taken for (its name too, for the board), and its trip (CargoTrip id) while RUNNING (0: not left yet) */
    public long vehicle, trip;
    public String truck = "";
    /** GOODS: what the load was worth by the contract when it left (fixed from then on) */
    public long amount;
    /** the share more a 전문 driver hauling it adds (0: none, or driven by the taker) */
    public double bonus;
    /** SERVER: its crates are in the truck's bed (still to come out of it when the run is called off) */
    public boolean loaded;
    /** what the delivery paid */
    public long paid;
    public long ended;

    public Contract(long id, int day, String kind, Type type, String dock, int minutes, double rate, long fare, List<String> wanted, double metal,
                    Status status) {
        this.id = id;
        this.day = day;
        this.kind = kind;
        this.type = type;
        this.dock = dock;
        this.minutes = minutes;
        this.rate = rate;
        this.fare = fare;
        this.wanted = List.copyOf(wanted);
        this.metal = metal;
        this.status = status;
    }

    public boolean open() {
        return status == Status.OPEN;
    }

    /** Taken and not over (TAKEN, RUNNING). */
    public boolean held() {
        return status == Status.TAKEN || status == Status.RUNNING;
    }

    public boolean server() {
        return type == Type.SERVER;
    }

    /** Taken for a truck now: its time runs from here. */
    public void take(UUID who, String name, long truckId, String truckName, long now) {
        status = Status.TAKEN;
        taker = who;
        takerName = name;
        vehicle = truckId;
        truck = truckName == null ? "" : truckName;
        takenAt = now;
        deadline = now + minutes * 60_000L;
        trip = 0;
        amount = 0;
        bonus = 0;
    }

    /**
     * Given up before it left (or its time ran out in the terminal): back on the board as it is. What it pays, where it
     * goes and what it wants never change, so giving up is no way to draw another.
     */
    public void reopen() {
        status = Status.OPEN;
        taker = null;
        takerName = null;
        vehicle = trip = 0;
        truck = "";
        takenAt = deadline = 0;
        amount = 0;
        bonus = 0;
    }

    public String wantedCodes() {
        return String.join(",", wanted);
    }

    public static List<String> wanted(String codes) {
        List<String> out = new ArrayList<>();
        if (codes == null || codes.isBlank()) return out;
        for (String s : codes.split(",")) if (!s.isBlank()) out.add(s.trim());
        return out;
    }
}
