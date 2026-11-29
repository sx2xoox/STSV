package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;

import java.util.Map;
import java.util.function.Supplier;

/**
 * One worker's share of the roster (meteor skyblade phoenix dragon illusion): its abilities register here, so parallel workers never edit the same
 * file. Abilities keeps the plan's order by id; this only supplies the code.
 */
public final class RosterE {

    private RosterE() {}

    public static void into(Map<String, Supplier<Ability>> code) {
    }
}
