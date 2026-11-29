package dev.stsv.core.minigame.ability.kit;

import org.bukkit.entity.LivingEntity;

/**
 * One hit on its way through the match (see {@link Ability} for the order of the hooks). The "before" hooks may change
 * its amount or cancel it (a dodge, a shield); the "after" hooks only read it and only run for hits that landed.
 */
public final class Hit {

    /** Where a hit comes from: the weapon, a skill, the zone, anything else. */
    public enum Kind {
        /** a left click with the weapon (a swing or a bolt) */
        BASIC,
        /** the passive's own damage */
        PASSIVE,
        /** the right click */
        ACTIVE,
        /** the F key (fills nobody's gauge) */
        ULTIMATE,
        /** the shrinking zone */
        ZONE,
        /** fire, the void, anything without a skill */
        OTHER;

        public boolean skill() {
            return this == PASSIVE || this == ACTIVE || this == ULTIMATE;
        }
    }

    private final LivingEntity by, victim;
    private final Kind kind;
    private final boolean projectile;
    private double amount;
    private boolean cancelled;
    private String skill;

    public Hit(LivingEntity by, LivingEntity victim, double amount, Kind kind, boolean projectile, String skill) {
        this.by = by;
        this.victim = victim;
        this.amount = amount;
        this.kind = kind;
        this.projectile = projectile;
        this.skill = skill == null ? "" : skill;
    }

    /** Who hit (a player, or null for the zone and the like). */
    public LivingEntity by() {
        return by;
    }

    public LivingEntity victim() {
        return victim;
    }

    public double amount() {
        return amount;
    }

    public void amount(double v) {
        amount = Math.max(0, v);
    }

    public void multiply(double f) {
        amount(amount * f);
    }

    public Kind kind() {
        return kind;
    }

    /** A bolt, an arrow or a kit projectile (not a swing, not an area). */
    public boolean projectile() {
        return projectile;
    }

    public boolean cancelled() {
        return cancelled;
    }

    public void cancel() {
        cancelled = true;
    }

    /** The skill's name for the kill feed ("" for the weapon). */
    public String skill() {
        return skill;
    }

    public void skill(String s) {
        skill = s == null ? "" : s;
    }

    public boolean basic() {
        return kind == Kind.BASIC;
    }
}
