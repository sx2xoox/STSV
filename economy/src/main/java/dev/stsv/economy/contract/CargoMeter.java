package dev.stsv.economy.contract;

/**
 * A contract load's number on its way (README "계약": 신선 · 안정 · 보안; docs/plans/5세대_최종안.md 4.3): 1 = as loaded,
 * falling as it is driven. Pure (unit-tested), fed by the contract module every tick (안정) or second (신선).
 *
 * <ul>
 *   <li><b>신선</b> (냉장): −0.6% a minute driving, −1.2% a minute standing once it stood 5 minutes, × 1.5 in a hot biome,
 *       × 0.5 in a snowy one ({@link #fresh}).</li>
 *   <li><b>안정</b> (위험물): a hard brake (the speed down more than 6 blocks/s within a second) −2%, a bump −5%, a fall of more
 *       than 1.5 blocks −8%, over 12 blocks/s −0.5% a second ({@link #stable}).</li>
 *   <li><b>보안</b> (금고): checkpoints (ContractModule): skipped −20%, left mid-check −10%, far off the road −10% once ({@link #hit}).</li>
 * </ul>
 * A cut (냉장 전문 · 위험물 전문 riding along) takes that share off every loss.
 */
public final class CargoMeter {

    double value = 1;
    /** seconds standing still in a row (신선) */
    double standing;
    /** speeds of the last second (안정), the next slot, cooldowns (ticks), where a fall started (NaN: on the ground), ticks over speed */
    private final double[] speeds = new double[20];
    private int at, filled, brakeWait, bumpWait;
    private double fallFrom = Double.NaN;
    private int fast;

    public CargoMeter() {}

    public CargoMeter(double value) {
        this.value = Math.clamp(value, 0, 1);
    }

    public double value() {
        return value;
    }

    /** Takes a share off (a loss of 0.05 = 5 points), less the cut. */
    public void hit(double loss, double cut) {
        value = Math.max(0, value - Math.max(0, loss) * (1 - Math.clamp(cut, 0, 1)));
    }

    public void hit(double loss) {
        hit(loss, 0);
    }

    /**
     * 신선 for seconds: moving or standing (standing loses only after standing-after seconds in a row), biome its factor
     * (1 = mild), cut the 냉장 전문's share.
     */
    public void fresh(ContractSpec.Fresh f, double seconds, boolean moving, double biome, double cut) {
        double perMinute;
        if (moving) {
            standing = 0;
            perMinute = f.driving();
        } else {
            standing += seconds;
            perMinute = standing > f.standingAfter() ? f.standing() : 0;
        }
        hit(perMinute * seconds / 60.0 * biome, cut);
    }

    /** A biome's factor on 신선 (its key's path: "desert"). */
    public static double biome(ContractSpec.Fresh f, String biome) {
        if (biome == null) return 1;
        if (f.hotBiomes().contains(biome)) return f.hot();
        if (f.coldBiomes().contains(biome)) return f.cold();
        return 1;
    }

    /**
     * 안정 for one tick: the speed now (blocks/s), bumped into something this tick, on the ground, its height, the 위험물
     * 전문's cut. Returns the loss this tick (0 = none), for the actionbar's flash.
     */
    public double stable(ContractSpec.Stable s, double speed, boolean bumped, boolean onGround, double y, double cut) {
        double before = value;
        double abs = Math.abs(speed);
        // a hard brake: down more than brake-drop within the last second (a stop from the speed it had)
        double oldest = filled < speeds.length ? speeds[0] : speeds[at];
        if (brakeWait > 0) brakeWait--;
        if (bumpWait > 0) bumpWait--;
        if (filled > 0 && oldest - abs > s.brakeDrop() && brakeWait == 0) {
            hit(s.brake(), cut);
            brakeWait = s.cooldown();
        }
        speeds[at] = abs;
        at = (at + 1) % speeds.length;
        filled = Math.min(speeds.length, filled + 1);
        if (bumped && bumpWait == 0) {
            hit(s.bump(), cut);
            bumpWait = s.cooldown();
        }
        // a fall: from where it left the ground to where it lands
        if (!onGround) {
            if (Double.isNaN(fallFrom) || y > fallFrom) fallFrom = y;
        } else if (!Double.isNaN(fallFrom)) {
            if (fallFrom - y > s.fallBlocks()) hit(s.fall(), cut);
            fallFrom = Double.NaN;
        }
        // speeding: every second over
        if (abs > s.speeding()) {
            if (++fast >= 20) {
                fast = 0;
                hit(s.speed(), cut);
            }
        } else {
            fast = 0;
        }
        return before - value;
    }

    /** "❄ 97%", "⚗ 안정 94%", "🔒 보안 100%" (the number rounded down). */
    public static String bar(String kind, double v) {
        int pct = (int) Math.floor(Math.clamp(v, 0, 1) * 100 + 1e-9);
        return switch (kind) {
            case "cold" -> "❄ " + pct + "%";
            case "vault" -> "🔒 보안 " + pct + "%";
            default -> "⚗ 안정 " + pct + "%";
        };
    }
}
