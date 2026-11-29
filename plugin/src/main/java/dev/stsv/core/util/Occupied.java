package dev.stsv.core.util;

import org.bukkit.entity.Player;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Players a game has taken over (a 능력자 대전 match): while one is, the server's own extras keep off them: no
 * cosmetics are drawn on them (CosmeticModule: as if concealed), no emote starts (EmoteModule). A game registers a
 * predicate under its name and removes it when it stops.
 */
public final class Occupied {

    private static final Map<String, Predicate<Player>> BY = new ConcurrentHashMap<>();

    private Occupied() {}

    public static void register(String owner, Predicate<Player> occupied) {
        BY.put(owner, occupied);
    }

    public static void unregister(String owner) {
        BY.remove(owner);
    }

    public static boolean test(Player p) {
        for (Predicate<Player> x : BY.values()) {
            try {
                if (x.test(p)) return true;
            } catch (RuntimeException ignored) {
                // a game's predicate must never break the caller
            }
        }
        return false;
    }
}
