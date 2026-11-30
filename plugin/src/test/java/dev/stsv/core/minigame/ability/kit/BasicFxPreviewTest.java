package dev.stsv.core.minigame.ability.kit;

import dev.stsv.core.minigame.ability.kit.BasicFx.Pose;
import dev.stsv.core.minigame.ability.kit.BasicFx.Style;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The basic attack's look, recorded: every style played out (a melee three-hit combo on a dummy, two bolts into it)
 * into a recorder instead of a world. It checks the particle budget a tick, and writes what it drew to
 * build/basicfx/&lt;style&gt;.json, from which tools/abilityfx/basic_preview.py draws GIFs and a contact sheet.
 */
class BasicFxPreviewTest {

    private static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("stsv/abilities");
    /** Particles a tick a player's basic attack may spawn (count-weighted), at the worst tick. */
    static final int BUDGET = 80;
    /** Which ability shows each style in the preview. */
    static final Map<Style, String> SHOWN = new LinkedHashMap<>();

    static {
        SHOWN.put(Style.SLASH, "chrono");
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

    /** A Sink that keeps everything with its tick. */
    static final class Recorder implements Vfx.Sink {
        int tick;
        final List<String> events = new ArrayList<>();
        final TreeMap<Integer, List<Runnable>> queue = new TreeMap<>();
        final Map<Integer, Integer> perTick = new TreeMap<>();

        private void count(int n) {
            perTick.merge(tick, n, Integer::sum);
        }

        private String pos(V at) {
            return String.format(Locale.ROOT, "\"x\":%.3f,\"y\":%.3f,\"z\":%.3f", at.x(), at.y(), at.z());
        }

        @Override
        public void dust(V at, int from, int to, float size) {
            count(1);
            events.add(String.format(Locale.ROOT, "{\"t\":%d,\"k\":\"dust\",%s,\"c\":%d,\"c2\":%d,\"s\":%.2f}", tick, pos(at), from, to, size));
        }

        @Override
        public void spawn(Kind kind, V at, int count, double spread, double speed, int rgb) {
            count(count);
            events.add(String.format(Locale.ROOT, "{\"t\":%d,\"k\":\"%s\",%s,\"n\":%d,\"sp\":%.3f,\"v\":%.3f,\"c\":%d}", tick,
                    kind.name().toLowerCase(Locale.ROOT), pos(at), count, spread, speed, rgb));
        }

        @Override
        public void crumbs(V at, int count, double spread, int rgb) {
            count(count);
            events.add(String.format(Locale.ROOT, "{\"t\":%d,\"k\":\"crumb\",%s,\"n\":%d,\"sp\":%.3f,\"c\":%d}", tick, pos(at), count, spread, rgb));
        }

        @Override
        public void sound(V at, String key, float volume, float pitch) {
            events.add(String.format(Locale.ROOT, "{\"t\":%d,\"k\":\"sound\",%s,\"key\":\"%s\",\"vol\":%.2f,\"pitch\":%.2f}", tick, pos(at), key, volume, pitch));
        }

        @Override
        public void later(int ticks, Runnable r) {
            if (ticks <= 0) r.run();
            else queue.computeIfAbsent(tick + ticks, k -> new ArrayList<>()).add(r);
        }

        void advance() {
            tick++;
            List<Runnable> now = queue.remove(tick);
            if (now != null) for (Runnable r : now) r.run();
        }

        int worst() {
            return perTick.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        }
    }

    private static AbilitySpec spec(String id) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(Files.readString(PACK.resolve(id + ".yml")));
        return AbilitySpec.parse(id, y);
    }

    /** Three full swings (the server's order: the hit, then the swing's arm), a dummy struck by each. */
    static Recorder melee(Style style, Vfx.Palette pal, double reach, int[] at, double charge) {
        Recorder r = new Recorder();
        BasicFx fx = new BasicFx(style, pal, reach);
        Pose pose = new Pose(EYE, LOOK, 0);
        int end = at[at.length - 1] + 30;
        for (int t = 0; t <= end; t++) {
            for (int s : at)
                if (s == t) {
                    fx.hit(r, pose, VICTIM, charge, t, false);
                    fx.swing(r, pose, charge, t);
                }
            r.advance();
        }
        return r;
    }

