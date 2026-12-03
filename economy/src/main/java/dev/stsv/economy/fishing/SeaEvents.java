package dev.stsv.economy.fishing;

import dev.stsv.economy.EcoPlugin;
import org.bukkit.Bukkit;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The events at sea (README "사건"), from outside the fish schools' own code: 태풍 (school-factor 0) stops every net at sea
 * ({@link FishingModule}'s net hook hauls nothing), 만선 (school-factor 2) makes extra schools beside {@link SchoolModule}'s own,
 * as many again, as often again, and helps the rods at sea too: bites come sooner (rod-bite) and a common or uncommon catch may come
 * up twice (rod-double), in the waters the schools come up in (fish.yml schools.biomes: every ocean). EventModule sets the factors
 * once a second ({@link #tick}, {@link #rod}).
 */
public final class SeaEvents {

    private static volatile double factor = 1;
    /** 만선 for the rods at sea: the wait for a bite x rodBite, a second fish at rodDouble */
    private static volatile double rodBite = 1, rodDouble = 0;
    /** the extra schools made for 만선, by world (they scatter on their own like any other) */
    private static final Map<String, List<SchoolModule.School>> extra = new HashMap<>();
    private static final Map<String, Long> lastExtra = new HashMap<>();

    private SeaEvents() {}

    /** 태풍: no net hauls at sea. */
    public static boolean stormy() {
        return factor <= 0;
    }

    /** How many extra schools a world may have at once for this factor (만선 2: as many again as fish.yml allows). */
    public static int extraRoom(double factor, int maxPerWorld) {
        return factor <= 1 ? 0 : (int) Math.floor(maxPerWorld * (factor - 1));
    }

    /** Once a second: the factor of the running events; while it is over 1, an extra school now and then near boats and harbours. */
    public static void tick(EcoPlugin eco, double f, long now) {
        factor = f;
        SchoolModule schools = eco.schools();
        if (f <= 1 || schools == null || !schools.spec().enabled()) {
            extra.clear();
            return;
        }
        SchoolSpec spec = schools.spec();
        int room = extraRoom(f, spec.maxPerWorld());
        long every = (long) (spec.spawnEvery() * 1000L / (f - 1));
        for (World w : Bukkit.getWorlds()) {
            if (w.getPlayers().isEmpty()) continue;
            List<SchoolModule.School> mine = extra.computeIfAbsent(w.getName(), k -> new ArrayList<>());
            mine.removeIf(s -> s.until < now || s.left <= 0);
            if (mine.size() >= room || now - lastExtra.getOrDefault(w.getName(), 0L) < every) continue;
            lastExtra.put(w.getName(), now);
            SchoolModule.School s = schools.spawn(w, null);
            if (s != null) mine.add(s);
        }
    }

    /** Once a second: the rods' share of the running events (EventNews.rodBite / rodDouble). */
    public static void rod(double bite, double twice) {
        rodBite = Math.clamp(bite, 0.1, 1);
        rodDouble = Math.clamp(twice, 0, 1);
    }

    /** The wait for a bite x this for a rod cast at sea (1 elsewhere, or with no event). */
    public static double rodBite(boolean atSea) {
        return atSea ? rodBite : 1;
    }

    /** The chance a rod's common or uncommon catch at sea comes up twice (0 elsewhere, or with no event). */
    public static double rodDouble(boolean atSea) {
        return atSea ? rodDouble : 0;
    }

    /**
     * Is this the sea the events are about: a biome the fish schools come up in (fish.yml schools.biomes; with no schools, any
     * "ocean"), and never water underground.
     */
    public static boolean sea(String biomeKey, boolean underground, SchoolSpec schools) {
        if (underground || biomeKey == null) return false;
        return schools != null ? schools.biome(biomeKey) : biomeKey.toLowerCase(java.util.Locale.ROOT).contains("ocean");
    }

    /** A hook's wait range {min, max} ticks x k (each at least a tick, min never above max). */
    public static int[] scaleWait(int[] wait, double k) {
        int a = Math.max(1, (int) Math.round(wait[0] * k));
        return new int[] {a, Math.max(a, (int) Math.round(wait[1] * k))};
    }

    /** The plugin stops: back to calm seas. */
    public static void clear() {
        factor = 1;
        rodBite = 1;
        rodDouble = 0;
        extra.clear();
        lastExtra.clear();
    }
}
