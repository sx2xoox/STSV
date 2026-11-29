package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;

import java.util.Map;
import java.util.function.Supplier;

/**
 * One worker's share of the roster (farmer earth gravity guardian miner): its abilities register here, so parallel workers never edit the same
 * file. Abilities keeps the plan's order by id; this only supplies the code.
 */
public final class RosterC {

    private RosterC() {}

    public static void into(Map<String, Supplier<Ability>> code) {
        code.put("farmer", Farmer::new);
        code.put("earth", Earth::new);
        code.put("gravity", Gravity::new);
        code.put("guardian", Guardian::new);
        code.put("miner", Miner::new);
    }
}
