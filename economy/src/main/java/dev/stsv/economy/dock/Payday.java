package dev.stsv.economy.dock;

/**
 * What a 하역 sale pays and why (the sale's receipt): the value sealed at inspection (약속), × the dock's road (국도
 * roads.characters.&lt;id&gt;.dock-pay), then × (1 + the seller's 장신구 dock_bonus). Each step rounds, as the payment does.
 * Pure (unit-tested).
 */
public record Payday(long promised, double roadRate, long road, double bonusRate, long bonus) {

    /** The pay for a load promised at `promised`, on a road paying × roadMultiplier, with a 장신구 bonus (a fraction). */
    public static Payday of(long promised, double roadMultiplier, double bonusRate) {
        long afterRoad = Math.round(promised * roadMultiplier);
        long total = Math.round(afterRoad * (1 + bonusRate));
        return new Payday(promised, roadMultiplier - 1, afterRoad - promised, bonusRate, total - afterRoad);
    }

    public long total() {
        return promised + road + bonus;
    }

    /** Whether anything was added to (or taken off) the promise. */
    public boolean extra() {
        return road != 0 || bonus != 0;
    }

    /** "+10%", "-5%": a rate as a signed whole percent. */
    public static String percent(double rate) {
        long pct = Math.round(rate * 100);
        return (pct >= 0 ? "+" : "") + pct + "%";
    }

    /** "+12,000", "-3,000". */
    public static String signed(long g) {
        return (g >= 0 ? "+" : "-") + String.format("%,d", Math.abs(g));
    }
}
