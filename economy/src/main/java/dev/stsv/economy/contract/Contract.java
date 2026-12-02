package dev.stsv.economy.contract;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * One 계약 on the terminal's board (README "계약"): a class (냉장 · 금고 · 위험물), a target value of that class's goods, the dock
 * they go to, its time (from taking it), 1 ~ 2 wanted goods. Taken by one player; on its way once a load of theirs is sealed
 * for its dock in a trailer of its class (its trip); then its cargo number falls as it goes ({@link CargoMeter}). Mutable
 * on the main thread; ContractStore keeps it (the log too).
 */
public final class Contract {

    public enum Status { OPEN, TAKEN, RUNNING, DONE, MISSED, FAILED, EXPIRED, CANCELLED }

    public long id;
    public final int day;
    public final String kind;
    public final long target;
    public final String dock;
    public final int minutes;
    /** the wanted goods' ids */
    public final List<String> wanted;
    public Status status;
    public UUID taker;
    public String takerName;
    public long takenAt, deadline;
    /** its trip (CargoTrip id) and vehicle while RUNNING (0: none yet) */
    public long trip, vehicle;
    /** the cargo number (0 .. 1) */
    public double condition = 1;
    /** a night run (금고: more pay, one more checkpoint), the precious-metal price when it left, a driver hauls it */
    public boolean night, driver;
    public double metal = 1;
    /** the checkpoints: "along:inspect:state;..." (금고) */
    public String checkpoints = "";
    /** escorts counted at delivery (금고) and what the delivery paid on top of the dock (may be negative) */
    public int escorts;
    public long delta;
    public long ended;

    public Contract(long id, int day, String kind, long target, String dock, int minutes, List<String> wanted, Status status) {
        this.id = id;
        this.day = day;
        this.kind = kind;
        this.target = target;
        this.dock = dock;
        this.minutes = minutes;
        this.wanted = List.copyOf(wanted);
        this.status = status;
    }

    public boolean open() {
        return status == Status.OPEN;
    }

    /** Taken and not over (TAKEN, RUNNING). */
    public boolean held() {
        return status == Status.TAKEN || status == Status.RUNNING;
    }

    public boolean over() {
        return !open() && !held();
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

    // ---- checkpoints (금고)

    public enum Cp { WAIT, PASSED, SKIPPED, LEFT }

    /** One checkpoint: where it stands along the way (blocks), whether it inspects the load, how it went. */
    public record Checkpoint(double along, boolean inspect, Cp state) {
        public Checkpoint with(Cp s) {
            return new Checkpoint(along, inspect, s);
        }
    }

    public List<Checkpoint> checkpoints() {
        List<Checkpoint> out = new ArrayList<>();
        if (checkpoints == null || checkpoints.isBlank()) return out;
        for (String p : checkpoints.split(";")) {
            String[] f = p.split(":");
            if (f.length != 3) continue;
            try {
                out.add(new Checkpoint(Double.parseDouble(f[0]), "1".equals(f[1]), Cp.valueOf(f[2])));
            } catch (IllegalArgumentException e) {
                // a broken entry is left out
            }
        }
        return out;
    }

    public void checkpoints(List<Checkpoint> cps) {
        StringBuilder b = new StringBuilder();
        for (Checkpoint c : cps) {
            if (!b.isEmpty()) b.append(';');
            b.append(String.format(Locale.ROOT, "%.1f:%s:%s", c.along(), c.inspect() ? "1" : "0", c.state().name()));
        }
        checkpoints = b.toString();
    }
}