    /** Two bolts flying into the dummy. */
    static Recorder bolts(Style style, Vfx.Palette pal, double speed) {
        Recorder r = new Recorder();
        BasicFx fx = new BasicFx(style, pal, 3);
        Pose pose = new Pose(EYE, FAR.sub(EYE).norm(), 0);
        List<double[]> flying = new ArrayList<>();
        List<BasicFx.Shot> shots = new ArrayList<>();
        for (int t = 0; t <= 40; t++) {
            if (t == 0 || t == 13) {
                shots.add(fx.shot(r, pose));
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
                    fx.hit(r, pose, FAR, 1, t, true);
                    shots.get(i).end(r, at, dir);
                } else shots.get(i).fly(r, at, dir);
            }
            r.advance();
        }
        return r;
    }

    private static void write(Style style, String ability, Recorder r, V victim, String extra) throws Exception {
        Path dir = Path.of("build/basicfx");
        Files.createDirectories(dir);
        String json = "{\"style\":\"" + style.name().toLowerCase(Locale.ROOT) + "\",\"ability\":\"" + ability + "\",\"worst\":" + r.worst()
                + String.format(Locale.ROOT, ",\"victim\":[%.2f,%.2f,%.2f]", victim.x(), 0.0, victim.z()) + extra + ",\"events\":[\n"
                + String.join(",\n", r.events) + "\n]}\n";
        Files.writeString(dir.resolve(style.name().toLowerCase(Locale.ROOT) + ".json"), json);
    }

    @Test
    void everyStyleDrawsWithinItsBudgetAndIsWrittenForThePreview() throws Exception {
        for (Map.Entry<Style, String> e : SHOWN.entrySet()) {
            Style style = e.getKey();
            AbilitySpec spec = spec(e.getValue());
            assertEquals(style, spec.weapon().fx(), e.getValue() + " should show " + style);
            Recorder r;
            if (style.melee()) {
                int[] at = {0, 14, 28};
                r = melee(style, spec.palette(), spec.weapon().reach(), at, 1);
                write(style, spec.id(), r, VICTIM, ",\"swings\":[0,14,28]");
            } else {
                r = bolts(style, spec.palette(), spec.weapon().boltSpeed());
                write(style, spec.id(), r, FAR, ",\"swings\":[0,13]");
            }
            assertTrue(r.events.size() > 60, style + ": draws too little (" + r.events.size() + ")");
            assertTrue(r.worst() <= BUDGET, style + ": " + r.worst() + " particles in one tick (budget " + BUDGET + ")");
        }
    }

    @Test
    void theFinisherIsBiggerAndSpammingStaysFaint() {
        Vfx.Palette pal = Vfx.Palette.of(0x5c9ded);
        for (Style style : new Style[]{Style.SLASH, Style.THRUST, Style.SMASH, Style.FIST}) {
            Recorder one = melee(style, pal, 3, new int[]{0}, 1);
            Recorder three = melee(style, pal, 3, new int[]{0, 14, 28}, 1);
            int first = one.events.size(), all = three.events.size();
            assertTrue(all - 2 * first > first, style + ": the finisher (" + (all - 2 * first) + ") is not bigger than a plain hit (" + first + ")");
            // clicking every 2 ticks with a weapon that charges in ~17: faint arcs only, a fraction of a full swing
            int[] spam = new int[20];
            for (int i = 0; i < spam.length; i++) spam[i] = 2 * i;
            Recorder fast = melee(style, pal, 3, spam, 0.12);
            assertTrue(fast.worst() <= 40, style + ": spam draws " + fast.worst() + " a tick");
        }
    }

    @Test
    void theComboResetsAfterAPause() {
        BasicFx fx = new BasicFx(Style.SLASH, Vfx.Palette.of(0xffffff), 3);
        Recorder r = new Recorder();
        Pose pose = new Pose(EYE, LOOK, 0);
        assertEquals(1, fx.swing(r, pose, 1, 0).step());
        assertEquals(2, fx.swing(r, pose, 1, 15).step());
        assertEquals(0, fx.swing(r, pose, 0.3, 18).step());
        assertEquals(3, fx.swing(r, pose, 1, 30).step());
        assertEquals(1, fx.swing(r, pose, 1, 45).step());
        assertEquals(1, fx.swing(r, pose, 1, 45 + BasicFx.COMBO_GAP + 1).step());
        assertEquals(-1, fx.swing(r, pose, 1, 50 + BasicFx.COMBO_GAP + 1).dir());
    }

    @Test
    void everyWeaponNamesItsLookAndPalettesRead() throws Exception {
        try (var files = Files.list(PACK)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".yml")).toList()) {
                String id = p.getFileName().toString().replace(".yml", "");
                YamlConfiguration y = new YamlConfiguration();
                y.loadFromString(Files.readString(p));
                assertNotNull(y.getString("weapon.fx"), id + ": weapon.fx (slash, thrust, smash, fist; a bolt's look)");
                AbilitySpec s = AbilitySpec.parse(id, y);
                assertEquals(s.weapon().attack() == AbilitySpec.Attack.MELEE, s.weapon().fx().melee(), id);
                assertNotNull(s.palette());
            }
        }
        Vfx.Palette p = Vfx.Palette.of(0x7e57c2);
        assertTrue(brightness(p.core()) > brightness(p.body()) && brightness(p.body()) > brightness(p.edge()), "core > body > edge");
    }

    private static int brightness(int rgb) {
        return ((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255);
    }
}
