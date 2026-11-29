package dev.stsv.core.minigame.ability.kit;

import dev.stsv.core.minigame.ability.abilities.Blinker;
import dev.stsv.core.minigame.ability.abilities.Chrono;
import dev.stsv.core.minigame.ability.abilities.Cloner;
import dev.stsv.core.minigame.ability.abilities.Pyromancer;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Every ability's code, by its id (the file name of its contents/&lt;pack&gt;/abilities/&lt;id&gt;.yml). An ability is
 * playable when it is here AND has its file. Adding one = one line in {@link #CODE} (keep them in the plan's order:
 * docs/plans/능력자_대전_기획안.md) + its class + its file. Nothing else to touch.
 */
public final class Abilities {

    private static final Map<String, Supplier<Ability>> CODE = new LinkedHashMap<>();

    static {
        // ── 단순 ──
        CODE.put("pyro", Pyromancer::new);
        // ── 이동 ──
        CODE.put("blink", Blinker::new);
        // ── 제어 · 지형 ──
        CODE.put("chrono", Chrono::new);
        // ── 상황 · 심리전 ──
        CODE.put("clone", Cloner::new);
        // ── 화려함 ──
        // ── 환영 ──
        // the rest of the roster, one file per worker (abilities/RosterA..E)
        dev.stsv.core.minigame.ability.abilities.RosterA.into(CODE);
        dev.stsv.core.minigame.ability.abilities.RosterB.into(CODE);
        dev.stsv.core.minigame.ability.abilities.RosterC.into(CODE);
        dev.stsv.core.minigame.ability.abilities.RosterD.into(CODE);
        dev.stsv.core.minigame.ability.abilities.RosterE.into(CODE);
    }

    private Abilities() {}

    public static Map<String, Supplier<Ability>> all() {
        return Collections.unmodifiableMap(CODE);
    }

    public static boolean has(String id) {
        return CODE.containsKey(id);
    }

    /** A new instance for one player, or null if there is no code for that id. */
    public static Ability create(String id) {
        Supplier<Ability> s = CODE.get(id);
        return s == null ? null : s.get();
    }
}
