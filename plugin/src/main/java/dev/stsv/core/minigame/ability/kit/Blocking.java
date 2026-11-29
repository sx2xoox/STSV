package dev.stsv.core.minigame.ability.kit;

import org.bukkit.entity.LivingEntity;

/**
 * An ability that can swallow a whole hit (a shield that took all of it, so the hit never lands): an attacker that
 * pierces defences (광부's 갱도 감각) asks it, a tick later, whether that is what happened to its hit, and not a dodge.
 * A hit only made smaller lands and needs none of this (the attacker sees its amount in dealt).
 */
public interface Blocking {

    /** Did this ability swallow, at tick, a whole hit by by? */
    boolean blocked(LivingEntity by, long tick);
}
