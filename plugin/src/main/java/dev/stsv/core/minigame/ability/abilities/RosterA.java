package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;

import java.util.Map;
import java.util.function.Supplier;

/**
 * One worker's share of the roster (frost thunder smith archer venom bomber): its abilities register here, so parallel workers never edit the same
 * file. Abilities keeps the plan's order by id; this only supplies the code.
 */
public final class RosterA {

    private RosterA() {}

    public static void into(Map<String, Supplier<Ability>> code) {
        code.put("frost", Frost::new);
        code.put("thunder", Thunder::new);
        code.put("smith", Smith::new);
        code.put("archer", Archer::new);
        code.put("venom", Venom::new);
        code.put("bomber", Bomber::new);
    }
}
