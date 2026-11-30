package dev.stsv.core.minigame.ability.kit;

import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.junit.jupiter.api.Test;

import static dev.stsv.core.minigame.ability.kit.SkillScene.EYE;
import static dev.stsv.core.minigame.ability.kit.SkillScene.LOOK;
import static dev.stsv.core.minigame.ability.kit.SkillScene.body;
import static dev.stsv.core.minigame.ability.kit.SkillScene.dummy;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every skill shape of {@link Vfx} drawn once into a scene (build/skillfx/toolkit_*.json, for
 * tools/abilityfx/skill_preview.py and its contact sheet), each kept within an active's budget, each drawing enough to
 * read, each over in the end (nothing left scheduled).
 */
class SkillFxToolkitTest {

    static final Palette FIRE = Palette.of(0xFF6A1F), SKY = Palette.of(0x5c9ded), VIOLET = Palette.of(0x9b5de5),
            JADE = Palette.of(0x2ec4a0), GOLD = Palette.of(0xF5C542), ROSE = Palette.of(0xFF6F91);

    private final java.util.List<String> wrong = new java.util.ArrayList<>();

    private void check(String name, FxRecorder r, int min) {
        if (r.worst() > Vfx.ACTIVE_BUDGET) wrong.add(name + ": " + r.worst() + " particles in one tick (budget " + Vfx.ACTIVE_BUDGET + ")");
        if (r.events.size() < min) wrong.add(name + ": draws too little (" + r.events.size() + ")");
        if (!r.idle()) wrong.add(name + ": still drawing after the scene");
    }

    @Test
    void everyShapeDrawsWithinAnActivesBudgetAndEnds() throws Exception {
        V mid = body(1);
        check("explosion", SkillScene.of("toolkit_explosion").title("explosion r3").at(0, s -> Vfx.explosion(s, mid.up(0.3), FIRE, 3)).record(40), 150);
        check("shockwave", SkillScene.of("toolkit_shockwave").title("shockwave r6").at(0, s -> Vfx.shockwave(s, new V(0, 0, 5), GOLD, 6, 8)).record(40), 150);
        check("beam", SkillScene.of("toolkit_beam").title("beam").at(0, s -> Vfx.beam(s, EYE.add(LOOK, 0.8).up(-0.3), mid, SKY, 0.6, 10)).record(40), 150);
        check("lightning", SkillScene.of("toolkit_lightning").title("lightning").camera(new V(-6, 4, -3), new V(0.3, 5, 6.5))
                .at(0, s -> Vfx.lightning(s, dummy(1), SKY, 12, 3)).at(6, s -> Vfx.lightning(s, dummy(0), SKY, 12, 2)).record(40), 120);
        check("pillar", SkillScene.of("toolkit_pillar").title("pillar").at(0, s -> Vfx.pillar(s, dummy(1), FIRE, 1.1, 6, 4)).record(40), 150);
        check("vortex", SkillScene.of("toolkit_vortex").title("vortex").at(0, s -> Vfx.vortex(s, dummy(1), JADE, 2.2, 5, 24)).record(40), 300);
        check("dome", SkillScene.of("toolkit_dome").title("dome").at(0, s -> Vfx.dome(s, new V(0, 0, 0), SKY, 2.6, 20, false)).record(40), 100);
        check("bubble", SkillScene.of("toolkit_bubble").title("bubble (full)").at(0, s -> Vfx.dome(s, body(1), VIOLET, 1.3, 20, true)).record(40), 100);
        check("aura", SkillScene.of("toolkit_aura").title("aura (follows)").at(0, s -> Vfx.aura(s, () -> new V(0, 0, 0), FIRE, 1.9, 30)).record(40), 150);
        check("dash", SkillScene.of("toolkit_dash").title("dash").at(0, s -> Vfx.dash(s, new V(-3, 0, 1), new V(3, 0, 6), VIOLET, 1.8)).record(40), 80);
        check("fall", SkillScene.of("toolkit_fall").title("fall + explosion").camera(new V(-8, 5, -4), new V(0, 4, 6))
                .at(0, s -> Vfx.fall(s, new V(-6, 16, 0), dummy(1), ROSE, 0.6, 10, () -> Vfx.explosion(s, dummy(1).up(0.5), ROSE, 2.5))).record(40), 200);
        check("rain", SkillScene.of("toolkit_rain").title("rain").at(0, s -> Vfx.rain(s, new V(0, 0, 6), SKY, 3.5, 7, 40, 20)).record(40), 150);
        check("breath", SkillScene.of("toolkit_breath").title("breath cone").at(0, s -> Vfx.breath(s, EYE.add(LOOK, 0.5).up(-0.2), new V(0, -0.12, 1), FIRE, 7, 0.32, 14)).record(40), 200);
        check("orbit", SkillScene.of("toolkit_orbit").title("orbit").at(0, s -> Vfx.orbit(s, () -> new V(0, 1.1, 0), GOLD, 1.1, 5, 30)).record(40), 150);
        check("sparkle", SkillScene.of("toolkit_sparkle").title("sparkle").at(0, s -> Vfx.sparkle(s, body(1), EYE, GOLD, 1.2, 10)).at(8, s -> Vfx.sparkle(s, body(0), EYE, ROSE, 1, 8)).record(40), 80);
        check("strike", SkillScene.of("toolkit_strike").title("strike p1 / p2").at(0, s -> Vfx.strike(s, body(0), EYE, VIOLET, 1)).at(8, s -> Vfx.strike(s, body(2), EYE, FIRE, 2)).record(40), 80);
        check("gather", SkillScene.of("toolkit_gather").title("gather -> pulse").at(0, s -> Vfx.gather(s, EYE.add(LOOK, 1.2), JADE, 1.6, 10))
                .at(10, s -> Vfx.pulse(s, EYE.add(LOOK, 1.2), LOOK, JADE, 3, 6)).record(40), 100);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void aCappedSinkSharesItsBudgetAcrossShapes() throws Exception {
        FxRecorder r = SkillScene.of("toolkit_ult_combo").title("ult combo (capped 120)").budget(Vfx.ULT_BUDGET)
                .at(0, s -> Vfx.gather(s, EYE.add(LOOK, 1), FIRE, 1.4, 6))
                .at(6, s -> {
                    Vfx.explosion(s, body(1), FIRE, 3);
                    Vfx.shockwave(s, dummy(1), FIRE, 7, 8);
                    Vfx.strike(s, body(0), body(1), FIRE, 2);
                    Vfx.strike(s, body(2), body(1), FIRE, 2);
                }).record(40);
        assertTrue(r.worst() <= Vfx.ULT_BUDGET, "capped: " + r.worst());
    }

    @Test
    void anAuraStopsWhenItsBodyIsGone() throws Exception {
        int[] left = {5};
        FxRecorder r = SkillScene.of("toolkit_aura_gone").at(0, s -> Vfx.aura(s, () -> left[0]-- > 0 ? new V(0, 0, 0) : null, FIRE, 1.8, 40)).record(41);
        assertTrue(r.perTick.keySet().stream().allMatch(t -> t < 5), "drew after the body was gone: " + r.perTick.keySet());
    }
}
