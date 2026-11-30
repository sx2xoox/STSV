package dev.stsv.core.minigame.ability.kit;

import dev.stsv.core.minigame.ability.kit.BasicFx.Pose;
import dev.stsv.core.minigame.ability.kit.BasicFx.Style;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer;
import dev.stsv.core.minigame.ability.kit.stage.StageScene;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The basic attack's look, recorded: every style played out (a melee three-hit combo on a dummy, two bolts into it)
 * through a real stage player into a recorder instead of a world. It checks the display budgets and the few particles
 * left as garnish, and writes each scene to build/stagefx/basic_&lt;style&gt;.json, from which
 * tools/abilityfx/stage_preview.py draws GIFs and a contact sheet.
 */
class BasicFxPreviewTest {

    /** Particles a tick a player's basic attack may still spawn as garnish (count-weighted), at the worst tick. */
    static final int PARTICLES = 16;
    /** Which ability shows each style in the preview. */
    static final Map<Style, String> SHOWN = new LinkedHashMap<>();

    static {
        SHOWN.put(Style.SLASH, "skyblade");
        SHOWN.put(Style.THRUST, "thunder");
        SHOWN.put(Style.SMASH, "smith");
        SHOWN.put(Style.FIST, "earth");
        SHOWN.put(Style.FLAME, "pyro");
        SHOWN.put(Style.SHARD, "frost");
        SHOWN.put(Style.ARROW, "archer");
        SHOWN.put(Style.CARD, "gambler");
        SHOWN.put(Style.GUST, "wind");
        SHOWN.put(Style.STAR, "meteor");
        SHOWN.put(Style.VOID, "gravity");
        SHOWN.put(Style.SPIRIT, "illusion");
        SHOWN.put(Style.MASK, "disguise");
        SHOWN.put(Style.DRAGON, "dragon");
    }

    static final V EYE = new V(0, 1.62, 0), LOOK = new V(0, -0.08, 1).norm(), VICTIM = new V(0, 0.99, 2.7), FAR = new V(0.4, 0.99, 8);

    /** What one played scene left behind. */
    record Played(StageScene scene, FxRecorder sink) {}

    /** Full swings at the given ticks (the server's order: the hit, then the swing's arm), a dummy struck by each. */
    static Played melee(String name, BasicFx fx, int[] at, double charge, boolean hits) {
        FxRecorder sink = new FxRecorder();
        Pose pose = new Pose(EYE, LOOK, 0);
        StageScene sc = new StageScene(name).ticks(at[at.length - 1] + 34).dummy(new V(0, 0, 2.7));
        for (int t = 0; t < at[at.length - 1] + 34; t++) {
            int tick = t;
            boolean swing = false;
            for (int s : at) swing |= s == t;
            boolean sw = swing;
            sc.at(t, st -> {
                if (sw) {
                    if (hits) fx.hit(sink, () -> st.cast(StageScene.OWNER, Limits.Tier.BASIC), pose, VICTIM, charge, tick, false);
                    fx.swing(sink, () -> st.cast(StageScene.OWNER, Limits.Tier.BASIC), pose, charge, tick);
                }
                sink.advance();
            });
        }
        return new Played(sc.record(), sink);
    }

    /** Two bolts flying into the far dummy. */
    static Played bolts(String name, BasicFx fx, double speed, double range) {
        FxRecorder sink = new FxRecorder();
        Pose pose = new Pose(EYE, FAR.sub(EYE).norm(), 0);
        StageScene sc = new StageScene(name).ticks(44).dummy(new V(FAR.x(), 0, FAR.z())).camera(-4.6, 2.6, 0.2, 0.6, 1.0, 5.0);
        List<double[]> flying = new ArrayList<>();
        List<BasicFx.Shot> shots = new ArrayList<>();
        for (int t = 0; t < 44; t++) {
            int tick = t;
            sc.at(t, st -> {
                if (tick == 2 || tick == 16) {
                    shots.add(fx.shot(sink, () -> st.cast(StageScene.OWNER, Limits.Tier.BASIC), pose, (int) Math.ceil(range / speed)));
                    V from = EYE.add(pose.look(), 0.4).up(-0.15);
                    V dir = FAR.sub(from).norm();
                    flying.add(new double[]{from.x(), from.y(), from.z(), dir.x(), dir.y(), dir.z(), 1});
                }
                for (int i = 0; i < flying.size(); i++) {
                    double[] f = flying.get(i);
                    if (f[6] == 0) continue;
                    V dir = new V(f[3], f[4], f[5]);
                    V at = new V(f[0], f[1], f[2]).add(dir, speed);
                    f[0] = at.x();
                    f[1] = at.y();
                    f[2] = at.z();
                    if (at.z() >= FAR.z() - 0.65) {
                        f[6] = 0;
                        at = FAR.add(dir, -0.65);
                        fx.hit(sink, () -> st.cast(StageScene.OWNER, Limits.Tier.BASIC), pose, FAR, 1, tick, true);
                        shots.get(i).end(sink, at, dir);
                    } else shots.get(i).fly(sink, at, dir);
                }
                sink.advance();
            });
        }
        return new Played(sc.record(), sink);
    }

