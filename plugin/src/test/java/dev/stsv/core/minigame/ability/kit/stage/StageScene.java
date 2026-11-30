package dev.stsv.core.minigame.ability.kit.stage;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.stsv.core.minigame.ability.kit.AbilitySpec;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.pack.BBModelConverter;
import dev.stsv.core.pack.FaceReducer;
import dev.stsv.core.pack.ModelOptimizer;
import org.bukkit.configuration.file.YamlConfiguration;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * A scene for the stage engine's preview: a caster at the origin facing +z, dummies, a camera, and what is played when.
 * {@link #record()} runs a real {@link StagePlayer} into a {@link StageRecorder} tick by tick and
 * {@link #write()} saves build/stagefx/&lt;name&gt;.json (and the item models it used, converted exactly as the pack
 * builder converts them, into build/stagefx/models.json) for tools/abilityfx/stage_preview.py.
 */
public final class StageScene {

    public static final UUID OWNER = new UUID(7, 7);
    public static final Path OUT = Path.of("build/stagefx");
    public static final Path CONTENT = Path.of(System.getProperty("stsv.content")).resolve("stsv");
    public static final V EYE = new V(0, 1.62, 0), LOOK = new V(0, 0, 1);
    private static final Set<String> MODELS = new TreeSet<>();

    private final String name;
    private int ticks = 60;
    private int[] sheet;
    private double[] eye = {-3.1, 3.3, -3.0}, target = {0.2, 0.9, 2.6};
    private double fov = 62;
    private final List<String> figures = new ArrayList<>();
    private final Map<Integer, List<Consumer<StagePlayer>>> script = new TreeMap<>();
    private Limits limits = Limits.DEFAULT;
    public final StageRecorder rec = new StageRecorder();
    public StagePlayer player;

    public StageScene(String name) {
        this.name = name;
        figures.add("{\"kind\":\"caster\",\"at\":[0,0,0],\"yaw\":0}");
    }

    public static AbilitySpec spec(String id) {
        try {
            YamlConfiguration y = new YamlConfiguration();
            y.loadFromString(Files.readString(CONTENT.resolve("abilities/" + id + ".yml")));
            return AbilitySpec.parse(id, y);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public StageScene ticks(int n) {
        this.ticks = n;
        return this;
    }

    /** The ticks the preview's contact sheet shows for this scene (default: 1, 2, 3, 4, 6, 8, 11, 15 after the first spawn). */
    public StageScene sheet(int... ticks) {
        this.sheet = ticks;
        return this;
    }

    public StageScene limits(Limits l) {
        this.limits = l;
        return this;
    }

    public StageScene camera(double ex, double ey, double ez, double tx, double ty, double tz) {
        eye = new double[]{ex, ey, ez};
        target = new double[]{tx, ty, tz};
        return this;
    }

    public StageScene fov(double f) {
        this.fov = f;
        return this;
    }

    public StageScene noCaster() {
        figures.removeFirst();
        return this;
    }

    /** The caster moves: from the origin to there between two ticks (a dash, a blink). */
    public StageScene casterPath(int t0, int t1, V to) {
        figures.set(0, String.format(Locale.ROOT, "{\"kind\":\"caster\",\"at\":[0,0,0],\"yaw\":0,\"path\":[[0,0,0,0],[%d,0,0,0],[%d,%.3f,%.3f,%.3f]]}", t0, t1,
                to.x(), to.y(), to.z()));
        return this;
    }

    public StageScene dummy(V feet) {
        figures.add(String.format(Locale.ROOT, "{\"kind\":\"dummy\",\"at\":[%.3f,%.3f,%.3f],\"yaw\":180}", feet.x(), feet.y(), feet.z()));
        return this;
    }

    /** At tick t: do this with the player (make a cast, play shapes). */
    public StageScene at(int t, Consumer<StagePlayer> what) {
        script.computeIfAbsent(t, k -> new ArrayList<>()).add(what);
        return this;
    }

    public StageScene record() {
        player = new StagePlayer(rec, limits);
        for (int t = 0; t < ticks; t++) {
            for (Consumer<StagePlayer> c : script.getOrDefault(t, List.of())) c.accept(player);
            player.tick();
            rec.advance();
        }
        return this;
    }

    public StageScene write() throws Exception {
        Files.createDirectories(OUT);
        String json = String.format(Locale.ROOT, "{\"name\":\"%s\",\"ticks\":%d,\"camera\":{\"eye\":[%.3f,%.3f,%.3f],\"target\":[%.3f,%.3f,%.3f],\"fov\":%.1f},"
                        + "\"peak\":%d,\"spawned\":%d,\"packets\":%d,%s\"figures\":[%s],\"events\":[\n%s\n]}\n", name, ticks, eye[0], eye[1], eye[2], target[0], target[1],
                target[2], fov, rec.peak(), rec.spawned(), rec.packets(), sheet == null ? "" : "\"sheet\":" + java.util.Arrays.toString(sheet).replace(" ", "") + ",",
                String.join(",", figures), String.join(",\n", rec.events));
        Files.writeString(OUT.resolve(name + ".json"), json);
        synchronized (MODELS) {
            if (MODELS.addAll(rec.models) || !Files.exists(OUT.resolve("models.json"))) writeModels();
        }
        return this;
    }

    /** Every model the scenes of this run used, as the pack ships it: converted, cleaned, its faces reduced. */
    private static void writeModels() throws Exception {
        JsonObject all = new JsonObject();
        for (String id : MODELS) {
            Path file = CONTENT.resolve("models/" + id + ".bbmodel");
            if (!Files.exists(file)) throw new IllegalStateException("no model " + id);
            BBModelConverter.Result r = BBModelConverter.convert(file, "stsv:item/" + id);
            JsonObject model = r.model();
            JsonObject refs = model.getAsJsonObject("textures");
            Map<String, byte[]> png = new HashMap<>();
            Map<String, BufferedImage> img = new HashMap<>();
            for (String k : refs.keySet()) {
                String v = refs.get(k).getAsString();
                byte[] data = r.textures().get(v.substring(v.lastIndexOf('/') + 1) + ".png");
                if (data == null) continue;
                png.put(k, data);
                img.put(k, javax.imageio.ImageIO.read(new ByteArrayInputStream(data)));
            }
            ModelOptimizer.removeZeroAreaFaces(model);
            FaceReducer.Result red = FaceReducer.reduce(model, img, Set.of(), "merged");
            if (red.atlas() != null) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                javax.imageio.ImageIO.write(red.atlas(), "png", out);
                png.put("merged", out.toByteArray());
            }
            JsonObject o = new JsonObject(), tex = new JsonObject();
            JsonArray els = new JsonArray();
            for (JsonElement e : model.getAsJsonArray("elements")) els.add(e);
            for (Map.Entry<String, byte[]> t : png.entrySet()) tex.addProperty(t.getKey(), "data:image/png;base64," + Base64.getEncoder().encodeToString(t.getValue()));
            o.add("elements", els);
            o.add("textures", tex);
            all.add(id, o);
        }
        Files.writeString(OUT.resolve("models.json"), all.toString());
    }
}
