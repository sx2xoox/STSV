package dev.stsv.economy.contract;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The contracts not over, as the module holds them (README "계약"): the board's open ones (shared by everyone) and the
 * ones taken for a truck. Its rules: a truck holds one contract at a time; taking one leaves a gap the module fills
 * ({@link #need}: up to the count that stays open, never beyond); one given up before it left goes back on the board as
 * it is, so the class may show one more than usual for a while and no new one is drawn until it is under its count again.
 * No Bukkit types (unit-tested).
 */
public final class ContractBoard {

    private final Map<Long, Contract> contracts = new LinkedHashMap<>();
    /** new contracts on their way into the database, by class: counted as open already (never drawn twice) */
    private final Map<String, Integer> coming = new HashMap<>();

    public void put(Contract c) {
        contracts.put(c.id, c);
    }

    public Contract get(long id) {
        return contracts.get(id);
    }

    public void remove(long id) {
        contracts.remove(id);
    }

    public void clear() {
        contracts.clear();
        coming.clear();
    }

    public Collection<Contract> all() {
        return contracts.values();
    }

    /** The open contracts of a class, oldest first. */
    public List<Contract> open(String kind) {
        List<Contract> out = new ArrayList<>();
        for (Contract c : contracts.values()) if (c.open() && c.kind.equals(kind)) out.add(c);
        return out;
    }

    /** A contract of this class is being stored (+1) or was (-1). */
    public void coming(String kind, int by) {
        coming.merge(kind, by, Integer::sum);
    }

    /** How many new contracts of a class are to be drawn now so that `want` are open. */
    public int need(String kind, int want) {
        return ContractMath.missing(open(kind).size() + Math.max(0, coming.getOrDefault(kind, 0)), want);
    }

    /** The contract a truck holds (TAKEN or RUNNING), or null. */
    public Contract ofTruck(long vehicle) {
        if (vehicle <= 0) return null;
        for (Contract c : contracts.values()) if (c.held() && c.vehicle == vehicle) return c;
        return null;
    }

    /** The contract on a trip (RUNNING), or null. */
    public Contract onTrip(long trip) {
        if (trip <= 0) return null;
        for (Contract c : contracts.values()) if (c.status == Contract.Status.RUNNING && c.trip == trip) return c;
        return null;
    }

    /** The contracts a player holds, oldest first. */
    public List<Contract> heldBy(UUID u) {
        List<Contract> out = new ArrayList<>();
        for (Contract c : contracts.values()) if (c.held() && u.equals(c.taker)) out.add(c);
        return out;
    }

    /** Why a contract may not be taken for a truck. */
    public enum Refusal { GONE, TRUCK_BUSY }

    /** Takes an open contract for a truck: null = taken (its time runs from now), else why not. */
    public Refusal take(Contract c, UUID who, String name, long vehicle, String truck, long now) {
        if (c == null || !c.open() || contracts.get(c.id) != c) return Refusal.GONE;
        if (ofTruck(vehicle) != null) return Refusal.TRUCK_BUSY;
        c.take(who, name, vehicle, truck, now);
        return null;
    }

    /** Gives a contract that has not left up: back on the board as it is. false: it is on its way (or not held). */
    public boolean giveUp(Contract c) {
        if (c == null || c.status != Contract.Status.TAKEN || contracts.get(c.id) != c) return false;
        c.reopen();
        return true;
    }
}
