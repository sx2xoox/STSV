package dev.stsv.core.minigame.ability.kit;

import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * A skill's look, recorded for tools/abilityfx/skill_preview.py: a caster standing at the origin facing +z, a few
 * dummies in front, and what was drawn (a {@link Vfx} call, or a short sequence of them at given ticks) into a
 * {@link FxRecorder}. {@link #record} plays it out and writes build/skillfx/&lt;name&gt;.json.
 *
 * <pre>
 * SkillScene.of("pyro_ult")
 *     .at(0, s -> Vfx.gather(s, SkillScene.EYE.add(SkillScene.LOOK, 1), pal, 1.5, 6))
 *     .at(6, s -> Vfx.explosion(s, SkillScene.dummy(1).up(1), pal, 3))
 *     .budget(Vfx.ULT_BUDGET)
 *     .record(40);                  // returns the recorder: assert on worst() etc.
 * </pre>
 *
 * Every action is drawn through one {@link Vfx#capped} sink when a budget is set, as a skill in the match would be.
 */
public final class SkillScene {

    /** The caster's feet, eyes, and where they look (level, +z). */
    public static final V CASTER = new V(0, 0, 0), EYE = new V(0, 1.62, 0), LOOK = new V(0, 0, 1);
    /** The dummies' feet by default: three in a loose row 5 to 7 blocks ahead. */
    public static final List<V> DUMMIES = List.of(new V(-2.2, 0, 6), new V(0.3, 0, 7), new V(2.6, 0, 5.5));

    private final String name;
    private final TreeMap<Integer, List<Consumer<Sink>>> actions = new TreeMap<>();
    private List<V> dummies = DUMMIES;
    private int budget;
    private double[] camera;
    private String title = "";

    private SkillScene(String name) {
        this.name = name;
    }

    public static SkillScene of(String name) {
        return new SkillScene(name);
    }

    /** Dummy i's feet (of the default row). */
    public static V dummy(int i) {
        return DUMMIES.get(i);
    }

    /** Dummy i's middle (where a hit lands). */
    public static V body(int i) {
        return DUMMIES.get(i).up(0.95);
    }

    /** Draws action at tick t (0: the cast). */
    public SkillScene at(int t, Consumer<Sink> action) {
        actions.computeIfAbsent(t, k -> new ArrayList<>()).add(action);
        return this;
    }

    public SkillScene dummies(V... feet) {
        this.dummies = List.of(feet);
        return this;
    }

    /** Every action drawn through one sink capped at perTick (0: uncapped). */
    public SkillScene budget(int perTick) {
        this.budget = perTick;
        return this;
    }

    /** A caption over the frames. */
    public SkillScene title(String title) {
        this.title = title;
        return this;
    }

    /** Where the preview's camera stands and looks (else a wide view from behind the caster's right shoulder). */
    public SkillScene camera(V eye, V target) {
        this.camera = new double[]{eye.x(), eye.y(), eye.z(), target.x(), target.y(), target.z()};
        return this;
    }

    /** Plays ticks ticks out and writes build/skillfx/&lt;name&gt;.json; the recorder (to assert on). */
    public FxRecorder record(int ticks) throws Exception {
        FxRecorder r = new FxRecorder();
        Sink s = budget > 0 ? Vfx.capped(r, budget) : r;
        for (int t = 0; t <= ticks; t++) {
            List<Consumer<Sink>> now = actions.get(t);
            if (now != null) for (Consumer<Sink> a : now) a.accept(s);
            if (t < ticks) r.advance();
        }
        write(r, ticks);
        return r;
    }

    private void write(FxRecorder r, int ticks) throws Exception {
        Path dir = Path.of("build/skillfx");
        Files.createDirectories(dir);
        StringBuilder sb = new StringBuilder();
        sb.append("{\"name\":\"").append(name).append("\",\"title\":\"").append(title.replace("\"", "'")).append('"');
        sb.append(",\"ticks\":").append(ticks).append(",\"worst\":").append(r.worst()).append(",\"budget\":").append(budget);
        sb.append(",\"caster\":[0,0,0],\"dummies\":[");
        for (int i = 0; i < dummies.size(); i++) {
            V d = dummies.get(i);
            sb.append(i > 0 ? "," : "").append(String.format(Locale.ROOT, "[%.2f,%.2f,%.2f]", d.x(), d.y(), d.z()));
        }
        sb.append(']');
        if (camera != null)
            sb.append(String.format(Locale.ROOT, ",\"camera\":[%.2f,%.2f,%.2f,%.2f,%.2f,%.2f]", camera[0], camera[1], camera[2], camera[3], camera[4], camera[5]));
        sb.append(",\"casts\":").append(actions.keySet());
        sb.append(",\"events\":[\n").append(String.join(",\n", r.events)).append("\n]}\n");
        Files.writeString(dir.resolve(name + ".json"), sb.toString());
    }
}
