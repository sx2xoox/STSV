package dev.stsv.core.minigame.ability;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who hurt whom with what, for one match (no Bukkit types, unit-tested): every landed hit is written here, and an
 * elimination asks it for the kill (the last enemy who hurt the victim within {@link #CREDIT_TICKS}, so a fall into the
 * zone right after a fireball is still the fireball's), the assists (everyone else who hurt them in that time) and the
 * totals for the results screen.
 */
public final class Ledger {

    /** How long a hit still earns the kill. */
    public static final int CREDIT_TICKS = 200;

    /** One landed hit. by may be null (the zone, the void). skill: the skill's name for the kill feed ("" = basic attack). */
    public record Hit(UUID victim, UUID by, double amount, String skill, long tick) {}

    /** A kill: who earns it (null: nobody), with which skill, and who assisted. */
    public record Credit(UUID killer, String skill, List<UUID> assists) {}

    private final Map<UUID, List<Hit>> taken = new HashMap<>();
    private final Map<UUID, Double> dealt = new HashMap<>();
    private final Map<UUID, Double> received = new HashMap<>();

    public void hit(UUID victim, UUID by, double amount, String skill, long tick) {
        if (amount <= 0) return;
        List<Hit> l = taken.computeIfAbsent(victim, k -> new ArrayList<>());
        l.add(new Hit(victim, by, amount, skill == null ? "" : skill, tick));
        if (l.size() > 64) l.removeFirst();
        received.merge(victim, amount, Double::sum);
        if (by != null && !by.equals(victim)) dealt.merge(by, amount, Double::sum);
    }

    /** The kill of victim at tick now; finalBy/finalSkill: the hit that ended it (may be null, e.g. the zone). */
    public Credit credit(UUID victim, UUID finalBy, String finalSkill, long now) {
        UUID killer = finalBy != null && !finalBy.equals(victim) ? finalBy : null;
        String skill = killer != null ? finalSkill : null;
        List<Hit> l = taken.getOrDefault(victim, List.of());
        if (killer == null) {
            for (int i = l.size() - 1; i >= 0; i--) {
                Hit h = l.get(i);
                if (now - h.tick() > CREDIT_TICKS) break;
                if (h.by() != null && !h.by().equals(victim)) {
                    killer = h.by();
                    skill = h.skill();
                    break;
                }
            }
        }
        Set<UUID> assists = new LinkedHashSet<>();
        for (int i = l.size() - 1; i >= 0; i--) {
            Hit h = l.get(i);
            if (now - h.tick() > CREDIT_TICKS) break;
            if (h.by() != null && !h.by().equals(victim) && !h.by().equals(killer)) assists.add(h.by());
        }
        return new Credit(killer, skill == null ? "" : skill, List.copyOf(assists));
    }

    public double dealt(UUID who) {
        return dealt.getOrDefault(who, 0.0);
    }

    public double received(UUID who) {
        return received.getOrDefault(who, 0.0);
    }

    /** The last tick victim was hurt by another player, or Long.MIN_VALUE. */
    public long lastHurtByEnemy(UUID victim) {
        List<Hit> l = taken.getOrDefault(victim, List.of());
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).by() != null && !l.get(i).by().equals(victim)) return l.get(i).tick();
        return Long.MIN_VALUE;
    }
}