    static BasicFx fx(AbilitySpec spec) {
        return new BasicFx(spec);
    }

    @Test
    void everyStyleStaysWithinItsBudgetsAndIsWrittenForThePreview() throws Exception {
        Limits lim = Limits.DEFAULT;
        for (Map.Entry<Style, String> e : SHOWN.entrySet()) {
            Style style = e.getKey();
            AbilitySpec spec = StageScene.spec(e.getValue());
            assertEquals(style, spec.weapon().fx(), e.getValue() + " should show " + style);
            String name = "basic_" + style.name().toLowerCase(Locale.ROOT);
            Played p = style.melee() ? melee(name, fx(spec), new int[]{2, 16, 30}, 1, true)
                    : bolts(name, fx(spec), spec.weapon().boltSpeed(), spec.weapon().range());
            p.scene().write();
            int attacks = style.melee() ? 3 : 2;
            assertTrue(p.scene().rec.spawned() >= attacks * 4, style + ": draws too little (" + p.scene().rec.spawned() + " displays)");
            // an attack is one cast for its swing and its hit (a bolt: its flight, and one more for the burst in a body)
            assertTrue(p.scene().rec.spawned() <= attacks * lim.basic() * (style.melee() ? 1 : 2), style + ": " + p.scene().rec.spawned() + " displays");
            assertTrue(p.scene().rec.peak() <= lim.basic() * 2, style + ": " + p.scene().rec.peak() + " displays at once");
            assertEquals(0, p.scene().rec.live(), style + ": displays left behind");
            assertEquals(0, p.scene().player.liveTotal(), style + ": the player still counts displays");
            int worst = p.sink().perTick.values().stream().mapToInt(Integer::intValue).max().orElse(0);
            assertTrue(worst <= PARTICLES, style + ": " + worst + " particles in one tick (garnish only: " + PARTICLES + ")");
            // packets: a display is spawned, then told a handful of keyframes, never one a tick
            assertTrue(p.scene().rec.packets() <= p.scene().rec.spawned() * 9, style + ": " + p.scene().rec.packets() + " packets for "
                    + p.scene().rec.spawned() + " displays");
        }
    }

    @Test
    void theFinisherIsBiggerAndSpammingStaysFaint() {
        Vfx.Palette pal = Vfx.Palette.of(0x5c9ded);
        for (Style style : new Style[]{Style.SLASH, Style.THRUST, Style.SMASH, Style.FIST}) {
            int one = melee("x", new BasicFx(style, pal, 3, null), new int[]{0}, 1, true).scene().rec.spawned();
            int three = melee("x", new BasicFx(style, pal, 3, null), new int[]{0, 14, 28}, 1, true).scene().rec.spawned();
            assertTrue(three - 2 * one > one, style + ": the finisher (" + (three - 2 * one) + ") is not bigger than a plain hit (" + one + ")");
            // clicking every 2 ticks with a weapon that charges in ~17: one thin arc a click, nothing more
            int[] spam = new int[10];
            for (int i = 0; i < spam.length; i++) spam[i] = i * 2;
            Played p = melee("x", new BasicFx(style, pal, 3, null), spam, 0.1, true);
            assertTrue(p.scene().rec.spawned() <= spam.length * 2, style + ": spamming draws " + p.scene().rec.spawned() + " displays");
            assertTrue(p.scene().rec.peak() <= 6, style + ": spamming shows " + p.scene().rec.peak() + " displays at once");
        }
    }

    @Test
    void aBrokenComboStartsAgain() {
        Vfx.Palette pal = Vfx.Palette.of(0x5c9ded);
        BasicFx fx = new BasicFx(Style.SLASH, pal, 3, null);
        StagePlayer st = new StagePlayer(new dev.stsv.core.minigame.ability.kit.stage.StageRecorder(), Limits.DEFAULT);
        FxRecorder sink = new FxRecorder();
        Pose pose = new Pose(EYE, LOOK, 0);
        assertEquals(1, fx.swing(sink, () -> st.cast(StageScene.OWNER, Limits.Tier.BASIC), pose, 1, 0).step());
        assertEquals(2, fx.swing(sink, () -> st.cast(StageScene.OWNER, Limits.Tier.BASIC), pose, 1, 14).step());
        assertEquals(3, fx.swing(sink, () -> st.cast(StageScene.OWNER, Limits.Tier.BASIC), pose, 1, 28).step());
        assertEquals(1, fx.swing(sink, () -> st.cast(StageScene.OWNER, Limits.Tier.BASIC), pose, 1, 42).step());
        assertEquals(1, fx.swing(sink, () -> st.cast(StageScene.OWNER, Limits.Tier.BASIC), pose, 1, 42 + BasicFx.COMBO_GAP + 1).step());
        assertEquals(0, fx.swing(sink, () -> st.cast(StageScene.OWNER, Limits.Tier.BASIC), pose, 0.3, 200).step());
    }
}
