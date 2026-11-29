package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;

import java.util.Map;
import java.util.function.Supplier;

/**
 * One worker's share of the roster (angler courier wind shadow builder): its abilities register here, so parallel workers never edit the same
 * file. Abilities keeps the plan's order by id; this only supplies the code.
 */
public final class RosterB {

    private RosterB() {}

    public static void into(Map<String, Supplier<Ability>> code) {
        code.put("angler", Angler::new);
        code.put("courier", Courier::new);
        code.put("wind", Wind::new);
        code.put("shadow", Shadow::new);
        code.put("builder", Builder::new);
    }
}
