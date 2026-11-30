package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.FxRecorder;
import dev.stsv.core.minigame.ability.kit.SkillScene;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static dev.stsv.core.minigame.ability.kit.SkillScene.CASTER;
import static dev.stsv.core.minigame.ability.kit.SkillScene.EYE;
import static dev.stsv.core.minigame.ability.kit.SkillScene.LOOK;
import static dev.stsv.core.minigame.ability.kit.SkillScene.body;
import static dev.stsv.core.minigame.ability.kit.SkillScene.dummy;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The skill looks of gambler, disguise, curse, mirror, vampire, meteor, skyblade, phoenix, dragon and illusion, drawn
 * as the match draws them (the abilities' own static look methods, at their params' timings) into scenes for
 * tools/abilityfx/skill_preview.py (build/skillfx/&lt;id&gt;_active.json, &lt;id&gt;_ult.json); each kept within its
 * budget and over in the end. Display-entity models (die, cards, masks, props, mirror panes and shards, the meteor's
 * rock, swords, wings, dragons, clones) are not drawn here.
 */
class SkillLooks3Test {

    static final V HIGH = new V(3, 8, -9), AIM = new V(0, 0.5, 2);
    private final List<String> wrong = new ArrayList<>();

    private void check(String name, FxRecorder r, int budget) {
        if (r.worst() > budget) wrong.add(name + ": " + r.worst() + " in one tick (budget " + budget + ")");
        if (!r.idle()) wrong.add(name + ": still drawing after the scene");
        System.out.println("[skillfx] " + name + " peak " + r.worst() + " events " + r.events.size());
    }

    private void done() {
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void meteor() throws Exception {
        Palette p = SkillLooks1Test.pal("meteor");
        V tip = EYE.add(LOOK, 0.9).up(0.45), g = dummy(1);
        check("meteor_active", SkillScene.of("meteor_active").title("meteor active: falling star (+ mark nova at 22)").camera(new V(-7, 5, -4), new V(0.3, 3, 6))
                .budget(Vfx.ACTIVE_BUDGET)
                .at(0, s -> Vfx.gather(s, tip, p, 0.8, 4))
                .at(0, s -> Meteor.star(s, Meteor.sky(g, CASTER, false), g, p, 2.5, 8, false, null))
                .at(20, s -> Meteor.thread(s, tip, dummy(2).up(2.4), p, 3))
                .at(25, s -> Meteor.nova(s, dummy(2).up(2.4), body(2), EYE, p)).record(60), Vfx.ACTIVE_BUDGET);
        check("meteor_ult", SkillScene.of("meteor_ult").title("meteor ult: great star").camera(new V(-9, 6, -5), new V(0.3, 3, 7)).budget(Vfx.ULT_BUDGET)
                .at(0, s -> Vfx.pulse(s, tip, V.UP, p, 1.2, 4))
                .at(0, s -> Meteor.star(s, Meteor.sky(g, CASTER, true), g, p, 5, 10, true, null)).record(60), Vfx.ULT_BUDGET);
        done();
    }
}
