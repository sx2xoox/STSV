package dev.stsv.core.minigame.ability;

import dev.stsv.core.minigame.ability.kit.Abilities;
import dev.stsv.core.minigame.ability.kit.AbilitySpec;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The playable abilities: every contents/&lt;pack&gt;/abilities/&lt;id&gt;.yml whose id has code ({@link Abilities}) and is not
 * switched off ({@code enabled: false} in its file). A later pack's file of the same id replaces an earlier one. A file
 * that does not read is left out with the reason in the log; so is code without a file.
 */
public final class Catalog {

    private final Map<String, AbilitySpec> specs;

    private Catalog(Map<String, AbilitySpec> specs) {
        this.specs = specs;
    }

    public static Catalog load(List<Path> dirs, Consumer<String> warn) {
        Map<String, AbilitySpec> found = new LinkedHashMap<>();
        Map<String, Boolean> enabled = new LinkedHashMap<>();
        for (Path dir : dirs) {
            if (!Files.isDirectory(dir)) continue;
            List<Path> files;
            try (Stream<Path> s = Files.list(dir)) {
                files = s.filter(f -> f.getFileName().toString().endsWith(".yml")).sorted().toList();
            } catch (IOException e) {
                warn.accept(dir + ": " + e.getMessage());
                continue;
            }
            for (Path f : files) {
                String id = f.getFileName().toString().replaceFirst("\\.yml$", "");
                try {
                    YamlConfiguration y = new YamlConfiguration();
                    y.loadFromString(Files.readString(f));
                    found.put(id, AbilitySpec.parse(id, y));
                    enabled.put(id, y.getBoolean("enabled", true));
                } catch (Exception e) {
                    warn.accept("능력 파일 " + f.getFileName() + ": " + e.getMessage());
                }
            }
        }
        Map<String, AbilitySpec> out = new LinkedHashMap<>();
        // in the registry's order (the plan's), code and file both needed
        for (String id : Abilities.all().keySet()) {
            AbilitySpec s = found.get(id);
            if (s == null) warn.accept("능력 '" + id + "' 의 파일(abilities/" + id + ".yml)이 없어 뺌");
            else if (Boolean.TRUE.equals(enabled.get(id))) out.put(id, s);
        }
        for (String id : found.keySet()) if (!Abilities.has(id)) warn.accept("능력 파일 '" + id + "' 에 맞는 코드가 없어 뺌");
        return new Catalog(out);
    }

    public Map<String, AbilitySpec> all() {
        return specs;
    }

    public AbilitySpec get(String id) {
        return specs.get(id);
    }

    public List<String> ids() {
        return new ArrayList<>(specs.keySet());
    }

    /** By id or by its Korean name. */
    public AbilitySpec find(String word) {
        if (word == null) return null;
        AbilitySpec s = specs.get(word);
        if (s != null) return s;
        for (AbilitySpec x : specs.values()) if (x.name().equals(word) || x.name().replace(" ", "").equals(word.replace(" ", ""))) return x;
        return null;
    }

    public boolean isEmpty() {
        return specs.isEmpty();
    }

    /**
     * Picks one ability for each of n players (pure, unit-tested): never two the same while the pool allows it, then
     * as evenly as possible; r supplies the randomness (0..1).
     */
    public static List<String> assign(List<String> pool, int n, java.util.function.DoubleSupplier r) {
        List<String> out = new ArrayList<>();
        if (pool.isEmpty()) return out;
        List<String> bag = new ArrayList<>();
        while (out.size() < n) {
            if (bag.isEmpty()) bag.addAll(pool);
            out.add(bag.remove((int) Math.min(bag.size() - 1, Math.floor(r.getAsDouble() * bag.size()))));
        }
        return out;
    }

    /** A reroll: one nobody in the match holds if there is one, never the same one again. */
    public static String reroll(List<String> pool, String current, List<String> taken, java.util.function.DoubleSupplier r) {
        List<String> free = new ArrayList<>();
        for (String id : pool) if (!id.equals(current) && !taken.contains(id)) free.add(id);
        if (free.isEmpty()) for (String id : pool) if (!id.equals(current)) free.add(id);
        if (free.isEmpty()) return current;
        return free.get((int) Math.min(free.size() - 1, Math.floor(r.getAsDouble() * free.size())));
    }
}
